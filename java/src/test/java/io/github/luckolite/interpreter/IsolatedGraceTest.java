// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import io.github.luckolite.interpreter.ScoreBeamSource.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

public class IsolatedGraceTest {
    private static Column column(int i) { return new Column(List.of(new Anchor(0, i))); }

    private static ScorePageInterpretation read(int radius, int beats) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var anchors = new ArrayList<Optional<Anchor>>();
        byte[] labels = new byte[400 * 100];
        for (int i = 0; i < 5; i++) {
            int x = 40 + 80 * i;
            notes.add(new ScoreNoteEvent(0, x / 400f, i == 3 ? 1 : i, 0, 2, .5f, false, 0, 1,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
            anchors.add(Optional.of(new Anchor(0, i)));
            int size = i == 2 ? radius : 10;
            for (int dx = -size; dx <= size; dx++)
                for (int dy = -size; dy <= size; dy++)
                    labels[(50 + dy) * 400 + x + dx] = OmrMeasurePostProcessor.NOTEHEAD;
        }
        var groups = List.of(new Group("one", List.of(column(0), column(1)), List.of(1), List.of()),
                new Group("two", List.of(column(3), column(4)), List.of(1), List.of()));
        var s = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(beats == 0 ? List.of() : List.of(new ScoreMeterChange(0, beats, 4)))
                .withBeamSource(new ScoreBeamSource(groups, List.of(), anchors));
        return RepeatedGraceFigure.betweenBeams(s, labels, 400, 100);
    }

    @Test public void smallHeadBetweenFullBeamsBorrowsTime() {
        assertTrue(ScoreNoteTiming.grace(read(6, 0).notes().get(2)));
        var notes = read(6, 2).notes();
        assertTrue(ScoreNoteTiming.grace(notes.get(2)));
        assertFalse(ScoreNoteTiming.grace(notes.get(1)));
        assertFalse(ScoreNoteTiming.grace(notes.get(3)));
    }

    @Test public void requirePhysicalScaleAndCompleteWrittenBar() {
        assertFalse(ScoreNoteTiming.grace(read(9, 2).notes().get(2)));
        assertFalse(ScoreNoteTiming.grace(read(6, 3).notes().get(2)));
    }
}
