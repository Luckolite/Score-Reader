// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import org.junit.Test;

public class FloatingTremoloStrokesTest {
    private static final int WIDTH = 260, HEIGHT = 170;

    @Test
    public void readsDetachedSlashesAcrossStaffRules() {
        assertNotNull(read(3, -.18, true, true, false));
        assertNotNull(read(3, .23, true, true, false));
    }

    @Test
    public void requiresThreePhysicalAndSemanticallySupportedStrokes() {
        assertNull(read(2, -.18, true, true, false));
        assertNull(read(4, -.18, true, true, false));
        assertNull(read(3, -.18, false, true, false));
        assertNull(read(3, -.18, true, false, false));
    }

    @Test
    public void rejectsHorizontalOrEndpointContactingBeams() {
        assertNull(read(3, 0, true, true, false));
        assertNull(read(3, -.18, true, true, true));
    }

    @Test
    public void aWiderEndpointGapStillNeedsLongIsolatedSlashes() {
        assertNotNull(read(3, -.09, true, true, 254, 101, 203));
        assertNull(read(3, -.09, true, true, 254, 108, 184));
        assertNull(read(3, 0, true, true, 254, 101, 203));
        assertNull(read(2, -.09, true, true, 254, 101, 203));
    }

    private static FloatingTremoloStrokes.Mark read(
            int count, double slope, boolean ink, boolean semantic, boolean touches) {
        return read(count, slope, ink, semantic, 177, touches ? 41 : 69, 148);
    }

    private static FloatingTremoloStrokes.Mark read(
            int count, double slope, boolean ink, boolean semantic, int rightHead, int left, int right) {
        byte[] labels = new byte[WIDTH * HEIGHT], gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        for (int y = 42; y <= 110; y += 17)
            Arrays.fill(gray, y * WIDTH, (y + 1) * WIDTH, (byte) 0);
        for (int i = 0; i < count; i++)
            for (int x = left; x <= right; x++) {
                int y = 52 + i * 13 + (int) Math.round(slope * (x - (left + right) / 2));
                for (int dy = -3; dy <= 3; dy++) {
                    int p = (y + dy) * WIDTH + x;
                    if (ink) gray[p] = 0;
                    if (semantic) labels[p] = 5;
                }
            }
        return FloatingTremoloStrokes.find(labels, gray, WIDTH, HEIGHT, 40, rightHead, 34, 110, 17);
    }

    @Test
    public void shallowWideTripleNeedsSharedTiltAndSubstantialEdges() {
        assertNotNull(read(3, -.06, true, true, 254, 101, 203));
        assertNull(read(3, -.025, true, true, 254, 101, 203));
        assertNull(read(3, -.06, true, false, 254, 101, 203));
        assertNull(read(4, -.06, true, true, 254, 101, 203));
        assertNull(read(3, -.06, true, true, 254, 101, 173));
    }

    @Test
    public void blurredWholePocketRequiresCoincidentInkAndTwoRims() {
        var raw = new byte[WIDTH * HEIGHT];
        var corrected = raw.clone();
        for (int y = 82; y <= 84; y++)
            for (int x = 99; x <= 101; x++) {
                raw[y * WIDTH + x] = (byte) 164;
                corrected[y * WIDTH + x] = (byte) 200;
            }
        org.junit.Assert.assertTrue(FloatingTremoloPairs.pairedFloatingPocket(raw, corrected, WIDTH, HEIGHT, 100, 81, 16));
        org.junit.Assert.assertFalse(FloatingTremoloPairs.pairedFloatingPocket(raw, raw, WIDTH, HEIGHT, 100, 81, 16));
        org.junit.Assert.assertFalse(FloatingTremoloPairs.pairedFloatingPocket(new byte[raw.length], corrected, WIDTH, HEIGHT, 100, 81, 16));
        for (int y = 82; y <= 84; y++)
            Arrays.fill(raw, y * WIDTH + 107, y * WIDTH + 110, (byte) 205);
        org.junit.Assert.assertFalse(FloatingTremoloPairs.pairedFloatingPocket(raw, corrected, WIDTH, HEIGHT, 100, 81, 16));
    }
}
