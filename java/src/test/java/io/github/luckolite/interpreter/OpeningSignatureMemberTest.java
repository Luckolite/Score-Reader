// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class OpeningSignatureMemberTest {
    private static boolean member(int fifths, int kind, int dx, int dy, boolean middle) throws Exception {
        Class<?> root = OmrScoreInterpreter.class;
        Class<?> component = Class.forName(root.getName() + "$Component");
        Class<?> staff = Class.forName(root.getName() + "$Staff");
        Class<?> candidate = Class.forName(root.getName() + "$AccidentalCandidate");
        var glyph = component.getDeclaredConstructor(int.class, int.class, int.class, int.class,
                int.class, float.class, float.class);
        var sign = candidate.getDeclaredConstructor(component, byte.class);
        var frame = staff.getDeclaredConstructor(float.class, float.class, float.class);
        var method = ClefFrameEvidence.class.getDeclaredMethod("openingSignatureMember", component, staff, float.class,
                int.class, List.class, int.class, int.class, List.class, int.class, List.class);
        for (var object : List.of(glyph, sign, frame, method)) object.setAccessible(true);
        var mark = glyph.newInstance(210, 75, 85, 60, 100, 80f, 80f);
        var other = glyph.newInstance(210, 75 + dx, 85 + dx, 60 + dy, 100 + dy, 80f + dx, 80f + dy);
        var bar = new MeasureRegion(.5f, .95f, .1f, .9f);
        var bars = middle ? List.of(new MeasureRegion(.05f, .49f, .1f, .9f), bar) : List.of(bar);
        return (Boolean) method.invoke(null, mark, frame.newInstance(48f, 112f, 16f), 16f,
                bars.size() - 1, bars, 240, 160, List.of(new ScoreKeyChange(0, fifths)), kind,
                List.of(sign.newInstance(other, OmrMeasurePostProcessor.CLEF_OR_KEY)));
    }

    @Test public void descendingSharpAndFlatPairs() throws Exception {
        assertTrue(member(2, 1, -16, -24, false));
        assertTrue(member(-3, -1, 13, 32, false));
    }

    @Test public void keyMustSupportBothSigns() throws Exception {
        assertFalse(member(1, 1, -16, -24, false));
        assertFalse(member(3, -1, 13, 32, false));
    }

    @Test public void keepChordInsideSystem() throws Exception {
        assertFalse(member(-3, -1, 13, 32, true));
    }

    @Test public void rejectUnrelatedShapes() throws Exception {
        assertFalse(member(-3, -1, 13, 16, false));
        assertFalse(member(2, 1, -34, -24, false));
    }

    @Test public void acceptReverseOrderAcrossOctave() throws Exception {
        assertTrue(member(-2, -1, 15, -24, false));
        assertTrue(member(3, 1, 16, -32, false));
    }

    @Test public void isolatedFlatRequiresTheClefAndMatchingKey() throws Exception {
        Class<?> root = OmrScoreInterpreter.class;
        Class<?> component = Class.forName(root.getName() + "$Component");
        Class<?> staff = Class.forName(root.getName() + "$Staff");
        var glyph = component.getDeclaredConstructor(int.class, int.class, int.class, int.class,
                int.class, float.class, float.class);
        var frame = staff.getDeclaredConstructor(float.class, float.class, float.class);
        var method = ClefFrameEvidence.class.getDeclaredMethod("firstFlatAfterClef", component, staff, float.class,
                int.class, List.class, int.class, List.class, List.class);
        for (var object : List.of(glyph, frame, method)) object.setAccessible(true);
        var clef = glyph.newInstance(460, 20, 68, 18, 140, 44f, 80f);
        var sign = glyph.newInstance(170, 75, 90, 54, 92, 82f, 74f);
        var bar = new MeasureRegion(.5f, .95f, .1f, .9f);
        var line = frame.newInstance(48f, 112f, 16f);
        var key = List.of(new ScoreKeyChange(0, -1));
        assertTrue((Boolean) method.invoke(null, sign, line, 16f, 0, List.of(bar), 160, key, List.of(clef)));
        assertFalse((Boolean) method.invoke(null, sign, line, 16f, 0, List.of(bar), 160, key, List.of()));
        assertFalse((Boolean) method.invoke(null, sign, line, 16f, 0, List.of(bar), 160, List.of(), List.of(clef)));
    }
}
