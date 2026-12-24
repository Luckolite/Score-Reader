// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.github.luckolite.interpreter.ScoreBeamSource.*;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.Test;

public class RepeatedPedalTest {
    private static ScoreNoteEvent note(int bar, float x, int staff, int step, int stem, int beams, int dots) {
        return new ScoreNoteEvent(bar, x, step, staff, 2, .25f + staff * .4f, false,
                dots, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0).withStemDirection(stem);
    }

    private static ScorePageInterpretation phrase(int offset) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var anchors = new ArrayList<Optional<Anchor>>();
        var groups = new ArrayList<Group>();
        var rests = new ArrayList<ScoreRestEvent>();
        var measures = new ArrayList<MeasureRegion>();
        for (int i = 0; i < 3; i++) {
            measures.add(new MeasureRegion(i / 3f, (i + 1) / 3f, 0, 1));
            notes.add(note(i, .1f, 0, 1, 1, i == 0 ? 1 : 0, 0));
            notes.add(note(i, .1f, 0, 4, 1, i == 0 ? 1 : 0, 0));
            notes.add(note(i, .1f, 1, i == 0 ? offset : 0, -1, 0, i == 0 ? 0 : 1));
            int id = notes.size();
            notes.add(note(i, .45f, 1, 7, 1, 1, 0));
            notes.add(note(i, .8f, 1, 3, 1, 1, 0));
            notes.add(note(i, .8f, 0, 2, -1, 1, 0));
            notes.add(note(i, .8f, 0, 5, -1, 1, 0));
            rests.add(new ScoreRestEvent(i, .1f, .63f, .05f, 1, 2, .5));
            groups.add(new Group("reply" + i, List.of(new Column(List.of(new Anchor(0, id))),
                    new Column(List.of(new Anchor(0, id + 1)))), List.of(1), List.of()));
        }
        for (int i = 0; i < notes.size(); i++) anchors.add(Optional.of(new Anchor(0, i)));
        return new ScorePageInterpretation(measures, notes).withRests(rests)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 8)))
                .withBeamSource(new ScoreBeamSource(groups, List.of(), anchors));
    }

    private static Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> resolve(ScorePageInterpretation s) {
        var rows = new java.util.HashMap<Integer, List<ScoreNoteEvent>>();
        var rests = new java.util.HashMap<Integer, List<ScoreRestEvent>>();
        for (var n : s.notes()) rows.computeIfAbsent(n.measureIndex(), k -> new ArrayList<>()).add(n);
        for (var r : s.rests()) rests.put(r.measureIndex(), List.of(r));
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        DividedEighthDyads.repeated(s, rows, rests, out);
        return out;
    }

    @Test public void repeatedPhraseRestoresHeldVoiceAndOpeningChord() {
        var s = phrase(0);
        var out = resolve(s);
        assertEquals(1.5, out.get(s.notes().get(2)).duration(), 0);
        assertEquals(1, out.get(s.notes().get(0)).duration(), 0);
        assertEquals(.5, out.get(s.notes().get(3)).onset(), 0);
    }

    @Test public void changedPedalIsIndependent() {
        assertTrue(resolve(phrase(1)).isEmpty());
    }
}
