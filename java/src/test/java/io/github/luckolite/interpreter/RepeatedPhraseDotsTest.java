// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedPhraseDotsTest {
    private static ScorePageInterpretation page(int beats, boolean alter, boolean chord) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < 2; m++) {
            for (int j = 0; j < 4; j++) {
                int step = j + 2 * m + (alter && m == 1 && j == 2 ? 2 : 0);
                float x = chord && j == 3 ? .52f : .1f + .2f * j;
                notes.add(new ScoreNoteEvent(m, x, step, 0, 1, .5f, false, m == 0 && j == 1 ? 1 : 0,
                        0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(1));
            }
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .46f, .05f, .94f),
                new MeasureRegion(.48f, .84f, .05f, .94f)), notes, 1, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, beats, 4)), List.of());
    }

    @Test public void transposedCopyResolvesOnlyAnOverfullBar() {
        var p = page(4, false, false);
        var q = RepeatedPhraseDots.apply(p);
        assertEquals(p.notes().get(1).withoutAugmentationDots(), q.notes().get(1));
        assertEquals(p.notes().subList(2, 8), q.notes().subList(2, 8));
        assertSame(q, RepeatedPhraseDots.apply(q));
    }

    @Test public void retainAmbiguousDots() {
        for (var p : List.of(page(5, false, false), page(4, true, false), page(4, false, true)))
            assertSame(p, RepeatedPhraseDots.apply(p));
    }
}
