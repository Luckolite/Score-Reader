// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class SolidBeamHeadOwnershipTest {
    private static final int WIDTH = 124;
    private static final int HEIGHT = 104;

    @Test
    public void ownsSemanticIslandInsideStraightOrSlopedStackedBeam() {
        for (float slope : new float[] {0, -.12f, .12f}) {
            byte[] page = twoRails(slope);
            assertTrue(owns(page, page));
        }
    }

    @Test
    public void preservesLocalInkOutsideTheBeamBody() {
        byte[] page = twoRails(0);
        block(page, 54, 45, 59, 48, 0);
        assertFalse(owns(page, page));
    }

    @Test
    public void requiresPrintedExtensionOnBothFlanks() {
        byte[] page = twoRails(0);
        block(page, 71, 30, 105, 63, 255);
        assertFalse(owns(page, page));
    }

    @Test
    public void requiresIndependentSourceInkAndRejectsThinStaffRules() {
        byte[] page = twoRails(0);
        byte[] source = paper();
        block(source, 20, 36, 103, 37, 0);
        block(source, 20, 55, 103, 56, 0);
        assertFalse(owns(page, source));
        assertFalse(owns(source, source));
    }

    @Test
    public void aShadedSourceStillNeedsActualInk() {
        byte[] blankShade = paper();
        Arrays.fill(blankShade, (byte) 150);
        assertFalse(owns(twoRails(0), blankShade));
        assertFalse(owns(blankShade, blankShade));
    }

    @Test
    public void thickPrintedRailsStillOwnTheirIslandOnShadedPaper() {
        byte[] shaded = twoRails(.12f);
        for (int i = 0; i < shaded.length; i++)
            if ((shaded[i] & 255) == 255) shaded[i] = (byte) 150;
        assertTrue(owns(twoRails(.12f), shaded));
        assertTrue(owns(shaded, shaded));
    }

    @Test
    public void samplesPaperBeyondThickOuterRails() {
        byte[] page = paper();
        block(page, 20, 12, 103, 30, 90);
        block(page, 20, 34, 103, 51, 90);
        block(page, 20, 55, 103, 68, 90);
        assertTrue(owns(page, page));
    }

    private static boolean owns(byte[] decoder, byte[] source) {
        return OmrScoreInterpreter.solidBeamBodyOwns(
                decoder, source, WIDTH, HEIGHT, 52, 65, 35, 48, 58, 39, 20);
    }

    private static byte[] twoRails(float slope) {
        byte[] page = paper();
        for (int x = 20; x <= 103; x++) {
            int offset = Math.round((x - 58) * slope);
            block(page, x, 30 + offset, x, 44 + offset, 0);
            block(page, x, 50 + offset, x, 63 + offset, 0);
        }
        return page;
    }

    private static byte[] paper() {
        byte[] page = new byte[WIDTH * HEIGHT];
        Arrays.fill(page, (byte) 255);
        return page;
    }

    private static void block(byte[] page, int left, int top, int right, int bottom, int shade) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(page, y * WIDTH + left, y * WIDTH + right + 1, (byte) shade);
    }

    @Test
    public void broadMaskRequiresBothSurfacesAndThreeAlignedShafts() {
        byte[] page = twoRails(.15f);
        assertTrue(span(page, page.clone(), 30));
        assertFalse(span(page, page.clone(), 42));
        assertFalse(span(page, paper(), 30));
        byte[] broken = page.clone();
        block(broken, 77, 12, 102, 84, 255);
        assertFalse(span(page, broken, 30));
        assertFalse(span(broken, page, 30));
    }

    @Test
    public void thinRuleAndSolidPanelCannotOwnAMergedMask() {
        byte[] page = paper();
        block(page, 20, 45, 103, 49, 0);
        assertFalse(span(page, page.clone(), 30));
        block(page, 20, 5, 103, 92, 0);
        assertFalse(span(page, page.clone(), 30));
    }

    @Test
    public void downstemsRequireConsistentSideAndBothRailEnds() {
        int[] stem = {60, 51, 1};
        assertTrue(ContinuousBeamInk.descendingPair(stem, new int[]{61, 67, 1}, 70, 46, 20));
        assertFalse(ContinuousBeamInk.descendingPair(stem, new int[]{61, 67, -1}, 70, 46, 20));
        assertFalse(ContinuousBeamInk.descendingPair(stem, new int[]{61, 67, 1}, 56, 46, 20));
        assertFalse(ContinuousBeamInk.descendingPair(stem, new int[]{61, 44, 1}, 70, 46, 20));
        assertFalse(ContinuousBeamInk.descendingPair(stem, new int[]{61, 74, 1}, 70, 46, 20));
        assertFalse(ContinuousBeamInk.descendingPair(stem, null, 70, 46, 20));
        byte[] page = twoRails(.15f);
        assertTrue(ContinuousBeamInk.spansThree(page, page.clone(), WIDTH, HEIGHT, 58, 46, 20,
                new int[]{20, 56}, new int[]{60, 62}, new int[]{103, 69}));
    }

    private static boolean span(byte[] decoder, byte[] source, int middle) {
        return ContinuousBeamInk.spansThree(decoder, source, WIDTH, HEIGHT, 58, 46, 20,
                new int[]{20, 24}, new int[]{60, middle}, new int[]{103, 37});
    }
}
