// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public final class OpeningBraceFallbackTest {
    private static final int W = 190, H = 300, TOP = 50, BOTTOM = 250, GAP = 10;
    private static final int RULE = 120, BEFORE_FIRST_ATTACK = 155;

    @Test
    public void splitCuspBesideOpeningRuleCountsAsOneBrace() {
        byte[] gray = page();
        drawSplitBrace(gray);
        assertTrue(GrandStaffDynamics.hasBrace(gray, W, H, BEFORE_FIRST_ATTACK, TOP, BOTTOM, GAP));
    }

    @Test
    public void aThinOpeningRuleCanMoveToAnAdjacentRasterColumn() {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int y = TOP; y <= BOTTOM; y++) {
            int drift = y >= (TOP + BOTTOM) / 2 ? 1 : 0;
            gray[y * W + RULE + drift] = 0;
        }
        drawSplitBrace(gray);
        assertTrue(GrandStaffDynamics.hasBrace(gray, W, H, BEFORE_FIRST_ATTACK, TOP, BOTTOM, GAP));
    }

    @Test public void registeredCuspCountsOnlyBlankRows() {
        byte[] gray = page();
        drawSplitBrace(gray);
        Arrays.fill(gray, 150 * W, 150 * W + RULE - 6, (byte) 255);
        assertTrue(GrandStaffDynamics.braceBesideOpeningRule(
                gray, W, H, BEFORE_FIRST_ATTACK, TOP, BOTTOM, GAP, true));
        Arrays.fill(gray, 149 * W, 149 * W + RULE - 6, (byte) 255);
        assertFalse(GrandStaffDynamics.braceBesideOpeningRule(
                gray, W, H, BEFORE_FIRST_ATTACK, TOP, BOTTOM, GAP, true));
    }

    private static void drawSplitBrace(byte[] gray) {
        float[] positions = {0, .2f, .36f, .5f, .63f, .80f, 1};
        int[] columns = {109, 94, 102, 86, 102, 94, 109};
        for (int y = TOP; y <= BOTTOM; y++) {
            if (y >= 151 && y < 156) continue;
            float f = (y - TOP) / (float) (BOTTOM - TOP);
            int segment = 0;
            while (segment + 1 < positions.length - 1 && f > positions[segment + 1]) segment++;
            float ratio = (f - positions[segment]) / (positions[segment + 1] - positions[segment]);
            int x = Math.round(columns[segment] + ratio * (columns[segment + 1] - columns[segment]));
            Arrays.fill(gray, y * W + x, y * W + x + 4, (byte) 0);
        }
    }

    @Test
    public void aBracketWithTwoHooksAndAnOpeningRuleIsNotACurlyBrace() {
        byte[] gray = page();
        for (int y = TOP; y <= BOTTOM; y++) gray[y * W + 96] = 0;
        for (int y : new int[] {TOP, BOTTOM})
            Arrays.fill(gray, y * W + 96, y * W + 117, (byte) 0);
        assertFalse(GrandStaffDynamics.hasBrace(gray, W, H, BEFORE_FIRST_ATTACK, TOP, BOTTOM, GAP));
    }

    @Test
    public void faintRailBesideFirstBarStillRequiresTheCurvedBrace() {
        byte[] gray = page();
        drawSplitBrace(gray);
        fadeInk(gray);
        assertTrue(GrandStaffDynamics.hasBrace(gray, W, H, RULE + 5, TOP, BOTTOM, GAP));

        gray = page();
        for (int y = TOP; y <= BOTTOM; y++) gray[y * W + 96] = 0;
        for (int x = 96; x < 115; x++) {
            gray[TOP * W + x] = 0;
            gray[BOTTOM * W + x] = 0;
        }
        fadeInk(gray);
        assertFalse(GrandStaffDynamics.hasBrace(gray, W, H, RULE + 5, TOP, BOTTOM, GAP));
    }

    @Test
    public void projectedHeadersRequireSeparateCurvesOnBothSystemsAndExposures() {
        int width = 460, height = 2 * H, lastBar = 360;
        for (float slope : new float[] {-.018f, .018f}) {
            var rows = new java.util.ArrayList<PlayingTechniqueDetector.Staff>();
            var bars = new java.util.ArrayList<MeasureRegion>();
            var notes = new java.util.ArrayList<ScoreNoteEvent>();
            int advance = Math.round(slope * (BEFORE_FIRST_ATTACK - lastBar) * .5f);
            for (int page = 0; page < 2; page++) {
                int offset = page * H - advance;
                rows.add(new PlayingTechniqueDetector.Staff(TOP + offset, TOP + offset + 40, GAP, 0, 2));
                rows.add(new PlayingTechniqueDetector.Staff(BOTTOM + offset - 40, BOTTOM + offset, GAP, 1, 2));
                for (int left : new int[] {BEFORE_FIRST_ATTACK, 250}) {
                    bars.add(new MeasureRegion(left / (float) width, (left == 250 ? lastBar : 250) / (float) width,
                            (TOP + offset) / (float) height, (BOTTOM + offset) / (float) height));
                }
                notes.add(new ScoreNoteEvent(page * 2, .4f, 3, 0, 2, (TOP + offset) / (float) height, false, 0, 0));
                notes.add(new ScoreNoteEvent(page * 2, .4f, 2, 1, 2, (BOTTOM + offset) / (float) height, false, 0, 0));
            }
            var score = new ScorePageInterpretation(bars, notes);
            var both = projectedPage(width, slope, true);
            var one = projectedPage(width, slope, false);
            org.junit.Assert.assertEquals(new PrintedGrandStaff.Pair(0, 1, 2),
                    PrintedGrandStaff.projectedHeaders(rows, score, both, both.clone(), width, height, slope));
            org.junit.Assert.assertNull(
                    PrintedGrandStaff.projectedHeaders(rows, score, both, one, width, height, slope));
        }
    }

    private static byte[] projectedPage(int width, float slope, boolean both) {
        byte[] result = new byte[2 * H * width];
        Arrays.fill(result, (byte) 255);
        for (int system = 0; system < 2; system++) {
            var level = page();
            if (system == 0 || both) drawSplitBrace(level);
            else for (int y = TOP; y <= BOTTOM; y++) level[y * W + 96] = 0;
            for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
                int sx = Math.round(x + slope * (y - (TOP + BOTTOM) * .5f));
                int sy = Math.round(y - slope * (x - BEFORE_FIRST_ATTACK));
                if (sx >= 0 && sx < W && sy >= 0 && sy < H)
                    result[(system * H + y) * width + x] = level[sy * W + sx];
            }
        }
        return result;
    }

    private static void fadeInk(byte[] gray) {
        for (int i = 0; i < gray.length; i++)
            if (gray[i] == 0) gray[i] = (byte) 156;
    }

    private static byte[] page() {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int y = TOP; y <= BOTTOM; y++)
            Arrays.fill(gray, y * W + RULE, y * W + RULE + 3, (byte) 0);
        return gray;
    }
}