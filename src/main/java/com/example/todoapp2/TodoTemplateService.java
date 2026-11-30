package com.example.todoapp2;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(rollbackFor = Exception.class)
public class TodoTemplateService {
    private final TodoTemplateMapper templates;
    private final TodoService todos;

    public TodoTemplateService(TodoTemplateMapper templates, TodoService todos) {
        this.templates = templates;
        this.todos = todos;
    }

    @Transactional(readOnly = true)
    public List<TodoTemplate> list(AccountPrincipal actor) {
        return templates.list(actor.getId());
    }

    public void create(AccountPrincipal actor, String name, String description, List<String> titles) {
        var template = new TodoTemplate();
        template.setName(name.strip());
        template.setDescription(description == null ? "" : description.strip());
        templates.insert(actor.getId(), template);
        for (int index = 0; index < titles.size(); index++) {
            templates.insertItem(template.getId(), index, titles.get(index).strip());
        }
    }

    public void delete(AccountPrincipal actor, long id) {
        if (templates.delete(id, actor.getId()) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    public void apply(AccountPrincipal actor, long id, String category) {
        if (templates.lock(id, actor.getId()) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        List<String> titles = templates.findTitles(id);
        if (titles.isEmpty()) {
            throw new IllegalStateException("Template has no tasks");
        }
        for (String title : titles) {
            var todo = new Todo();
            todo.setTitle(title);
            todo.setCategory(category);
            todo.setPriority(2);
            if (todos.create(todo) != 1) {
                throw new IllegalStateException("Template task could not be inserted");
            }
        }
    }
}
