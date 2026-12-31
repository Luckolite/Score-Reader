// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class StaffRestSilhouetteTest {
    private static final int W = 440, H = 300;
    private static final float GAP = 14;
    private static final List<SixteenthRestDetector.Staff> STAFFS = List.of(
            new SixteenthRestDetector.Staff(80, 136, GAP, 0, 2),
            new SixteenthRestDetector.Staff(200, 256, GAP, 1, 2));
    private static final List<MeasureRegion> BARS = List.of(new MeasureRegion(0, 1, 0, 1));

    @Test public void isolatedLeadingNoteAliasYieldsToBothPrintedRestBulbsAndTail() {
        var notes = notes(2);
        byte[] ink = ink(true);
        var found = StaffRestSilhouette.find(notes, List.of(), BARS, STAFFS, ink, ink.clone(), W, H);
        assertEquals(found.toString(), 1, found.size());
        assertEquals(.25, found.get(0).rest().durationBeats(), 0);
        assertSame(notes.get(0), found.get(0).aliases().get(0));
        assertEquals(0, found.get(0).rest().staffIndex());
    }

    @Test public void requiresTheSameTwoBulbShapeInBothRastersAndLeadingDoubleBeam() {
        byte[] ink = ink(true), incomplete = ink(false);
        assertFalse(StaffRestSilhouette.find(notes(2), List.of(), BARS, STAFFS, ink, incomplete, W, H)
                .stream().anyMatch(c -> c.rest().durationBeats() == .25));
        assertFalse(StaffRestSilhouette.find(notes(1), List.of(), BARS, STAFFS, ink, ink.clone(), W, H)
                .stream().anyMatch(c -> c.rest().durationBeats() == .25));
    }

    private static List<ScoreNoteEvent> notes(int beams) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(0, 71 / (float) W, 3, 0, 2, 113 / (float) H, false, 0, 1));
        for (int x : new int[] {111, 146, 181})
            notes.add(new ScoreNoteEvent(0, x / (float) W, -1, 0, 2, 145 / (float) H, false, 0, beams)
                    .withStemDirection(1));
        return notes;
    }

    private static byte[] ink(boolean bothBulbs) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int y : new int[] {80, 94, 108, 122, 136, 200, 214, 228, 242, 256})
            for (int x = 12; x <= 427; x++) gray[y * W + x] = 0;
        for (int y = 96; y <= 133; y++) {
            int x = (int) Math.round(83 - (y - 99) * .23);
            for (int d = 0; d <= 2; d++) gray[y * W + x + d] = 0;
        }
        oval(gray, 75, 99, 5, 4);
        if (bothBulbs) oval(gray, 72, 113, 5, 4);
        for (int x : new int[] {111, 146, 181}) {
            oval(gray, x, 145, 9, 7);
            for (int y = 84; y <= 145; y++) gray[y * W + x + 8] = 0;
        }
        for (int y : new int[] {84, 91}) for (int x = 119; x <= 189; x++)
            for (int dy = -1; dy <= 1; dy++) gray[(y + dy) * W + x] = 0;
        return gray;
    }

    private static void oval(byte[] gray, int x, int y, int rx, int ry) {
        for (int dy = -ry; dy <= ry; dy++) for (int dx = -rx; dx <= rx; dx++)
            if ((double) dx * dx / (rx * rx) + (double) dy * dy / (ry * ry) <= 1)
                gray[(y + dy) * W + x + dx] = 0;
    }
    private static byte[] patternedRests(int mode) {
        byte[] paper=new byte[W*H];
        Arrays.fill(paper,(byte)246);
        for(int y=80;y<=136;y+=14) Arrays.fill(paper,y*W,y*W+W,(byte)62);
        for (int m=0;m<3;m++) {
            int x=70+m*144;
            if (m==1 && mode==1) {
                oval(paper,x-2,98,5,4);
                oval(paper,x-5,112,5,4);
                for(int j=0;j<37;j++) {
                    int start=(94+j)*W+x+6-j/4;
                    Arrays.fill(paper,start,start+2,(byte)45);
                }
                continue;
            }
            if (m==1 && mode==2) continue;
            for (int j=0;j<42;j++) {
                int u=j<11?j-5:j<20?15-j:j<28?j-25:j<32?2:Math.max(-5,j-45);
                int r=j<7?1:j<18?4:j<25?2:j<32?6:2;
                oval(paper,x+u,87+j,r,1);
            }
        }
        return paper;
    }

    @Test public void aTallSixteenthNeedsTwoIndependentQuarterCopiesAndTheSamePulse() {
        var bars=new ArrayList<MeasureRegion>();
        var notes=new ArrayList<ScoreNoteEvent>();
        var rests=new ArrayList<ScoreRestEvent>();
        for (int m=0;m<3;m++) {
            bars.add(new MeasureRegion((m*144f)/W,(m*144f+140)/W,51f/H,165f/H));
            notes.add(new ScoreNoteEvent(m,.17f,3,0,1,110f/H,false).withBeamAndStem(0,1,1));
            rests.add(new ScoreRestEvent(m,.5f,108f/H,42f/H,0,1,m==1?.25:1));
        }
        var image=patternedRests(0);
        var fixed=StaffRestSilhouette.repeatedQuarters(rests,notes,bars,image,image.clone(),W,H);
        assertEquals(1,fixed.get(1).durationBeats(),0);
        assertSame(fixed,StaffRestSilhouette.repeatedQuarters(fixed,notes,bars,image,image.clone(),W,H));
        for (int mode=1;mode<=2;mode++) {
            var control=patternedRests(mode);
            assertSame(rests,StaffRestSilhouette.repeatedQuarters(rests,notes,bars,image,control,W,H));
            assertSame(rests,StaffRestSilhouette.repeatedQuarters(rests,notes,bars,control,control.clone(),W,H));
        }
        notes.set(0,notes.get(0).withBeamAndStem(1,1,0));
        assertSame(rests,StaffRestSilhouette.repeatedQuarters(rests,notes,bars,image,image.clone(),W,H));
    }

    @Test public void terminalHookRequiresTheSameQuarterOnBothPlanes() {
        byte[] ink = patternedRests(0);
        assertNotNull(StaffRestSilhouette.terminalTurn(ink, ink.clone(), W, H, 208, 122, GAP));
        assertNull(StaffRestSilhouette.terminalTurn(ink, patternedRests(1), W, H, 208, 122, GAP));
        assertNull(StaffRestSilhouette.terminalTurn(ink, patternedRests(2), W, H, 208, 122, GAP));
        assertNull(StaffRestSilhouette.terminalTurn(ink, ink, W, H, 208, 122, GAP));
    }

    @Test public void splitQuarterNeedsTheLowerTurnAndBothLocalStaffFrames() {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 237);
        for (int y = 80; y <= 136; y += 14)
            for (int dy = 0; dy < 2; dy++)
                Arrays.fill(gray, (y + dy) * W + 12, (y + dy) * W + 427, (byte) 18);
        for (int j = 0; j < 34; j++) {
            int x = j < 8 ? 98 + j : j < 18 ? 106 - (j - 8) : j < 24 ? 96 + j - 18 : 98;
            int radius = j < 4 || j > 30 ? 1 : j < 18 ? 4 : 3;
            Arrays.fill(gray, (92 + j) * W + x - radius, (92 + j) * W + x + radius + 1, (byte) 12);
        }
        oval(gray, 98, 117, 6, 4);
        byte[] dark = gray.clone();
        for (int i = 0; i < dark.length; i++) if ((dark[i] & 255) > 150) dark[i] = (byte) 143;
        assertEquals(108, StaffRestSilhouette.registeredQuarter(gray, dark, W, H, 100, 119, GAP), 1.2f);
        assertTrue(Float.isNaN(StaffRestSilhouette.registeredQuarter(gray, gray, W, H, 100, 119, GAP)));
        Arrays.fill(dark, (byte) 143);
        assertTrue(Float.isNaN(StaffRestSilhouette.registeredQuarter(gray, dark, W, H, 100, 119, GAP)));
    }

    @Test public void narrowMasksNeedAnUnflaggedPairedPulseAndNoProtectedOwner() throws Exception {
        int w = 520, h = 320;
        byte[] paper = new byte[w * h];
        Arrays.fill(paper, (byte) 234);
        var c = Class.forName(OmrScoreInterpreter.class.getName()+"$Component").getDeclaredConstructors()[0];
        var d = Class.forName(OmrScoreInterpreter.class.getName()+"$DetectedNote").getDeclaredConstructors()[0];
        c.setAccessible(true);
        d.setAccessible(true);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("registeredQuarterColumns", List.class, List.class,
                List.class, List.class, CompactRestArbitration.class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        List<Object> heads = new ArrayList<>(), joined = new ArrayList<>();
        List<ScoreNoteEvent> events = new ArrayList<>();
        for (int x = 70; x <= 400; x += 110) for (int staff = 0; staff < 2; staff++) {
            if (staff == 1 && x == 70) continue;
            int y = 62 + staff * 140;
            for (int yy = y; yy < y + 55; yy++)
                Arrays.fill(paper, yy * w + x - 11, yy * w + x - 8, (byte) 15);
            var head = c.newInstance(295, x-10, x+10, y-8, y+8, (float)x, (float)y);
            var event = new ScoreNoteEvent(0, x/(float)w, 6, staff, 2).withBeamAndStem(x == 70 ? 1 : 0, -1,
                    x == 70 ? 0 : 1);
            heads.add(head);
            events.add(event);
            joined.add(d.newInstance(event, head, 16f));
        }
        Object chip = c.newInstance(91, 54, 65, 90, 100, 60f, 95f);
        var alias = new ScoreNoteEvent(0, .13f, 2, 0, 2).withBeamAndStem(0, 0, 1f);
        heads.add(chip);
        events.add(alias);
        joined.add(d.newInstance(alias, chip, 16f));
        var rests = List.of(new ScoreRestEvent(0, .13f, .61f, .12f, 1, 2, 1));
        var raw = paper.clone();
        method.invoke(null, joined, events, heads, rests, CompactRestArbitration.proved(List.of(chip)), paper, raw, w, h);
        assertEquals(8, events.size());
        var flagged = raw.clone();
        for (int y = 96; y <= 112; y++) Arrays.fill(flagged, y*w+60, y*w+80, (byte) 15);
        method.invoke(null, joined, events, heads, rests, CompactRestArbitration.empty(), paper, flagged, w, h);
        assertEquals(8, events.size());
        method.invoke(null, joined, events, heads, rests, CompactRestArbitration.empty(), paper, raw, w, h);
        assertEquals(7, events.size());
        assertEquals(0, events.get(0).beamCount());
    }

    @Test public void blurredEighthRequiresShoulderAndDiagonalTailOnBothPlanes() {
        var staff = List.of(new SixteenthRestDetector.Staff(80, 120, 10, 0, 1));
        var body = new ScoreNoteEvent(0, 128f / W, 5, 0, 1, 95f / H, false, 0, 0, 2, 1);
        var tail = new ScoreNoteEvent(0, 128f / W, 3, 0, 1, 104f / H, false, 0, 0, 2, 1);
        var note = new ScoreNoteEvent(0, 103f / W, 0, 0, 1, 120f / H, false, 0, 1)
                .withStemDirection(1);
        var roster = List.of(note, body, tail);
        byte[] ink = blurred(true, true);
        var displaced = List.of(new SixteenthRestDetector.Staff(92, 132, 10, 0, 1));
        assertEquals(1, StaffRestSilhouette.find(roster, List.of(), BARS, displaced,
                ink, ink.clone(), W, H).size());
        byte[] erased = ink.clone();
        for (int y = 80; y <= 120; y += 10)
            Arrays.fill(erased, y * W, (y + 1) * W, (byte) 240);
        assertTrue(StaffRestSilhouette.find(roster, List.of(), BARS, displaced,
                ink, erased, W, H).isEmpty());
        var undecided = note.withStemDirection(0);
        var third = new ScoreNoteEvent(0, 104f / W, 2, 0, 1, 110f / H, false, 0, 1);
        assertTrue(StaffRestSilhouette.find(List.of(undecided, body), List.of(), BARS, staff,
                ink, ink.clone(), W, H).isEmpty());
        assertEquals(1, StaffRestSilhouette.find(List.of(undecided, third, body), List.of(),
                BARS, staff, ink, ink.clone(), W, H).size());
        var claims = StaffRestSilhouette.find(roster, List.of(), BARS, staff, ink, ink.clone(), W, H);
        assertEquals(1, claims.size());
        assertEquals(.5, claims.get(0).rest().durationBeats(), .001);
        assertEquals(List.of(body, tail), claims.get(0).aliases());
        assertEquals(List.of(body), StaffRestSilhouette.find(List.of(note, body),
                List.of(), BARS, staff, ink, ink.clone(), W, H).get(0).aliases());
        assertTrue(StaffRestSilhouette.find(roster, List.of(), BARS, staff,
                ink, blurred(false, true), W, H).isEmpty());
        assertTrue(StaffRestSilhouette.find(roster, List.of(), BARS, staff,
                blurred(true, false), ink, W, H).isEmpty());
        assertTrue(StaffRestSilhouette.find(List.of(note, body, tail.withStemDirection(-1)),
                List.of(), BARS, staff, ink, ink.clone(), W, H).isEmpty());
        assertTrue(StaffRestSilhouette.find(List.of(body, tail),
                List.of(), BARS, staff, ink, ink.clone(), W, H).isEmpty());
        assertTrue(StaffRestSilhouette.find(roster, List.of(claims.get(0).rest()),
                BARS, staff, ink, ink.clone(), W, H).isEmpty());
    }

    private static byte[] blurred(boolean shoulder, boolean diagonal) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 240);
        for (int y = 80; y <= 120; y += 10)
            Arrays.fill(ink, y * W, (y + 1) * W, (byte) 36);
        for (int y = 91; y < 100; y++)
            Arrays.fill(ink, y * W + 123, y * W + (shoulder && y >= 95 ? 133 : 129), (byte) 25);
        for (int y = 101; y <= 109; y++) {
            int x = 128 + (diagonal ? Math.round((104 - y) * .4f) : 0);
            Arrays.fill(ink, y * W + x - 1, y * W + x + 2, (byte) 25);
        }
        return ink;
    }

    @Test public void aSingleFlaggedDyadNeedsTwoDistinctTrailingGlyphs() {
        var bar = new MeasureRegion(116f / W, 228f / W, 0, 1);
        var high = new ScoreNoteEvent(0, .15f, 2, 0, 1, 122f / H, false, 0, 1);
        var low = new ScoreNoteEvent(0, .15f, -2, 0, 1, 150f / H, false, 0, 1).withStemDirection(1);
        var notes = List.of(high, low);
        byte[] labels = new byte[W * H], image = patternedRests(0);
        byte[] tail = new byte[W * H];
        Arrays.fill(tail, (byte) 255);
        oval(tail, 182, 94, 6, 4);
        for (int y = 95; y <= 116; y++) {
            int edge = 188 - (y - 95) / 2;
            Arrays.fill(tail, y * W + edge - 2, y * W + edge + 3, (byte) 0);
        }
        for (int i = 0; i < tail.length; i++) {
            if (tail[i] != 0) continue;
            labels[i] = OmrMeasurePostProcessor.STEM_OR_REST;
            image[i] = 0;
        }
        var raw = image.clone();
        for (int i = 0; i < raw.length; i++) if ((raw[i] & 255) > 180) raw[i] = (byte) 167;
        var found = SixteenthRestDetector.recoverClosingQuarterRests(List.of(), notes,
                List.of(bar), List.of(), labels, image, raw, W, H);
        assertEquals(2, found.size());
        assertEquals(.5, found.get(0).durationBeats(), 0);
        assertEquals(1, found.get(1).durationBeats(), 0);
        assertTrue(StaffRestSilhouette.trailingPair(notes, 0, bar, labels, image, patternedRests(0), W, H).isEmpty());
        assertTrue(StaffRestSilhouette.trailingPair(notes, 0, bar, labels, patternedRests(2), raw, W, H).isEmpty());
        assertTrue(StaffRestSilhouette.trailingPair(notes, 0, bar, new byte[W * H], image, raw, W, H).isEmpty());
        assertTrue(StaffRestSilhouette.trailingPair(List.of(high, low, high), 0, bar, labels, image, raw, W, H).isEmpty());
        assertTrue(StaffRestSilhouette.trailingPair(List.of(high.withStemDirection(1), low.withStemDirection(-1)),
                0, bar, labels, image, raw, W, H).isEmpty());
    }


    @Test public void tiltedQuarterNeedsTheSameTurnInBothImages() {
        var ink = patternedRests(0);
        var altered = patternedRests(1);
        for (float tilt : new float[]{0, -.1f, .1f}) {
            byte[] gray = new byte[W * H], raw = new byte[W * H];
            for (int x = 130; x < 296; x++) {
                int shift = Math.round((x - 214) * tilt);
                for (int y = 32; y < 200; y++) {
                    gray[(y + shift) * W + x] = ink[y * W + x];
                    raw[(y + shift) * W + x] = altered[y * W + x];
                }
            }
            assertEquals(Float.toString(tilt), 214, StaffRestSilhouette.tiltedQuarter(gray, gray.clone(), W, H, 214, 108, GAP, tilt), 4);
            assertTrue(Float.isNaN(StaffRestSilhouette.tiltedQuarter(gray, raw, W, H, 214, 108, GAP, tilt)));
        }
    }

    @Test public void quarterTurnOwnsOnlyASmallEmbeddedMark() {
        byte[] mask = new byte[W * H], ink = patternedRests(0);
        for (int y = 91; y <= 126; y++) for (int x = 209; x <= 219; x++) {
            mask[y * W + x] = Math.abs(y - 108) <= 3 && Math.abs(x - 214) <= 2
                    ? OmrMeasurePostProcessor.NOTEHEAD : OmrMeasurePostProcessor.SYMBOL;
        }
        assertTrue(StaffRestSilhouette.embeddedTurn(mask, ink, ink.clone(), W, H, 214, 108, 35, 5, 7, GAP));
        assertFalse(StaffRestSilhouette.embeddedTurn(mask, ink, patternedRests(1), W, H, 214, 108, 35, 5, 7, GAP));
        assertFalse(StaffRestSilhouette.embeddedTurn(mask, ink, ink.clone(), W, H, 214, 108, 131, 15, 12, GAP));
        assertFalse(StaffRestSilhouette.embeddedTurn(new byte[W * H], ink, ink.clone(), W, H, 214, 108, 35, 5, 7, GAP));
    }

    @Test public void anInclinedRuleCannotSupplyASecondBeamAtTheEnd() {
        byte[] mask = new byte[W * H], ink = new byte[W * H];
        java.util.Arrays.fill(ink, (byte) 233);
        for (int x = 165; x < 252; x++) {
            int row = 100 + Math.round(.10f * (x - 212));
            int radius = x < 212 ? 4 : 1;
            for (int y = row - radius; y <= row + radius; y++) {
                ink[y * W + x] = 22;
                mask[y * W + x] = x < 212 ? OmrMeasurePostProcessor.SYMBOL : OmrMeasurePostProcessor.STAFF;
            }
            for (int y = row - 15; y <= row - 13; y++) ink[y * W + x] = 22;
            for (int y = row + 13; y <= row + 15; y++) ink[y * W + x] = 22;
        }
        assertTrue(ObservedStaffRuleFringe.singleUpstemEnd(mask, ink, ink.clone(), W, H, 203, 149, 212, GAP));
        assertFalse(ObservedStaffRuleFringe.singleUpstemEnd(mask, ink, new byte[W * H], W, H, 203, 149, 212, GAP));
        for (int x = 165; x < 212; x++) {
            int row = 114 + Math.round(.10f * (x - 212));
            for (int y = row - 3; y <= row + 3; y++) ink[y * W + x] = 22;
        }
        assertFalse(ObservedStaffRuleFringe.singleUpstemEnd(mask, ink, ink.clone(), W, H, 203, 149, 212, GAP));
    }

    @Test public void thinBottomRuleCannotOverrideTheSingleBeam() {
        byte[] mask = new byte[W * H], ink = new byte[W * H];
        java.util.Arrays.fill(ink, (byte) 233);
        for (int x = 165; x < 252; x++) {
            int row = 100 + Math.round(.10f * (x - 212));
            int radius = x < 212 ? 4 : 1;
            for (int y = row - radius; y <= row + radius; y++) {
                ink[y * W + x] = 22;
                mask[y * W + x] = x < 212 ? OmrMeasurePostProcessor.SYMBOL : OmrMeasurePostProcessor.STAFF;
            }
            for (int k : new int[]{-14, 14, 28})
                for (int y = row + k - 1; y <= row + k + 1; y++) ink[y * W + x] = 22;
        }
        int[] stroke = {1, 1, 128, 212, 114, -1};
        assertTrue(ObservedStaffRuleFringe.bottomRuleOnShaft(mask, ink, ink.clone(), W, H, 203, 147, 128, GAP, stroke));
        assertFalse(ObservedStaffRuleFringe.bottomRuleOnShaft(mask, ink, ink.clone(), W, H, 203, 147, 119, GAP, stroke));
        for (int y = 124; y <= 132; y++)
            java.util.Arrays.fill(ink, y * W + 203, y * W + 222, (byte) 22);
        assertFalse(ObservedStaffRuleFringe.bottomRuleOnShaft(mask, ink, ink.clone(), W, H, 203, 147, 128, GAP, stroke));
    }

    @Test public void aQuarterTurnAndAnAccentRequireTheWholeDownstemAndBothArms() {
        byte[] ink = patternedRests(0);
        for (int y = 40; y < 96; y++)
            Arrays.fill(ink, y*W + 275, y*W + 278, (byte) 18);
        for (int i = -14; i <= 16; i++) {
            int dy = Math.round((16-i)*.25f);
            for (int side : new int[]{-1,1}) {
                int at = (108 + side*dy)*W + 276 + i;
                for (int j=-2; j<=2; j++) ink[at+j*W] = 18;
            }
        }
        assertEquals(108, accentRow(ink, ink.clone()), 1.2);
        assertTrue(Float.isNaN(accentRow(ink, ink)));
        for (int missing=0; missing<4; missing++) {
            byte[] source = ink.clone();
            if (missing == 0) source = patternedRests(0);
            if (missing == 1) for (int y=111;y<=119;y++) Arrays.fill(source, y*W+257, y*W+296, (byte)246);
            if (missing == 2) for (int y=54;y<=75;y++) Arrays.fill(source,y*W+270,y*W+282,(byte)246);
            if (missing == 3) for (int y=87;y<=132;y++) Arrays.fill(source,y*W+198,y*W+231,(byte)246);
            assertTrue(Float.isNaN(accentRow(ink,source)));
            assertTrue(Float.isNaN(accentRow(source,ink)));
        }
    }

    private static float accentRow(byte[] a, byte[] b) {
        return StaffRestSilhouette.accentedEntrance(a,b,W,H,GAP,214,101,276,112,285,38);
    }

    @Test public void aMissedLowerQuarterNeedsACompleteMaskAndTwoPrintedTurns() {
        var paper = patternedRests(0);
        byte[] labels = new byte[W*H];
        for (int y = 86; y <= 130; y++) for (int x = 202; x <= 226; x++)
            if ((paper[y*W+x]&255) < 50) labels[y*W+x] = OmrMeasurePostProcessor.STEM_OR_REST;
        var notes = List.of(
                new ScoreNoteEvent(0, 60f/286, 6, 0, 2, 28f/H, false, 0, 0),
                new ScoreNoteEvent(0, 118f/286, 10, 1, 2, 66f/H, false, 0, 0));
        var bars = List.of(new MeasureRegion(154f/W, 1, 0, 1));
        var frame = List.of(new SixteenthRestDetector.Staff(8, 64, GAP, 0, 2),
                new SixteenthRestDetector.Staff(86, 142, GAP, 1, 2));
        var rests = new ArrayList<ScoreRestEvent>();
        StaffRestSilhouette.lowerEntrances(rests, notes, bars, frame, labels, paper, paper.clone(), W, H);
        assertEquals(1, rests.size());
        assertEquals(1, rests.get(0).durationBeats(), 0);
        assertEquals(1, rests.get(0).staffIndex());
        StaffRestSilhouette.lowerEntrances(rests, notes, bars, frame, labels, paper, paper.clone(), W, H);
        assertEquals(1, rests.size());
        rests.clear();
        byte[] blank = paper.clone();
        for (int y=86; y<=130; y++)
            Arrays.fill(blank, y*W+200, y*W+229, (byte)255);
        StaffRestSilhouette.lowerEntrances(rests, notes, bars, frame, labels, paper, blank, W, H);
        StaffRestSilhouette.lowerEntrances(rests, notes, bars, frame, labels, paper, paper, W, H);
        var onset = new ArrayList<>(notes);
        onset.add(new ScoreNoteEvent(0, 60f/286, 4, 1, 2, 108f/H, false, 0, 0));
        StaffRestSilhouette.lowerEntrances(rests, onset, bars, frame, labels, paper, paper.clone(), W, H);
        Arrays.fill(labels, (byte)0);
        StaffRestSilhouette.lowerEntrances(rests, notes, bars, frame, labels, paper, paper.clone(), W, H);
        assertTrue(rests.isEmpty());
    }

    @Test public void lowerQuarterTurnReplacesOnlyTheAlignedShortRest() {
        byte[] paper = patternedRests(0), labels = new byte[W*H];
        for (int y = 86; y <= 130; y++) for (int x = 202; x <= 226; x++)
            if ((paper[y*W+x]&255) < 50) labels[y*W+x] = OmrMeasurePostProcessor.STEM_OR_REST;
        var notes = List.of(new ScoreNoteEvent(0,60f/286,6,0,2,28f/H,false),
                new ScoreNoteEvent(0,118f/286,10,1,2,66f/H,false));
        var bars = List.of(new MeasureRegion(154f/W,1,0,1));
        var frame = List.of(new SixteenthRestDetector.Staff(8,64,GAP,0,2),
                new SixteenthRestDetector.Staff(86,142,GAP,1,2));
        var rests = new ArrayList<ScoreRestEvent>();
        rests.add(new ScoreRestEvent(0,60f/286,114f/H,38f/H,1,2,.25));
        StaffRestSilhouette.lowerEntrances(rests,notes,bars,frame,labels,paper,patternedRests(1),W,H);
        assertEquals(.25,rests.get(0).durationBeats(),0);
        StaffRestSilhouette.lowerEntrances(rests,notes,bars,frame,labels,paper,paper.clone(),W,H);
        assertEquals(1,rests.size());
        assertEquals(1,rests.get(0).durationBeats(),0);
        assertTrue(StaffRestSilhouette.lowerHook(labels,paper,paper.clone(),W,H,211,123,GAP));
        assertFalse(StaffRestSilhouette.lowerHook(labels,paper,patternedRests(1),W,H,211,123,GAP));
        assertFalse(StaffRestSilhouette.lowerHook(labels,paper,paper.clone(),W,H,211,108,GAP));
    }

    @Test public void aTurnUnderHighLedgersNeedsBothStaffFlanksAndAVisibleWaist() {
        int x = W/2, y = H/2, g = 12;
        byte[] a = new byte[W*H], labels = new byte[W*H];
        Arrays.fill(a,(byte)240);
        for (int i=-2; i<=2; i++) Arrays.fill(a,(y+i*g)*W+x-25,(y+i*g)*W+x+26,(byte)25);
        for (int i=-17; i<=17; i++) {
            int r = i >= 6 && i < 13 ? 6 : i < -3 && i > -13 ? 5 : 2;
            for (int j=-r;j<=r;j++) {
                labels[(y+i)*W+x+j] = OmrMeasurePostProcessor.STEM_OR_REST;
                a[(y+i)*W+x+j] = 25;
            }
        }
        byte[] raw = a.clone();
        assertTrue(StaffRestSilhouette.ruledTurn(labels,a,raw,W,H,x-18,x+18,y+19,g) != null);
        Arrays.fill(raw,(y+g)*W+x+9,(y+g)*W+x+22,(byte)245);
        assertTrue(StaffRestSilhouette.ruledTurn(labels,a,raw,W,H,x-18,x+18,y+19,g) == null);
    }


    @Test public void openingTurnRequiresBothImagesAndRejectsFlaggedOval() {
        var a = patternedRests(0);
        var other = patternedRests(1);
        assertNotNull(StaffRestSilhouette.openingQuarter(a,a.clone(),W,H,214,108,14));
        assertNull(StaffRestSilhouette.openingQuarter(a,other,W,H,214,108,14));
        assertTrue(StaffRestSilhouette.raisedQuarter(a,a.clone(),W,H,214,108,14));
        assertFalse(StaffRestSilhouette.raisedQuarter(a,other,W,H,214,108,14));
    }


    @Test public void partialMaskBehindAChordNeedsBothPrintedTurnsAndNoDisplacedVoice() {
        byte[] labels = new byte[W*H];
        for (int y=110; y<=120; y++)
            Arrays.fill(labels,y*W+208,y*W+220,OmrMeasurePostProcessor.STEM_OR_REST);
        var bars = List.of(new MeasureRegion(0,262f/W,55f/H,165f/H));
        var staff = List.of(new SixteenthRestDetector.Staff(80,136,GAP,0,1));
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(0,.19f,5,0,1,101f/H,false).withBeamAndStem(0,-1,2));
        notes.add(new ScoreNoteEvent(0,.48f,7,0,1,87f/H,false).withBeamAndStem(0,-1,1));
        notes.add(new ScoreNoteEvent(0,.49f,3,0,1,115f/H,false).withBeamAndStem(0,-1,1));
        var ink = patternedRests(0);
        var r = SixteenthRestDetector.recoverClosingQuarterRests(List.of(),notes,bars,staff,
                labels,ink,ink.clone(),W,H);
        assertEquals(1,r.size());
        assertEquals(.81f,r.get(0).positionInMeasure(),.04f);
        assertEquals(1,r.get(0).durationBeats(),0);
        for (int mode : new int[]{1,2})
            assertTrue(SixteenthRestDetector.recoverClosingQuarterRests(List.of(),notes,bars,staff,
                    labels,ink,patternedRests(mode),W,H).isEmpty());
        notes.set(2,notes.get(2).withStemDirection(1));
        assertTrue(SixteenthRestDetector.recoverClosingQuarterRests(List.of(),notes,bars,staff,
                labels,ink,ink.clone(),W,H).isEmpty());
        notes.set(2,notes.get(2).withStemDirection(-1).withLeadingRest(.5f));
        assertTrue(SixteenthRestDetector.recoverClosingQuarterRests(List.of(),notes,bars,staff,
                labels,ink,ink.clone(),W,H).isEmpty());
    }
}
