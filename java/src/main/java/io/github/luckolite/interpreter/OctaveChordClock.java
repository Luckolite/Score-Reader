// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** A stem belongs to the entire octave, even where its flags only touch one mask. */
final class OctaveChordClock {
    private OctaveChordClock() {}

    static Map<ScoreNoteEvent, DottedPianoClock.Slot> complete(ScorePageInterpretation score,
            Map<ScoreNoteEvent, DottedPianoClock.Slot> existing) {
        var result = existing;
        for (var anchor : score.notes()) {
            if (anchor.staffCount() != 2 || anchor.staffIndex() != 1 || anchor.augmentationDots() != 1
                    || anchor.beamCount() != 0 || anchor.unbeamedDurationBeats() != 1
                    || anchor.positionInMeasure() > .13f || anchor.stemDirection() != -1) continue;
            var proposal = resolve(score, anchor);
            if (proposal == null || result != null && proposal.keySet().stream().anyMatch(result::containsKey))
                continue;
            if (result == existing) {
                result = new IdentityHashMap<>();
                if (existing != null) result.putAll(existing);
            }
            result.putAll(proposal);
        }
        return result;
    }

    private static Map<ScoreNoteEvent, DottedPianoClock.Slot> resolve(
            ScorePageInterpretation score, ScoreNoteEvent anchor) {
        for (var rest : score.rests())
            if (rest.measureIndex() == anchor.measureIndex() && rest.staffIndex() == 1) return null;
        var lane = new ArrayList<ScoreNoteEvent>();
        boolean opposite = false;
        for (var n : score.notes()) {
            if (n.measureIndex() != anchor.measureIndex()) continue;
            if (n.staffCount() != 2) return null;
            if (n.staffIndex() == 0) {
                if (Math.abs(n.positionInMeasure() - anchor.positionInMeasure()) < .02f
                        && n.augmentationDots() == 1 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1
                        && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.tupletDivisor() == 1
                        && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && !n.tiedFromPrevious()
                        && (n.articulations() & NoteOrnament.GRACE) == 0)
                    opposite = true;
                continue;
            }
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.crossStaffBeam() || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || (n.articulations() & NoteOrnament.GRACE) != 0 || n.tupletDivisor() != 1
                    || n.tiedFromPrevious() || n.unbeamedDurationBeats() > 1 || n.beamCount() > 2) return null;
            lane.add(n);
        }
        if (!opposite || lane.size() < 6 || lane.size() > 12) return null;
        lane.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var attacks = new ArrayList<List<ScoreNoteEvent>>();
        for (var n : lane) {
            int last = attacks.size() - 1;
            if (last < 0 || n.positionInMeasure() - attacks.get(last).get(0).positionInMeasure() > .015f)
                attacks.add(new ArrayList<>());
            attacks.get(attacks.size() - 1).add(n);
        }
        var first = attacks.get(0);
        if (first.size() != 2 || !first.contains(anchor)
                || first.stream().anyMatch(n -> n.augmentationDots() != 1 || n.stemDirection() != -1)
                || first.stream().noneMatch(n -> n.beamCount() > 0)) return null;
        // Independent upper-staff dots confirm a dotted quarter. Each interior attack
        // must show an eighth flag. Only accept a full bar with a supported final value.
        int last = attacks.size() - 1;
        double closing = 4 - 1.5 - .5 * (last - 1);
        if (closing != 1 && closing != .5) return null;
        float x = attacks.get(1).get(0).positionInMeasure();
        float end = attacks.get(last).get(0).positionInMeasure();
        float pulse = (end - x) / (last - 1);
        if (!(pulse > .05f && x - anchor.positionInMeasure() >= 2.25f * pulse
                && x - anchor.positionInMeasure() <= 4.5f * pulse && 1 - end >= closing * pulse)) return null;
        var result = new IdentityHashMap<ScoreNoteEvent, DottedPianoClock.Slot>();
        int octaves = 0;
        for (int i = 0; i <= last; i++) {
            var column = attacks.get(i);
            var head = column.get(0);
            if (column.size() > 2) return null;
            if (column.size() == 2) {
                var other = column.get(1);
                if (Math.abs(head.staffStep() - other.staffStep()) != 7
                        || head.stemDirection() * other.stemDirection() < 0) return null;
                octaves++;
            }
            if (i > 0) {
                if (Math.abs(head.positionInMeasure() - x - (i - 1) * pulse) > .28f * pulse
                        || column.stream().anyMatch(n -> n.augmentationDots() != 0 || n.beamCount() > 1))
                    return null;
                if (i < last || closing == .5) {
                    if (column.stream().noneMatch(n -> n.beamCount() == 1 && n.stemDirection() == -1))
                        return null;
                } else if (column.size() != 1 || head.stemDirection() != 0) return null;
            }
            var slot = new DottedPianoClock.Slot(i == 0 ? 0 : 1.5 + (i - 1) * .5,
                    i == 0 ? 1.5 : i == last ? closing : .5);
            for (var note : column) result.put(note, slot);
        }
        return octaves >= 2 ? result : null;
    }
}
