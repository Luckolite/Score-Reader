// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.BassDyadRecovery.bassShaftContrast;
import static io.github.luckolite.interpreter.BassDyadRecovery.regularDenseBeamHead;
import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.GraceNoteOwnership.adjacentGraceVoiceIndex;
import static io.github.luckolite.interpreter.RasterEvidence.grayInk;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.SingleShaftChords.directionalVoiceShaft;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import io.github.luckolite.interpreter.PrintedNoteValues.PrintedValueDecision;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;

final class DotRestOwnership {
    private DotRestOwnership() {}

    /** Augmentation dots are small, aligned components to the right of a real notehead. */
    /**
     * The round bulbs of a recognized rest belong to that rest, even if a staff crossing separates
     * their darkest pixels into a dot-shaped island.
     */
    private static int dotsOutsideRests(
            List<Component> candidates,
            DetectedNote note,
            List<ScoreRestEvent> rests,
            List<MeasureRegion> measures,
            byte[] gray,
            int width,
            int height,
            List<Component> accidentalInk,
            Component dotAnchor,
            List<Component> neighboringHeads) {
        return dotsOutsideRests(
                candidates,
                note,
                rests,
                measures,
                gray,
                width,
                height,
                accidentalInk,
                dotAnchor,
                neighboringHeads,
                note.staffGap());
    }

    private static int dotsOutsideRests(
            List<Component> candidates,
            DetectedNote note,
            List<ScoreRestEvent> rests,
            List<MeasureRegion> measures,
            byte[] gray,
            int width,
            int height,
            List<Component> accidentalInk,
            Component dotAnchor,
            List<Component> neighboringHeads,
            float dotGap) {
        return dotsOutsideRests(
                candidates,
                note,
                rests,
                measures,
                gray,
                width,
                height,
                accidentalInk,
                dotAnchor,
                neighboringHeads,
                dotGap,
                Float.NaN,
                null, null);
    }

    static int dotsOutsideRests(
            List<Component> candidates,
            DetectedNote note,
            List<ScoreRestEvent> rests,
            List<MeasureRegion> measures,
            byte[] gray,
            int width,
            int height,
            List<Component> accidentalInk,
            Component dotAnchor,
            List<Component> neighboringHeads,
            float dotGap,
            float sustainedSlope,
            StaffPitchTrack sustainedTrack, byte[] quarterSource) {
        if (note.event().augmentationDots() == 0 || rests.isEmpty())
            return note.event().augmentationDots();
        List<Component> excluded = new ArrayList<>(accidentalInk);
        for (ScoreRestEvent rest : rests)
            if (rest.measureIndex() == note.event().measureIndex()
                    && rest.staffIndex() == note.event().staffIndex()
                    && rest.staffCount() == note.event().staffCount()) {
                MeasureRegion bar = measures.get(rest.measureIndex());
                float x =
                        (bar.left() + rest.positionInMeasure() * (bar.right() - bar.left()))
                                * width;
                float y = rest.pageY() * height, half = rest.pageHeight() * height * .5f;
                excluded.add(
                        new Component(
                                1,
                                Math.round(x - note.staffGap() * .65f),
                                Math.round(x + note.staffGap() * .65f),
                                Math.round(y - half),
                                Math.round(y + half),
                                x,
                                y));
            }
        return excluded.isEmpty() && dotAnchor == note.head()
                ? note.event().augmentationDots()
                : AugmentationDotCount.countAugmentationDots(
                        candidates,
                        dotAnchor,
                        dotGap,
                        gray,
                        width,
                        height,
                        note.event().unbeamedDurationBeats() >= ScoreNoteEvent.DURATION_HALF,
                        excluded,
                        neighboringHeads,
                        sustainedSlope,
                        sustainedTrack, null, null, null, null, null, quarterSource);
    }

    /** Far-displaced rests belong to the opposing voice; central rests remain shared. */

    /** The bare bass tail also fixes the filled members joined above it by the same downstem. */
    static java.util.Set<Component> completePaleBassChordQuarters(List<DetectedNote> notes,
            List<ScoreNoteEvent> events, java.util.Set<Component> bassRoots,
            byte[] gray, byte[] raw, int width, int height) {
        if (bassRoots.isEmpty() || !sameRaster(gray, raw)) return java.util.Set.of();
        var changed = new java.util.HashSet<Component>();
        for (var root : notes) {
            if (!bassRoots.contains(root.head())) continue;
            float gap = root.staffGap();
            var chord = new ArrayList<Integer>(3);
            for (int i = 0; i < notes.size(); i++) {
                var candidate = notes.get(i);
                float rise = root.head().centerY() - candidate.head().centerY();
                if (GraceNoteOwnership.sameGraceVoice(candidate, root) && Math.abs(candidate.head().centerX() - root.head().centerX()) < .18f * gap
                        && rise > .55f * gap && rise <= 9 * gap) chord.add(i);
            }
            if (chord.size() != 3 || chord.stream().anyMatch(i -> !ordinaryPaleChordHead(
                    notes.get(i).head(), events.get(i), gray, raw, width, gap))) continue;
            chord.sort(Comparator.comparingDouble(i -> notes.get(i).head().centerY()));
            var geometry = chord.stream().map(i -> notes.get(i).head())
                    .map(head -> new ShadedLedgerRule.ChordHead(head.centerY(), head.minX(), head.maxX())).toList();
            if (!ShadedLedgerRule.joinedUpperDownstem(gray, raw, width, height, geometry, gap)) continue;
            for (int i : chord) {
                var event = events.get(i);
                if (event.beamCount() == 0) continue;
                events.set(i, event.withBeamDotsAndStem(0, 0, -1, ScoreNoteEvent.DURATION_QUARTER));
                changed.add(notes.get(i).head());
            }
        }
        return changed;
    }

    /** A displaced second can borrow a beam label from ink beside its bare downstem. */
    static java.util.Set<Component> restoreOpeningTrebleChordQuarters(List<DetectedNote> notes,
            List<ScoreNoteEvent> events, byte[] gray, byte[] raw, int width, int height) {
        if (!sameRaster(gray, raw) || gray == raw) return java.util.Set.of();
        var openings = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < events.size(); i++) {
            var note = events.get(i);
            if (note.staffCount() == 2 && note.staffIndex() == 0 && note.positionInMeasure() <= .17f)
                openings.computeIfAbsent(note.measureIndex(), key -> new ArrayList<>(4)).add(i);
        }
        var changed = new java.util.HashSet<Component>();
        for (var chord : openings.values()) {
            if (chord.size() != 4) continue;
            chord.sort(Comparator.comparingDouble(i -> notes.get(i).head().centerY()));
            int first = chord.get(0), second = chord.get(1), lower = chord.get(2), last = chord.get(3);
            var a = notes.get(first).head();
            var b = notes.get(second).head();
            var c = notes.get(lower).head();
            var d = notes.get(last).head();
            float gap = notes.get(last).staffGap();
            float displaced = a.centerX() - b.centerX();
            int upperBeams = events.get(first).beamCount();
            if (displaced < .74f * gap || displaced > 1.18f * gap
                    || Math.abs(a.centerX() - d.centerX()) > .22f * gap
                    || Math.abs(c.centerX() - d.centerX()) > .20f * gap
                    || (b.centerY() - a.centerY()) < .38f * gap || (b.centerY() - a.centerY()) > .72f * gap
                    || (c.centerY() - b.centerY()) < 1.35f * gap || (c.centerY() - b.centerY()) > 2.55f * gap
                    || (d.centerY() - c.centerY()) < .48f * gap || (d.centerY() - c.centerY()) > 1.30f * gap
                    || upperBeams < 1 || upperBeams > 2 || events.get(second).beamCount() != upperBeams
                    || events.get(lower).beamCount() != 0 || events.get(last).beamCount() != 0
                    || chord.stream().anyMatch(i -> !ordinaryPaleChordHead(
                            notes.get(i).head(), events.get(i), gray, raw, width, gap))) continue;
            int edge = (a.minX() + c.minX() + d.minX()) / 3;
            if (!ShadedLedgerRule.bareStaggeredChordDownstem(gray, raw, width, height, edge,
                    b.centerY(), c.centerY(), d.centerY(), gap)) continue;
            float anchor = events.get(lower).positionInMeasure();
            for (int i : new int[] {first, second}) {
                events.set(i, events.get(i).withBeamDotsAndStem(0, 0, -1, ScoreNoteEvent.DURATION_QUARTER)
                        .withPositionInMeasure(anchor));
                changed.add(notes.get(i).head());
            }
        }
        return changed;
    }

    /** Recover a filled companion only when all five equal-interval columns prove one owned beam. */
    static java.util.Set<Component> recoverClosedTrebleDyads(byte[] gray, byte[] raw,
            int width, int height, List<Staff> staffs, List<MeasureRegion> measures, List<Component> heads,
            List<Component> filledRecoveries, List<Component> recoveredHeads, List<Component> singleBeamHeads) {
        if (!sameRaster(gray, raw) || gray == raw) return java.util.Set.of();
        var result = java.util.Collections.newSetFromMap(new IdentityHashMap<Component, Boolean>());
        for (var staff : staffs) {
            float gap = staff.gap;
            if (staff.count != 2 || staff.index != 0 || gap < 12 || gap > 26) continue;
            for (var region : measures) {
                float mid = (staff.top + staff.bottom) * .5f / height;
                if (mid < region.top() || mid > region.bottom()) continue;
                float left = region.left() * width, right = region.right() * width;
                var upper = heads.stream().filter(h -> h.centerX() > left && h.centerX() < right
                        && h.centerY() >= staff.top - gap * 2.45f && h.centerY() <= staff.top + gap * .20f)
                        .sorted(Comparator.comparingDouble(h -> h.centerX())).toList();
                if (upper.size() != 5) continue;
                var low = new ArrayList<Component>(5);
                int missing = -1;
                boolean valid = true;
                for (int i = 0; i < upper.size(); i++) {
                    var high = upper.get(i);
                    if (i > 0 && (high.centerX() - upper.get(i - 1).centerX() < gap * 1.95f
                            || high.centerX() - upper.get(i - 1).centerX() > gap * 3.55f)) {
                        valid = false;
                        break;
                    }
                    var partners = heads.stream().filter(h -> Math.abs(h.centerX() - high.centerX()) <= gap * .19f
                            && h.centerY() - high.centerY() >= gap * 2.36f
                            && h.centerY() - high.centerY() <= gap * 2.66f).toList();
                    if (partners.size() > 1 || partners.isEmpty() && missing >= 0) {
                        valid = false;
                        break;
                    }
                    if (partners.isEmpty()) missing = i;
                    low.add(partners.isEmpty() ? null : partners.get(0));
                }
                if (!valid) continue;
                if (missing >= 0) {
                    var high = upper.get(missing);
                    float dx = 0, dy = 0;
                    for (int i = 0; i < upper.size(); i++) {
                        if (i == missing) continue;
                        dx += low.get(i).centerX() - upper.get(i).centerX();
                        dy += low.get(i).centerY() - upper.get(i).centerY();
                    }
                    float x = high.centerX() + dx / 4, y = high.centerY() + dy / 4;
                    if (heads.stream().anyMatch(h -> Math.abs(h.centerX() - x) < gap * .52f
                            && Math.abs(h.centerY() - y) < gap * .57f)) continue;
                    int hw = Math.round(gap * .54f), hh = Math.round(gap * .50f);
                    var recovered = new Component(Math.round(gap * gap * .79f),
                            Math.round(x) - hw, Math.round(x) + hw, Math.round(y) - hh, Math.round(y) + hh, x, y);
                    if (!PrintedSingleRailCore.proved(gray, width, height, recovered.minX(), recovered.minY(),
                            recovered.maxX(), recovered.maxY(), x, y, gap)
                            || !PrintedSingleRailCore.proved(raw, width, height, recovered.minX(), recovered.minY(),
                                    recovered.maxX(), recovered.maxY(), x, y, gap)) continue;
                    low.set(missing, recovered);
                }
                if (!provedClosedTrebleDyads(gray, raw, width, height, upper, low, gap, staff.top)) continue;
                if (missing >= 0) {
                    var recovered = low.get(missing);
                    heads.add(recovered);
                    filledRecoveries.add(recovered);
                    recoveredHeads.add(recovered);
                    singleBeamHeads.add(recovered);
                }
                result.addAll(upper);
                result.addAll(low);
            }
        }
        return result;
    }

    private static boolean provedClosedTrebleDyads(byte[] gray, byte[] raw, int width, int height,
            List<Component> upper, List<Component> low, float gap, float staffTop) {
        int[][] shafts = new int[5][];
        for (int i = 0; i < shafts.length; i++) {
            var high = upper.get(i);
            var bottom = low.get(i);
            int x = Math.round(bottom.centerX());
            if (x < 2 * gap || x + 2 * gap >= width || high.centerY() < gap
                    || bottom.centerY() + 4.4f * gap >= height
                    || !FilledSparseBeamHead.completeInterior(gray, width, height, high.centerX(), high.centerY(), gap)
                    || !FilledSparseBeamHead.completeInterior(raw, width, height, high.centerX(), high.centerY(), gap)
                    || !FilledSparseBeamHead.completeInterior(gray, width, height, bottom.centerX(), bottom.centerY(), gap)
                    || !FilledSparseBeamHead.completeInterior(raw, width, height, bottom.centerX(), bottom.centerY(), gap))
                return false;
            int[] stem = attachedRawStem(gray, width, height, bottom, gap);
            if (stem == null || stem[2] != 1 || stem[1] - bottom.centerY() < gap * 2.32f
                    || stem[1] - bottom.centerY() > gap * 4.15f || stem[0] < gap || stem[0] + gap >= width)
                return false;
            shafts[i] = stem;
            float from = high.centerY() + gap * .51f, to = bottom.centerY() - gap * .45f;
            boolean paired = false;
            int radius = Math.round(gap * .14f);
            for (int axis = stem[0] - radius; axis <= stem[0] + radius; axis++)
                if (ShadedLedgerRule.shaftBetween(gray, width, axis, from, to, gap, .53f)
                        && ShadedLedgerRule.shaftBetween(raw, width, axis, from, to, gap, .53f)) paired = true;
            if (!paired || !ShadedLedgerRule.shaftBetween(raw, width, stem[0], bottom.centerY() + .45f * gap,
                    stem[1] - .48f * gap, gap, .53f)) return false;
        }
        return PrintedSingleBeamPath.closedShadedDyadRail(gray, raw, width, height, shafts, gap, staffTop);
    }

    /** A natural's lower spine can imitate a second beam against a short downstem.
     * Keep the eighth only with a printed shaft and one uninterrupted rail to its peer. */
    /** A sharp abutting the last downstem can imitate a second beam. Project the
     * preceding rail to that stem and reject any independent hook or second rail. */
    static boolean terminalSharpOnSingleRail(List<DetectedNote> printed, List<ScoreNoteEvent> notes,
            int index, byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        var end = notes.get(index);
        if (end.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP || end.positionInMeasure() < .75f
                || end.stemDirection() >= 0 || !regularDenseBeamHead(end)
                || adjacentGraceVoiceIndex(printed, index, 1) >= 0 || gray == raw || !sameRaster(gray, raw))
            return false;
        int previous = adjacentGraceVoiceIndex(printed, index, -1);
        if (previous < 0) return false;
        int first = adjacentGraceVoiceIndex(printed, previous, -1);
        if (first < 0) return false;
        var head = printed.get(index).head();
        float gap = printed.get(index).staffGap();
        if (gap < 12 || gap > 26 || head.minX() < gap || head.maxX() + gap >= width) return false;
        var a = notes.get(first);
        var b = notes.get(previous);
        if (a.beamCount() != 1 || b.beamCount() != 1 || a.stemDirection() != -1 || b.stemDirection() != -1
                || !regularDenseBeamHead(a) || !regularDenseBeamHead(b)) return false;
        var left = directionalVoiceShaft(gray, width, height, printed.get(first).head(), gap, 1);
        var middle = directionalVoiceShaft(gray, width, height, printed.get(previous).head(), gap, 1);
        if (left == null || middle == null || middle[0] - left[0] < gap * 1.2f
                || Math.abs(middle[1] - left[1]) > gap * .45f) return false;
        int x = head.minX(), dx = x - middle[0];
        if (dx < gap * 1.8f || dx > gap * 3.4f) return false;
        int y = middle[1] + Math.round(dx * (middle[1] - left[1]) / (float) (middle[0] - left[0]));
        float top = head.centerY() + (end.staffStep() - 8) * gap * .5f;
        return y - head.centerY() > gap * 1.95f && y - head.centerY() < gap * 3.45f && y < height
                && bareShaftSpan(labels, gray, raw, width, x, head.maxY() + 1, y - Math.round(.48f * gap), gap)
                && PrintedSingleBeamPath.singleBesideAccidental(gray, raw, width, height,
                        middle, new int[] {x, y, 1}, gap, top);
    }

    private static boolean bareShaftSpan(byte[] labels, byte[] gray, byte[] raw, int width,
            int x, int start, int end, float gap) {
        if (end - start < gap * .65f || !bassShaftContrast(gray, raw, width, x, start, end,
                Math.round(gap * .28f), true, .68f, gap * .35f)) return false;
        int classified = 0;
        for (int y = start; y <= end; y++) {
            int at = y * width + x;
            if (labels[at] == OmrMeasurePostProcessor.STEM_OR_REST
                    || labels[at + 1] == OmrMeasurePostProcessor.STEM_OR_REST
                    || labels[at - 1] == OmrMeasurePostProcessor.STEM_OR_REST) classified++;
        }
        return classified >= (end - start + 1) * .80f;
    }

    /** A short faded extension above an octave can leave only the lower head
     * with a reliable shaft. Require a bare tip and a continuous shaft between heads. */
    private static boolean bareClosingOctave(Component high, Component low,
            byte[] labels, byte[] gray, byte[] raw, int width, int height, float gap) {
        if (Math.abs(high.centerX() - low.centerX()) > .18f * gap
                || Math.abs(low.centerY() - high.centerY() - 3.5f * gap) > gap * .38f
                || high.centerY() < 4 * gap || high.minX() < 2 * gap || high.maxX() + 2 * gap >= width
                || !printedFilledOval(gray, width, low, gap) || !printedFilledOval(raw, width, low, gap)) return false;
        int[] a = attachedRawStem(gray, width, height, low, gap);
        int[] b = attachedRawStem(raw, width, height, low, gap);
        if (a == null || b == null || a[2] != -1 || b[2] != -1 || Math.abs(a[0] - b[0]) > gap * .15f
                || Math.abs(a[1] - b[1]) > gap * .2f || Math.abs(a[0] - high.maxX()) > gap * .2f
                || high.centerY() - a[1] < gap || high.centerY() - a[1] > gap * 2.7f) return false;
        return bareShaftSpan(labels, gray, raw, width, a[0], high.maxY() + 1, low.minY() - 1, gap)
                && bareOctaveTip(gray, width, a[0], high.minY(), gap)
                && bareOctaveTip(raw, width, b[0], high.minY(), gap);
    }

    private static boolean bareOctaveTip(byte[] ink, int width, int x, int headTop, float gap) {
        int end = headTop - 1;
        return !hasDyadTailBranch(ink, width, x, end, gap)
                && !hasDyadTailBranch(ink, width, x, end - Math.round(gap), gap);
    }

    static boolean returningNatural(List<DetectedNote> notes, List<ScoreNoteEvent> events,
            int i, byte[] gray, byte[] raw, int width, int height) {
        var n = events.get(i);
        if (gray == null || raw == null || n.stemDirection() != -1 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL) return false;
        int prior = adjacentGraceVoiceIndex(notes, i, -1);
        if (prior < 0) return false;
        var p = events.get(prior);
        if (p.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP || p.staffStep() != n.staffStep()
                || p.beamCount() != 1 || p.stemDirection() != -1 || p.tupletDivisor() != 1
                || p.crossStaffBeam() || ScoreNoteTiming.grace(p) || p.augmentationDots() != 0) return false;
        float gap = notes.get(i).staffGap();
        var head = notes.get(i).head();
        var a = directionalVoiceShaft(gray, width, height, notes.get(prior).head(), gap, 1);
        var b = directionalVoiceShaft(gray, width, height, head, gap, 1);
        float top = head.centerY() + (n.staffStep() - 8) * gap * .5f;
        return PrintedSingleBeamPath.singleInclined(gray, width, height, a, b, gap, top)
                && PrintedSingleBeamPath.singleInclined(raw, width, height, a, b, gap, top);
    }

    static boolean naturalOnSingleRail(List<DetectedNote> notes, List<ScoreNoteEvent> events,
            int i, byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        var note = events.get(i);
        if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.beamCount() != 2
                || note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL
                || note.staffStep() != 0 || note.stemDirection() > 0 || note.augmentationDots() != 0
                || note.tupletDivisor() != 1 || note.crossStaffBeam() || (note.articulations() & NoteOrnament.GRACE) != 0
                || gray == raw || !sameRaster(gray, raw)) return false;
        int peer = adjacentGraceVoiceIndex(notes, i, 1);
        if (peer < 0) return false;
        var next = events.get(peer);
        var a = notes.get(i).head();
        var b = notes.get(peer).head();
        float gap = notes.get(i).staffGap();
        if (next.kind() != ScoreNoteEvent.Kind.PITCHED || next.beamCount() != 1
                || next.stemDirection() > 0 || next.augmentationDots() != 0 || next.tupletDivisor() != 1
                || next.crossStaffBeam() || (next.articulations() & NoteOrnament.GRACE) != 0
                || gap < 12 || gap > 26 || b.centerX() - a.centerX() < gap * 1.7f
                || b.centerX() - a.centerX() > gap * 3 || a.centerY() - b.centerY() < gap * .6f
                || a.centerY() - b.centerY() > gap * 2) return false;
        int[] end = directionalVoiceShaft(gray, width, height, b, gap, 1);
        if (end == null || end[1] - a.centerY() < gap * 1.9f || end[1] - a.centerY() > gap * 2.7f)
            return false;
        int from = a.maxY() + 1, to = end[1] - Math.round(gap * .5f);
        if (to - from < gap * .65f) return false;
        int stem = a.minX();
        int supported = 0;
        for (int y = from; y <= to; y++) {
            int at = y * width + stem;
            if (labels[at] != OmrMeasurePostProcessor.STEM_OR_REST) return false;
            if ((gray[at] & 255) < 185 && (raw[at] & 255) < 190) supported++;
        }
        return supported >= (to - from + 1) * .7f
                && PrintedSingleBeamPath.singleBesideAccidental(gray, raw, width, height,
                        new int[] {stem, end[1], 1}, end, gap, a.centerY() - 4 * gap);
    }

    static void restoreCompactLeaps(List<DetectedNote> printed, List<ScoreNoteEvent> notes,
            byte[] labels, byte[] gray, byte[] raw, int w, int h,
            IdentityHashMap<Component, List<String>> admissions,
            IdentityHashMap<Component, PrintedValueDecision> routes) {
        for (int i = 0; i+2 < notes.size(); i++) {
            var a = notes.get(i);
            var b = notes.get(i+1);
            var c = notes.get(i+2);
            if (a.staffCount() != 1 || b.staffCount() != 1 || c.staffCount() != 1
                    || a.measureIndex() != b.measureIndex() || a.measureIndex() != c.measureIndex()
                    || !regularDenseBeamHead(a) || !regularDenseBeamHead(b) || !regularDenseBeamHead(c)
                    || a.beamCount()+b.beamCount()+c.beamCount() != 2
                    || a.beamCount() > 1 || b.beamCount() > 1 || c.beamCount() > 1) continue;
            int index = a.beamCount() == 0 ? i : b.beamCount() == 0 ? i+1 : i+2;
            var quarter = notes.get(index);
            int dir = quarter.stemDirection();
            if (dir == 0 || quarter.unbeamedDurationBeats() != 1
                    || a.stemDirection()*dir < 0 || b.stemDirection()*dir < 0 || c.stemDirection()*dir < 0)
                continue;
            var lead = printed.get(i).head();
            var one = printed.get(i+1).head();
            var two = printed.get(i+2).head();
            float g = printed.get(i).staffGap();
            if (Math.abs(one.centerX()-two.centerX()) > .2f*g
                    || i > 0 && notes.get(i-1).measureIndex() == a.measureIndex()
                    && lead.centerX()-printed.get(i-1).head().centerX() < g
                    || i+3 < notes.size() && notes.get(i+3).measureIndex() == a.measureIndex()
                    && printed.get(i+3).head().centerX()-one.centerX() < g
                    || !PrintedSingleBeamPath.compactLeap(labels,gray,raw,w,h,g,lead.centerX(),lead.centerY(),
                    (one.centerX()+two.centerX())*.5f,Math.min(one.centerY(),two.centerY()),
                    Math.max(one.centerY(),two.centerY()),dir)) continue;
            notes.set(index,quarter.withBeamAndStem(1,dir,0));
            var head = printed.get(index).head();
            var facts = new ArrayList<>(admissions.getOrDefault(head,List.of()));
            facts.add("COMPACT_LEAP_SINGLE_BEAM");
            admissions.put(head,List.copyOf(facts));
            routes.computeIfPresent(head,(key,route) -> route.withCallerState(0,1,facts));
        }
    }

    /** A terminal dyad can borrow an eighth from the preceding beam despite its own bare shaft. */
    static List<DetectedNote> restoreClosingTrebleDyadRhythm(List<DetectedNote> notes,
            List<ScoreNoteEvent> events, byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        if (!sameRaster(gray, raw) || gray == raw) return List.of();
        var endings = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < events.size(); i++) {
            var note = events.get(i);
            if (note.staffCount() == 2 && note.staffIndex() == 0)
                endings.computeIfAbsent(note.measureIndex(), key -> new ArrayList<>()).add(i);
        }
        var repaired = new ArrayList<DetectedNote>();
        for (var owners : endings.values()) {
            if (owners.size() < 3) continue;
            owners.sort(Comparator.comparingDouble(i -> notes.get(i).head().centerX()));
            int last = owners.size() - 1, left = owners.get(last - 1), right = owners.get(last);
            restoreBackwardDyadHook(notes, events, owners, gray, raw, width, height, repaired);
            int upper = notes.get(left).head().centerY() < notes.get(right).head().centerY() ? left : right;
            int lower = upper == left ? right : left;
            var a = notes.get(upper).head();
            var b = notes.get(lower).head();
            float gap = notes.get(lower).staffGap();
            var top = events.get(upper);
            var bottom = events.get(lower);
            int previous = owners.get(last - 2);
            float separation = a.centerX() - notes.get(previous).head().centerX();
            if (gap >= 14 && gap <= 26 && separation > gap * 3.5f && top.positionInMeasure() >= .65f
                    && top.staffStep() - bottom.staffStep() == 7 && top.beamCount() == 2
                    && CrossedChordRecovery.plainUpperQuarterUpstem(bottom) && regularDenseBeamHead(bottom)
                    && !top.tiedFromPrevious() && !bottom.tiedFromPrevious()
                    && ordinaryPaleChordHead(a, top, gray, raw, width, gap)
                    && bareClosingOctave(a, b, labels, gray, raw, width, height, gap)) {
                var corrected = top.withBeamAndStem(0, 1, ScoreNoteEvent.DURATION_QUARTER);
                events.set(upper, corrected);
                repaired.add(new DetectedNote(corrected, a, gap));
                continue;
            }
            if (gap < 14 || gap > 26 || top.positionInMeasure() < .77f
                    || Math.abs(a.centerX() - b.centerX()) > gap * .20f
                    || b.centerY() - a.centerY() < gap * 1.65f || b.centerY() - a.centerY() > gap * 3.1f
                    || separation < gap * 1.35f || separation > gap * 3.2f
                    || events.get(previous).beamCount() == 0 || top.beamCount() != 1 || bottom.beamCount() != 0
                    || bottom.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_QUARTER
                    || !ordinaryPaleChordHead(a, top, gray, raw, width, gap)
                    || !ordinaryPaleChordHead(b, bottom, gray, raw, width, gap)
                    || !bareTerminalDyadShaft(labels, gray, raw, width, height, a, b, gap)) continue;
            var corrected = top.withBeamAndStem(0, -1, ScoreNoteEvent.DURATION_QUARTER);
            events.set(upper, corrected);
            repaired.add(new DetectedNote(corrected, a, gap));
        }
        return repaired;
    }

    /** One head can lose the short backward hook while its partner owns the same printed shaft. */
    private static void restoreBackwardDyadHook(List<DetectedNote> notes, List<ScoreNoteEvent> events,
            List<Integer> owners, byte[] gray, byte[] raw, int width, int height, List<DetectedNote> repaired) {
        int size = owners.size();
        if (size < 6) return;
        int a = owners.get(size - 4), b = owners.get(size - 3);
        int upper = notes.get(a).head().centerY() < notes.get(b).head().centerY() ? a : b;
        int lower = upper == a ? b : a;
        var top = events.get(upper);
        var bottom = events.get(lower);
        var h = notes.get(upper).head();
        var l = notes.get(lower).head();
        float gap = notes.get(lower).staffGap();
        int priorA = owners.get(size - 6), priorB = owners.get(size - 5);
        var priorTop = notes.get(priorA).head();
        var priorLow = notes.get(priorB).head();
        if (priorTop.centerY() > priorLow.centerY()) {
            var swap = priorTop;
            priorTop = priorLow;
            priorLow = swap;
        }
        if (gap < 14 || gap > 26 || top.positionInMeasure() < .53f || top.beamCount() != 1
                || bottom.beamCount() != 2 || !ordinaryPaleChordHead(h, top, gray, raw, width, gap)
                || !ordinaryPaleChordHead(l, bottom, gray, raw, width, gap)
                || h.centerY() + gap * 1.6f > l.centerY() || l.centerY() - h.centerY() > gap * 3.1f
                || Math.abs(h.centerX() - l.centerX()) > gap * .20f
                || Math.abs(priorTop.centerX() - priorLow.centerX()) > gap * .20f
                || Math.abs(l.centerY() - priorLow.centerY()) > gap * .35f
                || events.get(priorA).beamCount() != 1 || events.get(priorB).beamCount() != 1
                || events.get(priorA).augmentationDots() != 1 || events.get(priorB).augmentationDots() != 1)
            return;
        if (!sharedBackwardDyadHook(gray, raw, width, height, h, l, priorLow, gap)) return;
        var corrected = top.withBeamAndStem(2, -1, 0);
        events.set(upper, corrected);
        repaired.add(new DetectedNote(corrected, h, gap));
    }

    private static boolean sharedBackwardDyadHook(byte[] gray, byte[] raw, int width, int height,
            Component upper, Component lower, Component preceding, float gap) {
        int margin = Math.round(gap * .17f), flank = Math.round(gap * .27f);
        int begin = preceding.minX() + margin, end = Math.min(upper.minX(), lower.minX()) - margin;
        int first = Math.round(lower.centerY() + gap * 2.9f), last = Math.round(lower.centerY() + gap * 4.05f);
        if (begin < 0 || end - begin < gap * 1.8f || end - begin > gap * 3.2f || last >= height
                || upper.minX() - margin - flank < 1 || lower.minX() + Math.round(gap) >= width - 1)
            return false;
        int start = first;
        while (start <= last && !primaryDyadRail(gray, raw, width, begin, end, start)) start++;
        int bottom = start;
        while (bottom <= last && primaryDyadRail(gray, raw, width, begin, end, bottom)) bottom++;
        if (bottom - start < gap * .34f || bottom - start > gap * .73f) return false;
        for (int x = Math.max(upper.minX(), lower.minX()) - margin; x <= end + 2 * margin; x++) {
            if (bassShaftContrast(gray, raw, width, x, Math.round(upper.centerY() + gap * .38f),
                        Math.round(lower.centerY() - gap * .38f), flank, false, .65f, gap * .50f)
                    && shortBackwardHook(gray, width, x, start, gap)
                    && shortBackwardHook(raw, width, x, start, gap)) return true;
        }
        return false;
    }

    private static boolean primaryDyadRail(byte[] gray, byte[] raw, int width, int left, int right, int row) {
        int required = Math.round((right - left + 1) * .88f);
        return grayInk(gray, width, left, right, row, row, 165) >= required
                && grayInk(raw, width, left, right, row, row, 165) >= required;
    }

    private static boolean shortBackwardHook(byte[] ink, int width, int shaft, int primary, float gap) {
        int top = primary - Math.round(gap * .92f), bottom = primary - Math.round(gap * .14f);
        int thick = Math.round(gap * .32f), hits = 0;
        int near = Math.round(gap * .18f), far = Math.round(gap * .70f);
        for (int dx = near; dx <= far; dx++) {
            if (grayInk(ink, width, shaft - dx, shaft - dx, top, bottom, 165) >= thick) hits++;
            if (grayInk(ink, width, shaft + dx, shaft + dx, top, bottom, 165) >= thick) return false;
        }
        if (hits < (far - near + 1) * .78f) return false;
        for (int dx = Math.round(gap * .88f); dx <= Math.round(gap * 1.20f); dx++)
            if (grayInk(ink, width, shaft - dx, shaft - dx, top, bottom, 165) >= thick) return false;
        return true;
    }

    private static boolean hasDyadTailBranch(byte[] ink, int width, int shaft, int tip, float gap) {
        int near = Math.round(gap * .26f), far = Math.round(gap * 1.05f), flank = Math.round(gap * 1.45f);
        if (shaft - flank < 0 || shaft + flank >= width) return true;
        int streak = 0;
        for (int y = tip - Math.round(gap * 1.55f); y <= tip; y++) {
            int left = ink[y * width + shaft - flank] & 255;
            int right = ink[y * width + shaft + flank] & 255;
            int limit = Math.min(177, Math.max(left, right) - 23);
            boolean wing = (left >= 181 || right >= 181)
                    && (grayInk(ink, width, shaft - far, shaft - near, y, y, limit) >= (far - near + 1) * .65f
                        || grayInk(ink, width, shaft + near, shaft + far, y, y, limit) >= (far - near + 1) * .65f);
            streak = wing ? streak + 1 : 0;
            if (streak >= Math.max(3, Math.round(gap * .16f))) return true;
        }
        return false;
    }

    private static boolean bareTerminalDyadShaft(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component upper, Component lower, float gap) {
        int reach = Math.round(gap * .18f), flank = Math.round(gap * .27f);
        int left = Math.max(upper.minX(), lower.minX()) - reach, right = Math.min(upper.minX(), lower.minX()) + reach;
        int start = lower.maxY() + 1, limit = Math.round(lower.centerY() + gap * 3.75f);
        if (left - flank < 1 || right + flank >= width - 1 || limit >= height) return false;
        for (int x = left; x <= right; x++) {
            if (!bassShaftContrast(gray, raw, width, x, Math.round(upper.centerY() + gap * .38f),
                    Math.round(lower.centerY() - gap * .38f), flank, false, .70f, gap * .46f)) continue;
            int original = start - 1, prepared = start - 1;
            for (int y = start; y <= limit; y++) {
                int at = y * width + x;
                if (BassDyadRecovery.bassShaftContrast(raw, at, flank, true)) original = y;
                if (BassDyadRecovery.bassShaftContrast(gray, at, flank, true)) prepared = y;
            }
            int tip = Math.min(original, prepared);
            if (tip - lower.centerY() < gap * 2.85f || tip - lower.centerY() > gap * 3.52f
                    || Math.abs(original - prepared) > gap * .17f
                    || !bassShaftContrast(gray, raw, width, x, start, tip, flank, true, .72f, gap * .43f)
                    || !PlainQuarterShaftInk.clear(labels, gray, width, height, x, prepared, 1, gap)
                    || !PlainQuarterShaftInk.clear(labels, raw, width, height, x, original, 1, gap)
                    || hasDyadTailBranch(gray, width, x, prepared, gap)
                    || hasDyadTailBranch(raw, width, x, original, gap)) continue;
            return true;
        }
        return false;
    }

    static boolean ordinaryPaleChordHead(Component head, ScoreNoteEvent event,
            byte[] gray, byte[] raw, int width, float gap) {
        return event.kind() == ScoreNoteEvent.Kind.PITCHED && event.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !event.crossStaffBeam() && event.stemDirection() <= 0 && event.augmentationDots() == 0
                && event.tupletDivisor() == 1 && event.tupletNormalNotes() == 1
                && (event.articulations() & NoteOrnament.GRACE) == 0
                && NoteOrnament.tremoloBeams(event.articulations()) == 0
                && (event.beamCount() > 0 || event.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_QUARTER)
                && head.area() >= .60f * gap * gap
                && printedFilledOval(gray, width, head, gap) && printedFilledOval(raw, width, head, gap);
    }

    /** Keep a proved slashed prefix out of the metrical voice of its full-size bass octave. */
    static void markPaleBassChordGraces(List<DetectedNote> notes, List<ScoreNoteEvent> events,
            java.util.Set<Component> bassRoots, byte[] gray, byte[] raw, int width, int height) {
        if (bassRoots.isEmpty() || !sameRaster(gray, raw)) return;
        for (var root : notes) {
            if (!bassRoots.contains(root.head())) continue;
            for (int i = 0; i < notes.size(); i++) {
                var grace = notes.get(i);
                float gap = root.staffGap();
                float dx = root.head().centerX() - grace.head().centerX();
                if (!GraceNoteOwnership.sameGraceVoice(grace, root) || grace.event().staffStep() - root.event().staffStep() != 7
                        || dx < 1.1f * gap || dx > 2.4f * gap
                        || grace.head().maxX() - grace.head().minX() + 1 > .85f * gap
                        || grace.head().maxY() - grace.head().minY() + 1 > .77f * gap
                        || grace.head().area() > .43f * gap * gap) continue;
                boolean principal = notes.stream().anyMatch(n -> GraceNoteOwnership.sameGraceVoice(n, root)
                        && n.event().staffStep() == grace.event().staffStep()
                        && Math.abs(n.head().centerX() - root.head().centerX()) <= .16f * gap
                        && n.head().area() > grace.head().area() * 1.5f);
                if (!principal) continue;
                for (int axis = grace.head().maxX() - Math.round(.12f * gap); axis <= grace.head().maxX() + 1; axis++) {
                    if (SlashedGraceFlagInk.count(raw, width, height,
                                    grace.head().centerX(), grace.head().centerY(), axis, gap) == 1
                            && SlashedGraceFlagInk.count(gray, width, height,
                                    grace.head().centerX(), grace.head().centerY(), axis, gap) == 1) {
                        events.set(i, GraceNoteOwnership.asEngravedGrace(events.get(i), 1));
                        break;
                    }
                }
            }
        }
    }

    static boolean graceOwnedDot(
            byte[] gray,
            int width,
            int height,
            Component head,
            Component dot,
            float gap,
            List<Component> heads) {
        if (gray == null) return false;
        for (Component other : heads) {
            if (other != head
                    && other.area() > dot.area() * 1.25f
                    && Math.abs(other.centerX() - dot.centerX()) < gap * .3f
                    && Math.abs(other.centerY() - dot.centerY()) < gap * .3f
                    && attachedRawStem(gray, width, height, other, gap * .65f) != null) return true;
        }
        if (head.maxX() - head.minX() + 1 > Math.ceil(gap * .95f)
                || head.maxY() - head.minY() + 1 > Math.ceil(gap * .78f)
                || head.area() > Math.ceil(gap * .95f) * Math.ceil(gap * .78f) * .8f) return false;
        int[] stem = attachedRawStem(gray, width, height, head, gap * .65f);
        if (stem == null
                || stem[2] != -1
                || head.centerY() - stem[1] > gap * 3.3f
                || SlashedGraceFlagInk.count(
                                gray, width, height, head.centerX(), head.centerY(), stem[0], gap)
                        != 1) return false;
        boolean principal = false;
        for (Component other : heads) {
            float dx = other.centerX() - head.centerX();
            if (other != head
                    && dx >= gap * .65f
                    && dx <= gap * 3.2f
                    && Math.abs(other.centerY() - head.centerY()) <= gap * 2.5f
                    && other.area() > head.area() * 1.65f
                    && other.maxX() - other.minX() + 1 > gap * 1.05f
                    && dot.centerX() > head.centerX()
                    && dot.centerX() < other.centerX()
                    && attachedRawStem(gray, width, height, other, gap * .65f) != null) {
                principal = true;
                break;
            }
        }
        if (!principal) return false;
        for (int threshold : new int[] {65, 90, 115})
            if (AttachedGraceDotInk.matches(
                    gray, width, height, head.minX(), head.minY(), head.maxX(), head.maxY(), head.area(),
                    dot.minX(), dot.minY(), dot.maxX(), dot.maxY(), dot.area(), gap, threshold)) return true;

        for (int threshold : new int[] {165, 140, 115, 90, 65, 40})
            if (GraceConnectorInk.isHook(
                    gray,
                    width,
                    height,
                    dot.minX(),
                    dot.minY(),
                    dot.maxX(),
                    dot.maxY(),
                    dot.centerX(),
                    dot.centerY(),
                    dot.area(),
                    gap,
                    threshold)) return true;
        return false;
    }

    static boolean dotNeighborBody(byte[] ink, int width, int height, Component head, float gap) {
        if (head.maxX() - head.minX() + 1 < gap * .56f || head.maxY() - head.minY() + 1 < gap * .61f
                || head.area() < gap * gap * .26f) return false;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY()), hits = 0;
        if (x < 1 || x >= width - 1 || y < 1 || y >= height - 1) return false;
        for (int dy = -1; dy <= 1; dy++)
            for (int dx = -1; dx <= 1; dx++)
                if ((ink[(y + dy) * width + x + dx] & 255) < 150) hits++;
        return hits >= 7;
    }

    /** A compact chord's narrow returning bow can otherwise contribute a round-looking dark core. */
    static List<Component> compactChordDotBows(List<Component> symbols, byte[] labels,
            byte[] gray, int width, Component head, float gap) {
        var bows = new ArrayList<Component>();
        for (var symbol : symbols) {
            int span = symbol.maxX() - symbol.minX() + 1;
            int rise = symbol.maxY() - symbol.minY() + 1;
            if (symbol.minX() < head.maxX() || symbol.minX() - head.maxX() > gap * 2
                    || Math.abs(symbol.centerY() - head.centerY()) > gap * .7f
                    || span < gap * 1.2f || span > gap * 2.5f
                    || rise < gap * .22f || rise > gap * .75f) continue;
            int left = symbol.minX() + Math.round(span * .14f);
            int right = symbol.maxX() - Math.round(span * .14f);
            float first = Float.NaN, last = Float.NaN, middle = Float.NaN;
            int highest = 0, lowest = Integer.MAX_VALUE;
            for (int x = left; x <= right; x++) {
                int top = symbol.maxY() + 1, bottom = symbol.minY() - 1, ink = 0;
                for (int y = symbol.minY(); y <= symbol.maxY(); y++) {
                    int at = y * width + x;
                    if (labels[at] != OmrMeasurePostProcessor.SYMBOL || (gray[at] & 255) >= 165) continue;
                    top = Math.min(top, y);
                    bottom = y;
                    ink++;
                }
                if (ink == 0 || bottom - top + 1 != ink) {
                    middle = Float.NaN;
                    break;
                }
                float y = (top + bottom) * .5f;
                if (x == left) first = y;
                if (x == right) last = y;
                if (x == (left + right) / 2) middle = y;
                highest = Math.max(highest, ink);
                lowest = Math.min(lowest, ink);
            }
            if (highest <= gap * .43f && highest - lowest <= gap * .29f
                    && Math.abs(first - last) <= gap * .16f
                    && (middle > Math.max(first, last) + gap * .11f
                            || middle < Math.min(first, last) - gap * .11f)) bows.add(symbol);
        }
        return bows;
    }

    // Printed flags can fan out across several pixels. Keep every connected
    // symbol path through the bow so a dark edge cannot divert the trace.
    private static boolean broadFlagReturn(byte[] labels, byte[] gray, byte[] raw, int width,
            Component head, Component dot, float gap, int top, int edge) {
        int radius = Math.round(.35f * gap);
        int left = head.maxX() - radius, right = Math.min(width - 1, head.maxX() + Math.round(1.45f * gap));
        if (left < 0 || dot.minX() < left || dot.maxX() > right) return false;
        // With gap <= 24 the search spans at most 44 pixels.
        long paths = 0;
        for (int x = dot.minX(); x <= dot.maxX(); x++) paths |= 1L << (x - left);
        int tip = Math.round(dot.centerY()), broad = 0;
        for (int y = tip; y >= top; y--) {
            if (y < tip) paths |= (paths << 1) | (paths >>> 1);
            long next = 0;
            for (int x = left; x <= right; x++) {
                long bit = 1L << (x - left);
                int at = y * width + x;
                if ((paths & bit) != 0 && labels[at] == OmrMeasurePostProcessor.SYMBOL
                        && Math.max(gray[at] & 255, raw[at] & 255) < 145) next |= bit;
            }
            if ((next & (next << 1)) != 0) broad++;
            if (y == Math.round(head.centerY() - 1.5f * gap))
                next &= -1L << (radius + Math.round(.8f * gap));
            if (next == 0) return false;
            paths = next;
        }
        if (broad < .85f * (tip - top + 1)) return false;
        for (int x = left; x <= Math.min(right, head.maxX() + 1); x++) {
            if ((paths & (1L << (x - left))) == 0) continue;
            int stem = 0, ink = 0;
            for (int y = top; y <= edge; y++) {
                int at = y * width + x;
                if (Math.max(gray[at] & 255, raw[at] & 255) >= 200) continue;
                ink++;
                if (y >= edge - .9f * gap && labels[at] == OmrMeasurePostProcessor.STEM_OR_REST) stem++;
            }
            if (stem >= .6f * gap && ink >= 2f * gap) return true;
        }
        return false;
    }

    // At a staff rule, a dark-core threshold can sever the tip of an eighth
    // flag. Follow only continuous, jointly printed symbol ink back to the
    // head's own upstem. A detached mark or a competing stroke stays separate.
    static boolean returningFlagTip(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, Component dot, float gap) {
        if (!(gap >= 5 && gap <= 24) || dot.area() > .10f * gap * gap
                || dot.maxX() - dot.minX() > .45f * gap || dot.maxY() - dot.minY() > .45f * gap
                || dot.centerY() > head.centerY() - .2f * gap || dot.centerY() < head.centerY() - .8f * gap
                || dot.centerX() < head.maxX() + .35f * gap || dot.centerX() > head.maxX() + 1.2f * gap
                || !sameRaster(gray, raw) || !sameRaster(gray, labels)
                || gray.length != (long) width * height) return false;
        int top = Math.round(head.centerY() - 3 * gap);
        int edge = Math.round(head.centerY() - .65f * gap);
        if (top < 0 || head.maxX() < 2 || dot.maxY() >= height || dot.maxX() + 1 >= width) return false;
        if (gap >= 10 && broadFlagReturn(labels, gray, raw, width, head, dot, gap, top, edge)) return true;
        if (dot.maxX() - dot.minX() > .35f * gap
                || dot.maxY() - dot.minY() > .35f * gap) return false;
        // At higher resolution a staff stripe can divide the returning
        // arc into several symbol runs. Require the full outward bow,
        // continuous ink in both planes and a separate supporting shaft.
        boolean wide = gap > 12;
        int trace = Math.round(dot.centerX()), outer = trace, rules = 0;
        int limit = Math.min(width - 1, dot.maxX() + (wide ? Math.round(.5f * gap) : 1));
        for (int y = dot.maxY(); y >= top; y--) {
            int best = -1, tone = wide ? 145 : 120;
            for (int x = Math.max(head.maxX() - 1, trace - 1); x <= Math.min(limit, trace + 1); x++) {
                int at = y * width + x;
                if (labels[at] != OmrMeasurePostProcessor.SYMBOL
                        && !(wide && labels[at] == OmrMeasurePostProcessor.STAFF)) continue;
                int shade = Math.max(gray[at] & 255, raw[at] & 255);
                if (shade < tone) {
                    best = x;
                    tone = shade;
                }
            }
            if (best < 0 || y >= dot.minY() && (best < dot.minX() || best > dot.maxX())) return false;
            if (wide && labels[y * width + best] == OmrMeasurePostProcessor.STAFF) rules++;
            outer = Math.max(outer, best);
            trace = best;
        }
        if (wide && rules > .55f * gap) return false;
        boolean narrow = wide && outer < dot.centerX() + .25f * gap;
        // A steep hook may end directly below its crest. Require an all-symbol
        // path past a separate shaft, with no staff ink bridging the two.
        if (narrow && (rules != 0 || outer - head.maxX() < .75f * gap
                || dot.centerX() - head.maxX() < .65f * gap)) return false;
        if (Math.abs(trace - head.maxX()) > .25f * gap) return false;
        for (int x = trace - 1; x <= trace + 1; x++) {
            int shaft = 0, faded = 0;
            for (int y = top; y <= edge; y++) {
                int at = y * width + x;
                if (Math.max(gray[at] & 255, raw[at] & 255) >= 200) {
                    if (!narrow || ++faded > .2f * gap) break;
                } else if (labels[at] == OmrMeasurePostProcessor.STEM_OR_REST) shaft++;
                if (y == edge && shaft >= gap) return true;
            }
        }
        return false;
    }
}
