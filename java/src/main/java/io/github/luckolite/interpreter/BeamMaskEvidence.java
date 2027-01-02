// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.BeamCountEvidence.beamCore;
import static io.github.luckolite.interpreter.BeamCountEvidence.continuousBeamRail;
import static io.github.luckolite.interpreter.OpposedBeamEvidence.filledBeamEndpointCore;
import static io.github.luckolite.interpreter.PrintedNoteValues.completeHeadMembers;
import static io.github.luckolite.interpreter.ScoreGeometry.containingMeasureForStaff;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;

final class BeamMaskEvidence {
    private BeamMaskEvidence() {}

    static List<Component> staffRuleBeamMasks(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            List<Component> heads, List<Staff> staffs) {
        if (gray == null || source == null || gray.length != source.length) return List.of();
        var rejected = new ArrayList<Component>();
        for (Component mask : heads) {
            Staff staff = nearestHeadStaff(staffs, mask.centerY());
            if (staff == null || staff.count != 1 || staff.gap < 10 || staff.gap > 28) continue;
            float gap = staff.gap;
            if (wideBorrowedStaffRuleMask(labels, gray, source, width, height, mask, heads, staff)) {
                rejected.add(mask);
                continue;
            }
            float size = gap * gap;
            int across = mask.maxX() - mask.minX() + 1, depth = mask.maxY() - mask.minY() + 1;
            if (Math.abs(mask.centerY() - staff.bottom) > gap * .36f
                    || across < gap * 1.32f || across > gap * 1.62f
                    || depth < gap * .88f || depth > gap * 1.12f
                    || mask.area() < size * .44f || mask.area() > size * .66f
                    || attachedRawStem(gray, width, height, mask, gap, 2, 170) != null
                    || attachedRawStem(source, width, height, mask, gap, 2, 170) != null) continue;

            var left = new ArrayList<int[]>();
            var right = new ArrayList<int[]>();
            for (Component head : heads) {
                if (Math.abs(head.centerX() - mask.centerX()) > gap * 2
                        || mask.centerY() - head.centerY() < gap * 2.2f
                        || mask.centerY() - head.centerY() > gap * 3.2f
                        || head.area() < size * .98f
                        || nearestHeadStaff(staffs, head.centerY()) != staff
                        || !filledBeamEndpointCore(source, width, height, head, gap)) continue;
                int[] stem = attachedRawStem(gray, width, height, head, gap, 2, 170);
                if (stem == null || stem[2] != 1 || stem[1] - head.centerY() < gap * 3.05f
                        || !java.util.Arrays.equals(
                                stem, attachedRawStem(source, width, height, head, gap, 2, 170))) continue;
                if (mask.minX() - stem[0] >= gap * .30f && mask.minX() - stem[0] <= gap * .78f)
                    left.add(stem);
                if (stem[0] - mask.maxX() >= gap * .30f && stem[0] - mask.maxX() <= gap * .78f)
                    right.add(stem);
            }
            if (left.size() != 1 || right.size() != 1) continue;
            int[] a = left.get(0), b = right.get(0);
            int span = b[0] - a[0];
            float slope = (b[1] - a[1]) / (float) span;
            if (span < gap * 2.15f || span > gap * 2.75f
                    || Math.abs(slope) < .045f || Math.abs(slope) > .14f) continue;
            int[] members = completeHeadMembers(labels, width, height, mask);
            if (members != null && followsBeamsAtStaffRule(
                    gray, source, width, height, a, b, mask, members, slope, gap)) rejected.add(mask);
        }
        return rejected;
    }

    private static boolean wideBorrowedStaffRuleMask(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            Component mask, List<Component> heads, Staff staff) {
        float gap = staff.gap;
        int across = mask.maxX() - mask.minX() + 1, depth = mask.maxY() - mask.minY() + 1;
        if (Math.abs(mask.centerY() - staff.bottom) > gap * .26f
                || across < gap * 2.05f || across > gap * 2.55f
                || depth < gap * .50f || depth > gap * .82f
                || mask.area() < gap * gap * .70f || mask.area() > gap * gap * 1.0f
                || filledBeamEndpointCore(gray, width, height, mask, gap)
                || filledBeamEndpointCore(source, width, height, mask, gap)) return false;
        int[] reverse = attachedRawStem(gray, width, height, mask, gap, 2, 170);
        if (reverse == null || reverse[2] != -1
                || reverse[0] > mask.maxX() || mask.maxX() - reverse[0] > gap * .35f
                || mask.centerY() - reverse[1] < gap * 5.3f
                || mask.centerY() - reverse[1] > gap * 7.4f
                || !java.util.Arrays.equals(
                        reverse, attachedRawStem(source, width, height, mask, gap, 2, 170)))
            return false;

        var shafts = ChordBeamSupport.wideMergedDyadShafts(gray, width, height, mask, heads, gap * 1.025f, 2.35f);
        WideMergedRailShaft left = null, middle = null, right = null;
        for (var shaft : shafts) {
            if (!heldBeamShaftPair(source, width, height, shaft, gap)) continue;
            float offset = shaft.trace()[0] - reverse[0];
            if (Math.abs(offset) <= Math.round(gap * .17f)
                    && Math.abs(shaft.upper().centerY() - reverse[1]) <= gap * .32f) {
                if (middle != null) return false;
                middle = shaft;
            } else if (offset >= -gap * 3.35f && offset <= -gap * 2.6f
                    && mask.minX() - shaft.trace()[0] >= gap * .85f) {
                if (left != null) return false;
                left = shaft;
            } else if (offset >= gap * 1.65f && offset <= gap * 2.4f
                    && shaft.trace()[0] - mask.maxX() >= gap * 1.20f) {
                if (right != null) return false;
                right = shaft;
            }
        }
        if (left == null || middle == null || right == null) return false;
        var a = left.trace();
        var b = right.trace();
        float slope = (b[1] - a[1]) / (float) (b[0] - a[0]);
        if (Math.abs(slope) > .18f
                || Math.abs(middle.trace()[1] - a[1] - slope * (middle.trace()[0] - a[0])) > gap * .15f)
            return false;
        int[] members = completeHeadMembers(labels, width, height, mask);
        return members != null && followsBeamsAtStaffRule(
                gray, source, width, height, a, b, mask, members, slope, gap);
    }

    private static boolean heldBeamShaftPair(
            byte[] source, int width, int height, WideMergedRailShaft shaft, float gap) {
        int[] upper = attachedRawStem(source, width, height, shaft.upper(), gap, 2, 170);
        int[] lower = attachedRawStem(source, width, height, shaft.lower(), gap, 2, 170);
        return java.util.Arrays.equals(shaft.trace(), upper)
                && lower != null && lower[2] == 1
                && Math.abs(lower[0] - upper[0]) <= gap * .15f
                && Math.abs(lower[1] - upper[1]) <= gap * .15f
                && filledBeamEndpointCore(source, width, height, shaft.upper(), gap * 1.025f)
                && filledBeamEndpointCore(source, width, height, shaft.lower(), gap * 1.025f);
    }

    private static boolean followsBeamsAtStaffRule(
            byte[] gray, byte[] source, int width, int height,
            int[] a, int[] b, Component mask, int[] members, float slope, float gap) {
        float firstMember = Float.POSITIVE_INFINITY, lastMember = Float.NEGATIVE_INFINITY;
        int dark = 0;
        for (int pixel : members) {
            float depth = a[1] + slope * (pixel % width - a[0]) - pixel / width;
            firstMember = Math.min(firstMember, depth);
            lastMember = Math.max(lastMember, depth);
            if ((gray[pixel] & 255) < 185 && (source[pixel] & 255) < 185) dark++;
        }
        if (dark < members.length * .96f) return false;
        int margin = Math.max(3, Math.round(gap * .25f));
        int first = a[0] + margin, last = b[0] - margin;
        int primary = Math.round(gap * .27f);
        if (!continuousBeamRail(gray, width, height, a, slope, first, last, primary)
                || !continuousBeamRail(source, width, height, a, slope, first, last, primary))
            return false;
        for (int further = Math.round(gap * 1.0f); further <= Math.round(gap * 1.18f); further++) {
            if (firstMember < primary - gap * .20f || lastMember > further + gap * .32f
                    || !continuousBeamRail(gray, width, height, a, slope, first, last, further)
                    || !continuousBeamRail(source, width, height, a, slope, first, last, further))
                continue;
            int seam = (primary + further) / 2;
            int clear = 0;
            for (int x = first; x <= last; x++) {
                int y = Math.round(a[1] + slope * (x - a[0])) - seam;
                if (y < 1 || y >= height - 1) return false;
                // At the converging staff rule the seam remains visible only near one end.
                boolean paper = !beamCore(gray, width, height, x, y, 1)
                        && !beamCore(source, width, height, x, y, 1);
                clear = paper ? clear + 1 : 0;
                if (clear >= Math.max(3, Math.round(gap * .18f))
                        && (x <= mask.minX() + gap * .25f || x >= mask.maxX())) return true;
            }
        }
        return false;
    }

    /** A clipped opening triplet can lend its filled rail to two separate head masks. */
    static List<Component> clippedTripletRailAliases(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            List<Component> heads, List<Staff> staffs, List<MeasureRegion> measures,
            java.util.Set<Component> singleRailStarts) {
        if (gray == null || source == null || gray.length != source.length) return List.of();
        var rejected = new ArrayList<Component>();
        for (var cap : heads) {
            var staff = nearestHeadStaff(staffs, cap.centerY());
            if (staff == null || staff.count != 1) continue;
            float gap = staff.gap;
            if (gap < 10 || gap > 30 || cap.area() < gap * gap * .74f || cap.area() > gap * gap
                    || cap.maxX() - cap.minX() + 1 < gap * 1.30f
                    || cap.maxX() - cap.minX() + 1 > gap * 1.58f
                    || cap.maxY() - cap.minY() + 1 < gap * .74f
                    || cap.maxY() - cap.minY() + 1 > gap * .99f) continue;
            int index = containingMeasureForStaff(
                    measures, cap.centerX() / width, cap.centerY() / height, staff, height);
            if (index <= 0 || index + 1 >= measures.size()) continue;
            var bar = measures.get(index);
            if (Math.abs(bar.top() - measures.get(index - 1).top()) * height > gap * .33f
                    || Math.abs(bar.top() - measures.get(index + 1).top()) * height > gap * .33f)
                continue;
            int[] reverse = attachedRawStem(gray, width, height, cap, gap, 2, 170);
            if (reverse == null || reverse[2] != 1 || reverse[0] < cap.minX()
                    || reverse[0] > cap.minX() + gap * .12f
                    || reverse[1] - cap.centerY() < gap * 3.5f
                    || reverse[1] - cap.centerY() > gap * 4.5f
                    || !java.util.Arrays.equals(reverse,
                            attachedRawStem(source, width, height, cap, gap, 2, 170)))
                continue;
            var owners = new ArrayList<Component>(3);
            for (var head : heads) {
                float before = head.centerX() - reverse[0], drop = reverse[1] - head.centerY();
                if (head == cap || before < -gap * .78f || before > gap * 4.4f
                        || drop < -gap * .25f || drop > gap * 2.45f
                        || nearestHeadStaff(staffs, head.centerY()) != staff
                        || !filledBeamEndpointCore(source, width, height, head, gap)) continue;
                owners.add(head);
                if (owners.size() > 3) break;
            }
            if (owners.size() != 3) continue;
            owners.sort(java.util.Comparator.comparingDouble(h -> h.centerX()));
            var first = owners.get(0);
            if (reverse[0] - first.centerX() < gap * .42f
                    || reverse[0] - first.centerX() > gap * .73f
                    || Math.abs(reverse[1] - first.centerY()) > gap * .24f
                    || first.centerX() - bar.left() * width < gap * .8f
                    || first.centerX() - bar.left() * width > gap * 1.65f) continue;
            var a = clippedOpeningTriplet(gray, width, height, gap, owners);
            var b = clippedOpeningTriplet(source, width, height, gap, owners);
            if (a == null || b == null || Math.abs(a[0].endY() - b[0].endY()) > 1
                    || Math.abs(a[2].endY() - b[2].endY()) > 1
                    || Math.abs((a[0].left() + a[0].right()) * .5f - reverse[0]) > 1
                    || !maskInsideOpeningRail(labels, gray, source, width, height, cap, a, gap))
                continue;
            Component fragment = null;
            for (var small : heads) {
                if (small.centerX() < owners.get(1).centerX() + gap * .9f
                        || small.centerX() > owners.get(2).centerX() + gap * .12f
                        || small.centerY() > cap.centerY() - gap * .6f
                        || small.centerY() < cap.centerY() - gap * 2.2f
                        || small.area() > gap * gap * .28f
                        || small.maxX() - small.minX() + 1 > gap * .8f
                        || small.maxY() - small.minY() + 1 > gap * .7f
                        || attachedRawStem(gray, width, height, small, gap, 2, 170) != null
                        || attachedRawStem(source, width, height, small, gap, 2, 170) != null
                        || !maskInsideOpeningRail(labels, gray, source, width, height, small, a, gap))
                    continue;
                if (fragment != null) {
                    fragment = null;
                    break;
                }
                fragment = small;
            }
            if (fragment != null) {
                rejected.add(cap);
                rejected.add(fragment);
                singleRailStarts.add(first);
            }
        }
        return rejected;
    }

    /** A reverse mask can borrow the middle upshaft of a closed bar's opening single beam. */
    static List<Component> interiorOpeningRailMasks(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            List<Component> heads, List<Staff> staffs, List<MeasureRegion> measures) {
        if (gray == null || source == null) return List.of();
        var rejected = new ArrayList<Component>();
        for (var mask : heads) {
            var staff = nearestHeadStaff(staffs, mask.centerY());
            if (staff == null || staff.count != 1) continue;
            float gap = staff.gap;
            int across = mask.maxX() - mask.minX() + 1, depth = mask.maxY() - mask.minY() + 1;
            if (gap < 10 || across < gap * .93f || across > gap * 1.19f
                    || depth < gap * .60f || depth > gap * .84f
                    || mask.area() < gap * gap * .42f || mask.area() > gap * gap * .61f
                    || filledBeamEndpointCore(source, width, height, mask, gap)
                    || filledBeamEndpointCore(gray, width, height, mask, gap)) continue;
            int bar = containingMeasureForStaff(
                    measures, mask.centerX() / width, mask.centerY() / height, staff, height);
            if (bar <= 0 || bar + 1 >= measures.size()) continue;
            var region = measures.get(bar);
            if (Math.abs(region.top() - measures.get(bar - 1).top()) * height > gap * .33f
                    || Math.abs(region.top() - measures.get(bar + 1).top()) * height > gap * .33f)
                continue;
            int[] reverse = attachedRawStem(gray, width, height, mask, gap, 2, 170);
            if (reverse == null || reverse[2] != 1 || reverse[0] < mask.minX() - 2
                    || reverse[0] > mask.minX() + gap * .18f
                    || reverse[1] - mask.centerY() < gap * 3.35f
                    || reverse[1] - mask.centerY() > gap * 3.95f
                    || !java.util.Arrays.equals(reverse,
                            attachedRawStem(source, width, height, mask, gap, 2, 170)))
                continue;
            var owners = new ArrayList<Component>(3);
            for (var head : heads) {
                if (head == mask || head.centerX() < reverse[0] - gap * 2.75f
                        || head.centerX() > reverse[0] + gap * 2.65f
                        || head.centerY() - mask.centerY() < gap * 1.65f
                        || head.centerY() - mask.centerY() > gap * 4.8f
                        || nearestHeadStaff(staffs, head.centerY()) != staff
                        || !filledBeamEndpointCore(source, width, height, head, gap)
                        || !filledBeamEndpointCore(gray, width, height, head, gap)) continue;
                owners.add(head);
                if (owners.size() > 3) break;
            }
            if (owners.size() != 3) continue;
            owners.sort(java.util.Comparator.comparingDouble(head -> head.centerX()));
            float inset = owners.get(0).centerX() - region.left() * width;
            var middle = owners.get(1);
            if (inset < gap * .80f || inset > gap * 1.65f
                    || reverse[0] - middle.centerX() < gap * .38f
                    || reverse[0] - middle.centerX() > gap * .64f
                    || Math.abs(reverse[1] - middle.maxY()) > gap * .19f) continue;
            var a = clippedOpeningTriplet(gray, width, height, gap, owners, 1.60f);
            var b = clippedOpeningTriplet(source, width, height, gap, owners, 1.60f);
            if (a == null || b == null
                    || !maskOnInteriorUpstemRail(labels, gray, width, height, mask, reverse[0], a, gap)
                    || !maskOnInteriorUpstemRail(labels, source, width, height, mask, reverse[0], b, gap)
                    || !enclosedRailCapMeasure(
                            gray, source, width, height, heads, staffs, measures, bar, staff)) continue;
            rejected.add(mask);
        }
        return rejected;
    }

    private static boolean maskOnInteriorUpstemRail(
            byte[] labels, byte[] gray, int width, int height, Component mask, int reverseX,
            PrintedBeamShafts.Shaft[] shafts, float gap) {
        float start = (shafts[1].left() + shafts[1].right()) * .5f;
        float end = (shafts[2].left() + shafts[2].right()) * .5f;
        if (Math.abs(start - reverseX) > 1 || mask.minX() < start || mask.maxX() + gap * .8f > end)
            return false;
        float slope = (shafts[2].endY() - shafts[1].endY()) / (end - start);
        if (slope < -.43f || slope > -.20f) return false;
        int[] members = completeHeadMembers(labels, width, height, mask);
        if (members == null) return false;
        int uncertain = 0;
        for (int pixel : members) {
            float offset = pixel / width - (shafts[1].endY() + slope * (pixel % width - start));
            int value = gray[pixel] & 255;
            if (offset < -gap * .10f || offset > gap * .79f || value >= 225) return false;
            if (value >= 185) uncertain++;
        }
        return uncertain <= Math.max(1, members.length / 100);
    }

    /** A closed downstem group can lend its final rail cap to a false full-size attack. */
    static List<Component> trailingSingleRailCapMasks(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            List<Component> heads, List<Staff> staffs, List<MeasureRegion> measures) {
        if (gray == null || source == null) return List.of();
        var rejected = new ArrayList<Component>();
        for (var mask : heads) {
            var staff = nearestHeadStaff(staffs, mask.centerY());
            if (staff == null || staff.count != 1) continue;
            float gap = staff.gap;
            int widthOfMask = mask.maxX() - mask.minX() + 1;
            int heightOfMask = mask.maxY() - mask.minY() + 1;
            if (gap < 10 || widthOfMask < gap * .93f || widthOfMask > gap * 1.13f
                    || heightOfMask < gap * .54f || heightOfMask > gap * .84f
                    || mask.area() < gap * gap * .4f || mask.area() > gap * gap * .60f
                    || filledBeamEndpointCore(source, width, height, mask, gap)) continue;
            int bar = containingMeasureForStaff(
                    measures, mask.centerX() / width, mask.centerY() / height, staff, height);
            if (bar < 1 || bar + 2 >= measures.size()
                    || measures.get(bar).top() >= measures.get(bar - 1).bottom()) continue;
            var region = measures.get(bar);
            boolean insideStaff = region.bottom() >= measures.get(bar + 1).top();
            if (!insideStaff && (heightOfMask > gap * .78f || mask.area() > gap * gap * .56f))
                continue;
            int[] reverse = attachedRawStem(gray, width, height, mask, gap, 2, 170);
            if (reverse == null || reverse[2] != -1
                    || reverse[0] < mask.maxX() - gap * .15f || reverse[0] > mask.maxX() + 1
                    || mask.centerY() - reverse[1] < gap * 3.5f
                    || mask.centerY() - reverse[1] > gap * 4.35f
                    || !java.util.Arrays.equals(reverse,
                        attachedRawStem(source, width, height, mask, gap, 2, 170))) continue;
            var owners = new ArrayList<Component>(3);
            for (var head : heads) {
                if (head == mask || head.centerX() < reverse[0] - gap * 5.2f
                        || head.centerX() > reverse[0] + gap * .74f
                        || mask.centerY() - head.centerY() < gap * 1.2f
                        || mask.centerY() - head.centerY() > gap * 4.2f
                        || nearestHeadStaff(staffs, head.centerY()) != staff
                        || !filledBeamEndpointCore(source, width, height, head, gap)) continue;
                owners.add(head);
                if (owners.size() > 3) break;
            }
            if (owners.size() != 3) continue;
            owners.sort(java.util.Comparator.comparingDouble(head -> head.centerX()));
            var last = owners.get(2);
            if (last.centerX() - reverse[0] < gap * .43f
                    || last.centerX() - reverse[0] > gap * .67f
                    || Math.abs(reverse[1] - last.centerY()) > gap * .31f) continue;
            float minimumSpacing = insideStaff ? 1.95f : 2.2f;
            var left = recoverClosingDownstemGroup(gray, width, height, gap, owners, minimumSpacing);
            var right = recoverClosingDownstemGroup(source, width, height, gap, owners, minimumSpacing);
            if (left == null || right == null || !closingCapOwnsMask(
                    labels, source, width, height, gap, mask, reverse[0], left, right)) continue;
            if (insideStaff && !enclosedRailCapMeasure(
                    gray, source, width, height, heads, staffs, measures, bar, staff)) continue;
            rejected.add(mask);
        }
        return rejected;
    }

    /** An inside-staff cap also needs independently printed measure rules on both sides. */
    private static boolean enclosedRailCapMeasure(
            byte[] gray, byte[] source, int width, int height, List<Component> heads, List<Staff> staffs,
            List<MeasureRegion> measures, int bar, Staff staff) {
        var region = measures.get(bar);
        float left = Float.POSITIVE_INFINITY;
        float right = Float.NEGATIVE_INFINITY;
        for (var note : heads) {
            if (nearestHeadStaff(staffs, note.centerY()) != staff
                    || note.centerX() < region.left() * width
                    || note.centerX() > region.right() * width) continue;
            left = Math.min(left, note.centerX());
            right = Math.max(right, note.centerX());
        }
        return right - left > staff.gap * 15
                && WrappedMeasureBoundaries.confirmsClosedTripletBar(gray, width, height, region, left, right)
                && WrappedMeasureBoundaries.confirmsClosedTripletBar(
                        source, width, height, region, left, right);
    }

    private static PrintedBeamShafts.Shaft[] recoverClosingDownstemGroup(
            byte[] gray, int width, int height, float gap, List<Component> heads, float minimumSpacing) {
        var shafts = new PrintedBeamShafts.Shaft[3];
        var budget = new PrintedBeamShafts.Budget(300_000);
        for (int i = 0; i < 3; i++) {
            var head = heads.get(i);
            if (i > 0) {
                var previous = heads.get(i - 1);
                float dx = head.centerX() - previous.centerX(), dy = previous.centerY() - head.centerY();
                if (dx < gap * minimumSpacing || dx > gap * 3.2f
                        || dy < gap * .8f || dy > gap * 1.75f) return null;
            }
            var evidence = PrintedBeamShafts.at(gray, width, height, head.centerX(), head.centerY(), gap, budget);
            if (evidence.size() != 1 || evidence.get(0).direction() != 1) return null;
            shafts[i] = evidence.get(0);
            if (i > 0 && !WrappedEighthTriplets.matchesRailBridge(
                    gray, width, height, shafts[i - 1], shafts[i], gap, true)) return null;
        }
        return shafts;
    }

    private static boolean closingCapOwnsMask(
            byte[] labels, byte[] source, int width, int height, float gap, Component mask,
            int reverseX, PrintedBeamShafts.Shaft[] decoder, PrintedBeamShafts.Shaft[] original) {
        int cap = (decoder[2].left() + decoder[2].right()) / 2;
        int second = (decoder[1].left() + decoder[1].right()) / 2;
        if (cap <= second || Math.abs(cap - reverseX) > 2
                || Math.abs(decoder[2].endY() - original[2].endY()) > 2
                || Math.abs(decoder[1].endY() - original[1].endY()) > 2) return false;
        float slope = (decoder[2].endY() - decoder[1].endY()) / (float) (cap - second);
        if (Math.abs(slope) > .55f) return false;
        int[] pixels = completeHeadMembers(labels, width, height, mask);
        if (pixels == null) return false;
        for (int pixel : pixels) {
            float fromCap = decoder[2].endY() + slope * (pixel % width - cap) - pixel / width;
            if (fromCap < -gap * .17f || fromCap > gap * .8f || (source[pixel] & 255) >= 185) return false;
        }
        return true;
    }

    private static PrintedBeamShafts.Shaft[] clippedOpeningTriplet(
            byte[] gray, int width, int height, float gap, List<Component> heads) {
        return clippedOpeningTriplet(gray, width, height, gap, heads, 1.2f);
    }

    private static PrintedBeamShafts.Shaft[] clippedOpeningTriplet(
            byte[] gray, int width, int height, float gap, List<Component> heads, float maximumRise) {
        var x = new float[3];
        var y = new float[3];
        var shafts = new PrintedBeamShafts.Shaft[3];
        var budget = new PrintedBeamShafts.Budget(300_000);
        for (int i = 0; i < 3; i++) {
            x[i] = heads.get(i).centerX();
            y[i] = heads.get(i).centerY();
            if (i > 0 && (x[i] - x[i - 1] < gap * 1.75f || x[i] - x[i - 1] > gap * 2.9f
                    || y[i - 1] - y[i] < gap * .85f || y[i - 1] - y[i] > gap * maximumRise))
                return null;
            var candidates = PrintedBeamShafts.at(gray, width, height, x[i], y[i], gap, budget);
            if (candidates.size() > 1 || !candidates.isEmpty() && candidates.get(0).direction() != -1)
                return null;
            if (!candidates.isEmpty()) shafts[i] = candidates.get(0);
        }
        var proof = WrappedShaftContinuation.recoverGroup(gray, width, height, gap, x, y, -1, shafts);
        return proof != null && proof.revised() == 1 ? proof.shafts() : null;
    }

    private static boolean maskInsideOpeningRail(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            Component mask, PrintedBeamShafts.Shaft[] shafts, float gap) {
        float start = (shafts[0].left() + shafts[0].right()) * .5f;
        float end = (shafts[2].left() + shafts[2].right()) * .5f;
        if (end <= start) return false;
        float slope = (shafts[2].endY() - shafts[0].endY()) / (end - start);
        if (slope < -.43f || slope > -.24f) return false;
        int[] members = completeHeadMembers(labels, width, height, mask);
        if (members == null) return false;
        for (int pixel : members) {
            float offset = pixel / width - (shafts[0].endY() + slope * (pixel % width - start));
            if (offset < -gap * .11f || offset > gap * .73f
                    || (source[pixel] & 255) >= 185 || (gray[pixel] & 255) >= 185)
                return false;
        }
        return true;
    }

    /** An upstroke at a system-end opening can lend its upper rail cap to a false mask. */
    static List<Component> leadingSingleRailCapMasks(
            byte[] labels,
            byte[] gray,
            byte[] source,
            int width,
            int height,
            List<Component> heads,
            List<Staff> staffs,
            List<MeasureRegion> measures) {
        if (gray == null || source == null) return List.of();
        var rejected = new ArrayList<Component>();
        for (var mask : heads) {
            var staff = nearestHeadStaff(staffs, mask.centerY());
            if (staff == null || staff.count != 1) continue;
            float gap = staff.gap;
            int across = mask.maxX() - mask.minX() + 1, depth = mask.maxY() - mask.minY() + 1;
            if (gap < 10
                    || across < gap * .68f
                    || across > gap * .96f
                    || depth < gap * .54f
                    || depth > gap * .82f
                    || mask.area() < gap * gap * .36f
                    || mask.area() > gap * gap * .55f
                    || filledBeamEndpointCore(source, width, height, mask, gap)) continue;
            int bar =
                    containingMeasureForStaff(
                            measures, mask.centerX() / width, mask.centerY() / height, staff, height);
            if (bar < 1
                    || bar + 2 >= measures.size()
                    || measures.get(bar).bottom() >= measures.get(bar + 1).top()
                    || measures.get(bar).top() >= measures.get(bar - 1).bottom()) continue;
            int[] reverse = attachedRawStem(gray, width, height, mask, gap, 2, 170);
            if (reverse == null
                    || reverse[2] != 1
                    || reverse[0] < mask.minX()
                    || reverse[0] > mask.minX() + gap * .20f
                    || reverse[1] - mask.centerY() < gap * 3.45f
                    || reverse[1] - mask.centerY() > gap * 4.2f
                    || !java.util.Arrays.equals(
                            reverse, attachedRawStem(source, width, height, mask, gap, 2, 170)))
                continue;
            var owners = new ArrayList<Component>(3);
            for (var head : heads) {
                if (head == mask
                        || head.centerX() < reverse[0] - gap
                        || head.centerX() > reverse[0] + gap * 5.6f
                        || head.centerY() < mask.centerY() + gap * 1.25f
                        || head.centerY() > mask.centerY() + gap * 4.5f
                        || nearestHeadStaff(staffs, head.centerY()) != staff
                        || !filledBeamEndpointCore(source, width, height, head, gap)) continue;
                owners.add(head);
                if (owners.size() > 3) break;
            }
            if (owners.size() != 3) continue;
            owners.sort(java.util.Comparator.comparingDouble(head -> head.centerX()));
            var first = owners.get(0);
            if (reverse[0] - first.centerX() < gap * .46f
                    || reverse[0] - first.centerX() > gap * .72f
                    || Math.abs(reverse[1] - first.centerY()) > gap * .25f
                    || first.centerX() - measures.get(bar).left() * width < gap * .7f
                    || first.centerX() - measures.get(bar).left() * width > gap * 1.4f) continue;
            float[] x = new float[3], y = new float[3];
            var shafts = new PrintedBeamShafts.Shaft[3];
            var budget = new PrintedBeamShafts.Budget(300_000);
            boolean spaced = true;
            for (int j = 0; j < 3; j++) {
                var owner = owners.get(j);
                x[j] = owner.centerX();
                y[j] = owner.centerY();
                if (j > 0
                        && (x[j] - x[j - 1] < gap * 2.2f
                                || x[j] - x[j - 1] > gap * 3.2f
                                || y[j - 1] - y[j] < gap * .8f
                                || y[j - 1] - y[j] > gap * 1.75f)) {
                    spaced = false;
                    break;
                }
                var evidence = PrintedBeamShafts.at(gray, width, height, x[j], y[j], gap, budget);
                if (evidence.size() == 1 && evidence.get(0).direction() == -1)
                    shafts[j] = evidence.get(0);
            }
            if (!spaced || shafts[0] != null || shafts[1] == null || shafts[2] == null) continue;
            var group =
                    WrappedShaftContinuation.recoverGroup(
                            gray, width, height, gap, x, y, -1, shafts);
            var raw =
                    WrappedShaftContinuation.recoverGroup(
                            source, width, height, gap, x, y, -1, shafts);
            if (group == null || raw == null || group.revised() != 0 || raw.revised() != 0)
                continue;
            var start = group.shafts()[0];
            int capX = (start.left() + start.right()) / 2;
            int nextX = (shafts[1].left() + shafts[1].right()) / 2;
            if (Math.abs(capX - reverse[0]) > 1 || nextX <= capX) continue;
            float slope = (shafts[1].endY() - start.endY()) / (float) (nextX - capX);
            int[] pixels = completeHeadMembers(labels, width, height, mask);
            if (pixels == null) continue;
            boolean inside = true;
            for (int pixel : pixels) {
                float position = pixel / width - start.endY() - slope * (pixel % width - capX);
                if (position < 0 || position > gap * .84f || (source[pixel] & 255) >= 185) {
                    inside = false;
                    break;
                }
            }
            if (inside) rejected.add(mask);
        }
        return rejected;
    }

    /** Small beam masks may trace back up the very shaft that owns the beam. */
    /** Reject head-shaped model islands entirely contained by paired printed beam ink. */
    static List<Component> measuredPairedBeamHeadMasks(
            byte[] raw, byte[] normalized, int width, int height, List<Component> heads, List<Staff> staffs) {
        if (raw == null || normalized == null || raw.length != (long) width * height
                || normalized.length != raw.length || heads.size() > 2400) return List.of();
        var rejected = new ArrayList<Component>();
        var budget = new PrintedBeamShafts.Budget(6_000_000);
        for (var mask : heads) {
            var staff = nearestHeadStaff(staffs, mask.centerY());
            if (staff == null || staff.count != 1) continue;
            float gap = staff.gap;
            int w = mask.maxX() - mask.minX() + 1, h = mask.maxY() - mask.minY() + 1;
            if (gap < 12 || gap > 23 || h < gap * .48f || h > gap * .83f
                    || w < gap * .85f || w > gap * 2.6f
                    || mask.area() < w * h * .63f) continue;
            var a = measuredBeamMaskSupport(raw, width, height, mask, heads, gap, budget);
            var b = a == null ? null : measuredBeamMaskSupport(normalized, width, height, mask, heads, gap, budget);
            if (budget.refused()) return List.of();
            if (a != null && a.equals(b)) rejected.add(mask);
        }
        return rejected;
    }

    private record BeamMaskSupport(int left, int right, int firstBand, int secondBand) {}

    private static BeamMaskSupport measuredBeamMaskSupport(byte[] gray, int width, int height,
            Component mask, List<Component> heads, float gap, PrintedBeamShafts.Budget budget) {
        if (!PrintedBeamShafts.at(gray, width, height, mask.centerX(), mask.centerY(), gap, budget).isEmpty())
            return null;
        var endpoints = new java.util.TreeMap<Integer, List<Component>>();
        var tips = new HashMap<Integer, Integer>();
        for (var head : heads) {
            if (Math.abs(head.centerX() - mask.centerX()) > gap * 4
                    || mask.centerY() - head.centerY() < gap * 2.6f || mask.centerY() - head.centerY() > gap * 6.2f
                    || !printedPairedEndpointCore(gray, width, height, head, gap)) continue;
            var shafts = PrintedBeamShafts.at(gray, width, height, head.centerX(), head.centerY(), gap, budget);
            if (shafts.size() != 1) continue;
            var shaft = shafts.get(0);
            if (shaft.direction() != 1 || shaft.endY() - mask.centerY() < gap * .25f
                    || shaft.endY() - mask.centerY() > gap * 1.4f) continue;
            int x = (shaft.left() + shaft.right() + 1) / 2;
            var group = endpoints.computeIfAbsent(x, ignored -> new ArrayList<>());
            if (!group.contains(head)) group.add(head);
            for (var mate : heads) {
                if (Math.abs(mate.centerX() - head.centerX()) > gap * .22f
                        || Math.abs(mate.centerY() - head.centerY()) < gap * .82f
                        || Math.abs(mate.centerY() - head.centerY()) > gap * 1.3f
                        || mask.centerY() - mate.centerY() < gap * 2.6f
                        || group.contains(mate)
                        || !printedPairedEndpointCore(gray, width, height, mate, gap)
                        || !shaftThroughPair(gray, width, height, shaft, head, mate, gap)) continue;
                group.add(mate);
            }
            tips.merge(x, shaft.endY(), Math::max);
        }
        var left = endpoints.lowerEntry(Math.round(mask.centerX()));
        var right = endpoints.higherEntry(Math.round(mask.centerX()));
        if (left == null || right == null
                || !independentDyadHeads(left.getValue(), gap) || !independentDyadHeads(right.getValue(), gap))
            return null;
        int l = left.getKey(), r = right.getKey();
        if (r - l < gap * 2.7f || r - l > gap * 4.25f
                || mask.minX() <= l || mask.maxX() >= r) return null;
        float slope = (tips.get(r) - tips.get(l)) / (float) (r - l);
        float depth = tips.get(l) + slope * (mask.centerX() - l) - mask.centerY();
        if (Math.abs(slope) > .15f || depth < gap * .5f || depth > gap * .86f) return null;
        int margin = Math.round(gap * .29f);
        int radius = Math.round(gap * .12f);
        int first = -Math.round(gap * .24f);
        int second = Math.round(gap * ((mask.maxX() - mask.minX() + 1) > gap * 1.8f ? .24f : .48f));
        if (!levelBeamInk(gray, width, height, mask, l + margin, r - margin, slope, first, radius)
                || !levelBeamInk(gray, width, height, mask, l + margin, r - margin, slope, second, radius))
            return null;
        return new BeamMaskSupport(l, r, first, second);
    }

    static boolean printedPairedEndpointCore(
            byte[] gray, int width, int height, Component head, float gap) {
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        int cx = Math.round(head.centerX()), cy = Math.round(head.centerY());
        int radius = Math.max(2, Math.round(gap * .23f));
        if (w < gap * .98f || w > gap * 1.65f || h < gap * .66f || h > gap * 1.38f
                || cx - radius < 0 || cx + radius >= width
                || cy - radius < 0 || cy + radius >= height) return false;
        for (int y = cy - radius; y <= cy + radius; y++) {
            int ink = 0;
            for (int x = cx - radius; x <= cx + radius; x++)
                if ((gray[y * width + x] & 255) < 165) ink++;
            if (ink < radius * 2) return false;
        }
        return true;
    }

    private static boolean shaftThroughPair(byte[] gray, int width, int height,
            PrintedBeamShafts.Shaft shaft, Component first, Component second, float gap) {
        int top = Math.round(Math.min(first.centerY(), second.centerY()) + gap * .16f);
        int bottom = Math.round(Math.max(first.centerY(), second.centerY()) + gap * .28f);
        if (top < 0 || bottom >= height || bottom > shaft.endY()) return false;
        for (var column : shaft.columns()) {
            int x = column.x();
            if (x < 1 || x + 1 >= width
                    || Math.abs(x - first.minX()) > gap * .32f
                    || Math.abs(x - second.minX()) > gap * .32f) continue;
            boolean connected = true;
            for (int y = top; y <= bottom; y++) {
                int j = y * width + x;
                if ((gray[j] & 255) >= 155) {
                    connected = false;
                    break;
                }
            }
            if (connected) return true;
        }
        return false;
    }

    private static boolean independentDyadHeads(List<Component> heads, float gap) {
        for (var first : heads)
            for (var second : heads)
                if (Math.abs(first.centerX() - second.centerX()) <= gap * .24f
                        && Math.abs(first.centerY() - second.centerY()) >= gap * .82f
                        && Math.abs(first.centerY() - second.centerY()) <= gap * 1.3f) return true;
        return false;
    }

    private static boolean levelBeamInk(byte[] gray, int width, int height, Component mask,
            int left, int right, float slope, int shift, int radius) {
        if (left < 0 || right >= width || left >= right) return false;
        for (int x = left; x <= right; x++) {
            int y = Math.round(mask.centerY() + (x - mask.centerX()) * slope) + shift;
            if (y - radius < 0 || y + radius >= height) return false;
            for (int row = y - radius; row <= y + radius; row++)
                if ((gray[row * width + x] & 255) >= 155) return false;
        }
        return true;
    }

    static List<Component> filledBeamBandHeads(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        var rejected = new ArrayList<Component>();
        if (gray == null) return rejected;
        for (Component fragment : heads) {
            var staff = nearestHeadStaff(staffs, fragment.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (gap < 8 || fragment.area() > gap * gap * .7f
                    || fragment.maxY() - fragment.minY() + 1 > gap
                    || fragment.maxX() - fragment.minX() + 1 > gap * 1.65f) continue;
            int[] attached = attachedRawStem(gray, width, height, fragment, gap, 2, 170);
            for (int direction : new int[] {-1, 1}) {
                if (attached != null && attached[2] == direction) continue;
                int[] left = null, right = null;
                for (Component owner : heads) {
                    float dx = owner.centerX() - fragment.centerX();
                    float dy = (fragment.centerY() - owner.centerY()) * direction;
                    if (Math.abs(dx) > gap * 3.6f || dy < gap * 3.5f || dy > gap * 6
                            || owner.area() < 1.8f * fragment.area()
                            || owner.maxX() - owner.minX() + 1 < gap
                            || owner.maxY() - owner.minY() + 1 < gap) continue;
                    int[] shaft = attachedRawStem(gray, width, height, owner, gap, 2, 170);
                    if (shaft == null || shaft[2] != direction
                            || (shaft[1] - fragment.centerY()) * direction < gap * .2f
                            || (shaft[1] - fragment.centerY()) * direction > gap * 1.1f) continue;
                    if (shaft[0] < fragment.centerX() && (left == null || shaft[0] > left[0])) left = shaft;
                    if (shaft[0] > fragment.centerX() && (right == null || shaft[0] < right[0])) right = shaft;
                }
                if (left == null || right == null || right[0] - left[0] < gap * 2
                        || right[0] - left[0] > gap * 4.1f
                        || attached != null && Math.min(Math.abs(attached[0] - left[0]),
                                Math.abs(attached[0] - right[0])) > 2) continue;
                float slope = (right[1] - left[1]) / (float) (right[0] - left[0]);
                if (Math.abs(slope) > .28f) continue;
                int margin = Math.round(gap * .24f), radius = Math.round(gap * .4f);
                boolean filled = true;
                for (int x = left[0] + margin; x <= right[0] - margin; x++) {
                    int y = Math.round(fragment.centerY() + slope * (x - fragment.centerX()));
                    if (!beamCore(gray, width, height, x, y, radius)) {
                        filled = false;
                        break;
                    }
                }
                if (filled) {
                    rejected.add(fragment);
                    break;
                }
            }
        }
        return rejected;
    }

    static boolean terminalBarlineHead(
            byte[] gray, int width, int height, Component head, MeasureRegion last, List<Staff> staffs) {
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null || staff.count != 1) return false;
        float gap = staff.gap, right = last.right() * width;
        if (head.maxX() - head.minX() + 1 > gap * .55f
                || head.maxY() - head.minY() + 1 > gap
                || Math.abs(head.centerX() - right) > gap * .65f
                || head.centerY() < staff.top + gap * .5f
                || head.centerY() > staff.bottom - gap * .25f
                || staff.top < last.top() * height - gap
                || staff.bottom > last.bottom() * height + gap) return false;
        var rails = PrintedDirectionStaff.printedRules(
                gray, width, height, right - 3 * gap, staff.bottom, gap);
        if (rails == null) return false;
        var local = new PlayingTechniqueDetector.Staff(rails[0] - 4 * rails[1], rails[0], rails[1], 0, 1);
        int closing = PrintedCadenceDurations.boundaryColumn(gray, width, local, right, false, true);
        if (closing < 0 || head.minX() < closing || head.maxX() > closing + gap) return false;
        for (int x = head.minX(); x <= head.maxX(); x++)
            if (!OmrMeasurePostProcessor.verticalRuleAt(
                    gray, width, x, Math.round(local.top()), Math.round(local.bottom()), local.gap()))
                return false;
        return true;
    }

    /** A compact mask centered on a closing bar and the lower staff rule is a junction. */
    // A heavy closing rule can be labelled as a compact head outside the bar.
    // Check its full height in both planes before it can claim a flag or a rest.
    static boolean solidClosingRule(byte[] ink, int width, int height, int left, int right,
            float top, float bottom, float gap) {
        if (ink == null || ink.length != width * height || gap < 7
                || left < 1 || right >= width - 1 || top < 0 || bottom >= height
                || right - left + 1 < gap * .45f || right - left + 1 > gap * .90f) return false;
        int y0 = Math.round(top + gap * .35f), y1 = Math.round(bottom - gap * .35f);
        if (y1 - y0 < gap * 3) return false;
        for (int x = left + 1; x < right; x++) {
            int missing = 0;
            for (int y = y0; y <= y1; y++)
                if ((ink[y * width + x] & 255) >= 150 && ++missing > gap * .25f) return false;
        }
        return true;
    }

    // Under skew a mask can span both closing rules, and the average staff
    // ordinate may be displaced at the page edge. Probe the heavy core and
    // the separate thin rule about the local bar frame, not the mask bounds.
    static boolean closingPair(byte[] ink, int width, int height, float right, float middle, float gap) {
        int edge = Math.round(right);
        if (right < gap || right + gap >= width
                || !solidClosingRule(ink, width, height, edge, edge + Math.round(.5f * gap),
                        middle - 2 * gap, middle + 2 * gap, gap)) return false;
        int thin = 0, breaks = 0, outside = 0;
        for (int i = -16; i <= 16; i++) {
            int y = Math.round(middle + .1f * i * gap);
            if ((ink[y * width + Math.round(right - .30f * gap)] & 255) < 150) thin++;
            int core = ink[y * width + Math.round(right + .25f * gap)] & 255;
            if ((ink[y * width + edge - 1] & 255) >= core + 50) breaks++;
            if ((ink[y * width + Math.round(right + .86f * gap)] & 255) >= core + 65) outside++;
        }
        return thin >= 28 && breaks >= 9 && outside >= 30;
    }

    static boolean outsideClosingRule(byte[] gray, byte[] raw, int width, int height,
            Component head, MeasureRegion last, List<Staff> staffs) {
        float right = last.right() * width;
        if (head.maxX() < right - 1) return false;
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null || staff.count != 1) return false;
        float gap = staff.gap;
        if (head.centerX() >= right && head.centerX() <= right + gap * .6f && head.minX() > right - gap * .45f
                && head.maxX() <= right + gap && head.maxY() - head.minY() <= gap
                && head.centerY() >= last.top() * height + gap && head.centerY() <= last.bottom() * height - gap) {
            float middle = (last.top() + last.bottom()) * height * .5f;
            if (closingPair(gray, width, height, right, middle, gap)
                    && closingPair(raw, width, height, right, middle, gap)) return true;
        }
        if (head.minX() < right - 1) return false;
        return staff.top >= last.top() * height - gap && staff.bottom <= last.bottom() * height + gap
                && head.maxX() <= right + gap && head.centerY() >= staff.top && head.centerY() <= staff.bottom
                && head.maxY() - head.minY() <= gap
                && solidClosingRule(gray, width, height, head.minX(), head.maxX(), staff.top, staff.bottom, gap)
                && solidClosingRule(raw, width, height, head.minX(), head.maxX(), staff.top, staff.bottom, gap);
    }

    static boolean lowerStaffClosingJoint(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Staff> staffs, List<MeasureRegion> measures) {
        if (gray == null || raw == null) return false;
        var staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null || staff.count != 2 || staff.index != 1) return false;
        float[] local = staff.pitchTrack == null ? new float[] {staff.pitchBottom, staff.pitchGap}
                : staff.pitchTrack.at(head.centerX());
        float gap = local[1];
        boolean bottom = Math.abs(head.centerY()-local[0]) <= gap*.38f;
        if (gap < 10 || gap > 28 || !bottom && Math.abs(head.centerY() - (local[0] - 4 * gap)) > gap * .43f
                || head.maxX() - head.minX() + 1 > gap * (bottom ? .58f : .80f)
                || head.maxY() - head.minY() + 1 > gap * .57f
                || head.area() > gap * gap * (bottom ? .25f : .37f)) return false;
        int measure = containingMeasureForStaff(measures, head.centerX() / width,
                head.centerY() / height, staff, height);
        if (measure < 0) return false;
        float closing = measures.get(measure).right() * width;
        if (Math.abs(head.centerX() - closing) > gap * .48f) return false;
        if (bottom) return GrandStaffBarlineInk.bottomDoubleJoint(gray,raw,width,height,
                Math.round(head.centerX()),Math.round(head.centerY()),gap);
        return GrandStaffBarlineInk.closesLowerTopRule(gray, raw, width, height,
                head.minX(), head.maxX(), head.centerY(), closing, gap);
    }

    /** Ink at the foot of a down-stem dyad can borrow the same shaft in reverse. */
    static List<Component> ownedDyadRailMasks(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        if (gray == null || width <= 0 || height <= 0 || (long) width * height != gray.length)
            return List.of();
        var rejected = new ArrayList<Component>();
        var shafts = new IdentityHashMap<Component, int[]>();
        var ownerStaffs = new IdentityHashMap<Component, Staff>();
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null
                    || staff.count != 1
                    || staff.gap < 8
                    || head.area() < staff.gap * staff.gap * .9f
                    || !filledBeamEndpointCore(gray, width, height, head, staff.gap + .5f))
                continue;
            int[] shaft = attachedRawStem(gray, width, height, head, staff.gap);
            if (shaft == null
                    || shaft[2] != 1
                    || head.centerX() - shaft[0] < staff.gap * .39f
                    || shaft[1] - head.centerY() < staff.gap * 2f) continue;
            shafts.put(head, shaft);
            ownerStaffs.put(head, staff);
        }
        for (Component mask : heads) {
            Staff staff = nearestHeadStaff(staffs, mask.centerY());
            if (staff == null || staff.count != 1 || staff.gap < 8 || shafts.containsKey(mask))
                continue;
            float gap = staff.gap;
            int maskWidth = mask.maxX() - mask.minX() + 1;
            int maskHeight = mask.maxY() - mask.minY() + 1;
            if (maskWidth < gap * .65f
                    || maskWidth > gap * 1.85f
                    || maskHeight < gap * .42f
                    || maskHeight > gap * 1.60f
                    || mask.area() > gap * gap * 1.35f) continue;
            int[] apparent = attachedRawStem(gray, width, height, mask, gap);
            if (apparent != null && apparent[2] != -1) continue;
            int proofs = 0;
            for (var lowerEntry : shafts.entrySet()) {
                Component lower = lowerEntry.getKey();
                int[] shaft = lowerEntry.getValue();
                if (ownerStaffs.get(lower) != staff
                        || mask.centerY() - lower.centerY() < gap * 1.88f
                        || mask.centerY() - lower.centerY() > gap * 5.6f
                        || shaft[1] - mask.centerY() < gap * .17f
                        || shaft[1] - mask.centerY() > gap * 2.3f) continue;
                if (apparent != null) {
                    if (Math.abs(apparent[0] - shaft[0]) > gap * .25f
                            || apparent[0] - mask.centerX() < gap * .23f
                            || apparent[0] - mask.centerX() > gap * .83f
                            || Math.abs(mask.maxX() - apparent[0]) > gap * .27f
                            || !ownedLeftRailInk(gray, width, height, mask, apparent[0], gap))
                        continue;
                } else if (maskWidth < gap * 1.55f
                        || Math.abs(shaft[0] - mask.minX()) > gap * .2f
                        || !continuousDyadRailMask(gray, width, height, mask, gap)) continue;
                for (var upperEntry : shafts.entrySet()) {
                    Component upper = upperEntry.getKey();
                    int[] anchor = upperEntry.getValue();
                    if (ownerStaffs.get(upper) != staff
                            || lower.centerY() - upper.centerY() < gap * 1.15f
                            || lower.centerY() - upper.centerY() > gap * 3.2f
                            || Math.abs(lower.centerX() - upper.centerX()) > gap * .19f
                            || Math.abs(shaft[0] - anchor[0]) > gap * .19f
                            || Math.abs(shaft[1] - anchor[1]) > gap * .19f
                            || (apparent != null
                                    && (Math.abs(apparent[0] - anchor[0]) > gap * .25f
                                            || Math.abs(apparent[1] - upper.centerY()) > gap * .39f)))
                        continue;
                    proofs++;
                }
            }
            if (proofs == 1) rejected.add(mask);
        }
        return rejected;
    }

    private static boolean ownedLeftRailInk(
            byte[] gray, int width, int height, Component mask, int shaft, float gap) {
        int reach = Math.round(gap * 1.55f);
        int guard = Math.round(gap * .54f);
        int flank = Math.round(gap * .22f);
        if (shaft - reach < 0 || shaft + guard >= width || mask.minY() < 0 || mask.maxY() >= height)
            return false;
        int shallow = Math.round(gap * .67f), deep = Math.round(gap * 1.32f);
        int bandRows = 0, stableBand = 0;
        int boxRows = 0, stableBox = 0, previousEdge = -1;
        for (int y = mask.minY(); y <= mask.maxY(); y++) {
            int start = shaft;
            if ((gray[y * width + start] & 255) > 155) start--;
            int edge = start;
            while (edge > shaft - reach && (gray[y * width + edge] & 255) <= 155) edge--;
            int ink = start - edge;
            bandRows = ink >= deep ? bandRows + 1 : 0;
            stableBand = Math.max(stableBand, bandRows);
            boolean plainFlank = true;
            for (int x = shaft + flank; x <= shaft + guard; x++) {
                if ((gray[y * width + x] & 255) <= 155) plainFlank = false;
            }
            if (ink >= shallow && ink < deep && plainFlank) {
                boxRows =
                        previousEdge >= 0 && Math.abs(previousEdge - edge) <= gap * .13f
                                ? boxRows + 1
                                : 1;
                stableBox = Math.max(stableBox, boxRows);
                previousEdge = edge;
            } else {
                previousEdge = -1;
                boxRows = 0;
            }
        }
        return stableBox >= Math.max(3, Math.round(gap * .22f))
                || stableBand >= Math.max(4, Math.round(gap * .35f));
    }

    /** An interior mask needs a wide rail and independent continuation outside the mask. */
    private static boolean continuousDyadRailMask(
            byte[] gray, int width, int height, Component mask, float gap) {
        int flank = Math.round(gap * .7f);
        int left = mask.minX() - flank, right = mask.maxX() + flank;
        int yMargin = Math.round((right - left) * .19f);
        if (left < 0 || right >= width || mask.minY() < yMargin || mask.maxY() + yMargin >= height)
            return false;
        int thick = Math.max(1, Math.round(gap * .065f));
        for (int y = mask.minY() + thick; y <= mask.maxY() - thick; y++) {
            for (int incline = -4; incline <= 4; incline++) {
                if (Math.abs(incline) < 2) continue;
                int ink = 0, core = 0, before = 0, after = 0;
                for (int x = left; x <= right; x++) {
                    int center = Math.round(y + incline * .04f * (x - mask.centerX()));
                    if ((gray[center * width + x] & 255) > 150) continue;
                    ink++;
                    if (beamCore(gray, width, height, x, center, thick)) core++;
                    if (x < mask.minX()) before++;
                    if (x > mask.maxX()) after++;
                }
                if (ink >= (right - left + 1) * .90f
                        && core >= (right - left + 1) * .70f
                        && before >= flank * .75f
                        && after >= flank * .75f) return true;
            }
        }
        return false;
    }

    /** A shallow interior island between two independently owned downstem octave columns. */
    static boolean pairedOctaveRailMask(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component mask,
            List<Component> heads,
            Staff staff) {
        float gap = staff.gap;
        if (staff.count != 1
                || gap < 10
                || gap > 28
                || mask.area() < gap * gap * .45f
                || mask.area() > gap * gap * .65f
                || mask.maxX() - mask.minX() + 1 < gap * 1.05f
                || mask.maxX() - mask.minX() + 1 > gap * 1.32f
                || mask.maxY() - mask.minY() + 1 > gap * .74f
                || attachedRawStem(gray, width, height, mask, gap, 2, 170) != null
                || !continuousDyadRailMask(gray, width, height, mask, gap)) return false;
        Component left = null, right = null;
        for (Component head : heads) {
            float dx = head.centerX() - mask.centerX(), dy = mask.centerY() - head.centerY();
            if (dy < gap * 2.5f
                    || dy > gap * 3.35f
                    || Math.abs(dx) < gap * .85f
                    || Math.abs(dx) > gap * 2.05f
                    || !filledBeamEndpointCore(gray, width, height, head, gap)) continue;
            if (dx < 0) {
                if (left != null) return false;
                left = head;
            } else {
                if (right != null) return false;
                right = head;
            }
        }
        if (left == null
                || right == null
                || Math.abs(left.centerY() - right.centerY()) > gap * .32f
                || !hasOctaveHead(gray, width, height, heads, left, gap)
                || !hasOctaveHead(gray, width, height, heads, right, gap)) return false;

        var budget = new PrintedBeamShafts.Budget(180_000);
        var earlier =
                PrintedBeamShafts.at(gray, width, height, left.centerX(), left.centerY(), gap, budget);
        var later =
                PrintedBeamShafts.at(
                        gray, width, height, right.centerX(), right.centerY(), gap, budget);
        if (earlier.size() != 1 || later.size() != 1) return false;
        var a = earlier.get(0);
        var b = later.get(0);
        int span = b.left() - a.right();
        if (a.direction() != 1
                || b.direction() != 1
                || span < gap * 2.3f
                || span > gap * 3.3f
                || mask.minX() - a.right() < gap * .48f
                || b.left() - mask.maxX() < gap * .48f
                || Math.abs(a.endY() - b.endY()) > span * .18f
                || !WrappedEighthTriplets.matchesBeamRails(gray, width, height, a, b, gap, 2))
            return false;

        var members = completeHeadMembers(labels, width, height, mask);
        if (members == null) return false;
        for (int pixel : members) {
            int x = pixel % width;
            int y = pixel / width;
            float tip = a.endY() + (b.endY() - a.endY()) * (x - a.right()) / (float) span;
            if ((gray[pixel] & 255) >= 155 || y < tip - gap * 1.02f || y > tip + gap * .14f)
                return false;
        }
        return true;
    }

    static boolean hasOctaveHead(
            byte[] gray, int width, int height, List<Component> heads, Component lower, float gap) {
        return heads.stream()
                        .filter(
                                upper ->
                                        Math.abs(upper.centerX() - lower.centerX()) <= gap * .12f
                                                && Math.abs(
                                                                lower.centerY()
                                                                        - upper.centerY()
                                                                        - gap * 3.5f)
                                                        <= gap * .2f
                                                && filledBeamEndpointCore(
                                                        gray, width, height, upper, gap))
                        .count()
                == 1;
    }

    /** Small beam-cap mask fragments can sit just left of the head that carries their stem. */
    static List<Component> risingPairBeamCapMasks(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            List<Component> heads, List<Staff> staffs, java.util.Set<Component> owners) {
        if (gray == null || raw == null || raw.length != gray.length) return List.of();
        var result = new ArrayList<Component>();
        for (var fragment : heads) {
            Staff staff = nearestHeadStaff(staffs, fragment.centerY());
            if (staff == null || staff.count < 2) continue;
            float gap = staff.gap;
            if (gap < 10 || gap > 25 || fragment.area() > gap * gap * .36f
                    || fragment.maxX() - fragment.minX() + 1 > gap * .78f
                    || fragment.maxY() - fragment.minY() + 1 > gap * .72f
                    || filledBeamEndpointCore(raw, width, height, fragment, gap)
                    || filledBeamEndpointCore(gray, width, height, fragment, gap)
                    || attachedRawStem(gray, width, height, fragment, gap) != null
                    || attachedRawStem(raw, width, height, fragment, gap) != null) continue;
            Component first = null, second = null;
            for (var note : heads) {
                float x = (note.centerX() - fragment.centerX()) / gap;
                float y = (fragment.centerY() - note.centerY()) / gap;
                boolean left = x >= -.3f && x <= .65f && y >= 2.15f && y <= 3.35f;
                boolean right = x >= 1.2f && x <= 2.5f && y >= 3.1f && y <= 4.8f;
                if ((!left && !right) || note.area() < gap * gap * .65f
                        || nearestHeadStaff(staffs, note.centerY()) != staff
                        || !filledBeamEndpointCore(raw, width, height, note, gap)
                        || !filledBeamEndpointCore(gray, width, height, note, gap)) continue;
                if (left && first == null) first = note;
                else if (right && second == null) second = note;
                else {
                    first = null;
                    break;
                }
            }
            if (first == null || second == null) continue;
            var start = attachedRawStem(gray, width, height, first, gap);
            var end = attachedRawStem(gray, width, height, second, gap);
            if (start == null || end == null || start[2] != 1 || end[2] != 1
                    || start[0] >= fragment.minX() || fragment.minX() - start[0] > gap * .5f
                    || fragment.maxX() >= end[0]
                    || end[0] - start[0] < gap * 1.45f || end[0] - start[0] > gap * 2.45f
                    || !rawPairCapShaft(raw, width, height, first, start, gap)
                    || !rawPairCapShaft(raw, width, height, second, end, gap)) continue;
            float slope = (end[1] - start[1]) / (float) (end[0] - start[0]);
            if (slope > -.35f || slope < -.72f) continue;
            int[] members = completeHeadMembers(labels, width, height, fragment);
            if (members != null
                    && risingPairCapOwns(raw, width, height, members, start, end, slope, gap)
                    && risingPairCapOwns(gray, width, height, members, start, end, slope, gap)) {
                result.add(fragment);
                owners.add(first);
                owners.add(second);
            }
        }
        return result;
    }

    static boolean rawPairCapShaft(
            byte[] raw, int width, int height, Component head, int[] shaft, float gap) {
        int first = Math.round(head.centerY() + gap * .4f);
        int end = shaft[1] - Math.round(gap * .55f);
        int x = shaft[0], ink = 0;
        if (x < 1 || x + 1 >= width || first < 0 || end >= height || end - first < gap * 1.5f)
            return false;
        for (int y = first; y <= end; y++) {
            int at = y * width + x;
            if (Math.min(raw[at - 1] & 255, Math.min(raw[at] & 255, raw[at + 1] & 255)) <= 195)
                ink++;
        }
        return ink >= (end - first + 1) * .9f;
    }

    private static boolean risingPairCapOwns(
            byte[] gray, int width, int height, int[] members, int[] start, int[] end,
            float slope, float gap) {
        int radius = Math.max(2, Math.round(gap * .12f));
        int allowance = Math.max(2, Math.round(gap * .13f));
        for (int x = start[0] + 4; x < end[0] - 2; x++) {
            int center = Math.round(start[1] + slope * (x - start[0]) - gap * .30f);
            boolean continuous = false;
            for (int dy = -allowance; dy <= allowance && !continuous; dy++)
                continuous = beamCore(gray, width, height, x, center + dy, radius);
            if (!continuous) return false;
        }
        for (int member : members) {
            int x = member % width, y = member / width;
            float depth = start[1] + slope * (x - start[0]) - y;
            if (depth < -gap * .26f || depth > gap * .57f || (gray[member] & 255) > 215)
                return false;
        }
        return true;
    }
}
