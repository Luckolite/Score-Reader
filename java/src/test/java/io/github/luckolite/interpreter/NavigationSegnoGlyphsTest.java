// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original synthetic crossed-S polygon used by the existing segno ownership controls. */
public class NavigationSegnoGlyphsTest {
    static final int W = 240, H = 260;
    final byte[] gray = new byte[W * H];
    final List<PlayingTechniqueDetector.Staff> staffs =
            List.of(new PlayingTechniqueDetector.Staff(160, 224, 16, 0, 1));

    public NavigationSegnoGlyphsTest() {
        Arrays.fill(gray, (byte) 255);
    }

    void line(int x1, int y1, int x2, int y2) {
        int n = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1));
        for (int i = 0; i <= n; i++) {
            int x = Math.round(x1 + (x2 - x1) * i / (float) n),
                    y = Math.round(y1 + (y2 - y1) * i / (float) n);
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) gray[(y + dy) * W + x + dx] = 0;
        }
    }

    void dot(int x, int y) {
        for (int dy = -2; dy <= 2; dy++)
            for (int dx = -2; dx <= 2; dx++)
                if (dx * dx + dy * dy <= 5) gray[(y + dy) * W + x + dx] = 0;
    }

    void body() {
        line(116, 94, 119, 87);
        line(119, 87, 112, 84);
        line(112, 84, 104, 90);
        line(104, 90, 107, 101);
        line(107, 101, 121, 111);
        line(121, 111, 124, 122);
        line(124, 122, 117, 128);
        line(117, 128, 110, 125);
        line(110, 125, 112, 119);
        line(99, 128, 128, 84);
    }

    @Test
    public void fullGlyphFoundWithoutSemanticHeadPrediction() {
        body();
        dot(99, 108);
        dot(128, 102);
        assertEquals(1, NavigationSegnoGlyphs.detect(gray, W, H, staffs).size());
    }

    @Test
    public void twoThresholdsDoNotDuplicateTheSameSign() {
        body();
        dot(99, 108);
        dot(128, 102);
        assertEquals(1, NavigationSegnoGlyphs.detect(gray, W, H, staffs).size());
    }

    @Test
    public void incompleteCrossedSDoesNotMakeADestination() {
        body();
        dot(128, 102);
        assertEquals(List.of(), NavigationSegnoGlyphs.detect(gray, W, H, staffs));
    }

    @Test
    public void glyphOutsideStaffDirectionBandIsIgnored() {
        body();
        dot(99, 108);
        dot(128, 102);
        assertEquals(
                List.of(),
                NavigationSegnoGlyphs.detect(
                        gray,
                        W,
                        H,
                        List.of(new PlayingTechniqueDetector.Staff(50, 114, 16, 0, 1))));
    }

    @Test
    public void emptyAndInvalidInputAreSafe() {
        assertEquals(List.of(), NavigationSegnoGlyphs.detect(gray, W, H, staffs));
        assertEquals(List.of(), NavigationSegnoGlyphs.detect(null, W, H, staffs));
    }

    @Test
    public void rawInkIsNotMutated() {
        body();
        dot(99, 108);
        dot(128, 102);
        byte[] original = gray.clone();
        NavigationSegnoGlyphs.detect(gray, W, H, staffs);
        assertArrayEquals(original, gray);
    }

    void raisedGlyph() {
        body();
        dot(99, 108);
        dot(128, 102);
        byte[] source = gray.clone();
        Arrays.fill(gray, (byte) 255);
        System.arraycopy(source, 48 * W, gray, 0, (H - 48) * W);
    }

    @Test
    public void completeBodyAboveOldBandStillHasStaffOwnership() {
        raisedGlyph();
        assertEquals(1, NavigationSegnoGlyphs.detect(gray, W, H, staffs).size());
    }

    @Test
    public void raisedSegnoResolvesToTheSystemOpening() {
        raisedGlyph();
        var lowerStaff = List.of(new PlayingTechniqueDetector.Staff(180, 244, 16, 0, 1));
        var glyphs = NavigationSegnoGlyphs.detect(gray, W, H, lowerStaff);
        var measures = List.of(new MeasureRegion(.2f, .65f, .68f, .96f));
        assertEquals(
                List.of(new ScorePlaybackDirection(0, ScorePlaybackDirection.Kind.SEGNO)),
                ScoreNavigationDetector.detect(List.of(), glyphs, lowerStaff, measures, W, H));
    }

    @Test
    public void largerSegnoStillRequiresBothDots() {
        var smallStaff = List.of(new PlayingTechniqueDetector.Staff(194, 238, 11, 0, 1));
        body();
        dot(128, 102);
        assertEquals(List.of(), NavigationSegnoGlyphs.detect(gray, W, H, smallStaff));
        dot(99, 108);
        assertEquals(1, NavigationSegnoGlyphs.detect(gray, W, H, smallStaff).size());
    }

    @Test
    public void expandedProofBandDoesNotExpandBoundaryOwnership() {
        raisedGlyph();
        assertEquals(
                List.of(),
                NavigationSegnoGlyphs.detect(
                        gray,
                        W,
                        H,
                        List.of(new PlayingTechniqueDetector.Staff(184, 248, 16, 0, 1))));
    }

    private void heavySign(boolean bothDots) {
        line(111, 90, 111, 86);
        line(111, 86, 108, 84);
        line(108, 84, 102, 87);
        line(102, 87, 102, 93);
        line(102, 93, 125, 110);
        line(125, 110, 125, 116);
        line(125, 116, 119, 119);
        line(119, 119, 116, 117);
        line(116, 117, 116, 113);
        line(99, 119, 128, 84);
        line(103, 106, 110, 104);
        dot(103, 106);
        if (bothDots) {
            line(124, 97, 117, 99);
            dot(124, 97);
        }
    }

    @Test
    public void joinedDotsRequireBothCurlOpeningsOnBothImages() {
        heavySign(true);
        byte[] source = gray.clone();
        assertEquals(1, NavigationSegnoGlyphs.detect(gray, source, W, H, staffs).size());
        assertTrue(NavigationSegnoGlyphs.detect(gray, W, H, staffs).isEmpty());
        for (int y = 87; y <= 95; y++) Arrays.fill(source, y * W + 101, y * W + 114, (byte) 0);
        assertTrue(NavigationSegnoGlyphs.detect(gray, source, W, H, staffs).isEmpty());
    }

    @Test
    public void oneJoinedDotDoesNotProveTheSign() {
        heavySign(false);
        assertTrue(NavigationSegnoGlyphs.detect(gray, gray.clone(), W, H, staffs).isEmpty());
    }

    private byte[] coreSign(boolean curls) {
        if (curls) heavySign(true);
        else {
            line(99, 119, 128, 84);
            line(103, 106, 110, 104);
            line(124, 97, 117, 99);
            dot(103, 106);
            dot(124, 97);
        }
        // The two dark cores remain distinct below the first connected
        // component threshold, while their lighter rims join the diagonal.
        for (int i = 0; i < gray.length; i++) if (gray[i] == 0) gray[i] = 50;
        dot(103, 106);
        dot(124, 97);
        assertTrue(SegnoFragmentInk.darkDotCores(gray, W, H, 98, 83, 129, 120, 16));
        return gray.clone();
    }

    @Test public void dotCoresAndSlashRequireBothCurls() {
        byte[] source = coreSign(false);
        assertTrue(NavigationSegnoGlyphs.detect(gray, source, W, H, staffs).isEmpty());
    }

    @Test public void darkCoresOnJoinedGlyphStillIdentifyTheSign() {
        byte[] source = coreSign(true);
        assertEquals(1, NavigationSegnoGlyphs.detect(gray, source, W, H, staffs).size());
    }

    @Test public void displacedLineNeedsIndependentLocalRuleEvidence() {
        heavySign(true);
        var displaced = List.of(new PlayingTechniqueDetector.Staff(112, 176, 16, 0, 1));
        byte[] noRules = gray.clone();
        assertTrue(NavigationSegnoGlyphs.detect(gray, noRules, W, H, displaced).isEmpty());
        for (int y = 132; y <= 196; y += 16) line(40, y, 185, y);
        byte[] source = gray.clone();
        assertEquals(1, NavigationSegnoGlyphs.detect(gray, source, W, H, displaced).size());
        assertTrue(NavigationSegnoGlyphs.detect(gray, noRules, W, H, displaced).isEmpty());
        assertTrue(NavigationSegnoGlyphs.detect(noRules, source, W, H, displaced).isEmpty());
        Arrays.fill(source, 80 * W, 125 * W, (byte) 255);
        assertTrue(NavigationSegnoGlyphs.detect(gray, source, W, H, displaced).isEmpty());
    }

    private void closeBody() {
        // Two curled terminals, a crossed diagonal, and paper before the first rule.
        line(109, 95, 112, 96);
        line(112, 96, 111, 92);
        line(111, 92, 107, 90);
        line(107, 90, 101, 92);
        line(101, 92, 99, 98);
        line(99, 98, 102, 103);
        line(102, 103, 113, 108);
        dot(110, 94);
        line(124, 88, 113, 108);
        for (int y = 85; y <= 108; y++) for (int x = 95; x <= 130; x++)
            if (gray[y * W + x] == 0) gray[(216 - y) * W + 226 - x] = 0;
        for (int y = 134; y <= 194; y += 15) line(40, y, 185, y);
    }

    private List<ScoreNavigationDetector.Glyph> closeMarks(byte[] source) {
        return NavigationSegnoGlyphs.detect(gray, source, W, H,
                List.of(new PlayingTechniqueDetector.Staff(134, 194, 15, 0, 1)));
    }

    @Test public void engravedTerminalsCloseToMeasuredRulesOwnTheDestination() {
        closeBody();
        assertEquals(1, closeMarks(gray.clone()).size());
        assertTrue(closeMarks(null).isEmpty());
        byte[] absent = gray.clone();
        Arrays.fill(absent, 130 * W, 202 * W, (byte) 255);
        assertTrue(closeMarks(absent).isEmpty());
        Arrays.fill(absent, (byte) 255);
        assertTrue(closeMarks(absent).isEmpty());
    }

    @Test public void ruleAdjacentFragmentCannotBorrowASecondCurlOrCrossing() {
        closeBody();
        byte[] source = gray.clone();
        Arrays.fill(source, 88 * W, 101 * W, (byte) 255);
        assertTrue(closeMarks(source).isEmpty());
        source = gray.clone();
        for (int y = 86; y <= 100; y++)
            Arrays.fill(source, y * W + 116, y * W + 129, (byte) 255);
        assertTrue(closeMarks(source).isEmpty());
        dot(126, 103);
        assertTrue(closeMarks(gray.clone()).isEmpty());
    }

    @Test public void displacedFrameFollowsOnlyTheMeasuredStaff() {
        closeBody();
        var displaced = List.of(new PlayingTechniqueDetector.Staff(146, 206, 15, 0, 1));
        byte[] frame = Arrays.copyOf(gray, 300 * W);
        Arrays.fill(frame, gray.length, frame.length, (byte) 255);
        assertEquals(1, NavigationSegnoGlyphs.detect(frame, frame.clone(), W, 300, displaced).size());
        byte[] absent = frame.clone();
        Arrays.fill(absent, 130 * W, 202 * W, (byte) 255);
        assertTrue(NavigationSegnoGlyphs.detect(frame, absent, W, 300, displaced).isEmpty());
    }

    @Test public void roundedNominalMarginsDoNotReplaceMeasuredClearance() {
        closeBody();
        byte[] frame = Arrays.copyOf(gray, 300 * W);
        Arrays.fill(frame, gray.length, frame.length, (byte) 255);
        var tilted = List.of(new PlayingTechniqueDetector.Staff(121, 181, 15, 0, 1));
        assertEquals(1, NavigationSegnoGlyphs.detect(frame, frame.clone(), W, 300, tilted).size());
        for (int y = 133; y < 300; y++) Arrays.fill(frame, y * W, (y + 1) * W, (byte) 255);
        assertTrue(NavigationSegnoGlyphs.detect(frame, frame.clone(), W, 300, tilted).isEmpty());
    }

    @Test public void onlyTheEngravedSignOwnsTheTinyCurl() {
        closeBody();
        assertTrue(NavigationSegnoGlyphs.ownsCloseFragment(gray, gray.clone(), W, H, 108, 94, 134, 15));
        assertFalse(NavigationSegnoGlyphs.ownsCloseFragment(gray, gray.clone(), W, H, 138, 94, 134, 15));
        var faint = gray.clone();
        Arrays.fill(faint, 88 * W, 101 * W, (byte) 255);
        assertFalse(NavigationSegnoGlyphs.ownsCloseFragment(gray, faint, W, H, 108, 94, 134, 15));
    }

    @Test public void pairedReturnAboveLocalRailsNeedsBothDotsAndBothExposures() {
        closeBody();
        for (int y = 134; y <= 194; y += 15) line(8, y, 40, y);
        var previous = new MeasureRegion(0, .20f, 102.5f / H, 225.5f / H);
        var bar = new MeasureRegion(.22f, 113f / W, 102.5f / H, 225.5f / H);
        assertFalse(NavigationSegnoGlyphs.atClosingBar(gray, gray.clone(), W, H, previous, bar));
        dot(126, 103);
        var partial = gray.clone();
        dot(100, 113);
        assertTrue(NavigationSegnoGlyphs.atClosingBar(gray, gray.clone(), W, H, previous, bar));
        assertFalse(NavigationSegnoGlyphs.atClosingBar(gray, partial, W, H, previous, bar));
        assertFalse(NavigationSegnoGlyphs.atClosingBar(gray, gray, W, H, previous, bar));
        byte[] missing = gray.clone();
        Arrays.fill(missing, 134 * W, 202 * W, (byte) 255);
        assertFalse(NavigationSegnoGlyphs.atClosingBar(gray, missing, W, H, previous, bar));
    }
}
