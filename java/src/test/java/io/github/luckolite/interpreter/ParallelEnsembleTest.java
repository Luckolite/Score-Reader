// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ParallelEnsembleTest {
    private static final int W = 480, H = 450;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(50, 110, 15, 0, 3),
            new PlayingTechniqueDetector.Staff(200, 260, 15, 1, 3),
            new PlayingTechniqueDetector.Staff(350, 410, 15, 2, 3));

    private static ScoreNoteEvent note(float x, int step, int s, int beams) {
        return new ScoreNoteEvent(0, x, step, s, 3, (110 + s * 150 - step * 7.5f) / H, false,
                0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0).withStemDirection(1);
    }

    @Test public void parallelSixesNeedCompleteAlignedParts() {
        var notes = new ArrayList<ScoreNoteEvent>();
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        for (int s = 0; s < 2; s++)
            for (int i = 0; i < 24; i++)
                notes.add(note(.04f + i * .04f, 3 + i % 2, s, i == 23 ? 1 : 2));
        EnsemblePhrasePulse.place(notes, List.of(), out);
        assertEquals(48, out.size());
        assertEquals(23.0 / 6, out.get(notes.get(47)).onset(), 1e-9);
        assertEquals(1.0 / 6, out.get(notes.get(24)).duration(), 1e-9);
        out.clear();
        notes.remove(24);
        EnsemblePhrasePulse.place(notes, List.of(), out);
        assertTrue(out.isEmpty());
        notes.add(24, note(.06f, 3, 1, 2));
        EnsemblePhrasePulse.place(notes, List.of(), out);
        assertTrue(out.isEmpty());
    }

    @Test public void completeLiteralRestsCloseSparsePartOnTheSameGrid() {
        var notes = new ArrayList<ScoreNoteEvent>();
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        for (int s = 0; s < 2; s++)
            for (int i = 0; i < 24; i++)
                notes.add(note(.04f + i * .04f, 3 + i % 2, s, 2));
        notes.add(note(.04f, 2, 2, 1));
        var last = note(.76f, 3, 2, 0);
        notes.add(last);
        var rests = List.of(new ScoreRestEvent(0, .16f, .8f, .05f, 2, 3, .5),
                new ScoreRestEvent(0, .28f, .8f, .05f, 2, 3, 1),
                new ScoreRestEvent(0, .52f, .8f, .05f, 2, 3, 1));
        EnsemblePhrasePulse.place(notes, rests, out);
        assertEquals(3, out.get(last).onset(), 0);
        out.clear();
        EnsemblePhrasePulse.place(notes, rests.subList(0, 2), out);
        assertFalse(out.containsKey(last));
    }


    private static ScorePageInterpretation example(boolean split, boolean detached) {
        byte[] image = new byte[W * H];
        Arrays.fill(image, (byte) 255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int s = 0; s < 2; s++) for (int x = 30; x < W; x += 120) {
            int y = 40 + 150 * s;
            notes.add(note((x - 8f) / W, 2, s, 0));
            notes.add(note((x + 52f) / W, 0, s, 2));
            for (int j = y; j <= y + 70; j++) {
                if (j <= y + 55) Arrays.fill(image, j * W + x - 1, j * W + x + 2, (byte) 0);
                Arrays.fill(image, j * W + x + 59, j * W + x + 62, (byte) 0);
            }
            int pad = detached ? 8 : 0;
            for (int j = 0; j <= 20; j++)
                if (!(split && s == 1 && j >= 8 && j < 12))
                    Arrays.fill(image, (y + j) * W + x + pad, (y + j) * W + x + 60 - pad, (byte) 0);
        }
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
        return JoinedTremoloStrokes.ensemble(score, image, image, W, H, STAFFS);
    }

    @Test public void onePartResolvesBlurredGuttersInTheOther() {
        var score = example(true, true);
        assertEquals(8, score.tremoloSource().pairs().size());
        try (var session = ScoreNoteTiming.beginTimingSession(score)) {
            for (int i = 0; i < score.notes().size(); i++) {
                var n = score.notes().get(i);
                assertEquals((i % 8) * .5, ScoreNoteTiming.beatInMeasure(n, score.notes(), 4), 0);
                assertEquals(.5, ScoreNoteTiming.advanceDurationBeats(n), 0);
            }
        }
    }

    @Test public void beamsAndUnresolvedBlocksAreNotDetachedStrokes() {
        assertTrue(example(true, false).tremoloSource().pairs().isEmpty());
        assertTrue(example(false, true).tremoloSource().pairs().isEmpty());
    }
}
