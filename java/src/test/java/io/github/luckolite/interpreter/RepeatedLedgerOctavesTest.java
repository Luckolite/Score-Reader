// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedLedgerOctavesTest {
    private static boolean read(int step, String fault) {
        int w = 140, h = 164, x = 72;
        int head = step == 14 ? 40 : 110;
        int peer = 150 - head;
        var prepared = new byte[w * h];
        Arrays.fill(prepared, (byte) 255);
        for (int y : new int[]{head, peer}) {
            for (int dy = -9; dy <= 9; dy++) {
                for (int dx = -12; dx <= 12; dx++) {
                    if (dx * dx / 144.0 + dy * dy / 81.0 <= 1)
                        prepared[(y + dy) * w + x + dx] = 8;
                }
            }
        }
        for (int row = 40; row <= 110; row++) prepared[row * w + x + 9] = 120;
        for (int row : step == 14 ? new int[]{60, 80} : new int[]{90}) {
            int reach = fault.equals("staff") ? 40 : 19;
            Arrays.fill(prepared, row * w + x - reach, row * w + x + reach, (byte) 190);
        }
        byte[] raw = prepared.clone();
        if (fault.equals("broken")) {
            for (int row = 66; row <= 75; row++) raw[row * w + x + 9] = -1;
        }
        if (fault.equals("missing")) Arrays.fill(raw, 59 * w, 62 * w, (byte) 255);
        return LedgerOctaveHeads.joinedLedger(prepared, raw, w, h, 20, x, head, x,
                fault.equals("sixth") ? peer - 20 : peer, step);
    }

    @Test public void sharedShaftOwnsTheLedgerInBothDirections() {
        assertTrue(read(14, ""));
        assertTrue(read(-4, ""));
    }

    @Test public void rejectsInterruptedStemOrRuleAndUnrelatedNotes() {
        for (var fault : new String[]{"broken", "missing", "staff", "sixth"}) assertFalse(fault, read(14, fault));
    }
}
