// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Carries evidence of a short opening bar to the meter-aware timing pass. */
final class OpeningMeasureLayout {
    private OpeningMeasureLayout() {}

    static List<ScoreNoteEvent> mark(
            List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests, List<MeasureRegion> measures) {
        if (measures.size() < 3 || notes.isEmpty()) return notes;
        MeasureRegion first = measures.get(0);
        float height = first.bottom() - first.top(), width = first.right() - first.left();
        List<Float> followingWidths = new ArrayList<>();
        for (int i = 1; i < measures.size(); i++) {
            MeasureRegion other = measures.get(i);
            if (Math.abs(other.top() - first.top()) > height * .25f
                    || Math.abs(other.bottom() - first.bottom()) > height * .25f) break;
            if (other.left() <= first.right()) return notes;
            followingWidths.add(other.right() - other.left());
        }
        if (followingWidths.size() < 2 || width <= 0) return notes;
        followingWidths.sort(Float::compare);
        if (width > followingWidths.get(followingWidths.size() / 2) * .5f) return notes;
        List<ScoreNoteEvent> opening = new ArrayList<>();
        for (ScoreNoteEvent note : notes) if (note.measureIndex() == 0) opening.add(note);
        if (opening.isEmpty()
                || opening.stream()
                        .anyMatch(
                                n ->
                                        n.positionInMeasure() < .4f
                                                || n.leadingRestBeats() > 0
                                                || n.followingRestBeats() > 0
                                                || n.tiedFromPrevious())
                || rests.stream().anyMatch(r -> r.measureIndex() == 0)) return notes;
        List<ScoreNoteEvent> result = new ArrayList<>();
        for (ScoreNoteEvent note : notes)
            result.add(note.measureIndex() == 0 ? note.withCompactOpening() : note);
        return List.copyOf(result);
    }

    // On a tilted opening, the third bar can drift away from the first one.
    // Follow consecutive neighbors only when the stack after the clef and both
    // attached beams bound a complete short group. This says nothing about meter.
    static List<ScoreNoteEvent> mark(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            List<MeasureRegion> measures, byte[] labels, byte[] gray, byte[] original, int w, int h) {
        var marked = mark(notes, rests, measures);
        if (marked != notes || measures.size() < 3 || notes.size() < 4 || labels == null
                || gray == null || original == null || gray == original || w <= 0 || h <= 0
                || gray.length != (long) w * h || labels.length != gray.length || original.length != gray.length)
            return marked;
        var bar = measures.get(0);
        float span = bar.right() - bar.left(), height = bar.bottom() - bar.top();
        float gap = height * h / 8.2f;
        if (!(span > 0 && gap >= 9 && gap <= 29)) return notes;
        for (int i = 1; i <= 2; i++) {
            var previous = measures.get(i - 1);
            var next = measures.get(i);
            if (next.left() <= previous.right() || (next.left() - previous.right()) * w > 2 * gap
                    || span > .42f * (next.right() - next.left())
                    || Math.abs(next.top() - previous.top()) > height * .25f
                    || Math.abs(next.bottom() - previous.bottom()) > height * .25f) return notes;
        }
        boolean second = false, third = false;
        int count = 0;
        float[] xs = new float[2], ys = new float[2];
        for (var n : notes) {
            if (n.measureIndex() == 1 || n.measureIndex() == 2) {
                if (n.staffCount() != 1) return notes;
                if (n.kind() == ScoreNoteEvent.Kind.PITCHED && n.positionInMeasure() <= .20f) {
                    if (n.measureIndex() == 1) second = true;
                    else third = true;
                }
            }
            if (n.measureIndex() != 0) continue;
            if (count == 2 || n.staffCount() != 1 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.beamCount() != 2 || n.stemDirection() > 0 || n.tiedFromPrevious()
                    || n.crossStaffBeam() || n.boundaryTies() != 0 || n.leadingRestBeats() > 0
                    || n.followingRestBeats() > 0 || n.tupletDivisor() != 1 || n.augmentationDots() != 0
                    || (n.articulations() & NoteOrnament.GRACE) != 0) return notes;
            xs[count] = (bar.left() + n.positionInMeasure() * span) * w;
            ys[count++] = n.pageY() * h;
        }
        if (!second || !third || count != 2 || xs[0] < bar.left() * w || xs[1] > bar.right() * w
                || bar.right() * w - xs[1] > 1.5f * gap
                || rests.stream().anyMatch(r -> r.measureIndex() == 0)) return notes;
        var rules = PrintedDirectionStaff.printedRules(gray, w, h, xs[0], bar.bottom() * h - 2.1f * gap, gap);
        if (rules == null) return notes;
        gap = rules[1];
        var stack = MeterSignatureGeometry.stackedSymbolMeterCrops(labels, w, h,
                Math.max(0, Math.round(bar.left() * w - 2 * gap)), Math.min(w - 1, Math.round(xs[0] - .4f * gap)),
                Math.round(rules[0] - 4 * gap), Math.round(rules[0]), gap, 0, true);
        if (stack.size() != 1 || stack.get(0).right() >= xs[0] || xs[0] - stack.get(0).right() > 2 * gap
                || PickupPairedGroupProof.find(gray, original, w, h, xs, ys, rules[0], gap, -1) == null) return notes;
        return notes.stream().map(n -> n.measureIndex() == 0 ? n.withCompactOpening() : n).toList();
    }
}
