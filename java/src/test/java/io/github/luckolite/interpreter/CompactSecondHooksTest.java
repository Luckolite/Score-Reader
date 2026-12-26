// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class CompactSecondHooksTest {
    private static final int W = 420, H = 220;
    private final byte[] ink = new byte[W * H];
    private final List<PlayingTechniqueDetector.Staff> lines =
            List.of(new PlayingTechniqueDetector.Staff(90, 130, 10, 0, 1));

    private ScorePageInterpretation page(int sign, int other, int step) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(0, 50f / W, 4, 0, 1, .5f,
                false, 0, 1, 2, 0).withStemDirection(sign));
        notes.add(new ScoreNoteEvent(0, 50f / W, 4 - step * sign, 0, 1, (110 + 5 * step * sign) / (float) H,
                false, 0, 1, 2, 0).withStemDirection(other));
        for (int i = 1; i < 5; i++)
            notes.add(new ScoreNoteEvent(0, (50 + 70 * i) / (float) W, 4, 0, 1, .5f,
                    false, 0, i == 4 ? 2 : 1, 2, 0).withStemDirection(1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
    }

    private void flag(int sign, int x) {
        Arrays.fill(ink, (byte) 255);
        for (int y = -5; y <= 35; y++) ink[(110 - y * sign) * W + x] = 0;
        for (int dx = 1; dx <= 9; dx++)
            for (int dy : new int[] {2, 3, 4, 10, 11, 12})
                ink[(110 - sign * (35 - dx - dy)) * W + x + dx] = 0;
    }

    private ScorePageInterpretation read(ScorePageInterpretation page) {
        return DottedFlagClosure.compactFlags(page, ink, ink.clone(), W, H, lines);
    }

    @Test public void bothHeadsFollowOnlyTheInsideShaft() {
        for (int sign : new int[] {-1, 1}) {
            var page = page(sign, 0, 1);
            flag(sign, 50);
            var result = read(page);
            assertEquals(2, result.notes().get(0).beamCount());
            assertEquals(2, result.notes().get(1).beamCount());
            assertSame(result, read(result));
            var opposed = page(sign, -sign, 1);
            assertSame(opposed, read(opposed));
            var third = page(sign, sign, 2);
            assertSame(third, read(third));
            flag(sign, 50 + 6 * sign);
            assertSame(page, read(page));
        }
    }

    @Test public void denseDoubleFlagsAlsoScaleUpWithTheStaff() {
        Arrays.fill(ink, (byte) 255);
        var large = List.of(new PlayingTechniqueDetector.Staff(86, 134, 12, 0, 1));
        for (int y = 68; y <= 115; y++) ink[y * W + 50] = 0;
        for (int dx = 1; dx <= 11; dx++)
            for (int dy : new int[] {2, 3, 4, 5, 12, 13, 14, 15})
                ink[(68 + dx + dy) * W + 50 + dx] = 0;
        var input = page(1, 1, 1);
        var corrected = DottedFlagClosure.compactFlags(input, ink, ink.clone(), W, H, large);
        assertEquals(2, corrected.notes().get(0).beamCount());
        assertEquals(2, corrected.notes().get(1).beamCount());
        var blank = new byte[ink.length];
        Arrays.fill(blank, (byte) 255);
        assertSame(input, DottedFlagClosure.compactFlags(input, ink, blank, W, H, large));
    }

    @Test public void followingLowerUpstemLeavesRoomForAnIndependentDot() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 5; i++)
            notes.add(new ScoreNoteEvent(0, (i < 4 ? 40 + 70 * i : 270) / (float) W,
                    i == 4 ? 1 : 4, 0, 1, (i == 4 ? 125 : 110) / (float) H,
                    false, i == 3 ? 1 : 0, i < 3 ? 1 : 2, 2, 0).withStemDirection(1));
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
        flag(1, 255);
        for (int y = 95; y <= 106; y++) ink[y * W + 264] = 0;
        for (int y = 90; y <= 125; y++) ink[y * W + 275] = 0;
        assertEquals(0, read(page).notes().get(3).augmentationDots());
        for (int y = 104; y <= 106; y++)
            for (int x = 267; x <= 269; x++) ink[y * W + x] = 0;
        assertSame(page, read(page));
    }
}
