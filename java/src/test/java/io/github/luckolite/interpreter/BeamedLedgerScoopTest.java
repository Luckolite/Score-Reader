// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class BeamedLedgerScoopTest {
    @Test
    public void provesTheScoopBesideAnIndependentlyTracedDownstem() {
        int w = 420, h = 250;
        byte[] gray = new byte[w * h];
        Arrays.fill(gray, (byte) 255);
        float gap = 14.6f;
        var staff = new NoteSlideDetector.Staff(145, 203, gap);
        var heads = List.of(
                new NoteSlideDetector.Head(110, 99, gap, 0, 0),
                new NoteSlideDetector.Head(196, 106, gap, 0, 0));
        for (int rail = 0; rail < 5; rail++) {
            int y = Math.round(145 + rail * gap);
            Arrays.fill(gray, y * w + 12, y * w + w - 12, (byte) 0);
        }
        note(gray, w, 110, 99, 101);
        note(gray, w, 196, 106, 187);
        for (int y = 156; y <= 160; y++) Arrays.fill(gray, y * w + 101, y * w + 188, (byte) 0);

        for (int x = 161; x <= 187; x++) {
            double t = (x - 161) / 24.0;
            int y = (int) Math.round(130 - t - 15 * t * t);
            for (int dy = -1; dy <= 1; dy++) gray[(y + dy) * w + x] = 0;
        }
        // A second attached stroke makes the entire system component non-canonical.
        for (int dx = 0; dx <= 23; dx++) {
            int y = 106 + Math.round(9 * dx / 23f);
            for (int dy = -1; dy <= 1; dy++) gray[(y + dy) * w + 200 + dx] = 0;
        }
        var strokes = NoteSlideDetector.detect(gray, w, h, List.of(staff), heads);
        assertEquals(1, strokes.size());
        var stroke = strokes.get(0);
        assertEquals(1, stroke.noteIndex());
        assertTrue(stroke.curved());
        assertFalse(stroke.connected());

        // The same arm cannot certify this attachment without the literal bridge.
        for (int y = 109; y <= 120; y++) gray[y * w + 186] = (byte) 255;
        assertTrue(NoteSlideDetector.detect(gray, w, h, List.of(staff), heads).stream()
                .allMatch(value -> value.right() < 186));
    }

    private static void note(byte[] gray, int width, int x, int y, int shaft) {
        for (int dy = -4; dy <= 4; dy++) {
            int extent = (int) Math.round(9 * Math.sqrt(1 - dy * dy / 25.0));
            Arrays.fill(gray, (y + dy) * width + x - extent, (y + dy) * width + x + extent + 1, (byte) 0);
        }
        for (int row = y; row <= 160; row++) gray[row * width + shaft] = 0;
    }
}
