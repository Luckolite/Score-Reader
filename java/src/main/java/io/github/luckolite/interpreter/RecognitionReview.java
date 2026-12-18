// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Review evidence only. Horizontal order must never, by itself, move a note. */
final class RecognitionReview {
    private RecognitionReview() {}

    private record Attack(float x, double beat) {}

    private static final class Conflicts {
        private final List<List<Attack>> bars;
        private final int[] pairs;

        Conflicts(int count) {
            bars = new ArrayList<>(count);
            for (int i = 0; i < count; i++) bars.add(new ArrayList<>());
            pairs = new int[count];
        }

        void add(ScoreNoteEvent note, double onset) {
            int m = note.measureIndex();
            if (m < 0 || m >= pairs.length || pairs[m] >= 2 || !Double.isFinite(onset)
                    || !Double.isFinite(note.positionInMeasure()) || !metrical(note)) return;
            double x = note.positionInMeasure();
            var bar = bars.get(m);
            for (var other : bar) {
                double dx = x - other.x(), dt = onset - other.beat();
                boolean backwards = Math.abs(dx) > .05 && Math.abs(dt) > .124 && dx * dt < 0;
                boolean split = Math.abs(dx) <= .012 && Math.abs(dt) > .124;
                boolean collapsed = Math.abs(dx) >= .10 && Math.abs(dt) < .002;
                if ((backwards || split || collapsed) && ++pairs[m] == 2) return;
            }
            bar.add(new Attack(note.positionInMeasure(), onset));
        }

        int[] indices() {
            int[] result = new int[pairs.length];
            int size = 0;
            for (int m = 0; m < pairs.length; m++)
                if (pairs[m] >= 2) result[size++] = m;
            return Arrays.copyOf(result, size);
        }
    }

    private static boolean metrical(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.visualSize() != ScoreNoteEvent.VisualSize.CUE && !ScoreNoteTiming.grace(note);
    }

    /** Reuse the final written clock when the adapter already owns the emitted events. */
    static int[] suspectMeasures(ScorePageInterpretation score, List<Map<String, Object>> events, double[] starts) {
        var conflicts = new Conflicts(score.measures().size());
        for (var e : events) {
            if (!(e.get("sourceNoteIndex") instanceof Number owner)) continue;
            int i = owner.intValue();
            if (i < 0 || i >= score.notes().size()) continue;
            var note = score.notes().get(i);
            int m = note.measureIndex();
            if (m < 0 || m >= starts.length || !(e.get("measureIndex") instanceof Number bar)
                    || bar.intValue() != m) continue;
            if (e.get("writtenPlacement") instanceof ScoreNoteTiming.WrittenPlacement placement) {
                if (placement.ordinal() < 0) conflicts.add(note, placement.onsetBeats());
            } else if (e.get("startBeat") instanceof Number start)
                conflicts.add(note, start.doubleValue() - starts[m]);
        }
        return conflicts.indices();
    }

    static int[] suspectMeasures(ScorePageInterpretation score, ScoreMeterChange initial) {
        var conflicts = new Conflicts(score.measures().size());
        float[] beats = new float[score.measures().size()];
        for (var meter : score.meterChanges())
            if (meter.measureIndex() < beats.length) beats[meter.measureIndex()] = meter.quarterBeats();
        float span = initial == null ? 4 : initial.quarterBeats();
        for (int m = 0; m < beats.length; m++) {
            if (beats[m] > 0) span = beats[m];
            int shortBar = score.measures().get(m).cadenceQuarterBeats();
            beats[m] = shortBar > 0 ? shortBar : span;
        }
        try (var session = ScoreNoteTiming.beginTimingSession(score)) {
            boolean grace = score.notes().stream().anyMatch(ScoreNoteTiming::grace);
            for (var note : score.notes()) {
                int m = note.measureIndex();
                if (m < 0 || m >= beats.length || !metrical(note)) continue;
                if (grace) {
                    ScoreNoteTiming.writtenPlacement(note, score.notes(), beats[m])
                            .ifPresent(p -> conflicts.add(note, p.onsetBeats()));
                } else conflicts.add(note, ScoreNoteTiming.beatInMeasure(note, score.notes(), beats[m]));
            }
        }
        return conflicts.indices();
    }

    // The adapter checks source width and any explicitly supplied or inherited 4/4.
    static boolean shouldRetry(ScorePageInterpretation score, ScoreMeterChange initial) {
        return shouldRetry(score, initial, null);
    }

    // Pass an empty array when the adapter has already checked the clock and found no conflicts.
    static boolean shouldRetry(ScorePageInterpretation score, ScoreMeterChange initial, int[] flags) {
        if (!eligible(score, initial)) return false;
        if (flags != null && flags.length != 0) return true;
        var votes = meterVotes(score);
        for (int span : votes.keySet())
            if (supports(votes, span)) return true;
        return flags == null && suspectMeasures(score, initial).length != 0;
    }

    private static boolean eligible(ScorePageInterpretation score, ScoreMeterChange initial) {
        if (score == null || score.openingPickup() || !score.meterChanges().isEmpty()
                || score.measures().size() < 3 || score.notes().size() < 12
                || initial != null && (initial.numerator() != 4 || initial.denominator() != 4)) return false;
        return grandStaff(score);
    }

    private static boolean grandStaff(ScorePageInterpretation score) {
        int hands = 0;
        for (var note : score.notes()) {
            if (note.staffCount() != 2 || note.staffIndex() < 0 || note.staffIndex() > 1
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED) return false;
            hands |= 1 << note.staffIndex();
        }
        return hands == 3;
    }

    private record Pitch(int measure, int hand, int step) {}

    private static Map<Pitch, Integer> pitches(ScorePageInterpretation score) {
        var result = new HashMap<Pitch, Integer>();
        for (var n : score.notes())
            if (metrical(n)) result.merge(new Pitch(n.measureIndex(), n.staffIndex(), n.staffStep()), 1, Integer::sum);
        return result;
    }

    // Without new meter evidence, a cleaner clock must not cost a pitch, cue, grace, or tie.
    private static boolean sameWrittenNotes(List<ScoreNoteEvent> first, List<ScoreNoteEvent> second) {
        if (first.size() != second.size()) return false;
        for (int i = 0; i < first.size(); i++) {
            var a = first.get(i);
            var b = second.get(i);
            if (a.measureIndex() != b.measureIndex() || a.staffIndex() != b.staffIndex()
                    || a.staffStep() != b.staffStep() || a.clefBottomDiatonic() != b.clefBottomDiatonic()
                    || a.writtenAccidental() != b.writtenAccidental() || a.octaveShift() != b.octaveShift()
                    || a.harmonicSemitones() != b.harmonicSemitones() || a.visualSize() != b.visualSize()
                    || a.tiedFromPrevious() != b.tiedFromPrevious() || a.boundaryTies() != b.boundaryTies()
                    || ScoreNoteTiming.grace(a) != ScoreNoteTiming.grace(b)) return false;
        }
        return true;
    }

    /** Only compare whole, corresponding systems. Do not splice individual timed events. */
    static boolean preferRetry(ScorePageInterpretation primary, ScorePageInterpretation retry,
            ScoreMeterChange initial) {
        if (!eligible(primary, initial) || retry == null || retry.openingPickup() || !grandStaff(retry)
                || primary.measures().size() != retry.measures().size()
                || !primary.keyChanges().equals(retry.keyChanges())) return false;
        for (int m = 0; m < primary.measures().size(); m++) {
            var p = primary.measures().get(m);
            var q = retry.measures().get(m);
            if (p.cadenceQuarterBeats() != q.cadenceQuarterBeats()
                    || Math.abs(p.left() - q.left()) > .045 || Math.abs(p.right() - q.right()) > .045
                    || Math.abs(p.top() - q.top()) > .045 || Math.abs(p.bottom() - q.bottom()) > .045) return false;
        }
        if (retry.meterChanges().isEmpty()) {
            if (!sameWrittenNotes(primary.notes(), retry.notes())) return false;
            int[] old = suspectMeasures(primary, initial);
            if (old.length == 0) return false;
            int[] changed = suspectMeasures(retry, initial);
            if (changed.length >= old.length) return false;
            for (int m : changed) if (Arrays.binarySearch(old, m) < 0) return false;
            return true;
        }
        if (retry.meterChanges().size() != 1) return false;
        var meter = retry.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.quarterBeats() == 4) return false;
        var before = pitches(primary);
        var after = pitches(retry);
        int common = 0;
        for (var entry : before.entrySet())
            common += Math.min(entry.getValue(), after.getOrDefault(entry.getKey(), 0));
        if (common < .8 * Math.max(primary.notes().size(), retry.notes().size())) return false;
        int span = Math.round(8 * meter.quarterBeats());
        return supports(meterVotes(primary), span) && supports(meterVotes(retry), span);
    }

    // Units are 32nd notes, the shortest denominator supported by ScoreMeterChange.
    private static boolean supports(Map<Integer, Integer> votes, int span) {
        int count = votes.getOrDefault(span, 0);
        return count >= 2 && count > votes.getOrDefault(32, 0);
    }

    // Count distinct printed attacks once per hand. Do this before using the meter
    // to resolve the clock, which would otherwise make the evidence circular.
    private static Map<Integer, Integer> meterVotes(ScorePageInterpretation score) {
        int lanes = 2 * score.measures().size();
        double[] sums = new double[lanes];
        int[] attacks = new int[lanes];
        float[] previous = new float[lanes];
        var sorted = new ArrayList<>(score.notes());
        sorted.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        for (var n : sorted) {
            if (!metrical(n)) continue;
            int lane = 2 * n.measureIndex() + n.staffIndex();
            if (lane < 0 || lane >= lanes) return Map.of();
            if (attacks[lane] > 0 && n.positionInMeasure() - previous[lane] < .018) continue;
            previous[lane] = n.positionInMeasure();
            attacks[lane]++;
            sums[lane] += ScoreNoteTiming.writtenDurationBeats(n);
        }
        for (var r : score.rests()) {
            int lane = 2 * r.measureIndex() + r.staffIndex();
            if (lane < 0 || lane >= lanes || r.staffCount() != 2) return Map.of();
            if (!r.isFullMeasure()) sums[lane] += r.durationBeats();
        }
        var votes = new HashMap<Integer, Integer>();
        for (int lane = 0; lane < lanes; lane += 2) {
            int prior = 0;
            for (int hand = lane; hand < lane + 2; hand++) {
                if (attacks[hand] < 2) continue;
                int span = (int) Math.round(8 * sums[hand]);
                if (span > 0 && span != prior && Math.abs(sums[hand] - span / 8.0) < .001) {
                    votes.merge(span, 1, Integer::sum);
                    prior = span;
                }
            }
        }
        return votes;
    }
}
