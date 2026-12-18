// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public final class BracketedUpperOctaveOwnerTest {
    private static final int W = 570, H = 600, GAP = 16;
    private static final int START = 85;

    private static List<Integer> apply(boolean rightUpright, int firstAttack) {
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int centerY : new int[] {280, 292})
            for (int y = centerY - 7; y <= centerY + 7; y++)
                for (int x = START; x <= START + 14; x++) {
                    double radius = Math.pow((x - START - 7) / 7.0, 2)
                            + Math.pow((y - centerY) / 7.0, 2);
                    if (radius <= 1.1 && radius >= .3) gray[y * W + x] = 0;
                }
        for (int x = 108; x <= 393; x++)
            if ((x - 108) % 15 < 7 || x >= 388) gray[295 * W + x] = 0;
        for (int y = 276; y <= 295; y++) gray[y * W + 393] = 0;
        Arrays.fill(gray, 326 * W + START, 326 * W + 422, (byte) 0);
        for (int y = 307; y <= 326; y++) {
            gray[y * W + START] = 0;
            if (rightUpright) gray[y * W + 421] = 0;
        }

        var staffs = List.of(
                new PlayingTechniqueDetector.Staff(20, 84, GAP, 0, 2),
                new PlayingTechniqueDetector.Staff(81, 145, GAP, 1, 2),
                new PlayingTechniqueDetector.Staff(380, 444, GAP, 0, 2),
                new PlayingTechniqueDetector.Staff(505, 569, GAP, 1, 2));
        var regions = List.of(new MeasureRegion(0, 1, .02f, .34f),
                new MeasureRegion(0, 1, .62f, .97f));
        var notes = List.of(
                note(0, 200, 122, 1), note(1, firstAttack, 420, 0),
                note(1, 300, 425, 0), note(1, 453, 418, 0), note(1, 300, 550, 1));
        return OctaveMarkDetector.apply(List.of(), staffs, regions, notes, gray, W, H)
                .stream().map(ScoreNoteEvent::octaveShift).toList();
    }

    private static ScoreNoteEvent note(int measure, int x, int y, int staff) {
        return new ScoreNoteEvent(measure, x / (float) W, 0, staff, 2,
                y / (float) H, false, 0, 0, 2, 1);
    }

    @Test public void separateClosedBracketAnchorsShiftToTheNextUpperStaff() {
        assertEquals(List.of(0, 1, 1, 0, 0), apply(true, START + 3));
    }

    @Test public void missingBracketEndPreservesTheUpwardHookOwner() {
        assertEquals(List.of(-1, 0, 0, 0, 0), apply(false, START + 3));
    }

    @Test public void bracketRequiresTheNextOpeningAttack() {
        assertEquals(List.of(-1, 0, 0, 0, 0), apply(true, START + 60));
    }
}
