package io.github.luckolite.interpreter;

import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class FaintJoinedTripletBeamTest {
    private static final int WIDTH = 340;
    private static final int HEIGHT = 210;
    private static final float GAP = 16;
    private static final float[] HEAD_X = {80, 120, 160};
    private static final float[] HEAD_Y = {157, 144, 127};

    private static byte[] fixture(boolean brokenShaft, boolean brokenBeam) {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        for (int x = 87; x <= 171; x++) {
            if (brokenBeam && x >= 103 && x <= 113) continue;
            int top = Math.round(101 - (x - 88) * .2f);
            for (int y = top; y <= top + 5; y++) gray[y * WIDTH + x] = 25;
        }
        for (int i = 0; i < HEAD_X.length; i++) {
            int x = Math.round(HEAD_X[i]) + 8;
            int y = Math.round(HEAD_Y[i]);
            int beam = 101 - 8 * i;
            for (int row = beam; row <= y; row++) {
                if (i == 1 && row >= beam + 6 && row <= beam + 7 && brokenShaft) continue;
                int ink = i == 1 && row >= beam + 6 && row <= beam + 7 ? 215 : 18;
                gray[row * WIDTH + x] = (byte) ink;
                gray[row * WIDTH + x + 1] = (byte) ink;
            }
        }
        return gray;
    }

    private static boolean owns(byte[] gray) throws Exception {
        Method m = TripletRhythmDetector.class.getDeclaredMethod("faintJoinedBeamCenter",
                byte[].class, int.class, int.class, float.class, float[].class, float[].class);
        m.setAccessible(true);
        return Float.isFinite((float) m.invoke(null, gray, WIDTH, HEIGHT, GAP, HEAD_X, HEAD_Y));
    }

    @Test public void faintShaftRemainsJoinedToBroadPrintedBeam() throws Exception {
        assertTrue(owns(fixture(false, false)));
    }

    @Test public void whiteSeamSeparatesTheMiddleShaft() throws Exception {
        assertFalse(owns(fixture(true, false)));
    }

    @Test public void disconnectedRailCannotSupplyTheBeam() throws Exception {
        assertFalse(owns(fixture(false, true)));
    }
}
