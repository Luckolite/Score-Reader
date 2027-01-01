// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.MeterSignatureGeometry.SignatureStaff;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Bounded crops of stacked signature glyphs, including signatures inside a system. */
public final class MeterChangeDetector {
    public record Crop(int left, int top, int right, int bottom, int firstLine, float gap) {}

    /** Engraved C / cut-C signs, independent of digit OCR; conflicting staff copies abstain. */
    public static List<ScoreMeterChange> commonTimeReadings(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes) {
        return uniqueRasterReadings(
                rasterCandidates(labels, gray, width, height, measures, notes, false, null, null));
    }

    /** Raster C, cut-C and complete stacked fours share one conflict decision per measure. */
    public static List<ScoreMeterChange> rasterMeterReadings(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes) {
        return uniqueRasterReadings(
                rasterMeterCandidates(labels, gray, width, height, measures, notes));
    }

    /** Preserve competing raster choices until the caller has merged its OCR evidence. */
    public static List<ScoreMeterChange> rasterMeterCandidates(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes) {
        return rasterCandidates(labels, gray, width, height, measures, notes, true, null, null);
    }

    /** Retry the opening on the prepared plane after all existing meter choices have run. */
    static ScoreMeterChange preparedOpeningSixEight(byte[] labels, byte[] gray, int width, int height,
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes) {
        if (measures.isEmpty() || !hasOpeningPair(notes)) return null;
        var bar = measures.get(0);
        float lead = (bar.bottom() - bar.top()) * height * .09f;
        if (notes.stream().anyMatch(note -> note.measureIndex() == 0
                && note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.positionInMeasure() * (bar.right() - bar.left()) * width < lead)) return null;
        var crops = candidates(labels, gray, width, height, measures, notes);
        return pairedOpeningSixEight(crops, labels, gray, width, height, measures, notes)
                ? new ScoreMeterChange(0, 6, 8) : null;
    }

    private static boolean hasOpeningPair(List<ScoreNoteEvent> notes) {
        return notes.stream().anyMatch(n -> n.measureIndex() == 0 && n.staffCount() == 2 && n.staffIndex() == 0)
                && notes.stream().anyMatch(n -> n.measureIndex() == 0 && n.staffCount() == 2 && n.staffIndex() == 1);
    }
    /** Independent printed copies can corroborate a weak or unusually engraved meter. */
    private static int pairedOpeningEngravedMeter(
            List<Crop> candidates, byte[] labels, byte[] gray, int width, int height,
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes) {
        if (measures.isEmpty() || candidates.size() < 2
                || notes.stream().noneMatch(n -> n.staffCount() == 2 && n.staffIndex() == 0)
                || notes.stream().noneMatch(n -> n.staffCount() == 2 && n.staffIndex() == 1))
            return 0;
        float opening = measures.get(0).left() * width;
        var copies = new ArrayList<EngravedMeterCopy>();
        for (var candidate : candidates) {
            float gap = candidate.gap(), center = (candidate.left() + candidate.right()) * .5f;
            float span = candidate.right() - candidate.left();
            if (gap < 9 || gap > 28 || span < gap * 1.35f || span > gap * 2.8f
                    || center < opening - gap * 3.5f || center > opening + gap * .65f
                    || followingMeasure(candidate, width, height, measures) != 0)
                continue;
            float hint = candidate.firstLine() + 4 * gap;
            var rules = PrintedDirectionStaff.printedRules(gray, width, height, center, hint, gap);
            if (rules == null) {
                // An opening on a curved staff can retain a crop from the global line phase.
                var above = PrintedDirectionStaff.printedRules(gray, width, height, center, hint - .7f * gap, gap);
                var below = PrintedDirectionStaff.printedRules(gray, width, height, center, hint + .7f * gap, gap);
                if ((above == null) == (below == null)) continue;
                rules = above == null ? below : above;
            }
            int first = Math.round(rules[0] - 4 * rules[1]);
            int pad = Math.max(2, Math.round(gap * .2f));
            if (Math.abs(first - candidate.firstLine()) > gap * .9f
                    || Math.abs(rules[1] - gap) > gap * .10f) continue;
            var crop = new Crop(candidate.left(), Math.max(0, first - pad), candidate.right(),
                    Math.min(height, Math.round(rules[0]) + pad + 1), first, rules[1]);
            if (precedesNotes(crop, labels, gray, width, height, 0, measures, notes))
                copies.add(new EngravedMeterCopy(crop, hasThreeFourCounters(gray, width, height, crop),
                        engravedTwoOverFour(labels, gray, width, height, crop)));
        }
        int reading = 0;
        for (int i = 0; i < copies.size(); i++) {
            var firstCopy = copies.get(i);
            var a = firstCopy.crop();
            for (int j = i + 1; j < copies.size(); j++) {
                var secondCopy = copies.get(j);
                var b = secondCopy.crop();
                float gap = (a.gap() + b.gap()) * .5f;
                float separation = Math.abs(a.firstLine() - b.firstLine());
                if (separation < gap * 6 || separation > gap * 15
                        || Math.abs(a.gap() - b.gap()) > gap * .11f
                        || Math.abs(a.left() + a.right() - b.left() - b.right()) > gap * 1.0f)
                    continue;
                boolean two = firstCopy.twoFour() && secondCopy.twoFour();
                boolean three = firstCopy.threeFour() || secondCopy.threeFour();
                if ((!two && !three) || !samePrintedMeterPair(gray, width, height, a, b)) continue;
                if (two && three) return 0;
                // A staff rule crossing the waist of a five can mimic the two bowls of a three.
                // Check the first matched pair once. Leave the actual reading to the font matcher.
                if (reading == 0 && three && PairedStaffHeader.pairedFiveFour(labels, gray, width, height, a, b))
                    return 0;
                int readingForPair = two ? 2 : 3;
                if (reading != 0 && reading != readingForPair) return 0;
                reading = readingForPair;
            }
        }
        return reading;
    }

    record OpeningMeterOwnership(List<ScoreNoteEvent> notes, ScoreMeterChange meter,
            PairedStaffHeader.TimeSign sign) {
        OpeningMeterOwnership(List<ScoreNoteEvent> notes, ScoreMeterChange meter) {
            this(notes, meter, null);
        }

        List<ScoreMeterChange> supplement(List<ScoreMeterChange> meters) {
            if (meter == null || meters.stream().anyMatch(existing -> existing.measureIndex() == 0))
                return meters;
            var result = new ArrayList<ScoreMeterChange>(meters.size() + 1);
            result.add(meter);
            result.addAll(meters);
            return result;
        }
    }

    /** Three aligned, independently readable copies establish a wide compound opening. */
    // Stacked identical digits may not be offered to OCR when both feet touch a rule.
    // Confirm a split crown, descending diagonal and broad low foot independently.
    static boolean stackedTwos(byte[] image, int w, int h, int x, int top, float g) {
        if (g < 11 || g > 32 || top < 0 || top + 4 * g >= h || x < g || x + g >= w) return false;
        for (int digit = 0; digit < 2; digit++) {
            int crown = 0, diagonal = 0, foot = 0;
            for (int dy = 0; dy < 2 * g; dy++) {
                int start = (Math.round(top + digit * 2 * g) + dy) * w + x;
                int left = 0, middle = 0, right = 0;
                for (int dx = -Math.round(.8f * g); dx <= .8f * g; dx++) {
                    if ((image[start + dx] & 255) >= 160) continue;
                    if (dx < -.25f * g) left++;
                    else if (dx > .25f * g) right++;
                    else middle++;
                }
                if (dy > .17f * g && dy < .87f * g && left >= .15f * g && right >= .17f * g
                        && middle < .20f * g) crown++;
                if (dy > 1.12f * g && dy < 1.60f * g && left + middle >= .18f * g
                        && left + middle < .78f * g && right < .17f * g) diagonal++;
                if (dy > 1.58f * g && dy < 1.93f * g && left + middle + right > .94f * g
                        && middle >= .35f * g && left >= .09f * g && right >= .14f * g) foot++;
            }
            if (crown < .24f * g || diagonal < .10f * g || foot < (digit == 0 ? 1 : .14f * g)) return false;
        }
        return true;
    }

    private static OpeningMeterOwnership ensembleCompoundOpening(byte[] labels, byte[] gray, byte[] source,
            int width, int height, List<MeasureRegion> measures, List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests) {
        if (measures.isEmpty() || labels == null || gray == null || source == null
                || labels.length != (long) width * height || gray.length != labels.length
                || source.length != labels.length
                || notes.stream().noneMatch(n -> n.measureIndex() == 0 && n.staffCount() >= 3)) return null;
        var bar = measures.get(0);
        int matches = 0;
        float last = -1, first = 0;
        for (var staff : RawStaffLineDetector.detectPrepared(gray, width, height)) {
            float gap = staff.gap();
            if (staff.center() < bar.top() * height || staff.center() > bar.bottom() * height
                    || gap < 11 || gap > 32 || (matches > 0 && staff.center() - last < 5 * gap)) continue;
            int left = Math.round(bar.left() * width);
            for (int cx = left; cx <= left + 1.5f * gap; cx++) {
                if (matches > 0 && Math.abs(first - cx) > gap * .4f) continue;
                if (!stackedTwos(gray, width, height, cx, staff.top(), gap)
                        || !stackedTwos(source, width, height, cx, staff.top(), gap)) continue;
                if (matches++ == 0) first = cx;
                last = staff.center();
                if (matches >= 3) {
                    float anchor = first;
                    var kept = notes.stream().filter(n -> n.measureIndex() != 0 || n.staffCount() < 3
                            || n.stemDirection() != 0 || n.beamCount() != 0 || n.unbeamedDurationBeats() < 4
                            || Math.abs((bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * width
                                    - anchor) > gap * .75f).toList();
                    return new OpeningMeterOwnership(kept, new ScoreMeterChange(0, 2, 2));
                }
                break;
            }
        }
        var copies = new ArrayList<Crop>();
        var printed = candidates(labels, gray, width, height);
        for (var c : printed) {
            float g = c.gap(), x = (c.left() + c.right()) * .5f;
            if (g < 11 || g > 32 || c.right() - c.left() < 2.1f * g || c.right() - c.left() > 3.2f * g
                    || Math.abs(x - bar.left() * width) > g * 1.5f
                    || c.firstLine() < bar.top() * height - g || c.firstLine() + 4 * g > bar.bottom() * height + g
                    || !printedTwelveEight(gray, width, height, c)
                    || !printedTwelveEight(source, width, height, c)) continue;
            if (copies.stream().anyMatch(other -> Math.abs(c.firstLine() - other.firstLine()) < 5 * g)) continue;
            copies.add(c);
        }
        for (var seed : copies) {
            float x = (seed.left() + seed.right()) * .5f, g = seed.gap();
            if (copies.stream().filter(c -> Math.abs((c.left() + c.right()) * .5f - x) < g * .50f
                    && Math.abs(c.gap() - g) < .13f * g).count() < 3) continue;
            var kept = notes.stream().filter(n -> n.measureIndex() != 0 || n.staffCount() < 3 || n.stemDirection() != 0 || n.beamCount() != 0 || n.unbeamedDurationBeats() < 4
                    || Math.abs((bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * width - x)
                            > g * 1.4f).toList();
            return new OpeningMeterOwnership(kept, new ScoreMeterChange(0, 12, 8));
        }
        return RepeatedTimeFigures.opening(printed, bar, notes, rests, gray, source, width, height);
    }

    /** Stem of 1 beside the upper bowl and foot of 2, over both openings of 8. */
    static boolean printedTwelveEight(byte[] gray, int width, int height, Crop c) {
        float g = c.gap(), x = (c.left() + c.right()) * .5f;
        int left = Math.round(x - g * 1.45f), right = Math.round(x + g * 1.45f);
        if (left < 0 || right >= width || c.firstLine() < 0 || c.firstLine() + 4 * g >= height) return false;
        int crown = 0, diagonal = 0, foot = 0, top = 0, bottom = 0;
        int[] starts = new int[3], ends = new int[3];
        for (int y = c.firstLine(); y < c.firstLine() + 4 * g; y++) {
            float line = (y - c.firstLine()) / g;
            int runs = 0;
            for (int i = left; i <= right && runs <= 3; ) {
                if ((gray[y * width + i] & 255) >= 160) { i++; continue; }
                int from = i++;
                while (i <= right && (gray[y * width + i] & 255) < 160) i++;
                if (i - from < g * .09f) continue;
                if (runs < 3) {
                    starts[runs] = from;
                    ends[runs] = i;
                }
                runs++;
            }
            if (runs < 2 || runs > 3 || starts[0] > x - g * .35f || ends[0] > x + g * .08f) continue;
            if (line < .89f && runs == 3 && starts[1] - ends[0] >= g * .14f
                    && starts[2] - ends[1] >= g * .13f && ends[2] > x + g * .7f) crown++;
            if (runs != 2) continue;
            if (line > 1.08f && line < 1.50f && starts[1] > x && ends[1] - starts[1] < g * .68f)
                diagonal++;
            if (line > 1.53f && line < 1.97f && ends[1] - starts[1] > g * .90f) foot++;
            if (starts[1] - ends[0] < g * .25f || ends[1] < x + g * .23f) continue;
            if (line > 2.25f && line < 2.80f) top++;
            if (line > 3.25f && line < 3.80f) bottom++;
        }
        return crown >= g * .20f && diagonal >= g * .12f && foot >= g * .08f
                && top >= g * .18f && bottom >= g * .18f;
    }


    static OpeningMeterOwnership captureOpeningMeterAlias(byte[] labels, byte[] gray, byte[] source,
            int width, int height, List<MeasureRegion> measures, List<ScoreNoteEvent> notes,
            List<ScoreRestEvent> rests) {
        var ensemble = ensembleCompoundOpening(labels, gray, source, width, height, measures, notes, rests);
        if (ensemble != null) return ensemble;
        var silent = RepeatedTimeFigures.silentPartner(labels, gray, source, width, height, measures, notes);
        if (silent != null) return silent;
        var compound = captureOpeningRestMeter(labels, gray, source, width, height, measures, notes, rests);
        if (compound.meter() != null) return compound;
        var sharp = openingSharpAlias(labels, gray, source, width, height, measures, notes);
        if (sharp != null) return new OpeningMeterOwnership(
                notes.stream().filter(n -> n != sharp).toList(), new ScoreMeterChange(0, 2, 4));
        var cut = pairedOpeningCutGlyph(gray, source, width, height, measures, notes,
                RawStaffLineDetector.detectPrepared(gray, width, height));
        if (cut != null) return cut;
        var duple = captureOpeningDupleAlias(labels, gray, source, width, height, measures, notes);
        if (duple.meter() != null) return duple;
        var common = captureCompactOpeningCommonTime(labels, gray, source, width, height, measures, notes, rests);
        if (common.meter() != null || measures.size() < 2 || measures.get(0) != measures.get(1)
                || notes.stream().anyMatch(note -> note.measureIndex() < 2)) return common;
        var first = rests.stream().filter(rest -> rest.measureIndex() == 0 && rest.isFullMeasure()
                && rest.staffIndex() == 0 && rest.staffCount() == 1).findFirst().orElse(null);
        if (first == null || rests.stream().noneMatch(rest -> rest.measureIndex() == 1
                && rest.isFullMeasure() && rest.staffCount() == 1 && rest.staffIndex() == 0)) return common;
        return CommonTimeMeter.countedOpeningCut(labels, gray, source, width, height, measures.get(0), first)
                ? new OpeningMeterOwnership(notes, new ScoreMeterChange(0, 2, 2)) : common;
    }

    /**
     * A compact open C can masquerade as a stemless half note when staff-line
     * exclusion separates its arc from its terminals. Keep the following
     * independently printed rest and the first actual attack. Note decoding
     * can already have removed the head alias before meter recognition runs.
     */
    private static OpeningMeterOwnership captureCompactOpeningCommonTime(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests) {
        var unchanged = new OpeningMeterOwnership(notes, null);
        if (measures.isEmpty() || gray == null || source == null || gray == source
                || labels == null || labels.length != (long) width * height
                || gray.length != labels.length || source.length != labels.length) return unchanged;
        var first = notes.stream().filter(n -> n.measureIndex() == 0)
                .sorted(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure))
                .limit(2).toList();
        if (first.isEmpty()) return unchanged;
        var openingHead = first.get(0);
        boolean hasAlias = first.size() == 2 && compactCommonTimeHeadAlias(openingHead, first.get(1));
        var attack = hasAlias ? first.get(1) : openingHead;
        if (attack.staffCount() != 1 || attack.staffIndex() != 0
                || attack.kind() != ScoreNoteEvent.Kind.PITCHED
                || attack.clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN
                || !hasAlias && attack.leadingRestBeats() != 1) return unchanged;
        var opening = measures.get(0);
        float span = (opening.right() - opening.left()) * width, left = opening.left() * width;
        float attackX = left + attack.positionInMeasure() * span;
        var silence = rests.stream().filter(r -> r.measureIndex() == 0 && r.staffIndex() == 0
                && r.staffCount() == 1 && (!hasAlias || r.positionInMeasure() > openingHead.positionInMeasure())
                && r.positionInMeasure() < attack.positionInMeasure()
                && r.durationBeats() == 1 && !r.isFullMeasure()).limit(2).toList();
        if (silence.size() != 1) return unchanged;
        float restX = left + silence.get(0).positionInMeasure() * span;
        var music = hasAlias ? notes.stream().filter(n -> n != openingHead).toList() : notes;
        var rawStaffs = RawStaffLineDetector.detectPrepared(gray, width, height);
        for (var geometry : MeterSignatureGeometry.signatureStaffs(labels, gray, width, height, rawStaffs)) {
            var staff = geometry.lines();
            float center = staff.center() / height, gap = staff.gap();
            float x = hasAlias ? left + openingHead.positionInMeasure() * span : left + gap * .8f;
            if (center < opening.top() || center > opening.bottom()
                    || gap < 9 || gap > 29 || restX - x < gap * 1.65f
                    || restX - x > gap * 4 || attackX - restX < gap * 1.35f) continue;
            var normalRules = PrintedDirectionStaff.printedRules(gray, width, height, x, staff.bottom(), gap);
            var rawRules = PrintedDirectionStaff.printedRules(source, width, height, x, staff.bottom(), gap);
            if (normalRules == null || rawRules == null || Math.abs(normalRules[0] - rawRules[0]) > gap * .20f
                    || Math.abs(normalRules[1] - rawRules[1]) > gap * .10f) continue;
            gap = Math.round((normalRules[1] + rawRules[1]) * .5f);
            int top = Math.round((normalRules[0] + rawRules[0]) * .5f - 4 * gap);
            int from = Math.max(0, Math.round(hasAlias ? x - gap * 5 : left - gap * .4f));
            int to = Math.min(width, Math.round(restX - gap * .55f));
            var prepared = CommonTimeMeter.darkOpeningSign(labels, gray, width, height, top, gap, from, to, 4);
            var original = CommonTimeMeter.darkOpeningSign(labels, source, width, height, top, gap, from, to, 4);
            if (prepared == null || original == null || Math.abs(prepared.left() - original.left()) > gap * .20f
                    || Math.abs(prepared.right() - original.right()) > gap * .20f
                    || Math.abs(prepared.firstLine() - original.firstLine()) > gap * .20f
                    || Math.abs(x - (original.left() + original.right()) * .5f) > gap * .40f
                    || hasAlias && (Math.abs((openingHead.pageY() * height - top) / gap - 2.85f) > .4f)
                    || followingMeasure(prepared, width, height, measures) != 0
                    || !precedesNotes(prepared, labels, gray, width, height, 0, measures, music)
                    || !PrintedQuarterRestBoundary.owns(gray, width, height, restX, top, top + 4 * gap, gap)
                    || !PrintedQuarterRestBoundary.owns(source, width, height, restX, top, top + 4 * gap, gap))
                continue;
            return new OpeningMeterOwnership(music, new ScoreMeterChange(0, 4, 4));
        }
        return unchanged;
    }


    private static boolean compactCommonTimeHeadAlias(ScoreNoteEvent head, ScoreNoteEvent next) {
        return head.staffIndex() == 0 && head.staffCount() == 1 && head.kind() == ScoreNoteEvent.Kind.PITCHED
                && head.clefBottomDiatonic() == next.clefBottomDiatonic()
                && head.positionInMeasure() <= .20f && head.unbeamedDurationBeats() == 2
                && head.stemDirection() == 0 && head.beamCount() == 0 && head.augmentationDots() == 0
                && head.followingRestBeats() == 1 && !head.tiedFromPrevious() && !head.crossStaffBeam()
                && head.articulations() == 0 && head.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
    }

    /** Recover an open-crown compound signature before a paired rest-only pickup. */
    static OpeningMeterOwnership captureOpeningRestMeter(byte[] labels, byte[] gray, byte[] source,
            int width, int height, List<MeasureRegion> measures, List<ScoreNoteEvent> notes,
            List<ScoreRestEvent> rests) {
        var unchanged = new OpeningMeterOwnership(notes, null);
        if (measures.isEmpty() || gray == null || source == null || labels == null
                || source.length != (long) width * height || gray.length != source.length
                || labels.length != source.length) return unchanged;
        var head = notes.stream().filter(note -> note.measureIndex() == 0).limit(2).toList();
        var silence = rests.stream().filter(rest -> rest.measureIndex() == 0).limit(3).toList();
        if (head.size() != 1 || silence.size() != 2) return unchanged;
        var alias = head.get(0);
        if (alias.staffCount() != 2 || alias.staffIndex() < 0 || alias.staffIndex() > 1
                || alias.kind() != ScoreNoteEvent.Kind.PITCHED || alias.positionInMeasure() < 0
                || alias.positionInMeasure() > .13f || alias.beamCount() != 0 || alias.augmentationDots() != 0
                || alias.unbeamedDurationBeats() != 1 || alias.followingRestBeats() != .5
                || alias.tiedFromPrevious() || alias.crossStaffBeam()) return unchanged;
        var a = silence.get(0);
        var b = silence.get(1);
        if (a.staffCount() != 2 || b.staffCount() != 2 || Math.min(a.staffIndex(), b.staffIndex()) != 0
                || Math.max(a.staffIndex(), b.staffIndex()) != 1 || a.isFullMeasure() || b.isFullMeasure()
                || a.durationBeats() != .5 || b.durationBeats() != .5) return unchanged;
        var measure = measures.get(0);
        float span = (measure.right() - measure.left()) * width;
        float edge = measure.left() * width;
        float headX = edge + alias.positionInMeasure() * span, headY = alias.pageY() * height;
        float restX = edge + Math.min(a.positionInMeasure(), b.positionInMeasure()) * span;
        var staffs = RawStaffLineDetector.detectPrepared(gray, width, height);
        var music = notes.stream().filter(note -> note != alias).toList();
        for (var seed : candidates(labels, gray, width, height)) {
            float gap = seed.gap(), center = (seed.left() + seed.right()) * .5f;
            if (gap < 8 || gap > 32 || seed.right() - seed.left() < gap * 1.65f
                    || seed.right() - seed.left() > gap * 2.35f || center < edge - gap * .5f
                    || center > edge + gap * 1.5f || headX < center - gap * .7f || headX > center
                    || restX - seed.right() < gap || Math.abs(a.positionInMeasure() - b.positionInMeasure())
                            * span > gap * .45f) continue;
            for (var first : staffs) {
                if (Math.abs(first.top() - seed.firstLine()) > gap * .24f
                        || Math.abs(first.gap() - gap) > gap * .12f) continue;
                for (var second : staffs) {
                    float separation = (second.top() - first.top()) * (alias.staffIndex() == 0 ? -1 : 1);
                    if (separation < gap * 6.5f || separation > gap * 11.5f
                            || Math.abs(second.gap() - gap) > gap * .12f) continue;
                    int firstLine = seed.firstLine() + second.top() - first.top();
                    float phase = (headY - firstLine) / second.gap();
                    if (phase < 2.15f || phase > 2.85f || firstLine < measure.top() * height
                            || firstLine + 4 * second.gap() > measure.bottom() * height) continue;
                    int left = seed.left() - Math.round(gap * .1f);
                    int right = seed.right() + Math.round(gap * .1f);
                    var clean = openingCompoundCrop(left, right, seed.firstLine(), gap, width, height);
                    var owner = openingCompoundCrop(left, right, firstLine, second.gap(), width, height);
                    if (clean == null || owner == null
                            || followingMeasure(clean, width, height, measures) != 0
                            || followingMeasure(owner, width, height, measures) != 0
                            || !precedesNotes(clean, labels, gray, width, height, 0, measures, music)
                            || !precedesNotes(owner, labels, gray, width, height, 0, measures, music)
                            || !MeterSignatureGeometry.noteheadInk(labels, gray, width, owner, headX, headY)
                            || !provesOpenCrownSixEight(labels, gray, width, height, owner, clean, headX, headY)
                            || source != gray && !provesOpenCrownSixEight(labels, source, width, height, owner, clean, headX, headY))
                        continue;
                    return new OpeningMeterOwnership(music, new ScoreMeterChange(0, 6, 8));
                }
            }
        }
        return unchanged;
    }

    private static Crop openingCompoundCrop(int left, int right, int first, float gap,
            int width, int height) {
        int top = Math.round(first - gap * .2f), bottom = Math.round(first + gap * 4.2f);
        return left >= 0 && right <= width && top >= 0 && bottom <= height
                ? new Crop(left, top, right, bottom, first, gap) : null;
    }

    private static boolean provesOpenCrownSixEight(byte[] labels, byte[] gray, int width, int height,
            Crop owner, Crop clean, float headX, float headY) {
        if (!samePrintedMeterPair(gray, width, height, owner, clean, headX, headY)) return false;
        for (var crop : List.of(clean, owner)) {
            var font = MeterFontMatcher.readCrop(gray, width, height, crop);
            if ((!font.text().isBlank() && !font.text().equals("6/8"))
                    || font.topScore() < .79f || font.bottomScore() < .74f) return false;
            if (!hasBowlWalls(labels, gray, width, crop, .68f, .91f, true)
                    || !hasBowlWalls(labels, gray, width, crop, 1.22f, 1.72f, false)
                    || !hasBowlWalls(labels, gray, width, crop, 2.27f, 2.76f, false)
                    || !hasBowlWalls(labels, gray, width, crop, 3.24f, 3.79f, false)) return false;
        }
        return true;
    }

    private static boolean hasBowlWalls(byte[] labels, byte[] gray, int width, Crop crop,
            float top, float bottom, boolean open) {
        float gap = crop.gap(), center = (crop.left() + crop.right()) * .5f;
        int rows = 0;
        int[] ink = new int[2];
        for (int y = Math.round(crop.firstLine() + top * gap);
                y < Math.round(crop.firstLine() + bottom * gap); y++) {
            var row = engravedMeterRow(labels, gray, width, y, crop.left(), crop.right() - 1, ink);
            if (row == null) continue;
            if (open ? row.inkRuns() == 1 && row.last() <= center - gap * .12f
                            && row.width() >= gap * .32f
                    : row.inkRuns() == 2 && row.leftWidth() >= gap * .24f
                            && row.rightWidth() >= gap * .26f && row.space() >= gap * .27f
                            && row.space() <= gap * .65f) rows++;
        }
        return rows >= Math.ceil(gap * (open ? .12f : .24f)) && ink[1] >= ink[0] * .40f;
    }




    // A broken bass sharp can become the first attack, hiding both meter crops.
    // Remove it only when the two sharp signs and the following digits agree.
    private static ScoreNoteEvent openingSharpAlias(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, List<MeasureRegion> measures, List<ScoreNoteEvent> notes) {
        if (measures.isEmpty() || gray == raw || gray == null || raw == null || labels == null
                || gray.length != (long) width * height || raw.length != gray.length
                || labels.length != gray.length) return null;
        var bar = measures.get(0);
        float gap = (bar.bottom() - bar.top()) * height / 18;
        if (!(gap >= 10 && gap <= 30)) return null;
        float span = (bar.right() - bar.left()) * width;
        ScoreNoteEvent alias = null, upper = null, bass = null;
        for (var n : notes) {
            if (n.measureIndex() != 0 || n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
            if (n.staffIndex() == 0) {
                if (upper == null || n.positionInMeasure() < upper.positionInMeasure()) upper = n;
            } else if (n.positionInMeasure() * span < 1.5f * gap) {
                if (alias != null || n.beamCount() != 1 || n.staffStep() != 5 || n.stemDirection() != 0
                        || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || n.tiedFromPrevious() || n.crossStaffBeam() || n.articulations() != 0) return null;
                alias = n;
            } else if (bass == null || n.positionInMeasure() < bass.positionInMeasure()) bass = n;
        }
        if (alias == null || upper == null || bass == null
                || (Math.min(upper.positionInMeasure(), bass.positionInMeasure()) - alias.positionInMeasure())
                        * span < 4 * gap) return null;
        float x = bar.left() * width + alias.positionInMeasure() * span;
        var a = sharpDupleCopy(labels, gray, raw, width, height, upper, x, gap, true);
        if (a == null) return null;
        var b = sharpDupleCopy(labels, gray, raw, width, height, alias, x, gap, false);
        return b != null && samePrintedMeterPair(gray, width, height, a, b)
                && samePrintedMeterPair(raw, width, height, a, b) ? alias : null;
    }

    private static Crop sharpDupleCopy(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            ScoreNoteEvent note, float x, float gap, boolean upper) {
        float bottom = note.pageY() * height + note.staffStep() * gap * .5f;
        var rules = PrintedDirectionStaff.printedRules(gray, width, height, x + 2.5f * gap, bottom, gap);
        if (rules == null || Math.abs(rules[1] - gap) > .15f * gap) return null;
        float g = rules[1];
        int top = Math.round(rules[0] - 4 * g), y = Math.round(rules[0] - (upper ? 4 : 3) * g);
        if (x < 2 * g || x + 4 * g >= width || top < 2 * g || rules[0] + g >= height) return null;
        boolean sharp = false;
        for (int col = Math.round(x - .45f * g); !sharp && col <= x + .4f * g; col++)
            for (int row = y - 2; row <= y + 2; row++)
                if (OmrScoreInterpreter.sharpBarInk(null, gray, raw, width, col, row, g)) {
                    sharp = true;
                    break;
                }
        if (!sharp) return null;
        int center = Math.round(x + (upper ? 2.6f : 2.45f) * g);
        var crop = new Crop(Math.round(center - g), top, Math.round(center + g), Math.round(rules[0]), top, g);
        return lowBarDuple(labels, gray, width, crop) && lowBarDuple(labels, raw, width, crop) ? crop : null;
    }

    // The old-style four closes at the bottom rule, below the usual crossbar.
    static boolean lowBarDuple(byte[] labels, byte[] gray, int width, Crop crop) {
        float gap = crop.gap();
        int bowl = 0, waist = 0, foot = 0, arm = 0, pocket = 0, bar = 0;
        int[] numerator = new int[2], denominator = new int[2];
        for (int y = crop.firstLine(); y < crop.bottom(); y++) {
            float phase = (y - crop.firstLine()) / gap;
            if (Math.abs(phase - Math.round(phase)) < .14f) continue;
            var r = engravedMeterRow(labels, gray, width, y, crop.left(), crop.right(),
                    phase < 2 ? numerator : denominator);
            if (r == null) continue;
            if (phase > .42f && phase < .9f && r.inkRuns() == 2 && r.leftWidth() > .3f * gap
                    && r.rightWidth() > .25f * gap && r.space() > .08f * gap) bowl++;
            if (phase > 1.1f && phase < 1.46f && r.first() > crop.left() + .5f * gap
                    && (r.inkRuns() == 1 ? r.width() : r.leftWidth()) < gap * .45f) waist++;
            if (phase > 1.5f && phase < 1.9f && r.inkRuns() == 1 && r.width() > gap * .94f) foot++;
            if (phase > 2.15f && phase < 2.8f && r.inkRuns() == 1 && r.width() > .22f * gap
                    && r.width() < .55f * gap) arm++;
            if (phase > 3.1f && phase < 3.62f && r.inkRuns() == 2 && r.space() > .13f * gap
                    && r.rightWidth() >= .28f * gap) pocket++;
            if (phase > 3.6f && r.inkRuns() == 1 && r.width() > gap) bar++;
        }
        return ownDigitInk(numerator, gap) && ownDigitInk(denominator, gap)
                && bowl >= .18f * gap && waist >= .12f * gap && foot >= .16f * gap
                && arm >= .32f * gap && pocket >= .20f * gap && bar >= .09f * gap;
    }

    private record DupleNumeratorAlias(ScoreNoteEvent owner, Crop upper, Crop lower, float x, float y) {}

    /** Keep the decoded 2/4 with the note ownership decision that would otherwise erase its seed. */
    private static OpeningMeterOwnership captureOpeningDupleAlias(byte[] labels, byte[] gray, byte[] source,
            int width, int height, List<MeasureRegion> measures, List<ScoreNoteEvent> notes) {
        if (source == null || source.length != (long) width * height
                || !possibleOpeningDupleAlias(width, height, measures, notes))
            return new OpeningMeterOwnership(notes, null);
        var crops = candidates(labels, gray, width, height, measures, notes);
        var claim = openingDupleAlias(crops, labels, gray, width, height, measures, notes, true);
        if (claim == null || (source != gray && !samePrintedMeterPair(source, width, height,
                        claim.upper(), claim.lower(), claim.x(), claim.y())))
            return new OpeningMeterOwnership(notes, null);
        return new OpeningMeterOwnership(notes.stream().filter(note -> note != claim.owner()).toList(),
                new ScoreMeterChange(0, 2, 4));
    }

    private static boolean possibleOpeningDupleAlias(int width, int height,
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes) {
        if (measures.isEmpty()) return false;
        var opening = measures.get(0);
        float approximateGap = (opening.bottom() - opening.top()) * height / 18;
        float span = (opening.right() - opening.left()) * width;
        ScoreNoteEvent firstUpper = null, firstLower = null;
        for (var note : notes) {
            if (note.measureIndex() != 0 || note.staffCount() != 2
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
            if (note.staffIndex() == 0
                    && (firstUpper == null || note.positionInMeasure() < firstUpper.positionInMeasure()))
                firstUpper = note;
            if (note.staffIndex() == 1
                    && (firstLower == null || note.positionInMeasure() < firstLower.positionInMeasure()))
                firstLower = note;
        }
        return firstUpper != null && firstLower != null && firstUpper.staffStep() >= 4
                && firstUpper.staffStep() <= 8 && firstUpper.positionInMeasure() * span < approximateGap * 2
                && (firstLower.positionInMeasure() - firstUpper.positionInMeasure()) * span > approximateGap;
    }

    /** The upper numerator can survive as a false note and lose its ordinary meter crop. */
    private static boolean pairedOpeningDupleWithAliasedHead(List<Crop> crops, byte[] labels,
            byte[] gray, int width, int height, List<MeasureRegion> measures, List<ScoreNoteEvent> notes) {
        return openingDupleAlias(crops, labels, gray, width, height, measures, notes, false) != null;
    }

    private static DupleNumeratorAlias openingDupleAlias(List<Crop> crops, byte[] labels,
            byte[] gray, int width, int height, List<MeasureRegion> measures, List<ScoreNoteEvent> notes,
            boolean requireLocalInk) {
        if (measures.isEmpty() || notes.stream().noneMatch(n -> n.measureIndex() == 0
                && n.staffCount() == 2 && n.staffIndex() == 1)) return null;
        var opening = measures.get(0);
        float edge = opening.left() * width;
        DupleNumeratorAlias claim = null;
        for (var lower : crops) {
            float gap = lower.gap(), center = (lower.left() + lower.right()) * .5f;
            if (gap < 9 || gap > 28 || lower.right() - lower.left() < gap * 1.5f
                    || lower.right() - lower.left() > gap * 2.5f
                    || Math.abs(center - edge) > gap * 2
                    || followingMeasure(lower, width, height, measures) != 0
                    || !precedesNotes(lower, labels, gray, width, height, 0, measures, notes)) continue;
            for (var note : notes) {
                if (note.measureIndex() != 0 || note.staffCount() != 2 || note.staffIndex() != 0
                        || note.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
                float x = (opening.left() + note.positionInMeasure() * (opening.right() - opening.left())) * width;
                if (Math.abs(x - center) > gap * .42f) continue;
                float y = note.pageY() * height;
                float bottom = y + note.staffStep() * gap * .5f;
                float separation = lower.firstLine() + 4 * gap - bottom;
                if (separation < gap * 6 || separation > gap * 15) continue;
                var rails = PrintedDirectionStaff.printedRules(gray, width, height,
                        lower.right() + gap * .75f, bottom, gap);
                if (rails == null || Math.abs(rails[0] - bottom) > gap * .65f
                        || Math.abs(rails[1] - gap) > gap * .11f) continue;
                float upperGap = rails[1], first = rails[0] - 4 * upperGap;
                if (y < first || y > first + 2 * upperGap) continue;
                var upper = new Crop(Math.round(x - upperGap), Math.round(first - .2f * upperGap),
                        Math.round(x + upperGap), Math.round(rails[0] + .25f * upperGap),
                        Math.round(first), upperGap);
                // Only overlap with the duplicate numerator is allowed. An earlier attack,
                // a clef owner, or a conflicting silhouette still excludes this crop.
                if (followingMeasure(upper, width, height, measures) == 0
                        && precedesNotes(upper, width, height, 0, measures, notes)
                        && !MeterHeaderInkGuard.owns(upper, labels, gray, width, height)
                        && samePrintedMeterPair(gray, width, height, upper, lower,
                                requireLocalInk ? x : Float.NaN, y)
                        && MeterFontMatcher.provesPairedDuple(gray, width, height, lower)) {
                    if (claim != null && claim.owner() != note) return null;
                    claim = new DupleNumeratorAlias(note, upper, lower, x, y);
                    if (!requireLocalInk) return claim;
                }
            }
        }
        return claim;
    }

    private record EngravedMeterCopy(Crop crop, boolean threeFour, boolean twoFour) {}

    /** Repeated bulb-topped twos and oblique fours can sit below the upright font matcher. */
    static boolean engravedTwoOverFour(
            byte[] labels, byte[] gray, int width, int height, Crop crop) {
        float gap = crop.gap(), center = (crop.left() + crop.right()) * .5f;
        int left = Math.round(center - gap * .96f), right = Math.round(center + gap * .96f);
        if (left < 0 || right >= width || crop.firstLine() < 0
                || crop.firstLine() + 4 * gap >= height) return false;

        int bowl = 0, diagonal = 0, foot = 0, pocket = 0, crossbar = 0, shaft = 0;
        int armTop = 0, armBottom = 0, topRows = 0, bottomRows = 0;
        int firstFoot = right, firstDiagonal = right;
        for (int y = crop.firstLine(); y < crop.firstLine() + 4 * gap; y++) {
            float phase = (y - crop.firstLine()) / gap;
            if (Math.abs(phase - Math.round(phase)) < .14f) continue;
            var row = engravedMeterRow(labels, gray, width, y, left, right);
            if (row == null) continue;
            if (phase > .14f && phase < .9f && row.inkRuns() == 2
                    && row.leftWidth() >= gap * .27f && row.rightWidth() >= gap * .27f
                    && row.space() >= gap * .15f && row.space() <= gap * .52f)
                bowl++;
            if (phase > 1.10f && phase < 1.41f && row.inkRuns() == 1
                    && row.width() >= gap * .23f && row.width() <= gap * .64f
                    && row.first() + row.width() * .5f >= center - gap * .04f) {
                diagonal++;
                firstDiagonal = Math.min(firstDiagonal, row.first());
            }
            if (phase > 1.43f && phase < 1.91f && row.inkRuns() == 1 && row.width() >= gap * .95f) {
                foot++;
                firstFoot = Math.min(firstFoot, row.first());
            }
            if (phase > 2.14f && phase < 2.90f && row.inkRuns() == 1
                    && row.width() >= gap * .30f && row.width() <= gap * .90f) {
                if (phase < 2.40f) {
                    armTop += row.first();
                    topRows++;
                } else if (phase > 2.63f) {
                    armBottom += row.first();
                    bottomRows++;
                }
            }
            if (phase > 3.22f && phase < 3.57f && row.inkRuns() == 2
                    && row.leftWidth() >= gap * .12f && row.leftWidth() <= gap * .36f
                    && row.rightWidth() >= gap * .42f && row.rightWidth() <= gap * .90f
                    && row.space() >= gap * .09f && row.space() <= gap * .38f)
                pocket++;
            if (phase > 3.50f && phase < 3.73f && row.width() >= gap * 1.05f
                    && engravedMeterCrossbar(gray, width, y, row, gap)) crossbar++;
            if (phase > 3.72f && phase < 3.88f && row.inkRuns() == 1
                    && row.width() >= gap * .43f && row.width() <= gap * .84f
                    && row.first() >= center - gap * .28f) shaft++;
        }
        return bowl >= gap * .34f && diagonal >= Math.max(2, Math.round(gap * .12f)) && foot >= gap * .27f
                && firstDiagonal - firstFoot >= gap * .25f
                && topRows >= 2 && bottomRows >= 2
                && armTop / (float) topRows - armBottom / (float) bottomRows >= gap * .12f
                && pocket >= gap * .16f && crossbar >= gap * .10f && shaft > 0;
    }

    private static boolean engravedMeterCrossbar(byte[] gray, int width, int y, EngravedMeterRow row, float gap) {
        if (row.inkRuns() == 1) return true;
        if (row.space() > gap * .14f) return false;
        for (int x = row.firstEnd() + 1; x < row.second(); x++)
            if ((gray[y * width + x] & 255) >= 175) return false;
        return true;
    }

    private record EngravedMeterRow(int first, int last, int firstEnd, int second, int inkRuns) {
        int width() { return last - first + 1; }
        int leftWidth() { return firstEnd - first + 1; }
        int rightWidth() { return last - second + 1; }
        int space() { return second - firstEnd - 1; }
    }

    static ScoreMeterChange pairedOpeningDetachedDuple(byte[] labels, byte[] gray, byte[] source,
            int width, int height, List<MeasureRegion> measures, List<ScoreNoteEvent> notes) {
        return pairedOpeningDetachedDupleInk(labels, gray, source, width, height, measures, notes) == null
                ? null : new ScoreMeterChange(0, 2, 4);
    }

    record OpeningDupleInk(Crop upper, Crop lower) {}

    static OpeningDupleInk pairedOpeningDetachedDupleInk(byte[] labels, byte[] gray, byte[] source,
            int width, int height, List<MeasureRegion> measures, List<ScoreNoteEvent> notes) {
        if (source == null || source.length != (long) width * height || measures.isEmpty()) return null;
        var openingNotes = notes.stream().filter(note -> note.measureIndex() == 0 && note.staffCount() == 2
                && note.kind() == ScoreNoteEvent.Kind.PITCHED).toList();
        if (openingNotes.stream().noneMatch(note -> note.staffIndex() == 0)
                || openingNotes.stream().noneMatch(note -> note.staffIndex() == 1)) return null;
        var opening = List.of(measures.get(0));
        float edge = opening.get(0).left() * width;
        var copies = new ArrayList<DetachedDupleCopy>();
        for (var crop : candidates(labels, gray, width, height, opening, openingNotes)) {
            float gap = crop.gap(), center = (crop.left() + crop.right()) * .5f;
            float span = crop.right() - crop.left();
            if (gap < 9 || gap > 28 || span < gap * 1.25f || span > gap * 2.1f
                    || center < edge - gap * .4f || center > edge + gap * 1.4f
                    || followingMeasure(crop, width, height, opening) != 0
                    || !precedesNotes(crop, labels, gray, width, height, 0, opening, openingNotes)) continue;
            boolean detached = detachedEngravedTwoFour(labels, source, width, height, crop);
            boolean highCrossbar = source != gray
                    && highCrossbarTwoFour(labels, source, width, height, crop)
                    && highCrossbarTwoFour(labels, gray, width, height, crop);
            if (!detached && !highCrossbar) continue;
            for (var copy : copies) {
                var prior = copy.crop();
                float separation = Math.abs(crop.firstLine() - prior.firstLine());
                if (separation < gap * 6 || separation > gap * 15
                        || Math.abs(gap - prior.gap()) > gap * .11f
                        || Math.abs(center - (prior.left() + prior.right()) * .5f) > gap * .35f) continue;
                if (detached && copy.detached() || highCrossbar && copy.highCrossbar()
                        && samePrintedMeterPair(gray, width, height, prior, crop)
                        && samePrintedMeterPair(source, width, height, prior, crop))
                    return prior.firstLine() < crop.firstLine()
                            ? new OpeningDupleInk(prior, crop) : new OpeningDupleInk(crop, prior);
            }
            copies.add(new DetachedDupleCopy(crop, detached, highCrossbar));
        }
        return null;
    }

    private record DetachedDupleCopy(Crop crop, boolean detached, boolean highCrossbar) {}

    /** A bulb-topped 2 can be printed above a 4 whose crossbar sits high on the stem. */
    private static boolean highCrossbarTwoFour(byte[] labels, byte[] ink, int width, int height, Crop crop) {
        float gap = crop.gap(), center = (crop.left() + crop.right()) * .5f;
        int left = Math.round(center - gap * .96f), right = Math.round(center + gap * .96f);
        if (left < 0 || right >= width || crop.firstLine() < 0 || crop.firstLine() + 4 * gap >= height)
            return false;
        var bowl = new StrokeRows();
        var waist = new StrokeRows();
        var foot = new StrokeRows();
        var cap = new StrokeRows();
        var crossbar = new StrokeRows();
        var tail = new StrokeRows();
        int[] upper = new int[2], lower = new int[2];
        for (int y = crop.firstLine(); y < crop.firstLine() + 4 * gap; y++) {
            float phase = (y - crop.firstLine()) / gap;
            if (Math.abs(phase - Math.round(phase)) < .14f) continue;
            var row = engravedMeterRow(labels, ink, width, y, left, right, phase < 2 ? upper : lower, true);
            if (row == null) continue;
            if (phase > .48f && phase < .90f && row.inkRuns() == 2
                    && Math.min(row.leftWidth(), row.rightWidth()) >= gap * .19f && row.space() >= gap * .13f)
                bowl.add((row.second() + row.last()) * .5f);
            if (row.inkRuns() != 1) continue;
            float middle = (row.first() + row.last()) * .5f, span = row.width() / gap;
            if (phase > 1.18f && phase < 1.44f && span >= .09f && span <= .48f) waist.add(middle);
            if (phase > 1.48f && phase < 1.76f && span >= .72f) foot.add(row.first());
            if (phase > 2.19f && phase < 2.53f && span >= .14f && span <= .45f) cap.add(middle);
            if (phase > 3.20f && phase < 3.44f && span >= .88f) crossbar.add(row.first());
            if (phase > 3.50f && phase < 3.81f && span >= .19f && span <= .58f) tail.add(middle);
        }
        return ownDigitInk(upper, gap) && ownDigitInk(lower, gap)
                && bowl.count >= gap * .24f && waist.count >= gap * .08f && foot.count >= gap * .14f
                && cap.count >= gap * .17f && crossbar.count >= gap * .11f && tail.count >= gap * .13f
                && bowl.center() - waist.center() >= gap * .22f && waist.center() - foot.center() >= gap * .13f
                && tail.center() - cap.center() >= gap * -.10f && tail.center() - crossbar.center() >= gap * .39f;
    }

    /** A detached numeral 2 and a left-capped 4 found in older printed scores. */
    static boolean detachedEngravedTwoFour(byte[] labels, byte[] source, int width, int height, Crop crop) {
        float gap = crop.gap(), center = (crop.left() + crop.right()) * .5f;
        int left = Math.round(center - gap * .96f), right = Math.round(center + gap * .96f);
        if (left < 0 || right >= width || crop.firstLine() < 0
                || crop.firstLine() + 4 * gap >= height) return false;
        var bowl = new StrokeRows();
        var waist = new StrokeRows();
        var foot = new StrokeRows();
        var cap = new StrokeRows();
        var crossbar = new StrokeRows();
        var tail = new StrokeRows();
        var tailLeft = new StrokeRows();
        int[] numeratorInk = new int[2], denominatorInk = new int[2];
        for (int y = crop.firstLine(); y < crop.firstLine() + 4 * gap; y++) {
            float phase = (y - crop.firstLine()) / gap;
            if (Math.abs(phase - Math.round(phase)) < .14f) continue;
            var r = engravedMeterRow(labels, source, width, y, left, right,
                    phase < 2 ? numeratorInk : denominatorInk);
            if (r == null) continue;
            float middle = (r.first() + r.last()) * .5f;
            if (phase > .50f && phase < .89f && r.inkRuns() == 2
                    && Math.min(r.leftWidth(), r.rightWidth()) >= gap * .16f && r.space() >= gap * .10f)
                bowl.add((r.second() + r.last()) * .5f);
            if (r.inkRuns() != 1) continue;
            float span = r.width() / gap;
            if (phase > 1.15f && phase < 1.43f && span >= .09f && span <= .44f) waist.add(middle);
            if (phase > 1.55f && phase < 1.89f && span >= .65f) foot.add(r.first());
            if (phase > 2.30f && phase < 2.63f && span >= .13f && span <= .34f) cap.add(middle);
            if (phase > 3.30f && phase < 3.53f && span >= .82f) crossbar.add(r.first());
            if (phase > 3.55f && phase < 3.85f && span >= .24f && span <= .63f) {
                tail.add(middle);
                tailLeft.add(r.first());
            }
        }
        return ownDigitInk(numeratorInk, gap) && ownDigitInk(denominatorInk, gap)
                && bowl.count >= gap * .18f && waist.count >= gap * .09f && foot.count >= gap * .13f
                && cap.count >= gap * .13f && crossbar.count >= gap * .08f && tail.count >= gap * .18f
                && bowl.center() - waist.center() >= gap * .15f && waist.center() - foot.center() >= gap * .15f
                && tail.center() - cap.center() >= gap * .18f && tailLeft.center() - crossbar.center() >= gap * .22f;
    }

    private static boolean ownDigitInk(int[] ink, float gap) {
        return ink[0] >= gap * 3 && ink[1] >= ink[0] * .70f;
    }

    private static final class StrokeRows {
        int count;
        float sum;
        void add(float position) {
            count++;
            sum += position;
        }
        float center() { return sum / count; }
    }

    private static EngravedMeterRow engravedMeterRow(
            byte[] labels, byte[] gray, int width, int y, int left, int right) {
        return engravedMeterRow(labels, gray, width, y, left, right, null);
    }

    private static EngravedMeterRow engravedMeterRow(
            byte[] labels, byte[] gray, int width, int y, int left, int right, int[] digitInk) {
        return engravedMeterRow(labels, gray, width, y, left, right, digitInk, false);
    }

    private static EngravedMeterRow engravedMeterRow(byte[] labels, byte[] gray, int width, int y,
            int left, int right, int[] digitInk, boolean ownedContour) {
        int first = -1, last = -1, firstEnd = -1, second = -1, runs = 0, ink = 0, symbols = 0;
        for (int x = left; x <= right; x++) {
            int at = y * width + x;
            if ((gray[at] & 255) >= (ownedContour ? 185 : 155)
                    || ownedContour && labels[at] != OmrMeasurePostProcessor.SYMBOL) continue;
            if (x == left || x == right) return null;
            if (first < 0) {
                first = x;
                runs = 1;
            } else if (x > last + 1) {
                if (++runs > 2) return null;
                firstEnd = last;
                second = x;
            }
            last = x;
            ink++;
            if (labels[at] == OmrMeasurePostProcessor.SYMBOL) symbols++;
        }
        if (digitInk != null) {
            digitInk[0] += ink;
            digitInk[1] += symbols;
        }
        return ink == 0 || digitInk == null && symbols < ink * .65f ? null
                : new EngravedMeterRow(first, last, firstEnd, second, runs);
    }

    private static boolean hasThreeFourCounters(byte[] gray, int width, int height, Crop crop) {
        float gap = crop.gap();
        int top = crop.firstLine(), bottom = Math.round(top + 4 * gap);
        int run = 0, margin = Math.max(1, Math.round(gap * .15f));
        for (int x = crop.left() + margin; x < crop.right() - margin; x++) {
            if (StaffMeterCounterInk.threeOverFourCounters(gray, width, height, x, top, bottom, gap)) {
                if (++run >= Math.max(2, Math.round(gap * .18f)))
                    return !repeatedNumeralShape(gray, width, height, crop);
            } else run = 0;
        }
        return false;
    }

    // A staff rule can close one triangular counter and open the other.
    // Identical printed numerals cannot establish a three over a four.
    private static boolean repeatedNumeralShape(byte[] gray, int width, int height, Crop crop) {
        float gap = crop.gap();
        int first = crop.firstLine(), span = Math.round(2 * gap);
        if (crop.left() < 0 || crop.right() > width || first < 0
                || first + 2 * span >= height || !(gap >= 8 && gap <= 32)) return false;
        int margin = Math.round(.15f * gap);
        for (int shift = span - 1; shift <= span + 1; shift++) {
            int upper = 0, lower = 0, both = 0;
            for (int y = margin + 1; y < span - margin; y++) {
                if (Math.abs(y - gap) <= margin) continue;
                int top = (first + y) * width, bottom = top + shift * width;
                for (int x = crop.left(); x < crop.right(); x++) {
                    boolean a = (gray[top + x] & 255) < 150;
                    boolean b = (gray[bottom + x] & 255) < 150;
                    if (a) upper++;
                    if (b) lower++;
                    if (a && b) both++;
                }
            }
            if (Math.min(upper, lower) >= gap * gap * .45f && 200 * both >= 87 * (upper + lower))
                return true;
        }
        return false;
    }

    static boolean samePrintedMeterPair(byte[] gray, int width, int height, Crop a, Crop b) {
        return samePrintedMeterPair(gray, width, height, a, b, Float.NaN, Float.NaN);
    }

    private static boolean samePrintedMeterPair(byte[] gray, int width, int height, Crop a, Crop b,
            float headX, float headY) {
        final int samples = 20;
        float centerA = (a.left() + a.right()) * .5f, centerB = (b.left() + b.right()) * .5f;
        if (centerA < a.gap() * 1.4f || centerA >= width - a.gap() * 1.4f
                || centerB < b.gap() * 1.4f || centerB >= width - b.gap() * 1.4f
                || a.firstLine() < 0 || b.firstLine() < b.gap() * .2f
                || a.firstLine() + 4.1f * a.gap() >= height || b.firstLine() + 4.2f * b.gap() >= height)
            return false;
        for (int shiftX = -2; shiftX <= 2; shiftX++)
            for (int shiftY = -2; shiftY <= 2; shiftY++) {
                int proved = 0;
                for (int digit = 0; digit < 2; digit++) {
                    int first = 0, second = 0, shared = 0;
                    for (int row = 0; row < 2 * samples; row++) {
                        float y = 2 * digit + (row + .5f) / samples;
                        // Horizontal staff rules cannot supply either digit's resemblance.
                        if (Math.abs(y - Math.round(y)) < .14f) continue;
                        int posA = Math.round(a.firstLine() + y * a.gap()) * width;
                        int posB = Math.round(b.firstLine() + (y + shiftY / (float) samples) * b.gap()) * width;
                        for (int column = -23; column < 23; column++) {
                            float x = (column + .5f) / samples;
                            boolean inkA = (gray[posA + Math.round(centerA + x * a.gap())] & 255) < 155;
                            boolean inkB = (gray[posB + Math.round(centerB + (x + shiftX / (float) samples)
                                    * b.gap())] & 255) < 155;
                            if (inkA) first++;
                            if (inkB) second++;
                            if (inkA && inkB) shared++;
                        }
                    }
                    if (Math.min(first, second) >= 80 && 2 * shared >= (first + second) * .82f) proved++;
                    else break;
                }
                if (proved == 2 && (Float.isNaN(headX)
                        || sameDigitHeadInk(gray, width, a, b, centerA, centerB,
                                headX, headY, shiftX, shiftY, samples))) return true;
            }
        return false;
    }

    /** The ink around the putative head must recur within the corresponding independently printed digit. */
    private static boolean sameDigitHeadInk(byte[] gray, int width, Crop a, Crop b,
            float centerA, float centerB, float x, float y, int shiftX, int shiftY, int samples) {
        float localX = (x - centerA) / a.gap();
        float localY = (y - a.firstLine()) / a.gap();
        int digitTop = localY < 2 ? 0 : 2;
        int ink = 0, shared = 0;
        for (int row = -6; row <= 6; row++) {
            float dy = localY + row / (float) samples;
            if (dy <= digitTop || dy >= digitTop + 2 || Math.abs(dy - Math.round(dy)) < .14f) continue;
            int rowA = Math.round(a.firstLine() + dy * a.gap()) * width;
            int rowB = Math.round(b.firstLine() + (dy + shiftY / (float) samples) * b.gap()) * width;
            for (int col = -9; col <= 9; col++) {
                if (4 * col * col + 9 * row * row >= 324) continue;
                float dx = localX + col / (float) samples;
                if ((gray[rowA + Math.round(centerA + dx * a.gap())] & 255) >= 155) continue;
                ink++;
                if ((gray[rowB + Math.round(centerB + (dx + shiftX / (float) samples) * b.gap())]
                        & 255) < 155) shared++;
            }
        }
        return ink >= 46 && shared >= ink * .85f;
    }

    /** A second staff copy can corroborate a six shared with a different engraving font. */
    static boolean pairedOpeningSixEight(
            List<Crop> crops, byte[] labels, byte[] gray, int width, int height,
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes) {
        return pairedOpeningSixEight(crops, labels, gray, width, height, measures, notes, false);
    }

    private static boolean pairedOpeningSixEight(
            List<Crop> crops, byte[] labels, byte[] gray, int width, int height,
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes, boolean requireDigits) {
        if (MeterCandidateSourcePolicy.PREPARED_OPENING_SIX_EIGHT_RETRY) {
            if (measures.isEmpty() || crops.size() < 2 || !hasOpeningPair(notes))
                return false;
        } else {
            if (measures.isEmpty() || crops.size() < 2
                    || notes.stream().noneMatch(n -> n.measureIndex() == 0 && n.staffCount() == 2 && n.staffIndex() == 0)
                    || notes.stream().noneMatch(n -> n.measureIndex() == 0 && n.staffCount() == 2 && n.staffIndex() == 1))
                return false;
        }
        var copies = new ArrayList<Crop>(2);
        var printed = new ArrayList<Crop>(2);
        for (var crop : crops) {
            if (followingMeasure(crop, width, height, measures) != 0) continue;
            boolean topology = !requireDigits && sixEightCopy(gray, width, crop, measures.get(0));
            float gap = crop.gap();
            float distance = Math.abs((crop.left()+crop.right())*.5f - measures.get(0).left()*width);
            boolean nearBar = gap >= 10 && distance <= .85f*gap && crop.right()-crop.left() <= 2.7f*gap;
            if ((!topology && !nearBar) || !precedesNotes(crop, labels, gray, width, height, 0, measures, notes))
                continue;
            var font = MeterFontMatcher.readCrop(gray, width, height, crop);
            if (topology && font.text().isBlank() && font.topScore() >= .78f && font.bottomScore() >= .72f)
                copies.add(crop);
            if (nearBar && "6/8".equals(font.text()) && Math.min(font.topScore(), font.bottomScore()) >= .84f)
                printed.add(crop);
        }
        // A wider piano brace can put two independently legible numeral
        // pairs beyond the range used for partially recognized counters.
        return acceptsSixEight(copies, printed, requireDigits);
    }

    // A soft copy can give the 6 the counters of a 3. Overrule an existing
    // 3/4 reading only with two aligned, explicitly legible 6/8 signatures.
    static boolean acceptsSixEight(List<Crop> inferred, List<Crop> printed, boolean requireDigits) {
        return (!requireDigits && alignedSixEight(inferred, false)) || alignedSixEight(printed, true);
    }

    static boolean alignedSixEight(List<Crop> copies, boolean legible) {
        for (var top : copies)
            for (var bottom : copies) {
                float gap = (top.gap() + bottom.gap()) * .5f;
                float vertical = bottom.firstLine() - top.firstLine();
                if (vertical >= gap * 6.5f && vertical <= gap * (legible ? 15 : 11.5f)
                        && Math.abs(top.gap() - bottom.gap()) <= gap * (legible ? .08f : .16f)
                        && Math.abs(top.left() + top.right() - bottom.left() - bottom.right()) <= gap * .8f)
                    return true;
            }
        return false;
    }

    private static boolean sixEightCopy(byte[] gray, int width,
            Crop crop, MeasureRegion opening) {
        float gap = crop.gap();
        float center = (crop.left() + crop.right()) * .5f;
        if (Math.abs(center - opening.left() * width) > gap * .85f
                || crop.right() - crop.left() > gap * 2.7f) return false;
        int w = crop.right() - crop.left(), h = crop.bottom() - crop.top();
        int[] pixels = MeterCropRaster.copyPreparedGray(gray, width, crop, w, h);
        int first = crop.firstLine() - crop.top();
        if (!RoundedMeterCounters.sixEightTopology(pixels, w, h, first, gap)) return false;
        // The six curls to the right, then narrows to a left shoulder above its bowl.
        float crown = RoundedMeterCounters.sixEightInkCenter(pixels, w, h, first, first + gap * .34f);
        float shoulder = RoundedMeterCounters.sixEightInkCenter(pixels, w, h, first + gap * .41f, first + gap * .69f);
        return crown - shoulder >= gap * .10f;
    }

    private static List<ScoreMeterChange> uniqueRasterReadings(List<ScoreMeterChange> candidates) {
        var counts = new java.util.HashMap<Integer, Integer>();
        for (var candidate : candidates) counts.merge(candidate.measureIndex(), 1, Integer::sum);
        if (MeterCandidateSourcePolicy.MUTABLE_OCR_LISTS)
            return candidates.stream()
                    .filter(candidate -> counts.get(candidate.measureIndex()) == 1)
                    .collect(java.util.stream.Collectors.toList());
        return candidates.stream()
                .filter(candidate -> counts.get(candidate.measureIndex()) == 1)
                .toList();
    }

    /** Register the printed cut glyph and discard only head aliases owned by both copies. */
    private static OpeningMeterOwnership pairedOpeningCutGlyph(byte[] gray, byte[] source, int width, int height,
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes,
            List<RawStaffLineDetector.StaffLines> staffs) {
        if (measures.isEmpty() || gray == null || source == null || gray.length != (long) width * height
                || source.length != gray.length) return null;
        var bar = measures.get(0);
        var pair = staffs.stream().filter(staff -> staff.center() >= bar.top() * height
                && staff.center() <= bar.bottom() * height)
                .sorted(java.util.Comparator.comparingInt(RawStaffLineDetector.StaffLines::top)).toList();
        if (pair.size() != 2) return null;
        var upper = pair.get(0);
        var lower = pair.get(1);
        float gap = upper.gap();
        if (gap < 7 || Math.abs(gap - lower.gap()) > .18f * gap) return null;
        int edge = Math.round(bar.left() * width);
        var opening = notes.stream().filter(note -> note.measureIndex() == 0).toList();
        if (opening.size() < 2) return null;
        int lo = Math.max(0, edge - Math.round(3 * gap));
        int hi = Math.min(width, edge + Math.round(3 * gap));
        int minimum = Math.max(8, Math.round(1.1f * gap));
        int maximum = Math.round(1.95f * gap);
        for (int left = lo; left + minimum <= hi; left++) {
            for (int right = left + minimum; right <= hi && right - left <= maximum; right++) {
                if (!cutCopy(gray, source, width, height, left, right, upper)) continue;
                int tolerance = Math.max(1, Math.round(.28f * gap));
                for (int dx = -tolerance; dx <= tolerance; dx++) {
                    if (left + dx < lo || right + dx > hi
                            || !cutCopy(gray, source, width, height, left + dx, right + dx, lower)) continue;
                    var owned = cutAliases(opening, pair, bar, width, height, left, right, dx);
                    if (owned == null) continue;
                    return new OpeningMeterOwnership(notes.stream().filter(note -> !owned.contains(note)).toList(),
                            new ScoreMeterChange(0, 2, 2),
                            new PairedStaffHeader.TimeSign(true, left, right, upper.top(), gap));
                }
            }
        }
        return null;
    }

    private static boolean cutCopy(byte[] gray, byte[] source, int width, int height,
            int left, int right, RawStaffLineDetector.StaffLines staff) {
        int top = staff.top();
        float gap = staff.gap();
        var crop = new Crop(left, Math.max(0, Math.round(top - .6f * gap)), right,
                Math.min(height, Math.round(top + 4.6f * gap)), top, gap);
        return CommonTimeMeter.read(gray, width, height, left, right, top, gap, 0) == 2
                && (source == gray || CommonTimeMeter.read(source, width, height, left, right, top, gap, 0) == 2)
                && !CommonTimeMeter.hasCenteredSharp(source, width, height, crop);
    }

    private static List<ScoreNoteEvent> cutAliases(List<ScoreNoteEvent> opening,
            List<RawStaffLineDetector.StaffLines> pair, MeasureRegion bar, int width, int height,
            int left, int right, int lowerShift) {
        var aliases = new ArrayList<ScoreNoteEvent>(2);
        int[] owned = new int[2];
        boolean[] following = new boolean[2];
        for (var note : opening) {
            int hand = note.staffIndex();
            if (note.staffCount() != 2 || hand < 0 || hand >= pair.size()) return null;
            float shift = hand == 0 ? 0 : lowerShift;
            float x = (bar.left() + note.positionInMeasure() * (bar.right() - bar.left())) * width;
            if (x > right + shift) {
                following[hand] = true;
                continue;
            }
            var staff = pair.get(hand);
            if (x < left + shift || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.stemDirection() != 0
                    || note.beamCount() != 0 || note.augmentationDots() != 0 || note.tiedFromPrevious()
                    || note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || Math.abs(note.pageY() * height - staff.center()) > staff.gap()
                    || ++owned[hand] > 1) return null;
            aliases.add(note);
        }
        return following[0] && following[1] && owned[0] == owned[1] ? aliases : null;
    }

    static List<ScoreMeterChange> rasterCandidates(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes,
            boolean numeric, List<Crop> retained, Set<Crop> boundarySeeds) {
        if (labels == null
                || gray == null
                || labels.length != width * height
                || gray.length != width * height) return List.of();
        var readings = new java.util.TreeMap<Integer, java.util.Set<ScoreMeterChange>>();
        var openingCut = new ScoreMeterChange(0, 2, 2);
        boolean keyOwnedCut = false, separateCut = false;
        var rawStaffs = RawStaffLineDetector.detectPrepared(gray, width, height);
        var staffs = MeterSignatureGeometry.signatureStaffs(labels, gray, width, height, rawStaffs);
        for (var geometry : staffs)
            for (var reading :
                    CommonTimeMeter.candidates(
                            labels,
                            gray,
                            width,
                            height,
                            geometry.lines().top(),
                            geometry.lines().gap(),
                            geometry.slope())) {
                var crop = reading.crop();
                int measure = followingMeasure(crop, width, height, measures);
                if (measure < 0
                        || !precedesNotes(
                                crop, labels, gray, width, height, measure, measures, notes))
                    continue;
                if (reading.numerator() == 2) {
                    boolean keyOwned = CommonTimeMeter.keyOwnsCut(labels, gray, width, height, crop);
                    if (measure == 0) {
                        if (keyOwned) keyOwnedCut = true;
                        else separateCut = true;
                    } else if (keyOwned && CommonTimeMeter.hasCenteredSharp(gray, width, height, crop)) {
                        // A repeated key sharp can imitate the shoulders and cut of a C.
                        continue;
                    }
                } else if (CommonTimeMeter.keyFlatOwnsCommon(labels, gray, width, height, crop)) {
                    continue;
                }
                readings.computeIfAbsent(measure, ignored -> new java.util.HashSet<>())
                        .add(new ScoreMeterChange(measure, reading.numerator(), reading.numerator()));
            }
        if (!readings.containsKey(0) && pairedOpeningCutGlyph(gray, gray, width, height, measures, notes, rawStaffs) != null) {
            readings.computeIfAbsent(0, ignored -> new java.util.HashSet<>()).add(openingCut);
            separateCut = true;
        }
        var commonTimeProofs = new ArrayList<>(
                PairedInlineCommonTime.prove(labels, gray, width, height, measures, rawStaffs));
        commonTimeProofs.addAll(PairedInlineCommonTime.proveSolo(labels, gray, width, height, measures, rawStaffs));
        for (var proof : commonTimeProofs) {
            boolean precedes = true;
            for (var crop : proof.copies())
                if (!(proof.copies().size() == 1
                        ? precedesNotes(crop, gray, width, height, proof.measureIndex(), measures, notes)
                        : precedesNotes(crop, width, height, proof.measureIndex(), measures, notes)))
                    precedes = false;
            if (precedes)
                readings.computeIfAbsent(proof.measureIndex(), ignored -> new java.util.HashSet<>())
                        .add(new ScoreMeterChange(proof.measureIndex(), 4, 4));
        }
        if (numeric) {
            var crops = eligibleCrops(labels, gray, width, height, measures, notes, rawStaffs, staffs, boundarySeeds);
            if (retained != null) retained.addAll(crops);
            var openingTwoFour = new ArrayList<Crop>();
            for (var crop : crops) {
                int measure = followingMeasure(crop, width, height, measures);
                if (measure < 0) continue;
                if (measure == 0 && !readings.containsKey(0)
                        && openFourMeterCopy(crop, labels, gray, width, height))
                    openingTwoFour.add(crop);
                int lastLine;
                if (MeterCandidateSourcePolicy.HOIST_NUMERIC_LAST_LINE)
                    lastLine = Math.round(crop.firstLine() + 4 * crop.gap());
                boolean four = false;
                for (int x = crop.left(); x < crop.right() && !four; x++)
                    four =
                            OmrMeasurePostProcessor.stackedFourMeterCounters(
                                    gray,
                                    width,
                                    height,
                                    x,
                                    crop.firstLine(),
                                    MeterCandidateSourcePolicy.HOIST_NUMERIC_LAST_LINE
                                            ? lastLine : Math.round(crop.firstLine() + 4 * crop.gap()),
                                    crop.gap());
                if (four)
                    readings.computeIfAbsent(measure, ignored -> new java.util.HashSet<>())
                            .add(new ScoreMeterChange(measure, 4, 4));
                int middle = (crop.left() + crop.right()) / 2;
                int end = Math.min(crop.right(), Math.round(middle + crop.gap() * .65f));
                for (int x = middle; x < end; x++) {
                    if (!StaffMeterCounterInk.twoOverFourCounters(
                            gray, width, height, x, crop.firstLine(),
                            MeterCandidateSourcePolicy.HOIST_NUMERIC_LAST_LINE
                                    ? lastLine : Math.round(crop.firstLine() + 4 * crop.gap()),
                            crop.gap())) continue;
                    readings.computeIfAbsent(measure, ignored -> new java.util.HashSet<>())
                            .add(new ScoreMeterChange(measure, 2, 4));
                    break;
                }
            }
            if (!readings.containsKey(0) && pairedOpeningMeter(openingTwoFour))
                readings.put(0, java.util.Set.of(new ScoreMeterChange(0, 2, 4)));
            // Key-signature flats can supply the apparent cut and shoulders of a C.
            // Replace that reading only when the two staves prove a separate numeric meter.
            boolean replaceCut = keyOwnedCut && !separateCut;
            if (!readings.containsKey(0) || replaceCut) {
                int numerator = pairedOpeningEngravedMeter(crops, labels, gray, width, height, measures, notes);
                if (numerator == 0 && !replaceCut
                        && pairedOpeningDupleWithAliasedHead(crops, labels, gray, width, height, measures, notes))
                    numerator = 2;
                if (numerator != 0) {
                    if (replaceCut) readings.get(0).remove(openingCut);
                    boolean compound = numerator == 3 && !replaceCut
                            && pairedOpeningSixEight(crops, labels, gray, width, height, measures, notes, true);
                    readings.computeIfAbsent(0, ignored -> new java.util.HashSet<>())
                            .add(compound ? new ScoreMeterChange(0, 6, 8) : new ScoreMeterChange(0, numerator, 4));
                }
            }
            if (MeterCandidateSourcePolicy.READS_PAIRED_COMPOUND_CROPS) {
                var pairedCompounds = new java.util.TreeMap<Integer, java.util.Set<ScoreMeterChange>>();
                for (var crop : crops) {
                    int measure = followingMeasure(crop, width, height, measures);
                    if (measure < 0 || readings.containsKey(measure)) continue;
                    var paired = PairedCompoundMeter.read(crop, labels, gray, width, height, measure, measures, notes);
                    if (paired != null)
                        pairedCompounds.computeIfAbsent(measure, ignored -> new java.util.HashSet<>()).add(paired);
                }
                pairedCompounds.forEach(readings::putIfAbsent);
            }
            // Both staves must show the same numerals in the same column. Do not send
            // the same heavy strokes to the font matcher as an independent 1/4 vote.
            record Four(Crop crop, int measure, int denominator) {}
            var fours = new ArrayList<Four>();
            for (var crop : crops) {
                int denominator = fourMeterDenominator(crop, gray, width, height);
                if (denominator == 0) continue;
                int m = followingMeasure(crop, width, height, measures);
                if (m <= 0 || readings.containsKey(m)
                        || !precedesNotes(crop, labels, gray, width, height, m, measures, notes)) continue;
                for (var candidate : fours) {
                    if (candidate.measure() != m || candidate.denominator() != denominator) continue;
                    var other = candidate.crop();
                    float gap = crop.gap();
                    int distance = Math.abs(crop.firstLine() - other.firstLine());
                    if (Math.abs(other.gap()-gap) > .08f*gap || distance < 6*gap || distance > 18*gap
                            || Math.abs(crop.left()+crop.right()-other.left()-other.right()) > gap) continue;
                    readings.put(m, Set.of(new ScoreMeterChange(m, 4, denominator)));
                    if (retained != null) retained.removeIf(c ->
                            Math.abs(c.left()+c.right()-crop.left()-crop.right()) < gap
                                    && (Math.abs(c.firstLine()-crop.firstLine()) < gap
                                        || Math.abs(c.firstLine()-other.firstLine()) < gap));
                    break;
                }
                fours.add(new Four(crop, m, denominator));
            }

        }
        if (MeterCandidateSourcePolicy.OPENING_CUT_RAIL_PHASE
                && !measures.isEmpty() && !readings.containsKey(0)
                && MeterSignatureGeometry.openingCutAtAdjacentRailPhase(
                        labels, gray, width, height, measures, notes, staffs))
            readings.put(0, java.util.Set.of(new ScoreMeterChange(0, 2, 2)));
        if (!readings.containsKey(0) && !measures.isEmpty()) {
            var opening = measures.get(0);
            int start = Math.round(opening.left() * width);
            for (var geometry : staffs) {
                float gap = geometry.lines().gap();
                int top = geometry.lines().top();
                float center = (top + gap * 2) / height;
                if (geometry.slope() != 0 || gap < 8 || gap > 40
                        || center < opening.top() || center > opening.bottom()) continue;
                int from = Math.max(0, start - Math.round(gap * 5));
                int to = Math.min(width, start + Math.round(gap * 1.3f));
                var cut = CommonTimeMeter.darkOpeningCut(labels, gray, width, height, top, gap, from, to);
                if (cut != null && followingMeasure(cut, width, height, measures) == 0
                        && precedesNotes(cut, labels, gray, width, height, 0, measures, notes)) {
                    readings.put(0, java.util.Set.of(openingCut));
                    break;
                }
            }
        }

        var result = new ArrayList<ScoreMeterChange>();
        var meterOrder = java.util.Comparator.comparingInt(ScoreMeterChange::numerator)
                .thenComparingInt(ScoreMeterChange::denominator);
        for (var values : readings.values())
            values.stream().sorted(meterOrder).forEach(result::add);
        return List.copyOf(result);
    }

    private static boolean openFourMeterCopy(Crop crop, byte[] labels, byte[] gray,
            int width, int height) {
        float gap = crop.gap();
        int middle = (crop.left() + crop.right()) / 2;
        int end = Math.min(crop.right(), Math.round(middle + .55f * gap));
        for (int x = middle; x < end; x++)
            if (StaffMeterCounterInk.twoOverOpenFour(labels, gray, width, height, x,
                    crop.firstLine(), gap)) return true;
        return false;
    }

    private static boolean pairedOpeningMeter(List<Crop> confirmed) {
        for (int i = 0; i < confirmed.size(); i++) {
            var a = confirmed.get(i);
            for (int j = i + 1; j < confirmed.size(); j++) {
                var b = confirmed.get(j);
                float gap = Math.min(a.gap(), b.gap());
                float distance = Math.abs(a.firstLine() - b.firstLine());
                if (distance >= 5 * gap && distance <= 16 * gap
                        && Math.abs(a.gap() - b.gap()) <= gap * .08f
                        && Math.abs(a.left() + a.right() - b.left() - b.right()) <= gap * .7f)
                    return true;
            }
        }
        return false;
    }

    /** Resolve contradictory staff copies only when repeated complete clocks support one unopposed reading. */
    static ScoreMeterChange resolveConflict(
            java.util.Set<ScoreMeterChange> choices, List<ScoreNoteEvent> notes, int nextChange) {
        if (choices.isEmpty()) return null;
        int from = choices.iterator().next().measureIndex();
        if (choices.stream().anyMatch(choice -> choice.measureIndex() != from)) return null;
        var bars = new ArrayList<WrittenMeterLaneEvidence.BarTotals>();
        for (int bar = from; bar < Math.min(nextChange, from + 3); bar++)
            bars.add(WrittenMeterLaneEvidence.barTotals(notes, bar));
        ScoreMeterChange winner = null;
        int plausibleChoices = 0;
        for (var choice : choices) {
            double beats = choice.quarterBeats();
            int completeBars = 0, possibleBars = 0;
            for (var totals : bars) {
                if (totals.complete().stream().anyMatch(total -> Math.abs(total - beats) < .01)) {
                    completeBars++;
                    possibleBars++;
                } else if (totals.possible().stream().anyMatch(total -> Math.abs(total - beats) < .01)) {
                    possibleBars++;
                }
            }
            if (possibleBars >= 2 && ++plausibleChoices > 1)
                return null; // Repeated partial evidence can preserve a plausible printed reading.
            if (completeBars >= 2) winner = choice;
        }
        return winner;
    }

    /** Only a unique, repeated complete clock can contradict a printed reading. */
    public static boolean contradictedByWrittenBars(
            ScoreMeterChange choice, List<ScoreNoteEvent> notes, int nextChange) {
        var bars = new ArrayList<List<Double>>();
        for (int bar = choice.measureIndex(); bar < Math.min(nextChange, choice.measureIndex() + 3); bar++) {
            var totals = WrittenMeterLaneEvidence.barTotals(notes, bar);
            if (totals.possible().stream()
                    .anyMatch(total -> WrittenMeterLaneEvidence.closeDuration(total, choice.quarterBeats())))
                return false;
            bars.add(totals.complete());
        }
        double alternative = Double.NaN;
        for (int i = 0; i < bars.size(); i++) {
            for (double total : bars.get(i)) {
                for (int later = i + 1; later < bars.size(); later++) {
                    if (bars.get(later).stream()
                            .noneMatch(other -> WrittenMeterLaneEvidence.closeDuration(other, total))) continue;
                    if (Double.isFinite(alternative) && !WrittenMeterLaneEvidence.closeDuration(alternative, total))
                        return false;
                    alternative = total;
                    break;
                }
            }
        }
        return Double.isFinite(alternative);
    }

    /** An OCR-only change can be a clef or other stacked ink in the same header slot. */
    public static List<ScoreMeterChange> filterContradictedOcrMeters(
            List<ScoreMeterChange> readings,
            java.util.Set<Integer> rasterMeasures,
            List<ScoreNoteEvent> notes,
            int measureCount) {
        var accepted = new ArrayList<ScoreMeterChange>(readings.size());
        for (int i = 0; i < readings.size(); i++) {
            var choice = readings.get(i);
            int next = i + 1 < readings.size() ? readings.get(i + 1).measureIndex() : measureCount;
            if (choice.measureIndex() == 0 || choice.denominator() != 2
                    || rasterMeasures.contains(choice.measureIndex())
                    || !contradictedByWrittenBars(choice, notes, next)) {
                accepted.add(choice);
            }
        }
        return List.copyOf(accepted);
    }

    /** Tiny stem/rest crops can OCR as 1/1, 2/1, 1/2 or 1/4. Reject those readings only
     * when multiple complete written bars contradict them. Other readings remain
     * unchanged: missed beams can make even genuine compound bars disagree. */
    public static List<ScoreMeterChange> filterWholeNoteOcrReadings(
            List<ScoreMeterChange> readings, List<ScoreNoteEvent> notes, int measureCount) {
        var sorted = MeterCandidateSourcePolicy.MUTABLE_OCR_LISTS
                ? readings.stream()
                        .sorted(java.util.Comparator.comparingInt(ScoreMeterChange::measureIndex))
                        .collect(java.util.stream.Collectors.toList())
                : readings.stream()
                        .sorted(java.util.Comparator.comparingInt(ScoreMeterChange::measureIndex))
                        .toList();
        var result = new ArrayList<ScoreMeterChange>();
        for (int i = 0; i < sorted.size(); i++) {
            var choice = sorted.get(i);
            int next = i + 1 < sorted.size() ? sorted.get(i + 1).measureIndex() : measureCount;
            boolean suspicious =
                    choice.denominator() == 1
                            || choice.numerator() == 1
                                    && (choice.denominator() == 2 || choice.denominator() == 4);
            if (!suspicious || !contradictedByWrittenBars(choice, notes, next)) result.add(choice);
        }
        return List.copyOf(result);
    }

    /** Reapply written-bar evidence to old sources which predate captured timing.
     * Explicit timing is authoritative, even when optical durations disagree. */
    public static ScorePageInterpretation repairLegacyInterpretation(
            ScorePageInterpretation score, boolean hasRetainedTiming) {
        if (hasRetainedTiming) return score;
        var meters =
                filterWholeNoteOcrReadings(
                        score.meterChanges(), score.notes(), score.measures().size());
        if (meters.equals(score.meterChanges())) return score;
        return score.withMeterChanges(meters);
    }

    public static List<Crop> candidates(byte[] labels, byte[] gray, int width, int height) {
        return MeterCandidateSearch.candidates(labels, gray, width, height, crop -> true, null, List.of(), null);
    }

    /** Apply note ownership before the bounded OCR budget, so body ink cannot starve later headers. */
    public static List<Crop> candidates(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes) {
        return eligibleCrops(labels, gray, width, height, measures, notes, null, null, null);
    }

    private static List<Crop> eligibleCrops(
            byte[] labels, byte[] gray, int width, int height,
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes,
            List<RawStaffLineDetector.StaffLines> rawStaffs, List<SignatureStaff> staffs,
            Set<Crop> boundarySeeds) {
        if (labels == null || gray == null
                || labels.length != width * height || gray.length != width * height) return new ArrayList<>();
        if (rawStaffs == null) rawStaffs = RawStaffLineDetector.detectPrepared(gray, width, height);
        if (staffs == null) staffs = MeterSignatureGeometry.signatureStaffs(labels, gray, width, height, rawStaffs);
        java.util.function.Predicate<Crop> eligible = crop -> {
            int measure = followingMeasure(crop, width, height, measures);
            return measure >= 0
                    && precedesNotes(crop, labels, gray, width, height, measure, measures, notes);
        };
        var candidates = MeterCandidateSearch.candidates(
                labels, gray, width, height, eligible, staffs, measures, boundarySeeds);
        if (!MeterCandidateSourcePolicy.RESTART_INLINE_STAFF) {
            if (candidates.size() >= 48) return candidates;
            return MeterDoubleRuleCrop.supplement(
                    candidates, labels, gray, width, height, measures, notes, rawStaffs);
        }
        if (candidates.size() >= 48 || labels == null || gray == null
                || labels.length != (long) width * height || gray.length != labels.length) return candidates;
        var result = new ArrayList<>(candidates);
        for (var crop : MeterSignatureGeometry.restartedStaffCrops(labels, gray, width, height, measures, notes)) {
            MeterCandidateSearch.addCandidate(result, crop, eligible);
            if (result.size() >= 48) break;
        }
        return MeterDoubleRuleCrop.supplement(result, labels, gray, width, height, measures, notes, rawStaffs);
    }

    /** Signature precedes the first note of its bar; repeated multi-rest rectangles use the first. */
    public static int followingMeasure(
            Crop crop, int width, int height, List<MeasureRegion> measures) {
        float center = (crop.left() + crop.right()) * .5f / width;
        float y = (crop.top() + crop.bottom()) * .5f / height;
        int best = -1;
        float distance = Float.MAX_VALUE;
        for (int i = 0; i < measures.size(); i++) {
            MeasureRegion region = measures.get(i);
            if (y < region.top() || y > region.bottom() || center > region.right()) continue;
            float delta = Math.abs(center - region.left());
            if (center >= region.left() && center <= region.right()) delta = 0;
            if (delta > crop.gap() * 7 / width || delta >= distance) continue;
            best = i;
            distance = delta;
        }
        if (best < 0 && !measures.isEmpty()) {
            var opening = measures.get(0);
            if (y >= opening.top() && y <= opening.bottom() && center < opening.left()
                    && (opening.left() - center) * width <= crop.gap() * 21) return 0;
        }
        return best;
    }

    public static boolean precedesNotes(
            Crop crop,
            int width,
            int height,
            int measure,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes) {
        MeasureRegion region = measures.get(measure);
        for (var note : notes) {
            if (note.measureIndex() != measure) continue;
            float y = note.pageY() * height;
            if (y < crop.top() - crop.gap() * 2 || y > crop.bottom() + crop.gap() * 2) continue;
            float x =
                    (region.left() + note.positionInMeasure() * (region.right() - region.left()))
                            * width;
            if (x < crop.left() - crop.gap() * .2f) return false;
        }
        return true;
    }

    /** A signature crop must precede the music and cannot reuse decoded head/accidental ink. */
    public static boolean precedesNotes(
            Crop crop,
            byte[] gray,
            int width,
            int height,
            int measure,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes) {
        return measure >= 0
                && measure < measures.size()
                && precedesNotes(crop, width, height, measure, measures, notes)
                && !MeterSignatureGeometry.overlapsRecognizedNote(crop, width, height, measure, measures, notes)
                && !belongsToNoteAccidental(crop, gray, width, height, measure, measures, notes);
    }

    /** The numeric crop cannot reuse a complete printed clef or grand-staff brace. */
    public static boolean precedesNotes(
            Crop crop,
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int measure,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes) {
        return crop != null
                && precedesNotes(crop, gray, width, height, measure, measures, notes)
                && !MeterHeaderInkGuard.owns(crop, labels, gray, width, height)
                && (measure != 0
                        || measures.get(0).left() * width - (crop.left() + crop.right()) * .5f
                                <= crop.gap() * 7
                        || MeterSignatureGeometry.printedOpeningPrefix(crop, labels, gray, width, height, measures.get(0)));
    }

    enum HeaderPlacement {
        ELIGIBLE, BEFORE_NOTES_IN_ANOTHER_MEASURE, INELIGIBLE;

        boolean precedesNotes() {
            return this != INELIGIBLE;
        }
    }

    /**
     * The proposed crop has already passed the same ownership checks. A reader that
     * retains it can reuse that result. Check a changed crop at most once.
     */
    static HeaderPlacement placeAcceptedHeader(
            Crop proposed, Crop accepted, byte[] labels, byte[] gray, int width, int height,
            int measure, List<MeasureRegion> measures, List<ScoreNoteEvent> notes,
            boolean checkFont, boolean checkHeader) {
        if (accepted == proposed) return HeaderPlacement.ELIGIBLE;
        boolean sameMeasure = !checkFont || followingMeasure(accepted, width, height, measures) == measure;
        if ((sameMeasure || checkHeader)
                && precedesNotes(accepted, labels, gray, width, height, measure, measures, notes))
            return sameMeasure ? HeaderPlacement.ELIGIBLE : HeaderPlacement.BEFORE_NOTES_IN_ANOTHER_MEASURE;
        return HeaderPlacement.INELIGIBLE;
    }

    /** A decoded natural beside a chord owns its narrow glyph, even when OCR reads two digits. */
    public static boolean belongsToNoteAccidental(
            Crop crop,
            byte[] gray,
            int width,
            int height,
            int measure,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes) {
        if (measure < 0 || measure >= measures.size() || crop == null) return false;
        MeasureRegion region = measures.get(measure);
        for (var note : notes) {
            if (note.measureIndex() != measure
                    || note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL) continue;
            float y = note.pageY() * height;
            if (y < crop.top() - crop.gap() || y > crop.bottom() + crop.gap()) continue;
            float x =
                    (region.left() + note.positionInMeasure() * (region.right() - region.left()))
                            * width;
            if (crop.right() >= x || x - crop.right() > crop.gap() * 2f) continue;
            if (OmrScoreInterpreter.provesNaturalMeterInk(
                    gray,
                    width,
                    height,
                    crop.left(),
                    crop.right(),
                    y,
                    crop.gap(),
                    crop.firstLine())) return true;
        }
        return false;
    }

    /** A heavy engraved four can fill to a one. Inspect the dark center of each stroke:
     * the triangular opening moves left, then closes on a narrow right-hand foot. */
    static int fourMeterDenominator(Crop crop, byte[] gray, int width, int height) {
        float gap = crop.gap();
        int top = crop.firstLine(), center = (crop.left() + crop.right()) / 2;
        if (gray == null || gray.length != (long) width * height || !(gap >= 10 && gap <= 32) || crop.right() - crop.left() < 1.3f * gap
                || crop.right() - crop.left() > 2.25f * gap || center < gap || center + gap >= width
                || top < 0 || top + 4 * gap >= height) return 0;
        int upper = 0, lower = 0, foot = 0;
        int bowl = 0, loop = 0, counter = 0, bar = 0;
        int radius = Math.round(.75f * gap);
        for (int offset = 0; offset < 4 * gap; offset++) {
            float y = offset / gap;
            if (y < .43f || y > .8f && y < 1.1f || y > 1.32f && y < 1.48f
                    || y > 1.78f && y < 2.19f || y > 2.56f && y < 3.1f || y > 3.77f) continue;
            int row = (top + offset) * width + center;
            int first = radius + 1, last = -radius - 1, run = 0, hole = 0, end = 0;
            for (int x = -radius; x <= radius; x++) {
                if ((gray[row+x] & 255) < 90) {
                    if (run > hole) { hole = run; end = x; }
                    first = Math.min(first, x);
                    last = x;
                    run = 0;
                } else if (last >= first) run++;
            }
            float span = (last - first + 1) / gap;
            float axis = (end - .5f * hole) / gap;
            if (y < .81f) {
                if (span >= .68f && hole >= .12f * gap && Math.abs(axis) <= .25f) upper++;
            } else if (y < 1.33f) {
                if (span >= .92f && hole >= .10f * gap && axis < -.06f && axis > -.45f) lower++;
            } else if (y < 1.8f) {
                if (first >= -.12f * gap && last > .26f * gap && span <= .8f) foot++;
            } else if (y < 2.6f) {
                if (span >= .84f && hole >= .36f * gap) bowl++;
            } else if (y < 3.4f) {
                if (span >= .85f && hole >= .16f * gap && hole < .56f * gap) counter++;
            } else {
                if (span >= .9f && hole >= .44f * gap) loop++;
                if (span >= .9f && hole < .1f * gap) bar++;
            }
        }
        if (upper < .15f * gap || lower < .08f * gap || foot < .15f * gap) return 0;
        if (bowl >= .16f * gap && loop >= .16f * gap && bar == 0) return 8;
        if (bowl == 0 && loop <= 1 && counter >= 1 && bar >= 1) return 4;
        return 0;
    }

}
