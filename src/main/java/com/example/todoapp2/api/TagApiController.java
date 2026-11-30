package com.example.todoapp2.api;

import java.util.List;

import com.example.todoapp2.Tag;
import com.example.todoapp2.TagService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TagApiController {
    private final TagService tags;

    public TagApiController(TagService tags) {
        this.tags = tags;
    }

    @GetMapping("/api/tags/search")
    public List<Tag> search(@RequestParam(name = "q", defaultValue = "") String keyword) {
        return tags.search(keyword);
    }
}
