// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

public class RisingBassPhrasesTest {
    private static final int W = 500, H = 400;

    private static ScoreNoteEvent head(int x, int step, int beams) {
        return new ScoreNoteEvent(0, x / (float) W, step, 1, 2, (300 - 10 * step) / (float) H,
                false, 0, beams, 2, 0, 1, 0, 0, 18, false, 0, false, 0, 0, 1).withStemDirection(-1);
    }

    private static ScorePageInterpretation recover(ScorePageInterpretation score, byte[] raw, byte[] gray) {
        return PrintedTripletTransitionSlurs.apply(score, 1, raw, gray, new byte[W * H], W, H);
    }

    @Test public void steepBassArcKeepsOriginalOwnersAndNeedsBothPlanes() {
        var notes = List.of(head(80, 0, 2), head(110, 4, 2), head(145, 6, 2), head(180, 9, 1));
        var start = new ScoreSlurPages.Anchor(1, 2);
        var end = new ScoreSlurPages.Anchor(1, 9);
        var source = new ScoreSlurSource(List.of(), List.of(Optional.of(start),
                Optional.of(new ScoreSlurPages.Anchor(1, 4)),
                Optional.of(new ScoreSlurPages.Anchor(1, 7)), Optional.of(end)));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                notes, 1, List.of(), List.of()).withSlurSource(source);
        byte[] raw = new byte[W * H];
        Arrays.fill(raw, (byte) 232);
        for (int y = 220; y <= 300; y += 20)
            Arrays.fill(raw, y * W, (y + 1) * W, (byte) 65);
        byte[] rules = raw.clone();
        for (int x = 74; x <= 162; x++) {
            float t = (x - 74) / 88f;
            int y = Math.round(276 - 78 * t - 80 * t * (1 - t) * (1.3f - .6f * t));
            raw[y * W + x] = raw[(y + 1) * W + x] = 81;
        }
        assertSame(score, recover(score, raw, rules));
        var fixed = recover(score, raw, raw.clone());
        assertEquals(notes, fixed.notes());
        assertEquals(1, fixed.slurSource().candidates().size());
        var candidate = fixed.slurSource().candidates().get(0);
        assertEquals(start, candidate.start());
        assertEquals(end, candidate.end());
        var owners = List.of(new ScoreSlurClassification.Note(0, 0, 0, 43),
                new ScoreSlurClassification.Note(3, 3, 0, 59));
        assertEquals(List.of(candidate), ScoreSlurClassification.resolve(fixed.slurSource(), owners, Set.of()).spans());
        assertSame(fixed, recover(fixed, raw, raw.clone()));
    }
}
