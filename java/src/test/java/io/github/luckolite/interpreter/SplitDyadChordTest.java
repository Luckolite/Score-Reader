// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class SplitDyadChordTest {
    private static final int W = 210, H = 160;
    private final List<ScoreNoteEvent> notes = new ArrayList<>();
    private final List<Object> printed = new ArrayList<>();
    private final byte[] ink = new byte[W * H];
    private final List<ScoreRestEvent> existing = new ArrayList<>();
    private final List<ScoreRestEvent> recovered = new ArrayList<>();

    private void rest(int x) {
        for (int y = 64; y < 72; y++)
            Arrays.fill(ink, y * W + x - 7, y * W + x + 3, (byte) 0);
        for (int i = 1; i < 11; i++) ink[(72 + i) * W + x - Math.round(.66f * i)] = 0;
    }

    private void draw(boolean opening, boolean inner, boolean moving) throws Exception {
        Arrays.fill(ink, (byte) 255);
        for (int y = 48; y <= 96; y += 12) Arrays.fill(ink, y * W, (y + 1) * W, (byte) 0);
        if (opening) rest(24);
        if (inner) rest(124);
        for (int x : new int[]{54, 96, 164}) {
            int[] steps = x == 164 ? new int[]{4, 1, -3} : new int[]{0, -2};
            int beams = x == 54 ? 2 : 1;
            for (int step : steps) {
                int y = 96 - step * 6;
                int px = moving && step == 1 ? x - 12 : x;
                var n = new ScoreNoteEvent(0, px / (float) W, step, 0, 1, y / (float) H,
                        false, 0, beams, 2, 0f).withStemDirection(1);
                notes.add(n);
                printed.add(IncomingTieGridScenes.make("DetectedNote", n,
                        IncomingTieGridScenes.make("Component", 110, px - 7, px + 7, y - 4, y + 4,
                                (float) px, (float) y), 12f));
            }
            for (int y = x == 164 ? 40 : 54; y <= 114; y++) ink[y * W + x + 6] = 0;
        }
        for (int y = 54; y < 60; y++) {
            Arrays.fill(ink, y * W + 60, y * W + 103, (byte) 0);
            Arrays.fill(ink, (y + 10) * W + 60, (y + 10) * W + 103, (byte) 0);
        }
    }

    private int check(boolean brokenBeam, boolean brokenShaft) throws Exception {
        var method = OmrScoreInterpreter.class.getDeclaredMethod("dyadRestPairs", List.class,
                List.class, List.class, List.class, List.class, byte[].class, byte[].class,
                byte[].class, int.class, int.class, Map.class);
        method.setAccessible(true);
        var raw = ink.clone();
        if (brokenBeam) for (int y = 64; y < 70; y++)
            Arrays.fill(raw, y * W + 72, y * W + 90, (byte) 255);
        if (brokenShaft) for (int y = 82; y < 100; y++) raw[y * W + 170] = (byte) 255;
        var before = List.copyOf(notes);
        method.invoke(null, printed, notes, List.of(new MeasureRegion(0, 1, 0, 1)),
                existing, recovered, new byte[ink.length], ink, raw, W, H, new IdentityHashMap<>());
        if (recovered.isEmpty()) assertEquals(before, notes);
        else for (int i = 0; i < notes.size(); i++) {
            assertEquals(i < 4 ? 2 : 1, notes.get(i).beamCount());
            assertEquals(i < 2 ? .5 : i < 4 ? .75 : 1.5,
                    ScoreNoteTiming.beatInMeasure(notes.get(i), notes, 2f), 1e-6);
        }
        return recovered.size();
    }

    @Test public void twoPrintedRestsBoundTheChangedChord() throws Exception {
        draw(true, true, false);
        assertEquals(2, check(false, false));
    }

    @Test public void retainedInnerRestIsNotDuplicated() throws Exception {
        draw(true, false, false);
        existing.add(new ScoreRestEvent(0, 124f / W, .45f, .12f, 0, 1, .5));
        assertEquals(1, check(false, false));
    }

    @Test public void absentOpeningDoesNotImplySilence() throws Exception {
        draw(false, true, false);
        assertEquals(0, check(false, false));
    }

    @Test public void separateAttackPreventsRepair() throws Exception {
        draw(true, true, true);
        assertEquals(0, check(false, false));
    }

    @Test public void brokenRailOrShaftPreservesTheOriginal() throws Exception {
        draw(true, true, false);
        assertEquals(0, check(true, false));
        assertEquals(0, check(false, true));
    }

    @Test public void neighboringChordMustOwnTheEntireShaft() throws Exception {
        draw(true, true, false);
        for (int y = 111; y <= 114; y++) ink[y * W + 102] = (byte) 255;
        var note = new ScoreNoteEvent(0, 115f / W, 5, 0, 1, 64f / H, false, 0, 0, 2, 4f);
        var alias = IncomingTieGridScenes.make("DetectedNote", note,
                IncomingTieGridScenes.make("Component", 200, 105, 125, 58, 70, 115f, 64f), 12f);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("restHasIndependentStem",
                alias.getClass(), List.class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        var raw = ink.clone();
        assertEquals(true, method.invoke(null, alias, List.of(printed.get(3)), ink, raw, W, H));
        assertEquals(false, method.invoke(null, alias, printed, ink, raw, W, H));
        for (int y = 76; y <= 86; y++) ink[y * W + 102] = (byte) 255;
        assertEquals(true, method.invoke(null, alias, printed, ink, raw, W, H));
    }
}
