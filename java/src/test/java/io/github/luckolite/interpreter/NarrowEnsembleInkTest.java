package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class NarrowEnsembleInkTest {
    private static final int W = 240, H = 560;
    private final byte[] page = new byte[W*H], labels = new byte[W*H];

    private void block(int x, int y, int width, int height) {
        for (int i = y; i < y+height; i++) {
            Arrays.fill(page, i*W+x, i*W+x+width, (byte)35);
            Arrays.fill(labels, i*W+x, i*W+x+width, OmrMeasurePostProcessor.SYMBOL);
        }
    }

    @Test public void bodyNeedsOriginalInkAndSingleStem() {
        Arrays.fill(page, (byte)255);
        byte[] raw = page.clone();
        block(54, 54, 13, 13);
        assertFalse(OmrScoreInterpreter.narrowFolioInk(page, page.clone(), W, H, 60, 60, 16));
        block(64, 28, 2, 32);
        assertFalse(OmrScoreInterpreter.narrowFolioInk(page, raw, W, H, 60, 60, 16));
        assertTrue(OmrScoreInterpreter.narrowFolioInk(page, page.clone(), W, H, 60, 60, 16));
        assertFalse(OmrScoreInterpreter.folioSign(page, W, 60, 60, 16));
        block(55, 60, 2, 32);
        assertTrue(OmrScoreInterpreter.folioSign(page, W, 60, 60, 16));
        assertFalse(OmrScoreInterpreter.narrowFolioInk(page, page.clone(), W, H, 3, 1, 16));
    }

    @Test public void broadHollowFlankCannotSupplyAnotherHead() {
        Arrays.fill(page, (byte)255);
        block(54, 54, 13, 13);
        block(38, 54, 22, 5);
        assertTrue(OmrScoreInterpreter.folioSign(page, W, 60, 60, 16));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private int recover(int rows, boolean separated) {
        Arrays.fill(page, (byte)255);
        var staffs = new ArrayList<OmrScoreInterpreter.Staff>();
        for (int i = 0; i < 4; i++) {
            int y = 70 + 130*i;
            var staff = new OmrScoreInterpreter.Staff(y-32, y+32, 16);
            staff.index = i;
            staff.count = 4;
            staffs.add(staff);
            if (i >= rows) continue;
            for (int x = 50; x <= 170; x += 60) {
                block(x-6, y-6, 13, 13);
                block(x+4, y-32, 2, 32);
            }
        }
        var recovered = new ArrayList();
        var bars = List.of(new MeasureRegion(0, 1, 0, 1));
        OmrScoreInterpreter.recoverEnsembleInk(staffs, new ArrayList(), recovered, bars,
                labels, page, separated ? page.clone() : page, W, H);
        return recovered.size();
    }

    @Test public void consensusRequiresMultiplePartsAndOriginal() {
        assertEquals(0, recover(2, true));
        assertEquals(0, recover(4, false));
        assertEquals(9, recover(3, true));
        assertEquals(12, recover(4, true));
    }
}
