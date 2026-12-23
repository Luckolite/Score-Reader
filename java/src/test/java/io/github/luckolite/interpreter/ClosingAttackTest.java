// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.List;
import org.junit.Test;

public class ClosingAttackTest {
    private static ScoreNoteEvent note(float x, int step) {
        return new ScoreNoteEvent(0, x, step, 0, 1, .4f, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1);
    }

    private static ScorePageInterpretation score(ScoreNoteEvent... notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, .1f, .9f)), List.of(notes));
    }

    private static double align(ScorePageInterpretation page, ScoreNoteEvent target, double onset) {
        return ClosingAttack.align(page, target, page.notes(), 4, onset);
    }

    @Test public void aChordMustCloseTogether() {
        var a = note(.91f, 3);
        var b = note(.915f, 5);
        var page = score(a, b);
        assertEquals(3.5, align(page, a, 3.75), 0);
        assertEquals(3.5, align(page, b, 3.75), 0);
        assertEquals(3.25, align(page, a, 3.25), 0);
        assertEquals(3.75, align(page.withOpeningPickup(true), a, 3.75), 0);
        assertEquals(3.75, align(score(a, b.withBeamCount(2)), a, 3.75), 0);
        assertEquals(3.75, align(score(a, b.withStemDirection(1)), a, 3.75), 0);
    }

    @Test public void explicitTiesAndGraceNotesStayPut() {
        var a = note(.91f, 3);
        var b = note(.915f, 5);
        var tied = a.withBoundaryTies(3);
        assertEquals(3.75, align(score(tied, b), tied, 3.75), 0);
        assertEquals(3.75, align(score(a, b.withBoundaryTies(1)), a, 3.75), 0);
        var grace = note(.74f, 4).withArticulations(NoteOrnament.GRACE);
        assertEquals(3.75, align(score(grace, a, b), a, 3.75), 0);
    }

    @Test public void leaveSubdivisionsAndCollisionsAlone() {
        var a = note(.91f, 3);
        var b = note(.915f, 5);
        assertEquals(11.0 / 3, align(score(a, b), a, 11.0 / 3), 0);
        assertEquals(3.75, align(score(a, b, note(.97f, 2)), a, 3.75), 0);
        assertEquals(3.75, align(score(a, b.withTupletRatio(3, 2)), a, 3.75), 0);
    }
}
