// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class MixedAttackTieTest {
    private static ScoreNoteEvent head(int measure, float x, int staff, int count, int step,
            int beats, boolean tied) {
        return new ScoreNoteEvent(measure, x, step, staff, count, .2f, tied, 0,
                beats == 0 ? 1 : 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beats)
                .withClef(30).withStemDirection(-1);
    }

    @Test
    public void openingCrossCannotCloseAQuarterTieFromThePreviousSystem() {
        var quarter = head(0, .7f, 0, 2, 3, 1, false);
        var cross = head(1, .1f, 0, 2, 3, 0, false).withKind(ScoreNoteEvent.Kind.UNPITCHED);
        var page = new ScorePageInterpretation(
                List.of(new MeasureRegion(.1f, .9f, .05f, .45f),
                        new MeasureRegion(.1f, .9f, .55f, .95f)), List.of(quarter, cross));
        var gray = new byte[800 * 800];
        assertEquals(page.notes(), HeldVoiceTies.apply(page, gray, gray.clone(), 800, 800).notes());
    }

    @Test
    public void crossCannotProveAHalfChordContinuation() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 5; i++)
            notes.add(head(0, .5f, i / 3, 2, i, 2, false));
        notes.add(head(1, .1f, 0, 2, 1, 2, true));
        notes.add(head(1, .1f, 1, 2, 3, 2, true).withKind(ScoreNoteEvent.Kind.UNPITCHED));
        var page = new ScorePageInterpretation(
                List.of(new MeasureRegion(0, .5f, 0, 1), new MeasureRegion(.5f, 1, 0, 1)), notes);
        assertTrue(GrandStaffPulseClock.resolve(page).isEmpty());
    }

    @Test
    public void tiedCrossCannotFinishATremoloPair() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 4; i++)
            notes.add(head(0, .1f + .2f * i, 0, 3, i, 2, i == 1));
        notes.set(1, notes.get(1).withKind(ScoreNoteEvent.Kind.UNPITCHED));
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes);
        var staffs = List.of(new PlayingTechniqueDetector.Staff(20, 76, 14, 0, 3),
                new PlayingTechniqueDetector.Staff(140, 196, 14, 1, 3),
                new PlayingTechniqueDetector.Staff(260, 316, 14, 2, 3));
        byte[] raster = new byte[260 * 360];
        assertTrue(JoinedTremoloStrokes.ensemble(page, raster, raster.clone(), 260, 360, staffs)
                .tremoloSource().pairs().isEmpty());
    }

    @Test
    public void anUnpitchedOtherHandCannotConfirmParallelOctaves() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 7; i++) {
            float x = .1f + .12f * i;
            notes.add(head(0, x, 0, 2, i, 0, false));
            var peer = head(0, x, 1, 2, i - 7, i == 6 ? 1 : 0, false);
            notes.add(i == 0 ? peer.withKind(ScoreNoteEvent.Kind.UNPITCHED) : peer);
        }
        notes.add(head(0, .1f, 0, 2, 9, 1, false).withStemDirection(1));
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
        assertNull(GrandStaffPulseClock.resolve(page).get(notes.get(0)));
    }
}
