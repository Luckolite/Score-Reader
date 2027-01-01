// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class DottedOpenChordInkTest {
    private static final int W=400,H=200;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS=List.of(new PlayingTechniqueDetector.Staff(30,110,20,0,1));

    @Test public void distinctDotsOnOneShaftCorroborateAdjacentSingleDot() {
        var input=page(); var raw=raster(true,true);
        var result=DottedOpenChordInk.apply(input,null,raw,raw.clone(),W,H,STAFFS);
        assertEquals(List.of(1,1,1),result.notes().stream().map(ScoreNoteEvent::augmentationDots).toList());
    }

    @Test public void absentDotOrShaftCannotSupplyAChordOrSingleProfile() {
        var input=page();var good=raster(true,true);var missing=raster(false,true);var noStem=raster(true,false);
        assertSame(input,DottedOpenChordInk.apply(input,null,good,missing,W,H,STAFFS));
        assertSame(input,DottedOpenChordInk.apply(input,null,noStem,noStem.clone(),W,H,STAFFS));
    }

    private static ScorePageInterpretation page(){
        var notes=List.of(note(0,.37f,55,4,1),note(0,.37f,75,2,1),note(1,.10f,65,3,-1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(.05f,.45f,.1f,.65f),
                new MeasureRegion(.46f,.95f,.1f,.65f)),notes).withMeterChanges(List.of(new ScoreMeterChange(0,3,4)));
    }

    private static ScoreNoteEvent note(int bar,float x,int y,int step,int stem){
        return new ScoreNoteEvent(bar,x,step,0,1,y/(float)H,false,0,0,0,2).withStemDirection(stem);
    }

    private static byte[] raster(boolean second,boolean shaft){
        byte[] gray=new byte[W*H];Arrays.fill(gray,(byte)255);
        if(shaft)for(int y=35;y<=78;y++)gray[y*W+88]=0;
        for(int y=64;y<=118;y++)gray[y*W+195]=0;
        dot(gray,125,55);if(second)dot(gray,125,75);dot(gray,249,65);
        return gray;
    }

    @Test public void theFlagAndBothAugmentationDotsMustBelongToTheSameChord() {
        var bar = new MeasureRegion(0, 1, 0, 1);
        var upper = new ScoreNoteEvent(0, .25f, 6, 0, 2, 90f/H, false, 1, 1);
        var lower = new ScoreNoteEvent(0, .25f, 4, 0, 2, 110f/H, false, 1, 1);
        var notes = List.of(upper, lower);
        var rest = new ScoreRestEvent(0, .31f, 80f/H, 50f/H, 0, 2, 1);
        var rests = List.of(rest);
        byte[] raw = new byte[W * H];
        Arrays.fill(raw, (byte)255);
        for (int y = 35; y <= 110; y++) raw[y*W+111] = 0;
        dot(raw, 124, 80);
        byte[] missing = raw.clone();
        dot(raw, 124, 100);
        assertTrue(BeamedHeadQuarterRests.removeBeamedShaftAliases(rests, notes, List.of(bar),
                raw, raw.clone(), W, H).isEmpty());
        assertSame(rests, BeamedHeadQuarterRests.removeBeamedShaftAliases(rests, notes, List.of(bar),
                raw, missing, W, H));
        assertSame(rests, BeamedHeadQuarterRests.removeBeamedShaftAliases(rests,
                List.of(upper, lower.withBeamDotsAndStem(1, 0, 1)), List.of(bar), raw, raw.clone(), W, H));
        byte[] joined = raw.clone();
        for (int y = 75; y <= 85; y++) Arrays.fill(joined, y*W+126, y*W+134, (byte)20);
        byte[] faded = joined.clone();
        for (int y = 35; y <= 110; y++) faded[y*W+111] = (byte)169;
        assertTrue(BeamedHeadQuarterRests.removeBeamedShaftAliases(rests, notes, List.of(bar),
                joined, faded, W, H).isEmpty());
        for (int y = 75; y <= 85; y++) Arrays.fill(faded, y*W+119, y*W+126, (byte)255);
        assertSame(rests, BeamedHeadQuarterRests.removeBeamedShaftAliases(rests, notes, List.of(bar),
                joined, faded, W, H));
        byte[] noStem = raw.clone();
        for (int y = 35; y <= 110; y++) noStem[y*W+111] = (byte)255;
        assertSame(rests, BeamedHeadQuarterRests.removeBeamedShaftAliases(rests, notes, List.of(bar),
                noStem, raw, W, H));
    }

    private static void dot(byte[] gray,int x,int y){
        for(int dy=-3;dy<=3;dy++)for(int dx=-3;dx<=3;dx++)if(dx*dx+dy*dy<=10)gray[(y+dy)*W+x+dx]=0;
    }

    @Test public void sharedDownstemNeedsTwoPrintedDotsAndNoFlag() {
        byte[] plane = new byte[W*H], labels = new byte[plane.length];
        Arrays.fill(plane,(byte)245);
        for (int row=70;row<=132;row++) plane[row*W+89] = 12;
        for (int y : new int[]{70,110}) {
            for (int j=-3;j<=3;j++) for (int i=-3;i<=3;i++) {
                int k=(y+j)*W+123+i;
                labels[k]=OmrMeasurePostProcessor.SYMBOL;
                plane[k]=15;
            }
        }
        assertTrue(DottedOpenChordInk.pairedSpaceDots(labels,plane,plane.clone(),W,H,100,70,110,20));
        var opposed = plane.clone();
        for (int row=18;row<=70;row++) opposed[row*W+111]=12;
        assertFalse(DottedOpenChordInk.pairedSpaceDots(labels,opposed,opposed.clone(),W,H,100,70,110,20));
        var missing = plane.clone();
        Arrays.fill(missing,106*W,114*W,(byte)245);
        assertFalse(DottedOpenChordInk.pairedSpaceDots(labels,plane,missing,W,H,100,70,110,20));
        for (int y=127;y<=137;y++) Arrays.fill(plane,y*W+89,y*W+125,(byte)15);
        assertFalse(DottedOpenChordInk.pairedSpaceDots(labels,plane,plane.clone(),W,H,100,70,110,20));
    }

}
