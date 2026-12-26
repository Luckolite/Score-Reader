// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import org.junit.Test;

public class MixedBeamEndingTest {
    private static final int W = 340, H = 224, A = 46, B = 86, C = 126, Y = 49, GAP = 16;
    private final byte[] gray = new byte[W * H], raw = new byte[gray.length], labels = new byte[gray.length];

    private void mark(int x, int y, byte label, int level) {
        int at = y * W + x;
        gray[at] = raw[at] = (byte) level;
        labels[at] = label;
    }

    private void rail(int left, int right, int row, int shade) {
        for (int x = left; x <= right; x++)
            for (int y = row - 3; y <= row + 3; y++) mark(x, y, OmrMeasurePostProcessor.SYMBOL, shade);
    }

    private void draw(int tilt) {
        Arrays.fill(raw, (byte) 235);
        Arrays.fill(gray, (byte) 225);
        Arrays.fill(labels, (byte) 0);
        for (int x : new int[] {A, B, C}) {
            for (int y = Y; y <= Y + 51; y++)
                for (int t = -1; t <= 1; t++)
                    mark(x + t + tilt * ((y - Y) / 9), y, OmrMeasurePostProcessor.STEM_OR_REST, 85);
            for (int dx = -5; dx <= 5; dx++)
                for (int dy = -5; dy <= 5; dy++)
                    if (dx * dx + dy * dy <= 27) mark(x + dx, Y + dy, OmrMeasurePostProcessor.NOTEHEAD, 70);
        }
        rail(A + tilt * 5, C + tilt * 5, Y + 50, 70);
        rail(B + tilt * 4, C + tilt * 4, Y + 37, 70);
    }

    private boolean proves() {
        return EnsembleBeamThickness.mixedEnding(labels, gray, raw, W, H, A, Y, B, Y, C, Y, GAP);
    }

    @Test public void bothInclinationsAndVerticalShafts() {
        for (int tilt = -1; tilt <= 1; tilt++) {
            draw(tilt);
            assertTrue(proves());
        }
    }

    @Test public void disconnectedShaftAndOnePlaneBreakVeto() {
        draw(1);
        for (int x = B - 8; x <= B + 8; x++) raw[(Y + 22) * W + x] = -1;
        assertFalse(proves());
        draw(-1);
        for (int y = Y + 30; y <= Y + 44; y++) gray[y * W + B + 18] = -1;
        assertFalse(proves());
    }

    @Test public void extraRailsAndPaleHooksVeto() {
        draw(0);
        rail(A - 22, A, Y + 37, 75);
        assertFalse(proves());
        draw(0);
        rail(B, C, Y + 25, 150);
        assertFalse(proves());
        draw(0);
        rail(C, C + 23, Y + 37, 150);
        assertFalse(proves());
        draw(0);
        rail(C, C + 23, Y + 50, 70);
        assertFalse(proves());
    }

    @Test public void noBridgeAcrossFusedBandOrUnsupportedInk() {
        draw(0);
        rail(B, C, Y + 44, 75);
        assertFalse(proves());
        draw(0);
        Arrays.fill(labels, (byte) 0);
        assertFalse(proves());
    }

    @Test public void aDarkCrownRequiresAFullBodyOnBothPlanes() {
        draw(0);
        assertEquals(-1, EnsembleBeamThickness.bodyBelowCap(gray, raw, W, H, B, Y - 4, GAP));
        for (int dx = -7; dx <= 7; dx++)
            for (int dy = -7; dy <= 7; dy++)
                if (dx * dx + dy * dy <= 49)
                    mark(B + dx, Y + dy, OmrMeasurePostProcessor.SYMBOL, 70);
        assertEquals(Y, EnsembleBeamThickness.bodyBelowCap(gray, raw, W, H, B, Y - 4, GAP));
        assertEquals(-1, EnsembleBeamThickness.bodyBelowCap(gray, raw, W, H, B, Y, GAP));
        raw[Y * W + B] = (byte) 240;
        assertEquals(-1, EnsembleBeamThickness.bodyBelowCap(gray, raw, W, H, B, Y - 4, GAP));
    }

    private void risingPair() {
        Arrays.fill(raw,(byte)235);
        Arrays.fill(gray,(byte)230);
        Arrays.fill(labels,(byte)0);
        for (int i = 0; i < 2; i++) {
            int x = A + i*48, y = Y - i*8;
            for (int v = y; v <= Y + 40 - i*14; v++) mark(x,v,OmrMeasurePostProcessor.SYMBOL,65);
            for (int dx = -8; dx <= 8; dx++) for (int dy = -7; dy <= 7; dy++)
                if (dx*dx + dy*dy <= 55) mark(x+dx,y+dy,OmrMeasurePostProcessor.NOTEHEAD,65);
        }
        for (int i = 0; i <= 48; i++) {
            int y = Y + 40 - Math.round(14f*i/48);
            for (int dy = -4; dy <= 4; dy++)
                mark(A+i,y+dy,i < 10 ? OmrMeasurePostProcessor.NOTEHEAD : OmrMeasurePostProcessor.SYMBOL,65);
        }
    }

    private boolean corner() {
        return EnsembleBeamThickness.risingCorner(labels,gray,raw,W,H,A,Y,A+48,Y-8,A+5,Y+40,GAP);
    }

    @Test public void cornerNeedsTwoBodiesAndBothShafts() {
        risingPair();
        assertTrue(corner());
        raw[(Y+13)*W+A] = (byte)230;
        assertFalse(corner());
        risingPair();
        gray[(Y+13)*W+A+48] = (byte)230;
        assertFalse(corner());
        risingPair();
        for (int dy = -8; dy <= 8; dy++)
            for (int dx = -8; dx <= 8; dx++)
                if (dx != 0) raw[(Y-8+dy)*W+A+48+dx] = (byte)230;
        assertFalse(corner());
    }

    @Test public void conflictingOrInterruptedRailVetoesOwnership() {
        risingPair();
        for (int dx = 21; dx <= 28; dx++) mark(A+dx,Y+20,OmrMeasurePostProcessor.SYMBOL,65);
        assertFalse(corner());
        risingPair();
        for (int dy = 20; dy <= 40; dy++) raw[(Y+dy)*W+A+21] = (byte)230;
        assertFalse(corner());
    }

    private void drawFlag() {
        Arrays.fill(gray, (byte)230);
        Arrays.fill(raw, (byte)235);
        Arrays.fill(labels,(byte)0);
        for (int dx = -7; dx <= 7; dx++) for (int dy = -7; dy <= 7; dy++)
            if (dx*dx+dy*dy <= 49) mark(A+dx,Y+dy,OmrMeasurePostProcessor.NOTEHEAD,65);
        for (int v = 4; v <= 36; v++) mark(A-1,Y+v,OmrMeasurePostProcessor.SYMBOL,65);
        for (int dx = 0; dx <= 24; dx++) {
            int base = Y + 46 - Math.round(.07f*(dx-12)*(dx-12));
            for (int dy = 0; dy < 3; dy++) mark(A+dx,base-dy,OmrMeasurePostProcessor.SYMBOL,65);
        }
    }

    @Test public void flagNeedsAnOpenReturnAndAnAttachedShaft() {
        drawFlag();
        assertTrue(EnsembleBeamThickness.returnedFlag(labels, gray, raw, W, H, A, Y, GAP));
        raw[(Y+18)*W+A-1] = (byte)235;
        assertFalse(EnsembleBeamThickness.returnedFlag(labels, gray, raw, W, H, A, Y, GAP));
        drawFlag();
        for (int u = A+14; u <= A+25; u++) for (int v = Y+25; v <= Y+48; v++)
            gray[v*W+u] = (byte)235;
        assertFalse(EnsembleBeamThickness.returnedFlag(labels, gray, raw, W, H, A, Y, GAP));
        drawFlag();
        mark(A+13,Y+33,OmrMeasurePostProcessor.SYMBOL,65);
        assertFalse(EnsembleBeamThickness.returnedFlag(labels, gray, raw, W, H, A, Y, GAP));
    }

    private void broadHeads() {
        draw(1);
        for (int x : new int[]{A,B,C})
            for (int dx = -7; dx <= 7; dx++) for (int dy = -7; dy <= 7; dy++)
                if (dx*dx + dy*dy <= 49) mark(x+dx,Y+dy,OmrMeasurePostProcessor.NOTEHEAD,65);
    }

    private boolean compact() {
        return EnsembleBeamThickness.compactEnding(labels,gray,raw,W,H,A,Y,B,Y,C,Y,GAP);
    }

    @Test public void compactMixedEndingNeedsEveryBodyAndNoOtherRail() {
        broadHeads();
        assertTrue(compact());
        rail(B,C,Y+25,150);
        assertFalse(compact());
        broadHeads();
        for (int dx = -7; dx <= 7; dx++) raw[Y*W+B+dx] = (byte)225;
        assertFalse(compact());
        draw(1);
        assertFalse(compact());
    }

    private boolean single() {
        return EnsembleBeamThickness.singleSpan(labels,gray,raw,W,H,A,Y,A+48,Y-8,GAP);
    }

    @Test public void singleAttackPairRejectsPaleBranchAndDetachedShaft() {
        risingPair();
        assertTrue(single());
        rail(A+12,A+18,Y+21,150);
        assertFalse(single());
        risingPair();
        raw[(Y+13)*W+A] = (byte)230;
        assertFalse(single());
    }

    @Test public void doNotDiscardAFullHeadAtABeamTip() {
        risingPair();
        assertTrue(EnsembleBeamThickness.weakMask(labels,W,H,A+5,Y+40,GAP));
        assertFalse(EnsembleBeamThickness.weakMask(labels,W,H,A,Y,GAP));
    }

    @Test public void paleDotHasDepthUnlikeAStaffLine() {
        risingPair();
        for (int dx = 12; dx < 34; dx++) for (int dy = -6; dy <= -5; dy++)
            mark(A+dx,Y+dy,OmrMeasurePostProcessor.SYMBOL,140);
        assertFalse(EnsembleBeamThickness.strongDot(labels,gray,raw,W,H,A,Y,GAP));
        for (int dx = 16; dx <= 20; dx++) for (int dy = -2; dy <= 2; dy++)
            mark(A+dx,Y+dy,OmrMeasurePostProcessor.SYMBOL,155);
        assertTrue(EnsembleBeamThickness.strongDot(labels,gray,raw,W,H,A,Y,GAP));
    }

    private ScorePageInterpretation review(ScorePageInterpretation page) {
        var staves = java.util.List.of(
                new PlayingTechniqueDetector.Staff(Y-40,Y+24,GAP,0,3),
                new PlayingTechniqueDetector.Staff(Y+32,Y+96,GAP,1,3),
                new PlayingTechniqueDetector.Staff(Y+104,Y+168,GAP,2,3));
        return EnsembleBeamThickness.closedGroups(page,labels,gray,raw,W,H,staves);
    }

    @Test public void fullRowRequiresMatchingMeterAndNoSecondBranch() {
        broadHeads();
        for (int x : new int[]{176,224}) {
            for (int v = Y; v <= Y+40; v++) mark(x,v,OmrMeasurePostProcessor.STEM_OR_REST,70);
            for (int dx = -7; dx <= 7; dx++) for (int dy = -7; dy <= 7; dy++)
                if (dx*dx + dy*dy <= 49) mark(x+dx,Y+dy,OmrMeasurePostProcessor.NOTEHEAD,65);
        }
        rail(176,224,Y+40,70);
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        int i = 0;
        for (int x : new int[]{A,B,C,176,224}) {
            int beams = new int[]{1,2,2,1,0}[i++];
            notes.add(new ScoreNoteEvent(0,(x-20)/300f,3,0,3,Y/(float)H,false,0,beams));
        }
        var page = new ScorePageInterpretation(java.util.List.of(new MeasureRegion(
                20f/W,320f/W,.02f,.98f)),notes).withMeterChanges(java.util.List.of(new ScoreMeterChange(0,2,4)));
        var corrected = review(page);
        assertEquals(1,corrected.notes().get(4).beamCount());
        assertEquals(-1,corrected.notes().get(4).stemDirection());
        var other = page.withMeterChanges(java.util.List.of(new ScoreMeterChange(0,3,4)));
        assertSame(other,review(other));
        rail(189,203,Y+24,150);
        assertSame(page,review(page));
    }

    private void longPair(boolean opposed) {
        Arrays.fill(raw,(byte)230);
        Arrays.fill(gray,(byte)225);
        int y=opposed?Y+64:Y+8;
        int beam=opposed?Y+32:Y+56;
        for (int v=Y;v<=beam;v++) mark(A,v,OmrMeasurePostProcessor.STEM_OR_REST,70);
        for (int v=Math.min(y,beam);v<=Math.max(y,beam);v++)
            mark(B,v,OmrMeasurePostProcessor.STEM_OR_REST,70);
        for(int dx=-7;dx<=7;dx++) for(int dy=-7;dy<=7;dy++) if(dx*dx+dy*dy<=49) {
            mark(A+dx,Y+dy,OmrMeasurePostProcessor.NOTEHEAD,65);
            mark(B+dx,y+dy,OmrMeasurePostProcessor.NOTEHEAD,65);
        }
        rail(A,B,beam,65);
    }

    private boolean span(boolean opposed) {
        return EnsembleBeamThickness.longSpan(gray,raw,W,H,A,Y,B,Y+(opposed?64:8),GAP,opposed);
    }

    @Test public void opposedTailNeedsUnbrokenStemAndNoHookOnEitherSide() {
        longPair(true);
        assertTrue(span(true));
        gray[(Y+49)*W+B]=(byte)235;
        assertFalse(span(true));
        longPair(true);
        rail(A+12,A+21,Y+19,150);
        assertFalse(span(true));
        longPair(false);
        assertTrue(span(false));
        raw[(Y+21)*W+A]=(byte)235;
        assertFalse(span(false));
    }

    private ScorePageInterpretation barWithRun(int beats,int beams) {
        var notes=java.util.List.of(
                new ScoreNoteEvent(1,(A-20)/300f,3,0,3,Y/(float)H,false,0,beams),
                new ScoreNoteEvent(1,(B-20)/300f,2,0,3,(Y+8)/(float)H,false,0,1),
                new ScoreNoteEvent(1,.39f,4,0,3,Y/(float)H,false,0,0,2,2),
                new ScoreNoteEvent(1,.84f,5,0,3,Y/(float)H,false,0,0,2,1));
        var bars=java.util.List.of(new MeasureRegion(0,20f/W,.02f,.98f),
                new MeasureRegion(20f/W,320f/W,.02f,.98f));
        return new ScorePageInterpretation(bars,notes).withMeterChanges(
                java.util.List.of(new ScoreMeterChange(0,beats,4)));
    }

    private ScorePageInterpretation interpretRun(ScorePageInterpretation score) {
        var staves=java.util.List.of(
                new PlayingTechniqueDetector.Staff(Y-40,Y+24,GAP,0,3),
                new PlayingTechniqueDetector.Staff(Y+32,Y+96,GAP,1,3),
                new PlayingTechniqueDetector.Staff(Y+104,Y+168,GAP,2,3));
        return EnsembleBeamThickness.completeSingleRun(score,gray,raw,W,H,staves);
    }

    @Test public void mixedValuesNeedFullBarAgreementAndIndependentInk() {
        longPair(false);
        var input=barWithRun(4,2);
        var fixed=interpretRun(input);
        assertEquals(1,fixed.notes().get(0).beamCount());
        assertEquals(1,fixed.notes().get(1).beamCount());
        assertEquals(input.notes().subList(2,4),fixed.notes().subList(2,4));
        var wrongMeter=barWithRun(3,2);
        assertSame(wrongMeter,interpretRun(wrongMeter));
        var uniform=barWithRun(4,1);
        assertSame(uniform,interpretRun(uniform));
        rail(A,B,Y+43,60);
        assertSame(input,interpretRun(input));
    }
}
