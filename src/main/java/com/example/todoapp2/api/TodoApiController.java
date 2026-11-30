package com.example.todoapp2.api;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;

import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.todoapp2.Todo;
import com.example.todoapp2.TodoNotFoundException;
import com.example.todoapp2.TodoService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/**
 * ToDoのJSON APIを提供します。{@code /api/todo} は共通形式 {@link TodoApiResponse} を使い、{@code /api/todos} は既存画面との互換形式を使います。
 *
 * @author fw-todo2 contributors
 * @version 0.0.1-SNAPSHOT
 * @since 0.0.1
 * @see TodoService
 * @see TodoRequest
 * @see TodoDto
 */
@RestController
public class TodoApiController {
    /**
     * 共通形式を使うToDo APIの基点パスです。
     */
    public static final String BASE_PATH = "/api/todo";
    private static final String LEGACY_PATH = "/api/todos";

    private final TodoService todoService;

    private final MessageSource messages;

    /**
     * APIの処理に使うサービスと翻訳メッセージの取得元を設定します。
     *
     * @param todoService ToDoの読み書きを行うサービス
     * @param messages 応答メッセージの翻訳を取得するメッセージソース
     */
    public TodoApiController(TodoService todoService, MessageSource messages) {
        this.todoService = todoService;
        this.messages = messages;
    }

    /**
     * 条件と権限に一致するToDo一覧を取得します。
     *
     * @param httpRequest コンテキストパスとAPIの経路を判定するHTTPリクエスト
     * @param keyword タイトルに含まれる文字列。空文字列または {@code null} で指定なし
     * @param category カテゴリーの完全一致条件。空文字列または {@code null} で指定なし
     * @param order 期限の並び順。{@code desc} が降順、それ以外は昇順
     * @param from 検索開始日（当日を含む）。{@code null} の場合は下限なし
     * @param to 検索終了日（当日を含む）。{@code null} の場合は上限なし
     * @return ToDo一覧を含む {@code 200 OK} 応答
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     */
    @GetMapping(value = {BASE_PATH, LEGACY_PATH}, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> todos(HttpServletRequest httpRequest,
            @RequestParam(name = "keyword", defaultValue = "") String keyword,
            @RequestParam(name = "category", defaultValue = "") String category,
            @RequestParam(name = "order", defaultValue = "asc") String order,
            @RequestParam(name = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        List<TodoDto> todos = todoService.search(keyword, category, order, from, to).stream()
                .map(TodoDto::from)
                .toList();
        return ResponseEntity.ok(successBody(httpRequest, "api.list", todos));
    }

    /**
     * 指定されたToDoを取得します。
     *
     * @param id 操作対象のToDo ID
     * @param httpRequest コンテキストパスとAPIの経路を判定するHTTPリクエスト
     * @return ToDoを含む {@code 200 OK} 応答
     * @throws TodoNotFoundException 対象のToDoが存在しないか、操作権限がない場合
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     */
    @GetMapping({BASE_PATH + "/{id}", LEGACY_PATH + "/{id}"})
    public ResponseEntity<?> get(@PathVariable("id") Long id, HttpServletRequest httpRequest) {
        Todo todo = todoService.findById(id);
        if (todo == null) {
            throw new TodoNotFoundException();
        }
        return ResponseEntity.ok(successBody(httpRequest, "api.get", TodoDto.from(todo)));
    }

    /**
     * JSON入力からToDoを新規登録します。
     *
     * @param request 登録時のJSON入力を検証した結果
     * @param httpRequest コンテキストパスとAPIの経路を判定するHTTPリクエスト
     * @return 保存したToDoと {@code Location} ヘッダーを含む {@code 201 Created} 応答
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     * @throws org.springframework.dao.DataAccessException ToDoや監査履歴のデータベース操作に失敗した場合
     */
    @PostMapping({BASE_PATH, LEGACY_PATH})
    public ResponseEntity<?> create(@Valid @RequestBody TodoRequest request, HttpServletRequest httpRequest) {
        Todo todo = request.toTodo();
        todoService.create(todo);
        Long id = todo.getId();
        Todo saved = todoService.findById(id);
        return ResponseEntity.created(todoUri(httpRequest, id))
                .body(successBody(httpRequest, "api.create", TodoDto.from(saved)));
    }

    /**
     * パスで指定されたToDoを更新します。
     *
     * @param id 操作対象のToDo ID
     * @param request 更新時のJSON入力を検証した結果。完了状態の省略は未完了として扱う
     * @param httpRequest コンテキストパスとAPIの経路を判定するHTTPリクエスト
     * @return 保存したToDoを含む {@code 200 OK} 応答
     * @throws TodoNotFoundException 対象のToDoが存在しないか、操作権限がない場合
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     * @throws org.springframework.dao.DataAccessException ToDoや監査履歴のデータベース操作に失敗した場合
     */
    @PutMapping({BASE_PATH + "/{id}", LEGACY_PATH + "/{id}"})
    public ResponseEntity<?> update(@PathVariable("id") Long id, @Valid @RequestBody TodoRequest request,
                                    HttpServletRequest httpRequest) {
        if (todoService.findById(id) == null) {
            throw new TodoNotFoundException();
        }
        Todo todo = request.toTodo();
        todo.setId(id);
        todo.setCompleted(Boolean.TRUE.equals(request.completed()));
        todoService.update(todo);
        Todo saved = todoService.findById(id);
        if (saved == null) {
            throw new TodoNotFoundException();
        }
        return ResponseEntity.ok(successBody(httpRequest, "api.update", TodoDto.from(saved)));
    }

    /**
     * 指定されたToDoを削除します。
     *
     * @param id 操作対象のToDo ID
     * @param httpRequest 現在のHTTPリクエスト
     * @return 本文のない {@code 204 No Content} 応答
     * @throws TodoNotFoundException 対象のToDoが存在しないか、操作権限がない場合
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     * @throws org.springframework.dao.DataAccessException ToDoや監査履歴のデータベース操作に失敗した場合
     */
    @DeleteMapping({BASE_PATH + "/{id}", LEGACY_PATH + "/{id}"})
    public ResponseEntity<?> delete(@PathVariable("id") Long id, HttpServletRequest httpRequest) {
        if (todoService.delete(id) == 0) {
            throw new TodoNotFoundException();
        }
        return ResponseEntity.noContent().build();
    }

    private Object successBody(HttpServletRequest request, String messageKey, Object data) {
        return usesEnvelope(request)
                ? new TodoApiResponse<>(true, messages.getMessage(messageKey, null, LocaleContextHolder.getLocale()), data)
                : data;
    }

    private boolean usesEnvelope(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return path.equals(BASE_PATH) || path.startsWith(BASE_PATH + "/");
    }

    private URI todoUri(HttpServletRequest request, Long id) {
        String path = usesEnvelope(request) ? BASE_PATH : LEGACY_PATH;
        return URI.create(request.getContextPath() + path + "/" + id);
    }
}
