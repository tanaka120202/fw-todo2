package com.example.todoapp2;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class TodoMergeController {
    private final TodoService todos;
    private final TodoMergeService merges;

    public TodoMergeController(TodoService todos, TodoMergeService merges) {
        this.todos = todos;
        this.merges = merges;
    }

    @GetMapping("/todos/merge")
    public String form(@ModelAttribute("selection") Selection selection,
                       @AuthenticationPrincipal AccountPrincipal actor, Model model) {
        return showForm(actor, model);
    }

    @PostMapping("/todos/merge/confirm")
    public String confirm(@Valid @ModelAttribute("selection") Selection selection, BindingResult result,
                          @AuthenticationPrincipal AccountPrincipal actor, Model model) {
        if (result.hasErrors()) return showForm(actor, model);
        try {
            model.addAttribute("preview", merges.preview(selection.targetId(), selection.sourceId(), actor));
            return "merge-confirm";
        } catch (TodoMergeService.SameTaskException same) {
            result.reject("merge.same");
        } catch (DependencyService.CycleException cycle) {
            result.reject("merge.cycle");
        }
        return showForm(actor, model);
    }

    @PostMapping("/todos/merge")
    public String merge(@Valid @ModelAttribute("selection") Selection selection, BindingResult result,
                        @AuthenticationPrincipal AccountPrincipal actor, Model model, RedirectAttributes redirect) {
        if (result.hasErrors()) return showForm(actor, model);
        try {
            merges.merge(selection.targetId(), selection.sourceId(), actor);
            redirect.addFlashAttribute("message", "merge.success");
            return "redirect:/todos";
        } catch (TodoMergeService.SameTaskException same) {
            result.reject("merge.same");
        } catch (DependencyService.CycleException cycle) {
            result.reject("merge.cycle");
        }
        return showForm(actor, model);
    }

    private String showForm(AccountPrincipal actor, Model model) {
        model.addAttribute("todos", todos.search("", "", "manual", null, null, actor));
        return "merge";
    }

    public record Selection(@NotNull(message = "{merge.required}") @Positive(message = "{merge.required}") Long targetId,
                            @NotNull(message = "{merge.required}") @Positive(message = "{merge.required}") Long sourceId) {
    }
}
