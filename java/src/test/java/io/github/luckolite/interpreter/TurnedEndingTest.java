// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class TurnedEndingTest {
    private static final int W = 980, H = 450;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(120, 184, 16, 0, 1),
            new PlayingTechniqueDetector.Staff(320, 384, 16, 0, 1));
    private static final List<MeasureRegion> BARS = List.of(
            bar(75, 250, 120), bar(258, 466, 120), bar(476, 663, 120), bar(676, 853, 120),
            bar(125, 337, 320), bar(350, 535, 320), bar(545, 850, 320));

    private static MeasureRegion bar(int left, int right, int y) {
        return new MeasureRegion(left / (float) W, right / (float) W, (y - 35f) / H, (y + 98f) / H);
    }

    private static void rect(byte[] ink, int x, int y, int w, int h, int tone) {
        for (int i = y; i < y + h; i++) Arrays.fill(ink, i * W + x, i * W + x + w, (byte) tone);
    }

    private static byte[] page() {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int y : new int[] {120, 320})
            for (int i = 0; i < 5; i++) rect(ink, 70, y + i * 16, 800, 2, 20);
        rect(ink, 245, 120, 10, 65, 20);
        rect(ink, 260, 120, 4, 65, 20);
        rect(ink, 847, 120, 21, 65, 20);
        rect(ink, 853, 120, 4, 65, 102);
        for (int x : new int[] {273, 833})
            for (int y : new int[] {141, 157}) rect(ink, x, y, 6, 6, 20);
        rect(ink, 672, 70, 185, 2, 25);
        rect(ink, 672, 70, 3, 30, 25);
        rect(ink, 854, 70, 3, 30, 25);
        rect(ink, 688, 80, 5, 23, 20);
        for (int i = 0; i < 9; i++) rect(ink, 688 - i / 2, 80 + i, 5, 1, 20);
        rect(ink, 684, 100, 13, 3, 20);
        rect(ink, 120, 268, 418, 2, 25);
        rect(ink, 120, 268, 3, 30, 25);
        String[] two = {"0111100", "1100110", "1100110", "0000110", "0001100",
                "0011000", "0110000", "1100000", "1111111", "1111111"};
        for (int y = 0; y < two.length; y++)
            for (int x = 0; x < two[y].length(); x++)
                if (two[y].charAt(x) == '1') rect(ink, 132 + 2 * x, 278 + 2 * y, 2, 2, 20);
        return ink;
    }

    private static List<Integer> read(byte[] source, byte[] prepared) {
        var marks = new ArrayList<PrintedRepeatGlyphs.Mark>();
        var endings = new ArrayList<PrintedEndingBrackets.Mark>();
        PrintedRepeatNavigation.recoverTurnedEndings(BARS, STAFFS, prepared, source, W, H, marks, endings, List.of());
        return ScoreNavigationPlan.create(BARS.size(),
                PrintedRepeatNavigation.assemble(marks, endings, 0).directions()).sourceMeasures();
    }

    @Test public void joinedRailsAndSeparatedEndingsTraverseTheFirstEndingOnce() {
        assertEquals(List.of(0, 1, 2, 3, 1, 2, 4, 5, 6), read(page(), page()));
    }

    @Test public void beamInDistantWindowDoesNotShiftRepeatByOneSpace() {
        var original = page();
        // Cover the first rule and add a strong beam below the staff.
        rect(original, 345, 120, 72, 2, 255);
        rect(original, 345, 200, 72, 2, 20);
        assertEquals(List.of(0, 1, 2, 3, 1, 2, 4, 5, 6), read(original, original.clone()));
        var absent = original.clone();
        rect(absent, 273, 140, 6, 24, 255);
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6), read(original, absent));
    }

    @Test public void offCenterSpeckDoesNotHideTheCenteredClosingDots() {
        var ink = page();
        rect(ink, 825, 132, 21, 36, 255);
        for (int y : new int[]{134, 144, 160}) rect(ink, 833, y, 6, 6, 20);
        assertEquals(List.of(0, 1, 2, 3, 1, 2, 4, 5, 6), read(ink, ink.clone()));
        var erased = ink.clone();
        rect(erased, 833, 160, 6, 6, 255);
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6), read(ink, erased));
    }

    private static byte[] lowRoof() {
        var fixed = page();
        rect(fixed, 672, 70, 185, 47, 255);
        for (int x = 672; x <= 856; x++) rect(fixed, x, 85 + (x - 672) / 35, 1, 2, 20);
        rect(fixed, 672, 85, 3, 30, 20);
        rect(fixed, 854, 90, 3, 30, 20);
        rect(fixed, 688, 95, 5, 23, 20);
        for (int i = 0; i < 9; i++) rect(fixed, 688 - i / 2, 95 + i, 5, 1, 20);
        rect(fixed, 684, 115, 13, 3, 20);
        return fixed;
    }

    @Test public void slenderOneRequiresInkOnBothExposures() {
        var ink = page();
        rect(ink, 680, 78, 24, 26, 255);
        rect(ink, 688, 80, 3, 20, 20);
        rect(ink, 686, 80, 2, 3, 20);
        rect(ink, 687, 98, 5, 2, 20);
        assertEquals(List.of(0, 1, 2, 3, 1, 2, 4, 5, 6), read(ink, ink.clone()));
        var absent = ink.clone();
        rect(absent, 680, 78, 24, 26, 255);
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6), read(ink, absent));
    }

    @Test public void slopingRoofCanApproachTheTopStaffRule() {
        var fixed = lowRoof();
        var original = fixed.clone();
        assertEquals(List.of(0, 1, 2, 3, 1, 2, 4, 5, 6), read(original, fixed));
        rect(original, 854, 90, 3, 30, 255);
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6), read(original, fixed));
    }

    @Test public void slopingRoofRequiresTheSameCornerInBothImages() {
        var fixed = lowRoof();
        var original = fixed.clone();
        rect(original, 816, 85, 41, 2, 20);
        rect(original, 854, 85, 3, 5, 20);
        assertEquals(List.of(0, 1, 2, 3, 1, 2, 4, 5, 6), read(original, fixed));
        rect(original, 854, 90, 3, 30, 255);
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6), read(original, fixed));
    }

    @Test public void secondEndingDigitSeparatesOnlyInANarrowContrastBand() {
        var ink = page();
        rect(ink, 161, 275, 5, 22, 20);
        for (int y = 278; y < 298; y++)
            for (int x = 132; x < 146; x++)
                if (ink[y * W + x] == 20) ink[y * W + x] = 50;
        rect(ink, 134, 298, 2, 7, 61);
        assertEquals(List.of(0, 1, 2, 3, 1, 2, 4, 5, 6), read(ink, ink.clone()));
        var erased = ink.clone();
        rect(erased, 132, 278, 14, 20, 255);
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6), read(ink, erased));
    }

    @Test public void removingOneWitnessFromOnePlaneLeavesTheRegionUnclaimed() {
        byte[] original = page();
        for (int[] cut : new int[][] {{245, 120, 37, 65}, {672, 70, 40, 30}, {831, 140, 10, 27},
                {132, 278, 14, 20}, {323, 257, 36, 35}, {853, 120, 4, 65}}) {
            byte[] missing = original.clone();
            rect(missing, cut[0], cut[1], cut[2], cut[3], cut[0] == 853 ? 20 : 255);
            assertEquals(List.of(0, 1, 2, 3, 4, 5, 6), read(original, missing));
        }
    }

    private static final List<MeasureRegion> INLINE = List.of(
            bar(75, 250, 120), bar(258, 427, 120), bar(441, 509, 120), bar(516, 615, 120),
            bar(621, 724, 120), bar(730, 853, 120));

    private static byte[] inlinePage() {
        var image = page();
        // Move the first bracket and back repeat away from the system break.
        for (int y = 65; y < 190; y++)
            System.arraycopy(image, y * W + 670, image, y * W + 434, 200);
        rect(image, 634, 65, 245, 130, 255);
        for (int i = 0; i < 5; i++) rect(image, 634, 120 + i * 16, 236, 2, 20);
        // The first hook is aligned to the written third bar.
        rect(image, 617, 120, 4, 65, 255);
        for (int y = 70; y <= 105; y++)
            System.arraycopy(image, (y + 198) * W + 120, image, y * W + 622, 224);
        rect(image, 846, 70, 3, 22, 25);
        return image;
    }

    private static List<Integer> inlineRead(byte[] prepared, byte[] source, boolean rival) {
        var marks = new ArrayList<PrintedRepeatGlyphs.Mark>();
        if (rival) marks.add(new PrintedRepeatGlyphs.Mark(2, false, .4f, 0, 1));
        var endings = new ArrayList<PrintedEndingBrackets.Mark>();
        PrintedRepeatNavigation.recoverInlineEndings(INLINE, STAFFS, prepared, source, W, H, marks, endings, List.of());
        return ScoreNavigationPlan.create(INLINE.size(),
                PrintedRepeatNavigation.assemble(marks, endings, 0).directions()).sourceMeasures();
    }

    @Test public void coveredInterruptionUsesDistanceBetweenSampleCenters() {
        var bars = List.of(bar(84, 615, 120), bar(621, 724, 120), bar(730, 853, 120));
        var image = inlinePage();
        // Extend the first ending to leave enough roof on either side of the shadow.
        for (int y = 65; y < 110; y++)
            System.arraycopy(image, y * W + 434, image, y * W + 84, 60);
        rect(image, 144, 65, 360, 45, 255);
        rect(image, 144, 70, 360, 2, 25);
        var shadow = image.clone();
        // 74 centers span 73 px, just within the 4.6-space bound at 16 px per space.
        rect(shadow, 250, 50, 74, 42, 20);
        var pair = ClosedVoltaFirstEnding.inlinePair(bars, 1, 3, STAFFS.get(0), image, shadow, W, H);
        assertEquals(List.of(1), pair.first().passes());
        assertEquals(List.of(2), pair.second().passes());
        rect(shadow, 324, 50, 1, 42, 20);
        assertEquals(null, ClosedVoltaFirstEnding.inlinePair(bars, 1, 3, STAFFS.get(0), image, shadow, W, H));
        rect(shadow, 250, 50, 75, 42, 255);
        assertEquals(null, ClosedVoltaFirstEnding.inlinePair(bars, 1, 3, STAFFS.get(0), image, shadow, W, H));
    }

    @Test public void closedSecondRoofCoversTwoBars() {
        assertEquals(List.of(0, 1, 2, 3, 1, 4, 5), inlineRead(inlinePage(), inlinePage(), false));
    }

    @Test public void conflictOrUnpairedEvidenceAbstains() {
        var expected = List.of(0, 1, 2, 3, 4, 5);
        assertEquals(expected, inlineRead(inlinePage(), inlinePage(), true));
        for (int[] missing : new int[][] {{245, 115, 40, 75}, {595, 138, 9, 30},
                {449, 79, 20, 24}, {634, 77, 16, 25}, {845, 74, 6, 25}}) {
            byte[] onePlane = inlinePage();
            rect(onePlane, missing[0], missing[1], missing[2], missing[3], 255);
            assertEquals(expected, inlineRead(inlinePage(), onePlane, false));
        }
    }


    private static int shift(int x) {
        return Math.round((x - 455) * .08f);
    }

    private static byte[] tilted(byte[] plane) {
        byte[] image = new byte[W * H];
        Arrays.fill(image, (byte) 255);
        for (int x = 0; x < W; x++)
            for (int y = 50; y < 200; y++) image[(y + shift(x)) * W + x] = plane[y * W + x];
        return image;
    }

    private static List<Integer> slopedRoute(byte[] prepared, byte[] source,
            List<PlayingTechniqueDetector.Staff> rows) {
        var bars = new ArrayList<MeasureRegion>();
        for (var bar : INLINE) {
            float dy = shift(Math.round((bar.left() + bar.right()) * W * .5f)) / (float) H;
            bars.add(new MeasureRegion(bar.left(), bar.right(), bar.top() + dy, bar.bottom() + dy));
        }
        var marks = new ArrayList<PrintedRepeatGlyphs.Mark>();
        var endings = new ArrayList<PrintedEndingBrackets.Mark>();
        PrintedRepeatNavigation.recoverCurvedEndings(bars, rows, prepared, source, W, H, marks, endings, List.of());
        return ScoreNavigationPlan.create(bars.size(),
                PrintedRepeatNavigation.assemble(marks, endings, 0).directions()).sourceMeasures();
    }

    @Test public void tiltedStaffCarriesBothSelectors() {
        assertEquals(List.of(0, 1, 2, 3, 1, 4, 5),
                slopedRoute(tilted(inlinePage()), tilted(inlinePage()), STAFFS));
    }

    @Test public void projectionCannotSupplyMissingRulesOrSymbols() {
        var expected = List.of(0, 1, 2, 3, 4, 5);
        for (int[] missing : new int[][] {{70, 115, 800, 75}, {245, 115, 40, 75}, {595, 138, 9, 30},
                {449, 79, 20, 24}, {634, 77, 16, 25}, {845, 74, 6, 25}}) {
            byte[] plane = inlinePage();
            rect(plane, missing[0], missing[1], missing[2], missing[3], 255);
            assertEquals(Arrays.toString(missing), expected, slopedRoute(tilted(inlinePage()), tilted(plane), STAFFS));
        }
        assertEquals(expected, slopedRoute(tilted(inlinePage()), null, STAFFS));
        assertEquals(expected, slopedRoute(tilted(inlinePage()), tilted(inlinePage()),
                List.of(new PlayingTechniqueDetector.Staff(120, 184, 16, 0, 2))));
    }

    private static List<Integer> turnedRoute(byte[] page, byte[] original) {
        var bars = new ArrayList<MeasureRegion>();
        for (int i = 0; i < BARS.size(); i++) {
            var bar = BARS.get(i);
            float dy = i < 4 ? shift(Math.round((bar.left() + bar.right()) * W * .5f)) / (float) H : 0;
            bars.add(new MeasureRegion(bar.left(), bar.right(), bar.top() + dy, bar.bottom() + dy));
        }
        var prepared = tilted(page);
        var source = tilted(original);
        System.arraycopy(page, W * 250, prepared, W * 250, W * (H - 250));
        System.arraycopy(original, W * 250, source, W * 250, W * (H - 250));
        var marks = new ArrayList<PrintedRepeatGlyphs.Mark>();
        var endings = new ArrayList<PrintedEndingBrackets.Mark>();
        PrintedRepeatNavigation.recoverCurvedEndings(bars, STAFFS, prepared, source, W, H, marks, endings, List.of());
        return ScoreNavigationPlan.create(bars.size(),
                PrintedRepeatNavigation.assemble(marks, endings, 0).directions()).sourceMeasures();
    }

    @Test public void tiltedFirstEndingAndLevelSecondEndingKeepIndependentFrames() {
        assertEquals(List.of(0, 1, 2, 3, 1, 2, 4, 5, 6), turnedRoute(page(), page()));
        for (int[] box : new int[][] {{683, 79, 16, 25}, {130, 277, 18, 22}, {832, 140, 8, 24},
                {273, 140, 7, 25}, {730, 68, 32, 6}}) {
            var erased = page();
            rect(erased, box[0], box[1], box[2], box[3], 255);
            var direct = List.of(0, 1, 2, 3, 4, 5, 6);
            assertEquals(Arrays.toString(box), direct, turnedRoute(erased, page()));
            assertEquals(Arrays.toString(box), direct, turnedRoute(page(), erased));
        }
    }

    @Test public void localSlitStillRequiresBothDots() {
        var raw = inlinePage();
        rect(raw, 617, 120, 4, 65, 102);
        assertEquals(List.of(0, 1, 2, 3, 1, 4, 5), inlineRead(inlinePage(), raw, false));
        rect(raw, 595, 138, 9, 30, 255);
        assertEquals(List.of(0, 1, 2, 3, 4, 5), inlineRead(inlinePage(), raw, false));
    }

    @Test public void shadedPaperKeepsTheOriginalInkRequirement() {
        var raw = inlinePage();
        for (int i = 0; i < raw.length; i++) if ((raw[i] & 255) == 255) raw[i] = (byte) 140;
        var prepared = tilted(inlinePage());
        assertEquals(List.of(0, 1, 2, 3, 1, 4, 5), slopedRoute(prepared, tilted(raw), STAFFS));
        for (int[] missing : new int[][] {{245, 115, 40, 75}, {595, 138, 9, 30},
                {449, 79, 20, 24}, {634, 77, 16, 25}, {845, 74, 6, 25}}) {
            var cut = raw.clone();
            rect(cut, missing[0], missing[1], missing[2], missing[3], 140);
            assertEquals(Arrays.toString(missing), List.of(0, 1, 2, 3, 4, 5), slopedRoute(prepared, tilted(cut), STAFFS));
        }
    }

    private static boolean lowerWing(byte[] ink, byte[] raw, float x) {
        return RepeatBarlineNoteAliases.lowerRepeatWing(ink, raw, W, H, 853, 152, 16, x, 202);
    }

    private static byte[] stripedRepeat() {
        byte[] ink = page();
        for (int side : new int[]{-1, 1}) {
            for (int dx = -9; dx <= 9; dx++) {
                int y = 152 + side * (50 - Math.round(dx / 3f));
                rect(ink, 837 + dx, y - 8, 1, 7, 20);
                rect(ink, 837 + dx, y + 2, 1, 7, 20);
            }
        }
        return ink;
    }

    private static boolean wingRest(byte[] a, byte[] b, int x, int y, int span) {
        return RepeatBarlineNoteAliases.ownsWingRest(a, b, W, H, 853, 152, 16, x, y, span);
    }

    @Test public void mergedClosingWingMustReachTheDotOnBothRasters() {
        byte[] ink = stripedRepeat();
        assertEquals(true, wingRest(ink, ink.clone(), 839, 121, 54));
        assertEquals(true, wingRest(ink, ink.clone(), 839, 183, 54));
        assertEquals(false, wingRest(ink, ink.clone(), 839, 152, 54));
        assertEquals(false, wingRest(ink, ink.clone(), 821, 121, 54));
        assertEquals(false, wingRest(ink, ink.clone(), 839, 121, 25));
        assertEquals(false, wingRest(ink, ink, 839, 121, 54));
        for (int y : new int[]{88, 138, 188}) {
            byte[] partial = ink.clone();
            rect(partial, 825, y, 22, 28, 255);
            assertEquals(false, wingRest(ink, partial, 839, 121, 54));
            assertEquals(false, wingRest(partial, ink, 839, 121, 54));
        }
    }

    @Test public void ledgerHeadNeedsBothMirroredStripePairsAndClosingDotsToBeExcluded() {
        byte[] ink = stripedRepeat();
        assertEquals(true, lowerWing(ink, ink.clone(), 837));
        var following = new MeasureRegion(837f / W, 970f / W, 90f / H, 214f / H);
        assertEquals(true, RepeatBarlineNoteAliases.lowerRepeatWingAtEdge(
                ink, ink.clone(), W, H, following, 16, 837, 202));
        assertEquals(false, lowerWing(ink, ink.clone(), 814));
        assertEquals(false, lowerWing(ink, null, 837));
        assertEquals(false, lowerWing(ink, ink, 837));
        assertEquals(false, lowerWing(ink, new byte[10], 837));
        for (int y : new int[]{88, 138, 188}) {
            byte[] partial = ink.clone();
            rect(partial, 825, y, 22, 28, 255);
            assertEquals(false, lowerWing(ink, partial, 837));
            assertEquals(false, lowerWing(partial, ink, 837));
        }
        // A filled ledger head below a repeat has no channel separating two stripes.
        rect(ink, 828, 194, 19, 17, 20);
        assertEquals(false, lowerWing(ink, ink.clone(), 837));
    }
}
