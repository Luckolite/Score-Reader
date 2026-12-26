// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class MixedAttackAccidentalTest {
    private static final MeasureRegion BAR = new MeasureRegion(.1f, .9f, .1f, .756f);
    private static final int SIDE = 200;
    private final byte[] ink = new byte[SIDE * SIDE];

    private static ScoreNoteEvent head(float x) {
        return new ScoreNoteEvent(0, x, 3, 0, 1, .5f, false, 0, 2,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1);
    }

    private static ScoreNoteEvent cross(float x) {
        return head(x).withKind(ScoreNoteEvent.Kind.UNPITCHED);
    }

    @Test
    public void mixedBeamCannotSeedAnOctaveDoubleFlat() {
        var score = new ScorePageInterpretation(List.of(BAR),
                List.of(head(.2f), cross(.2f), head(.6f), head(.6f)));
        assertSame(score, BeamedDoubleFlatCarry.reconcile(score, ink, ink, SIDE, SIDE, mark -> fail()));
    }

    @Test
    public void interveningCrossDoesNotContributeAnOctaveAccidental() {
        var owner = head(.2f).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP);
        var target = head(.6f).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP);
        var notes = List.of(owner, cross(.4f), target);
        var assigned = new ArrayList<>(notes);
        assigned.set(0, owner.withOctaveShift(1));
        OctaveAccidentalCarry.clearAtRangeBoundary(notes, assigned, new boolean[] {true, false, false},
                List.of(new OctaveAccidentalCarry(owner, target)));
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, assigned.get(2).writtenAccidental());
        assertSame(notes.get(1), assigned.get(1));
    }

    @Test
    public void crossDoesNotOwnThePitchOfTheNextSharp() {
        var score = new ScorePageInterpretation(List.of(BAR),
                List.of(cross(.2f), head(.6f).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP)));
        assertTrue(PrintedLocalAccidentalInk.find(score, i -> false, ink, ink, SIDE, SIDE).isEmpty());
    }

    @Test
    public void repeatedPitchScanPassesAcrossACrossWithoutMatchingIt() throws Exception {
        var scan = PrintedAccidentalSpineRecovery.class.getDeclaredMethod(
                "repeatedLater", List.class, int.class, ScoreNoteEvent.class);
        scan.setAccessible(true);
        var current = head(.2f);
        assertEquals(false, scan.invoke(null, List.of(current, cross(.4f)), 0, current));
        assertEquals(true, scan.invoke(null, List.of(current, cross(.4f), head(.6f)), 0, current));
    }

    @Test
    public void naturalNeverCarriesToACross() throws Exception {
        var carry = PrintedAccidentalSpineRecovery.class.getDeclaredMethod(
                "carryNatural", List.class, List.class, int.class, MeasureRegion.class,
                byte[].class, byte[].class, int.class, int.class, float.class, boolean.class);
        carry.setAccessible(true);
        var notes = List.of(head(.2f).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL), cross(.4f));
        var edited = new ArrayList<>(notes);
        carry.invoke(null, notes, edited, 0, BAR, ink, ink, SIDE, SIDE, 16f, false);
        assertSame(notes.get(1), edited.get(1));
    }

    @Test
    public void crossCannotSupplyAnEarlierSixth() throws Exception {
        var earlier = PrintedAccidentalSpineRecovery.class.getDeclaredMethod(
                "undottedSixthPredecessor", ScoreNoteEvent.class, ScoreNoteEvent.class);
        earlier.setAccessible(true);
        assertEquals(false, earlier.invoke(null, cross(.2f), head(.6f)));
    }
}
