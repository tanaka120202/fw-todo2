package com.example.todoapp2;

import java.nio.charset.StandardCharsets;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

@Controller
public class TodoCsvImportController {
    private static final byte[] TEMPLATE = ("\uFEFFtitle,detail,category,priority,dueDate,completed\r\n"
            + "サンプルタスク,メモ,プログラミング,2,2026-12-31,false\r\n").getBytes(StandardCharsets.UTF_8);
    private final TodoCsvImportService importer;

    public TodoCsvImportController(TodoCsvImportService importer) {
        this.importer = importer;
    }

    @GetMapping("/todos/import")
    public String page() {
        return "todo-import";
    }

    @PostMapping("/todos/import")
    public String importCsv(@RequestParam("file") MultipartFile file, Model model,
                            @AuthenticationPrincipal AccountPrincipal actor) {
        var result = importer.importFile(file);
        model.addAttribute("importResult", result);
        model.addAttribute("admin", actor.isAdmin());
        return "todo-import";
    }

    @GetMapping("/todos/import/template.csv")
    public ResponseEntity<byte[]> template() {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("todo-import-template.csv").build().toString())
                .body(TEMPLATE);
    }
}
