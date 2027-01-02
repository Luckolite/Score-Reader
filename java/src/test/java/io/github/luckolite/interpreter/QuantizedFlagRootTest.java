// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import static org.junit.Assert.*;

public class QuantizedFlagRootTest extends PaleFlagRootTest {
    boolean rooted() throws Exception {
        var hc = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var c = hc.getDeclaredConstructors()[0];
        c.setAccessible(true);
        var head = c.newInstance(180, 90, 110, 144, 156, 100f, 150f);
        var m =
                StemAttachmentEvidence.class.getDeclaredMethod(
                        "rootedPaleFlag",
                        byte[].class,
                        byte[].class,
                        int.class,
                        int.class,
                        hc,
                        float.class,
                        int.class,
                        int.class,
                        boolean.class);
        m.setAccessible(true);
        return (boolean) m.invoke(null, labels, g, W, H, head, 16f, 110, 80, true);
    }

    void edgeRule(int y) {
        rect(10, 250, y, y, 35);
        rect(46, 53, y, y, 255);
        rect(46, 53, y + 1, y + 1, 35);
    }

    @Test
    public void staffEdgesCannotRootDetachedHook() throws Exception {
        setup(false, true, true);
        edgeRule(82);
        edgeRule(84);
        edgeRule(94);
        assertFalse(rooted());
    }

    @Test
    public void genuineRootSurvivesNearbyStaffEdges() throws Exception {
        setup(true, true, true);
        edgeRule(82);
        edgeRule(84);
        edgeRule(94);
        assertTrue(rooted());
    }

    @Test
    public void oneSidedContinuationIsNotAStaffRule() {
        rect(111, 180, 82, 82, 35);
        assertFalse(FlagRootStaffRule.matches(g, W, H, 82, 110, 16, 205));
    }

    @Test
    public void sourceRemainsUnchanged() {
        edgeRule(82);
        byte[] before = g.clone();
        assertTrue(FlagRootStaffRule.matches(g, W, H, 82, 110, 16, 205));
        assertArrayEquals(before, g);
    }

@Test public void broadShaftAndStaggeredStaffEdgesDoNotFormAHook() throws Exception {
        rect(109, 115, 80, 150, 185);
        for (int center : new int[]{91, 107}) {
            rect(46, 78, center - 2, center, 120);
            rect(142, 174, center, center + 2, 120);
            rect(110, 121, center - 2, center + 2, 185);
        }
        assertFalse(rooted());
        line(115, 85, 123, 99, 1);
        line(123, 99, 125, 108, 1);
        assertTrue(rooted());
    }
}
