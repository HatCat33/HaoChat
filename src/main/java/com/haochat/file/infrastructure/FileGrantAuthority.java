package com.haochat.file.infrastructure;

import com.haochat.file.api.SecureFileAccess.Permission;
import com.haochat.identity.AuthPrincipal;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Shared grant boundary. Both callers hold the file row lock and validate their action grants first. */
final class FileGrantAuthority {
    private FileGrantAuthority() { }

    static void require(JdbcTemplate jdbc, AuthPrincipal actor, UUID fileId, Collection<Permission> permissions,
            Instant requestedExpiry, boolean delegated) {
        Map<Permission, Limit> limits = jdbc.query("""
                SELECT p.permission, BOOL_OR(p.expires_at IS NULL) unlimited, MAX(p.expires_at) expires_at
                FROM file_permissions p JOIN stored_files f ON f.tenant_id=p.tenant_id AND f.id=p.file_id
                WHERE p.tenant_id=? AND p.file_id=? AND p.user_id=? AND f.status='AVAILABLE'
                  AND p.revoked_at IS NULL AND (p.expires_at IS NULL OR p.expires_at>statement_timestamp())
                  AND (p.delegated=TRUE OR (p.source_type='OWNER' AND p.source_id=f.id AND p.user_id=f.owner_user_id))
                GROUP BY p.permission
                """, (rs, row) -> new Limit(Permission.valueOf(rs.getString("permission")), rs.getBoolean("unlimited"),
                        rs.getTimestamp("expires_at") == null ? null : rs.getTimestamp("expires_at").toInstant()),
                actor.tenantId(), fileId, actor.userId()).stream().collect(Collectors.toMap(Limit::permission, Function.identity()));
        EnumSet<Permission> required = EnumSet.of(Permission.MANAGE_PERMISSIONS);
        required.addAll(permissions);
        for (Permission permission : required) {
            Limit limit = limits.get(permission);
            if (limit == null) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, delegated
                        ? "DOCUMENT_DELEGATION_DENIED: 当前授权不可继续委托"
                        : "DOCUMENT_GRANT_EXCEEDS_ACTOR: 当前权限来源不可再授权");
            }
            if (!limit.unlimited() && (requestedExpiry == null || limit.expiresAt() == null
                    || requestedExpiry.isAfter(limit.expiresAt()))) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "DOCUMENT_GRANT_EXPIRY_EXCEEDS_AUTHORITY: 请在文档中心设置不超过自身委托期限的有效期");
            }
        }
    }

    private record Limit(Permission permission, boolean unlimited, Instant expiresAt) { }
}
