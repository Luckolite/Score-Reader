// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class TremoloReleaseTest {
    private static final int W = 660, H = 380;

    private static ScoreNoteEvent head(int x, int step, int flags, int length, boolean tied) {
        return new ScoreNoteEvent(1, x / (float) W, step, 1, 2, (300 - step * 10) / (float) H,
                tied, 0, flags, 2, length).withStemDirection(step > 1 ? 1 : 0);
    }

    @Test public void bothStrokesAndSeparateLowerShaftsAreRequired() {
        byte[] ink = new byte[W * H], labels = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        var notes = new ArrayList<>(List.of(head(90, 1, 0, 2, false), head(90, 6, 0, 2, false),
                head(210, 4, 0, 2, false), head(390, 1, 2, 0, false), head(390, 6, 0, 2, false),
                head(475, 1, 1, 0, true), head(510, 4, 0, 2, false).withFollowingRest(.5f)));
        var pairs = new ArrayList<ScoreTremoloSource.Pair>();
        var bar = new MeasureRegion(0, 1, .05f, .95f);
        for (int x : new int[]{90, 390, 475})
            for (int y = 290; y < 345; y++) ink[y * W + x + 14] = 0;
        for (int x : new int[]{90, 390}) {
            for (int dy : new int[]{-13, 0, 13}) for (int dx = -34; dx <= 34; dx++) {
                int y = 230 + dy - Math.round(dx * .22f);
                for (int b = -4; b <= 4; b++) {
                    int index = (y + b) * W + x + 60 + dx;
                    labels[index] = 5;
                    ink[index] = 0;
                }
            }
            TwinTremoloChords.continuation(notes, 1, bar, labels, ink, W, H, 20, pairs);
            if (x == 90) assertTrue(pairs.isEmpty());
        }
        assertEquals(2, pairs.size());
        var src = ScoreTremoloSource.capture(0, notes.size(), pairs);
        var advances = ScoreTremoloTiming.advances(notes, src);
        assertEquals(4, advances.size());
        var pulses = JoinedTremoloStrokes.pulses(notes, src, advances);
        assertEquals(3, pulses.get(notes.get(5)).onset(), 0);
        assertEquals(4, pulses.get(notes.get(5)).span(), 0);
        assertEquals(1, advances.get(notes.get(6)), 0);
        notes.set(5, head(475, 1, 1, 0, false).withStemDirection(-1).withFollowingRest(.5f));
        assertThrows(IllegalArgumentException.class, () -> ScoreTremoloTiming.advances(notes, src));
    }
}
