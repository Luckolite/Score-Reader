// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class InterstaffHeadProofTest {
    private static final int W = 210, H = 360;
    private static final Class<?> HEAD = Arrays.stream(OmrScoreInterpreter.class.getDeclaredClasses())
            .filter(c -> c.getSimpleName().equals("Component")).findFirst().orElseThrow();

    private static Object head(int left, int right, int top, int bottom) throws Exception {
        var ctor = HEAD.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        return ctor.newInstance((right-left+1)*(bottom-top+1), left, right, top, bottom,
                (left+right)*.5f, (top+bottom)*.5f);
    }

    private static byte[] page() {
        byte[] ink = new byte[W*H];
        Arrays.fill(ink, (byte) 255);
        return ink;
    }

    private static void rule(byte[] ink, int y, int radius) {
        Arrays.fill(ink, y*W+100-radius, y*W+101+radius, (byte) 20);
    }

    @Test public void adjacentLanesNeedUnopposedLedgersAcrossBothRasters() throws Exception {
        var upper = new OmrScoreInterpreter.Staff(30, 110, 20);
        var lower = new OmrScoreInterpreter.Staff(250, 330, 20);
        upper.index = 1;
        lower.index = 2;
        upper.count = lower.count = 3;
        var probe = OmrScoreInterpreter.class.getDeclaredMethod("supportedDistantOwner",
                byte[].class, byte[].class, byte[].class, int.class, int.class, HEAD, upper.getClass(), lower.getClass());
        probe.setAccessible(true);
        byte[] ink = page();
        for (int y : new int[]{30,50,70,90,110,250,270,290,310,330}) rule(ink, y, 80);
        for (int y : new int[]{130,150,170}) rule(ink, y, 21);
        byte[] original = ink.clone();
        Object[] args = {new byte[ink.length], ink, original, W, H, head(87,113,177,197), upper, lower};
        assertEquals(true, probe.invoke(null, args));
        lower.count = 4;
        assertEquals(false, probe.invoke(null, args));
        upper.count = lower.count;
        lower.index = 3;
        assertEquals(false, probe.invoke(null, args));
        lower.index = 2;
        rule(original, 230, 21);
        assertEquals(false, probe.invoke(null, args));
    }

    private static void oval(byte[] gray, int y, int radius, boolean hollow) {
        for (int dy=-9; dy<=9; dy++)
            for (int dx=-radius; dx<=radius; dx++) {
                double r = (double)dx*dx/(radius*radius) + (double)dy*dy/81;
                if (r<=1 && (!hollow || r>.35)) gray[(y+dy)*W+100+dx] = 20;
            }
    }

    @Test public void aShortLedgerThroughAWideHollowOvalOutweighsItsCentroid() throws Exception {
        var probe = OmrScoreInterpreter.class.getDeclaredMethod("printedPitchStep", byte[].class,
                byte[].class, int.class, int.class, HEAD, float.class, float.class);
        probe.setAccessible(true);
        byte[] ink = page();
        oval(ink, 136, 20, true);
        rule(ink, 135, 29);
        byte[] raw = ink.clone();
        Object[] args = {ink, raw, W, H, head(80,120,126,146), 110f, 20f};
        assertEquals(-2, probe.invoke(null, args));
        rule(raw, 135, 72);
        assertEquals(-3, probe.invoke(null, args));
        args[1] = page();
        assertEquals(-3, probe.invoke(null, args));
    }

    @Test public void maskFlareRequiresBothHollowCentres() throws Exception {
        var probe = OmrScoreInterpreter.class.getDeclaredMethod("splitStackedHeads", byte[].class,
                byte[].class, int.class, int.class, List.class, List.class);
        probe.setAccessible(true);
        byte[] labels = new byte[W*H], ink = page();
        for (int y=100; y<140; y++) Arrays.fill(labels, y*W+78, y*W+123, OmrMeasurePostProcessor.NOTEHEAD);
        for (int y : new int[]{110,130}) {
            oval(ink, y, 14, true);
            rule(ink,y,70);
        }
        Object[] args = {labels, ink, W, H, List.of(head(78,122,100,139)),
                List.of(new OmrScoreInterpreter.Staff(50,130,20))};
        assertEquals(2, ((List<?>) probe.invoke(null, args)).size());
        oval(ink, 130, 14, false);
        assertEquals(1, ((List<?>) probe.invoke(null, args)).size());
    }
}
