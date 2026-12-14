// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

public class UpperLedgerBowTest {
    private static final int W = 260, H = 240;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS =
            List.of(new PlayingTechniqueDetector.Staff(112, 184, 18, 0, 2));

    private static ScoreSlurSource recover(boolean rising, byte[] raw, byte[] gray,
            Set<PrintedSlurOwners.Tie> ties) {
        int[] steps = rising ? new int[] {5, 1, 3, 5, 8, 11} : new int[] {12, 5, 13, 6};
        int[] pitch = rising ? new int[] {72, 65, 69, 72, 77, 82} : new int[] {84, 72, 85, 73};
        int[] x = rising ? new int[] {34, 34, 66, 108, 150, 192} : new int[] {50, 50, 150, 150};
        var notes = new ArrayList<ScoreNoteEvent>();
        var heads = new ArrayList<PrintedSlurOwners.Head>();
        for (int i = 0; i < steps.length; i++) {
            boolean quarter = !rising && i < 2;
            int y = 184 - 9 * steps[i];
            notes.add(new ScoreNoteEvent(0, x[i] / (float) W, steps[i], 0, 2, y / (float) H,
                    rising && i == 0, 0, quarter ? 0 : 1, 2, quarter ? 1 : 0,
                    1, 0, 0, 30, false, 0, false, 0, 0, 1,
                    rising && i == 0 ? 1 : -1, ScoreNoteEvent.Kind.PITCHED));
            heads.add(new PrintedSlurOwners.Head(i, x[i], y, 0, 2, 0,
                    rising ? Math.max(0, i - 1) * 5040L : i / 2 * 10080L, pitch[i]));
        }
        return PrintedSlurRecognition.appendMovingLowerBows(
                ScoreSlurSource.empty(notes.size()), notes, 0, heads, STAFFS, raw, gray, W, H, ties);
    }

    private static byte[] ink(boolean rising, boolean curved) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 244);
        int left = rising ? 69 : 53, right = rising ? 187 : 138;
        float start = rising ? 138 : 52, end = rising ? 72 : 44;
        for (int x = left; x <= right; x++) {
            float t = (x - left) / (float) (right - left);
            float bend = curved ? (rising ? 16.5f : 11) : 0;
            int y = Math.round(start + t * (end - start) - 4 * t * (1 - t) * bend);
            for (int row = y - 1; row <= y + 1; row++) gray[row * W + x] = 36;
        }
        return gray;
    }

    @Test
    public void risingBeamStartsAfterTheTiedChordAndOctavesUseTheirOuterHeads() {
        for (boolean rising : new boolean[] {true, false}) {
            var gray = ink(rising, true);
            var spans = recover(rising, gray, gray.clone(), Set.of()).spans();
            assertEquals(1, spans.size());
            var span = spans.get(0);
            assertEquals(rising ? 2 : 0, span.start().noteIndex());
            assertEquals(rising ? 5 : 2, span.end().noteIndex());
            assertEquals(ScoreSlurSpan.Placement.ABOVE, span.placement());
            var tie = new PrintedSlurOwners.Tie(span.start().noteIndex(), span.end().noteIndex());
            assertTrue(recover(rising, gray, gray.clone(), Set.of(tie)).spans().isEmpty());
        }
    }

    @Test
    public void neitherAStraightLineNorOneBrokenRasterCanEstablishASlur() {
        for (boolean rising : new boolean[] {true, false}) {
            var line = ink(rising, false);
            assertTrue(recover(rising, line, line.clone(), Set.of()).spans().isEmpty());
            var gray = ink(rising, true);
            var cut = gray.clone();
            for (int y = 0; y < H; y++) Arrays.fill(cut, y * W + 103, y * W + 118, (byte) 244);
            assertTrue(recover(rising, gray, cut, Set.of()).spans().isEmpty());
            assertTrue(recover(rising, cut, gray, Set.of()).spans().isEmpty());
        }
    }
}
