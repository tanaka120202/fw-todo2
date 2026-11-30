package com.example.todoapp2;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class SubtaskService {
    private final TodoMapper mapper;
    private final TagService tags;

    public SubtaskService(TodoMapper mapper, TagService tags) {
        this.mapper = mapper;
        this.tags = tags;
    }

    @Transactional(readOnly = true)
    public Details details(long parentId, AccountPrincipal account) {
        Todo parent = mapper.findById(parentId, owner(account));
        if (parent == null) {
            throw new TodoNotFoundException();
        }
        parent.setTagNames(tags.findNames(parentId));
        return new Details(parent, mapper.findSubtasks(parentId));
    }

    public void add(long parentId, String title, AccountPrincipal account) {
        lockParent(parentId, account);
        mapper.insertSubtask(parentId, title);
        refreshCompletion(parentId);
    }

    public void toggle(long parentId, long childId, AccountPrincipal account) {
        lockParent(parentId, account);
        if (mapper.toggleSubtask(parentId, childId) == 0) {
            throw new TodoNotFoundException();
        }
        refreshCompletion(parentId);
    }

    public void delete(long parentId, long childId, AccountPrincipal account) {
        lockParent(parentId, account);
        if (mapper.deleteSubtask(parentId, childId) == 0) {
            throw new TodoNotFoundException();
        }
        refreshCompletion(parentId);
    }

    private void lockParent(long parentId, AccountPrincipal account) {
        if (mapper.lockIds(List.of(parentId), owner(account)).isEmpty()) {
            throw new TodoNotFoundException();
        }
    }

    private Long owner(AccountPrincipal account) {
        return account.isAdmin() ? null : account.getId();
    }

    private void refreshCompletion(long parentId) {
        List<Todo> children = mapper.findSubtasks(parentId);
        if (!children.isEmpty()) {
            mapper.setParentCompleted(parentId, children.stream().allMatch(child -> Boolean.TRUE.equals(child.getCompleted())));
        }
    }

    public record Details(Todo parent, List<Todo> children) {
        public long completedCount() {
            return children.stream().filter(child -> Boolean.TRUE.equals(child.getCompleted())).count();
        }

        public int progress() {
            return children.isEmpty() ? 0 : (int) (completedCount() * 100 / children.size());
        }
    }
}
