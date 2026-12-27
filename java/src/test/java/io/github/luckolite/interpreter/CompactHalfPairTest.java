// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;

public final class CompactHalfPairTest {
    private static final int W = 140, H = 140, X = 70, Y = 72, G = 6;
    private static final class Page {
        final byte[] ink = new byte[W * H], labels = new byte[W * H];
        final List<Object> heads = new ArrayList<>();
        final Map<Object, Integer> stems = new IdentityHashMap<>();
        final Map<Object, Float> columns = new IdentityHashMap<>();
        byte[] raw;

        Page(int direction) throws Exception {
            Arrays.fill(ink, (byte) 255);
            for (int side : new int[]{-1, 1}) {
                int cx = X + side * 3, cy = side < 0 ? Y : Y - 3;
                heads.add(IncomingTieGridScenes.make("Component", 15, cx - 2, cx + 2, cy - 2, cy + 2,
                        (float) cx, (float) cy));
                for (int d = -2; d <= 2; d++) for (int y : new int[]{-2, 2}) {
                    int at = (cy + y - Math.round(.54f * d)) * W + cx + d;
                    ink[at] = 0;
                    labels[at] = OmrMeasurePostProcessor.NOTEHEAD;
                }
            }
            stem(direction);
            raw = ink.clone();
        }

        void stem(int direction) {
            for (int d = 0; d <= 22; d++) {
                int at = (Y - 1 - d * direction) * W + X;
                ink[at] = 0;
                labels[at] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
        }

        void apply(boolean reserved) throws Exception {
            var method = OmrScoreInterpreter.class.getDeclaredMethod("compactOpenSeconds",
                    byte[].class, byte[].class, byte[].class, int.class, int.class,
                    List.class, List.class, Set.class, Map.class, Map.class);
            method.setAccessible(true);
            var staff = new OmrScoreInterpreter.Staff(Y - 4 * G, Y, G);
            method.invoke(null, labels, ink, raw, W, H, List.of(staff), heads,
                    reserved ? Set.of(heads.get(0)) : Set.of(), stems, columns);
        }
    }

    @Test
    public void oneShaftAndTwoAperturesSupportOneAttack() throws Exception {
        for (int side : new int[]{-1, 1}) {
            var p = new Page(side);
            p.apply(false);
            p.apply(false);
            assertEquals(2, p.heads.size());
            for (var head : p.heads) {
                assertEquals(Integer.valueOf(side), p.stems.get(head));
                assertEquals(Float.valueOf(X), p.columns.get(head));
            }
        }
    }

    @Test
    public void compactPairsFollowPrintedInkRegardlessOfRasterIdentity() throws Exception {
        for (int stem : new int[]{-1, 1}) {
            for (String source : List.of("single", "clone", "shaded")) {
                var page = new Page(stem);
                if (source.equals("single")) page.raw = page.ink;
                if (source.equals("shaded"))
                    for (int i = 0; i < page.raw.length; i++)
                        if ((page.raw[i] & 255) == 255) page.raw[i] = (byte) 238;
                page.apply(false);
                assertEquals(source, 2, page.columns.size());
                for (Object head : page.heads) {
                    assertEquals(Float.valueOf(X), page.columns.get(head));
                    assertEquals(Integer.valueOf(stem), page.stems.get(head));
                }
            }
            var opposed = new Page(stem);
            opposed.stem(-stem);
            opposed.raw = opposed.ink;
            opposed.apply(false);
            assertTrue(opposed.columns.isEmpty());
            var closed = new Page(stem);
            for (int y = Y - 4; y <= Y; y++)
                Arrays.fill(closed.ink, y * W + X + 1, y * W + X + 6, (byte) 0);
            closed.raw = closed.ink;
            closed.apply(false);
            assertTrue(closed.columns.isEmpty());
        }
    }

    @Test
    public void neverReplaceAProtectedOrAmbiguousPair() throws Exception {
        var protectedPage = new Page(1);
        protectedPage.apply(true);
        assertTrue(protectedPage.stems.isEmpty());
        var opposed = new Page(1);
        opposed.stem(-1);
        opposed.raw = opposed.ink.clone();
        opposed.apply(false);
        assertTrue(opposed.stems.isEmpty());
        var filled = new Page(-1);
        Arrays.fill(filled.raw, (byte) 0);
        filled.apply(false);
        assertTrue(filled.stems.isEmpty());
    }
}
