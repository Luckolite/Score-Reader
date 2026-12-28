// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class MeasureGridReviewTest {
    private static final int WIDTH = 400, HEIGHT = 150;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(50, 90, 10, 0, 1));

    @Test public void missingRuleProofRequestsReviewAndAProvedGridCanReplaceIt() {
        var raster = ink();
        var original = score(.5f, .1f, .25f, .375f, .5f, .625f, .75f, .9f);
        var candidate = score(.5f, .1f, .375f, .625f, .9f);
        var disputed = MeasureGridReview.inspect(original, STAFFS, raster, WIDTH, HEIGHT);
        var corrected = MeasureGridReview.inspect(candidate, STAFFS, raster, WIDTH, HEIGHT);
        assertEquals(new MeasureGridReview.Evidence(2, 3), disputed);
        assertEquals(new MeasureGridReview.Evidence(2, 0), corrected);
        assertTrue(disputed.needsDetail());
        assertFalse(corrected.needsDetail());
        assertTrue(MeasureGridReview.prefers(original, disputed, candidate, corrected));
        assertFalse(MeasureGridReview.prefers(original, disputed,
                score(.54f, .1f, .375f, .625f, .9f), corrected));
        assertFalse(MeasureGridReview.prefers(original, disputed, candidate,
                new MeasureGridReview.Evidence(1, 0)));
    }

    @Test public void aLineOfStaffInkOrAShortStemIsNotABarline() {
        var raster = ink();
        for (int y = 55; y < 85; y++) raster[y * WIDTH + 200] = 0;
        var score = score(.5f, .1f, .375f, .5f, .625f, .9f);
        assertEquals(new MeasureGridReview.Evidence(2, 1),
                MeasureGridReview.inspect(score, STAFFS, raster, WIDTH, HEIGHT));
    }

    @Test public void findsAnOmittedDividerInsideAnOtherwiseSupportedGrid() {
        int height = 300;
        var rows = List.of(new PlayingTechniqueDetector.Staff(92, 132, 10, 0, 2),
                new PlayingTechniqueDetector.Staff(146, 186, 10, 1, 2));
        var raster = new byte[WIDTH * height];
        Arrays.fill(raster, (byte) 255);
        for (var staff : rows)
            for (int y = (int) staff.top(); y <= staff.bottom(); y += 10)
                Arrays.fill(raster, y * WIDTH, (y + 1) * WIDTH, (byte) 0);
        for (int y = 92; y <= 186; y++)
            for (int x : new int[]{150, 200, 250}) raster[y * WIDTH + x] = 0;
        var merged = score(.5f, .1f, .375f, .625f, .9f);
        var split = score(.5f, .1f, .375f, .5f, .625f, .9f);
        var before = MeasureGridReview.inspect(merged, rows, raster, WIDTH, height);
        var after = MeasureGridReview.inspect(split, rows, raster, WIDTH, height);
        assertEquals(1, before.omitted());
        assertTrue(before.needsDetail());
        assertEquals(0, after.omitted());
        assertTrue(MeasureGridReview.prefers(merged, before, split, after));
        assertFalse(MeasureGridReview.prefers(merged, before, score(.5f, .1f, .375f, .55f, .625f, .9f), after));

        var original = raster.clone();
        for (int y = 133; y < 146; y++) original[y * WIDTH + 200] = (byte) 255;
        var disconnected = MeasureGridReview.inspect(merged, rows, raster, original, WIDTH, height);
        assertEquals(0, disconnected.omitted());
        assertFalse(disconnected.needsDetail());
    }

    @Test public void fullHeightStemIsNotAMissingBarlineWhenItsHeadJoinsTheShaft() {
        var original = ink();
        for (int y = 50; y <= 90; y++) original[y * WIDTH + 200] = 0;
        var merged = score(.36f, .1f, .375f, .625f, .9f);
        var notes = new ArrayList<>(merged.notes());
        notes.add(new ScoreNoteEvent(1, .57f, 7, 0, 1, .36f, false, 0)
                .withStemDirection(-1));
        var owned = new ScorePageInterpretation(merged.measures(), notes);
        var touching = original.clone();
        for (int y = 53; y <= 57; y++) {
            Arrays.fill(original, y * WIDTH + 204, y * WIDTH + 211, (byte) 0);
            Arrays.fill(touching, y * WIDTH + 200, y * WIDTH + 211, (byte) 0);
        }
        assertEquals(1, MeasureGridReview.inspect(owned, STAFFS, original, WIDTH, HEIGHT).omitted());
        assertEquals(1, MeasureGridReview.inspect(merged, STAFFS, touching, WIDTH, HEIGHT).omitted());
        assertFalse(MeasureGridReview.inspect(owned, STAFFS, touching, WIDTH, HEIGHT).needsDetail());
    }

    @Test public void omittedEnsembleRuleNeedsOneFiniteShaftAcrossEverySelectedStaff() {
        int height = 300;
        var rows = List.of(new PlayingTechniqueDetector.Staff(92, 132, 10, 0, 3),
                new PlayingTechniqueDetector.Staff(146, 186, 10, 1, 3),
                new PlayingTechniqueDetector.Staff(200, 240, 10, 2, 3));
        byte[] original = new byte[WIDTH * height];
        Arrays.fill(original, (byte) 255);
        for (var row : rows)
            for (int y = (int) row.top(); y <= row.bottom(); y += 10)
                Arrays.fill(original, y * WIDTH, (y + 1) * WIDTH, (byte) 0);
        for (int y = 92; y <= 240; y++)
            for (int x : new int[]{150, 200, 250}) original[y * WIDTH + x] = 0;
        var merged = ensembleScore(.1f, .375f, .625f, .9f);
        var split = ensembleScore(.1f, .375f, .5f, .625f, .9f);
        var missing = MeasureGridReview.inspect(merged, rows, original, WIDTH, height);
        var full = MeasureGridReview.inspect(split, rows, original, WIDTH, height);
        assertEquals(1, missing.omitted());
        assertEquals(.5, missing.omittedRules().get(0).x(), 1e-6);
        assertTrue(MeasureGridReview.prefers(merged, missing, split, full));
        assertFalse(full.needsDetail());

        byte[] broken = original.clone();
        for (int y = 189; y <= 191; y++) broken[y * WIDTH + 200] = (byte) 255;
        assertEquals(0, MeasureGridReview.inspect(merged, rows, original, broken, WIDTH, height).omitted());

        byte[] middleBranch = original.clone();
        for (int y = 161; y <= 163; y++)
            Arrays.fill(middleBranch, y * WIDTH + 200, y * WIDTH + 212, (byte) 0);
        assertEquals(0, MeasureGridReview.inspect(merged, rows, middleBranch, WIDTH, height).omitted());

        byte[] unregisteredMiddle = original.clone();
        for (int y = 146; y <= 186; y += 10) {
            Arrays.fill(unregisteredMiddle, y * WIDTH, (y + 1) * WIDTH, (byte) 255);
            unregisteredMiddle[y * WIDTH + 200] = 0;
        }
        assertEquals(0, MeasureGridReview.inspect(merged, rows, original, unregisteredMiddle, WIDTH, height).omitted());
    }

    private static ScorePageInterpretation ensembleScore(float... edges) {
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < edges.length - 1; bar++) {
            float left = edges[bar], right = edges[bar + 1];
            bars.add(new MeasureRegion(left, right, .3f, .82f));
            for (int staff = 0; staff < 3; staff++)
                for (int i = 0; i < 12; i++) {
                    float x = .12f + i * .064f;
                    if (x >= left && x < right)
                        notes.add(new ScoreNoteEvent(bar, (x - left) / (right - left), 4, staff, 3,
                                (112 + 54 * staff) / 300f, false, 0));
                }
        }
        return new ScorePageInterpretation(bars, notes);
    }

    private static byte[] ink() {
        byte[] raster = new byte[WIDTH * HEIGHT];
        Arrays.fill(raster, (byte) 255);
        for (int y = 50; y <= 90; y += 10) Arrays.fill(raster, y * WIDTH, (y + 1) * WIDTH, (byte) 0);
        for (int y = 50; y <= 90; y++) {
            raster[y * WIDTH + 150] = 0;
            raster[y * WIDTH + 250] = 0;
        }
        return raster;
    }

    private static ScorePageInterpretation score(float y, float... edges) {
        var measures = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < edges.length - 1; bar++) {
            float left = edges[bar], right = edges[bar + 1];
            measures.add(new MeasureRegion(left, right, .3f, .65f));
            for (int i = 0; i < 20; i++) {
                float x = .12f + i * .038f;
                if (x < left || x >= right) continue;
                notes.add(new ScoreNoteEvent(bar, (x - left) / (right - left), 2, 0, 1, y,
                        false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1));
            }
        }
        return new ScorePageInterpretation(measures, notes);
    }
}
