package com.haochat.integration;

import com.haochat.shared.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/open/bot")
public class OpenPlatformBotController {
    private final OpenPlatformService service;

    public OpenPlatformBotController(OpenPlatformService service) { this.service = service; }

    @PostMapping("/text-messages")
    OpenPlatformService.BotMessageResult send(@Valid @RequestBody BotTextRequest body, HttpServletRequest request) {
        MachinePrincipal principal = MachineContext.require(request);
        return service.sendBotText(principal, body.targetType(), body.targetId(), body.idempotencyKey(),
                body.content(), (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE));
    }

    public record BotTextRequest(@NotBlank String targetType, @NotNull UUID targetId,
            @NotBlank @Size(max = 160) String idempotencyKey,
            @NotBlank @Size(max = 4000) String content) { }
}
