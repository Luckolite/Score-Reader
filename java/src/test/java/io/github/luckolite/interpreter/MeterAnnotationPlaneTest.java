// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class MeterAnnotationPlaneTest {
    @Test
    public void sourceObservationSurvivesDifferentPreparedPixelsButRejectsForeignSourceAndLabels() {
        int w=32, h=32;
        byte[] labels=new byte[w*h], annotated=new byte[w*h];
        Arrays.fill(annotated,(byte)255);
        for(int y : new int[]{11,18}) {
            labels[y*w+5]=5;
            annotated[y*w+5]=0;
        }
        byte[] prepared=annotated.clone();
        prepared[0]=10;
        var bar=new MeasureRegion(.05f,.8f,.2f,.78f);
        var measures=List.of(bar);
        var value=new ScoreMeterChange(0,2,4);
        var score=new ScorePageInterpretation(measures,List.of()).withMeterChanges(List.of(value));
        var owner=AcceptedMeterHeaderBounds.source(labels,annotated,w,h,measures);
        var crop=new MeterChangeDetector.Crop(3,9,10,22,10,3);
        var reading=new ScoreMeterProducerSource.Observation(owner,0,0,crop,"2/4",2,"ORIGINAL_STAFF_CELL_OCR");
        var meter=ScoreMeterProducerSource.capture(owner,List.of(reading),List.of(value));
        var match=ScoreClockContextCapture.capture(labels,prepared,w,h,score,null,null,meter,annotated);
        assertEquals(1,match.meters().size());
        var measure=match.meters().get(0);
        assertEquals(2,measure.sampledMembers());
        assertTrue(measure.originalProducerAccepted());
        assertEquals(ScoreClockContextSource.MeterRoute.READER_BOUNDED,measure.route());
        var other=annotated.clone();
        other[10]=5;
        assertTrue(ScoreClockContextCapture.capture(labels,prepared,w,h,score,null,null,meter,other).meters().isEmpty());
        var preparedOwner = AcceptedMeterHeaderBounds.source(labels, prepared, w, h, measures);
        var preparedRead = new ScoreMeterProducerSource.Observation(
                preparedOwner, 0, 0, crop, "2/4", 2, "PREPARED_METER_READER");
        var preparedEvidence = ScoreMeterProducerSource.capture(
                preparedOwner, List.of(preparedRead), List.of(value));
        var merged = preparedEvidence.withAnnotationPlane(meter);
        var dual = ScoreClockContextCapture.capture(labels, prepared, w, h, score, null, null, merged, annotated);
        assertEquals(List.of(0, 1), dual.meters().stream().map(ScoreClockContextSource.MeterRead::ordinal).toList());
        assertEquals(1, ScoreClockContextCapture.capture(
                labels, prepared, w, h, score, null, null, merged, other).meters().size());

        byte[] alternateLabels=labels.clone();
        alternateLabels[0]=5;
        assertTrue(ScoreClockContextCapture.capture(alternateLabels,prepared,w,h,score,null,null,meter,annotated).meters().isEmpty());
    }
}
