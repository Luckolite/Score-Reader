// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original five ruled lines, locally blurred rail and separately printed finite strokes. */
public final class PrintedRuleInkOwnershipTest {
    static final int W = 480, H = 240, X = 220, G = 16, TOP = 80;

    byte[] page(float slope, int paper, int rules) {
        byte[] p = new byte[W * H];
        Arrays.fill(p, (byte) paper);
        for (int line = 0; line < rules; line++)
            for (int x = 20; x < W - 20; x++)
                for (int dy = 0; dy <= 1; dy++)
                    p[(TOP + line * G + Math.round((x - X) * slope) + dy) * W + x] = 90;
        for (int x = X - 20; x <= X + 20; x++)
            for (int dy = -2; dy <= 2; dy++)
                p[(TOP + 2 * G + Math.round((x - X) * slope) + dy) * W + x] =
                        (byte) (90 + Math.abs(dy) * 10);
        return p;
    }

    StaffPitchTrack track(float slope, boolean verified) {
        return verified
                ? StaffPitchTrack.fromVerifiedSamples(
                        List.of(
                                new float[] {20, TOP + 4 * G + slope * (20 - X), G},
                                new float[] {W - 20, TOP + 4 * G + slope * (W - 20 - X), G}))
                : StaffPitchTrack.linear(W, TOP + 4 * G + slope * (W * .5f - X), G, slope);
    }

    boolean proof(byte[] p, float slope, boolean verified) {
        return PrintedRuleInkOwnership.matches(
                p,
                W,
                H,
                X,
                TOP + 2 * G - 2,
                TOP + 2 * G + 2,
                TOP,
                G,
                slope,
                track(slope, verified));
    }

    void stroke(byte[] p, int shade, float slope, int halfWidth, int thickness) {
        for (int dx = -halfWidth; dx <= halfWidth; dx++)
            for (int dy = -thickness; dy <= thickness; dy++)
                p[(TOP + 2 * G + Math.round(dx * slope) + dy) * W + X + dx] = (byte) shade;
    }

    @Test
    public void localBlurRetainsContinuousRailContrast() {
        assertTrue(proof(page(0, 150, 5), 0, true));
    }

    @Test
    public void risingRawRuleUsesVerifiedFrame() {
        assertTrue(proof(page(.12f, 150, 5), .12f, true));
    }

    @Test
    public void fallingRawRuleUsesVerifiedFrame() {
        assertTrue(proof(page(-.12f, 150, 5), -.12f, true));
    }

    @Test
    public void completeDarkerHorizontalStrokeRemains() {
        byte[] p = page(0, 150, 5);
        stroke(p, 20, 0, 14, 2);
        assertFalse(proof(p, 0, true));
    }

    @Test
    public void genuineRisingSlashRemains() {
        byte[] p = page(0, 150, 5);
        stroke(p, 20, .25f, 14, 2);
        assertFalse(proof(p, 0, true));
    }

    @Test
    public void genuineFallingSlashRemains() {
        byte[] p = page(0, 150, 5);
        stroke(p, 20, -.25f, 14, 2);
        assertFalse(proof(p, 0, true));
    }

    @Test
    public void faintFiniteThickBodyRemains() {
        byte[] p = page(0, 150, 5);
        stroke(p, 75, 0, 20, 3);
        assertFalse(proof(p, 0, true));
    }

    @Test
    public void longFiniteBeamBodyRemains() {
        byte[] p = page(0, 150, 5);
        stroke(p, 30, 0, 70, 3);
        assertFalse(proof(p, 0, true));
    }

    @Test
    public void narrowOwningShaftDoesNotEraseOtherRuleWitnesses() {
        byte[] p = page(0, 150, 5);
        for (int y = TOP + G; y < TOP + 3 * G; y++) p[y * W + X - Math.round(G * .65f)] = 20;
        assertTrue(proof(p, 0, true));
    }

    @Test
    public void broadNeighborBodyCannotSupplyLevelRuleWitness() {
        byte[] p = page(0, 150, 5);
        for (int y = TOP + G; y < TOP + 3 * G; y++)
            for (int x = X + 4; x < X + 19; x++) p[y * W + x] = 20;
        assertFalse(proof(p, 0, true));
    }

    @Test
    public void missingOuterContinuationDoesNotEraseInk() {
        byte[] p = page(0, 150, 5);
        for (int x = X + 32; x < X + 81; x++)
            for (int y = TOP + 2 * G - 3; y <= TOP + 2 * G + 3; y++) p[y * W + x] = (byte) 150;
        assertFalse(proof(p, 0, true));
    }

    @Test
    public void oneRuleCannotInventFrame() {
        assertFalse(proof(page(0, 150, 1), 0, true));
    }

    @Test
    public void oneNeighboringRailCannotEraseInk() {
        byte[] p = page(0, 150, 3);
        for (int x = 20; x < W - 20; x++)
            for (int y = TOP - 2; y <= TOP + 2; y++) p[y * W + x] = (byte) 150;
        assertFalse(proof(p, 0, true));
    }

    @Test
    public void unverifiedFrameKeepsExistingDecision() {
        assertFalse(proof(page(0, 150, 5), 0, false));
    }

    @Test
    public void longSharedLedgerRulesAboveTheStaffAreNotTremoloStrokes() {
        byte[] p = page(-.04f, 220, 5);
        drawLedgerStroke(p, TOP - 3 * G, -.04f, 30);
        drawLedgerStroke(p, TOP - 2 * G, -.04f, 30);
        assertTrue(PrintedRuleInkOwnership.matchesLedgerStack(
                p, W, H, X, TOP - 3 * G, TOP, G, -.04f, 155));
    }

    @Test
    public void ledgerProofRequiresAnotherBroadRuleOnTheSamePhase() {
        byte[] p = page(0, 220, 5);
        drawLedgerStroke(p, TOP - 3 * G, 0, 30);
        drawLedgerStroke(p, TOP - 2 * G + 6, 0, 30);
        assertFalse(PrintedRuleInkOwnership.matchesLedgerStack(
                p, W, H, X, TOP - 3 * G, TOP, G, 0, 155));
    }

    @Test
    public void finiteSlantedSlashesCannotProveSharedLedgerInk() {
        byte[] p = page(0, 220, 5);
        drawLedgerStroke(p, TOP - 3 * G, .25f, 14);
        drawLedgerStroke(p, TOP - 2 * G, .25f, 14);
        assertFalse(PrintedRuleInkOwnership.matchesLedgerStack(
                p, W, H, X, TOP - 3 * G, TOP, G, 0, 155));
    }

    private static void drawLedgerStroke(byte[] p, int y, float slope, int reach) {
        for (int dx = -reach; dx <= reach; dx++) {
            int row = y + Math.round(dx * slope);
            p[row * W + X + dx] = 30;
            p[(row + 1) * W + X + dx] = 30;
        }
    }

    @Test
    public void wrongFramePhaseCannotEraseStroke() {
        assertFalse(
                PrintedRuleInkOwnership.matches(
                        page(0, 150, 5),
                        W,
                        H,
                        X,
                        110,
                        114,
                        88,
                        G,
                        0,
                        StaffPitchTrack.fromVerifiedSamples(
                                List.of(new float[] {20, 152, G}, new float[] {460, 152, G}))));
    }

    @Test
    public void sourcePixelsAndTrackSamplesRemainUnchanged() {
        byte[] p = page(.12f, 150, 5), before = p.clone();
        var t = track(.12f, true);
        float[] at = t.at(100);
        PrintedRuleInkOwnership.matches(p, W, H, X, 110, 114, TOP, G, .12f, t);
        assertArrayEquals(before, p);
        assertArrayEquals(at, t.at(100), 0);
    }

    @Test
    public void malformedImageAndEdgeAreRejected() {
        var t = track(0, true);
        assertFalse(PrintedRuleInkOwnership.matches(new byte[1], W, H, X, 110, 114, TOP, G, 0, t));
        assertFalse(
                PrintedRuleInkOwnership.matches(page(0, 150, 5), W, H, 1, 110, 114, TOP, G, 0, t));
        assertFalse(
                PrintedRuleInkOwnership.matches(page(0, 150, 5), W, H, X, 110, 114, TOP,
                        Float.MAX_VALUE, 0, t));
    }

    private byte[] heavyBand() {
        byte[] g = new byte[W * H];
        Arrays.fill(g, (byte)255);
        for (int line = 0; line < 5; line++)
            for (int y = TOP + line*G - 3; y < TOP + line*G + 3; y++)
                Arrays.fill(g, y*W+20, y*W+W-20, (byte)0);
        for (int y = TOP; y < TOP + 4*G; y++) Arrays.fill(g, y*W+X-2, y*W+X+3, (byte)0);
        return g;
    }

    private boolean ownsHeavyBand(byte[] g) {
        return PrintedRuleInkOwnership.heavyInterior(g, W, H, X, TOP+2*G-.5f, TOP-4, G, 0, 165);
    }

    @Test public void driftedThickInterveningRuleMustExtendPastBothWings() {
        var g = heavyBand();
        assertTrue(ownsHeavyBand(g));
        for (int y = TOP + 2*G - 4; y <= TOP + 2*G + 4; y++)
            Arrays.fill(g, y*W+X+G+1, y*W+W, (byte)255);
        assertFalse(ownsHeavyBand(g));
    }

    @Test public void printedSlashesAndIsolatedWingsRemain() {
        var g = heavyBand();
        stroke(g, 0, .35f, 16, 7);
        assertFalse(ownsHeavyBand(g));
        g = heavyBand();
        for (int y = TOP + G - 4; y <= TOP + G + 4; y++)
            Arrays.fill(g, y*W, y*W+W, (byte)255);
        assertFalse(ownsHeavyBand(g));
    }

    @Test public void outerRuleRequiresDistantContinuationAndBothInwardRules() {
        for (int line : new int[]{0, 4}) {
            var g = heavyBand();
            int y = TOP + line*G;
            assertTrue(PrintedRuleInkOwnership.heavyInterior(g, W, H, X, y-.5f, TOP, G, 0, 165));
            assertFalse(PrintedRuleInkOwnership.heavyInterior(g, W, H, X, y-.5f, TOP+3, G, 0, 165));
            for (int row = y-4; row <= y+4; row++)
                Arrays.fill(g, row*W+X+2*G, row*W+W, (byte)255);
            assertFalse(PrintedRuleInkOwnership.heavyInterior(g, W, H, X, y-.5f, TOP, G, 0, 165));
            g = heavyBand();
            for (int row = TOP+2*G-4; row <= TOP+2*G+4; row++)
                Arrays.fill(g, row*W, row*W+W, (byte)255);
            assertFalse(PrintedRuleInkOwnership.heavyInterior(g, W, H, X, y-.5f, TOP, G, 0, 165));
        }
    }

    @Test public void shiftedEdgeNeedsFullyRegisteredStaff() {
        var g = heavyBand();
        int bottom = TOP + 4*G;
        assertTrue(PrintedRuleInkOwnership.heavyInterior(g,W,H,X,bottom-.5f,TOP+1,G,0,165));
        for (int y = TOP-3; y < TOP+3; y++)
            Arrays.fill(g, y*W, y*W+W, (byte)255);
        assertFalse(PrintedRuleInkOwnership.heavyInterior(g,W,H,X,bottom-.5f,TOP+1,G,0,165));
    }

    @Test public void ledgerPairRequiresShaftMatchingTipsAndStaff() {
        for (int direction : new int[]{1,-1}) {
            byte[] g = new byte[W*H];
            Arrays.fill(g,(byte)255);
            int y = 112, top = direction == 1 ? y+G : y-5*G;
            for (int i=-G; i<=2*G; i++) g[(y+i*direction)*W+X]=0;
            for (int j=-1; j<=1; j++)
                for (int i=-11; i<=24; i++) g[(y+j)*W+X+i*direction]=0;
            Arrays.fill(g,(y+G*direction)*W+X-40,(y+G*direction)*W+X+41,(byte)0);
            assertFalse(PrintedRuleInkOwnership.heavyInterior(g,W,H,X,y,top,G,0,165));
            for (int j=-1; j<=1; j++)
                for (int i=-11; i<=24; i++) g[(y-G*direction+j)*W+X+i*direction]=0;
            assertTrue(PrintedRuleInkOwnership.heavyInterior(g,W,H,X,y,top,G,0,165));
            g[(y+G/2*direction)*W+X]=(byte)255;
            assertFalse(PrintedRuleInkOwnership.heavyInterior(g,W,H,X,y,top,G,0,165));
        }
    }

    @Test public void blurredHorizontalCoreNeedsUnbrokenInkAndConsistentContrast() {
        var g = heavyBand();
        for (int y = TOP+2*G-3; y < TOP+2*G+3; y++) Arrays.fill(g, y*W, y*W+W, (byte)50);
        assertTrue(PrintedRuleInkOwnership.heavyInterior(g,W,H,X,TOP+2*G-.5f,TOP,G,0,165));
        for (int y = TOP+2*G-3; y < TOP+2*G+3; y++) Arrays.fill(g, y*W+X+G+1, y*W+W, (byte)125);
        assertFalse(PrintedRuleInkOwnership.heavyInterior(g,W,H,X,TOP+2*G-.5f,TOP,G,0,165));
        for (int y = TOP+2*G-3; y < TOP+2*G+3; y++) g[y*W+X-2*G]=(byte)255;
        assertFalse(PrintedRuleInkOwnership.heavyInterior(g,W,H,X,TOP+2*G-.5f,TOP,G,0,165));
    }

    @Test public void solidRuleCannotHideAnObliqueMarkOrInferMissingParallelLines() {
        byte[] g = heavyBand();
        int y = TOP+2*G;
        stroke(g, 0, .42f, 17, 8);
        assertFalse(PrintedRuleInkOwnership.heavyInterior(g,W,H,X,y-.5f,TOP,G,0,165));
        g = heavyBand();
        for (int row = y-3; row < y+3; row++) Arrays.fill(g, row*W, row*W+W, (byte)50);
        for (int row = TOP-4; row <= TOP+4; row++) {
            Arrays.fill(g, row*W, row*W+W, (byte)255);
            Arrays.fill(g, (row+4*G)*W, (row+4*G+1)*W, (byte)255);
        }
        assertFalse(PrintedRuleInkOwnership.heavyInterior(g,W,H,X,y-.5f,TOP,G,0,165));
    }

    @Test public void outerHeadRequiresItsOwnRailAndCompleteNeighbor() {
        byte[] g = new byte[W*H];
        Arrays.fill(g, (byte)255);
        int y = TOP-G, peer = X+39;
        for (int x : new int[]{X,peer}) {
            for (int i = y-G; i <= TOP+4; i++) g[i*W+x] = 0;
            for (int j=-1; j<=1; j++) Arrays.fill(g,(y+j)*W+x-11,(y+j)*W+x+25,(byte)0);
        }
        Arrays.fill(g,TOP*W+X-40,TOP*W+peer+41,(byte)0);
        for (int j=-1; j<=1; j++) Arrays.fill(g,(y-G+j)*W+X-7,(y-G+j)*W+X+23,(byte)0);
        for (int j=1; j<=14; j++) Arrays.fill(g,(y-G-j)*W+X,(y-G-j)*W+X+17,(byte)0);
        assertFalse(PrintedRuleInkOwnership.heavyInterior(g,W,H,X,y,TOP,G,0,165));
        for (int j=-1; j<=1; j++) Arrays.fill(g,(y-G+j)*W+peer-11,(y-G+j)*W+peer+25,(byte)0);
        assertTrue(PrintedRuleInkOwnership.heavyInterior(g,W,H,X,y,TOP,G,0,165));
        for (int j=-1; j<=1; j++) Arrays.fill(g,(y-G+j)*W+X+17,(y-G+j)*W+X+23,(byte)255);
        assertFalse(PrintedRuleInkOwnership.heavyInterior(g,W,H,X,y,TOP,G,0,165));
    }
}
