// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public final class CompactFilledSecondTest {
    private static final int W = 108, H = 100, X = 54, Y = 50;
    private static final class Scene {
        final byte[] labels = new byte[W * H], gray = new byte[W * H];
        final Object symbol;
        byte[] raw;

        Scene(int direction) throws Exception {
            Arrays.fill(gray, (byte) 255);
            for (int sign : new int[]{-1, 1}) {
                for (int x = -4; x <= 4; x++)
                    for (int y = -3; y <= 3; y++) {
                        if (x * x / 18f + Math.pow(y + .32f * x, 2) / 11f > 1.0) continue;
                        int at = (Y - sign * 2 + y) * W + X + sign * 4 + x;
                        labels[at] = OmrMeasurePostProcessor.SYMBOL;
                        gray[at] = 0;
                    }
            }
            shaft(direction);
            raw = gray.clone();
            symbol = IncomingTieGridScenes.make("Component", 80, X - 8, X + 8, Y - 5, Y + 5, (float) X, (float) Y);
        }

        void shaft(int direction) {
            for (int d = 0; d <= 25; d++) {
                int at = (Y - d * direction) * W + X;
                labels[at] = OmrMeasurePostProcessor.STEM_OR_REST;
                gray[at] = 0;
            }
        }

        Object pair() throws Exception {
            var method = OmrScoreInterpreter.class.getDeclaredMethod("compactFilledPair",
                    byte[].class, byte[].class, byte[].class, int.class, int.class, symbol.getClass(), float.class);
            method.setAccessible(true);
            return method.invoke(null, labels, gray, raw, W, H, symbol, 7f);
        }

        List<Object> recover(Object fragment, boolean reserved) throws Exception {
            var method = OmrScoreInterpreter.class.getDeclaredMethod("recoverCompactFilledChords",
                    List.class, List.class, List.class, List.class, byte[].class, byte[].class, byte[].class,
                    int.class, int.class, Set.class);
            method.setAccessible(true);
            var heads = new ArrayList<>(List.of(fragment));
            method.invoke(null, List.of(new OmrScoreInterpreter.Staff(29f, 57f, 7f)),
                    heads, new ArrayList<>(), List.of(symbol), labels, gray, raw, W, H,
                    reserved ? Set.of(fragment) : Set.of());
            return heads;
        }
    }

    @Test public void compactRidgeNeedsResidualStemLabelsAndBothPlanes() throws Exception {
        for (int direction : new int[]{-1, 1}) {
            var s = new Scene(direction);
            for (int d = 7; d <= 19; d++) {
                int at = (Y - d * direction) * W + X;
                if (d > 9) s.labels[at] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                s.raw[at] = s.gray[at] = 120;
            }
            assertNotNull(s.pair());
            for (int d = 11; d <= 16; d++) s.raw[(Y - d * direction) * W + X] = (byte) 245;
            assertNull(s.pair());
            s.raw = s.gray.clone();
            for (int d = 11; d <= 16; d++) s.gray[(Y - d * direction) * W + X + 1] = 100;
            assertNull(s.pair());
            s.gray[(Y - 8 * direction) * W + X] = 100;
            for (int d = 7; d <= 19; d++) {
                int at = (Y - d * direction) * W + X;
                s.labels[at] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                s.gray[at + 1] = (byte) 255;
            }
            assertNull(s.pair());
        }
    }

    @Test public void supportsBothStemDirectionsAndRequiresBothBodies() throws Exception {
        for (int direction : new int[]{-1, 1}) {
            var s = new Scene(direction);
            var pair = s.pair();
            assertNotNull(pair);
            var stem = pair.getClass().getDeclaredMethod("stem");
            stem.setAccessible(true);
            assertEquals(direction, stem.invoke(pair));
            for (int dy = -5; dy <= 5; dy++)
                Arrays.fill(s.raw, (Y + dy) * W + X + 1, (Y + dy) * W + X + 8, (byte) 255);
            assertNull(s.pair());
        }
    }

    @Test public void preservesOpposedVoicesAndRejectsASolidBlock() throws Exception {
        var s = new Scene(1);
        s.shaft(-1);
        s.raw = s.gray.clone();
        assertNull(s.pair());
        var b = new Scene(-1);
        for (int dy = -6; dy <= 6; dy++)
            Arrays.fill(b.gray, (Y + dy) * W + X - 8, (Y + dy) * W + X + 9, (byte) 20);
        b.raw = b.gray.clone();
        assertNull(b.pair());
    }

    @Test public void cannotReplaceAnAlreadyBoundTremoloEndpoint() throws Exception {
        var s = new Scene(1);
        var fragment = IncomingTieGridScenes.make("Component", 18, 48, 52, 50, 54, 50f, 52f);
        assertSame(fragment, s.recover(fragment, true).get(0));
        assertNotSame(fragment, s.recover(fragment, false).get(0));
    }

    @Test public void aFlagNeedsAnAttachedRootAndASeparateHook() throws Exception {
        for (int direction : new int[]{-1, 1}) {
            var s = new Scene(direction);
            var pair = s.pair();
            var getter = pair.getClass().getDeclaredMethod("heads");
            getter.setAccessible(true);
            var heads = getter.invoke(pair);
            var flag = OmrScoreInterpreter.class.getDeclaredMethod("smallSecondFlag",
                    byte[].class, byte[].class, byte[].class, int.class, int.class, List.class, float.class, int.class);
            flag.setAccessible(true);
            for (int d = 0; d < 14; d++) {
                int y = Y - (25 - d) * direction;
                int offset = 2 + d / 3;
                for (int dx = offset; dx <= offset + 1; dx++) {
                    int at = y * W + X + dx;
                    s.gray[at] = 0;
                    s.labels[at] = OmrMeasurePostProcessor.SYMBOL;
                }
            }
            assertFalse((boolean) flag.invoke(null, s.labels, s.gray, s.raw, W, H, heads, 7f, direction));
            s.raw = s.gray.clone();
            assertTrue((boolean) flag.invoke(null, s.labels, s.gray, s.raw, W, H, heads, 7f, direction));
        }
    }
}
