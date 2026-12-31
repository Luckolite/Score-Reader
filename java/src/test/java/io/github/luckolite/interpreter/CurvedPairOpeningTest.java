// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class CurvedPairOpeningTest {
    private static final int WIDTH = 1200, HEIGHT = 620, GAP = 14;
    private static final int OPENING = 100, UPPER_EDGE = 360, LOWER_EDGE = 410;
    private static final float UPPER_SLOPE = -.055f, LOWER_SLOPE = -.060f;
    private static final List<Integer> CUTS = List.of(UPPER_EDGE, LOWER_EDGE, 550, 780, 1060);

    @Test public void restoresTheCommonOpeningOnlyWhenBothInsetEdgesAreProvisional() {
        var source = printedPair();
        var labels = new byte[source.length];
        var opened = review(source, source.clone(), labels);
        assertEquals(4, opened.boundaries.size());
        assertEquals(OPENING, opened.boundaries.get(0), 2);
        assertEquals(CUTS.subList(2, CUTS.size()), opened.boundaries.subList(1, opened.boundaries.size()));
        assertNotNull(opened.openingUpper);
        assertNotNull(opened.openingLower);

        var withDivider = source.clone();
        for (int y = floor(390, LOWER_SLOPE, LOWER_EDGE) - 4 * GAP; y <= floor(390, LOWER_SLOPE, LOWER_EDGE); y++)
            withDivider[y * WIDTH + LOWER_EDGE] = 25;
        assertEquals(CUTS, review(withDivider, withDivider.clone(), labels).boundaries);

        var withoutSourceBar = source.clone();
        for (int y = floor(230, UPPER_SLOPE, OPENING); y < floor(390, LOWER_SLOPE, OPENING) - 4 * GAP; y++)
            withoutSourceBar[y * WIDTH + OPENING] = (byte) 255;
        assertEquals(CUTS, review(withoutSourceBar, source, labels).boundaries);
    }

    private static OmrMeasurePostProcessor.SystemRun review(byte[] source, byte[] prepared, byte[] labels) {
        var upper = new OmrMeasurePostProcessor.StaffRun(230 - 4 * GAP, 230, GAP, UPPER_EDGE, 1060,
                List.of(UPPER_EDGE, 550, 780, 1060), UPPER_SLOPE,
                StaffPitchTrack.linear(WIDTH, 230, GAP, UPPER_SLOPE));
        var lower = new OmrMeasurePostProcessor.StaffRun(390 - 4 * GAP, 390, GAP, LOWER_EDGE, 1060,
                List.of(LOWER_EDGE, 550, 780, 1060), LOWER_SLOPE,
                StaffPitchTrack.linear(WIDTH, 390, GAP, LOWER_SLOPE));
        var system = new OmrMeasurePostProcessor.SystemRun(upper);
        system.members.add(lower);
        system.lastStaff = lower;
        system.bottom = lower.bottom();
        system.boundaries = CUTS;
        CurvedSystemOpening.recoverPairedOpenings(List.of(system), labels, prepared, source, WIDTH, HEIGHT);
        return system;
    }

    private static byte[] printedPair() {
        byte[] raster = new byte[WIDTH * HEIGHT];
        Arrays.fill(raster, (byte) 255);
        for (int x = OPENING; x <= 1060; x++) for (int line = 0; line < 5; line++) {
            raster[(floor(230, UPPER_SLOPE, x) - line * GAP) * WIDTH + x] = 30;
            raster[(floor(390, LOWER_SLOPE, x) - line * GAP) * WIDTH + x] = 30;
        }
        for (int x : new int[]{OPENING, 550, 780, 1060})
            for (int y = floor(230, UPPER_SLOPE, x) - 4 * GAP; y <= floor(390, LOWER_SLOPE, x); y++)
                raster[y * WIDTH + x] = 25;
        return raster;
    }

    private static int floor(int bottom, float slope, int x) {
        return Math.round(bottom + slope * (x - WIDTH * .5f));
    }

    @Test public void staggeredRowsNeedBothClefsAndMissedHeadsBeyondASourceConnector() {
        byte[] gray = new byte[WIDTH * HEIGHT], labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 245);
        for (int y = 176; y <= 310; y++) {
            gray[y * WIDTH + 120] = 15;
            labels[y * WIDTH + 120] = OmrMeasurePostProcessor.STEM_OR_REST;
        }
        for (int top : new int[]{115, 270})
            for (int y = top; y < top + 48; y++)
                Arrays.fill(labels, y * WIDTH + 140, y * WIDTH + 165, OmrMeasurePostProcessor.CLEF_OR_KEY);
        for (int top : new int[]{130, 220})
            for (int y = top; y < top + 14; y++)
                Arrays.fill(labels, y * WIDTH + 268, y * WIDTH + 285, OmrMeasurePostProcessor.NOTEHEAD);
        var original = List.of(340, 480, 550, 705);
        assertEquals(List.of(120, 480, 550, 705), staggered(gray, gray.clone(), labels));
        assertEquals(original, staggered(gray, new byte[gray.length], labels));
        var clipped = labels.clone();
        Arrays.fill(clipped, 220 * WIDTH, 234 * WIDTH, (byte) 0);
        assertEquals(original, staggered(gray, gray.clone(), clipped));
        for (int y = 150; y < 205; y++) labels[y * WIDTH + 340] = OmrMeasurePostProcessor.STEM_OR_REST;
        assertEquals(original, staggered(gray, gray.clone(), labels));
    }

    private static List<Integer> staggered(byte[] prepared, byte[] source, byte[] labels) {
        var upper = new OmrMeasurePostProcessor.StaffRun(80, 128, 12, 550, 705,
                List.of(550, 705), 0, null);
        var lower = new OmrMeasurePostProcessor.StaffRun(225, 273, 12, 340, 705,
                List.of(340, 480, 705), -.06f, StaffPitchTrack.linear(WIDTH, 273, 12, -.06f));
        var system = new OmrMeasurePostProcessor.SystemRun(upper);
        system.members.add(lower);
        system.lastStaff = lower;
        system.bottom = lower.bottom();
        system.boundaries = List.of(340, 480, 550, 705);
        CurvedSystemOpening.recoverPairedOpenings(List.of(system), labels, prepared, source, WIDTH, HEIGHT);
        return system.boundaries;
    }
}
