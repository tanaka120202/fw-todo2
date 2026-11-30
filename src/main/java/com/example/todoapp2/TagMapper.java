package com.example.todoapp2;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TagMapper {
    List<Tag> search(String keyword);
    List<String> findNames(long todoId);
    int ensureTag(String name);
    int attach(@Param("todoId") long todoId, @Param("name") String name);
    int detachAll(long todoId);
}
