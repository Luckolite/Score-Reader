// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

public class FreeTimeCadenzaTest {
    private static final List<PlayingTechniqueDetector.Word> WORDS =
            List.of(new PlayingTechniqueDetector.Word("a piacere", .40f, .39f, .60f, .45f));

    @Test public void explicitFreeTimeKeepsOrdinaryMeterAndExpandedLocalSpan() {
        var input = page(true, true);
        var result = FreeTimeCadenza.capture(input, WORDS, 0, 1200, 300);
        assertEquals(List.of(new ScoreMeterChange(0, 2, 4)), result.meterChanges());
        assertEquals(java.util.Map.of(1, 6.25), FreeTimeCadenza.spans(result));
        var meter = new ScoreMeterMap(2, result.meterChanges())
                .withFreeTimeSpans(FreeTimeCadenza.spans(result), 3);
        assertEquals(2, meter.quarterBeatsInMeasure(0), 0);
        assertEquals(6.25, meter.quarterBeatsInMeasure(1), 0);
        assertEquals(2, meter.quarterBeatsInMeasure(2), 0);
        assertEquals(8.25, meter.startBeat(2), 0);
    }

    @Test public void wordsAloneAndUnmarkedBeamClockCannotAuthorizeExpansion() {
        for (var input : List.of(page(false, true), page(true, false)))
            assertSame(input, FreeTimeCadenza.capture(input, WORDS, 0, 1200, 300));
        var input = page(true, true);
        assertSame(input, FreeTimeCadenza.capture(input, List.of(), 0, 1200, 300));
        assertSame(input, FreeTimeCadenza.capture(input,
                List.of(new PlayingTechniqueDetector.Word("very smoothly", .4f,.39f,.6f,.45f)), 0,1200,300));
    }

    private static ScorePageInterpretation page(boolean rails, boolean fermata) {
        var bars = List.of(new MeasureRegion(.05f,.29f,.1f,.9f),
                new MeasureRegion(.30f,.70f,.1f,.9f), new MeasureRegion(.71f,.95f,.1f,.9f));
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar : new int[]{0, 2}) {
            for (int i = 0; i < 8; i++) notes.add(note(bar, .09f+i*.116f, 0, 2, 0));
            for (int i = 0; i < 4; i++) notes.add(note(bar, .09f+i*.232f, 1, 1, 0));
        }
        notes.add(note(1,.04f,0,0,1));
        var columns = new ArrayList<ScoreBeamSource.Column>();
        for (int i = 0; i < 10; i++) {
            columns.add(new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0,notes.size()))));
            notes.add(note(1,.16f+i*.048f,0,3,0));
        }
        for (int i = 0; i < 4; i++) notes.add(note(1,.68f+i*.08f,0,0,1));
        var group = new ScoreBeamSource.Group("deep",columns,Collections.nCopies(columns.size()-1,7),List.of());
        var result = new ScorePageInterpretation(bars,notes).withBeamSource(
                ScoreBeamSource.capture(0,notes.size(),rails?List.of(group):List.of(),List.of()));
        if (!fermata) return result;
        float pos=notes.get(notes.size()-1).positionInMeasure();
        var event=new ScoreExpressiveEvent("fermata",ScoreExpressiveEvent.Kind.FERMATA,
                Optional.empty(),Optional.empty(),ScoreExpressiveEvent.Scope.UNRESOLVED,0,2,
                Optional.of("printed-attack:1:0:2:"+Float.floatToIntBits(pos)),
                ScoreExpressiveEvent.Strength.UNSPECIFIED,"fermata",
                List.of(new ScoreExpressiveEvent.Evidence("fermata-raw-ink",0,.65f,0,2,"fermata")));
        return result.withExpressiveEvents(List.of(event));
    }

    private static ScoreNoteEvent note(int bar,float x,int staff,int beams,float duration) {
        return new ScoreNoteEvent(bar,x,4,staff,2,staff==0?.3f:.65f,false,0,beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,duration).withStemDirection(-1);
    }
}
