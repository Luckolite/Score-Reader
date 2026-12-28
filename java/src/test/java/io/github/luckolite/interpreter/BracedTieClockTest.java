// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class BracedTieClockTest {
    @Test public void fullQuarterEndsExactlyAtTheVerifiedStaffChange() {
        var start = tail(0);
        var end = continuation(0, true);
        assertEquals(3.25, onset(List.of(start, end), start, false), 0);
        assertEquals(3, onset(List.of(start, end), start, true), 0);
        assertEquals(0, onset(List.of(start, end), end, true), 0);
    }

    @Test public void aMissingArcOrDifferentPitchCannotMoveTheLastAttack() {
        var start = tail(0);
        assertEquals(3.25, onset(List.of(start, continuation(0, false)), start, true), 0);
        assertEquals(3.25, onset(List.of(start, continuation(1, true)), start, true), 0);
    }

    @Test public void aDelayedContinuationCannotAnchorASeam() {
        var start = tail(0);
        assertEquals(3.25, onset(List.of(start, continuation(0, true).withLeadingRest(.5f)), start, true), 0);
    }

    @Test public void aProvedHeldChordKeepsItsSimultaneity() {
        var start = tail(0);
        var chordMate = tail(2);
        var notes = List.of(start, chordMate, continuation(0, true));
        assertEquals(3, onset(notes, start, true), 0);
        assertEquals(3, onset(notes, chordMate, true), 0);
    }

    @Test public void aSeamDoesNotPullOneHandAwayFromTheOtherHandsPrintedAttack() {
        var start = tail(0);
        var other = new ScoreNoteEvent(0, .8231405f, 1, 1, 2, .3f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withClef(ScoreNoteEvent.CLEF_BASS).withStemDirection(1);
        assertEquals(3.25, onset(List.of(start, other, continuation(0, true)), start, true), 0);
    }

    @Test public void theDecoderOffersAClosingCandidateWithoutChangingItsPageClock() {
        var bar = new MeasureRegion(.1f, .9f, .1f, .3f);
        var bounds = List.of(bar.left(), bar.right(), bar.top(), bar.bottom());
        var score = new ScorePageInterpretation(List.of(bar), List.of(tail(0).withBoundaryTies(4)), 1);
        var braces = List.of(new MixedStaffBrace.SystemPair(0, 1, 2, bounds, bounds));
        var event = new java.util.HashMap<String, Object>();
        event.put("startBeat", 3.25);
        event.put("durationBeats", 1.);
        event.put("durationFallback", false);
        event.put("sourceNoteIndex", 0);
        var written = new ScoreNoteTiming.WrittenPlacement(3.25, 1, -1, -1, false, 0);
        event.put("writtenPlacement", written);
        try (var session = ScoreNoteTiming.beginTimingSession(score)) {
            Main.attachBracedClosingAttacks(score, braces, List.of(event), new float[]{4}, new double[]{0, 4});
            assertEquals(java.util.Map.of("sourceOnsetBeats", 3.25, "onsetBeats", 3., "durationBeats", 1.,
                            "retainedWritten", true),
                    event.remove("bracedClosingAttack"));
            assertEquals(3.25, event.get("startBeat"));
            assertEquals(written, event.get("writtenPlacement"));

            event.put("writtenPlacement", new ScoreNoteTiming.WrittenPlacement(3.125, 1, -1, -1, false, 0));
            Main.attachBracedClosingAttacks(score, braces, List.of(event), new float[]{4}, new double[]{0, 4});
            org.junit.Assert.assertFalse(event.containsKey("bracedClosingAttack"));
            event.remove("writtenPlacement");
            Main.attachBracedClosingAttacks(score, braces, List.of(event), new float[]{4}, new double[]{0, 4});
            assertEquals(java.util.Map.of("sourceOnsetBeats", 3.25, "onsetBeats", 3., "durationBeats", 1.,
                            "retainedWritten", false),
                    event.remove("bracedClosingAttack"));
            org.junit.Assert.assertFalse(event.containsKey("writtenPlacement"));
        }
    }

    private static double onset(List<ScoreNoteEvent> notes, ScoreNoteEvent note, boolean verified) {
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, .1f, .3f),
                new MeasureRegion(.1f, .9f, .5f, .8f)), notes, 1);
        try (var timing = ScoreNoteTiming.beginTimingSession(score)) {
            if (verified) timing.bindBracedTieClock(notes, bar -> 4, (a, b) -> true);
            return ScoreNoteTiming.beatInMeasure(note, notes, 4);
        }
    }

    private static ScoreNoteEvent tail(int step) {
        return new ScoreNoteEvent(0, .8231405f, step, 0, 2, .2f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withClef(ScoreNoteEvent.CLEF_TREBLE).withStemDirection(1);
    }

    private static ScoreNoteEvent continuation(int step, boolean tied) {
        return new ScoreNoteEvent(1, .1190f, step, 1, 3, .6f, tied, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withClef(ScoreNoteEvent.CLEF_TREBLE).withStemDirection(1);
    }
}
