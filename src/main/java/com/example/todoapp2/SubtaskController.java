package com.example.todoapp2;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;

@Controller
@RequestMapping("/todos/{parentId}")
public class SubtaskController {
    private final SubtaskService subtasks;
    private final DependencyService dependencies;

    public SubtaskController(SubtaskService subtasks, DependencyService dependencies) {
        this.subtasks = subtasks;
        this.dependencies = dependencies;
    }

    @GetMapping
    public String details(@PathVariable long parentId, @AuthenticationPrincipal AccountPrincipal actor, Model model) {
        model.addAttribute("form", new SubtaskForm(""));
        return showDetails(parentId, actor, model);
    }

    @PostMapping("/subtasks")
    public String add(@PathVariable long parentId, @AuthenticationPrincipal AccountPrincipal actor,
                      @Valid @ModelAttribute("form") SubtaskForm form, BindingResult result, Model model) {
        if (result.hasErrors()) {
            return showDetails(parentId, actor, model);
        }
        subtasks.add(parentId, form.title(), actor);
        return "redirect:/todos/{parentId}";
    }

    @PostMapping("/subtasks/{childId}/toggle")
    public String toggle(@PathVariable long parentId, @PathVariable long childId,
                         @AuthenticationPrincipal AccountPrincipal actor) {
        subtasks.toggle(parentId, childId, actor);
        return "redirect:/todos/{parentId}";
    }

    @PostMapping("/subtasks/{childId}/delete")
    public String delete(@PathVariable long parentId, @PathVariable long childId,
                         @AuthenticationPrincipal AccountPrincipal actor) {
        subtasks.delete(parentId, childId, actor);
        return "redirect:/todos/{parentId}";
    }

    private String showDetails(long parentId, AccountPrincipal actor, Model model) {
        model.addAttribute("details", subtasks.details(parentId, actor));
        model.addAttribute("dependencyBlocked", dependencies.isBlocked(parentId, actor));
        return "todo-detail";
    }

    public record SubtaskForm(
            @NotBlank(message = "{validation.title.required}")
            @Size(max = 255, message = "{validation.title.size}") String title) {
        public SubtaskForm {
            title = title == null ? "" : title.strip();
        }
    }
}
