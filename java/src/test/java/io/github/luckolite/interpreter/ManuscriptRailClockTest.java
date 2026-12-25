// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ManuscriptRailClockTest {
    private static final int W = 960, H = 200;
    private final byte[] ink = new byte[W * H];

    private void rail(int x, int y, int span) {
        for (int j = y; j < y + 10; j++) Arrays.fill(ink, W*j+x, W*j+x+span, (byte) 0);
    }

    private ScorePageInterpretation sample(boolean doubleRail, boolean complete) {
        Arrays.fill(ink, (byte) 255);
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(0, .09f, 3, 0, 1, .5f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1));
        for (int x : new int[] {135, 315}) {
            for (int i = 0; i < 4; i++) notes.add(new ScoreNoteEvent(0, (x+i*44)/480f,
                    4, 0, 1, .5f, false, 0, i == 3 ? 1 : 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0));
            rail(x, 134, 132);
            if (doubleRail) rail(x, 154, 132);
        }
        for (int i = 0; i < 6; i++) notes.add(new ScoreNoteEvent(1, (40+i*80)/480f,
                4, 0, 1, .5f, false, 0, i == 5 ? 2 : 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0));
        if (complete) rail(520, 45, 400);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, .5f, .1f, .9f),
                new MeasureRegion(.5f, 1, .1f, .9f)), notes);
    }

    @Test public void independentShortAndLongBeamsProveThreeBeats() {
        var page = ManuscriptRailClock.apply(sample(true, true), ink, W, H);
        assertEquals(List.of(new ScoreMeterChange(0, 3, 4)), page.meterChanges());
        assertEquals(2, page.notes().get(8).beamCount());
        assertEquals(1, page.notes().get(14).beamCount());
    }

    @Test public void bothSubdivisionsRequiredAndExplicitMeterWins() {
        var page = sample(false, true);
        assertSame(page, ManuscriptRailClock.apply(page, ink, W, H));
        page = sample(true, false);
        assertSame(page, ManuscriptRailClock.apply(page, ink, W, H));
        page = sample(true, true).withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
        assertSame(page, ManuscriptRailClock.apply(page, ink, W, H));
    }
}
