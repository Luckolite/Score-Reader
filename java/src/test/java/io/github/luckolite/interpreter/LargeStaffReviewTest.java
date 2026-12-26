// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LargeStaffReviewTest {
    private static final int W = 2400, H = 720;

    private static byte[] staff(int gap, int count, boolean bodies) {
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int line = 0; line < count; line++) {
            int y = 200 + gap * line;
            Arrays.fill(gray, y * W + 220, y * W + 2080, (byte) 0);
        }
        for (int y = 200; y < 200 + 4 * gap; y++)
            for (int x : new int[]{410, 710, 1010, 1410})
                Arrays.fill(gray, y * W + x, y * W + x + 4, (byte) 0);
        if (bodies)
            for (int i = 0; i < 4; i++)
                for (int x : new int[]{500, 800, 1100}) {
                    int y = 200 + i * gap + gap / 2;
                    for (int row = y - 9; row <= y + 9; row++)
                        Arrays.fill(gray, row * W + x, row * W + x + 32, (byte) 0);
                }
        return gray;
    }

    private static ScorePageInterpretation line(int clef, int attacks) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < attacks; i++)
            notes.add(new ScoreNoteEvent(i / 3, .2f + .3f * (i % 3), i, 0, 1,
                    .5f, false, 0, 0).withBeamAndStem(0, 1, 1).withClef(clef));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, .5f, 0, 1),
                new MeasureRegion(.5f, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
    }

    @Test public void fiveLargeRulesWithMusicCanTriggerASmallerRead() {
        var empty = new ScorePageInterpretation(List.of(), List.of());
        assertEquals(1100, LargeStaffReview.width(empty, staff(48, 5, true), W, H));
        assertEquals(0, LargeStaffReview.width(line(ScoreNoteEvent.CLEF_TREBLE, 6), staff(48, 5, true), W, H));
        for (var source : List.of(staff(48, 5, false), staff(48, 4, true), staff(48, 6, true),
                staff(40, 5, true), staff(66, 5, true), new byte[0]))
            assertEquals(0, LargeStaffReview.width(empty, source, W, H));
    }

    @Test public void acceptOnlyCompleteBarsWithResolvedClefsAndMeter() {
        var read = line(ScoreNoteEvent.CLEF_ALTO, 6);
        assertTrue(LargeStaffReview.accepts(read));
        assertFalse(LargeStaffReview.accepts(line(ScoreNoteEvent.CLEF_UNKNOWN, 6)));
        assertFalse(LargeStaffReview.accepts(line(ScoreNoteEvent.CLEF_ALTO, 5)));
        assertFalse(LargeStaffReview.accepts(read.withMeterChanges(List.of())));
        assertFalse(LargeStaffReview.accepts(read.withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)))));
        assertFalse(LargeStaffReview.accepts(read.withRests(List.of(
                new ScoreRestEvent(1, .3f, .2f, .01f, 0, 1, 1)))));
    }
}
