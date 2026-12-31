// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class RuledOpeningHookTest {
    private static final int W=410, H=180, G=16, X=98, Y=122;
    private final byte[] labels=new byte[W*H], page=new byte[W*H];
    private final List<ScoreNoteEvent> notes = new ArrayList<>();
    private final Map<ScoreNoteEvent,ScoreNoteEvent> repaired = new IdentityHashMap<>();

    private void box(int x1, int x2, int y1, int y2) {
        for (int y=y1;y<=y2;y++) for (int x=x1;x<=x2;x++) {
            page[y*W+x] = 30;
            labels[y*W+x] = OmrMeasurePostProcessor.SYMBOL;
        }
    }

    private void draw(boolean rest, boolean hook, boolean continuous, boolean terminal) {
        Arrays.fill(page,(byte)240);
        for (int k=0;k<5;k++) box(50,370,65+G*k,67+G*k);
        for (int j=0;j<6;j++) {
            int x=X+42*j;
            box(x+7,x+9,66,Y+24);
            box(x-7,x+7,Y-5,Y+5);
            box(x-7,x+7,Y+19,Y+29);
            notes.add(new ScoreNoteEvent(0,(x-50)/320f,1,0,1,(float)Y/H,false,0,2));
            notes.add(new ScoreNoteEvent(0,(x-50)/320f,-2,0,1,(Y+24f)/H,false,0,1));
        }
        box(106,148,61,71);
        if (hook) box(106,continuous ? 148:118,77,87);
        box(190,316,61,71);
        if (terminal) box(190,316,77,87);
        if (rest) {
            box(65,73,80,88);
            box(57,65,96,104);
            for (int j=0;j<36;j++) {
                int x=Math.round(83-.58f*j);
                box(x-1,x+1,84+j,84+j);
            }
        }
    }

    private List<ScoreRestEvent> detect(byte[] raw) {
        return RawBeamedTwoBulbRests.recoverOpeningDyadRests(List.of(), notes,
                List.of(new MeasureRegion(50f/W,370f/W,0,1)),labels,page,raw,W,H,repaired);
    }

    @Test public void restoresTheRestAndOneValuePerShaft() {
        draw(true,true,false,true);
        var rests=detect(page.clone());
        assertEquals(1,rests.size());
        assertEquals(.25,rests.get(0).durationBeats(),0);
        for (int j=0;j<notes.size();j++)
            assertEquals(j==2 || j==3 ? 1:2,repaired.get(notes.get(j)).beamCount());
    }

    @Test public void preservesATieOnASeparateClosingColumn() {
        draw(true,true,false,true);
        var n = notes.get(4);
        notes.set(4,new ScoreNoteEvent(0,n.positionInMeasure(),1,0,1,n.pageY(),true,0,2));
        assertEquals(1,detect(page.clone()).size());
        assertTrue(repaired.get(notes.get(4)).tiedFromPrevious());
    }

    @Test public void continuousSecondaryBeamIsNotAHook() {
        draw(true,true,true,true);
        assertTrue(detect(page.clone()).isEmpty());
        assertTrue(repaired.isEmpty());
    }

    @Test public void staffRuleAloneIsNotAHook() {
        draw(true,false,false,true);
        assertTrue(detect(page.clone()).isEmpty());
        assertTrue(repaired.isEmpty());
    }

    @Test public void bothPlanesMustConfirmTheClosingRails() {
        draw(true,true,false,true);
        byte[] raw=page.clone();
        for (int y=77;y<=87;y++) Arrays.fill(raw,y*W+190,y*W+317,(byte)240);
        assertTrue(detect(raw).isEmpty());
        assertTrue(repaired.isEmpty());
    }

    @Test public void noRestMayBeInventedToCompleteTheBeat() {
        draw(false,true,false,true);
        assertTrue(detect(page.clone()).isEmpty());
        assertTrue(repaired.isEmpty());
    }

    @Test public void opposingVoicesAreNotNormalized() {
        draw(true,true,false,true);
        notes.set(7,notes.get(7).withStemDirection(-1));
        assertTrue(detect(page.clone()).isEmpty());
        assertTrue(repaired.isEmpty());
    }

    private ScoreNoteEvent mask(int x, int y, int beams) {
        var n=new ScoreNoteEvent(0,(x-50)/320f,5,0,1,(float)y/H,false,0,beams);
        for (int row=y-3;row<=y+3;row++)
            Arrays.fill(labels,row*W+x-3,row*W+x+4,OmrMeasurePostProcessor.NOTEHEAD);
        notes.add(n);
        return n;
    }

    private List<ScoreRestEvent> exchange(RawBeamedTwoBulbRests.AliasRelease release) {
        return RawBeamedTwoBulbRests.recoverOpeningDyadRests(List.of(), notes,
                List.of(new MeasureRegion(50f/W,370f/W,0,1)),labels,page,page.clone(),W,H,repaired,release);
    }

    @Test public void confirmsTheRestEvenWhenTheLowerBulbOwnsAMask() {
        draw(true,true,false,true);
        mask(61,100,0);
        var n=new ScoreNoteEvent(0,11f/320,5,0,1,100f/H,false,1,0);
        notes.set(notes.size()-1,n);
        assertEquals(1,exchange((q,g)->q==n).size());
        assertEquals(12,repaired.size());
    }

    @Test public void confirmsOnlyTheShortOpeningHook() {
        draw(true,true,false,true);
        var n=mask(113,82,2);
        assertEquals(1,exchange((q,g)->q==n).size());
        assertEquals(12,repaired.size());
    }

    @Test public void respectsAnExistingOwner() {
        draw(true,true,false,true);
        mask(61,100,0);
        assertTrue(exchange((q,g)->false).isEmpty());
        assertTrue(repaired.isEmpty());
    }

    @Test public void rejectsADisplacedHeadOrContinuousRail() {
        draw(true,true,false,true);
        mask(123,82,2);
        assertTrue(exchange((q,g)-> {fail(); return false;}).isEmpty());
        box(106,148,77,87);
        notes.remove(notes.size()-1);
        mask(113,82,2);
        assertTrue(exchange((q,g)-> {fail(); return false;}).isEmpty());
    }

    @Test public void clippedOpeningRestNeedsASeparateClef() {
        draw(true,true,false,true);
        var frame = new OmrMeasurePostProcessor.StaffRun(66,130,G,4,370,List.of(),0);
        assertEquals(79, OmrMeasurePostProcessor.protectOpeningSixteenth(labels,page,W,H,frame,31,79,90));
        for (int y=68; y<=128; y++) Arrays.fill(labels, y*W+12, y*W+42, OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertTrue(OmrMeasurePostProcessor.protectOpeningSixteenth(labels,page,W,H,frame,31,79,90)<61);
        assertEquals(79, OmrMeasurePostProcessor.protectOpeningSixteenth(labels,page,W,H,frame,31,79,81));
    }

    @Test public void preservesAnInsetRestWithoutExtendingAcrossTheClef() {
        draw(true,true,false,true);
        var frame = new OmrMeasurePostProcessor.StaffRun(66,130,G,4,370,List.of(),0);
        assertEquals(77,OmrMeasurePostProcessor.protectOpeningSixteenth(labels,page,W,H,frame,4,77,90));
        assertTrue(OmrMeasurePostProcessor.protectOpeningSixteenth(labels,page,W,H,frame,4,85,90)<61);
        assertEquals(85,OmrMeasurePostProcessor.protectOpeningSixteenth(labels,page,W,H,frame,35,85,90));
        assertEquals(85,OmrMeasurePostProcessor.protectOpeningSixteenth(labels,page,W,H,frame,4,85,130));
    }
    @Test public void clippedEighthRequiresTwoCompleteBulbsAndTheShortHook() {
        draw(true,true,false,true);
        var row = new MeasureRegion(50f/W,370f/W,.1f,1);
        var bars = List.of(new MeasureRegion(.5f,.9f,0,.1f),row);
        for (int j=0;j<notes.size();j++) {
            var n=notes.get(j);
            notes.set(j,new ScoreNoteEvent(1,n.positionInMeasure(),n.staffStep(),0,1,n.pageY(),false,0,
                    j==2 || j==3 ? 1:2));
        }
        var eighth = new ScoreRestEvent(1,19f/320,100f/H,26f/H,0,1,.5);
        var fixed=RawBeamedTwoBulbRests.recoverOpeningDyadRests(List.of(eighth),notes,bars,
                labels,page,page.clone(),W,H,repaired);
        assertEquals(1,fixed.size());
        assertEquals(.25,fixed.get(0).durationBeats(),0);
        box(106,148,77,87);
        assertEquals(List.of(eighth),RawBeamedTwoBulbRests.recoverOpeningDyadRests(List.of(eighth),notes,bars,
                labels,page,page.clone(),W,H,repaired));
    }

    @Test public void keepsARepeatedFilledFourthButNotAHollowTouch() {
        draw(true,true,false,true);
        var low=notes.get(1).withBeamAndStem(2,1,0).withLeadingRest(.25f);
        var high=notes.get(0).withBeamAndStem(2,1,0).withLeadingRest(.25f);
        var next=notes.get(2).withBeamAndStem(1,1,0);
        var region=new MeasureRegion(50f/W,370f/W,0,1);
        var chord=List.of(low,high,next,notes.get(3).withBeamAndStem(1,1,0));
        byte[] raw=page.clone();
        assertTrue(ArtificialHarmonics.filledOpeningFourth(low,high,chord,region,page,raw,W,H,G));
        assertFalse(ArtificialHarmonics.filledOpeningFourth(low,high,List.of(low,high),region,page,raw,W,H,G));
        for (int y=Y-2;y<=Y+2;y++) Arrays.fill(raw,y*W+X-3,y*W+X+4,(byte)240);
        assertFalse(ArtificialHarmonics.filledOpeningFourth(low,high,chord,region,page,raw,W,H,G));
    }

    @Test public void onlyASystemMarginCanClipTheRestBeforeAProvenHook() {
        draw(true, true, false, true);
        var bar = new MeasureRegion(71f/W, 370f/W, .2f, 1);
        var previous = new MeasureRegion(.5f, .9f, 0, .1f);
        var sameRow = new MeasureRegion(.05f, .15f, .2f, 1);
        for (int j = 0; j < notes.size(); j++) {
            var n = notes.get(j);
            float position = (n.positionInMeasure() * 320 - 21) / 299;
            notes.set(j, new ScoreNoteEvent(1, position, n.staffStep(), 0, 1, n.pageY(),
                    false, 0, j == 2 || j == 3 ? 1 : 2));
        }
        var fixed = RawBeamedTwoBulbRests.recoverOpeningDyadRests(List.of(), notes,
                List.of(previous, bar), labels, page, page.clone(), W, H, repaired);
        assertEquals(1, fixed.size());
        assertEquals(.25, fixed.get(0).durationBeats(), 0);
        assertTrue(fixed.get(0).positionInMeasure() >= 0);
        assertTrue(RawBeamedTwoBulbRests.recoverOpeningDyadRests(List.of(), notes,
                List.of(sameRow, bar), labels, page, page.clone(), W, H, repaired).isEmpty());
        box(106, 148, 77, 87);
        assertTrue(RawBeamedTwoBulbRests.recoverOpeningDyadRests(List.of(), notes,
                List.of(previous, bar), labels, page, page.clone(), W, H, repaired).isEmpty());
    }

    private void intactDyads() {
        draw(true, true, false, true);
        for (int i = 0; i < notes.size(); i++)
            notes.set(i, notes.get(i).withBeamAndStem(i == 2 || i == 3 ? 1 : 2, 1, 0));
    }

    @Test public void upperBulbCanOwnAnIsolatedMaskWithoutRewritingAnyShaft() {
        intactDyads();
        var suspect = mask(69, 84, 0);
        assertTrue(exchange((n, gap) -> false).isEmpty());
        var fixed = exchange((n, gap) -> n == suspect);
        assertEquals(1, fixed.size());
        assertEquals(.25, fixed.get(0).durationBeats(), 0);
        assertTrue(repaired.isEmpty());
    }

    @Test public void lowerBulbCanBorrowTheFollowingFlags() {
        intactDyads();
        var suspect = mask(61, 100, 2);
        assertEquals(1, exchange((n, gap) -> n == suspect).size());
        assertTrue(repaired.isEmpty());
    }

    @Test public void preserveGraceNotesAndRejectMasksAwayFromTheRest() {
        intactDyads();
        var suspect = mask(61, 100, 2);
        notes.set(notes.size() - 1, suspect.withArticulations(NoteOrnament.GRACE));
        assertTrue(exchange((n, gap) -> { fail(); return false; }).isEmpty());
        notes.set(notes.size() - 1, new ScoreNoteEvent(0, 17f/320, 3, 0, 1, 95f/H, false, 0, 2));
        assertTrue(exchange((n, gap) -> { fail(); return false; }).isEmpty());
    }

    @Test public void rejectInconsistentInkAndNeighboringHeads() {
        intactDyads();
        var suspect = mask(69, 84, 2);
        notes.set(notes.size() - 1, suspect.withStemDirection(1));
        assertTrue(exchange((n, gap) -> { fail(); return false; }).isEmpty());
        notes.set(notes.size() - 1, suspect);
        box(106, 148, 77, 87);
        assertTrue(exchange((n, gap) -> { fail(); return false; }).isEmpty());
    }

    private void endingWithStrokes(boolean both) {
        draw(true,true,false,false);
        notes.subList(6,notes.size()).clear();
        for (int j=0; j<6; j++) {
            var n = notes.get(j);
            if (j<4) n=n.withBeamAndStem(j<2 ? 2:1,1,0);
            else {
                n=n.withBeamAndStem(0,1,1);
                if (j==4 || both) n=n.withArticulations(NoteOrnament.withTremolo(0,2));
            }
            notes.set(j,n);
        }
        mask(61,100,2);
    }

    @Test public void strokePairClosesTheHookedRun() {
        endingWithStrokes(true);
        assertEquals(1,exchange((q,g)->q==notes.get(6)).size());
        assertTrue(repaired.isEmpty());
    }

    @Test public void incompleteStrokePairCannotReleaseAMask() {
        endingWithStrokes(false);
        assertTrue(exchange((q,g)->{ fail(); return false; }).isEmpty());
    }

    @Test public void mixedClosingRailNeedsBothGroupsOfInk() {
        draw(true,true,false,true);
        var row = new MeasureRegion(50f/W,370f/W,.1f,1);
        var bars = List.of(new MeasureRegion(.5f,.9f,0,.1f),row);
        for (int j=0;j<notes.size();j++) {
            var n=notes.get(j);
            notes.set(j,new ScoreNoteEvent(1,n.positionInMeasure(),n.staffStep(),0,1,n.pageY(),false,0,
                    j==2 || j==3 ? 1:2));
        }
        notes.set(5,notes.get(5).withBeamAndStem(1,1,0));
        var eighth = new ScoreRestEvent(1,19f/320,100f/H,26f/H,0,1,.5);
        var fixed=RawBeamedTwoBulbRests.recoverOpeningDyadRests(List.of(eighth),notes,bars,
                labels,page,page.clone(),W,H,repaired);
        assertEquals(1,fixed.size());
        assertEquals(.25,fixed.get(0).durationBeats(),0);
        assertEquals(2,repaired.get(notes.get(5)).beamCount());
        repaired.clear();
        for (int y=77;y<=87;y++) Arrays.fill(page,y*W+190,y*W+317,(byte)240);
        assertEquals(List.of(eighth),RawBeamedTwoBulbRests.recoverOpeningDyadRests(List.of(eighth),notes,bars,
                labels,page,page.clone(),W,H,repaired));
    }


    @Test public void openingRestAndHookDoNotDependOnTerminalChordTiming() {
        draw(true, true, false, false);
        notes.subList(6, notes.size()).clear();
        notes.set(1, notes.get(1).withBeamAndStem(2, 1, 0));
        notes.set(2, notes.get(2).withBeamAndStem(1, 1, 0));
        var start = List.copyOf(notes);
        var raw = page.clone();
        var bars = List.of(new MeasureRegion(50f/W, 370f/W, .16f, .90f));
        var found = RawBeamedTwoBulbRests.recoverOpeningDyadRests(
                List.of(), notes, bars, labels, page, raw, W, H, repaired);
        assertEquals(1, found.size());
        assertEquals(.25, found.get(0).durationBeats(), 0);
        assertEquals(start, notes);
        assertTrue(repaired.isEmpty());
        for (int y = 77; y <= 87; y++) Arrays.fill(raw, y*W+106, y*W+119, (byte)240);
        assertTrue(RawBeamedTwoBulbRests.recoverOpeningDyadRests(
                List.of(), notes, bars, labels, page, raw, W, H, repaired).isEmpty());
        raw = page.clone();
        for (int y = 80; y <= 88; y++) Arrays.fill(raw, y*W+65, y*W+74, (byte)240);
        assertTrue(RawBeamedTwoBulbRests.recoverOpeningDyadRests(
                List.of(), notes, bars, labels, page, raw, W, H, repaired).isEmpty());
    }

    @Test public void oneBlankRulePixelStillNeedsAnIsolatedShortHook() {
        Arrays.fill(page,(byte)245);
        box(74,110,55,61);
        box(76,77,55,101);
        box(75,86,67,74);
        box(53,68,70,70);
        box(90,120,70,70);
        byte[] raw=page.clone();
        assertTrue(RawBeamedTwoBulbRests.ruledOpeningHook(page,raw,W,H,70,115,105,12.92f,true));
        box(80,116,67,74);
        assertFalse(RawBeamedTwoBulbRests.ruledOpeningHook(page,page.clone(),W,H,70,115,105,12.92f,true));
        Arrays.fill(page,(byte)245);
        assertFalse(RawBeamedTwoBulbRests.ruledOpeningHook(raw,page,W,H,70,115,105,12.92f,true));
    }

    @Test public void clippedRestAcceptsAFaintButVisibleRuleOnTheClefSideOnly() {
        draw(true,true,false,false);
        var bars = List.of(new MeasureRegion(.5f,.9f,0,.1f), new MeasureRegion(69f/W,370f/W,.16f,.90f));
        var start = new ArrayList<ScoreNoteEvent>();
        for (int j=0; j<6; j++)
            start.add(new ScoreNoteEvent(1,(X+42*(j/2)-69)/301f,notes.get(j).staffStep(),0,1,
                    notes.get(j).pageY(),false,0)
                    .withBeamAndStem(j<2 ? 2 : 1,1,0));
        byte[] raw = page.clone();
        for (int y=81; y<=83; y++) Arrays.fill(raw,y*W+85,y*W+105,(byte)141);
        var found = RawBeamedTwoBulbRests.recoverOpeningDyadRests(
                List.of(),start,bars,labels,page,raw,W,H,repaired);
        assertEquals(1,found.size());
        assertEquals(.25,found.get(0).durationBeats(),0);
        for (int y=81; y<=83; y++) Arrays.fill(raw,y*W+85,y*W+105,(byte)240);
        assertTrue(RawBeamedTwoBulbRests.recoverOpeningDyadRests(
                List.of(),start,bars,labels,page,raw,W,H,repaired).isEmpty());
    }
}
