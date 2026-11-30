package com.example.todoapp2;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface DependencyMapper {
    List<TaskNode> findTasks(@Param("ownerId") Long ownerId);
    List<Edge> findEdges();
    boolean isBlocked(long taskId);
    int insert(@Param("taskId") long taskId, @Param("prerequisiteId") long prerequisiteId);
    int delete(@Param("taskId") long taskId, @Param("prerequisiteId") long prerequisiteId);

    record TaskNode(long id, String title, Boolean completed, boolean accessible) {
    }

    record Edge(long prerequisiteId, long taskId) {
    }
}
