// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class BracketedMeterTest {
    private static final int W = 800, H = 400;
    private final byte[] labels = new byte[W*H];
    private final byte[] gray = new byte[W*H];

    public BracketedMeterTest() {
        Arrays.fill(gray, (byte)255);
        for (int y=30; y<370; y++) {
            for (int x : new int[]{120,121,128,129}) {
                gray[y*W+x] = 0;
                labels[y*W+x] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
            Arrays.fill(labels,y*W+144,y*W+155,OmrMeasurePostProcessor.CLEF_OR_KEY);
        }
    }

    @Test public void bracketNeedsTwoStrokesAndNoPrecedingStaff() {
        labels[100*W+92] = OmrMeasurePostProcessor.NOTEHEAD;
        assertEquals(129, BracketedMeter.bracket(labels,gray,W,20,380,60,160));
        assertEquals(-1, BracketedMeter.bracket(labels,gray,W,20,380,60,126));
        for (int y=60; y<=300; y+=12)
            Arrays.fill(labels,y*W+92,y*W+119,OmrMeasurePostProcessor.STAFF);
        assertEquals(-1, BracketedMeter.bracket(labels,gray,W,20,380,60,160));
    }

    @Test public void recoverOuterLinesLocally() {
        for (int y=64; y<=112; y+=12) Arrays.fill(gray,y*W+160,y*W+300,(byte)0);
        var rows = List.of(new PlayingTechniqueDetector.Staff(62,113,12.75f,0,3));
        var found = BracketedMeter.aligned(gray,W,H,new MeasureRegion(.2f,.375f,.05f,.95f),rows);
        assertEquals(64,found.get(0).top(),0);
        assertEquals(12,found.get(0).gap(),0);
    }

    @Test public void labelsAloneNeverAuthorizeRemoval() {
        var bars = List.of(new MeasureRegion(.08f,.18f,.05f,.95f),
                new MeasureRegion(.2f,.48f,.05f,.95f),new MeasureRegion(.5f,.8f,.05f,.95f));
        assertNull(BracketedMeter.recover(bars,labels,gray,gray,W,H));
    }

    @Test public void singleSharpRequiresBothBarsAndClearSpaceOnEveryPart() {
        Arrays.fill(gray,(byte)255);
        var lines = List.of(new PlayingTechniqueDetector.Staff(50,106,14,0,3),
                new PlayingTechniqueDetector.Staff(150,206,14,1,3),
                new PlayingTechniqueDetector.Staff(250,306,14,2,3));
        for (int y : new int[] {50,150,264}) {
            for (int i = y - 18; i <= y + 18; i++) {
                gray[i*W+196] = 0;
                gray[i*W+204] = 0;
            }
            Arrays.fill(gray,(y-6)*W+194,(y-6)*W+207,(byte)0);
        }
        assertFalse(BracketedMeter.singleSharp(gray,W,H,249,lines));
        for (int y : new int[] {50,150,264}) Arrays.fill(gray,(y+6)*W+194,(y+6)*W+207,(byte)0);
        assertTrue(BracketedMeter.singleSharp(gray,W,H,249,lines));
        for (int i=151; i<=192; i++) gray[i*W+216] = 0;
        assertFalse(BracketedMeter.singleSharp(gray,W,H,249,lines));
        assertFalse(BracketedMeter.singleSharp(gray,W,H,249,List.of(lines.get(0), lines.get(0),lines.get(2))));
    }

    @Test public void dividerCanTouchTheBracketOnlyForADiscardedNameColumn() {
        for (int gap : new int[]{10, 16, 22}) {
            int bar = 100, edge = Math.round(bar + 2.25f * gap);
            assertEquals(edge, BracketedMeter.openingEdge(bar, bar + 1, gap, true));
            assertEquals(-1, BracketedMeter.openingEdge(bar, bar, gap, true));
            assertEquals(-1, BracketedMeter.openingEdge(bar, edge - 1, gap, false));
            assertEquals(edge, BracketedMeter.openingEdge(bar, bar + 3 * gap, gap, false));
            assertEquals(-1, BracketedMeter.openingEdge(bar, bar + 10 * gap, gap, false));
        }
        assertEquals(-1, BracketedMeter.openingEdge(100, 125, Float.NaN, true));
    }
}
