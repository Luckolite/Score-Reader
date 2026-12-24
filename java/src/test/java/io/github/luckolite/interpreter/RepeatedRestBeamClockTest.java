// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public class RepeatedRestBeamClockTest {
    private static final int W = 1200, H = 300;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(60, 140, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(190, 270, 20, 1, 2));

    private static void ink(byte[] plane, int x, int y, int width, int height) {
        for (int row = y; row < y + height; row++)
            Arrays.fill(plane, row * W + x, row * W + x + width, (byte) 0);
    }

    private static ScorePageInterpretation sample(byte[] plane, boolean missingBeam, boolean alienRest) {
        Arrays.fill(plane, (byte) 255);
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int m = 0; m < 3; m++) {
            bars.add(new MeasureRegion(m / 3f, (m + 1) / 3f, .1f, .96f));
            double value = m == 2 ? 1 : .25;
            rests.add(new ScoreRestEvent(m, .08f, 1f/3, .12f, 0, 2, .5));
            rests.add(new ScoreRestEvent(m, .20f, 1f/3, .12f, 0, 2, value));
            for (int k = 0; k < 4; k++) {
                var head = new ScoreNoteEvent(m, .32f + k * .13f, 5, 0, 2, .3f, false, 0,
                        k == 0 ? 2 : k == 1 ? 3 : k == 2 ? 1 : 0,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY, k == 3 ? 1 : 0).withStemDirection(-1);
                notes.add(k == 0 ? head.withLeadingRest((float) (.5 + value)) : head);
            }
            for (int i = 0; i < (missingBeam && m == 1 ? 2 : 3); i++)
                ink(plane, 400*m+128, 96+i*16, 28, 10);
            if (alienRest && m == 2) continue;
            ink(plane, 400*m+76, 76, 8, 46);
        }
        // Extra eighths finish the common pulse without changing the opening geometry.
        for (int m = 0; m < 3; m++)
            notes.add(new ScoreNoteEvent(m, .88f, 5, 0, 2, .3f, false, 0, 1,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1));
        return new ScorePageInterpretation(bars, notes, 0, List.of(), List.of(), List.of(), rests);
    }

    @Test public void repeatedInkAndClosedDurationAgree() {
        var plane = new byte[W*H];
        var original = sample(plane, false, false);
        var fixed = RepeatedRestBeamClock.apply(original, plane, W, H, STAFFS);
        assertEquals(List.of(new ScoreMeterChange(0, 3, 4)), fixed.meterChanges());
        assertEquals(.25, fixed.rests().get(5).durationBeats(), 0);
        assertEquals(3, fixed.notes().get(8).beamCount());
        assertEquals(.75, fixed.notes().get(8).leadingRestBeats(), 0);
        assertSame(fixed, RepeatedRestBeamClock.apply(fixed, plane, W, H, STAFFS));
    }

    @Test public void preserveConflictingEvidence() {
        var plane = new byte[W*H];
        for (int i = 0; i < 3; i++) {
            var page = sample(plane, i==0, i==1);
            if (i == 2) page = page.withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
            assertSame(page, RepeatedRestBeamClock.apply(page, plane, W, H, STAFFS));
        }
    }

    @Test public void aSeparateAugmentationPreventsMovingTheDot() {
        var plane = new byte[W*H];
        Arrays.fill(plane, (byte) 255);
        var shortHead = new ScoreNoteEvent(0, .3f, 6, 0, 2, 110f/H, false, 1, 3,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1);
        var next = new ScoreNoteEvent(0, .4f, 5, 0, 2, 120f/H, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1);
        assertFalse(RepeatedRestBeamClock.aboveNext(plane,W,H,20,0,400,shortHead,List.of(next)));
        ink(plane,157,97,7,7);
        assertTrue(RepeatedRestBeamClock.aboveNext(plane,W,H,20,0,400,shortHead,List.of(next)));
        ink(plane,137,107,7,7);
        assertFalse(RepeatedRestBeamClock.aboveNext(plane,W,H,20,0,400,shortHead,List.of(next)));
    }
}
