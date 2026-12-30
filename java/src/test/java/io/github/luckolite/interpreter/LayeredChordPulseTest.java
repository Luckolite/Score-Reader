// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class LayeredChordPulseTest {
    private static ScoreNoteEvent note(int hand, int pitch, float x, int flags) {
        return new ScoreNoteEvent(0, x, pitch, hand, 3, hand * .3f, false, 0, flags,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, flags == 0 ? 1 : 0);
    }

    private static List<ScoreNoteEvent> columns() {
        var row = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 4; i++) {
            float x = .12f + i * .23f;
            row.add(note(1, 0, x, 0));
            row.add(note(1, 2, x, 0));
            row.add(note(1, 4, x, i % 2));
            row.add(note(2, 3, x, 0));
        }
        return row;
    }

    @Test public void alignedChordsIgnoreAnInnerFlag() {
        var row = columns();
        var solo = note(0, 3, .74f, 1);
        row.add(solo);
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        LayeredChordPulse.place(row, List.of(), 4, out);
        assertEquals(16, out.size());
        assertFalse(out.containsKey(solo));
        assertEquals(3, out.get(row.get(14)).onset(), 0);
        assertEquals(1, out.get(row.get(14)).duration(), 0);
    }

    @Test public void respectIndependentRhythmsAndExplicitSilence() {
        var row = columns();
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        var rest = new ScoreRestEvent(0, .5f, .6f, .05f, 2, 3, .5);
        LayeredChordPulse.place(row, List.of(rest), 4, out);
        assertTrue(out.isEmpty());
        row.add(note(2, 2, .46f, 1));
        LayeredChordPulse.place(row, List.of(), 4, out);
        assertTrue(out.isEmpty());
    }
    private static List<ScoreNoteEvent> dottedLine() {
        var row = new ArrayList<ScoreNoteEvent>();
        for (int hand = 0; hand < 3; hand++) {
            row.add(note(hand, 2, .13f, 0).withBeamDotsAndStem(hand == 0 ? 1 : 0, 1, 1,
                    hand == 0 ? 0 : 1));
            row.add(note(hand, 4, .55f, 1));
            row.add(note(hand, 5, .76f, 0));
        }
        return row;
    }

    @Test public void aFlagAliasNeedsEveryAttackInAllThreeParts() {
        var row = dottedLine();
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        LayeredChordPulse.place(row, List.of(), 3, out);
        assertEquals(1, out.size());
        assertEquals(1.5, out.get(row.get(0)).duration(), 0);
        out.clear();
        LayeredChordPulse.place(row, List.of(), 4, out);
        assertTrue(out.isEmpty());
        row.remove(4);
        LayeredChordPulse.place(row, List.of(), 3, out);
        assertTrue(out.isEmpty());
    }

    private static ScoreNoteEvent chordTone(float x, int hand, int step, int beams, int length, int dots, int stem) {
        return new ScoreNoteEvent(0, x, step, hand, 2, .25f + hand * .5f, false, dots, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, length).withStemDirection(stem);
    }

    private static List<ScoreNoteEvent> octavePulse() {
        var row = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 2; i++) {
            float x = .08f + i * .45f;
            for (int step : new int[]{3, 5, 7}) {
                row.add(chordTone(x, 0, step, 0, 1, i, -1));
                row.add(chordTone(x + .32f, 0, step + 1, 2 - i, 0, 0, 1));
                boolean alias = step == 5 && i == 0;
                row.add(chordTone(x + .13f, 1, step, alias ? 1 : 0, alias ? 0 : 1, 0, 1));
                row.add(chordTone(x + .32f, 1, step, 1, 0, 0, 1));
            }
            row.add(chordTone(x, 1, -9, 0, 2, 0, -1));
            row.add(chordTone(x, 1, -2, 0, 1, 0, -1));
        }
        return row;
    }

    @Test public void repeatedOctavesAndAlignedRepliesCloseBothIndependentParts() {
        var row = octavePulse();
        var rests = List.of(new ScoreRestEvent(0, .08f, .71f, .03f, 1, 2, .5),
                new ScoreRestEvent(0, .53f, .71f, .03f, 1, 2, .5));
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        LayeredChordPulse.place(row, rests, 4, out);
        assertEquals(row.size(), out.size());
        assertEquals(1.5, out.get(row.get(0)).duration(), 0);
        assertEquals(1.5, out.get(row.get(1)).onset(), 0);
        assertEquals(1, out.get(row.get(6)).duration(), 0);
        assertEquals(2, out.get(row.get(13)).duration(), 0);
        out.clear();
        LayeredChordPulse.place(row, rests.subList(0, 1), 4, out);
        assertTrue(out.isEmpty());
        row.set(12, chordTone(.08f, 1, -8, 0, 2, 0, -1));
        LayeredChordPulse.place(row, rests, 4, out);
        assertTrue(out.isEmpty());
    }

    private static ScorePageInterpretation layered(boolean localBeam, int omitBass, boolean silence) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(note(0, 0, .12f, 1));
        notes.add(note(0, 1, .25f, 1));
        int first = localBeam ? 2 : 0;
        var group = new ScoreBeamSource.Group("pair", List.of(
                new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, first))),
                new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, first + 1)))),
                List.of(1), List.of());
        for (int i = 0; i < 4; i++) {
            float x = .09f + .23f * i - (i == 1 ? .044f : 0);
            notes.add(note(1, 1, x, 0).withStemDirection(1));
            notes.add(note(1, 3, x + .002f, 0).withStemDirection(1));
            notes.add(note(1, 4, x + (i == 3 ? .041f : 0), 0).withStemDirection(1));
            if (i != omitBass) notes.add(note(2, 0, x, 0).withStemDirection(-1));
        }
        var rest = new ScoreRestEvent(0, .5f, .4f, .05f, silence ? 1 : 0, 3, .5);
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, .1f, .9f)),
                notes, 0, List.of(), List.of(), List.of(new ScoreMeterChange(0, 2, 2)), List.of(rest))
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), List.of(group), List.of()));
    }

    @Test public void independentSoloBeamsDoNotMoveTheAccompanimentInCutTime() {
        var score = layered(false, -1, false);
        var map = GrandStaffPulseClock.resolve(score);
        for (int i = 2; i < score.notes().size(); i++) {
            var slot = map.get(score.notes().get(i));
            assertTrue(slot != null);
            assertEquals((i - 2) / 4, slot.onset(), 0);
            assertEquals(1, slot.duration(), 0);
        }
    }

    @Test public void requireEveryBassAttackWithoutLocalBeamOrRestConflict() {
        for (var score : List.of(layered(true, -1, false), layered(false, 1, false), layered(false, -1, true)))
            assertFalse(GrandStaffPulseClock.resolve(score).containsKey(score.notes().get(2)));
    }

    private static List<ScoreNoteEvent> heldLine() {
        var row = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 4; i++) {
            float x = .17f + .22f * i;
            if (i % 2 == 0) {
                row.add(note(0, 4, x, 0).withBeamDotsAndStem(0, 0, 1, 2));
                row.add(note(1, 6, x + .005f, 0).withBeamDotsAndStem(0, 0, 1, 2));
            }
            if (i != 0) {
                row.add(note(1, 0, x, 0));
                row.add(note(1, 2, x + .002f, 0));
            }
            row.add(note(2, -1, x, 0));
        }
        return row;
    }

    @Test public void openingRestAndHalfNotesRunInParallel() {
        var row = heldLine();
        var rests = List.of(new ScoreRestEvent(0, .17f, .4f, .05f, 1, 3, 1));
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        LayeredChordPulse.place(row, rests, 4, out);
        assertEquals(8, out.size());
        assertEquals(2, out.get(row.get(1)).duration(), 0);
        assertEquals(0, out.get(row.get(1)).onset(), 0);
        assertEquals(1, out.get(row.get(3)).onset(), 0);
        assertFalse(out.containsKey(row.get(0)));
        java.util.Collections.reverse(row);
        out.clear();
        LayeredChordPulse.place(row, rests, 4, out);
        assertEquals(8, out.size());
    }

    @Test public void incompleteOrConflictingColumnsAbstain() {
        var row = heldLine();
        var rests = List.of(new ScoreRestEvent(0, .17f, .4f, .05f, 1, 3, 1));
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        LayeredChordPulse.place(row, List.of(), 4, out);
        assertTrue(out.isEmpty());
        row.add(note(1, 2, .49f, 0));
        LayeredChordPulse.place(row, rests, 4, out);
        assertTrue(out.isEmpty());
        row.remove(row.size() - 1);
        row.remove(2);
        LayeredChordPulse.place(row, rests, 4, out);
        assertTrue(out.isEmpty());
    }

    private static List<ScoreNoteEvent> bassLayers(boolean pedal) {
        float[] x = {.08f, .31f, .61f, .84f};
        var row = new ArrayList<ScoreNoteEvent>();
        row.add(note(0, 6, x[0], 0).withBeamDotsAndStem(0, 0, 0, 4));
        for (int i = 0; i < 4; i += 2) {
            row.add(note(1, 4, x[i], 0).withBeamDotsAndStem(0, 0, 1, 2));
            row.add(note(1, 6, x[i], 0).withBeamDotsAndStem(0, 0, 1, 2));
        }
        for (int i = 0; i < 4; i++) {
            boolean held = pedal ? i == 0 : i % 2 == 0;
            int stem = !held ? -1 : pedal ? 0 : 1;
            row.add(note(2, held ? 7 : 0, x[i], 0).withBeamDotsAndStem(
                    0, 0, stem, !held ? 1 : pedal ? 4 : 2));
        }
        return row;
    }

    @Test public void completeChordLineAnchorsOffBeatBassAcrossUnevenSpacing() {
        for (boolean pedal : List.of(false, true)) {
            var row = bassLayers(pedal);
            row.set(6, row.get(6).withLeadingRest(1));
            var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            var rests = List.of(new ScoreRestEvent(0, .08f, .6f, .05f, 2, 3, 1));
            LayeredChordPulse.place(row, rests, 4, out);
            assertEquals(4, out.size());
            for (int i = 0; i < 4; i++) {
                var n = row.get(5 + i);
                assertEquals(i, out.get(n).onset(), 0);
                assertEquals(n.unbeamedDurationBeats(), out.get(n).duration(), 0);
            }
        }
    }

    @Test public void conflictingStemsRestsOrChordLengthsDoNotMoveBass() {
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        var row = bassLayers(false);
        LayeredChordPulse.place(row, List.of(new ScoreRestEvent(0, .31f, .6f, .05f, 2, 3, 1)), 4, out);
        assertTrue(out.isEmpty());
        row.set(8, row.get(8).withBeamDotsAndStem(0, 0, 1));
        LayeredChordPulse.place(row, List.of(), 4, out);
        assertTrue(out.isEmpty());
        row = bassLayers(true);
        row.set(1, row.get(1).withBeamDotsAndStem(0, 0, 1, 1));
        LayeredChordPulse.place(row, List.of(), 4, out);
        assertTrue(out.isEmpty());
        row = bassLayers(false);
        row.remove(6);
        LayeredChordPulse.place(row, List.of(), 4, out);
        assertTrue(out.isEmpty());
    }
}
