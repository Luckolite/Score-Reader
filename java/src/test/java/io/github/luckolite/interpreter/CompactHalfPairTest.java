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

    private static Page occludedLowerHead(int direction, boolean merged) throws Exception {
        var page = new Page(direction);
        page.heads.remove(0);
        if (merged) page.heads.set(0, IncomingTieGridScenes.make(
                "Component", 54, X - 4, X + 6, Y - 6, Y + 1, X + 2.5f, Y - 3f));
        for (int d = -2; d <= 2; d++) {
            for (int dy : new int[]{-3, -2, 2, 3}) {
                int at = (Y + dy - Math.round(.54f * d)) * W + X - 3 + d;
                page.ink[at] = 0;
                page.labels[at] = merged ? OmrMeasurePostProcessor.SYMBOL : OmrMeasurePostProcessor.CLEF_OR_KEY;
            }
        }
        page.raw = page.ink.clone();
        return page;
    }

    @Test public void sharedShaftAndSeparateSlitsRecoverAnOccludedLowerBowl() throws Exception {
        for (int direction : new int[]{-1, 1}) for (boolean merged : new boolean[]{false, true}) {
            var page = occludedLowerHead(direction, merged);
            page.apply(false);
            assertEquals(2, page.columns.size());
            for (var head : page.heads) {
                assertEquals(Float.valueOf(X), page.columns.get(head));
                assertEquals(Integer.valueOf(direction), page.stems.get(head));
            }
        }
    }

    @Test public void independentStrokeOrMissingOpeningVetoesTheDisplacedPair() throws Exception {
        for (boolean merged : new boolean[]{false, true}) {
            var flat = occludedLowerHead(1, merged);
            for (int y = Y - 12; y <= Y; y++) flat.raw[y * W + X - 6] = 0;
            flat.apply(false);
            assertTrue(flat.columns.isEmpty());
            var solid = occludedLowerHead(-1, merged);
            for (int y = Y - 5; y <= Y + 5; y++)
                Arrays.fill(solid.raw, y * W + X - 6, y * W + X, (byte) 0);
            solid.apply(false);
            assertTrue(solid.columns.isEmpty());
            var opposed = occludedLowerHead(-1, merged);
            opposed.stem(1);
            opposed.raw = opposed.ink.clone();
            opposed.apply(false);
            assertTrue(opposed.columns.isEmpty());
        }
    }

    private static byte[] hollowInk(int outer, int inner) {
        var image = new byte[W * H];
        Arrays.fill(image, (byte) 255);
        for (int d = -3; d <= 3; d++) for (int side : new int[]{-1, 1}) {
            int at = (Y - Math.round(d * .54f)) * W + X + d;
            image[at + side * 3 * W] = (byte) outer;
            image[at + side * 2 * W] = (byte) inner;
        }
        return image;
    }

    @Test public void weakRimNeedsIndependentInnerSlitsAndOneStrongOuterRim() throws Exception {
        var method = OmrScoreInterpreter.class.getDeclaredMethod("pairedAperture",
                byte[].class, byte[].class, int.class, int.class, int.class, float.class);
        method.setAccessible(true);
        byte[] weak = hollowInk(180, 120);
        byte[] strong = hollowInk(160, 120);
        assertEquals(85, method.invoke(null, weak, strong, W, X, Y, 8f));
        assertEquals(85, method.invoke(null, strong, weak, W, X, Y, 8f));
        assertTrue((int) method.invoke(null, weak, weak.clone(), W, X, Y, 8f) < 85);
        assertTrue((int) method.invoke(null, hollowInk(180, 190), strong, W, X, Y, 8f) < 85);
    }
}
