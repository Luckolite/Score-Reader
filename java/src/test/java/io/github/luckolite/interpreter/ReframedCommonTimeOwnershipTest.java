// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public final class ReframedCommonTimeOwnershipTest {
    @Test
    public void localPrintedRulesRecoverTheCompanionSign() throws Exception {
        var p = new PairedInlineCommonTimeTest.Page(true, false);
        assertNotNull(companion(p, p.gray.clone()));
    }

    @Test
    public void aMissingOriginalCompanionRemainsUnproved() throws Exception {
        var p = new PairedInlineCommonTimeTest.Page(true, false);
        var original = new PairedInlineCommonTimeTest.Page(true, false);
        original.eraseC(90);
        assertNull(companion(p, original.gray));
    }

    @Test
    public void staffRulesAreNeededOnBothRasters() throws Exception {
        var p = new PairedInlineCommonTimeTest.Page(true, false);
        byte[] original = p.gray.clone();
        for (int y = 90; y <= 154; y += p.gap) {
            java.util.Arrays.fill(original, y * p.w + 280, y * p.w + 373, (byte) 255);
            java.util.Arrays.fill(original, y * p.w + 411, y * p.w + 500, (byte) 255);
        }
        assertNull(companion(p, original));
    }

    @Test
    public void fractionalFrameCanExcludeTheEdgeOfAThickRule() throws Exception {
        var p = new PairedInlineCommonTimeTest.Page(true, false);
        p.box(350, 104, 90, 1, (byte) 4);
        assertNull(readOpening(p, p.gray, "openingCommonTime"));
        assertNotNull(readOpening(p, p.gray.clone(), "adjacentOpeningSign"));
        var blank = new PairedInlineCommonTimeTest.Page(true, false);
        blank.eraseC(90);
        assertNull(readOpening(p, blank.gray, "adjacentOpeningSign"));
    }

    private static Object readOpening(PairedInlineCommonTimeTest.Page p, byte[] original,
            String name) throws Exception {
        var host = OmrScoreInterpreter.class;
        var staff = Class.forName(host.getName() + "$Staff");
        var frame = staff.getDeclaredConstructor(float.class, float.class, float.class);
        frame.setAccessible(true);
        var method = HeaderMeterInk.class.getDeclaredMethod(name, byte[].class, byte[].class,
                int.class, int.class, int.class, staff);
        method.setAccessible(true);
        return method.invoke(null, p.gray, original, p.w, p.h, 380,
                frame.newInstance(90.75f, 154.75f, 16f));
    }

    private static Object companion(PairedInlineCommonTimeTest.Page page, byte[] original)
            throws Exception {
        String enclosing = OmrScoreInterpreter.class.getName();
        var staff = Class.forName(enclosing + "$Staff");
        var sign = Class.forName(enclosing + "$OpeningCommonTime");
        var frame = staff.getDeclaredConstructor(float.class, float.class, float.class);
        frame.setAccessible(true);
        var upper = frame.newInstance(96f, 160f, 16f);
        var lower = frame.newInstance(250f, 314f, 16f);
        var marker = sign.getDeclaredConstructor(staff, int.class, int.class);
        marker.setAccessible(true);
        var lowerSign = marker.newInstance(lower, page.left - 8, page.right);
        var prove = HeaderMeterInk.class.getDeclaredMethod("openingCommonTimeAlongside",
                byte[].class, byte[].class, int.class, int.class, staff, sign);
        prove.setAccessible(true);
        return prove.invoke(null, page.gray, original, page.w, page.h, upper, lowerSign);
    }
}
