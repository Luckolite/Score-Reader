// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class FortissimoColumnTest {
    private static final int W = 640, H = 410;

    private static PlayingTechniqueDetector.Word draw(byte[] paper, int x, int y) {
        for (int j = 0; j < 28; j++)
            for (int k = 0; k < 2; k++) {
                int p = (y + j) * W + x + 11 - j / 3 + 15 * k;
                if (j <= 3) Arrays.fill(paper, p, p + 9, (byte) 0);
                else if (j > 23) Arrays.fill(paper, p - 3, p + 5, (byte) 0);
                else if (j == 8 || j == 9) Arrays.fill(paper, p - 4, p + 9, (byte) 0);
                else Arrays.fill(paper, p, p + 5, (byte) 0);
            }
        return new PlayingTechniqueDetector.Word("ff", (float) x / W, (float) y / H,
                (x + 36f) / W, (y + 28f) / H);
    }

    private static ScoreDynamicsDetector.Detection read(int copies, int samples, boolean raw, boolean existing) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        var rows = new ArrayList<PlayingTechniqueDetector.Staff>();
        var notes = new ArrayList<ScoreNoteEvent>();
        var words = new ArrayList<PlayingTechniqueDetector.Word>();
        for (int i = 0; i < 4; i++) {
            rows.add(new PlayingTechniqueDetector.Staff(40 + i * 100, 80 + i * 100, 10, i, 4));
            notes.add(new ScoreNoteEvent(0, .50f, 4, i, 4, (60 + i * 100f) / H, false, 0, 0, 2, 1));
            if (i < samples) words.add(draw(gray, 81, 96 + 100 * i));
        }
        var original = gray.clone();
        for (int i = 0; i < copies; i++) {
            var box = draw(gray, 302 + i, 96 + 100 * i);
            if (existing && i == 1) words.add(box);
        }
        if (raw) original = gray.clone();
        return ScoreDynamicsDetector.detectWithEvidence(words, rows, List.of(
                new MeasureRegion(.10f, .49f, 0, 1), new MeasureRegion(.51f, .98f, 0, 1)),
                notes, gray, W, H, original);
    }

    private static long copies(ScoreDynamicsDetector.Detection result) {
        return result.changes().stream().filter(c -> c.positionInMeasure() > .85f && c.decibels() == 6).count();
    }

    @Test public void transferRequiresSameColumnAndSourceInk() {
        assertEquals(0, copies(read(2, 2, true, false)));
        assertEquals(0, copies(read(3, 1, true, false)));
        assertEquals(0, copies(read(3, 2, false, false)));
    }

    @Test public void completeCopiesKeepFloatingPositionsAndSkipAbsentRow() {
        var detected = read(3, 2, true, false);
        assertEquals(3, copies(detected));
        assertTrue(detected.changes().stream().noneMatch(c -> c.staffIndex() == 3));
        assertEquals(3, detected.events().stream().filter(e -> e.kind() == ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION
                && e.evidence().stream().anyMatch(r -> r.visualX() > .45f)).count());
    }

    @Test public void recognizedTargetIsNotRepeated() {
        assertEquals(3, copies(read(3, 2, true, true)));
    }
}
