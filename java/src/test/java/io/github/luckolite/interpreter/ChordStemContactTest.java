// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChordStemContactTest {
    private final byte[] labels = new byte[400 * 320];
    private final byte[] ink = new byte[labels.length];

    private static ScoreNoteEvent head(int x, int step, int stem) {
        return new ScoreNoteEvent(0, x / 400f, step, 0, 2, (120 - step*10) / 320f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(stem).withClef(30);
    }

    private List<ScoreNoteEvent> read(List<ScoreNoteEvent> row) {
        return ChordStemContact.apply(row, List.of(new MeasureRegion(0,1,0,1)),
                List.of(new PlayingTechniqueDetector.Staff(40,120,20,0,2),
                        new PlayingTechniqueDetector.Staff(210,290,20,1,2)), labels, ink, 400,320);
    }

    @Test public void onlyUnsupportedInnerContactCanDisappear() {
        var row = new ArrayList<>(List.of(head(188,6,0),head(188,3,1),head(188,0,1),head(200,4,-1)));
        Arrays.fill(ink,(byte)255);
        assertSame(row,read(row));
        for (int y = 40; y <= 120; y++) ink[y*400+200]=0;
        for (int x = 200; x <= 216; x++) ink[80*400+x]=0;
        assertEquals(row.subList(0,3),read(row));
        assertEquals(4,row.size());
        for (int y = 80; y <= 120; y++) ink[y*400+188] = 0;
        assertSame(row,read(row));
        for (int y = 80; y <= 120; y++) ink[y*400+188] = (byte)255;
        row.set(3,head(200,4,1));
        assertSame(row,read(row));
        row.set(3,head(200,4,-1));
        for (int x = 201; x <= 215; x++) for(int y = 73; y <= 87; y++) ink[y*400+x]=0;
        assertSame(row,read(row));
    }
    @Test public void repeatedDyadRequiresLowerHeadAndIsolatedFlag() {
        byte[] page = new byte[160*160];
        Arrays.fill(page,(byte)240);
        for (int row=74;row<=86;row++) Arrays.fill(page,row*160+72,row*160+89,(byte)10);
        assertFalse(WrittenAccidentalSelection.repeatedDyadInk(page,160,160,80,80,20));
        for (int row=102;row<=121;row++) Arrays.fill(page,row*160+84,row*160+90,(byte)10);
        for (int row=121;row<=128;row++) Arrays.fill(page,row*160+71,row*160+87,(byte)10);
        assertTrue(WrittenAccidentalSelection.repeatedDyadInk(page,160,160,80,80,20));
        byte[] beam=page.clone();
        for (int row=106;row<=115;row++) Arrays.fill(beam,row*160+82,row*160+120,(byte)10);
        assertFalse(WrittenAccidentalSelection.repeatedDyadInk(beam,160,160,80,80,20));
        for (int row=58;row<=75;row++) Arrays.fill(page,row*160+46,row*160+65,(byte)10);
        assertFalse(WrittenAccidentalSelection.repeatedDyadInk(page,160,160,80,80,20));
    }
}
