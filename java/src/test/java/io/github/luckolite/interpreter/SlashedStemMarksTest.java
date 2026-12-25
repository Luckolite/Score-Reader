// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SlashedStemMarksTest {
    private final byte[] ink = new byte[800 * 220];
    private final List<PlayingTechniqueDetector.Staff> staff =
            List.of(new PlayingTechniqueDetector.Staff(70,150,20,0,1));

    private void slash(int x, int y, int span) {
        for (int i=-span; i<=span; i++)
            for (int j=-3; j<=3; j++) ink[(y+j-Math.round(.42f*i))*800+x+i] = 0;
    }

    private ScorePageInterpretation score() {
        var notes = new ArrayList<ScoreNoteEvent>();
        Arrays.fill(ink,(byte)246);
        for (int m=0; m<2; m++) {
            int start=m*400;
            for (int relative : List.of(110,290)) {
                int x=start+relative;
                for (int y=84; y<97; y++) Arrays.fill(ink,y*800+x-10,y*800+x+9,(byte)0);
                for (int y=90; y<140; y++) ink[y*800+x-10]=0;
                slash(x-10,120,18);
                slash(x-10,135,18);
                if (relative==290) {
                    int pos=x-40;
                    slash(pos,83,10);
                    slash(pos,97,10);
                    for (int y=60; y<=120; y++) ink[y*800+pos-5]=ink[y*800+pos+5]=0;
                    notes.add(new ScoreNoteEvent(m,(relative-40)/400f,6,0,1,90/220f,false));
                }
                notes.add(new ScoreNoteEvent(m,(relative-10)/400f,3,0,1,120/220f,false));
                notes.add(new ScoreNoteEvent(m,relative/400f,6,0,1,90/220f,false));
            }
        }
        var src = new ScoreClockContextSource(ScoreClockContextSource.Origin.unavailable(),notes.size(),2,0,
                List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of());
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,.5f,0,1),
                new MeasureRegion(.5f,1,0,1)),notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,2,4))).withClockContextSource(src);
    }

    private ScorePageInterpretation read(ScorePageInterpretation original) {
        return SlashedStemMarks.apply(original,ink,800,220,staff);
    }

    @Test public void retainAccidentalAndSubdivisions() {
        var revised = read(score());
        assertEquals(4,revised.notes().size());
        assertEquals(4,revised.clockContextSource().noteCount());
        for (var n:revised.notes()) {
            assertEquals(2, NoteOrnament.tremoloBeams(n.articulations()));
            assertEquals(1, n.unbeamedDurationBeats(),0);
            assertEquals(0, n.beamCount());
        }
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP,revised.notes().get(1).writtenAccidental());
    }

    @Test public void continuingRailRejectsTremolo() {
        var original = score();
        slash(100,120,45);
        assertSame(original,read(original));
    }

    @Test public void independentWitnessRequired() {
        var original = score();
        for (int y=50; y<155; y++) Arrays.fill(ink,y*800+400,y*800+800,(byte)246);
        assertSame(original,read(original));
    }

    @Test public void preserveMeterConflict() {
        var original = score().withMeterChanges(List.of(new ScoreMeterChange(0,3,4)));
        assertSame(original,read(original));
    }
}
