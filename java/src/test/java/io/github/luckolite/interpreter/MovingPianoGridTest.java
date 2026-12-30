// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public final class MovingPianoGridTest {
    private static ScoreNoteEvent note(int m, int hand, int slot, float x, int beams) {
        return new ScoreNoteEvent(m, x, 2+slot%4, hand, 2, hand == 0 ? .3f : .6f, false, 0,
                beams, 2, 0, 1, 0, 0, hand == 0 ? 30 : 18, false, 0, false, 0, 0, 1,
                hand == 0 ? -1 : 1, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private static ScorePageInterpretation grid(int crossed) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var bars = new ArrayList<MeasureRegion>();
        for (int m = 0; m < 3+crossed; m++) {
            bars.add(new MeasureRegion(.19f*m, .19f*m+.18f, .1f, .9f));
            for (int i = 0; i < 16; i++) {
                int hand = m < 3 || i%8 < 2 || i%8 == 7 ? 1 : 0;
                float x = (i+.5f)/16;
                if (m >= 3 && i == 14) x = .936f;
                if (m >= 3 && i == 15) x = .924f;
                notes.add(note(m, hand, i, x, m >= 3 && i == 4 ? 1 : 2));
            }
        }
        return new ScorePageInterpretation(bars, notes, 0, List.of(), List.of(), List.of(), List.of());
    }

    private static Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> plan(ScorePageInterpretation score)
            throws Exception {
        var rows = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var note : score.notes()) rows.computeIfAbsent(note.measureIndex(), k -> new ArrayList<>()).add(note);
        var result = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        var method = GrandStaffPulseClock.class.getDeclaredMethod("movingPianoGrid",
                ScorePageInterpretation.class, Map.class, Map.class);
        method.setAccessible(true);
        method.invoke(null, score, rows, result);
        return result;
    }

    @Test public void continuousRunFollowsStemsThroughAnInvertedPairOfHeadCentres() throws Exception {
        var page = grid(2);
        var placements = plan(page);
        for (int i = 0; i < page.notes().size(); i++) {
            var place = placements.get(page.notes().get(i));
            assertNotNull(place);
            assertEquals(i%16*.25, place.onset(), 0);
            assertEquals(.25, place.duration(), 0);
        }
    }

    @Test public void oneRunOrAConflictingMeterCannotSupplyThePulse() throws Exception {
        assertTrue(plan(grid(1)).isEmpty());
        assertTrue(plan(grid(2).withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)))).isEmpty());
    }

    @Test public void pairedSlopingRailsNeedASecondRailAndClearPaper() throws Exception {
        int w = 180, h = 200;
        var c = Class.forName(OmrScoreInterpreter.class.getName()+"$Component");
        var ctor = c.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var head = ctor.newInstance(55, 55, 65, 95, 105, 60f, 100f);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("diagonalRailEnd", c,
                byte[].class, byte[].class, int.class, int.class, float.class);
        method.setAccessible(true);
        byte[] ink = new byte[w*h], labels = new byte[w*h];
        Arrays.fill(ink, (byte) 245);
        for (int r = 0; r < 2; r++) {
            for (int x = 55; x < 110; x++) {
                int y = 100 - Math.round(.3f*(x-60)) - r*15;
                for (int j = y-4; j <= y+4; j++) {
                    ink[j*w+x] = 40;
                    labels[j*w+x] = OmrMeasurePostProcessor.SYMBOL;
                }
            }
            assertEquals(r == 1, method.invoke(null, head, ink, labels, w, h, 16f));
        }
        Arrays.fill(ink, (byte) 20);
        assertEquals(false, method.invoke(null, head, ink, labels, w, h, 16f));
    }

    private static ScoreNoteEvent voice(int slot, int step, int beams, int stem, float offset) {
        return note(0, 0, slot, (slot + .5f) / 16 + offset, beams).withStaffStep(step)
                .withBeamDotsAndStem(beams, 0, stem, beams == 0 ? 1 : 0);
    }

    @Test public void displacedQuarterAndEighthMustNotLengthenTheirLowerSixteenths() throws Exception {
        var row = new ArrayList<ScoreNoteEvent>();
        var upper = voice(4, 8, 0, 1, 0);
        var lower = voice(4, 7, 2, -1, .033f);
        var melody = voice(10, 8, 0, 0, 0);
        var other = voice(10, 5, 0, 0, 0);
        var shared = voice(12, 12, 0, 0, 0);
        for (int i = 0; i < 16; i++) {
            if (i == 1) continue;
            if (i == 4) row.addAll(List.of(upper, lower));
            else if (i == 10) row.addAll(List.of(melody, other));
            else if (i == 12) row.add(shared);
            else if (i == 8) row.add(note(0, 1, i, (i+.5f)/16, 2).withBeamDotsAndStem(2, 2, -1, 0));
            else {
                int hand = i == 3 || i == 5 || i == 11 || i == 13 ? 0 : 1;
                row.add(note(0, hand, i, (i+.5f)/16, 2));
            }
        }
        row.add(voice(15, 4, 2, 1, 0));
        row.add(voice(15, 7, 2, 1, 0));
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        var method = GrandStaffPulseClock.class.getDeclaredMethod("mixedPianoGrid", List.class, Map.class);
        method.setAccessible(true);
        method.invoke(null, row, out);
        assertEquals(1, out.get(upper).duration(), 0);
        assertEquals(.25, out.get(lower).duration(), 0);
        assertEquals(out.get(upper).onset(), out.get(lower).onset(), 0);
        assertEquals(.5, out.get(melody).duration(), 0);
        assertEquals(.25, out.get(other).duration(), 0);
        assertEquals(.5, out.get(shared).duration(), 0);
        row.remove(row.size()-1);
        out.clear();
        method.invoke(null, row, out);
        assertEquals(.25, out.get(melody).duration(), 0);
    }
}
