// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.Map;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SoloFlatSourceOwnershipTest {
    private static final int WIDTH = 240, HEIGHT = 250;
    private static final int STAFF_TOP = 100, SPACING = 16, FLAT_X = 80;

    @Test
    public void sourceFlatOnTheTrebleBLineCanEstablishAKey() throws Exception {
        assertFalse("A complete B flat on both rasters is a key witness", unproved(132, true));
    }

    @Test
    public void identicalFlatShapeBelowTheStaffCannotEstablishAKey() throws Exception {
        assertTrue("Page text of the same shape is outside the registered staff", unproved(199, true));
    }

    @Test
    public void preparedOnlyFlatCannotEstablishAKey() throws Exception {
        assertTrue("Prepared ink needs independent source confirmation", unproved(132, false));
    }

    private boolean unproved(int bowl, boolean originalContainsFlat) throws Exception {
        byte[] labels = new byte[WIDTH * HEIGHT];
        byte[] paper = new byte[labels.length];
        Arrays.fill(paper, (byte) 255);
        for (int line = 0; line < 5; line++) {
            int y = STAFF_TOP + line * SPACING;
            Arrays.fill(paper, y * WIDTH + 12, y * WIDTH + WIDTH - 12, (byte) 0);
        }
        byte[] prepared = paper.clone();
        for (int y = bowl - 28; y <= bowl + 12; y++) {
            for (int x = FLAT_X; x <= FLAT_X + 14; x++) {
                double radius = Math.pow((x - FLAT_X - 3) / 11d, 2)
                        + Math.pow((y - bowl) / 9d, 2);
                if (x < FLAT_X + 3 || x > FLAT_X && radius >= .4 && radius <= 1) {
                    prepared[y * WIDTH + x] = 0;
                    labels[y * WIDTH + x] = OmrMeasurePostProcessor.SYMBOL;
                }
            }
        }
        byte[] original = originalContainsFlat ? prepared.clone() : paper;
        var owner = OmrScoreInterpreter.class;
        var component = Class.forName(owner.getName() + "$Component");
        var candidate = Class.forName(owner.getName() + "$AccidentalCandidate");
        var signature = Class.forName(owner.getName() + "$SignatureGlyph");
        var componentConstructor = component.getDeclaredConstructor(
                int.class, int.class, int.class, int.class, int.class, float.class, float.class);
        componentConstructor.setAccessible(true);
        var clef = componentConstructor.newInstance(900, 31, 57, 69, 179, 44f, 129f);
        var flat = componentConstructor.newInstance(
                210, FLAT_X, FLAT_X + 14, bowl - 28, bowl + 12, FLAT_X + 4f, bowl - 6f);
        var candidateConstructor = candidate.getDeclaredConstructor(component, byte.class);
        candidateConstructor.setAccessible(true);
        var classified = candidateConstructor.newInstance(flat, OmrMeasurePostProcessor.SYMBOL);
        var signatureConstructor = signature.getDeclaredConstructor(float.class, int.class, float.class);
        signatureConstructor.setAccessible(true);
        var unresolved = signatureConstructor.newInstance(
                FLAT_X + 4f, ScoreNoteEvent.ACCIDENTAL_FLAT, Float.NaN);
        var staff = new OmrScoreInterpreter.Staff(STAFF_TOP, STAFF_TOP + 4 * SPACING, SPACING);
        var check = KeySignatureChanges.class.getDeclaredMethod("unprovedSoloFlat", byte[].class, byte[].class, byte[].class,
                int.class, int.class, OmrScoreInterpreter.Staff.class, component, signature, Map.class);
        check.setAccessible(true);
        return (boolean) check.invoke(null, labels, prepared, original,
                WIDTH, HEIGHT, staff, clef, unresolved, Map.of(classified, FLAT_X + 4f));
    }
}
