// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class PrintedRestGapTest {
    private static final int W = 800, H = 280;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(50, 90, 10, 0, 2),
            new PlayingTechniqueDetector.Staff(180, 220, 10, 1, 2));

    private static byte[] paper(boolean marks) {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        int[] rest = {526, 799, 991, 511, 510, 448, 192, 192, 224, 224, 96, 112, 112, 48, 56, 56, 24};
        for (int top : new int[]{50, 180}) {
            for (int y = top; y <= top + 40; y += 10) Arrays.fill(ink, y * W, (y + 1) * W, (byte) 0);
            if (!marks) continue;
            for (int start : new int[]{40, 400}) for (int i : new int[]{1, 2, 4, 5}) {
                int x = start + 30 + i * 60;
                for (int y = 0; y < rest.length; y++)
                    for (int k = 0; k < 10; k++) if ((rest[y] & (1 << k)) != 0)
                        ink[(top + 13 + y) * W + x - 5 + k] = 0;
            }
        }
        return ink;
    }

    private static ScorePageInterpretation page(boolean both) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < 2; m++) for (int hand = 0; hand < (both ? 2 : 1); hand++)
            for (float x : new float[]{1f / 12, 7f / 12})
                notes.add(new ScoreNoteEvent(m, x, 3, hand, 2, hand == 0 ? .27f : .73f, false, 0,
                        1, 0, 0, 1, 0, 0, hand == 0 ? 30 : 18, false, 0, false, 0, 0, 1, 1,
                        ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL));
        return new ScorePageInterpretation(List.of(
                new MeasureRegion(.05f, .5f, .05f, .95f), new MeasureRegion(.5f, .95f, .05f, .95f)),
                notes, 0, List.of(), List.of(), List.of(), List.of());
    }

    @Test public void countRepeatedRestsAndKeepTheirOwners() {
        var ink = paper(true);
        var score = page(true);
        var fixed = PrintedBeamCompletion.apply(score, ink, ink.clone(), W, H, STAFFS);
        assertEquals(16, fixed.rests().size());
        assertEquals(16, fixed.clockContextSource().restCount());
        assertEquals(List.of(new ScoreMeterChange(0, 6, 8)), fixed.meterChanges());
        for (var n : fixed.notes()) assertEquals(1, n.followingRestBeats(), 0);
        assertEquals(fixed, PrintedBeamCompletion.apply(fixed, ink, ink.clone(), W, H, STAFFS));
    }

    @Test public void requireIndependentInkAndAgreementAcrossHands() {
        var ink = paper(true);
        var single = page(false);
        var both = page(true);
        assertSame(single, PrintedBeamCompletion.apply(single, ink, ink.clone(), W, H, STAFFS));
        assertSame(both, PrintedBeamCompletion.apply(both, ink, paper(false), W, H, STAFFS));
        var printed = both.withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
        assertSame(printed, PrintedBeamCompletion.apply(printed, ink, ink.clone(), W, H, STAFFS));
    }

    @Test public void neverInferAnOpeningFromALaterPage() {
        var ink = paper(true);
        var original = page(true);
        var later = original.withBeamSource(
                ScoreBeamSource.capture(3, original.notes().size(), List.of(), List.of()));
        assertSame(later, PrintedBeamCompletion.apply(later, ink, ink.clone(), W, H, STAFFS));
    }

    @Test public void keepExistingRestIndicesAndRejectConflictingLengths() {
        var ink = paper(true);
        var rest = new ScoreRestEvent(0, .25f, .25f, .06f, 0, 2, .5);
        var original = page(true).withRests(List.of(rest));
        var fixed = PrintedBeamCompletion.apply(original, ink, ink.clone(), W, H, STAFFS);
        assertEquals(16, fixed.rests().size());
        assertEquals(rest, fixed.rests().get(0));
        var other = new ScoreRestEvent(0, .25f, .25f, .06f, 0, 2, 1);
        var ambiguous = page(true).withRests(List.of(other));
        assertSame(ambiguous, PrintedBeamCompletion.apply(ambiguous, ink, ink.clone(), W, H, STAFFS));
    }
}
