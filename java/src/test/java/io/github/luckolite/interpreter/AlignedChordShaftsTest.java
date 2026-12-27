// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class AlignedChordShaftsTest {
    private static final int WIDTH = 254, HEIGHT = 540, FALSE_CUT = 115;
    private static final List<Integer> PRINTED = List.of(20, 75, 140, 222);
    private static final List<Integer> WITH_SHAFT = List.of(20, 75, FALSE_CUT, 140, 222);

    @Test public void twoLocalChordShaftsDoNotDivideTheEnsemble() throws Exception {
        assertEquals(PRINTED, detect(false, false, false));
    }

    @Test public void aRealPianoRuleOrAcceptedUpperCutRetainsTheBoundary() throws Exception {
        assertEquals(WITH_SHAFT, detect(true, false, false));
        assertEquals(WITH_SHAFT, detect(false, true, false));
    }

    @Test public void theProofNeedsChordHeadsOnTheSameSide() throws Exception {
        assertEquals(WITH_SHAFT, detect(false, false, true));
    }

    private static List<?> detect(boolean connector, boolean shared, boolean opposite) throws Exception {
        byte[] gray = new byte[WIDTH * HEIGHT], labels = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        int[] top = {70, 174, 286, 431};
        for (int t : top)
            for (int y = t; y <= t + 64; y += 16)
                Arrays.fill(gray, y * WIDTH + 20, y * WIDTH + 223, (byte) 0);
        for (int x : new int[] {75, 140})
            for (int y = top[0]; y <= top[3] + 64; y++) gray[y * WIDTH + x] = 0;
        for (int staff = 2; staff < 4; staff++) {
            int center = FALSE_CUT + (opposite && staff == 3 ? 11 : -11);
            for (int y = top[staff] + 30; y < top[staff] + 66; y += 9)
                for (int yy = y - 4; yy <= y + 4; yy++)
                    for (int xx = center - 10; xx <= center + 10; xx++) {
                        float dx = (xx - center) / 11f, dy = (yy - y) / 5f;
                        if (dx * dx + dy * dy > 1) continue;
                        int pixel = yy * WIDTH + xx;
                        gray[pixel] = 0;
                        labels[pixel] = OmrMeasurePostProcessor.NOTEHEAD;
                    }
            for (int y = top[staff] + 4; y <= top[staff] + 61; y++)
                gray[y * WIDTH + FALSE_CUT] = 0;
        }
        if (connector)
            for (int y = top[2] + 62; y <= top[3] + 5; y++)
                gray[y * WIDTH + FALSE_CUT] = 0;

        Class<?> processor = OmrMeasurePostProcessor.class;
        Class<?> staff = Class.forName(processor.getName() + "$StaffRun");
        Class<?> system = Class.forName(processor.getName() + "$SystemRun");
        var makeStaff = staff.getDeclaredConstructor(
                int.class, int.class, float.class, int.class, int.class, List.class, float.class);
        var makeSystem = system.getDeclaredConstructor(staff);
        var members = system.getDeclaredField("members");
        var boundaries = system.getDeclaredField("boundaries");
        var remove = processor.getDeclaredMethod("removeAlignedChordShafts",
                List.class, byte[].class, byte[].class, byte[].class, int.class, int.class);
        makeStaff.setAccessible(true);
        makeSystem.setAccessible(true);
        members.setAccessible(true);
        boundaries.setAccessible(true);
        remove.setAccessible(true);
        Object score = makeSystem.newInstance(makeStaff.newInstance(
                top[0], top[0] + 64, 16f, 20, 222, PRINTED, 0f));
        @SuppressWarnings("unchecked") var staffs = (List<Object>) members.get(score);
        for (int i = 1; i < 4; i++)
            staffs.add(makeStaff.newInstance(top[i], top[i] + 64, 16f, 20, 222,
                    i == 3 || i == 2 && shared ? WITH_SHAFT : PRINTED, 0f));
        boundaries.set(score, WITH_SHAFT);
        remove.invoke(null, List.of(score), labels, gray, gray, WIDTH, HEIGHT);
        return (List<?>) boundaries.get(score);
    }
}
