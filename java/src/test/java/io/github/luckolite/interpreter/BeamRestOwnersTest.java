// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class BeamRestOwnersTest {
    private static final int W = 300, H = 270;
    private final byte[] ink = new byte[W * H];

    public BeamRestOwnersTest() {
        Arrays.fill(ink, (byte) 255);
    }

    private void rect(int left, int top, int right, int bottom) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(ink, y * W + left, y * W + right + 1, (byte) 0);
    }

    private ScoreNoteEvent note(int x, int y, int count, int beams) {
        return new ScoreNoteEvent(0, x / (float) W, 1, 1, count, y / (float) H, false, 0, beams);
    }

    private ScoreRestEvent read(ScoreRestEvent rest, ScoreNoteEvent... notes) {
        var found = new SixteenthRestDetector.Detection(List.of(rest), List.of());
        var staffs = List.of(new SixteenthRestDetector.Staff(22, 86, 16, 0, rest.staffCount()),
                new SixteenthRestDetector.Staff(158, 222, 16, 1, rest.staffCount()));
        return SixteenthRestDetector.beamRestOwners(found, ink, W, H,
                List.of(new MeasureRegion(0, 1, 0, 1)), staffs, List.of(notes)).rests().get(0);
    }

    @Test public void raisedEighthFollowsOnlyAnAttachedBassBeam() {
        var rest = new ScoreRestEvent(0, 100f / W, 147f / H, 26f / H, 0, 2, .5);
        var bass = note(144, 155, 2, 1);
        rect(134, 155, 135, 206);
        rect(100, 200, 133, 200);
        assertSame(rest, read(rest, bass)); // staff rule alone
        rect(100, 200, 128, 206);
        assertSame(rest, read(rest, bass)); // disconnected
        rect(129, 200, 133, 206);
        assertSame(rest, read(rest, note(75, 155, 2, 1), bass)); // earlier bass attack
        assertSame(rest, read(rest, bass.withStemDirection(1)));
        var result = read(rest, bass);
        assertEquals(1, result.staffIndex());
        assertEquals(.5, result.durationBeats(), 0);
    }

    @Test public void bothPostsAndAnAttachedBeamAreRequired() {
        var rest = new ScoreRestEvent(0, 150f / W, 176f / H, 56f / H, 1, 3, 1);
        var a = note(120, 158, 3, 2);
        var b = note(180, 166, 3, 2);
        for (int x : new int[] {120, 180}) {
            int cy = x == 120 ? 158 : 166;
            for (int y = cy - 7; y <= cy + 7; y++)
                for (int i = x - 9; i <= x + 9; i++)
                    if ((i - x) * (i - x) / 81d + (y - cy) * (y - cy) / 49d <= 1)
                        ink[y * W + i] = 0;
            rect(x - 10, cy, x - 9, 218);
        }
        for (int y = 149; y < 191; y++) {
            int x = 159 - (y - 152) / 3;
            rect(x - 1, y, x + 1, y);
        }
        rect(144, 149, 151, 155);
        rect(140, 165, 147, 171);
        assertSame(rest, read(rest, a, b));
        rect(110, 200, 171, 206);
        rect(110, 212, 171, 218);
        assertEquals(.25, read(rest, a, b).durationBeats(), 0);
        for (int y = 165; y <= 171; y++)
            Arrays.fill(ink, y * W + 140, y * W + 148, (byte) 255);
        assertSame(rest, read(rest, a, b));
    }
}
