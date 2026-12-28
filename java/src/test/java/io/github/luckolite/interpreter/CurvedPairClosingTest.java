// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class CurvedPairClosingTest {
    private static final int WIDTH = 1200, HEIGHT = 620, GAP = 14;
    private static final int CLIPPED = 984, CLOSING = 1105, OUTER = 1180;
    private static final float UPPER_SLOPE = -.055f, LOWER_SLOPE = -.060f;
    private static final List<Integer> CUTS = List.of(100, 320, 530, 760, CLIPPED, CLOSING, OUTER);

    @Test public void removesOrphanExtentCutsOnlyWhenTheSourcePairReallyEnds() {
        var raster = printedPair();
        var labels = railLabels(raster);
        var repaired = review(raster, raster.clone(), labels);
        assertEquals(List.of(100, 320, 530, 760, CLOSING), repaired.boundaries);

        var withDivider = raster.clone();
        for (int y = floor(390, LOWER_SLOPE, CLIPPED) - 4 * GAP; y <= floor(390, LOWER_SLOPE, CLIPPED); y++)
            withDivider[y * WIDTH + CLIPPED] = 25;
        assertEquals(CUTS, review(withDivider, withDivider.clone(), labels).boundaries);

        var exteriorHead = labels.clone();
        exteriorHead[floor(390, LOWER_SLOPE, 1142) * WIDTH + 1142] = OmrMeasurePostProcessor.NOTEHEAD;
        assertEquals(CUTS, review(raster, raster.clone(), exteriorHead).boundaries);

        byte[] withoutSourceBar = raster.clone();
        for (int y = floor(230, UPPER_SLOPE, CLOSING); y < floor(390, LOWER_SLOPE, CLOSING) - 4 * GAP; y++)
            withoutSourceBar[y * WIDTH + CLOSING] = (byte) 255;
        assertEquals(CUTS, review(withoutSourceBar, raster, labels).boundaries);
    }

    private static byte[] railLabels(byte[] raster) {
        byte[] labels = new byte[raster.length];
        for (int y = 0; y < HEIGHT; y++) for (int x = 1; x < WIDTH - 1; x++) {
            int at = y * WIDTH + x;
            if ((raster[at] & 255) < 128 && ((raster[at - 1] & 255) < 128 || (raster[at + 1] & 255) < 128))
                labels[at] = OmrMeasurePostProcessor.STAFF;
        }
        return labels;
    }

    private static OmrMeasurePostProcessor.SystemRun review(byte[] source, byte[] prepared, byte[] labels) {
        var upper = new OmrMeasurePostProcessor.StaffRun(230 - 4 * GAP, 230, GAP, 100, OUTER,
                List.of(100, 320, 530, 760, CLOSING, OUTER), UPPER_SLOPE,
                StaffPitchTrack.linear(WIDTH, 230, GAP, UPPER_SLOPE));
        var lower = new OmrMeasurePostProcessor.StaffRun(390 - 4 * GAP, 390, GAP, 100, CLIPPED,
                List.of(100, 320, 530, 760, CLIPPED), LOWER_SLOPE,
                StaffPitchTrack.linear(WIDTH, 390, GAP, LOWER_SLOPE));
        var system = new OmrMeasurePostProcessor.SystemRun(upper);
        system.members.add(lower);
        system.lastStaff = lower;
        system.bottom = lower.bottom();
        system.boundaries = CUTS;
        CurvedSystemOpening.recoverPairedClosings(List.of(system), labels, prepared, source, WIDTH, HEIGHT);
        return system;
    }

    private static byte[] printedPair() {
        byte[] raster = new byte[WIDTH * HEIGHT];
        Arrays.fill(raster, (byte) 255);
        for (int x = 100; x <= CLOSING; x++) for (int line = 0; line < 5; line++) {
            raster[(floor(230, UPPER_SLOPE, x) - line * GAP) * WIDTH + x] = 30;
            raster[(floor(390, LOWER_SLOPE, x) - line * GAP) * WIDTH + x] = 30;
        }
        for (int x : new int[]{100, 320, 530, 760, CLOSING, OUTER})
            for (int y = floor(230, UPPER_SLOPE, x) - 4 * GAP; y <= floor(390, LOWER_SLOPE, x); y++)
                raster[y * WIDTH + x] = 25;
        return raster;
    }

    private static int floor(int bottom, float slope, int x) {
        return Math.round(bottom + slope * (x - WIDTH * .5f));
    }
}
