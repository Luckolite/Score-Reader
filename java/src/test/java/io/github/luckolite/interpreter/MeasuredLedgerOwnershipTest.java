// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class MeasuredLedgerOwnershipTest {
    private static final int W=360,H=180,X=160,FLOOR=103,GAP=12,Y=FLOOR+GAP;
    private static final int MIN=X-8, MAX=X+8;



    @Test public void detachedBarlineIsNotAnExtensionOfTheLedger() {
        int y = 48, key = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        byte[] ink = paper(240);
        for (int row = y - 5; row <= y + 5; row++)
            Arrays.fill(ink, row * W + X - 7, row * W + X + 8, (byte) 32);
        for (int row = y + 5; row <= y + 7; row++)
            Arrays.fill(ink, row * W + X - 12, row * W + X + 13, (byte) 32);
        Arrays.fill(ink, (y + 21) * W + X - 36, (y + 21) * W + X + 37, (byte) 32);
        for (int row = y - 20; row <= y + 30; row++)
            Arrays.fill(ink, row * W + X + 18, row * W + X + 22, (byte) 32);
        byte[] raw = ink.clone();
        assertTrue(RegionalPitchFrames.pairedLedgerStep(null, ink, raw, W, H, X, y, GAP, 12, 1, key) == 11);
        for (int row = y + 5; row <= y + 7; row++)
            Arrays.fill(raw, row * W + X + 12, row * W + X + 19, (byte) 32);
        assertTrue(RegionalPitchFrames.pairedLedgerStep(null, ink, raw, W, H, X, y, GAP, 12, 1, key) == 12);
    }

    @Test public void slurCannotLiftAnUnbrokenPairOfFilledSpaces() throws Exception {
        byte[] ink = paper(238);
        int y = 64;
        for (int row = y - 2; row <= y + 9; row++)
            Arrays.fill(ink, row * W + X - 6, row * W + X + 7, (byte) 30);
        for (int row = y + 10; row <= y + 22; row++)
            Arrays.fill(ink, row * W + X - 6, row * W + X + 7, (byte) 30);
        for (int row = y; row <= y + 24; row += GAP)
            Arrays.fill(ink, row * W + X - 40, row * W + X + 40, (byte) 30);
        for (int dx = 0; dx <= 19; dx++) {
            int row = y - 3 - dx / 4;
            for (int j = -1; j <= 1; j++) ink[(row + j) * W + X + dx] = 30;
        }
        var type = OmrScoreInterpreter.class;
        var make = Class.forName(type.getName() + "$Component").getDeclaredConstructors()[0];
        make.setAccessible(true);
        var head = make.newInstance(168, X - 7, X + 6, y - 4, y + 9, (float) X, y + 2.7f);
        var staff = new OmrScoreInterpreter.Staff(y - 24, y + 24, GAP);
        staff.count = 1;
        var method = LedgerPitchCorrection.class.getDeclaredMethod("staffLedgerStep", staff.getClass(), byte[].class,
                byte[].class, int.class, int.class, head.getClass(), float.class, float.class);
        method.setAccessible(true);
        byte[] raw = ink.clone();
        assertTrue((int) method.invoke(null, staff, ink, raw, W, H, head, y + 24f, 12f) == 3);
        Arrays.fill(raw, (y + 8) * W + X - 7, (y + 8) * W + X + 8, (byte) 238);
        assertTrue((int) method.invoke(null, staff, ink, raw, W, H, head, y + 24f, 12f) == 4);
    }

    @Test public void spaceAboveFirstLedgerRequiresWingAndSharedShaft() {
        int y = 60, end = y + 27;
        byte[] ink = paper(240);
        for (int row = y-5; row <= y+5; row++)
            Arrays.fill(ink, row*W+X-6, row*W+X+7, (byte)30);
        for (int row = y+5; row <= y+7; row++)
            Arrays.fill(ink, row*W+X-11, row*W+X+12, (byte)30);
        Arrays.fill(ink, (y+21)*W+X-35, (y+21)*W+X+36, (byte)30);
        assertTrue(UpperLedgerChains.extendedLedgerColumn(ink,W,H,X,y,end,GAP) == 0);
        for (int row = y; row <= end + GAP; row++) ink[row*W+X-6] = 30;
        assertTrue(UpperLedgerChains.extendedLedgerColumn(ink,W,H,X,y,end,GAP) == 11);
        byte[] cut = ink.clone();
        Arrays.fill(cut, (y+21)*W+X+11, (y+21)*W+X+36, (byte)240);
        assertTrue(UpperLedgerChains.extendedLedgerColumn(cut,W,H,X,y,end,GAP) == 0);
        Arrays.fill(ink, y*W+X-11, y*W+X+12, (byte)30);
        assertTrue(UpperLedgerChains.extendedLedgerColumn(ink,W,H,X,y,end,GAP) == 0);
    }

    @Test public void lowerLedgerNeedsFourParallelRulesAndItsOwnMarkedStem() {
        int x = X, y = 34, gap = 14;
        for (int step : new int[] {11,12}) {
            byte[] a = paper(246), labels = new byte[W*H];
            int top = y+(step-8)*gap/2;
            for (int line = 0; line < 4; line++) for (int dx = -30; dx <= 30; dx++)
                a[(top+gap*line+Math.round(.1f*dx))*W+x+dx] = 32;
            for (int row = top-gap; row >= y; row -= gap)
                Arrays.fill(a, row*W+x-12, row*W+x+13, (byte)25);
            for (int row = y-4; row <= y+4; row++)
                Arrays.fill(a, row*W+x-7, row*W+x+8, (byte)25);
            labels[y*W+x] = OmrMeasurePostProcessor.NOTEHEAD;
            for (int row = y; row < top+gap; row++) a[row*W+x-7] = 30;
            byte[] b = a.clone();
            assertTrue(RemoteLedgerEvidence.lowerLedgerPhase(labels,a,b,W,H,x,y,gap) == 0);
            for (int row = y; row < top+gap; row++) labels[row*W+x-7] = OmrMeasurePostProcessor.STEM_OR_REST;
            assertTrue(RemoteLedgerEvidence.lowerLedgerPhase(labels,a,b,W,H,x,y,gap) == step);
            byte[] flagged = b.clone();
            Arrays.fill(flagged,(top+gap/2)*W+x-6,(top+gap/2)*W+x+10,(byte)30);
            assertTrue(RemoteLedgerEvidence.lowerLedgerPhase(labels,a,flagged,W,H,x,y,gap) == 0);
            Arrays.fill(b,(top+gap-3)*W,(top+gap+4)*W,(byte)246);
            assertTrue(RemoteLedgerEvidence.lowerLedgerPhase(labels,a,b,W,H,x,y,gap) == 0);
        }
    }

    @Test public void aPaperShadowDoesNotEraseTheAttachedLedgerWing() throws Exception {
        byte[] raw = paper(180);
        for (int x = X-70; x<=X+70; x++) raw[Y*W+x] = (byte) 105;
        byte[] corrected = paper(240);
        for (int x=MIN; x<=MAX+5; x++) corrected[Y*W+x] = 55;
        assertTrue(proved(raw,corrected));
    }

    @Test public void aWingMissingInEitherPlaneCannotSupportTheLedger() throws Exception {
        byte[] onlyBody = paper(200);
        byte[] wing = paper(240);
        for (int x=MIN; x<=MAX; x++) onlyBody[Y*W+x] = 65;
        for (int x=MIN; x<=MAX+5; x++) wing[Y*W+x] = 55;
        assertFalse(proved(onlyBody,wing));
        assertFalse(proved(wing,onlyBody));
    }

    @Test public void curvedStaffRequiresAFirstLedgerAcrossBothSidesOfTheHead() throws Exception {
        byte[] raw = slopedLedgers(165, 65, 8);
        byte[] corrected = slopedLedgers(245, 38, 8);
        assertTrue(provedSlopedPair(raw, corrected));
        assertFalse(provedSlopedPair(slopedLedgers(165, 65, 4), corrected));
        assertFalse(provedSlopedPair(raw, slopedLedgers(245, 38, 4)));
        assertFalse(provedSlopedPair(raw, paper(245)));
    }

    @Test public void fittedPhaseRemainsBoundToOnePhysicalNotehead() {
        var row = new SelectedMeasureOrigins.PhysicalMember(new Object(),
                new int[]{54, 66, 78, 90, 102}, 12, 20, 300, 0, null);
        org.junit.Assert.assertNull(row.notePhase(160, 92));
        row.rememberNotePhase(160, 92, 104, 12);
        row.rememberNotePhase(161, 114, 105, 12);
        org.junit.Assert.assertArrayEquals(new float[]{104, 12}, row.notePhase(160.5f, 92.4f), .001f);
        org.junit.Assert.assertNull(row.notePhase(161, 92));
        org.junit.Assert.assertArrayEquals(new float[]{105, 12}, row.notePhase(161, 114), .001f);

        row.rememberNotePhase(160, 92, 116, 12);
        org.junit.Assert.assertNull(row.notePhase(160, 92));
    }

    @Test public void secondLedgerOnItsOwnMeasuredTailNeedsBothPlanesAndOneOwner() throws Exception {
        var raw = slopedLedgers(180, 60, 9);
        var ink = slopedLedgers(240, 35, 9);
        assertTrue(ownTail(raw, ink, 2, 1));
        assertFalse(ownTail(raw, paper(240), 2, 1));
        assertFalse(ownTail(paper(180), ink, 2, 1));
        assertFalse(ownTail(raw, ink, 0, 1));
        assertFalse(ownTail(raw, ink, 2, 0));
        assertFalse(ownTail(raw, ink, 2, 2));
    }

    private static boolean ownTail(byte[] raw, byte[] ink, int drift, int bars) throws Exception {
        float base = FLOOR - drift * GAP;
        var staff = new OmrScoreInterpreter.Staff(base - 4 * GAP, base, GAP);
        var track = StaffPitchTrack.linear(W, FLOOR + (W / 2 - X) * .14f, GAP, .14f);
        var frame = new SelectedMeasureOrigins.PhysicalMember(staff,
                new int[]{55, 67, 79, 91, 103}, GAP, 20, 300, .14f, track);
        frame.measuredTail = new SelectedMeasureOrigins.RegisteredPitch(track,
                java.util.List.of(new SelectedMeasureOrigins.StaffSpan(20, 300)));
        staff.measuredTailFrame = frame;
        for (int i = 0; i < bars; i++)
            frame.resolvedRegions.put(new MeasureRegion(.2f, .7f + i * .1f, .1f, .9f), true);
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = component.getDeclaredConstructor(int.class, int.class, int.class, int.class, int.class,
                float.class, float.class);
        ctor.setAccessible(true);
        int y = FLOOR + 2 * GAP;
        var head = ctor.newInstance(185, MIN, MAX, y - 6, y + 6, (float) X, (float) y);
        var verify = PrintedPitchSteps.class.getDeclaredMethod("measuredTailHead",
                java.util.List.class, OmrScoreInterpreter.Staff.class, component, java.util.List.class,
                byte[].class, byte[].class, int.class, int.class);
        verify.setAccessible(true);
        return verify.invoke(null, java.util.List.of(staff), staff, head, java.util.List.of(head), ink, raw, W, H) != null;
    }


    private static boolean provedSlopedPair(byte[] raw, byte[] corrected) throws Exception {
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = component.getDeclaredConstructor(int.class, int.class, int.class, int.class, int.class,
                float.class, float.class);
        ctor.setAccessible(true);
        int centerY = FLOOR + Math.round(GAP * 2.5f);
        var head = ctor.newInstance(185, MIN, MAX, centerY - 6, centerY + 6, (float) X, (float) centerY);
        var verify = PrintedPitchSteps.class.getDeclaredMethod("slopedLedgerPair",
                byte[].class, byte[].class, int.class, int.class, component, float[].class, int.class,
                StaffPitchTrack.class);
        verify.setAccessible(true);
        var phase = new float[]{FLOOR, GAP};
        var track = StaffPitchTrack.linear(W, FLOOR, GAP, .14f);
        return (Boolean) verify.invoke(null, raw, corrected, W, H, head, phase, -5, track);
    }

    private static byte[] slopedLedgers(int background, int ink, int leftFirst) {
        byte[] raster = paper(background);
        for (int rule = 1; rule <= 2; rule++) {
            int left = rule == 1 ? leftFirst : 8;
            for (int dx = -left; dx <= 9; dx++) {
                int y = FLOOR + rule * GAP + Math.round(dx * .14f);
                raster[y * W + X + dx] = (byte) ink;
            }
        }
        return raster;
    }

    private static boolean proved(byte[] raw, byte[] corrected) throws Exception {
        var component = Class.forName(OmrScoreInterpreter.class.getName()+"$Component");
        var ctor = component.getDeclaredConstructor(int.class,int.class,int.class,int.class,int.class,
                float.class,float.class);
        ctor.setAccessible(true);
        var head = ctor.newInstance(185,MIN,MAX,Y-6,Y+6,(float)X,(float)Y);
        var verify = RegionalPitchFrames.class.getDeclaredMethod("provedMeasuredLedgerStep",
                byte[].class,byte[].class,int.class,int.class,component,float.class,float.class,int.class);
        verify.setAccessible(true);
        return (Boolean) verify.invoke(null,raw,corrected,W,H,head,(float)FLOOR,(float)GAP,-2);
    }

    private static byte[] paper(int value) {
        var gray = new byte[W*H];
        Arrays.fill(gray,(byte)value);
        return gray;
    }
    @Test public void pairedUpperVoiceNeedsBothLedgersAndInkOnTheShortStem() throws Exception {
        int y = 48, x = X, stem = x + 6;
        byte[] source = paper(245), labels = new byte[W * H];
        labels[y * W + x] = OmrMeasurePostProcessor.NOTEHEAD;
        for (int row = y - 21; row <= y; row++) source[row * W + stem] = 0;
        for (int row = y; row <= y + 2 * GAP; row += GAP)
            for (int dx = -8; dx <= 8; dx++) source[row * W + x + dx] = 0;
        assertFalse(UpperLedgerEvidence.shortUpperLedger(labels, source, source, W, H,
                x, y, stem, y + 3 * GAP, GAP));
        for (int row = y-4; row <= y+4; row++)
            for (int dx = -6; dx <= 6; dx++) source[row*W+x+dx] = 0;
        byte[] other = source.clone();
        assertTrue(UpperLedgerEvidence.shortUpperLedger(labels, source, other, W, H,
                x, y, stem, y + 3 * GAP, GAP));
        assertFalse(UpperLedgerEvidence.shortUpperLedger(labels, source, other, W, H,
                x, y, stem, y + 2.35f * GAP, GAP));
        var previous = new OmrScoreInterpreter.Staff(-36, 12, GAP);
        previous.index = 1;
        previous.count = 2;
        var upper = new OmrScoreInterpreter.Staff(84, 132, GAP);
        upper.count = 2;
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructor(int.class, int.class, int.class, int.class, int.class,
                float.class, float.class);
        ctor.setAccessible(true);
        var note = ctor.newInstance(125, x-6, x+6, y-5, y+5, (float)x, (float)y);
        var resolve = UpperLedgerEvidence.class.getDeclaredMethod("upperLedgerOwner",
                byte[].class, byte[].class, byte[].class, int.class, int.class, type,
                OmrScoreInterpreter.Staff.class, java.util.List.class);
        resolve.setAccessible(true);
        var rows = java.util.List.of(previous, upper);
        assertTrue(resolve.invoke(null, labels, source, other, W, H, note, previous, rows) == upper);
        upper.count = 1;
        assertTrue(resolve.invoke(null, labels, source, other, W, H, note, previous, rows) == null);
        assertTrue(UpperLedgerEvidence.ledgerLineInsteadOfSpace(source, other, W, x, y, GAP));
        Arrays.fill(other, (y + GAP/2)*W+x-7, (y + GAP/2)*W+x+8, (byte)130);
        assertTrue(UpperLedgerEvidence.ledgerLineInsteadOfSpace(source, other, W, x, y, GAP));
        Arrays.fill(other, (y + GAP/2)*W+x-8, (y + GAP/2)*W+x+9, (byte)0);
        assertFalse(UpperLedgerEvidence.ledgerLineInsteadOfSpace(source, other, W, x, y, GAP));
        other = source.clone();
        Arrays.fill(other, (y+GAP)*W+x-8, (y+GAP)*W+x+9, (byte)245);
        assertFalse(UpperLedgerEvidence.shortUpperLedger(labels, source, other, W, H,
                x, y, stem, y + 3 * GAP, GAP));
        other = source.clone();
        for (int row = y - 21; row <= y - 12; row++) other[row * W + stem] = (byte)245;
        assertFalse(UpperLedgerEvidence.shortUpperLedger(labels, source, other, W, H,
                x, y, stem, y + 3 * GAP, GAP));
    }

    @Test public void widenedLedgersRequireAContinuousLadderBackToTheStaff() {
        for (int step : new int[] {11, 12, 13, 15}) {
            byte[] ink = paper(235);
            int y = 45;
            int first = y + (step == 12 ? 7 : 0);
            int top = first + (step == 15 ? 42 : step == 13 ? 28 : 15);
            for (int row = first; row < top - 2; row += 14)
                Arrays.fill(ink, row*W + X-12, row*W + X+13, (byte)40);
            assertFalse(StaffHeadAssignment.spreadUpperLedgers(ink,W,H,X,y,GAP,step));
            Arrays.fill(ink, top*W + X-40, top*W + X+41, (byte)40);
            assertTrue(StaffHeadAssignment.spreadUpperLedgers(ink,W,H,X,y,GAP,step));
            if (step == 12) {
                var crossing = ink.clone();
                Arrays.fill(crossing, y*W + X-14, y*W + X+15, (byte)40);
                assertFalse(StaffHeadAssignment.spreadUpperLedgers(crossing,W,H,X,y,GAP,step));
            }
            Arrays.fill(ink, first*W + X-12, first*W + X-6, (byte)235);
            assertFalse(StaffHeadAssignment.spreadUpperLedgers(ink,W,H,X,y,GAP,step));
            Arrays.fill(ink, first*W + X-38, first*W + X+39, (byte)40);
            assertFalse(StaffHeadAssignment.spreadUpperLedgers(ink,W,H,X,y,GAP,step));
        }
    }
    @Test public void anInsetUpperStemNeedsModelAndDualPlaneEvidence() {
        byte[] a = paper(245), labels = new byte[W * H];
        int x = X, y = 60, right = x + 8;
        labels[y * W + x] = OmrMeasurePostProcessor.NOTEHEAD;
        for (int j = -4; j <= 4; j++)
            Arrays.fill(a, (y+j)*W+x-5, (y+j)*W+x+6, (byte)0);
        for (int j = 0; j < 3; j++)
            Arrays.fill(a, (y+GAP*j)*W+x-8, (y+GAP*j)*W+x+9, (byte)0);
        for (int row = y - 21; row <= y; row++) a[row * W + x + 4] = 0;
        byte[] b = a.clone();
        int top = y + 3 * GAP;
        assertFalse(UpperLedgerEvidence.shortUpperLedger(labels, a, b, W, H, x, y, right, top, GAP));
        for (int row = y - 21; row < y - 4; row++)
            labels[row * W + x + 4] = OmrMeasurePostProcessor.STEM_OR_REST;
        assertTrue(UpperLedgerEvidence.shortUpperLedger(labels, a, b, W, H, x, y, right, top, GAP));
        for (int row = y - 21; row < y - 14; row++) b[row * W + x + 4] = (byte)245;
        assertFalse(UpperLedgerEvidence.shortUpperLedger(labels, a, b, W, H, x, y, right, top, GAP));
    }

    @Test public void shaftThroughTwoOrThreeLedgerRulesNeedsInkAndSemanticSupport() {
        for (int halfSteps : new int[]{5,6}) {
            int y = 40, x = 140, g = 14, top = y + g*halfSteps/2;
            byte[] ink = paper(238), labels = new byte[W*H];
            labels[y*W+x] = OmrMeasurePostProcessor.NOTEHEAD;
            for (int dy = -5; dy <= 5; dy++)
                Arrays.fill(ink, (y+dy)*W+x-7, (y+dy)*W+x+8, (byte)23);
            for (int row = y; row <= top+g; row++) ink[row*W+x-7] = 23;
            for (int line = 2; line <= halfSteps; line += 2) {
                int p = (top-line*g/2)*W+x;
                Arrays.fill(ink, p-10, p+11, (byte)23);
            }
            byte[] other = ink.clone();
            assertFalse(RemoteLedgerEvidence.soloLedgerShaft(labels, ink, other, W, H, x, y, g, top) >= 0);
            for (int row = y+5; row <= top+g; row++)
                labels[row*W+x-7] = OmrMeasurePostProcessor.STEM_OR_REST;
            assertTrue(RemoteLedgerEvidence.soloLedgerShaft(labels, ink, other, W, H, x, y, g, top) >= 0);
            int p = (top-g)*W+x;
            Arrays.fill(other, p-10, p+11, (byte)238);
            assertFalse(RemoteLedgerEvidence.soloLedgerShaft(labels, ink, other, W, H, x, y, g, top) >= 0);
            assertFalse(RemoteLedgerEvidence.soloLedgerShaft(labels, other, ink, W, H, x, y, g, top) >= 0);
        }
    }

    @Test public void aPrintedHookVetoesTheBareShaftReading() {
        byte[] a = paper(232);
        int g = 14, x = X, top = 60;
        for (int row = top-30; row <= top+20; row++) a[row*W+x] = 35;
        for (int row = top; row <= top + g; row += g)
            Arrays.fill(a, row*W+x-17, row*W+x+18, (byte)20);
        byte[] b = a.clone();
        assertTrue(RemoteLedgerEvidence.bareSoloTail(a,b,W,H,x,top,g));
        Arrays.fill(b, (top+7)*W+x, (top+7)*W+x+16, (byte)20);
        assertFalse(RemoteLedgerEvidence.bareSoloTail(a,b,W,H,x,top,g));
        assertFalse(RemoteLedgerEvidence.bareSoloTail(b,a,W,H,x,top,g));
    }


    @Test public void shiftedThirdLedgerMustUseTheSameAxisInBothPlanes() throws Exception {
        int gap = 18, y = 24, floor = 156;
        var staff = new OmrScoreInterpreter.Staff(floor-4*gap, floor, gap);
        staff.count = 1;
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var make = type.getDeclaredConstructor(int.class, int.class, int.class, int.class, int.class, float.class, float.class);
        make.setAccessible(true);
        var head = make.newInstance(300, X-11, X+11, y-9, y+9, (float)X, (float)y);
        var read = LedgerPitchCorrection.class.getDeclaredMethod("staffLedgerStep",
                OmrScoreInterpreter.Staff.class, byte[].class, byte[].class, int.class, int.class,
                type, float.class, float.class);
        read.setAccessible(true);
        byte[] left = paper(238), right = paper(238);
        for (byte[] ink : new byte[][]{left, right}) {
            int axis = ink == left ? X-2 : X+2;
            for (int row = y-7; row <= y+7; row++)
                Arrays.fill(ink,row*W+X-9,row*W+X+10,(byte)28);
            for (int dy : new int[]{0, 20, 38})
                Arrays.fill(ink,(y+dy)*W+axis-14,(y+dy)*W+axis+15,(byte)30);
            Arrays.fill(ink,(y+58)*W+X-41,(y+58)*W+X+42,(byte)25);
            assertTrue((int)read.invoke(null,staff,ink,ink.clone(),W,H,head,(float)floor,(float)gap) == 14);
        }
        assertTrue((int)read.invoke(null,staff,left,right,W,H,head,(float)floor,(float)gap) == 15);
    }

    @Test public void lowerStaffUsesTwoPlanesForASpaceAboveTheFirstLedger() throws Exception {
        var staff = new OmrScoreInterpreter.Staff(69,117,GAP);
        staff.count = 2;
        staff.index = 1;
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var make = type.getDeclaredConstructor(int.class, int.class, int.class, int.class, int.class, float.class, float.class);
        make.setAccessible(true);
        var head = make.newInstance(149, X-8, X+8, 39, 51, (float)X, 45f);
        var read = LedgerPitchCorrection.class.getDeclaredMethod("staffLedgerStep",
                OmrScoreInterpreter.Staff.class, byte[].class, byte[].class, int.class, int.class,
                type, float.class, float.class);
        read.setAccessible(true);
        byte[] ink = paper(230);
        for (int row=40; row<=50; row++)
            Arrays.fill(ink, row*W+X-7, row*W+X+8, (byte)25);
        Arrays.fill(ink, 52*W+X-12, 52*W+X+13, (byte)25);
        byte[] incomplete = ink.clone();
        Arrays.fill(ink, 67*W+X-40, 67*W+X+41, (byte)25);
        assertTrue((int)read.invoke(null, staff, ink, ink.clone(), W, H, head, 117f, (float)GAP) == 11);
        assertTrue((int)read.invoke(null, staff, ink, incomplete, W, H, head, 117f, (float)GAP) == 12);
    }

    @Test public void aFlatMayOccupyOnlyTheLeftFlankOfItsOwnLedger() {
        byte[] ink = paper(230);
        int y = 45;
        for (int d : new int[]{0, 14})
            Arrays.fill(ink, (y+d)*W+X-12, (y+d)*W+X+13, (byte)25);
        Arrays.fill(ink, (y+28)*W+X-40, (y+28)*W+X+41, (byte)25);
        Arrays.fill(ink, y*W+X-23, y*W+X-16, (byte)20);
        assertFalse(StaffHeadAssignment.spreadUpperLedgers(ink,W,H,X,y,GAP,13));
        assertTrue(StaffHeadAssignment.spreadUpperLedgers(ink,W,H,X,y,GAP,13,true));
        var outer = ink.clone();
        Arrays.fill(outer, y*W+X+15, y*W+X+24, (byte)20);
        assertFalse(StaffHeadAssignment.spreadUpperLedgers(outer,W,H,X,y,GAP,13,true));
        Arrays.fill(ink, (y+14)*W+X-23, (y+14)*W+X-16, (byte)20);
        assertFalse(StaffHeadAssignment.spreadUpperLedgers(ink,W,H,X,y,GAP,13,true));
    }

    @Test public void pairedPitchesUseTheWholeLedgerStackOnEitherStaff() {
        int y = 45;
        byte[] a = paper(230), blank = a.clone();
        for (int d : new int[]{0, 14})
            Arrays.fill(a, (y+d)*W+X-12, (y+d)*W+X+13, (byte)25);
        Arrays.fill(a, (y+28)*W+X-40, (y+28)*W+X+41, (byte)25);
        for (int staff = 0; staff < 2; staff++) {
            int key = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
            assertTrue(RegionalPitchFrames.pairedLedgerStep(null,a,a.clone(),W,H,X,y,GAP,13,staff,key) == 12);
            assertTrue(RegionalPitchFrames.pairedLedgerStep(null,a,a.clone(),W,H,X,y,GAP,12,staff,key) == 12);
            assertTrue(RegionalPitchFrames.pairedLedgerStep(null,a,blank,W,H,X,y,GAP,13,staff,key) == 13);
            assertTrue(RegionalPitchFrames.pairedLedgerStep(null,a,a,W,H,X,y,GAP,13,staff,key) == 13);
        }
    }

    @Test public void thickRawEdgeCannotOverrideACenteredLedger() {
        int y = 45, key = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        byte[] a = paper(230);
        for (int d = 5; d <= 9; d++) Arrays.fill(a, (y+d)*W+X-14, (y+d)*W+X+15, (byte)25);
        Arrays.fill(a,(y+24)*W+X-40,(y+24)*W+X+41,(byte)25);
        byte[] raw = a.clone();
        for (int d = 3; d <= 4; d++) Arrays.fill(raw,(y+d)*W+X-14,(y+d)*W+X+15,(byte)25);
        assertFalse(StaffHeadAssignment.spreadUpperLedgers(raw,W,H,X,y,14,12));
        assertTrue(RegionalPitchFrames.pairedLedgerStep(null,a,raw,W,H,X,y,14,12,1,key) == 11);
        Arrays.fill(raw,y*W+X-14,y*W+X+15,(byte)25);
        assertTrue(RegionalPitchFrames.pairedLedgerStep(null,a,raw,W,H,X,y,14,12,1,key) == 12);
    }

    @Test public void shortStackedLedgersNeedTheLowerHeadAndBothUpperRails() {
        int y = 45, key = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        byte[] a = paper(230), labels = new byte[W*H];
        for (int d : new int[]{0, 12})
            Arrays.fill(a,(y+d)*W+X-8,(y+d)*W+X+9,(byte)25);
        Arrays.fill(a,(y+27)*W+X-40,(y+27)*W+X+41,(byte)25);
        assertTrue(RegionalPitchFrames.pairedLedgerStep(labels,a,a.clone(),W,H,X,y,GAP,13,0,key) == 13);
        for (int d = 18; d <= 25; d++)
            Arrays.fill(labels,(y+d)*W+X-6,(y+d)*W+X+7,OmrMeasurePostProcessor.NOTEHEAD);
        assertTrue(RegionalPitchFrames.pairedLedgerStep(labels,a,a.clone(),W,H,X,y,GAP,13,0,key) == 12);
        assertTrue(RegionalPitchFrames.pairedLedgerStep(labels,a,a.clone(),W,H,X,y,GAP,13,1,key) == 13);
        byte[] wide = a.clone();
        for (int d : new int[]{0, 12})
            Arrays.fill(wide,(y+d)*W+X-12,(y+d)*W+X+13,(byte)25);
        assertTrue(StaffHeadAssignment.spreadUpperLedgers(wide,W,H,X,y,GAP,13));
        assertTrue(RegionalPitchFrames.pairedLedgerStep(labels,wide,a,W,H,X,y,GAP,13,0,key) == 12);
        for (int d : new int[]{0, 12, 27}) {
            byte[] raw = a.clone();
            Arrays.fill(raw,(y+d)*W+X-40,(y+d)*W+X+41,(byte)230);
            assertTrue(RegionalPitchFrames.pairedLedgerStep(labels,a,raw,W,H,X,y,GAP,13,0,key) == 13);
        }
    }

    @Test public void curvedLedgerDyadRequiresCompleteRulesStemAndLedger() {
        int y = 124;
        byte[] ink = paper(245);
        for (int line = 0; line < 5; line++) {
            for (int dx = -40; dx <= 40; dx++) {
                int center = y - 18 - line * GAP + Math.round(dx * .15f);
                for (int dy = -1; dy <= 1; dy++) ink[(center+dy)*W+X+dx] = 30;
            }
        }
        Arrays.fill(ink, (y-6)*W+X-11, (y-6)*W+X+12, (byte)30);
        assertTrue(PrintedPitchSteps.descendingLedgerFrame(ink,W,H,X,y,GAP) == null);
        for (int row = y-24; row <= y+13; row++) ink[row*W+X-6] = 30;
        float[] phase = PrintedPitchSteps.descendingLedgerFrame(ink,W,H,X,y,GAP);
        assertTrue(phase != null && Math.round(2*(phase[0]-y)/phase[1]) == -3);
        byte[] clipped = ink.clone();
        Arrays.fill(clipped, 0, (y-60)*W, (byte)245);
        assertTrue(PrintedPitchSteps.descendingLedgerFrame(clipped,W,H,X,y,GAP) == null);
        Arrays.fill(ink, (y-6)*W+X-11, (y-6)*W+X+12, (byte)245);
        assertTrue(PrintedPitchSteps.descendingLedgerFrame(ink,W,H,X,y,GAP) == null);
    }

    @Test public void countShortLedgersBeforeRoundingASpreadSpace() {
        int x = X, y = 30, gap = 14;
        for (int lines = 2; lines <= 3; lines++) {
            int top = y+gap*lines+11;
            byte[] a = paper(240), labels = new byte[W*H];
            for (int i = 0; i < 4; i++) Arrays.fill(a,(top+i*gap)*W+x-38,(top+i*gap)*W+x+39,(byte)30);
            for (int row = y-5; row <= y+5; row++) Arrays.fill(a,row*W+x-8,row*W+x+9,(byte)30);
            for (int i = 0; i < lines; i++) Arrays.fill(a,(y+7+i*gap)*W+x-13,(y+7+i*gap)*W+x+14,(byte)30);
            labels[y*W+x] = OmrMeasurePostProcessor.NOTEHEAD;
            for (int j = y; j < top+gap; j++) {
                a[j*W+x-8] = 30;
                labels[j*W+x-8] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
            byte[] b = a.clone();
            assertTrue(BassLedgerEvidence.highLedgerSpace(labels,a,b,W,H,x,y,gap) == 9+2*lines);
            Arrays.fill(b,y*W+x-13,y*W+x+14,(byte)30);
            Arrays.fill(a,y*W+x-13,y*W+x+14,(byte)30);
            assertTrue(BassLedgerEvidence.highLedgerSpace(labels,a,b,W,H,x,y,gap) == 0);
            Arrays.fill(a,y*W+x-13,y*W+x+14,(byte)240);
            Arrays.fill(b,(y+7+gap)*W+x-13,(y+7+gap)*W+x+14,(byte)240);
            assertTrue(BassLedgerEvidence.highLedgerSpace(labels,a,b,W,H,x,y,gap) == 0);
        }
    }


    @Test public void throughChordNeedsAnUnbrokenAxisAndABareTip() {
        int top = 68, gap = 10, y = top-5*gap, x = X;
        byte[] a = paper(236), labels = new byte[W*H];
        for (int row = y; row < top; row += gap)
            Arrays.fill(a, row*W+x-9, row*W+x+10, (byte)25);
        for (int row = y; row <= top+8*gap; row++) a[row*W+x-6] = 25;
        for (int cy : new int[]{y, y+gap, top+6*gap}) for (int row = cy-4; row <= cy+4; row++) {
            Arrays.fill(a, row*W+x-6, row*W+x+7, (byte)25);
            Arrays.fill(labels, row*W+x-6, row*W+x+7, OmrMeasurePostProcessor.NOTEHEAD);
        }
        byte[] b = a.clone();
        assertTrue(RemoteLedgerEvidence.bareThroughChord(labels,a,b,W,H,x,y,top,gap));
        b[(top+5)*W+x-6] = (byte)240;
        assertFalse(RemoteLedgerEvidence.bareThroughChord(labels,a,b,W,H,x,y,top,gap));
        b = a.clone();
        Arrays.fill(b, (top+8*gap)*W+x-6, (top+8*gap)*W+x+7, (byte)20);
        assertFalse(RemoteLedgerEvidence.bareThroughChord(labels,a,b,W,H,x,y,top,gap));
        assertFalse(RemoteLedgerEvidence.bareThroughChord(labels,b,a,W,H,x,y,top,gap));
    }


    @Test public void detachedDiagonalNeedsOpenWholeAndNoShaft() {
        int y = 118, mark = 84;
        byte[] ink = paper(240);
        for (int dx=-8; dx<=8; dx++) {
            int center = mark - Math.round(dx*.5f);
            for(int j=-2; j<=2; j++) ink[(center+j)*W+X+dx] = 32;
            if (Math.abs(dx)>4) ink[(y+2)*W+X+dx] = 32;
        }
        assertTrue(PrintedTremoloOwnership.isolatedWholeSlash(ink,W,H,X,y,mark,GAP));
        ink[(y+2)*W+X] = 32;
        assertFalse(PrintedTremoloOwnership.isolatedWholeSlash(ink,W,H,X,y,mark,GAP));
        ink[(y+2)*W+X] = (byte)240;
        for(int j=-10; j<=10; j++) ink[(mark+j)*W+X+7] = 32;
        assertFalse(PrintedTremoloOwnership.isolatedWholeSlash(ink,W,H,X,y,mark,GAP));
    }

    @Test public void compactDotRoundsOnlyAtResolvedScale() {
        assertTrue(PrintedTremoloOwnership.compactDotFill(35,8,10));
        assertFalse(PrintedTremoloOwnership.compactDotFill(34,8,10));
        assertFalse(PrintedTremoloOwnership.compactDotFill(7,4,4));
    }

    @Test public void displacedUnisonRequiresBothAlignedDots() throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var head = ctor.newInstance(140,X-8,X+8,74,86,(float)X,80f);
        var pair = OpposedStemTips.class.getDeclaredMethod("pairedUnisonDots",
                byte[].class, int.class, int.class, type, float.class);
        pair.setAccessible(true);
        byte[] ink = paper(240);
        for(int cy : new int[]{74,86}) {
            for (int j=-3; j<=3; j++)
                for (int i=-3; i<=3; i++)
                    if (i*i+j*j <= 9) ink[(cy+j)*W+X+15+i] = 22;
            assertTrue((boolean)pair.invoke(null, ink,W,H,head,(float)GAP) == (cy == 86));
        }
    }


    @Test public void displacedSecondRejectsOpposingStem() {
        byte[] ink=paper(245);
        for (int i=85;i<=115;i++) ink[i*W+X]=24;
        assertTrue(BassRailContinuity.sharedDownstroke(ink,W,H,X,80,74,GAP));
        for (int i=40;i<=70;i++) ink[i*W+X]=24;
        assertFalse(BassRailContinuity.sharedDownstroke(ink,W,H,X,80,74,GAP));
        assertFalse(BassRailContinuity.sharedDownstroke(paper(245),W,H,X,80,74,GAP));
    }

    @Test public void sharedSharpOnlyCarriesOnItsOwnRow() throws Exception {
        var type=Class.forName(OmrScoreInterpreter.class.getName()+"$Component");
        var component=type.getDeclaredConstructors()[0];
        component.setAccessible(true);
        var note=Class.forName(OmrScoreInterpreter.class.getName()+"$DetectedNote");
        var detected=note.getDeclaredConstructors()[0];
        detected.setAccessible(true);
        var event=note.getDeclaredMethod("event");
        event.setAccessible(true);
        var choice=OmrScoreInterpreter.WrittenAccidentalChoice.class.getDeclaredConstructor(
                int.class,Object.class,Object.class,int.class,int.class,boolean.class);
        choice.setAccessible(true);
        var resolve=AccidentalState.class.getDeclaredMethod("resolveSecondSigns",java.util.List.class,
                java.util.IdentityHashMap.class,java.util.IdentityHashMap.class,
                byte[].class,byte[].class,byte[].class,int.class,int.class,java.util.IdentityHashMap.class);
        resolve.setAccessible(true);
        for (boolean shared : new boolean[]{true,false}) {
            var notes=new java.util.ArrayList<Object>();
            var choices=new java.util.IdentityHashMap<Object,Object>();
            Object sign=null;
            for(int i=0;i<2;i++){
                int x=130-i*20, y=90-i*8;
                var head=component.newInstance(244,x-10,x+10,y-8,y+8,(float)x,(float)y);
                var n=new ScoreNoteEvent(0,.2f,2+i,0,1,y/(float)H,false)
                        .withBeamAndStem(1,0,0).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP);
                notes.add(detected.newInstance(n,head,16f));
                if (!shared || sign==null) sign=component.newInstance(360,76,94,y-22,y+22,85f,(float)y);
                choices.put(head,choice.newInstance(ScoreNoteEvent.ACCIDENTAL_SHARP,sign,head,1,1,false));
            }
            resolve.invoke(null,notes,choices,new java.util.IdentityHashMap<>(),new byte[W*H],
                    paper(240),paper(240),W,H,new java.util.IdentityHashMap<>());
            assertTrue(((ScoreNoteEvent)event.invoke(notes.get(0))).writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_SHARP);
            assertTrue(((ScoreNoteEvent)event.invoke(notes.get(1))).writtenAccidental()==(shared
                    ? ScoreNoteEvent.ACCIDENTAL_FROM_KEY : ScoreNoteEvent.ACCIDENTAL_SHARP));
        }
    }

    @Test public void naturalBetweenSecondsNeedsBothSourceBars() throws Exception {
        var method=CurvedFlagEvidence.class.getDeclaredMethod("cancellingSecond",byte[].class,
                byte[].class,byte[].class,int.class,int.class,int.class,int.class,float.class,float.class);
        method.setAccessible(true);
        byte[] labels=new byte[W*H], ink=paper(244);
        for(int y=68; y<=112; y++) {
            for(int dx=-5;dx<=5;dx++) {
                if (!(dx==-5 && y<=98 || dx==5 && y>=82 || Math.abs(Math.abs(y-90)-8)<=2)) continue;
                int at=y*W+X+dx;
                ink[at]=35;
                labels[at]=OmrMeasurePostProcessor.CLEF_OR_KEY;
            }
        }
        assertTrue(method.invoke(null,labels,ink,ink.clone(),W,H,X-15,X+15,90f,16f)!=null);
        assertTrue(method.invoke(null,labels,ink,paper(244),W,H,X-15,X+15,90f,16f)==null);
        assertTrue(method.invoke(null,new byte[W*H],ink,ink.clone(),W,H,X-15,X+15,90f,16f)==null);
    }


    @Test public void countCenteredLedgersBeforeExtrapolatingFromStaffSpacing() {
        for (int paper : new int[] {240, 143}) {
            for (int lines : new int[] {1, 2}) {
                int y = 32, end = y + (lines == 1 ? 36 : 13);
                int base = (lines == 1 ? y : end) + 17;
                byte[] ink = paper(paper);
                for (int row = y; row <= end+10; row++) ink[row*W+X-7] = 25;
                for (int cy : new int[] {y, end}) {
                    for (int row = cy-5; row <= cy+5; row++)
                        Arrays.fill(ink, row*W+X-7, row*W+X+8, (byte)32);
                    if (cy == end && lines == 1) continue;
                    for (int row = cy-1; row <= cy+1; row++)
                        Arrays.fill(ink, row*W+X-12, row*W+X+13, (byte)28);
                }
                assertTrue(UpperLedgerChains.extendedLedgerColumn(ink,W,H,X,y,end,GAP) == 0);
                Arrays.fill(ink, base*W+X-32, base*W+X+33, (byte)25);
                assertTrue(UpperLedgerChains.extendedLedgerColumn(ink,W,H,X,y,end,GAP) == 8+2*lines);
                byte[] cut = ink.clone();
                for (int row = end+1; row <= end+10; row++) cut[row*W+X-7] = (byte)paper;
                assertTrue(UpperLedgerChains.extendedLedgerColumn(cut,W,H,X,y,end,GAP) == 0);
                for (int row = y-1; row <= y+1; row++)
                    Arrays.fill(ink, row*W+X-36, row*W+X+37, (byte)28);
                assertTrue(UpperLedgerChains.extendedLedgerColumn(ink,W,H,X,y,end,GAP) == 0);
            }
        }
    }

    @Test public void pairedThirdLedgerRequiresThreeShortRailsAndAStaffInBothPlanes() {
        int y = 34, key = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        for (int radius : new int[]{9, 11}) {
            byte[] ink = paper(242);
            for (int row = y-4; row <= y+4; row++)
                Arrays.fill(ink, row*W+X-6, row*W+X+7, (byte)35);
            for (int dy : new int[]{0, 13, 26, 40}) {
                int reach = dy == 40 ? 34 : radius;
                Arrays.fill(ink, (y+dy)*W+X-reach, (y+dy)*W+X+reach+1, (byte)30);
            }
            byte[] raw = ink.clone();
            assertTrue(RegionalPitchFrames.pairedLedgerStep(null,ink,raw,W,H,X,y,GAP,15,0,key) == 14);
            assertTrue(RegionalPitchFrames.pairedLedgerStep(null,ink,raw,W,H,X,y,GAP,15,1,key) == 15);
            for (int dy : new int[]{0, 13, 26, 40}) {
                byte[] missing = raw.clone();
                Arrays.fill(missing, (y+dy)*W+X-35, (y+dy)*W+X+36, (byte)242);
                assertTrue(RegionalPitchFrames.pairedLedgerStep(null,ink,missing,W,H,X,y,GAP,15,0,key) == 15);
                assertTrue(RegionalPitchFrames.pairedLedgerStep(null,missing,raw,W,H,X,y,GAP,15,0,key) == 15);
            }
        }
    }


    @Test public void remoteThirdLedgerRequiresThreeShortLinesAndAnAttachedDownstem() {
        int x=100, y=50, g=14;
        byte[] ink=paper(234), map=new byte[W*H];
        for (int dy=-7; dy<=7; dy++)
            for (int dx=-10; dx<=10; dx++)
                if (dx*dx+2*dy*dy <= 100) ink[(y+dy)*W+x+dx]=25;
        for (int j=0;j<=3;j++)
            for (int k=-1;k<=1;k++) {
                int center=(y+j*g+k)*W+x, r=j==3 ? 46 : 15;
                Arrays.fill(ink,center-r,center+r+1,(byte) 42);
            }
        for (int row=y;row<=y+4*g;row++) {
            ink[row*W+x-9]=40;
            map[row*W+x-9]=OmrMeasurePostProcessor.STEM_OR_REST;
        }
        assertTrue(StaffHeadAssignment.descendingThirdLedger(map,ink,ink.clone(),W,H,x,y,y+3*g,g));
        byte[] partial=ink.clone();
        Arrays.fill(partial,(y+g-2)*W,(y+g+3)*W,(byte) 231);
        assertFalse(StaffHeadAssignment.descendingThirdLedger(map,ink,partial,W,H,x,y,y+3*g,g));
        Arrays.fill(map,(byte) 0);
        assertFalse(StaffHeadAssignment.descendingThirdLedger(map,ink,ink.clone(),W,H,x,y,y+3*g,g));
    }

    @Test
    public void ledgerWingsCrossedByOneSharedStemSupportBothHeads() throws Exception {
        assertTrue(dyad(61, true, true, true, true));
        assertTrue(dyad(77, true, true, true, true));
    }

    @Test
    public void sharedShaftRequiresBothSourceOvalsAndFinitePhasedRules() throws Exception {
        assertFalse(dyad(61, false, true, true, true));
        assertFalse(dyad(61, true, false, true, true));
        assertFalse(dyad(61, true, true, false, true));
        assertFalse(dyad(61, true, true, true, false));
    }

    private static boolean dyad(int top, boolean partner, boolean shaft, boolean inner, boolean finite)
            throws Exception {
        int w = 240, h = 230;
        byte[] gray = new byte[w * h];
        Arrays.fill(gray, (byte) 255);
        for (int y = top; y <= 109; y += 16) {
            Arrays.fill(gray, y * w + (finite ? 82 : 5), y * w + (finite ? 119 : 225), (byte) 90);
        }
        for (int y = top; y <= 155; y++) Arrays.fill(gray, y * w + 89, y * w + 92, (byte) 10);
        for (int cy : new int[]{top, 93}) {
            for (int y = -8; y <= 8; y++) for (int x = -11; x <= 11; x++) {
                if (64*x*x + 121*y*y <= 64*121) gray[(cy + y)*w + 100 + x] = 10;
            }
        }
        byte[] raw = gray.clone();
        if (!shaft) Arrays.fill(raw, 72*w + 88, 72*w + 93, (byte) 255);
        if (!inner) Arrays.fill(raw, 109*w + 92, 109*w + 120, (byte) 255);
        var owner = OmrScoreInterpreter.class;
        var component = Class.forName(owner.getName() + "$Component");
        var staff = Class.forName(owner.getName() + "$Staff");
        var box = component.getDeclaredConstructors()[0];
        var frame = staff.getDeclaredConstructors()[0];
        box.setAccessible(true);
        frame.setAccessible(true);
        var high = box.newInstance(275, 89, 111, top - 8, top + 8, 100f, (float) top);
        var low = box.newInstance(275, 89, 111, 85, 101, 100f, 93f);
        var row = frame.newInstance(125f, 189f, 16f);
        var proof = UpperLedgerEvidence.class.getDeclaredMethod("filledBeamedDyadLedger", byte[].class, byte[].class,
                byte[].class, int.class, int.class, component, staff, java.util.List.class, java.util.List.class);
        proof.setAccessible(true);
        return (boolean) proof.invoke(null, new byte[w*h], gray, raw, w, h, high, row,
                java.util.List.of(row), partner ? java.util.List.of(high, low) : java.util.List.of(high));
    }
}
