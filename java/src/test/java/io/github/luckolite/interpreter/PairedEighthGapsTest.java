// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PairedEighthGapsTest {
    @Test public void sharedRestsDoNotExtendTheShortVoiceToItsDottedNeighbour() {
        var row = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 4; i++) for (int hand = 0; hand < 2; hand++) {
            for (int step : new int[]{1, 4}) {
                boolean held = i == 0 && step == 4;
                var n = new ScoreNoteEvent(0, new float[]{.1f, .38f, .55f, .86f}[i], step, hand,
                        2, hand == 0 ? .3f : .7f, false, held ? 1 : 0,
                        i == 0 ? 0 : 1, 2, i == 0 ? 1 : 0).withStemDirection(held ? 1 : -1);
                row.add(i == 2 ? n.withFollowingRest(.5f) : n);
            }
        }
        var top = new ScoreRestEvent(0, .71f, .3f, .1f, 0, 2, .5);
        var bottom = new ScoreRestEvent(0, .72f, .7f, .1f, 1, 2, .5);
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        RestClosedPulses.separatedChords(row, List.of(top, bottom), 3, out);
        assertEquals(row.size(), out.size());
        assertEquals(1, out.get(row.get(0)).duration(), 0);
        assertEquals(1.5, out.get(row.get(1)).duration(), 0);
        assertEquals(1, out.get(row.get(4)).onset(), 0);
        assertEquals(2.5, out.get(row.get(12)).onset(), 0);
        out.clear();
        RestClosedPulses.separatedChords(row, List.of(top, top), 3, out);
        assertTrue(out.isEmpty());
        RestClosedPulses.separatedChords(row, List.of(top, bottom), 4, out);
        assertTrue(out.isEmpty());
    }
}
