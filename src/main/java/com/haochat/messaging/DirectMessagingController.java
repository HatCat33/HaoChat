package com.haochat.messaging;

import com.haochat.identity.AuthContext;
import com.haochat.identity.AuthPrincipal;
import com.haochat.shared.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/messaging")
public class DirectMessagingController {

    private final DirectMessagingService messagingService;
    private final RealtimeTicketService ticketService;

    public DirectMessagingController(DirectMessagingService messagingService, RealtimeTicketService ticketService) {
        this.messagingService = messagingService;
        this.ticketService = ticketService;
    }

    @PostMapping("/realtime-ticket")
    RealtimeTicketService.Ticket realtimeTicket(HttpServletRequest request) {
        return ticketService.issue(principal(request));
    }

    @GetMapping("/conversations")
    List<DirectMessagingService.Conversation> conversations(HttpServletRequest request) {
        return messagingService.conversations(principal(request));
    }

    @GetMapping("/favorites")
    List<DirectMessagingService.Favorite> favorites(@RequestParam(defaultValue = "100") int limit,
            @RequestParam(required = false) UUID conversationId,
            HttpServletRequest request) {
        return messagingService.favorites(principal(request), limit, conversationId);
    }

    @GetMapping("/search")
    List<DirectMessagingService.SearchHit> search(@RequestParam @NotBlank @Size(max = 100) String query,
            @RequestParam(required = false) UUID conversationId,
            @RequestParam(defaultValue = "50") int limit, HttpServletRequest request) {
        return messagingService.search(principal(request), query, limit, conversationId);
    }

    @PostMapping("/conversations")
    @ResponseStatus(HttpStatus.CREATED)
    DirectMessagingService.Conversation open(@Valid @RequestBody OpenConversationRequest body,
            HttpServletRequest request) {
        return messagingService.open(principal(request), body.peerUserId(), requestId(request));
    }

    @GetMapping("/conversations/{conversationId}/messages")
    List<DirectMessagingService.Message> messages(@PathVariable UUID conversationId,
            @RequestParam(defaultValue = "0") @PositiveOrZero long afterSequence,
            @RequestParam(defaultValue = "100") int limit,
            HttpServletRequest request) {
        return messagingService.messages(principal(request), conversationId, afterSequence, limit);
    }

    @GetMapping("/conversations/{conversationId}/messages/{messageId}/context")
    List<DirectMessagingService.Message> context(@PathVariable UUID conversationId,
            @PathVariable UUID messageId, HttpServletRequest request) {
        return messagingService.messageContext(principal(request), conversationId, messageId);
    }

    @PostMapping("/conversations/{conversationId}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    DirectMessagingService.Message send(@PathVariable UUID conversationId,
            @Valid @RequestBody SendMessageRequest body, HttpServletRequest request) {
        return messagingService.send(principal(request), conversationId, body.clientMessageId(), body.content(),
                body.replyToMessageId(), body.important(), body.deliveryReason(), requestId(request));
    }

    @PostMapping("/conversations/{conversationId}/file-messages")
    @ResponseStatus(HttpStatus.CREATED)
    DirectMessagingService.Message sendFile(@PathVariable UUID conversationId,
            @Valid @RequestBody SendFileMessageRequest body, HttpServletRequest request) {
        return messagingService.sendFile(principal(request), conversationId, body.clientMessageId(), body.fileId(),
                requestId(request));
    }

    @PostMapping("/conversations/{conversationId}/voice-messages")
    @ResponseStatus(HttpStatus.CREATED)
    DirectMessagingService.Message sendVoice(@PathVariable UUID conversationId,
            @Valid @RequestBody SendVoiceMessageRequest body, HttpServletRequest request) {
        return messagingService.sendVoice(principal(request), conversationId, body.clientMessageId(), body.fileId(),
                body.durationSeconds(), requestId(request));
    }

    @PostMapping("/conversations/{conversationId}/messages/{messageId}/heard")
    DirectMessagingService.VoiceHeardReceipt markVoiceHeard(@PathVariable UUID conversationId,
            @PathVariable UUID messageId, HttpServletRequest request) {
        return messagingService.markVoiceHeard(principal(request), conversationId, messageId, requestId(request));
    }

    @PostMapping("/conversations/{conversationId}/read")
    DirectMessagingService.ReadReceipt markRead(@PathVariable UUID conversationId,
            @Valid @RequestBody ReadRequest body, HttpServletRequest request) {
        return messagingService.markRead(principal(request), conversationId, body.sequence(), requestId(request));
    }

    @PutMapping("/conversations/{conversationId}/preference")
    DirectMessagingService.Conversation updatePreference(@PathVariable UUID conversationId,
            @Valid @RequestBody PreferenceRequest body, HttpServletRequest request) {
        return messagingService.updatePreference(principal(request), conversationId, body.pinned(), body.muted(),
                body.draft(), requestId(request));
    }

    @PatchMapping("/conversations/{conversationId}/messages/{messageId}")
    DirectMessagingService.Message edit(@PathVariable UUID conversationId, @PathVariable UUID messageId,
            @Valid @RequestBody EditMessageRequest body, HttpServletRequest request) {
        return messagingService.edit(principal(request), conversationId, messageId, body.content(),
                requestId(request));
    }

    @PostMapping("/conversations/{conversationId}/messages/{messageId}/recall")
    DirectMessagingService.Message recall(@PathVariable UUID conversationId, @PathVariable UUID messageId,
            HttpServletRequest request) {
        return messagingService.recall(principal(request), conversationId, messageId, requestId(request));
    }

    @PostMapping("/conversations/{conversationId}/messages/{messageId}/favorite")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void favorite(@PathVariable UUID conversationId, @PathVariable UUID messageId, HttpServletRequest request) {
        messagingService.favorite(principal(request), conversationId, messageId, requestId(request));
    }

    @DeleteMapping("/conversations/{conversationId}/messages/{messageId}/favorite")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unfavorite(@PathVariable UUID conversationId, @PathVariable UUID messageId, HttpServletRequest request) {
        messagingService.unfavorite(principal(request), conversationId, messageId, requestId(request));
    }

    @PostMapping("/conversations/{conversationId}/messages/{messageId}/confirm")
    DirectMessagingService.Confirmation confirm(@PathVariable UUID conversationId, @PathVariable UUID messageId,
            HttpServletRequest request) {
        return messagingService.confirmImportant(principal(request), conversationId, messageId, requestId(request));
    }

    @GetMapping("/conversations/{conversationId}/messages/{messageId}/confirmations")
    DirectMessagingService.Confirmation confirmations(@PathVariable UUID conversationId,
            @PathVariable UUID messageId, HttpServletRequest request) {
        return messagingService.importantConfirmation(principal(request), conversationId, messageId);
    }

    private AuthPrincipal principal(HttpServletRequest request) {
        return AuthContext.require(request);
    }

    private String requestId(HttpServletRequest request) {
        return (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
    }

    public record OpenConversationRequest(@NotNull UUID peerUserId) { }
    public static final class SendMessageRequest {
        @NotNull
        private UUID clientMessageId;
        @NotBlank
        @Size(max = 4000)
        private String content;
        private UUID replyToMessageId;
        private boolean important;
        @Size(max = 200)
        private String deliveryReason;

        public SendMessageRequest() { }
        public UUID clientMessageId() { return clientMessageId; }
        public void setClientMessageId(UUID clientMessageId) { this.clientMessageId = clientMessageId; }
        public String content() { return content; }
        public void setContent(String content) { this.content = content; }
        public UUID replyToMessageId() { return replyToMessageId; }
        public void setReplyToMessageId(UUID replyToMessageId) { this.replyToMessageId = replyToMessageId; }
        public boolean important() { return important; }
        public void setImportant(boolean important) { this.important = important; }
        public String deliveryReason() { return deliveryReason; }
        public void setDeliveryReason(String deliveryReason) { this.deliveryReason = deliveryReason; }
    }
    public record EditMessageRequest(@NotBlank @Size(max = 4000) String content) { }
    public record SendFileMessageRequest(@NotNull UUID clientMessageId, @NotNull UUID fileId) { }
    public record SendVoiceMessageRequest(@NotNull UUID clientMessageId, @NotNull UUID fileId,
            @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(60) int durationSeconds) { }
    public record ReadRequest(@PositiveOrZero long sequence) { }
    public record PreferenceRequest(boolean pinned, boolean muted,
            @NotNull @Size(max = 4000) String draft) { }
}
