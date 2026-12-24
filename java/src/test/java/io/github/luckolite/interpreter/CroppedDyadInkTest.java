// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CroppedDyadInkTest {
    private static final int W = 800, H = 200;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(0, 80, 20, 0, 1));
    private final byte[] gray = new byte[W * H];

    private static ScoreNoteEvent note(int m, int x, int step, int stem, int beam, int length, int dots) {
        return new ScoreNoteEvent(m, (x - m * 400) / 400f, step, 0, 1, (80 - 10 * step) / (float) H,
                false, dots, beam, 2, length).withStemDirection(stem).withClef(ScoreNoteEvent.CLEF_TREBLE);
    }

    private ScorePageInterpretation source(int last, int highStem) {
        Arrays.fill(gray, (byte) 255);
        var row = new ArrayList<ScoreNoteEvent>();
        row.add(note(0, 160, 3, 1, 0, 2, 1));
        for (int x : new int[]{450, 510, 570}) {
            row.add(note(1, x, 3, 1, 0, 1, 0));
            row.add(note(1, x, 7, highStem, 2, 0, 0));
        }
        row.add(note(1, last, 0, -1, 0, 1, 0));
        row.add(note(1, last, 3, -1, 0, 1, 0));
        return new ScorePageInterpretation(List.of(
                new MeasureRegion(0, .5f, 0, .95f), new MeasureRegion(.5f, 1, 0, .95f)), row);
    }

    private void shaft(int x) {
        for (int y = 0; y <= 50; y++) gray[y * W + x + 12] = 0;
    }

    private ScorePageInterpretation read(ScorePageInterpretation score) {
        return CroppedDyadInk.apply(score, new ScoreMeterChange(0, 3, 4), gray, W, H, STAFFS);
    }

    @Test public void hollowHeadNeedsASlantedCounterAndSharedShaft() {
        var score = source(650, 0);
        shaft(160);
        assertSame(score, read(score));
        for (int j = -6; j <= 6; j++) {
            int center = (10 + j) * W + 160 - Math.round(j * .55f);
            Arrays.fill(gray, center - 11, center - 5, (byte) 0);
            Arrays.fill(gray, center + 6, center + 12, (byte) 0);
        }
        var result = read(score);
        assertEquals(score.notes().size() + 1, result.notes().size());
        var inserted = result.notes().get(1);
        assertEquals(7, inserted.staffStep());
        assertEquals(.05, inserted.pageY(), .001);
        assertEquals(3, ScoreNoteTiming.writtenDurationBeats(inserted), 0);
        assertEquals(0, inserted.staffIndex());
    }

    @Test public void alignEighthsOnlyWhenSpacingAndBarClosureAgree() {
        var score = source(650, 0);
        for (int x : new int[]{450,510,570}) shaft(x);
        var fixed = read(score);
        for (int i = 1; i < fixed.notes().size(); i++)
            assertEquals(i <= 4 ? .5 : 1, ScoreNoteTiming.writtenDurationBeats(fixed.notes().get(i)), 0);
        var even = source(630, 0);
        for (int x : new int[]{450,510,570}) shaft(x);
        assertSame(even, read(even));
    }

    @Test public void protectOpposingStemsAndUnconnectedHeads() {
        var opposed = source(650, -1);
        for (int x : new int[]{450,510,570}) shaft(x);
        assertSame(opposed, read(opposed));
        var broken = source(650, 0);
        shaft(450);
        shaft(570);
        assertSame(broken, read(broken));
    }
}
