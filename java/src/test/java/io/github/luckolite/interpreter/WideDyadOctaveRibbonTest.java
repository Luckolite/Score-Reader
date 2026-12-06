// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import org.junit.Test;

public final class WideDyadOctaveRibbonTest {
    private static final int W = 800, H = 280, STAFF_TOP = 148, STAFF_GAP = 16;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS =
            List.of(new PlayingTechniqueDetector.Staff(STAFF_TOP, STAFF_TOP + 4 * STAFF_GAP, STAFF_GAP, 0, 1));
    private static final List<MeasureRegion> BARS = List.of(
            new MeasureRegion(40f / W, 415f / W, 110f / H, 241.2f / H),
            new MeasureRegion(425f / W, 760f / W, 110f / H, 241.2f / H));

    @Test
    public void aBoundedDottedOctaveCrossesTheRuleOverSevenWideDyads() {
        var raster = engraving();
        var ribbons = read(raster, raster.clone());
        assertEquals(1, ribbons.size());
        assertEquals(222.5f, ribbons.get(0).from(), .05f);
        assertEquals(565f, ribbons.get(0).to(), .05f);
    }

    @Test
    public void eachSourcePlaneMustRetainTheEightRailRuleAndHook() {
        var raster = engraving();
        for (int[] erased : List.of(new int[] {212, 56, 234, 85},
                new int[] {416, 68, 454, 78}, new int[] {417, 146, 423, 213},
                new int[] {555, 77, 562, 99})) {
            var missing = raster.clone();
            paint(missing, erased[0], erased[1], erased[2], erased[3], 255);
            assertTrue(read(raster, missing).isEmpty());
        }
    }

    private static List<CrossedDyadOctaveRibbon.Ribbon> read(byte[] original, byte[] prepared) {
        var notes = new ArrayList<ScoreNoteEvent>();
        add(notes, 0, 56, 4);
        add(notes, 0, 101, 5);
        add(notes, 0, 148, 6);
        add(notes, 0, 195, 7);
        add(notes, 0, 250, 1);
        add(notes, 0, 294, 2);
        add(notes, 0, 341, 3);
        add(notes, 0, 388, 4);
        add(notes, 1, 441, 5);
        add(notes, 1, 489, 4);
        add(notes, 1, 540, 3);
        add(notes, 1, 590, 9);
        add(notes, 1, 633, 8);
        add(notes, 1, 672, 7);
        add(notes, 1, 716, 6);
        return CrossedDyadOctaveRibbon.readAcrossBars(original, prepared, W, H, STAFFS, BARS, notes);
    }

    private static void add(List<ScoreNoteEvent> notes, int measure, int x, int lowerStep) {
        var bar = BARS.get(measure);
        float position = (x / (float) W - bar.left()) / (bar.right() - bar.left());
        for (int step : new int[] {lowerStep, lowerStep + 9}) {
            float y = (STAFF_TOP + (8 - step) * STAFF_GAP / 2f) / H;
            notes.add(new ScoreNoteEvent(measure, position, step, 0, 1, y, false)
                    .withBeamAndStem(2, -1));
        }
    }

    private static byte[] engraving() {
        var raster = new byte[W * H];
        Arrays.fill(raster, (byte) 255);
        // Bravura eight from the existing SIL-OFL template bank, scaled independently of the note owners.
        var eight = Base64.getDecoder().decode(
                "8B/wHxxwHHAc4Bzgf2B/YPx//H/wf/B/8P/w/xz/HP8P8A/wD/AP8BxwHHDwH/Af");
        for (int y = 0; y < 26; y++) {
            for (int x = 0; x < 22; x++) {
                int bit = (y * 24 / 26) * 16 + x * 16 / 22;
                if ((eight[bit / 8] & (1 << (bit % 8))) != 0) raster[(60 + y) * W + 216 + x] = 0;
            }
        }
        for (int x = 240; x <= 560; x += 8) {
            int y = 71 + (x - 240) / 112;
            paint(raster, x, y, x + 3, y + 2, 0);
        }
        for (int y : new int[] {80, 88}) paint(raster, 560, y, 562, y + 2, 0);
        paint(raster, 419, STAFF_TOP, 421, STAFF_TOP + 4 * STAFF_GAP, 0);
        return raster;
    }

    private static void paint(byte[] raster, int left, int top, int right, int bottom, int value) {
        for (int y = top; y <= bottom; y++) Arrays.fill(raster, y * W + left, y * W + right + 1, (byte) value);
    }
}
