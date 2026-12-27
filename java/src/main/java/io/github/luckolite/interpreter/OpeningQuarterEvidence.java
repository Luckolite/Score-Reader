// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** Guard against a damaged top digit collapsing the opening bar to one beat. */
final class OpeningQuarterEvidence {
    private OpeningQuarterEvidence() {}

    static List<ScoreMeterChange> filter(List<ScoreMeterChange> readings, List<ScoreNoteEvent> notes) {
        var single = new ScoreMeterChange(0, 1, 4);
        if (!readings.contains(single)) return readings;
        // A single voice can contain chords. Count each column once and
        // ignore grace notes, tuplets and notes without explicit beam evidence.
        int[] sixteenths = new int[4];
        float[] last = {-1f, -1f, -1f, -1f};
        for (var note : notes) {
            int bar = note.measureIndex();
            if (bar > 1 || note.staffCount() != 2 || note.beamCount() < 1
                    || note.beamCount() > 2 || note.tupletDivisor() > 1
                    || (note.articulations() & NoteOrnament.GRACE) != 0) continue;
            int lane = 2 * bar + note.staffIndex();
            if (note.positionInMeasure() - last[lane] < .04f) continue;
            last[lane] = note.positionInMeasure();
            sixteenths[lane] += note.beamCount() == 1 ? 2 : 1;
        }
        // Require more than twice the proposed bar length, corroborated
        // independently by both staves in the next measure.
        if (Math.max(sixteenths[0], sixteenths[1]) <= 8
                || Math.min(sixteenths[2], sixteenths[3]) <= 8) return readings;
        return readings.stream().filter(m -> !m.equals(single)).toList();
    }

    /** Resolve an unowned opening from musical duration and registered optical evidence. */
    static ScoreMeterChange recover(byte[] labels, byte[] prepared, byte[] source, int width, int height,
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests) {
        if (!pairedQuarterPulse(measures, notes, rests)) return null;
        var preparedMeter = openingReading(labels, prepared, width, height, measures, notes);
        var originalMeter = prepared == source ? preparedMeter
                : openingReading(labels, source, width, height, measures, notes);
        var quarter = new ScoreMeterChange(0, 1, 4);
        if (quarter.equals(preparedMeter) && quarter.equals(originalMeter)) return quarter;
        boolean noConflict = (preparedMeter == null || quarter.equals(preparedMeter))
                && (originalMeter == null || quarter.equals(originalMeter));
        return noConflict && pairedOpenQuarterContour(
                labels, prepared, source, width, height, measures, notes) ? quarter : null;
    }

    private static ScoreMeterChange openingReading(byte[] labels, byte[] gray, int width, int height,
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes) {
        for (var meter : MeterFontMatcher.standaloneReadings(labels, gray, width, height, measures, notes)) {
            if (meter.measureIndex() == 0) return meter;
        }
        return null;
    }

    /** Each of three measures needs a simultaneous, undotted quarter attack on both staves. */
    private static boolean pairedQuarterPulse(List<MeasureRegion> measures, List<ScoreNoteEvent> notes,
            List<ScoreRestEvent> rests) {
        if (measures.size() < 3 || rests.stream().anyMatch(rest -> rest.measureIndex() < 3)) return false;
        int[] staffMasks = new int[3];
        float[] left = {1f, 1f, 1f};
        float[] right = {0f, 0f, 0f};
        for (var note : notes) {
            int bar = note.measureIndex();
            if (bar >= 3) continue;
            if (note.staffCount() != 2 || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL || note.tiedFromPrevious()
                    || note.augmentationDots() != 0 || note.beamCount() != 0 || note.tupletDivisor() != 1
                    || note.unbeamedDurationBeats() != 1f || note.followingRestBeats() != 0
                    || note.leadingRestBeats() != 0 || (note.articulations() & NoteOrnament.GRACE) != 0) {
                return false;
            }
            staffMasks[bar] |= 1 << note.staffIndex();
            left[bar] = Math.min(left[bar], note.positionInMeasure());
            right[bar] = Math.max(right[bar], note.positionInMeasure());
        }
        for (int bar = 0; bar < staffMasks.length; bar++) {
            if (staffMasks[bar] != 3 || right[bar] - left[bar] > .12f) return false;
        }
        return true;
    }

    private static boolean pairedOpenQuarterContour(byte[] labels, byte[] prepared, byte[] source,
            int width, int height, List<MeasureRegion> measures, List<ScoreNoteEvent> notes) {
        var page = MeterCandidateSourcePolicy.pageCandidates(labels, prepared, width, height, measures, notes);
        var accepted = new java.util.ArrayList<MeterChangeDetector.Crop>();
        for (var crop : page.crops()) {
            if (MeterChangeDetector.followingMeasure(crop, width, height, measures) != 0
                    || !MeterChangeDetector.precedesNotes(crop, labels, prepared, width, height, 0, measures, notes)
                    || !OpenQuarterMeterContour.proves(prepared, width, crop)
                    || source != prepared && !OpenQuarterMeterContour.proves(source, width, crop)) continue;
            for (var first : accepted) if (separateMeterCopies(first, crop)) return true;
            accepted.add(crop);
        }
        return false;
    }
    private static boolean separateMeterCopies(MeterChangeDetector.Crop a, MeterChangeDetector.Crop b) {
        float gap = Math.max(a.gap(), b.gap());
        return gap > 0 && Math.min(a.gap(), b.gap()) >= .8f * gap
                && Math.abs(a.firstLine() - b.firstLine()) >= 5f * gap
                && Math.abs((a.left() - b.left()) + (a.right() - b.right())) <= 1.4f * gap;
    }
}
