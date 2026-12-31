// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

public class PairedPrintedTripletsTest {
    // Synthetic Noto Serif bold, sheared 3 and negative digits (SIL OFL).
    private static final int[] THREE = {0x1fc00,0x7ff00,0x7ffc0,0xfc7c0,0xfc3e0,0xfc3e0,0x7e1e0,0x7e080,0x3f000,0x1f000,0x7f80,0x3fc0,0xffc0,0x1fc00,0x1f800,0x1f800,0x1f800,0x1f80c,0x1fc0e,0xfc0f,0x7e1f,0x3fff,0x1ffe,0x7fc};
    private static final int[] TWO = {0x1fc00,0x7ff00,0x7ff80,0xfc7c0,0xfc3e0,0xfc3e0,0x7e1e0,0x7e1c0,0x3e000,0x3f000,0x1f800,0xf800,0x7c00,0x1e00,0xf00,0x7c0,0x181e0,0x1c0f0,0x1c078,0xfffc,0xfffe,0xfffe,0xffff,0x7fff};
    private static final int[] FIVE = {0xfff00,0xfff80,0x7ff80,0x7ffc0,0x7ffc0,0x300c0,0x300e0,0x60,0x60,0x1ff0,0x7ff0,0xfff0,0x1fc00,0x1f800,0x1f800,0x1f800,0xfc00,0xfc0c,0xfc0e,0x7e0f,0x3f0f,0x1fff,0xffe,0x3fc};
    private static final int[] EIGHT = {0x1fc00,0x7ff00,0x7ff80,0xf87c0,0xf87e0,0xf83e0,0x7c3f0,0x7c3f0,0x3e7f0,0x1ffe0,0x7fe0,0x7fc0,0xffc0,0x1fff0,0x1fcf8,0x1f87c,0x1f83e,0x1f83e,0xf83f,0xfc3f,0x7c3f,0x3f7e,0x1ffc,0x7f8};
    private static final int W=400,H=240;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(60,140,20,0,2),new PlayingTechniqueDetector.Staff(155,235,20,1,2));

    @Test public void boldCurledNumeralRetainsTwoOpenPockets() {
        assertTrue(shape(THREE));
        assertFalse(shape(TWO));
        assertFalse(shape(FIVE));
        assertFalse(shape(EIGHT));
    }

    @Test public void pairedPrintedTripletsCloseTheWrittenMeter() {
        var page = page(true);
        var gray = raster(true, THREE);
        var result = PairedPrintedTriplets.apply(page,null,gray,gray.clone(),W,H,STAFFS);
        assertEquals(10,result.notes().stream().filter(n -> n.tupletDivisor()==3).count());
        var missing = raster(false, THREE);
        assertSame(page,PairedPrintedTriplets.apply(page,null,missing,missing.clone(),W,H,STAFFS));
        var unowned = page(false);
        assertSame(unowned,PairedPrintedTriplets.apply(unowned,null,gray,gray.clone(),W,H,STAFFS));
        var conflicting = raster(true,FIVE);
        assertSame(page,PairedPrintedTriplets.apply(page,null,conflicting,conflicting.clone(),W,H,STAFFS));
    }

    @Test public void continuousBracketNeedsBothHooksNumeralBeamAndIndependentMeter() {
        var page = solo(2);
        var gray = bracket(THREE);
        var result = PairedPrintedTriplets.apply(page, null, gray, gray, W, H, STAFFS);
        assertEquals(List.of(1, 3, 3, 3), result.notes().stream().map(ScoreNoteEvent::tupletDivisor).toList());
        assertEquals(1, result.rests().size());
        assertTrue(result.rests().get(0).isFullMeasure());
        var longer = solo(3);
        assertSame(longer, PairedPrintedTriplets.apply(longer, null, gray, gray, W, H, STAFFS));
        for (var digit : new int[][]{TWO, FIVE, EIGHT, new int[0]}) {
            var other = bracket(digit);
            assertSame(page, PairedPrintedTriplets.apply(page, null, other, other, W, H, STAFFS));
        }
        for (int x : new int[]{146, 266, 178}) {
            var broken = gray.clone();
            int top = x == 178 ? 110 : 143;
            for (int y = top; y < top + 20; y++)
                Arrays.fill(broken, y * W + x - 7, y * W + x + 7, (byte) 255);
            assertSame(page, PairedPrintedTriplets.apply(page, null, broken, broken, W, H, STAFFS));
        }
        var joined = gray.clone();
        for (int y = 115; y <= 126; y++) Arrays.fill(joined, y * W + 38, y * W + 147, (byte) 0);
        assertSame(page, PairedPrintedTriplets.apply(page, null, joined, joined, W, H, STAFFS));
    }

    @Test public void missingMeterNeedsIndependentAgreementAndCannotOverrideExplicitMeter() {
        var ink = bracket(THREE);
        var rows = List.of(new MeasureRegion(0, .04f, .15f, .99f), new MeasureRegion(.05f, .95f, .15f, .99f));
        for (int duration : new int[]{1, 2}) {
            var notes = new ArrayList<ScoreNoteEvent>();
            for (int staff = 0; staff < 2; staff++)
                notes.add(new ScoreNoteEvent(0, .4f, 2, staff, 2, .3f + staff * .4f,
                        false, 0, 0, 0, staff == 0 ? 2 : duration).withStemDirection(1));
            for (int x : new int[]{50, 158, 218, 278})
                notes.add(new ScoreNoteEvent(1, (x - 20) / 360f, 6, 0, 2, 55f / H,
                        false, 0, x == 50 ? 0 : 1, 0, x == 50 ? 1 : 0).withStemDirection(-1));
            var score = new ScorePageInterpretation(rows, notes)
                    .withRests(List.of(ScoreRestEvent.fullMeasure(1, .5f, .82f, .04f, 1, 2)));
            var result = PairedPrintedTriplets.apply(score, null, ink, ink, W, H, STAFFS);
            assertEquals(duration == 2 ? 3 : 0, result.notes().stream().filter(n -> n.tupletDivisor() == 3).count());
            assertTrue(result.meterChanges().isEmpty());
            assertSame(score, PairedPrintedTriplets.apply(score, new ScoreMeterChange(0, 3, 4), ink, ink, W, H, STAFFS));
        }
    }

    private static ScorePageInterpretation solo(int beats) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x : new int[]{50, 158, 218, 278}) {
            notes.add(new ScoreNoteEvent(0, (x - 20) / 360f, 6, 0, 2, 55f / H,
                    false, 0, x == 50 ? 0 : 1, 0, x == 50 ? 1 : 0).withStemDirection(-1));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(.05f, .95f, .15f, .99f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, beats, 4)))
                .withRests(List.of(ScoreRestEvent.fullMeasure(0, .5f, .82f, .04f, 1, 2)));
    }

    private static byte[] bracket(int[] digit) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int x : new int[]{38, 146, 206, 266})
            for (int y = 55; y <= 126; y++) Arrays.fill(gray, y * W + x, y * W + x + 3, (byte) 0);
        for (int y = 115; y <= 126; y++) Arrays.fill(gray, y * W + 146, y * W + 269, (byte) 0);
        for (int x : new int[]{146, 266})
            for (int y = 148; y <= 167; y++) Arrays.fill(gray, y * W + x, y * W + x + 3, (byte) 0);
        for (int y = 165; y <= 167; y++) Arrays.fill(gray, y * W + 146, y * W + 269, (byte) 0);
        for (int y = 0; y < digit.length; y++)
            for (int x = 0; x < 20; x++)
                if ((digit[y] & (1 << x)) != 0) gray[(134 + y) * W + 196 + x] = 0;
        return gray;
    }

    private static boolean shape(int[] rows) {
        byte[] raster = new byte[40*40];Arrays.fill(raster,(byte)255);
        for(int y=0;y<rows.length;y++)for(int x=0;x<20;x++)if((rows[y]&(1<<x))!=0)raster[(8+y)*40+8+x]=0;
        var components=RawNumeralComponents.captureLongWindow(raster,40,40,0,0,39,39,165).components();
        return components.size()==1&&PairedPrintedTriplets.historicalThree(components.get(0),40);
    }

    private static ScorePageInterpretation page(boolean source) {
        var notes=new ArrayList<ScoreNoteEvent>();var groups=new ArrayList<ScoreBeamSource.Group>();
        var origins=new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        for(int staff=0;staff<2;staff++){
            var columns=new ArrayList<ScoreBeamSource.Column>();
            for(int i=0;i<5;i++){
                var anchor=new ScoreBeamSource.Anchor(0,notes.size());origins.add(Optional.of(anchor));
                notes.add(new ScoreNoteEvent(0,new float[]{.12f,.34f,.53f,.71f,.89f}[i],4,staff,2,
                        (staff==0?75f:170f)/H,false,0,i==0?0:1,0,i==0?1:0).withStemDirection(-1));
                if(i>=2) columns.add(new ScoreBeamSource.Column(List.of(anchor)));
            }
            if(source||staff==0)groups.add(new ScoreBeamSource.Group("printed:"+staff,columns,List.of(1,1),List.of()));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(.05f,.95f,.15f,.99f)),notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,2,4)))
                .withBeamSource(new ScoreBeamSource(groups,List.of(),origins));
    }

    private static byte[] raster(boolean both,int[] lower) {
        byte[] gray=new byte[W*H];Arrays.fill(gray,(byte)255);
        for(int staff=0;staff<(both?2:1);staff++){
            int y=staff==0?38:133;
            int middle=Math.round((.05f+.9f*.23f)*W), third=Math.round((.05f+.9f*.71f)*W);
            int[] digit=staff==0?THREE:lower;
            for(int x:new int[]{middle,third})for(int row=0;row<digit.length;row++)for(int col=0;col<20;col++)
                if((digit[row]&(1<<col))!=0)gray[(y+row)*W+x-10+col]=0;
            for (int x=-20;x<=20;x++){
                int row=y-8+(int)Math.round(x*x/70.0);
                gray[row*W+middle+x]=0;gray[(row+1)*W+middle+x]=0;
            }
        }
        return gray;
    }

    @Test public void aNumberedRestAndRegularBeamBreaksOwnTheWholeLine() {
        var notes = new ArrayList<ScoreNoteEvent>();
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int j = 1; j <= 8; j++) {
            int x = 40 + j * 40;
            notes.add(new ScoreNoteEvent(0, x / (float) W, 6, 0, 2, 76f / H, false, 0, 1, 0, 0)
                    .withStemDirection(-1).withLeadingRest(j == 1 ? .5f : 0));
            for (int y = 76; y <= 146; y++) Arrays.fill(ink, y * W + x - 12, y * W + x - 9, (byte) 0);
            if (j == 1 || j == 3 || j == 4 || j == 6 || j == 7)
                for (int y = 135; y <= 146; y++) Arrays.fill(ink, y * W + x - 12, y * W + x + 30, (byte) 0);
        }
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .14f, .99f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)))
                .withRests(List.of(ScoreRestEvent.fullMeasure(0, .5f, .82f, .04f, 1, 2),
                        new ScoreRestEvent(0, .1f, .32f, .08f, 0, 2, .5)));
        assertSame(page, PairedPrintedTriplets.apply(page, null, ink, ink, W, H, STAFFS));
        for (int y = 0; y < THREE.length; y++) for (int x = 0; x < 20; x++)
            if ((THREE[y] & (1 << x)) != 0) ink[(20 + y) * W + 70 + x] = 0;
        var result = PairedPrintedTriplets.apply(page, null, ink, ink, W, H, STAFFS);
        assertEquals(8, result.notes().stream().filter(n -> n.tupletDivisor() == 3).count());
        assertEquals(1.0 / 3, result.rests().get(1).durationBeats(), 1e-5);
        assertEquals(1.0 / 3, result.notes().get(0).leadingRestBeats(), 1e-5);
        for (int y = 135; y <= 146; y++) Arrays.fill(ink, y * W + 108, y * W + 151, (byte) 0);
        assertSame(page, PairedPrintedTriplets.apply(page, null, ink, ink, W, H, STAFFS));
    }

    @Test public void paleThreeUnderCompleteDyadRunNeedsBothPlanesAndRail() {
        var notes = new ArrayList<ScoreNoteEvent>();
        var columns = new ArrayList<ScoreBeamSource.Column>();
        for (int x : new int[] {122, 200, 278}) {
            int i = notes.size();
            for (int step : new int[] {2, -1})
                notes.add(new ScoreNoteEvent(0, x / (float) W, step, 0, 2, (70 - 10 * step) / (float) H,
                        false, 0, 1, 0, 0).withStemDirection(-1));
            columns.add(new ScoreBeamSource.Column(List.of(
                    new ScoreBeamSource.Anchor(0, i), new ScoreBeamSource.Anchor(0, i + 1))));
        }
        var group = new ScoreBeamSource.Group("test", columns, List.of(1, 1), List.of());
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .95f)), notes)
                .withBeamSource(ScoreBeamSource.capture(0, 6, List.of(group), List.of()));
        var ink = below(THREE, true);
        var result = PairedPrintedTriplets.numberedDyads(page, ink.clone(), ink, W, H);
        for (var n : result.notes()) assertEquals(3, n.tupletDivisor());
        assertEquals(ScoreBeamSource.TupletMark.NUMBERED, result.beamSource().groups().get(0).tupletMark());
        for (var bad : List.of(below(TWO, true), below(EIGHT, true), below(THREE, false)))
            assertSame(page, PairedPrintedTriplets.numberedDyads(page, ink, bad, W, H));
    }

    private static byte[] below(int[] rows, boolean rail) {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        if (rail) for (int y = 140; y < 148; y++) Arrays.fill(ink, y * W + 110, y * W + 267, (byte) 0);
        for (int y = 0; y < rows.length; y++) for (int x = 0; x < 20; x++)
            if ((rows[y] & (1 << x)) != 0) ink[(154 + y) * W + 178 + x] = (byte) 190;
        return ink;
    }

}
