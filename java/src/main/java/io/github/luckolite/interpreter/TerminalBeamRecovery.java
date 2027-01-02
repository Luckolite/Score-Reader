// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.RasterEvidence.grayInk;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import io.github.luckolite.interpreter.PrintedNoteValues.PrintedValueDecision;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;

final class TerminalBeamRecovery {
    private TerminalBeamRecovery() {}

    /** Restore a closed terminal four-note downstem group when preparation has narrowed its seam. */
    static List<Component> recoverNarrowedSeamTerminalQuartets(List<DetectedNote> printed,
            List<ScoreNoteEvent> voiced, byte[] gray, byte[] raw, int width, int height) {
        if (!sameRaster(gray, raw) || gray == raw) return List.of();
        var upper = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < voiced.size(); i++) {
            var note = voiced.get(i);
            var head = printed.get(i);
            if (note.staffCount() != 2 || note.staffIndex() != 0 || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || (note.articulations() & NoteOrnament.GRACE) != 0
                    || head.head().area() < head.staffGap() * head.staffGap() * .64f) continue;
            upper.computeIfAbsent(note.measureIndex(), key -> new ArrayList<>()).add(i);
        }
        var repaired = new ArrayList<Component>();
        for (var measure : upper.values()) {
            int size = measure.size();
            if (size < 5) continue;
            measure.sort(Comparator.comparingDouble(i -> printed.get(i).head().centerX()));
            if (size == 8) recoverOpeningQuartetWithClosedMiddle(
                    measure, printed, voiced, gray, raw, width, height, repaired);
            var group = measure.subList(size - 4, size);
            var first = printed.get(group.get(0));
            float gap = first.staffGap();
            if (gap < 14 || gap > 26 || first.event().positionInMeasure() < .51f
                    || voiced.get(group.get(3)).positionInMeasure() < .87f
                    || first.head().centerX() - printed.get(measure.get(size - 5)).head().centerX() < gap * 1.34f)
                continue;
            float[] xs = new float[4], ys = new float[4];
            boolean eligible = true, mixed = false;
            for (int i = 0; i < 4; i++) {
                int index = group.get(i);
                var note = voiced.get(index);
                var head = printed.get(index).head();
                if (note.beamCount() < 1 || note.beamCount() > 2 || note.tupletDivisor() != 1
                        || note.stemDirection() > 0 || note.crossStaffBeam() || note.unbeamedDurationBeats() != 0
                        || note.augmentationDots() > 1
                        || !printedFilledOval(gray, width, head, gap) || !printedFilledOval(raw, width, head, gap)) {
                    eligible = false;
                    break;
                }
                xs[i] = head.centerX();
                ys[i] = head.centerY();
                mixed |= note.beamCount() == 1;
                if (i > 0 && (ys[i] - ys[i - 1] < gap * .30f || ys[i] - ys[i - 1] > gap * .75f)) {
                    eligible = false;
                    break;
                }
            }
            if (!eligible || !mixed) continue;
            var rails = PairedGraceBeamInk.closedDownstemQuartet(raw, raw, width, height, xs, ys, gap);
            if (!PairedGraceBeamInk.corroboratesNarrowedQuartetSeam(gray, width, height, xs, ys, gap, rails))
                continue;
            for (int i = 0; i < 4; i++) {
                int index = group.get(i);
                var note = voiced.get(index);
                int dots = note.augmentationDots();
                if (dots == 1 && i < 3 && quartetFollowingGlyphOwnsDot(gray, raw, width, height,
                        xs[i], ys[i], xs[i + 1], gap)) dots = 0;
                if (note.beamCount() == 2 && note.stemDirection() == -1 && dots == note.augmentationDots()) continue;
                voiced.set(index, note.withBeamDotsAndStem(2, dots, -1, 0));
                repaired.add(printed.get(index).head());
            }
        }
        return repaired;
    }

    /** Preparation may close only the middle seam within one of two separately printed quartets. */
    private static void recoverOpeningQuartetWithClosedMiddle(List<Integer> measure,
            List<DetectedNote> printed, List<ScoreNoteEvent> voiced, byte[] gray, byte[] raw,
            int width, int height, List<Component> repaired) {
        float gap = printed.get(measure.get(0)).staffGap();
        if (gap < 15 || gap > 26
                || voiced.get(measure.get(0)).positionInMeasure() > .23f
                || voiced.get(measure.get(4)).positionInMeasure() < .48f) return;
        float[][] xs = new float[2][4], ys = new float[2][4];
        int missing = -1;
        for (int i = 0; i < measure.size(); i++) {
            int index = measure.get(i);
            var note = voiced.get(index);
            var head = printed.get(index).head();
            if (!BassDyadRecovery.regularDenseBeamHead(note) || note.unbeamedDurationBeats() != 0
                    || note.stemDirection() > 0 || note.beamCount() < 1 || note.beamCount() > 2)
                return;
            if (note.beamCount() == 1) {
                if (i < 1 || i > 2 || missing >= 0) return;
                missing = index;
            }
            xs[i / 4][i % 4] = head.centerX();
            ys[i / 4][i % 4] = head.centerY();
        }
        if (missing < 0 || xs[1][0] - xs[0][3] < gap * 1.7f
                || PairedGraceBeamInk.closedDownstemQuartet(gray, raw, width, height, xs[1], ys[1], gap) == null)
            return;
        if (!PairedGraceBeamInk.closedMiddleSeamQuartet(gray, raw, width, height, xs[0], ys[0], gap))
            return;
        voiced.set(missing, voiced.get(missing).withBeamAndStem(2, -1, 0));
        repaired.add(printed.get(missing).head());
    }

    /** The normalized round cap is part of a taller inter-note glyph in both source planes. */
    private static boolean quartetFollowingGlyphOwnsDot(byte[] gray, byte[] raw, int width, int height,
            float headX, float headY, float nextX, float gap) {
        var dot = WrappedTripletDotInk.singleAugmentationCore(gray, width, height, headX, headY, nextX, gap);
        if (dot == null || WrappedTripletDotInk.singleAugmentationCore(raw, width, height, headX, headY, nextX, gap) != null)
            return false;
        int left = dot.x() - Math.round(gap * .40f), right = dot.x() + Math.round(gap * .31f);
        int top = dot.y() + Math.round(gap * .16f), bottom = dot.y() + Math.round(gap * .92f);
        if (left < 0 || right >= width || bottom >= height) return false;
        int dense = 0;
        for (int y = top; y <= bottom; y++) {
            int rawHits = grayInk(raw, width, left, right, y, y, 166);
            int readyHits = grayInk(gray, width, left, right, y, y, 166);
            if (rawHits >= gap * .30f && readyHits >= gap * .30f) dense++;
        }
        return dense >= (bottom - top + 1) * .86f
                && grayInk(raw, width, left, right, bottom, bottom, 166) >= gap * .30f;
    }

    /** Resolve a final upstem whose two printed rails converge at the bound tip. */
    static List<Component> recoverConvergingTerminalUpstemBeams(
            List<DetectedNote> printed, List<ScoreNoteEvent> voiced,
            byte[] gray, byte[] raw, int width, int height) {
        if (!sameRaster(gray, raw) || raw == gray) return List.of();
        var recovered = new ArrayList<Component>();
        for (int i = 2; i < voiced.size(); i++) {
            var terminal = voiced.get(i);
            if (!regularTerminalBeamHead(terminal) || terminal.staffIndex() != 0 || terminal.staffCount() != 2
                    || terminal.beamCount() != 1 || terminal.stemDirection() != 1
                    || terminal.positionInMeasure() < .84f
                    || NoteOrnament.tremoloBeams(terminal.articulations()) != 0) continue;
            var end = printed.get(i);
            float gap = end.staffGap();
            if (gap < 11 || gap > 28) continue;
            int before = previousTerminalUpstem(printed, voiced, i, gap, 2);
            if (before < 0) continue;
            boolean startsSecondary = previousTerminalUpstem(printed, voiced, before, gap, 1) >= 0;
            if (!startsSecondary && previousTerminalUpstem(printed, voiced, before, gap, 2) < 0)
                continue;
            var start = printed.get(before).head();
            float distance = end.head().centerX() - start.centerX();
            if (distance < gap * 2.05f || distance > gap * 3.4f
                    || Math.abs(start.centerY() - end.head().centerY()) > gap * .75f) continue;
            if (startsSecondary) {
                if (!StemOwnedBeamTip.pairedConvergingUpstemShaft(
                        gray, raw, width, height,
                        start.maxX(), start.centerY(), end.head().maxX(), end.head().centerY(), gap)) continue;
            } else {
                int a = StemOwnedBeamTip.convergingUpstemShaft(gray, width, height,
                        start.maxX(), start.centerY(), end.head().maxX(), end.head().centerY(), gap);
                int b = StemOwnedBeamTip.convergingUpstemShaft(raw, width, height,
                        start.maxX(), start.centerY(), end.head().maxX(), end.head().centerY(), gap);
                if (a < 0 || b < 0 || Math.abs(a - b) > gap * .18f) continue;
            }
            voiced.set(i, terminal.withBeamAndStem(2, 1));
            recovered.add(end.head());
        }
        return recovered;
    }

    private static int previousTerminalUpstem(
            List<DetectedNote> printed, List<ScoreNoteEvent> voiced, int i, float gap, int beams) {
        var owner = voiced.get(i);
        float x = printed.get(i).head().centerX();
        for (int j = i - 1; j >= Math.max(0, i - 8); j--) {
            var other = voiced.get(j);
            if (other.measureIndex() != owner.measureIndex()) return -1;
            if (other.staffIndex() != owner.staffIndex() || other.staffCount() != owner.staffCount()) continue;
            float distance = x - printed.get(j).head().centerX();
            if (distance < gap * .28f) continue;
            return distance >= gap * 1.12f && distance <= gap * 3.4f
                    && regularTerminalBeamHead(other) && other.beamCount() == beams
                    && other.stemDirection() == 1 ? j : -1;
        }
        return -1;
    }

    /** A short print dropout can obscure the terminal downstem without adding a beam rail. */
    // A nearby marking can extend a shaft past the beam on a blurred scan.
    // Use the clean tip as the anchor and require two separate ribbons across the pair.
    private static boolean closedDownstemRibbon(byte[] page, int w, int h, int left, int right,
            int tip, float gap, int contrast) {
        int depth = Math.round(.4f * gap), spacing = Math.round(.82f * gap);
        int outer = tip - depth, inner = outer - spacing;
        int flank = Math.round(.56f * gap), radius = Math.max(1, Math.round(.11f * gap));
        if (inner <= radius || tip >= h || left < flank || right + flank >= w
                || right - left < gap * 1.9f || right - left > gap * 2.85f) return false;
        for (int x : new int[]{left - flank, right + flank})
            if ((page[outer * w + x] & 255) < 105) return false;
        int bright = 0, checked = 0;
        for (int x = left + depth; x <= right - depth; x++) {
            int dark = 0, light = 0;
            for (int d = -radius; d <= radius; d++) {
                dark = Math.max(dark, page[(inner + d) * w + x] & 255);
                dark = Math.max(dark, page[(outer + d) * w + x] & 255);
            }
            if (dark > 100) return false;
            for (int y = inner + radius + 1; y < outer - radius; y++)
                light = Math.max(light, page[y * w + x] & 255);
            if (light >= dark + contrast) bright++;
            checked++;
        }
        return bright >= .80f * checked;
    }

    private static boolean overextendedDoubleBeam(byte[] gray, byte[] raw, int w, int h,
            Component a, Component b, float gap) {
        if (gap < 9 || gap > 26 || b.centerX() - a.centerX() < gap * 1.9f || b.centerX() - a.centerX() > gap * 2.85f
                || Math.abs(b.centerY() - a.centerY()) > gap * .36f) return false;
        int[] left = attachedRawStem(gray, w, h, a, gap, -1);
        int[] right = attachedRawStem(gray, w, h, b, gap, -1);
        if (left == null || right == null || left[2] != 1 || right[2] != 1
                || left[1] - right[1] < gap * .5f || left[1] - right[1] > gap * 1.4f
                || right[1] - b.centerY() < gap * 3.1f || right[1] - b.centerY() > gap * 4.4f) return false;
        int[] x = attachedRawStem(raw, w, h, a, gap, -1);
        int[] y = attachedRawStem(raw, w, h, b, gap, -1);
        return x != null && y != null && x[2] == 1 && y[2] == 1
                && Math.abs(x[0] - left[0]) <= .2f * gap && Math.abs(y[0] - right[0]) <= .2f * gap
                && x[1] >= right[1] && y[1] >= right[1] - .2f * gap
                && closedDownstemRibbon(gray, w, h, left[0], right[0], right[1], gap, 45)
                && closedDownstemRibbon(raw, w, h, left[0], right[0], right[1], gap, 30);
    }

    static List<Component> recoverInterruptedTerminalDoubleBeams(
            List<DetectedNote> printed, List<ScoreNoteEvent> voiced, List<Staff> staffs,
            byte[] labels, byte[] gray, byte[] original, int w, int h) {
        if (gray == null || original == null || original.length != gray.length || original == gray)
            return List.of();
        var recovered = new ArrayList<Component>();
        for (int i = 0; i < voiced.size(); i++) {
            var note = voiced.get(i);
            if (i > 0 && note.staffCount() == 1 && note.beamCount() == 1 && note.stemDirection() == -1
                    && regularTerminalBeamHead(note) && NoteOrnament.tremoloBeams(note.articulations()) == 0) {
                var prev = voiced.get(i - 1);
                var a = printed.get(i - 1);
                var b = printed.get(i);
                if (prev.measureIndex() == note.measureIndex() && prev.staffCount() == 1
                        && prev.staffStep() == note.staffStep() && prev.stemDirection() == -1
                        && prev.beamCount() == 1 && regularTerminalBeamHead(prev)
                        && NoteOrnament.tremoloBeams(prev.articulations()) == 0
                        && overextendedDoubleBeam(gray, original, w, h, a.head(), b.head(), b.staffGap())) {
                    voiced.set(i - 1, prev.withBeamAndStem(2, -1));
                    voiced.set(i, note.withBeamAndStem(2, -1));
                    recovered.add(a.head());
                    recovered.add(b.head());
                }
                continue;
            }
            if (!regularTerminalBeamHead(note) || note.staffCount() != 2 || note.staffIndex() != 0
                    || note.beamCount() != 3 || note.stemDirection() != 0) continue;
            var terminal = printed.get(i);
            float gap = terminal.staffGap();
            if (gap < 10 || gap > 30) continue;
            int middle = precedingDoubleBeamHead(printed, voiced, i, gap);
            int first = middle < 0 ? -1 : precedingDoubleBeamHead(printed, voiced, middle, gap);
            if (first < 0) continue;
            var staff = StaffHeadAssignment.staffForHead(labels, gray, w, h, staffs, terminal.head());
            if (staff == null) continue;
            var track = staff.pitchTrack == null
                    ? StaffPitchTrack.linear(w, staff.pitchBottom, gap, 0) : staff.pitchTrack;
            var prepared = interruptedTerminalDoubleBeam(
                    gray, w, h, printed.get(first).head(), printed.get(middle).head(), terminal.head(), gap, track);
            if (prepared == null) continue;
            var raw = interruptedTerminalDoubleBeam(
                    original, w, h, printed.get(first).head(), printed.get(middle).head(), terminal.head(), gap, track);
            if (raw == null || Math.abs(prepared.left() - raw.left()) > gap * .20f
                    || Math.abs(prepared.endY() - raw.endY()) > gap * .24f) continue;
            voiced.set(i, note.withBeamAndStem(2, -1));
            recovered.add(terminal.head());
        }
        return recovered;
    }

    private static boolean regularTerminalBeamHead(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.augmentationDots() == 0 && note.unbeamedDurationBeats() == 0
                && note.tupletDivisor() == 1 && !note.crossStaffBeam()
                && (note.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static int precedingDoubleBeamHead(
            List<DetectedNote> printed, List<ScoreNoteEvent> voiced, int index, float gap) {
        var owner = voiced.get(index);
        float center = printed.get(index).head().centerX();
        for (int i = index - 1; i >= Math.max(0, index - 10); i--) {
            var note = voiced.get(i);
            if (note.measureIndex() != owner.measureIndex() || note.staffIndex() != owner.staffIndex()
                    || note.staffCount() != owner.staffCount()) continue;
            float distance = center - printed.get(i).head().centerX();
            if (distance < gap * .25f) continue;
            return distance >= gap * 1.75f && distance <= gap * 4.4f && regularTerminalBeamHead(note)
                    && note.beamCount() == 2 && note.stemDirection() == -1 ? i : -1;
        }
        return -1;
    }

    private static PrintedBeamShafts.Shaft interruptedTerminalDoubleBeam(
            byte[] ink, int w, int h, Component first, Component middle, Component terminal,
            float gap, StaffPitchTrack track) {
        if (!OpposedBeamEvidence.filledBeamEndpointCore(ink, w, h, terminal, gap)) return null;
        int[] a = SingleShaftChords.directionalVoiceShaft(ink, w, h, first, gap, 1);
        int[] b = SingleShaftChords.directionalVoiceShaft(ink, w, h, middle, gap, 1);
        if (a == null || b == null || b[0] - a[0] < gap * 1.55f) return null;
        float slope = (b[1] - a[1]) / (float) (b[0] - a[0]);
        if (Math.abs(slope) > .18f) return null;
        var firstShaft = new PrintedBeamShafts.Shaft(a[0], a[0], Math.round(first.centerY()), a[1], 1, List.of());
        var middleShaft = new PrintedBeamShafts.Shaft(b[0], b[0], Math.round(middle.centerY()), b[1], 1, List.of());
        if (!WrappedTripletRailInk.matchesExactlyTwoBeamRails(ink, w, h, firstShaft, middleShaft, gap, track))
            return null;
        int reach = Math.round(gap * .18f);
        int start = terminal.maxY() - 1, span = Math.round(gap * .60f);
        for (int x = terminal.minX() - reach; x <= terminal.minX() + reach; x++) {
            int projected = Math.round(b[1] + slope * (x - b[0]));
            if (x - span < 0 || x + gap * 1.2f >= w || start < 0 || projected + 2 >= h
                    || projected - terminal.centerY() < gap * 2.4f
                    || projected - terminal.centerY() > gap * 4.6f) continue;
            int upper = start;
            while (upper < projected && (ink[upper * w + x] & 255) < 170) upper++;
            if (upper - start < gap * .38f || upper >= projected) continue;
            int lower = upper;
            int maxGap = Math.min(projected - upper, Math.round(gap * .62f));
            while (lower < upper + maxGap && (ink[lower * w + x] & 255) >= 170) lower++;
            if (lower - upper < 2 || lower - upper >= maxGap) continue;
            int foot = lower;
            while (foot < projected && (ink[foot * w + x] & 255) < 170) foot++;
            if (foot - lower < gap * .48f || projected - lower < gap * 1.65f) continue;
            int end = projected;
            while (end >= projected - Math.round(gap * .28f)
                    && !terminalBeamCapRow(ink, w, x, end, span)) end--;
            if (end < projected - Math.round(gap * .28f)) continue;
            var shaft = new PrintedBeamShafts.Shaft(x, x, Math.round(terminal.centerY()), end, 1, List.of());
            if (WrappedTripletRailInk.matchesExactlyTwoBeamRails(ink, w, h, middleShaft, shaft, gap, track)
                    && closedTerminalDoubleBeam(ink, w, x, end, slope, gap)) return shaft;
        }
        return null;
    }

    private static boolean terminalBeamCapRow(byte[] ink, int width, int x, int y, int span) {
        if ((ink[y * width + x] & 255) >= 170) return false;
        int dark = 0;
        for (int i = 1; i <= span; i++)
            if ((ink[y * width + x - i] & 255) < 165) dark++;
        return dark >= span * .8f;
    }

    private static boolean closedTerminalDoubleBeam(
            byte[] ink, int width, int x, int end, float slope, float gap) {
        int first = Math.round(gap * .34f), last = Math.round(gap * .94f), paper = 0;
        for (int d = first; d <= last; d++) {
            int y = Math.round(end + slope * d);
            int outer = y - Math.round(gap * .34f), inner = y - Math.round(gap * 1.02f);
            if ((ink[outer * width + x + d] & 255) >= 175
                    && (ink[inner * width + x + d] & 255) >= 175) paper++;
        }
        return paper >= (last - first + 1) * .78f;
    }

    static void recordBeamRepair(IdentityHashMap<Component, List<String>> admissions,
            IdentityHashMap<Component, PrintedValueDecision> routes, Component repaired, String reason, int beams) {
        var facts = new ArrayList<>(admissions.getOrDefault(repaired, List.of()));
        facts.add(reason);
        admissions.put(repaired, List.copyOf(facts));
        routes.computeIfPresent(repaired, (head, route) -> route.withCallerState(0, beams, facts));
    }
}
