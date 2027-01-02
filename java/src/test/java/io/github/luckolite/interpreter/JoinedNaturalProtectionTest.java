// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Synthetic natural and nearby rule fragments, not copied notation pixels. */
public class JoinedNaturalProtectionTest {
    private boolean protectedNatural(boolean complete, boolean contained, int unionArea, byte label)
            throws Exception {
        var f = new OverlappingAccidentalBoxesTest();
        f.natural(60, 30);
        if (!complete)
            for (int y = 59; y <= 62; y++) for (int x = 63; x < 70; x++) f.labels[y * f.W + x] = 0;
        Object original = f.original();
        var cc =
                Class.forName(OmrScoreInterpreter.class.getName() + "$Component")
                        .getDeclaredConstructors()[0];
        cc.setAccessible(true);
        Object union = cc.newInstance(unionArea, contained ? 58 : 65, 78, 29, 75, 66f, 51f);
        var ac = original.getClass().getDeclaredConstructors()[0];
        ac.setAccessible(true);
        Object candidate = ac.newInstance(union, label);
        var m =
                AccidentalOwnership.class.getDeclaredMethod(
                        "containsCompleteNatural",
                        byte[].class,
                        int.class,
                        int.class,
                        original.getClass(),
                        List.class,
                        float.class);
        m.setAccessible(true);
        return (boolean) m.invoke(null, f.labels, f.W, f.H, candidate, List.of(original), 18f);
    }

    @Test
    public void completeNaturalSurvivesSmallMixedLabelUnion() throws Exception {
        assertTrue(protectedNatural(true, true, 400, (byte) 0));
    }

    @Test
    public void partialNaturalCannotVetoRecoveredFlat() throws Exception {
        assertFalse(protectedNatural(false, true, 400, (byte) 0));
    }

    @Test
    public void NeighboringNaturalOutsideUnionCannotVetoFlat() throws Exception {
        assertFalse(protectedNatural(true, false, 400, (byte) 0));
    }

    @Test
    public void smallNaturalInsideLargeCompositeIsNotSufficient() throws Exception {
        assertFalse(protectedNatural(true, true, 1000, (byte) 0));
    }

    @Test
    public void actualSemanticFlatIsNotARepairedUnion() throws Exception {
        assertFalse(protectedNatural(true, true, 400, (byte) 3));
    }

    private boolean printedProtection(boolean sourceNatural) throws Exception {
        var f = new OverlappingAccidentalBoxesTest();
        f.natural(60, 30);
        Object original = f.original();
        byte[] gray = new byte[f.labels.length];
        for (int i = 0; i < gray.length; i++) gray[i] = f.labels[i] == 0 ? (byte) 255 : 0;
        if (!sourceNatural)
            for (int y = 59; y <= 62; y++)
                for (int x = 63; x < 70; x++) gray[y * f.W + x] = (byte) 255;
        var cc =
                Class.forName(OmrScoreInterpreter.class.getName() + "$Component")
                        .getDeclaredConstructors()[0];
        cc.setAccessible(true);
        Object union = cc.newInstance(400, 58, 78, 29, 75, 66f, 51f);
        Object head = cc.newInstance(180, 85, 105, 44, 60, 95f, 52f);
        var ac = original.getClass().getDeclaredConstructors()[0];
        ac.setAccessible(true);
        Object candidate = ac.newInstance(union, (byte) 0);
        var m =
                AccidentalOwnership.class.getDeclaredMethod(
                        "containsPrintedNatural",
                        byte[].class,
                        int.class,
                        int.class,
                        original.getClass(),
                        List.class,
                        List.class,
                        float.class);
        m.setAccessible(true);
        return (boolean)
                m.invoke(null, gray, f.W, f.H, candidate, List.of(original), List.of(head), 18f);
    }

    @Test
    public void printedNaturalProtectsItsUnionIndependentlyOfMask() throws Exception {
        assertTrue(printedProtection(true));
    }

    @Test
    public void missingPrintedConnectorCannotProtectAUnion() throws Exception {
        assertFalse(printedProtection(false));
    }

    @Test
    public void aStaffExtensionMustNotGiveTheNextAttackTheSameNatural() throws Exception {
        var f = new OverlappingAccidentalBoxesTest();
        f.natural(60, 30);
        Object sign = f.original();
        int w = f.W, h = f.H;
        byte[] ink = new byte[w*h];
        for (int i = 0; i < ink.length; i++) ink[i] = (byte)(f.labels[i] == 0 ? 250 : 12);
        Class<?> type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var box = type.getDeclaredConstructors()[0];
        box.setAccessible(true);
        var joined = box.newInstance(270, 60, 82, 30, 73, 67f, 52f);
        var earlier = box.newInstance(220, 76, 94, 44, 60, 85f, 52f);
        var later = box.newInstance(220, 104, 122, 36, 52, 113f, 44f);
        var close = box.newInstance(220, 92, 110, 36, 52, 101f, 44f);
        var method = AccidentalOwnership.class.getDeclaredMethod("previousHeadOwnsJoinedNatural",
                byte[].class, byte[].class, int.class, int.class, List.class,
                List.class, type, type, float.class);
        method.setAccessible(true);
        var heads = List.of(earlier, later);
        assertEquals(true, method.invoke(null, f.labels, ink, w, h, List.of(sign), heads, later, joined, 15f));
        assertEquals(false, method.invoke(null, f.labels, ink, w, h, List.of(sign), List.of(later), later, joined, 15f));
        assertEquals(false, method.invoke(null, f.labels, ink, w, h, List.of(sign), List.of(earlier, close), close, joined, 15f));
        java.util.Arrays.fill(ink, (byte)250);
        assertEquals(false, method.invoke(null, f.labels, ink, w, h, List.of(sign), heads, later, joined, 15f));
    }
}
