// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original outline letters beside a displaced rest-shaped bulb, not score pixels. */
public class RestLetterRowTest {
    private final DeepPolyphonicRestTest fixture = new DeepPolyphonicRestTest();

    private void letter(int cx, int cy) {
        fixture.ellipse(cx, cy, 5, 8);
        for (int y = cy - 6; y <= cy + 6; y++)
            for (int x = cx - 3; x <= cx + 3; x++)
                if (Math.pow((x - cx) / 3.0, 2) + Math.pow((y - cy) / 6.0, 2) <= 1)
                    fixture.gray[y * DeepPolyphonicRestTest.W + x] = (byte) 255;
    }

    @Test
    public void alignedLetterRowCannotSupplyDisplacedRest() {
        fixture.page(true, false);
        for (int x : new int[] {112, 132, 152, 210, 230, 250}) letter(x, 160);
        assertTrue(fixture.rests(List.of(fixture.held(0, 0, 4))).isEmpty());
    }

    @Test
    public void isolatedDisplacedRestIsPreserved() {
        fixture.page(true, false);
        assertEquals(1, fixture.rests(List.of(fixture.held(0, 0, 4))).size());
    }

    @Test
    public void TwoDetachedMarksDoNotProveText() {
        fixture.page(true, false);
        letter(132, 160);
        letter(230, 160);
        assertEquals(1, fixture.rests(List.of(fixture.held(0, 0, 4))).size());
    }

    @Test
    public void distantTextRowDoesNotOwnRest() {
        fixture.page(true, false);
        for (int x : new int[] {112, 132, 152, 210, 230, 250}) letter(x, 210);
        assertEquals(1, fixture.rests(List.of(fixture.held(0, 0, 4))).size());
    }

    private static boolean alias(byte[] labels,byte[] prepared,byte[] raw,int y) {
        var note = new ScoreNoteEvent(0,.5f,1,0,1,116f/160,false).withBeamAndStem(3,-1,0);
        return FlaggedRestContourEvidence.annotationEighth(labels,prepared,raw,200,160,
                100,y,18,122,12,List.of(note),new MeasureRegion(0,1,0,1),0);
    }

    private static void fill(byte[] plane,int x,int y,int width,int height,byte value) {
        for (int row=y;row<y+height;row++)
            java.util.Arrays.fill(plane,row*200+x,row*200+x+width,value);
    }

    @Test public void aRaisedLetterNeedsACompanionAndNoRestMask() {
        byte[] labels=new byte[200*160], ink=new byte[labels.length];
        java.util.Arrays.fill(ink,(byte)255);
        fill(labels,94,31,12,18,OmrMeasurePostProcessor.SYMBOL);
        fill(ink,95,32,3,16,(byte)0);
        fill(ink,97,32,8,3,(byte)0);
        fill(ink,102,33,3,6,(byte)0);
        fill(ink,97,39,7,2,(byte)0);
        assertFalse(alias(labels,ink,ink.clone(),40));
        fill(ink,110,32,3,12,(byte)0);
        assertTrue(alias(labels,ink,ink.clone(),40));
        fill(labels,95,33,2,12,OmrMeasurePostProcessor.STEM_OR_REST);
        assertFalse(alias(labels,ink,ink.clone(),40));
    }

    @Test public void anArcAndDetachedDotMustRemainSeparateInBothImages() {
        byte[] labels=new byte[200*160], ink=new byte[labels.length];
        java.util.Arrays.fill(ink,(byte)255);
        fill(labels,94,89,12,18,OmrMeasurePostProcessor.SYMBOL);
        fill(ink,95,102,4,4,(byte)0);
        assertFalse(alias(labels,ink,ink.clone(),98));
        for (int u=0;u<22;u++) fill(ink,95+u,96-(int)Math.round(.8*u-.009*u*u),1,2,(byte)0);
        assertTrue(alias(labels,ink,ink.clone(),98));
        byte[] joined=ink.clone();
        fill(joined,96,96,2,8,(byte)0);
        assertFalse(alias(labels,ink,joined,98));
        assertFalse(alias(labels,ink,ink,98));
    }
}
