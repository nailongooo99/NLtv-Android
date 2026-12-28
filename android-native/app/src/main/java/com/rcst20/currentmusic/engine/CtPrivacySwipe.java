package com.rcst20.currentmusic.engine;

/** One pointer sequence. A claimed privacy gesture never falls back to tab selection. */
final class CtPrivacySwipe {
    enum Decision { PASS, BLOCK, REVEAL }

    private final float slop;
    private final float threshold;
    private final long holdMillis;
    private boolean eligible;
    private boolean claimed;
    private boolean revealed;
    private boolean blocked;

    CtPrivacySwipe(float slop, float threshold, long holdMillis, boolean eligible) {
        this.slop = slop;
        this.threshold = threshold;
        this.holdMillis = holdMillis;
        this.eligible = eligible;
    }

    Decision update(float dx, float dy, long elapsedMillis, boolean pressed, boolean multiplePointers) {
        if (revealed || blocked) return Decision.BLOCK;
        boolean held = elapsedMillis >= holdMillis;
        if (multiplePointers || (Math.abs(dy) > slop && Math.abs(dy) >= Math.abs(dx))) {
            eligible = false;
            blocked = true;
            return Decision.BLOCK;
        }
        if (Math.abs(dy) > threshold || dx > slop ||
                (!held && (Math.abs(dx) > slop || Math.abs(dy) > slop))) {
            eligible = false;
        }
        if (eligible && held && pressed && dx < -slop && -dx > Math.abs(dy)) claimed = true;
        if (claimed && eligible && pressed && dx <= -threshold && -dx > Math.abs(dy)) {
            revealed = true;
            return Decision.REVEAL;
        }
        return claimed ? Decision.BLOCK : Decision.PASS;
    }
}
