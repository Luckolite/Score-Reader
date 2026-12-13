// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class ParallelSixteenthBeamsTest {
    private static final int WIDTH = 1024;
    private static final int HEIGHT = 224;
    private static final int FIRST_SHAFT = 55;
    private static final int ATTACK_SPACING = 61;

    @Test
    public void displacedHeadAndOvershootingShaftRetainBothVoices() {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int index = 0; index < 16; index++) {
            int shaft = FIRST_SHAFT + index * ATTACK_SPACING;
            int upperHead = shaft - 8;
            int lowerHead = shaft + 10;
            // The retained attack can sit on the shared shaft instead of the shifted head.
            int retainedUpperHead = index == 2 ? shaft : upperHead;
            notes.add(note(retainedUpperHead, 95, 9, 1));
            notes.add(note(lowerHead, 118, 6, -1));
            rectangle(ink, upperHead - 5, upperHead + 5, 92, 98);
            rectangle(ink, lowerHead - 5, lowerHead + 5, 115, 121);
            rectangle(ink, shaft, shaft + 1, 49, 95);
            rectangle(ink, shaft + 2, shaft + 3, 118, index == 12 ? 176 : 168);
        }
        for (int index = 0; index < 16; index += 4) {
            int left = FIRST_SHAFT + index * ATTACK_SPACING;
            int right = left + 3 * ATTACK_SPACING;
            rectangle(ink, left, right + 1, 49, 53);
            rectangle(ink, left, right + 1, 60, 64);
            rectangle(ink, left + 2, right + 3, 164, 168);
            rectangle(ink, left + 2, right + 3, 153, 157);
        }
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), List.of(), List.of()));
        var recovered = ParallelSixteenthBeams.capture(score, ink, ink.clone(), WIDTH, HEIGHT);
        var groups = recovered.beamSource().groups();
        assertEquals(8, groups.size());
        assertTrue(groups.stream().allMatch(group -> group.bridges().equals(List.of(3, 3, 3))));

        byte[] missingRawRail = ink.clone();
        int lastQuartet = FIRST_SHAFT + 12 * ATTACK_SPACING;
        for (int y = 153; y <= 157; y++)
            Arrays.fill(missingRawRail, y * WIDTH + lastQuartet + 4,
                    y * WIDTH + lastQuartet + 3 * ATTACK_SPACING + 2, (byte) 255);
        var unsupported = ParallelSixteenthBeams.capture(score, ink, missingRawRail, WIDTH, HEIGHT);
        assertTrue(unsupported.beamSource().groups().isEmpty());
    }

    private static ScoreNoteEvent note(int x, int y, int staffStep, int direction) {
        return new ScoreNoteEvent(0, x / (float) WIDTH, staffStep, 0, 1, y / (float) HEIGHT, false, 0, 2)
                .withBeamAndStem(2, direction);
    }

    private static void rectangle(byte[] ink, int left, int right, int top, int bottom) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(ink, y * WIDTH + left, y * WIDTH + right + 1, (byte) 0);
    }
}
