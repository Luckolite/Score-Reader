// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** A false OCR digit enclosing an independently printed open ledger note. */
public final class FingeringLedgerGateTest {
    private static final int W = 144, X = 72, Y = 32, G = 16;

    private static void bar(byte[] ink, int y, int radius) {
        for (int i = y - 1; i <= y + 1; i++)
            Arrays.fill(ink, i * W + X - radius, i * W + X + radius + 1, (byte) 35);
    }

    private static byte[] head(boolean crossed, int paper) {
        var ink = new byte[W * W];
        Arrays.fill(ink, (byte) paper);
        for (int y = -10; y <= 10; y++) {
            for (int x = -16; x <= 16; x++) {
                double offset = x - .2 * y;
                if (x * x / 256.0 + y * y / 100.0 <= 1
                        && offset * offset / 25 + y * y / 49.0 >= 1)
                    ink[(Y + y) * W + X + x] = 35;
            }
        }
        if (crossed) bar(ink, Y, G);
        int nearest = Y + (crossed ? G : 10);
        bar(ink, nearest, G);
        bar(ink, nearest + G, G);
        return ink;
    }

    private static int retained(byte[] prepared, byte[] source, int step, int duration) {
        var note = new ScoreNoteEvent(0, .5f, step, 0, 2, (float) Y / W, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, duration);
        var word = new PlayingTechniqueDetector.Word("3", .3f, .1f, .7f, .43f);
        return FingeringAnnotationFilter.apply(List.of(word),
                List.of(new PlayingTechniqueDetector.Staff(80, 144, 16, 0, 2)),
                List.of(new MeasureRegion(0, 1, 0, 1)), List.of(note), prepared, source, W, W).size();
    }

    @Test public void bothPlanesAgreeWithTheWrittenSpace() {
        assertEquals(1, retained(head(false, 248), head(false, 155), 13, 4));
    }

    @Test public void digitStillWinsWithoutAgreement() {
        assertEquals(0, retained(head(false, 248), head(true, 155), 13, 4));
        assertEquals(0, retained(head(false, 248), null, 13, 4));
        assertEquals(0, retained(head(false, 248), head(false, 155), 14, 4));
        assertEquals(0, retained(head(false, 248), head(false, 155), 13, 1));
    }

    private static byte[] ruled(int paper, int count) {
        var plane = Arrays.copyOf(head(false, paper), W * 228);
        Arrays.fill(plane, W * W, plane.length, (byte) paper);
        for (int row = 0; row < count; row++) {
            int y = Y + 40 + row * G;
            Arrays.fill(plane, (y - 1) * W, (y + 1) * W, (byte) 30);
        }
        return plane;
    }

    private static int tilted(int count) {
        var note = new ScoreNoteEvent(0, .5f, 13, 0, 2, (float) Y / 228, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 4);
        var word = new PlayingTechniqueDetector.Word("3", .3f, .08f, .7f, .27f);
        return FingeringAnnotationFilter.apply(List.of(word),
                List.of(new PlayingTechniqueDetector.Staff(124, 188, G, 0, 2)),
                List.of(new MeasureRegion(0, 1, 0, 1)), List.of(note), ruled(244, 5), ruled(155, count), W, 228).size();
    }

    @Test public void remoteEndNeedsBothLocalFrames() {
        assertEquals(1, tilted(5));
        assertEquals(0, tilted(3));
    }
}
