package com.example.todoapp2.api;

import java.time.LocalDate;

import com.example.todoapp2.Todo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * ToDoの登録・更新APIが受け取るJSON入力モデルです。Jakarta Validationで必須項目と文字数を検証し、保存前に {@link Todo} に変換します。
 *
 * @param title やることのタイトル（必須、255文字まで）
 * @param detail 任意のメモ（255文字まで）
 * @param category カテゴリー（必須、255文字まで）
 * @param priority 優先度（必須）
 * @param dueDate 任意の期限
 * @param completed 任意の完了状態
 * @author fw-todo2 contributors
 * @version 0.0.1-SNAPSHOT
 * @since 0.0.1
 * @see TodoApiController
 * @see Todo
 */
public record TodoRequest(
        @NotBlank(message = "{validation.title.required}")
        @Size(max = 255, message = "{validation.title.size}")
        String title,

        @Size(max = 255, message = "{validation.detail.size}")
        String detail,

        @NotBlank(message = "{validation.category.required}")
        @Size(max = 255, message = "{validation.category.size}")
        String category,

        @NotNull(message = "{validation.priority.required}")
        Integer priority,

        LocalDate dueDate,
        Boolean completed) {

    /**
     * 入力値を保存処理で使う {@link Todo} に変換します。
     *
     * @return 入力値を設定した新しいToDo
     */
    public Todo toTodo() {
        Todo todo = new Todo();
        todo.setTitle(title);
        todo.setDetail(detail);
        todo.setCategory(category);
        todo.setPriority(priority);
        todo.setDueDate(dueDate);
        todo.setCompleted(completed);
        return todo;
    }
}
