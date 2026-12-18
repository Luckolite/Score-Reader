// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class PairedRunClockTest {
    private static final int W = 900, H = 520;
    private final byte[] gray = new byte[W * H], labels = new byte[W * H];

    private void paint(int left, int top, int right, int bottom, boolean symbol) {
        for (int y = top + 40; y <= bottom + 40; y++) {
            Arrays.fill(gray, y * W + left, y * W + right + 1, (byte) 0);
            if (symbol) Arrays.fill(labels, y * W + left, y * W + right + 1, OmrMeasurePostProcessor.SYMBOL);
        }
    }

    private ScorePageInterpretation fixture(boolean tie) {
        Arrays.fill(gray, (byte) 255);
        paint(332, 28, 344, 41, true);
        paint(277, 62, 399, 77, false);
        paint(277, 80, 399, 96, false);
        paint(428, 34, 692, 49, false);
        for (int x = 428; x <= 620; x += 96) {
            paint(x, 54, x + 72, 69, false);
            paint(x, 72, x + 72, 87, false);
        }
        paint(159, 218, 171, 230, true);
        paint(78, 297, 92, 311, false);
        for (int x = 115; x <= 235; x++) {
            int y = 273 - (x - 115) / 2;
            paint(x, y - 8, x, y + 8, false);
        }
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 18; i++) {
            int x = i == 0 ? 90 : i <= 5 ? 240 + 30 * i : 420 + 24 * (i - 6);
            int step = i <= 5 ? 0 : i % 3;
            notes.add(new ScoreNoteEvent(0, (x - 60) / 700f, step, 0, 2, (180 - step * 10f) / H,
                    tie && i == 1, 0, i == 0 ? 0 : 1, 0, i == 0 ? 2 : 0));
        }
        int[] bass = {105, 137, 179, 225, 270};
        for (int i = 0; i < bass.length; i++)
            notes.add(new ScoreNoteEvent(0, (bass[i] - 60) / 700f, 4 * i, 1, 2, (400f - 40 * i) / H,
                    false, 0, 0, 0, 1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(60f/W, 760f/W, 55f/H, 455f/H)), notes);
    }

    private ScorePageInterpretation recover(ScorePageInterpretation score) {
        return PairedRunClock.recover(score, labels, gray, gray.clone(), W, H);
    }

    @Test public void keepsHalfAndFitsBothVoicesInFourBeats() {
        var original = fixture(true);
        assertNull(PairedRunClock.addSlots(original, null));
        var score = recover(original);
        var slots = PairedRunClock.addSlots(score, null);
        assertEquals(23, slots.size());
        var notes = score.notes();
        assertSame(original.notes().get(0), notes.get(0));
        assertEquals(2, slots.get(notes.get(0)).duration(), 0);
        assertTrue(notes.get(1).tiedFromPrevious());
        assertEquals(2, slots.get(notes.get(1)).onset(), 0);
        assertEquals(.2, slots.get(notes.get(5)).duration(), 0);
        assertEquals(3, slots.get(notes.get(6)).onset(), 0);
        assertEquals(3, notes.get(17).beamCount());
        assertEquals(4, slots.get(notes.get(17)).onset() + slots.get(notes.get(17)).duration(), 1e-8);
        assertEquals(.4, slots.get(notes.get(18)).onset(), 1e-8);
        assertEquals(2, slots.get(notes.get(22)).onset(), 0);
        assertSame(score, recover(score));
    }

    @Test public void requiresBothNumeralsTieAndBassRest() {
        var score = fixture(false);
        assertSame(score, recover(score));
        score = fixture(true);
        Arrays.fill(labels, 0, 90 * W, (byte) 0);
        assertSame(score, recover(score));
        score = fixture(true);
        Arrays.fill(labels, 200 * W, labels.length, (byte) 0);
        assertSame(score, recover(score));
        score = fixture(true);
        Arrays.fill(gray, 335 * W, gray.length, (byte) 255);
        assertSame(score, recover(score));
    }

    @Test public void requiresThreeRailsGroupedInFoursAndBassBeam() {
        var score = fixture(true);
        paint(500, 54, 524, 87, false);
        assertSame(score, recover(score));
        score = fixture(true);
        for (int y = 112; y <= 127; y++) Arrays.fill(gray, y * W + 428, y * W + 693, (byte) 255);
        assertSame(score, recover(score));
        score = fixture(true);
        Arrays.fill(gray, 275 * W, 330 * W, (byte) 255);
        assertSame(score, recover(score));
    }
}
