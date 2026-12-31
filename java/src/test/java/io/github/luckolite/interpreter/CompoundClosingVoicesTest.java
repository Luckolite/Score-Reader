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
}
