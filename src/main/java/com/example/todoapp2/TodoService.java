package com.example.todoapp2;

import java.time.LocalDate;
import java.util.List;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.extern.slf4j.Slf4j;

/**
 * ログイン中または明示的に指定されたアカウントの権限に従い、ToDoの検索・登録・編集・削除を行うサービスです。更新処理ではToDoと操作履歴をまとめて保存し、監査記録は別のトランザクションで保存します。
 *
 * @author fw-todo2 contributors
 * @version 0.0.1-SNAPSHOT
 * @since 0.0.1
 * @see TodoMapper
 * @see TodoAuditService
 * @see Auditable
 */
@Slf4j
@Service
@Transactional(rollbackFor = Exception.class)
public class TodoService {
    private final TodoMapper todoMapper;

    private final TodoChangeMapper changes;
    private final TodoAuditService audit;
    private final TodoAttachmentService attachments;
    private final TagService tags;

    /**
     * ToDoの操作と関連データの処理に必要なサービスを組み立てます。
     *
     * @param todoMapper ToDoを読み書きするマッパー
     * @param changes 確定した変更履歴を記録するマッパー
     * @param audit 操作の試行を独立して記録するサービス
     * @param attachments 添付ファイルの削除を予約するサービス
     * @param tags タグの関連付けを保存するサービス
     */
    public TodoService(TodoMapper todoMapper, TodoChangeMapper changes, TodoAuditService audit,
                       TodoAttachmentService attachments, TagService tags) {
        this.todoMapper = todoMapper;
        this.changes = changes;
        this.audit = audit;
        this.attachments = attachments;
        this.tags = tags;
    }

    /**
     * ログイン中のアカウントが閲覧できるToDoを、期限の範囲を指定せず検索します。
     *
     * @param keyword タイトルに含まれる文字列。空文字列または {@code null} で指定なし
     * @param category カテゴリーの完全一致条件。空文字列または {@code null} で指定なし
     * @param order 期限の並び順。{@code desc} が降順、それ以外は昇順
     * @return 条件に一致したToDoの一覧。該当がなければ空の一覧
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     * @throws org.springframework.dao.DataAccessException ToDoや監査履歴のデータベース操作に失敗した場合
     */
    @Transactional(readOnly = true)
    public List<Todo> search(String keyword, String category, String order) {
        return search(keyword, category, order, null, null);
    }

    /**
     * ログイン中のアカウントが閲覧できるToDoを、指定された期限の範囲で検索します。
     *
     * @param keyword タイトルに含まれる文字列。空文字列または {@code null} で指定なし
     * @param category カテゴリーの完全一致条件。空文字列または {@code null} で指定なし
     * @param order 期限の並び順。{@code desc} が降順、それ以外は昇順
     * @param from 検索開始日（当日を含む）。{@code null} の場合は下限なし
     * @param to 検索終了日（当日を含む）。{@code null} の場合は上限なし
     * @return 条件に一致したToDoの一覧。該当がなければ空の一覧
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     * @throws org.springframework.dao.DataAccessException ToDoや監査履歴のデータベース操作に失敗した場合
     */
    @Transactional(readOnly = true)
    public List<Todo> search(String keyword, String category, String order, LocalDate from, LocalDate to) {
        return search(keyword, category, order, from, to, currentAccount());
    }

    /**
     * 指定されたアカウントが閲覧できるToDoを検索します。一般ユーザーは自身のToDoに限定し、管理者は全件を対象にします。
     *
     * @param keyword タイトルに含まれる文字列。空文字列または {@code null} で指定なし
     * @param category カテゴリーの完全一致条件。空文字列または {@code null} で指定なし
     * @param order 期限の並び順。{@code desc} が降順、それ以外は昇順
     * @param from 検索開始日（当日を含む）。{@code null} の場合は下限なし
     * @param to 検索終了日（当日を含む）。{@code null} の場合は上限なし
     * @param account 閲覧権限の判定に使うアカウント
     * @return 条件に一致したToDoの一覧。該当がなければ空の一覧
     * @throws org.springframework.dao.DataAccessException ToDoや監査履歴のデータベース操作に失敗した場合
     */
    @Transactional(readOnly = true)
    public List<Todo> search(String keyword, String category, String order, LocalDate from, LocalDate to,
                             AccountPrincipal account) {
        return todoMapper.search(keyword, category, order, from, to, ownerId(account));
    }

    /**
     * ログイン中のアカウントが閲覧できるToDoをIDで取得します。
     *
     * @param id 操作対象のToDo ID
     * @return 取得したToDo。存在しないか、閲覧できない場合は {@code null}
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     * @throws org.springframework.dao.DataAccessException ToDoや監査履歴のデータベース操作に失敗した場合
     */
    @Transactional(readOnly = true)
    public Todo findById(Long id) {
        return findById(id, currentAccount());
    }

    /**
     * 指定されたアカウントが閲覧できるToDoをIDで取得します。
     *
     * @param id 操作対象のToDo ID
     * @param account 閲覧権限の判定に使うアカウント
     * @return 取得したToDo。存在しないか、閲覧できない場合は {@code null}
     * @throws org.springframework.dao.DataAccessException ToDoや監査履歴のデータベース操作に失敗した場合
     */
    @Transactional(readOnly = true)
    public Todo findById(Long id, AccountPrincipal account) {
        Todo todo = todoMapper.findById(id, ownerId(account));
        if (todo != null) {
            todo.setTagNames(tags.findNames(id));
        }
        return todo;
    }

    /**
     * ログイン中のアカウントを所有者としてToDoを登録します。自動採番されたIDは引数に反映されます。
     *
     * @param todo 登録するToDo
     * @return 登録した行数
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     * @throws org.springframework.dao.DataAccessException ToDoや監査履歴のデータベース操作に失敗した場合
     */
    @Auditable(Auditable.Action.CREATE)
    public int create(Todo todo) {
        AccountPrincipal account = currentAccount();
        String operationId = audit.recordAttempt("CREATE", null);
        int result = todoMapper.insert(todo, account.getId());
        if (result > 0) {
            tags.save(todo.getId(), todo.getTagNames());
            changes.insertHistory(operationId, todo.getId(), "CREATE");
        }
        log.info("登録: id={}", todo.getId());
        return result;
    }

    /**
     * ログイン中のアカウントが編集できるToDoを更新します。
     *
     * @param todo 更新対象のIDと変更内容を保持するToDo
     * @return 更新した行数。対象行がなければ {@code 0}
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     * @throws org.springframework.dao.DataAccessException ToDoや監査履歴のデータベース操作に失敗した場合
     */
    @Auditable(Auditable.Action.UPDATE)
    public int update(Todo todo) {
        Long ownerId = ownerId(currentAccount());
        String operationId = audit.recordAttempt("UPDATE", todo.getId());
        if (!todoMapper.lockIds(List.of(todo.getId()), ownerId).isEmpty()) {
            List<Todo> children = todoMapper.findSubtasks(todo.getId());
            if (!children.isEmpty()) {
                todo.setCompleted(children.stream().allMatch(child -> Boolean.TRUE.equals(child.getCompleted())));
            }
        }
        int result = todoMapper.update(todo, ownerId);
        if (result > 0) {
            tags.save(todo.getId(), todo.getTagNames());
            changes.insertHistory(operationId, todo.getId(), "UPDATE");
            log.info("編集: id={}", todo.getId());
        }
        return result;
    }

    /**
     * ログイン中のアカウントが操作できるToDoを1件削除し、添付ファイル本体の削除をコミット後に予約します。
     *
     * @param id 操作対象のToDo ID
     * @return 削除した行数。対象行がなければ {@code 0}
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     * @throws org.springframework.dao.DataAccessException ToDoや監査履歴のデータベース操作に失敗した場合
     */
    @Auditable(Auditable.Action.DELETE)
    public int delete(Long id) {
        Long ownerId = ownerId(currentAccount());
        String operationId = audit.recordAttempt("DELETE", id);
        List<Long> deletableIds = todoMapper.lockIds(List.of(id), ownerId);
        if (deletableIds.isEmpty()) {
            return 0;
        }
        attachments.deleteFilesAfterCommit(deletableIds);
        int result = todoMapper.deleteById(id, ownerId);
        if (result > 0) {
            changes.insertHistory(operationId, id, "DELETE");
            log.info("削除: id={}", id);
        }
        return result;
    }

    /**
     * 指定されたIDから、ログイン中のアカウントが操作できるToDoだけをまとめて削除します。
     *
     * @param ids 削除対象のID一覧。空の一覧は削除対象なし
     * @return 削除した行数
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     * @throws org.springframework.dao.DataAccessException ToDoや監査履歴のデータベース操作に失敗した場合
     */
    @Auditable(Auditable.Action.BULK_DELETE)
    public int deleteByIds(List<Long> ids) {
        Long ownerId = ownerId(currentAccount());
        if (ids.isEmpty()) {
            return 0;
        }
        String operationId = audit.recordAttempt("BULK_DELETE", null);
        List<Long> deletableIds = todoMapper.lockIds(ids, ownerId);
        if (deletableIds.isEmpty()) {
            return 0;
        }
        attachments.deleteFilesAfterCommit(deletableIds);
        int deleted = todoMapper.deleteByIds(deletableIds, ownerId);
        for (Long id : deletableIds) {
            changes.insertHistory(operationId, id, "BULK_DELETE");
        }
        return deleted;
    }

    /**
     * アカウントの権限に対応する所有者検索条件を取得します。
     *
     * @param account 権限を判定するアカウント
     * @return 管理者の場合は {@code null}、一般ユーザーの場合はそのユーザーのID
     */
    private Long ownerId(AccountPrincipal account) {
        return account.isAdmin() ? null : account.getId();
    }

    /** 選択した操作可能な親タスクとサブタスクの状態をまとめて設定します。 */
    @Auditable(Auditable.Action.BULK_STATUS)
    public int updateStatuses(List<Long> ids, boolean completed) {
        Long ownerId = ownerId(currentAccount());
        if (ids.isEmpty()) {
            return 0;
        }
        String operationId = audit.recordAttempt("BULK_STATUS", null);
        List<Long> allowed = todoMapper.lockIds(ids, ownerId);
        if (allowed.isEmpty()) {
            return 0;
        }
        todoMapper.updateStatusByIds(allowed, completed, ownerId);
        todoMapper.updateSubtaskStatuses(allowed, completed);
        for (Long id : allowed) {
            changes.insertHistory(operationId, id, "BULK_STATUS");
        }
        return allowed.size();
    }

    /**
     * Spring Securityの現在の認証情報からアカウントを取得します。
     *
     * @return 現在のログインアカウント
     * @throws org.springframework.security.access.AccessDeniedException ログイン中のアカウントを取得できない場合
     */
    private AccountPrincipal currentAccount() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AccountPrincipal account) {
            return account;
        }
        throw new AccessDeniedException("ログインが必要です。");
    }
}
