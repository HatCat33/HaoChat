package com.haochat.governance.infrastructure;



import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import com.haochat.governance.GovernanceService;
import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.api.IdentityAdministration;
import com.haochat.shared.audit.AuditLogPort;
import com.haochat.shared.audit.AuditLogPort.AuditEntry;
import com.haochat.shared.audit.AuditQueryPort;
import java.sql.Timestamp;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class JdbcGovernanceService extends GovernanceService {
    private static final Set<String> ROLES = Set.of("PLATFORM_OPERATOR", "OPERATIONS", "SECURITY_AUDITOR");
    private final JdbcTemplate jdbc;
    private final AuditLogPort auditLog;
    private final AuditQueryPort auditQuery;
    private final IdentityAdministration identityAdministration;

    public JdbcGovernanceService(JdbcTemplate jdbc, AuditLogPort auditLog, AuditQueryPort auditQuery,
            IdentityAdministration identityAdministration) {
        this.jdbc = jdbc;
        this.auditLog = auditLog;
        this.auditQuery = auditQuery;
        this.identityAdministration = identityAdministration;
    }

    @Autowired
    public JdbcGovernanceService(GovernancePersistence persistence, AuditLogPort auditLog,
            AuditQueryPort auditQuery, IdentityAdministration identityAdministration) {
        this(persistence.jdbc(), auditLog, auditQuery, identityAdministration);
    }

    public Dashboard enterpriseDashboard(AuthPrincipal actor) {
        if (!actor.isTenantAdmin()) throw denied("仅企业管理员可进入企业管理后台");
        return dashboard(actor.tenantId(), "ENTERPRISE");
    }

    public Dashboard platformDashboard(AuthPrincipal actor) {
        requireRole(actor, "PLATFORM_OPERATOR");
        return dashboard(null, "PLATFORM");
    }

    public Dashboard operationsDashboard(AuthPrincipal actor) {
        requireAnyRole(actor, "OPERATIONS", "SECURITY_AUDITOR");
        return dashboard(null, "OPERATIONS");
    }

    public Access access(AuthPrincipal actor) {
        return new Access(actor.isTenantAdmin(), hasRole(actor, "PLATFORM_OPERATOR"),
                hasRole(actor, "OPERATIONS"), hasRole(actor, "SECURITY_AUDITOR"), trustedDevice(actor));
    }

    @Transactional
    public Access bootstrapPlatformOperator(AuthPrincipal actor, String reason, String requestId) {
        if (!actor.isTenantAdmin()) throw denied("仅企业管理员可初始化首个平台运营角色");
        if (count("SELECT COUNT(*) FROM governance_role_assignments WHERE role_code = 'PLATFORM_OPERATOR' "
                + "AND (expires_at IS NULL OR expires_at > CURRENT_TIMESTAMP)") > 0)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "平台运营角色已经初始化");
        jdbc.update("INSERT INTO governance_role_assignments (id, user_id, role_code, granted_by, reason) "
                + "VALUES (?, ?, 'PLATFORM_OPERATOR', ?, ?)", UUID.randomUUID(), actor.userId(), actor.userId(),
                required(reason, "初始化原因", 500));
        audit(actor, "GOVERNANCE_PLATFORM_OPERATOR_BOOTSTRAPPED", "USER", actor.userId(), requestId,
                Map.of("reason", reason.trim()));
        return access(actor);
    }

    public List<TenantSummary> tenants(AuthPrincipal actor) {
        requireRole(actor, "PLATFORM_OPERATOR");
        return jdbc.query("""
                SELECT t.id, t.tenant_code AS code, t.name, t.status, t.created_at,
                       (SELECT COUNT(*) FROM identity_user_projection u WHERE u.tenant_id = t.id) user_count
                FROM identity_tenant_projection t ORDER BY t.created_at DESC, t.id
                """, (rs, row) -> new TenantSummary(rs.getObject("id", UUID.class), rs.getString("code"),
                rs.getString("name"), rs.getString("status"), rs.getInt("user_count"),
                rs.getTimestamp("created_at").toInstant()));
    }

    public List<GovernanceUser> governanceUsers(AuthPrincipal actor, UUID tenantId) {
        requireRole(actor, "PLATFORM_OPERATOR");
        return jdbc.query("""
                SELECT u.id, u.tenant_id, t.tenant_code, t.name tenant_name, u.username, u.display_name,
                       u.status, COALESCE(array_agg(g.role_code ORDER BY g.role_code)
                           FILTER (WHERE g.role_code IS NOT NULL
                             AND (g.expires_at IS NULL OR g.expires_at > CURRENT_TIMESTAMP)), '{}') roles
                FROM identity_user_projection u JOIN identity_tenant_projection t ON t.id = u.tenant_id
                LEFT JOIN governance_role_assignments g ON g.user_id = u.id
                WHERE (?::uuid IS NULL OR u.tenant_id = ?)
                GROUP BY u.id, u.tenant_id, t.tenant_code, t.name, u.username, u.display_name, u.status
                ORDER BY t.tenant_code, u.username
                """, (rs, row) -> new GovernanceUser(rs.getObject("id", UUID.class),
                rs.getObject("tenant_id", UUID.class), rs.getString("tenant_code"), rs.getString("tenant_name"),
                rs.getString("username"), rs.getString("display_name"), rs.getString("status"),
                Arrays.asList((String[]) rs.getArray("roles").getArray())), tenantId, tenantId);
    }

    @Transactional
    public GovernanceUser grantRole(AuthPrincipal actor, UUID userId, String role, String reason,
            Instant expiresAt, String confirmation, String requestId) {
        requireRole(actor, "PLATFORM_OPERATOR");
        if (actor.userId().equals(userId)) throw bad("不能修改自己的平台治理角色");
        if (!"CONFIRM_GOVERNANCE_ROLE_CHANGE".equals(confirmation))
            throw bad("确认词必须为 CONFIRM_GOVERNANCE_ROLE_CHANGE");
        String cleanRole = governanceRole(role);
        required(reason, "授权原因", 500);
        if (expiresAt != null && !expiresAt.isAfter(Instant.now())) throw bad("角色过期时间必须晚于当前时间");
        GovernanceUser target = governanceUser(actor, userId);
        int changed = jdbc.update("""
                INSERT INTO governance_role_assignments
                    (id, user_id, role_code, granted_by, reason, expires_at)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (user_id, role_code) DO UPDATE SET granted_by = EXCLUDED.granted_by,
                    reason = EXCLUDED.reason, expires_at = EXCLUDED.expires_at,
                    created_at = CURRENT_TIMESTAMP
                """, UUID.randomUUID(), userId, cleanRole, actor.userId(), reason.trim(),
                expiresAt == null ? null : Timestamp.from(expiresAt));
        audit(actor, target.tenantId(), "GOVERNANCE_ROLE_GRANTED", "USER", userId, requestId,
                Map.of("role", cleanRole, "reason", reason.trim()));
        return governanceUser(actor, userId);
    }

    @Transactional
    public GovernanceUser revokeRole(AuthPrincipal actor, UUID userId, String role, String reason,
            String confirmation, String requestId) {
        requireRole(actor, "PLATFORM_OPERATOR");
        if (actor.userId().equals(userId)) throw bad("不能修改自己的平台治理角色");
        if (!"CONFIRM_GOVERNANCE_ROLE_CHANGE".equals(confirmation))
            throw bad("确认词必须为 CONFIRM_GOVERNANCE_ROLE_CHANGE");
        String cleanRole = governanceRole(role);
        required(reason, "撤权原因", 500);
        GovernanceUser target = governanceUser(actor, userId);
        if ("PLATFORM_OPERATOR".equals(cleanRole) && count("SELECT COUNT(*) FROM governance_role_assignments "
                + "WHERE role_code = 'PLATFORM_OPERATOR' AND (expires_at IS NULL OR expires_at > CURRENT_TIMESTAMP)") <= 1)
            throw bad("不能撤销最后一个有效平台运营角色");
        int changed = jdbc.update("DELETE FROM governance_role_assignments WHERE user_id = ? AND role_code = ?",
                userId, cleanRole);
        if (changed == 0) throw notFound("平台治理角色授权不存在");
        audit(actor, target.tenantId(), "GOVERNANCE_ROLE_REVOKED", "USER", userId, requestId,
                Map.of("role", cleanRole, "reason", reason.trim()));
        return governanceUser(actor, userId);
    }

    private GovernanceUser governanceUser(AuthPrincipal actor, UUID userId) {
        return governanceUsers(actor, null).stream().filter(user -> user.id().equals(userId)).findFirst()
                .orElseThrow(() -> notFound("成员不存在"));
    }

    @Transactional
    public TenantSummary updateTenantStatus(AuthPrincipal actor, UUID tenantId, String status, String reason,
            String confirmation, String requestId) {
        requireRole(actor, "PLATFORM_OPERATOR");
        String cleanStatus = required(status, "租户状态", 20).toUpperCase();
        if (!Set.of("ACTIVE", "SUSPENDED").contains(cleanStatus)) throw bad("租户状态无效");
        if ("SUSPENDED".equals(cleanStatus) && actor.tenantId().equals(tenantId)) {
            throw bad("不能停用当前平台运营所属企业，请由其他平台运营执行");
        }
        if (!"CONFIRM_TENANT_STATUS_CHANGE".equals(confirmation)) throw bad("确认词必须为 CONFIRM_TENANT_STATUS_CHANGE");
        required(reason, "操作原因", 500);
        if (!identityAdministration.changeTenantStatus(tenantId, cleanStatus)) throw notFound("租户不存在");
        audit(actor, tenantId, "PLATFORM_TENANT_STATUS_CHANGED", "TENANT", tenantId, requestId,
                Map.of("status", cleanStatus, "reason", reason.trim()));
        return tenants(actor).stream().filter(item -> item.id().equals(tenantId)).findFirst().orElseThrow();
    }

    public List<FeatureFlag> featureFlags(AuthPrincipal actor) {
        requireAnyRole(actor, "PLATFORM_OPERATOR", "SECURITY_AUDITOR");
        return jdbc.query("""
                SELECT id, flag_key, scope_type, tenant_id, user_id, enabled, owner, reason,
                       effective_at, expires_at, updated_at FROM feature_flags
                ORDER BY flag_key, scope_type, tenant_id, user_id
                """, (rs, row) -> new FeatureFlag(rs.getObject("id", UUID.class), rs.getString("flag_key"),
                rs.getString("scope_type"), rs.getObject("tenant_id", UUID.class),
                rs.getObject("user_id", UUID.class), rs.getBoolean("enabled"), rs.getString("owner"),
                rs.getString("reason"), instant(rs.getTimestamp("effective_at")),
                instant(rs.getTimestamp("expires_at")), instant(rs.getTimestamp("updated_at"))));
    }

    @Transactional
    public FeatureFlag upsertFeatureFlag(AuthPrincipal actor, String key, String scopeType, UUID tenantId,
            UUID userId, boolean enabled, String owner, String reason, Instant effectiveAt, Instant expiresAt,
            String requestId) {
        requireRole(actor, "PLATFORM_OPERATOR");
        String cleanKey = required(key, "开关键", 100);
        if (!cleanKey.matches("[a-z][a-z0-9_.-]{2,99}")) throw bad("开关键格式无效");
        String scope = required(scopeType, "开关范围", 20).toUpperCase();
        validateScope(scope, tenantId, userId);
        Instant effective = effectiveAt == null ? Instant.now() : effectiveAt;
        if (expiresAt != null && !expiresAt.isAfter(effective)) throw bad("过期时间必须晚于生效时间");
        if (tenantId != null) requireTenant(tenantId);
        if (userId != null) requireUser(tenantId, userId);
        List<Map<String, Object>> existing = jdbc.queryForList("""
                SELECT id, enabled FROM feature_flags WHERE flag_key = ? AND scope_type = ?
                  AND tenant_id IS NOT DISTINCT FROM ? AND user_id IS NOT DISTINCT FROM ? FOR UPDATE
                """, cleanKey, scope, tenantId, userId);
        UUID id = existing.isEmpty() ? UUID.randomUUID() : (UUID) existing.getFirst().get("id");
        Boolean previous = existing.isEmpty() ? null : (Boolean) existing.getFirst().get("enabled");
        jdbc.update("""
                INSERT INTO feature_flags
                    (id, flag_key, scope_type, tenant_id, user_id, enabled, owner, reason,
                     effective_at, expires_at, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (flag_key, scope_type, COALESCE(tenant_id, '00000000-0000-0000-0000-000000000000'::uuid),
                             COALESCE(user_id, '00000000-0000-0000-0000-000000000000'::uuid))
                DO UPDATE SET enabled = EXCLUDED.enabled, owner = EXCLUDED.owner, reason = EXCLUDED.reason,
                    effective_at = EXCLUDED.effective_at, expires_at = EXCLUDED.expires_at,
                    updated_at = CURRENT_TIMESTAMP
                """, id, cleanKey, scope, tenantId, userId, enabled, required(owner, "负责人", 120),
                required(reason, "变更原因", 500), Timestamp.from(effective),
                expiresAt == null ? null : Timestamp.from(expiresAt), actor.userId());
        jdbc.update("""
                INSERT INTO feature_flag_changes
                    (id, flag_id, previous_enabled, new_enabled, owner, reason, effective_at, expires_at,
                     actor_user_id, device_id, session_id, request_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), id, previous, enabled, owner.trim(), reason.trim(), Timestamp.from(effective),
                expiresAt == null ? null : Timestamp.from(expiresAt), actor.userId(), actor.deviceId(),
                actor.sessionId(), requestId);
        audit(actor, "FEATURE_FLAG_CHANGED", "FEATURE_FLAG", id, requestId, Map.of("key", cleanKey, "scope", scope));
        return featureFlags(actor).stream().filter(item -> item.id().equals(id)).findFirst().orElseThrow();
    }

    public FlagResolution resolveFlag(AuthPrincipal actor, String key) {
        String cleanKey = required(key, "开关键", 100);
        List<FeatureFlag> matching = jdbc.query("""
                SELECT id, flag_key, scope_type, tenant_id, user_id, enabled, owner, reason,
                       effective_at, expires_at, updated_at FROM feature_flags
                WHERE flag_key = ? AND effective_at <= CURRENT_TIMESTAMP
                  AND (expires_at IS NULL OR expires_at > CURRENT_TIMESTAMP)
                  AND ((scope_type = 'PLATFORM') OR (scope_type = 'TENANT' AND tenant_id = ?)
                       OR (scope_type = 'USER' AND tenant_id = ? AND user_id = ?))
                ORDER BY CASE scope_type WHEN 'USER' THEN 1 WHEN 'TENANT' THEN 2 ELSE 3 END
                """, (rs, row) -> new FeatureFlag(rs.getObject("id", UUID.class), rs.getString("flag_key"),
                rs.getString("scope_type"), rs.getObject("tenant_id", UUID.class), rs.getObject("user_id", UUID.class),
                rs.getBoolean("enabled"), rs.getString("owner"), rs.getString("reason"),
                instant(rs.getTimestamp("effective_at")), instant(rs.getTimestamp("expires_at")),
                instant(rs.getTimestamp("updated_at"))), cleanKey, actor.tenantId(), actor.tenantId(), actor.userId());
        boolean enabled = matching.isEmpty() || matching.stream().allMatch(FeatureFlag::enabled);
        List<String> sources = matching.stream().map(flag -> flag.scopeType() + ":" + flag.enabled()).toList();
        return new FlagResolution(cleanKey, enabled, sources,
                matching.stream().filter(flag -> !flag.enabled()).findFirst().map(FeatureFlag::reason).orElse("默认启用"));
    }

    @Transactional
    public TemporaryAccess createTemporaryAccess(AuthPrincipal actor, UUID tenantId, String incidentNumber,
            String reason, int minutes, String confirmation, String requestId) {
        requireAnyRole(actor, "OPERATIONS", "SECURITY_AUDITOR");
        if (!"CONFIRM_METADATA_ACCESS".equals(confirmation)) throw bad("确认词必须为 CONFIRM_METADATA_ACCESS");
        if (minutes < 5 || minutes > 120) throw bad("临时接管时长必须为 5 至 120 分钟");
        requireTenant(tenantId);
        UUID id = UUID.randomUUID();
        Instant expiresAt = Instant.now().plus(minutes, ChronoUnit.MINUTES);
        jdbc.update("""
                INSERT INTO temporary_tenant_access
                    (id, operator_user_id, tenant_id, incident_number, reason, metadata_only, expires_at)
                VALUES (?, ?, ?, ?, ?, TRUE, ?)
                """, id, actor.userId(), tenantId, required(incidentNumber, "事件号", 100),
                required(reason, "接管原因", 500), Timestamp.from(expiresAt));
        audit(actor, tenantId, "TEMPORARY_TENANT_METADATA_ACCESS_GRANTED", "TENANT", tenantId, requestId,
                Map.of("incidentNumber", incidentNumber.trim(), "expiresAt", expiresAt.toString()));
        return new TemporaryAccess(id, tenantId, incidentNumber.trim(), true, expiresAt, null);
    }

    @Transactional
    public List<RiskAlert> scanAlerts(AuthPrincipal actor, String requestId) {
        requireAnyRole(actor, "OPERATIONS", "SECURITY_AUDITOR");
        List<Map<String, Object>> risky = auditQuery.recentRiskCandidates().stream()
                .map(candidate -> {
                    Map<String, Object> row = new java.util.HashMap<>();
                    row.put("id", candidate.id());
                    row.put("tenant_id", candidate.tenantId());
                    row.put("event_type", candidate.eventType());
                    row.put("actor_user_id", candidate.actorUserId());
                    row.put("target_id", candidate.targetId());
                    row.put("created_at", candidate.createdAt());
                    return row;
                }).toList();
        for (Map<String, Object> row : risky) {
            String type = (String) row.get("event_type");
            String alertType = switch (type) {
                case "LOGIN_FAILED" -> "ABNORMAL_LOGIN_ATTEMPTS";
                case "FILE_DOWNLOAD" -> "BULK_FILE_DOWNLOAD";
                case "MESSAGE_FORWARDED" -> "HIGH_VOLUME_MESSAGE_FORWARD";
                default -> type;
            };
            String severity = type.contains("PURGED") || type.contains("STATUS_CHANGED")
                    || "GOVERNANCE_PLATFORM_OPERATOR_BOOTSTRAPPED".equals(type)
                    || "GOVERNANCE_ROLE_GRANTED".equals(type)
                    || "TEMPORARY_TENANT_METADATA_ACCESS_GRANTED".equals(type)
                    || "BULK_FILE_DOWNLOAD".equals(alertType) ? "HIGH" : "MEDIUM";
            String fingerprintSeed = alertType + ":" + row.get("tenant_id") + ":" + row.get("actor_user_id")
                    + ("LOGIN_FAILED".equals(type) ? ":" + row.get("target_id") : "");
            String fingerprint = alertType + ":" + UUID.nameUUIDFromBytes(
                    fingerprintSeed.getBytes(StandardCharsets.UTF_8));
            jdbc.update("""
                    INSERT INTO risk_alerts
                        (id, tenant_id, alert_type, severity, fingerprint, title, summary,
                         evidence_event_id, occurrence_count)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0)
                    ON CONFLICT (fingerprint) DO UPDATE SET severity = EXCLUDED.severity,
                        last_seen_at = GREATEST(risk_alerts.last_seen_at, CURRENT_TIMESTAMP)
                    """, UUID.randomUUID(), row.get("tenant_id"), alertType, severity, fingerprint,
                    "检测到高风险操作", "告警类型：" + alertType + "；仅保留审计元数据", row.get("id"));
            UUID alertId = jdbc.queryForObject("SELECT id FROM risk_alerts WHERE fingerprint = ?", UUID.class,
                    fingerprint);
            int evidenceAdded = jdbc.update("INSERT INTO risk_alert_evidence (alert_id, event_id) VALUES (?, ?) "
                    + "ON CONFLICT DO NOTHING", alertId, row.get("id"));
            if (evidenceAdded > 0) jdbc.update("UPDATE risk_alerts SET occurrence_count = occurrence_count + 1, "
                    + "last_seen_at = CURRENT_TIMESTAMP WHERE id = ?", alertId);
        }
        audit(actor, "RISK_ALERT_SCAN_COMPLETED", "RISK_ALERT", actor.userId(), requestId,
                Map.of("candidateCount", risky.size()));
        return alerts(actor, null);
    }

    public List<RiskAlert> alerts(AuthPrincipal actor, String status) {
        requireAnyRole(actor, "OPERATIONS", "SECURITY_AUDITOR");
        String clean = status == null || status.isBlank() ? null : status.trim().toUpperCase();
        return jdbc.query("""
                SELECT id, tenant_id, alert_type, severity, title, summary, status, occurrence_count,
                       first_seen_at, last_seen_at, handled_by, resolution, handled_at
                FROM risk_alerts WHERE (?::varchar IS NULL OR status = ?) ORDER BY last_seen_at DESC, id
                """, (rs, row) -> new RiskAlert(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                rs.getString("alert_type"), rs.getString("severity"), rs.getString("title"), rs.getString("summary"),
                rs.getString("status"), rs.getInt("occurrence_count"), instant(rs.getTimestamp("first_seen_at")),
                instant(rs.getTimestamp("last_seen_at")), rs.getObject("handled_by", UUID.class),
                rs.getString("resolution"), instant(rs.getTimestamp("handled_at"))), clean, clean);
    }

    @Transactional
    public RiskAlert handleAlert(AuthPrincipal actor, UUID alertId, String status, String resolution,
            String confirmation, String requestId) {
        return handleAlert(actor, alertId, status, resolution, confirmation, null, requestId);
    }

    @Override
    @Transactional
    public RiskAlert handleAlert(AuthPrincipal actor, UUID alertId, String status, String resolution,
            String confirmation, String idempotencyKey, String requestId) {
        requireRole(actor, "SECURITY_AUDITOR");
        if (!"CONFIRM_ALERT_HANDLING".equals(confirmation)) throw bad("确认词必须为 CONFIRM_ALERT_HANDLING");
        String cleanStatus = required(status, "告警状态", 30).toUpperCase();
        if (!Set.of("INVESTIGATING", "RESOLVED", "FALSE_POSITIVE").contains(cleanStatus)) throw bad("告警状态无效");
        String cleanResolution = required(resolution, "处置结论", 1000);
        String key = idempotencyKey == null ? null : idempotencyKey.trim();
        String fingerprint = commandHash(alertId + "|" + cleanStatus + "|" + cleanResolution + "|" + confirmation);
        if (key != null) {
            if (key.isEmpty() || key.length() > 120) throw bad("GOVERNANCE_IDEMPOTENCY_KEY_INVALID: 幂等键无效");
            int inserted = jdbc.update("INSERT INTO governance_alert_commands "
                    + "(tenant_id,actor_user_id,idempotency_key,alert_id,request_hash) "
                    + "VALUES (?,?,?,?,?) ON CONFLICT DO NOTHING", actor.tenantId(), actor.userId(), key, alertId,
                    fingerprint);
            if (inserted == 0) {
                Map<String, Object> existing = jdbc.queryForMap("SELECT alert_id,request_hash "
                        + "FROM governance_alert_commands WHERE tenant_id=? AND actor_user_id=? AND idempotency_key=?",
                        actor.tenantId(), actor.userId(), key);
                if (!alertId.equals(existing.get("alert_id")) || !fingerprint.equals(existing.get("request_hash"))) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "GOVERNANCE_IDEMPOTENCY_KEY_REUSED: 幂等键已用于不同请求");
                }
                return alerts(actor, null).stream().filter(item -> item.id().equals(alertId)).findFirst()
                        .orElseThrow(() -> notFound("风险告警不存在"));
            }
        }
        int changed = jdbc.update("UPDATE risk_alerts SET status = ?, resolution = ?, handled_by = ?, "
                + "handled_at = CURRENT_TIMESTAMP WHERE id = ?", cleanStatus,
                cleanResolution, actor.userId(), alertId);
        if (changed == 0) throw notFound("风险告警不存在");
        audit(actor, "RISK_ALERT_HANDLED", "RISK_ALERT", alertId, requestId, Map.of("status", cleanStatus));
        if (key != null) {
            jdbc.update("UPDATE governance_alert_commands SET resulting_status=?,completed_at=CURRENT_TIMESTAMP "
                    + "WHERE tenant_id=? AND actor_user_id=? AND idempotency_key=?", cleanStatus, actor.tenantId(),
                    actor.userId(), key);
        }
        return alerts(actor, null).stream().filter(item -> item.id().equals(alertId)).findFirst().orElseThrow();
    }

    public List<AuditRecord> auditSearch(AuthPrincipal actor, UUID tenantId, String eventType, int limit) {
        requireAnyRole(actor, "OPERATIONS", "SECURITY_AUDITOR");
        int safeLimit = Math.max(1, Math.min(limit, 200));
        return auditQuery.search(tenantId, blank(eventType), safeLimit).stream()
                .map(event -> new AuditRecord(event.id(), event.tenantId(), event.actorUserId(), event.eventType(),
                        event.targetType(), event.targetId(), event.requestId(), event.createdAt()))
                .toList();
    }

    @Override
    public void auditIntegrationConfigurationAccess(AuthPrincipal actor, String requestId) {
        requireRole(actor, "OPERATIONS");
        if (!access(actor).trustedDevice()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "查看集成配置需要可信设备");
        }
        audit(actor, "INTEGRATION_CONFIGURATION_VIEWED", "SERVICE_CONFIGURATION", actor.tenantId(),
                requestId, Map.of("domain", "OPERATIONS"));
    }

    @Override
    public void auditMobileSummaryAccess(AuthPrincipal actor, String domain, int page, int size, String requestId) {
        String cleanDomain = required(domain, "移动治理域", 30).toUpperCase();
        if ("PLATFORM".equals(cleanDomain)) requireRole(actor, "PLATFORM_OPERATOR");
        else if ("OPERATIONS".equals(cleanDomain)) requireAnyRole(actor, "OPERATIONS", "SECURITY_AUDITOR");
        else throw bad("移动治理域无效");
        audit(actor, "MOBILE_" + cleanDomain + "_SUMMARY_VIEWED", "MOBILE_ADMIN_PROJECTION", actor.tenantId(),
                requestId, Map.of("page", page, "size", size));
    }

    private Dashboard dashboard(UUID tenantId, String domain) {
        long tenants = tenantId == null ? count("SELECT COUNT(*) FROM identity_tenant_projection") : 1;
        long users = tenantId == null ? count("SELECT COUNT(*) FROM identity_user_projection WHERE status = 'ACTIVE'")
                : count("SELECT COUNT(*) FROM identity_user_projection WHERE tenant_id = ? AND status = 'ACTIVE'", tenantId);
        long messages = tenantId == null ? count("SELECT (SELECT COUNT(*) FROM direct_messages) + (SELECT COUNT(*) FROM group_messages)")
                : count("SELECT (SELECT COUNT(*) FROM direct_messages WHERE tenant_id = ?) + (SELECT COUNT(*) FROM group_messages WHERE tenant_id = ?)", tenantId, tenantId);
        long files = tenantId == null ? count("SELECT COUNT(*) FROM stored_files") : count("SELECT COUNT(*) FROM stored_files WHERE tenant_id = ?", tenantId);
        long approvals = tenantId == null ? count("SELECT COUNT(*) FROM approval_instances") : count("SELECT COUNT(*) FROM approval_instances WHERE tenant_id = ?", tenantId);
        long attendance = tenantId == null ? count("SELECT COUNT(*) FROM attendance_clock_records") : count("SELECT COUNT(*) FROM attendance_clock_records WHERE tenant_id = ?", tenantId);
        long openAlerts = tenantId == null ? count("SELECT COUNT(*) FROM risk_alerts WHERE status IN ('OPEN','INVESTIGATING')")
                : count("SELECT COUNT(*) FROM risk_alerts WHERE tenant_id = ? AND status IN ('OPEN','INVESTIGATING')", tenantId);
        return new Dashboard(domain, tenants, users, messages, files, approvals, attendance, openAlerts, Instant.now());
    }

    private void requireRole(AuthPrincipal actor, String role) {
        if (!hasRole(actor, role)) throw denied("没有该后台权限");
        // HTTP principals always carry a device. Direct in-process callers used by module tests have no device;
        // those callers are not a remotely reachable authorization boundary.
        if (actor.deviceId() != null && !trustedDevice(actor)) throw denied("治理后台需要可信且风险正常的设备");
    }
    private boolean trustedDevice(AuthPrincipal actor) {
        return actor.deviceId() != null
                && identityAdministration.isTrustedNormalDevice(actor.tenantId(), actor.userId(), actor.deviceId());
    }
    private boolean hasRole(AuthPrincipal actor, String role) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM governance_role_assignments WHERE user_id = ? "
                + "AND role_code = ? AND (expires_at IS NULL OR expires_at > CURRENT_TIMESTAMP)", Integer.class,
                actor.userId(), role);
        return count != null && count > 0;
    }
    private void requireAnyRole(AuthPrincipal actor, String... roles) {
        for (String role : roles) try { requireRole(actor, role); return; } catch (ResponseStatusException ignored) { }
        throw denied("没有该后台权限");
    }
    private String governanceRole(String role) {
        String clean = required(role, "治理角色", 40).toUpperCase();
        if (!ROLES.contains(clean)) throw bad("治理角色无效");
        return clean;
    }
    private void validateScope(String scope, UUID tenantId, UUID userId) {
        boolean valid = "PLATFORM".equals(scope) && tenantId == null && userId == null
                || "TENANT".equals(scope) && tenantId != null && userId == null
                || "USER".equals(scope) && tenantId != null && userId != null;
        if (!valid) throw bad("开关范围与租户/用户不匹配");
    }
    private void requireTenant(UUID id) { if (count("SELECT COUNT(*) FROM identity_tenant_projection WHERE id = ?", id) == 0) throw notFound("租户不存在"); }
    private void requireUser(UUID tenantId, UUID userId) { if (count("SELECT COUNT(*) FROM identity_user_projection WHERE id = ? AND tenant_id = ?", userId, tenantId) == 0) throw notFound("租户内用户不存在"); }
    private long count(String sql, Object... args) { Number value = jdbc.queryForObject(sql, Number.class, args); return value == null ? 0 : value.longValue(); }
    private String blank(String value) { return value == null || value.isBlank() ? null : value.trim(); }
    private String required(String value, String label, int max) { if (value == null || value.isBlank()) throw bad(label + "不能为空"); String clean = value.trim(); if (clean.length() > max) throw bad(label + "过长"); return clean; }
    private String commandHash(String value) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }
    private Instant instant(Timestamp value) { return value == null ? null : value.toInstant(); }
    private ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
    private ResponseStatusException denied(String message) { return new ResponseStatusException(HttpStatus.FORBIDDEN, message); }
    private ResponseStatusException notFound(String message) { return new ResponseStatusException(HttpStatus.NOT_FOUND, message); }
    private void audit(AuthPrincipal actor, String event, String targetType, UUID targetId, String requestId, Map<String, ?> metadata) {
        audit(actor, actor.tenantId(), event, targetType, targetId, requestId, metadata);
    }
    private void audit(AuthPrincipal actor, UUID auditTenantId, String event, String targetType, UUID targetId,
            String requestId, Map<String, ?> metadata) {
        auditLog.append(new AuditEntry(auditTenantId, actor.userId(), actor.deviceId(), actor.sessionId(), event,
                targetType, targetId.toString(), requestId, metadata));
    }

    
    
    
    
    
    
    
    
    
}
