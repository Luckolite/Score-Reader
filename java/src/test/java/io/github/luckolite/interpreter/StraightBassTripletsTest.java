// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class StraightBassTripletsTest {
    private static ScoreNoteEvent note(int staff, int pitch, float x, int stem, int beams, float rest) {
        return note(staff, pitch, x, stem, beams, rest, staff == 0 ? .3f : .7f);
    }

    private static ScoreNoteEvent note(int staff, int pitch, float x, int stem, int beams, float rest, float y) {
        return new ScoreNoteEvent(0, x, pitch, staff, 2, y, false,
                0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0, 1, rest,
                0, 30, false, 0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED,
                ScoreNoteEvent.VisualSize.FULL, 0, null);
    }

    private static ScoreBeamSource.Group beam(String id, int... owners) {
        var columns = new ArrayList<ScoreBeamSource.Column>();
        var bridges = new ArrayList<Integer>();
        for (int owner : owners) {
            if (!columns.isEmpty()) bridges.add(1);
            columns.add(new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, owner))));
        }
        return new ScoreBeamSource.Group(id, columns, bridges, List.of());
    }

    private static ScorePageInterpretation passage(boolean dropBeam, boolean offBeat, boolean chord) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(note(0, 4, .05f, 1, 0, 0));
        notes.add(note(0, 8, .25f, -1, 0, 0));
        for (int i = 0; i < 6; i++)
            notes.add(note(0, 9 - i, .45f + i / 15f, -1, 1, 0));
        if (chord) notes.add(note(0, 2, .05f, 1, 0, 0));
        for (int i = 0; i < 8; i++)
            notes.add(note(1, 4, .05f + i * .10f + (offBeat && i == 4 ? .05f : 0), -1, 1, 0));
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        for (int i = 0; i < notes.size(); i++) origins.add(Optional.of(new ScoreBeamSource.Anchor(0, i)));
        var groups = new ArrayList<ScoreBeamSource.Group>();
        groups.add(beam("first", 2, 3, 4));
        if (!dropBeam) groups.add(beam("second", 5, 6, 7));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                notes, 1, List.of(), List.of(), List.of(), List.of())
                .withBeamSource(new ScoreBeamSource(groups, List.of(), origins));
    }

    private static ScorePageInterpretation restore(ScorePageInterpretation score) {
        return RepeatedBeamedTriplets.restoreClosedBassTriplets(score, null,
                new byte[6400], new byte[6400], new byte[6400], 80, 80);
    }

    @Test public void pairedTripletsStayWithinLastTwoBeats() {
        for (boolean chord : new boolean[]{true, false}) {
            var output = restore(passage(false, false, chord));
            for (int i = 0; i < output.notes().size(); i++) {
                var n = output.notes().get(i);
                assertEquals(i >= 2 && i < 8 ? 3 : 1, n.tupletDivisor());
                if (i >= 2 && i < 8) assertEquals(2 + (i - 2) / 3.0,
                        ScoreNoteTiming.beatInMeasure(n, output.notes(), 4), .001);
            }
            for (var group : output.beamSource().groups())
                assertEquals(ScoreBeamSource.TupletMark.UNNUMBERED, group.tupletMark());
        }
    }

    @Test public void partialBeamOrUnalignedBassCannotSupplyTriplets() {
        for (var input : List.of(passage(true, false, false), passage(false, true, true)))
            assertSame(input, restore(input));
    }
}
