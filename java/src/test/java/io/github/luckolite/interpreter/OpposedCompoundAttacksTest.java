// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class OpposedCompoundAttacksTest {
    private static final int WIDTH = 420;
    private static final int HEIGHT = 420;
    private static final int[] ATTACK_X = {70, 158, 248, 344};
    private static final int UPPER_Y = 98;
    private static final int LOWER_Y = 126;
    private static final List<PlayingTechniqueDetector.Staff> ROWS = List.of(
            new PlayingTechniqueDetector.Staff(84, 132, 12, 0, 3),
            new PlayingTechniqueDetector.Staff(193, 241, 12, 1, 3),
            new PlayingTechniqueDetector.Staff(296, 344, 12, 2, 3));

    private static ScorePageInterpretation score(int numerator, int denominator) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x : ATTACK_X) {
            notes.add(note(x, UPPER_Y, 6));
            notes.add(note(x + 2, LOWER_Y, 1));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .45f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, numerator, denominator)));
    }

    private static ScoreNoteEvent note(int x, int y, int step) {
        return new ScoreNoteEvent(0, x / (float) WIDTH, step, 0, 3, y / (float) HEIGHT, false)
                .withBeamAndStem(1, 0, 0);
    }

    private static byte[] ink(boolean lowerFlags) {
        byte[] image = new byte[WIDTH * HEIGHT];
        Arrays.fill(image, (byte) 255);
        for (int col = 0; col < ATTACK_X.length; col++) {
            boolean flagged = col == 0 || col == 3;
            drawAttack(image, ATTACK_X[col], UPPER_Y, -1, flagged);
            drawAttack(image, ATTACK_X[col] + 2, LOWER_Y, 1, flagged && lowerFlags);
        }
        return image;
    }

    private static void drawAttack(byte[] image, int x, int y, int direction, boolean flagged) {
        int stem = x + 5;
        for (int depth = 0; depth <= 27; depth++) image[(y + direction * depth) * WIDTH + stem] = 0;
        if (!flagged) return;
        for (int offset = 0; offset <= 17; offset++) {
            int flagY = y + direction * (27 - (int) Math.round(.75 * offset));
            image[flagY * WIDTH + stem + offset] = 0;
        }
    }

    @Test public void placesEachVoiceFromItsIndependentlyObservedFlags() {
        var changed = OpposedCompoundAttacks.apply(score(6, 8), null, ink(true), ink(true), WIDTH, HEIGHT, ROWS);
        var placements = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        OpposedCompoundAttacks.place(changed, placements);
        double[] beats = {0, .5, 1.5, 2.5};
        double[] durations = {.5, 1, 1, .5};
        assertEquals(8, placements.size());
        for (int col = 0; col < ATTACK_X.length; col++) {
            var upper = changed.notes().get(col * 2);
            var lower = changed.notes().get(col * 2 + 1);
            var expected = new GrandStaffPulseClock.Placement(beats[col], durations[col], 3, true);
            assertEquals(1, upper.stemDirection());
            assertEquals(-1, lower.stemDirection());
            assertEquals(expected, placements.get(upper));
            assertEquals(expected, placements.get(lower));
        }
    }

    @Test public void rejectsMissingLowerFlagsInOnePlaneAndContraryMeter() {
        var compound = score(6, 8);
        assertSame(compound, OpposedCompoundAttacks.apply(compound, null, ink(true), ink(false), WIDTH, HEIGHT, ROWS));
        var simple = score(3, 4);
        assertSame(simple, OpposedCompoundAttacks.apply(simple, null, ink(true), ink(true), WIDTH, HEIGHT, ROWS));
    }
}
