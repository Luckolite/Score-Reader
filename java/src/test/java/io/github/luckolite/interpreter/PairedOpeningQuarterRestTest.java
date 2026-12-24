// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class PairedOpeningQuarterRestTest {
    private static final int WIDTH = 560, HEIGHT = 400, GAP = 20;
    private static final int UPPER_MIDDLE = 110, LOWER_MIDDLE = 210, COLUMN_X = 406;

    private static ScoreNoteEvent note(float position, int staff) {
        return new ScoreNoteEvent(0, position, 2, staff, 2, .4f, false, 0, 0, 0, 1);
    }

    private static void restInk(byte[] gray, int centerY, int levels, byte shade) {
        int[][] segments = {{-4, -24, 5, -14}, {5, -14, -6, 0},
                {-6, 0, 6, 10}, {6, 10, -5, 15}, {-5, 15, -1, 24}};
        for (int i = 0; i < levels; i++) {
            int[] s = segments[i];
            for (int dy = s[1]; dy <= s[3]; dy++) {
                int dx = s[0] + Math.round((s[2] - s[0]) * (dy - s[1]) / (float) (s[3] - s[1]));
                int center = (centerY + dy) * WIDTH + COLUMN_X + dx;
                Arrays.fill(gray, center - 2, center + 3, shade);
            }
        }
    }

    private static List<?> recover(int upperLevels, float upperThird) throws Exception {
        return recover(upperLevels, upperThird, 0, 3, false);
    }

    private static List<?> recover(int upperLevels, float upperThird, int offset, int dy, boolean occupied)
            throws Exception {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 245);
        for (int middle : new int[] {UPPER_MIDDLE, LOWER_MIDDLE}) {
            for (int line = -2; line <= 2; line++) {
                int start = (middle + line * GAP) * WIDTH;
                Arrays.fill(gray, start + 100, start + 480, (byte) 140);
            }
        }
        restInk(gray, LOWER_MIDDLE, 5, (byte) 48);
        restInk(gray, UPPER_MIDDLE + dy, upperLevels, (byte) 91);
        if (offset != 0) {
            for (int y = UPPER_MIDDLE - 35; y <= UPPER_MIDDLE + 35; y++) {
                int begin = y * WIDTH + COLUMN_X - 30;
                System.arraycopy(gray, begin, gray, begin + offset, 60);
            }
        }
        var staffs = List.of(
                new SixteenthRestDetector.Staff(70, 150, GAP, 0, 2),
                new SixteenthRestDetector.Staff(170, 250, GAP, 1, 2));
        var notes = List.of(note(.35f, 0), note(.525f, 0), note(upperThird, 0), note(.7f, 1));
        var rests = List.of(
                new ScoreRestEvent(0, .35f, .525f, .12f, 1, 2, 1),
                new ScoreRestEvent(0, .525f, .525f, .12f, 1, 2, 1),
                new ScoreRestEvent(0, .875f, .525f, .12f, 1, 2, 1));
        if (occupied) {
            rests = new java.util.ArrayList<>(rests);
            rests.add(new ScoreRestEvent(0, .875f, .275f, .12f, 0, 2, 1));
        }
        var method = OmrScoreInterpreter.class.getDeclaredMethod(
                "recoverPairedOpeningQuarterRest", byte[].class, int.class, int.class,
                List.class, List.class, List.class, List.class);
        method.setAccessible(true);
        return (List<?>) method.invoke(null, gray, WIDTH, HEIGHT,
                List.of(new MeasureRegion(.2f, .8f, .1f, .68f)), staffs, notes, rests);
    }

    @Test public void recoversPrintedUpperQuarterRestFromAlignedLowerCopy() throws Exception {
        var rests = recover(5, .7f);
        assertEquals(4, rests.size());
        var upper = (ScoreRestEvent) rests.get(2);
        assertEquals(0, upper.staffIndex());
        assertEquals(1, upper.durationBeats(), 0);
        assertEquals(.875, upper.positionInMeasure(), .008);
        assertTrue(upper.pageY() < .3f);
    }

    @Test public void rejectsBlankUpperColumnAndIncompleteContour() throws Exception {
        assertEquals(3, recover(0, .7f).size());
        assertEquals(3, recover(3, .7f).size());
    }

    @Test public void rejectsContourWithoutMatchingRhythmicColumns() throws Exception {
        assertEquals(3, recover(5, .64f).size());
    }

    @Test public void toleratesOffsetButRequiresTheVacantColumn() throws Exception {
        assertEquals(4, recover(5, .7f, -4, -4, false).size());
        assertEquals(4, recover(5, .7f, 5, 4, false).size());
        assertEquals(3, recover(5, .7f, 16, 0, false).size());
        assertEquals(4, recover(5, .7f, 0, 0, true).size());
    }
}
