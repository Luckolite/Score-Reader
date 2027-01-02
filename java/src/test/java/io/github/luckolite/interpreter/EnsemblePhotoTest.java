// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class EnsemblePhotoTest {
    @Test public void bothBowlsNeedOpenCountersAndABoundedSpine() {
        byte[] gray = new byte[120 * 120];
        Arrays.fill(gray, (byte) 215);
        for (int y = 24; y <= 96; y++) gray[y * 120 + 30] = 42;
        for (int y : new int[]{33,87}) {
            gray[y*120+56] = 70;
            gray[y*120+78] = 80;
        }
        assertTrue(PrintedClefChanges.pairedBowls(gray,120,120,30,60,20));
        gray[87*120+69] = 55;
        assertFalse(PrintedClefChanges.pairedBowls(gray,120,120,30,60,20));
        assertFalse(PrintedClefChanges.pairedBowls(gray,120,120,90,60,20));
    }

    @Test public void repeatedHeaderNeedsInkAndMatchingShape() {
        byte[] gray = new byte[120 * 200];
        Arrays.fill(gray, (byte) 225);
        assertFalse(KeySignatureChanges.sameHeaderMark(gray,120,200,40,50,150,16));
        for (int center : new int[]{50,152})
            for (int y = center-16; y <= center+16; y++)
                Arrays.fill(gray, y*120+34, y*120+47, (byte) 55);
        assertTrue(KeySignatureChanges.sameHeaderMark(gray,120,200,40,50,150,16));
        Arrays.fill(gray,120*100,gray.length,(byte)225);
        assertFalse(KeySignatureChanges.sameHeaderMark(gray,120,200,40,50,150,16));
    }

    @Test public void staffLineAndLocalHeadDoNotMakeAContinuousBeam() {
        byte[] gray = new byte[120 * 100];
        Arrays.fill(gray, (byte) 210);
        Arrays.fill(gray, 50*120, 51*120, (byte) 45);
        for (int y=42; y<=58; y++) Arrays.fill(gray,y*120+50,y*120+70,(byte) 35);
        assertFalse(EnsembleKeySignatures.continuousBeam(gray,120,100,60,50,16));
        for (int y=47; y<=53; y++) Arrays.fill(gray,y*120+15,y*120+105,(byte) 75);
        assertTrue(EnsembleKeySignatures.continuousBeam(gray,120,100,60,50,16));
        assertFalse(EnsembleKeySignatures.continuousBeam(gray,120,100,6,50,16));
    }

    @Test public void aShadowCannotThickenTheStaffRuleThroughAQuarterNote() {
        byte[] gray = new byte[120 * 100];
        for (int paper : new int[] {82, 94, 108}) {
            Arrays.fill(gray, (byte) paper);
            for (int y = 48; y <= 52; y++)
                Arrays.fill(gray, y * 120, (y + 1) * 120, (byte) (y == 50 ? 25 : paper - 12));
            for (int y = 41; y <= 59; y++)
                Arrays.fill(gray, y * 120 + 50, y * 120 + 70, (byte) 23);
            assertFalse(EnsembleKeySignatures.continuousBeam(gray, 120, 100, 60, 50, 15.5f));
            for (int y = 47; y <= 53; y++)
                Arrays.fill(gray, y * 120 + 15, y * 120 + 105, (byte) 31);
            assertTrue(EnsembleKeySignatures.continuousBeam(gray, 120, 100, 60, 50, 15.5f));
        }
    }

    @Test public void threeDistinctBeamsRequireThreeDarkCenters() {
        byte[] gray = new byte[100 * 180];
        Arrays.fill(gray, (byte) 200);
        for (int dy : new int[]{32,44,56}) {
            for (int y=90-dy-3; y<=90-dy+3; y++)
                Arrays.fill(gray,y*100+30,y*100+70,(byte) 65);
            assertEquals(dy == 56, OpeningSignatureRuns.threePrintedBeams(gray,100,180,50,90,16,1));
        }
        assertFalse(OpeningSignatureRuns.threePrintedBeams(gray,100,180,50,90,16,-1));
    }

    @Test public void alignedEighthsNeedTwoIndependentWitnesses() {
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        var parts = new java.util.ArrayList<java.util.List<Integer>>();
        for (int staff = 0; staff < 3; staff++) {
            var part = new java.util.ArrayList<Integer>();
            for (int i = 0; i < 3; i++) {
                part.add(notes.size());
                notes.add(new ScoreNoteEvent(0, .03f + .1f*i, 5, staff, 3, .2f + .2f*staff,
                        false, 0, staff == 0 && i == 0 ? 2 : 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1));
            }
            parts.add(part);
        }
        OpeningSignatureRuns.alignOpeningFlags(notes, parts.subList(0, 2));
        assertEquals(2, notes.get(0).beamCount());
        OpeningSignatureRuns.alignOpeningFlags(notes, parts);
        assertEquals(1, notes.get(0).beamCount());
    }

    @Test public void distantOwnerNeedsThreeLocalRulesAndNoCompetingChain() {
        byte[] gray = new byte[160 * 200];
        Arrays.fill(gray, (byte) 232);
        for (int y : new int[] {59, 79, 99})
            Arrays.fill(gray, y * 160 + 59, y * 160 + 102, (byte) 36);
        byte[] raw = gray.clone();
        assertTrue(innerRules(gray, raw));
        Arrays.fill(raw, 79 * 160, 80 * 160, (byte) 232);
        assertFalse(innerRules(gray, raw));
        Arrays.fill(raw, 79 * 160, 80 * 160, (byte) 36);
        assertFalse(innerRules(gray, raw));
        raw = gray.clone();
        Arrays.fill(raw, 152 * 160 + 59, 152 * 160 + 102, (byte) 36);
        assertFalse(innerRules(gray, raw));
        assertFalse(innerRules(gray, gray));
    }

    private static boolean innerRules(byte[] gray, byte[] raw) {
        return StaffHeadAssignment.pairedInnerRules(gray, raw, 160, 200, 67, 93,
                113, 36, 20, 172, 20);
    }
}
