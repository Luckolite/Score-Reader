// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class WholeStackGapsTest {
    private static final int W = 1200, H = 500;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(80, 160, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(300, 380, 20, 1, 2));

    private static ScorePageInterpretation score(boolean header, boolean rest) {
        var notes = new ArrayList<ScoreNoteEvent>();
        if (header) notes.add(new ScoreNoteEvent(0, .2f, 4, 0, 2, .24f, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withClef(ScoreNoteEvent.CLEF_TREBLE));
        for (int m = 0; m < 2; m++) for (int step : new int[]{1, 4, 8})
            notes.add(new ScoreNoteEvent(m, .5f, step, 0, 2, (160 - step * 10f)/H, false, 0, 0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 4).withClef(ScoreNoteEvent.CLEF_TREBLE));
        return new ScorePageInterpretation(
                List.of(new MeasureRegion(.05f, .45f, .1f, .9f), new MeasureRegion(.46f, .94f, .1f, .9f)),
                notes, 1, List.of(), List.of(), List.of(),
                rest ? List.of(new ScoreRestEvent(0, .5f, .36f, .03f, 0, 2, .5)) : List.of());
    }

    private static byte[] ink() {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int x : new int[]{300, 840})
            for (int y : new int[]{80, 100, 120, 150})
                for (int i = -17; i <= 17; i++) for (int j = -9; j <= 9; j++)
                    if (i*i + 3*j*j < 280 && (Math.abs(i - .4*j) >= 5 || Math.abs(j) > 7))
                        ink[(y + j)*W + x + i] = 0;
        return ink;
    }

    private static ScorePageInterpretation apply(ScorePageInterpretation s, byte[] ink) {
        return WholeStackGaps.apply(s, ink, W, H, STAFFS);
    }

    @Test public void bothPrintsRequireAnOpenCenter() {
        var s = score(false, false);
        var g = ink();
        var fixed = apply(s, g);
        assertEquals(8, fixed.notes().size());
        assertEquals(8, fixed.clockContextSource().noteCount());
        assertEquals(2, fixed.notes().stream().filter(n -> n.staffStep() == 6).count());
        assertSame(fixed, apply(fixed, g));
        for (int y = 90; y <= 110; y++) Arrays.fill(g, y*W + 820, y*W + 860, (byte) 0);
        assertSame(s, apply(s, g));
    }

    @Test public void preserveRealRestAndUnconfirmedHeader() {
        var rest = score(false, true);
        var header = score(true, false);
        assertSame(rest, apply(rest, ink()));
        assertSame(header, apply(header, ink()));
    }

    @Test public void pairedHeaderAndRepeatedAccentsRequireSeparateConfirmation() {
        var s = score(true, true);
        var g = ink();
        for (int y : new int[]{120, 340}) {
            for (int dy = -16; dy <= 16; dy++) for (int dx = -14; dx <= 14; dx++)
                if (dx < -6 || (dx > 4 && dy < 0)) g[(y+dy)*W + 163 + dx] = 0;
        }
        assertSame(s, apply(s, g));
        for (int x : new int[]{300, 840}) for (int dy = 0; dy < 18; dy++)
            for (int dx = -10; dx <= 10; dx++)
                if (Math.abs(Math.abs(dx) - 8 + dy * .5) < 2) g[(180+dy)*W+x+dx] = 0;
        var fixed = apply(s, g);
        assertEquals(8, fixed.notes().size());
        assertTrue(fixed.rests().isEmpty());
        assertEquals(0, fixed.clockContextSource().restCount());
    }
}
