// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public final class OctaveContinuationVoiceTest {
    private static final int W = 600, H = 500, GAP = 16;
    private static final int BAR = 270;
    private static final List<MeasureRegion> MEASURES = List.of(
            new MeasureRegion(0, BAR / (float) W, .3f, .84f),
            new MeasureRegion(BAR / (float) W, 1, .3f, .84f));

    private static ScoreNoteEvent note(
            int bar, int x, int y, int step, float duration, int stem, boolean tied) {
        float position = bar == 0 ? x / (float) BAR : (x - BAR) / (float) (W - BAR);
        return new ScoreNoteEvent(bar, position, step, 0, 2, y / (float) H,
                tied, 1, 0, 2, duration).withStemDirection(stem);
    }

    private static void parenthesis(byte[] gray, int center, boolean left) {
        for (int y = 115; y <= 139; y++) {
            double row = (y - 127) / 12.0;
            int d = (int) Math.round(7 * row * row);
            int x = center + (left ? d : -d);
            gray[y * W + x] = 0;
            gray[y * W + x + 1] = 0;
        }
    }

    private static List<Integer> shifts(boolean brackets, boolean tied, boolean hook) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        if (brackets) {
            parenthesis(gray, 71, true);
            parenthesis(gray, 123, false);
        }
        for (int x = 130; x <= 425; x++) {
            if ((x - 130) % 13 >= 7 && x < 422) continue;
            gray[128 * W + x] = 0;
            gray[129 * W + x] = 0;
        }
        if (hook)
            for (int y = 129; y <= 141; y++) gray[y * W + 425] = 0;
        var word = new PlayingTechniqueDetector.Word(
                "(8va)", 70f / W, 114f / H, 127f / W, 140f / H);
        var staffs = List.of(new PlayingTechniqueDetector.Staff(220, 284, GAP, 0, 2),
                new PlayingTechniqueDetector.Staff(350, 414, GAP, 1, 2));
        var notes = List.of(note(0, 119, 164, 15, 2, -1, false),
                note(1, 408, 262, 3, 1, -1, false),
                note(1, 410, 164, 15, 2, 1, tied),
                note(1, 497, 270, 2, 1, -1, false));
        return OctaveMarkDetector.apply(List.of(word), staffs, MEASURES, notes, gray, W, H)
                .stream().map(ScoreNoteEvent::octaveShift).toList();
    }

    @Test public void endingContinuationOnlyTransposesTheTiedVoice() {
        assertEquals(List.of(1, 0, 1, 0), shifts(true, true, true));
    }

    @Test public void aFreshHighAttackDoesNotRestrictAnOctaveSpan() {
        assertEquals(List.of(1, 1, 1, 0), shifts(true, false, true));
    }

    @Test public void requiresAClosedPrintedContinuation() {
        assertEquals(List.of(1, 1, 1, 0), shifts(false, true, true));
        assertEquals(List.of(1, 1, 1, 0), shifts(true, true, false));
    }
}
