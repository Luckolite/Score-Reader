// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public final class SourcePrefixGeometryTest {
    private static final int WIDTH = 900, HEIGHT = 250, TOP = 95, GAP = 12;
    private static final int BOTTOM = TOP + 4 * GAP, END = 720;
    private static final List<Integer> CURRENT = List.of(300, 350, 490, 620, END);
    private static final List<Integer> SOURCE = List.of(90, 210, 350, 490, 620, END);

    @Test public void usesOnlyTheMissingOpeningAndKeepsTheExistingSuffix() {
        var fixture = new Page();
        assertEquals(SOURCE, candidate(row(CURRENT), row(SOURCE), fixture.labels, fixture.raw.clone(), fixture.raw));
    }

    @Test public void requiresAnOwnedHeadAndIndependentEvidenceOfTheMissingDivider() {
        var fixture = new Page();
        assertNull(candidate(row(CURRENT), row(SOURCE), new byte[fixture.raw.length], fixture.raw.clone(), fixture.raw));
        byte[] incomplete = fixture.raw.clone();
        for (int y = TOP; y <= BOTTOM; y++)
            if ((y - TOP) % GAP != 0) incomplete[y * WIDTH + 210] = (byte) 229;
        assertNull(candidate(row(CURRENT), row(SOURCE), fixture.labels, incomplete, fixture.raw));
    }

    @Test public void keepsAnIndependentlyPrintedBoundaryAndRejectsADisagreeingSuffix() {
        var fixture = new Page();
        var different = List.of(90, 210, 350, 510, 620, END);
        assertNull(candidate(row(CURRENT), row(different), fixture.labels, fixture.raw.clone(), fixture.raw));
        for (int y = TOP; y <= BOTTOM; y++)
            fixture.raw[y * WIDTH + 300] = 24;
        assertNull(candidate(row(CURRENT), row(SOURCE), fixture.labels, fixture.raw.clone(), fixture.raw));
    }

    private static List<Integer> candidate(OmrMeasurePostProcessor.SystemRun current,
            OmrMeasurePostProcessor.SystemRun source, byte[] labels, byte[] prepared, byte[] original) {
        return OmrMeasurePostProcessor.sourcePrefixCandidate(
                current, source, labels, prepared, original, WIDTH, HEIGHT);
    }

    private static OmrMeasurePostProcessor.SystemRun row(List<Integer> cuts) {
        var staff = new OmrMeasurePostProcessor.StaffRun(TOP, BOTTOM, GAP, cuts.get(0), END, cuts, 0);
        return new OmrMeasurePostProcessor.SystemRun(staff);
    }

    private static final class Page {
        final byte[] labels = new byte[WIDTH * HEIGHT];
        final byte[] raw = new byte[WIDTH * HEIGHT];

        Page() {
            Arrays.fill(raw, (byte) 229);
            for (int y = TOP; y <= BOTTOM; y += GAP)
                Arrays.fill(raw, y * WIDTH + 90, y * WIDTH + END + 1, (byte) 39);
            for (int x : SOURCE.subList(1, SOURCE.size()))
                for (int y = TOP; y <= BOTTOM; y++) {
                    raw[y * WIDTH + x] = 24;
                    labels[y * WIDTH + x] = OmrMeasurePostProcessor.STEM_OR_REST;
                }
            for (int y = TOP + 18; y <= TOP + 24; y++)
                for (int x = 157; x <= 166; x++) {
                    raw[y * WIDTH + x] = 29;
                    labels[y * WIDTH + x] = OmrMeasurePostProcessor.NOTEHEAD;
                }
        }
    }
}
