// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;
import static io.github.luckolite.interpreter.ScoreNoteEvent.ACCIDENTAL_FROM_KEY;

public class OverlappingWholeSecondsTest {
    private static final int W=600, H=300;

    private static byte[] paper(boolean repeated) {
        var g=new byte[W*H];
        Arrays.fill(g,(byte)255);
        for (int center: new int[]{70,370}) {
            for (int k=0; k<2; k++) {
                if (center==370 && !repeated && k==1) continue;
                int x=center-10+20*k, y=100-10*k;
                for (int i=-17; i<=17; i++) for (int j=-11; j<=11; j++) {
                    if (i*i/289f+j*j/121f<=1 && i*i/36f+j*j/90f>=1) g[(y+j)*W+x+i]=0;
                }
            }
        }
        return g;
    }

    private static ScoreNoteEvent note(int bar,int step,int accidental) {
        return new ScoreNoteEvent(bar,.4f,step,0,2,(100-10f*step)/H,false,0,0,accidental,1)
                .withClef(30).withStemDirection(1-step);
    }

    private static ScorePageInterpretation page(int fifths,int owner) {
        var alias=new ScoreNoteEvent(0,.23f,1,0,2,95f/H,false,0,0,-1,2).withClef(30);
        var page=new ScorePageInterpretation(List.of(new MeasureRegion(0,.5f,0,1),new MeasureRegion(.5f,1,0,1)),
                List.of(alias,note(0,0,ACCIDENTAL_FROM_KEY),note(0,1,-1),
                        note(1,0,ACCIDENTAL_FROM_KEY),note(1,1,ACCIDENTAL_FROM_KEY)),
                0,List.of(new ScoreKeyChange(0,fifths)),List.of());
        var c=page.clockContextSource();
        var group=new ScoreClockContextSource.VoiceGroup(owner>2?1:0,0,2,"a",0,
                ScoreClockContextSource.GroupKind.ATTACK_CHORD,List.of(owner),List.of(),"","",
                ScoreClockContextSource.Status.OBSERVATION);
        return page.withClockContextSource(new ScoreClockContextSource(c.origin(),5,2,0,c.partWords(),
                c.numbers(),c.meters(),c.printedValues(),c.glyphLedgers(),c.restValues(),
                List.of(group),c.syncAnchors(),c.missing()));
    }

    private static ScorePageInterpretation read(ScorePageInterpretation page,boolean repeated) {
        return OverlappingWholeSeconds.apply(page,paper(repeated),W,H,
                List.of(new PlayingTechniqueDetector.Staff(20,100,20,0,2),
                        new PlayingTechniqueDetector.Staff(180,260,20,1,2)));
    }

    @Test public void restoresOpenPairsWithUnalteredQuarterAndRemappedOwner() {
        var result=read(page(-3,4),true);
        assertEquals(8,result.notes().size());
        assertEquals(4,result.notes().stream().filter(n -> n.unbeamedDurationBeats()==4).count());
        assertEquals(-1,result.notes().get(0).writtenAccidental());
        assertEquals(ACCIDENTAL_FROM_KEY,result.notes().get(3).writtenAccidental());
        assertTrue(result.clockContextSource().ownsNote(7));
        assertSame(result,read(result,true));
    }

    @Test public void rejectsSingleOvalConflictingSignAndIndependentOwners() {
        var p=page(-3,4);
        assertSame(p,read(p,false));
        for (var q:List.of(page(-1,4),page(-3,0),page(-3,2))) assertSame(q,read(q,true));
    }
}
