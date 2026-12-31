// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original two-system note geometry with separate returning tie curves. */
public class SystemBreakTieTest {
    static final int W = 800, H = 480;
    byte[] labels = new byte[W * H], gray = new byte[W * H];

    SystemBreakTieTest setup(int mode, boolean above) {
        Arrays.fill(gray, (byte) 255);
        for (int top : new int[] {90, 300})
            for (int line = 0; line < 5; line++)
                for (int x = 40; x < 780; x++) ink(x, top + line * 16, 4);
        int currentY = mode == 3 ? 388 : 396;
        head(650, 186);
        head(180, currentY);
        int side = above ? -1 : 1;
        if (mode != 1) arc(662, 750, 186, side, mode == 5);
        if (mode != 2) arc(136, 168, currentY, mode == 4 ? -side : side, mode == 5);
        return this;
    }

    void ink(int x, int y, int label) {
        labels[y * W + x] = (byte) label;
        gray[y * W + x] = 0;
    }

    void head(int cx, int cy) {
        for (int y : new int[] {cy - 16, cy})
            for (int x = cx - 12; x <= cx + 12; x++) gray[y * W + x] = 0;
        for (int y = cy - 5; y <= cy + 5; y++)
            for (int x = cx - 7; x <= cx + 7; x++)
                if (Math.pow((x - cx) / 7d, 2) + Math.pow((y - cy) / 5d, 2) <= 1) ink(x, y, 2);
        for (int y = cy - 45; y < cy; y++) ink(cx + 7, y, 1);
    }

    void arc(int left, int right, int cy, int side, boolean straight) {
        for (int x = left; x <= right; x++) {
            float t = (x - left) / (float) (right - left);
            int y = Math.round(cy + side * (8 + (straight ? 0 : 6 * 4 * t * (1 - t))));
            ink(x, y, 5);
            ink(x, y + 1, 5);
        }
    }

    List<ScoreNoteEvent> notes() {
        return OmrScoreInterpreter.extract(
                labels,
                gray,
                W,
                H,
                List.of(
                        new MeasureRegion(.05f, .975f, 70f / H, 210f / H),
                        new MeasureRegion(.05f, .975f, 280f / H, 420f / H)));
    }

    void expected(boolean tied) {
        var notes = notes();
        assertEquals(2, notes.size());
        assertEquals(tied, notes.get(1).tiedFromPrevious());
    }

    @Test
    public void twoReturningCurvesBelowJoinAcrossSystems() {
        setup(0, false).expected(true);
    }

    @Test
    public void twoReturningCurvesAboveJoinAcrossSystems() {
        setup(0, true).expected(true);
    }

    @Test
    public void incomingCurveAloneCannotJoin() {
        setup(1, false).expected(false);
    }

    @Test
    public void outgoingCurveAloneCannotJoin() {
        setup(2, false).expected(false);
    }

    @Test
    public void differentWrittenPitchesCannotJoin() {
        setup(3, false).expected(false);
    }

    @Test
    public void curvesOnOppositeSidesCannotJoin() {
        setup(4, false).expected(false);
    }

    @Test
    public void straightStrokesCannotJoin() {
        setup(5, false).expected(false);
    }

    @Test
    public void sourceArraysArePreserved() {
        setup(0, false);
        var l = labels.clone();
        var g = gray.clone();
        notes();
        assertArrayEquals(l, labels);
        assertArrayEquals(g, gray);
    }

    private boolean shortExit(boolean bar, boolean bow, boolean returnTip, boolean moreStaff) {
        Arrays.fill(gray, (byte) 255);
        int x = 640, y = 138, edge = 682;
        for (int row = 90; row <= 154; row += 16)
            for (int col = 560; col <= (moreStaff ? 730 : edge); col++) ink(col, row, 4);
        if (bar) for (int row = 90; row <= 154; row++) ink(edge, row, 1);
        for (int col = x + 16; col <= (returnTip ? edge + 9 : edge); col++) {
            float t = (col - x - 16) / 36f;
            int row = y - Math.round(6 + (bow ? 24 * t * (1 - t) : 0));
            ink(col, row, 5);
            ink(col, row + 1, 5);
        }
        return VerifiedStaffTieRidge.overFinalBar(gray, W, H, x, y, 16, 2);
    }

    @Test public void aShortTieCanReturnBeyondTheSystemBar() {
        assertTrue(shortExit(true, true, true, false));
        assertFalse(shortExit(false, true, true, false));
        assertFalse(shortExit(true, false, true, false));
        assertFalse(shortExit(true, true, false, false));
        assertFalse(shortExit(true, true, true, true));
    }

    private static Object octavePart(String type, Object... args) throws Exception {
        var ctor = Class.forName(OmrScoreInterpreter.class.getName() + "$" + type).getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        return ctor.newInstance(args);
    }

    private List<Integer> isolatedFlags(int variant) throws Exception {
        Arrays.fill(gray, (byte) 255);
        var notes = new ArrayList<Object>();
        for (int col = 0; col < 3; col++) {
            int x = 160 + 56 * col;
            for (int row = 0; row <= (col == 0 ? 0 : 1); row++) {
                int y = 154 + row * 56;
                var box = octavePart("Component", 150, x - 10, x + 10, y - 7, y + 7, (float)x, (float)y);
                var n = new ScoreNoteEvent(0, .12f + col * .35f, 2 - row * 7, 0, 1,
                        y / (float)H, false, 0, 2);
                notes.add(octavePart("DetectedNote", n, box, 16f));
                head(x, y);
            }
            for (int y = 106; y < 154; y++) ink(x + 8, y, 1);
            if (col != 1 || variant == 1) {
                for (int y = 106; y < 137; y++) {
                    int dx = 8 + Math.min(13, y - 106);
                    for (int xx = x + dx; xx < x + dx + 4; xx++) ink(xx, y, 1);
                }
            }
            if (variant == 2 && col == 2)
                for (int y = 125; y <= 135; y++) ink(x + 13, y, 1);
        }
        var source = gray.clone();
        if (variant == 3) Arrays.fill(source, (byte)255);
        var resolve = OmrScoreInterpreter.class.getDeclaredMethod("isolatedOctaveFlags",
                List.class, byte[].class, byte[].class, int.class, int.class);
        resolve.setAccessible(true);
        resolve.invoke(null, notes, gray, source, W, H);
        var read = notes.get(0).getClass().getDeclaredMethod("event");
        read.setAccessible(true);
        var result = new ArrayList<Integer>();
        for (Object d : notes) result.add(((ScoreNoteEvent) read.invoke(d)).beamCount());
        return result;
    }

    @Test public void isolatedFlagsRequireOpenPocketsAndAnUnflaggedMiddleShaft() throws Exception {
        assertEquals(List.of(1, 0, 0, 1, 1), isolatedFlags(0));
        for (int variant = 1; variant <= 3; variant++)
            assertEquals(List.of(2, 2, 2, 2, 2), isolatedFlags(variant));
    }
}
