// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class OpticalCourtesyCancellationTest {
    private static final int W = 220;
    private static final int H = 160;
    private static final int GAP = 14;
    private static final int TOP = 46;
    private static final int BOTTOM = TOP + 4 * GAP;
    private static final int CLOSING = 138;

    private record Page(byte[] labels, byte[] prepared, byte[] source) {
        void draw(int x, int y, int w, int h, int label) {
            for (int j = y; j < y + h; j++) {
                for (int i = x; i < x + w; i++) {
                    int at = j * W + i;
                    labels[at] = (byte) label;
                    prepared[at] = 0;
                    source[at] = 0;
                }
            }
        }
    }

    private Page rules(boolean doubleBar) {
        var p = new Page(new byte[W * H], new byte[W * H], new byte[W * H]);
        Arrays.fill(p.prepared, (byte) 255);
        Arrays.fill(p.source, (byte) 255);
        for (int y = TOP; y <= BOTTOM; y += GAP) p.draw(25, y, 156, 1, 4);
        if (doubleBar) p.draw(128, TOP, 3, BOTTOM - TOP + 1, 1);
        p.draw(137, TOP, 3, BOTTOM - TOP + 1, 1);
        return p;
    }

    private Page page(boolean doubleBar, int pitch) {
        var p = rules(doubleBar);
        p.draw(152, pitch - 22, 3, 32, 3);
        p.draw(161, pitch - 9, 3, 32, 3);
        p.draw(154, pitch - 10, 8, 5, 3);
        p.draw(154, pitch + 6, 8, 5, 3);
        return p;
    }

    private CourtesyCancellationClosing.Witness read(Page page) {
        return CourtesyCancellationClosing.atEnding(page.labels, page.prepared, page.source, W, H,
                CLOSING, BOTTOM, GAP);
    }

    @Test
    public void recoversPitchFromThePhysicalStaff() {
        var witness = read(page(true, 74));
        assertNotNull(witness);
        assertEquals(4, Math.round((witness.staffBottom() - witness.pitchY()) * 2 / witness.gap()));
    }

    @Test
    public void theOriginalExposureMustContainTheSign() {
        var p = page(true, 74);
        for (int y = 49; y < 98; y++) Arrays.fill(p.source, y * W + 150, y * W + 168, (byte) 255);
        assertNull(read(p));
    }

    @Test
    public void singleRuleDoesNotCloseACourtesyTail() {
        assertNull(read(page(false, 74)));
    }

    @Test
    public void occupiedTailIsNotACourtesyPreview() {
        var p = page(true, 74);
        p.draw(171, 81, 6, 5, 2);
        assertNull(read(p));
    }

    @Test
    public void trailingSliceContainsThePreviewRatherThanAMeasure() {
        var p = page(true, 74);
        var bounds = List.of(25, 80, CLOSING, 180);
        int closing = CourtesyCancellationClosing.trailingPreview(
                p.labels, p.prepared, p.source, W, H, bounds, BOTTOM, GAP);
        assertTrue(Math.abs(closing - CLOSING) <= 2);
        p.draw(171, 81, 6, 5, 2);
        assertEquals(-1, CourtesyCancellationClosing.trailingPreview(
                p.labels, p.prepared, p.source, W, H, bounds, BOTTOM, GAP));
    }

    @Test public void closeNaturalShaftCannotBecomeAThirdBarline() {
        var p = rules(true);
        p.draw(148, 52, 5, 36, 3);
        p.draw(157, 65, 3, 32, 3);
        p.draw(150, 64, 8, 5, 3);
        p.draw(150, 80, 8, 5, 3);
        for (int edge : new int[]{135, 137, 139}) {
            int end = CourtesyCancellationClosing.trailingPreview(p.labels, p.prepared, p.source,
                    W, H, List.of(25, 80, edge, 178), BOTTOM, GAP);
            assertTrue(Math.abs(end - CLOSING) <= 2);
        }
        p.draw(169, 81, 6, 5, 2);
        assertEquals(-1, CourtesyCancellationClosing.trailingPreview(p.labels, p.prepared,
                p.source, W, H, List.of(25, 80, 137, 178), BOTTOM, GAP));
    }

    private CourtesyCancellationClosing.Witness padded(Page p, int edge) {
        int w = 320, h = 300;
        byte[] labels = new byte[w * h], fixed = new byte[w * h], source = new byte[w * h];
        Arrays.fill(fixed, (byte) 255);
        Arrays.fill(source, (byte) 255);
        for (int y = 0; y < H; y++) {
            int at = (y + 84) * w + 64;
            System.arraycopy(p.labels, y * W, labels, at, W);
            System.arraycopy(p.prepared, y * W, fixed, at, W);
            System.arraycopy(p.source, y * W, source, at, W);
        }
        for (int y = 67; y < 81; y++) labels[(y + 84) * w + 64 + 144] = 3;
        return CourtesyCancellationClosing.atPaddedEnding(labels, fixed, source,
                w, h, edge + 64, BOTTOM + 84, GAP);
    }

    @Test
    public void paddedEstimateCanLandBeforeTheLeftBarlineShaft() {
        var p = page(true, 74);
        assertNotNull(padded(p, CLOSING - 16));
        assertNull(padded(p, CLOSING - 26));
        assertNull(padded(page(false, 74), CLOSING - 16));
    }

    @Test
    public void lowerStaffRuleSeparatedFromNaturalIsNotAStem() {
        var p = page(true, 74);
        p.labels[BOTTOM * W + 157] = 1;
        assertNotNull(padded(p, CLOSING));
        p.draw(157, BOTTOM - 9, 2, 18, 1);
        assertNull(padded(p, CLOSING));
    }

    @Test
    public void occupiedPaddedTailStillBlocksPreview() {
        var p = page(true, 74);
        p.draw(171, 81, 6, 5, 2);
        assertNull(padded(p, CLOSING - 16));
    }

    private boolean closes(Page p, int sign) {
        return CourtesyCancellationClosing.atClosingSign(p.prepared, p.source, W, H,
                new MeasureRegion(.10f, .36f, .10f, .825f),
                new MeasureRegion(.40f, .76f, .10f, .825f), sign, GAP);
    }

    @Test public void closingSignBeforeAPreviewNeedsBothRulesAndTheNatural() {
        assertTrue(closes(page(true, 74), 130));
        assertFalse(closes(page(true, 74), 105));
        assertFalse(closes(page(false, 74), 130));
        assertFalse(closes(rules(true), 130));
        var cut = page(true, 74);
        for (int y = 49; y < 98; y++) Arrays.fill(cut.source, y * W + 150, y * W + 168, (byte) 255);
        assertFalse(closes(cut, 130));
    }
}
