// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Read a beamed three-against-two figure on independent stem clocks. */
final class InterleavedDivisions {
    private InterleavedDivisions() {}

    static void place(ScorePageInterpretation score, Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (score.meterChanges().size() != 1 || score.openingPickup() || score.rests().isEmpty()) return;
        var meter = score.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.denominator() != 4 || meter.numerator() < 2 || meter.numerator() > 5)
            return;
        var notes = score.notes();
        var source = score.beamSource();
        if (source.groups().isEmpty() || source.noteOrigins().size() != notes.size()
                || notes.stream().noneMatch(n -> n.tupletDivisor() == 3)) return;
        var thirds = new HashSet<Integer>();
        var sections = new HashSet<Integer>();
        groups: for (var g : source.resolve().groups()) {
            if (g.columns().size() != 3 || !g.source().hooks().isEmpty() || g.bridgeMask(0) != 1 || g.bridgeMask(1) != 1)
                continue;
            ScoreNoteEvent first = null;
            int count = 0;
            for (var c : g.columns()) {
                if (!c.usable() || c.owners().size() != 1 || c.source().members().size() != 1) continue groups;
                var n = notes.get(c.owners().get(0));
                if (first == null) first = n;
                if (n.beamCount() != 1 || n.augmentationDots() != 0 || n.stemDirection() != first.stemDirection()
                        || n.measureIndex() != first.measureIndex() || n.staffIndex() != first.staffIndex()) continue groups;
                if (n.tupletDivisor() == 3) count++;
            }
            if (count == 1 || first == null || first.staffCount() != 2) continue;
            if (count >= 2) sections.add(2 * first.measureIndex() + first.staffIndex());
            for (var c : g.columns()) thirds.add(c.owners().get(0));
        }
        if (sections.isEmpty()) return;
        var gaps = new HashMap<Integer, List<ScoreRestEvent>>();
        for (var r : score.rests()) {
            int section = 2 * r.measureIndex() + r.staffIndex();
            if (sections.contains(section)) gaps.computeIfAbsent(section, key -> new ArrayList<>()).add(r);
        }
        if (gaps.isEmpty()) return;
        var rows = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            int section = 2 * n.measureIndex() + n.staffIndex();
            if (gaps.containsKey(section)) rows.computeIfAbsent(section, key -> new ArrayList<>()).add(i);
        }
        for (var row : rows.entrySet()) {
            int bar = row.getKey() / 2;
            if (bar < 0 || bar >= score.measures().size() || score.measures().get(bar).cadenceQuarterBeats() != 0) continue;
            var rests = gaps.get(row.getKey());
            if (rests.size() > 2 || rests.stream().anyMatch(r -> r.staffCount() != 2
                    || r.kind() != ScoreRestEvent.Kind.LITERAL)) continue;
            resolve(notes, row.getValue(), thirds, rests, meter.numerator(), out);
        }
    }
    private record Attack(ScoreNoteEvent note, int onset, int ticks) {}

    private static List<Attack> line(List<ScoreNoteEvent> notes, List<Integer> ids, Set<Integer> thirds,
                                     List<ScoreRestEvent> rests, int span) {
        ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        int total = 0;
        var attacks = new ArrayList<Attack>();
        for (int id : ids) {
            var n = notes.get(id);
            double ticks = thirds.contains(id) ? 4 : 12 * ScoreNoteTiming.writtenDurationBeats(n);
            if (ticks < 3 || ticks > 12 || ticks != Math.rint(ticks)) return List.of();
            if (!attacks.isEmpty() && n.positionInMeasure()
                    - attacks.get(attacks.size() - 1).note.positionInMeasure() <= .012) return List.of();
            attacks.add(new Attack(n, total, (int) ticks));
            total += (int) ticks;
        }
        int gap = 12 * span - total;
        if (gap == 0 || attacks.isEmpty()) return attacks;
        if (gap < 0 || gap % 3 != 0 || gap > 6 && attacks.size() != 1) return List.of();
        // Accept only one gap, located independently by every rest on the staff.
        int start = -1;
        for (var r : rests) {
            int i = 0;
            while (i < attacks.size() && attacks.get(i).note.positionInMeasure() < r.positionInMeasure()) i++;
            if (i == 0 || start >= 0 && i != start) return List.of();
            start = i;
        }
        for (int i = start; i < attacks.size(); i++) {
            var a = attacks.get(i);
            attacks.set(i, new Attack(a.note, a.onset + gap, a.ticks));
        }
        return attacks;
    }

    private static void resolve(List<ScoreNoteEvent> notes, List<Integer> row, Set<Integer> thirds,
            List<ScoreRestEvent> rests, int span, Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        var up = new ArrayList<Integer>();
        var down = new ArrayList<Integer>();
        for (int i : row) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.stemDirection() == 0 || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 && n.tupletDivisor() != 3
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam() || ScoreNoteTiming.grace(n)
                    || n.tupletDivisor() != 1 && (n.tupletDivisor() != 3 || n.tupletNormalNotes() != 2 || !thirds.contains(i))
                    || out.containsKey(n)) return;
            (n.stemDirection() > 0 ? up : down).add(i);
        }
        if (up.size() > 4 * span || down.size() > 4 * span) return;
        var a = line(notes, up, thirds, rests, span);
        var b = line(notes, down, thirds, rests, span);
        if (a.isEmpty() || b.isEmpty()) return;
        int aligned = 0;
        for (var upper : a) for (var lower : b) {
            double dx = upper.note.positionInMeasure() - lower.note.positionInMeasure();
            if (upper.onset == lower.onset) {
                if (Math.abs(dx) > .012 || upper.note.staffStep() - lower.note.staffStep() < 2) return;
                aligned++;
            } else if (Math.abs(dx) <= .012 || dx * (upper.onset - lower.onset) <= 0) return;
        }
        // A rest beginning exactly with a sounding note can supply an anchor too.
        if (aligned == 1 && rests.size() == 1) {
            float x = rests.get(0).positionInMeasure();
            for (var lane : List.of(a, b)) {
                int end = 0;
                for (var attack : lane) {
                    int gap = end;
                    if (attack.onset > gap && (lane == a ? b : a).stream().anyMatch(other ->
                            other.onset == gap && Math.abs(other.note.positionInMeasure() - x) < .012))
                        aligned++;
                    end = attack.onset + attack.ticks;
                }
            }
        }
        if (aligned < 2 && (Math.min(a.size(), b.size()) != 1 || rests.size() != 2)) return;
        for (var lane : List.of(a, b)) for (var attack : lane)
            out.put(attack.note, new GrandStaffPulseClock.Placement(attack.onset / 12., attack.ticks / 12., span));
    }
}
