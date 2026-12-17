// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

public class IndependentPulseDurationTest {
    private static ScoreNoteEvent note(float x, int step, int stem, int beams) {
        return new ScoreNoteEvent(0, x, step, 0, 2, .4f - step * .01f,
                false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(stem);
    }

    private static List<ScoreNoteEvent> line(int count) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < count; i++)
            notes.add(note(.05f + .9f * i / count, i % 2, -1, 2));
        return notes;
    }

    @Test public void independentEighthOverMovingSixteenths() {
        var notes = line(8);
        var held = note(.502f, 7, 1, 1);
        notes.add(held);
        assertEquals(.5, ScoreNoteTiming.resolvedWrittenDurationBeats(held, notes, 2), 0);
        assertEquals(.25, ScoreNoteTiming.resolvedWrittenDurationBeats(notes.get(4), notes, 2), 0);
        assertEquals(1.25, ScoreNoteTiming.beatInMeasure(notes.get(5), notes, 2), .001);
    }

    @Test public void aSingleStemCannotProveAnIndependentVoice() {
        var notes = line(8);
        var chord = note(.502f, 7, -1, 1);
        notes.add(chord);
        assertEquals(.25, ScoreNoteTiming.resolvedWrittenDurationBeats(chord, notes, 2), 0);
    }

    @Test public void closingHookEndsAtBarline() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (float x : new float[]{.173f, .322f, .477f, .786f, .936f})
            for (int step : new int[]{0, 3, 5}) {
                var n = note(x, step, 1, x > .9f ? 2 : 1);
                notes.add(x < .2f ? n.withLeadingRest(.25f) : n);
            }
        var last = notes.get(notes.size() - 1);
        assertEquals(2.75, ScoreNoteTiming.beatInMeasure(last, notes, 3), .001);
        assertEquals(.25, ScoreNoteTiming.resolvedWrittenDurationBeats(last, notes, 3), 0);
    }

    private static ScorePageInterpretation repeatedChords() {
        var notes = line(16);
        for (int i = 0; i < 4; i++) {
            float x = notes.get(i * 4).positionInMeasure();
            notes.add(note(x, 5, 1, 1));
            if (i % 2 == 0) notes.add(note(x, 7, 1, 1));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes);
    }

    @Test public void closedLineSupportsRepeatedHeldChords() {
        var page = repeatedChords();
        var placements = GrandStaffPulseClock.resolve(page);
        for (int i = 0; i < page.notes().size(); i++)
            assertEquals(i < 16 ? .25 : 1, placements.get(page.notes().get(i)).duration(), 0);
    }

    @Test public void restOrBeamProtectsTheShortValues() {
        var page = repeatedChords();
        var held = page.notes().get(16);
        var rest = new ScoreRestEvent(0, .16f, .25f, .08f, 0, 2, .5, ScoreRestEvent.Kind.LITERAL);
        assertFalse(GrandStaffPulseClock.resolve(page.withRests(List.of(rest))).containsKey(held));
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        for (int i = 0; i < page.notes().size(); i++)
            origins.add(Optional.of(new ScoreBeamSource.Anchor(0, i)));
        var group = new ScoreBeamSource.Group("voice", List.of(
                new ScoreBeamSource.Column(List.of(origins.get(16).get())),
                new ScoreBeamSource.Column(List.of(origins.get(18).get()))), List.of(1), List.of());
        var beamed = page.withBeamSource(new ScoreBeamSource(List.of(group), List.of(), origins));
        assertFalse(GrandStaffPulseClock.resolve(beamed).containsKey(held));
    }
}
