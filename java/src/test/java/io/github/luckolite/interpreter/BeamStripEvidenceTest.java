// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.*;

public final class BeamStripEvidenceTest {
    private static byte[] ink(int gap, float slope) {
        byte[] page = new byte[160 * 160];
        Arrays.fill(page, (byte) 255);
        for (int x = 20; x <= 140; x++) {
            int center = 80 + Math.round((x - 80) * slope);
            for (int y = center - gap / 4; y <= center + gap / 4; y++) page[y * 160 + x] = 0;
        }
        return page;
    }

    @Test
    public void parallelEdgesMustExtendThroughTheHeadOnBothImages() {
        for (int gap : new int[] {10, 16, 22}) {
            for (float slope : new float[] {-.2f, 0, .1f}) {
                byte[] beam = ink(gap, slope);
                for (int y = 80; y < 140; y++) beam[y * 160 + 80] = 0;
                assertTrue(BeamStripEvidence.strip(beam, beam.clone(), 160, 160, 80, 80, gap));
                byte[] head = beam.clone();
                for (int y = 80 - gap / 2; y <= 80 + gap / 2; y++) {
                    Arrays.fill(head, y * 160 + 80 - gap / 2, y * 160 + 81 + gap / 2, (byte) 0);
                }
                assertFalse(BeamStripEvidence.strip(beam, head, 160, 160, 80, 80, gap));
                assertFalse(BeamStripEvidence.strip(head, beam, 160, 160, 80, 80, gap));
                assertFalse(BeamStripEvidence.strip(beam, beam.clone(), 160, 160, 20, 80, gap));
            }
        }
    }

    @Test
    public void broadChordAndStaffRuleAreNotABeam() {
        byte[] page = ink(2, 0);
        for (int i : new int[] {-1, 1}) {
            for (int y = -10; y <= 10; y++) {
                for (int x = -12; x <= 12; x++) {
                    if (x * x + y * y < 100) page[(80 + y + i * 5) * 160 + 80 + x + i * 10] = 0;
                }
            }
        }
        assertFalse(BeamStripEvidence.strip(page, page.clone(), 160, 160, 80, 80, 20));
    }

    @Test
    public void terminalBeamRequiresTheSameShaftInBothImages() {
        for (int sign : new int[] {-1, 1}) {
            byte[] strip = new byte[160 * 160];
            Arrays.fill(strip, (byte) 255);
            for (int x = -52; x <= 8; x++) {
                for (int y = -6; y <= 6; y++)
                    strip[(80 + y) * 160 + 80 + sign * x] = 0;
            }
            byte[] shaft = strip.clone();
            for (int y = 0; y < 45; y++) shaft[(80 + sign * y) * 160 + 80 + sign * 7] = 0;
            assertTrue(BeamStripEvidence.strip(shaft, shaft.clone(), 160, 160, 80, 80, 20));
            assertFalse(BeamStripEvidence.strip(shaft, strip, 160, 160, 80, 80, 20));
            assertFalse(BeamStripEvidence.strip(strip, shaft, 160, 160, 80, 80, 20));
        }
    }
}
