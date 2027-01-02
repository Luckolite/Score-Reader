// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class FilledDownstemCoreTest {
    private static final int W = 100, H = 128;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H];
    private final byte[] raw;

    public FilledDownstemCoreTest() {
        Arrays.fill(gray, (byte) 255);
        for (int y = 36; y <= 44; y++) Arrays.fill(gray, y * W + 37, y * W + 61, (byte) 0);
        for (int y = 40; y <= 92; y++) {
            labels[y * W + 37] = 1;
            gray[y * W + 37] = 0;
        }
        raw = gray.clone();
    }

    private boolean completed() throws Exception {
        Class<?> type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        Object seed = ctor.newInstance(80, 43, 57, 37, 43, 50f, 40f);
        var m = LedgerSpaceOwnership.class.getDeclaredMethod("filledDownstemCore", byte[].class,
                byte[].class, byte[].class, int.class, int.class, type, float.class);
        m.setAccessible(true);
        return seed != m.invoke(null, labels, gray, raw, W, H, seed, 16f);
    }

    @Test public void darkBodyAndJoinedShaftCompleteTheThinSeed() throws Exception {
        assertTrue(completed());
    }

    @Test public void crossingRuleIsNotABoundedBody() throws Exception {
        for (int y = 38; y <= 42; y++) Arrays.fill(raw, y * W + 61, y * W + 80, (byte) 0);
        assertFalse(completed());
    }

    @Test public void detachedStemIsInsufficient() throws Exception {
        for (int y = 46; y <= 51; y++) gray[y * W + 37] = (byte) 255;
        assertFalse(completed());
    }

    @Test public void inkWithoutStemClassificationDoesNotQualify() throws Exception {
        Arrays.fill(labels, (byte) 0);
        assertFalse(completed());
    }

    @Test public void openCounterOnOriginalVetoesFilledMask() throws Exception {
        for (int y = 38; y <= 42; y++) Arrays.fill(raw, y * W + 44, y * W + 55, (byte) 255);
        assertFalse(completed());
    }
}
