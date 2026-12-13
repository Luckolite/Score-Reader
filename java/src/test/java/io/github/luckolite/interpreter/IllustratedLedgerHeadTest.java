// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class IllustratedLedgerHeadTest {
    @Test public void onlyRejectsPaleUnownedLedgerPatchNearRealInk() throws Exception {
        int width = 240, height = 180;
        byte[] gray = new byte[width * height];
        Arrays.fill(gray, (byte) 255);
        for (int y = 28; y <= 38; y++) Arrays.fill(gray, y * width + 80, y * width + 96, (byte) 90);
        for (int y = 86; y <= 98; y++) Arrays.fill(gray, y * width + 134, y * width + 150, (byte) 25);
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = type.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        var patch = constructor.newInstance(148, 80, 95, 28, 38, 87f, 33f);
        var note = constructor.newInstance(162, 134, 149, 86, 98, 141f, 92f);
        var staff = new OmrScoreInterpreter.Staff(65f, 129f, 16f);
        var check = OmrScoreInterpreter.class.getDeclaredMethod("unownedArtworkHead", byte[].class,
                int.class, int.class, type, OmrScoreInterpreter.Staff.class, List.class, boolean.class);
        check.setAccessible(true);
        var heads = List.of(patch, note);
        assertEquals(true, check.invoke(null, gray, width, height, patch, staff, heads, true));
        assertEquals(false, check.invoke(null, gray, width, height, patch, staff, List.of(patch), true));
        assertEquals(false, check.invoke(null, gray, width, height, patch, staff, heads, false));
        Arrays.fill(gray, 33 * width + 65, 33 * width + 110, (byte) 12);
        Arrays.fill(gray, 34 * width + 65, 34 * width + 110, (byte) 12);
        assertEquals(false, check.invoke(null, gray, width, height, patch, staff, heads, true));
    }
}
