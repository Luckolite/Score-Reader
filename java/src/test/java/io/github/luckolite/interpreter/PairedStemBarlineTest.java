// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class PairedStemBarlineTest {
    private static final int WIDTH = 280, HEIGHT = 320;
    private final byte[] gray = new byte[WIDTH * HEIGHT];
    private final byte[] labels = new byte[gray.length];
    private final List<MeasureRegion> split = List.of(region(18, 103), region(117, 261));

    @Test
    public void bothWrittenPartsContinuePastAnOwnedStem() {
        drawScore();
        assertEquals(List.of(region(18, 261)), resolve());
    }

    @Test
    public void independentlyPrintedSeparatorRetainsTheSplit() {
        drawScore();
        for (int staff : new int[] {62, 198})
            ink(114, 115, staff, staff + 64, OmrMeasurePostProcessor.STEM_OR_REST);
        assertEquals(split, resolve());
    }

    @Test
    public void oneIndependentStaffRuleStillRetainsTheSplit() {
        drawScore();
        ink(114, 115, 198, 262, OmrMeasurePostProcessor.STEM_OR_REST);
        assertEquals(split, resolve());
    }

    private void drawScore() {
        Arrays.fill(gray, (byte) 255);
        for (int staff : new int[] {62, 198}) {
            for (int y = staff; y <= staff + 64; y += 16)
                ink(14, 265, y, y + 1, OmrMeasurePostProcessor.STAFF);
            for (int left : new int[] {42, 161}) {
                int tip = staff + 12;
                ink(left + 9, left + 64, tip, tip + 5, OmrMeasurePostProcessor.SYMBOL);
                drawNote(left, staff + 64, tip);
                drawNote(left + 53, staff + 56, tip);
            }
        }
    }

    private void drawNote(int x, int y, int tip) {
        ink(x + 9, x + 11, tip, y, OmrMeasurePostProcessor.STEM_OR_REST);
        for (int dy = -7; dy <= 7; dy++) {
            int radius = Math.round(10f * (float) Math.sqrt(1 - dy * dy / 64f));
            ink(x - radius, x + radius, y + dy, y + dy, OmrMeasurePostProcessor.NOTEHEAD);
        }
    }

    private void ink(int left, int right, int top, int bottom, byte label) {
        for (int y = top; y <= bottom; y++) {
            Arrays.fill(gray, y * WIDTH + left, y * WIDTH + right + 1, (byte) 0);
            Arrays.fill(labels, y * WIDTH + left, y * WIDTH + right + 1, label);
        }
    }

    private List<MeasureRegion> resolve() {
        return PrintedMeasureRhythmEvidence.collapsePairedStemCuts(split, labels, gray, WIDTH, HEIGHT);
    }

    private static MeasureRegion region(int left, int right) {
        return new MeasureRegion(left / (float) WIDTH, right / (float) WIDTH, 35f / HEIGHT, 285f / HEIGHT);
    }
}
