package com.haochat.collaboration;

import com.haochat.group.api.GroupMessageCollaboration;
import com.haochat.identity.AuthContext;
import com.haochat.identity.AuthPrincipal;
import com.haochat.messaging.api.DirectMessageCollaboration;
import com.haochat.shared.api.RequestIdFilter;
import com.haochat.shared.audit.AuditLogPort;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/message-forwards")
public class MessageForwardController {
    private final DirectMessageCollaboration direct;
    private final GroupMessageCollaboration group;
    private final AuditLogPort auditLog;

    public MessageForwardController(DirectMessageCollaboration direct, GroupMessageCollaboration group,
            AuditLogPort auditLog) {
        this.direct = direct;
        this.group = group;
        this.auditLog = auditLog;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ForwardResult forward(@Valid @RequestBody ForwardRequest body, HttpServletRequest request) {
        AuthPrincipal actor = AuthContext.require(request);
        String requestId = (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
        List<Snapshot> snapshots = source(actor, body).stream().map(value -> new Snapshot(value.senderDisplayName(),
                value.messageType(), value.safeContent(), value.createdAt())).toList();
        String content = body.mode() == Mode.SINGLE
                ? "[转发] " + snapshots.getFirst().safeContent()
                : mergedContent(snapshots);
        if (content.length() > 4000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "合并转发摘要超过 4000 字");
        UUID messageId = switch (body.targetType()) {
            case DIRECT -> direct.sendForwarded(actor, body.targetConversationId(), body.clientMessageId(), content,
                    requestId);
            case GROUP -> group.sendForwarded(actor, body.targetConversationId(), body.clientMessageId(), content,
                    requestId);
        };
        auditLog.append(actor, "MESSAGE_FORWARDED", body.targetType().name(),
                body.targetConversationId().toString(), requestId, java.util.Map.of(
                        "sourceType", body.sourceType().name(), "targetType", body.targetType().name(),
                        "mode", body.mode().name(), "sourceCount", snapshots.size()));
        return new ForwardResult(messageId, snapshots.size(), body.mode());
    }

    private List<? extends SnapshotView> source(AuthPrincipal actor, ForwardRequest body) {
        if (body.mode() == Mode.SINGLE && body.messageIds().size() != 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "逐条转发只能选择一条消息");
        }
        return switch (body.sourceType()) {
            case DIRECT -> direct.snapshots(actor, body.sourceConversationId(), body.messageIds()).stream()
                    .map(value -> new Snapshot(value.senderDisplayName(), value.messageType(), value.safeContent(),
                            value.createdAt())).toList();
            case GROUP -> group.snapshots(actor, body.sourceConversationId(), body.messageIds()).stream()
                    .map(value -> new Snapshot(value.senderDisplayName(), value.messageType(), value.safeContent(),
                            value.createdAt())).toList();
        };
    }

    private String mergedContent(List<Snapshot> snapshots) {
        StringBuilder result = new StringBuilder("[合并转发，共 ").append(snapshots.size()).append(" 条]\n");
        snapshots.forEach(item -> result.append(item.senderDisplayName()).append("：")
                .append(item.safeContent()).append('\n'));
        return result.toString().trim();
    }

    public enum ConversationType { DIRECT, GROUP }
    public enum Mode { SINGLE, MERGED }
    public record ForwardRequest(@NotNull ConversationType sourceType, @NotNull UUID sourceConversationId,
            @NotEmpty @Size(max = 50) List<@NotNull UUID> messageIds, @NotNull ConversationType targetType,
            @NotNull UUID targetConversationId, @NotNull UUID clientMessageId, @NotNull Mode mode) { }
    public record ForwardResult(UUID messageId, int sourceCount, Mode mode) { }
    private interface SnapshotView {
        String senderDisplayName(); String messageType(); String safeContent(); java.time.Instant createdAt();
    }
    private record Snapshot(String senderDisplayName, String messageType, String safeContent,
            java.time.Instant createdAt) implements SnapshotView { }
}
