// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class SecondEndingAliasTest {
    private static final int W = 320, H = 220;
    private static final List<PlayingTechniqueDetector.Staff> STAVES =
            List.of(new PlayingTechniqueDetector.Staff(100, 164, 16, 0, 1));
    private static final ScoreNoteEvent ALIAS = new ScoreNoteEvent(1, .17f, 11, 0, 1,
            76f / H, false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
    private static final ScoreNoteEvent REAL = new ScoreNoteEvent(1, .3f, 3, 0, 1,
            140f / H, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1);

    private static byte[] image(int paper) {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) paper);
        for (int y = 100; y <= 164; y++) {
            Arrays.fill(ink, y * W + 100, y * W + 104, (byte) 10);
            Arrays.fill(ink, y * W + 111, y * W + 121, (byte) 10);
        }
        for (int y : new int[]{124, 140}) {
            for (int i = y - 3; i <= y + 3; i++)
                Arrays.fill(ink, i * W + 86, i * W + 93, (byte) 10);
        }
        for (int y = 42; y <= 44; y++) {
            Arrays.fill(ink, y * W + 12, y * W + 104, (byte) 10);
            Arrays.fill(ink, y * W + 116, y * W + 300, (byte) 10);
        }
        for (int y = 42; y <= 66; y++) {
            Arrays.fill(ink, y * W + 100, y * W + 104, (byte) 10);
            Arrays.fill(ink, y * W + 116, y * W + 120, (byte) 10);
        }
        String[] digit = {"  ####  ", " ###### ", "##    ##", "##    ##", "      ##", "     ###",
                "    ### ", "   ###  ", "  ###   ", " ###    ", "########", "########"};
        for (int row = 0; row < digit.length; row++)
            for (int col = 0; col < digit[row].length(); col++)
                if (digit[row].charAt(col) == '#')
                    for (int y = 64 + row * 2; y < 66 + row * 2; y++)
                        Arrays.fill(ink, y * W + 142 + col * 2, y * W + 144 + col * 2, (byte) 10);
        for (int y = 83; y < 88; y++) Arrays.fill(ink, y * W + 161, y * W + 166, (byte) 10);
        return ink;
    }

    private static List<ScoreNoteEvent> retain(ScoreNoteEvent alias, byte[] gray, byte[] source) {
        var page = new ScorePageInterpretation(
                List.of(new MeasureRegion(0, 100f/W, 0, 1), new MeasureRegion(116f/W, .99f, 0, 1)),
                List.of(alias, REAL), 0, List.of(), List.of(), List.of(), List.of());
        return RepeatBarlineNoteAliases.remove(page, STAVES, gray, source, W, H).notes();
    }

    @Test public void keepNotesUnlessSignAndPunctuationSurvive() {
        assertEquals(List.of(REAL), retain(ALIAS, image(255), image(143)));
        byte[] noDot = image(143), noRoof = image(255);
        for (int y = 83; y < 88; y++) Arrays.fill(noDot, y * W + 161, y * W + 166, (byte) 143);
        Arrays.fill(noRoof, 42 * W, 48 * W, (byte) 255);
        assertEquals(2, retain(ALIAS, image(255), noDot).size());
        assertEquals(2, retain(ALIAS, noRoof, image(143)).size());
        assertEquals(2, retain(ALIAS.withBeamAndStem(1, 1), image(255), image(143)).size());
    }
}
