// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Locates an independent pair of source staves in a gap before an already read system. */
final class GapStaffSystemReview {
    private GapStaffSystemReview() {}

    record Plan(int before, int system, List<Integer> clefs, StaffRosterReview.Evidence evidence,
            List<StaffRosterReview.Crop> crops, int sourceTop, int sourceBottom, Tone tone) {}

    static Plan plan(ScorePageInterpretation score, byte[] labels, byte[] gray, int width, int height) {
        if (width < 1024 || score.measures().isEmpty() || (long) width * height != gray.length
                || labels.length != gray.length) return null;
        var systems = SystemStaffRosterReview.systems(score.measures());
        var clefs = new int[systems.size()][2];
        for (int i = 0; i < systems.size(); i++)
            clefs[i] = pairedClefs(score, systems.get(i));
        Plan proposal = null;
        for (int i = 0; i < systems.size(); i++) {
            if (clefs[i] == null || i > 0 && !Arrays.equals(clefs[i - 1], clefs[i])) continue;
            var next = systems.get(i);
            if (next.first() == 0 && (score.firstMeasureNumber() > 0 || score.openingPickup())) continue;
            int top = i == 0 ? 0 : Math.round(systems.get(i - 1).bottom() * height) + 9;
            int bottom = Math.round(next.top() * height) - 9;
            if (top < 0 || bottom > height || bottom - top < 32) continue;
            var candidate = candidate(labels, gray, width, top, bottom, next.first(), i, clefs[i]);
            if (candidate != null) {
                if (proposal != null) return null;
                proposal = candidate;
            }
        }
        return proposal;
    }

    private static int[] pairedClefs(ScorePageInterpretation score, SystemStaffRosterReview.Bars bars) {
        int unknown = ScoreNoteEvent.CLEF_UNKNOWN;
        int[] clefs = { unknown, unknown };
        for (var note : score.notes()) {
            if (!bars.contains(note.measureIndex())) continue;
            int lane = note.staffIndex(), clef = note.clefBottomDiatonic();
            if (note.staffCount() != 2 || lane < 0 || lane >= 2 || clef == unknown
                    || clefs[lane] != unknown && clefs[lane] != clef) return null;
            clefs[lane] = clef;
        }
        return clefs[0] == unknown || clefs[1] == unknown ? null : clefs;
    }

    private static Plan candidate(byte[] labels, byte[] gray, int width,
            int from, int to, int before, int system, int[] clefs) {
        int start = from * width, end = to * width;
        if (!enoughStaffLabels(labels, start, end)) return null;
        var local = Arrays.copyOfRange(gray, start, end);
        var semantics = Arrays.copyOfRange(labels, start, end);
        var source = StaffRosterReview.find(semantics, local, width, to - from);
        Tone tone = null;
        if (source == null) {
            tone = Tone.measure(semantics, local);
            if (tone == null) return null;
            tone.apply(local, 0, local.length);
            source = StaffRosterReview.find(semantics, local, width, to - from);
            if (source == null) return null;
        }
        var upper = shifted(source.upper(), from);
        var lower = shifted(source.lower(), from);
        float gap = Math.max(upper.gap(), lower.gap());
        var evidence = new StaffRosterReview.Evidence(upper, lower, source.left(), source.right());
        int top = Math.max(from, Math.round(upper.top() - gap * 4));
        int bottom = Math.min(to, Math.round(lower.bottom() + gap * 4));
        var first = StaffRosterReview.Crop.system(evidence.right(), 1280, top, bottom);
        var check = StaffRosterReview.Crop.system(Math.min(width, evidence.right() + 24), 1536,
                Math.max(from, top - 6), Math.min(to, bottom + 6));
        if (first.height() < 1 || check.height() < 1 || first.pixels() + check.pixels() > 20_000_000) return null;
        return new Plan(before, system, List.of(clefs[0], clefs[1]), evidence, List.of(first, check), from, to, tone);
    }

    private static boolean enoughStaffLabels(byte[] labels, int start, int end) {
        // The staff fitter requires three supported staff pixels in each of at least 96 columns.
        int count = 0;
        for (int at = start; at < end; at++)
            if (labels[at] == OmrMeasurePostProcessor.STAFF && ++count >= 3 * 96) return true;
        return false;
    }

    private static StaffRosterReview.Rail shifted(StaffRosterReview.Rail r, int y) {
        return new StaffRosterReview.Rail(r.top() + y, r.bottom() + y, r.gap());
    }

    static ScorePageInterpretation recover(ScorePageInterpretation original, ScorePageInterpretation a,
            ScorePageInterpretation b, Plan plan, byte[] labels, byte[] gray, int width, int height) {
        if (!TrailingStaffSystemReview.simpleTail(a) || !TrailingStaffSystemReview.simpleTail(b)) return original;
        var first = plan.crops().get(0);
        var second = plan.crops().get(1);
        var proof = gray;
        if (plan.tone() != null) {
            proof = gray.clone();
            plan.tone().apply(proof, plan.sourceTop() * width, plan.sourceBottom() * width);
        }
        int[] clefs = { plan.clefs().get(0), plan.clefs().get(1) };
        if (!StaffRosterReview.corroboratesComplete(a, first, b, second, plan.evidence(),
                labels, proof, width, height, 1, clefs)) return original;
        var bars = new ArrayList<MeasureRegion>();
        for (var bar : a.measures())
            bars.add(new MeasureRegion(first.sourceX(bar.left()) / width, first.sourceX(bar.right()) / width,
                    first.sourceY(bar.top(), height) / height, first.sourceY(bar.bottom(), height) / height,
                    bar.cadenceQuarterBeats()));
        var notes = a.notes().stream().map(n -> StaffRosterReview.rehome(n, plan.before() + n.measureIndex(),
                n.staffIndex(), n.positionInMeasure(), first.sourceY(n.pageY(), height) / height)).toList();
        return ScoreMeasureInsertion.insert(original, plan.before(), plan.system(), bars, notes);
    }

    /** Relative contrast uses the original mask to sample ink, and never modifies the model input. */
    record Tone(int ink, int paper) {
        static Tone measure(byte[] labels, byte[] gray) {
            int[] ink = new int[256];
            int[] paper = new int[256];
            int inkCount = 0;
            for (int i = 0; i < labels.length; i++) {
                int value = gray[i] & 255;
                paper[value]++;
                if (labels[i] == OmrMeasurePostProcessor.STAFF || labels[i] == OmrMeasurePostProcessor.NOTEHEAD) {
                    ink[value]++;
                    inkCount++;
                }
            }
            if (inkCount < 100) return null;
            int dark = quantile(ink, inkCount / 8);
            int light = quantile(paper, (int) (gray.length * .9));
            return dark >= 95 && light - dark >= 48 ? new Tone(dark, light) : null;
        }

        private static int quantile(int[] histogram, int at) {
            for (int i = 0; i < histogram.length; i++) {
                at -= histogram[i];
                if (at < 0) return i;
            }
            return 255;
        }

        void apply(byte[] raster, int first, int end) {
            var table = new byte[256];
            for (int i = 0; i < table.length; i++)
                table[i] = (byte) Math.max(0, Math.min(255, 25 + (i - ink) * 220 / (paper - ink)));
            for (int i = first; i < end; i++) raster[i] = table[raster[i] & 255];
        }
    }
}
