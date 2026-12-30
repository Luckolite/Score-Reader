// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.List;
import java.util.IdentityHashMap;
import org.junit.Test;
import static org.junit.Assert.*;

public final class SignChoiceTest {
    private static final int W = 112, H = 90;
    private final byte[] prepared = new byte[W * H];
    private final byte[] original = new byte[W * H];
    private final byte[] labels = new byte[W * H];

    private static Constructor<?> constructor(String name) throws Exception {
        var constructor = Class.forName(OmrScoreInterpreter.class.getName() + "$" + name)
                .getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        return constructor;
    }

    private int probe(boolean missingBridge, boolean same, float slope) throws Exception {
        Arrays.fill(prepared, (byte) 246);
        Arrays.fill(original, (byte) 155);
        Arrays.fill(labels, (byte) 0);
        int area = 0, left = W, right = 0;
        for (int y = 0; y < 45; y++) {
            int skew = Math.round((22 - y) * slope);
            for (int x = -5; x <= 19; x++) {
                boolean stems = (x >= 0 && x < 4 && y < 34)
                        || (x >= 11 && x < 15 && y >= 11);
                boolean upper = y >= 11 && y < 16;
                boolean lower = y >= 28 && y < 33;
                boolean bridge = x >= 0 && x <= 14 && (upper || lower);
                if (!stems && !bridge) continue;
                int px = 40 + x + skew, idx = (20 + y) * W + px;
                left = Math.min(left, px);
                right = Math.max(right, px);
                labels[idx] = 3;
                prepared[idx] = 0;
                if (!missingBridge || stems || upper) original[idx] = 34;
                area++;
            }
        }
        var component = constructor("Component");
        Object glyph = component.newInstance(area, left, right, 20, 64, 47f, 42f);
        Object target = component.newInstance(170, right + 3, right + 21, 35, 49, right + 12f, 42f);
        var candidate = constructor("AccidentalCandidate").newInstance(glyph, (byte) 3);
        var method = Arrays.stream(OmrScoreInterpreter.class.getDeclaredMethods())
                .filter(m -> m.getName().equals("chooseWrittenAccidental") && m.getParameterCount() == 10)
                .findFirst().orElseThrow();
        method.setAccessible(true);
        var choice = (OmrScoreInterpreter.WrittenAccidentalChoice) method.invoke(null,
                labels, W, H, List.of(candidate), target, 15f, List.of(target),
                prepared, new IdentityHashMap<>(), same ? prepared : original);
        return choice.accidental();
    }

    @Test public void promoteOnlyTheAgreedFallback() throws Exception {
        for (float slope : new float[]{-.20f, .20f}) {
            assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, probe(false, true, slope));
            assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, probe(true, false, slope));
            assertEquals(ScoreNoteEvent.ACCIDENTAL_NATURAL, probe(false, false, slope));
        }
    }
}
