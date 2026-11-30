package com.example.todoapp2;

import java.util.ArrayList;
import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/todo-templates")
public class TodoTemplateController {
    private static final int MAX_ITEMS = 30;
    private static final List<String> CATEGORIES = List.of("デザイン", "マーケティング", "プログラミング", "資格", "就職活動");

    private final TodoTemplateService templates;

    public TodoTemplateController(TodoTemplateService templates) {
        this.templates = templates;
    }

    @InitBinder("form")
    void limitItems(WebDataBinder binder) {
        binder.setAutoGrowCollectionLimit(MAX_ITEMS);
    }

    @GetMapping
    public String list(@AuthenticationPrincipal AccountPrincipal actor, Model model) {
        model.addAttribute("templates", templates.list(actor));
        model.addAttribute("categories", CATEGORIES);
        return "todo-templates";
    }

    @GetMapping("/new")
    public String form(Model model) {
        var form = new TemplateForm();
        form.getTitles().add("");
        model.addAttribute("form", form);
        return "todo-template-form";
    }

    @PostMapping
    public String create(@AuthenticationPrincipal AccountPrincipal actor,
                         @Valid @ModelAttribute("form") TemplateForm form, BindingResult result,
                         RedirectAttributes redirect) {
        if (result.hasErrors()) {
            if (form.getTitles().isEmpty()) {
                form.getTitles().add("");
            }
            return "todo-template-form";
        }
        templates.create(actor, form.getName(), form.getDescription(), form.getTitles());
        redirect.addFlashAttribute("message", "template.created");
        return "redirect:/todo-templates";
    }

    @PostMapping("/{id}/delete")
    public String delete(@AuthenticationPrincipal AccountPrincipal actor, @PathVariable long id,
                         RedirectAttributes redirect) {
        templates.delete(actor, id);
        redirect.addFlashAttribute("message", "template.deleted");
        return "redirect:/todo-templates";
    }

    @PostMapping("/{id}/apply")
    public String apply(@AuthenticationPrincipal AccountPrincipal actor, @PathVariable long id,
                        @RequestParam String category, RedirectAttributes redirect) {
        if (!CATEGORIES.contains(category)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        templates.apply(actor, id, category);
        redirect.addFlashAttribute("message", "template.applied");
        return "redirect:/todos";
    }

    @Data
    public static class TemplateForm {
        @NotBlank(message = "{template.name.required}")
        @Size(max = 100, message = "{template.name.size}")
        private String name;

        @Size(max = 500, message = "{template.description.size}")
        private String description;

        @Size(min = 1, max = MAX_ITEMS, message = "{template.items.size}")
        private List<@NotBlank(message = "{validation.title.required}")
                @Size(max = 255, message = "{validation.title.size}") String> titles = new ArrayList<>();
    }
}
