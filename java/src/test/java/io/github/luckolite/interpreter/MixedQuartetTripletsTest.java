// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class MixedQuartetTripletsTest {
    private static final int W = 500, H = 360;

    private static ScoreNoteEvent note(int x, int step, int beams, int stem, int ratio) {
        return new ScoreNoteEvent(0, x / (float) W, step, 0, 2, (200 - 10 * step) / (float) H, false, 0,
                beams, 2, beams == 0 ? 1 : 0, ratio, 0, 0, 30, false, 0, false, 0, 0,
                ratio == 3 ? 2 : 1).withStemDirection(stem);
    }

    private static ScorePageInterpretation score(List<ScoreNoteEvent> notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes, 1, List.of(), List.of());
    }

    private static byte[] ink() {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 230);
        for (int y = 120; y <= 190; y++) ink[y * W + 409] = 75;
        return ink;
    }

    @Test public void onlyFullSecondaryBridgesRepairAnInternalEighth() {
        var notes = List.of(note(40, 5, 2, -1, 1), note(70, 7, 2, -1, 1),
                note(100, 5, 1, -1, 1), note(130, 4, 2, -1, 1));
        var columns = List.of(0, 1, 2, 3).stream().map(i ->
                new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, i)))).toList();
        for (int bridge : new int[]{1, 3}) {
            var group = new ScoreBeamSource.Group("test", columns, List.of(3, bridge, 3), List.of());
            var input = score(notes).withBeamSource(ScoreBeamSource.capture(0, 4, List.of(group), List.of()));
            var result = MixedQuartetTriplets.apply(input, ink(), ink(), W, H);
            assertEquals(bridge == 3 ? 2 : 1, result.notes().get(2).beamCount());
            assertEquals(input.beamSource(), result.beamSource());
            assertTrue(result == MixedQuartetTriplets.apply(result, ink(), ink(), W, H));
        }
    }

    @Test public void sharedUpstemRestoresTheOctaveAndPreservesTheOpposedQuarter() {
        var notes = new ArrayList<>(List.of(note(396, 4, 0, -1, 1), note(400, 8, 1, 1, 3),
                note(400, 1, 0, 1, 1), note(436, 9, 1, 1, 3), note(436, 2, 1, 1, 3),
                note(472, 10, 1, 1, 3), note(472, 3, 1, 1, 3)));
        var input = score(notes);
        var result = MixedQuartetTriplets.apply(input, ink(), ink(), W, H);
        assertEquals(notes.get(0), result.notes().get(0));
        assertEquals(note(400, 1, 1, 1, 3), result.notes().get(2));
        assertTrue(result == MixedQuartetTriplets.apply(result, ink(), ink(), W, H));
        var blank = new byte[W * H];
        Arrays.fill(blank, (byte) 230);
        assertTrue(input == MixedQuartetTriplets.apply(input, blank, ink(), W, H));
        assertTrue(input == MixedQuartetTriplets.apply(input, ink(), blank, W, H));
        notes.set(6, note(472, 4, 1, 1, 3));
        var broken = score(notes);
        assertTrue(broken == MixedQuartetTriplets.apply(broken, ink(), ink(), W, H));
    }

    @Test public void openingQuarterAndFlagShareOneBeatOverFourBassAttacks() {
        var notes = new ArrayList<>(List.of(note(30, 5, 0, -1, 1), note(30, 7, 0, -1, 1)));
        for (int j = 0; j <= 4; j++)
            notes.add(new ScoreNoteEvent(0, (30 + 30 * j) / (float) W, 2, 1, 2, .85f, false, 0,
                    j == 4 ? 1 : 2, 2, 0, 1, 0, 0, 18, false, 0, false, 0, 0, 1).withStemDirection(-1));
        notes.add(note(150, 10, 0, 1, 1));
        for (int j = 0; j < 4; j++) notes.add(note(150 + 25 * j, 6, 2, -1, 1));
        var columns = List.of(8, 9, 10, 11).stream().map(i ->
                new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, i)))).toList();
        var group = new ScoreBeamSource.Group("rail", columns, List.of(3, 3, 3), List.of());
        var source = ScoreBeamSource.capture(0, notes.size(), List.of(group), List.of());
        var input = score(notes).withBeamSource(source);
        var mark = ink();
        for (int j = -3; j <= 3; j++) Arrays.fill(mark, (150 + j) * W + 77, (150 + j) * W + 84, (byte) 60);
        for (int j = 0; j < 23; j++) mark[(150 + j) * W + 80 + Math.round(11.88f - .2f * j)] = 50;
        Arrays.fill(mark, 154 * W + 82, 154 * W + 92, (byte) 60);
        var fixed = MixedQuartetTriplets.apply(input, mark, mark.clone(), W, H);
        assertEquals(1, fixed.rests().size());
        assertEquals(1.0 / 3, fixed.rests().get(0).durationBeats(), 1e-6);
        for (int i = 0; i < 2; i++) {
            assertEquals(3, fixed.notes().get(i).tupletDivisor());
            assertEquals(1.0 / 3, fixed.notes().get(i).followingRestBeats(), 1e-6);
        }
        assertTrue(fixed == MixedQuartetTriplets.apply(fixed, mark, mark.clone(), W, H));
        assertTrue(input == MixedQuartetTriplets.apply(input, mark, ink(), W, H));
        assertTrue(input == MixedQuartetTriplets.apply(input, ink(), mark, W, H));
        var noRails = score(notes);
        assertTrue(noRails == MixedQuartetTriplets.apply(noRails, mark, mark.clone(), W, H));
        notes.set(4, notes.get(4).withBeamCount(1));
        var broken = score(notes).withBeamSource(source);
        assertTrue(broken == MixedQuartetTriplets.apply(broken, mark, mark.clone(), W, H));
    }

    @Test public void independentInnerQuarterRequiresPrintedUpstemAndCurvedTie() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int step : new int[]{3, 8, 10}) notes.add(note(400, step, 1, -1, 3));
        notes.set(1, notes.get(1).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL));
        for (int step : new int[]{4, 11}) notes.add(note(440, step, 1, -1, 3));
        for (int step : new int[]{5, 12}) notes.add(note(480, step, 1, -1, 3));
        notes.add(new ScoreNoteEvent(1, .08f, 8, 0, 2, 120f / H, false, 0, 1, 2, 0,
                1, 0, 0, 30, false, 0, false, 0, 0, 1).withStemDirection(-1));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, .5f, 0, 1),
                new MeasureRegion(.5f, 1, 0, 1)), notes, 1, List.of(), List.of());
        int w = W * 2;
        byte[] ink = new byte[w * H];
        Arrays.fill(ink, (byte) 250);
        for (int y = 60; y <= 120; y++) Arrays.fill(ink, y * w + 409, y * w + 411, (byte) 40);
        var untied = MixedQuartetTriplets.heldInnerQuarter(score, ink, ink.clone(), w, H);
        assertEquals(1, untied.notes().get(1).tupletDivisor());
        assertEquals(1, untied.notes().get(1).unbeamedDurationBeats(), 0);
        assertFalse(untied.notes().get(7).tiedFromPrevious());
        for (int x = 410; x < 530; x++) {
            float t = (x - 400) / 140f;
            ink[Math.round(120 + 64 * t * (1 - t)) * w + x] = 40;
        }
        var tied = MixedQuartetTriplets.heldInnerQuarter(score, ink, ink.clone(), w, H);
        assertTrue(tied.notes().get(7).tiedFromPrevious());
        assertEquals(3, tied.notes().get(0).tupletDivisor());
        assertEquals(3, tied.notes().get(2).tupletDivisor());
        var erased = ink.clone();
        for (int y = 65; y < 108; y++) Arrays.fill(erased, y * w + 409, y * w + 411, (byte) 250);
        assertSame(score, MixedQuartetTriplets.heldInnerQuarter(score, ink, erased, w, H));
    }
}
