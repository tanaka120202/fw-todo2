package com.example.todoapp2;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

import jakarta.validation.Valid;

/**
 * Thymeleafを使うToDo画面、登録・編集・削除の確認画面、およびログイン画面の要求を処理します。画面フォームの入力は {@link Todo} に割り当てます。
 *
 * @author fw-todo2 contributors
 * @version 0.0.1-SNAPSHOT
 * @since 0.0.1
 * @see TodoService
 * @see Todo
 * @see com.example.todoapp2.api.TodoApiController
 */
@Controller
public class HomeController {
    private final TodoService todoService;
    private final SmartDateParser dateParser;

    /**
     * 画面操作に必要なToDoサービスを設定します。
     *
     * @param todoService ToDoの読み書きを行うサービス
     * @param dateParser 自然言語で入力した期限を変換するサービス
     */
    public HomeController(TodoService todoService, SmartDateParser dateParser) {
        this.todoService = todoService;
        this.dateParser = dateParser;
    }

    /**
     * アプリのトップ画面を表示します。
     *
     * @return トップ画面のビュー名 {@code index}
     */
    @GetMapping("/")
    public String index() {
        return "index";
    }

    /**
     * ログインフォームを表示します。認証はSpring Securityが担当します。
     *
     * @return ログイン画面のビュー名 {@code login}
     */
    @GetMapping("/login")
    public String login() {
        return "login";
    }

    /**
     * 絞り込みと並び順を適用したToDo一覧を表示します。
     *
     * @param keyword タイトル検索文字列
     * @param category 選択されたカテゴリー
     * @param order {@code manual} は手動順、{@code desc} は期限の降順、それ以外は期限の昇順
     * @param model 検索結果や表示値を保持する画面モデル
     * @param account 現在ログインしているアカウント
     * @return 一覧画面のビュー名 {@code todos}
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     */
    @GetMapping("/todos")
    public String todos(@RequestParam(name = "keyword", defaultValue = "") String keyword,
                        @RequestParam(name = "category", defaultValue = "") String category,
                        @RequestParam(name = "order", defaultValue = "asc") String order,
                        Model model, @AuthenticationPrincipal AccountPrincipal account) {
        String sortOrder = "manual".equals(order) || "desc".equals(order) ? order : "asc";
        model.addAttribute("todos", todoService.search(keyword, category, sortOrder));
        model.addAttribute("keyword", keyword);
        model.addAttribute("category", category);
        model.addAttribute("order", sortOrder);
        model.addAttribute("canReorder", "manual".equals(sortOrder) && keyword.isEmpty() && category.isEmpty());
        model.addAttribute("admin", account.isAdmin());
        return "todos";
    }

    /**
     * ToDoの新規登録フォームを表示します。
     *
     * @param todo 画面から受け取った入力内容
     * @return 登録画面のビュー名 {@code create}
     */
    @GetMapping("/todos/new")
    public String create(@ModelAttribute("todo") Todo todo) {
        return "create";
    }

    /**
     * 登録入力を検証し、問題がなければ確認画面を表示します。
     *
     * @param todo 画面から受け取った入力内容
     * @param bindingResult 入力チェックの結果
     * @return 入力誤りがあれば登録画面、それ以外は登録確認画面のビュー名
     */
    @PostMapping("/todos/confirm")
    public String confirm(@Valid @ModelAttribute("todo") Todo todo, BindingResult bindingResult) {
        parseDueDate(todo, bindingResult);
        if (bindingResult.hasErrors()) {
            return "create";
        }
        return "create-confirm";
    }

    /**
     * 登録確認画面から入力済みの値を維持して登録フォームへ戻ります。
     *
     * @param todo 画面から受け取った入力内容
     * @return 登録画面のビュー名 {@code create}
     */
    @PostMapping("/todos/new")
    public String rewrite(@ModelAttribute("todo") Todo todo) {
        return "create";
    }

    /**
     * 確認済みのToDoを登録して一覧へ戻ります。
     *
     * @param todo 画面から受け取った入力内容
     * @param redirectAttributes 遷移先に通知メッセージを渡す属性
     * @return ToDo一覧へのリダイレクト指定
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     * @throws org.springframework.dao.DataAccessException ToDoや監査履歴のデータベース操作に失敗した場合
     */
    @PostMapping("/todos")
    public String store(@ModelAttribute("todo") Todo todo, BindingResult bindingResult,
                        RedirectAttributes redirectAttributes) {
        parseDueDate(todo, bindingResult);
        if (bindingResult.hasErrors()) return "create";
        todoService.create(todo);
        redirectAttributes.addFlashAttribute("message", "todo.created");
        return "redirect:/todos";
    }

    /**
     * 対象のToDoを取得して編集フォームを表示します。
     *
     * @param id 操作対象のToDo ID
     * @param model 検索結果や表示値を保持する画面モデル
     * @return 編集画面のビュー名 {@code edit}
     * @throws TodoNotFoundException 対象のToDoが存在しないか、操作権限がない場合
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     */
    @GetMapping("/todos/{id}/edit")
    public String edit(@PathVariable("id") Long id, Model model) {
        Todo todo = todoService.findById(id);
        if (todo == null) {
            throw new TodoNotFoundException();
        }
        model.addAttribute("todo", todo);
        return "edit";
    }

    /**
     * 編集入力を検証し、有効な場合は編集確認画面を表示します。
     *
     * @param id 操作対象のToDo ID
     * @param todo 画面から受け取った入力内容
     * @param bindingResult 入力チェックの結果
     * @return 入力誤りがあれば編集画面、それ以外は編集確認画面のビュー名
     */
    @PostMapping("/todos/{id}/confirm")
    public String confirmEdit(@PathVariable("id") Long id, @Valid @ModelAttribute("todo") Todo todo, BindingResult bindingResult) {
        todo.setId(id);
        parseDueDate(todo, bindingResult);
        if (bindingResult.hasErrors()) {
            return "edit";
        }
        return "edit-confirm";
    }

    /**
     * 編集確認画面から入力済みの値を維持して編集フォームへ戻ります。
     *
     * @param id 操作対象のToDo ID
     * @param todo 画面から受け取った入力内容
     * @return 編集画面のビュー名 {@code edit}
     */
    @PostMapping("/todos/{id}/edit")
    public String rewriteEdit(@PathVariable("id") Long id, @ModelAttribute("todo") Todo todo) {
        todo.setId(id);
        return "edit";
    }

    /**
     * パスで指定されたToDoに編集内容を保存します。
     *
     * @param id 操作対象のToDo ID
     * @param todo 画面から受け取った入力内容
     * @param redirectAttributes 遷移先に通知メッセージを渡す属性
     * @return ToDo一覧へのリダイレクト指定
     * @throws TodoNotFoundException 対象のToDoが存在しないか、操作権限がない場合
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     * @throws org.springframework.dao.DataAccessException ToDoや監査履歴のデータベース操作に失敗した場合
     */
    @PostMapping("/todos/{id}")
    public String update(@PathVariable("id") Long id, @ModelAttribute("todo") Todo todo,
                         BindingResult bindingResult, RedirectAttributes redirectAttributes) {
        todo.setId(id);
        parseDueDate(todo, bindingResult);
        if (bindingResult.hasErrors()) return "edit";
        int updated = todoService.update(todo);
        if (updated == 0) {
            throw new TodoNotFoundException();
        }
        redirectAttributes.addFlashAttribute("message", "todo.updated");
        return "redirect:/todos";
    }

    /**
     * 対象のToDoを取得し、削除確認画面を表示します。
     *
     * @param id 操作対象のToDo ID
     * @param model 検索結果や表示値を保持する画面モデル
     * @return 削除確認画面のビュー名 {@code delete}
     * @throws TodoNotFoundException 対象のToDoが存在しないか、操作権限がない場合
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     */
    @GetMapping("/todos/{id}/delete")
    public String confirmDelete(@PathVariable("id") Long id, Model model) {
        Todo todo = todoService.findById(id);
        if (todo == null) {
            throw new TodoNotFoundException();
        }
        model.addAttribute("todo", todo);
        return "delete";
    }

    /**
     * 指定されたToDoを削除します。
     *
     * @param id 操作対象のToDo ID
     * @param redirectAttributes 遷移先に通知メッセージを渡す属性
     * @return ToDo一覧へのリダイレクト指定
     * @throws TodoNotFoundException 対象のToDoが存在しないか、操作権限がない場合
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     * @throws org.springframework.dao.DataAccessException ToDoや監査履歴のデータベース操作に失敗した場合
     */
    @PostMapping("/todos/{id}/delete")
    public String delete(@PathVariable("id") Long id, RedirectAttributes redirectAttributes) {
        int deleted = todoService.delete(id);
        if (deleted == 0) {
            throw new TodoNotFoundException();
        }
        redirectAttributes.addFlashAttribute("message", "todo.deleted");
        return "redirect:/todos";
    }

    private void parseDueDate(Todo todo, BindingResult bindingResult) {
        if (todo.getDueDateText() == null || todo.getDueDateText().isBlank()) return;
        var date = dateParser.parse(todo.getDueDateText());
        if (date.isEmpty()) {
            bindingResult.rejectValue("dueDateText", "date.invalid");
        } else {
            todo.setDueDate(date.get());
        }
    }

    /**
     * 選択されたIDから操作できるToDoの完了状態を一括設定します。
     *
     * @param ids 選択されたToDoのID一覧。未選択の場合は {@code null} または空の一覧
     * @param completed 設定する完了状態
     * @param redirectAttributes 遷移先に通知メッセージを渡す属性
     * @return ToDo一覧へのリダイレクト指定
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     * @throws org.springframework.dao.DataAccessException ToDoや監査履歴のデータベース操作に失敗した場合
     */
    @PostMapping("/todos/status")
    public String updateSelectedStatuses(@RequestParam(name = "ids", required = false) List<Long> ids,
                                         @RequestParam("completed") boolean completed,
                                         RedirectAttributes redirectAttributes) {
        if (ids == null || ids.isEmpty()) {
            redirectAttributes.addFlashAttribute("message", "todo.bulk.select.required");
        } else {
            int count = todoService.updateStatuses(ids, completed);
            redirectAttributes.addFlashAttribute("message", completed ? "todo.bulk.completed" : "todo.bulk.reopened");
            redirectAttributes.addFlashAttribute("messageCount", count);
        }
        return "redirect:/todos";
    }

    /** 選択されたIDから操作できるToDoだけを一括削除します。 */
    @PostMapping("/todos/delete")
    public String deleteSelected(@RequestParam(name = "ids", required = false) List<Long> ids,
                                 RedirectAttributes redirectAttributes) {
        if (ids != null && !ids.isEmpty()) {
            todoService.deleteByIds(ids);
            redirectAttributes.addFlashAttribute("message", "todo.bulk.deleted");
        }
        return "redirect:/todos";
    }
}
