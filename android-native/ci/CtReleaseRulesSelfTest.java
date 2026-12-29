package com.rcst20.currentmusic.engine;

/** Run directly on a JDK without the Android SDK. */
public final class CtReleaseRulesSelfTest {
    private static int passed = 0;
    private static void expect(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        passed++;
    }
    private static void invalidVersion(String text) {
        try { CtReleaseRules.normalizeVersion(text); }
        catch (IllegalArgumentException expected) { passed++; return; }
        throw new AssertionError("Invalid version accepted: " + text);
    }
    public static void main(String[] args) {
        for (int column = 2; column <= 5; column++) {
            expect(CtReleaseRules.columns(column) == column, "exact columns");
            expect(CtReleaseRules.posterGap(column) == (column >= 4 ? 6 : 12), "adaptive gap");
        }
        expect(CtReleaseRules.columns(-1) == 2, "lower boundary");
        expect(CtReleaseRules.columns(100) == 5, "upper boundary");
        for (String name : new String[]{"auto", "direct", "vpn"}) for (boolean vpn : new boolean[]{false, true})
            expect(CtReleaseRules.routeAllowed(name, vpn) == (!name.equals("vpn") || vpn), "VPN routing");
        expect(CtReleaseRules.normalizeVersion(" \uFEFF 1.0\n").equals("1.0"), "trim version");
        expect(CtReleaseRules.matches("1.0", "1.0"), "matching release");
        expect(!CtReleaseRules.matches("1.0", "1.0.0"), "exact mismatch");
        expect(!CtReleaseRules.matches("1.0", "0.8.12"), "older mismatch");
        invalidVersion("");
        invalidVersion("<html>");
        invalidVersion("1.0\n1.1");
        invalidVersion("a".repeat(65));
        expect(CtReleaseRules.validSha256(null), "optional hash");
        expect(CtReleaseRules.validSha256("aB".repeat(32)), "valid hash");
        expect(!CtReleaseRules.validSha256("z".repeat(64)), "invalid hex");
        expect(!CtReleaseRules.validSha256("a".repeat(63)), "invalid length");
        for (boolean clear : new boolean[]{false, true}) for (boolean open : new boolean[]{false, true}) {
            expect(CtReleaseRules.privateCheckpointAllowed(clear, open, 4, 4) == (!clear || open), "same session");
            expect(CtReleaseRules.privateCheckpointAllowed(clear, open, 3, 4) == !clear, "stale session");
        }
        System.out.println("PASS: " + passed + " v1.0 rule assertions");
    }
}
