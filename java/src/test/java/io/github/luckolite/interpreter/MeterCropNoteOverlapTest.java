// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.List;
import org.junit.Test;

public class MeterCropNoteOverlapTest {
    private boolean overlaps(float y) {
        var crop = new MeterChangeDetector.Crop(150, 90, 180, 162, 94, 16);
        var region = new MeasureRegion(.25f, .75f, .1f, .9f);
        var note = new ScoreNoteEvent(0, .32f, 8, 0, 1, y / 256, false, 0, 0);
        return MeterSignatureGeometry.overlapsRecognizedNote(
                crop, 400, 256, 0, List.of(region), List.of(note));
    }

    @Test public void headOverlappingEitherEdgeCanOwnTheStemInside() {
        assertTrue(overlaps(85));
        assertTrue(overlaps(167));
    }

    @Test public void detachedHeadDoesNotInvalidateTheSign() {
        assertFalse(overlaps(78));
        assertFalse(overlaps(174));
    }
}
