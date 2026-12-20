package com.haochat.integration;

import java.net.InetAddress;
import java.util.List;
import org.springframework.security.web.util.matcher.IpAddressMatcher;

public final class IpAllowlist {
    private IpAllowlist() { }

    public static void validate(List<String> cidrs) {
        if (cidrs == null || cidrs.isEmpty()) {
            throw new OpenPlatformException(400, "OPEN_PLATFORM_IP_ALLOWLIST_REQUIRED",
                    "应用必须显式配置 IP allowlist");
        }
        try {
            cidrs.forEach(IpAddressMatcher::new);
        } catch (IllegalArgumentException exception) {
            throw new OpenPlatformException(400, "OPEN_PLATFORM_IP_ALLOWLIST_INVALID", "IP allowlist 含非法 CIDR");
        }
    }

    public static boolean permits(List<String> cidrs, String address) {
        try {
            InetAddress inetAddress = InetAddress.getByName(address);
            return cidrs.stream().map(IpAddressMatcher::new)
                    .anyMatch(matcher -> matcher.matches(inetAddress.getHostAddress()));
        } catch (Exception exception) {
            return false;
        }
    }
}
