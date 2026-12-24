// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class RepeatedLedgerPitchTest {
    private static final int WIDTH = 960, HEIGHT = 400;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(80, 160, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(250, 330, 20, 1, 2));

    private static ScoreNoteEvent head(float x, int step, int y) {
        return new ScoreNoteEvent(0, x, step, 0, 2, y / (float) HEIGHT, false,
                0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1);
    }

    private static byte[] raster(int y, int... ledgers) {
        var ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        for (int x : new int[]{240, 720}) {
            for (int row = -8; row <= 8; row++)
                for (int dx = -12; dx <= 12; dx++)
                    if (dx * dx * 4 + row * row * 9 <= 576) ink[(row + y) * WIDTH + x + dx] = 0;
            for (int line : ledgers)
                for (int row = line - 1; row <= line + 1; row++)
                    Arrays.fill(ink, row * WIDTH + x - 20, row * WIDTH + x + 21, (byte) 0);
        }
        return ink;
    }

    private static ScorePageInterpretation pair(int step, int y) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .9f)),
                List.of(head(.25f, step, y), head(.75f, step, y)));
    }

    private static ScorePageInterpretation read(ScorePageInterpretation score, byte[] ink) {
        return RepeatedLedgerPitch.apply(score, ink, WIDTH, HEIGHT, STAFFS);
    }

    @Test public void repeatedSpacesBelowExpandedLedgersRetainTheOriginalHeads() {
        var score = pair(-4, 200);
        var fixed = read(score, raster(200, 186));
        assertEquals(List.of(-3, -3), fixed.notes().stream().map(ScoreNoteEvent::staffStep).toList());
        assertEquals(score.notes().get(0).withStaffStep(-3), fixed.notes().get(0));
        assertSame(score, read(score, raster(200, 180, 200)));
    }

    @Test public void repeatedHighLineAndCompleteLowerStackCorrectOppositeDirections() {
        assertEquals(10, read(pair(11, 54), raster(54, 54)).notes().get(0).staffStep());
        assertEquals(-6, read(pair(-7, 230), raster(230, 184, 207, 230)).notes().get(0).staffStep());
        var score = pair(-7, 230);
        assertSame(score, read(score, raster(230, 184, 230)));
    }

    @Test public void oneIsolatedLedgerOrUnbrokenRuleCannotChangePitch() {
        var score = pair(11, 54);
        var ink = raster(54, 54);
        for (int row = 53; row <= 55; row++)
            Arrays.fill(ink, row * WIDTH + 600, row * WIDTH + 880, (byte) 0);
        assertSame(score, read(score, ink));
    }
}
