// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** Repeated three-eighth openings against a sustained voice in common time. */
final class RepeatedTripletOpening {
    private RepeatedTripletOpening() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange inherited) {
        if (score.openingPickup() || !score.meterChanges().isEmpty()
                || inherited != null && (inherited.numerator() != 4 || inherited.denominator() != 4)) return score;
        var old = score.notes();
        ArrayList<ScoreNoteEvent> edited = null;
        var occupied = new java.util.BitSet();
        for (var rest : score.rests()) {
            if (rest.staffCount() != 2) return score;
            occupied.set(rest.measureIndex() * 2 + rest.staffIndex());
        }
        var lanes = new java.util.HashMap<Integer, List<Integer>>();
        for (int i = 0; i < old.size(); i++) {
            var n = old.get(i);
            if (n.staffCount() != 2) return score;
            if (n.stemDirection() == 1)
                lanes.computeIfAbsent(2 * n.measureIndex() + n.staffIndex(), k -> new ArrayList<>()).add(i);
        }
        for (int hand = 0; hand < 2; hand++) {
            var candidates = new ArrayList<List<Integer>>();
            for (var entry : lanes.entrySet()) {
                int key = entry.getKey();
                if (key % 2 != hand || occupied.get(key)
                        || score.measures().get(key / 2).cadenceQuarterBeats() != 0) continue;
                var lane = entry.getValue();
                if (plausible(old, lane)) candidates.add(lane);
            }
            if (candidates.size() < 2) continue;
            if (edited == null) edited = new ArrayList<>(old);
            for (var lane : candidates) for (int i : lane.subList(0, 3))
                edited.set(i, old.get(i).withTupletRatio(3, 2));
        }
        return edited == null ? score : score.withNotes(edited,
                IntStream.range(0, old.size()).boxed().toList()).withClockContextSource(score.clockContextSource());
    }

    private static boolean plausible(List<ScoreNoteEvent> notes, List<Integer> lane) {
        if (lane.size() < 4 || lane.size() > 8) return false;
        var first = notes.get(lane.get(0));
        float start = first.positionInMeasure();
        float gap = notes.get(lane.get(1)).positionInMeasure() - start;
        if (start > .22f || gap < .04f) return false;
        double beats = 0;
        float prev = -1;
        for (int j = 0; j < lane.size(); j++) {
            var n = notes.get(lane.get(j));
            float x = n.positionInMeasure();
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletDivisor() != 1 || n.crossStaffBeam() || n.beamCount() > 1
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || x - prev < .025f || n.augmentationDots() > 1
                    || j < 3 && n.tiedFromPrevious()) return false;
            if (j < 3 && (n.beamCount() != 1 || n.augmentationDots() != 0)) return false;
            if (j == 3 && n.beamCount() != 0) return false;
            if (n.beamCount() == 0 && n.unbeamedDurationBeats() == 0) return false;
            if (j > 0 && j <= 3 && Math.abs(x - prev - gap) > .18f * gap) return false;
            prev = x;
            beats += (n.beamCount() == 1 ? .5 : n.unbeamedDurationBeats())
                    * (n.augmentationDots() == 0 ? 1 : 1.5);
        }
        if (beats != 4.5) return false;
        for (int i = lane.get(0); i >= 0; i--) {
            var n = notes.get(i);
            if (n.measureIndex() != first.measureIndex()) break;
            if (anchor(first, n)) return true;
        }
        for (int i = lane.get(0) + 1; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != first.measureIndex()) break;
            if (anchor(first, n)) return true;
        }
        return false;
    }

    private static boolean anchor(ScoreNoteEvent first, ScoreNoteEvent other) {
        return other.staffIndex() == first.staffIndex() && other.stemDirection() <= 0
                && Math.abs(first.positionInMeasure() - other.positionInMeasure()) < .025f;
    }
}
