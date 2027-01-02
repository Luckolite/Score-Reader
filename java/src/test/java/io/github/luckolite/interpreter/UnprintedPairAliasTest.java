// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class UnprintedPairAliasTest {
    private static final int W = 600, H = 920;

    private static SelectedMeasureOrigins.PhysicalMember frame(int y) {
        return new SelectedMeasureOrigins.PhysicalMember(new Object(), new int[]{y,y+12,y+24,y+36,y+48},
                12, 8, W-9, 0, null);
    }

    private static void print(byte[] plane, int top, int gap, int length) {
        for (int y = top; y <= top + 4 * gap; y += gap)
            Arrays.fill(plane, y * W + 8, y * W + 8 + length, (byte) 20);
    }

    private static int count(boolean extra, boolean small, boolean paired) {
        var rows = new ArrayList<OmrScoreInterpreter.Staff>();
        rows.add(new OmrScoreInterpreter.Staff(50, 98, 12));
        rows.add(new OmrScoreInterpreter.Staff(120, 152, 8));
        rows.add(new OmrScoreInterpreter.Staff(180, 228, 12));
        for (int i = 0; i < rows.size(); i++) {
            rows.get(i).index = i;
            rows.get(i).count = 3;
        }
        byte[] raw = new byte[W*H];
        Arrays.fill(raw, (byte) 255);
        for (int y : new int[]{50,180,350,480,650,780}) print(raw, y, 12, W-16);
        var prepared = raw.clone();
        if (extra) print(raw, 120, 8, small ? 48 : W-16);
        var systems = List.of(List.of(frame(50),frame(180)), List.of(frame(350),frame(480)),
                paired ? List.of(frame(650),frame(780)) : List.of(frame(650)));
        PhysicalStaffOwnership.rejectUnprintedPairAliases(rows, systems, raw, prepared, W, H);
        return rows.size();
    }

    @Test public void unsupportedAliasIsRejected() { assertEquals(2, count(false, false, true)); }
    @Test public void extraSourceStaffSurvives() { assertEquals(3, count(true, false, true)); }
    @Test public void shortCueSurvives() { assertEquals(3, count(true, true, true)); }
    @Test public void mixedSystemPageIsUntouched() { assertEquals(3, count(false, false, false)); }
}
