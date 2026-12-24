// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SplitDyadHeadsTest {
    private final byte[] labels = new byte[400 * 320];
    private final byte[] ink = new byte[labels.length];

    private static ScoreNoteEvent head(int x, int y, int step) {
        return new ScoreNoteEvent(0, x / 400f, step, 0, 2, y / 320f, false, 0, 2,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1).withClef(30);
    }

    private List<ScoreNoteEvent> pattern(int g, int dy) {
        var result = new ArrayList<ScoreNoteEvent>();
        for (int x : new int[]{200 - 5*g/2, 200, 200 + 5*g/2}) {
            if (x == 200) {
                result.add(head(x, 80 - dy, 5));
                result.add(head(x, 80 + dy, 3));
            } else result.add(head(x, 80, 4));
            result.add(head(x, 80 + 2*g, 0));
        }
        return result;
    }

    private List<ScoreNoteEvent> apply(int g, List<ScoreNoteEvent> notes) {
        return SplitDyadHeads.apply(notes, List.of(new MeasureRegion(0,1,0,1)),
                List.of(new PlayingTechniqueDetector.Staff(80 - 2*g,80 + 2*g,g,0,2),
                        new PlayingTechniqueDetector.Staff(210,210 + 4*g,g,1,2)), labels, ink, 400,320);
    }

    private void patch(int g) {
        java.util.Arrays.fill(labels,(byte)0);
        for (int i = -g/2; i <= g/2; i++) for(int j = -g/2; j <= g/2; j++)
            labels[(80+i)*400+200+j] = OmrMeasurePostProcessor.NOTEHEAD;
    }

    @Test public void fillsPitchOnlyWhenBothNeighborDyadsAndInkAgree() {
        for (int g : new int[]{14,20,24}) {
            patch(g);
            var row = pattern(g, Math.round(g * .32f));
            var result = apply(g, row);
            assertEquals(6, result.size());
            assertEquals(head(200,80,4),result.get(2));
            assertSame(result, apply(g,result));
            assertEquals(7,row.size());
        }
    }

    @Test public void retainsTrueThirdOtherVoiceAndChangedIntervals() {
        patch(20);
        var third = pattern(20,10);
        assertSame(third,apply(20,third));
        var voices = pattern(20,6);
        voices.set(3,voices.get(3).withStemDirection(-1));
        assertSame(voices,apply(20,voices));
        var displaced = pattern(20,6);
        displaced.set(6,displaced.get(6).withStaffStep(-1));
        assertSame(displaced,apply(20,displaced));
        var empty = pattern(20,6);
        java.util.Arrays.fill(ink,(byte)255);
        assertSame(empty,apply(20,empty));
    }
}
