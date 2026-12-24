// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class HollowStaffPitchTest {
    private static final int W = 600, H = 420, X = 300, Y = 120;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(80, 160, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(260, 340, 20, 1, 2));
    private final byte[] gray = new byte[W * H];

    private ScorePageInterpretation source(int stem, boolean second) {
        Arrays.fill(gray, (byte) 255);
        for (int j = -12; j <= 12; j++) for (int i = -14; i <= 14; i++) {
            if (i * i + j * j > 150 || Math.abs(i + j) <= 4 && Math.abs(j) <= 6) continue;
            gray[(Y + j) * W + X + i] = 0;
        }
        for (int j = -1; j <= 1; j++) Arrays.fill(gray, (Y+j)*W+X-50, (Y+j)*W+X+51, (byte) 0);
        var n = new ScoreNoteEvent(0, .5f, 4 + stem, 0, 2, (Y - stem * 5f) / H, false, 1, 0, 0, 2)
                .withStemDirection(stem);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .9f)),
                second ? List.of(n, n.withStaffStep(4)) : List.of(n));
    }

    private ScorePageInterpretation read(ScorePageInterpretation score) {
        return HollowStaffPitch.apply(score, gray, W, H, STAFFS);
    }

    @Test public void staffInkCrossingBothCounterHalvesPreservesWrittenSigns() {
        for (int stem : new int[]{1,-1}) {
            var score = source(stem, false);
            var fixed = read(score);
            var n = fixed.notes().get(0);
            assertEquals(4, n.staffStep());
            assertEquals(0, n.writtenAccidental());
            assertEquals(1, n.augmentationDots());
            assertEquals(stem, n.stemDirection());
            assertSame(fixed, read(fixed));
        }
    }

    @Test public void aSecondOrAClosedCounterCannotMove() {
        var chord = source(1, true);
        assertSame(chord, read(chord));
        var score = source(-1, false);
        for (int j = -6; j <= 6; j++) Arrays.fill(gray, (Y+j)*W+X-8, (Y+j)*W+X+9, (byte) 0);
        assertSame(score, read(score));
    }

    @Test public void detachedInkIsNotAStaffLine() {
        var score = source(1, false);
        for (int j = -1; j <= 1; j++) Arrays.fill(gray, (Y+j)*W+X-50, (Y+j)*W+X+51, (byte) 255);
        assertSame(score, read(score));
    }
}
