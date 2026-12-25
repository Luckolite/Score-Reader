package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChoralTrebleTest {
    private static final int W = 480, H = 240;
    private final byte[] gray = new byte[W * H], labels = new byte[W * H];

    private void block(int x, int y, int right, int end) {
        for (int row = y; row <= end; row++)
            Arrays.fill(gray, row * W + x, row * W + right + 1, (byte) 0);
    }

    private ChoralTreble.Mark read() {
        return ChoralTreble.read(gray, W, H, 40, 48, 88, 172, 60, 20);
    }

    @Test public void requireAnAscendingLoopAndTwoSeparateDots() {
        Arrays.fill(gray, (byte) 255);
        for (int y = 60; y <= 140; y += 20) block(25, y, 420, y);
        block(40, 88, 48, 122);
        block(56, 142, 63, 171);
        assertNull(read());
        block(65, 43, 70, 62);
        assertFalse(read().dots());
        block(96, 106, 104, 114);
        assertFalse(read().dots());
        block(96, 126, 104, 134);
        assertTrue(read().dots());
        block(100, 113, 105, 127);
        assertFalse(read().dots());
    }

    private void sharp(int x, int y) {
        block(x - 6, y - 16, x - 4, y + 16);
        block(x + 4, y - 16, x + 6, y + 16);
        for (int i : new int[]{-10, 10}) block(x - 10, y + i - 3, x + 10, y + i + 3);
    }

    @Test public void onlyTwoOpenSharpsBackedByLabels() {
        Arrays.fill(gray, (byte) 255);
        sharp(130, 60);
        assertEquals(-1, ChoralTreble.pair(labels, gray, W, H, 204, 60, 20));
        sharp(155, 90);
        assertEquals(-1, ChoralTreble.pair(labels, gray, W, H, 204, 60, 20));
        Arrays.fill(labels, OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertTrue(ChoralTreble.pair(labels, gray, W, H, 204, 60, 20) > 0);
        block(145, 70, 165, 110);
        assertEquals(-1, ChoralTreble.pair(labels, gray, W, H, 204, 60, 20));
    }
}
