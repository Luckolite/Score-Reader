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
