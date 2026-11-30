package com.example.todoapp2.api;

import java.time.LocalDate;
import java.util.Locale;

import com.example.todoapp2.SmartDateParser;

import org.springframework.context.MessageSource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DateParseController {
    private final SmartDateParser parser;
    private final MessageSource messages;

    public DateParseController(SmartDateParser parser, MessageSource messages) {
        this.parser = parser;
        this.messages = messages;
    }

    @GetMapping("/api/date/parse")
    public ResponseEntity<TodoApiResponse<ParsedDate>> parse(
            @RequestParam(name = "input", defaultValue = "") String input, Locale locale) {
        LocalDate baseDate = LocalDate.now(SmartDateParser.ZONE);
        var result = parser.parse(input, baseDate);
        if (result.isEmpty()) {
            return ResponseEntity.badRequest().body(new TodoApiResponse<>(false,
                    messages.getMessage("date.invalid", null, locale), null));
        }
        return ResponseEntity.ok(new TodoApiResponse<>(true,
                messages.getMessage("date.parsed", null, locale), new ParsedDate(result.get(), baseDate)));
    }

    public record ParsedDate(LocalDate date, LocalDate baseDate) {
    }
}
