// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PianoColumnTest {
    private static final int W = 640, H = 440;

    private static PlayingTechniqueDetector.Word sign(byte[] gray, int x, int y) {
        for (int j = 0; j < 22; j++)
            for (int i = 0; i < 18; i++)
                if (i < 4 || j < 14 && (j < 4 || j >= 10 || i >= 14))
                    gray[(y + j) * W + x + i] = 0;
        return new PlayingTechniqueDetector.Word("p", (float) x / W, (float) y / H,
                (x + 18f) / W, (y + 22f) / H);
    }

    private static ScoreDynamicsDetector.Detection detect(int copies, int firstOwner, boolean raw,
            boolean openingAttack, boolean alreadyPrinted) {
        var rows = new ArrayList<PlayingTechniqueDetector.Staff>();
        var notes = new ArrayList<ScoreNoteEvent>();
        var words = new ArrayList<PlayingTechniqueDetector.Word>();
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        if (openingAttack)
            notes.add(new ScoreNoteEvent(0, 150 / 320f, 4, 2, 4, 260f / H, false, 0, 0, 2, 1));
        words.add(sign(gray, 438, 196));
        byte[] original = gray.clone();
        sign(gray, 133, 296);
        for (int i = 0; i < 4; i++) {
            rows.add(new PlayingTechniqueDetector.Staff(40 + i * 100, 80 + i * 100, 10, i, 4));
            if (i >= firstOwner)
                notes.add(new ScoreNoteEvent(1, 135 / 320f, 4, i, 4,
                        (60 + i * 100f) / H, false, 0, 0, 2, 1));
            if (i < copies) {
                var word = sign(gray, 438, 96 + i * 100);
                if (alreadyPrinted && i == 2) words.add(word);
            }
        }
        if (raw) original = gray.clone();
        return ScoreDynamicsDetector.detectWithEvidence(words, rows,
                List.of(new MeasureRegion(0, .5f, 0, 1), new MeasureRegion(.5f, 1, 0, 1)),
                notes, gray, W, H, original);
    }

    private static long count(ScoreDynamicsDetector.Detection result) {
        return result.changes().stream().filter(c -> c.decibels() == -8 && c.direction() == 0).count();
    }

    @Test public void separateEarlierSignNeedsItsOwnAttack() {
        assertEquals(5, count(detect(4, 0, true, true, false)));
        assertEquals(4, count(detect(4, 0, true, false, false)));
        assertEquals(5, count(detect(4, 0, true, true, true)));
    }

    @Test public void noPropagationFromTwoRowsOrUnbackedInk() {
        assertEquals(1, count(detect(2, 0, true, true, false)));
        assertEquals(1, count(detect(4, 0, false, true, false)));
        assertEquals(1, count(detect(3, 1, true, true, false)));
    }

    @Test public void missingAttackStaysUnresolvedOnlyAfterThreeProvedCopies() {
        var result = detect(4, 1, true, false, false);
        assertEquals(4, count(result));
        assertEquals(1, result.events().stream().filter(e -> e.staffIndex() == 0
                && e.kind() == ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION).count());
    }
}
