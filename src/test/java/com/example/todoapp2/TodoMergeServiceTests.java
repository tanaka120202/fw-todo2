package com.example.todoapp2;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TodoMergeServiceTests {
    @Mock TodoMapper todos;
    @Mock TodoMergeMapper merges;
    @Mock TagMapper tags;
    @Mock TodoAttachmentMapper attachments;
    @Mock DependencyMapper dependencies;
    @Mock DependencyService dependencyService;
    @Mock TodoChangeMapper changes;
    @Mock TodoAuditService audit;
    @InjectMocks TodoMergeService service;

    @Test
    void usesSourceValuesWhenTargetNotesPriorityAndDateAreEmpty() {
        Todo target = task(1L, true);
        target.setDetail(" ");
        Todo source = task(2L, true);
        source.setDetail("Source notes");
        source.setPriority(1);
        source.setDueDate(LocalDate.of(2026, 12, 25));
        prepare(target, source);

        Todo result = service.preview(1L, 2L, actor()).result();
        assertThat(result.getDetail()).isEqualTo("Source notes");
        assertThat(result.getPriority()).isEqualTo(1);
        assertThat(result.getDueDate()).isEqualTo(source.getDueDate());
        assertThat(result.getCompleted()).isTrue();
    }

    @Test
    void keepsEarlierTargetDateAndHandlesUnspecifiedSourceValues() {
        Todo target = task(1L, true);
        target.setDetail("Target notes");
        target.setPriority(2);
        target.setDueDate(LocalDate.of(2026, 12, 25));
        Todo source = task(2L, false);
        prepare(target, source);

        Todo result = service.preview(1L, 2L, actor()).result();
        assertThat(result.getDetail()).isEqualTo("Target notes");
        assertThat(result.getPriority()).isEqualTo(2);
        assertThat(result.getDueDate()).isEqualTo(target.getDueDate());
        assertThat(result.getCompleted()).isFalse();
    }

    @Test
    void derivesCompletionFromAllSubtasks() {
        Todo target = task(1L, false);
        Todo source = task(2L, false);
        prepare(target, source);
        when(todos.findSubtasks(1L)).thenReturn(List.of(task(3L, true)));
        when(todos.findSubtasks(2L)).thenReturn(List.of(task(4L, true)));

        var preview = service.preview(1L, 2L, actor());
        assertThat(preview.result().getCompleted()).isTrue();
        assertThat(preview.result().getDueDate()).isNull();
        assertThat(preview.result().getDetail()).isNull();
        assertThat(preview.subtaskCount()).isEqualTo(2);
    }

    private void prepare(Todo target, Todo source) {
        when(todos.findById(1L, 7L)).thenReturn(target);
        when(todos.findById(2L, 7L)).thenReturn(source);
    }

    private Todo task(long id, boolean completed) {
        Todo todo = new Todo();
        todo.setId(id);
        todo.setTitle("Task " + id);
        todo.setCompleted(completed);
        return todo;
    }

    private AccountPrincipal actor() {
        UserAccount user = new UserAccount();
        user.setId(7L);
        user.setUsername("merge-unit-test");
        user.setPasswordHash("unused-test-hash");
        user.setRole(UserAccount.Role.USER);
        user.setEnabled(true);
        return new AccountPrincipal(user);
    }
}
