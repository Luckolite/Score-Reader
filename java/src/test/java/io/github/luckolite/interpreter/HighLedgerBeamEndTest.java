// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original masks and strokes for the full single-staff decoder. */
public final class HighLedgerBeamEndTest {
    private static final int W = 280, H = 240;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H];

    private void ink(int l, int t, int r, int b, int label) {
        for (int y = t; y <= b; y++)
            for (int x = l; x <= r; x++) {
                labels[y * W + x] = (byte) label;
                gray[y * W + x] = 0;
            }
    }

    private void head(int x, int y, int a, int b) {
        for (int i = -b; i <= b; i++)
            for (int j = -a; j <= a; j++)
                if (i*i*a*a + j*j*b*b <= a*a*b*b)
                    ink(x+j, y+i, x+j, y+i, OmrMeasurePostProcessor.NOTEHEAD);
    }

    private List<ScoreNoteEvent> read(boolean hook, boolean twoRails, boolean realHead) {
        Arrays.fill(gray, (byte) 255);
        for (int y = 124; y <= 188; y += 16) ink(12, y, 260, y, 4);
        for (int x : new int[]{100, 184}) {
            head(x, 50, 10, 5);
            head(x, 69, 11, 7);
            ink(x-10, 50, x-8, 159, 1);
            for (int y = 108; y >= 52; y -= 16)
                for (int j = x-15; j <= x+15; j++)
                    if (labels[y * W + j] != 2) ink(j, y, j, y, 4);
        }
        ink(90, 151, 176, 159, 1);
        if (twoRails) ink(90, 138, 176, 145, 1);
        if (hook) {
            ink(160, 126, 176, 134, 1);
            for (int i = 126; i <= 134; i++)
                Arrays.fill(labels, i*W+161, i*W+172, OmrMeasurePostProcessor.NOTEHEAD);
        }
        ink(12, 123, 260, 125, 4);
        if (realHead) head(166, 130, 11, 8);
        return OmrScoreInterpreter.analyze(labels, gray, W, H,
                List.of(new MeasureRegion(.04f, .95f, .02f, .92f))).notes();
    }

    @Test public void partialBeamIsOwnedByBothPitchesOnTheLastStem() {
        var notes = read(true, true, false);
        assertEquals(4, notes.size());
        for (int i = 0; i < 4; i++) {
            assertEquals(i % 2 == 0 ? 17 : 15, notes.get(i).staffStep());
            assertEquals(i < 2 ? 2 : 3, notes.get(i).beamCount());
        }
    }

    @Test public void detachedHeadIsPreserved() {
        var notes = read(true, true, true);
        assertTrue(notes.stream().anyMatch(n -> n.staffStep() == 7));
        assertTrue(notes.stream().noneMatch(n -> n.beamCount() == 3));
    }

    @Test public void oneSharedRailIsInsufficient() {
        assertTrue(read(true, false, false).stream().noneMatch(n -> n.beamCount() == 3));
    }

    @Test public void twoOrdinaryBeamsStayUnchanged() {
        var notes = read(false, true, false);
        assertEquals(4, notes.size());
        assertTrue(notes.stream().allMatch(n -> n.beamCount() == 2));
    }
}
