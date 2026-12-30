// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class ChromaticSignsTest {
    private static final int W = 1200, H = 400;
    private final byte[] ink = new byte[W*H], labels = new byte[W*H];
    private final List<PlayingTechniqueDetector.Staff> staffs = List.of(
            new PlayingTechniqueDetector.Staff(80,144,16,0,2),
            new PlayingTechniqueDetector.Staff(232,296,16,1,2));
    private final List<SourceLocalAccidental.ProvedMark> marks = new ArrayList<>();

    private static ScoreNoteEvent note(int m, float x, int pitch, int sign) {
        return new ScoreNoteEvent(m,x,pitch,0,2,(144-pitch*8)/(float)H,false,0,2,sign,0)
                .withStemDirection(-1);
    }

    private static ScorePageInterpretation source(boolean chromatic) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m=0;m<2;m++) {
            for (int i=0;i<4;i++)
                notes.add(note(m,.12f+.12f*i,i,chromatic || m==0 ? i%2 : 2));
            notes.add(note(m,.6f,4,2));
            notes.add(note(m,.85f,4,2));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,.5f,.1f,.8f),
                new MeasureRegion(.5f,1,.1f,.8f)),notes);
    }

    private void rectangle(byte[] plane,int x,int y,int width,int height,int value) {
        for (int j=y;j<y+height;j++) Arrays.fill(plane,j*W+x,j*W+x+width,(byte)value);
    }

    private void glyph(boolean natural) {
        Arrays.fill(ink,(byte)255);
        rectangle(labels,334,98,13,29,OmrMeasurePostProcessor.CLEF_OR_KEY);
        rectangle(ink,334,101,13,23,0);
        rectangle(ink,natural ? 335 : 343,90,3,12,0);
        rectangle(ink,natural ? 343 : 335,123,3,12,0);
    }

    @Test public void filledNaturalRetainsOnlyItsPrintedOwnerAndCarriesWithinOneBar() {
        glyph(true);
        var result=ChromaticSigns.apply(source(true),staffs,labels,ink,ink.clone(),W,H,marks::add);
        assertEquals(0,result.notes().get(4).writtenAccidental());
        assertEquals(0,result.notes().get(5).writtenAccidental());
        assertEquals(2,result.notes().get(10).writtenAccidental());
        assertEquals(1,marks.size());
        assertSame(result.notes().get(4),marks.get(0).note());
    }

    @Test public void requireChromaticPassagesAndSameTailDirectionOnBothPlanes() {
        glyph(true);
        var page=source(false);
        assertSame(page,ChromaticSigns.apply(page,staffs,labels,ink,ink,W,H,marks::add));
        var natural=ink.clone();
        glyph(false);
        page=source(true);
        assertSame(page,ChromaticSigns.apply(page,staffs,labels,ink,natural,W,H,marks::add));
        assertTrue(marks.isEmpty());
    }

    @Test public void touchingThirdRequiresSeparateNaturalTailBeforeReleasingTheFalseHead() {
        var page=source(true);
        var notes=new ArrayList<>(page.notes());
        notes.add(4,note(0,.6f,2,2));
        notes.add(6,note(0,340f/600,5,2));
        page=new ScorePageInterpretation(page.measures(),notes);
        Arrays.fill(ink,(byte)255);
        rectangle(ink,334,101,13,7,0);
        rectangle(ink,333,115,15,8,0);
        rectangle(labels,317,116,10,18,OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertSame(page,ChromaticSigns.apply(page,staffs,labels,ink,ink,W,H,marks::add));
        rectangle(ink,323,133,4,16,0);
        var result=ChromaticSigns.apply(page,staffs,labels,ink,ink,W,H,marks::add);
        assertEquals(notes.size()-1,result.notes().size());
        assertEquals(0,result.notes().get(4).writtenAccidental());
        assertEquals(1,result.notes().get(5).writtenAccidental());
        assertEquals(2,marks.size());
    }

    @Test public void compressedNaturalNeedsBothCrossedBeamAndExposedTail() {
        var page=source(true);
        var notes=new ArrayList<>(page.notes());
        notes.set(4,notes.get(4).withBeamCount(1));
        page=new ScorePageInterpretation(page.measures(),notes);
        Arrays.fill(ink,(byte)255);
        rectangle(ink,340,105,11,16,0);
        rectangle(ink,346,121,5,5,0);
        rectangle(labels,340,105,11,21,OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertSame(page,ChromaticSigns.apply(page,staffs,labels,ink,ink,W,H,marks::add));
        for (int i=0;i<5;i++) notes.add(0,note(0,.03f+.01f*i,7,2).withCrossStaffBeam());
        page=new ScorePageInterpretation(page.measures(),notes);
        var result=ChromaticSigns.apply(page,staffs,labels,ink,ink,W,H,marks::add);
        assertEquals(0,result.notes().get(9).writtenAccidental());
        assertEquals(1,marks.size());
    }
}
