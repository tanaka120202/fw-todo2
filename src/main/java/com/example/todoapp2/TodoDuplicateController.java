package com.example.todoapp2;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class TodoDuplicateController {
    private final TodoDuplicateService service;

    public TodoDuplicateController(TodoDuplicateService service) {
        this.service = service;
    }

    @PostMapping("/todo/{id}/duplicate")
    public String duplicate(@PathVariable("id") long id,
                            @RequestParam(name = "includeSubtasks", defaultValue = "false") boolean includeSubtasks,
                            @AuthenticationPrincipal AccountPrincipal account) {
        long copyId = service.duplicate(id, includeSubtasks, account);
        return "redirect:/todos/" + copyId;
    }
}
