// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

public final class RepeatBarlineNoteAliasesTest {
    private static final int W = 360, H = 260, EDGE = 320;
    private static final List<PlayingTechniqueDetector.Staff> STAVES = List.of(
            new PlayingTechniqueDetector.Staff(30, 94, 16, 0, 2),
            new PlayingTechniqueDetector.Staff(154, 218, 16, 1, 2));

    @Test
    public void removesUnownedHeadCandidatesOnBothProvedRepeatRules() {
        var score = page();
        var gray = repeat();
        var result = RepeatBarlineNoteAliases.remove(score, STAVES, gray, gray.clone(), W, H);
        assertEquals(score.notes().subList(0, 2), result.notes());
        assertSame(score.notes().get(0), result.notes().get(0));
        assertEquals(score.measures(), result.measures());
    }

    @Test
    public void preservesAnAttachedHeadAndDemandsIndependentRepeatDots() {
        var score = page();
        var gray = repeat();
        var attached = gray.clone();
        for (int y = 49; y <= 55; y++) Arrays.fill(attached, y * W + 312, y * W + 318, (byte) 50);
        assertSame(score, RepeatBarlineNoteAliases.remove(score, STAVES, gray, attached, W, H));

        var bareClosingRule = gray.clone();
        dot(bareClosingRule, 299, 194, 255);
        assertSame(score, RepeatBarlineNoteAliases.remove(score, STAVES, gray, bareClosingRule, W, H));

        var anchor = new ScoreBeamSource.Anchor(0, 3);
        var owned = score.withBeamSource(new ScoreBeamSource(List.of(), List.of(),
                List.of(Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(anchor))));
        assertSame(owned, RepeatBarlineNoteAliases.remove(owned, STAVES, gray, gray, W, H));
    }

    @Test
    public void dividerBelowStaffNeedsBothPlanesAndCannotOwnAnIndependentStemOrLedger() {
        byte[] pixels = new byte[W * H];
        Arrays.fill(pixels, (byte) 240);
        for (int y = 30; y <= 218; y++)
            Arrays.fill(pixels, y * W + 288, y * W + 293, (byte) 20);
        for (int y = 30; y <= 94; y += 16)
            Arrays.fill(pixels, y * W + 220, y * W + 355, (byte) 20);
        for (int y = 103; y <= 117; y++)
            Arrays.fill(pixels, y * W + 276, y * W + 295, (byte) 20);
        org.junit.Assert.assertTrue(burr(pixels, pixels.clone()));
        // Compare the sampled span with the nearest representable pixel span.
        org.junit.Assert.assertTrue(RepeatBarlineNoteAliases.dividerBurr(
                pixels, pixels.clone(), W, H, 15.6f, 277, 303, 101, 119));
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.dividerBurr(
                pixels, pixels.clone(), W, H, 15.6f, 276, 303, 101, 119));
        var ledger = pixels.clone();
        Arrays.fill(ledger, 110 * W + 259, 110 * W + 300, (byte) 20);
        org.junit.Assert.assertFalse(burr(pixels, ledger));
        var stem = pixels.clone();
        for (int y = 60; y <= 111; y++) stem[y * W + 278] = 20;
        org.junit.Assert.assertFalse(burr(stem, pixels));
        var broken = pixels.clone();
        Arrays.fill(broken, 142 * W, 177 * W, (byte) 240);
        org.junit.Assert.assertFalse(burr(pixels, broken));
        org.junit.Assert.assertFalse(burr(pixels, pixels));
    }

    private static boolean burr(byte[] a, byte[] b) {
        return RepeatBarlineNoteAliases.dividerBurr(a, b, W, H, 16, 276, 294, 101, 119);
    }


    private static ScorePageInterpretation page() {
        var notes = List.of(note(.4f, 70, 0, 2), note(.5f, 180, 1, 3),
                note(1, 52, 0, 1), note(1, 64, 0, 1));
        return new ScorePageInterpretation(List.of(
                new MeasureRegion(35f / W, EDGE / (float) W, 22f / H, 225f / H)), notes);
    }

    private static ScoreNoteEvent note(float x, int y, int staff, int beams) {
        return new ScoreNoteEvent(0, x, 4, staff, 2, y / (float) H, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0, 0, staff == 1 ? 18 : 30,
                false, 0, false, 0, 0, 1, -1);
    }

    private static byte[] repeat() {
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int top : new int[] {30, 154}) {
            for (int line = 0; line < 5; line++) {
                int y = top + line * 16;
                Arrays.fill(gray, y * W + 36, y * W + 327, (byte) 65);
            }
            for (int y = top; y <= top + 64; y++) {
                Arrays.fill(gray, y * W + 308, y * W + 311, (byte) 50);
                Arrays.fill(gray, y * W + 316, y * W + 327, (byte) 50);
            }
            dot(gray, 299, top + 24, 55);
            dot(gray, 299, top + 40, 55);
        }
        return gray;
    }

    private static void dot(byte[] gray, int x, int y, int shade) {
        for (int yy = y - 2; yy <= y + 2; yy++) {
            Arrays.fill(gray, yy * W + x - 2, yy * W + x + 3, (byte) shade);
        }
    }

    @Test
    public void onlyACompletePairedTerminalRuleCanOwnHeadComponents() {
        var page = page();
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int top : new int[]{30, 154}) {
            for (int i = 0; i < 5; i++)
                Arrays.fill(gray, (top + i * 16) * W + 36, (top + i * 16) * W + 328, (byte) 50);
            for (int y = top; y <= top + 64; y++)
                Arrays.fill(gray, y * W + 316, y * W + 328, (byte) 50);
        }
        var bar = page.measures().get(0);
        org.junit.Assert.assertTrue(RepeatBarlineNoteAliases.terminalRuleHead(
                STAVES, bar, gray, gray.clone(), W, H, 317, 326, 321, 52));
        var head = gray.clone();
        for (int y = 48; y <= 56; y++) Arrays.fill(head, y * W + 308, y * W + 316, (byte) 50);
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.terminalRuleHead(
                STAVES, bar, gray, head, W, H, 317, 326, 321, 52));
        var missing = gray.clone();
        for (int y = 158; y <= 213; y++) Arrays.fill(missing, y * W + 316, y * W + 328, (byte) 255);
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.terminalRuleHead(
                STAVES, bar, gray, missing, W, H, 317, 326, 321, 52));
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.terminalRuleHead(
                STAVES, bar, gray, gray, W, H, 298, 313, 306, 52));
    }

    @Test public void pairedHeavyStrokeAtNextBarOwnsOnlyInteriorFragments() {
        var gray = repeat();
        var bar = new MeasureRegion(320f / W, 352f / W, .05f, .92f);
        org.junit.Assert.assertTrue(RepeatBarlineNoteAliases.pairedRuleHead(
                STAVES, bar, gray, gray.clone(), W, H, 317, 326, 321, 52, EDGE));
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.pairedRuleHead(
                STAVES, bar, gray, gray.clone(), W, H, 317, 340, 321, 52, EDGE));
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.terminalRuleHead(
                STAVES, bar, gray, gray.clone(), W, H, 317, 326, 321, 52));
        for (int y = 94; y < 154; y++)
            Arrays.fill(gray, y * W + 316, y * W + 327, (byte) 50);
        org.junit.Assert.assertTrue(RepeatBarlineNoteAliases.terminalRuleHead(
                STAVES, bar, gray, gray.clone(), W, H, 317, 326, 321, 52));
        var shoulder = gray.clone();
        for (int y = 48; y <= 56; y++)
            Arrays.fill(shoulder, y * W + 326, y * W + 338, (byte) 50);
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.terminalRuleHead(
                STAVES, bar, gray, shoulder, W, H, 317, 326, 321, 52));
    }

    @Test public void outgoingSideOfInternalRepeatOwnsOnlyPairedRuleInk() {
        var gray = repeat();
        var prev = new MeasureRegion(.1f, 316f / W, .05f, .92f);
        var next = new MeasureRegion(334f / W, 352f / W, .05f, .92f);
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.pairedRuleHead(
                STAVES, next, gray, gray, W, H, 319, 327, 323, 208, 334));
        org.junit.Assert.assertTrue(RepeatBarlineNoteAliases.pairedRuleHead(
                STAVES, prev, gray, gray, W, H, 319, 327, 323, 208, 316));
        var partial = gray.clone();
        for (int y = 30; y < 94; y++)
            Arrays.fill(partial, y * W + 316, y * W + 327, (byte) 255);
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.pairedRuleHead(
                STAVES, prev, gray, partial, W, H, 319, 327, 323, 208, 316));
    }

    @Test public void ensembleRequiresSharedCoreInBothRastersAndNoHeadShoulder() {
        var lines = List.of(new PlayingTechniqueDetector.Staff(20, 60, 10, 0, 3),
                new PlayingTechniqueDetector.Staff(110, 150, 10, 1, 3),
                new PlayingTechniqueDetector.Staff(200, 240, 10, 2, 3));
        var bar = new MeasureRegion(.05f, .5f, 0, 1);
        var g = new byte[W*H];
        Arrays.fill(g, (byte)255);
        for (int y = 20; y <= 240; y++) {
            Arrays.fill(g, y*W+180, y*W+186, (byte)0);
            Arrays.fill(g, y*W+187, y*W+190, (byte)0);
        }
        org.junit.Assert.assertTrue(RepeatBarlineNoteAliases.pairedRuleHead(
                lines, bar, g, g, W, H, 182, 189, 186, 125, 180));
        var broken = g.clone();
        for (int y=65; y<=105; y++) Arrays.fill(broken, y*W+180, y*W+190, (byte)255);
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.pairedRuleHead(
                lines, bar, g, broken, W, H, 182, 189, 186, 125, 180));
        var joined = g.clone();
        for (int y=121; y<=129; y++) Arrays.fill(joined, y*W+175, y*W+181, (byte)0);
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.pairedRuleHead(
                lines, bar, g, joined, W, H, 182, 189, 186, 125, 180));
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.pairedRuleHead(
                lines, bar, g, g, W, H, 172, 182, 178, 125, 180));
    }

    @Test public void onlySharedRuleInkCanDisqualifyASignatureStem() {
        byte[] ink = new byte[W*H];
        Arrays.fill(ink, (byte) 255);
        for (int row=30; row<=94; row++)
            Arrays.fill(ink, row*W+EDGE, row*W+EDGE+3, (byte) 20);
        byte[] shortRule = ink.clone();
        for (int row=95; row<=218; row++)
            Arrays.fill(ink, row*W+EDGE, row*W+EDGE+3, (byte) 20);
        assertEquals(false, RepeatBarlineNoteAliases.ownsSignatureStem(
                ink, shortRule, W,H, EDGE,EDGE+3,30,16,0,2));
        assertEquals(true, RepeatBarlineNoteAliases.ownsSignatureStem(
                ink, ink, W,H, EDGE,EDGE+3,30,16,0,2));
        assertEquals(true, RepeatBarlineNoteAliases.ownsSignatureStem(
                ink, ink, W,H, EDGE,EDGE+3,154,16,1,2));
        assertEquals(false, RepeatBarlineNoteAliases.ownsSignatureStem(
                ink, ink, W,H, EDGE,EDGE+10,30,16,0,2));
        assertEquals(false, RepeatBarlineNoteAliases.ownsSignatureStem(
                ink, ink, W,H, EDGE,EDGE+3,30,16,0,1));
    }

    @Test public void retainOnlyTheAccidentalBeyondTheBarline() {
        byte[] labels = new byte[W * H], ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int row = 30; row <= 218; row++)
            Arrays.fill(ink, row * W + 160, row * W + 165, (byte) 20);
        for (int row = 40; row <= 84; row++)
            Arrays.fill(labels, row * W + 160, row * W + 192, OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertEquals(-1, RepeatBarlineNoteAliases.afterRule(labels, ink, ink, W, H,
                160, 191, 40, 84, 30, 16, 0, 2));
        for (int row = 42; row <= 84; row++) labels[row * W + 168] = 0;
        assertEquals(169, RepeatBarlineNoteAliases.afterRule(labels, ink, ink, W, H,
                160, 191, 40, 84, 30, 16, 0, 2));
    }
    private static byte[] incoming(int problem) {
        var ink=new byte[W*H];
        Arrays.fill(ink,(byte)245);
        for (int y=40;y<=104;y++) {
            Arrays.fill(ink,y*W+68,y*W+77,(byte)25);
            Arrays.fill(ink,y*W+86,y*W+89,(byte)25);
            if ((y-40)%16==0) Arrays.fill(ink,y*W+12,y*W+335,(byte)60);
        }
        for (int v:new int[]{64,80}) for (int y=v-3;y<=v+3;y++)
            if (problem!=1 || v==64) Arrays.fill(ink,y*W+100,y*W+107,(byte)25);
        for (int y=89;y<=103;y++) {
            if (problem==2) Arrays.fill(ink,y*W+58,y*W+76,(byte)25);
            if (problem==3) Arrays.fill(ink,y*W+74,y*W+92,(byte)25);
            if (problem==4) Arrays.fill(ink,y*W+86,y*W+102,(byte)25);
        }
        return ink;
    }

    @Test public void openingRepeatMustHaveBareRulesOnBothPlanes() {
        var staff=List.of(new PlayingTechniqueDetector.Staff(40,104,16,0,1));
        var region=List.of(new MeasureRegion(81f/W,330f/W,6f/H,138f/H));
        var suspect=new ScoreNoteEvent(0,0,1,0,1,96f/H,false).withBeamAndStem(0,0,1);
        var first=new ScoreNoteEvent(0,.21f,1,0,1,96f/H,false).withBeamAndStem(1,1,0);
        var page=new ScorePageInterpretation(region,List.of(suspect,first));
        var ink=incoming(0);
        var fixed=RepeatBarlineNoteAliases.remove(page,staff,ink,ink.clone(),W,H);
        assertEquals(List.of(first),fixed.notes());
        assertSame(fixed,RepeatBarlineNoteAliases.remove(fixed,staff,ink,ink.clone(),W,H));
        for (int i=1;i<=4;i++) {
            var dev=incoming(i);
            assertSame(page,RepeatBarlineNoteAliases.remove(page,staff,ink,dev,W,H));
            assertSame(page,RepeatBarlineNoteAliases.remove(page,staff,dev,dev.clone(),W,H));
        }
        for (var real:List.of(suspect.withBoundaryTies(1),suspect.withBeamAndStem(0,-1,1),
                suspect.withBeamAndStem(1,1,0),suspect.withWrittenAccidental(0))) {
            var tied=new ScorePageInterpretation(region,List.of(real,first));
            assertSame(tied,RepeatBarlineNoteAliases.remove(tied,staff,ink,ink.clone(),W,H));
        }
    }

    @Test public void narrowDividerRequiresSharedCoreAndClearShoulders() {
        var bar = new MeasureRegion(320f / W, 352f / W, .05f, .92f);
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int y = 30; y <= 218; y++)
            Arrays.fill(gray, y * W + 312, y * W + 318, (byte) 20);
        org.junit.Assert.assertTrue(RepeatBarlineNoteAliases.pairedRuleHead(
                STAVES, bar, gray, gray.clone(), W, H, 313, 320, 316, 52, EDGE));
        var broken = gray.clone();
        Arrays.fill(broken, W * 96, W * 151, (byte) 255);
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.pairedRuleHead(
                STAVES, bar, gray, broken, W, H, 313, 320, 316, 52, EDGE));
        var head = gray.clone();
        for (int y = 47; y <= 57; y++)
            Arrays.fill(head, y * W + 309, y * W + 330, (byte) 20);
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.pairedRuleHead(
                STAVES, bar, gray, head, W, H, 313, 320, 316, 52, EDGE));
    }

    @Test public void soloDividerRequiresAContinuousCoreOnBothPlanes() {
        var staff = new PlayingTechniqueDetector.Staff(30, 94, 16, 0, 1);
        var ink = repeat();
        for (int y = 30; y <= 94; y++) Arrays.fill(ink, y * W + 151, y * W + 157, (byte) 20);
        org.junit.Assert.assertTrue(RepeatBarlineNoteAliases.openingMask(
                ink, ink.clone(), W, H, staff, 151, 156, 50, 60));
        var partial = ink.clone();
        Arrays.fill(partial, W * 73, W * 92, (byte) 255);
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.openingMask(
                ink, partial, W, H, staff, 151, 156, 50, 60));
        var attached = ink.clone();
        for (int y = 50; y <= 60; y++) Arrays.fill(attached, y * W + 145, y * W + 163, (byte) 20);
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.openingMask(
                ink, attached, W, H, staff, 151, 156, 50, 60));
    }

    @Test public void rightEdgeNeedsAnUnbrokenLeaningCoreWithoutAHead() {
        var bar = new MeasureRegion(.4f, (float) EDGE / W, .05f, .92f);
        byte[] gray = new byte[W * H], raw = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        Arrays.fill(raw, (byte) 157);
        for (int row = 30; row <= 218; row++) {
            int x = EDGE + Math.round((row - 70) * .04f);
            Arrays.fill(gray, row * W + x - 3, row * W + x + 4, (byte) 27);
            Arrays.fill(raw, row * W + x - 3, row * W + x + 4, (byte) 17);
        }
        org.junit.Assert.assertTrue(RepeatBarlineNoteAliases.pairedRuleHead(
                STAVES, bar, gray, raw, W, H, 317, 325, 321, 70, EDGE));
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.pairedRuleHead(
                STAVES, bar, gray, gray, W, H, 317, 325, 321, 70, EDGE));
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.pairedRuleHead(
                STAVES, bar, gray, raw, W, H, 311, 328, 320, 70, EDGE));
        for (var plane : List.of(gray, raw)) {
            var broken = plane.clone();
            Arrays.fill(broken, 96 * W, 138 * W, (byte) 240);
            var note = plane.clone();
            for (int row = 66; row <= 74; row++)
                Arrays.fill(note, row * W + 312, row * W + 329, (byte) 19);
            for (var rejected : List.of(broken, note))
                org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.pairedRuleHead(
                        STAVES, bar, plane == gray ? rejected : gray, plane == raw ? rejected : raw,
                        W, H, 317, 325, 321, 70, EDGE));
        }
    }

    @Test public void displacedLeftEdgeMustOwnTheWholeMaskOnBothPlanes() {
        var bar = new MeasureRegion((float) EDGE / W, 352f / W, .05f, .92f);
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int row = 30; row <= 218; row++) {
            int x = EDGE - 7 - Math.round((row - 70) * .04f);
            Arrays.fill(ink, row * W + x - 3, row * W + x + 4, (byte) 20);
        }
        org.junit.Assert.assertTrue(RepeatBarlineNoteAliases.pairedRuleHead(
                STAVES, bar, ink, ink.clone(), W, H, 309, 318, 314, 70, EDGE));
        var broken = ink.clone();
        Arrays.fill(broken, W * 102, W * 152, (byte) 245);
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.pairedRuleHead(
                STAVES, bar, broken, ink, W, H, 309, 318, 314, 70, EDGE));
        var note = ink.clone();
        for (int y = 66; y <= 74; y++) Arrays.fill(note, y * W + 307, y * W + 325, (byte) 20);
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.pairedRuleHead(
                STAVES, bar, ink, note, W, H, 309, 318, 314, 70, EDGE));
    }
    @Test public void displacedEnsembleFrameRequiresAnIntactLocalRepeat() {
        var lines = List.of(new PlayingTechniqueDetector.Staff(10, 58, 12, 0, 3),
                new PlayingTechniqueDetector.Staff(112, 160, 12, 1, 3),
                new PlayingTechniqueDetector.Staff(202, 250, 12, 2, 3));
        var bar = new MeasureRegion(.5f, .95f, 0, 1);
        byte[] g = new byte[W * H];
        Arrays.fill(g, (byte) 255);
        for (int y = 100; y <= 148; y++) {
            if ((y - 100) % 12 == 0) Arrays.fill(g, y * W, (y + 1) * W, (byte) 30);
            Arrays.fill(g, y * W + 170, y * W + 173, (byte) 30);
            Arrays.fill(g, y * W + 176, y * W + 184, (byte) 30);
        }
        dot(g, 162, 118, 30);
        dot(g, 162, 130, 30);
        org.junit.Assert.assertTrue(RepeatBarlineNoteAliases.pairedRuleHead(
                lines, bar, g, g.clone(), W, H, 177, 182, 180, 124, 180));
        org.junit.Assert.assertTrue(RepeatBarlineNoteAliases.pairedRuleHead(
                lines, bar, g, g.clone(), W, H, 177, 182, 180, 106, 180));
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.pairedRuleHead(
                lines, bar, g, g.clone(), W, H, 177, 182, 180, 153, 180));
        var missing = g.clone();
        dot(missing, 162, 118, 255);
        var filled = g.clone();
        for (int y = 120; y <= 128; y++) Arrays.fill(filled, y * W + 171, y * W + 191, (byte) 30);
        for (var conflict : List.of(missing, filled))
            org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.pairedRuleHead(
                    lines, bar, g, conflict, W, H, 177, 182, 180, 124, 180));
    }

    @Test public void twoRailsNeedAVisibleChannelAndBothDots() {
        var bar = new MeasureRegion(.1f, 314f / W, .05f, .95f);
        var a = repeat();
        var b = repeat();
        org.junit.Assert.assertTrue(RepeatBarlineNoteAliases.terminalRuleHead(STAVES, bar, a, b, W, H, 308, 327, 320, 210));
        for (int y = 207; y <= 213; y++) Arrays.fill(b, y*W + 310, y*W + 318, (byte) 30);
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.terminalRuleHead(STAVES, bar, a, b, W, H, 308, 327, 320, 210));
        b = repeat();
        dot(b, 299, 178, 255);
        org.junit.Assert.assertFalse(RepeatBarlineNoteAliases.terminalRuleHead(STAVES, bar, a, b, W, H, 308, 327, 320, 210));
    }


    @Test public void heavyDividerMustRunPastBothMasksWithoutAnIndependentNoteBody() {
        byte[] a = new byte[W*H];
        Arrays.fill(a, (byte)235);
        for (int y = 30; y <= 120; y++) Arrays.fill(a, y*W+147, y*W+154, (byte)24);
        byte[] b = a.clone();
        assertEquals(true, dividerPair(a, b));
        assertEquals(false, dividerPair(a, a));
        Arrays.fill(b, 100*W, 101*W, (byte)235);
        assertEquals(false, dividerPair(a, b));
        b = a.clone();
        Arrays.fill(b, 54*W+154, 54*W+168, (byte)20);
        assertEquals(false, dividerPair(a, b));
        assertEquals(false, dividerPair(b, a));
    }

    private static boolean dividerPair(byte[] a, byte[] b) {
        return RepeatBarlineNoteAliases.heavyDividerPair(a, b, W, H, STAVES.get(0),
                150, 155, 51, 57, 151, 157, 67, 73);
    }

}
