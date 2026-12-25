// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** Some editions print a reversed quaver rest for the crotchet. Require a complete
 * beat-for-beat handoff in both directions before interpreting that convention. */
final class MirroredQuarterRests {
    private MirroredQuarterRests() {}

    private static boolean quarter(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.stemDirection() != 0
                && n.unbeamedDurationBeats() == 1 && n.beamCount() == 0 && n.augmentationDots() == 0
                && !n.tiedFromPrevious() && n.boundaryTies() == 0 && n.tupletDivisor() == 1
                && !n.crossStaffBeam() && !ScoreNoteTiming.grace(n);
    }

    static ScorePageInterpretation apply(ScorePageInterpretation s) {
        if (s.notes().size() < 4 || s.notes().get(0).staffCount() < 4 || s.meterChanges().size() != 1
                || !s.meterChanges().get(0).equals(new ScoreMeterChange(0, 3, 4))) return s;
        int count = s.notes().get(0).staffCount();
        var notes = new ArrayList<>(s.notes());
        var rests = new ArrayList<>(s.rests());
        var bars = new java.util.HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++)
            bars.computeIfAbsent(notes.get(i).measureIndex(), k -> new ArrayList<>()).add(i);
        boolean changed = false;
        for (var entry : bars.entrySet()) {
            int bar = entry.getKey();
            var row = entry.getValue();
            if (bar <= 0 || row.size() < 4 || row.size() > count) continue;
            var seen = new java.util.BitSet();
            int starts = 0, ends = 0, voices = 0;
            var confirmed = new ArrayList<Integer>();
            for (int index : row) {
                var n = notes.get(index);
                int staff = n.staffIndex();
                if (!quarter(n) || n.staffCount() != count || staff < 0 || staff >= count || seen.get(staff)) break;
                seen.set(staff);
                boolean start = n.positionInMeasure() < .24f;
                if (!start && n.positionInMeasure() < .64f) break;
                int mask = 0;
                for (int i = 0; i < rests.size(); i++) {
                    var r = rests.get(i);
                    if (r.measureIndex() != bar || r.staffIndex() != staff) continue;
                    float x = r.positionInMeasure();
                    int bit = x < .25f ? 1 : x >= .32f && x <= .55f ? 2 : x > .64f ? 4 : 0;
                    if (r.durationBeats() != .5 || r.staffCount() != count || bit == 0 || (mask & bit) != 0) {
                        mask = -1;
                        break;
                    }
                    mask |= bit;
                    confirmed.add(i);
                }
                // Permit a clipped trailing rest, never an unsupported entrance.
                if (start && (mask == 6 || mask == 2)) {
                    if (mask == 6) starts++;
                } else if (!start && mask == 3) ends++;
                else break;
                voices++;
            }
            if (voices != row.size() || starts < 2 || ends < 2) continue;
            for (int i : confirmed) rests.set(i, quarterRest(rests.get(i)));
            for (int i : row) {
                var a = notes.get(i);
                notes.set(i, a.positionInMeasure() < .24f
                        ? a.withFollowingRest(Math.min(2, 2 * a.followingRestBeats()))
                        : a.withLeadingRest(2));
            }
            changed = true;
        }
        if (!changed) return s;
        boolean pickup = pickup(s, bars.get(0), count);
        if (pickup) for (int i = 0; i < rests.size(); i++)
            if (rests.get(i).measureIndex() == 0) rests.set(i, quarterRest(rests.get(i)));
        return s.withNotes(notes, IntStream.range(0, notes.size()).boxed().toList()).withRests(rests)
                .withOpeningPickup(pickup || s.openingPickup()).withClockContextSource(s.clockContextSource());
    }

    private static ScoreRestEvent quarterRest(ScoreRestEvent r) {
        return new ScoreRestEvent(r.measureIndex(), r.positionInMeasure(), r.pageY(), r.pageHeight(),
                r.staffIndex(), r.staffCount(), 1);
    }

    private static boolean pickup(ScorePageInterpretation s, List<Integer> first, int count) {
        if (first == null || first.size() < 2 || s.measures().size() < 2 || s.firstMeasureNumber() > 1) return false;
        var a = s.measures().get(0);
        var b = s.measures().get(1);
        if (a.right() - a.left() > .48f * (b.right() - b.left()) || a.cadenceQuarterBeats() != 0) return false;
        var seen = new java.util.BitSet();
        float left = 1, right = 0;
        for (int i : first) {
            var n = s.notes().get(i);
            if (!quarter(n) || n.staffCount() != count || n.staffIndex() < 0 || n.staffIndex() >= count
                    || seen.get(n.staffIndex())
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0) return false;
            left = Math.min(left, n.positionInMeasure());
            right = Math.max(right, n.positionInMeasure());
            seen.set(n.staffIndex());
        }
        for (var r : s.rests()) if (r.measureIndex() == 0) {
            if (r.durationBeats() != .5 || r.staffCount() != count || r.staffIndex() < 0 || r.staffIndex() >= count
                    || seen.get(r.staffIndex())
                    || r.positionInMeasure() < .25f || r.positionInMeasure() > .75f) return false;
            seen.set(r.staffIndex());
        }
        return left > .25f && right < .75f && right - left < .15f && seen.cardinality() >= count - 1
                && seen.cardinality() >= first.size() + 2;
    }
}
