package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairedScriptFigureTest {
    private final byte[] ink = new byte[500 * 310];

    private void block(int x, int y, int right, int bottom) {
        for (int j = y; j <= bottom; j++)
            Arrays.fill(ink, j * 500 + x, j * 500 + right + 1, (byte) 0);
    }

    private void sharp(int x, int y) {
        block(x - 4, y - 17, x - 2, y + 18);
        block(x + 2, y - 17, x + 4, y + 18);
        block(x - 6, y - 9, x + 6, y - 3);
        block(x - 6, y + 4, x + 6, y + 10);
    }

    private void header(int top, int first, boolean two) {
        for (int i = 0; i < 5; i++) block(100, top + i*14, 360, top + i*14 + 1);
        sharp(159, top + first);
        if (!two) sharp(175, top + first + 21);
        block(200, top - 11, 213, top - 1);
        block(207, top - 5, 212, top + 15);
        block(199, top + 6, 208, top + 10);
        block(198, top + 18, 209, top + 25);
        if (two) block(187, top + 19, 221, top + 25);
        block(199, top + 41, 223, top + 58);
        for (int j = 56; j <= 85; j++)
            block(203 - j + 56, top + j, 209 - j + 56, top + j);
    }

    private ScriptHeader.Result read(byte[] raw) {
        var staffs = List.of(new PlayingTechniqueDetector.Staff(60,116,14,0,2),
                new PlayingTechniqueDetector.Staff(181,237,14,1,2));
        var measures = List.of(new MeasureRegion(.224f,.71f,0,1));
        var notes = List.of(new ScoreNoteEvent(0,.82f,2,0,2,.34f,false,0,0));
        return ScriptHeader.recover(ink, raw, 500, 310, staffs, measures, List.of(), notes);
    }

    @Test public void alignedTriplesNeedBothRastersAndBothStaves() {
        Arrays.fill(ink, (byte)255);
        header(60, 0, false);
        byte[] partial = ink.clone();
        assertTrue(read(partial).keys().isEmpty());
        header(181, 14, false);
        assertTrue(read(partial).meters().isEmpty());
        var result = read(ink.clone());
        assertEquals(List.of(new ScoreKeyChange(0,2)), result.keys());
        assertEquals(List.of(new ScoreMeterChange(0,3,4)), result.meters());
    }

    @Test public void dupleWithOneSharp() {
        Arrays.fill(ink, (byte)255);
        header(60, 0, true);
        header(181, 14, true);
        var result = read(ink.clone());
        assertEquals(List.of(new ScoreKeyChange(0,1)), result.keys());
        assertEquals(List.of(new ScoreMeterChange(0,2,4)), result.meters());
    }
}
