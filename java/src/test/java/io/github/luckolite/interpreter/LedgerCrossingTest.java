package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerCrossingTest {
    private static final int W = 240, H = 560;
    private final byte[] page = new byte[W*H], labels = new byte[W*H];

    private void block(int x, int y, int width, int height) {
        for (int i = y; i < y+height; i++) {
            Arrays.fill(page, i*W+x, i*W+x+width, (byte)35);
            Arrays.fill(labels, i*W+x, i*W+x+width, OmrMeasurePostProcessor.SYMBOL);
        }
    }

    @Test public void shaftMustReachTwoIndependentBeamBands() {
        Arrays.fill(page, (byte)255);
        block(40, 44, 52, 6);
        block(40, 56, 52, 6);
        assertFalse(OmrScoreInterpreter.throughDoubleBeam(page, W, H, 60, 100, 16));
        block(65, 44, 3, 56);
        assertTrue(OmrScoreInterpreter.throughDoubleBeam(page, W, H, 60, 100, 16));
        block(40, 44, 52, 18);
        assertFalse(OmrScoreInterpreter.throughDoubleBeam(page, W, H, 60, 100, 16));
        assertFalse(OmrScoreInterpreter.throughDoubleBeam(page, W, H, 60, 40, 16));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private int detect(boolean stem, boolean cross, boolean complete, boolean split) throws Exception {
        Arrays.fill(page, (byte)255);
        var staff = new OmrScoreInterpreter.Staff(120, 184, 16);
        staff.count = 4;
        var heads = new ArrayList();
        var recovered = new ArrayList();
        var constructor = Class.forName(OmrScoreInterpreter.class.getName()+"$Component")
                .getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        for (int x : new int[]{80,160}) heads.add(constructor.newInstance(120,x-6,x+6,178,190,(float)x,184f));
        block(115, 194, 10, 13);
        if (stem) block(122, 153, 3, 47);
        if (cross) block(106, 198, 30, 5);
        var original = page.clone();
        if (!complete) Arrays.fill(original, (byte)255);
        var bars = split ? List.of(new MeasureRegion(0,.5f,0,1), new MeasureRegion(.5f,1,0,1))
                : List.of(new MeasureRegion(0,1,0,1));
        OmrScoreInterpreter.recoverLedgerCrossings(List.of(staff),heads,recovered,bars,labels,page,original,W,H);
        OmrScoreInterpreter.recoverLedgerCrossings(List.of(staff),heads,recovered,bars,labels,page,original,W,H);
        return recovered.size();
    }

    @Test public void needsOriginalShaftLedgerAndBothNeighborsWithinBar() throws Exception {
        assertEquals(1, detect(true,true,true,false));
        assertEquals(0, detect(false,true,true,false));
        assertEquals(0, detect(true,false,true,false));
        assertEquals(0, detect(true,true,false,false));
        assertEquals(0, detect(true,true,true,true));
    }
}
