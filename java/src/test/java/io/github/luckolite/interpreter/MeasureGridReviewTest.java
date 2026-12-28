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
