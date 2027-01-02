// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.BassVoiceRecovery.compactInk;
import static io.github.luckolite.interpreter.BeamCountEvidence.beamCore;
import static io.github.luckolite.interpreter.BeamCountEvidence.continuousBeamRail;
import static io.github.luckolite.interpreter.OpposedBeamEvidence.filledBeamEndpointCore;
import static io.github.luckolite.interpreter.PrintedNoteValues.completeHeadMembers;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;

final class ChordBeamSupport {
    private ChordBeamSupport() {}

    /** A small semantic oval at the left end of a backward hook is part
     * of the downstem's secondary beam. Trace the shaft through both rails. */
    private static boolean hookedDownstem(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component chip, float gap, List<Component> heads) {
        if (raw == gray || !RasterEvidence.sameRaster(gray, raw) || labels == null || labels.length != raw.length
                || labels.length != (long) w * h || gap < 10 || chip.area() > gap * gap * .27f
                || chip.maxX() - chip.minX() > gap * .78f || chip.maxY() - chip.minY() > gap * .56f
                || chip.centerX() < gap * 1.6f || chip.centerX() + gap >= w
                || chip.centerY() + gap * 1.5f >= h) return false;
        for (var main : heads) {
            float dx = main.centerX() - chip.centerX(), dy = chip.centerY() - main.centerY();
            if (dx < gap * .5f || dx > gap * 1.2f || dy < gap * 2 || dy > gap * 4
                    || main.area() < gap * gap * .45f || main.centerY() <= 0) continue;
            int y = Math.round(chip.centerY());
            for (int x = chip.maxX(); x < chip.maxX() + gap * .30f; x++) {
                int shaft = 0;
                for (int row = Math.round(main.centerY()); row <= y; row++) {
                    int p = row * w + x;
                    if ((raw[p] & 255) < 140 && (gray[p] & 255) < 140) shaft++;
                }
                if (shaft < dy * .88f) continue;
                int hook = 0;
                for (int col = Math.round(chip.centerX()); col <= x; col++)
                    if ((raw[y * w + col] & 255) < 135) hook++;
                if (hook < (x - chip.centerX()) * .85f) continue;
                for (int row = y + Math.round(gap * .6f); row <= y + gap * 1.05f; row++) {
                    int solid = 0, white = 0;
                    int offset = Math.round(gap * .25f);
                    for (int col = x - Math.round(gap); col <= x; col++) {
                        int p = row * w + col;
                        if (labels[p] == OmrMeasurePostProcessor.SYMBOL && (raw[p] & 255) < 125
                                && (gray[p] & 255) < 125) solid++;
                        if ((raw[p - w * offset] & 255) > 175) white++;
                    }
                    if (solid >= gap * .80f && white >= gap * .60f) return true;
                }
            }
        }
        return false;
    }

    // The short masks at the corners of a slanting double beam can be
    // separated from the rest of the beam by an intervening stem label.
    private static boolean diagonalRailEnd(Component chip, byte[] gray, byte[] labels, int w, int h, float g) {
        int x = Math.round(chip.centerX()), y = Math.round(chip.centerY());
        if (g < 10 || g > 28 || chip.area() > .32f * g * g || chip.maxX() - chip.minX() > g
                || chip.maxY() - chip.minY() > .72f * g || x < 3 * g || x + 3 * g >= w
                || y < 3 * g || y + 3 * g >= h || (gray[y*w+x] & 255) > 130) return false;
        for (int side = -1; side <= 1; side += 2) {
            for (int slope = -5; slope <= 5; slope++) {
                if (Math.abs(slope) < 2) continue;
                for (int shift = -2; shift <= 2; shift++) {
                    int rails = 0, paper = 0;
                    for (int i = 0; i <= 11; i++) {
                        int u = x + Math.round(i * .2f * g * side);
                        int v = y + Math.round((u-x) * slope * .1f + shift * .1f * g);
                        int p = v*w+u, q = p + Integer.signum(slope) * side * Math.round(.92f * g) * w;
                        if ((gray[p] & 255) < 125 && (gray[q] & 255) < 125
                                && (gray[p-w] & 255) < 145 && (gray[q+w] & 255) < 145
                                && labels[p] == OmrMeasurePostProcessor.SYMBOL
                                && labels[q] == OmrMeasurePostProcessor.SYMBOL) rails++;
                        int mid = (v + (q-p)/w/2)*w+u;
                        for (int dv = -2; dv <= 2; dv++) {
                            if ((gray[mid+dv*w] & 255) > 150) {
                                paper++;
                                break;
                            }
                        }
                    }
                    if (rails >= 9 && paper >= 5 || rails >= 11 && paper >= 2) return true;
                }
            }
        }
        return false;
    }

    // Tiny background island on the right of the curl of a quarter rest.
    private static boolean vacantRestPocket(Component chip, byte[] raw, byte[] labels, int w, int h, float g) {
        int x = Math.round(chip.centerX()), y = Math.round(chip.centerY());
        if (g < 10 || g > 26 || chip.area() < .17f*g*g || chip.area() > .3f*g*g || chip.maxX() - chip.minX() > .7f*g
                || chip.maxY() - chip.minY() > .7f*g || x < 2*g || x + g >= w || y < 3*g || y + g >= h)
            return false;
        int dark = 0, symbol = 0, stem = 0;
        for (int v = chip.minY(); v <= chip.maxY(); v++) for (int u = chip.minX(); u <= chip.maxX(); u++)
            if ((raw[v*w+u] & 255) < 150 && labels[v*w+u] == OmrMeasurePostProcessor.NOTEHEAD) dark++;
        if (dark > .18f * chip.area()) return false;
        for (int u = x - Math.round(g); u < x; u++)
            for (int v = y - Math.round(g * 1.5f); v <= y + g * .25f; v++) {
                int p = v*w+u;
                if ((raw[p] & 255) > 150) continue;
                if (labels[p] == OmrMeasurePostProcessor.SYMBOL) symbol++;
                if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST) stem++;
            }
        return symbol > .16f*g*g && stem > .17f*g*g;
    }

    /** A narrow mask at a closed double beam can borrow the terminating octave shaft in reverse. */
    private static boolean terminalOctaveStemMask(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            Component mask, List<Component> heads, Staff staff) {
        float gap = staff.gap;
        int across = mask.maxX() - mask.minX() + 1, depth = mask.maxY() - mask.minY() + 1;
        if (source == null || source.length != gray.length || staff.count != 1
                || gap < 12 || gap > 24
                || across < gap * .32f || across > gap * .59f
                || depth < gap * 1.04f || depth > gap * 1.45f
                || mask.area() < gap * gap * .19f || mask.area() > gap * gap * .42f) return false;
        var reverse = attachedRawStem(gray, width, height, mask, gap, 2, 170);
        if (reverse == null || reverse[2] != -1
                || Math.abs(reverse[0] - mask.maxX()) > 2
                || mask.centerY() - reverse[1] < gap * 6.25f
                || mask.centerY() - reverse[1] > gap * 7.65f
                || !java.util.Arrays.equals(
                        reverse, attachedRawStem(source, width, height, mask, gap, 2, 170)))
            return false;

        Component left = null, right = null;
        for (var head : heads) {
            float dx = (head.centerX() - mask.centerX()) / gap;
            float dy = (mask.centerY() - head.centerY()) / gap;
            if (dy < 2.51f || dy > 3.48f
                    || dx < -1.55f || dx > 1.05f || Math.abs(dx) < .55f
                    || !filledBeamEndpointCore(gray, width, height, head, gap)
                    || !filledBeamEndpointCore(source, width, height, head, gap)) continue;
            if (dx < 0) {
                if (left != null) return false;
                left = head;
            } else {
                if (right != null) return false;
                right = head;
            }
        }
        if (left == null || right == null) return false;
        var members = completeHeadMembers(labels, width, height, mask);
        return members != null
                && terminalOctaveStemMaskInk(gray, width, height, mask, heads, left, right, reverse, members, gap)
                && terminalOctaveStemMaskInk(source, width, height, mask, heads, left, right, reverse, members, gap);
    }

    private static boolean terminalOctaveStemMaskInk(
            byte[] ink, int width, int height, Component mask, List<Component> heads,
            Component left, Component right, int[] reverse, int[] members, float gap) {
        if (!BeamMaskEvidence.hasOctaveHead(ink, width, height, heads, left, gap)
                || !BeamMaskEvidence.hasOctaveHead(ink, width, height, heads, right, gap)) return false;
        var budget = new PrintedBeamShafts.Budget(100_000);
        var a = PrintedBeamShafts.at(ink, width, height, left.centerX(), left.centerY(), gap, budget);
        var b = PrintedBeamShafts.at(ink, width, height, right.centerX(), right.centerY(), gap, budget);
        if (a.size() != 1 || b.size() != 1) return false;
        var first = a.get(0);
        var last = b.get(0);
        int span = last.right() - first.right();
        if (first.direction() != 1 || last.direction() != 1
                || reverse[0] < last.left() || reverse[0] > last.right()
                || mask.minX() > last.left() || mask.maxX() < last.right()
                || mask.minX() - first.right() < gap * 1.35f
                || span < gap * 1.55f || span > gap * 2.34f
                || Math.abs(last.endY() - first.endY()) > span * .16f
                || !WrappedEighthTriplets.matchesBeamRails(ink, width, height, first, last, gap, 2))
            return false;
        boolean reachesUpper = heads.stream().anyMatch(upper ->
                Math.abs(upper.centerY() - reverse[1]) <= gap * .38f
                        && Math.abs(upper.centerX() - right.centerX()) <= gap * .12f
                        && Math.abs(right.centerY() - upper.centerY() - gap * 3.5f) <= gap * .2f
                        && java.util.Arrays.equals(
                                attachedRawStem(ink, width, height, upper, gap, 2, 170),
                                attachedRawStem(ink, width, height, right, gap, 2, 170)));
        if (!reachesUpper) return false;
        float slope = (last.endY() - first.endY()) / (float) span;
        for (int pixel : members) {
            float y = first.endY() + slope * (pixel % width - first.right());
            float depth = y - pixel / width;
            if ((ink[pixel] & 255) > 165 || depth < -gap * .12f || depth > gap * 1.37f) return false;
        }
        int outside = 0, firstX = last.right() + Math.round(gap * .35f);
        int lastX = last.right() + Math.round(gap * .86f);
        for (int x = firstX; x <= lastX; x++) {
            int tip = Math.round(last.endY() + slope * (x - last.right()));
            if (beamCore(ink, width, height, x, tip - Math.round(gap * .29f), 2)
                    || beamCore(ink, width, height, x, tip - Math.round(gap), 2)) outside++;
        }
        return outside <= 1;
    }

    // A short secondary can borrow the terminal shaft in reverse. Require
    // its filled owner and a continuous primary extending beyond the hook.
    private static boolean borrowedHookStem(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component fragment, Staff staff, List<Component> heads, List<Staff> staffs) {
        float gap = staff.gap;
        int[] reverse = attachedRawStem(gray, width, height, fragment, gap);
        if (reverse == null) return false;
        for (Component head : heads) {
            if (head == fragment || Math.abs(head.centerY() - reverse[1]) > gap * .55f
                    || Math.abs(head.centerX() - reverse[0]) > gap * .8f
                    || head.area() < gap * gap * .72f || nearestHeadStaff(staffs, head.centerY()) != staff
                    || !filledBeamEndpointCore(gray, width, height, head, gap)
                    || !filledBeamEndpointCore(raw, width, height, head, gap)) continue;
            int[] stem = attachedRawStem(gray, width, height, head, gap);
            if (stem == null || stem[2] != -reverse[2] || Math.abs(stem[0] - reverse[0]) > 1
                    || (head.centerX() - stem[0]) * (fragment.centerX() - stem[0]) >= 0
                    || Math.abs(head.centerY() - fragment.centerY()) < gap * 2.2f) continue;
            if (OutlinedHookHead.shortRail(labels, gray, width, height, stem, fragment.centerX(), fragment.centerY(), gap)
                    && (raw == gray || OutlinedHookHead.shortRail(labels, raw, width, height, stem,
                            fragment.centerX(), fragment.centerY(), gap))) return true;
        }
        return false;
    }

    /** A backward terminal hook has no own shaft and joins only the last shaft of the pair. */
    static List<Component> terminalSecondaryHookHeads(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, List<Component> heads,
            List<Staff> staffs, List<MeasureRegion> measures) {
        if (gray == null || raw == null) return List.of();
        var rejected = new ArrayList<Component>();
        for (var fragment : heads) {
            var staff = nearestHeadStaff(staffs, fragment.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (compactGlyphFragment(raw, width, height, fragment, staff)) {
                rejected.add(fragment);
                continue;
            }
            float fw = fragment.maxX() - fragment.minX() + 1, fh = fragment.maxY() - fragment.minY() + 1;
            if (diagonalRailEnd(fragment, raw, labels, width, height, gap)
                    || vacantRestPocket(fragment, raw, labels, width, height, gap)
                    || hookedDownstem(labels, gray, raw, width, height, fragment, gap, heads)) {
                rejected.add(fragment);
                continue;
            }
            if (gap >= 8 && gap <= 16 && fw >= gap * .45f && fw <= gap * 1.25f
                    && fh >= gap * .35f && fh <= gap * .85f
                    && fragment.area() >= gap * gap * .18f && fragment.area() <= gap * gap * .65f
                    && borrowedHookStem(labels, gray, raw, width, height, fragment, staff, heads, staffs)) {
                rejected.add(fragment);
                continue;
            }
            if (gap < 8 || fw < .28f * gap || fw > .7f * gap
                    || fh < .4f * gap || fh > .85f * gap
                    || fragment.area() < .09f * gap * gap || fragment.area() > .3f * gap * gap)
                continue;
            int measure = ScoreGeometry.containingMeasureForStaff(
                    measures, fragment.centerX() / width, fragment.centerY() / height, staff, height);
            if (measure < 0) continue;
            var bar = measures.get(measure);
            float remaining = bar.right() * width - fragment.centerX();
            if (remaining < 1.8f * gap || remaining > 4.5f * gap
                    || attachedRawStem(gray, width, height, fragment, gap) != null
                    || attachedRawStem(raw, width, height, fragment, gap) != null) continue;
            int[] members = completeHeadMembers(labels, width, height, fragment);
            if (members == null) continue;
            for (var head : heads) {
                float dx = head.centerX() - fragment.centerX(), dy = fragment.centerY() - head.centerY();
                if (dx < gap * 1.25f || dx > gap * 1.9f || dy < gap * 2.05f || dy > gap * 2.75f
                        || nearestHeadStaff(staffs, head.centerY()) != staff
                        || !filledBeamEndpointCore(gray, width, height, head, gap)
                        || !filledBeamEndpointCore(raw, width, height, head, gap)) continue;
                int[] terminal = attachedRawStem(gray, width, height, head, gap);
                if (terminal == null || terminal[2] != 1
                        || terminal[0] - fragment.maxX() < gap * .5f
                        || terminal[0] - fragment.maxX() > gap * .95f
                        || !BeamMaskEvidence.rawPairCapShaft(raw, width, height, head, terminal, gap)) continue;
                Component prior = null;
                for (var peer : heads) {
                    if (peer.centerX() >= fragment.centerX() || peer.centerX() < bar.left() * width
                            || nearestHeadStaff(staffs, peer.centerY()) != staff
                            || peer.area() < gap * gap * .58f) continue;
                    if (prior == null || prior.centerX() < peer.centerX()) prior = peer;
                }
                if (prior == null || prior.centerX() >= fragment.centerX() - gap * 2
                        || !filledBeamEndpointCore(gray, width, height, prior, gap)
                        || !filledBeamEndpointCore(raw, width, height, prior, gap)) continue;
                int[] start = attachedRawStem(gray, width, height, prior, gap);
                if (start != null && start[2] == 1
                        && BeamMaskEvidence.rawPairCapShaft(raw, width, height, prior, start, gap)
                        && terminalSecondaryHookInk(gray, width, height, members, start, terminal, gap)
                        && (gray == raw
                            || terminalSecondaryHookInk(raw, width, height, members, start, terminal, gap))) {
                    rejected.add(fragment);
                    break;
                }
            }
        }
        return rejected;
    }

    private static boolean terminalSecondaryHookInk(byte[] gray, int width, int height,
            int[] members, int[] start, int[] end, float gap) {
        int span = end[0] - start[0];
        if (span < gap * 4 || span > gap * 9 || end[0] + gap >= width
                || start[1] < gap * 2 || end[1] >= height) return false;
        float slope = (end[1] - start[1]) / (float) span;
        if (slope < .08f || slope > .28f) return false;
        int left = end[0];
        for (int pixel : members) {
            int x = pixel % width, y = pixel / width;
            float depth = end[1] + (x - end[0]) * slope - y;
            if (depth < .9f * gap || depth > 1.65f * gap || (gray[pixel] & 255) > 175)
                return false;
            left = Math.min(left, x);
        }
        int lower = Math.round(gap * .38f), upper = Math.round(gap * 1.32f);
        int samples = 0, main = 0, open = 0, joined = 0;
        int first = start[0] + Math.round(gap * 1.05f);
        for (int x = first; x < end[0]; x++) {
            int tip = Math.round(end[1] + (x - end[0]) * slope);
            if ((gray[(tip - lower) * width + x] & 255) < 145) main++;
            if (x < left - gap * .28f
                    && (gray[(tip - upper) * width + x] & 255) > 178) open++;
            if (x >= left
                    && (gray[(tip - upper) * width + x] & 255) < 153) joined++;
            samples++;
        }
        return main >= samples * .9f && open >= gap * 2
                && joined >= (end[0] - left) * .8f;
    }

    // Fragments of a steep beam can carry isolated head labels, including at a stem.
    // Match all three parallel strokes across the group before excluding a small island.
    private static boolean tripleBeamIsland(Component fragment, float gap, List<Component> heads,
            byte[] gray, int width, int height) {
        if (gap < 10 || fragment.area() > .44f * gap * gap
                || fragment.maxX() - fragment.minX() + 1 > .82f * gap
                || fragment.maxY() - fragment.minY() + 1 > .82f * gap) return false;
        int x = Math.round(fragment.centerX()), y = Math.round(fragment.centerY());
        for (int rail = -1; rail <= 1; rail++) {
            int middle = y - Math.round(rail * 1.0f * gap);
            if (!parallelBeams(gray, width, height, x, middle, gap)) continue;
            for (int angle = -13; angle <= 13; angle++) {
                if (Math.abs(angle) < 6) continue;
                float slope = angle * .05f;
                int hits = 0, left = x, right = x;
                for (int side = -1; side <= 1; side += 2) {
                    int missing = 0;
                    for (int i = 1; i <= 20; i++) {
                        int u = x + side * Math.round(i * .30f * gap);
                        if (!parallelBeams(gray, width, height, u, middle + Math.round((u - x) * slope), gap)) {
                            if (++missing >= 3) break;
                            continue;
                        }
                        missing = 0;
                        left = Math.min(left, u);
                        right = Math.max(right, u);
                        hits++;
                    }
                }
                if (hits < 10 || right - left < 4 * gap) continue;
                for (int sign = -1; sign <= 1; sign += 2) {
                    float first = Float.MAX_VALUE, last = -Float.MAX_VALUE;
                    int owners = 0;
                    for (var owner : heads) {
                        if (owner.area() < .62f * gap * gap || owner.area() > 1.40f * gap * gap) continue;
                        float shaft = owner.centerX() - sign * .48f * gap;
                        if (shaft < left - gap || shaft > right + gap) continue;
                        float length = sign * (middle + (shaft - x) * slope - owner.centerY());
                        if (length < 2.25f * gap || length > 5.5f * gap) continue;
                        first = Math.min(first, shaft);
                        last = Math.max(last, shaft);
                        owners++;
                    }
                    if (owners >= 3 && last - first > 3.2f * gap) return true;
                }
            }
        }
        return false;
    }

    private static boolean parallelBeams(byte[] gray, int w, int h, int x, int y, float gap) {
        if (x < 0 || x >= w || y < 1.6f * gap || y + 1.6f * gap >= h) return false;
        int previous = -1;
        for (int i = -1; i <= 1; i++) {
            int center = y + Math.round(i * 1.0f * gap);
            if ((gray[center * w + x] & 255) >= 160) return false;
            int top = center, end = center;
            while (top > 0 && (gray[(top - 1) * w + x] & 255) < 160 && center - top < gap) top--;
            while (end + 1 < h && (gray[(end + 1) * w + x] & 255) < 160 && end - center < gap) end++;
            if (end - top + 1 < .40f * gap || end - top + 1 > .94f * gap
                    || Math.abs(top + end - 2 * center) > .44f * gap
                    || (previous >= 0 && top - previous < .13f * gap)) return false;
            previous = end;
        }
        return true;
    }

    /** A surviving note fragment inside a symbol may complete an otherwise intact chord.
     * Require a unique shaft owner, a printed sign and a filled core on both planes. */
    static void recoverSignedChordMembers(List<Component> symbols, List<Component> notes,
            List<Component> signs, List<Component> heads, List<Component> filled, List<Staff> staffs,
            byte[] labels, byte[] prepared, byte[] raw, int width, int height) {
        if (!RasterEvidence.sameRaster(prepared, raw) || prepared == raw || raw.length != (long) width * height
                || labels == null || labels.length != raw.length) return;
        for (var mark : symbols) {
            if (mark.area() < 20 || mark.minX() < 2 || mark.minY() < 2
                    || mark.maxX() >= width - 2 || mark.maxY() >= height - 2) continue;
            var staff = nearestHeadStaff(staffs, mark.centerY());
            if (staff == null) continue;
            float gap = staff.pitchTrack == null ? staff.pitchGap : staff.pitchTrack.at(mark.centerX())[1];
            float w = mark.maxX() - mark.minX() + 1, h = mark.maxY() - mark.minY() + 1;
            if (!(gap >= 8 && gap <= 26) || w < .9f * gap || w > 1.7f * gap
                    || h < .65f * gap || h > 1.48f * gap || w < .85f * h
                    || mark.area() < w * h * .44f || mark.area() > w * h * .86f) continue;
            boolean fragment = false;
            for (int y = mark.minY(); y <= mark.maxY() && !fragment; y++)
                for (int x = mark.minX(); x <= mark.maxX(); x++)
                    if (labels[y * width + x] == OmrMeasurePostProcessor.NOTEHEAD) {
                        fragment = true;
                        break;
                    }
            if (!fragment) continue;
            int seeds = 0;
            for (var note : notes) {
                if (note.centerX() < mark.minX() || note.centerX() > mark.maxX()
                        || Math.abs(note.centerY() - mark.centerY()) > .35f * gap) continue;
                if (note.area() < .06f * gap * gap || note.area() > .32f * gap * gap) continue;
                seeds++;
            }
            if (seeds != 1) continue;
            Component upper = null;
            boolean conflict = false;
            for (var head : heads) {
                if (Math.abs(head.centerX() - mark.centerX()) > gap * .55f) continue;
                float distance = (mark.centerY() - head.centerY()) / gap;
                if (Math.abs(distance) < .7f) conflict = true;
                if (distance < .82f || distance > 2.25f || head.area() < gap * gap * .5f) continue;
                if (upper != null) conflict = true;
                upper = head;
            }
            if (upper == null || conflict || nearestHeadStaff(staffs, upper.centerY()) != staff) continue;
            float interval = 2 * (mark.centerY() - upper.centerY()) / gap;
            if (Math.abs(interval - Math.round(interval)) > .23f
                    || !PrintedPitchSteps.slopedUpstem(raw, prepared, width, height, upper.centerX(), upper.centerY(),
                            mark.centerX(), mark.centerY(), gap, staff.pitchSlope)
                    || !signedChordCore(raw, width, mark) || !signedChordCore(prepared, width, mark)) continue;
            int witnesses = 0;
            for (var sign : signs) {
                if (sign.maxX() > mark.minX() || mark.minX() - sign.maxX() > gap * .85f
                        || Math.abs(sign.centerY() - mark.centerY()) > gap * .44f) continue;
                var seed = new AccidentalCandidate(sign, OmrMeasurePostProcessor.CLEF_OR_KEY);
                var proof = WrittenAccidentalSelection.registeredSign(labels, prepared, raw, width, height, seed, mark, gap);
                if (proof != null) witnesses++;
            }
            if (witnesses == 1) {
                heads.add(mark);
                filled.add(mark);
            }
        }
    }

    private static boolean signedChordCore(byte[] plane, int width, Component mark) {
        return filledChordCore(plane, width, mark, false);
    }

    static boolean filledChordCore(byte[] plane, int width, Component mark, boolean joined) {
        int cut = AccidentalOwnership.signCut(plane, width, mark);
        if (cut < 0) return false;
        int span = mark.maxX() - mark.minX() + 1, depth = mark.maxY() - mark.minY() + 1;
        int run = 0, longest = 0, peak = 0, edge = 0;
        for (int y = mark.minY(); y <= mark.maxY(); y++) {
            int ink = 0;
            for (int x = mark.minX(); x <= mark.maxX(); x++)
                if ((plane[y * width + x] & 255) <= cut) ink++;
            run = ink >= .63f * span ? run + 1 : 0;
            longest = Math.max(longest, run);
            peak = Math.max(peak, ink);
            if (y == mark.minY()) edge = ink;
            if (y == mark.maxY()) edge = joined ? Math.min(edge, ink) : Math.max(edge, ink);
        }
        return longest >= .48f * depth && peak >= .78f * span && edge <= peak * .75f;
    }

    // An upper voice can be grouped with its flag in the symbol mask.
    // Require opposed stems on separate thirds or on one independently supported head.
    static void recoverOpposedHeads(List<Component> symbols, List<Component> heads,
            List<Staff> staffs, byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        if (staffs.size() != 1 || gray == null || raw == null) return;
        var staff = staffs.get(0);
        float gap = staff.pitchGap;
        if (gap < 10) return;
        for (Component symbol : symbols) {
            if (symbol.area() < .60f * gap * gap || symbol.area() > 1.22f * gap * gap
                    || symbol.maxX() - symbol.minX() + 1 < .80f * gap || symbol.maxX() - symbol.minX() + 1 > 1.22f * gap
                    || symbol.maxY() - symbol.minY() + 1 < .80f * gap || symbol.maxY() - symbol.minY() + 1 > 1.22f * gap
                    || symbol.centerY() < staff.top - .5f * gap || symbol.centerY() > staff.bottom - .30f * gap) continue;
            int seed = 0;
            for (int y = symbol.minY(); y <= symbol.maxY(); y++)
                for (int x = symbol.minX(); x <= symbol.maxX(); x++)
                    if (labels[y * w + x] == OmrMeasurePostProcessor.NOTEHEAD) seed++;
            if (seed > .26f * gap * gap) continue;
            boolean shared = seed < .03f * gap * gap;
            if (shared && !opposingStemLabels(symbol, labels, w, h, gap)) continue;
            Component lower = null;
            boolean occupied = false;
            for (var peer : heads) {
                if (Math.abs(peer.centerX() - symbol.centerX()) > .53f * gap) continue;
                float dy = peer.centerY() - symbol.centerY();
                if (Math.abs(dy) < .6f * gap && peer.area() > .26f * gap * gap) occupied = true;
                if (Math.abs(peer.centerX() - symbol.centerX()) < .20f * gap && dy > .85f * gap && dy < 1.25f * gap
                        && peer.area() >= .62f * gap * gap && peer.area() <= 1.25f * gap * gap) lower = peer;
            }
            if (shared && lower == null) lower = symbol;
            if (!occupied && lower != null && opposedHeadInk(symbol, lower, gray, w, h, gap)
                    && opposedHeadInk(symbol, lower, raw, w, h, gap)) heads.add(symbol);
        }
    }

    private static boolean opposedHeadInk(Component upper, Component lower, byte[] gray, int w, int h, float gap) {
        int x = Math.round(upper.centerX()), top = Math.round(upper.centerY()), bottom = Math.round(lower.centerY());
        int r = Math.round(.27f * gap), start = Math.round(.5f * gap), end = Math.round(2.5f * gap);
        if (x < gap || x + gap >= w || top <= end || bottom + end >= h) return false;
        int valley = 2 * r + 1;
        for (int y = top + r; y <= bottom - r; y++) {
            int ink = 0;
            for (int dx = -r; dx <= r; dx++) if ((gray[y * w + x + dx] & 255) < 160) ink++;
            valley = Math.min(valley, ink);
        }
        if (upper != lower && valley > .12f * gap) return false;
        for (int sign = -1; sign <= 1; sign += 2) {
            int center = sign < 0 ? top : bottom;
            int core = 0, shaft = 0;
            for (int dy = -r; dy <= r; dy++)
                for (int dx = -r; dx <= r; dx++)
                    if ((gray[(center + dy) * w + x + dx] & 255) < 160) core++;
            if (core < .88f * (2 * r + 1) * (2 * r + 1)) return false;
            for (int dx = r; dx < .7f * gap; dx++) {
                int ink = 0;
                for (int d = start; d < end; d++)
                    if ((gray[(center + sign * d) * w + x - sign * dx] & 255) < 170) ink++;
                shaft = Math.max(shaft, ink);
            }
            if (shaft < .75f * (end - start)) return false;
        }
        return true;
    }

    private static boolean opposingStemLabels(Component symbol, byte[] labels, int w, int h, float gap) {
        int x = Math.round(symbol.centerX()), y = Math.round(symbol.centerY());
        int start = Math.round(.6f * gap), end = Math.round(2.35f * gap);
        if (x < gap || x + gap >= w || y < end || y + end >= h) return false;
        for (int sign = -1; sign <= 1; sign += 2) {
            int found = 0;
            for (int d = start; d < end; d++) {
                int at = (y + d * sign) * w + x;
                for (int dx = Math.round(.30f * gap); dx < .70f * gap; dx++) {
                    if (labels[at - sign * dx] == OmrMeasurePostProcessor.STEM_OR_REST) {
                        found++;
                        break;
                    }
                }
            }
            if (found < .80f * (end - start)) return false;
        }
        return true;
    }

    static java.util.Set<Component> rejectTaperedBeamEnds(
            byte[] labels, byte[] gray, byte[] raw, int w, int h, List<Component> heads,
            List<Staff> staffs, List<Component> rejected) {
        var owners = java.util.Collections.newSetFromMap(new IdentityHashMap<Component, Boolean>());
        for (var tip : heads) {
            var staff = nearestHeadStaff(staffs, tip.centerY());
            if (staff == null || rejected.contains(tip)) continue;
            float gap = staff.gap;
            if (tip.area() > gap * gap * .75f || tip.area() < gap * gap * .25f
                    || tip.maxY() - tip.minY() + 1 > gap || tip.maxX() - tip.minX() + 1 > gap * 1.2f
                    || !BeamStripEvidence.taperedEnd(labels, gray, raw, w, h,
                            Math.round(tip.centerX()), Math.round(tip.centerY()), gap)) continue;
            Component owner = null;
            for (var note : heads) {
                float rise = tip.centerY() - note.centerY();
                if (Math.abs(tip.centerX() - note.centerX()) > .35f * gap
                        || rise < 2.3f * gap || rise > 4.2f * gap || rejected.contains(note)
                        || nearestHeadStaff(staffs, note.centerY()) != staff) continue;
                if (owner != null) {
                    owner = null;
                    break;
                }
                owner = note;
            }
            if (owner == null || !BeamStripEvidence.continuousShaft(gray, raw, w,
                    Math.round(tip.centerX()), Math.round(tip.centerY()), Math.round(owner.centerY()), gap)) continue;
            rejected.add(tip);
            owners.add(owner);
        }
        return owners;
    }

    static List<Component> ownedSlopedBeamFragments(
            byte[] labels, byte[] gray, byte[] original, int width, int height, List<Component> heads, List<Staff> staffs) {
        List<Component> rejected = new ArrayList<>();
        if (gray == null) return rejected;
        for (Component fragment : heads) {
            Staff staff = nearestHeadStaff(staffs, fragment.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (staff.count == 1 && tripleBeamIsland(fragment, gap, heads, gray, width, height)) {
                rejected.add(fragment);
                continue;
            }
            if (gap >= 8 && fragment.area() > gap * gap * .8f
                    && fragment.area() <= gap * gap * 1.3f
                    && fragment.maxX() - fragment.minX() + 1 > gap * 1.45f
                    && fragment.maxX() - fragment.minX() + 1 <= gap * 1.85f
                    && fragment.maxY() - fragment.minY() + 1 <= gap
                    && attachedRawStem(gray, width, height, fragment, gap, 2, 170) == null
                    && coveredBeamMask(gray, width, height, fragment, heads, gap, null)) {
                rejected.add(fragment);
                continue;
            }
            if (staff.count == 1 && gap >= 8 && withinDenseRailMask(fragment, gap, true)) {
                int[] reversed = attachedRawStem(gray, width, height, fragment, gap, 2, 170);
                if (reversed != null
                        && (borrowedDenseDyadBeamMask(labels, gray, width, height, fragment, heads, gap,
                                    reversed, false)
                            || denseDyadMaskOnBothPlanes(labels, gray, original, width, height, fragment,
                                    heads, gap, reversed))) {
                    rejected.add(fragment);
                    continue;
                }
            }
            int fragmentWidth = fragment.maxX() - fragment.minX() + 1;
            if (gap >= 8 && fragment.area() <= gap * gap * .8f
                    && fragmentWidth > gap * 1.25f && fragmentWidth <= gap * 1.45f
                    && fragment.maxY() - fragment.minY() + 1 <= gap) {
                int[] borrowedShaft = attachedRawStem(gray, width, height, fragment, gap, 2, 170);
                if (borrowedShaft != null && coveredBeamMask(
                        gray, width, height, fragment, heads, gap, borrowedShaft)) {
                    rejected.add(fragment);
                    continue;
                }
            }
            if (gap >= 8
                    && fragment.area() <= gap * gap * .9f
                    && fragmentWidth > gap * 1.25f && fragmentWidth <= gap * 1.45f
                    && fragment.maxY() - fragment.minY() + 1 <= gap) {
                int[] competing = attachedRawStem(gray, width, height, fragment, gap, 2, 170);
                if (competing != null
                        && ownedBeamCorridor(labels, gray, width, height, fragment, heads, gap,
                                competing)) {
                    rejected.add(fragment);
                    continue;
                }
            }
            if (terminalOctaveStemMask(labels, gray, original, width, height, fragment, heads, staff)) {
                rejected.add(fragment);
                continue;
            }
            if (gap < 8
                    || fragment.area() > gap * gap * .8f
                    || fragment.maxX() - fragment.minX() + 1 > gap * 1.25f
                    || fragment.maxY() - fragment.minY() + 1 > gap * 1.05f) continue;
            if (BeamMaskEvidence.pairedOctaveRailMask(labels, gray, width, height, fragment, heads, staff)) {
                rejected.add(fragment);
                continue;
            }
            int[] borrowed = attachedRawStem(gray, width, height, fragment, gap, 2, 170);
            if (staff.count == 1
                    && borrowed != null
                    && (compactBorrowedUpstemRailMask(
                            labels, gray, width, height, fragment, heads, gap, borrowed)
                        || shortDownBeamEnd(gray, original, width, height, fragment, heads, gap, borrowed))) {
                rejected.add(fragment);
                continue;
            }
            // A clipped shaft can still own a fragment if both continuous rails prove it.
            boolean interruptedShaft = borrowed == null;
            int stemGap = interruptedShaft ? Math.round(gap * .7f) : 2;
            if (interruptedShaft)
                borrowed = attachedRawStem(gray, width, height, fragment, gap, stemGap, 170);
            boolean narrowBeamlet = fragment.area() <= gap * gap * .26f
                    && fragment.maxY() - fragment.minY() + 1 <= gap * .54f;
            if (interruptedShaft && coveredBeamMask(gray, width, height, fragment, heads, gap, null)) {
                rejected.add(fragment);
                continue;
            }
            if (borrowed == null && !narrowBeamlet) continue;
            float minimumOwnerDistance = gap * (narrowBeamlet ? 1.7f : 2.2f);
            for (Component owner : heads) {
                if (Math.abs(owner.centerX() - fragment.centerX()) > gap * (narrowBeamlet ? 1.9f : 1.8f)
                        || Math.abs(owner.centerY() - fragment.centerY()) < minimumOwnerDistance
                        || Math.abs(owner.centerY() - fragment.centerY()) > gap * 8
                        || !filledBeamEndpointCore(gray, width, height, owner, gap)) continue;
                int[] shaft = attachedRawStem(gray, width, height, owner, gap, stemGap, 170);
                if (shaft == null
                        || (fragment.centerY() - owner.centerY()) * shaft[2] < minimumOwnerDistance
                        || Math.abs(shaft[1] - fragment.centerY()) > gap * 2.3f) continue;
                boolean borrowedOwner = borrowed != null && shaft[2] != borrowed[2]
                        && Math.abs(shaft[0] - borrowed[0]) <= gap * .2f;
                if (!borrowedOwner && !narrowBeamlet) continue;
                if (BeamCountEvidence.ownsSlopedBeamFragment(gray, width, height, fragment, owner, shaft, heads, gap,
                        interruptedShaft || !borrowedOwner || Math.abs(owner.centerY() - fragment.centerY()) < gap * 2.2f,
                        !borrowedOwner)) {
                    rejected.add(fragment);
                    break;
                }
            }
        }
        return rejected;
    }

    /** A shallow mask between upper rails can borrow the left shaft toward its real head. */
    // A short single rail can end in a tiny head mask which borrows its owner's shaft
    // in reverse. Require a full rail, two filled heads and the same two stems on both planes.
    private static boolean shortDownBeamEnd(byte[] gray, byte[] raw, int w, int h,
            Component mask, List<Component> heads, float gap, int[] reverse) {
        if (reverse[2] != -1 || gap < 10 || gray == raw || !RasterEvidence.sameRaster(gray, raw)
                || mask.area() > .36f * gap * gap || mask.maxY() - mask.minY() + 1 > .82f * gap
                || Math.abs(reverse[0] - mask.centerX()) > .28f * gap
                || mask.centerY() - reverse[1] < 2 * gap || mask.centerY() - reverse[1] > 3 * gap) return false;
        for (var right : heads) {
            if (right.centerX() - reverse[0] < .28f * gap || right.centerX() - reverse[0] > .78f * gap
                    || Math.abs(right.centerY() - reverse[1]) > .62f * gap
                    || right.area() < .68f * gap * gap || !filledBeamEndpointCore(gray, w, h, right, gap)) continue;
            for (var left : heads) {
                if (right.centerX() - left.centerX() < gap * 1.7f || right.centerX() - left.centerX() > gap * 3.2f
                        || Math.abs(right.centerY() - left.centerY()) > gap * .36f
                        || left.area() < gap * gap * .64f || !filledBeamEndpointCore(gray, w, h, left, gap)) continue;
                int[] anchor = StemAttachmentEvidence.attachedRawStem(gray, w, h, left, gap, 2, 170, 5, null, 1.65f);
                if (anchor == null || anchor[2] != 1) continue;
                if (shortDownBeamInk(gray, w, h, anchor[0], reverse[0], Math.round(left.centerY()), mask.maxY(), gap)
                        && shortDownBeamInk(raw, w, h, anchor[0], reverse[0], Math.round(left.centerY()), mask.maxY(), gap))
                    return true;
            }
        }
        return false;
    }

    static boolean shortDownBeamInk(byte[] ink, int w, int h, int left, int right, int y, int tip, float gap) {
        int flank = Math.round(.34f * gap), end = tip - Math.round(.42f * gap);
        if (left < flank || right + flank >= w || right - left < gap * 1.4f
                || y < 0 || tip >= h || end - y < gap * 1.7f) return false;
        int threshold = BeamInkThreshold.at(ink, w, h, left, y, tip, gap);
        for (int row = end; row < tip; row++)
            if (RasterEvidence.grayInk(ink, w, left, right, row, row, threshold) < (right - left + 1) * .93f) return false;
        int narrow = 0;
        for (int row = y; row < end; row++) {
            if (RasterEvidence.grayInk(ink, w, left - 1, left + 1, row, row, threshold) == 0
                    || RasterEvidence.grayInk(ink, w, right - 1, right + 1, row, row, threshold) == 0) return false;
            if ((ink[row * w + left - flank] & 255) >= threshold
                    && (ink[row * w + left + flank] & 255) >= threshold
                    && (ink[row * w + right - flank] & 255) >= threshold
                    && (ink[row * w + right + flank] & 255) >= threshold) narrow++;
        }
        return narrow >= .4f * gap;
    }

    private static boolean compactBorrowedUpstemRailMask(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component mask,
            List<Component> heads,
            float gap,
            int[] reverse) {
        if (reverse[2] != 1
                || reverse[0] < mask.minX()
                || reverse[0] > mask.minX() + gap * .25f
                || mask.centerX() - reverse[0] < gap * .31f
                || mask.centerX() - reverse[0] > gap * .68f
                || mask.maxX() - mask.minX() + 1 < gap * 1.08f
                || mask.maxY() - mask.minY() + 1 > gap * .78f
                || mask.area() > gap * gap * .68f
                || reverse[1] - mask.centerY() < gap * 2.8f
                || reverse[1] - mask.centerY() > gap * 3.48f) return false;

        Component owner = null, peer = null;
        for (var note : heads) {
            float horizontal = note.centerX() - mask.centerX();
            boolean left = horizontal <= -gap * .72f && horizontal >= -gap * 1.16f;
            boolean right = horizontal >= gap * 1.53f && horizontal <= gap * 1.96f;
            if ((!left && !right)
                    || Math.abs(note.centerY() - reverse[1]) > gap * .36f
                    || !filledBeamEndpointCore(gray, width, height, note, gap)) continue;
            if (left) {
                if (owner != null) return false;
                owner = note;
            } else {
                if (peer != null) return false;
                peer = note;
            }
        }
        if (owner == null || peer == null) return false;
        int[] left = StemAttachmentEvidence.attachedRawStem(gray, width, height, owner, gap, 0);
        int[] right = StemAttachmentEvidence.attachedRawStem(gray, width, height, peer, gap, 0);
        if (left == null
                || right == null
                || left[2] != -1
                || right[2] != -1
                || Math.abs(left[0] - reverse[0]) > 2
                || right[0] - mask.maxX() < gap * 1.1f
                || !DetachedDotEvidence.twoSharedBeamRails(gray, width, height, left, right, gap, 2.35f, 1))
            return false;
        float slope = (right[1] - left[1]) / (float) (right[0] - left[0]);
        if (slope < .06f
                || slope > .22f
                || !wideMergedBeamSeam(
                        gray,
                        width,
                        height,
                        left,
                        slope,
                        mask.maxX() + 1,
                        right[0] - Math.round(gap * .25f),
                        gap)) return false;

        int[] members = completeHeadMembers(labels, width, height, mask);
        if (members == null) return false;
        for (int pixel : members) {
            int x = pixel % width, y = pixel / width;
            float depth = y - (left[1] + slope * (x - left[0]));
            if (depth < gap * .29f || depth > gap * 1.21f || (gray[pixel] & 255) >= 155)
                return false;
        }
        return true;
    }

    /** Wide, shallow head masks can cover a shaft and its two continuous beam rails. */
    static List<Component> wideMergedBeamShaftHeads(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<Component> heads,
            List<Staff> staffs,
            java.util.Set<Component> middleRailOwners) {
        var rejected = new ArrayList<Component>();
        if (gray == null || labels == null) return rejected;
        for (var fragment : heads) {
            var staff = nearestHeadStaff(staffs, fragment.centerY());
            if (staff == null || staff.count != 1) continue;
            float gap = staff.gap;
            int span = fragment.maxX() - fragment.minX() + 1;
            int depth = fragment.maxY() - fragment.minY() + 1;
            if (gap < 10
                    || gap > 27
                    || span <= gap * 1.65f
                    || span > gap * 2.25f
                    || depth > gap * .8f
                    || fragment.area() < span * depth * .63f
                    || fragment.area() > gap * gap * 1.17f
                    || attachedRawStem(gray, width, height, fragment, gap, 2, 170) != null)
                continue;
            var middle = wideMergedBeamShaftHead(labels, gray, width, height, fragment, heads, gap);
            if (middle != null) {
                rejected.add(fragment);
                middleRailOwners.add(middle.upper());
                middleRailOwners.add(middle.lower());
            }
        }
        return rejected;
    }

    private static WideMergedRailShaft wideMergedBeamShaftHead(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component fragment,
            List<Component> heads,
            float gap) {
        var members = completeHeadMembers(labels, width, height, fragment);
        if (members == null) return null;
        var shafts = wideMergedDyadShafts(gray, width, height, fragment, heads, gap, 2.75f);
        if (shafts.size() < 3) return null;
        for (var middleShaft : shafts) {
            int[] middle = middleShaft.trace();
            if (middle[0] - fragment.minX() < gap * .25f || fragment.maxX() - middle[0] < gap * .25f)
                continue;
            for (var leftShaft : shafts) {
                int[] left = leftShaft.trace();
                if (fragment.minX() - left[0] < gap * .85f
                        || middle[0] - left[0] < gap * 1.5f
                        || middle[0] - left[0] > gap * 3.4f) continue;
                for (var rightShaft : shafts) {
                    int[] right = rightShaft.trace();
                    if (right[0] - fragment.maxX() < gap * .85f
                            || right[0] - middle[0] < gap * 1.5f
                            || right[0] - middle[0] > gap * 3.4f
                            || right[0] - left[0] > gap * 5.3f) continue;
                    float slope = (right[1] - left[1]) / (float) (right[0] - left[0]);
                    if (Math.abs(slope) > .22f
                            || Math.abs(left[1] + slope * (middle[0] - left[0]) - middle[1])
                                    > gap * .19f) continue;
                    if (wideMergedBeamMembership(
                            gray, width, height, fragment, members, left, right, slope, gap))
                        return middleShaft;
                }
            }
        }
        return null;
    }

    static List<WideMergedRailShaft> wideMergedDyadShafts(
            byte[] gray, int width, int height, Component fragment,
            List<Component> heads, float gap, float minimumDrop) {
        var nearby = new ArrayList<Component>();
        var traces = new ArrayList<int[]>();
        for (var head : heads) {
            if (Math.abs(head.centerX() - fragment.centerX()) > gap * 3.7f
                    || fragment.centerY() - head.centerY() < gap * minimumDrop
                    || fragment.centerY() - head.centerY() > gap * 8.5f
                    || !filledBeamEndpointCore(gray, width, height, head, gap)) continue;
            int[] stem = attachedRawStem(gray, width, height, head, gap, 2, 170);
            if (stem == null
                    || stem[2] != 1
                    || stem[1] - fragment.centerY() < gap * .32f
                    || stem[1] - fragment.centerY() > gap * 1.5f) continue;
            nearby.add(head);
            traces.add(stem);
            if (nearby.size() > 16) return List.of();
        }
        var shafts = new ArrayList<WideMergedRailShaft>();
        for (int i = 0; i < nearby.size(); i++) {
            var lower = nearby.get(i);
            int[] stem = traces.get(i);
            for (int j = 0; j < nearby.size(); j++) {
                var upper = nearby.get(j);
                int[] other = traces.get(j);
                float octave = lower.centerY() - upper.centerY();
                if (octave < gap * 3.06f
                        || octave > gap * 3.85f
                        || Math.abs(lower.centerX() - upper.centerX()) > gap * .30f
                        || Math.abs(stem[0] - other[0]) > gap * .15f
                        || Math.abs(stem[1] - other[1]) > gap * .15f) continue;
                if (shafts.stream().noneMatch(v -> Math.abs(v.trace()[0] - other[0]) <= gap * .15f))
                    shafts.add(new WideMergedRailShaft(other, upper, lower));
                break;
            }
        }
        return shafts;
    }

    private static boolean wideMergedBeamMembership(
            byte[] gray,
            int width,
            int height,
            Component fragment,
            int[] members,
            int[] left,
            int[] right,
            float slope,
            float gap) {
        int margin = Math.round(gap * .25f);
        int first = left[0] + margin, last = right[0] - margin;
        int near = Math.round(gap * .31f), far = Math.round(gap * 1.08f);
        if (!continuousBeamRail(gray, width, height, left, slope, first, last, near)
                || !continuousBeamRail(gray, width, height, left, slope, first, last, far)
                || !wideMergedBeamSeam(
                        gray, width, height, left, slope, first, fragment.minX() - 1, gap)
                || !wideMergedBeamSeam(
                        gray, width, height, left, slope, fragment.maxX() + 1, last, gap))
            return false;
        for (int member : members) {
            int x = member % width, y = member / width;
            float depth = left[1] + slope * (x - left[0]) - y;
            if (depth < near - gap * .16f
                    || depth > far + gap * .18f
                    || (gray[member] & 255) >= 155) return false;
        }
        return true;
    }

    private static boolean wideMergedBeamSeam(
            byte[] gray,
            int width,
            int height,
            int[] beam,
            float slope,
            int first,
            int last,
            float gap) {
        int run = 0;
        for (int x = first; x <= last; x++) {
            int y = Math.round(beam[1] + slope * (x - beam[0]));
            boolean clear = false;
            for (int depth = Math.round(gap * .53f); depth <= Math.round(gap * .9f); depth++) {
                int row = y - beam[2] * depth;
                if (row < 0 || row >= height) return false;
                if ((gray[row * width + x] & 255) >= 168) clear = true;
            }
            run = clear ? run + 1 : 0;
            if (run >= Math.round(gap * .48f)) return true;
        }
        return false;
    }

    private static boolean denseDyadMaskOnBothPlanes(
            byte[] labels, byte[] gray, byte[] original, int width, int height,
            Component fragment, List<Component> heads, float gap, int[] reversed) {
        if (original == null || original.length != gray.length
                || !borrowedDenseDyadBeamMask(
                        labels, gray, width, height, fragment, heads, gap, reversed, true))
            return false;
        if (original == gray) return true;
        int[] originalStem = attachedRawStem(original, width, height, fragment, gap, 2, 170);
        return originalStem != null && borrowedDenseDyadBeamMask(
                labels, original, width, height, fragment, heads, gap, originalStem, true);
    }

    private static boolean withinDenseRailMask(Component fragment, float gap, boolean wide) {
        float area = wide ? 1.12f : .68f;
        float width = wide ? 1.72f : 1.45f;
        float height = wide ? .85f : .70f;
        return fragment.area() <= gap * gap * area
                && fragment.maxX() - fragment.minX() + 1 <= gap * width
                && fragment.maxY() - fragment.minY() + 1 <= gap * height;
    }

    /**
     * A head-shaped mask at the foot of a lower beam can trace backward up a real
     * dyad shaft. The mask must lie inside both rails between three owned shafts.
     */
    private static boolean borrowedDenseDyadBeamMask(
            byte[] labels, byte[] gray, int width, int height, Component fragment,
            List<Component> heads, float gap, int[] borrowed, boolean wide) {
        if (borrowed[2] != -1 || borrowed[0] < fragment.minX() || borrowed[0] > fragment.maxX()
                || fragment.centerY() - borrowed[1] < gap * 4
                || !withinDenseRailMask(fragment, gap, wide)
                || filledBeamEndpointCore(gray, width, height, fragment, gap)) return false;
        List<int[]> shafts = new ArrayList<>();
        for (Component head : heads) {
            if (head == fragment || Math.abs(head.centerX() - fragment.centerX()) > gap * 4
                    || fragment.centerY() - head.centerY() < gap * 2.1f
                    || fragment.centerY() - head.centerY() > gap * 8
                    || !filledBeamEndpointCore(gray, width, height, head, gap)) continue;
            int[] stem = attachedRawStem(gray, width, height, head, gap, 2, 170);
            if (stem == null || stem[2] != 1 || stem[1] - head.centerY() < gap * 3.2f
                    || Math.abs(stem[1] - fragment.centerY()) > gap * 1.2f) continue;
            if (shafts.stream().noneMatch(other -> java.util.Arrays.equals(other, stem)))
                shafts.add(stem);
        }
        if (shafts.size() < 3 || shafts.size() > 12) return false;
        int[] members = completeHeadMembers(labels, width, height, fragment);
        if (members == null) return false;
        for (int[] middle : shafts) {
            if (Math.abs(middle[0] - borrowed[0]) > Math.round(gap * .15f)) continue;
            for (int[] left : shafts) {
                if (left[0] > fragment.minX() - gap * .7f || middle[0] - left[0] < gap * 1.45f)
                    continue;
                for (int[] right : shafts) {
                    if (right[0] < fragment.maxX() + gap || right[0] - middle[0] < gap * 1.45f
                            || right[0] - left[0] > gap * 5) continue;
                    float slope = (right[1] - left[1]) / (float) (right[0] - left[0]);
                    if (Math.abs(slope) > .25f
                            || Math.abs(middle[1] - left[1] - slope * (middle[0] - left[0])) > gap * .18f)
                        continue;
                    if (denseDyadRailMembership(gray, width, height, members, fragment, left, right,
                            slope, gap, wide ? 1.14f : 1.08f)) return true;
                }
            }
        }
        return false;
    }

    private static boolean denseDyadRailMembership(
            byte[] gray, int width, int height, int[] members, Component fragment,
            int[] left, int[] right, float slope, float gap, float maximumDepth) {
        int margin=Math.round(gap * .25f);
        int first=left[0]+margin, end=right[0]-margin;
        int near=Math.round(gap * .22f), far=Math.round(gap * .90f);
        if (!continuousBeamRail(gray, width, height, left, slope, first, end, near)
                || !continuousBeamRail(gray, width, height, left, slope, first, end, far))
            return false;
        int seam=Math.round((near+far)*.5f), open=0;
        for (int x=fragment.maxX()+1; x<=end; x++) {
            int tip=Math.round(left[1] + slope * (x-left[0]));
            if (!beamCore(gray, width, height, x, tip-seam, 0)) open++;
        }
        if (open < gap * .75f) return false;
        for (int member : members) {
            int x=member%width, y=member/width;
            float depth=left[1]+slope*(x-left[0])-y;
            if (depth < 0 || depth > gap*maximumDepth || (gray[member]&255)>=155) return false;
        }
        return true;
    }

    /** Two open beam rails can own every pixel of the masked head around a borrowed chord shaft. */
    private static boolean ownedBeamCorridor(
            byte[] labels, byte[] gray, int width, int height, Component fragment,
            List<Component> heads, float gap, int[] borrowed) {
        // Three independently filled chord endpoints own the same beam group. The middle
        // shaft crosses the fragment at the column falsely traced in the opposite direction.
        List<int[]> shafts = new ArrayList<>();
        for (Component head : heads) {
            if (head == fragment
                    || Math.abs(head.centerX() - fragment.centerX()) > gap * 6
                    || Math.abs(head.centerY() - fragment.centerY()) < gap * 2
                    || Math.abs(head.centerY() - fragment.centerY()) > gap * 6
                    || !filledBeamEndpointCore(gray, width, height, head, gap)) continue;
            int[] stem = attachedRawStem(gray, width, height, head, gap, 2, 170);
            if (stem == null || stem[2] == borrowed[2]
                    || Math.abs(stem[1] - head.centerY()) < gap * 3.4f
                    || Math.abs(stem[1] - fragment.centerY()) > gap * 1.6f
                    || (stem[1] - head.centerY()) * stem[2] < gap * 3.4f
                    || fragment.centerX() < stem[0] - gap * 6
                    || fragment.centerX() > stem[0] + gap * 6) continue;
            if (shafts.stream().noneMatch(existing -> java.util.Arrays.equals(existing, stem)))
                shafts.add(stem);
        }
        if (shafts.size() < 3 || shafts.size() > 18) return false;
        int[] members = completeHeadMembers(labels, width, height, fragment);
        if (members == null) return false;
        for (int[] middle : shafts) {
            if (Math.abs(middle[0] - borrowed[0]) > 2
                    || middle[0] < fragment.minX() - 2 || middle[0] > fragment.maxX() + 2) continue;
            for (int[] left : shafts) {
                if (left[0] >= fragment.minX() - gap || middle[0] - left[0] < gap * 1.5f)
                    continue;
                for (int[] right : shafts) {
                    if (right[0] <= fragment.maxX() + gap || right[0] - middle[0] < gap * 1.5f
                            || right[0] - left[0] > gap * 8) continue;
                    float slope = (right[1] - left[1]) / (float) (right[0] - left[0]);
                    float middleY = left[1] + slope * (middle[0] - left[0]);
                    if (Math.abs(slope) > .3f || Math.abs(middle[1] - middleY) > gap * .33f)
                        continue;
                    if (completeTwoRailCorridor(gray, width, height, fragment, members,
                            gap, left, right, slope)) return true;
                }
            }
        }
        return false;
    }

    private static boolean completeTwoRailCorridor(
            byte[] gray, int width, int height, Component fragment, int[] members, float gap,
            int[] left, int[] right, float slope) {
        int direction = left[2], near = Math.round(gap * .29f),
                far = near + Math.round(gap * .65f);
        int margin = Math.max(3, Math.round(gap * .24f));
        int leftStart = left[0] + margin, rightEnd = right[0] - margin;
        float[] first = openRailFlank(gray, width, height, gap, left, slope, near, far,
                leftStart, fragment.minX() - 1);
        float[] last = openRailFlank(gray, width, height, gap, left, slope, near, far,
                fragment.maxX() + 1, rightEnd);
        if (first == null || last == null || Math.abs(first[0] - last[0]) > 2
                || Math.abs(first[1] - last[1]) > 2) return false;
        // Constrain the whole component, within the independently measured
        // band envelopes. Every admitted member is also actual foreground in the beam ink.
        float outerNear = Math.min(first[0], last[0]) + 1,
                outerFar = Math.max(first[1], last[1]) - .75f;
        for (int pixel : members) {
            int x = pixel % width, y = pixel / width;
            float tip = left[1] + slope * (x - left[0]);
            float distance = (tip - y) * direction;
            if (distance < outerNear || distance > outerFar || (gray[pixel] & 255) >= 155)
                return false;
        }
        // Two dark cores must continue through the candidate's entire span.
        for (int x = fragment.minX(); x <= fragment.maxX(); x++) {
            int tip = Math.round(left[1] + slope * (x - left[0]));
            if (!beamCore(gray, width, height, x, tip - direction * near, 1)
                    || !beamCore(gray, width, height, x, tip - direction * far, 1)) return false;
        }
        return true;
    }

    /** Median outer edge of each of two separated rails in one observed flank. */
    private static float[] openRailFlank(
            byte[] gray, int width, int height, float gap, int[] left, float slope,
            int near, int far, int start, int end) {
        int widthInColumns = end - start + 1;
        if (widthInColumns < gap * .8f) return null;
        float[] nearEdges = new float[widthInColumns], farEdges = new float[widthInColumns];
        int count = 0;
        int direction = left[2], limit = Math.round(gap * .74f);
        int minThickness = Math.max(2, Math.round(gap * .22f));
        for (int x = start; x <= end; x++) {
            float tip = left[1] + slope * (x - left[0]);
            int roundedTip = Math.round(tip);
            int nearY = roundedTip - direction * near, farY = roundedTip - direction * far;
            if (!beamCore(gray, width, height, x, nearY, 1)
                    || !beamCore(gray, width, height, x, farY, 1)) continue;
            int nearOuter = railOffsetEdge(gray, width, height, x, roundedTip,
                    direction, near, -1, limit);
            int nearInner = railOffsetEdge(gray, width, height, x, roundedTip,
                    direction, near, 1, limit);
            int farInner = railOffsetEdge(gray, width, height, x, roundedTip,
                    direction, far, -1, limit);
            int farOuter = railOffsetEdge(gray, width, height, x, roundedTip,
                    direction, far, 1, limit);
            int seam = farInner - nearInner - 1;
            int nearThickness = nearInner - nearOuter + 1, farThickness = farOuter - farInner + 1;
            if (seam < 1 || seam > gap * .32f
                    || nearThickness < minThickness || nearThickness > limit
                    || farThickness < minThickness || farThickness > limit) continue;
            float delta = (tip - roundedTip) * direction;
            nearEdges[count] = nearOuter + delta;
            farEdges[count++] = farOuter + delta;
        }
        if (count < gap * .65f || count < widthInColumns * .58f) return null;
        java.util.Arrays.sort(nearEdges, 0, count);
        java.util.Arrays.sort(farEdges, 0, count);
        return new float[] {nearEdges[count / 2], farEdges[count / 2]};
    }

    private static int railOffsetEdge(
            byte[] gray, int width, int height, int x, int tip, int direction, int seed,
            int step, int limit) {
        int offset = seed;
        for (int i = 0; i <= limit; i++) {
            int y = tip - direction * (offset + step);
            if (y < 0 || y >= height || (gray[y * width + x] & 255) >= 165) break;
            offset += step;
        }
        return offset;
    }

    /** Two shafted beam columns and the upstream open channel own a fused terminal strip. */
    static List<Component> fusedSecondaryBeamHeads(
            byte[] labels,
            byte[] gray,
            byte[] source,
            int width,
            int height,
            List<Component> heads,
            List<Staff> staffs) {
        if (gray == null || source == null) return List.of();
        var rejected = new ArrayList<Component>();
        for (var fragment : heads) {
            var staff = nearestHeadStaff(staffs, fragment.centerY());
            if (staff == null || staff.count != 1) continue;
            float gap = staff.gap;
            int maskWidth = fragment.maxX() - fragment.minX() + 1;
            int maskHeight = fragment.maxY() - fragment.minY() + 1;
            if (gap < 8
                    || gap > 30
                    || maskWidth < gap * .9f
                    || maskWidth > gap * 1.25f
                    || maskHeight < gap * .5f
                    || maskHeight > gap * .85f
                    || fragment.area() < gap * gap * .48f
                    || fragment.area() > gap * gap * .72f
                    || Math.abs(fragment.centerY() - staff.top) > gap * .4f
                    || attachedRawStem(gray, width, height, fragment, gap, 2, 170) != null
                    || attachedRawStem(source, width, height, fragment, gap, 2, 170) != null
                    || HollowHeadEvidence.hasOpenCenter(labels, gray, width, height, fragment, gap)) continue;
            var shafts = new ArrayList<int[]>();
            for (var head : heads) {
                if (head == fragment
                        || head.centerX() < fragment.centerX() - gap * 5.5f
                        || head.centerX() > fragment.centerX() + gap * 1.75f
                        || head.centerY() - fragment.centerY() < gap * 2.0f
                        || head.centerY() - fragment.centerY() > gap * 3.5f
                        || head.area() < gap * gap * 1.03f
                        || nearestHeadStaff(staffs, head.centerY()) != staff
                        || HollowHeadEvidence.hasOpenCenter(labels, gray, width, height, head, gap)) continue;
                var shaft = attachedRawStem(gray, width, height, head, gap, 2, 170);
                if (shaft != null
                        && shaft[2] == -1
                        && head.centerY() - shaft[1] >= gap * 2.9f
                        && fragment.centerY() - shaft[1] >= gap * .45f
                        && fragment.centerY() - shaft[1] <= gap * 1.15f) shafts.add(shaft);
            }
            if (shafts.size() != 3) continue;
            shafts.sort(Comparator.comparingInt(shaft -> shaft[0]));
            var first = shafts.get(0);
            var middle = shafts.get(1);
            var last = shafts.get(2);
            int endpointCores = 0;
            for (var head : heads) {
                if (head.centerY() - fragment.centerY() < gap * 2
                        || head.centerY() - fragment.centerY() > gap * 3.5f
                        || !(Math.abs(head.centerX() - (first[0] - gap * .53f)) < gap * .31f
                                || Math.abs(head.centerX() - (last[0] - gap * .53f)) < gap * .31f)
                        || nearestHeadStaff(staffs, head.centerY()) != staff)
                    continue;
                if (filledBeamEndpointCore(gray, width, height, head, gap)
                        && filledBeamEndpointCore(source, width, height, head, gap))
                    endpointCores++;
            }
            if (endpointCores != 2) continue;
            if (middle[0] - first[0] < gap * 1.9f
                    || middle[0] - first[0] > gap * 3.7f
                    || last[0] - middle[0] < gap * 2.4f
                    || last[0] - middle[0] > gap * 3.9f
                    || fragment.minX() - middle[0] < gap
                    || last[0] - fragment.maxX() < gap * .45f) continue;
            int[] members = completeHeadMembers(labels, width, height, fragment);
            if (members != null
                    && fusedSecondaryBeamOwns(
                            gray, width, height, gap, members, first, middle, last)
                    && fusedSecondaryBeamOwns(
                            source, width, height, gap, members, first, middle, last))
                rejected.add(fragment);
        }
        return rejected;
    }

    private static boolean fusedSecondaryBeamOwns(
            byte[] gray, int width, int height, float gap, int[] mask, int[] a, int[] b, int[] c) {
        float slope = (c[1] - a[1]) / (float) (c[0] - a[0]);
        if (Math.abs(slope) > .2f || Math.abs(b[1] - a[1] - slope * (b[0] - a[0])) > gap * .13f)
            return false;
        int margin = Math.round(gap * .38f);
        int upper = Math.round(gap * .27f), lower = Math.round(gap * .99f);
        for (int[] interval :
                new int[][] {{a[0] + margin, b[0] - margin}, {b[0] + margin, c[0] - margin}})
            if (!continuousBeamRail(gray, width, height, a, slope, interval[0], interval[1], upper)
                    || !continuousBeamRail(
                            gray, width, height, a, slope, interval[0], interval[1], lower))
                return false;
        int openColumns = 0;
        for (int x = a[0] + margin; x <= b[0] - margin; x++) {
            int y = Math.round(a[1] + slope * (x - a[0]) + gap * .67f);
            if ((gray[y * width + x] & 255) > 185) openColumns++;
        }
        if (openColumns < gap * .8f) return false;
        for (int pixel : mask) {
            int x = pixel % width, y = pixel / width;
            float offset = y - (a[1] + slope * (x - a[0]));
            if (offset < gap * .28f || offset > gap * 1.19f || (gray[pixel] & 255) >= 155)
                return false;
            if (!beamCore(gray, width, height, x, y, 1)) return false;
        }
        return true;
    }

    /** A filled pair of rails can lend its middle downstroke to a false note mask. */
    static List<Component> borrowedInnerDoubleRailHeads(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            List<Component> heads, List<Staff> staffs) {
        if (gray == null || source == null || gray.length != source.length) return List.of();
        var rejected = new ArrayList<Component>();
        for (var mask : heads) {
            Staff staff = nearestHeadStaff(staffs, mask.centerY());
            if (staff == null || staff.count != 1) continue;
            float gap = staff.gap;
            int across = mask.maxX() - mask.minX() + 1, depth = mask.maxY() - mask.minY() + 1;
            if (gap < 10 || across < gap * .8f || across > gap * 1.16f
                    || depth < gap || depth > gap * 1.35f
                    || mask.area() < gap * gap * .52f || mask.area() > gap * gap * .9f
                    || filledBeamEndpointCore(source, width, height, mask, gap)) continue;
            int[] reverse = attachedRawStem(gray, width, height, mask, gap, 2, 170);
            if (reverse == null || reverse[2] != -1
                    || reverse[0] < mask.centerX() || reverse[0] > mask.maxX()
                    || mask.centerY() - reverse[1] < gap * 3.5f
                    || mask.centerY() - reverse[1] > gap * 4.9f
                    || !java.util.Arrays.equals(reverse,
                            attachedRawStem(source, width, height, mask, gap, 2, 170)))
                continue;

            int[][] shafts = new int[3][];
            boolean ambiguous = false;
            for (var head : heads) {
                if (head == mask || Math.abs(head.centerX() - mask.centerX()) > gap * 3.4f
                        || mask.centerY() - head.centerY() < gap * 2.55f
                        || mask.centerY() - head.centerY() > gap * 5.7f
                        || nearestHeadStaff(staffs, head.centerY()) != staff
                        || !filledBeamEndpointCore(source, width, height, head, gap)) continue;
                int[] shaft = attachedRawStem(gray, width, height, head, gap, 2, 170);
                if (shaft == null || shaft[2] != 1 || shaft[1] - head.centerY() < gap * 3.4f
                        || Math.abs(shaft[1] - mask.centerY()) > gap * 1.45f
                        || !java.util.Arrays.equals(shaft,
                                attachedRawStem(source, width, height, head, gap, 2, 170)))
                    continue;
                int dx = shaft[0] - reverse[0];
                int role;
                if (Math.abs(dx) <= 2 && Math.abs(reverse[1] - head.centerY()) <= gap * .35f) {
                    role = 1;
                } else if (dx >= gap * 1.45f && dx <= gap * 2.35f) {
                    role = 2;
                } else if (-dx >= gap * 1.45f && -dx <= gap * 2.35f) {
                    role = 0;
                } else continue;
                if (shafts[role] != null) {
                    ambiguous = true;
                    break;
                }
                shafts[role] = shaft;
            }
            if (ambiguous || shafts[0] == null || shafts[1] == null || shafts[2] == null)
                continue;
            int[] left = shafts[0], middle = shafts[1], right = shafts[2];
            float slope = (right[1] - left[1]) / (float) (right[0] - left[0]);
            if (Math.abs(slope) > .28f
                    || Math.abs(middle[1] - left[1] - slope * (middle[0] - left[0])) > gap * .45f)
                continue;
            int[] pixels = completeHeadMembers(labels, width, height, mask);
            if (pixels != null && matchesBorrowedInnerRails(
                    gray, source, width, height, mask, pixels, left, right, slope, gap))
                rejected.add(mask);
        }
        return rejected;
    }

    private static boolean matchesBorrowedInnerRails(
            byte[] gray, byte[] source, int width, int height, Component mask,
            int[] pixels, int[] left, int[] right, float slope, float gap) {
        int margin = Math.max(3, Math.round(gap * .28f));
        int first = left[0] + margin, last = right[0] - margin;
        if (mask.minX() - first < gap * .55f || last - mask.maxX() < gap * .55f) return false;
        float minDepth = Float.POSITIVE_INFINITY, maxDepth = Float.NEGATIVE_INFINITY;
        int dark = 0;
        for (int pixel : pixels) {
            int x = pixel % width, y = pixel / width;
            float depth = left[1] + slope * (x - left[0]) - y;
            minDepth = Math.min(minDepth, depth);
            maxDepth = Math.max(maxDepth, depth);
            if ((gray[pixel] & 255) < 185 && (source[pixel] & 255) < 185) dark++;
        }
        if (dark < pixels.length * .97f) return false;

        // Separated ink rails must run through both neighboring intervals. The mask may
        // bridge their seam only next to the shaft, with visible paper on both sides.
        for (int near = Math.round(gap * .22f); near <= Math.round(gap * .45f); near++) {
            if (!continuousBeamRail(gray, width, height, left, slope, first, last, near)
                    || !continuousBeamRail(source, width, height, left, slope, first, last, near))
                continue;
            for (int step = Math.round(gap * .62f); step <= Math.round(gap * .92f); step++) {
                int far = near + step;
                if (minDepth < near - gap * .30f || maxDepth > far + gap * .38f
                        || !continuousBeamRail(gray, width, height, left, slope, first, last, far)
                        || !continuousBeamRail(source, width, height, left, slope, first, last, far))
                    continue;
                int seam = (near + far) / 2;
                int clearLeft = 0, clearRight = 0;
                for (int x = first; x <= last; x++) {
                    if (x >= mask.minX() && x <= mask.maxX()) continue;
                    int y = Math.round(left[1] + slope * (x - left[0])) - seam;
                    if (y < 1 || y >= height - 1) return false;
                    if ((gray[y * width + x] & 255) < 185 || (source[y * width + x] & 255) < 185)
                        continue;
                    if (x < mask.minX()) clearLeft++;
                    else clearRight++;
                }
                if (clearLeft >= gap * .45f && clearRight >= gap * .45f
                        && clearLeft >= (mask.minX() - first) * .55f
                        && clearRight >= (last - mask.maxX()) * .55f) return true;
            }
        }
        return false;
    }

    static boolean coveredBeamMask(
            byte[] gray, int width, int height, Component fragment, List<Component> heads, float gap, int[] borrowedShaft) {
        for (Component owner : heads) {
            if (Math.abs(owner.centerX() - fragment.centerX()) > gap * 2
                    || Math.abs(owner.centerY() - fragment.centerY()) < Math.floor(gap * 3)
                    || Math.abs(owner.centerY() - fragment.centerY()) > gap * 6
                    || !filledBeamEndpointCore(gray, width, height, owner, gap)) continue;
            int[] shaft = attachedRawStem(gray, width, height, owner, gap, 2, 170);
            if (shaft == null || Math.abs(shaft[1] - fragment.centerY()) > gap * 1.7f) continue;
            for (Component peer : heads) {
                float separation = Math.abs(peer.centerX() - owner.centerX());
                if (separation < gap * 2 || separation > gap * 4.7f
                        || Math.abs(peer.centerY() - owner.centerY()) > gap * .9f
                        || !filledBeamEndpointCore(gray, width, height, peer, gap)) continue;
                int[] other = attachedRawStem(gray, width, height, peer, gap, 2, 170);
                if (other == null || other[2] != shaft[2]
                        || Math.abs(other[1] - peer.centerY()) < gap * 3.5f) continue;
                int start = Math.min(shaft[0], other[0]), end = Math.max(shaft[0], other[0]);
                if (fragment.centerX() <= start || fragment.centerX() >= end) continue;
                if (borrowedShaft != null && (borrowedShaft[2] == shaft[2]
                        || Math.min(Math.abs(borrowedShaft[0] - start),
                                Math.abs(borrowedShaft[0] - end)) > 2)) continue;
                float slope = (other[1] - shaft[1]) / (float) (other[0] - shaft[0]);
                if (Math.abs(slope) > .3f) continue;
                float tip = shaft[1] + slope * (fragment.centerX() - shaft[0]);
                float depth = (tip - fragment.centerY()) * shaft[2];
                if (depth < gap * .45f || depth > gap * 1.7f) continue;
                int margin = Math.round(gap * .28f);
                for (int first = Math.round(gap * .25f); first <= Math.round(gap * .45f); first++) {
                    int second = first + Math.round(gap * .75f);
                    if (!continuousBeamRail(gray, width, height, shaft, slope,
                            start + margin, end - margin, first)
                            || !continuousBeamRail(gray, width, height, shaft, slope,
                                    start + margin, end - margin, second)) continue;
                    int seam = (first + second) / 2, open = 0;
                    for (int x = start + margin; x <= end - margin; x++) {
                        int row = Math.round(shaft[1] + slope * (x - shaft[0])) - shaft[2] * seam;
                        if (!beamCore(gray, width, height, x, row, 1)) open++;
                    }
                    if (open < (end - start) * .2f) continue;
                    int near = Math.abs(fragment.centerX() - shaft[0])
                            <= Math.abs(fragment.centerX() - other[0]) ? shaft[0] : other[0];
                    if (depth <= gap * 1.1f) return true;
                    if (Math.abs(fragment.centerX() - near) > gap * .58f) continue;
                    int center = Math.round(fragment.centerX());
                    boolean joined = true;
                    for (int x = Math.min(center, near); x <= Math.max(center, near); x++)
                        joined &= beamCore(gray, width, height, x,
                                Math.round(fragment.centerY() + slope * (x - fragment.centerX())), 1);
                    if (joined) return true;
                }
            }
        }
        return false;
    }

    // An F-clef may lose the descending curl to a stem label and donate
    // its cap or second dot to the notehead channel.
    private static boolean compactGlyphFragment(byte[] gray, int w, int h, Component mark, Staff staff) {
        float g = staff.pitchGap;
        int x = Math.round(mark.centerX()), y = Math.round(mark.centerY());
        float fromTop = (mark.centerY() - staff.pitchBottom) / g + 4;
        if (staff.count != 2 || g < 12 || g > 28 || mark.area() > g * g * .40f
                || mark.maxY() - mark.minY() > g * .68f || x < 3 * g || x + 2.5f * g >= w
                || y < 2 * g || y + 3 * g >= h || fromTop < .35f || fromTop > 1.9f) return false;
        // Sixteenth-rest hook. Both spurs join a diagonal, with clear paper on the right.
        if (fromTop > 1.55f && mark.area() < g * g * .24f
                && compactInk(gray, w, x, y, g, -.43f, .95f, .13f) > 65
                && compactInk(gray, w, x, y, g, -.60f, 1.70f, .13f) > 35
                && compactInk(gray, w, x, y, g, -.52f, .08f, .13f) > 40
                && compactInk(gray, w, x, y, g, .1f, .70f, .15f) < 10) return true;
        if (fromTop < 1.14f) {
            for (int dx = Math.round(g * 1.4f); dx <= g * 1.86f; dx++)
                for (int dy = Math.round(-g * .26f); dy <= g * .22f; dy++)
                    if (compactDotPair(gray, w, x + dx, y + dy, g)
                            || compactDotPair(gray, w, x + dx, y + dy, g * .92f)) return true;
            return false;
        }
        return compactDotPair(gray, w, x, y - Math.round(g), g);
    }

    private static boolean compactDotPair(byte[] gray, int w, int x, int y, float g) {
        return compactInk(gray, w, x, y, g, 0, 0, .10f) >= 55
                && compactInk(gray, w, x, y, g, 0, .97f, .10f) >= 55
                && compactInk(gray, w, x, y, g, -.36f, .06f, .06f) < 20
                && compactInk(gray, w, x, y, g, .40f, .03f, .10f) < 15
                && compactInk(gray, w, x, y, g, .40f, .96f, .10f) < 15
                && compactInk(gray, w, x, y, g, 0, 1.87f, .12f) < 15
                && compactInk(gray, w, x, y, g, -.82f, .97f, .25f) > 14
                && compactInk(gray, w, x, y, g, -.84f, 1.68f, .32f) > 12
                && compactInk(gray, w, x, y, g, -1.42f, .91f, .10f) < 15
                && compactInk(gray, w, x, y, g, -1.65f, .12f, .25f) > 22;
    }
}
