// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.RegionalPitchFrames.localStaffPitch;
import static io.github.luckolite.interpreter.RemoteLedgerEvidence.ledgerLineWithSingleWing;
import static io.github.luckolite.interpreter.ScoreGeometry.containingMeasureForStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;
import static io.github.luckolite.interpreter.UpperLedgerChains.shortLedgerRule;
import static io.github.luckolite.interpreter.UpperLedgerEvidence.downShaft;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class LedgerLineEvidence {
    private LedgerLineEvidence() {}

    static float printedLedgerLine(
            byte[] gray,
            int width,
            int height,
            Component head,
            float expected,
            float gap,
            boolean bounded) {
        return printedLedgerLine(gray, width, height, head, expected, gap, bounded, 180);
    }

    static float printedLedgerLine(
            byte[] gray,
            int width,
            int height,
            Component head,
            float expected,
            float gap,
            boolean bounded,
            int threshold) {
        return ledgerLineInStaffFrame(gray, width, height, head.centerX(), head.minX(), head.maxX(),
                expected, gap, bounded, threshold, 0);
    }

    /** Compare the ledger flanks in the same frame as the proved staff rules. */
    static float ledgerLineInStaffFrame(byte[] gray, int width, int height,
            float centerX, int headLeft, int headRight, float expected, float gap, boolean bounded,
            int threshold, float slope) {
        return ledgerLineInStaffFrame(gray, width, height, centerX, headLeft, headRight,
                expected, gap, bounded, threshold, slope, false);
    }

    static float ledgerLineInStaffFrame(byte[] gray, int width, int height,
            float centerX, int headLeft, int headRight, float expected, float gap, boolean bounded,
            int threshold, float slope, boolean checkSeparation) {
        int reach = Math.max(3, Math.round(gap * .55f)),
                range = Math.max(2, Math.round(gap * .25f));
        int flank = Math.max(2, Math.round(gap * .3f));
        int margin = slope == 0 ? 0 : (int) Math.ceil(Math.abs(slope)
                * (Math.max(centerX - headLeft, headRight - centerX) + Math.round(gap) + 2));
        int extent = Math.round(gap) + 2;
        int firstColumn = headLeft - extent;
        int[] shifts = slope == 0 ? null : new int[headRight + extent - firstColumn + 1];
        if (shifts != null) {
            for (int i = 0; i < shifts.length; i++)
                shifts[i] = Math.round((firstColumn + i - centerX) * slope);
        }
        var candidates = new ArrayList<List<Float>>();
        for (int side = 0; side < 2; side++) {
            int left = side == 0 ? headLeft - reach : headRight + 1,
                    right = side == 0 ? headLeft - 1 : headRight + reach;
            if (left < 0 || right >= width) return Float.NaN;
            int first = Math.max(flank + margin, Math.round(expected) - range),
                    last = Math.min(height - 1 - flank - margin, Math.round(expected) + range);
            int peak = 0;
            int[] strengths = new int[Math.max(0, last - first + 1)];
            for (int y = first; y <= last; y++) {
                int support = 0;
                for (int x = left; x <= right; x++) {
                    int row = y + (shifts == null ? 0 : shifts[x - firstColumn]);
                    int ink = gray[row * width + x] & 255;
                    if (ink < threshold
                            && (gray[(row - flank) * width + x] & 255) > ink + 20
                            && (gray[(row + flank) * width + x] & 255) > ink + 20) support++;
                }
                strengths[y - first] = support;
                peak = Math.max(peak, support);
            }
            if (peak < Math.max(1, Math.round(gap * .12f))) return Float.NaN;
            var centers = new ArrayList<Float>();
            for (int y = first; y <= last; y++) {
                int support = strengths[y - first];
                if (support < Math.max(1, Math.round(gap * .12f))
                        || y > first && support < strengths[y - first - 1]
                        || y < last && support < strengths[y - first + 1]) continue;
                double weighted = 0, weight = 0;
                for (int yy = first; yy <= last; yy++)
                    if (Math.abs(yy - y) <= gap * .15f && strengths[yy - first] >= support * .65f) {
                        weighted += yy * strengths[yy - first];
                        weight += strengths[yy - first];
                    }
                if (weight > 0) centers.add((float) (weighted / weight));
            }
            if (centers.isEmpty()) return Float.NaN;
            candidates.add(centers);
        }
        // A returning curve can be stronger than the ledger on one flank.
        // Select matching local peaks on both sides, preserving the phase limit.
        float center = Float.NaN, best = Float.POSITIVE_INFINITY;
        for (float left : candidates.get(0))
            for (float right : candidates.get(1)) {
                if (Math.abs(left - right) > gap * .1f) continue;
                float mean = (left + right) * .5f, distance = Math.abs(mean - expected);
                if (distance < best) {
                    best = distance;
                    center = mean;
                }
            }
        if (!Float.isFinite(center)) return Float.NaN;
        // A ledger ends near its head; an extended beam cannot establish this reference.
        if (bounded)
            for (int x : new int[] {headLeft - Math.round(gap), headRight + Math.round(gap)}) {
                int continued = 0;
                for (int xx = Math.max(0, x - 2); xx <= Math.min(width - 1, x + 2); xx++) {
                    boolean ink = false;
                    for (int y = Math.max(flank + margin, Math.round(center) - 1);
                            y <= Math.min(height - 1 - flank - margin, Math.round(center) + 1);
                            y++) {
                        int row = y + (shifts == null ? 0 : shifts[xx - firstColumn]);
                        int value = gray[row * width + xx] & 255;
                        if (value < threshold
                                && (gray[(row - flank) * width + xx] & 255) > value + 20
                                && (gray[(row + flank) * width + xx] & 255) > value + 20) ink = true;
                    }
                    if (ink) continued++;
                }
                if (continued < 2) continue;
                if (!checkSeparation || x < 0 || x >= width) return Float.NaN;
                // The outer sample can land on an accidental. Require a clean band
                // before it, in addition to the independent wing and curve checks.
                int side = x < headLeft ? -1 : 1;
                int edge = side < 0 ? headLeft : headRight;
                int clear = 0, required = Math.max(2, Math.round(.22f * gap));
                for (int xx = edge + side * reach; xx != x; xx += side) {
                    int y = Math.round(center) + (shifts == null ? 0 : shifts[xx - firstColumn]);
                    int darkest = 255;
                    for (int row = y - flank; row <= y + flank; row++)
                        darkest = Math.min(darkest, gray[row * width + xx] & 255);
                    clear = darkest >= 160 ? clear + 1 : 0;
                    if (clear >= required) break;
                }
                if (clear < required) return Float.NaN;
            }
        return center;
    }

    /**
     * Near a line/space boundary, measure a compact filled head in the printed image. Thin
     * staff/stem ink is removed before centering; three thresholds must agree.
     */
    /** A compressed ledger chain and a full printed double beam can carry an interior head. */
    static int compressedLedgerQuartetStep(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component head,
            Staff physical, Staff owner, List<Staff> staffs, List<Component> heads,
            List<MeasureRegion> measures) {
        if (raw == null || physical.count != 1 || owner.count != 1
                || Math.abs(physical.pitchBottom - owner.pitchBottom) > physical.pitchGap
                || head.centerY() >= physical.top - 2 * physical.pitchGap) return 0;
        float[] local = localStaffPitch(labels, gray, width, height, owner, head);
        float gap = local[1];
        float bottom = AccidentalPitchCenters.printedLedgerBottom(gray, width, height, head, local[0], gap);
        int nominal = PrintedPitchSteps.printedPitchStep(gray, width, height, head, bottom, gap);
        int recovered = compressedUpperLedgerPitch(gray, raw, width, height, head, local[0], gap, nominal);
        if (recovered == nominal
                || LedgerHeadRecovery.competingPrintedCore(labels, gray, width, height, head, physical, staffs)) return 0;
        int measure = containingMeasureForStaff(
                measures, head.centerX() / width, head.centerY() / height, owner, height);
        if (measure < 0) return 0;
        var bar = measures.get(measure);
        var neighbors = new ArrayList<Component>();
        for (var peer : heads) {
            if (Math.abs(peer.centerX() - head.centerX()) > 9 * gap
                    || Math.abs(peer.centerY() - head.centerY()) > 1.65f * gap
                    || peer.centerX() < bar.left() * width || peer.centerX() > bar.right() * width
                    || !FilledSparseBeamHead.completeInterior(gray, width, height, peer.centerX(), peer.centerY(), gap)
                    || !FilledSparseBeamHead.completeInterior(raw, width, height, peer.centerX(), peer.centerY(), gap)
                    || StaffHeadAssignment.staffForHead(labels, gray, width, height, staffs, peer) != owner) continue;
            neighbors.add(peer);
        }
        neighbors.sort(java.util.Comparator.comparingDouble(Component::centerX));
        int index = neighbors.indexOf(head);
        if (index < 1 || index + 1 >= neighbors.size()) return 0;
        var normalTrack = WrappedMeasureBoundaries.verifiedTripletStaff(gray, width, height, bar);
        var printTrack = WrappedMeasureBoundaries.verifiedTripletStaff(raw, width, height, bar);
        if (normalTrack == null || printTrack == null) return 0;
        for (int first = Math.max(0, index - 2);
                first <= Math.min(index - 1, neighbors.size() - 4); first++) {
            var quartet = neighbors.subList(first, first + 4);
            if (compressedLedgerQuartetRails(gray, width, height, normalTrack, quartet, gap)
                    && compressedLedgerQuartetRails(raw, width, height, printTrack, quartet, gap))
                return recovered;
        }
        return 0;
    }

    private static boolean compressedLedgerQuartetRails(
            byte[] plane, int width, int height, StaffPitchTrack track,
            List<Component> quartet, float gap) {
        return compressedLedgerQuartetRails(plane, width, height, track, quartet, gap, 1.65f);
    }

    private static boolean compressedLedgerQuartetRails(
            byte[] plane, int width, int height, StaffPitchTrack track,
            List<Component> quartet, float gap, float minimumSpacing) {
        var budget = new PrintedBeamShafts.Budget(80_000);
        PrintedBeamShafts.Shaft previous = null;
        float priorX = 0;
        for (var head : quartet) {
            float x = head.centerX();
            if (previous != null && (x - priorX < minimumSpacing * gap || x - priorX > 3.3f * gap))
                return false;
            float trackedGap = track.at(x)[1];
            var shaft = downShaft(plane, width, height, head, trackedGap, budget);
            if (shaft == null || budget.refused()
                    || previous != null && !WrappedEighthTriplets.trackedRailCount(
                            plane, width, height, track, previous, shaft, trackedGap, 2)) return false;
            previous = shaft;
            priorX = x;
        }
        return true;
    }

    /** Prove a filled upper-ledger head from both its ledger ladder and a complete two-rail scalar group. */
    static int closedScalarLedgerStep(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, Staff physical, Staff owner, List<Staff> staffs, List<Component> heads,
            List<MeasureRegion> measures) {
        if (raw == null || raw.length != gray.length || physical.count != 1 || owner.count != 1
                || Math.abs(physical.pitchBottom - owner.pitchBottom) > physical.pitchGap) return 0;
        float[] local = localStaffPitch(labels, gray, width, height, owner, head);
        float gap = local[1], top = local[0] - 4 * gap;
        if (gap < 12 || gap > 24 || head.centerY() > top - 1.7f * gap
                || !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap)
                || LedgerHeadRecovery.competingPrintedCore(labels, gray, width, height, head, physical, staffs)) return 0;
        var prepared = upperLedgerLadder(gray, width, height, head, top, gap).rows();
        var original = upperLedgerLadder(raw, width, height, head, top, gap).rows();
        int lines = prepared.size();
        if (lines < 2 || lines > 6 || original.size() != lines) return 0;
        for (int i = 0; i < lines; i++)
            if (Math.abs(prepared.get(i) - original.get(i)) > .14f * gap) return 0;
        float offset = ((prepared.get(lines - 1) + original.get(lines - 1)) * .5f - head.centerY()) / gap;
        int step = 8 + lines * 2;
        if (offset >= .31f && offset <= .70f) step++;
        else if (Math.abs(offset) > .20f) return 0;
        int measure = containingMeasureForStaff(measures, head.centerX() / width, head.centerY() / height, owner, height);
        if (measure < 0) return 0;
        var bar = measures.get(measure);
        var neighbors = new ArrayList<Component>();
        for (var peer : heads) {
            if (Math.abs(peer.centerX() - head.centerX()) > 10.0f * gap
                    || Math.abs(peer.centerY() - head.centerY()) > 3.0f * gap
                    || peer.centerX() < bar.left() * width || peer.centerX() > bar.right() * width
                    || !FilledSparseBeamHead.completeInterior(gray, width, height, peer.centerX(), peer.centerY(), gap)
                    || !FilledSparseBeamHead.completeInterior(raw, width, height, peer.centerX(), peer.centerY(), gap)
                    || StaffHeadAssignment.staffForHead(labels, gray, width, height, staffs, peer) != owner) continue;
            neighbors.add(peer);
        }
        neighbors.sort(Comparator.comparingDouble(Component::centerX));
        int at = neighbors.indexOf(head);
        if (at < 0 || neighbors.size() < 4) return 0;
        var cleanTrack = WrappedMeasureBoundaries.verifiedTripletStaff(gray, width, height, bar);
        var originalTrack = WrappedMeasureBoundaries.verifiedTripletStaff(raw, width, height, bar);
        if (cleanTrack == null || originalTrack == null) return 0;
        for (int i = Math.max(0, at - 3); i <= Math.min(at, neighbors.size() - 4); i++) {
            var quartet = neighbors.subList(i, i + 4);
            float direction = Math.signum(quartet.get(3).centerY() - quartet.get(0).centerY());
            if (direction == 0) continue;
            boolean scalar = true;
            for (int j = 1; j < quartet.size(); j++) {
                float delta = (quartet.get(j).centerY() - quartet.get(j - 1).centerY()) * direction;
                if (delta < .33f * gap || delta > 1.22f * gap) scalar = false;
            }
            if (!scalar) continue;
            boolean a = compressedLedgerQuartetRails(gray, width, height, cleanTrack, quartet, gap, 1.55f);
            boolean b = compressedLedgerQuartetRails(raw, width, height, originalTrack, quartet, gap, 1.55f);
            if (a && b) return step;
        }
        return 0;
    }

    /** Admit a rejected ledger head when a complete ledger ladder and its attached beams agree. */
    static int shortBeamedLedgerStep(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, Staff physical, Staff owner, List<Staff> staffs, List<Component> heads,
            List<MeasureRegion> measures) {
        if (raw == null || physical.count != 1 || owner.count != 1
                || Math.abs(physical.pitchBottom - owner.pitchBottom) > physical.pitchGap
                || head.centerY() >= physical.top - 2 * physical.pitchGap) return 0;
        float[] local = localStaffPitch(labels, gray, width, height, owner, head);
        float bottom = local[0], gap = local[1];
        float phase = (bottom - head.centerY()) * 2 / gap;
        int step = Math.round(phase);
        if (gap < 12 || gap > 24 || step < 14 || step > 22 || Math.abs(phase - step) > .40f
                || !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap)
                || LedgerHeadRecovery.competingPrintedCore(labels, gray, width, height, head, physical, staffs)) return 0;
        float top = bottom - 4 * gap;
        var first = upperLedgerLadder(gray, width, height, head, top, gap).rows();
        var second = upperLedgerLadder(raw, width, height, head, top, gap).rows();
        int needed = (step - 8) / 2;
        if (first.size() != needed || second.size() != needed) return 0;
        for (int i = 0; i < needed; i++)
            if (Math.abs(first.get(i) - second.get(i)) > .14f * gap) return 0;
        for (var ladder : List.of(first, second)) {
            float finalDistance = (ladder.get(needed - 1) - head.centerY()) / gap;
            if (step % 2 == 0 ? Math.abs(finalDistance) > .20f
                    : finalDistance < .34f || finalDistance > .70f) return 0;
        }

        int measure = containingMeasureForStaff(measures, head.centerX() / width, head.centerY() / height, owner, height);
        if (measure < 0) return 0;
        var bar = measures.get(measure);
        var neighbors = new ArrayList<Component>();
        for (var peer : heads) {
            if (peer.centerX() < bar.left() * width || peer.centerX() > bar.right() * width
                    || Math.abs(peer.centerX() - head.centerX()) > 6.6f * gap
                    || Math.abs(peer.centerY() - head.centerY()) > 2 * gap
                    || peer != head && Math.abs(peer.centerX() - head.centerX()) < 1.5f * gap
                    || !FilledSparseBeamHead.completeInterior(gray, width, height, peer.centerX(), peer.centerY(), gap)
                    || !FilledSparseBeamHead.completeInterior(raw, width, height, peer.centerX(), peer.centerY(), gap)
                    || StaffHeadAssignment.staffForHead(labels, gray, width, height, staffs, peer) != owner) continue;
            neighbors.add(peer);
        }
        neighbors.sort(java.util.Comparator.comparingDouble(Component::centerX));
        int at = neighbors.indexOf(head);
        if (at < 1 || at + 2 >= neighbors.size()) return 0;
        var window = neighbors.subList(at - 1, at + 3);
        for (int i = 1; i < window.size(); i++) {
            float dx = window.get(i).centerX() - window.get(i - 1).centerX();
            if (dx < 1.55f * gap || dx > 3.1f * gap) return 0;
        }
        // A same-lane decoy cannot inherit the source rhythm of a neighboring staff or chord.
        if (!CrossedChordRecovery.hasHeadLedgerSupport(labels, gray, width, height, window.get(0), physical, false, staffs)
                || !CrossedChordRecovery.hasHeadLedgerSupport(labels, gray, width, height, window.get(2), physical, false, staffs))
            return 0;
        int pattern = shortLedgerBeamPattern(gray, width, height, bar, window, gap);
        return pattern != 0 && pattern == shortLedgerBeamPattern(raw, width, height, bar, window, gap)
                ? step : 0;
    }

    private static int shortLedgerBeamPattern(byte[] ink, int width, int height, MeasureRegion bar,
            List<Component> window, float gap) {
        var budget = new PrintedBeamShafts.Budget(90_000);
        var shafts = new ArrayList<PrintedBeamShafts.Shaft>();
        for (var peer : window) {
            var shaft = downShaft(ink, width, height, peer, gap, budget);
            if (shaft == null || Math.abs(shaft.left() - peer.minX()) > .28f * gap || budget.refused()) return 0;
            shafts.add(shaft);
        }
        var before = shafts.get(0);
        var stem = shafts.get(1);
        var after = shafts.get(2);
        var following = shafts.get(3);
        if (!WrappedEighthTriplets.matchesBeamRails(ink, width, height, stem, after, gap, 2)) return 0;
        if (WrappedEighthTriplets.matchesBeamRails(ink, width, height, before, stem, gap, 2)) return 1;
        if (WrappedEighthTriplets.cutBetweenRecoveredGroups(ink, width, height, bar, before, stem, gap)
                && !WrappedEighthTriplets.cutBetweenRecoveredGroups(ink, width, height, bar, after, following, gap)
                && shortScalarSequence(window, gap, -1)) return 2;
        if (WrappedEighthTriplets.matchesBeamRails(ink, width, height, before, stem, gap, 1)
                && !WrappedEighthTriplets.matchesBeamRails(ink, width, height, after, following, gap, 2)
                && shortScalarSequence(window, gap, 1))
            return 3;
        return 0;
    }

    private static boolean shortScalarSequence(List<Component> window, float gap, int direction) {
        for (int i = 1; i < window.size(); i++) {
            float delta = (window.get(i).centerY() - window.get(i - 1).centerY()) * direction;
            if (delta < .34f * gap || delta > .70f * gap) return false;
        }
        return true;
    }

    /** Bind a filled high note to the locally verified staff through its printed ledger chain. */
    static boolean compressedLedgerBeamPhase(byte[] raw, int width, int height,
            float x, float y, float bottom, float gap, int step) {
        if (gap < 12 || gap > 24 || step < 13 || step > 24
                || !FilledSparseBeamHead.completeInterior(raw, width, height, x, y, gap)) return false;
        int loY = Math.round(y - .30f * gap), hiY = Math.round(y + .30f * gap);
        int cx = Math.round(x);
        float staffTop = bottom - 4 * gap;
        for (float halfWidth : new float[] {.60f, .48f}) {
            int dx = Math.round(gap * halfWidth);
            var body = new Component(1, cx - dx, cx + dx, loY, hiY, x, y);
            if (upperLedgerLadder(raw, width, height, body, staffTop, gap).step() == step)
                return true;
        }
        return false;
    }

    /** Resolve the high head of an attached dyad by counting an expanded printed ledger ladder. */
    static int expandedLedgerDyadPitch(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, float staffBottom, float gap, int step) {
        if (gray == null || raw == null || gray.length != raw.length || gap < 12 || gap > 24
                || step < 12 || step > 23) return step;
        float phase = (staffBottom - head.centerY()) * 2 / gap - (step - 1);
        if (phase < .49f || phase > .86f) return step;

        Component lower = null;
        for (Component peer : heads) {
            if (Math.abs(peer.centerX() - head.centerX()) > gap * .23f) continue;
            float span = (peer.centerY() - head.centerY()) / gap;
            if (span < 3.62f || span > 3.92f) continue;
            if (lower != null) return step;
            lower = peer;
        }
        if (lower == null || PrintedPitchSteps.printedPitchStep(gray, width, height, lower,
                        AccidentalPitchCenters.printedLedgerBottom(gray, width, height, lower, staffBottom, gap), gap) != step - 8
                || !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(gray, width, height, lower.centerX(), lower.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, lower.centerX(), lower.centerY(), gap))
            return step;

        float top = staffBottom - 4 * gap;
        var lines = upperLedgerLadder(gray, width, height, head, top, gap).rows();
        var original = upperLedgerLadder(raw, width, height, head, top, gap).rows();
        if (lines.isEmpty() || lines.size() != original.size()) return step;
        for (int i = 0; i < lines.size(); i++)
            if (Math.abs(lines.get(i) - original.get(i)) > .13f * gap) return step;

        float last = lines.get(lines.size() - 1);
        float originalLast = original.get(original.size() - 1);
        float offset = (last - head.centerY()) / gap, originalOffset = (originalLast - head.centerY()) / gap;
        if (top - last < 1.015f * lines.size() * gap || top - originalLast < 1.015f * lines.size() * gap)
            return step;
        int counted = 8 + 2 * lines.size();
        boolean space = counted + 1 == step - 1;
        if ((space ? offset < .48f || offset > .74f : Math.abs(offset) > .16f)
                || (space ? originalOffset < .48f || originalOffset > .74f : Math.abs(originalOffset) > .16f)
                || (space ? counted + 1 : counted) != step - 1) return step;
        boolean onLine = Float.isFinite(printedLedgerLine(gray, width, height, head, head.centerY(), gap, false));
        boolean originalOnLine = Float.isFinite(printedLedgerLine(raw, width, height, head, head.centerY(), gap, false));
        if (onLine == space || originalOnLine == space) return step;
        var budget = new PrintedBeamShafts.Budget(120_000);
        if (!expandedDyadShafts(gray, raw, width, height, head, lower, gap, budget)) return step;
        return step - 1;
    }

    /** A ledger cutting the upper oval can split its opening. Anchor it to the
     * lower half note, a shared downstem and all five short ledger lines. */
    static boolean hollowLedgerOctave(byte[] gray, byte[] raw, int width, int height,
            Component high, Staff physical, Staff owner, List<Component> heads) {
        float gap = physical.pitchGap;
        if (owner.count != 2 || owner.index != 0 || physical.index != 0
                || gray == raw || !sameRaster(gray, raw) || gap < 12 || gap > 26
                || Math.abs(physical.pitchBottom - high.centerY() - 9 * gap) > .52f * gap
                || high.area() < gap * gap * .55f || high.area() > gap * gap * 1.5f) return false;
        Component low = null;
        for (var peer : heads) {
            if (Math.abs(peer.centerX() - high.centerX()) > .2f * gap
                    || Math.abs(peer.centerY() - high.centerY() - 3.5f * gap) > gap * .24f) continue;
            if (low != null) return false;
            low = peer;
        }
        if (low == null) return false;
        for (byte[] ink : new byte[][] {gray, raw}) {
            if (!WholeHeadPocketEvidence.ledgerOctaveInk(
                    ink, width, height, high.centerX(), high.centerY(), low.centerY(), gap)) return false;
            int[] a = attachedRawStem(ink, width, height, high, gap);
            int[] b = attachedRawStem(ink, width, height, low, gap);
            if (a == null || b == null || a[2] != 1 || b[2] != 1
                    || Math.abs(a[0] - b[0]) > .2f * gap || Math.abs(a[1] - b[1]) > .3f * gap
                    || a[1] - low.centerY() < gap * 2.4f || a[1] - low.centerY() > gap * 5) return false;
        }
        return true;
    }

    /** Lettering beneath a tie may resemble a flag but leaves the shaft detached. */
    static boolean detachedBassHalf(byte[] gray, byte[] raw, int width, int height,
            Component head, float gap) {
        if (gray == raw || !sameRaster(gray, raw) || gap < 12 || gap > 28) return false;
        for (byte[] ink : new byte[][] {gray, raw}) {
            if (!WholeHeadPocketEvidence.slantedHalf(ink, width, height,
                    head.minX(), head.minY(), head.maxX(), head.maxY(), gap)) return false;
            int[] stem = attachedRawStem(ink, width, height, head, gap);
            if (stem == null || stem[2] != 1 || stem[1] - head.centerY() < gap * 2.5f
                    || stem[1] - head.centerY() > gap * 4.6f
                    || !clearDownstemFlank(ink, width, height, stem[0], stem[1], gap)) return false;
        }
        return true;
    }

    static boolean clearDownstemFlank(byte[] ink, int width, int height, int x, int end, float gap) {
        int top = end - Math.round(gap * 2);
        int right = x + Math.round(gap * .27f);
        if (x < 0 || right >= width || top < 0 || end >= height) return false;
        int clear = 0;
        for (int col = x + 1; col <= right; col++) {
            int y = top;
            while (y <= end && (ink[y * width + col] & 255) >= 170) y++;
            clear = y > end ? clear + 1 : 0;
            if (clear >= 2) return true;
        }
        return false;
    }

    /** A filled high octave can share most of its visible ledger ladder with its lower head. */
    static int filledLedgerLineOctave(byte[] gray, byte[] raw, int width, int height,
            Component head, Staff physical, Staff owner, List<Component> heads) {
        if (BassLedgerEvidence.alignedLedgerOctave(head, owner, heads, gray, raw, width, height, -4))
            return -4;
        float gap = physical.pitchGap;
        float position = (physical.pitchBottom - head.centerY()) * 2 / gap;
        if (raw == null || gray.length != raw.length || owner.count != 1 || gap < 12 || gap > 24
                || position < 17.2f || position > 20.8f
                || Math.abs(physical.pitchBottom - owner.pitchBottom) > gap) return 0;
        Component lower = null;
        for (Component peer : heads) {
            if (Math.abs(peer.centerX() - head.centerX()) > gap * .22f) continue;
            float span = (peer.centerY() - head.centerY()) / gap;
            if (span < 3.40f || span > 3.74f) continue;
            if (lower != null) return 0;
            lower = peer;
        }
        if (lower == null || !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(gray, width, height, lower.centerX(), lower.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, lower.centerX(), lower.centerY(), gap)) return 0;
        float top = physical.pitchBottom - 4 * gap;
        var rows = upperLedgerLadder(gray, width, height, head, top, gap).rows();
        var original = upperLedgerLadder(raw, width, height, head, top, gap).rows();
        if (rows.size() < 5 || rows.size() > 6 || rows.size() != original.size()) return 0;
        for (int i = 0; i < rows.size(); i++)
            if (Math.abs(rows.get(i) - original.get(i)) > gap * .13f) return 0;
        int step = 8 + 2 * rows.size();
        if (Math.abs(rows.get(rows.size() - 1) - head.centerY()) > gap * .16f
                || Math.abs(original.get(original.size() - 1) - head.centerY()) > gap * .16f
                || Math.abs(step - position) > .72f
                || PrintedPitchSteps.printedPitchStep(gray, width, height, lower,
                        AccidentalPitchCenters.printedLedgerBottom(gray, width, height, lower, physical.pitchBottom, gap), gap) != step - 7)
            return 0;
        var budget = new PrintedBeamShafts.Budget(120_000);
        return expandedDyadShafts(gray, raw, width, height, head, lower, gap, budget) ? step : 0;
    }

    private static boolean expandedDyadShafts(byte[] gray, byte[] raw, int width, int height,
            Component head, Component lower, float gap, PrintedBeamShafts.Budget budget) {
        var upper = downShaft(gray, width, height, head, gap, budget);
        var originalUpper = downShaft(raw, width, height, head, gap, budget);
        var below = downShaft(gray, width, height, lower, gap, budget);
        var originalBelow = downShaft(raw, width, height, lower, gap, budget);
        return upper != null && originalUpper != null && below != null && originalBelow != null
                && !budget.refused() && UpperLedgerEvidence.sameOctaveDownshaft(upper, originalUpper)
                && UpperLedgerEvidence.sameOctaveDownshaft(upper, below) && UpperLedgerEvidence.sameOctaveDownshaft(originalUpper, originalBelow);
    }

    /** Two short ledgers and the actual staff boundary prove the filled space above them. */
    /** Two printed ledgers below the oval can outweigh a compressed bass pitch frame. */
    static boolean literalTwoLedgerBassSpace(byte[] gray, byte[] raw, int width, int height,
            Component head, float bottom, float gap) {
        if (!sameRaster(gray, raw) || gray == raw || gap < 12 || gap > 24
                || head.maxX() - head.minX() + 1 > 1.5f * gap || head.maxY() - head.minY() + 1 > 1.3f * gap)
            return false;
        var prepared = literalTwoLedgerBassRows(gray, width, height, head, bottom, gap);
        if (prepared == null) return false;
        var original = literalTwoLedgerBassRows(raw, width, height, head, bottom, gap);
        if (original == null) return false;
        for (int i = 0; i < prepared.length; i++)
            if (Math.abs(prepared[i] - original[i]) > .14f * gap) return false;

        var a = attachedRawStem(gray, width, height, head, gap);
        var b = attachedRawStem(raw, width, height, head, gap);
        return a != null && b != null && a[2] == 1 && b[2] == 1
                && Math.abs(a[0] - b[0]) <= .17f * gap && Math.abs(b[0] - head.minX()) <= .25f * gap
                && Math.min(a[1], b[1]) >= prepared[0] + 1.25f * gap;
    }

    private static float[] literalTwoLedgerBassRows(byte[] ink, int width, int height,
            Component head, float bottom, float gap) {
        if (!printedFilledOval(ink, width, head, gap)) return null;
        float expected = bottom - 4 * gap;
        float top = printedLedgerLine(ink, width, height, head, expected, gap, false);
        float next = printedLedgerLine(ink, width, height, head, expected + gap, gap, false);
        float staffGap = next - top;
        if (!Float.isFinite(staffGap) || staffGap < .90f * gap || staffGap > 1.16f * gap
                || shortLedgerRule(ink, width, Math.round(top), head, gap)
                || shortLedgerRule(ink, width, Math.round(next), head, gap)) return null;
        float inner = ledgerLineWithSingleWing(ink, width, height, head, top - staffGap, gap);
        float near = ledgerLineWithSingleWing(ink, width, height, head, top - 2 * staffGap, gap);
        float spacing = inner - near, space = near - head.centerY();
        if (!Float.isFinite(spacing) || top - inner < .87f * staffGap || top - inner > 1.22f * staffGap
                || spacing < .86f * staffGap || spacing > 1.17f * staffGap
                || space < .48f * staffGap || space > .82f * staffGap
                || Float.isFinite(ledgerLineWithSingleWing(ink, width, height, head, head.centerY(), gap))
                || Float.isFinite(ledgerLineWithSingleWing(ink, width, height, head, near - spacing, gap))) return null;
        return new float[] {top, next, inner, near};
    }

    static boolean expandedUpperBassLedgerSpace(byte[] gray, byte[] raw, int width, int height,
            Component head, float staffBottom, float gap) {
        if (!sameRaster(gray, raw) || gap < 12 || gap > 24
                || head.maxX() - head.minX() + 1 > 1.5f * gap
                || head.maxY() - head.minY() + 1 > 1.3f * gap) return false;
        var prepared = expandedUpperBassLedgerSpaceRows(gray, width, height, head, staffBottom, gap);
        if (prepared == null) return false;
        var original = expandedUpperBassLedgerSpaceRows(raw, width, height, head, staffBottom, gap);
        if (original == null) return false;
        for (int i = 0; i < prepared.length; i++)
            if (Math.abs(prepared[i] - original[i]) > .12f * gap) return false;
        return true;
    }

    private static float[] expandedUpperBassLedgerSpaceRows(byte[] ink, int width, int height,
            Component head, float bottom, float gap) {
        if (!printedFilledOval(ink, width, head, gap)) return null;
        float expectedTop = bottom - 4 * gap;
        float top = printedLedgerLine(ink, width, height, head, expectedTop, gap, false);
        float next = printedLedgerLine(ink, width, height, head, expectedTop + gap, gap, false);
        if (!Float.isFinite(top) || !Float.isFinite(next)
                || shortLedgerRule(ink, width, Math.round(top), head, gap)
                || shortLedgerRule(ink, width, Math.round(next), head, gap)) return null;
        float staffGap = next - top;
        if (staffGap < .90f * gap || staffGap > 1.12f * gap) return null;
        var rows = upperLedgerLadder(ink, width, height, head, top, gap).rows();
        if (rows.size() != 2) return null;
        float inner = rows.get(0), near = rows.get(1);
        float step = inner - near, offset = near - head.centerY();
        if (top - inner < .91f * staffGap || top - inner > 1.14f * staffGap
                || step < 1.03f * staffGap || step > 1.16f * staffGap
                || near < head.maxY() || offset < .67f * staffGap || offset > .79f * staffGap
                || !shortLedgerRule(ink, width, Math.round(inner), head, gap)
                || !shortLedgerRule(ink, width, Math.round(near), head, gap)
                || Float.isFinite(ledgerLineWithSingleWing(ink, width, height, head, head.centerY(), gap))
                || Float.isFinite(ledgerLineWithSingleWing(ink, width, height, head, near - step, gap))) return null;
        return new float[] {top, next, inner, near};
    }

    /** Some engraved bass staves spread the ledgers farther apart than the staff rules. */
    static boolean expandedSecondUpperLedger(byte[] gray, byte[] raw, int width, int height,
            Component head, float staffBottom, float gap) {
        if (gray == null || raw == null || raw.length != gray.length || gap < 12 || gap > 24
                || head.maxX() - head.minX() + 1 > gap * 1.75f
                || head.maxY() - head.minY() + 1 > gap * 1.45f) return false;
        float[] effective = expandedSecondUpperLedgerRows(gray, width, height, head, staffBottom, gap);
        if (effective == null) return false;
        float[] printed = expandedSecondUpperLedgerRows(raw, width, height, head, staffBottom, gap);
        if (printed == null) return false;
        for (int i = 0; i < effective.length; i++)
            if (Math.abs(effective[i] - printed[i]) > gap * .13f) return false;
        return true;
    }

    private static float[] expandedSecondUpperLedgerRows(byte[] gray, int width, int height,
            Component head, float staffBottom, float gap) {
        if (!FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap))
            return null;
        float centered = printedLedgerLine(gray, width, height, head, head.centerY(), gap, false);
        if (!Float.isFinite(centered) || Math.abs(centered - head.centerY()) > gap * .15f
                || !shortLedgerRule(gray, width, Math.round(centered), head, gap)) return null;
        float inner = printedLedgerLine(gray, width, height, head, centered + 1.13f * gap, gap, false);
        if (!Float.isFinite(inner) || inner < head.maxY() + gap * .12f
                || !shortLedgerRule(gray, width, Math.round(inner), head, gap)) return null;
        float top = printedLedgerLine(gray, width, height, head, staffBottom - 4 * gap, gap, false);
        if (!Float.isFinite(top) || top <= inner
                || shortLedgerRule(gray, width, Math.round(top), head, gap)) return null;
        float next = printedLedgerLine(gray, width, height, head, top + gap, gap, false);
        if (!Float.isFinite(next)
                || shortLedgerRule(gray, width, Math.round(next), head, gap)) return null;
        float staffGap = next - top;
        if (staffGap < .85f * gap || staffGap > 1.14f * gap) return null;
        float firstSpacing = top - inner, secondSpacing = inner - centered;
        float smaller = Math.min(firstSpacing, secondSpacing);
        float larger = Math.max(firstSpacing, secondSpacing);
        // Engraving can enlarge just one interval while leaving the other at the staff spacing.
        boolean expanded = smaller >= 1.04f * staffGap
                || (smaller >= .98f * staffGap && larger >= 1.13f * staffGap
                    && firstSpacing + secondSpacing >= 2.13f * staffGap);
        return expanded && larger <= 1.36f * staffGap
                ? new float[] {centered, inner, top, next} : null;
    }

    /** Count printed ledgers from the staff when their spacing compresses above the system. */
    private static int compressedUpperLedgerPitch(byte[] gray, byte[] raw, int width, int height,
            Component head, float staffBottom, float gap, int step) {
        return compressedUpperLedgerPitch(gray, raw, width, height, head, staffBottom, gap, step, false);
    }

    static int compressedUpperLedgerPitch(byte[] gray, byte[] raw, int width, int height,
            Component head, float staffBottom, float gap, int step, boolean repairExpandedSpace) {
        if (raw == null || gray == null || raw.length != gray.length || gap < 12 || gap > 24
                || step < 12 || step > 23) return step;
        boolean filled = FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                && FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap);
        if (!filled && step % 2 == 0) return step;
        float top=staffBottom-4*gap;
        var normalized=upperLedgerLadder(gray,width,height,head,top,gap);
        var original=upperLedgerLadder(raw,width,height,head,top,gap);
        if (repairExpandedSpace && filled && step >= 14 && step % 2 == 0
                && (provesExpandedUpperLedgerSpace(normalized.rows(), original.rows(), head, gap, step)
                    || step == 14 && normalized.step() == step && original.step() == step
                        && detachedOuterLedgerWings(gray, width, height, head, gap, normalized.rows())
                        && detachedOuterLedgerWings(raw, width, height, head, gap, original.rows())
                        && provesExpandedUpperLedgerSpace(normalized.rows().subList(0, 2),
                                original.rows().subList(0, 2), head, gap, step)
                    || stemCrossedUpperSpace(gray, raw, width, height, head, staffBottom, gap, step)))
            return step - 1;
        if(normalized.step()!=step+1 || original.step()!=normalized.step()
                || original.rows().size()!=normalized.rows().size()) return step;
        for(int i=0;i<original.rows().size();i++) {
            if(Math.abs(original.rows().get(i)-normalized.rows().get(i))>.15f*gap) return step;
        }
        if (filled && (step & 1) != 0 && normalized.rows().size() >= 3
                && Math.abs((staffBottom - head.centerY()) * 2 / gap - step) <= .25f
                && (detachedFilledLedgerFlanks(gray, width, height, head, gap, normalized.rows())
                    & detachedFilledLedgerFlanks(raw, width, height, head, gap, original.rows())) != 0)
            return step;
        if (!filled) {
            if (normalized.rows().size() < 3
                    || !HollowHeadEvidence.hasOpenCenter(null, gray, width, height, head, gap)
                    || !HollowHeadEvidence.hasOpenCenter(null, raw, width, height, head, gap)) return step;
            if (disconnectedHollowLedgerWing(gray, width, height, head, gap, normalized.rows())
                    && disconnectedHollowLedgerWing(raw, width, height, head, gap, original.rows())) return step;
            var shaft = attachedRawStem(gray, width, height, head, gap, 2, 170);
            var printedShaft = attachedRawStem(raw, width, height, head, gap, 2, 170);
            if (shaft == null || shaft[2] != 1 || !UpperLedgerEvidence.sameDownwardLedgerShaft(shaft, printedShaft)) return step;
        }
        return normalized.step();
    }

    /** An isolated neighboring mark cannot extend a true ledger ladder across a spaced head. */
    private static int detachedFilledLedgerFlanks(byte[] ink, int width, int height,
            Component head, float gap, List<Float> rows) {
        int count = rows.size();
        float inner = rows.get(count - 2), outer = rows.get(count - 1);
        float offset = (inner - head.centerY()) / gap;
        if (offset < .46f || offset > .69f || Math.abs(rows.get(count - 3) - inner - gap) > .13f * gap)
            return 0;
        int center = Math.round(outer), margin = Math.round(.19f * gap);
        int reach = Math.round(.55f * gap), inset = Math.round(.19f * gap);
        if (center - margin < 0 || center + margin >= height
                || head.minX() - reach < 0 || head.maxX() + reach >= width) return 0;
        int detached = 0;
        for (int side : new int[] {-1, 1}) {
            int edge = side < 0 ? head.minX() : head.maxX();
            int support = 0;
            for (int y = center - margin; y <= center + margin; y++) {
                int row = y * width;
                for (int inward = 0; inward <= inset; inward++) {
                    int at = edge - side * inward;
                    if ((ink[row + at - side * inset] & 255) < 155
                            && separatedLedgerFlank(ink, row, at, side, reach)) {
                        support++;
                        break;
                    }
                }
            }
            if (support >= 3) detached |= side < 0 ? 1 : 2;
        }
        return detached;
    }

    /** A sign next to a hollow oval can serve as a bilateral stripe without touching the oval. */
    private static boolean disconnectedHollowLedgerWing(
            byte[] ink, int width, int height, Component head, float gap, List<Float> lines) {
        int count = lines.size();
        float last = lines.get(count - 1), inner = lines.get(count - 2), deeper = lines.get(count - 3);
        float offset = inner - head.centerY();
        if (offset < .46f * gap || offset > .67f * gap
                || Math.abs(deeper - inner - gap) > .12f * gap) return false;
        int center = Math.round(head.centerX()), half = Math.round(.44f * gap);
        int radius = Math.round(.11f * gap);
        int gapWidth = Math.round(.18f * gap), reach = Math.round(.55f * gap);
        if (head.minX() - reach < 0 || center + half >= width
                || last - radius < 0 || deeper + radius >= height) return false;
        for (float ruled : new float[] {inner, deeper}) {
            boolean continuous = false;
            for (int y = Math.round(ruled) - radius; y <= Math.round(ruled) + radius && !continuous; y++) {
                int dark = 0;
                for (int x = center - half; x <= center + half; x++)
                    if ((ink[y * width + x] & 255) < 155) dark++;
                continuous = dark >= 2 * half;
            }
            if (!continuous) return false;
        }
        for (int y = Math.round(last) - radius; y <= Math.round(last) + radius; y++) {
            int left = 0;
            for (int x = head.minX() - reach; x < head.minX() - gapWidth; x++)
                if ((ink[y * width + x] & 255) < 155) left++;
            if (left < gapWidth) return false;
            for (int x = head.minX() - gapWidth; x < head.minX(); x++)
                if ((ink[y * width + x] & 255) <= 190) return false;
        }
        return true;
    }

    /** A flat and a detached dot can masquerade as the two flanks of a ledger. */
    private static boolean detachedOuterLedgerWings(byte[] ink, int width, int height,
            Component head, float gap, List<Float> rows) {
        if (rows.size() != 3) return false;
        int near = Math.round(rows.get(1)), inner = Math.round(rows.get(0));
        int outer = Math.round(rows.get(2));
        int x = Math.round(head.centerX()), span = Math.round(.69f * gap);
        int reach = Math.round(.62f * gap);
        int margin = Math.round(.12f * gap);
        if (head.minX() < reach || head.maxX() + reach >= width || x < span || x + span >= width
                || outer - margin < 0 || inner >= height || near >= height) return false;
        for (int y : new int[] {near, inner}) {
            int inkCount = 0;
            for (int col = x - span; col <= x + span; col++)
                if ((ink[y * width + col] & 255) < 165) inkCount++;
            if (inkCount < (2 * span + 1) * .90f) return false;
        }
        int separated = 0;
        for (int y = outer - margin; y <= outer + margin; y++) {
            int row = y * width;
            if (separatedLedgerFlank(ink, row, head.minX(), -1, reach)
                    && separatedLedgerFlank(ink, row, head.maxX(), 1, reach)) separated++;
        }
        return separated >= 3;
    }

    private static boolean separatedLedgerFlank(byte[] ink, int row, int edge, int side, int reach) {
        int paper = 0, distalInk = 0;
        for (int i = 1; i <= reach; i++) {
            int value = ink[row + edge + i * side] & 255;
            if (value > 200 && distalInk == 0) paper++;
            if (value < 165) {
                if (paper < 2) return false;
                distalInk++;
            }
        }
        return distalInk >= 2;
    }

    private static boolean stemCrossedUpperSpace(byte[] gray, byte[] raw, int width, int height,
            Component head, float staffBottom, float gap, int step) {
        if (step < 16 || step % 2 != 0) return false;
        float phase = step - (staffBottom - head.centerY()) * 2 / gap;
        if (phase < .24f || phase > .53f) return false;
        var shaft = attachedRawStem(gray, width, height, head, gap, 2, 170);
        var original = attachedRawStem(raw, width, height, head, gap, 2, 170);
        if (shaft == null || shaft[2] != 1 || !UpperLedgerEvidence.sameDownwardLedgerShaft(shaft, original)
                || Math.abs(shaft[0] - head.minX()) > .25f * gap
                || Math.abs(shaft[1] - (staffBottom - 2 * gap)) > .55f * gap) return false;
        float a = stemCrossedUpperSpaceIn(gray, width, height, head, staffBottom, gap, step, shaft[0]);
        float b = stemCrossedUpperSpaceIn(raw, width, height, head, staffBottom, gap, step, original[0]);
        return Float.isFinite(a) && Float.isFinite(b) && Math.abs(a - b) <= .12f * gap;
    }

    private static float stemCrossedUpperSpaceIn(byte[] ink, int width, int height, Component head,
            float staffBottom, float gap, int step, int shaft) {
        float near = printedLedgerLine(ink, width, height, head, head.centerY() + .57f * gap, gap, false);
        if (!Float.isFinite(near)) near = shortRuleBelowSpace(ink, width, height, head, gap);
        float top = printedLedgerLine(ink, width, height, head, staffBottom - 4 * gap, gap, false);
        if (!Float.isFinite(near) || !Float.isFinite(top)
                || near - head.centerY() < .40f * gap || near - head.centerY() > .69f * gap
                || !shortLedgerRule(ink, width, Math.round(near), head, gap)
                || shortLedgerRule(ink, width, Math.round(top), head, gap)) return Float.NaN;
        int count = (step - 10) / 2;
        float stride = (top - near) / count;
        if (stride < .98f * gap || stride > 1.15f * gap
                || Float.isFinite(printedLedgerLine(ink, width, height, head, head.centerY(), gap, true))
                || Float.isFinite(printedLedgerLine(ink, width, height, head, near - stride, gap, true))
                || UpperLedgerEvidence.finiteStemsideLedger(ink, width, height, head.centerX(), shaft, near - stride, gap))
            return Float.NaN;
        for (int offset : new int[] {1, 2, count - 1}) {
            float expected = near + offset * stride;
            if (UpperLedgerEvidence.finiteStemsideLedger(ink, width, height, head.centerX(), shaft, expected, gap)) continue;
            float row = printedLedgerLine(ink, width, height, head, expected, gap, false);
            if (!Float.isFinite(row) || Math.abs(row - expected) > .16f * gap
                    || !shortLedgerRule(ink, width, Math.round(row), head, gap)) return Float.NaN;
        }
        return near;
    }

    private static float shortRuleBelowSpace(byte[] ink, int width, int height, Component head, float gap) {
        int x = Math.round(head.centerX()), span = Math.round(.79f * gap);
        int first = Math.round(head.centerY() + .40f * gap), last = Math.round(head.centerY() + .74f * gap);
        if (x - span < 0 || x + span >= width || first < 1 || last >= height - 1) return Float.NaN;
        int start = -1, stop = -1;
        for (int y = first; y <= last; y++) {
            int dark = 0;
            for (int col = x - span; col <= x + span; col++) if ((ink[y * width + col] & 255) < 155) dark++;
            if (dark < .90f * (2 * span + 1)) continue;
            if (stop >= 0 && y != stop + 1) return Float.NaN;
            if (start < 0) start = y;
            stop = y;
        }
        return start >= 0 && stop - start + 1 <= .34f * gap ? (start + stop) * .5f : Float.NaN;
    }

    /** Count inward from the staff when the crest is above the last complete ruled ledger. */
    private static boolean provesExpandedUpperLedgerSpace(
            List<Float> normalized, List<Float> original, Component head, float gap, int nominal) {
        int innerLines = (nominal - 10) / 2;
        if (normalized.size() != innerLines || original.size() != innerLines) return false;
        for (int i = 0; i < innerLines; i++)
            if (Math.abs(normalized.get(i) - original.get(i)) > .12f * gap) return false;
        for (var lines : List.of(normalized, original)) {
            float near = lines.get(innerLines - 1);
            float spacing = lines.get(innerLines - 2) - near;
            float offset = near - head.centerY();
            if (offset < .46f * gap || offset > .68f * gap
                    || spacing < .89f * gap || spacing > 1.13f * gap
                    || near < head.maxY() - .07f * gap) return false;
        }
        return true;
    }

    static UpperLedgerLadder upperLedgerLadder(byte[] plane,int width,int height,
            Component head,float staffTop,float gap) {
        var rows=new ArrayList<Float>();
        float prior=staffTop;
        for(int i=0;i<8;i++) {
            float estimate=prior-.9f*gap;
            if(estimate<head.centerY()-.4f*gap) break;
            float line=printedLedgerLine(plane,width,height,head,estimate,gap,false);
            // The semantic head envelope can include an attachment at either wing.
            // Measure the nearest exposed horizontal ink inside that fringe as well.
            for(int inset=1;!Float.isFinite(line) && inset<=Math.round(.18f*gap);inset++) {
                if(head.maxX()-head.minX()-2*inset<gap*.60f) break;
                var inner=new Component(head.area(),head.minX()+inset,head.maxX()-inset,
                        head.minY(),head.maxY(),head.centerX(),head.centerY());
                line=printedLedgerLine(plane,width,height,inner,estimate,gap,false);
            }
            if(!Float.isFinite(line) || prior-line<.71f*gap || prior-line>1.13f*gap
                    || line<head.centerY()-.31f*gap) break;
            rows.add(line);
            prior=line;
        }
        float offset = prior - head.centerY();
        if (rows.size() == 2) {
            float secondSpacing = rows.get(0) - rows.get(1);
            boolean compressedUpperSpace = staffTop - rows.get(0) <= .96f * gap
                    && secondSpacing <= .94f * gap
                    && offset >= .40f * gap && offset <= .53f * gap;
            return new UpperLedgerLadder(rows, compressedUpperSpace ? 13 : 0);
        }
        if(rows.size()<3 || rows.size()*gap-(staffTop-prior)<.08f*gap)
            return new UpperLedgerLadder(rows,0);
        int onLine=8+2*rows.size();
        int recovered=Math.abs(offset)<=.20f*gap?onLine
                : offset>=.29f*gap && offset<=.67f*gap?onLine+1:0;
        return new UpperLedgerLadder(rows,recovered);
    }

    /** Read a shallow bass-ledger arch when its opening beam overlaps a staff rule. */
    static int openingBassLedgerArch(byte[] gray, byte[] raw, int width, int height,
            Component head, Staff physical, Staff owner, List<Component> heads, List<MeasureRegion> measures) {
        if (Math.abs(physical.top - owner.top) > owner.gap * .35f || owner.count != 2 || owner.index != 1
                || gray == raw || !sameRaster(gray, raw)) return 0;
        float gap = owner.gap, top = owner.top;
        float depth = (top - head.centerY()) / gap;
        if (gap < 12 || gap > 25 || depth < 1.45f || depth > 2.6f) return 0;
        int measureIndex = containingMeasureForStaff(measures, head.centerX() / width,
                head.centerY() / height, owner, height);
        if (measureIndex < 0) return 0;
        float edge = measures.get(measureIndex).left() * width;
        if (head.centerX() < edge || head.centerX() > edge + gap * 5.3f) return 0;

        var group = new ArrayList<Component>(3);
        for (var peer : heads) {
            if (peer.centerX() >= edge && peer.centerX() <= edge + gap * 5.3f
                    && top - peer.centerY() >= gap * 1.35f && top - peer.centerY() <= gap * 2.6f)
                group.add(peer);
        }
        if (group.size() != 3) return 0;
        group.sort(Comparator.comparingDouble(Component::centerX));
        var left = group.get(0);
        var middle = group.get(1);
        var right = group.get(2);
        float dx = middle.centerX() - left.centerX(), more = right.centerX() - middle.centerX();
        if (left.centerX() - edge > gap * 1.35f || dx < gap * 1.45f || dx > gap * 2.1f
                || more < gap * 1.45f || more > gap * 2.1f
                || Math.abs(left.centerY() - right.centerY()) > gap * .20f
                || Math.min(left.centerY(), right.centerY()) - middle.centerY() < gap * .38f
                || Math.max(left.centerY(), right.centerY()) - middle.centerY() > gap * .65f) return 0;
        var prepared = PrintedDirectionStaff.printedRules(gray, width, height, middle.centerX(), owner.bottom, gap);
        var original = PrintedDirectionStaff.printedRules(raw, width, height, middle.centerX(), owner.bottom, gap);
        if (prepared == null || original == null || Math.abs(prepared[0] - original[0]) > gap * .13f
                || Math.abs(prepared[1] - original[1]) > gap * .08f) return 0;
        return printedBassLedgerArch(gray, width, height, group, prepared)
                && printedBassLedgerArch(raw, width, height, group, original)
                ? (head == middle ? 12 : 11) : 0;
    }

    private static boolean printedBassLedgerArch(byte[] ink, int width, int height,
            List<Component> group, float[] frame) {
        float bottom = frame[0], gap = frame[1];
        var shafts = new PrintedBeamShafts.Shaft[3];
        for (int i = 0; i < group.size(); i++) {
            var head = group.get(i);
            if (!FilledSparseBeamHead.completeInterior(ink, width, height, head.centerX(), head.centerY(), gap))
                return false;
            float first = ledgerLineWithSingleWing(ink, width, height, head, bottom - 5 * gap, gap);
            if (!Float.isFinite(first)) return false;
            float distance = (first - head.centerY()) / gap;
            if (i == 1) {
                float second = ledgerLineWithSingleWing(ink, width, height, head, first - gap, gap);
                if (!Float.isFinite(second) || Math.abs(second - head.centerY()) > gap * .20f
                        || distance < .86f || distance > 1.31f) return false;
            } else if (distance < .44f || distance > .86f) return false;
            int[] shaft = SingleShaftChords.directionalVoiceShaft(ink, width, height, head, gap, 1);
            if (shaft == null || Math.abs(shaft[0] - head.minX()) > gap * .18f) return false;
            shafts[i] = new PrintedBeamShafts.Shaft(shaft[0], shaft[0], Math.round(head.centerY()),
                    shaft[1], 1, List.of());
        }
        var track = StaffPitchTrack.linear(width, bottom, gap, 0);
        if (!WrappedTripletRailInk.trackedRailCount(ink, width, height, track, shafts[0], shafts[1], gap, 1)
                || !WrappedTripletRailInk.trackedRailCount(ink, width, height, track,
                        shafts[1], shafts[2], gap, 1)) return false;
        int radius = Math.round(gap * .30f), min = (int) Math.ceil(gap * .37f);
        for (int i : new int[]{0, 2}) {
            var shaft = shafts[i];
            int side = i == 0 ? -1 : 1;
            int row = shaft.endY() - Math.round(gap * .16f);
            int x = shaft.left() + side * Math.round(gap * .54f);
            if (x < 0 || x >= width || row - radius < 0 || row + radius >= height
                    || WrappedTripletRailInk.thickStaffBeamEnd(ink, width, x, row, radius, min) != -1)
                return false;
        }
        return true;
    }

    /** Two short rules and the complete bare upstem admit the lower quarter of an opening bass octave. */
    static boolean openingCenteredLowerLedgerQuarter(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component low, Staff staff, List<MeasureRegion> measures, List<Component> heads) {
        if (staff.index != 1 || staff.count != 2 || raw == gray || !sameRaster(gray, raw)
                || low.centerY() - staff.bottom < staff.gap * 1.5f
                || low.centerY() - staff.bottom > staff.gap * 2.3f) return false;
        int measure = containingMeasureForStaff(measures, low.centerX() / width, low.centerY() / height, staff, height);
        if (measure < 0) return false;
        float[] local = localStaffPitch(labels, gray, width, height, staff, low);
        float bottom = local[0], gap = local[1];
        float inset = low.centerX() - measures.get(measure).left() * width;
        if (gap < 13 || gap > 26 || inset < gap * .65f || inset > gap * 2.6f
                || Math.abs((low.centerY() - bottom) / gap - 2f) > .27f
                || !printedFilledOval(gray, width, low, gap) || !printedFilledOval(raw, width, low, gap)
                || !LedgerHeadRecovery.pairedOpeningLedgerContrast(gray, raw, width, height, low, gap, bottom + gap, false)
                || !LedgerHeadRecovery.pairedOpeningLedgerContrast(gray, raw, width, height, low, gap, low.centerY(), true)) return false;

        Component high = null;
        for (var peer : heads) {
            float rise = (low.centerY() - peer.centerY()) / gap;
            if (rise < 3.24f || rise > 3.76f || Math.abs(low.centerX() - peer.centerX()) > gap * .18f) continue;
            if (high != null) return false;
            high = peer;
        }
        if (high == null || !printedFilledOval(gray, width, high, gap)
                || !printedFilledOval(raw, width, high, gap)) return false;

        int[] prepared = attachedRawStem(gray, width, height, high, gap);
        int[] original = attachedRawStem(raw, width, height, high, gap);
        if (prepared == null || original == null || prepared[2] != -1 || original[2] != -1
                || Math.abs(prepared[0] - original[0]) > gap * .12f
                || Math.abs(prepared[1] - original[1]) > gap * .18f) return false;
        int shaft = Math.round((prepared[0] + original[0]) * .5f);
        int tip = Math.round((prepared[1] + original[1]) * .5f);
        float length = high.centerY() - tip;
        int flank = Math.round(gap * .27f), first = Math.round(high.centerY() + gap * .53f);
        int last = Math.round(low.centerY() - gap * .59f);
        return shaft - flank >= 0 && shaft + flank < width && first >= 0 && last < height
                && Math.abs(shaft - low.maxX()) <= gap * .21f
                && length >= gap * 1.88f && length <= gap * 3.14f
                && BassDyadRecovery.bassShaftContrast(gray, raw, width, shaft, first, last, flank, true, .67f, gap * .48f)
                && unbranchedOpeningOctaveTip(gray, width, height, shaft, tip, bottom - 4 * gap, gap)
                && unbranchedOpeningOctaveTip(raw, width, height, shaft, tip, bottom - 4 * gap, gap);
    }

    private static boolean unbranchedOpeningOctaveTip(byte[] ink, int width, int height,
            int shaft, int tip, float staffTop, float gap) {
        int near = Math.round(gap * .26f), far = Math.round(gap * .58f);
        int top = tip - Math.round(gap * .14f);
        int bottom = Math.min(tip + Math.round(gap * .30f), Math.round(staffTop - gap * .13f));
        if (shaft - far < 0 || shaft + far >= width || top < 0 || bottom >= height || bottom - tip < 2) return false;
        for (int y = top; y <= bottom; y++)
            for (int i = near; i <= far; i++)
                if ((ink[y * width + shaft - i] & 255) < 175
                        || (ink[y * width + shaft + i] & 255) < 175) return false;
        return true;
    }

    /** An intervening lower eighth does not end an upper quarter tied across the barline. */
    static void restoreUpperQuarterTies(List<DetectedNote> printed, List<ScoreNoteEvent> notes,
            List<ScoreKeyChange> keys, byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        if (!sameRaster(gray, raw) || gray == raw) return;
        for (int i = 0; i < notes.size(); i++) {
            var b = notes.get(i);
            if (!plainUpperTieHead(b) || b.tiedFromPrevious() || b.beamCount() != 1
                    || b.positionInMeasure() > .24f || b.leadingRestBeats() > 0) continue;
            boolean intervening = false;
            for (int k = i - 1; k >= 0; k--) {
                var a = notes.get(k);
                if (a.measureIndex() < b.measureIndex() - 1) break;
                if (a.staffIndex() != 0 || a.staffCount() != 2) continue;
                if (a.measureIndex() == b.measureIndex()) {
                    if (a.positionInMeasure() < b.positionInMeasure() - .035f || a.stemDirection() >= 0) break;
                    continue;
                }
                if (a.staffStep() < b.staffStep() && a.beamCount() == 1 && a.stemDirection() <= 0
                        && !ScoreNoteTiming.grace(a) && a.augmentationDots() == 0) {
                    if (a.positionInMeasure() > .82f) intervening = true;
                    continue;
                }
                if (!intervening || !plainUpperTieHead(a) || a.beamCount() != 0
                        || a.unbeamedDurationBeats() != 1 || a.followingRestBeats() > 0
                        || a.positionInMeasure() < .52f || a.positionInMeasure() > .87f
                        || a.diatonicPitchIdentity() != b.diatonicPitchIdentity()
                        || a.writtenAccidental() != b.writtenAccidental()
                        || TieContinuationAnalysis.resolvedTieAccidental(a, keys) != TieContinuationAnalysis.resolvedTieAccidental(b, keys)) break;
                var left = printed.get(k);
                var right = printed.get(i);
                float gap = (left.staffGap() + right.staffGap()) * .5f;
                float center = (left.head().centerY() + right.head().centerY()) * .5f;
                int x1 = left.head().maxX() + 1, x2 = right.head().minX();
                if (gap >= 12 && gap <= 26 && x2 - x1 > 2.4f * gap && x2 - x1 < 7 * gap
                        && Math.abs(left.head().centerY() - right.head().centerY()) < gap * .35f
                        && TieArcEvidence.hasContinuousTieArc(labels, gray, width, height, x1, x2, center, gap,
                                null, 205, -1, true, true)
                        && TieArcEvidence.hasContinuousTieArc(labels, raw, width, height, x1, x2, center, gap,
                                null, 205, -1, true, true))
                    notes.set(i, b.withIncomingTie(a.writtenAccidental()));
                break;
            }
        }
    }

    private static boolean plainUpperTieHead(ScoreNoteEvent n) {
        return n.staffCount() == 2 && n.staffIndex() == 0 && n.stemDirection() == 1
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && !ScoreNoteTiming.grace(n)
                && !n.crossStaffBeam() && n.augmentationDots() == 0 && n.tupletDivisor() == 1;
    }

    /** A high bass natural can fall on the treble side of the staff midpoint. */
    static boolean bassNaturalOwnsQuarter(ScoreRestEvent rest, List<DetectedNote> notes,
            List<MeasureRegion> measures, byte[] gray, byte[] raw, int width, int height) {
        if (rest.staffCount() != 2 || rest.staffIndex() != 0 || rest.durationBeats() != 1
                || rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.measureIndex() < 0
                || rest.measureIndex() >= measures.size() || gray == raw || !sameRaster(gray, raw)) return false;
        var bar = measures.get(rest.measureIndex());
        float x = (bar.left() + rest.positionInMeasure() * (bar.right() - bar.left())) * width;
        float y = rest.pageY() * height;
        for (var item : notes) {
            var n = item.event();
            if (n.measureIndex() != rest.measureIndex() || n.staffIndex() != 1 || n.staffCount() != 2
                    || n.staffStep() < 9 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
            float gap = item.staffGap(), dx = item.head().centerX() - x;
            if (gap < 12 || gap > 26 || dx < gap * .8f || dx > gap * 1.35f
                    || Math.abs(item.head().centerY() - y) > gap * .28f
                    || rest.pageHeight() * height < gap * 2 || rest.pageHeight() * height > gap * 3.4f) continue;
            if (PrintedLocalAccidentalInk.provesCloseNatural(raw, gray, width, height,
                    item.head().centerX(), item.head().centerY(), gap, x - gap * .75f)) return true;
        }
        return false;
    }

    /** The round bulb of an eighth rest can masquerade as a dot on a tied upper eighth.
     * Require its rising hook and descending diagonal on both rasters, above a moving voice. */
    static List<ScoreRestEvent> restoreRaisedEighthRests(List<ScoreNoteEvent> notes,
            List<Component> heads, List<ScoreRestEvent> rests,
            byte[] gray, byte[] raw, int width, int height) {
        if (!sameRaster(gray, raw) || gray == raw || notes.size() != heads.size()) return rests;
        List<ScoreRestEvent> result = null;
        for (int i = 0; i < notes.size(); i++) {
            var upper = notes.get(i);
            if (upper.staffIndex() != 0 || upper.staffCount() != 2 || !upper.tiedFromPrevious()
                    || upper.augmentationDots() != 1 || upper.beamCount() != 1 || upper.stemDirection() != 1
                    || upper.staffStep() < 10 || upper.crossStaffBeam() || upper.tupletDivisor() != 1
                    || upper.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(upper)) continue;
            int lower = -1, last = -1;
            for (int k = Math.max(0, i - 1); k < notes.size(); k++) {
                var n = notes.get(k);
                if (n.measureIndex() > upper.measureIndex()) break;
                if (k == i || n.measureIndex() != upper.measureIndex() || n.staffIndex() != 0) continue;
                if (Math.abs(n.positionInMeasure() - upper.positionInMeasure()) < .035f) lower = k;
                else if (k > i) {
                    if (last != -1) { last = -1; break; }
                    last = k;
                }
            }
            if (lower < 0 || last < 0) continue;
            var a = notes.get(lower);
            var b = notes.get(last);
            if (a.stemDirection() != -1 || b.stemDirection() != -1 || a.staffStep() >= upper.staffStep()
                    || a.beamCount() != 1 || b.beamCount() != 1 || a.augmentationDots() != 0
                    || b.augmentationDots() != 0 || a.tupletDivisor() != 1 || b.tupletDivisor() != 1
                    || a.crossStaffBeam() || b.crossStaffBeam() || ScoreNoteTiming.grace(a)
                    || ScoreNoteTiming.grace(b) || b.positionInMeasure() < .77f) continue;
            var high = heads.get(i);
            var end = heads.get(last);
            float gap = (heads.get(lower).centerY() - high.centerY()) * 2 / (upper.staffStep() - a.staffStep());
            if (gap < 13 || gap > 25 || end.centerY() - high.centerY() < gap * 1.65f
                    || end.centerX() - high.centerX() < gap * 1.4f || end.centerX() - high.centerX() > gap * 2.7f
                    || rests.stream().anyMatch(r -> r.measureIndex() == upper.measureIndex()
                            && r.staffIndex() == 0 && r.positionInMeasure() > upper.positionInMeasure())) continue;
            int x = Math.round(end.centerX()), y = Math.round(high.centerY());
            if (!raisedRestHook(gray, width, height, x, y, gap)
                    || !raisedRestHook(raw, width, height, x, y, gap)) continue;
            if (result == null) result = new ArrayList<>(rests);
            result.add(new ScoreRestEvent(upper.measureIndex(), b.positionInMeasure(),
                    (y + gap * .32f) / height, gap * 1.58f / height, 0, 2, .5));
            notes.set(i, upper.withoutAugmentationDots());
        }
        if (result == null) return rests;
        result.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return result;
    }

    static boolean raisedRestHook(byte[] ink, int w, int h, int x, int y, float gap) {
        int radius = Math.round(gap);
        if (!(gap >= 13 && gap <= 25) || x < 2 * radius || x + 2 * radius >= w
                || y < radius || y + radius >= h) return false;
        int bulb = 0, bridge = 0, shaft = 0;
        int r = Math.round(gap * .15f);
        for (int dy = -r; dy <= r; dy++)
            for (int dx = -r; dx <= r; dx++)
                if ((ink[(y - Math.round(gap * .4f) + dy) * w + x - Math.round(gap * .26f) + dx] & 255) < 175)
                    bulb++;
        if (bulb < (2 * r + 1) * (2 * r + 1) * .6f) return false;
        for (int i = 0; i <= radius; i++) {
            int col = x + Math.round((i - gap * .25f) * .8f);
            int row = y - Math.round(gap * .10f + Math.max(0, i - radius * .45f) * .58f);
            for (int d = -r; d <= r; d++)
                if ((ink[(row + d) * w + col] & 255) < 189) { bridge++; break; }
            row = y - Math.round(gap * .46f) + i;
            col = x + Math.round(gap * .60f - i * .42f);
            for (int d = -r; d <= r; d++)
                if ((ink[row * w + col + d] & 255) < 191
                        && (ink[row * w + col + d - 2 * r] & 255) > 184
                        && (ink[row * w + col + d + 2 * r] & 255) > 184) { shaft++; break; }
        }
        return bridge >= radius * .82f && shaft >= radius * .76f;
    }

    record UpperLedgerLadder(List<Float> rows, int step) {}
}
