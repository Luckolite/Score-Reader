// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public final class AccidentalFragmentOrderTest {
    @Test
    public void reconsiderEarlierFragmentsAfterTheUnionExpands() throws Exception {
        int width = 80, height = 80, row = 36;
        byte[] labels = new byte[width * height], gray = new byte[labels.length];
        Arrays.fill(gray, (byte) 255);
        Arrays.fill(gray, row * width + 30, row * width + 53, (byte) 0);
        String owner = OmrScoreInterpreter.class.getName();
        var component = Class.forName(owner + "$Component");
        var construct = component.getDeclaredConstructor(int.class, int.class, int.class, int.class,
                int.class, float.class, float.class);
        var accidental = Class.forName(owner + "$AccidentalCandidate");
        var candidate = accidental.getDeclaredConstructor(component, byte.class);
        construct.setAccessible(true);
        candidate.setAccessible(true);
        var input = new ArrayList<>();
        // The fragment at 52 is first in the original search order but reaches the
        // initial fragment only after the intermediate bridges have joined it.
        for (int x : new int[] {30, 52, 36, 42, 48, 10}) {
            labels[row * width + x] = OmrMeasurePostProcessor.CLEF_OR_KEY;
            input.add(candidate.newInstance(construct.newInstance(1, x, x, row, row, (float) x, (float) row),
                    OmrMeasurePostProcessor.CLEF_OR_KEY));
        }
        var join = Arrays.stream(OmrScoreInterpreter.class.getDeclaredMethods())
                .filter(method -> method.getName().equals("joinAccidentalFragments"))
                .findFirst().orElseThrow();
        join.setAccessible(true);
        var output = (List<?>) join.invoke(null, labels, gray, width, height, input,
                List.of(new OmrScoreInterpreter.Staff(16, 64, 16)), false, new IdentityHashMap<>());
        assertEquals(2, output.size());
        var body = accidental.getDeclaredMethod("component");
        var right = component.getDeclaredMethod("maxX");
        var area = component.getDeclaredMethod("area");
        body.setAccessible(true);
        right.setAccessible(true);
        area.setAccessible(true);
        assertEquals(52, right.invoke(body.invoke(output.get(0))));
        assertEquals(5, area.invoke(body.invoke(output.get(0))));
        assertEquals(10, right.invoke(body.invoke(output.get(1))));
    }
}
