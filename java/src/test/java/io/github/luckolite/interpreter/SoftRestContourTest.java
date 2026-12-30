// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SoftRestContourTest {
    private static final int W = 960, H = 260;
    private final byte[] ink = new byte[W * H];

    private void band(int x, int y, int left, int right) {
        Arrays.fill(ink, y * W + x + left, y * W + x + right + 1, (byte) 0);
    }

    private List<ScoreRestEvent> read(boolean diagonal) {
        Arrays.fill(ink, (byte)255);
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        var rows = List.of(new SixteenthRestDetector.Staff(30, 110, 20, 0, 2),
                new SixteenthRestDetector.Staff(150, 230, 20, 1, 2));
        for (var row : rows) for (int y = (int)row.top(); y <= row.bottom(); y += 20)
            for (int d = -1; d <= 1; d++) band(0, y + d, 0, W - 1);
        for (int i = 0; i < 4; i++) {
            bars.add(new MeasureRegion(i * .25f, (i + 1) * .25f, 0, 1));
            for (int x : new int[]{40, 96, 164, 210})
                notes.add(new ScoreNoteEvent(i,x / 240f, 2,1,2,.8f,false,0,0).withStemDirection(-1));
            int q = 240*i + 40, e = q + 56;
            for (int y = 36; y <= 91; y++) {
                if (y < 52) band(q,y,0,5);
                else if (y < 70) band(q,y,-7,7);
                else band(q,y,-9,7);
            }
            for (int y = 55; y < 70; y++) band(e,y,-10,10);
            for (int y = 70; y < 89; y++) {
                int offset = diagonal ? (9-y+70)/2 : 0;
                band(e,y,offset-2,offset+2);
            }
        }
        return SixteenthRestDetector.softContours(ink, W, H, bars, rows, notes);
    }

    @Test public void aFullPageOfJoinedHooksCanSurviveHeavyStaffInk() {
        var rests = read(true);
        assertEquals(8, rests.size());
        for (int i = 0; i < rests.size(); i++)
            assertEquals(i % 2 == 0 ? 1 : .5, rests.get(i).durationBeats(), 0);
    }

    @Test public void aVerticalStrokeDoesNotEstablishAnEighthRest() {
        assertTrue(read(false).isEmpty());
    }
}
