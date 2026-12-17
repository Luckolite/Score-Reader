// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class BeamOwnershipClockTest {
    private static ScorePageInterpretation example(int count, int missing, int meter) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var quarter = new ScoreNoteEvent(0, .52f, 4, 0, 2, .2f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withBeamAndStem(0, 1, 1);
        notes.add(quarter);
        for (int i = 0; i < count; i++) {
            if (i == missing) continue;
            notes.add(new ScoreNoteEvent(0, .71f + .26f * i / (count - 1), 4 + i, 0, 2, .2f,
                    false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                    .withBeamAndStem(2, 1, 0).withTupletRatio(count, 4));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, meter, 4)));
    }

    @Test public void completeTupletEndsAtBarline() {
        for (int count : new int[]{5, 7}) {
            var score = example(count, -1, 4);
            try (var session = ScoreNoteTiming.beginTimingSession(score)) {
                for (int i = 0; i < count; i++)
                    assertEquals(3.0 + (double) i / count,
                            ScoreNoteTiming.beatInMeasure(score.notes().get(i + 1), score.notes(), 4), 1e-7);
            }
        }
    }

    @Test public void noAnchorForIncompleteOrWrongMeter() {
        assertTrue(RepeatedBeamedTriplets.terminalTuplets(example(7, 2, 4)).isEmpty());
        assertTrue(RepeatedBeamedTriplets.terminalTuplets(example(5, -1, 3)).isEmpty());
    }

    @Test public void hooksRequireShaftAndContinuousThirdRail() {
        byte[] ink = new byte[160 * 160];
        Arrays.fill(ink, (byte) 255);
        for (int y : new int[]{80, 100})
            for (int r = y - 6; r <= y + 6; r++) Arrays.fill(ink, r * 160 + 83, r * 160 + 99, (byte) 0);
        for (int y = 48; y < 121; y++) ink[y * 160 + 100] = 0;
        assertFalse(ContinuousBeamInk.hooks(ink, 160, 160, 90, 80, 20, 90, 100, 110, 40));
        Arrays.fill(ink, 120 * 160 + 20, 120 * 160 + 101, (byte) 0);
        assertTrue(ContinuousBeamInk.hooks(ink, 160, 160, 90, 80, 20, 90, 100, 110, 40));
        assertFalse(ContinuousBeamInk.hooks(ink, 160, 160, 90, 80, 20, 90, 100, 140, 40));
    }
}
