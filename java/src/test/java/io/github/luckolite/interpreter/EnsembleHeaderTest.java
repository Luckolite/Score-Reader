// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleHeaderTest {
    @Test public void requireBothOpenDigits() {
        byte[] ink = new byte[60 * 100];
        Arrays.fill(ink, (byte) 255);
        for (int y = 10; y < 90; y++)
            Arrays.fill(ink, y * 60 + 29, y * 60 + 33, (byte) 0);
        assertFalse(OmrMeasurePostProcessor.stackedOpenFours(ink, 60, 100, 30, 10, 20));
        for (int half = 0; half < 2; half++) {
            for (int y = 10 + half * 40; y < 50 + half * 40; y++) {
                int x = y % 40 < 10 ? 34 : 24;
                Arrays.fill(ink, y * 60 + x, y * 60 + x + 6, (byte) 0);
            }
            assertEquals(half == 1, OmrMeasurePostProcessor.stackedOpenFours(ink, 60, 100, 30, 10, 20));
        }
        assertFalse(OmrMeasurePostProcessor.stackedOpenFours(ink, 60, 100, 30, 21, 20));
    }

    @Test public void clefCutNeedsInkOnBothSidesAndNoAttackOrPrintedBar() {
        byte[] labels = new byte[120 * 100];
        for (int y = 20; y < 60; y++)
            Arrays.fill(labels, y * 120 + 24, y * 120 + 49, (byte) 3);
        assertFalse(header(labels));
        for (int y = 20; y < 60; y++)
            Arrays.fill(labels, y * 120 + 51, y * 120 + 65, (byte) 3);
        assertTrue(header(labels));
        labels[32 * 120 + 61] = 2;
        assertFalse(header(labels));
        labels[32 * 120 + 61] = 3;
        for (int y = 20; y <= 60; y++) labels[y * 120 + 45] = 1;
        assertFalse(header(labels));
    }

    private static boolean header(byte[] labels) {
        return OmrMeasurePostProcessor.headerAcrossCut(labels, 120, 100, 12, 45, 20, 60, 10);
    }

    // A clef covers much of the first space on the left. Both staffs print
    // the same meter, but only one grid has a divider at its vertical stroke.
    private static final int W = 720, H = 300, G = 14, X = 50, UPPER = 54, LOWER = 182;

    private static boolean grouped(boolean extraAbove, boolean connector, boolean sourceConnector,
            boolean rawMeter, int nextCut, byte competing) throws Exception {
        byte[] ink = new byte[W * H], labels = new byte[ink.length];
        Arrays.fill(ink, (byte) 255);
        for (int top : new int[] {UPPER, LOWER}) {
            for (int i = 0; i < 5; i++) {
                int at = (top + i * G) * W;
                Arrays.fill(ink, at + X, at + 650, (byte) 0);
                Arrays.fill(labels, at + X, at + 650, OmrMeasurePostProcessor.STAFF);
            }
            for (int y = top; y <= top + 4 * G; y++) {
                int at = y * W;
                Arrays.fill(ink, at + X + 8, at + X + 17, (byte) 0);
                Arrays.fill(labels, at + X + 8, at + X + 17, OmrMeasurePostProcessor.CLEF_OR_KEY);
                int digit = (y - top) % (2 * G) < G ? 144 : 153;
                Arrays.fill(ink, at + digit, at + digit + 6, (byte) 0);
                Arrays.fill(labels, at + digit, at + digit + 6, OmrMeasurePostProcessor.SYMBOL);
                ink[at + 150] = 0;
            }
        }
        if (competing != 0) labels[(LOWER + G) * W + 150] = competing;
        var source = ink.clone();
        for (int y = UPPER; y <= LOWER + 4 * G; y++) {
            if (connector) ink[y * W + X] = 0;
            if (sourceConnector) source[y * W + X] = 0;
        }
        if (!rawMeter)
            for (int y = LOWER; y <= LOWER + 4 * G; y++)
                Arrays.fill(source, y * W + 136, y * W + 165, (byte) 255);
        var regular = java.util.List.of(60, 300, 470, 650);
        var extra = java.util.List.of(60, 150, nextCut, 470, 650);
        var upper = new OmrMeasurePostProcessor.StaffRun(UPPER, UPPER + 4 * G, G, 60, 650,
                extraAbove ? extra : regular, 0);
        var lower = new OmrMeasurePostProcessor.StaffRun(LOWER, LOWER + 4 * G, G, 60, 650,
                extraAbove ? regular : extra, 0);
        var connect = OmrMeasurePostProcessor.class.getDeclaredMethod("connectedByVerticalRule",
                byte[].class, int.class, int.class, OmrMeasurePostProcessor.SystemRun.class,
                OmrMeasurePostProcessor.StaffRun.class, float.class, boolean.class, byte[].class, byte[].class);
        connect.setAccessible(true);
        return (boolean) connect.invoke(null, ink, W, H, new OmrMeasurePostProcessor.SystemRun(upper),
                lower, (float) G, false, labels, source);
    }

    @Test public void oneMeterCutDoesNotHideTheOpeningConnector() throws Exception {
        assertTrue(grouped(false, true, true, true, 300, (byte) 0));
        assertTrue(grouped(true, true, true, true, 300, (byte) 0));
    }

    @Test public void meterCannotSupplyAnAbsentConnectorOrOverrideCompetingCuts() throws Exception {
        assertFalse(grouped(false, false, true, true, 300, (byte) 0));
        assertFalse(grouped(false, true, false, true, 300, (byte) 0));
        assertFalse(grouped(false, true, true, false, 300, (byte) 0));
        assertFalse(grouped(false, true, true, true, 335, (byte) 0));
        assertFalse(grouped(false, true, true, true, 300, OmrMeasurePostProcessor.NOTEHEAD));
        assertFalse(grouped(false, true, true, true, 300, OmrMeasurePostProcessor.STEM_OR_REST));
    }
}
