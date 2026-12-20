package com.haochat.integration;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Arrays;
import org.springframework.stereotype.Component;

@Component
public class WebhookAddressPolicy {
    public InetAddress[] validate(String endpointUrl) {
        URI uri;
        try {
            uri = URI.create(endpointUrl);
        } catch (IllegalArgumentException exception) {
            throw rejected("Webhook URL 非法");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
                || uri.getFragment() != null) {
            throw rejected("Webhook 只允许无用户信息和 fragment 的 HTTPS URL");
        }
        int port = uri.getPort();
        if (port != -1 && (port < 1 || port > 65535)) throw rejected("Webhook 端口非法");
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(uri.getHost());
        } catch (UnknownHostException exception) {
            throw rejected("Webhook DNS 解析失败");
        }
        if (addresses.length == 0 || Arrays.stream(addresses).anyMatch(WebhookAddressPolicy::isForbidden)) {
            throw rejected("Webhook DNS 指向非公网地址");
        }
        return addresses;
    }

    static boolean isForbidden(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) return true;
        byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address) {
            int first = bytes[0] & 0xff;
            int second = bytes[1] & 0xff;
            return first == 0 || first == 10 || first == 127 || first >= 224
                    || (first == 100 && second >= 64 && second <= 127)
                    || (first == 169 && second == 254)
                    || (first == 172 && second >= 16 && second <= 31)
                    || (first == 192 && (second == 0 || second == 88 || second == 168))
                    || (first == 198 && (second == 18 || second == 19 || second == 51))
                    || (first == 203 && second == 0);
        }
        if (address instanceof Inet6Address) {
            int first = bytes[0] & 0xff;
            boolean documentation = bytes[0] == 0x20 && bytes[1] == 0x01
                    && (bytes[2] & 0xff) == 0x0d && (bytes[3] & 0xff) == 0xb8;
            return (first & 0xfe) == 0xfc || documentation
                    || address.isLinkLocalAddress() || address.isLoopbackAddress();
        }
        return true;
    }

    private static OpenPlatformException rejected(String message) {
        return new OpenPlatformException(400, "OPEN_PLATFORM_WEBHOOK_ENDPOINT_REJECTED", message);
    }
}
