// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class FilledLedgerThirdTest {
    private static final int W = 480, H = 400;
    private final byte[] gray = new byte[W * H];

    public FilledLedgerThirdTest() {
        Arrays.fill(gray, (byte) 255);
        for (int y : new int[]{152, 168}) for (int v = y - 6; v <= y + 6; v++)
            Arrays.fill(gray, W*v + 111, W*v + 130, (byte) 0);
        Arrays.fill(gray, W*160 + 106, W*160 + 135, (byte) 0);
    }

    private ScoreNoteEvent note(int x, int step) {
        return new ScoreNoteEvent(0, x/(float)W, step, 0, 2, (144 - 8 * (step == -2 ? -1 : step))/(float)H,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, step == -2 ? 2 : 1)
                .withStemDirection(1).withClef(30);
    }

    private ScorePageInterpretation page(int repeat) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(
                note(120, 5), note(120, -3), note(120, -2), note(190, -3), note(190, repeat), note(190, 4)));
    }

    private ScorePageInterpretation read(ScorePageInterpretation s) {
        return OpenThirds.apply(s, gray, W, H, List.of(
                new PlayingTechniqueDetector.Staff(80, 144, 16, 0, 2),
                new PlayingTechniqueDetector.Staff(260, 324, 16, 1, 2)));
    }

    @Test public void ledgerBetweenHeadsRestoresPitchAndDuration() {
        var result = read(page(-1));
        assertEquals(6, result.notes().size());
        var n = result.notes().get(2);
        assertEquals(-1, n.staffStep());
        assertEquals(1, n.unbeamedDurationBeats(), 0f);
        assertSame(result, read(result));
    }

    @Test public void hollowCenterRetained() {
        for (int y = 148; y <= 156; y++) Arrays.fill(gray, y*W + 115, y*W + 126, (byte) 255);
        var input = page(-1);
        assertSame(input, read(input));
    }

    @Test public void absentRuleDoesNotMovePitch() {
        Arrays.fill(gray, W*160, W*161, (byte) 255);
        var input = page(-1);
        assertSame(input, read(input));
    }

    @Test public void otherVoicingDoesNotConfirm() {
        var input = page(1);
        assertSame(input, read(input));
    }
}
