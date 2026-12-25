// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.Test;
import static org.junit.Assert.*;

public class ThinBeamRunsTest {
    private final byte[] ink = new byte[800*200];
    private final List<PlayingTechniqueDetector.Staff> staff =
            List.of(new PlayingTechniqueDetector.Staff(60,140,20,0,1));

    private ScorePageInterpretation score() {
        var notes = new ArrayList<ScoreNoteEvent>();
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        Arrays.fill(ink,(byte)245);
        for (int m=0; m<2; m++) {
            int start=400*m;
            for (int j=0; j<8; j++) {
                int x=start+60+j*40;
                for (int y=75; y<=85; y++) Arrays.fill(ink,y*800+x-10,y*800+x+10,(byte)0);
                for (int y=80; y<=135; y++) ink[y*800+x-10]=0;
                origins.add(Optional.of(new ScoreBeamSource.Anchor(0,notes.size())));
                notes.add(new ScoreNoteEvent(m,(x-start)/400f,6,0,1,.4f,false)
                        .withBeamAndStem(1,-1));
            }
            for (int y=105; y<115; y++) {
                Arrays.fill(ink,y*800+start+50,y*800+start+331,(byte)0);
                Arrays.fill(ink,(y+20)*800+start+50,(y+20)*800+start+331,(byte)0);
            }
        }
        var src = new ScoreClockContextSource(ScoreClockContextSource.Origin.unavailable(),notes.size(),2,0,
                List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of());
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,.5f,0,1),
                new MeasureRegion(.5f,1,0,1)),notes)
                .withBeamSource(new ScoreBeamSource(List.of(),List.of(),origins))
                .withMeterChanges(List.of(new ScoreMeterChange(0,2,4))).withClockContextSource(src);
    }

    private ScorePageInterpretation read(ScorePageInterpretation score) {
        return ThinBeamRuns.apply(score,ink,800,200,staff);
    }

    @Test public void countBothRailsOnlyAfterCheckingEachStem() {
        var original=score();
        var revised=read(original);
        assertEquals(original.beamSource().noteOrigins(),revised.beamSource().noteOrigins());
        assertEquals(2,revised.beamSource().groups().size());
        for (var n : revised.notes()) assertEquals(2,n.beamCount());
        assertEquals(16,revised.clockContextSource().noteCount());
    }

    @Test public void interruptedShaftAbstains() {
        var original=score();
        for (int y=87; y<=103; y++) ink[y*800+50]=(byte)245;
        assertSame(original,read(original));
    }

    @Test public void incompleteRailCannotBorrowItsPeer() {
        var original=score();
        for (int y=125; y<135; y++) Arrays.fill(ink,y*800+50,y*800+331,(byte)245);
        assertSame(original,read(original));
    }

    @Test public void preserveConflictingSourceEvidence() {
        var original=score();
        var cols=List.of(new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0,0))),
                new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0,1))));
        var existing=new ScoreBeamSource.Group("other",cols,List.of(1),List.of());
        var pinned=original.withBeamSource(new ScoreBeamSource(List.of(existing),List.of(),
                original.beamSource().noteOrigins())).withClockContextSource(original.clockContextSource());
        assertSame(pinned,read(pinned));
    }
}
