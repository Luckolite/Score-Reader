// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class PrintedStaffLabelEvidenceTest {
    private static PlayingTechniqueDetector.Word word(String text, int y) {
        return new PlayingTechniqueDetector.Word(text, .03f, (y - 10) / 1000f, .2f, (y + 10) / 1000f);
    }

    private static void caption(String expected, PlayingTechniqueDetector.Word... candidates) {
        var words = new ArrayList<>(List.of(candidates));
        words.add(word("Violin I", 250));
        words.add(word("Cello", 550));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(226, 274, 12, 0, 3),
                new PlayingTechniqueDetector.Staff(376, 424, 12, 1, 3),
                new PlayingTechniqueDetector.Staff(526, 574, 12, 2, 3));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(.27f, .95f, .1f, .8f)), List.of());
        for (int pass = 0; pass < 2; pass++) {
            var events = PrintedStaffLabels.capture(score, words, staffs, 1000, 1000);
            Map<Integer, String> names = PrintedStaffLabels.openingNames(score.withExpressiveEvents(events));
            assertEquals("Violin I", names.get(0));
            assertEquals(expected, names.get(1));
            assertEquals("Cello", names.get(2));
            Collections.reverse(words);
        }
    }

    @Test public void oneBoxRemainsOneObservationAndTwoLinesKeepTheirOrder() {
        var first = word("Flute /", 386);
        var last = word("Oboe", 414);
        caption("Viola", word("Viola", 400), word(" Viola ", 400), word("Viola", 400));
        caption("Flute / Oboe", first, last, first, last);
        caption("Flute / Oboe", word("Flute / Oboe", 400));
        caption("Flute / Oboe", word("Flute /", 392), word("Oboe", 408));
    }

    @Test public void overlappingOrIncompleteEvidenceCannotCreateACombinedName() {
        var first = word("Flute /", 386);
        caption(null, first, word("Oboe", 386));
        caption(null, first, word("Oboe", 389));
        caption(null, first, word("Oboe /", 414));
        caption(null, first);
        caption(null, first, first);
        caption(null, word("Viola", 400), word("Viola", 401));
        caption(null, word("Viola", 400), word("Violin II", 400));
    }
}
