// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class FilledThirdClockTest {
    private static ScoreNoteEvent note(float pos, int pitch, int y, int duration) {
        return new ScoreNoteEvent(0, pos, pitch, 0, 2, y/400f,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, duration).withStemDirection(1);
    }

    private static ScoreClockContextSource.PrintedValue reading(int i) {
        return new ScoreClockContextSource.PrintedValue(i, 0, 0, 2,
                ScoreClockContextSource.ValueKind.UNKNOWN, 1, 0, 0,
                ScoreClockContextSource.ValueRoute.OPAQUE_DEFAULT, "OPAQUE_DEFAULT_QUARTER",
                1, 0, 0, 0, 0, "", "", ScoreClockContextSource.Model.NONE,
                ScoreClockContextSource.Status.OBSERVATION);
    }

    @Test public void discardOnlyCorrectedObservation() {
        var staff = List.of(new PlayingTechniqueDetector.Staff(80,160,20,0,2),
                new PlayingTechniqueDetector.Staff(260,340,20,1,2));
        var origin = new ScoreClockContextSource.Origin("",0,1,600,400,"","");
        var clock = new ScoreClockContextSource(origin,6,1,0,List.of(),List.of(),List.of(),
                List.of(reading(0),reading(1)),List.of(),List.of(),List.of(),List.of(),List.of());
        var notes = List.of(note(.3f,-2,170,2),note(.3f,-3,190,1),note(.3f,2,140,1),
                note(.4f,-1,170,1),note(.4f,-3,190,1),note(.4f,2,140,1));
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes)
                .withClockContextSource(clock);
        byte[] gray = new byte[600*400];
        Arrays.fill(gray,(byte)255);
        for (int y : new int[]{170,190}) for (int i=-7; i<=7; i++)
            Arrays.fill(gray,(y+i)*600+170,(y+i)*600+191,(byte)0);
        assertSame(page,OpenThirds.apply(page,gray,600,400,staff));
        Arrays.fill(gray,180*600+163,180*600+198,(byte)0);
        var fixed = OpenThirds.apply(page,gray,600,400,staff);
        assertEquals(-1,fixed.notes().get(0).staffStep());
        assertEquals(1f,fixed.notes().get(0).unbeamedDurationBeats(),0f);
        assertEquals(origin,fixed.clockContextSource().origin());
        assertEquals(List.of(reading(1)),fixed.clockContextSource().printedValues());
    }
}
