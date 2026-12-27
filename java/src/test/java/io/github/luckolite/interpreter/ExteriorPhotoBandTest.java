// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class ExteriorPhotoBandTest {
    private enum Kind { TEXTURE, RAW_RULES, PREPARED_RULES, LOCAL_CLEF, STAFF_MASK, NEARBY, FEW }

    private static boolean retained(boolean footer, Kind kind) throws Exception {
        int width = 960, height = 900, gap = 12;
        int edge = footer ? 828 : 24;
        byte[] labels = new byte[width * height], raw = new byte[labels.length];
        Arrays.fill(raw, (byte) 244);
        for (int y = edge - gap; y <= edge + 5 * gap; y++) {
            int start = y * width;
            for (int x = 0; x < width; x++) {
                raw[start + x] = (byte) (x < width / 2 ? 124 : 168);
                if (kind != Kind.LOCAL_CLEF || x < 160)
                    labels[start + x] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                if (kind == Kind.STAFF_MASK && (y - edge) % gap == 0)
                    labels[start + x] = OmrMeasurePostProcessor.STAFF;
            }
        }
        // Short fragments at the sparse probe columns. They cannot form five continuous rules.
        for (int y = edge; y <= edge + 2 * gap; y += gap)
            for (int x : new int[]{200, 340, 480, 620, 760})
                Arrays.fill(raw, y * width + x - 42, y * width + x + 43, (byte) 12);
        byte[] prepared = raw.clone();
        int[] centers = kind == Kind.FEW ? new int[]{344, 525}
                : kind == Kind.NEARBY ? new int[]{132, 401, 722} : new int[]{260, 412, 587};
        var rows = new ArrayList<Object>();
        var type = OmrMeasurePostProcessor.class;
        var staff = Class.forName(type.getName() + "$StaffRun");
        var ctor = staff.getDeclaredConstructor(int.class, int.class, float.class,
                int.class, int.class, List.class, float.class);
        ctor.setAccessible(true);
        var bars = List.of(60, 480, 900);
        for (int top : centers) {
            for (int y = top; y <= top + 4 * gap; y += gap) {
                Arrays.fill(raw, y * width + 60, y * width + 901, (byte) 0);
                Arrays.fill(prepared, y * width + 60, y * width + 901, (byte) 0);
            }
            rows.add(ctor.newInstance(top, top + 4 * gap, (float) gap, 60, 900, bars, 0f));
        }
        if (kind == Kind.RAW_RULES || kind == Kind.PREPARED_RULES)
            for (int y = edge; y <= edge + 4 * gap; y += gap)
                Arrays.fill(kind == Kind.RAW_RULES ? raw : prepared, y * width + 60, y * width + 901, (byte) 0);
        var suspect = ctor.newInstance(edge, edge + 4 * gap, (float) gap, 60, 900, bars, 0f);
        rows.add(footer ? rows.size() : 0, suspect);
        var method = type.getDeclaredMethod("removeExteriorArtworkStaffs", List.class,
                byte[].class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        method.invoke(null, rows, labels, prepared, raw, width, height);
        return rows.contains(suspect);
    }

    @Test public void headerTextureAloneCannotAnchorThePrintedExtent() throws Exception {
        assertFalse(retained(false, Kind.TEXTURE));
        assertFalse(retained(true, Kind.TEXTURE));
    }

    @Test public void originalOrCorrectedPrintedRulesAndShortHeadersRemain() throws Exception {
        for (boolean footer : new boolean[]{false, true})
            for (Kind k : Kind.values())
                if (k != Kind.TEXTURE) assertTrue(k.name(), retained(footer, k));
    }
}
