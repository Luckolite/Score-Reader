// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public final class SplitFlatPoleTest {
    private static Constructor<?> constructor(String name) throws Exception {
        var ctor = Class.forName(OmrScoreInterpreter.class.getName() + "$" + name)
                .getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        return ctor;
    }

    private OmrScoreInterpreter.WrittenAccidentalChoice probe(
            boolean reversed, boolean lineage, boolean rule, boolean broken, boolean otherPole)
            throws Exception {
        return probe(reversed, lineage, rule, broken, otherPole, false, 7);
    }

    private OmrScoreInterpreter.WrittenAccidentalChoice probe(
            boolean reversed, boolean lineage, boolean rule, boolean broken, boolean otherPole,
            boolean singleLabel, int rail) throws Exception {
        int top = 15, thick = 3, right = 9, end = 23;
        int width = 96, height = 84;
        byte[] labels = new byte[width * height], ink = new byte[width * height];
        Arrays.fill(ink, (byte) 255);
        for (int y = 0; y <= 36; y++) {
            for (int x = 0; x <= 15; x++) {
                int p = (y + 20) * width + x + 22;
                boolean shaft = x >= y / 14 && x <= 3 + y / 14 + (y >= top && y <= top + 4 ? 1 : 0);
                boolean bar = y >= rail && y <= rail + 2;
                boolean bowl = y >= top && y < top + thick && x >= 4 && x <= 14
                        || y >= top - 1 && y <= end && x >= right
                        || y > end && x >= right + end - y - 1 && x <= 17 + end - y;
                if (bar && rule) labels[p] = 4;
                if (shaft || bowl) labels[p] = (byte) (y < 9 && !singleLabel ? 5 : 3);
                if (singleLabel && y == 8) labels[p] = 4;
                if (shaft || bowl || bar || otherPole && y < 7 && x == 12) ink[p] = 0;
                if (broken && y == 3) ink[p] = (byte) 255;
            }
        }
        int count = 0, area = 0;
        for (int i = 0; i < labels.length; i++) {
            byte value = labels[i];
            if (value == 3 && i / width >= 29) count++;
            if (value == 3 || value == 5) area++;
        }
        var component = constructor("Component");
        Object part = component.newInstance(count, 22, 37, 29, 56, 28f, 44f);
        Object whole = component.newInstance(area, 22, 37, 20, 56, 27f, 40f);
        Object target = component.newInstance(172, 44, 62, 37, 51, 53f, 44f);
        var candidate = constructor("AccidentalCandidate");
        var clip = candidate.newInstance(part, (byte) 3);
        var full = candidate.newInstance(whole, (byte) (singleLabel ? 3 : 0));
        var copy = candidate.newInstance(part, (byte) 3);
        var source = new IdentityHashMap<Object, List<Object>>();
        if (lineage) source.put(whole, List.of(part));
        var method = Arrays.stream(OmrScoreInterpreter.class.getDeclaredMethods())
                .filter(m -> m.getName().equals("chooseWrittenAccidental") && m.getParameterCount() == 10)
                .findFirst().orElseThrow();
        method.setAccessible(true);
        return (OmrScoreInterpreter.WrittenAccidentalChoice) method.invoke(null,
                labels, width, height, reversed ? List.of(full, clip, copy) : List.of(clip, copy, full),
                target, 14f, List.of(target), ink, source, ink.clone());
    }

    @Test public void onlyTheFullPoleResolvesTheBowl() throws Exception {
        for (boolean reversed : new boolean[]{true, false}) {
            var choice = probe(reversed, true, true, false, false);
            assertEquals(ScoreNoteEvent.ACCIDENTAL_FLAT, choice.accidental());
            assertFalse(choice.ambiguous());
        }
    }

    @Test public void rejectUnrelatedOrContradictedInk() throws Exception {
        assertTrue(probe(false, false, true, false, false).ambiguous());
        assertTrue(probe(false, true, false, false, false).ambiguous());
        assertTrue(probe(false, true, true, true, false).ambiguous());
        assertTrue(probe(false, true, true, false, true).ambiguous());
    }

    @Test public void aStaffLineCanCutOneLabelOrFallJustInsideTheBowl() throws Exception {
        for (boolean singleLabel : new boolean[]{false, true}) {
            var choice = probe(false, true, true, false, false, singleLabel, 11);
            assertEquals(ScoreNoteEvent.ACCIDENTAL_FLAT, choice.accidental());
            assertFalse(choice.ambiguous());
            assertTrue(probe(false, true, true, false, false, singleLabel, 15).ambiguous());
        }
    }
}
