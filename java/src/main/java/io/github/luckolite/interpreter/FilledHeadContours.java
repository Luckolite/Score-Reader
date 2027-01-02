// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.CompactLedgerSteps.horizontalHeadSlice;
import static io.github.luckolite.interpreter.ComponentExtraction.componentSlice;
import static io.github.luckolite.interpreter.HollowHeadEvidence.hasOpenCenter;
import static io.github.luckolite.interpreter.LedgerLineEvidence.printedLedgerLine;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.List;

final class FilledHeadContours {
    private FilledHeadContours() {}

    /** Touching filled thirds can lose the mask valley. Require a shared, projecting shaft. */
    static boolean pairedFilledHeads(
            byte[] labels, byte[] gray, int width, int height, Component stack,
            Component top, Component bottom, float gap) {
        int w = stack.maxX() - stack.minX() + 1, h = stack.maxY() - stack.minY() + 1;
        float separation = bottom.centerY() - top.centerY();
        if (h < gap * 2f || h > gap * 2.6f || w < gap * 1.15f || w > gap * 1.72f
                || stack.area() < w * h * .68f || stack.area() > w * h * .90f
                || separation < gap * .83f || separation > gap * 1.25f
                || Math.abs(top.centerX() - bottom.centerX()) > gap * .22f
                || !filledThirdCore(labels, gray, width, top, gap)
                || !filledThirdCore(labels, gray, width, bottom, gap)) return false;
        // A thin antialiased tip can add one mask row at either end of a filled
        // pair. Discount it only for the height test, retaining both original lobes.
        if (h > 2.45f * gap) {
            int body = h;
            if (sparseHeadTip(labels, gray, width, stack, stack.minY())) body--;
            if (sparseHeadTip(labels, gray, width, stack, stack.maxY())) body--;
            if (body > 2.45f * gap) return false;
        }
        int[] stem = attachedRawStem(gray, width, height, stack, gap);
        return stem != null && (stem[2] < 0 ? stack.minY() - stem[1] : stem[1] - stack.maxY()) >= gap;
    }

    private static boolean sparseHeadTip(byte[] labels, byte[] gray, int width, Component stack, int y) {
        int size = stack.maxX() - stack.minX() + 1;
        int heads = 0, dark = 0;
        for (int x = stack.minX(); x <= stack.maxX(); x++) {
            int i = y * width + x;
            if (labels[i] == OmrMeasurePostProcessor.NOTEHEAD) heads++;
            if ((gray[i] & 255) <= 150) dark++;
        }
        return heads * 4 <= size && dark * 3 <= size;
    }

    static boolean filledThirdCore(byte[] labels, byte[] gray, int width, Component head, float gap) {
        int cx = Math.round(head.centerX()), cy = Math.round(head.centerY());
        int rx = Math.max(2, Math.round(gap * .25f)), ry = Math.max(2, Math.round(gap * .20f));
        if (cx - rx < head.minX() || cx + rx > head.maxX()
                || cy - ry < head.minY() || cy + ry > head.maxY()) return false;
        int ink = 0;
        for (int y = cy - ry; y <= cy + ry; y++)
            for (int x = cx - rx; x <= cx + rx; x++)
                if (labels[y * width + x] == OmrMeasurePostProcessor.NOTEHEAD
                        && (gray[y * width + x] & 255) < 165) ink++;
        return ink >= (2 * rx + 1) * (2 * ry + 1) * .85f;
    }

    static boolean printedFilledOval(byte[] gray, int width, Component head, float gap) {
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (w < gap * .8f || w > gap * 1.8f || h < gap * .55f || h > gap * 1.3f) return false;
        int[] rows = new int[h];
        int total = 0, peak = 0;
        for (int y = 0; y < h; y++)
            for (int x = head.minX(); x <= head.maxX(); x++)
                if ((gray[(head.minY() + y) * width + x] & 255) < 165) {
                    rows[y]++;
                    total++;
                    peak = Math.max(peak, rows[y]);
                }
        int edge = Math.max(0, Math.round(h * .12f));
        return total >= w * h * .48f
                && peak >= w * .75f
                && Math.min(rows[edge], rows[h - 1 - edge]) <= Math.round(peak * .86f);
    }

    /** Compact displaced hollow seconds can share one downstem at the division of their mask. */
    static List<Component> splitCompactBassHollowSecond(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component source,
            Staff staff, ExactComponentMembers.Collector collector) {
        if (staff == null || staff.index != 1 || staff.count != 2 || gray == raw || !RasterEvidence.sameRaster(gray, raw))
            return List.of();
        float gap = staff.pitchGap;
        int w = source.maxX() - source.minX() + 1, h = source.maxY() - source.minY() + 1;
        if (w < gap * 1.92f || w >= gap * 2.1f || h < gap * 1.38f || h > gap * 1.86f
                || Math.abs(source.centerY() - staff.top) > gap * .56f) return List.of();
        int seam = (source.minX() + source.maxX()) / 2;
        var left = horizontalHeadSlice(labels, width, source, source.minX(), seam);
        var right = horizontalHeadSlice(labels, width, source, seam + 1, source.maxX());
        if (left == null || right == null || Math.min(left.area(), right.area()) < gap * gap * .48f)
            return List.of();
        float offset = left.centerY() - right.centerY();
        if (offset < gap * .37f || offset > gap * .76f || right.centerX() - left.centerX() < gap * .75f)
            return List.of();
        for (var oval : List.of(left, right))
            if (!printedOpenOval(labels, gray, width, height, oval, gap)
                    || !printedOpenOval(labels, raw, width, height, oval, gap)
                    || !MergedHeadGroups.hasRawUnisonHollowCore(gray, width, height, oval)
                    || !MergedHeadGroups.hasRawUnisonHollowCore(raw, width, height, oval)) return List.of();
        var shaft = attachedRawStem(gray, width, height, source, gap);
        if (shaft == null || shaft[2] != 1 || Math.abs(shaft[0] - seam) > gap * .17f) return List.of();
        int start = source.maxY() + 1, stop = shaft[1] - Math.round(gap * .40f);
        int flank = Math.round(gap * .27f);
        if (shaft[0] - flank < 0 || shaft[0] + flank >= width || stop >= height
                || stop - start < gap * 1.65f || stop - start > gap * 3.2f
                || !BassDyadRecovery.bassShaftContrast(gray, raw, width, shaft[0], start, stop, flank, true, .70f, gap * .50f))
            return List.of();

        var lineage = collector.beginSplit(source, labels, width);
        if (lineage == null) return List.of();
        var ownedLeft = CompactLedgerSteps.horizontalHeadSlice(labels, width, source, source.minX(), seam, lineage);
        var ownedRight = CompactLedgerSteps.horizontalHeadSlice(labels, width, source, seam + 1, source.maxX(), lineage);
        var parts = List.of(ownedLeft, ownedRight);
        return lineage.commit(parts) ? parts : List.of();
    }

    static boolean printedOpenOval(
            byte[] labels, byte[] gray, int width, int height, Component head, float gap) {
        if (!hasOpenCenter(labels, gray, width, height, head, gap)) return false;
        int ink = 0, samples = 0;
        for (int y = Math.max(0, head.minY()); y <= Math.min(height - 1, head.maxY()); y++)
            for (int x = Math.max(0, head.minX()); x <= Math.min(width - 1, head.maxX()); x++) {
                samples++;
                if ((gray[y * width + x] & 255) < 165) ink++;
            }
        // A white semantic oval is not a printed note. Staff/stem ink alone is sparse.
        return samples > 0 && ink >= samples * .22f;
    }

    /** Dots beyond the right-hand held voice do not lengthen its beamed unison. */
    static boolean hasHollowUnisonToRight(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            List<Component> heads,
            float gap) {
        if (gray == null) return false;
        for (Component other : heads)
            if (other.centerX() - head.centerX() >= gap
                    && other.centerX() - head.centerX() <= gap * 2
                    && Math.abs(other.centerY() - head.centerY()) < gap * .3f
                    && LedgerSpaceOwnership.hasAttachedStem(labels, width, height, other, gap)
                    && hasOpenCenter(labels, gray, width, height, other, gap)) return true;
        return false;
    }

    /** A displaced half dyad may share the moving quarter's stem axis under a slur. */
    static boolean bareQuarterBesideHalfDyad(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component moving, float gap, List<Component> heads) {
        if (!RasterEvidence.sameRaster(gray, raw) || gray == raw || gap < 12 || gap > 29) return false;
        for (var held : heads) {
            float offset = held.centerX() - moving.centerX();
            if (offset < .82f * gap || offset > 1.38f * gap
                    || Math.abs(held.centerY() - moving.centerY()) > gap * .20f
                    || !ownsDisplacedBassHalfChord(labels, gray, raw, width, height,
                            List.of(moving, held), heads, gap)) continue;
            var up = attachedRawStem(gray, width, height, moving, gap);
            var original = attachedRawStem(raw, width, height, moving, gap);
            return BassLedgerEvidence.pairedUpstem(up, original, moving, gap)
                    && FloatingTremoloPairs.bareVoiceTip(gray, width, height, moving, gap, up)
                    && FloatingTremoloPairs.bareVoiceTip(raw, width, height, moving, gap, original)
                    && !CurvedFlagEvidence.hasCurvedFlag(labels, raw, width, height, moving, gap, original[0], original[1], true);
        }
        return false;
    }

    /** A bass top-rule unison can put a moving quarter beside the upper head of a held third. */
    static boolean ownsDisplacedBassHalfChord(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, List<Component> unison, List<Component> heads, float gap) {
        if (!RasterEvidence.sameRaster(gray, raw) || gray == raw || gap < 12 || gap > 29) return false;
        var moving = unison.get(0);
        var held = unison.get(1);
        float separation = held.centerX() - moving.centerX();
        if (separation < .82f * gap || separation > 1.38f * gap
                || !printedFilledOval(gray, width, moving, gap)
                || !printedFilledOval(raw, width, moving, gap)
                || !printedOpenOval(labels, gray, width, height, held, gap)
                || !printedOpenOval(labels, raw, width, height, held, gap)) return false;

        var preparedUp = attachedRawStem(gray, width, height, moving, gap);
        var originalUp = attachedRawStem(raw, width, height, moving, gap);
        var preparedDown = attachedRawStem(gray, width, height, held, gap);
        var originalDown = attachedRawStem(raw, width, height, held, gap);
        if (!opposedBassUnisonShafts(preparedUp, preparedDown, gap)
                || !opposedBassUnisonShafts(originalUp, originalDown, gap)
                || Math.abs(preparedUp[0] - originalUp[0]) > gap * .15f
                || Math.abs(preparedDown[0] - originalDown[0]) > gap * .15f) return false;

        for (var lower : heads) {
            float distance = lower.centerY() - held.centerY();
            if (distance < gap * .82f || distance > gap * 1.48f
                    || Math.abs(lower.centerX() - held.centerX()) > gap * .26f
                    || Math.abs(lower.minX() - preparedDown[0]) > gap * .26f
                    || !printedOpenOval(labels, gray, width, height, lower, gap)
                    || !printedOpenOval(labels, raw, width, height, lower, gap)) continue;
            float from = lower.centerY() + gap * .42f;
            float through = lower.centerY() + gap * 1.42f;
            if (through > Math.min(preparedDown[1], originalDown[1])) continue;
            if (ShadedLedgerRule.shaftBetween(gray, width, preparedDown[0], from, through, gap, .75f)
                    && ShadedLedgerRule.shaftBetween(raw, width, originalDown[0], from, through, gap, .75f))
                return true;
        }
        return false;
    }

    private static boolean opposedBassUnisonShafts(int[] up, int[] down, float gap) {
        return up != null && down != null && up[2] == -1 && down[2] == 1
                && up[0] < down[0] && down[0] - up[0] <= gap * .30f;
    }

    /** A complete stemless whole and a separate moving oval can share a semantic component. */
    static List<Component> stemlessWholeUnison(
            byte[] labels, byte[] gray, int width, int height, Component head, float gap) {
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (gray == null || w < gap * 1.8f || w > Math.round(gap * 3.1f)
                || h < gap * .65f || h > gap * 1.4f) return List.of();
        int middle = (head.minX() + head.maxX()) / 2;
        int radius = Math.round(gap * .35f);
        List<Component> selected = List.of();
        List<Integer> selectedOpening = null;
        int[] selectedStem = null;
        boolean selectedWholeLeft = false;
        int selectedDistance = Integer.MAX_VALUE;
        for (int seam = middle - radius; seam <= middle + radius; seam++) {
            Component left = horizontalHeadSlice(labels, width, head, head.minX(), seam);
            Component right = horizontalHeadSlice(labels, width, head, seam + 1, head.maxX());
            if (left == null || right == null
                    || Math.abs(left.centerY() - right.centerY()) > gap * .3f
                    || left.area() < gap * gap * .35f || right.area() < gap * gap * .3f) continue;
            boolean leftOpen = hasOpenCenter(labels, gray, width, height, left, gap);
            boolean rightOpen = hasOpenCenter(labels, gray, width, height, right, gap);
            if (leftOpen == rightOpen) continue;
            Component whole = leftOpen ? left : right, moving = leftOpen ? right : left;
            // Every seam needs the complete whole glyph; missing half shafts are insufficient.
            if (!MergedHeadGroups.hasRawUnisonHollowCore(gray, width, height, whole)
                    || !WholeHeadPocketEvidence.proved(gray, width, height,
                            whole.minX(), whole.minY(), whole.maxX(), whole.maxY(), gap)
                    || StemAttachmentEvidence.attachedRawStem(gray, width, height, whole, gap,
                            Math.max(1, Math.round(gap * .16f)), 205) != null
                    || !printedFilledOval(gray, width, moving, gap)
                    || !LedgerSpaceOwnership.hasAttachedStem(labels, width, height, moving, gap)) continue;
            int[] stem = StemAttachmentEvidence.attachedRawStem(gray, width, height, moving, gap,
                    Math.max(1, Math.round(gap * .16f)), 205);
            if (stem == null) continue;
            List<Integer> opening = MergedHeadGroups.wholeUnisonOpening(gray, width, whole, gap);
            if (opening.isEmpty()) continue;
            // Neighboring seams may trim the outer rim, but must describe the same actual
            // enclosed pixels and the same narrow shaft, never competing voice assignments.
            if (selectedOpening != null && (leftOpen != selectedWholeLeft
                    || !opening.equals(selectedOpening) || stem[2] != selectedStem[2]
                    || Math.abs(stem[0] - selectedStem[0]) > Math.max(1, Math.round(gap * .16f))
                    || Math.abs(stem[1] - selectedStem[1]) > Math.max(1, Math.round(gap * .16f))))
                return List.of();
            if (Math.abs(seam - middle) < selectedDistance) {
                selected = List.of(moving, whole);
                selectedDistance = Math.abs(seam - middle);
            }
            if (selectedOpening == null) {
                selectedOpening = opening;
                selectedStem = stem;
                selectedWholeLeft = leftOpen;
            }
        }
        return selected;
    }

    /** The own shaft and its two independent beam links corroborate compact vertical thirds. */
    // A filled waist can erase the separation between two consecutive spaces.
    // Require repeated, independently split stacks at the same pitch and spacing.
    private static List<Component> repeatedFilledThird(byte[] labels, int width, Component head,
            Staff staff, List<Component> heads, ExactComponentMembers.Collector collector) {
        float g = staff.gap;
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (g < 9 || g > 28 || w < g*1.03f || w > g*1.55f || h < g*1.75f || h > g*2.18f
                || head.area() < .76f*w*h || head.centerY() < staff.top + .6f*g || head.centerY() > staff.bottom - .6f*g)
            return List.of();
        int cut = (head.minY() + head.maxY()) / 2;
        var a = componentSlice(labels, width, head, head.minY(), cut);
        var b = componentSlice(labels, width, head, cut + 1, head.maxY());
        if (a == null || b == null || Math.abs(a.centerX()-b.centerX()) > .23f*g
                || Math.abs(b.centerY()-a.centerY()-g) > .23f*g) return List.of();
        var witnesses = new ArrayList<Float>();
        for (var peer : heads) {
            float delta = peer.centerX() - head.centerX();
            if (Math.abs(delta) < 2*g || Math.abs(delta) > 38*g || Math.abs(peer.centerY()-head.centerY()) > .35f*g
                    || Math.abs(peer.maxY()-peer.minY()+1-h) > .35f*g
                    || Math.abs(peer.maxX()-peer.minX()+1-w) > .3f*g) continue;
            var split = StackedHeadSplitting.splitRegularStack(labels, width, peer, staff);
            if (split.size() != 2 || Math.abs(split.get(1).centerY()-split.get(0).centerY()-g) > .24f*g
                    || Math.abs(split.get(0).centerY()-a.centerY()) > .36f*g
                    || Math.abs(split.get(1).centerY()-b.centerY()) > .36f*g) continue;
            for (float other : witnesses) {
                float near = Math.min(Math.abs(other), Math.abs(delta));
                float far = Math.max(Math.abs(other), Math.abs(delta));
                if (Math.abs(far - (delta * other < 0 ? near : 2*near)) > .8f*g) continue;
                if (collector == null) return List.of(a, b);
                var lineage = collector.beginSplit(head, labels, width);
                if (lineage == null) return List.of();
                var parts = List.of(componentSlice(labels, width, head, head.minY(), cut, lineage),
                        componentSlice(labels, width, head, cut + 1, head.maxY(), lineage));
                return lineage.commit(parts) ? parts : List.of();
            }
            witnesses.add(delta);
        }
        return List.of();
    }

    static List<Component> splitMergedBeamedThird(
            byte[] labels, byte[] gray, int width, int height, Component parent,
            List<Staff> staffs, List<Component> heads, ExactComponentMembers.Collector collector) {
        if (gray == null) return List.of();
        var staff = StaffHeadAssignment.nearestHeadStaff(staffs, parent.centerY());
        if (staff != null && staff.count == 2)
            return repeatedFilledThird(labels, width, parent, staff, heads, collector);
        if (staff == null || staff.count != 1) return List.of();
        float gap = staff.gap;
        float w = parent.maxX() - parent.minX() + 1;
        float h = parent.maxY() - parent.minY() + 1;
        if (gap < 9 || gap > 28 || w < gap * 1.13f || w > gap * 1.59f
                || h < gap * 1.83f || h > gap * 2.19f
                || parent.area() < w * h * .74f || parent.centerY() > staff.top - gap * .24f)
            return List.of();
        int split = (parent.minY() + parent.maxY()) / 2;
        var top = componentSlice(labels, width, parent, parent.minY(), split);
        var bottom = componentSlice(labels, width, parent, split + 1, parent.maxY());
        var axis = MergedHeadGroups.sharedFilledThirdShaft(gray, width, height, top, bottom, gap, true);
        if (axis == null) return List.of();

        var left = MergedHeadGroups.linkedFilledThirdPeer(labels, gray, width, height, parent, staff, heads, -1);
        var right = MergedHeadGroups.linkedFilledThirdPeer(labels, gray, width, height, parent, staff, heads, 1);
        boolean linkedOnLeft = left != null && LinkedFilledThirds.joined(gray, width, gap, left.axis(), axis);
        boolean linkedOnRight = right != null && LinkedFilledThirds.joined(gray, width, gap, axis, right.axis());
        if (!linkedOnLeft && !linkedOnRight) return List.of();
        if (!linkedOnLeft || !linkedOnRight) {
            int side = linkedOnLeft ? -1 : 1;
            var first = linkedOnLeft ? left : right;
            var second = MergedHeadGroups.linkedFilledThirdPeer(labels, gray, width, height, first.parent(), staff, heads, side);
            if (second == null || !LinkedFilledThirds.joined(gray, width, gap,
                    side < 0 ? second.axis() : first.axis(), side < 0 ? first.axis() : second.axis()))
                return List.of();
        }
        if (collector == null) return List.of(top, bottom);
        var lineage = collector.beginSplit(parent, labels, width);
        if (lineage == null) return List.of();
        var parts = List.of(
                componentSlice(labels, width, parent, parent.minY(), split, lineage),
                componentSlice(labels, width, parent, split + 1, parent.maxY(), lineage));
        return lineage.commit(parts) ? parts : List.of();
    }

    /** A printed ledger can fill the taper between two beamed heads a third apart. */
    static List<Component> splitLedgerBridgedBeamedThird(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component parent,
            List<Staff> staffs, List<Component> heads, ExactComponentMembers.Collector collector) {
        if (gray == null || raw == null || gray.length != raw.length) return List.of();
        var staff = StaffHeadAssignment.nearestHeadStaff(staffs, parent.centerY());
        if (staff != null && staff.count == 2)
            return packedLedgerThird(labels, gray, raw, width, height, parent, staff, heads, collector);
        if (staff == null || staff.count != 1) return List.of();
        float gap = staff.gap;
        if (gap < 12 || gap > 24 || !compactLedgerThird(parent, gap, 2.29f)
                || parent.centerY() < staff.top - 3.2f * gap || parent.centerY() > staff.top - .7f * gap)
            return List.of();
        int split = (parent.minY() + parent.maxY()) / 2;
        var top = componentSlice(labels, width, parent, parent.minY(), split);
        var bottom = componentSlice(labels, width, parent, split + 1, parent.maxY());
        if (top == null || bottom == null || !printedFilledOval(gray, width, top, gap)
                || !printedFilledOval(raw, width, top, gap)) return List.of();
        var frame = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, staff, parent);
        float lowerStep = (frame[0] - bottom.centerY()) * 2 / frame[1];
        float upperStep = (frame[0] - top.centerY()) * 2 / frame[1];
        int step = Math.round(lowerStep);
        boolean twoLedgers = step == 12;
        if (step < 9 || step > 13 || (step & 1) == 0 && !twoLedgers
                || Math.abs(lowerStep - step) > .24f || Math.abs(upperStep - step - 2) > .24f)
            return List.of();
        if (twoLedgers) {
            if (!printedFilledOval(gray, width, bottom, gap) || !printedFilledOval(raw, width, bottom, gap)
                    || !ownedHeadLedger(gray, raw, width, height, top, frame[1])
                    || !ownedHeadLedger(gray, raw, width, height, bottom, frame[1])) return List.of();
        } else {
            float between = frame[0] - (step + 1) * frame[1] * .5f;
            float normalized = printedLedgerLine(gray, width, height, parent, between, frame[1], false);
            float original = printedLedgerLine(raw, width, height, parent, between, frame[1], false);
            if (!Float.isFinite(normalized) || !Float.isFinite(original)
                    || Math.abs(normalized - original) > .12f * gap
                    || Math.abs(normalized - between) > .18f * gap) return List.of();
        }

        Component before = null, after = null;
        for (var peer : heads) {
            float dx = peer.centerX() - parent.centerX();
            if (Math.abs(dx) < gap * (twoLedgers ? 3.2f : 1.8f)
                    || Math.abs(dx) > gap * (twoLedgers ? 4.55f : 3.1f)
                    || Math.abs(peer.centerY() - parent.centerY()) > gap * 1.16f
                    || !compactLedgerThird(peer, gap, 2.4f)
                    || StaffHeadAssignment.nearestHeadStaff(staffs, peer.centerY()) != staff) continue;
            if (dx < 0) {
                if (before != null) return List.of();
                before = peer;
            } else {
                if (after != null) return List.of();
                after = peer;
            }
        }
        if (before == null || after == null) return List.of();
        for (var ink : List.of(gray, raw)) {
            boolean connected = twoLedgers
                    ? opensTwoLedgerBeam(labels, ink, width, height, before, top, bottom, after, gap)
                    : ownsThreeBeamedThirdColumns(labels, ink, width, height, before, top, bottom, after, gap);
            if (!connected) return List.of();
        }
        if (collector == null) return List.of(top, bottom);
        var lineage = collector.beginSplit(parent, labels, width);
        if (lineage == null) return List.of();
        var parts = List.of(
                componentSlice(labels, width, parent, parent.minY(), split, lineage),
                componentSlice(labels, width, parent, split + 1, parent.maxY(), lineage));
        return lineage.commit(parts) ? parts : List.of();
    }

    static boolean ownedHeadLedger(byte[] gray, byte[] raw, int width, int height,
            Component head, float gap) {
        float a = printedLedgerLine(gray, width, height, head, head.centerY(), gap, false);
        float b = printedLedgerLine(raw, width, height, head, head.centerY(), gap, false);
        return Float.isFinite(a) && Float.isFinite(b) && Math.abs(a - b) <= .12f * gap
                && Math.abs(a - head.centerY()) <= .16f * gap;
    }

    private static boolean opensTwoLedgerBeam(byte[] labels, byte[] ink, int width, int height,
            Component before, Component top, Component bottom, Component after, float gap) {
        var budget = new PrintedBeamShafts.Budget(60_000);
        var left = beamedThirdColumn(labels, ink, width, height, before, gap, budget);
        var center = beamedThirdShaft(ink, width, height, top, bottom, gap, budget);
        var right = beamedThirdColumn(labels, ink, width, height, after, gap, budget);
        return left != null && center != null && right != null
                && !WrappedEighthTriplets.matchesBeamRails(ink, width, height, left, center, gap, 2)
                && WrappedEighthTriplets.matchesBeamRails(ink, width, height, center, right, gap, 2);
    }

    static boolean compactLedgerThird(Component parent, float gap, float maxHeightGaps) {
        float w = parent.maxX() - parent.minX() + 1;
        float h = parent.maxY() - parent.minY() + 1;
        return w >= gap * 1.18f && w <= gap * 1.60f && h >= gap * 1.87f
                && h <= gap * maxHeightGaps && parent.area() >= w * h * .70f;
    }

    private static boolean ownsThreeBeamedThirdColumns(
            byte[] labels, byte[] plane, int width, int height, Component before, Component upper,
            Component lower, Component after, float gap) {
        var budget = new PrintedBeamShafts.Budget(60_000);
        var left = beamedThirdColumn(labels, plane, width, height, before, gap, budget);
        var right = beamedThirdColumn(labels, plane, width, height, after, gap, budget);
        var shaft = beamedThirdShaft(plane, width, height, upper, lower, gap, budget);
        return left != null && shaft != null && right != null
                && WrappedEighthTriplets.matchesBeamRails(plane, width, height, left, shaft, gap, 2)
                && WrappedEighthTriplets.matchesBeamRails(plane, width, height, shaft, right, gap, 2);
    }

    private static PrintedBeamShafts.Shaft beamedThirdColumn(
            byte[] labels, byte[] plane, int width, int height, Component parent, float gap,
            PrintedBeamShafts.Budget budget) {
        int cut = (parent.minY() + parent.maxY()) / 2;
        return beamedThirdShaft(plane, width, height,
                componentSlice(labels, width, parent, parent.minY(), cut),
                componentSlice(labels, width, parent, cut + 1, parent.maxY()), gap, budget);
    }

    static PrintedBeamShafts.Shaft beamedThirdShaft(
            byte[] plane, int width, int height, Component upper, Component lower, float gap,
            PrintedBeamShafts.Budget budget) {
        var axis = MergedHeadGroups.sharedFilledThirdShaft(plane, width, height, upper, lower, gap, false);
        if (axis == null) return null;
        var shaft = UpperLedgerEvidence.downShaft(plane, width, height, upper, gap, budget);
        return shaft != null && Math.abs(axis[0] - shaft.left()) <= 2
                && Math.abs(axis[1] - shaft.endY()) <= 2 ? shaft : null;
    }

    static int recoveredStemDirection(byte[] labels, byte[] gray, byte[] annotationGray,
            int width, int height, List<Staff> staffs, List<DetectedNote> joined,
            List<ScoreNoteEvent> tiedNotes, int i) {
        var printed = joined.get(i);
        int printedDirection;
        Staff frame = StaffHeadAssignment.staffForHead(labels, gray, width, height, staffs, printed.head());
        float localGap = printed.staffGap(), slope = 0;
        if (frame != null && frame.pitchTrack != null) {
            float[] local = frame.pitchTrack.at(printed.head().centerX());
            localGap = local[1];
            slope =
                    (frame.pitchTrack.at(printed.head().centerX() + localGap)[0] - local[0])
                            / localGap;
        }
        if ((tiedNotes.get(i).articulations() & 32768) != 0) localGap *= .65f;
        printedDirection =
                PrintedStemMetadata.detect(
                        gray,
                        width,
                        height,
                        printed.head().minX(),
                        printed.head().maxX(),
                        printed.head().minY(),
                        printed.head().maxY(),
                        printed.head().centerX(),
                        printed.head().centerY(),
                        localGap,
                        slope);
        if (printedDirection == 0 && annotationGray != null && annotationGray != gray
                    && i + 1 < tiedNotes.size() && tiedNotes.get(i).staffCount() == 1
                    && tiedNotes.get(i).beamCount() == 1 && tiedNotes.get(i + 1).beamCount() == 1
                    && tiedNotes.get(i).measureIndex() == tiedNotes.get(i + 1).measureIndex()
                    && !tiedNotes.get(i).crossStaffBeam() && !tiedNotes.get(i + 1).crossStaffBeam()
                    && interruptedDownBeam(gray, annotationGray, width, height, printed.head(),
                            joined.get(i + 1).head(), printed.staffGap())) printedDirection = -1;
        return printedDirection;
    }

    // A small dropout just below a head may interrupt the stem detector.
    // Require a second downstem and a full-width rail connecting both shafts.
    private static boolean interruptedDownBeam(byte[] gray, byte[] raw, int w, int h,
            Component a, Component b, float gap) {
        float span = b.centerX() - a.centerX();
        if (gap < 10 || span < gap * 1.6f || span > gap * 4
                || Math.abs(a.centerY() - b.centerY()) > gap * .55f
                || PrintedStemDirection.detect(gray, w, h, b.centerX(), b.centerY(), gap) != -1) return false;
        int[] right = attachedRawStem(gray, w, h, b, gap);
        if (right == null || right[2] != 1 || right[1] - b.centerY() > gap * 3.5f) return false;
        int[] left = StemAttachmentEvidence.attachedRawStem(gray, w, h, a, gap, Math.round(gap * .2f), 170, 5, null, 2f);
        if (left == null || left[2] != 1 || left[1] < right[1] - gap * .1f
                || left[1] > right[1] + gap * .8f) return false;
        return downBeamInk(gray, w, h, left[0], right[0], Math.round(a.centerY()), right[1], gap)
                && downBeamInk(raw, w, h, left[0], right[0], Math.round(a.centerY()), right[1], gap);
    }

    static boolean downBeamInk(byte[] ink, int w, int h, int left, int right, int y, int tip, float gap) {
        int high = tip - Math.round(.42f * gap), low = tip - 1;
        if (left < 1 || right + 1 >= w || y < 0 || tip >= h || high - y < gap * 1.7f
                || right - left < gap * 1.4f) return false;
        int threshold = BeamInkThreshold.at(ink, w, h, left, y, tip, gap);
        for (int row = high; row <= low; row++)
            if (RasterEvidence.grayInk(ink, w, left, right, row, row, threshold) < (right - left + 1) * .93f) return false;
        int missing = 0, narrow = 0, flank = Math.round(gap * .34f);
        if (left < flank || left + flank >= w) return false;
        for (int row = y; row < high; row++) {
            if (RasterEvidence.grayInk(ink, w, left - 1, left + 1, row, row, threshold) == 0) missing++;
            else if ((ink[row * w + left - flank] & 255) >= threshold
                    && (ink[row * w + left + flank] & 255) >= threshold) narrow++;
        }
        return missing <= gap * .22f && narrow >= gap * .6f;
    }

    static ScoreNoteEvent resolveWrittenStem(ScoreNoteEvent event, int printed, TailChordAttack sharedBeams) {
        if (sharedBeams != null) return event.withBeamAndStem(sharedBeams.beams(), -1, sharedBeams.beams() == 0 ? 1 : 0);
        // Full-size shaft detection may abstain on an already proved miniature upstem.
        if (printed == 0 && event.stemDirection() == 1 && event.beamCount() == 1
                && (event.articulations() & NoteOrnament.GRACE_SLASH) != 0
                && (event.articulations() & NoteOrnament.GRACE) != 0) return event;
        return event.withStemDirection(event.kind() == ScoreNoteEvent.Kind.UNPITCHED
                ? event.stemDirection()
                : event.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_WHOLE ? 0 : printed);
    }

    static ScoreNoteEvent withSharedTailAttack(
            ScoreNoteEvent event, TailChordAttack chord, MeasureRegion measure, int width) {
        if (chord == null) return event;
        float position = (chord.x() / width - measure.left()) / (measure.right() - measure.left());
        return event.withPositionInMeasure(ScoreGeometry.clamp(position)).withBeamAndStem(chord.beams(), -1, chord.beams() == 0 ? 1 : 0);
    }

    private static List<Component> packedLedgerThird(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component parent, Staff staff, List<Component> heads,
            ExactComponentMembers.Collector collector) {
        float gap=staff.gap;
        int size=parent.maxY()-parent.minY()+1;
        int breadth=parent.maxX()-parent.minX()+1;
        int x=Math.round(parent.centerX()), split=(parent.minY()+parent.maxY())/2;
        if (gap<9 || gap>28 || size<1.58f*gap || size>2.24f*gap || breadth<.9f*gap || breadth>1.55f*gap
                || parent.centerY()>staff.top-1.55f*gap || parent.centerY()<staff.top-5*gap) return List.of();
        int above = Math.round(split-.5f*gap), below = Math.round(split+.5f*gap);
        for (var image : List.of(gray,raw))
            if (!PackedHeadRecovery.packedSpace(image,width,height,x,above,gap) || !PackedHeadRecovery.packedSpace(image,width,height,x,below,gap))
                return List.of();
        boolean chord=false;
        for (var peer : heads)
            if (Math.abs(peer.centerX()-parent.centerX()) < .4f*gap
                    && parent.centerY()-peer.centerY()>2.1f*gap && parent.centerY()-peer.centerY()<4.4f*gap)
                chord=true;
        if (!chord) return List.of();
        var top=componentSlice(labels,width,parent,parent.minY(),split);
        var bottom=componentSlice(labels,width,parent,split+1,parent.maxY());
        if (top==null || bottom==null || top.area()<.46f*gap*gap || bottom.area()<.46f*gap*gap)
            return List.of();
        if (collector==null) return List.of(top,bottom);
        var lineage=collector.beginSplit(parent,labels,width);
        if (lineage==null) return List.of();
        var parts=List.of(componentSlice(labels,width,parent,parent.minY(),split,lineage),
                componentSlice(labels,width,parent,split+1,parent.maxY(),lineage));
        return lineage.commit(parts) ? parts : List.of();
    }
}
