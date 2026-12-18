// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** A new staff header after a closed exercise is not a playable measure. */
final class InterruptedStaffHeader {
    private InterruptedStaffHeader() {}

    static Recovery recover(List<MeasureRegion> measures, byte[] labels,
            byte[] gray, byte[] source, int width, int height) {
        return recover(measures, labels, gray, source, width, height,
                (pixels, w, h, crop) -> {
                    var reading = MeterFontMatcher.readCrop(pixels, w, h, crop);
                    return MusicalOcrEvidence.fontMeter(reading.text(), reading.topScore(),
                            reading.bottomScore(), java.util.Set.of(), java.util.Set.of());
                });
    }

    static Recovery recover(List<MeasureRegion> measures, byte[] labels,
            byte[] gray, byte[] source, int width, int height, SplitOpeningHeader.MeterReader meter) {
        if (gray == null || source == null || labels == null || meter == null
                || gray.length != (long) width * height
                || labels.length != gray.length || source.length != gray.length)
            return new Recovery(measures, List.of());
        ArrayList<MeasureRegion> retained = null;
        var openings = new ArrayList<Opening>();
        List<MeterChangeDetector.Crop> crops = null;
        for (int i = 1; i + 1 < measures.size(); i++) {
            var previous = measures.get(i - 1);
            var candidate = measures.get(i);
            var next = measures.get(i + 1);
            float gap = (candidate.bottom() - candidate.top()) * height / 8.2f;
            float left = candidate.left() * width, right = candidate.right() * width;
            float before = previous.right() * width, following = next.left() * width;
            if (gap < 10 || gap > 28 || candidate.cadenceQuarterBeats() != 0
                    || right - left < gap * 12 || right - left > gap * 36
                    || (previous.right() - previous.left()) * width > gap * 7
                    || left - before < gap * .4f || left - before > gap * 1.7f
                    || following - right < gap * .4f || following - right > gap * 1.7f
                    || Math.abs(previous.top() - candidate.top()) * height > gap * .35f
                    || Math.abs(next.top() - candidate.top()) * height > gap * .35f)
                continue;
            if (right - left > gap * 24) {
                var rules = PrintedDirectionStaff.printedRules(gray, width, height, left + gap * 15,
                        candidate.bottom() * height - 2.1f * gap, gap);
                if (rules == null || !blankPrefix(gray, width, height, left, rules[1],
                        rules[0] - rules[1] * 4, rules[0])) continue;
                if (crops == null) crops = MeterChangeDetector.candidates(labels, gray, width, height);
                var trimmed = trimMerged(candidate, crops, labels, gray, source, width, height,
                        before, left, right, gap, meter);
                if (trimmed != null) {
                    if (retained == null) retained = new ArrayList<>(measures);
                    retained.set(retained.indexOf(candidate), trimmed.measure());
                    openings.add(trimmed);
                }
                continue;
            }
            var normalized = headerMeter(gray, labels, width, height, candidate, before,
                    left, right, following, gap, meter, null);
            if (normalized == null || !normalized.equals(headerMeter(source, labels, width,
                    height, candidate, before, left, right, following, gap, meter,
                    normalized.crop()))) continue;
            openings.add(new Opening(next, normalized));
            if (retained == null) retained = new ArrayList<>(measures);
            retained.remove(candidate);
        }
        var split = SplitOpeningHeader.prove(measures, labels, gray, source, width, height, meter);
        if (!split.isEmpty()) {
            if (retained == null) retained = new ArrayList<>(measures);
            retained.remove(measures.get(0));
            for (var reading : split)
                openings.add(new Opening(measures.get(1),
                        new Reading(reading.numerator(), reading.denominator(), reading.crop())));
        }
        return retained == null
                ? new Recovery(measures, List.of())
                : new Recovery(List.copyOf(retained), List.copyOf(openings));
    }

    private record Reading(int numerator, int denominator, MeterChangeDetector.Crop crop) {}

    private record Opening(MeasureRegion measure, Reading reading) {}

    record Recovery(List<MeasureRegion> measures, List<Opening> openings) {
        Meters supplement(List<MeasureRegion> current, List<ScoreMeterChange> changes,
                List<MeterChangeDetector.Crop> headers) {
            if (openings.isEmpty()) return new Meters(changes, headers);
            var mergedChanges = new ArrayList<>(changes);
            var mergedHeaders = new ArrayList<>(headers);
            for (var opening : openings) {
                int index = current.indexOf(opening.measure());
                if (index < 0 || current.lastIndexOf(opening.measure()) != index) continue;
                var reading = opening.reading();
                var change = new ScoreMeterChange(index, reading.numerator(), reading.denominator());
                boolean conflict = mergedChanges.stream().anyMatch(
                        other -> other.measureIndex() == index && !other.equals(change));
                if (conflict) continue;
                if (!mergedChanges.contains(change)) mergedChanges.add(change);
                if (!mergedHeaders.contains(reading.crop())) mergedHeaders.add(reading.crop());
            }
            mergedChanges.sort(java.util.Comparator.comparingInt(ScoreMeterChange::measureIndex));
            return new Meters(List.copyOf(mergedChanges), List.copyOf(mergedHeaders));
        }
    }

    record Meters(List<ScoreMeterChange> changes, List<MeterChangeDetector.Crop> headers) {}

    /** Some region fits already join the header to its first playable measure. */
    private static Opening trimMerged(MeasureRegion bar, List<MeterChangeDetector.Crop> crops,
            byte[] labels, byte[] gray, byte[] source, int width, int height, float before,
            float left, float right, float gap, SplitOpeningHeader.MeterReader meter) {
        Opening proved = null;
        for (var crop : crops) {
            if (Math.abs(crop.gap() - gap) > gap * .15f
                    || crop.top() < bar.top() * height || crop.bottom() > bar.bottom() * height)
                continue;
            float headerRight = crop.left() + crop.gap() * .75f;
            int playable = Math.round(crop.right() - crop.gap() * .70f);
            if (headerRight - left < gap * 12 || headerRight - left > gap * 24
                    || playable - headerRight < gap * .4f || playable - headerRight > gap * 1.7f
                    || right - playable < gap * 5 || right - playable > gap * 16) continue;
            var decoded = headerMeter(gray, labels, width, height, bar, before,
                    left, headerRight, playable, gap, meter, crop);
            if (decoded == null || !decoded.equals(headerMeter(source, labels, width, height,
                    bar, before, left, headerRight, playable, gap, meter, crop))) continue;
            if (proved != null && (Math.abs(proved.measure().left() * width - playable) > gap * .25f
                    || proved.reading().numerator() != decoded.numerator()
                    || proved.reading().denominator() != decoded.denominator())) return null;
            proved = new Opening(new MeasureRegion(
                    playable / (float) width, bar.right(), bar.top(), bar.bottom()), decoded);
        }
        return proved;
    }

    private static Reading headerMeter(byte[] gray, byte[] labels, int width, int height,
            MeasureRegion bar, float before, float left, float right, float following, float guess,
            SplitOpeningHeader.MeterReader meter, MeterChangeDetector.Crop crop) {
        var rules = PrintedDirectionStaff.printedRules(
                gray, width, height, right - guess * 4, bar.bottom() * height - 2.1f * guess, guess);
        if (rules == null) return null;
        float gap = rules[1], top = rules[0] - 4 * gap;
        if (top < 0 || rules[0] >= height) return null;
        var staff = new PlayingTechniqueDetector.Staff(top, rules[0], gap, 0, 1);
        int boundary = PrintedCadenceDurations.boundaryColumn(
                gray, width, staff, (before + left) * .5f, false, true);
        if (boundary < 0) return null;
        int end = Math.round(left + gap * 5.8f);
        if (right > width || !blankPrefix(gray, width, height, left, gap, top, rules[0])) return null;
        int clefOrKey = 0, potentiallyPlayable = 0;
        for (int y = Math.round(top); y <= Math.round(rules[0]); y++) {
            for (int x = end; x < Math.round(right); x++) {
                byte label = labels[y * width + x];
                if (label == OmrMeasurePostProcessor.CLEF_OR_KEY) clefOrKey++;
                if (label == OmrMeasurePostProcessor.NOTEHEAD
                        || label == OmrMeasurePostProcessor.STEM_OR_REST) potentiallyPlayable++;
            }
        }
        if (clefOrKey < gap * gap * 4 || potentiallyPlayable > gap * gap * .22f) return null;
        if (crop == null) crop = new MeterChangeDetector.Crop(
                Math.round(right - gap * .75f), Math.round(top - gap * .18f),
                Math.round(following + gap * .9f), Math.round(rules[0] + gap * .22f),
                Math.round(top), gap);
        if (crop.left() < 0 || crop.right() > width || crop.top() < 0 || crop.bottom() > height
                || MeterHeaderInkGuard.owns(crop, labels, gray, width, height)) return null;
        var text = meter.read(gray, width, height, crop);
        if (text.isBlank()) return null;
        int slash = text.indexOf('/');
        if (slash < 1) return null;
        try {
            var parsed = new ScoreMeterChange(0, Integer.parseInt(text.substring(0, slash)),
                    Integer.parseInt(text.substring(slash + 1)));
            return new Reading(parsed.numerator(), parsed.denominator(), crop);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static boolean blankPrefix(byte[] gray, int width, int height, float left,
            float gap, float top, float bottom) {
        int start = Math.round(left + gap), end = Math.round(left + gap * 5.8f);
        if (start < 0 || end >= width) return false;
        for (int y : new int[] {Math.round(top), Math.round(bottom)}) {
            if (y < 2 || y + 2 >= height) return false;
            int ink = 0;
            for (int x = start; x <= end; x++) {
                if ((gray[(y - 1) * width + x] & 255) < 155
                        || (gray[y * width + x] & 255) < 155
                        || (gray[(y + 1) * width + x] & 255) < 155) ink++;
            }
            if (ink > gap * .65f) return false;
        }
        return true;
    }
}
