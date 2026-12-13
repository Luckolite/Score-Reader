// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Reconciles short rest columns with note shafts, beam numerals and repeated figures. */
final class PrintedRestColumns {
    private final byte[] ink;
    private final int width;
    private final int height;
    private final float left;
    private final float span;
    private final float gap;
    private final float bottom;

    private PrintedRestColumns(MeasureRegion bar, byte[] ink, int width, int height) {
        this.ink = ink;
        this.width = width;
        this.height = height;
        left = bar.left() * width;
        span = (bar.right() - bar.left()) * width;
        gap = (bar.bottom() - bar.top()) * height / 8.2f;
        bottom = bar.bottom() * height - 2.1f * gap;
    }

    static CenteredWholeMeasureRest.OwnedSilence apply(List<ScoreNoteEvent> notes,
            List<ScoreRestEvent> rests, List<MeasureRegion> bars, byte[] raw, int width, int height) {
        var corrected = reconcile(rests, notes, bars, raw, width, height);
        if (corrected == rests) return new CenteredWholeMeasureRest.OwnedSilence(notes, rests);
        var edited = new ArrayList<>(notes);
        var removed = new java.util.HashSet<>(rests);
        removed.removeAll(corrected);
        for (var rest : removed) {
            // These are single-line bars with exactly one rejected rest. Discard its
            // encoded pause too, before the tuplet detector tests the intervening gap.
            for (int i = 0; i < notes.size(); i++) {
                var note = notes.get(i);
                if (note.measureIndex() != rest.measureIndex()) continue;
                if (note.followingRestBeats() == rest.durationBeats()) note = note.withFollowingRest(0);
                if (note.leadingRestBeats() == rest.durationBeats()) note = note.withLeadingRest(0);
                edited.set(i, note);
            }
        }
        var added = new java.util.HashSet<>(corrected);
        added.removeAll(rests);
        for (var rest : added) {
            int previous = -1;
            for (int i = 0; i < edited.size(); i++) {
                var note = edited.get(i);
                if (note.measureIndex() != rest.measureIndex()) continue;
                if (note.positionInMeasure() < rest.positionInMeasure()) {
                    if ((note.articulations() & NoteOrnament.GRACE) == 0) previous = i;
                } else {
                    if (previous < 0 && note.leadingRestBeats() == 0) edited.set(i, note.withLeadingRest(.5f));
                    break;
                }
            }
            if (previous >= 0 && edited.get(previous).followingRestBeats() == 0)
                edited.set(previous, edited.get(previous).withFollowingRest(.5f));
        }
        return new CenteredWholeMeasureRest.OwnedSilence(List.copyOf(edited), corrected);
    }

    static List<ScoreRestEvent> reconcile(List<ScoreRestEvent> rests, List<ScoreNoteEvent> notes,
            List<MeasureRegion> bars, byte[] raw, int width, int height) {
        if (raw == null || raw.length != (long) width * height || notes.isEmpty()) return rests;
        var byBar = new java.util.HashMap<Integer, List<ScoreRestEvent>>();
        for (var rest : rests)
            byBar.computeIfAbsent(rest.measureIndex(), ignored -> new ArrayList<>()).add(rest);
        ArrayList<ScoreRestEvent> result = null;
        for (int start = 0, end; start < notes.size(); start = end) {
            int index = notes.get(start).measureIndex();
            end = start + 1;
            while (end < notes.size() && notes.get(end).measureIndex() == index) end++;
            if (index < 0 || index >= bars.size() || end - start > 12 || end - start == 2) continue;
            var group = notes.subList(start, end);
            if (group.stream().anyMatch(n -> n.staffCount() != 1 || n.crossStaffBeam())) continue;
            var frame = new PrintedRestColumns(bars.get(index), raw, width, height);
            if (frame.gap < 6 || frame.gap > 60 || frame.span < frame.gap * 6) continue;
            var existing = byBar.getOrDefault(index, List.of());
            if (group.size() >= 3 && existing.size() == 1 && frame.alias(existing.get(0), group)) {
                if (result == null) result = new ArrayList<>(rests);
                result.remove(existing.get(0));
            } else {
                var recovered = frame.missing(group, existing);
                if (recovered.isEmpty()) continue;
                if (result == null) result = new ArrayList<>(rests);
                result.addAll(recovered);
            }
        }
        if (result == null) return rests;
        result.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return List.copyOf(result);
    }

    private boolean alias(ScoreRestEvent rest, List<ScoreNoteEvent> ns) {
        if (rest.staffCount() != 1 || rest.isFullMeasure()) return false;
        float x = left + span * rest.positionInMeasure();
        float y = rest.pageY() * height;
        if (rest.durationBeats() == .5 && y > bottom + gap) {
            // A light background illustration below the staff cannot supply a rest.
            for (var n : ns)
                if (Math.abs(x - x(n)) < gap && n.unbeamedDurationBeats() >= 2
                        && n.pageY() * height < bottom - 4 * gap
                        && density(x, y, -.6f, .6f, -.8f, .8f) < .025f) return true;
        }
        if (rest.durationBeats() != 1) return false;
        var last = ns.get(ns.size() - 1);
        var prev = ns.get(ns.size() - 2);
        if (last.beamCount() != 1 || prev.beamCount() != 1) return false;
        if (Math.abs(x - x(last)) < gap * .24f && last.pageY() * height > y + gap
                && x(last) - x(prev) > gap * 1.5f) {
            // A single up-stem at the edge of a beamed pair has no quarter-rest body.
            return density(x, y, -.38f, .26f, -.78f, .78f) < .21f
                    && density(x, y, .28f, .78f, -.78f, .78f) > .28f;
        }
        if (ns.size() != 3 || ns.get(0).augmentationDots() != 1
                || ns.get(0).unbeamedDurationBeats() != 1
                || x < x(prev) + gap || x > x(last) - gap
                || rest.pageHeight() * height > 2.55f * gap
                || Math.max(prev.pageY(), last.pageY()) * height > bottom - 5 * gap) return false;
        // A small numeral below an unbroken high-ledger beam.
        for (int col = Math.round(x(prev)); col < x(last) - gap; col++)
            if (density(col, y, -.08f, .08f, -1.12f, -.45f) < .35f) return false;
        return true;
    }

    private List<ScoreRestEvent> missing(List<ScoreNoteEvent> ns, List<ScoreRestEvent> rests) {
        int m = ns.get(0).measureIndex();
        if (ns.size() == 1 && rests.size() == 2 && ns.get(0).beamCount() == 1
                && ns.get(0).augmentationDots() == 0 && ns.get(0).positionInMeasure() < .2f) {
            var quarter = rests.get(0).durationBeats() == 1 ? rests.get(0) : rests.get(1);
            var half = quarter == rests.get(0) ? rests.get(1) : rests.get(0);
            if (quarter.durationBeats() == 1 && half.durationBeats() == 2
                    && quarter.positionInMeasure() < half.positionInMeasure()) {
                float next = left + span * quarter.positionInMeasure();
                return faintEighth(m, x(ns.get(0)) + 1.5f * gap, next - gap);
            }
        }
        if (rests.isEmpty() && ns.size() == 3 && ns.stream().allMatch(n -> n.beamCount() == 1)) {
            float step = x(ns.get(2)) - x(ns.get(1));
            if (Math.abs(x(ns.get(1)) - x(ns.get(0)) - step) > gap * .3f) return List.of();
            float target = x(ns.get(2)) + step;
            if (target > left + span - gap * .45f || step < 2 * gap) return List.of();
            var upper = find(m, target, bottom - 3.35f * gap);
            if (upper != null) {
                var lower = find(m, target, bottom - .35f * gap);
                if (lower == null) lower = find(m, target + step, bottom - .35f * gap);
                if (lower != null) return List.of(upper);
            }
        }
        if (rests.size() == 1 && ns.size() == 8 && rests.get(0).durationBeats() == .5
                && rests.get(0).positionInMeasure() > .45f && rests.get(0).positionInMeasure() < .6f) {
            float step = x(ns.get(4)) - x(ns.get(0));
            for (int i = 0; i < 4; i++)
                if (ns.get(i).beamCount() != ns.get(i + 4).beamCount()
                        || Math.abs(x(ns.get(i + 4)) - x(ns.get(i)) - step) > gap * .3f)
                    return List.of();
            var rest = find(m, left + span * rests.get(0).positionInMeasure() - step, bottom - 2 * gap);
            if (rest != null) return List.of(rest);
        }
        if (rests.isEmpty() && ns.size() == 6 && ns.get(0).unbeamedDurationBeats() == 1
                && ns.get(3).unbeamedDurationBeats() == 1) {
            for (int i : new int[]{1, 2, 4, 5})
                if ((ns.get(i).articulations() & NoteOrnament.GRACE) == 0) return List.of();
            var first = find(m, x(ns.get(2)) + gap, bottom - 2 * gap);
            var second = find(m, x(ns.get(5)) + gap, bottom - 2 * gap);
            if (first != null && second != null) return List.of(first, second);
        }
        return List.of();
    }

    // The flag bulb can survive thresholding even when the descending stroke is pale.
    private List<ScoreRestEvent> faintEighth(int m, float start, float end) {
        float y = bottom - 2 * gap;
        if (y < gap || y + gap >= height || start < gap || end + gap >= width) return List.of();
        for (int x = Math.round(start); x < end; x++) {
            if (density(x, y, -.48f, -.06f, -.74f, -.35f) < .16f) continue;
            int hits = 0;
            for (int k = 0; k < 8; k++) {
                float dy = .12f + k * .09f;
                int row = Math.round(y + dy * gap);
                int col = Math.round(x + (.34f - .43f * dy) * gap);
                int offset = Math.round(.44f * gap);
                int pos = row * width + col;
                int sides = Math.min(ink[pos - offset] & 255, ink[pos + offset] & 255);
                int core = Math.min(ink[pos] & 255,
                        Math.min(ink[pos - 1] & 255, ink[pos + 1] & 255));
                if (sides - core >= 18) hits++;
            }
            if (hits >= 7) return List.of(new ScoreRestEvent(m, (x - left) / span,
                    y / height, 1.7f * gap / height, 0, 1, .5));
        }
        return List.of();
    }

    private float x(ScoreNoteEvent n) {
        return left + span * n.positionInMeasure();
    }

    private ScoreRestEvent find(int m, float target, float y) {
        if (target < left + gap * .5f || target > left + span - gap * .5f) return null;
        for (int offset : new int[]{0, -1, 1, -2, 2}) {
            float x = target + offset * gap * .12f;
            if (density(x, y, -.53f, -.08f, -.74f, -.32f) < .24f
                    || density(x, y, -.53f, -.24f, .19f, .68f) > .26f
                    || density(x, y, .28f, .58f, .19f, .68f) > .25f) continue;
            int hits = 0;
            for (int k = -4; k <= 6; k++) {
                float dy = k * .125f;
                if (density(x + (.15f - .35f * dy) * gap, y + dy * gap,
                        -.16f, .16f, -.06f, .06f) > .12f) hits++;
            }
            if (hits >= 9) return new ScoreRestEvent(m, (x - left) / span,
                    y / height, 1.7f * gap / height, 0, 1, .5);
        }
        return null;
    }

    private float density(float x, float y, float l, float r, float t, float b) {
        int x0 = Math.round(x + gap * l), x1 = Math.round(x + gap * r);
        int y0 = Math.round(y + gap * t), y1 = Math.round(y + gap * b);
        if (x0 < 0 || x1 >= width || y0 < 0 || y1 >= height) return 0;
        int count = 0;
        for (int row = y0; row <= y1; row++)
            for (int col = x0; col <= x1; col++)
                if ((ink[row * width + col] & 255) < 155) count++;
        return (float) count / ((x1 - x0 + 1) * (y1 - y0 + 1));
    }
}
