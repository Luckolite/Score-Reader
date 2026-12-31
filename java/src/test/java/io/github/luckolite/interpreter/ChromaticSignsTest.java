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

    private static ScoreNoteEvent oneStaff(int m,int x,int step,int sign) {
        return new ScoreNoteEvent(m,x/(float)W,step,0,1,(144-8*step)/(float)H,false,0,1,sign,0)
                .withStemDirection(-1);
    }

    private void detachedSign(int x,int y) {
        Arrays.fill(ink,(byte)255);
        rectangle(labels,x-6,y-20,13,33,OmrMeasurePostProcessor.CLEF_OR_KEY);
        rectangle(labels,x+3,y+14,5,10,OmrMeasurePostProcessor.SYMBOL);
        rectangle(ink,x-7,y-20,5,32,0);
        rectangle(ink,x+3,y-12,5,33,0);
        for (int d:new int[]{-10,10}) rectangle(ink,x-5,y+d-2,12,5,0);
    }

    private ScorePageInterpretation chords(List<ScoreNoteEvent> notes,byte[] raw) {
        var bar=new MeasureRegion(0,1,.04f,.8f);
        var page=new ScorePageInterpretation(List.of(bar,bar),notes);
        return ChromaticSigns.apply(page,List.of(new PlayingTechniqueDetector.Staff(80,144,16,0,1)),
                labels,ink,raw,W,H,marks::add);
    }

    @Test public void detachedFootCancelsTheLowerPitchAndCarriesOnlyWithinTheBar() {
        detachedSign(338,112);
        var notes=List.of(oneStaff(0,270,4,1),oneStaff(0,360,4,1),oneStaff(0,360,7,2),
                oneStaff(0,440,4,1),oneStaff(0,500,4,-1),oneStaff(1,180,4,2));
        var result=chords(notes,ink.clone());
        assertEquals(List.of(1,0,2,0,-1,2),result.notes().stream().map(ScoreNoteEvent::writtenAccidental).toList());
        assertEquals(1,marks.size());
        assertEquals(result.notes().get(1),marks.get(0).note());
    }

    @Test public void rejectsTwoFullShaftsAnUnconfirmedTailAndAnUnrelatedHead() {
        detachedSign(338,112);
        var notes=List.of(oneStaff(0,360,4,1),oneStaff(0,360,7,2));
        var absent=ink.clone();
        rectangle(absent,341,125,5,10,255);
        assertEquals(notes,chords(notes,absent).notes());
        var separate=List.of(notes.get(0),oneStaff(0,490,7,2));
        assertEquals(separate,chords(separate,ink.clone()).notes());
        rectangle(ink,341,92,5,32,0);
        rectangle(ink,331,100,5,34,0);
        assertEquals(notes,chords(notes,ink.clone()).notes());
        assertTrue(marks.isEmpty());
    }

    @Test public void separatesAFlatAndNaturalAtTheSameDisplacedSecond() {
        detachedSign(338,112);
        var notes=List.of(oneStaff(0,360,3,2),oneStaff(0,360,4,2),oneStaff(0,445,3,2));
        assertEquals(2,chords(notes,ink.clone()).notes().get(0).writtenAccidental());
        marks.clear();
        rectangle(labels,317,94,13,35,OmrMeasurePostProcessor.CLEF_OR_KEY);
        rectangle(ink,318,94,4,33,0);
        rectangle(ink,319,112,12,4,0);
        rectangle(ink,327,114,4,8,0);
        rectangle(ink,319,123,8,4,0);
        var result=chords(notes,ink.clone());
        assertEquals(List.of(-1,0,-1),result.notes().stream().map(ScoreNoteEvent::writtenAccidental).toList());
        assertEquals(2,marks.size());
    }
}
