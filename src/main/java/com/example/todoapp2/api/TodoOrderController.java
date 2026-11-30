package com.example.todoapp2.api;

import java.util.List;
import java.util.Locale;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import org.springframework.context.MessageSource;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.example.todoapp2.AccountPrincipal;
import com.example.todoapp2.TodoOrderService;

@RestController
public class TodoOrderController {
    private final TodoOrderService orders;
    private final MessageSource messages;

    public TodoOrderController(TodoOrderService orders, MessageSource messages) {
        this.orders = orders;
        this.messages = messages;
    }

    @PutMapping("/api/todo/reorder")
    public TodoApiResponse<Void> reorder(@Valid @RequestBody OrderRequest request,
                                         @AuthenticationPrincipal AccountPrincipal actor, Locale locale) {
        orders.reorder(request.ids(), actor);
        return new TodoApiResponse<>(true, messages.getMessage("sort.saved", null, locale), null);
    }

    public record OrderRequest(@NotEmpty List<@NotNull @Positive Long> ids) {
    }
}
