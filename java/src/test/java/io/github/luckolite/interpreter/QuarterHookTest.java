// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class QuarterHookTest {
    @Test public void aSmallFalseHeadNeedsTwoLobesAndAnOpenHook() {
        byte[] ink = new byte[100*100], labels = new byte[ink.length];
        Arrays.fill(ink, (byte) 255);
        var a = new EnsembleRestInk.Raster(ink, 100, 100);
        for (int y = 40; y < 65; y++) {
            int r = y < 46 || y > 52 ? 4 : 1;
            Arrays.fill(labels, y*100+50-r, y*100+51+r, OmrMeasurePostProcessor.STEM_OR_REST);
        }
        for (int y = 59; y < 63; y++) Arrays.fill(labels, y*100+47, y*100+53, OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(a.quarterHook(labels, 50, 60, 12));
        for (int y = 57; y <= 59; y++) ink[y*100+46] = ink[y*100+56] = 0;
        assertTrue(a.quarterHook(labels, 50, 60, 12));
        for (int y = 57; y <= 59; y++) ink[y*100+50] = 0;
        assertFalse(a.quarterHook(labels, 50, 60, 12));
    }
}
