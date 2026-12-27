// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.List;
import org.junit.Test;

public class SpacedPartsTest {
    private static final List<Integer> BASS = List.of(94, 315, 622, 912);

    @Test public void onlyAccompanimentCanLoseOneBoundary() {
        var row = List.of(91, 630, 904);
        assertTrue(OmrMeasurePostProcessor.sameInterior(row, BASS, 12, 1));
        assertFalse(OmrMeasurePostProcessor.sameInterior(row, BASS, 12, 0));
        assertFalse(OmrMeasurePostProcessor.sameInterior(List.of(91, 904), BASS, 12, 1));
    }

    @Test public void distinctVoiceBreaksNeedTheirOwnSystem() {
        assertTrue(OmrMeasurePostProcessor.sameInterior(List.of(90, 327, 606, 922), BASS, 11, 0));
        assertFalse(OmrMeasurePostProcessor.sameInterior(List.of(90, 327, 530, 922), BASS, 11, 0));
        assertFalse(OmrMeasurePostProcessor.sameInterior(List.of(90, 327, 456, 618, 922), BASS, 11, 0));
    }

    @Test public void compareIntegerBarPositionsAtNearestPixelTolerance() {
        var row = List.of(91, 342, 622, 913);
        assertTrue(OmrMeasurePostProcessor.sameInterior(row, BASS, 12.25f, 0));
        assertFalse(OmrMeasurePostProcessor.sameInterior(row, BASS, 12, 0));
        assertFalse(OmrMeasurePostProcessor.sameInterior(
                List.of(91, 343, 622, 913), BASS, 12.25f, 0));
    }
}
