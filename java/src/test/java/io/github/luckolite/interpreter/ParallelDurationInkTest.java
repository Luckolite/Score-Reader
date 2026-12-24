// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ParallelDurationInkTest {
    @Test public void stemNeedsAnEmptyFlagSideBetweenRules() {
        var ink = new byte[160*160];
        Arrays.fill(ink, (byte) 255);
        for (int y = 40; y <= 104; y += 16) Arrays.fill(ink, y*160, y*160+160, (byte) 0);
        assertFalse(EnsembleBeamThickness.bareStem(ink,160,160,80,40,16));
        for (int y = 40; y <= 95; y++) ink[160*y+72] = 0;
        assertTrue(EnsembleBeamThickness.bareStem(ink,160,160,80,40,16));
        for (int y = 74; y <= 85; y++) ink[160*y+86] = 0;
        assertFalse(EnsembleBeamThickness.bareStem(ink,160,160,80,40,16));
    }

    @Test public void raisedDotNeedsMoreThanSpeckAndLessThanARule() {
        var ink = new byte[160*160];
        Arrays.fill(ink, (byte) 255);
        ink[160*72+100] = 0;
        assertFalse(EnsembleBeamThickness.raisedDot(ink,160,160,80,80,16));
        for (int y = 70; y <= 74; y++) Arrays.fill(ink, y*160+98, y*160+103, (byte) 0);
        assertTrue(EnsembleBeamThickness.raisedDot(ink,160,160,80,80,16));
        Arrays.fill(ink, 160*72, 160*73, (byte) 0);
        assertFalse(EnsembleBeamThickness.raisedDot(ink,160,160,80,80,16));
    }
}
