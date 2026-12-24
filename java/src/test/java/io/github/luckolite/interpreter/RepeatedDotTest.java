// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedDotTest {
    private long count(boolean both, boolean complete, boolean rule) {
        return count(both, complete, rule, -1);
    }

    private long count(boolean both, boolean complete, boolean rule, int known) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var bars = new ArrayList<MeasureRegion>();
        var staffs = List.of(new PlayingTechniqueDetector.Staff(40, 120, 20, 0, 3),
                new PlayingTechniqueDetector.Staff(180, 260, 20, 1, 3),
                new PlayingTechniqueDetector.Staff(320, 400, 20, 2, 3));
        byte[] gray = new byte[800 * 480];
        Arrays.fill(gray, (byte) 255);
        for (int m = 0; m < 2; m++) {
            bars.add(new MeasureRegion(.5f * m, .5f * (m + 1), 0, 1));
            for (int i = 0; i < 3; i++) {
                notes.add(new ScoreNoteEvent(m, new float[]{.1f, .4f, .9f}[i], 4, 0, 3,
                        80f / 480, false, m == known && i == 1 ? 1 : 0, i == 2 ? 1 : 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                        i == 2 ? 0 : 1).withStemDirection(-1));
                if (complete || i < 2) notes.add(new ScoreNoteEvent(m, .1f + i * .3f, 4, 1, 3,
                        220f / 480, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1));
            }
            if (m == 0 || both) for (int y = 66; y <= 73; y++) {
                int center = y * 800 + m * 400 + 192;
                Arrays.fill(gray, center - 4, center + (rule ? 24 : 4), (byte) 0);
            }
        }
        return DottedSlurEnding.recover(notes, bars, staffs, gray, 800, 480).stream()
                .filter(n -> n.augmentationDots() == 1).count();
    }

    @Test public void bothRepeatedMarksNeedIndependentBarClosure() {
        assertEquals(2, count(true, true, false));
        assertEquals(0, count(false, true, false));
        assertEquals(0, count(true, false, false));
        assertEquals(0, count(true, true, true));
    }

    @Test public void eitherAlreadyReadDotCanConfirmItsNeighbor() {
        for (int known = 0; known < 2; known++) {
            assertEquals(2, count(true, true, false, known));
            assertEquals(1, count(false, true, false, known));
            assertEquals(1, count(true, false, false, known));
            assertEquals(1, count(true, true, true, known));
        }
    }
}
