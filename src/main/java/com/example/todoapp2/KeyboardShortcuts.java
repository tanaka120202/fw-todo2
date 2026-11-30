package com.example.todoapp2;

import java.util.List;
import java.util.Locale;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

@Component("keyboardShortcuts")
public class KeyboardShortcuts {
    private final MessageSource messages;

    public KeyboardShortcuts(MessageSource messages) {
        this.messages = messages;
    }

    public List<Shortcut> list(Locale locale) {
        return List.of(
                shortcut("Ctrl+N", "new", locale),
                shortcut("Ctrl+S", "save", locale),
                shortcut("Ctrl+F", "search", locale),
                shortcut("ArrowDown", "next", locale),
                shortcut("ArrowUp", "previous", locale),
                shortcut("Enter", "details", locale),
                shortcut("?", "help", locale),
                shortcut("Escape", "escape", locale));
    }

    private Shortcut shortcut(String key, String action, Locale locale) {
        return new Shortcut(key, action, messages.getMessage("shortcut." + action, null, locale));
    }

    public record Shortcut(String key, String action, String description) {
    }
}
