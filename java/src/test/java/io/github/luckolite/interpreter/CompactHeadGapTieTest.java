// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original ties at the one-pixel boundary between inclusive and exclusive head gaps. */
public class CompactHeadGapTieTest {
    private Class<?> nested(String name) {
        return Arrays.stream(OmrScoreInterpreter.class.getDeclaredClasses())
                .filter(c -> c.getSimpleName().equals(name))
                .findFirst()
                .orElseThrow();
    }

    private Object note(int x, int step, float position, float scale) throws Exception {
        var event = new ScoreNoteEvent(0, position, step, 0, 1, .5f, false, 0, 1, 2, 0);
        var headConstructor = nested("Component").getDeclaredConstructors()[0];
        headConstructor.setAccessible(true);
        var head =
                headConstructor.newInstance(
                        400,
                        Math.round((x - 14) * scale),
                        Math.round((x + 14) * scale),
                        Math.round(70 * scale),
                        Math.round(90 * scale),
                        x * scale,
                        80 * scale);
        var constructor = nested("DetectedNote").getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        return constructor.newInstance(event, head, 17 * scale);
    }

    private boolean detect(int mode, int side, int step, float scale) throws Exception {
        return detect(mode, side, step, scale, 151, false);
    }

    private boolean detect(int mode, int side, int step, float scale, int end, boolean semanticOnly)
            throws Exception {
        int w = Math.round(500 * scale), h = Math.round(170 * scale);
        byte[] labels = new byte[w * h], gray = new byte[w * h];
        Arrays.fill(gray, (byte) 255);
        for (int x = 0; x < w; x++)
            for (int y = Math.round((80 + side * 17) * scale) - 1;
                    y <= Math.round((80 + side * 17) * scale) + 1;
                    y++) {
                gray[y * w + x] = 0;
                labels[y * w + x] = 4;
            }
        for (int x = Math.round(106 * scale);
                x <= Math.round((end - (mode == 4 ? 20 : 7)) * scale);
                x++) {
            float t = (x / scale - 106) / (end - (mode == 4 ? 126f : 113f));
            if (mode == 0 || mode == 2 && t > .5f) continue;
            float curve = mode == 3 ? 7 * t : 7 * 4 * t * (1 - t);
            int yy = Math.round((80 + side * (20 + curve)) * scale);
            for (int y = yy - 1; y <= yy + 1; y++) {
                gray[y * w + x] = 0;
                if (labels[y * w + x] != 4) labels[y * w + x] = 5;
            }
        }
        var mark =
                TieContinuationAnalysis.class.getDeclaredMethod(
                        "markTieContinuations",
                        byte[].class,
                        byte[].class,
                        int.class,
                        int.class,
                        List.class);
        mark.setAccessible(true);
        var result =
                (List<?>)
                        mark.invoke(
                                null,
                                labels,
                                semanticOnly ? null : gray,
                                w,
                                h,
                                List.of(note(100, 0, .2f, scale), note(end, step, .3f, scale)));
        var getter = nested("DetectedNote").getDeclaredMethod("event");
        getter.setAccessible(true);
        return ((ScoreNoteEvent) getter.invoke(result.get(1))).tiedFromPrevious();
    }

    @Test
    public void lowerTieRetainsOverlappingShoulders() throws Exception {
        assertTrue(detect(1, 1, 0, 1));
    }

    @Test
    public void upperTieRetainsOverlappingShoulders() throws Exception {
        assertTrue(detect(1, -1, 0, 1));
    }

    @Test
    public void scaledTieRetainsOverlappingShoulders() throws Exception {
        assertTrue(detect(1, 1, 0, 1.5f));
    }

    @Test
    public void straightRuleDoesNotJoinRepeatedNotes() throws Exception {
        assertFalse(detect(0, 1, 0, 1));
    }

    @Test
    public void incompleteCurveDoesNotJoinRepeatedNotes() throws Exception {
        assertFalse(detect(2, 1, 0, 1));
    }

    @Test
    public void slopingStrokeDoesNotJoinRepeatedNotes() throws Exception {
        assertFalse(detect(3, 1, 0, 1));
    }

    @Test
    public void slurToAnotherPitchIsNotATie() throws Exception {
        assertFalse(detect(1, 1, 1, 1));
    }

    @Test
    public void tightClearanceReachesRawArcProof() throws Exception {
        assertTrue(detect(1, 1, 0, 1, 143, false));
    }

    @Test
    public void tightUpperArcReachesRawProof() throws Exception {
        assertTrue(detect(1, -1, 0, 1, 143, false));
    }

    @Test
    public void tightClearanceStillNeedsAnArc() throws Exception {
        assertFalse(detect(0, 1, 0, 1, 143, false));
    }

    @Test
    public void tightSlurCannotChangePitch() throws Exception {
        assertFalse(detect(1, 1, 1, 1, 143, false));
    }

    @Test
    public void tightSemanticOnlyEvidenceIsInsufficient() throws Exception {
        assertFalse(detect(1, 1, 0, 1, 143, true));
    }

    @Test
    public void overlappingHeadsCannotBecomeSequentialTies() throws Exception {
        assertFalse(detect(1, 1, 0, 1, 127, false));
    }

    @Test
    public void asymmetricCompactShoulderEndsBelowSecondHead() throws Exception {
        assertTrue(detect(4, 1, 0, 1, 143, false));
    }

    @Test
    public void asymmetricUpperShoulderEndsBelowSecondHead() throws Exception {
        assertTrue(detect(4, -1, 0, 1, 143, false));
    }

    private Object sixteenth(int x, int pitch, int beams, int stem) throws Exception {
        var event = new ScoreNoteEvent(0, x / 320f, pitch, 0, 1, .5f,
                false, 0, beams, 2, 0).withStemDirection(stem);
        var head = nested("Component").getDeclaredConstructors()[0];
        head.setAccessible(true);
        var note = nested("DetectedNote").getDeclaredConstructors()[0];
        note.setAccessible(true);
        return note.newInstance(event, head.newInstance(260, x - 10, x + 10, 73, 87,
                (float) x, 80f), 17f);
    }

    private boolean narrowBeamedPair(boolean arc, int pitch, int beams, int stem, boolean raw)
            throws Exception {
        int width = 320, height = 170;
        byte[] labels = new byte[width * height], gray = new byte[width * height];
        Arrays.fill(gray, (byte) 255);
        for (int x = 16; x < 300; x++) {
            labels[80 * width + x] = 4;
            gray[80 * width + x] = 0;
        }

        for (int step = 0; step < 46; step++) {
            gray[(80 + step) * width + 90] = 0;
            gray[(80 - stem * step) * width + (stem < 0 ? 119 : 139)] = 0;
        }
        if (arc) for (int x = 101; x <= 127; x++) {
            float t = (x - 101) / 26f;
            int y = Math.round(76 - 6 * 4 * t * (1 - t));
            for (int dy = -1; dy <= 1; dy++) {
                labels[(y + dy) * width + x] = 5;
                gray[(y + dy) * width + x] = 0;
            }
        }
        var mark = TieContinuationAnalysis.class.getDeclaredMethod("markTieContinuations",
                byte[].class, byte[].class, int.class, int.class, List.class);
        mark.setAccessible(true);
        var result = (List<?>) mark.invoke(null, labels, raw ? gray : null, width, height,
                List.of(sixteenth(100, 0, 2, -1), sixteenth(129, pitch, beams, stem)));
        var event = nested("DetectedNote").getDeclaredMethod("event");
        event.setAccessible(true);
        return ((ScoreNoteEvent) event.invoke(result.get(1))).tiedFromPrevious();
    }

    @Test public void returningArcMayConnectVeryCloseSixteenths() throws Exception {
        assertTrue(narrowBeamedPair(true, 0, 2, -1, true));
    }

    @Test public void narrowAdmissionKeepsOnlyTheProvedMatchingVoice() throws Exception {
        assertFalse(narrowBeamedPair(false, 0, 2, -1, true));
        assertFalse(narrowBeamedPair(true, 1, 2, -1, true));
        assertFalse(narrowBeamedPair(true, 0, 2, 1, true));
        assertFalse(narrowBeamedPair(true, 0, 1, -1, true));
        assertFalse(narrowBeamedPair(true, 0, 2, -1, false));
    }
}
