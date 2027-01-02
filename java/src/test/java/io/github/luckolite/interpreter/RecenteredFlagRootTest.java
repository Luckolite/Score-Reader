// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

/** Original dark shaft beside a pale traced fringe; no score-derived pixels. */
public class RecenteredFlagRootTest {
    private static final int W = 260, H = 220;
    private final byte[] gray = new byte[W * H], labels = new byte[W * H];

    private void rect(int l, int r, int t, int b, int ink) {
        for (int y = t; y <= b; y++) for (int x = l; x <= r; x++) gray[y * W + x] = (byte) ink;
    }

    private void line(int ax, int ay, int bx, int by) {
        int n = Math.max(Math.abs(bx - ax), Math.abs(by - ay));
        for (int i = 0; i <= n; i++) {
            int x = Math.round(ax + (bx - ax) * i / (float) n),
                    y = Math.round(ay + (by - ay) * i / (float) n);
            rect(x - 1, x + 1, y - 1, y + 1, 35);
        }
    }

    private void setup() {
        Arrays.fill(gray, (byte) 255);
        rect(107, 109, 80, 150, 235);
        rect(110, 110, 80, 150, 35);
        rect(110, 117, 80, 85, 35);
        rect(110, 117, 94, 99, 35);
        line(117, 85, 125, 96);
        line(125, 96, 119, 108);
        line(117, 99, 125, 110);
        line(125, 110, 119, 122);
    }

    private boolean roots(int original, int edge) throws Exception {
        var hc = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = hc.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var sc = Class.forName(OmrScoreInterpreter.class.getName() + "$Staff");
        var st = sc.getDeclaredConstructor(float.class, float.class, float.class);
        st.setAccessible(true);
        var method =
                BeamCountEvidence.class.getDeclaredMethod(
                        "recenteredFlagRoots",
                        byte[].class,
                        byte[].class,
                        int.class,
                        int.class,
                        hc,
                        sc,
                        int.class,
                        int.class,
                        boolean.class,
                        int.class,
                        int.class);
        method.setAccessible(true);
        return (boolean)
                method.invoke(
                        null,
                        gray,
                        labels,
                        W,
                        H,
                        ctor.newInstance(180, 90, edge, 144, 156, 100f, 150f),
                        st.newInstance(70f, 134f, 16f),
                        original,
                        80,
                        true,
                        77,
                        114);
    }

    private boolean direct(int axis, int far) throws Exception {
        var sc = Class.forName(OmrScoreInterpreter.class.getName() + "$Staff");
        var st = sc.getDeclaredConstructor(float.class, float.class, float.class);
        st.setAccessible(true);
        var method =
                OpposedStemTips.class.getDeclaredMethod(
                        "adjacentFlagRoots",
                        byte[].class,
                        byte[].class,
                        int.class,
                        int.class,
                        int.class,
                        int.class,
                        int.class,
                        sc,
                        boolean.class);
        method.setAccessible(true);
        return (boolean)
                method.invoke(
                        null,
                        gray,
                        labels,
                        W,
                        H,
                        axis,
                        77,
                        far,
                        st.newInstance(70f, 134f, 16f),
                        true);
    }

    private boolean fromQuarter(byte[] raw) throws Exception {
        var hc = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = hc.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var sc = Class.forName(OmrScoreInterpreter.class.getName() + "$Staff");
        var st = sc.getDeclaredConstructor(float.class, float.class, float.class);
        st.setAccessible(true);
        var method = OpposedStemTips.class.getDeclaredMethod("displacedSecondDoubleFlag",
                byte[].class, byte[].class, byte[].class, int.class, int.class, hc, sc, boolean.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, labels, gray, raw, W, H,
                ctor.newInstance(600, 90, 130, 137, 157, 110f, 150f),
                st.newInstance(70f, 134f, 16f), true);
    }

    @Test public void upgradingAQuarterNeedsTwoIndependentReturns() throws Exception {
        Arrays.fill(gray, (byte) 255);
        rect(110, 110, 80, 150, 35);
        for (int base : new int[]{83, 96}) {
            rect(110, 112, base - 3, base + 1, 35);
            line(112, base, 122, base + 12);
            line(112, base + 1, 122, base + 13);
            line(122, base + 12, 117, base + 21);
        }
        assertTrue(fromQuarter(gray.clone()));
        assertFalse(fromQuarter(gray));
        byte[] intact = gray.clone();
        rect(111, 125, 93, 109, 255);
        assertFalse(fromQuarter(intact));
        byte[] single = gray.clone();
        System.arraycopy(intact, 0, gray, 0, gray.length);
        assertFalse(fromQuarter(single));
    }

    private boolean centered(byte[] raw) throws Exception {
        var hc = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = hc.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var sc = Class.forName(OmrScoreInterpreter.class.getName() + "$Staff");
        var st = sc.getDeclaredConstructor(float.class, float.class, float.class);
        st.setAccessible(true);
        var method = OpposedStemTips.class.getDeclaredMethod("displacedSecondDoubleFlag",
                byte[].class, byte[].class, byte[].class, int.class, int.class, hc, sc);
        method.setAccessible(true);
        return (boolean) method.invoke(null, labels, gray, raw, W, H,
                ctor.newInstance(600, 90, 130, 137, 157, 110f, 150f),
                st.newInstance(70f, 134f, 16f));
    }

    @Test public void displacedSecondUsesDoubleFlagsFromTheInternalShaft() throws Exception {
        setup();
        assertTrue(centered(gray.clone()));
        var intact = gray.clone();
        rect(111, 120, 93, 101, 255);
        assertFalse(centered(intact));
    }

    @Test
    public void darkShaftProvesShiftedPair() throws Exception {
        setup();
        assertFalse("Prior axis misses both roots", direct(107, 114));
        assertTrue(roots(107, 110));
    }

    @Test
    public void establishedDarkAxisIsNotMoved() throws Exception {
        setup();
        assertFalse(roots(110, 110));
    }

    @Test
    public void noDarkShaftCannotBorrowOuterRoots() throws Exception {
        setup();
        rect(110, 110, 86, 150, 235);
        assertFalse(roots(107, 110));
    }

    @Test
    public void distantShaftCannotBeBorrowed() throws Exception {
        setup();
        assertFalse(roots(103, 110));
    }

    @Test
    public void shaftAwayFromHeadEdgeCannotBeBorrowed() throws Exception {
        setup();
        assertFalse(roots(107, 100));
    }

    @Test
    public void oneFlagCannotProveTwo() throws Exception {
        setup();
        rect(111, 118, 94, 99, 255);
        assertFalse(roots(107, 110));
    }

    @Test
    public void noReturningHookCannotProvePair() throws Exception {
        setup();
        rect(118, 130, 78, 125, 255);
        assertFalse(roots(107, 110));
    }

    @Test
    public void sourceArraysRemainUnchanged() throws Exception {
        setup();
        var g = gray.clone();
        var l = labels.clone();
        roots(107, 110);
        assertArrayEquals(g, gray);
        assertArrayEquals(l, labels);
    }

    @Test
    public void narrowScanClipsSecondFullThicknessRoot() throws Exception {
        Arrays.fill(gray, (byte) 255);
        rect(111, 115, 94, 99, 35);
        rect(111, 115, 107, 112, 35);
        assertFalse(direct(110, 80 + Math.round(16 * 1.85f)));
        assertTrue(direct(110, 80 + Math.round(16 * 2.1f)));
    }

    @Test
    public void extendedWindowDoesNotPromoteThinSecondRoot() throws Exception {
        Arrays.fill(gray, (byte) 255);
        rect(111, 115, 94, 99, 35);
        rect(111, 115, 110, 112, 35);
        assertFalse(direct(110, 80 + Math.round(16 * 2.1f)));
    }

    private boolean followingSharp(byte[] raw, boolean hasOwner) throws Exception {
        var type = OmrScoreInterpreter.class;
        var component = Class.forName(type.getName() + "$Component");
        var part = component.getDeclaredConstructors()[0];
        part.setAccessible(true);
        var candidate = Class.forName(type.getName() + "$AccidentalCandidate");
        var sign = candidate.getDeclaredConstructor(component, byte.class);
        sign.setAccessible(true);
        var staff = Class.forName(type.getName() + "$Staff");
        var frame = staff.getDeclaredConstructor(float.class, float.class, float.class);
        frame.setAccessible(true);
        var method = BeamCountEvidence.class.getDeclaredMethod("detachedFollowingSharp", byte[].class, byte[].class, byte[].class,
                int.class, int.class, component, staff, java.util.List.class, java.util.List.class);
        method.setAccessible(true);
        var chord = part.newInstance(480, 91, 129, 136, 158, 110f, 150f);
        var glyph = part.newInstance(275, 120, 136, 92, 136, 128f, 114f);
        var owner = part.newInstance(240, 147, 165, 106, 122, 156f, 114f);
        return (boolean) method.invoke(null, labels, gray, raw, W, H, chord, frame.newInstance(70f, 134f, 16f),
                java.util.List.of(sign.newInstance(glyph, OmrMeasurePostProcessor.CLEF_OR_KEY)),
                hasOwner ? java.util.List.of(chord, owner) : java.util.List.of(chord));
    }

    @Test public void aDetachedSharpNeedsAnOwnerAndBareShaftOnBothImages() throws Exception {
        Arrays.fill(gray, (byte) 255);
        rect(110, 111, 87, 150, 25);
        for (int y = 92; y <= 136; y++)
            for (int x = 120; x <= 136; x++) {
                int row = y + (x - 128) / 3;
                if ((x >= 123 && x <= 124) || (x >= 131 && x <= 132)
                        || Math.abs(row - 106) <= 2 || Math.abs(row - 122) <= 2) {
                    gray[y * W + x] = 20;
                    labels[y * W + x] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                }
            }
        byte[] bare = gray.clone();
        assertTrue(followingSharp(bare, true));
        assertFalse(followingSharp(bare, false));
        rect(110, 119, 89, 93, 20);
        rect(110, 119, 100, 104, 20);
        assertFalse(followingSharp(bare, true));
        byte[] flags = gray.clone();
        System.arraycopy(bare, 0, gray, 0, gray.length);
        assertFalse(followingSharp(flags, true));
        rect(98, 110, 89, 93, 20);
        assertFalse(followingSharp(gray.clone(), true));
        System.arraycopy(bare, 0, gray, 0, gray.length);
        Arrays.fill(labels, (byte) 0);
        assertFalse(followingSharp(bare, true));
    }
}
