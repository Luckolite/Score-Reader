// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RecurringEnsembleRhythmTest {
    private static final int W = 600, H = 540;
    private final byte[] ink = new byte[W * H];
    private final List<PlayingTechniqueDetector.Staff> lines = new ArrayList<>();

    public RecurringEnsembleRhythmTest() {
        Arrays.fill(ink, (byte) 255);
        for (int i = 0; i < 4; i++)
            lines.add(new PlayingTechniqueDetector.Staff(50 + i * 110, 98 + i * 110, 12, i, 4));
    }

    private ScorePageInterpretation read(ScorePageInterpretation s) {
        return RecurringEnsembleRhythm.apply(s, ink, W, H, lines);
    }

    private ScorePageInterpretation opening() {
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < 4; i++) {
            float y = (74 + 110f * i) / H;
            if (i != 1) rests.add(new ScoreRestEvent(0, .01f, y, 36f / H, i, 4, 1));
            notes.add(new ScoreNoteEvent(0, .45f, 2, i, 4, y, false, 0, i == 3 ? 1 : 0, 2, i == 3 ? 0 : 2)
                    .withLeadingRest(i == 1 ? 0 : 1).withStemDirection(1));
            notes.add(new ScoreNoteEvent(0, .78f, 2, i, 4, y, false, 0, 0, 2, 2).withStemDirection(1));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .01f, .99f)), notes)
                .withRests(rests).withMeterChanges(List.of(new ScoreMeterChange(0, 2, 2)));
    }

    @Test public void cutSignsDoNotDelayAlignedHalves() {
        for (int j = 400; j <= 408; j++) ink[j * W + 265] = ink[j * W + 275] = 0;
        var result = read(opening());
        assertTrue(result.rests().isEmpty());
        for (var n : result.notes()) {
            assertEquals(2, ScoreNoteTiming.writtenDurationBeats(n), 0);
            assertEquals(0, n.leadingRestBeats(), 0);
        }
    }

    @Test public void filledHeadPreventsConsensus() {
        for (int j = 400; j <= 408; j++) Arrays.fill(ink, j * W + 265, j * W + 276, (byte) 0);
        var score = opening();
        assertSame(score, read(score));
    }

    private ScorePageInterpretation repeat() {
        var notes = new ArrayList<ScoreNoteEvent>();
        var beams = new ArrayList<ScoreBeamSource.Group>();
        var bars = new ArrayList<MeasureRegion>();
        for (int m = 0; m < 2; m++) {
            bars.add(new MeasureRegion(.5f * m, .5f * (m + 1), .1f, .9f));
            var cols = new ArrayList<ScoreBeamSource.Column>();
            for (int i = 0; i < 4; i++) {
                if (i < 3) cols.add(new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, notes.size()))));
                notes.add(new ScoreNoteEvent(m, .1f * (1 + i), 2, 1, 4, 200f / H, false, i >= 2 ? 1 : 0,
                        i < 2 ? 2 + m : 3 - i, 2, i == 3 ? 2 : 0).withStemDirection(1));
            }
            beams.add(new ScoreBeamSource.Group("row" + m, cols, List.of(m == 0 ? 3 : 7, 1), List.of()));
        }
        return new ScorePageInterpretation(bars, notes)
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), beams, List.of()));
    }

    private void stripe(int y) {
        for (int j = y - 2; j <= y + 2; j++) Arrays.fill(ink, j * W + 37, j * W + 67, (byte) 0);
    }

    @Test public void thirdBeamRequiresIndependentInk() {
        var score = repeat();
        stripe(170);
        stripe(158);
        assertSame(score, read(score));
        stripe(146);
        var repaired = read(score);
        assertEquals(3, repaired.notes().get(0).beamCount());
        assertEquals(3, repaired.notes().get(1).beamCount());
        assertEquals(List.of(7, 1), repaired.beamSource().groups().get(0).bridges());
        assertSame(repaired, read(repaired));
    }

    @Test public void splitStemStripeNeedsInkOnBothMeasures() {
        var score = repeat();
        var notes = new ArrayList<>(score.notes());
        notes.set(5, notes.get(5).withBeamCount(2));
        score = score.withNotes(notes, java.util.stream.IntStream.range(0, notes.size()).boxed().toList());
        stripe(170);
        stripe(158);
        stripe(146);
        assertSame(score, read(score));
        for (int y = 142; y < 176; y++)
            System.arraycopy(ink, y * W + 37, ink, y * W + 337, 30);
        var result = read(score);
        for (int i : new int[] {0, 1, 4, 5}) assertEquals(3, result.notes().get(i).beamCount());
        assertSame(result, read(result));
    }
}
