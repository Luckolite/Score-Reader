// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class OpenChordHeadsTest {
    private static final int W = 400, H = 200;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS =
            List.of(new PlayingTechniqueDetector.Staff(30, 110, 20, 0, 1));

    @Test public void independentlyHollowHeadsOnOneShaftShareHalfNoteDuration() {
        var input = page();
        byte[] raw = raster(true, true);
        var result = OpenChordHeads.apply(input, raw.clone(), raw, W, H, STAFFS);
        assertEquals(List.of(2.0f, 2.0f, 2.0f), result.notes().stream()
                .map(ScoreNoteEvent::unbeamedDurationBeats).toList());
        assertEquals(List.of(1, 1, 1), result.notes().stream().map(ScoreNoteEvent::stemDirection).toList());
    }

    @Test public void filledHeadOrMissingShaftCannotAuthorizeRepair() {
        var input = page();
        byte[] raw = raster(true, true), filled = raster(true, false), missing = raster(false, true);
        assertSame(input, OpenChordHeads.apply(input, filled, raw, W, H, STAFFS));
        assertSame(input, OpenChordHeads.apply(input, missing, missing.clone(), W, H, STAFFS));
    }

    private static ScorePageInterpretation page() {
        var notes = List.of(note(50, 6, 2, 1), note(70, 4, 1, 1), note(90, 2, 4, 0));
        return new ScorePageInterpretation(List.of(new MeasureRegion(.05f, .95f, .1f, .8f)), notes);
    }

    private static ScoreNoteEvent note(int y, int step, float duration, int stem) {
        return new ScoreNoteEvent(0, .5f, step, 0, 1, y/(float)H, false, 0, 0, 0, duration)
                .withStemDirection(stem);
    }

    private static byte[] raster(boolean shaft, boolean hollow) {
        byte[] gray = new byte[W*H];
        Arrays.fill(gray, (byte)255);
        for (int y : new int[]{50, 70, 90}) {
            for (int dy = -7; dy <= 7; dy++) {
                for (int dx = -12; dx <= 12; dx++) {
                    double radius = dx*dx/144.0 + dy*dy/49.0;
                    if (radius <= 1 && (radius >= .48 || (y == 70 && !hollow)))
                        gray[(y + dy)*W + 200 + dx] = 0;
                }
            }
        }
        if (shaft) for (int y = 20; y <= 91; y++) gray[y*W + 210] = 0;
        return gray;
    }
}


