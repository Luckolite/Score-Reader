// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class SingleSystemReviewTest {
    private static final int W = 1024, H = 128;

    private byte[] paper(int scale, boolean secondStaff) {
        int w = W * scale;
        var ink = new byte[w * H * scale];
        Arrays.fill(ink, (byte)255);
        for (int i = 0; i < (secondStaff ? 2 : 1); i++) {
            for (int y = 32 + i*48; y <= 56 + i*48; y += 6)
                Arrays.fill(ink, y*scale*w+40*scale, y*scale*w+980*scale, (byte)80);
        }
        return ink;
    }

    private ScorePageInterpretation score(boolean disputed, int step) {
        var bar = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < 3; m++) {
            bar.add(new MeasureRegion(.05f+.3f*m,.35f+.3f*m,.1f,.6f));
            for (int i = 0; i < 4; i++) {
                float pos = .1f + i*.25f;
                notes.add(new ScoreNoteEvent(m,pos,2,0,1,50f/H,false,0,0,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1));
                if (m != 1 || i != 2) continue;
                notes.remove(notes.size()-1);
                for (int j = 0; j < 2; j++)
                    notes.add(new ScoreNoteEvent(m,pos+j*.12f,j == 0 ? step : 3,0,1,47f/H,false,0,
                            disputed && j == 0 ? 0 : 1,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                            disputed && j == 0 ? 1 : 0));
            }
        }
        return new ScorePageInterpretation(bar,notes).withMeterChanges(List.of(new ScoreMeterChange(0,4,4)));
    }

    @Test public void reviewNeedsConflictAndAnIsolatedStaff() {
        var gray = paper(1,false);
        var labels = new byte[gray.length];
        assertNull(RecognitionReview.plan(score(false,3),null,W,0,null,labels,gray,H).single());
        var contested = score(true,3);
        assertNotNull(RecognitionReview.plan(contested,null,W,0,null,labels,gray,H).single());
        assertNull(RecognitionReview.plan(contested,null,W,0,null,labels,paper(1,true),H).single());
        assertNull(RecognitionReview.plan(contested,null,W,1,null,labels,gray,H).single());
    }

    @Test public void bothImagesMustSupportTheChangedAttackAndItsPitch() {
        var lo = paper(1,false);
        var hi = paper(2,false);
        var labels = new byte[hi.length];
        int x = Math.round(.53f*W);
        for (int y = 44; y <= 50; y++) Arrays.fill(lo,y*W+x-4,y*W+x+4,(byte)35);
        for (int y = 88; y <= 100; y++) {
            int p = y*2*W+2*x;
            Arrays.fill(hi,p-8,p+8,(byte)35);
            Arrays.fill(labels,p-8,p+8,OmrMeasurePostProcessor.NOTEHEAD);
        }
        var primary = score(true,3);
        var request = RecognitionReview.plan(primary,null,W,0,null,new byte[lo.length],lo,H);
        assertTrue(RecognitionReview.preferPitch(primary,score(false,3),request,labels,hi,W*2,H*2));
        assertFalse(RecognitionReview.preferPitch(primary,score(false,4),request,labels,hi,W*2,H*2));
        Arrays.fill(labels,(byte)0);
        assertFalse(RecognitionReview.preferPitch(primary,score(false,3),request,labels,hi,W*2,H*2));
    }
}
