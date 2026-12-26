// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public final class SingleOpenHeadTest {
    private static final int W = 260, H = 280, X = 126, Y = 132, G = 24;

    private static final class Scene {
        final byte[] labels = new byte[W * H], gray = new byte[W * H];
        final List<Object> heads = new ArrayList<>();
        final Map<Object, Integer> shafts = new IdentityHashMap<>();
        byte[] raw;

        Scene(int direction) {
            Arrays.fill(gray, (byte) 255);
            for (int x = -13; x <= 13; x++)
                for (int y = -12; y <= 12; y++) {
                    if (x * x / 184f + y * y / 144f > 1
                            || x * x / 102f + Math.pow(y + .54f * x, 2) / 20f < 1) continue;
                    int at = (Y + y) * W + X + x;
                    gray[at] = 0;
                    labels[at] = y > 7 ? OmrMeasurePostProcessor.NOTEHEAD : OmrMeasurePostProcessor.SYMBOL;
                }
            shaft(direction);
            raw = gray.clone();
        }

        void shaft(int side) {
            for (int d = 0; d <= 84; d++) {
                int at = (Y - d * side) * W + X + side * 13;
                gray[at] = 0;
                labels[at] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
        }

        void recover() throws Exception {
            var method = OmrScoreInterpreter.class.getDeclaredMethod("recoverIsolatedOpenHeads",
                    byte[].class, byte[].class, byte[].class, int.class, int.class,
                    List.class, List.class, List.class, Map.class);
            method.setAccessible(true);
            var staff = new OmrScoreInterpreter.Staff(72f, 168f, G);
            var seed = IncomingTieGridScenes.make("Component", 208, X - 11, X + 11, Y, Y + 11,
                    (float) X, Y + 6f);
            method.invoke(null, labels, gray, raw, W, H, List.of(staff), List.of(seed), heads, shafts);
        }
    }

    @Test
    public void bothShaftDirectionsAreRecoveredOnce() throws Exception {
        for (int side : new int[]{-1, 1}) {
            var page = new Scene(side);
            page.recover();
            page.recover();
            assertEquals(1, page.heads.size());
            assertEquals(Integer.valueOf(side), page.shafts.get(page.heads.get(0)));
        }
    }

    @Test
    public void incompleteOrConflictingEvidenceLeavesThePageAlone() throws Exception {
        var filled = new Scene(1);
        Arrays.fill(filled.raw, (byte) 0);
        filled.recover();
        assertTrue(filled.heads.isEmpty());
        var connected = new Scene(1);
        connected.raw[(Y - 80) * W + X - 4] = 0;
        connected.recover();
        assertTrue(connected.heads.isEmpty());
        var split = new Scene(1);
        split.shaft(-1);
        split.raw = split.gray.clone();
        split.recover();
        assertTrue(split.heads.isEmpty());
    }
}
