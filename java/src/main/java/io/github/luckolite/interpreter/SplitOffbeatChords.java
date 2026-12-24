// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.GrandStaffPulseClock.Placement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Restore an offbeat held head above a recurring two-eighth inner voice. */
final class SplitOffbeatChords {
    private SplitOffbeatChords() {}

    static void place(ScorePageInterpretation score, Map<Integer, List<ScoreNoteEvent>> rows,
            Map<Integer, List<ScoreRestEvent>> rests, Map<ScoreNoteEvent, Placement> result) {
        if (score.meterChanges().size() != 1 || score.rests().size() < 2) return;
        var meter = score.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.numerator() != 2 || meter.denominator() != 4) return;
        var candidates = new ArrayList<List<ScoreNoteEvent>>();
        boolean split = false, moving = false;
        for (var entry : rows.entrySet()) {
            int bar = entry.getKey();
            if (bar < 0 || bar >= score.measures().size() || score.measures().get(bar).cadenceQuarterBeats() != 0
                    || bar == 0 && score.openingPickup()) continue;
            var line = line(entry.getValue(), rests.getOrDefault(bar, List.of()));
            if (line.isEmpty()) continue;
            var head = line.get(0);
            var inner = line.subList(1, line.size() - 1);
            if (inner.stream().allMatch(n -> n.beamCount() == 1)) {
                if (head.beamCount() == 0 && head.stemDirection() > 0) split = true;
                if (inner.stream().anyMatch(n -> n.stemDirection() < 0)) moving = true;
            }
            candidates.add(line);
        }
        // Require independent evidence for both stems before treating a
        // partially merged chord as separate voices.
        if (!split || !moving || candidates.size() < 3) return;
        for (var line : candidates) {
            if (line.stream().anyMatch(result::containsKey)) continue;
            for (int i = 0; i < line.size(); i++)
                result.put(line.get(i), new Placement(i == line.size() - 1 ? 1 : .5, i == 0 ? 1 : .5, 2));
        }
        // A split chord may recur where the lower voice continues to
        // the end of the bar. Use only previously resolved copies.
        var copies = new java.util.HashMap<List<Integer>,Integer>();
        for (var line : candidates) {
            if (line.size()<4 || !new Placement(.5,1,2).equals(result.get(line.get(0)))) continue;
            var chord = line.subList(0,line.size()-1);
            if (chord.stream().skip(1).allMatch(n -> new Placement(.5,.5,2).equals(result.get(n))))
                copies.merge(steps(chord),1,Integer::sum);
        }
        if (copies.isEmpty()) return;
        for (var entry : rows.entrySet()) {
            int m=entry.getKey();
            if (m<0 || m>=score.measures().size() || score.measures().get(m).cadenceQuarterBeats()!=0
                    || m==0 && score.openingPickup() || !rests.getOrDefault(m,List.of()).isEmpty()) continue;
            continuation(entry.getValue(),copies,result);
        }
    }

    private static List<Integer> steps(List<ScoreNoteEvent> chord) {
        return chord.stream().map(n -> n.clefBottomDiatonic()+n.staffStep()).toList();
    }

    private static void continuation(List<ScoreNoteEvent> row, Map<List<Integer>,Integer> copies,
            Map<ScoreNoteEvent, Placement> result) {
        if (row.size()<10 || row.size()>12) return;
        var bass=new ArrayList<ScoreNoteEvent>();
        var chord=new ArrayList<ScoreNoteEvent>();
        for (var n:row) {
            if (n.staffCount()!=2 || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor()!=1
                    || n.augmentationDots()!=0 || n.tiedFromPrevious() || n.crossStaffBeam()
                    || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL || n.articulations()!=0) return;
            if (n.staffIndex()==1) bass.add(n);
        }
        if (bass.size()!=4 || bass.stream().anyMatch(n -> n.beamCount()!=1)) return;
        bass.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        float start=bass.get(0).positionInMeasure(), step=(bass.get(3).positionInMeasure()-start)/3;
        if (start>.2f || step<.17f || step>.3f) return;
        for (int i=1;i<3;i++)
            if (Math.abs(bass.get(i).positionInMeasure()-start-i*step)>.15f*step) return;
        int middle=0, up=0, down=0;
        for (var n:row) if (n.staffIndex()==0) {
            float t=(n.positionInMeasure()-start)/step;
            if (Math.abs(t-1)<.12f) chord.add(n);
            else if (n.beamCount()!=1) return;
            else if (Math.abs(t-2)<.12f) middle++;
            else if (Math.abs(t-3)<.12f && n.stemDirection()>0) up++;
            else if (Math.abs(t-3)<.12f && n.stemDirection()<0) down++;
            else return;
        }
        if (middle!=1 || up!=1 || down!=1 || chord.size()<3) return;
        chord.sort(Comparator.comparingInt(ScoreNoteEvent::staffStep).reversed());
        var high=chord.get(0);
        if (high.beamCount()!=0 || high.unbeamedDurationBeats()!=1 || high.stemDirection()!=1
                || chord.get(chord.size()-1).beamCount()!=1 || copies.getOrDefault(steps(chord),0)<2) return;
        for (var n:chord.subList(1,chord.size()-1))
            if (n.stemDirection()==0 && n.beamCount()==0 && n.unbeamedDurationBeats()==1)
                result.putIfAbsent(n,new Placement(.5,.5,2));
    }

    private static List<ScoreNoteEvent> line(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests) {
        if (row.size() < 6 || row.size() > 8) return List.of();
        var bass = new ArrayList<ScoreNoteEvent>();
        var upper = new ArrayList<ScoreNoteEvent>();
        for (var n : row) {
            if (n.staffCount() != 2 || n.tupletDivisor() != 1 || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.augmentationDots() != 0 || n.tiedFromPrevious() || ScoreNoteTiming.grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0 || n.beamCount() > 1
                    || n.beamCount() == 0 && n.unbeamedDurationBeats() != 1) return List.of();
            (n.staffIndex() == 0 ? upper : bass).add(n);
        }
        if (bass.size() != 3) return List.of();
        bass.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        if (bass.get(0).beamCount() != 1 || bass.get(1).beamCount() != 0 || bass.get(2).beamCount() != 1)
            return List.of();
        float start = bass.get(0).positionInMeasure();
        float step = (bass.get(2).positionInMeasure() - start) / 3;
        if (start > .2f || step < .18f || Math.abs(bass.get(1).positionInMeasure() - start - step) > .2 * step)
            return List.of();
        for (var r : rests) {
            float slot = (r.positionInMeasure() - start) / step;
            if (r.staffCount() != 2 || r.staffIndex() != 0 || r.durationBeats() > .5
                    || Math.min(Math.abs(slot), Math.abs(slot - 3)) > .2)
                return List.of();
        }
        upper.sort(Comparator.comparingInt(ScoreNoteEvent::staffStep).reversed());
        for (int i = 0; i < upper.size(); i++) {
            var n = upper.get(i);
            boolean last = i == upper.size() - 1;
            float slot = (n.positionInMeasure() - start) / step;
            if (Math.abs(slot - (last ? 2 : 1)) > .27f
                    || i == 0 && n.stemDirection() < 0
                    || i > 0 && n.staffStep() == upper.get(i - 1).staffStep()
                    || n.leadingRestBeats() != 0 && (last || n.leadingRestBeats() != .5f)
                    || last && (n.stemDirection() >= 0 || n.beamCount() != 1)
                    || !last && n.followingRestBeats() != 0) return List.of();
        }
        return upper;
    }
}
