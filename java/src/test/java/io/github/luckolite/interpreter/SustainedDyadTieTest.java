// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class SustainedDyadTieTest {
    private static final int WIDTH = 520, HEIGHT = 300;
    private final byte[] labels = new byte[WIDTH * HEIGHT];
    private final byte[] page = new byte[WIDTH * HEIGHT];

    public SustainedDyadTieTest() {
        Arrays.fill(page, (byte) 255);
        for (int y = 110; y <= 190; y += 20) {
            Arrays.fill(page, y * WIDTH, (y + 1) * WIDTH, (byte) 40);
            Arrays.fill(labels, y * WIDTH, (y + 1) * WIDTH, (byte) 4);
        }
    }

    private void bow(int shoulder, int depth) {
        for (int x = 105; x <= 285; x++) {
            float t = (x - 105) / 180f;
            int y = Math.round(shoulder + 4 * depth * t * (1 - t));
            for (int dy = -1; dy <= 1; dy++) {
                int at = (y + dy) * WIDTH + x;
                page[at] = 0;
                if (labels[at] != 4) labels[at] = 5;
            }
        }
    }

    private static Class<?> nested(String name) {
        return Arrays.stream(OmrScoreInterpreter.class.getDeclaredClasses())
                .filter(c -> c.getSimpleName().equals(name)).findFirst().orElseThrow();
    }

    private static Object note(int bar, int step) throws Exception {
        int x = bar == 0 ? 100 : 300, y = 190 - step * 10;
        var event = new ScoreNoteEvent(bar, bar == 0 ? .7f : .1f, step, 0, 2, y / (float) HEIGHT,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, ScoreNoteEvent.DURATION_HALF);
        var head = nested("Component").getDeclaredConstructors()[0];
        var note = nested("DetectedNote").getDeclaredConstructors()[0];
        head.setAccessible(true);
        note.setAccessible(true);
        return note.newInstance(event, head.newInstance(300, x - 10, x + 10, y - 9, y + 9,
                (float) x, (float) y), 20f);
    }

    private boolean recognized(int upper, byte[] raw) throws Exception {
        var n = nested("DetectedNote");
        var m = TieContinuationAnalysis.class.getDeclaredMethod("lowerSustainedDyadTie",
                byte[].class, byte[].class, byte[].class, int.class, int.class, List.class, n, n, n, n);
        m.setAccessible(true);
        return (boolean) m.invoke(null, labels, page, raw, WIDTH, HEIGHT, List.of(),
                note(0, 4), note(1, 4), note(0, 11), note(1, upper));
    }

    @Test
    public void lowerBowCanClearTwoRules() throws Exception {
        bow(87, -19);
        bow(180, 22);
        assertTrue(recognized(11, page.clone()));
    }

    @Test
    public void staffRulesCannotSupplyAnotherTie() throws Exception {
        bow(87, -19);
        assertFalse(recognized(11, page.clone()));
    }

    @Test
    public void lowerBowMustExistOnOriginalPage() throws Exception {
        bow(87, -19);
        var original = page.clone();
        bow(180, 22);
        assertFalse(recognized(11, original));
    }

    @Test
    public void changingUpperPitchCannotLicenseLowerBow() throws Exception {
        bow(87, -19);
        bow(180, 22);
        assertFalse(recognized(12, page.clone()));
    }

    @Test
    public void missingUpperBowPreservesLowerAttack() throws Exception {
        bow(180, 22);
        assertFalse(recognized(11, page.clone()));
    }
}
