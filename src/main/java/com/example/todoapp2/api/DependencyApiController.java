package com.example.todoapp2.api;

import java.util.Locale;

import com.example.todoapp2.AccountPrincipal;
import com.example.todoapp2.DependencyService;
import com.example.todoapp2.DependencyService.Graph;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import org.springframework.context.MessageSource;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/todo/{id}/dependencies")
public class DependencyApiController {
    private final DependencyService service;
    private final MessageSource messages;

    public DependencyApiController(DependencyService service, MessageSource messages) {
        this.service = service;
        this.messages = messages;
    }

    @GetMapping
    public TodoApiResponse<Graph> get(@PathVariable long id, @AuthenticationPrincipal AccountPrincipal actor, Locale locale) {
        return graph(id, actor, locale);
    }

    @PostMapping
    public ResponseEntity<TodoApiResponse<Graph>> add(@PathVariable long id, @Valid @RequestBody AddRequest request,
            @AuthenticationPrincipal AccountPrincipal actor, Locale locale) {
        boolean added = service.add(id, request.prerequisiteId(), actor);
        return ResponseEntity.status(added ? 201 : 200).body(graph(id, actor, locale));
    }

    @DeleteMapping("/{prerequisiteId}")
    public ResponseEntity<Void> remove(@PathVariable long id, @PathVariable long prerequisiteId,
            @AuthenticationPrincipal AccountPrincipal actor) {
        service.remove(id, prerequisiteId, actor);
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(DependencyService.CycleException.class)
    public ResponseEntity<TodoApiResponse<Void>> cycle(Locale locale) {
        return ResponseEntity.status(409).body(new TodoApiResponse<>(false,
                messages.getMessage("dependency.cycle", null, locale), null));
    }

    private TodoApiResponse<Graph> graph(long id, AccountPrincipal actor, Locale locale) {
        return new TodoApiResponse<>(true, messages.getMessage("dependency.loaded", null, locale), service.get(id, actor));
    }

    public record AddRequest(@NotNull(message = "{dependency.required}")
                             @Positive(message = "{dependency.required}") Long prerequisiteId) {
    }
}
