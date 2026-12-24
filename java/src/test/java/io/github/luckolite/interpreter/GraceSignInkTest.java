// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class GraceSignInkTest {
    private static final int W=600,H=180;
    private final byte[] labels=new byte[W*H], gray=new byte[W*H];
    private final List<PlayingTechniqueDetector.Staff> lines=List.of(
            new PlayingTechniqueDetector.Staff(32,80,12,0,2),
            new PlayingTechniqueDetector.Staff(104,152,12,1,2));
    private final List<MeasureRegion> bars=List.of(
            new MeasureRegion(0,.5f,0,1),new MeasureRegion(.5f,1,0,1));

    public GraceSignInkTest() { Arrays.fill(gray,(byte)255); }

    private void printSign(int x,int radius,int height) {
        for (int y=56-height;y<=56+height;y++) for (int u=x-radius;u<=x+radius;u++) {
            labels[y*W+u]=OmrMeasurePostProcessor.CLEF_OR_KEY;
            gray[y*W+u]=0;
        }
    }

    private ScoreNoteEvent note(int m,int x,int step,int accidental,boolean grace) {
        var n=new ScoreNoteEvent(m,x/300f,step,0,2,56f/H,false,0,grace?1:0,accidental,grace?0:1);
        return grace?n.withArticulations(NoteOrnament.GRACE):n.withStemDirection(1);
    }

    private List<ScoreNoteEvent> apply(List<ScoreNoteEvent> notes) {
        var page=new ScorePageInterpretation(bars,notes);
        return GraceSignInk.apply(page,labels,gray,W,H,lines).notes();
    }

    @Test public void signBeforePrincipalNeedsLabelsAndNoStem() {
        var n=note(0,60,4,2,true);
        var p=note(0,75,3,1,false);
        assertEquals(2,apply(List.of(n,p)).size());
        printSign(60,4,15);
        assertEquals(List.of(p),apply(List.of(n,p)));
        assertEquals(2,apply(List.of(n.withStemDirection(1),p)).size());
        assertEquals(2,apply(List.of(n,p.withWrittenAccidental(0))).size());
        Arrays.fill(labels,(byte)0);
        assertEquals(2,apply(List.of(n,p)).size());
    }

    @Test public void agreementNeedsMatchingInkAndContour() {
        var notes=new ArrayList<ScoreNoteEvent>();
        for(int m=0;m<2;m++) {
            for(int i=0;i<5;i++)
                notes.add(note(m,50+20*i+(i>=3?8:0),i==1?5:i==3?3:4,m==0&&i==3?1:2,true)
                        .withStemDirection(1));
            notes.add(note(m,180,6,2,false));
        }
        printSign(106,3,9);
        assertEquals(notes,apply(notes));
        printSign(406,3,9);
        assertEquals(1,apply(notes).get(9).writtenAccidental());
        notes.set(9,notes.get(9).withWrittenAccidental(0));
        assertEquals(notes,apply(notes));
        notes.set(9,notes.get(9).withWrittenAccidental(-1));
        for (int y=54;y<=58;y++) gray[y*W+406]=(byte)255;
        assertEquals(notes,apply(notes));
        printSign(406,3,9);
        notes.set(7,notes.get(7).withStaffStep(6));
        assertEquals(notes,apply(notes));
    }
}
