// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import org.junit.Test;

public class MixedBeamEndingTest {
    private static final int W = 198, H = 161, A = 46, B = 86, C = 126, Y = 49, GAP = 16;
    private final byte[] gray = new byte[W * H], raw = new byte[gray.length], labels = new byte[gray.length];

    private void mark(int x, int y, byte label, int level) {
        int at = y * W + x;
        gray[at] = raw[at] = (byte) level;
        labels[at] = label;
    }

    private void rail(int left, int right, int row, int shade) {
        for (int x = left; x <= right; x++)
            for (int y = row - 3; y <= row + 3; y++) mark(x, y, OmrMeasurePostProcessor.SYMBOL, shade);
    }

    private void draw(int tilt) {
        Arrays.fill(raw, (byte) 235);
        Arrays.fill(gray, (byte) 225);
        Arrays.fill(labels, (byte) 0);
        for (int x : new int[] {A, B, C}) {
            for (int y = Y; y <= Y + 51; y++)
                for (int t = -1; t <= 1; t++)
                    mark(x + t + tilt * ((y - Y) / 9), y, OmrMeasurePostProcessor.STEM_OR_REST, 85);
            for (int dx = -5; dx <= 5; dx++)
                for (int dy = -5; dy <= 5; dy++)
                    if (dx * dx + dy * dy <= 27) mark(x + dx, Y + dy, OmrMeasurePostProcessor.NOTEHEAD, 70);
        }
        rail(A + tilt * 5, C + tilt * 5, Y + 50, 70);
        rail(B + tilt * 4, C + tilt * 4, Y + 37, 70);
    }

    private boolean proves() {
        return EnsembleBeamThickness.mixedEnding(labels, gray, raw, W, H, A, Y, B, Y, C, Y, GAP);
    }

    @Test public void bothInclinationsAndVerticalShafts() {
        for (int tilt = -1; tilt <= 1; tilt++) {
            draw(tilt);
            assertTrue(proves());
        }
    }

    @Test public void disconnectedShaftAndOnePlaneBreakVeto() {
        draw(1);
        for (int x = B - 8; x <= B + 8; x++) raw[(Y + 22) * W + x] = -1;
        assertFalse(proves());
        draw(-1);
        for (int y = Y + 30; y <= Y + 44; y++) gray[y * W + B + 18] = -1;
        assertFalse(proves());
    }

    @Test public void extraRailsAndPaleHooksVeto() {
        draw(0);
        rail(A - 22, A, Y + 37, 75);
        assertFalse(proves());
        draw(0);
        rail(B, C, Y + 25, 150);
        assertFalse(proves());
        draw(0);
        rail(C, C + 23, Y + 37, 150);
        assertFalse(proves());
        draw(0);
        rail(C, C + 23, Y + 50, 70);
        assertFalse(proves());
    }

    @Test public void noBridgeAcrossFusedBandOrUnsupportedInk() {
        draw(0);
        rail(B, C, Y + 44, 75);
        assertFalse(proves());
        draw(0);
        Arrays.fill(labels, (byte) 0);
        assertFalse(proves());
    }

    @Test public void aDarkCrownRequiresAFullBodyOnBothPlanes() {
        draw(0);
        assertEquals(-1, EnsembleBeamThickness.bodyBelowCap(gray, raw, W, H, B, Y - 4, GAP));
        for (int dx = -7; dx <= 7; dx++)
            for (int dy = -7; dy <= 7; dy++)
                if (dx * dx + dy * dy <= 49)
                    mark(B + dx, Y + dy, OmrMeasurePostProcessor.SYMBOL, 70);
        assertEquals(Y, EnsembleBeamThickness.bodyBelowCap(gray, raw, W, H, B, Y - 4, GAP));
        assertEquals(-1, EnsembleBeamThickness.bodyBelowCap(gray, raw, W, H, B, Y, GAP));
        raw[Y * W + B] = (byte) 240;
        assertEquals(-1, EnsembleBeamThickness.bodyBelowCap(gray, raw, W, H, B, Y - 4, GAP));
    }
}
