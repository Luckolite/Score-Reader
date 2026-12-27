// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class DisplacedHalfNaturalOwnerTest {
    private static final int W = 240, H = 232;
    private static final float GAP = 19f;
    private final byte[] labels = new byte[W * H];
    private final byte[] gray = new byte[labels.length];

    private void mark(int x, int y, int label) {
        labels[y * W + x] = (byte) label;
        gray[y * W + x] = 0;
    }

    private void box(int left, int right, int top, int bottom) {
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++) mark(x, y, 3);
    }

    private void hollow(int x, int y) {
        for (int oy = -9; oy <= 9; oy++) {
            for (int ox = -11; ox <= 11; ox++) {
                float phase = ox * ox / 121f + (oy + .36f * ox) * (oy + .36f * ox) / 52f;
                if (phase >= .36f && phase <= 1.05f) mark(x + ox, y + oy, 2);
            }
        }
    }

    private List<Integer> decode(byte[] ready, byte[] original, boolean separateGlyph, boolean upper)
            throws ReflectiveOperationException {
        return decode(ready, original, separateGlyph, upper, false);
    }

    private List<Integer> decode(byte[] ready, byte[] original, boolean separateGlyph, boolean upper, boolean flat)
            throws ReflectiveOperationException {
        String name = OmrScoreInterpreter.class.getName();
        var comp = Class.forName(name + "$Component");
        var note = Class.forName(name + "$DetectedNote");
        var choice = Class.forName(name + "$WrittenAccidentalChoice");
        var box = comp.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        var makeNote = note.getDeclaredConstructor(ScoreNoteEvent.class, comp, float.class);
        var makeChoice = choice.getDeclaredConstructor(int.class, Object.class, Object.class,
                int.class, int.class, boolean.class);
        var event = note.getDeclaredMethod("event");
        var reconcile = OmrScoreInterpreter.class.getDeclaredMethod("resolveSignsOnDisplacedHalves",
                List.class, IdentityHashMap.class, IdentityHashMap.class, byte[].class,
                byte[].class, byte[].class, int.class, int.class);
        for (var access : List.of(box, makeNote, makeChoice, event, reconcile)) access.setAccessible(true);
        var natural = upper
                ? box.newInstance(175, 80, 91, 76, 120, 85f, 98f)
                : box.newInstance(175, 75, 86, 90, 134, 80f, 112f);
        var low = box.newInstance(150, 92, 114, 100, 118, 103f, 109f);
        var high = box.newInstance(150, 108, 130, 87, 105, 119f, 96f);
        var notes = new ArrayList<>(List.of(makeNote.newInstance(half(7, 103, 109), low, GAP),
                makeNote.newInstance(half(8, 119, 96), high, GAP)));
        var picks = new IdentityHashMap<>();
        var proven = new IdentityHashMap<>();
        var lowGlyph = separateGlyph ? box.newInstance(175, 63, 75, 85, 129, 68f, 108f) : natural;
        picks.put(low, makeChoice.newInstance(0, lowGlyph, low, 1, 1, false));
        picks.put(high, makeChoice.newInstance(0, natural, high, 1, 1, false));
        if (flat) {
            int shift = upper ? 0 : 10;
            var sign = box.newInstance(234, 70, 85, 67 + shift, 111 + shift, 74f, 91f + shift);
            high = box.newInstance(150, 113, 135, 90, 108, 124f, 99f);
            notes.set(0, makeNote.newInstance(half(7, 103, 109).withWrittenAccidental(-1), low, GAP));
            notes.set(1, makeNote.newInstance(half(8, 103, 99).withWrittenAccidental(2), high, GAP));
            picks.clear();
            picks.put(low, makeChoice.newInstance(-1, sign, low, 1, 1, false));
            if (separateGlyph) picks.put(high, makeChoice.newInstance(0, natural, high, 1, 1, false));
        }
        reconcile.invoke(null, notes, picks, proven, labels, ready, original, W, H);
        if (!flat && picks.size() == 1) assertTrue(proven.get(picks.containsKey(high) ? high : low) == natural);
        return List.of(((ScoreNoteEvent) event.invoke(notes.get(0))).writtenAccidental(),
                ((ScoreNoteEvent) event.invoke(notes.get(1))).writtenAccidental());
    }

    private static ScoreNoteEvent half(int step, int x, int y) {
        return new ScoreNoteEvent(0, x / (float) W, step, 1, 2, y / (float) H,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_NATURAL, ScoreNoteEvent.DURATION_HALF);
    }

    @Test
    public void naturalAtLowerHalfLeavesUpperAlterationInForce() throws Exception {
        Arrays.fill(gray, (byte) 255);
        box(75, 76, 90, 121);
        box(85, 86, 103, 134);
        box(75, 86, 104, 106);
        box(75, 86, 117, 120);
        hollow(103, 109);
        hollow(119, 96);
        assertEquals(List.of(0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY), decode(gray, gray.clone(), false, false));
        assertEquals(List.of(0, 0), decode(gray, gray.clone(), true, false));
    }

    @Test
    public void twoHollowHeadsCannotBothOwnOneNaturalFittedToTheUpperHead() throws Exception {
        Arrays.fill(gray, (byte) 255);
        box(80, 81, 76, 107);
        box(90, 91, 89, 120);
        box(80, 91, 90, 92);
        box(80, 91, 103, 106);
        hollow(103, 109);
        hollow(119, 96);
        assertEquals(List.of(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, ScoreNoteEvent.ACCIDENTAL_NATURAL),
                decode(gray, gray.clone(), false, true));
        assertEquals(List.of(0, 0), decode(gray, gray.clone(), true, true));

        var broken = gray.clone();
        for (int y = 99; y <= 110; y++)
            Arrays.fill(broken, y * W + 82, y * W + 89, (byte)255);
        assertEquals(List.of(0, 0), decode(gray, broken, false, true));
        assertEquals(List.of(0, 0), decode(broken, gray, false, true));
    }

    @Test
    public void flatBowlMustAlignWithUpperHeadOnBothPlanes() throws Exception {
        Arrays.fill(gray, (byte) 255);
        hollow(103, 109);
        hollow(124, 99);
        byte[] missing = gray.clone();
        flatAt(99);
        assertEquals(List.of(2, -1), decode(gray, gray.clone(), false, true, true));
        assertEquals(List.of(2, -1), decode(gray, gray, false, true, true));
        assertEquals(List.of(-1, 2), decode(gray, missing, false, true, true));
        assertEquals(List.of(-1, 2), decode(missing, gray, false, true, true));
        assertEquals(List.of(-1, 2), decode(gray, gray.clone(), true, true, true));
        Arrays.fill(labels, (byte) 0);
        assertEquals(List.of(-1, 2), decode(gray, gray, false, true, true));
        Arrays.fill(gray, (byte) 255);
        hollow(103, 109);
        hollow(124, 99);
        flatAt(109);
        assertEquals(List.of(-1, 2), decode(gray, gray.clone(), false, false, true));
    }

    private void flatAt(int y) {
        box(70, 72, y - 32, y + 12);
        box(73, 81, y - 9, y - 7);
        box(81, 85, y - 7, y + 2);
        for (int j = 0; j < 10; j++) box(80 - j, 84 - j, y + 2 + j, y + 2 + j);
    }
}
