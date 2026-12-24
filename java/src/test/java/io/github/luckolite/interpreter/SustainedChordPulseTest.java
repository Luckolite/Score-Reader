// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class SustainedChordPulseTest {
    private static final List<MeasureRegion> BAR = List.of(new MeasureRegion(0, 1, 0, 1));

    private static byte[] chord(boolean filled, boolean dots) {
        byte[] image = new byte[400 * 200];
        Arrays.fill(image, (byte) 255);
        for (int y = 60; y <= 163; y++) image[y * 400 + 70] = 0;
        for (int y : new int[]{70, 90, 110}) {
            for (int j = y - 5; j <= y + 5; j++) {
                image[j * 400 + 90] = 0;
                if (filled && y == 70) Arrays.fill(image, j * 400 + 70, j * 400 + 91, (byte) 0);
                if ((dots || y != 70) && Math.abs(y - j) <= 3)
                    Arrays.fill(image, j * 400 + 143, j * 400 + 150, (byte) 0);
            }
        }
        return image;
    }

    @Test public void everyHeadNeedsItsOwnDotAndTheFlaggedHeadMustBeHollow() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 3; i++) {
            notes.add(new ScoreNoteEvent(0, .2f, 7 - 2 * i, 0, 1, (70 + i * 20) / 200f, false,
                    0, i == 0 ? 1 : 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, i == 0 ? 0 : 2).withStemDirection(-1));
        }
        var score = new ScorePageInterpretation(BAR, notes);
        var staff = List.of(new PlayingTechniqueDetector.Staff(60, 140, 20, 0, 1));
        var meter = new ScoreMeterChange(0, 4, 4);
        byte[] clear = chord(false, true);
        var fixed = DottedOpenChordInk.apply(score, meter, clear, clear.clone(), 400, 200, staff);
        for (var n : fixed.notes()) assertEquals(3, ScoreNoteTiming.writtenDurationBeats(n), .0001);
        for (var control : List.of(chord(true, true), chord(false, false)))
            assertSame(score, DottedOpenChordInk.apply(score, meter, clear, control, 400, 200, staff));
    }

    @Test public void ringingChordDoesNotObscureIndependentEighths() {
        for (boolean aligned : new boolean[]{true, false}) {
            var notes = new ArrayList<ScoreNoteEvent>();
            for (int tick = 0; tick < 6; tick++) {
                float x = .08f + tick * .15f;
                if (tick == 0) notes.add(new ScoreNoteEvent(0, x, 2, 1, 2, .7f, false,
                        1, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withStemDirection(-1));
                notes.add(new ScoreNoteEvent(0, !aligned && tick == 2 ? x + .05f : x, 6, 1, 2, .6f,
                        false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
                int count = tick == 3 ? 1 : 3;
                for (int j = 0; j < count; j++) {
                    var n = new ScoreNoteEvent(0, x + j * .05f, j, 0, 2, .3f, false, 0,
                            count == 1 ? 1 : 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1);
                    notes.add(tick == 5 ? n.withTupletRatio(3, 2) : n);
                }
            }
            var score = new ScorePageInterpretation(BAR, notes)
                    .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
            var fixed = AlignedTupletPulses.reconcile(score, 0, null);
            if (aligned) assertEquals(15, fixed.notes().stream().filter(n -> n.tupletDivisor() == 3).count());
            else assertSame(score, fixed);
        }
    }
}
