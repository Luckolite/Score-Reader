// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class DoubleHookLeadTest {
    private static ScoreNoteEvent note(float x, int staff, int dots, float lead) {
        return new ScoreNoteEvent(0, x, 4, staff, 2, staff == 0 ? .28f : .72f, false,
                dots, 2 - dots, 2, 0, 1, 0, 0, 30, false, lead);
    }

    private static OmrScoreInterpreter.RestLead read(boolean present, int bands, float attack) {
        return read(present, bands, attack, 0);
    }

    private static OmrScoreInterpreter.RestLead read(boolean present, int bands, float attack, int stem) {
        int width = 500, height = 200;
        byte[] gray = new byte[width * height], labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 235);
        for (int i = 0; i < bands; i++) {
            int mid = 88 - (40 - 16 * i);
            int left = i == 0 ? 29 : 24;
            for (int y = mid - 3; y <= mid + 3; y++)
                for (int x = left; x < left + (i == 2 ? 4 : 9); x++) {
                    gray[y * width + x] = 42;
                    labels[y * width + x] = OmrMeasurePostProcessor.STEM_OR_REST;
                }
        }
        var notes = List.of(note(.06f, 1, 1, 0).withBeamAndStem(1, 1),
                note(.13f, 0, 0, present ? .5f : 0),
                note(.20f, 0, 0, 0), note(.27f, 0, 0, 0), note(attack, 1, 0, 0).withBeamAndStem(stem == 0 ? 2 : 1, 1),
                note(.34f, 0, 0, 0), note(.34f, 1, 0, 0).withBeamAndStem(1, stem));
        return OmrScoreInterpreter.recoverDoubleHookLead(notes,
                present ? List.of(new ScoreRestEvent(0, .06f, .32f, .2f, 0, 2, .5)) : List.of(),
                List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(new SixteenthRestDetector.Staff(24, 88, 16, 0, 2)),
                labels, gray, gray.clone(), width, height);
    }

    @Test public void missingAndMergedHooksAgreeOnRestAndAttack() {
        for (boolean present : new boolean[]{true, false}) {
            var lead = read(present, 3, .27f);
            assertNotNull(lead);
            assertEquals(1, lead.rests().size());
            assertEquals(.25, lead.rests().get(0).durationBeats(), 0);
            assertEquals(.25, lead.notes().get(1).leadingRestBeats(), 0);
        }
    }

    @Test public void lostSecondaryBeamRequiresNewOpposedGroup() {
        assertNull(read(false, 3, .27f, 1));
        var lead = read(false, 3, .27f, -1);
        assertNotNull(lead);
        assertEquals(2, lead.notes().get(4).beamCount());
    }

    @Test public void requireTailAndOppositeStaffAlignment() {
        assertNull(read(true, 2, .27f));
        assertNull(read(false, 3, .34f));
        assertNull(read(false, 0, .27f));
    }
}
