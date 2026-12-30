// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class BrokenRuleDotTest {
    private static final int W = 200, H = 150;

    private static byte[] page(float slope, int dotY, int tone, boolean omitRule) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 240);
        for (int x = 0; x < W; x++) {
            if (Math.abs(x - 109) < 8) continue;
            for (int k = -2; k <= 2; k++) {
                if (k == 0 && omitRule) continue;
                int y = 70 + k * 16 + Math.round((x - 109) * slope);
                ink[y * W + x] = (byte) 116;
                ink[(y + 1) * W + x] = (byte) 126;
            }
        }
        for (int y = 74; y <= 82; y++) Arrays.fill(ink, y * W + 81, y * W + 97, (byte) 18);
        for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++)
            if (x * x + y * y <= 5) ink[(dotY + y) * W + 109 + x] = (byte) tone;
        return ink;
    }

    private static int count(byte[] ink, byte[] raw) throws Exception {
        var owner = OmrScoreInterpreter.class;
        var component = Class.forName(owner.getName() + "$Component").getDeclaredConstructors()[0];
        component.setAccessible(true);
        Object head = component.newInstance(144, 81, 96, 74, 82, 89f, 78f);
        var source = Class.forName(owner.getName() + "$DotAccidentalSource").getDeclaredConstructors()[0];
        source.setAccessible(true);
        Object original = source.newInstance(new byte[W * H], raw, List.of());
        var method = Arrays.stream(owner.getDeclaredMethods())
                .filter(m -> m.getName().equals("countAugmentationDots") && m.getParameterCount() == 15)
                .findFirst().orElseThrow();
        method.setAccessible(true);
        return (int) method.invoke(null, List.of(), head, 16f, ink, W, H, false, List.of(),
                List.of(head), Float.NaN, null, null, original, null, null);
    }

    @Test public void faintIslandMustContinueAcrossBothRasters() throws Exception {
        for (float lean : new float[] {-.08f, .12f}) {
            var a = page(lean, 70, 104, false);
            assertEquals(0, count(a, a.clone()));
            assertEquals(1, count(a, page(lean, 70, 104, true)));
            assertEquals(1, count(a, page(-lean, 70, 104, false)));
        }
    }

    @Test public void preservesIndependentDarkAndDisplacedDots() throws Exception {
        var dark = page(.08f, 70, 25, false);
        assertEquals(1, count(dark, dark.clone()));
        var near = page(.08f, 74, 104, false);
        assertEquals(1, count(near, near.clone()));
    }
}
