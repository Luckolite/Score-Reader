// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SlopingBeamHeadsTest {
    private final byte[] ink=new byte[400*360];
    private final List<PlayingTechniqueDetector.Staff> rows=List.of(
            new PlayingTechniqueDetector.Staff(30,110,20,0,2),
            new PlayingTechniqueDetector.Staff(210,290,20,1,2));

    private static ScoreNoteEvent head(int x,int y,int step,int stem) {
        return new ScoreNoteEvent(0,x/400f,step,1,2,y/360f,false,0,0,2,1).withStemDirection(stem);
    }

    private List<ScoreNoteEvent> run(List<ScoreNoteEvent> row) {
        return SlopingBeamHeads.apply(row,List.of(new MeasureRegion(0,1,0,1)),rows,ink,400,360);
    }

    @Test public void bothRailsAndTwoShaftsMustOutvoteAnUnsupportedHead() {
        Arrays.fill(ink,(byte)255);
        var row=List.of(head(100,290,0,1),head(145,194,10,0),head(150,240,5,1));
        for(int x=110;x<=160;x++){
            int y=180+Math.round(.4f*(150-x));
            for(int dy=-20;dy<=20;dy++)if(Math.abs(dy)>1)ink[(y+dy)*400+x]=0;
        }
        assertSame(row,run(row));
        for(int y=180;y<=240;y++)ink[y*400+160]=0;
        assertSame(row,run(row));
        for(int y=196;y<=290;y++)ink[y*400+110]=0;
        assertEquals(List.of(row.get(0).withBeamCount(2),row.get(2).withBeamCount(2)),run(row));
        var tied=List.of(row.get(0),row.get(1).withBoundaryTies(1),row.get(2));
        assertSame(tied,run(tied));
        for(int y=160;y<=218;y++)for(int x=110;x<=160;x++)ink[y*400+x]=0;
        assertSame(row,run(row));
    }
    private void rails(float rise,int bend) {
        Arrays.fill(ink,(byte)255);
        for(int x=110;x<=160;x++){
            int y=180+Math.round(rise*(150-x)+bend*(float)Math.sin(Math.PI*(x-110)/50));
            for(int dy=-20;dy<=20;dy++)if(Math.abs(dy)>1)ink[(y+dy)*400+x]=0;
        }
        for(int y=180+Math.round(40*rise);y<=290;y++)ink[y*400+110]=0;
        for(int y=170;y<=240;y++)ink[y*400+160]=0;
    }

    @Test public void learnsTheSlitSlopeButRejectsArcsAndAdjacentHeads() {
        var row=List.of(head(100,290,0,1),head(130,191,10,0),head(150,240,5,1));
        for(float slope:new float[]{.16f,.35f,.71f}){
            rails(slope,0);
            assertEquals(2,run(row).size());
            var near=List.of(row.get(0),head(130,219,7,0),row.get(2));
            assertSame(near,run(near));
        }
        rails(.55f,13);
        assertSame(row,run(row));
        rails(-.2f,0);
        assertSame(row,run(row));
        rails(.35f,0);
        for(int y=160;y<=222;y++) Arrays.fill(ink,y*400+126,y*400+144,(byte)255);
        assertSame(row,run(row));
    }
}
