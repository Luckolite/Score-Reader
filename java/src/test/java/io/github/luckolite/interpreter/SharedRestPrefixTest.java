// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SharedRestPrefixTest {
    private static List<ScoreNoteEvent> chords(float offset, float rest, boolean close) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int hand = 0; hand < 2; hand++) {
            for (int i = 0; i < 3; i++) {
                float x = .10f + .23f * i + hand * offset;
                for (int step : new int[]{0, 4}) {
                    notes.add(new ScoreNoteEvent(0, x, step, hand, 2, .2f + .5f * hand, false,
                            0, i < 2 ? 1 : 0, 2, i < 2 ? 0 : 1)
                            .withStemDirection(-1).withFollowingRest(hand == 0 ? .5f : rest));
                }
            }
        }
        if (close) notes.add(new ScoreNoteEvent(0, .90f, 7, 0, 2, .2f, false, 0, 1, 2, 0));
        return notes;
    }

    private static boolean shared(List<ScoreNoteEvent> notes) {
        var target = notes.get(10);
        return ScoreWrittenVoiceClocks.sharedShortRestRhythm(target, notes,
                ScoreNoteTiming.rhythmGroups(ScoreNoteTiming.measureVoice(target, notes)), 4);
    }

    @Test public void bothHandsRetainTheQuarterBeforeTheLastRest() {
        var notes = chords(.005f, .5f, true);
        assertTrue(shared(notes));
        for (int i : new int[]{4, 5, 10, 11})
            assertEquals(1, ScoreNoteTiming.resolvedWrittenDurationBeats(notes.get(i), notes, 4), 0);
    }

    @Test public void conflictingRestsOrDisplacedChordsDoNotShareTheClock() {
        assertFalse(shared(chords(.005f, .25f, true)));
        assertFalse(shared(chords(.06f, .5f, true)));
        var incomplete = chords(0, .5f, true);
        incomplete.set(12, incomplete.get(12).withBeamCount(2));
        assertFalse(shared(incomplete));
    }
}
