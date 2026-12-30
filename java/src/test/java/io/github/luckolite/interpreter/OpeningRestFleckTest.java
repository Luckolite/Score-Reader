// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class OpeningRestFleckTest {
    private static final int W = 300, H = 230;
    private final byte[] gray = new byte[W * H], raw;
    private final List<Object> notes = new ArrayList<>();

    public OpeningRestFleckTest() throws Exception {
        Arrays.fill(gray, (byte) 255);
        box(76, 165, 8, 8);
        box(75, 171, 7, 10);
        add(80, 169, 1, -1, 8);
        for (int x : new int[]{143, 214}) {
            add(x, 48, 0, 8, 20);
            add(x, 125, 1, 6, 20);
            box(x - 10, 120, 20, 12);
            box(x - 8, 125, 2, 48);
        }
        raw = gray.clone();
    }

    private void box(int x, int y, int w, int h) {
        for (int r = y; r < y + h; r++) Arrays.fill(gray, r * W + x, r * W + x + w, (byte) 0);
    }

    private void add(int x, int y, int staff, int step, int size) throws Exception {
        var c = Class.forName(OmrScoreInterpreter.class.getName() + "$Component").getDeclaredConstructors()[0];
        c.setAccessible(true);
        var head = c.newInstance(size * size, x - size/2, x + size/2 - 1,
                y - size/2, y + size/2 - 1, (float) x, (float) y);
        var d = Class.forName(OmrScoreInterpreter.class.getName() + "$DetectedNote").getDeclaredConstructors()[0];
        d.setAccessible(true);
        notes.add(d.newInstance(new ScoreNoteEvent(0, x / (float) W, step, staff, 2, y / (float) H,
                false, 0, 0, 2, 1), head, 14f));
    }

    private int candidate() throws Exception {
        var method = OmrScoreInterpreter.class.getDeclaredMethod("openingRestFleck",
                List.class, ScoreRestEvent.class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        return (Integer) method.invoke(null, notes, new ScoreRestEvent(0, .18f, .6f, .1f, 1, 2, 1),
                gray, raw, W, H);
    }

    @Test public void stemOrBodyProtectsIndependentAttack() throws Exception {
        assertEquals(0, candidate());
        box(84, 120, 2, 51);
        assertEquals(-1, candidate());
        System.arraycopy(raw, 0, gray, 0, gray.length);
        box(70, 161, 21, 16);
        assertEquals(-1, candidate());
    }

    @Test public void noBelowRuleTraceProtectsSmallHeads() throws Exception {
        for (int y = 174; y < 182; y++) Arrays.fill(raw, y * W + 72, y * W + 83, (byte) 255);
        assertEquals(-1, candidate());
    }

    @Test public void pairedAttacksMustBeIndependentAndAligned() throws Exception {
        notes.remove(3);
        assertEquals(-1, candidate());
    }

    @Test public void companionKeepsTheSmallAttack() throws Exception {
        add(80, 54, 0, 7, 20);
        assertEquals(-1, candidate());
    }
}
