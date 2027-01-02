// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class DisplacedDyadStemTest {
    private static final int WIDTH = 160, HEIGHT = 200;

    @Test public void displacedUpperVoiceDoesNotLendItsFlagToBareThird() throws Exception {
        assertTrue(bare(true, true, false, false));
    }

    @Test public void competingStemAndBothChordHeadsAreRequired() throws Exception {
        assertFalse(bare(false, true, false, false));
        assertFalse(bare(true, false, false, false));
    }

    @Test public void realLowerFlagOnEitherRasterVetoesRepair() throws Exception {
        assertFalse(bare(true, true, true, false));
        assertFalse(bare(true, true, false, true));
    }

    private static boolean bare(boolean up, boolean doubled, boolean preparedFlag, boolean rawFlag)
            throws Exception {
        var type = OmrScoreInterpreter.class;
        var component = Class.forName(type.getName() + "$Component");
        var make = component.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        make.setAccessible(true);
        var lower = make.newInstance(235, 83, 102, 105, 119, 92f, 112f);
        var upper = make.newInstance(235, 83, 102, 89, 103, 92f, 96f);
        var other = make.newInstance(235, 63, 82, 81, 95, 72f, 88f);
        var method = BeamCountEvidence.class.getDeclaredMethod("displacedDyadHasBareStem", byte[].class,
                byte[].class, int.class, int.class, component, float.class, List.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, raster(up, preparedFlag, 255), raster(up, rawFlag, 142),
                WIDTH, HEIGHT, lower, 16f,
                doubled ? List.of(lower, upper, other) : List.of(lower, other));
    }

    private static byte[] raster(boolean up, boolean flag, int paper) {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) paper);
        for (int y = 96; y <= 148; y++)
            Arrays.fill(ink, y * WIDTH + 83, y * WIDTH + 86, (byte) 20);
        if (up) {
            for (int y = 33; y <= 88; y++)
                Arrays.fill(ink, y * WIDTH + 79, y * WIDTH + 82, (byte) 20);
            for (int y = 33; y <= 38; y++)
                Arrays.fill(ink, y * WIDTH + 81, y * WIDTH + 100, (byte) 20);
        }
        if (flag)
            for (int y = 143; y <= 148; y++)
                Arrays.fill(ink, y * WIDTH + 84, y * WIDTH + 106, (byte) 20);
        return ink;
    }
}
