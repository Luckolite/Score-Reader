// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public final class StaffJoinedFlatSourceTest {
    private static final int WIDTH = 100, HEIGHT = 100;
    private static final float GAP = 14;
    private final byte[] labels = new byte[WIDTH * HEIGHT];
    private final byte[] gray = new byte[WIDTH * HEIGHT];

    public StaffJoinedFlatSourceTest() {
        Arrays.fill(gray, (byte) 255);
        rect(10, 39, 80, 2, OmrMeasurePostProcessor.STAFF);
        rect(25, 18, 2, 30, OmrMeasurePostProcessor.CLEF_OR_KEY);
        rect(35, 30, 2, 29, OmrMeasurePostProcessor.CLEF_OR_KEY);
        rect(25, 30, 12, 4, OmrMeasurePostProcessor.CLEF_OR_KEY);
        rect(25, 44, 12, 4, OmrMeasurePostProcessor.CLEF_OR_KEY);
        rect(44, 39, 2, 2, OmrMeasurePostProcessor.SYMBOL);
    }

    @Test
    public void sameBoundsFlatReadingRequiresStaffAndParentIdentity() throws Exception {
        var omr = OmrScoreInterpreter.class;
        Class<?> component = Class.forName(omr.getName() + "$Component");
        Class<?> candidate = Class.forName(omr.getName() + "$AccidentalCandidate");
        var shape =
                component.getDeclaredConstructor(
                        int.class, int.class, int.class, int.class, int.class,
                        float.class, float.class);
        var role = candidate.getDeclaredConstructor(component, byte.class);
        shape.setAccessible(true);
        role.setAccessible(true);
        var glyph = shape.newInstance(152, 25, 36, 18, 58, 30.5f, 38.5f);
        var staffIsland = shape.newInstance(2, 30, 31, 39, 39, 30.5f, 39f);
        var joined = shape.newInstance(154, 25, 36, 18, 58, 30.5f, 38.5f);
        var originalRole = role.newInstance(glyph, OmrMeasurePostProcessor.CLEF_OR_KEY);
        var joinedRole = role.newInstance(joined, (byte) 0);
        var source =
                AccidentalOwnership.class.getDeclaredMethod(
                        "staffJoinedFlatSource",
                        byte[].class,
                        byte[].class,
                        int.class,
                        candidate,
                        candidate,
                        float.class,
                        Map.class);
        source.setAccessible(true);
        var lineage = Map.of(joined, List.of(staffIsland, glyph));
        assertEquals(true, source.invoke(null, labels, gray, WIDTH, joinedRole, originalRole, GAP, lineage));
        assertEquals(true, source.invoke(null, labels, gray, WIDTH, originalRole, joinedRole, GAP, lineage));
        assertEquals(false, source.invoke(null, labels, gray, WIDTH, joinedRole, originalRole, GAP, Map.of()));
        var duplicate = Map.of(joined, List.of(glyph, glyph));
        assertEquals(false, source.invoke(null, labels, gray, WIDTH, joinedRole, originalRole, GAP, duplicate));
        for (int x = 10; x < 25; x++) gray[39 * WIDTH + x] = (byte) 255;
        assertEquals(false, source.invoke(null, labels, gray, WIDTH, joinedRole, originalRole, GAP, lineage));
    }

    private void rect(int x, int y, int w, int h, byte label) {
        for (int yy = y; yy < y + h; yy++) {
            for (int xx = x; xx < x + w; xx++) {
                labels[yy * WIDTH + xx] = label;
                gray[yy * WIDTH + xx] = 0;
            }
        }
    }
}
