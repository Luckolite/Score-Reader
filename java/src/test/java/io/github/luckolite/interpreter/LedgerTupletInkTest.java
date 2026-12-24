// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerTupletInkTest {
    private static final int W = 800, H = 320;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(100, 164, 16, 0, 2),
            new PlayingTechniqueDetector.Staff(220, 284, 16, 1, 2));

    private static ScoreNoteEvent note(int bar, float x, int step, int flags, int dots, int base) {
        return new ScoreNoteEvent(bar, x, step, 0, 2, (164 - step * 8f) / H, false, dots, flags, 2, base)
                .withStemDirection(1);
    }

    private static ScorePageInterpretation phrase() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++) {
            int offset = 2 * bar;
            notes.add(note(bar, .08f, offset, 0, 0, 2));
            notes.add(note(bar, .44f, offset + 2, 0, 0, 1).withTupletRatio(3, 2));
            notes.add(note(bar, .60f, offset, 1, 0, 0).withTupletRatio(3, 2));
            if (bar == 0) {
                notes.add(note(bar, .70f, -4, 1, 1, 0).withTupletRatio(3, 2));
                notes.add(note(bar, .84f, -4, 2, 0, 0).withTupletRatio(3, 2));
                notes.add(note(bar, .95f, -3, 1, 0, 0).withTupletRatio(3, 2));
            } else notes.add(note(bar, .91f, -1, 2, 0, 0));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, .5f, .1f, .9f),
                new MeasureRegion(.5f, 1, .1f, .9f)), notes);
    }

    @Test public void requireTwoShaftsAContinuousBeamAndAnIsolatedDot() {
        var input = phrase();
        byte[] labels = new byte[W * H], ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int x : new int[]{680, 735}) {
            for (int dx = -8; dx <= 8; dx++) for (int y = 174; y <= 186; y++) {
                labels[y * W + x + dx] = 2;
                ink[y * W + x + dx] = 0;
            }
            for (int y = 123; y < 181; y++) ink[y * W + x + 8] = 0;
        }
        for (int x = 688; x < 790; x++) for (int y = 119; y <= 125; y++) {
            labels[y * W + x] = 5;
            ink[y * W + x] = 0;
        }
        assertSame(input, LedgerTupletInk.apply(input, labels, ink, W, H, STAFFS));
        for (int x = 700; x < 706; x++) for (int y = 176; y < 182; y++) ink[y * W + x] = 0;
        var fixed = LedgerTupletInk.apply(input, labels, ink, W, H, STAFFS);
        assertEquals(12, fixed.notes().size());
        assertEquals(3, fixed.notes().get(11).tupletDivisor());
        assertEquals(1, fixed.notes().get(9).augmentationDots());
        for (int y = 123; y < 174; y++) ink[y * W + 743] = (byte) 255;
        assertSame(input, LedgerTupletInk.apply(input, labels, ink, W, H, STAFFS));
    }
}
