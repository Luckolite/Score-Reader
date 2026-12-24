// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class RegionalSlopeEvidenceTest {
    private static RawStaffLineDetector.StaffLines frame(int top, int bottom) {
        return new RawStaffLineDetector.StaffLines(
                new int[] {top, 35, 50, 65, bottom}, (bottom - top) * .25f);
    }

    @Test public void angleOnlyOrDifferentSpacingDoesNotQualify() {
        var original = frame(20, 80);
        assertTrue(RegionalStaffSeeds.translated(original, frame(21, 81)));
        assertTrue(RegionalStaffSeeds.translated(original, frame(19, 79)));
        assertFalse(RegionalStaffSeeds.translated(original, frame(20, 80)));
        assertFalse(RegionalStaffSeeds.translated(original, frame(21, 80)));
        assertFalse(RegionalStaffSeeds.translated(original, frame(22, 82)));
    }

    @Test public void onlySharperIndependentInkCanReverseTheOrder() {
        int w = 2048, h = 102, offset = 8 * w;
        byte[] gray = new byte[offset + w * h];
        Arrays.fill(gray, (byte) 248);
        float steep = .003f, mild = .0024f;
        assertFalse(RegionalStaffSeeds.preferInkSlope(gray, offset, w, h, mild, steep));
        for (int x = 0; x < w; x++) {
            int dy = Math.round(steep * (x - w * .5f));
            for (int y = 20; y <= 80; y += 15) gray[offset + (y + dy) * w + x] = 12;
        }
        assertTrue(RegionalStaffSeeds.preferInkSlope(gray, offset, w, h, mild, steep));
        assertFalse(RegionalStaffSeeds.preferInkSlope(gray, offset, w, h, steep, mild));
    }

    @Test public void unambiguousHorizontalPagesDoNotRequestAnotherFrame() {
        int w = 800, h = 100;
        byte[] labels = new byte[w * h];
        for (int y = 20; y <= 80; y += 15)
            Arrays.fill(labels, y * w, (y + 1) * w, OmrMeasurePostProcessor.STAFF);
        float[] alternate = {.003f};
        assertEquals(0f, StaffLabelProjection.regionalSlope(labels, 0, w, h, alternate), 0f);
        assertEquals(0f, alternate[0], 0f);
    }
}
