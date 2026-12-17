// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class PairedBeamedAccidentalTest {
    private static final int WIDTH = 288;
    private static final int HEIGHT = 224;
    private static final int UPPER = 61;
    private static final int LOWER = UPPER + 56;
    private static final int INITIAL = 132;
    private static final MeasureRegion BAR = new MeasureRegion(16f / WIDTH, 272f / WIDTH,
            32f / HEIGHT, (32f + 8.2f * 16f) / HEIGHT);

    @Test
    public void octaveDoubleFlatsCarryWithoutPrintingAgain() {
        byte[] ink = blank();
        for (int y : new int[]{UPPER, LOWER}) {
            flat(ink, INITIAL - 44, y);
            flat(ink, INITIAL - 27, y);
        }
        var score = octaves(-1, -1);
        var marks = new ArrayList<SourceLocalAccidental.ProvedMark>();
        var repaired = BeamedDoubleFlatCarry.reconcile(score, ink, ink.clone(), WIDTH, HEIGHT, marks::add);
        assertEquals(List.of(2, -2, -2, -2, -2), accidentals(repaired));
        assertEquals(List.of(false, false), marks.stream().map(SourceLocalAccidental.ProvedMark::naturalPrefix).toList());
    }

    @Test
    public void missingRequiredSpineInOneRasterRefusesTheOctaveSeed() {
        byte[] original = blank();
        for (int y : new int[]{UPPER, LOWER}) {
            flat(original, INITIAL - 44, y);
            flat(original, INITIAL - 27, y);
        }
        byte[] prepared = original.clone();
        rectangle(prepared, INITIAL - 27, INITIAL - 25, UPPER - 30, UPPER + 9, (byte) 255);
        var score = octaves(-1, -1);
        var marks = new ArrayList<SourceLocalAccidental.ProvedMark>();
        assertSame(score, BeamedDoubleFlatCarry.reconcile(score, prepared, original, WIDTH, HEIGHT, marks::add));
        assertEquals(List.of(), marks);
    }

    @Test
    public void detachedInkDoesNotObscureOneOwnedNaturalFlat() {
        byte[] ink = blank();
        for (int y : new int[]{UPPER, LOWER}) {
            flat(ink, INITIAL - 27, y);
            rectangle(ink, INITIAL - 44, INITIAL - 42, y - 28, y + 11, (byte) 0);
            rectangle(ink, INITIAL - 34, INITIAL - 32, y - 16, y + 24, (byte) 0);
            rectangle(ink, INITIAL - 42, INITIAL - 32, y - 13, y - 10, (byte) 0);
            rectangle(ink, INITIAL - 42, INITIAL - 32, y + 3, y + 6, (byte) 0);
        }
        rectangle(ink, INITIAL - 18, INITIAL - 15, UPPER - 21, UPPER - 19, (byte) 0);
        var marks = new ArrayList<SourceLocalAccidental.ProvedMark>();
        var repaired = BeamedDoubleFlatCarry.reconcile(octaves(0, -1), ink, ink.clone(), WIDTH, HEIGHT, marks::add);
        assertEquals(List.of(2, -1, -1, -1, -1), accidentals(repaired));
        assertEquals(List.of(true), marks.stream().map(SourceLocalAccidental.ProvedMark::naturalPrefix).toList());
    }

    @Test
    public void continuousInterveningStemDoesNotBlockCarryButAccidentalLengthInkDoes() {
        byte[] original = blank();
        for (int y : new int[]{UPPER, LOWER}) {
            flat(original, INITIAL - 44, y);
            flat(original, INITIAL - 27, y);
        }
        var score = octaves(-1, -1);
        byte[] throughStem = original.clone(), shortSpine = original.clone();
        rectangle(throughStem, 150, 151, UPPER - 50, UPPER + 35, (byte) 0);
        rectangle(shortSpine, 150, 151, UPPER - 30, UPPER + 10, (byte) 0);
        assertEquals(List.of(2, -2, -2, -2, -2),
                accidentals(BeamedDoubleFlatCarry.reconcile(
                        score, throughStem, throughStem.clone(), WIDTH, HEIGHT, mark -> {})));
        assertEquals(List.of(2, -2, -2, -1, -2),
                accidentals(BeamedDoubleFlatCarry.reconcile(
                        score, shortSpine, shortSpine.clone(), WIDTH, HEIGHT, mark -> {})));
    }

    private static List<Integer> accidentals(ScorePageInterpretation score) {
        return score.notes().stream().map(ScoreNoteEvent::writtenAccidental).toList();
    }

    private static ScorePageInterpretation octaves(int upper, int lower) {
        return new ScorePageInterpretation(List.of(BAR), List.of(note(72, LOWER + 16, 2, 2),
                note(INITIAL, UPPER, 11, upper), note(INITIAL, LOWER, 4, lower),
                note(204, UPPER, 11, upper), note(204, LOWER, 4, lower)));
    }

    private static ScoreNoteEvent note(int x, int y, int step, int accidental) {
        float position = (x / (float) WIDTH - BAR.left()) / (BAR.right() - BAR.left());
        return new ScoreNoteEvent(0, position, step, 0, 1, y / (float) HEIGHT, false,
                0, 1, accidental, 0).withStemDirection(-1);
    }

    private static byte[] blank() {
        var ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        return ink;
    }

    private static void flat(byte[] ink, int x, int y) {
        rectangle(ink, x, x + 2, y - 30, y + 9, (byte) 0);
        rectangle(ink, x + 2, x + 10, y - 10, y - 7, (byte) 0);
        rectangle(ink, x + 8, x + 12, y - 7, y + 2, (byte) 0);
        rectangle(ink, x + 3, x + 10, y + 2, y + 6, (byte) 0);
    }

    private static void rectangle(byte[] ink, int left, int right, int top, int bottom, byte value) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(ink, y * WIDTH + left, y * WIDTH + right + 1, value);
    }
}
