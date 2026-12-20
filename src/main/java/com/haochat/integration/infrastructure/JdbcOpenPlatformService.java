package com.haochat.integration.infrastructure;

import com.haochat.group.GroupService;
import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.api.IdentityAdministration;
import com.haochat.integration.IpAllowlist;
import com.haochat.integration.MachinePrincipal;
import com.haochat.integration.OpenPlatformException;
import com.haochat.integration.OpenPlatformScopes;
import com.haochat.integration.OpenPlatformSecrets;
import com.haochat.integration.OpenPlatformService;
import com.haochat.integration.WebhookAddressPolicy;
import com.haochat.integration.WebhookSigner;
import com.haochat.messaging.DirectMessagingService;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Repository
public class JdbcOpenPlatformService extends OpenPlatformService {
    private static final Logger LOGGER = LoggerFactory.getLogger(JdbcOpenPlatformService.class);
    private static final DefaultRedisScript<Long> RATE_INCREMENT_SCRIPT = new DefaultRedisScript<>("""
            local current = redis.call('INCR', KEYS[1])
            if current == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end
            return current
            """, Long.class);
    private static final Set<String> EVENTS = Set.of("message.bot.created", "application.status.changed",
            "bot.installation.changed");
    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() { };
    private static final TypeReference<Map<String, Object>> OBJECT_MAP = new TypeReference<>() { };

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final ObjectMapper json;
    private final IdentityAdministration identities;
    private final DirectMessagingService directMessaging;
    private final GroupService groups;
    private final WebhookAddressPolicy addressPolicy;
    private final WebhookSigner signer;
    private final StringRedisTemplate redis;
    private final String rateLimitBackend;
    private final ConcurrentHashMap<String, AtomicInteger> rateWindows = new ConcurrentHashMap<>();
    private volatile Instant redisUnavailableUntil = Instant.EPOCH;

    public JdbcOpenPlatformService(JdbcTemplate jdbc, PasswordEncoder passwordEncoder, ObjectMapper json,
            IdentityAdministration identities, DirectMessagingService directMessaging, GroupService groups,
            WebhookAddressPolicy addressPolicy, WebhookSigner signer, StringRedisTemplate redis,
            @Value("${haochat.open-platform.rate-limit.backend:redis}") String rateLimitBackend) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.json = json;
        this.identities = identities;
        this.directMessaging = directMessaging;
        this.groups = groups;
        this.addressPolicy = addressPolicy;
        this.signer = signer;
        this.redis = redis;
        this.rateLimitBackend = rateLimitBackend;
    }

    @Override
    @Transactional
    public CreatedApplication createApplication(AuthPrincipal actor, String displayName, List<String> requestedScopes,
            List<String> ipAllowlist, int appRateLimit, int tenantRateLimit, Instant credentialExpiresAt,
            String requestId) {
        requireAdmin(actor);
        Set<String> scopes = OpenPlatformScopes.validate(requestedScopes);
        IpAllowlist.validate(ipAllowlist);
        validateRates(appRateLimit, tenantRateLimit);
        validateExpiry(credentialExpiresAt);
        UUID applicationId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO open_platform_applications
                    (id, tenant_id, owner_user_id, display_name, scopes, ip_allowlist,
                     app_rate_limit_per_minute, tenant_rate_limit_per_minute)
                VALUES (?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?)
                """, applicationId, actor.tenantId(), actor.userId(), requiredName(displayName), write(scopes),
                write(ipAllowlist), appRateLimit, tenantRateLimit);
        CredentialSecret credential = createCredential(actor.tenantId(), applicationId, credentialExpiresAt);
        auditHuman(actor, applicationId, "OPEN_PLATFORM_APPLICATION_CREATED", "APPLICATION", applicationId.toString(),
                requestId, Map.of("scopes", scopes, "credentialId", credential.credentialId().toString()));
        return new CreatedApplication(requireApplication(actor.tenantId(), applicationId), credential.clientSecret());
    }

    @Override
    public List<ApplicationView> applications(AuthPrincipal actor) {
        requireAdmin(actor);
        return jdbc.query("""
                SELECT * FROM open_platform_applications WHERE tenant_id = ? ORDER BY created_at DESC
                """, (rs, row) -> mapApplication(rs), actor.tenantId()).stream()
                .map(app -> withCredentials(actor.tenantId(), app)).toList();
    }

    @Override
    @Transactional
    public ApplicationView updateApplication(AuthPrincipal actor, UUID applicationId, String displayName,
            String status, List<String> requestedScopes, List<String> ipAllowlist, int appRateLimit,
            int tenantRateLimit, String requestId) {
        requireAdmin(actor);
        Set<String> scopes = OpenPlatformScopes.validate(requestedScopes);
        IpAllowlist.validate(ipAllowlist);
        validateRates(appRateLimit, tenantRateLimit);
        String normalizedStatus = normalizeStatus(status, Set.of("ACTIVE", "SUSPENDED", "REVOKED"));
        ApplicationView current = requireApplication(actor.tenantId(), applicationId);
        if ("REVOKED".equals(current.status()) && !"REVOKED".equals(normalizedStatus)) {
            throw new OpenPlatformException(409, "OPEN_PLATFORM_APPLICATION_REVOKED",
                    "已撤销应用不能重新启用");
        }
        int changed = jdbc.update("""
                UPDATE open_platform_applications SET display_name = ?, status = ?, scopes = ?::jsonb,
                    ip_allowlist = ?::jsonb, app_rate_limit_per_minute = ?, tenant_rate_limit_per_minute = ?,
                    updated_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND id = ?
                """, requiredName(displayName), normalizedStatus, write(scopes), write(ipAllowlist), appRateLimit,
                tenantRateLimit, actor.tenantId(), applicationId);
        if (changed == 0) notFound();
        if ("REVOKED".equals(normalizedStatus)) revokeApplicationTokens(actor.tenantId(), applicationId);
        auditHuman(actor, applicationId, "OPEN_PLATFORM_APPLICATION_UPDATED", "APPLICATION", applicationId.toString(),
                requestId, Map.of("status", normalizedStatus, "scopes", scopes));
        publishEvent(actor.tenantId(), applicationId, "application.status.changed", requestId,
                Map.of("applicationId", applicationId, "status", normalizedStatus));
        return requireApplication(actor.tenantId(), applicationId);
    }

    @Override
    @Transactional
    public CredentialSecret rotateCredential(AuthPrincipal actor, UUID applicationId, Instant expiresAt,
            String requestId) {
        requireAdmin(actor);
        requireApplication(actor.tenantId(), applicationId);
        validateExpiry(expiresAt);
        jdbc.update("""
                UPDATE open_platform_credentials SET status = 'REVOKED', revoked_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND application_id = ? AND status = 'ACTIVE'
                """, actor.tenantId(), applicationId);
        revokeApplicationTokens(actor.tenantId(), applicationId);
        CredentialSecret result = createCredential(actor.tenantId(), applicationId, expiresAt);
        auditHuman(actor, applicationId, "OPEN_PLATFORM_CREDENTIAL_ROTATED", "CREDENTIAL",
                result.credentialId().toString(), requestId, Map.of("expiresAt", String.valueOf(expiresAt)));
        return result;
    }

    @Override
    @Transactional
    public void revokeCredentials(AuthPrincipal actor, UUID applicationId, String requestId) {
        requireAdmin(actor);
        requireApplication(actor.tenantId(), applicationId);
        jdbc.update("""
                UPDATE open_platform_credentials SET status = 'REVOKED', revoked_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND application_id = ? AND status = 'ACTIVE'
                """, actor.tenantId(), applicationId);
        revokeApplicationTokens(actor.tenantId(), applicationId);
        auditHuman(actor, applicationId, "OPEN_PLATFORM_CREDENTIALS_REVOKED", "APPLICATION",
                applicationId.toString(), requestId, Map.of());
    }

    @Override
    @Transactional
    public TokenResponse issueToken(UUID applicationId, String secret, String sourceIp, String requestId) {
        if (secret == null || secret.length() < 32) authFailed();
        List<Map<String, Object>> apps = jdbc.queryForList("""
                SELECT id, tenant_id, display_name, status, scopes::text AS scopes,
                       ip_allowlist::text AS ip_allowlist, app_rate_limit_per_minute,
                       tenant_rate_limit_per_minute
                FROM open_platform_applications WHERE id = ?
                """, applicationId);
        if (apps.size() != 1 || !"ACTIVE".equals(apps.getFirst().get("status"))) authFailed();
        Map<String, Object> app = apps.getFirst();
        UUID tenantId = (UUID) app.get("tenant_id");
        List<Map<String, Object>> credentials = jdbc.queryForList("""
                SELECT id, secret_hash, expires_at FROM open_platform_credentials
                WHERE tenant_id = ? AND application_id = ? AND status = 'ACTIVE'
                  AND (expires_at IS NULL OR expires_at > CURRENT_TIMESTAMP)
                ORDER BY created_at DESC
                """, tenantId, applicationId);
        Map<String, Object> matched = credentials.stream()
                .filter(row -> passwordEncoder.matches(secret, String.valueOf(row.get("secret_hash"))))
                .findFirst().orElse(null);
        if (matched == null) authFailed();
        UUID credentialId = (UUID) matched.get("id");
        List<String> allowlist = readStrings(String.valueOf(app.get("ip_allowlist")));
        if (!IpAllowlist.permits(allowlist, sourceIp)) {
            auditMachine(tenantId, applicationId, credentialId, "OPEN_PLATFORM_AUTH_IP_DENIED", "APPLICATION",
                    applicationId.toString(), requestId, sourceIp, Map.of());
            throw new OpenPlatformException(403, "OPEN_PLATFORM_IP_NOT_ALLOWED", "来源 IP 不在应用 allowlist");
        }
        String rawToken = OpenPlatformSecrets.randomSecret(32);
        Instant expiresAt = Instant.now().plus(15, ChronoUnit.MINUTES);
        String scopes = String.valueOf(app.get("scopes"));
        jdbc.update("""
                INSERT INTO open_platform_access_tokens
                    (token_hash, tenant_id, application_id, credential_id, scopes, expires_at)
                VALUES (?, ?, ?, ?, ?::jsonb, ?)
                """, OpenPlatformSecrets.sha256(rawToken), tenantId, applicationId, credentialId, scopes,
                java.sql.Timestamp.from(expiresAt));
        jdbc.update("""
                UPDATE open_platform_credentials SET last_used_at = CURRENT_TIMESTAMP, last_used_ip = ?
                WHERE tenant_id = ? AND id = ?
                """, sourceIp, tenantId, credentialId);
        auditMachine(tenantId, applicationId, credentialId, "OPEN_PLATFORM_TOKEN_ISSUED", "APPLICATION",
                applicationId.toString(), requestId, sourceIp, Map.of("expiresAt", expiresAt.toString()));
        return new TokenResponse(rawToken, "HaoChat-App", expiresAt, Set.copyOf(readStrings(scopes)));
    }

    @Override
    @Transactional
    public MachinePrincipal resolveToken(String token, String sourceIp, String requestId) {
        if (token == null || token.length() < 32) authFailed();
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT t.tenant_id, t.application_id, t.credential_id, t.scopes::text AS scopes,
                       a.display_name, a.status AS app_status, a.ip_allowlist::text AS ip_allowlist,
                       a.app_rate_limit_per_minute, a.tenant_rate_limit_per_minute,
                       c.status AS credential_status, c.expires_at AS credential_expires_at
                FROM open_platform_access_tokens t
                JOIN open_platform_applications a ON a.tenant_id = t.tenant_id AND a.id = t.application_id
                JOIN open_platform_credentials c ON c.tenant_id = t.tenant_id AND c.id = t.credential_id
                WHERE t.token_hash = ? AND t.revoked_at IS NULL AND t.expires_at > CURRENT_TIMESTAMP
                """, OpenPlatformSecrets.sha256(token));
        if (rows.size() != 1) authFailed();
        Map<String, Object> row = rows.getFirst();
        if (!"ACTIVE".equals(row.get("app_status")) || !"ACTIVE".equals(row.get("credential_status"))) authFailed();
        java.sql.Timestamp credentialExpiry = (java.sql.Timestamp) row.get("credential_expires_at");
        if (credentialExpiry != null && credentialExpiry.toInstant().isBefore(Instant.now())) authFailed();
        UUID tenantId = (UUID) row.get("tenant_id");
        UUID appId = (UUID) row.get("application_id");
        UUID credentialId = (UUID) row.get("credential_id");
        if (!IpAllowlist.permits(readStrings(String.valueOf(row.get("ip_allowlist"))), sourceIp)) {
            auditMachine(tenantId, appId, credentialId, "OPEN_PLATFORM_REQUEST_IP_DENIED", "APPLICATION",
                    appId.toString(), requestId, sourceIp, Map.of());
            throw new OpenPlatformException(403, "OPEN_PLATFORM_IP_NOT_ALLOWED", "来源 IP 不在应用 allowlist");
        }
        jdbc.update("""
                UPDATE open_platform_access_tokens SET last_used_at = CURRENT_TIMESTAMP, last_used_ip = ?
                WHERE token_hash = ?
                """, sourceIp, OpenPlatformSecrets.sha256(token));
        jdbc.update("""
                UPDATE open_platform_applications SET last_used_at = CURRENT_TIMESTAMP, last_used_ip = ?
                WHERE tenant_id = ? AND id = ?
                """, sourceIp, tenantId, appId);
        return new MachinePrincipal(tenantId, appId, credentialId,
                Set.copyOf(readStrings(String.valueOf(row.get("scopes")))), String.valueOf(row.get("display_name")),
                sourceIp, (Integer) row.get("app_rate_limit_per_minute"),
                (Integer) row.get("tenant_rate_limit_per_minute"));
    }

    @Override
    public RateLimitDecision consumeRateLimit(MachinePrincipal principal) {
        long minute = Instant.now().getEpochSecond() / 60;
        int appCount = incrementRate("haochat:open-platform:rate:app:" + principal.applicationId() + ":" + minute);
        int tenantCount = incrementRate("haochat:open-platform:rate:tenant:" + principal.tenantId() + ":" + minute);
        if (rateWindows.size() > 50_000) rateWindows.keySet().removeIf(key -> !key.endsWith(":" + minute));
        boolean allowed = appCount <= principal.appRateLimitPerMinute()
                && tenantCount <= principal.tenantRateLimitPerMinute();
        return new RateLimitDecision(allowed, principal.appRateLimitPerMinute(),
                principal.tenantRateLimitPerMinute(), (int) (60 - Instant.now().getEpochSecond() % 60));
    }

    private int incrementRate(String key) {
        if (!"memory".equalsIgnoreCase(rateLimitBackend) && Instant.now().isAfter(redisUnavailableUntil)) {
            try {
                Long count = redis.execute(RATE_INCREMENT_SCRIPT, List.of(key), "60");
                if (count != null) return Math.toIntExact(count);
            } catch (RedisConnectionFailureException exception) {
                redisUnavailableUntil = Instant.now().plusSeconds(30);
                LOGGER.warn("Open-platform distributed rate limiter unavailable; using bounded local fallback");
            } catch (RuntimeException exception) {
                redisUnavailableUntil = Instant.now().plusSeconds(30);
                LOGGER.warn("Open-platform distributed rate limiter failed; using bounded local fallback: {}",
                        exception.getClass().getSimpleName());
            }
        }
        return rateWindows.computeIfAbsent(key, ignored -> new AtomicInteger()).incrementAndGet();
    }

    @Override
    @Transactional
    public WebhookCreated createWebhook(AuthPrincipal actor, UUID applicationId, String eventType,
            String endpointUrl, int maxAttempts, String requestId) {
        requireAdmin(actor);
        requireApplication(actor.tenantId(), applicationId);
        if (!EVENTS.contains(eventType)) {
            throw new OpenPlatformException(400, "OPEN_PLATFORM_WEBHOOK_EVENT_INVALID", "事件类型不在允许清单");
        }
        if (maxAttempts < 1 || maxAttempts > 10) {
            throw new OpenPlatformException(400, "OPEN_PLATFORM_WEBHOOK_RETRY_INVALID", "maxAttempts 必须为 1 至 10");
        }
        addressPolicy.validate(endpointUrl);
        UUID id = UUID.randomUUID();
        String secret = signer.deriveSecret(id, 1);
        jdbc.update("""
                INSERT INTO open_platform_webhook_subscriptions
                    (id, tenant_id, application_id, event_type, endpoint_url, signing_secret_hash,
                     max_attempts, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, id, actor.tenantId(), applicationId, eventType, endpointUrl,
                passwordEncoder.encode(secret), maxAttempts, actor.userId());
        auditHuman(actor, applicationId, "OPEN_PLATFORM_WEBHOOK_CREATED", "WEBHOOK_SUBSCRIPTION", id.toString(),
                requestId, Map.of("eventType", eventType));
        return new WebhookCreated(requireWebhook(actor.tenantId(), applicationId, id), secret);
    }

    @Override
    public List<WebhookSubscription> webhooks(AuthPrincipal actor, UUID applicationId) {
        requireAdmin(actor);
        requireApplication(actor.tenantId(), applicationId);
        return jdbc.query("""
                SELECT * FROM open_platform_webhook_subscriptions
                WHERE tenant_id = ? AND application_id = ? ORDER BY created_at DESC
                """, (rs, row) -> mapWebhook(rs), actor.tenantId(), applicationId);
    }

    @Override
    @Transactional
    public WebhookSubscription updateWebhook(AuthPrincipal actor, UUID applicationId, UUID subscriptionId,
            String status, String requestId) {
        requireAdmin(actor);
        requireApplication(actor.tenantId(), applicationId);
        String normalized = normalizeStatus(status, Set.of("ACTIVE", "SUSPENDED", "REVOKED"));
        WebhookSubscription current = webhook(actor.tenantId(), applicationId, subscriptionId, false);
        if ("REVOKED".equals(current.status()) && !"REVOKED".equals(normalized)) {
            throw new OpenPlatformException(409, "OPEN_PLATFORM_WEBHOOK_REVOKED",
                    "已撤销订阅不能重新启用");
        }
        int changed = jdbc.update("""
                UPDATE open_platform_webhook_subscriptions
                SET status = ?, updated_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND application_id = ? AND id = ?
                """, normalized, actor.tenantId(), applicationId, subscriptionId);
        if (changed == 0) notFound();
        auditHuman(actor, applicationId, "OPEN_PLATFORM_WEBHOOK_STATUS_CHANGED", "WEBHOOK_SUBSCRIPTION",
                subscriptionId.toString(), requestId, Map.of("status", normalized));
        return webhook(actor.tenantId(), applicationId, subscriptionId, false);
    }

    @Override
    @Transactional
    public WebhookCreated rotateWebhookSecret(AuthPrincipal actor, UUID applicationId, UUID subscriptionId,
            String requestId) {
        requireAdmin(actor);
        WebhookSubscription current = webhook(actor.tenantId(), applicationId, subscriptionId, false);
        if ("REVOKED".equals(current.status())) {
            throw new OpenPlatformException(409, "OPEN_PLATFORM_WEBHOOK_REVOKED",
                    "已撤销订阅不能轮换签名 secret");
        }
        int version = current.signingSecretVersion() + 1;
        String secret = signer.deriveSecret(subscriptionId, version);
        jdbc.update("""
                UPDATE open_platform_webhook_subscriptions
                SET signing_secret_version = ?, signing_secret_hash = ?, updated_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND application_id = ? AND id = ?
                """, version, passwordEncoder.encode(secret), actor.tenantId(), applicationId, subscriptionId);
        auditHuman(actor, applicationId, "OPEN_PLATFORM_WEBHOOK_SECRET_ROTATED", "WEBHOOK_SUBSCRIPTION",
                subscriptionId.toString(), requestId, Map.of("signingSecretVersion", version));
        return new WebhookCreated(webhook(actor.tenantId(), applicationId, subscriptionId, false), secret);
    }

    @Override
    public List<WebhookDelivery> deliveries(AuthPrincipal actor, String status, int requestedLimit) {
        requireAdmin(actor);
        int limit = Math.max(1, Math.min(requestedLimit, 200));
        String normalized = status == null || status.isBlank() ? null
                : normalizeStatus(status, Set.of("PENDING", "DELIVERING", "DELIVERED", "DEAD_LETTER"));
        List<WebhookDelivery> deliveries = jdbc.query("""
                SELECT d.* FROM open_platform_webhook_deliveries d
                WHERE d.tenant_id = ? AND (? IS NULL OR d.status = ?)
                ORDER BY d.created_at DESC LIMIT ?
                """, (rs, row) -> mapDelivery(rs, List.of()), actor.tenantId(), normalized, normalized, limit);
        return deliveries.stream().map(delivery -> new WebhookDelivery(delivery.id(), delivery.applicationId(),
                delivery.subscriptionId(), delivery.eventId(), delivery.eventType(), delivery.eventVersion(),
                delivery.idempotencyKey(), delivery.status(), delivery.attemptCount(), delivery.nextAttemptAt(),
                delivery.lastFailureCode(), delivery.replayOf(), delivery.createdAt(), delivery.completedAt(),
                attempts(actor.tenantId(), delivery.id()))).toList();
    }

    @Override
    @Transactional
    public WebhookDelivery replay(AuthPrincipal actor, UUID deliveryId, String requestId) {
        requireAdmin(actor);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT * FROM open_platform_webhook_deliveries
                WHERE tenant_id = ? AND id = ? AND status = 'DEAD_LETTER'
                """, actor.tenantId(), deliveryId);
        if (rows.size() != 1) {
            throw new OpenPlatformException(409, "OPEN_PLATFORM_WEBHOOK_NOT_REPLAYABLE",
                    "仅当前租户 DEAD_LETTER 投递可重放");
        }
        Map<String, Object> original = rows.getFirst();
        UUID subscriptionId = (UUID) original.get("subscription_id");
        Map<String, Object> envelope = readMap(String.valueOf(original.get("envelope")));
        UUID newEventId = UUID.randomUUID();
        String idempotencyKey = "replay:" + deliveryId + ":" + newEventId;
        envelope.put("eventId", newEventId.toString());
        envelope.put("idempotencyKey", idempotencyKey);
        envelope.put("replayOf", deliveryId.toString());
        WebhookSubscription subscription = requireWebhook(actor.tenantId(),
                (UUID) original.get("application_id"), subscriptionId);
        addressPolicy.validate(subscription.endpointUrl());
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO open_platform_webhook_deliveries
                    (id, tenant_id, application_id, subscription_id, event_id, event_type, event_version,
                     envelope, idempotency_key, replay_of)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)
                """, id, actor.tenantId(), original.get("application_id"), subscriptionId, newEventId,
                original.get("event_type"), original.get("event_version"), write(envelope), idempotencyKey, deliveryId);
        auditHuman(actor, (UUID) original.get("application_id"), "OPEN_PLATFORM_WEBHOOK_REPLAYED", "DELIVERY",
                id.toString(), requestId, Map.of("replayOf", deliveryId.toString()));
        return requireDelivery(actor.tenantId(), id);
    }

    @Override
    @Transactional
    public BotIdentity bindBot(AuthPrincipal actor, UUID applicationId, String displayName, String requestId) {
        requireAdmin(actor);
        requireApplication(actor.tenantId(), applicationId);
        UUID requestedUserId = UUID.randomUUID();
        String botName = "[Bot] " + requiredName(displayName);
        UUID botUserId = identities.provisionBotIdentity(actor.tenantId(), requestedUserId,
                "bot-" + applicationId.toString().replace("-", ""), botName);
        jdbc.update("""
                INSERT INTO open_platform_bot_identities
                    (application_id, tenant_id, bot_user_id, display_name, created_by)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (application_id) DO UPDATE SET display_name = EXCLUDED.display_name
                """, applicationId, actor.tenantId(), botUserId, botName, actor.userId());
        auditHuman(actor, applicationId, "OPEN_PLATFORM_BOT_BOUND", "BOT", botUserId.toString(), requestId,
                Map.of("senderType", "BOT"));
        return requireBot(actor.tenantId(), applicationId);
    }

    @Override
    @Transactional
    public BotInstallation installBot(AuthPrincipal actor, UUID applicationId, String targetType, UUID targetId,
            String requestId) {
        requireAdmin(actor);
        BotIdentity bot = requireBot(actor.tenantId(), applicationId);
        String type = normalizeStatus(targetType, Set.of("DIRECT", "GROUP"));
        UUID installedTarget;
        if ("DIRECT".equals(type)) {
            if (!actor.userId().equals(targetId)) {
                throw new OpenPlatformException(403, "OPEN_PLATFORM_BOT_DIRECT_TARGET_DENIED",
                        "DIRECT 安装仅允许管理员为本人创建与机器人的会话");
            }
            AuthPrincipal botActor = botActor(actor.tenantId(), bot);
            installedTarget = directMessaging.open(botActor, actor.userId(), requestId).id();
        } else {
            groups.invite(actor, targetId, List.of(bot.botUserId()), requestId);
            installedTarget = targetId;
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO open_platform_bot_installations
                    (id, tenant_id, application_id, bot_user_id, target_type, target_id, installed_by)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (application_id, target_type, target_id)
                DO UPDATE SET status = 'ACTIVE', removed_at = NULL, installed_by = EXCLUDED.installed_by,
                              installed_at = CURRENT_TIMESTAMP
                """, id, actor.tenantId(), applicationId, bot.botUserId(), type, installedTarget, actor.userId());
        BotInstallation installation = requireInstallation(actor.tenantId(), applicationId, type, installedTarget);
        auditHuman(actor, applicationId, "OPEN_PLATFORM_BOT_INSTALLED", "BOT_INSTALLATION",
                installation.id().toString(), requestId, Map.of("targetType", type, "targetId", installedTarget));
        publishEvent(actor.tenantId(), applicationId, "bot.installation.changed", requestId,
                Map.of("installationId", installation.id(), "targetType", type, "targetId", installedTarget,
                        "status", "ACTIVE"));
        return installation;
    }

    @Override
    public List<BotInstallation> botInstallations(AuthPrincipal actor, UUID applicationId) {
        requireAdmin(actor);
        requireApplication(actor.tenantId(), applicationId);
        return jdbc.query("""
                SELECT * FROM open_platform_bot_installations
                WHERE tenant_id = ? AND application_id = ? ORDER BY installed_at DESC
                """, (rs, row) -> mapInstallation(rs), actor.tenantId(), applicationId);
    }

    @Override
    @Transactional
    public void removeBot(AuthPrincipal actor, UUID applicationId, UUID installationId, String requestId) {
        requireAdmin(actor);
        List<BotInstallation> rows = jdbc.query("""
                SELECT * FROM open_platform_bot_installations
                WHERE tenant_id = ? AND application_id = ? AND id = ? AND status = 'ACTIVE'
                """, (rs, row) -> mapInstallation(rs), actor.tenantId(), applicationId, installationId);
        if (rows.size() != 1) notFound();
        BotInstallation installation = rows.getFirst();
        if ("GROUP".equals(installation.targetType())) {
            groups.remove(actor, installation.targetId(), installation.botUserId(), requestId);
        }
        jdbc.update("""
                UPDATE open_platform_bot_installations SET status = 'REMOVED', removed_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND id = ?
                """, actor.tenantId(), installationId);
        auditHuman(actor, applicationId, "OPEN_PLATFORM_BOT_REMOVED", "BOT_INSTALLATION",
                installationId.toString(), requestId, Map.of("targetType", installation.targetType()));
    }

    @Override
    @Transactional
    public BotMessageResult sendBotText(MachinePrincipal principal, String targetType, UUID targetId,
            String idempotencyKey, String content, String requestId) {
        if (!principal.hasScope(OpenPlatformScopes.BOT_TEXT_SEND)) {
            throw new OpenPlatformException(403, "OPEN_PLATFORM_SCOPE_REQUIRED", "缺少 bot.text.send scope");
        }
        String type = normalizeStatus(targetType, Set.of("DIRECT", "GROUP"));
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 160) {
            throw new OpenPlatformException(400, "OPEN_PLATFORM_IDEMPOTENCY_KEY_INVALID", "幂等键必填且不超过 160 字符");
        }
        if (content == null || content.isBlank() || content.length() > 4000) {
            throw new OpenPlatformException(400, "OPEN_PLATFORM_BOT_TEXT_INVALID", "机器人仅可发送 1 至 4000 字纯文本");
        }
        BotIdentity bot = requireBot(principal.tenantId(), principal.applicationId());
        BotInstallation installation = requireInstallation(principal.tenantId(), principal.applicationId(), type,
                targetId);
        List<Map<String, Object>> prior = jdbc.queryForList("""
                SELECT client_message_id, message_id FROM open_platform_bot_requests
                WHERE tenant_id = ? AND application_id = ? AND target_type = ? AND target_id = ?
                  AND idempotency_key = ?
                """, principal.tenantId(), principal.applicationId(), type, targetId, idempotencyKey);
        if (!prior.isEmpty() && prior.getFirst().get("message_id") != null) {
            return new BotMessageResult((UUID) prior.getFirst().get("message_id"),
                    (UUID) prior.getFirst().get("client_message_id"), type, targetId, "BOT", true);
        }
        UUID clientMessageId = UUID.nameUUIDFromBytes((principal.applicationId() + ":" + type + ":" + targetId
                + ":" + idempotencyKey).getBytes(StandardCharsets.UTF_8));
        try {
            jdbc.update("""
                    INSERT INTO open_platform_bot_requests
                        (id, tenant_id, application_id, target_type, target_id, idempotency_key, client_message_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), principal.tenantId(), principal.applicationId(), type, targetId,
                    idempotencyKey, clientMessageId);
        } catch (DuplicateKeyException ignored) {
            // The public messaging ports are also idempotent on clientMessageId.
        }
        AuthPrincipal actor = botActor(principal.tenantId(), bot);
        UUID messageId = "DIRECT".equals(type)
                ? directMessaging.send(actor, installation.targetId(), clientMessageId, content, requestId).id()
                : groups.send(actor, installation.targetId(), clientMessageId, content, requestId).id();
        jdbc.update("""
                UPDATE open_platform_bot_requests SET message_id = ?
                WHERE tenant_id = ? AND application_id = ? AND target_type = ? AND target_id = ?
                  AND idempotency_key = ?
                """, messageId, principal.tenantId(), principal.applicationId(), type, targetId, idempotencyKey);
        auditMachine(principal.tenantId(), principal.applicationId(), principal.credentialId(),
                "OPEN_PLATFORM_BOT_TEXT_SENT", "MESSAGE", messageId.toString(), requestId, principal.sourceIp(),
                Map.of("targetType", type, "targetId", targetId.toString(), "senderType", "BOT"));
        publishEvent(principal.tenantId(), principal.applicationId(), "message.bot.created", requestId,
                Map.of("messageId", messageId, "targetType", type, "targetId", targetId,
                        "botUserId", bot.botUserId(), "senderType", "BOT"));
        return new BotMessageResult(messageId, clientMessageId, type, targetId, "BOT", false);
    }

    @Override
    public List<AuditEvent> audit(AuthPrincipal actor, int requestedLimit) {
        requireAdmin(actor);
        int limit = Math.max(1, Math.min(requestedLimit, 200));
        return jdbc.query("""
                SELECT id, actor_kind, actor_id, application_id, event_type, target_type, target_id,
                       request_id, source_ip, metadata::text AS metadata, created_at
                FROM open_platform_audit_events WHERE tenant_id = ? ORDER BY created_at DESC LIMIT ?
                """, (rs, row) -> new AuditEvent(rs.getObject("id", UUID.class), rs.getString("actor_kind"),
                        rs.getObject("actor_id", UUID.class), rs.getObject("application_id", UUID.class),
                        rs.getString("event_type"), rs.getString("target_type"), rs.getString("target_id"),
                        rs.getString("request_id"), rs.getString("source_ip"), rs.getString("metadata"),
                        rs.getTimestamp("created_at").toInstant()), actor.tenantId(), limit);
    }

    private void publishEvent(UUID tenantId, UUID applicationId, String eventType, String correlationId,
            Map<String, ?> payload) {
        if (!EVENTS.contains(eventType)) throw new IllegalArgumentException("Event not allowlisted");
        UUID eventId = UUID.randomUUID();
        Instant occurredAt = Instant.now();
        String idempotencyKey = eventType + ":" + eventId;
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", eventId.toString());
        envelope.put("eventType", eventType);
        envelope.put("eventVersion", "v1");
        envelope.put("tenantId", tenantId.toString());
        envelope.put("occurredAt", occurredAt.toString());
        envelope.put("correlationId", correlationId);
        envelope.put("idempotencyKey", idempotencyKey);
        envelope.put("payload", payload);
        List<UUID> subscriptionIds = jdbc.queryForList("""
                SELECT id FROM open_platform_webhook_subscriptions
                WHERE tenant_id = ? AND application_id = ? AND event_type = ? AND status = 'ACTIVE'
                """, UUID.class, tenantId, applicationId, eventType);
        for (UUID subscriptionId : subscriptionIds) {
            jdbc.update("""
                    INSERT INTO open_platform_webhook_deliveries
                        (id, tenant_id, application_id, subscription_id, event_id, event_type, event_version,
                         envelope, idempotency_key)
                    VALUES (?, ?, ?, ?, ?, ?, 'v1', ?::jsonb, ?)
                    ON CONFLICT (subscription_id, event_id) DO NOTHING
                    """, UUID.randomUUID(), tenantId, applicationId, subscriptionId, eventId, eventType,
                    write(envelope), idempotencyKey);
        }
    }

    private CredentialSecret createCredential(UUID tenantId, UUID applicationId, Instant expiresAt) {
        UUID id = UUID.randomUUID();
        String secret = "hc_app_" + OpenPlatformSecrets.randomSecret(32);
        jdbc.update("""
                INSERT INTO open_platform_credentials
                    (id, tenant_id, application_id, secret_hash, secret_prefix, expires_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, id, tenantId, applicationId, passwordEncoder.encode(secret), secret.substring(0, 15),
                expiresAt == null ? null : java.sql.Timestamp.from(expiresAt));
        return new CredentialSecret(id, secret, expiresAt);
    }

    private ApplicationView requireApplication(UUID tenantId, UUID applicationId) {
        List<ApplicationView> rows = jdbc.query("""
                SELECT * FROM open_platform_applications WHERE tenant_id = ? AND id = ?
                """, (rs, row) -> mapApplication(rs), tenantId, applicationId);
        if (rows.size() != 1) notFound();
        return withCredentials(tenantId, rows.getFirst());
    }

    private ApplicationView withCredentials(UUID tenantId, ApplicationView app) {
        List<CredentialView> credentials = jdbc.query("""
                SELECT * FROM open_platform_credentials WHERE tenant_id = ? AND application_id = ?
                ORDER BY created_at DESC
                """, (rs, row) -> mapCredential(rs), tenantId, app.id());
        return new ApplicationView(app.id(), app.ownerUserId(), app.displayName(), app.status(), app.scopes(),
                app.ipAllowlist(), app.appRateLimitPerMinute(), app.tenantRateLimitPerMinute(), app.lastUsedAt(),
                app.lastUsedIp(), credentials, app.createdAt());
    }

    private ApplicationView mapApplication(ResultSet rs) throws SQLException {
        return new ApplicationView(rs.getObject("id", UUID.class), rs.getObject("owner_user_id", UUID.class),
                rs.getString("display_name"), rs.getString("status"),
                Set.copyOf(readStrings(rs.getString("scopes"))), readStrings(rs.getString("ip_allowlist")),
                rs.getInt("app_rate_limit_per_minute"), rs.getInt("tenant_rate_limit_per_minute"),
                instant(rs, "last_used_at"), rs.getString("last_used_ip"), List.of(),
                rs.getTimestamp("created_at").toInstant());
    }

    private CredentialView mapCredential(ResultSet rs) throws SQLException {
        return new CredentialView(rs.getObject("id", UUID.class), rs.getString("secret_prefix"),
                rs.getString("status"), instant(rs, "expires_at"), instant(rs, "last_used_at"),
                rs.getString("last_used_ip"), rs.getTimestamp("created_at").toInstant(), instant(rs, "revoked_at"));
    }

    private WebhookSubscription requireWebhook(UUID tenantId, UUID applicationId, UUID subscriptionId) {
        return webhook(tenantId, applicationId, subscriptionId, true);
    }

    private WebhookSubscription webhook(UUID tenantId, UUID applicationId, UUID subscriptionId,
            boolean activeOnly) {
        List<WebhookSubscription> rows = jdbc.query("""
                SELECT * FROM open_platform_webhook_subscriptions
                WHERE tenant_id = ? AND application_id = ? AND id = ?
                  AND (? = FALSE OR status = 'ACTIVE')
                """, (rs, row) -> mapWebhook(rs), tenantId, applicationId, subscriptionId, activeOnly);
        if (rows.size() != 1) notFound();
        return rows.getFirst();
    }

    private WebhookSubscription mapWebhook(ResultSet rs) throws SQLException {
        return new WebhookSubscription(rs.getObject("id", UUID.class),
                rs.getObject("application_id", UUID.class), rs.getString("event_type"),
                rs.getString("event_version"), rs.getString("endpoint_url"), rs.getString("status"),
                rs.getInt("max_attempts"), rs.getInt("signing_secret_version"),
                rs.getTimestamp("created_at").toInstant());
    }

    private WebhookDelivery requireDelivery(UUID tenantId, UUID deliveryId) {
        List<WebhookDelivery> rows = jdbc.query("""
                SELECT * FROM open_platform_webhook_deliveries WHERE tenant_id = ? AND id = ?
                """, (rs, row) -> mapDelivery(rs, List.of()), tenantId, deliveryId);
        if (rows.size() != 1) notFound();
        return rows.getFirst();
    }

    private WebhookDelivery mapDelivery(ResultSet rs, List<WebhookAttempt> attempts) throws SQLException {
        return new WebhookDelivery(rs.getObject("id", UUID.class), rs.getObject("application_id", UUID.class),
                rs.getObject("subscription_id", UUID.class), rs.getObject("event_id", UUID.class),
                rs.getString("event_type"), rs.getString("event_version"), rs.getString("idempotency_key"),
                rs.getString("status"), rs.getInt("attempt_count"), rs.getTimestamp("next_attempt_at").toInstant(),
                rs.getString("last_failure_code"), rs.getObject("replay_of", UUID.class),
                rs.getTimestamp("created_at").toInstant(), instant(rs, "completed_at"), attempts);
    }

    private List<WebhookAttempt> attempts(UUID tenantId, UUID deliveryId) {
        return jdbc.query("""
                SELECT * FROM open_platform_webhook_attempts
                WHERE tenant_id = ? AND delivery_id = ? ORDER BY attempt_no
                """, (rs, row) -> new WebhookAttempt(rs.getInt("attempt_no"),
                        rs.getTimestamp("attempted_at").toInstant(), instant(rs, "completed_at"),
                        (Integer) rs.getObject("http_status"), rs.getString("failure_code"),
                        rs.getLong("duration_ms")), tenantId, deliveryId);
    }

    private BotIdentity requireBot(UUID tenantId, UUID applicationId) {
        List<BotIdentity> rows = jdbc.query("""
                SELECT * FROM open_platform_bot_identities
                WHERE tenant_id = ? AND application_id = ? AND status = 'ACTIVE'
                """, (rs, row) -> new BotIdentity(rs.getObject("application_id", UUID.class),
                        rs.getObject("bot_user_id", UUID.class), rs.getString("display_name"),
                        rs.getString("status"), rs.getTimestamp("created_at").toInstant()), tenantId, applicationId);
        if (rows.size() != 1) {
            throw new OpenPlatformException(409, "OPEN_PLATFORM_BOT_NOT_BOUND", "应用尚未绑定可用机器人身份");
        }
        return rows.getFirst();
    }

    private BotInstallation requireInstallation(UUID tenantId, UUID applicationId, String type, UUID targetId) {
        List<BotInstallation> rows = jdbc.query("""
                SELECT * FROM open_platform_bot_installations
                WHERE tenant_id = ? AND application_id = ? AND target_type = ? AND target_id = ?
                  AND status = 'ACTIVE'
                """, (rs, row) -> mapInstallation(rs), tenantId, applicationId, type, targetId);
        if (rows.size() != 1) {
            throw new OpenPlatformException(403, "OPEN_PLATFORM_BOT_NOT_INSTALLED",
                    "机器人未安装到目标或安装已移除");
        }
        return rows.getFirst();
    }

    private BotInstallation mapInstallation(ResultSet rs) throws SQLException {
        return new BotInstallation(rs.getObject("id", UUID.class), rs.getObject("application_id", UUID.class),
                rs.getObject("bot_user_id", UUID.class), rs.getString("target_type"),
                rs.getObject("target_id", UUID.class), rs.getString("status"),
                rs.getTimestamp("installed_at").toInstant(), instant(rs, "removed_at"));
    }

    private AuthPrincipal botActor(UUID tenantId, BotIdentity bot) {
        return new AuthPrincipal(tenantId, bot.botUserId(), "bot", bot.displayName(), "MEMBER");
    }

    private void revokeApplicationTokens(UUID tenantId, UUID applicationId) {
        jdbc.update("""
                UPDATE open_platform_access_tokens SET revoked_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND application_id = ? AND revoked_at IS NULL
                """, tenantId, applicationId);
    }

    private void requireAdmin(AuthPrincipal actor) {
        if (actor == null || !actor.isTenantAdmin()) {
            throw new OpenPlatformException(403, "OPEN_PLATFORM_ADMIN_REQUIRED", "仅租户管理员可管理开放平台");
        }
    }

    private void validateRates(int appRateLimit, int tenantRateLimit) {
        if (appRateLimit < 1 || appRateLimit > 10_000 || tenantRateLimit < appRateLimit
                || tenantRateLimit > 100_000) {
            throw new OpenPlatformException(400, "OPEN_PLATFORM_RATE_LIMIT_INVALID", "应用/租户限流配置非法");
        }
    }

    private void validateExpiry(Instant expiresAt) {
        if (expiresAt != null && !expiresAt.isAfter(Instant.now().plusSeconds(60))) {
            throw new OpenPlatformException(400, "OPEN_PLATFORM_CREDENTIAL_EXPIRY_INVALID", "凭据有效期必须在未来");
        }
    }

    private String requiredName(String value) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.isEmpty() || normalized.length() > 120) {
            throw new OpenPlatformException(400, "OPEN_PLATFORM_DISPLAY_NAME_INVALID", "显示名称长度必须为 1 至 120");
        }
        return normalized;
    }

    private String normalizeStatus(String value, Set<String> allowed) {
        String normalized = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (!allowed.contains(normalized)) {
            throw new OpenPlatformException(400, "OPEN_PLATFORM_VALUE_INVALID", "值不在允许清单");
        }
        return normalized;
    }

    private void authFailed() {
        throw new OpenPlatformException(401, "OPEN_PLATFORM_CREDENTIAL_INVALID", "应用凭据无效、过期或已撤销");
    }

    private void notFound() {
        throw new OpenPlatformException(404, "OPEN_PLATFORM_RESOURCE_NOT_FOUND", "开放平台资源不存在");
    }

    private void auditHuman(AuthPrincipal actor, UUID appId, String eventType, String targetType, String targetId,
            String requestId, Map<String, ?> metadata) {
        appendAudit(actor.tenantId(), "HUMAN", actor.userId(), appId, eventType, targetType, targetId, requestId,
                null, metadata);
    }

    private void auditMachine(UUID tenantId, UUID appId, UUID credentialId, String eventType, String targetType,
            String targetId, String requestId, String sourceIp, Map<String, ?> metadata) {
        appendAudit(tenantId, "APPLICATION", appId, appId, eventType, targetType, targetId, requestId, sourceIp,
                credentialId == null ? metadata : merge(metadata, "credentialId", credentialId.toString()));
    }

    private void appendAudit(UUID tenantId, String actorKind, UUID actorId, UUID appId, String eventType,
            String targetType, String targetId, String requestId, String sourceIp, Map<String, ?> metadata) {
        jdbc.update("""
                INSERT INTO open_platform_audit_events
                    (id, tenant_id, actor_kind, actor_id, application_id, event_type, target_type, target_id,
                     request_id, source_ip, metadata)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)
                """, UUID.randomUUID(), tenantId, actorKind, actorId, appId, eventType, targetType, targetId,
                requestId, sourceIp, write(metadata));
    }

    private Map<String, Object> merge(Map<String, ?> source, String key, Object value) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.putAll(source);
        result.put(key, value);
        return result;
    }

    private List<String> readStrings(String value) {
        try {
            return json.readValue(value, STRING_LIST);
        } catch (JacksonException exception) {
            throw new IllegalStateException("开放平台 JSON 数据损坏", exception);
        }
    }

    private Map<String, Object> readMap(String value) {
        try {
            return new LinkedHashMap<>(json.readValue(value, OBJECT_MAP));
        } catch (JacksonException exception) {
            throw new IllegalStateException("开放平台事件信封损坏", exception);
        }
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JacksonException exception) {
            throw new IllegalArgumentException("开放平台数据无法序列化", exception);
        }
    }

    private Instant instant(ResultSet rs, String column) throws SQLException {
        java.sql.Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
