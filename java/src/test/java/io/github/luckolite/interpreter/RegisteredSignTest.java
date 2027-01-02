// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class RegisteredSignTest {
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

    private Object probe(boolean sharp, boolean missingBridge, boolean same, float noteY) throws Exception {
        return probe(sharp, missingBridge, same, noteY, 0);
    }

    private Object probe(boolean sharp, boolean missingBridge, boolean same, float noteY, int shift)
            throws Exception {
        Arrays.fill(prepared, (byte) 246);
        Arrays.fill(original, (byte) 155);
        Arrays.fill(labels, (byte) 0);
        int area = 0, left = W, right = 0;
        for (int y = 0; y < 45; y++) {
            int skew = Math.round((22 - y) * .15f);
            for (int x = -5; x <= 19; x++) {
                boolean stems = (x >= 0 && x < 4 && (sharp || y < 34))
                        || (x >= 11 && x < 15 && (sharp || y >= 11));
                boolean upper = y >= 11 && y < 16;
                boolean lower = y >= 28 && y < 33;
                boolean bridge = x >= (sharp ? -4 : 0) && x <= (sharp ? 18 : 14) && (upper || lower);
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
        Object target = component.newInstance(170, right + 3 + shift, right + 21 + shift, 35, 49, right + 12f + shift, noteY);
        var candidate = constructor("AccidentalCandidate").newInstance(glyph, (byte) 3);
        var method = Arrays.stream(ScoreMethodLookup.in(
                AccidentalOwnership.class,
                WrittenAccidentalSelection.class).getDeclaredMethods())
                .filter(m -> m.getName().equals("registeredSign")).findFirst().orElseThrow();
        method.setAccessible(true);
        return method.invoke(null, labels, prepared, same ? prepared : original, W, H, candidate, target, 15f);
    }

    private static int accidental(Object result) throws Exception {
        assertNotNull(result);
        var method = result.getClass().getDeclaredMethod("accidental");
        method.setAccessible(true);
        return (int) method.invoke(result);
    }

    @Test public void shiftedNatural() throws Exception {
        var result = probe(false, false, false, 42f);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_NATURAL, accidental(result));
    }

    @Test public void shiftedSharp() throws Exception {
        var result = probe(true, false, false, 42f);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, accidental(result));
    }

    @Test public void missingEvidence() throws Exception {
        assertNull(probe(false, true, false, 42f));
        assertNull(probe(true, true, false, 42f));
        assertNull(probe(false, false, true, 42f));
        assertNull(probe(true, false, false, 51f));
    }

    @Test public void duplicateOpticalCandidateIsStillOneSign() throws Exception {
        probe(true, false, false, 42f);
        // The segmentation fills the counters but both rasters keep them open.
        for (int y = 8; y < 37; y++) {
            int skew = Math.round((22 - y) * .15f);
            for (int x = 4; x < 11; x++) labels[(20 + y) * W + 40 + x + skew] = 3;
        }
        int left = W, right = 0, area = 0;
        for (int i = 0; i < labels.length; i++) if (labels[i] == 3) {
            left = Math.min(left, i % W);
            right = Math.max(right, i % W);
            area++;
        }
        var component = constructor("Component");
        var candidate = constructor("AccidentalCandidate");
        Object glyph = component.newInstance(area, left, right, 20, 64, 47f, 42f);
        Object note = component.newInstance(170, right + 12, right + 30, 35, 49, right + 21f, 42f);
        Object first = candidate.newInstance(glyph, (byte) 3);
        Object duplicate = candidate.newInstance(component.newInstance(area, left, right, 20, 64, 47f, 42f), (byte) 3);
        Object distinct = candidate.newInstance(component.newInstance(area, left, right, 20, 64, 48f, 42f), (byte) 3);
        var choose = Arrays.stream(ScoreMethodLookup.in(
                AccidentalOwnership.class,
                WrittenAccidentalSelection.class).getDeclaredMethods())
                .filter(m -> m.getName().equals("chooseWrittenAccidental") && m.getParameterCount() == 10)
                .findFirst().orElseThrow();
        choose.setAccessible(true);
        for (var signs : java.util.List.of(java.util.List.of(first), java.util.List.of(first, duplicate),
                java.util.List.of(first, distinct, duplicate))) {
            Object result = choose.invoke(null, labels, W, H, signs, note, 15f,
                    java.util.List.of(note), prepared, java.util.Map.of(), original);
            assertEquals(signs.size() == 3 ? ScoreNoteEvent.ACCIDENTAL_FROM_KEY : ScoreNoteEvent.ACCIDENTAL_SHARP,
                    accidental(result));
        }
    }

    @Test public void closeInkCanOwnAStrongSharpEvenWhenTheCentroidIsDistant() throws Exception {
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, accidental(probe(true, false, false, 42f, 10)));
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, accidental(probe(true, false, false, 42f, 9)));
        assertNull(probe(true, false, false, 42f, 11));
        assertNull(probe(false, false, false, 42f, 9));
        assertNull(probe(true, true, false, 42f, 9));
        assertNull(probe(true, false, false, 47f, 10));
    }

    @Test public void flatRequiresMoreThanTheLeftRail() {
        Arrays.fill(prepared,(byte)218);
        for (int y=20;y<=60;y++) prepared[y*W+40]=20;
        assertTrue(ChordAccidentalEvidence.openingRail(prepared,prepared.clone(),W,H,40,43,60,10));
        assertFalse(ChordAccidentalEvidence.openingRail(prepared,prepared.clone(),W,H,40,26,60,10));
        assertFalse(ChordAccidentalEvidence.openingRail(prepared,original,W,H,40,43,60,10));
        for (int y=51;y<61;y++) prepared[y*W+40]=(byte)240;
        assertFalse(ChordAccidentalEvidence.openingRail(prepared,prepared.clone(),W,H,40,43,60,10));
    }
}
