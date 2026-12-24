// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Check uncertain written lengths against independent attacks in the other hand. */
final class AlignedStaffDurations {
    private AlignedStaffDurations() {}

    private static final class Column {
        final float x;
        final List<Integer> members = new ArrayList<>();
        ScoreNoteEvent longest;
        int stem;
        boolean mixed;
        double at;
        double length;

        Column(float x) { this.x = x; }

        boolean add(ScoreNoteEvent n, int i) {
            if (n.stemDirection() != 0) {
                if (stem != 0 && stem != n.stemDirection()) return false;
                stem = n.stemDirection();
            }
            double value = ScoreNoteTiming.writtenDurationBeats(n);
            mixed |= longest != null && value != length;
            if (value > length) {
                longest = n;
                length = value;
            }
            members.add(i);
            return value > 0;
        }
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score) {
        var notes = score.notes();
        if (notes.size() < 6 || notes.stream().noneMatch(n -> n.staffCount() == 2)) return score;
        var rows = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            rows.computeIfAbsent(n.measureIndex(), ignored -> new ArrayList<>()).add(i);
        }
        if (score.openingPickup()) rows.remove(0);
        var rests = new HashMap<Integer, List<ScoreRestEvent>>();
        for (var r : score.rests()) rests.computeIfAbsent(r.measureIndex(), k -> new ArrayList<>()).add(r);
        var changes = new HashMap<Integer, ScoreNoteEvent>();
        for (var entry : rows.entrySet()) {
            int m = entry.getKey();
            if (notes.get(entry.getValue().get(0)).staffCount() != 2 || entry.getValue().size() < 6 || entry.getValue().size() > 64) continue;
            double span = 4;
            int latest = -1;
            for (var meter : score.meterChanges()) if (meter.measureIndex() <= m && meter.measureIndex() > latest) {
                latest = meter.measureIndex();
                span = 4.0 * meter.numerator() / meter.denominator();
            }
            check(notes, entry.getValue(), rests.getOrDefault(m, List.of()), span, changes);
        }
        if (changes.isEmpty()) return score;
        var blocked = new BitSet();
        for (var group : score.beamSource().resolve().groups())
            for (var c : group.columns()) for (int id : c.owners())
                if (changes.containsKey(id)) blocked.set(notes.get(id).measureIndex());
        var clock = score.clockContextSource();
        for (var group : clock.voiceGroups()) if (group.status() == ScoreClockContextSource.Status.SOURCE_PREMISE)
            for (int id : group.noteIndices()) if (changes.containsKey(id)) blocked.set(notes.get(id).measureIndex());
        for (var v : clock.printedValues())
            if (changes.containsKey(v.noteIndex()) && v.status() == ScoreClockContextSource.Status.SOURCE_PREMISE)
                blocked.set(v.measure());
        changes.entrySet().removeIf(e -> blocked.get(e.getValue().measureIndex()));
        if (changes.isEmpty()) return score;
        var revised = new ArrayList<>(notes);
        var owners = new ArrayList<Integer>(notes.size());
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        changes.forEach(revised::set);
        return score.withNotes(revised, owners).withClockContextSource(clock.withoutNoteObservations(changes.keySet()));
    }

    private static void check(List<ScoreNoteEvent> notes, List<Integer> ids, List<ScoreRestEvent> rests,
            double span, Map<Integer, ScoreNoteEvent> changes) {
        double tail = 0;
        if (!rests.isEmpty()) {
            if (rests.size() != 2) return;
            var a = rests.get(0);
            var b = rests.get(1);
            if (a.staffCount() != 2 || b.staffCount() != 2 || a.staffIndex() == b.staffIndex()
                    || a.isFullMeasure() || b.isFullMeasure() || a.durationBeats() != b.durationBeats()
                    || Math.abs(a.positionInMeasure() - b.positionInMeasure()) > .022f) return;
            tail = a.durationBeats();
            span -= tail;
        }
        var hands = List.of(new ArrayList<Column>(), new ArrayList<Column>());
        ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        for (int i : ids) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1 || n.crossStaffBeam() || n.tupletDivisor() != 1
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ScoreNoteTiming.grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0
                    || n.leadingRestBeats() != 0) return;
            var hand = hands.get(n.staffIndex());
            float x = n.positionInMeasure();
            if (hand.isEmpty() || x - hand.get(hand.size() - 1).x >= .018f) hand.add(new Column(x));
            if (!hand.get(hand.size() - 1).add(n, i)) return;
        }
        int mixed = 0;
        double[] totals = new double[2];
        for (int h = 0; h < 2; h++) {
            var hand = hands.get(h);
            if (hand.size() < 2) return;
            var last = hand.get(hand.size() - 1);
            for (var r : rests) if (r.positionInMeasure() <= last.x) return;
            for (var c : hand) {
                for (int i : c.members) if (notes.get(i).followingRestBeats() != (c == last ? tail : 0)) return;
                c.at = totals[h];
                totals[h] += c.length;
                if (c.mixed) mixed++;
            }
        }
        var a = hands.get(0);
        var b = hands.get(1);
        if (mixed == 1 && totals[0] == span && totals[1] == span) {
            // Require both ends of the chord to land on independent boundaries.
            for (int h = 0; h < 2; h++) for (var c : hands.get(h)) if (c.mixed) {
                if (c.members.size() < 3 || c.stem == 0 || c.longest.beamCount() != 0 || c.length < 1) return;
                boolean start = false, end = c.at + c.length == span;
                float right = 1;
                for (var boundary : hands.get(h)) if (boundary.at == c.at + c.length) right = boundary.x;
                for (var other : hands.get(1 - h)) {
                    if (other.at == c.at && Math.abs(other.x - c.x) < .025f) start = true;
                    if (other.at == c.at + c.length && Math.abs(other.x - right) < .04f) end = true;
                }
                if (!start || !end) return;
                for (int i : c.members) {
                    var n = notes.get(i);
                    if (ScoreNoteTiming.writtenDurationBeats(n) == c.length) continue;
                    if (n.beamCount() > 1 || n.augmentationDots() != 0 || n.tiedFromPrevious()) return;
                }
                for (int i : c.members) {
                    var n = notes.get(i);
                    if (ScoreNoteTiming.writtenDurationBeats(n) != c.length)
                        changes.put(i, n.withBeamDotsAndStem(0, c.longest.augmentationDots(),
                                n.stemDirection(), c.longest.unbeamedDurationBeats()));
                }
            }
        } else if (mixed == 0 && tail == 0 && Math.abs(a.size() - b.size()) == 1 && Math.max(a.size(), b.size()) == 2 * span) {
            if (a.size() > b.size()) skippedEighth(a, b, changes);
            else skippedEighth(b, a, changes);
        } else if (mixed == 0 && a.size() == b.size() && a.size() >= 4) {
            for (int i = 0; i < a.size(); i++) if (Math.abs(a.get(i).x - b.get(i).x) > .022f) return;
            for (int h = 0; h < 2; h++) {
                if (totals[h] != span) continue;
                var good = hands.get(h);
                var bad = hands.get(1 - h);
                if (regular(good, bad, totals[1 - h] - span)) {
                    for (int i = 0; i < good.size(); i++) if (good.get(i).length != bad.get(i).length)
                        for (int id : bad.get(i).members) {
                            var n = notes.get(id);
                            changes.put(id, n.withBeamAndStem(good.get(i).longest.beamCount(), n.stemDirection(), 0));
                        }
                    return;
                }
            }
        }
    }

    // A single isolated flag can be the end of a slur crossing a stem.
    // Require every attack to agree with an independent, complete grid,
    // and a reversal of stems after the double-width interval.
    private static void skippedEighth(List<Column> full, List<Column> sparse,
            Map<Integer, ScoreNoteEvent> changes) {
        int count = full.size();
        if (count < 6 || sparse.size() != count - 1) return;
        int held = -1;
        for (int i = 0, j = 0; i < count; i++) {
            var a = full.get(i);
            if (a.length != .5 || a.stem == 0 || i > 0 && a.x - full.get(i - 1).x < .5 / count) return;
            if (j >= sparse.size()) return;
            var b = sparse.get(j);
            if (b.members.size() != 1 || b.stem == 0 || b.length != .5) return;
            if (Math.abs(a.x - b.x) <= .018) j++;
            else {
                if (held != -1 || j < 2 || j + 1 >= sparse.size()) return;
                held = j - 1;
            }
        }
        if (held < 0) return;
        var c = sparse.get(held);
        var n = c.longest;
        if (n.tiedFromPrevious() || n.boundaryTies() != 0 || n.beamCount() != 1
                || c.stem != sparse.get(held - 1).stem || c.stem == sparse.get(held + 1).stem
                || sparse.get(held + 1).x - c.x < 1.55 / count) return;
        changes.put(c.members.get(0), n.withBeamAndStem(0, c.stem, 1));
    }

    // A continuous run has the same attacks in both hands. A lost beam
    // doubles one value. A separate flagged chord can hide the excess
    // when it is misread as part of the run, so check its gap and owners.
    private static boolean regular(List<Column> good, List<Column> bad, double excess) {
        double width = good.get(0).length;
        if (width != .25 && width != .5) return false;
        int count = good.size();
        boolean closing = good.get(count - 1).length == width * 2 && width == .25
                && good.get(count - 1).members.size() >= 2 && bad.get(count - 1).members.size() >= 2;
        int run = closing ? count - 1 : count;
        if (run < 4 || run % 2 != 0 || excess != (closing ? 0 : width)) return false;
        double step = (good.get(run - 1).x - good.get(0).x) / (run - 1);
        int wrong = 0;
        for (int i = 0; i < count; i++) {
            var a = good.get(i);
            var b = bad.get(i);
            if (a.stem == 0 || b.stem == 0 || a.longest.augmentationDots() != 0 || b.longest.augmentationDots() != 0)
                return false;
            if (i == run) {
                if (b.length != width || a.x - good.get(i - 1).x < 1.35 * step) return false;
            } else {
                if (a.length != width || a.stem != good.get(0).stem || b.stem != bad.get(0).stem
                        || a.members.size() != 1 || b.members.size() != 1
                        || i > 0 && Math.abs(a.x - good.get(i - 1).x - step) > .23 * step) return false;
                if (b.length != width) {
                    if (b.length != width * 2) return false;
                    wrong++;
                }
            }
        }
        return wrong == 1;
    }
}
