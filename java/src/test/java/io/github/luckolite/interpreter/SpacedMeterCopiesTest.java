// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SpacedMeterCopiesTest {
    private static MeterChangeDetector.Crop crop(int x, int y, float gap) {
        return new MeterChangeDetector.Crop(x, y-3, x+32, y+72, y, gap);
    }

    @Test public void onlyLegibleAlignedPairsExtendAcrossWideBraces() {
        var top = crop(100, 100, 16);
        var pair = List.of(top, crop(102, 312, 16));
        assertTrue(MeterChangeDetector.alignedSixEight(pair, true));
        assertFalse(MeterChangeDetector.alignedSixEight(pair, false));
        assertFalse(MeterChangeDetector.alignedSixEight(List.of(top, top), true));
        assertFalse(MeterChangeDetector.alignedSixEight(List.of(top, crop(109,312,16)), true));
        assertFalse(MeterChangeDetector.alignedSixEight(List.of(top, crop(101,312,19)), true));
        assertFalse(MeterChangeDetector.alignedSixEight(List.of(top, crop(101,380,16)), true));
        assertTrue(MeterChangeDetector.alignedSixEight(List.of(top, crop(101,260,16)), false));
    }

    @Test public void conflictingTripleNeedsTwoLegibleCompoundCopies() {
        var top = crop(100, 100, 16);
        var bottom = crop(102, 260, 16);
        var pair = List.of(top, bottom);
        assertTrue(MeterChangeDetector.acceptsSixEight(pair, List.of(), false));
        assertFalse(MeterChangeDetector.acceptsSixEight(pair, List.of(), true));
        assertFalse(MeterChangeDetector.acceptsSixEight(pair, List.of(top), true));
        assertFalse(MeterChangeDetector.acceptsSixEight(pair, List.of(top, top), true));
        assertFalse(MeterChangeDetector.acceptsSixEight(List.of(), List.of(top, crop(118,260,16)), true));
        assertTrue(MeterChangeDetector.acceptsSixEight(List.of(), pair, true));
    }
}
