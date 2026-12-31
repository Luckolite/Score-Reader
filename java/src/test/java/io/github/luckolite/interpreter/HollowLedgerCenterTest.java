// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original hollow/filled ellipses and ledger, no score-derived pixels. */
public class HollowLedgerCenterTest {
    final int W = 160, H = 160;
    byte[] gray = new byte[W * H];

    void page(int center, boolean hollow) {
        Arrays.fill(gray, (byte) 245);
        for (int y = center - 10; y <= center + 10; y++)
            for (int x = 67; x <= 93; x++) {
                double d = (x - 80) * (x - 80) / 169. + (y - center) * (y - center) / 100.;
                if (d <= 1) gray[y * W + x] = (byte) (hollow && d < .5 ? 245 : 20);
            }
        for (int x = 58; x <= 102; x++) gray[80 * W + x] = 20;
    }

    boolean check() {
        return HollowLedgerCenter.straddles(gray, W, H, 80, 80, 20);
    }

    @Test
    public void hollowOvalHasEnclosedPocketsOnBothSides() {
        page(80, true);
        assertTrue(check());
    }

    @Test
    public void upperSpaceOvalHasNoPocketBelowLedger() {
        page(70, true);
        assertFalse(check());
    }

    @Test
    public void lowerSpaceOvalHasNoPocketAboveLedger() {
        page(90, true);
        assertFalse(check());
    }

    @Test
    public void filledOvalIsNotShiftedToLine() {
        page(80, false);
        assertFalse(check());
    }

    @Test
    public void openOutsidePaperCannotCountAsPocket() {
        Arrays.fill(gray, (byte) 245);
        for (int x = 58; x <= 102; x++) gray[80 * W + x] = 20;
        assertFalse(check());
    }

    @Test
    public void malformedImageIsRejected() {
        assertFalse(HollowLedgerCenter.straddles(new byte[1], W, H, 80, 80, 20));
    }

    @Test
    public void marginInputIsSafe() {
        assertFalse(HollowLedgerCenter.straddles(gray, W, H, 2, 2, 20));
    }

    @Test
    public void imageIsUnchanged() {
        page(80, true);
        var before = gray.clone();
        check();
        assertArrayEquals(before, gray);
    }

    int decodedPitch() throws Exception {
        for (int y : new int[] {100, 120}) for (int x = 58; x <= 102; x++) gray[y * W + x] = 20;
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor =
                component.getDeclaredConstructor(
                        int.class,
                        int.class,
                        int.class,
                        int.class,
                        int.class,
                        float.class,
                        float.class);
        constructor.setAccessible(true);
        Object upperHalf = constructor.newInstance(150, 70, 90, 70, 81, 80f, 74f);
        var method =
                OmrScoreInterpreter.class.getDeclaredMethod(
                        "printedPitchStep",
                        byte[].class,
                        int.class,
                        int.class,
                        component,
                        float.class,
                        float.class);
        method.setAccessible(true);
        return (int) method.invoke(null, gray, W, H, upperHalf, 220f, 20f);
    }

    @Test
    public void decoderCorrectsUpperHalfMaskUsingActualHollowLedger() throws Exception {
        page(80, true);
        assertEquals(14, decodedPitch());
    }

    @Test
    public void decoderCannotPullNeighboringHollowSpaceOntoLedger() throws Exception {
        page(70, true);
        assertEquals(15, decodedPitch());
    }

    private int boundaryPitch(byte[] raw) throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var create = type.getDeclaredConstructors()[0];
        create.setAccessible(true);
        var head = create.newInstance(550, 65, 95, 65, 95, 80f, 80f);
        var pitch = OmrScoreInterpreter.class.getDeclaredMethod("printedPitchStep",
                byte[].class, byte[].class, int.class, int.class, type, float.class, float.class);
        pitch.setAccessible(true);
        return (int) pitch.invoke(null, gray, raw, W, H, head, 185.5f, 20f);
    }

    @Test public void expandedHollowMaskOnUpperLedger() throws Exception {
        page(80, true);
        assertEquals(11, boundaryPitch(gray.clone()));
        Arrays.fill(gray, 105*W, 106*W, (byte) 20);
        assertEquals(10, boundaryPitch(gray.clone()));
        byte[] missing = gray.clone();
        Arrays.fill(missing, (byte) 255);
        assertEquals(11, boundaryPitch(missing));
    }

    @Test public void spaceAndUnboundedRuleStayUnchanged() throws Exception {
        page(70, true);
        Arrays.fill(gray, 105*W, 106*W, (byte) 20);
        assertEquals(11, boundaryPitch(gray.clone()));
        page(80, true);
        Arrays.fill(gray, 105*W, 106*W, (byte) 20);
        Arrays.fill(gray, 80*W, 81*W, (byte) 20);
        assertEquals(11, boundaryPitch(gray.clone()));
    }

    @Test public void shadedPocketsMustBothCloseAroundTheCrossing() {
        byte[] ink = new byte[120 * 120];
        Arrays.fill(ink, (byte) 230);
        for (int y = -10; y <= 10; y++)
            for (int x = -14; x <= 14; x++)
                if (x*x + 2*y*y <= 196) ink[(60+y)*120 + 60+x] = 30;
        for (int side : new int[] {1, -1}) {
            for (int y = 3; y <= 6; y++)
                for (int x = 2; x <= 6; x++) ink[(60-y*side)*120+60+x*side] = 105;
            assertEquals(side == -1, HollowLedgerCenter.slopedCounter(ink, 120, 120, 60, 60, 20));
        }
        assertFalse(HollowLedgerCenter.slopedCounter(ink, 120, 120, 5, 60, 20));
        for (int y = 54; y <= 57; y++) Arrays.fill(ink, y*120+62, y*120+80, (byte) 230);
        assertFalse(HollowLedgerCenter.slopedCounter(ink, 120, 120, 60, 60, 20));
    }
}
