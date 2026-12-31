// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class EntranceSplitRhythmTest {
    private final List<MeasureRegion> bars = List.of(
            new MeasureRegion(.08f, .45f, .07f, .36f),
            new MeasureRegion(.46f, .93f, .07f, .36f),
            new MeasureRegion(.09f, .16f, .52f, .95f),
            new MeasureRegion(.17f, .75f, .52f, .95f));
    private final List<ScoreNoteEvent> notes = new ArrayList<>();
    private final List<ScoreRestEvent> rests = new ArrayList<>();
    private final ScoreNoteEvent pickup = attack(2, .41f, 0, 3);

    private static ScoreNoteEvent attack(int bar, float position, int staff, int count) {
        return new ScoreNoteEvent(bar,position,4,staff,count,.15f,false,0,1).withBeamAndStem(1,-1,0);
    }

    public EntranceSplitRhythmTest() {
        for (int slot = 0; slot < 7; slot++) {
            float position = .06f + slot * .135f;
            notes.add(attack(1,position,0,2));
            notes.add(attack(1,position,1,2));
        }
        notes.add(pickup);
        for (int staff = 0; staff < 3; staff++) notes.add(attack(3,.1f,staff,3));
        rests.add(new ScoreRestEvent(2,.3f,.71f,.02f,1,3,.5));
    }

    private ScorePageInterpretation score() {
        return new ScorePageInterpretation(bars,notes,1,List.of(),List.of(),
                List.of(new ScoreMeterChange(0,4,4)),rests);
    }

    @Test public void twoComplementaryRegionsKeepTheirOwnStaffRosters() {
        var score = score();
        assertEquals(Map.of(1,3.5,2,.5), RepeatSplitRhythm.spans(score, i -> 4));
        assertEquals(0,ScoreNoteTiming.beatInMeasure(pickup,score.notes(),.5f),0);
        assertEquals(4,score.meterChanges().get(0).numerator());
        assertEquals(2,score.notes().get(0).staffCount());
        assertEquals(3,pickup.staffCount());
    }

    @Test public void aRealFollowingAttackOrRestVetoesShortening() {
        notes.add(attack(2,.8f,0,3));
        assertTrue(RepeatSplitRhythm.spans(score(), i -> 4).isEmpty());
        notes.remove(notes.size()-1);
        rests.add(new ScoreRestEvent(2,.78f,.58f,.02f,0,3,.5));
        assertTrue(RepeatSplitRhythm.spans(score(), i -> 4).isEmpty());
    }

    @Test public void incompleteSupportOrChangedMeterDoesNotQualify() {
        assertTrue(RepeatSplitRhythm.spans(score(), i -> i == 2 ? 3 : 4).isEmpty());
        notes.remove(5);
        assertTrue(RepeatSplitRhythm.spans(score(), i -> 4).isEmpty());
    }

    @Test public void aFullValueOnTheLastEighthDoesNotFit() {
        notes.set(13,notes.get(13).withBeamAndStem(0,-1,1));
        assertTrue(RepeatSplitRhythm.spans(score(), i -> 4).isEmpty());
    }

    @Test public void aSustainedIndependentVoiceMustFitTheSameBoundary() {
        notes.add(attack(1,.87f,0,2).withBeamAndStem(0,1,1));
        assertTrue(RepeatSplitRhythm.spans(score(), i -> 4).isEmpty());
    }

    @Test public void anEdgeRestRequiresAPlainBarlineInBothImages() {
        int w = 1000, h = 600;
        byte[] ink = new byte[w*h];
        java.util.Arrays.fill(ink, (byte) 230);
        for (int y = 326; y < 375; y++) ink[y*w + 153] = 20;
        notes.set(14,pickup.withFollowingRest(.5f));
        rests.add(new ScoreRestEvent(2,.90f,350f/h,.04f,0,3,.5));
        var source = score();
        var row = List.of(new PlayingTechniqueDetector.Staff(64,112,12,0,2));
        var revised = SystemEntrance.normalize(source,ink,ink.clone(),w,h,row);
        assertEquals(1,revised.rests().size());
        assertEquals(2,source.rests().size());
        assertEquals(0,revised.notes().get(14).followingRestBeats(),0);
        var broken = ink.clone();
        for (int y = 344; y <= 356; y++) broken[y*w + 153] = (byte) 230;
        assertSame(source,SystemEntrance.normalize(source,ink,broken,w,h,row));
    }

    @Test public void aDetachedDotCannotBeMistakenForAFlag() {
        int w = 1000, h = 600;
        byte[] ink = new byte[w*h];
        java.util.Arrays.fill(ink, (byte) 230);
        for (int y = 74; y <= 86; y++)
            java.util.Arrays.fill(ink,y*w + 887,y*w + 890,(byte) 20);
        notes.add(attack(1,.87f,0,2).withBeamDotsAndStem(1,1,1,0));
        var source = score();
        var row = List.of(new PlayingTechniqueDetector.Staff(64,112,12,0,2));
        var revised = SystemEntrance.normalize(source,ink,ink.clone(),w,h,row);
        assertEquals(0,revised.notes().get(notes.size()-1).augmentationDots());
        var dotted = ink.clone();
        for (int y = 83; y <= 86; y++)
            java.util.Arrays.fill(dotted,y*w + 882,y*w + 885,(byte) 20);
        assertSame(source,SystemEntrance.normalize(source,ink,dotted,w,h,row));
    }

    private static ScorePageInterpretation pairedBreak() {
        var boxes = List.of(new MeasureRegion(.05f,.32f,.1f,.5f),
                new MeasureRegion(.34f,.44f,.1f,.5f),new MeasureRegion(.46f,.52f,.1f,.5f),
                new MeasureRegion(.54f,.85f,.1f,.5f));
        var chord = List.of(attack(1,.32f,0,2).withBeamAndStem(0,1,1).withFollowingRest(.5f),
                attack(1,.34f,1,2).withBeamAndStem(0,1,1).withFollowingRest(.5f),
                attack(2,.20f,0,2).withBeamAndStem(1,1,0));
        var silence = List.of(new ScoreRestEvent(1,.82f,.12f,.02f,0,2,.5),
                new ScoreRestEvent(1,.84f,.30f,.02f,1,2,.5),new ScoreRestEvent(2,.2f,.30f,.02f,1,2,.5));
        return new ScorePageInterpretation(boxes,chord,1,List.of(),List.of(),List.of(new ScoreMeterChange(0,2,4)),silence)
                .withPlaybackDirections(List.of(new ScorePlaybackDirection(3, ScorePlaybackDirection.Kind.REPEAT_START)));
    }

    @Test public void complementaryEighthBeforeRepeatKeepsTwoPhysicalBars() {
        var page = pairedBreak();
        assertEquals(Map.of(1,1.5,2,.5), RepeatSplitRhythm.spans(page, i -> 2));
        for (var n : page.notes())
            assertEquals(0, ScoreNoteTiming.beatInMeasure(n, page.notes(), n.measureIndex() == 1 ? 1.5f : .5f), .0001);
        assertTrue(RepeatSplitRhythm.spans(page.withPlaybackDirections(List.of()), i -> 2).isEmpty());
        assertTrue(RepeatSplitRhythm.spans(page.withRests(page.rests().subList(1,3)), i -> 2).isEmpty());
        assertTrue(RepeatSplitRhythm.spans(page, i -> 3).isEmpty());
    }

    @Test public void compactLastColumnRequiresAllStavesAndNoSilence() {
        var notes = List.of(attack(2,.30f,0,3), attack(2,.38f,1,3), attack(2,.44f,2,3));
        var boxes = List.of(new MeasureRegion(.04f,.32f,.1f,.5f),new MeasureRegion(.34f,.72f,.1f,.5f),
                new MeasureRegion(.74f,.86f,.1f,.5f));
        var page = new ScorePageInterpretation(boxes,notes);
        assertTrue(SystemEntrance.closingColumn(page,2));
        assertFalse(SystemEntrance.closingColumn(page.withRests(List.of(new ScoreRestEvent(2,.81f,.3f,.02f,1,3,.5))),2));
        assertTrue(SystemEntrance.synchronizedAttack(notes,2));
        assertFalse(SystemEntrance.synchronizedAttack(notes.subList(0,2),2));
        try (var clock = ScoreNoteTiming.beginTimingSession(page)) {
            for (var n : notes) assertEquals(0, ScoreNoteTiming.beatInMeasure(n,notes,2), .0001);
        }
    }

    @Test public void terminalChordCanFollowTiltOnlyWhenEveryHeadAgreesInBothImages() {
        int width = 1200, height = 300, floor = 180, gap = 14;
        var box = new MeasureRegion(.84f, .91f, .05f, .96f);
        var staff = new PlayingTechniqueDetector.Staff(162, 218, gap, 1, 3);
        byte[] ink = new byte[width * height];
        java.util.Arrays.fill(ink, (byte) 255);
        byte[] blank = ink.clone();
        for (int k = 0; k < 5; k++) {
            int y = floor - gap * k;
            java.util.Arrays.fill(ink, y * width + 910, y * width + 1150, (byte) 0);
            java.util.Arrays.fill(ink, (y + 1) * width + 910, (y + 1) * width + 1150, (byte) 0);
        }
        var heads = new ArrayList<ScoreNoteEvent>();
        for (int step : new int[]{-1, 2, 5}) {
            heads.add(new ScoreNoteEvent(0, .36f, step, 1, 3, (floor - step * gap / 2f) / height, false, 0, 0));
        }
        var owners = List.of(0, 1, 2);
        assertTrue(SystemEntrance.terminalRules(heads, owners, box, ink, ink.clone(), width, height, staff));
        assertFalse(SystemEntrance.terminalRules(heads, owners, box, ink, blank, width, height, staff));
        assertFalse(SystemEntrance.terminalRules(heads, owners, box, ink, ink.clone(), width, height,
                new PlayingTechniqueDetector.Staff(220, 276, gap, 1, 3)));
        heads.set(2, new ScoreNoteEvent(0, .36f, 6, 1, 3, heads.get(2).pageY(), false, 0, 0));
        assertFalse(SystemEntrance.terminalRules(heads, owners, box, ink, ink.clone(), width, height, staff));
    }
}
