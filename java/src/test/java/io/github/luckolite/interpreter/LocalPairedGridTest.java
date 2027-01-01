// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class LocalPairedGridTest {
    private static final int WIDTH = 1200, HEIGHT = 620, GAP = 14;
    private static final int START = 350, DIVIDER = 680, CLOSING = 1020, FAR = 1100;
    private static final int UPPER = 230, LOWER = 390;
    private static final List<Integer> CUTS = List.of(100, START, CLOSING, FAR);

    @Test public void pairedRuleNeedsPhysicalConnectorAndIndependentVotes() {
        var source = new byte[WIDTH * HEIGHT];
        var labels = new byte[source.length];
        Arrays.fill(source, (byte) 245);
        for (int x : new int[]{350, 540, 820}) {
            for (int y = UPPER - 4 * GAP; y <= LOWER; y++) {
                labels[y * WIDTH + x] = OmrMeasurePostProcessor.STEM_OR_REST;
                source[y * WIDTH + x] = 35;
            }
        }
        for (int y = LOWER - 4 * GAP; y <= LOWER; y++) {
            labels[y * WIDTH + DIVIDER] = OmrMeasurePostProcessor.STEM_OR_REST;
            source[y * WIDTH + DIVIDER] = 35;
        }
        var upper = new OmrMeasurePostProcessor.StaffRun(UPPER - 4 * GAP, UPPER, GAP, 100, FAR,
                List.of(100, 350, 820, FAR), .03f, StaffPitchTrack.linear(WIDTH, UPPER, GAP, .03f));
        var lower = new OmrMeasurePostProcessor.StaffRun(LOWER - 4 * GAP, LOWER, GAP, 100, FAR,
                List.of(100, 350, 540, DIVIDER, 820, FAR), .03f, StaffPitchTrack.linear(WIDTH, LOWER, GAP, .03f));
        var system = new OmrMeasurePostProcessor.SystemRun(upper);
        system.members.add(lower);
        system.lastStaff = lower;
        system.bottom = lower.bottom();
        var initial = List.of(100, 350, DIVIDER, 820, FAR);
        system.boundaries = initial;
        CurvedSystemOpening.reconcileTrackedPair(system, labels, source.clone(), source, WIDTH, HEIGHT);
        assertEquals(List.of(100, 350, 540, 820, FAR), system.boundaries);

        byte[] raw = source.clone();
        for (int y = UPPER; y <= LOWER - 4 * GAP; y++) {
            raw[y * WIDTH + 540] = (byte) 245;
            raw[y * WIDTH + DIVIDER] = 35;
        }
        system.boundaries = initial;
        CurvedSystemOpening.reconcileTrackedPair(system, labels, source, raw, WIDTH, HEIGHT);
        assertEquals(initial, system.boundaries);
    }

    @Test public void clippedPairRequiresBothClefsAndMissedMusic() {
        byte[] source = new byte[WIDTH * HEIGHT], labels = new byte[source.length];
        Arrays.fill(source, (byte) 245);
        var cuts = List.of(START, 540, 820, FAR);
        var upper = new OmrMeasurePostProcessor.StaffRun(UPPER - 4 * GAP, UPPER, GAP, START, FAR,
                cuts, -.04f, StaffPitchTrack.linear(WIDTH, UPPER, GAP, -.04f));
        var lower = new OmrMeasurePostProcessor.StaffRun(LOWER - 4 * GAP, LOWER, GAP, START, FAR,
                cuts, -.04f, StaffPitchTrack.linear(WIDTH, LOWER, GAP, -.04f));
        var system = new OmrMeasurePostProcessor.SystemRun(upper);
        system.members.add(lower);
        system.lastStaff = lower;
        system.bottom = LOWER;
        for (int x : new int[]{100, 540, 820})
            for (int y = UPPER - 4 * GAP; y <= LOWER; y++) {
                labels[y * WIDTH + x] = OmrMeasurePostProcessor.STEM_OR_REST;
                source[y * WIDTH + x] = 35;
            }
        for (int y : new int[]{160, 330})
            for (int r = y; r < y + GAP; r++)
                Arrays.fill(labels, r * WIDTH + 115, r * WIDTH + 135, OmrMeasurePostProcessor.CLEF_OR_KEY);
        CurvedSystemOpening.reconcileTrackedPair(system, labels, source.clone(), source, WIDTH, HEIGHT);
        assertEquals(cuts, system.boundaries);
        for (int y = 185; y < 202; y++)
            Arrays.fill(labels, y * WIDTH + 225, y * WIDTH + 240, OmrMeasurePostProcessor.NOTEHEAD);
        CurvedSystemOpening.reconcileTrackedPair(system, labels, source.clone(), source, WIDTH, HEIGHT);
        assertEquals(List.of(100, 540, 820, FAR), system.boundaries);
    }

    @Test public void checksLocalRailsBeforeRestoringDividerOrDroppingOuterEdge() {
        byte[] source = printedPair(CLOSING);
        var repaired = repair(source, source.clone(), new byte[source.length]);
        assertEquals(4, repaired.size());
        assertEquals(DIVIDER, repaired.get(2), 2);
        assertEquals(CLOSING, repaired.get(3).intValue());

        byte[] preparedOnly = source.clone();
        for (int y = floor(UPPER, DIVIDER); y < floor(LOWER, DIVIDER) - 4 * GAP; y++)
            preparedOnly[y * WIDTH + DIVIDER] = (byte) 255;
        assertEquals(List.of(100, START, CLOSING), repair(preparedOnly, source, new byte[source.length]));

        byte[] exteriorHead = new byte[source.length];
        int note = CLOSING + 3 * GAP;
        exteriorHead[floor(LOWER, note) * WIDTH + note] = OmrMeasurePostProcessor.NOTEHEAD;
        assertEquals(FAR, repair(source, source.clone(), exteriorHead).get(4).intValue());

        byte[] continued = printedPair(FAR);
        assertEquals(FAR, repair(continued, continued.clone(), new byte[continued.length]).get(4).intValue());
    }

    @Test public void trimsOnlyAnExteriorCutBeforeTheCommonPrintedOpening() {
        int near = 240, physical = 248, exterior = 80;
        List<Integer> cuts = List.of(exterior, near, START, CLOSING);
        byte[] source = printedPair(CLOSING);
        for (int y = 0; y < HEIGHT; y++)
            Arrays.fill(source, y * WIDTH, y * WIDTH + physical, (byte) 255);
        for (int y = floor(UPPER, physical) - 4 * GAP; y <= floor(LOWER, physical); y++)
            source[y * WIDTH + physical] = 25;

        byte[] labels = new byte[source.length];
        int speck = physical - 8;
        labels[(floor(UPPER, speck) - 3 * GAP) * WIDTH + speck] = OmrMeasurePostProcessor.NOTEHEAD;
        List<Integer> repaired = opening(source, source.clone(), labels, cuts);
        assertEquals(3, repaired.size());
        assertEquals(physical, repaired.get(0), 2);

        int outside = exterior + 3 * GAP;
        labels[floor(LOWER, outside) * WIDTH + outside] = OmrMeasurePostProcessor.NOTEHEAD;
        assertEquals(cuts, opening(source, source.clone(), labels, cuts));

        byte[] rawWithoutConnector = source.clone();
        for (int y = floor(UPPER, physical); y < floor(LOWER, physical) - 4 * GAP; y++)
            rawWithoutConnector[y * WIDTH + physical] = (byte) 255;
        assertEquals(cuts, opening(rawWithoutConnector, source, new byte[labels.length], cuts));
    }


    @Test public void pairedOpeningHeadersDoNotConsumeAnEmptyMeasure() {
        int divider = 285, end = 620;
        byte[] source = printedPair(end, 100, divider, end);
        byte[] labels = new byte[source.length];

        paintHeader(source, labels, UPPER);
        assertEquals(List.of(100, divider, end), firstSpan(source, labels, end));

        paintHeader(source, labels, LOWER);
        assertEquals(List.of(100, end), firstSpan(source, labels, end));

        for (int x = 237; x < 245; x++) {
            int pixel = (floor(LOWER, x) - 2 * GAP) * WIDTH + x;
            source[pixel] = 30;
            labels[pixel] = OmrMeasurePostProcessor.STEM_OR_REST;
        }
        assertEquals(List.of(100, divider, end), firstSpan(source, labels, end));
    }

    private static void paintHeader(byte[] source, byte[] labels, int floor) {
        for (int x = 132; x < 214; x++) {
            for (int dy = 6; dy < 12; dy++) {
                int pixel = (floor(floor, x) - dy) * WIDTH + x;
                source[pixel] = 30;
                labels[pixel] = OmrMeasurePostProcessor.CLEF_OR_KEY;
            }
        }
    }

    private static List<Integer> firstSpan(byte[] source, byte[] labels, int end) {
        var cuts = List.of(100, end);
        var upper = new OmrMeasurePostProcessor.StaffRun(UPPER - 4 * GAP, UPPER, GAP, 100, end,
                cuts, 0, StaffPitchTrack.linear(WIDTH, UPPER, GAP, -.034f));
        var lower = new OmrMeasurePostProcessor.StaffRun(LOWER - 4 * GAP, LOWER, GAP, 100, end,
                cuts, 0, StaffPitchTrack.linear(WIDTH, LOWER, GAP, -.034f));
        var system = new OmrMeasurePostProcessor.SystemRun(upper);
        system.members.add(lower);
        system.lastStaff = lower;
        system.bottom = lower.bottom();
        system.boundaries = cuts;
        CurvedSystemOpening.recoverLocalPairDividers(List.of(system), labels, source.clone(), source, WIDTH, HEIGHT);
        return system.boundaries;
    }

    private static List<Integer> opening(byte[] source, byte[] prepared, byte[] labels, List<Integer> cuts) {
        int exterior = cuts.get(0), near = cuts.get(1);
        var first = new OmrMeasurePostProcessor.StaffRun(UPPER - 4 * GAP, UPPER, GAP, near, CLOSING,
                cuts.subList(1, cuts.size()), 0, StaffPitchTrack.linear(WIDTH, UPPER, GAP, 0));
        var second = new OmrMeasurePostProcessor.StaffRun(LOWER - 4 * GAP, LOWER, GAP, exterior, CLOSING,
                cuts, 0, StaffPitchTrack.linear(WIDTH, LOWER, GAP, -.034f));
        var system = new OmrMeasurePostProcessor.SystemRun(first);
        system.members.add(second);
        system.lastStaff = second;
        system.bottom = second.bottom();
        system.boundaries = cuts;
        CurvedSystemOpening.trimOrphanPairedOpenings(List.of(system), labels, prepared, source, WIDTH, HEIGHT);
        return system.boundaries;
    }

    private static List<Integer> repair(byte[] source, byte[] prepared, byte[] labels) {
        var upper = new OmrMeasurePostProcessor.StaffRun(UPPER - 4 * GAP, UPPER, GAP, 100, CLOSING,
                List.of(100, START, CLOSING), 0, StaffPitchTrack.linear(WIDTH, UPPER, GAP, 0));
        var lower = new OmrMeasurePostProcessor.StaffRun(LOWER - 4 * GAP, LOWER, GAP, 100, FAR,
                CUTS, 0, StaffPitchTrack.linear(WIDTH, LOWER, GAP, -.034f));
        var system = new OmrMeasurePostProcessor.SystemRun(upper);
        system.members.add(lower);
        system.lastStaff = lower;
        system.bottom = lower.bottom();
        system.boundaries = CUTS;
        CurvedSystemOpening.trimOrphanPairedClosings(List.of(system), labels, prepared, source, WIDTH, HEIGHT);
        CurvedSystemOpening.recoverLocalPairDividers(List.of(system), labels, prepared, source, WIDTH, HEIGHT);
        return system.boundaries;
    }

    private static byte[] printedPair(int edge) {
        return printedPair(edge, 100, START, DIVIDER, CLOSING, FAR);
    }

    private static byte[] printedPair(int edge, int... connectors) {
        byte[] raster = new byte[WIDTH * HEIGHT];
        Arrays.fill(raster, (byte) 255);
        for (int x = 100; x <= edge; x++)
            for (int line = 0; line < 5; line++) {
                raster[(floor(UPPER, x) - line * GAP) * WIDTH + x] = 30;
                raster[(floor(LOWER, x) - line * GAP) * WIDTH + x] = 30;
            }
        for (int x : connectors)
            for (int y = floor(UPPER, x) - 4 * GAP; y <= floor(LOWER, x); y++)
                raster[y * WIDTH + x] = 25;
        return raster;
    }

    private static int floor(int center, int x) {
        return Math.round(center - .034f * (x - WIDTH * .5f));
    }
}
