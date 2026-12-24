// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class OpenThirdsTest {
    private static final int W = 320, H = 360;
    private static byte[] paper(int count, boolean shaft) {
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int i = 0; i < count; i++) {
            for (int dy = -10; dy <= 10; dy++) for (int dx = -12; dx <= 12; dx++) {
                if (dx * dx / 144f + dy * dy / 100f <= 1
                        && dx * dx / 64f + dy * dy / 36f >= 1)
                    gray[(100 + 20*i + dy)*W + 160 + dx] = 0;
            }
        }
        if (shaft) for (int y = 52; y <= 160; y++) gray[y*W + 172] = 0;
        return gray;
    }

    private static ScorePageInterpretation read(byte[] gray, int... pitches) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int pitch : pitches)
            notes.add(new ScoreNoteEvent(0, .5f, pitch, 0, 2, (100 - 10f*pitch)/H, false,
                    0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withStemDirection(1));
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, 0, 1)), notes);
        return OpenThirds.apply(page, gray, W, H,
                List.of(new PlayingTechniqueDetector.Staff(20,100,20,0,2),
                        new PlayingTechniqueDetector.Staff(220,300,20,1,2)));
    }

    @Test public void fillsOnlyMissingThirds() {
        byte[] gray = paper(4, true);
        for (var page : List.of(read(gray, 0), read(gray, 0, -4), read(gray, 0, -2, -4, -6))) {
            assertEquals(List.of(-6,-4,-2,0), page.notes().stream().map(ScoreNoteEvent::staffStep).sorted().toList());
            assertEquals(4, page.clockContextSource().noteCount());
        }
    }

    @Test public void requiresAllFourClosedCountersAndUninterruptedShaft() {
        assertEquals(1, read(paper(3, true), 0).notes().size());
        assertEquals(1, read(paper(4, false), 0).notes().size());
        assertEquals(2, read(paper(4, true), 0, -3).notes().size());
    }

    @Test public void recoverTopOnlyFromTwoLowerHeadsAndThreeCounters() {
        var page = read(paper(3, true), -2, -4);
        assertEquals(List.of(-4,-2,0), page.notes().stream().map(ScoreNoteEvent::staffStep).sorted().toList());
        assertEquals(3, page.clockContextSource().noteCount());
        assertEquals(2, read(paper(3, false), -2, -4).notes().size());
        assertEquals(2, read(paper(2, true), -2, -4).notes().size());
    }
}
