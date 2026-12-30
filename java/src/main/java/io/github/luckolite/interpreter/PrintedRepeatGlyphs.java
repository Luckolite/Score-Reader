// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Printed repeat candidates require isolated paired dots and ordered thin/thick full staff bars. */
final class PrintedRepeatGlyphs {
    record Mark(int boundary, boolean outgoing, float x, int staffIndex, int staffCount) {}

    private record Dot(float x, float y, int right) {}

    private record Bar(int left, int right) {
        float center() {
            return (left + right) * .5f;
        }

        int width() {
            return right - left + 1;
        }
    }

    private static final class DotScratch {
        boolean[] seen;
        int[] queue;
    }

    private static final long HIGH_BITS = 0x8080808080808080L;
    private static final long DOT_BIAS = 0x0101010101010101L * (140 - 128);

    private static final int[] JOINED_DOT_CORE_THRESHOLDS = {110, 35};

    private PrintedRepeatGlyphs() {}

    /** Restore the first playable region when curvature hid an incoming repeat and its notes. */
    static List<MeasureRegion> restoreClippedOpening(
            List<MeasureRegion> measures, byte[] labels, byte[] gray, byte[] original, int width, int height) {
        if (measures.isEmpty() || gray == original || original == null
                || gray.length != (long) width * height || original.length != gray.length
                || labels.length != gray.length) return measures;
        var opening = measures.get(0);
        float top = opening.top() * height, bottom = opening.bottom() * height;
        float gap = (bottom - top) / 8.2f;
        int oldLeft = Math.round(opening.left() * width);
        int anchor = Math.round(oldLeft - gap * 6);
        int right = Math.round(opening.right() * width);
        if (gap < 6 || gap > 30 || anchor < gap * 3 || right - oldLeft < gap * 8
                || !openingHeads(labels, original, width, height, anchor, oldLeft, top, bottom, gap))
            return measures;
        var track = StaffPitchTrack.detectForMeasures(original, width, height,
                top + gap * 2.1f, bottom - gap * 2.1f, gap);
        if (track == null || !track.activeAt(anchor)) return measures;
        var local = track.at(anchor);
        var staff = List.of(new PlayingTechniqueDetector.Staff(local[0] - 4 * local[1],
                local[0], local[1], 0, 1));
        var trial = List.of(new MeasureRegion(anchor / (float) width,
                opening.right(), opening.top(), opening.bottom()));
        var source = detect(original, width, height, staff, trial).stream()
                .filter(mark -> !mark.outgoing && mark.boundary == 0).toList();
        if (source.size() != 1) return measures;
        float rawRail = source.get(0).x * width;
        boolean repeatsInBoth = detect(gray, width, height, staff, trial).stream().anyMatch(
                mark -> !mark.outgoing && mark.boundary == 0 && Math.abs(mark.x * width - rawRail) <= gap * .3f);
        int left = Math.round(rawRail + gap * .75f);
        if (!repeatsInBoth || oldLeft - left < gap * 2
                || !openingHeads(labels, original, width, height, left, oldLeft, top, bottom, gap)
                || interveningRule(original, width, height, left, oldLeft, track))
            return measures;
        var restored = new ArrayList<>(measures);
        restored.set(0, new MeasureRegion(left / (float) width, opening.right(),
                opening.top(), opening.bottom(), opening.cadenceQuarterBeats()));
        return List.copyOf(restored);
    }

    private static boolean openingHeads(byte[] labels, byte[] source, int width, int height,
            int left, int right, float top, float bottom, float gap) {
        int runs = 0, span = 0;
        int y0 = Math.max(0, Math.round(top + gap)), y1 = Math.min(height, Math.round(bottom - gap));
        for (int x = left; x <= right; x++) {
            int ink = 0;
            if (x < right)
                for (int y = y0; y < y1; y++) {
                    int at = y * width + x;
                    if (labels[at] == OmrMeasurePostProcessor.NOTEHEAD && (source[at] & 255) < 170) ink++;
                }
            if (ink >= gap * .3f) {
                span++;
            } else {
                if (span >= gap * .4f) runs++;
                span = 0;
            }
        }
        return runs >= 2;
    }

    private static boolean interveningRule(
            byte[] gray, int width, int height, int left, int right, StaffPitchTrack track) {
        for (int x = left; x <= right; x++) {
            var at = track.at(x);
            int top = Math.round(at[0] - 4 * at[1]), bottom = Math.round(at[0]);
            if (top < 0 || bottom >= height) return true;
            int quarter = Math.max(1, (bottom - top) / 4);
            int dark = 0, upper = 0, lower = 0;
            for (int y = top; y <= bottom; y++) {
                if ((gray[y * width + x] & 255) >= 170) continue;
                dark++;
                if (y < top + quarter) upper++;
                if (y > bottom - quarter) lower++;
            }
            if (dark >= (bottom - top + 1) * .8f && upper >= quarter * .75f
                    && lower >= quarter * .75f) return true;
        }
        return false;
    }

    /** Raw repeat proof used before semantic notehead fragments can veto its rails. */
    static BitSet provedColumns(
            byte[] gray, int width, int height, float staffTop, float staffBottom, float gap) {
        BitSet result = new BitSet();
        if (gray == null
                || width <= 0
                || height <= 0
                || gray.length != (long) width * height
                || !Float.isFinite(gap)
                || gap < 5
                || gap > Math.min(width, height) / 8f) return result;
        int top = Math.max(0, Math.round(staffTop - gap)),
                bottom = Math.min(height - 1, Math.round(staffBottom + gap));
        if (bottom <= top) return result;
        var found = dotsWithDarkCores(gray, width, top, bottom, gap, new DotScratch());
        var neighbors = new DotNeighbors(found, gap);
        for (var a : found)
            for (int index = neighbors.first(a); index >= 0; index = neighbors.next()) {
                var b = found.get(index);
                if (Math.abs(a.x - b.x) > gap * .2f
                        || b.y - a.y < gap * .7f
                        || b.y - a.y > gap * 1.3f) continue;
                float cx = (a.x + b.x) * .5f, cy = (a.y + b.y) * .5f, measuredGap = b.y - a.y;
                if (Math.abs(cy - (staffTop + staffBottom) * .5f) > gap) continue;
                // Either flank can prove the staff rules for both bar sides.
                if (!staffRails(gray, width, height, cx, cy, measuredGap, -1)
                        && !staffRails(gray, width, height, cx, cy, measuredGap, 1)) continue;
                var left = bars(gray, width, height, cx, cy, measuredGap, gap, -1);
                var right = bars(gray, width, height, cx, cy, measuredGap, gap, 1);
                boolean leftProved = repeatInner(left, cx, gap) != null;
                boolean rightProved = repeatInner(right, cx, gap) != null;
                if (leftProved != rightProved) {
                    for (var bar : leftProved ? left : right) result.set(bar.left, bar.right + 1);
                }
            }
        return result;
    }

    private record WideRepeat(Bar inner, Bar outer, boolean outgoing) {}

    /** The heavier engraving is admissible only when both staves share the two rails. */
    static List<Float> connectedWideRepeatCenters(byte[] gray, int width, int height,
            float upperTop, float upperBottom, float upperGap,
            float lowerTop, float lowerBottom, float lowerGap) {
        if (gray == null || gray.length != (long) width * height
                || upperGap < 8 || upperGap > 32 || Math.abs(lowerGap - upperGap) > upperGap * .15f
                || lowerTop - upperBottom < upperGap * 1.4f
                || lowerTop - upperBottom > upperGap * 13) return List.of();
        var upper = wideRepeatCopies(gray, width, height, upperTop, upperBottom, upperGap);
        if (upper.isEmpty()) return List.of();
        var lower = wideRepeatCopies(gray, width, height, lowerTop, lowerBottom, lowerGap);
        var result = new ArrayList<Float>();
        int from = Math.round(upperBottom), to = Math.round(lowerTop);
        for (var a : upper) {
            for (var b : lower) {
                if (a.outgoing() != b.outgoing()
                        || Math.abs(a.inner().center() - b.inner().center()) > upperGap * .24f
                        || Math.abs(a.outer().center() - b.outer().center()) > upperGap * .24f)
                    continue;
                int inner = Math.round((a.inner().center() + b.inner().center()) * .5f);
                int outer = Math.round((a.outer().center() + b.outer().center()) * .5f);
                if (OmrMeasurePostProcessor.verticalRuleAt(gray, width, inner, from, to, upperGap)
                        && OmrMeasurePostProcessor.verticalRuleAt(gray, width, outer, from, to, upperGap)) {
                    float center = inner;
                    if (!result.contains(center)) result.add(center);
                }
            }
        }
        return List.copyOf(result);
    }

    private static List<WideRepeat> wideRepeatCopies(byte[] gray, int width, int height,
            float staffTop, float staffBottom, float gap) {
        int top = Math.max(0, Math.round(staffTop - gap)), bottom = Math.min(height - 1, Math.round(staffBottom + gap));
        if (bottom <= top) return List.of();
        byte[] band = Arrays.copyOfRange(gray, top * width, (bottom + 1) * width);
        int radius = Math.max(1, Math.round(gap * .12f));
        for (int line = 0; line < 5; line++) {
            int row = Math.round(staffTop + line * gap) - top;
            int first = Math.max(0, row - radius), last = Math.min(bottom - top, row + radius);
            Arrays.fill(band, first * width, (last + 1) * width, (byte) 255);
        }
        var dots = dots(band, width, 0, bottom - top, gap, new DotScratch(), 140).stream()
                .map(dot -> new Dot(dot.x(), dot.y() + top, dot.right)).toList();
        DotNeighbors neighbors;
        if (PrintedRepeatGlyphPolicy.INDEX_WIDE_PAIRS) neighbors = new DotNeighbors(dots, gap);
        var result = new ArrayList<WideRepeat>();
        for (var a : dots) {
            if (PrintedRepeatGlyphPolicy.INDEX_WIDE_PAIRS) {
                for (int index = neighbors.first(a); index >= 0; index = neighbors.next()) {
                    var b = dots.get(index);
                    if (Math.abs(a.x - b.x) > gap * .2f || b.y - a.y < gap * .7f || b.y - a.y > gap * 1.3f)
                        continue;
                    float x = (a.x + b.x) * .5f, y = (a.y + b.y) * .5f, spacing = b.y - a.y;
                    if (Math.abs(y - (staffTop + staffBottom) * .5f) > gap * .48f) continue;
                    for (int side : new int[]{-1, 1}) {
                        var pair = bars(gray, width, height, x, y, spacing, gap, side);
                        var inner = repeatInner(pair, x, gap, 1.02f);
                        if (inner == null || repeatInner(pair, x, gap) != null
                                || !staffRails(gray, width, height, x, y, spacing, side)) continue;
                        var outer = pair.get(0).equals(inner) ? pair.get(1) : pair.get(0);
                        result.add(new WideRepeat(inner, outer, side > 0));
                    }
                }
            } else {
                for (var b : dots) {
                    if (Math.abs(a.x - b.x) > gap * .2f || b.y - a.y < gap * .7f || b.y - a.y > gap * 1.3f)
                        continue;
                    float x = (a.x + b.x) * .5f, y = (a.y + b.y) * .5f, spacing = b.y - a.y;
                    if (Math.abs(y - (staffTop + staffBottom) * .5f) > gap * .48f) continue;
                    for (int side : new int[]{-1, 1}) {
                        var pair = bars(gray, width, height, x, y, spacing, gap, side);
                        var inner = repeatInner(pair, x, gap, 1.02f);
                        if (inner == null || repeatInner(pair, x, gap) != null
                                || !staffRails(gray, width, height, x, y, spacing, side)) continue;
                        var outer = pair.get(0).equals(inner) ? pair.get(1) : pair.get(0);
                        result.add(new WideRepeat(inner, outer, side > 0));
                    }
                }
            }
        }
        return result;
    }

    private record DotPair(float x, float y, float spacing) {}

    /** Four independently printed dots distinguish a shared heavy/heavy repeat from a double bar. */
    static List<Float> sharedRepeatCenters(byte[] gray, int width, int height,
            float staffTop, float staffBottom, float gap) {
        if (gray == null || width <= 0 || height <= 0 || gray.length != (long) width * height
                || !Float.isFinite(gap) || gap < 6 || gap > Math.min(width, height) / 8f)
            return List.of();
        int top = Math.max(0, Math.round(staffTop - gap));
        int bottom = Math.min(height - 1, Math.round(staffBottom + gap));
        if (top >= bottom) return List.of();
        return sharedRepeatCenters(gray, width, height, (staffTop + staffBottom) * .5f, gap,
                dotsWithDarkCores(gray, width, top, bottom, gap, new DotScratch()), false);
    }

    private static List<Float> sharedRepeatCenters(byte[] gray, int width, int height,
            float middle, float gap, List<Dot> dots, boolean sharedMiddle) {
        var pairs = new ArrayList<DotPair>();
        for (var a : dots) {
            if (Math.abs(a.y - middle) > gap * 1.4f) continue;
            for (var b : dots) {
                if (!alignedDots(a, b, 1, gap)) continue;
                float y = (a.y + b.y) * .5f;
                if (Math.abs(y - middle) <= gap * .6f)
                    pairs.add(new DotPair((a.x + b.x) * .5f, y, b.y - a.y));
            }
        }
        var centers = new ArrayList<Float>();
        for (var left : pairs) {
            for (var right : pairs) {
                float spread = right.x - left.x;
                if (spread < gap * 1.8f || spread > gap * (sharedMiddle ? 4.75f : 3.4f)
                        || Math.abs(right.y - left.y) > gap * .22f
                        || Math.abs(right.spacing - left.spacing) > gap * .22f) continue;
                var leftRails = bars(gray, width, height, left.x, left.y, left.spacing, gap, 1);
                var rightRails = bars(gray, width, height, right.x, right.y, right.spacing, gap, -1);
                if (spread > gap * 3.4f) {
                    var middleBar = sharedThinHeavyThin(leftRails, rightRails, left, right, gap);
                    if (middleBar != null
                            && repeatDotStaff(gray, width, height, left, gap, false)
                            && repeatDotStaff(gray, width, height, right, gap, false)) {
                        float x = middleBar.center();
                        if (centers.stream().noneMatch(old -> Math.abs(old - x) < gap * .4f))
                            centers.add(x);
                    }
                    continue;
                }
                // A gray seam can fuse two black repeat rails in the ordinary mask.
                // Retry only when both dot pairs see the same broad connected band.
                boolean fused = fusedRepeatRails(leftRails, rightRails, gap);
                if (fused) {
                    leftRails = bars(gray, width, height, left.x, left.y, left.spacing, gap, 1, 90);
                    rightRails = bars(gray, width, height, right.x, right.y, right.spacing, gap, -1, 90);
                }
                if (leftRails.size() != 2 || rightRails.size() != 2) continue;
                var a = leftRails.get(0);
                var b = leftRails.get(1);
                if (Math.abs(a.center() - rightRails.get(0).center()) > gap * .2f
                        || Math.abs(b.center() - rightRails.get(1).center()) > gap * .2f
                        || a.width() < gap * .43f || b.width() < gap * .43f
                        || a.width() > gap * .88f || b.width() > gap * .88f
                        || Math.abs(a.width() - b.width()) > gap * .22f
                        || b.left - a.right - 1 < 1 || b.left - a.right - 1 > gap * .35f
                        || a.left - left.x < gap * .30f || right.x - b.right < gap * .30f)
                    continue;
                if (!repeatDotStaff(gray, width, height, left, gap, fused)
                        || !repeatDotStaff(gray, width, height, right, gap, fused)) continue;
                float x = (a.right + b.left) * .5f;
                if (centers.stream().noneMatch(old -> Math.abs(old - x) < gap * .4f))
                    centers.add(x);
            }
        }
        return centers;
    }

    /** Thin/heavy/thin engraving uses the same heavy bar for both repeat directions. */
    private static Bar sharedThinHeavyThin(List<Bar> fromLeft, List<Bar> fromRight,
            DotPair left, DotPair right, float gap) {
        var first = repeatInner(fromLeft, left.x, gap);
        var last = repeatInner(fromRight, right.x, gap);
        if (first == null || last == null || first.center() >= last.center()) return null;
        var middle = fromLeft.get(1);
        var opposite = fromRight.get(0);
        if (Math.abs(middle.center() - opposite.center()) > gap * .14f
                || middle.width() < gap * .43f || opposite.width() < gap * .43f
                || middle.left - first.right < gap * .45f
                || middle.left - first.right > gap * .95f
                || last.left - opposite.right < gap * .45f
                || last.left - opposite.right > gap * .95f
                || first.left - left.x < gap * .55f || first.left - left.x > gap * 1.3f
                || right.x - last.right < gap * .55f || right.x - last.right > gap * 1.3f)
            return null;
        return middle;
    }
    private static boolean repeatDotStaff(
            byte[] gray, int width, int height, DotPair pair, float gap, boolean fused) {
        return staffRails(gray, width, height, pair.x, pair.y, pair.spacing, 1)
                || staffRails(gray, width, height, pair.x, pair.y, pair.spacing, -1)
                || fused && (staffRails(gray, width, height, pair.x, pair.y, gap, 1)
                        || staffRails(gray, width, height, pair.x, pair.y, gap, -1));
    }

    private static boolean fusedRepeatRails(List<Bar> left, List<Bar> right, float gap) {
        if (left.size() != 1 || right.size() != 1) return false;
        var a = left.get(0);
        var b = right.get(0);
        return a.width() >= gap * 1.1f && a.width() <= gap * 1.9f
                && b.width() >= gap * 1.1f && b.width() <= gap * 1.9f
                && Math.abs(a.left - b.left) <= gap * .2f
                && Math.abs(a.right - b.right) <= gap * .2f;
    }

    static List<Mark> detect(
            byte[] gray,
            int width,
            int height,
            List<PlayingTechniqueDetector.Staff> staffs,
            List<MeasureRegion> measures) {
        return detect(gray, null, width, height, staffs, measures);
    }

    static List<Mark> detect(
            byte[] gray, byte[] source, int width, int height,
            List<PlayingTechniqueDetector.Staff> staffs, List<MeasureRegion> measures) {
        if (gray == null
                || width <= 0
                || height <= 0
                || gray.length != (long) width * height
                || staffs == null
                || measures == null) return List.of();
        var result = new ArrayList<Mark>();
        var scratch = new DotScratch();
        boolean sourceAvailable = source != null && source.length == gray.length;
        boolean paired = sourceAvailable && source != gray;
        var sourceScratch = paired ? new DotScratch() : null;
        var localStaffs = new ArrayList<LocalRepeatStaff>();
        for (var staff : staffs) {
            float gap = staff.gap();
            if (!Float.isFinite(gap) || gap < 5 || gap > Math.min(width, height) / 8f) continue;
            int top = Math.max(0, Math.round(staff.top() - gap));
            int bottom = Math.min(height - 1, Math.round(staff.bottom() + gap));
            if (bottom <= top) continue;
            StaffPitchTrack track = null;
            boolean checkedTrack = false;
            var dots = dotsWithDarkCores(gray, width, top, bottom, gap, scratch);
            for (float x : sharedRepeatCenters(gray, width, height,
                    (staff.top() + staff.bottom()) * .5f, gap, dots, true)) {
                int outgoing = boundary(measures, staff, x, true, width, height);
                int incoming = boundary(measures, staff, x, false, width, height);
                if (outgoing == incoming && outgoing > 0 && outgoing < measures.size()) {
                    result.add(new Mark(outgoing, true, x / width, staff.index(), staff.count()));
                    result.add(new Mark(outgoing, false, x / width, staff.index(), staff.count()));
                }
            }
            var neighbors = new DotNeighbors(dots, gap);
            for (var a : dots)
                for (int index = neighbors.first(a); index >= 0; index = neighbors.next()) {
                    var b = dots.get(index);
                    if (Math.abs(a.x - b.x) > gap * .2f
                            || b.y - a.y < gap * .7f
                            || b.y - a.y > gap * 1.3f) continue;
                    float cx = (a.x + b.x) * .5f, cy = (a.y + b.y) * .5f, measuredGap = b.y - a.y;
                    float midpointDistance = Math.abs(cy - (staff.top() + staff.bottom()) * .5f);
                    if (midpointDistance > gap * 2.3f) continue;
                    // Either flank can prove the staff rules for both bar sides.
                    boolean standardRails = staffRails(gray, width, height, cx, cy, measuredGap, -1)
                            || staffRails(gray, width, height, cx, cy, measuredGap, 1);
                    if (!standardRails && !paired) continue;
                    Mark mark = null;
                    for (int side = -1; side <= 1; side += 2) {
                        var pair = bars(gray, width, height, cx, cy, measuredGap, gap, side);
                        var inner = repeatInner(pair, cx, gap);
                        if (inner == null) continue;
                        boolean outgoing = side > 0;
                        int boundary = boundary(measures, staff, inner.center(), outgoing, width, height);
                        if (boundary < 0) continue;
                        if (!standardRails) {
                            var measure = measures.get(boundary - (outgoing ? 1 : 0));
                            float edge = (outgoing ? measure.right() : measure.left()) * width;
                            var outer = pair.get(outgoing ? 1 : 0);
                            if (Math.abs(inner.center() - edge) > gap * .75f
                                    || !corroboratesLocalRepeat(gray, source, width, height, a, b,
                                            inner, outer, side, gap, sourceScratch)) continue;
                        }
                        if (mark != null) {
                            mark = null;
                            break;
                        }
                        mark = new Mark(boundary, side > 0, inner.center() / width,
                                staff.index(), staff.count());
                    }
                    if (mark == null || result.contains(mark)) continue;
                    // A long slanted staff can place the repeat dots beyond the flat seed.
                    // Reassign only after the glyph and a local five-rule track agree.
                    if (midpointDistance > gap) {
                        if (!checkedTrack) {
                            track = StaffPitchTrack.detectForMeasures(
                                    gray, width, height, staff.top(), staff.bottom(), gap);
                            checkedTrack = true;
                        }
                        if (track == null || !track.activeAt(cx)) continue;
                        var local = track.at(cx);
                        if (Math.abs(cy - (local[0] - 2 * local[1])) > local[1] * .4f
                                || Math.abs(measuredGap - local[1]) > local[1] * .28f) continue;
                    }
                    result.add(mark);
                }
            if (sourceAvailable && (staff.count() > 1 || paired && !dots.isEmpty()))
                localStaffs.add(new LocalRepeatStaff(staff, dots));
            var slurredOpening = openingWithJoinedUpperDot(gray, width, height, staff, measures, dots);
            if (slurredOpening != null && result.stream().noneMatch(mark ->
                    mark.boundary == slurredOpening.boundary && !mark.outgoing
                            && mark.staffIndex == slurredOpening.staffIndex))
                result.add(slurredOpening);
        }
        var localCandidates = new ArrayList<LocalRepeat>();
        for (var row : localStaffs)
            recoverJoinedDots(gray, source, width, height, row.staff(), measures, row.dots(), result, localCandidates);
        for (var recovered : localCandidates) {
            var candidate = recovered.mark();
            if (result.stream().anyMatch(mark -> mark.boundary() == candidate.boundary()
                    && mark.staffCount() == candidate.staffCount())) continue;
            boolean matching = false, conflict = false;
            for (var evidence : localCandidates) {
                var other = evidence.mark();
                if (other.boundary() != candidate.boundary() || other.staffCount() != candidate.staffCount())
                    continue;
                if (other.outgoing() != candidate.outgoing()) conflict = true;
                else if (other.staffIndex() != candidate.staffIndex()
                        && Math.abs(other.x() - candidate.x()) * width <= recovered.gap() * .50f) matching = true;
            }
            if (!conflict && (recovered.isolatedDot() || matching)) result.add(candidate);
        }
        if (paired) recoverRegisteredOpenings(gray, source, width, height, staffs, measures, result);
        result.sort(Comparator.comparingInt(Mark::boundary).thenComparing(Mark::outgoing));
        return List.copyOf(result);
    }

    /** Recover joined dot cores at a two-staff opening with a corroborated divider. */
    private static void recoverRegisteredOpenings(byte[] prepared, byte[] source, int width, int height,
            List<PlayingTechniqueDetector.Staff> staffs, List<MeasureRegion> measures, List<Mark> result) {
        for (int i = 0; i < measures.size(); i++) {
            var bar = measures.get(i);
            if (i > 0) {
                var previous = measures.get(i - 1);
                if (bar.left() > previous.left() && bar.top() < previous.bottom()) continue;
            }
            final int boundary = i;
            if (result.stream().anyMatch(mark -> mark.boundary() == boundary)) continue;
            var rows = staffs.stream().filter(staff -> {
                float mid = (staff.top() + staff.bottom()) * .5f / height;
                return mid >= bar.top() && mid <= bar.bottom();
            }).sorted(Comparator.comparingInt(PlayingTechniqueDetector.Staff::index)).toList();
            if (rows.size() != 2 || rows.get(0).count() != 2 || rows.get(1).count() != 2
                    || rows.get(0).index() != 0 || rows.get(1).index() != 1) continue;
            var upper = rows.get(0);
            var lower = rows.get(1);
            float gap = (upper.gap() + lower.gap()) * .5f;
            if (gap < 8 || gap > 27 || Math.abs(upper.gap() - lower.gap()) > gap * .20f) continue;
            int edge = Math.round(bar.left() * width);
            int sample = edge + Math.round(gap * 2);
            if (sample + gap * 4 >= width || edge - gap * 3 < 0) continue;
            Bar opening = alignedOpening(prepared, source, width, height, upper, lower, gap, edge, sample);
            if (opening == null)
                opening = projectedOpening(prepared, source, width, height, edge,
                        Math.round(bar.right() * width), upper, lower, gap, null);
            if (opening == null) continue;
            for (var staff : rows) result.add(new Mark(boundary, false, opening.center() / width, staff.index(), 2));
        }
    }

    private static Bar alignedOpening(byte[] prepared, byte[] source, int width, int height,
            PlayingTechniqueDetector.Staff upper, PlayingTechniqueDetector.Staff lower,
            float gap, int edge, int sample) {
        var high = registeredOpeningRules(prepared, source, width, height, sample, upper);
        var low = registeredOpeningRules(prepared, source, width, height, sample, lower);
        if (high == null || low == null) return null;
        float from = high[0] + gap * .5f, to = low[0] - low[1] * 4 - gap * .5f;
        if (from < 0 || to >= height || to - from < gap * 1.75f || to - from > gap * 10) return null;
        float center = (from + to) * .5f, heightGap = (to - from) * .25f;
        Bar opening = Math.abs(upper.gap() - lower.gap()) <= gap * .15f
                ? registeredDivider(prepared, source, width, height, edge, center, heightGap, gap, high, low, false)
                : null;
        if (opening == null && Math.abs(high[1] - low[1]) <= gap * .15f)
            opening = registeredDivider(prepared, source, width, height, edge, center, heightGap,
                    (high[1] + low[1]) * .5f, high, low, true);
        return opening;
    }

    /** In the presence of shear, each staff has its own rail and dot extent.
     * A component crossing into playable ink must survive for ordinary head review. */
    record OpeningInk(float left, float right, float top, float bottom) {
        boolean owns(int minX, int maxX, float y) {
            return minX >= left && maxX <= right && y >= top && y <= bottom;
        }
    }

    static List<OpeningInk> openingInk(byte[] prepared, byte[] source, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs, List<MeasureRegion> bars) {
        if (prepared == null || source == null || prepared == source || w <= 0 || h <= 0
                || prepared.length != (long) w * h || source.length != prepared.length) return List.of();
        var ink = new ArrayList<OpeningInk>();
        for (int i = 1; i < staffs.size(); i++) {
            var upper = staffs.get(i - 1);
            var lower = staffs.get(i);
            if (upper.count() != 2 || upper.index() != 0 || lower.count() != 2 || lower.index() != 1) continue;
            float gap = (upper.gap() + lower.gap()) * .5f;
            if (gap < 8 || gap > 27 || Math.abs(upper.gap() - lower.gap()) > gap * .20f) continue;
            for (var bar : bars) {
                if (bar.top() * h > (upper.top() + upper.bottom()) * .5f
                        || bar.bottom() * h < (lower.top() + lower.bottom()) * .5f) continue;
                projectedOpening(prepared, source, w, h, Math.round(bar.left() * w),
                        Math.round(bar.right() * w), upper, lower, gap, ink);
                break;
            }
        }
        return ink;
    }

    /** A camera can shear the repeat and shift the playable edge into the key or dots.
     * Fit the heavy and thin rails together in the gutter, then require both dot pairs. */
    private static Bar projectedOpening(byte[] a, byte[] b, int w, int h, int edge, int right,
            PlayingTechniqueDetector.Staff upper, PlayingTechniqueDetector.Staff lower, float gap,
            List<OpeningInk> ink) {
        float inset = Math.min(2 * gap, (lower.top() - upper.bottom()) * .25f);
        int top = Math.round(upper.bottom() + inset), bottom = Math.round(lower.top() - inset);
        int left = edge - Math.round(3 * gap), stop = Math.min(right - Math.round(3 * gap), edge + Math.round(7 * gap));
        if (left < 0 || right > w || stop >= w || top < 0 || bottom >= h || bottom - top < 2 * gap
                || bottom - top > 10 * gap) return null;
        int count = 0;
        double[] positions = new double[bottom - top + 1], widths = new double[positions.length];
        double sy = 0, sx = 0, syy = 0, sxy = 0, distance = 0;
        for (int y = top; y <= bottom; y++) {
            int start = -1, outer = -1, end = -1;
            for (int x = left; x <= stop; x++) {
                int at = y * w + x;
                if ((a[at] & 255) < 145 && (b[at] & 255) < 145) {
                    if (start < 0) start = x;
                    continue;
                }
                if (start < 0) continue;
                int size = x - start;
                if (outer >= 0 && size >= gap * .12f && size <= gap * .40f
                        && start - end <= gap * .65f && start - end >= gap * .08f) {
                    positions[y - top] = (start + x - 1) * .5;
                    widths[y - top] = positions[y - top] - (outer + end - 1) * .5;
                    count++;
                    break;
                }
                outer = size >= gap * .44f && size <= gap ? start : -1;
                end = x;
                start = -1;
            }
        }
        if (count < .55f * (bottom - top + 1)) return null;
        double[] sorted = positions.clone();
        Arrays.sort(sorted);
        double median = sorted[sorted.length - 1 - count / 2];
        count = 0;
        for (int u = 0; u < positions.length; u++) {
            double v = positions[u];
            if (v == 0 || Math.abs(v - median) > gap * .65f) continue;
            sy += u;
            sx += v;
            syy += u * u;
            sxy += u * v;
            distance += widths[u];
            count++;
        }
        if (count < .55f * positions.length) return null;
        double slope = (count * sxy - sx * sy) / (count * syy - sy * sy);
        if (Math.abs(slope) > .10) return null;
        double intercept = (sx - slope * sy) / count;
        double offset = distance / count;
        int center = (int) Math.round(sx / count);
        OpeningInk first = null;
        for (var row : List.of(upper, lower)) {
            var frame = registeredOpeningRules(a, b, w, h, center, row);
            for (int direction = -1; frame == null && direction <= 1; direction += 2) {
                float shift = direction * gap;
                frame = registeredOpeningRules(a, b, w, h, center, new PlayingTechniqueDetector.Staff(
                        row.top() + shift, row.bottom() + shift, row.gap(), row.index(), row.count()));
            }
            if (frame == null || frame[0] - 4 * frame[1] < 0 || Math.round(frame[0]) >= h) return null;
            int rail = (int) Math.round(intercept + (frame[0] - 2 * frame[1] - top) * slope);
            int dots = rail + Math.round(.18f * frame[1]);
            if (dots < 0 || dots + 2 * frame[1] >= right) return null;
            int end = separatedDotEnd(a, b, w, dots, frame);
            if (end < 0 || edge > end + 1) return null;
            int solid = 0;
            for (int y = Math.round(frame[0] - 4 * frame[1]); y <= Math.round(frame[0]); y++) {
                double x = intercept + (y - top) * slope;
                int thin = (int) Math.round(x), thick = (int) Math.round(x - offset);
                if (thick < 0 || thin >= w) return null;
                int i = y * w + thin, k = y * w + thick;
                if ((a[i] & 255) < 145 && (b[i] & 255) < 145 && (a[k] & 255) < 145 && (b[k] & 255) < 145)
                    solid++;
            }
            if (solid < 3.6f * frame[1]) return null;
            if (ink != null) {
                var region = new OpeningInk(rail - (float) offset - .8f * frame[1], end + .35f * frame[1],
                        frame[0] - 6 * frame[1], frame[0] + 2 * frame[1]);
                if (first == null) first = region;
                else {
                    ink.add(first);
                    ink.add(region);
                }
            }
        }
        return new Bar(center, center);
    }




    /** The playable edge can already exclude every repeat dot. In that case look
     * behind it and require the rightmost dot to terminate at the playable edge. */
    private static Bar registeredDivider(byte[] prepared, byte[] source, int width, int height,
            int edge, float center, float heightGap, float gap, float[] high, float[] low, boolean trimmed) {
        float guessDot = edge + gap * (trimmed ? -.42f : .55f);
        var first = bars(prepared, width, height, guessDot, center, heightGap, gap, -1, 145);
        var second = bars(source, width, height, guessDot, center, heightGap, gap, -1, 145);
        var inner = repeatInner(first, guessDot, gap, .95f);
        var other = repeatInner(second, guessDot, gap, .95f);
        if (inner == null || other == null || Math.abs(inner.center() - edge) > gap * (trimmed ? 1.75f : .85f)
                || Math.abs(inner.center() - other.center()) > gap * .2f
                || Math.abs(first.get(0).center() - second.get(0).center()) > gap * .2f) return null;
        int rail = Math.max(inner.right(), other.right());
        int dotLeft = rail + Math.round(gap * .13f);
        if (trimmed) {
            int start = rail + 1, stop = rail + Math.round(gap * 1.7f);
            if (start + 2 * Math.max(high[1], low[1]) >= width || edge - rail < .8f * gap || high[0] - 4 * high[1] < 0
                    || low[0] >= height) return null;
            int a = separatedDotEnd(prepared, source, width, start, high);
            int b = separatedDotEnd(prepared, source, width, start, low);
            if (Math.abs(Math.max(a, b) + 1 - edge) > gap * .2f) return null;
            if (a >= 0 && b >= 0) return Math.abs(a - b) <= gap * .35f ? inner : null;
            return registeredOpeningDotPair(prepared, source, width, height, start, stop,
                    a < 0 ? high : low) ? inner : null;
        }
        int dotRight = edge + Math.round(gap * 1.65f);
        return registeredOpeningDotPair(prepared, source, width, height, dotLeft, dotRight, high)
                && registeredOpeningDotPair(prepared, source, width, height, dotLeft, dotRight, low) ? inner : null;
    }

    private static int separatedDotEnd(byte[] prepared, byte[] source, int width, int start, float[] frame) {
        float gap = frame[1];
        int end = OmrMeasurePostProcessor.printedDots(prepared, source, width, start,
                Math.round(frame[0] - 4 * gap), gap);
        if (end < 0) return -1;
        // Vertical ink running through both spaces belongs to a stroke, not two dots.
        int middle = Math.round(frame[0] - 2 * gap), radius = Math.round(.32f * gap);
        int joined = 0;
        for (int x = start + Math.round(.24f * gap); x <= end; x++) {
            int y = middle - radius;
            while (y <= middle + radius && (prepared[y * width + x] & 255) < 145
                    && (source[y * width + x] & 255) < 145) y++;
            if (y > middle + radius && ++joined >= .25f * gap) return -1;
        }
        return end;
    }

    private static float[] registeredOpeningRules(byte[] prepared, byte[] source, int width, int height, int x,
            PlayingTechniqueDetector.Staff staff) {
        var fit = PrintedDirectionStaff.printedRules(prepared, width, height, x, staff.bottom(), staff.gap());
        if (fit == null) return null;
        var other = PrintedDirectionStaff.printedRules(source, width, height, x, fit[0], fit[1]);
        if (other == null || Math.abs(fit[0] - other[0]) > staff.gap() * .18f
                || Math.abs(fit[1] - other[1]) > staff.gap() * .10f) return null;
        return fit;
    }

    private static boolean registeredOpeningDotPair(byte[] prepared, byte[] source, int width, int height,
            int left, int right, float[] frame) {
        float gap = frame[1], middle = frame[0] - 2 * gap;
        int top = Math.round(middle - 1.5f * gap), bottom = Math.round(middle + 1.5f * gap);
        if (top < 0 || bottom >= height || left < 0 || right >= width || right - left < gap) return false;
        int stride = right - left + 1, rows = bottom - top + 1;
        byte[] patch = new byte[stride * rows], raw = new byte[patch.length];
        for (int y = 0; y < rows; y++) {
            System.arraycopy(prepared, (top + y) * width + left, patch, y * stride, stride);
            System.arraycopy(source, (top + y) * width + left, raw, y * stride, stride);
        }
        var scratch = new DotScratch();
        for (int threshold : new int[]{30, 35, 48}) {
            var a = registeredCores(patch, stride, rows, middle - top, gap, threshold, scratch);
            var b = registeredCores(raw, stride, rows, middle - top, gap, threshold, scratch);
            if (a.size() == 2 && b.size() == 2
                    && Math.abs(a.get(0).x - b.get(0).x) <= gap * .15f
                    && Math.abs(a.get(1).x - b.get(1).x) <= gap * .15f
                    && Math.abs(a.get(0).y - b.get(0).y) <= gap * .15f
                    && Math.abs(a.get(1).y - b.get(1).y) <= gap * .15f) return true;
        }
        return false;
    }

    private static List<Dot> registeredCores(byte[] patch, int width, int rows, float middle, float gap,
            int threshold, DotScratch scratch) {
        var cores = dots(patch, width, 0, rows - 1, gap * 1.16f, scratch, threshold).stream()
                .filter(dot -> dot.x >= gap * .25f && dot.right < width - 1 && dot.x <= gap * 1.45f
                        && Math.abs(dot.y - middle) >= gap * .23f && Math.abs(dot.y - middle) <= gap * .90f)
                .sorted(Comparator.comparingDouble(Dot::y)).toList();
        if (cores.size() != 2) return List.of();
        var a = cores.get(0);
        var b = cores.get(1);
        float distance = b.y - a.y;
        return a.y < middle && b.y > middle && distance >= gap * .73f && distance <= gap * 1.42f
                && Math.abs(a.x - b.x) <= gap * .23f ? cores : List.of();
    }

    private record LocalRepeatStaff(PlayingTechniqueDetector.Staff staff, List<Dot> dots) {}

    private record LocalRepeat(Mark mark, float gap, boolean isolatedDot) {}

    /** Search only known interior boundaries left unresolved by the ordinary detector. */
    private static void recoverJoinedDots(byte[] prepared, byte[] source, int width, int height,
            PlayingTechniqueDetector.Staff staff, List<MeasureRegion> measures, List<Dot> dots,
            List<Mark> established, List<LocalRepeat> candidates) {
        boolean paired = source != prepared;
        float gap = staff.gap(), center = (staff.top() + staff.bottom()) * .5f;
        for (int cut = 1; cut < measures.size(); cut++) {
            var before = measures.get(cut - 1);
            var after = measures.get(cut);
            if (center < Math.max(before.top(), after.top()) * height
                    || center > Math.min(before.bottom(), after.bottom()) * height
                    || Math.abs(before.right() - after.left()) * width > gap * 1.2f) continue;
            int boundary = cut;
            if (established.stream().anyMatch(mark -> mark.boundary() == boundary
                    && mark.staffCount() == staff.count())) continue;
            float anchor = (before.right() + after.left()) * width * .5f;
            for (int side = -1; side <= 1; side += 2) {
                if (bars(prepared, width, height, anchor - side * gap * 1.55f,
                        center, gap, gap, side).size() < 2) continue;
                boolean outgoing = side > 0;
                var a = CaptionedRepeatEdge.find(prepared, width, height, anchor, center, gap, outgoing);
                if (a == null) continue;
                boolean isolated = dots.stream().anyMatch(dot -> Math.abs(dot.x() - a.dots().x()) <= gap * .3f
                        && Math.min(Math.abs(dot.y() - a.dots().upper()),
                                Math.abs(dot.y() - a.dots().lower())) <= gap * .34f);
                if (!isolated && staff.count() < 2) continue;
                var b = paired ? CaptionedRepeatEdge.find(source, width, height, anchor, center, gap, outgoing) : a;
                if (b == null || Math.abs(a.x() - b.x()) * width > gap * .23f
                        || Math.abs(a.dots().x() - b.dots().x()) > gap * .25f
                        || Math.abs(a.dots().upper() - b.dots().upper()) > gap * .25f
                        || Math.abs(a.dots().lower() - b.dots().lower()) > gap * .25f) continue;
                var inner = fullHeightRepeat(prepared, width, height, a, gap, side);
                var original = paired ? fullHeightRepeat(source, width, height, b, gap, side) : inner;
                if (inner == null || original == null || Math.abs(inner.center() - original.center()) > gap * .22f
                        || boundary(measures, staff, inner.center(), outgoing, width, height) != cut
                        || boundary(measures, staff, original.center(), outgoing, width, height) != cut) continue;
                var mark = new Mark(cut, outgoing, inner.center() / width, staff.index(), staff.count());
                candidates.add(new LocalRepeat(mark, gap, paired && isolated));
            }
        }
    }

    private static Bar fullHeightRepeat(byte[] ink, int width, int height, CaptionedRepeatEdge.Witness proof,
            float gap, int side) {
        float dotColumn = proof.dots().x(), measuredGap = proof.dots().gap();
        // A one-pixel phase error can change the apparent width of the thin stroke.
        // Refit locally and keep the ordinary width and staff-rail requirements.
        float tolerance = Math.min(1.25f, gap * .08f);
        float[] spacings = {measuredGap, gap, gap + tolerance, gap - tolerance};
        for (float center : new float[] {proof.dots().center(), proof.staffCenter()}) {
            for (float phase : new float[] {center, center + tolerance, center - tolerance}) {
                for (float spacing : spacings) {
                    var pair = bars(ink, width, height, dotColumn, phase, spacing, gap, side);
                    var inner = repeatInner(pair, dotColumn, gap);
                    if (inner == null) continue;
                    var outer = pair.get(side > 0 ? 1 : 0);
                    float seam = (Math.min(inner.right(), outer.right()) + Math.max(inner.left(), outer.left())) * .5f;
                    if (Math.abs(seam - proof.x() * width) > gap * .30f) continue;
                    if (staffRails(ink, width, height, dotColumn, phase, spacing, -1)
                            || staffRails(ink, width, height, dotColumn, phase, spacing, 1)) return inner;
                }
            }
        }
        return null;
    }

    private static boolean corroboratesLocalRepeat(byte[] prepared, byte[] source, int width, int height,
            Dot upper, Dot lower, Bar inner, Bar outer, int side, float gap, DotScratch scratch) {
        float cx = (upper.x + lower.x) * .5f, cy = (upper.y + lower.y) * .5f;
        float dotGap = lower.y - upper.y;
        // The prepared plane already supplies a thin and heavy bar. Look for the
        // same two cores in the original without letting dark paper join them.
        boolean sourcePair = false;
        for (int tone : new int[]{170, 135, 105}) {
            var pair = bars(source, width, height, cx, cy, dotGap, gap, side, tone);
            var sourceInner = repeatInner(pair, cx, gap);
            if (sourceInner != null && Math.abs(sourceInner.center() - inner.center()) <= gap * .18f
                    && Math.abs(pair.get(side > 0 ? 1 : 0).center() - outer.center()) <= gap * .18f) {
                sourcePair = true;
                break;
            }
        }
        if (!sourcePair || !sourceRepeatDots(source, width, height, upper, lower, gap, scratch)) return false;

        // The ordinary flank test assumes straight, long, clear rules. Fit five
        // local rules beside the proved outer shaft on both exposures instead.
        float x = outer.center() + side * gap * .35f;
        float bottom = cy + dotGap * 2;
        var normalized = PrintedDirectionStaff.printedRules(prepared, width, height, x, bottom, gap);
        var original = PrintedDirectionStaff.printedRules(source, width, height, x, bottom, gap);
        return normalized != null && original != null
                && Math.abs(normalized[0] - original[0]) <= gap * .22f
                && Math.abs(normalized[1] - original[1]) <= gap * .08f
                && dotsMatchStaff(cy, dotGap, normalized) && dotsMatchStaff(cy, dotGap, original);
    }

    private static boolean dotsMatchStaff(float center, float gap, float[] staff) {
        return Math.abs(center - (staff[0] - 2 * staff[1])) <= staff[1] * .30f
                && Math.abs(gap - staff[1]) <= staff[1] * .22f;
    }

    private static boolean sourceRepeatDots(byte[] source, int width, int height, Dot upper, Dot lower,
            float gap, DotScratch scratch) {
        int pad = Math.round(gap * .65f);
        int left = Math.round(Math.min(upper.x, lower.x)) - pad;
        int right = Math.round(Math.max(upper.x, lower.x)) + pad;
        int top = Math.round(upper.y) - pad, bottom = Math.round(lower.y) + pad;
        if (left < 0 || right >= width || top < 0 || bottom >= height) return false;
        int w = right - left + 1, h = bottom - top + 1;
        byte[] crop = new byte[w * h];
        for (int row = 0; row < h; row++)
            System.arraycopy(source, (top + row) * width + left, crop, row * w, w);
        boolean first = false, second = false;
        float tolerance = gap * .22f;
        for (var dot : dots(crop, w, 0, h - 1, gap, scratch, 140)) {
            float x = left + dot.x, y = top + dot.y;
            first |= Math.abs(x - upper.x) <= tolerance && Math.abs(y - upper.y) <= tolerance;
            second |= Math.abs(x - lower.x) <= tolerance && Math.abs(y - lower.y) <= tolerance;
        }
        return first && second;
    }

    /** Right edge of the ink paired with an already proved incoming bar. */
    static int incomingInkRight(byte[] gray, int width, int height, Mark mark,
            PlayingTechniqueDetector.Staff staff) {
        float gap = staff.gap();
        float axis = mark.x() * width;
        int top = Math.max(0, Math.round(staff.top() - gap));
        int bottom = Math.min(height - 1, Math.round(staff.bottom() + gap));
        var dots = dotsWithDarkCores(gray, width, top, bottom, gap, new DotScratch());
        int edge = -1;
        for (var a : dots) {
            if (a.x < axis || a.x > axis + gap * 1.5f) continue;
            for (var b : dots) {
                if (!alignedDots(a, b, 1, gap)) continue;
                float cy = (a.y + b.y) * .5f;
                if (Math.abs(cy - (staff.top() + staff.bottom()) * .5f) > gap * .45f) continue;
                float cx = (a.x + b.x) * .5f;
                var inner = repeatInner(bars(gray, width, height, cx, cy, b.y - a.y, gap, -1), cx, gap);
                if (inner == null || Math.abs(axis - inner.center()) > gap * .20f) continue;
                int right = Math.max(a.right, b.right);
                if (edge >= 0 && Math.abs(edge - right) > gap * .25f) return -1;
                edge = Math.max(edge, right);
            }
        }
        return edge;
    }

    /** A slur can touch the upper dot immediately after a narrow opening measure. */
    private static Mark openingWithJoinedUpperDot(
            byte[] gray, int width, int height, PlayingTechniqueDetector.Staff staff,
            List<MeasureRegion> measures, List<Dot> dots) {
        if (measures.size() < 2) return null;
        var first = measures.get(0);
        var following = measures.get(1);
        float gap = staff.gap(), middle = (staff.top() + staff.bottom()) * .5f;
        if (middle < first.top() * height || middle > first.bottom() * height
                || Math.abs(following.top() - first.top()) * height > gap
                || first.right() - first.left() > (following.right() - following.left()) * .4f)
            return null;
        float leadingBar = following.left() * width;
        for (var lower : dots) {
            float offset = lower.y - middle;
            if (offset < gap * .3f || offset > gap * .72f
                    || lower.x - leadingBar < gap * .4f || lower.x - leadingBar > gap * 1.2f)
                continue;
            float y = lower.y - gap * .5f;
            var pair = bars(gray, width, height, lower.x, y, gap, gap, -1);
            if (pair.size() != 2) continue;
            var outer = pair.get(0);
            var inner = pair.get(1);
            if (inner.width() > gap * .35f || outer.width() < Math.max(2, inner.width() * 1.5f)
                    || outer.width() > gap * .85f || Math.abs(inner.center() - leadingBar) > gap * .4f
                    || !staffRails(gray, width, height, lower.x, y, gap, -1)
                    || !staffRails(gray, width, height, lower.x, y, gap, 1)
                    || !joinedDotCrown(gray, width, height, lower, gap)) continue;
            return new Mark(1, false, inner.center() / width, staff.index(), staff.count());
        }
        return null;
    }

    /** Corroborate the unobstructed part of the upper dot against the isolated lower dot. */
    private static boolean joinedDotCrown(byte[] gray, int width, int height, Dot lower, float gap) {
        int x = Math.round(lower.x);
        int lowerTop = Math.round(lower.y - gap * .12f);
        int upperTop = lowerTop - Math.round(gap);
        int radius = Math.max(2, Math.round(gap * .22f));
        int rows = Math.max(2, Math.round(gap * .22f));
        int bridgeRow = upperTop + Math.round(gap * .38f);
        if (x - radius - 1 < 0 || x + radius + 2 >= width || upperTop < 1
                || lowerTop + rows > height || bridgeRow >= height
                || (gray[bridgeRow * width + x + radius + 2] & 255) >= 140) return false;
        int overlap = 0, union = 0;
        for (int row = 0; row < rows; row++) {
            int upper = (upperTop + row) * width + x;
            int bottom = (lowerTop + row) * width + x;
            if ((gray[upper - radius - 1] & 255) < 170
                    || (gray[upper + radius + 1] & 255) < 170) return false;
            for (int dx = -radius; dx <= radius; dx++) {
                boolean a = (gray[upper + dx] & 255) < 140;
                boolean b = (gray[bottom + dx] & 255) < 140;
                if (a && b) overlap++;
                if (a || b) union++;
            }
        }
        return overlap >= gap * gap * .052f && overlap >= union * .73f;
    }

    /** Merge nearby column buckets in the original dot order. */
    private static final class DotNeighbors {
        private final int[] heads, links;
        private final double bucketWidth;
        private int left, center, right;

        DotNeighbors(List<Dot> dots, float gap) {
            bucketWidth = 2d * (gap * .2f);
            int lastBucket = 0;
            if (dots.size() >= 32) {
                for (Dot dot : dots) lastBucket = Math.max(lastBucket, bucket(dot));
            }
            // Small or very sparse inputs cost less to scan than to index.
            if (dots.size() < 32 || lastBucket >= 8L * dots.size()) {
                heads = null;
                links = null;
                right = dots.size();
                return;
            }
            heads = new int[lastBucket + 2];
            Arrays.fill(heads, -1);
            links = new int[dots.size()];
            for (int i = dots.size() - 1; i >= 0; i--) {
                int b = bucket(dots.get(i));
                links[i] = heads[b];
                heads[b] = i;
            }
        }

        private int bucket(Dot dot) {
            return (int) (dot.x / bucketWidth);
        }

        int first(Dot dot) {
            if (heads == null) {
                center = 0;
            } else {
                int b = bucket(dot);
                left = b == 0 ? -1 : heads[b - 1];
                center = heads[b];
                right = heads[b + 1];
            }
            return next();
        }

        int next() {
            if (heads == null) return center < right ? center++ : -1;
            int index = center;
            if (left >= 0 && (index < 0 || left < index)) index = left;
            if (right >= 0 && (index < 0 || right < index)) index = right;
            if (index >= 0) {
                if (index == left) left = links[index];
                else if (index == center) center = links[index];
                else right = links[index];
            }
            return index;
        }
    }

    private static Bar repeatInner(List<Bar> pair, float center, float gap) {
        if (PrintedRepeatGlyphPolicy.DELEGATE_DEFAULT_RAIL_LIMIT)
            return repeatInner(pair, center, gap, .85f);
        if (pair.size() != 2) return null;
        Bar first = pair.get(0), second = pair.get(1);
        boolean firstIsInner = Math.abs(first.center() - center) <= Math.abs(second.center() - center);
        Bar inner = firstIsInner ? first : second;
        Bar outer = firstIsInner ? second : first;
        if (inner.width() > gap * .35f
                || outer.width() < Math.max(2, inner.width() * 1.5f)
                || outer.width() > gap * .85f) return null;
        return inner;
    }

    private static Bar repeatInner(List<Bar> pair, float center, float gap, float maxOuterWidth) {
        if (pair.size() != 2) return null;
        Bar first = pair.get(0), second = pair.get(1);
        boolean firstIsInner = Math.abs(first.center() - center) <= Math.abs(second.center() - center);
        Bar inner = firstIsInner ? first : second;
        Bar outer = firstIsInner ? second : first;
        if (inner.width() > gap * .35f
                || outer.width() < Math.max(2, inner.width() * 1.5f)
                || outer.width() > gap * maxOuterWidth) return null;
        return inner;
    }

    /** Exclude the actual repeat dots before assigning durations to adjacent chords.
     * A genuine augmentation dot farther left keeps its own engraving slot. */
    static boolean outgoingDot(byte[] ink, int w, int h, float x, float y, float gap) {
        if (ink == null || ink.length != (long) w * h || !(gap >= 5) || gap > Math.min(w,h)/8f
                || x < gap || x >= w - gap || y < 2 * gap || y >= h - 2 * gap) return false;
        int cx = Math.round(x);
        int flank = Math.round(gap * .36f);
        for (int side : new int[] {-1, 1}) {
            int other = Math.round(y + side * gap);
            int at = other * w + cx;
            if ((ink[at] & 255) >= 140 || (ink[at - flank] & 255) < 170 || (ink[at + flank] & 255) < 170)
                continue;
            float middle = (y + other) * .5f;
            var pair = bars(ink, w, h, x, middle, gap, gap, 1);
            // Blur can fill the narrow slit. Only retry a single broad stroke
            // and still require separate thin and heavy cores plus staff lines.
            if (pair.size() == 1 && pair.get(0).width() >= gap * 1.1f
                    && pair.get(0).width() <= gap * 1.9f)
                pair = bars(ink, w, h, x, middle, gap, gap, 1, 140);
            var inner = repeatInner(pair, x, gap);
            if (inner == null) continue;
            if (inner.center() - x >= gap * 1.1f) {
                // On broad strokes the center can be too far even though the
                // near edge is in range. Require both rails through both spaces.
                int top = Math.round(middle - 2 * gap), bottom = Math.round(middle + 2 * gap);
                if (inner.left() - x >= gap * 1.1f || inner.center() - x >= gap * 1.2f
                        || !reachesBothSpaces(ink, w, inner, top, bottom, gap)
                        || !reachesBothSpaces(ink, w, pair.get(1), top, bottom, gap)) continue;
            }
            if (staffRails(ink, w, h, x, middle, gap, 1)
                    || staffRails(ink, w, h, x, middle, gap, 1,
                            Math.round(gap * .4f), Math.round(gap * 1.25f))) return true;
        }
        return CaptionedRepeatEdge.closingDot(ink, w, h, x, y, y - gap*.5f, gap)
                || CaptionedRepeatEdge.closingDot(ink, w, h, x, y, y + gap*.5f, gap);
    }

    private static boolean staffRails(
            byte[] gray, int width, int height, float cx, float cy, float gap, int barSide) {
        if (staffRails(gray, width, height, cx, cy, gap, barSide,
                Math.round(gap * 2), Math.round(gap * 6))) return true;

        // At a system edge, a slur or note can cover the distant rail samples.
        // Restrict the near-flank proof to a complete pair with blank exterior.
        var terminalBars = bars(gray, width, height, cx, cy, gap, gap, barSide);
        Bar inner = repeatInner(terminalBars, cx, gap);
        if (inner == null) return false;
        Bar outer = terminalBars.get(barSide > 0 ? 1 : 0);

        int edge = barSide > 0 ? outer.right() : outer.left();
        int begin = Math.round(gap * .65f), end = Math.round(gap * 1.65f);
        if (edge + barSide * end < 0 || edge + barSide * end >= width
                || cy - 2 * gap - 3 < 0 || cy + 2 * gap + 3 >= height) return false;
        for (int line = -2; line <= 2; line++) {
            int y = Math.round(cy + line * gap);
            int ink = 0;
            for (int offset = begin; offset <= end; offset++) {
                int x = edge + barSide * offset;
                for (int py = y - 2; py <= y + 2; py++)
                    if ((gray[py * width + x] & 255) < 180) ink++;
            }
            if (ink > (end - begin + 1) * .3f) return false;
        }
        return staffRails(gray, width, height, cx, cy, gap, barSide,
                Math.round(gap * .70f), Math.round(gap * 2.5f));
    }

    private static boolean staffRails(
            byte[] gray, int width, int height, float cx, float cy, float gap, int barSide,
            int firstStep, int lastStep) {
        int flank = Math.max(2, Math.round(gap * .3f)), band = Math.max(1, Math.round(gap * .2f));
        int samples = lastStep - firstStep + 1;
        if (samples < 8) return false;
        int xStart = Math.round(cx - barSide * firstStep);
        int xEnd = Math.round(cx - barSide * lastStep);
        if (Math.min(xStart, xEnd) < 0 || Math.max(xStart, xEnd) >= width) return false;
        int minimum = (int) Math.ceil(samples * .64f);
        int required = (int) Math.ceil(samples * .7f);
        int cap = (int) Math.ceil(samples * .85f);
        int weak = 0, support = 0;
        int flankOffset = flank * width;
        for (int line = 0; line < 5; line++) {
            int center = Math.round(cy + (line - 2) * gap);
            if (center - band - flank < 0 || center + band + flank >= height) return false;
            int hits = 0;
            int low = (center - band) * width, high = (center + band) * width;
            for (int dx = firstStep; dx <= lastStep && hits < cap; dx++) {
                if (hits + lastStep - dx + 1 < minimum) return false;
                int x = Math.round(cx - barSide * dx);
                for (int p = low + x; p <= high + x; p += width) {
                    int tone = gray[p] & 255;
                    if (tone < 220
                            && (gray[p - flankOffset] & 255) > tone + 15
                            && (gray[p + flankOffset] & 255) > tone + 15) {
                        hits++;
                        break;
                    }
                }
            }
            if (hits < minimum || hits < required && ++weak > 1) return false;
            support += hits;
        }
        // One faded rule can still belong to a staff with four well-supported neighbors.
        return weak == 0 || support >= 5 * samples * .77f;
    }

    static int boundary(
            List<MeasureRegion> measures,
            PlayingTechniqueDetector.Staff staff,
            float x,
            boolean outgoing,
            int width,
            int height) {
        int chosen = -1;
        float nearest = Float.MAX_VALUE;
        float center = (staff.top() + staff.bottom()) * .5f / height;
        for (int i = 0; i < measures.size(); i++) {
            var m = measures.get(i);
            if (center < m.top() - staff.gap() / height
                    || center > m.bottom() + staff.gap() / height) continue;
            float distance = Math.abs(x - (outgoing ? m.right() : m.left()) * width);
            // Expanded silent bars share a rectangle; outgoing belongs to the last logical bar.
            if (distance < nearest || outgoing && distance == nearest) {
                nearest = distance;
                chosen = i + (outgoing ? 1 : 0);
            }
        }
        return nearest <= staff.gap() * 2.5f ? chosen : -1;
    }

    private static ArrayList<Bar> bars(
            byte[] gray,
            int width,
            int height,
            float cx,
            float cy,
            float measuredGap,
            float gap,
            int side) {
        return bars(gray, width, height, cx, cy, measuredGap, gap, side, 170);
    }

    private static ArrayList<Bar> bars(
            byte[] gray, int width, int height, float cx, float cy,
            float measuredGap, float gap, int side, int dark) {
        var result = new ArrayList<Bar>();
        int start = -1;
        int left = Math.max(0, Math.round(cx - gap * 2.5f)),
                right = Math.min(width - 1, Math.round(cx + gap * 2.5f));
        int top = Math.round(cy - 2 * measuredGap), bottom = Math.round(cy + 2 * measuredGap);
        if (top < 0 || bottom >= height) return result;
        int required = (int) Math.ceil((bottom - top + 1) * .8f);
        for (int x = left; x <= right + 1; x++) {
            boolean solid = false;
            if (x <= right && (x - cx) * side > gap * .35f) {
                int needed = required;
                for (int y = top, at = y * width + x;
                        needed > 0 && needed <= bottom - y + 1;
                        y++, at += width) {
                    if ((gray[at] & 255) < dark) needed--;
                }
                solid = needed == 0;
            }
            if (solid && start < 0) start = x;
            if (!solid && start >= 0) {
                result.add(new Bar(start, x - 1));
                start = -1;
            }
        }
        if (dark == 170) joinFadedOuterBar(gray, width, top, bottom, gap, side, result);
        if (result.size() == 2) {
            Bar inner = result.get(side > 0 ? 0 : 1), outer = result.get(side > 0 ? 1 : 0);
            if (!reachesBothSpaces(gray, width, inner, top, bottom, measuredGap)
                    && (!reachesBothSpaces(gray, width, outer, top, bottom, measuredGap)
                            || interveningHead(gray, width, top, bottom, measuredGap, inner, outer, side)))
                result.clear();
        }
        return result;
    }

    /** A dotted chord followed by a flagged note can mimic dots, a thin rail and a heavy bar.
     * When the inner stroke stops short, check for a filled head between the alleged rails. */
    private static boolean interveningHead(byte[] gray, int width, int top, int bottom, float gap,
            Bar inner, Bar outer, int side) {
        int edge = side > 0 ? inner.right() : inner.left();
        int space = side > 0 ? outer.left() - edge - 1 : edge - outer.right() - 1;
        if (space < .9f * gap) return false;
        int reach = Math.round(.72f * gap), required = (int) Math.ceil(.5f * gap);
        for (int end : new int[] {top, bottom}) {
            int filled = 0;
            for (int offset = 1; offset < 1.45f * gap; offset++) {
                if (Math.abs(offset - Math.round(offset / gap) * gap) < .18f * gap) continue;
                int y = end == top ? top + offset : bottom - offset;
                int ink = 0;
                for (int dx = 1; dx <= reach; dx++)
                    if ((gray[y * width + edge + side * dx] & 255) < 150) ink++;
                if (ink >= required && ++filled >= .3f * gap) return true;
            }
        }
        return false;
    }

    private static boolean reachesBothSpaces(
            byte[] gray, int width, Bar bar, int top, int bottom, float measuredGap) {
        int near = Math.max(1, (int) Math.ceil(measuredGap * .24f));
        int far = Math.max(near + 1, (int) Math.floor(measuredGap * .47f));
        return reachesSpace(gray, width, bar, top + near, top + far)
                && reachesSpace(gray, width, bar, bottom - far, bottom - near);
    }

    private static boolean reachesSpace(byte[] gray, int width, Bar bar, int first, int last) {
        int rows = 0;
        for (int y = first; y <= last; y++) {
            for (int x = bar.left(); x <= bar.right(); x++) {
                if ((gray[y * width + x] & 255) >= 196) continue;
                if (++rows == 2) return true;
                break;
            }
        }
        return false;
    }

    /** A washed stripe inside the thick bar can split its dark core into two thin bands. */
    private static void joinFadedOuterBar(
            byte[] gray, int width, int top, int bottom, float gap, int side, List<Bar> bars) {
        if (bars.size() != 3) return;
        int outer = side < 0 ? 0 : 1;
        var left = bars.get(outer);
        var right = bars.get(outer + 1);
        int seam = right.left - left.right - 1;
        if (seam < 1 || seam > gap * .22f || right.right - left.left + 1 > gap * .85f)
            return;
        int required = (int) Math.ceil((bottom - top + 1) * .8f);
        for (int x = left.right + 1; x < right.left; x++) {
            int ink = 0;
            for (int y = top; y <= bottom; y++)
                if ((gray[y * width + x] & 255) < 195) ink++;
            if (ink < required) return;
        }
        bars.set(outer, new Bar(left.left, right.right));
        bars.remove(outer + 1);
    }

    private static List<Dot> dotsWithDarkCores(
            byte[] gray, int width, int top, int bottom, float gap, DotScratch scratch) {
        var visible = dots(gray, width, top, bottom, gap, scratch, 140);
        if (visible.isEmpty()) return visible;
        var result = new ArrayList<>(visible);
        // A shaded staff rule can join one dot to the bar in the ordinary mask. Recover
        // only a compact dark core beside an independently visible dot in the pair.
        float staffMiddle = (top + bottom) * .5f;
        int radius = Math.round(gap * .65f);
        int size = radius * 2 + 1;
        byte[] patch = new byte[size * size];
        var coreScratch = new DotScratch();
        for (var dot : visible) {
            if (Math.abs(dot.y - staffMiddle) > gap * 1.65f) continue;
            int left = Math.round(dot.x) - radius;
            if (left < 0 || left + size > width) continue;
            for (int direction = -1; direction <= 1; direction += 2) {
                int side = direction;
                if (result.stream().anyMatch(other -> alignedDots(dot, other, side, gap))) continue;
                int first = Math.round(dot.y + direction * gap) - radius;
                if (first < top || first + size - 1 > bottom) continue;
                for (int y = 0; y < size; y++)
                    System.arraycopy(gray, (first + y) * width + left, patch, y * size, size);
                for (int threshold : JOINED_DOT_CORE_THRESHOLDS) {
                    int before = result.size();
                    for (var core : dots(patch, size, 0, size - 1, gap, coreScratch, threshold)) {
                        if (Math.abs(core.x - radius) > gap * .3f) continue;
                        float x = left + core.x, y = first + core.y;
                        var mate = new Dot(x, y, left + core.right);
                        if (alignedDots(dot, mate, direction, gap)) result.add(mate);
                    }
                    if (result.size() != before) break;
                }
            }
        }
        return result;
    }

    private static boolean alignedDots(Dot dot, Dot other, int direction, float gap) {
        float space = (other.y - dot.y) * direction;
        return Math.abs(dot.x - other.x) <= gap * .2f && space >= gap * .7f && space <= gap * 1.3f;
    }

    private static List<Dot> dots(
            byte[] gray, int width, int top, int bottom, float gap, DotScratch scratch, int threshold) {
        int rows = bottom - top + 1, offset = top * width;
        int bandSize = width * rows;
        if (scratch.seen == null || scratch.seen.length < bandSize)
            scratch.seen = new boolean[bandSize];
        else Arrays.fill(scratch.seen, 0, bandSize, false);
        if (scratch.queue == null) scratch.queue = new int[Math.min(256, bandSize)];
        boolean[] seen = scratch.seen;
        int[] queue = scratch.queue;
        var result = new ArrayList<Dot>();
        for (int seed = 0; seed < bandSize; seed++) {
            if ((gray[offset + seed] & 255) >= threshold) {
                if (PackedRasterBytes.PREFER_PACKED_REPEAT_DOT_SCAN
                        && threshold == 140 && seed <= bandSize - Long.BYTES) {
                    long tones = PackedRasterBytes.readLittleEndian(gray, offset + seed);
                    if ((((tones | HIGH_BITS) - DOT_BIAS) & tones & HIGH_BITS) == HIGH_BITS)
                        seed += Long.BYTES - 1;
                }
                continue;
            }
            if (seen[seed]) continue;
            int take = 0, queued = 1, size = 0, left = width, right = -1;
            int first = seed / width, last = first;
            long sx = 0, sy = 0;
            queue[0] = seed;
            seen[seed] = true;
            while (take < queued) {
                int at = queue[take++], y = at / width, row = y * width;
                int runLeft = at - row, runRight = runLeft;
                while (runLeft > 0 && !seen[row + runLeft - 1]
                        && (gray[offset + row + runLeft - 1] & 255) < threshold) runLeft--;
                while (runRight + 1 < width && !seen[row + runRight + 1]
                        && (gray[offset + row + runRight + 1] & 255) < threshold) runRight++;
                Arrays.fill(seen, row + runLeft, row + runRight + 1, true);
                int count = runRight - runLeft + 1;
                size += count;
                sx += ((long) runLeft + runRight) * count / 2;
                sy += (long) y * count;
                left = Math.min(left, runLeft);
                right = Math.max(right, runRight);
                last = Math.max(last, y);
                int firstNeighbor = Math.max(0, runLeft - 1);
                int lastNeighbor = Math.min(width - 1, runRight + 1);
                for (int step = -1; step <= 1; step += 2) {
                    if (y + step < 0 || y + step >= rows) continue;
                    int neighbor = row + step * width;
                    int end = neighbor + lastNeighbor;
                    for (int next = neighbor + firstNeighbor; next <= end; next++) {
                        if (seen[next] || (gray[offset + next] & 255) >= threshold) continue;
                        seen[next] = true;
                        if (queued == queue.length)
                            scratch.queue = queue =
                                    Arrays.copyOf(queue, queued + Math.min(queued, bandSize - queued));
                        queue[queued++] = next;
                        while (next < end && !seen[next + 1]
                                && (gray[offset + next + 1] & 255) < threshold) next++;
                    }
                }
            }
            int w = right - left + 1, h = last - first + 1;
            if (first == 0
                    || last == rows - 1
                    || w < gap * .15f
                    || w > gap * .7f
                    || h < gap * .15f
                    || h > gap * .7f
                    || w / (float) h < .5f
                    || w / (float) h > 2
                    || size < w * h * .5f) continue;
            result.add(new Dot(sx / (float) size, top + sy / (float) size, right));
        }
        return result;
    }
}
