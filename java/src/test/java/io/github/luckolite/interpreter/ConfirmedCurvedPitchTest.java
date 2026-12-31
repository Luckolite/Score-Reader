// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ConfirmedCurvedPitchTest {
    private static final int WIDTH = 380, HEIGHT = 380, HEAD_X = 154;
    private static final int BOTTOM = 220, GAP = 16;

    @Test
    public void curvedOpeningNeedsTwoMatchingSteepFiveRuleImages() {
        byte[] paper = new byte[WIDTH * HEIGHT];
        Arrays.fill(paper, (byte) 236);
        for (int x = HEAD_X - 70; x <= HEAD_X + 70; x++) {
            int bottom = BOTTOM + Math.round((x - HEAD_X) * -.156f);
            for (int i = 0; i < 5; i++) {
                int at = (bottom - i * 14) * WIDTH + x;
                paper[at] = paper[at + WIDTH] = 29;
            }
        }
        float[] phase = curvedOpening(paper, paper.clone());
        assertNotNull(phase);
        assertEquals(BOTTOM, phase[0], 1);
        assertEquals(14, phase[1], .5f);
        assertNotNull(StaffLocalRules.recedingOpening(paper, paper.clone(), WIDTH, HEIGHT,
                HEAD_X, BOTTOM - 56, HEAD_X - 10, HEAD_X + 10, BOTTOM - 10, 12));
        assertNull(curvedOpening(paper, paper));
        assertNull(curvedOpening(paper, new byte[paper.length]));
    }

    private static float[] curvedOpening(byte[] first, byte[] second) {
        return StaffLocalRules.recedingOpening(first, second, WIDTH, HEIGHT, HEAD_X, BOTTOM - 14,
                HEAD_X - 10, HEAD_X + 10, BOTTOM - 36, 12);
    }

    @Test
    public void upperTrackNeedsConfirmedFlattening() {
        byte[] paper = new byte[WIDTH*HEIGHT];
        Arrays.fill(paper, (byte)225);
        for (int j=0; j<5; j++) {
            int start = (BOTTOM-j*GAP)*WIDTH;
            Arrays.fill(paper, start+48, start+273, (byte)48);
        }
        int y = BOTTOM - GAP;
        byte[] inclined = staff(0, false);
        assertNull(StaffLocalRules.closingUpperTrack(inclined, inclined.clone(), WIDTH, HEIGHT, HEAD_X,
                y, HEAD_X - 10, HEAD_X + 10, BOTTOM + GAP, GAP, .11f));
        var phase = StaffLocalRules.closingUpperTrack(paper, paper.clone(), WIDTH, HEIGHT, HEAD_X,
                y, HEAD_X - 10, HEAD_X + 10, BOTTOM + GAP, GAP, .11f);
        assertNotNull(phase);
        assertEquals(BOTTOM, phase[0], 1);
        assertNull(StaffLocalRules.closingUpperTrack(paper, paper.clone(), WIDTH, HEIGHT, HEAD_X,
                y, HEAD_X - 10, HEAD_X + 10, BOTTOM + GAP, GAP, .02f));
        assertNull(StaffLocalRules.closingUpperTrack(paper, staff(GAP, false), WIDTH, HEIGHT, HEAD_X,
                y, HEAD_X - 10, HEAD_X + 10, BOTTOM + GAP, GAP, .11f));
    }

    @Test
    public void bothRasterPlanesMustSupportFiveRulesOnBothSides() {
        byte[] source = staff(0, false);
        byte[] prepared = staff(0, false);
        var phase = fit(prepared, source, BOTTOM - GAP);
        assertNotNull(phase);
        assertEquals(BOTTOM, phase.bottom(), 1);
        assertEquals(GAP, phase.gap(), .4f);
        assertNull(fit(staff(GAP, false), source, BOTTOM - GAP));
        assertNull(fit(prepared, staff(0, true), BOTTOM - GAP));
    }

    @Test
    public void retainedFartherRailsCanVerifyAPartiallyOccludedStaff() {
        byte[] source = staff(0, false);
        byte[] prepared = staff(0, false);
        for (int x = HEAD_X + 10; x <= HEAD_X + 55; x++) {
            int y = BOTTOM - 3 * GAP + Math.round((x - HEAD_X) * .104f);
            source[y * WIDTH + x] = (byte) 225;
            prepared[y * WIDTH + x] = (byte) 225;
        }
        var phase = fit(prepared, source, BOTTOM - GAP);
        assertNotNull(phase);
        assertEquals(BOTTOM, phase.bottom(), 1);
        assertEquals(GAP, phase.gap(), .4f);
        assertNull(fit(prepared, staff(0, true), BOTTOM - GAP));
    }

    @Test
    public void aSlopingLedgerMustBeShortAndPresentOnBothSidesInBothPlanes() {
        byte[] ledger = ledger(HEAD_X - 13, HEAD_X + 13, -.156f);
        byte[] opposite = ledger(HEAD_X - 13, HEAD_X + 13, .156f);
        byte[] extended = ledger(HEAD_X - 32, HEAD_X + 32, -.156f);
        byte[] oneSide = ledger(HEAD_X - 13, HEAD_X - 7, -.156f);
        assertTrue(hasLedger(ledger, ledger.clone()));
        assertFalse(hasLedger(ledger, opposite));
        assertFalse(hasLedger(ledger, extended));
        assertFalse(hasLedger(ledger, oneSide));
    }

    private static boolean hasLedger(byte[] source, byte[] prepared) {
        return OmrScoreInterpreter.confirmedSlopedLedger(prepared, source, WIDTH, HEIGHT,
                HEAD_X, HEAD_X - 7, HEAD_X + 7, BOTTOM - 5 * GAP, GAP, -.156f);
    }

    private static byte[] ledger(int from, int through, float slope) {
        byte[] raster = new byte[WIDTH * HEIGHT];
        Arrays.fill(raster, (byte) 225);
        for (int x = from; x <= through; x++) {
            int y = BOTTOM - 5 * GAP + Math.round((x - HEAD_X) * slope);
            raster[y * WIDTH + x] = 48;
        }
        return raster;
    }

    @Test
    public void recenterOnlyAnUnambiguousDriftWithinTheSameStaff() {
        byte[] source = staff(0, false);
        var phase = recenter(source, GAP * 2);
        assertNotNull(phase);
        assertEquals(BOTTOM, phase.bottom(), 1);
        assertNotNull(recenter(source, -GAP));
        assertNull(recenter(source, GAP / 2));
        assertNull(recenter(source, 3 * GAP));
        assertNull(recenter(staff(0, true), GAP));
        assertNull(recenter(staff(GAP, false), GAP));
    }

    private static StaffLocalRules.CurvedPhase recenter(byte[] source, float drift) {
        return StaffLocalRules.displacedMeasurePhase(staff(0, false), source, WIDTH, HEIGHT,
                HEAD_X, BOTTOM - GAP, HEAD_X - 7, HEAD_X + 7, BOTTOM - 2 * GAP, GAP,
                BOTTOM + drift, GAP);
    }

    private static StaffLocalRules.CurvedPhase fit(byte[] prepared, byte[] source, float y) {
        return StaffLocalRules.confirmedCurvedPhase(prepared, source, WIDTH, HEIGHT,
                HEAD_X, y, HEAD_X - 7, HEAD_X + 7, BOTTOM + 14, GAP, .104f);
    }

    private static byte[] staff(int shift, boolean missingRightRail) {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 225);
        for (int rail = 0; rail < 5; rail++)
            for (int x = 48; x <= 272; x++) {
                if (Math.abs(x - HEAD_X) <= 9 || missingRightRail && rail == 3 && x > HEAD_X) continue;
                int y = BOTTOM + shift - rail * GAP + Math.round((x - HEAD_X) * .104f);
                gray[y * WIDTH + x] = 48;
            }
        return gray;
    }

    @Test public void insetOpeningNeedsBothStaffPlanesAndMatchingLedgerCount() {
        var pair = descendingRules(2);
        assertEquals(12, openingStep(pair, pair.clone(), 12));
        var one = descendingRules(1);
        assertEquals(11, openingStep(one, one.clone(), 11));
        assertEquals(9, openingStep(one, one.clone(), 9));
        assertEquals(-1, openingStep(pair, one, 12));
        assertEquals(-1, openingStep(pair, new byte[pair.length], 12));
        assertEquals(-1, openingStep(pair, pair, 12));
    }

    private static int openingStep(byte[] prepared, byte[] raw, int written) {
        float y = BOTTOM - written * GAP * .5f;
        var phase = StaffLocalRules.insetPhase(prepared, raw, WIDTH, HEIGHT, HEAD_X, y,
                HEAD_X - 9, HEAD_X + 9, BOTTOM - 25, 13.5f);
        return phase == null ? -1 : Math.round(2 * (phase[0] - y) / phase[1]);
    }

    private static byte[] descendingRules(int ledgers) {
        byte[] plane = new byte[WIDTH * HEIGHT];
        Arrays.fill(plane, (byte) 245);
        for (int line = 0; line < 5 + ledgers; line++) {
            int reach = line < 5 ? 90 : 14;
            for (int dx = -reach; dx <= reach; dx++) {
                int y = BOTTOM - line * GAP + Math.round(dx * -.182f);
                plane[y * WIDTH + HEAD_X + dx] = 25;
                plane[(y + 1) * WIDTH + HEAD_X + dx] = 25;
            }
        }
        return plane;
    }

    @Test public void slopingRailsDoNotTurnABareShaftIntoBeams() {
        byte[] plane = descendingRules(0), labels = new byte[plane.length];
        int shaft = HEAD_X - GAP / 2, y = BOTTOM - 4 * GAP, end = y + 56;
        for (int row = y; row <= end; row++) {
            int i = row * WIDTH + shaft;
            labels[i] = OmrMeasurePostProcessor.STEM_OR_REST;
            plane[i] = 20;
        }
        assertTrue(bare(labels, plane));
        assertFalse(bare(new byte[labels.length], plane));
        for (int side : new int[]{-1, 1}) {
            byte[] beamed = plane.clone();
            for (int row = end - 5; row <= end; row++)
                for (int dx = 1; dx < 2 * GAP; dx++) beamed[row * WIDTH + shaft + dx * side] = 20;
            assertFalse(bare(labels, beamed));
        }
        for (int row = end - 12; row <= end; row++)
            plane[row * WIDTH + shaft + (end - row)] = 20;
        assertFalse(bare(labels, plane));
    }

    private static boolean bare(byte[] labels, byte[] plane) {
        return StaffLocalRules.bareSlopingDownstem(labels, plane, plane.clone(), WIDTH, HEIGHT,
                HEAD_X, BOTTOM - 4 * GAP, GAP);
    }

    @Test public void bareStemNeedsTheMeasuredSlopeAfterTheSystemBends() {
        byte[] plane = new byte[WIDTH*HEIGHT], labels = new byte[plane.length];
        Arrays.fill(plane,(byte)245);
        for (int line=0; line<5; line++) for (int dx=-90; dx<=90; dx++) {
            int y = BOTTOM-line*GAP+Math.round(dx*.13f);
            plane[y*WIDTH+HEAD_X+dx] = 20;
            plane[(y+1)*WIDTH+HEAD_X+dx] = 20;
        }
        int shaft = HEAD_X-8, headY = BOTTOM-5*GAP-10, tip = headY+58;
        for (int y=headY; y<=tip; y++) {
            labels[y*WIDTH+shaft] = OmrMeasurePostProcessor.STEM_OR_REST;
            plane[y*WIDTH+shaft] = 20;
        }
        assertFalse(StaffLocalRules.bareSlopingDownstem(labels,plane,plane.clone(),WIDTH,HEIGHT,
                HEAD_X,headY,GAP));
        assertTrue(StaffLocalRules.bareSlopingDownstem(labels,plane,plane.clone(),WIDTH,HEIGHT,
                HEAD_X,headY,GAP,BOTTOM));
        for (int y=tip-6; y<=tip; y++) Arrays.fill(plane,y*WIDTH+shaft,y*WIDTH+shaft+28,(byte)20);
        assertFalse(StaffLocalRules.bareSlopingDownstem(labels,plane,plane.clone(),WIDTH,HEIGHT,
                HEAD_X,headY,GAP,BOTTOM));
    }

    @Test public void upperCompactCapRequiresClearPaperOnBothPlanes() {
        byte[] a = new byte[WIDTH*HEIGHT];
        Arrays.fill(a,(byte)245);
        var empty = a.clone();
        for (int y=BOTTOM-31; y<=BOTTOM; y++)
            Arrays.fill(a,y*WIDTH+HEAD_X+4,y*WIDTH+HEAD_X+7,(byte)20);
        assertTrue(StaffLocalRules.bareCompactUpstem(a,a.clone(),WIDTH,HEIGHT,HEAD_X,BOTTOM,GAP));
        assertFalse(StaffLocalRules.bareCompactUpstem(a,empty,WIDTH,HEIGHT,HEAD_X,BOTTOM,GAP));
        for (int d : new int[]{-1,1}) {
            var b = a.clone();
            for (int j=1; j<18; j++) b[(BOTTOM-31)*WIDTH+HEAD_X+5+d*j] = 20;
            assertFalse(StaffLocalRules.bareCompactUpstem(a,b,WIDTH,HEIGHT,HEAD_X,BOTTOM,GAP));
            assertFalse(StaffLocalRules.bareCompactUpstem(b,a,WIDTH,HEIGHT,HEAD_X,BOTTOM,GAP));
        }
    }

    @Test public void preserveSmallNotesAtTheOppositeStemTip() {
        for (int gap : new int[]{10, 16, 24}) {
            int small = gap * gap / 3;
            assertTrue(StaffLocalRules.competingStemTip(.4f * gap, 4.5f * gap, small, gap));
            assertFalse(StaffLocalRules.competingStemTip(.4f * gap, 4.5f * gap, gap * gap, gap));
            assertFalse(StaffLocalRules.competingStemTip(2 * gap, 4.5f * gap, small, gap));
            assertFalse(StaffLocalRules.competingStemTip(.4f * gap, -4 * gap, small, gap));
        }
    }

    @Test public void ruleOnlyTipRejectsRealRailsAndRequiresSymbolConfusion() {
        byte[] gray = new byte[WIDTH*HEIGHT], mask = new byte[gray.length];
        Arrays.fill(gray, (byte)245);
        int shaft = HEAD_X-9;
        for (int i=0; i<5; i++) for (int j=-2; j<=2; j++) {
            int at = WIDTH*(BOTTOM-i*GAP+j);
            Arrays.fill(gray,at,at+WIDTH,(byte)15);
            Arrays.fill(mask,at,at+WIDTH,OmrMeasurePostProcessor.SYMBOL);
        }
        for (int y=BOTTOM-4*GAP; y<=BOTTOM; y++) gray[y*WIDTH+shaft]=10;
        assertTrue(ruleOnly(mask, gray));
        assertFalse(ruleOnly(new byte[mask.length],gray));
        assertTrue(StaffLocalRules.ruleOnlyDownstem(new byte[mask.length],gray,gray.clone(),WIDTH,HEIGHT,
                HEAD_X,BOTTOM-4*GAP,BOTTOM-GAP,GAP,new int[]{shaft,BOTTOM,1}, false));
        for (int side : new int[]{-1,1}) {
            var beam = gray.clone();
            for (int dx=1; dx<2*GAP; dx++)
                for (int row=BOTTOM-6; row<=BOTTOM; row++) beam[row*WIDTH+shaft+side*dx]=15;
            assertFalse(ruleOnly(mask,beam));
            assertFalse(StaffLocalRules.ruleOnlyDownstem(mask,beam,beam.clone(),WIDTH,HEIGHT,
                    HEAD_X,BOTTOM-4*GAP,BOTTOM,GAP,new int[]{shaft,BOTTOM,1}, true));
        }
        for (int j=0; j<=GAP; j++)
            for (int dx=0; dx<3; dx++) gray[(BOTTOM-j)*WIDTH+shaft+j+dx]=15;
        assertFalse(ruleOnly(mask,gray));
        assertFalse(StaffLocalRules.ruleOnlyDownstem(mask,gray,gray.clone(),WIDTH,HEIGHT,
                HEAD_X,BOTTOM-4*GAP,BOTTOM,GAP,new int[]{shaft,BOTTOM,1}, true));
    }

    private static boolean ruleOnly(byte[] mask, byte[] gray) {
        return StaffLocalRules.ruleOnlyDownstem(mask,gray,gray.clone(),WIDTH,HEIGHT,
                HEAD_X,BOTTOM-4*GAP,BOTTOM,GAP,new int[]{HEAD_X-9,BOTTOM,1}, false);
    }


    @Test public void compactChordConfusionNeedsShaftContactAndBareOuterFlanks() {
        byte[] ink = new byte[WIDTH*HEIGHT], mask = new byte[ink.length];
        Arrays.fill(ink, (byte)245);
        int x = HEAD_X - 9, y = BOTTOM - 4*GAP;
        for (int i = 0; i < 5; i++) {
            int row = (BOTTOM - i*GAP)*WIDTH;
            Arrays.fill(ink, row-WIDTH, row+2*WIDTH, (byte)22);
        }
        for (int row = y; row <= BOTTOM; row++) ink[row*WIDTH+x] = 15;
        for (int row = BOTTOM-9; row < BOTTOM; row++)
            Arrays.fill(mask,row*WIDTH+x+1,row*WIDTH+x+7,OmrMeasurePostProcessor.SYMBOL);
        int[] stem = {x,BOTTOM,1};
        assertFalse(StaffLocalRules.ruleOnlyDownstem(mask,ink,ink.clone(),WIDTH,HEIGHT,
                HEAD_X,y,BOTTOM,GAP,stem,true));
        for (int row = BOTTOM-9; row < BOTTOM; row++) mask[row*WIDTH+x] = OmrMeasurePostProcessor.SYMBOL;
        assertFalse(StaffLocalRules.ruleOnlyDownstem(mask,ink,ink.clone(),WIDTH,HEIGHT,
                HEAD_X,y,BOTTOM,GAP,stem,false));
        assertTrue(StaffLocalRules.ruleOnlyDownstem(mask,ink,ink.clone(),WIDTH,HEIGHT,
                HEAD_X,y,BOTTOM,GAP,stem,true));
        for (int row = BOTTOM-7; row <= BOTTOM; row++)
            Arrays.fill(ink,row*WIDTH+x,row*WIDTH+x+2*GAP,(byte)18);
        assertFalse(StaffLocalRules.ruleOnlyDownstem(mask,ink,ink.clone(),WIDTH,HEIGHT,
                HEAD_X,y,BOTTOM,GAP,stem,true));
    }

    @Test public void outwardDriftMustFitAllFiveRulesInBothImages() {
        for (boolean opening : new boolean[]{true, false}) {
            int x = opening ? 120 : 240;
            byte[] ink = new byte[WIDTH * HEIGHT];
            Arrays.fill(ink, (byte)235);
            for (int col=8; col<WIDTH-8; col++) {
                int base = BOTTOM + Math.round((col-x)*(opening ? -.104f : .052f));
                for (int line=0; line<5; line++) {
                    int p=(base-line*GAP)*WIDTH+col;
                    ink[p]=ink[p+WIDTH]=32;
                }
            }
            float y = BOTTOM - 1.5f * GAP;
            assertNotNull(StaffLocalRules.curvedInteriorEdge(ink, ink.clone(), WIDTH, HEIGHT, x,
                    y, x-10, x+10, BOTTOM-GAP, GAP, 0));
            assertNull(StaffLocalRules.curvedInteriorEdge(ink, ink.clone(), WIDTH, HEIGHT, x,
                    y, x-10, x+10, BOTTOM, GAP, 0));
            assertNull(StaffLocalRules.curvedInteriorEdge(ink, new byte[ink.length], WIDTH, HEIGHT,
                    x, y, x-10, x+10, BOTTOM-GAP, GAP, 0));
        }
    }

    @Test
    public void steepFlanksNeedAgreementAndSurvivingMiddleRules() {
        byte[] paper = new byte[WIDTH * HEIGHT];
        Arrays.fill(paper, (byte) 240);
        for (int x = 0; x < WIDTH; x++) {
            int floor = BOTTOM + Math.round((x - 190) * .083f);
            for (int i = 0; i < 5; i++) {
                if ((i == 1 || i == 3) && Math.abs(x - 190) < 45) continue;
                int at = (floor - i * 12) * WIDTH + x;
                paper[at] = paper[at + WIDTH] = 17;
            }
        }
        var frame = inclined(paper, paper.clone());
        assertNotNull(frame);
        assertEquals(BOTTOM, frame[0], 1.5f);
        assertEquals(12, frame[1], .5f);
        assertNull(inclined(paper, paper));
        for (int center : new int[]{70, 190, 310}) {
            var broken = paper.clone();
            for (int y = 0; y < HEIGHT; y++)
                Arrays.fill(broken, y*WIDTH+center-51, y*WIDTH+center+51, (byte)240);
            assertNull(inclined(broken, paper));
            assertNull(inclined(paper, broken));
        }
        assertNull(StaffLocalRules.inclinedMeasure(paper, paper.clone(), WIDTH, HEIGHT,
                BOTTOM, 12, .083f, 96, 284));
    }

    private static float[] inclined(byte[] paper, byte[] raw) {
        var fit = StaffLocalRules.inclinedMeasure(paper, raw, WIDTH, HEIGHT,
                BOTTOM+11, 12, .047f, 96, 284);
        return StaffLocalRules.inclinedHead(fit, paper, raw, WIDTH, HEIGHT, 190, BOTTOM-30, BOTTOM+11, 12);
    }
}
