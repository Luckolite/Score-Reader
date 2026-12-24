// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class TwinTremoloChordsTest {
    private static final int W = 660, H = 380;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(50, 130, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(240, 320, 20, 1, 2));
    private final byte[] gray = new byte[W * H], labels = new byte[W * H];

    private void hollow(int x, int y) {
        for (int dy = -10; dy <= 10; dy++) for (int dx = -16; dx <= 16; dx++) {
            double d = dx * dx + 2.4 * dy * dy;
            if (d >= 55 && d <= 260) gray[(y + dy) * W + x + dx] = 0;
        }
    }

    private static ScoreNoteEvent note(int x, int y, int step, int stem, int beats) {
        return new ScoreNoteEvent(0, x / (float) W, step, 1, 2, y / (float) H,
                false, 0, beats == 0 ? 1 : 0, 2, beats).withStemDirection(stem).withClef(18);
    }

    private ArrayList<ScoreNoteEvent> setup() {
        var row = new ArrayList<ScoreNoteEvent>();
        Arrays.fill(gray, (byte) 255);
        for (int x : new int[]{120, 390}) {
            row.add(note(x - 6, 240, 8, -1, 1));
            row.add(note(x + 6, 246, 7, 0, 0));
            row.add(note(x + 120, 220, 10, 1, 2));
            hollow(x, 240);
            hollow(x, 190);
            hollow(x + 120, 220);
            for (int y = 160; y <= 190; y++) gray[y * W + x + 14] = 0;
            for (int y = 170; y <= 220; y++) gray[y * W + x + 134] = 0;
            for (int y = 240; y <= 294; y++) gray[y * W + x - 14] = 0;
            for (int dy : new int[]{-13, 0, 13}) for (int dx = -34; dx <= 34; dx++) {
                int y = 200 + dy - Math.round(dx * .22f);
                for (int b = -4; b <= 4; b++) {
                    int index = (y + b) * W + x + 60 + dx;
                    labels[index] = 5;
                    gray[index] = 0;
                }
            }
        }
        return row;
    }

    @Test public void repeatedStrokesSeparateASecondVoice() {
        var row = setup();
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .05f, .95f)), row);
        var fixed = TwinTremoloChords.apply(score, null, labels, gray, W, H, STAFFS);
        assertEquals(2, fixed.tremoloSource().pairs().size());
        var clocks = ScoreTremoloTiming.advances(fixed);
        assertEquals(4, clocks.size());
        assertEquals(2, fixed.notes().get(0).unbeamedDurationBeats(), 0);
        assertEquals(13, fixed.notes().get(1).staffStep());
        assertEquals(1, clocks.get(fixed.notes().get(1)), 0);
        Arrays.fill(labels, (byte) 0);
        assertSame(score, TwinTremoloChords.apply(score, null, labels, gray, W, H, STAFFS));
    }

    @Test public void mixedSplitAndIntactHollowHeadsShareThePrintedStrokes() {
        var row = setup();
        row.set(0,note(120,240,8,-1,2));
        row.set(1,note(132,320,0,0,1));
        row.add(4,note(390,190,13,0,2).withBeamDotsAndStem(0,1,0,2));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .05f, .95f)), row);
        var fixed = TwinTremoloChords.apply(score, null, labels, gray, W, H, STAFFS);
        assertEquals(2, fixed.tremoloSource().pairs().size());
        assertEquals(6, fixed.notes().size());
        assertEquals(13, fixed.notes().get(4).staffStep());
        assertEquals(6, fixed.clockContextSource().noteCount());
        row.set(4,note(390,190,12,0,2));
        var mismatch = new ScorePageInterpretation(score.measures(), row);
        assertSame(mismatch,TwinTremoloChords.apply(mismatch,null,labels,gray,W,H,STAFFS));
        row.set(4,note(390,190,13,0,2));
        row.set(1,note(132,320,0,1,1));
        var extra = new ScorePageInterpretation(score.measures(), row);
        assertSame(extra,TwinTremoloChords.apply(extra,null,labels,gray,W,H,STAFFS));
    }

    @Test public void lowerFlagNeedsASeparateStrokeAndAJunction() {
        Arrays.fill(gray,(byte)255);
        for (int y=245; y<=307; y++) {
            gray[y*W+130]=0;
            gray[y*W+146]=0;
        }
        assertFalse(TwinTremoloChords.downFlag(gray,W,H,120,240,20));
        for (int y=283; y<=296; y++) Arrays.fill(gray,y*W+130,y*W+142,(byte)0);
        assertTrue(TwinTremoloChords.downFlag(gray,W,H,120,240,20));
        for (int y=245; y<=280; y++) Arrays.fill(gray,y*W+130,y*W+147,(byte)0);
        assertFalse(TwinTremoloChords.downFlag(gray,W,H,120,240,20));
    }
}
