// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class MovableClefTest {
    private static final int W = 380, H = 300;
    private final byte[] ink = new byte[W * H];

    private void block(int x, int y, int width, int height, int value) {
        for (int i = y; i < y + height; i++)
            Arrays.fill(ink, W * i + x, W * i + x + width, (byte) value);
    }

    private void print(int gap, int line) {
        Arrays.fill(ink, (byte) 255);
        block(20, 180 - 4 * gap, 2, 4 * gap + 1, 0);
        for (int i = 0; i <= 4; i++) block(20, 180 - i * gap, W - 20, 1, 0);
        int x = 20 + gap, y = 180 - gap * (line - 1);
        block(x, y - 2 * gap, 2, 3 * gap, 0);
        block(x + gap / 2, y - 2 * gap, 2, 3 * gap, 0);
        block(x + gap, y - gap * 3 / 4, gap, gap / 2, 0);
        block(x + gap, y + gap / 4, gap, gap / 2, 0);
    }

    private int detect(int gap) {
        return PrintedCClef.opening(ink, W, H, 180, gap, 150);
    }

    @Test public void registersAllFiveStaffLines() {
        for (int gap : new int[]{12, 16, 20, 24})
            for (int line = 1; line <= 5; line++) {
                print(gap, line);
                int clef = detect(gap);
                assertEquals(30 - 2 * line, clef);
                assertEquals(line, ScoreNoteEvent.cClefLine(clef));
                var note = new ScoreNoteEvent(0, .2f, 2 * (line - 1), 0, 1, .5f,
                        false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1, 1).withClef(clef);
                assertEquals(28, note.diatonicPitchIdentity());
            }
    }

    @Test public void missingSpineOrLobeVetoesRecognition() {
        print(20, 1);
        block(50, 140, 2, 60, 255);
        assertEquals(-1, detect(20));
        print(20, 1);
        block(60, 185, 20, 10, 255);
        assertEquals(-1, detect(20));
    }

    @Test public void rejectsInternalBarlinesAndCroppedRasters() {
        print(20, 1);
        assertEquals(-1, PrintedCClef.opening(ink, W, H, 180, 20, 8));
        assertEquals(-1, PrintedCClef.opening(ink, W, H - 1, 180, 20, 150));
        assertEquals(-1, PrintedCClef.opening(ink, W, H, 180, Float.NaN, 150));
        assertEquals(-1, PrintedCClef.opening(ink, W, H, 0, 20, 150));
    }
}
