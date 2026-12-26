// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DisplacedHalfPairTest {
    private static final int W = 120;
    private final byte[] labels = new byte[W * W];

    private byte[] draw(boolean fillRight) {
        var ink = new byte[W * W];
        Arrays.fill(ink, (byte) 255);
        for (int y = 10; y <= 80; y++) {
            ink[y * W + 60] = 20;
            for (int x = 36; x <= 84; x++) {
                double u = (x - (x < 60 ? 48 : 72)) / 12.0;
                double v = (y - (x < 60 ? 70 : 60)) / 10.0;
                double r = u * u + v * v;
                if (r <= 1) {
                    labels[y * W + x] = OmrMeasurePostProcessor.NOTEHEAD;
                    if (r > .45 || (fillRight && x > 60)) ink[y * W + x] = 40;
                }
            }
        }
        return ink;
    }

    @Test public void sparseRepairRequiresIndependentHollowOwnersOnBothPlanes() throws Exception {
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = component.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        Object joined = ctor.newInstance(736, 36, 84, 50, 80, 60f, 65f);
        var check = OmrScoreInterpreter.class.getDeclaredMethod("printedSecondPair",
                byte[].class, byte[].class, byte[].class, int.class, int.class, component, float.class);
        check.setAccessible(true);
        byte[] hollow = draw(false), filled = draw(true);
        assertTrue((boolean) check.invoke(null, labels, hollow, hollow.clone(), W, W, joined, 20f));
        assertFalse((boolean) check.invoke(null, labels, hollow, filled, W, W, joined, 20f));
        assertFalse((boolean) check.invoke(null, labels, filled, hollow, W, W, joined, 20f));
        Arrays.fill(labels, (byte) 0);
        assertFalse((boolean) check.invoke(null, labels, hollow, hollow.clone(), W, W, joined, 20f));
    }

    @Test public void bothHollowCoresAndOneCentralStemProveTheHalfValue() throws Exception {
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = component.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        Object a = ctor.newInstance(368, 36, 59, 60, 80, 48f, 70f);
        Object b = ctor.newInstance(368, 60, 84, 50, 70, 72f, 60f);
        var pair = java.util.List.of(a, b);
        var check = OmrScoreInterpreter.class.getDeclaredMethod("sharedHalfShaft",
                byte[].class, byte[].class, byte[].class, int.class, int.class, java.util.List.class, float.class);
        check.setAccessible(true);
        byte[] hollow = draw(false), filled = draw(true);
        assertTrue((boolean) check.invoke(null, labels, hollow, hollow.clone(), W, W, pair, 20f));
        assertFalse((boolean) check.invoke(null, labels, filled, hollow, W, W, pair, 20f));
        assertFalse((boolean) check.invoke(null, labels, hollow, filled, W, W, pair, 20f));
        byte[] detached = hollow.clone();
        Arrays.fill(detached, 0, W * 48, (byte) 255);
        assertFalse((boolean) check.invoke(null, labels, hollow, detached, W, W, pair, 20f));
    }
}
