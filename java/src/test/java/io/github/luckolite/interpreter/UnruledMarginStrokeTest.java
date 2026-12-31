// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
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

    private int cap(byte[] raw) {
        return OmrMeasurePostProcessor.unlistedClosing(gray, raw, W, H, printed, rows, 10, 0, BAR + 5, 201, EDGE);
    }

    @Test public void unlistedClosingNeedsBothPrintedStrokesAndNoContinuation() {
        for (int row : rows) Arrays.fill(gray, row * W + 20, row * W + BAR, (byte) 38);
        byte[] open = gray.clone();
        for (int y = rows[0]; y <= rows[4]; y++) gray[y * W + BAR] = 25;
        byte[] raw = gray.clone();
        assertTrue(Math.abs(cap(raw) - BAR) <= 2);
        assertEquals(-1, cap(open));
        assertEquals(-1, cap(gray));
        for (int row : rows) Arrays.fill(raw, row * W + BAR + 1, row * W + EDGE, (byte) 55);
        assertEquals(-1, cap(raw));
        Arrays.fill(printed, BAR + 1, EDGE, 4);
        assertEquals(-1, cap(gray.clone()));
    }

    @Test public void paleRuledContinuationOnEitherRasterDefeatsTheMarginCut() {
        for (int row : rows) Arrays.fill(gray, row * W + 20, row * W + BAR, (byte) 38);
        for (int y = rows[0]; y <= rows[4]; y++) gray[y * W + BAR] = 25;
        byte[] raw = gray.clone();
        for (int row : rows) Arrays.fill(raw, row * W + BAR + 1, row * W + EDGE, (byte) 221);
        assertEquals(-1, cap(raw));
        raw = gray.clone();
        for (int row : rows) Arrays.fill(gray, row * W + BAR + 1, row * W + EDGE, (byte) 221);
        assertEquals(-1, cap(raw));
    }
}
