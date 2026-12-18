// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class SolidLowerOctaveTest {
    private static final int WIDTH = 320, HEIGHT = 250, TOP = 92, GAP = 13;

    @Test
    public void aStaffEdgeClosesThePageLocalSpan() {
        assertEquals(List.of(0, -1, -1), shifts(true, false, true, 0, 1));
        assertEquals(List.of(0, 0, 0), shifts(true, false, false, 0, 1));
    }

    @Test
    public void aShortRuleNeedsAnUpturnedHook() {
        assertEquals(List.of(0, -1, 0), shifts(false, true, true, 0, 1));
        assertEquals(List.of(0, 0, 0), shifts(false, false, true, 0, 1));
    }

    @Test
    public void anInnerStaffCannotOwnTheSolidLowerFallback() {
        assertEquals(List.of(0, 0, 0), shifts(true, false, true, 0, 2));
    }

    private static List<Integer> shifts(boolean longRule, boolean hook, boolean edge,
                                        int staffIndex, int staffCount) {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        int bottom = TOP + 4 * GAP;
        for (int line = 0; line < 5; line++)
            Arrays.fill(gray, (TOP + line * GAP) * WIDTH + 20, (TOP + line * GAP) * WIDTH + 286, (byte) 0);
        if (edge)
            for (int y = TOP; y <= bottom; y++) gray[y * WIDTH + 285] = 0;
        for (int cy : new int[] {165, 175})
            for (int y = cy - 5; y <= cy + 5; y++)
                for (int x = 65; x <= 75; x++) {
                    double radius = Math.pow((x - 70) / 5d, 2) + Math.pow((y - cy) / 5d, 2);
                    if (radius <= 1.07 && radius >= .25) gray[y * WIDTH + x] = 0;
                }
        int right = longRule ? 283 : 101;
        Arrays.fill(gray, 180 * WIDTH + 81, 180 * WIDTH + right + 1, (byte) 0);
        if (hook)
            for (int y = 169; y < 180; y++) gray[y * WIDTH + right] = 0;
        return OctaveMarkDetector.apply(List.of(),
                        List.of(new PlayingTechniqueDetector.Staff(TOP, bottom, GAP, staffIndex, staffCount)),
                        List.of(new MeasureRegion(0, 1, 0, 1)),
                        List.of(note(38, staffIndex, staffCount), note(92, staffIndex, staffCount),
                                note(222, staffIndex, staffCount)), gray, WIDTH, HEIGHT)
                .stream().map(ScoreNoteEvent::octaveShift).toList();
    }

    private static ScoreNoteEvent note(int x, int staffIndex, int staffCount) {
        return new ScoreNoteEvent(0, x / (float) WIDTH, 2, staffIndex, staffCount,
                (TOP + GAP) / (float) HEIGHT, false, 0, 0, 2, 1, 1);
    }
}
