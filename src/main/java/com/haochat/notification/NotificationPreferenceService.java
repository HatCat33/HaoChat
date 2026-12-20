package com.haochat.notification;

import com.haochat.collaboration.MessagePolicyReader;
import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.audit.AuditLogPort;
import java.time.LocalTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class NotificationPreferenceService {
    private static final Set<String> CATEGORIES = Set.of("MESSAGE", "GROUP", "APPROVAL", "FILE", "ATTENDANCE");
    private final NotificationPreferenceRepository repository;
    private final MessagePolicyReader policies;
    private final AuditLogPort auditLog;

    public NotificationPreferenceService(NotificationPreferenceRepository repository, MessagePolicyReader policies,
            AuditLogPort auditLog) {
        this.repository = repository;
        this.policies = policies;
        this.auditLog = auditLog;
    }

    public Preference effective(AuthPrincipal actor) {
        MessagePolicyReader.Policy policy = policies.behaviorFor(actor.tenantId());
        boolean enterprisePreview = policy.notificationPreviewEnabled();
        StoredPreference stored = repository.find(actor.tenantId(), actor.userId())
                .orElse(new StoredPreference(false, null, null, false, List.of()));
        return new Preference(stored.quietHoursEnabled(), stored.quietStart(), stored.quietEnd(),
                stored.previewEnabled(), enterprisePreview && stored.previewEnabled(), stored.mutedCategories(),
                enterprisePreview, policy.sensitiveScreenCaptureBlocked(), policy.dynamicWatermarkEnabled());
    }

    @Transactional
    public Preference update(AuthPrincipal actor, PreferenceRequest request, String requestId) {
        if (request.quietHoursEnabled() && (request.quietStart() == null || request.quietEnd() == null
                || request.quietStart().equals(request.quietEnd()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "免打扰开始和结束时间必须有效且不能相同");
        }
        LinkedHashSet<String> categories = new LinkedHashSet<>(request.mutedCategories());
        if (!CATEGORIES.containsAll(categories)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "包含不支持的通知分类");
        }
        repository.save(actor.tenantId(), actor.userId(), new StoredPreference(request.quietHoursEnabled(),
                request.quietHoursEnabled() ? request.quietStart() : null,
                request.quietHoursEnabled() ? request.quietEnd() : null, request.previewEnabled(),
                List.copyOf(categories)));
        auditLog.append(actor, "NOTIFICATION_PREFERENCE_CHANGED", "USER", actor.userId(), requestId);
        return effective(actor);
    }

    public record Preference(boolean quietHoursEnabled, LocalTime quietStart, LocalTime quietEnd,
            boolean requestedPreviewEnabled, boolean effectivePreviewEnabled, List<String> mutedCategories,
            boolean enterprisePreviewEnabled, boolean sensitiveScreenCaptureBlocked,
            boolean dynamicWatermarkEnabled) { }

    public record PreferenceRequest(boolean quietHoursEnabled, LocalTime quietStart, LocalTime quietEnd,
            boolean previewEnabled, List<String> mutedCategories) {
        public PreferenceRequest { mutedCategories = mutedCategories == null ? List.of() : List.copyOf(mutedCategories); }
    }

    public record StoredPreference(boolean quietHoursEnabled, LocalTime quietStart, LocalTime quietEnd,
            boolean previewEnabled, List<String> mutedCategories) {
        public StoredPreference { mutedCategories = List.copyOf(mutedCategories); }
    }
}
