// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/** Converts the segmentation model's semantic pixel labels into the measure rectangles used by the viewer. */
final class OmrMeasurePostProcessor {
    static final byte STEM_OR_REST = 1;
    static final byte NOTEHEAD = 2;
    static final byte CLEF_OR_KEY = 3;
    static final byte STAFF = 4;
    static final byte SYMBOL = 5;

    /** Upper violin writing can place a head this far beyond the five staff lines. */
    static final float MAX_HEAD_LEDGER_GAPS = 6.75f;

    /** Faint scanned barlines are commonly mid-gray after PDF rendering. */
    static final int RAW_BARLINE_DARK = 205;

    /** Two staves in one grand staff are close; consecutive compact violin systems are not. */
    private static final float MAX_GRAND_STAFF_SEPARATION_GAPS = 6.75f;

    /** A printed bracket/shared barline is stronger evidence than whitespace. Duet and orchestral
     * layouts can leave a wider gap between connected staves than a compact grand staff does. */
    static final float MAX_CONNECTED_STAFF_SEPARATION_GAPS = 16f;
    // An ensemble voice can be isolated by a lyric line while sharing its interior bar columns.
    private static final float MAX_ALIGNED_CONNECTED_STAFF_SEPARATION_GAPS = 18f;
    private static final float MAX_MULTIPLE_RULE_STAFF_SEPARATION_GAPS = 80f;


    private OmrMeasurePostProcessor() {}

    static List<MeasureRegion> process(byte[] labels, int width, int height) {
        return process(labels, null, width, height);
    }

    static List<MeasureRegion> process(byte[] labels, byte[] gray, int width, int height) {
        return process(labels, gray, width, height, labels);
    }

    /** Reframe playable headers without reclassifying numeral stems as barlines.
     * Geometry keeps the original segmentation; only header trimming uses the cleaned labels. */
    static List<MeasureRegion> process(
            byte[] labels, byte[] gray, int width, int height, byte[] headerLabels) {
        return process(labels, gray, width, height, headerLabels, null);
    }

    static List<MeasureRegion> process(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            byte[] headerLabels,
            SelectedMeasureOrigins origins) {
        if (labels == null || headerLabels == null || headerLabels.length != labels.length)
            return List.of();
        return detectSystems(labels, gray, width, height, origins).measures(headerLabels, origins);
    }

    static StaffSystems detectSystems(
            byte[] labels, byte[] gray, int width, int height, SelectedMeasureOrigins origins) {
        return detectSystems(labels, gray, gray, width, height, origins);
    }

    static StaffSystems detectSystems(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            SelectedMeasureOrigins origins) {
        if (labels == null || width <= 0 || height <= 0 || labels.length != width * height)
            return new StaffSystems(List.of(), null, width, height);
        if (gray != null && gray.length != labels.length) gray = null;
        if (origins != null) origins.begin(labels, gray, width, height);
        List<StaffRun> staffs = findStaffs(labels, gray, source, width, height, origins);
        if (source != gray && source != null && source.length == labels.length)
            removeExteriorArtworkStaffs(staffs, labels, gray, source, width, height);
        if (staffs.isEmpty()) return new StaffSystems(List.of(), gray, width, height);
        if (gray != null && staffs.size() > 1) {
            byte[] raster = gray;
            staffs.removeIf(staff -> unsupportedFullWidthStaff(raster, width, height, staff)
                    || unsupportedAsymmetricEdgeStaff(raster, source, width, height, staff));
            if (source != null && source != raster && source.length == raster.length
                    && staffs.stream().anyMatch(s -> s.right - s.left >= width / 2))
                staffs.removeIf(s -> s.track == null && s.right - s.left < width / 3
                        && blankStaffFragment(raster, source, width, height, s.left, s.right, s.top, s.bottom));
        }
        if (gray != null && staffs.size() > 1) restoreSlopingOpening(staffs, labels, gray, width, height, origins);
        if (staffs.size() >= 3 && unsupportedHeaderFragment(staffs.get(0), staffs.get(1),
                gray, source, width, height)) staffs.remove(0);
        removeCompressedInteriorFragments(staffs, gray, source, width, height);
        removeBroadInteriorAliases(staffs, gray, source, width, height);
        addClippedStaff(staffs, labels, gray, width, height);
        List<SystemRun> systems = mergeAlignedStaffs(staffs, labels, gray, source, width, height);
        RepeatedStaffPairs.recover(systems, labels, gray, source, width, height, origins);
        CurvedSystemOpening.recover(systems, staffs, labels, gray, source, width, height, origins);
        if (gray != null) recoverLeadingInsetStack(systems, gray, width, height);
        recoverIndependentGrandStaffBars(systems, labels, gray, width, height);
        recoverFaintConnectedBars(systems, labels, gray, width, height);
        recoverThinJoinedBars(systems, labels, gray, source, width, height);
        recoverEnsembleRules(systems, labels, gray, width, height);
        recoverWideGrandStaffRepeats(systems, gray, width, height);
        if (gray != null) {
            removeAlignedChordShafts(systems, labels, gray, source, width, height);
            if (source != null && source.length == labels.length)
                removeUnsharedBeamCuts(systems, labels, source, width, height);
        }
        if (gray != null)
            for (int i = systems.size() - 2; i >= 0; i--)
                if (isUpperOssia(systems.get(i), systems.get(i + 1), labels, width, height))
                    systems.remove(i);
        joinRuledEnsemble(systems, staffs, labels, gray, width, height);
        groupSpacedParts(systems, staffs, labels, gray, width, height);
        joinBracketedParts(systems, gray, source, width, height);
        recoverRepeatedThreeStaffRows(systems, gray, source, width, height);
        joinClippedEnsemble(systems, staffs, labels, gray, width, height);
        connectedPairDividers(systems, labels, gray, source, width, height);
        recoverCorroboratedSingleStaffDividers(systems, labels, gray, source, width, height);
        recoverOrientedSingleStaffDividers(systems, labels, gray, source, width, height, false);
        restoreClosedRailCaps(systems, source, gray, width, height);
        recoverSlantedOpeningDivider(systems, gray, source, width, height);
        CurvedSystemOpening.recoverPairedClosings(systems, labels, gray, source, width, height);
        CurvedSystemOpening.recoverPairedOpenings(systems, labels, gray, source, width, height);
        CurvedSystemOpening.trimOrphanPairedOpenings(systems, labels, gray, source, width, height);
        CurvedSystemOpening.trimOrphanPairedClosings(systems, labels, gray, source, width, height);
        CurvedSystemOpening.replaceClippedPairBoundary(systems, gray, source, width, height);
        CurvedSystemOpening.recoverLocalPairDividers(systems, labels, gray, source, width, height);
        for (var system : systems) {
            if (system.members.size() != 1) continue;
            var row = system.firstStaff;
            int preview = CourtesyCancellationClosing.trailingPreview(labels, gray, source, width, height,
                    system.boundaries, row.bottom, row.gap);
            int closing = preview >= 0 ? preview : CourtesyCancellationClosing.find(labels, gray, source, width,
                    height, system.boundaries, row.bottom, row.gap);
            if (closing < 0) continue;
            var cuts = new ArrayList<>(system.boundaries);
            if (preview >= 0) cuts.remove(cuts.size() - 1);
            cuts.set(cuts.size() - 1, closing);
            system.boundaries = List.copyOf(cuts);
        }
        trimDetachedEnsembleStarts(systems, labels, gray, source, width, height);
        trimDetachedSystemTails(systems, gray, source, width, height);
        recoverLocalSingleStaffTails(systems, labels, gray, source, width, height, origins);
        reframeCurvedStaffOwners(systems, gray, source, width, height, origins);
        repairRegisteredSoloDividers(systems, labels, gray, source, width, height, origins);
        reconnectFadedStaffTails(systems, labels, gray, source, width, height, origins);
        completeRegisteredCurvedClosures(systems, labels, gray, source, width, height, origins);

        recoverDisputedStaffTails(systems, labels, gray, source, width, height, origins);
        retireFalseMarginSystems(systems,labels,gray,source,width,height,origins);
        recoverOrientedSingleStaffDividers(systems, labels, gray, source, width, height, true);
        markUntimedJoinedHeaders(systems, labels, gray, source, width, height);
        for (var system : systems)
            system.boundaries = reconcileJoinedDividers(system, gray, source, width, height);
        for (var system : systems)
            system.boundaries = reconcileUnsupportedMemberCuts(system, labels, gray, source, width, height);
        recoverSourcePrefixes(systems, labels, gray, source, width, height, origins);
        recoverBoundedSourceOpenings(systems, labels, gray, source, width, height, origins);
        recoverLocalPrintedClosings(systems, labels, gray, source, width, height, origins);
        recoverSparseFinalStaffTail(systems, labels, gray, source, width, height, origins);
        recoverLocalCourtesyClosings(systems, labels, gray, source, width, height, origins);
        recoverSourceBoundedOverlongEndings(systems, labels, gray, source, width, height, origins);
        recoverShortDisplacedClosingRules(systems, labels, gray, source, width, height, origins);
        recoverUntrackedOpeningDividers(systems, labels, gray, source, width, height);
        recoverWideInteriorDividers(systems, labels, gray, source, width, height);
        recoverCurvedOpeningSpans(systems, labels, gray, source, width, height, origins);
        proveInteriorSegments(systems, gray, source, width, height, origins);
        proveDisplacedStaffTails(systems, gray, source, width, height, origins);
        reviewPairedBars(systems, labels, gray, source, width, height);
        MarginStaffEvidence.trim(systems, labels, gray, source, width, height);
        return new StaffSystems(systems, gray, width, height);
    }


    /**
     * A connected pair can inherit a stem as a divider from only one staff. Require
     * positive evidence for the pair's barline convention around the disputed split.
     */
    static List<Integer> reconcileJoinedDividers(SystemRun system, byte[] prepared, byte[] raw,
            int width, int height) {
        var cuts = system.boundaries;
        if (system.members.size() != 2 || cuts.size() < 6 || raw == prepared
                || prepared == null || raw == null || raw.length != (long) width * height
                || raw.length != prepared.length) return cuts;
        float gap = system.gap;
        if (gap < 8 || gap > 28) return cuts;
        var upper = system.firstStaff;
        var lower = system.lastStaff;
        for (int i = 2; i + 1 < cuts.size(); i++) {
            int x = cuts.get(i), left = cuts.get(i - 1), right = cuts.get(i + 1);
            int shortSpan = Math.min(x - left, right - x), longSpan = Math.max(x - left, right - x);
            if (shortSpan > gap * 4 || longSpan < gap * 8 || longSpan < shortSpan * 2.4f) continue;
            boolean upperVote = ownsInteriorCut(upper.boundaries, x, Math.round(gap * .68f));
            boolean lowerVote = ownsInteriorCut(lower.boundaries, x, Math.round(gap * .68f));
            if (upperVote == lowerVote) continue;
            if (!joinedDividerAt(upper, lower, raw, prepared, width, height, left, gap)
                    || !joinedDividerAt(upper, lower, raw, prepared, width, height, right, gap)) continue;
            boolean corroborated = false;
            for (int j = 1; j + 1 < cuts.size(); j++) {
                if (Math.abs(j - i) <= 1) continue;
                if (joinedDividerAt(upper, lower, raw, prepared, width, height, cuts.get(j), gap)) {
                    corroborated = true;
                    break;
                }
            }
            if (!corroborated) continue;
            int upperFloor = Math.round(dividerStaffFloor(upper, x, width));
            int lowerFloor = Math.round(dividerStaffFloor(lower, x, width));
            int inset = Math.max(2, Math.round(gap * .45f));
            int start = upperFloor + inset;
            int end = Math.round(lowerFloor - 4 * dividerStaffGap(lower, x)) - inset;
            if (!(axisQuarterSupport(raw, width, height, x, start, end, gap) <= .26f
                    && axisQuarterSupport(prepared, width, height, x, start, end, gap) <= .26f)) continue;
            var owner = upperVote ? upper : lower;
            int floor = upperVote ? upperFloor : lowerFloor;
            float localGap = dividerStaffGap(owner, x);
            int top = Math.round(floor - localGap * 4);
            if (!(axisQuarterSupport(raw, width, height, x, top, floor, localGap) <= .5f
                    && axisQuarterSupport(prepared, width, height, x, top, floor, localGap) <= .5f)) continue;
            // A repeat has its own authority, including repeats whose gutter is empty.
            var rawRepeats = PrintedRepeatGlyphs.provedColumns(raw, width, height, top, floor, localGap);
            var preparedRepeats = PrintedRepeatGlyphs.provedColumns(prepared, width, height, top, floor, localGap);
            int nearest = Math.max(0, x - Math.round(localGap));
            int limit = x + Math.round(localGap);
            int a = rawRepeats.nextSetBit(nearest), b = preparedRepeats.nextSetBit(nearest);
            if (a >= 0 && a <= limit || b >= 0 && b <= limit) continue;
            var retained = new ArrayList<>(cuts);
            retained.remove(i);
            return List.copyOf(retained);
        }
        return cuts;
    }

    // An outer limit of a shortened staff is not an interior vote. Require
    // a common divider elsewhere and aligned note ink on every member.
    static List<Integer> clippedMemberCuts(SystemRun row, byte[] labels, byte[] prepared, byte[] raw,
            int width, int height) {
        var cuts = row.boundaries;
        float gap = row.gap;
        if (row.members.size() < 3 || cuts.size() < 4 || gap < 8 || gap > 24 || prepared == raw || raw == null || prepared == null
                || labels == null || raw.length != (long) width * height
                || labels.length != raw.length || prepared.length != raw.length) return cuts;
        int tolerance = Math.round(gap);
        if (cuts.stream().noneMatch(x -> row.members.stream()
                .allMatch(s -> ownsInteriorCut(s.boundaries, x, tolerance)))) return cuts;
        var retained = new ArrayList<>(cuts);
        for (int i : new int[]{1, cuts.size() - 2}) {
            int x = cuts.get(i);
            if (Math.min(x - cuts.get(i - 1), cuts.get(i + 1) - x) < 8 * gap
                    || x < 3 * gap || x >= width - 3 * gap) continue;
            int edges = 0, centered = 0, nearby = 0;
            boolean reject = false;
            for (var member : row.members) {
                if (ownsInteriorCut(member.boundaries, x, tolerance)) { reject = true; break; }
                if (Math.abs((i == 1 ? member.left : member.right) - x) < tolerance) edges++;
                else if (x - member.left < 5 * gap || member.right - x < 5 * gap) { reject = true; break; }
                int ink = 0, core = 0, near = 0;
                int top = Math.max(0, member.top - 3 * tolerance);
                int bottom = Math.min(height - 1, member.bottom + 3 * tolerance);
                for (int y = top; y <= bottom; y++) {
                    for (int col = x - 2 * tolerance; col <= x + 2 * tolerance; col++) {
                        int at = y * width + col;
                        if (labels[at] == NOTEHEAD && (prepared[at] & 255) < 165 && (raw[at] & 255) < 165) {
                            ink++;
                            if (Math.abs(col - x) <= .8f * gap) near++;
                            if (Math.abs(col - x) <= .35f * gap) core++;
                        }
                    }
                }
                if (ink < .55f * gap * gap) { reject = true; break; }
                if (near >= .18f * gap * gap) nearby++;
                if (core >= .18f * gap * gap) centered++;
                for (int col = x - tolerance; col <= x + tolerance; col++)
                    if (hasSourceDivider(labels, prepared, width, height, col, member)
                            || hasSourceDivider(labels, raw, width, height, col, member)) { reject = true; break; }
                if (reject) break;
            }
            if (!reject && edges == 1 && centered >= 1 && nearby >= 2) retained.remove(Integer.valueOf(x));
        }
        return retained.size() == cuts.size() ? cuts : List.copyOf(retained);
    }

    /** A member's open crop edge does not vote for a measure separator on the pair. */
    private static List<Integer> reconcileUnsupportedMemberCuts(SystemRun row, byte[] labels, byte[] prepared, byte[] raw,
            int width, int height) {
        var cuts = row.boundaries;
        if (row.members.size() >= 3) return clippedMemberCuts(row, labels, prepared, raw, width, height);
        if (row.members.size() != 2 || cuts.size() < 6 || raw == prepared || raw == null || prepared == null
                || raw.length != prepared.length) return cuts;
        var upper = row.firstStaff;
        var lower = row.lastStaff;
        float gap = row.gap;
        if (gap < 8 || gap > 28) return cuts;
        int tolerance = Math.round(gap * .6f);
        var retained = new ArrayList<>(cuts);
        if (pairedAttackCut(row, labels, prepared, raw, width, height)) retained.remove(1);
        for (int i = 2; i + 1 < cuts.size(); i++) {
            int x = cuts.get(i), left = cuts.get(i - 1), right = cuts.get(i + 1);
            boolean upperEdge = atMemberEdge(upper, x, tolerance);
            boolean lowerEdge = atMemberEdge(lower, x, tolerance);
            boolean upperCut = ownsInteriorCut(upper.boundaries, x, tolerance);
            boolean lowerCut = ownsInteriorCut(lower.boundaries, x, tolerance);
            boolean openEdge = upperEdge && x > lower.left + gap * 3 && x < lower.right - gap * 3
                    || lowerEdge && x > upper.left + gap * 3 && x < upper.right - gap * 3;
            boolean isolatedVote = upperCut != lowerCut && Math.min(x - left, right - x) <= gap * 5
                    && Math.max(x - left, right - x) >= gap * 10;
            if ((!openEdge && !isolatedVote) || upperCut && lowerCut || (upperEdge && lowerEdge)
                    || !joinedDividerAt(upper, lower, raw, prepared, width, height, left, gap)
                    || !joinedDividerAt(upper, lower, raw, prepared, width, height, right, gap)) continue;
            boolean convention = false;
            for (int j = 1; j + 1 < cuts.size(); j++) {
                if (Math.abs(j - i) < 2) continue;
                if (joinedDividerAt(upper, lower, raw, prepared, width, height, cuts.get(j), gap)) {
                    convention = true;
                    break;
                }
            }
            if (!convention) continue;

            int upperFloor = Math.round(dividerStaffFloor(upper, x, width));
            float lowerGap = dividerStaffGap(lower, x);
            int lowerTop = Math.round(dividerStaffFloor(lower, x, width) - 4 * lowerGap);
            int inset = Math.round(gap * .45f);
            if (!(axisQuarterSupport(raw, width, height, x, upperFloor + inset, lowerTop - inset, gap) <= .18f
                    && axisQuarterSupport(prepared, width, height, x, upperFloor + inset, lowerTop - inset, gap) <= .18f)
                    || hasIndependentStaffRule(upper, x, raw, prepared, width, height)
                    || hasIndependentStaffRule(lower, x, raw, prepared, width, height)) continue;
            retained.remove(Integer.valueOf(x));
        }
        return retained.size() == cuts.size() ? cuts : List.copyOf(retained);
    }

    /** A local vote can be a stem or an accidental. Compare one narrow axis through
     * both staves and the gutter on the original and paper-corrected scans. */
    static void reviewPairedBars(List<SystemRun> systems, byte[] labels, byte[] prepared,
            byte[] source, int w, int h) {
        if (prepared == null || source == null || source.length != prepared.length) return;
        var work = new GrandBarWork(6_000_000, 0);
        for (var row : systems) {
            if (row.members.size() != 2 || row.boundaries.size() < 2 || row.boundaries.size() > 32) continue;
            var upper = row.firstStaff;
            var lower = row.lastStaff;
            float gap = row.gap;
            int gutter = lower.top - upper.bottom;
            if (gap < 7 || gap > 32 || upper.top < gap || lower.bottom + gap >= h
                    || gutter < 3 * gap || gutter > 12 * gap
                    || Math.abs(upper.gap - lower.gap) > .18f * gap
                    || Math.max(Math.abs(upper.slope), Math.abs(lower.slope)) > .01f) continue;
            int flank = Math.round(.4f * gap), radius = Math.round(.12f * gap);
            recoverPairedAxes(row, labels, source, prepared, w, h, radius, flank, work);
            removePairedGlyphCuts(row, labels, source, prepared, w, h, radius, flank);
            if (pairedKeyPreview(row, labels, source, prepared, w, h))
                row.boundaries = List.copyOf(row.boundaries.subList(0, row.boundaries.size() - 1));
        }
    }

    // The mask can miss one or both ends of a real bar. Keep a semantic seed
    // in the gutter and require a finite stroke with contrast in all three zones.
    private static void recoverPairedAxes(SystemRun row, byte[] labels, byte[] raw, byte[] prepared,
            int w, int h, int radius, int flank, GrandBarWork work) {
        var u = row.firstStaff;
        var l = row.lastStaff;
        float gap = row.gap;
        int min = Math.round(7 * gap), depth = l.bottom - u.top, middle = (u.bottom + l.top) / 2;
        var cuts = row.boundaries;
        for (int i = 1; i < cuts.size() && cuts.size() < 32; i++) {
            int left = cuts.get(i - 1), right = cuts.get(i);
            if (right - left < 20 * gap || left < 0 || right >= w) continue;
            if (!work.pay(right - left, 0)) return;
            for (int x = left + min; x <= right - min; x++) {
                int at = middle * w + x;
                if ((raw[at] & 255) >= 215 || (prepared[at] & 255) >= 215) continue;
                if (!work.pay(depth * (2 * radius + 1), 0)) return;
                int top = Math.round(u.top + u.slope * (x - w * .5f));
                int bottom = Math.round(l.bottom + l.slope * (x - w * .5f));
                int from = top + (u.bottom - u.top), to = bottom - (l.bottom - l.top);
                if (top <= gap || bottom + gap >= h || to - from < 2 * gap
                        || !clearBeyondFaintBar(raw, w, x, middle, 0, top, gap, -1)
                        || !clearBeyondFaintBar(raw, w, x, middle, 0, bottom, gap, 1)
                        || !strongAxis(raw, prepared, w, x, from, to, radius, flank, .91f)
                        || !strongAxis(raw, prepared, w, x, top, from, radius, flank, .87f)
                        || !strongAxis(raw, prepared, w, x, to, bottom, radius, flank, .87f)) continue;
                // Do not overrule independent head and shaft ownership. A tiny
                // partial head label can be interpolation at a rail crossing.
                int contact = Math.round(.65f * gap);
                if (countLabel(labels, w, h, STEM_OR_REST, x - radius, x + radius, from, to) < .3f * (to - from)
                        || countLabel(labels, w, h, NOTEHEAD, x - contact, x + contact,
                                top - contact, bottom + contact) > .45f * gap * gap)
                    continue;
                if (cuts == row.boundaries) cuts = new ArrayList<>(cuts);
                cuts.add(i, x);
                break;
            }
        }
        row.boundaries = cuts;
    }

    private static boolean strongAxis(byte[] source, byte[] prepared, int width, int x,
            int top, int bottom, int radius, int flank, float coverage) {
        int missing = 0, allowed = (int) ((bottom - top) * (1 - coverage));
        for (int y = top; y < bottom; y++) {
            int at = y * width + x;
            boolean matched = false;
            for (int p = at - radius; p <= at + radius; p++) {
                if (axisInk(source, p, flank) && axisInk(prepared, p, flank)) {
                    matched = true;
                    break;
                }
            }
            if (!matched && ++missing > allowed) return false;
        }
        return true;
    }

    private static boolean axisInk(byte[] image, int at, int flank) {
        int value = image[at] & 255;
        return value < 215 && (image[at - flank] & 255) >= value + 18 && (image[at + flank] & 255) >= value + 18;
    }

    // Require confirmed rules on both sides of a disputed cut. Never infer a
    // missing connector from disagreement between two independent parts.
    private static void removePairedGlyphCuts(SystemRun row, byte[] labels, byte[] raw,
            byte[] prepared, int w, int h, int radius, int flank) {
        var cuts = row.boundaries;
        var u = row.firstStaff;
        var l = row.lastStaff;
        if (cuts.size() < 4 || u.boundaries.equals(l.boundaries)) return;
        float gap = row.gap;
        int tolerance = Math.round(.7f * gap);
        int top = u.top, from = u.bottom, to = l.top, bottom = l.bottom;
        int disputed = 0;
        for (int i = 1; i + 1 < cuts.size(); i++) {
            int x = cuts.get(i);
            if (x < 2 * gap || x + 2 * gap >= w) continue;
            if (ownsInteriorCut(u.boundaries, x, tolerance) != ownsInteriorCut(l.boundaries, x, tolerance)
                    || atMemberEdge(u, x, tolerance) != atMemberEdge(l, x, tolerance)) disputed |= 1 << i;
        }
        if (disputed == 0) return;
        int first = -1, last = -1;
        for (int i = 0; i < cuts.size(); i++) {
            int x = cuts.get(i);
            for (int k = Math.max(x - tolerance, flank + radius);
                    k <= Math.min(x + tolerance, w - flank - radius - 1); k++) {
                if (strongAxis(raw, prepared, w, k, from, to, radius, flank, .74f)
                        && strongAxis(raw, prepared, w, k, top, from, radius, flank, .74f)
                        && strongAxis(raw, prepared, w, k, to, bottom, radius, flank, .74f)) {
                    if (first < 0) first = i;
                    last = i;
                    disputed &= ~(1 << i);
                    break;
                }
            }
        }
        if (disputed == 0 || first < 0 || last - first < 2) return;
        var keep = new ArrayList<>(cuts);
        for (int i = last - 1; i > first; i--) {
            if ((disputed & (1 << i)) == 0) continue;
            int x = cuts.get(i);
            boolean through = false;
            for (int k = x - flank; k <= x + flank; k++) {
                if (strongAxis(raw, prepared, w, k, from, to, radius, flank, .68f)) {
                    through = true;
                    break;
                }
            }
            if (through) {
                // A stem from an upper note descends beyond the lower staff
                // into a beam. The upper staff has no corresponding bar.
                if (!ownsInteriorCut(l.boundaries, x, tolerance) || !beamAcrossCut(raw, w, h, x, bottom, gap)
                        || countLabel(labels, w, h, NOTEHEAD, x - tolerance, x + tolerance,
                                top, from + tolerance) < .08f * gap * gap) continue;
            } else {
                if (i == 1 && x - cuts.get(0) < 12 * gap) continue;
                int glyph = countLabel(labels, w, h, CLEF_OR_KEY, x - tolerance, x + tolerance, top, bottom);
                int symbol = countLabel(labels, w, h, SYMBOL, x - tolerance, x + tolerance, top, bottom);
                boolean edge = atMemberEdge(u, x, tolerance) != atMemberEdge(l, x, tolerance);
                boolean croppedHead = edge && countLabel(labels, w, h, NOTEHEAD, x - tolerance,
                        x + tolerance, top, bottom) >= .2f * gap * gap;
                if (countLabel(labels, w, h, STEM_OR_REST, x - radius, x + radius, from, to)
                        >= (to - from) * .46f) continue;
                if (!croppedHead && (glyph + symbol < gap * gap || glyph < .12f * gap * gap)
                        && !unsharedRestCut(row, labels, raw, prepared, w, h, x, tolerance)) continue;
            }
            keep.remove(i);
        }
        if (keep.size() != cuts.size()) row.boundaries = List.copyOf(keep);
    }

    // A flagged rest can receive a full-height shaft vote. Require the same
    // descending bulbs and narrow foot in both rasters, with no rule on the peer.
    private static boolean unsharedRestCut(SystemRun row, byte[] labels, byte[] raw, byte[] prepared,
            int w, int h, int x, int tolerance) {
        boolean upper = ownsInteriorCut(row.firstStaff.boundaries, x, tolerance);
        if (upper == ownsInteriorCut(row.lastStaff.boundaries, x, tolerance)) return false;
        var owner = upper ? row.firstStaff : row.lastStaff;
        var peer = upper ? row.lastStaff : row.firstStaff;
        float gap = dividerStaffGap(owner, x);
        int bottom = Math.round(dividerStaffFloor(owner, x, w)), top = Math.round(bottom - 4 * gap);
        if (!(gap >= 8 && gap <= 32) || top < 0 || bottom >= h || x < gap || x + gap >= w
                || countLabel(labels, w, h, STEM_OR_REST, x - tolerance, x + tolerance, top, bottom) < gap * gap)
            return false;
        // Sixteenth rests begin one space down. A slur can cross the empty first space.
        int first = countLabel(labels, w, h, STEM_OR_REST, x - tolerance, x + tolerance, top,
                top + Math.round(gap)) < .1f * gap * gap ? 1 : 0;
        if (!flaggedRest(raw, w, x, top, gap, first) || !flaggedRest(prepared, w, x, top, gap, first))
            return false;
        int from = row.firstStaff.bottom, to = row.lastStaff.top;
        // A note in the other voice can put a short stem under the rest.
        boolean head = first == 1 && countLabel(labels, w, h, NOTEHEAD, x - tolerance, x + tolerance,
                peer.top - tolerance, peer.top + tolerance) >= .45f * gap * gap;
        float peerLimit = head ? .5f : .2f;
        return axisQuarterSupport(raw, w, h, x, from, to, gap) <= .2f
                && axisQuarterSupport(prepared, w, h, x, from, to, gap) <= .2f
                && axisQuarterSupport(raw, w, h, x, peer.top, peer.bottom, gap) <= peerLimit
                && axisQuarterSupport(prepared, w, h, x, peer.top, peer.bottom, gap) <= peerLimit;
    }

    private static boolean flaggedRest(byte[] image, int width, int x, int top, float gap, int first) {
        int radius = Math.round(gap), previous = 0;
        for (int space = first; space < 4; space++) {
            float offset = space == 3 && first == 1 ? .6f : .5f;
            int row = width * Math.round(top + (space + offset) * gap);
            int left = x - radius, right = x + radius;
            while (left <= right && (image[row + left] & 255) >= 150) left++;
            while (right >= left && (image[row + right] & 255) >= 150) right--;
            int span = right - left + 1;
            if (space == 3) return span >= .1f * gap && span <= .45f * gap
                    && previous - right >= .1f * gap && previous - right <= .55f * gap;
            if (span < .62f * gap || span > 1.3f * gap
                    || space > first && (previous - right < .06f * gap || previous - right > .5f * gap)) return false;
            previous = right;
        }
        return false;
    }

    private static boolean beamAcrossCut(byte[] raw, int w, int h, int x, int bottom, float gap) {
        int radius = Math.round(1.5f * gap), runs = 0;
        for (int y = bottom + Math.round(.3f * gap); y < Math.min(h, bottom + gap); y++) {
            int hits = 0;
            for (int dx = -radius; dx <= radius; dx++) if ((raw[y * w + x + dx] & 255) < 150) hits++;
            if (hits >= .85f * (2 * radius + 1) && ++runs >= .18f * gap) return true;
        }
        return false;
    }

    /** A courtesy key after a paired double rule occupies the end of the rails,
     * but contributes no playable time. Require the signature on both staves. */
    private static boolean pairedKeyPreview(SystemRun row, byte[] labels, byte[] raw, byte[] prepared, int w, int h) {
        var cuts = row.boundaries;
        if (cuts.size() < 4) return false;
        int end = cuts.get(cuts.size() - 1), x = cuts.get(cuts.size() - 2);
        float gap = row.gap;
        if (end - x < 3 * gap || end - x > 8 * gap || x < gap || end >= w
                || !ownsInteriorCut(row.firstStaff.boundaries, x, Math.round(gap))
                || !ownsInteriorCut(row.lastStaff.boundaries, x, Math.round(gap))) return false;
        int from = row.firstStaff.bottom + Math.round(gap), to = row.lastStaff.top - Math.round(gap);
        int runs = 0, last = -1;
        for (int col = x - Math.round(gap); col < x + gap; col++) {
            int count = 0;
            for (int y = from; y < to; y++)
                if ((raw[y * w + col] & 255) < 180 && (prepared[y * w + col] & 255) < 180) count++;
            if (count < .8f * (to - from)) continue;
            if (last == -1 || col - last > gap * .2f) runs++;
            last = col;
        }
        if (runs != 2) return false;
        int start = last + Math.round(gap * .3f);
        for (int y = from; y < to; y++)
            for (int col = start; col < end; col++)
                if ((raw[y * w + col] & 255) < 170 || (prepared[y * w + col] & 255) < 170) return false;
        for (var staff : row.members) {
            int top = staff.top - Math.round(gap), bottom = staff.bottom + Math.round(gap);
            int key = countLabel(labels, w, h, CLEF_OR_KEY, start, end, top, bottom);
            int heads = countLabel(labels, w, h, NOTEHEAD, start, end, top, bottom);
            int stems = countLabel(labels, w, h, STEM_OR_REST, start, end, top, bottom);
            if (key < gap * gap || key < 3 * heads || stems > .5f * gap * gap) return false;
        }
        return true;
    }

    // The opening attack on two joined staves can seed a false first
    // division. Both lanes must have a head across the cut, the upper
    // staff and gutter must be free of a rule, and two later joins must
    // independently establish that this system uses connected barlines.
    private static boolean pairedAttackCut(SystemRun row, byte[] labels, byte[] prepared, byte[] raw,
            int width, int height) {
        var cuts = row.boundaries;
        float gap = row.gap;
        int x = cuts.get(1);
        if (row.untimedHeaderCut == x || x - cuts.get(0) < 6 * gap || x - cuts.get(0) > 16 * gap
                || cuts.get(2) - x < 9 * gap || x < 2 * gap || x + 2 * gap >= width) return false;
        var upper = row.firstStaff;
        var lower = row.lastStaff;
        int floor = Math.round(dividerStaffFloor(upper, x, width));
        int top = Math.round(floor - 4 * dividerStaffGap(upper, x));
        int next = Math.round(dividerStaffFloor(lower, x, width) - 4 * dividerStaffGap(lower, x));
        if (!straddlingHead(labels, prepared, raw, width, height, x, top, floor, gap)
                || !straddlingHead(labels, prepared, raw, width, height, x, next, Math.round(next + 4 * gap), gap))
            return false;
        int inset = Math.round(.65f * gap);
        for (var plane : new byte[][]{prepared, raw}) {
            if (!(axisQuarterSupport(plane, width, height, x, top, floor, gap) <= .18f
                    && axisQuarterSupport(plane, width, height, x, floor + inset, next - inset, gap) <= .2f)) return false;
        }
        int joins = 0;
        for (int i = 2; i < cuts.size(); i++)
            if (joinedDividerAt(upper, lower, raw, prepared, width, height, cuts.get(i), gap) && ++joins == 2)
                return true;
        return false;
    }

    static boolean straddlingHead(byte[] labels, byte[] prepared, byte[] raw, int width, int height,
            int x, int top, int bottom, float gap) {
        int side = Math.round(.43f * gap), reach = Math.round(gap);
        if (x < side || x + side >= width || top < reach || bottom + reach >= height) return false;
        int run = 0;
        for (int j = top - reach; j <= bottom + reach; j++) {
            int marks = 0, ink = 0;
            for (int i = j * width + x - side; i <= j * width + x + side; i++) {
                if (labels[i] == NOTEHEAD) marks++;
                if ((prepared[i] & 255) < 145 && (raw[i] & 255) < 145) ink++;
            }
            if (marks < (2 * side + 1) * .85f || ink < side) run = 0;
            else if (++run >= .46f * gap) return true;
        }
        return false;
    }

    private static boolean atMemberEdge(StaffRun staff, int x, int tolerance) {
        return Math.abs(x - staff.left) <= tolerance || Math.abs(x - staff.right) <= tolerance;
    }

    private static boolean hasIndependentStaffRule(StaffRun staff, int x, byte[] raw, byte[] prepared,
            int width, int height) {
        float gap = dividerStaffGap(staff, x);
        int bottom = Math.round(dividerStaffFloor(staff, x, width));
        int top = Math.round(bottom - 4 * gap);
        if (!(axisQuarterSupport(raw, width, height, x, top, bottom, gap) <= .25f
                && axisQuarterSupport(prepared, width, height, x, top, bottom, gap) <= .25f)) return true;
        int first = Math.max(0, x - Math.round(gap)), last = x + Math.round(gap);
        int a = PrintedRepeatGlyphs.provedColumns(raw, width, height, top, bottom, gap).nextSetBit(first);
        int b = PrintedRepeatGlyphs.provedColumns(prepared, width, height, top, bottom, gap).nextSetBit(first);
        return a >= 0 && a <= last || b >= 0 && b <= last;
    }

    private static boolean joinedDividerAt(StaffRun upper, StaffRun lower, byte[] raw, byte[] prepared,
            int width, int height, int x, float gap) {
        int inset = Math.max(2, Math.round(gap * .45f));
        int start = Math.round(dividerStaffFloor(upper, x, width)) + inset;
        int end = Math.round(dividerStaffFloor(lower, x, width) - 4 * dividerStaffGap(lower, x)) - inset;
        return end - start >= gap * 2 && end - start <= gap * 13
                && axisQuarterSupport(raw, width, height, x, start, end, gap) >= .72f
                && axisQuarterSupport(prepared, width, height, x, start, end, gap) >= .72f;
    }

    private static float dividerStaffFloor(StaffRun staff, int x, int width) {
        return staff.track == null ? staff.bottom + staff.slope * (x - width * .5f) : staff.track.at(x)[0];
    }

    private static float dividerStaffGap(StaffRun staff, int x) {
        return staff.track == null ? staff.gap : staff.track.at(x)[1];
    }

    /** Relative flank contrast is sampled along one tilted shaft, with evidence in every quarter. */
    private static float axisQuarterSupport(byte[] gray, int width, int height, int x, int top, int bottom, float gap) {
        int radius = Math.max(2, Math.round(gap * .5f)), flank = Math.max(2, Math.round(gap * .30f));
        if (top < 0 || bottom >= height || bottom - top < gap * 2 || bottom - top > gap * 13
                || x - radius - flank - (bottom - top) * .14f < 1
                || x + radius + flank + (bottom - top) * .14f >= width) return Float.NaN;
        float best = 0;
        int span = bottom - top + 1;
        // A narrow tilted rule can fall between integer intercepts.
        for (int phase = -4 * radius; phase <= 4 * radius; phase++) {
            float offset = phase * .25f;
            for (int tilt = -6; tilt <= 6; tilt++) {
                float slope = tilt * .02f;
                float support = 1;
                for (int quarter = 0; quarter < 4; quarter++) {
                    int first = top + quarter * span / 4, limit = top + (quarter + 1) * span / 4;
                    int dark = 0;
                    for (int y = first; y < limit; y++) {
                        int col = Math.round(x + offset + (y - bottom) * slope);
                        int pixel = y * width + col;
                        int ink = gray[pixel] & 255;
                        if (Math.min(gray[pixel - flank] & 255, gray[pixel + flank] & 255) - ink >= 16) dark++;
                    }
                    support = Math.min(support, dark / (float) (limit - first));
                    if (support <= best) break;
                }
                best = Math.max(best, support);
                if (best == 1) return 1;
            }
        }
        return best;
    }



    private record Rail(int x, float floor, float gap) {}

    private static void reframeCurvedStaffOwners(List<SystemRun> systems, byte[] prepared, byte[] source,
            int width, int height, SelectedMeasureOrigins origins) {
        if (prepared==null || source==null || prepared==source || source.length!=prepared.length
                || origins==null || systems.size()<6) return;
        for(int idx=0;idx<systems.size();idx++) {
            var system=systems.get(idx);
            var staff=system.firstStaff;
            if(system.members.size()!=1 || staff.track==null || staff.right-staff.left<width*.45f
                    || staff.gap<9 || staff.gap>26) continue;
            var corrected=refitCurvedOwner(staff,prepared,source,width,height);
            if(corrected==null) continue;
            var next=new StaffRun(staff.top,staff.bottom,staff.gap,staff.left,staff.right,
                    system.boundaries,staff.slope,corrected.track());
            origins.reframedTrack(staff,next,next.gap,next.left,next.right,next.slope,next.track);
            origins.markRegisteredPitch(next,corrected);
            systems.set(idx,new SystemRun(next));
        }
    }

    private static SelectedMeasureOrigins.RegisteredPitch refitCurvedOwner(StaffRun staff, byte[] prepared, byte[] source,
            int width, int height) {
        int right=staff.right;
        float gap=staff.gap;
        int stride=Math.round(gap*2.5f);
        List<Rail> points=registeredOwnerSamples(staff,prepared,source,width,height);
        if(points.size()<9) return null;
        var first=points.get(0);
        var last=points.get(points.size()-1);
        if(last.x()-first.x()<gap*18 || Math.abs(staff.track.at(first.x())[0]-first.floor())>gap*.8f)
            return null;
        int sustained=0, peak=0;
        for(var anchor:points) {
            if(Math.abs(staff.track.at(anchor.x())[0]-anchor.floor())>gap*1.05f) sustained++;
            else sustained=0;
            peak=Math.max(peak,sustained);
        }
        if(peak<3) return null;
        var joined=new ArrayList<float[]>();
        for(int x=staff.left;x<first.x();x+=stride) {
            var phase=staff.track.at(x);
            joined.add(new float[]{x,phase[0],phase[1]});
        }
        for(var point:points) joined.add(new float[]{point.x(),point.floor(),point.gap()});
        var before=points.get(points.size()-2);
        float lastSlope=(last.floor()-before.floor())/(last.x()-before.x());
        for(int x=last.x()+stride;x<=right;x+=stride) {
            float validated = last.floor()+lastSlope*Math.min(x-last.x(),stride*1.5f);
            joined.add(new float[]{x,validated,last.gap()});
        }

        var trusted=new ArrayList<SelectedMeasureOrigins.StaffSpan>();
        int left=-1,rightEdge=-1,run=0;
        for(var mark:points) {
            boolean displaced=Math.abs(staff.track.at(mark.x())[0]-mark.floor())>=gap*1.05f;
            if(left>=0 && (!displaced || mark.x()-rightEdge>stride*1.5f)) {
                if(run>=3)trusted.add(new SelectedMeasureOrigins.StaffSpan(left,rightEdge));
                left=-1;
                run=0;
            }
            if(displaced) {
                if(left<0)left=mark.x();
                rightEdge=mark.x();
                run++;
            }
        }
        if(run>=3)trusted.add(new SelectedMeasureOrigins.StaffSpan(left,rightEdge));
        return new SelectedMeasureOrigins.RegisteredPitch(new StaffPitchTrack(joined),List.copyOf(trusted));

    }




    private static List<Rail> registeredOwnerSamples(StaffRun staff,byte[] prepared,byte[] source,int width,int height) {
        return registeredOwnerSamples(staff,prepared,source,width,height,.22f,staff.right);
    }

    private static List<Rail> registeredOwnerSamples(StaffRun staff,byte[] prepared,byte[] source,
            int width,int height,float leftFraction,int rightGuard) {
        int right=staff.right;
        float gap=staff.gap;
        int stride=Math.round(gap*2.5f);
        List<Rail> points = new ArrayList<>();
        for (int x = staff.left+Math.max(stride,Math.round((right-staff.left)*leftFraction)); x <= Math.min(rightGuard,width-stride*2); x+=stride) {
            var original = staff.track() == null ? new float[]{staff.bottom(),gap} : staff.track().at(x);
            Rail previous = points.isEmpty() ? null : points.get(points.size()-1);
            Rail earlier = points.size()<2 ? null : points.get(points.size()-2);
            float pace = earlier == null ? 0 : (previous.floor()-earlier.floor())/(previous.x()-earlier.x());
            if (previous != null && x-previous.x()>stride*3) break;
            float forecast = previous == null ? original[0] : previous.floor()+pace*(x-previous.x());
            float spacing = previous == null ? original[1] : previous.gap();
            var a = PrintedDirectionStaff.nearbyPrintedRules(source,width,height,x,forecast,spacing);
            var b = PrintedDirectionStaff.nearbyPrintedRules(prepared,width,height,x,forecast,spacing);

            if (a==null || b==null || Math.abs(a[0]-b[0])>gap*.3f || Math.abs(a[1]-b[1])>gap*.1f) {
                if (earlier == null) continue;
                var faint = localContrastFit(source,prepared,width,height,x,forecast,spacing,pace);
                if (faint == null) continue;
                a = b = faint;
            }

            float floor = (a[0]+b[0])*.5f;
            if (Math.abs(floor-forecast)>gap*(previous==null?1.6f:.8f)) continue;
            points.add(new Rail(x,floor,(a[1]+b[1])*.5f));
        }
        return points;
    }

    private record DividerAxis(int x,int ink,boolean closing) {}

    private static void repairRegisteredSoloDividers(List<SystemRun> systems, byte[] labels,
            byte[] prepared, byte[] source,int width,int height,SelectedMeasureOrigins origins) {
        if(prepared==null || source==null || prepared==source || source.length!=prepared.length
                || origins==null || systems.size()<6) return;
        for(int i=0;i<systems.size();i++) {
            var system=systems.get(i);
            var staff=system.firstStaff;
            if(system.members.size()!=1 || staff.track==null || system.boundaries.size()<4
                    || staff.right-staff.left<width*.45f || staff.gap<9 || staff.gap>26) continue;
            var revised=registeredSoloBoundaries(system,labels,prepared,source,width,height);
            if(revised.equals(system.boundaries)) continue;
            int terminal=revised.get(revised.size()-1);
            var updated=new StaffRun(staff.top,staff.bottom,staff.gap,staff.left,
                    Math.min(staff.right,terminal),revised,staff.slope,staff.track);
            origins.reframedTrack(staff,updated,updated.gap,updated.left,updated.right,updated.slope,updated.track);
            systems.set(i,new SystemRun(updated));
        }
    }

    private static List<Integer> registeredSoloBoundaries(SystemRun system,byte[] labels,byte[] prepared,
            byte[] source,int width,int height) {
        var staff=system.firstStaff;
        var points=registeredOwnerSamples(staff,prepared,source,width,height);
        var cuts=system.boundaries;
        float gap=staff.gap;
        if(points.size()<3) {
            var alternate = registeredOwnerSamples(staff,prepared,source,width,height,.10f,staff.right);
            int common = 0;
            for(var point : alternate) {
                var baseline = staff.track.at(point.x());
                if(Math.abs(baseline[0]-point.floor())<=gap*.45f
                        && Math.abs(baseline[1]-point.gap())<=gap*.13f) common++;
                if(common>=3) break;
            }
            if(common<3 || alternate.get(alternate.size()-1).x()-alternate.get(0).x()<gap*16) return cuts;
            points=alternate;
        }
        int stride=Math.round(gap*2.5f);
        var first=points.get(0);
        var second=points.get(1);
        if(first.x()-staff.left>6*gap && second.x()-first.x()<=stride*2) {
            var early=registeredOwnerSamples(staff,prepared,source,width,height,.10f,
                    Math.min(staff.right,second.x()+stride*2));
            Rail a=early.stream().min(java.util.Comparator.comparingInt(r->Math.abs(r.x()-first.x()))).orElse(null);
            Rail b=early.stream().min(java.util.Comparator.comparingInt(r->Math.abs(r.x()-second.x()))).orElse(null);
            if(sameLocalRailSample(a,first,second,stride,gap) && sameLocalRailSample(b,first,second,stride,gap) && a!=b) {
                var prefix=new ArrayList<Rail>();
                for(var point:early) if(point.x()<first.x()) prefix.add(point);
                if(!prefix.isEmpty() && first.x()-prefix.get(prefix.size()-1).x()<=stride*2) {
                    prefix.addAll(points);
                    points=prefix;
                }
            }
        }
        var last=points.get(points.size()-1);
        var previous=points.get(points.size()-2);
        var axes=new ArrayList<DividerAxis>();
        int median = medianRegisteredBarWidth(cuts);
        for(int i=1;i<points.size();i++) {
            var a=points.get(i-1); var b=points.get(i);
            if(b.x()-a.x()>stride*2) continue;
            collectRegisteredAxes(axes, a, b, labels, prepared, source, width, height, false, cuts, median);
        }
        // Only a finite cap can authorize reducing an established right extent.
        if(last.x()-previous.x()<=stride && cuts.get(cuts.size()-1)-last.x()>gap*5) {
            int reach=Math.round(last.gap()*3.15f);
            float pace=(last.floor()-previous.floor())/(last.x()-previous.x());
            var outer=new Rail(last.x()+reach,last.floor()+pace*reach,last.gap());
            collectRegisteredAxes(axes,last,outer,labels,prepared,source,width,height,true);
        }

        var extra = untrackedDividerAxes(staff, cuts, points, axes, labels, prepared, source, width, height);
        axes.addAll(extra);
        var close=axes.stream().filter(DividerAxis::closing).findFirst().orElse(null);
        int end=close==null ? cuts.get(cuts.size()-1):close.x();
        var revised=new java.util.TreeSet<Integer>();
        for(int cut:cuts) if(cut<end-gap*.8f) revised.add(cut);
        revised.add(end);
        int additions=0;
        for(var axis:axes) {
            if(axis.closing() || axis.x()>=end) continue;
            Integer low=revised.floor(axis.x()), high=revised.ceiling(axis.x());
            if(low==null || high==null || axis.x()-low<gap*2.8f || high-axis.x()<gap*2.8f) continue;
            revised.add(axis.x());
            additions++;
        }
        return additions>0 || close!=null ? List.copyOf(revised) : cuts;
    }


    private record AxisSeed(int first, int last, int peak, int support) {}

    private static List<DividerAxis> untrackedDividerAxes(
            StaffRun staff, List<Integer> cuts, List<Rail> points, List<DividerAxis> known,
            byte[] labels, byte[] prepared, byte[] source, int width, int height) {
        float gap = staff.gap;
        int margin = Math.round(gap * 3.2f);
        var open = new BitSet(width);
        for (int i = 1; i < cuts.size(); i++) {
            int left=cuts.get(i-1), right=cuts.get(i);
            if (right-left < gap*16) continue;
            int start = Math.max(left+margin, i==1 ? left+Math.round(gap*10) : 0);
            if (start<right-margin) open.set(start,right-margin);
        }
        for(int i=1;i<points.size();i++) {
            int from=points.get(i-1).x(), to=points.get(i).x();
            if(to-from<=gap*5.1f) open.clear(from,to);
        }
        for(var axis:known) open.clear(Math.max(0,axis.x()-margin),Math.min(width,axis.x()+margin+1));
        var seeds=new ArrayList<AxisSeed>();
        int first=-1,last=-1,peak=-1,maximum=0;
        for(int x=open.nextSetBit(0);x>=0;x=open.nextSetBit(x+1)) {
            var phase=staff.track.at(x);
            int top=Math.max(0,Math.round(phase[0]-6*gap)),bottom=Math.min(height-1,Math.round(phase[0]+2*gap));
            int labelSupport=0;
            for(int y=top;y<=bottom;y++) {
                int at=y*width+x;
                byte v=labels[at];
                if((v==STEM_OR_REST || v==SYMBOL || v==CLEF_OR_KEY)
                        && (source[at]&255)<181 && (prepared[at]&255)<191) labelSupport++;
            }

            if(labelSupport<gap*2.55f) continue;

            if(first>=0 && x-last>gap*.45f) {
                seeds.add(new AxisSeed(first,last,peak,maximum));
                first=-1;
                maximum=0;
            }
            if(first<0) first=x;
            last=x;
            if(labelSupport>maximum) {
                maximum=labelSupport;
                peak=x;
            }
        }
        if(first>=0) seeds.add(new AxisSeed(first,last,peak,maximum));
        seeds.sort(java.util.Comparator.comparingInt(AxisSeed::support).reversed());
        var result=new ArrayList<DividerAxis>();
        int attempted=0;
        for(var seed:seeds) {
            if(seed.last()-seed.first()>gap*1.15f) continue;
            if(++attempted>12) break;

            int center=seed.peak();

            var phase=staff.track.at(center);
            float centerGap=phase[1];
            var found=registeredSeedAxis(labels, prepared, source, width, height,
                    center,phase[0],centerGap,staff.slope,open);

            if(found==null && center<points.get(0).x() && points.get(0).x()-center<gap*5) {
                var before=staff.track.at(center-gap*2);
                var after=staff.track.at(center+gap*2);
                float velocity=(after[0]-before[0])/(gap*4);
                found=independentPrefixDivider(labels,prepared,source,width,height,seed,phase[0],centerGap,velocity);
            }
            if(found!=null) {
                result.add(found);
            }
        }
        result.sort(java.util.Comparator.comparingInt(DividerAxis::x));
        return result;
    }

    private static DividerAxis registeredSeedAxis(byte[] labels,byte[] prepared,byte[] source,
            int width,int height,int center,float floor,float gap,float slope,BitSet open) {
        int reach=Math.max(2,Math.round(gap*.4f));
        for(float shift:new float[]{0,-.9f,.9f,-1.6f,1.6f}) {
            float proposed=floor+shift*gap;
            var a=PrintedDirectionStaff.nearbyPrintedRules(source,width,height,center,proposed,gap);
            var b=PrintedDirectionStaff.nearbyPrintedRules(prepared,width,height,center,proposed,gap);
            if(a==null || b==null || Math.abs(a[0]-b[0])>gap*.3f || Math.abs(a[1]-b[1])>gap*.1f) {
                var joint=localContrastFit(source,prepared,width,height,center,proposed,gap,slope);
                if(joint==null) continue;
                a=b=joint;
            }
            float measured=(a[0]+b[0])*.5f, scale=(a[1]+b[1])*.5f;
            if(Math.abs(measured-floor)>gap*1.85f) continue;
            var strongest=(DividerAxis)null;
            for(int x=Math.max(1,center-reach);x<=Math.min(width-2,center+reach);x++) {
                if(!open.get(x)) continue;
                int bottom=Math.round(measured+(x-center)*slope), top=Math.round(bottom-4*scale);
                int score=orientedDividerAt(labels,prepared,source,width,height,x,top,bottom,scale);
                if(score>0 && (strongest==null || score>strongest.ink())) strongest=new DividerAxis(x,score,false);
            }
            if(strongest!=null) return strongest;
        }
        return null;
    }


    private static DividerAxis independentPrefixDivider(byte[] labels,byte[] prepared,byte[] source,
            int width,int height,AxisSeed seed,float floor,float gap,float slope) {
        DividerAxis strongest=null;
        for(int x=seed.first();x<=seed.last();x++) {
            for (float bias:new float[]{0,-.4f,.4f,-.8f,.8f}) {
                float estimate=floor+slope*(x-seed.peak())+bias*gap;
                var a=PrintedDirectionStaff.nearbyPrintedRules(source,width,height,x,estimate,gap);
                var b=PrintedDirectionStaff.nearbyPrintedRules(prepared,width,height,x,estimate,gap);
                if(a==null||b==null||Math.abs(a[0]-b[0])>gap*.25f||Math.abs(a[1]-b[1])>gap*.12f) {
                    a=localContrastFit(source,prepared,width,height,x,estimate,gap,slope);
                    if(a==null)continue;
                }
                if(Math.abs(a[0]-floor)>gap*.85f) continue;
                int strength=orientedDividerAt(labels,prepared,source,width,height,x,
                        Math.round(a[0]-4*a[1]),Math.round(a[0]),a[1]);
                if(strength>0 && (strongest==null||strength>strongest.ink()))
                    strongest=new DividerAxis(x,strength,false);
            }
        }
        return strongest;
    }

    private static boolean sameLocalRailSample(Rail early,Rail first,Rail second,int stride,float gap) {
        if(early==null || early.x()<first.x()-stride || early.x()>second.x()+stride) return false;
        float t=(early.x()-first.x())/(float)(second.x()-first.x());
        return Math.abs(early.floor()-(first.floor()+t*(second.floor()-first.floor())))<=gap*.3f
                && Math.abs(early.gap()-(first.gap()+t*(second.gap()-first.gap())))<=gap*.13f;
    }

    private static void collectRegisteredAxes(List<DividerAxis> axes,Rail a,Rail b,byte[] labels,
            byte[] prepared,byte[] source,int width,int height,boolean closing) {
        collectRegisteredAxes(axes,a,b,labels,prepared,source,width,height,closing,List.of(),0);
    }

    private static void collectRegisteredAxes(List<DividerAxis> axes,Rail a,Rail b,byte[] labels,
            byte[] prepared,byte[] source,int width,int height,boolean closing,List<Integer> retained,int median) {
        boolean separate=closing;
        float slope=(b.floor()-a.floor())/(b.x()-a.x());
        for(int x=a.x();x<b.x();x++) {
            float phase=(x-a.x())/(float)(b.x()-a.x());
            float floor=a.floor()+(b.floor()-a.floor())*phase;
            float gap=a.gap()+(b.gap()-a.gap())*phase;
            int top=Math.round(floor-4*gap),bottom=Math.round(floor);
            int ink=orientedDividerAt(labels,prepared,source,width,height,x,top,bottom,gap);
            if(ink==0 && !closing)

                ink=registeredAlternateFlankDivider(labels,prepared,source,width,height,x,top,bottom,gap,
                        unusuallyWideRegisteredBar(retained,median,x,gap)?Math.round(gap*.25f):0);
            if(ink==0) continue;
            if(closing && (!ClosedStaffBarPhase.provesClosingRule(source,width,height,x,floor,gap)
                    || !ClosedStaffBarPhase.provesClosingRule(prepared,width,height,x,floor,gap)
                    || !closedCurvedTail(labels,prepared,source,width,height,x,floor,gap,slope))) continue;
            int last=axes.size()-1;
            var axis=new DividerAxis(x,ink,closing);
            if(separate || last<0 || x-axes.get(last).x()>gap*.8f) axes.add(axis);
            else if(ink>axes.get(last).ink()) axes.set(last,axis);
            separate=false;
        }
    }

    private static void recoverLocalSingleStaffTails(List<SystemRun> systems, byte[] labels,
            byte[] prepared, byte[] source, int width, int height, SelectedMeasureOrigins origins) {
        if (prepared == null || source == null || source == prepared || source.length != prepared.length)
            return;
        for (int index=0;index<systems.size();index++) {
            var old = systems.get(index);
            if (old.members.size()!=1 || old.boundaries.size()<4) continue;
            var updated = extendedLocalSingleStaffTail(old,labels,prepared,source,width,height);

            if (updated != old) {
                if (origins != null) {
                    var r=updated.firstStaff;
                    origins.reframedTrack(old.firstStaff,r,r.gap,r.left,r.right,r.slope,r.track);
                    if (updated.continuationLastRail > old.boundaries.get(old.boundaries.size()-1))
                        origins.markVerifiedSuffix(r,old.boundaries.get(old.boundaries.size()-1),updated.continuationLastRail);

                }
                systems.set(index,updated);
            }
        }
    }

    private static SystemRun extendedLocalSingleStaffTail(SystemRun system, byte[] labels,
            byte[] prepared, byte[] source, int width, int height) {

        return extendedLocalSingleStaffTail(system, labels, prepared, source, width, height, false);
    }

    private static SystemRun extendedLocalSingleStaffTail(SystemRun system, byte[] labels,
            byte[] prepared, byte[] source, int width, int height, boolean dense) {
        var staff=system.firstStaff;
        var cuts=system.boundaries;
        int right=cuts.get(cuts.size()-1);
        float gap=staff.gap;
        if (staff.track==null || gap<10 || gap>28 || right>=width-gap*6) return system;
        int stride=Math.round(gap*(dense ? 1.25f : 2.5f));
        List<Rail> points = new ArrayList<>();
        for (int x = Math.max(staff.left()+stride,right-stride*(dense ? 14 : 7)); x < width-stride*2; x+=stride) {
            var original = staff.track() == null ? new float[]{staff.bottom(),gap} : staff.track().at(x);
            Rail previous = points.isEmpty() ? null : points.get(points.size()-1);
            Rail earlier = points.size()<2 ? null : points.get(points.size()-2);
            float pace = earlier == null ? 0 : (previous.floor()-earlier.floor())/(previous.x()-earlier.x());
            if (previous != null && x-previous.x()>stride*(dense ? 5 : 3)) break;
            float forecast = previous == null ? original[0] : previous.floor()+pace*(x-previous.x());
            float spacing = previous == null ? original[1] : previous.gap();
            var a = PrintedDirectionStaff.nearbyPrintedRules(source,width,height,x,forecast,spacing);
            var b = PrintedDirectionStaff.nearbyPrintedRules(prepared,width,height,x,forecast,spacing);

            if (a==null || b==null || Math.abs(a[0]-b[0])>gap*.3f || Math.abs(a[1]-b[1])>gap*.1f) {
                if (earlier == null) continue;
                var faint = localContrastFit(source,prepared,width,height,x,forecast,spacing,pace);
                if (faint == null) continue;
                a = b = faint;
            }

            float floor = (a[0]+b[0])*.5f;
            if (Math.abs(floor-forecast)>gap*(previous==null?1.6f:.8f)) continue;
            points.add(new Rail(x,floor,(a[1]+b[1])*.5f));
        }


        if (points.isEmpty() || points.get(points.size()-1).x() < right+2*gap) return system;
        int lastMeasured=points.get(points.size()-1).x();
        if (points.size() >= 3) {
            Rail a=points.get(points.size()-2), b=points.get(points.size()-1);
            if (b.x()-a.x()<=stride)
                points.add(new Rail(b.x()+stride,b.floor()+b.floor()-a.floor(),b.gap()));
        }
        var revived = new ArrayList<Integer>();
        int bestAxis=-1,bestScore=0,lastHit=-1;
        for (int i=1;i<points.size();i++) {
            var a=points.get(i-1); var b=points.get(i);
            if (b.x()-a.x()>stride*2) continue;
            for (int x=Math.max(a.x(),right-Math.round(gap)); x<b.x(); x++) {
                float t=(x-a.x())/(float)(b.x()-a.x());
                float floor=a.floor()+(b.floor()-a.floor())*t;
                float spacing=a.gap()+(b.gap()-a.gap())*t;
                int top=Math.round(floor-4*spacing), bottom=Math.round(floor);
                int score=orientedDividerAt(labels,prepared,source,width,height,x,top,bottom,spacing);
                if (score==0 && x>=lastMeasured-gap*.6f
                        && ClosedStaffBarPhase.provesClosingRule(source,width,height,x,floor,spacing)
                        && ClosedStaffBarPhase.provesClosingRule(prepared,width,height,x,floor,spacing)) {
                    float slope=(b.floor()-a.floor())/(b.x()-a.x());
                    if (closedCurvedTail(labels,prepared,source,width,height,x,floor,spacing,slope))
                        score=1;
                }
                if (score==0) continue;
                if (bestAxis>=0 && x-lastHit>gap*.6f) {
                    revived.add(bestAxis);
                    bestAxis=-1;
                    bestScore=0;
                }
                if (score>bestScore) {
                    bestAxis=x;
                    bestScore=score;
                }
                lastHit=x;
            }
        }
        if(bestAxis>=0) revived.add(bestAxis);
        if (revived.isEmpty() || revived.get(revived.size()-1)<right+gap*2) return system;
        var corrected=new ArrayList<>(cuts.subList(0,cuts.size()-1));
        for (int x:revived) {
            if (x-corrected.get(corrected.size()-1)>=gap*2.8f) corrected.add(x);
        }
        int end=corrected.get(corrected.size()-1);

        if (end<=right || corrected.size()>cuts.size()+4) return system;
        if (dense) {
            boolean witnessed = false;
            for (int i = 1; i < points.size(); i++) {
                var a = points.get(i - 1);
                var b = points.get(i);
                if (a.x() > end || b.x() < end || b.x() - a.x() > 2 * stride) continue;
                float t = (end - a.x()) / (float)(b.x() - a.x());
                float floor = a.floor() + (b.floor() - a.floor()) * t;
                float spacing = a.gap() + (b.gap() - a.gap()) * t;
                float slope = (b.floor() - a.floor()) / (b.x() - a.x());
                witnessed = closedCurvedTail(labels, prepared, source, width, height, end, floor, spacing, slope);
                break;
            }
            if (!witnessed) return system;
        }
        // Keep the established part of the track. Only the locally registered part is replaced.
        var pitch = new ArrayList<float[]>();
        int anchor=points.get(0).x();
        for (int x=staff.left();x<anchor;x+=stride) {
            var phase=staff.track.at(x);
            pitch.add(new float[]{x,phase[0],phase[1]});
        }
        for (var rail:points) pitch.add(new float[]{rail.x(),rail.floor(),rail.gap()});

        if (dense) return continuedSingleStaff(staff, end, Math.min(lastMeasured, end),
                List.copyOf(corrected), new StaffPitchTrack(pitch));
        int firstProved = lastMeasured;
        int previous = lastMeasured;
        for (int i = points.size() - 1; i >= 0; i--) {
            int x = points.get(i).x();
            if (x > lastMeasured) continue;
            if (previous - x > stride * 2) break;
            firstProved = x;
            previous = x;
        }
        int lastProved = firstProved <= right ? Math.min(lastMeasured,end) : -1;
        return continuedSingleStaff(staff,end,lastProved,List.copyOf(corrected),new StaffPitchTrack(pitch));
    }




    /** Use an independently located terminal after the established geometry repairs have run. */
    private static void recoverDisputedStaffTails(List<SystemRun> systems, byte[] labels, byte[] prepared,
            byte[] source, int width, int height, SelectedMeasureOrigins origins) {
        if (source != null && source != prepared && source.length == prepared.length) {
            for (int i = 0; i < systems.size(); i++) {
                var prior = systems.get(i);
                if (prior.members.size() != 1 || prior.boundaries.size() < 4) continue;
                var updated = traceDisputedTail(prior, labels, prepared, source, width, height);
                if (prior == updated && !nearFiniteStaffClosing(prior.firstStaff, source, prepared, width, height,
                        prior.boundaries.get(prior.boundaries.size() - 1))) {
                    updated = extendedLocalSingleStaffTail(prior, labels, prepared, source, width, height, true);
                }
                if (prior == updated) continue;
                var staff = updated.firstStaff;
                if (origins != null) {
                    origins.reframedTrack(prior.firstStaff, staff, staff.gap, staff.left, staff.right, staff.slope, staff.track);
                    origins.markCurvedOwnership(staff, prior.boundaries.get(prior.boundaries.size()-1),
                            updated.continuationLastRail);
                }
                systems.set(i, updated);
            }
        }
    }

    private static SystemRun traceDisputedTail(SystemRun system, byte[] labels, byte[] prepared, byte[] source,
            int width,int height) {
        var staff = system.firstStaff;
        var cuts = system.boundaries;
        float gap = staff.gap;
        int terminal = cuts.get(cuts.size()-1), prefix = cuts.get(cuts.size()-2);
        if (staff.track == null || gap < 10 || gap > 25 || terminal < width*.53f || terminal > width-gap*5
                || prefix < width*.42f) return system;

        var seeds = registeredOwnerSamples(staff,prepared,source,width,height,.12f,prefix);
        Rail seed = seeds.isEmpty() ? null : seeds.get(seeds.size()-1);
        if (seed == null || prefix-seed.x()>12*gap || seeds.size()<4) {
            var local = localVerifiedTailSeed(staff, prepared, source, width, height, prefix);
            if (local != null) seed = local;
        }
        if (seed == null || prefix - seed.x() > 24*gap) return system;
        int stop = Math.min(width-Math.round(gap*3),terminal+Math.round(gap*22));
        var trace = traceCurvedClosing(source,prepared,width,height,seed,stop);
        if (trace.size()<10) return system;

        var axes = new ArrayList<CurveCut>();
        int spacing = Math.round(gap*3);
        for (int i=2;i<trace.size()-1;i++) {
            var a=trace.get(i-1); var b=trace.get(i);
            var first=a.rail(); var last=b.rail();
            if (last.x()<prefix+spacing || Math.min(a.rails(),b.rails())<3
                    || Math.max(a.rails(),b.rails())<4 || trace.get(i-2).rails()<3) continue;
            float slope=(last.floor()-first.floor())/(last.x()-first.x());
            for(int x=Math.max(first.x(),prefix+spacing);x<last.x();x++) {
                float t=(x-first.x())/(float)(last.x()-first.x());
                float floor=first.floor()+(last.floor()-first.floor())*t;
                float g=first.gap()+(last.gap()-first.gap())*t;
                int strength=0; boolean cap=false;
                for(int dy=-2;dy<=2;dy++) for(float scale : new float[]{.97f,1f,1.03f}) {
                    float phase=floor+dy, scaleGap=g*scale;
                    if(!ClosedStaffBarPhase.provesClosingRule(source,width,height,x,phase,scaleGap)
                            || !ClosedStaffBarPhase.provesClosingRule(prepared,width,height,x,phase,scaleGap)) continue;
                    int score=orientedDividerAt(labels,prepared,source,width,height,x,
                            Math.round(phase-4*scaleGap),Math.round(phase),scaleGap);
                    if(score==0) continue;
                    boolean closes=closedCurvedTail(labels,prepared,source,width,height,x,phase,scaleGap,slope);
                    if((closes && !cap) || closes==cap && score>strength) {
                        cap=closes;strength=score;
                    }
                }
                if (strength==0) continue;
                var cut=new CurveCut(x,strength,cap);
                if (axes.isEmpty() || axes.get(axes.size()-1).x() + gap*.84f < x) axes.add(cut);
                else {
                    var prior=axes.get(axes.size()-1);
                    if(cap && !prior.cap() || cap==prior.cap() && strength>prior.score())
                        axes.set(axes.size()-1,cut);
                }
            }
        }
        // At a real end the first sample outside the staff necessarily has no rails.
        for(int i=3;i<trace.size()-2;i++) {
            var a=trace.get(i-1); var b=trace.get(i);
            if(a.rails()<3 || b.rails()>2 || trace.get(i+1).rails()>2 || trace.get(i+2).rails()>2
                    || trace.get(i-2).rails()<4 || trace.get(i-3).rails()<3) continue;
            var last=a.rail(); var prior=trace.get(i-2).rail();
            if(last.x()<terminal+gap || last.x()>stop) continue;
            float slope=(last.floor()-prior.floor())/(last.x()-prior.x());
            CurveCut cap=null;
            int fringedEnd=Math.min(b.rail().x()+Math.round(gap*.7f),trace.get(i+1).rail().x());
            for(int x=last.x()-Math.round(gap*.35f);x<fringedEnd;x++) {
                float g=last.gap();
                float hint=last.floor()+slope*(x-last.x());
                for(int dy=-3;dy<=3;dy++) {
                    float phase=hint+dy;
                    if(!ClosedStaffBarPhase.provesClosingRule(source,width,height,x,phase,g)
                            || !ClosedStaffBarPhase.provesClosingRule(prepared,width,height,x,phase,g)
                            || !closedCurvedTail(labels,prepared,source,width,height,x,phase,g,slope)) continue;
                    int score=orientedDividerAt(labels,prepared,source,width,height,x,
                            Math.round(phase-4*g),Math.round(phase),g);
                    if(cap==null || score>cap.score()) cap=new CurveCut(x,score,true);
                }
            }
            if(cap!=null && (axes.isEmpty() || axes.get(axes.size()-1).x()+gap*.84f<cap.x())) axes.add(cap);
        }
        if(axes.isEmpty() || !axes.get(axes.size()-1).cap()) {
            List<float[]> observed=new ArrayList<>();
            for(int i=0;i<trace.size();i++) {
                var sample=trace.get(i);
                var r=sample.rail();
                if(sample.rails()>=4) observed.add(new float[]{r.x(),r.floor(),r.gap()});
                if(i<4 || i+2>=trace.size() || r.x()<terminal+gap || sample.rails()>2
                        || trace.get(i+1).rails()>2 || trace.get(i+2).rails()>2 || observed.size()<4)continue;
                var track=new StaffPitchTrack(observed);
                var courtesy=CourtesyCancellationClosing.atTracedEnding(labels,prepared,source,width,height,r.x(),gap,track);
                if(courtesy!=null) {
                    int cap=courtesy.boundary();
                    if(cap>=terminal+2*gap && (axes.isEmpty()||cap>axes.get(axes.size()-1).x()+gap*2)) {
                        recoverCourtesyDividers(axes,trace,labels,prepared,source,width,height,prefix,cap,gap);
                        axes.add(new CurveCut(cap,0,true));
                    }
                }
                break;
            }
        }
        if (axes.size()<2 || axes.size()>4 || !axes.get(axes.size()-1).cap()) return system;
        int end=axes.get(axes.size()-1).x();
        if(end < terminal+2*gap) return system;
        int previous=prefix;
        for(int i=0;i<axes.size();i++) {
            var axis=axes.get(i);
            if(axis.x()-previous<spacing || i<axes.size()-1&&axis.cap()) return system;
            previous=axis.x();
        }
        var replacement=new ArrayList<>(cuts.subList(0,cuts.size()-1));
        for(var axis:axes) replacement.add(axis.x());
        var points=new ArrayList<float[]>();
        for(int x=staff.left;x<seed.x();x+=Math.round(gap)) {
            var phase=staff.track.at(x);
            points.add(new float[]{x,phase[0],phase[1]});
        }
        int lastRail=prefix;
        for(var point:trace) {
            Rail rail=point.rail();
            points.add(new float[]{rail.x(),rail.floor(),rail.gap()});
            if(rail.x()>=end) break;
            if(point.rails()>=3) lastRail=rail.x();
        }
        if(lastRail<end-2*gap)return system;
        return continuedSingleStaff(staff,end,lastRail,List.copyOf(replacement),new StaffPitchTrack(points));
    }

    private static Rail localVerifiedTailSeed(StaffRun staff,byte[] prepared,byte[] source,
            int width,int height,int prefix) {
        float nominal=staff.gap;
        int step=Math.round(nominal*1.25f);
        for(int x=prefix-step;x>=Math.max(staff.left+step,prefix-12*step);x-=step) {
            var a=staff.track.at(x-step);
            var b=staff.track.at(x+step);
            float slope=(b[0]-a[0])/(2*step);
            var base=staff.track.at(x);
            for(float shift:new float[]{0,-.55f,.55f,-1.1f,1.1f}) {
                float hint=base[0]+shift*nominal;
                var center=localContrastFit(source,prepared,width,height,x,hint,base[1],slope);
                if(center==null)continue;
                var left=localContrastFit(source,prepared,width,height,x-step,center[0]-slope*step,center[1],slope);
                var right=localContrastFit(source,prepared,width,height,x+step,center[0]+slope*step,center[1],slope);
                if(left!=null && right!=null && Math.abs(left[0]+right[0]-2*center[0])<nominal*.25f)
                    return new Rail(x,center[0],center[1]);
            }
        }
        return null;
    }

    private static void recoverCourtesyDividers(List<CurveCut> axes,List<CurveSample> trace,
            byte[] labels,byte[] prepared,byte[] source,int w,int h,int prefix,int cap,float gap) {
        for(int i=2;i+1<trace.size();i++) {
            var a=trace.get(i-1);var b=trace.get(i);
            if(Math.min(a.rails(),b.rails())<3 || Math.max(a.rails(),b.rails())<4) continue;
            var left=a.rail();var right=b.rail();
            for(int x=Math.max(left.x(),prefix+Math.round(gap*3));x<Math.min(right.x(),cap-3*gap);x++) {
                final int at=x;
                if(axes.stream().anyMatch(axis->Math.abs(axis.x()-at)<gap*1.2f))continue;
                float t=(x-left.x())/(float)(right.x()-left.x());
                float bottom=left.floor()+t*(right.floor()-left.floor());
                float spacing=left.gap()+t*(right.gap()-left.gap());
                for(int dy=-2;dy<=2;dy++) {
                    float floor=bottom+dy;
                    int hi=Math.round(floor-4*spacing),lo=Math.round(floor);
                    if(!ClosedStaffBarPhase.provesClosingRule(source,w,h,x,floor,spacing)
                            || !ClosedStaffBarPhase.provesClosingRule(prepared,w,h,x,floor,spacing)
                            || ClosedHeadBarlineGuard.attached(source,w,h,x,hi,lo,spacing)
                            || ClosedHeadBarlineGuard.attached(prepared,w,h,x,hi,lo,spacing))continue;
                    axes.add(new CurveCut(x,0,false));
                    break;
                }
            }
        }
        axes.sort(java.util.Comparator.comparingInt(CurveCut::x));
    }

    private static void retireFalseMarginSystems(List<SystemRun> systems,byte[] labels,byte[] prepared,
            byte[] source,int width,int height,SelectedMeasureOrigins origins) {
        if(source==null||prepared==null||source==prepared||source.length!=prepared.length||systems.size()<6)
            return;
        for(int k=0;k<systems.size();k++) {
            var old=systems.get(k);
            var staff=old.firstStaff;
            var cuts=old.boundaries;
            float gap=staff.gap;
            int last=cuts.size()-1;
            if(old.members.size()!=1||staff.track==null||last<5||gap<9||gap>23
                    || cuts.get(last)<width*.90f || cuts.get(last-1)<width*.83f)continue;
            var marks=registeredOwnerSamples(staff,prepared,source,width,height);
            if(marks.size()<8)continue;
            var a=marks.get(marks.size()-2);var b=marks.get(marks.size()-1);
            if(b.x()-a.x()>gap*3 || cuts.get(last-1)-b.x()<gap*12)continue;
            float slope=(b.floor()-a.floor())/(b.x()-a.x());
            if(Math.abs(slope)>.43f)continue;
            int active=0,railEnd=-1;
            int next=Math.min(cuts.get(last-1),b.x()+Math.round(gap*7));
            for(int x=b.x();x<=next;x++) {
                float floor=b.floor()+slope*(x-b.x());
                if(projectedMarginRails(source,prepared,width,height,x,floor,b.gap(),true)<4)continue;
                active++;
                railEnd=x;
            }
            if(active<gap*1.6f || railEnd<b.x()+gap*1.3f || railEnd>=next-gap*2)continue;
            int edge=railEnd+Math.max(2,Math.round(gap*.23f));
            int suffix=cuts.get(last);
            int stride=Math.max(3,Math.round(gap*.28f));
            int weakRun=0, pairedRun=0;
            boolean rejected=false;
            for(int x=edge+stride;x<=Math.min(width-2,suffix);x+=stride) {
                float floor=b.floor()+slope*(x-b.x());
                int rails=projectedMarginRails(source,prepared,width,height,x,floor,b.gap(),false);

                int paired=projectedMarginRails(source,prepared,width,height,x,floor,b.gap(),true);
                weakRun=rails>=3?weakRun+stride:0;
                pairedRun=paired>=4?pairedRun+stride:0;
                // Discrete marks far apart do not re-establish a printed staff.
                if(weakRun>=gap*2.4f || pairedRun>=gap*.55f) {
                    rejected=true;
                    break;
                }

                // Count real semantic support before treating missing rails as empty.
                int top=Math.max(0,Math.round(floor-gap*5.65f));
                int bottom=Math.min(height-1,Math.round(floor+gap*1.6f));
                for(int y=top;y<=bottom;y++) {
                    int at=y*width+x;

                    if(labels[at]==NOTEHEAD && (source[at]&255)<145 && (prepared[at]&255)<145
                            && marginHasCoherentHead(labels,source,prepared,width,height,x,y,gap)) {
                        rejected=true;
                        break;
                    }

                }
                if(rejected)break;
            }
            if(rejected)continue;
            int keep=last-1;
            while(keep>0 && cuts.get(keep)>=edge-gap*2.5f)keep--;
            if(last-keep<2 || edge-cuts.get(keep)>gap*13 || edge-cuts.get(keep)<gap*4)continue;
            var phase=staff.track.at(cuts.get(keep));
            int x=cuts.get(keep);
            if(!nearFiniteStaffClosing(staff,source,prepared,width,height,x)
                    && orientedDividerAt(labels,prepared,source,width,height,x,
                            Math.round(phase[0]-4*phase[1]),Math.round(phase[0]),phase[1])<=0)continue;
            var amended=new ArrayList<>(cuts.subList(0,keep+1));
            amended.add(edge);
            var replacement=new StaffRun(staff.top,staff.bottom,staff.gap,staff.left,edge,
                    List.copyOf(amended),staff.slope,staff.track);
            if(origins!=null) origins.reframedTrack(staff,replacement,replacement.gap,replacement.left,
                    replacement.right,replacement.slope,replacement.track);
            systems.set(k,new SystemRun(replacement));
        }
    }


    private static boolean marginHasCoherentHead(byte[] labels,byte[] source,byte[] prepared,
            int width,int height,int x,int y,float gap) {
        int radius=Math.max(3,Math.round(gap*.48f));
        int rows=0,ink=0,left=width,right=-1;
        for(int yy=Math.max(0,y-radius);yy<=Math.min(height-1,y+radius);yy++) {
            int run=0;
            for(int xx=Math.max(0,x-radius);xx<=Math.min(width-1,x+radius);xx++) {
                int at=yy*width+xx;
                if(labels[at]!=NOTEHEAD || (source[at]&255)>=145 || (prepared[at]&255)>=145) continue;
                run++;
                left=Math.min(left,xx);
                right=Math.max(right,xx);
            }
            if(run>=gap*.31f)rows++;
            ink+=run;
        }
        return rows>=gap*.31f && right-left+1>=gap*.40f && ink>=gap*gap*.16f;
    }

    private static int projectedMarginRails(byte[] raw,byte[] prepared,int width,int height,int x,
            float floor,float gap,boolean paired) {
        int flank=Math.max(3,Math.round(gap*.28f));
        int count=0;
        for(int line=0;line<5;line++) {
            int y=Math.round(floor-line*gap);
            if(y<flank+3||y>=height-flank-3)return 0;
            for(int dy=-2;dy<=2;dy++) {
                int at=(y+dy)*width+x;
                boolean a=localContrast(raw,width,at,flank)>=14;
                boolean b=localContrast(prepared,width,at,flank)>=21;
                if(paired?a&&b:a||b) {count++;break;}
            }
        }
        return count;
    }

    private record CurveSample(Rail rail, int rails) {}
    private record CurveCut(int x, int score, boolean cap) {}

    /** An overextended singleton may contain a real closing rule near the adjacent row ends. */
    private static void recoverSourceBoundedOverlongEndings(List<SystemRun> systems, byte[] labels,
            byte[] prepared, byte[] source, int width, int height, SelectedMeasureOrigins origins) {
        if (origins == null || source == null || prepared == null || source == prepared
                || source.length != prepared.length) return;
        for (int i = 1; i + 1 < systems.size(); i++) {
            var row = systems.get(i);
            var above = systems.get(i - 1);
            var below = systems.get(i + 1);
            if (row.members.size() != 1 || above.members.size() != 1 || below.members.size() != 1
                    || row.boundaries.size() < 5) continue;
            var staff = row.firstStaff;
            float gap = staff.gap;
            int upper = above.boundaries.get(above.boundaries.size()-1);
            int lower = below.boundaries.get(below.boundaries.size()-1);
            int last = row.boundaries.size()-1;
            int retained = row.boundaries.get(last-1);
            int old = row.boundaries.get(last);
            int vicinity = (upper+lower)/2;
            if (gap < 9 || gap > 24 || Math.abs(upper-lower)>gap*6
                    || old-Math.max(upper,lower)<gap*10
                    || vicinity-retained<gap*7 || Math.abs(above.firstStaff.left-below.firstStaff.left)>gap*10) continue;
            int stop = Math.min(width-Math.round(gap*6),vicinity + Math.round(gap*11));
            OverlongEnding first = null;
            for (int offset : new int[]{-8,-6,-4,-2}) {
                int seed = vicinity+Math.round(offset*gap);
                var evidence = locateOverlongClosing(staff,labels,prepared,source,width,height,seed,vicinity,stop);
                if (evidence == null || old-evidence.edge.x<gap*8 || evidence.edge.x-retained<gap*6) continue;
                var edge = evidence.edge;
                if (first == null) {
                    first = evidence;
                    continue;
                }
                if (Math.abs(first.edge.x-edge.x)>gap*.45f || Math.abs(first.edge.floor-edge.floor)>gap*.27f) break;
                float[] top = above.firstStaff.track == null ? null : above.firstStaff.track.at(first.edge.x);
                float[] bottom = below.firstStaff.track == null ? null : below.firstStaff.track.at(first.edge.x);
                float upperFloor = top == null ? sourcePrefixFloor(above.firstStaff,first.edge.x,width) : top[0];
                float lowerFloor = bottom == null ? sourcePrefixFloor(below.firstStaff,first.edge.x,width) : bottom[0];
                if (first.edge.floor-4*first.edge.gap-upperFloor<gap
                        || lowerFloor-4*below.gap-first.edge.floor<gap) break;

                int start = first.rails.get(0).x;
                var points = new ArrayList<float[]>();
                int proved = start;
                for (var r : first.rails) {
                    if (r.x>=first.edge.x) break;
                    points.add(new float[]{r.x,r.floor,r.gap});
                    proved=r.x;
                }
                points.add(new float[]{first.edge.x,first.edge.floor,first.edge.gap});
                origins.markSourceClosingPitch(staff,new StaffPitchTrack(points),start,proved);
                break;
            }
        }
    }

    /** A wide first bar can conceal a divider when the nominal rails miss the printed staff. */
    private static void recoverUntrackedOpeningDividers(List<SystemRun> systems, byte[] labels,
            byte[] prepared, byte[] source, int width, int height) {
        if (source == null || prepared == null || source == prepared || source.length != prepared.length) return;
        for (var system : systems) {
            if (system.members.size() != 1 || system.boundaries.size() < 5) continue;
            var staff = system.firstStaff;
            float gap = staff.gap;
            int left = system.boundaries.get(0);
            int right = system.boundaries.get(1);
            if (gap < 9 || gap > 24 || right - left < Math.max(gap * 29, medianRegisteredBarWidth(system.boundaries) * 2.3f))
                continue;
            var first = findWideOpeningAxis(staff, labels, prepared, source, width, height, left, right, 4);
            if (first == null) {
                first = findDisplacedOpeningAxis(staff, prepared, source, width, height, left, right);
                if (first == null) continue;
            } else {
                var second = findWideOpeningAxis(staff, labels, prepared, source, width, height, left, right, 6);
                if (second == null || Math.abs(first.x - second.x) > gap * .3f
                        || Math.abs(first.floor - second.floor) > gap * .25f) continue;
            }
            var cuts = new ArrayList<>(system.boundaries);
            cuts.add(1, first.x);
            system.boundaries = List.copyOf(cuts);
        }
    }

    private static Rail findWideOpeningAxis(StaffRun staff, byte[] labels, byte[] prepared, byte[] source,
            int width, int height, int left, int right, int seedGaps) {
        float gap = staff.gap;
        int seed = left + Math.round(gap * seedGaps);
        int stop = right - Math.round(gap * 3);
        var rails = traceLocalClosingRails(staff, prepared, source, width, height, seed, stop, true, true);
        var axes = new ArrayList<CurveCut>();
        var positions = new ArrayList<Rail>();
        for (int i = 2; i + 2 < rails.size(); i++) {
            var a = rails.get(i);
            var z = rails.get(i + 1);
            if (a.x < left + gap * 7 || z.x > right - gap * 7 || z.x - a.x > gap * 1.2f) continue;
            float slope = (z.floor - a.floor) / (z.x - a.x);
            for (int x = a.x; x < z.x; x++) {
                float phase = a.floor + (x - a.x) * slope;
                if (Math.abs(phase - sourcePrefixFloor(staff, x, width)) < gap * .65f
                        || !dividerSeedBetweenRails(labels, width, height, x, phase, a.gap)) continue;
                inspectSourceClosingAxis(axes, positions, labels, prepared, source, width, height,
                        x, phase, a.gap, slope, false);
            }
        }
        return axes.size() == 1 ? positions.get(0) : null;
    }



    /** An oversized accepted interval can conceal a finite divider between its known neighbors. */
    private static void recoverWideInteriorDividers(List<SystemRun> systems, byte[] labels,
            byte[] prepared, byte[] source, int width, int height) {
        if (prepared == null || source == null || source == prepared || source.length != prepared.length) return;
        for (var system : systems) {
            var old = system.boundaries;
            if (system.members.size() != 1 || old.size() < 5 || old.size() > 31) continue;
            var staff = system.firstStaff;
            float gap = staff.gap;
            if (gap < 9 || gap > 24) continue;
            float limit = Math.max(gap * 19, medianRegisteredBarWidth(old) * 1.70f);
            var cuts = new ArrayList<Integer>();
            cuts.add(old.get(0));
            for (int i = 1; i < old.size(); i++) {
                int left = old.get(i - 1), right = old.get(i);
                if (right - left >= limit) {
                    var found = findCorroboratedSpanAxis(staff, prepared, source, width, height, left, right, false, labels);
                    if (found != null) cuts.add(found.x);
                    else recoverRepeatedRules(cuts, staff, labels, prepared, source, width, height,
                            left, right, medianRegisteredBarWidth(old));
                }
                cuts.add(right);
            }
            if (cuts.size() != old.size() && cuts.size() <= 32) system.boundaries = List.copyOf(cuts);
        }
    }

    // Several weakly classified rules can share one interval. Never split it on spacing alone.
    // Require two or more independent finite strokes with matching ink in both rasters.
    static void recoverRepeatedRules(List<Integer> cuts, StaffRun staff, byte[] labels,
            byte[] prepared, byte[] source, int width, int height, int left, int right, float typical) {
        float gap = staff.gap;
        if (right - left < Math.max(21 * gap, 2.4f * typical)) return;
        int inset = Math.round(7 * gap), reach = Math.round(gap);
        int[] rows = new int[5];
        var axes = new ArrayList<Integer>();
        int start = -1;
        for (int x = left + inset; x <= right - inset + 1; x++) {
            int floor = Math.round(dividerStaffFloor(staff, x, width));
            int top = Math.round(floor - 4 * gap);
            rows[0] = top;
            rows[4] = floor;
            boolean ink = x <= right - inset && top >= reach && floor + reach < height
                    && (prepared[((top + floor) / 2) * width + x] & 255) < 150
                    && FiniteBarlineEvidence.isolatedFullHeightRule(prepared, width, height, x, rows, gap, 0);
            if (ink) {
                int hits = 0;
                for (int y = top; y <= floor; y++)
                    if ((source[y * width + x] & 255) < 210) hits++;
                ink = hits >= (floor - top + 1) * .92f;
            }
            if (ink && start < 0) start = x;
            if (ink || start < 0) continue;
            int axis = (start + x - 1) / 2;
            if (x - start > gap * .65f || countLabel(labels, width, height, NOTEHEAD,
                    axis - reach, axis + reach, top - reach, floor + reach) >= gap) return;
            axes.add(axis);
            start = -1;
        }
        if (axes.size() < 2 || axes.size() + cuts.size() > 31) return;
        float average = (right - left) / (axes.size() + 1f);
        if (average < typical * .7f || average > typical * 1.35f) return;
        int previous = left;
        for (int i = 0; i <= axes.size(); i++) {
            int next = i == axes.size() ? right : axes.get(i);
            if (Math.abs(next - previous - average) > average * .20f) return;
            previous = next;
        }
        cuts.addAll(axes);
    }

    /** A full source axis can anchor a local rail fit when the opening trace has no usable seed. */
    private static Rail findDisplacedOpeningAxis(StaffRun staff, byte[] prepared, byte[] source,
            int width, int height, int left, int right) {
        return findCorroboratedSpanAxis(staff, prepared, source, width, height, left, right, true, null);
    }

    private static Rail findCorroboratedSpanAxis(StaffRun staff, byte[] prepared, byte[] source,
            int width, int height, int left, int right, boolean displacedOpening, byte[] labels) {
        var strict = findSupportedSpanAxis(staff, prepared, source, width, height, left, right,
                displacedOpening, labels, false);
        return strict != null || displacedOpening ? strict
                : findSupportedSpanAxis(staff, prepared, source, width, height, left, right, false, labels, true);
    }

    private static Rail findSupportedSpanAxis(StaffRun staff, byte[] prepared, byte[] source,
            int width, int height, int left, int right, boolean displacedOpening, byte[] labels, boolean interline) {
        float gap = staff.gap;
        int inset = Math.round(gap * 7);
        Rail selected = null;
        int selectedSupport = 0, firstX = -1;
        for (int x = left + inset; x <= right - inset; x++) {
            float hint = sourcePrefixFloor(staff, x, width);
            var span = observedInteriorShaft(source, prepared, width, height, x, hint, gap, !displacedOpening);
            if (span == null) continue;
            var frame = refitShaftRails(source, prepared, width, height, x, span, staff.slope, gap);
            if (frame == null || displacedOpening && Math.abs(frame.floor - hint) < gap * .65f) continue;
            int top = Math.round(frame.floor - 4 * frame.gap);
            int floor = Math.round(frame.floor);
            int tolerance = displacedOpening ? 0 : Math.round(gap * .17f);
            boolean finite = false;
            for (int upper = top - tolerance; upper <= top + tolerance && !finite; upper++) {
                for (int extension = -Math.round(gap * (displacedOpening ? .16f : .32f));
                        extension <= Math.round(gap * .38f); extension++) {
                    if (interline ? finiteInterlineAxis(prepared, source, width, height,
                                    x, upper, floor + extension, frame.gap)
                            : finitePrefixRule(prepared, source, width, height, x, upper, floor + extension, frame.gap)
                                    || !displacedOpening && isolatedInteriorAxis(labels, prepared, source,
                                            width, height, x, upper, floor + extension, frame.gap)) {
                        finite = true;
                        break;
                    }
                }
            }
            if (!finite) continue;
            if (firstX < 0) firstX = x;
            else if (x - firstX > gap * .58f) return null;
            if (span.support > selectedSupport) {
                selected = frame;
                selectedSupport = span.support;
            }
        }
        return selected;
    }

    /** Verify the axis between staff rules, where horizontal ink cannot hide its contrast. */
    private static boolean finiteInterlineAxis(byte[] prepared,byte[] source,int width,int height,
            int x,int top,int bottom,float gap) {
        int reach=Math.round(gap), lean=Math.round(gap*.7f);
        if (top<reach || bottom+reach>=height || x<reach+lean || x+reach+lean>=width
                || ClosedHeadBarlineGuard.attached(source,width,height,x,top,bottom,gap)) return false;
        for (int delta=-lean;delta<=lean;delta++) {
            int from=x-delta/2,to=from+delta;
            if(!FiniteBarlineEvidence.axisEndsAt(source,width,height,from,top,-1,gap)
                    || !FiniteBarlineEvidence.axisEndsAt(prepared,width,height,from,top,-1,gap)
                    || !FiniteBarlineEvidence.axisEndsAt(source,width,height,to,bottom,1,gap)
                    || !FiniteBarlineEvidence.axisEndsAt(prepared,width,height,to,bottom,1,gap)) continue;
            if (interlineStroke(prepared,source,width,from,to,top,bottom,gap)) return true;
        }
        return false;
    }

    private static boolean interlineStroke(byte[] prepared,byte[] raw,int width,int from,int to,int top,int bottom,float gap) {
        if (bottom<=top) return false;
        int reach=Math.max(4,Math.round(gap*.38f)), radius=Math.max(1,Math.round(gap*.11f));
        if (Math.min(from,to)<reach || Math.max(from,to)+reach>=width) return false;
        float line=(bottom-top)*.25f;
        for (int part=0;part<4;part++) {
            int begin=Math.round(top+(part+.20f)*line);
            int end=Math.round(top+(part+.80f)*line);
            int hits=0;
            for(int y=begin;y<=end;y++) {
                int x=from+Math.round((to-from)*(y-top)/(float)(bottom-top));
                int at=y*width+x;
                int rawEdge=Math.min(raw[at-reach]&255,raw[at+reach]&255);
                int prepEdge=Math.min(prepared[at-reach]&255,prepared[at+reach]&255);
                for(int dx=-radius;dx<=radius;dx++) {
                    int a=raw[at+dx]&255,b=prepared[at+dx]&255;
                    if(a<169&&b<169&&a+14<=rawEdge&&b+16<=prepEdge) {
                        hits++;
                        break;
                    }
                }
            }
            if(hits<(end-begin+1)*.87f)return false;
        }
        return true;
    }


    private static boolean isolatedInteriorAxis(byte[] labels, byte[] prepared, byte[] source,
            int width, int height, int x, int top, int bottom, float gap) {
        int lean = Math.round(gap * .7f), radius = Math.round(gap);
        if (top < radius + 3 || bottom + radius >= height || x < 2 * radius || x + 2 * radius >= width
                || countLabel(labels, width, height, NOTEHEAD, x-radius, x+radius,
                        top-radius, bottom+radius) >= gap
                || ClosedHeadBarlineGuard.attached(source, width, height, x, top, bottom, gap)) return false;
        for (int shift = -lean; shift <= lean; shift++) {
            int from = x - shift/2, to = from + shift;
            if (!FiniteBarlineEvidence.axisEndsAt(source, width, height, to, bottom, 1, gap)
                    || !FiniteBarlineEvidence.axisEndsAt(prepared, width, height, to, bottom, 1, gap)
                    || !joinedStroke(prepared, source, width, from, to, top, bottom, gap, .90f)) continue;
            if (printedAxisDisconnects(source, width, from, top, gap, shift, bottom - top)
                    && printedAxisDisconnects(prepared, width, from, top, gap, shift, bottom - top)) return true;
        }
        return false;
    }

    /** Detached ink above a rule does not lengthen the rule. Follow connected ink from inside the staff. */
    private static boolean printedAxisDisconnects(byte[] gray, int width, int from, int top, float gap,
            int lean, int staffHeight) {
        int flank = Math.round(gap * .55f), reach = Math.max(2, Math.round(gap * .25f));
        int limit = Math.round(gap * .65f);
        int active = 0, previousX = from;
        for (int offset = -2; offset <= limit; offset++) {
            int x = Math.round(from - (float) offset * lean / staffHeight);
            int center = (top - offset) * width + x, ink = 0;
            for (int dx = -reach; dx <= reach; dx++) {
                int at = center + dx;
                int paper = Math.min(gray[at - flank] & 255, gray[at + flank] & 255);
                if ((gray[at] & 255) < 192 && (gray[at] & 255) + 12 <= paper) ink |= 1 << (dx + reach);
            }
            if (offset == -2) {
                if (ink == 0) return false;
                active = ink;
            } else {
                int delta = previousX - x;
                int aligned = delta < 0 ? active >>> -delta : active << delta;
                active = ink & (aligned | aligned << 1 | aligned >>> 1);
                if (active == 0) return offset >= 0 && offset <= limit / 2;
            }
            previousX = x;
        }
        return false;
    }

    private static void recoverCurvedOpeningSpans(List<SystemRun> systems, byte[] labels, byte[] prepared,
            byte[] source, int width, int height, SelectedMeasureOrigins origins) {
        if (source == null || prepared == null || source == prepared || source.length != prepared.length) return;
        for (int i = 1; i < systems.size(); i++) {
            var row = systems.get(i);
            var staff = row.firstStaff;
            var cuts = row.boundaries;
            float gap = staff.gap;
            if (row.members.size() != 1 || cuts.size() < 5 || staff.track == null || gap < 8 || gap > 24)
                continue;
            int left = cuts.get(0), right = cuts.get(1);
            var above = systems.get(i-1);
            var below = i + 1 < systems.size() ? systems.get(i+1) : above;
            int neighbor = Math.max(above.firstStaff.left, below.firstStaff.left);
            boolean clipped = above.members.size() == 1 && below.members.size() == 1
                    && left - neighbor >= gap * 12;
            boolean crowded = right-left >= Math.max(gap*29, medianRegisteredBarWidth(cuts.subList(1,cuts.size()))*2.5f);
            if (!clipped && !crowded) continue;
            int fixed = clipped ? left : right;
            int limit = clipped ? Math.max(Math.round(gap*9),Math.min(above.firstStaff.left,below.firstStaff.left)-Math.round(gap*2.5f)) : left;
            var anchor = openingShaftAnchor(staff, prepared, source, width, height, fixed);
            if (anchor == null) continue;
            var proposals = new ArrayList<List<Rail>>();
            boolean recovered = false;
            for (int offset : (clipped ? new int[]{0,-2,-4} : new int[]{7,9,11})) {
                int seed = anchor.x-Math.round(offset*gap);
                for (float slope : new float[]{-.12f,-.18f,-.06f}) {
                    float hint = anchor.floor+(seed-anchor.x)*slope;
                    var start = offset == 0 ? anchor
                            : findOpeningSeed(source, prepared, width, height, seed, hint, anchor.gap, slope);
                    if (start == null) continue;
                    var trace = traceOpeningToLeft(source, prepared, width, height, start, limit, slope);
                    if (trace.size() < 9 || trace.get(trace.size()-1).x > limit+gap*4) continue;
                    var axes = openingDividersOnTrack(trace, labels, prepared, source, width, height,
                            limit, fixed, gap);
                    if (axes.size() != (clipped ? 1 : 2)) continue;
                    int n = 0;
                    for (var old : proposals) {
                        int k = 0;
                        while (k < old.size() && Math.abs(old.get(k).x-axes.get(k).x) <= gap*.48f) k++;
                        if (k == old.size()) {
                            n = k;
                            break;
                        }
                    }
                    if (n == 0) {
                        proposals.add(axes);
                        break;
                    }
                    int startX = clipped ? openingRailStart(source, prepared, width, height, trace, limit) : left;
                    if (startX < 0 || axes.get(0).x-startX < gap*6) break;
                    var bounds = new ArrayList<Integer>();
                    bounds.add(startX);
                    for (var axis : axes) bounds.add(axis.x);
                    bounds.addAll(cuts.subList(clipped ? 0 : 1,cuts.size()));
                    if (!clipped) {
                        if (origins != null) {
                            var points = openingSamples(trace);
                            points.add(new float[]{anchor.x, anchor.floor, anchor.gap});
                            retainCrowdedOpening(staff, origins, points, fixed);
                        }
                        row.boundaries = List.copyOf(bounds);
                        recovered = true;
                        break;
                    }
                    var next = new StaffRun(staff.top, staff.bottom, staff.gap, startX, staff.right,
                            List.copyOf(bounds), staff.slope, staff.track);
                    if (origins != null) {
                        origins.replaced(staff,next,next.gap,next.left,next.right,next.slope,next.track);
                        var points = openingSamples(trace);
                        origins.markRecoveredOpening(next,new StaffPitchTrack(points),
                                trace.get(trace.size()-1).x,Math.min(left,trace.get(0).x),left);
                    }
                    var restored = new SystemRun(next);
                    restored.continuationLastRail = row.continuationLastRail;
                    restored.untimedHeaderCut = row.untimedHeaderCut;
                    systems.set(i,restored);
                    break;
                }
                if (recovered || systems.get(i) != row) break;
            }
        }
    }

    private static ArrayList<float[]> openingSamples(List<Rail> trace) {
        var points = new ArrayList<float[]>(trace.size() + 1);
        for (int j = trace.size() - 1; j >= 0; j--) {
            var sample = trace.get(j);
            points.add(new float[]{sample.x, sample.floor, sample.gap});
        }
        return points;
    }

    // A crowded opening keeps the old left edge, but its original straight
    // extrapolation can lie on the preceding system. Keep the two-plane trace
    // that proved the new dividers, bounded by the original measured shaft.
    static void retainCrowdedOpening(StaffRun staff, SelectedMeasureOrigins origins,
            List<float[]> points, int fixed) {
        if (staff.track == null || points.size() < 10) return;
        var member = origins.member(staff, staff.gap, staff.left, staff.right, staff.slope, staff.track);
        if (member.recoveredOpening != null || member.registeredPitch != null
                || member.verifiedSuffix != null && member.verifiedSuffix.spans().stream().anyMatch(s -> s.left() <= fixed))
            return;
        var first = points.get(0);
        var end = points.get(points.size() - 1);
        if (first[0] < staff.left || first[0] > staff.left + staff.gap * 4
                || Math.abs(end[0] - fixed) > 3 || fixed > staff.right
                || Math.abs(staff.track.at(first[0])[0] - first[1]) < staff.gap * 1.5f) return;
        int displaced = 0;
        for (int i = 0; i < points.size(); i++) {
            var p = points.get(i);
            if (staff.track.verifiedAt(p[0])) return;
            if (i > 0) {
                var prior = points.get(i - 1);
                float dx = p[0] - prior[0];
                if (dx <= 0 || Math.abs(p[1] - prior[1]) > .32f * dx
                        || Math.abs(p[2] - prior[2]) > .15f * prior[2]) return;
            }
            if (Math.abs(staff.track.at(p[0])[0] - p[1]) >= staff.gap) displaced++;
        }
        if (displaced >= 3)
            origins.markRecoveredOpening(staff, new StaffPitchTrack(points),
                    Math.round(first[0]), Math.min(fixed, Math.round(end[0])), fixed);
    }

    private static Rail openingShaftAnchor(StaffRun staff, byte[] prepared, byte[] source,
            int width, int height, int expected) {
        for (int d : new int[]{0,-1,1,-2,2,-3,3}) {
            int x = expected+d;
            var shaft = observedInteriorShaft(source,prepared,width,height,x,sourcePrefixFloor(staff,x,width),
                    staff.gap,true);
            if (shaft == null) continue;
            var fitted = refitShaftRails(source,prepared,width,height,x,shaft,staff.slope,staff.gap);
            if (fitted == null) continue;
            for (int delta : new int[]{0,-1,1,-2,2,-3,3}) {
                float floor = fitted.floor+delta;
                if (finitePrefixRule(prepared,source,width,height,x,Math.round(floor-4*fitted.gap),
                        Math.round(floor),fitted.gap)) return new Rail(x,floor,fitted.gap);
            }
        }
        return null;
    }

    private static Rail findOpeningSeed(byte[] source,byte[] prepared,int w,int h,int x,float floor,
            float gap,float slope) {
        for(float phase:new float[]{0,-.25f,.25f,-.5f,.5f}) {
            for(float scale:new float[]{1,1.07f,1.14f,1.20f}) {
                var candidate=openingRailSample(source,prepared,w,h,x,floor+phase*gap,gap*scale,slope);
                if(candidate!=null)return candidate;
            }
        }
        int first=Math.round(gap), last=Math.round(gap*3.4f), flank=Math.round(gap*.28f);
        if (x-last<0||x+last>=w) return null;
        int best=0;
        Rail selected=null;
        for (int y=Math.round(floor-gap*.74f);y<=floor+gap*.74f;y++) {
            for (float scale:new float[]{.98f,1.04f,1.10f,1.16f,1.22f}) {
                float spacing=gap*scale;
                for (float lean=slope-.12f;lean<=slope+.121f;lean+=.04f) {
                    int a=fittedRailFlank(source,prepared,w,h,x,y,spacing,lean,-1,first,last,flank);
                    if (a==0)continue;
                    int b=fittedRailFlank(source,prepared,w,h,x,y,spacing,lean,1,first,last,flank);
                    int score=Math.min(a,b);
                    if (score>best) {
                        best=score;
                        selected=new Rail(x,y,spacing);
                    }
                }
            }
        }
        return selected;
    }

    static float[] samplePhysicalStaff(byte[] source, byte[] prepared, int width, int height,
            int x, float bottom, float gap, float slope) {
        var witness = openingRailSample(source, prepared, width, height, x, bottom, gap, slope);
        return witness == null ? null : new float[]{witness.floor, witness.gap};
    }

    private static Rail openingRailSample(byte[] source,byte[] prepared,int w,int h,int x,float y,float gap,
            float slope) {
        if (x < gap*5 || x > w-gap*5) return null;
        var a = PrintedDirectionStaff.nearbyPrintedRules(source,w,h,x,y,gap);
        var b = PrintedDirectionStaff.nearbyPrintedRules(prepared,w,h,x,y,gap);
        float[] fitted = null;
        if (a != null && b != null && Math.abs(a[0]-b[0]) <= gap*.22f && Math.abs(a[1]-b[1]) <= gap*.10f)
            fitted = new float[]{(a[0]+b[0])*.5f,(a[1]+b[1])*.5f};
        if (fitted == null || Math.abs(fitted[0]-y) > gap*.45f || Math.abs(fitted[1]-gap) > gap*.13f)
            fitted = localContrastFit(source,prepared,w,h,x,y,gap,slope);
        return fitted != null && Math.abs(fitted[0]-y) <= gap*.49f && Math.abs(fitted[1]-gap) <= gap*.13f
                ? new Rail(x,fitted[0],fitted[1]) : null;
    }

    private static List<Rail> traceOpeningToLeft(byte[] source,byte[] prepared,int w,int h,
            Rail seed,int limit,float slope) {
        return traceLocalStaffRails(source, prepared, w, h, seed, limit, slope, -1);
    }

    private static List<Rail> traceLocalStaffRails(byte[] source,byte[] prepared,int w,int h,
            Rail seed,int limit,float slope,int direction) {
        int stride=Math.round(seed.gap);
        var samples=new ArrayList<Rail>();
        samples.add(seed);
        for (int x=seed.x+direction*stride;direction*(x-limit)<=0;x+=direction*stride) {
            var last=samples.get(samples.size()-1);
            int travel=x-last.x;
            if (Math.abs(travel)>stride*6) break;
            var sample=openingRailSample(source,prepared,w,h,x,last.floor+travel*slope,last.gap,slope);
            if (sample == null || Math.abs(sample.gap-seed.gap) > seed.gap*.24f) continue;
            float pace=(sample.floor-last.floor)/travel;
            if (Math.abs(pace-slope)>.23f) continue;
            slope=slope*.52f+pace*.48f;
            samples.add(sample);
        }
        return samples;
    }

    /** Refit only between two physical dividers. A dense beam can hide the local
     * five-line window even when the staff is visible across the bar as a whole. */
    static void proveInteriorSegments(List<SystemRun> systems, byte[] prepared, byte[] raw,
            int width, int height, SelectedMeasureOrigins origins) {
        if (origins == null || prepared == null || raw == null || raw == prepared
                || raw.length != prepared.length) return;
        for (var system : systems) {
            if (system.members.size() != 1 || system.boundaries.size() < 5) continue;
            var staff = system.firstStaff;
            float gap = staff.gap;
            if (gap < 9 || gap > 24 || staff.right < width * .72f) continue;
            var cuts = system.boundaries;
            Rail left = null;
            var spans = new ArrayList<SelectedMeasureOrigins.StaffSpan>();
            var points = new ArrayList<float[]>();
            for (int k = cuts.size() - 4; k < cuts.size() - 1; k++) {
                int at = cuts.get(k);
                if (at < width * .52f) continue;
                var right = staffTailAnchor(staff, prepared, raw, width, height, at);
                if (right == null && left != null) {
                    // A repeat can have a thin rule beside its heavy vertical strip.
                    var prior = staffTailAnchor(staff, prepared, raw, width, height, at - Math.round(gap * .85f));
                    var next = staffTailAnchor(staff, prepared, raw, width, height, at + Math.round(gap * .85f));
                    if (prior == null || next == null) right = prior == null ? next : prior;
                }
                if (left != null && right != null && right.x - left.x > gap * 6 && right.x - left.x < gap * 26) {
                    float slope = (right.floor - left.floor) / (right.x - left.x);
                    if (Math.abs(slope) > .09f && Math.abs(slope) < .34f
                            && Math.abs(left.gap - right.gap) < gap * .12f
                            && Math.abs(right.floor - staff.bottom) > gap * 2.5f
                            && boundedRailProof(left, right, raw, prepared, width, height, gap)) {
                        spans.add(new SelectedMeasureOrigins.StaffSpan(left.x, right.x));
                        if (points.isEmpty() || points.get(points.size() - 1)[0] < left.x)
                            points.add(new float[]{left.x, left.floor, left.gap});
                        points.add(new float[]{right.x, right.floor, right.gap});
                    }
                }
                left = right;
            }
            if (!spans.isEmpty()) origins.markMeasuredTail(staff, new StaffPitchTrack(points), List.copyOf(spans));
            else if (staff.track != null)
                proveTrackedClosing(staff, cuts, raw, prepared, width, height, origins);
        }
    }

    // At the curl the local tangent can point opposite the system-wide slope.
    // The track proposes the phase only. Both dividers and the intervening
    // five rules must be visible on each raster.
    private static void proveTrackedClosing(StaffRun staff, List<Integer> cuts, byte[] raw, byte[] prepared,
            int w, int h, SelectedMeasureOrigins origins) {
        int n = cuts.size() - 1, first = cuts.get(n - 2), last = cuts.get(n - 1);
        float gap = staff.gap;
        if (first < w * .52f || last - first < gap * 6 || last - first > gap * 26) return;
        int reach = Math.round(1.5f * gap);
        if (last + reach >= staff.right) return;
        float tangent = (staff.track.at(last + reach)[0] - staff.track.at(last - reach)[0]) / (2 * reach);
        if (Math.abs(tangent - staff.slope) <= .12f || Math.abs(tangent) > .34f
                || Math.abs(staff.track.at(last)[0] - staff.bottom) <= gap * 2.5f) return;
        float approach = (staff.track.at(first + reach)[0] - staff.track.at(first - reach)[0]) / (2 * reach);
        if (Math.abs(approach - tangent) > .17f) return;
        var a = staffTailAnchor(staff, prepared, raw, w, h, first, approach);
        var b = staffTailAnchor(staff, prepared, raw, w, h, last, tangent);
        if (a == null || b == null || Math.abs(a.gap - b.gap) >= gap * .12f) return;
        float slope = (b.floor - a.floor) / (b.x - a.x);
        if (Math.abs(slope) <= .09f || Math.abs(slope) >= .34f || Math.abs(slope - tangent) > .12f
                || Math.abs(b.floor - staff.track.at(b.x)[0]) > gap * .25f
                || Math.abs(a.floor - staff.track.at(a.x)[0]) > gap * .25f
                || !boundedRailProof(a, b, raw, prepared, w, h, gap)) return;
        int mid = (a.x + b.x) / 2;
        float[] at = staff.track.at(mid);
        var bend = new Rail(mid, at[0], at[1]);
        if (!boundedRailProof(a, bend, raw, prepared, w, h, gap)
                || !boundedRailProof(bend, b, raw, prepared, w, h, gap)) return;
        int end = b.x;
        int x = cuts.get(n);
        if (x <= staff.right && x - b.x > gap * 5 && x - b.x < gap * 20) {
            float[] cap = staff.track.at(x);
            var edge = new Rail(x, cap[0], cap[1]);
            if (Math.abs(edge.gap - b.gap) < gap * .12f
                    && Math.abs((edge.floor - b.floor) / (x - b.x) - tangent) < .10f
                    && finitePrefixRule(prepared, raw, w, h, x, Math.round(edge.floor - 4 * edge.gap),
                            Math.round(edge.floor), edge.gap)
                    && boundedRailProof(b, edge, raw, prepared, w, h, gap)) end = x;
        }
        if (end == b.x) return;
        origins.markMeasuredTail(staff, staff.track, List.of(new SelectedMeasureOrigins.StaffSpan(a.x, end)));
    }

    private static boolean boundedRailProof(Rail a, Rail b, byte[] raw, byte[] prepared, int w, int h, float gap) {
        int flank = Math.round(.37f * gap), radius = Math.round(.17f * gap);
        int supported = 0;
        for (int line = 0; line < 5; line++) {
            int count = 0, ink = 0, contrast = 0;
            for (int x = a.x + flank; x < b.x - flank; x += 2) {
                float t = (float)(x - a.x) / (b.x - a.x);
                int y = Math.round(a.floor + t * (b.floor - a.floor) - line * (a.gap + t * (b.gap - a.gap)));
                if (y < flank + radius || y + flank + radius >= h || x < 0 || x >= w) return false;
                int i = y * w + x;
                int best = 255;
                for (int j = -radius; j <= radius; j++)
                    best = Math.min(best, Math.max(raw[i + j * w] & 255, prepared[i + j * w] & 255));
                if (best <= 150) ink++;
                int paper = Math.min(Math.min(raw[i + flank * w] & 255, prepared[i + flank * w] & 255),
                        Math.min(raw[i - flank * w] & 255, prepared[i - flank * w] & 255));
                if (paper - best >= 28) contrast++;
                count++;
            }
            if (count == 0 || ink < count * .83f || contrast < count * .12f) return false;
            if (contrast >= count * .32f) supported++;
        }
        return supported >= 3;
    }

    /** Existing interior rules can bind a curved suffix even when its nominal frame overlaps the next staff. */
    private static void proveDisplacedStaffTails(List<SystemRun> systems, byte[] prepared, byte[] source,
            int width, int height, SelectedMeasureOrigins origins) {
        if (origins == null || source == null || prepared == null || source == prepared) return;
        for (int index = 0; index + 1 < systems.size(); index++) {
            var system = systems.get(index);
            var following = systems.get(index+1);
            var staff = system.firstStaff;
            float gap = staff.gap;
            var cuts = system.boundaries;
            int n = cuts.size() - 1;
            if (system.members.size() != 1 || following.members.size() != 1 || staff.track != null
                    || n < 5 || gap < 9 || gap > 22 || staff.right < width*.73f
                    || following.top - staff.bottom < gap*3 || following.top - staff.bottom > gap*9) continue;
            int first = cuts.get(n-2), second = cuts.get(n-1);
            var a = staffTailAnchor(staff, prepared, source, width, height, first);
            var b = staffTailAnchor(staff, prepared, source, width, height, second);
            if (a == null || b == null || b.x-a.x < gap*5) continue;
            float slope = (b.floor-a.floor)/(b.x-a.x);
            if (slope < .07f || slope > .37f || b.floor-sourcePrefixFloor(staff,b.x,width) < gap*.65f) continue;
            int left = cuts.get(n-3);
            var forwardA = traceLocalStaffRails(source,prepared,width,height,a,staff.right,slope,1);
            var forwardB = traceLocalStaffRails(source,prepared,width,height,b,staff.right,slope,1);
            var backwardA = traceLocalStaffRails(source,prepared,width,height,a,left,slope,-1);
            var backwardB = traceLocalStaffRails(source,prepared,width,height,b,left,slope,-1);
            var firstProof = new ArrayList<>(backwardA);
            java.util.Collections.reverse(firstProof);
            firstProof.addAll(forwardA.subList(1,forwardA.size()));
            var secondProof = new ArrayList<>(backwardB);
            java.util.Collections.reverse(secondProof);
            secondProof.addAll(forwardB.subList(1,forwardB.size()));
            if (firstProof.size() < 10 || secondProof.size() < 10) continue;
            var points = new ArrayList<float[]>();
            var spans = new ArrayList<SelectedMeasureOrigins.StaffSpan>();
            int start = -1, previous = -1;
            int maxBridge = Math.round(gap*1.6f);
            for (var sample : firstProof) {
                var peer = tailRailAt(secondProof,sample.x,maxBridge);
                if (peer == null || Math.abs(sample.floor-peer.floor) > gap*.36f
                        || Math.abs(sample.gap-peer.gap) > gap*.13f) continue;
                if (previous >= 0 && sample.x-previous > maxBridge) {
                    if (previous-start >= gap*2) spans.add(new SelectedMeasureOrigins.StaffSpan(start,previous));
                    start = -1;
                }
                if (start < 0) start = sample.x;
                points.add(new float[]{sample.x,(sample.floor+peer.floor)*.5f,(sample.gap+peer.gap)*.5f});
                previous = sample.x;
            }
            if (start >= 0 && previous-start >= gap*2)
                spans.add(new SelectedMeasureOrigins.StaffSpan(start,previous));
            if (!spans.isEmpty()) {
                origins.markMeasuredTail(staff, new StaffPitchTrack(points), List.copyOf(spans));
            }
        }
    }

    private static Rail tailRailAt(List<Rail> trace,int x,int maxBridge) {
        for (int i=0;i<trace.size();i++) {
            var next=trace.get(i);
            if (next.x==x)return next;
            if (next.x>x) {
                if(i==0)return null;
                var previous=trace.get(i-1);
                if (next.x-previous.x>maxBridge)return null;
                float t=(x-previous.x)/(float)(next.x-previous.x);
                return new Rail(x,previous.floor+t*(next.floor-previous.floor),
                        previous.gap+t*(next.gap-previous.gap));
            }
        }
        return null;
    }

    private static Rail staffTailAnchor(StaffRun staff, byte[] prepared, byte[] source,
            int width,int height,int expected) {
        return staffTailAnchor(staff, prepared, source, width, height, expected, staff.slope);
    }

    private static Rail staffTailAnchor(StaffRun staff, byte[] prepared, byte[] source,
            int width, int height, int expected, float slope) {
        for (int d : new int[]{0,-1,1,-2,2,-3,3}) {
            int x=expected+d;
            var shaft=observedInteriorShaft(source,prepared,width,height,x,sourcePrefixFloor(staff,x,width),
                    staff.gap,true);
            if (shaft==null)continue;
            var rails=refitShaftRails(source,prepared,width,height,x,shaft,slope,staff.gap);
            if (rails==null)continue;
            int top=Math.round(rails.floor-4*rails.gap), floor=Math.round(rails.floor);
            for(int dy=-2;dy<=2;dy++) for(int dz=-3;dz<=2;dz++) {
                if (finitePrefixRule(prepared,source,width,height,x,top+dy,floor+dz,rails.gap)
                        || finiteInterlineAxis(prepared,source,width,height,x,top+dy,floor+dz,rails.gap))
                    return rails;
            }
        }
        return null;
    }

    private static List<Rail> openingDividersOnTrack(List<Rail> trace,byte[] labels,byte[] prepared,byte[] source,
            int width,int height,int left,int right,float gap) {
        var proposals=new ArrayList<Rail>();
        int leftInset=left+Math.round(gap*5), rightInset=right-Math.round(gap*4);
        int prior=-1;
        for (int i=trace.size()-1;i>0;i--) {
            var a=trace.get(i);
            var b=trace.get(i-1);
            if (b.x-a.x > gap*3.1f) continue;
            for (int x=Math.max(a.x,leftInset);x<Math.min(b.x,rightInset);x++) {
                float t=(x-a.x)/(float)(b.x-a.x);
                float floor=a.floor+t*(b.floor-a.floor), g=a.gap+t*(b.gap-a.gap);
                var observed=observedInteriorShaft(source,prepared,width,height,x,floor,g,false);
                if (observed == null || Math.abs(observed.bottom-floor)>g*.58f) continue;
                int top=Math.round(floor-4*g), bottom=Math.round(floor);
                boolean ok=false;
                for (int dy=-2;dy<=2 && !ok;dy++)
                    for (int dz=-3;dz<=3 && !ok;dz++)
                        ok=finitePrefixRule(prepared,source,width,height,x,top+dy,bottom+dz,g);
                if (!ok) continue;
                if (prior == -1 || x-prior>gap*.5f) proposals.add(new Rail(x,floor,g));
                prior=x;
            }
        }
        return proposals;
    }

    private static int openingRailStart(byte[] source,byte[] prepared,int width,int height,
            List<Rail> trace,int limit) {
        var last=trace.get(trace.size()-1);
        var before=trace.get(trace.size()-3);
        float slope=(before.floor-last.floor)/(before.x-last.x);
        int steps=0, edge=-1;
        for(int x=last.x;x>=limit;x--) {
            var floor=last.floor+(x-last.x)*slope;
            int lines=0,radius=Math.round(last.gap*.34f);
            for (int line=0;line<5;line++) {
                int y=Math.round(floor-line*last.gap);
                if (y-radius<0 || y+radius>=height) return -1;
                for (int dy=-2;dy<=2;dy++) {
                    int at=(y+dy)*width+x;
                    if (localContrast(source,width,at,radius)>=12 && localContrast(prepared,width,at,radius)>=20) {
                        lines++;
                        break;
                    }
                }
            }
            if (lines>=4) {
                edge=x;
                steps=0;
            } else if (++steps>=last.gap*.9f && edge>=0) {
                return edge;
            }
        }
        return -1;
    }

    private record ObservedOpeningShaft(int top, int bottom, int support) {}

    private static ObservedOpeningShaft observedInteriorShaft(byte[] source, byte[] prepared,
            int width, int height, int x, float hint, float gap, boolean allowExtension) {
        int top = Math.round(hint - gap * 5.8f), bottom = Math.round(hint + gap * 2.3f);
        int flank = Math.round(gap * .42f);
        if (top < 1 || bottom >= height - 1 || x < gap * 4 || x + gap * 4 >= width) return null;
        int allowedBlank = Math.round(gap * .44f);
        ObservedOpeningShaft best = null;
        for (float lean : new float[]{0, -.06f, .06f, -.12f, .12f}) {
            int first = -1, last = -1, marks = 0;
            int limit = bottom;
            for (int y = top; y <= limit + 1; y++) {
                int xx = x + Math.round((y - hint + gap * 2) * lean);
                boolean ink = y <= limit
                        && pairedInteriorAxisInk(source, prepared, y * width + xx, flank);
                if (ink) {
                    if (first < 0) first = y;
                    last = y;
                    marks++;
                }
                if (allowExtension && y == bottom && first >= 0 && marks >= gap * 2
                        && y - last <= Math.round(gap * .2f)) {
                    limit = Math.min(height - 2, bottom + Math.round(gap * 1.4f));
                }
                if (first < 0 || y <= limit && y - last <= allowedBlank) continue;
                int span = last - first + 1;
                if (span >= gap * 3.4f && span <= gap * 4.85f && marks >= span * .68f
                        && (best == null || marks > best.support))
                    best = new ObservedOpeningShaft(first, last, marks);
                first = -1;
                marks = 0;
            }
        }
        return best;
    }

    private static boolean pairedInteriorAxisInk(byte[] source, byte[] prepared, int at, int flank) {
        int a = source[at] & 255, b = prepared[at] & 255;
        return a < 159 && b < 159
                && Math.min(source[at - flank] & 255, source[at + flank] & 255) - a >= 17
                && Math.min(prepared[at - flank] & 255, prepared[at + flank] & 255) - b >= 24;
    }

    private static Rail refitShaftRails(byte[] source, byte[] prepared, int width, int height,
            int x, ObservedOpeningShaft span, float priorSlope, float gap) {
        int flank = Math.round(gap * .40f), max = Math.round(gap * 4);
        int first = Math.max(1, Math.round(gap * 1.3f)), inset = Math.round(gap * .72f);
        if (x - max < 0 || x + max >= width || span.top < gap * 3 || span.bottom + gap * 2 >= height)
            return null;
        int best = 0;
        Rail fit = null;
        for (int floor = span.bottom - inset; floor <= span.bottom + Math.round(gap * .20f); floor++) {
            for (float spacing : new float[]{gap * .94f, gap * .97f, gap, gap * 1.03f, gap * 1.06f}) {
                if (Math.abs(floor - 4 * spacing - span.top) > gap * .62f) continue;
                for (float slope = priorSlope - .12f; slope <= priorSlope + .121f; slope += .03f) {
                    int left = fittedRailFlank(source, prepared, width, height, x, floor, spacing, slope, -1, first, max, flank);
                    if (left == 0) continue;
                    int right = fittedRailFlank(source, prepared, width, height, x, floor, spacing, slope, 1, first, max, flank);
                    int shared = Math.min(left, right);
                    if (shared <= best) continue;
                    best = shared;
                    fit = new Rail(x, floor, spacing);
                }
            }
        }
        return fit;
    }

    private static int fittedRailFlank(byte[] source, byte[] prepared, int width, int height, int x,
            int floor, float spacing, float slope, int side, int first, int last, int flank) {
        int total = 0, columns = (last - first) / 2 + 1;
        for (int line = 0; line < 5; line++) {
            int hits = 0;
            for (int step = first; step <= last; step += 2) {
                int dx = step * side;
                int row = Math.round(floor - line * spacing + dx * slope);
                if (row <= flank || row + flank >= height) return 0;
                int at = row * width + x + dx;
                if (localContrast(source, width, at, flank) >= 12
                        && localContrast(prepared, width, at, flank) >= 20) hits++;
            }
            if (hits < Math.max(2, Math.round(columns * .19f))) return 0;
            total += hits;
        }
        return total >= columns * 2.35f ? total : 0;
    }

    private record DisplacedClosing(List<Rail> rails, Rail cap) {}

    /** Extend a prematurely ended measure only when both planes show the same finite staff cap. */
    // A short final slice can stop inside the staff when page curl breaks
    // the row track. Follow the last two printed dividers independently.
    private static DisplacedClosing followUntrackedEnding(StaffRun staff, byte[] labels, byte[] prepared,
            byte[] source, int width, int height, Rail seed, int edge, int start, float slope) {
        float gap = staff.gap;
        int limit = Math.min(width - Math.round(5 * gap), edge + Math.round(24 * gap));
        var trace = traceLocalStaffRails(source, prepared, width, height, seed, limit, slope, 1);
        if (trace.size() < 10) return null;
        var last = trace.get(trace.size() - 1);
        if (last.x < edge + 6 * gap) return null;
        int firstHead = -1, lastHead = -1;
        for (int i = 1; i < trace.size(); i++) {
            var sample = trace.get(i);
            if (sample.x > start && sample.x - trace.get(i - 1).x > gap * 4.1f) return null;
            if (sample.x > edge && printedPrefixHead(sample, labels, prepared, source, width, height)) {
                if (firstHead < 0) firstHead = sample.x;
                lastHead = sample.x;
            }
        }
        if (firstHead < 0 || lastHead - firstHead < 3 * gap) return null;
        var reversed = new ArrayList<>(trace);
        java.util.Collections.reverse(reversed);
        if (!openingDividersOnTrack(reversed, labels, prepared, source, width, height,
                start - Math.round(3 * gap), last.x + Math.round(2 * gap), gap).isEmpty()) return null;
        var prior = trace.get(trace.size() - 3);
        float pace = (last.floor - prior.floor) / (last.x - prior.x);
        Rail cap = null;
        for (int x = last.x; x <= limit && x <= last.x + gap * 3; x++) {
            float floor = last.floor + (x - last.x) * pace;
            if (!finiteInterlineAxis(prepared, source, width, height, x, Math.round(floor - last.gap * 4),
                    Math.round(floor), last.gap)
                    || !closedCurvedTail(labels, prepared, source, width, height, x, floor, last.gap, pace)) continue;
            if (cap == null) cap = new Rail(x, floor, last.gap);
            if (x - cap.x > gap * .45f) return null;
        }
        return cap == null ? null : new DisplacedClosing(trace, cap);
    }





    private static void recoverShortDisplacedClosingRules(List<SystemRun> systems, byte[] labels,
            byte[] prepared, byte[] source, int width, int height, SelectedMeasureOrigins origins) {
        if (origins == null || source == null || prepared == null || source == prepared
                || source.length != prepared.length) return;
        for (int i = 0; i < systems.size(); i++) {
            var system = systems.get(i);
            var staff = system.firstStaff;
            var cuts = system.boundaries;
            float gap = staff.gap;
            int last = cuts.size() - 1, edge = cuts.get(last);
            if (system.members.size() != 1 || last < 2 || gap < 8 || gap > 26
                    || edge < width * .65f || edge + gap * 9 >= width) continue;
            boolean shortSlice = edge - cuts.get(last - 1) < gap * 8;
            DisplacedClosing early, late;
            if (shortSlice) {
                if (staff.track != null || last < 5 || edge - cuts.get(last - 1) < gap * 3) continue;
                int start = cuts.get(last - 1);
                var a = staffTailAnchor(staff, prepared, source, width, height, cuts.get(last - 2));
                var b = staffTailAnchor(staff, prepared, source, width, height, start);
                if (a == null || b == null || b.x - a.x < gap * 5) continue;
                float slope = (b.floor - a.floor) / (b.x - a.x);
                if (Math.abs(slope) < .07f || Math.abs(slope) > .37f) continue;
                early = followUntrackedEnding(staff, labels, prepared, source, width, height, a, edge, start, slope);
                if (early == null) continue;
                late = followUntrackedEnding(staff, labels, prepared, source, width, height, b, edge, start, slope);
                if (late == null) continue;
                boolean covered = true;
                for (int j = 1; j < late.rails.size(); j++) {
                    var sample = late.rails.get(j);
                    if (sample.x - late.rails.get(j - 1).x > gap * 3.1f) { covered = false; break; }
                    var peer = tailRailAt(early.rails, sample.x, Math.round(gap * 4.1f));
                    if (peer == null && sample.x > early.rails.get(early.rails.size() - 1).x) break;
                    if (peer == null || Math.abs(peer.floor - sample.floor) > gap * .4f
                            || Math.abs(peer.gap - sample.gap) > gap * .15f) { covered = false; break; }
                }
                if (!covered) continue;
            } else {
                int stop = edge + Math.round(gap * 6);
                float hint = sourcePrefixFloor(staff, edge, width);
                if (countLabel(labels, width, height, NOTEHEAD, edge + 1, stop,
                        Math.round(hint - 5 * gap), Math.round(hint + 5 * gap)) < gap * 1.25f) continue;
                early = displacedClosingFrom(staff, labels, prepared, source, width, height,
                        edge - Math.round(4 * gap), edge, stop);
                if (early == null) continue;
                late = displacedClosingFrom(staff, labels, prepared, source, width, height,
                        edge - Math.round(3 * gap), edge, stop);
            }
            if (late == null || Math.abs(early.cap.x - late.cap.x) > gap * .35f
                    || Math.abs(early.cap.floor - late.cap.floor) > gap * .6f) continue;
            var cap = new Rail((early.cap.x + late.cap.x + 1) / 2,
                    (early.cap.floor + late.cap.floor) / 2, (early.cap.gap + late.cap.gap) / 2);
            if (!shortSlice && !finitePrefixRule(prepared, source, width, height, cap.x, Math.round(cap.floor - 4 * cap.gap),
                    Math.round(cap.floor), cap.gap)) continue;
            var bounds = new ArrayList<>(cuts);
            bounds.set(last, cap.x);
            var points = new ArrayList<float[]>();
            var observed = new ArrayList<>(shortSlice ? late.rails : early.rails);
            for (int iBack = 0; iBack < 5; iBack++) {
                var first = observed.get(0);
                var second = observed.get(1);
                int x = first.x - Math.round(gap * .78f);
                float slope = (second.floor - first.floor) / (second.x - first.x);
                float[] fit = sourceClosingFit(source, prepared, width, height, x,
                        first.floor + slope * (x - first.x), first.gap, slope, false, false, false);
                if (fit == null || Math.abs(fit[1] - gap) > gap * .18f
                        || Math.abs(fit[0] - first.floor) > (first.x - x) * .48f) break;
                observed.add(0, new Rail(x, fit[0], fit[1]));
            }
            int launch = observed.get(0).x;
            for (int x = staff.left; x < launch; x += Math.round(gap)) {
                float[] p = staff.track == null
                        ? new float[]{sourcePrefixFloor(staff, x, width), gap} : staff.track.at(x);
                points.add(new float[]{x, p[0], p[1]});
            }
            for (var rail : observed) {
                points.add(new float[]{rail.x, rail.floor, rail.gap});
            }
            points.add(new float[]{cap.x, cap.floor, cap.gap});
            int proved = early.rails.get(early.rails.size()-1).x;
            var updated = continuedSingleStaff(staff, cap.x, -1, List.copyOf(bounds), staff.track);
            var member = updated.firstStaff;
            origins.reframedTrack(staff, member, member.gap, member.left, member.right, member.slope, member.track);
            origins.markRecoveredClosing(member, new StaffPitchTrack(points), launch, proved, edge);
            systems.set(i, updated);
        }
    }

    private static DisplacedClosing displacedClosingFrom(StaffRun staff, byte[] labels, byte[] prepared,
            byte[] source, int width, int height, int seed, int edge, int stop) {
        for (float phase : new float[]{1f, 1.5f, 2f}) {
            var rails = traceLocalClosingRails(staff, prepared, source, width, height, seed, stop, true, true, phase);
            if (rails.size() < 3 || rails.get(0).x >= edge - staff.gap) continue;
            var last = rails.get(rails.size() - 1);
            if (last.x < edge + staff.gap * 1.2f
                    || !printedPrefixHead(last, labels, prepared, source, width, height)) continue;
            var previous = rails.get(rails.size() - 3);
            float slope = (last.floor - previous.floor) / (last.x - previous.x);
            Rail cap = null;
            for (int x = Math.max(last.x + 1, edge + Math.round(staff.gap * 2)); x <= stop
                    && x <= last.x + staff.gap * 3; x++) {
                float expected = last.floor + slope * (x - last.x);
                for (int delta : new int[]{0, -1, 1, -2, 2, -3, 3}) {
                    float floor = expected + delta;
                    if (!finitePrefixRule(prepared, source, width, height, x,
                            Math.round(floor-4*last.gap), Math.round(floor), last.gap)
                            || !closedCurvedTail(labels, prepared, source, width, height, x, floor, last.gap, slope)) {
                        continue;
                    }
                    if (cap != null && x - cap.x > last.gap * .45f) return null;
                    if (cap == null) cap = new Rail(x, floor, last.gap);
                    break;
                }
            }
            if (cap != null) return new DisplacedClosing(rails, cap);
        }
        return null;
    }

    private record OverlongEnding(List<Rail> rails, Rail edge) {}

    private static OverlongEnding locateOverlongClosing(StaffRun staff, byte[] labels, byte[] prepared,
            byte[] source, int width, int height, int seed, int vicinity, int stop) {
        float gap = staff.gap;
        var rails = traceLocalClosingRails(staff,prepared,source,width,height,seed,stop,true,true);
        if (rails.size()<6) return null;
        var last=rails.get(rails.size()-1);
        if (last.x<vicinity-gap*2 || last.x>vicinity+gap*7) return null;
        var prior=rails.get(rails.size()-5);
        float slope=(last.floor-prior.floor)/(last.x-prior.x);
        var axes=new ArrayList<CurveCut>();
        var phases=new ArrayList<Rail>();
        for (int x=last.x; x<=Math.min(stop,last.x+Math.round(gap*3.5f)); x++)
            inspectSourceClosingAxis(axes,phases,labels,prepared,source,width,height,x,
                    last.floor+(x-last.x)*slope,last.gap,slope,true);
        return axes.size()==1 ? new OverlongEnding(rails,phases.get(0)) : null;
    }

    private record CourtesyTail(List<Rail> rails, int divider, CourtesyCancellationClosing.Witness witness) {}

    /** Follow a clipped staff to a genuinely printed closing rule and courtesy natural. */
    private static void recoverLocalCourtesyClosings(List<SystemRun> systems, byte[] labels, byte[] prepared,
            byte[] source, int width, int height, SelectedMeasureOrigins origins) {
        if (origins == null || systems.size() < 6 || source == null || prepared == null
                || source == prepared || source.length != prepared.length) return;
        for (int i = 0; i + 1 < systems.size(); i++) {
            var row = systems.get(i);
            if (row.members.size() != 1 || row.boundaries.size() < 5) continue;
            var staff = row.firstStaff;
            float gap = staff.gap;
            int last = row.boundaries.size() - 1, edge = row.boundaries.get(last);
            if (gap < 10 || gap > 24 || edge < width*.69f || edge + gap*8 >= width) continue;
            int left = edge + Math.round(gap*2), right = Math.min(width-1, edge + Math.round(gap*16));
            int top = Math.round(staff.top-gap*3), bottom = Math.round(staff.bottom + gap*8);
            if (countLabel(labels,width,height,CLEF_OR_KEY,left,right,top,bottom) < gap*.7f) continue;
            int inner = row.boundaries.get(last - 1);
            int stop = Math.min(width - Math.round(gap*6),edge + Math.round(gap*17));
            CourtesyTail first = null;
            for (int s : new int[]{-6,-5,-4,-3}) {
                int seed = edge + Math.round(s*gap);
                var proposal = localCourtesyTail(staff, labels, prepared, source, width, height, seed, edge, inner, stop);
                if (proposal == null) continue;
                if (first == null) {
                    first = proposal;
                    continue;
                }
                var w = first.witness;
                if (Math.abs(w.boundary()-proposal.witness.boundary()) > gap*.45f
                        || Math.abs(w.x()-proposal.witness.x()) > gap*.42f
                        || Math.abs(w.pitchY()-proposal.witness.pitchY()) > gap*.33f
                        || Math.abs(first.divider-proposal.divider) > gap*.45f) break;
                var bounds = new ArrayList<>(row.boundaries.subList(0,last));
                bounds.add(first.divider);
                bounds.add(w.boundary());
                var points = new ArrayList<float[]>();
                int launch = first.rails.get(0).x;
                for (int x = staff.left; x < launch; x += Math.round(gap)) {
                    float[] p = staff.track == null
                            ? new float[]{sourcePrefixFloor(staff,x,width),gap} : staff.track.at(x);
                    points.add(new float[]{x,p[0],p[1]});
                }
                int proved = launch;
                for (var rail : first.rails) {
                    points.add(new float[]{rail.x,rail.floor,rail.gap});
                    if (rail.x <= w.boundary()) proved = rail.x;
                }
                var recovered = continuedSingleStaff(staff, w.boundary(), proved, List.copyOf(bounds),
                        new StaffPitchTrack(points));
                var next = recovered.firstStaff;
                origins.reframedTrack(staff,next,next.gap,next.left,next.right,next.slope,next.track);
                origins.markCurvedOwnership(next,first.divider,proved);
                origins.markVerifiedSuffix(next,launch,proved);
                origins.markCourtesyCancellation(next,w);
                systems.set(i,recovered);
                break;
            }
        }
    }

    private static CourtesyTail localCourtesyTail(StaffRun staff, byte[] labels, byte[] prepared, byte[] source,
            int width, int height, int seed, int edge, int retained, int stop) {
        float gap = staff.gap;
        var rails = traceLocalClosingRails(staff,prepared,source,width,height,seed,stop,true);
        if (rails.size() < 11) return null;
        var tail = rails.get(rails.size()-1);
        if (tail.x - edge < gap*5) return null;
        var prior = rails.get(rails.size()-5);
        float slope = (tail.floor - prior.floor)/(tail.x - prior.x);
        var points = new ArrayList<float[]>();
        for (var rail : rails) points.add(new float[]{rail.x,rail.floor,rail.gap});
        int fringe = tail.x + Math.round(gap*1.1f);
        int extension = fringe + Math.round(gap*4.9f);
        if (extension >= width) return null;
        points.add(new float[]{extension,tail.floor+(extension-tail.x)*slope,tail.gap});
        var trace = new StaffPitchTrack(points);
        var glyph = CourtesyCancellationClosing.atShearedTracedEnding(
                labels,prepared,source,width,height,fringe,tail.gap,trace);
        if (glyph == null || glyph.boundary()-edge < gap*5 || Math.abs(glyph.boundary()-tail.x) > gap*1.8f)
            return null;
        var axes = new ArrayList<CurveCut>();
        var phases = new ArrayList<Rail>();
        for (int i = 1; i < rails.size(); i++) {
            var a = rails.get(i-1);
            var b = rails.get(i);
            if (b.x-a.x > gap*2.5f) continue;
            float tilt = (b.floor-a.floor)/(b.x-a.x);
            for (int x = Math.max(Math.max(a.x,edge-Math.round(gap*4)),retained+Math.round(gap*4));
                    x < Math.min(b.x,edge+Math.round(gap*3)); x++) {
                float p = (float)(x-a.x)/(b.x-a.x);
                inspectSourceClosingAxis(axes,phases,labels,prepared,source,width,height,x,
                        a.floor+(b.floor-a.floor)*p,a.gap+(b.gap-a.gap)*p,tilt,false);
            }
        }
        if (axes.size() != 1 || axes.get(0).cap() || glyph.boundary()-axes.get(0).x() < gap*5) return null;
        boolean head = rails.stream().anyMatch(rail -> rail.x > edge + gap
                && rail.x < glyph.boundary() - gap && printedPrefixHead(rail,labels,prepared,source,width,height));
        return head ? new CourtesyTail(rails,axes.get(0).x(),glyph) : null;
    }

    /** A clipped final singleton can leave several complete measures beyond the selected edge. */
    private static void recoverSparseFinalStaffTail(List<SystemRun> systems, byte[] labels, byte[] prepared,
            byte[] source, int width, int height, SelectedMeasureOrigins origins) {
        if (systems.size() < 6 || source == null || source == prepared || prepared == null
                || source.length != prepared.length) return;
        int rowIndex = systems.size() - 1;
        var row = systems.get(rowIndex);
        if (row.members.size() != 1 || row.boundaries.size() < 3 || row.boundaries.size() > 5) return;
        var staff = row.firstStaff;
        float gap = staff.gap;
        if (gap < 9 || gap > 24 || staff.track != null) return;
        int last = row.boundaries.size() - 1;
        int edge = row.boundaries.get(last), retained = row.boundaries.get(last - 1);
        if (edge < width * .57f || edge > width - gap * 20 || edge - retained < gap * 14
                || nearFiniteStaffClosing(staff, source, prepared, width, height, edge)) return;

        SparseTail first = null;
        boolean agrees = false;
        for (float seed : new float[]{3.5f, 4.75f, 2.25f, 6f, 2.9f, 4.1f}) {
            var attempt = tracedSparseTail(staff, labels, prepared, source, width, height, edge, seed);
            if (attempt == null) continue;
            if (first == null) {
                first = attempt;
                continue;
            }
            if (Math.abs(first.rails.get(0).x - attempt.rails.get(0).x) < gap * .5f) continue;
            if (first.cuts.size() != attempt.cuts.size()
                    || Math.abs(first.end.floor - attempt.end.floor) > gap * .38f) return;
            for (int i = 0; i < first.cuts.size(); i++)
                if (Math.abs(first.cuts.get(i) - attempt.cuts.get(i)) > gap * .45f) return;
            agrees = true;
            break;
        }
        if (!agrees) return;
        int start = first.rails.get(0).x;
        var confirmed = new StaffPitchTrack(first.rails.stream()
                .map(r -> new float[]{r.x, r.floor, r.gap}).toList());
        var lead = sparseLead(staff, prepared, source, width, height, retained, start, confirmed);
        int measured = lead.isEmpty() ? start : Math.round(lead.get(0)[0]);
        var points = new ArrayList<float[]>();
        for (int x = staff.left; x < measured; x += Math.round(gap))
            points.add(new float[]{x, sourcePrefixFloor(staff, x, width), gap});
        points.addAll(lead);
        int proved = start;
        for (var rail : first.rails) {
            if (rail.x >= first.end.x) break;
            points.add(new float[]{rail.x, rail.floor, rail.gap});
            proved = rail.x;
        }
        points.add(new float[]{first.end.x, first.end.floor, first.end.gap});
        var cuts = new ArrayList<>(row.boundaries.subList(0, last));
        cuts.addAll(first.cuts);
        var next = continuedSingleStaff(staff, first.end.x, proved, List.copyOf(cuts), new StaffPitchTrack(points));
        if (origins != null) {
            var member = next.firstStaff;
            origins.reframedTrack(staff, member, member.gap, member.left, member.right, member.slope, member.track);
            origins.markBoundedContinuation(member, start, proved);
            origins.markVerifiedSuffix(member, measured, proved);
        }
        systems.set(rowIndex, next);
    }

    // Start upstream of the sparse closing trace, but keep only a continuous
    // two-exposure fit that rejoins the measured suffix over multiple spaces.
    static List<float[]> sparseLead(StaffRun staff, byte[] prepared, byte[] source,
            int width, int height, int retained, int start, StaffPitchTrack suffix) {
        float gap = staff.gap;
        if (prepared == null || source == null || source == prepared || !(gap >= 9 && gap <= 24)
                || start - retained < 11 * gap || start + 4 * gap >= width) return List.of();
        int seed = start - Math.round(10 * gap);
        var rails = traceLocalClosingRails(staff, prepared, source, width, height,
                seed, start + Math.round(3 * gap), true, true);
        var samples = new ArrayList<float[]>();
        int previous = seed, votes = 0;
        for (var rail : rails) {
            if (rail.x - previous > 2.5f * gap) return List.of();
            previous = rail.x;
            if (rail.x < start) {
                samples.add(new float[]{rail.x, rail.floor, rail.gap});
                continue;
            }
            var expected = suffix.at(rail.x);
            if (Math.abs(expected[0] - rail.floor) > .26f * gap
                    || Math.abs(expected[1] - rail.gap) > .12f * gap) return List.of();
            votes++;
        }
        return samples.size() >= 6 && votes >= 3 && previous >= start + 1.5f * gap ? samples : List.of();
    }

    private record SparseTail(List<Rail> rails, List<Integer> cuts, Rail end) {}

    private static SparseTail tracedSparseTail(StaffRun staff, byte[] labels, byte[] prepared, byte[] source,
            int width, int height, int edge, float seedGaps) {
        for (float phase : new float[]{0, 1, -1, 2, -2}) {
            var tail = tracedSparseTail(staff, labels, prepared, source, width, height, edge, seedGaps, phase);
            if (tail != null) return tail;
        }
        return null;
    }

    private static SparseTail tracedSparseTail(StaffRun staff, byte[] labels, byte[] prepared, byte[] source,
            int width, int height, int edge, float seedGaps, float seedPhase) {
        float gap = staff.gap;
        int start = edge - Math.round(gap * seedGaps);
        int stop = Math.min(width - Math.round(gap * 6), edge + Math.round(gap * 32));
        var rails = traceLocalClosingRails(staff, prepared, source, width, height, start, stop, true, true, seedPhase);
        if (rails.size() < 15) return null;
        var last = rails.get(rails.size() - 1);
        if (last.x - edge < gap * 12) return null;
        var axes = new ArrayList<CurveCut>();
        var phases = new ArrayList<Rail>();
        for (int i = 1; i < rails.size(); i++) {
            var a = rails.get(i - 1);
            var z = rails.get(i);
            if (z.x - a.x > gap * 2.4f || z.x < edge - gap * 4) continue;
            float slope = (z.floor - a.floor) / (z.x - a.x);
            for (int x = Math.max(a.x, edge - Math.round(gap * 4)); x < z.x; x++)
                inspectSourceClosingAxis(axes, phases, labels, prepared, source, width, height,
                        x, a.floor + (x - a.x) * slope, a.gap, slope, false);
        }
        var earlier = rails.get(rails.size() - 5);
        float slope = (last.floor - earlier.floor) / (last.x - earlier.x);
        Rail end = doubleTerminalNearLastRails(labels, prepared, source, width, height, last, slope, stop);
        if (end == null) return null;
        var cuts = new ArrayList<Integer>();
        for (var cut : axes) {
            if (Math.abs(cut.x() - end.x) <= end.gap * 1.15f) continue;
            if (cut.cap() || !cuts.isEmpty() && cut.x() - cuts.get(cuts.size() - 1) < gap * 6) return null;
            cuts.add(cut.x());
        }
        if (cuts.size() < 2 || cuts.size() > 3 || Math.abs(cuts.get(0) - edge) > gap * 4
                || end.x - cuts.get(cuts.size() - 1) < gap * 6) return null;
        for (int i = 1; i <= cuts.size(); i++) {
            int left = cuts.get(i - 1), right = i == cuts.size() ? end.x : cuts.get(i);
            if (rails.stream().noneMatch(rail -> rail.x >= left + gap && rail.x <= right - gap
                    && printedPrefixHead(rail, labels, prepared, source, width, height))) return null;
        }
        cuts.add(end.x);
        return new SparseTail(List.copyOf(rails), List.copyOf(cuts), end);
    }

    private static Rail doubleTerminalNearLastRails(byte[] labels, byte[] prepared, byte[] source, int width,
            int height, Rail last, float slope, int stop) {
        float gap = last.gap;
        for (int x = last.x - Math.round(gap * .9f); x <= Math.min(stop, last.x + Math.round(gap * 3.1f)); x++) {
            float hint = last.floor + (x - last.x) * slope;
            for (int offset : new int[]{0, -1, 1, -2, 2, -3, 3, -4, 4}) {
                int floor = Math.round(hint + offset);
                int top = Math.round(floor - 4 * gap);
                if (orientedDividerAt(labels, prepared, source, width, height, x, top, floor, gap) == 0
                        || !closedCurvedTail(labels, prepared, source, width, height, x, floor, gap, slope)) continue;
                for (int xx = x + Math.round(gap * .55f); xx <= x + Math.round(gap * .98f); xx++) {
                    int bottom = Math.round(floor + (xx - x) * slope);
                    int upper = Math.round(bottom - 4 * gap);
                    if (!closedCurvedTail(labels, prepared, source, width, height, xx, bottom, gap, slope))
                        continue;
                    int flank = Math.round(gap * .43f);
                    for (int delta = -Math.round(gap * .8f); delta <= Math.round(gap * .8f); delta++) {
                        int from = xx - delta / 2, to = from + delta;
                        if (!joinedStroke(prepared, source, width, from, to, upper, bottom, gap, .85f, flank)
                                || !FiniteBarlineEvidence.axisEndsAt(source, width, height, from, upper, -1, gap)
                                || !FiniteBarlineEvidence.axisEndsAt(source, width, height, to, bottom, 1, gap))
                            continue;
                        return new Rail(xx, bottom, gap);
                    }
                }
            }
        }
        return null;
    }

    private record LocalClosing(List<Rail> rails, CurveCut divider, CurveCut end, Rail phase) {}

    /** Recover the last full measure only when separate source traces find the same divider and end. */
    private static void recoverLocalPrintedClosings(List<SystemRun> systems, byte[] labels, byte[] prepared,
            byte[] source, int width, int height, SelectedMeasureOrigins origins) {
        if (systems.size() < 6 || prepared == null || source == null || prepared == source
                || prepared.length != source.length) return;
        for (int i = 0; i < systems.size(); i++) {
            var row = systems.get(i);
            if (row.members.size() != 1 || row.boundaries.size() < 5) continue;
            var staff = row.firstStaff;
            float gap = staff.gap;
            int last = row.boundaries.size() - 1, edge = row.boundaries.get(last);
            if (gap < 9 || gap > 24 || edge < width * .63f || edge > width - gap * 12
                    || nearFiniteStaffClosing(staff, source, prepared, width, height, edge)) continue;
            int retained = row.boundaries.get(last - 1);
            int limit = Math.min(width - Math.round(gap * 5), edge + Math.round(gap * 32));
            int start = Math.max(retained + Math.round(gap * 4), edge - Math.round(gap * 4));
            LocalClosing closing = null;
            for (int seed : new int[]{retained - Math.round(gap * 3.5f), retained - Math.round(gap * 7.5f),
                    edge - Math.round(gap * 8)}) {
                var proposed = localPrintedClosing(staff, labels, prepared, source, width, height,
                        seed, start, edge, limit);
                if (proposed == null) continue;
                if (closing == null) {
                    closing = proposed;
                    continue;
                }
                int divider = closing.divider.x(), end = closing.end.x();
                if (Math.abs(proposed.divider.x()-divider) > gap*.45f
                        || Math.abs(proposed.end.x()-end) > gap*.45f) break;
                var boundaries = new ArrayList<>(row.boundaries.subList(0, last));
                boundaries.add(divider);
                boundaries.add(end);
                var points = new ArrayList<float[]>();
                for (int x = staff.left; x < retained; x += Math.round(gap)) {
                    float[] p = staff.track == null
                            ? new float[]{sourcePrefixFloor(staff, x, width), gap} : staff.track.at(x);
                    points.add(new float[]{x, p[0], p[1]});
                }
                int proved = retained;
                for (var rail : closing.rails) {
                    if (rail.x < retained || rail.x >= end) continue;
                    points.add(new float[]{rail.x, rail.floor, rail.gap});
                    proved = rail.x;
                }
                points.add(new float[]{end, closing.phase.floor, closing.phase.gap});
                var next = continuedSingleStaff(staff, end, proved, List.copyOf(boundaries),
                        new StaffPitchTrack(points));
                if (origins != null) {
                    var member = next.firstStaff;
                    origins.reframedTrack(staff, member, member.gap, member.left, member.right, member.slope, member.track);
                    origins.markCurvedOwnership(member, divider, proved);
                }
                systems.set(i, next);
                break;
            }
        }
    }

    private static LocalClosing localPrintedClosing(StaffRun staff, byte[] labels, byte[] prepared, byte[] source,
            int width, int height, int seed, int firstAllowed, int edge, int stop) {
        float gap = staff.gap;
        if (seed <= staff.left + gap*3) return null;
        int step = Math.max(7, Math.round(gap*.78f));
        var rails = traceLocalClosingRails(staff,prepared,source,width,height,seed,stop,false);
        Rail last = rails.isEmpty() ? null : rails.get(rails.size()-1);
        if (rails.size() < 12 || last == null || last.x - edge < gap * 5) return null;
        var axes = new ArrayList<CurveCut>();
        var phases = new ArrayList<Rail>();
        for (int i = 1; i < rails.size(); i++) {
            var l = rails.get(i-1);
            var r = rails.get(i);
            if (r.x < firstAllowed || r.x - l.x > step * 3) continue;
            float slope = (r.floor - l.floor) / (r.x - l.x);
            for (int x = Math.max(firstAllowed, l.x); x < r.x; x++) {
                float t = (x - l.x) / (float)(r.x - l.x);
                inspectSourceClosingAxis(axes, phases, labels, prepared, source, width, height, x,
                        l.floor + (r.floor - l.floor)*t, l.gap + (r.gap - l.gap)*t, slope, false);
            }
        }
        var anchor = rails.get(rails.size() - 5);
        float slope = (last.floor - anchor.floor) / (last.x - anchor.x);
        for (int x = last.x; x <= Math.min(stop, last.x+Math.round(last.gap*3.5f)); x++)
            inspectSourceClosingAxis(axes, phases, labels, prepared, source, width, height, x,
                    last.floor + (x-last.x)*slope, last.gap, slope, true);
        if (axes.size() != 2) return null;
        var interior = axes.get(0);
        var end = axes.get(1);
        if (interior.cap() || !end.cap() || Math.abs(interior.x() - edge) > gap*5
                || end.x() - edge < gap*8 || end.x() - interior.x() < gap*8) return null;
        boolean head = rails.stream().anyMatch(rail -> rail.x > edge + gap*2
                && rail.x < end.x() - gap && printedPrefixHead(rail, labels, prepared, source, width, height));
        return head ? new LocalClosing(List.copyOf(rails), interior, end, phases.get(1)) : null;
    }

    private static List<Rail> traceLocalClosingRails(StaffRun staff, byte[] prepared, byte[] source,
            int width, int height, int seed, int stop, boolean wide) {
        return traceLocalClosingRails(staff, prepared, source, width, height, seed, stop, wide, false);
    }

    private static List<Rail> traceLocalClosingRails(StaffRun staff, byte[] prepared, byte[] source,
            int width, int height, int seed, int stop, boolean wide, boolean extendedSeed) {
        return traceLocalClosingRails(staff, prepared, source, width, height, seed, stop, wide, extendedSeed, 0);
    }

    private static List<Rail> traceLocalClosingRails(StaffRun staff, byte[] prepared, byte[] source,
            int width, int height, int seed, int stop, boolean wide, boolean extendedSeed, float seedPhase) {
        float gap = staff.gap;
        int step = Math.max(7, Math.round(gap * .78f));
        float pace = staff.slope;
        var rails = new ArrayList<Rail>();
        Rail last = null;
        for (int x = seed; x <= stop; x += step) {
            if (last == null ? x - seed > 4 * step : x - last.x > 4 * step) break;
            float hint = last == null ? sourcePrefixFloor(staff, x, width) + seedPhase * gap
                    : last.floor + (x - last.x) * pace;
            float[] fit = sourceClosingFit(source, prepared, width, height, x, hint,
                    last == null ? gap : last.gap, pace, last == null, wide, extendedSeed);
            if (fit == null || Math.abs(fit[1] - gap) > gap * .18f) continue;
            if (last != null) {
                float observed = (fit[0] - last.floor) / (x - last.x);
                if (Math.abs(observed) > .53f) continue;
                pace = .46f * pace + .54f * observed;
            }
            last = new Rail(x, fit[0], fit[1]);
            rails.add(last);
        }
        return rails;
    }

    private static void inspectSourceClosingAxis(List<CurveCut> axes, List<Rail> phases,
            byte[] labels, byte[] prepared, byte[] source, int width, int height, int x,
            float floor, float gap, float slope, boolean terminalOnly) {
        for (int offset : new int[]{0,-1,1,-2,2}) {
            int y = Math.round(floor + offset);
            int score = orientedDividerAt(labels, prepared, source, width, height, x,
                    Math.round(floor + offset - 4*gap), y, gap);
            if (score == 0) continue;
            boolean cap = closedCurvedTail(labels, prepared, source, width, height, x, y, gap, slope);
            if (terminalOnly && !cap) continue;
            int i = axes.size()-1;
            var cut = new CurveCut(x, score, cap);
            var phase = new Rail(x, y, gap);
            if (i < 0 || x - axes.get(i).x() > gap*.52f) {
                axes.add(cut);
                phases.add(phase);
            } else if (cap && !axes.get(i).cap() || cap == axes.get(i).cap() && score > axes.get(i).score()) {
                axes.set(i, cut);
                phases.set(i, phase);
            }
            break;
        }
    }

    private static float[] sourceClosingFit(byte[] raw, byte[] prepared, int w, int h, int x, float hint,
            float gap, float slope, boolean seed, boolean wide, boolean extendedSeed) {
        float[] offsets = !seed ? new float[]{0,-.35f,.35f}
                : extendedSeed ? new float[]{0,-.75f,.75f,-1.5f,1.5f,-2.25f,2.25f,-3,3,-3.7f,3.7f,-4.5f,4.5f}
                : wide ? new float[]{0,-.75f,.75f,-1.5f,1.5f,-2.25f,2.25f,-3,3,-3.7f,3.7f}
                : new float[]{0,-.75f,.75f,-1.5f,1.5f};
        for (float bias : offsets) {
            for (float delta : new float[]{0,-.18f,.18f}) {
                var fit = localContrastFit(raw, prepared, w, h, x, hint + bias*gap, gap, slope + delta);
                if (fit != null) return fit;
            }
        }
        return null;
    }

    private static void completeRegisteredCurvedClosures(List<SystemRun> systems, byte[] labels,
            byte[] prepared, byte[] source,int width,int height,SelectedMeasureOrigins origins) {
        if(systems.size()<6 || source==null || prepared==null || source==prepared
                || source.length!=prepared.length) return;
        for(int i=0;i<systems.size();i++) {
            var old=systems.get(i);
            if(old.members.size()!=1||old.boundaries.size()<5) continue;
            var staff=old.firstStaff;
            int end=old.boundaries.get(old.boundaries.size()-1);
            float gap=staff.gap;
            if(staff.track==null || gap<9 || gap>24 || end<width*.48f || end>width-gap*12
                    || nearFiniteStaffClosing(staff,source,prepared,width,height,end)) continue;
            var anchors=registeredOwnerSamples(staff,prepared,source,width,height);
            if(anchors.size()<5) continue;
            var seed=anchors.get(anchors.size()-1);
            if(end-seed.x()<gap*10 || end-seed.x()>gap*52) continue;
            int stop=Math.min(width-Math.round(gap*4),end+Math.round(gap*24));
            var trace=traceCurvedClosing(source,prepared,width,height,seed,stop);
            var closed=selectCurvedClosure(old,trace,labels,prepared,source,width,height);
            if(closed==old)continue;
            var next=closed.firstStaff;

            if(origins!=null) {
                origins.reframedTrack(staff,next,next.gap,next.left,next.right,next.slope,next.track);
                origins.markCurvedOwnership(next,end,closed.continuationLastRail);
            }

            systems.set(i,closed);
        }
    }

    private static List<CurveSample> traceCurvedClosing(byte[] raw,byte[] prepared,int width,int height,
            Rail seed,int stop) {
        float nominal=seed.gap();
        int stride=Math.round(nominal*1.12f);
        int stepCount=(stop-seed.x())/stride;
        int firstFloor=Math.max(6*stride,Math.round(seed.floor()-nominal*9));
        int limit=Math.min(height-2*stride,Math.round(seed.floor()+nominal*3));
        int heightCount=limit-firstFloor+1;
        if(stepCount<8 || heightCount<1) return List.of();
        float[] spacings={nominal*.88f,nominal*.92f,nominal*.96f,nominal,nominal*1.04f,nominal*1.08f,nominal*1.12f};
        float[] slopes={-.36f,-.24f,-.12f,0,.12f,.24f};
        int span=heightCount*spacings.length;
        var back=new int[stepCount][span];
        var seen=new byte[stepCount][span];
        var previous=new float[span];
        var next=new float[span];
        java.util.Arrays.fill(previous,Float.NEGATIVE_INFINITY);
        previous[3*heightCount+Math.round(seed.floor())-firstFloor]=0;
        int extension=Math.round(nominal*5);
        int profileSize=heightCount+extension;
        int[][] paperProfile=new int[slopes.length][profileSize];
        for(int k=0;k<stepCount;k++) {
            int x=seed.x()+(k+1)*stride;
            readCurvedRailProfiles(raw,prepared,width,x,firstFloor-extension,paperProfile,slopes,nominal);
            java.util.Arrays.fill(next,Float.NEGATIVE_INFINITY);
            for(int scale=0;scale<spacings.length;scale++) {
                float spacing=spacings[scale];
                for(int row=0;row<heightCount;row++) {
                    int at=scale*heightCount+row;
                    for(int dy=-Math.round(stride*.47f);dy<=Math.round(stride*.29f);dy++) {
                        if(row-dy<0 || row-dy>=heightCount) continue;
                        int direction=Math.max(0,Math.min(slopes.length-1,Math.round((dy/(float)stride+.36f)/.12f)));
                        int[] profile=paperProfile[direction];
                        int railCount=0,weight=0,weak=100;
                        for(int rail=0;rail<5;rail++) {
                            int value=profile[extension+row-Math.round(rail*spacing)];
                            if(value>=11)railCount++;
                            weight+=Math.max(0,Math.min(value,44));
                            weak=Math.min(weak,value);
                        }
                        float evidence=railCount*11+weight*.32f+Math.max(0,weak)*1.7f-Math.abs(dy)*.65f;
                        for(int oldScale=Math.max(0,scale-1);oldScale<=Math.min(scale+1,spacings.length-1);oldScale++) {
                            int prior=oldScale*heightCount+row-dy;
                            float score=previous[prior]+evidence-Math.abs(scale-oldScale)*7;
                            if(score<=next[at])continue;
                            next[at]=score;
                            back[k][at]=prior;
                            seen[k][at]=(byte)railCount;
                        }
                    }
                }
            }
            var swap=previous;previous=next;next=swap;
        }
        int at=0;
        for(int j=1;j<span;j++) if(previous[j]>previous[at])at=j;
        if(!Float.isFinite(previous[at]))return List.of();
        var result=new ArrayList<CurveSample>();
        for(int i=stepCount-1;i>=0;i--) {
            result.add(new CurveSample(new Rail(seed.x()+(i+1)*stride,firstFloor+at%heightCount,
                    spacings[at/heightCount]),seen[i][at]));
            at=back[i][at];
        }
        result.add(new CurveSample(seed,5));
        java.util.Collections.reverse(result);
        return result;
    }

    private static void readCurvedRailProfiles(byte[] raw,byte[] prepared,int width,int x,int firstRow,
            int[][] profiles,float[] slopes,float gap) {
        int flank=Math.max(3,Math.round(gap*.28f));
        int reach=Math.round(gap*1.35f);
        int[] votes=new int[13];
        for(int i=0;i<slopes.length;i++) {
            for(int row=0;row<profiles[i].length;row++) {
                for(int s=0;s<votes.length;s++) {
                    int dx=-reach+Math.round(2f*reach*s/(votes.length-1));
                    int y=firstRow+row+Math.round(dx*slopes[i]);
                    int at=y*width+x+dx;
                    votes[s]=Math.min(localContrast(raw,width,at,flank),
                            Math.round(localContrast(prepared,width,at,flank)*.8f));
                }
                java.util.Arrays.sort(votes);
                profiles[i][row]=votes[5];
            }
        }
    }

    private static SystemRun selectCurvedClosure(SystemRun old,List<CurveSample> trace,byte[] labels,
            byte[] prepared,byte[] source,int width,int height) {
        if(trace.size()<10)return old;
        var staff=old.firstStaff;
        float gap=staff.gap;
        int end=old.boundaries.get(old.boundaries.size()-1);
        int prefix=old.boundaries.get(old.boundaries.size()-2);
        var axes=new ArrayList<CurveCut>();
        int inward=0;
        for(int i=1;i<trace.size();i++) {
            var a=trace.get(i-1);var b=trace.get(i);
            var first=a.rail();var last=b.rail();
            if(last.x()<end-gap*3)continue;
            if(first.x()>end && a.rails()>=4)inward++;
            if(inward<2 || first.x()<prefix+gap*3 || i<4)continue;
            if(trace.get(i-2).rails()<3 || trace.get(i-3).rails()<3
                    || Math.max(a.rails(),b.rails())<3 && trace.get(i-2).rails()<4)continue;
            float slope=(last.floor()-first.floor())/(last.x()-first.x());
            for(int x=Math.max(first.x(),end+1);x<last.x();x++) {
                float t=(x-first.x())/(float)(last.x()-first.x());
                float floor=first.floor()+(last.floor()-first.floor())*t;
                float spacing=first.gap()+(last.gap()-first.gap())*t;
                int score=0;
                boolean closing=false;
                for(int offset=-2;offset<=2;offset++) for(float scale:new float[]{.97f,1,1.03f}) {
                    float local=floor+offset,g=spacing*scale;
                    if(!ClosedStaffBarPhase.provesClosingRule(source,width,height,x,local,g)
                            || !ClosedStaffBarPhase.provesClosingRule(prepared,width,height,x,local,g))continue;
                    int strength=orientedDividerAt(labels,prepared,source,width,height,x,
                            Math.round(local-4*g),Math.round(local),g);
                    if(strength==0)continue;
                    boolean cap=closedCurvedTail(labels,prepared,source,width,height,x,local,g,slope);
                    if(cap==closing && strength<=score || closing && !cap)continue;
                    score=strength;closing=cap;
                }
                if(score==0)continue;
                var cut=new CurveCut(x,score,closing);
                if(axes.isEmpty() || axes.get(axes.size()-1).x()+gap*.75f<x)axes.add(cut);
                else {
                    int index=axes.size()-1;
                    var prior=axes.get(index);
                    if(closing&&!prior.cap() || closing==prior.cap()&&score>prior.score())axes.set(index,cut);
                }
            }
        }
        if(axes.size()!=2 || axes.get(0).cap() || !axes.get(1).cap())return old;
        int x=axes.get(0).x(),cap=axes.get(1).x();
        if(x-end<gap*3 || cap-x<gap*4 || cap-end<gap*7)return old;
        var cuts=new ArrayList<>(old.boundaries.subList(0,old.boundaries.size()-1));
        cuts.add(x);
        cuts.add(cap);
        int seed=trace.get(0).rail().x();
        var points=new ArrayList<float[]>();
        for(int u=staff.left;u<seed;u+=Math.round(gap)) {
            var phase=staff.track.at(u);
            points.add(new float[]{u,phase[0],phase[1]});
        }
        for(var p:trace) {
            var q=p.rail();
            points.add(new float[]{q.x(),q.floor(),q.gap()});
            if(q.x()>=cap)break;
        }

        int proved=trace.stream().filter(v->v.rail().x()<cap && v.rails()>=3)
                .mapToInt(v->v.rail().x()).max().orElse(end);
        return continuedSingleStaff(staff,cap,proved,List.copyOf(cuts),new StaffPitchTrack(points));
    }

    private static void reconnectFadedStaffTails(List<SystemRun> systems, byte[] labels,
            byte[] prepared, byte[] source, int width, int height, SelectedMeasureOrigins origins) {
        if(prepared==null || source==null || prepared==source || prepared.length!=source.length
                || systems.size()<6) return;
        for(int i=0;i<systems.size();i++) {
            var old=systems.get(i);
            if(old.members.size()!=1 || old.boundaries.size()<5) continue;
            var continued=reconnectFadedStaffTail(old,labels,prepared,source,width,height);
            if(continued==old) continue;
            var row=continued.firstStaff;

            if(origins!=null) {
                origins.reframedTrack(old.firstStaff,row,row.gap,row.left,row.right,row.slope,row.track);
                origins.markContinuation(row,old.boundaries.get(old.boundaries.size()-1),continued.continuationLastRail);
            }
            systems.set(i,continued);
        }
    }

    private static SystemRun reconnectFadedStaffTail(SystemRun system, byte[] labels, byte[] prepared,
            byte[] source, int width, int height) {
        var staff=system.firstStaff;
        var cuts=system.boundaries;
        int end=cuts.get(cuts.size()-1);
        float gap=staff.gap;
        if(staff.track==null || gap<9 || gap>26 || end-staff.left<width*.4f || end>=width-gap*18 || end<gap*9)
            return system;
        var phase=staff.track.at(end);
        var inner=staff.track.at(end-gap*6);
        float floor=phase[0], localGap=phase[1], slope=(floor-inner[0])/(gap*6);
        int top=Math.round(floor-4*localGap), bottom=Math.round(floor);
        boolean known=false;
        for(int x=end-2;x<=end+2&&!known;x++)
            known=orientedDividerAt(labels,prepared,source,width,height,x,top,bottom,localGap)>0
                    || ClosedStaffBarPhase.provesClosingRule(source,width,height,x,floor,localGap)
                       && ClosedStaffBarPhase.provesClosingRule(prepared,width,height,x,floor,localGap);
        if(!known || closedCurvedTail(labels,prepared,source,width,height,end,floor,localGap,slope)) return system;


        var shortTail=continueUnbrokenStaffTail(system,labels,prepared,source,width,height,end,floor,localGap,slope);
        if(shortTail!=system) return shortTail;

        var points=new ArrayList<Rail>();
        int step=Math.round(gap*2.3f);
        for(int x=end+step;x<=Math.min(width-step*2,end+Math.round(gap*29));x+=step) {
            float forecast=floor+(x-end)*slope;
            float pace=slope;
            float spacing=gap;
            if(points.size()>=2) {
                var a=points.get(points.size()-2); var b=points.get(points.size()-1);
                pace=(b.floor()-a.floor())/(b.x()-a.x());
                forecast=b.floor()+pace*(x-b.x());
                spacing=b.gap();
            }
            var a=PrintedDirectionStaff.nearbyPrintedRules(source,width,height,x,forecast,spacing);
            var b=PrintedDirectionStaff.nearbyPrintedRules(prepared,width,height,x,forecast,spacing);
            if(a==null || b==null || Math.abs(a[0]-b[0])>gap*.25f || Math.abs(a[1]-b[1])>gap*.12f) {
                var fallback=localContrastFit(source,prepared,width,height,x,forecast,spacing,pace);
                if(fallback==null) continue;
                a=b=fallback;
            }
            float found=(a[0]+b[0])*.5f;
            if(Math.abs(found-forecast)>gap*1.65f)continue;
            points.add(new Rail(x,found,(a[1]+b[1])*.5f));
        }
        if(points.size()<4) return system;
        var first=points.get(0);
        var last=points.get(points.size()-1);
        var penultimate=points.get(points.size()-2);
        if(first.x()-end<step*3 || first.x()-end>step*6 || last.x()-penultimate.x()>step*2
                || last.x()-first.x()<gap*9) return system;

        int bridgeHits=0, bridgeSamples=0;
        Rail from=new Rail(end,floor,localGap);
        for(var to:points) {
            if(to.x()-from.x()>step*2) {
                var proof=partialRailBridge(source,prepared,width,height,from,to,step);
                bridgeHits+=proof[0];
                bridgeSamples+=proof[1];
                if(proof[0]<2 || proof[0]<proof[1]*.48f) return system;
            }
            from=to;
        }
        if(bridgeSamples==0 || bridgeHits<3) return system;

        var axes=new ArrayList<DividerAxis>();
        for(int n=1;n<points.size();n++) {
            var a=points.get(n-1);var b=points.get(n);
            if(b.x()-a.x()>step*2) {
                int left=b.x()-Math.round(b.gap()*.60f);
                float ratio=(left-a.x())/(float)(b.x()-a.x());
                a=new Rail(left,a.floor()+ratio*(b.floor()-a.floor()),a.gap()+ratio*(b.gap()-a.gap()));
            }
            collectRegisteredAxes(axes,a,b,labels,prepared,source,width,height,false);
        }
        if(axes.isEmpty()) return system;
        float lateSlope=(last.floor()-penultimate.floor())/(last.x()-penultimate.x());
        int cap=verifiedFarCap(labels,prepared,source,width,height,last,lateSlope);
        if(cap<=axes.get(axes.size()-1).x()+gap*3) return system;

        var restored=new ArrayList<>(cuts);
        for(var axis:axes) {
            int x=axis.x();
            if(x-restored.get(restored.size()-1)>=gap*3 && cap-x>=gap*3) restored.add(x);
        }
        if(restored.size()==cuts.size() || restored.size()>cuts.size()+3) return system;
        restored.add(cap);
        var pitch=new ArrayList<float[]>();
        for(int x=staff.left;x<end;x+=step) {
            var original=staff.track.at(x);
            pitch.add(new float[]{x,original[0],original[1]});
        }
        pitch.add(new float[]{end,floor,localGap});
        for(var rail:points) pitch.add(new float[]{rail.x(),rail.floor(),rail.gap()});
        pitch.add(new float[]{cap,last.floor()+lateSlope*(cap-last.x()),last.gap()});
        return continuedSingleStaff(staff,cap,-1,
                List.copyOf(restored),new StaffPitchTrack(pitch));
    }


    private static SystemRun continueUnbrokenStaffTail(SystemRun system,byte[] labels,byte[] prepared,
            byte[] source,int width,int height,int end,float floor,float gap,float slope) {
        // A verified former end can instead be an interior axis. Require a
        // continuous five-rule run followed by a separate physical closing rule.
        var points=new ArrayList<Rail>();
        points.add(new Rail(end,floor,gap));
        int step=Math.max(5,Math.round(gap));
        var track=system.firstStaff.track;
        int misses=0;
        for(int x=end+step;x<width-gap*5 && x-end<=gap*12;x+=step) {
            var last=points.get(points.size()-1);
            var own=track.at(x);
            var before=track.at(x-gap*2);
            var after=track.at(x+gap*2);
            float frameSlope=(after[0]-before[0])/(gap*4);
            float predicted=own[0];
            var found=localContrastFit(source,prepared,width,height,x,predicted,own[1],frameSlope);
            if(found==null || Math.abs(found[0]-predicted)>gap*.24f
                    || Math.abs(found[1]-gap)>gap*.09f) {
                if(++misses>=3) break;
                continue;
            }
            misses=0;
            float derivative=(found[0]-last.floor())/(x-last.x());
            slope=.65f*slope+.35f*derivative;
            points.add(new Rail(x,found[0],found[1]));
        }
        var last=points.get(points.size()-1);
        if(points.size()<5 || last.x()-end<gap*5) return system;
        for(int i=1;i<points.size();i++) {
            var a=points.get(i-1);var b=points.get(i);
            if(b.x()-a.x()<=step) continue;
            var bridge=partialRailBridge(source,prepared,width,height,a,b,step);
            if(bridge[0]>=2 && bridge[0]*2>=bridge[1]) continue;
            // One missed sample can be bracketed by multiple independent
            // phase fits on both sides and the finite closing rule below.
            if(bridge[0]==0 || b.x()-a.x()!=step*2 || i<3 || points.size()-i<3) return system;
        }
        int first=-1, finish=-1;
        float capFloor=0,capGap=0;
        for(int x=last.x()+2;x<=last.x()+gap*3.4f && x<width-1;x++) {
            float predicted=last.floor()+slope*(x-last.x());
            for(int dy=-2;dy<=2;dy++) for(float scale:new float[]{1,.95f,1.05f}) {
                float f=predicted+dy;
                float g=last.gap()*scale;
                if(!ClosedStaffBarPhase.provesClosingRule(source,width,height,x,f,g)
                        || !ClosedStaffBarPhase.provesClosingRule(prepared,width,height,x,f,g)
                        || !closedCurvedTail(labels,prepared,source,width,height,x,f,g,slope)) continue;
                if(first>=0 && x-finish>gap*.4f) return system;
                if(first<0) first=x;
                finish=x; capFloor=f; capGap=g;
                break;
            }
        }
        if(first<0 || finish-first<1 || finish-first>gap*.7f) return system;
        int cap=(first+finish)/2;
        var cuts=new ArrayList<>(system.boundaries);
        cuts.add(cap);
        var staff=system.firstStaff;
        var sampled=new ArrayList<float[]>();
        for(int x=staff.left;x<end;x+=step) {
            var prior=staff.track.at(x);
            sampled.add(new float[]{x,prior[0],prior[1]});
        }
        for(var point:points) sampled.add(new float[]{point.x(),point.floor(),point.gap()});
        sampled.add(new float[]{cap,capFloor+slope*(cap-finish),capGap});
        return continuedSingleStaff(staff,cap,last.x(),
                List.copyOf(cuts),new StaffPitchTrack(sampled));
    }


    private static SystemRun continuedSingleStaff(StaffRun staff,int cap,int lastRail,
            List<Integer> boundaries,StaffPitchTrack track) {
        var result=new SystemRun(new StaffRun(staff.top,staff.bottom,staff.gap,staff.left,cap,
                boundaries,staff.slope,track));
        result.continuationLastRail=lastRail;
        return result;
    }

    private static int[] partialRailBridge(byte[] raw,byte[] prepared,int w,int h,Rail a,Rail b,int step) {
        int hit=0,samples=0;
        float slope=(b.floor()-a.floor())/(b.x()-a.x());
        for(int x=a.x()+step/2;x<b.x()-step/3;x+=step/2) {
            float phase=(x-a.x())/(float)(b.x()-a.x());
            float f=a.floor()+phase*(b.floor()-a.floor()), gap=a.gap()+phase*(b.gap()-a.gap());
            int reach=Math.round(gap*.8f),flank=Math.round(gap*.31f);
            if(x<reach || x+reach>=w || f<gap*6 || f+gap*2>=h) continue;
            int best=0;
            for(int dy=-2;dy<=2;dy++) {
                int supported=0;
                for(int line=0;line<5;line++) {
                    int hits=0,count=0;
                    for(int dx=-reach;dx<=reach;dx+=2) {
                        int y=Math.round(f-line*gap+dy+slope*dx);
                        int at=y*w+x+dx;
                        if(localContrast(raw,w,at,flank)>=12 && localContrast(prepared,w,at,flank)>=20)hits++;
                        count++;
                    }
                    if(hits>=count*.56f)supported++;
                }
                best=Math.max(best,supported);
            }
            if(best>=2)hit++;
            samples++;
        }
        return new int[]{hit,samples};
    }

    private static int verifiedFarCap(byte[] labels,byte[] prepared,byte[] source,int width,int height,
            Rail last,float slope) {
        int start=-1,end=-1;
        int bound=Math.min(width-2,last.x()+Math.round(last.gap()*3.2f));
        for(int x=last.x()+1;x<=bound;x++) {
            float floor=last.floor()+slope*(x-last.x());
            if(!ClosedStaffBarPhase.provesClosingRule(source,width,height,x,floor,last.gap())
                    || !ClosedStaffBarPhase.provesClosingRule(prepared,width,height,x,floor,last.gap())
                    || !closedCurvedTail(labels,prepared,source,width,height,x,floor,last.gap(),slope))continue;
            if(start>=0 && x-end>last.gap()*.45f) return -1;
            if(start<0)start=x;
            end=x;
        }
        return start<0 ? -1:(start+end)/2;
    }

    static float[] localContrastFit(byte[] raw, byte[] prepared,int width,int height,
            int x,float hint,float gap,float slope) {
        int reach=Math.round(gap*2.4f), flank=Math.round(gap*.31f), phase=Math.round(gap*.51f);
        if (x-reach<2 || x+reach>=width-2 || hint<7*gap || hint+4*gap>=height) return null;
        float best=Float.NEGATIVE_INFINITY;
        float[] result=null;
        int[] valuesRaw = new int[25], valuesPrepared = new int[25], offsets = new int[25];
        for (int j = 0; j < offsets.length; j++) offsets[j] = -reach + Math.round(2f * reach * j / (offsets.length - 1));
        for (int dy=-phase;dy<=phase;dy++) for (float scale:new float[]{.94f,.97f,1f,1.03f,1.06f}) {
            float spacing=gap*scale;
            for (float velocity=Math.max(-.46f,slope-.09f);velocity<=Math.min(.46f,slope+.091f);velocity+=.03f) {
                float strength=0;
                boolean complete=true;
                for(int line=0;line<5;line++) {
                    float floor=hint+dy-line*spacing;
                    int weakRaw = 0, weakPrepared = 0;
                    for (int j = 0; j < valuesRaw.length; j++) {
                        int dx = offsets[j];
                        int row = Math.round(floor + dx * velocity);
                        int at = row * width + x + dx;
                        int originalContrast = localContrast(raw, width, at, flank);
                        if (originalContrast < 12 && ++weakRaw > 10) {
                            complete = false;
                            break;
                        }
                        int preparedContrast = localContrast(prepared, width, at, flank);
                        if (preparedContrast < 22 && ++weakPrepared > 10) {
                            complete = false;
                            break;
                        }
                        valuesRaw[j] = originalContrast;
                        valuesPrepared[j] = preparedContrast;
                    }
                    if (!complete) break;
                    java.util.Arrays.sort(valuesRaw);
                    java.util.Arrays.sort(valuesPrepared);
                    int a=valuesRaw[10],b=valuesPrepared[10];
                    if(a<12 || b<22) {complete=false; break;}
                    strength+=Math.min(a,60)+.45f*Math.min(b,100);
                }
                strength-=Math.abs(dy)*1.8f+Math.abs(spacing-gap)*4+Math.abs(velocity-slope)*22;
                if(!complete || strength<=best) continue;
                best=strength;
                result=new float[]{hint+dy,spacing};
            }
        }
        return result;
    }

    private static int localContrast(byte[] gray,int width,int at,int flank) {
        int center = Math.min(gray[at]&255,Math.min(gray[at-width]&255,gray[at+width]&255));
        return Math.min(gray[at-flank*width]&255,gray[at+flank*width]&255)-center;
    }


    private static boolean closedCurvedTail(byte[] labels, byte[] prepared, byte[] source,
            int width, int height, int x, float floor, float gap, float slope) {
        if (ClosedHeadBarlineGuard.attached(source,width,height,x,Math.round(floor-4*gap),Math.round(floor),gap))
            return false;
        int outside = Math.round(x+gap*1.6f);
        int farther = Math.round(x+gap*3.7f);
        if (farther>=width-2) return false;
        int flank=Math.round(gap*.3f), offset=Math.round(gap*.16f);
        int count=0;
        for (int xx=outside;xx<=farther;xx+=Math.max(2,offset)) {
            for(int line=0;line<5;line++) {
                int y = Math.round(floor+slope*(xx-x)-line*gap);
                if(y<flank+4 || y+flank+4>=height) return false;
                for(int dy=-offset;dy<=offset;dy++) {
                    int at=(y+dy)*width+xx;
                    if (localContrast(source,width,at,flank)>15 || localContrast(prepared,width,at,flank)>28) {
                        count++;
                        break;
                    }
                }
            }
        }
        return count <= 2;
    }

    /** Retire a retained suffix only when the written rails end together before it. */
    static void trimDetachedSystemTails(List<SystemRun> systems,
            byte[] prepared, byte[] original, int width, int height) {
        if (prepared == null || original == null || prepared == original || original.length != prepared.length)
            return;
        for (var system : systems) {
            var cuts = system.boundaries;
            int last = cuts.size() - 1;
            if (last < 2 || system.gap < 6 || system.gap > 32) continue;
            int end = cuts.get(last);
            for (int index = last - 1; index >= Math.max(1, last - 3); index--) {
                int cut = cuts.get(index);
                if (end - cut < system.gap * 5 || cut - cuts.get(index - 1) < system.gap * 4) continue;
                if (!detachedSystemTail(system, original, prepared, width, height, cut, end)
                        && !(index == last - 1 && detachedPairedRailResumption(
                                system, original, prepared, width, height, cut, end))) continue;
                system.boundaries = List.copyOf(cuts.subList(0, index + 1));
                break;
            }
        }
    }

    private static boolean detachedSystemTail(SystemRun system, byte[] original, byte[] prepared,
            int width, int height, int cut, int end) {
        for (var staff : system.members) {
            float gap = staff.gap;
            int margin = Math.round(gap);
            int stride = Math.max(2, Math.round(gap * .2f));
            int inside = cut - 4 * margin, before = cut - margin, outside = cut + margin;
            if (inside < staff.left || end >= width || outside >= end) return false;
            int supporting = 0, samples = 0;
            for (int x = inside; x <= before; x += stride) {
                if (railCountAt(original, width, height, staff, x) >= 4
                        && railCountAt(prepared, width, height, staff, x) >= 4) supporting++;
                samples++;
            }
            if (supporting < samples * .8f) return false;
            // Short ligatures and paper can cross one probe. A continuing row cannot
            // survive as a few stray rail-like pixels on either registered plane.
            int detachedInk = 0, overlapRun = 0;
            for (int x = outside; x <= end; x += stride) {
                boolean printed = railCountAt(original, width, height, staff, x) >= 3
                        || railCountAt(prepared, width, height, staff, x) >= 3;
                if (printed) detachedInk++;
                overlapRun = printed ? overlapRun + stride : 0;
                if (overlapRun > gap * .65f || detachedInk * stride > gap) return false;
            }
            if (system.members.size() == 1
                    && !nearFiniteStaffClosing(staff, original, prepared, width, height, cut)) return false;
        }
        return true;
    }

    // A shared cut can close both lanes even when distant texture looks like rails
    // in the normalized image. Require a common empty shoulder and no new raw staff.
    private static boolean detachedPairedRailResumption(SystemRun system, byte[] original, byte[] prepared,
            int width, int height, int cut, int end) {
        if (system.members.size() != 2 || end - cut < system.gap * 10 || end >= width) return false;
        for (var staff : system.members) {
            float gap = staff.gap;
            if (staff.track == null || staff.boundaries.stream().noneMatch(x -> Math.abs(x - cut) <= gap * .85f))
                return false;
            int stride = Math.max(2, Math.round(gap * .4f));
            int shoulderStart = cut - Math.round(gap * 3.2f);
            int clearEnd = cut + Math.round(gap * 7);
            if (shoulderStart < staff.left || clearEnd >= end) return false;
            for (int x = shoulderStart; x <= cut - gap; x += stride)
                if (railCountAt(original, width, height, staff, x) < 4
                        || railCountAt(prepared, width, height, staff, x) < 4) return false;
            for (int x = cut + Math.round(gap * 1.3f); x <= clearEnd; x += stride)
                if (railCountAt(original, width, height, staff, x) >= 3
                        || railCountAt(prepared, width, height, staff, x) >= 3) return false;
            int raw = 0, preparedRun = 0;
            for (int x = clearEnd + stride; x <= end; x += stride) {
                if (railCountAt(original, width, height, staff, x) >= 3) raw++;
                preparedRun = railCountAt(prepared, width, height, staff, x) >= 4
                        ? preparedRun + stride : 0;
                if (raw * stride > gap || preparedRun >= gap * 3) return false;
            }
        }
        return true;
    }

    private static boolean nearFiniteStaffClosing(StaffRun staff, byte[] original, byte[] prepared,
            int width, int height, int cut) {
        int radius = Math.round(staff.gap * 1.15f);
        for (int x = Math.max(1, cut - radius); x < width - 1 && x <= cut + radius; x++) {
            var at = staff.track == null ? null : staff.track.at(x);
            float gap = at == null ? staff.gap : at[1];
            float floor = at == null ? staff.bottom + staff.slope * (x - width * .5f) : at[0];
            for (int phase = -2; phase <= 2; phase++)
                if (ClosedStaffBarPhase.provesClosingRule(original,width, height, x, floor + phase, gap)
                        && ClosedStaffBarPhase.provesClosingRule(prepared,width, height, x, floor + phase, gap))
                    return true;
        }
        return false;
    }

    /** Adjudicate a disputed staff end in the same physical frame on both rasters. */
    static int corroboratedStaffEnd(byte[] labels, byte[] gray, byte[] source, int width,
            int height, StaffRun staff, int trimmedRight) {
        float gap = staff.gap;
        if (gray == null || source == null || gray == source || source.length != gray.length
                || gap < 6 || gap > 30 || staff.boundaries.size() < 4) return trimmedRight;
        int span = Math.round(gap * 6);
        int proposed = staff.right;
        int previous = staff.boundaries.get(staff.boundaries.size() - 2);
        boolean restoration = proposed - trimmedRight >= span;
        boolean unsupportedMargin = proposed == trimmedRight && proposed - previous >= span;
        if (!restoration && !unsupportedMargin) return trimmedRight;
        int[] rows = new int[5];
        for (int line = 0; line < 5; line++) rows[line] = Math.round(staff.top + line * gap);
        int[] raw = StaffEndpointInk.rawStaffColumns(source, width, height, rows, gap, staff.slope, staff.track);
        int[] prepared = StaffEndpointInk.rawStaffColumns(gray, width, height, rows, gap, staff.slope, staff.track);
        if (restoration) {
            int originalEnd = StaffEndpointInk.continuousPrintedRight(raw, trimmedRight, gap);
            int preparedEnd = StaffEndpointInk.continuousPrintedRight(prepared, trimmedRight, gap);
            if (Math.min(originalEnd, preparedEnd) >= proposed - 1
                    && StaffEndpointInk.clippedClosingHead(labels, width, height, trimmedRight,
                            proposed, rows, gap, staff.slope)) {
                return proposed;
            }
            return trimmedRight;
        }

        int sample = Math.round(gap * 3);
        int shoulder = 0, outside = 0;
        for (int x = previous - sample; x < previous; x++) {
            if (x >= 0 && raw[x] >= 4 && prepared[x] >= 4) shoulder++;
        }
        for (int x = previous + Math.round(gap); x <= proposed; x++) {
            if (raw[x] >= 3 || prepared[x] >= 3) outside++;
        }
        // An isolated mask hit has no staff owner past a closed rail with no printed continuation.
        if (shoulder < sample * .60f || outside != 0 || proposed - previous < gap * 8)
            return trimmedRight;
        var phase = staff.track == null ? null : staff.track.at(previous);
        float bottom = phase == null ? staff.bottom + staff.slope * (previous - width * .5f) : phase[0];
        float spacing = phase == null ? gap : phase[1];
        int radius = Math.max(2, Math.round(gap * .4f));
        for (int x = previous - 2; x <= previous + 2; x++) {
            for (int y = Math.round(bottom) - radius; y <= Math.round(bottom) + radius; y++) {
                if (ClosedStaffBarPhase.provesClosingRule(source, width, height, x, y, spacing)
                        && ClosedStaffBarPhase.provesClosingRule(gray, width, height, x, y, spacing)) {
                    return previous;
                }
            }
        }
        return trimmedRight;
    }


    /** A late staff start may be the opening when earlier cuts lie across detached photo texture. */
    static void trimDetachedEnsembleStarts(List<SystemRun> systems, byte[] labels,
            byte[] prepared, byte[] original, int width, int height) {
        if (prepared == null || original == null || prepared.length != original.length) return;
        for (var system : systems) {
            if (system.members.size() < 2 || system.boundaries.size() < 4) continue;
            int start = system.boundaries.get(0), end = system.boundaries.get(system.boundaries.size() - 1);
            float gap = system.gap;
            if (gap < 6 || gap > 32 || end - start < 20 * gap) continue;
            for (int i = 1; i + 2 < system.boundaries.size(); i++) {
                int opening = system.boundaries.get(i);
                if (opening - start < gap * 11 || opening - start > (end - start) * .36f) continue;
                if (!detachedEnsembleOpening(system, labels, prepared, original, width, height, opening, start))
                    continue;
                system.boundaries = List.copyOf(system.boundaries.subList(i, system.boundaries.size()));
                break;
            }
        }
    }

    private static boolean detachedEnsembleOpening(SystemRun system, byte[] labels,
            byte[] prepared, byte[] original, int width, int height, int opening, int first) {
        int anchors = 0, witnessedGlyphs = 0;
        for (var staff : system.members) {
            float gap = staff.gap;
            float[] phase = staff.track == null ? null : staff.track.at(opening);
            float floor = phase == null ? staff.bottom + staff.slope * (opening - width * .5f) : phase[0];
            float spacing = phase == null ? gap : phase[1];
            int top = Math.max(0, Math.round(floor - 5 * spacing));
            int bottom = Math.min(height - 1, Math.round(floor + spacing));
            if (Math.abs(staff.left - opening) <= gap * 1.5f) anchors++;
            if (staff.boundaries.stream().noneMatch(x -> Math.abs(x - opening) <= gap * 1.65f)) return false;
            int glyphs = countLabel(labels, width, height, CLEF_OR_KEY, opening,
                    Math.min(width - 1, opening + Math.round(spacing * 5)),top,bottom);
            if (glyphs >= spacing * spacing * .22f) witnessedGlyphs++;
            int contrast = 0, tested = 0;
            int stride = Math.max(2, Math.round(gap * .18f));
            for (int x = Math.round(opening + gap); x <= opening + gap * 6; x += stride) {
                if (x >= width) return false;
                if (railCountAt(original,width,height,staff,x) >= 4
                        && railCountAt(prepared,width,height,staff,x) >= 4) contrast++;
                tested++;
            }
            if (contrast < tested * .58f) return false;
            int clear = 0;
            tested = 0;
            for (int x = Math.round(opening - 8 * gap); x <= opening - gap * 1.75f; x += stride) {
                if (railCountAt(original,width,height,staff,x) < 3
                        && railCountAt(prepared,width,height,staff,x) < 3) clear++;
                tested++;
            }
            if (clear < tested * .94f) return false;
            int run = 0, longest = 0;
            for (int x = first; x < opening - gap * 1.75f; x += stride) {
                boolean supported = railCountAt(original,width,height,staff,x) >= 4
                        && railCountAt(prepared,width,height,staff,x) >= 4;
                run = supported ? run + stride : 0;
                longest = Math.max(longest,run);
            }
            if (longest > gap * 4) return false;
        }
        return anchors >= 1 && witnessedGlyphs >= 1;
    }


    /** Short slurs and wedges above the first system can acquire a five-line semantic fit. */
    static boolean unsupportedHeaderFragment(StaffRun row, StaffRun below, byte[] prepared,
            byte[] source, int width, int height) {
        if (row.track != null || row.boundaries.size() != 2 || row.right - row.left >= width / 5
                || row.left < below.left || row.right > below.right || below.right - below.left < width / 2
                || row.bottom >= below.top || below.top - row.bottom > 3 * below.gap
                || prepared == null || source == null || !hasPrintedStaff(source, width, height, below))
            return false;
        PrintedStaffAdmission.Rules rules =
                (line, x) -> row.top + line * row.gap + row.slope * (x - width * .5f);
        return !boundedPrintedFragment(source, width, height, row, rules)
                && !boundedPrintedFragment(prepared, width, height, row, rules);
    }

    private static void removeCompressedInteriorFragments(List<StaffRun> rows, byte[] prepared,
            byte[] source, int width, int height) {
        if (prepared == null || rows.size() < 5) return;
        if (source == null) source = prepared;
        var tracks = rows.stream().filter(row -> row.track != null).toList();
        if (tracks.size() < 4) return;
        var aliases = new ArrayList<StaffRun>();
        for (var row : rows) {
            if (row.track != null || row.boundaries.size() != 2 || row.right - row.left > width * .64f)
                continue;
            float center = (row.top + row.bottom) * .5f;
            StaffRun above = null, below = null;
            for (var track : tracks) {
                float other = (track.top + track.bottom) * .5f;
                if (other < center && (above == null || track.top > above.top)) above = track;
                if (other > center && (below == null || track.top < below.top)) below = track;
            }
            if (above == null || below == null || row.gap >= Math.min(above.gap, below.gap) * .85f
                    || Math.max(above.gap, below.gap) > Math.min(above.gap, below.gap) * 1.2f
                    || above.right - above.left < width * .55f || below.right - below.left < width * .55f) continue;
            int left = Math.max(row.left, Math.max(above.left, below.left));
            int right = Math.min(row.right, Math.min(above.right, below.right));
            if (right - left < (row.right - row.left) * .8f) continue;
            int bracketed = 0, enclosed = 0;
            for (int i = 1; i <= 9; i++) {
                int x = left + (right - left) * i / 10;
                var upper = above.track.at(x);
                var lower = below.track.at(x);
                float middle = center + row.slope * (x - width / 2f);
                if (middle > upper[0] - 4 * upper[1] && middle < lower[0]) enclosed++;
                if (middle > upper[0] + row.gap * .4f
                        && middle < lower[0] - 4 * lower[1] - row.gap * .4f) bracketed++;
            }
            if (bracketed < 3 || enclosed < 7 || !hasPrintedStaff(source, width, height, above)
                    || !hasPrintedStaff(source, width, height, below)) continue;
            PrintedStaffAdmission.Rules rules =
                    (line, x) -> row.top + line * row.gap + row.slope * (x - width / 2f);
            if (boundedPrintedFragment(source, width, height, row, rules)
                    || source != prepared && boundedPrintedFragment(prepared, width, height, row, rules)) continue;
            aliases.add(row);
        }
        rows.removeAll(aliases);
    }


    private static void removeBroadInteriorAliases(List<StaffRun> rows, byte[] prepared, byte[] source,
            int width, int height) {
        if (source == null || prepared == null || source == prepared || source.length != prepared.length
                || rows.size() < 7) return;
        var tracked = rows.stream().filter(r -> r.track != null).toList();
        var aliases = new ArrayList<StaffRun>();
        for(var row : rows) {
            if (row.track != null || row.boundaries.size()!=2 || row.right-row.left<width*.64f) continue;
            StaffRun above = null, below = null;
            for(var owner:tracked) {
                if(owner.top<row.top && (above==null || above.top<owner.top)) above=owner;
                if(owner.top>row.top && (below==null || below.top>owner.top)) below=owner;
            }
            if(above==null || below==null || below.top-above.top>row.gap*18) continue;
            var occupied=new BitSet(source.length);
            boolean bracketed=true;
            for(var anchor:List.of(above,below)) {
                int left=Math.max(anchor.left,row.left),right=Math.min(anchor.right,row.right);
                if(right-left<(row.right-row.left)*.35f) {bracketed=false;break;}
                PrintedStaffAdmission.Rules local=(line,x)-> {
                    var at=anchor.track.at(x);
                    return at[0]-(4-line)*at[1];
                };
                var verified=PrintedStaffAdmission.railEvidence(source,width,height,left,right,anchor.gap,local);
                if(verified.alignedColumns()<verified.columns()*.20f || verified.longestRun()<anchor.gap*1.5f) {
                    bracketed=false;
                    break;
                }
                addOwnedStaffRails(occupied,width,height,left,right,anchor.gap,local);
            }
            if(!bracketed) continue;
            PrintedStaffAdmission.Rules local=(line,x)->row.top+line*row.gap+row.slope*(x-width*.5f);
            if (independentStaffRailsOrFragments(source,width,height,row.left,row.right,row.gap,local,occupied)
                    || independentStaffRailsOrFragments(prepared,width,height,row.left,row.right,row.gap,local,occupied))
                continue;
            aliases.add(row);
        }
        rows.removeAll(aliases);
    }

    static void addOwnedStaffRails(BitSet mask,int width,int height,int left,int right,float gap,
            PrintedStaffAdmission.Rules rules) {
        int radius=Math.max(1,Math.round(gap*.34f));
        for(int x=left;x<=right;x++) for(int line=0;line<5;line++) {
            int center=Math.round(rules.y(line,x));
            for(int y=Math.max(0,center-radius);y<=Math.min(height-1,center+radius);y++) mask.set(y*width+x);
        }
    }

    static boolean independentStaffRailsOrFragments(byte[] gray,int width,int height,int left,int right,float gap,
            PrintedStaffAdmission.Rules rules,BitSet owned) {
        var ink=PrintedStaffAdmission.railEvidence(gray,width,height,left,right,gap,rules,owned);
        return ink.alignedColumns()>=Math.max(12,Math.round(ink.columns()*.026f))
                || ink.longestRun()>=gap*2
                || InteriorStaffScaleEvidence.printedFragments(gray,width,height,left,right,gap,rules,Math.round(gap*3),owned);
    }

    private static boolean boundedPrintedFragment(byte[] gray, int width, int height, StaffRun row,
            PrintedStaffAdmission.Rules rules) {
        var ink = PrintedStaffAdmission.railEvidence(gray, width, height, row.left, row.right, row.gap, rules);
        return ink.alignedColumns() >= Math.max(12, ink.columns() * .03f)
                || InteriorStaffScaleEvidence.printedFragments(gray, width, height, row.left, row.right, row.gap, rules);
    }

    /** Recover a divider whose label is incomplete in the final physical staff frame. */
    private static void recoverCorroboratedSingleStaffDividers(List<SystemRun> systems, byte[] labels,
            byte[] prepared, byte[] source, int width, int height) {
        if (prepared == null || source == null || source == prepared || source.length != prepared.length
                || systems.size() < 5) return;
        for (var system : systems) {
            if (system.members.size() != 1) continue;
            var staff = system.firstStaff;
            float gap = staff.gap;
            if (gap < 9 || gap > 26 || system.boundaries.size() < 6) continue;
            int minimum = MeasureBoundaryColumns.minimumMeasureGap(width, gap);
            var cuts = new ArrayList<Integer>();
            var rows = new int[5];
            for (int i = 1; i < system.boundaries.size(); i++) {
                int left = system.boundaries.get(i - 1), right = system.boundaries.get(i);
                cuts.add(left);
                if (right - left < gap * 11) continue;
                int first = -1, last = -1;
                for (int x = left + minimum; x <= right - minimum; x++) {
                    var measured = staff.track == null ? null : staff.track.at(x);
                    float localGap = measured == null ? gap : measured[1];
                    float bottom = measured == null
                            ? staff.bottom + staff.slope * (x - width * .5f) : measured[0];
                    for (int line = 0; line < 5; line++)
                        rows[line] = Math.round(bottom - (4 - line) * localGap);
                    if (!corroboratedPartialDivider(labels, prepared, source, width, height, x, rows, localGap))
                        continue;
                    if (first < 0) first = x;
                    if (last >= 0 && x - last > gap * .35f) {
                        // More than one shaft in an unresolved span requires another hypothesis.
                        last = -1;
                        break;
                    }
                    last = x;
                }
                if (last > first && last - first <= gap * .65f) cuts.add((first + last) / 2);
            }
            cuts.add(system.boundaries.get(system.boundaries.size() - 1));
            if (cuts.size() != system.boundaries.size() && cuts.size() <= 32)
                system.boundaries = List.copyOf(cuts);
        }
    }

    static boolean corroboratedPartialDivider(byte[] labels, byte[] prepared, byte[] source,
            int width, int height, int x, int[] rows, float gap) {
        if (x < 1 || x >= width - 1 || rows[0] < 0 || rows[4] >= height) return false;
        int covered = 0, keyOnly = 0;
        for (int y = rows[0]; y <= rows[4]; y++) {
            int at = y * width + x;
            if (isVerticalInk(labels[at - 1]) || isVerticalInk(labels[at]) || isVerticalInk(labels[at + 1]))
                covered++;
            else if (labels[at - 1] == CLEF_OR_KEY || labels[at] == CLEF_OR_KEY || labels[at + 1] == CLEF_OR_KEY)
                keyOnly++;
        }
        // The two registered planes must back the same finite rule. Normalization
        // alone can generate an isolated-looking stroke from a crease or a blot.
        if (covered >= gap * 2.4f
                && FiniteBarlineEvidence.isolatedFullHeightRule(source, width, height, x, rows, gap, 0)
                && FiniteBarlineEvidence.provesFiniteBarline(labels, prepared, width, height, x, rows, gap, 0)
                && !ClosedHeadBarlineGuard.attached(source, width, height, x, rows[0], rows[4], gap)) return true;
        // A detector can put the same isolated shaft in the signature mask.
        // Keep the prepared-plane head veto and corroborate a nearby source core.
        if (covered < gap * 2.4f && keyOnly >= gap * 1.7f && covered + keyOnly >= gap * 3.2f) {
            for (int axis = Math.max(1, x - 1); axis <= Math.min(width - 2, x + 1); axis++) {
                if (FiniteBarlineEvidence.isolatedFullHeightRule(source, width, height, axis, rows, gap, 0)
                        && !ClosedHeadBarlineGuard.attached(source, width, height, axis, rows[0], rows[4], gap)
                        && FiniteBarlineEvidence.provesFiniteBarline(labels, prepared, width, height, x, rows, gap, 0))
                    return true;
            }
            return false;
        }
        // A thin branch can look like a filled head once the page is normalized.
        // Require an uninterrupted prepared shaft, an independent source rule,
        // and no local head in the image or the semantic mask.
        return covered >= gap * 3.4f
                && FiniteBarlineEvidence.isolatedFullHeightRule(source, width, height, x, rows, gap, 0)
                && !ClosedHeadBarlineGuard.attached(source, width, height, x, rows[0], rows[4], gap)
                && FiniteBarlineEvidence.detachedPreparedAxis(labels, prepared, width, height, x, rows, gap);
    }

    /** Recover an interior rule in the physical staff frame before decoding note onsets. */
    static void recoverOrientedSingleStaffDividers(List<SystemRun> systems, byte[] labels,
            byte[] prepared, byte[] source, int width, int height, boolean contrast) {
        if (prepared == null || source == null || source == prepared || source.length != prepared.length)
            return;
        for (var system : systems) {
            if (system.members.size() != 1 || system.boundaries.size() < 4) continue;
            var staff = system.firstStaff;
            float gap = staff.gap;
            if (gap < 7 || gap > 26) continue;
            int margin = Math.round(2.75f * gap);
            int broadSpan = contrast ? Math.round(Math.max(16 * gap, medianRegisteredBarWidth(system.boundaries) * 1.45f)) : 0;
            var cuts = new ArrayList<Integer>();
            for (int i = 1; i < system.boundaries.size(); i++) {
                int left = system.boundaries.get(i - 1), right = system.boundaries.get(i);
                cuts.add(left);
                boolean enclosedOnly = right - left < broadSpan;
                if (enclosedOnly && right - left < 24 * gap) continue;
                int first = -1, last = -1, best = -1, bestScore = 0;
                for (int x = left + margin; x <= right - margin; x++) {
                    var measured = staff.track == null ? null : staff.track.at(x);
                    float localGap = measured == null ? gap : measured[1];
                    float hint = measured == null
                            ? staff.bottom + staff.slope * (x - width * .5f) : measured[0];
                    int middle = Math.round(hint - 2 * localGap);
                    if (middle < 0 || middle >= height || x < 1 || x >= width - 1) continue;
                    if ((source[middle * width + x] & 255) >= 190) continue;
                    float[] rails;
                    if (contrast) {
                        if (x - left < localGap * 8 || right - x < localGap * 8) continue;
                        if (enclosedOnly && !shaftIsland(labels, width, height, x, hint, localGap)) continue;
                        if (!dividerSeedBetweenRails(labels, width, height, x, hint, localGap)) continue;
                        // The staff slope can seed the search without a tracked profile.
                        // The local fit still needs agreeing evidence from both rasters.
                        float slope = staff.track == null ? staff.slope
                                : (staff.track.at(x + margin)[0] - staff.track.at(x - margin)[0]) / (2 * margin);
                        rails = localContrastFit(source, prepared, width, height, x, hint, localGap, slope);
                        if (rails != null && Math.abs(rails[0] - hint) > localGap * .45f) rails = null;
                    } else {
                        rails = PrintedDirectionStaff.nearbyPrintedRules(source, width, height, x, hint, localGap);
                    }
                    if (rails == null) continue;
                    int top = Math.round(rails[0] - 4 * rails[1]), bottom = Math.round(rails[0]);
                    int score = enclosedOnly ? 0 : orientedDividerAt(labels, prepared, source, width, height, x, top, bottom, rails[1]);
                    if (score == 0 && contrast && right - left >= 24 * localGap
                            && x - left > 8 * localGap && right - x > 8 * localGap
                            && dividerSeedBetweenRails(labels, width, height, x, bottom, rails[1]))
                        score = enclosedDivider(labels, prepared, source, width, height, x, top, bottom, rails[1]);
                    if (score == 0) continue;
                    if (first < 0) first = x;
                    if (last >= 0 && x - last > gap * .45f) {
                        best = -1;
                        break;
                    }
                    last = x;
                    if (score > bestScore) {
                        bestScore = score;
                        best = x;
                    }
                }
                if (best >= 0 && last - first <= gap * .7f) {
                    cuts.add(best);
                }
            }
            cuts.add(system.boundaries.get(system.boundaries.size() - 1));
            if (cuts.size() != system.boundaries.size() && cuts.size() <= 32)
                system.boundaries = List.copyOf(cuts);
        }
    }

    private static boolean shaftIsland(byte[] labels, int width, int height, int x, float bottom, float gap) {
        int radius = Math.round(.30f * gap);
        if (x < radius || x + radius >= width || bottom >= height || bottom < 4 * gap) return false;
        for (int y = Math.round(bottom - 4 * gap); y <= bottom; y++)
            for (int j = x-radius; j <= x+radius; j++)
                if (labels[y * width + j] == NOTEHEAD) return true;
        return false;
    }

    /** Nominate only shafts with semantic support between the staff lines. */
    private static boolean dividerSeedBetweenRails(byte[] labels, int width, int height,
            int x, float floor, float gap) {
        int spaces = 0;
        for (int space = 0; space < 4; space++) {
            int y = Math.round(floor - (space + .5f) * gap);
            if (y < 0 || y >= height) return false;
            for (int dx = -1; dx <= 1; dx++) {
                byte label = labels[y * width + x + dx];
                if (isVerticalInk(label) || label == CLEF_OR_KEY) {
                    spaces++;
                    break;
                }
            }
        }
        return spaces >= 3;
    }

    // A tiny interior head classification can interrupt an otherwise
    // continuous bar. Accept only a narrow, finite shaft through all four
    // spaces with no head-sized shoulder or other head pixels beside it.
    static int enclosedDivider(byte[] labels, byte[] prepared, byte[] source, int width, int height,
            int x, int top, int bottom, float gap) {
        if (gap < 9 || gap > 26 || bottom - top < 3.85f * gap || bottom - top > 4.15f * gap
                || x < gap * 2 || x + 2 * gap >= width || top < gap || bottom + gap >= height) return 0;
        int lean = Math.round(.44f * gap), margin = Math.round(.67f * gap);
        int minX = width, maxX = -1, minY = height, maxY = -1;
        for (int y = top; y <= bottom; y++) {
            for (int j = x - margin; j <= x + margin; j++) {
                if (labels[y * width + j] != NOTEHEAD) continue;
                minX = Math.min(j, minX);
                maxX = Math.max(j, maxX);
                minY = Math.min(y, minY);
                maxY = Math.max(y, maxY);
                if (maxX - minX + 1 > gap * .31f || maxY - minY + 1 > gap * .35f) return 0;
            }
        }
        if (maxX < 0 || minY < top + .22f * gap || maxY > bottom - .22f * gap
                || ClosedHeadBarlineGuard.attached(source, width, height, x, top, bottom, gap)) return 0;
        int best = 0;
        for (int d = -lean; d <= lean; d++) {
            int from = x - d / 2, to = from + d;
            int center = from + Math.round(d * ((minY + maxY) * .5f - top) / (bottom - top));
            if (minX < center - .19f * gap || maxX > center + .19f * gap
                    || !FiniteBarlineEvidence.axisEndsAt(source, width, height, from, top, -1, gap)
                    || !FiniteBarlineEvidence.axisEndsAt(source, width, height, to, bottom, 1, gap)) continue;
            int vertical = 0, dark = 0, clear = 0;
            for (int y = top; y <= bottom; y++) {
                int i = y * width + from + Math.round(d * (y - top) / (float) (bottom - top));
                if (isVerticalInk(labels[i])) vertical++;
                if ((prepared[i] & 255) < 130 && (source[i] & 255) < 135) dark++;
                if ((prepared[i-margin] & 255) > 158 && (prepared[i+margin] & 255) > 158
                        && (source[i-margin] & 255) > 135 && (source[i+margin] & 255) > 135) clear++;
            }
            int n = bottom - top + 1;
            if (vertical >= n * .65f && dark >= n * .96f && clear >= n * .52f)
                best = Math.max(best, dark + vertical);
        }
        return best;
    }

    /** Divider recovery must not reintroduce a beamed downstem rejected by the first pass.
     * A fitted cap may miss the ledger head by a fraction of the local spacing. Require
     * semantic head support and agreement on the same phase in both raster planes. */
    // A stem may cross all four spaces. Require a labeled head joined to
    // one end and a thick horizontal beam at the other, in either direction.
    private static boolean attachedBeamStem(byte[] labels, byte[] prepared, byte[] source,
            int w, int h, int x, int top, int bottom, float gap, int direction) {
        int reach = Math.round(1.25f * gap);
        if (x < reach || x + reach >= w || top < reach || bottom + reach >= h) return false;
        int head = direction > 0 ? bottom : top;
        int beam = direction > 0 ? top : bottom;
        int joined = 0;
        for (int dy = 0; dy <= reach; dy++) {
            int p = (head + direction * dy) * w + x;
            int ink = 0, heads = 0;
            for (int dx = 0; dx <= .85f * gap; dx++) {
                int at = p - direction * dx;
                if ((source[at] & 255) < 170 && (prepared[at] & 255) < 170) ink++;
                if (labels[at] == NOTEHEAD) heads++;
            }
            if (ink >= .68f * gap && heads >= .45f * gap) joined++;
        }
        if (joined < .22f * gap) return false;
        for (int side = -1; side <= 1; side += 2) {
            int thickness = 0;
            for (int y = beam - reach; y <= beam + reach; y++) {
                int ink = 0, symbols = 0;
                for (int dx = 0; dx <= gap; dx++) {
                    int at = y * w + x + side * dx;
                    if ((source[at] & 255) < 170 && (prepared[at] & 255) < 170) ink++;
                    if (labels[at] == SYMBOL) symbols++;
                }
                thickness = ink >= .85f * gap && symbols >= .5f * gap ? thickness + 1 : 0;
                if (thickness >= .22f * gap) return true;
            }
        }
        return false;
    }

    private static boolean beamedDividerStem(byte[] labels, byte[] prepared, byte[] source,
            int width, int height, int x, int top, int bottom, float gap) {
        if (attachedBeamStem(labels, prepared, source, width, height, x, top, bottom, gap, 1)
                || attachedBeamStem(labels, prepared, source, width, height, x, top, bottom, gap, -1)) return true;
        if (gap < 9 || gap > 28 || countLabel(labels, width, height, NOTEHEAD,
                x, x + Math.round(gap), top - Math.round(gap), top) < gap * gap * .08f) return false;
        int[] rows = {top, Math.round(top + gap), Math.round(top + 2 * gap), Math.round(top + 3 * gap), bottom};
        for (int shift = 0; shift >= -1; shift--) {
            int offset = shift * Math.round(gap * .18f);
            if (FiniteBarlineEvidence.beamedLedgerStem(source, width, height, x, rows, gap, offset)
                    && FiniteBarlineEvidence.beamedLedgerStem(prepared, width, height, x, rows, gap, offset))
                return true;
        }
        return false;
    }

    static int orientedDividerAt(byte[] labels, byte[] prepared, byte[] source,
            int width, int height, int x, int top, int bottom, float gap) {
        int lean = Math.max(2, Math.round(gap * .7f));
        int reach = Math.round(gap);
        if (top < reach || bottom + reach >= height || x < reach + lean || x + reach + lean >= width)
            return 0;
        int best = 0;
        boolean headOwnershipChecked = false;
        for (int displacement = -lean; displacement <= lean; displacement++) {
            int from = x - displacement / 2, to = from + displacement;
            if (!joinedStroke(prepared, source, width, from, to, top, bottom, gap, .85f)) continue;
            if (!FiniteBarlineEvidence.axisEndsAt(source, width, height, from, top, -1, gap)
                    || !FiniteBarlineEvidence.axisEndsAt(source, width, height, to, bottom, 1, gap)) continue;
            if (!headOwnershipChecked) {
                if (ClosedHeadBarlineGuard.attached(source, width, height, x, top, bottom, gap)) return 0;
                headOwnershipChecked = true;
            }
            int semantic = 0, dark = 0;
            boolean head = false;
            for (int y = top; y <= bottom; y++) {
                int column = from + Math.round((to - from) * (y - top) / (float) (bottom - top));
                int at = y * width + column;
                if ((source[at] & 255) < 155 && (prepared[at] & 255) < 155) dark++;
                boolean inkLabel = false;
                for (int offset = -1; offset <= 1; offset++) {
                    byte label = labels[at + offset];
                    if (label == NOTEHEAD) head = true;
                    inkLabel |= isVerticalInk(label) || label == CLEF_OR_KEY;
                }
                if (inkLabel) semantic++;
            }
            if (!head && semantic >= gap * 2.4f && dark >= gap * 2.6f) best = Math.max(best, dark);
        }
        if (best > 0 && beamedDividerStem(labels, prepared, source, width, height, x, top, bottom, gap))
            return 0;
        return best;
    }


    private static int medianRegisteredBarWidth(List<Integer> cuts) {
        if (cuts.size() < 2) return 0;
        int[] widths = new int[cuts.size() - 1];
        for (int i = 1; i < cuts.size(); i++) widths[i - 1] = cuts.get(i) - cuts.get(i - 1);
        java.util.Arrays.sort(widths);
        return widths[widths.length / 2];
    }

    private static boolean unusuallyWideRegisteredBar(List<Integer> cuts, int median, int x, float gap) {
        int at=java.util.Collections.binarySearch(cuts,x);
        if(at>=0)return false;
        int right=-at-1;
        if(right==0||right>=cuts.size())return false;
        int left=cuts.get(right-1),end=cuts.get(right);
        if(x-left<gap*3 || end-x<gap*3 || end-left<gap*15)return false;
        return end - left >= 1.45f * median;
    }

    private static int registeredAlternateFlankDivider(byte[] labels, byte[] prepared, byte[] source,
            int width, int height, int x, int top, int bottom, float gap,int radius) {
        int lean = Math.max(2, Math.round(gap * .7f));
        int reach = Math.round(gap);
        if (top < reach || bottom + reach >= height || x < reach + lean || x + reach + lean >= width)
            return 0;

        float fittedGap=(bottom-top)*.25f;

        // The narrow fully dark print and the widest finite contrast profile can
        // fall on neighboring columns of the same slanted shaft.
        boolean paired=false;
        for(int offset=-radius;offset<=radius&&!paired;offset++) {
            paired=ClosedStaffBarPhase.provesClosingRule(source,width,height,x+offset,bottom,fittedGap)
                    && ClosedStaffBarPhase.provesClosingRule(prepared,width,height,x+offset,bottom,fittedGap);
        }
        if(!paired) return 0;

        int flank=Math.max(4,Math.round(gap*.47f));
        int best = 0;
        boolean headOwnershipChecked = false;
        for (int displacement = -lean; displacement <= lean; displacement++) {
            int from = x - displacement / 2, to = from + displacement;
            if (!joinedStroke(prepared, source, width, from, to, top, bottom, gap, .85f, flank)) continue;
            if (!FiniteBarlineEvidence.axisEndsAt(source, width, height, from, top, -1, gap)
                    || !FiniteBarlineEvidence.axisEndsAt(source, width, height, to, bottom, 1, gap)) continue;
            if (!headOwnershipChecked) {
                if (ClosedHeadBarlineGuard.attached(source, width, height, x, top, bottom, gap)) return 0;
                headOwnershipChecked = true;
            }
            int semantic = 0, dark = 0;
            boolean head = false;
            for (int y = top; y <= bottom; y++) {
                int column = from + Math.round((to - from) * (y - top) / (float) (bottom - top));
                int at = y * width + column;
                if ((source[at] & 255) < 155 && (prepared[at] & 255) < 155) dark++;
                boolean inkLabel = false;
                for (int offset = -1; offset <= 1; offset++) {
                    byte label = labels[at + offset];
                    if (label == NOTEHEAD) head = true;
                    inkLabel |= isVerticalInk(label) || label == CLEF_OR_KEY;
                }
                if (inkLabel) semantic++;
            }
            if (!head && semantic >= gap * 2.4f && dark >= gap * 2.6f) best = Math.max(best, dark);
        }
        if (best > 0 && beamedDividerStem(labels, prepared, source, width, height, x, top, bottom, gap))
            return 0;
        return best;
    }

    /** Finish a cropped last measure at its printed cap even when its tail contains only a rest. */
    private static void restoreClosedRailCaps(List<SystemRun> systems, byte[] source, byte[] gray,
            int width, int height) {
        if (gray == null || source == null || source == gray) return;
        for (var system : systems) {
            var staff = system.firstStaff;
            if (system.members.size() != 1 || staff.track == null || system.boundaries.size() < 4) continue;
            int last = system.boundaries.size() - 1;
            int right = system.boundaries.get(last);
            var phase = staff.track.at(right);
            var rest = StaffEndpointInk.closingRest(source, gray, width, height, right, phase[0], phase[1]);
            if (rest == null) continue;
            int closing = rest.cap().edge();
            var bounds = new ArrayList<>(system.boundaries);
            bounds.set(last, closing);
            system.boundaries = List.copyOf(bounds);
        }
    }

    /** Long shared rules can disappear from every local staff vote. Require both
     * continuous paper ink and a stem label through the intervening whitespace. */
    private static void recoverEnsembleRules(List<SystemRun> systems, byte[] labels, byte[] gray,
            int width, int height) {
        if (gray == null) return;
        for (var system : systems) {
            if (system.members.size() < 3 || system.gap < 6) continue;
            int top = Math.max(0, system.top), bottom = Math.min(height - 1, system.bottom);
            if (bottom - top < system.gap * 14) continue;
            var cuts = system.boundaries;
            var found = new ArrayList<Integer>();
            int margin = Math.max(MeasureBoundaryColumns.minimumMeasureGap(width, system.gap),
                    Math.round(system.gap * 6));
            for (int i = 1; i < cuts.size(); i++) {
                int left = cuts.get(i - 1), right = cuts.get(i);
                if (right - left < 3 * margin) continue;
                int last = left;
                for (int x = left + margin; x <= right - margin; x++) {
                    if (!ensembleRule(labels, gray, width, x, top, bottom)) continue;
                    int start = x;
                    while (x + 1 < right && ensembleRule(labels, gray, width, x + 1, top, bottom)) x++;
                    int center = (start + x) / 2;
                    if (x - start + 1 <= system.gap * .65f && center - last >= margin
                            && right - center >= margin) {
                        found.add(center);
                        last = center;
                    }
                }
            }
            if (!found.isEmpty()) {
                found.addAll(cuts);
                found.sort(null);
                system.boundaries = found;
            }
        }
    }

    static boolean ensembleRule(byte[] labels, byte[] gray, int width, int x, int top, int bottom) {
        if (x < 0 || x >= width || top < 0 || bottom <= top || bottom >= gray.length / width) return false;
        int depth = bottom - top + 1;
        int misses = 0, other = 0, skip = 0;
        for (int y = top, at = top * width + x; y <= bottom; y++, at += width) {
            if ((gray[at] & 255) >= RAW_BARLINE_DARK) {
                if (++misses > depth / 25 || ++skip > depth / 70 + 1) return false;
            } else skip = 0;
            if (labels[at] != STEM_OR_REST && ++other > depth / 5) return false;
        }
        return true;
    }

    /** A displaced chord can cast a bar vote between heads. Require a separate
     * flagged stem on both staves and no printed rule at the voted column. */
    static int displacedStem(byte[] labels, byte[] gray, int width, int height,
            int x, int top, int bottom, float gap) {
        if (gap < 5 || x < 2 * gap || x + 2 * gap >= width || top < gap
                || bottom + gap >= height || bottom <= top) return 0;
        int depth = bottom - top + 1;
        int radius = Math.round(.26f * gap);
        for (int col = x - radius; col <= x + radius; col++) {
            int ink = 0;
            for (int y = top; y <= bottom; y++)
                if ((gray[y * width + col] & 255) < RAW_BARLINE_DARK) ink++;
            if (ink >= depth * .72f) return 0;
        }
        for (int side = -1; side <= 1; side += 2) {
            for (int d = radius + 1; d <= .8f * gap; d++) {
                int shaft = x + side * d;
                int ink = 0, stem = 0;
                for (int at = top * width + shaft; at <= bottom * width + shaft; at += width) {
                    if ((gray[at] & 255) >= RAW_BARLINE_DARK) continue;
                    ink++;
                    if (labels[at] == STEM_OR_REST) stem++;
                }
                if (ink < depth * .86f || stem < depth * .4f) continue;
                int head = side > 0 ? bottom : top;
                int tip = side > 0 ? top : bottom;
                int heads = 0, flags = 0;
                for (int dy = -radius; dy <= gap; dy++) {
                    for (int dx = 1; dx <= gap; dx++) {
                        int h = (head - side * dy) * width + shaft - side * dx;
                        int f = (tip + side * dy) * width + shaft + side * dx;
                        if (labels[h] == NOTEHEAD && (gray[h] & 255) < RAW_BARLINE_DARK) heads++;
                        if (labels[f] == SYMBOL && (gray[f] & 255) < RAW_BARLINE_DARK) flags++;
                    }
                }
                if (heads >= gap * gap * .3f && flags >= gap * gap * .12f) return side;
            }
        }
        return 0;
    }

    private static boolean pairedDisplacedStems(byte[] labels, byte[] gray, int width, int height,
            StaffRun upper, StaffRun lower, int x) {
        if (ownsBoundary(upper, x) == ownsBoundary(lower, x)) return false;
        int side = displacedStem(labels, gray, width, height, x, upper.top, upper.bottom, upper.gap);
        if (side == 0 || side != displacedStem(labels, gray, width, height,
                x, lower.top, lower.bottom, lower.gap)) return false;
        float gap = Math.max(upper.gap, lower.gap);
        int radius = Math.round(gap);
        int blank = 0;
        for (int y = upper.bottom + 1; y < lower.top; y++) {
            blank++;
            for (int col = x - radius; col <= x + radius; col++)
                if ((gray[y * width + col] & 255) < RAW_BARLINE_DARK) { blank = 0; break; }
            if (blank >= gap) return true;
        }
        return false;
    }


    /** In an ensemble with a shared bar grid, aligned piano chord shafts are two local events. */
    private static void removeAlignedChordShafts(
            List<SystemRun> systems, byte[] labels, byte[] gray, byte[] source, int width, int height) {
        for (var system : systems) {
            var members = system.members;
            var boundaries = system.boundaries;
            if (members.size() < 2 || boundaries.size() < 5) continue;
            int interior = boundaries.size() - 1;
            int sharedBoundaries = 0;
            for (int i = 1; i < interior && sharedBoundaries < 2; i++) {
                int x = boundaries.get(i);
                if (members.stream().allMatch(staff -> ownsBoundary(staff, x))) sharedBoundaries++;
            }
            if (sharedBoundaries < 2) continue;
            var lower = members.get(members.size() - 1);
            var upper = members.get(members.size() - 2);
            var retained = new ArrayList<Integer>(boundaries.size());
            retained.add(boundaries.get(0));
            for (int i = 1; i < interior; i++) {
                int x = boundaries.get(i);
                if (members.size() == 2) {
                    if (!pairedDisplacedStems(labels, gray, width, height, upper, lower, x)
                            || (source != gray && source != null && source.length == gray.length
                                    && !pairedDisplacedStems(labels, source, width, height, upper, lower, x)))
                        retained.add(x);
                    continue;
                }
                if (!ownsBoundary(lower, x)
                        || members.subList(0, members.size() - 1).stream()
                                .anyMatch(staff -> ownsBoundary(staff, x))
                        || (!separatedChordShafts(labels, gray, width, height, upper, lower, x)
                                && !openHeadAboveShaft(gray, width, height, x, lower.top, lower.gap)))
                    retained.add(x);
            }
            retained.add(boundaries.get(interior));
            if (retained.size() != boundaries.size()) system.boundaries = List.copyOf(retained);
        }
    }

    /** Keep a shared bar grid when one staff mistakes an uninterrupted double beam for a rule. */
    private static void removeUnsharedBeamCuts(
            List<SystemRun> systems, byte[] labels, byte[] source, int width, int height) {
        for (var system : systems) {
            var members = system.members;
            var boundaries = system.boundaries;
            // An inset staff start is not an interior bar. Require two complete
            // peer staves and a common closing edge before discarding the inset.
            if (members.size() >= 3 && boundaries.size() >= 3
                    && members.stream().allMatch(staff -> staff.boundaries.size() == 2
                            && ownsBoundary(staff, boundaries.get(boundaries.size() - 1)))
                    && members.stream().filter(staff -> ownsBoundary(staff, boundaries.get(0))).count() >= 2
                    && boundaries.get(boundaries.size() - 2) - boundaries.get(0) <= system.gap * 18
                    && boundaries.get(boundaries.size() - 1) - boundaries.get(0) >= system.gap * 40) {
                system.boundaries = List.of(boundaries.get(0), boundaries.get(boundaries.size() - 1));
                continue;
            }
            if (members.size() < 2 || boundaries.size() < 4) continue;
            // On a grand staff a stem can truncate one staff while its peer
            // reaches the real closing rule. Require two shared interior bars.
            boolean pair = members.size() == 2;
            if (pair && boundaries.size() < 5) continue;
            // The closing barline can corroborate a short row with one shared interior bar.
            long shared = boundaries.subList(1, boundaries.size()).stream()
                    .filter(x -> members.stream().allMatch(staff -> ownsBoundary(staff, x)))
                    .limit(2).count();
            if (shared < 2) continue;

            var retained = new ArrayList<>(boundaries);
            for (int i = 1; i < boundaries.size() - 1; i++) {
                Integer cut = boundaries.get(i);
                if (members.size() >= 4 && simultaneousBeams(
                        members, labels, source, width, height, cut)) {
                    retained.remove(cut);
                    continue;
                }
                StaffRun owner = null;
                for (var staff : members) {
                    if (!ownsBoundary(staff, cut)) continue;
                    if (owner != null) {
                        owner = null;
                        break;
                    }
                    owner = staff;
                }
                if (owner == null) continue;
                // A short pickup can be split at a clef shaft. Two longer
                // bars must follow and every part must show the same header.
                boolean clef = !pair && i == 1 && boundaries.size() >= 5
                        && cut - boundaries.get(0) <= 6 * system.gap
                        && boundaries.get(2) - cut <= 12 * system.gap
                        && boundaries.get(2) - cut < boundaries.get(3) - boundaries.get(2)
                        && boundaries.get(2) - cut < boundaries.get(4) - boundaries.get(3)
                        && members.stream().allMatch(staff -> headerAcrossCut(labels, width, height,
                                boundaries.get(0), cut, staff.top, staff.bottom, staff.gap));
                boolean stem = !pair && OrphanStemHeads.crossesStem(
                        labels, source, width, height, cut, owner.top, owner.bottom, owner.gap);
                if (pair) {
                    int end = boundaries.get(boundaries.size() - 1);
                    if (i != boundaries.size() - 2 || end - cut > owner.gap * 8
                            || !owner.boundaries.get(owner.boundaries.size() - 1).equals(cut)
                            || !ownsBoundary(members.get(owner == members.get(0) ? 1 : 0), end)
                            || !doubleBeamAcrossCut(source, width, height, owner, cut)) continue;
                } else if (!stem && !clef && members.stream().noneMatch(
                        staff -> doubleBeamAcrossCut(source, width, height, staff, cut))) continue;
                final int radius = Math.max(2, Math.round(owner.gap * .4f));
                boolean divider = false;
                for (var staff : members) {
                    // A nearby source vote on this staff can point back at the
                    // already verified unique stem or clef. Other staffs still arbitrate.
                    if ((stem || clef) && staff == owner) continue;
                    for (int x = cut - radius; x <= cut + radius; x++) {
                        if (x > 0 && x < width - 1 && hasSourceDivider(labels, source, width, height, x, staff)) {
                            divider = true;
                            break;
                        }
                    }
                    if (divider) break;
                }
                if (!divider) retained.remove(cut);
            }
            if (retained.size() != boundaries.size()) system.boundaries = List.copyOf(retained);
        }
    }

    // A vertical inside a clef can split the header before its key signature.
    static boolean headerAcrossCut(byte[] labels, int width, int height, int left, int cut,
            int top, int bottom, float gap) {
        int radius = Math.round(gap * .5f);
        int end = cut + Math.round(2.5f * gap);
        if (gap < 7 || cut - left < 2 * gap || end >= width) return false;
        return countLabel(labels, width, height, CLEF_OR_KEY, left, cut - radius, top, bottom) >= gap * gap
                && countLabel(labels, width, height, CLEF_OR_KEY, cut - radius, cut + radius, top, bottom) >= .4f * gap * gap
                && countLabel(labels, width, height, CLEF_OR_KEY, cut + radius, end, top, bottom) >= .4f * gap * gap
                && countLabel(labels, width, height, NOTEHEAD, left, end, top, bottom) == 0
                && countLabel(labels, width, height, STEM_OR_REST, cut - radius, cut + radius, top, bottom) < gap;
    }

    // Paired beamed figures can align their stems at a nominal divider.
    // Require continuous thick rails on two independent staves with no
    // unaccounted divider. A true shared cut still wins a majority.
    private static boolean simultaneousBeams(List<StaffRun> staffs, byte[] labels, byte[] ink,
            int width, int height, int cut) {
        int votes = 0, first = 0;
        for (var staff : staffs) {
            for (int bar : staff.boundaries) {
                if (Math.abs(bar - cut) > .68f * staff.gap) continue;
                // Aligned dividers in two voices are a stronger signal than beam thickness.
                if (votes == 1 && Math.abs(first - bar) < .55f * staff.gap) return false;
                if (++votes > 2) return false;
                first = bar;
                break;
            }
        }
        if (votes == 0) return false;
        int links = 0;
        for (var staff : staffs) {
            boolean owner = ownsBoundary(staff, cut);
            boolean rail = railAtCut(staff, labels, ink, width, height, cut, owner);
            if (owner && !rail) return false;
            if (rail) links++;
            if (owner) continue;
            int reach = Math.round(staff.gap * .4f);
            for (int x = cut - reach; x <= cut + reach; x++)
                if (x > 0 && x < width - 1 && hasSourceDivider(labels, ink, width, height, x, staff))
                    return false;
        }
        return links >= 2;
    }

    private static boolean railAtCut(StaffRun staff, byte[] labels, byte[] ink,
            int width, int height, int cut, boolean owner) {
        float g = staff.gap;
        int reach = Math.round(1.3f * g), n = reach * 2 + 1;
        if (g < 8 || g > 32 || cut < reach || cut >= width - reach) return false;
        int start = Math.max(0, staff.top - Math.round(2 * g));
        int end = Math.min(height - 1, staff.bottom + Math.round(2 * g));
        int run = 0;
        for (int y = start; y <= end; y++) {
            int dark = 0, symbol = 0;
            for (int p = y * width + cut - reach; p <= y * width + cut + reach; p++) {
                if ((ink[p] & 255) < 155) dark++;
                if (labels[p] == SYMBOL) symbol++;
            }
            if (dark < .96f * n || symbol < .64f * n) {
                run = 0;
                continue;
            }
            if (++run < .40f * g) continue;
            if (!owner) return true;
            int dir = y < (staff.top + staff.bottom) / 2 ? 1 : -1;
            int row = dir > 0 ? y : y - run + 1;
            int radius = Math.round(.7f * g);
            for (int col = cut - radius; col <= cut + radius; col++) {
                int stem = 0;
                for (int dy = 1; dy < 2.6f * g; dy++) {
                    int v = row + dy * dir;
                    if (v < 0 || v >= height) break;
                    int p = v * width + col;
                    if ((ink[p] & 255) > 155) break;
                    if (labels[p] == STEM_OR_REST) stem++;
                }
                if (stem >= 1.4f * g) return true;
            }
        }
        return false;
    }

    private static boolean doubleBeamAcrossCut(byte[] gray, int width, int height, StaffRun staff, int cut) {
        float[] local = staff.track == null ? null : staff.track.at(cut);
        float gap = local == null ? staff.gap : local[1];
        int radius = Math.round(gap * .68f);
        if (gap < 8 || gap > 32 || cut - radius < 0 || cut + radius >= width) return false;
        float shift = staff.slope * (cut - width * .5f);
        float floor = local == null ? staff.bottom + shift : local[0];
        int first = Math.max(0, Math.round(floor - 6 * gap));
        int last = Math.min(height - 1, Math.round(floor + 2 * gap));
        int beamThickness = Math.max(3, Math.round(gap * .32f));
        int runStart = -1, priorEnd = -1;
        for (int y = first; y <= last; y++) {
            int ink = 0;
            for (int x = cut - radius; x <= cut + radius; x++)
                if ((gray[y * width + x] & 255) < 185) ink++;
            if (ink >= (2 * radius + 1) * .94f) {
                if (runStart < 0) runStart = y;
                continue;
            }
            if (runStart >= 0 && y - runStart >= beamThickness && y - runStart <= gap * .8f) {
                int separation = runStart - priorEnd;
                if (priorEnd >= 0 && separation >= gap * .12f && separation <= gap * .55f) return true;
                priorEnd = y;
            }
            runStart = -1;
        }
        return false;
    }

    private static boolean ownsBoundary(StaffRun staff, int x) {
        return staff.boundaries.stream().anyMatch(bar -> Math.abs(bar - x) <= staff.gap * .68f);
    }

    // A downstem can end on the bottom rule and look like a full-height bar.
    // Require open paper above the shaft, then an enclosed counter to its right.
    static boolean openHeadAboveShaft(byte[] gray, int width, int height, int x, int top, float gap) {
        if (gap < 9 || gap > 32 || x < gap || x + 2 * gap >= width || top < gap || top + 4 * gap >= height)
            return false;
        int empty = 0, hollow = 0, stem = 0;
        for (int dy = 0; dy <= 3.6f * gap; dy++) {
            int p = (top + dy) * width + x;
            if (dy < .45f * gap) {
                boolean clear = true;
                for (int dx = -2; dx <= 2; dx++) if ((gray[p + dx] & 255) < 160) clear = false;
                if (clear) empty++;
            }
            if (dy <= 1.25f * gap) {
                int walls = 0, spaces = 0;
                for (int dx = 0; dx <= 1.65f * gap; dx++) {
                    if ((gray[p + dx] & 255) >= 160) {
                        if (dx >= .44f * gap && dx <= .94f * gap) spaces++;
                    } else if (dx <= .40f * gap) walls |= 1;
                    else if (dx >= gap && (walls & 2) == 0) {
                        // A neighboring bar extending above and below this pocket
                        // cannot supply the oval's right wall.
                        int start = top - Math.round(.5f * gap);
                        int end = top + Math.round(2.5f * gap);
                        int row = start;
                        while (row <= end && (gray[row * width + x + dx] & 255) < 160) row++;
                        if (row <= end) walls |= 2;
                    }
                }
                if (walls == 3 && spaces >= .30f * gap) hollow++;
            } else if ((gray[p] & 255) < 160 || (gray[p - 1] & 255) < 160 || (gray[p + 1] & 255) < 160) stem++;
        }
        return empty >= gap * .15f && hollow >= gap * .36f && stem >= gap * 2;
    }

    private static boolean separatedChordShafts(
            byte[] labels, byte[] gray, int width, int height, StaffRun upper, StaffRun lower, int x) {
        float gap = Math.max(upper.gap, lower.gap);
        int first = Math.round(upper.bottom + gap * .55f);
        int last = Math.round(lower.top - gap * .55f);
        if (last - first < gap * 1.8f) return false;
        int radius = Math.max(2, Math.round(gap * .2f));
        int blank = 0;
        for (int y = first; y <= last; y++) {
            boolean ink = false;
            for (int col = Math.max(0, x - radius); col <= Math.min(width - 1, x + radius); col++)
                if ((gray[y * width + col] & 255) < 185) { ink = true; break; }
            blank = ink ? 0 : blank + 1;
            if (blank >= gap * .55f) {
                int side = chordHeadSide(labels, gray, width, height, upper, x);
                return side != 0 && side == chordHeadSide(labels, gray, width, height, lower, x);
            }
        }
        return false;
    }

    /** Compare a clipped opening against the source row without replacing unrelated systems. */
    private static void recoverSourcePrefixes(List<SystemRun> systems, byte[] labels, byte[] prepared,
            byte[] source, int width, int height, SelectedMeasureOrigins origins) {
        if (source == null || prepared == null || source == prepared || source.length != prepared.length
                || systems.size() < 3) return;
        List<SystemRun> sourceRows = null;
        for (int i = 1; i + 1 < systems.size(); i++) {
            var row = systems.get(i);
            var above = systems.get(i - 1);
            var below = systems.get(i + 1);
            float gap = row.gap;
            if (row.members.size() != 1 || above.members.size() != 1 || below.members.size() != 1
                    || gap < 8 || gap > 26 || row.boundaries.size() < 5) continue;
            var staff = row.firstStaff;
            var hi = above.firstStaff;
            var lo = below.firstStaff;
            if (staff.left - Math.max(hi.left, lo.left) < gap * 7
                    || Math.abs(hi.left - lo.left) > gap * 5
                    || Math.abs(staff.right - hi.right) > gap * 10
                    || Math.abs(staff.right - lo.right) > gap * 10
                    || staff.top - hi.bottom < gap * 2 || lo.top - staff.bottom < gap * 2) continue;
            int shoulder = staff.left - Math.round(gap * 2);
            if (sourcePrefixRail(staff, prepared, source, width, height, shoulder,
                    sourcePrefixFloor(staff, shoulder, width), gap, staff.slope) == null) continue;

            if (sourceRows == null) sourceRows = detectSystems(labels, source, source, width, height, null).systems();
            var matches = sourceRows.stream().filter(alternate -> alternate.members.size() == 1
                    && Math.abs(alternate.top - row.top) <= gap * .52f
                    && Math.abs(alternate.bottom - row.bottom) <= gap * .52f
                    && Math.abs(alternate.gap - gap) <= gap * .15f).toList();
            if (matches.size() != 1) continue;
            var selected = sourcePrefixCandidate(row, matches.get(0), labels, prepared, source, width, height);
            if (selected == null) continue;
            var next = new StaffRun(staff.top, staff.bottom, staff.gap, selected.get(0), staff.right,
                    selected, staff.slope, staff.track);
            if (origins != null)
                origins.reframedTrack(staff, next, next.gap, next.left, next.right, next.slope, next.track);
            systems.set(i, new SystemRun(next));
        }
    }

    /**
     * An inset staff can lose its opening in both full-page passes. Admit a
     * complete interval between printed rules on the continuing staff.
     */
    private static void recoverBoundedSourceOpenings(List<SystemRun> systems, byte[] labels, byte[] prepared,
            byte[] source, int width, int height, SelectedMeasureOrigins origins) {
        if (source == null || prepared == null || source == prepared || source.length != prepared.length) return;
        for (int i = 1; i + 1 < systems.size(); i++) {
            var above = systems.get(i - 1);
            var row = systems.get(i);
            var below = systems.get(i + 1);
            float gap = row.gap;
            if (gap < 8 || gap > 26 || row.members.size() != 1 || above.members.size() != 1
                    || below.members.size() != 1 || row.boundaries.size() < 5) continue;
            var staff = row.firstStaff;
            int neighboringLeft = Math.max(above.firstStaff.left, below.firstStaff.left);
            if (staff.left - neighboringLeft < gap * 12 || row.boundaries.get(0) != staff.left
                    || staff.top - above.firstStaff.bottom < gap * 2
                    || below.firstStaff.top - staff.bottom < gap * 2) continue;

            var rails = rewindSourcePrefix(staff, prepared, source, width, height,
                    Math.max(neighboringLeft, staff.left - Math.round(gap * 42)));
            int inner = row.boundaries.get(1);
            var anchor = sourcePrefixRail(staff, prepared, source, width, height, inner,
                    sourcePrefixFloor(staff, inner, width), gap, staff.slope);
            if (rails.size() < 14 || anchor == null
                    || sourcePrefixAxis(List.of(anchor), labels, prepared, source, width, height, inner, false) < 0
                    || sourcePrefixAxis(rails, labels, prepared, source, width, height, staff.left, true) >= 0)
                continue;
            var axes = boundedOpeningRules(rails, labels, prepared, source, width, height, staff.left, gap);
            int inside = staff.left + Math.round((staff.right - staff.left) * .41f);
            var independent = rewindSourcePrefix(staff, prepared, source, width, height,
                    Math.max(neighboringLeft, staff.left - Math.round(gap * 42)), inside, true);
            var witnessed = boundedOpeningRules(independent, labels, prepared, source, width, height, staff.left, gap);
            axes.removeIf(x -> witnessed.stream().noneMatch(y -> Math.abs(x - y) <= gap * .45f));
            if (axes.size() < 2 || axes.size() > 4) continue;
            int left = axes.get(0), divider = axes.get(axes.size() - 1);
            if (staff.left - divider < gap * 3 || inner - divider < gap * 5
                    || !boundedOpeningHeads(rails, labels, prepared, source, width, height, divider, staff.left, gap))
                continue;
            boolean supported = true;
            for (int n = 1; n < axes.size() && supported; n++) {
                int a = axes.get(n - 1), b = axes.get(n);
                supported = b - a >= gap * 5
                        && boundedOpeningHeads(rails, labels, prepared, source, width, height, a, b, gap);
            }
            if (!supported) continue;
            var cuts = new ArrayList<>(axes);
            cuts.addAll(row.boundaries.subList(1, row.boundaries.size()));
            var next = new StaffRun(staff.top, staff.bottom, staff.gap, left, staff.right,
                    List.copyOf(cuts), staff.slope, staff.track);
            if (origins != null)
                origins.reframedTrack(staff, next, next.gap, next.left, next.right, next.slope, next.track);
            systems.set(i, new SystemRun(next));
        }
    }

    private static List<Integer> boundedOpeningRules(List<Rail> rails, byte[] labels, byte[] prepared,
            byte[] source, int width, int height, int oldLeft, float gap) {
        var axes = new ArrayList<Integer>();
        int previous = Integer.MAX_VALUE, best = -1, bestScore = 0;
        for (int i = 1; i < rails.size(); i++) {
            var right = rails.get(i - 1);
            var left = rails.get(i);
            if (right.x - left.x > gap * 2.4f) break;
            for (int x = Math.min(right.x, oldLeft - Math.round(gap * 2)); x > left.x; x--) {
                float t = (x - left.x) / (float) (right.x - left.x);
                float g = left.gap + t * (right.gap - left.gap);
                float y = left.floor + t * (right.floor - left.floor);
                int score = orientedDividerAt(labels, prepared, source, width, height,
                        x, Math.round(y - 4 * g), Math.round(y), g);
                if (score == 0) continue;
                if (previous - x > gap * .45f && best >= 0) {
                    axes.add(best);
                    bestScore = 0;
                }
                if (score > bestScore) {
                    bestScore = score;
                    best = x;
                }
                previous = x;
            }
        }
        if (best >= 0) axes.add(best);
        java.util.Collections.reverse(axes);
        return axes;
    }

    private static boolean boundedOpeningHeads(List<Rail> rails, byte[] labels, byte[] prepared,
            byte[] source, int width, int height, int left, int right, float gap) {
        return rails.stream().filter(rail -> rail.x > left + gap && rail.x < right - gap
                && printedPrefixHead(rail, labels, prepared, source, width, height)).count() >= 2;
    }

    static List<Integer> sourcePrefixCandidate(SystemRun row, SystemRun alternate, byte[] labels,
            byte[] prepared, byte[] source, int width, int height) {
        var staff = row.firstStaff;
        var sourceStaff = alternate.firstStaff;
        var current = row.boundaries;
        var proposed = alternate.boundaries;
        float gap = row.gap;
        int shift = current.get(0) - proposed.get(0);
        int prefixCount = proposed.size() - current.size() + 1;
        if (shift < gap * 7 || shift > gap * 48 || prefixCount < 2 || prefixCount > 5
                || current.get(0) != staff.left || proposed.get(0) != sourceStaff.left
                || proposed.get(prefixCount - 1) >= current.get(0) - gap * 2.5f
                || Math.abs(staff.right - sourceStaff.right) > gap * .7f) return null;
        for (int i = 1; i < current.size(); i++)
            if (Math.abs(current.get(i) - proposed.get(prefixCount + i - 1)) > gap * .5f) return null;

        var rails = rewindSourcePrefix(staff, prepared, source, width, height, proposed.get(0));
        if (rails.size() < 8) return null;
        int left = proposed.get(0);
        var last = rails.get(rails.size() - 1);
        if (last.x - left > gap * 2.2f) return null;
        int x = current.get(0);
        if (sourcePrefixAxis(rails, labels, prepared, source, width, height, x, true) >= 0) return null;

        int prior = left;
        boolean headBeforeFirstCut = false;
        var restored = new ArrayList<Integer>();
        restored.add(left);
        for (int i = 1; i < prefixCount; i++) {
            int cut = proposed.get(i);
            int axis = sourcePrefixAxis(rails, labels, prepared, source, width, height, cut, false);
            if (axis < 0 || axis - prior < gap * 3) return null;
            headBeforeFirstCut |= i == 1 && rails.stream().anyMatch(rail ->
                    rail.x > left + gap && rail.x < axis - gap
                    && printedPrefixHead(rail, labels, prepared, source, width, height));
            restored.add(axis);
            prior = axis;
        }
        if (!headBeforeFirstCut || current.get(1) - prior < gap * 3) return null;
        restored.addAll(current.subList(1, current.size()));
        return List.copyOf(restored);
    }

    private static List<Rail> rewindSourcePrefix(StaffRun staff, byte[] prepared, byte[] source,
            int width, int height, int start) {
        int stride = Math.max(9, Math.round(staff.gap));
        return rewindSourcePrefix(staff, prepared, source, width, height, start, staff.left + 2 * stride, false);
    }

    private static List<Rail> rewindSourcePrefix(StaffRun staff, byte[] prepared, byte[] source,
            int width, int height, int start, int seed, boolean stableGap) {
        int stride = Math.max(9, Math.round(staff.gap));
        var rails = new ArrayList<Rail>();
        float pace = staff.slope;
        for (int x = seed; x >= start - stride; x -= stride) {
            Rail previous = rails.isEmpty() ? null : rails.get(rails.size() - 1);
            if (previous != null && previous.x - x > 4 * stride) break;
            float forecast = previous == null ? sourcePrefixFloor(staff, x, width)
                    : previous.floor + (x - previous.x) * pace;
            float gap = previous == null || stableGap ? staff.gap : previous.gap;
            var candidate = sourcePrefixRail(staff, prepared, source, width, height, x, forecast, gap, pace);
            if (candidate == null) continue;
            if (previous != null) {
                float sample = (candidate.floor - previous.floor) / (x - previous.x);
                pace = (pace + Math.max(-.18f, Math.min(.18f, sample))) * .5f;
            }
            rails.add(candidate);
        }
        return rails;
    }

    private static Rail sourcePrefixRail(StaffRun staff, byte[] prepared, byte[] source,
            int width, int height, int x, float hint, float gap, float slope) {
        if (x < gap * 6 || x >= width - gap * 6) return null;
        var a = PrintedDirectionStaff.nearbyPrintedRules(source, width, height, x, hint, gap);
        var b = PrintedDirectionStaff.nearbyPrintedRules(prepared, width, height, x, hint, gap);
        float[] fit;
        if (a != null && b != null && Math.abs(a[0] - b[0]) <= gap * .24f
                && Math.abs(a[1] - b[1]) <= gap * .1f && Math.abs(a[0] - hint) <= gap * .9f)
            fit = new float[] {(a[0] + b[0]) * .5f, (a[1] + b[1]) * .5f};
        else fit = localContrastFit(source, prepared, width, height, x, hint, gap, slope);
        return fit != null && Math.abs(fit[0] - hint) <= gap * 1.15f
                && Math.abs(fit[1] - staff.gap) <= staff.gap * .17f ? new Rail(x, fit[0], fit[1]) : null;
    }

    private static int sourcePrefixAxis(List<Rail> rails, byte[] labels, byte[] prepared, byte[] source,
            int width, int height, int x, boolean protectOpticalRule) {
        Rail near = null;
        for (var rail : rails)
            if (near == null || Math.abs(rail.x - x) < Math.abs(near.x - x)) near = rail;
        if (near == null || Math.abs(near.x - x) > near.gap * 1.5f) return -1;
        int radius = Math.max(2, Math.round(near.gap * .45f));
        int top = Math.round(near.floor - 4 * near.gap), floor = Math.round(near.floor);
        int best = 0, column = -1;
        for (int u = x - radius; u <= x + radius; u++) {
            int score = orientedDividerAt(labels, prepared, source, width, height, u, top, floor, near.gap);
            if (protectOpticalRule && score == 0
                    && finitePrefixRule(prepared, source, width, height, u, top, floor, near.gap)) return u;
            if (score > best) {
                best = score;
                column = u;
            }
        }
        return column;
    }

    /** A bar already delimiting the selected region needs no segmentation vote to stay. */
    private static boolean finitePrefixRule(byte[] prepared, byte[] source, int width, int height,
            int x, int top, int bottom, float gap) {
        int lean = Math.max(2, Math.round(gap * .7f)), reach = Math.round(gap);
        if (top < reach || bottom + reach >= height || x < reach + lean || x + reach + lean >= width)
            return false;
        if (ClosedHeadBarlineGuard.attached(source, width, height, x, top, bottom, gap)) return false;
        for (int displacement = -lean; displacement <= lean; displacement++) {
            int from = x - displacement / 2, to = from + displacement;
            if (joinedStroke(prepared, source, width, from, to, top, bottom, gap, .90f)
                    && FiniteBarlineEvidence.axisEndsAt(source, width, height, from, top, -1, gap)
                    && FiniteBarlineEvidence.axisEndsAt(source, width, height, to, bottom, 1, gap)
                    && FiniteBarlineEvidence.axisEndsAt(prepared, width, height, from, top, -1, gap)
                    && FiniteBarlineEvidence.axisEndsAt(prepared, width, height, to, bottom, 1, gap)) return true;
        }
        return false;
    }

    private static boolean printedPrefixHead(Rail rail, byte[] labels, byte[] prepared, byte[] source,
            int width, int height) {
        int top = Math.max(0, Math.round(rail.floor - 5 * rail.gap));
        int bottom = Math.min(height - 1, Math.round(rail.floor + rail.gap));
        int left = Math.max(0, Math.round(rail.x - rail.gap * .6f));
        int right = Math.min(width - 1, Math.round(rail.x + rail.gap * .6f));
        int seen = 0;
        for (int y = top; y <= bottom; y++)
            for (int at = y * width + left; at <= y * width + right; at++)
                if (labels[at] == NOTEHEAD && (prepared[at] & 255) < 170 && (source[at] & 255) < 170
                        && ++seen >= rail.gap * 1.25f) return true;
        return false;
    }

    private static float sourcePrefixFloor(StaffRun staff, int x, int width) {
        return staff.track == null ? staff.bottom + staff.slope * (x - width * .5f) : staff.track.at(x)[0];
    }



    /** A page-wide preparation can mistake disconnected edge strokes for the end of several systems.
     * Re-read the source only when both rasters support the earlier closing rules and the alleged
     * extensions have neither playable heads nor connected staff rules.
     */
    static StaffSystems sourceForDetachedTails(StaffSystems preferred, byte[] labels, byte[] source,
            SelectedMeasureOrigins origins) {
        var prepared = preferred.gray();
        if (source == null || prepared == null || source == prepared || source.length != prepared.length
                || preferred.systems().size() < 3) return null;
        int width = preferred.width(), height = preferred.height();
        var suspect = new BitSet();
        for (int i = 0; i < preferred.systems().size(); i++) {
            var row = preferred.systems().get(i);
            if (detachedTail(row, labels, prepared, source, width, height)) suspect.set(i);
        }
        if (suspect.cardinality() < 2) return null;
        var alternateOrigins = origins == null ? null : new SelectedMeasureOrigins();
        var alternate = detectSystems(labels, source, width, height, alternateOrigins);
        if (preferred.systems().size() != alternate.systems().size()) return null;
        int removed = 0;
        for (int i = 0; i < preferred.systems().size(); i++) {
            var oldRow = preferred.systems().get(i);
            var newRow = alternate.systems().get(i);
            float gap = oldRow.gap;
            if (oldRow.members.size() != newRow.members.size()
                    || Math.abs(oldRow.top - newRow.top) > gap * .5f
                    || Math.abs(oldRow.bottom - newRow.bottom) > gap * .5f
                    || Math.abs(oldRow.boundaries.get(0) - newRow.boundaries.get(0)) > gap * .5f)
                return null;
            for (int staff = 0; staff < oldRow.members.size(); staff++) {
                var before = oldRow.members.get(staff);
                var after = newRow.members.get(staff);
                if (Math.abs(before.top - after.top) > gap * .5f
                        || Math.abs(before.bottom - after.bottom) > gap * .5f
                        || Math.abs(before.gap - after.gap) > gap * .15f) return null;
            }
            var before = oldRow.boundaries;
            var after = newRow.boundaries;
            int oldEnd = before.get(before.size() - 1), newEnd = after.get(after.size() - 1);
            float tolerance = gap * .75f;
            boolean trimmed = Math.abs(oldEnd - newEnd) > tolerance;
            if (trimmed) {
                if (!suspect.get(i) || Math.abs(newEnd - before.get(before.size() - 2)) > tolerance) return null;
                removed++;
            }
            for (int column : before.subList(1, before.size() - 1))
                if (after.stream().noneMatch(x -> Math.abs(x - column) <= tolerance)) return null;
            for (int column : after.subList(1, after.size() - 1)) {
                if (before.stream().anyMatch(x -> Math.abs(x - column) <= tolerance)) continue;
                if (!corroboratedSourceJoin(newRow, prepared, source, width, height, column)) return null;
            }
        }
        if (removed < 2) return null;
        if (origins != null) origins.adoptDetection(alternateOrigins);
        return alternate;
    }

    private static boolean corroboratedSourceJoin(SystemRun row, byte[] prepared, byte[] source,
            int width, int height, int x) {
        if (row.members.size() != 2) return false;
        var upper = row.firstStaff;
        var lower = row.lastStaff;
        float gap = row.gap;
        int upperOffset = Math.round(upper.slope * (x - width * .5f));
        int lowerOffset = Math.round(lower.slope * (x - width * .5f));
        int top = upper.top + upperOffset, bottom = lower.bottom + lowerOffset;
        int reach = Math.max(3, Math.round(gap * .32f));
        if (top <= gap || bottom + gap >= height || x < reach * 2 || x + reach * 2 >= width)
            return false;
        return faintConnectedAxis(source, width, height, x, top, upper.bottom + upperOffset,
                lower.top + lowerOffset, bottom, reach, gap)
                && verticalRuleAt(prepared, width, x, top, bottom, gap)
                && horizontalStaffBeside(prepared, width, height, x, upper.top, upper.gap, upper.slope, upper.track)
                && horizontalStaffBeside(prepared, width, height, x, lower.top, lower.gap, lower.slope, lower.track);
    }

    private static boolean detachedTail(SystemRun row, byte[] labels, byte[] gray, byte[] source,
            int width, int height) {
        var cuts = row.boundaries;
        int count = cuts.size();
        if (row.members.size() != 2 || count < 4 || row.gap < 8 || row.gap > 28) return false;
        int cut = cuts.get(count - 2), end = cuts.get(count - 1), prior = cuts.get(count - 3);
        float gap = row.gap;
        if (cut < gap * 3 || end >= width || end - cut < gap * 4.5f || end - cut > gap * 10
                || cut - prior < 2 * (end - cut)) return false;
        int tailStart = cut + Math.round(1.1f * gap), tailEnd = end - Math.round(.7f * gap);
        for (var staff : row.members) {
            int from = Math.max(0, staff.top - Math.round(staff.gap));
            int to = Math.min(height - 1, staff.bottom + Math.round(staff.gap));
            if (countLabel(labels, width, height, NOTEHEAD, tailStart, end, from, to) > 0
                    || countLabel(labels, width, height, CLEF_OR_KEY, tailStart, end, from, to) > 0) return false;
            int step = Math.max(2, Math.round(staff.gap * .4f));
            for (int x = tailStart; x <= tailEnd; x += step) {
                if (railCountAt(source, width, height, staff, x) >= 3
                        || railCountAt(gray, width, height, staff, x) >= 3) return false;
            }
        }
        int search = Math.round(.65f * gap);
        for (int x = cut - search; x <= cut + search; x++) {
            int top = Math.round(row.firstStaff.top + row.firstStaff.slope * (x - width * .5f));
            int bottom = Math.round(row.lastStaff.bottom + row.lastStaff.slope * (x - width * .5f));
            if (top < 0 || bottom >= height || top >= bottom
                    || !verticalRuleAt(source, width, x, top, bottom, gap)
                    || !verticalRuleAt(gray, width, x, top, bottom, gap)) continue;
            int before = x - Math.round(gap);
            boolean connected = true;
            for (var staff : row.members) {
                if (railCountAt(source, width, height, staff, before) < 4
                        || railCountAt(gray, width, height, staff, before) < 4) {
                    connected = false;
                    break;
                }
            }
            if (connected) return true;
        }
        return false;
    }

    /** The source must independently preserve every printed system and backed divider. */
    static boolean sourceGeometryBetter(
            byte[] labels, byte[] original, byte[] prepared, int width, int height) {
        int minimumOriginalSystems = 3;
        var normalized = detectSystems(labels, prepared, width, height, null).systems;
        if (normalized.size() == 2) return corroboratedStrip(labels, original, prepared, width, height, normalized);
        if (normalized.size() < minimumOriginalSystems) return false;
        var source = detectSystems(labels, original, width, height, null).systems;
        if (sourceRepairsSplitSystem(source, normalized, labels, original, prepared, width, height)) return true;
        if (normalized.size() <= minimumOriginalSystems || source.size() < minimumOriginalSystems
                || normalized.size() <= source.size()) return false;
        int falseDividers = 0, matchedSystems = 0;
        for (var washed : normalized) {
            var matching = source.stream().filter(candidate ->
                    candidate.members.size() == washed.members.size()
                    && Math.abs(candidate.top - washed.top) <= washed.gap
                    && Math.abs(candidate.bottom - washed.bottom) <= washed.gap).toList();
            if (matching.size() > 1) return false;
            if (matching.isEmpty()) {
                for (var staff : washed.members)
                    if (hasPrintedStaff(original, width, height, staff)) return false;
                continue;
            }
            matchedSystems++;
            var kept = matching.get(0);
            if (Math.abs(washed.firstStaff.left - kept.firstStaff.left) > washed.gap * 12
                    || Math.abs(washed.firstStaff.right - kept.firstStaff.right) > washed.gap * 8)
                return false;
            for (var member : kept.members)
                if (!hasPrintedStaff(original, width, height, member)) return false;
            for (int x : kept.boundaries.subList(1, kept.boundaries.size() - 1))
                if (washed.boundaries.stream().noneMatch(bar -> Math.abs(bar - x) <= washed.gap * .75f))
                    return false;
            for (int x : washed.boundaries.subList(1, washed.boundaries.size() - 1)) {
                if (kept.boundaries.stream().anyMatch(bar -> Math.abs(bar - x) <= washed.gap * .75f))
                    continue;
                for (var staff : kept.members)
                    if (hasSourceDivider(labels, original, width, height, x, staff))
                        return false;
                falseDividers++;
            }
        }
        // Two unsupported systems can corroborate a single invented divider.
        // Each discarded staff and divider has already failed the source ink checks.
        return matchedSystems == source.size() && falseDividers > 0
                && falseDividers + normalized.size() - source.size() >= 3;
    }

    /** Whitening can turn a textured inter-staff space into a second miniature staff. */
    /** Compare the physical rows independently of the candidate system partition. */
    static boolean sourceRepairsSplitSystem(List<SystemRun> source, List<SystemRun> prepared,
            byte[] labels, byte[] original, byte[] corrected, int width, int height) {
        if (source.size() < 2 || source.size() >= prepared.size()) return false;
        var groups = new java.util.IdentityHashMap<StaffRun,SystemRun>();
        var rows = new ArrayList<StaffRun>();
        for (var system : prepared) {
            for (var staff : system.members) {
                rows.add(staff);
                groups.put(staff, system);
            }
        }
        var used = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<StaffRun,Boolean>());
        var matchedSystems = new java.util.IdentityHashMap<SystemRun,SystemRun>();
        boolean joined = false;
        for (var system : source) {
            SystemRun previous = null;
            StaffRun upper = null;
            for (var staff : system.members) {
                var matches = rows.stream().filter(row -> correspondingPhysicalRow(staff, row)).toList();
                if (matches.size() != 1 || !used.add(matches.get(0))
                        || !hasPrintedStaff(original,width,height,staff)) return false;
                var counterpart = matches.get(0);
                var group = groups.get(counterpart);
                var prior = matchedSystems.putIfAbsent(group, system);
                if (prior != null && prior != system) return false;
                int first = system.boundaries.get(0);
                int last = system.boundaries.get(system.boundaries.size() - 1);
                float tolerance = staff.gap * 1.75f;
                if (counterpart.left < first - tolerance * 3
                        && !detachedEnsembleOpening(system,labels,corrected,original,width,height,first,counterpart.left))
                    return false;
                for (int index = 1; index + 1 < counterpart.boundaries.size(); index++) {
                    int x = counterpart.boundaries.get(index);
                    if (x <= first + tolerance || x >= last - tolerance) continue;
                    if (staff.boundaries.stream().noneMatch(y -> Math.abs(x-y) <= tolerance)
                            || system.boundaries.stream().noneMatch(y -> Math.abs(x-y) <= tolerance))
                        return false;
                }
                if (previous != null && previous != group) {
                    if (!registeredOpeningBridge(upper,staff,original,corrected,width,height,first)) return false;
                    joined = true;
                }
                previous = group;
                upper = staff;
            }
        }
        if (!joined) return false;
        for (var row : rows) {
            if (used.contains(row)) continue;
            if (hasPrintedStaff(original,width,height,row) || hasPrintedStaff(corrected,width,height,row))
                return false;
            boolean interiorAlias = false;
            for (var group : source) {
                for (int index = 1; index < group.members.size(); index++) {
                    var above = group.members.get(index-1);
                    var below = group.members.get(index);
                    if (row.top >= above.bottom && row.bottom <= below.top) {
                        int left = Math.max(row.left, group.boundaries.get(0)) + Math.round(row.gap * 4);
                        int right = Math.min(row.right, group.boundaries.get(group.boundaries.size() - 1))
                                - Math.round(row.gap * 2);
                        if (left >= right || independentInteriorRail(original, width, height, row, left, right)
                                || independentInteriorRail(corrected, width, height, row, left, right)) return false;
                        interiorAlias = true;
                        break;
                    }
                }
                if (interiorAlias) break;
            }
            if (!interiorAlias) return false;
        }
        return true;
    }

    private static boolean independentInteriorRail(byte[] raster, int width, int height,
            StaffRun row, int left, int right) {
        int stride = Math.max(1, Math.round(row.gap * .2f));
        int run = 0;
        for (int x = left; x <= right; x += stride) {
            int y = Math.round(row.top + 2 * row.gap + row.slope * (x - width * .5f));
            boolean rail = thinHorizontalInk(raster,width,height,x,y,Math.round(row.gap * .16f),row.gap);
            run = rail ? run + stride : 0;
            if (run >= row.gap * 6) return true;
        }
        return false;
    }

    private static boolean correspondingPhysicalRow(StaffRun a, StaffRun b) {
        float gap = Math.min(a.gap,b.gap);
        return Math.abs(a.top-b.top) <= gap * .65f && Math.abs(a.bottom-b.bottom) <= gap * .65f
                && Math.abs(a.gap-b.gap) <= gap * .2f && Math.abs(a.right-b.right) <= gap * 5;
    }

    private static boolean registeredOpeningBridge(StaffRun above, StaffRun below,
            byte[] original, byte[] corrected, int width, int height, int x) {
        float gap = Math.min(above.gap,below.gap);
        float offset = width * .5f;
        var a = above.track == null ? null : above.track.at(x);
        var b = below.track == null ? null : below.track.at(x);
        int start = Math.round(a == null ? above.bottom + above.slope * (x-offset) : a[0]);
        int end = Math.round(b == null ? below.top + below.slope * (x-offset) : b[0]-4*b[1]);
        int margin = Math.max(2, Math.round(gap * .25f));
        if (start < margin || end >= height-margin || end-start < gap || end-start > gap*17)
            return false;
        int reach = Math.round(gap * 1.65f);
        for (int from=x-reach; from<=x+reach; from++) {
            for (int to=x-reach; to<=x+reach; to++) {
                if (Math.abs(to-from) > gap * 1.8f) continue;
                if (joinedStroke(corrected,original,width,from,to,start+margin,end-margin,gap,.79f))
                    return true;
            }
        }
        return false;
    }



    private static boolean corroboratedStrip(byte[] labels, byte[] source, byte[] prepared,
            int width, int height, List<SystemRun> normalized) {
        if (width < 6L * height || normalized.size() != 2
                || normalized.get(0).members.size() != 1 || normalized.get(1).members.size() != 1)
            return false;
        var a = normalized.get(0).firstStaff;
        var b = normalized.get(1).firstStaff;
        var main = a.gap > b.gap ? a : b;
        var edge = main == a ? b : a;
        if (edge.gap >= main.gap * .7f || edge.track != null || main.gap < 10
                || main.right - main.left < width * .75f || edge.right - edge.left < width * .75f
                || !hasPrintedStaff(source, width, height, main)
                || !hasPrintedStaff(prepared, width, height, main)) return false;
        // Keep even a single continuous rule, including percussion or partially clipped rows.
        int[] rows = regularStaffFrame(edge).rows();
        for (byte[] ink : new byte[][] { source, prepared }) {
            var columns = StaffEndpointInk.rawStaffColumns(ink, width, height, rows, edge.gap, edge.slope);
            if (hasStripRule(columns, edge.left, edge.right, edge.gap)) return false;
        }
        var original = detectSystems(labels, source, width, height, null).systems;
        if (original.size() != 1 || original.get(0).members.size() != 1) return false;
        var kept = original.get(0).firstStaff;
        if (kept.top != main.top || kept.bottom != main.bottom
                || !kept.boundaries.containsAll(main.boundaries)
                || kept.boundaries.size() <= main.boundaries.size()) return false;
        // The ordinary single-row repair on the corrected plane must independently agree.
        var isolated = new ArrayList<>(List.of(main));
        repairIsolatedRow(isolated, labels, prepared, width, height, null);
        var compared = isolated.get(0).boundaries;
        if (compared.size() != kept.boundaries.size()) return false;
        for (int i = 0; i < compared.size(); i++)
            if (Math.abs(compared.get(i) - kept.boundaries.get(i)) > 1) return false;
        return true;
    }

    static boolean hasStripRule(int[] columns, int left, int right, float gap) {
        int support = 0, run = 0;
        for (int x = left; x <= right; x++) {
            if (columns[x] == 0) {
                run = 0;
                continue;
            }
            support++;
            if (++run >= 2 * gap || support >= (right - left + 1) * .15f) return true;
        }
        return false;
    }

    private static boolean hasSourceDivider(
            byte[] labels, byte[] gray, int width, int height, int x, StaffRun staff) {
        int[] rows = regularStaffFrame(staff).rows();
        float shift = staff.slope * (x - width * .5f);
        if (FiniteBarlineEvidence.provesFiniteBarline(labels, gray, width, height, x, rows, staff.gap, shift)) return true;
        // A dark illustration may leave no flank bright enough for the absolute rule test.
        int top = Math.round(rows[0] + shift), bottom = Math.round(rows[4] + shift);
        int margin = Math.round(staff.gap * 1.5f);
        return top >= margin && bottom + margin < height
                && verticalRuleAt(gray, width, x, top, bottom, staff.gap)
                && !headTouchesColumn(labels, gray, width, height, x,
                        top - margin, bottom + margin, rows, staff.gap, shift);
    }

    /** Paper correction can lighten image texture enough to admit unsupported edge rows. */
    private static void removeExteriorArtworkStaffs(
            List<StaffRun> staffs, byte[] labels, byte[] prepared, byte[] original, int width, int height) {
        if (staffs.size() < 4 || prepared == null) return;
        int first = Integer.MAX_VALUE, last = Integer.MIN_VALUE, printed = 0;
        for (var staff : staffs) {
            if (!hasPrintedStaff(original, width, height, staff)
                    || exteriorHeaderBand(staffs, staff, labels, width, height)) continue;
            first = Math.min(first, staff.top);
            last = Math.max(last, staff.bottom);
            printed++;
        }
        if (printed < 3) return;
        final int firstPrinted = first, lastPrinted = last;
        staffs.removeIf(staff -> {
            if (staff.bottom >= firstPrinted && staff.top <= lastPrinted) return false;
            PrintedStaffAdmission.Rules rules = (line, x) -> {
                if (staff.track != null) {
                    float[] at = staff.track.at(x);
                    return at[0] - (4 - line) * at[1];
                }
                return staff.top + line * staff.gap + staff.slope * (x - width * .5f);
            };
            var source = PrintedStaffAdmission.evidence(
                    original, width, height, staff.left, staff.right, staff.gap, rules);
            if (source.admitted()) return false;
            var corrected = PrintedStaffAdmission.railEvidence(
                    prepared, width, height, staff.left, staff.right, staff.gap, rules);
            return !corrected.printed();
        });
    }

    // Dark, textured margins can satisfy the sparse horizontal-ink probe. A dense band
    // of header labels across mid-page must still pass the existing physical checks.
    private static boolean exteriorHeaderBand(List<StaffRun> rows, StaffRun row,
            byte[] labels, int width, int height) {
        if (row.gap < 4 || row.top < 0 || row.bottom >= height || row.bottom <= row.top
                || width < 24 * row.gap) return false;
        if (row == rows.get(0)) {
            if (row.top > 4 * row.gap || rows.get(1).top - row.bottom < 12 * row.gap) return false;
        } else if (row == rows.get(rows.size() - 1)) {
            if (height - row.bottom > 4 * row.gap
                    || row.top - rows.get(rows.size() - 2).bottom < 12 * row.gap) return false;
        } else return false;
        int samples = 0, headers = 0, rules = 0;
        for (int y = row.top; y <= row.bottom; y += 2)
            for (int x = width / 4; x < width * 3 / 4; x += 3) {
                byte label = labels[y * width + x];
                samples++;
                if (label == CLEF_OR_KEY) headers++;
                if (label == STAFF) rules++;
            }
        return headers > .25f * samples && rules < .04f * samples;
    }

    private static boolean hasPrintedStaff(byte[] gray, int width, int height, StaffRun staff) {
        int supported = 0;
        for (int sample = 1; sample <= 5; sample++) {
            int x = staff.left + (staff.right - staff.left) * sample / 6;
            if (horizontalStaffBeside(gray, width, height, x, staff.top,
                    staff.gap, staff.slope, staff.track) && ++supported >= 2) return true;
        }
        return false;
    }

    private static int chordHeadSide(
            byte[] labels, byte[] gray, int width, int height, StaffRun staff, int x) {
        float gap = staff.gap;
        int first = Math.max(0, Math.round(staff.top - gap * 2.75f));
        int last = Math.min(height - 1, Math.round(staff.bottom + gap * 2.75f));
        int margin = Math.max(2, Math.round(gap * .13f));
        int reach = Math.round(gap * 1.75f);
        int left = 0, right = 0;
        for (int y = first; y <= last; y++)
            for (int col = Math.max(0, x - reach); col <= Math.min(width - 1, x + reach); col++) {
                int at = y * width + col;
                if (labels[at] != NOTEHEAD || (gray[at] & 255) >= 170) continue;
                if (col <= x - margin) left++;
                if (col >= x + margin) right++;
            }
        float minimum = gap * gap * 1.75f;
        if (left >= minimum && left >= right * 4f) return -1;
        if (right >= minimum && right >= left * 4f) return 1;
        return 0;
    }

    /** Extend an inset tilted opening only when the restored prefix owns a printed rest count. */
    private static void restoreSlopingOpening(List<StaffRun> staffs, byte[] labels, byte[] gray,
            int width, int height, SelectedMeasureOrigins origins) {
        var first = staffs.get(0);
        var next = staffs.get(1);
        float gap = first.gap;
        if (first.track != null || Math.abs(first.slope) < .025f || gap < 7
                || first.left - next.left < 15 * gap || first.top + gap * 8 > next.top
                || first.boundaries.size() < 3) return;
        int leftSample = first.left - Math.round(15 * gap);
        int rightSample = first.left + Math.round(8 * gap);
        var leftRules = PrintedDirectionStaff.printedRules(gray, width, height, leftSample,
                first.bottom + first.slope * (leftSample - width * .5f), gap);
        var rightRules = PrintedDirectionStaff.printedRules(gray, width, height, rightSample,
                first.bottom + first.slope * (rightSample - width * .5f), gap);
        if (leftRules == null || rightRules == null || Math.abs(leftRules[1] - rightRules[1]) > .08f * gap)
            return;
        float slope = (rightRules[0] - leftRules[0]) / (rightSample - leftSample);
        if (slope * first.slope <= 0 || Math.abs(slope - first.slope) < .006f
                || Math.abs(slope - first.slope) > .045f) return;
        float bottom = leftRules[0] + slope * (width * .5f - leftSample);
        int[] rows = new int[5];
        for (int i = 0; i < rows.length; i++) rows[i] = Math.round(bottom - (4 - i) * gap);
        int[] columns = StaffEndpointInk.rawStaffColumns(gray, width, height, rows, gap, slope);
        int leftLimit = Math.max(0, first.left - Math.round(36 * gap));
        int left = first.left, missed = 0;
        for (int x = first.left; x >= leftLimit; x--) {
            if (columns[x] >= 4) {
                left = x;
                missed = 0;
            } else if (++missed > 2 * gap) break;
        }
        if (first.left - left < 15 * gap) return;
        var boundaries = findBoundaries(labels, gray, width, height, rows, gap, left, first.right, slope);
        if (boundaries.size() != first.boundaries.size() + 1
                || !boundaries.subList(2, boundaries.size()).equals(
                        first.boundaries.subList(1, first.boundaries.size()))) return;
        int restEnd = boundaries.get(1);
        int restStart = left + Math.round(8 * gap);
        int inset = Math.round(gap * .55f);
        if (restEnd + 4 * gap >= first.left || restEnd - restStart < 7 * gap) return;
        var region = new MeasureRegion(restStart / (float) width, (restEnd - inset) / (float) width,
                (rows[0] + slope * (left - width * .5f) - gap * 2.1f) / height,
                (rows[4] + slope * (restEnd - width * .5f) + gap * 2.1f) / height);
        if (MultiMeasureRestDetector.detect(labels, gray, width, height, List.of(region), List.of()).isEmpty())
            return;
        var restored = new StaffRun(rows[0], rows[4], gap, left, first.right, boundaries, slope, null);
        if (origins != null) origins.born(restored, rows, gap, left, first.right, slope, null);
        staffs.set(0, restored);
    }

    /** Several reduced lanes can begin together over the same printed, left-margin bracket. */
    private static void recoverLeadingInsetStack(List<SystemRun> systems, byte[] gray, int width, int height) {
        for (int i = systems.size() - 1; i >= 2; i--) {
            var joined = systems.get(i);
            var middle = systems.get(i - 1);
            var upper = systems.get(i - 2);
            if (joined.members.size() != 2 || middle.members.size() != 1 || upper.members.size() != 1)
                continue;
            var principal = joined.lastStaff;
            var first = upper.firstStaff;
            var next = middle.firstStaff;
            var lower = joined.firstStaff;
            float gap = principal.gap;
            if (lower.gap > gap * .8f || Math.abs(first.gap - next.gap) > next.gap * .15f
                    || Math.abs(next.gap - lower.gap) > lower.gap * .15f
                    || next.top - first.bottom > gap * 12 || lower.top - next.bottom > gap * 12
                    || Math.abs(next.left - first.left) > gap * 1.6f
                    || Math.abs(next.right - first.right) > gap * 1.6f
                    || first.boundaries.size() != next.boundaries.size()) continue;
            boolean aligned = true;
            for (int boundary = 0; boundary < first.boundaries.size(); boundary++) {
                float tolerance = boundary == 0 || boundary == first.boundaries.size() - 1
                        ? gap * 1.6f : gap * .65f;
                if (Math.abs(first.boundaries.get(boundary) - next.boundaries.get(boundary)) > tolerance)
                    aligned = false;
            }
            if (!aligned) continue;
            boolean bracket = false;
            int radius = Math.round(gap * 1.7f);
            for (int x = Math.max(0, principal.left - radius);
                    x <= Math.min(width - 1, principal.left + radius) && !bracket; x++)
                bracket = staggeredCueBracket(gray, width, height, x, first, principal, gap)
                        && horizontalStaffBeside(gray, width, height, x,
                                principal.top, principal.gap, principal.slope, principal.track);
            if (!bracket) continue;
            var combined = new SystemRun(first);
            combined.members.add(next);
            combined.members.addAll(joined.members);
            combined.lastStaff = principal;
            combined.bottom = joined.bottom;
            combined.gap = joined.gap;
            combined.boundaries = joined.boundaries;
            systems.set(i - 2, combined);
            systems.remove(i);
            systems.remove(i - 1);
            i -= 2;
        }
    }

    /** A crop can remove a bracket, leaving only the accompaniment physically connected.
     * Demand cut rules and the same nonuniform bar grid on every surviving part. */
    private static void joinClippedEnsemble(List<SystemRun> systems, List<StaffRun> rows,
            byte[] labels, byte[] gray, int width, int height) {
        int count = rows.size();
        if (gray == null || count < 5 || count > 16 || systems.size() < count - 2
                || systems.size() >= count || width < 4) return;
        var tail = systems.get(systems.size() - 1);
        if (tail.members.size() + systems.size() != count + 1 || tail.members.size() < 2
                || tail.lastStaff != rows.get(count - 1)) return;
        var bass = tail.lastStaff;
        var columns = bass.boundaries;
        float gap = bass.gap;
        if (gap < 6 || columns.size() < 5 || columns.size() > 24 || bass.right < .82f * width) return;
        int narrow = width, wide = 0;
        for (int j = 2; j < columns.size(); j++) {
            int span = columns.get(j) - columns.get(j - 1);
            narrow = Math.min(narrow, span);
            wide = Math.max(wide, span);
        }
        if (narrow < gap * 4 || wide - narrow < 2 * gap) return;
        int center = count - 1;
        int missing = 0;
        for (int i = 0; i < count; i++) {
            var row = rows.get(i);
            if (Math.abs(row.gap - gap) > gap * .15f || row.left > 1.25f * gap
                    || Math.abs(row.right - bass.right) > gap * 2
                    || i > 0 && (row.top - rows.get(i - 1).bottom > gap * 10
                            || row.top - rows.get(i - 1).bottom < gap * 2)
                    || !sameInterior(row.boundaries, columns, gap, 1)) return;
            if (row.boundaries.size() < columns.size()) {
                if (++missing > 1) return;
            } else if (Math.abs(i - count / 2) < Math.abs(center - count / 2)) center = i;
            int rules = 0, classified = 0, lastRule = -height, lastLabel = -height;
            int bottom = Math.min(height - 1, row.bottom + (int) gap);
            for (int y = Math.max(0, row.top - (int) gap); y <= bottom; y++) {
                int dark = 0;
                boolean staff = false;
                for (int x = 0; x < 4; x++) {
                    if ((gray[y * width + x] & 255) < 165) dark++;
                    if (labels[y * width + x] == STAFF) staff = true;
                }
                if (dark < 3) continue;
                if (y - lastRule > .75f * row.gap) {
                    lastRule = y;
                    rules++;
                }
                if (staff && y - lastLabel > .75f * row.gap) {
                    lastLabel = y;
                    classified++;
                }
            }
            if (rules < 4 || classified < 2) return;
        }
        int links = 0;
        for (int j = 1; j + 1 < columns.size(); j++)
            if (spaceBridge(rows.get(count - 2), bass, gray, width, height, columns.get(j), .7f, .87f)) links++;
        if (links < 3) return;
        var joined = new SystemRun(rows.get(0));
        joined.members.addAll(rows.subList(1, count));
        joined.lastStaff = bass;
        joined.bottom = bass.bottom;
        joined.boundaries = rows.get(center).boundaries;
        systems.clear();
        systems.add(joined);
    }

    /** Unused outer rulings can surround an ensemble whose ink stops at each staff.
     * The binding and paper edge often outvote the last actual printed rule. */
    private static void joinRuledEnsemble(List<SystemRun> systems, List<StaffRun> staffs,
            byte[] labels, byte[] gray, int width, int height) {
        if (gray == null || staffs.size() < 7 || staffs.size() > 24 || systems.size() < 4) return;
        int start = 0, end = staffs.size();
        while (start < end && unusedRuling(staffs.get(start), labels, gray, width, height)) start++;
        while (start < end && unusedRuling(staffs.get(end - 1), labels, gray, width, height)) end--;
        if (start == 0 || end == staffs.size() || end - start < 5 || end - start > 16) return;
        var rows = staffs.subList(start, end);
        var first = rows.get(0);
        float gap = first.gap;
        if (gap < 6 || gap > 32) return;
        var lines = new ArrayList<List<Integer>>();
        int[] edges = new int[rows.size()];
        int previous = -1;
        for (int r = 0; r < rows.size(); r++) {
            var row = rows.get(r);
            if (row.boundaries.size() < 4 || row.boundaries.size() > 32 || row.right - row.left < .64f * width
                    || Math.abs(row.gap - gap) > .2f * gap || row.top < 0 || row.bottom >= height
                    || previous >= 0 && (row.top - previous < 1.5f * gap || row.top - previous > 11 * gap))
                return;
            edges[r] = row.left;
            previous = row.bottom;
            var poles = new ArrayList<Integer>();
            for (int x : row.boundaries) {
                if (x - row.left < 6 * gap || x < width * .12f || x > width * .95f) continue;
                int above = Math.round(row.top + row.slope * (x - width * .5f));
                int below = Math.round(row.bottom + row.slope * (x - width * .5f));
                if (above < 0 || below >= height) return;
                int reach = x == row.right ? Math.round(.85f * gap) : 0;
                int radius = Math.max(2, Math.round(.21f * gap));
                if (x - reach - radius < 0 || x + reach + radius >= width) continue;
                for (int j = 0; j <= 2 * reach; j++) {
                    int probe = x + (j % 2 == 0 ? j / 2 : -(j + 1) / 2);
                    int dark = 0;
                    for (int y = above; y <= below; y++) {
                        for (int dx = -radius; dx <= radius; dx++) {
                            if ((gray[y * width + probe + dx] & 255) >= 163) continue;
                            dark++;
                            break;
                        }
                    }
                    if (dark > .82f * (below - above + 1)) {
                        poles.add(probe);
                        break;
                    }
                }
            }
            lines.add(poles);
        }
        java.util.Arrays.sort(edges);
        int left = edges[edges.length / 2];
        int limit = edges[0] + (int) (4 * gap);
        if (edges[edges.length - 1] > limit) {
            // Keep the consensus opening fixed. Only a minority of rows may need proof.
            if (edges[edges.length - 1 - edges.length / 3] > limit) return;
            for (var row : rows) {
                if (row.left <= limit) continue;
                int[] printed = StaffEndpointInk.rawStaffColumns(gray, width, height,
                        regularStaffFrame(row).rows(), row.gap, row.slope, row.track);
                if (!ruledThroughInset(printed, limit, row.left)) return;
            }
        }
        var cuts = ruledColumns(lines, gap, left, width);
        if (cuts.isEmpty() || !linkedRows(rows, cuts, gray, width, gap)) return;
        var system = new SystemRun(first);
        system.members.addAll(rows.subList(1, rows.size()));
        system.lastStaff = rows.get(rows.size() - 1);
        system.bottom = system.lastStaff.bottom;
        system.boundaries = cuts;
        systems.clear();
        systems.add(system);
    }

    /** Verify the missing interval itself before accepting a late semantic start. */
    static boolean ruledThroughInset(int[] columns, int limit, int start) {
        if (limit < 0 || start <= limit || start >= columns.length || columns[limit] < 4)
            return false;
        int covered = 0, strong = 0;
        for (int x = limit; x <= start; x++) {
            if (columns[x] >= 3) covered++;
            if (columns[x] >= 4) strong++;
        }
        int count = start - limit + 1;
        return covered * 10 >= count * 9 && strong * 2 >= count;
    }

    // Even several evenly spaced scales can share aligned bar columns.
    // Require either a bracket spanning multiple rows or two connecting rules.
    private static boolean linkedRows(List<StaffRun> rows, List<Integer> cuts, byte[] ink, int w, float gap) {
        int chain = 0;
        for (int r = 1; r < rows.size(); r++) {
            var a = rows.get(r - 1);
            var b = rows.get(r);
            int top = a.bottom + 2, bottom = b.top - 2;
            if (bottom <= top) return false;
            int links = 0;
            for (int j = 0; j < cuts.size(); j++) {
                boolean attached = false;
                int center = j == 0 ? a.left : cuts.get(j);
                int range = Math.round(gap * (j == 0 ? 2.1f : 1.65f));
                for (int x = Math.max(3, center - range); x <= Math.min(w - 4, center + range); x++) {
                    int inked = 0;
                    for (int y = top; y < bottom; y++) {
                        for (int dx = -3; dx <= 3; dx++) {
                            if ((ink[y * w + x + dx] & 255) >= 165) continue;
                            inked++;
                            break;
                        }
                    }
                    if (inked >= .87f * (bottom - top)) {
                        attached = true;
                        break;
                    }
                }
                if (j == 0) {
                    chain = attached ? chain + 1 : 0;
                    if (chain >= 3) return true;
                } else if (attached && ++links >= 2) return true;
            }
        }
        return false;
    }

    private static boolean unusedRuling(StaffRun row, byte[] labels, byte[] gray, int w, int h) {
        if (row.boundaries.size() != 2 || row.right - row.left < w * .65f
                || row.top < 0 || row.bottom >= h || row.gap < 6) return false;
        int from = w / 8, to = w - from;
        int count = countLabel(labels, w, h, NOTEHEAD, from, to, row.top, row.bottom);
        if (count > row.gap * row.gap * .7f) return false;
        int thick = 0, depth = Math.round(row.gap * .54f);
        for (int x = from; x < to; x++) {
            int run = 0;
            for (int y = row.top; y <= row.bottom; y++) {
                if ((gray[y * w + x] & 255) < 152) run++;
                else run = 0;
                if (run >= depth && ++thick > row.gap * row.gap * 4) return false;
            }
        }
        return true;
    }

    static List<Integer> ruledColumns(List<List<Integer>> lines, float gap, int left, int width) {
        var seeds = new java.util.TreeSet<Integer>();
        for (var row : lines) seeds.addAll(row);
        var cuts = new ArrayList<Integer>();
        cuts.add(left);
        var hits = new int[lines.size()];
        for (int x : seeds) {
            if (x - cuts.get(cuts.size() - 1) < gap * 3) continue;
            int count = 0;
            for (var row : lines) {
                int best = -1;
                for (int v : row) {
                    if (Math.abs(v - x) <= gap * 1.65f && (best < 0 || Math.abs(v - x) < Math.abs(best - x))) best = v;
                }
                if (best >= 0) hits[count++] = best;
            }
            if (count * 5 < lines.size() * 3 || count < 5) continue;
            java.util.Arrays.sort(hits, 0, count);
            int center = hits[count / 2];
            if (center - cuts.get(cuts.size() - 1) < gap * 6) return List.of();
            cuts.add(center);
        }
        if (cuts.size() < 5 || cuts.get(cuts.size() - 1) < .82f * width
                || cuts.get(cuts.size() - 1) - left < .64f * width) return List.of();
        for (var row : lines) {
            int supported = 0;
            for (int j = 1; j < cuts.size(); j++) {
                for (int v : row) if (Math.abs(v - cuts.get(j)) <= 2.2f * gap) {
                    supported++;
                    break;
                }
            }
            if (supported * 2 < cuts.size() - 1) return List.of();
        }
        return cuts;
    }


    /** Repeated vocal rows with blank intervening staves above a barred accompaniment.
     * Read the accompaniment grid locally, then prove the same layout independently
     * from the upper parts of every system. Never transfer bar positions between systems. */
    private static void groupSpacedParts(List<SystemRun> systems, List<StaffRun> staffs,
            byte[] labels, byte[] gray, int width, int height) {
        if (gray == null || staffs.size() < 12 || staffs.size() > 40 || systems.size() < 4) return;
        var joined = new ArrayList<SystemRun>();
        int end = staffs.size(), size = 0;
        while (end >= 6) {
            var bass = staffs.get(end - 1);
            var upper = staffs.get(end - 2);
            var columns = bass.boundaries;
            float gap = bass.gap;
            if (gap < 6 || gap > 30 || columns.size() < 4 || columns.size() > 16
                    || bass.right - bass.left < .62f * width || !sameInterior(upper.boundaries, columns, gap, 1)) return;
            int through = 0;
            for (int j = 1; j + 1 < columns.size(); j++)
                if (spaceBridge(upper, bass, gray, width, height, columns.get(j), 1.1f, .83f)) through++;
            if (through < 2) return;
            int start = end - 2;
            while (start >= 2 && (size == 0 || end - start < size)) {
                var lead = staffs.get(start - 2);
                var blank = staffs.get(start - 1);
                if (blank.boundaries.size() != 2 || !sameInterior(lead.boundaries, columns, gap, 0)) break;
                if (!spaceBridge(lead, blank, gray, width, height, lead.left, 2.1f, .71f)
                        && !spaceBridge(blank, staffs.get(start), gray, width, height, blank.left, 2.1f, .71f))
                    return;
                start -= 2;
            }
            if (end - start < 6 || end - start > 12 || size > 0 && end - start != size) return;
            size = end - start;
            var rows = staffs.subList(start, end);
            int[] starts = new int[size];
            int[] ends = new int[size];
            for (int i = 0; i < size; i++) {
                var row = rows.get(i);
                if (Math.abs(row.gap - gap) > gap * .2f || Math.abs(row.left - bass.left) > gap * 4
                        || Math.abs(row.right - bass.right) > gap * 5 || row.top < 0 || row.bottom >= height) return;
                if (i > 0) {
                    int space = row.top - rows.get(i - 1).bottom;
                    if (space < gap * 2 || space > gap * 9) return;
                }
                int heads = countLabel(labels, width, height, NOTEHEAD, row.left, row.right, row.top, row.bottom);
                if ((i % 2 == 0 || i == size - 1) && heads < 1.2f * gap * gap) return;
                starts[i] = row.left;
                ends[i] = row.right;
            }
            Arrays.sort(starts);
            Arrays.sort(ends);
            var bars = new ArrayList<Integer>();
            bars.add(starts[size / 2]);
            for (int i = 1; i + 1 < columns.size(); i++) {
                int[] local = new int[size / 2];
                local[0] = columns.get(i);
                for (int j = 1; j < local.length; j++) local[j] = rows.get(2 * (j - 1)).boundaries.get(i);
                Arrays.sort(local);
                int x = local[local.length / 2];
                if (x - bars.get(i - 1) < 8 * gap) return;
                bars.add(x);
            }
            if (ends[size / 2] - bars.get(bars.size() - 1) < 8 * gap) return;
            bars.add(ends[size / 2]);
            var system = new SystemRun(rows.get(0));
            system.members.addAll(rows.subList(1, size));
            system.lastStaff = bass;
            system.bottom = bass.bottom;
            system.boundaries = bars;
            joined.add(0, system);
            end = start;
            if (end > 0 && staffs.get(end - 1).boundaries.size() == 2) {
                if (!unusedRuling(staffs.get(end - 1), labels, gray, width, height)) return;
                end--;
            }
        }
        if (end != 0 || joined.size() < 2) return;
        systems.clear();
        systems.addAll(joined);
    }

    /**
     * A single left rule can span several widely separated instrumental parts even when
     * interior rules only connect pairs. Require the same physical stroke through every
     * gutter and independent agreement on the bar grid before joining the parts.
     */
    static void joinBracketedParts(List<SystemRun> systems, byte[] gray, byte[] source,
            int width, int height) {
        if (systems.size() < 2 || gray == null || source == null
                || gray.length != (long) width * height || source.length != gray.length) return;
        for (int i = 0; i + 1 < systems.size(); i++) {
            var upper = systems.get(i);
            var lower = systems.get(i + 1);
            var a = upper.lastStaff;
            var b = lower.firstStaff;
            float gap = Math.max(a.gap, b.gap);
            int space = b.top - a.bottom;
            int size = upper.members.size() + lower.members.size();
            if (size < 3 || size > 24 || gap < 5 || space < gap * 10 || space > gap * 24
                    || a.top < 0 || lower.bottom >= height || upper.top < 0
                    || !sharedPartGrid(upper, lower, width, gap)) continue;
            int left = Math.max(1, Math.min(a.left, b.left) - Math.round(3 * gap));
            int right = Math.min(width - 2, Math.min(a.left, b.left) + Math.round(gap));
            for (int x = left; x <= right; x++) {
                if (!linksParts(gray, width, x, upper, lower, gap)
                        || source != gray && !linksParts(source, width, x, upper, lower, gap)) continue;
                upper.members.addAll(lower.members);
                upper.lastStaff = lower.lastStaff;
                upper.bottom = lower.bottom;
                systems.remove(i + 1);
                i--;
                break;
            }
        }
    }

    private static boolean sharedPartGrid(SystemRun upper, SystemRun lower, int width, float gap) {
        var first = upper.firstStaff;
        var grid = upper.boundaries;
        if (grid.size() < 5 || grid.size() > 48 || first.right - first.left < .6f * width) return false;
        for (var group : List.of(upper, lower)) {
            for (var row : group.members) {
                if (Math.abs(row.gap - gap) > .12f * gap || Math.abs(row.left - first.left) > 3 * gap
                        || Math.abs(row.right - first.right) > 3.5f * gap) return false;
                // A key or time signature may contribute a header cut on just one staff.
                int end = row.boundaries.size() - 2;
                int matches = 0;
                for (int j = grid.size() - 2; j > 0; j--) {
                    int cut = grid.get(j);
                    if (cut - first.left < gap * 10) break;
                    if (end < 1 || Math.abs(cut - row.boundaries.get(end--)) > gap * .8f) return false;
                    matches++;
                }
                if (matches < 3 || end > 0 && row.boundaries.get(end) - row.left >= gap * 10) return false;
            }
        }
        return true;
    }

    private static boolean linksParts(byte[] gray, int width, int x,
            SystemRun upper, SystemRun lower, float gap) {
        if ((gray[(upper.bottom + lower.top) / 2 * width + x] & 255) >= 165) return false;
        StaffRun prior = null;
        for (var group : List.of(upper, lower)) {
            for (var row : group.members) {
                if (Math.abs(x - row.left) > 3 * gap) return false;
                if (prior != null) {
                    int start = prior.bottom + 2, end = row.top - 2;
                    if (end - start < gap || end - start > gap * 24
                            || !verticalRuleAt(gray, width, x, start, end, gap)) return false;
                    int missing = 0;
                    for (int y = start; y <= end; y++) {
                        if ((gray[y * width + x] & 255) >= 165 && ++missing > gap * .3f) return false;
                    }
                }
                prior = row;
            }
        }
        return true;
    }

    /** Two established parts-over-piano systems can identify a detached lead on the same grid. */
    private static void recoverRepeatedThreeStaffRows(List<SystemRun> systems, byte[] gray, byte[] source,
            int width, int height) {
        if (gray == null || source == null || source.length != gray.length) return;
        for (int i = 2; i + 1 < systems.size(); i++) {
            var lead = systems.get(i);
            var accompaniment = systems.get(i + 1);
            var prior = systems.get(i - 1);
            var earlier = systems.get(i - 2);
            if (lead.members.size() != 1 || accompaniment.members.size() != 2
                    || prior.members.size() != 3 || earlier.members.size() != 3) continue;
            var top = lead.firstStaff;
            var middle = accompaniment.firstStaff;
            var bottom = accompaniment.lastStaff;
            float gap = middle.gap;
            if (gap < 6 || gap > 30
                    || !sameOrderedPrintedGrid(top, middle, gap, width)
                    || !sameOrderedPrintedGrid(top, bottom, gap, width)
                    || !fitsRepeatedThreeStaffSpacing(prior, top, middle, bottom, gap)
                    || !fitsRepeatedThreeStaffSpacing(earlier, top, middle, bottom, gap)
                    || !connectedByVerticalRule(gray, width, height, new SystemRun(middle), bottom,
                            gap, false, null, source)) continue;
            var grid = new ArrayList<Integer>();
            grid.add(Math.min(top.left, Math.min(middle.left, bottom.left)));
            for (int cut = 1; cut + 1 < top.boundaries.size(); cut++)
                grid.add(Math.round((top.boundaries.get(cut) + middle.boundaries.get(cut)
                        + bottom.boundaries.get(cut)) / 3f));
            grid.add(Math.max(top.right, Math.max(middle.right, bottom.right)));
            lead.members.addAll(accompaniment.members);
            lead.lastStaff = bottom;
            lead.bottom = bottom.bottom;
            lead.gap = (top.gap + middle.gap + bottom.gap) / 3;
            lead.boundaries = List.copyOf(grid);
            systems.remove(i + 1);
        }
    }

    private static boolean sameOrderedPrintedGrid(StaffRun a, StaffRun b, float gap, int width) {
        return a.boundaries.size() >= 5
                && Math.abs(a.gap - b.gap) <= gap * .15f && Math.abs(a.left - b.left) <= gap * 5
                && Math.min(a.right, b.right) - Math.max(a.left, b.left) >= width * .60f
                && sameInteriorAndClosingColumns(a.boundaries, b.boundaries, gap);
    }

    // A competing grid cannot decide whether a member's start is only a rail extent.
    private static boolean sameInteriorAndClosingColumns(List<Integer> first, List<Integer> second, float gap) {
        int count = first.size();
        if (count < 4 || count != second.size()
                || Math.abs(first.get(count - 1) - second.get(count - 1)) > gap * 1.25f) return false;
        for (int i = 1; i + 1 < count; i++)
            if (Math.abs(first.get(i) - second.get(i)) > gap * .9f) return false;
        return true;
    }

    private static boolean fitsRepeatedThreeStaffSpacing(SystemRun system, StaffRun top,
            StaffRun middle, StaffRun bottom, float gap) {
        StaffRun a = system.members.get(0), b = system.members.get(1), c = system.members.get(2);
        float leadSpace = (middle.top - top.bottom) / gap;
        float pairSpace = (bottom.top - middle.bottom) / gap;
        float oldLead = (b.top - a.bottom) / b.gap;
        float oldPair = (c.top - b.bottom) / b.gap;
        return Math.abs(b.gap - gap) <= gap * .15f
                && leadSpace >= 2 && pairSpace >= 2
                && Math.abs(oldLead - leadSpace) <= 1
                && Math.abs(oldPair - pairSpace) <= 1
                && leadSpace - pairSpace >= 1 && oldLead - oldPair >= 1;
    }

    static boolean sameInterior(List<Integer> row, List<Integer> bass, float gap, int missing) {
        if (row.size() < 3 || row.size() > bass.size() || row.size() + missing < bass.size()) return false;
        int j = 1;
        for (int i = 1; i + 1 < bass.size() && j + 1 < row.size(); i++) {
            if (Math.abs(row.get(j) - bass.get(i)) <= Math.round(2.2f * gap)) j++;
        }
        return j == row.size() - 1;
    }

    private static boolean spaceBridge(StaffRun a, StaffRun b, byte[] gray, int w, int h,
            int center, float radius, float fraction) {
        int top = a.bottom + 2, bottom = b.top - 2;
        if (top < 0 || bottom >= h || bottom - top < a.gap || bottom - top > a.gap * 10) return false;
        int reach = Math.round(radius * a.gap);
        for (int x = Math.max(3, center - reach); x <= Math.min(w - 4, center + reach); x++) {
            int count = 0;
            for (int y = top; y < bottom; y++) {
                for (int dx = -3; dx <= 3; dx++) {
                    if ((gray[y * w + x + dx] & 255) < 165) {
                        count++;
                        break;
                    }
                }
            }
            if (count >= (bottom - top) * fraction) return true;
        }
        return false;
    }



    /** A long connected line can touch a note at one end. Repair only within a page
     * of paired systems, when both halves agree with the two neighbouring bars. */
    private static void connectedPairDividers(List<SystemRun> systems, byte[] labels,
            byte[] gray, byte[] original, int w, int h) {
        if (gray == null || original == null || gray == original || original.length != gray.length
                || systems.size() < 3 || systems.size() > 16
                || systems.stream().anyMatch(s -> s.members.size() != 2)) return;
        for (var system : systems) {
            var bounds = system.boundaries;
            float g = system.gap;
            if (bounds.size() < 6 || bounds.size() > 26 || g < 8 || g > 32
                    || system.top < g + 2 || system.bottom + g + 2 >= h
                    || system.bottom - system.top > 19 * g
                    || Math.abs(system.firstStaff.slope) > .008f || Math.abs(system.lastStaff.slope) > .008f)
                continue;
            int top = system.top, bottom = system.bottom;
            int from = system.firstStaff.bottom + 2, to = system.lastStaff.top - 2;
            if (to - from < 2.5f * g) continue;
            var cuts = new ArrayList<>(bounds);
            for (int i = bounds.size() - 2; i >= 2; i--) {
                int left = bounds.get(i - 1), right = bounds.get(i);
                int before = left - bounds.get(i - 2), after = bounds.get(i + 1) - right;
                if (left < 0 || right >= w || right - left < 19 * g || right - left > 44 * g
                        || Math.abs(before - after) > .42f * Math.max(before, after)) continue;
                int half = (right - left) / 2;
                if (Math.abs(half - before) > .4f * half || Math.abs(half - after) > .4f * half) continue;
                int line = solidAxis(labels, gray, original, w, left + half, half / 4, top, bottom, from, to);
                if (line > 0) cuts.add(i, line);
            }
            int last = cuts.size() - 1;
            int closing = cuts.get(last - 1), end = cuts.get(last);
            if (closing >= g && end < w && end - closing >= 4.5f * g && end - closing <= 10 * g
                    && closing - cuts.get(last - 2) > 1.6f * (end - closing)
                    && ruledTail(labels, gray, original, w, closing, end, top, bottom, from, to, g)) cuts.remove(last);
            if (!cuts.equals(bounds)) system.boundaries = cuts;
        }
    }

    static int solidAxis(byte[] labels, byte[] gray, byte[] original, int w, int middle, int radius,
            int top, int bottom, int from, int to) {
        int start = -1, last = -1;
        int depth = bottom - top;
        for (int x = middle - radius; x <= middle + radius; x++) {
            if (labels[((from + to) / 2) * w + x] != STEM_OR_REST) continue;
            int corrected = 0, raw = 0, ink = 0, join = 0;
            for (int y = top; y < bottom; y++) {
                int at = y * w + x;
                if ((gray[at] & 255) < 166) corrected++;
                if ((original[at] & 255) < 166) raw++;
                if (labels[at] == STEM_OR_REST) ink++;
                if (y >= from && y < to && labels[at] == STEM_OR_REST) join++;
            }
            if (corrected < depth * .98f || raw < depth * .98f || ink < depth * .68f
                    || join < (to - from) * .9f) continue;
            if (start < 0) start = x;
            if (last >= 0 && x - last > 1) return -1;
            last = x;
        }
        return last > start && last - start < depth * .04f ? (start + last) / 2 : -1;
    }

    /** A short stretch of unused paper beyond a multi-stroke closing rule
     * cannot extend the system when all five staff lines continue alone. */
    static boolean ruledTail(byte[] labels, byte[] gray, byte[] raw, int w,
            int border, int end, int top, int bottom, int from, int to, float g) {
        int runs = 0, stop = -1;
        boolean inside = false;
        for (int x = border - Math.round(.4f * g); x <= border + 1.8f * g; x++) {
            int dark = 0, source = 0;
            for (int y = from; y < to; y++) {
                if ((gray[y * w + x] & 255) < 166) dark++;
                if ((raw[y * w + x] & 255) < 166) source++;
            }
            if (dark > .72f * (to - from) && source > .72f * (to - from)) {
                if (!inside) {
                    if (runs > 0 && x - stop < .2f * g) return false;
                    runs++;
                }
                inside = true;
                stop = x;
            } else inside = false;
        }
        if (runs < 3 || stop < border + .8f * g) return false;
        int begin = stop + Math.round(.7f * g);
        if (end - begin < 2.5f * g) return false;
        int rails = 0, last = -1;
        for (int y = top - Math.round(g); y <= bottom + g; y++) {
            int dark = 0;
            for (int x = begin; x < end; x++) if ((gray[y * w + x] & 255) < 152) dark++;
            if (dark > .55f * (end - begin)) {
                if (last < 0 || y - last > g * .5f) rails++;
                last = y;
            } else if (dark > .46f * g) {
                int near = 0;
                for (int x = begin; x < end; x++)
                    if ((gray[(y - 1) * w + x] & 255) < 152 || (gray[(y + 1) * w + x] & 255) < 152) near++;
                if (near <= .55f * (end - begin)) return false;
            }
        }
        if (rails != 10) return false;
        int inGap = 0;
        for (int x = stop + Math.round(.7f * g); x < end; x++) {
            for (int y = top - Math.round(g); y <= bottom + g; y++) {
                int index = y * w + x;
                if (labels[index] == NOTEHEAD || labels[index] == STEM_OR_REST || labels[index] == CLEF_OR_KEY)
                    return false;
                if (y >= from && y < to && (gray[index] & 255) < 160 && ++inGap > .24f * g * g) return false;
            }
        }
        return true;
    }


    /** An inset ossia shares the principal staff's time and does not start a system of its own. */
    private static boolean isUpperOssia(
            SystemRun candidate, SystemRun principal, byte[] labels, int width, int height) {
        if (candidate.members.size() != 1 || principal.members.size() != 1) return false;
        var above = candidate.firstStaff;
        var below = principal.firstStaff;
        float gap = below.gap;
        int span = below.right - below.left, inset = above.left - below.left;
        int distance = below.top - above.bottom;
        if (gap < 7 || above.gap < gap * .50f || above.gap > gap * .84f
                || span < width * .65f || inset < span * .42f
                || above.right - above.left > span * .55f
                || distance < gap * 4 || distance > gap * 12
                || Math.abs(above.slope - below.slope) > .025f) return false;
        var smallBars = candidate.boundaries;
        var fullBars = principal.boundaries;
        int first = fullBars.size() - smallBars.size();
        if (smallBars.size() < 3 || first < 2) return false;
        for (int i = 0; i < smallBars.size(); i++)
            if (Math.abs(smallBars.get(i) - fullBars.get(first + i)) > gap) return false;
        int clefInk = countLabel(labels, width, height, CLEF_OR_KEY,
                Math.round(above.left - above.gap), Math.round(above.left + 3 * above.gap),
                Math.round(above.top - above.gap), Math.round(above.bottom + above.gap));
        return clefInk < above.gap * .45f;
    }

    /** A short semantic staff in an otherwise blank margin cannot start a new system. */
    static boolean blankStaffFragment(byte[] gray, byte[] raw, int width, int height,
            int left, int right, int top, int bottom) {
        if (left < 0 || top < 0 || right >= width || bottom >= height || right <= left || bottom <= top)
            return false;
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++) {
                int index = y * width + x;
                if ((gray[index] & 255) < 210 || (raw[index] & 255) < 210) return false;
            }
        return true;
    }

    // A frame seam can seed a short pocket and leave the loose row extent reaching
    // across the score. The paper edge cannot vouch for rails inside that extent.
    static boolean unsupportedAsymmetricEdgeStaff(
            byte[] prepared, byte[] source, int width, int height, StaffRun staff) {
        int span = staff.right - staff.left;
        if (source == null || source == prepared || source.length != prepared.length
                || staff.track != null || span < width * .55f || staff.boundaries.size() != 3) return false;
        int cut = staff.boundaries.get(1);
        boolean leftPocket = staff.left <= width * .04f && cut - staff.left <= staff.gap * 6;
        boolean rightPocket = staff.right >= width * .96f && staff.right - cut <= staff.gap * 6;
        if (!leftPocket && !rightPocket) return false;
        int stride = Math.max(3, Math.round(staff.gap));
        int samples = 0, supported = 0;
        for (int x = staff.left + span / 8; x < staff.right - span / 8; x += stride) {
            if (railCountAt(prepared, width, height, staff, x) >= 3
                    || railCountAt(source, width, height, staff, x) >= 3) supported++;
            samples++;
        }
        if (samples < 12 || supported >= samples * .08f) return false;
        // A truly short written staff may occupy the edge pocket itself.
        int from = leftPocket ? staff.left : cut;
        int to = leftPocket ? cut : staff.right;
        PrintedStaffAdmission.Rules rules =
                (line, x) -> staff.top + line * staff.gap + staff.slope * (x - width * .5f);
        return !PrintedStaffAdmission.railEvidence(source, width, height, from, to, staff.gap, rules).printed()
                && !PrintedStaffAdmission.railEvidence(prepared, width, height, from, to, staff.gap, rules).printed();
    }

    /** Edge-to-edge regions need repeated physical rails to qualify as a system. */
    private static boolean unsupportedFullWidthStaff(
            byte[] gray, int width, int height, StaffRun staff) {
        int boundaries = staff.boundaries.size();
        if (staff.left > width * .04f || staff.right < width * .96f
                || boundaries < 2 || boundaries > 3) return false;
        if (boundaries == 3) {
            // A frame seam can split an otherwise full-width texture run near its edge.
            int divider = staff.boundaries.get(1);
            int edgeDistance = Math.min(divider - staff.left, staff.right - divider);
            if (edgeDistance > (staff.right - staff.left) / 8) return false;
        }
        float gap = staff.gap;
        int stride = Math.max(2, Math.round(gap * .8f));
        int radius = Math.max(1, Math.round(gap * .22f));
        int limit = width * 7 / 8, samples = 0, supported = 0;
        for (int x = width / 8; x < limit; x += stride) {
            float[] local = staff.track == null ? null : staff.track.at(x);
            float bottom = local == null ? staff.bottom + staff.slope * (x - width * .5f) : local[0];
            float localGap = local == null ? gap : local[1];
            int rules = 0;
            for (int i = 0; i < 5; i++) {
                int y = Math.round(bottom - i * localGap);
                if (thinHorizontalInk(gray, width, height, x, y, radius, localGap)) rules++;
            }
            samples++;
            if (rules >= 3) supported++;
        }
        return samples >= 12 && supported < samples * .08f;
    }

    record StaffSystems(List<SystemRun> systems, byte[] gray, int width, int height) {
        // Preserve the selected pitch rows when blank margins defeat the page-wide pitch threshold.
        CompactStaffRailRecovery.Pair isolatedPair(byte[] labels, byte[] source, List<MeasureRegion> bars) {
            if (systems.size() != 1 || bars.size() < 3) return null;
            var system = systems.get(0);
            var upper = system.firstStaff;
            var lower = system.lastStaff;
            if (system.members.size() != 2 || upper.slope != 0 || lower.slope != 0
                    || upper.right - upper.left > width / 2
                    || upper.right - upper.left >= width / 4 && coarseSpacing(width, system.members)) return null;
            return isolatedPrintedPair(labels, source, width, height, upper, lower, bars);
        }

        // A camera strip must contain exactly two originally short rows. A small residual
        // slant is safe only when the same flat rail and spanning-bar checks still succeed.
        boolean joinedCrop(byte[] labels, int sourceWidth) {
            if (systems.size() != 1 || systems.get(0).members.size() != 2) return false;
            var system = systems.get(0);
            for (var row : system.members) {
                int span = row.right - row.left;
                if (span >= sourceWidth / 4 || Math.abs(row.slope) * span > row.gap * .25f) return false;
            }
            return isolatedPrintedPair(labels, gray, width, height, system.firstStaff, system.lastStaff,
                    measures(labels, null), true) != null;
        }

        boolean canRecoverCompactPair() {
            return systems.size() <= 2 && systems.stream().allMatch(s -> s.members.size() == 1);
        }

        boolean ownsCompactPair(CompactStaffRailRecovery.Pair evidence) {
            if (systems.size() != 1) return false;
            var system = systems.get(0);
            return system.members.size() == 2 && system.boundaries.size() >= 3
                    && compactMember(system.members.get(0), evidence.upper())
                    && compactMember(system.members.get(1), evidence.lower())
                    && system.boundaries.subList(1, system.boundaries.size() - 1).stream().allMatch(
                            boundary -> evidence.connectors().stream().anyMatch(
                                    axis -> Math.abs(axis - boundary) <= system.gap * 1.5f));
        }

        private static boolean compactMember(StaffRun staff, CompactStaffRailRecovery.Frame frame) {
            return Math.abs(staff.top - frame.top()) <= frame.gap() * .4f
                    && Math.abs(staff.bottom - frame.bottom()) <= frame.gap() * .4f;
        }
        List<SelectedMeasureOrigins.PhysicalMember> sourceTracks(byte[] labels, byte[] source) {
            if (source == null || source.length != (long) width * height || systems.size() < 2) return List.of();
            // The ordinary flat-page path does not refit or rescan staff ink.
            int trackCount = 0, tilted = 0;
            for (var system : systems) for (var row : system.members) {
                if (row.track == null || row.right - row.left < width * .55f) continue;
                trackCount++;
                int margin = (row.right - row.left) / 8;
                float start = row.track.at(row.left + margin)[0];
                float end = row.track.at(row.right - margin)[0];
                if (Math.abs(end - start) > row.gap * 2) tilted++;
            }
            if (trackCount < 4 || trackCount > 24 || tilted < 3) return List.of();
            var result = new ArrayList<SelectedMeasureOrigins.PhysicalMember>();
            int shifted = 0;
            for (var system : systems) for (var row : system.members) {
                if (row.track == null || row.right - row.left < .55f * width) continue;
                var remeasured = RegionalStaffSeeds.track(labels, source, width, height,
                        new RegionalStaffSeeds.Seed(row.top, row.bottom, row.gap, row.slope));
                int continuedRight = Math.max(row.right, Math.min(system.boundaries.get(system.boundaries.size() - 1),
                        Math.min(width - 3, row.right + Math.round(row.gap * 9))));
                var localRefit = remeasured == null ? refitSourceTrack(row, labels, source, width, height, continuedRight) : null;
                var selected = remeasured != null ? remeasured : localRefit != null ? localRefit : row.track;
                var rules = (PrintedStaffAdmission.Rules) (line, x) -> {
                    var local = selected.at(x);
                    return local[0] - (4 - line) * local[1];
                };
                var evidence = PrintedStaffAdmission.railEvidence(source, width, height,
                        row.left, row.right, row.gap, rules);
                if (evidence.alignedColumns() < evidence.columns() * .24f
                        || evidence.longestRun() < row.gap * 3) continue;
                int[] rails = new int[5];
                for (int line = 0; line < rails.length; line++) rails[line] = Math.round(row.top + line * row.gap);
                result.add(new SelectedMeasureOrigins.PhysicalMember(row, rails, row.gap,
                        row.left, localRefit == null ? row.right : continuedRight, row.slope, selected));
                int margin = (row.right - row.left) / 8;
                if (Math.abs(rules.y(4, row.right - margin) - rules.y(4, row.left + margin)) > row.gap * 2)
                    shifted++;
            }
            return shifted >= 3 && result.size() >= 4 ? List.copyOf(result) : List.of();
        }

        private static StaffPitchTrack refitSourceTrack(StaffRun row, byte[] labels, byte[] source,
                int width, int height, int continuedRight) {
            var points = new ArrayList<float[]>();
            int step = Math.max(32, Math.round(row.gap * 5));
            for (int x = row.left + step / 2; x < row.right; x += step) {
                var estimate = row.track.at(x);
                float[] found = null;
                float smallest = Float.POSITIVE_INFINITY;
                for (float factor : new float[] {1, 1.12f, .9f}) {
                    float gap = estimate[1] * factor;
                    for (float slope : new float[] {row.slope, row.slope - .045f, row.slope + .045f}) {
                        var fit = StaffPitchTrack.localRulesWithSlope(labels, source, width, height, x,
                                -200, -199, estimate[0], gap, slope, false, true, 230);
                        if (fit == null) continue;
                        float distance = Math.abs(fit[0] - estimate[0]);
                        if (distance > estimate[1] * 1.3f || distance >= smallest) continue;
                        smallest = distance;
                        found = fit;
                    }
                }
                if (found != null) points.add(new float[] {x, found[0], found[1]});
            }
            if (points.size() < 4) return null;
            var contiguous = new ArrayList<float[]>();
            for (var point : points) {
                if (!contiguous.isEmpty() && point[0] - contiguous.get(contiguous.size() - 1)[0] > step * 4) {
                    if (contiguous.size() >= 4) break;
                    contiguous.clear();
                }
                contiguous.add(point);
            }
            if (contiguous.size() < 4) return null;
            points = contiguous;
            var first = points.get(0);
            var last = points.get(points.size() - 1);
            int misses = 0;
            for (int x = Math.round(last[0]) + step; x < row.right; x += step) {
                var previous = points.get(points.size() - 2);
                last = points.get(points.size() - 1);
                float priorSlope = (last[1] - previous[1]) / (last[0] - previous[0]);
                float center = last[1] + priorSlope * (x - last[0]);
                float[] best = null;
                float closest = Float.POSITIVE_INFINITY;
                for (float slope : new float[] {priorSlope, priorSlope - .055f, priorSlope + .055f, priorSlope - .095f, 0f})
                    for (float factor : new float[] {1, 1.1f, .9f}) {
                        float gap = last[2] * factor;
                        var fit = StaffPitchTrack.localRulesWithSlope(labels, source, width, height, x,
                                -200, -199, center, gap, slope, false, true, 238);
                        if (fit == null || Math.abs(fit[0] - center) > last[2] * .88f) continue;
                        float distance = Math.abs(fit[0] - center) + Math.abs(fit[1] - last[2]) * 2;
                        if (distance >= closest) continue;
                        closest = distance;
                        best = fit;
                    }
                if (best != null) {
                    points.add(new float[] {x, best[0], best[1]});
                    misses = 0;
                } else if (++misses >= 7) break;
            }
            if (points.get(points.size() - 1)[0] < row.right - step / 2) {
                var extension = CurvedStaffTrack.extend(source, width, height, continuedRight, points.get(points.size() - 1));
                points.addAll(extension);
            }
            if (points.size() < 6 || points.get(points.size() - 1)[0] - first[0] < width * .50f)
                return null;
            var selected = new ArrayList<float[]>();
            int count = Math.min(13, points.size());
            for (int i = 0; i < count; i++) selected.add(points.get(i * (points.size() - 1) / (count - 1)));
            return StaffPitchTrack.fromVerifiedSamples(selected);
        }

        boolean pruneClosingAliases(List<SelectedMeasureOrigins.PhysicalMember> tracks,
                byte[] prepared, byte[] source) {
            if (tracks.isEmpty() || prepared == null || source == null) return false;
            boolean changed = false;
            for (var system : systems) {
                int last = system.boundaries.size() - 1;
                if (system.members.size() < 2 || last < 3) continue;
                float gap = system.gap;
                int near = system.boundaries.get(last-1), far = system.boundaries.get(last);
                if (far-near<gap*2.4f || far-near>gap*9 || near-system.boundaries.get(last-2)<gap*13) continue;
                var upper = memberTrack(tracks, system.members.get(system.members.size()-2));
                var lower = memberTrack(tracks, system.lastStaff);
                if (upper == null || lower == null || Math.max(upper.right, lower.right) < near + gap * 2) continue;
                int beyond = near + Math.round(gap*.7f), end = far - Math.round(gap*.7f);
                var upperTail = closingRails(upper, prepared, source, near, beyond, end, gap);
                var lowerTail = closingRails(lower, prepared, source, near, beyond, end, gap);
                if (upperTail == null || lowerTail == null) continue;
                boolean realInternal = false;
                int margin = Math.round(gap*.72f);
                for (var row:system.members) {
                    var member = memberTrack(tracks, row);
                    if (member == null) {realInternal = true; break; }
                    for (int x = near-margin; x <= near+margin && !realInternal; x++) {
                        var rail = member == upper ? upperTail : member == lower ? lowerTail : trackRules(member);
                        int top = Math.round(rail.y(0, x)), bottom = Math.round(rail.y(4, x));
                        if (top<0 || bottom >= height) {realInternal = true; break; }
                        for (int dx = -margin/2; dx <= margin/2; dx++)
                            if (joinedStroke(prepared, source, width, x, x + dx, top, bottom, gap, .79f)) {
                                realInternal = true;
                                break;
                            }
                    }
                }
                if (realInternal) continue;
                int left = Math.max(near+Math.round(gap*1.7f), far-Math.round(gap*4.5f));
                int right = Math.min(width-1, far+Math.round(gap*2));
                boolean closure = false;
                for (int x = left; x <= right && !closure; x++) for (int z = left; z <= right; z++) {
                    int top = Math.round(upperTail.y(0, x)), bottom = Math.round(lowerTail.y(4, z));
                    if (top<0 || bottom >= height || bottom-top<gap*6 || Math.abs(z-x)>(bottom-top)*.22f) continue;
                    if (joinedStroke(prepared, source, width, x, z, top, bottom, gap, .86f)) {
                        closure = true;
                        break;
                    }
                }
                if (!closure) continue;
                var cuts = new ArrayList<>(system.boundaries);
                cuts.remove(last-1);
                system.boundaries = List.copyOf(cuts);
                changed = true;
            }
            return changed;
        }

        private PrintedStaffAdmission.Rules closingRails(SelectedMeasureOrigins.PhysicalMember member,
                byte[] prepared, byte[] source, int near, int from, int to, float gap) {
            if (member.right > near + gap * 2) to = Math.min(to, member.right);
            var current = trackRules(member);
            if (railContinuation(source, prepared, from, to, gap, current)) return current;
            int x = (from + to) / 2;
            float hint = current.y(4, x);
            float localGap = (hint-current.y(0, x))*.25f;
            float[] refitted = endpointFiveRules(source, near - Math.round(gap*.4f),
                    x + Math.round(gap*.26f), hint, localGap);
            if (refitted == null) {
                return null;
            }
            var fit = refitted;
            PrintedStaffAdmission.Rules rules = (line, col) -> fit[0] - (4-line)*fit[1];
            if (!railContinuation(source, prepared, from, to, gap, rules)
                    || !railContinuation(source, prepared, near - (to - from), near, gap, rules)) return null;
            return rules;
        }

        private float[] endpointFiveRules(byte[] original, int left, int right, float hint, float gap) {
            int flank = Math.max(2, Math.round(gap * .29f));
            int y0 = Math.max(flank, Math.round(hint - gap * 5.8f));
            int y1 = Math.min(height - flank - 1, Math.round(hint + gap * 1.1f));
            int minimum = Math.round((right-left+1)*.58f);
            if (right-left < 12 || left < 0 || right >= width || y1 <= y0) return null;
            int[] strength = new int[y1-y0+1];
            for (int y = y0; y <= y1; y++) for (int x = left; x <= right; x++) {
                int at = y*width+x;
                int pixel = original[at]&255;
                if (pixel <= 233 && (original[at-flank*width]&255) >= pixel+9
                        && (original[at+flank*width]&255) >= pixel+9) strength[y-y0]++;
            }
            float[] best = null;
            float bestScore = 0;
            int start = Math.max(y0 + 1, Math.round(hint-gap));
            int stop = Math.min(y1 - 1, Math.round(hint+gap));
            for (int bottom = start; bottom <= stop; bottom++) for (int q = -8; q <= 8; q++) {
                float g = gap+q*.25f, score = 0;
                for (int line = 0; line<5; line++) {
                    int i = Math.round(bottom-line*g)-y0;
                    if (i<1 || i >= strength.length-1) {score = 0; break; }
                    int center = strength[i], peak = Math.max(center, Math.max(strength[i-1], strength[i+1]));
                    if (peak<minimum) {score = 0; break; }
                    score += center + 2*peak;
                }
                if (score <= 0) continue;
                score -= .45f*Math.abs(bottom-hint)+Math.abs(q)*.28f;
                if (score>bestScore) {bestScore = score; best = new float[]{bottom, g}; }
            }
            return best;
        }

        private boolean railContinuation(byte[] source, byte[] prepared, int from, int to, float gap,
                PrintedStaffAdmission.Rules rules) {
            var raw = PrintedStaffAdmission.railEvidence(source, width, height, from, to, gap, rules);
            var adjusted = PrintedStaffAdmission.railEvidence(prepared, width, height, from, to, gap, rules);
            return raw.alignedColumns() >= raw.columns() * .56f
                    && adjusted.alignedColumns() >= adjusted.columns()*.56f;
        }

        private static PrintedStaffAdmission.Rules trackRules(SelectedMeasureOrigins.PhysicalMember member) {
            return (line, x) -> {
                var phase = member.track.at(x);
                return phase[0] - (4-line)*phase[1];
            };
        }

        private static SelectedMeasureOrigins.PhysicalMember memberTrack(
                List<SelectedMeasureOrigins.PhysicalMember> tracks, StaffRun row) {
            for (var track:tracks) if (track.owner == row) return track;
            return null;
        }

        float typicalGap() {
            if (systems.isEmpty()) return 0;
            float[] gaps = new float[systems.size()];
            for (int i = 0; i < gaps.length; i++) gaps[i] = systems.get(i).gap;
            Arrays.sort(gaps);
            return gaps[gaps.length / 2];
        }
        List<MeasureRegion> measures(byte[] headerLabels, SelectedMeasureOrigins origins) {
            return measures(headerLabels, origins, null);
        }

        List<MeasureRegion> measures(
                byte[] headerLabels, SelectedMeasureOrigins origins, Consumer<MeasureRegion> onProvisionalMeasure) {
            List<MeasureRegion> result = new ArrayList<>();
            for (int i = 0; i < systems.size(); i++) {
                SystemRun system = systems.get(i);
                // Header trimming must see the same ledger range as note recognition.
                // Stop halfway to adjacent systems so their heads cannot trim this header.
                float headTop = system.top - system.gap * MAX_HEAD_LEDGER_GAPS;
                float headBottom = system.bottom + system.gap * MAX_HEAD_LEDGER_GAPS;
                if (i > 0) headTop = Math.max(headTop, (systems.get(i - 1).bottom + system.top) / 2f);
                if (i + 1 < systems.size())
                    headBottom = Math.min(headBottom, (system.bottom + systems.get(i + 1).top) / 2f);
                if (i > 0 && i == systems.size() - 1
                        && system.members.size() == 1 && systems.get(i - 1).members.size() > 1
                        && bottomRailCrossesPage(gray, width, height, system.firstStaff)) continue;
                if (i > 0
                        && i == systems.size() - 1
                        && system.members.size() == 1
                        && system.boundaries.size() == 2
                        && unusedManuscriptStaff(
                                headerLabels,
                                gray,
                                width,
                                height,
                                system.firstStaff,
                                headTop,
                                headBottom)
                        && hasStaffNotes(headerLabels, width, height, systems.get(i - 1)))
                    continue;
                addMeasures(
                        headerLabels,
                        gray,
                        width,
                        height,
                        system,
                        result,
                        headTop,
                        headBottom,
                        i + 1 == systems.size(),
                        origins,
                        onProvisionalMeasure);
            }
            // Systems already run top to bottom and their boundaries left to right.
            // Sorting tilted measure boxes by their top edge reverses an uphill row.
            return List.copyOf(result);
        }
    }

    /** A cropped row still anchors the vertical extent of the complete system above. */
    private static boolean bottomRailCrossesPage(byte[] gray, int width, int height, StaffRun staff) {
        float gap = staff.gap;
        if (gray == null || gap < 6 || height - staff.bottom > gap * .80f
                || staff.right - staff.left < width * .55f) return false;
        int radius = Math.round(gap * 1.55f);
        int left = Math.max(radius, staff.left + radius);
        int right = Math.min(width - radius - 1, staff.right - radius);
        if (right <= left) return false;
        int complete = 0, cropped = 0, longestCrop = 0, edgeContacts = 0;
        int[] rails = new int[4];
        for (int i = 0; i < 24; i++) {
            int x = Math.round(left + (right - left) * (i + .5f) / 24);
            float[] phase = staff.track == null ? null : staff.track.at(x);
            float localGap = phase == null ? gap : phase[1];
            float bottom = phase == null ? staff.bottom + staff.slope * (x - width * .5f) : phase[0];
            boolean found = true;
            for (int line = 0; line < 4; line++) {
                rails[line] = edgeStaffRail(gray, width, height, x, radius,
                        bottom - (4 - line) * localGap, localGap, staff.slope);
                if (rails[line] < 0) {
                    found = false;
                    break;
                }
            }
            if (found) {
                float spacing = (rails[3] - rails[0]) / 3f;
                for (int line = 1; line < 4; line++)
                    if (Math.abs(rails[line] - rails[line - 1] - spacing) > localGap * .20f)
                        found = false;
                if (Math.abs(spacing - localGap) > localGap * .17f) found = false;
                if (found) {
                    float fifth = rails[3] + spacing;
                    int finalRail = edgeStaffRail(gray, width, height, x, radius, fifth, spacing, staff.slope);
                    if (finalRail >= 0) {
                        complete++;
                        if (finalRail == height - 1) edgeContacts++;
                    } else if (fifth >= height - .5f) {
                        longestCrop = Math.max(longestCrop, ++cropped);
                        continue;
                    }
                }
            }
            cropped = 0;
        }
        if (complete < 6) return false;
        if (height - staff.bottom <= gap * .6f && longestCrop >= 5) return true;
        // A descending row can still show its fifth rail against the crop at the right.
        // Its left system rule must independently continue below all five lines.
        return edgeContacts >= 2 && staff.boundaries.size() >= 3
                && clippedLeftSystemRule(gray, width, height, staff);
    }

    private static boolean clippedLeftSystemRule(byte[] gray, int width, int height, StaffRun staff) {
        float gap = staff.gap;
        int left = Math.max(0, Math.round(staff.left - gap * 1.5f));
        int right = Math.min(width - 1, Math.round(staff.left + gap * .25f));
        for (int x = left; x <= right; x++) {
            float bottom = staff.bottom + staff.slope * (x - width * .5f);
            if (height - 1 - bottom < .70f * gap) continue;
            int top = Math.max(0, Math.round(bottom - 3.5f * gap));
            if ((gray[(height - 1) * width + x] & 255) >= RAW_BARLINE_DARK) continue;
            int blank = 0;
            for (int y = top; y < height && blank <= 2; y++)
                if ((gray[y * width + x] & 255) >= RAW_BARLINE_DARK) blank++;
            if (blank <= 2) return true;
        }
        return false;
    }

    private static int edgeStaffRail(byte[] gray, int width, int height, int x, int radius,
            float expected, float gap, float slope) {
        int first = Math.max(0, Math.round(expected - gap * .30f));
        int last = Math.min(height - 1, Math.round(expected + gap * .30f));
        int best = -1, support = (int) Math.ceil((2 * radius + 1) * .65f);
        for (int y = first; y <= last; y++) {
            int hits = 0;
            for (int dx = -radius; dx <= radius; dx++) {
                int row = y + Math.round(dx * slope);
                if (row >= 0 && row < height && (gray[row * width + x + dx] & 255) < RAW_BARLINE_DARK)
                    hits++;
            }
            if (hits > support || hits == support
                    && (best < 0 || Math.abs(y - expected) < Math.abs(best - expected))) {
                support = hits;
                best = y;
            }
        }
        return best;
    }

    /** A set of spare manuscript rules has no playable measure. Require the raster to
     * corroborate the lack of symbols so a missed rest or unlabelled bar can keep the system. */
    private static boolean unusedManuscriptStaff(
            byte[] labels, byte[] gray, int width, int height, StaffRun staff,
            float headTop, float headBottom) {
        if (gray == null) return false;
        if (countLabel(labels, width, height, NOTEHEAD, staff.left, staff.right,
                Math.round(headTop), Math.round(headBottom)) != 0) return false;
        int minStroke = Math.max(3, Math.round(staff.gap * .32f));
        for (int x = staff.left; x <= staff.right; x++) {
            float[] phase = staff.track == null ? null : staff.track.at(x);
            float bottom = phase == null
                    ? staff.bottom + staff.slope * (x - width * .5f) : phase[0];
            float localGap = phase == null ? staff.gap : phase[1];
            int top = Math.max(0, Math.round(bottom - 5 * localGap));
            int end = Math.min(height - 1, Math.round(bottom + localGap));
            int run = 0;
            for (int y = top; y <= end; y++) {
                int pixel = y * width + x;
                if (labels[pixel] == CLEF_OR_KEY || labels[pixel] == STEM_OR_REST) return false;
                float line = (bottom - y) / localGap;
                boolean nearRule = line >= -.25f && line <= 4.25f
                        && Math.abs(line - Math.round(line)) <= .22f;
                if (!nearRule && (gray[pixel] & 255) < RAW_BARLINE_DARK) {
                    if (++run >= minStroke) return false;
                } else {
                    run = 0;
                }
            }
        }
        return true;
    }

    private static boolean hasStaffNotes(byte[] labels, int width, int height, SystemRun system) {
        return countLabel(
                        labels,
                        width,
                        height,
                        NOTEHEAD,
                        system.firstStaff.left,
                        system.lastStaff.right,
                        Math.round(system.top - system.gap),
                        Math.round(system.bottom + system.gap))
                >= Math.max(2, Math.round(system.gap * system.gap * .1f));
    }

    /** Carry creation rows only along a real same-frame object replacement. */
    private static StaffRun retainedStaffOrigin(
            SelectedMeasureOrigins origins, StaffRun previous, StaffRun replacement) {
        if (origins != null)
            origins.replaced(
                    previous,
                    replacement,
                    replacement.gap,
                    replacement.left,
                    replacement.right,
                    replacement.slope,
                    replacement.track);
        return replacement;
    }

    private static void replaceStaff(
            List<StaffRun> result,
            int index,
            StaffRun replacement,
            SelectedMeasureOrigins origins) {
        StaffRun previous = result.get(index);
        result.set(index, retainedStaffOrigin(origins, previous, replacement));
    }

    private static int closingExtent(byte[] labels, byte[] gray, byte[] source, int width, int height,
            int[] printed, int[] rows, float gap, float slope, int right, List<Integer> outer) {
        if (outer.size() <= 2) return right;
        int closing = outer.get(outer.size() - 2);
        if (closing <= right || closing - right >= width * .25f) return right;
        if (outer.size() >= 5) {
            int bar = outer.get(outer.size() - 3);
            if (unruledMarginStroke(labels, gray, width, height, printed, rows,
                    gap, slope, right, bar, closing)) return Math.max(right, bar);
            int cap = unlistedClosing(gray, source, width, height, printed, rows, gap, slope, right, bar, closing);
            if (cap >= 0) return cap;
        }
        return closing;
    }

    // The last ruled cluster can close on a heavy double bar classified as a head.
    // A detached page edge must not extend that cluster across empty paper.
    static int unlistedClosing(byte[] gray, byte[] source, int width, int height,
            int[] printed, int[] rows, float gap, float slope, int right, int bar, int closing) {
        if (gray == null || source == null || source == gray || source.length != gray.length
                || gap < 6 || gap > 30 || bar < 0 || closing >= width
                || closing < .85f * width || closing - right < 7 * gap || right - bar < 6 * gap) return -1;
        int step = Math.round(gap), radius = Math.round(.30f * gap);
        // Either raster can preserve pale lines lost during staff segmentation.
        for (int x = right + step; x < closing - step; x++) {
            if (printed[x] >= 3) return -1;
            float floor = rows[4] + slope * (x - width * .5f);
            int hits = 0;
            for (int i = 0; i < 5; i++) {
                int y = Math.round(floor - i * gap);
                if ((thinHorizontalInk(source, width, height, x, y, radius, gap, 245)
                        || thinHorizontalInk(gray, width, height, x, y, radius, gap, 245))
                        && ++hits >= 3) return -1;
            }
        }
        int support = 0;
        for (int x = right - 4 * step; x < right - step; x++)
            if (printed[x] >= 4) support++;
        if (support < 2 * step) return -1;
        for (int x = right; x >= right - step; x--) {
            float floor = rows[4] + slope * (x - width * .5f);
            if (ClosedStaffBarPhase.provesClosingRule(gray, width, height, x, floor, gap)
                    && ClosedStaffBarPhase.provesClosingRule(source, width, height, x, floor, gap)) return x;
        }
        return -1;
    }

    /** A binding crease can look like one more bar past the actual end of a ruled staff. */
    static boolean unruledMarginStroke(byte[] labels, byte[] gray, int width, int height,
            int[] printed, int[] rows, float gap, float slope, int right, int bar, int closing) {
        if (gap < 6 || closing < .85f * width || closing - bar < 6 * gap
                || Math.abs(bar - right) > 3 * gap || bar < 5 * gap) return false;
        int step = Math.round(gap);
        int support = 0;
        for (int x = bar - 5 * step; x < bar - step; x++) {
            if (x >= 0 && printed[x] >= 3) support++;
        }
        if (support < 2 * step) return false;
        for (int x = bar + step; x < closing - step; x++) {
            if (printed[x] >= 3) return false;
            int offset = Math.round(slope * (x - width * .5f));
            int top = Math.max(0, rows[0] + offset - 2 * step);
            int bottom = Math.min(height - 1, rows[4] + offset + 2 * step);
            for (int y = top; y <= bottom; y++) {
                byte label = labels[y * width + x];
                if (label == STAFF || label == NOTEHEAD) return false;
            }
        }
        // The same vertical shadow must continue on both sides of the putative bar.
        int offset = Math.round(slope * (closing - width * .5f));
        int radius = step;
        if (closing + radius >= width || rows[0] + offset < 2 * step
                || rows[4] + offset + 2 * step >= height) return false;
        for (int side = -1; side <= 1; side += 2) {
            int edge = (side < 0 ? rows[0] : rows[4]) + offset;
            int shadow = 0;
            for (int d = 1; d <= 2 * step; d++) {
                int i = (edge + side * d) * width + closing;
                int paper = gray[i - 2 * step] & 255;
                for (int dx = -radius; dx <= radius; dx++) {
                    if ((gray[i + dx] & 255) < paper - 20) {
                        shadow++;
                        break;
                    }
                }
            }
            if (shadow < step) return false;
        }
        return true;
    }

    // A straight regional projection can cut off a bowed opening even though
    // the printed rules and a full notehead continue past its estimated edge.
    static StaffPitchTrack bowedOpening(byte[] labels, byte[] gray, byte[] source,
            int width, int height, int left, int right, float bottom, float gap, StaffPitchTrack linear) {
        if (source == null || source == gray || gray == null || labels == null
                || source.length != (long) width * height || gray.length != source.length
                || labels.length != source.length || linear == null || linear.verified()
                || !(gap >= 8 && gap <= 24) || right >= width || right - left < gap * 20
                || left < gap * 12 || right - left > gap * 84) return null;
        int start = left - Math.round(gap * 10);
        if (Math.abs(linear.at(start)[0] - bottom) < gap * 1.25f
                || countLabel(labels, width, height, NOTEHEAD, left - Math.round(gap * 5), left - 1,
                        Math.round(bottom - gap * 5), Math.round(bottom + gap)) < gap * gap * .35f)
            return null;
        var points = new ArrayList<float[]>(13);
        float floor = bottom, spacing = gap;
        int span = right - Math.round(gap * 3) - start;
        float[] scales = {1.1f, 1f, .9f};
        for (int i = 0; i <= 12; i++) {
            int x = start + span * i / 12;
            float[] found = null;
            for (float factor : scales) {
                float[] a = PrintedDirectionStaff.printedRules(gray, width, height, x, floor, gap * factor);
                if (a == null || Math.abs(a[0] - floor) > .8f * gap
                        || i > 0 && Math.abs(a[1] - spacing) > gap * .09f) continue;
                float[] b = PrintedDirectionStaff.printedRules(source, width, height, x, floor, gap * factor);
                if (b == null || Math.abs(a[0] - b[0]) > gap * .12f || Math.abs(a[1] - b[1]) > gap * .05f)
                    continue;
                found = a;
                break;
            }
            if (found == null) return null;
            floor = found[0];
            spacing = found[1];
            points.add(new float[]{x, floor, spacing});
        }
        return StaffPitchTrack.fromVerifiedSamples(points);
    }

    private static List<StaffRun> findStaffs(byte[] labels, byte[] gray, int width, int height) {
        return findStaffs(labels, gray, gray, width, height, null);
    }

    private static List<StaffRun> findStaffs(
            byte[] labels, byte[] gray, byte[] source, int width, int height, SelectedMeasureOrigins origins) {
        var restBoundaries = PrintedQuarterRestBoundary.forRaster(gray, width, height);
        float slope = StaffLabelProjection.estimateStaffSlope(labels, width, height);
        int[] rowStrength = new int[height];
        int staffPixelCount = StaffLabelProjection.projectStaffLabels(labels, 0, width, height, slope, rowStrength);
        int minimumStrength = Math.max(10, width / 80);
        byte[] semanticGray = gray;
        if (gray != null && slope != 0f) {
            semanticGray = StaffLabelProjection.deskewGray(gray, width, height, slope);
        }
        List<RawStaffLineDetector.StaffLines> semanticStaffs =
                slope == 0f
                        ? RawStaffLineDetector.detectFromStrength(
                                rowStrength, minimumStrength, height, gray, width)
                        : RawStaffLineDetector.detectValidatedFromStrength(
                                rowStrength, minimumStrength, height, semanticGray, width);

        List<StaffRun> result = new ArrayList<>();
        List<StaffRun> shortCandidates = new ArrayList<>();
        for (RawStaffLineDetector.StaffLines semantic : semanticStaffs) {
            int[] rows = semantic.rows();
            float gap = semantic.gap();
            StaffPitchTrack track =
                    StaffPitchTrack.detectForMeasures(gray, width, height, rows[0], rows[4], gap);
            int top = Math.max(0, Math.round(rows[0] - gap * 0.65f));
            int bottom = Math.min(height - 1, Math.round(rows[4] + gap * 0.65f));
            int[] columns = StaffLabelProjection.staffColumns(labels, width, height, slope, top, bottom);
            int total = Arrays.stream(columns).sum();
            int left = StaffEndpointInk.percentileColumn(columns, total, 0.012f);
            int right = StaffEndpointInk.percentileColumn(columns, total, 0.988f);
            BitSet barColumns = null;
            if (gray != null) {
                int[] printed = StaffEndpointInk.rawStaffColumns(gray, width, height, rows, gap, slope);
                int printedTotal = Arrays.stream(printed).sum();
                int printedLeft = StaffEndpointInk.percentileColumn(printed, printedTotal, .012f);
                int printedRight = StaffEndpointInk.percentileColumn(printed, printedTotal, .988f);
                if (printedLeft < left && StaffEndpointInk.continuousStaffExtension(printed, printedLeft, left))
                    left = printedLeft;
                if (printedRight > right && StaffEndpointInk.continuousStaffExtension(printed, right, printedRight))
                    right = printedRight;
                int continuedRight = StaffEndpointInk.continuousPrintedRight(printed, right, gap);
                if (StaffEndpointInk.clippedClosingHead(
                        labels, width, height, right, continuedRight, rows, gap, slope))
                    right = continuedRight;
                // A clipped final head may continue along independently contrasted rules.
                int contrastedRight = right;
                if (StaffEndpointInk.clippedClosingHead(
                        labels,
                        width,
                        height,
                        right,
                        Math.min(width - 1, right + Math.round(gap * 6)),
                        rows,
                        gap,
                        slope))
                    contrastedRight =
                            StaffEndpointInk.contrastedClosingExtent(
                                    gray, width, height, right, rows, gap, slope, track);
                if (StaffEndpointInk.clippedClosingHead(
                        labels, width, height, right, contrastedRight, rows, gap, slope))
                    right = contrastedRight;
                // Very faded horizontal rules may disappear while the closing
                // bar remains clear. A verified full-height bar can preserve
                // those final notes without guessing a regular measure width.
                barColumns = findBarlineColumns(
                        labels, gray, width, height, rows, gap, left, width - 1, slope, track);
                List<Integer> outer = MeasureBoundaryColumns.outerBoundaries(
                        barColumns, width, rows, gap, left, printed, slope, track, restBoundaries);
                right = closingExtent(labels, gray, source, width, height, printed, rows, gap,
                        slope, right, outer);
                int curvedRight =
                        CurvedStaffTail.closingBar(gray, width, height, right, rows[4], gap, slope);
                if (StaffEndpointInk.clippedClosingHead(labels, width, height, right, curvedRight, rows, gap, slope))
                    right = curvedRight;
                if (track != null) {
                    int[] trackedColumns =
                            StaffEndpointInk.rawStaffColumns(gray, width, height, rows, gap, slope, track);
                    int trackedRight = StaffEndpointInk.continuousPrintedRight(trackedColumns, right, gap);
                    if (StaffEndpointInk.clippedClosingHead(
                            labels, width, height, right, trackedRight, rows, gap, slope))
                        right = trackedRight;
                }
            }
            boolean fullStaff = right - left >= Math.max(width / 4, Math.round(gap * 18f))
                    || ShortFinalStaff.proved(labels, gray, width, height, rows, gap, left, right, slope);
            if (fullStaff || (slope == 0f && right - left >= gap * 9)) {
                if (barColumns == null)
                    barColumns = findBarlineColumns(
                            labels, gray, width, height, rows, gap, left, right, slope, track);
                List<Integer> boundaries = MeasureBoundaryColumns.measureBoundaries(
                        barColumns, width, rows, gap, left, right, slope, track, restBoundaries);
                if (boundaries.size() >= 2) {
                    var accepted = new StaffRun(
                            rows[0], rows[4], gap, left, right, boundaries, slope, track);
                    if (origins != null)
                        origins.born(accepted, rows, gap, left, right, slope, track);
                    if (fullStaff) result.add(accepted);
                    else shortCandidates.add(accepted);
                }
            }
        }
        recoverRawStaffs(labels, gray, width, height, result, 0f, gray, origins);
        // A tilted system may lose every staff label while retaining clear printed rules.
        if (gray != null && Math.abs(slope) > .001f)
            recoverRawStaffs(labels, gray, width, height, result, slope, semanticGray, origins);
        if (result.isEmpty()) {
            if (shortCandidates.size() == 2 && !coarseSpacing(width, shortCandidates)
                    && isolatedPrintedPair(labels, source, width, height,
                            shortCandidates.get(0), shortCandidates.get(1), null) != null) {
                result.addAll(shortCandidates);
            } else if (slope == 0 && gray != null && source != null && source.length == labels.length
                    && minimumStrength > 10 && semanticStaffs.size() <= 2 && staffPixelCount > 0
                    && width > height * 4L && Arrays.stream(rowStrength).max().orElse(0) < width / 4) {
                result.addAll(isolatedRuns(labels, gray, source, width, height, rowStrength, restBoundaries, origins));
            }
            // Candidates cannot be inset cues without an established staff.
            shortCandidates.clear();
        }
        StaffRun terminal = shortCandidates.isEmpty() ? null
                : result.stream().max(Comparator.comparingInt(staff -> staff.bottom)).orElse(null);
        for (StaffRun cue : shortCandidates) {
            if (terminal != null && terminal.right - terminal.left < width / 4
                    && cue.top > terminal.bottom && cue.top - terminal.bottom <= cue.gap * MAX_CONNECTED_STAFF_SEPARATION_GAPS
                    && Math.abs(cue.gap - terminal.gap) <= cue.gap * .12f
                    && completeShortSystemFrame(gray, width, height, terminal, cue, cue.gap, 2)) {
                var rails = PrintedStaffAdmission.railEvidence(gray, width, height, cue.left, cue.right,
                        cue.gap, (line, x) -> cue.top + line * cue.gap);
                // A stacked chord can interrupt the continuous run without erasing the staff.
                if (rails.alignedColumns() >= rails.columns() * .70f && rails.longestRun() >= cue.gap * 2) {
                    result.add(cue);
                    continue;
                }
            }
            boolean partner = false;
            for (StaffRun full : result)
                if (insetCueStaff(gray, width, height, cue, full)) partner = true;
            if (partner
                    && countLabel(
                                    labels,
                                    width,
                                    height,
                                    NOTEHEAD,
                                    cue.left,
                                    cue.right,
                                    Math.round(cue.top - cue.gap * 2),
                                    Math.round(cue.bottom + cue.gap * 2))
                            >= cue.gap * cue.gap * .4f) result.add(cue);
        }
        List<StaffRun> snapshot = List.copyOf(result);
        for (StaffRun proved : snapshot) {
            if (proved.track == null) continue;
            float minimumTop = Float.MAX_VALUE, maximumBottom = -Float.MAX_VALUE;
            for (float fraction :
                    new float[] {
                        proved.left / (float) width,
                        .15f,
                        .35f,
                        .5f,
                        .65f,
                        .85f,
                        proved.right / (float) width
                    }) {
                float[] at = proved.track.at(width * fraction);
                minimumTop = Math.min(minimumTop, at[0] - 4 * at[1]);
                maximumBottom = Math.max(maximumBottom, at[0]);
            }
            float topLimit = minimumTop - proved.gap * .7f,
                    bottomLimit = maximumBottom + proved.gap * .7f;
            for (StaffRun other : snapshot) {
                if (other == proved
                        || other.track != null
                        || other.top < topLimit
                        || other.bottom > bottomLimit) continue;
                // A cue can occupy the vertical envelope without sharing the curved printed rules.
                // Duplicate projections must cover most of the same horizontal staff span.
                int overlap =
                        Math.min(other.right, proved.right) - Math.max(other.left, proved.left);
                if (overlap < (proved.right - proved.left) * .75f) continue;
                if (other.gap < proved.gap * .68f
                        || Math.abs(other.gap - proved.gap) < proved.gap * .18f)
                    result.remove(other);
            }
        }
        for (int index = 0; index < result.size(); index++) {
            var staff = result.get(index);
            PrintedStaffExtent.Rule extentRule = (line, x) -> {
                if (staff.track == null)
                    return staff.top + line * staff.gap + staff.slope * (x - width * .5f);
                float[] at = staff.track.at(x);
                return at[0] - (4 - line) * at[1];
            };
            int printedLeft =
                    PrintedStaffExtent.left(
                            gray,
                            labels,
                            width,
                            height,
                            staff.left,
                            staff.right,
                            staff.boundaries.get(1),
                            staff.gap,
                            extentRule);
            int printedRight =
                    PrintedStaffExtent.right(
                            gray,
                            width,
                            height,
                            staff.left,
                            staff.right,
                            staff.gap,
                            extentRule);
            if (printedRight < staff.right) {
                int[] ruleRows = new int[5];
                for (int line = 0; line < 5; line++)
                    ruleRows[line] = Math.round(staff.top + line * staff.gap);
                int[] continuation =
                        StaffEndpointInk.rawStaffColumns(
                                gray, width, height, ruleRows, staff.gap, staff.slope, staff.track);
                if (StaffEndpointInk.continuousPrintedRight(continuation, printedRight, staff.gap) >= staff.right - 1
                        && StaffEndpointInk.verifiedClosingBoundary(
                                labels,
                                gray,
                                width,
                                height,
                                staff.right,
                                ruleRows,
                                staff.gap,
                                staff.slope,
                                staff.track)) printedRight = staff.right;
            }
            printedRight = corroboratedStaffEnd(labels, gray, source, width, height, staff, printedRight);
            if (printedLeft <= staff.left && printedRight >= staff.right) continue;
            var boundaries = new ArrayList<Integer>();
            boundaries.add(printedLeft);
            for (int b : staff.boundaries)
                if (b > printedLeft && b < printedRight) boundaries.add(b);
            boundaries.add(printedRight);
            if (boundaries.size() >= 2)
                replaceStaff(
                        result,
                        index,
                        new StaffRun(
                                staff.top,
                                staff.bottom,
                                staff.gap,
                                printedLeft,
                                printedRight,
                                List.copyOf(boundaries),
                                staff.slope,
                                staff.track),
                        origins);
        }
        var admission = new java.util.IdentityHashMap<StaffRun, PrintedStaffAdmission.Evidence>();
        float firstPrinted = Float.POSITIVE_INFINITY, lastPrinted = Float.NEGATIVE_INFINITY;
        for (StaffRun staff : result) {
            var evidence =
                    PrintedStaffAdmission.evidence(
                            gray,
                            width,
                            height,
                            staff.left,
                            staff.right,
                            staff.gap,
                            (line, x) -> {
                                if (staff.track != null) {
                                    float[] at = staff.track.at(x);
                                    return at[0] - (4 - line) * at[1];
                                }
                                return staff.top
                                        + line * staff.gap
                                        + staff.slope * (x - width * .5f);
                            });
            admission.put(staff, evidence);
            if (evidence.printed()) {
                float center = (staff.top + staff.bottom) * .5f;
                firstPrinted = Math.min(firstPrinted, center);
                lastPrinted = Math.max(lastPrinted, center);
            }
        }
        var unsupportedInterior = new ArrayList<StaffRun>();
        for (StaffRun staff : result) {
            if (staff.track != null) continue;
            StaffRun above = null, below = null;
            for (StaffRun witness : result) {
                if (!admission.get(witness).printed()) continue;
                if (witness.bottom < staff.top && (above == null || witness.bottom > above.bottom))
                    above = witness;
                if (witness.top > staff.bottom && (below == null || witness.top < below.top))
                    below = witness;
            }
            if (above == null || below == null) continue;
            boolean unsupportedScale =
                    InteriorStaffScaleEvidence.unsupported(
                            gray,
                            width,
                            height,
                            staff.left,
                            staff.right,
                            staff.gap,
                            (line, x) ->
                                    staff.top + line * staff.gap + staff.slope * (x - width * .5f),
                            admission.get(staff),
                            above.gap,
                            below.gap);
            boolean unsupportedFrame =
                    !admission.get(staff).printed()
                            && staff.slope == 0f
                            && above.slope == 0f
                            && below.slope == 0f
                            && RawStaffLineDetector.unsupportedInteriorFrame(
                                    regularStaffFrame(above),
                                    regularStaffFrame(staff),
                                    regularStaffFrame(below),
                                    gray,
                                    width,
                                    height);
            boolean insetAlias = unsupportedInsetConnectorLane(
                    gray, width, height, staff, above, below, admission.get(staff));
            if (unsupportedScale || unsupportedFrame || insetAlias) {
                if (StaffPitchTrack.detectForMeasures(
                                gray, width, height, staff.top, staff.bottom, staff.gap)
                        == null) unsupportedInterior.add(staff);
            }
        }
        result.removeAll(unsupportedInterior);
        final float first = firstPrinted, last = lastPrinted;
        result.removeIf(
                staff ->
                        !PrintedStaffAdmission.admitted(
                                admission.get(staff),
                                (staff.top + staff.bottom) * .5f,
                                first,
                                last));
        for (var seed : RegionalStaffSeeds.detect(labels, gray, width, height)) {
            int[] rows = new int[5];
            for (int line = 0; line < 5; line++)
                rows[line] = Math.round(seed.top() + line * seed.gap());
            StaffPitchTrack track = RegionalStaffSeeds.track(labels, gray, width, height, seed);
            boolean linear = track == null;
            if (linear)
                track = StaffPitchTrack.linear(width, seed.bottom(), seed.gap(), seed.slope());
            int[] columns =
                    StaffEndpointInk.rawStaffColumns(gray, width, height, rows, seed.gap(), seed.slope(), track);
            int total = Arrays.stream(columns).sum();
            if (total <= 0) continue;
            int left = -1, right = -1, clusterStart = -1, lastHit = -1, hits = 0;
            int minimumHits = Math.max(8, Math.round(seed.gap() * 3));
            for (int x = 0; x <= width; x++) {
                if (x < width && columns[x] >= 4) {
                    if (clusterStart < 0) clusterStart = x;
                    lastHit = x;
                    hits++;
                }
                if (clusterStart >= 0 && (x == width || x - lastHit > seed.gap() * 2)) {
                    if (hits >= minimumHits) {
                        if (left < 0) left = clusterStart;
                        right = lastHit;
                    }
                    clusterStart = -1;
                    lastHit = -1;
                    hits = 0;
                }
            }
            if (left < 0 || right < 0) continue;
            left = Math.max(0, left - Math.round(seed.gap() * .5f));
            right = Math.min(width - 1, right + Math.round(seed.gap() * .5f));
            if (right - left < Math.max(width / 4, seed.gap() * 18)) continue;
            var measured = linear ? bowedOpening(labels, gray, source, width, height,
                    left, right, seed.bottom(), seed.gap(), track) : null;
            if (measured != null) {
                track = measured;
                left -= Math.round(seed.gap() * 10);
                columns = StaffEndpointInk.rawStaffColumns(gray, width, height, rows,
                        seed.gap(), seed.slope(), track);
            }
            // Reuse the established reader's faint closing-bar proof in this frame.
            var barColumns = findBarlineColumns(
                    labels, gray, width, height, rows, seed.gap(), left, width - 1, seed.slope(), track);
            List<Integer> outer = MeasureBoundaryColumns.outerBoundaries(
                    barColumns, width, rows, seed.gap(), left, columns, seed.slope(), track, restBoundaries);
            right = closingExtent(labels, gray, source, width, height, columns, rows, seed.gap(),
                        seed.slope(), right, outer);
            List<Integer> boundaries = MeasureBoundaryColumns.measureBoundaries(
                    barColumns, width, rows, seed.gap(), left, right, seed.slope(), track, restBoundaries);
            if (boundaries.size() < 2) continue;
            StaffRun recovered =
                    new StaffRun(
                            Math.round(seed.top()),
                            Math.round(seed.bottom()),
                            seed.gap(),
                            left,
                            right,
                            boundaries,
                            seed.slope(),
                            track, measured != null);
            if (origins != null)
                origins.born(recovered, rows, seed.gap(), left, right, seed.slope(), track);
            boolean represented = false;
            for (int index = 0; index < result.size(); index++) {
                StaffRun prior = result.get(index);
                if (Math.abs((prior.top + prior.bottom - seed.top() - seed.bottom()) * .5f)
                        > seed.gap() * 2.5f) continue;
                represented = true;
                int proofLeft = Math.max(0, Math.min(prior.left, recovered.left));
                int proofRight = Math.min(width - 1, Math.max(prior.right, recovered.right));
                int[][] extentComplete = new int[2][2],
                        extentRun = new int[2][2],
                        extentLongest = new int[2][2];
                int[] complete = new int[2], longestComplete = new int[2], completeRun = new int[2];
                StaffRun[] frames = {prior, recovered};
                for (int x = proofLeft; x <= proofRight; x++) {
                    for (int frame = 0; frame < frames.length; frame++) {
                        StaffRun physical = frames[frame];
                        float[] local =
                                physical.track == null
                                        ? new float[] {
                                            physical.bottom + physical.slope * (x - width * .5f),
                                            physical.gap
                                        }
                                        : physical.track.at(x);
                        int flank = Math.max(2, Math.round(local[1] * .32f));
                        int radius = Math.max(0, Math.round(local[1] * .10f)), support = 0;
                        for (int line = 0; line < 5; line++) {
                            int center = Math.round(local[0] - (4 - line) * local[1]);
                            boolean printed = false;
                            for (int dy = -radius; dy <= radius; dy++) {
                                int y = center + dy;
                                if (y - flank < 0 || y + flank >= height) continue;
                                int ink = gray[y * width + x] & 255;
                                if (ink <= 238
                                        && (gray[(y - flank) * width + x] & 255) >= ink + 12
                                        && (gray[(y + flank) * width + x] & 255) >= ink + 12) {
                                    printed = true;
                                    break;
                                }
                            }
                            if (printed) support++;
                        }
                        for (int side = 0; side < 2; side++) {
                            boolean exterior = side == 0 ? x < recovered.left : x > recovered.right;
                            if (exterior && support == 5) {
                                extentComplete[side][frame]++;
                                extentLongest[side][frame] =
                                        Math.max(
                                                extentLongest[side][frame],
                                                ++extentRun[side][frame]);
                            } else extentRun[side][frame] = 0;
                        }
                        if (support == 5) {
                            complete[frame]++;
                            longestComplete[frame] =
                                    Math.max(longestComplete[frame], ++completeRun[frame]);
                        } else completeRun[frame] = 0;
                    }
                }
                boolean established =
                        complete[0] >= Math.max(24, Math.round((proofRight - proofLeft + 1) * .08f))
                                && longestComplete[0] >= Math.max(8, Math.round(prior.gap * 3))
                                && complete[0] >= complete[1]
                                && longestComplete[0] >= longestComplete[1];
                // Equal or stronger complete printed evidence keeps the old
                // frame and bounds; a new seed still recovers weak or absent rows.
                // A stronger local frame may still have a shorter dark-ink extent.
                // Retain an omitted edge only when both frames independently prove
                // complete printed rules there, then rerun the normal barline guards.
                if (!established) {
                    int keepLeft = recovered.left, keepRight = recovered.right;
                    for (int side = 0; side < 2; side++) {
                        int span =
                                side == 0
                                        ? recovered.left - prior.left
                                        : prior.right - recovered.right;
                        if (span <= 0) continue;
                        boolean proved = true;
                        for (int frame = 0; frame < 2; frame++)
                            proved &=
                                    extentComplete[side][frame]
                                                    >= Math.max(24, Math.round(span * .08f))
                                            && extentLongest[side][frame]
                                                    >= Math.max(
                                                            8, Math.round(frames[frame].gap * 3));
                        // Subpixel tracking differences can interrupt the older frame's
                        // run even when both frames describe the same five printed rules.
                        // The selected frame must independently prove a complete run;
                        // retain the old edge only while every rule stays within a quarter gap.
                        if (!proved
                                && extentComplete[side][0] >= Math.max(24, Math.round(span * .08f))
                                && extentComplete[side][1] >= Math.max(24, Math.round(span * .08f))
                                && extentLongest[side][1]
                                        >= Math.max(8, Math.round(recovered.gap * 3))) {
                            boolean agrees = true;
                            int edgeStart = side == 0 ? prior.left : recovered.right + 1;
                            int edgeEnd = side == 0 ? recovered.left - 1 : prior.right;
                            for (int x = edgeStart; x <= edgeEnd && agrees; x++) {
                                float[][] local = new float[2][];
                                for (int frame = 0; frame < 2; frame++) {
                                    StaffRun f = frames[frame];
                                    local[frame] =
                                            f.track == null
                                                    ? new float[] {
                                                        f.bottom + f.slope * (x - width * .5f),
                                                        f.gap
                                                    }
                                                    : f.track.at(x);
                                }
                                float tolerance = Math.min(local[0][1], local[1][1]) * .25f;
                                agrees =
                                        Math.abs(local[0][0] - local[1][0]) <= tolerance
                                                && Math.abs(
                                                                (local[0][0] - 4 * local[0][1])
                                                                        - (local[1][0]
                                                                                - 4 * local[1][1]))
                                                        <= tolerance;
                            }
                            proved = agrees;
                        }
                        // Replacing a regional frame must not discard an already found
                        // closing bar solely because the short tail has broken staff ink.
                        if (!proved && side == 1 && span <= prior.gap * 4) {
                            boolean closingProved = true;
                            for (StaffRun frame : frames) {
                                int[] frameRows = new int[5];
                                for (int line = 0; line < 5; line++)
                                    frameRows[line] = Math.round(frame.top + line * frame.gap);
                                closingProved &=
                                        StaffEndpointInk.verifiedClosingBoundary(
                                                labels,
                                                gray,
                                                width,
                                                height,
                                                prior.right,
                                                frameRows,
                                                frame.gap,
                                                frame.slope,
                                                frame.track);
                            }
                            proved = closingProved;
                        }
                        if (!proved
                                && extentComplete[side][1] >= Math.max(24, Math.round(span * .08f))
                                && exteriorStaffHead(
                                        labels, gray, width, height, prior, recovered, side)) {
                            if (side == 0
                                    && extentLongest[side][1]
                                            >= Math.max(8, Math.round(recovered.gap * 3))) {
                                keepLeft = prior.left;
                            } else if (side == 1
                                    && span <= recovered.gap * 4
                                    && extentLongest[side][1]
                                            >= Math.max(8, Math.round(recovered.gap))) {
                                // Preserve an existing head-bearing staff extent, not a new bar.
                                // A short final tail cannot contain the full three-gap run used
                                // by the general unowned extension path above.
                                keepRight = prior.right;
                            }
                        }
                        if (proved) {
                            if (side == 0) keepLeft = prior.left;
                            else keepRight = prior.right;
                        }
                    }
                    if (keepLeft != recovered.left || keepRight != recovered.right) {
                        var kept =
                                findBoundaries(
                                        labels,
                                        gray,
                                        width,
                                        height,
                                        rows,
                                        seed.gap(),
                                        keepLeft,
                                        keepRight,
                                        seed.slope(),
                                        track);
                        if (kept.size() >= 2)
                            recovered =
                                    retainedStaffOrigin(
                                            origins,
                                            recovered,
                                            new StaffRun(
                                                    recovered.top,
                                                    recovered.bottom,
                                                    recovered.gap,
                                                    keepLeft,
                                                    keepRight,
                                                    kept,
                                                    recovered.slope,
                                                    recovered.track));
                    }
                    recovered = preserveClosedRegionalTail(labels, gray, width, height, prior, recovered, origins);
                    replaceStaff(result, index, recovered, origins);
                }
            }
            if (!represented) result.add(recovered);
        }
        result.sort(Comparator.comparingInt(StaffRun::top));
        for (int index = 0; index < result.size(); index++) {
            StaffRun staff = result.get(index);
            Integer closing =
                    PrintedStaffEnd.closingBeforeTexture(
                            gray,
                            width,
                            height,
                            staff.gap,
                            staff.boundaries,
                            (line, x) -> {
                                if (staff.track != null) {
                                    float[] a = staff.track.at(x);
                                    return a[0] - (4 - line) * a[1];
                                }
                                return staff.top
                                        + line * staff.gap
                                        + staff.slope * (x - width * .5f);
                            });
            if (closing != null) {
                var bars =
                        staff.boundaries.stream()
                                .filter(x -> x <= closing)
                                .collect(java.util.stream.Collectors.toList());
                if (!bars.contains(closing)) bars.add(closing);
                replaceStaff(
                        result,
                        index,
                        new StaffRun(
                                staff.top,
                                staff.bottom,
                                staff.gap,
                                staff.left,
                                closing,
                                bars,
                                staff.slope,
                                staff.track),
                        origins);
            }
        }
        repairIsolatedRow(result, labels, gray, width, height, origins);
        if (result.size() == 1) {
            var prior = result.get(0);
            var repaired = RuledStripDividers.repair(labels, gray, width, height, prior.top,
                    prior.gap, prior.slope, prior.boundaries);
            if (repaired != prior.boundaries) replaceStaff(result, 0, new StaffRun(prior.top, prior.bottom,
                    prior.gap, repaired.get(0), Math.max(prior.right, repaired.get(repaired.size() - 1)),
                    repaired, prior.slope, prior.track), origins);
        }
        return result;
    }

    private static void repairIsolatedRow(List<StaffRun> staffs, byte[] labels, byte[] gray,
            int width, int height, SelectedMeasureOrigins origins) {
        if (staffs.size() > 1) return;
        var frame = IsolatedStaffFrame.find(labels, gray, width, height);
        if (staffs.isEmpty()) frame = IsolatedStaffFrame.recoverOpenRow(frame, labels, gray, width, height);
        if (frame == null) return;
        var printed = frame.dividers();
        int first = printed.get(0), last = printed.get(printed.size() - 1);
        float gap = frame.gap();
        var prior = staffs.isEmpty() ? null : staffs.get(0);
        if (prior == null || prior.gap < gap * .55f) {
            if (!frame.enclosed(width)) return;
            for (int i = 1; i < printed.size(); i++)
                if (printed.get(i) - printed.get(i - 1) < 3 * gap) return;
            var track = StaffPitchTrack.linear(width, frame.bottom(), gap, frame.slope());
            var fresh = new StaffRun(frame.top(), frame.bottom(), gap, first, last,
                    new ArrayList<>(printed), frame.slope(), track);
            if (origins != null) {
                int[] rows = new int[5];
                for (int i = 0; i < rows.length; i++) rows[i] = Math.round(frame.top() + i * gap);
                origins.born(fresh, rows, gap, first, last, frame.slope(), track);
            }
            staffs.clear();
            staffs.add(fresh);
            return;
        }
        if (Math.abs(prior.gap - gap) > gap * .14f || Math.abs(prior.top - frame.top()) > gap * .35f
                || Math.abs(prior.bottom - frame.bottom()) > gap * .35f || prior.boundaries.size() < 3)
            return;
        var bars = new ArrayList<>(prior.boundaries);
        int shared = 0, left = prior.left;
        for (int x : printed) if (bars.stream().anyMatch(b -> Math.abs(b - x) < .6f * gap)) shared++;
        if (first < .12f * width && Math.abs(first - prior.left) > .6f * gap
                && Math.abs(first - prior.left) < 3 * gap) shared++;
        if (shared < 2) return;
        // Exclude an exterior spine only when the real opening rule is independently present.
        if (frame.enclosed(width) && Math.abs(first - bars.get(1)) < gap * .5f
                && bars.get(1) - bars.get(0) < 5 * gap && bars.get(0) < gap
                && clearBracket(gray, width, frame)) {
            bars.remove(0);
            left = bars.get(0);
        }
        for (int x : printed) {
            int j = 0;
            while (j < bars.size() && bars.get(j) < x) j++;
            if (j == 0 || j == bars.size() || x - bars.get(j - 1) < 5 * gap
                    || bars.get(j) - x < 5 * gap) continue;
            bars.add(j, x);
        }
        if (!bars.equals(prior.boundaries)) replaceStaff(staffs, 0, new StaffRun(prior.top, prior.bottom,
                prior.gap, left, prior.right, bars, prior.slope, prior.track), origins);
    }

    // Thin bracket strokes also collect clef labels. The decisive evidence is
    // a long spine and a full-height strip of paper where rules would cross.
    private static boolean clearBracket(byte[] gray, int w, IsolatedStaffFrame.Frame frame) {
        float gap = frame.gap();
        int end = frame.dividers().get(0), shift = Math.round((end - .5f * w) * frame.slope());
        int top = frame.top() + shift, bottom = frame.bottom() + shift;
        int margin = Math.round(.72f * gap);
        boolean spine = false;
        int blank = 0;
        for (int x = 0; x < end; x++) {
            int dark = 0;
            for (int y = top - margin; y <= bottom + margin; y++) if ((gray[y * w + x] & 255) < 160) dark++;
            if (dark > 5 * gap) spine = true;
            if (spine && dark <= 1) {
                if (++blank >= .7f * gap) return true;
            } else blank = 0;
        }
        return false;
    }

    private static StaffRun preserveClosedRegionalTail(byte[] labels, byte[] gray, int width, int height,
            StaffRun prior, StaffRun recovered, SelectedMeasureOrigins origins) {
        float gap = recovered.gap;
        int shortened = recovered.right, omission = prior.right - shortened;
        if (recovered.track == null || omission < gap * 4 || omission > gap * 16
                || prior.boundaries.size() != recovered.boundaries.size()
                || recovered.boundaries.size() < 3) return recovered;
        for (int i = 1; i + 1 < recovered.boundaries.size(); i++)
            if (Math.abs(prior.boundaries.get(i) - recovered.boundaries.get(i)) > gap * .22f)
                return recovered;
        float[] anchor = recovered.track.at(shortened - 3 * Math.round(gap * .5f));
        int closing = RegionalStaffTail.closingBar(
                gray, width, height, shortened, prior.right, anchor[0], gap);
        int[] rows = new int[5];
        for (int line = 0; line < 5; line++) rows[line] = Math.round(recovered.top + line * gap);
        if (closing <= shortened
                || !StaffEndpointInk.clippedClosingHead(labels, width, height, shortened, closing, rows, gap, recovered.slope))
            return recovered;
        var kept = new ArrayList<>(recovered.boundaries);
        kept.set(kept.size() - 1, closing);
        return retainedStaffOrigin(origins, recovered, new StaffRun(
                recovered.top, recovered.bottom, recovered.gap, recovered.left, closing,
                List.copyOf(kept), recovered.slope, recovered.track));
    }

    private static RawStaffLineDetector.StaffLines regularStaffFrame(StaffRun staff) {
        int[] rows = new int[5];
        for (int line = 0; line < 5; line++) rows[line] = Math.round(staff.top + line * staff.gap);
        return new RawStaffLineDetector.StaffLines(rows, staff.gap);
    }

    /** A short cue above one full-size bar can omit a bracket and clef. */
    private static boolean insetCueStaff(
            byte[] gray, int width, int height, StaffRun cue, StaffRun full) {
        if (gray == null
                || cue.slope != 0f
                || full.slope != 0f
                || cue.gap < full.gap * .6f
                || cue.gap > full.gap * .9f
                || full.top <= cue.bottom
                || full.top - cue.bottom > full.gap * 11
                || (full.top - cue.bottom > full.gap * 9 && cue.boundaries.size() < 3)
                || full.right - full.left < width * .4f
                || cue.right - cue.left > (full.right - full.left) * .85f
                || cue.right - cue.left < cue.gap * 9
                || cue.left - full.left < full.gap * 8
                || Math.abs(cue.right - full.right) > full.gap
                || cue.boundaries.size() < 2) return false;
        for (int boundary : cue.boundaries) {
            boolean shared = false;
            // The opening can inset one space; projection trimming adds a small fringe.
            float tolerance = boundary == cue.boundaries.get(0) ? 1.5f : .65f;
            for (int other : full.boundaries)
                if (Math.abs(boundary - other) <= full.gap * tolerance) shared = true;
            if (!shared) return false;
        }
        for (int boundary : full.boundaries) {
            if (boundary <= cue.left + full.gap
                    || Math.abs(boundary - cue.boundaries.get(0)) <= full.gap * 1.5f
                    || boundary >= cue.right - full.gap) continue;
            boolean shared = false;
            for (int other : cue.boundaries)
                if (Math.abs(boundary - other) <= full.gap * .65f) shared = true;
            if (!shared) return false;
        }
        int start = cue.left + Math.round(cue.gap), end = cue.right - Math.round(cue.gap * .5f);
        int radius = Math.max(1, Math.round(cue.gap * .18f));
        for (int line = 0; line < 5; line++) {
            int y = Math.round(cue.top + line * cue.gap), hits = 0;
            for (int x = start; x <= end; x++)
                if (thinHorizontalInk(gray, width, height, x, y, radius, cue.gap)) hits++;
            if (hits < (end - start + 1) * .8f) return false;
        }
        return true;
    }

    /**
     * A photographed or scanned page can keep perfectly readable staff lines in the source while
     * the model labels only the flatter systems. Recover only strong page-spanning five-line groups,
     * leaving the semantic result in charge wherever it already found the system.
     */
    private static void recoverRawStaffs(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<StaffRun> result,
            float slope,
            byte[] detectionGray) {
        recoverRawStaffs(labels, gray, width, height, result, slope, detectionGray, null);
    }

    private static void recoverRawStaffs(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<StaffRun> result,
            float slope,
            byte[] detectionGray,
            SelectedMeasureOrigins origins) {
        List<Float> semanticCenters = new ArrayList<>();
        for (StaffRun staff : result) semanticCenters.add((staff.top + staff.bottom) * .5f);
        semanticCenters.sort(Float::compare);
        float semanticSystemStep = typicalSystemStep(semanticCenters);
        // Deskew detection only; boundaries and note coordinates stay on the original page.
        List<RawStaffLineDetector.StaffLines> rawStaffs =
                slope == 0f ? RawStaffLineDetector.detectPrepared(detectionGray, width, height)
                        : RawStaffLineDetector.detectDeskewed(detectionGray, width, height);
        var rawGaps = rawStaffs.stream().map(RawStaffLineDetector.StaffLines::gap).sorted().toList();
        float usualGap = rawGaps.isEmpty() ? Float.POSITIVE_INFINITY : rawGaps.get(rawGaps.size() / 2);
        for (RawStaffLineDetector.StaffLines raw : rawStaffs) {
            // A curved physical row can make two page-wide projection peaks.
            // The established five-rule track owns every overlapping phase.
            boolean duplicateCurve = false;
            for (int index = 0; index < result.size(); index++) {
                StaffRun existing = result.get(index);
                if (Math.abs(existing.gap - raw.gap()) >= existing.gap * .18f
                        || raw.top() >= existing.bottom
                        || raw.bottom() <= existing.top
                        || Math.abs(raw.center() - (existing.top + existing.bottom) * .5f)
                                <= Math.max(raw.gap() * 2.2f, height * .008f)) continue;
                StaffPitchTrack track =
                        existing.track == null
                                ? StaffPitchTrack.detectForMeasures(
                                        gray,
                                        width,
                                        height,
                                        existing.top,
                                        existing.bottom,
                                        existing.gap)
                                : existing.track;
                if (track == null) continue;
                for (float fraction : new float[] {.15f, .35f, .65f, .85f}) {
                    float[] physical = track.at(width * fraction);
                    if (Math.abs(physical[0] - raw.bottom()) < existing.gap * .6f)
                        duplicateCurve = true;
                }
                if (duplicateCurve) {
                    int[] rows = new int[5];
                    for (int j = 0; j < 5; j++)
                        rows[j] = Math.round(existing.bottom - (4 - j) * existing.gap);
                    List<Integer> boundaries =
                            findBoundaries(
                                    labels,
                                    gray,
                                    width,
                                    height,
                                    rows,
                                    existing.gap,
                                    existing.left,
                                    existing.right,
                                    existing.slope,
                                    track);
                    replaceStaff(
                            result,
                            index,
                            new StaffRun(
                                    existing.top,
                                    existing.bottom,
                                    existing.gap,
                                    existing.left,
                                    existing.right,
                                    boundaries,
                                    existing.slope,
                                    track),
                            origins);
                    break;
                }
            }
            if (duplicateCurve) continue;
            int representedIndex = -1;
            for (int index = 0; index < result.size(); index++) {
                StaffRun existing = result.get(index);
                float center = (existing.top + existing.bottom) * .5f;
                if (Math.abs(center - raw.center()) <= Math.max(raw.gap() * 2.2f, height * .008f)) {
                    representedIndex = index;
                    break;
                }
            }

            // The second pass recovers omitted systems without replacing accepted geometry.
            if (slope != 0f && representedIndex >= 0) continue;
            int[] columns = StaffEndpointInk.rawStaffColumns(gray, width, height, raw.rows(), raw.gap(), slope);
            int total = Arrays.stream(columns).sum();
            int left = StaffEndpointInk.percentileColumn(columns, total, .012f);
            int right = StaffEndpointInk.percentileColumn(columns, total, .988f);
            boolean independentScale = representedIndex < 0
                    && RawStaffRasterSupport.corroboratedLargerStaff(
                            raw, rawStaffs, usualGap, detectionGray, width);
            if (independentScale) {
                // The percentile trims genuine printed ends on a fully corroborated wider staff.
                int trim = Math.round(raw.gap() * 3);
                int first = Math.max(0, left - trim), last = Math.min(width - 1, right + trim);
                while (left > first && columns[left - 1] >= 4) left--;
                while (right < last && columns[right + 1] >= 4) right++;
            }
            int continuedRight = StaffEndpointInk.continuousPrintedRight(columns, right, raw.gap());
            if (StaffEndpointInk.clippedClosingHead(
                    labels, width, height, right, continuedRight, raw.rows(), raw.gap(), slope))
                right = continuedRight;
            if (right - left < Math.max(width / 4, Math.round(raw.gap() * 18f))) continue;
            StaffRun existing = representedIndex < 0 ? null : result.get(representedIndex);
            boolean canCorroborate = existing != null && existing.boundaries.size() > 2
                        && existing.track == null
                        && Math.abs(raw.top() - existing.top) > existing.gap * .5f
                        && Math.abs(raw.top() - existing.top) <= existing.gap * 1.5f
                        && Math.abs(raw.gap() - existing.gap) <= existing.gap * .18f;
            // Already split, matching geometry can only extend the outer edges below.
            // Discover raw inner bars only when a recovery path consumes them.
            StaffPitchTrack rawTrack = null;
            List<Integer> boundaries = List.of();
            if (existing == null || existing.boundaries.size() == 2
                    || existing.gap < raw.gap() * .68f || canCorroborate) {
                rawTrack =
                    StaffPitchTrack.detectForMeasures(
                            gray, width, height, raw.top(), raw.bottom(), raw.gap());
                boundaries =
                    findBoundaries(
                            labels,
                            gray,
                            width,
                            height,
                            raw.rows(),
                            raw.gap(),
                            left,
                            right,
                            slope,
                            rawTrack);
            }
            if (existing != null) {
                if (existing.gap < raw.gap() * .68f && rawTrack != null && boundaries.size() >= 2) {
                    replaceStaff(
                            result,
                            representedIndex,
                            new StaffRun(
                                    raw.top(),
                                    raw.bottom(),
                                    raw.gap(),
                                    left,
                                    right,
                                    boundaries,
                                    slope,
                                    rawTrack),
                            origins);
                    continue;
                }
                // A nearby complete raw staff can independently recover a bar
                // rejected by the shifted semantic frame. Both raw and tracked
                // five-rule frames must prove the same new bar; retain every
                // original boundary and all original vertical/stem guards.
                if (canCorroborate) {
                    StaffPitchTrack local =
                            StaffPitchTrack.detectForMeasures(
                                    gray,
                                    width,
                                    height,
                                    existing.top,
                                    existing.bottom,
                                    existing.gap);
                    if (local != null) {
                        int[] originalRows = new int[5];
                        for (int j = 0; j < 5; j++)
                            originalRows[j] = Math.round(existing.bottom - (4 - j) * existing.gap);
                        List<Integer> tracked =
                                findBoundaries(
                                        labels,
                                        gray,
                                        width,
                                        height,
                                        originalRows,
                                        existing.gap,
                                        existing.left,
                                        existing.right,
                                        existing.slope,
                                        local);
                        List<Integer> merged =
                                MeasureBoundaryColumns.corroboratedInnerBars(
                                        existing.boundaries, boundaries, tracked, existing.gap);
                        if (merged.size() > existing.boundaries.size()) {
                            replaceStaff(
                                    result,
                                    representedIndex,
                                    new StaffRun(
                                            existing.top,
                                            existing.bottom,
                                            existing.gap,
                                            existing.left,
                                            existing.right,
                                            merged,
                                            existing.slope,
                                            existing.track),
                                    origins);
                            continue;
                        }
                    }
                }
                // A global semantic deskew can find the staff but still miss its raw vertical
                // bars. Replace only a completely unsplit semantic row with a conservative raw
                // result; busier semantic layouts keep their existing evidence. The printed-number
                // reconciler can reduce false raw boundaries while retaining real unequal bar
                // positions, so final systems need this evidence too.
                if (existing.boundaries.size() == 2
                        && boundaries.size() > 2
                        && boundaries.size() <= 9)
                    replaceStaff(
                            result,
                            representedIndex,
                            new StaffRun(
                                    existing.top,
                                    existing.bottom,
                                    existing.gap,
                                    left,
                                    right,
                                    boundaries,
                                    existing.slope,
                                    existing.track),
                            origins);
                else if (Math.abs(raw.top() - existing.top) <= existing.gap * .5f
                        && Math.abs(raw.gap() - existing.gap) <= existing.gap * .18f) {
                    // The mask may fade before the printed staff ends. Preserve
                    // inner barlines, but let matching raw five-line geometry
                    // retain the header and final notes at the outer edges.
                    int expandedLeft = existing.left;
                    int expandedRight = existing.right;
                    if (left < expandedLeft && expandedLeft - left <= existing.gap * 4f)
                        expandedLeft = left;
                    if (right > expandedRight
                            && (right - expandedRight <= existing.gap * 4f
                                    || StaffEndpointInk.continuousStaffExtension(columns, expandedRight, right)))
                        expandedRight = right;
                    if (expandedLeft != existing.left || expandedRight != existing.right) {
                        List<Integer> extended = new ArrayList<>(existing.boundaries);
                        extended.set(0, expandedLeft);
                        extended.set(extended.size() - 1, expandedRight);
                        replaceStaff(
                                result,
                                representedIndex,
                                new StaffRun(
                                        existing.top,
                                        existing.bottom,
                                        existing.gap,
                                        expandedLeft,
                                        expandedRight,
                                        List.copyOf(extended),
                                        existing.slope,
                                        existing.track),
                                origins);
                    }
                }
            } else if (boundaries.size() >= 2
                    && (!betweenAdjacentSemanticSystems(
                                    raw.center(), semanticCenters, semanticSystemStep)
                            || independentScale
                            || RawStaffLineDetector.connectedToStaff(
                                    raw, rawStaffs, detectionGray, width, height))) {
                var recovered = new StaffRun(raw.top(), raw.bottom(), raw.gap(),
                        left, right, boundaries, slope, rawTrack);
                result.add(recovered);
                if (origins != null && independentScale)
                    origins.born(recovered, raw.rows(), raw.gap(), left, right, slope, rawTrack);
            }
        }
    }

    /**
     * Dense beams can form five page-wide horizontal peaks at the same scale as the staff. They
     * usually sit between two already recognized consecutive systems. A genuinely omitted staff
     * instead creates a roughly double-sized hole in the semantic sequence. Reject only the
     * former so raw recovery remains available for missing rows.
     */
    private static boolean betweenAdjacentSemanticSystems(
            float center, List<Float> centers, float typicalStep) {
        if (centers == null
                || centers.size() < 3
                || !Float.isFinite(typicalStep)
                || typicalStep <= 0) return false;
        for (int index = 0; index + 1 < centers.size(); index++) {
            float before = centers.get(index), after = centers.get(index + 1);
            if (center <= before || center >= after) continue;
            float span = after - before;
            return span <= typicalStep * 1.45f
                    && center - before >= typicalStep * .20f
                    && after - center >= typicalStep * .20f;
        }
        return false;
    }

    private static float typicalSystemStep(List<Float> centers) {
        if (centers == null || centers.size() < 3) return Float.NaN;
        List<Float> gaps = new ArrayList<>();
        for (int index = 0; index + 1 < centers.size(); index++) {
            float gap = centers.get(index + 1) - centers.get(index);
            if (gap > 0) gaps.add(gap);
        }
        if (gaps.size() < 2) return Float.NaN;
        gaps.sort(Float::compare);
        // The upper-middle gap ignores the smaller separation between staves in a grand staff.
        return gaps.get((gaps.size() * 3) / 4);
    }

    private static final byte[] EMPTY_LABELS = new byte[1024];

    static boolean emptyLabelRow(byte[] labels, int row, int width) {
        for (int x = 0; x < width;) {
            int span = Math.min(width - x, EMPTY_LABELS.length);
            if (!Arrays.equals(labels, row + x, row + x + span, EMPTY_LABELS, 0, span))
                return false;
            x += span;
        }
        return true;
    }

    /** Recover a trimmed ending only when it excludes an actual detected head.
     * A decorative or courtesy-only tail must not create another timed measure. */
    /** Follow at least four printed rules, bridging short ink interruptions. */
    private static List<Integer> findBoundaries(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int[] rows,
            float gap,
            int left,
            int right,
            float slope) {
        return findBoundaries(labels, gray, width, height, rows, gap, left, right, slope, null);
    }

    static List<Integer> findBoundaries(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int[] seedRows,
            float gap,
            int left,
            int right,
            float slope,
            StaffPitchTrack track) {
        var columns = findBarlineColumns(labels, gray, width, height, seedRows, gap, left, right, slope, track);
        return MeasureBoundaryColumns.measureBoundaries(columns, width, seedRows, gap, left, right, slope, track,
                PrintedQuarterRestBoundary.forRaster(gray, width, height));
    }

    private static BitSet findBarlineColumns(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int[] seedRows,
            float gap,
            int left,
            int right,
            float slope,
            StaffPitchTrack track) {
        BitSet repeatColumns = null;
        float centerX = width / 2f;
        int span = Math.max(1, Math.round(seedRows[4] - seedRows[0] + gap * 0.5f));
        var columns = new BitSet();
        int[] flatCoverage = track == null && slope == 0f && right > left && left >= 0 && right < width
                ? flatBarlineCoverage(labels, width, height, seedRows, gap, left, right)
                : null;
        var window = flatCoverage == null && right > left && left >= 0 && right < width
                ? new BarlineWindow(track != null) : null;
        PaperWindow paperWindow = gray == null ? null : new PaperWindow();
        float semanticMinimum = Math.max(gap * 1.65f, span * .36f);
        for (int x = left + 1; x <= right; x++) {
            float shift = slope * (x - centerX);
            int slot = (x - left - 1) % BarlineWindow.SIZE;
            int[] rows = seedRows;
            if (window != null) {
                if (slot == 0) window.read(labels, width, height, seedRows, gap, x, right, slope, track);
                if (track != null) rows = window.frames[slot];
            } else if (track != null) {
                float[] physical = track.at(x);
                rows = new int[5];
                for (int line = 0; line < 5; line++)
                    rows[line] = Math.round(physical[0] - (4 - line) * physical[1] - shift);
            }
            int top = window == null ? Math.max(0, Math.round(rows[0] + shift - gap * .25f)) : window.top[slot];
            int bottom = window == null ? Math.min(height - 1, Math.round(rows[4] + shift + gap * .25f)) : window.bottom[slot];
            int covered = 0;
            if (flatCoverage != null) {
                covered = flatCoverage[x - left];
            } else if (window != null) {
                covered = window.coverage[slot];
            } else {
                for (int y = top; y <= bottom; y++) {
                    boolean ink = false;
                    for (int dx = -1; dx <= 1 && !ink; dx++) {
                        int checkX = x + dx;
                        ink =
                                checkX >= 0
                                        && checkX < width
                                        && isVerticalInk(labels[y * width + checkX]);
                    }
                    if (ink) covered++;
                }
            }
            boolean enoughCoverage = covered >= semanticMinimum || (gray != null && covered >= span * .85f);
            boolean touchesTop =
                    enoughCoverage && FiniteBarlineEvidence.hasVerticalInk(
                            labels,
                            width,
                            height,
                            x,
                            2,
                            top,
                            Math.min(bottom, Math.round(top + gap)));
            boolean touchesBottom =
                    enoughCoverage && FiniteBarlineEvidence.hasVerticalInk(
                            labels,
                            width,
                            height,
                            x,
                            2,
                            Math.max(top, Math.round(bottom - gap)),
                            bottom);
            // the segmentation model's stem/rest mask often shortens true barlines to stem height.
            // Its generic
            // symbol mask retains more of the original line, so combine both semantic outputs
            // and rely on the absence of an attached notehead to reject ordinary note stems.
            boolean semanticCandidate =
                    covered >= semanticMinimum && (touchesTop || touchesBottom);
            int rawColumn =
                    gray != null && semanticCandidate
                            ? rawBarlineColumn(
                                    gray,
                                    width,
                                    height,
                                    x,
                                    rows,
                                    gap,
                                    shift,
                                    slope,
                                    RAW_BARLINE_DARK,
                                    track == null ? 12 : 32, paperWindow)
                            : Integer.MIN_VALUE;
            // A one-pixel staff-row bias can exclude the lower edge of a short
            // printed rule. Retry only when the original raw page still shows
            // an isolated full-height line at this semantic candidate.
            if (gray != null
                    && semanticCandidate
                    && rawColumn == Integer.MIN_VALUE
                    && FiniteBarlineEvidence.isolatedFullHeightRule(gray, width, height, x, rows, gap, shift)) {
                int[] adjustedRows = rows.clone();
                for (int index = 0; index < adjustedRows.length; index++) adjustedRows[index]--;
                rawColumn =
                        rawBarlineColumn(
                                gray,
                                width,
                                height,
                                x,
                                adjustedRows,
                                gap,
                                shift,
                                slope,
                                RAW_BARLINE_DARK,
                                track == null ? 12 : 32, paperWindow);
            }
            // A nearly complete semantic rule can survive a scan whose raw core
            // is slightly paler. Keep all raw continuity, space and branch gates,
            // plus note ownership, instead of accepting the semantic trace alone.
            if (gray != null
                    && rawColumn == Integer.MIN_VALUE
                    && touchesTop
                    && touchesBottom
                    && covered >= span * .85f)
                rawColumn =
                        rawBarlineColumn(
                                gray,
                                width,
                                height,
                                x,
                                rows,
                                gap,
                                shift,
                                slope,
                                220,
                                track == null ? 12 : 32, paperWindow);
            if (rawColumn == Integer.MIN_VALUE && touchesTop && touchesBottom && covered >= span * .8f
                    && FiniteBarlineEvidence.provesFiniteBarline(labels, gray, width, height, x, rows, gap, shift)) {
                var local = FiniteBarlineEvidence.connectionStaffRows(gray, width, height, x, rows, gap, shift);
                float localGap = (local[4] - local[0]) * .25f;
                if (MeterComponentSeeds.hasStackAfterRule(
                        labels, gray, width, height, x, Math.round(local[0]), localGap)) {
                    columns.set(x - left - 1);
                    continue;
                }
            }
            boolean rawSpansStaff = rawColumn != Integer.MIN_VALUE;
            boolean semanticBar = semanticCandidate && (gray == null || rawSpansStaff);
            if (semanticBar && rawSpansStaff
                    && disconnectedBeamFoot(gray, width, height, rawColumn, rows, gap, shift))
                continue;
            // Note ownership can only veto a proven bar; it cannot create one. Avoid scanning
            // a large head neighborhood and connected stems at every non-bar column.
            boolean attachedHead = false;
            if (semanticBar) {
                attachedHead =
                        countLabel(
                                        labels,
                                        width,
                                        height,
                                        NOTEHEAD,
                                        Math.round(x - gap * .88f),
                                        Math.round(x + gap * .88f),
                                        Math.round(top - gap * 1.5f),
                                        Math.round(bottom + gap * 1.5f))
                                >= Math.max(3, Math.round(gap * .65f));
                if (attachedHead
                        && gray != null
                        && FiniteBarlineEvidence.isolatedFullHeightRule(gray, width, height, x, rows, gap, shift))
                    attachedHead =
                            headTouchesPrintedStroke(
                                    labels,
                                    gray,
                                    width,
                                    height,
                                    x,
                                    Math.round(top - gap * 1.5f),
                                    Math.round(bottom + gap * 1.5f),
                                    rows,
                                    gap,
                                    shift);
                if (!attachedHead)
                    attachedHead =
                            FiniteBarlineEvidence.distantHeadOnSameStem(labels, gray, width, height, x, top, bottom, gap);
                if (!attachedHead
                        && gray != null
                        && countLabel(
                                        labels,
                                        width,
                                        height,
                                        STEM_OR_REST,
                                        Math.round(x - gap * 1.2f),
                                        x + 2,
                                        top,
                                        bottom)
                                >= gap * .6f
                        && !FiniteBarlineEvidence.isolatedFullHeightRule(gray, width, height, x, rows, gap, shift))
                    attachedHead =
                            BarlineHeadOwnership.symbolHeadTouchesColumn(labels, width, height, x, top, bottom, gap);
            }
            // A semantic halo may look isolated even when the source column is owned by a head.
            // Recheck attachment at the same printed column that proved the vertical rule.
            if (semanticBar && !attachedHead && rawSpansStaff && rawColumn != x) {
                int headTop = Math.round(top - gap * 1.5f), headBottom = Math.round(bottom + gap * 1.5f);
                attachedHead =
                        FiniteBarlineEvidence.distantHeadOnSameStem(
                                        labels, gray, width, height, rawColumn, top, bottom, gap)
                                || countLabel(
                                                        labels,
                                                        width,
                                                        height,
                                                        NOTEHEAD,
                                                        Math.round(rawColumn - gap * .88f),
                                                        Math.round(rawColumn + gap * .88f),
                                                        headTop,
                                                        headBottom)
                                                >= Math.max(3, Math.round(gap * .65f))
                                        && headTouchesPrintedStroke(
                                                labels,
                                                gray,
                                                width,
                                                height,
                                                rawColumn,
                                                headTop,
                                                headBottom,
                                                rows,
                                                gap,
                                                shift);
            }
            if (semanticBar
                    && !attachedHead
                    && rawSpansStaff
                    && rawColumn != x
                    && countLabel(
                                    labels,
                                    width,
                                    height,
                                    STEM_OR_REST,
                                    Math.round(rawColumn - gap * 1.2f),
                                    rawColumn + 2,
                                    top,
                                    bottom)
                            >= gap * .6f
                    && !FiniteBarlineEvidence.isolatedFullHeightRule(gray, width, height, rawColumn, rows, gap, shift))
                attachedHead =
                        BarlineHeadOwnership.symbolHeadTouchesColumn(labels, width, height, rawColumn, top, bottom, gap);
            // Raw pixels validate a semantic candidate, but never create one by themselves:
            // aligned note stems can span all five lines on dense music such as Humoresque.
            if (semanticBar && !attachedHead && gray != null)
                attachedHead =
                        ClosedHeadBarlineGuard.attached(
                                gray,
                                width,
                                height,
                                rawColumn,
                                Math.round(rows[0] + shift),
                                Math.round(rows[4] + shift),
                                gap);
            if (semanticBar && attachedHead && rawSpansStaff
                    && FiniteBarlineEvidence.provesBoldFiniteRule(gray, width, height, rawColumn, rows, gap, shift))
                attachedHead = false;
            if (gray != null && semanticCandidate && (attachedHead || !semanticBar)
                    && FiniteBarlineEvidence.detachedRule(labels, gray, width, height, x, rows, gap, shift)) {
                columns.set(x - left - 1);
                continue;
            }
            if (gray != null && semanticBar && !attachedHead
                    && FiniteBarlineEvidence.beamedLedgerStem(gray, width, height, x, rows, gap, shift)) continue;
            if ((!semanticBar || attachedHead)
                    && MultiMeasureRestDetector.afterWideRestBar(gray, width, height, x, rows, gap, shift)) {
                columns.set(x - left - 1);
                continue;
            }
            if (!semanticBar) continue;
            if (attachedHead) {
                if (rawColumn < 0) continue;
                // Only an otherwise vetoed bar needs printed repeat evidence.
                if (repeatColumns == null)
                    repeatColumns = PrintedRepeatGlyphs.provedColumns(
                            gray, width, height, seedRows[0], seedRows[4], gap);
                if (!repeatColumns.get(rawColumn)) continue;
            }
            columns.set(x - left - 1);
        }
        for (float repeat : PrintedRepeatGlyphs.sharedRepeatCenters(
                gray, width, height, seedRows[0], seedRows[4], gap)) {
            int x = Math.round(repeat);
            if (x > left && x < right) columns.set(x - left - 1);
        }
        return columns;
    }

    private static final java.lang.invoke.VarHandle LABEL_WORDS =
            java.lang.invoke.MethodHandles.byteArrayViewVarHandle(
                    long[].class, java.nio.ByteOrder.LITTLE_ENDIAN);
    private static final long LABEL_LOW_BITS = 0x7f7f7f7f7f7f7f7fL;

    private static long zeroLabelBytes(long mismatch) {
        return ~(((mismatch & LABEL_LOW_BITS) + LABEL_LOW_BITS) | mismatch | LABEL_LOW_BITS);
    }

    static long staffLabelBits(byte[] labels, int at) {
        return zeroLabelBytes((long) LABEL_WORDS.get(labels, at) ^ (STAFF * 0x0101010101010101L));
    }

    private static long verticalInkBits(byte[] labels, int row, int x) {
        // Stem/rest (1) and symbol (5) differ only in bit 2.
        long labels8 = (long) LABEL_WORDS.get(labels, row + x);
        return zeroLabelBytes((labels8 & 0xfbfbfbfbfbfbfbfbL) ^ 0x0101010101010101L);
    }

    /** Keep a small row-major window for the non-horizontal case. Each center
     * still owns its own rounded vertical interval, even at block seams. */
    static final class BarlineWindow {
        static final int SIZE = 64;
        final int[] top = new int[SIZE], bottom = new int[SIZE], coverage = new int[SIZE];
        final int[][] frames;

        BarlineWindow(boolean curved) {
            frames = curved ? new int[SIZE][5] : null;
        }

        void read(byte[] labels, int width, int height, int[] seedRows, float gap, int start,
                int last, float slope, StaffPitchTrack track) {
            int firstRow = height, lastRow = -1;
            int count = Math.min(SIZE, last - start + 1);
            for (int i = 0; i < count; i++) {
                int x = start + i;
                float shift = slope * (x - width * .5f);
                int[] rows = seedRows;
                if (track != null) {
                    float[] physical = track.at(x);
                    rows = frames[i];
                    for (int line = 0; line < 5; line++)
                        rows[line] = Math.round(physical[0] - (4 - line) * physical[1] - shift);
                }
                top[i] = Math.max(0, Math.round(rows[0] + shift - gap * .25f));
                bottom[i] = Math.min(height - 1, Math.round(rows[4] + shift + gap * .25f));
                firstRow = Math.min(firstRow, top[i]);
                lastRow = Math.max(lastRow, bottom[i]);
                coverage[i] = 0;
            }
            int scanRight = Math.min(width - 1, start + count);
            for (int y = firstRow; y <= lastRow; y++) {
                int row = y * width, next = 0, x = start - 1;
                for (; x <= scanRight - Long.BYTES + 1; x += Long.BYTES) {
                    for (long hits = verticalInkBits(labels, row, x); hits != 0; hits &= hits - 1) {
                        int hit = x + Long.numberOfTrailingZeros(hits) / Byte.SIZE;
                        next = cover(next, hit - start, count, y);
                    }
                }
                for (; x <= scanRight; x++) {
                    if (isVerticalInk(labels[row + x])) next = cover(next, x - start, count, y);
                }
            }
        }

        private int cover(int next, int hit, int count, int y) {
            int end = Math.min(count, hit + 2);
            for (int i = Math.max(next, hit - 1); i < end; i++)
                if (y >= top[i] && y <= bottom[i]) coverage[i]++;
            return end;
        }
    }

    private static int[] flatBarlineCoverage(
            byte[] labels, int width, int height, int[] rows, float gap, int left, int right) {
        int[] covered = new int[right - left + 1];
        int top = Math.max(0, Math.round(rows[0] - gap * .25f));
        int bottom = Math.min(height - 1, Math.round(rows[4] + gap * .25f));
        int scanRight = Math.min(width - 1, right + 1);
        for (int y = top; y <= bottom; y++) {
            int row = y * width;
            int lastCovered = left;
            int x = left;
            for (; x <= scanRight - 7; x += 8) {
                long hits = verticalInkBits(labels, row, x);
                while (hits != 0) {
                    int pos = x + (Long.numberOfTrailingZeros(hits) >>> 3);
                    lastCovered = coverBarlineNeighbors(covered, left, right, lastCovered, pos);
                    hits &= hits - 1;
                }
            }
            for (; x <= scanRight; x++) {
                if (!isVerticalInk(labels[row + x])) continue;
                lastCovered = coverBarlineNeighbors(covered, left, right, lastCovered, x);
            }
        }
        return covered;
    }

    private static int coverBarlineNeighbors(int[] covered, int left, int right, int last, int x) {
        // One ink pixel covers three candidate centers. Count overlaps once per row.
        int end = Math.min(right, x + 1);
        for (int center = Math.max(last + 1, x - 1); center <= end; center++) covered[center - left]++;
        return end;
    }

    static boolean isVerticalInk(byte label) {
        return label == STEM_OR_REST || label == SYMBOL;
    }

    /** Check the attached head at the solid part of the same antialiased shaft. */
    private static boolean headTouchesPrintedStroke(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int x,
            int top,
            int bottom,
            int[] rows,
            float gap,
            float shift) {
        if (headTouchesColumn(labels, gray, width, height, x, top, bottom, rows, gap, shift))
            return true;
        for (int side = -1; side <= 1; side += 2) {
            for (int offset = 1; offset <= 2; offset++) {
                int axis = x + side * offset;
                if (axis < 0 || axis >= width) break;
                int joined = 0;
                // Staff-line crossings join unrelated strokes. Sample the centers of the spaces.
                for (int line = 1; line < rows.length; line++) {
                    int y = Math.round((rows[line - 1] + rows[line]) * .5f + shift);
                    if (y < 0 || y >= height) continue;
                    boolean continuous = true;
                    for (int step = 0; step <= offset; step++) {
                        if ((gray[y * width + x + side * step] & 255) > RAW_BARLINE_DARK) {
                            continuous = false;
                            break;
                        }
                    }
                    if (continuous) joined++;
                }
                if (joined < 3) break;
                if (headTouchesColumn(
                        labels, gray, width, height, axis, top, bottom, rows, gap, shift, 0))
                    return true;
            }
        }
        return false;
    }

    /** Dense engraving can put an unrelated head inside the old broad stem-veto box.
     * Require an actual ink connection, ignoring the staff lines that join everything. */
    static boolean headTouchesColumn(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int x,
            int top,
            int bottom,
            int[] rows,
            float gap,
            float shift) {
        return headTouchesColumn(labels, gray, width, height, x, top, bottom, rows, gap, shift, 2);
    }

    private static boolean headTouchesColumn(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int x,
            int top,
            int bottom,
            int[] rows,
            float gap,
            float shift,
            int originRadius) {
        float[] printedRows = FiniteBarlineEvidence.connectionStaffRows(gray, width, height, x, rows, gap, shift, false);
        float[] roundedRows =
                printedRows == null
                        ? FiniteBarlineEvidence.connectionStaffRows(gray, width, height, x, rows, gap, shift, true)
                        : null;
        java.util.Map<Integer, Boolean> separatedHeads = new java.util.HashMap<>();
        boolean verifiedPrintedRows = printedRows != null;
        if (printedRows == null) {
            printedRows = new float[5];
            for (int line = 0; line < 5; line++) printedRows[line] = rows[line] + shift;
        }
        Boolean isolatedRule = null;
        for (int y = Math.max(0, top); y <= Math.min(height - 1, bottom); y++) {
            float nearestRule = Float.POSITIVE_INFINITY;
            for (float row : printedRows) nearestRule = Math.min(nearestRule, Math.abs(y - row));
            if (nearestRule <= Math.max(1, gap * .14f)) continue;
            // A verified printed rule has an antialiased fringe. It can join a
            // nearby head to a real bar, but a head on the bar itself still owns
            // its stem even within that fringe.
            boolean fringe = verifiedPrintedRows && nearestRule <= Math.max(1, gap * .25f);
            // Semantic candidates include the two-pixel halo around a thin column.
            // Start from each real column, or its white halo falsely looks disconnected.
            for (int origin = x - originRadius; origin <= x + originRadius; origin++)
                for (int direction : new int[] {-1, 1})
                    for (int distance = 0; distance <= gap * .88f; distance++) {
                        int xx = origin + direction * distance;
                        if (xx < 0
                                || xx >= width
                                || (gray[y * width + xx] & 255) > RAW_BARLINE_DARK) break;
                        if (labels[y * width + xx] == NOTEHEAD
                                && (!fringe || Math.abs(xx - x) <= Math.max(2, gap * .2f))) {
                            // A ledger note may touch its own rule near the bar's column.
                            // Its row cannot claim a separately printed staff-height shaft.
                            if (y < printedRows[0] || y > printedRows[4]) {
                                if (isolatedRule == null)
                                    isolatedRule = FiniteBarlineEvidence.isolatedFullHeightRule(
                                            gray, width, height, x, rows, gap, shift);
                                if (isolatedRule) continue;
                            }
                            // A lone mask pixel cannot own an optically isolated printed rule.
                            if (!hasNeighboringHeadPixel(labels, width, height, xx, y)) {
                                if (isolatedRule == null)
                                    isolatedRule = FiniteBarlineEvidence.isolatedFullHeightRule(
                                            gray, width, height, x, rows, gap, shift);
                                if (isolatedRule) continue;
                            }
                            boolean roundedRule = false;
                            if (roundedRows != null)
                                for (float row : roundedRows)
                                    roundedRule |= Math.abs(y - row) <= Math.max(1, gap * .25f);
                            if (roundedRule
                                    && FiniteBarlineEvidence.isolatedFullHeightRule(
                                            gray, width, height, x, rows, gap, shift)
                                    && BarlineHeadOwnership.separatedRuleHead(
                                            labels,
                                            gray,
                                            width,
                                            height,
                                            x,
                                            xx,
                                            y,
                                            gap,
                                            separatedHeads)) continue;
                            return true;
                        }
                    }
        }
        return false;
    }

    private static boolean hasNeighboringHeadPixel(byte[] labels, int width, int height, int x, int y) {
        for (int yy = Math.max(0, y - 1); yy <= Math.min(height - 1, y + 1); yy++)
            for (int xx = Math.max(0, x - 1); xx <= Math.min(width - 1, x + 1); xx++)
                if ((xx != x || yy != y) && labels[yy * width + xx] == NOTEHEAD) return true;
        return false;
    }

    /** Correct a local staff offset only when all five parallel printed rules support it. */
    private static int printedRuleOffset(
            byte[] gray, int width, int height, int centerX, int[] rows, float gap, float shift) {
        int reach = Math.max(8, Math.round(gap * 3)), skip = Math.max(2, Math.round(gap * .6f));
        int separation = Math.max(2, Math.round(gap * .35f)),
                radius = Math.max(1, Math.round(gap * .08f));
        int search = Math.max(1, Math.round(gap * 1.3f)), best = 0;
        int left = Math.max(0, centerX - reach), right = Math.min(width - 1, centerX + reach);
        int leftEnd = Math.min(right, centerX - skip), rightStart = Math.max(left, centerX + skip);
        int samples = Math.max(0, leftEnd - left + 1) + Math.max(0, right - rightStart + 1);
        if (samples == 0) return 0;
        int required = (int) ((11L * samples + 19) / 20);
        int[] centers = new int[5];
        int minimumRow = height, maximumRow = -1;
        for (int line = 0; line < centers.length; line++) {
            centers[line] = Math.round(rows[line] + shift);
            minimumRow = Math.min(minimumRow, centers[line]);
            maximumRow = Math.max(maximumRow, centers[line]);
        }
        int cacheStart = Math.max(0, minimumRow - search);
        int cacheEnd = Math.min(height - 1, maximumRow + search);
        int cacheLength = cacheEnd - cacheStart + 1;
        int[] rowCounts = cacheLength > 0 && cacheLength <= 1024 ? new int[cacheLength] : null;
        int separationPixels = separation * width;
        double bestScore = -1;
        for (int delta = -search; delta <= search; delta++) {
            double minimum = 1, total = 0;
            for (int line = 0; line < 5; line++) {
                int y = centers[line] + delta;
                if (y - separation - radius < 0 || y + separation + radius >= height) {
                    minimum = 0;
                    break;
                }
                int ink = rowCounts == null ? -1 : rowCounts[y - cacheStart] - 1;
                if (ink < 0) {
                    ink = printedRuleCoverage(gray, width, (y - radius) * width,
                            (y + radius) * width, separationPixels, left, leftEnd,
                            rightStart, right, samples - required);
                    if (rowCounts != null) rowCounts[y - cacheStart] = ink + 1;
                }
                double coverage = ink / (double) samples;
                minimum = Math.min(minimum, coverage);
                // A later line cannot raise the minimum coverage of this candidate.
                if (minimum < .55) break;
                total += coverage;
            }
            if (minimum < .55) continue;
            double score = minimum * 2 + total / 5 - Math.abs(delta) * .003;
            if (score > bestScore) {
                bestScore = score;
                best = delta;
            }
        }
        return best;
    }

    private static int printedRuleCoverage(
            byte[] gray, int width, int firstRow, int lastRow, int separation,
            int left, int leftEnd, int rightStart, int right, int misses) {
        int ink = 0;
        for (int x = left <= leftEnd ? left : rightStart; x <= right; x++) {
            if (x == leftEnd + 1 && x < rightStart) x = rightStart;
            if (x > right) break;
            boolean found = false;
            for (int at = firstRow + x, end = lastRow + x; at <= end; at += width) {
                int value = gray[at] & 255;
                if (value <= 235
                        && (gray[at - separation] & 255) + (gray[at + separation] & 255)
                                >= (value + 20) * 2) {
                    found = true;
                    break;
                }
            }
            if (found) ink++;
            else if (--misses < 0) return 0;
        }
        return ink;
    }

    /** A note stem can be tall in the semantic mask, but unlike a barline it does not form a
     * nearly continuous raw-ink path through both outer staff lines. */
    private static boolean rawBarlineSpansStaff(
            byte[] gray,
            int width,
            int height,
            int centerX,
            int[] rows,
            float gap,
            float shift,
            float slope) {
        return rawBarlineColumn(gray, width, height, centerX, rows, gap, shift, slope)
                != Integer.MIN_VALUE;
    }

    private static int rawBarlineColumn(
            byte[] gray,
            int width,
            int height,
            int centerX,
            int[] rows,
            float gap,
            float shift,
            float slope) {
        return rawBarlineColumn(
                gray, width, height, centerX, rows, gap, shift, slope, RAW_BARLINE_DARK);
    }

    private static int rawBarlineColumn(
            byte[] gray,
            int width,
            int height,
            int centerX,
            int[] rows,
            float gap,
            float shift,
            float slope,
            int inkLimit) {
        return rawBarlineColumn(
                gray, width, height, centerX, rows, gap, shift, slope, inkLimit, 12);
    }

    private static int rawBarlineColumn(
            byte[] gray,
            int width,
            int height,
            int centerX,
            int[] rows,
            float gap,
            float shift,
            float slope,
            int inkLimit,
            int contrast) {
        return rawBarlineColumn(gray, width, height, centerX, rows, gap, shift, slope, inkLimit, contrast, null);
    }

    /** Local to one staff scan. Equal outgoing and incoming samples preserve the row percentile. */
    private static final class PaperWindow {
        int left, right, top;
        int[] tones, cutoffs, histogram;
    }

    private static int rawBarlineColumn(
            byte[] gray,
            int width,
            int height,
            int centerX,
            int[] rows,
            float gap,
            float shift,
            float slope,
            int inkLimit,
            int contrast, PaperWindow previous) {
        shift += printedRuleOffset(gray, width, height, centerX, rows, gap, shift);
        float[] physicalRows = new float[5];
        for (int i = 0; i < 5; i++) physicalRows[i] = rows[i] + shift;
        int top = Math.max(0, Math.round(rows[0] + shift - gap * .12f));
        int bottom = Math.min(height - 1, Math.round(rows[4] + shift + gap * .12f));
        if (bottom <= top) return Integer.MIN_VALUE;
        // Gray paper must not supply the missing parts of a rest's vertical stroke.
        int rowCount = bottom - top + 1;
        int[] inkCutoff = previous != null && previous.cutoffs != null && previous.cutoffs.length == rowCount
                ? previous.cutoffs : new int[rowCount];
        // With matching row bounds each old tone is consumed before its slot is updated.
        int[] paperTones = previous != null && previous.tones != null
                && previous.top == top && previous.tones.length == rowCount
                ? previous.tones : new int[rowCount];
        int surround = Math.max(4, Math.round(gap * 2));
        int left = Math.max(0, centerX - surround), right = Math.min(width - 1, centerX + surround);
        int step = previous == null ? 0 : left - previous.left;
        boolean nearby = previous != null && previous.tones != null && step >= 0 && step <= 4
                && right - previous.right == step && step <= right - left + 1;
        int[] tones = previous == null ? null : previous.histogram;
        for (int y = top; y <= bottom; y++) {
            int row = y * width;
            if (nearby && y >= previous.top && y - previous.top < previous.tones.length) {
                int previousPaper = previous.tones[y - previous.top];
                int matched = 0;
                while (matched < step) {
                    int outgoing = gray[row + previous.left + matched] & 255;
                    int incoming = gray[row + previous.right + 1 + matched] & 255;
                    // The percentile is unchanged when both rank partitions retain their sizes.
                    if (outgoing != incoming
                            && Integer.compare(outgoing, previousPaper) != Integer.compare(incoming, previousPaper))
                        break;
                    matched++;
                }
                if (matched == step) {
                    paperTones[y - top] = previousPaper;
                    continue;
                }
            }
            if (tones == null) tones = new int[256];
            else java.util.Arrays.fill(tones, 0);
            int count = 0;
            for (int x = left; x <= right; x++) {
                tones[gray[row + x] & 255]++;
                count++;
            }
            // The 75th percentile is floor(count / 4) samples down from the brightest.
            // Paper is usually near white, so scan the short end of the histogram.
            int paper = 255, above = count / 4;
            if (count > 0) {
                while (above >= tones[paper] && paper > 0) above -= tones[paper--];
            }
            paperTones[y - top] = paper;
        }
        if (previous != null) {
            previous.top = top;
            previous.left = left;
            previous.right = right;
            previous.tones = paperTones;
            previous.cutoffs = inkCutoff;
            previous.histogram = tones;
        }
        // On an exact staff-rule row, all horizontal samples can be ink. Include
        // neighboring paper rows so the rule does not break a genuine barline.
        int paperRadius = Math.max(1, Math.round(gap * .4f));
        for (int i = 0; i < inkCutoff.length; i++) {
            int paper = 0;
            for (int j = Math.max(0, i - paperRadius);
                    j <= Math.min(paperTones.length - 1, i + paperRadius);
                    j++) paper = Math.max(paper, paperTones[j]);
            inkCutoff[i] = Math.min(inkLimit, Math.max(0, paper - contrast));
        }
        int darkRows = 0, longest = 0, current = 0;
        boolean touchesTop = false, touchesBottom = false;
        int edgeBand = Math.max(2, Math.round(gap * .34f));
        for (int y = top; y <= bottom; y++) {
            boolean dark = false;
            for (int x = Math.max(0, centerX - 2); x <= Math.min(width - 1, centerX + 2); x++)
                if ((gray[y * width + x] & 0xff) <= inkCutoff[y - top]) {
                    dark = true;
                    break;
                }
            if (dark) {
                darkRows++;
                current++;
                longest = Math.max(longest, current);
                if (y <= top + edgeBand) touchesTop = true;
                if (y >= bottom - edgeBand) touchesBottom = true;
            } else current = 0;
        }
        int span = bottom - top + 1;
        // Sparse scan-row breaks can divide a nearly complete bar into two runs.
        // Only dense endpoint-to-endpoint ink may reach the unchanged fixed-axis,
        // every-space, branch, counter and oscillation proofs without one long run.
        if (!(touchesTop
                && touchesBottom
                && darkRows >= span * .68f
                && (longest >= span * .48f || darkRows >= span * .90f))) return Integer.MIN_VALUE;
        // A rest plus the five horizontal staff lines can satisfy the aggregate
        // coverage test while leaving an entire staff space empty. A barline
        // must also cross each of the four spaces between those lines. Ignore
        // the horizontal lines themselves so they cannot supply that evidence.
        // Test fixed perpendicular and upright axes: book shear can tilt the
        // staff while leaving its barlines vertical. Each axis must independently
        // cross all four spaces; never follow a different dark pixel on each row.
        // Choosing a different dark pixel on every row follows the diagonal stem
        // of a multi-flag rest and can incorrectly make it look like a barline.
        int lineMargin = Math.max(1, Math.round(gap * .14f));
        for (float ruleSlope : slope == 0f ? new float[] {0f} : new float[] {slope, 0f}) {
            for (int origin = centerX - 2; origin <= centerX + 2; origin++) {
                int covered = 0, sampled = 0, branched = 0, widthSamples = 0;
                boolean everySpace = true;
                for (int line = 0; line < 4; line++) {
                    int start = Math.max(0, Math.round(rows[line] + shift) + lineMargin + 1);
                    int end =
                            Math.min(
                                    height - 1,
                                    Math.round(rows[line + 1] + shift) - lineMargin - 1);
                    int spaceCovered = 0;
                    for (int y = start; y <= end; y++) {
                        boolean awayFromRule =
                                y - (rows[line] + shift) > gap * .29f
                                        && rows[line + 1] + shift - y > gap * .29f;
                        if (awayFromRule) widthSamples++;
                        int x = Math.round(origin - ruleSlope * (y - (top + bottom) * .5f));
                        if (x >= 0
                                && x < width
                                && (gray[y * width + x] & 0xff) <= inkCutoff[y - top]) {
                            spaceCovered++;
                            if (!awayFromRule) continue;
                            int reach = Math.max(3, Math.round(gap * .65f));
                            // Estimate the adjacent paper tone. Dark paper must not
                            // turn every thin line into a page-wide branch.
                            int paper = 0;
                            for (int dx = -surround; dx <= surround; dx++)
                                if (x + dx >= 0 && x + dx < width)
                                    paper = Math.max(paper, gray[y * width + x + dx] & 255);
                            int branchDark = Math.min(RAW_BARLINE_DARK, Math.max(0, paper - 25));
                            for (int direction = -1; direction <= 1; direction += 2) {
                                int distance = 1;
                                while (distance <= reach
                                        && x + direction * distance >= 0
                                        && x + direction * distance < width
                                        && (gray[y * width + x + direction * distance] & 0xff)
                                                <= branchDark) distance++;
                                if (distance > reach) {
                                    branched++;
                                    break;
                                }
                            }
                        }
                    }
                    int samples = Math.max(0, end - start + 1);
                    covered += spaceCovered;
                    sampled += samples;
                    if (spaceCovered < samples * .55f) everySpace = false;
                }
                // Stacked meter digits can contain one continuous vertical stroke. Their
                // wide branches occupy many staff-space rows; a thin bar may intersect
                // an occasional beam or slur, but does not have that repeated width.
                if (sampled > 0
                        && everySpace
                        && covered >= sampled * .90f
                        && (branched <= widthSamples * .35f
                                || ruleSlope == 0f && covered == sampled
                                        && branched <= widthSamples * .42f
                                        && finiteRuleBetweenTieBands(
                                                gray, width, height, origin, physicalRows, gap))
                        && !FiniteBarlineEvidence.oscillatingVerticalStroke(
                                gray, width, height, origin, rows, gap, shift, ruleSlope, top,
                                inkCutoff)) {
                    // Meter counters can veto any otherwise valid orientation at this column.
                    boolean meterDigit =
                            (RoundedMeterCounters.matches(gray, width, height, centerX, top, bottom, gap)
                                            && !BarlineCounterWallInk.completeCounterRulePair(
                                                    gray, width, height, centerX, top, bottom, gap, physicalRows))
                                    || stackedFourCounters(gray, width, height, centerX, top, bottom, gap)
                                    || (StaffMeterCounterInk.threeOverFourCounters(gray, width, height, centerX, top, bottom, gap)
                                            && !ParallelStaffRules.proved(
                                                    gray, width, height, centerX, top, bottom, gap, physicalRows));
                    return meterDigit ? Integer.MIN_VALUE : origin;
                }
            }
        }
        return Integer.MIN_VALUE;
    }

    /** A finite rule can carry two short bilateral branches where a tied dyad crosses it. */
    private static boolean finiteRuleBetweenTieBands(
            byte[] gray, int width, int height, int x, float[] rows, float gap) {
        int top = Math.round(rows[0]), bottom = Math.round(rows[4]);
        int reach = Math.max(4, Math.round(gap * .58f));
        int tail = Math.max(2, Math.round(gap * .23f));
        int maxBand = Math.max(2, Math.round(gap * .41f));
        if (x < reach || x + reach >= width || top <= tail || bottom + tail >= height - 1
                || FiniteBarlineEvidence.ruleTail(gray, width, x, top, -1, tail) > tail
                || FiniteBarlineEvidence.ruleTail(gray, width, x, bottom, 1, tail) > tail) return false;

        int bands = 0, previousEnd = -1, start = -1, bilateral = 0;
        for (int y = top; y <= bottom; y++) {
            int row = y * width;
            if ((gray[row + x] & 255) >= 150) return false;
            boolean onRule = false;
            for (float rule : rows) if (Math.abs(y - rule) <= Math.max(1, gap * .18f)) onRule = true;
            boolean left = false, right = false;
            if (!onRule) {
                left = (gray[row + x - reach] & 255) < 150;
                right = (gray[row + x + reach] & 255) < 150;
                for (int d = 1; d < reach && (left || right); d++) {
                    left &= (gray[row + x - d] & 255) < 150;
                    right &= (gray[row + x + d] & 255) < 150;
                }
            }
            if (left || right) {
                if (start < 0) start = y;
                if (left && right) bilateral++;
                continue;
            }
            if (start < 0) continue;
            if (++bands > 2 || bilateral < 2 || y - start > maxBand
                    || previousEnd >= 0 && start - previousEnd < gap * 1.3f) return false;
            previousEnd = y;
            start = -1;
            bilateral = 0;
        }
        return bands == 2;
    }

    /** A wide beam may overlay the lowest rule, lending a detached rest stroke a false endpoint. */
    private static boolean disconnectedBeamFoot(
            byte[] gray, int width, int height, int x, int[] rows, float gap, float shift) {
        int radius = Math.max(6, Math.round(gap));
        int bottom = Math.round(rows[4] + shift);
        int previous = Math.round(rows[3] + shift);
        if (gap < 8 || x - radius < 0 || x + radius >= width
                || previous < 0 || bottom >= height) return false;
        int blank = 0, beam = 0;
        int interior = Math.max(2, Math.round(gap * .22f));
        for (int y = previous + interior; y < bottom; y++) {
            int start = y * width + x;
            boolean paper = true;
            for (int dx = -2; dx <= 2; dx++)
                if ((gray[start + dx] & 255) < 220) paper = false;
            if (paper) blank++;
            else if (blank < 2) blank = 0;
            if (blank < 2) continue;
            boolean solid = true;
            for (int dx = -radius; dx <= radius; dx++)
                if ((gray[start + dx] & 255) > 105) solid = false;
            if (solid) {
                if (++beam >= 3 && y <= bottom - interior) return true;
            } else beam = 0;
        }
        return false;
    }

    /** A thick arpeggio can have a straight overlapping core; its ink edges still oscillate.
     * Ignore staff-rule rows and require repeated reversals, not one beam/head intersection.
     * The axis follows the tested bar slope, so a straight tilted rule is not a wave. */
    /** A quantized thick wave can hide in its center while both ink edges still turn. */
    static final class StrokeEdgeTurns {
        double extreme = Double.NaN,
                minimum = Double.POSITIVE_INFINITY,
                maximum = Double.NEGATIVE_INFINITY;
        int direction, turns;

        void add(double value, double excursion) {
            minimum = Math.min(minimum, value);
            maximum = Math.max(maximum, value);
            if (Double.isNaN(extreme)) {
                extreme = value;
                return;
            }
            if (direction == 0) {
                if (Math.abs(value - extreme) >= excursion) {
                    direction = value > extreme ? 1 : -1;
                    extreme = value;
                }
            } else if (direction * (value - extreme) >= 0) extreme = value;
            else if (Math.abs(value - extreme) >= excursion) {
                turns++;
                direction = -direction;
                extreme = value;
            }
        }

        boolean repeated(float gap, double amplitude) {
            return turns >= 4 && maximum - minimum >= gap * amplitude;
        }
    }

    /** A stacked pair of fours can have a continuous right stroke. Its two
     * aligned triangular counters are stronger evidence than that stroke. */
    static boolean stackedFourCounters(
            byte[] gray, int width, int height, int column, int top, int bottom, float gap) {
        var counters = StaffMeterCounterInk.triangularStaffCounters(gray, width, height, column, top, bottom, gap);
        if (counters.size() != 2) return false;
        float[] a = counters.get(0), b = counters.get(1);
        return Math.abs(a[0] - b[0]) <= gap * .25f
                && b[1] - a[1] >= gap * 1.65f
                && b[1] - a[1] <= gap * 2.35f
                && a[1] < (top + bottom) * .5f - gap * .2f
                && b[1] > (top + bottom) * .5f + gap * .2f;
    }

    static boolean stackedFourMeterCounters(
            byte[] gray, int width, int height, int column, int top, int bottom, float gap) {
        var counters =
                StaffMeterCounterInk.triangularStaffCounters(gray, width, height, column, top, bottom, gap, false, true);
        if (counters.size() != 2) return false;
        float[] a = counters.get(0), b = counters.get(1);
        return Math.abs(a[0] - b[0]) <= gap * .25f
                && b[1] - a[1] >= gap * 1.65f
                && b[1] - a[1] <= gap * 2.35f
                && a[1] < (top + bottom) * .5f - gap * .2f
                && b[1] > (top + bottom) * .5f + gap * .2f;
    }

    static int countLabel(
            byte[] labels,
            int width,
            int height,
            byte wanted,
            int left,
            int right,
            int top,
            int bottom) {
        int count = 0;
        for (int y = Math.max(0, top); y <= Math.min(height - 1, bottom); y++)
            for (int x = Math.max(0, left); x <= Math.min(width - 1, right); x++)
                if (labels[y * width + x] == wanted) count++;
        return count;
    }


    /** Additional authority is confined to two complete actual staves and a continuous common rule. */
    private static void recoverIndependentGrandStaffBars(
            List<SystemRun> systems, byte[] labels, byte[] gray, int width, int height) {
        if (gray == null) return;
        recoverIndependentGrandStaffBars(systems, labels, gray, width, height, new GrandBarWork());
    }

    private static void recoverIndependentGrandStaffBars(
            List<SystemRun> systems,
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            GrandBarWork work) {
        if (gray == null) return;
        for (int systemIndex = 0; systemIndex < systems.size(); systemIndex++) {
            if (!work.pay(64, 0)) return;
            SystemRun system = systems.get(systemIndex);
            if (system.members.size() != 2) continue;
            StaffRun upper = system.members.get(0), lower = system.members.get(1);
            float gap = upper.gap;
            float slope = Math.max(Math.abs(upper.slope), Math.abs(lower.slope));
            boolean projected = slope > .002f;
            if (gap < 8
                    || gap > 32
                    || Math.abs(lower.gap - gap) > gap * .2f
                    || lower.bottom - upper.top < gap * 6
                    || lower.bottom - upper.top > gap * 22
                    || slope > .025f
                    || projected && Math.abs(upper.slope - lower.slope) > .007f) continue;
            int left = Math.max(upper.left, lower.left), right = Math.min(upper.right, lower.right);
            // Both shafts of a repeat are one boundary. Keep the same minimum spacing as
            // ordinary cuts when this projected pass supplies a previously missing rule.
            float separation = projected ? MeasureBoundaryColumns.minimumMeasureGap(width, gap) : gap * .7f;
            for (int x = left + Math.round(gap * 2); x < right - gap * 2; x++) {
                if (!work.pay(
                        32L * (lower.bottom - upper.top + 1) + system.boundaries.size() * 3L + 32,
                        0)) return;
                boolean existing = false;
                for (int boundaryIndex = 0;
                        boundaryIndex < system.boundaries.size();
                        boundaryIndex++)
                    existing |= Math.abs(system.boundaries.get(boundaryIndex) - x) < separation;
                if (existing) continue;
                float upperShift = projected ? upper.slope * (x - width * .5f) : 0f;
                float lowerShift = projected ? lower.slope * (x - width * .5f) : 0f;
                if (!grandSemanticRule(labels, width, x, upper, upperShift, height)
                        || !grandSemanticRule(labels, width, x, lower, lowerShift, height)) continue;
                int inset = projected ? Math.max(1, Math.round(gap * .25f)) : 0;
                int first = Math.max(0, Math.round(upper.top + upperShift) + inset);
                int last = Math.min(height - 1, Math.round(lower.bottom + lowerShift) - inset);
                int dark = 0, white = 0, longest = 0;
                for (int y = first; y <= last; y++) {
                    if ((gray[y * width + x] & 255) < 165) {
                        dark++;
                        white = 0;
                    } else {
                        longest = Math.max(longest, ++white);
                    }
                }
                if (longest > (projected ? 2 : 1) || dark < (last - first + 1) * .94f) continue;
                // Reserve the complete bounded rule/head proof before calling its existing readers.
                float ruleGap = Math.max(gap, lower.gap);
                long ruleWork =
                        2L
                                * 5
                                * (2 * (long) Math.ceil(ruleGap * .32f) + 3)
                                * ((long) Math.ceil(ruleGap * 2) + 1)
                                * 8;
                long axisWork =
                        (long) (lower.bottom - upper.top + 1)
                                * (32 + 4 * (long) Math.ceil(gap * .6f));
                if (!work.pay(ruleWork + axisWork, 512)) return;
                int[] u = new int[5], l = new int[5];
                for (int i = 0; i < 5; i++) {
                    u[i] = Math.round(upper.top + i * gap);
                    l[i] = Math.round(lower.top + i * lower.gap);
                }
                float[] upperRows = FiniteBarlineEvidence.connectionStaffRows(gray, width, height, x, u, gap, upperShift),
                        lowerRows = FiniteBarlineEvidence.connectionStaffRows(gray, width, height, x, l, lower.gap, lowerShift);
                if (upperRows == null || lowerRows == null) continue;
                if (projected) {
                    if (!finiteProjectedGrandBar(gray, width, height, x, gap, upperRows, lowerRows)
                            && !FiniteBarlineEvidence.provesBoldSharedRule(gray, width, height, x, gap, upperRows, lowerRows)
                            && !(finiteProjectedDoubleBar(gray, width, height, x, gap, upper.slope,
                                            upperRows, lowerRows, work)
                                    && GrandStaffBarlineInk.grandOffAxisHeads(labels, gray, width, height, x,
                                            Math.round(upperRows[0]), Math.round(lowerRows[4]),
                                            gap, work, upperRows, lowerRows))) continue;
                } else if (GrandStaffBarlineInk.grandThinAxis(
                        gray, width, x, upper.top, lower.bottom, gap, upperRows, lowerRows)) {
                    if (!GrandStaffBarlineInk.grandOffAxisHeads(
                            labels,
                            gray,
                            width,
                            height,
                            x,
                            upper.top,
                            lower.bottom,
                            gap,
                            work,
                            upperRows,
                            lowerRows)) continue;
                } else if (!GrandStaffBarlineInk.grandHeadContactAxis(
                        labels,
                        gray,
                        width,
                        height,
                        x,
                        upper.top,
                        lower.bottom,
                        gap,
                        work,
                        upperRows,
                        lowerRows)) continue;
                long count = system.boundaries.size() + 1L;
                if (!work.pay(count * count * 16 + 64, count * 32 + 256)) return;
                List<Integer> added = new ArrayList<>(system.boundaries);
                added.add(x);
                added.sort(Integer::compare);
                system.boundaries = added;
            }
        }
    }

    /** A dark, thin system rule can disappear from one staff's column votes.
     * Check wide, unsplit spans after standard bar recovery and retain existing cuts. */
    private static void recoverThinJoinedBars(
            List<SystemRun> systems, byte[] labels, byte[] gray, byte[] source, int width, int height) {
        if (gray == null || source == null || source.length != gray.length) return;
        var work = new GrandBarWork(4_000_000, 100_000);
        for (var system : systems) {
            if (system.members.size() != 2) continue;
            var upper = system.firstStaff;
            var lower = system.lastStaff;
            float gap = system.gap;
            int depth = lower.bottom - upper.top;
            if (gap < 5 || gap > 16 || depth < gap * 10 || depth > gap * 22
                    || Math.abs(upper.gap - lower.gap) > gap * .2f
                    || Math.max(Math.abs(upper.slope), Math.abs(lower.slope)) > .008f) continue;
            int separation = Math.max(MeasureBoundaryColumns.minimumMeasureGap(width, gap), Math.round(gap * 6));
            var cuts = system.boundaries;
            for (int i = 1; i < cuts.size() && cuts.size() < 32; i++) {
                int left = cuts.get(i - 1), right = cuts.get(i);
                if (left < 0 || right >= width || right - left < gap * 22) continue;
                for (int x = left + separation; x < right - separation; x++) {
                    if (!work.pay(12, 0)) return;
                    int upperOffset = Math.round(upper.slope * (x - width * .5f));
                    int lowerOffset = Math.round(lower.slope * (x - width * .5f));
                    int top = upper.top + upperOffset, bottom = lower.bottom + lowerOffset;
                    int from = upper.bottom + upperOffset, to = lower.top + lowerOffset;
                    if (top < 3 || bottom + 3 >= height || to - from < gap * 3
                            || labels[((from + to) / 2) * width + x] != STEM_OR_REST)
                        continue;
                    if (!work.pay(16L * depth, 0)) return;
                    if (!compactBarAxis(labels, gray, source, width, x, top, from, to, bottom)) continue;
                    if (!work.pay(7000 + 192L * depth, 2304)) return;
                    if (!clearJoinedAxis(labels, gray, source, width, x, top, from, to, bottom)) continue;
                    int ruleInk = gap < 8 ? 195 : 170;
                    if (!horizontalStaffBeside(gray, width, height, x, upper.top,
                                    upper.gap, upper.slope, upper.track, ruleInk, 3)
                            || !horizontalStaffBeside(gray, width, height, x, lower.top,
                                    lower.gap, lower.slope, lower.track, ruleInk, 3)) continue;
                    if (cuts == system.boundaries) cuts = new ArrayList<>(cuts);
                    cuts.add(i, x);
                    break;
                }
            }
            system.boundaries = cuts;
        }
    }

    // This fallback only recovers uncontested thin rules. A note touching the
    // axis must pass the earlier independent-shaft proof, including when the
    // segmentation clipped its body or missed a hollow head.
    static boolean clearJoinedAxis(byte[] labels, byte[] gray, byte[] source, int width,
            int x, int top, int upperBottom, int lowerTop, int bottom) {
        int height = gray.length / width;
        float upperGap = (upperBottom - top) * .25f, lowerGap = (bottom - lowerTop) * .25f;
        float gap = Math.max(upperGap, lowerGap);
        int radius = (int) Math.floor(.4f * gap);
        if (x < radius || x + radius >= width) return false;
        for (int y = Math.max(0, top - radius); y <= Math.min(height - 1, bottom + radius); y++)
            for (int u = x - radius; u <= x + radius; u++)
                if (labels[y * width + u] == NOTEHEAD) return false;
        float[] upper = new float[5], lower = new float[5];
        for (int j = 0; j < 5; j++) {
            upper[j] = top + j * upperGap;
            lower[j] = lowerTop + j * lowerGap;
        }
        return GrandStaffBarlineInk.grandThinAxis(gray, width, x, top, bottom, gap, upper, lower)
                && (gray == source || GrandStaffBarlineInk.grandThinAxis(
                        source, width, x, top, bottom, gap, upper, lower));
    }

    /** At miniature scale the entire joining stroke can occupy one column.
     * Require a finite rule across both staves with clear paper on either side in the gutter. */
    static boolean compactBarAxis(byte[] labels, byte[] gray, byte[] source, int width,
            int x, int top, int upperBottom, int lowerTop, int bottom) {
        int above = (top - 3) * width + x, below = (bottom + 3) * width + x;
        if ((source[above] & 255) < 190 || (source[below] & 255) < 190
                || (gray[above] & 255) < 190 || (gray[below] & 255) < 190) return false;
        int ink = 0, semantic = 0, isolated = 0;
        int from = upperBottom + 2, to = lowerTop - 2;
        for (int y = top; y <= bottom; y++) {
            int at = y * width + x;
            int raw = source[at] & 255;
            if (raw < 166 && (gray[at] & 255) < 166) ink++;
            if (labels[at] == STEM_OR_REST) semantic++;
            if (y < from || y >= to) continue;
            if (labels[at] != STEM_OR_REST || raw >= 166 || (gray[at] & 255) >= 166) return false;
            if ((source[at - 2] & 255) > raw + 35 && (source[at + 2] & 255) > raw + 35) isolated++;
        }
        int depth = bottom + 1 - top;
        return ink >= depth * .98f && semantic >= depth * .9f && isolated >= (to - from) * .9f;
    }

    /** Rescues a finite connected rule when a tilted or pale stroke falls between columns. */
    private static void recoverFaintConnectedBars(
            List<SystemRun> systems, byte[] labels, byte[] gray, int width, int height) {
        if (gray == null) return;
        var work = new GrandBarWork(4_000_000, 100_000);
        for (var system : systems) {
            if (system.members.size() != 2) continue;
            var upper = system.firstStaff;
            var lower = system.lastStaff;
            float gap = system.gap;
            int depth = lower.bottom - upper.top;
            if (gap < 8 || gap > 32 || depth < gap * 6 || depth > gap * 22
                    || Math.abs(upper.gap - lower.gap) > gap * .2f
                    || Math.max(Math.abs(upper.slope), Math.abs(lower.slope)) > .025f) continue;
            int separation = MeasureBoundaryColumns.minimumMeasureGap(width, gap);
            var proved = new ArrayList<Integer>();
            for (int i = 1; i < system.boundaries.size() && system.boundaries.size() < 32; i++) {
                int left = system.boundaries.get(i - 1), right = system.boundaries.get(i);
                if (right - left < gap * 22) continue;
                var recovered = new ArrayList<Integer>();
                for (int x = left + separation; x < right - separation; x++) {
                    if (!work.pay(25, 0)) return;
                    if (!recovered.isEmpty() && x - recovered.get(recovered.size() - 1) < separation)
                        continue;
                    int upperBottom = Math.round(upper.bottom + upper.slope * (x - width * .5f));
                    int lowerTop = Math.round(lower.top + lower.slope * (x - width * .5f));
                    int middle = (upperBottom + lowerTop) / 2;
                    if (middle < 0 || middle >= height || (gray[middle * width + x] & 255) >= 190)
                        continue;
                    int upperTop = Math.round(upper.top + upper.slope * (x - width * .5f));
                    int lowerBottom = Math.round(lower.bottom + lower.slope * (x - width * .5f));
                    int reach = Math.max(3, Math.round(gap * .32f));
                    if (x < reach * 2 || x + reach * 2 >= width
                            || upperTop <= gap || lowerBottom + gap >= height) continue;
                    boolean semantic = grandSemanticRule(labels, width, x, upper,
                                    upperTop - upper.top, height)
                            || grandSemanticRule(labels, width, x, lower,
                                    lowerTop - lower.top, height);
                    if (!semantic || !work.pay(9L * 14 * depth, 0)) continue;
                    if (!faintConnectedAxis(gray, width, height, x, upperTop, upperBottom,
                                    lowerTop, lowerBottom, reach, gap)
                            && (labels[middle * width + x] != STEM_OR_REST
                                    || !work.pay(10L * (2 * reach + 1) * depth, 0)
                                    || !coveredLowerBar(labels, gray, width, height, x, upperTop, upperBottom,
                                            lowerTop, lowerBottom, reach, gap))) continue;
                    if (!work.pay(7000, 2048)) return;
                    if (!horizontalStaffBeside(gray, width, height, x, upper.top,
                                    upper.gap, upper.slope, upper.track)
                            || !horizontalStaffBeside(gray, width, height, x, lower.top,
                                    lower.gap, lower.slope, lower.track)) continue;
                    recovered.add(x);
                }
                if (recovered.isEmpty()) continue;
                var boundaries = new ArrayList<>(system.boundaries);
                int count = Math.min(32 - boundaries.size(), recovered.size());
                boundaries.addAll(i, recovered.subList(0, count));
                system.boundaries = boundaries;
                i += count;
                proved.addAll(recovered.subList(0, count));
            }
            removeUnconnectedBarAliases(system, proved, gray, width);
        }
    }

    /** A nearby staff-only cut can survive merging even though the piano bar continues lower. */
    private static void removeUnconnectedBarAliases(
            SystemRun system, List<Integer> proved, byte[] gray, int width) {
        if (proved.size() < 3) return;
        var upper = system.firstStaff;
        var lower = system.lastStaff;
        var boundaries = new ArrayList<>(system.boundaries);
        for (int i = boundaries.size() - 2; i >= 1; i--) {
            int x = boundaries.get(i);
            if (proved.contains(x)) continue;
            boolean close = proved.stream().anyMatch(cut -> Math.abs(cut - x) <= system.gap * 3.4f);
            if (!close) continue;
            float tolerance = system.gap * .58f;
            boolean upperCut = upper.boundaries.stream().anyMatch(cut -> Math.abs(cut - x) < tolerance);
            boolean lowerCut = lower.boundaries.stream().anyMatch(cut -> Math.abs(cut - x) < tolerance);
            if (upperCut == lowerCut) continue;
            int top = Math.round(upper.bottom + upper.slope * (x - width * .5f) + system.gap);
            int bottom = Math.round(lower.top + lower.slope * (x - width * .5f) - system.gap);
            if (bottom - top < system.gap * 2) continue;
            int radius = Math.max(1, Math.round(system.gap * .22f));
            int ink = 0;
            for (int y = top; y <= bottom; y++) {
                for (int col = x - radius; col <= x + radius; col++) {
                    if ((gray[y * width + col] & 255) >= 190) continue;
                    ink++;
                    break;
                }
            }
            if (ink < (bottom - top + 1) * .22f) boundaries.remove(i);
        }
        system.boundaries = boundaries;
    }


    /** An inline clef may obscure one staff, but not the bar crossing the space above it.
     * Prove a thin labelled connector from the opposite staff and its finite far end. */
    static boolean coveredLowerBar(byte[] labels, byte[] gray, int width, int height, int x, int top, int upper,
            int lower, int bottom, int reach, float gap) {
        int middle = (upper + lower) / 2, at = middle * width + x;
        if (top <= gap || bottom + gap >= height || x < 2 * reach || x + 2 * reach >= width
                || upper <= top || lower >= bottom || lower - upper < gap * 4 || labels[at] != STEM_OR_REST
                || (gray[at - 1] & 255) >= 165 || (gray[at + 1] & 255) >= 165) return false;
        int inset = Math.max(2, Math.round(gap * .22f));
        int start = top + inset, end = bottom - inset;
        int between = lower - upper - 2 * inset - 1;
        int tail = Math.round(gap * .8f);
        for (int drift = -reach; drift <= reach; drift++) {
            float slope = drift / (float) (bottom - top);
            int open = 0, stem = 0, last = 0, far = 0, bar = 0, narrow = 0, missingLower = 0, longestMissingLower = 0;
            for (int y = start; y <= end; y++) {
                int k = y * width + Math.round(x + (y - middle) * slope);
                if ((gray[k] & 255) >= 165) {
                    if (y <= lower) break;
                    longestMissingLower = Math.max(longestMissingLower, ++missingLower);
                    continue;
                }
                missingLower = 0;
                if (y <= upper + inset) {
                    if ((gray[k - reach] & 255) >= 190 && (gray[k + reach] & 255) >= 190) bar++;
                } else if (y < lower - inset) {
                    if (labels[k] == STEM_OR_REST) stem++;
                    if ((gray[k - reach] & 255) >= 190 && (gray[k + reach] & 255) >= 190) open++;
                } else if (y > lower) {
                    far++;
                    if (y > end - tail) {
                        last++;
                        if ((gray[k - reach] & 255) >= 190 && (gray[k + reach] & 255) >= 190) narrow++;
                    }
                }
            }
            if (longestMissingLower >= Math.max(2, Math.round(gap * .2f))
                    && bar >= (upper - top) * .50f && open >= between * .76f && stem >= between * .75f
                    && far >= (end - lower) * .54f && last >= tail * .80f
                    && narrow >= tail * .28f
                    && clearBeyondFaintBar(gray, width, x, middle, slope, top, gap, -1)
                    && clearBeyondFaintBar(gray, width, x, middle, slope, bottom, gap, 1)
                    && !ClosedHeadBarlineGuard.attached(gray, width, height,
                            Math.round(x + (top - middle) * slope), top, upper, gap)) return true;
        }
        return false;
    }


    private static boolean faintConnectedAxis(
            byte[] gray, int width, int height, int x, int first, int upperBottom,
            int lowerTop, int last, int reach, float gap) {
        int inset = Math.max(2, Math.round(gap * .22f));
        int start = first + inset, end = last - inset;
        int middle = (upperBottom + lowerTop) / 2;
        int span = end - start + 1;
        for (int drift = -reach; drift <= reach; drift++) {
            float slope = drift / (float) (last - first);
            int dark = 0, blank = 0, isolated = 0, betweenDark = 0, faint = 0;
            for (int y = start; y <= end; y++) {
                int col = Math.round(x + (y - middle) * slope);
                int row = y * width;
                int ink = gray[row + col] & 255;
                if (ink < 190) {
                    dark++;
                    if (ink >= 165) faint++;
                    blank = 0;
                } else if (++blank > 2) break;
                if (y <= upperBottom + inset || y >= lowerTop - inset) continue;
                if (ink < 190) betweenDark++;
                if (ink < 190 && (gray[row + col - reach] & 255) >= ink + 25
                        && (gray[row + col + reach] & 255) >= ink + 25) isolated++;
            }
            int between = lowerTop - upperBottom - 2 * inset - 1;
            if (dark < span * .98f || faint < 2
                    || betweenDark < between * .99f || isolated < between * .83f)
                continue;
            int topX = Math.round(x + (first - middle) * slope);
            int bottomX = Math.round(x + (last - middle) * slope);
            if (clearBeyondFaintBar(gray, width, x, middle, slope, first, gap, -1)
                    && clearBeyondFaintBar(gray, width, x, middle, slope, last, gap, 1)
                    && !ClosedHeadBarlineGuard.attached(
                            gray, width, height, topX, first, upperBottom, gap)
                    && !ClosedHeadBarlineGuard.attached(
                            gray, width, height, bottomX, lowerTop, last, gap)) return true;
        }
        return false;
    }


    private static boolean clearBeyondFaintBar(
            byte[] gray, int width, int x, int middle, float slope, int edge, float gap, int direction) {
        int paper = 0, required = Math.max(2, Math.round(gap * .23f));
        for (int distance = Math.round(gap * .15f); distance <= gap * .85f; distance++) {
            int y = edge + direction * distance;
            int col = Math.round(x + (y - middle) * slope);
            if ((gray[y * width + col] & 255) >= 190) {
                if (++paper >= required) return true;
            } else paper = 0;
        }
        return false;
    }

    /** A mild staff projection still needs one real, narrow common bar through both staffs. */
    private static boolean finiteProjectedGrandBar(
            byte[] gray, int width, int height, int x, float gap, float[] upper, float[] lower) {
        int top = Math.round(upper[0]), bottom = Math.round(lower[4]);
        if (bottom <= top || !clearBeyondGrandBar(gray, width, height, x, top, gap, -1)
                || !clearBeyondGrandBar(gray, width, height, x, bottom, gap, 1)) return false;
        int blank = 0, dark = 0, branchRows = 0, branchRun = 0;
        int limit = Math.max(3, (int) Math.ceil(gap * .4f));
        for (int y = top; y <= bottom; y++) {
            int row = y * width;
            if ((gray[row + x] & 255) < 165) {
                dark++;
                blank = 0;
            } else if (++blank > 2) return false;

            if (staffRailAt(upper, y, gap) || staffRailAt(lower, y, gap)) continue;
            int left = x, right = x;
            while (x - left < limit && (gray[row + left - 1] & 255) < 165) left--;
            while (right - x < limit && (gray[row + right + 1] & 255) < 165) right++;
            if (right - left + 1 <= limit) {
                branchRun = 0;
                continue;
            }
            // A hairpin can cross an otherwise finite bar between the staves.
            if (y <= upper[4] || y >= lower[0] || ++branchRun > gap * .32f
                    || ++branchRows > gap * .60f) return false;
        }
        return dark >= (bottom - top + 1) * .99f;
    }

    /** Two thin rules can share a gray seam and look like one wide projected stroke. */
    private static boolean finiteProjectedDoubleBar(
            byte[] gray, int width, int height, int x, float gap, float slope,
            float[] upper, float[] lower, GrandBarWork work) {
        int top = Math.round(upper[0]), bottom = Math.round(lower[4]);
        if (bottom <= top || !clearBeyondGrandBar(gray, width, height, x, top, gap, -1)
                || !clearBeyondGrandBar(gray, width, height, x, bottom, gap, 1)) return false;
        int first = Math.round(upper[4] + gap * .38f);
        int last = Math.round(lower[0] - gap * .38f);
        int bridge = last - first + 1, span = bottom - top + 1;
        if (bridge < gap * 3 || !work.pay(span + bridge * 32L + 16, 32)) return false;

        int dark = 0, blank = 0;
        for (int y = top; y <= bottom; y++) {
            if ((gray[y * width + x] & 255) < 165) {
                dark++;
                blank = 0;
            } else if (++blank > 2) return false;
        }
        if (dark < span * .99f) return false;

        float midpoint = (top + bottom) * .5f;
        int flank = Math.max(6, Math.round(gap * .52f));
        int reach = Math.max(4, Math.round(gap * .29f));
        int[] paired = new int[3];
        int branchRows = 0, branchRun = 0;
        for (int y = first; y <= last; y++) {
            int center = Math.round(x - slope * (y - midpoint)), row = y * width;
            if (center - flank < 0 || center + flank >= width) return false;
            if ((gray[row + center - flank] & 255) < 165 || (gray[row + center + flank] & 255) < 165) {
                if (++branchRows > gap * .60f || ++branchRun > gap * .32f) return false;
                continue;
            }
            branchRun = 0;
            int left = 255, right = 255, seam = 0;
            for (int d = 2; d <= reach; d++) {
                left = Math.min(left, gray[row + center - d] & 255);
                right = Math.min(right, gray[row + center + d] & 255);
            }
            for (int d = -1; d <= 1; d++) seam = Math.max(seam, gray[row + center + d] & 255);
            int brighterRail = Math.max(left, right);
            if (brighterRail <= 145 && seam - brighterRail >= 12) paired[(y - first) * 3 / bridge]++;
        }
        int minimumBand = Math.max(3, Math.round(gap * .45f));
        return paired[0] >= minimumBand && paired[1] >= minimumBand && paired[2] >= minimumBand
                && paired[0] + paired[1] + paired[2] >= bridge * .5f;
    }

    private static boolean clearBeyondGrandBar(
            byte[] gray, int width, int height, int x, int edge, float gap, int direction) {
        int paper = 0, required = Math.max(2, Math.round(gap * .23f));
        for (int distance = Math.round(gap * .15f); distance <= gap * .85f; distance++) {
            int y = edge + direction * distance;
            if (y < 0 || y >= height) return false;
            if ((gray[y * width + x] & 255) >= 165) {
                if (++paper >= required) return true;
            } else paper = 0;
        }
        return false;
    }

    private static boolean staffRailAt(float[] rows, int y, float gap) {
        for (float row : rows) if (Math.abs(y - row) <= gap * .24f) return true;
        return false;
    }

    /** A thick repeat can escape semantic column detection while joining both staves in raw ink. */
    private static void recoverWideGrandStaffRepeats(
            List<SystemRun> systems, byte[] gray, int width, int height) {
        if (gray == null) return;
        for (var system : systems) {
            if (system.members.size() != 2 || system.boundaries.size() < 3) continue;
            var upper = system.firstStaff;
            var lower = system.lastStaff;
            var boundaries = new ArrayList<>(system.boundaries);
            int shortest = width, longest = 0;
            for (int i = 1; i < boundaries.size(); i++) {
                int span = boundaries.get(i) - boundaries.get(i - 1);
                shortest = Math.min(shortest, span);
                longest = Math.max(longest, span);
            }
            if (longest < shortest * 1.8f) continue;
            for (float repeat : PrintedRepeatGlyphs.connectedWideRepeatCenters(gray, width, height,
                    upper.top, upper.bottom, upper.gap, lower.top, lower.bottom, lower.gap)) {
                int cut = Math.round(repeat);
                int at = java.util.Collections.binarySearch(boundaries, cut);
                int position = -at - 1;
                if (position <= 0 || position >= boundaries.size()
                        || cut - boundaries.get(position - 1) < system.gap * 2.5f
                        || boundaries.get(position) - cut < system.gap * 2.5f) continue;
                boundaries.add(position, cut);
            }
            system.boundaries = List.copyOf(boundaries);
        }
    }

    /** Off-rule branches cannot belong to a thin independent bar, even if the model omitted a head. */
    private static boolean grandSemanticRule(byte[] labels, int width, int x, StaffRun staff,
            float shift, int height) {
        int top = Math.max(0, Math.round(staff.top + shift));
        int bottom = Math.min(height - 1, Math.round(staff.bottom + shift));
        int covered = 0;
        boolean end = false;
        for (int y = top; y <= bottom; y++) {
            if (isVerticalInk(labels[y * width + x])) {
                covered++;
                end |= y <= top + staff.gap || y >= bottom - staff.gap;
            }
        }
        return end && covered >= Math.max(staff.gap * 1.65f, (bottom - top + 1) * .36f);
    }

    /** Optional page-local proof cap; exhaustion leaves ordinary geometry unchanged. */
    static final class GrandBarWork {
        long operations, bytes;

        GrandBarWork() {
            this(128000000 - 32, 8000000 - 32);
        }

        GrandBarWork(long operations, long bytes) {
            this.operations = operations;
            this.bytes = bytes;
        }

        boolean pay(long o, long b) {
            if (o < 0 || b < 0 || o > operations || b > bytes) return false;
            operations -= o;
            bytes -= b;
            return true;
        }
    }

    /**
     * A solo part can share time with a piano even though the lyrics interrupt
     * the barlines. Require the same cuts in both rows and two of those rules
     * to continue below the piano treble. This also works with a cropped bass.
     */
    static boolean alignedUpperPart(List<Integer> upper, List<Integer> lower, byte[] gray,
            int width, int height, int bottom, float gap) {
        if (gray == null || upper.size() < 4 || lower.size() < 4 || !(gap >= 4)
                || !(bottom > 0 && bottom + 5 * gap < height)) return false;
        int a = 1, b = 1, joined = 0;
        float tolerance = .55f * gap;
        // A clef stem can create an extra cut in the header of only one part.
        if (upper.size() == lower.size() + 1 && upper.get(1) - upper.get(0) < 7 * gap) a++;
        if (lower.size() == upper.size() + 1 && lower.get(1) - lower.get(0) < 7 * gap) b++;
        // Both clefs may be cut as bars, but at different offsets. Skip only
        // those header cuts and still require two later connecting rules.
        if (upper.size() == lower.size() && upper.size() >= 5
                && Math.abs(upper.get(1) - lower.get(1)) > tolerance
                && upper.get(1) - upper.get(0) < 7 * gap && lower.get(1) - lower.get(0) < 7 * gap) {
            a++;
            b++;
        }
        if (upper.size() - a != lower.size() - b) return false;
        int from = bottom + Math.round(.4f * gap);
        int to = bottom + Math.round(5 * gap);
        int radius = Math.round(.65f * gap), previous = -width;
        for (; a + 1 < upper.size(); a++, b++) {
            int x = lower.get(b);
            if (Math.abs(x - upper.get(a)) > tolerance) return false;
            if (joined >= 2 || x - previous < 5 * gap) continue;
            for (int col = Math.max(0, x - radius); col <= Math.min(width - 1, x + radius); col++) {
                int blanks = 0;
                for (int row = from; row <= to; row++)
                    if ((gray[row * width + col] & 255) >= RAW_BARLINE_DARK && ++blanks > (to - from) / 8) break;
                if (blanks <= (to - from) / 8) {
                    joined++;
                    previous = x;
                    break;
                }
            }
        }
        return joined >= 2;
    }


    /** Aligned bars below a detached row prove the piano pair, not the row above it. */
    private static boolean detachedUpperMembership(byte[] gray, int width, int height,
            StaffRun upper, StaffRun lower, float gap) {
        if (gray == null) return false;
        int top = Math.max(0, Math.round(upper.bottom + gap * .6f));
        int bottom = Math.min(height, Math.round(lower.top - gap * .6f));
        int left = Math.max(0, Math.round(Math.max(upper.left, lower.left) + gap * 1.5f));
        int right = Math.min(width, Math.round(Math.min(upper.right, lower.right) - gap));
        if (bottom - top < gap || right - left < gap * 12) return false;

        // On a normal complete page, a pair of interrupted shared bar columns
        // can still establish the link even when lyrics cut through their middle.
        int joined = 0, previous = -width;
        for (int i = 1; i + 1 < upper.boundaries.size(); i++) {
            int x = upper.boundaries.get(i);
            if (x - previous < gap * 4 || lower.boundaries.stream().noneMatch(y -> Math.abs(y - x) <= gap * .55f))
                continue;
            if (interruptedUpperConnector(gray, width, height, upper, lower, x, gap)) {
                if (++joined >= 2) return true;
                previous = x;
            }
        }

        // Printed words in the gap can explain the missing upper connector.
        // A cropped system can also have a short tempo line before its first vocal attack.
        boolean cropped = Math.max(upper.left, lower.left) <= gap * 2.5f
                && width - Math.min(upper.right, lower.right) <= gap * 3f;
        record Glyph(int left, int right, int baseline, boolean narrow) {}
        var glyphs = new ArrayList<Glyph>();
        int maximumGlyphs = Math.max(32, Math.round((right - left) * 12 / gap));
        boolean complete = new PrintedInkComponents().scan(gray, width, left, top, right, bottom, 155,
                (l, t, r, b, count) -> {
                    int w = r - l, h = b - t;
                    if (t > top && b < bottom && w >= gap * .18f && w <= gap * 4
                            && h >= gap * .45f && h <= gap * 1.8f && count >= gap * gap * .055f)
                        glyphs.add(new Glyph(l, r, b, w <= h * .85f));
                    return glyphs.size() <= maximumGlyphs;
                });
        if (!complete || glyphs.size() < 9) return false;
        float minimumSpan = (right - left) * (cropped ? .22f : .55f);
        for (var seed : glyphs) {
            if (!cropped && seed.baseline > upper.bottom + gap * 5) continue;
            int count = 0, narrow = 0, first = right, last = left;
            for (var glyph : glyphs) {
                if (Math.abs(glyph.baseline - seed.baseline) > gap * .28f) continue;
                count++;
                if (glyph.narrow) narrow++;
                first = Math.min(first, glyph.left);
                last = Math.max(last, glyph.right);
            }
            if (count >= (cropped ? 9 : 13) && narrow >= (cropped ? 5 : 8)
                    && last - first >= Math.max(gap * 10, minimumSpan)) return true;
        }
        return false;
    }

    private static boolean interruptedUpperConnector(byte[] gray, int width, int height,
            StaffRun upper, StaffRun lower, int x, float gap) {
        int top = Math.max(0, Math.round(upper.bottom + gap * .15f));
        int bottom = Math.min(height - 1, Math.round(lower.top - gap * .15f));
        int edge = Math.round(gap * 1.3f);
        if (bottom - top < edge * 3) return false;
        int radius = Math.max(1, Math.round(gap * .45f));
        int flank = Math.max(3, Math.round(gap * .65f));
        for (int column = Math.max(flank, x - radius); column <= Math.min(width - 1 - flank, x + radius); column++) {
            int first = 0, last = 0, middle = 0;
            for (int y = top; y <= bottom; y++) {
                int row = y * width, ink = gray[row + column] & 255;
                if (ink >= RAW_BARLINE_DARK
                        || (gray[row + column - flank] & 255) < ink + 24
                        || (gray[row + column + flank] & 255) < ink + 24) continue;
                if (y < top + edge) first++;
                else if (y > bottom - edge) last++;
                else middle++;
            }
            if (first >= edge * .8f && last >= edge * .8f
                    && middle >= gap * .6f && first + last + middle >= (bottom - top + 1) * .45f)
                return true;
        }
        return false;
    }

    private static void addClippedStaff(List<StaffRun> staffs, byte[] labels, byte[] gray, int width, int height) {
        if (staffs.isEmpty()) return;
        addClippedStaff(staffs, labels, gray, width, height, true);
        addClippedStaff(staffs, labels, gray, width, height, false);
    }

    private static void addClippedStaff(List<StaffRun> staffs, byte[] labels, byte[] gray, int width, int height, boolean upper) {
        int index = upper ? 0 : staffs.size() - 1;
        var edge = staffs.get(index);
        int adjacent = upper ? index + 1 : index - 1;
        // A clipped outer space can produce a narrow false five-line fit.
        float edgeDistance = upper ? edge.top : height - edge.bottom;
        boolean compressed = staffs.size() > 1 && edgeDistance <= edge.gap
                && edge.gap < .8f * staffs.get(adjacent).gap;
        var prior = compressed ? staffs.get(adjacent) : edge;
        float priorDistance = upper ? prior.top : height - prior.bottom;
        if (priorDistance < 5 * Math.max(8, prior.gap * .5f)) return;
        var frame = ClippedStaffFrame.detectAdjacent(gray, width, height, prior.gap, upper);
        boolean three = frame == null;
        if (three) frame = ClippedStaffFrame.detectThreeVisible(labels, gray, width, height, prior.gap, upper);
        if (frame == null || priorDistance < 5 * Math.min(prior.gap, frame.gap())
                || (upper ? prior.top - frame.bottom() : frame.top() - prior.bottom)
                < 1.5f * frame.gap()) return;
        var bars = new ArrayList<Integer>();
        bars.add(prior.left);
        for (int x : priorDistance <= 17 * Math.max(prior.gap, frame.gap()) ? prior.boundaries : List.<Integer>of()) {
            if (x - prior.left < 3 * frame.gap() || prior.right - x < 3 * frame.gap()) continue;
            int anchor = Math.round((upper ? frame.bottom() : frame.top()) + frame.slope() * (x - width * .5f));
            int from = upper ? Math.max(0, Math.round(anchor - 2.7f * frame.gap()))
                    : Math.round(anchor - frame.gap() * 1.6f);
            int to = upper ? Math.round(anchor + frame.gap() * 1.6f)
                    : Math.min(height - 1, Math.round(anchor + 2.7f * frame.gap()));
            int radius = Math.round(.65f * frame.gap());
            if (from < 0 || to >= height || to - from < 3 * frame.gap()) continue;
            int best = 0, position = -1;
            for (int i = Math.max(0, x - radius); i <= Math.min(width - 1, x + radius); i++) {
                if (three && !ClippedStaffFrame.barContinuesToEdge(gray, width, height, frame, upper, i,
                        upper ? prior.top : prior.bottom)) continue;
                int dark = 0;
                for (int y = from; y <= to; y++)
                    if ((gray[y * width + i] & 255) < 170) dark++;
                if (dark > best || dark == best && Math.abs(i - x) < Math.abs(position - x)) {
                    best = dark;
                    position = i;
                }
            }
            if (best > .78f * (to - from + 1)) bars.add(position);
        }
        int left = prior.left, right = prior.right;
        if (bars.size() < 3) {
            if (three) return;
            var independent = ClippedStaffFrame.independent(labels, gray, width, height, frame, upper);
            if (independent == null) return;
            left = independent.left();
            right = independent.right();
            bars = new ArrayList<>(independent.boundaries());
        } else bars.add(prior.right);
        if (compressed) {
            float visibleChange = upper ? Math.abs(edge.bottom - frame.bottom()) : Math.abs(edge.top - frame.top());
            float clippedChange = upper ? edge.top - frame.top() : frame.bottom() - edge.bottom;
            if (visibleChange > .7f * frame.gap() || clippedChange < .45f * frame.gap()) return;
            staffs.remove(index);
        }
        staffs.add(upper ? 0 : staffs.size(), new StaffRun(Math.max(0, Math.round(frame.top())),
                Math.min(height - 1, Math.round(frame.bottom())), frame.gap(), left,
                right, bars, frame.slope(), upper ? StaffPitchTrack.linear(width, frame.bottom(), frame.gap(),
                        frame.slope()) : null));
    }



    private static List<Integer> trimUnsharedCropCut(List<Integer> cuts, List<Integer> other,
            int width, float gap) {
        int i = cuts.size() - 2;
        if (i < 3 || cuts.get(i + 1) < width - gap || width - cuts.get(i) > 5 * gap
                || ownsInteriorCut(other, cuts.get(i), Math.round(gap))
                || !ownsInteriorCut(other, cuts.get(i - 1), Math.round(gap * .3f))) return cuts;
        var result = new ArrayList<>(cuts);
        result.remove(i);
        return result;
    }

    /** Dense beams can obscure the flanks of a continuous bar. Require two independent
     * interior cuts through both complete staves on the original and prepared images. */
    private static boolean continuousSharedBars(StaffRun upper, StaffRun lower, byte[] source,
            byte[] gray, int width, int height, float gap) {
        if (gray == null || source == null || upper.boundaries.size() < 4 || lower.boundaries.size() < 4
                || Math.abs(upper.gap - lower.gap) > gap * .1f) return false;
        int first = -1;
        for (int i = 1; i + 1 < upper.boundaries.size(); i++) {
            int x = upper.boundaries.get(i);
            if (first >= 0 && x - first < gap * 5
                    || !ownsInteriorCut(lower.boundaries, x, Math.round(gap * .3f))) continue;
            int top = Math.round(dividerStaffFloor(upper, x, width) - 4 * dividerStaffGap(upper, x));
            int bottom = Math.round(dividerStaffFloor(lower, x, width));
            if (top < 0 || bottom >= height || bottom <= top) continue;
            int radius = Math.max(1, Math.round(gap * .24f));
            for (int col = Math.max(0, x - radius); col <= Math.min(width - 1, x + radius); col++) {
                int hits = 0;
                for (int y = top; y <= bottom; y++) {
                    int p = y * width + col;
                    if ((gray[p] & 255) < 170 && (source[p] & 255) < 170) hits++;
                    if (y - top + 1 - hits > (bottom - top + 1) * .04f) break;
                }
                if (hits < (bottom - top + 1) * .96f) continue;
                if (first >= 0) return true;
                first = x;
                break;
            }
        }
        return false;
    }

    private static List<SystemRun> mergeAlignedStaffs(
            List<StaffRun> staffs, byte[] gray, int width, int height) {
        return mergeAlignedStaffs(staffs, null, gray, width, height);
    }

    private static List<SystemRun> mergeAlignedStaffs(
            List<StaffRun> staffs, byte[] labels, byte[] gray, int width, int height) {
        return mergeAlignedStaffs(staffs, labels, gray, gray, width, height);
    }

    private static List<SystemRun> mergeAlignedStaffs(
            List<StaffRun> staffs, byte[] labels, byte[] gray, byte[] source, int width, int height) {
        List<SystemRun> systems = new ArrayList<>();
        for (StaffRun staff : staffs) {
            if (!systems.isEmpty()) {
                SystemRun previous = systems.get(systems.size() - 1);
                float verticalGap = staff.top - previous.bottom;
                float gap = Math.max(previous.lastStaff.gap, staff.gap);
                boolean compactAligned =
                        verticalGap <= gap * MAX_GRAND_STAFF_SEPARATION_GAPS
                                && MeasureBoundaryColumns.aligned(previous.boundaries, staff.boundaries, width, gap);
                boolean visiblyConnected =
                        gray != null
                                && (verticalGap <= gap * MAX_CONNECTED_STAFF_SEPARATION_GAPS
                                        || (verticalGap <= gap * MAX_ALIGNED_CONNECTED_STAFF_SEPARATION_GAPS
                                                && sharedInteriorBarlines(previous.lastStaff, staff, gap)))
                                && connectedByVerticalRule(
                                        gray, width, height, previous, staff, gap, false, labels, source);
                boolean wideEngraving =
                        gray != null
                                && verticalGap > gap * MAX_CONNECTED_STAFF_SEPARATION_GAPS
                                && previous.members.size() == 1
                                && Math.abs(previous.lastStaff.gap - staff.gap) <= gap * .12f
                                && ((verticalGap > gap * MAX_ALIGNED_CONNECTED_STAFF_SEPARATION_GAPS
                                                && (verticalGap <= gap * MAX_MULTIPLE_RULE_STAFF_SEPARATION_GAPS
                                                        ? sharedInteriorBarlines(previous.lastStaff, staff, gap)
                                                        : pageHeightEngraving(previous.lastStaff, staff,
                                                                width, height, verticalGap, gap))
                                                && connectedByVerticalRule(
                                                        gray, width, height, previous, staff, gap, true))
                                        || (verticalGap <= gap * MAX_MULTIPLE_RULE_STAFF_SEPARATION_GAPS
                                                && completeShortSystemFrame(
                                                        gray, width, height, previous.lastStaff, staff, gap, 3)));
                boolean paleLeftConnector = gray != null && !visiblyConnected && !wideEngraving
                        && previous.members.size() == 1
                        && insetPrintedLeftConnector(gray, width, height, previous.lastStaff, staff, gap);
                int recoveredDivider = gray != null && previous.members.size() == 1
                        ? missedTwoBarFrameDivider(gray, width, height, previous.lastStaff, staff, gap) : -1;
                StaffRun cue = previous.lastStaff;
                boolean densePair = !visiblyConnected && !paleLeftConnector && !wideEngraving
                        && previous.members.size() == 1 && verticalGap >= gap * 2
                        && verticalGap <= gap * MAX_GRAND_STAFF_SEPARATION_GAPS
                        && continuousSharedBars(previous.lastStaff, staff, source, gray, width, height, gap);
                boolean insetCue =
                        labels != null
                                && insetCueStaff(gray, width, height, cue, staff)
                                && countLabel(
                                                labels,
                                                width,
                                                height,
                                                NOTEHEAD,
                                                cue.left,
                                                cue.right,
                                                Math.round(cue.top - cue.gap * 2),
                                                Math.round(cue.bottom + cue.gap * 2))
                                        >= cue.gap * cue.gap * .4f;
                if ((compactAligned && (gray == null || verticalGap < 0))
                        || visiblyConnected
                        || densePair
                        || wideEngraving
                        || paleLeftConnector
                        || recoveredDivider >= 0
                        || insetCue
                        || RepeatedStaffPairs.interrupted(previous, staff, gray, source, width, height)
                        || previous.members.size() == 1 && verticalGap > 0
                            && verticalGap <= gap * MAX_CONNECTED_STAFF_SEPARATION_GAPS
                            && Math.abs(previous.lastStaff.gap - staff.gap) <= gap * .12f
                            && Math.abs(previous.lastStaff.left - staff.left) <= gap * 2.5f
                            && Math.abs(previous.lastStaff.right - staff.right) <= gap * 2.5f
                            && alignedUpperPart(previous.boundaries, staff.boundaries, gray, width, height, staff.bottom, gap)
                            && detachedUpperMembership(gray, width, height, previous.lastStaff, staff, gap)) {
                    List<Integer> upperBoundaries = previous.boundaries,
                            lowerBoundaries = staff.boundaries;
                    if (gray != null) {
                        upperBoundaries =
                                ClosedHeadBarlineGuard.withoutOwnedByOtherStaff(
                                        previous.boundaries,
                                        staff.boundaries,
                                        gray,
                                        width,
                                        height,
                                        Math.round(staff.top),
                                        Math.round(staff.bottom),
                                        staff.gap);
                        lowerBoundaries =
                                ClosedHeadBarlineGuard.withoutOwnedByOtherStaff(
                                        staff.boundaries,
                                        previous.boundaries,
                                        gray,
                                        width,
                                        height,
                                        Math.round(previous.lastStaff.top),
                                        Math.round(previous.lastStaff.bottom),
                                        previous.lastStaff.gap);
                        lowerBoundaries = rejectAdjacentStemCuts(
                                lowerBoundaries, gray, width, height, previous.lastStaff, staff, gap);
                    }
                    StaffRun upper = previous.lastStaff;
                    if (gray != null && previous.members.size() == 1) {
                        var upperEvidence = upperBoundaries;
                        upperBoundaries = withoutOwnedLedgerStems(upperBoundaries, lowerBoundaries,
                                upper, labels, gray, width, height, true);
                        lowerBoundaries = withoutOwnedLedgerStems(lowerBoundaries, upperEvidence,
                                staff, labels, gray, width, height, false);
                        if (pairedClosingTail(labels, gray, source, width, height, upper, staff,
                                upperBoundaries, lowerBoundaries, gap))
                            upperBoundaries = upperBoundaries.subList(0, upperBoundaries.size() - 1);
                        else if (pairedClosingTail(labels, gray, source, width, height, staff, upper,
                                lowerBoundaries, upperBoundaries, gap))
                            lowerBoundaries = lowerBoundaries.subList(0, lowerBoundaries.size() - 1);
                        int last = lowerBoundaries.size() - 1;
                        if (last >= 3 && upperBoundaries.size() == last + 1
                                && lowerBoundaries.get(last) == staff.right
                                && upperBoundaries.get(last) == upper.right
                                && upper.right - staff.right > 2.2f * gap
                                && Math.abs(upper.gap - staff.gap) < gap * .12f
                                && Math.abs(upper.slope - staff.slope) < .01f
                                && nearStaffCut(upperBoundaries, lowerBoundaries.get(last - 1), gap)
                                && nearStaffCut(upperBoundaries, lowerBoundaries.get(last - 2), gap)
                                && clippedLowerEnd(gray, width, height, staff.right, upper.right,
                                        Math.round(upper.top + upper.slope * (upper.right - width * .5f)),
                                        Math.round(staff.top + staff.slope * (staff.right - width * .5f)),
                                        gap)) {
                            lowerBoundaries = lowerBoundaries.subList(0, last);
                        }
                    }
                    if (gray != null && sameInteriorAndClosingColumns(upperBoundaries, lowerBoundaries, gap)) {
                        var priorCuts = upperBoundaries;
                        var lower = lowerBoundaries;
                        int tolerance = Math.max(Math.round(gap * 2.2f), width / 38);
                        float edgeTolerance = gap * .45f;
                        if (lower.get(0) - priorCuts.get(0) > tolerance
                                && Math.abs(lower.get(0) - staff.left) <= edgeTolerance
                                && !ownsInteriorCut(priorCuts, lower.get(0), tolerance)) {
                            lowerBoundaries = lower.subList(1, lower.size());
                        } else if (priorCuts.get(0) - lower.get(0) > tolerance
                                && previous.members.stream().anyMatch(
                                        member -> Math.abs(member.left - priorCuts.get(0)) <= edgeTolerance)
                                && !ownsInteriorCut(lower, priorCuts.get(0), tolerance)
                                && previous.members.stream().noneMatch(
                                        member -> ownsInteriorCut(member.boundaries, priorCuts.get(0), tolerance))) {
                            upperBoundaries = priorCuts.subList(1, priorCuts.size());
                        }
                    }
                    if (densePair) {
                        upperBoundaries = trimUnsharedCropCut(upperBoundaries, staff.boundaries, width, gap);
                        lowerBoundaries = trimUnsharedCropCut(lowerBoundaries, previous.boundaries, width, gap);
                    }
                    previous.bottom = staff.bottom;
                    previous.lastStaff = staff;
                    previous.members.add(staff);
                    previous.gap = (previous.gap + staff.gap) / 2f;
                    previous.boundaries =
                            MeasureBoundaryColumns.mergeBoundaries(upperBoundaries, lowerBoundaries, width, previous.gap);
                    if (recoveredDivider >= 0)
                        previous.boundaries = List.of(previous.boundaries.get(0), recoveredDivider,
                                previous.boundaries.get(previous.boundaries.size() - 1));
                    if (paleLeftConnector)
                        previous.boundaries = recoverPalePairedBars(
                                previous.boundaries, gray, width, height, upper, staff, previous.gap);
                    continue;
                }
            }
            systems.add(new SystemRun(staff));
        }
        return systems;
    }

    /** Independent interior columns can confirm a divider even where another staff begins. */
    private static boolean ownsInteriorCut(List<Integer> cuts, int x, int tolerance) {
        for (int i = 1; i + 1 < cuts.size(); i++)
            if (Math.abs(cuts.get(i) - x) <= tolerance) return true;
        return false;
    }

    /** A shorter detected staff edge cannot subdivide rails that reach a proved shared closing bar. */
    private static boolean pairedClosingTail(byte[] labels, byte[] prepared, byte[] source, int width, int height,
            StaffRun clipped, StaffRun complete, List<Integer> shortCuts, List<Integer> longCuts, float gap) {
        int last = shortCuts.size() - 1;
        if (last < 3 || longCuts.size() != shortCuts.size() || gap < 8
                || Math.abs(clipped.gap - complete.gap) > gap * .14f) return false;
        int edge = shortCuts.get(last), end = longCuts.get(last);
        if (edge != clipped.right || end != complete.right || end - edge < 2.2f * gap
                || end - edge > 12 * gap || !nearStaffCut(longCuts, shortCuts.get(last - 1), gap)
                || !nearStaffCut(longCuts, shortCuts.get(last - 2), gap)) return false;
        if (source == null) source = prepared;
        return confirmsPairedClosingTail(labels, source, width, height, clipped, complete, edge, end, gap)
                && (source == prepared
                        || confirmsPairedClosingTail(labels, prepared, width, height, clipped, complete, edge, end, gap));
    }

    private static boolean confirmsPairedClosingTail(byte[] labels, byte[] gray, int width, int height,
            StaffRun clipped, StaffRun complete, int edge, int end, float gap) {
        var upper = clipped.top < complete.top ? clipped : complete;
        var lower = upper == clipped ? complete : clipped;
        int radius = Math.max(2, Math.round(gap * .7f));
        for (int x = edge - radius; x <= edge + radius; x++)
            if (hasSourceDivider(labels, gray, width, height, x, clipped)) return false;
        float midpoint = (edge + end) * .5f;
        float[] track = clipped.track == null ? null : clipped.track.at(midpoint);
        float hint = track == null ? clipped.bottom + clipped.slope * (midpoint - width * .5f) : track[0];
        float[] phase = null;
        for (float shift : new float[] {0, -.35f, .35f, -.65f, .65f}) {
            var profile = PrintedDirectionStaff.printedRules(gray, width, height, midpoint, hint + shift * gap, gap);
            if (profile == null) continue;
            if (phase != null && Math.abs(profile[0] - phase[0]) > gap * .24f) return false;
            phase = profile;
        }
        if (phase == null) return false;
        int samples = 0, proved = 0;
        for (int x = edge + radius; x <= end - radius; x += Math.max(2, Math.round(gap * .35f))) {
            int count = 0;
            float bottom = phase[0] + clipped.slope * (x - midpoint);
            for (int line = 0; line < 5; line++)
                if (thinHorizontalInk(gray, width, height, x, Math.round(bottom - line * phase[1]),
                        Math.round(gap * .3f), gap, 205))
                    count++;
            samples++;
            if (count >= 4) proved++;
        }
        if (samples < 4 || proved < samples * .72f) return false;
        for (int x = end - radius; x <= Math.min(width - 1, end + radius); x++) {
            float[] top = upper.track == null ? null : upper.track.at(x);
            float[] bot = lower.track == null ? null : lower.track.at(x);
            int first = Math.round(top == null ? upper.top + upper.slope * (x - width * .5f) : top[0] - 4 * top[1]);
            int last = Math.round(bot == null ? lower.bottom + lower.slope * (x - width * .5f) : bot[0]);
            if (verticalRuleAt(gray, width, x, first, last, gap)) return true;
        }
        return false;
    }

    /** A tilted lower staff can leave the image early while a common closing
     * stroke is still visible across the two staves. Preserve any local divider. */
    static boolean clippedLowerEnd(byte[] gray, int width, int height, int edge, int far,
            int upperTop, int lowerTop, float gap) {
        if (gap < 8 || upperTop < 0 || lowerTop < upperTop + 5 * gap
                || lowerTop + 4 * gap < height || lowerTop + 2 * gap >= height
                || edge < width * .8f || far >= width || far - edge > 10 * gap) return false;
        int reach = Math.round(gap);
        for (int x = edge - reach; x <= edge + reach; x++)
            if (verticalRuleAt(gray, width, x, lowerTop, height - 1, gap)) return false;
        for (int x = far - reach; x <= Math.min(width - 1, far + reach); x++)
            if (verticalRuleAt(gray, width, x, upperTop, height - 1, gap)) return true;
        return false;
    }

    /** Two edge-only staves can share a proved interior cut despite broken segmented rules. */
    private static int missedTwoBarFrameDivider(
            byte[] gray, int width, int height, StaffRun upper, StaffRun lower, float gap) {
        int space = lower.top - upper.bottom;
        int left = Math.max(upper.left, lower.left), right = Math.min(upper.right, lower.right);
        if (upper.boundaries.size() != 2 || lower.boundaries.size() != 2
                || space < gap * 2 || space > gap * 9 || right - left < gap * 14
                || Math.abs(upper.gap - lower.gap) > gap * .12f
                || Math.abs(upper.left - lower.left) > gap || Math.abs(upper.right - lower.right) > gap)
            return -1;

        int first = Math.round(left + gap * 4), last = Math.round(right - gap * 4);
        int middle = (upper.bottom + lower.top) / 2;
        int firstHit = -1, lastHit = -1;
        for (int x = first; x <= last; x++) {
            if ((gray[middle * width + x] & 255) > RAW_BARLINE_DARK
                    || !verticalRuleAt(gray, width, x, upper.top, lower.bottom, gap)
                    || !horizontalStaffBeside(gray, width, height, x, upper.top, upper.gap, upper.slope, upper.track)
                    || !horizontalStaffBeside(gray, width, height, x, lower.top, lower.gap, lower.slope, lower.track))
                continue;
            if (firstHit < 0) firstHit = x;
            if (x - firstHit > gap) return -1;
            lastHit = x;
        }
        int reach = Math.round(gap * 1.3f);
        if (firstHit < 0
                || !fullFrameRuleNear(gray, width, upper, lower, left, reach, gap)
                || !fullFrameRuleNear(gray, width, upper, lower, right, reach, gap)) return -1;
        int divider = (firstHit + lastHit) / 2;
        // The common frame proves the layout, but cannot disown an unlabelled notehead on its middle axis.
        return GrandStaffBarlineInk.grandThinAxis(gray, width, divider, upper.top, lower.bottom, gap,
                        dividerStaffRows(upper, divider, width), dividerStaffRows(lower, divider, width))
                ? divider : -1;
    }

    private static float[] dividerStaffRows(StaffRun staff, int x, int width) {
        float[] local = staff.track == null ? null : staff.track.at(x);
        float bottom = local == null ? staff.bottom + staff.slope * (x - width * .5f) : local[0];
        float step = local == null ? staff.gap : local[1];
        var rows = new float[5];
        for (int i = 0; i < rows.length; i++) rows[i] = bottom - (4 - i) * step;
        return rows;
    }

    private static boolean coarseSpacing(int width, List<StaffRun> rows) {
        float gap = Math.max(rows.get(0).gap, rows.get(1).gap);
        return MeasureBoundaryColumns.minimumMeasureGap(width, gap) > 4 * gap;
    }

    // A wide white border raises both the semantic peak threshold and the minimum bar spacing.
    // Keep the physical raster stride and origin, and measure spacing within each printed span.
    private static List<StaffRun> isolatedRuns(byte[] labels, byte[] gray, byte[] source,
            int width, int height, int[] projection, PrintedQuarterRestBoundary rests,
            SelectedMeasureOrigins origins) {
        var seeds = RawStaffLineDetector.detectFromStrength(projection, 10, height, gray, width);
        if (seeds.size() != 2) return List.of();
        // A blank horizontal strip through the center would break every spanning rule.
        int center = (seeds.get(0).bottom() + seeds.get(1).top()) / 2;
        int radius = Math.max(1, Math.round(Math.max(seeds.get(0).gap(), seeds.get(1).gap()) * .25f));
        int first = Math.max(0, center - radius) * width;
        int end = Math.min(height, center + radius + 1) * width;
        while (first < end && (source[first] & 255) > RAW_BARLINE_DARK) first++;
        if (first == end) return List.of();
        var result = new ArrayList<StaffRun>(2);
        for (var seed : seeds) {
            int[] rows = seed.rows();
            float gap = seed.gap();
            if (gap < 5 || MeasureBoundaryColumns.minimumMeasureGap(width, gap) <= 4 * gap) return List.of();
            int[] columns = StaffEndpointInk.rawStaffColumns(source, width, height, rows, gap);
            int sum = Arrays.stream(columns).sum();
            int left = StaffEndpointInk.percentileColumn(columns, sum, .012f);
            int right = StaffEndpointInk.percentileColumn(columns, sum, .988f);
            if (right - left >= width / 4 || right - left <= 32 * gap) return List.of();
            var cuts = findBarlineColumns(labels, gray, width, height, rows, gap, left, right, 0, null);
            var bars = MeasureBoundaryColumns.measureBoundaries(
                    cuts, width, rows, gap, left, right, 0, null, rests,
                    MeasureBoundaryColumns.minimumMeasureGap(right - left, gap));
            if (bars.size() < 4) return List.of();
            result.add(new StaffRun(rows[0], rows[4], gap, left, right, bars, 0));
        }
        if (isolatedPrintedPair(labels, source, width, height, result.get(0), result.get(1), null) == null)
            return List.of();
        if (origins != null) for (int i = 0; i < 2; i++) {
            var row = result.get(i);
            origins.born(row, seeds.get(i).rows(), row.gap, row.left, row.right, 0, null);
        }
        return result;
    }

    // A large paper margin can put both long staves below the page-relative width floor.
    // Require two playable rows joined at both ends and at independent printed dividers.
    private static CompactStaffRailRecovery.Pair isolatedPrintedPair(
            byte[] labels, byte[] gray, int width, int height,
            StaffRun upper, StaffRun lower, List<MeasureRegion> bars) {
        return isolatedPrintedPair(labels, gray, width, height, upper, lower, bars, false);
    }

    private static CompactStaffRailRecovery.Pair isolatedPrintedPair(
            byte[] labels, byte[] gray, int width, int height,
            StaffRun upper, StaffRun lower, List<MeasureRegion> bars, boolean camera) {
        float gap = Math.max(upper.gap, lower.gap);
        int space = lower.top - upper.bottom;
        if (gray == null || gray.length != labels.length
                || gap < 5 || space < gap * 2 || space > MAX_CONNECTED_STAFF_SEPARATION_GAPS * gap
                || Math.abs(upper.gap - lower.gap) > gap * .12f
                || !sharesEdge(upper, lower, gray, width, upper.left, lower.left, gap, camera)
                || !sharesEdge(upper, lower, gray, width, upper.right, lower.right, gap, camera)) return null;
        int reach = Math.round(gap * 1.3f);
        if (!fullFrameRuleNear(gray, width, upper, lower, upper.right, reach, gap)) return null;
        if (!fullFrameRuleNear(gray, width, upper, lower, upper.left, reach, gap)
                && !(camera && recessedOpening(labels, gray, width, height, upper, lower, gap))) return null;
        var a = isolatedFrame(labels, gray, width, height, upper);
        if (a == null) return null;
        var b = isolatedFrame(labels, gray, width, height, lower);
        if (b == null) return null;
        var connectors = new ArrayList<Integer>();
        int radius = Math.round(.65f * gap);
        if (bars == null) {
            int previous = upper.left;
            for (int x : upper.boundaries) {
                if (x - previous < 3 * gap || upper.right - x < 3 * gap || !ownsBoundary(lower, x)
                        || !fullFrameRuleNear(gray, width, upper, lower, x, radius, gap)) continue;
                connectors.add(x);
                previous = x;
            }
        } else {
            // Only check emitted cuts. A header numeral may have been discarded as a raw divider.
            for (int i = 1; i < bars.size(); i++) {
                int x = Math.round((bars.get(i - 1).right() + bars.get(i).left()) * .5f * width);
                if (!fullFrameRuleNear(gray, width, upper, lower, x, radius, gap)) return null;
                connectors.add(x);
            }
        }
        return connectors.size() < 2 ? null : new CompactStaffRailRecovery.Pair(a, b, List.copyOf(connectors));
    }

    // A short camera view can lose opposite rail tips to antialiasing. The same
    // physical column must reach both rows within their shared endpoint range.
    private static boolean sharesEdge(StaffRun upper, StaffRun lower, byte[] gray, int width,
            int a, int b, float gap, boolean camera) {
        if (Math.abs(a - b) <= gap) return true;
        if (!camera) return false;
        int reach = Math.round(gap * .75f);
        for (int x = Math.max(a, b) - reach; x <= Math.min(a, b) + reach; x++) {
            if (continuousRule(gray, width, x, upper, lower, gap)) return true;
        }
        return false;
    }

    private static boolean continuousRule(byte[] gray, int width, int x, StaffRun upper, StaffRun lower, float gap) {
        if (!verticalRuleAt(gray, width, x, upper.top, lower.bottom, gap)) return false;
        int ink = 0;
        for (int y = upper.top; y <= lower.bottom; y++)
            if ((gray[y * width + x] & 255) <= RAW_BARLINE_DARK) ink++;
        return ink >= .9f * (lower.bottom - upper.top + 1);
    }

    // Clefs can hide the start of both label tracks. Verify every column of the
    // missing header on the camera source before accepting a farther left rule.
    private static boolean recessedOpening(byte[] labels, byte[] gray, int width, int height,
            StaffRun upper, StaffRun lower, float gap) {
        int left = Math.min(upper.left, lower.left);
        int right = Math.max(upper.left, lower.left);
        int first = Math.max(0, right - Math.round(4 * gap));
        for (int x = left - Math.round(gap); x >= first; x--) {
            if (!continuousRule(gray, width, x, upper, lower, gap)) continue;
            return countLabel(labels, width, height, NOTEHEAD, x, right, upper.top, lower.bottom) == 0
                    && continuousHeader(gray, width, height, upper, x)
                    && continuousHeader(gray, width, height, lower, x);
        }
        return false;
    }

    private static boolean continuousHeader(byte[] gray, int width, int height, StaffRun row, int start) {
        int open = 0;
        for (int x = start + 1; x < row.left; x++) {
            int dark = 0, light = 0;
            for (int line = 0; line < 5; line++) {
                int y = Math.round(row.top + line * row.gap);
                if (y < 1 || y + 1 >= height) return false;
                int at = y * width + x;
                if ((gray[at] & 255) <= 220 || (gray[at - width] & 255) <= 220
                        || (gray[at + width] & 255) <= 220) dark++;
                if (line < 4) {
                    int middle = Math.round(y + row.gap * .5f);
                    if (middle >= height) return false;
                    if ((gray[middle * width + x] & 255) > 220) light++;
                }
            }
            if (dark < 4) return false;
            if (light >= 2) open++;
        }
        return 2 * open >= row.left - start;
    }

    private static CompactStaffRailRecovery.Frame isolatedFrame(
            byte[] labels, byte[] gray, int width, int height, StaffRun row) {
        if (row.right - row.left <= 32 * row.gap || row.boundaries.size() < 4
                || countLabel(labels, width, height, NOTEHEAD, row.left, row.right,
                        row.top, row.bottom) < row.gap * row.gap) return null;
        int[] rules = new int[5];
        for (int line = 0; line < rules.length; line++) rules[line] = Math.round(row.top + line * row.gap);
        var rails = PrintedStaffAdmission.railEvidence(gray, width, height, row.left, row.right,
                row.gap, (line, x) -> rules[line]);
        if (rails.alignedColumns() < rails.columns() * .70f || rails.longestRun() < row.gap * 2) return null;
        return new CompactStaffRailRecovery.Frame(rules, rails.alignedColumns());
    }

    private static boolean fullFrameRuleNear(
            byte[] gray, int width, StaffRun upper, StaffRun lower, int edge, int reach, float gap) {
        for (int x = Math.max(0, edge - reach); x <= Math.min(width - 1, edge + reach); x++)
            if (verticalRuleAt(gray, width, x, upper.top, lower.bottom, gap)) return true;
        return false;
    }

    /** A photographed sheet edge can be a dark vertical rule on the corrected plane.
     * Require two long, well-labelled rows before disowning a bare margin. */
    private static boolean cameraEdgeWithoutStaff(byte[] labels, byte[] source, int width, int height,
            int x, StaffRun a, StaffRun b, float gap) {
        if (labels == null || source == null || labels.length != source.length || gap < 6
                || gap > 32 || width < 48 * gap || Math.min(x, width - 1 - x) > 10 * gap
                || a.right - a.left < 40 * gap || b.right - b.left < 40 * gap
                || Math.min(a.gap, b.gap) < .85f * gap) return false;
        // Staff coordinates use the page center. A fixed inset from the edge can still be outside the paper.
        int side = Math.round(4 * gap), inside = width / 2;
        if (a.left > inside || b.left > inside || a.right < inside || b.right < inside) return false;
        int span = Math.round(6 * gap), delta = Math.round(.6f * gap);
        float area = gap * gap;
        int first = a.top - Math.round(gap * 2), last = b.top + span;
        if (first < delta || last + delta >= height) return false;
        int upper = countLabel(labels, width, height, STAFF, x - side, x + side, first, a.top + span);
        if (upper > area * 1.5f) return false;
        int lowerTop = b.top - Math.round(gap * 2);
        int lower = countLabel(labels, width, height, STAFF, x - side, x + side, lowerTop, last);
        if (lower > area * 1.5f || Math.min(upper, lower) > area * .5f
                || countLabel(labels, width, height, STAFF, inside - span, inside + span, first, a.top + span) < area * 2
                || countLabel(labels, width, height, STAFF, inside - span, inside + span, lowerTop, last) < area * 2)
            return false;
        // A real line can survive in the original even where segmentation missed it.
        int left = Math.max(0, x - side), right = Math.min(width - 1, x + side);
        return !edgeStaffInk(source, width, left, right, first, a.top + span, delta, gap)
                && !edgeStaffInk(source, width, left, right, lowerTop, last, delta, gap);
    }

    private static boolean edgeStaffInk(byte[] source, int width, int left, int right,
            int top, int bottom, int delta, float gap) {
        int stride = delta * width, total = 0;
        for (int y = top; y <= bottom; y++) {
            int line = 0;
            for (int p = y * width + left; p <= y * width + right; p++)
                if ((source[p - stride] & 255) + (source[p + stride] & 255) - 2 * (source[p] & 255) > 90)
                    line++;
            total += line;
            if (line >= 2.5f * gap || total > gap * gap) return true;
        }
        return false;
    }

    /**
     * Finds a bracket or a barline that physically crosses the whitespace between two staves.
     * Looking only beside already plausible boundaries avoids treating lyrics, dynamics, or one
     * unusually long note stem as a system connector. The raw page is used because the model often
     * labels the upper and lower pieces of one shared barline independently.
     */
    private static boolean connectedByVerticalRule(
            byte[] gray, int width, int height, SystemRun upper, StaffRun lower,
            float gap, boolean requireMultipleInteriorRules) {
        return connectedByVerticalRule(gray, width, height, upper, lower, gap, requireMultipleInteriorRules, null, null);
    }

    private static boolean connectedByVerticalRule(
            byte[] gray, int width, int height, SystemRun upper, StaffRun lower,
            float gap, boolean requireMultipleInteriorRules, byte[] labels, byte[] source) {
        int top = Math.max(0, Math.round(upper.bottom + gap * .12f));
        int bottom = Math.min(height - 1, Math.round(lower.top - gap * .12f));
        if (bottom - top < Math.max(3, Math.round(gap * .45f))) return false;
        List<Integer> candidates =
                new ArrayList<>(upper.boundaries.size() + lower.boundaries.size());
        boolean alignedBars = sharedInteriorBarlines(upper.lastStaff, lower, gap);
        boolean alignedOpening = alignedBars || !requireMultipleInteriorRules
                && sharedGridBeyondMeter(upper.lastStaff, lower, labels, gray, source, width, height, gap);
        if (requireMultipleInteriorRules) {
            List<Integer> boundaries = upper.lastStaff.boundaries;
            candidates.addAll(boundaries.subList(1, boundaries.size() - 1));
        } else {
            candidates.addAll(upper.boundaries);
            candidates.addAll(lower.boundaries);
            // Header recognition can inset the reported left edge past a real system bar.
            // Extend that search only when the physical staves agree on the ordered interior bars.
            if (alignedBars) {
                int left = Math.min(upper.lastStaff.left, lower.left);
                candidates.add(left - Math.round(gap * .85f));
            }
        }
        int horizontalTolerance = Math.max(2, Math.round(gap
                * (requireMultipleInteriorRules ? .85f : 1.65f)));
        int firstRule = -1;
        boolean[] checked = new boolean[width];
        for (int candidate : candidates) {
            int left = Math.max(0, candidate - horizontalTolerance);
            int right = Math.min(width - 1, candidate + horizontalTolerance);
            for (int x = left; x <= right; x++) {
                if (checked[x]) continue;
                checked[x] = true;
                if (bottom - top > gap * 10
                        && !tallConnectorOwned(x, upper.lastStaff, lower, gap)) continue;
                // An opening clef can obscure nearby rules. The other bars still align.
                boolean opening = !requireMultipleInteriorRules && alignedOpening
                        && Math.abs(x - upper.lastStaff.left) <= gap * 1.65f
                        && Math.abs(x - lower.left) <= gap * 1.65f;
                int localTop = top, localBottom = bottom;
                if (upper.lastStaff.track != null && lower.track != null) {
                    var high = upper.lastStaff.track.at(x);
                    var low = lower.track.at(x);
                    localTop = Math.max(0, Math.round(high[0] + gap * .12f));
                    localBottom = Math.min(height - 1, Math.round(low[0] - 4 * low[1] - gap * .12f));
                }
                if (localBottom - localTop < Math.max(3, Math.round(gap * .45f))) continue;
                // Only grant the extra tolerance if the raw gutter also contains the rule.
                if (opening && !alignedBars && source != gray
                        && !verticalRuleAt(source, width, x, localTop, localBottom, gap)) opening = false;
                if (verticalRuleAt(gray, width, x, localTop, localBottom, gap)
                        && (horizontalStaffBeside(
                                        gray,
                                        width,
                                        height,
                                        x,
                                        upper.lastStaff.top,
                                        upper.lastStaff.gap,
                                        upper.lastStaff.slope,
                                        upper.lastStaff.track, 170, 3, opening ? .3f : .6f)
                                || staggeredCueBracket(
                                        gray, width, height, x, upper.lastStaff, lower, gap))
                        && horizontalStaffBeside(
                                gray,
                                width,
                                height,
                                x,
                                lower.top,
                                lower.gap,
                                lower.slope,
                                lower.track, 170, 3, opening ? .3f : .6f)) {
                    // A correction can create a strong edge at the photo frame. When the
                    // two rows disagree on their bar grid, the raw margin must also contain ink.
                    boolean frameMargin = Math.min(x, width - 1 - x) <= 3.25f * gap;
                    if (frameMargin && !alignedBars && source != null && source.length == gray.length
                            && !verticalRuleAt(source, width, x, localTop, localBottom, gap)) continue;
                    if (cameraEdgeWithoutStaff(labels, source, width, height, x, upper.lastStaff, lower, gap))
                        continue;
                    if (upper.members.size() > 1 && !requireMultipleInteriorRules
                            && !nearStaffCut(upper.lastStaff.boundaries, x, gap)
                            && !nearStaffCut(lower.boundaries, x, gap)
                            && detachedChord(labels, gray, source, width, x, localTop, localBottom, gap))
                        continue;
                    if (!requireMultipleInteriorRules
                            || (firstRule >= 0 && x - firstRule > gap * 4)) return true;
                    if (firstRule < 0) firstRule = x;
                    break;
                }
            }
        }
        if (!requireMultipleInteriorRules && source != null && source.length == gray.length
                && slantedOpeningConnector(gray, source, width, height, upper.lastStaff, lower, gap)) return true;
        return paleSharedInteriorRules(gray, source, width, height, upper.lastStaff, lower, gap, top, bottom);
    }

    private static void recoverSlantedOpeningDivider(List<SystemRun> systems, byte[] prepared,
            byte[] source, int width, int height) {
        if (prepared == null || source == null || source.length != prepared.length || systems.size() < 3) return;
        var first = systems.get(0);
        if (first.members.size() != 2 || first.boundaries.size() < 3) return;
        var upper = first.firstStaff;
        var lower = first.lastStaff;
        if (upper.track == null || lower.track == null) return;
        float gap = first.gap;
        int left = first.boundaries.get(0), right = first.boundaries.get(1);
        if (gap < 6 || gap > 30 || right-left < 21*gap) return;
        int min = Math.max(5, Math.round(gap*7)), limit = Math.round(gap*1.35f);
        int lo = -1, hi = -1;
        for (int ax = left+min; ax < right-min; ax++) {
            var high = upper.track.at(ax);
            int top = Math.round(high[0]-4*high[1]);
            if (top < 1 || top >= height-gap) continue;
            if (!joinedStroke(prepared, source, width, ax, ax, top, top+Math.round(gap*.85f), gap, .72f)) continue;
            for (int dx = -limit; dx <= limit; dx++) {
                if (Math.abs(dx) < gap*.33f) continue;
                int bx = ax+dx;
                var low = lower.track.at(bx);
                int bottom = Math.round(low[0]);
                if (bottom >= height || bottom-top < gap*8 || bottom-top>gap*28) continue;
                if (!joinedStroke(prepared, source, width, ax, bx, top, bottom, gap, .9f)) continue;
                int x = (ax+bx)/2;
                if (lo == -1) lo = x;
                else if (Math.abs(x-lo)>gap*.55f) return;
                hi = Math.max(hi, x);
            }
        }
        if (hi<lo+1) return;
        var cuts = new ArrayList<Integer>(first.boundaries);
        cuts.add(1, (lo+hi)/2);
        first.boundaries = List.copyOf(cuts);
    }

    static boolean joinedStroke(byte[] gray, byte[] source, int width, int a, int b,
            int firstRow, int lastRow, float gap, float fraction) {
        int flank = Math.max(1, Math.round(gap * .11f)) * 3;
        return joinedStroke(gray, source, width, a, b, firstRow, lastRow, gap, fraction, flank);
    }

    static boolean joinedStroke(byte[] gray, byte[] source, int width, int a, int b,
            int firstRow, int lastRow, float gap, float fraction, int flank) {
        int radius = Math.max(1, Math.round(gap * .11f));
        if (Math.min(a, b) < flank || Math.max(a, b) + flank >= width || lastRow <= firstRow) return false;
        float required = (lastRow - firstRow + 1) * fraction;
        int proved = 0, misses = 0;
        for (int y = firstRow; y <= lastRow; y++) {
            int x = a + Math.round((b - a) * (y - firstRow) / (float) (lastRow - firstRow));
            int at = y * width + x;
            int rawEdge = Math.min(source[at - flank] & 255, source[at + flank] & 255);
            int preparedEdge = Math.min(gray[at - flank] & 255, gray[at + flank] & 255);
            boolean ink = false;
            for (int dx = -radius; dx <= radius; dx++) {
                if ((source[at + dx] & 255) + 12 <= rawEdge && (gray[at + dx] & 255) + 12 <= preparedEdge) {
                    ink = true;
                    break;
                }
            }
            if (ink) {
                proved++;
                misses = 0;
            } else if (++misses > gap * .8f || proved + lastRow - y < required) return false;
        }
        return proved >= required;
    }

    private static boolean slantedOpeningConnector(byte[] gray, byte[] source, int width, int height,
            StaffRun upper, StaffRun lower, float gap) {
        if (upper.track == null || lower.track == null || gap < 6 || gap > 32
                || Math.abs(upper.left - lower.left) > gap * 2.5f
                || Math.min(upper.right-upper.left, lower.right-lower.left) < width * .60f
                || Math.abs(upper.gap-lower.gap) > gap * .18f) return false;
        boolean sharedInterior = false;
        for (int i = 1; i + 1 < upper.boundaries.size(); i++)
            for (int j = 1; j + 1 < lower.boundaries.size(); j++)
                if (Math.abs(upper.boundaries.get(i)-lower.boundaries.get(j)) <= gap * .8f) sharedInterior = true;
        if (!sharedInterior) return false;
        int inset = Math.round(gap * .85f), radius = Math.max(1, Math.round(gap * .11f));
        int flank = radius*3;
        for (int a = upper.left-inset; a <= upper.left+inset; a++) for (int b = lower.left-inset; b <= lower.left+inset; b++) {
            if (Math.min(a, b) < flank || Math.max(a, b)+flank >= width || Math.abs(b-a) < gap * .5f) continue;
            var high = upper.track.at(a);
            var low = lower.track.at(b);
            int y1 = Math.round(high[0]), y2 = Math.round(low[0]-4*low[1]);
            if (y1 < 0 || y2 >= height || y2-y1<gap*3 || y2-y1>gap*17
                    || Math.abs(b-a)>(y2-y1)*.22f) continue;
            if (joinedStroke(gray, source, width, a, b, y1, y2, gap, .87f)) return true;
        }
        return false;
    }

    /** A ledger chord can satisfy the long-run test without reaching the other system. */
    static boolean detachedChord(
            byte[] labels, byte[] gray, byte[] source, int width, int x, int top, int bottom, float gap) {
        if (labels == null || source == null || bottom - top < gap * 4) return false;
        int flank = Math.round(gap * .7f);
        if (x < flank || x + flank >= width) return false;
        int radius = Math.max(1, Math.round(gap * .25f));
        int blank = 0, longest = 0, heads = 0;
        for (int row = top; row <= bottom; row++) {
            int center = row * width + x;
            int light = 0, dark = 255;
            boolean clear = true;
            for (int i = center - flank; i <= center + flank; i++) {
                if (labels[i] == NOTEHEAD) heads++;
                light = Math.max(light, source[i] & 255);
                if (Math.abs(i - center) <= radius) {
                    dark = Math.min(dark, source[i] & 255);
                    if ((gray[i] & 255) <= RAW_BARLINE_DARK) clear = false;
                }
            }
            blank = clear && light - dark < 16 ? blank + 1 : 0;
            longest = Math.max(longest, blank);
        }
        return longest >= gap && heads >= gap * gap * .25f;
    }

    /** Faded rules require two distinct aligned full-height printed dividers. */
    private static boolean paleSharedInteriorRules(
            byte[] gray, byte[] source, int width, int height, StaffRun upper, StaffRun lower,
            float gap, int top, int bottom) {
        if (Math.abs(upper.left - lower.left) > gap * 2.5f
                || Math.abs(upper.right - lower.right) > gap * 2.5f) return false;
        var candidates = new java.util.TreeSet<Integer>();
        candidates.addAll(upper.boundaries);
        candidates.addAll(lower.boundaries);
        int left = Math.max(upper.left, lower.left), right = Math.min(upper.right, lower.right);
        int first = -1;
        int tolerance = Math.max(2, Math.round(gap * .85f));
        for (int center : candidates) {
            if (center - left <= gap * 2 || right - center <= gap * 2) continue;
            for (int x = Math.max(0, center - tolerance); x <= Math.min(width - 1, center + tolerance); x++) {
                if (first >= 0 && x - first <= gap * 4) continue;
                if (!verticalRuleAt(gray, width, x, top, bottom, gap)
                        || !verticalRuleAt(gray, width, x, upper.top, lower.bottom, gap)
                        || !horizontalStaffBeside(gray, width, height, x, upper.top,
                                upper.gap, upper.slope, upper.track, 238, 4)
                        || !horizontalStaffBeside(gray, width, height, x, lower.top,
                                lower.gap, lower.slope, lower.track, 238, 4)) continue;
                if (first >= 0) return true;
                first = x;
                break;
            }
        }
        // A resampled hairline may stay lighter than the absolute bar threshold.
        // Only supplement one intact through-rule on an aligned grid, with local
        // contrast along every quarter of a second connector in both rasters.
        if (first >= 0 && source != null && source != gray && source.length == gray.length
                && Math.abs(upper.gap - lower.gap) <= gap * .12f
                && sharedInteriorBarlines(upper, lower, gap)) {
            for (int i = 1; i + 1 < upper.boundaries.size(); i++) {
                int x = upper.boundaries.get(i);
                if (Math.abs(x - first) <= gap * 4 || Math.abs(x - lower.boundaries.get(i)) > gap * .3f)
                    continue;
                if (joinedDividerAt(upper, lower, source, gray, width, height, x, gap)
                        && horizontalStaffBeside(gray, width, height, x, upper.top,
                                upper.gap, upper.slope, upper.track, 238, 4)
                        && horizontalStaffBeside(gray, width, height, x, lower.top,
                                lower.gap, lower.slope, lower.track, 238, 4)) return true;
            }
        }
        return false;
    }
    /**
     * On a pair joined by printed interior rules, a lone bass-staff cut may
     * lie a few pixels away from the upper staff's aligned note stem.
     */
    private static List<Integer> rejectAdjacentStemCuts(
            List<Integer> lowerCuts, byte[] gray, int width, int height,
            StaffRun upper, StaffRun lower, float gap) {
        if (lowerCuts.size() <= upper.boundaries.size()
                || Math.abs(upper.gap - lower.gap) > gap * .12f
                || Math.abs(upper.left - lower.left) > gap * 2
                || Math.abs(upper.right - lower.right) > gap * 2) return lowerCuts;
        int top = Math.round(upper.bottom + gap * .15f);
        int bottom = Math.round(lower.top - gap * .15f);
        if (bottom - top < gap * 2 || bottom - top > gap * 10) return lowerCuts;
        int tolerance = Math.max(2, Math.round(gap * .3f));
        int intact = 0;
        for (int i = 1; i + 1 < upper.boundaries.size() && intact < 2; i++) {
            int x = upper.boundaries.get(i);
            if (lowerCuts.stream().anyMatch(cut -> Math.abs(cut - x) <= tolerance)
                    && adjacentVerticalRule(gray, width, x, top, bottom, gap, tolerance))
                intact++;
        }
        if (intact < 2) return lowerCuts;
        List<Integer> kept = new ArrayList<>(lowerCuts.size());
        kept.add(lowerCuts.get(0));
        for (int i = 1; i + 1 < lowerCuts.size(); i++) {
            int x = lowerCuts.get(i);
            boolean shared = upper.boundaries.stream().anyMatch(cut -> Math.abs(cut - x) <= gap * .85f);
            if (shared || adjacentVerticalRule(gray, width, x, top, bottom, gap, tolerance)
                    || !adjacentClosedHead(gray, width, height, x, upper, tolerance)) kept.add(x);
        }
        kept.add(lowerCuts.get(lowerCuts.size() - 1));
        return List.copyOf(kept);
    }

    private static boolean adjacentVerticalRule(
            byte[] gray, int width, int column, int top, int bottom, float gap, int tolerance) {
        for (int x = Math.max(0, column - tolerance); x <= Math.min(width - 1, column + tolerance); x++)
            if (verticalRuleAt(gray, width, x, top, bottom, gap)) return true;
        return false;
    }

    private static boolean adjacentClosedHead(
            byte[] gray, int width, int height, int column, StaffRun staff, int tolerance) {
        for (int x = Math.max(0, column - tolerance); x <= Math.min(width - 1, column + tolerance); x++) {
            float delta = staff.slope * (x - width * .5f);
            if (ClosedHeadBarlineGuard.attached(gray, width, height, x, Math.round(staff.top + delta),
                    Math.round(staff.bottom + delta), staff.gap)) return true;
        }
        return false;
    }

    /** A long interior stroke joins two staves only at a bar independently found in both. */
    private static boolean tallConnectorOwned(int x, StaffRun upper, StaffRun lower, float gap) {
        // The existing opening search may begin outside an inset clef/header.
        if (x <= Math.min(upper.left, lower.left) + gap * 1.7f) return true;
        return upper.boundaries.stream().anyMatch(bar -> Math.abs(bar - x) <= gap * .85f)
                && lower.boundaries.stream().anyMatch(bar -> Math.abs(bar - x) <= gap * .85f);
    }

    /** Full-page engraved systems can lose a barline on one stave despite shared full-height rules. */
    private static boolean pageHeightEngraving(
            StaffRun upper, StaffRun lower, int width, int height, float verticalGap, float gap) {
        return verticalGap >= height * .45f
                && Math.min(upper.right - upper.left, lower.right - lower.left) >= width * .6f
                && Math.abs(upper.left - lower.left) <= gap * 2.5f
                && Math.abs(upper.right - lower.right) <= gap * 2.5f
                && Math.min(upper.boundaries.size(), lower.boundaries.size()) >= 4;
    }

    // A vertical stroke of the time signature can split only one staff. The
    // remaining grid can still support an obscured opening rule. Do not change
    // the cuts or treat the meter itself as a connection across the gutter.
    private static boolean sharedGridBeyondMeter(StaffRun a, StaffRun b, byte[] labels,
            byte[] gray, byte[] source, int width, int height, float gap) {
        if (labels == null || gray == null || source == null || source.length != gray.length
                || Math.abs(a.left - b.left) > 2.5f * gap || Math.abs(a.gap - b.gap) > .15f * gap)
            return false;
        boolean extraOnFirst = a.boundaries.size() > b.boundaries.size();
        var longer = extraOnFirst ? a.boundaries : b.boundaries;
        var shorter = extraOnFirst ? b.boundaries : a.boundaries;
        if (shorter.size() < 4 || longer.size() != shorter.size() + 1
                || !sameInteriorAndClosingColumns(longer.subList(1, longer.size()), shorter, gap)) return false;
        int cut = longer.get(1);
        return meterAtOpeningCut(a, labels, gray, source, width, height, cut)
                && meterAtOpeningCut(b, labels, gray, source, width, height, cut);
    }

    private static boolean meterAtOpeningCut(StaffRun staff, byte[] labels, byte[] gray, byte[] source,
            int width, int height, int cut) {
        float gap = staff.gap;
        int radius = Math.round(gap * .8f);
        if (cut - staff.left < 3.5f * gap || cut - staff.left > 10 * gap
                || countLabel(labels, width, height, CLEF_OR_KEY, staff.left, cut - radius,
                        staff.top, staff.bottom) < gap * gap
                || countLabel(labels, width, height, SYMBOL, cut - radius, cut + radius,
                        staff.top, staff.bottom) < gap * gap
                || countLabel(labels, width, height, NOTEHEAD, staff.left, cut + radius,
                        staff.top, staff.bottom) != 0
                || countLabel(labels, width, height, STEM_OR_REST, cut - radius, cut + radius,
                        staff.top, staff.bottom) != 0) return false;
        return stackedOpenFours(gray, width, height, cut, staff.top, gap)
                && (gray == source || stackedOpenFours(source, width, height, cut, staff.top, gap));
    }

    private static boolean sharedInteriorBarlines(StaffRun upper, StaffRun lower, float gap) {
        List<Integer> a = upper.boundaries, b = lower.boundaries;
        if (a.size() < 4 || a.size() != b.size()
                || Math.abs(upper.left - lower.left) > gap * 2.5f
                || Math.abs(upper.right - lower.right) > gap * 2.5f) return false;
        for (int i = 1; i < a.size() - 1; i++)
            if (Math.abs(a.get(i) - b.get(i)) > gap * .85f) return false;
        return true;
    }

    /** An inset, unbarred semantic lane can be expression ink between genuinely joined staves. */
    private static boolean unsupportedInsetConnectorLane(
            byte[] gray, int width, int height, StaffRun inset, StaffRun upper, StaffRun lower,
            PrintedStaffAdmission.Evidence evidence) {
        float gap = Math.max(upper.gap, lower.gap);
        if (evidence.alignedColumns() != 0 || inset.boundaries.size() != 2
                || inset.left < Math.max(upper.left, lower.left) + gap * 2
                || inset.right > Math.min(upper.right, lower.right) - gap * 2
                || lower.top - upper.bottom > gap * MAX_CONNECTED_STAFF_SEPARATION_GAPS
                || !sharedInteriorBarlines(upper, lower, gap)
                || !connectedByVerticalRule(gray, width, height, new SystemRun(upper), lower, gap, false))
            return false;
        return !InteriorStaffScaleEvidence.printedFragments(
                gray, width, height, inset.left, inset.right, inset.gap,
                (line, x) -> inset.top + line * inset.gap + inset.slope * (x - width * .5f),
                Math.max(Math.round(inset.gap * 3), (inset.right - inset.left + 7) / 8));
    }

    /** A wide two-bar system can prove its union with its two edges and sole middle divider. */
    private static boolean completeShortSystemFrame(
            byte[] gray, int width, int height, StaffRun upper, StaffRun lower, float gap, int boundaryCount) {
        if (gray == null || upper.boundaries.size() != boundaryCount || lower.boundaries.size() != boundaryCount)
            return false;
        int margin = Math.max(2, Math.round(gap * .85f));
        int top = Math.max(0, Math.round(upper.bottom + gap * .12f));
        int bottom = Math.min(height - 1, Math.round(lower.top - gap * .12f));
        for (int i = 0; i < boundaryCount; i++) {
            int a = upper.boundaries.get(i), b = lower.boundaries.get(i);
            if (Math.abs(a - b) > margin) return false;
            if (i > 0 && (a - upper.boundaries.get(i - 1) < gap * 4
                    || b - lower.boundaries.get(i - 1) < gap * 4)) return false;
            // The rail detector can leave the physical opening or closing rule just outside its frame.
            int reach = i > 0 && i + 1 < boundaryCount ? margin : Math.round(gap * 1.65f);
            int left = Math.max(0, Math.max(a, b) - reach);
            int right = Math.min(width - 1, Math.min(a, b) + reach);
            boolean connects = false;
            for (int x = left; x <= right && !connects; x++)
                connects = verticalRuleAt(gray, width, x, top, bottom, gap)
                        && horizontalStaffBeside(gray, width, height, x,
                                upper.top, upper.gap, upper.slope, upper.track)
                        && horizontalStaffBeside(gray, width, height, x,
                                lower.top, lower.gap, lower.slope, lower.track);
            if (!connects) return false;
        }
        return true;
    }

    /** The measured rail start may be inset by a clef even though a pale staff joins its bracket. */
    private static boolean insetPrintedLeftConnector(
            byte[] gray, int width, int height, StaffRun upper, StaffRun lower,
            float gap) {
        int top = upper.bottom + Math.round(gap * .12f);
        int bottom = lower.top - Math.round(gap * .12f);
        if (bottom - top < gap * 2 || Math.abs(upper.gap - lower.gap) > gap * .12f
                || Math.abs(upper.left - lower.left) > gap * 4.25f
                || Math.abs(upper.right - lower.right) > gap * 2
                || bottom - top > gap * 9 || matchingInteriorBars(upper, lower, gap) < 3)
            return false;
        int first = Math.max(0, Math.max(upper.left, lower.left) - Math.round(gap * 4.5f));
        int last = Math.min(upper.left, lower.left) + Math.round(gap * 1.2f);
        int start = upper.top - Math.round(gap * .8f);
        int finish = lower.bottom + Math.round(gap * .8f);
        if (start < 0 || finish >= height) return false;
        int radius = Math.max(1, Math.round(gap * .16f));
        for (int x = first; x <= last; x++) {
            if (!verticalRuleAt(gray, width, x, top, bottom, gap)) continue;
            boolean clear = true;
            for (int row : new int[] {start, finish})
                for (int c = Math.max(0, x - radius);
                        c < Math.min(width, x + radius + 1); c++)
                    if ((gray[row * width + c] & 255) < RAW_BARLINE_DARK) clear = false;
            if (clear && paleRightRules(gray, width, height, x, upper)
                    && paleRightRules(gray, width, height, x, lower)) return true;
        }
        return false;
    }

    private static int matchingInteriorBars(StaffRun upper, StaffRun lower, float gap) {
        int matched = 0;
        int first = 1;
        for (int i = 1; i + 1 < upper.boundaries.size(); i++) {
            int column = upper.boundaries.get(i);
            while (first + 1 < lower.boundaries.size()
                    && lower.boundaries.get(first) < column - gap * .6f) first++;
            if (first + 1 < lower.boundaries.size()
                    && Math.abs(column - lower.boundaries.get(first)) <= gap * .6f) {
                matched++;
                first++;
            }
        }
        return matched;
    }

    private static boolean paleRightRules(
            byte[] gray, int width, int height, int x, StaffRun staff) {
        float gap = staff.gap;
        int start = x + Math.round(gap * .9f);
        int end = Math.min(width, x + Math.round(gap * 4.75f));
        if (end - start < gap * 3) return false;
        int radius = Math.max(2, Math.round(gap * .25f));
        int flank = Math.max(2, Math.round(gap * .33f));
        for (int line = 0; line < 5; line++) {
            int hits = 0;
            for (int column = start; column < end; column++) {
                int predicted = Math.round(staff.top + line * gap
                        + staff.slope * (column - width * .5f));
                for (int y = Math.max(flank, predicted - radius);
                        y <= Math.min(height - 1 - flank, predicted + radius); y++) {
                    int ink = gray[y * width + column] & 255;
                    if (ink <= 225 && (gray[(y - flank) * width + column] & 255) >= ink + 12
                            && (gray[(y + flank) * width + column] & 255) >= ink + 12) {
                        hits++;
                        break;
                    }
                }
            }
            if (hits * 2 < end - start) return false;
        }
        return true;
    }

    /** Restore one boundary only when the two physical rulers end their own full ink columns. */
    private static List<Integer> recoverPalePairedBars(
            List<Integer> boundaries, byte[] gray, int width, int height,
            StaffRun upper, StaffRun lower, float gap) {
        var recovered = new ArrayList<Integer>();
        int margin = Math.round(gap * 6);
        for (int i = 1; i + 1 < boundaries.size(); i++) {
            int left = boundaries.get(i), right = boundaries.get(i + 1);
            if (right - left < gap * 25) continue;
            int start = -1, end = -1;
            boolean ambiguous = false;
            for (int x = left + margin; x <= right - margin; x++) {
                if (!isolatedPaleRule(gray, width, height, x, upper)
                        || !isolatedPaleRule(gray, width, height, x, lower)) continue;
                if (start < 0) start = x;
                else if (x > end + 1 || x - start > gap * .75f) {
                    ambiguous = true;
                    break;
                }
                end = x;
            }
            if (start < 0 || ambiguous) continue;
            int cut = Math.round((start + end) * .5f);
            if (!ClosedHeadBarlineGuard.attached(gray, width, height, cut, upper.top, upper.bottom, upper.gap)
                    && !ClosedHeadBarlineGuard.attached(gray, width, height, cut, lower.top, lower.bottom, lower.gap))
                recovered.add(cut);
        }
        if (recovered.isEmpty() || boundaries.size() + recovered.size() > 32) return boundaries;
        recovered.addAll(boundaries);
        recovered.sort(Integer::compare);
        return List.copyOf(recovered);
    }

    private static boolean isolatedPaleRule(byte[] gray, int width, int height, int x, StaffRun staff) {
        int radius = Math.max(1, Math.round(staff.gap * .13f));
        int flank = Math.max(radius + 1, Math.round(staff.gap * .85f));
        float delta = staff.slope * (x - width * .5f);
        int top = Math.round(staff.top + delta), bottom = Math.round(staff.bottom + delta);
        int clearance = Math.round(staff.gap * .65f);
        if (x < flank || x + flank >= width || top - clearance < 0 || bottom + clearance >= height)
            return false;
        for (int y : new int[] {top - clearance, bottom + clearance})
            for (int c = x - radius; c <= x + radius; c++)
                if ((gray[y * width + c] & 255) < 218) return false;
        int misses = 0, maxMisses = (bottom - top + 1) / 16;
        for (int y = top; y <= bottom; y++) {
            int offset = y * width + x;
            int ink = 255;
            for (int dx = -radius; dx <= radius; dx++)
                ink = Math.min(ink, gray[offset + dx] & 255);
            boolean narrow = false;
            if (ink <= 194) {
                int left = 0, right = 0;
                for (int dx = radius + 1; dx <= flank; dx++) {
                    left = Math.max(left, gray[offset - dx] & 255);
                    right = Math.max(right, gray[offset + dx] & 255);
                }
                narrow = Math.min(left, right) - ink >= 24;
            }
            if (!narrow && ++misses > maxMisses) return false;
        }
        return true;
    }

    /** A reduced staff can enter after the first bar of its full-sized partner.
     * Its system bracket still starts at the partner's left edge. Require the
     * nested extent, shared bars and bounded bracket ends before joining it. */
    private static boolean staggeredCueBracket(
            byte[] gray, int width, int height, int x, StaffRun upper, StaffRun lower, float gap) {
        if (upper.slope != 0
                || lower.slope != 0
                || upper.gap < lower.gap * .6f
                || upper.gap > lower.gap * .9f
                || upper.left < lower.left + gap * 8
                || upper.right - upper.left > (lower.right - lower.left) * .85f
                || Math.abs(upper.right - lower.right) > gap * 2
                || Math.abs(x - lower.left) > gap * 1.7f
                || upper.boundaries.size() < 3) return false;
        for (int boundary : upper.boundaries) {
            boolean shared = false;
            for (int other : lower.boundaries)
                if (Math.abs(boundary - other) <= gap * .9f) {
                    shared = true;
                    break;
                }
            if (!shared) return false;
        }
        if (!horizontalStaffBeside(
                gray, width, height, upper.left, upper.top, upper.gap, upper.slope)) return false;
        int top = Math.max(0, Math.round(upper.top)),
                bottom = Math.min(height - 1, Math.round(lower.bottom));
        if (!verticalRuleAt(gray, width, x, top, bottom, gap)) return false;
        int margin = Math.max(3, Math.round(gap * .75f));
        // A page crease continues beyond the system; a bracket ends beside its rules.
        if (top - margin < 0 || bottom + margin >= height) return false;
        int radius = Math.max(1, Math.round(gap * .16f));
        for (int row : new int[] {top - margin, bottom + margin})
            for (int column = Math.max(0, x - radius);
                    column <= Math.min(width - 1, x + radius);
                    column++) if ((gray[row * width + column] & 255) < 205) return false;
        return true;
    }

    /** A crease can cross every system, but it does not join their five printed rules. */
    private static boolean horizontalStaffBeside(
            byte[] gray, int width, int height, int x, float top, float gap, float slope) {
        return horizontalStaffBeside(gray, width, height, x, top, gap, slope, null);
    }

    /** Connector ownership follows the same local five-rule frame as measure geometry. */
    private static boolean horizontalStaffBeside(
            byte[] gray,
            int width,
            int height,
            int x,
            float top,
            float gap,
            float slope,
            StaffPitchTrack track) {
        return horizontalStaffBeside(gray, width, height, x, top, gap, slope, track, 170, 3);
    }

    private static boolean horizontalStaffBeside(
            byte[] gray, int width, int height, int x, float top, float gap, float slope,
            StaffPitchTrack track, int maximumInk, int minimumRules) {
        return horizontalStaffBeside(gray, width, height, x, top, gap, slope, track, maximumInk, minimumRules, .6f);
    }

    private static boolean horizontalStaffBeside(
            byte[] gray, int width, int height, int x, float top, float gap, float slope,
            StaffPitchTrack track, int maximumInk, int minimumRules, float nearCoverage) {
        // Keep an already proved affine connection; local tracks add curved-rule evidence.
        if (track != null && horizontalStaffBeside(gray, width, height, x, top, gap, slope, null, maximumInk, minimumRules, nearCoverage))
            return true;
        int radius = Math.max(2, Math.round(gap * .25f));
        for (int side : new int[] {-1, 1}) {
            int supported = 0;
            for (int line = 0; line < 5; line++) {
                int samples = 0, hits = 0;
                for (int offset = Math.round(gap * 2); offset <= Math.round(gap * 6); offset++) {
                    int xx = x + side * offset;
                    if (xx < 0 || xx >= width) continue;
                    samples++;
                    float[] local = track == null ? null : track.at(xx);
                    int yy =
                            Math.round(
                                    local == null
                                            ? top + line * gap + slope * (xx - width * .5f)
                                            : local[0] - (4 - line) * local[1]);
                    if (thinHorizontalInk(gray, width, height, xx, yy, radius, gap, maximumInk)) hits++;
                }
                int nearSamples = 0, nearHits = 0;
                for (int offset = 0; offset <= Math.round(gap); offset++) {
                    int xx = x + side * offset;
                    if (xx < 0 || xx >= width) continue;
                    nearSamples++;
                    float[] local = track == null ? null : track.at(xx);
                    int yy =
                            Math.round(
                                    local == null
                                            ? top + line * gap + slope * (xx - width * .5f)
                                            : local[0] - (4 - line) * local[1]);
                    if (thinHorizontalInk(gray, width, height, xx, yy, radius, gap, maximumInk)) nearHits++;
                }
                if (samples >= gap * 2
                        && hits >= samples * .35f
                        && nearSamples >= gap * .5f
                        && nearHits >= nearSamples * nearCoverage) supported++;
            }
            if (supported >= minimumRules) return true;
        }
        return false;
    }

    static boolean thinHorizontalInk(
            byte[] gray, int width, int height, int x, int row, int radius, float gap) {
        return thinHorizontalInk(gray, width, height, x, row, radius, gap, 170);
    }

    private static boolean thinHorizontalInk(
            byte[] gray, int width, int height, int x, int row, int radius, float gap, int maximumInk) {
        int flank = Math.max(2, Math.round(gap * .32f));
        for (int y = Math.max(flank, row - radius);
                y <= Math.min(height - 1 - flank, row + radius);
                y++) {
            int ink = gray[y * width + x] & 255;
            if (ink <= maximumInk
                    && (gray[(y - flank) * width + x] & 255) >= ink + 12
                    && (gray[(y + flank) * width + x] & 255) >= ink + 12) return true;
        }
        return false;
    }

    static boolean verticalRuleAt(
            byte[] gray, int width, int centerX, int top, int bottom, float gap) {
        int radius = Math.max(1, Math.round(gap * .16f));
        int edgeBand = Math.max(2, Math.round(gap * .42f));
        int inkStart = Math.max(0, centerX - radius);
        int inkEnd = Math.min(width, centerX + radius + 1);
        int flank = Math.max(radius + 2, Math.round(gap * .85f));
        int leftStart = Math.max(0, centerX - flank);
        int leftEnd = centerX - radius;
        int rightStart = centerX + radius + 1;
        int rightEnd = Math.min(width, centerX + flank + 1);
        if (leftStart >= leftEnd || rightStart >= rightEnd) return false;

        int blankLimit = Math.max(1, Math.round(gap * .18f));
        int rows = bottom - top + 1, darkRows = 0, longest = 0, run = 0, blanks = 0;
        float minimumDarkRows = rows * .66f;
        float minimumRun = rows * .72f;
        boolean touchesTop = false, touchesBottom = false;
        for (int y = top; y <= bottom; y++) {
            if (!touchesTop && y > top + edgeBand) return false;
            if (darkRows + (bottom - y + 1) < minimumDarkRows) return false;
            int row = y * width;
            int ink = 255;
            for (int x = inkStart; x < inkEnd && ink > 0; x++)
                ink = Math.min(ink, gray[row + x] & 0xff);
            // On a shaded page the stroke still needs lighter paper on both sides.
            boolean dark = ink <= RAW_BARLINE_DARK
                    && hasLightPixel(gray, row + leftStart, row + leftEnd, ink + 24)
                    && hasLightPixel(gray, row + rightStart, row + rightEnd, ink + 24);
            if (dark) {
                darkRows++;
                run += blanks + 1;
                blanks = 0;
                longest = Math.max(longest, run);
                if (y <= top + edgeBand) touchesTop = true;
                if (y >= bottom - edgeBand) touchesBottom = true;
                if (touchesTop && touchesBottom && darkRows >= minimumDarkRows && longest >= minimumRun)
                    return true;
            } else if (++blanks > blankLimit) {
                run = 0;
                blanks = 0;
            }
        }
        return false;
    }

    private static boolean hasLightPixel(byte[] gray, int start, int end, int minimum) {
        for (int i = start; i < end; i++) {
            if ((gray[i] & 0xff) >= minimum) return true;
        }
        return false;
    }

    /** An unmatched, interrupted downstem can extend from a ledger note through a full staff. */
    private static List<Integer> withoutOwnedLedgerStems(List<Integer> own,
            List<Integer> other, StaffRun staff, byte[] labels, byte[] gray, int width, int height,
            boolean stackedBeam) {
        List<Integer> retained = null;
        for (int i = 1; i + 1 < own.size(); i++) {
            int x = own.get(i);
            float tolerance = staff.gap * .75f;
            if (nearStaffCut(other, x, tolerance)
                    || !nearStaffCut(other, own.get(i + 1), tolerance)) continue;
            boolean precedingCut = nearStaffCut(other, own.get(i - 1), tolerance);
            boolean precedingOpening = i == 1
                    && Math.abs(other.get(0) - own.get(0)) <= staff.gap * 1.65f;
            if (!precedingCut && !precedingOpening) continue;
            float[] track = staff.track == null ? null : staff.track.at(x);
            float gap = track == null ? staff.gap : track[1];
            float top = track == null ? staff.top + staff.slope * (x - width * .5f)
                    : track[0] - 4 * gap;
            boolean interrupted = !stackedBeam && precedingCut
                    && LedgerStemEvidence.interruptedLedgerDownstem(labels, gray, width, height, x, top, gap);
            if (!interrupted && !LedgerStemEvidence.leaningLedgerBeamStem(labels, gray, width, height, x, top, gap, stackedBeam)
                    && (!precedingCut || stackedBeam
                            || !LedgerStemEvidence.leaningLedgerBeamStem(labels, gray, width, height, x, top, gap, true)))
                continue;
            if (retained == null) retained = new ArrayList<>(own);
            retained.remove(Integer.valueOf(x));
        }
        return retained == null ? own : List.copyOf(retained);
    }

    private static boolean nearStaffCut(List<Integer> boundaries, int x, float tolerance) {
        for (int candidate : boundaries)
            if (Math.abs(candidate - x) <= tolerance) return true;
        return false;
    }

    /** A barline can be faint on only one stave of a grand staff. Once the staves are known to
     * align, retain the union of their independently detected boundaries instead of selecting
     * whichever stave happened to produce the larger list. */
    // A compact clef/key mask can reach through the first rest. An eighth
    // cannot supply the second lobe and descending foot required here.
    static int protectOpeningSixteenth(byte[] labels, byte[] gray, int w, int h, StaffRun staff,
            int rawLeft, int playableLeft, int firstHead) {
        if (gray == null || labels == null || gray.length != (long)w*h || labels.length != gray.length
                || firstHead < playableLeft || firstHead-playableLeft > staff.gap
                || playableLeft-rawLeft < 2.65f*staff.gap) return playableLeft;
        float bottom = staff.bottom + staff.slope*(playableLeft-w*.5f), gap = staff.gap;
        if (staff.track != null) {
            var phase = staff.track.at(playableLeft);
            bottom = phase[0];
            gap = phase[1];
        }
        if (!(gap>=8 && gap<=25) || !Float.isFinite(bottom)) return playableLeft;
        float left = Math.max(rawLeft+2.8f*gap, playableLeft-3.2f*gap);
        var glyph = RawBeamedTwoBulbRests.dyadPrefixInk(labels,gray,gray,w,h,left,
                firstHead-left+.45f*gap,bottom,gap,false);
        if (playableLeft-rawLeft < 4*staff.gap || glyph == null || glyph.right() >= playableLeft
                || glyph.left() < rawLeft + 2.6f * gap) {
            // When the edge bisects the rest, the head limits the search
            // on the right. Demand a distinct clef mask to its left.
            left = Math.max(rawLeft + 1.1f * gap, playableLeft - 3.2f * gap);
            glyph = RawBeamedTwoBulbRests.dyadPrefixInk(labels, gray, gray, w, h, left,
                    firstHead - left + .45f * gap, bottom, gap, false);
            if (glyph == null || glyph.left() < rawLeft + 1.25f * gap
                    || glyph.left() >= playableLeft || glyph.right() < playableLeft
                    || glyph.right() >= firstHead
                    || countLabel(labels, w, h, CLEF_OR_KEY, Math.round(glyph.left() - 3.5f * gap),
                            Math.round(glyph.left() - .25f * gap), Math.round(bottom - 4 * gap),
                            Math.round(bottom)) < .9f * gap * gap) return playableLeft;
        }
        return Math.min(playableLeft,Math.round(glyph.left()-.42f*gap));
    }

    // The final staff's search area can include a printer number below the
    // opening clef. Do not let a stray mask there reopen the clef as music.
    static int beforeOpeningClef(byte[] labels, byte[] gray, int w, int h, int first,
            int left, int right, int headerRight, int top, int bottom, float staffBottom, float gap) {
        if (gray == null || first < left || first - left > gap || gap < 8 || gap > 24
                || bottom <= staffBottom + 3.25f * gap || headerRight < first + 3.2f * gap)
            return first;
        if (!clippedOpeningClef(labels, gray, w, h, Math.round(first + 3.2f * gap), staffBottom, gap))
            return first;
        return MeasureHeaderEvidence.firstHeaderHead(labels, w, h, left, right, top,
                Math.round(staffBottom + 3.25f * gap), gap);
    }

    // A clef/key label can extend onto the first accidental or the rest itself.
    // Preserve the optical attack before trimming. A flat has an upright and a
    // sixteenth rest has ink in the space above its lower bulb.
    static int protectOpeningEighth(byte[] gray, int w, int h, StaffRun staff,
            int rawLeft, int playableLeft, int firstHead) {
        return protectOpeningEighth(null, gray, w, h, staff, rawLeft, playableLeft, firstHead);
    }

    // The percentile-based staff extent can begin in the right edge of the clef.
    // Count the excluded clef only after confirming its crown, body and tail.
    private static boolean clippedOpeningClef(byte[] labels, byte[] gray, int w, int h,
            int left, float bottom, float gap) {
        int x0 = Math.round(left - 3.2f * gap);
        int y0 = Math.round(bottom - 5.35f * gap), y1 = Math.round(bottom + .95f * gap);
        if (labels == null || labels.length != gray.length || x0 < 0 || left >= w || y0 < 0 || y1 >= h)
            return false;
        int rows = 0, ink = 0, right = x0;
        for (int y = y0; y <= y1; y++) {
            int before = ink;
            for (int x = x0; x <= left; x++) {
                int i = y * w + x;
                if (labels[i] == CLEF_OR_KEY && (gray[i] & 255) < 150) {
                    ink++;
                    right = Math.max(right, x);
                }
            }
            if (ink > before) rows++;
        }
        return left - right < .5f * gap && rows >= 6 * gap && ink >= 3 * gap * gap;
    }

    static int protectOpeningEighth(byte[] labels, byte[] gray, int w, int h, StaffRun staff,
            int rawLeft, int playableLeft, int firstHead) {
        if (gray == null || gray.length != (long) w * h || playableLeft - rawLeft < 2.2f * staff.gap)
            return playableLeft;
        float bottom = staff.bottom + staff.slope * (playableLeft - w * .5f), gap = staff.gap;
        if (staff.track != null) {
            var frame = staff.track.at(playableLeft);
            bottom = frame[0];
            gap = frame[1];
        }
        if (!(gap >= 8 && gap <= 24) || !Float.isFinite(bottom)) return playableLeft;
        int limit = Math.round(playableLeft - 3.2f * gap);
        int left = Math.max(Math.round(rawLeft + 2.9f * gap), limit);
        if (left > limit && clippedOpeningClef(labels, gray, w, h, rawLeft, bottom, gap))
            left = Math.max(Math.round(rawLeft + 1.35f * gap), limit);
        int right = Math.round(playableLeft + .75f * gap);
        if (firstHead >= 0) {
            // A clipped rest can brush a header mask. Retain the full
            // isolated-ink test and never search through the first attack.
            float inset = firstHead >= playableLeft && firstHead-playableLeft <= .25f*gap ? .25f : .5f;
            right = Math.min(right, Math.round(firstHead - inset * gap));
        }
        int first = -1, last = -1, bestY = -1;
        for (int x = left; x < right; x++) {
            if (x < gap + 2 || x + gap >= w) continue;
            float middle = bottom - 2 * gap + staff.slope * (x - playableLeft);
            for (int y = Math.round(middle - 1.2f * gap); y <= Math.round(middle + 2.6f * gap); y++) {
                if (y < 2 * gap || y + gap >= h || !isolatedEighthInk(gray, w, x, y, gap)) continue;
                if (first < 0) {
                    first = x;
                    bestY = y;
                }
                if (x - first > .55f * gap || Math.abs(y - bestY) > .52f * gap) return playableLeft;
                last = x;
            }
        }
        if (first < 0) return playableLeft;
        return Math.min(playableLeft, Math.round((first + last) * .5f - gap));
    }

    static boolean isolatedEighthInk(byte[] gray, int w, int x, int y, float gap) {
        return isolatedEighthInk(gray, w, x, y, gap, 1, Float.NaN);
    }

    // At small sizes, the upper edge of the blank-space probe can round
    // onto a fourth staff line. Trim only the measured edge of a full rule.
    private static int upperEighthRule(byte[] gray, int w, int x, int top, float gap, float paper, float slope) {
        int radius = Math.round(gap);
        int trim = 0;
        for (int row = top - 1; row < top + (int) (.16f * gap); row++) {
            int ink = 0;
            for (int dx = -radius; dx <= radius; dx++) {
                int y = Math.round(row + slope * dx);
                if (y < 0) return 0;
                if ((gray[y * w + x + dx] & 255) < 165 * paper) ink++;
            }
            if (ink >= (trim == 0 ? .85f : .75f) * (2 * radius + 1)) trim = Math.max(1, row - top + 1);
            else if (row >= top) break;
        }
        return trim;
    }

    static boolean isolatedEighthInk(byte[] gray, int w, int x, int y, float gap, float paper, float slope) {
        return isolatedEighthInk(gray, w, x, y, gap, paper, slope, null);
    }

    static boolean isolatedEighthInk(byte[] gray, int w, int x, int y, float gap, float paper, float slope,
            byte[] source) {
        return isolatedEighthInk(gray, w, x, y, gap, paper, slope, source, false);
    }

    static boolean isolatedEighthInk(byte[] gray, int w, int x, int y, float gap, float paper, float slope,
            byte[] source, boolean besideSign) {
        int bulb = 0, sides = 0, tail = 0, diagonal = 0;
        int pad = Math.round(gap * .48f);
        for (int dy = Math.round(-.68f * gap); dy <= -.17f * gap; dy++) {
            int k = (y + dy) * w + x;
            if ((gray[k] & 255) >= 120 * paper || (gray[k - pad] & 255) >= 120 * paper) continue;
            bulb++;
            if ((gray[k - Math.round(.95f * gap)] & 255) > 160 * paper
                    && (gray[k + Math.round(.55f * gap)] & 255) > 160 * paper) sides++;
        }
        if (bulb < .29f * gap) return false;
        if (sides < .18f * gap) {
            if (!besideSign) return false;
            // Between a stem and an accidental the far flank may fall inside the
            // sign. Require a continuous paper channel beside the upper bulb.
            int run = 0, needed = Math.max(3, Math.round(gap * .23f));
            int left = Math.round(.95f * gap), right = Math.round(.33f * gap);
            for (int dy = Math.round(-.75f * gap); dy <= -.28f * gap && run < needed; dy++) {
                int k = (y + dy) * w + x;
                run = (gray[k - pad] & 255) < 120 * paper
                        && (gray[k - left] & 255) > 160 * paper
                        && (gray[k + right] & 255) > 160 * paper
                        && (gray[k + right - 1] & 255) > 160 * paper ? run + 1 : 0;
            }
            if (run < needed) return false;
        }
        for (int dy = (int) Math.ceil(.17f * gap); dy <= Math.round(.78f * gap); dy++) {
            int k = (y + dy) * w + x - Math.round(.66f * dy);
            if ((gray[k] & 255) >= 115 * paper || (gray[k - pad] & 255) <= 150 * paper || (gray[k + pad] & 255) <= 150 * paper) continue;
            tail++;
            if ((gray[(y + dy) * w + x + Math.round(.18f * gap)] & 255) > 140 * paper) diagonal++;
        }
        if (tail < .34f * gap || diagonal < .24f * gap) return false;
        int above = 0;
        int top = y - Math.round(1.75f * gap);
        if (Float.isFinite(slope)) top += upperEighthRule(gray, w, x, top, gap, paper, slope);
        for (int row = top; row < y - Math.round(1.24f * gap); row++)
            for (int col = x - Math.round(.75f * gap); col < x + Math.round(.52f * gap); col++)
                if ((gray[row * w + col] & 255) < 125 * paper && ++above >= .055f * gap * gap) return false;
        for (int col = x - Math.round(.95f * gap); col < x + Math.round(.32f * gap); col++) {
            int upright = 0;
            for (int row = y - Math.round(1.48f * gap); row < y - Math.round(.34f * gap); row++) {
                int at = row * w + col;
                int ink = gray[at] & 255;
                // Paper correction may join the bulb to a staff line. On the registered
                // retry, count faint upright pixels only if also dark on the original.
                if (ink < 125 * paper && (source == null || ink < 100 * paper || (source[at] & 255) < 125)
                        && ++upright > .80f * gap) return false;
            }
        }
        return true;
    }

    /** A signature between a closing repeat and the following opening rule owns no time.
     * Keep its pixels in the following region so the normal meter reader can still see them. */
    private static boolean interiorRepeatMeter(byte[] labels, byte[] gray, int width, int height,
            SystemRun system, int left, int right) {
        float gap = system.gap;
        if (gray == null || system.members.size() != 1 || gap < 9 || gap > 28
                || left < 0 || right >= width || right - left < gap * 3 || right - left > gap * 5) return false;
        int top = system.top, bottom = system.bottom;
        if (system.firstStaff.track != null) {
            var phase = system.firstStaff.track.at((left + right) / 2);
            top = Math.round(phase[0] - 4 * phase[1]);
            bottom = Math.round(phase[0]);
            gap = phase[1];
        }
        int margin = Math.round(.5f * gap);
        if (countLabel(labels, width, height, NOTEHEAD, left + margin, right - margin,
                top - margin, bottom + margin) > 2) return false;
        var rules = PrintedRepeatGlyphs.provedColumns(gray, width, height, top, bottom, gap);
        int first = rules.nextSetBit(Math.max(0, left - margin));
        if (first < 0 || first > left + margin) return false;
        int[] rows = {top, Math.round(top + gap), Math.round(top + 2 * gap), Math.round(top + 3 * gap), bottom};
        var staff = new MeterSignatureGeometry.SignatureStaff(new RawStaffLineDetector.StaffLines(rows, gap), 0);
        var window = new MeterSignatureGeometry.MeterWindow(staff, left, right);
        for (var crop : MeterCandidateSearch.candidates(labels, gray, width, height,
                ignored -> true, null, List.of(), null, List.of(window))) {
            if (crop.left() <= left + margin || crop.right() >= right - margin) continue;
            var reading = MeterFontMatcher.readCrop(gray, width, height, crop);
            if (!reading.text().isBlank() && Math.min(reading.topScore(), reading.bottomScore()) >= .84f)
                return true;
        }
        return false;
    }

    private static void addMeasures(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            SystemRun system,
            List<MeasureRegion> output,
            float headTop,
            float headBottom,
            boolean lastSystem,
            SelectedMeasureOrigins origins,
            Consumer<MeasureRegion> onProvisionalMeasure) {
        List<Integer> boundaries = system.boundaries;
        int openingRegionCount = output.size();
        int openingRepeatInkRight = -1;
        boolean skippedOpeningHeader = false;
        ScoreMeterChange openingMeter = null;
        int openingMeterCut = -1;
        for (int index = 0; index + 1 < boundaries.size(); index++) {
            int rawLeft = boundaries.get(index), rawRight = boundaries.get(index + 1);
            if (index > 0 && index + 2 < boundaries.size()
                    && interiorRepeatMeter(labels, gray, width, height, system, rawLeft, rawRight))
                rawRight = boundaries.get((++index) + 1);
            if (index == 0 && rawRight == system.untimedHeaderCut) continue;
            if (gray != null && index + 2 == boundaries.size() && system.members.size() == 1
                    && system.lastStaff.track != null) {
                float[] phase = system.lastStaff.track.at(rawRight);
                int closing = CurvedStaffTail.closingBarAfterBeamedTail(
                        labels, gray, width, height, rawRight, phase[0], system.gap);
                if (closing > rawRight && StaffEndpointInk.clippedClosingHead(labels, width, height, rawRight, closing,
                        system.top, system.bottom, system.gap, system.lastStaff.slope)) rawRight = closing;
            }
            float shiftLeft = system.slope * (rawLeft - width / 2f);
            float shiftRight = system.slope * (rawRight - width / 2f);
            float top =
                    Math.max(
                            0f,
                            (system.top + Math.min(shiftLeft, shiftRight) - system.gap * 2.1f)
                                    / height);
            float bottom =
                    Math.min(
                            1f,
                            (system.bottom + Math.max(shiftLeft, shiftRight) + system.gap * 2.1f)
                                    / height);
            if (system.firstStaff.track != null) {
                float[] a = index == 0 && system.openingUpper != null ? system.openingUpper.at(rawLeft)
                                : system.firstStaff.track.at(rawLeft),
                        b = system.firstStaff.track.at(rawRight);
                top =
                        Math.max(
                                0,
                                (Math.min(a[0] - 4 * a[1], b[0] - 4 * b[1]) - system.gap * 2.1f)
                                        / height);
            }
            if (system.lastStaff.track != null) {
                float[] a = index == 0 && system.openingLower != null ? system.openingLower.at(rawLeft)
                                : system.lastStaff.track.at(rawLeft),
                        b = system.lastStaff.track.at(rawRight);
                bottom = Math.min(1, (Math.max(a[0], b[0]) + system.gap * 2.1f) / height);
            }
            if (origins != null && system.members.size() == 1) {
                var staff = system.firstStaff;
                var frame = origins.member(staff, staff.gap, staff.left, staff.right, staff.slope, staff.track);
                var opening = frame == null ? null : frame.recoveredOpening;
                if (opening != null && rawRight <= opening.formerLeft()) {
                    var measured = opening.pitch().track();
                    var a = measured.at(rawLeft);
                    var b = measured.at(rawRight);
                    top = Math.max(0, (Math.min(a[0] - 4*a[1], b[0] - 4*b[1]) - system.gap*2.1f) / height);
                    bottom = Math.min(1, (Math.max(a[0], b[0]) + system.gap*2.1f) / height);
                }
            }
            int inset = Math.max(2, Math.round(system.gap * 0.55f));
            int playableLeft = rawLeft + inset;
            if (index == 0) {
                // Only the compact header immediately after the left staff edge can be a clef,
                // key, or time signature. Searching the entire first measure lets an isolated
                // class-3 mistake beside a later note chop most of that measure away.
                int headerLimit =
                        Math.min(
                                rawRight,
                                rawLeft + Math.max(Math.round(system.gap * 8f), width / 30));
                int headerRight =
                        MeasureHeaderEvidence.rightmostLabel(
                                labels,
                                width,
                                height,
                                CLEF_OR_KEY,
                                rawLeft,
                                headerLimit,
                                Math.round(system.top - system.gap * 2f),
                                Math.round(system.bottom + system.gap * 2f));
                if (headerRight >= 0)
                    playableLeft =
                            Math.max(
                                    playableLeft,
                                    headerRight + Math.max(2, Math.round(system.gap * 0.8f)));
                // A stray accidental/clef label beside the first note must not
                // crop that note out of the playable measure. A substantial
                // notehead in the header window is the stopping point.
                int firstHead =
                        MeasureHeaderEvidence.firstHeaderHead(
                                labels,
                                width,
                                height,
                                rawLeft,
                                headerLimit,
                                Math.round(headTop),
                                Math.round(headBottom),
                                system.gap);
                if (firstHead < 0 && system.members.size() > 1 && headerRight >= 0)
                    firstHead = MeasureHeaderEvidence.alignedOpeningHeads(
                            labels, width, height, rawLeft, headerLimit, system.members);
                if (lastSystem && system.members.size() == 1 && firstHead >= 0)
                    firstHead = beforeOpeningClef(labels, gray, width, height, firstHead, rawLeft,
                            headerLimit, headerRight, Math.round(headTop), Math.round(headBottom),
                            system.bottom, system.gap);
                if (firstHead < 0 && gray != null && lastSystem && system.members.size() == 1
                        && boundaries.size() <= 3 && rawRight - rawLeft <= system.gap * 22f) {
                    // On a short terminal staff, distant background labels are not clef ink.
                    // Stay beyond the initial clef and key positions and within the printed frame.
                    int staffTop = Math.round(system.top - system.gap * 1.5f);
                    int staffBottom = Math.round(system.bottom + system.gap * 1.1f);
                    firstHead = MeasureHeaderEvidence.firstHeaderHead(
                            labels, width, height, rawLeft + Math.round(system.gap * 4.25f),
                            headerLimit, staffTop, staffBottom, system.gap);
                }
                if (system.members.size() == 1) {
                    int clipped = clippedOpeningChord(labels, gray, width, height,
                            system.firstStaff, rawLeft, firstHead);
                    if (clipped < 0)
                        clipped = clippedOpeningLedgerHead(labels, gray, width, height,
                                system.firstStaff, rawLeft, firstHead);
                    if (clipped < 0)
                        clipped = clippedSlopingOpeningHead(labels, gray, width, height,
                                system.firstStaff, rawLeft, firstHead);
                    if (clipped >= 0) firstHead = clipped;
                }
                if (firstHead >= 0) {
                    int headLeft = Math.max(0, firstHead - Math.max(2, Math.round(system.gap * .12f)));
                    // Never reopen the leading margin for the bulb of a
                    // complete bass clef followed by a proven numeral stack.
                    if (system.members.size() != 1 || firstHead + 2 * system.gap >= playableLeft
                            || !PairedStaffHeader.bassMeterAtCut(labels, gray, width, height, rawLeft,
                                    Math.round(headerRight + system.gap * 1.7f), system.top, system.gap,
                                    Math.round(headTop), Math.round(headBottom)))
                        playableLeft = Math.min(playableLeft, headLeft);
                }
                if (system.members.size() == 1 && rawRight - playableLeft >= 3 * system.gap) {
                    playableLeft = protectOpeningEighth(labels, gray, width, height, system.firstStaff,
                            rawLeft, playableLeft, firstHead);
                    playableLeft = protectOpeningSixteenth(labels, gray, width, height, system.firstStaff,
                            rawLeft, playableLeft, firstHead);
                }
            }
            if (index == 0 && system.openingRepeat != null)
                playableLeft = Math.max(playableLeft, system.openingRepeat.right() + 1);
            int playableRight = rawRight - inset;
            if (lastSystem && index > 0 && index + 2 == boundaries.size()
                    && pairedTerminalCourtesyTail(labels, gray, width, height, system, rawLeft,
                            rawRight, playableLeft, playableRight, headTop, headBottom)) continue;
            if (index > 0 && index + 2 == boundaries.size()
                    && unprintedTailAfterClosingRule(labels, gray, width, height,
                            system, rawLeft, playableLeft, playableRight,
                            Math.min(Math.round(top * height), Math.round(headTop)),
                            Math.max(Math.round(bottom * height), Math.round(headBottom)))) continue;
            if (!lastSystem && index > 0 && index + 2 == boundaries.size()
                    && pairedPrintedCourtesyKey(labels, gray, width, height, system,
                            playableLeft, playableRight, headTop, headBottom)) continue;
            if (index + 2 == boundaries.size()
                    && index > 0
                    && MeasureHeaderEvidence.courtesySignatureTail(
                            labels,
                            gray,
                            width,
                            height,
                            rawLeft,
                            rawRight,
                            system.firstStaff.top,
                            system.firstStaff.bottom,
                            system.gap,
                            Math.round(headTop),
                            Math.round(headBottom))) continue;
            if (index == 0 && boundaries.size() > 3 && system.members.size() >= 3
                    && playableRight - playableLeft < 4 * system.gap && gray != null
                    && rawRight - rawLeft >= 5 * system.gap && rawRight - rawLeft <= 10 * system.gap
                    && boundaries.get(2) - rawRight > 6 * system.gap
                    && stackedEnsembleMeter(labels, gray, width, height, system, rawLeft, rawRight))
                continue;
            if (index == 0 && boundaries.size() > 2 && system.members.size() == 1
                    && boundaries.get(2) - rawRight > system.gap * 4
                    && PairedStaffHeader.bassMeterAtCut(labels, gray, width, height, rawLeft, rawRight,
                            system.top, system.gap, Math.round(headTop), Math.round(headBottom))) continue;
            // A complete key/meter header can contain a vertical numeral that the model
            // classifies as a barline. It may enclose a tiny symbol-only pocket before the
            // first printed note. That pocket has no musical time and must not add a bar.
            if (index == 0
                    && boundaries.size() > 2
                    && playableRight - playableLeft <= system.gap * 4f
                    && countLabel(
                                    labels,
                                    width,
                                    height,
                                    CLEF_OR_KEY,
                                    rawLeft,
                                    rawRight,
                                    Math.round(system.top - system.gap),
                                    Math.round(system.bottom + system.gap))
                            >= system.gap * 2f
                    && countLabel(
                                    labels,
                                    width,
                                    height,
                                    NOTEHEAD,
                                    playableLeft,
                                    playableRight,
                                    Math.round(headTop),
                                    Math.round(headBottom))
                            <= Math.max(1, Math.round(system.gap * .1f))) {
                int stemInk = countLabel(labels, width, height, STEM_OR_REST,
                        playableLeft, playableRight, system.top, system.bottom);
                if (stemInk == 0 || stemInk <= Math.round(system.gap * .3f)
                        && pairedHeaderMeterAtCut(gray, width, height, system, rawRight)) {
                    skippedOpeningHeader = true;
                    continue;
                }
            }
            if (index == 1 && output.isEmpty() && boundaries.size() > 3
                    && rawLeft - boundaries.get(0) < system.gap * 5
                    && rawRight - rawLeft < system.gap * 10
                    && boundaries.get(3) - rawRight > system.gap * 12
                    && system.members.size() >= 3 && gray != null
                    && ensembleHeader(labels, gray, width, height, system, rawLeft, rawRight))
                continue;
            if (index == 1 && skippedOpeningHeader && boundaries.size() > 3) {
                openingMeter = consecutiveOpeningHeader(labels, gray, width, height, system,
                        playableLeft, playableRight, rawRight, boundaries.get(3),
                        Math.round(headTop), Math.round(headBottom));
                if (openingMeter != null) {
                    openingMeterCut = rawRight;
                    continue;
                }
            }
            if (openingRepeatInkRight >= 0) {
                playableLeft = Math.max(playableLeft, openingRepeatInkRight + 1);
                openingRepeatInkRight = -1;
            } else if (index + 2 < boundaries.size() && output.size() == openingRegionCount) {
                int nextRight = boundaries.get(index + 2) - inset;
                if (index == 0 && openingRepeatMeterPocket(labels, gray, width, height, system,
                        playableLeft, playableRight, rawRight, nextRight, top, bottom)) continue;
                openingRepeatInkRight = openingRepeatKeyPocket(labels, gray, width, height, system,
                        boundaries.get(0), playableLeft, playableRight, rawRight, nextRight, top, bottom);
                if (openingRepeatInkRight >= 0) continue;
            }
            if (index == 0 && boundaries.size() > 2
                    && outsideOpeningConnector(
                            labels, gray, width, height, system, rawLeft, rawRight,
                            Math.round(headTop), Math.round(headBottom))) continue;
            if (playableRight - playableLeft >= Math.max(6, Math.round(system.gap * 2.2f))) {
                if (index == 0 && output.isEmpty() && lastSystem && system.members.size() == 2
                        && gray != null && playableLeft - rawLeft >= system.gap * 5) {
                    playableLeft = PairedStaffHeader.protectOpening(labels, gray, width, height,
                            playableLeft, playableRight, top, bottom, system.gap);
                }

                var region =
                        new MeasureRegion(
                                playableLeft / (float) width,
                                playableRight / (float) width,
                                top,
                                bottom);
                output.add(region);
                if (onProvisionalMeasure != null) onProvisionalMeasure.accept(region);
                if (origins != null) {
                    var members = new ArrayList<SelectedMeasureOrigins.PhysicalMember>();
                    for (StaffRun member : system.members)
                        members.add(
                                origins.member(
                                        member,
                                        member.gap,
                                        member.left,
                                        member.right,
                                        member.slope,
                                        member.track));
                    if (index == 0 && system.openingRepeat != null && members.size() == 2)
                        for (var member : members) member.openingRepeat = system.openingRepeat;
                    origins.emitted(system, members, region, rawLeft, rawRight,
                            output.size() == 1 && rawLeft == openingMeterCut ? openingMeter : null);
                }
            }
        }
    }

    // A detached opening connector can leave the clefs and key in their own segment.
    // Require separate, repeated stacked digits at the cut, never a connecting rule.
    // A stack of printed digits can be mistaken for the opening barline.
    // Require both bowls in all four spaces on several independent staves.
    private static boolean stackedEnsembleMeter(byte[] labels, byte[] gray, int width, int height,
            SystemRun system, int left, int cut) {
        int radius = Math.round(system.gap * 1.5f);
        if (cut < radius || cut + radius >= width) return false;
        for (int x = cut - radius; x <= cut + radius; x++)
            if (verticalRuleAt(gray, width, x, system.top, system.bottom, system.gap)) return false;
        int copies = 0;
        for (var member : system.members) {
            float[] phase = member.track == null ? null : member.track.at(cut);
            float g = phase == null ? member.gap : phase[1];
            float bottom = phase == null ? member.bottom + member.slope * (cut - width * .5f) : phase[0];
            int top = Math.round(bottom - 4 * g);
            if (countLabel(labels, width, height, CLEF_OR_KEY, left, cut - radius,
                    top, Math.round(bottom)) < g * 2) return false;
            if (stackedBowls(gray, width, height, cut, top, g)) copies++;
        }
        return copies >= 3 && copies * 4 >= system.members.size() * 3;
    }

    static boolean stackedBowls(byte[] gray, int w, int h, int cut, int top, float gap) {
        if (gray == null || gray.length != (long) w * h || !(gap >= 8 && gap <= 36)
                || cut < 2 * gap || cut + 2 * gap >= w || top < 0 || top + 4 * gap >= h) return false;
        for (int shift=-3; shift<=3; shift++) {
            int matched = 0, holes = 0;
            for (int space=0; space<4; space++) {
                int row = w * (top + Math.round((space+.5f)*gap));
                int center = cut + Math.round(shift*.1f*gap);
                int left = 0, right = 0;
                if ((gray[row + center] & 255) > 160) holes++;
                for (int i=Math.round(.20f*gap); i<=.95f*gap; i++) {
                    if ((gray[row+center-i]&255)<155) left++;
                    if ((gray[row+center+i]&255)<155) right++;
                }
                if (left >= .24f*gap && right >= .24f*gap
                        && (gray[row+center-Math.round(1.14f*gap)]&255)>155
                        && (gray[row+center+Math.round(1.14f*gap)]&255)>155) matched++;
            }
            if (matched == 4 && holes >= 3) return true;
        }
        return false;
    }

    private static boolean ensembleHeader(byte[] labels, byte[] gray, int width, int height,
            SystemRun system, int left, int cut) {
        float gap = system.gap;
        int radius = Math.round(gap * .5f);
        if (cut < radius || cut + radius >= width) return false;
        for (int x = cut - radius; x <= cut + radius; x++)
            if (verticalRuleAt(gray, width, x, system.top, system.bottom, gap)) return false;
        int copies = 0;
        for (var member : system.members) {
            float[] phase = member.track == null ? null : member.track.at(cut);
            float g = phase == null ? member.gap : phase[1];
            float bottom = phase == null ? member.bottom + member.slope * (cut - width * .5f) : phase[0];
            int top = Math.round(bottom - 4 * g);
            if (countLabel(labels, width, height, CLEF_OR_KEY, left, cut - radius,
                    top, Math.round(bottom)) < g * 2) return false;
            if (stackedOpenFours(gray, width, height, cut, top, g)) copies++;
        }
        return copies >= 3 && copies * 4 >= system.members.size() * 3;
    }

    static boolean stackedOpenFours(byte[] gray, int width, int height, int cut, int top, float gap) {
        int r = Math.round(gap);
        if (r < 6 || top < 0 || top + 4 * gap >= height || cut < r || cut + r >= width) return false;
        // Open fours have a left diagonal above the crossbar and a right foot below.
        for (int half = 0; half < 2; half++) {
            float diagonal = 0;
            for (int band = 0; band < 2; band++) {
                int y0 = top + Math.round((2 * half + (band == 0 ? .46f : 1.51f)) * gap);
                int y1 = y0 + Math.round(gap * .18f);
                int ink = 0, moment = 0;
                for (int y = y0; y <= y1; y++)
                    for (int dx = -r; dx <= r; dx++)
                        if ((gray[y * width + cut + dx] & 255) < 160) {
                            ink++;
                            moment += dx;
                        }
                float density = ink / ((2 * r + 1f) * (y1 - y0 + 1));
                if (density < .07f || density > .63f) return false;
                float center = moment / (gap * ink);
                if (band == 0) diagonal = center;
                else if (center - diagonal < .14f) return false;
            }
        }
        return true;
    }

    /** A second short, symbol-only header can follow a rejected clef or key pocket. */
    private static ScoreMeterChange consecutiveOpeningHeader(
            byte[] labels, byte[] gray, int width, int height, SystemRun system,
            int left, int right, int cut, int nextCut, int headTop, int headBottom) {
        float gap = system.gap;
        int span = right - left;
        if (gray == null || system.members.size() != 2 || span < gap * 2f || span > gap * 4.65f
                || nextCut - cut < span * 2.5f
                || countLabel(labels, width, height, NOTEHEAD, left, right, headTop, headBottom) != 0
                || countLabel(labels, width, height, STEM_OR_REST, left, right, headTop, headBottom) != 0)
            return null;
        int radius = Math.round(gap * .35f);
        for (int x = cut - radius; x <= cut + radius; x++)
            if (verticalRuleAt(gray, width, x, system.top, system.bottom, gap)) return null;
        for (var staff : system.members) {
            int top = Math.max(0, Math.round(staff.top + Math.min(0, system.slope * (left - width * .5f))
                    - gap * .65f));
            int bottom = Math.min(height - 1, Math.round(staff.bottom
                    + Math.max(0, system.slope * (cut - width * .5f)) + gap * .65f));
            if (countLabel(labels, width, height, CLEF_OR_KEY, left, cut, top, bottom) < gap * 2f)
                return null;
        }
        float shift = system.slope * (cut - width * .5f);
        int upper = Math.round(system.firstStaff.top + shift);
        int lower = Math.round(system.lastStaff.top + shift);
        for (var crop : MeterChangeDetector.candidates(labels, gray, width, height)) {
            float center = (crop.left() + crop.right()) * .5f;
            if (crop.left() < left || Math.abs(center - cut) > gap * .75f
                    || Math.abs(crop.gap() - gap) > gap * .15f) continue;
            int dy;
            if (Math.abs(crop.firstLine() - upper) <= gap * .6f) dy = lower - upper;
            else if (Math.abs(crop.firstLine() - lower) <= gap * .6f) dy = upper - lower;
            else continue;
            var confirmed = pairedOpeningMeter(gray, width, height, crop, dy);
            if (confirmed != null) return confirmed;
        }
        return null;
    }

    static ScoreMeterChange pairedOpeningMeter(byte[] gray, int width, int height,
            MeterChangeDetector.Crop first, int dy) {
        if (first.top() + dy < 0 || first.bottom() + dy >= height) return null;
        var reading = MeterFontMatcher.readCrop(gray, width, height, first);
        if (reading.text().isBlank() || Math.min(reading.topScore(), reading.bottomScore()) < .82f)
            return null;
        var peer = new MeterChangeDetector.Crop(first.left(), first.top() + dy, first.right(),
                first.bottom() + dy, first.firstLine() + dy, first.gap());
        var other = MeterFontMatcher.readCrop(gray, width, height, peer);
        if (!reading.text().equals(other.text()) || Math.min(other.topScore(), other.bottomScore()) < .82f
                || !reading.text().matches("[1-9][0-9]?/(?:1|2|4|8|16|32)")) return null;
        int slash = reading.text().indexOf('/');
        int numerator = Integer.parseInt(reading.text().substring(0, slash));
        return numerator <= 32
                ? new ScoreMeterChange(0, numerator, Integer.parseInt(reading.text().substring(slash + 1)))
                : null;
    }

    /** A few stray stem pixels can belong to a printed meter that was split into a false bar. */
    private static boolean pairedHeaderMeterAtCut(
            byte[] gray, int width, int height, SystemRun system, int cut) {
        if (gray == null || system.members.size() != 2) return false;
        float gap = system.gap;
        int radius = Math.round(gap * .35f);
        for (int x = cut - radius; x <= cut + radius; x++)
            if (verticalRuleAt(gray, width, x, system.top, system.bottom, gap)) return false;
        for (int x = cut - Math.round(gap * .65f); x < cut; x++)
            if (staffHasThreeOverFour(gray, width, height, system.firstStaff, x)
                    && staffHasThreeOverFour(gray, width, height, system.lastStaff, x))
                return true;
        return false;
    }

    private static boolean staffHasThreeOverFour(
            byte[] gray, int width, int height, StaffRun staff, int x) {
        float[] local = staff.track == null ? null : staff.track.at(x);
        float gap = local == null ? staff.gap : local[1];
        float bottom = local == null ? staff.bottom + staff.slope * (x - width * .5f) : local[0];
        return StaffMeterCounterInk.threeOverFourCounters(gray, width, height, x,
                Math.round(bottom - 4 * gap), Math.round(bottom), gap);
    }

    // A dark incoming repeat may be fused to the key signature in the model
    // mask. Require the two strokes across the inter-staff gap and all four
    // dots on their locally measured spaces, independently on both images.
    record RepeatInk(int left, int right, int top, int bottom) {}

    static RepeatInk joinedRepeat(byte[] labels, byte[] prepared, byte[] source, int width, int height,
            int origin, int end, float gap, float upperTop, float lowerBottom) {
        int top = Math.round(upperTop), bottom = Math.round(lowerBottom);
        if (origin < 0 || end > width || !(gap >= 10 && gap <= 28)
                || top < 0 || bottom >= height || bottom - top < 10 * gap || bottom - top > 19 * gap
                || prepared == source || source == null || prepared == null || labels == null
                || prepared.length != (long) width * height || source.length != prepared.length
                || labels.length != prepared.length) return null;
        int limit = Math.min(end - Math.round(5 * gap), origin + Math.round(17 * gap));
        int start = origin + Math.round(7 * gap);
        int first = -1, last = -1, run = 0;
        for (int x = start; x < limit; x++) {
            int ink = 0;
            for (int y = top; y <= bottom; y++) {
                int at = y * width + x;
                if ((source[at] & 255) < 145 && (prepared[at] & 255) < 145) ink++;
                if (y - top - ink > .12f * (bottom - top)) break;
            }
            if (ink >= .88f * (bottom - top + 1)) {
                run++;
                continue;
            }
            if (run == 0) continue;
            int left = x - run;
            if (run >= .44f * gap && run <= gap) {
                first = left;
                last = x;
            } else if (first >= 0 && run >= .12f * gap && run <= .38f * gap
                    && left - last >= .1f * gap && left - last <= .65f * gap) {
                int a = Math.round(top + 4 * gap), b = Math.round(bottom - 4 * gap);
                int stop = first - Math.round(1.5f * gap);
                if (countLabel(labels, width, height, CLEF_OR_KEY, origin, stop, top, a) < gap * gap
                        || countLabel(labels, width, height, CLEF_OR_KEY, origin, stop, b, bottom) < gap * gap
                        || MeasureHeaderEvidence.firstHeaderHead(labels, width, height, origin,
                                stop, top - Math.round(2 * gap), a + Math.round(2 * gap), gap) >= 0
                        || MeasureHeaderEvidence.firstHeaderHead(labels, width, height, origin,
                                stop, b - Math.round(2 * gap), bottom + Math.round(2 * gap), gap) >= 0) return null;
                int high = printedDots(prepared, source, width, x, top, gap);
                int low = printedDots(prepared, source, width, x, b, gap);
                if (high >= 0 && low >= 0 && Math.abs(high - low) <= .35f * gap)
                    return new RepeatInk(first, Math.max(high, low), top, bottom);
                return null;
            }
            run = 0;
        }
        return null;
    }

    static int printedDots(byte[] a, byte[] b, int w, int edge, int top, float gap) {
        int right = 0;
        for (float space = 1.5f; space <= 2.5f; space++) {
            int start = -1, last = -1;
            for (int x = edge; x < edge + 1.9f * gap; x++) {
                int ink = 0;
                for (int y = Math.round(top + (space - .19f) * gap);
                        y <= Math.round(top + (space + .19f) * gap); y++) {
                    int at = y * w + x;
                    if ((a[at] & 255) < 145 && (b[at] & 255) < 145) ink++;
                }
                if (ink < .22f * gap) continue;
                if (start < 0 && x - edge < .24f * gap) continue;
                if (start < 0) start = x;
                if (last >= 0 && x - last > 2) return -1;
                last = x;
            }
            if (start < edge + .28f * gap || last - start + 1 < .32f * gap
                    || last - start + 1 > .95f * gap || last > edge + 1.65f * gap
                    || right != 0 && Math.abs(right - last) > .23f * gap) return -1;
            right = Math.max(right, last);
        }
        return right;
    }

    /** Establish that a joined divider terminates a header before a bar gets time. */
    private static void markUntimedJoinedHeaders(List<SystemRun> systems, byte[] labels, byte[] gray,
            byte[] source, int width, int height) {
        if (source == null || gray == null || source == gray || source.length != gray.length) return;
        for (var row : systems) {
            if (row.members.size() != 2 || row.boundaries.size() < 3 || row.gap < 10 || row.gap > 28) continue;
            var hi = row.firstStaff;
            var lo = row.lastStaff;
            if (hi.track == null || lo.track == null || Math.abs(hi.gap - lo.gap) >= row.gap * .12f) continue;
            int origin = row.boundaries.get(0), cut = row.boundaries.get(1), next = row.boundaries.get(2);
            float gap = row.gap;
            if (cut - origin > 16 * gap)
                row.openingRepeat = joinedRepeat(labels, gray, source, width, height, origin, cut,
                        gap, hi.top, lo.bottom);
            if (cut - origin < gap * 5 || cut - origin > gap * 16 || next - cut < gap * 5) continue;
            var u = hi.track.at(cut);
            var l = lo.track.at(cut);
            int top = Math.round(u[0]), bottom = Math.round(l[0] - 4 * l[1]);
            if (top < 0 || bottom >= height || bottom - top < gap * 1.5f) continue;
            boolean joined = false;
            int radius = Math.round(gap * .4f);
            for (int x = cut - radius; x <= cut + radius && !joined; x++)
                joined = verticalRuleAt(source, width, x, top, bottom, gap)
                        && verticalRuleAt(gray, width, x, top, bottom, gap);
            if (!joined) continue;
            int upperFace = staffStrokeFace(hi.track, source, gray, width, height, cut, gap);
            int lowerFace = staffStrokeFace(lo.track, source, gray, width, height, cut, gap);
            if (upperFace < 0 || lowerFace < 0 || Math.abs(upperFace - lowerFace) > gap * .85f) continue;
            int sample = cut - Math.round(gap * 2.05f);
            var observedU = pocketStaffRules(gray, width, height, hi, sample);
            var observedL = pocketStaffRules(gray, width, height, lo, sample);
            if (observedU == null || observedL == null) continue;
            float headerGap = (observedU[4] - observedU[0] + observedL[4] - observedL[0]) / 8f;
            boolean raw = PairedStaffHeader.registeredHeaderBeforeRule(labels, source, width, height, origin, headerGap,
                    hi.track, lo.track, upperFace, lowerFace);
            boolean prepared = PairedStaffHeader.registeredHeaderBeforeRule(labels, gray, width, height, origin, headerGap,
                    hi.track, lo.track, upperFace, lowerFace);
            if (raw && prepared || !raw && !prepared
                    && PairedStaffHeader.offsetTreblePrefix(labels, source, width, height, origin, headerGap,
                            hi.track, lo.track, upperFace, lowerFace)
                    && PairedStaffHeader.offsetTreblePrefix(labels, gray, width, height, origin, headerGap,
                            hi.track, lo.track, upperFace, lowerFace)) row.untimedHeaderCut = cut;
        }
    }

    private static int staffStrokeFace(StaffPitchTrack track, byte[] source, byte[] gray,
            int width, int height, int cut, float gap) {
        int run = 0;
        int minimum = Math.max(2, Math.round(gap * .18f));
        for (int x = Math.max(0, cut - Math.round(gap * 1.9f)); x <= Math.min(width - 1, cut); x++) {
            var f = track.at(x);
            int top = Math.round(f[0] - 4 * f[1]), bottom = Math.round(f[0]);
            if (top < 0 || bottom >= height) return -1;
            int common = 0;
            for (int y = top; y <= bottom; y++) {
                int at = y * width + x;
                if ((source[at] & 255) < 145 && (gray[at] & 255) < 145) common++;
            }
            run = common >= (bottom - top + 1) * .78f ? run + 1 : 0;
            if (run >= minimum) return x - run + 1;
        }
        return -1;
    }

    private static int openingRepeatKeyPocket(byte[] labels, byte[] gray, int width, int height,
            SystemRun system, int origin, int left, int right, int cut, int nextRight, float top, float bottom) {
        float gap = system.gap;
        if (gray == null || system.members.size() != 2 || gap < 10 || gap > 28
                || left < 0 || right >= width || nextRight <= cut + gap * 4
                || cut - origin < gap * 5 || cut - origin > gap * 16) return -1;
        var upper = system.firstStaff;
        var lower = system.lastStaff;
        if (Math.abs(upper.gap - lower.gap) >= gap * .12f) return -1;
        int sample = cut - Math.round(gap * 2.05f);
        float[] u = pocketStaffRules(gray, width, height, upper, sample);
        float[] l = pocketStaffRules(gray, width, height, lower, sample);
        if (u == null || l == null || Math.abs((u[4] - u[0]) - (l[4] - l[0])) >= gap * .48f) return -1;
        if (!PairedStaffHeader.keyOnlyRepeatPrefix(labels, gray, width, height, origin, cut,
                u[0], l[0], (u[4] - u[0] + l[4] - l[0]) / 8f)) return -1;
        var staffs = List.of(new PlayingTechniqueDetector.Staff(upper.top, upper.bottom, upper.gap, 0, 2),
                new PlayingTechniqueDetector.Staff(lower.top, lower.bottom, lower.gap, 1, 2));
        var slot = new MeasureRegion(left / (float) width, right / (float) width, top, bottom);
        var music = new MeasureRegion((2 * cut - right) / (float) width, nextRight / (float) width, top, bottom);
        int radius = Math.round(gap * .4f);
        boolean connector = false;
        for (int x = cut - radius; x <= cut + radius && !connector; x++)
            connector = verticalRuleAt(gray, width, x, Math.round(u[4]), Math.round(l[0]), gap);
        if (!connector) return -1;
        int rightmostDot = -1;
        for (var mark : PrintedRepeatGlyphs.detect(gray, width, height, staffs, List.of(slot, music))) {
            if (mark.boundary() != 1 || mark.outgoing() || mark.x() * width < cut - gap * .6f
                    || mark.x() * width > cut + gap * 1.5f) continue;
            int inkRight = PrintedRepeatGlyphs.incomingInkRight(gray, width, height, mark,
                    staffs.get(mark.staffIndex()));
            if (inkRight >= 0 && inkRight < nextRight - gap * 3)
                rightmostDot = Math.max(rightmostDot, inkRight);
        }
        return rightmostDot;
    }

    private static float[] pocketStaffRules(byte[] gray, int width, int height, StaffRun staff, int sample) {
        float[] track = staff.track == null ? null : staff.track.at(sample);
        float gap = track == null ? staff.gap : track[1];
        float top = track == null ? staff.top + staff.slope * (sample - width * .5f) : track[0] - 4 * gap;
        int[] rows = new int[5];
        for (int i = 0; i < rows.length; i++) rows[i] = Math.round(top + i * gap);
        return FiniteBarlineEvidence.connectionStaffRows(gray, width, height, sample, rows, gap, 0);
    }

    /** A meter-only prefix outside an incoming repeat cannot create a silent bar. */
    private static boolean openingRepeatMeterPocket(byte[] labels, byte[] gray, int width, int height,
            SystemRun system, int left, int right, int cut, int nextRight, float top, float bottom) {
        float gap = system.gap;
        if (gray == null || system.members.size() != 2 || gap < 10 || gap > 28
                || left < 0 || right >= width || nextRight <= cut + gap * 4
                || right - left < gap * 2 || right - left > gap * 4.1f) return false;
        int headInk = 0;
        int from = Math.max(0, Math.round(top * height)), to = Math.min(height - 1, Math.round(bottom * height));
        for (int y = from; y <= to; y++)
            for (int x = left; x <= right; x++) {
                int at = y * width + x;
                if ((gray[at] & 255) >= 165) continue;
                if (labels[at] == STEM_OR_REST || labels[at] == NOTEHEAD && ++headInk > 2) return false;
            }
        var upper = system.firstStaff;
        var lower = system.lastStaff;
        var staffs = List.of(new PlayingTechniqueDetector.Staff(upper.top, upper.bottom, upper.gap, 0, 2),
                new PlayingTechniqueDetector.Staff(lower.top, lower.bottom, lower.gap, 1, 2));
        var slot = new MeasureRegion(left / (float) width, right / (float) width, top, bottom);
        var music = new MeasureRegion((2 * cut - right) / (float) width, nextRight / (float) width, top, bottom);
        boolean incoming = PrintedRepeatGlyphs.detect(gray, width, height, staffs, List.of(slot, music))
                .stream().anyMatch(mark -> mark.boundary() == 1 && !mark.outgoing()
                        && Math.abs(mark.x() * width - cut) <= gap
                        && verticalRuleAt(gray, width, Math.round(mark.x() * width), upper.bottom, lower.top, gap));
        if (!incoming) return false;
        var meter = new MeterChangeDetector.Crop[2];
        String text = null;
        for (var crop : MeterChangeDetector.candidates(labels, gray, width, height)) {
            float center = (crop.left() + crop.right()) * .5f;
            if (center < left || center > right || crop.right() > cut
                    || Math.abs(crop.gap() - gap) > gap * .15f) continue;
            int staff = Math.abs(crop.firstLine() - upper.top) <= gap * .5f ? 0
                    : Math.abs(crop.firstLine() - lower.top) <= gap * .5f ? 1 : -1;
            if (staff < 0) continue;
            var reading = MeterFontMatcher.readCrop(gray, width, height, crop);
            if (reading.text().isBlank() || Math.min(reading.topScore(), reading.bottomScore()) < .84f) continue;
            if (text != null && !text.equals(reading.text())) return false;
            text = reading.text();
            if (meter[staff] == null || crop.right() - crop.left() < meter[staff].right() - meter[staff].left())
                meter[staff] = crop;
        }
        return meter[0] != null && meter[1] != null
                && Math.abs(meter[0].left() + meter[0].right() - meter[1].left() - meter[1].right()) <= gap;
    }


    private static boolean outsideOpeningConnector(
            byte[] labels, byte[] gray, int width, int height, SystemRun system,
            int left, int right, int headTop, int headBottom) {
        float gap = system.gap;
        if (gray == null || system.members.size() < 2 || right - left > gap * 4.5f
                || right - left < gap * 2.5f
                || countLabel(labels, width, height, NOTEHEAD,
                        left, right - Math.round(gap * .55f), headTop, headBottom) > 0) return false;
        int radius = Math.round(gap * .55f);
        int from = Math.max(left, right - radius), to = Math.min(width - 1, right + radius);
        for (int x = from; x <= to; x++) {
            if (!verticalRuleAt(gray, width, x, system.top, system.bottom, gap)) continue;
            boolean startsHere = true;
            for (var staff : system.members) {
                if (openingRuleCount(gray, width, height, staff, x, -1) > 1
                        || openingRuleCount(gray, width, height, staff, x, 1) < 4) {
                    startsHere = false;
                    break;
                }
            }
            if (startsHere) return true;
        }
        return false;
    }

    private static int openingRuleCount(
            byte[] gray, int width, int height, StaffRun staff, int edge, int direction) {
        var gap = staff.gap;
        int radius = Math.max(1, Math.round(.17f * gap));
        int first = Math.round(.65f * gap), last = Math.round(1.85f * gap);
        int[] hits = new int[5];
        for (int distance = first; distance <= last; distance++) {
            int x = edge + direction * distance;
            if (x < 0 || x >= width) return 0;
            float[] local = staff.track == null ? null : staff.track.at(x);
            for (int line = 0; line < hits.length; line++) {
                int row = Math.round(local == null
                        ? staff.top + line * gap + staff.slope * (x - width * .5f)
                        : local[0] - (4 - line) * local[1]);
                if (thinHorizontalInk(gray, width, height, x, row, radius, gap)) hits[line]++;
            }
        }
        int rules = 0;
        for (int hit : hits) if (hit >= (last - first + 1) * .65f) rules++;
        return rules;
    }

    /** Both staves must carry a terminal key preview. One independently clean numeral
     * stack can corroborate the other staff's partially mislabelled numeral. */
    private static boolean pairedTerminalCourtesyTail(
            byte[] labels, byte[] gray, int width, int height, SystemRun system,
            int rawLeft, int rawRight, int playableLeft, int playableRight, float headTop, float headBottom) {
        if (gray == null || system.members.size() != 2 || rawRight - rawLeft < system.gap
                || rawRight - rawLeft > system.gap * 16 || playableRight <= playableLeft) return false;
        int extendedRight = Math.min(width - 1, rawRight + Math.round(system.gap * 1.7f));
        int[] starts = new int[2], ends = new int[2], tops = new int[2], bottoms = new int[2];
        float[] gaps = new float[2];
        boolean keysOnly = true;
        for (int i = 0; i < 2; i++) {
            var staff = system.members.get(i);
            float x = (rawLeft + rawRight) * .5f;
            float[] local = staff.track == null ? null : staff.track.at(x);
            float gap = local == null ? staff.gap : local[1];
            float shift = (x - width * .5f) * staff.slope;
            int top = Math.round(local == null ? staff.top + shift : local[0] - 4 * gap);
            int bottom = Math.round(local == null ? staff.bottom + shift : local[0]);
            if (gap < 6 || top < 0 || bottom >= height || bottom <= top) return false;
            keysOnly &= CourtesyKeyTailInk.matches(
                    labels, gray, width, height, playableLeft, playableRight, top, gap);
            // The inset is past the divider even when the stave model includes its edge.
            starts[i] = Math.max(0, Math.round(top - gap * 1.45f));
            ends[i] = Math.min(height - 1, Math.round(bottom + gap * 1.45f));
            tops[i] = top;
            bottoms[i] = bottom;
            gaps[i] = gap;
        }
        // A stack or key on one stave cannot veto music in the interstaff ledger space.
        for (int y = Math.max(0, Math.round(headTop)); y <= Math.min(height - 1, Math.round(headBottom)); y++) {
            boolean inStaff = y >= starts[0] && y <= ends[0] || y >= starts[1] && y <= ends[1];
            for (int x = inStaff ? extendedRight + 1 : playableLeft; x < width; x++)
                if (labels[y * width + x] == NOTEHEAD && (gray[y * width + x] & 255) < 180)
                    return false;
        }
        if (MeterOnlyCourtesyTail.matchesPairedCommonTimeAfterKey(labels, gray, width, height,
                rawLeft, playableLeft, extendedRight, tops, bottoms, gaps)) return true;
        if (MeterOnlyCourtesyTail.pairedMeterPreview(labels, gray, width, height,
                rawLeft, playableLeft, extendedRight, tops, bottoms, gaps)) return true;
        if (rawRight - rawLeft > system.gap * 8) return false;
        if (keysOnly || PairedSharpPreview.matches(labels, gray, width, height,
                rawLeft, extendedRight, tops, bottoms, gaps)) return true;
        boolean cleanMeter = false;
        for (int i = 0; i < 2; i++) {
            float gap = gaps[i];
            int key = 0;
            for (int y = starts[i]; y <= ends[i]; y++)
                for (int x = playableLeft; x <= playableRight; x++)
                    if (labels[y * width + x] == CLEF_OR_KEY && (gray[y * width + x] & 255) < 165) key++;
            if (key < gap * gap || !MeterOnlyCourtesyTail.matchesPairedTerminalSymbols(labels, gray, width, height,
                    playableLeft, extendedRight, tops[i], bottoms[i], gap)) return false;
            cleanMeter |= MeterOnlyCourtesyTail.matchesStackedSymbols(labels, gray, width, height,
                    playableLeft, extendedRight, tops[i], bottoms[i], gap);
        }
        return cleanMeter;
    }

    private static boolean unprintedTailAfterClosingRule(
            byte[] labels, byte[] gray, int width, int height, SystemRun system,
            int rule, int left, int right, int top, int bottom) {
        if (gray == null || left < 0 || right >= width || left > right) return false;
        int firstRow = Math.max(0, top);
        int lastRow = Math.min(height - 1, bottom);
        if (firstRow > lastRow) return false;
        boolean blank = true;
        for (int y = firstRow; y <= lastRow && blank; y++) {
            for (int x = left; x <= right; x++) {
                int pixel = y * width + x;
                if (labels[pixel] != 0 || (gray[pixel] & 255) < 150) {
                    blank = false;
                    break;
                }
            }
        }
        // A scan edge can leave vertical marks after the final rule. Where two
        // or more staves terminate together, test the rail extent rather than
        // requiring the margin to be white.
        if (!blank && (system.members.size() < 2 || right - left > system.gap * 5
                || countLabel(labels, width, height, NOTEHEAD, left, right, firstRow, lastRow)
                        >= Math.max(2, Math.round(system.gap * .45f)))) return false;
        // Confirm the closing rule from source ink on each staff before dropping the tail.
        for (StaffRun staff : system.members) {
            float[] local = staff.track == null ? null : staff.track.at(rule);
            float shift = staff.slope * (rule - width / 2f);
            float gap = local == null ? staff.gap : local[1];
            int first = Math.round(local == null ? staff.top + shift : local[0] - 4 * gap);
            int last = Math.round(local == null ? staff.bottom + shift : local[0]);
            if (first < 0 || last >= height || last <= first
                    || !verticalRuleAt(gray, width, rule, first, last, gap)
                    || ClosedHeadBarlineGuard.attached(gray, width, height, rule, first, last, gap)) {
                return false;
            }
            if (!blank && !staffEndsAtRule(gray, width, height, staff, rule, left, right, gap)) return false;
        }
        return true;
    }

    private static boolean staffEndsAtRule(byte[] gray, int width, int height, StaffRun staff,
            int rule, int left, int right, float gap) {
        int before = rule - Math.round(gap * 1.5f);
        if (before <= staff.left || railCountAt(gray, width, height, staff, before) < 4) return false;
        int step = Math.max(1, Math.round(gap * .33f));
        for (int x = left; x <= right; x += step)
            if (railCountAt(gray, width, height, staff, x) >= 3) return false;
        return true;
    }

    private static int railCountAt(byte[] gray, int width, int height, StaffRun staff, int x) {
        float[] local = staff.track == null ? null : staff.track.at(x);
        float gap = local == null ? staff.gap : local[1];
        float bottom = local == null ? staff.bottom + staff.slope * (x - width * .5f) : local[0];
        int count = 0, radius = Math.max(2, Math.round(gap * .27f));
        for (int i = 0; i < 5; i++)
            if (thinHorizontalInk(gray, width, height, x, Math.round(bottom - i * gap), radius, gap, 205))
                count++;
        return count;
    }

    /** On a system break, real double dividers and independent keys on both staves
     * take ownership of a silent preview before raw notehead recovery can claim its counters. */
    private static boolean pairedPrintedCourtesyKey(
            byte[] labels, byte[] gray, int width, int height, SystemRun system,
            int left, int right, float headTop, float headBottom) {
        if (gray == null || system.members.size() != 2 || right - left < system.gap
                || right - left > system.gap * 6) return false;
        float x = (left + right) * .5f;
        for (var staff : system.members) {
            float[] local = staff.track == null ? null : staff.track.at(x);
            float gap = local == null ? staff.gap : local[1];
            float top = local == null ? staff.top + staff.slope * (x - width * .5f)
                    : local[0] - 4 * gap;
            if (!CourtesyKeyTailInk.matchesSourceOwned(
                    labels, gray, width, height, left, right, Math.round(top), gap)) return false;
        }
        for (int y = Math.max(0, Math.round(headTop)); y <= Math.min(height - 1, Math.round(headBottom)); y++)
            for (int col = left; col < width; col++) {
                int pixel = y * width + col;
                if (labels[pixel] == NOTEHEAD && (gray[pixel] & 255) < 230) return false;
            }
        return true;
    }

    private static boolean continuousStaffExtension(int[] columns, int left, int right) {
        int supported = 0;
        for (int x = left; x <= right; x++) if (columns[x] >= 4) supported++;
        return supported >= (right - left + 1) * .90f;
    }

    /** Preserve a chord clipped where the detected staff begins at its shared upstem. */
    private static int clippedOpeningChord(
            byte[] labels, byte[] gray, int width, int height, StaffRun staff, int edge, int nextHead) {
        float gap = staff.gap;
        if (gray == null || edge != staff.left || gap < 8 || gap > 35
                || nextHead <= edge || nextHead - edge > gap * 4.8f
                || edge - gap * 2.5f < 0 || edge + gap >= width) return -1;
        int near = edge - Math.round(gap * 1.5f);
        int staffTop = Math.round(staff.top - gap), staffBottom = Math.round(staff.bottom + gap);
        if (countLabel(labels, width, height, NOTEHEAD, near, edge - 1, staffTop, staffBottom)
                < gap * gap * .6f) return -1;
        float hint = staff.track == null ? staff.bottom + staff.slope * (edge - width * .5f)
                : staff.track.at(edge)[0];
        var printed = PrintedDirectionStaff.printedRules(gray, width, height, edge, hint, gap);
        if (printed == null || Math.abs(printed[0] - hint) > gap * .7f) return -1;
        gap = printed[1];
        int top = Math.round(printed[0] - gap * 4.15f);
        int bottom = Math.round(printed[0] + gap * .25f);
        if (top < gap * 1.6f || bottom + 1 >= height) return -1;
        for (int x = edge - Math.round(gap * .9f); x <= edge - Math.round(gap * .4f); x++) {
            int start = -1, upper = -1;
            for (int y = top; y <= bottom + 1; y++) {
                int at = y * width + x;
                boolean body = y <= bottom && labels[at] == NOTEHEAD
                        && (labels[at - 1] == NOTEHEAD || labels[at + 1] == NOTEHEAD);
                if (body) {
                    if (start < 0) start = y;
                    continue;
                }
                if (start < 0) continue;
                int center = (start + y - 1) / 2, size = y - start;
                start = -1;
                if (size < gap * .53f || size > gap * 1.34f
                        || !FilledSparseBeamHead.completeInterior(gray, width, height, x, center, gap))
                    continue;
                if (upper >= 0 && center - upper >= gap && center - upper <= gap * 2.7f
                        && openingChordShaft(labels, gray, width, x, edge, upper, center, gap)) {
                    return MeasureHeaderEvidence.firstHeaderHead(labels, width, height, x - Math.round(gap * .8f),
                            x, upper - Math.round(gap * .6f), center + Math.round(gap * .6f), gap);
                }
                upper = center;
            }
        }
        return -1;
    }

    private static boolean openingChordShaft(byte[] labels, byte[] gray, int width, int x,
            int edge, int upper, int lower, float gap) {
        int firstAxis = Math.max(edge - Math.round(gap * .32f), x + Math.round(gap * .34f));
        int lastAxis = Math.min(edge + Math.round(gap * .14f), x + Math.round(gap * .78f));
        int flank = Math.max(3, Math.round(gap * .23f));
        for (int axis = firstAxis; axis <= lastAxis; axis++) {
            int rows = 0, ink = 0, semantic = 0;
            for (int y = upper - Math.round(gap * 1.3f); y <= lower - Math.round(gap * .58f); y++) {
                if (Math.abs(y - upper) <= gap * .55f) continue;
                rows++;
                int at = y * width + axis;
                int tone = Math.min(gray[at - 1] & 255, Math.min(gray[at] & 255, gray[at + 1] & 255));
                if (tone < 175 && Math.min(gray[at - flank] & 255, gray[at + flank] & 255) >= tone + 20)
                    ink++;
                if (labels[at - 1] == STEM_OR_REST || labels[at] == STEM_OR_REST
                        || labels[at + 1] == STEM_OR_REST) semantic++;
            }
            if (ink >= rows * .82f && semantic >= gap) return true;
        }
        return false;
    }

    /** Recover an in-staff opening head clipped from a sloping row, with both shafts and their beam. */
    private static int clippedSlopingOpeningHead(byte[] labels, byte[] gray, int width, int height,
            StaffRun staff, int edge, int nextHead) {
        float gap = staff.gap;
        if (gray == null || edge != staff.left || Math.abs(staff.slope) < .035f || gap < 8 || gap > 24
                || nextHead - edge < gap * .45f || nextHead - edge > gap * 1.55f
                || edge < gap * 7 || nextHead + gap * 3 >= width) return -1;
        float hint = staff.track == null ? staff.bottom + staff.slope * (edge - width * .5f)
                : staff.track.at(edge)[0];
        var middle = PrintedDirectionStaff.printedRules(gray, width, height, edge, hint, gap);
        if (middle == null || Math.abs(middle[0] - hint) > gap * .65f) return -1;
        int minX = edge - Math.round(gap * 5.5f), maxX = edge - Math.round(gap * 2.55f);
        int top = Math.round(middle[0] - gap * 4.7f), bottom = Math.round(middle[0] - gap * .4f);
        if (top < gap || bottom + gap * 2 >= height) return -1;
        int first = MeasureHeaderEvidence.firstHeaderHead(labels, width, height, minX, maxX, top, bottom, gap);
        if (first < 0 || nextHead - first < gap * 4 || nextHead - first > gap * 6.2f) return -1;
        var a = slopingOpeningBeamHead(labels, gray, width, height, first, middle, staff.slope, edge);
        var b = slopingOpeningBeamHead(labels, gray, width, height, nextHead, middle, staff.slope, edge);
        if (a == null || b == null || Math.abs(a.y - b.y) > gap * 1.6f
                || Math.abs((b.bottom - a.bottom) / (nextHead - first) - staff.slope) > .055f) return -1;
        int x0 = first + Math.round(gap * .25f), x1 = nextHead - Math.round(gap * .55f);
        int railStart = openingBeamBottom(labels, gray, width, x0, a.bottom, gap);
        int railEnd = openingBeamBottom(labels, gray, width, x1, b.bottom, gap);
        if (railStart < 0 || railEnd < 0
                || Math.abs((railEnd - railStart) / (float) (x1 - x0) - staff.slope) > .065f
                || !RawBeamShapeEvidence.fullSingleBeamSymbolBand(labels, gray, width, height,
                        new int[] {x0, railStart, 1}, new int[] {x1, railEnd, 1}, gap)
                || !slopingOpeningShaft(labels, gray, width, first, a.y, railStart, gap)
                || !slopingOpeningShaft(labels, gray, width, nextHead, b.y, railEnd, gap)) return -1;
        return first;
    }

    private record SlopingOpeningBeamHead(float y, float bottom) {}

    private static SlopingOpeningBeamHead slopingOpeningBeamHead(byte[] labels, byte[] gray, int width,
            int height, int left, float[] middle, float slope, int edge) {
        float gap = middle[1], hint = middle[0] + slope * (left + gap * .65f - edge);
        var rules = PrintedDirectionStaff.printedRules(gray, width, height, left + gap * .65f, hint, gap);
        if (rules == null || Math.abs(rules[0] - hint) > gap * .4f
                || Math.abs(rules[1] - gap) > gap * .1f) return null;
        int start = Math.round(rules[0] - 4.15f * gap), end = Math.round(rules[0] - .45f * gap);
        int count = 0, sumX = 0, sumY = 0;
        for (int y = start; y <= end; y++)
            for (int x = left; x <= left + Math.round(gap * 1.65f); x++)
                if (labels[y * width + x] == NOTEHEAD) {
                    count++;
                    sumX += x;
                    sumY += y;
                }
        if (count < gap * gap * .6f || count > gap * gap * 2f) return null;
        float x = sumX / (float) count, y = sumY / (float) count;
        return FilledSparseBeamHead.completeInterior(gray, width, height, x, y, gap)
                ? new SlopingOpeningBeamHead(y, rules[0]) : null;
    }

    private static boolean slopingOpeningShaft(byte[] labels, byte[] gray, int width,
            int left, float headY, int tip, float gap) {
        int from = Math.round(headY + gap * .65f), to = tip - Math.round(gap * .55f);
        int rows = to - from + 1;
        if (rows < gap * 1.65f || rows > gap * 4.5f) return false;
        int flank = Math.max(3, Math.round(gap * .33f));
        for (int shift = -2; shift <= 2; shift++)
            for (int lean = -7; lean <= 7; lean++) {
                int optical = 0, owned = 0;
                for (int y = from; y <= to; y++) {
                    int x = left + shift + Math.round((y - headY) * lean * .025f);
                    int at = y * width + x;
                    int tone = Math.min(gray[at] & 255, Math.min(gray[at - 1] & 255, gray[at + 1] & 255));
                    if (tone < 160 && Math.min(gray[at - flank] & 255, gray[at + flank] & 255) >= tone + 18)
                        optical++;
                    if (labels[at] == STEM_OR_REST || labels[at - 1] == STEM_OR_REST
                            || labels[at + 1] == STEM_OR_REST) owned++;
                }
                if (optical >= rows * .78f && owned >= rows * .72f) return true;
            }
        return false;
    }

    /** Preserve a clipped ledger head whose downstem joins the first in-frame beam. */
    private static int clippedOpeningLedgerHead(
            byte[] labels, byte[] gray, int width, int height, StaffRun staff, int edge, int nextHead) {
        float gap = staff.gap;
        if (gray == null || edge != staff.left || gap < 10 || gap > 28
                || nextHead - edge < gap * 2.8f || nextHead - edge > gap * 6
                || edge - gap * 3 < 0 || nextHead + gap >= width) return -1;
        float hint = staff.track == null ? staff.bottom + staff.slope * (edge - width * .5f)
                : staff.track.at(edge)[0];
        int minX = edge - Math.round(gap * 1.15f), maxX = edge - Math.round(gap * .32f);
        int minY = Math.round(hint - gap * 8), maxY = Math.round(hint - gap * 5.45f);
        if (minY < gap || hint + gap * 2 >= height
                || countLabel(labels, width, height, NOTEHEAD, minX, edge, minY, maxY)
                        < gap * gap * .35f) return -1;
        var phase = PrintedDirectionStaff.printedRules(gray, width, height, edge, hint, gap);
        if (phase == null || Math.abs(phase[0] - hint) > gap * .7f) return -1;
        gap = phase[1];
        for (int x = minX; x <= maxX; x++) {
            int start = -1;
            for (int y = minY; y <= maxY + 1; y++) {
                int at = y * width + x;
                if (y <= maxY && labels[at] == NOTEHEAD
                        && (labels[at - 1] == NOTEHEAD || labels[at + 1] == NOTEHEAD)) {
                    if (start < 0) start = y;
                    continue;
                }
                if (start < 0) continue;
                int center = (start + y - 1) / 2, size = y - start;
                start = -1;
                float step = (phase[0] - center) * 2 / gap;
                if (size < gap * .54f || size > gap * 1.25f || Math.abs(step - 13) > .28f
                        || !openingLedgerBeam(labels, gray, width, height, x, center, nextHead, phase)) continue;
                int left = MeasureHeaderEvidence.firstHeaderHead(labels, width, height, x - Math.round(gap * .85f), x,
                        center - Math.round(gap * .7f), center + Math.round(gap * .7f), gap);
                if (left >= 0) return left;
            }
        }
        return -1;
    }

    /** Two short ledger rules and both downstems must belong to the same full beam. */
    static boolean openingLedgerBeam(byte[] labels, byte[] gray, int width, int height,
            int x, int y, int nextHead, float[] phase) {
        if (phase == null) return false;
        float bottom = phase[0], gap = phase[1];
        if (gap < 10 || gap > 28 || Math.abs((bottom - y) * 2 / gap - 13) > .35f
                || x < gap * 2 || nextHead + gap >= width
                || nextHead - x < gap * 3 || nextHead - x > gap * 6.8f
                || y < gap || bottom + gap * 2 >= height
                || !FilledSparseBeamHead.completeInterior(gray, width, height, x, y, gap)
                || !openingLedgerWings(gray, width, x, bottom - 5 * gap, gap)
                || !openingLedgerWings(gray, width, x, bottom - 6 * gap, gap)) return false;
        int leftX = x + Math.round(gap * .13f), rightX = nextHead - Math.round(gap * .8f);
        int leftY = openingBeamBottom(labels, gray, width, leftX, bottom, gap);
        int rightY = openingBeamBottom(labels, gray, width, rightX, bottom, gap);
        return leftY >= 0 && rightY >= 0 && Math.abs(leftY - rightY) <= gap * .45f
                && RawBeamShapeEvidence.fullSingleBeamSymbolBand(labels, gray, width, height,
                        new int[] {leftX, leftY, 1}, new int[] {rightX, rightY, 1}, gap)
                && openingLedgerDownstem(labels, gray, width, x - Math.round(gap * .67f),
                        x - Math.round(gap * .32f), y + Math.round(gap * .5f), leftY - 3, gap)
                && openingLedgerDownstem(labels, gray, width, nextHead - Math.round(gap * .27f),
                        nextHead + Math.round(gap * .27f), rightY - Math.round(gap * 2), rightY - 3, gap);
    }

    private static boolean openingLedgerWings(byte[] gray, int width, int x, float hint, float gap) {
        int flank = Math.max(3, Math.round(gap * .27f));
        int inner = Math.round(gap * .40f), outer = Math.round(gap * .74f);
        int beyond = Math.round(gap * 1.24f);
        int middle = Math.round(hint);
        for (int y = middle - 2; y <= middle + 2; y++) {
            int at = y * width + x, left = 0, right = 0;
            for (int dx = inner; dx <= outer; dx++) {
                if (horizontalInkContrast(gray, width, at - dx, flank) >= 20) left++;
                if (horizontalInkContrast(gray, width, at + dx, flank) >= 20) right++;
            }
            if (left >= 2 && right >= 2
                    && horizontalInkContrast(gray, width, at - beyond, flank) < 20
                    && horizontalInkContrast(gray, width, at + beyond, flank) < 20) return true;
        }
        return false;
    }

    private static int horizontalInkContrast(byte[] gray, int width, int at, int flank) {
        return Math.min(gray[at - flank * width] & 255, gray[at + flank * width] & 255) - (gray[at] & 255);
    }

    private static int openingBeamBottom(byte[] labels, byte[] gray, int width, int x, float bottom, float gap) {
        int first = Math.round(bottom - gap * .5f), last = Math.round(bottom + gap * .65f);
        int run = 0, best = 0, end = -1;
        for (int y = first; y <= last; y++) {
            int at = y * width + x;
            if (labels[at] == SYMBOL && (gray[at] & 255) < 165) {
                if (++run > best) { best = run; end = y; }
            } else run = 0;
        }
        return best >= gap * .28f ? end : -1;
    }

    private static boolean openingLedgerDownstem(byte[] labels, byte[] gray, int width, int left,
            int right, int first, int last, float gap) {
        int flank = Math.max(3, Math.round(gap * .27f)), span = last - first + 1;
        if (span < gap) return false;
        for (int x = left; x <= right; x++) {
            int supported = 0, semantic = 0;
            for (int y = first; y <= last; y++) {
                int at = y * width + x;
                int tone = Math.min(gray[at - 1] & 255, Math.min(gray[at] & 255, gray[at + 1] & 255));
                if (tone < 175 && Math.min(gray[at - flank] & 255, gray[at + flank] & 255) >= tone + 20)
                    supported++;
                if (labels[at - 1] == STEM_OR_REST || labels[at] == STEM_OR_REST
                        || labels[at + 1] == STEM_OR_REST) semantic++;
            }
            if (supported >= span * .74f && semantic >= span * .72f) return true;
        }
        return false;
    }

    record StaffRun(
            int top,
            int bottom,
            float gap,
            int left,
            int right,
            List<Integer> boundaries,
            float slope,
            StaffPitchTrack track,
            boolean bowedOpening) {
        StaffRun(int top, int bottom, float gap, int left, int right,
                List<Integer> boundaries, float slope, StaffPitchTrack track) {
            this(top, bottom, gap, left, right, boundaries, slope, track, false);
        }

        StaffRun(
                int top,
                int bottom,
                float gap,
                int left,
                int right,
                List<Integer> boundaries,
                float slope) {
            this(top, bottom, gap, left, right, boundaries, slope, null);
        }
    }

    static final class SystemRun {
        final int top;
        int bottom;
        float gap;
        List<Integer> boundaries;
        final float slope;
        final StaffRun firstStaff;
        // Connector evidence belongs to the adjacent staff, not the system's average scale.
        StaffRun lastStaff;
        StaffPitchTrack openingUpper, openingLower;
        int continuationLastRail=-1;
        RepeatInk openingRepeat;
        int untimedHeaderCut = -1;
        final List<StaffRun> members = new ArrayList<>();

        SystemRun(StaffRun staff) {
            this.firstStaff = staff;
            this.members.add(staff);
            this.top = staff.top;
            this.bottom = staff.bottom;
            this.gap = staff.gap;
            this.boundaries = staff.boundaries;
            this.slope = staff.slope;
            this.lastStaff = staff;
        }
    }

    /** A stronger local row fit must not silently amputate a prior head-bearing endpoint.
     * This preserves a measured staff extent; ordinary header/bar/note producers still run. */
    private static boolean exteriorStaffHead(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            StaffRun prior,
            StaffRun chosen,
            int side) {
        int
                first =
                        side == 0
                                ? prior.left
                                : Math.max(prior.left, Math.round(chosen.right - chosen.gap * 2)),
                last =
                        side == 0
                                ? Math.min(prior.right, Math.round(chosen.left + chosen.gap * 2))
                                : prior.right;
        if (first < 0 || last >= width || first > last || chosen.track == null) return false;
        int top = Math.max(0, Math.round(chosen.top - chosen.gap)),
                bottom = Math.min(height - 1, Math.round(chosen.bottom + chosen.gap));
        int rw = last - first + 1, rh = bottom - top + 1;
        if (rw < 1 || rh < 1 || (long) rw * rh > labels.length) return false;
        var seen = new boolean[rw * rh];
        var queue = new int[rw * rh];
        for (int seed = 0; seed < seen.length; seed++) {
            if (seen[seed] || labels[(top + seed / rw) * width + first + seed % rw] != NOTEHEAD)
                continue;
            int read = 0, size = 1, minX = rw, maxX = 0, minY = rh, maxY = 0;
            long sx = 0, sy = 0;
            int dark = 0;
            seen[seed] = true;
            queue[0] = seed;
            while (read < size) {
                int at = queue[read++], x = at % rw, y = at / rw;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                sx += x;
                sy += y;
                if ((gray[(top + y) * width + first + x] & 255) <= RAW_BARLINE_DARK) dark++;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx, ny = y + dy;
                        if (nx < 0 || nx >= rw || ny < 0 || ny >= rh) continue;
                        int next = ny * rw + nx;
                        if (!seen[next] && labels[(top + ny) * width + first + nx] == NOTEHEAD) {
                            seen[next] = true;
                            queue[size++] = next;
                        }
                    }
            }
            float cx = first + sx / (float) size, cy = top + sy / (float) size;
            float[] local = chosen.track.at(Math.round(cx));
            if (local == null
                    || local.length != 2
                    || !Float.isFinite(local[0] + local[1])
                    || local[1] < 6) continue;
            float gap = local[1];
            int bw = maxX - minX + 1, bh = maxY - minY + 1;
            if (size < gap * gap * .14f
                    || bw < gap * .35f
                    || bw > gap * 2.5f
                    || bh < gap * .25f
                    || bh > gap * 1.6f
                    || dark < size * .60f
                    || cy < local[0] - 4 * gap
                    || cy > local[0]) continue;
            int x0 = first + minX, x1 = first + maxX, y0 = top + minY, y1 = top + maxY;
            int inset = Math.max(2, Math.round(gap * .55f));
            if (minX == 0
                    || maxX == rw - 1
                    || (side == 0 ? x0 >= chosen.left + inset : x1 <= chosen.right - inset))
                continue;
            // A key/clef body cannot become endpoint authority merely through a head-label patch.
            if (countLabel(
                            labels,
                            width,
                            height,
                            CLEF_OR_KEY,
                            Math.round(x0 - gap * .5f),
                            Math.round(x1 + gap * .5f),
                            Math.round(y0 - gap),
                            Math.round(y1 + gap))
                    > 0) continue;
            int length = Math.max(2, Math.round(gap * 2.5f));
            boolean stem = false;
            for (int axis = Math.max(0, x0 - 2);
                    axis <= Math.min(width - 1, x1 + 2) && !stem;
                    axis++) {
                boolean attached = false;
                for (int y = y0; y <= y1 && !attached; y++)
                    for (int x = Math.max(x0, axis - 1); x <= Math.min(x1, axis + 1); x++)
                        attached |= labels[y * width + x] == NOTEHEAD;
                if (!attached) continue;
                for (int sign = -1; sign <= 1; sign += 2) {
                    int supported = 0, semantic = 0;
                    for (int d = 0; d < length; d++) {
                        int y = Math.round(cy) + sign * d;
                        if (y < 0 || y >= height) break;
                        boolean ink = false, shaft = false;
                        for (int dx = -1; dx <= 1; dx++) {
                            int x = axis + dx;
                            if (x < 0 || x >= width) continue;
                            ink |= (gray[y * width + x] & 255) <= RAW_BARLINE_DARK;
                            shaft |= labels[y * width + x] == STEM_OR_REST;
                        }
                        if (ink) supported++;
                        if (shaft) semantic++;
                    }
                    if (supported >= length * .90f && semantic >= gap) {
                        stem = true;
                        break;
                    }
                }
            }
            if (stem) return true;
        }
        return false;
    }
}
