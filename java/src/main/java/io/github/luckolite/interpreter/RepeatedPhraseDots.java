// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** A single extra dot can collapse separate terminal attacks onto one beat.
 * Require an independent, complete statement of the same transposed phrase. */
final class RepeatedPhraseDots {
    private RepeatedPhraseDots() {}
    private record Lane(int bar, int staff) {}
    private record Pattern(List<Integer> steps, List<Float> lengths) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score) {
        if (score.openingPickup() || score.meterChanges().size() != 1
                || score.notes().size() < 8 || score.notes().size() > 4096) return score;
        var meter = score.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.denominator() != 4) return score;
        boolean dotted = false;
        for (var n : score.notes()) if (n.augmentationDots() == 1) { dotted = true; break; }
        if (!dotted) return score;
        var lanes = new HashMap<Lane, List<Integer>>();
        var notes = score.notes();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            lanes.computeIfAbsent(new Lane(n.measureIndex(), n.staffIndex()), k -> new ArrayList<>()).add(i);
        }
        for (var rest : score.rests()) lanes.remove(new Lane(rest.measureIndex(), rest.staffIndex()));
        var clean = new java.util.HashSet<Pattern>();
        var candidates = new HashMap<Integer, Pattern>();
        for (var ids : lanes.values()) {
            if (ids.size() < 4 || ids.size() > 16) continue;
            var first = notes.get(ids.get(0));
            if (score.measures().get(first.measureIndex()).cadenceQuarterBeats() != 0) continue;
            float previous = -1, total = 0;
            int dot = -1;
            var steps = new ArrayList<Integer>();
            var lengths = new ArrayList<Float>();
            for (int i : ids) {
                var n = notes.get(i);
                if (n.positionInMeasure() - previous < .055f || n.staffCount() != first.staffCount()
                        || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.tiedFromPrevious()
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.stemDirection() == 0
                        || n.augmentationDots() > 1 || n.beamCount() > 2) break;
                if (n.augmentationDots() == 1) {
                    if (dot >= 0 || n.unbeamedDurationBeats() != 1) break;
                    dot = i;
                }
                float duration = n.unbeamedDurationBeats();
                if (duration == 0 && n.beamCount() > 0) duration = 1f / (1 << n.beamCount());
                if (duration <= 0) break;
                previous = n.positionInMeasure();
                total += duration;
                steps.add(n.staffStep() - first.staffStep());
                lengths.add(duration);
            }
            if (steps.size() != ids.size() || total != meter.numerator()
                    || steps.stream().distinct().count() < 3) continue;
            var pattern = new Pattern(steps, lengths);
            if (dot < 0) clean.add(pattern);
            else candidates.put(dot, pattern);
        }
        candidates.values().removeIf(pattern -> !clean.contains(pattern));
        if (candidates.isEmpty()) return score;
        var edited = new ArrayList<>(notes);
        for (int i : candidates.keySet()) edited.set(i, notes.get(i).withoutAugmentationDots());
        return new ScorePageInterpretation(score.measures(), edited, score.firstMeasureNumber(),
                score.keyChanges(), score.tempoChanges(), score.meterChanges(), score.rests(),
                score.techniqueChanges(), score.dynamicChanges(), score.playbackDirections(),
                score.expressiveEvents(), score.slurSource(), score.openingPickup(), score.tremoloSource(),
                score.multiRestGroups(), score.beamSource(),
                score.clockContextSource().withoutNoteObservations(candidates.keySet()));
    }
}
