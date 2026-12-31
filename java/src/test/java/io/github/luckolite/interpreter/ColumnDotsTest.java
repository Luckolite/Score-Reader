// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import org.junit.Test;

public class ColumnDotsTest {
    private static final int WIDTH = 196, HEIGHT = 160, DOT = NoteArticulation.STACCATO;
    private final byte[] ink = new byte[WIDTH * HEIGHT];
    private final ArrayList<ScoreNoteEvent> notes = new ArrayList<>();
    private final ArrayList<NoteArticulationDetector.Anchor> anchors = new ArrayList<>();

    public ColumnDotsTest() {
        Arrays.fill(ink, (byte) 255);
    }

    private void member(int x, int y, int dir, int beams, int dots) {
        anchors.add(new NoteArticulationDetector.Anchor(x, y, 12, 0, null, 65, 113, 0, 1));
        notes.add(new ScoreNoteEvent(0, x / (float) WIDTH, 0, 0, 1, y / (float) HEIGHT,
                false, dots, beams).withStemDirection(dir));
    }

    private void rect(int x, int y, int w, int h) {
        for (int j = y; j < y + h; j++)
            Arrays.fill(ink, j * WIDTH + x, j * WIDTH + x + w, (byte) 35);
    }

    @Test public void onlyCenteredCoresCanCompleteAnEstablishedRun() {
        for (int x = 20; x <= 170; x += 30) member(x, 66, -1, 2, x == 170 ? 1 : 0);
        rect(48, 52, 4, 4);
        rect(78, 52, 4, 4);
        rect(108, 52, 12, 4);
        rect(145, 52, 4, 4);
        rect(168, 52, 4, 4);
        int[] marks = {DOT, 0, 0, 0, 0, 0};
        NoteArticulationDetector.retainColumnDots(anchors, notes, marks, ink, ink, WIDTH, HEIGHT);
        assertArrayEquals(new int[] {DOT, DOT, DOT, 0, 0, 0}, marks);
    }

    @Test public void repeatLikePairCannotEstablishArticulation() {
        for (int x = 20; x <= 80; x += 30) member(x, 66, -1, 2, 0);
        rect(48, 52, 4, 4);
        rect(48, 76, 4, 4);
        int[] marks = {DOT, 0, 0};
        NoteArticulationDetector.retainColumnDots(anchors, notes, marks, ink, ink, WIDTH, HEIGHT);
        assertArrayEquals(new int[] {DOT, 0, 0}, marks);
    }

    @Test public void threeShaftDotsLeaveTheIndependentSustainAlone() {
        for (int x = 24; x <= 144; x += 40) {
            member(x, 135, -1, 0, 0);
            member(x, 112, 1, 2, 0);
            member(x, 86, 1, 2, 0);
            rect(x + 5, 42, 3, 70);
            rect(x + 4, 28, 4, 4);
        }
        rect(29, 42, 84, 5);
        rect(29, 51, 84, 5);
        int[] marks = new int[12];
        NoteArticulationDetector.retainColumnDots(anchors, notes, marks, ink, ink, WIDTH, HEIGHT);
        for (int i = 0; i < marks.length; i++)
            assertEquals(i >= 9 || i % 3 == 0 ? 0 : DOT, marks[i]);
    }

    @Test public void fadedNeckNeedsTheOriginalDotAsWellAsTheGuide() {
        for (int x = 20; x <= 110; x += 30) member(x, 66, 1, 2, 0);
        byte[] raw = ink.clone();
        for (int x = 80; x <= 110; x += 30) {
            rect(x, 73, 1, 3);
            rect(x - 2, 76, 5, 5);
        }
        for (int y = 76; y < 81; y++)
            Arrays.fill(raw, y * WIDTH + 78, y * WIDTH + 83, (byte) 170);
        int[] marks = {DOT, DOT, 0, 0};
        NoteArticulationDetector.retainColumnDots(anchors, notes, marks, raw, ink, WIDTH, HEIGHT);
        assertArrayEquals(new int[] {DOT, DOT, DOT, 0}, marks);
    }

    @Test public void anEnhancedBeamCannotInventAThirdShaftDot() {
        for (int x = 24; x <= 104; x += 40) {
            member(x, 112, 1, 2, 0);
            member(x, 86, 1, 2, 0);
            rect(x + 5, 42, 3, 70);
        }
        rect(29, 42, 84, 5);
        rect(29, 51, 84, 5);
        rect(28, 28, 4, 4);
        rect(68, 28, 4, 4);
        byte[] raw = ink.clone();
        rect(108, 28, 4, 4);
        int[] marks = new int[6];
        NoteArticulationDetector.retainColumnDots(anchors, notes, marks, raw, ink, WIDTH, HEIGHT);
        assertArrayEquals(new int[6], marks);
        for (int y = 28; y < 32; y++)
            Arrays.fill(raw, y * WIDTH + 108, y * WIDTH + 112, (byte) 170);
        NoteArticulationDetector.retainColumnDots(anchors, notes, marks, raw, ink, WIDTH, HEIGHT);
        assertArrayEquals(new int[] {DOT, DOT, DOT, DOT, DOT, DOT}, marks);
    }
}
