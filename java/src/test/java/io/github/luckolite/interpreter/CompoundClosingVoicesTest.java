// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class CompoundClosingVoicesTest {
    private static final int WIDTH = 440;
    private static final int HEIGHT = 400;
    private static final int TAIL_X = 369;
    private static final int TAIL_Y = 84;
    private static final List<PlayingTechniqueDetector.Staff> ROWS = List.of(
            new PlayingTechniqueDetector.Staff(55, 103, 12, 0, 3),
            new PlayingTechniqueDetector.Staff(162, 210, 12, 1, 3),
            new PlayingTechniqueDetector.Staff(270, 318, 12, 2, 3));

    private static ScorePageInterpretation score() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x : new int[]{80, 163, 243, TAIL_X}) {
            notes.add(new ScoreNoteEvent(0, x / (float) WIDTH, 5, 0, 3, TAIL_Y / (float) HEIGHT, false)
                    .withBeamAndStem(1, 1, 0));
        }
        var rests = List.of(new ScoreRestEvent(0, .66f, .23f, .06f, 0, 3, .5),
                new ScoreRestEvent(0, .66f, .48f, .06f, 1, 3, .5));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .05f, .91f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8))).withRests(rests);
    }

    private static byte[] image(boolean secondVoice, boolean separate, boolean accidental) {
        byte[] pixels = new byte[WIDTH * HEIGHT];
        Arrays.fill(pixels, (byte) 255);
        head(pixels, TAIL_Y);
        flag(pixels, TAIL_Y, -1);
        if (secondVoice) {
            int y = TAIL_Y + (separate ? 12 : 0);
            if (separate) head(pixels, y);
            flag(pixels, y, 1);
            if (accidental) for (int v = y - 9; v <= y + 9; v++) pixels[v * WIDTH + TAIL_X - 18] = 0;
        }
        return pixels;
    }

    private static void head(byte[] pixels, int y) {
        for (int v = y - 2; v <= y + 2; v++)
            Arrays.fill(pixels, v * WIDTH + TAIL_X - 4, v * WIDTH + TAIL_X + 5, (byte) 0);
    }

    private static void flag(byte[] pixels, int y, int dir) {
        int shaft = TAIL_X + 4;
        for (int depth = 0; depth <= 26; depth++) pixels[(y + dir * depth) * WIDTH + shaft] = 0;
        for (int u = 0; u <= 16; u++)
            pixels[(y + dir * (26 - (int) Math.round(.75 * u))) * WIDTH + shaft + u] = 0;
    }

    @Test public void preservesAProvedSharedClosingHeadAsTwoOpposedAttacks() {
        var original = score();
        var changed = CompoundClosingVoices.apply(original, null, image(true, false, false),
                image(true, false, false), WIDTH, HEIGHT, ROWS);
        assertEquals(5, changed.notes().size());
        var upper = changed.notes().get(3);
        var lower = changed.notes().get(4);
        assertEquals(upper.staffStep(), lower.staffStep());
        assertEquals(upper.pageY(), lower.pageY(), 0);
        assertEquals(-1, lower.stemDirection());
        assertEquals(original.rests(), changed.rests());
    }

    @Test public void separatesAnActualLowerHeadAndRequiresBothRasterPlanes() {
        var original = score();
        var separated = CompoundClosingVoices.apply(original, null, image(true, true, false),
                image(true, true, false), WIDTH, HEIGHT, ROWS);
        assertEquals(5, separated.notes().size());
        assertEquals(3, separated.notes().get(4).staffStep());
        assertSame(original, CompoundClosingVoices.apply(original, null, image(true, true, false),
                image(false, false, false), WIDTH, HEIGHT, ROWS));
        assertSame(original, CompoundClosingVoices.apply(original, null, image(true, true, true),
                image(true, true, true), WIDTH, HEIGHT, ROWS));
    }

    @Test public void sustainedChordAndLowerRestsCloseIndependently() {
        var hold = new ScoreNoteEvent(0,.1f,5,0,1,.34f,false).withBeamDotsAndStem(0,1,0,4);
        var run = new ArrayList<ScoreNoteEvent>();
        run.add(hold);
        for (int i = 0; i < 8; i++) {
            float x = i == 7 ? .84f : .1f+.087f*i;
            run.add(new ScoreNoteEvent(0,x,-2,0,1,.5f,false).withBeamAndStem(1,-1,0));
        }
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,.1f,.8f)),run)
                .withMeterChanges(List.of(new ScoreMeterChange(0,12,8)));
        var frames = List.of(new PlayingTechniqueDetector.Staff(96,160,16,0,1));
        byte[] sheet = new byte[WIDTH*HEIGHT];
        Arrays.fill(sheet,(byte)255);
        for (int cx : new int[]{320,410}) {
            for (int y = 0; y < 40; y++) {
                int center = cx + (y<11 ? y/2 : y<22 ? 5-(y-11)*2/3 : y<30 ? -2+(y-22)/2 : -4);
                int radius = y<6 || y>=33 ? 2 : 5;
                for (int x=center-radius;x<=center+radius;x++) sheet[(169+y)*WIDTH+x]=0;
            }
        }
        byte[] alternate = sheet.clone();
        var result = CompoundClosingVoices.belowSustain(page,null,sheet,alternate,WIDTH,HEIGHT,frames);
        assertEquals(2,result.rests().size());
        assertEquals(1,result.notes().get(7).followingRestBeats(),0);
        assertEquals(4.5,ScoreNoteTiming.beatInMeasure(result.notes().get(8),result.notes(),6),0);
        assertEquals(1,ScoreNoteTiming.beatInMeasure(result.notes().get(3),result.notes(),6),0);
        assertSame(result, CompoundClosingVoices.belowSustain(result,null,sheet,alternate,WIDTH,HEIGHT,frames));
        Arrays.fill(alternate,(byte)255);
        assertSame(page,CompoundClosingVoices.belowSustain(page,null,sheet,alternate,WIDTH,HEIGHT,frames));
        assertSame(page,CompoundClosingVoices.belowSustain(page,null,alternate,alternate,WIDTH,HEIGHT,frames));
    }

    @Test public void directionOfRailAndDetachedDotDetermineSilence() {
        var box = new MeasureRegion(0,1,.1f,.8f);
        var row = new PlayingTechniqueDetector.Staff(96,160,16,0,1);
        byte[] sheet = new byte[WIDTH*HEIGHT];
        Arrays.fill(sheet,(byte)255);
        for (int y=0;y<13;y++) {
            for (int x=0;x<40;x++) {
                boolean center = x>=9 && x<31;
                if (center || y<4) sheet[(175+y)*WIDTH+80+x]=0;
                if (center || y>=9) sheet[(179+y)*WIDTH+240+x]=0;
            }
        }
        for (int y=0;y<7;y++) for (int x=0;x<7;x++) sheet[(181+y)*WIDTH+292+x]=0;
        var values = CompoundClosingVoices.lowerRests(sheet,WIDTH,HEIGHT,box,row,0);
        assertEquals(2,values.size());
        assertEquals(4,values.get(0).durationBeats(),0);
        assertEquals(3,values.get(1).durationBeats(),0);
        Arrays.fill(sheet, (byte)255);
        assertEquals(0,CompoundClosingVoices.lowerRests(sheet,WIDTH,HEIGHT,box,row,0).size());
    }

    @Test public void sharedUnisonCanDisplaceOnlyThePrintedOpening() {
        var hold = new ScoreNoteEvent(0,.08f,2,0,1,.4f,false).withBeamDotsAndStem(0,1,0,4);
        var attack = new ScoreNoteEvent(0,.17f,2,0,1,.4f,false)
                .withBeamDotsAndStem(0,1,-1,1).withFollowingRest(3);
        var last = new ScoreNoteEvent(0,.78f,-1,0,1,.48f,false).withBeamDotsAndStem(0,1,-1,1);
        assertEquals(4.5,CompoundClosingVoices.lowerOnset(last,List.of(hold,attack,last)),0);
        var other = new ScoreNoteEvent(0,.08f,5,0,1,.32f,false).withBeamDotsAndStem(0,1,0,4);
        assertEquals(Double.NaN,CompoundClosingVoices.lowerOnset(last,List.of(other,attack,last)),0);
    }

    @Test public void ledgerAndRestPairDelayAnIndependentUpperVoice() {
        var upper = new ScoreNoteEvent(0,.70f,6,0,1,.28f,false).withBeamAndStem(0,1,1);
        var tail = new ScoreNoteEvent(0,.91f,8,0,1,.24f,false).withBeamAndStem(1,1,0);
        var chord = new ScoreNoteEvent(0,.16f,1,0,1,.38f,false).withBeamDotsAndStem(0,1,0,4);
        var ledger = new ScoreNoteEvent(0,.16f,-4,0,1,.48f,false).withBeamDotsAndStem(0,1,0,1);
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,.06f,.8f)),
                List.of(chord,ledger,upper,tail)).withMeterChanges(List.of(new ScoreMeterChange(0,12,8)));
        var frames = List.of(new PlayingTechniqueDetector.Staff(96,160,16,0,1));
        byte[] im = new byte[WIDTH*HEIGHT];
        Arrays.fill(im,(byte)255);
        for (int y = 70; y<=80; y++) {
            int width = y<78 ? 11 : 19;
            Arrays.fill(im,y*WIDTH+70-width,y*WIDTH+71+width,(byte)0);
        }
        for (int x : new int[]{106,211}) for (int y=69; y<=75; y++)
            Arrays.fill(im,y*WIDTH+x-3,y*WIDTH+x+4,(byte)0);
        for (int y=0; y<40; y++) {
            int center = 190 + (y<11 ? y/2 : y<22 ? 5-(y-11)*2/3 : y<30 ? -2+(y-22)/2 : -4);
            int radius = y<6 || y>=33 ? 2 : 5;
            for (int x=center-radius;x<=center+radius;x++) im[(54+y)*WIDTH+x]=0;
        }
        for (int dx=-10; dx<=10; dx++) for (int dy=-2; dy<=2; dy++)
            im[(116+dy-Math.round(.45f*dx))*WIDTH+70+dx]=0;
        for (int y=-7;y<=7;y++) for (int x=-14;x<=14;x++)
            if (Math.abs(x)>=5 || Math.abs(y)<=1) im[(192+y)*WIDTH+70+x]=0;
        var result = CompoundClosingVoices.belowSustain(page,null,im,im.clone(),WIDTH,HEIGHT,frames);
        assertEquals(2,result.rests().size());
        assertEquals(4,result.notes().get(1).unbeamedDurationBeats(),0);
        assertEquals(1,NoteOrnament.tremoloBeams(result.notes().get(1).articulations()));
        assertEquals(4.5,ScoreNoteTiming.beatInMeasure(result.notes().get(2),result.notes(),6),0);
        assertEquals(5.5,ScoreNoteTiming.beatInMeasure(result.notes().get(3),result.notes(),6),0);
        byte[] filled = im.clone();
        for (int y=185; y<=199; y++) Arrays.fill(filled,y*WIDTH+60,y*WIDTH+80,(byte)0);
        assertSame(page,CompoundClosingVoices.belowSustain(page,null,im,filled,WIDTH,HEIGHT,frames));
        for (int y=69; y<=75; y++) Arrays.fill(im,y*WIDTH+204,y*WIDTH+216,(byte)255);
        assertSame(page,CompoundClosingVoices.belowSustain(page,null,im,im.clone(),WIDTH,HEIGHT,frames));
    }

    @Test public void dottedRestAboveUnbrokenEighthsNeedsIndependentInk() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i=0; i<12; i++) {
            float pos = (35+i*32)/440f;
            notes.add(new ScoreNoteEvent(0,pos,1,0,1,.38f,false).withBeamAndStem(1,-1,0));
            if (i==0 || i==9) notes.add(new ScoreNoteEvent(0,pos,4,0,1,.32f,false).withBeamDotsAndStem(0,1,1,1));
        }
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,.06f,.8f)),notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,12,8)));
        var rows = List.of(new PlayingTechniqueDetector.Staff(96,160,16,0,1));
        byte[] clean = new byte[WIDTH*HEIGHT];
        Arrays.fill(clean,(byte)255);
        for (int y=86; y<=96; y++) Arrays.fill(clean,y*WIDTH+119,y*WIDTH+143,(byte)0);
        var dots = clean.clone();
        for (int y=85; y<=91; y++) Arrays.fill(dots,y*WIDTH+151,y*WIDTH+157,(byte)0);
        var result = CompoundClosingVoices.belowSustain(page,null,dots,dots.clone(),WIDTH,HEIGHT,rows);
        assertEquals(1,result.rests().size());
        assertEquals(3,result.rests().get(0).durationBeats(),0);
        assertSame(page,CompoundClosingVoices.belowSustain(page,null,dots,clean,WIDTH,HEIGHT,rows));
        assertSame(page,CompoundClosingVoices.belowSustain(page,null,clean,clean.clone(),WIDTH,HEIGHT,rows));
    }

    private static final List<PlayingTechniqueDetector.Staff> GAP_ROW =
            List.of(new PlayingTechniqueDetector.Staff(128,192,16,0,1));

    private static ScoreNoteEvent pulse(int x,int direction,int eighths) {
        return new ScoreNoteEvent(0,x/(float)WIDTH,direction>0 ? 7 : 0,0,1,
                (direction>0 ? 136 : 192)/(float)HEIGHT,false).withBeamDotsAndStem(
                eighths==1 ? 1 : 0,eighths%3==0 ? 1 : 0,direction,eighths==1 ? 0 : eighths>=4 ? 2 : 1);
    }

    private static ScorePageInterpretation gaps(List<ScoreNoteEvent> notes,List<ScoreRestEvent> rests,
            byte[] gray,byte[] raw) {
        var page=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,.1f,.8f)),notes).withRests(rests);
        return CompoundClosingVoices.opposedGaps(page,new ScoreMeterChange(0,12,8),
                gray,raw,WIDTH,HEIGHT,GAP_ROW);
    }

    private static byte[] blankGap() {
        byte[] sheet=new byte[WIDTH*HEIGHT];
        Arrays.fill(sheet,(byte)255);
        return sheet;
    }

    private static void block(byte[] p,int x,int y,int width,int height) {
        for (int v=y;v<y+height;v++) Arrays.fill(p,v*WIDTH+x,v*WIDTH+x+width,(byte)0);
    }

    @Test public void readsAnUpperDotAndStandingHalfRestOverACompleteOpposingClock() {
        var notes=List.of(pulse(50,1,2),pulse(50,-1,3),pulse(150,-1,3),pulse(235,-1,3),
                pulse(335,1,3),pulse(335,-1,3));
        byte[] sheet=blankGap();
        block(sheet,67,133,6,6);
        block(sheet,138,101,24,12);
        block(sheet,127,110,45,4);
        block(sheet,188,100,6,6);
        var result=gaps(notes,List.of(),sheet,sheet.clone());
        assertEquals(1,result.notes().get(0).augmentationDots());
        assertEquals(3,result.rests().get(0).durationBeats(),0);
        assertEquals(notes,gaps(notes,List.of(),blankGap(),sheet).notes());
        var incomplete=notes.subList(0,5);
        assertEquals(incomplete,gaps(incomplete,List.of(),sheet,sheet.clone()).notes());
        block(sheet,72,133,16,6);
        assertEquals(notes,gaps(notes,List.of(),sheet,sheet.clone()).notes());
    }

    @Test public void distinguishesAHangingWholeAndTrailingEighthFromAnUndividedLongRest() {
        var notes=List.of(pulse(50,1,3),pulse(50,-1,3),pulse(150,-1,3),
                pulse(250,-1,6),pulse(250,-1,6));
        byte[] sheet=blankGap();
        block(sheet,138,112,24,14);
        block(sheet,129,112,42,5);
        assertEquals(0,gaps(notes,List.of(),sheet,sheet.clone()).rests().size());
        block(sheet,392,114,16,12);
        block(sheet,399,125,4,18);
        var result=gaps(notes,List.of(),sheet,sheet.clone());
        assertEquals(2,result.rests().size());
        assertEquals(4,result.rests().get(0).durationBeats(),0);
        assertEquals(.5,result.rests().get(1).durationBeats(),0);
        block(sheet,392,125,16,18);
        assertEquals(0,gaps(notes,List.of(),sheet,sheet.clone()).rests().size());
    }

    @Test public void retainsAnOwnedRestAndItsOrdinalWhenTheDotIsPrinted() {
        var notes=List.of(pulse(50,1,6),pulse(50,-1,3),pulse(150,-1,3),pulse(235,-1,3),
                pulse(335,1,3),pulse(335,-1,3));
        var r=new ScoreRestEvent(0,235f/WIDTH,116f/HEIGHT,40f/HEIGHT,0,1,1);
        byte[] sheet=blankGap();
        block(sheet,252,108,6,6);
        var result=gaps(notes,List.of(r),sheet,sheet.clone());
        assertEquals(1,result.rests().size());
        assertEquals(1.5,result.rests().get(0).durationBeats(),0);
        assertEquals(List.of(r),gaps(notes,List.of(r),sheet,blankGap()).rests());
    }
    @Test public void exchangesOpposedDottedRestsOnlyWithBothPrintedBodies() {
        var notes=List.of(pulse(40,1,1),pulse(80,1,1),pulse(120,1,1),pulse(160,1,3),
                pulse(255,1,3),pulse(278,-1,1),pulse(300,-1,1),pulse(320,-1,1),pulse(365,-1,3));
        var r=new ScoreRestEvent(0,365f/WIDTH,116f/HEIGHT,40f/HEIGHT,0,1,1);
        byte[] sheet=blankGap();
        block(sheet,382,108,6,6);
        block(sheet,176,218,6,6);
        assertEquals(List.of(r),gaps(notes,List.of(r),sheet,sheet.clone()).rests());
        for (int y=0;y<40;y++) {
            int center=156+(y<11 ? y/2 : y<22 ? 5-(y-11)*2/3 : y<30 ? -2+(y-22)/2 : -4);
            int radius=y<6 || y>=33 ? 2 : 5;
            block(sheet,center-radius,206+y,radius*2+1,1);
        }
        var result=gaps(notes,List.of(r),sheet,sheet.clone());
        assertEquals(2,result.rests().size());
        assertEquals(1.5,result.rests().get(0).durationBeats(),0);
        assertEquals(1.5,result.rests().get(1).durationBeats(),0);
        assertEquals(notes,result.notes());
    }
}
