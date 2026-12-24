// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import io.github.luckolite.interpreter.GrandStaffPulseClock.Placement;

/** Reassemble a beamed run that crosses the staff boundary. Printed
 * numbers, independent rests and the beam pattern must agree on its slots. */
final class CrossStaffTupletRun {
    private CrossStaffTupletRun() {}

    // A shared opening head can carry a sustained quarter and also start
    // a sixteenth run. Require the stem change at the actual cross-staff
    // beam and independently check the closing bass attack.
    static void unisonSixteenths(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
                                 Map<ScoreNoteEvent, Placement> out) {
        if (row.size() < 10 || row.size() > 24 || row.stream().noneMatch(ScoreNoteEvent::crossStaffBeam)) return;
        var ordered = new ArrayList<>(row);
        ordered.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var held = new ArrayList<ScoreNoteEvent>();
        for (var n : ordered) {
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1
                    || ScoreNoteTiming.grace(n) || n.stemDirection() == 0 || out.containsKey(n)) return;
            if (n.staffIndex() == 1 && n.stemDirection() == -1 && n.beamCount() == 0
                    && n.unbeamedDurationBeats() == 1 && n.augmentationDots() == 0) held.add(n);
        }
        if (held.isEmpty() || held.size() > 2 || held.get(0).positionInMeasure() > .14f
                || held.size() == 2 && Math.abs(held.get(1).positionInMeasure() - .5) > .10) return;
        for (int i = 0; i < held.size(); i++) {
            var start = held.get(i);
            var moving = new ArrayList<ScoreNoteEvent>();
            var bass = new ArrayList<ScoreNoteEvent>();
            for (var n : ordered) {
                if (n.positionInMeasure() < start.positionInMeasure() - .012
                        || i + 1 < held.size() && n.positionInMeasure() >= held.get(i + 1).positionInMeasure() - .012)
                    continue;
                if (n.staffIndex() == 1 && n.stemDirection() == -1) bass.add(n);
                else if (n.staffIndex() == 0 && n.stemDirection() == -1
                        || n.staffIndex() == 1 && n.stemDirection() == 1 && n.beamCount() == 2
                        && n.followingRestBeats() == 0) moving.add(n);
            }
            boolean tied = bass.size() == 3;
            int count = tied ? 7 : 8;
            if (moving.size() != count + (tied ? 0 : 1) || moving.get(0).staffStep() != start.staffStep()
                    || Math.abs(moving.get(0).positionInMeasure() - start.positionInMeasure()) > .012) continue;
            float step = (moving.get(count - 1).positionInMeasure() - start.positionInMeasure()) / (count - 1);
            if (step < .035 || step > .12) continue;
            int shift = 0;
            while (shift < count && moving.get(shift).staffIndex() == 1) shift++;
            if (shift < 2 || shift > count - 2 || !moving.get(shift - 1).crossStaffBeam()
                    || !moving.get(shift).crossStaffBeam()) continue;
            boolean regular = true;
            for (int j = 0; j < count; j++) {
                var n = moving.get(j);
                if (n.staffIndex() != (j < shift ? 1 : 0) || n.augmentationDots() != 0 || n.tiedFromPrevious()
                        || n.beamCount() != 2 && !(tied && j == count - 1 && n.beamCount() == 0)
                        || Math.abs(n.positionInMeasure() - start.positionInMeasure() - j * step) > .42 * step)
                    regular = false;
            }
            if (!regular) continue;
            if (tied) {
                var continuation = bass.get(1);
                var release = bass.get(2);
                if (!continuation.tiedFromPrevious() || continuation.staffStep() != start.staffStep()
                        || continuation.augmentationDots() != 1 || continuation.beamCount() != 1
                        || Math.abs(continuation.positionInMeasure() - moving.get(4).positionInMeasure()) > .012
                        || release.beamCount() == 0 || release.augmentationDots() != 0
                        || Math.abs(release.positionInMeasure() - start.positionInMeasure() - 7 * step) > .42 * step)
                    continue;
                out.put(continuation, new Placement(2 * i + 1, .75, 4));
                out.put(release, new Placement(2 * i + 1.75, .25, 4));
            } else {
                var end = moving.get(count);
                if (held.size() != 1 || bass.size() != 1 || end.beamCount() != 0 || end.unbeamedDurationBeats() != 1
                        || end.augmentationDots() != 0 || rests.size() != 2
                        || rests.get(0).staffIndex() == rests.get(1).staffIndex()
                        || rests.stream().anyMatch(r -> r.kind() != ScoreRestEvent.Kind.LITERAL
                                || r.positionInMeasure() <= end.positionInMeasure())
                        || Math.abs(rests.get(0).positionInMeasure() - rests.get(1).positionInMeasure()) > .015
                        || Math.abs(end.positionInMeasure() - start.positionInMeasure() - 8 * step) > .42 * step)
                    continue;
                var low = ordered.stream().filter(n -> n.staffIndex() == 1 && n.staffStep() == start.staffStep() - 7
                        && Math.abs(n.positionInMeasure() - end.positionInMeasure()) <= .012).toList();
                if (low.size() != 1 || low.get(0).followingRestBeats() != 1 || low.get(0).tiedFromPrevious()) continue;
                out.put(end, new Placement(2, 1, 4));
                out.put(low.get(0), new Placement(2, 1, 4));
            }
            for (int j = 0; j < count; j++) out.put(moving.get(j), new Placement(2 * i + j * .25, .25, 4));
        }
    }



    // A regular run of triplet sixteenths can finish on the other staff.
    // Confirm the final three slots with an independent long-short pair.
    static void continuedSixths(List<ScoreNoteEvent> row, int beats, Map<ScoreNoteEvent, Placement> out) {
        int count = beats * 6 - 3;
        if (beats < 2 || beats > 5 || row.size() < count + 5) return;
        for (int hand = 0; hand < 2; hand++) {
            int stem = hand == 0 ? 1 : -1;
            var run = new ArrayList<ScoreNoteEvent>();
            for (var n : row) if (n.staffIndex() == hand && n.stemDirection() == stem
                    && n.beamCount() == 2 && n.tupletDivisor() == 3 && n.tupletNormalNotes() == 2)
                run.add(n);
            if (run.size() != count) continue;
            run.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            double start = run.get(0).positionInMeasure();
            double step = (run.get(count - 1).positionInMeasure() - start) / (count - 1);
            if (step < .5 / count || Math.abs(start + (count + 3) * step - 1) > .6 * step) continue;
            var tail = new ScoreNoteEvent[3];
            int anchors = 0;
            for (var n : row) {
                double index = (n.positionInMeasure() - start) / step;
                if (index < count - .5) continue;
                int slot = (int) Math.round(index) - count;
                if (slot < 0 || slot > 2 || Math.abs(index - count - slot) > .2
                        || n.staffIndex() != 1 - hand || n.staffCount() != 2 || n.augmentationDots() != 0
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tiedFromPrevious()
                        || ScoreNoteTiming.grace(n) || n.crossStaffBeam() || out.containsKey(n)) return;
                if (n.stemDirection() == stem && n.tupletDivisor() == 1) {
                    if (tail[slot] != null || n.beamCount() > 2 || n.unbeamedDurationBeats() > 1) return;
                    tail[slot] = n;
                } else if (n.stemDirection() == -stem && n.tupletDivisor() == 3 && n.tupletNormalNotes() == 2
                        && (slot == 0 && n.beamCount() == 1 || slot == 2 && n.beamCount() == 2)) anchors |= 1 << slot;
                else return;
            }
            if (anchors != 5 || tail[0] == null || tail[1] == null || tail[2] == null || tail[2].beamCount() != 2)
                return;
            for (int i = 0; i < count; i++) {
                var n = run.get(i);
                if (n.staffCount() != 2 || n.augmentationDots() != 0 || ScoreNoteTiming.grace(n)
                        || Math.abs(n.positionInMeasure() - start - step * i) > .2 * step) return;
            }
            for (int i = 0; i < 3; i++) out.put(tail[i], new Placement((count + i) / 6., 1./6, beats));
        }
    }

    static void place(ScorePageInterpretation score, List<ScoreNoteEvent> row,
            List<ScoreRestEvent> rests, float span, Map<ScoreNoteEvent, Placement> out) {
        if (row.size() < 7 || row.size() > 48 || span < 2 || span > 6 || span != (int) span
                || rests.isEmpty() || score.clockContextSource().numbers().isEmpty()) return;
        int crossed = 0;
        for (var n : row) {
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0 || out.containsKey(n)) return;
            if (n.crossStaffBeam() && n.beamCount() == 2) crossed++;
        }
        if (crossed < 2) return;
        int bar = row.get(0).measureIndex();
        if (bar < 0 || bar >= score.measures().size()) return;
        var m = score.measures().get(bar);
        if (m.cadenceQuarterBeats() != 0 || m.right() <= m.left()) return;
        var fives = new ArrayList<Double>();
        var threes = new ArrayList<Double>();
        for (var number : score.clockContextSource().numbers()) {
            if (number.route() != ScoreClockContextSource.NumberRoute.OUTSIDE_HEADER
                    || number.status() != ScoreClockContextSource.Status.OBSERVATION) continue;
            var bounds = number.bounds();
            double y = (bounds.top() + bounds.bottom()) * .5;
            if (y < m.top() - .2 * (m.bottom() - m.top()) || y > m.bottom() + .2 * (m.bottom() - m.top())) continue;
            double x = ((bounds.left() + bounds.right()) * .5 - m.left()) / (m.right() - m.left());
            if (x <= 0 || x >= 1) continue;
            if (number.value() == 5) fives.add(x);
            if (number.value() == 3) threes.add(x);
        }
        var notes = new ArrayList<>(row);
        notes.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        if (fives.size() >= 2 && threes.isEmpty()) repeatedFifths(notes, rests, fives, span, out);
        else if (fives.isEmpty() && !threes.isEmpty()) subdividedBeat(notes, rests, threes, span, out);
    }

    // Anchor the final complete five-note beam to the barline, then walk
    // backwards over the other marked beats. Each gap needs its own rest.
    private static void repeatedFifths(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            List<Double> marks, float span, Map<ScoreNoteEvent, Placement> out) {
        if (marks.size() > span) return;
        int count = marks.size() * 5;
        var last = notes.get(notes.size() - 1);
        double end = last.positionInMeasure();
        double tail = (end - notes.get(notes.size() - 5).positionInMeasure()) / 4;
        // Small engraving variations accumulate across several beats. Fit
        // the global spacing against the closest observed first slot.
        double origin = end - (count - 1) * tail;
        double nearest = Double.POSITIVE_INFINITY;
        for (var n : notes) if (n.beamCount() == 2 && Math.abs(n.positionInMeasure() - origin) < Math.abs(nearest - origin))
            nearest = n.positionInMeasure();
        for (var r : rests) if (r.durationBeats() == .25 && Math.abs(r.positionInMeasure() - origin) < Math.abs(nearest - origin))
            nearest = r.positionInMeasure();
        if (!Double.isFinite(nearest) || Math.abs(nearest - origin) > tail * .6) return;
        double unit = (end - nearest) / (count - 1);
        if (end < .88 || unit * count < .36 || unit * count > 1.08) return;
        marks.sort(Double::compare);
        for (int i = 0; i < marks.size(); i++)
            if (Math.abs(end - marks.get(i) - (count - 3 - 5 * i) * unit) > unit) return;
        var slots = new ScoreNoteEvent[count];
        int clipped = 0, crossed = 0;
        for (var n : notes) {
            double back = (end - n.positionInMeasure()) / unit;
            if (back > count) continue;
            int slot = count - 1 - (int) Math.round(back);
            if (slot < 0 || slots[slot] != null || Math.abs(back - Math.round(back)) > .39
                    || n.augmentationDots() != 0 || n.tupletDivisor() != 1) return;
            if (n.beamCount() != 2 && (slot >= count - 5 || ++clipped > 1
                    || n.unbeamedDurationBeats() != 1)) return;
            if (n.crossStaffBeam()) crossed++;
            slots[slot] = n;
        }
        if (crossed < 2) return;
        boolean handoff = false;
        for (int i = 1; i < count; i++) {
            var a = slots[i - 1];
            var b = slots[i];
            if (a != null && b != null && a.crossStaffBeam() && b.crossStaffBeam()
                    && a.staffIndex() != b.staffIndex()) handoff = true;
        }
        if (!handoff) return;
        for (int i = 0; i < count; i++) {
            if (slots[i] != null) continue;
            if (i >= count - 5) return;
            double expected = end - (count - 1 - i) * unit;
            if (rests.stream().noneMatch(r -> r.durationBeats() == .25
                    && Math.abs(r.positionInMeasure() - expected) < .4 * unit)) return;
        }
        for (int i = 0; i < count; i++) if (slots[i] != null)
            out.put(slots[i], new Placement(span - marks.size() + i / 5.0, .2, span));
    }

    // A leading rest plus five sixteenths can fill a beat as two groups
    // of three. Require both sides of the staff handoff and a closed tail.
    private static void subdividedBeat(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            List<Double> marks, float span, Map<ScoreNoteEvent, Placement> out) {
        int tail = notes.size();
        while (tail > 0 && notes.get(tail - 1).beamCount() == 1) tail--;
        int straight = notes.size() - tail;
        if (straight < 2 || straight % 2 != 0 || straight >= 2 * span || tail < 5) return;
        var run = new ArrayList<ScoreNoteEvent>();
        for (int i = tail - 1; i >= 0; i--) {
            var n = notes.get(i);
            if (n.beamCount() != 2) break;
            if (n.stemDirection() != 0 || n.crossStaffBeam()) run.add(0, n);
        }
        if (run.size() != 5) return;
        double start = run.get(0).positionInMeasure();
        double step = (run.get(4).positionInMeasure() - start) / 4;
        if (step < .025 || step > .12 || marks.stream().noneMatch(x -> Math.abs(x - start) < step)
                || rests.stream().noneMatch(r -> r.durationBeats() == .25
                    && Math.abs(r.positionInMeasure() - start + step) < .35 * step)) return;
        int handoffs = 0;
        for (int i = 0; i < run.size(); i++) {
            var n = run.get(i);
            if (Math.abs(n.positionInMeasure() - start - step * i) > .24 * step
                    || n.augmentationDots() != 0 || n.tupletDivisor() != 1) return;
            if (i > 0 && run.get(i - 1).staffIndex() != n.staffIndex()) {
                if (!n.crossStaffBeam() || !run.get(i - 1).crossStaffBeam()) return;
                handoffs++;
            }
        }
        if (handoffs != 1) return;
        double x = notes.get(tail).positionInMeasure();
        if (Math.abs(x - start - 5 * step) > .4 * step) return;
        for (int i = tail; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffIndex() != run.get(4).staffIndex() || n.augmentationDots() != 0
                    || n.tupletDivisor() != 1 || Math.abs(n.positionInMeasure() - x
                    - (1 - x) * (i - tail) / straight) > .55 * (1 - x) / straight) return;
        }
        double beat = span - straight * .5;
        // The opening can contain a simultaneous straight accompaniment.
        // Use only the stem of the marked voice when extending its ratio.
        if (beat == 2 && marks.size() >= 2) {
            for (var n : notes) {
                if (n.positionInMeasure() >= start) break;
                if (n.tupletDivisor() != 3 || n.beamCount() != 1 || n.stemDirection() == 0
                        || marks.stream().noneMatch(v -> Math.abs(v - n.positionInMeasure()) < step)
                        || rests.stream().noneMatch(r -> r.staffIndex() == n.staffIndex()
                            && Math.abs(r.durationBeats() - 1.0 / 3) < .001
                            && r.positionInMeasure() > n.positionInMeasure()
                            && r.positionInMeasure() < start - step)) continue;
                var opening = notes.stream().filter(a -> a.staffIndex() == n.staffIndex()
                        && a.positionInMeasure() < n.positionInMeasure() && a.positionInMeasure() < .13
                        && a.stemDirection() == n.stemDirection() && a.beamCount() == 1
                        && a.augmentationDots() == 0 && a.tupletDivisor() == 1).toList();
                if (opening.size() == 1) {
                    out.put(opening.get(0), new Placement(0, 1.0 / 3, span));
                    out.put(n, new Placement(1.0 / 3, 1.0 / 3, span));
                }
            }
        }
        for (int i = 0; i < run.size(); i++)
            out.put(run.get(i), new Placement(beat - 1 + (i + 1) / 6.0, 1.0 / 6, span));
        for (int i = tail; i < notes.size(); i++)
            out.put(notes.get(i), new Placement(beat + (i - tail) * .5, .5, span));
    }
}
