// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class InclinedFilledChordTest {
    private static final int W = 250, H = 200;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS =
            List.of(new PlayingTechniqueDetector.Staff(64, 128, 16, 0, 1));

    private static ScoreNoteEvent head(int x, int y, int count, int direction) {
        return new ScoreNoteEvent(0, x / (float) W, (128 - y) / 8, 0, 1, y / (float) H,
                false, 0, count, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, count == 0 ? 1 : 0)
                .withStemDirection(direction);
    }

    private static byte[] ink(int tilt, int paper, int thickness, boolean broken) {
        byte[] pixels = new byte[W * H];
        Arrays.fill(pixels, (byte) paper);
        for (int base : new int[] {80, 172}) {
            for (int y = 40; y <= (base == 80 ? 152 : 96); y++) {
                if (broken && base == 80 && y >= 108 && y <= 112) continue;
                int x = base + 10 + Math.round(tilt * (y - 96) / 8f);
                Arrays.fill(pixels, y * W + x - 1, y * W + x + 2, (byte) 20);
            }
            for (int dy : base == 80 ? new int[] {0, 32, 56} : new int[] {0}) {
                int x = base + tilt * dy / 8;
                for (int row = -8; row <= 8; row++) for (int col = -11; col <= 11; col++) {
                    double y = row + .4 * col;
                    if (col * col / 121. + y * y / 41. <= 1)
                        pixels[(96 + dy + row) * W + x + col] = 20;
                }
            }
        }
        for (int y = 40; y < 40 + thickness; y++) {
            int start = 90 + Math.round(tilt * (y - 96) / 8f);
            Arrays.fill(pixels, y * W + start, y * W + start + 93, (byte) 20);
        }
        return pixels;
    }

    private static int count(int tilt, int dir, int offset, byte[] source) {
        var notes = List.of(head(80, 96, 1, 1), head(80 + 4 * tilt + offset, 128, 0, dir),
                head(80 + 7 * tilt, 152, 1, 1), head(172, 96, 1, 1));
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), List.of(), List.of()));
        var result = PrintedBeamCompletion.apply(page, ink(tilt, 255, 9, false), source, W, H, STAFFS);
        return result.notes().get(1).beamCount();
    }

    @Test public void followsBothTiltsAcrossTheEntireChord() {
        for (int tilt : new int[] {-1, 1})
            assertEquals(1, count(tilt, 1, 0, ink(tilt, 126, 9, false)));
    }

    @Test public void needsBothShaftAndRailOnShadedPaper() {
        assertEquals(0, count(1, 1, 0, ink(1, 126, 1, false)));
        assertEquals(0, count(1, 1, 0, ink(1, 126, 9, true)));
        assertEquals(0, count(1, -1, 0, ink(1, 126, 9, false)));
        assertEquals(0, count(-1, 1, 3, ink(-1, 126, 9, false)));
    }
}
