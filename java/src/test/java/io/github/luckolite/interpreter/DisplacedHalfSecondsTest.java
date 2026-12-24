// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class DisplacedHalfSecondsTest {
    private static final int W = 640, H = 300;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(30, 110, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(170, 250, 20, 1, 2));
    private final byte[] gray = new byte[W * H];

    private static ScoreNoteEvent note(int x, int y, int step, int hand, int stem, int duration) {
        return new ScoreNoteEvent(0, x / (float) W, step, hand, 2, y / (float) H,
                false, 0, duration == 0 ? 2 : 0, 2, duration).withStemDirection(stem);
    }

    private void hollow(int x, int y) {
        for (int dy = -9; dy <= 9; dy++) for (int dx = -14; dx <= 14; dx++) {
            double distance = dx * dx + 2.1 * dy * dy;
            if (distance >= 40 && distance <= 204) gray[(y + dy) * W + x + dx] = 0;
        }
    }

    @Test public void openSecondSharesTheOtherHandsPulseWithoutMovingTheHeads() {
        var row = List.of(note(87, 220, 3, 1, 0, 0), note(113, 210, 4, 1, 0, 1),
                note(114, 190, 6, 1, -1, 1), note(115, 80, 3, 0, 1, 2),
                note(115, 60, 5, 0, 1, 2), note(320, 90, 2, 0, 1, 2));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .01f, .98f)), row);
        Arrays.fill(gray, (byte) 255);
        for (int y = 190; y <= 270; y++) gray[y * W + 100] = 0;
        hollow(87, 220);
        hollow(113, 210);
        assertSame(score, OpenChordHeads.apply(score, gray, gray, W, H, STAFFS));
        hollow(114, 190);
        var repaired = OpenChordHeads.apply(score, gray, gray, W, H, STAFFS);
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        PairedChordSequence.place(repaired.notes(), out, 4);
        assertEquals(5, out.size());
        for (int i = 0; i < 5; i++) {
            var n = repaired.notes().get(i);
            assertEquals(row.get(i).positionInMeasure(), n.positionInMeasure(), 0);
            assertEquals(2, n.unbeamedDurationBeats(), 0);
            assertEquals(0, out.get(n).onset(), 0);
        }
    }
}
