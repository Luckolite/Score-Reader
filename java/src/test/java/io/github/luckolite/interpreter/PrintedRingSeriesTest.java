// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PrintedRingSeriesTest {
    private static final int W = 300, H = 220;

    private static ScorePageInterpretation read(boolean flat, boolean missing, int caption,
            boolean shaft, boolean octave) {
        byte[] gray = new byte[W * H], labels = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 3; i++) {
            int x = 65 + i * 70, y = 122 - i * 12;
            notes.add(new ScoreNoteEvent(0, (float) x / W, 10 + i * 2, 0, 1, (float) y / H, false, 0, 1)
                    .withStemDirection(-1).withOctaveShift(octave ? 1 : 0));
            for (int row = -5; row <= 5; row++) {
                int center = (row + y) * W + x;
                Arrays.fill(labels, center - 7, center + 8, OmrMeasurePostProcessor.NOTEHEAD);
                Arrays.fill(gray, center - 7, center + 8, (byte) 0);
            }
            if (shaft) for (int dy = 0; dy <= 30; dy++) gray[(y + dy) * W + x - 6] = 0;
            int center = ((flat ? 98 : y) - 36) * W + x;
            for (int dx = -7; dx <= 7; dx++) for (int dy = -7; dy <= 7; dy++) {
                int r = dx * dx + dy * dy;
                if (r >= 20 && r <= 36) gray[center + dy * W + dx] = (byte) 205;
            }
        }
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .45f, .9f)), notes);
        byte[] source = gray.clone();
        if (missing) Arrays.fill(source, W * 50, W * 71, (byte) 255);
        var word = new PlayingTechniqueDetector.Word("0", .41f, .30f, .5f, .4f);
        var exact = new PlayingTechniqueDetector.Word("0", 129f / W, 68f / H, 141f / W, 80f / H);
        var other = new PlayingTechniqueDetector.Word("0", 59f / W, 80f / H, 71f / W, 92f / H);
        var captions = switch (caption) {
            case 1 -> List.of(word);
            case 2 -> List.of(exact);
            case 3 -> List.of(exact, other);
            default -> List.<PlayingTechniqueDetector.Word>of();
        };
        return PrintedNaturalHarmonicDetector.octaveRings(page, labels, gray, source, W, H,
                List.of(new PlayingTechniqueDetector.Staff(134, 182, 12, 0, 1)), captions, 0);
    }

    @Test public void retainedCirclesLeaveOctaveAndSoundingOffsetAlone() {
        var page = read(false, false, 0, true, true);
        assertEquals(3, page.expressiveEvents().size());
        for (int i = 0; i < 3; i++) {
            assertEquals(1, page.notes().get(i).octaveShift());
            assertEquals(0, page.notes().get(i).harmonicSemitones());
            assertEquals(i, ScoreNaturalHarmonicNotation.owner(page.expressiveEvents().get(i), page.notes()));
        }
    }

    @Test public void onlyOneCoincidentZeroMayJoinAnIndependentContour() {
        assertEquals(3, read(false, false, 2, true, true).expressiveEvents().size());
        assertTrue(read(false, false, 3, true, true).expressiveEvents().isEmpty());
    }

    @Test public void missingSourceRingOrShaftAndTextOrUnshiftedRowsAbstain() {
        assertTrue(read(false, true, 0, true, true).expressiveEvents().isEmpty());
        assertTrue(read(false, false, 0, false, true).expressiveEvents().isEmpty());
        assertTrue(read(false, false, 1, true, true).expressiveEvents().isEmpty());
        assertTrue(read(true, false, 0, true, true).expressiveEvents().isEmpty());
        assertTrue(read(false, false, 0, true, false).expressiveEvents().isEmpty());
    }
}
