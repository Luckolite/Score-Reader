// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class DottedHighClosingRestTest {
    private static final int WIDTH = 400, HEIGHT = 200;

    @Test public void raisedRestWithEarlyFootClosesDottedAnswer() {
        var found = recover(1, false, false);
        assertEquals(1, found.size());
        assertEquals(.1f, found.get(0).dottedLead().positionInMeasure(), .001f);
        assertEquals(1, found.get(0).rest().durationBeats(), 0);
        assertEquals(.42f, found.get(0).attack().positionInMeasure(), .001f);
    }

    @Test public void missingDotOrOriginalFootOrThickNeckCannotProveIt() {
        assertTrue(recover(0, false, false).isEmpty());
        assertTrue(recover(1, true, false).isEmpty());
        assertTrue(recover(1, false, true).isEmpty());
    }

    private static List<SixteenthRestDetector.RaisedClosingQuarter> recover(
            int dots, boolean eraseFoot, boolean thick) {
        byte[] gray = new byte[WIDTH * HEIGHT], labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 244);
        for (int y = 80; y <= 144; y += 16)
            Arrays.fill(gray, y * WIDTH, (y + 2) * WIDTH, (byte) 41);
        for (int i = 0; i < 46; i++) {
            int x = i < 10 ? 296 + i / 2 : i < 25 ? 290 : i < 32 && !thick ? 298 : 287;
            int size = i < 10 || i >= 25 && i < 32 && !thick ? 4 : 13;
            int start = (50 + i) * WIDTH + x;
            Arrays.fill(gray, start, start + size, (byte) 49);
            Arrays.fill(labels, start, start + size, OmrMeasurePostProcessor.STEM_OR_REST);
        }
        byte[] raw = gray.clone();
        if (eraseFoot) Arrays.fill(raw, 82 * WIDTH, 96 * WIDTH, (byte) 244);
        return SixteenthRestDetector.recoverRaisedClosingQuarterRests(List.of(),
                List.of(note(.1f, 8, dots, 1), note(.3f, 9, 0, 2), note(.42f, 7, 0, 0)),
                List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(new SixteenthRestDetector.Staff(80, 144, 16, 0, 2)),
                labels, gray, raw, WIDTH, HEIGHT);
    }

    private static ScoreNoteEvent note(float x, int step, int dots, int beams) {
        return new ScoreNoteEvent(0, x, step, 0, 2, (144f - 8 * step) / HEIGHT,
                false, dots, beams, 0, beams == 0 ? 1 : 0, 1, 0, 0, 30, false, 0, false, 0, 0, 1);
    }
}
