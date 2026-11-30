package com.example.todoapp2;

import java.util.HashSet;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TodoOrderService {
    private static final int BATCH_SIZE = 500;
    private final TodoMapper mapper;

    public TodoOrderService(TodoMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional
    public void reorder(List<Long> ids, AccountPrincipal actor) {
        var requested = new HashSet<>(ids);
        if (requested.size() != ids.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Long ownerId = actor.isAdmin() ? null : actor.getId();
        List<Long> visible = mapper.lockOrderableIds(ownerId);
        if (visible.size() != ids.size() || !requested.containsAll(visible)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        for (int offset = 0; offset < ids.size(); offset += BATCH_SIZE) {
            mapper.updateDisplayOrder(ids.subList(offset, Math.min(offset + BATCH_SIZE, ids.size())), offset, ownerId);
        }
    }
}
