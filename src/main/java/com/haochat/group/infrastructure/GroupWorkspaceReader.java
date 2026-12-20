package com.haochat.group.infrastructure;

import com.haochat.group.GroupService.GroupTaskLink;
import com.haochat.group.GroupService.GroupTaskSummary;
import com.haochat.group.GroupService.GroupWorkspaceSummary;
import com.haochat.identity.AuthPrincipal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/** Minimal chat projection. Membership is checked by GroupService before this owner-module query. */
final class GroupWorkspaceReader {
    private final NamedParameterJdbcTemplate jdbc;

    GroupWorkspaceReader(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    GroupWorkspaceSummary read(AuthPrincipal actor, UUID groupId) {
        Map<String, GroupTaskSummary> summaries = new HashMap<>();
        jdbc.query("""
                WITH active_tasks AS (
                    SELECT 'POLL' AS kind, p.id, p.title, p.closes_at AS ends_at, p.created_at,
                        NOT EXISTS(SELECT 1 FROM group_poll_votes v WHERE v.tenant_id=p.tenant_id
                            AND v.poll_id=p.id AND v.user_id=:user) AS pending
                    FROM group_polls p WHERE p.tenant_id=:tenant AND p.group_id=:group
                        AND p.status='OPEN' AND p.closes_at>statement_timestamp()
                    UNION ALL
                    SELECT 'CHECK_IN', c.id, c.title, c.ends_at, c.created_at,
                        NOT EXISTS(SELECT 1 FROM group_check_in_records r WHERE r.tenant_id=c.tenant_id
                            AND r.check_in_id=c.id AND r.user_id=:user)
                    FROM group_check_ins c WHERE c.tenant_id=:tenant AND c.group_id=:group
                        AND c.status='OPEN' AND c.starts_at<=statement_timestamp() AND c.ends_at>statement_timestamp()
                    UNION ALL
                    SELECT 'COLLECTION', t.id, t.title, t.due_at, t.created_at,
                        NOT EXISTS(SELECT 1 FROM group_collection_submissions s WHERE s.tenant_id=t.tenant_id
                            AND s.task_id=t.id AND s.submitter_user_id=:user)
                    FROM group_collection_tasks t WHERE t.tenant_id=:tenant AND t.group_id=:group
                        AND t.status='OPEN' AND t.due_at>statement_timestamp()
                ), ranked_tasks AS (
                    SELECT *, COUNT(*) OVER(PARTITION BY kind) AS active_count,
                        COUNT(*) FILTER(WHERE pending) OVER(PARTITION BY kind) AS pending_count,
                        ROW_NUMBER() OVER(PARTITION BY kind ORDER BY pending DESC, created_at DESC, id DESC) AS position
                    FROM active_tasks
                )
                SELECT kind,id,title,ends_at,active_count,pending_count FROM ranked_tasks WHERE position=1
                """, Map.of("tenant", actor.tenantId(), "group", groupId, "user", actor.userId()), rs -> {
                    summaries.put(rs.getString("kind"), new GroupTaskSummary(rs.getInt("active_count"),
                            rs.getInt("pending_count"), new GroupTaskLink(rs.getObject("id", UUID.class),
                            rs.getString("title"), rs.getTimestamp("ends_at").toInstant())));
                });
        GroupTaskSummary empty = new GroupTaskSummary(0, 0, null);
        return new GroupWorkspaceSummary(groupId, summaries.getOrDefault("POLL", empty),
                summaries.getOrDefault("CHECK_IN", empty), summaries.getOrDefault("COLLECTION", empty));
    }
}
