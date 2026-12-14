// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class RaisedBassOverlapTest {
    private static final ScoreRestEvent TOP = new ScoreRestEvent(0, .125f, .46f, .04f, 0, 2, .5);
    private static final ScoreRestEvent LOW = new ScoreRestEvent(0, .126f, .461f, .043f, 1, 2, .5);

    private static List<ScoreNoteEvent> run(int beats, float x) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < beats; i++)
            notes.add(new ScoreNoteEvent(0, x + i * .08f, i % 5, 1, 2, .61f, false, 0, 3, 2, 0));
        return notes;
    }

    private static SixteenthRestDetector.Detection read(List<ScoreNoteEvent> notes, ScoreRestEvent... rests) {
        var dots = Arrays.stream(rests).map(r -> new SixteenthRestDetector.RestDot(.15f, r.pageY(), r)).toList();
        return SixteenthRestDetector.resolveRaisedOverlap(
                new SixteenthRestDetector.Detection(List.of(rests), dots), notes);
    }

    @Test
    public void keepsUpperGlyphAndItsOwnDotInBothOrders() {
        for (var pair : List.of(List.of(TOP, LOW), List.of(LOW, TOP))) {
            var result = read(run(8, .13f), pair.toArray(new ScoreRestEvent[0]));
            assertEquals(List.of(TOP), result.rests());
            assertEquals(1, result.dots().size());
            assertSame(TOP, result.dots().get(0).rest());
        }
    }

    @Test
    public void requiresBothOwnersAndAlignedBassRun() {
        assertEquals(List.of(LOW), read(run(8, .13f), LOW).rests());
        for (var ns : List.of(run(3, .13f), run(8, .22f)))
            assertEquals(List.of(TOP, LOW), read(ns, TOP, LOW).rests());
    }

    @Test
    public void keepsDistinctRestBodiesAndValues() {
        for (var r : List.of(new ScoreRestEvent(0, .126f, .55f, .04f, 1, 2, .5),
                new ScoreRestEvent(0, .126f, .46f, .04f, 1, 2, .25),
                new ScoreRestEvent(0, .126f, .46f, .06f, 1, 2, .5),
                new ScoreRestEvent(1, .126f, .46f, .04f, 1, 2, .5)))
            assertEquals(List.of(TOP, r), read(run(8, .13f), TOP, r).rests());
    }

    @Test
    public void chordHeadsAndStaggeredSecondsDoNotCountAsSeparateAttacks() {
        var chord = new ArrayList<>(run(3, .13f));
        chord.addAll(run(3, .135f));
        chord.addAll(run(3, .14f));
        assertEquals(List.of(TOP, LOW), read(chord, TOP, LOW).rests());
    }

    @Test
    public void aLongBassVoiceOrASecondAmbiguousColumnPreservesBothReadings() {
        var mixed = new ArrayList<>(run(8, .13f));
        mixed.add(new ScoreNoteEvent(0, .13f, 0, 1, 2, .62f, false, 0, 0, 2, 2));
        assertEquals(List.of(TOP, LOW), read(mixed, TOP, LOW).rests());
        var nextTop = new ScoreRestEvent(0, .29f, .46f, .04f, 0, 2, .5);
        var nextLow = new ScoreRestEvent(0, .29f, .46f, .04f, 1, 2, .5);
        assertEquals(List.of(TOP, LOW, nextTop, nextLow),
                read(run(8, .13f), TOP, LOW, nextTop, nextLow).rests());
    }
}
