// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerForteTest {
    @Test public void lowChordOwnsTheUppercaseBoxButNotAnAdjacentForte() {
        var staff = new PlayingTechniqueDetector.Staff(40, 80, 10, 0, 1);
        var bars = List.of(new MeasureRegion(.1f, .9f, .1f, .6f));
        var low = new ScoreNoteEvent(0, .5f, -5, 0, 1, .525f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2);
        var upper = new ScoreNoteEvent(0, .505f, 1, 0, 1, .375f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2);
        var pair = List.of(low, upper);
        var box = new PlayingTechniqueDetector.Word("F", .47f, .46f, .53f, .56f);
        assertTrue(ScoreDynamicsDetector.ledgerChordInForteBox(box, staff, bars, pair, 400, 200));
        assertFalse(ScoreDynamicsDetector.ledgerChordInForteBox(box, staff, bars, List.of(low), 400, 200));
        assertFalse(ScoreDynamicsDetector.ledgerChordInForteBox(
                new PlayingTechniqueDetector.Word("F", .47f, .58f, .53f, .68f), staff, bars, pair, 400, 200));
        assertFalse(ScoreDynamicsDetector.ledgerChordInForteBox(
                new PlayingTechniqueDetector.Word("f", .47f, .46f, .53f, .56f), staff, bars, pair, 400, 200));
    }
}
