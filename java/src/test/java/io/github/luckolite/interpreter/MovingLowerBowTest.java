// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class MovingLowerBowTest {
    private static final int W = 260, H = 225;
    private static final List<ScoreNoteEvent> NOTES = List.of(
            note(6, 1, 0, 1), note(8, 0, 2, 1), note(5, 0, 2, -1),
            note(3, 1, 0, -1), note(4, 1, 0, -1));
    private static final List<PrintedSlurOwners.Head> HEADS = List.of(
            new PrintedSlurOwners.Head(0, 26, 78, 0, 2, 0, 0, -1, 74),
            new PrintedSlurOwners.Head(1, 52, 60, 0, 2, 0, 0, 77),
            new PrintedSlurOwners.Head(2, 52, 87, 0, 2, 0, 0, 72),
            new PrintedSlurOwners.Head(3, 166, 105, 0, 2, 0, 20160, 69),
            new PrintedSlurOwners.Head(4, 210, 96, 0, 2, 0, 25200, 70));
    private static final ScoreSlurSource EMPTY = ScoreSlurSource.empty(NOTES.size());

    @Test
    public void lowerMovingVoiceRetainsOwnershipAcrossAStaffRule() {
        byte[] ink = page(true);
        var result = recover(EMPTY, ink, ink.clone(), Set.of());
        assertEquals(1, result.spans().size());
        var span = result.spans().get(0);
        assertEquals(2, span.start().noteIndex());
        assertEquals(4, span.end().noteIndex());
        assertEquals(ScoreSlurSpan.Placement.BELOW, span.placement());
        assertSame(result, recover(result, ink, ink.clone(), Set.of()));
    }

    @Test
    public void aTieBetweenTheSameOwnersIsNeverReclassified() {
        byte[] ink = page(true);
        assertSame(EMPTY, recover(EMPTY, ink, ink.clone(), Set.of(new PrintedSlurOwners.Tie(2, 4))));
    }

    @Test
    public void straightInkOrAMissingArmCannotEstablishTheBow() {
        byte[] line = page(false);
        assertSame(EMPTY, recover(EMPTY, line, line.clone(), Set.of()));
        byte[] ink = page(true);
        for (int cut : new int[] {84, 161}) {
            byte[] broken = ink.clone();
            for (int y = 0; y < H; y++)
                Arrays.fill(broken, y * W + cut, y * W + cut + 16, (byte) 248);
            assertSame(EMPTY, recover(EMPTY, broken, ink, Set.of()));
            assertSame(EMPTY, recover(EMPTY, ink, broken, Set.of()));
        }
    }

    private static ScoreSlurSource recover(ScoreSlurSource source, byte[] raw, byte[] gray,
            Set<PrintedSlurOwners.Tie> ties) {
        return PrintedSlurRecognition.appendMovingLowerBows(source, NOTES, 0, HEADS,
                List.of(new PlayingTechniqueDetector.Staff(60, 132, 18, 0, 2)), raw, gray, W, H, ties);
    }

    private static ScoreNoteEvent note(int step, int beams, float duration, int stem) {
        return new ScoreNoteEvent(0, .25f, step, 0, 2, .4f, false, 0, beams, 2, duration,
                1, 0, 0, 30, false, 0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED);
    }

    private static byte[] page(boolean curved) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 248);
        for (int row = 60; row <= 132; row += 18)
            Arrays.fill(ink, row * W, (row + 1) * W, (byte) 60);
        for (int x = 56; x <= 200; x++) {
            float t = (x - 56) / 144f;
            int y = Math.round(118 + t * 30 + (curved ? 22 * 4 * t * (1 - t) : 0));
            for (int row = y - 1; row <= y + 1; row++) ink[row * W + x] = 55;
        }
        return ink;
    }
}
