// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** Resolve compact flats and interrupted sharps from printed accidental strokes. */
final class BowlAccidental {
    private BowlAccidental() {}

    private static final int FLAT_WITH_NATURAL = -3;

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] labels, byte[] g,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = score.notes();
        if (staffs.size() < 2 || notes.size() > 1024 || g == null || labels == null
                || g.length != (long) w * h || labels.length != g.length) return score;
        if (staffs.size() > 2) return ensembleSharps(score, labels, g, w, h, staffs);
        ArrayList<ScoreNoteEvent> fixed = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            boolean contrary = n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                    && n.staffStep() <= -2 && n.stemDirection() == 1 && n.beamCount() == 1;
            if (n.staffCount() != 2 || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || (n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FLAT && !contrary)) continue;
            var bar = score.measures().get(n.measureIndex());
            float span = (bar.right() - bar.left()) * w;
            float gap = staffs.get(n.staffIndex()).gap();
            int x = Math.round(bar.left() * w + n.positionInMeasure() * span);
            int y = Math.round(n.pageY() * h);
            int value = detect(labels, g, w, h, x, y, gap);
            // A terminal beamed attack has no subsequent accidental to carry.
            if (value == 0 && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && n.beamCount() >= 2 && n.stemDirection() != 0 && !n.crossStaffBeam()
                    && !ScoreNoteTiming.grace(n) && n.positionInMeasure() * span >= 2.5f * gap
                    && brokenSharp(labels, g, w, h, x, y, gap)
                    && notes.stream().noneMatch(other -> other != n && other.measureIndex() == n.measureIndex()
                        && other.staffIndex() == n.staffIndex()
                        && (n.positionInMeasure() - other.positionInMeasure()) * span < 2.5f * gap))
                value = ScoreNoteEvent.ACCIDENTAL_SHARP;
            // An octave alone cannot disprove a chromatic alteration. Require
            // both an independently read flat and a matching chord member.
            if (contrary && (value != ScoreNoteEvent.ACCIDENTAL_FLAT || notes.stream().noneMatch(p ->
                    p.measureIndex() == n.measureIndex() && p.staffIndex() == n.staffIndex()
                    && p.clefBottomDiatonic() == n.clefBottomDiatonic() && p.staffStep() == n.staffStep() + 7
                    && p.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                    && p.stemDirection() == n.stemDirection() && p.beamCount() == n.beamCount()
                    && Math.abs(p.positionInMeasure() - n.positionInMeasure()) * span < .35f * gap))) continue;
            boolean displaced = value == FLAT_WITH_NATURAL;
            if (displaced) {
                if (notes.stream().noneMatch(p -> p.measureIndex() == n.measureIndex()
                        && p.staffIndex() == n.staffIndex() && p.staffStep() == n.staffStep() + 1
                        && Math.abs(p.positionInMeasure() - n.positionInMeasure()) * span < .35f * gap)) continue;
                value = ScoreNoteEvent.ACCIDENTAL_FLAT;
            }
            if (value == 0 || value == n.writtenAccidental()) continue;
            if (fixed == null) fixed = new ArrayList<>(notes);
            fixed.set(i, n.withWrittenAccidental(value));
            if (displaced) carrySecond(notes, fixed, i, labels, w, h, bar, gap);
            else if (value == ScoreNoteEvent.ACCIDENTAL_FLAT)
                carryRepeatedFlat(fixed, i, labels, w, h, bar, gap, contrary);
        }
        if (fixed == null) return score;
        return score.withNotes(fixed, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    // A flat recovered from ink late in recognition also applies to a later
    // attack in the same register. Stop at any possible new printed sign.
    static void carryRepeatedFlat(List<ScoreNoteEvent> notes, int owner, byte[] labels,
            int w, int h, MeasureRegion bar, float gap) {
        carryRepeatedFlat(notes, owner, labels, w, h, bar, gap, false);
    }

    private static void carryRepeatedFlat(List<ScoreNoteEvent> notes, int owner, byte[] labels,
            int w, int h, MeasureRegion bar, float gap, boolean correctedSharp) {
        var first = notes.get(owner);
        if (!(gap >= 6 && gap <= 48) || first.stemDirection() == 0) return;
        float span = (bar.right() - bar.left()) * w;
        float previous = first.positionInMeasure();
        for (int j = owner + 1; j < notes.size(); j++) {
            var n = notes.get(j);
            if (n.measureIndex() != first.measureIndex()) return;
            if (n.staffIndex() != first.staffIndex()) continue;
            if (n.clefBottomDiatonic() != first.clefBottomDiatonic()) return;
            if (n.staffStep() != first.staffStep()) continue;
            if (n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && !(correctedSharp && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP)
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.stemDirection() != first.stemDirection() || n.boundaryTies() != 0
                    || (n.positionInMeasure() - previous) * span < 1.6f * gap) return;
            if (!clearPrefix(labels, w, h, n, bar, gap)) return;
            notes.set(j, n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FLAT));
            previous = n.positionInMeasure();
        }
    }

    private static boolean clearPrefix(byte[] labels, int w, int h, ScoreNoteEvent n,
            MeasureRegion bar, float gap) {
        float span = (bar.right() - bar.left()) * w;
        int x = Math.round(bar.left() * w + n.positionInMeasure() * span);
        int y = Math.round(n.pageY() * h);
        if (x < 3 * gap || x >= w || y < 2 * gap || y + gap >= h) return false;
        int ink = 0;
        for (int v = y - Math.round(1.5f * gap); v <= y + .8f * gap; v++)
            for (int u = x - Math.round(2.4f * gap); u <= x - .72f * gap; u++)
                if (labels[v * w + u] == OmrMeasurePostProcessor.CLEF_OR_KEY) ink++;
        return ink < .12f * gap * gap;
    }

    // The flat belongs to the lower member of a second. Its next attack
    // can repeat the interval without a fresh sign within the same bar.
    private static void carrySecond(List<ScoreNoteEvent> notes, List<ScoreNoteEvent> fixed,
            int owner, byte[] labels, int w, int h, MeasureRegion bar, float gap) {
        var first = notes.get(owner);
        float span = (bar.right() - bar.left()) * w;
        for (int j = owner + 1; j < notes.size(); j++) {
            var n = notes.get(j);
            if (n.measureIndex() != first.measureIndex()) break;
            if (n.staffIndex() != first.staffIndex()) continue;
            if (n.clefBottomDiatonic() != first.clefBottomDiatonic()) return;
            if (n.staffStep() != first.staffStep()) continue;
            if (n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.tiedFromPrevious()
                    || n.staffCount() != 2 || n.boundaryTies() != 0 || n.beamCount() != first.beamCount()
                    || n.positionInMeasure() <= first.positionInMeasure()
                    || notes.stream().noneMatch(p -> p.measureIndex() == n.measureIndex()
                            && p.staffIndex() == n.staffIndex() && p.staffStep() == n.staffStep() + 1
                            && Math.abs(p.positionInMeasure() - n.positionInMeasure()) * span < .35f * gap)) return;
            if (clearPrefix(labels, w, h, n, bar, gap))
                fixed.set(j, n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FLAT));
            return;
        }
    }

    static int detect(byte[] labels, byte[] g, int w, int h, int x, int y, float gap) {
        if (!(gap >= 13 && gap <= 30) || x < 4 * gap || y < 2.35f * gap
                || y + 1.4f * gap >= h || x >= w) return 0;

        // In a chord of seconds, the natural above can push the flat one sign further left.
        for (int u = x - Math.round(2.62f * gap); u >= x - 3.14f * gap; u--) {
            if ((g[(y - Math.round(.86f * gap)) * w + u] & 255) > 158) continue;
            if (dark(g, w, u, y, gap, -.08f, .09f, -1.43f, .46f) > .7f
                    && dark(g, w, u, y, gap, .23f, .61f, -.81f, -.58f) < .34f
                    && dark(g, w, u, y, gap, .25f, .64f, -.54f, -.3f) > .47f
                    && dark(g, w, u, y, gap, .42f, .74f, -.15f, .15f) > .63f
                    && dark(g, w, u, y, gap, .19f, .5f, .3f, .47f) > .50f
                    && natural(g, w, u, y, gap)) return FLAT_WITH_NATURAL;
        }

        // A double flat has two bowls at the same height, each with its own upright.
        int first = 0;
        for (int u = x - Math.round(1.38f * gap); u >= x - 3.63f * gap; u--) {
            if ((g[(y - Math.round(.92f * gap)) * w + u] & 255) > 158 || !bowl(g, w, u, y, gap)) continue;
            if (first == 0) first = u;
            else if (first - u > .80f * gap && first - u < 1.17f * gap)
                return ScoreNoteEvent.ACCIDENTAL_DOUBLE_FLAT;
        }
        if (first == 0 || x - first > 2.13f * gap) return 0;

        // A single flat requires label support and must lack the right spine of a natural.
        int owned = 0;
        for (int v = y - Math.round(1.44f * gap); v <= y + .46f * gap; v++)
            if (labels[v * w + first] == OmrMeasurePostProcessor.CLEF_OR_KEY) owned++;
        if (owned <= gap) return 0;
        for (int i = first + Math.round(.35f * gap); i <= first + .85f * gap; i++)
            if (dark(g, w, i, y, gap, 0, .08f, -.4f, 1.25f) > .79f) return 0;
        return ScoreNoteEvent.ACCIDENTAL_FLAT;
    }

    private static boolean natural(byte[] g, int w, int x, int y, float gap) {
        for (int i = x + Math.round(.9f * gap); i <= x + 1.36f * gap; i++) {
            if (dark(g, w, i, y, gap, 0, .08f, -1.91f, .26f) < .87f) continue;
            for (int j = i + Math.round(.39f * gap); j <= i + .7f * gap; j++)
                if (dark(g, w, j, y, gap, 0, .08f, -1.28f, .99f) > .87f
                        && dark(g, w, j, y, gap, -.03f, .1f, -1.96f, -1.56f) < .5f) return true;
        }
        return false;
    }

    private static boolean bowl(byte[] g, int w, int x, int y, float gap) {
        return dark(g, w, x, y, gap, -.08f, .09f, -1.43f, .46f) >= .70f
                && dark(g, w, x, y, gap, .21f, .61f, -1.33f, -.72f) <= .50f
                && dark(g, w, x, y, gap, .25f, .64f, -.64f, -.32f) >= .31f
                && dark(g, w, x, y, gap, .21f, .37f, -.15f, .21f) <= .43f
                && dark(g, w, x, y, gap, .42f, .79f, -.18f, .13f) >= .53f
                && dark(g, w, x, y, gap, .21f, .5f, .26f, .52f) >= .47f
                && dark(g, w, x, y, gap, .28f, .61f, .77f, 1.13f) <= .32f;
    }

    private static float dark(byte[] g, int w, int x, int y, float gap, float l, float r, float t, float b) {
        int left = x + Math.round(l * gap), right = x + Math.round(r * gap);
        int top = y + Math.round(t * gap), bottom = y + Math.round(b * gap);
        int count = 0;
        for (int j = top; j < bottom; j++) for (int i = left; i < right; i++)
            if ((g[j * w + i] & 255) < 155) count++;
        return (float) count / ((right - left) * (bottom - top));
    }

    private static ScorePageInterpretation ensembleSharps(ScorePageInterpretation score, byte[] labels,
            byte[] g, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> fixed = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != staffs.size() || n.staffIndex() < 0 || n.staffIndex() >= staffs.size()
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.stemDirection() == 0 || n.beamCount() < 2
                    || n.crossStaffBeam() || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            var bar = score.measures().get(n.measureIndex());
            float span = (bar.right() - bar.left()) * w;
            float gap = staffs.get(n.staffIndex()).gap();
            int x = Math.round(bar.left() * w + n.positionInMeasure() * span);
            int y = Math.round(n.pageY() * h);
            if (n.positionInMeasure() * span < 2.5f * gap || !brokenSharp(labels, g, w, h, x, y, gap)) continue;
            if (notes.stream().anyMatch(other -> other != n && other.measureIndex() == n.measureIndex()
                    && other.staffIndex() == n.staffIndex()
                    && (n.positionInMeasure() - other.positionInMeasure()) * span < 2.5f * gap
                    && (other.positionInMeasure() - n.positionInMeasure()) * span < 1.1f * gap)) continue;
            if (fixed == null) fixed = new ArrayList<>(notes);
            fixed.set(i, n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP));
        }
        if (fixed == null) return score;
        return score.withNotes(fixed, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    // Staff lines can erase a strip through a printed sharp. Require both
    // projecting uprights, two rising crossbars, and independent label support.
    static boolean brokenSharp(byte[] labels, byte[] g, int w, int h, int x, int y, float gap) {
        if (!(gap >= 11 && gap <= 35 && x >= 2.5f * gap && x < w
                && y >= 1.6f * gap && y + 1.6f * gap < h)) return false;
        int votes = 0;
        for (int j = -13; j <= 13; j++)
            for (int k = 7; k <= 22; k++)
                if (labels[Math.round(y + .1f * j * gap) * w + x - Math.round(.1f * k * gap)]
                        == OmrMeasurePostProcessor.CLEF_OR_KEY) votes++;
        if (votes < 85) return false;
        for (int left = x - Math.round(2 * gap); left <= x - 1.25f * gap; left++) {
            for (int delta = Math.round(.45f * gap); delta <= .68f * gap; delta++) {
                int right = left + delta;
                int tips = 0;
                for (int j = 9; j <= 12; j++) {
                    int dy = Math.round(j * .1f * gap);
                    if ((g[(y - dy) * w + left] & 255) < 155) tips++;
                    if ((g[(y + dy) * w + right] & 255) < 155) tips++;
                }
                if (tips < 6) continue;
                int supported = 0;
                for (int j = -12; j <= 12; j++) {
                    int row = Math.round(y + j * .1f * gap) * w;
                    if ((g[row + left] & 255) < 155 && (g[row + right] & 255) < 155) supported++;
                }
                if (supported < 18) continue;
                if (rising(g, w, left, right, y, gap, -1) && rising(g, w, left, right, y, gap, 1)) return true;
            }
        }
        return false;
    }

    private static boolean rising(byte[] g, int w, int left, int right, int y, float gap, int sign) {
        int spur = Math.round(.17f * gap);
        int lo = left - spur, hi = right + spur;
        for (int j = 3; j <= 6; j++) {
            float cy = y + sign * j * .1f * gap;
            int hits = 0;
            for (int u = lo; u <= hi; u++) {
                int row = Math.round(cy + .32f * ((left + right) * .5f - u));
                if ((g[row * w + u] & 255) < 155) hits++;
            }
            if (hits >= hi - lo && (g[Math.round(cy - .17f * gap) * w + lo] & 255) >= 155
                    && (g[Math.round(cy + .17f * gap) * w + hi] & 255) >= 155) return true;
        }
        return false;
    }
}
