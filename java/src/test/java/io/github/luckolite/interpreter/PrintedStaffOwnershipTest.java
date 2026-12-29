// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PrintedStaffOwnershipTest {
    private static final int W = 1200, H = 360, GAP = 16;
    private final byte[] gray = new byte[W * H], labels = new byte[W * H];

    public PrintedStaffOwnershipTest() {
        Arrays.fill(gray, (byte) 255);
    }

    private void rail(int from, int to, int y) {
        for (int dy = -1; dy <= 1; dy++) {
            Arrays.fill(gray, (y + dy) * W + from, (y + dy) * W + to, (byte) 30);
            Arrays.fill(labels, (y + dy) * W + from, (y + dy) * W + to, (byte) 4);
        }
    }

    @Test public void denseLedgerStacksNeedIndependentContinuousRules() {
        for (int y = 120; y <= 184; y += GAP) rail(40, 1160, y);
        for (int x = 50; x < 1120; x += 70) {
            rail(x, x + 26, 88);
            rail(x, x + 26, 104);
        }
        assertTrue(weaker());
        rail(300, 550, 88);
        rail(300, 550, 104);
        assertFalse(weaker());
    }

    private boolean weaker() {
        return LedgerStaffAlias.weakerPhase(gray, W, H,
                GAP, (line, x) -> 88 + GAP * line,
                GAP, (line, x) -> 120 + GAP * line, -2, -1, -1);
    }

    @Test public void complementaryRailGapsCanStillEstablishACroppedPhase() {
        for (int line = 0; line < 4; line++) {
            int y = 304 + line * GAP;
            for (int col = 0; col < 12; col++)
                if (col % 4 != line) rail(col * 100, col * 100 + 100, y);
        }
        for (int y = 308; y < 319; y++) {
            Arrays.fill(gray, y * W + 170, y * W + 186, (byte) 0);
            Arrays.fill(labels, y * W + 170, y * W + 186, (byte) 2);
        }
        var frame = ClippedStaffFrame.detectThreeVisible(labels, gray, W, H, GAP, false);
        assertNotNull(frame);
        assertEquals(368, frame.bottom(), .5);
        assertFalse(ClippedStaffFrame.barContinuesToEdge(gray, W, H, frame, false, 450, 216));
        Arrays.fill(labels, (352 - 1) * W, (352 + 2) * W, (byte) 0);
        assertNull(ClippedStaffFrame.detectThreeVisible(labels, gray, W, H, GAP, false));
    }

    @Test public void shortHeaderNeedsItsOwnInkEvenWithSemanticSupport() {
        for (int y = 128; y <= 192; y += GAP) rail(40, 1160, y);
        var row = new OmrMeasurePostProcessor.StaffRun(48, 96, 12, 300, 480, List.of(300, 480), 0);
        var below = new OmrMeasurePostProcessor.StaffRun(128, 192, GAP, 40, 1160, List.of(40, 550, 1160), 0);
        rail(315, 450, 60);
        rail(332, 466, 72);
        assertTrue(OmrMeasurePostProcessor.unsupportedHeaderFragment(row, below, gray, gray, W, H));
        for (int y = 48; y <= 96; y += 12) rail(300, 480, y);
        assertFalse(OmrMeasurePostProcessor.unsupportedHeaderFragment(row, below, gray, gray, W, H));
    }
    @Test public void clippedTrebleNeedsUpperEyeAndBothVisibleCoilTurns() {
        int x = 280, top = 300;
        // Gap 16, staff extends four pixels beyond the page.
        for (int dy = 4; dy < 10; dy++) {
            rail(x, x + 4, top - dy);
            rail(x + 13, x + 16, top - dy);
            rail(x - 17, x - 14, top + 2 * GAP + dy);
            rail(x - 5, x + 3, top + 2 * GAP + dy);
        }
        assertFalse(OmrScoreInterpreter.clippedTrebleInk(gray, W, H, x, top, GAP));
        for (int dy = 4; dy < 10; dy++) {
            rail(x - 15, x - 11, top + 3 * GAP + dy);
            rail(x + 12, x + 16, top + 3 * GAP + dy);
        }
        assertTrue(OmrScoreInterpreter.clippedTrebleInk(gray, W, H, x, top, GAP));
        Arrays.fill(gray, (top - GAP) * W, top * W, (byte) 255);
        assertFalse(OmrScoreInterpreter.clippedTrebleInk(gray, W, H, x, top, GAP));
    }

    @Test public void aFilledUpperHeadNeedsAShaftAndEveryLedgerOnBothRasters() throws Exception {
        int x = 240, y = 96;
        for (int line = 1; line <= 4; line++) rail(x - 16, x + 17, 160 - line * GAP);
        for (int dy = -8; dy <= 8; dy++) {
            for (int dx = -11; dx <= 11; dx++) {
                if (dx * dx / 121.0 + dy * dy / 64.0 <= 1) gray[(y + dy) * W + x + dx] = 0;
            }
        }
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var head = ctor.newInstance(260, x - 11, x + 11, y - 8, y + 8, (float) x, (float) y);
        var staff = new OmrScoreInterpreter.Staff(160, 224, GAP);
        staff.count = 2;
        var check = OmrScoreInterpreter.class.getDeclaredMethod("pairedLedgerStack",
                byte[].class, byte[].class, int.class, int.class, type,
                OmrScoreInterpreter.Staff.class, OmrScoreInterpreter.Staff.class, List.class);
        check.setAccessible(true);
        assertFalse((boolean) check.invoke(null, gray, gray.clone(), W, H, head, staff, staff, List.of(head)));
        for (int row = y; row < 178; row++) gray[row * W + x - 10] = 0;
        var raw = gray.clone();
        assertTrue((boolean) check.invoke(null, gray, raw, W, H, head, staff, staff, List.of(head)));
        Arrays.fill(raw, 127 * W, 130 * W, (byte) 255);
        assertFalse((boolean) check.invoke(null, gray, raw, W, H, head, staff, staff, List.of(head)));
    }
}
