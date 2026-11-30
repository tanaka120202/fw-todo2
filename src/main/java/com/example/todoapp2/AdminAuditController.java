package com.example.todoapp2;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class AdminAuditController {
    private final AuditLogService logs;

    public AdminAuditController(AuditLogService logs) {
        this.logs = logs;
    }

    @GetMapping("/admin/audit-logs")
    public String search(@RequestParam(required = false) Auditable.Action action,
                         @RequestParam(required = false) Long userId,
                         @RequestParam(required = false) Long entityId, Model model) {
        model.addAttribute("actions", Auditable.Action.values());
        model.addAttribute("action", action);
        model.addAttribute("userId", userId);
        model.addAttribute("entityId", entityId);
        model.addAttribute("logs", logs.search(action, userId, entityId));
        return "admin/audit-logs";
    }
}
