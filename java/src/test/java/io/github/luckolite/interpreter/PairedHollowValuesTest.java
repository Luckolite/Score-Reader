// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PairedHollowValuesTest {
    private static final int W = 280, H = 360;
    private final byte[] image = new byte[W * H];

    private void draw(int x, int y, boolean filled) {
        for (int dy = -10; dy <= 10; dy++)
            for (int dx = -14; dx <= 14; dx++) {
                double r = dx*dx/196.0 + dy*dy/100.0;
                if (r <= 1 && (filled || (dx + .8*dy)*(dx + .8*dy)/30.0 + dy*dy/40.0 >= 1 || Math.abs(dy) <= 1))
                    image[(y + dy)*W + x + dx] = 20;
            }
        for (int row = y; row <= y + 76; row++)
            Arrays.fill(image, row*W + x - 13, row*W + x - 10, (byte) 20);
    }

    private int changed(boolean filled, int offset, boolean anchor, boolean missing) throws Exception {
        Arrays.fill(image, (byte) 235);
        Class<?> cls = OmrScoreInterpreter.class;
        Class<?> detected = Class.forName(cls.getName() + "$DetectedNote");
        var note = detected.getDeclaredConstructors()[0];
        var box = Class.forName(cls.getName() + "$Component").getDeclaredConstructors()[0];
        box.setAccessible(true);
        note.setAccessible(true);
        var group = new ArrayList<Object>();
        for (int i = 0; i < 4; i++) {
            int staff = i % 2, x = 64 + 122*(i/2) + (i == 3 ? offset : 0), y = 64 + 150*staff;
            draw(x, y, filled && i == 2);
            Object c = box.newInstance(380, x - 14, x + 14, y - 10, y + 10, (float)x, (float)y);
            var e = new ScoreNoteEvent(2, x/(float)W, 7, staff, 2, y/(float)H, false, 0, 0)
                    .withBeamAndStem(i == 2 ? 1 : 0, -1, i == 0 && anchor ? 2 : i == 2 ? 0 : 1);
            group.add(note.newInstance(e, c, 20f));
        }
        var all = new ArrayList<>(group);
        var method = DisplacedChordAlignment.class.getDeclaredMethod("pairedHollowValues", List.class, List.class,
                byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        method.invoke(null, all, group, image, missing ? new byte[image.length] : image.clone(), W, H);
        return (int) all.stream().filter(n -> !group.contains(n)).count();
    }

    @Test public void pairedHollowColumnsEstablishValues() throws Exception {
        assertEquals(3, changed(false, 3, true, false));
    }

    @Test public void preserveIndependentAttacksAndMixedDurations() throws Exception {
        assertEquals(0, changed(true, 0, true, false));
        assertEquals(0, changed(false, 32, true, false));
        assertEquals(0, changed(false, 0, false, false));
        assertEquals(0, changed(false, 0, true, true));
    }
}
