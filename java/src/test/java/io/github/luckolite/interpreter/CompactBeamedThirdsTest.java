package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class CompactBeamedThirdsTest {
    private static final int WIDTH = 140;
    private static final int HEIGHT = 150;
    private static final float GAP = 16;

    @Test
    public void resolvesTwoThirdsWithSeparateStemsAndACommonDoubleBeam() throws Exception {
        assertEquals(4, split(true, true).size());
    }

    @Test
    public void rejectsTheSameMergedMaskWithoutBothStemsOrRails() throws Exception {
        assertEquals(0, split(false, true).size());
        assertEquals(0, split(true, false).size());
    }

    private static List<?> split(boolean secondStem, boolean secondRail) throws Exception {
        byte[] labels = new byte[WIDTH * HEIGHT];
        byte[] gray = new byte[labels.length];
        Arrays.fill(gray, (byte) 255);
        for (int y = 56; y <= 120; y += 16)
            Arrays.fill(gray, y * WIDTH + 18, y * WIDTH + 122, (byte) 18);
        for (int i = 0; i < 2; i++) {
            int x = 49 + i * 22, top = 56 + i * 16;
            for (int cy : new int[] {top, top + 16})
                for (int y = cy - 10; y <= cy + 10; y++)
                    for (int xx = x - 12; xx <= x + 12; xx++) {
                        float dx = (xx - x) / 11f, dy = (y - cy + .25f * (xx - x)) / 8.5f;
                        if (dx * dx + dy * dy > 1) continue;
                        labels[y * WIDTH + xx] = OmrMeasurePostProcessor.NOTEHEAD;
                        gray[y * WIDTH + xx] = 20;
                    }
            if (i == 0 || secondStem)
                for (int y = top; y <= 122 + i * 5; y++)
                    Arrays.fill(gray, y * WIDTH + x - 11, y * WIDTH + x - 8, (byte) 20);
        }
        for (int y = 69; y <= 75; y++)
            Arrays.fill(labels, y * WIDTH + 57, y * WIDTH + 64, OmrMeasurePostProcessor.NOTEHEAD);
        for (int x = 38; x <= 62; x++) {
            int edge = 122 + (x - 38) * 5 / 22;
            for (int y = edge - 4; y <= edge; y++) gray[y * WIDTH + x] = 20;
            if (secondRail)
                for (int y = edge - 16; y <= edge - 11; y++) gray[y * WIDTH + x] = 20;
        }
        Method find = ComponentExtraction.class.getDeclaredMethod(
                "findComponents", byte[].class, int.class, int.class, byte.class);
        find.setAccessible(true);
        List<?> masks = (List<?>) find.invoke(null, labels, WIDTH, HEIGHT, OmrMeasurePostProcessor.NOTEHEAD);
        assertEquals(1, masks.size());
        Object mask = masks.get(0);
        Method split = StackedHeadSplitting.class.getDeclaredMethod(
                "splitJoinedChordAttacks", byte[].class, byte[].class, int.class, int.class,
                mask.getClass(), OmrScoreInterpreter.Staff.class);
        split.setAccessible(true);
        return (List<?>) split.invoke(
                null, labels, gray, WIDTH, HEIGHT, mask, new OmrScoreInterpreter.Staff(56, 120, GAP));
    }
}
