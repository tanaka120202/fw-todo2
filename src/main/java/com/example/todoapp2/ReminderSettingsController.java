package com.example.todoapp2;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class ReminderSettingsController {
    private final ReminderMapper reminders;

    public ReminderSettingsController(ReminderMapper reminders) {
        this.reminders = reminders;
    }

    @GetMapping("/settings/reminders")
    public String settings(@AuthenticationPrincipal AccountPrincipal actor, Model model) {
        model.addAttribute("settings", new Settings(reminders.findEmail(actor.getId())));
        return "reminder-settings";
    }

    @PostMapping("/settings/reminders")
    public String update(@Valid @ModelAttribute("settings") Settings settings, BindingResult result,
                         @AuthenticationPrincipal AccountPrincipal actor, RedirectAttributes redirect) {
        if (result.hasErrors()) {
            return "reminder-settings";
        }
        reminders.saveEmail(actor.getId(), settings.email().isEmpty() ? null : settings.email());
        redirect.addFlashAttribute("saved", true);
        return "redirect:/settings/reminders";
    }

    public record Settings(
            @Email(message = "{reminder.email.invalid}")
            @Size(max = 254, message = "{reminder.email.size}")
            String email) {
        public Settings {
            email = email == null ? "" : email.strip();
        }
    }
}
