package com.hippo.widget;

import java.util.BitSet;

/** Keeps actions hidden by the scene separate from actions in the overflow menu. */
final class FabMenuPolicy {
    private final BitSet available = new BitSet();
    private final BitSet overflow = new BitSet();

    void setAvailable(int index, boolean visible) {
        available.set(index, visible);
        if (!visible) overflow.clear(index);
    }

    // Reserve half a gap above the top button and one slot for More when needed.
    int layout(int heightAbovePrimaryGap, int miniSize, int gap) {
        int slots = Math.max(0, (heightAbovePrimaryGap + gap / 2) / (miniSize + gap));
        overflow.clear();
        if (available.cardinality() > slots) {
            overflow.or(available);
            for (int i = 1; i < slots; i++) {
                overflow.clear(overflow.nextSetBit(0));
            }
        }
        return slots;
    }

    boolean isDirect(int index) {
        return available.get(index) && !overflow.get(index);
    }

    boolean isInOverflow(int index) {
        return overflow.get(index);
    }

    boolean hasOverflow() {
        return !overflow.isEmpty();
    }
}
