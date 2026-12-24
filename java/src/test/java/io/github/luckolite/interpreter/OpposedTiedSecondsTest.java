// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class OpposedTiedSecondsTest {
    private static final int W = 640, H = 400;
    private final byte[] gray = new byte[W*H], labels = new byte[W*H];

    public OpposedTiedSecondsTest() {
        Arrays.fill(gray, (byte) 255);
        for (int sign : new int[]{-1, 1}) {
            for (int i = 4; i <= 16; i++) for (int j = 1; j <= 8; j++) {
                int pixel = (250 + j*sign) * W + 320 + i*sign;
                gray[pixel] = 0;
                labels[pixel] = OmrMeasurePostProcessor.NOTEHEAD;
            }
        }
        for (int y = 205; y < 311; y++) gray[y*W+320] = 0;
        for (int y = 300; y < 311; y++) Arrays.fill(gray, y*W+320, y*W+385, (byte) 0);
        for (int x = 120; x < 320; x++) {
            int bottom = 292 - (x-220)*(x-220)/440;
            for (int y = bottom-4; y <= bottom; y++) gray[y*W+x] = 0;
        }
    }

    private ScoreNoteEvent note(int x, int y, int step, int stem, int flags) {
        return new ScoreNoteEvent(0, x/(float)W, step, 1, 2, y/(float)H, false, 0, flags,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, flags == 1 ? 0 : 2).withStemDirection(stem).withClef(30);
    }

    private ScorePageInterpretation page() {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(
                note(120, 254, 2, -1, 0), note(120, 246, 3, 1, 0),
                note(320, 250, 3, 0, 1).withIncomingTie(ScoreNoteEvent.ACCIDENTAL_FROM_KEY),
                note(384, 262, 1, -1, 1)));
    }

    private ScorePageInterpretation read(ScorePageInterpretation s) {
        return OpposedTiedSeconds.apply(s, labels, gray, W, H, List.of(
                new PlayingTechniqueDetector.Staff(74, 138, 16, 0, 2),
                new PlayingTechniqueDetector.Staff(206, 270, 16, 1, 2)));
    }

    @Test public void onlyTheLowerVoiceSharesTheEighthBeam() {
        var result = read(page());
        assertEquals(5, result.notes().size());
        var upper = result.notes().get(2);
        var lower = result.notes().get(3);
        assertEquals(3, upper.staffStep());
        assertEquals(2, lower.staffStep());
        assertTrue(upper.tiedFromPrevious() && lower.tiedFromPrevious());
        assertEquals(1, ScoreNoteTiming.writtenDurationBeats(upper), 0);
        assertEquals(.5, ScoreNoteTiming.writtenDurationBeats(lower), 0);
        assertSame(result, read(result));
    }

    @Test public void noInsertionIfTheLowerTieIsAbsent() {
        var page = page();
        for (int y = 270; y < 300; y++) Arrays.fill(gray, y*W+120, y*W+320, (byte) 255);
        assertSame(page, read(page));
    }

    @Test public void requireTwoHeadsAndAnIndependentUpperStem() {
        var page = page();
        for (int y = 200; y < 214; y++) Arrays.fill(gray, y*W+320, y*W+385, (byte) 0);
        assertSame(page, read(page));
        for (int y = 200; y < 214; y++) Arrays.fill(gray, y*W+321, y*W+385, (byte) 255);
        for (int y = 250; y < 270; y++) Arrays.fill(labels, y*W, (y+1)*W, (byte) 0);
        assertSame(page, read(page));
    }
}
