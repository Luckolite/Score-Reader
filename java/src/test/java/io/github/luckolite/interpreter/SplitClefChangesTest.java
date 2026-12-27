// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SplitClefChangesTest {
    private static final int W = 140, H = 150;

    private static void fill(byte[] plane, int x, int y, int w, int h) {
        for (int i = y; i < y + h; i++) Arrays.fill(plane, i * W + x, i * W + x + w, (byte) 0);
    }

    private static byte[] staff() {
        byte[] plane = new byte[W * H];
        Arrays.fill(plane, (byte) 255);
        for (int y = 30; y <= 110; y += 20) fill(plane, 0, y, W, 2);
        return plane;
    }

    @Test public void dividedGRequiresCrownCoilAndTail() {
        var ink = staff();
        fill(ink, 68, 36, 4, 17);
        fill(ink, 81, 36, 4, 13);
        fill(ink, 51, 95, 5, 15);
        fill(ink, 86, 95, 5, 15);
        assertFalse(OmrScoreInterpreter.reducedTrebleInk(ink, W, H, 70, 110, 20));
        fill(ink, 59, 116, 8, 10);
        fill(ink, 77, 112, 4, 14);
        assertTrue(OmrScoreInterpreter.reducedTrebleInk(ink, W, H, 70, 110, 20));
        fill(ink, 68, 36, 17, 13);
        assertFalse(OmrScoreInterpreter.reducedTrebleInk(ink, W, H, 70, 110, 20));
    }

    @Test public void reducedFRequiresBothDotsOnBothPlanes() {
        var frame = new OmrScoreInterpreter.Staff(30, 110, 20);
        var ink = staff();
        fill(ink, 50, 39, 9, 10);
        fill(ink, 68, 34, 8, 30);
        fill(ink, 58, 65, 9, 8);
        fill(ink, 49, 73, 11, 5);
        fill(ink, 82, 40, 6, 6);
        var partial = ink.clone();
        fill(ink, 82, 55, 6, 6);
        assertTrue(OmrScoreInterpreter.reducedBassEnd(ink, ink.clone(), W, H, 70, frame) > 80);
        assertEquals(-1, OmrScoreInterpreter.reducedBassEnd(ink, partial, W, H, 70, frame));
    }

    private static int returnEnd(byte[] ink, byte[] paper) {
        return OmrScoreInterpreter.splitBassBeforeBarline(ink, paper, W, H, 40,
                new OmrScoreInterpreter.Staff(30, 110, 20));
    }

    @Test public void stemlessBulbNeedsCurlBothDotsAndClosingRule() {
        var ink = staff();
        fill(ink, 36, 40, 8, 8);
        fill(ink, 55, 54, 7, 9);
        fill(ink, 39, 73, 8, 7);
        fill(ink, 76, 38, 7, 7);
        fill(ink, 76, 58, 7, 7);
        assertEquals(-1, returnEnd(ink, ink.clone()));
        fill(ink, 108, 30, 3, 81);
        assertTrue(returnEnd(ink, ink.clone()) > 80);
        for (int y : new int[]{38, 58}) {
            var missing = ink.clone();
            for (int row = y; row < y + 7; row++)
                Arrays.fill(missing, row * W + 76, row * W + 83, (byte) 255);
            assertEquals(-1, returnEnd(ink, missing));
            assertEquals(-1, returnEnd(missing, ink));
        }
        var stem = ink.clone();
        fill(stem, 70, 34, 18, 34);
        assertEquals(-1, returnEnd(ink, stem));
        var straight = ink.clone();
        for (int row = 73; row < 80; row++)
            Arrays.fill(straight, row * W + 39, row * W + 47, (byte) 255);
        fill(straight, 55, 73, 7, 7);
        assertEquals(-1, returnEnd(straight, ink));
    }

    private static Object part(String name, Object... args) throws Exception {
        var ctor = Class.forName(OmrScoreInterpreter.class.getName() + "$" + name).getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        return ctor.newInstance(args);
    }

    @Test public void aReducedFNeedsBothMarksOwnedToBeVetoed() throws Exception {
        var frame = new OmrScoreInterpreter.Staff(30, 110, 20);
        frame.index = 1;
        frame.count = 2;
        var ink = staff();
        fill(ink, 50, 39, 9, 10);
        fill(ink, 68, 34, 8, 30);
        fill(ink, 58, 65, 9, 8);
        fill(ink, 49, 73, 11, 5);
        fill(ink, 82, 40, 6, 6);
        fill(ink, 82, 55, 6, 6);
        var body = part("Component", 200, 61, 79, 32, 76, 70f, 53f);
        var dots = part("Component", 164, 82, 91, 30, 63, 85f, 45f);
        var high = part("Component", 164, 82, 91, 9, 37, 85f, 22f);
        var notes = new java.util.ArrayList<>();
        for (int x : new int[]{20, 113}) {
            var head = part("Component", 160, x-7, x+7, 43, 56, (float) x, 50f);
            var note = new ScoreNoteEvent(0, x / (float) W, 6, 1, 2, 50f / H, false, 0, 0);
            notes.add(part("DetectedNote", note, head, 20f));
        }
        var owners = new OmrScoreInterpreter.Staff[]{frame, frame};
        var scan = OmrScoreInterpreter.class.getDeclaredMethod("addSplitClefChanges", List.class, List.class,
                List.class, owners.getClass(), frame.getClass(), int.class, byte[].class, byte[].class,
                int.class, int.class, List.class);
        scan.setAccessible(true);
        for (var registry : List.of(List.of(), List.of(body), List.of(dots), List.of(body, high), List.of(body, dots))) {
            var clefs = new java.util.ArrayList<>();
            scan.invoke(null, clefs, List.of(body), notes, owners, frame, ScoreNoteEvent.CLEF_TREBLE,
                    ink, ink.clone(), W, H, registry);
            assertEquals(registry.contains(body) && registry.contains(dots) ? 0 : 1, clefs.size());
        }
    }
}
