// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class CurvedStaffAliasTest {
    @Test public void bowedStaffReclaimsItsBorrowedRailsWithoutDeletingAnIndependentRow() {
        int width = 1024, height = 420, left = 80, right = 930, gap = 10;
        var raster = new byte[width * height];
        Arrays.fill(raster, (byte) 255);
        for (int x = left; x <= right; x++) {
            int curvedBottom = 200 + Math.max(0, x - 320) / 20;
            for (int line = 0; line < 5; line++) {
                raster[(curvedBottom - line * gap) * width + x] = 50;
                raster[(340 - line * gap) * width + x] = 50;
            }
        }
        var measures = java.util.List.of(new MeasureRegion(
                left / (float) width, right / (float) width, .30f, .88f));
        for (boolean independent : new boolean[]{false, true}) {
            var original = raster.clone();
            if (independent)
                for (int y = 160; y <= 200; y += gap)
                    Arrays.fill(original, y * width + 780, y * width + right, (byte) 50);
            var projection = new OmrScoreInterpreter.Staff(160, 200, gap);
            projection.count = 3;
            var upper = new OmrScoreInterpreter.Staff(167, 207, gap);
            upper.count = 3;
            var initial = StaffPitchTrack.linear(width, 200, gap, 0);
            upper.pitchTrack = initial;
            var bass = new OmrScoreInterpreter.Staff(300, 340, gap);
            bass.count = 3;
            var staffs = new java.util.ArrayList<>(java.util.List.of(projection, upper, bass));
            PrintedStaffDiscovery.resolveCurvedStaffAliases(staffs, measures, original, width, height);
            if (independent) {
                assertEquals(java.util.List.of(projection, upper, bass), staffs);
            } else {
                assertEquals(java.util.List.of(upper, bass), staffs);
                assertEquals(2, upper.count);
                assertEquals(0, upper.index);
                assertEquals(1, bass.index);
            }
            assertSame(initial, upper.pitchTrack);
        }
    }
}
