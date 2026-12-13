// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Generated single-staff examples with an ambiguous ledger stem and uneven measure widths. */
public class WrittenStaffBoundaryTest {
    private static final int WIDTH = 800, HEIGHT = 240, GAP = 16;
    private static final int[] ROWS = {80, 96, 112, 128, 144};
    private final byte[] gray = new byte[WIDTH * HEIGHT];
    private final byte[] labels = new byte[gray.length];

    public WrittenStaffBoundaryTest() {
        Arrays.fill(gray, (byte) 255);
        for (int y : ROWS) fill(gray, 15, 780, y, y + 1, 15);
    }

    private void fill(byte[] data, int left, int right, int top, int bottom, int value) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(data, y * WIDTH + left, y * WIDTH + right + 1, (byte) value);
    }

    private MeasureRegion bar(int left, int right) {
        return new MeasureRegion(left / (float) WIDTH, right / (float) WIDTH, 46f / HEIGHT, 178f / HEIGHT);
    }

    @Test public void keepsShortWrittenBarWhenWidthFittingBisectsAnotherBeam() {
        fill(gray, 300, 302, 80, 144, 20);
        fill(gray, 418, 420, 80, 144, 20);
        fill(gray, 305, 330, 79, 84, 30);
        fill(gray, 100, 220, 151, 157, 0);
        var raw = List.of(bar(20, 292), bar(310, 410), bar(428, 770));
        var fit = List.of(bar(20, 150), bar(154, 292), bar(310, 770));
        assertEquals(raw, WrittenMeasureRowPreservation.preserveCountNeutralRows(raw, fit, gray, WIDTH, HEIGHT));
    }

    @Test public void expandedRestIsNotABeamDividedByInventedBarlines() {
        fill(gray, 55, 270, 109, 115, 0);
        fill(gray, 300, 302, 80, 144, 20);
        var rest = bar(20, 292);
        var raw = List.of(rest, bar(310, 770));
        var expanded = List.of(rest, rest, rest, rest, rest, rest, rest, rest, raw.get(1));
        assertEquals(expanded, WrittenMeasureRowPreservation.preserveCountNeutralRows(
                raw, expanded, gray, WIDTH, HEIGHT));
    }

    @Test public void beamAndHeadOnOppositeEndsBelongToOneStem() {
        fill(gray, 210, 211, 72, 144, 75);
        fill(gray, 210, 226, 68, 79, 75);
        assertFalse(FiniteBarlineEvidence.beamedLedgerStem(gray, WIDTH, HEIGHT, 210, ROWS, GAP, 0));
        fill(gray, 180, 245, 137, 143, 75);
        assertTrue(FiniteBarlineEvidence.beamedLedgerStem(gray, WIDTH, HEIGHT, 210, ROWS, GAP, 0));
        assertFalse(FiniteBarlineEvidence.detachedRule(labels, gray, WIDTH, HEIGHT, 210, ROWS, GAP, 0));
    }

    @Test public void pencilMarkAndFaintRuleNeedContinuousInkAndClearEnds() {
        fill(gray, 120, 121, 80, 144, 35);
        fill(gray, 115, 132, 59, 72, 0);
        fill(gray, 300, 302, 80, 144, 205);
        assertTrue(FiniteBarlineEvidence.detachedRule(labels, gray, WIDTH, HEIGHT, 120, ROWS, GAP, 0));
        assertTrue(FiniteBarlineEvidence.detachedRule(labels, gray, WIDTH, HEIGHT, 301, ROWS, GAP, 0));
        fill(gray, 300, 302, 97, 105, 255);
        fill(gray, 120, 121, 72, 80, 0);
        assertFalse(FiniteBarlineEvidence.detachedRule(labels, gray, WIDTH, HEIGHT, 120, ROWS, GAP, 0));
        assertFalse(FiniteBarlineEvidence.detachedRule(labels, gray, WIDTH, HEIGHT, 301, ROWS, GAP, 0));
    }

    @Test public void illustratedLedgerNoiseNeedsLocalInkSupport() throws Exception {
        var stem = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var head = stem.getDeclaredConstructor(int.class, int.class, int.class, int.class, int.class,
                float.class, float.class);
        head.setAccessible(true);
        var frame = OmrScoreInterpreter.Staff.class.getDeclaredConstructor(float.class, float.class, float.class);
        frame.setAccessible(true);
        var gate = OmrScoreInterpreter.class.getDeclaredMethod("unownedArtworkHead",
                byte[].class, int.class, int.class, stem, OmrScoreInterpreter.Staff.class, List.class, boolean.class);
        gate.setAccessible(true);
        var part = frame.newInstance(80f, 144f, 16f);
        Object suspected = head.newInstance(132, 300, 312, 33, 43, 306f, 38f);
        Object written = head.newInstance(219, 215, 233, 104, 116, 224f, 110f);
        fill(gray, 215, 233, 104, 116, 12);
        fill(gray, 300, 312, 33, 43, 125);
        assertFalse((boolean) gate.invoke(null, gray, WIDTH, HEIGHT, suspected, part, List.of(), true));
        assertTrue((boolean) gate.invoke(null, gray, WIDTH, HEIGHT, suspected, part, List.of(written), true));
        fill(gray, 300, 312, 33, 43, 12);
        assertFalse((boolean) gate.invoke(null, gray, WIDTH, HEIGHT, suspected, part, List.of(written), true));
    }

    @Test public void keepSmallLeadingHeadWithItsPrincipalOnlyAtAProvedRule() {
        fill(gray, 301, 302, 80, 144, 0);
        fill(labels, 294, 304, 163, 171, OmrMeasurePostProcessor.NOTEHEAD);
        fill(labels, 329, 349, 152, 166, OmrMeasurePostProcessor.NOTEHEAD);
        var bars = List.of(bar(20, 296), bar(306, 770));
        var adjusted = BracketedGraceBarlines.recover(bars, labels, gray, gray, WIDTH, HEIGHT);
        assertTrue(adjusted.get(1).left() * WIDTH < 294);
        var missing = gray.clone();
        fill(missing, 301, 302, 97, 110, 255);
        assertEquals(bars, BracketedGraceBarlines.recover(bars, labels, gray, missing, WIDTH, HEIGHT));
    }
}
