package com.example.todoapp2;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import lombok.Data;

/**
 * ToDoの識別子、内容、期限、完了状態、作成・更新日時を保持します。MyBatisでデータベースの行と対応付けられ、Thymeleaf画面では入力モデルも兼ねます。
 *
 * @author fw-todo2 contributors
 * @version 0.0.1-SNAPSHOT
 * @since 0.0.1
 * @see TodoMapper
 * @see HomeController
 * @see com.example.todoapp2.api.TodoRequest
 */
@Data
public class Todo {
    private Long id;
    private Long parentId;
    private List<@NotBlank(message = "{validation.tag.required}")
                 @Size(max = 100, message = "{validation.tag.size}") String> tagNames;
    @NotBlank(message = "{validation.title.required}")
    @Size(max = 255, message = "{validation.title.size}")
    private String title;
    @Size(max = 255, message = "{validation.detail.size}")
    private String detail;
    @NotBlank(message = "{validation.category.required}")
    private String category;
    @NotNull(message = "{validation.priority.required}")
    private Integer priority;
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate dueDate;
    private String dueDateText;
    private Boolean completed;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
