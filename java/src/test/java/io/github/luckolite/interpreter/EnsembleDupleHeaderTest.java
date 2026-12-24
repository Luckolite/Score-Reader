// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.List;
import org.junit.Test;

public class EnsembleDupleHeaderTest {
    private final byte[] labels = new byte[200*300];
    private final List<MeasureRegion> bars = List.of(new MeasureRegion(.1f,.9f,0,1,0));
    private final List<PlayingTechniqueDetector.Staff> lines = List.of(
            new PlayingTechniqueDetector.Staff(20,60,10,0,3),
            new PlayingTechniqueDetector.Staff(110,150,10,1,3),
            new PlayingTechniqueDetector.Staff(200,240,10,2,3));

    public EnsembleDupleHeaderTest() {
        for (int y=0; y<300; y++) {
            labels[y*200+30] = OmrMeasurePostProcessor.CLEF_OR_KEY;
            labels[y*200+65] = labels[y*200+75] = OmrMeasurePostProcessor.SYMBOL;
        }
    }

    private int end(EnsembleDupleHeader.Vote vote) {
        return EnsembleDupleHeader.end(labels, labels, labels, 200, 300, bars, lines,vote);
    }

    @Test public void requiresIndependentCopiesAndNoConflictingDuple() {
        assertEquals(80,end((g,w,c)->c.firstLine()>100 ? "6/8" : ""));
        assertEquals(0,end((g,w,c)->c.firstLine()>100 ? "6/8" : "2/4"));
        assertEquals(0,end((g,w,c)->c.firstLine()<100 ? "6/8" : ""));
    }

    @Test public void marginalVotesNeedThreeIndependentStavesOnOneRaster() {
        String weak = MeterGlyphMatcher.PARTIAL_SIX_EIGHT;
        assertEquals(80, end((g,w,c) -> weak));
        assertEquals(0, end((g,w,c) -> c.firstLine() > 100 ? weak : ""));
        assertEquals(0, end((g,w,c) -> c.firstLine() > 100 ? weak : "2/4"));
        byte[] source = labels.clone();
        assertEquals(0, EnsembleDupleHeader.end(labels, labels, source, 200, 300, bars, lines,
                (g,w,c) -> (c.firstLine() > 100) == (g == source) ? weak : ""));
        assertEquals(0, EnsembleDupleHeader.end(labels, labels, source, 200, 300, bars, lines,
                (g,w,c) -> g == source ? weak : "2/4"));
    }

    @Test public void duplicateFrameNeverCorroboratesItself() {
        assertEquals(0,EnsembleDupleHeader.end(labels, labels, labels, 200, 300, bars,
                List.of(lines.get(0),lines.get(0),lines.get(2)),(g,w,c)->"6/8"));
    }

    @Test public void absentKeyColumnBlocksVotes() {
        for (int y=0; y<300; y++) labels[y*200+30]=0;
        assertEquals(0,end((g,w,c)->"6/8"));
    }

    @Test public void corroborationCannotPoolDisjointRasters() {
        var source = labels.clone();
        assertEquals(80, EnsembleDupleHeader.end(labels, labels, source, 200, 300, bars, lines,
                (g,w,c) -> g == source && c.firstLine() > 100 ? "6/8" : ""));
        assertEquals(0, EnsembleDupleHeader.end(labels, labels, source, 200, 300, bars, lines,
                (g,w,c) -> c.firstLine() == (g == source ? 110 : 20) ? "6/8" : ""));
        assertEquals(0, EnsembleDupleHeader.end(labels, labels, source, 200, 300, bars, lines,
                (g,w,c) -> g == source ? "2/4" : "6/8"));
    }

    @Test public void removeOnlyAnAliasInsideTheVerifiedHeader() {
        var note = new ScoreNoteEvent(0,.4f,3,0,3,.3f,false,0,1,2,0).withLeadingRest(.25f);
        var rests = List.of(new ScoreRestEvent(0,.15f,.3f,.04f,0,3,.25),
                new ScoreRestEvent(0,.7f,.3f,.04f,0,3,.5));
        var page = new ScorePageInterpretation(bars, List.of(note)).withRests(rests)
                .withMeterChanges(List.of(new ScoreMeterChange(0,6,8)));
        assertSame(page, EnsembleDupleHeader.suppressRests(page,0,200));
        var fixed = EnsembleDupleHeader.suppressRests(page,60,200);
        assertEquals(List.of(rests.get(1)),fixed.rests());
        assertEquals(0,fixed.notes().get(0).leadingRestBeats(),0);
        assertTrue(EnsembleSilence.compatibleTail(fixed.rests(),0,0,.4f));
        assertFalse(EnsembleSilence.compatibleTail(rests,0,0,.4f));
        assertFalse(EnsembleSilence.compatibleTail(fixed.rests(),0,0,.8f));
    }
}
