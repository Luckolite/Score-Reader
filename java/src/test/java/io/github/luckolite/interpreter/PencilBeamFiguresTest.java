// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PencilBeamFiguresTest {
    private final byte[] ink = new byte[800 * 200];
    private final List<PlayingTechniqueDetector.Staff> staff =
            List.of(new PlayingTechniqueDetector.Staff(70, 130, 15, 0, 1));

    private void box(int x, int y, int w, int h, int tone) {
        for (int j = y; j < y + h; j++) Arrays.fill(ink, j*800+x, j*800+x+w, (byte)tone);
    }

    public PencilBeamFiguresTest() {
        Arrays.fill(ink, (byte)245);
        for (int j = 70; j <= 130; j += 15) box(0,j,800,2,165);
        for (int start : List.of(0,400)) {
            box(start+80,84,23,6,80);
            box(start+80,90,1,25,170);
            box(start+70,104,10,6,110);
            for (int x : List.of(170,240,310)) {
                int y = x == 240 ? 59 : 70;
                box(start+x,y-4,12,9,80);
                box(start+x+11,y,1,30,170);
            }
            for (int j = 0; j < 72; j++) box(start+180+j,99-j/5,1,5,80);
        }
    }

    private ScorePageInterpretation score() {
        var events = List.of(new ScoreNoteEvent(0,.44f,8,0,1), new ScoreNoteEvent(0,.79f,8,0,1),
                new ScoreNoteEvent(1,.44f,8,0,1), new ScoreNoteEvent(1,.79f,8,0,1));
        var facts = new ScoreClockContextSource(ScoreClockContextSource.Origin.unavailable(),
                4,2,0,List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of());
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,.5f,0,1),
                new MeasureRegion(.5f,1,0,1)),events).withClockContextSource(facts);
    }

    private ScorePageInterpretation read(ScorePageInterpretation original) {
        return PencilBeamFigures.apply(original,ink,800,200,staff,0);
    }

    @Test public void independentStemsWithRisingBeamAndRest() {
        var revised = read(score());
        assertEquals(6, revised.notes().size());
        assertEquals(9, revised.notes().get(1).staffStep());
        assertEquals(2, revised.rests().size());
        assertEquals(2, revised.beamSource().resolve().groups().size());
        assertTrue(revised.meterChanges().isEmpty());
        var times = GrandStaffPulseClock.resolve(revised);
        assertEquals(1.5, times.get(revised.notes().get(1)).onset(), 0);
        assertEquals(1, times.get(revised.notes().get(2)).duration(), 0);
    }

    @Test public void missingShaftCannotBorrowPeer() {
        var original = score();
        box(251,65,1,21,245);
        assertSame(original, read(original));
    }

    @Test public void higherRulePreventsStepGuess() {
        var original = score();
        box(120,55,100,2,166);
        assertSame(original, read(original));
    }

    @Test public void missingRestHookCannotImplySilence() {
        var original = score();
        box(70,104,10,6,245);
        assertSame(original, read(original));
    }
}
