// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;
import io.github.luckolite.interpreter.MeterChangeDetector.Crop;

public class RepeatedTimeFiguresTest {
    private static final int W = 160, H = 400;
    private static final MeasureRegion BAR = new MeasureRegion(.5f, 1f, 0, 1f);
    private final byte[] paper = new byte[W * H];

    public RepeatedTimeFiguresTest() {
        Arrays.fill(paper, (byte)255);
    }

    private void stroke(int top, int left, int right, int from, int to) {
        for (int y = top + from; y < top + to; y++)
            Arrays.fill(paper, y * W + 80 + left, y * W + 80 + right, (byte)0);
    }

    private void split(int y, int from, int to) {
        stroke(y, -11, -6, from, to);
        stroke(y, 6, 11, from, to);
    }

    private Crop print(int y, int value) {
        if (value == 6 || value == 8) {
            split(y, 0, value == 6 ? 10 : 20);
            stroke(y, -11, -6, 10, 20);
            split(y, 20, 80);
        } else {
            if (value == 2) {
                split(y, 0, 18);
                stroke(y, -5, 2, 22, 30);
                stroke(y, -11, 11, 31, 38);
            } else {
                stroke(y, -11, 11, 0, 8);
                int left = value == 5 ? -11 : 5;
                stroke(y, left, left + 5, 8, 18);
                split(y, 20, 40);
            }
            stroke(y, 4, 10, 40, 80);
            stroke(y, -10, -6, 52, 66);
            stroke(y, -11, 11, 64, 68);
        }
        return new Crop(62, y, 98, y + 80, y, 20);
    }

    @Test public void agreementRequiresIndependentStavesAndSourcePixels() {
        for (int beats : new int[]{2,3}) {
            var a = print(10, beats);
            var b = print(150, beats);
            var c = print(290, beats);
            var copies = List.of(a,b,c);
            var result = RepeatedTimeFigures.opening(copies, BAR, List.of(), List.of(), paper, paper, W, H);
            assertNotNull(result);
            assertEquals(new ScoreMeterChange(0, beats, 4), result.meter());
            assertNull(RepeatedTimeFigures.opening(List.of(a,b,b), BAR, List.of(), List.of(), paper, paper, W, H));
            assertNull(RepeatedTimeFigures.opening(copies, BAR, List.of(), List.of(), paper, new byte[W * H], W, H));
            Arrays.fill(paper, (byte)255);
        }
    }

    @Test public void rejectsFiveAndContradictoryCopies() {
        assertEquals(0, RepeatedTimeFigures.read(paper, W, H, print(10, 5)));
        Arrays.fill(paper, (byte)255);
        var mixed = List.of(print(10, 2), print(150, 3), print(290, 3));
        assertNull(RepeatedTimeFigures.opening(mixed, BAR, List.of(), List.of(), paper, paper, W, H));
    }

    @Test public void openShoulderNeedsOtherThreePockets() {
        var six = print(10, 6);
        assertTrue(RepeatedTimeFigures.openSix(paper, W, H, six));
        assertFalse(RepeatedTimeFigures.openSix(paper, W, H, print(150, 8)));
        stroke(10, -11, 11, 41, 60);
        assertFalse(RepeatedTimeFigures.openSix(paper, W, H, six));
    }
    @Test public void bothDigitSilhouettesMustMatch() {
        print(10, 3);
        print(150, 3);
        assertTrue(RepeatedTimeFigures.matchingFigures(paper, W, 80, 10, 20, 80, 150, 20));
        stroke(150, -16, 17, 40, 80);
        assertFalse(RepeatedTimeFigures.matchingFigures(paper, W, 80, 10, 20, 80, 150, 20));
    }

    @Test public void mirroredRestRequiresThinLeftTailAndClearShoulder() {
        stroke(100, -12, 5, -3, 4);
        assertFalse(RepeatedTimeFigures.leftTail(paper, W, H, 80, 100, 20));
        stroke(100, -10, -6, 0, 27);
        assertTrue(RepeatedTimeFigures.leftTail(paper, W, H, 80, 100, 20));
        stroke(100, 4, 9, 0, 27);
        assertFalse(RepeatedTimeFigures.leftTail(paper, W, H, 80, 100, 20));
    }
}
