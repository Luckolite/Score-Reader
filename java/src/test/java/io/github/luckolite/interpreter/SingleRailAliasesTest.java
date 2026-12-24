// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SingleRailAliasesTest {
    private static final int W = 180, H = 240;
    private static ScoreNoteEvent note(int x, int y, int dir, int beams) {
        return new ScoreNoteEvent(0, x / (float) W, 4, 0, 2, y / (float) H, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0, 1, 0, 0,
                30, false, 0, false, 0, 0, 1, dir, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }
    private final ScoreNoteEvent a = note(40, 168, 1, 1), b = note(84, 148, 1, 1),
            left = note(57, 100, -1, 0), right = note(85, 90, 0, 2);
    private List<ScoreNoteEvent> run(boolean shaft, int radius, int split, ScoreNoteEvent last) {
        byte[] g = new byte[W * H];
        Arrays.fill(g, (byte) 255);
        for (int x = 51; x <= 95; x++) {
            if (Math.abs(x - 73) < split) continue;
            int y = Math.round(100 - (x - 57) * .36f);
            for (int d = -radius; d <= radius; d++) g[(y + d) * W + x] = 0;
        }
        for (int y = 103; y <= 168; y++) g[y * W + 51] = 0;
        if (shaft) for (int y = 87; y <= 148; y++) g[y * W + 95] = 0;
        var notes = last == null ? List.of(a,left,b) : List.of(a,left,b,last);
        return SlopingBeamHeads.apply(notes, List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(new PlayingTechniqueDetector.Staff(70, 150, 20, 0, 2),
                        new PlayingTechniqueDetector.Staff(150, 230, 20, 1, 2)), g, W, H);
    }
    @Test public void stripsTwoFalseHeadsOnSharedRail() {
        assertEquals(List.of(a,b), run(true, 7, 0, right));
    }
    @Test public void retainsSingleCandidate() {
        assertEquals(3, run(true, 7, 0, null).size());
    }
    @Test public void rejectsMissingShaft() {
        assertEquals(4, run(false, 7, 0, right).size());
    }
    @Test public void rejectsSplitRail() {
        assertEquals(4, run(true, 7, 3, right).size());
    }
    @Test public void protectsSeparatedChordTones() {
        assertEquals(4, run(true, 7, 0, note(85, 115, 0, 0)).size());
    }
    @Test public void protectsSolidMass() {
        assertEquals(4, run(true, 17, 0, right).size());
    }
}
