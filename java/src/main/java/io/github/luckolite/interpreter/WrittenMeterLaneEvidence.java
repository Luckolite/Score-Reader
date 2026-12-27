// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import java.util.ArrayList;

/** Reliable written-lane durations for meter corroboration. */
final class WrittenMeterLaneEvidence {
    private WrittenMeterLaneEvidence() {}

    record BarTotals(List<Double> possible, List<Double> complete) {}

    private static java.util.Collection<List<ScoreNoteEvent>> metricLanes(List<ScoreNoteEvent> notes, int bar) {
        var lanes = new java.util.HashMap<ScoreStaffLane, List<ScoreNoteEvent>>();
        for (var note : notes)
            if (note.measureIndex() == bar && !ScoreNoteTiming.grace(note))
                lanes.computeIfAbsent(new ScoreStaffLane(note.staffCount(), note.staffIndex()),
                        ignored -> new ArrayList<>()).add(note);
        for (var lane : lanes.values())
            lane.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        return lanes.values();
    }

    static List<Double> reliableLaneTotals(List<ScoreNoteEvent> notes, int bar) {
        return possibleTotals(metricLanes(notes, bar));
    }

    static BarTotals barTotals(List<ScoreNoteEvent> notes, int bar) {
        var lanes = metricLanes(notes, bar);
        return new BarTotals(possibleTotals(lanes), completeTotals(lanes));
    }

    private static List<Double> completeTotals(java.util.Collection<List<ScoreNoteEvent>> lanes) {
        var totals = new ArrayList<Double>();
        for (var lane : lanes) {
            if (lane.stream().anyMatch(note -> note.beamCount() == 0 && note.unbeamedDurationBeats() == 0))
                continue;
            double total = completeSortedClock(lane);
            if (Double.isFinite(total)) totals.add(total);
        }
        return totals;
    }

    private static List<Double> possibleTotals(java.util.Collection<List<ScoreNoteEvent>> lanes) {
        var totals = new ArrayList<Double>();
        for (var lane : lanes) {
            double total = 0, duration = 0;
            float position = -1;
            boolean reliable = true;
            for (var note : lane) {
                if (note.crossStaffBeam()
                        || (note.beamCount() == 0 && note.unbeamedDurationBeats() == 0)) {
                    reliable = false;
                    break;
                }
                if (position < 0 || note.positionInMeasure() - position > .018f) {
                    total += duration;
                    duration = 0;
                    position = note.positionInMeasure();
                }
                duration =
                        Math.max(
                                duration,
                                ScoreNoteTiming.writtenDurationBeats(note)
                                        + note.followingRestBeats()
                                        + note.leadingRestBeats());
            }
            if (reliable && position >= 0) totals.add(total + duration);
        }
        return totals;
    }


    /** Cross-check an unusually long opening against complete, independently written lanes. */
    static ScoreMeterChange reviewLongOpening(ScoreMeterChange current, byte[] labels,
            byte[] prepared, byte[] source, int width, int height, List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests, int openingLimit) {
        if (openingLimit < 3 || (current != null && current.quarterBeats() < 8)
                || notes.isEmpty() || notes.stream().anyMatch(note -> note.staffCount() != 2
                        || note.crossStaffBeam() || note.kind() != ScoreNoteEvent.Kind.PITCHED)
                || rests.stream().anyMatch(rest -> rest.measureIndex() < openingLimit)) return current;
        double closed = repeatedPairedClock(notes, openingLimit);
        if (!Double.isFinite(closed) || (current == null && closed < 8)
                || current != null && current.quarterBeats() < closed * 2) return current;
        var preparedReading = openingGlyphs(labels, prepared, width, height, measures, notes);
        var sourceReading = prepared == source ? preparedReading
                : openingGlyphs(labels, source, width, height, measures, notes);
        if (current != null && (current.equals(preparedReading) || current.equals(sourceReading))) return current;
        if (preparedReading != null && preparedReading.equals(sourceReading)
                && preparedReading.quarterBeats() == closed) return preparedReading;
        // A recurrent odd-eighth clock can keep playback in time while the printed
        // sign is unread. Do not guess a simple versus compound integral clock.
        if (current != null && preparedReading == null && sourceReading == null
                && closed > 2 && closed < 4 && closed % 1 == .5) {
            return new ScoreMeterChange(0, (int) (closed * 2), 8);
        }
        return current;
    }

    /** A conflicting short read may omit part of the printed numerator. Require the
     * complete alternative to fit repeated closed bars before changing the opening. */
    static ScoreMeterChange reviewShortOpening(ScoreMeterChange current, byte[] labels,
            byte[] prepared, byte[] source, int width, int height, List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests, int openingLimit) {
        int sample = Math.min(6, openingLimit);
        if (current == null || current.quarterBeats() > 4 || sample < 3 || notes.isEmpty()
                || notes.stream().anyMatch(note -> note.staffCount() != 2 || note.crossStaffBeam()
                        || note.kind() != ScoreNoteEvent.Kind.PITCHED)
                || rests.stream().anyMatch(rest -> rest.measureIndex() < sample)) return current;
        double old = current.quarterBeats();
        var starts = new ArrayList<Double>();
        for (int bar = 0; bar < sample; bar++) {
            var complete = barTotals(notes, bar).complete();
            if (complete.size() == 2 && Math.min(complete.get(0), complete.get(1)) >= old + 1)
                starts.add(Math.min(complete.get(0), complete.get(1)));
        }
        if (starts.size() < 3 || starts.size() * 2 <= sample) return current;
        var raw = openingGlyphs(labels, source, width, height, measures, notes);
        if (raw == null || raw.quarterBeats() < old + 1) return current;
        var clean = source == prepared ? raw : openingGlyphs(labels, prepared, width, height, measures, notes);
        if (clean != null && !raw.equals(clean)) return current;
        double alternative = raw.quarterBeats();
        int compatible = 0, exact = 0;
        for (double beats : starts) {
            if (closeDuration(beats, alternative)) exact++;
            if (Math.abs(beats - alternative) <= .5) compatible++;
        }
        if (compatible < 3 || compatible * 2 <= sample) return current;
        return exact >= (clean == null ? 3 : 2) ? raw : current;
    }

    private static ScoreMeterChange openingGlyphs(byte[] labels, byte[] gray,
            int width, int height, List<MeasureRegion> measures, List<ScoreNoteEvent> notes) {
        for (var meter : MeterFontMatcher.standaloneReadings(labels, gray, width, height, measures, notes)) {
            if (meter.measureIndex() == 0) return meter;
        }
        return null;
    }

    private static double repeatedPairedClock(List<ScoreNoteEvent> notes, int limit) {
        int sample = Math.min(6, limit);
        double selected = Double.NaN;
        int agreeing = 0;
        for (int bar = 0; bar < sample; bar++) {
            var totals = barTotals(notes, bar);
            if (totals.complete().size() != 2) continue;
            double upper = totals.complete().get(0);
            if (upper != totals.complete().get(1)) continue;
            if (Double.isFinite(selected) && selected != upper) return Double.NaN;
            selected = upper;
            agreeing++;
        }
        return agreeing >= 3 && agreeing * 2 > sample ? selected : Double.NaN;
    }

    /** A complete repeated clock in a cropped grand staff can supply an omitted meter.
     * Independent stemmed voices sharing a column do not constitute one reliable clock. */
    static ScoreMeterChange croppedMeter(List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes, int width, int height) {
        if (width < 2L * height || measures.size() < 3 || notes.isEmpty()
                || notes.stream().anyMatch(n -> n.staffCount() != 2 || n.staffIndex() > 1))
            return null;
        float middle = (measures.get(0).top() + measures.get(0).bottom()) / 2;
        for (int i = 0; i < measures.size(); i++) {
            var bar = measures.get(i);
            if (bar.top() >= middle || bar.bottom() <= middle || bar.cadenceQuarterBeats() != 0
                    || i > 0 && measures.get(i - 1).equals(bar)) return null;
        }
        var lanes = new java.util.HashMap<Integer, List<ScoreNoteEvent>>();
        for (var note : notes) {
            lanes.computeIfAbsent(note.measureIndex() * 2 + note.staffIndex(),
                    ignored -> new ArrayList<>()).add(note);
        }
        double[][] clocks = new double[measures.size()][2];
        for (int bar = 0; bar < clocks.length; bar++) {
            for (int staff = 0; staff < 2; staff++) {
                var lane = lanes.get(bar * 2 + staff);
                clocks[bar][staff] = lane == null ? Double.NaN : completeClock(lane);
            }
        }
        int fullBars = 0;
        for (var bar : clocks) {
            if (closeDuration(bar[0], 4) || closeDuration(bar[1], 4)) fullBars++;
        }
        if (fullBars >= 2) return null;
        ScoreMeterChange suggested = null;
        for (double quarters : new double[]{1.5, 2, 3}) {
            int upper = 0, lower = 0, both = 0, supported = 0;
            for (var bar : clocks) {
                boolean a = closeDuration(bar[0], quarters), b = closeDuration(bar[1], quarters);
                if (a) upper++;
                if (b) lower++;
                if (a && b) both++;
                if (a || b) supported++;
            }
            if (supported < 3 || supported * 2 <= clocks.length
                    || Math.max(upper, lower) < 3 && both < 2) continue;
            if (suggested != null) return null;
            suggested = quarters == 1.5 ? new ScoreMeterChange(0, 3, 8)
                    : new ScoreMeterChange(0, (int) quarters, 4);
        }
        return suggested;
    }

    static double completeClock(List<ScoreNoteEvent> lane) {
        lane.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        return completeSortedClock(lane);
    }

    private static double completeSortedClock(List<ScoreNoteEvent> lane) {
        float first = lane.get(0).positionInMeasure(), column = first;
        int columns = 1, stems = 0;
        double total = 0, duration = 0;
        for (var note : lane) {
            if (note.crossStaffBeam() || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ScoreNoteTiming.grace(note)) return Double.NaN;
            double written = ScoreNoteTiming.writtenDurationBeats(note);
            if (!Double.isFinite(written)) return Double.NaN;
            if (note.positionInMeasure() - column > .018f) {
                total += duration;
                duration = 0;
                stems = 0;
                column = note.positionInMeasure();
                columns++;
            }
            if (note.stemDirection() != 0) stems |= note.stemDirection() > 0 ? 1 : 2;
            if (stems == 3) return Double.NaN;
            duration = Math.max(duration, written + note.leadingRestBeats() + note.followingRestBeats());
        }
        total += duration;
        if (columns < 2 || total <= 0 || first > .25f
                || column + duration / total < .78 || column + duration / total > 1.28)
            return Double.NaN;
        return total;
    }

    static boolean closeDuration(double left, double right) {
        return Math.abs(left - right) < .04;
    }

    /** Resolve a text/font disagreement using the first written bars after an opening multi-rest. */
    static String corroborateOpeningRestMeter(int measure, String ocr,
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes,
            java.util.function.Supplier<String> readFont) {
        if (measure != 0 || measures.size() < 4 || !ocr.matches("[1-9][0-9]?/(?:2|4|8|16|32)"))
            return ocr;
        int firstWritten = 1;
        while (firstWritten < measures.size() && measures.get(0).equals(measures.get(firstWritten)))
            firstWritten++;
        if (firstWritten == 1 || firstWritten + 1 >= measures.size()) return ocr;
        int limit = Math.min(measures.size(), firstWritten + 3);
        var textMeter = meterAt(firstWritten, ocr);
        if (!MeterChangeDetector.contradictedByWrittenBars(textMeter, notes, limit)) return ocr;

        String font = readFont.get();
        if (font.equals(ocr) || !font.matches("[1-9][0-9]?/(?:2|4|8|16|32)")) return ocr;
        var printedMeter = meterAt(firstWritten, font);
        return printedMeter.denominator() == textMeter.denominator()
                        && MeterChangeDetector.resolveConflict(java.util.Set.of(printedMeter), notes, limit) != null
                ? font : ocr;
    }

    private static ScoreMeterChange meterAt(int measure, String meter) {
        int slash = meter.indexOf('/');
        return new ScoreMeterChange(measure, Integer.parseInt(meter.substring(0, slash)),
                Integer.parseInt(meter.substring(slash + 1)));
    }

    static boolean supportsWrittenBar(ScoreMeterChange meter, List<ScoreNoteEvent> notes) {
        return reliableLaneTotals(notes, meter.measureIndex()).stream()
                .anyMatch(total -> closeDuration(total, meter.quarterBeats()));
    }
}
