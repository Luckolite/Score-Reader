package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.Test;

public class ClippedUpperStaffSpaceTest {
    private static final int WIDTH = 160;
    private static final int HEIGHT = 128;
    private static final int X = 80;
    private static final int TOP_RULE = 34;
    private static final int GAP = 16;

    @Test
    public void completeSpaceBodyCanRepairShallowMaskOnTheTopRule() throws Exception {
        byte[] space = raster(TOP_RULE + GAP / 2);
        assertTrue(isSpace(space, space.clone()));
    }

    @Test
    public void retainsOnRuleHeadAndRequiresBodyOnBothRasters() throws Exception {
        byte[] line = raster(TOP_RULE);
        byte[] space = raster(TOP_RULE + GAP / 2);
        assertFalse(isSpace(line, line.clone()));
        assertFalse(isSpace(space, line));
        assertFalse(isSpace(line, space));
    }

    private static boolean isSpace(byte[] prepared, byte[] original) throws Exception {
        Class<?> component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        Constructor<?> head = component.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        head.setAccessible(true);
        Object clipped = head.newInstance(88, X - 9, X + 9, TOP_RULE, TOP_RULE + 5,
                (float) X, TOP_RULE + 3.5f);
        Method prove = OmrScoreInterpreter.class.getDeclaredMethod("clippedUpperStaffSpace",
                byte[].class, byte[].class, int.class, int.class, component, float.class, float.class);
        prove.setAccessible(true);
        return (boolean) prove.invoke(null, prepared, original, WIDTH, HEIGHT, clipped,
                (float) (TOP_RULE + 4 * GAP), (float) GAP);
    }

    private static byte[] raster(int headY) {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        for (int rule = 0; rule < 5; rule++) {
            int row = (TOP_RULE + rule * GAP) * WIDTH;
            Arrays.fill(ink, row + 15, row + WIDTH - 15, (byte) 0);
        }
        for (int dy = -9; dy <= 9; dy++) {
            for (int dx = -11; dx <= 11; dx++) {
                double tilt = dy + .4 * dx;
                if (dx * dx / 100.0 + tilt * tilt / 46.0 <= 1)
                    ink[(headY + dy) * WIDTH + X + dx] = 0;
            }
        }
        return ink;
    }
}
