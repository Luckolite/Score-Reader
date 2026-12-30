// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class RegisteredRepeatOpeningTest {
    private static final int WIDTH = 500, HEIGHT = 340, GAP = 15;
    private static final int[] TOPS = {83, 207};
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(TOPS[0], TOPS[0] + 4 * GAP, GAP, 0, 2),
            new PlayingTechniqueDetector.Staff(TOPS[1], TOPS[1] + 4 * GAP, GAP, 1, 2));
    private static final List<MeasureRegion> MEASURES = List.of(
            new MeasureRegion(.45f, .9f, .04f, .12f),
            new MeasureRegion(196f / WIDTH, .85f, .21f, .84f),
            new MeasureRegion(.87f, .98f, .21f, .84f));

    @Test
    public void registeredGutterAndBothStaffsRecoverAnIncomingRepeat() {
        var marks = detect(raster(3, true), raster(3, true));
        assertEquals(List.of(0, 1), marks.stream().map(PrintedRepeatGlyphs.Mark::staffIndex).toList());
        assertTrue(marks.stream().allMatch(m -> m.boundary() == 1 && !m.outgoing()));

        var openOnly = PrintedRepeatNavigation.assemble(marks, List.of(), 0);
        assertTrue(openOnly.directions().isEmpty());
        assertEquals(3, ScoreNavigationPlan.create(3, openOnly.directions()).measureCount());

        var closed = new ArrayList<>(marks);
        closed.add(new PrintedRepeatGlyphs.Mark(3, true, .95f, 0, 2));
        var plan = ScoreNavigationPlan.create(3, PrintedRepeatNavigation.assemble(closed, List.of(), 0).directions());
        assertEquals(List.of(0, 1, 2, 1, 2),
                java.util.stream.IntStream.range(0, plan.measureCount()).map(plan::sourceMeasure).boxed().toList());
    }

    @Test
    public void aDoubleRuleAndOnePlaneOrOneStaffCoresAreInsufficient() {
        assertTrue(detect(raster(0, true), raster(0, true)).isEmpty());
        assertTrue(detect(raster(3, true), raster(0, true)).isEmpty());
        assertTrue(detect(raster(3, true), raster(1, true)).isEmpty());
        assertTrue(detect(raster(3, true), raster(3, false)).isEmpty());
    }

    @Test
    public void excludedDotsStillOwnTheStartOfThePlayableBar() {
        var confirmed = trimmed(raster(3, true), raster(3, true), 209);
        assertEquals(2, confirmed.size());
        assertTrue(confirmed.stream().allMatch(m -> m.boundary() == 1 && !m.outgoing()));
        assertTrue(PrintedRepeatNavigation.assemble(confirmed, List.of(), 0).directions().isEmpty());
        assertTrue(trimmed(raster(0, true), raster(0, true), 209).isEmpty());
        assertTrue(trimmed(raster(3, true), raster(1, true), 209).isEmpty());
        assertTrue(trimmed(raster(3, true), raster(3, false), 209).isEmpty());
        assertTrue(trimmed(raster(3, true), raster(3, true), 220).isEmpty());
        var displaced = raster(3, true);
        paint(displaced, 202, TOPS[0] + GAP + 3, 10, 10, 245);
        assertTrue(trimmed(raster(3, true), displaced, 209).isEmpty());
        var stem = raster(3, true);
        paint(stem, 202, TOPS[1] + GAP + 3, 8, 24, 21);
        assertTrue(trimmed(stem, stem.clone(), 209).isEmpty());
    }

    @Test
    public void shearedDividerNeedsTwoRealDotPairsAndConnectingRails() {
        for (int sign : new int[]{-1, 1}) {
            byte[] page = shear(raster(3, true), sign);
            var marks = trimmed(page, page.clone(), 117);
            assertEquals(2, marks.size());
            assertTrue(marks.stream().allMatch(m -> m.boundary() == 1 && !m.outgoing()));
            assertTrue(trimmed(page, shear(raster(1, true), sign), 117).isEmpty());
            assertTrue(trimmed(page, shear(raster(3, false), sign), 117).isEmpty());
            assertTrue(trimmed(page, page.clone(), 225).isEmpty());
            var stem = raster(3, true);
            paint(stem, 202, TOPS[0] + GAP + 3, 8, 24, 21);
            assertTrue(trimmed(shear(stem, sign), shear(stem, sign), 117).isEmpty());
        }
    }

    @Test
    public void confirmedOpeningOwnsBothRailsDotsAndCapsButNotPlayableInk() {
        var bars = List.of(new MeasureRegion(117f / WIDTH, .85f, .21f, .84f));
        byte[] page = raster(3, true);
        var ink = PrintedRepeatGlyphs.openingInk(page, page.clone(), WIDTH, HEIGHT, STAFFS, bars);
        assertEquals(2, ink.size());
        assertTrue(ink.get(0).owns(202, 208, 120));
        assertTrue(ink.get(1).owns(175, 185, 240));
        assertTrue(ink.get(0).owns(189, 205, 64));
        assertTrue(!ink.get(0).owns(204, 224, 120));
        assertTrue(!ink.get(0).owns(202, 208, 42));
        assertTrue(PrintedRepeatGlyphs.openingInk(page, raster(1, true), WIDTH, HEIGHT, STAFFS, bars).isEmpty());
        assertTrue(PrintedRepeatGlyphs.openingInk(page, raster(3, false), WIDTH, HEIGHT, STAFFS, bars).isEmpty());
    }

    private static byte[] shear(byte[] pixels, int sign) {
        for (int y = 0; y < HEIGHT; y++) {
            int start = y * WIDTH + 30;
            System.arraycopy(pixels, start, pixels, start + sign * Math.round((y - 170) * .06f), WIDTH - 60);
        }
        return pixels;
    }

    private static List<PrintedRepeatGlyphs.Mark> trimmed(byte[] prepared, byte[] raw, int edge) {
        var bars = new ArrayList<>(MEASURES);
        bars.set(1, new MeasureRegion(edge / (float) WIDTH, .85f, .21f, .84f));
        return PrintedRepeatGlyphs.detect(prepared, raw, WIDTH, HEIGHT, STAFFS, bars);
    }

    private static List<PrintedRepeatGlyphs.Mark> detect(byte[] prepared, byte[] raw) {
        return PrintedRepeatGlyphs.detect(prepared, raw, WIDTH, HEIGHT, STAFFS, MEASURES);
    }

    private static byte[] raster(int dotStaffs, boolean connected) {
        byte[] pixels = new byte[WIDTH * HEIGHT];
        Arrays.fill(pixels, (byte) 245);
        for (int j = 0; j < TOPS.length; j++) {
            int top = TOPS[j];
            for (int line = 0; line < 5; line++) {
                int y = top + line * GAP;
                paint(pixels, 100, y, 340, 2, 74);
            }
            if ((dotStaffs & (1 << j)) == 0) continue;
            for (int k = 1; k <= 2; k++) {
                int rail = top + k * GAP;
                paint(pixels, 202, rail + 4, 7, 7, 24);
                paint(pixels, 205, rail + 2, 2, 2, 74);
            }
        }
        for (int top : TOPS) {
            paint(pixels, 175, top, 9, 4 * GAP + 1, 26);
            paint(pixels, 188, top, 4, 4 * GAP + 1, 26);
        }
        if (connected) {
            int span = TOPS[1] - TOPS[0] - 4 * GAP;
            paint(pixels, 175, TOPS[0] + 4 * GAP, 9, span, 26);
            paint(pixels, 188, TOPS[0] + 4 * GAP, 4, span, 26);
        }
        return pixels;
    }

    private static void paint(byte[] pixels, int x, int y, int width, int height, int gray) {
        for (int line = y; line < y + height; line++)
            Arrays.fill(pixels, line * WIDTH + x, line * WIDTH + x + width, (byte) gray);
    }
}
