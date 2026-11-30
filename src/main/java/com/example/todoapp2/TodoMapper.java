package com.example.todoapp2;

import java.time.LocalDate;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TodoMapper {
    List<Todo> search(@Param("keyword") String keyword, @Param("category") String category,
                      @Param("order") String order, @Param("from") LocalDate from, @Param("to") LocalDate to,
                      @Param("ownerId") Long ownerId);

    int insert(@Param("todo") Todo todo, @Param("userId") long userId);

    int insertBatch(@Param("todos") List<Todo> todos, @Param("userId") long userId);

    Todo findById(@Param("id") Long id, @Param("ownerId") Long ownerId);

    int update(@Param("todo") Todo todo, @Param("ownerId") Long ownerId);

    int deleteById(@Param("id") Long id, @Param("ownerId") Long ownerId);

    List<Todo> findForAudit(@Param("ids") List<Long> ids, @Param("ownerId") Long ownerId);

    List<Long> lockIds(@Param("ids") List<Long> ids, @Param("ownerId") Long ownerId);

    int deleteByIds(@Param("ids") List<Long> ids, @Param("ownerId") Long ownerId);

    List<Long> lockOrderableIds(@Param("ownerId") Long ownerId);

    int updateDisplayOrder(@Param("ids") List<Long> ids, @Param("offset") int offset,
                           @Param("ownerId") Long ownerId);

    List<Todo> findSubtasks(long parentId);
    int updateStatusByIds(@Param("ids") List<Long> ids, @Param("completed") boolean completed,
                          @Param("ownerId") Long ownerId);
    int updateSubtaskStatuses(@Param("ids") List<Long> ids, @Param("completed") boolean completed);
    int copySubtasks(@Param("sourceId") long sourceId, @Param("targetId") long targetId);
    int insertSubtask(@Param("parentId") long parentId, @Param("title") String title);
    int toggleSubtask(@Param("parentId") long parentId, @Param("childId") long childId);
    int deleteSubtask(@Param("parentId") long parentId, @Param("childId") long childId);
    int setParentCompleted(@Param("parentId") long parentId, @Param("completed") boolean completed);
}
