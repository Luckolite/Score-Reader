// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class FlagFlatOwnershipTest {
    private static final int WIDTH = 160, HEIGHT = 130;
    private static final float GAP = 10;
    private final byte[] labels = new byte[WIDTH * HEIGHT];
    private final byte[] gray = new byte[WIDTH * HEIGHT];

    public FlagFlatOwnershipTest() {
        Arrays.fill(gray, (byte) 255);
        for (int y = 96; y <= 104; y++) {
            for (int x = 64; x <= 76; x++) {
                if (Math.pow((x - 70) / 6.0, 2) + Math.pow((y - 100) / 4.0, 2) <= 1)
                    ink(x, y, OmrMeasurePostProcessor.NOTEHEAD);
            }
        }
        for (int y = 65; y <= 99; y++) {
            ink(75, y, OmrMeasurePostProcessor.STEM_OR_REST);
            ink(76, y, OmrMeasurePostProcessor.STEM_OR_REST);
        }
        for (int y = 65; y <= 83; y++) {
            int offset = y <= 73 ? (y - 65) : 8 + (y - 73) / 4;
            for (int x = 76 + offset; x <= 78 + offset; x++)
                ink(x, y, OmrMeasurePostProcessor.SYMBOL);
        }
    }

    private void ink(int x, int y, byte label) {
        labels[y * WIDTH + x] = label;
        gray[y * WIDTH + x] = 20;
    }

    private boolean owned(byte[] original, boolean precedingHead) throws Exception {
        Class<?> component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = component.getDeclaredConstructor(int.class, int.class,
                int.class, int.class, int.class, float.class, float.class);
        constructor.setAccessible(true);
        var flag = constructor.newInstance(57, 76, 88, 65, 83, 82f, 74f);
        var prior = constructor.newInstance(70, 64, 76, 96, 104, 70f, 100f);
        var target = constructor.newInstance(70, 99, 111, 89, 97, 105f, 93f);
        var proof = ChordAccidentalEvidence.class.getDeclaredMethod("priorStemOwnsFlatShapedFlag",
                byte[].class, byte[].class, byte[].class, int.class, int.class,
                component, component, List.class, float.class);
        proof.setAccessible(true);
        return (boolean) proof.invoke(null, labels, gray, original, WIDTH, HEIGHT, flag, target,
                precedingHead ? List.of(prior, target) : List.of(target), GAP);
    }

    @Test public void sharedShaftAndFlagInBothRastersEstablishOwnership() throws Exception {
        assertTrue(owned(gray.clone(), true));
        assertFalse(owned(gray.clone(), false));
    }

    @Test public void originalMustSupportShaftAndNoAccidentalLabelMayBePresent() throws Exception {
        byte[] original = gray.clone();
        for (int y = 85; y <= 94; y++) {
            original[y * WIDTH + 75] = (byte) 255;
            original[y * WIDTH + 76] = (byte) 255;
        }
        assertFalse(owned(original, true));
        labels[74 * WIDTH + 86] = OmrMeasurePostProcessor.CLEF_OR_KEY;
        assertFalse(owned(gray.clone(), true));
    }
}
