// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class RepeatedCurvedEighthRestsTest {
    private static final int WIDTH = 420;
    private static final int HEIGHT = 400;
    private static final List<PlayingTechniqueDetector.Staff> ROWS = List.of(
            new PlayingTechniqueDetector.Staff(56, 104, 12, 0, 3),
            new PlayingTechniqueDetector.Staff(168, 216, 12, 1, 3),
            new PlayingTechniqueDetector.Staff(280, 328, 12, 2, 3));

    private static ScorePageInterpretation score() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++) {
            for (var row : ROWS) {
                for (float x : new float[] {.18f, .47f, .85f}) {
                    notes.add(new ScoreNoteEvent(bar, x, 4, row.index(), row.count(),
                            (row.bottom() - 24) / HEIGHT, false).withBeamAndStem(1, 1, 0));
                }
            }
        }
        return new ScorePageInterpretation(List.of(
                new MeasureRegion(0, .5f, .06f, .9f), new MeasureRegion(.5f, 1, .06f, .9f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
    }

    private static byte[] image(boolean repeated, boolean curved) {
        byte[] pixels = new byte[WIDTH * HEIGHT];
        Arrays.fill(pixels, (byte) 255);
        for (int bar = 0; bar < (repeated ? 2 : 1); bar++) {
            int x = bar * (WIDTH / 2) + 145;
            for (int y : new int[] {76, 188}) {
                for (int v = y; v < y + 3; v++)
                    Arrays.fill(pixels, v * WIDTH + x - 20, v * WIDTH + x + 1, (byte) 0);
                for (int depth = 0; depth <= 38; depth++) {
                    int dx = !curved ? 0 : depth < 8 ? depth / 2 : 4 - (depth - 8) / 2;
                    for (int u = x + dx - 1; u <= x + dx + 1; u++)
                        pixels[(y + depth) * WIDTH + u] = 0;
                }
            }
        }
        return pixels;
    }

    @Test public void readsTheRepeatedCurveInBothResolvedStaffs() {
        var original = score();
        var changed = RepeatedCurvedEighthRests.apply(original, null, image(true, true), image(true, true),
                WIDTH, HEIGHT, ROWS);
        assertEquals(original.notes(), changed.notes());
        assertEquals(List.of(0, 0, 1, 1), changed.rests().stream().map(ScoreRestEvent::measureIndex).toList());
        assertEquals(List.of(0, 1, 0, 1), changed.rests().stream().map(ScoreRestEvent::staffIndex).toList());
        assertEquals(4, changed.rests().stream().filter(r -> r.durationBeats() == .5).count());
    }

    @Test public void rejectsStraightStemsAndMissingOrIsolatedEvidence() {
        var original = score();
        assertSame(original, RepeatedCurvedEighthRests.apply(original, null, image(true, false), image(true, false),
                WIDTH, HEIGHT, ROWS));
        assertSame(original, RepeatedCurvedEighthRests.apply(original, null, image(true, true), image(false, true),
                WIDTH, HEIGHT, ROWS));
    }
}
