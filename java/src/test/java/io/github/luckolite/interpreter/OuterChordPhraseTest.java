// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class OuterChordPhraseTest {
    private static List<PrintedSlurOwners.Binding> read(int sign, boolean source, boolean split,
            boolean tied, boolean single, boolean straight) {
        int w = 256, h = 240;
        byte[] ink = new byte[w*h], labels = new byte[w*h];
        Arrays.fill(ink, (byte) 255);
        var track = StaffPitchTrack.fromVerifiedSamples(
                List.of(new float[]{0, 136, 16}, new float[]{w - 1, 136, 16}));
        var heads = new ArrayList<PrintedSlurOwners.GeometryHead>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int k = 0; k < 4; k++) {
            int x = 48 + k * 40;
            for (int row = 0; row < 2; row++) {
                int y = 96 + k * 8 - row * sign * 32;
                heads.add(new PrintedSlurOwners.GeometryHead(notes.size(), x, y, 0, 1));
                var n = new ScoreNoteEvent(0, x / (float) w, (136 - y) / 8, 0, 1, y / (float) h,
                        tied && k == 3, 0, 2);
                notes.add(n.withStemDirection(row == 1 && single ? -sign : sign));
            }
        }
        for (int x = 48; x <= 168; x++) {
            if (split && x >= 87 && x <= 94) continue;
            float t = (x - 48) / 120f;
            int y = Math.round(96 + t * 24 + sign * (16 + (straight ? 0 : 80 * t * (1 - t))));
            for (int dy = -1; dy <= 1; dy++) {
                int p = (y + dy) * w + x;
                ink[p] = 80;
                labels[p] = OmrMeasurePostProcessor.SYMBOL;
            }
        }
        var frame = new PrintedSlurPageCapture.Frame<>(0, 0, w - 1, h - 1, track, heads);
        var original = ink.clone();
        if (!source) Arrays.fill(original, (byte) 255);
        return PrintedSlurPageCapture.chordBows(0, frame, heads, notes, ink, original, labels, w, h, new long[]{100000});
    }

    @Test public void printedTipsBelongToTheOutsideHeads() {
        for (int sign : new int[]{-1, 1}) {
            var result = read(sign, true, false, false, false, false);
            assertEquals(1, result.size());
            var arc = result.get(0).span().orElseThrow();
            assertEquals(0, arc.start().noteIndex());
            assertEquals(6, arc.end().noteIndex());
            assertEquals(sign < 0, arc.placement() == ScoreSlurSpan.Placement.ABOVE);
        }
    }

    @Test public void rejectMissingPlaneGapTieSingleNotesAndBeams() {
        assertTrue(read(1, false, false, false, false, false).isEmpty());
        assertTrue(read(1, true, true, false, false, false).isEmpty());
        assertTrue(read(1, true, false, true, false, false).isEmpty());
        assertTrue(read(1, true, false, false, true, false).isEmpty());
        assertTrue(read(1, true, false, false, false, true).isEmpty());
    }
}
