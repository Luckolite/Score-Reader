package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class HighLedgerBeamTest {
    private static final int W = 240, H = 560;
    private final byte[] page = new byte[W*H], labels = new byte[W*H];

    private void block(int x, int y, int width, int height) {
        for (int i = y; i < y+height; i++) {
            Arrays.fill(page, i*W+x, i*W+x+width, (byte)35);
            Arrays.fill(labels, i*W+x, i*W+x+width, OmrMeasurePostProcessor.SYMBOL);
        }
    }

    @Test public void rejectsStaffRulesAndParallelBeams() {
        Arrays.fill(page, (byte)255);
        block(48, 160, 105, 2);
        assertFalse(OmrScoreInterpreter.singleLedgerBeam(page, W, H, 76, 80, 16));
        block(48, 157, 105, 8);
        assertTrue(OmrScoreInterpreter.singleLedgerBeam(page, W, H, 76, 80, 16));
        block(48, 144, 105, 8);
        assertFalse(OmrScoreInterpreter.singleLedgerBeam(page, W, H, 76, 80, 16));
        assertFalse(OmrScoreInterpreter.singleLedgerBeam(page, W, H, 3, 1, 16));
    }

    @Test public void firstLedgerNeedsOriginalAndAttachedStem() {
        Arrays.fill(page, (byte)255);
        byte[] empty = page.clone();
        block(66, 76, 29, 9);
        assertEquals(-1, OmrScoreInterpreter.firstLedgerCenter(page, page.clone(), labels, W, 80, 80, 16));
        for (int y = 85; y < 143; y++) labels[y*W+85] = OmrMeasurePostProcessor.STEM_OR_REST;
        assertEquals(-1, OmrScoreInterpreter.firstLedgerCenter(page, page.clone(), labels, W, 80, 80, 16));
        for (int y = 85; y < 143; y++) labels[y*W+80] = OmrMeasurePostProcessor.STEM_OR_REST;
        assertEquals(-1, OmrScoreInterpreter.firstLedgerCenter(page, empty, labels, W, 80, 80, 16));
        assertEquals(80, OmrScoreInterpreter.firstLedgerCenter(page, page.clone(), labels, W, 80, 80, 16));
    }
}
