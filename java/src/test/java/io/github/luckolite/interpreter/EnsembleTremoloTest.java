// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleTremoloTest {
    private static final int W = 260, H = 360;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(20, 76, 14, 0, 3),
            new PlayingTechniqueDetector.Staff(140, 196, 14, 1, 3),
            new PlayingTechniqueDetector.Staff(260, 316, 14, 2, 3));

    private static byte[] blurred(int contrast) {
        byte[] image = new byte[W * H];
        Arrays.fill(image, (byte) 255);
        for (int left : new int[] {25, 145}) {
            for (int y = 24; y <= 85; y++)
                for (int x : new int[] {left, left + 1, left + 50, left + 51}) image[y * W + x] = 0;
            for (int y = 66; y <= 85; y++)
                Arrays.fill(image, y * W + left, y * W + left + 52, (byte) (y == 75 || y == 76 ? contrast : 0));
        }
        return image;
    }

    private static ScorePageInterpretation sheet(boolean tied, int meter) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x : new int[] {33, 83, 153, 203}) {
            int step = (x == 33 || x == 153) ? 4 : 6;
            notes.add(new ScoreNoteEvent(0, x / (float) W, step, 0, 3, 24f / H, tied && x == 203,
                    0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withStemDirection(-1));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, meter, 4)));
    }

    @Test public void shallowGutterInBothRastersAndCompleteVoice() {
        var score = JoinedTremoloStrokes.ensemble(sheet(true, 4), blurred(110), blurred(95), W, H, STAFFS);
        assertEquals(2, score.tremoloSource().pairs().size());
        assertFalse(score.notes().get(3).tiedFromPrevious());
        try (var session = ScoreNoteTiming.beginTimingSession(score)) {
            for (int i = 0; i < 4; i++) {
                var n = score.notes().get(i);
                assertEquals(i, ScoreNoteTiming.beatInMeasure(n, score.notes(), 4), 0);
                assertEquals(1, ScoreNoteTiming.advanceDurationBeats(n), 0);
            }
        }
    }

    @Test public void solidStrokeOrIncompleteBarCannotEstablishPairs() {
        var score = sheet(false, 4);
        assertSame(score, JoinedTremoloStrokes.ensemble(score, blurred(0), blurred(110), W, H, STAFFS));
        assertSame(score, JoinedTremoloStrokes.ensemble(score, blurred(110), blurred(0), W, H, STAFFS));
        var three = sheet(false, 3);
        assertSame(three, JoinedTremoloStrokes.ensemble(three, blurred(110), blurred(110), W, H, STAFFS));
    }
}
