// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DisplacedChordValuesTest {
    private static final int W = 400, H = 400;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(80, 160, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(260, 340, 20, 1, 2));

    private static ScoreNoteEvent note(int x, int step) {
        return new ScoreNoteEvent(0, x/(float)W, step, 0, 2, (160 - 10f*step)/H, false,
                0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(1);
    }

    @Test public void genuineDotSurvivesStaggeredWholeHeads() {
        var low = note(60, 0).withBeamDotsAndStem(0, 1, 0, 4);
        var high = note(80, 1).withBeamDotsAndStem(0, 0, 0, 4);
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(low, high));
        var g = new byte[W*H];
        Arrays.fill(g, (byte)255);
        assertSame(page, OverlappingWholeSeconds.apply(page, g, W, H, STAFFS));
        for (int k = 0; k < 2; k++) for (int i = -17; i <= 17; i++) for (int j = -11; j <= 11; j++) {
            if (i*i/289f+j*j/121f <= 1 && i*i/36f+j*j/90f >= 1)
                g[(160-10*k+j)*W + 60+20*k+i] = 0;
        }
        var clean = OverlappingWholeSeconds.apply(page, g, W, H, STAFFS);
        assertEquals(0, clean.notes().get(0).augmentationDots());
        for (int y = 158; y <= 162; y++) Arrays.fill(g, y*W+107, y*W+112, (byte)0);
        assertSame(page, OverlappingWholeSeconds.apply(page, g, W, H, STAFFS));
    }

    @Test public void graceSlashInsideRepeatedThirdNeedsSolidCenter() {
        var grace = new ScoreNoteEvent(0, .5f, -2, 0, 2, 170f/H, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1)
                .withArticulations(NoteOrnament.GRACE | NoteOrnament.GRACE_SLASH);
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(note(100, -3), note(100, -1), note(200, 1), note(200, -3), grace));
        var gray = new byte[W*H];
        var labels = new byte[W*H];
        Arrays.fill(gray, (byte)255);
        Arrays.fill(labels, OmrMeasurePostProcessor.SYMBOL);
        assertSame(page, RepeatedDenseThirds.apply(page, labels, gray, W, H, STAFFS));
        for (int y = 162; y <= 178; y++) Arrays.fill(gray, y*W+192, y*W+209, (byte)0);
        var result = RepeatedDenseThirds.apply(page, labels, gray, W, H, STAFFS);
        var middle = result.notes().get(4);
        assertEquals(-1, middle.staffStep());
        assertEquals(0, middle.articulations());
        assertEquals(1, middle.unbeamedDurationBeats(), 0);
        var single = new ScorePageInterpretation(page.measures(), page.notes().subList(2, 5));
        assertSame(single, RepeatedDenseThirds.apply(single, labels, gray, W, H, STAFFS));
    }
}
