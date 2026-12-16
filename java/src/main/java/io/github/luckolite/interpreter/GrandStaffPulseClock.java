// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Resolve grand-staff pulses from complementary voices and independent chord attacks. */
final class GrandStaffPulseClock {
    private GrandStaffPulseClock() {}

    record Placement(double onset, double duration, float span) {}

    static Map<ScoreNoteEvent, Placement> resolve(ScorePageInterpretation score) {
        if (score.notes().size() < 5) return Map.of();
        var rows = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var n : score.notes()) rows.computeIfAbsent(n.measureIndex(), k -> new ArrayList<>()).add(n);
        var rests = new HashMap<Integer, List<ScoreRestEvent>>();
        for (var r : score.rests()) rests.computeIfAbsent(r.measureIndex(), k -> new ArrayList<>()).add(r);
        var result = new IdentityHashMap<ScoreNoteEvent, Placement>();
        for (var entry : rows.entrySet()) {
            int bar = entry.getKey();
            if (bar == 0 && score.openingPickup()) continue;
            ScoreMeterChange meter = null;
            for (var change : score.meterChanges())
                if (change.measureIndex() <= bar && (meter == null || change.measureIndex() > meter.measureIndex()))
                    meter = change;
            if (meter == null || !compound(meter)) {
                if (!rests.containsKey(bar) && (meter == null || meter.numerator() == meter.denominator() && meter.numerator() <= 4)) {
                    if (score.beamSource().groups().isEmpty()) quarterChords(entry.getValue(), result);
                    halfChords(entry.getValue(), result);
                }
                continue;
            }
            var placements = measure(entry.getValue(), rests.getOrDefault(bar, List.of()), meter.numerator() / 3);
            if (placements != null) result.putAll(placements);
        }
        return result;
    }

    // Four regularly spaced chords, with independent quarter anchors in both hands.
    // A missing anchor, extra attack, rest or recorded beam makes the clock ambiguous.
    // Adjacent seconds are engraved to either side of a stem. When both staves
    // independently fill the bar with two half-note attacks, keep them together.
    private static void halfChords(List<ScoreNoteEvent> notes, Map<ScoreNoteEvent, Placement> result) {
        if (notes.size() < 5 || notes.size() > 16) return;
        int occupied = 0;
        float first = 1, second = 1, endFirst = 0, endSecond = 0;
        for (var n : notes) {
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || n.beamCount() != 0 || n.augmentationDots() != 0 || n.unbeamedDurationBeats() != 2
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.articulations() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) return;
            float x = n.positionInMeasure();
            if (x < .4f) {
                first = Math.min(first, x);
                endFirst = Math.max(endFirst, x);
                occupied |= 1 << n.staffIndex();
            } else {
                second = Math.min(second, x);
                endSecond = Math.max(endSecond, x);
                occupied |= 4 << n.staffIndex();
            }
        }
        if (occupied != 15 || endFirst > .34f || second < .48f || endSecond > .84f
                || second - endFirst < .30f || endFirst - first > .12f || endSecond - second > .12f) return;
        for (var n : notes) result.put(n, new Placement(n.positionInMeasure() < .4f ? 0 : 2, 2, 4));
    }

    private static void quarterChords(List<ScoreNoteEvent> notes, Map<ScoreNoteEvent, Placement> result) {
        if (notes.size() < 12 || notes.size() > 32) return;
        notes.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        float first = notes.get(0).positionInMeasure();
        float spacing = (notes.get(notes.size() - 1).positionInMeasure() - first) / 3;
        if (first > .3f || spacing < .17f || spacing > .29f || 1 - first - 3 * spacing > spacing) return;
        int start = 0, opposed = 0, upper = 0;
        for (int beat = 0; beat < 4; beat++) {
            if (start == notes.size()) return;
            float x = notes.get(start).positionInMeasure();
            if (Math.abs(x - first - spacing * beat) > spacing * .16f) return;
            int up = 0, down = 0, treble = 0;
            boolean quarter = false, flagged = false;
            while (start < notes.size() && notes.get(start).positionInMeasure() - x <= .022f) {
                var n = notes.get(start++);
                if (n.staffCount() != 2 || n.stemDirection() == 0 || n.augmentationDots() != 0
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.beamCount() > 3
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || (n.articulations() & NoteOrnament.GRACE) != 0
                        || NoteOrnament.tremoloBeams(n.articulations()) != 0) return;
                if (n.beamCount() == 0) {
                    if (ScoreNoteTiming.writtenDurationBeats(n) != 1) return;
                    quarter = true;
                } else {
                    if (n.staffIndex() == 0) return;
                    flagged = true;
                }
                if (n.staffIndex() == 0) treble++;
                else if (n.stemDirection() > 0) up++;
                else down++;
            }
            if (!quarter || up + down < 2 || up == 1 || down == 1) return;
            if (up > 0 && down > 0) opposed++;
            else if (flagged) return;
            if (treble > 0) upper++;
        }
        if (start != notes.size() || opposed < 2 || upper < 3) return;
        for (var n : notes)
            result.put(n, new Placement(Math.round((n.positionInMeasure() - first) / spacing), 1, 4));
    }

    private static boolean compound(ScoreMeterChange m) {
        return m.denominator() == 8 && m.numerator() >= 6 && m.numerator() <= 12 && m.numerator() % 3 == 0;
    }

    private static Map<ScoreNoteEvent, Placement> measure(
            List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests, int pulses) {
        if (notes.size() < 5 * pulses || notes.size() > 16 * pulses || rests.size() > pulses) return null;
        var columns = new ArrayList<List<ScoreNoteEvent>>();
        notes.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        for (var n : notes) {
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor() != 1
                    || n.crossStaffBeam() || n.beamCount() > 2 || n.augmentationDots() > 1
                    || n.leadingRestBeats() != 0
                    || (n.articulations() & NoteOrnament.GRACE) != 0
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return null;
            if (columns.isEmpty() || n.positionInMeasure() - x(columns.get(columns.size() - 1)) > .018f)
                columns.add(new ArrayList<>());
            columns.get(columns.size() - 1).add(n);
        }
        int count = columns.size();
        if (count != 3 * pulses || x(columns.get(0)) > .20f || x(columns.get(count - 1)) < .76f)
            return null;
        float span = pulses * 1.5f;
        var result = new IdentityHashMap<ScoreNoteEvent, Placement>();
        int used = 0;
        for (int i = 0; i < count; i += 3) {
            var start = columns.get(i);
            var inner = columns.get(i + 1);
            var end = columns.get(i + 2);
            float next = i + 3 == count ? 1 : x(columns.get(i + 3));
            float size = next - x(start);
            if (size * pulses < .60f || size * pulses > 1.30f
                    || x(inner) - x(start) < .23f * size || x(end) - x(inner) < .12f * size
                    || next - x(end) < .14f * size) return null;
            boolean gap = false;
            for (var r : rests) {
                if (r.positionInMeasure() <= x(start) || r.positionInMeasure() >= x(inner)) continue;
                if (gap || r.staffIndex() != 0 || r.staffCount() != 2 || r.durationBeats() != .25) return null;
                gap = true;
                used++;
            }
            double beat = i * .5;
            // An eighth and a printed sixteenth rest occupy the same time as a dotted eighth.
            // The next attack divides the last eighth of the bass quarter in half.
            boolean melody = false, bass = false, bassQuarter = false, held = false;
            boolean bassUp = false, bassDown = false;
            for (var n : start) {
                if (n.followingRestBeats() != 0 && !(gap && n.staffIndex() == 0 && n.beamCount() == 1
                        && n.followingRestBeats() == .25f)) return null;
                double length = ScoreNoteTiming.writtenDurationBeats(n);
                if (n.staffIndex() == 1) {
                    if (length == 1) {
                        bassQuarter = true;
                        bassUp |= n.stemDirection() == 1;
                        bassDown |= n.stemDirection() == -1;
                    }
                    else if (length == 1.5 && n.stemDirection() == -1) held = true;
                    else if (length != .25 || n.stemDirection() == 0) return null;
                } else if (length == (gap ? .5 : .75)) melody = true;
                else if (length != 1 && length != 1.5) return null;
            }
            if (!melody || !bassQuarter || held && !bassUp) return null;
            for (var n : start) {
                double d = ScoreNoteTiming.writtenDurationBeats(n);
                if (n.staffIndex() == 1 && d == .25) {
                    // An isolated short value cannot own a second clock on the same shaft.
                    if (n.stemDirection() == 1 ? !bassUp : !bassDown) return null;
                    d = 1;
                }
                result.put(n, new Placement(beat, d, span));
            }
            for (var n : inner) {
                if (n.followingRestBeats() != 0 || n.staffIndex() != 0
                        || n.augmentationDots() != 0
                        || n.beamCount() != 2 && !(gap && n.beamCount() == 1)) return null;
                result.put(n, new Placement(beat + .75, .25, span));
            }
            boolean treble = false;
            for (var n : end) {
                if (n.staffIndex() == 1) {
                    if (held && n.stemDirection() != 1) return null;
                    bass = true;
                } else treble = true;
                if (n.followingRestBeats() != 0) return null;
                double length = ScoreNoteTiming.writtenDurationBeats(n);
                // A same-direction bass reattack on the next pulse bounds a missing flag.
                if (length != .5 && !(length == 1 && n.staffIndex() == 1 && !held
                        && i + 3 < count && n.stemDirection() != 0
                        && columns.get(i + 3).stream().anyMatch(nextNote -> nextNote.staffIndex() == 1
                                && nextNote.stemDirection() == n.stemDirection()))) return null;
                result.put(n, new Placement(beat + 1, .5, span));
            }
            if (!treble || !bass) return null;
        }
        return used == rests.size() ? result : null;
    }

    private static float x(List<ScoreNoteEvent> column) {
        return column.get(0).positionInMeasure();
    }
}
