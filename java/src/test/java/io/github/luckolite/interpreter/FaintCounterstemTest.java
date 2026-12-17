// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class FaintCounterstemTest {
    private static final int W = 480, H = 300;
    private final byte[] labels = new byte[W * H];
    private final byte[] gray = new byte[W * H];

    private static void line(byte[] image, int x, int top, int bottom, int value) {
        for (int y = top; y <= bottom; y++) image[y * W + x] = (byte) value;
    }

    private List<ScoreNoteEvent> voices(int originalTop, int preparedTop) {
        Arrays.fill(gray, (byte) 255);
        for (int y = 100; y <= 164; y += 16)
            for (int x = 15; x < W - 15; x++) {
                labels[y * W + x] = OmrMeasurePostProcessor.STAFF;
                gray[y * W + x] = 0;
            }
        for (int x = 90; x <= 330; x++) {
            line(gray, x, 190, 197, 0);
            line(gray, x, 204, 211, 0);
        }
        for (int cx = 100; cx <= 340; cx += 80) {
            int cy = cx == 100 ? 116 : 148;
            for (int y = -7; y <= 7; y++)
                for (int x = -10; x <= 10; x++)
                    if (x * x + 2 * y * y <= 100) {
                        int at = (cy + y) * W + cx + x;
                        labels[at] = OmrMeasurePostProcessor.NOTEHEAD;
                        gray[at] = 0;
                    }
            line(gray, cx - 10, cy, 211, 0);
            line(gray, cx - 9, cy, 211, 0);
        }
        byte[] original = gray.clone();
        line(gray, 109, preparedTop, 116, 80);
        line(original, 109, originalTop, 116, 195);
        return OmrScoreInterpreter.analyze(labels, gray, W, H,
                List.of(new MeasureRegion(.02f, .98f, .04f, .96f)), original).notes();
    }

    @Test public void fadingStemRetainsBothDurations() {
        var notes = voices(60, 60);
        assertEquals(notes.toString(), 5, notes.size());
        var held = notes.stream().filter(n -> n.beamCount() == 0).findFirst().orElseThrow();
        var moving = notes.stream().filter(n -> n.beamCount() == 2
                && n.positionInMeasure() == held.positionInMeasure()).findFirst().orElseThrow();
        assertEquals(1, held.stemDirection());
        assertEquals(-1, moving.stemDirection());
        assertEquals(4, notes.stream().filter(n -> n.beamCount() == 2).count());
        assertEquals(1, notes.stream().filter(n -> n.beamCount() == 0).count());
    }

    @Test public void missingOriginalStemCannotCreateVoice() {
        assertEquals(4, voices(117, 60).size());
    }

    @Test public void unrelatedTipsCannotCreateVoice() {
        assertEquals(4, voices(78, 60).size());
    }
}
