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

    private static void dot(byte[] gray,int x,int y){
        for(int dy=-3;dy<=3;dy++)for(int dx=-3;dx<=3;dx++)if(dx*dx+dy*dy<=10)gray[(y+dy)*W+x+dx]=0;
    }
}
