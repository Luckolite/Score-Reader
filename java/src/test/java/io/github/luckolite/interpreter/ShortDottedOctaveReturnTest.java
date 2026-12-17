
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class ShortDottedOctaveReturnTest {
    private static final int WIDTH = 520, HEIGHT = 220;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS =
            List.of(new PlayingTechniqueDetector.Staff(115, 179, 16, 0, 1));
    private static final List<MeasureRegion> BARS =
            List.of(new MeasureRegion(0, 1, 81f / HEIGHT, 212f / HEIGHT));

    @Test
    public void closedShortReturnCanBeginBelowTheDotRow() {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        paint(ink, 128, 148, 44, 70, 0);
        paint(ink, 130, 146, 46, 52, 255);
        paint(ink, 130, 146, 61, 68, 255);
        for (int x = 152; x <= 359; x += 9) paint(ink, x, x + 4, 48, 51, 0);
        paint(ink, 222, 233, 40, 55, 0);
        paint(ink, 364, 366, 53, 56, 0);
        paint(ink, 364, 366, 61, 65, 0);

        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x = 36; x <= 454; x += 38) {
            notes.add(head(x, 0));
            notes.add(head(x, 7));
        }
        var actual = CrossedDyadOctaveRibbon.read(ink, ink, WIDTH, HEIGHT, STAFFS, BARS, notes, List.of());
        assertEquals(1, actual.size());
        assertEquals(131, actual.get(0).from(), .01);
        assertEquals(359, actual.get(0).to(), .01);

        var noReturn = ink.clone();
        paint(noReturn, 364, 366, 52, 65, 255);
        assertTrue(CrossedDyadOctaveRibbon.read(ink, noReturn, WIDTH, HEIGHT, STAFFS, BARS, notes, List.of()).isEmpty());

        var noEight = ink.clone();
        paint(noEight, 128, 148, 43, 71, 255);
        assertTrue(CrossedDyadOctaveRibbon.read(noEight, noEight, WIDTH, HEIGHT, STAFFS, BARS, notes, List.of()).isEmpty());
    }

    private static ScoreNoteEvent head(int x, int step) {
        return new ScoreNoteEvent(0, x / (float) WIDTH, step, 0, 1,
                (179 - 8 * step) / (float) HEIGHT, false);
    }

    private static void paint(byte[] ink, int left, int right, int top, int bottom, int value) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(ink, y * WIDTH + left, y * WIDTH + right + 1, (byte) value);
    }
}
