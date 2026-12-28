// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class ClosedVoltaFirstEndingTest {
    private static final int W = 520, H = 300, LEFT = 242, RIGHT = 473, ROOF = 40;
    private static final List<PlayingTechniqueDetector.Staff> STAVES = List.of(
            new PlayingTechniqueDetector.Staff(104, 168, 16, 0, 2));
    private static final List<MeasureRegion> BARS = List.of(
            new MeasureRegion(40f / W, 242f / W, 94f / H, 264f / H),
            new MeasureRegion(246f / W, 470f / W, 94f / H, 264f / H));
    private static final PrintedRepeatGlyphs.Mark REPEAT = new PrintedRepeatGlyphs.Mark(2, true, 459f / W, 0, 2);

    @Test
    public void provesTheFirstSelectorAndBothAttachedHooksOnTheSameBar() {
        byte[] gray = ink();
        var ending = ClosedVoltaFirstEnding.recover(REPEAT, BARS, STAVES, gray, gray.clone(), W, H);
        assertNotNull(ending);
        assertEquals(1, ending.start());
        assertEquals(2, ending.end());
        assertEquals(List.of(1), ending.passes());
        assertEquals("1.", ending.text());
    }

    @Test
    public void refusesAMissingPeriodBrokenRoofOrDifferentRepeatBoundary() {
        byte[] gray = ink();
        byte[] noPeriod = gray.clone();
        for (int y = 70; y < 76; y++) Arrays.fill(noPeriod, y * W + 274, y * W + 280, (byte) 255);
        assertNull(ClosedVoltaFirstEnding.recover(REPEAT, BARS, STAVES, gray, noPeriod, W, H));
        byte[] brokenRoof = gray.clone();
        for (int y = 38; y <= 45; y++) Arrays.fill(brokenRoof, y * W + 306, y * W + 339, (byte) 255);
        assertNull(ClosedVoltaFirstEnding.recover(REPEAT, BARS, STAVES, gray, brokenRoof, W, H));
        var unowned = new PrintedRepeatGlyphs.Mark(1, true, 230f / W, 0, 2);
        assertNull(ClosedVoltaFirstEnding.recover(unowned, BARS, STAVES, gray, gray, W, H));
    }

    @Test
    public void refusesASecondSizedGlyphAfterThePeriod() {
        byte[] gray = ink();
        byte[] rival = gray.clone();
        for (int y = 56; y <= 115; y++) Arrays.fill(rival, y * W + 283, y * W + 285, (byte) 255);
        for (int y = 52; y <= 70; y++) {
            int x = 282 + (70 - y) / 3;
            Arrays.fill(rival, y * W + x, y * W + x + 4, (byte) 55);
        }
        for (int y = 69; y <= 73; y++) Arrays.fill(rival, y * W + 282, y * W + 295, (byte) 55);
        assertNull(ClosedVoltaFirstEnding.recover(REPEAT, BARS, STAVES, gray, rival, W, H));
    }

    @Test
    public void pairedPlainFirstSelectorCanOwnTwoMeasures() {
        var measures = List.of(
                BARS.get(0),
                new MeasureRegion(246f / W, 337f / W, 94f / H, 264f / H),
                new MeasureRegion(341f / W, 470f / W, 94f / H, 264f / H));
        var close = new PrintedRepeatGlyphs.Mark(3, true, 473f / W, 0, 2);
        byte[] prepared = ink();
        for (int y = 70; y < 76; y++) Arrays.fill(prepared, y * W + 274, y * W + 280, (byte) 255);
        byte[] source = prepared.clone();
        var ending = ClosedVoltaFirstEnding.recoverPaired(close, measures, STAVES.get(0), prepared, source, W, H);
        assertNotNull(ending);
        assertEquals(1, ending.start());
        assertEquals(3, ending.end());
        assertEquals(List.of(1), ending.passes());
        for (int y = 46; y < 76; y++) Arrays.fill(source, y * W + 254, y * W + 273, (byte) 255);
        assertNull(ClosedVoltaFirstEnding.recoverPaired(close, measures, STAVES.get(0), prepared, source, W, H));
    }

    @Test
    public void coveredFirstRoofNeedsAnIndependentlyProvedSecondEnding() {
        int width = 680, rowEnd = 650, roof = ROOF + 3;
        var staff = new PlayingTechniqueDetector.Staff(104, 168, 16, 0, 1);
        var measures = List.of(
                new MeasureRegion(40f / width, 242f / width, 94f / H, 264f / H),
                new MeasureRegion(246f / width, 337f / width, 94f / H, 264f / H),
                new MeasureRegion(341f / width, 470f / width, 94f / H, 264f / H),
                new MeasureRegion(478f / width, (float) rowEnd / width, 94f / H, 264f / H));
        var repeat = new PrintedRepeatGlyphs.Mark(3, true, (float) RIGHT / width, 0, 1);
        byte[] prepared = new byte[width * H];
        Arrays.fill(prepared, (byte) 255);
        byte[] template = ink();
        for (int y = 0; y < H; y++) System.arraycopy(template, y * W, prepared, y * width, W);
        for (int y = 70; y < 76; y++) Arrays.fill(prepared, y * width + 274, y * width + 280, (byte) 255);
        for (int y = roof; y <= roof + 1; y++) Arrays.fill(prepared, y * width + RIGHT, y * width + rowEnd, (byte) 55);
        // A wide stroke crosses and covers part of the first ending near the middle.
        for (int y = 35; y <= 48; y++) Arrays.fill(prepared, y * width + 321, y * width + 355, (byte) 55);
        String[] numeral = {
            "....###....", "..#######..", ".#########.", ".#...#####.", "......####.",
            ".......###.", ".......###.", ".......##..", "......###..", "......##...",
            ".....##....", ".....#.....", "....#......", "...#......#", "..#########",
            "..########.", ".#########.", "##########."
        };
        int digitX = RIGHT + 20, digitY = roof + 6;
        for (int row = 0; row < numeral.length; row++) {
            for (int col = 0; col < numeral[row].length(); col++) {
                if (numeral[row].charAt(col) == '#') prepared[(digitY + row) * width + digitX + col] = 55;
            }
        }
        byte[] source = prepared.clone();
        var pair = ClosedVoltaFirstEnding.recoverCoveredPair(repeat, measures, staff, prepared, source, width, H);
        assertNotNull(pair);
        assertEquals(1, pair.first().start());
        assertEquals(3, pair.first().end());
        assertEquals(3, pair.second().start());
        assertEquals(4, pair.second().end());

        for (int y = digitY; y < digitY + numeral.length; y++)
            Arrays.fill(source, y * width + digitX, y * width + digitX + 12, (byte) 255);
        assertNull(ClosedVoltaFirstEnding.recoverCoveredPair(repeat, measures, staff, prepared, source, width, H));

        source = prepared.clone();
        for (int y = 31; y <= 55; y++) Arrays.fill(source, y * width + 321, y * width + 355, (byte) 255);
        assertNull(ClosedVoltaFirstEnding.recoverCoveredPair(repeat, measures, staff, prepared, source, width, H));
    }


    private static byte[] ink() {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int x = LEFT; x <= RIGHT; x++) {
            int y = ROOF + Math.round(3f * (x - LEFT) / (RIGHT - LEFT));
            gray[y * W + x] = 50;
            gray[(y + 1) * W + x] = 50;
        }
        for (int y = ROOF; y <= 73; y++) Arrays.fill(gray, y * W + LEFT, y * W + LEFT + 2, (byte) 55);
        for (int y = ROOF + 3; y <= 75; y++) Arrays.fill(gray, y * W + RIGHT, y * W + RIGHT + 2, (byte) 55);
        for (int y = 48; y <= 74; y++) Arrays.fill(gray, y * W + 261, y * W + 267, (byte) 55);
        for (int y = 48; y <= 57; y++) {
            int left = 261 - (y - 48) / 2;
            Arrays.fill(gray, y * W + left, y * W + 262, (byte) 55);
        }
        for (int y = 71; y <= 74; y++) Arrays.fill(gray, y * W + 256, y * W + 272, (byte) 55);
        for (int y = 70; y <= 74; y++) Arrays.fill(gray, y * W + 275, y * W + 280, (byte) 55);
        for (int y = 57; y <= 115; y++) Arrays.fill(gray, y * W + 283, y * W + 285, (byte) 55);
        return gray;
    }
}
