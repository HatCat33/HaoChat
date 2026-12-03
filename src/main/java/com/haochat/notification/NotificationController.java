package com.haochat.notification;

import com.haochat.identity.AuthContext;
import com.haochat.identity.AuthPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    @GetMapping
    List<NotificationService.Notification> notifications(
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(defaultValue = "100") int limit, HttpServletRequest request) {
        return service.notifications(principal(request), unreadOnly, limit);
    }

    @PostMapping("/{notificationId}/read")
    NotificationService.NotificationRead markRead(@PathVariable UUID notificationId, HttpServletRequest request) {
        return service.markRead(principal(request), notificationId);
    }

    @PostMapping("/read-all")
    NotificationService.NotificationRead markAllRead(HttpServletRequest request) {
        return service.markAllRead(principal(request));
    }

    private AuthPrincipal principal(HttpServletRequest request) {
        return AuthContext.require(request);
    }
}
