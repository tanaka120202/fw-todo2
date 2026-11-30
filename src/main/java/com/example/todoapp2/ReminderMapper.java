package com.example.todoapp2;

import java.time.LocalDate;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ReminderMapper {
    @Select("SELECT reminder_email FROM users WHERE id = #{id}")
    String findEmail(long id);

    @Update("UPDATE users SET reminder_email = #{email,jdbcType=VARCHAR} WHERE id = #{id} AND enabled = TRUE")
    void saveEmail(@Param("id") long id, @Param("email") String email);

    @Select("""
            SELECT u.reminder_email AS email, COUNT(*) AS due_count
            FROM users u JOIN todos t ON t.user_id = u.id
            WHERE u.enabled = TRUE AND u.reminder_email IS NOT NULL
              AND t.completed = FALSE AND t.due_date <= #{date}
            GROUP BY u.id, u.reminder_email
            """)
    List<ReminderRecipient> findDueRecipients(LocalDate date);
}
