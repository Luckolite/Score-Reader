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

    record ExtendedOpening(ScoreMeterChange meter, List<ScoreNoteEvent> notes) {}

    /** Close both displaced-numeral crops, then verify the written clock independently. */
    static ExtendedOpening extendedOpening(ScoreMeterChange current, byte[] source, int width, int height,
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests, int openingLimit) {
        if (current != null && ((current.quarterBeats() != 3 && current.quarterBeats() != 4)
                || current.numerator() == 6 && current.denominator() == 8)
                || source == null || source.length != (long) width * height
                || measures.isEmpty() || openingLimit < 3
                || rests.stream().anyMatch(rest -> rest.measureIndex() < Math.min(6, openingLimit))) return null;
        if (repeatedPairedClock(notes, 1, openingLimit) != 3) return null;

        var opening = measures.get(0);
        float[] upper = openingRails(source, width, height, opening, notes, 0);
        if (upper == null) return null;
        float[] lower = openingRails(source, width, height, opening, notes, 1);
        if (lower == null) return null;
        float gap = (upper[1] + lower[1]) * .5f;
        float separation = lower[0] - upper[0];
        if (Math.abs(upper[1] - lower[1]) > .15f * gap || separation < 6.5f * gap || separation > 15 * gap)
            return null;
        float anchor = opening.left() * width;
        var frames = new float[][]{upper, lower};
        for (float shift : new float[]{0, -.25f, .25f, -.5f, .5f}) {
            float x = anchor + shift * gap;
            if (!ExtendedMeterCounters.sixEight(source, width, height, x, upper[0], upper[1])
                    || !ExtendedMeterCounters.sixEight(source, width, height, x, lower[0], lower[1])) continue;
            var retained = removeExtendedNumeralHeads(notes, opening, frames, x, width, height);
            if (retained != null && repeatedPairedClock(retained, openingLimit) == 3)
                return new ExtendedOpening(new ScoreMeterChange(0, 6, 8), retained);
        }
        return null;
    }

    private static List<ScoreNoteEvent> removeExtendedNumeralHeads(List<ScoreNoteEvent> notes,
            MeasureRegion opening, float[][] frames, float origin, int width, int height) {
        int[] claimed = new int[2];
        float[] firstAttack = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY};
        var suppressed = new java.util.HashSet<ScoreNoteEvent>();
        for (var note : notes) {
            if (note.measureIndex() != 0) continue;
            if (note.staffCount() != 2 || note.staffIndex() < 0 || note.staffIndex() > 1) return null;
            int staff = note.staffIndex();
            float first = frames[staff][0], gap = frames[staff][1];
            float x = (opening.left() + note.positionInMeasure() * (opening.right() - opening.left())) * width;
            float y = (note.pageY() * height - first) / gap;
            if (x >= origin + 2.55f * gap) {
                firstAttack[staff] = Math.min(firstAttack[staff], x);
                continue;
            }
            int slot = y >= .72f && y <= 1.8f ? 1 : y >= 2.35f && y <= 3.65f ? 2 : 0;
            if (slot == 0 || (claimed[staff] & slot) != 0 || x < origin + .18f * gap || x > origin + 2.25f * gap
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL || note.stemDirection() != 0
                    || note.unbeamedDurationBeats() != 4 || note.beamCount() != 0 || note.tupletDivisor() != 1
                    || note.augmentationDots() != 0 || note.crossStaffBeam() || note.tiedFromPrevious()
                    || note.boundaryTies() != 0 || note.leadingRestBeats() != 0 || note.followingRestBeats() != 0)
                return null;
            claimed[staff] |= slot;
            suppressed.add(note);
        }
        for (int i = 0; i < 2; i++)
            if (!Float.isFinite(firstAttack[i]) || firstAttack[i] - origin < 3.25f * frames[i][1]) return null;
        if (suppressed.isEmpty()) return notes;
        if (claimed[0] != 3 || claimed[1] != 3) return null;
        return notes.stream().filter(note -> !suppressed.contains(note)).toList();
    }

    private static float[] openingRails(byte[] gray, int width, int height, MeasureRegion bar,
            List<ScoreNoteEvent> notes, int staff) {
        int left = Math.round((bar.left() * .72f + bar.right() * .28f) * width);
        int right = Math.round((bar.left() * .16f + bar.right() * .84f) * width);
        int top = Math.max(0, Math.round(bar.top() * height));
        int bottom = Math.min(height, Math.round(bar.bottom() * height));
        int maxGap = Math.min(32, Math.round(.022f * width));
        if (left < 0 || right > width || right - left < 12 || top >= bottom || maxGap < 6) return null;
        var darkness = new float[bottom - top];
        for (int y=top; y<bottom; y++) {
            int sum = 0;
            for (int x=left; x<right; x++) sum += 255 - (gray[y*width+x] & 255);
            darkness[y-top] = sum / (255f * (right-left));
        }
        var support = new java.util.HashMap<Integer,Float>();
        for (var note : notes) {
            if (note.measureIndex() != 0 || note.staffCount() != 2 || note.staffIndex() != staff) continue;
            for (int spacing=6; spacing<=maxGap; spacing++) {
                int seed = Math.round(note.pageY()*height + (note.staffStep() * .5f - 4) * spacing) - top;
                for (int offset=-2; offset<=2; offset++) {
                    int first = seed + offset;
                    if (first < 1 || first + 4*spacing + 1 >= darkness.length) continue;
                    float line = 1, space = 0;
                    for (int i=0; i<5; i++) {
                        int y=first+i*spacing;
                        line = Math.min(line, Math.max(darkness[y], Math.max(darkness[y-1],darkness[y+1])));
                        if (i < 4) space += darkness[y+(spacing+1)/2];
                    }
                    if (line < .26f || line - space*.175f < .16f) continue;
                    int frame = first * (maxGap+1) + spacing;
                    support.merge(frame, line - space*.175f - Math.abs(offset)*.03f, Float::sum);
                }
            }
        }
        var best = support.entrySet().stream().max(java.util.Map.Entry.<Integer,Float>comparingByValue()
                .thenComparingInt(entry -> -entry.getKey())).orElse(null);
        if (best == null) return null;
        int code = best.getKey();
        return new float[]{top + code / (maxGap+1), code % (maxGap+1)};
    }

    private static ScoreMeterChange openingGlyphs(byte[] labels, byte[] gray,
            int width, int height, List<MeasureRegion> measures, List<ScoreNoteEvent> notes) {
        for (var meter : MeterFontMatcher.standaloneReadings(labels, gray, width, height, measures, notes)) {
            if (meter.measureIndex() == 0) return meter;
        }
        return null;
    }

    private static double repeatedPairedClock(List<ScoreNoteEvent> notes, int limit) {
        return repeatedPairedClock(notes, 0, limit);
    }

    private static double repeatedPairedClock(List<ScoreNoteEvent> notes, int firstBar, int limit) {
        int sample = Math.min(6, limit);
        double selected = Double.NaN;
        int agreeing = 0;
        for (int bar = firstBar; bar < sample; bar++) {
            var totals = barTotals(notes, bar);
            if (totals.complete().size() != 2) continue;
            double upper = totals.complete().get(0);
            if (upper != totals.complete().get(1)) continue;
            if (Double.isFinite(selected) && selected != upper) return Double.NaN;
            selected = upper;
            agreeing++;
        }
        return agreeing >= 3 && agreeing * 2 > sample - firstBar ? selected : Double.NaN;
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
