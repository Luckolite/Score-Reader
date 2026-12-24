// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class PairedCompoundCountTest {
    private static List<ScoreNoteEvent> score(int count) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < 2; m++) {
            for (int hand = 0; hand < 2; hand++) {
                for (int i = 0; i < count; i++) {
                    float x = (i + .5f) / count;
                    for (int step : new int[]{2, 4})
                        notes.add(new ScoreNoteEvent(m, x, step, hand, 2, .25f + hand * .4f, false,
                                0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0));
                }
            }
        }
        return notes;
    }

    @Test public void countOneAttackPerChordAcrossBothStaves() {
        assertEquals(9, PairedStaffHeader.compoundCount(score(9), List.of()));
        assertEquals(6, PairedStaffHeader.compoundCount(score(6), List.of()));
        assertEquals(0, PairedStaffHeader.compoundCount(score(8), List.of()));
    }

    @Test public void requireCompleteAgreementIncludingLiteralRests() {
        var notes = score(9);
        notes.subList(0, 2).clear();
        assertEquals(0, PairedStaffHeader.compoundCount(notes, List.of()));
        var rest = new ScoreRestEvent(0, .05f, .25f, .05f, 0, 2, .5);
        assertEquals(9, PairedStaffHeader.compoundCount(notes, List.of(rest)));
        notes.add(0, new ScoreNoteEvent(0, notes.get(0).positionInMeasure(), 7, 0, 2, .25f,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1));
        assertEquals(0, PairedStaffHeader.compoundCount(notes, List.of(rest)));
    }

    private static List<ScoreNoteEvent> divided(int first, int second) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++) {
            int beats = bar == 0 ? first : second;
            for (int i = 0; i < beats; i++)
                for (int stem : new int[]{-1, 1})
                    notes.add(new ScoreNoteEvent(bar, (i + .5f) / beats, 3 + stem, bar, 2,
                            .25f + bar * .4f, false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                            .withStemDirection(stem));
        }
        return notes;
    }

    @Test public void requireIndependentLinesAndAgreeingBars() {
        assertEquals(9, PairedStaffHeader.dividedCount(divided(9, 9), List.of()));
        assertEquals(6, PairedStaffHeader.dividedCount(divided(6, 6), List.of()));
        assertEquals(0, PairedStaffHeader.dividedCount(divided(6, 9), List.of()));
        assertEquals(0, PairedStaffHeader.dividedCount(score(9), List.of()));
    }

    @Test public void allowRestsToCompleteBothVoices() {
        var notes = divided(9, 9);
        notes.subList(0, 2).clear();
        assertEquals(0, PairedStaffHeader.dividedCount(notes, List.of()));
        var rest = new ScoreRestEvent(0, .05f, .25f, .05f, 0, 2, 1);
        assertEquals(9, PairedStaffHeader.dividedCount(notes, List.of(rest)));
    }

    @Test public void chordMembersCannotManufactureACompoundMeter() {
        var chords = new ArrayList<ScoreNoteEvent>();
        for (var n : divided(3, 3)) {
            chords.add(n);
            chords.add(n.withStaffStep(n.staffStep() + 4 * n.stemDirection()));
        }
        assertEquals(0, PairedStaffHeader.dividedCount(chords, List.of()));
        chords.clear();
        for (var n : divided(9, 9)) {
            chords.add(n);
            chords.add(n.withStaffStep(n.staffStep() + 4 * n.stemDirection()));
        }
        assertEquals(9, PairedStaffHeader.dividedCount(chords, List.of()));
    }

    @Test public void stemReversalInOneMelodyIsNotTwoVoices() {
        var line = new ArrayList<ScoreNoteEvent>();
        for (var n : divided(12, 12)) {
            int stem = n.positionInMeasure() < .5 ? 1 : -1;
            if (n.stemDirection() == stem) line.add(n);
        }
        assertEquals(0, PairedStaffHeader.dividedCount(line, List.of()));
    }
}
