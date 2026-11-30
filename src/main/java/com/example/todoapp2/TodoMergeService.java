package com.example.todoapp2;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Stream;

import com.example.todoapp2.DependencyMapper.Edge;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

@Service
@Transactional(rollbackFor = Exception.class)
public class TodoMergeService {
    private final TodoMapper todos;
    private final TodoMergeMapper merges;
    private final TagMapper tags;
    private final TodoAttachmentMapper attachments;
    private final DependencyMapper dependencies;
    private final DependencyService dependencyService;
    private final TodoChangeMapper changes;
    private final TodoAuditService audit;
    private final JsonMapper json = new JsonMapper();

    public TodoMergeService(TodoMapper todos, TodoMergeMapper merges, TagMapper tags,
            TodoAttachmentMapper attachments, DependencyMapper dependencies, DependencyService dependencyService,
            TodoChangeMapper changes, TodoAuditService audit) {
        this.todos = todos;
        this.merges = merges;
        this.tags = tags;
        this.attachments = attachments;
        this.dependencies = dependencies;
        this.dependencyService = dependencyService;
        this.changes = changes;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Preview preview(long targetId, long sourceId, AccountPrincipal actor) {
        return plan(targetId, sourceId, actor).preview();
    }

    public void merge(long targetId, long sourceId, AccountPrincipal actor) {
        // 依存関係の変更と同じ順序でロックし、並行する統合・追加・削除を直列化します。
        todos.lockOrderableIds(null);
        Plan plan = plan(targetId, sourceId, actor);
        Preview preview = plan.preview();
        String operationId = audit.recordAttempt("MERGE", sourceId);
        merges.moveSubtasks(targetId, sourceId, merges.findOwner(targetId));
        merges.copyTags(targetId, sourceId);
        merges.moveAttachments(targetId, sourceId);
        merges.deleteSourceDependencies(sourceId);
        for (Edge edge : plan.replacements()) {
            dependencies.insert(edge.taskId(), edge.prerequisiteId());
        }
        Long ownerId = owner(actor);
        if (todos.update(preview.result(), ownerId) != 1 || todos.deleteById(sourceId, ownerId) != 1) {
            throw new IllegalStateException("Merge target or source disappeared");
        }
        merges.insertHistory(targetId, sourceId, actor.getId(), snapshot(preview.target()),
                snapshot(preview.source()), snapshot(preview.result()));
        changes.insertHistory(operationId, targetId, "MERGE");
        changes.insertHistory(operationId, sourceId, "MERGE");
    }

    private Plan plan(long targetId, long sourceId, AccountPrincipal actor) {
        if (targetId == sourceId) throw new SameTaskException();
        Todo target = requireTask(targetId, actor);
        Todo source = requireTask(sourceId, actor);
        target.setTagNames(tags.findNames(targetId));
        source.setTagNames(tags.findNames(sourceId));
        Todo result = new Todo();
        result.setId(targetId);
        result.setTitle(target.getTitle());
        result.setCategory(target.getCategory());
        result.setDetail(joinDetail(target.getDetail(), source.getDetail()));
        result.setPriority(higherPriority(target.getPriority(), source.getPriority()));
        result.setDueDate(earlier(target.getDueDate(), source.getDueDate()));
        result.setTagNames(Stream.concat(target.getTagNames().stream(), source.getTagNames().stream()).distinct().sorted().toList());
        List<Todo> children = Stream.concat(todos.findSubtasks(targetId).stream(), todos.findSubtasks(sourceId).stream()).toList();
        result.setCompleted(children.isEmpty()
                ? Boolean.TRUE.equals(target.getCompleted()) && Boolean.TRUE.equals(source.getCompleted())
                : children.stream().allMatch(child -> Boolean.TRUE.equals(child.getCompleted())));

        List<Edge> original = dependencies.findEdges();
        List<Edge> combined = original.stream().map(edge -> new Edge(
                edge.prerequisiteId() == sourceId ? targetId : edge.prerequisiteId(),
                edge.taskId() == sourceId ? targetId : edge.taskId()))
                .filter(edge -> edge.prerequisiteId() != edge.taskId()).distinct().toList();
        dependencyService.requireAcyclic(combined);
        var unchanged = new HashSet<>(original.stream()
                .filter(edge -> edge.taskId() != sourceId && edge.prerequisiteId() != sourceId).toList());
        List<Edge> replacements = combined.stream().filter(edge -> !unchanged.contains(edge)).toList();
        int dependencyCount = (int) combined.stream().filter(edge -> edge.taskId() == targetId || edge.prerequisiteId() == targetId).count();
        return new Plan(new Preview(target, source, result, children.size(),
                attachments.list(targetId).size() + attachments.list(sourceId).size(), dependencyCount), replacements);
    }

    private Todo requireTask(long id, AccountPrincipal actor) {
        Todo todo = todos.findById(id, owner(actor));
        if (todo == null) throw new TodoNotFoundException();
        return todo;
    }

    private Long owner(AccountPrincipal actor) {
        return actor.isAdmin() ? null : actor.getId();
    }

    private String joinDetail(String target, String source) {
        if (target == null || target.isBlank()) return source;
        if (source == null || source.isBlank()) return target;
        return target + "\n\n" + source;
    }

    private Integer higherPriority(Integer target, Integer source) {
        if (target == null) return source;
        if (source == null) return target;
        return Math.min(target, source);
    }

    private LocalDate earlier(LocalDate target, LocalDate source) {
        if (target == null) return source;
        return source == null || target.isBefore(source) ? target : source;
    }

    private String snapshot(Todo todo) {
        return json.writeValueAsString(new Snapshot(todo.getId(), todo.getTitle(), todo.getDetail(), todo.getCategory(),
                todo.getPriority(), todo.getDueDate() == null ? null : todo.getDueDate().toString(), todo.getCompleted(), todo.getTagNames()));
    }

    private record Snapshot(Long id, String title, String detail, String category, Integer priority,
                            String dueDate, Boolean completed, List<String> tagNames) {
    }

    private record Plan(Preview preview, List<Edge> replacements) {
    }

    public record Preview(Todo target, Todo source, Todo result, int subtaskCount, int attachmentCount, int dependencyCount) {
    }

    public static class SameTaskException extends RuntimeException {
    }
}
