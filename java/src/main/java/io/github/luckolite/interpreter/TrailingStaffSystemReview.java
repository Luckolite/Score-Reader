// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Rereads a physically separated grand staff beyond the end of a decoded page. */
final class TrailingStaffSystemReview {
    private TrailingStaffSystemReview() {}

    record Plan(float previousBottom, List<Integer> clefs, StaffRosterReview.Evidence evidence,
            List<StaffRosterReview.Crop> crops) {}

    static Plan plan(ScorePageInterpretation score, byte[] labels, byte[] gray, int width, int height) {
        if (width < 1024 || score.measures().isEmpty() || (long) width * height != gray.length
                || labels.length != gray.length) return null;
        int last = score.measures().size() - 1;
        var clefs = new int[] { ScoreNoteEvent.CLEF_UNKNOWN, ScoreNoteEvent.CLEF_UNKNOWN };
        for (var note : score.notes()) {
            if (note.measureIndex() != last) continue;
            if (note.staffCount() != 2 || note.staffIndex() < 0 || note.staffIndex() > 1
                    || note.clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN || note.boundaryTies() != 0)
                return null;
            int staff = note.staffIndex(), clef = note.clefBottomDiatonic();
            if (clefs[staff] != ScoreNoteEvent.CLEF_UNKNOWN && clefs[staff] != clef) return null;
            clefs[staff] = clef;
        }
        if (clefs[0] == ScoreNoteEvent.CLEF_UNKNOWN || clefs[1] == ScoreNoteEvent.CLEF_UNKNOWN) return null;
        float previousBottom = 0;
        for (var bar : score.measures()) previousBottom = Math.max(previousBottom, bar.bottom());
        int top = Math.round(previousBottom * height) + 9;
        if (top < 0 || height - top < 32) return null;
        var found = StaffRosterReview.find(Arrays.copyOfRange(labels, top * width, labels.length),
                Arrays.copyOfRange(gray, top * width, gray.length), width, height - top);
        if (found == null) return null;
        var upper = found.upper();
        var lower = found.lower();
        float gap = upper.gap();
        if (upper.top() < gap || top + upper.top() - previousBottom * height > 12 * gap) return null;
        var evidence = new StaffRosterReview.Evidence(shift(upper, top), shift(lower, top),
                found.left(), found.right());
        var main = StaffRosterReview.Crop.system(evidence.right(), 1280, top, height);
        var check = StaffRosterReview.Crop.system(Math.min(width, evidence.right() + 24), 1536, top - 6, height);
        if (main.height() < 1 || check.height() < 1 || main.pixels() + check.pixels() > 20_000_000) return null;
        return new Plan(previousBottom, List.of(clefs[0], clefs[1]), evidence, List.of(main, check));
    }

    private static StaffRosterReview.Rail shift(StaffRosterReview.Rail rail, int top) {
        return new StaffRosterReview.Rail(rail.top() + top, rail.bottom() + top, rail.gap());
    }

    static ScorePageInterpretation append(ScorePageInterpretation primary, ScorePageInterpretation a,
            ScorePageInterpretation b, Plan plan, byte[] labels, byte[] gray, int width, int height) {
        var first = plan.crops().get(0);
        var second = plan.crops().get(1);
        int[] clefs = { plan.clefs().get(0), plan.clefs().get(1) };
        if (!simpleTail(a) || !simpleTail(b)
                || !StaffRosterReview.corroboratesComplete(a, first, b, second, plan.evidence(),
                        labels, gray, width, height, 1, clefs)) return primary;

        int offset = primary.measures().size();
        var measures = new ArrayList<>(primary.measures());
        for (var bar : a.measures()) {
            float top = first.sourceY(bar.top(), height) / height;
            float bottom = first.sourceY(bar.bottom(), height) / height;
            if (top <= plan.previousBottom() || bottom <= top || bottom > 1) return primary;
            measures.add(new MeasureRegion(first.sourceX(bar.left()) / width, first.sourceX(bar.right()) / width,
                    top, bottom, bar.cadenceQuarterBeats()));
        }

        var notes = new ArrayList<ScoreNoteEvent>(primary.notes());
        var owners = new ArrayList<Integer>(notes.size() + a.notes().size());
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        for (var note : a.notes()) {
            notes.add(StaffRosterReview.rehome(note, note.measureIndex() + offset, note.staffIndex(),
                    note.positionInMeasure(), first.sourceY(note.pageY(), height) / height));
            owners.add(-1);
        }
        var edited = primary.withNotes(List.copyOf(notes), owners);
        return new ScorePageInterpretation(List.copyOf(measures), edited.notes(), edited.firstMeasureNumber(),
                edited.keyChanges(), edited.tempoChanges(), edited.meterChanges(), edited.rests(),
                edited.techniqueChanges(), edited.dynamicChanges(), edited.playbackDirections(),
                edited.expressiveEvents(), edited.slurSource(), edited.openingPickup(), edited.tremoloSource(),
                edited.multiRestGroups(), edited.beamSource(),
                primary.clockContextSource().afterNoteInsertions(owners).withMeasureCount(measures.size()));
    }

    private static boolean simpleTail(ScorePageInterpretation score) {
        return !score.openingPickup() && score.firstMeasureNumber() <= 0
                && score.keyChanges().isEmpty() && score.meterChanges().isEmpty()
                && score.beamSource().detachedColumns().isEmpty()
                && score.clockContextSource().voiceGroups().isEmpty()
                && score.notes().stream().noneMatch(note -> note.boundaryTies() != 0 || note.tiedFromPrevious());
    }
}
