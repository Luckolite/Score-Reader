// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class DottedBassPulseTest {
    private static ScoreNoteEvent note(float x, int stem, int beams, float value) {
        return new ScoreNoteEvent(0, x, stem > 0 ? 3 : -3, 1, 2, .6f, false, 1, beams,
                0, value, 1, 0, 0, ScoreNoteEvent.CLEF_BASS, false, 0, false,
                0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private final ScoreNoteEvent target = note(.55f, 1, 1, 0);
    private final ScoreNoteEvent quarter = note(.08f, 1, 0, 1);
    private final ScoreNoteEvent held = note(.08f, -1, 0, 2);

    private static byte[] raster(boolean flag) {
        byte[] image = new byte[200 * 200];
        Arrays.fill(image, (byte) 255);
        for (int y = 52; y < 120; y++)
            Arrays.fill(image, y * 200 + 110, y * 200 + 114, (byte) 0);
        for (int y = 51; y < 57; y++)
            Arrays.fill(image, y * 200 + 89, y * 200 + 111, (byte) 0);
        if (flag) for (int y = 53; y < 65; y++)
            Arrays.fill(image, y * 200 + 111, y * 200 + 130, (byte) 0);
        return image;
    }

    private boolean repair(byte[] gray, byte[] raw, ScoreNoteEvent... notes) {
        return OmrScoreInterpreter.dottedBassPulse(
                List.of(notes), target, gray, raw, 200, 200, 100, 120, 20);
    }

    @Test public void leftCurveAndOpposedPulseDoNotCreateAnEighth() {
        assertTrue(repair(raster(false), raster(false), quarter, held, target));
        assertTrue(repair(raster(false), raster(false), quarter, target,
                note(.08f, -1, 0, 1), note(.55f, -1, 0, 1)));
    }

    @Test public void protectFlagsOnEitherRasterAndIncompleteOrOffsetVoices() {
        assertFalse(repair(raster(true), raster(false), quarter, held, target));
        assertFalse(repair(raster(false), raster(true), quarter, held, target));
        assertFalse(repair(raster(false), raster(false), quarter, target));
        assertFalse(repair(raster(false), raster(false), quarter, note(.16f, -1, 0, 2), target));
        assertFalse(repair(raster(false), raster(false), quarter, note(.08f, -1, 0, 1), target));
        assertFalse(repair(raster(false), raster(false), quarter, held, target, note(.35f, 1, 1, 0)));
    }
}
