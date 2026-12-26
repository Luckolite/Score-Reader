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

public final class SmallHollowSecondTest {
    private static final int W = 112, H = 86;
    private static final class Pair {
        final byte[] labels = new byte[W * H], gray = new byte[W * H], raw;
        final List<Object> heads = new ArrayList<>();
        final int side;
        final int anchor, other, y;

        Pair(int side) throws Exception {
            this.side = side;
            anchor = 56 - side * 3;
            other = 56 + side * 3;
            y = side > 0 ? 45 : 42;
            Arrays.fill(gray, (byte) 255);
            for (int dy = 5; dy <= 18; dy++) {
                int p = (y - side * dy) * W + 56;
                labels[p] = OmrMeasurePostProcessor.STEM_OR_REST;
                gray[p] = 60;
            }
            ring(anchor, y, OmrMeasurePostProcessor.NOTEHEAD);
            ring(other, y - 3 * side, OmrMeasurePostProcessor.SYMBOL);
            heads.add(component(anchor, y));
            raw = gray.clone();
        }

        private static Object component(int x, int y) throws Exception {
            return IncomingTieGridScenes.make("Component", 26, x - 3, x + 3, y - 3, y + 3, (float) x, (float) y);
        }

        private void ring(int x, int row, byte label) {
            for (int dx = -3; dx <= 3; dx++)
                for (int dy = -3; dy <= 3; dy++) {
                    double d = dx * dx / 10f + Math.pow(dy + .54f * dx, 2) / 6f;
                    if (d < .54f || d > 1.4f) continue;
                    int p = (row + dy) * W + x + dx;
                    gray[p] = 45;
                    labels[p] = label;
                }
        }

        boolean recovered() throws Exception {
            var method = OmrScoreInterpreter.class.getDeclaredMethod("recoverSmallHollowSeconds",
                    byte[].class, byte[].class, byte[].class, int.class, int.class, List.class, List.class,
                    List.class, Map.class);
            method.setAccessible(true);
            var restored = new ArrayList<>();
            var shafts = new IdentityHashMap<>();
            int count = heads.size();
            method.invoke(null, labels, gray, raw, W, H, List.of(new OmrScoreInterpreter.Staff(21f, 45f, 6f)),
                    heads, restored, shafts);
            assertEquals(count + restored.size(), heads.size());
            if (restored.isEmpty()) return false;
            assertEquals(1, restored.size());
            assertEquals(side, shafts.get(restored.get(0)));
            return true;
        }
    }

    @Test public void eitherHalfMayBeTheOnlySegmentedHead() throws Exception {
        for (int side : new int[]{-1, 1}) {
            var p = new Pair(side);
            assertTrue(p.recovered());
            assertFalse(p.recovered());
        }
    }

    @Test public void aSingleOrFilledBowlCannotAddAChordTone() throws Exception {
        for (int side : new int[]{-1, 1}) {
            for (boolean missing : new boolean[]{false, true}) {
                var p = new Pair(side);
                int x = missing ? p.other : p.anchor;
                for (int dy = -4; dy <= 4; dy++)
                    Arrays.fill(p.raw, (p.y + dy) * W + x - 3, (p.y + dy) * W + x + 4,
                            (byte) (missing ? 255 : 40));
                assertFalse(p.recovered());
            }
        }
    }

    @Test public void requireAClassifiedCompanionAndSharedStem() throws Exception {
        for (byte discard : new byte[]{OmrMeasurePostProcessor.STEM_OR_REST, OmrMeasurePostProcessor.SYMBOL}) {
            var p = new Pair(1);
            for (int i = 0; i < p.labels.length; i++)
                if (p.labels[i] == discard) p.labels[i] = 0;
            assertFalse(p.recovered());
        }
    }
}
