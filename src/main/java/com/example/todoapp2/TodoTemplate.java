package com.example.todoapp2;

import java.util.List;
import lombok.Data;

@Data
public class TodoTemplate {
    private Long id;
    private String name;
    private String description;
    private List<String> titles;
}
