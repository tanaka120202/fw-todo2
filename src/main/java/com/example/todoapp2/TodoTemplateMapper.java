package com.example.todoapp2;

import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface TodoTemplateMapper {
    @Select("SELECT id, name, description FROM todo_templates WHERE user_id = #{ownerId} ORDER BY id DESC")
    @Results({
            @Result(property = "id", column = "id", id = true),
            @Result(property = "titles", column = "id", many = @Many(select = "findTitles"))
    })
    List<TodoTemplate> list(long ownerId);

    @Select("SELECT title FROM todo_template_items WHERE template_id = #{templateId} ORDER BY position")
    List<String> findTitles(long templateId);

    @Select("SELECT id FROM todo_templates WHERE id = #{id} AND user_id = #{ownerId} FOR UPDATE")
    Long lock(@Param("id") long id, @Param("ownerId") long ownerId);

    @Insert("INSERT INTO todo_templates (user_id, name, description) VALUES (#{ownerId}, #{template.name}, #{template.description})")
    @Options(useGeneratedKeys = true, keyProperty = "template.id")
    void insert(@Param("ownerId") long ownerId, @Param("template") TodoTemplate template);

    @Insert("INSERT INTO todo_template_items (template_id, position, title) VALUES (#{templateId}, #{position}, #{title})")
    void insertItem(@Param("templateId") long templateId, @Param("position") int position,
                    @Param("title") String title);

    @Delete("DELETE FROM todo_templates WHERE id = #{id} AND user_id = #{ownerId}")
    int delete(@Param("id") long id, @Param("ownerId") long ownerId);
}
