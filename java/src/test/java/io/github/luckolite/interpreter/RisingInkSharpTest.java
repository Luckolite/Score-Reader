package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RisingInkSharpTest {
    private static final int W = 240, H = 560;
    private final byte[] page = new byte[W*H], labels = new byte[W*H];

    private void block(int x, int y, int width, int height) {
        for (int i = y; i < y+height; i++) {
            Arrays.fill(page, i*W+x, i*W+x+width, (byte)35);
            Arrays.fill(labels, i*W+x, i*W+x+width, OmrMeasurePostProcessor.SYMBOL);
        }
    }

    private void sharp(int slope, int x, int y) {
        Arrays.fill(page, (byte)245);
        for (int j = -15; j <= 15; j++) {
            for (int dx : new int[]{-3,3}) {
                int at = (y+j)*W + x+dx;
                Arrays.fill(page, at-1, at+1, (byte)50);
                Arrays.fill(labels, at-1, at+1, OmrMeasurePostProcessor.CLEF_OR_KEY);
            }
        }
        for (int i = -6; i <= 6; i++) for (int sign : new int[]{-1,1}) {
            for (int d = -2; d <= 2; d++) {
                int at = (y+sign*5-slope*Math.round(i*.8f)+d)*W+x+i;
                page[at] = 25;
                labels[at] = OmrMeasurePostProcessor.CLEF_OR_KEY;
            }
        }
    }

    @Test public void risingCutsNeedOriginalAndModelEvidence() {
        sharp(1, 64, 120);
        byte[] raw = page.clone();
        assertTrue(OmrScoreInterpreter.risingInkSharp(labels, page, raw, W, H, 82, 120, 13));
        assertFalse(OmrScoreInterpreter.risingInkSharp(new byte[page.length], page, raw, W, H, 82, 120, 13));
        sharp(-1, 64, 120);
        assertFalse(OmrScoreInterpreter.risingInkSharp(labels, page, raw, W, H, 82, 120, 13));
        assertFalse(OmrScoreInterpreter.risingInkSharp(labels, raw, page, W, H, 82, 120, 13));
    }
}
