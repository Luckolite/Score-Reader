// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SharedDottedHeadTest {
    private static final int W = 320, H = 360;

    private static ScoreNoteEvent note(float x, int step, int direction) {
        int flags = direction == 0 || x < .2f && direction == -1 ? 0 : 1;
        return new ScoreNoteEvent(0, x, step, 0, 2, (100 - 10f*step) / H, false,
                direction == 0 ? 1 : 0, flags, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, flags == 0 ? 1 : 0)
                .withStemDirection(direction);
    }

    private static ScorePageInterpretation phrase(boolean twoVoices) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(note(.1f, 0, -1), note(.1f, 5, 1), note(.3f, 4, 1), note(.5f, 0, 0),
                        note(.85f, 4, 1), note(.85f, 0, twoVoices ? -1 : 1)));
    }

    private static ScorePageInterpretation read(ScorePageInterpretation page, int omit) {
        var ink = new byte[W*H];
        Arrays.fill(ink, (byte) 255);
        for (int direction = -1; direction <= 1; direction += 2) {
            if (direction == omit) continue;
            for (int d = 0; d < 50; d++) ink[(100 - direction*d)*W + 160 + direction*10] = 0;
        }
        return UnisonPhraseInk.apply(page, new ScoreMeterChange(0, 3, 4), ink, W, H,
                List.of(new PlayingTechniqueDetector.Staff(20, 100, 20, 0, 2),
                        new PlayingTechniqueDetector.Staff(220, 300, 20, 1, 2)));
    }

    @Test public void sharedBeatRequiresBothStemsAndSeparateVoices() {
        var page = phrase(true);
        var result = read(page, 0);
        assertEquals(7, result.notes().size());
        assertEquals(1, result.notes().get(3).stemDirection());
        assertEquals(-1, result.notes().get(4).stemDirection());
        assertEquals(1, result.notes().get(4).augmentationDots());
        assertSame(result, read(result, 0));
        assertSame(page, read(page, -1));
        assertSame(page, read(page, 1));
        var closed = phrase(false);
        assertSame(closed, read(closed, 0));
    }
}
