package com.example.todoapp2;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.example.todoapp2.DependencyMapper.Edge;
import com.example.todoapp2.DependencyMapper.TaskNode;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(rollbackFor = Exception.class)
public class DependencyService {
    private final DependencyMapper dependencies;
    private final TodoMapper todos;

    public DependencyService(DependencyMapper dependencies, TodoMapper todos) {
        this.dependencies = dependencies;
        this.todos = todos;
    }

    @Transactional(readOnly = true)
    public Graph get(long taskId, AccountPrincipal actor) {
        requireTask(taskId, actor);
        List<TaskNode> available = dependencies.findTasks(owner(actor));
        Map<Long, TaskNode> nodes = new LinkedHashMap<>();
        available.forEach(node -> nodes.put(node.id(), node));
        List<Edge> edges = new ArrayList<>();
        for (Edge edge : dependencies.findEdges()) {
            if (nodes.containsKey(edge.prerequisiteId()) && nodes.containsKey(edge.taskId())
                    && nodes.get(edge.prerequisiteId()).accessible() && nodes.get(edge.taskId()).accessible()) {
                edges.add(edge);
            } else if (edge.taskId() == taskId) {
                // 管理者が別の所有者のタスクを前提にした場合も、内容を伏せて関係を管理できます。
                nodes.putIfAbsent(edge.prerequisiteId(), new TaskNode(edge.prerequisiteId(), null, null, false));
                edges.add(edge);
            }
        }
        Set<Long> connected = walk(taskId, adjacency(edges, true));
        List<TaskNode> prerequisites = edges.stream().filter(edge -> edge.taskId() == taskId)
                .map(edge -> nodes.get(edge.prerequisiteId())).toList();
        Set<Long> prerequisiteIds = new HashSet<>();
        prerequisites.forEach(node -> prerequisiteIds.add(node.id()));
        return new Graph(taskId, dependencies.isBlocked(taskId),
                nodes.values().stream().filter(node -> connected.contains(node.id())).toList(),
                edges.stream().filter(edge -> connected.contains(edge.taskId()) && connected.contains(edge.prerequisiteId())).toList(),
                prerequisites, available.stream().filter(node -> node.id() != taskId && !prerequisiteIds.contains(node.id())).toList());
    }

    @Transactional(readOnly = true)
    public boolean isBlocked(long taskId, AccountPrincipal actor) {
        requireTask(taskId, actor);
        return dependencies.isBlocked(taskId);
    }

    public boolean add(long taskId, long prerequisiteId, AccountPrincipal actor) {
        // すべての親タスクをID順でロックし、並行した追加の循環判定を直列化します。
        todos.lockOrderableIds(null);
        requireTask(taskId, actor);
        requireTask(prerequisiteId, actor);
        List<Edge> edges = dependencies.findEdges();
        if (edges.contains(new Edge(prerequisiteId, taskId))) return false;
        if (walk(taskId, adjacency(edges, false)).contains(prerequisiteId)) {
            throw new CycleException();
        }
        dependencies.insert(taskId, prerequisiteId);
        return true;
    }

    public void remove(long taskId, long prerequisiteId, AccountPrincipal actor) {
        todos.lockOrderableIds(null);
        requireTask(taskId, actor);
        dependencies.delete(taskId, prerequisiteId);
    }

    public void requireAcyclic(List<Edge> edges) {
        Map<Long, List<Long>> neighbors = adjacency(edges, false);
        Map<Long, Integer> incoming = new HashMap<>();
        for (Edge edge : edges) {
            incoming.putIfAbsent(edge.prerequisiteId(), 0);
            incoming.merge(edge.taskId(), 1, Integer::sum);
        }
        var queue = new ArrayDeque<Long>();
        incoming.forEach((id, count) -> {
            if (count == 0) queue.add(id);
        });
        int visited = 0;
        while (!queue.isEmpty()) {
            long current = queue.remove();
            visited++;
            for (Long next : neighbors.getOrDefault(current, List.of())) {
                if (incoming.merge(next, -1, Integer::sum) == 0) queue.add(next);
            }
        }
        if (visited != incoming.size()) throw new CycleException();
    }

    private void requireTask(long id, AccountPrincipal actor) {
        if (todos.findById(id, owner(actor)) == null) throw new TodoNotFoundException();
    }

    private Long owner(AccountPrincipal actor) {
        return actor.isAdmin() ? null : actor.getId();
    }

    private Map<Long, List<Long>> adjacency(List<Edge> edges, boolean bidirectional) {
        Map<Long, List<Long>> neighbors = new HashMap<>();
        for (Edge edge : edges) {
            neighbors.computeIfAbsent(edge.prerequisiteId(), ignored -> new ArrayList<>()).add(edge.taskId());
            if (bidirectional) {
                neighbors.computeIfAbsent(edge.taskId(), ignored -> new ArrayList<>()).add(edge.prerequisiteId());
            }
        }
        return neighbors;
    }

    private Set<Long> walk(long start, Map<Long, List<Long>> neighbors) {
        Set<Long> visited = new HashSet<>();
        var queue = new ArrayDeque<Long>();
        visited.add(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            long current = queue.remove();
            for (Long next : neighbors.getOrDefault(current, List.of())) {
                if (visited.add(next)) queue.add(next);
            }
        }
        return visited;
    }

    public record Graph(long taskId, boolean blocked, List<TaskNode> nodes, List<Edge> edges,
                        List<TaskNode> prerequisites, List<TaskNode> candidates) {
    }

    public static class CycleException extends RuntimeException {
    }
}
