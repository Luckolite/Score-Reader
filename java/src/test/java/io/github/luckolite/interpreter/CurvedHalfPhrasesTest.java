// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CurvedHalfPhrasesTest {
    private final byte[] ink = new byte[800*150];
    private final List<PlayingTechniqueDetector.Staff> staff =
            List.of(new PlayingTechniqueDetector.Staff(45,105,15,0,1));

    private ScorePageInterpretation score() {
        var bars=new ArrayList<MeasureRegion>();
        var notes=new ArrayList<ScoreNoteEvent>();
        Arrays.fill(ink,(byte)243);
        for (int m=0;m<4;m++) {
            int start=m*200;
            bars.add(new MeasureRegion(start/800f,(start+200)/800f,0,1));
            for (int offset:List.of(50,84)) {
                int x=start+offset;
                for (int y=84;y<96;y++) Arrays.fill(ink,y*800+x-6,y*800+x+7,(byte)0);
                for (int y=54;y<90;y++) ink[y*800+x]=0;
                notes.add(new ScoreNoteEvent(m,offset/200f,2,0,1,.6f,false));
            }
            for (int y=52;y<59;y++) Arrays.fill(ink,y*800+start+50,y*800+start+85,(byte)0);
            for (int y=82;y<86;y++) {
                Arrays.fill(ink,y*800+start+118,y*800+start+137,(byte)0);
                Arrays.fill(ink,(y+12)*800+start+118,(y+12)*800+start+137,(byte)0);
            }
            for (int y=56;y<95;y++) ink[y*800+start+136]=0;
            notes.add(new ScoreNoteEvent(m,127/200f,2,0,1,.6f,false).withBeamAndStem(0,0,4));
        }
        var context=new ScoreClockContextSource(ScoreClockContextSource.Origin.unavailable(),
                notes.size(),4,0,List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of());
        return new ScorePageInterpretation(bars,notes).withClockContextSource(context);
    }

    private ScorePageInterpretation read(ScorePageInterpretation score) {
        return CurvedHalfPhrases.apply(score,ink,800,150,staff,0);
    }

    @Test public void physicalPairsAndHollowHeadsWithoutInventingMeter() {
        var revised=read(score());
        assertTrue(revised.meterChanges().isEmpty());
        assertEquals(4,revised.beamSource().groups().size());
        assertEquals(2,revised.notes().get(2).unbeamedDurationBeats(),0);
        var times=GrandStaffPulseClock.resolve(revised);
        assertEquals(1,times.get(revised.notes().get(2)).onset(),0);
        assertEquals(.5,times.get(revised.notes().get(1)).duration(),0);
    }

    @Test public void onePairDoesNotEstablishThePulse() {
        var original=score();
        for (int y=52;y<59;y++) Arrays.fill(ink,y*800+200,y*800+800,(byte)245);
        assertSame(original,read(original));
    }

    @Test public void missingUpperLipsDoNotEstablishDuration() {
        var original=score();
        for (int m=0;m<4;m++) for (int y=82;y<86;y++)
            Arrays.fill(ink,y*800+m*200+118,y*800+m*200+137,(byte)245);
        assertSame(original,read(original));
    }

    @Test public void printedSignatureTakesPriority() {
        var original=score().withMeterChanges(List.of(new ScoreMeterChange(0,4,4)));
        assertSame(original,read(original));
    }
}
