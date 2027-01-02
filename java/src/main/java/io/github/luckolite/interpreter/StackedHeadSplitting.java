// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.ChordBeamSupport.filledChordCore;
import static io.github.luckolite.interpreter.CompactLedgerSteps.horizontalHeadSlice;
import static io.github.luckolite.interpreter.ComponentExtraction.componentSlice;
import static io.github.luckolite.interpreter.FilledHeadContours.filledThirdCore;
import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.FilledHeadContours.printedOpenOval;
import static io.github.luckolite.interpreter.HollowHeadEvidence.hasOpenCenter;
import static io.github.luckolite.interpreter.LedgerSpaceOwnership.hasAttachedStem;
import static io.github.luckolite.interpreter.LedgerSpaceOwnership.plausibleHead;
import static io.github.luckolite.interpreter.MergedHeadGroups.hasRawUnisonHollowCore;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;
import static io.github.luckolite.interpreter.UpperLedgerChains.attachedStemReach;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class StackedHeadSplitting {
    private StackedHeadSplitting() {}

    private static Staff interiorStackOwner(List<Staff> staffs, Component head, Staff original) {
        if (original == null || original.count != 1 || head.maxY() - head.minY() < original.gap * 1.4f) return null;
        Staff owner = null;
        for (var candidate : staffs) {
            var fit = OpeningStaffRecovery.displacedInterior(candidate, head);
            if (fit == null) continue;
            if (owner != null) return null;
            owner = new Staff(fit[0] - 4 * fit[1], fit[0], fit[1]);
        }
        return owner;
    }

    static void logHeadCoverage(
            List<Staff> staffs,
            List<Component> rawComponents,
            List<Component> splitComponents,
            List<Component> accepted,
            List<Component> demoted,
            List<DetectedNote> emitted) {
        int[] rawByStaff = new int[staffs.size()];
        int[] splitByStaff = new int[staffs.size()];
        int[] acceptedByStaff = new int[staffs.size()];
        int[] demotedByStaff = new int[staffs.size()];
        int[] emittedByStaff = new int[staffs.size()];
        int[] tallByStaff = new int[staffs.size()];
        float[] maxHeightByStaff = new float[staffs.size()];
        for (Component component : rawComponents)
            incrementNearest(staffs, rawByStaff, component.centerY());
        for (Component component : splitComponents)
            incrementNearest(staffs, splitByStaff, component.centerY());
        for (Component component : rawComponents) {
            Staff nearest = UpperLedgerChains.nearestStaff(staffs, component.centerY());
            int index = nearest == null ? -1 : staffs.indexOf(nearest);
            if (index < 0) continue;
            float ratio = (component.maxY() - component.minY() + 1f) / nearest.gap;
            if (ratio >= .90f) tallByStaff[index]++;
            maxHeightByStaff[index] = Math.max(maxHeightByStaff[index], ratio);
        }
        for (Component component : accepted)
            incrementNearest(staffs, acceptedByStaff, component.centerY());
        for (Component component : demoted)
            incrementNearest(staffs, demotedByStaff, component.centerY());
        for (DetectedNote note : emitted)
            incrementNearest(staffs, emittedByStaff, note.head().centerY());
        try {
            Diagnostics.log(
                    "Head coverage raw="
                            + java.util.Arrays.toString(rawByStaff)
                            + " split="
                            + java.util.Arrays.toString(splitByStaff)
                            + " accepted="
                            + java.util.Arrays.toString(acceptedByStaff)
                            + " demotedDots="
                            + java.util.Arrays.toString(demotedByStaff)
                            + " emitted="
                            + java.util.Arrays.toString(emittedByStaff)
                            + " tall="
                            + java.util.Arrays.toString(tallByStaff)
                            + " maxHeight="
                            + java.util.Arrays.toString(maxHeightByStaff));
        } catch (RuntimeException ignored) {
            // Logging may be unavailable in a plain JVM test environment.
        }
    }

    private static void incrementNearest(List<Staff> staffs, int[] counts, float centerY) {
        Staff nearest = UpperLedgerChains.nearestStaff(staffs, centerY);
        int index = nearest == null ? -1 : staffs.indexOf(nearest);
        if (index >= 0) counts[index]++;
    }

    static boolean compactOpenHead(byte[] gray, int width, int height, float x, float y,
            float span, float size, float gap) {
        if (!(gap >= 10 && gap <= 32) || size >= 1.62f*gap || span < gap || span > 1.55f*gap
                || !HollowLedgerCenter.straddles(gray, width, height, x, y, gap)) return false;
        int cx = Math.round(x), cy = Math.round(y), wing = Math.round(gap*1.18f);
        if (cx < wing || cx+wing >= width) return false;
        for (int row = cy-1; row <= cy+1; row++) {
            int count = 0;
            for (int i = cx-wing; i <= cx+wing; i++)
                if ((gray[row*width+i]&255) < 165) count++;
            if (count >= .9f*(2*wing+1)) return true;
        }
        return false;
    }

    // A merged chord can be too tall for a compressed nominal staff. Use
    // its unique physical owner before rejecting the component on size.
    // A tall mask can hide a third when the nearby staff is compressed by page curvature.
    // Refit beyond the chord and require both rasters to split the same ink at that scale.
    static List<Component> splitCurvedThird(byte[] labels, byte[] prepared, byte[] raw,
            int width, int height, Component parent, List<Staff> staffs,
            ExactComponentMembers.Collector collector, IdentityHashMap<Component, SplitThirdFrame> frames,
            List<Component> heads) {
        if (parent.maxY() - parent.minY() < 23 || parent.area() < 160
                || parent.minX() < 2 || parent.minY() < 2 || parent.maxX() >= width - 2
                || parent.maxY() >= height - 2) return List.of();
        var owner = StaffHeadAssignment.nearestHeadStaff(staffs, parent.centerY());
        if (owner == null || owner.count != 1 || owner.pitchTrack != null && owner.pitchTrack.verifiedAt(parent.centerX()))
            return List.of();
        if (parent.maxY() - parent.minY() + 1 > 3.2f * owner.gap) {
            return splitInclinedLedgerThird(labels, prepared, raw, width, height, parent, owner, staffs, heads, collector, frames);
        }
        if (owner.regionalPitchFrame == null) return List.of();
        float gap = owner.pitchGap;
        float h = parent.maxY() - parent.minY() + 1, w = parent.maxX() - parent.minX() + 1;
        if (h < gap * 2.5f || h > gap * 3 || w < gap * 1.5f || w > gap * 2.05f
                || parent.area() < .58f * h * w || parent.area() > .86f * h * w) return List.of();
        float floor = owner.pitchBottom + owner.pitchSlope * (parent.centerX() - width * .5f);
        var phase = StaffLocalRules.stackPitch(prepared, raw, width, height,
                parent.centerX(), parent.centerY(), floor, gap);
        if (phase == null || phase[1] < 1.12f * gap || phase[1] > 1.26f * gap) return List.of();
        var local = List.of(new Staff(phase[0] - 4 * phase[1], phase[0], phase[1]));
        var children = splitStackedHeads(labels, prepared, width, height, List.of(parent), local);
        if (children.size() != 2 || !children.equals(
                splitStackedHeads(labels, raw, width, height, List.of(parent), local))) return List.of();
        var upper = children.get(0);
        var lower = children.get(1);
        float hi = 2 * (phase[0] - upper.centerY()) / phase[1];
        float lo = 2 * (phase[0] - lower.centerY()) / phase[1];
        if (Math.round(hi) - Math.round(lo) != 2 || hi > 9.25f || lo < -.25f
                || Math.abs(hi - Math.round(hi)) > .25f || Math.abs(lo - Math.round(lo)) > .25f
                || Math.abs(lower.centerX() - upper.centerX()) > .35f * phase[1]) return List.of();
        if (!filledChordCore(raw, width, upper, true) || !filledChordCore(prepared, width, upper, true)
                || !filledChordCore(raw, width, lower, true) || !filledChordCore(prepared, width, lower, true))
            return List.of();
        if (collector != null)
            children = splitStackedHeads(labels, prepared, width, height, List.of(parent), local, collector);
        for (var child : children) frames.put(child, new SplitThirdFrame(phase, null));
        return children;
    }

    private static boolean inclinedLedgerMask(Component head, float gap) {
        int width = head.maxX() - head.minX() + 1, height = head.maxY() - head.minY() + 1;
        return width >= gap * 1.25f && width <= gap * 1.9f && height >= gap * 1.85f
                && height <= gap * 2.4f && head.area() >= .60f * width * height;
    }

    // The nearest horizontal box can belong to the following, compressed row.
    // Use the row above only if a peer stack and three rules on both planes register it.
    private static List<Component> splitInclinedLedgerThird(byte[] labels, byte[] prepared, byte[] raw, int w, int h,
            Component parent, Staff nearest, List<Staff> staffs, List<Component> heads,
            ExactComponentMembers.Collector collector, IdentityHashMap<Component, SplitThirdFrame> frames) {
        if (raw == prepared || !RasterEvidence.sameRaster(raw, prepared) || parent.centerY() >= nearest.top) return List.of();
        for (var staff : staffs) {
            float g = staff.pitchGap;
            float dy = parent.centerY() - staff.bottom;
            if (staff.count != 1 || staff.producedRegions == null || staff.bottom >= nearest.top
                    || dy < 3 * g || dy > 6 * g || staff.pitchSlope < .03f
                    || !inclinedLedgerMask(parent, g)) continue;
            for (var other : heads) {
                float dx = other.centerX() - parent.centerX();
                if (Math.abs(dx) < 3 * g || Math.abs(dx) > 8 * g || !inclinedLedgerMask(other, g)) continue;
                float slope = (other.centerY() - parent.centerY()) / dx;
                if (slope < .05f || slope > .23f) continue;
                var left = dx > 0 ? parent : other;
                float gap = FlaggedDyadRails.dyadRuleGap(prepared, raw, w, h, left.centerX(), left.centerY() - g * .5f,
                        left.centerX() + Math.abs(dx), g, slope, 0);
                if (Math.abs(gap - g) > g * .15f) continue;
                float bottom = parent.centerY() - gap * .5f;
                MeasureRegion bar = null;
                for (var region : staff.producedRegions.keySet()) {
                    if (left.centerX() < region.left() * w || left.centerX() + Math.abs(dx) > region.right() * w
                            || bottom < region.top() * h || bottom > region.bottom() * h) continue;
                    if (bar != null) return List.of();
                    bar = region;
                }
                if (bar == null) continue;
                var local = List.of(new Staff(bottom - 4 * gap, bottom, gap));
                var parts = splitStackedHeads(labels, prepared, w, h, List.of(parent), local);
                if (parts.size() != 2 || !parts.equals(splitStackedHeads(labels, raw, w, h, List.of(parent), local))) continue;
                var upper = parts.get(0);
                var lower = parts.get(1);
                if (Math.abs(upper.centerY() - bottom) > .18f * gap
                        || Math.abs(lower.centerY() - bottom - gap) > .22f * gap
                        || !PrintedPitchSteps.tiltedColumnInk(raw, prepared, w, h, upper, lower, gap)
                        || !RegionalPitchFrames.provedMeasuredLedgerStep(raw, prepared, w, h, lower, bottom, gap, -2)) continue;
                if (collector != null)
                    parts = splitStackedHeads(labels, prepared, w, h, List.of(parent), local, collector);
                float[] phase = {bottom, gap};
                var frame = new SplitThirdFrame(phase, new RecoveredStaffHead(staff, bar, phase));
                for (var part : parts) frames.put(part, frame);
                return parts;
            }
        }
        return List.of();
    }

    private static Staff physicalStackFrame(Staff staff, int width, Component head) {
        if (staff.count != 1 || staff.regionalPitchFrame == null) return staff;
        var frame = staff.regionalPitchFrame.physical;
        float gap = frame.gap;
        int x = (head.minX() + head.maxX()) / 2;
        int h = head.maxY() - head.minY() + 1, w = head.maxX() - head.minX() + 1;
        float y = (head.minY() + head.maxY()) * .5f;
        if (staff.gap >= gap * .80f || staff.pitchGap >= gap * .80f
                || staff.pitchTrack != null && staff.pitchTrack.verifiedAt(x)
                || h > gap * 2.6f || h < gap * 1.7f
                || w > gap * 1.7f || w < gap * .85f
                || head.area() < gap * gap || head.area() > gap * gap * 3) return staff;
        var rows = frame.physicalRows(x, width);
        if (rows == null || y < rows[0] - 1.25f * gap
                || y > rows[4] + 1.25f * gap) return staff;
        return new Staff(rows[0], rows[4], gap);
    }

    /**
     * The mask can join the two vertically aligned ovals of a printed dyad into one NOTEHEAD
     * component. Split only an abnormally tall component with two strong ink lobes and a real
     * valley between them; ordinary single heads, dots, and solid artifacts stay intact.
     */
    // Two neighboring staff rules can supply both peaks of a single dense
    // oval. Require a stagger or independent lobes before splitting that mask.
    static boolean ruledOval(byte[] ink, int w, int h, int left, int right, int top, int bottom,
            int neck, float gap) {
        int span = right - left + 1, flank = Math.round(.8f * gap);
        if (gap < 9 || gap > 32 || left < flank || right + flank >= w || top < 0 || bottom >= h
                || span < gap || span > 1.7f * gap || bottom - top + 1 > gap * 1.9f) return false;
        int above = -1, below = -1;
        for (int y = top; y <= bottom; y++) {
            int base = y * w, core = 0;
            for (int x = left; x <= right; x++) if ((ink[base + x] & 255) < 165) core++;
            if (core < span * .70f && y >= top + gap * .28f && y <= bottom - gap * .28f) return false;
            if (core < span * .94f) continue;
            int l = 0, r = 0;
            for (int i = 1; i <= flank; i++) {
                if ((ink[base + left - i] & 255) < 165) l++;
                if ((ink[base + right + i] & 255) < 165) r++;
            }
            if (Math.min(l,r) < flank * .84f) continue;
            if (y < neck) above = y;
            if (y > neck && below < 0) below = y;
        }
        return above >= 0 && below > above && below - above >= .8f * gap
                && above - top < gap * .45f && bottom - below < gap * .55f;
    }

    static List<Component> splitStackedHeads(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<Component> source,
            List<Staff> staffs) {
        return splitStackedHeads(labels, gray, width, height, source, staffs, null);
    }

    static List<Component> splitStackedHeads(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<Component> source,
            List<Staff> staffs,
            ExactComponentMembers.Collector membership) {
        return splitStackedHeads(labels, gray, width, height, source, staffs, membership, 1);
    }

    private static List<Component> splitStackedHeads(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<Component> source,
            List<Staff> staffs,
            ExactComponentMembers.Collector membership,
            int retainedRefinements) {
        List<Component> result = new ArrayList<>();
        for (Component component : source) {
            var lineage =
                    membership == null ? null : membership.beginSplit(component, labels, width);
            Staff staff = StaffHeadAssignment.nearestHeadStaff(staffs, component.centerY());
            var interior = interiorStackOwner(staffs, component, staff);
            if (interior != null) staff = interior;
            if (staff != null && component.maxY() - component.minY() + 1 > staff.gap * 3.2f)
                staff = physicalStackFrame(staff, width, component);
            float componentHeight = component.maxY() - component.minY() + 1f;
            List<Component> wholeStack =
                    splitWholeSecondStack(labels, gray, width, height, component, staff);
            if (!wholeStack.isEmpty()) {
                result.addAll(wholeStack);
                continue;
            }
            List<Component> staggeredWholeTriad =
                    OpposedStemTips.splitStaggeredWholeTriad(labels, gray, width, height, component, staff, lineage);
            if (!staggeredWholeTriad.isEmpty()) {
                result.addAll(staggeredWholeTriad);
                continue;
            }
            List<Component> wholeSeconds =
                    OpposedStemTips.splitWholeSeconds(labels, gray, width, height, component, staff, lineage);
            if (!wholeSeconds.isEmpty()) {
                result.addAll(wholeSeconds);
                continue;
            }
            List<Component> run =
                    splitRepeatedHeadRun(labels, gray, width, height, component, staff);
            if (!run.isEmpty()) {
                result.addAll(run);
                continue;
            }
            List<Component> repeatedPair =
                    splitTouchingRepeatedHeads(labels, gray, width, height, component, staff);
            if (!repeatedPair.isEmpty()) {
                result.addAll(repeatedPair);
                continue;
            }
            List<Component> attacks =
                    splitJoinedChordAttacks(labels, gray, width, height, component, staff);
            if (!attacks.isEmpty()) {
                result.addAll(splitStackedHeads(labels, gray, width, height, attacks, staffs));
                continue;
            }
            List<Component> filledChord =
                    splitFilledSecondChord(labels, gray, width, height, component, staff, 0);
            // Standalone seconds retain their joint ledger validation below.
            if (filledChord.size() >= 3) {
                result.addAll(filledChord);
                continue;
            }
            var displacedThirds = splitDisplacedFilledThirds(labels, gray, width, height, component, staff);
            if (!displacedThirds.isEmpty()) {
                result.addAll(displacedThirds);
                continue;
            }
            var upstemThirds = splitUpstemDisplacedThirds(labels, gray, width, height, component, staff);
            if (!upstemThirds.isEmpty()) {
                result.addAll(upstemThirds);
                continue;
            }
            List<Component> filled =
                    splitTouchingFilledVoices(labels, gray, width, height, component, staff);
            if (!filled.isEmpty()) {
                result.addAll(filled);
                continue;
            }
            List<Component> mixed =
                    splitMixedUnisonStack(labels, gray, width, height, component, staff);
            if (!mixed.isEmpty()) {
                result.addAll(mixed);
                continue;
            }
            var lowerSecond = splitLowerSecondDyad(labels, gray, width, height, component, staff);
            if (!lowerSecond.isEmpty()) {
                result.addAll(lowerSecond);
                continue;
            }
            List<Component> regular = splitRegularStack(labels, width, component, staff, lineage);
            if (regular.isEmpty() && staff != null && componentHeight >= staff.gap * 2.9f)
                regular = splitOffsetThirds(labels, gray, width, height, component, staff.gap, lineage);
            if (regular.isEmpty() && staff != null && componentHeight > staff.gap * 3.2f)
                regular = splitDenseThirds(labels, gray, width, height, component, staff.gap, lineage);
            if (regular.isEmpty()) regular = splitTouchingMixedVoices(labels, gray, width, height, component, staff);
            if (!regular.isEmpty()) {
                result.addAll(regular);
                continue;
            }
            List<Component> hollow =
                    splitHollowStack(labels, gray, width, height, component, staff);
            if (!hollow.isEmpty()) {
                result.addAll(hollow);
                continue;
            }
            // Compact displaced hollow chords need the same open-oval proof as taller stacks.
            List<Component> displacedHollow =
                    splitHollowSecondChord(labels, gray, width, height, component, staff, 0);
            if (!displacedHollow.isEmpty()) {
                result.addAll(displacedHollow);
                continue;
            }
            var alternating = splitAlternatingSeconds(labels, gray, width, height, component, staff, lineage);
            if (!alternating.isEmpty()) {
                result.addAll(alternating);
                continue;
            }
            if (staff == null
                    || componentHeight < staff.gap * 1.45f
                    || componentHeight > staff.gap * 3.2f) {
                List<Component> displaced =
                        staff != null && componentHeight > staff.gap * 3.2f
                                ? splitHollowSecondChord(
                                        labels, gray, width, height, component, staff, 0)
                                : List.of();
                if (displaced.isEmpty() && staff != null && componentHeight > staff.gap * 3.2f)
                    displaced = splitTallStack(labels, gray, width, component, staff.gap, lineage);
                if (displaced.isEmpty()) result.add(component);
                else result.addAll(displaced);
                continue;
            }
            int inset = Math.max(2, Math.round(staff.gap * .42f));
            int firstSplit = component.minY() + inset;
            int lastSplit = component.maxY() - inset;
            int split = -1, valley = Integer.MAX_VALUE;
            int upperPeak = 0, lowerPeak = 0;
            int[] rowInk = new int[component.maxY() - component.minY() + 1];
            for (int y = component.minY(); y <= component.maxY(); y++) {
                int count = 0;
                for (int x = component.minX(); x <= component.maxX(); x++)
                    if (labels[y * width + x] == OmrMeasurePostProcessor.NOTEHEAD) count++;
                rowInk[y - component.minY()] = count;
            }
            for (int y = firstSplit; y <= lastSplit; y++) {
                int count = rowInk[y - component.minY()];
                if (count < valley) {
                    valley = count;
                    split = y;
                }
            }
            if (split >= 0) {
                for (int y = component.minY(); y < split; y++)
                    upperPeak = Math.max(upperPeak, rowInk[y - component.minY()]);
                for (int y = split + 1; y <= component.maxY(); y++)
                    lowerPeak = Math.max(lowerPeak, rowInk[y - component.minY()]);
            }
            Component upper =
                    split < 0
                            ? null
                            : componentSlice(
                                    labels, width, component, component.minY(), split, lineage);
            Component lower =
                    split < 0
                            ? null
                            : componentSlice(
                                    labels, width, component, split + 1, component.maxY(), lineage);
            boolean twoLobes =
                    upper != null
                            && lower != null
                            && upperPeak >= Math.max(2, Math.round(staff.gap * .24f))
                            && lowerPeak >= Math.max(2, Math.round(staff.gap * .24f))
                            && valley <= Math.min(upperPeak, lowerPeak) * .82f
                            && plausibleHead(upper, staff.gap)
                            && plausibleHead(lower, staff.gap)
                            && lower.centerY() - upper.centerY() >= staff.gap * .58f
                            && lower.centerY() - upper.centerY() <= staff.gap * 2.25f
                            && Math.abs(lower.centerX() - upper.centerX()) <= staff.gap * 1.45f;
            if (!twoLobes
                    && gray != null
                    && componentHeight >= staff.gap * 1.7f
                    && componentHeight <= staff.gap * 2.6f
                    && component.maxX() - component.minX() + 1 <= staff.gap * 1.7f) {
                // A semantic bridge can fill the neck between two solid heads.
                // The printed silhouette must independently contain two lobes.
                // A darker core can reveal the neck when pale edge ink joins it.
                for (int inkThreshold : new int[] {165, 120}) {
                    int[] rawRows = new int[rowInk.length];
                    for (int y = component.minY(); y <= component.maxY(); y++)
                        for (int x = component.minX(); x <= component.maxX(); x++)
                            if ((gray[y * width + x] & 255) <= inkThreshold)
                                rawRows[y - component.minY()]++;
                    int neck = -1, minimum = Integer.MAX_VALUE;
                    for (int y = firstSplit; y <= lastSplit; y++)
                        if (rawRows[y - component.minY()] < minimum) {
                            minimum = rawRows[y - component.minY()];
                            neck = y;
                        }
                    int peakAbove = 0, peakBelow = 0;
                    for (int y = component.minY(); y < neck; y++)
                        peakAbove = Math.max(peakAbove, rawRows[y - component.minY()]);
                    for (int y = neck + 1; y <= component.maxY(); y++)
                        peakBelow = Math.max(peakBelow, rawRows[y - component.minY()]);
                    if (inkThreshold < 165) {
                        int upperCore = 0, lowerCore = 0, coreRun = 0;
                        for (int y = component.minY(); y < neck; y++) {
                            coreRun =
                                    rawRows[y - component.minY()] >= peakAbove * .6f
                                            ? coreRun + 1
                                            : 0;
                            upperCore = Math.max(upperCore, coreRun);
                        }
                        coreRun = 0;
                        for (int y = neck + 1; y <= component.maxY(); y++) {
                            coreRun =
                                    rawRows[y - component.minY()] >= peakBelow * .6f
                                            ? coreRun + 1
                                            : 0;
                            lowerCore = Math.max(lowerCore, coreRun);
                        }
                        // Isolated dark rules or strokes cannot supply filled oval cores.
                        if (upperCore < staff.gap * .35f || lowerCore < staff.gap * .35f) continue;
                    }
                    Component a =
                            neck < 0
                                    ? null
                                    : componentSlice(
                                            labels, width, component, component.minY(), neck);
                    Component b =
                            neck < 0
                                    ? null
                                    : componentSlice(
                                            labels, width, component, neck + 1, component.maxY());
                    if (a != null
                            && b != null
                            && minimum <= Math.min(peakAbove, peakBelow) * .78f
                            && peakAbove >= staff.gap * .65f
                            && peakBelow >= staff.gap * .65f
                            && plausibleHead(a, staff.gap)
                            && plausibleHead(b, staff.gap)
                            && !hasOpenCenter(labels, gray, width, height, a, staff.gap)
                            && !hasOpenCenter(labels, gray, width, height, b, staff.gap)
                            && b.centerY() - a.centerY() >= staff.gap * .58f
                            && b.centerY() - a.centerY() <= staff.gap * 2.25f
                            && Math.abs(a.centerX() - b.centerX()) <= staff.gap * 1.45f) {
                        if (b.centerY() - a.centerY() < .9f * staff.gap
                                && Math.abs(a.centerX() - b.centerX()) < .32f * staff.gap
                                && ruledOval(gray, width, height, component.minX(), component.maxX(),
                                        component.minY(), component.maxY(), neck, staff.gap)) continue;
                        // The thin edge of a dark oval against a staff rule can
                        // win the contrast minimum. Keep the central mask split
                        // when both printed cores support a balanced third.
                        boolean fringeCut = inkThreshold < 165
                                && Math.min(neck - component.minY() + 1, component.maxY() - neck) < .6f * staff.gap;
                        if (!fringeCut || upper == null || lower == null
                                || valley > .86f * Math.min(upperPeak, lowerPeak)
                                || Math.abs(split - component.centerY()) > .15f * staff.gap
                                || Math.abs(upper.centerX() - lower.centerX()) > .24f * staff.gap
                                || Math.abs(lower.centerY() - upper.centerY() - staff.gap) > .22f * staff.gap
                                || Math.min(upper.area(), lower.area()) < .75f * Math.max(upper.area(), lower.area())
                                || !filledThirdCore(labels, gray, width, upper, staff.gap)
                                || !filledThirdCore(labels, gray, width, lower, staff.gap)) {
                            upper = a;
                            lower = b;
                        }
                        twoLobes = true;
                        break;
                    }
                }
            }
            // A ragged semantic tail at a staff line can leave most of a hollow dyad
            // in one slice. Require both printed centres before moving that split.
            boolean fringe = twoLobes && staff.gap <= 32
                    && Math.min(upper.maxY() - upper.minY(), lower.maxY() - lower.minY()) + 1 < staff.gap * .55f;
            // A sign touching the mask can widen one side of a hollow third.
            // An extended mask requires two aligned, independently enclosed centres.
            int span = component.maxX() - component.minX() + 1;
            boolean widePair = span > staff.gap * 1.8f;
            if ((!twoLobes || fringe)
                    && gray != null
                    && componentHeight >= staff.gap * 1.7f
                    && componentHeight <= staff.gap * 2.6f
                    && (!widePair || staff.gap >= 10 && staff.gap <= 30 && span <= staff.gap * 2.45f)) {
                // The model can fill both hollow ovals and their connecting ledger line into
                // one solid mask. Two separate white centres in the original engraving are
                // stronger evidence than a missing valley in that semantic mask.
                int middle = (component.minY() + component.maxY()) / 2;
                Component a =
                        componentSlice(labels, width, component, component.minY(), middle, lineage);
                Component b =
                        componentSlice(
                                labels, width, component, middle + 1, component.maxY(), lineage);
                if (a != null
                        && b != null
                        && plausibleHead(a, staff.gap)
                        && plausibleHead(b, staff.gap)
                        && b.centerY() - a.centerY() >= staff.gap * .75f
                        && ((hasOpenCenter(labels, gray, width, height, a, staff.gap)
                                        && hasOpenCenter(labels, gray, width, height, b, staff.gap)
                                        && (!widePair || Math.abs(a.centerX() - b.centerX()) <= staff.gap * .25f
                                                && Math.abs(b.centerY() - a.centerY() - staff.gap) <= staff.gap * .2f)
                                        && (!fringe && !widePair || HollowChordRecovery.enclosedHollowInk(gray, width, a, true)
                                                && HollowChordRecovery.enclosedHollowInk(gray, width, b, true)))
                                || !widePair && !fringe && (mixedStemmedVerticalVoices(
                                        labels, gray, width, height, a, b, staff.gap)
                                        || FilledHeadContours.pairedFilledHeads(
                                                labels, gray, width, height, component, a, b, staff.gap)))) {
                    upper = a;
                    lower = b;
                    twoLobes = true;
                }
            }
            // Ink along the intervening rule can fill the valley between two spaces.
            // A thin fringe of a filled third can look like an entire head.
            // Recheck both cores only at a verified crossing of the lower rule.
            boolean unbalanced = twoLobes && gray != null && staff.pitchTrack != null
                    && staff.pitchTrack.verifiedAt(component.centerX())
                    && Math.min(upper.area(), lower.area()) < .3f * Math.max(upper.area(), lower.area());
            if ((!twoLobes && interior != null || unbalanced)
                    && componentHeight > staff.gap * 1.85f && componentHeight < staff.gap * 2.28f
                    && component.maxX() - component.minX() + 1 <= staff.gap * 1.72f
                    && component.area() > 2 * staff.gap * staff.gap
                    && (unbalanced ? centeredOnLowerRule(component.centerY(), staff.pitchTrack.at(component.centerX()))
                            : Math.abs(component.centerY() - staff.bottom + staff.gap) < staff.gap * .28f)) {
                int middle = (component.minY() + component.maxY()) / 2;
                var a = componentSlice(labels, width, component, component.minY(), middle, lineage);
                var b = componentSlice(labels, width, component, middle + 1, component.maxY(), lineage);
                if (a != null && b != null && filledThirdCore(labels, gray, width, a, staff.gap)
                        && filledThirdCore(labels, gray, width, b, staff.gap)
                        && Math.abs(a.centerX() - b.centerX()) < .33f * staff.gap
                        && Math.abs(b.centerY() - a.centerY() - staff.gap) < .18f * staff.gap) {
                    upper = a;
                    lower = b;
                    twoLobes = true;
                }
            }
            // A staff rule through a tilted half note can split its mask into
            // two peaks. Retain a compact parent with one enclosed diagonal.
            if (twoLobes && staff.count >= 3 && compactOpenHead(gray, width, height, component.centerX(),
                    component.centerY(), component.maxX()-component.minX()+1, componentHeight, staff.gap))
                twoLobes = false;
            if (twoLobes) {
                if (lineage != null) lineage.commit(List.of(upper, lower));
                // A three-head parent can leave two ovals in one otherwise plausible lobe.
                // Refine only a strictly smaller tall child, with the same split proofs and
                // already-committed exact lineage. One refinement bounds this route to four heads.
                for (Component part : List.of(upper, lower)) {
                    float partHeight = part.maxY() - part.minY() + 1f;
                    if (retainedRefinements > 0
                            && part.area() < component.area()
                            && partHeight < componentHeight
                            && partHeight >= staff.gap * 1.45f
                            && part.maxX() - part.minX() + 1 <= staff.gap * 1.8f) {
                        var proposal = splitStackedHeads(labels, gray, width, height, List.of(part),
                                staffs, null, 0);
                        if (provedRetainedHeadPair(gray, width, height, proposal, staff.gap)) {
                            result.addAll(splitStackedHeads(labels, gray, width, height,
                                    List.of(part), staffs, membership, retainedRefinements - 1));
                        } else result.add(part);
                    } else result.add(part);
                }
            } else result.add(component);
        }
        return List.copyOf(result);
    }

    private static boolean provedRetainedHeadPair(byte[] gray, int width, int height,
            List<Component> parts, float gap) {
        if (gray == null || parts.size() != 2
                || !printedFilledOval(gray, width, parts.get(0), gap)
                || !printedFilledOval(gray, width, parts.get(1), gap)) return false;
        int[] a = attachedRawStem(gray, width, height, parts.get(0), gap);
        int[] b = attachedRawStem(gray, width, height, parts.get(1), gap);
        return a != null && b != null && a[2] == b[2]
                && Math.abs(a[0] - b[0]) <= Math.max(1, Math.round(gap * .2f))
                && Math.abs(a[1] - b[1]) <= Math.max(1, Math.round(gap * .3f));
    }

    private static boolean mixedStemmedVerticalVoices(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component a,
            Component b,
            float gap) {
        boolean aOpen = hasOpenCenter(labels, gray, width, height, a, gap);
        boolean bOpen = hasOpenCenter(labels, gray, width, height, b, gap);
        if (aOpen == bOpen
                || !hasAttachedStem(labels, width, height, a, gap)
                || !hasAttachedStem(labels, width, height, b, gap)) return false;
        Component hollow = aOpen ? a : b, filled = aOpen ? b : a;
        if (!hasRawUnisonHollowCore(gray, width, height, hollow)) return false;
        int ink = 0, total = 0;
        for (int y = Math.round(filled.centerY() - gap * .2f);
                y <= Math.round(filled.centerY() + gap * .2f);
                y++)
            for (int x = Math.round(filled.centerX() - gap * .25f);
                    x <= Math.round(filled.centerX() + gap * .25f);
                    x++) {
                if (x < 0 || x >= width || y < 0 || y >= height) return false;
                total++;
                if ((gray[y * width + x] & 255) < 165) ink++;
            }
        return total >= 8 && ink >= total * .9f;
    }

    /**
     * Thin semantic bridges can join a tightly engraved repeated run. Require distinct raw oval
     * lobes and an attached stem for every recovered attack.
     */
    /** Two filled unisons need two separate printed shafts in the same direction. */
    private static List<Component> splitTouchingRepeatedHeads(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        if (gray == null || staff == null) return List.of();
        float gap = staff.pitchGap;
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (w < gap * 1.8f || w > gap * 3.1f || h < gap * .65f || h > gap * 1.4f) return List.of();
        int middle = (head.minX() + head.maxX()) / 2;
        Component left = horizontalHeadSlice(labels, width, head, head.minX(), middle);
        Component right = horizontalHeadSlice(labels, width, head, middle + 1, head.maxX());
        if (left == null
                || right == null
                || !plausibleHead(left, gap)
                || !plausibleHead(right, gap)
                || Math.abs(left.centerY() - right.centerY()) > gap * .25f
                || left.area() < gap * gap * .4f
                || right.area() < gap * gap * .4f
                || hasOpenCenter(labels, gray, width, height, left, gap)
                || hasOpenCenter(labels, gray, width, height, right, gap)) return List.of();
        int[] a = attachedRawStem(gray, width, height, left, gap);
        int[] b = attachedRawStem(gray, width, height, right, gap);
        if (a == null
                || b == null
                || a[2] != b[2]
                || b[0] - a[0] < gap * .8f
                || b[0] - a[0] > gap * 1.9f) return List.of();
        int leftPeak = 0, rightPeak = 0, neck = h;
        for (int x = head.minX(); x <= head.maxX(); x++) {
            int ink = 0;
            for (int y = head.minY(); y <= head.maxY(); y++)
                if ((gray[y * width + x] & 255) < 165) ink++;
            if (x < middle) leftPeak = Math.max(leftPeak, ink);
            if (x > middle) rightPeak = Math.max(rightPeak, ink);
            if (Math.abs(x - middle) <= Math.max(1, Math.round(gap * .15f)))
                neck = Math.min(neck, ink);
        }
        if (Math.min(leftPeak, rightPeak) < gap * .65f
                || neck > Math.min(leftPeak, rightPeak) * .8f) return List.of();
        return List.of(left, right);
    }

    private static List<Component> splitRepeatedHeadRun(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        if (gray == null || staff == null) return List.of();
        float gap = staff.gap;
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (w < gap * 3.2f || h < gap * .65f || h > gap * 1.4f) return List.of();
        int[] columns = new int[w];
        for (int x = 0; x < w; x++)
            for (int y = head.minY(); y <= head.maxY(); y++)
                if ((gray[y * width + head.minX() + x] & 255) <= 165) columns[x]++;
        List<Integer> cuts = new ArrayList<>();
        for (int x = 0; x < w; ) {
            if (columns[x] > h * .35f) {
                x++;
                continue;
            }
            int start = x;
            while (x < w && columns[x] <= h * .35f) x++;
            if (start > 0 && x < w) cuts.add(head.minX() + (start + x - 1) / 2);
        }
        if (cuts.size() < 2) return List.of();
        cuts.add(head.maxX());
        List<Component> result = new ArrayList<>();
        int left = head.minX();
        for (int right : cuts) {
            Component part = horizontalHeadSlice(labels, width, head, left, right);
            left = right + 1;
            if (part == null
                    || !plausibleHead(part, gap)
                    || part.maxX() - part.minX() + 1 < gap * .8f
                    || part.maxX() - part.minX() + 1 > gap * 1.9f
                    || part.area() < gap * gap * .4f
                    || Math.abs(part.centerY() - head.centerY()) > gap * .25f
                    || hasOpenCenter(labels, gray, width, height, part, gap)
                    || attachedRawStem(gray, width, height, part, gap) == null) return List.of();
            int peak = 0;
            for (int x = part.minX(); x <= part.maxX(); x++)
                peak = Math.max(peak, columns[x - head.minX()]);
            if (peak < h * .7f) return List.of();
            result.add(part);
        }
        return List.copyOf(result);
    }

    /** Recovers two closely printed third dyads joined only in the coarse head mask. */
    private static List<Component> splitCompactJoinedThirds(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        float gap = staff.gap;
        int shaftTop = head.minY() - Math.round(gap * 1.78f);
        if (shaftTop < 0) return List.of();
        var shafts = new ArrayList<Integer>(2);
        for (int x = head.minX(); x <= head.maxX(); x++) {
            if (!darkColumn(gray, width, x, shaftTop, head.minY() - 1, .89f)) continue;
            int first = x;
            while (x < head.maxX() && darkColumn(gray, width, x + 1, shaftTop, head.minY() - 1, .89f))
                x++;
            int thickness = x - first + 1;
            if (thickness < 2 || thickness > gap * .28f) return List.of();
            shafts.add((first + x) / 2);
        }
        if (shafts.size() != 2) return List.of();
        int a = shafts.get(0), b = shafts.get(1);
        if (b - a < gap * 1.38f || b - a > gap * 1.77f) return List.of();
        // The upward shafts stand to the right of both filled bodies.
        int cut = (a + b) / 2 - Math.round(gap * .57f);
        if (cut <= head.minX() || cut >= head.maxX()) return List.of();
        var left =
                provedFilledChordPieces(
                        labels,
                        gray,
                        width,
                        height,
                        horizontalHeadSlice(labels, width, head, head.minX(), cut),
                        staff);
        var right =
                provedFilledChordPieces(
                        labels,
                        gray,
                        width,
                        height,
                        horizontalHeadSlice(labels, width, head, cut + 1, head.maxX()),
                        staff);
        if (!sharesCompactUpShaft(gray, width, height, left, a, gap)
                || !sharesCompactUpShaft(gray, width, height, right, b, gap)) return List.of();
        var result = new ArrayList<Component>(4);
        result.addAll(left);
        result.addAll(right);
        return List.copyOf(result);
    }

    private static boolean sharesCompactUpShaft(
            byte[] gray, int width, int height, List<Component> notes, int column, float gap) {
        if (notes.size() != 2) return false;
        var upper = notes.get(0);
        var lower = notes.get(1);
        if (lower.centerY() - upper.centerY() < gap * .8f
                || lower.centerY() - upper.centerY() > gap * 1.2f
                || Math.abs(lower.centerX() - upper.centerX()) > gap * .17f
                || column - lower.centerX() < gap * .45f
                || column - lower.centerX() > gap * .82f) return false;
        var shafts =
                PrintedBeamShafts.at(
                        gray,
                        width,
                        height,
                        upper.centerX(),
                        upper.centerY(),
                        gap,
                        new PrintedBeamShafts.Budget(50_000));
        return shafts.size() == 1
                && shafts.get(0).direction() == -1
                && column >= shafts.get(0).left()
                && column <= shafts.get(0).right()
                && darkColumn(
                        gray,
                        width,
                        column,
                        Math.round(upper.centerY()),
                        Math.round(lower.centerY() - gap * .16f),
                        .92f);
    }

    static boolean darkColumn(
            byte[] gray, int width, int x, int top, int bottom, float coverage) {
        int ink = 0;
        for (int y = top; y <= bottom; y++) if ((gray[y * width + x] & 255) < 170) ink++;
        return ink >= (bottom - top + 1) * coverage;
    }

    /**
     * A wide mask may bridge two close chord attacks. Separate only two independently printed
     * shafts whose pieces each contain proved ovals.
     */
    private static List<Component> splitJoinedChordAttacks(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        if (gray == null || staff == null) return List.of();
        float gap = staff.gap;
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (w >= gap * 2.6f && w < gap * 3.2f && h >= gap * 2.2f && h <= gap * 3.05f) {
            var compact = splitCompactJoinedThirds(labels, gray, width, height, head, staff);
            if (!compact.isEmpty()) return compact;
        }
        if (w >= gap * 2.42f && w < gap * 3.2f && h >= gap * 2.2f && h <= gap * 3.35f)
            return splitCompactBeamedThirds(labels, gray, width, height, head, staff);
        if (w < gap * 3.2f || w > gap * 7 || h < gap * 1.6f || h > gap * 4.4f) return List.of();
        for (int direction : new int[] {-1, 1}) {
            List<Integer> shafts = new ArrayList<>();
            for (int x = head.minX(); x <= head.maxX(); x++) {
                int ink = 0, total = 0;
                for (int d = 1; d <= gap * 1.8f; d++) {
                    int y = (direction < 0 ? head.minY() : head.maxY()) + direction * d;
                    if (y < 0 || y >= height) break;
                    total++;
                    if ((gray[y * width + x] & 255) < 170) ink++;
                }
                if (total < gap * 1.6f || ink < total * .9f) continue;
                if (shafts.isEmpty() || x - shafts.get(shafts.size() - 1) > gap * .3f)
                    shafts.add(x);
            }
            if (shafts.size() >= 3) {
                var run = AccidentalRailEvidence.splitSteppedRun(labels, gray, width, height, head, gap, shafts, direction);
                if (!run.isEmpty()) return run;
            }
            for (int i = 1; i < shafts.size(); i++) {
                int a = shafts.get(i - 1), b = shafts.get(i);
                if (b - a < gap * 2 || b - a > gap * 5) continue;
                int cut = (a + b) / 2;
                Component left = horizontalHeadSlice(labels, width, head, head.minX(), cut);
                Component right = horizontalHeadSlice(labels, width, head, cut + 1, head.maxX());
                List<Component> first =
                        provedFilledChordPieces(labels, gray, width, height, left, staff);
                List<Component> second =
                        provedFilledChordPieces(labels, gray, width, height, right, staff);
                if (!first.isEmpty() && !second.isEmpty()) {
                    List<Component> result = new ArrayList<>(first);
                    result.addAll(second);
                    return result;
                }
            }
        }
        return List.of();
    }

    /** Separate two third dyads bridged by the semantic mask when both own a printed double beam. */
    private static List<Component> splitCompactBeamedThirds(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        float gap = staff.gap;
        for (int direction : new int[] {-1, 1}) {
            int near = (direction < 0 ? head.minY() : head.maxY()) + direction;
            int far = near + direction * Math.round(gap * 1.7f);
            int top = Math.min(near, far), bottom = Math.max(near, far);
            if (top < 0 || bottom >= height) continue;
            var columns = new ArrayList<Integer>(2);
            for (int x = head.minX(); x <= head.maxX(); x++) {
                if (!darkColumn(gray, width, x, top, bottom, .89f)) continue;
                int start = x;
                while (x < head.maxX() && darkColumn(gray, width, x + 1, top, bottom, .89f)) x++;
                int thickness = x - start + 1;
                if (thickness >= 2 && thickness <= gap * .28f) columns.add((start + x) / 2);
            }
            if (columns.size() != 2) continue;
            int a = columns.get(0), b = columns.get(1);
            if (b - a < gap * 1.17f || b - a > gap * 1.8f) continue;
            int cut = (a + b) / 2 + direction * Math.round(gap * .57f);
            if (cut <= head.minX() || cut >= head.maxX()) continue;
            var left = compactBeamedThirdPieces(labels, gray, width, height,
                    horizontalHeadSlice(labels, width, head, head.minX(), cut), staff);
            var right = compactBeamedThirdPieces(labels, gray, width, height,
                    horizontalHeadSlice(labels, width, head, cut + 1, head.maxX()), staff);
            var first = compactThirdShaft(gray, width, height, left, a, gap, direction);
            var second = compactThirdShaft(gray, width, height, right, b, gap, direction);
            if (first != null && second != null
                    && WrappedEighthTriplets.matchesBeamRails(gray, width, height, first, second, gap, 2))
                return List.of(left.get(0), left.get(1), right.get(0), right.get(1));
        }
        return List.of();
    }

    private static List<Component> compactBeamedThirdPieces(
            byte[] labels, byte[] gray, int width, int height, Component slice, Staff staff) {
        if (slice == null) return List.of();
        var filled = provedFilledChordPieces(labels, gray, width, height, slice, staff);
        if (filled.size() == 2) return filled;
        var pieces = splitRegularStack(labels, width, slice, staff);
        if (pieces.size() != 2) return List.of();
        for (var piece : pieces)
            if (hasOpenCenter(labels, gray, width, height, piece, staff.gap)
                    || !FilledSparseBeamHead.matches(gray, width, height, piece.centerX(), piece.centerY(), staff.gap))
                return List.of();
        return pieces;
    }

    private static PrintedBeamShafts.Shaft compactThirdShaft(
            byte[] gray, int width, int height, List<Component> pieces, int column, float gap, int direction) {
        if (pieces.size() != 2) return null;
        var upper = pieces.get(0);
        var lower = pieces.get(1);
        var near = direction < 0 ? upper : lower;
        var far = direction < 0 ? lower : upper;
        float offset = direction * (far.centerX() - column);
        if (lower.centerY() - upper.centerY() < gap * .8f || lower.centerY() - upper.centerY() > gap * 1.2f
                || Math.abs(lower.centerX() - upper.centerX()) > gap * .18f
                || offset < gap * .38f || offset > gap * .86f) return null;
        int first = Math.round(upper.centerY() + (direction > 0 ? gap * .15f : 0));
        int last = Math.round(lower.centerY() - (direction < 0 ? gap * .15f : 0));
        if (!darkColumn(gray, width, column, first, last, .92f)) return null;
        var shafts = PrintedBeamShafts.at(gray, width, height, near.centerX(), near.centerY(),
                gap, new PrintedBeamShafts.Budget(50_000));
        if (shafts.size() != 1) return null;
        var shaft = shafts.get(0);
        return shaft.direction() == direction && column >= shaft.left() && column <= shaft.right() ? shaft : null;
    }

    private static List<Component> provedFilledChordPieces(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        if (head == null) return List.of();
        for (int trim = 0; trim <= Math.round(staff.gap * .5f); trim++)
            for (boolean top : new boolean[] {false, true}) {
                Component candidate =
                        componentSlice(
                                labels,
                                width,
                                head,
                                head.minY() + (top ? trim : 0),
                                head.maxY() - (top ? 0 : trim));
                if (candidate == null) continue;
                List<Component> parts = splitRegularStack(labels, width, candidate, staff);
                if (parts.isEmpty()) parts = CompactLedgerSteps.sideBySideSeconds(labels, width, candidate, staff.gap);
                if (parts.size() < 2) continue;
                boolean valid = true;
                List<Component> trimmed = new ArrayList<>();
                for (Component p : parts) {
                    Component oval = trimFilledLobe(labels, gray, width, p, staff.gap);
                    if (hasOpenCenter(labels, gray, width, height, p, staff.gap)
                            || !printedFilledOval(gray, width, oval, staff.gap)) {
                        valid = false;
                        break;
                    }
                    trimmed.add(oval);
                }
                if (valid) return trimmed;
            }
        return List.of();
    }

    /**
     * A narrow raw-ink neck and opposing stems identify two touching filled voices. Split before
     * event decoding so each head retains its own position and duration.
     */
    static List<Component> splitCrossedLeadAndFlag(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component original, List<Component> split, List<Component> components,
            List<Staff> staffs) {
        if (!RasterEvidence.sameRaster(gray, raw) || gray == raw || split.size() > 2) return List.of();
        Staff bass = StaffHeadAssignment.nearestHeadStaff(staffs, original.maxY());
        if (bass == null || bass.count != 2 || bass.index != 1) return List.of();
        int staffIndex = staffs.indexOf(bass);
        if (staffIndex < 1) return List.of();
        Staff treble = staffs.get(staffIndex - 1);
        float gap = bass.gap;
        if (treble.count != 2 || treble.index != 0 || gap < 12 || gap > 26
                || original.centerY() < bass.top - gap * 3.5f
                || original.centerY() > bass.top + gap * 1.8f) return List.of();
        Component lead, flagged;
        if (split.size() == 2) {
            lead = split.get(0);
            flagged = split.get(1);
            if (flagged.centerY() - lead.centerY() < gap * .82f
                    || flagged.centerY() - lead.centerY() > gap * 1.18f
                    || Math.abs(lead.centerX() - flagged.centerX()) > gap * .20f) return List.of();
        } else {
            float spanX = original.maxX() - original.minX() + 1;
            float spanY = original.maxY() - original.minY() + 1;
            if (spanX < gap * 1.72f || spanX > gap * 2.24f
                    || spanY < gap * 1.35f || spanY > gap * 1.82f) return List.of();
            int splitX = (original.minX() + original.maxX()) / 2;
            lead = horizontalHeadSlice(labels, width, original, original.minX(), splitX);
            flagged = horizontalHeadSlice(labels, width, original, splitX + 1, original.maxX());
            if (lead == null || flagged == null || flagged.centerX() - lead.centerX() < gap * .74f
                    || flagged.centerY() - lead.centerY() < gap * .33f
                    || flagged.centerY() - lead.centerY() > gap * .67f) return List.of();
        }
        if (!plausibleHead(lead, gap) || !plausibleHead(flagged, gap)) return List.of();
        for (byte[] ink : new byte[][] {gray, raw}) {
            if (!FilledSparseBeamHead.completeInterior(ink, width, height, lead.centerX(), lead.centerY(), gap)
                    || !FilledSparseBeamHead.completeInterior(ink, width, height, flagged.centerX(), flagged.centerY(), gap))
                return List.of();
            var stem = PairedTremoloInk.stem(ink, width, height, flagged.centerX(), flagged.centerY(), gap, -1);
            if (stem == null || !CurvedFlagEvidence.hasCurvedFlag(labels, ink, width, height, flagged, gap,
                    stem.x(), stem.endY(), false)) return List.of();
        }
        Component first = crossedLeadFollower(components, treble, lead, lead, gap);
        if (first == null) return List.of();
        Component second = crossedLeadFollower(components, treble, lead, first, gap);
        if (second == null || !RepeatedBeamedTriplets.closedCrossedLead(gray, raw, width, height, gap,
                lead.centerX(), lead.centerY(), first.centerX(), first.centerY(), second.centerX(), second.centerY()))
            return List.of();
        return List.of(lead, flagged);
    }

    private static Component crossedLeadFollower(List<Component> components, Staff treble,
            Component lead, Component preceding, float gap) {
        Component next = null;
        for (var head : components) {
            float dx = head.centerX() - preceding.centerX();
            if (dx < gap * 1.35f || dx > gap * 3.45f
                    || lead.centerY() - head.centerY() < gap * 2.1f
                    || head.centerY() < treble.top - gap * 2.5f
                    || head.centerY() > treble.bottom + gap * 2.4f
                    || !plausibleHead(head, gap)) continue;
            if (next == null || head.centerX() < next.centerX()) next = head;
        }
        return next;
    }

    private static List<Component> splitTouchingFilledVoices(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        if (gray == null || staff == null) return List.of();
        float gap = staff.pitchGap;
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (w < gap * 1.8f || w > gap * 3.1f || h < gap * .65f || h > gap * 1.4f) return List.of();
        int middle = (head.minX() + head.maxX()) / 2;
        Component left = horizontalHeadSlice(labels, width, head, head.minX(), middle);
        Component right = horizontalHeadSlice(labels, width, head, middle + 1, head.maxX());
        if (left == null
                || right == null
                || !plausibleHead(left, gap)
                || !plausibleHead(right, gap)
                || Math.abs(left.centerY() - right.centerY()) > gap * .3f
                || left.area() < gap * gap * .35f
                || right.area() < gap * gap * .35f
                || hasOpenCenter(labels, gray, width, height, left, gap)
                || hasOpenCenter(labels, gray, width, height, right, gap)) return List.of();
        int leftUp = attachedStemReach(labels, width, height, left, gap, true);
        int leftDown = attachedStemReach(labels, width, height, left, gap, false);
        int rightUp = attachedStemReach(labels, width, height, right, gap, true);
        int rightDown = attachedStemReach(labels, width, height, right, gap, false);
        int minimum = Math.max(3, Math.round(gap * .72f));
        boolean opposing =
                (leftDown >= minimum
                                && rightUp >= minimum
                                && leftUp < minimum
                                && rightDown < minimum)
                        || (leftUp >= minimum
                                && rightDown >= minimum
                                && leftDown < minimum
                                && rightUp < minimum);
        if (!opposing) return List.of();
        int leftPeak = 0, rightPeak = 0, neck = h;
        for (int x = head.minX(); x <= head.maxX(); x++) {
            int ink = 0;
            for (int y = head.minY(); y <= head.maxY(); y++)
                if ((gray[y * width + x] & 255) < 165) ink++;
            if (x < middle) leftPeak = Math.max(leftPeak, ink);
            if (x > middle) rightPeak = Math.max(rightPeak, ink);
            if (Math.abs(x - middle) <= Math.max(1, Math.round(gap * .15f)))
                neck = Math.min(neck, ink);
        }
        if (Math.min(leftPeak, rightPeak) < gap * .65f
                || neck > Math.min(leftPeak, rightPeak) * .6f) return List.of();
        return List.of(left, right);
    }

    /**
     * A filled voice can touch two hollow chord heads on the opposite side of the stem. Require the
     * two printed open centres before splitting this unusually wide component; an ordinary filled
     * chord is not sufficient.
     */
    private static List<Component> splitMixedUnisonStack(
            byte[] labels, byte[] gray, int width, int height, Component source, Staff staff) {
        if (gray == null || staff == null) return List.of();
        float gap = staff.gap;
        int w = source.maxX() - source.minX() + 1, h = source.maxY() - source.minY() + 1;
        if (w < gap * 2.6f || w > gap * 3.6f || h < gap * 1.8f || h > gap * 2.7f) return List.of();
        int middle = source.minX() + Math.round(gap * 1.45f);
        Component left = horizontalHeadSlice(labels, width, source, source.minX(), middle);
        Component right = horizontalHeadSlice(labels, width, source, middle + 1, source.maxX());
        if (left == null
                || right == null
                || !plausibleHead(left, gap)
                || left.maxY() - left.minY() > gap * 1.4f
                || hasOpenCenter(labels, gray, width, height, left, gap)
                || !hasAttachedStem(labels, width, height, left, gap)) return List.of();
        List<Component> parts = splitRegularStack(labels, width, right, staff);
        if (parts.size() != 2) return List.of();
        for (Component part : parts)
            if (!hasOpenCenter(labels, gray, width, height, part, gap)) return List.of();
        if (parts.stream().noneMatch(part -> Math.abs(part.centerY() - left.centerY()) < gap * .3f))
            return List.of();
        return List.of(left, parts.get(0), parts.get(1));
    }

    /** Separate touching filled and hollow heads only when each retains its own oval. */
    private static List<Component> splitTouchingMixedVoices(
            byte[] labels, byte[] gray, int width, int height, Component source, Staff staff) {
        if (gray == null || staff == null) return List.of();
        float gap = staff.pitchGap;
        int w = source.maxX() - source.minX() + 1, h = source.maxY() - source.minY() + 1;
        if (w < gap * 2.15f || w > gap * 3 || h < gap * .85f || h > gap * 1.25f) return List.of();
        int split = (source.minX() + source.maxX()) / 2;
        Component first = horizontalHeadSlice(labels, width, source, source.minX(), split);
        Component last = horizontalHeadSlice(labels, width, source, split + 1, source.maxX());
        if (first == null || last == null || !plausibleHead(first, gap) || !plausibleHead(last, gap))
            return List.of();
        float dx = Math.abs(last.centerX() - first.centerX()), dy = Math.abs(last.centerY() - first.centerY());
        if (dx < gap * .85f || dx > gap * 1.42f || dy > gap * .22f) return List.of();
        boolean openFirst = hasOpenCenter(labels, gray, width, height, first, gap);
        boolean openLast = hasOpenCenter(labels, gray, width, height, last, gap);
        if (openFirst == openLast) return List.of();
        var hollow = openFirst ? first : last;
        var filled = openFirst ? last : first;
        if (!printedOpenOval(labels, gray, width, height, hollow, gap)
                || !printedFilledOval(gray, width, filled, gap)) return List.of();
        int stem = Math.max(attachedStemReach(labels, width, height, filled, gap, true),
                attachedStemReach(labels, width, height, filled, gap, false));
        return stem >= gap * .94f ? List.of(first, last) : List.of();
    }

    // One narrow lobe of a touching triad may fall just short of the
    // global width threshold. Require three regular peaks and two valleys
    // before passing the slices to the ordinary head and lineage checks.
    static void recoverWeakStackLobe(List<Float> centers, int[] rows, int peak, int top, float gap) {
        if (centers.size() == 3) {
            // A shallow notch can make the opposite end count twice.
            if (Math.min(centers.get(1) - centers.get(0), centers.get(2) - centers.get(1)) > .55f * gap) return;
        } else if (centers.size() != 2) return;
        if (rows.length < 2.75f * gap || rows.length > 3.4f * gap
                || peak < gap || peak > 1.7f * gap) return;
        float[] peaks = new float[3];
        int n = 0;
        for (int y = 0; y < rows.length;) {
            if (rows[y] < .79f * peak) {
                y++;
                continue;
            }
            int start = y;
            while (y < rows.length && rows[y] >= .79f * peak) y++;
            if (y - start < Math.max(2, Math.round(gap * .2f))) continue;
            if (n == 3) return;
            float center = (start + y - 1) * .5f;
            if (Math.abs(center - rows.length * (n + .5f) / 3) > .2f * gap) return;
            if (n > 0) {
                int valley = peak;
                for (int j = Math.round(peaks[n - 1]); j < start; j++) valley = Math.min(valley, rows[j]);
                if (valley > .72f * peak) return;
            }
            peaks[n++] = center;
        }
        if (n != 3) return;
        centers.clear();
        for (float center : peaks) centers.add(top + center);
    }

    // A shallow dip can split a single filled oval into two high plateaus.
    // Require three equally spaced lobes and preserve actual inter-head valleys.
    static void mergeShallowMiddleNotch(List<Float> centers, int[] rows, int peak, int top, float gap) {
        if (centers.size() != 4 || rows.length < 2.7f * gap || rows.length > 3.4f * gap
                || peak < gap || peak > 1.7f * gap) return;
        float left = centers.get(1), right = centers.get(2);
        if (right - left > .58f * gap) return;
        float middle = (left + right) * .5f;
        if (Math.abs(middle - centers.get(0) - gap) > .18f * gap
                || Math.abs(centers.get(3) - middle - gap) > .18f * gap) return;
        for (int i = Math.round(left) - top; i <= Math.round(right) - top; i++)
            if (rows[i] < .80f * peak) return;
        centers.set(1, middle);
        centers.remove(2);
    }

    /**
     * Follow every broad oval lobe, rather than choosing the single darkest neck. A filled-in
     * ledger bridge can move that neck inside a hollow head, and a triad has two necks.
     * Staff-spaced broad lobes establish the actual centres.
     */
    static List<Component> splitRegularStack(
            byte[] labels, int width, Component component, Staff staff) {
        return splitRegularStack(labels, width, component, staff, null);
    }

    private static List<Component> splitRegularStack(
            byte[] labels,
            int width,
            Component component,
            Staff staff,
            ExactComponentMembers.Split lineage) {
        if (staff == null) return List.of();
        float gap = staff.gap;
        int height = component.maxY() - component.minY() + 1;
        if (height < gap * 1.7f
                || height > gap * 4.4f
                || component.maxX() - component.minX() + 1 > gap * 1.8f) return List.of();
        int[] rows = new int[height];
        int peak = 0;
        for (int y = 0; y < height; y++) {
            for (int x = component.minX(); x <= component.maxX(); x++)
                if (labels[(component.minY() + y) * width + x] == OmrMeasurePostProcessor.NOTEHEAD)
                    rows[y]++;
            peak = Math.max(peak, rows[y]);
        }
        if (peak < gap * .75f) return List.of();
        List<Float> centers = new ArrayList<>();
        for (int y = 0; y < height; ) {
            if (rows[y] < peak * .85f) {
                y++;
                continue;
            }
            int start = y;
            while (y < height && rows[y] >= peak * .85f) y++;
            // A one-row contour island is not another oval lobe.
            if (y - start < Math.max(2, Math.round(gap * .20f))) continue;
            centers.add(component.minY() + (start + y - 1) * .5f);
        }
        if (centers.size() == 4)
            mergeShallowMiddleNotch(centers, rows, peak, component.minY(), gap);
        else if (centers.size() == 2 || centers.size() == 3)
            recoverWeakStackLobe(centers, rows, peak, component.minY(), gap);
        if (centers.size() < 2 || centers.size() > 4) return List.of();
        for (int i = 1; i < centers.size(); i++) {
            float separation = centers.get(i) - centers.get(i - 1);
            if (separation < gap * .75f || separation > gap * 1.4f) return List.of();
        }
        List<Component> parts = new ArrayList<>();
        int top = component.minY();
        for (int i = 0; i < centers.size(); i++) {
            int bottom =
                    i + 1 == centers.size()
                            ? component.maxY()
                            : Math.round((centers.get(i) + centers.get(i + 1)) * .5f);
            Component part = componentSlice(labels, width, component, top, bottom, lineage);
            if (part == null
                    || !plausibleHead(part, gap)
                    || Math.abs(part.centerY() - centers.get(i)) > gap * .3f) return List.of();
            parts.add(part);
            top = bottom + 1;
        }
        if (lineage != null) lineage.commit(parts);
        return parts;
    }

    // The global contour threshold can lose a faint lobe. Accept a tall
    // stack only when each oval has a broad printed core and an independent
    // narrow neck separates each pair, even at lower mask confidence.
    private static List<Component> splitTallStack(byte[] labels, byte[] gray, int width,
            Component parent, float gap, ExactComponentMembers.Split lineage) {
        int w = parent.maxX() - parent.minX() + 1, h = parent.maxY() - parent.minY() + 1;
        if (gray == null || gap < 7 || w < .85f * gap || w > 1.65f * gap
                || h < 3.65f * gap || h > 4.35f * gap) return List.of();
        List<Component> parts = new ArrayList<>(4);
        int previousPeak = 0;
        for (int i = 0; i < 4; i++) {
            int top = parent.minY() + i * h / 4;
            int bottom = parent.minY() + (i + 1) * h / 4 - 1;
            int peak = 0, neck = w, core = 0;
            for (int y = Math.max(parent.minY(), top - Math.round(.2f * gap)); y <= bottom; y++) {
                int count = 0, dark = 0;
                for (int x = parent.minX(); x <= parent.maxX(); x++) {
                    int p = y * width + x;
                    if (labels[p] != OmrMeasurePostProcessor.NOTEHEAD) continue;
                    count++;
                    if ((gray[p] & 255) < 170) dark++;
                }
                if (Math.abs(y - top + .5f) <= .2f * gap) neck = Math.min(neck, count);
                if (Math.abs(y - (top + bottom) * .5f) <= .3f * gap) {
                    peak = Math.max(peak, count);
                    if (count >= .75f * gap && dark >= .3f * gap) core++;
                }
            }
            if (core < .3f * gap || (i > 0 && neck > .8f * Math.min(previousPeak, peak)))
                return List.of();
            Component slice = componentSlice(labels, width, parent, top, bottom, lineage);
            if (slice == null || Math.abs(slice.centerY() - (top + bottom) * .5f) > .18f * gap
                    || Math.abs(slice.centerX() - parent.centerX()) > .23f * gap) return List.of();
            parts.add(slice);
            previousPeak = peak;
        }
        if (lineage != null) lineage.commit(parts);
        return parts;
    }

    /** Alternating seconds share a central stem and form two staggered thirds. */
    private static List<Component> splitAlternatingSeconds(byte[] labels, byte[] gray, int width,
            int height, Component head, Staff staff, ExactComponentMembers.Split lineage) {
        if (gray == null || staff == null || staff.gap < 7) return List.of();
        float gap = staff.gap;
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (w < 2.1f * gap || w > 2.8f * gap || h < 2.25f * gap || h > 2.85f * gap
                || head.area() < 2.8f * gap * gap) return List.of();
        int middle = (head.minX() + head.maxX()) / 2;
        int length = Math.round(1.45f * gap);
        int cut = -1;
        int offset = Math.round(.22f * gap);
        for (int x = middle - offset; x <= middle + offset; x++) {
            if (cut >= 0 && Math.abs(cut - middle) <= Math.abs(x - middle)) break;
            for (int step : new int[] {-1, 1}) {
                int y = step < 0 ? head.minY() : head.maxY();
                if (y + step * length < 0 || y + step * length >= height) continue;
                int stem = 0;
                for (int i = 1; i <= length; i++) {
                    int k = (y + i * step) * width + x;
                    if ((gray[k] & 255) < 165 && labels[k] == OmrMeasurePostProcessor.STEM_OR_REST)
                        stem++;
                }
                if (stem >= .8f * length) cut = x;
            }
        }
        if (cut < 0) return List.of();
        Component left = horizontalHeadSlice(labels, width, head, head.minX(), cut);
        Component right = horizontalHeadSlice(labels, width, head, cut + 1, head.maxX());
        if (left == null || right == null) return List.of();
        float stagger = Math.abs(left.centerY() - right.centerY());
        if (stagger < .28f * gap || stagger > .7f * gap) return List.of();
        List<Component> parts = new ArrayList<>(4);
        for (Component column : List.of(left, right)) {
            int seam = (int) column.centerY();
            var top = componentSlice(labels, width, column, head.minY(), seam, lineage);
            var bottom = componentSlice(labels, width, column, seam + 1, head.maxY(), lineage);
            if (top == null || bottom == null || Math.abs(top.centerX() - bottom.centerX()) > .24f * gap
                    || bottom.centerY() - top.centerY() < .75f * gap
                    || bottom.centerY() - top.centerY() > 1.25f * gap) return List.of();
            for (Component part : List.of(top, bottom)) {
                if (part.area() < .5f * gap * gap || (!printedFilledOval(gray, width, part, gap)
                        && !printedFilledOval(gray, width, trimFilledLobe(labels, gray, width, part, gap), gap)))
                    return List.of();
                parts.add(part);
            }
        }
        parts.sort(Comparator.comparingDouble(Component::centerY));
        for (int i = 1; i < 4; i++) {
            Component a = parts.get(i - 1), b = parts.get(i);
            float step = b.centerY() - a.centerY();
            if (step < .3f * gap || step > .7f * gap || Math.abs(a.centerX() - b.centerX()) < .85f * gap)
                return List.of();
        }
        if (lineage != null) lineage.commit(parts);
        return parts;
    }

    /** A middle head displaced to the other side of a common stem can join both outer heads. */
    static CompactSecondTriad splitCompactSecondTriad(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff,
            ExactComponentMembers.Collector membership) {
        if (gray == null || staff == null) return null;
        float gap = staff.pitchGap;
        int wide = head.maxX() - head.minX() + 1, tall = head.maxY() - head.minY() + 1;
        if (gap < 5 || wide < 2.2f * gap || wide > 3.2f * gap
                || tall < 1.65f * gap || tall > 2.35f * gap) return null;

        int middle = (head.minX() + head.maxX()) / 2;
        int offset = Math.max(1, Math.round(gap * .23f));
        int length = Math.round(gap * 1.7f);
        int midY = (head.minY() + head.maxY()) / 2;
        for (int direction : new int[] {-1, 1}) {
            int y = direction < 0 ? head.minY() : head.maxY();
            if (y + direction * length < 0 || y + direction * length >= height) continue;
            int step = -direction;
            int x = middle + step * offset;
            for (; Math.abs(x - middle) <= offset; x -= step) {
                int owned = 0;
                for (int d = 1; d <= length; d++) {
                    int pixel = (y + direction * d) * width + x;
                    if (labels[pixel] == OmrMeasurePostProcessor.STEM_OR_REST
                            && (gray[pixel] & 255) < 165) owned++;
                }
                if (owned < length * .9f) continue;
                int cut = direction < 0 ? x : x - 1;
                var doubled = horizontalHeadSlice(labels, width, head,
                        direction < 0 ? head.minX() : cut + 1, direction < 0 ? cut : head.maxX());
                var center = horizontalHeadSlice(labels, width, head,
                        direction < 0 ? cut + 1 : head.minX(), direction < 0 ? head.maxX() : cut);
                if (doubled == null || center == null) continue;
                var upper = componentSlice(labels, width, doubled, head.minY(), midY);
                var lower = componentSlice(labels, width, doubled, midY + 1, head.maxY());
                if (upper == null || lower == null
                        || Math.abs(upper.centerX() - lower.centerX()) > .22f * gap
                        || (center.centerX() - (upper.centerX() + lower.centerX()) * .5f) * step < .75f * gap
                        || center.centerY() - upper.centerY() < .32f * gap
                        || center.centerY() - upper.centerY() > .68f * gap
                        || lower.centerY() - center.centerY() < .32f * gap
                        || lower.centerY() - center.centerY() > .68f * gap) continue;

                var parts = List.of(upper, center, lower);
                if (parts.stream().anyMatch(p -> !plausibleHead(p, gap)
                        || p.maxX() - p.minX() + 1 < .85f * gap
                        || p.maxX() - p.minX() + 1 > 1.8f * gap)) continue;
                boolean open = parts.stream().allMatch(p -> printedOpenOval(labels, gray, width, height, p, gap)
                        && hasRawUnisonHollowCore(gray, width, height, p));
                boolean filled = !open && parts.stream().allMatch(p -> printedFilledOval(gray, width, p, gap)
                        && !hasRawUnisonHollowCore(gray, width, height, p));
                if (!open && !filled) continue;
                if (membership == null) return new CompactSecondTriad(parts, step);
                var lineage = membership.beginSplit(head, labels, width);
                var retained = List.of(
                        ComponentExtraction.componentSlice(labels, width, doubled, head.minY(), midY, lineage, true),
                        ComponentExtraction.componentSlice(labels, width, center, head.minY(), head.maxY(), lineage, true),
                        ComponentExtraction.componentSlice(labels, width, doubled, midY + 1, head.maxY(), lineage, true));
                return new CompactSecondTriad(retained, step);
            }
        }
        return null;
    }

    /** Two already owned outer ties fix the attack pair for the displaced interior bow. */
    static void retainCompactMiddleTies(List<DetectedNote> notes,
            Map<Component, CompactSecondTriad> chords, Map<Component, List<Component>> middleBows,
            Map<Component, Component> tieSources) {
        if (middleBows.isEmpty() || tieSources.isEmpty()) return;
        var owners = new IdentityHashMap<Component, Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var head = notes.get(i).head();
            if (chords.containsKey(head)) owners.merge(head, i, (first, duplicate) -> -1);
        }
        for (var entry : middleBows.entrySet()) {
            var beginChord = chords.get(entry.getKey());
            var from = beginChord.heads();
            int middle = owners.getOrDefault(from.get(1), -1);
            if (middle < 0 || owners.getOrDefault(from.get(0), -1) < 0
                    || owners.getOrDefault(from.get(2), -1) < 0) continue;
            CompactSecondTriad target = null;
            for (var claim : tieSources.entrySet()) {
                if (claim.getValue() != from.get(0)) continue;
                var group = chords.get(claim.getKey());
                if (group == null || claim.getKey() != group.heads().get(0)
                        || tieSources.get(group.heads().get(2)) != from.get(2)) continue;
                if (target != null) {
                    target = null;
                    break;
                }
                target = group;
            }
            if (target == null) continue;
            var to = target.heads();
            int end = owners.getOrDefault(to.get(1), -1);
            if (end <= middle || owners.getOrDefault(to.get(0), -1) < 0
                    || owners.getOrDefault(to.get(2), -1) < 0) continue;
            var first = notes.get(middle);
            var last = notes.get(end);
            var a = first.event();
            var b = last.event();
            if (b.tiedFromPrevious() || a.staffIndex() != b.staffIndex() || a.staffCount() != b.staffCount()
                    || a.measureIndex() != b.measureIndex() || a.staffStep() != b.staffStep()
                    || a.clefBottomDiatonic() != b.clefBottomDiatonic()
                    || a.octaveShift() != b.octaveShift() || a.writtenAccidental() != b.writtenAccidental()
                    || a.kind() != ScoreNoteEvent.Kind.PITCHED || b.kind() != ScoreNoteEvent.Kind.PITCHED
                    || a.crossStaffBeam() || b.crossStaffBeam() || a.positionInMeasure() >= b.positionInMeasure()
                    || ScoreNoteTiming.grace(a) || ScoreNoteTiming.grace(b)) continue;
            float gap = (first.staffGap() + last.staffGap()) * .5f;
            int startEdge = first.head().maxX();
            int nextColumn = Math.min(to.get(0).minX(), to.get(2).minX());
            if (entry.getValue().stream().noneMatch(bow ->
                    Math.abs(bow.minX() - startEdge) <= .52f * gap
                            && Math.abs(bow.maxX() - nextColumn) <= .52f * gap)) continue;
            notes.set(end, new DetectedNote(b.withIncomingTie(a.writtenAccidental()), last.head(), last.staffGap()));
            tieSources.put(last.head(), first.head());
        }
    }

    /** A displaced second can connect a complete filled chord into one wide mask. */
    private static List<Component> splitFilledSecondChord(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            int depth) {
        if (gray == null || staff == null || depth > 4) return List.of();
        float gap = staff.pitchGap;
        if (head.maxX() - head.minX() + 1 < gap * 2.1f || head.maxX() - head.minX() + 1 > gap * 3.2f)
            return List.of();
        List<Component> seconds = CompactLedgerSteps.sideBySideSeconds(labels, width, head, gap);
        if (!seconds.isEmpty()) {
            // Do not trim a genuine hollow oval down to its dark lower rim.
            if (seconds.stream()
                    .anyMatch(
                            p ->
                                    hasOpenCenter(labels, gray, width, height, p, gap)
                                            && hasRawUnisonHollowCore(gray, width, height, p)))
                return List.of();
            List<Component> trimmed = new ArrayList<>();
            for (Component part : seconds)
                trimmed.add(trimFilledLobe(labels, gray, width, part, gap));
            seconds = trimmed;
        }
        if (!seconds.isEmpty()
                && seconds.stream().allMatch(p -> printedFilledOval(gray, width, p, gap))) {
            // Require the actual common shaft, not just two nearby dark blobs.
            int left = Math.max(seconds.get(0).minX(), seconds.get(1).minX()) - 2;
            int right = Math.min(seconds.get(0).maxX(), seconds.get(1).maxX()) + 2;
            for (int x = Math.max(0, left); x <= Math.min(width - 1, right); x++)
                for (int direction : new int[] {-1, 1}) {
                    int ink = 0, total = 0;
                    for (int d = 1; d <= gap * 1.8f; d++) {
                        int y = (direction < 0 ? head.minY() : head.maxY()) + direction * d;
                        if (y < 0 || y >= height) break;
                        total++;
                        if ((gray[y * width + x] & 255) < 165) ink++;
                    }
                    if (total >= gap * 1.6f && ink >= total * .9f) return seconds;
                }
            return List.of();
        }
        int span = head.maxY() - head.minY() + 1;
        if (span < gap * 2.2f || span > gap * 6) return List.of();
        for (boolean top : new boolean[] {true, false}) {
            int edge = top ? head.minY() + Math.round(gap) - 1 : head.maxY() - Math.round(gap) + 1;
            Component outer =
                    componentSlice(
                            labels, width, head, top ? head.minY() : edge, top ? edge : head.maxY());
            Component rest =
                    componentSlice(
                            labels,
                            width,
                            head,
                            top ? edge + 1 : head.minY(),
                            top ? head.maxY() : edge - 1);
            if (outer == null
                    || rest == null
                    || !plausibleHead(outer, gap)
                    || outer.maxX() - outer.minX() + 1 > gap * 1.8f
                    || !printedFilledOval(gray, width, outer, gap)) continue;
            List<Component> tail =
                    splitFilledSecondChord(labels, gray, width, height, rest, staff, depth + 1);
            if (tail.isEmpty()) continue;
            List<Component> result = new ArrayList<>(tail);
            result.add(outer);
            result.sort(Comparator.comparingDouble(Component::centerY));
            return result;
        }
        return List.of();
    }

    /**
     * The lower second of a dense downstem chord can merge with three ordinary thirds.
     * Separate the lobes only when all four filled ovals own the same printed shaft.
     */
    private static List<Component> splitDisplacedFilledThirds(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        if (gray == null || staff == null) return List.of();
        float gap = staff.gap;
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (w < gap * 2.2f || w > gap * 3.2f || h < gap * 3.2f || h > gap * 4.7f
                || head.minY() >= staff.top - gap * 2 || Math.abs(head.maxY() - staff.top) > gap * .85f)
            return List.of();
        int probe = Math.round(gap * 2.1f);
        if (head.maxY() + probe >= height) return List.of();
        int middle = (head.minX() + head.maxX()) / 2;
        int margin = Math.round(gap * .24f);
        for (int x = middle - margin; x <= middle + margin; x++) {
            int ink = 0;
            for (int y = head.maxY() + 1; y <= head.maxY() + probe; y++)
                if ((gray[y * width + x] & 255) < 165) ink++;
            if (ink < probe * .92f || !SingleShaftChords.thinShaftRun(gray, width, height, head, x,
                    head.maxY() + probe, 1, gap, 165)) continue;
            var left = horizontalHeadSlice(labels, width, head, head.minX(), x);
            var displaced = left == null ? null : componentSlice(labels, width, left,
                    head.maxY() - Math.round(gap * 1.25f), head.maxY());
            var stack = horizontalHeadSlice(labels, width, head, x, head.maxX());
            if (displaced == null || stack == null || !printedFilledOval(gray, width, displaced, gap))
                continue;
            var fitted = splitRegularStack(labels, width, stack, staff);
            if (fitted.size() != 3) continue;
            var thirds = fitted.stream().map(part -> trimFilledLobe(labels, gray, width, part, gap)).toList();
            int complete = 0;
            for (var part : thirds) if (printedFilledOval(gray, width, part, gap)) complete++;
            // Touching ledger ink may square one carved edge. Its centre must still be solid.
            if (complete < 2 || thirds.stream().anyMatch(part -> !filledThirdCore(labels, gray, width, part, gap)))
                continue;
            var lowest = thirds.get(2);
            float dx = lowest.centerX() - displaced.centerX(), dy = displaced.centerY() - lowest.centerY();
            if (dx < gap * .9f || dx > gap * 1.6f || dy < gap * .30f || dy > gap * .78f
                    || Math.abs(thirds.get(0).centerX() - lowest.centerX()) > gap * .25f
                    || Math.abs(thirds.get(1).centerX() - lowest.centerX()) > gap * .25f)
                continue;
            var split = new ArrayList<>(thirds);
            split.add(displaced);
            return split;
        }
        return List.of();
    }

    /** An upstem ledger chord can fuse three aligned thirds and a right-displaced top second. */
    // A downstem can put the lowest head on the opposite side of a touching third.
    private static List<Component> splitLowerSecondDyad(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        if (gray == null || staff == null || staff.count != 2 || staff.gap < 12) return List.of();
        float gap = staff.gap;
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (w < 2.3f*gap || w > 3.15f*gap || h < 2.3f*gap || h > 3.1f*gap
                || head.maxY() + 1.2f*gap >= height || head.minY() < staff.top - gap
                || head.maxY() > staff.bottom + 1.2f*gap) return List.of();
        int middle = (head.minX() + head.maxX())/2;
        for (int x = middle-2; x <= middle+2; x++) {
            int ink = 0;
            for (int y = head.maxY() + 1; y <= head.maxY() + 1.2f*gap; y++)
                if ((gray[y*width+x]&255)<165) ink++;
            if (ink < gap) continue;
            var a = horizontalHeadSlice(labels, width, head, head.minX(), x-1);
            var b = horizontalHeadSlice(labels, width, head, x, head.maxX());
            if (a == null || b == null) continue;
            var displaced = componentSlice(labels, width, a, head.maxY()-Math.round(gap*1.22f), head.maxY());
            var first = componentSlice(labels, width, b, head.minY(), head.minY()+Math.round(gap)-1);
            var second = componentSlice(labels, width, b, head.minY()+Math.round(gap), head.maxY());
            if (first == null || second == null || displaced == null) continue;
            if (Math.abs(first.centerX()-second.centerX()) > .23f*gap
                    || second.centerX()-displaced.centerX() < .95f*gap || second.centerX()-displaced.centerX() > 1.65f*gap
                    || displaced.centerY()-second.centerY() < .33f*gap || displaced.centerY()-second.centerY() > .8f*gap
                    || second.centerY()-first.centerY() < .8f*gap || second.centerY()-first.centerY() > 1.25f*gap) continue;
            var parts = List.of(displaced, first, second);
            if (parts.stream().allMatch(p -> p.area() >= .58f*gap*gap && filledThirdCore(labels, gray, width, p, gap)))
                return parts;
        }
        return List.of();
    }

    // Two voices can form three touching thirds. The first open head
    // and the last filled head belong to different horizontal positions.
    private static List<Component> splitOffsetThirds(byte[] labels, byte[] gray, int width, int height,
            Component head, float gap, ExactComponentMembers.Split lineage) {
        int h = head.maxY() - head.minY() + 1, w = head.maxX() - head.minX() + 1;
        if (gray == null || gap < 8 || h < 2.9f * gap || h > 3.35f * gap
                || w < 1.7f * gap || w > 2.1f * gap || head.area() < .55f * w * h) return List.of();
        var parts = new ArrayList<Component>(3);
        for (int i = 0; i < 3; i++) {
            int top = head.minY() + i * h / 3, end = head.minY() + (i + 1) * h / 3 - 1;
            var part = componentSlice(labels, width, head, top, end, lineage);
            if (part == null || !plausibleHead(part, gap) || part.area() < .75f * gap * gap
                    || Math.abs(part.centerY() - (top + end) * .5f) > gap * .18f) return List.of();
            parts.add(part);
        }
        var upper = parts.get(0);
        var middle = parts.get(1);
        var lower = parts.get(2);
        float dx = lower.centerX() - upper.centerX();
        if (dx < gap * .3f || dx > gap * .7f
                || !ArtificialHarmonics.enclosedCounter(gray, width, height,
                        upper.centerX(), upper.centerY(), gap * .86f, gap * .36f)
                || !filledThirdCore(labels, gray, width, lower, gap)) return List.of();
        boolean open = ArtificialHarmonics.enclosedCounter(gray, width, height,
                middle.centerX(), middle.centerY(), gap * .86f, gap * .36f);
        if (Math.abs(middle.centerX() - (open ? upper : lower).centerX()) > gap * .2f
                || !open && !filledThirdCore(labels, gray, width, middle, gap)
                || attachedStemReach(labels, width, height, open ? lower : middle, gap, true) < gap * 1.5f) return List.of();
        if (lineage != null) lineage.commit(parts);
        return parts;
    }

    private static List<Component> splitDenseThirds(byte[] labels, byte[] gray, int width, int height,
            Component head, float gap, ExactComponentMembers.Split lineage) {
        int h = head.maxY() - head.minY() + 1, w = head.maxX() - head.minX() + 1;
        if (gray == null || gap < 10 || gap > 30 || h < 2.86f * gap || h > 3.55f * gap
                || w < 1.06f * gap || w > 1.68f * gap || head.area() < .57f * w * h) return List.of();
        boolean shaft = false;
        int probe = Math.round(1.8f * gap);
        for (int di : new int[]{-1, 1}) {
            int edge = di < 0 ? head.minY() : head.maxY();
            if (edge + di * probe < 0 || edge + di * probe >= height) continue;
            int center = di < 0 ? head.maxX() : head.minX();
            for (int x = center - 2; x <= center + 2; x++) {
                if (x < 1 || x + 1 >= width) continue;
                int dark = 0;
                for (int j = 1; j <= probe; j++) {
                    int k = (edge + di * j) * width + x;
                    if ((gray[k] & 255) < 165 || (gray[k+1] & 255) < 165 || (gray[k-1] & 255) < 165) dark++;
                }
                if (dark > .94f * probe) shaft = true;
            }
        }
        if (!shaft) return List.of();
        var result = new ArrayList<Component>();
        for (int i = 0; i < 3; i++) {
            int top = head.minY() + i * h / 3, end = head.minY() + (i+1) * h / 3 - 1;
            var part = componentSlice(labels, width, head, top, end, lineage);
            if (part == null || !filledThirdCore(labels, gray, width, part, gap)
                    || Math.abs(part.centerX() - head.centerX()) > .22f * gap) return List.of();
            result.add(part);
        }
        if (lineage != null) lineage.commit(result);
        return result;
    }

    private static List<Component> splitUpstemDisplacedThirds(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        if (gray == null || staff == null || staff.count != 2) return List.of();
        float gap = staff.pitchGap;
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (w < gap * 2.2f || w > gap * 3.2f || h < gap * 3.2f || h > gap * 4.7f
                || head.maxY() <= staff.pitchBottom + gap * 1.6f
                || Math.abs(head.minY() - staff.pitchBottom) > gap * 1.95f) return List.of();
        int probe = Math.round(gap * 2.1f), end = head.minY() - probe;
        if (end < 0) return List.of();
        int middle = (head.minX() + head.maxX()) / 2;
        int margin = Math.round(gap * .24f);
        for (int x = middle - margin; x <= middle + margin; x++) {
            int ink = 0;
            for (int y = end; y < head.minY(); y++)
                if ((gray[y * width + x] & 255) < 165) ink++;
            if (ink < probe * .92f || !SingleShaftChords.thinShaftRun(gray, width, height, head, x, end, -1, gap, 165))
                continue;
            var displacedSide = horizontalHeadSlice(labels, width, head, x + 1, head.maxX());
            var displaced = displacedSide == null ? null : componentSlice(labels, width, displacedSide,
                    head.minY(), head.minY() + Math.round(gap * 1.25f));
            var stack = horizontalHeadSlice(labels, width, head, head.minX(), x);
            if (displaced == null || stack == null) continue;
            if (!printedFilledOval(gray, width, displaced, gap)
                    && (displaced.maxY() - displaced.minY() + 1 > Math.ceil(1.3f * gap)
                    || displaced.maxX() - displaced.minX() + 1 > 1.7f * gap
                    || displaced.area() < .99f * gap * gap
                    || !filledThirdCore(labels, gray, width, displaced, gap))) continue;
            var fitted = splitRegularStack(labels, width, stack, staff);
            if (fitted.isEmpty()) fitted = splitDenseThirds(labels, gray, width, height, stack, gap, null);
            if (fitted.size() != 3) continue;
            var thirds = fitted.stream().map(part -> trimFilledLobe(labels, gray, width, part, gap)).toList();
            if (thirds.stream().filter(part -> printedFilledOval(gray, width, part, gap)).count() < 2
                    || thirds.stream().anyMatch(part -> !filledThirdCore(labels, gray, width, part, gap))) continue;
            var highest = thirds.get(0);
            float dx = displaced.centerX() - highest.centerX(), dy = highest.centerY() - displaced.centerY();
            if (dx < gap * .9f || dx > gap * 1.6f || dy < gap * .30f || dy > gap * .78f
                    || Math.abs(thirds.get(1).centerX() - highest.centerX()) > gap * .25f
                    || Math.abs(thirds.get(2).centerX() - highest.centerX()) > gap * .25f) continue;
            var split = new ArrayList<>(thirds);
            split.add(displaced);
            return split;
        }
        return List.of();
    }

    private static boolean centeredOnLowerRule(float y, float[] frame) {
        return Math.abs(y - frame[0] + frame[1]) < frame[1] * .28f;
    }

    private static Component trimFilledLobe(
            byte[] labels, byte[] gray, int width, Component head, float gap) {
        int h = head.maxY() - head.minY() + 1, w = head.maxX() - head.minX() + 1;
        int[] rows = new int[h];
        for (int y = 0; y < h; y++)
            for (int x = head.minX(); x <= head.maxX(); x++)
                if ((gray[(head.minY() + y) * width + x] & 255) < 165) rows[y]++;
        int bestStart = -1, bestEnd = -1;
        for (int y = 0; y < h; ) {
            if (rows[y] < w * .48f) {
                y++;
                continue;
            }
            int start = y;
            while (y < h && rows[y] >= w * .48f) y++;
            if (y - start >= gap * .4f
                    && y - start <= gap * 1.25f
                    && y - start > bestEnd - bestStart) {
                bestStart = start;
                bestEnd = y;
            }
        }
        if (bestStart < 0) return head;
        Component trimmed =
                componentSlice(
                        labels,
                        width,
                        head,
                        Math.max(head.minY(), head.minY() + bestStart - 2),
                        Math.min(head.maxY(), head.minY() + bestEnd + 1));
        return trimmed == null ? head : trimmed;
    }

    /** Peel independently open outer ovals until a displaced hollow second remains. */
    private static List<Component> splitHollowSecondChord(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            int depth) {
        if (gray == null || staff == null || depth > 4) return List.of();
        float gap = staff.pitchGap;
        if (head.maxX() - head.minX() + 1 < gap * 2.1f || head.maxX() - head.minX() + 1 > gap * 3.2f)
            return List.of();
        List<Component> seconds = CompactLedgerSteps.sideBySideSeconds(labels, width, head, gap);
        if (!seconds.isEmpty()
                && seconds.stream()
                        .allMatch(p -> printedOpenOval(labels, gray, width, height, p, gap)))
            return seconds;
        int span = head.maxY() - head.minY() + 1;
        if (span < gap * 2.2f || span > gap * 6) return List.of();
        for (boolean top : new boolean[] {true, false}) {
            int edge = top ? head.minY() + Math.round(gap) - 1 : head.maxY() - Math.round(gap) + 1;
            Component outer =
                    componentSlice(
                            labels, width, head, top ? head.minY() : edge, top ? edge : head.maxY());
            Component rest =
                    componentSlice(
                            labels,
                            width,
                            head,
                            top ? edge + 1 : head.minY(),
                            top ? head.maxY() : edge - 1);
            if (outer == null
                    || rest == null
                    || !plausibleHead(outer, gap)
                    || outer.maxX() - outer.minX() + 1 > gap * 1.8f
                    || !printedOpenOval(labels, gray, width, height, outer, gap)) continue;
            List<Component> tail =
                    splitHollowSecondChord(labels, gray, width, height, rest, staff, depth + 1);
            if (tail.isEmpty()) continue;
            List<Component> result = new ArrayList<>(tail);
            result.add(outer);
            result.sort(Comparator.comparingDouble(Component::centerY));
            return result;
        }
        return List.of();
    }

    /**
     * Ledger paint can hide a middle lobe of a hollow triad in the mask. Accept equal slices only
     * when every slice contains an independently printed open oval.
     */
    private static List<Component> splitHollowStack(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        if (gray == null || staff == null) return List.of();
        float gap = staff.pitchGap;
        int span = head.maxY() - head.minY() + 1;
        int count = Math.round(span / gap);
        if (count < 3
                || count > 4
                || span < gap * (count - .25f)
                || span > gap * (count + .4f)
                || head.maxX() - head.minX() + 1 > gap * 2.2f) return List.of();
        List<Component> parts = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int top = head.minY() + Math.round(i * span / (float) count);
            int bottom = head.minY() + Math.round((i + 1) * span / (float) count) - 1;
            Component part = componentSlice(labels, width, head, top, bottom);
            if (part == null
                    || !plausibleHead(part, gap)
                    || part.maxX() - part.minX() + 1 < gap * .75f
                    || !hasOpenCenter(labels, gray, width, height, part, gap)) return List.of();
            if (!parts.isEmpty()) {
                float separation = part.centerY() - parts.get(parts.size() - 1).centerY();
                if (separation < gap * .75f || separation > gap * 1.4f) return List.of();
            }
            parts.add(part);
        }
        // Open air between a pair a fourth apart is not a third head.
        // Leave a narrow, unprinted central bridge to the ordinary neck split.
        if (count == 3 && gap <= 32) {
            var mid = parts.get(1);
            int row = Math.round(mid.centerY()) * width;
            int marks = 0, ink = 0;
            for (int x = head.minX(); x <= head.maxX(); x++) {
                if (labels[row + x] == OmrMeasurePostProcessor.NOTEHEAD) marks++;
                if ((gray[row + x] & 255) < 165) ink++;
            }
            if (marks <= .4f * gap && ink <= .3f * gap && !HollowChordRecovery.enclosedHollowInk(gray, width, mid, true))
                return List.of();
        }
        return parts;
    }

    /** Whole-note seconds can touch a vertical column of other open heads. */
    private static List<Component> splitWholeSecondStack(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        if (gray == null || staff == null) return List.of();
        float gap = staff.pitchGap;
        float w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (w < gap * 3.1f || w > gap * 4.2f || h < gap * 2.5f || h > gap * 4.4f) return List.of();
        for (boolean leafLeft : new boolean[] {true, false}) {
            int middle = Math.round((head.minX() + head.maxX()) * .5f + (leafLeft ? -.1f : .1f) * gap);
            Component leaf =
                    horizontalHeadSlice(
                            labels,
                            width,
                            head,
                            leafLeft ? head.minX() : middle + 1,
                            leafLeft ? middle : head.maxX());
            Component column =
                    horizontalHeadSlice(
                            labels,
                            width,
                            head,
                            leafLeft ? middle + 1 : head.minX(),
                            leafLeft ? head.maxX() : middle);
            if (leaf == null
                    || column == null
                    || !plausibleHead(leaf, gap)
                    || leaf.maxY() - leaf.minY() + 1 > gap * 1.4f
                    || leaf.maxY() - leaf.minY() + 1 < gap * .65f
                    || !printedOpenOval(labels, gray, width, height, leaf, gap)
                    || hasAttachedStem(labels, width, height, leaf, gap)) continue;
            List<Component> stack = splitHollowStack(labels, gray, width, height, column, staff);
            if (stack.size() < 3) continue;
            boolean valid = true, second = false;
            for (Component part : stack) {
                if (!printedOpenOval(labels, gray, width, height, part, gap)
                        || hasAttachedStem(labels, width, height, part, gap)) valid = false;
                float dy = Math.abs(part.centerY() - leaf.centerY());
                if (dy >= gap * .3f && dy <= gap * .75f) second = true;
            }
            if (!valid || !second) continue;
            List<Component> result = new ArrayList<>(stack);
            result.add(leaf);
            result.sort(Comparator.comparingDouble(Component::centerY));
            return result;
        }
        return List.of();
    }
}
