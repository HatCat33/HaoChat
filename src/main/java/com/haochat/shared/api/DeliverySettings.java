package com.haochat.shared.api;

import java.net.URI;
import java.util.Locale;

/** Shared offline checks. No networking, address or secret is returned. */
public final class DeliverySettings {
    private DeliverySettings() {}

    public static boolean validAddress(String address) {
        if (address == null || address.isBlank()) return false;
        try {
            URI uri = URI.create(address);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                    && uri.getRawUserInfo() == null && uri.getRawQuery() == null && uri.getRawFragment() == null
                    && uri.getPort() != 0 && uri.getPort() <= 65535 && !uri.getRawAuthority().endsWith(":");
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }

    public static boolean validToken(String token) {
        return token != null && token.length() >= 32 && !token.toLowerCase(Locale.ROOT).contains("change-me")
                && token.chars().allMatch(c -> c > 32 && c < 127);
    }
}
