// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class InwardLedgerVoiceTest {
    private static final int W = 1200, H = 450;
    private static final List<MeasureRegion> BARS = List.of(new MeasureRegion(0,1,.05f,.95f));

    private static ScoreNoteEvent note(int x, int y, boolean wrong) {
        return new ScoreNoteEvent(0, (float)x/W, wrong ? 16 : -4, wrong ? 1 : 0, 2, (float)y/H,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1)
                .withClef(wrong ? ScoreNoteEvent.CLEF_BASS : ScoreNoteEvent.CLEF_TREBLE).withStemDirection(-1);
    }

    @Test public void requiresVisibleLedgerAndMatchingSlopeAcrossPeers() {
        var g = new byte[W*H];
        Arrays.fill(g, (byte)255);
        var a = List.of(note(200, 210, true), note(400, 206, false), note(600, 202, false), note(800, 198, false));
        assertSame(a, InwardLedgerVoice.apply(a, BARS, g, W, H));
        for (int y : new int[]{190, 210})
            for (int j = -1; j <= 1; j++) Arrays.fill(g, (y+j)*W+180, (y+j)*W+220, (byte)0);
        var b = List.of(a.get(0), a.get(1), note(600, 192, false), a.get(3));
        assertSame(b, InwardLedgerVoice.apply(b, BARS, g, W, H));
        var fixed = InwardLedgerVoice.apply(a, BARS, g, W, H);
        assertEquals(note(200, 210, false), fixed.get(0));
        assertEquals(a.subList(1, 4), fixed.subList(1, 4));
    }
}
