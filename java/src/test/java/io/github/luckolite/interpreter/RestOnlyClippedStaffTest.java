// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

/** A clipped staff without sounding heads needs its own independent printed rest and bar geometry. */
public final class RestOnlyClippedStaffTest {
    private static final int W = 960, H = 312, GAP = 12;
    private enum Mode { RESTS, EMPTY, ONLY_ONE, OFF_CENTER, FLOATING, STANDING, NO_SEMANTIC, NO_BARS, NO_RAILS }

    private static ClippedStaffFrame.IndependentSpan span(boolean upper, Mode mode) {
        int top = upper ? -6 : H - 42;
        byte[] labels = new byte[W * H], gray = new byte[labels.length];
        Arrays.fill(gray, (byte)255);
        int[] bars = {50, 320, 630, 910};
        if (mode != Mode.NO_RAILS) for (int i = 0; i < 5; i++) {
            int y = top + i * GAP;
            if (y < 0 || y >= H) continue;
            for (int x = bars[0]; x <= bars[bars.length - 1]; x++) ink(labels, gray, x, y, 4);
        }
        if (mode != Mode.NO_BARS) for (int x : bars)
            for (int y = Math.max(0, top); y <= Math.min(H - 1, top + 4 * GAP); y++)
                ink(labels, gray, x, y, 1);
        if (mode != Mode.EMPTY) for (int j = 0; j < (mode == Mode.ONLY_ONE ? 1 : 3); j++) {
            int x = mode == Mode.OFF_CENTER ? bars[j] + 2 * GAP : (bars[j] + bars[j + 1]) / 2;
            int rule = top + GAP;
            int start = mode == Mode.FLOATING ? rule + 4 : mode == Mode.STANDING ? rule - 6 : rule + 1;
            for (int y = start; y < start + 6; y++)
                for (int xx = x - 8; xx <= x + 8; xx++)
                    ink(labels, gray, xx, y, mode == Mode.NO_SEMANTIC ? 0 : 1);
        }
        return ClippedStaffFrame.independent(labels, gray, W, H,
                new ClippedStaffFrame.Frame(top, top + 4 * GAP, GAP, 0), upper);
    }

    private static void ink(byte[] labels, byte[] gray, int x, int y, int label) {
        if (y < 0 || y >= H) return;
        labels[y * W + x] = (byte)label;
        gray[y * W + x] = 0;
    }

    @Test public void clippedRestOnlyStaffRequiresRepeatedCenteredHangingBlocksAndOwnGrid() {
        for (boolean upper : new boolean[]{true, false}) {
            var recovered = span(upper, Mode.RESTS);
            assertNotNull(recovered);
            assertEquals(4, recovered.boundaries().size());
            for (Mode mode : Mode.values())
                if (mode != Mode.RESTS) assertNull(mode.name(), span(upper, mode));
        }
    }
}
