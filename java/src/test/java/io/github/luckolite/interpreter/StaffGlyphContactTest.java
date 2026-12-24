// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class StaffGlyphContactTest {
    private final byte[] labels=new byte[400*360];
    private final List<PlayingTechniqueDetector.Staff> rows=List.of(
        new PlayingTechniqueDetector.Staff(30,110,20,0,2),
        new PlayingTechniqueDetector.Staff(210,290,20,1,2));

    private void box(int x,int y,int w,int h,byte value) {
        for(int v=y;v<y+h;v++) Arrays.fill(labels,400*v+x,400*v+x+w,value);
    }

    private boolean alias(int x,int area) {
        return StaffGlyphContact.alias(labels,400,360,area,x,90,new MeasureRegion(.1f,.6f,0,1),rows);
    }

    @Test public void smallCenterNeedsOverlappingSignAndNoStem() {
        box(180,70,12,40,OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertFalse(alias(200,66));
        box(193,84,6,12,OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertTrue(alias(200,66));
        assertFalse(alias(200,280));
        box(205,78,2,24,OmrMeasurePostProcessor.STEM_OR_REST);
        assertFalse(alias(200,66));
    }

    @Test public void packedChordRetainsItsAccidentalCandidates() {
        box(180,70,12,40,OmrMeasurePostProcessor.CLEF_OR_KEY);
        box(193,84,6,12,OmrMeasurePostProcessor.CLEF_OR_KEY);
        box(223,81,24,18,OmrMeasurePostProcessor.NOTEHEAD);
        assertTrue(alias(200,66));
        box(223,101,24,18,OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(alias(200,66));
    }

    @Test public void numeralNeedsBothPrintedRows() {
        box(54,30,18,80,OmrMeasurePostProcessor.SYMBOL);
        assertFalse(alias(62,164));
        box(54,210,18,80,OmrMeasurePostProcessor.SYMBOL);
        assertTrue(alias(62,164));
        box(55,83,15,15,OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(alias(62,164));
    }
}
