// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;
import org.junit.Test;
import static org.junit.Assert.*;

public class FlatHeaderNaturalOwnershipTest {
    private static final int W = 640, H = 720;

    private int count(boolean secondBridge, boolean sourceBridge, boolean natural) throws Exception {
        return count(secondBridge, sourceBridge, natural, false);
    }

    private int count(boolean secondBridge, boolean sourceBridge, boolean natural,
            boolean interruptedInk) throws Exception {
        return count(secondBridge,sourceBridge,natural,interruptedInk,false);
    }

    private int count(boolean secondBridge, boolean sourceBridge, boolean natural,
            boolean interruptedInk, boolean joined) throws Exception {
        var f = new JoinedSignatureSharpTest();
        for (int x = 100; x <= 102; x++)
            for (int y = 95; y <= 134; y++) f.ink(x, y, 3);
        for (int x = 117; x <= 119; x++)
            for (int y = 116; y <= 155; y++) f.ink(x, y, 3);
        if (natural) {
            for (int x = 124; x <= 126; x++)
                for (int y = 130; y <= 166; y++) f.ink(x, y, 3);
            for (int x = 120; x <= 123; x++) {
                for (int y = 131; y <= 137; y++) f.ink(x, y, 3);
                if (secondBridge) for (int y = 146; y <= 151; y++) f.ink(x, y, 3);
            }
        }
        if (interruptedInk) {
            // Unlabelled ink resembles a longer spine and a detached bowl in
            // the recovery pass. The labelled natural still has both links.
            for (int x = 120; x <= 123; x++)
                for (int y = 111; y <= 146; y++)
                    if (y < 139 || y > 144) f.gray[y * W + x] = 0;
            for (int y = 128; y < 136; y++) f.gray[y * W + 131] = 0;
        }
        if (joined) {
            for (int x=120;x<=123;x++) for (int y=130;y<=151;y++) {
                f.ink(x,y,3);
                if (y>=138 && y<=145) f.gray[y*W+x]=(byte)174;
            }
        }
        byte[] source = f.gray.clone();
        if (!sourceBridge)
            for (int y = 146; y <= 151; y++)
                for (int x = 120; x <= 123; x++) source[y * W + x] = (byte) 255;
        var staff = Class.forName(OmrScoreInterpreter.class.getName() + "$Staff");
        var construct = staff.getDeclaredConstructor(float.class, float.class, float.class);
        construct.setAccessible(true);
        var counter = SignatureCancellationInk.class.getDeclaredMethod("countHeaderFlatSpines",
                byte[].class, byte[].class, int.class, int.class, float.class, float.class,
                staff, boolean.class, boolean.class, byte[].class);
        counter.setAccessible(true);
        return (int) counter.invoke(null, f.labels, f.gray, W, H, 93f, 150f,
                construct.newInstance(100f, 156f, 14f), false, true, source);
    }

    @Test
    public void separateNaturalDoesNotExtendFlatRun() throws Exception {
        assertEquals(1, count(true, true, true));
    }

    @Test
    public void independentFlatStillExtendsFlatRun() throws Exception {
        assertEquals(2, count(false, true, false));
    }

    @Test
    public void oneBridgeDoesNotProveNatural() throws Exception {
        assertEquals(2, count(false, true, true));
    }

    @Test
    public void preparedBridgeNeedsSourceAgreement() throws Exception {
        assertEquals(2, count(true, false, true));
    }

    @Test
    public void recoveredInkCannotOutvoteAnOwnedNatural() throws Exception {
        assertEquals(1, count(true, true, true, true));
        assertEquals(2, count(true, false, true, true));
    }

    @Test public void denseNaturalNeedsIndependentConnectors() throws Exception {
        assertEquals(1,count(true,true,true,false,true));
        assertEquals(2,count(true,false,true,false,true));
    }
}
