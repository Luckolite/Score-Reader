// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class BeamedOctaveBowTest {
    private static final int W = 200, H = 240;
    private static final List<ScoreNoteEvent> NOTES = List.of(note(10), note(3), note(9), note(2));
    private static final ScoreSlurSource EMPTY = ScoreSlurSource.empty(4);

    @Test
    public void detachedBowBelongsToUpperHeadsOnce() {
        byte[] ink = page(true);
        var result = recover(EMPTY, ink, ink.clone(), 68, Set.of());
        assertEquals(1, result.spans().size());
        var span = result.spans().get(0);
        assertEquals(0, span.start().noteIndex());
        assertEquals(2, span.end().noteIndex());
        assertEquals(ScoreSlurSpan.Placement.ABOVE, span.placement());
        assertSame(result, recover(result, ink, ink.clone(), 68, Set.of()));
    }

    @Test
    public void rejectTiedOwnersOrAlteredInterval() {
        byte[] ink = page(true);
        assertSame(EMPTY, recover(EMPTY, ink, ink.clone(), 68, Set.of(new PrintedSlurOwners.Tie(0, 2))));
        assertSame(EMPTY, recover(EMPTY, ink, ink.clone(), 69, Set.of()));
    }

    @Test
    public void bothPlanesRequireAnUnbrokenBow() {
        byte[] line = page(false);
        assertSame(EMPTY, recover(EMPTY, line, line.clone(), 68, Set.of()));
        byte[] ink = page(true), broken = ink.clone();
        for (int y = 0; y < H; y++)
            Arrays.fill(broken, y * W + 90, y * W + 98, (byte) 248);
        assertSame(EMPTY, recover(EMPTY, broken, ink, 68, Set.of()));
        assertSame(EMPTY, recover(EMPTY, ink, broken, 68, Set.of()));
    }

    private static ScoreSlurSource recover(ScoreSlurSource source, byte[] raw, byte[] gray,
            int lowPitch, Set<PrintedSlurOwners.Tie> ties) {
        var heads = List.of(new PrintedSlurOwners.Head(0, 70, 90, 0, 2, 0, 0, 80),
                new PrintedSlurOwners.Head(1, 70, 153, 0, 2, 0, 0, lowPitch),
                new PrintedSlurOwners.Head(2, 116, 99, 0, 2, 0, 5040, 78),
                new PrintedSlurOwners.Head(3, 116, 162, 0, 2, 0, 5040, 66));
        var track = StaffPitchTrack.fromVerifiedSamples(List.of(new float[]{0, 180, 18},
                new float[]{W - 1, 180, 18}));
        var frame = new PrintedSlurPageCapture.Frame<>(0, 0, W - 1, H - 1, track, heads);
        return PrintedLiteralOctaveSlurs.appendBeamedOctaves(source, NOTES, 0, List.of(frame),
                raw, gray, W, H, ties);
    }

    private static ScoreNoteEvent note(int step) {
        return new ScoreNoteEvent(0, .3f, step, 0, 2, .4f, false, 0, 1, 2, 0,
                1, 0, 0, 30, false, 0, false, 0, 0, 1, -1, ScoreNoteEvent.Kind.PITCHED);
    }

    private static byte[] page(boolean curved) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 248);
        for (int[] p : new int[][] {{70, 90}, {70, 153}, {116, 99}, {116, 162}})
            for (int y = p[1] - 6; y <= p[1] + 6; y++)
                Arrays.fill(ink, y * W + p[0] - 8, y * W + p[0] + 9, (byte) 40);
        for (int x = 75; x <= 113; x++) {
            float t = (x - 75) / 38f;
            int y = Math.round(77 + t * 6 - (curved ? 7 * 4 * t * (1 - t) : 0));
            for (int row = y - 1; row <= y + 1; row++) ink[row * W + x] = (byte) 172;
        }
        return ink;
    }
}
