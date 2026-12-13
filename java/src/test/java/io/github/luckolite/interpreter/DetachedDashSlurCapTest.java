// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DetachedDashSlurCapTest {
    @Test
    public void detachedDashDoesNotExtendAProvedSlopingTip() throws ReflectiveOperationException {
        int width = 250, height = 190;
        byte[] gray = new byte[width * height];
        Arrays.fill(gray, (byte) 255);
        var points = new ArrayList<PrintedSlurContours.Point>();
        for (int x = 35; x <= 185; x++) {
            double t = 2.0 * (x - 35) / 150 - 1;
            points.add(new PrintedSlurContours.Point(x, Math.round(32 + 44 * t * t)));
        }
        var bow = new PrintedSlurContours.Bow(points, true, 3f, .07f);
        var track = StaffPitchTrack.fromVerifiedSamples(
                List.of(new float[] {0, 155, 14.6f}, new float[] {width - 1, 155, 14.6f}));

        Class<?> frameType = Class.forName(PrintedSlurContours.class.getName() + "$Frames");
        var frameFactory = frameType.getDeclaredConstructor(float[].class, float[].class,
                boolean.class, boolean.class, boolean.class);
        frameFactory.setAccessible(true);
        Object frames = frameFactory.newInstance(new float[width], new float[width], false, false, false);
        Method capped = PrintedSlurContours.class.getDeclaredMethod("capped",
                byte[].class, byte[].class, int.class, int.class, PrintedSlurContours.Bow.class,
                StaffPitchTrack.class, boolean.class, PrintedSlurContours.HeadEvidence.class, frameType);
        capped.setAccessible(true);

        assertTrue((boolean) capped.invoke(null, gray, null, width, height, bow, track, false, null, frames));
        for (int y = 81; y <= 83; y++) Arrays.fill(gray, y * width + 181, y * width + 199, (byte) 10);
        assertTrue((boolean) capped.invoke(null, gray, null, width, height, bow, track, false, null, frames));

        Arrays.fill(gray, 80 * width + 181, 80 * width + 199, (byte) 10);
        Arrays.fill(gray, 83 * width + 181, 83 * width + 199, (byte) 190);
        assertTrue((boolean) capped.invoke(null, gray, null, width, height, bow, track, false, null, frames));

        for (int dx = 1; dx <= 3; dx++) gray[(76 + dx) * width + 185 + dx] = 10;
        assertFalse((boolean) capped.invoke(null, gray, null, width, height, bow, track, false, null, frames));
    }
}
