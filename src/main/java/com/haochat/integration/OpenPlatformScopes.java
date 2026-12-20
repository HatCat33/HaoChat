package com.haochat.integration;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class OpenPlatformScopes {
    public static final String BOT_TEXT_SEND = "bot.text.send";
    public static final String WEBHOOK_DELIVERY_READ = "webhook.delivery.read";
    public static final Set<String> ALLOWED = Set.of(BOT_TEXT_SEND, WEBHOOK_DELIVERY_READ);

    private OpenPlatformScopes() { }

    public static Set<String> validate(List<String> requested) {
        Set<String> scopes = new LinkedHashSet<>(requested == null ? List.of() : requested);
        if (scopes.isEmpty() || !ALLOWED.containsAll(scopes)) {
            throw new OpenPlatformException(400, "OPEN_PLATFORM_SCOPE_INVALID",
                    "scope 必须为允许清单中的显式非空集合");
        }
        return Set.copyOf(scopes);
    }
}
