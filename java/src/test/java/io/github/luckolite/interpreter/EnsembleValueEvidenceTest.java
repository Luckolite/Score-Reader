// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleValueEvidenceTest {
    private static ScoreNoteEvent note(int staff, float position, int beams) {
        return new ScoreNoteEvent(0, position, 3, staff, 4, .2f + staff * .2f,
                false, 0, beams, 0, beams == 0 ? 1 : 0).withStemDirection(1);
    }

    @Test public void fiveAdjacentPulsesMustComeFromOnePart() {
        var lead = note(0, .10f, 0);
        var line = new ArrayList<ScoreNoteEvent>();
        line.add(lead);
        line.add(note(0, .46f, 1));
        for (int i = 0; i < 4; i++) line.add(note(3, .10f + .12f * i, 1));
        line.add(note(1, .58f, 1));
        assertFalse(DottedOpenChordInk.threeIntervals(line, lead, 300, 16));
        line.add(note(3, .58f, 1));
        assertTrue(DottedOpenChordInk.threeIntervals(line, lead, 300, 16));
        line.add(note(0, .32f, 1));
        assertFalse(DottedOpenChordInk.threeIntervals(line, lead, 300, 16));
    }

    @Test public void clippedQuarterRequiresBothTurnsAndANarrowWaist() {
        assertTrue(EnsembleRestShapes.clippedQuarter(new int[]{30, 49, 20, 43, 44, 14}, 200, 13));
        assertFalse(EnsembleRestShapes.clippedQuarter(new int[]{30, 49, 39, 31, 37, 14}, 200, 13));
        assertFalse(EnsembleRestShapes.clippedQuarter(new int[]{30, 49, 20, 43, 44, 14}, 200, 20));
    }
}
