// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatInkOwnershipTest {
    private static final int W = 480, H = 640;
    private static byte[] paper() {
        byte[] img = new byte[W * H];
        Arrays.fill(img, (byte) 255);
        return img;
    }

    @Test public void durationDotBeforeRepeatSurvives() {
        byte[] img = paper();
        for (int y = 80; y <= 144; y += 16) Arrays.fill(img, y * W + 100, y * W + 238, (byte) 0);
        for (int y = 80; y <= 144; y++) {
            Arrays.fill(img, y * W + 230, y * W + 232, (byte) 0);
            Arrays.fill(img, y * W + 237, y * W + 244, (byte) 0);
        }
        for (int y : new int[]{104, 120}) for (int dy = -2; dy <= 2; dy++)
            Arrays.fill(img, (y + dy) * W + 218, (y + dy) * W + 223, (byte) 0);
        assertTrue(PrintedRepeatGlyphs.outgoingDot(img, W, H, 220, 104, 16));
        assertTrue(PrintedRepeatGlyphs.outgoingDot(img, W, H, 220, 120, 16));
        assertFalse(PrintedRepeatGlyphs.outgoingDot(img, W, H, 199, 104, 16));
        for (int dy = -2; dy <= 2; dy++)
            Arrays.fill(img, (120 + dy) * W + 218, (120 + dy) * W + 223, (byte) 255);
        assertFalse(PrintedRepeatGlyphs.outgoingDot(img, W, H, 220, 104, 16));
    }

    @Test public void unnumberedOpeningNeedsMeterAndSeparateCreditOnFirstPage() {
        byte[] img = paper();
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .95f, .2f, .5f)),
                List.of(), 0, List.of(), List.of(), List.of(new ScoreMeterChange(0, 4, 4)),
                List.of(), List.of(), List.of(), List.of(), List.of());
        for (int y = 24; y < 44; y++) for (int x = 184; x < 296; x += 8)
            Arrays.fill(img, y * W + x, y * W + x + 4, (byte) 0);
        assertFalse(PrintedRepeatNavigation.provesImplicitBeginning(score, List.of(), img, W, H, 0));
        for (int y = 73; y < 83; y++) for (int x = 340; x < 456; x += 5)
            Arrays.fill(img, y * W + x, y * W + x + 2, (byte) 0);
        assertTrue(PrintedRepeatNavigation.provesImplicitBeginning(score, List.of(), img, W, H, 0));
        assertFalse(PrintedRepeatNavigation.provesImplicitBeginning(score, List.of(), img, W, H, 1));
        assertFalse(PrintedRepeatNavigation.provesImplicitBeginning(score, List.of(), paper(), W, H, 0));
    }

    @Test public void blurredClosingRuleMustStillHaveTwoDistinctCores() {
        var ink = paper();
        for (int y = 80; y <= 144; y += 16) Arrays.fill(ink, y * W + 100, y * W + 255, (byte) 0);
        for (int y : new int[]{104, 120}) for (int dy = -2; dy <= 2; dy++)
            Arrays.fill(ink, (y + dy) * W + 218, (y + dy) * W + 223, (byte) 0);
        for (int y = 80; y <= 144; y++)
            Arrays.fill(ink, y * W + 235, y * W + 254, (byte) 0);
        assertFalse(PrintedRepeatGlyphs.outgoingDot(ink, W, H, 220, 120, 16));
        for (int y = 80; y <= 144; y++)
            Arrays.fill(ink, y * W + 239, y * W + 242, (byte) 155);
        assertTrue(PrintedRepeatGlyphs.outgoingDot(ink, W, H, 220, 120, 16));
        assertTrue(PrintedRepeatGlyphs.outgoingDot(ink, W, H, 220, 104, 16));
        assertFalse(PrintedRepeatGlyphs.outgoingDot(ink, W, H, 199, 120, 16));
    }

    @Test public void broadInnerRailStillNeedsTwoObservableStrokeCores() {
        var ink = paper();
        for (int y = 80; y <= 144; y += 16) Arrays.fill(ink, y * W + 100, y * W + 257, (byte) 0);
        for (int y : new int[]{104, 120}) for (int dy = -2; dy <= 2; dy++)
            Arrays.fill(ink, (y + dy) * W + 218, (y + dy) * W + 223, (byte) 0);
        for (int y = 80; y <= 144; y++) {
            Arrays.fill(ink, y * W + 237, y * W + 241, (byte) 0);
            Arrays.fill(ink, y * W + 244, y * W + 256, (byte) 0);
        }
        assertTrue(PrintedRepeatGlyphs.outgoingDot(ink, W, H, 220, 120, 16));
        assertTrue(PrintedRepeatGlyphs.outgoingDot(ink, W, H, 219, 120, 16));
        assertFalse(PrintedRepeatGlyphs.outgoingDot(ink, W, H, 214, 120, 16));
        // A short break at the staff edge leaves both central stroke cores visible.
        for (int y = 81; y <= 89; y++) Arrays.fill(ink, y * W + 237, y * W + 241, (byte) 255);
        assertTrue(PrintedRepeatGlyphs.outgoingDot(ink, W, H, 220, 120, 16));
        // Remove the inner core through the dot spaces while keeping the staff rules.
        for (int y = 91; y <= 113; y++) {
            if ((y - 80) % 16 != 0) Arrays.fill(ink, y * W + 237, y * W + 241, (byte) 255);
        }
        assertFalse(PrintedRepeatGlyphs.outgoingDot(ink, W, H, 220, 120, 16));
    }
}
