// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SharedShaftThirdTest {
    private static final int W = 320, H = 520;
    private static final List<PlayingTechniqueDetector.Staff> LINES = List.of(
            new PlayingTechniqueDetector.Staff(40, 120, 20, 0, 3),
            new PlayingTechniqueDetector.Staff(200, 280, 20, 1, 3),
            new PlayingTechniqueDetector.Staff(440, 520, 20, 2, 3));

    private static ScoreNoteEvent note(int staff, int step, int direction) {
        return new ScoreNoteEvent(0, .5f, step, staff, 3, (LINES.get(staff).bottom()-10*step)/H,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1)
                .withClef(staff == 2 ? ScoreNoteEvent.CLEF_UNKNOWN : ScoreNoteEvent.CLEF_TREBLE)
                .withStemDirection(direction);
    }

    @Test public void crossingPreservesPitchAndPositionForBothStems() {
        for (int sign : new int[]{-1, 1}) {
            var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                    List.of(note(1, 0, sign), note(1, -2, sign), note(2, 7, sign), note(2, 5, sign)));
            var g = new byte[W*H];
            Arrays.fill(g, (byte)255);
            int x = 160 + sign*11;
            for (int y = 300; y <= 450; y++) g[y*W+x] = 0;
            var read = EnsembleLedgerInk.apply(page, g, W, H, LINES);
            for (int i = 2; i <= 3; i++) {
                var n = read.notes().get(i);
                assertEquals(1, n.staffIndex());
                assertEquals(ScoreNoteEvent.CLEF_BASS + page.notes().get(i).staffStep(),
                        n.clefBottomDiatonic()+n.staffStep());
                assertEquals(page.notes().get(i).pageY(), n.pageY(), 0);
            }
            assertSame(read, EnsembleLedgerInk.apply(read, g, W, H, LINES));
            for (int y = 350; y <= 378; y++) g[y*W+x] = (byte)255;
            assertSame(page, EnsembleLedgerInk.apply(page, g, W, H, LINES));
            for (int y = 300; y <= 450; y++) Arrays.fill(g, y*W+x-6, y*W+x+7, (byte)0);
            assertSame(page, EnsembleLedgerInk.apply(page, g, W, H, LINES));
        }
    }
}
