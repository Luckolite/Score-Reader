// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class CurvedThirdTest {
    private static final int W = 320, H = 240;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H];

    private static Object call(String name, Object... args) throws Exception {
        var method = Arrays.stream(ScoreMethodLookup.in(
                ComponentExtraction.class,
                RegionalPitchFrames.class,
                StackedHeadSplitting.class).getDeclaredMethods())
                .filter(m -> m.getName().equals(name) && m.getParameterCount() == args.length)
                .findFirst().orElseThrow();
        method.setAccessible(true);
        return method.invoke(null, args);
    }

    private int split(boolean sourceRails, boolean sourceHeads, boolean measured) throws Exception {
        Arrays.fill(gray, (byte) 255);
        byte[] raw = gray.clone();
        for (int x = 20; x < W - 20; x++) {
            int shift = Math.round((160 - x) * .13f);
            for (int y = 102; y <= 150; y += 12)
                for (int j = 0; j <= 1; j++) {
                    int i = (y + shift + j) * W + x;
                    gray[i] = 0;
                    if (sourceRails) raw[i] = 0;
                }
        }
        for (int y = 89; y <= 115; y++)
            for (int x = 151; x <= 168; x++) {
                int d = Math.min(Math.abs(y - 96), Math.abs(y - 108));
                float radius = (x - 159.5f) * (x - 159.5f) / 81f + d * d / 49f;
                int i = y * W + x;
                if (radius < 1.05f) labels[i] = 2;
                if (radius <= 1) {
                    gray[i] = 0;
                    if (sourceHeads) raw[i] = 0;
                }
            }
        var parts = (List<?>) call("findComponents", labels, W, H, (byte) 2);
        assertEquals(1, parts.size());
        var staff = new OmrScoreInterpreter.Staff(80, 120, 10);
        if (measured) {
            var frame = new SelectedMeasureOrigins.PhysicalMember(new Object(),
                    new int[]{80, 90, 100, 110, 120}, 10, 20, 300, 0, null);
            frame.resolvedRegions.put(new MeasureRegion(.1f, .9f, .15f, .7f), true);
            call("bindRegionalPitchFrames", List.of(staff), List.of(List.of(frame)), W, raw, gray);
        }
        var frames = new IdentityHashMap<Object, Object>();
        var children = (List<?>) call("splitCurvedThird", labels, gray, raw, W, H,
                parts.get(0), List.of(staff), null, frames, parts);
        assertEquals(children.size(), frames.size());
        for (var child : children) {
            var frame = frames.get(child);
            var accessor = frame.getClass().getDeclaredMethod("phase");
            accessor.setAccessible(true);
            float[] phase = (float[]) accessor.invoke(frame);
            assertEquals(150, phase[0], 1);
            assertEquals(12, phase[1], .4f);
        }
        return children.size();
    }

    @Test public void useTheRecoveredScaleForBothLobes() throws Exception {
        assertEquals(2, split(true, true, true));
    }

    @Test public void rejectIncompleteOrUnregisteredEvidence() throws Exception {
        assertEquals(0, split(false, true, true));
        assertEquals(0, split(true, false, true));
        assertEquals(0, split(true, true, false));
    }
}
