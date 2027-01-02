// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public final class SplitNaturalPoleTest {
    private static Constructor<?> constructor(String name) throws Exception {
        var ctor = Class.forName(OmrScoreInterpreter.class.getName() + "$" + name)
                .getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        return ctor;
    }

    private boolean probe(
            boolean reversed, boolean lineage, boolean rule, boolean missingSource, boolean otherPole)
            throws Exception {
        int width = 104, height = 92;
        byte[] labels = new byte[width * height], ink = new byte[width * height];
        Arrays.fill(ink, (byte) 255);
        int area = 0, small = 0;
        for (int y = 0; y < 47; y++) {
            for (int x = -12; x <= 27; x++) {
                int p = (y + 20) * width + x + 22;
                if (y == 5) {
                    ink[p] = 0;
                    if (rule) labels[p] = 4;
                    continue;
                }
                boolean left = x >= 0 && x <= 3 && y <= 38;
                boolean right = x >= 12 && x <= 15 && (y >= 10 || otherPole);
                boolean bar = x >= 4 && x < 12 && (y >= 11 && y <= 18 || y >= 29 && y <= 36);
                if (left || right || bar) {
                    ink[p] = 0;
                    labels[p] = 3;
                    area++;
                    if (y < 5) small++;
                }
            }
        }
        var component = constructor("Component");
        Object part = component.newInstance(area - small, 22, 37, 26, 66, 29f, 45f);
        Object cap = component.newInstance(small, 22, 25, 20, 24, 23.5f, 22f);
        Object whole = component.newInstance(area, 22, 37, 20, 66, 29f, 44f);
        Object target = component.newInstance(172, 44, 62, 36, 50, 53f, 43f);
        var candidate = constructor("AccidentalCandidate");
        var clip = candidate.newInstance(part, (byte) 3);
        var full = candidate.newInstance(whole, (byte) 3);
        var source = new IdentityHashMap<Object, List<Object>>();
        if (lineage) source.put(whole, List.of(part, cap));
        var method = Arrays.stream(AccidentalOwnership.class.getDeclaredMethods())
                .filter(m -> m.getName().equals("splitNaturalPole"))
                .findFirst().orElseThrow();
        method.setAccessible(true);
        byte[] original = ink.clone();
        if (missingSource) Arrays.fill(original, (byte) 255);
        return method.invoke(null, labels, ink, original, width, height, 15.6f, target,
                reversed ? full : clip, reversed ? clip : full, source) == clip;
    }

    @Test public void restoresNaturalInEitherOrder() throws Exception {
        assertTrue(probe(true, true, true, false, false));
        assertTrue(probe(false, true, true, false, false));
    }

    @Test public void rejectsUnrelatedOrContradictedInk() throws Exception {
        assertFalse(probe(false, false, true, false, false));
        assertFalse(probe(false, true, false, false, false));
        assertFalse(probe(false, true, true, true, false));
        assertFalse(probe(false, true, true, false, true));
    }
}
