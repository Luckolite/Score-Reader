// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class UnruledMarginStrokeTest {
    private static final int W = 480, H = 150, BAR = 340, EDGE = 440;
    private final byte[] gray = new byte[W * H], labels = new byte[W * H];
    private final int[] printed = new int[W], rows = {50, 60, 70, 80, 90};

    public UnruledMarginStrokeTest() {
        Arrays.fill(gray, (byte) 240);
        Arrays.fill(printed, 20, BAR, 5);
        for (int y = 1; y < H; y++) gray[y * W + EDGE] = 105;
    }

    private boolean detached() {
        return OmrMeasurePostProcessor.unruledMarginStroke(
                labels, gray, W, H, printed, rows, 10, 0, BAR - 6, BAR, EDGE);
    }

    @Test public void continuousMarginFoldPastTerminalDivider() {
        assertTrue(detached());
    }

    @Test public void fadedFinalMeasureOrSingleVisibleHeadSurvives() {
        printed[BAR + 31] = 3;
        assertFalse(detached());
        printed[BAR + 31] = 0;
        labels[67 * W + BAR + 32] = OmrMeasurePostProcessor.NOTEHEAD;
        assertFalse(detached());
    }

    @Test public void semanticStaffOrUnprovedEarlierEndPreservesLastBar() {
        labels[70 * W + BAR + 44] = OmrMeasurePostProcessor.STAFF;
        assertFalse(detached());
        labels[70 * W + BAR + 44] = 0;
        Arrays.fill(printed, 0);
        assertFalse(detached());
    }

    @Test public void isolatedOrOneSidedBarlineIsNotPaper() {
        for (int y = 0; y < 49; y++) gray[y * W + EDGE] = (byte) 240;
        assertFalse(detached());
        for (int y = 91; y < H; y++) gray[y * W + EDGE] = (byte) 240;
        assertFalse(detached());
    }
}
