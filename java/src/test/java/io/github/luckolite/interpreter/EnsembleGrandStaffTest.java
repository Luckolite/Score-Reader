// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleGrandStaffTest {
    private static final int W = 400, H = 520;
    private static final List<PlayingTechniqueDetector.Staff> ROWS = List.of(
            row(30,0), row(96,1), row(172,2), row(276,0), row(342,1), row(418,2));

    private static PlayingTechniqueDetector.Staff row(int y,int i) {
        return new PlayingTechniqueDetector.Staff(y,y+40,10,i,3);
    }

    private static ScorePageInterpretation score() {
        var bars=new ArrayList<MeasureRegion>();
        var notes=new ArrayList<ScoreNoteEvent>();
        for(int system=0;system<2;system++) for(int bar=0;bar<2;bar++) {
            int m=2*system+bar;
            bars.add(new MeasureRegion(.1f+.4f*bar,.5f+.4f*bar,(28+246*system)/(float)H,
                    (214+246*system)/(float)H));
            for(int staff=0;staff<3;staff++)
                notes.add(new ScoreNoteEvent(m,.4f,3,staff,3,.1f+.13f*staff+.47f*system,false)
                        .withClef(staff==2?ScoreNoteEvent.CLEF_BASS:ScoreNoteEvent.CLEF_TREBLE));
        }
        return new ScorePageInterpretation(bars,notes);
    }

    private static byte[] linked(boolean joinNeighbor) {
        byte[] gray=new byte[W*H]; Arrays.fill(gray,(byte)255);
        for(int x:new int[]{200,360}) for(int system=0;system<2;system++) {
            int offset=246*system;
            for(int y=(joinNeighbor?60:110)+offset;y<=211+offset;y++) gray[y*W+x]=0;
        }
        return gray;
    }

    @Test public void recurringRulesJoinOnlyTheTrebleBassPair() {
        assertEquals(new PrintedGrandStaff.Pair(1,2,3),
                PrintedGrandStaff.ensemblePair(ROWS,score(),linked(false),linked(false),W,H));
    }

    @Test public void connectingAnotherRowOrLosingIndependentInkRejectsThePair() {
        byte[] blank=new byte[W*H]; Arrays.fill(blank,(byte)255);
        assertNull(PrintedGrandStaff.ensemblePair(ROWS,score(),linked(false),blank,W,H));
        assertNull(PrintedGrandStaff.ensemblePair(ROWS,score(),linked(true),linked(true),W,H));
    }
}
