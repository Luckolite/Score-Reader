// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

public final class SlurredChordTripletTest {
    private static final int W = 400, H = 400;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(96, 160, 16, 0, 2),
            new PlayingTechniqueDetector.Staff(260, 324, 16, 1, 2));

    private static ScorePageInterpretation score(int meterBar, int beats, int bassEnd) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        var columns = new ArrayList<ScoreBeamSource.Column>();
        notes.add(new ScoreNoteEvent(0, .1f, 4, 0, 2, .32f, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2));
        origins.add(Optional.empty());
        for (int x : new int[]{130, 205, 280}) {
            var members = new ArrayList<ScoreBeamSource.Anchor>();
            for (int y : new int[]{128, 160}) {
                var anchor = new ScoreBeamSource.Anchor(0, notes.size());
                members.add(anchor);
                origins.add(Optional.of(anchor));
                notes.add(new ScoreNoteEvent(0, x / 320f, (160 - y) / 8, 0, 2,
                        y / (float) H, false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1));
            }
            columns.add(new ScoreBeamSource.Column(members));
        }
        for (int i = 0; i < 2; i++) {
            notes.add(new ScoreNoteEvent(0, i == 0 ? .1f : .5f, 4, 1, 2, .73f,
                    false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, i == 0 ? 2 : bassEnd));
            origins.add(Optional.empty());
        }
        var group = new ScoreBeamSource.Group("rail", columns.subList(0, 2), List.of(1), List.of());
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, .8f, .02f, .98f),
                new MeasureRegion(.8f, 1, .02f, .98f)), notes, 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(meterBar, beats, 4)), List.of())
                .withBeamSource(new ScoreBeamSource(List.of(group), List.of(), origins));
    }

    private static void box(byte[] ink, int x, int y, int w, int h) {
        for (int row = y; row < y + h; row++)
            Arrays.fill(ink, row * W + x, row * W + x + w, (byte) 0);
    }

    private static byte[] raster(boolean flat) {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int x : new int[]{130, 205, 280}) {
            for (int y : new int[]{128, 160}) box(ink, x - 8, y - 4, 17, 9);
            box(ink, x - 9, 128, 3, 89);
        }
        box(ink, 121, 208, 153, 9);
        for (int x = 160; x <= 250; x++) box(ink, x, flat ? 94 : 94 + (x - 205) / 9, 1, 5);
        box(ink, 201, 98, 5, 6);
        box(ink, 211, 98, 6, 6);
        box(ink, 202, 104, 13, 2);
        box(ink, 205, 106, 8, 3);
        box(ink, 207, 109, 8, 6);
        box(ink, 195, 110, 6, 5);
        box(ink, 196, 115, 17, 2);
        box(ink, 199, 117, 11, 2);
        return ink;
    }

    private static ScorePageInterpretation recover(ScorePageInterpretation score, byte[] a, byte[] b) {
        return PrintedBeamCompletion.apply(score, a, b, W, H, STAFFS);
    }

    @Test public void closesBothClocksWithoutInventingAMeter() {
        var score = score(1, 2, 1);
        var ink = raster(false);
        assertTrue(CurledTupletThree.belowCurve(ink, W, H, 205, 128, 16));
        var fixed = recover(score, ink, ink.clone());
        for (int i = 1; i <= 6; i++) assertEquals(score.notes().get(i).withTupletRatio(3, 2), fixed.notes().get(i));
        var beam = fixed.beamSource().groups().get(0);
        assertEquals(ScoreBeamSource.TupletMark.NUMBERED, beam.tupletMark());
        assertEquals(List.of(1, 1), beam.bridges());
        assertEquals(score.meterChanges(), fixed.meterChanges());
        var spans = new float[]{4, 2};
        WrittenThreeBeatSpans.apply(fixed, ink, ink.clone(), W, H, spans);
        assertArrayEquals(new float[]{3, 2}, spans, 0);
        assertEquals(fixed, recover(fixed, ink, ink.clone()));
    }

    @Test public void requiresTwoClocksAndRespectsExplicitMeter() {
        var ink = raster(false);
        for (var score : List.of(score(1, 2, 2), score(0, 4, 1)))
            assertEquals(score, recover(score, ink, ink.clone()));
        var explicit = recover(score(0, 3, 1), ink, ink.clone());
        assertEquals(3, explicit.notes().get(1).tupletDivisor());
        var spans = new float[]{4, 4};
        WrittenThreeBeatSpans.apply(explicit, ink, ink.clone(), W, H, spans);
        assertEquals(4, spans[0], 0);
    }

    @Test public void rejectsFlatRulesAndMissingInkInEitherImage() {
        var score = score(1, 2, 1);
        var ink = raster(false);
        var damaged = ink.clone();
        box(damaged, 201, 100, 12, 6);
        var broken = ink.clone();
        for (int y = 208; y < 217; y++) Arrays.fill(broken, y * W + 230, y * W + 255, (byte) 255);
        for (var other : List.of(raster(true), damaged, broken)) {
            assertEquals(score, recover(score, ink, other));
            assertEquals(score, recover(score, other, ink));
        }
    }
}
