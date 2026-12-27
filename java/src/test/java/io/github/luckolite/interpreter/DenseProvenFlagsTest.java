// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class DenseProvenFlagsTest {
    private static final int WIDTH=760, HEIGHT=220, Y=110;
    private final byte[] ink=new byte[WIDTH*HEIGHT];
    private final List<PlayingTechniqueDetector.Staff> staff =
            List.of(new PlayingTechniqueDetector.Staff(90,130,10,0,1));

    private ScorePageInterpretation page(int opposingColumn) {
        Arrays.fill(ink,(byte)255);
        var notes=new ArrayList<ScoreNoteEvent>();
        for (int i=0;i<16;i++) {
            int x=48+44*i;
            int sign=i==opposingColumn ? -1 : 1;
            notes.add(new ScoreNoteEvent(0,x/(float)WIDTH,4,0,1,Y/(float)HEIGHT,
                    false,0,1,2,0).withStemDirection(sign));
            int shaft=x+5*sign;
            for (int y=0;y<=35;y++) ink[(Y-sign*y)*WIDTH+shaft]=0;
            for (int col=1;col<=9;col++)
                for (int offset : new int[]{2,3,4,10,11,12})
                    ink[(Y-sign*(35-col-offset))*WIDTH+shaft+col]=0;
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,4,4)));
    }

    private ScorePageInterpretation repair(ScorePageInterpretation page, byte[] source) {
        return DenseFlagClosure.apply(page,ink,source,WIDTH,HEIGHT,staff);
    }

    @Test public void completeLaneRetainsOwnersAndFindsMissingSecondHooks() {
        var before=page(-1);
        var after=repair(before,ink.clone());
        assertTrue(after.notes().stream().allMatch(note -> note.beamCount()==2));
        assertEquals(before.measures(),after.measures());
        assertEquals(before.clockContextSource(),after.clockContextSource());
        assertSame(after,repair(after,ink.clone()));
    }

    @Test public void alternateVoiceAndUnverifiedPrintCannotCloseTheSameLane() {
        var before=page(3);
        assertSame(before,repair(before,ink.clone()));
        before=page(-1);
        var missing=ink.clone();
        Arrays.fill(missing,(byte)255);
        assertSame(before,repair(before,missing));
    }

    @Test public void printedRestAndNonClosingCountPreventRecovery() {
        var before=page(-1).withRests(List.of(new ScoreRestEvent(0,.48f,.5f,.03f,0,1,.25)));
        assertSame(before,repair(before,ink.clone()));
        before=page(-1).withMeterChanges(List.of(new ScoreMeterChange(0,5,4)));
        assertSame(before,repair(before,ink.clone()));
    }

    private ScoreClockContextSource.PrintedValue observation(int owner, float duration, int beams, int selected) {
        return new ScoreClockContextSource.PrintedValue(
                owner,0,0,1,ScoreClockContextSource.ValueKind.BEAMED,duration,0,beams,
                ScoreClockContextSource.ValueRoute.BEAM_INPUT,"",0,selected,selected,0,0,
                "","",ScoreClockContextSource.Model.NONE,ScoreClockContextSource.Status.OBSERVATION);
    }

    private ScorePageInterpretation contextual(
            ScorePageInterpretation page, ScoreClockContextSource.PrintedValue... values) {
        var context=page.clockContextSource();
        return page.withClockContextSource(new ScoreClockContextSource(context.origin(),
                context.noteCount(),context.measureCount(),context.restCount(),List.of(),List.of(),
                List.of(),List.of(values),List.of(),List.of(),List.of(),List.of(),List.of()));
    }

    @Test public void unselectedObservationsStayAvailableAndSelectedFactsAreProtected() {
        var bare=page(-1);
        var notes=new ArrayList<>(bare.notes());
        notes.set(0,notes.get(0).withBeamAndStem(2,1));
        var read=bare.withNotes(notes,java.util.stream.IntStream.range(0,notes.size()).boxed().toList());
        var retained=observation(0,.25f,2,0);
        var superseded=observation(1,.5f,1,0);
        var input=contextual(read,retained,superseded);
        var after=repair(input,ink.clone());
        assertEquals(2,after.notes().get(1).beamCount());
        assertEquals(List.of(retained,superseded),after.clockContextSource().printedValues());
        var protectedInput=contextual(read,retained,observation(1,.5f,1,1));
        assertSame(protectedInput,repair(protectedInput,ink.clone()));
    }
    @Test public void genuineBeamAndPickupEvidenceHavePriority() {
        var before=page(-1).withOpeningPickup(true);
        assertSame(before,repair(before,ink.clone()));
        var first=new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0,0)));
        var second=new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0,1)));
        var group=new ScoreBeamSource.Group("source-beam",List.of(first,second),List.of(1),List.of());
        var beamed=page(-1).withBeamSource(ScoreBeamSource.capture(0,16,List.of(group),List.of()));
        assertSame(beamed,repair(beamed,ink.clone()));
    }
}
