// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class SplitBeamHeadTest {
    private static final int W = 640, H = 300;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(50, 130, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(180, 260, 20, 1, 2));

    private static ScoreNoteEvent note(int x, int y, int step) {
        return new ScoreNoteEvent(0, x / (float) W, step, 0, 2, y / (float) H,
                false, 0, 2, 2, 0).withStemDirection(1);
    }

    private static ScorePageInterpretation page(int step, int dy, int stem) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x : new int[]{140, 200, 260}) {
            if (x == 200) {
                notes.add(note(x, 90 + dy, 3));
                notes.add(note(x, 90 - dy, step).withStemDirection(stem));
            } else notes.add(note(x, 90, 4));
            notes.add(note(x, 140, -1));
        }
        notes.add(note(340, 110, 2));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .05f, .95f)), notes);
    }

    @Test public void repeatedFillNeedsBothNeighboursAndOneSharedStem() {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int x : new int[]{140, 200, 260})
            for (int y = 78; y <= 102; y++) Arrays.fill(ink, y * W + x - 12, y * W + x + 13, (byte) 0);
        var corrected = PairedChordHeads.apply(page(5, 6, 1), ink, W, H, STAFFS);
        assertEquals(7, corrected.notes().size());
        assertEquals(4, corrected.notes().get(2).staffStep());
        for (var original : List.of(page(4, 6, 1), page(3, 6, 1), page(5, 10, 1), page(5, 6, -1)))
            assertSame(original, PairedChordHeads.apply(original, ink, W, H, STAFFS));
        Arrays.fill(ink, (byte) 255);
        var original = page(5, 6, 1);
        assertSame(original, PairedChordHeads.apply(original, ink, W, H, STAFFS));
    }
}
