// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class BassUnisonTest {
    private static final int W = 480, H = 460;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(60, 140, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(240, 320, 20, 1, 2));

    private static ScorePageInterpretation phrase(boolean closingQuarter) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 6; i++) {
            float x = (60f + 72*i)/W;
            if (i == 4 && closingQuarter)
                notes.add(new ScoreNoteEvent(0, x, 0, 1, 2, 320f/H, false, 0, 0, 2, 1).withStemDirection(-1));
            notes.add(new ScoreNoteEvent(0, x, 2*i-3, 1, 2, (350f-20*i)/H, false, 0, 1, 2, 0).withStemDirection(1));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
    }

    @Test public void heldBassNeedsBothOpenHeadAndMatchingQuarter() {
        var page = phrase(true);
        var g = new byte[W*H];
        Arrays.fill(g, (byte)255);
        for (int d = 0; d <= 70; d++) {
            g[(350-d)*W+70] = 0;
            g[(350+d)*W+76] = 0;
        }
        assertSame(page, UnisonPhraseInk.apply(page, null, g, W, H, STAFFS));
        for (int y = -10; y <= 10; y++) for (int x = -12; x <= 12; x++) {
            if (x*x/144f + y*y/100f <= 1 && x*x/64f + Math.pow(y+.65*x, 2)/12 >= 1)
                g[(350+y)*W+86+x] = 0;
        }
        var result = UnisonPhraseInk.apply(page, null, g, W, H, STAFFS);
        assertEquals(8, result.notes().size());
        assertEquals(-1, result.notes().get(1).stemDirection());
        assertEquals(2, result.notes().get(1).unbeamedDurationBeats(), 0);
        assertSame(result, UnisonPhraseInk.apply(result, null, g, W, H, STAFFS));
        var incomplete = phrase(false);
        assertSame(incomplete, UnisonPhraseInk.apply(incomplete, null, g, W, H, STAFFS));
    }
}
