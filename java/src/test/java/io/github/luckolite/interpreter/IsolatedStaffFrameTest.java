// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class IsolatedStaffFrameTest {
    private static final int W = 1500, H = 240;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H];
    private static final List<Integer> BARS = List.of(75, 465, 837, 1180, 1440);

    private void ruled(int count, float tilt) {
        Arrays.fill(gray, (byte) 244);
        for (int x = 75; x <= 1440; x++) {
            int top = 80 + Math.round((x - W * .5f) * tilt);
            for (int i = 0; i < count; i++) gray[(top + 20 * i) * W + x] = 29;
            if (BARS.contains(x))
                for (int y = top; y <= top + 80; y++) gray[y * W + x] = 29;
        }
    }

    @Test public void slopingRulesRecoverWithoutSemanticLabels() {
        ruled(5, -.008f);
        var frame = IsolatedStaffFrame.find(labels, gray, W, H);
        assertNotNull(frame);
        assertEquals(BARS, frame.dividers());
        assertTrue(frame.enclosed(W));
        assertEquals(20, frame.gap(), .5f);
        assertEquals(-.008f, frame.slope(), .002f);
        var measures = OmrMeasurePostProcessor.process(labels, gray, W, H);
        assertEquals(4, measures.size());
        assertEquals(1, OmrScoreInterpreter.techniqueStaffs(labels, gray, W, H, measures).size());
    }

    @Test public void rejectFullHeightStemsWithAndWithoutLabels() {
        ruled(5, 0);
        for (int x : new int[] {310, 678, 1010}) {
            for (int y = 80; y <= 160; y++) gray[y * W + x] = 29;
        }
        for (int y = 152; y <= 168; y++) {
            Arrays.fill(labels, y * W + 298, y * W + 310, OmrMeasurePostProcessor.NOTEHEAD);
            Arrays.fill(gray, y * W + 655, y * W + 678, (byte) 28);
        }
        for (int y = 56; y < 184; y++) gray[y * W + 1010] = 29;
        assertEquals(BARS, IsolatedStaffFrame.find(labels, gray, W, H).dividers());
    }

    @Test public void sourceAndDecodedSeparatorsMustAgree() {
        ruled(5, .008f);
        var bars = OmrMeasurePostProcessor.process(labels, gray, W, H);
        assertTrue(IsolatedStaffFrame.confirmsRow(bars, gray, W, H));
        var displaced = new java.util.ArrayList<>(bars);
        displaced.set(0, new MeasureRegion(.05f, .20f, .2f, .75f));
        assertFalse(IsolatedStaffFrame.confirmsRow(displaced, gray, W, H));
        displaced.set(0, new MeasureRegion(.05f, .31f, .05f, .15f));
        assertFalse(IsolatedStaffFrame.confirmsRow(displaced, gray, W, H));
        assertFalse(IsolatedStaffFrame.confirmsRow(bars.subList(0, 3), gray, W, H));
        Arrays.fill(gray, (byte) 150);
        assertFalse(IsolatedStaffFrame.confirmsRow(bars, gray, W, H));
    }
    @Test public void openSlopingRowHasIndependentInteriorRulesAndStaffExtent() {
        Arrays.fill(gray, (byte) 244);
        List<Integer> dividers = List.of(345, 540, 745, 940, 1150, 1440);
        for (int x = 65; x <= 1440; x++) {
            int top = 80 + Math.round((x - W * .5f) * .022f);
            for (int i = 0; i < 5; i++) gray[(top + 20 * i) * W + x] = 30;
            if (dividers.contains(x))
                for (int y = top; y <= top + 80; y++) gray[y * W + x] = 30;
        }
        var frame = IsolatedStaffFrame.find(labels, gray, W, H);
        assertNotNull(frame);
        assertFalse(frame.enclosed(W));
        var recovered = IsolatedStaffFrame.recoverOpenRow(frame, labels, gray, W, H);
        assertTrue(recovered.enclosed(W));
        assertEquals(dividers, recovered.dividers().subList(1, recovered.dividers().size()));
        var bars = OmrMeasurePostProcessor.process(labels, gray, W, H);
        assertEquals(6, bars.size());
        assertTrue(IsolatedStaffFrame.confirmsRow(bars, gray, W, H));
        Arrays.fill(gray, (byte) 150);
        assertFalse(IsolatedStaffFrame.confirmsRow(bars, gray, W, H));
    }

    @Test public void requireFiveRulesAndSingleRowAspect() {
        ruled(4, 0);
        assertNull(IsolatedStaffFrame.find(labels, gray, W, H));
        assertNull(IsolatedStaffFrame.find(new byte[W * H * 2], new byte[W * H * 2], W, H * 2));
        assertNull(IsolatedStaffFrame.find(labels, null, W, H));
    }
}
