// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LowerRailTest {
    private static final int W = 180, H = 240;
    private static ScoreNoteEvent note(int x, int y, int dir, int beams) {
        return new ScoreNoteEvent(0, x / (float) W, 4, 1, 2, y / (float) H, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0, 1, 0, 0,
                30, false, 0, false, 0, 0, 1, dir, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }
    private final ScoreNoteEvent a = note(40, 168, 1, 1), b = note(84, 148, 1, 1),
            left = note(57, 100, -1, 0), right = note(75, 94, 0, 2);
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
        var notes = List.of(a,last,note(84,148,1,0));
        return SlopingBeamHeads.apply(notes, List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(new PlayingTechniqueDetector.Staff(70, 150, 20, 0, 2),
                        new PlayingTechniqueDetector.Staff(150, 230, 20, 1, 2)), g, W, H);
    }
    @Test public void restoresMissingFlagWithStrongAlias() {
        assertEquals(2, run(true, 7, 0, right).size());
    }
    @Test public void preservesUnbeamedEndWithNoShaft() {
        assertEquals(3, run(false, 7, 0, right).size());
    }
    @Test public void preservesBrokenBeam() {
        assertEquals(3, run(true, 7, 3, right).size());
    }
    @Test public void refusesDownwardStemWithMissingFlag() {
        assertEquals(3, run(true, 7, 0, note(75, 94, -1, 2)).size());
    }
    @Test public void preservesThinStroke() {
        assertEquals(3, run(true, 2, 0, right).size());
    }
    @Test public void retainsRestAfterMeter() {
        var first = new ScoreRestEvent(0,.3f,.5f,.07f,1,2,1,ScoreRestEvent.Kind.LITERAL);
        var second = new ScoreRestEvent(0,.7f,.5f,.07f,1,2,1,ScoreRestEvent.Kind.LITERAL);
        var input = new OmrScoreInterpreter.Analysis(List.of(a), List.of(), List.of(first, second), null, null);
        var header = new PairedStaffHeader.Evidence(-1,-1,0,new ScoreMeterChange(0,3,4),0,90,.2f,.4f);
        assertEquals(List.of(second), PairedStaffHeader.recover(input, header).rests());
        header = new PairedStaffHeader.Evidence(-1,-1,0,new ScoreMeterChange(0,3,4),0,90);
        assertEquals(input.rests(), PairedStaffHeader.recover(input, header).rests());
    }
}
