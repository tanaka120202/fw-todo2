package com.example.todoapp2;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(rollbackFor = Exception.class)
public class TagService {
    private final TagMapper mapper;

    public TagService(TagMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public List<Tag> search(String keyword) {
        String query = keyword.strip();
        return query.isEmpty() || query.length() > 100 ? List.of() : mapper.search(query);
    }

    @Transactional(readOnly = true)
    public List<String> findNames(long todoId) {
        return mapper.findNames(todoId);
    }

    public void save(long todoId, List<String> names) {
        if (names == null) {
            return;
        }
        if (names.stream().anyMatch(name -> name == null || name.isBlank() || name.length() > 100)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        List<String> normalized = names.stream().map(String::strip).distinct().sorted().toList();
        mapper.detachAll(todoId);
        for (String name : normalized) {
            mapper.ensureTag(name);
            mapper.attach(todoId, name);
        }
    }
}
