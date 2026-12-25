// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class OpposedDuplePhrasesTest {
    private final byte[] gray = new byte[1800*210];
    private final List<PlayingTechniqueDetector.Staff> staff = List.of(
            new PlayingTechniqueDetector.Staff(60,140,20,0,1));

    private static ScoreNoteEvent head(int m,float x,int step,int direction,int beams) {
        return new ScoreNoteEvent(m,x,step,0,1,(140-10*step)/210f,false,0,beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,beams==0?1:0).withStemDirection(direction);
    }

    private static void pair(List<ScoreNoteEvent> row,int m,float x,int lower,int upper) {
        row.add(head(m,x,2,-1,lower));
        row.add(head(m,x,4,1,upper));
    }

    private ScorePageInterpretation sample(int flags) {
        Arrays.fill(gray,(byte)255);
        var notes=new ArrayList<ScoreNoteEvent>();
        var bars=new ArrayList<MeasureRegion>();
        for (int m=0;m<6;m++) {
            bars.add(new MeasureRegion(m/6f,(m+1)/6f,.1f,.9f));
            if (m<2) {
                pair(notes,m,.14f,0,0);
                notes.add(head(m,.55f,6,1,1));
                pair(notes,m,.83f,1,1);
            } else if (m<4) {
                pair(notes,m,.14f,1,2);
                notes.add(head(m,.25f,6,1,2));
                pair(notes,m,.39f,1,1);
                pair(notes,m,.61f,1,1);
                pair(notes,m,.86f,1,1);
            } else {
                notes.add(head(m,.14f,4,-1,0));
                notes.add(head(m,.38f,7,1,1));
                notes.add(head(m,.86f,7,1,1));
                int x=m*300+42;
                for (int v=0;v<=48;v++) {
                    gray[(100-v)*1800+x+9]=0;
                    gray[(100+v)*1800+x-9]=0;
                }
                if (m-4<flags) for (int j=0;j<21;j++) for (int t=0;t<10;t++)
                    gray[(52+Math.round(.82f*j)+t)*1800+x+9+j]=0;
            }
        }
        return new ScorePageInterpretation(bars,notes);
    }

    @Test public void pairedShaftsAndReturningFlagsKeepSeparateDurations() {
        var page=sample(2);
        var fixed=OpposedDuplePhrases.apply(page,gray,1800,210,staff);
        assertEquals(page.notes().size()+2,fixed.notes().size());
        assertEquals(List.of(new ScoreMeterChange(0,2,4)),fixed.meterChanges());
        var plan=new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        OpposedDuplePhrases.place(fixed,plan);
        var row=fixed.notes().stream().filter(n->n.measureIndex()==4).toList();
        assertEquals(1,plan.get(row.get(0)).duration(),0);
        assertEquals(.5,plan.get(row.get(1)).duration(),0);
        assertEquals(1.5,plan.get(row.get(3)).onset(),0);
    }

    @Test public void plainDoubleStemsOrAnExplicitMeterDoNotCreateVoices() {
        for (int flags=0;flags<=1;flags++) {
            var page=sample(flags);
            assertSame(page,OpposedDuplePhrases.apply(page,gray,1800,210,staff));
        }
        var explicit=sample(2).withMeterChanges(List.of(new ScoreMeterChange(0,2,4)));
        assertSame(explicit,OpposedDuplePhrases.apply(explicit,gray,1800,210,staff));
        var plan=new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        OpposedDuplePhrases.place(explicit,plan);
        assertTrue(plan.isEmpty());
    }
}
