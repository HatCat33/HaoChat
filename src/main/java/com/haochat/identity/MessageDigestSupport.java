package com.haochat.identity;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

public final class MessageDigestSupport {
    private MessageDigestSupport() { }

    public static boolean constantTimeEquals(String first, String second) {
        return MessageDigest.isEqual(first.getBytes(StandardCharsets.US_ASCII),
                second.getBytes(StandardCharsets.US_ASCII));
    }
}
