package com.example.todoapp2;

import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface AuditLogMapper {
    @Insert("""
            INSERT INTO audit_logs (action, entity_type, entity_id, user_id, old_value, ip_address, outcome)
            VALUES (#{action}, #{entityType}, #{entityId,jdbcType=BIGINT}, #{userId,jdbcType=BIGINT},
                    #{oldValue,jdbcType=VARCHAR}, #{ipAddress,jdbcType=VARCHAR}, #{outcome})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(AuditLog log);

    @Update("""
            UPDATE audit_logs SET entity_id = #{entityId,jdbcType=BIGINT},
                old_value = #{oldValue,jdbcType=VARCHAR},
                new_value = #{newValue,jdbcType=VARCHAR}, outcome = #{outcome}
            WHERE id = #{id}
            """)
    void finish(AuditLog log);

    @Select("""
            <script>
            SELECT id, action, entity_type, entity_id, user_id, old_value, new_value, ip_address, outcome, created_at
            FROM audit_logs
            <where>
                <if test="action != null">AND action = #{action}</if>
                <if test="userId != null">AND user_id = #{userId}</if>
                <if test="entityId != null">AND entity_id = #{entityId}</if>
            </where>
            ORDER BY id DESC LIMIT 100
            </script>
            """)
    List<AuditLog> search(@Param("action") String action, @Param("userId") Long userId,
                          @Param("entityId") Long entityId);
}
