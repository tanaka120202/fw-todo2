package com.example.todoapp2;

import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditLogService {
    private final AuditLogMapper mapper;

    public AuditLogService(AuditLogMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void start(AuditLog log) {
        mapper.insert(log);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void finish(AuditLog log) {
        mapper.finish(log);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public List<AuditLog> search(Auditable.Action action, Long userId, Long entityId) {
        return mapper.search(action == null ? null : action.name(), userId, entityId);
    }
}
