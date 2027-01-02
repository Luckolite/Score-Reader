// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original paired flat bowls drawn from rectangles, never score pixels. */
public class DoubleFlatGlyphTest {
    final byte[] labels = new byte[180 * 140];

    void rect(int l, int r, int t, int b) {
        for (int y = t; y <= b; y++) for (int x = l; x <= r; x++) labels[y * 180 + x] = 3;
    }

    void flat(int x, int y) {
        rect(x, x + 2, y, y + 43);
        rect(x + 2, x + 10, y + 24, y + 27);
        rect(x + 9, x + 12, y + 26, y + 35);
        rect(x + 5, x + 10, y + 35, y + 39);
        rect(x + 2, x + 6, y + 39, y + 42);
    }

    Object make(String name, Object... args) throws Exception {
        var c =
                Class.forName(OmrScoreInterpreter.class.getName() + "$" + name)
                        .getDeclaredConstructors()[0];
        c.setAccessible(true);
        return c.newInstance(args);
    }

    Object candidate() throws Exception {
        int l = 180, r = -1, t = 140, b = -1, n = 0;
        long sx = 0, sy = 0;
        for (int y = 0; y < 140; y++)
            for (int x = 0; x < 180; x++)
                if (labels[y * 180 + x] == 3) {
                    l = Math.min(l, x);
                    r = Math.max(r, x);
                    t = Math.min(t, y);
                    b = Math.max(b, y);
                    n++;
                    sx += x;
                    sy += y;
                }
        return make(
                "AccidentalCandidate",
                make("Component", n, l, r, t, b, sx / (float) n, sy / (float) n),
                (byte) 3);
    }

    float center() throws Exception {
        Object c = candidate();
        var m =
                AccidentalPitchCenters.class.getDeclaredMethod(
                        "doubleFlatPitchCenter",
                        byte[].class,
                        int.class,
                        int.class,
                        c.getClass(),
                        float.class);
        m.setAccessible(true);
        return (float) m.invoke(null, labels, 180, 140, c, 20f);
    }

    @Test
    public void staffRuleOnFlatBowlCannotSupplyASecondSpine() throws Exception {
        flat(40, 30);
        byte[] ink = new byte[labels.length];
        for (int i = 0; i < ink.length; i++) ink[i] = (byte) (labels[i] == 3 ? 0 : 255);
        for (int y = 70; y <= 73; y++) Arrays.fill(ink, y * 180 + 20, y * 180 + 105, (byte) 22);
        Object sign = make("Component", 215, 40, 52, 30, 73, 44f, 54f);
        Object head = make("Component", 310, 55, 75, 52, 70, 65f, 61f);
        var m = AccidentalOwnership.class.getDeclaredMethod("isolatedFlatBowl",
                byte[].class, byte[].class, byte[].class, int.class, int.class,
                sign.getClass(), head.getClass(), float.class);
        m.setAccessible(true);
        byte[] raw = ink.clone();
        assertTrue((boolean) m.invoke(null, labels, ink, raw, 180, 140, sign, head, 18f));
        for (int y = 54; y <= 73; y++) Arrays.fill(raw, y * 180 + 43, y * 180 + 53, (byte) 255);
        assertFalse((boolean) m.invoke(null, labels, ink, raw, 180, 140, sign, head, 18f));
        assertFalse((boolean) m.invoke(null, labels, raw, ink, 180, 140, sign, head, 18f));
    }

    @Test
    public void pairedBowlsProveDoubleFlat() throws Exception {
        flat(30, 30);
        flat(46, 30);
        assertTrue(Float.isFinite(center()));
    }

    @Test
    public void singleFlatCannotBecomeDoubleFlat() throws Exception {
        flat(30, 30);
        assertFalse(Float.isFinite(center()));
    }

    @Test
    public void staggeredFlatsBelongToDifferentPitches() throws Exception {
        flat(30, 30);
        flat(46, 40);
        assertFalse(Float.isFinite(center()));
    }

    @Test
    public void twoTallSpinesWithoutBowlsAreNotDoubleFlat() throws Exception {
        rect(30, 32, 30, 73);
        rect(46, 48, 30, 73);
        assertFalse(Float.isFinite(center()));
    }

    @Test
    public void sharpCrossbarsAreNotTwoFlatBowls() throws Exception {
        rect(30, 32, 30, 73);
        rect(46, 48, 30, 73);
        rect(27, 52, 41, 44);
        rect(27, 52, 58, 61);
        assertFalse(Float.isFinite(center()));
    }

    @Test
    public void offsetNaturalSpinesAreNotTwoFlatBowls() throws Exception {
        rect(30, 32, 30, 64);
        rect(44, 46, 42, 76);
        rect(30, 46, 42, 45);
        rect(30, 46, 61, 64);
        assertFalse(Float.isFinite(center()));
    }

    @Test
    public void eventRetainsTwoSemitoneLowering() {
        var e = new ScoreNoteEvent(0, .4f, 3, 0, 1, .5f, false, 0, 0, -2, 1);
        assertEquals(-2, e.writtenAccidental());
        assertEquals(-2, ScoreNoteEvent.accidentalSemitones(e.writtenAccidental()));
    }

    @Test
    public void invalidLowerAccidentalStillFallsBack() {
        var e = new ScoreNoteEvent(0, .4f, 3, 0, 1, .5f, false, 0, 0, -3, 1);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, e.writtenAccidental());
    }

    @Test
    public void nearbyShaftCannotReplaceAnIndependentlyPrintedFlat() throws Exception {
        flat(40, 30);
        rect(56, 58, 39, 92);
        byte[] ink = new byte[labels.length];
        for (int i = 0; i < ink.length; i++) ink[i] = (byte) (labels[i] == 3 ? 0 : 255);
        Object sign = make("Component", 215, 40, 52, 30, 73, 44f, 54f);
        Object head = make("Component", 310, 56, 76, 52, 70, 66f, 61f);
        var m = AccidentalOwnership.class.getDeclaredMethod("pairedFlatBeforeSharp",
                byte[].class, byte[].class, int.class, int.class, sign.getClass(), head.getClass(), float.class);
        m.setAccessible(true);
        assertTrue((boolean) m.invoke(null, ink, ink.clone(), 180, 140, sign, head, 20f));
        byte[] broken = ink.clone();
        for (int y = 54; y <= 73; y++) Arrays.fill(broken, y * 180 + 43, y * 180 + 53, (byte) 255);
        assertFalse((boolean) m.invoke(null, broken, ink, 180, 140, sign, head, 20f));
        assertFalse((boolean) m.invoke(null, ink, broken, 180, 140, sign, head, 20f));
    }

    @Test
    public void mergedAndSplitMasksNeedTwoIndependentPrintedBowls() throws Exception {
        flat(40, 30);
        flat(56, 30);
        byte[] ink = new byte[labels.length];
        for (int i = 0; i < ink.length; i++) ink[i] = (byte) (labels[i] == 3 ? 0 : 255);
        Object fused = make("Component", 400, 40, 68, 30, 73, 54f, 54f);
        Object left = make("Component", 130, 40, 52, 30, 61, 45f, 47f);
        Object right = make("Component", 205, 56, 68, 30, 73, 61f, 54f);
        Object head = make("Component", 280, 72, 92, 52, 70, 82f, 61f);
        var m = DoubleSharpEvidence.class.getDeclaredMethod("pairedPrintedDoubleFlat",
                byte[].class, byte[].class, int.class, int.class, List.class,
                head.getClass(), List.class, float.class, Object.class);
        m.setAccessible(true);
        for (var component : List.of(fused, left)) {
            Object choice = component == fused ? null : right;
            assertSame(component == fused ? fused : right, m.invoke(null, ink, ink.clone(), 180, 140,
                    List.of(component), head, List.of(head), 18f, choice));
            for (int x : new int[] {40, 56}) {
                byte[] cut = ink.clone();
                for (int y = 54; y <= 73; y++) Arrays.fill(cut, y * 180 + x + 3, y * 180 + x + 13, (byte) 255);
                assertNull(m.invoke(null, ink, cut, 180, 140, List.of(component), head, List.of(head), 18f, choice));
                assertNull(m.invoke(null, cut, ink, 180, 140, List.of(component), head, List.of(head), 18f, choice));
            }
        }
    }
}
