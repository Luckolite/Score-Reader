// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class RegisteredEnsembleRouteTest {
    private static final int WIDTH = 480, HEIGHT = 385, LEFT = 150, RIGHT = 450, GAP = 10;
    private static final List<Integer> CUTS = List.of(LEFT, 240, 325, RIGHT);

    @Test
    public void preservesPhysicalRowsWhileRejoiningAGraphicallyConnectedSystem() {
        var first = new OmrMeasurePostProcessor.SystemRun(row(35));
        var voice = row(115);
        var accompaniment = row(260);
        var alias = new OmrMeasurePostProcessor.SystemRun(row(180));
        var joined = pair(voice, accompaniment);
        var source = List.of(first, joined);
        var prepared = List.of(first, new OmrMeasurePostProcessor.SystemRun(voice), alias,
                new OmrMeasurePostProcessor.SystemRun(accompaniment));
        byte[] labels = new byte[WIDTH * HEIGHT];
        byte[] bare = raster(35, 115, 260), linked = bare.clone();
        for (int y = 155; y <= 260; y++) linked[y * WIDTH + LEFT] = 20;
        assertTrue(OmrMeasurePostProcessor.sourceRepairsSplitSystem(
                source, prepared, labels, linked, linked.clone(), WIDTH, HEIGHT));
        assertFalse(OmrMeasurePostProcessor.sourceRepairsSplitSystem(
                source, prepared, labels, bare, bare.clone(), WIDTH, HEIGHT));
        byte[] percussion = linked.clone();
        Arrays.fill(percussion, 200 * WIDTH + LEFT, 200 * WIDTH + RIGHT, (byte) 20);
        assertFalse(OmrMeasurePostProcessor.sourceRepairsSplitSystem(
                source, prepared, labels, percussion, percussion.clone(), WIDTH, HEIGHT));
    }

    @Test
    public void rejectsDetachedOpeningSpansOnlyWherePrintedRailsStartAgain() {
        var system = pair(row(115), row(260));
        var originalCuts = List.of(5, 50, LEFT, 240, 325, RIGHT);
        system.boundaries = originalCuts;
        byte[] source = raster(115, 260), labels = new byte[source.length];
        for (int y = 121; y <= 139; y++)
            Arrays.fill(labels, y * WIDTH + LEFT + 12, y * WIDTH + LEFT + 27, OmrMeasurePostProcessor.CLEF_OR_KEY);
        OmrMeasurePostProcessor.trimDetachedEnsembleStarts(List.of(system), labels, source.clone(), source, WIDTH, HEIGHT);
        assertEquals(CUTS, system.boundaries);

        system.boundaries = originalCuts;
        byte[] continuous = source.clone();
        for (int y = 115; y <= 155; y += GAP)
            Arrays.fill(continuous, y * WIDTH + 12, y * WIDTH + LEFT, (byte) 20);
        OmrMeasurePostProcessor.trimDetachedEnsembleStarts(List.of(system), labels, continuous.clone(), continuous, WIDTH, HEIGHT);
        assertEquals(originalCuts, system.boundaries);
    }

    private static OmrMeasurePostProcessor.StaffRun row(int top) {
        return new OmrMeasurePostProcessor.StaffRun(top, top + 4 * GAP, GAP, LEFT, RIGHT, CUTS, 0);
    }

    private static OmrMeasurePostProcessor.SystemRun pair(OmrMeasurePostProcessor.StaffRun a,
            OmrMeasurePostProcessor.StaffRun b) {
        var system = new OmrMeasurePostProcessor.SystemRun(a);
        system.members.add(b);
        system.lastStaff = b;
        system.bottom = b.bottom();
        return system;
    }

    private static byte[] raster(int... tops) {
        byte[] pixels = new byte[WIDTH * HEIGHT];
        Arrays.fill(pixels, (byte) 242);
        for (int top : tops)
            for (int y = top; y <= top + 4 * GAP; y += GAP)
                Arrays.fill(pixels, y * WIDTH + LEFT, y * WIDTH + RIGHT, (byte) 20);
        return pixels;
    }
}
