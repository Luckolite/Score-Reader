// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SixEighthPulseTest {
    private static float x(float slot) {
        return .12f + slot * .15f;
    }

    private static ScoreNoteEvent head(int bar, int staff, float column, int step, int beams, int stem) {
        boolean half = staff == 1 && beams == 0;
        return new ScoreNoteEvent(bar, x(column), step, staff, 2, staff == 0 ? .24f : .65f,
                false, half ? 1 : 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                beams == 1 ? 0 : half ? 2 : 1, 1, 0, 0,
                staff == 0 ? ScoreNoteEvent.CLEF_TREBLE : ScoreNoteEvent.CLEF_BASS).withStemDirection(stem);
    }

    private static ScorePageInterpretation score(int heldStep, int skipped) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        var bars = new ArrayList<MeasureRegion>();
        for (int bar = 0; bar < 3; bar++) {
            bars.add(new MeasureRegion(bar / 3f, (bar + 1) / 3f, 0, 1));
            for (int i = 0; i < 6; i++) {
                if (bar != 2 || skipped != i) notes.add(head(bar, 1, i, i+2, 1, bar == 0 ? 1 : -1));
                if (bar == 0 && i == 0) notes.add(head(bar, 1, .33f, heldStep, 0, -1));
                if (bar == 0 && i < 2) notes.add(head(bar, 0, i, 6, 1, 1));
                if (i % 2 != 0) continue;
                if (bar == 0 || bar == 1 && i == 0 || bar == 2 && i == 4)
                    notes.add(head(bar, 0, i, 1, 0, -1));
                else rests.add(new ScoreRestEvent(bar, x(i), .2f, .1f, 0, 2, 1));
            }
        }
        return new ScorePageInterpretation(bars, notes, 1, List.of(), List.of()).withRests(rests);
    }

    @Test public void simultaneousUnisonAndEighthAttacksKeepTheirOwnDurations() {
        var score = score(2, -1);
        var placements = ScoreRhythmProjection.resolve(score, score.notes(), 4);
        assertTrue(score.meterChanges().isEmpty());
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            var p = placements.get(i);
            assertEquals(Math.round((n.positionInMeasure() - .12f) / .15f) / 2., p.onsetBeats(), 1.e-6);
            assertEquals(n.beamCount() == 1 ? .5 : n.staffIndex() == 1 ? 3 : 1, p.durationBeats(), 1.e-6);
            assertTrue(p.independentDuration());
        }
    }

    @Test public void closedVoicesTrimOnlyFallbackSpans() {
        var page = score(2, -1);
        float[] spans = {4, 4, 4};
        AlternatingRestLedTriplets.applyHeldBassSpans(page, spans);
        org.junit.Assert.assertArrayEquals(new float[]{3, 3, 3}, spans, 0);
        float[] other = {1, Float.POSITIVE_INFINITY, 5};
        AlternatingRestLedTriplets.applyHeldBassSpans(page, other);
        org.junit.Assert.assertArrayEquals(new float[]{1, 3, 5}, other, 0);
        float[] keep = {4, 4, 4};
        AlternatingRestLedTriplets.applyHeldBassSpans(score(2, 3), keep);
        AlternatingRestLedTriplets.applyHeldBassSpans(
                page.withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4))), keep);
        org.junit.Assert.assertArrayEquals(new float[]{4, 4, 4}, keep, 0);
    }

    @Test public void rejectConflictingMeterUnisonAndIncompleteColumns() {
        var score = score(2, -1);
        assertTrue(AlternatingRestLedTriplets.restPulses(
                score.withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)))).isEmpty());
        assertFalse(AlternatingRestLedTriplets.restPulses(
                score.withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)))).isEmpty());
        assertTrue(AlternatingRestLedTriplets.restPulses(score(3, -1)).isEmpty());
        assertTrue(AlternatingRestLedTriplets.restPulses(score(2, 3)).isEmpty());
        var misplaced = new ArrayList<>(score.rests());
        misplaced.set(0, new ScoreRestEvent(1, x(3), .2f, .1f, 0, 2, 1));
        assertTrue(AlternatingRestLedTriplets.restPulses(score.withRests(misplaced)).isEmpty());
    }
}
