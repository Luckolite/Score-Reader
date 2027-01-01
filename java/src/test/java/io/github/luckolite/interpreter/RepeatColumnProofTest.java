// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original synthetic staff, paired repeat dots, and unequal rails. */
public class RepeatColumnProofTest {
    static final int W = 600, H = 240;

    @Test public void tiltedCoverageMatchesScalarAtBothPageEdgesAndAcrossWindows() {
        Random random = new Random(8132);
        for (int width : new int[] {7, 8, 31, 63, 64, 65, 124, 129, 130, 335}) {
            int height = 95;
            byte[] labels = new byte[width * height];
            for (int i = 0; i < labels.length; i++) labels[i] = (byte) random.nextInt(16);
            int[] seed = {14, 25, 36, 47, 58};
            for (float slope : new float[] {0f, .018f, -.081f, .125f, -.27f}) {
                for (boolean curve : new boolean[] {false, true}) {
                    var track = curve ? StaffPitchTrack.linear(width, 58.25f, 10.85f, slope) : null;
                    var scan = new OmrMeasurePostProcessor.BarlineWindow(curve);
                    for (int start = 1; start < width; start += scan.SIZE) {
                        scan.read(labels, width, height, seed, 11, start, width - 1, slope, track);
                        for (int i = 0; i < scan.SIZE && start + i < width; i++) {
                            int x = start + i;
                            float shift = slope * (x - width * .5f);
                            int[] rows = seed;
                            if (track != null) {
                                float[] at = track.at(x);
                                rows = new int[5];
                                for (int k = 0; k < 5; k++) rows[k] = Math.round(at[0] - (4 - k) * at[1] - shift);
                                assertArrayEquals(rows, scan.frames[i]);
                            }
                            int top = Math.max(0, Math.round(rows[0] + shift - 2.75f));
                            int bottom = Math.min(height - 1, Math.round(rows[4] + shift + 2.75f));
                            int count = 0;
                            for (int y = top; y <= bottom; y++)
                                for (int j = x - 1; j <= Math.min(width - 1, x + 1); j++)
                                    if (OmrMeasurePostProcessor.isVerticalInk(labels[y * width + j])) {
                                        count++;
                                        break;
                                    }
                            assertEquals(count, scan.coverage[i]);
                        }
                    }
                }
            }
        }
    }

    private void rect(byte[] g, int x, int y, int w, int h, int tone) {
        for (int yy = y; yy < y + h; yy++)
            for (int xx = x; xx < x + w; xx++) g[yy * W + xx] = (byte) tone;
    }

    byte[] page(boolean dots, boolean thick, boolean bothBlocked) {
        byte[] g = new byte[W * H];
        Arrays.fill(g, (byte) 255);
        for (int y = 120; y <= 168; y += 12) rect(g, 40, y, 520, 1, 0);
        rect(g, 290, 120, thick ? 6 : 2, 49, 0);
        rect(g, 300, 120, 2, 49, 0);
        if (dots)
            for (int cy : new int[] {138, 150})
                for (int dy = -2; dy <= 2; dy++)
                    for (int dx = -2; dx <= 2; dx++)
                        if (dx * dx + dy * dy <= 5) g[(cy + dy) * W + 312 + dx] = 0;
        rect(g, 335, 131, 48, 3, 255);
        if (bothBlocked) rect(g, 240, 131, 48, 3, 255);
        return g;
    }

    @Test
    public void clearOppositeStaffFlankProvesBothRails() {
        var b = PrintedRepeatGlyphs.provedColumns(page(true, true, false), W, H, 120, 168, 12);
        assertTrue(b.get(292));
        assertTrue(b.get(300));
        assertFalse(b.get(312));
    }

    @Test
    public void darkerRepeatDotCoreSurvivesAConnectionToTheStaffRule() {
        var gray = page(true, true, false);
        rect(gray, 312, 153, 1, 3, 124);
        var rails = PrintedRepeatGlyphs.provedColumns(gray, W, H, 120, 168, 12);
        assertTrue(rails.get(292));
        assertTrue(rails.get(300));
    }

    @Test
    public void darkerStrokeConnectionStillLeavesAnIndependentCompactDotCore() {
        var gray = page(true, true, false);
        rect(gray, 312, 153, 1, 3, 75);
        var rails = PrintedRepeatGlyphs.provedColumns(gray, W, H, 120, 168, 12);
        assertTrue(rails.get(292));
        assertTrue(rails.get(300));
    }

    @Test
    public void aPaleConnectionWithoutAnIndependentDotCoreCannotProveRepeat() {
        var gray = page(true, true, false);
        rect(gray, 310, 148, 5, 6, 255);
        rect(gray, 312, 151, 1, 5, 124);
        assertTrue(PrintedRepeatGlyphs.provedColumns(gray, W, H, 120, 168, 12).isEmpty());
    }

    @Test
    public void missingDotsCannotOverrideHeadGuard() {
        assertTrue(
                PrintedRepeatGlyphs.provedColumns(page(false, true, false), W, H, 120, 168, 12)
                        .isEmpty());
    }

    @Test
    public void equalThinRailsDoNotMakeRepeat() {
        assertTrue(
                PrintedRepeatGlyphs.provedColumns(page(true, false, false), W, H, 120, 168, 12)
                        .isEmpty());
    }

    @Test
    public void missingBothStaffWitnessesAbstains() {
        assertTrue(
                PrintedRepeatGlyphs.provedColumns(page(true, true, true), W, H, 120, 168, 12)
                        .isEmpty());
    }

    @Test
    public void printedRepeatDotsPreserveRailsWithSemanticHeadFragments() throws Exception {
        var find = OmrMeasurePostProcessor.class.getDeclaredMethod(
                "findBarlineColumns", byte[].class, byte[].class, int.class, int.class,
                int[].class, float.class, int.class, int.class, float.class, StaffPitchTrack.class);
        find.setAccessible(true);
        int left = 40;
        for (int rail : new int[] {292, 300}) {
            byte[] labels = new byte[W * H];
            rect(labels, rail, 120, 2, 49, OmrMeasurePostProcessor.STEM_OR_REST);
            rect(labels, rail - 2, 126, 4, 5, OmrMeasurePostProcessor.NOTEHEAD);
            for (boolean dots : new boolean[] {false, true}) {
                var actual = (BitSet) find.invoke(null, labels, page(dots, true, false), W, H,
                        new int[] {120, 132, 144, 156, 168}, 12f, left, 559, 0f, null);
                var expected = new BitSet();
                if (dots) expected.set(rail - left - 2, rail - left + 2);
                assertEquals(expected, actual);
            }
        }
    }

    @Test
    public void broadHeaderStrokeNeedsIndependentRepeatEvidence() {
        var staff = new OmrScoreInterpreter.Staff(120, 168, 12);
        var repeat = page(true, true, false);
        assertTrue(OmrScoreInterpreter.headerRepeatRule(repeat, W, H, 292, 9, 40, staff));
        assertFalse(OmrScoreInterpreter.headerRepeatRule(page(false, true, false), W, H, 292, 9, 40, staff));
        assertFalse(OmrScoreInterpreter.headerRepeatRule(repeat, W, H, 292, 9, 18, staff));
        var shifted = new OmrScoreInterpreter.Staff(113, 161, 12);
        assertTrue(OmrScoreInterpreter.headerRepeatRule(repeat, W, H, 292, 7, 40, shifted));
        assertFalse(OmrScoreInterpreter.headerRepeatRule(page(false, true, false), W, H, 292, 7, 40, shifted));
        assertFalse(OmrScoreInterpreter.headerRepeatRule(repeat, W, H, 312, 9, 40, staff));
        assertFalse(OmrScoreInterpreter.headerRepeatRule(page(false, true, false), W, H, 300, 3, 40, staff));
    }
}
