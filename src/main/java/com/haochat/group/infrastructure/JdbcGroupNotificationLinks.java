package com.haochat.group.infrastructure;

import com.haochat.group.api.GroupNotificationLinks;
import com.haochat.identity.AuthPrincipal;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcGroupNotificationLinks implements GroupNotificationLinks {
    private final NamedParameterJdbcTemplate jdbc;

    public JdbcGroupNotificationLinks(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<UUID, Link> visibleLinks(AuthPrincipal actor, Set<UUID> messageIds) {
        if (messageIds.isEmpty()) return Map.of();
        if (messageIds.size() > 200) throw new IllegalArgumentException("Notification page too large");
        Map<UUID, Link> links = new HashMap<>();
        jdbc.query("""
                SELECT m.id, m.group_id, m.edited_at IS NULL AND m.recalled_at IS NULL
                    AND NOT COALESCE(p.muted, false) AS preview_allowed
                FROM group_messages m
                JOIN group_chats g ON g.tenant_id=m.tenant_id AND g.id=m.group_id AND g.status='ACTIVE'
                JOIN group_members gm ON gm.tenant_id=m.tenant_id AND gm.group_id=m.group_id AND gm.user_id=:viewer
                JOIN identity_user_projection u ON u.tenant_id=m.tenant_id AND u.id=m.sender_user_id
                LEFT JOIN conversation_preferences p ON p.tenant_id=m.tenant_id AND p.user_id=gm.user_id
                    AND p.conversation_type='GROUP' AND p.conversation_id=m.group_id
                WHERE m.tenant_id=:tenant AND m.id IN (:messages)
                """, Map.of("tenant", actor.tenantId(), "viewer", actor.userId(), "messages", messageIds), rs -> {
            links.put(rs.getObject("id", UUID.class), new Link(rs.getObject("group_id", UUID.class),
                    rs.getBoolean("preview_allowed")));
        });
        return Map.copyOf(links);
    }
}
