// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Recover isolated flags from literal rests that account for the complete bar. */
final class RestSeparatedAttacks {
    private RestSeparatedAttacks() {}

    static boolean place(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests, int span,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (span < 2 || span > 4 || row.isEmpty() || row.size() > 32 || rests.size() > 48) return false;
        int hand = row.get(0).staffIndex();
        boolean paired = false;
        int dots = 0;
        for (var n : row) {
            dots += n.augmentationDots();
            if (n.staffCount() != 2 || n.crossStaffBeam() || dots > 1
                    || n.tiedFromPrevious() || ScoreNoteTiming.grace(n) || out.containsKey(n)) return false;
            paired |= hand != n.staffIndex();
        }
        if (paired) return dots == 0 && accompaniment(row, rests, span, out);
        var notes = new ArrayList<>(row);
        notes.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        if (notes.get(0).positionInMeasure() > .18) return false;
        var gaps = new ArrayList<List<ScoreRestEvent>>();
        for (var n : notes) {
            if (n.tupletDivisor() != 1 || n.leadingRestBeats() != 0 || n.beamCount() < 1
                    || n.beamCount() > 3) return false;
            gaps.add(new ArrayList<>());
        }
        double unit = .5;
        int shortest = 0;
        for (var r : rests) {
            if (r.staffIndex() != hand) continue;
            if (r.kind() != ScoreRestEvent.Kind.LITERAL) return false;
            int i = 0;
            while (i < notes.size() && notes.get(i).positionInMeasure() <= r.positionInMeasure()) i++;
            if (i == 0) return false;
            // A flag touching the stem can also be classified as a short rest.
            double start = notes.get(i-1).positionInMeasure();
            double end = i == notes.size() ? 1 : notes.get(i).positionInMeasure();
            if (r.positionInMeasure()-start < Math.min(.032, (end-start)*.18)) continue;
            gaps.get(i-1).add(r);
            if (r.durationBeats() < unit) {
                unit = r.durationBeats();
                shortest = 0;
            }
            if (r.durationBeats() == unit) shortest++;
        }
        if (unit != .125 && unit != .25) return false;
        int beams = unit == .125 ? 3 : 2;
        double[] times = new double[notes.size()];
        double t = 0;
        boolean regular = notes.size() >= 4 && shortest*2 >= notes.size() && span == notes.size()*unit*2;
        // An isolated dot can be a flag artifact. Disregard it only when every
        // attack has the same written rest sequence on an exact subdivision.
        if (dots > 0 && (regular || notes.size() < 4 || shortest != notes.size())) return false;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            var gap = gaps.get(i);
            if (regular) {
                if (Math.abs(n.positionInMeasure()-notes.get(0).positionInMeasure()-t/span) > .03
                        || gap.size() > 1 || !gap.isEmpty() && gap.get(0).durationBeats() > 2*unit)
                    return false;
                times[i] = t;
                t += 2*unit;
                continue;
            }
            if (gap.isEmpty() || Math.abs(n.beamCount()-beams) > 1
                    || i > 0 && Math.abs(n.positionInMeasure()-t/span) > .095) return false;
            gap.sort(Comparator.comparingDouble(ScoreRestEvent::positionInMeasure));
            if (gap.get(0).durationBeats() != unit) return false;
            times[i] = t;
            t += unit;
            double expected = unit;
            for (var r : gap) {
                double d = r.durationBeats();
                if (dots > 0 && d != expected) return false;
                // In a sequence of successively longer rests a hooked rest
                // may lose its tail. Require the next attack and meter to agree.
                if (d < expected && d == unit && notes.size() > 1) d = expected;
                if (d < expected || d > expected && expected < 1) return false;
                t += d;
                expected = Math.min(1, expected*2);
            }
            if (dots > 0 && t*notes.size() != (i+1)*span) return false;
        }
        if (t != span) return false;
        for (int i = 0; i < notes.size(); i++)
            out.put(notes.get(i), new GrandStaffPulseClock.Placement(times[i], unit, span));
        return true;
    }

    // A resting hand can anchor a simultaneous closing triplet in the other hand.
    private static boolean accompaniment(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            int span, Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (span != 4) return false;
        var upper = new ArrayList<ScoreNoteEvent>();
        var bass = new ArrayList<ScoreNoteEvent>();
        for (var n : notes) (n.staffIndex() == 0 ? upper : bass).add(n);
        boolean triplet = upper.size() == 3;
        if ((!triplet && upper.size() != 1) || bass.size() < (triplet ? 7 : 4)) return false;
        upper.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        bass.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        int limit = bass.size() - (triplet ? 3 : 0);
        if (triplet) {
            if (upper.get(0).leadingRestBeats() != 3.75) return false;
            for (int i = 0; i < 3; i++) {
                var a = upper.get(i);
                var b = bass.get(limit+i);
                if (a.tupletDivisor() != 3 || a.tupletNormalNotes() != 2 || a.beamCount() != 3
                        || b.tupletDivisor() != 1 || b.beamCount() < 2 || b.beamCount() > 3
                        || Math.abs(a.positionInMeasure()-b.positionInMeasure()) > .012
                        || a.followingRestBeats() != 0 || b.followingRestBeats() != 0
                        || i > 0 && a.positionInMeasure()-upper.get(i-1).positionInMeasure() < .03) return false;
            }
        } else {
            var a = upper.get(0);
            if (a.beamCount() != 0 || a.followingRestBeats() != 3 || a.leadingRestBeats() != 0
                    || a.tupletDivisor() != 1 || Math.abs(a.positionInMeasure()-bass.get(0).positionInMeasure()) > .01)
                return false;
        }
        var starts = new ArrayList<Integer>();
        for (int i = 0; i < limit; i++) {
            var n = bass.get(i);
            if (i == 0 || n.positionInMeasure()-bass.get(starts.get(starts.size()-1)).positionInMeasure() > .01)
                starts.add(i);
            if (n.leadingRestBeats() != 0 || n.tupletDivisor() != 1 || (starts.size() == 1
                    ? n.beamCount() != 0 || n.unbeamedDurationBeats() != 1
                    : n.beamCount() < 1 || n.beamCount() > 2)) return false;
        }
        if (starts.size() != span || bass.get(0).positionInMeasure() > .14) return false;
        starts.add(limit);
        double spacing = (triplet ? upper.get(0).positionInMeasure() : 1) / span;
        for (int i = 1; i < span; i++) {
            var n = bass.get(starts.get(i));
            double left = n.positionInMeasure();
            double right = i == span-1 && !triplet ? 1 : bass.get(starts.get(i+1)).positionInMeasure();
            int count = 0;
            for (var r : rests) {
                if (r.staffIndex() != 1 || r.positionInMeasure() <= left || r.positionInMeasure() >= right) continue;
                if (r.durationBeats() != .5 && !(triplet && r.durationBeats() == .25)) return false;
                count++;
            }
            if (count != 1 || Math.abs(left-i*spacing) > .08) return false;
        }
        for (int i = 0; i < span; i++)
            for (int j = starts.get(i); j < starts.get(i+1); j++)
                out.put(bass.get(j), new GrandStaffPulseClock.Placement(i, i == 0 ? 1 : .5, span));
        if (triplet) for (int i = 0; i < 3; i++) {
            var pulse = new GrandStaffPulseClock.Placement(3.75 + i/12., 1./12, span);
            out.put(upper.get(i), pulse);
            out.put(bass.get(limit+i), pulse);
        }
        return true;
    }
}
