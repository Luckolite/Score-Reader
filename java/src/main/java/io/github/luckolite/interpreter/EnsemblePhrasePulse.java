// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import io.github.luckolite.interpreter.GrandStaffPulseClock.Placement;

/** A second part can confirm the rhythm of a moving voice over a whole-note pedal. */
final class EnsemblePhrasePulse {
    private EnsemblePhrasePulse() {}

    static void place(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests, Map<ScoreNoteEvent, Placement> out) {
        if (row.size() < 9 || row.size() > 256 || row.get(0).staffCount() < 3) return;
        int count = row.get(0).staffCount();
        var parts = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var n : row) {
            if (n.staffCount() != count) return;
            parts.computeIfAbsent(n.staffIndex(), k -> new ArrayList<>()).add(n);
        }
        for (var r : rests) parts.remove(r.staffIndex());
        parts.values().removeIf(p -> p.size() < 4 || p.size() > 16 || p.stream().anyMatch(n ->
                n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.crossStaffBeam() || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0));
        for (var part : parts.values()) part.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        for (var e : parts.entrySet()) {
            var line = new ArrayList<>(e.getValue());
            if (!line.removeIf(n -> n.unbeamedDurationBeats() == 4 && n.beamCount() == 0
                    && n.stemDirection() == 0 && n.positionInMeasure() < .25f)
                    || line.size() + 1 != e.getValue().size() || line.size() < 4) continue;
            for (int dir : new int[]{-1, 1}) {
                var peer = parts.get(e.getKey() + dir);
                if (peer == null) continue;
                if (mirror(line, peer, out) || response(line, peer, parts, out)) break;
            }
        }
    }

    private static boolean mirror(List<ScoreNoteEvent> line, List<ScoreNoteEvent> peer,
            Map<ScoreNoteEvent, Placement> out) {
        if (peer.size() < line.size() || peer.size() > line.size() + 1 || !complete(peer)) return false;
        int shift = line.get(0).staffStep() - peer.get(0).staffStep();
        double beat = 0;
        int i = 0;
        var plan = new java.util.IdentityHashMap<ScoreNoteEvent, Placement>();
        for (var p : peer) {
            double value = duration(p);
            if (i < line.size() && aligned(line.get(i), p)) {
                var n = line.get(i++);
                if (n.staffStep() - p.staffStep() != shift || duration(n) != value
                        && !(i == 1 && value == 2 && duration(n) == 3 && n.stemDirection() != 0)) return false;
                plan.put(n, new Placement(beat, value, 4));
            } else if (i == 0 || i == line.size() || value > .5) return false;
            beat += value;
        }
        if (i != line.size()) return false;
        out.putAll(plan);
        return true;
    }

    // The answering phrase and its neighbor start on an independently closed
    // part's sustained attack and repeat the rhythm that precedes that attack.
    private static boolean response(List<ScoreNoteEvent> line, List<ScoreNoteEvent> peer,
            Map<Integer, List<ScoreNoteEvent>> parts, Map<ScoreNoteEvent, Placement> out) {
        int size = line.size();
        if (line.get(0).positionInMeasure() < .38f || line.get(size - 1).positionInMeasure() < .82f
                || line.stream().mapToDouble(EnsemblePhrasePulse::duration).sum() != 2) return false;
        var echo = peer;
        if (echo.size() != size) return false;
        int shift = line.get(0).staffStep() - echo.get(0).staffStep();
        for (int i = 0; i < size; i++) {
            var n = line.get(i);
            var p = echo.get(i);
            if (!aligned(n, p) || n.staffStep() - p.staffStep() != shift || n.beamCount() < 1
                    || n.beamCount() != p.beamCount() || n.augmentationDots() != 0 || p.augmentationDots() != 0
                    || i > 0 && n.positionInMeasure() - line.get(i - 1).positionInMeasure() < .03) return false;
        }
        outer: for (var part : parts.values()) {
            if (part.size() != size + 1 || !aligned(part.get(size), line.get(0))
                    || duration(part.get(size)) != 2 || !complete(part)) continue;
            for (int i = 0; i < size; i++) if (duration(part.get(i)) != duration(line.get(i))) continue outer;
            double beat = 2;
            for (int i = 0; i < size; i++) {
                var placement = new Placement(beat, duration(line.get(i)), 4);
                out.put(line.get(i), placement);
                out.put(echo.get(i), placement);
                beat += placement.duration();
            }
            return true;
        }
        return false;
    }

    private static boolean complete(List<ScoreNoteEvent> row) {
        double beats = 0;
        float x = -1;
        if (row.get(0).positionInMeasure() > .25f) return false;
        for (var n : row) {
            if (n.positionInMeasure() - x < .03) return false;
            beats += duration(n);
            x = n.positionInMeasure();
        }
        return beats == 4;
    }

    private static boolean aligned(ScoreNoteEvent a, ScoreNoteEvent b) {
        return Math.abs(a.positionInMeasure() - b.positionInMeasure()) <= .022;
    }

    private static double duration(ScoreNoteEvent n) {
        return ScoreNoteTiming.writtenDurationBeats(n);
    }
}
