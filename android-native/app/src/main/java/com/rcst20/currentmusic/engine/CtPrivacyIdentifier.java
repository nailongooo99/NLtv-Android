package com.rcst20.currentmusic.engine;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** A 120-bit HMAC-SHA256 installation identifier, encoded as 30 lowercase hex characters. */
final class CtPrivacyIdentifier {
    private static final Pattern ID = Pattern.compile("[0-9a-f]{30}");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private CtPrivacyIdentifier() {}

    static String generate(String androidId, long epochMillis) {
        byte[] secret = new byte[32];
        RANDOM.nextBytes(secret);
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            mac.update("NLtv/privacy/v2:".getBytes(StandardCharsets.UTF_8));
            mac.update(ByteBuffer.allocate(Long.BYTES).putLong(epochMillis).array());
            byte[] digest = mac.doFinal(androidId.getBytes(StandardCharsets.UTF_8));
            char[] result = new char[30];
            for (int i = 0; i < 15; i++) {
                int b = digest[i] & 0xff;
                result[2 * i] = HEX[b >>> 4];
                result[2 * i + 1] = HEX[b & 15];
            }
            return new String(result);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        } finally {
            java.util.Arrays.fill(secret, (byte) 0);
        }
    }

    static boolean valid(String id) {
        return id != null && ID.matcher(id).matches();
    }

    static boolean matches(String raw, String id) {
        if (!valid(id) || raw == null) return false;
        if (raw.startsWith("\uFEFF")) raw = raw.substring(1);
        return raw.lines().map(String::trim)
            .map(line -> line.toLowerCase(Locale.ROOT))
            .anyMatch(line -> valid(line) && line.equals(id));
    }
}
