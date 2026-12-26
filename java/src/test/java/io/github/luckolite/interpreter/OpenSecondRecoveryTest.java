// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

public final class OpenSecondRecoveryTest {
    private static final int W = 250, H = 250, X = 126, Y = 120, G = 24;

    private static final class Scene {
        final byte[] labels = new byte[W * H], gray = new byte[W * H];
        final List<Object> heads = new ArrayList<>();
        final Map<Object, Integer> stems = new IdentityHashMap<>();
        final Map<Object, Float> columns = new IdentityHashMap<>();
        byte[] raw;

        Scene(int direction) {
            Arrays.fill(gray, (byte) 255);
            for (int side : new int[]{-1, 1}) {
                for (int x = -13; x <= 13; x++) {
                    for (int y = -12; y <= 12; y++) {
                        if (x * x / 184f + y * y / 144f > 1
                                || x * x / 102f + Math.pow(y + .54f * x, 2) / 20f < 1) continue;
                        int at = (Y - side * 6 + y) * W + X + side * 13 + x;
                        gray[at] = 0;
                        labels[at] = OmrMeasurePostProcessor.SYMBOL;
                    }
                }
            }
            shaft(direction);
            raw = gray.clone();
        }

        void shaft(int direction) {
            for (int d = 0; d <= 75; d++) {
                int at = (Y - d * direction) * W + X;
                gray[at] = 0;
                labels[at] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
        }

        void recover(boolean protect) throws Exception {
            recover(protect, false, 174f);
        }

        void recover(boolean protect, boolean split, float bottom) throws Exception {
            var method = OmrScoreInterpreter.class.getDeclaredMethod("recoverOpenSeconds",
                    byte[].class, byte[].class, byte[].class, int.class, int.class,
                    List.class, List.class, List.class, Set.class, Map.class, Map.class);
            method.setAccessible(true);
            var staff = new OmrScoreInterpreter.Staff(bottom - 4 * G, bottom, G);
            var symbol = IncomingTieGridScenes.make("Component", 610, X - 26, X + 26, Y - 18, Y + 18,
                    (float) X, (float) Y);
            if (split)
                symbol = IncomingTieGridScenes.make("Component", 280, X - 26, X, Y - 6, Y + 18,
                        X - 13f, Y + 6f);
            method.invoke(null, labels, gray, raw, W, H, List.of(staff), List.of(symbol), heads,
                    protect ? Set.copyOf(heads) : Set.of(), stems, columns);
        }
    }

    @Test
    public void separateSymbolHalvesNeedAnIndependentLedgerWhenOutsideTheStaff() throws Exception {
        var inside = new Scene(1);
        inside.recover(false, true, 174f);
        assertEquals(2, inside.heads.size());
        var outside = new Scene(1);
        outside.recover(false, true, 102f);
        assertTrue(outside.heads.isEmpty());
        for (int y = Y + 5; y <= Y + 6; y++)
            Arrays.fill(outside.gray, y * W + X - 36, y * W + X + 12, (byte) 0);
        outside.recover(false, true, 102f);
        assertTrue(outside.heads.isEmpty());
        outside.raw = outside.gray.clone();
        outside.recover(false, true, 102f);
        assertEquals(2, outside.heads.size());
    }

    @Test
    public void closedBowlsShareOnePrintedPositionAndStem() throws Exception {
        for (int direction : new int[]{-1, 1}) {
            var s = new Scene(direction);
            s.recover(false);
            assertEquals(2, s.heads.size());
            assertEquals(s.columns.get(s.heads.get(0)), s.columns.get(s.heads.get(1)));
            for (var head : s.heads) assertEquals(Integer.valueOf(direction), s.stems.get(head));
        }
    }

    @Test
    public void protectedOrConflictingInkCannotSupplyASecondPitch() throws Exception {
        var s = new Scene(-1);
        var fragment = IncomingTieGridScenes.make("Component", 295, X + 3, X + 24, Y - 15, Y + 3,
                X + 13f, Y - 6f);
        s.heads.add(fragment);
        s.recover(true);
        assertEquals(List.of(fragment), s.heads);
        s.recover(false);
        assertEquals(2, s.heads.size());
        assertFalse(s.heads.contains(fragment));

        for (int scenario = 0; scenario < 4; scenario++) {
            s = new Scene(-1);
            if (scenario == 0) s.shaft(1);
            if (scenario == 1) Arrays.fill(s.raw, (byte) 255);
            if (scenario == 2)
                for (int y = Y - 17; y < Y + 6; y++)
                    Arrays.fill(s.gray, y * W + X + 1, y * W + X + 26, (byte) 0);
            if (scenario == 3)
                for (int i = 0; i < s.labels.length; i++)
                    if (s.labels[i] == OmrMeasurePostProcessor.SYMBOL) s.labels[i] = OmrMeasurePostProcessor.NOTEHEAD;
            s.recover(false);
            assertTrue("scenario " + scenario, s.heads.isEmpty());
        }
    }
}
