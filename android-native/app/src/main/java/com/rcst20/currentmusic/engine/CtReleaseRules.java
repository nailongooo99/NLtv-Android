package com.rcst20.currentmusic.engine;

/** Small, deterministic v1.0 policy rules, independent of Android/framework state. */
final class CtReleaseRules {
    private CtReleaseRules() {}
    static int columns(int value) { return Math.max(2, Math.min(5, value)); }
    static int posterGap(int columns) { return columns >= 4 ? 6 : 12; }
    static boolean routeAllowed(String rule, boolean vpn) { return !"vpn".equals(rule) || vpn; }
    static String normalizeVersion(String raw) {
        if (raw == null) throw new IllegalArgumentException("云端版本号为空");
        String value = raw.trim();
        if (value.startsWith("\uFEFF")) value = value.substring(1).trim();
        if (!value.matches("[A-Za-z0-9][A-Za-z0-9._+-]{0,63}"))
            throw new IllegalArgumentException("云端版本号格式错误");
        return value;
    }
    static boolean matches(String local, String remote) { return local.equals(remote); }
    static boolean validSha256(String hash) { return hash == null || hash.matches("[0-9a-fA-F]{64}"); }
    static boolean privateCheckpointAllowed(boolean clearWatch, boolean open, long serviceSession, long currentSession) {
        return !clearWatch || (open && serviceSession == currentSession);
    }
}
