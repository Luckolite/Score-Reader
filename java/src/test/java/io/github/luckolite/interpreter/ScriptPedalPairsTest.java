// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ScriptPedalPairsTest {
    private static final int W = 480, H = 360;
    private final byte[] ink = new byte[W * H];
    private final PlayingTechniqueDetector.Staff staff = new PlayingTechniqueDetector.Staff(80, 160, 20, 1, 2);
    private final PrintedPedalGlyphs.Mark word = new PrintedPedalGlyphs.Mark(1, 90, 229, 156, 273, .36f);
    private final PrintedPedalGlyphs.Mark star = new PrintedPedalGlyphs.Mark(2, 302, 232, 339, 269, .44f);

    public ScriptPedalPairsTest() {
        Arrays.fill(ink, (byte) 255);
        for (int i = 0; i < 8; i++) {
            double angle = Math.PI * (i / 4.0 + 1.0 / 24);
            int x = 320 + (int) Math.round(Math.cos(angle) * 14);
            int y = 250 + (int) Math.round(Math.sin(angle) * 14);
            for (int j = y - 1; j <= y + 1; j++) Arrays.fill(ink, j * W + x - 1, j * W + x + 2, (byte) 0);
        }
    }

    private ScoreNoteEvent note(int x, int step) {
        return new ScoreNoteEvent(0, x / (float) W, step, 1, 2, (160f - step * 10) / H,
                false, 0, 0, 2, 1, 1, 0, 0, 18, false, 0, false, 0, 0, 1).withStemDirection(1);
    }

    private PrintedPedalColumns.Located locate(boolean up, ScoreNoteEvent... notes) {
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(notes));
        var mark = up ? new PrintedPedalGlyphs.OwnedMark(star, staff, word)
                : new PrintedPedalGlyphs.OwnedMark(word, staff, star);
        return PrintedPedalColumns.locate(mark, score, ink, W, H);
    }

    @Test public void pairedCapitalIgnoresNextAttackUnderTrailingLetters() {
        var notes = new ScoreNoteEvent[]{note(110, 0), note(113, 2), note(148, 3), note(321, 5)};
        assertEquals(110f / W, locate(false, notes).hook().orElseThrow().position(), .0001f);
        assertEquals(321f / W, locate(true, notes).hook().orElseThrow().position(), .0001f);
    }

    @Test public void missingPetalsOrCompetingAttacksLeaveBothUnresolved() {
        assertTrue(locate(false, note(102, 0), note(119, 1), note(320, 2)).hook().isEmpty());
        assertTrue(locate(true, note(102, 0), note(119, 1), note(320, 2)).hook().isEmpty());
        Arrays.fill(ink, (byte) 255);
        assertTrue(locate(false, note(110, 0), note(320, 2)).hook().isEmpty());
    }
}
