// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ManuscriptSimilesTest {
    private static final int W = 1280, H = 200;
    private final byte[] ink = new byte[W*H];

    private void rect(int x, int y, int w, int h) {
        for (int i = y; i < y + h; i++) Arrays.fill(ink, i*W+x, i*W+x+w, (byte)0);
    }

    private ScorePageInterpretation sample(boolean dots, boolean extra) {
        Arrays.fill(ink, (byte)255);
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < 4; m++) {
            int x = m*320;
            bars.add(new MeasureRegion(x/(float)W, (x+320)/(float)W, .1f, .9f));
            if (m % 2 != 0) {
                for (int i = -18; i <= 18; i++) rect(x+160-Math.round(1.5f*i), 100+i, 4, 1);
                if (dots || m == 1) {
                    rect(x+141, 87, 8, 5);
                    rect(x+172, 109, 8, 5);
                }
            } else {
                for (int i = 0; i < 40; i++) rect(x+64+i, 91+Math.abs(i%20-10), 1, 4);
                for (int dx : new int[] {160, 240}) {
                    rect(x+dx, 80, 3, 70);
                    rect(x+dx-6, 75, 14, 11);
                    rect(x+dx-6, 115, 14, 11);
                    notes.add(new ScoreNoteEvent(m, dx/320f, 6, 0, 1, .4f, false, 0, 0,
                            ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(-1));
                }
                if (extra) notes.add(new ScoreNoteEvent(m, .9f, 5, 0, 1, .45f, false, 0, 0,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(1));
            }
        }
        return new ScorePageInterpretation(bars, notes);
    }

    @Test public void twoIndependentSlashesAndRepeatedWrittenChords() {
        var result = PrintedMeasureRepeatGlyphs.apply(sample(true, false), ink, W, H, 0);
        assertEquals(8, result.notes().size());
        assertEquals(2, result.rests().size());
        assertEquals(2, result.playbackDirections().size());
        assertEquals(List.of(new ScoreMeterChange(0, 3, 4)), result.meterChanges());
    }

    @Test public void missingSpotsAdditionalAttackOrExplicitMeterVetoReconstruction() {
        assertNull(ManuscriptSimiles.read(sample(false, false), ink, W, H));
        assertNull(ManuscriptSimiles.read(sample(true, true), ink, W, H));
        var s = sample(true, false).withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
        assertNull(ManuscriptSimiles.read(s, ink, W, H));
    }
}
