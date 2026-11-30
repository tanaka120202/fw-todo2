package com.example.todoapp2;

import java.util.List;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import tools.jackson.databind.json.JsonMapper;

@Aspect
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class AuditAspect {
    private static final Logger logger = LoggerFactory.getLogger(AuditAspect.class);
    private final JsonMapper json = new JsonMapper();
    private final TodoMapper todos;
    private final AuditLogService logs;

    public AuditAspect(TodoMapper todos, AuditLogService logs) {
        this.todos = todos;
        this.logs = logs;
    }

    @Around("@annotation(auditable)")
    public Object capture(ProceedingJoinPoint call, Auditable auditable) throws Throwable {
        Object argument = call.getArgs()[0];
        var audit = new AuditLog();
        audit.setAction(auditable.value().name());
        audit.setEntityType("TODO");
        audit.setEntityId(argument instanceof Todo todo && auditable.value() == Auditable.Action.UPDATE ? todo.getId()
                : argument instanceof Long id ? id : null);
        audit.setOutcome("STARTED");
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes request) {
            audit.setIpAddress(request.getRequest().getRemoteAddr());
        }
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        AccountPrincipal actor = authentication != null
                && authentication.getPrincipal() instanceof AccountPrincipal principal ? principal : null;
        audit.setUserId(actor == null ? null : actor.getId());
        Long owner = actor == null || actor.isAdmin() ? null : actor.getId();
        logs.start(audit);

        var completion = new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    audit.setOutcome("ROLLED_BACK");
                } else if (status != STATUS_COMMITTED || "STARTED".equals(audit.getOutcome())) {
                    audit.setOutcome("UNKNOWN");
                }
                try {
                    logs.finish(audit);
                } catch (RuntimeException failure) {
                    logger.error("Audit completion could not be stored id={} exception={}", audit.getId(),
                            failure.getClass().getSimpleName());
                }
            }
        };
        TransactionSynchronizationManager.registerSynchronization(completion);

        if (actor != null) {
            audit.setOldValue(before(auditable.value(), audit.getEntityId(), argument, owner));
        }
        Object result = call.proceed();
        boolean changed = result instanceof Integer count && count > 0;
        audit.setOutcome(changed ? "COMMITTED" : "NO_CHANGE");
        if (changed && (auditable.value() == Auditable.Action.CREATE || auditable.value() == Auditable.Action.UPDATE)) {
            audit.setEntityId(((Todo) argument).getId());
            audit.setNewValue(snapshot(todos.findById(audit.getEntityId(), owner)));
        } else if (changed && auditable.value() == Auditable.Action.BULK_DELETE) {
            audit.setNewValue("[]");
        } else if (changed && auditable.value() == Auditable.Action.BULK_STATUS) {
            audit.setNewValue(before(auditable.value(), null, argument, owner));
        }
        return result;
    }

    private String before(Auditable.Action action, Long id, Object argument, Long owner) {
        if (action == Auditable.Action.BULK_DELETE || action == Auditable.Action.BULK_STATUS) {
            List<Long> ids = ((List<?>) argument).stream().map(Long.class::cast).toList();
            List<Snapshot> rows = ids.isEmpty() ? List.of() : todos.findForAudit(ids, owner).stream()
                    .map(Snapshot::from).toList();
            return json.writeValueAsString(rows);
        }
        if (id == null) {
            return null;
        }
        return todos.findForAudit(List.of(id), owner).stream().findFirst().map(this::snapshot).orElse(null);
    }

    private String snapshot(Todo todo) {
        return todo == null ? null : json.writeValueAsString(Snapshot.from(todo));
    }

    private record Snapshot(Long id, String title, String detail, String category, Integer priority,
                            String dueDate, Boolean completed) {
        static Snapshot from(Todo todo) {
            return new Snapshot(todo.getId(), todo.getTitle(), todo.getDetail(), todo.getCategory(),
                    todo.getPriority(), todo.getDueDate() == null ? null : todo.getDueDate().toString(),
                    todo.getCompleted());
        }
    }
}
