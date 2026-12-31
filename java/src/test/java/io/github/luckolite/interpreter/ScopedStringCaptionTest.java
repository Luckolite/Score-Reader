// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ScopedStringCaptionTest {
    private static List<ScoreExpressiveEvent> recognize(String label, float left, int y, boolean visible) {
        var staff = new PlayingTechniqueDetector.Staff(160, 200, 10, 0, 1);
        var note = new ScoreNoteEvent(0, .25f, 6, 0, 1, 170f / 360, false,
                0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0, 0, 30);
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .3f, .68f)),
                List.of(note), 1, List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        var caption = new PlayingTechniqueDetector.Word(label, left, y / 360f, left + .45f, (y + 25) / 360f);
        byte[] gray = new byte[400 * 360];
        Arrays.fill(gray, (byte) 255);
        for (int row = 160; row <= 200; row += 10) Arrays.fill(gray, row * 400, row * 400 + 400, (byte) 0);
        if (visible)
            for (int row = y + 4; row < y + 10; row++)
                Arrays.fill(gray, row * 400 + (int) (left * 400), row * 400 + (int) (left * 400) + 154, (byte) 0);
        return ScoreExpressionDetector.apply(page, List.of(caption), List.of(staff), gray, 400, 360)
                .expressiveEvents();
    }

    @Test public void passQualifierRemainsPartOfTheLocalInstruction() {
        String text = "Second time sul tasto";
        var marks = recognize(text, .25f, 210, true);
        assertEquals(1, marks.size());
        assertTrue(ExpressiveDirectionText.ownsStringCaption(marks.get(0)));
        assertEquals("staff-text-below", marks.get(0).qualifierText());
        assertEquals(text, marks.get(0).evidence().get(0).printedText());
        assertEquals(-1, PlayingTechniqueDetector.technique(text));
    }

    @Test public void unsupportedProseBlankInkAndDisplacedLabelsAreRejected() {
        String text = "1st time sul ponticello";
        assertTrue(recognize("not " + text, .25f, 210, true).isEmpty());
        assertTrue(recognize(text, .25f, 210, false).isEmpty());
        assertTrue(recognize(text, .45f, 210, true).isEmpty());
        assertTrue(recognize(text, .25f, 170, true).isEmpty());
    }
}
