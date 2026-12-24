// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class InteriorTrebleClefTest {
    private static final int W = 600, H = 600;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(50, 130, 20, 0, 3),
            new PlayingTechniqueDetector.Staff(260, 340, 20, 1, 3),
            new PlayingTechniqueDetector.Staff(480, 560, 20, 2, 3));
    private final byte[] gray = new byte[W * H];
    private final byte[] labels = new byte[W * H];

    private void sign() {
        java.util.Arrays.fill(gray, (byte) 255);
        int[] centers = {53, 48, 40, 26, 31, 40, 30, 28};
        for (int y = 0; y < 140; y++) {
            int i = y / 20, j = y % 20;
            int x = centers[i] + (centers[i + 1] - centers[i]) * j / 20;
            for (int dx = -3; dx <= 3; dx++) {
                int pixel = (y + 220) * W + x + dx;
                labels[pixel] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                gray[pixel] = 0;
            }
        }
    }

    private ScorePageInterpretation source(int clef) {
        var n = new ScoreNoteEvent(0, .3f, 4, 1, 3, .5f, false, 0, 0, 2, 1).withClef(clef);
        return new ScorePageInterpretation(List.of(new MeasureRegion(.12f, 1, .02f, .98f)),
                List.of(n, n.withStaffStep(6)));
    }

    private ScorePageInterpretation read(ScorePageInterpretation score) {
        return InteriorTrebleClef.apply(score, labels, gray, W, H, STAFFS);
    }

    @Test public void confirmAnUnassignedInteriorClefAndKeepPrintedBass() {
        sign();
        var corrected = read(source(ScoreNoteEvent.CLEF_UNKNOWN));
        for (var n : corrected.notes()) assertEquals(ScoreNoteEvent.CLEF_TREBLE, n.clefBottomDiatonic());
        var bass = source(ScoreNoteEvent.CLEF_BASS);
        assertSame(bass, read(bass));
    }

    @Test public void requireBothRasterAndSemanticEvidenceAboveAndBelowTheStaff() {
        var score = source(ScoreNoteEvent.CLEF_UNKNOWN);
        sign();
        java.util.Arrays.fill(gray, 340 * W, 360 * W, (byte) 255);
        assertSame(score, read(score));
        sign();
        java.util.Arrays.fill(labels, 220 * W, 240 * W, (byte) 0);
        assertSame(score, read(score));
    }
}
