package com.example.todoapp2;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TodoDuplicateService {
    private final TodoMapper mapper;
    private final TodoService todos;

    public TodoDuplicateService(TodoMapper mapper, TodoService todos) {
        this.mapper = mapper;
        this.todos = todos;
    }

    @Transactional(rollbackFor = Exception.class)
    public long duplicate(long id, boolean includeSubtasks, AccountPrincipal account) {
        Long ownerId = account.isAdmin() ? null : account.getId();
        if (mapper.lockIds(List.of(id), ownerId).isEmpty()) {
            throw new TodoNotFoundException();
        }
        Todo source = todos.findById(id, account);
        Todo copy = new Todo();
        String title = source.getTitle();
        int titleLength = Math.min(title.codePointCount(0, title.length()), 250);
        copy.setTitle(title.substring(0, title.offsetByCodePoints(0, titleLength)) + "（コピー）");
        copy.setDetail(source.getDetail());
        copy.setCategory(source.getCategory());
        copy.setPriority(source.getPriority());
        copy.setDueDate(source.getDueDate());
        copy.setCompleted(false);
        copy.setTagNames(source.getTagNames());
        if (todos.create(copy) != 1) {
            throw new IllegalStateException("ToDo duplication failed");
        }
        if (includeSubtasks) {
            mapper.copySubtasks(id, copy.getId());
        }
        return copy.getId();
    }
}
