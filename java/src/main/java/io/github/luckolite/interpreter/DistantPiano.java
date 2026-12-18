// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Independent evidence for a distant grand staff whose preview could not resolve the rules. */
final class DistantPiano {
    private DistantPiano() {}

    record Reading(boolean credible, int quarters) {
        static final Reading NONE = new Reading(false, 0);
    }

    private static final class Evidence {
        final int[] votes = new int[7];
        final int[] uniform = new int[7];
        final int[] systems = new int[7];
        int lanes;
        int row;
        final int[] lastRow = new int[7];

        void count(List<ScoreNoteEvent> notes, double rests) {
            if (notes.size() < 3) return;
            notes.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            double sum = 0, shortest = Double.POSITIVE_INFINITY, longest = 0;
            int attacks = 0;
            for (int i = 0; i < notes.size();) {
                double left = notes.get(i).positionInMeasure(), advance = Double.POSITIVE_INFINITY;
                while (i < notes.size() && notes.get(i).positionInMeasure() - left <= .02) {
                    var n = notes.get(i++);
                    if (n.tupletDivisor() != 1 || n.crossStaffBeam() || (n.articulations() & NoteOrnament.GRACE) != 0)
                        return;
                    double d = n.beamCount() > 0 ? Math.scalb(1., -n.beamCount()) : n.unbeamedDurationBeats();
                    if (d <= 0) return;
                    advance = Math.min(advance, d * (2 - Math.scalb(1., -n.augmentationDots())));
                }
                sum += advance;
                shortest = Math.min(shortest, advance);
                longest = Math.max(longest, advance);
                attacks++;
            }
            if (attacks < 3) return;
            lanes++;
            int beats = (int) Math.round(sum + rests);
            if (beats < 2 || beats > 6 || Math.abs(beats - sum - rests) > .01) return;
            votes[beats]++;
            if (shortest == longest && attacks >= 4) uniform[beats]++;
            if (lastRow[beats] != row) {
                lastRow[beats] = row;
                systems[beats]++;
            }
        }

        boolean supports(int beats) {
            int rival = 0;
            for (int i = 2; i <= 6; i++) if (i != beats) rival = Math.max(rival, votes[i]);
            return votes[beats] >= 6 && votes[beats] >= 2 * rival && systems[beats] >= 2
                    && votes[beats] * 6 >= lanes && uniform[beats] >= 3;
        }
    }

    static Reading inspect(ScorePageInterpretation score, byte[] gray, byte[] raw, int width, int height) {
        if (score == null || gray == null || raw == null || width < 1 || height < 1
                || gray.length != (long) width * height || raw.length != gray.length
                || score.measures().size() < 6 || score.notes().isEmpty()) return Reading.NONE;
        var bars = score.measures();
        int size = bars.size();
        var hands = new ArrayList<List<ScoreNoteEvent>>(2 * size);
        for (int i = 0; i < 2 * size; i++) hands.add(new ArrayList<>());
        int unknown = 0;
        for (var n : score.notes()) {
            int bar = n.measureIndex();
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1 || bar < 0 || bar >= size)
                return Reading.NONE;
            if (n.clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN) unknown++;
            if (n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL)
                hands.get(2 * bar + n.staffIndex()).add(n);
        }
        if (unknown * 4 > score.notes().size()) return Reading.NONE;
        double[] rests = new double[2 * size];
        for (var r : score.rests())
            if (r.kind() == ScoreRestEvent.Kind.LITERAL && r.measureIndex() >= 0 && r.measureIndex() < size
                    && r.staffIndex() >= 0 && r.staffIndex() < 2)
                rests[2 * r.measureIndex() + r.staffIndex()] += r.durationBeats();

        var evidence = new Evidence();
        int paired = 0, upper = 0, lower = 0, dividers = 0, printed = 0;
        int highRow = -1, lowRow = -1;
        for (int i = 0; i < size; i++) {
            var bar = bars.get(i);
            if (i == 0 || !WrittenThreeBeatSpans.sameRow(bars.get(i - 1), bar)) evidence.row++;
            else {
                dividers++;
                var prior = bars.get(i - 1);
                if (WrittenThreeBeatSpans.separator(prior, (bar.left() + prior.right()) * .5f,
                        gray, raw, width, height)) printed++;
            }
            var top = hands.get(2 * i);
            var bottom = hands.get(2 * i + 1);
            if (!top.isEmpty() && !bottom.isEmpty()) paired++;
            for (var n : top) if (n.clefBottomDiatonic() == ScoreNoteEvent.CLEF_TREBLE && highRow != evidence.row) {
                upper++;
                highRow = evidence.row;
            }
            for (var n : bottom) if (n.clefBottomDiatonic() == ScoreNoteEvent.CLEF_BASS && lowRow != evidence.row) {
                lower++;
                lowRow = evidence.row;
            }
            evidence.count(top, rests[2 * i]);
            evidence.count(bottom, rests[2 * i + 1]);
        }
        if (paired * 2 < size || upper < 2 || lower < 2 || printed < 3 || printed * 2 < dividers)
            return Reading.NONE;
        var meters = score.meterChanges();
        if (!meters.isEmpty()) {
            var m = meters.get(0);
            if (m.measureIndex() != 0 || m.denominator() != 4 || m.numerator() < 2 || m.numerator() > 4)
                return Reading.NONE;
            return new Reading(evidence.supports(m.numerator()), 0);
        }
        for (int beats = 2; beats <= 4; beats++)
            if (evidence.supports(beats)) return new Reading(true, beats == 4 ? 0 : beats);
        // Free runs and opposite voices cannot vote by summing nominal lengths.
        // Require an independently closed opening and two later systems with
        // their own written pulse anchors. Never infer a new meter from them.
        if (unknown == 0 && paired * 4 >= size * 3 && !score.keyChanges().isEmpty()
                && score.keyChanges().get(0).measureIndex() == 0 && anchoredSystems(score))
            return new Reading(true, 0);
        return Reading.NONE;
    }

    private static boolean anchoredSystems(ScorePageInterpretation score) {
        var opening = ScoreNoteTiming.openingTiedQuarter(score);
        if (opening == null || ScoreNoteTiming.openingBeamPulse(
                score, opening, TerminalQuintuplet.clock(score)).isEmpty()) return false;
        var clock = DottedPianoClock.clock(score);
        var bars = score.measures();
        int previous = 0;
        int systems = 0;
        for (int i = 1; i < bars.size(); i++) {
            if (WrittenThreeBeatSpans.sameRow(bars.get(previous), bars.get(i))) continue;
            int placed = 0;
            for (var n : clock.keySet()) if (n.measureIndex() == i) placed++;
            if (placed < 4) continue;
            previous = i;
            if (++systems >= 2) return true;
        }
        return false;
    }
}
