// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerOctaveSignsTest {
    private static final int W = 320, H = 400, X = 160, Y = 225, B = 295, S = 20;
    private final byte[] g = new byte[W * H];

    public LedgerOctaveSignsTest() {
        Arrays.fill(g, (byte) 255);
        for (int y = Y; y < B; y++) g[y*W + X + 11] = 0;
        for (int x = X-20; x <= X+20; x++) g[(B-10)*W+x] = 0;
    }

    private void draw(boolean open) {
        for (int v = -11; v <= 11; v++) for (int u = -13; u <= 13; u++)
            if ((u*u/180. + v*v/121. < 1) && (!open || Math.abs(u+v) > 6))
                g[(B+v)*W+X+u] = 0;
    }

    private void sign(int y, boolean sharp) {
        int radius = sharp ? 9 : 5;
        for (int v = -18; v <= 18; v++) for (int u = -radius; u <= radius; u++)
            if (Math.abs(u) == 5 || Math.abs(v) >= 6 && Math.abs(v) <= 11)
                g[(y+v)*W+X-36+u] = 0;
    }

    private ScorePageInterpretation page(boolean sharp) {
        var upper = new ScoreNoteEvent(0, .5f, 0, 1, 2, (float)Y/H, false, 0, sharp ? 1 : 0,
                sharp ? ScoreNoteEvent.ACCIDENTAL_SHARP : ScoreNoteEvent.ACCIDENTAL_NATURAL, sharp ? 0 : 2)
                .withClef(18).withStemDirection(1);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(upper));
    }

    private ScorePageInterpretation read(ScorePageInterpretation page) {
        return LedgerOctaveHeads.apply(page, g, W, H, List.of(
                new PlayingTechniqueDetector.Staff(40, 120, S, 0, 2),
                new PlayingTechniqueDetector.Staff(145, 225, S, 1, 2)));
    }

    @Test public void pairedSharpsAndFilledHeadKeepBeam() {
        draw(false);
        sign(Y, true);
        sign(B, true);
        var result = read(page(true));
        assertEquals(2, result.notes().size());
        var n = result.notes().get(1);
        assertEquals(-7, n.staffStep());
        assertEquals(1, n.beamCount());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, n.writtenAccidental());
        assertSame(result, read(result));
    }

    @Test public void pairedNaturalsAndHollowHeadKeepHalf() {
        draw(true);
        sign(Y, false);
        sign(B, false);
        var result = read(page(false));
        assertEquals(2, result.notes().size());
        var n = result.notes().get(1);
        assertEquals(2, n.unbeamedDurationBeats(), 0f);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_NATURAL, n.writtenAccidental());
    }

    @Test public void conflictingSignsAreNotOctaves() {
        draw(false);
        sign(Y, true);
        sign(B, false);
        var input = page(true);
        assertSame(input, read(input));
    }

    @Test public void oneSignIsNotEnough() {
        draw(true);
        sign(Y, false);
        var input = page(false);
        assertSame(input, read(input));
    }
}
