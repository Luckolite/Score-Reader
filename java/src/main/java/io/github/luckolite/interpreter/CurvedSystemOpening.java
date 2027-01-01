// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import io.github.luckolite.interpreter.OmrMeasurePostProcessor.StaffRun;
import io.github.luckolite.interpreter.OmrMeasurePostProcessor.SystemRun;

import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.CLEF_OR_KEY;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.NOTEHEAD;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.STEM_OR_REST;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.countLabel;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.joinedStroke;

/** Recovers a curved system opening when its independent rows have been detected with inset ends. */
final class CurvedSystemOpening {
    private CurvedSystemOpening() {}

    /** A clipped member can contribute a rail extent where the printed pair has no divider. */
    static void replaceClippedPairBoundary(List<SystemRun> systems, byte[] prepared, byte[] source,
            int width, int height) {
        if (prepared == null || source == null || prepared == source || prepared.length != source.length) return;
        for (var system : systems) {
            if (system.members.size() != 2 || system.gap < 8 || system.gap > 26) continue;
            var upper = system.firstStaff;
            var lower = system.lastStaff;
            if (upper.track() == null || lower.track() == null) continue;
            float gap = system.gap;
            int shortEnd = Math.min(upper.right(), lower.right());
            int longEnd = Math.max(upper.right(), lower.right());
            if (longEnd - shortEnd < gap * 16 || longEnd - shortEnd > gap * 64) continue;
            var cuts = system.boundaries;
            for (int index = 1; index + 2 < cuts.size(); index++) {
                int cut = cuts.get(index);
                if (Math.abs(cut - shortEnd) > gap * .65f || sharesCut(upper, lower, cut, gap)
                        || cut - cuts.get(index - 1) < gap * 7 || cuts.get(index + 1) - cut < gap * 7) continue;
                // Both staff bodies must continue past the provisional end. The
                // adjacent proved joined cuts establish this is one paired system.
                var frame = pairFrame(upper, lower, source, width, height, cut);
                if (frame == null || !openStaffSeam(frame, prepared, source, width, height, cut, gap)) continue;
                if (joinedNear(upper, lower, prepared, source, width, height, cuts.get(index - 1), gap) < 0
                        || joinedNear(upper, lower, prepared, source, width, height, cuts.get(index + 1), gap) < 0) continue;

                int replacement = findTailDivider(upper, lower, prepared, source, width, height, cuts, index, gap);
                if (replacement < 0) continue;
                var revised = new TreeSet<>(cuts);
                revised.remove(cut);
                revised.add(replacement);
                system.boundaries = List.copyOf(revised);
                break;
            }
        }
    }

    private record PairFrame(float[] upper, float[] lower) {}

    private static PairFrame pairFrame(StaffRun upper, StaffRun lower, byte[] source, int width, int height, int x) {
        var hi = nominalRailFit(upper, source, width, height, x);
        var lo = nominalRailFit(lower, source, width, height, x);
        if (hi == null || lo == null || lo[0] - 4 * lo[1] - hi[0] < 2 * Math.min(hi[1], lo[1])) return null;
        return new PairFrame(hi, lo);
    }

    private static float[] nominalRailFit(StaffRun row, byte[] source, int width, int height, int x) {
        return nominalRailFit(source, width, height, x, row.bottom(), row.gap());
    }

    private static float[] nominalRailFit(byte[] source, int width, int height, int x, float floor, float gap) {
        for (float shift : CLIPPED_RULE_OFFSETS) {
            var fit = PrintedDirectionStaff.printedRules(source, width, height, x, floor + shift * gap, gap);
            if (fit != null) return fit;
        }
        return null;
    }

    private static final float[] CLIPPED_RULE_OFFSETS = {
        0, -.5f, .5f, -1, 1, -1.5f, 1.5f, -2, 2, -2.5f, 2.5f, -3, 3, -3.5f, 3.5f, -4, 4, -4.5f, 4.5f
    };

    private static boolean openStaffSeam(PairFrame frame, byte[] prepared, byte[] source,
            int width, int height, int x, float gap) {
        return railsPassCut(frame.upper(), prepared, source, width, height, x, gap)
                && railsPassCut(frame.lower(), prepared, source, width, height, x, gap);
    }

    private static boolean railsPassCut(float[] rails, byte[] prepared, byte[] source,
            int width, int height, int x, float gap) {
        int near = Math.round(gap * .65f), far = Math.round(gap * 2.65f);
        for (float slope : CLIPPED_RAIL_SLOPES) {
            var track = StaffPitchTrack.linear(width, rails[0] - slope * (x - width * .5f), rails[1], slope);
            boolean left = railShoulder(track, prepared, source, width, height, x - far, x - near, gap, .58f, true);
            boolean right = railShoulder(track, prepared, source, width, height, x + near, x + far, gap, .58f, true)
                    || railShoulder(track, prepared, source, width, height, x + far, x + Math.round(gap * 4.6f),
                            gap, .58f, true);
            if (left && right) return !staffDivider(track, prepared, source, width, x, gap);
        }
        return false;
    }

    private static final float[] CLIPPED_RAIL_SLOPES = {0, -.05f, .05f, -.10f, .10f, -.15f, .15f};

    private static int joinedNear(StaffRun upper, StaffRun lower, byte[] prepared, byte[] source,
            int width, int height, int center, float gap) {
        var frame = pairFrame(upper, lower, source, width, height, center);
        var axis = joinedPairAxis(frame, prepared, source, width, height, center, gap);
        return axis == null ? -1 : axis.center();
    }

    /** Fit a source-backed paired divider near a candidate identified in the gutter. */
    static PairAxis registeredPairAxis(PlayingTechniqueDetector.Staff upper, PlayingTechniqueDetector.Staff lower,
            byte[] prepared, byte[] source, int width, int height, int center, float gap) {
        var hi = nominalRailFit(source, width, height, center, upper.bottom(), upper.gap());
        var lo = nominalRailFit(source, width, height, center, lower.bottom(), lower.gap());
        if (hi == null || lo == null || lo[0] - 4 * lo[1] - hi[0] < 2 * gap) return null;
        return joinedPairAxis(new PairFrame(hi, lo), prepared, source, width, height, center, gap);
    }

    record PairAxis(int from, int to, int top, int upperBottom, int lowerTop, int bottom) {
        int center() {
            return (from + to) / 2;
        }

        int xAt(int y) {
            return from + Math.round((to - from) * (y - top) / (float) (bottom - top));
        }
    }

    private static PairAxis joinedPairAxis(PairFrame frame, byte[] prepared, byte[] source,
            int width, int height, int center, float gap) {
        if (frame == null) return null;
        int top = Math.round(frame.upper()[0] - 4 * frame.upper()[1]);
        int bottom = Math.round(frame.lower()[0]);
        if (top < 0 || bottom >= height || bottom - top > 22 * gap) return null;
        int pad = Math.round(gap * .65f), lean = Math.round(gap * .8f);
        for (int a = center - pad; a <= center + pad; a++)
            for (int b = Math.max(center - pad, a - lean); b <= Math.min(center + pad, a + lean); b++)
                if (joinedStroke(prepared, source, width, a, b, top, bottom, gap, .85f))
                    return new PairAxis(a, b, top, Math.round(frame.upper()[0]),
                            Math.round(frame.lower()[0] - 4 * frame.lower()[1]), bottom);
        return null;
    }

    private static int findTailDivider(StaffRun upper, StaffRun lower, byte[] prepared, byte[] source,
            int width, int height, List<Integer> cuts, int rejected, float gap) {
        int result = -1;
        int gutter = Math.round((upper.bottom() + lower.top()) * .5f);
        int inset = Math.round(gap * 8), probe = Math.round(gap);
        if (gutter - 2 * probe < 0 || gutter + probe >= height) return -1;
        for (int index = rejected + 2; index < cuts.size(); index++) {
            int left = cuts.get(index - 1), right = cuts.get(index);
            if (right - left < gap * 25 || right - left > gap * 65) continue;
            for (int x = left + inset; x <= right - inset; x++) {
                // Only refit rails beside candidates with original gutter ink.
                if (!joinedStroke(prepared, source, width, x, x, gutter - probe, gutter + probe,
                        gap, .85f)) continue;
                int found = joinedNear(upper, lower, prepared, source, width, height, x, gap);
                if (found < 0) continue;
                if (result >= 0 && Math.abs(found - result) > gap * .85f) return -1;
                if (result < 0) result = found;
            }
        }
        return result;
    }

    /** Refit the rules around a joined shaft between two already aligned paired cuts. */
    static void recoverLocalPairDividers(List<SystemRun> systems, byte[] labels, byte[] prepared, byte[] source,
            int width, int height) {
        if (prepared == null || source == null || prepared == source || prepared.length != source.length) return;
        for (var system : systems) {
            if (system.members.size() != 2 || system.gap < 8 || system.gap > 30) continue;
            var upper = system.firstStaff;
            var lower = system.lastStaff;
            if (upper.track() == null || lower.track() == null) continue;
            var cuts = system.boundaries;
            var revised = new TreeSet<>(cuts);
            for (int i = 1; i < cuts.size(); i++) {
                int left = cuts.get(i - 1), right = cuts.get(i);
                float gap = system.gap;
                if (right - left < 32 * gap || right - left > 65 * gap
                        || !sharesCut(upper, lower, left, gap) || !sharesCut(upper, lower, right, gap)) continue;
                int cut = localPairDivider(upper, lower, prepared, source, width, height, left, right, gap);
                if (cut < 0) continue;
                if (i == 1 && cut - left <= gap * 15
                        && headerOnlyBeforeDivider(upper, labels, source, width, height, left, cut)
                        && headerOnlyBeforeDivider(lower, labels, source, width, height, left, cut)) continue;
                revised.add(cut);
            }
            if (revised.size() > cuts.size()) system.boundaries = List.copyOf(revised);
            reconcileTrackedPair(system, labels, prepared, source, width, height);
        }
    }

    /** A joined rule after two printed headers may terminate the header without closing a bar. */
    private static boolean headerOnlyBeforeDivider(StaffRun staff, byte[] labels, byte[] source,
            int width, int height, int left, int cut) {
        float gap = staff.gap();
        // Omit the opening connector and the shoulder of the candidate joined stroke.
        int first = left + Math.round(gap * 1.7f), last = cut - Math.round(gap * .85f);
        if (first < 0 || last >= width || last - first < gap * 5) return false;
        int headerColumns = 0, firstHeader = -1, lastHeader = -1, rhythmicInk = 0;
        for (int x = first; x <= last; x++) {
            var frame = staff.track().at(x);
            int top = Math.max(0, Math.round(frame[0] - 6 * frame[1]));
            int bottom = Math.min(height - 1, Math.round(frame[0] + 2 * frame[1]));
            int headerInk = 0;
            for (int y = top; y <= bottom; y++) {
                int pixel = y * width + x;
                if ((source[pixel] & 255) >= 200) continue;
                byte label = labels[pixel];
                if (label == OmrMeasurePostProcessor.CLEF_OR_KEY) headerInk++;
                if ((label == OmrMeasurePostProcessor.NOTEHEAD || label == OmrMeasurePostProcessor.STEM_OR_REST)
                        && ++rhythmicInk > gap * .5f) return false;
            }
            if (headerInk < gap * .25f) continue;
            headerColumns++;
            if (firstHeader < 0) firstHeader = x;
            lastHeader = x;
        }
        return headerColumns >= gap * 3 && lastHeader - firstHeader >= gap * 5;
    }

    /** Drops a single-staff exterior cut when both original rails share a later opening. */
    static void trimOrphanPairedOpenings(List<SystemRun> systems, byte[] labels, byte[] prepared,
            byte[] source, int width, int height) {
        if (prepared == null || source == null || prepared == source || prepared.length != source.length) return;
        for (var system : systems) {
            if (system.members.size() != 2 || system.gap < 8 || system.gap > 30
                    || system.boundaries.size() < 4) continue;
            var upper = system.firstStaff;
            var lower = system.lastStaff;
            if (upper.track() == null || lower.track() == null) continue;
            var cuts = system.boundaries;
            int far = cuts.get(0), edge = cuts.get(1);
            float gap = system.gap;
            if (edge - far < 3 * gap || edge - far > 15 * gap
                    || Math.abs(far - Math.min(upper.left(), lower.left())) > gap * .85f
                    || Math.abs(edge - Math.max(upper.left(), lower.left())) > gap * .85f) continue;
            var hi = localOpeningTrack(upper, source, width, height, edge, gap);
            var lo = localOpeningTrack(lower, source, width, height, edge, gap);
            if (hi == null || lo == null) continue;
            int actual = openingConnector(hi, lo, prepared, source, width, height,
                    Math.max(3, edge - Math.round(gap)), edge + Math.round(gap * 2), gap);
            if (actual < 0 || !noHeadBefore(labels, width, height, far, actual, gap, hi)
                    || !noHeadBefore(labels, width, height, far, actual, gap, lo)) continue;
            var revised = new ArrayList<>(cuts.subList(1, cuts.size()));
            revised.set(0, actual);
            system.boundaries = List.copyOf(revised);
            system.openingUpper = hi;
            system.openingLower = lo;
        }
    }

    private static boolean noHeadBefore(byte[] labels, int width, int height, int far, int edge,
            float gap, StaffPitchTrack track) {
        for (int x = far; x < edge - gap * .45f; x++) {
            var frame = track.at(x);
            int top = Math.max(0, Math.round(frame[0] - 6 * frame[1]));
            int bottom = Math.min(height - 1, Math.round(frame[0] + 2 * frame[1]));
            for (int y = top; y <= bottom; y++) {
                int at = y * width + x;
                byte head = OmrMeasurePostProcessor.NOTEHEAD;
                if (labels[at] != head) continue;
                if (x < edge - gap) return false;
                // A connector can have an isolated pixel classified as a head.
                // Keep a close fragment when it has another head pixel beside it.
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++)
                        if ((dx != 0 || dy != 0) && x + dx >= 0 && x + dx < width
                                && y + dy >= 0 && y + dy < height
                                && labels[at + dy * width + dx] == head) return false;
            }
        }
        return true;
    }

    private static StaffPitchTrack localOpeningTrack(StaffRun row, byte[] source, int width, int height,
            int edge, float gap) {
        // Sample past the clefs and signature, where both sets of lines are readable.
        int near = edge + Math.round(gap * 6.7f), farther = edge + Math.round(gap * 8.8f);
        if (farther >= width) return null;
        var first = localSourceRules(source, width, height, near, row.track().at(near));
        var second = localSourceRules(source, width, height, farther, row.track().at(farther));
        if (first == null || second == null || Math.abs(first[0] - second[0]) > gap * .6f
                || Math.abs(first[1] - second[1]) > gap * .15f) return null;
        return StaffPitchTrack.fromVerifiedSamples(List.of(
                new float[] {near, first[0], first[1]},
                new float[] {farther, second[0], second[1]}));
    }

    /** The row union can admit a paper edge reported by only one of the two staves. */
    static void trimOrphanPairedClosings(List<SystemRun> systems, byte[] labels, byte[] prepared,
            byte[] source, int width, int height) {
        if (prepared == null || source == null || prepared == source || prepared.length != source.length) return;
        for (var system : systems) {
            if (system.members.size() != 2 || system.gap < 8 || system.gap > 30
                    || system.boundaries.size() < 4) continue;
            var upper = system.firstStaff;
            var lower = system.lastStaff;
            if (upper.track() == null || lower.track() == null) continue;
            var cuts = system.boundaries;
            int last = cuts.size() - 1, far = cuts.get(last), edge = cuts.get(last - 1);
            float gap = system.gap;
            if (far - edge < 3 * gap || far - edge > 10 * gap
                    || !sharesCut(upper, lower, edge, gap) || sharesCut(upper, lower, far, gap)) continue;
            var hi = localClosingTrack(upper, source, width, height, edge, gap);
            var lo = localClosingTrack(lower, source, width, height, edge, gap);
            if (hi == null || lo == null) continue;
            if (!terminatesPair(hi, lo, labels, prepared, source, width, height, edge, far, gap)) continue;
            system.boundaries = List.copyOf(cuts.subList(0, last));
        }
    }

    private static StaffPitchTrack localClosingTrack(StaffRun row, byte[] source, int width, int height,
            int edge, float gap) {
        int near = edge - Math.round(gap * 2.8f), away = edge - Math.round(gap * 4.8f);
        if (near < 0 || near >= width || away < 0 || away >= width) return null;
        var nearRules = localSourceRules(source, width, height, near, row.track().at(near));
        var awayRules = localSourceRules(source, width, height, away, row.track().at(away));
        if (nearRules == null || awayRules == null) return null;
        if (Math.abs(nearRules[0] - awayRules[0]) > gap * .65f
                || Math.abs(nearRules[1] - awayRules[1]) > gap * .15f) return null;
        return StaffPitchTrack.fromVerifiedSamples(List.of(
                new float[] {away, awayRules[0], awayRules[1]},
                new float[] {near, nearRules[0], nearRules[1]}));
    }

    private static boolean sharesCut(StaffRun upper, StaffRun lower, int cut, float gap) {
        return upper.boundaries().stream().anyMatch(x -> Math.abs(x - cut) <= gap * .85f)
                && lower.boundaries().stream().anyMatch(x -> Math.abs(x - cut) <= gap * .85f);
    }

    private static int localPairDivider(StaffRun upper, StaffRun lower, byte[] prepared, byte[] source,
            int width, int height, int left, int right, float gap) {
        int inset = (right - left) / 4, first = -1, last = -1;
        int lean = Math.round(gap * .7f);
        for (int x = left + inset; x <= right - inset; x++) {
            var above = upper.track().at(x);
            var below = lower.track().at(x);
            int top = Math.round(above[0] + gap * .2f);
            int bottom = Math.round(below[0] - 4 * below[1] - gap * .2f);
            if (top < 0 || bottom >= height || bottom - top < 2 * gap) continue;

            // Reject gutters without a narrow source-backed stroke before fitting either staff.
            boolean joined = false;
            for (int dx = -lean; dx <= lean && !joined; dx += 2)
                joined = joinedStroke(prepared, source, width, x, x + dx, top, bottom, gap, .8f);
            if (!joined) continue;
            var hi = localSourceRules(source, width, height, x, above);
            var lo = localSourceRules(source, width, height, x, below);
            if (hi == null || lo == null) continue;
            int start = Math.round(hi[0] - 4 * hi[1]), end = Math.round(lo[0]);
            if (start < 0 || end >= height || end - start < gap * 8 || end - start > gap * 23) continue;
            for (int offset = -lean; offset <= lean; offset++) {
                int a = x - Math.floorDiv(offset, 2), b = a + offset;
                // A note can touch the shaft within the staff. Keep the narrow gutter
                // proof, and verify the full stroke against paper farther from its axis.
                if (!joinedStroke(prepared, source, width, a, b, start, end, gap, .85f,
                        Math.round(gap * .84f))) continue;
                if (first >= 0 && x - first > gap * .8f) return -1;
                if (first < 0) first = x;
                last = x;
                break;
            }
        }
        return first < 0 ? -1 : (first + last) / 2;
    }

    private static float[] localSourceRules(byte[] source, int width, int height, int x, float[] estimated) {
        return PrintedDirectionStaff.nearbyPrintedRules(source, width, height, x, estimated[0], estimated[1]);
    }

    /** Recover a shared opening when the two curved staffs were detected with inset left edges. */
    static void recoverPairedOpenings(List<SystemRun> systems, byte[] labels, byte[] prepared,
            byte[] source, int width, int height) {
        if (prepared == null || source == null || prepared == source || prepared.length != source.length) return;
        for (var system : systems) {
            if (recoverStaggeredOpening(system, labels, prepared, source, width, height)) continue;
            if (!curvedPair(system) || system.boundaries.size() < 5) continue;
            var upper = system.firstStaff;
            var lower = system.lastStaff;
            float gap = system.gap;
            var cuts = system.boundaries;
            int first = cuts.get(0), second = cuts.get(1);
            if (Math.abs(first - Math.min(upper.left(), lower.left())) > gap * .6f
                    || Math.abs(second - Math.max(upper.left(), lower.left())) > gap * .6f
                    || second - first < gap * 2.5f || second - first > gap * 6f
                    || cuts.get(2) - second < gap * 5f) continue;
            int left = Math.max(4, first - Math.round(gap * 22));
            int right = first - Math.round(gap * 3);
            int anchor = second + Math.round(gap * 5);
            if (anchor >= Math.min(upper.right(), lower.right())) continue;
            var hi = edgeContinuation(upper, labels, source, width, height, anchor, left, -1);
            var low = edgeContinuation(lower, labels, source, width, height, anchor, left, -1);
            if (hi == null || low == null
                    || !continuesAcross(hi, prepared, source, width, height, first, gap)
                    || !continuesAcross(low, prepared, source, width, height, second, gap)
                    || staffDivider(hi, prepared, source, width, first, gap)
                    || staffDivider(low, prepared, source, width, first, gap)
                    || staffDivider(hi, prepared, source, width, second, gap)
                    || staffDivider(low, prepared, source, width, second, gap)) continue;
            int actual = openingConnector(hi, low, prepared, source, width, height, left, right, gap);
            if (actual < 0) continue;
            var revised = new ArrayList<>(cuts);
            revised.remove(1);
            revised.set(0, actual);
            system.boundaries = List.copyOf(revised);
            system.openingUpper = hi;
            system.openingLower = low;
        }
    }

    private static int openingConnector(StaffPitchTrack hi, StaffPitchTrack low, byte[] prepared,
            byte[] source, int width, int height, int left, int right, float gap) {
        int count = 0, sum = 0, first = -1;
        int lean = Math.round(gap * 2.15f);
        for (int x = left; x <= right; x++) {
            var frame = hi.at(x);
            int top = Math.round(frame[0] - 4 * frame[1]);
            if (top < 0 || !opensRails(hi, prepared, source, width, height, x, gap)) continue;
            for (int shift = -lean; shift <= lean; shift++) {
                int mate = x + shift, bottom = Math.round(low.at(mate)[0]);
                if (bottom >= height || bottom - top < gap * 8 || bottom - top > gap * 22
                        || !joinedStroke(prepared, source, width, x, mate, top, bottom, gap, .83f)
                        || !opensRails(low, prepared, source, width, height, mate, gap)) continue;
                int center = Math.round((x + mate) * .5f);
                if (first < 0) first = center;
                if (Math.abs(center - first) > gap * .8f) return -1;
                count++;
                sum += center;
                break;
            }
        }
        return count >= 2 ? Math.round(sum / (float) count) : -1;
    }

    private static boolean opensRails(StaffPitchTrack track, byte[] prepared, byte[] source,
            int width, int height, int edge, float gap) {
        // Allow for clef and signature ink in the immediate opening shoulder.
        return railShoulder(track, prepared, source, width, height, edge + Math.round(gap * 2.7f),
                        edge + Math.round(gap * 7f), gap, .55f, true)
                && railShoulder(track, prepared, source, width, height, edge - Math.round(gap * 2.8f),
                        edge - Math.round(gap * .8f), gap, .20f, false);
    }

    private static boolean curvedPair(SystemRun system) {
        return system.members.size() == 2 && system.firstStaff.track() != null && system.lastStaff.track() != null
                && system.gap >= 8 && system.gap <= 24
                && Math.max(Math.abs(system.firstStaff.slope()), Math.abs(system.lastStaff.slope())) >= .025f;
    }

    /** A paired row may inherit a clipped lower edge and a paper-edge stroke from its separate staves. */
    static void recoverPairedClosings(List<SystemRun> systems, byte[] labels, byte[] prepared,
            byte[] source, int width, int height) {
        if (prepared == null || source == null || prepared == source || prepared.length != source.length) return;
        for (var system : systems) {
            if (!curvedPair(system) || system.boundaries.size() < 6) continue;
            var upper = system.firstStaff;
            var lower = system.lastStaff;
            float gap = system.gap;
            var cuts = system.boundaries;
            int last = cuts.size() - 1;
            int clipped = cuts.get(last - 2), closing = cuts.get(last - 1), far = cuts.get(last);
            if (Math.abs(clipped - lower.right()) > gap * .55f || Math.abs(far - upper.right()) > gap * .55f
                    || closing - clipped < gap * 4 || closing - clipped > gap * 12
                    || far - closing < gap * 3 || far - closing > gap * 9
                    || closing + gap * 3 >= width) continue;

            int anchor = clipped - Math.round(gap * 12);
            if (anchor < Math.max(upper.left(), lower.left()) + gap * 3) continue;
            int end = closing + Math.round(gap * 1.3f);
            var first = edgeContinuation(upper, labels, source, width, height, anchor, end, 1);
            var second = edgeContinuation(lower, labels, source, width, height, anchor, end, 1);
            if (first == null || second == null
                    || !continuesAcross(first, prepared, source, width, height, clipped, gap)
                    || !continuesAcross(second, prepared, source, width, height, clipped, gap)) continue;
            if (staffDivider(first, prepared, source, width, clipped, gap)
                    || staffDivider(second, prepared, source, width, clipped, gap)
                    || !terminatesPair(first, second, labels, prepared, source, width, height, closing, far, gap))
                continue;
            var revised = new ArrayList<>(cuts);
            revised.remove(last);
            revised.remove(last - 2);
            system.boundaries = List.copyOf(revised);
        }
    }

    private static StaffPitchTrack edgeContinuation(StaffRun row, byte[] labels, byte[] source,
            int width, int height, int anchor, int end, int direction) {
        var fit = nearestSourceSample(row, labels, source, width, height, anchor);
        if (fit == null) {
            int pad = Math.round(row.gap() * 2f);
            PrintedStaffAdmission.Rules rules = (line, x) -> {
                var frame = row.track().at(x);
                return frame[0] - (4 - line) * frame[1];
            };
            if (!PrintedStaffAdmission.railEvidence(source, width, height, anchor - pad, anchor + pad,
                    row.gap(), rules).printed()) return null;
            fit = row.track().at(anchor);
        }
        var points = new ArrayList<float[]>();
        points.add(new float[]{anchor, fit[0], fit[1]});
        for (int section = 0; section < 4; section++) {
            var seed = points.get(points.size() - 1);
            int remaining = Math.round((end - seed[0]) * direction);
            if (remaining <= row.gap()) break;
            int stop = Math.round(seed[0]) + direction * Math.min(remaining, Math.round(row.gap() * 13));
            var tail = direction > 0 ? CurvedStaffTrack.extend(source, width, height, stop, seed)
                    : CurvedStaffTrack.extendLeft(source, width, height, stop, seed);
            if (tail.isEmpty()) return null;
            points.addAll(tail);
        }
        if ((end - points.get(points.size() - 1)[0]) * direction > row.gap()) return null;
        if (direction < 0) java.util.Collections.reverse(points);
        return new StaffPitchTrack(points);
    }

    private static boolean continuesAcross(StaffPitchTrack track, byte[] prepared, byte[] source,
            int width, int height, int x, float gap) {
        int inner = Math.round(gap * .65f), outer = Math.round(gap * 2.65f);
        return railShoulder(track, prepared, source, width, height, x - outer, x - inner, gap, .58f, true)
                && railShoulder(track, prepared, source, width, height, x + inner, x + outer, gap, .58f, true);
    }

    private static boolean staffDivider(StaffPitchTrack track, byte[] prepared, byte[] source,
            int width, int around, float gap) {
        int radius = Math.round(gap * .65f), lean = Math.round(gap * .55f);
        for (int x = around - radius; x <= around + radius; x++) {
            var a = track.at(x);
            int top = Math.round(a[0] - 4 * a[1]);
            for (int offset = -lean; offset <= lean; offset++) {
                int y = Math.round(track.at(x + offset)[0]);
                if (top >= 0 && y < source.length / width
                        && joinedStroke(prepared, source, width, x, x + offset, top, y, gap, .81f)) return true;
            }
        }
        return false;
    }

    private static boolean terminatesPair(StaffPitchTrack upper, StaffPitchTrack lower, byte[] labels,
            byte[] prepared, byte[] source, int width, int height, int closing, int far, float gap) {
        int radius = Math.round(gap * .78f), lean = Math.round(gap * 1.65f);
        for (int a = closing - radius; a <= closing + radius; a++) {
            var first = upper.at(a);
            int top = Math.round(first[0] - 4 * first[1]);
            if (top < 0 || !closesRails(upper, prepared, source, width, height, a, gap)) continue;
            for (int b = a - lean; b <= a + lean; b++) {
                int bottom = Math.round(lower.at(b)[0]);
                if (bottom >= height || bottom - top < gap * 8 || bottom - top > gap * 22
                        || !joinedStroke(prepared, source, width, a, b, top, bottom, gap, .83f)
                        || !closesRails(lower, prepared, source, width, height, b, gap)) continue;
                if (noHeadBeyond(labels, width, height, Math.max(a, b), far, gap, upper)
                        && noHeadBeyond(labels, width, height, Math.max(a, b), far, gap, lower)) return true;
            }
        }
        return false;
    }

    private static boolean closesRails(StaffPitchTrack track, byte[] prepared, byte[] source,
            int width, int height, int edge, float gap) {
        int inner = Math.round(gap * .8f), outer = Math.round(gap * 2.8f);
        return railShoulder(track, prepared, source, width, height, edge - outer, edge - inner, gap, .58f, true)
                && railShoulder(track, prepared, source, width, height, edge + inner, edge + outer, gap, .20f, false);
    }

    private static boolean railShoulder(StaffPitchTrack track, byte[] prepared, byte[] source,
            int width, int height, int from, int to, float gap, float ratio, boolean present) {
        if (from < 0 || to >= width || to <= from) return false;
        PrintedStaffAdmission.Rules rules = (line, x) -> {
            var f = track.at(x);
            return f[0] - (4 - line) * f[1];
        };
        var raw = PrintedStaffAdmission.railEvidence(source, width, height, from, to, gap, rules);
        var corrected = PrintedStaffAdmission.railEvidence(prepared, width, height, from, to, gap, rules);
        return present ? Math.min(raw.alignedColumns(), corrected.alignedColumns()) >= raw.columns() * ratio
                : Math.max(raw.alignedColumns(), corrected.alignedColumns()) <= raw.columns() * ratio;
    }

    private static boolean noHeadBeyond(byte[] labels, int width, int height, int edge, int far,
            float gap, StaffPitchTrack track) {
        for (int x = edge + Math.round(gap); x <= far; x++) {
            var frame = track.at(x);
            int top = Math.max(0, Math.round(frame[0] - 6 * frame[1]));
            int bottom = Math.min(height - 1, Math.round(frame[0] + 2 * frame[1]));
            for (int y = top; y <= bottom; y++)
                if (labels[y * width + x] == OmrMeasurePostProcessor.NOTEHEAD) return false;
        }
        return true;
    }

    static void recover(List<SystemRun> systems, List<StaffRun> staffs, byte[] labels,
            byte[] prepared, byte[] source, int width, int height, SelectedMeasureOrigins origins) {
        if (prepared == null || source == null || source == prepared || source.length != prepared.length)
            return;
        for (int n = 0; n + 1 < systems.size(); n++) {
            var leadingSystem = systems.get(n);
            var followingSystem = systems.get(n + 1);
            if (leadingSystem.members.size() != 1
                    || followingSystem.members.size() < 2 || followingSystem.members.size() > 3) continue;
            var lead = leadingSystem.firstStaff;
            var high = followingSystem.members.get(0);
            var low = followingSystem.members.get(1);
            float gap = Math.max(lead.gap(), Math.max(high.gap(), low.gap()));
            if (lead.track() == null || high.track() == null || low.track() == null
                    || gap < 7 || gap > 26 || Math.abs(high.left() - lead.left()) > gap * 4
                    || low.left() - high.left() < gap * 5 || low.left() - high.left() > gap * 27
                    || high.top() - lead.bottom() < gap * 5 || high.top() - lead.bottom() > gap * 17
                    || low.top() - high.bottom() < gap * 5 || low.top() - high.bottom() > gap * 17) continue;
            int x = findOpening(lead, high, prepared, source, width, height, gap);
            if (x < 0) continue;
            var continued = new ArrayList<StaffPitchTrack>();
            for (StaffRun row : List.of(lead, high, low)) {
                var track = verifiedLeftContinuation(row, labels, prepared, source, width, height, x);
                continued.add(track);
            }
            if (continued.contains(null)) continue;
            var upperFrame = continued.get(0).at(x);
            var lowerFrame = continued.get(2).at(x);
            int top = Math.round(upperFrame[0] - 4 * upperFrame[1]);
            int bottom = Math.round(lowerFrame[0]);
            int endpoint = -1;
            for (int offset = -1; offset <= 1; offset++) {
                for (int shift = -Math.round(gap * .9f); shift <= Math.round(gap * .9f); shift++) {
                    if (joinedStroke(prepared, source, width, x + offset, x + shift, top, bottom, gap, .92f))
                        endpoint = x + shift;
                }
            }
            if (endpoint == -1) continue;
            var bounds = new TreeSet<Integer>();
            bounds.addAll(high.boundaries());
            bounds.addAll(low.boundaries());
            int closing = bounds.last();
            int seedAt = Math.min(high.right(), low.right()) - Math.round(gap * 2);
            if (closing - seedAt < gap * 7 || closing - seedAt > gap * 36) continue;
            var highTail = recoverRightContinuation(high, labels, prepared, source, width, height, seedAt, closing);
            var lowTail = recoverRightContinuation(low, labels, prepared, source, width, height, seedAt, closing);
            if (highTail == null || lowTail == null) continue;
            var cuts = connectedCuts(bounds, highTail, lowTail, continued.get(1), continued.get(2),
                    prepared, source, width, height, seedAt, Math.max(lead.left(), low.left()), gap);
            if (cuts.size() < 2 || Math.abs(cuts.get(cuts.size() - 1) - closing) > gap) continue;
            if (cuts.subList(0, cuts.size() - 1).stream().noneMatch(cut ->
                    high.boundaries().stream().anyMatch(k -> Math.abs(k - cut) < gap)
                            && low.boundaries().stream().anyMatch(k -> Math.abs(k - cut) < gap)
                            && lead.boundaries().stream().anyMatch(k -> Math.abs(k - cut) < gap))) continue;
            StaffRun alias = followingSystem.members.size() == 3 ? followingSystem.members.get(2) : null;
            boolean separateAlias = false;
            if (alias == null && n + 2 < systems.size() && systems.get(n + 2).members.size() == 1) {
                var next = systems.get(n + 2).firstStaff;
                if (next.track() == null && next.top() - low.bottom() >= 0 && next.top() - low.bottom() < gap * 3) {
                    alias = next;
                    separateAlias = true;
                }
            }
            if (alias != null && !reusedLeftInk(alias, continued.get(2), source, prepared, width, height, x, gap))
                continue;
            // Install one physical grid only after the opening, closing, and a common divider agree.
            var verifiedBounds = new ArrayList<Integer>();
            verifiedBounds.add((x + endpoint) / 2);
            verifiedBounds.addAll(cuts);
            var rows = new ArrayList<StaffRun>();
            for (int i = 0; i < 3; i++) {
                var old = List.of(lead, high, low).get(i);
                StaffPitchTrack track = continued.get(i);
                if (i > 0) track = mergeOpeningAndClosing(track, i == 1 ? highTail : lowTail, x, seedAt, closing);
                var row = new StaffRun(old.top(), old.bottom(), old.gap(), verifiedBounds.get(0),
                        verifiedBounds.get(verifiedBounds.size() - 1), verifiedBounds, old.slope(), track);
                rows.add(row);
                staffs.set(staffs.indexOf(old), row);
                if (origins != null)
                    origins.born(row, nominalRails(row), row.gap(), row.left(), row.right(), row.slope(), track);
            }
            if (alias != null) staffs.remove(alias);
            var rebuilt = new SystemRun(rows.get(0));
            rebuilt.members.addAll(rows.subList(1, 3));
            rebuilt.lastStaff = rows.get(2);
            rebuilt.bottom = rebuilt.lastStaff.bottom();
            rebuilt.gap = (lead.gap() + high.gap() + low.gap()) / 3;
            rebuilt.boundaries = List.copyOf(verifiedBounds);
            if (separateAlias) systems.remove(n + 2);
            systems.remove(n + 1);
            systems.set(n, rebuilt);
        }
    }

    private static int findOpening(StaffRun lead, StaffRun high, byte[] prepared,
            byte[] source, int width, int height, float gap) {
        // The semantic starts may lie inside a bracketed system after a severe warp.
        int rawLeft = Math.min(lead.left(), high.left());
        int outer = Math.max(5, rawLeft - Math.round(gap * 10));
        int inner = rawLeft - Math.round(gap * 2);
        var openings = new ArrayList<Integer>();
        for (int x = outer; x <= inner; x++) {
            var yLead = lead.track().at(x);
            var yHigh = high.track().at(x);
            int start = Math.round(yLead[0]);
            int stop = Math.round(yHigh[0] - 4 * yHigh[1]);
            if (start < 2 || stop >= height - 2 || stop - start < gap * 5
                    || stop - start > gap * 17) continue;
            for (int shift = -Math.round(gap * .35f); shift <= Math.round(gap * .35f); shift++) {
                if (joinedStroke(prepared, source, width, x, x + shift, start, stop, gap, .88f)) {
                    openings.add(x);
                    break;
                }
            }
        }
        if (openings.isEmpty() || openings.get(openings.size() - 1) - openings.get(0) > gap * .65f)
            return -1;
        return openings.get(openings.size() / 2);
    }

    private static List<Integer> connectedCuts(TreeSet<Integer> bounds,
            StaffPitchTrack highTail, StaffPitchTrack lowTail, StaffPitchTrack high, StaffPitchTrack low,
            byte[] prepared, byte[] source, int width, int height, int seedAt, int left, float gap) {
        var cuts = new ArrayList<Integer>();
        for (int cut : bounds) {
            if (cut < left + gap * 3) continue;
            int reach = Math.round(gap * .8f);
            var upper = cut >= seedAt ? highTail : high;
            var lower = cut >= seedAt ? lowTail : low;
            int best = -1;
            for (int shift = 0; shift <= reach * 2 && best < 0; shift++) {
                int axis = cut + (shift % 2 == 0 ? shift / 2 : -(shift + 1) / 2);
                var f = upper.at(axis);
                int first = Math.round(f[0]);
                for (int dx = -reach; dx <= reach; dx++) {
                    var t = lower.at(axis + dx);
                    int last = Math.round(t[0] - 4 * t[1]);
                    if (first < 0 || last >= height || last - first < gap * 3 || last - first > gap * 18)
                        continue;
                    if (joinedStroke(prepared, source, width, axis, axis + dx, first, last, gap, .90f)) {
                        best = (axis + axis + dx) / 2;
                        break;
                    }
                }
            }
            if (best >= 0 && (cuts.isEmpty() || best - cuts.get(cuts.size() - 1) > gap * 2))
                cuts.add(best);
        }
        return cuts;
    }

    private static StaffPitchTrack verifiedLeftContinuation(StaffRun row, byte[] labels, byte[] prepared,
            byte[] source, int width, int height, int opening) {
        int x = row.left() + Math.round(row.gap() * 5);
        if (row.right() - x < 5 || x - opening < row.gap() * 4) return null;
        var seed = nearestSourceSample(row, labels, source, width, height, x);
        if (seed == null) return null;
        var backward = CurvedStaffTrack.extendLeft(source, width, height, Math.max(4, opening - 12),
                new float[]{x, seed[0], seed[1]});
        if (backward.size() < 5) return null;
        java.util.Collections.reverse(backward);
        var points = new ArrayList<float[]>();
        for (int i = 0; i < 7; i++)
            points.add(backward.get(i * (backward.size() - 1) / 6));
        points.add(new float[]{x, seed[0], seed[1]});
        for (int i = 1; i <= 5; i++) {
            int col = x + i * (row.right() - x) / 5;
            var f = row.track().at(col);
            points.add(new float[]{col,f[0],f[1]});
        }
        var track = StaffPitchTrack.fromVerifiedSamples(points);
        PrintedStaffAdmission.Rules rails = (line, col) -> {
            var f = track.at(col);
            return f[0] - (4-line) * f[1];
        };
        int start = opening + Math.round(row.gap() * 2);
        int finish = x - Math.round(row.gap());
        var original = PrintedStaffAdmission.railEvidence(source, width, height, start, finish, row.gap(), rails);
        var corrected = PrintedStaffAdmission.railEvidence(prepared, width, height, start, finish, row.gap(), rails);
        return original.alignedColumns() >= .6f * original.columns()
                && corrected.alignedColumns() >= .6f * corrected.columns()
                // A clef may interrupt the opening rails, so require coverage and a continuous segment.
                && original.longestRun() >= 2 * row.gap()
                && corrected.longestRun() >= 2 * row.gap() ? track : null;
    }

    private static float[] nearestSourceSample(StaffRun row, byte[] labels, byte[] source,
            int width, int height, int x) {
        var estimated = row.track().at(x);
        float[] seed = null;
        float distance = Float.POSITIVE_INFINITY;
        for (int step = -4; step <= 4; step++) {
            for (float slope : new float[]{row.slope(), 0, -.08f, -.12f, -.16f, .08f, .12f}) {
                for (float scale : new float[]{1, 1.1f, .9f}) {
                    var sample = StaffPitchTrack.localRulesWithSlope(labels, source, width, height, x,
                            -200, -199, estimated[0] + step * row.gap() * .45f, estimated[1] * scale,
                            slope, false, true, 238);
                    if (sample == null) continue;
                    float delta = Math.abs(sample[0] - estimated[0]) + 2 * Math.abs(sample[1] - estimated[1]);
                    if (delta >= distance) continue;
                    seed = sample;
                    distance = delta;
                }
            }
        }
        return seed;
    }

    private static StaffPitchTrack recoverRightContinuation(StaffRun row, byte[] labels, byte[] prepared,
            byte[] source, int width, int height, int anchor, int closing) {
        var seed = nearestSourceSample(row, labels, source, width, height, anchor);
        if (seed == null) return null;
        var tail = CurvedStaffTrack.extend(source, width, height, Math.min(width - 4, closing + 12),
                new float[]{anchor, seed[0], seed[1]});
        if (tail.size() < 10) return null;
        var points = new ArrayList<float[]>();
        points.add(new float[]{anchor, seed[0], seed[1]});
        for (int i = 1; i <= 8; i++) points.add(tail.get(i * tail.size() / 9));
        points.add(tail.get(tail.size() - 1));
        var track = StaffPitchTrack.fromVerifiedSamples(points);
        PrintedStaffAdmission.Rules rules = (line, col) -> {
            var f = track.at(col);
            return f[0] - (4-line) * f[1];
        };
        int start = anchor + Math.round(row.gap());
        int stop = closing - Math.round(row.gap());
        var raw = PrintedStaffAdmission.railEvidence(source,width, height, start, stop, row.gap(), rules);
        var fixed = PrintedStaffAdmission.railEvidence(prepared,width, height, start, stop, row.gap(), rules);
        return raw.printed() && fixed.printed() && raw.alignedColumns() >= .45f * raw.columns()
                && fixed.alignedColumns() >= .45f * fixed.columns() ? track : null;
    }

    private static StaffPitchTrack mergeOpeningAndClosing(StaffPitchTrack opening, StaffPitchTrack closing,
            int first, int pivot, int last) {
        var samples = new ArrayList<float[]>();
        for (int i = 0; i < 9; i++) {
            int column = first + i * (pivot - first) / 9;
            var frame = opening.at(column);
            samples.add(new float[]{column, frame[0], frame[1]});
        }
        for (int i = 0; i < 4; i++) {
            int column = pivot + i * (last - pivot) / 3;
            var frame = closing.at(column);
            samples.add(new float[]{column, frame[0], frame[1]});
        }
        return StaffPitchTrack.fromVerifiedSamples(samples);
    }

    private static int[] nominalRails(StaffRun staff) {
        int[] rows = new int[5];
        for (int i = 0; i < rows.length; i++) rows[i] = Math.round(staff.top() + i * staff.gap());
        return rows;
    }

    private static boolean reusedLeftInk(StaffRun alias, StaffPitchTrack track, byte[] raw, byte[] prepared,
            int width, int height, int opening, float gap) {
        if (alias.track() != null || alias.boundaries().size() != 2 || alias.left() < opening - gap
                || alias.right() - alias.left() > width * .35f) return false;
        var owned = new java.util.BitSet(raw.length);
        for (int x = alias.left(); x <= alias.right(); x++) {
            var frame = track.at(x);
            int radius = Math.round(frame[1] * .32f);
            for (int line = 0; line < 5; line++) {
                int y = Math.round(frame[0] - line * frame[1]);
                for (int dy = -radius; dy <= radius; dy++)
                    if (y + dy >= 0 && y + dy < height) owned.set((y + dy) * width + x);
            }
        }
        PrintedStaffAdmission.Rules rules = (line, col) ->
                alias.top() + line * alias.gap() + alias.slope() * (col - width / 2f);
        for (byte[] plane : new byte[][]{raw,prepared}) {
            var remainder = PrintedStaffAdmission.railEvidence(plane, width, height, alias.left(), alias.right(),
                    alias.gap(), rules, owned);
            boolean fragments = InteriorStaffScaleEvidence.printedFragments(plane, width, height,
                    alias.left(), alias.right(), alias.gap(), rules, Math.round(alias.gap() * 3),owned);
            if (remainder.alignedColumns() >= 12 || fragments) return false;
        }
        return true;
    }

    // When one row begins beyond the next bar, only the earlier extent is
    // provisional. Keep every later cut, including that first actual bar.
    private static boolean recoverStaggeredOpening(SystemRun system, byte[] labels, byte[] prepared,
            byte[] source, int width, int height) {
        float gap = system.gap;
        var cuts = system.boundaries;
        if (system.members.size() != 2 || cuts.size() < 3 || gap < 8 || gap > 26
                || labels == null || labels.length != (long) width * height || prepared.length != labels.length)
            return false;
        var upper = system.firstStaff;
        var lower = system.lastStaff;
        int edge = cuts.get(0), far = Math.max(upper.left(), lower.left());
        if ((upper.track() == null) == (lower.track() == null)
                || Math.max(Math.abs(upper.slope()), Math.abs(lower.slope())) < .025f
                || Math.abs(edge - Math.min(upper.left(), lower.left())) > gap * .6f
                || far < cuts.get(1) + 2 * gap || far - edge > 48 * gap || far - edge < 8 * gap)
            return false;

        int left = Math.max(0, edge - Math.round(24 * gap)), right = edge - Math.round(9 * gap);
        int bottom = Math.min(height - 1, lower.bottom() + Math.round(12 * gap));
        int start = -1, a = -1, b = -1, opening = -1;
        for (int y = Math.max(0, upper.top() - Math.round(gap)); y <= bottom + 1; y++) {
            int x = left;
            if (y <= bottom) {
                while (x <= right && labels[y * width + x] != STEM_OR_REST) x++;
                if (x <= right) {
                    if (start < 0) {
                        start = y;
                        a = x;
                    }
                    b = x;
                    continue;
                }
            }
            if (start < 0) continue;
            int top = start, end = y - 1;
            start = -1;
            if (end - top < 8 * gap || end - top > 22 * gap || Math.abs(a - b) > 2 * gap
                    || !joinedStroke(prepared, source, width, a, b, top, end, gap, .8f, Math.round(.48f * gap)))
                continue;

            // Require clefs and missed head ink on both rows. A second
            // connector or an existing divider makes the extension unsafe.
            int bar = (a + b) / 2, g = Math.round(gap);
            if (countLabel(labels, width, height, CLEF_OR_KEY, bar, bar + 5 * g, top - 8 * g, top + 2 * g) < 2 * g * g
                    || countLabel(labels, width, height, CLEF_OR_KEY, bar, bar + 5 * g, end - 5 * g, end + 4 * g) < 2 * g * g
                    || countLabel(labels, width, height, NOTEHEAD, bar + 9 * g, edge - g, top - 12 * g, top - 2 * g) < .4f * g * g
                    || countLabel(labels, width, height, NOTEHEAD, bar + 9 * g, edge - g, top + 2 * g, end - g) < .4f * g * g)
                continue;
            if (opening >= 0) return false;
            int occupied = 0;
            for (int row = top - 2 * g; row <= top + 2 * g; row++)
                if (countLabel(labels, width, height, STEM_OR_REST, edge - 2 * g, edge + 2 * g, row, row) > 0)
                    occupied++;
            if (occupied > 3 * g) return false;
            opening = bar;
        }
        if (opening < 0) return false;
        var extended = new ArrayList<>(cuts);
        extended.set(0, opening);
        system.boundaries = List.copyOf(extended);
        return true;
    }

    // Bending can hide a bar on one member or promote a clipped edge to a cut.
    // Arbitrate only on a row whose other shared bars prove the connected layout.
    static void reconcileTrackedPair(SystemRun system, byte[] labels, byte[] prepared, byte[] source,
            int width, int height) {
        if (!curvedPair(system) || labels == null || source == null || prepared == null
                || labels.length != (long) width * height || prepared.length != labels.length
                || source.length != labels.length || system.boundaries.size() < 4
                || system.boundaries.size() > 24) return;
        var u = system.firstStaff;
        var l = system.lastStaff;
        float gap = system.gap;
        int from = u.bottom(), to = l.top();
        if (from < 0 || to >= height || to - from < 4 * gap || to - from > 12 * gap) return;
        var cuts = system.boundaries;
        int first = cuts.get(0), last = cuts.get(cuts.size() - 1), shared = 0;
        for (int x : cuts) {
            if (x == first || x == last || !sharesCut(u, l, x, gap)) continue;
            if (joinedInk(labels, prepared, source, width, x, from, to, gap)) shared++;
        }
        if (shared < 2) return;
        var revised = new TreeSet<>(cuts);
        for (var staff : List.of(u, l)) {
            var votes = staff.boundaries();
            for (int i = 1; i + 1 < votes.size(); i++) {
                int x = votes.get(i);
                if (x - first < 6 * gap || last - x < 6 * gap
                        || x - revised.floor(x) < gap * 5 || revised.ceiling(x) - x < gap * 5) continue;
                if (joinedInk(labels, prepared, source, width, x, from, to, gap)
                        && joinedInk(labels, prepared, source, width, x, u.top(), from, gap)
                        && joinedInk(labels, prepared, source, width, x, to, l.bottom(), gap)) revised.add(x);
            }
        }
        for (int x : cuts) {
            if (x == first || x == last || sharesCut(u, l, x, gap) || x < gap || x + gap >= width) continue;
            int r = Math.round(.65f * gap), above = from + r, below = to - r;
            // A floating stem stops before the gutter. A false clipped edge
            // can also be a note column with a large interruption in the middle.
            boolean cropped = Math.min(Math.abs(u.left() - x), Math.abs(l.left() - x)) < gap
                    && countLabel(labels, width, height, NOTEHEAD, x - r, x + r, u.top(), l.bottom()) >= gap * gap;
            int blanks = 0, longest = 0, marked = 0;
            for (int y = above; y <= below; y++) {
                int at = y * width + x;
                boolean ink = false;
                for (int p = at - r; p <= at + r; p++) {
                    if (labels[p] == STEM_OR_REST) { marked++; ink = true; break; }
                    if ((prepared[p] & 255) < 175) ink = true;
                }
                if (ink) blanks = 0;
                else longest = Math.max(longest, ++blanks);
            }
            if (longest > gap * 2 && (cropped || marked == 0 && longest > (below - above) * .85f)
                    && !rawRule(source, width, x, above, below, gap)) revised.remove(x);
        }
        if (Math.min(u.left(), l.left()) >= first - gap && !rawRule(source, width, first, from, to, gap)
                && !joinedInk(labels, prepared, source, width, first, from, to, gap)) {
            int header = clippedHeader(system, labels, source, width, height);
            if (header >= 0 && revised.higher(first) - first > gap * 4) {
                revised.remove(first);
                revised.add(header);
            }
        }
        if (revised.size() >= 3 && (revised.size() != cuts.size() || !revised.containsAll(cuts)))
            system.boundaries = List.copyOf(revised);
    }

    private static boolean rawRule(byte[] source, int width, int x, int top, int bottom, float gap) {
        int reach = Math.round(.6f * gap), flank = Math.round(.5f * gap), votes = 0;
        if (x - reach - flank < 0 || x + reach + flank >= width) return true;
        for (int y = top; y <= bottom; y++) {
            int at = y * width + x;
            for (int p = at - reach; p <= at + reach; p++) {
                int ink = source[p] & 255;
                if (ink < 205 && Math.min(source[p - flank] & 255, source[p + flank] & 255) >= ink + 18) {
                    votes++;
                    break;
                }
            }
        }
        return votes >= (bottom - top + 1) * .6f;
    }

    private static boolean joinedInk(byte[] labels, byte[] prepared, byte[] raw, int w, int x,
            int top, int bottom, float gap) {
        int radius = Math.round(gap * .36f), supported = 0;
        if (x < radius || x + radius >= w || top < 0 || bottom >= raw.length / w || bottom <= top) return false;
        for (int y = top; y <= bottom; y++) {
            int at = y * w + x;
            for (int p = at - radius; p <= at + radius; p++) {
                if (labels[p] == STEM_OR_REST && (raw[p] & 255) < 205 && (prepared[p] & 255) < 205) {
                    supported++;
                    break;
                }
            }
        }
        return supported >= (bottom - top + 1) * .82f;
    }

    private static int clippedHeader(SystemRun system, byte[] labels, byte[] source, int w, int h) {
        int edge = system.boundaries.get(0);
        float gap = system.gap;
        int left = Math.max(1, edge - Math.round(gap * 36));
        int right = edge - Math.round(gap * 6);
        int top = Math.max(0, system.firstStaff.bottom() - Math.round(gap * 3));
        int end = Math.min(h - 1, system.lastStaff.top() + Math.round(gap * 2));
        int best = -1, strength = 0;
        for (int x = left; x < right; x++) {
            int count = 0;
            for (int y = top; y <= end; y++) {
                int at = y * w + x;
                if (labels[at] == STEM_OR_REST && (source[at] & 255) < 205) count++;
            }
            if (count <= strength || count < gap * 3.5f) continue;
            int until = x + Math.round(5 * gap);
            if (countLabel(labels, w, h, CLEF_OR_KEY, x, until, top - Math.round(6 * gap), top) < gap * gap
                    || countLabel(labels, w, h, CLEF_OR_KEY, x, until, end - Math.round(4 * gap), end + Math.round(3 * gap)) < gap * gap
                    || countLabel(labels, w, h, NOTEHEAD, until, edge, top - Math.round(6 * gap), end + Math.round(3 * gap)) < gap * gap) continue;
            strength = count;
            best = x;
        }
        return best;
    }
}
