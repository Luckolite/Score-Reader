// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class HangingTextRestTest {
    private static final int W = 480, H = 520;
    private final byte[] gray = new byte[W*H], labels = new byte[W*H];

    public HangingTextRestTest() {
        Arrays.fill(gray, (byte)255);
        for (int v = 30; v <= 56; v++) Arrays.fill(labels, v*W + 134, v*W + 223, OmrMeasurePostProcessor.SYMBOL);
        Arrays.fill(gray, 96*W, 97*W, (byte)0);
        for (int v = 97; v <= 104; v++) Arrays.fill(gray, v*W + 290, v*W + 311, (byte)0);
    }

    private ScorePageInterpretation read() {
        var mark = new ScoreNoteEvent(0, 180f/W, 9, 0, 3, 72f/H, false, 0, 0, 2, 1);
        var rest = ScoreRestEvent.fullMeasure(0, 300f/W, 264f/H, 8f/H, 1, 3);
        var p = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(mark))
                .withRests(List.of(rest));
        return UnsupportedStaffMarks.apply(p, labels, gray, W, H, List.of(
                new PlayingTechniqueDetector.Staff(80, 144, 16, 0, 3),
                new PlayingTechniqueDetector.Staff(240, 304, 16, 1, 3),
                new PlayingTechniqueDetector.Staff(400, 464, 16, 2, 3)));
    }

    @Test public void textFragmentAboveSilentPart() {
        var result = read();
        assertTrue(result.notes().isEmpty());
        assertEquals(2, result.rests().size());
        assertTrue(result.rests().get(1).isFullMeasure());
        assertEquals(0, result.rests().get(1).staffIndex());
        assertEquals(2, result.clockContextSource().restCount());
    }

    @Test public void completeHeadUnderTextStays() {
        for (int y = 65; y < 79; y++) Arrays.fill(labels, y*W + 172, y*W + 188, OmrMeasurePostProcessor.NOTEHEAD);
        assertEquals(1, read().notes().size());
    }

    @Test public void textAloneDoesNotSilence() {
        Arrays.fill(gray, (byte)255);
        assertEquals(1, read().notes().size());
    }

    @Test public void isolatedMarkWithoutTextStays() {
        Arrays.fill(labels, (byte)0);
        assertEquals(1, read().notes().size());
    }
}
