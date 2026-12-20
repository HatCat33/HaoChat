package com.haochat.notification;

import com.haochat.identity.AuthContext;
import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationService service;
    private final NotificationPreferenceService preferences;

    public NotificationController(NotificationService service, NotificationPreferenceService preferences) {
        this.service = service;
        this.preferences = preferences;
    }

    @GetMapping("/preference")
    NotificationPreferenceService.Preference preference(HttpServletRequest request) {
        return preferences.effective(principal(request));
    }

    @PutMapping("/preference")
    NotificationPreferenceService.Preference updatePreference(
            @Valid @RequestBody NotificationPreferenceService.PreferenceRequest body, HttpServletRequest request) {
        return preferences.update(principal(request), body, requestId(request));
    }

    @GetMapping
    List<NotificationService.Notification> notifications(
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(defaultValue = "100") int limit, HttpServletRequest request) {
        AuthPrincipal actor = principal(request);
        NotificationPreferenceService.Preference preference = preferences.effective(actor);
        return service.notifications(actor, unreadOnly, limit).stream()
                .map(notification -> preference.effectivePreviewEnabled() ? notification
                        : notification.withoutBodyPreview())
                .toList();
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

    private String requestId(HttpServletRequest request) {
        return (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
    }
}
