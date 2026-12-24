// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class FragmentedHeaderTest {
    private static final int W=240,H=360;
    private final byte[] labels=new byte[W*H];
    private void box(int x,int y,int width,int height,byte value) {
        for(int i=y;i<y+height;i++) Arrays.fill(labels,i*W+x,i*W+x+width,value);
    }
    private boolean accepted() { return HeaderMeterBoundary.digitFragments(labels,W,H,40,120,0,H); }

    public FragmentedHeaderTest() {
        for(int y:new int[]{40,150,260}) {
            box(51,y,12,52,OmrMeasurePostProcessor.CLEF_OR_KEY);
            box(96,y,21,52,OmrMeasurePostProcessor.SYMBOL);
        }
        box(103,58,8,6,OmrMeasurePostProcessor.NOTEHEAD);
    }

    @Test public void repeatedFragmentsCanRequestAnIndependentMeterReading() {
        assertFalse(accepted());
        box(102,175,9,6,OmrMeasurePostProcessor.NOTEHEAD);
        assertTrue(accepted());
        box(70,270,1,1,OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(accepted());
    }

    @Test public void rejectCompleteHeadAndShaft() {
        box(102,175,10,9,OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(accepted());
        box(102,175,10,9,OmrMeasurePostProcessor.SYMBOL);
        box(100,190,7,6,OmrMeasurePostProcessor.NOTEHEAD);
        assertTrue(accepted());
        box(110,145,1,50,OmrMeasurePostProcessor.STEM_OR_REST);
        assertFalse(accepted());
    }
}
