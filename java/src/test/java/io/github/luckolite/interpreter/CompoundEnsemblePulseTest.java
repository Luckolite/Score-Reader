// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CompoundEnsemblePulseTest {
    private static int placed(boolean rest, int anchors, int missing) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var silence = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < 8; i++) {
            float x = .04f + .25f * (i / 2) + .15f * (i % 2);
            int beams = i % 2 == 1 && i < 8 - missing * 2 ? 1 : 0;
            notes.add(new ScoreNoteEvent(0, x, i, 0, 3, .2f, false, 0, beams,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 1 ? 0 : 1).withStemDirection(1));
            if (i % 2 == 0 && i / 2 < anchors)
                for (int staff = 1; staff <= 2; staff++)
                    silence.add(new ScoreRestEvent(0, x, .3f * staff, .1f, staff, 3, 1.5));
        }
        if (rest) silence.add(new ScoreRestEvent(0, .7f, .2f, .1f, 0, 3, .5));
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        EnsemblePhrasePulse.compound(notes, silence, 4, out);
        if (!out.isEmpty())
            assertEquals(new GrandStaffPulseClock.Placement(5.5, .5, 6), out.get(notes.get(7)));
        return out.size();
    }

    @Test public void alignedPeersSupportOneLostFlag() {
        assertEquals(8, placed(false, 2, 1));
    }

    @Test public void requireRepeatedAnchorsAndUninterruptedLine() {
        assertEquals(0, placed(true, 2, 1));
        assertEquals(0, placed(false, 1, 1));
        assertEquals(0, placed(false, 2, 2));
    }
}
