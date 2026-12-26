package io.github.luckolite.interpreter;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;

public class ScriptNaturalTest {
    @Test public void offsetStemsRequireBothJoiningBars() {
        byte[] page = new byte[480 * 240];
        Arrays.fill(page, (byte) 255);
        for (int y = 60; y <= 103; y++) page[y * 480 + 113] = 0;
        for (int y = 85; y <= 130; y++) page[y * 480 + 126] = 0;
        assertFalse(ScriptNatural.printed(page, 480, 240, 120, 110, 20));
        for (int x = 112; x <= 126; x++)
            for (int y = 108; y <= 113; y++) page[(y - Math.round(.55f*(x-112)))*480 + x] = 0;
        assertFalse(ScriptNatural.printed(page, 480, 240, 120, 110, 20));
        for (int x = 112; x <= 126; x++)
            for (int y = 86; y <= 91; y++) page[(y - Math.round(.55f*(x-112)))*480 + x] = 0;
        assertTrue(ScriptNatural.printed(page, 480, 240, 120, 110, 20));
        assertFalse(ScriptNatural.printed(page, 480, 240, 120, 30, 20));
    }
    private static final int W = 360, H = 520;
    private final byte[] ink = new byte[W*H];

    private void box(int x, int y, int w, int h) {
        for (int row=y; row<y+h; row++) Arrays.fill(ink,row*W+x,row*W+x+w,(byte)35);
    }

    private ScorePageInterpretation sample(int accidental, boolean upperRight, boolean lowerRight) {
        Arrays.fill(ink,(byte)245);
        for (int row=0; row<5; row++) box(12,50+row*20,330,2);
        box(124,84,13,13);
        box(136,50,2,40);
        box(94,50,2,49);
        box(105,82,2,17);
        box(94,82,13,4);
        box(94,95,13,4);
        if (upperRight) box(105,50,2,32);
        if (lowerRight) box(105,99,2,31);
        var note = new ScoreNoteEvent(0,130f/W,4,0,3,90f/H,false,0,0,accidental,1);
        return new ScorePageInterpretation(java.util.List.of(new MeasureRegion(0,1,0,1)),java.util.List.of(note));
    }

    private ScorePageInterpretation review(ScorePageInterpretation input, byte[] raw) {
        return ScriptNatural.ensemble(input,ink,raw,W,H,java.util.List.of(
                new PlayingTechniqueDetector.Staff(50,130,20,0,3),
                new PlayingTechniqueDetector.Staff(210,290,20,1,3),
                new PlayingTechniqueDetector.Staff(370,450,20,2,3)));
    }

    @Test public void naturalRequiresIndependentTailsAndKeepsAllOtherNoteFields() {
        for (int accidental : new int[]{ScoreNoteEvent.ACCIDENTAL_FROM_KEY,ScoreNoteEvent.ACCIDENTAL_FLAT}) {
            var input = sample(accidental,false,true);
            var output = review(input,ink.clone());
            assertEquals(input.notes().get(0).withWrittenAccidental(0),output.notes().get(0));
            assertEquals(input.clockContextSource(),output.clockContextSource());
            assertEquals(input.beamSource(),output.beamSource());
            assertSame(output,review(output,ink.clone()));
        }
    }

    @Test public void flatSharpSourceDisagreementAndCrowdingVetoReassignment() {
        var input = sample(2,false,false);
        var flat = ink.clone();
        assertSame(input,review(input,flat));
        sample(2,true,true);
        assertSame(input,review(input,ink.clone()));
        sample(2,false,false);
        box(94,99,2,31);
        assertSame(input,review(input,ink.clone()));
        sample(2,false,true);
        assertSame(input,review(input,flat));
        assertSame(input,review(input,ink));
        var other = new ScoreNoteEvent(0,100f/W,5,0,3,80f/H,false,0,0,2,1);
        var crowded = new ScorePageInterpretation(input.measures(),java.util.List.of(other,input.notes().get(0)));
        assertSame(crowded,review(crowded,ink.clone()));
        var sharp = sample(1,false,true);
        assertSame(sharp,review(sharp,ink.clone()));
    }

    @Test public void doubleShaftNeedsSeparatedBarsOnBothPlanes() {
        var input = sample(2,true,true);
        byte[] incomplete = ink.clone();
        box(94,99,2,31);
        var output = review(input,ink.clone());
        assertEquals(input.notes().get(0).withWrittenAccidental(1),output.notes().get(0));
        assertSame(input,review(input,incomplete));
        box(94,82,13,17);
        assertSame(input,review(input,ink.clone()));
        var flat = sample(-1,true,true);
        box(94,99,2,31);
        assertSame(flat,review(flat,ink.clone()));
    }

    @Test public void compactNaturalNeedsTwoFullTailsEvenOnThickRules() {
        var input = sample(2,false,true);
        for (int line=0;line<5;line++) box(12,50+20*line,330,2);
        box(105,99,2,12);
        for (int y=111; y<=130; y++) Arrays.fill(ink,y*W+105,y*W+107,(byte)245);
        assertSame(input,review(input,ink.clone()));
        box(105,99,2,31);
        assertEquals(0,review(input,ink.clone()).notes().get(0).writtenAccidental());
    }

    @Test public void nearNeighborRequiresSpaceOnTheOtherSideOfTheSign() {
        var input = sample(2,false,true);
        var head = input.notes().get(0);
        var earlier = new ScoreNoteEvent(0,84f/W,5,0,3,80f/H,false,0,0,2,1);
        var page = new ScorePageInterpretation(input.measures(),java.util.List.of(earlier,head));
        assertSame(page,review(page,ink.clone()));
        for (int y=50;y<=130;y++) {
            System.arraycopy(ink,y*W+94,ink,y*W+101,13);
            Arrays.fill(ink,y*W+94,y*W+101,(byte)245);
        }
        var expected = java.util.List.of(earlier,head.withWrittenAccidental(0));
        assertEquals(expected,review(page,ink.clone()).notes());
        var reversed = new ScorePageInterpretation(input.measures(),java.util.List.of(head,earlier));
        assertEquals(0,review(reversed,ink.clone()).notes().get(0).writtenAccidental());
    }

    @Test public void reducedEyeStillNeedsBothLongStaggeredTails() {
        Arrays.fill(ink,(byte)245);
        for (int row=0;row<5;row++) box(20,40+row*20,170,1);
        box(120,74,13,13);
        box(132,40,2,40);
        box(97,40,2,47);
        box(102,74,2,47);
        box(97,74,7,4);
        box(97,83,7,4);
        var raw = new LoopedDownFlags.Ink(ink,W,H,20);
        var gray = new LoopedDownFlags.Ink(ink.clone(),W,H,20);
        assertTrue(ScriptNatural.staggered(raw,gray,126,80,45));
        for (int y=101;y<=120;y++) Arrays.fill(ink,y*W+102,y*W+104,(byte)245);
        assertFalse(ScriptNatural.staggered(raw,gray,126,80,45));
    }
}
