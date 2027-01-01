// Copyright 2027 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class CloseLedgerRunTest {
    private static final int W = 440, H = 205, GAP = 18;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H];

    private void line(int x1, int x2, int y, byte label) {
        Arrays.fill(gray, y * W + x1, y * W + x2 + 1, (byte) 20);
        Arrays.fill(labels, y * W + x1, y * W + x2 + 1, label);
    }

    private void draw(boolean shaft, int count) {
        Arrays.fill(gray, (byte) 255);
        Arrays.fill(labels, (byte) 0);
        for (int y = 54; y <= 126; y += GAP) line(20, 420, y, OmrMeasurePostProcessor.STAFF);
        for (int i = 0; i < count; i++) {
            int x = 180 + i * 28;
            for (int y : new int[] {144, 162}) line(x - 12, x + 12, y, OmrMeasurePostProcessor.SYMBOL);
            if (shaft) for (int y = 90; y <= 162; y++) line(x + 8, x + 9, y, OmrMeasurePostProcessor.STEM_OR_REST);
            for (int dx = -10; dx <= 10; dx++) {
                for (int dy = -9; dy <= 9; dy++) {
                    double v = dy + dx * .25;
                    if (dx * dx / 110. + v * v / 76. <= 1)
                        line(x + dx, x + dx, 162 + dy, OmrMeasurePostProcessor.NOTEHEAD);
                }
            }
        }
    }

    private List<ScoreNoteEvent> read(byte[] raw) {
        return OmrScoreInterpreter.analyze(labels, gray, W, H,
                List.of(new MeasureRegion(0, 1, 0, 1)), raw).notes();
    }

    @Test public void shortenedRulesCanStillCarryAdjacentSecondLedgerAttacks() {
        draw(true, 3);
        var notes = read(gray.clone());
        assertEquals(3, notes.size());
        for (var note : notes) assertEquals(-4, note.staffStep());
    }

    @Test public void requireAdjacentAttacksAndBothOriginalLedgerRules() {
        draw(true, 1);
        assertTrue(read(gray.clone()).isEmpty());
        draw(true, 3);
        byte[] raw = gray.clone();
        Arrays.fill(raw, 144 * W, 145 * W, (byte) 255);
        assertTrue(read(raw).isEmpty());
    }

    @Test public void continuousRulesCannotServeAsIndividualLedgers() {
        draw(true, 3);
        byte[] raw = gray.clone();
        Arrays.fill(raw, 144 * W + 60, 144 * W + 320, (byte) 20);
        assertTrue(read(raw).isEmpty());
    }

    @Test public void rejectDetachedOvals() {
        draw(false, 3);
        assertTrue(read(gray.clone()).isEmpty());
    }
}
