package com.example.todoapp2.api;

import java.util.List;
import java.util.Locale;

import com.example.todoapp2.KeyboardShortcuts;
import com.example.todoapp2.KeyboardShortcuts.Shortcut;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ShortcutApiController {
    private final KeyboardShortcuts shortcuts;

    public ShortcutApiController(KeyboardShortcuts shortcuts) {
        this.shortcuts = shortcuts;
    }

    @GetMapping("/api/shortcuts")
    public List<Shortcut> list(Locale locale) {
        return shortcuts.list(locale);
    }
}
