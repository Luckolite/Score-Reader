// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.junit.Test;

public final class AnchoredDivisionsTest {
    private static ScoreNoteEvent note(int staff, float x, int flags) {
        return new ScoreNoteEvent(0, x, 2, staff, 2, staff == 0 ? .2f : .7f,
                false, 0, flags, 2, flags == 0 ? 1 : 0).withStemDirection(staff == 0 ? 1 : -1);
    }

    private static ScorePageInterpretation page(int staff, boolean ambiguous, boolean aligned) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int beat = 0; beat < 4; beat++) {
            float x = .05f + .24f * beat;
            notes.add(note(1 - staff, x + (aligned ? .001f : .03f), 0));
            if (beat == 1) {
                notes.add(note(staff, x, ambiguous ? 1 : 2));
                notes.add(note(staff, x + .055f, 2));
                notes.add(note(staff, x + .11f, ambiguous ? 1 : 0));
            } else notes.add(note(staff, x, 0));
        }
        notes.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
    }

    private static ScoreNoteEvent suspect(ScorePageInterpretation score) {
        return score.notes().stream().filter(n -> Math.abs(n.positionInMeasure() - .4f) < .002f)
                .findFirst().orElseThrow();
    }

    @Test public void oneExcessFitsBetweenTwoReciprocalAttacksWithoutChangingThePrint() {
        for (int staff : new int[]{0, 1}) {
            var score = page(staff, false, true);
            var target = suspect(score);
            var placement = GrandStaffPulseClock.resolve(score).get(target);
            assertNotNull(placement);
            assertEquals(1.5, placement.onset(), .0001);
            assertEquals(.5, placement.duration(), .0001);
            try (var session = ScoreNoteTiming.beginTimingSession(score)) {
                assertEquals(.5, ScoreNoteTiming.resolvedWrittenDurationBeats(target, score.notes(), 4), .0001);
                assertEquals(1.5, ScoreNoteTiming.beatInMeasure(target, score.notes(), 4), .0001);
            }
            assertEquals(1, ScoreNoteTiming.writtenDurationBeats(target), 0);
        }
    }

    @Test public void competingEditsStaggeredEntriesSilenceAndPickupsAreProtected() {
        var score = page(0, false, true);
        for (var control : List.of(page(0, true, true), page(0, false, false),
                score.withOpeningPickup(true), score.withRests(List.of(new ScoreRestEvent(
                        0, .9f, .7f, .07f, 1, 2, .5)))))
            assertFalse(GrandStaffPulseClock.resolve(control).containsKey(suspect(control)));
    }

    @Test public void pairedTremoloOnlyProtectsItsOwnMeasure() {
        var input = page(0, false, true);
        var notes = new ArrayList<>(input.notes());
        notes.add(new ScoreNoteEvent(1, .2f, 2, 0, 2, .2f, false, 0, 1, 2, 0));
        notes.add(new ScoreNoteEvent(1, .4f, 4, 0, 2, .1f, false, 0, 1, 2, 0));
        var two = new ScorePageInterpretation(List.of(new MeasureRegion(0, .5f, 0, 1),
                new MeasureRegion(.5f, 1, 0, 1)), notes).withMeterChanges(input.meterChanges());
        for (int first : new int[]{0, input.notes().size()}) {
            var pair = new ScoreTremoloSource.Pair("test",
                    List.of(new ScoreTremoloSource.Anchor(0, first)),
                    List.of(new ScoreTremoloSource.Anchor(0, first + 1)), 2,
                    List.of(new ScoreTremoloSource.Evidence(0, .2f, .1f, .3f, .2f)),
                    ScoreTremoloSource.ClockPolicy.UNRESOLVED);
            var page = two.withTremoloSource(ScoreTremoloSource.capture(0, notes.size(), List.of(pair)));
            assertEquals(first != 0, GrandStaffPulseClock.resolve(page).containsKey(suspect(page)));
        }
    }
}
