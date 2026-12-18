// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** Original procedural grand staff geometry with independent open and closed ribbon controls. */
public class GrandStaffOctaveContinuationTest {
    private static final int W = 720;
    private static final int H = 1000;
    private static final int[] TREBLE = {40, 340, 640};
    private static final int[] BASS = {260, 508, 830};
    private static final int[] MARK = {173, 419, 757};

    @Test public void lowerStaffDirectionContinuesAfterAnAmbiguousSystemStart() {
        assertEquals(List.of(0, 1, 0, 1, 0, 1),
                shifts(true, false));
    }

    @Test public void openNeighborAloneCannotReplaceTheLocalOctaveDirection() {
        assertEquals(List.of(0, 1, -1, 0, 0, 1),
                shifts(false, false));
    }

    @Test public void independentUpwardEndKeepsItsTrebleOwner() {
        assertEquals(List.of(0, 1, -1, 0, 0, 1),
                shifts(true, true));
    }

    private static List<Integer> shifts(boolean finalHook, boolean middleHook) {
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        var notes = new ArrayList<ScoreNoteEvent>();
        var staffs = new ArrayList<PlayingTechniqueDetector.Staff>();
        var bars = new ArrayList<MeasureRegion>();
        for (int row = 0; row < TREBLE.length; row++) {
            float top = (TREBLE[row] - 8f) / H;
            float bottom = (BASS[row] + 72f) / H;
            bars.add(new MeasureRegion(60f / W, 350f / W, top, bottom));
            bars.add(new MeasureRegion(370f / W, 660f / W, top, bottom));
            staffs.add(new PlayingTechniqueDetector.Staff(TREBLE[row], TREBLE[row] + 64, 16, 0, 2));
            staffs.add(new PlayingTechniqueDetector.Staff(BASS[row], BASS[row] + 64, 16, 1, 2));
            notes.add(note(row * 2, 0, TREBLE[row] + 42));
            notes.add(note(row * 2, 1, BASS[row] + 42));
            int x = row == 0 ? 138 : 72;
            int y = MARK[row];
            eight(gray, x, y);
            int end = row == 2 ? 550 : 651;
            for (int dx = x + 21; dx < end; dx += 18)
                fill(gray, dx, y + 2, Math.min(end, dx + 7), y + 3);
            if (row == 2 && finalHook) {
                fill(gray, end - 9, y + 2, end, y + 3);
                fill(gray, end, y + 2, end + 1, y + 11);
                fill(gray, end, y + 23, end + 1, y + 32);
            }
            if (row == 1 && middleHook) {
                fill(gray, end - 9, y + 2, end, y + 3);
                fill(gray, end, y - 11, end + 1, y + 3);
            }
        }
        return OctaveMarkDetector.apply(List.of(), staffs, bars, notes, gray, W, H).stream()
                .map(ScoreNoteEvent::octaveShift).toList();
    }

    private static void eight(byte[] gray, int x, int y) {
        for (int center : new int[]{y + 7, y + 21})
            for (int dy = -8; dy <= 8; dy++)
                for (int dx = -7; dx <= 7; dx++) {
                    double radius = dx * dx / 49.0 + dy * dy / 64.0;
                    if (radius <= 1.1 && radius >= .3) gray[(center + dy) * W + x + dx] = 0;
                }
    }

    private static void fill(byte[] gray, int left, int top, int right, int bottom) {
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++) gray[y * W + x] = 0;
    }

    private static ScoreNoteEvent note(int measure, int staff, int y) {
        return new ScoreNoteEvent(measure, .63f, 2, staff, 2, y / (float) H,
                false, 0, 0, 2, 1);
    }
}
