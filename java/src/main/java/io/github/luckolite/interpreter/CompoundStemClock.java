// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Sweep the attacks of a compound bar, tracking the end of each independent stem line. */
final class CompoundStemClock {
    private CompoundStemClock() {}

    private record Mark(float x, int hand, int stem, int ticks, ScoreNoteEvent note, float y) {}

    private static int lane(Mark mark, int split) {
        return 2 * mark.hand + (((split >> mark.hand) & 1) != 0 && mark.stem < 0 ? 1 : 0);
    }

    static Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> resolve(
            List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests, int pulses) {
        if (pulses < 2 || pulses > 4 || notes.size() < 4 * pulses || notes.size() > 15 * pulses || rests.size() > 3 * pulses) return null;
        var marks = new ArrayList<Mark>();
        for (var n : notes) {
            double ticks = 4 * ScoreNoteTiming.writtenDurationBeats(n);
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.beamCount() > 2 || n.stemDirection() == 0 || n.tupletDivisor() != 1
                    || n.tiedFromPrevious() || n.crossStaffBeam()
                    || ScoreNoteTiming.grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0
                    || ticks != 1 && ticks != 2 && ticks != 4 && ticks != 6) return null;
            marks.add(new Mark(n.positionInMeasure(), n.staffIndex(), n.stemDirection(), (int) ticks, n, n.pageY()));
        }
        for (var r : rests) {
            double ticks = 4 * r.durationBeats();
            if (r.staffCount() != 2 || r.staffIndex() < 0 || r.staffIndex() > 1
                    || r.kind() != ScoreRestEvent.Kind.LITERAL
                    || ticks != 1 && ticks != 2 && ticks != 4 && ticks != 6) return null;
            marks.add(new Mark(r.positionInMeasure(), r.staffIndex(), 0, (int) ticks, null, r.pageY()));
        }
        marks.sort(Comparator.comparingDouble(Mark::x));
        var columns = new ArrayList<List<Mark>>();
        int split = 0, shared = 0;
        for (var mark : marks) {
            if (columns.isEmpty() || mark.x - columns.get(columns.size() - 1).get(0).x > .015)
                columns.add(new ArrayList<>());
            var group = columns.get(columns.size() - 1);
            for (var prior : group) {
                if (prior.hand != mark.hand || prior.stem * mark.stem >= 0) continue;
                split |= 1 << mark.hand;
                shared++;
            }
            group.add(mark);
        }
        if (shared < 2 || columns.size() < 2 * pulses + 1 || columns.size() > 6 * pulses || marks.get(0).x > .18
                || marks.get(marks.size() - 1).x < .75) return null;
        var gaps = new float[columns.size() - 1];
        for (int i = 0; i < gaps.length; i++)
            gaps[i] = columns.get(i + 1).get(0).x - columns.get(i).get(0).x;
        var sorted = gaps.clone();
        Arrays.sort(sorted);
        float eighth = Math.max(sorted[sorted.length / 2], .28f / pulses);
        var plain = sweep(columns, split, gaps, eighth, pulses * 6, -1, -1);
        if (plain != null) return plain;
        // A single broken or joined secondary beam can make a line too long or too short.
        // Accept a correction only if exactly one chord restores the entire bar.
        Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> found = null;
        for (int i = 0; i < gaps.length; i++) {
            int tried = 0;
            for (var mark : columns.get(i)) {
                if (mark.note == null || mark.ticks > 2) continue;
                int voice = lane(mark, split);
                if ((tried & 1 << voice) != 0) continue;
                tried |= 1 << voice;
                if (mark.ticks == 2 ? gaps[i] > .84 * eighth : gaps[i] < .88 * eighth) continue;
                var plan = sweep(columns, split, gaps, eighth, pulses * 6, i, voice);
                if (plan == null) continue;
                if (found != null) return null;
                found = plan;
            }
        }
        return found;
    }

    private static Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> sweep(List<List<Mark>> columns,
            int split, float[] gaps, float eighth, int span, int repair, int voice) {
        int[] ends = {0, (split & 1) == 0 ? span : 0, 0, (split & 2) == 0 ? span : 0};
        var plan = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        boolean inferredGap = false;
        for (int i = 0; i < columns.size(); i++) {
            int now = Math.min(Math.min(ends[0], ends[1]), Math.min(ends[2], ends[3]));
            int touched = 0;
            for (var mark : columns.get(i)) {
                if (mark.note == null) continue;
                int k = lane(mark, split);
                int duration = i == repair && k == voice ? 3 - mark.ticks : mark.ticks;
                if (duration < 1 || now % 6 + duration > 6 || duration > 1 && now % 2 != 0) return null;
                if (ends[k] != ((touched & 1 << k) == 0 ? now : now + duration)) return null;
                touched |= 1 << k;
                ends[k] = now + duration;
                plan.put(mark.note, new GrandStaffPulseClock.Placement(now * .25, duration * .25, span * .25f));
            }
            int freeHands = (ends[0] == now || ends[1] == now ? 1 : 0)
                    | (ends[2] == now || ends[3] == now ? 2 : 0);
            for (var mark : columns.get(i)) {
                if (mark.note != null) continue;
                int k = 2 * mark.hand;
                // A rest in the interstaff margin may be reported by both
                // staves. Ignore only the duplicate in two occupied lines.
                if (freeHands == (1 << (1 - mark.hand)) && columns.get(i).stream().anyMatch(
                        other -> other.note == null && other.hand != mark.hand && other.ticks == mark.ticks
                                && Math.abs(mark.x - other.x) < .003f && Math.abs(mark.y - other.y) < .003f))
                    continue;
                if (ends[k] == now && ends[k + 1] == now) {
                    // Two simultaneous rests: the higher rest owns the up-stem line.
                    Mark other = null;
                    for (var r : columns.get(i)) {
                        if (r == mark || r.hand != mark.hand || r.note != null) continue;
                        if (other != null || Math.abs(mark.y - r.y) < .02f) return null;
                        other = r;
                    }
                    if (other == null) return null;
                    if (mark.y > other.y) k++;
                } else if (ends[k] != now) k++;
                if (ends[k] != now) return null;
                int rest = mark.ticks;
                // A short rest after a sixteenth can resemble a quarter. Only
                // resolve it where its opposing line ends at the next attack.
                if (rest == 4 && now % 2 == 1 && ends[k ^ 1] == now + 1
                        && i < gaps.length && gaps[i] < .86f * eighth && i > 0
                        && columns.get(i).size() == 1 && repair < 0) {
                    for (var prev : columns.get(i - 1))
                        if (prev.note != null && lane(prev, split) == k && prev.ticks == 1) rest = 1;
                }
                if (now % 6 + rest > 6) return null;
                ends[k] += rest;
            }
            for (int end : ends) if (end <= now || end > span) return null;
            int next = Math.min(Math.min(ends[0], ends[1]), Math.min(ends[2], ends[3]));
            // One absent eighth rest can leave a single line silent at the end
            // of a pulse. Require the other lines to hold to the boundary and
            // the printed interval to span two eighths.
            if (!inferredGap && repair < 0 && now % 6 == 2 && next == now + 2
                    && i < gaps.length && gaps[i] > 1.65 * eighth && gaps[i] < 2.4 * eighth) {
                int shortLine = -1;
                for (int k = 0; k < ends.length; k++) {
                    if (ends[k] >= now + 4) continue;
                    if (shortLine >= 0 || (touched & 1 << k) == 0) return null;
                    shortLine = k;
                }
                ends[shortLine] = next = now + 4;
                inferredGap = true;
            }
            if (i < gaps.length) {
                double ratio = gaps[i] / eighth;
                if (next - now == 1) {
                    var following = columns.get(i + 1);
                    boolean restOnly = following.size() == 1 && following.get(0).note == null;
                    if (ratio < .43 || ratio > (restOnly ? 1.2 : 1.03)) return null;
                } else if (next - now == 2) {
                    if (ratio < .75 || ratio > 1.52) return null;
                } else if (ratio < 1.18 || ratio > 3.2) return null;
            }
        }
        for (int end : ends) if (end != span) return null;
        return plan;
    }
}
