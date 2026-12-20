package com.haochat.rtc.api;

import java.net.URI;
import java.util.Arrays;
import java.util.List;

/** Shared public configuration contract. Never resolves a hostname or opens a connection. */
public final class IceConfiguration {
    private IceConfiguration() { }

    public static boolean validLifetime(String seconds) {
        try {
            int lifetime = Integer.parseInt(seconds);
            return lifetime >= 60 && lifetime <= 3600;
        } catch (NumberFormatException malformed) {
            return false;
        }
    }

    public static boolean validSecret(String value) {
        return value != null && value.length() >= 32
                && !value.toLowerCase(java.util.Locale.ROOT).contains("change-me")
                && value.chars().allMatch(c -> c > 32 && c < 127);
    }

    public static List<String> urls(String csv) {
        if (csv == null || csv.isBlank()) return List.of();
        return Arrays.stream(csv.split(",", -1)).map(String::trim).toList();
    }

    public static boolean valid(List<String> stun, List<String> turn) {
        return !stun.isEmpty() && stun.size() <= 32 && turn.size() <= 32
                && turn.stream().anyMatch(url -> url.startsWith("turns:"))
                && stun.stream().allMatch(url -> validServer(url, false))
                && turn.stream().allMatch(url -> validServer(url, true));
    }

    private static boolean validServer(String url, boolean relay) {
        int colon = url.indexOf(':');
        if (colon < 1 || url.length() > 512) return false;
        String scheme = url.substring(0, colon);
        if (relay ? !scheme.equals("turn") && !scheme.equals("turns")
                : !scheme.equals("stun") && !scheme.equals("stuns")) return false;
        try {
            URI uri = URI.create("https://" + url.substring(colon + 1));
            if (uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawFragment() != null
                    || !uri.getRawPath().isEmpty() || uri.getRawAuthority().endsWith(":")
                    || uri.getPort() == 0 || uri.getPort() > 65535) return false;
            String query = uri.getRawQuery();
            return query == null || relay && ("transport=tcp".equals(query)
                    || scheme.equals("turn") && "transport=udp".equals(query));
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }
}
