// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public class RepeatedQuarterRestTurnsTest {
    private static final int W = 200, H = 100;

    private static List<RepeatedQuarterRestTurns.Pair> read(boolean stem, boolean sameBar, int shift) {
        byte[] raw = new byte[W * H];
        Arrays.fill(raw, (byte) 232);
        var turns = new ArrayList<RepeatedQuarterRestTurns.Turn>();
        for (int i = 0; i < 2; i++) {
            int x = 50 + i * 100;
            for (int dy = -14; dy <= 14; dy++) {
                int center = x - Integer.signum(dy) * shift;
                for (int dx = -5; dx <= 5; dx++) raw[(50 + dy) * W + center + dx] = 55;
            }
            if (stem && i == 1) for (int y = 17; y < 66; y++)
                for (int dx = 8; dx < 11; dx++) raw[y * W + x + dx] = 40;
            for (int side : new int[]{1,-1}) {
                var note = new ScoreNoteEvent(sameBar ? 0 : i, .5f - side * .04f, 4 - side,
                        1, 2, .5f + .1f * side, false, 0);
                assertTrue(RepeatedQuarterRestTurns.possible(note, 100, 20, false));
                var natural = note.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
                assertFalse(RepeatedQuarterRestTurns.possible(natural, 100, 20, false));
                assertTrue(RepeatedQuarterRestTurns.possible(natural, 100, 20, true));
                assertFalse(RepeatedQuarterRestTurns.possible(note, 320, 20, false));
                turns.add(new RepeatedQuarterRestTurns.Turn(turns.size(), note,
                        x - side * 4, 50 + side * 10, 20));
            }
        }
        return RepeatedQuarterRestTurns.find(turns, List.of(), raw.clone(), raw, W, H);
    }

    @Test public void repeatedIsolatedTurnsOwnOneQuarterEach() {
        var result = read(false, false, 3);
        assertEquals(2, result.size());
        var rest = result.get(0).rest();
        assertEquals(1, rest.staffIndex());
        assertEquals(.5f, rest.positionInMeasure(), .001f);
        assertEquals(1, rest.durationBeats(), 0);
    }

    @Test public void stemStraightColumnAndSingleMeasureDoNotProveRests() {
        assertTrue(read(true, false, 3).isEmpty());
        assertTrue(read(false, false, 0).isEmpty());
        assertTrue(read(false, true, 3).isEmpty());
    }
}
