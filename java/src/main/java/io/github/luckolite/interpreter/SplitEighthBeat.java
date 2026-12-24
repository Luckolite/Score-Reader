// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** A dotted eighth against a plain eighth needs two distinct continuations. */
final class SplitEighthBeat {
    private SplitEighthBeat() {}

    static void place(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests, float span,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> result) {
        if (span < 2 || span > 6 || span != Math.rint(span) || row.size() > 80 || rests.size() > 24) return;
        for (var dot : row) {
            if (dot.staffCount()!=2 || dot.beamCount()!=1 || dot.augmentationDots()!=1
                    || dot.stemDirection()==0 || result.containsKey(dot)) continue;
            int beat = Math.round(dot.positionInMeasure()*span);
            if ((beat!=0 && beat!=span-1) || Math.abs(dot.positionInMeasure()*span-beat)>.2) continue;
            attempt(row,rests,span,result,dot,beat);
        }
    }

    private static void attempt(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests, float span,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> result, ScoreNoteEvent dot, int beat) {
        var opening = new ArrayList<ScoreNoteEvent>();
        ScoreNoteEvent half=null, tail=null;
        boolean parallel=false;
        float witness=-1;
        for (var n : row) {
            float dx=(n.positionInMeasure()-dot.positionInMeasure())*span;
            if (dx<-.08 || dx>.88) continue;
            if (n.staffIndex()!=dot.staffIndex()) {
                if (n.staffCount()==2 && n.beamCount()==1 && n.tupletDivisor()==1
                        && n.augmentationDots()==0 && Math.abs(dx)<.055) parallel=true;
                continue;
            }
            if (n.staffCount()!=2 || n.tupletDivisor()!=1 || n.tiedFromPrevious()
                    || n.boundaryTies()!=0 || n.crossStaffBeam() || n.stemDirection()==0
                    || n.kind()!=ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(n)
                    || result.containsKey(n)) return;
            boolean same=n.stemDirection()==dot.stemDirection();
            if (Math.abs(dx)<.055 && n.beamCount()==1 && n.augmentationDots()==(same?1:0)) {
                opening.add(n);
            } else if (dx>.33 && dx<.64 && !same && n.beamCount()==1 && n.augmentationDots()==0 && half==null) {
                half=n;
            } else if (dx>.64 && same && n.beamCount()==2 && n.augmentationDots()==0 && tail==null) {
                tail=n;
            } else return;
        }
        if (!parallel || opening.stream().noneMatch(n -> n.stemDirection()!=dot.stemDirection())) return;
        ScoreRestEvent pause=null;
        for (var r : rests) {
            float dx=(r.positionInMeasure()-dot.positionInMeasure())*span;
            if (dx<-.08 || dx>.88) continue;
            if (r.staffIndex()!=dot.staffIndex()) continue;
            if (pause!=null || r.isFullMeasure() || r.staffCount()!=2) return;
            pause=r;
        }
        if (pause==null || (half==null)==(tail==null)) return;
        float dx=(pause.positionInMeasure()-dot.positionInMeasure())*span;
        if (half==null ? dx<=.33 || dx>=.64 || pause.durationBeats()!=.5
                : dx<=.64 || pause.durationBeats()!=.25) return;
        float mid=half==null ? pause.positionInMeasure() : half.positionInMeasure();
        for (var n : row) if (n.staffIndex()!=dot.staffIndex() && n.beamCount()==1
                && n.tupletDivisor()==1 && n.augmentationDots()==0
                && Math.abs(n.positionInMeasure()-mid)*span<.065) witness=n.positionInMeasure();
        for (var r : rests) if (r.staffIndex()!=dot.staffIndex() && !r.isFullMeasure()
                && r.durationBeats()==.5 && Math.abs(r.positionInMeasure()-mid)*span<.065) witness=r.positionInMeasure();
        if (witness<0) return;
        for (var n : opening) result.put(n,new GrandStaffPulseClock.Placement(
                beat,n.stemDirection()==dot.stemDirection()?.75:.5,span));
        if (half!=null) result.put(half,new GrandStaffPulseClock.Placement(beat+.5,.5,span));
        if (tail!=null) result.put(tail,new GrandStaffPulseClock.Placement(beat+.75,.25,span));
    }
}
