// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class MeasuredStaffScaleTest {
    private static final int W = 360, H = 210;
    private static Object call(String name, Object... args) throws Exception {
        var method = Arrays.stream(RegionalPitchFrames.class.getDeclaredMethods())
                .filter(m -> m.getName().equals(name) && m.getParameterCount() == args.length)
                .findFirst().orElseThrow();
        method.setAccessible(true);
        return method.invoke(null, args);
    }

    private static float[] fit(boolean sourceRails, boolean nominal) throws Exception {
        var region = new MeasureRegion(.1f, .9f, .2f, .8f);
        var staff = new OmrScoreInterpreter.Staff(98, 130, 8);
        var frame = new SelectedMeasureOrigins.PhysicalMember(new Object(),
                new int[]{84, 96, 108, 120, 132}, 12, 20, 340, 0, null);
        frame.resolvedRegions.put(region, true);
        var constructor = Class.forName(OmrScoreInterpreter.class.getName() + "$Component")
                .getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        var head = constructor.newInstance(118, 173, 187, 121, 131, 180f, 126f);
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        byte[] raw = gray.clone();
        for (int y = 84; y <= 132; y += 12)
            for (int row = y; row <= y + 1; row++) {
                Arrays.fill(gray, row * W + 20, row * W + 341, (byte) 0);
                if (sourceRails) Arrays.fill(raw, row * W + 20, row * W + 341, (byte) 0);
            }
        if (nominal) staff.pitchGap = 12;
        call("bindRegionalPitchFrames", List.of(staff), List.of(List.of(frame)), W, raw, gray);
        return (float[]) call("regionalPhysicalPitch", staff, head, gray, raw, W, H, region,
                nominal ? new float[]{132, 12} : new float[]{130, 8});
    }

    @Test public void samePositionRetainsMeasuredSpacing() throws Exception {
        float[] measured = fit(true, false);
        assertNotNull(measured);
        assertEquals(1, Math.round((measured[0] - 126) * 2 / measured[1]));
        assertEquals(12, measured[1], .3f);
    }

    @Test public void neitherUnprovedNorAlreadyCorrectFramesNeedAdjustment() throws Exception {
        assertNull(fit(false, false));
        assertNull(fit(true, true));
    }
}
