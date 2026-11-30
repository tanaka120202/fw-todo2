package com.example.todoapp2;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TodoMergeMapper {
    Long findOwner(long taskId);
    int moveSubtasks(@Param("targetId") long targetId, @Param("sourceId") long sourceId, @Param("ownerId") Long ownerId);
    int copyTags(@Param("targetId") long targetId, @Param("sourceId") long sourceId);
    int moveAttachments(@Param("targetId") long targetId, @Param("sourceId") long sourceId);
    int deleteSourceDependencies(long sourceId);
    int insertHistory(@Param("targetId") long targetId, @Param("sourceId") long sourceId,
                      @Param("actorId") long actorId, @Param("targetBefore") String targetBefore,
                      @Param("sourceBefore") String sourceBefore, @Param("mergedAfter") String mergedAfter);
}
