// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

final class RailJunctionHeads {
    private RailJunctionHeads() {}

    /** Two printed rails own small semantic islands at or between independently proved upstems. */
    static List<Component> thickGrandStaffRailHeads(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            List<Component> heads, List<Staff> staffs) {
        if (gray == null || raw == null || raw.length != gray.length || heads.size() > 2400)
            return List.of();
        var result = new ArrayList<Component>();
        for (var staff : staffs) {
            float gap = staff.gap;
            if (staff.count != 2 || gap < 12 || gap > 28) continue;
            var members = heads.stream().filter(h -> StaffHeadAssignment.nearestHeadStaff(staffs, h.centerY()) == staff).toList();
            var owners = new ArrayList<RailHeadOwner>();
            for (var head : members) {
                if (head.area() < gap * gap * .90f
                        || !OpposedBeamEvidence.filledBeamEndpointCore(gray, width, height, head, gap)
                        || !OpposedBeamEvidence.filledBeamEndpointCore(raw, width, height, head, gap)) continue;
                var shaft = attachedRawStem(gray, width, height, head, gap, 2, 170);
                if (shaft != null && shaft[2] == -1 && head.centerY() - shaft[1] >= gap * 2.8f
                        && Arrays.equals(shaft, attachedRawStem(raw, width, height, head, gap, 2, 170)))
                    owners.add(new RailHeadOwner(head, shaft));
            }
            owners.sort(Comparator.comparingInt(owner -> owner.shaft[0]));
            for (int index = 1; index < owners.size(); index++) {
                var left = owners.get(index - 1);
                var right = owners.get(index);
                int span = right.shaft[0] - left.shaft[0];
                if (span < gap * 1.5f || span > gap * 3.6f) continue;
                float slope = (right.shaft[1] - left.shaft[1]) / (float) span;
                if (Math.abs(slope) > .58f) continue;
                var possible = new ArrayList<Component>();
                for (var head : members) {
                    if (head.minX() >= left.shaft[0] - gap * .38f
                            && head.maxX() <= right.shaft[0] + gap * .38f
                            && head.maxY() + gap * .28f < Math.min(left.head.minY(), right.head.minY())
                            && head.area() <= gap * gap * 1.05f
                            && head.maxY() - head.minY() + 1 <= gap * 1.3f
                            && head.centerY() >= railAxis(left.shaft, slope, Math.round(head.centerX())) - gap * .18f
                            && head.centerY() <= railAxis(left.shaft, slope, Math.round(head.centerX())) + gap * 2.3f)
                        possible.add(head);
                }
                if (possible.isEmpty()) continue;
                var bands = thickPairedRailBands(gray, raw, width, height, left.shaft, right.shaft, slope, gap);
                boolean crossedStaffRule = bands.isEmpty();
                if (crossedStaffRule) bands = pairedRailBandsAcrossStaffRule(gray, raw, width, height,
                        staff, owners, index, slope);
                if (bands.size() != 2) continue;
                for (var head : possible) {
                    var borrowed = attachedRawStem(gray, width, height, head, gap, 2, 170);
                    if (!Arrays.equals(borrowed, attachedRawStem(raw, width, height, head, gap, 2, 170))
                            || borrowed != null && (borrowed[2] != 1
                                    || !returnsToRailHead(borrowed, left, gap)
                                            && !returnsToRailHead(borrowed, right, gap))) continue;
                    if (crossedStaffRule && borrowed == null) continue;
                    if (railBandsOwnHead(labels, gray, raw, width, head, left.shaft, right.shaft, slope, bands, gap))
                        result.add(head);
                }
            }
        }
        return result;
    }

    /** A real staff rule can close one paper seam while the same two rails separate next to it. */
    private static List<BeamInkBand> pairedRailBandsAcrossStaffRule(byte[] gray, byte[] raw,
            int width, int height, Staff staff, List<RailHeadOwner> owners, int index, float slope) {
        if (staff.pitchTrack == null) return List.of();
        int[] left = owners.get(index - 1).shaft, right = owners.get(index).shaft;
        float gap = staff.gap;
        int inset = Math.round(gap * .24f), first = left[0] + inset, last = right[0] - inset;
        int reach = Math.round(gap * 4.7f);
        float witnessLeft = left[0] - reach, witnessRight = right[0] + reach;
        float[] rulesLeft = null, rulesRight = null;
        for (int nearby : new int[] {index + 1, index - 1}) {
            if (nearby <= 0 || nearby >= owners.size()) continue;
            int[] a = owners.get(nearby - 1).shaft, b = owners.get(nearby).shaft;
            int span = b[0] - a[0];
            if (span < gap * 1.5f || span > gap * 3.6f) continue;
            float nearbySlope = (b[1] - a[1]) / (float) span;
            if (Math.abs(nearbySlope - slope) > .15f) continue;
            var rails = thickPairedRailBands(gray, raw, width, height, a, b, nearbySlope, gap);
            if (rails.size() != 2 || !retainsRailCenters(gray, raw, width, height,
                            left, slope, rails, first, last)) continue;
            if (rulesLeft == null) {
                rulesLeft = sourceRulesAt(gray, raw, width, height, staff, witnessLeft);
                rulesRight = sourceRulesAt(gray, raw, width, height, staff, witnessRight);
                if (rulesLeft == null || rulesRight == null || Math.abs(rulesLeft[1] - rulesRight[1]) > .5f)
                    return List.of();
            }
            if (staffRuleBridgesRailSeam(gray, raw, width, height, left, slope, rails, first, last,
                            witnessLeft, witnessRight, rulesLeft, rulesRight)) return rails;
        }
        return List.of();
    }

    private static float[] sourceRulesAt(byte[] gray, byte[] raw, int width, int height, Staff staff, float x) {
        if (x < 0 || x >= width) return null;
        var frame = EnsembleKeySignatures.headerPrintedFrame(staff, x);
        float[] source = PrintedDirectionStaff.printedRules(raw, width, height, x, frame.bottom, Math.round(frame.gap));
        if (source == null || raw == gray) return source;
        float[] decoder = PrintedDirectionStaff.printedRules(gray, width, height, x, frame.bottom, Math.round(frame.gap));
        return decoder != null && Math.abs(source[0] - decoder[0]) <= 1
                && Math.abs(source[1] - decoder[1]) <= .5f ? source : null;
    }

    private static boolean retainsRailCenters(byte[] gray, byte[] raw, int width, int height,
            int[] left, float slope, List<BeamInkBand> rails, int first, int last) {
        for (var rail : rails) {
            int depth = (rail.top() + rail.bottom()) / 2, ink = 0;
            for (int x = first; x <= last; x++) {
                int y = railAxis(left, slope, x) + depth;
                if (y < 0 || y >= height) return false;
                int at = y * width + x;
                if ((gray[at] & 255) < 165 && (raw[at] & 255) < 165) ink++;
            }
            if (ink < (last - first + 1) * .90f) return false;
        }
        return true;
    }

    private static boolean staffRuleBridgesRailSeam(byte[] gray, byte[] raw, int width, int height,
            int[] left, float slope, List<BeamInkBand> rails, int first, int last,
            float witnessLeft, float witnessRight, float[] rulesLeft, float[] rulesRight) {
        int cells = last - first + 1;
        for (int depth = rails.get(0).bottom() + 1; depth < rails.get(1).top(); depth++) {
            int paper = 0;
            int[] onRule = new int[5];
            for (int x = first; x <= last; x++) {
                int y = railAxis(left, slope, x) + depth;
                if (y < 0 || y >= height) return false;
                int at = y * width + x;
                if ((gray[at] & 255) >= 190 && (raw[at] & 255) >= 190) {
                    paper++;
                } else if ((gray[at] & 255) < 165 && (raw[at] & 255) < 165) {
                    float ratio = (x - witnessLeft) / (witnessRight - witnessLeft);
                    float bottom = rulesLeft[0] + ratio * (rulesRight[0] - rulesLeft[0]);
                    float gap = rulesLeft[1] + ratio * (rulesRight[1] - rulesLeft[1]);
                    int line = Math.round((bottom - y) / gap);
                    if (line >= 0 && line < onRule.length && Math.abs(y - (bottom - line * gap)) <= 1.5f)
                        onRule[line]++;
                }
            }
            if (paper < cells * .20f) continue;
            for (int ruled : onRule)
                if (ruled >= cells * .35f && ruled + paper >= cells * .90f) return true;
        }
        return false;
    }

    private record RailHeadOwner(Component head, int[] shaft) {}

    private static boolean returnsToRailHead(int[] borrowed, RailHeadOwner owner, float gap) {
        return Math.abs(borrowed[0] - owner.shaft[0]) <= 2
                && Math.abs(borrowed[1] - owner.head.centerY()) <= gap * .42f;
    }

    static int railAxis(int[] shaft, float slope, int x) {
        return Math.round(shaft[1] + slope * (x - shaft[0]));
    }

    private static List<BeamInkBand> thickPairedRailBands(byte[] gray, byte[] raw, int width, int height,
            int[] left, int[] right, float slope, float gap) {
        return thickPairedRailBands(gray, raw, width, height, left, right, slope, gap, false);
    }

    private static List<BeamInkBand> thickPairedRailBands(byte[] gray, byte[] raw, int width, int height,
            int[] left, int[] right, float slope, float gap, boolean localSeamContrast) {
        int inset = Math.round(gap * .24f);
        int from = left[0] + inset, to = right[0] - inset;
        int limit = Math.round(gap * 2.45f), start = -3;
        var bands = new ArrayList<BeamInkBand>();
        for (int depth = -2; depth <= limit + 1; depth++) {
            int ink = 0;
            if (depth <= limit) for (int x = from; x <= to; x++) {
                int y = railAxis(left, slope, x) + depth;
                if (y < 0 || y >= height) return List.of();
                int pixel = y * width + x;
                if ((gray[pixel] & 255) < 165 && (raw[pixel] & 255) < 165) ink++;
            }
            if (ink >= (to - from + 1) * .90f) {
                if (start == -3) start = depth;
            } else if (start != -3) {
                if (depth - start >= gap * .32f) bands.add(new BeamInkBand(start, depth - 1));
                start = -3;
            }
        }
        if (bands.size() != 2 || bands.get(0).top() > gap * .42f) return List.of();
        int seam = (bands.get(0).bottom() + bands.get(1).top()) / 2;
        int paper = 0;
        int firstCore = (bands.get(0).top() + bands.get(0).bottom()) / 2;
        int lastCore = (bands.get(1).top() + bands.get(1).bottom()) / 2;
        for (int x = from; x <= to; x++) {
            int axis = railAxis(left, slope, x) * width + x;
            int pixel = axis + seam * width;
            if ((gray[pixel] & 255) >= 190 && (raw[pixel] & 255) >= 190
                    || localSeamContrast && brighterInterrailPaper(gray, pixel,
                            axis + firstCore * width, axis + lastCore * width)
                        && brighterInterrailPaper(raw, pixel,
                            axis + firstCore * width, axis + lastCore * width)) paper++;
        }
        return paper >= (to - from + 1) * .55f ? bands : List.of();
    }

    /** Two complete, locally thick rails may coincide with two thinner printed staff rules. */
    static boolean doubleBeamOverPrintedRules(byte[] gray, byte[] original,
            int width, int height, Component head, float staffFloor, float gap, List<Component> heads, MeasureRegion bar) {

        if (!Float.isFinite(staffFloor) || !Float.isFinite(gap) || original == null || gap < 9 || gap > 29
                || !OpposedBeamEvidence.filledBeamEndpointCore(gray, width, height, head, gap)) return false;
        int[] own = attachedRawStem(original, width, height, head, gap);
        if (own == null || own[2] != 1 || own[1] < staffFloor - gap * .45f
                || own[1] > staffFloor + gap * .70f) return false;
        float left = bar.left() * width, right = bar.right() * width;
        for (Component peer : heads) {
            float dx = Math.abs(peer.centerX() - head.centerX());
            if (dx < gap * 1.3f || dx > gap * 3.2f || Math.abs(peer.centerY()-head.centerY()) > gap * 1.4f
                    || peer.centerX() <= left || peer.centerX() >= right
                    || peer.area() < gap * gap * .35f) continue;
            int[] other = attachedRawStem(original, width, height, peer, gap);
            int[] preparedPeer = attachedRawStem(gray, width, height, peer, gap);
            if (other == null || preparedPeer == null || Math.abs(other[0] - preparedPeer[0]) > gap * .18f
                    || other[2] != preparedPeer[2] || Math.abs(other[1] - preparedPeer[1]) > gap) continue;
            if (other == null || other[2] != own[2]) continue;
            int[] a = own[0] < other[0] ? own : other;
            int[] b = a == own ? other : own;
            int span = b[0] - a[0];
            if (span < gap * 1.2f || span > gap * 3.4f
                    || Math.abs(a[1] - b[1]) > gap * .63f) continue;
            int inside = Math.round(gap * .22f), outside = Math.round(gap * .95f);
            if (a[0] - outside < 0 || b[0] + outside >= width) continue;
            float rise = (b[1] - a[1]) / (float) span;
            for (float shift : new float[] {0, -.10f, .10f, -.18f, .18f}) {
                float slope = rise + shift;
                for (float inset : new float[] {1.55f, 1.35f, 1.15f}) {
                    int[] ray = {a[0], a[1] - Math.round(gap * inset), a[2]};
                    var rails = thickPairedRailBands(gray, original, width, height, ray, b, slope, gap, true);
                    if (rails.size() != 2) continue;
                    int terminal = rails.get(1).bottom();
                    if (Math.abs(railAxis(ray,slope,a[0]) + terminal - a[1]) > gap * .40f
                            || Math.abs(railAxis(ray,slope,b[0]) + terminal - b[1]) > gap * .40f) continue;
                    boolean proved = true;
                    for (BeamInkBand band : rails) {
                        if (band.bottom() - band.top() + 1 < gap * .36f
                                || !thinContinuedRule(gray, original, width, height, ray, slope,
                                        a[0] - outside, a[0] - inside, band)
                                || !thinContinuedRule(gray, original, width, height, ray, slope,
                                        b[0] + inside, b[0] + outside, band)) {
                            proved = false;
                            break;
                        }
                    }
                    if (proved) return true;
                }
            }
        }
        return false;
    }

    private static boolean thinContinuedRule(byte[] gray, byte[] original, int width, int height,
            int[] ray, float slope, int from, int to, BeamInkBand band) {
        int thin = 0;
        int thick = band.bottom() - band.top() + 1;
        for (int x = from; x <= to; x++) {
            int y0 = railAxis(ray, slope, x) + band.top() - 2;
            int y1 = y0 + thick + 3;
            if (y0 < 0 || y1 >= height) return false;
            int count = 0;
            for (int y = y0; y <= y1; y++) {
                int pixel = y * width + x;
                if ((gray[pixel] & 255) < 165 && (original[pixel] & 255) < 165) count++;
            }
            if (count >= 2 && count <= thick * .53f) thin++;
        }
        return thin >= (to - from + 1) * .68f;
    }

    private static boolean brighterInterrailPaper(byte[] gray, int seam, int first, int last) {
        return (gray[seam] & 255) >= Math.max(gray[first] & 255, gray[last] & 255) + 55;
    }

    private static boolean railBandsOwnHead(byte[] labels, byte[] gray, byte[] raw, int width,
            Component head, int[] left, int[] right, float slope, List<BeamInkBand> bands, float gap) {
        int samples = 0, owned = 0;
        int pad = Math.max(1, Math.round(gap * .13f));
        for (int x = head.minX(); x <= head.maxX(); x++) {
            int axis = railAxis(left, slope, x);
            boolean shaft = Math.min(Math.abs(x - left[0]), Math.abs(x - right[0])) <= 2;
            for (int y = head.minY(); y <= head.maxY(); y++) {
                int pixel = y * width + x;
                if (labels[pixel] != OmrMeasurePostProcessor.NOTEHEAD
                        || (gray[pixel] & 255) >= 165 || (raw[pixel] & 255) >= 165) continue;
                samples++;
                int depth = y - axis;
                if (depth >= bands.get(0).top() - pad && depth <= bands.get(0).bottom() + pad
                        || depth >= bands.get(1).top() - pad && depth <= bands.get(1).bottom() + pad
                        || shaft && depth >= -pad && depth <= bands.get(1).bottom() + pad) owned++;
            }
        }
        return samples >= Math.max(gap * gap * .17f, head.area() * .65f) && owned >= samples * .96f;
    }

    /** A miniature mask at an upstem joint can be a fragment of the two printed rails. */
    static boolean miniatureRailJointHead(byte[] labels, byte[] prepared, byte[] raw,
            int width, int height, Component candidate, Staff staff, List<Component> heads) {
        float gap = staff.gap;
        if (staff.count != 2 || staff.index != 0 || !sameRaster(prepared, raw)
                || gap < 12 || gap > 24 || candidate.centerY() > staff.top + 1.45f * gap
                || candidate.maxX() - candidate.minX() + 1 > .70f * gap
                || candidate.maxY() - candidate.minY() + 1 > .60f * gap
                || candidate.area() > .29f * gap * gap) return false;
        Component owner = null;
        for (var head : heads) {
            float dx = candidate.centerX() - head.centerX(), dy = head.centerY() - candidate.centerY();
            if (dx < .25f * gap || dx > .85f * gap || dy < 3.2f * gap || dy > 5.9f * gap
                    || Math.abs(head.maxX() - candidate.centerX()) > .27f * gap
                    || !printedFilledOval(raw, width, head, gap)
                    || !printedFilledOval(prepared, width, head, gap)) continue;
            if (owner != null) return false;
            owner = head;
        }
        if (owner == null || railJointShaft(labels, prepared, raw, width, candidate, owner,
                gap, Math.round(candidate.centerX()), 2.5f) < 0)
            return false;

        int top = Math.round(candidate.centerY() - 2.1f * gap);
        int bottom = Math.round(candidate.centerY() + .9f * gap);
        int near = Math.round(.48f * gap), far = Math.round(.95f * gap);
        if (top < 0 || bottom >= height || candidate.minX() - far < 0 || candidate.maxX() + far >= width)
            return false;
        var left = sharedRailJoint(prepared, raw, width, candidate.minX(), -1, near, far, top, bottom, gap);
        var right = sharedRailJoint(prepared, raw, width, candidate.maxX(), 1, near, far, top, bottom, gap);
        if (left == null || right == null) return false;
        float span = right.x - left.x;
        float topSlope = (right.rails.first() - left.rails.first()) / span;
        float bottomSlope = (right.rails.second() - left.rails.second()) / span;
        if (Math.abs(topSlope) < .12f || Math.abs(topSlope) > .55f
                || Math.abs(topSlope - bottomSlope) > .13f) return false;
        int covered = 0;
        for (int x = left.x; x <= right.x; x++) {
            int upper = Math.round(left.rails.first() + topSlope * (x - left.x)) * width + x;
            int lower = Math.round(left.rails.second() + bottomSlope * (x - left.x)) * width + x;
            if ((raw[upper] & 255) < 153 && (raw[lower] & 255) < 153
                    && (prepared[upper] & 255) < 145 && (prepared[lower] & 255) < 145) covered++;
        }
        if (covered < .88f * (span + 1)
                || Math.abs(candidate.centerY() - left.rails.second() - bottomSlope * (candidate.centerX() - left.x))
                        > .34f * gap) return false;
        int labeled = 0, onRail = 0;
        for (int y = candidate.minY(); y <= candidate.maxY(); y++) {
            for (int x = candidate.minX(); x <= candidate.maxX(); x++) {
                int i = y * width + x;
                if (labels[i] != OmrMeasurePostProcessor.NOTEHEAD) continue;
                labeled++;
                if (Math.abs(y - left.rails.second() - bottomSlope * (x - left.x)) <= .40f * gap
                        && (raw[i] & 255) < 160 && (prepared[i] & 255) < 165) onRail++;
            }
        }
        return labeled >= .14f * gap * gap && onRail >= .86f * labeled;
    }

    /** A widened mask at the closed end of a double beam can belong wholly to the printed cap. */
    static boolean terminalRailJointHead(byte[] labels, byte[] prepared, byte[] raw,
            int width, int height, Component candidate, Staff staff, List<Component> heads) {
        float gap = staff.gap;
        int w = candidate.maxX() - candidate.minX() + 1, h = candidate.maxY() - candidate.minY() + 1;
        if (staff.count != 2 || staff.index != 0 || !sameRaster(prepared, raw) || gap < 12 || gap > 24
                || w < .72f * gap || w > 1.16f * gap || h < .76f * gap || h > 1.42f * gap
                || candidate.area() < .42f * gap * gap || candidate.area() > .93f * gap * gap
                || candidate.centerY() < staff.top - 1.25f * gap || candidate.centerY() > staff.top + .85f * gap)
            return false;
        Component owner = null;
        for (var head : heads) {
            float dy = head.centerY() - candidate.centerY();
            float dx = candidate.centerX() - head.centerX();
            if (dx < -.12f * gap || dx > .47f * gap || dy < 2.70f * gap || dy > 4.55f * gap
                    || Math.abs(head.maxX() - candidate.maxX()) > .27f * gap
                    || head.centerY() > staff.bottom + 2.2f * gap
                    || !printedFilledOval(raw, width, head, gap)
                    || !printedFilledOval(prepared, width, head, gap)) continue;
            if (owner != null) return false;
            owner = head;
        }
        if (owner == null) return false;
        int shaft = railJointShaft(labels, prepared, raw, width, candidate, owner,
                gap, owner.maxX(), 1.45f);
        if (shaft < 0 || candidate.maxX() - shaft < -1 || candidate.maxX() - shaft > .30f * gap) return false;
        int top = Math.round(candidate.centerY() - 2.1f * gap);
        int bottom = Math.round(candidate.centerY() + 2.05f * gap);
        int far = Math.round(1.18f * gap);
        if (top < 0 || bottom >= height || candidate.minX() - far < 0 || shaft + far >= width) return false;
        var left = sharedRailJoint(prepared, raw, width, candidate.minX(), -1,
                Math.round(.97f * gap), far, top, bottom, gap);
        var near = sharedRailJoint(prepared, raw, width, candidate.minX(), -1,
                Math.round(.25f * gap), Math.round(.47f * gap), top, bottom, gap);
        if (left == null || near == null) return false;
        float topSlope = (near.rails.first() - left.rails.first()) / (near.x - left.x);
        float bottomSlope = (near.rails.second() - left.rails.second()) / (near.x - left.x);
        if (topSlope > -.12f || topSlope < -.52f || Math.abs(topSlope - bottomSlope) > .14f
                || Math.abs(candidate.centerY() - near.rails.first() - topSlope * (candidate.centerX() - near.x))
                        > .24f * gap) return false;
        int end = shaft + Math.round(.72f * gap);
        int seamPresent = 0, joined = 0, stopped = 0;
        int seamSamples = 0, paperSamples = 0;
        int owned = 0, labeled = 0;
        int clearFrom = shaft + Math.round(.22f * gap);
        for (int x = near.x; x <= end; x++) {
            float u = near.rails.first() + topSlope * (x - near.x);
            float v = near.rails.second() + bottomSlope * (x - near.x);
            int upper = Math.round(u) * width + x, lower = Math.round(v) * width + x;
            int sourceTone = Math.max(raw[upper] & 255, raw[lower] & 255);
            int preparedTone = Math.max(prepared[upper] & 255, prepared[lower] & 255);
            if (x < shaft)
                joined += sourceTone < 148 && preparedTone < 155 ? 1 : 0;
            if (x >= clearFrom) {
                paperSamples++;
                if (Math.min(raw[upper] & 255, raw[lower] & 255) >= 161
                        && Math.min(prepared[upper] & 255, prepared[lower] & 255) >= 190) stopped++;
            }
            if (x < candidate.minX() || x > candidate.maxX()) continue;
            if (x <= shaft - Math.round(.16f * gap)) {
                seamSamples++;
                int row = Math.round((u + v) * .5f);
                int originalSeam = brightestRailSeam(raw, width, x, row);
                int preparedSeam = brightestRailSeam(prepared, width, x, row);
                if (originalSeam - sourceTone >= 36 && preparedSeam - preparedTone >= 35)
                    seamPresent++;
            }
            for (int y = candidate.minY(); y <= candidate.maxY(); y++) {
                int i = y * width + x;
                if (labels[i] != OmrMeasurePostProcessor.NOTEHEAD) continue;
                labeled++;
                if (y >= u - .46f * gap && y <= v + .46f * gap
                        && (raw[i] & 255) < 170 && (prepared[i] & 255) < 177) owned++;
            }
        }
        return joined >= .92f * (shaft - near.x)
                && seamSamples >= .48f * gap && seamPresent >= .72f * seamSamples
                && paperSamples >= .42f * gap && stopped >= .87f * paperSamples
                && labeled >= .35f * gap * gap && owned >= .93f * labeled;
    }

    /** A small mask can sit entirely on the lower rail at the closed right end of two downstems. */
    static boolean downstemRailCapHead(byte[] labels, byte[] prepared, byte[] raw, int width,
            int height, Component head, Staff staff, List<Component> heads) {
        float gap = staff.pitchGap;
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (staff.count != 2 || staff.index != 0 || !sameRaster(prepared, raw)
                || gap < 12 || gap > 24 || head.centerY() < staff.top || head.centerY() > staff.top + 2.4f * gap
                || w < .66f * gap || w > 1.03f * gap || h < .56f * gap || h > .91f * gap
                || head.area() < .29f * gap * gap || head.area() > .55f * gap * gap) return false;
        Component leftHead = null, rightHead = null;
        for (var peer : heads) {
            float dx = (peer.centerX() - head.centerX()) / gap;
            float above = (head.centerY() - peer.centerY()) / gap;
            if (Math.abs(dx) < .58f || Math.abs(dx) > 2.25f || above < 3.5f || above > 6.1f
                    || peer.area() < .77f * gap * gap) continue;
            if (dx < 0 && (leftHead == null || peer.centerX() > leftHead.centerX())) leftHead = peer;
            if (dx > 0 && (rightHead == null || peer.centerX() < rightHead.centerX())) rightHead = peer;
        }
        if (leftHead == null || rightHead == null
                || !printedFilledOval(raw, width, leftHead, gap)
                || !printedFilledOval(prepared, width, leftHead, gap)
                || !printedFilledOval(raw, width, rightHead, gap)
                || !printedFilledOval(prepared, width, rightHead, gap)) return false;

        int top = Math.round(head.centerY() - 2.1f * gap), bottom = Math.round(head.centerY() + 2.0f * gap);
        int reach = Math.round(1.22f * gap);
        if (head.minX() < reach || head.maxX() + reach >= width || top < 0 || bottom >= height) return false;
        var far = sharedRailJoint(prepared, raw, width, head.minX(), -1,
                Math.round(.95f * gap), reach, top, bottom, gap);
        var near = sharedRailJoint(prepared, raw, width, head.minX(), -1,
                Math.round(.43f * gap), Math.round(.70f * gap), top, bottom, gap);
        if (far == null || near == null) return false;
        float firstSlope = (near.rails.first() - far.rails.first()) / (near.x - far.x);
        float secondSlope = (near.rails.second() - far.rails.second()) / (near.x - far.x);
        if (firstSlope > -.09f || firstSlope < -.38f || secondSlope > .02f || secondSlope < -.31f
                || Math.abs(firstSlope - secondSlope) > .15f) return false;

        var budget = new PrintedBeamShafts.Budget(65_000);
        var preparedCap = UpperLedgerEvidence.downShaft(prepared, width, height, rightHead, gap, budget);
        var sourceCap = UpperLedgerEvidence.downShaft(raw, width, height, rightHead, gap, budget);
        if (preparedCap == null || sourceCap == null || budget.refused()
                || Math.abs(preparedCap.right() - sourceCap.right()) > 2
                || Math.abs(preparedCap.endY() - sourceCap.endY()) > 3
                || !CrossedChordRecovery.fadedLedgerDownshaft(labels, prepared, width, leftHead, gap, far.rails.first())
                || !CrossedChordRecovery.fadedLedgerDownshaft(labels, raw, width, leftHead, gap, far.rails.first())) return false;
        int cap = sourceCap.right();
        if (cap < head.centerX() || head.maxX() - cap < -1 || head.maxX() - cap > .22f * gap
                || Math.abs(sourceCap.endY() - near.rails.second() - secondSlope * (cap - near.x))
                        > .36f * gap) return false;

        int joined = 0, paper = 0, labeled = 0, owned = 0;
        int clearStart = cap + Math.round(.23f * gap), clearEnd = cap + Math.round(.69f * gap);
        for (int x = near.x; x <= clearEnd; x++) {
            float first = near.rails.first() + firstSlope * (x - near.x);
            float second = near.rails.second() + secondSlope * (x - near.x);
            int firstY = Math.round(first), secondY = Math.round(second);
            if (firstY < 0 || firstY >= height || secondY < 0 || secondY >= height) return false;
            int a = firstY * width + x, b = secondY * width + x;
            if (x <= cap && Math.max(raw[a] & 255, raw[b] & 255) < 155
                    && Math.max(prepared[a] & 255, prepared[b] & 255) < 155) joined++;
            if (x >= clearStart && Math.min(raw[a] & 255, raw[b] & 255) >= 166
                    && Math.min(prepared[a] & 255, prepared[b] & 255) >= 181) paper++;
            if (x < head.minX() || x > head.maxX()) continue;
            for (int y = head.minY(); y <= head.maxY(); y++) {
                int at = y * width + x;
                if (labels[at] != OmrMeasurePostProcessor.NOTEHEAD) continue;
                labeled++;
                if (Math.abs(y - second) <= .52f * gap
                        && (raw[at] & 255) < 177 && (prepared[at] & 255) < 177) owned++;
            }
        }
        return joined >= .90f * (cap - near.x + 1)
                && paper >= .86f * (clearEnd - clearStart + 1)
                && labeled >= .25f * gap * gap && owned >= .92f * labeled;
    }

    private static int brightestRailSeam(byte[] ink, int width, int x, int y) {
        int peak = 0;
        for (int row = y - 2; row <= y + 2; row++) peak = Math.max(peak, ink[row * width + x] & 255);
        return peak;
    }

    private static int railJointShaft(byte[] labels, byte[] prepared, byte[] raw, int width,
            Component candidate, Component owner, float gap, int axis, float minimumSpan) {
        int top = Math.round(candidate.maxY() + .28f * gap);
        int bottom = Math.round(owner.minY() - .09f * gap);
        int flank = Math.round(.25f * gap), radius = Math.round(.20f * gap);
        if (axis - radius - flank < 0 || axis + radius + flank >= width || bottom - top < minimumSpan * gap)
            return -1;
        int edge = Math.round(.75f * gap);
        for (int x = axis - radius; x <= axis + radius; x++) {
            int ink = 0, upper = 0, lower = 0;
            for (int y = top; y <= bottom; y++) {
                int i = y * width + x, tone = raw[i] & 255;
                if (labels[i] != OmrMeasurePostProcessor.STEM_OR_REST || (prepared[i] & 255) >= 185
                        || tone + 12 > (raw[i - flank] & 255) || tone + 12 > (raw[i + flank] & 255)) continue;
                ink++;
                if (y < top + edge) upper++;
                if (y > bottom - edge) lower++;
            }
            if (ink >= .48f * (bottom - top + 1) && upper >= .42f * edge && lower >= .42f * edge) return x;
        }
        return -1;
    }

    private static RailJointProfile sharedRailJoint(byte[] prepared, byte[] raw, int width,
            int anchor, int side, int near, int far, int top, int bottom, float gap) {
        for (int offset = near; offset <= far; offset++) {
            int x = anchor + offset * side;
            var source = CrossedChordRecovery.slopingDoubleRail(raw, width, x, top, bottom, gap);
            var cleaned = CrossedChordRecovery.slopingDoubleRail(prepared, width, x, top, bottom, gap);
            if (source != null && cleaned != null && Math.abs(source.first() - cleaned.first()) <= .16f * gap
                    && Math.abs(source.second() - cleaned.second()) <= .16f * gap)
                return new RailJointProfile(x, source);
        }
        return null;
    }

    private record RailJointProfile(int x, DoubleRail rails) {}

    /** A small semantic island can fall entirely inside a double beam joining full stems. */
    static boolean interShaftDoubleBeamAlias(
            byte[] gray, byte[] original, int width, int height, Component candidate,
            Staff staff, List<Component> heads) {
        float gap = staff.pitchGap;
        if (original == null || staff.count != 1 || gap < 12 || gap > 26
                || candidate.maxX() - candidate.minX() + 1 > gap * .68f
                || candidate.maxY() - candidate.minY() + 1 > gap * .68f
                || candidate.area() > gap * gap * .31f
                || attachedRawStem(gray, width, height, candidate, gap, 2, 170) != null
                || attachedRawStem(original, width, height, candidate, gap, 2, 170) != null) return false;
        Component left = null, right = null;
        for (var head : heads) {
            float dx = (head.centerX() - candidate.centerX()) / gap;
            float above = (candidate.centerY() - head.centerY()) / gap;
            if (Math.abs(dx) < .65f || Math.abs(dx) > 3.15f || above < 1.35f || above > 3.25f
                    || head.maxX() - head.minX() + 1 < gap * .90f
                    || head.maxY() - head.minY() + 1 < gap * .72f
                    || head.area() < gap * gap * .65f) continue;
            if (dx < 0 && (left == null || head.centerX() > left.centerX())) left = head;
            if (dx > 0 && (right == null || head.centerX() < right.centerX())) right = head;
        }
        if (left == null || right == null || right.centerX() - left.centerX() > gap * 4.8f) return false;
        return beamContainsSmallIsland(gray, width, height, candidate, left, right, gap)
                && beamContainsSmallIsland(original, width, height, candidate, left, right, gap);
    }

    private static boolean beamContainsSmallIsland(
            byte[] gray, int width, int height, Component candidate, Component left, Component right, float gap) {
        var budget = new PrintedBeamShafts.Budget(50_000);
        var leftShafts = PrintedBeamShafts.at(gray, width, height, left.centerX(), left.centerY(), gap, budget);
        var rightShafts = PrintedBeamShafts.at(gray, width, height, right.centerX(), right.centerY(), gap, budget);
        if (budget.refused() || leftShafts.size() != 1 || rightShafts.size() != 1) return false;
        var a = leftShafts.get(0);
        var b = rightShafts.get(0);
        int inset = Math.round(gap * .26f);
        int start = candidate.minX() - inset, end = candidate.maxX() + inset;
        if (a.direction() != 1 || b.direction() != 1 || start <= a.right() || end >= b.left()
                || !WrappedEighthTriplets.matchesBeamRails(gray, width, height, a, b, gap, 2))
            return false;
        float ratio = (candidate.centerX() - a.left()) / (b.left() - a.left());
        float endY = a.endY() + ratio * (b.endY() - a.endY());
        float below = (endY - candidate.centerY()) / gap;
        if (below < .60f || below > 1.55f) return false;
        int crossed = 0;
        for (int y = candidate.minY(); y <= candidate.maxY(); y++) {
            int ink = 0;
            for (int x = start; x <= end; x++)
                if ((gray[y * width + x] & 255) < 165) ink++;
            if (ink >= (end - start + 1) * .90f) crossed++;
        }
        return crossed >= (candidate.maxY() - candidate.minY() + 1) * .8f;
    }

    /** A compact downstem pair can label one thick, nearly level beam as a third head. */
    static boolean compactDownstemBeamBodyAlias(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component fragment, Staff staff, List<Component> heads) {
        float gap = staff.gap;
        if (gray == null || raw == null || gray == raw || staff.count != 2 || staff.index != 0
                || gap < 12 || gap > 28 || fragment.area() < gap * .34f * gap
                || fragment.area() > gap * .72f * gap
                || fragment.maxX() - fragment.minX() + 1 > gap * 1.3f
                || fragment.maxY() - fragment.minY() + 1 > gap * .77f
                || printedFilledOval(gray, width, fragment, gap)
                || printedFilledOval(raw, width, fragment, gap)) return false;
        Component left = null, right = null;
        for (var head : heads) {
            float dx = (head.centerX() - fragment.centerX()) / gap;
            float dy = (fragment.centerY() - head.centerY()) / gap;
            if (head.area() < gap * gap * .66f || Math.abs(dx) < .6f || Math.abs(dx) > 2.2f
                    || dy < 2.6f || dy > 4.5f) continue;
            if (dx < 0 && (left == null || head.centerX() > left.centerX())) left = head;
            if (dx > 0 && (right == null || head.centerX() < right.centerX())) right = head;
        }
        if (left == null || right == null) return false;
        int[] a = compactDownstemBeamOwner(labels, gray, raw, width, height, left, gap);
        int[] b = compactDownstemBeamOwner(labels, gray, raw, width, height, right, gap);
        if (a == null || b == null) return false;
        int span = b[0] - a[0];
        float slope = (b[1] - a[1]) / (float) span;
        if (span < gap * 1.7f || span > gap * 2.8f || Math.abs(slope) > .15f
                || fragment.minX() < a[0] + gap * .23f || fragment.maxX() > b[0] + gap * .14f
                || fragment.centerX() > b[0] - gap * .40f) return false;
        int[] attached = attachedRawStem(gray, width, height, fragment, gap);
        int[] original = attachedRawStem(raw, width, height, fragment, gap);
        if (attached != null && Math.min(Math.abs(attached[0] - a[0]), Math.abs(attached[0] - b[0])) > 2
                || original != null && Math.min(Math.abs(original[0] - a[0]), Math.abs(original[0] - b[0])) > 2)
            return false;

        CompactBeamBody beam = compactDownstemPrimaryBeam(gray, raw, width, height, a, b, gap);
        if (beam == null) return false;
        int total = 0, owned = 0, edge = Math.max(1, Math.round(gap * .09f));
        for (int y = fragment.minY(); y <= fragment.maxY(); y++) {
            for (int x = fragment.minX(); x <= fragment.maxX(); x++) {
                int at = y * width + x;
                if (!compactBeamBodyInk(gray, raw, at)) continue;
                total++;
                int phase = y - Math.round(a[1] + slope * (x - a[0]));
                if (phase >= beam.topOffset - edge && phase <= beam.bottomOffset + edge) owned++;
            }
        }
        return total >= fragment.area() * .65f && owned >= total * .95f;
    }

    /** Two flat-ended partial beams on one downstem can look like additional chord heads. */
    static boolean compactDownstemHookAliases(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component candidate, Staff staff, List<Component> heads) {
        float gap = staff.gap;
        if (gray == null || raw == null || raw == gray || staff.count != 2 || staff.index != 0
                || gap < 12 || gap > 28 || !compactHookCandidate(candidate, gap)) return false;
        Component left = null, right = null;
        for (var head : heads) {
            float dx = (head.centerX() - candidate.centerX()) / gap;
            float dy = (candidate.centerY() - head.centerY()) / gap;
            if (head.area() < gap * gap * .66f) continue;
            if (Math.abs(dx) <= .28f && dy >= 1.55f && dy <= 3.15f
                    && (left == null || head.centerY() > left.centerY())) left = head;
            if (dx >= 1.7f && dx <= 2.7f && dy >= 1.05f && dy <= 2.95f
                    && (right == null || head.centerX() < right.centerX())) right = head;
        }
        if (left == null || right == null) return false;
        int[] a = compactDownstemBeamOwner(labels, gray, raw, width, height, left, gap);
        int[] b = compactDownstemBeamOwner(labels, gray, raw, width, height, right, gap);
        if (a == null || b == null) return false;
        CompactBeamBody main = compactDownstemPrimaryBeam(gray, raw, width, height, a, b, gap);
        if (main == null) return false;
        float limit = a[1] + main.topOffset - gap * .24f;
        if (candidate.centerY() > limit) return false;
        CompactHook own = compactDownstemHook(labels, gray, raw, width, height, candidate, a[0], gap);
        if (own == null) return false;
        for (var peer : heads) {
            float dy = Math.abs(peer.centerY() - candidate.centerY()) / gap;
            if (peer == candidate || peer.centerY() > limit || dy < .77f || dy > 1.24f
                    || Math.abs(peer.centerX() - candidate.centerX()) > gap * .22f
                    || !compactHookCandidate(peer, gap)) continue;
            CompactHook paired = compactDownstemHook(labels, gray, raw, width, height, peer, a[0], gap);
            if (paired == null || Math.abs(paired.width - own.width) > gap * .18f) continue;
            CompactHook upper = own.top < paired.top ? own : paired;
            CompactHook lower = upper == own ? paired : own;
            if (lower.top - upper.bottom - 1 >= Math.max(2, Math.round(gap * .09f))) return true;
        }
        return false;
    }

    private record CompactHook(int top, int bottom, int width) {}

    private static boolean compactHookCandidate(Component head, float gap) {
        int wide = head.maxX() - head.minX() + 1, tall = head.maxY() - head.minY() + 1;
        return head.area() >= gap * gap * .31f && head.area() <= gap * gap * .61f
                && wide >= gap * .62f && wide <= gap * 1.15f
                && tall >= gap * .48f && tall <= gap * .91f;
    }

    private static CompactHook compactDownstemHook(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, int shaft, float gap) {
        if (head.minX() < shaft - 1 || head.minX() > shaft + gap * .24f
                || attachedRawStem(gray, width, height, head, gap) != null
                || attachedRawStem(raw, width, height, head, gap) != null) return null;
        int minWidth = Math.round(gap * .76f), maxWidth = Math.round(gap * 1.08f);
        int margin = Math.round(gap * .30f);
        int from = head.minY() - margin, to = head.maxY() + margin;
        if (shaft < 0 || shaft + maxWidth + 4 >= width || from < 0 || to >= height) return null;
        int center = Math.round(head.centerY());
        int middleWidth = hookRowWidth(gray, raw, width, shaft, center, minWidth, maxWidth);
        if (middleWidth == 0) return null;
        int top = center, bottom = center;
        while (top > from && hookRowWidth(gray, raw, width, shaft, top - 1, minWidth, maxWidth) != 0) top--;
        while (bottom < to && hookRowWidth(gray, raw, width, shaft, bottom + 1, minWidth, maxWidth) != 0) bottom++;
        int thickness = bottom - top + 1;
        if (top == from || bottom == to || thickness < gap * .52f || thickness > gap * .98f) return null;
        int flatRows = 0;
        for (int y = top; y <= bottom; y++)
            if (Math.abs(hookRowWidth(gray, raw, width, shaft, y, minWidth, maxWidth) - middleWidth)
                    <= gap * .11f) flatRows++;
        if (flatRows < thickness * .78f) return null;
        int ink = 0, owned = 0;
        for (int y = head.minY(); y <= head.maxY(); y++)
            for (int x = head.minX(); x <= head.maxX(); x++) {
                int at = y * width + x;
                if (labels[at] != OmrMeasurePostProcessor.NOTEHEAD || !compactBeamBodyInk(gray, raw, at))
                    continue;
                ink++;
                if (y >= top - 1 && y <= bottom + 1 && x <= shaft + maxWidth + 1) owned++;
            }
        return ink >= head.area() * .70f && owned >= ink * .96f
                ? new CompactHook(top, bottom, middleWidth) : null;
    }

    private static int hookRowWidth(
            byte[] gray, byte[] raw, int width, int shaft, int y, int minWidth, int maxWidth) {
        int at = y * width + shaft, end = 1;
        while (end <= maxWidth && compactBeamBodyInk(gray, raw, at + end + 1)) end++;
        if (end < minWidth || end > maxWidth) return 0;
        for (int x = maxWidth + 2; x <= maxWidth + 4; x++)
            if (compactBeamBodyInk(gray, raw, at + x)) return 0;
        return end;
    }

    private record CompactBeamBody(int topOffset, int bottomOffset) {}

    private static CompactBeamBody compactDownstemPrimaryBeam(
            byte[] gray, byte[] raw, int width, int height, int[] a, int[] b, float gap) {
        int span = b[0] - a[0];
        if (span < gap * 1.7f || span > gap * 2.8f) return null;
        float slope = (b[1] - a[1]) / (float) span;
        if (Math.abs(slope) > .15f) return null;
        int lo = -Math.round(gap * 1.15f), hi = Math.round(gap * .22f);
        int seed = -Math.round(gap * .45f), top = 0, bottom = 0;
        for (float fraction : new float[]{.48f, .60f, .72f, .84f}) {
            int x = Math.round(a[0] + fraction * span);
            int row = Math.round(a[1] + slope * (x - a[0]));
            if (row + lo < 0 || row + hi >= height
                    || !compactBeamBodyInk(gray, raw, (row + seed) * width + x)) return null;
            int first = seed, last = seed;
            while (first > lo && compactBeamBodyInk(gray, raw, (row + first - 1) * width + x)) first--;
            while (last < hi && compactBeamBodyInk(gray, raw, (row + last + 1) * width + x)) last++;
            int thickness = last - first + 1;
            if (first == lo || last == hi || thickness < gap * .48f || thickness > gap * .98f) return null;
            top = Math.min(top, first);
            bottom = Math.max(bottom, last);
        }
        for (int x = a[0]; x <= b[0]; x++) {
            int y = Math.round(a[1] + slope * (x - a[0])) + seed;
            if (!compactBeamBodyInk(gray, raw, y * width + x)) return null;
        }
        return new CompactBeamBody(top, bottom);
    }

    private static int[] compactDownstemBeamOwner(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component head, float gap) {
        if (!printedFilledOval(gray, width, head, gap) || !printedFilledOval(raw, width, head, gap)) return null;
        int[] stem = attachedRawStem(gray, width, height, head, gap);
        if (stem == null || stem[2] != 1 || Math.abs(stem[0] - head.minX()) > gap * .18f) return null;
        int first = head.maxY(), last = stem[1] - Math.round(gap * .62f);
        int x = stem[0], flank = Math.round(gap * .24f);
        int span = last - first + 1;
        if (span < gap * 2 || x <= flank || x + flank + 1 >= width || first < 0 || last >= height)
            return null;
        int supported = 0, semantic = 0, blank = 0;
        for (int y = first; y <= last; y++) {
            int at = y * width + x;
            if (RemoteLedgerEvidence.shaftPaperContrast(gray, at, flank) >= 18 && RemoteLedgerEvidence.shaftPaperContrast(raw, at, flank) >= 14) {
                supported++;
                blank = 0;
            } else if (++blank > gap * .36f) return null;
            if (labels[at - 1] == OmrMeasurePostProcessor.STEM_OR_REST
                    || labels[at] == OmrMeasurePostProcessor.STEM_OR_REST
                    || labels[at + 1] == OmrMeasurePostProcessor.STEM_OR_REST) semantic++;
        }
        return blank <= gap * .25f && supported >= span * .88f && semantic >= span * .65f ? stem : null;
    }

    static boolean compactBeamBodyInk(byte[] gray, byte[] raw, int at) {
        return (gray[at] & 255) < 145 && (raw[at] & 255) < 172;
    }

    /** The model can label part of a printed chord beam as a notehead. */
    static boolean inclinedBeamHeadAlias(byte[] labels, byte[] gray, byte[] original,
            int width, int height, Component head, Staff staff, List<Component> heads) {
        if (labels == null || gray == null || original == null || staff.count != 2 || staff.index != 0
                || labels.length != (long) width * height || gray.length != labels.length
                || original.length != labels.length) return false;
        float gap = staff.gap;
        if (gap < 10 || head.area() > gap * gap * .90f || head.minX() < 0 || head.maxX() >= width
                || head.minY() < 0 || head.maxY() >= height || head.maxX() - head.minX() + 1 > gap * 1.32f
                || head.maxY() - head.minY() + 1 > gap * 1.18f
                || head.centerY() > staff.top + gap * 1.8f) return false;
        List<int[]> before = new ArrayList<>(), after = new ArrayList<>();
        for (Component note : heads) {
            float distance = note.centerX() - head.centerX();
            if (Math.abs(distance) < gap * .43f || Math.abs(distance) > gap * 5
                    || note.area() < gap * gap * .97f || note.centerY() < head.centerY() + gap * 1.8f
                    || note.centerY() > staff.bottom + gap * 3.25f) continue;
            int[] tip = attachedRawStem(gray, width, height, note, gap, 2, 170);
            if (tip == null || tip[2] != -1) continue;
            int[] rawTip = attachedRawStem(original, width, height, note, gap, 2, 170);
            if (rawTip == null || rawTip[2] != -1 || Math.abs(rawTip[0] - tip[0]) > 2
                    || Math.abs(rawTip[1] - tip[1]) > 3) continue;
            List<int[]> side = tip[0] < head.centerX() ? before : after;
            if (side.stream().noneMatch(t -> Math.abs(t[0] - tip[0]) <= 1)) side.add(tip);
        }
        int[] own = attachedRawStem(gray, width, height, head, gap, 2, 170);
        int[] rawOwn = attachedRawStem(original, width, height, head, gap, 2, 170);
        for (var left : before) for (var right : after) {
            if (head.minX() < left[0] - 1 || head.maxX() > right[0] + 1
                    || (own != null && Math.min(Math.abs(own[0] - left[0]), Math.abs(own[0] - right[0])) > 2)
                    || (rawOwn != null && Math.min(Math.abs(rawOwn[0] - left[0]), Math.abs(rawOwn[0] - right[0])) > 2)
                    || !PrintedSingleBeamPath.thickChordBeam(gray, width, height, left, right, gap)
                    || !PrintedSingleBeamPath.thickChordBeam(original, width, height, left, right, gap)) continue;
            int ink = 0, owned = 0;
            float span = right[0] - left[0];
            for (int y = head.minY(); y <= head.maxY(); y++) for (int x = head.minX(); x <= head.maxX(); x++) {
                int i = y * width + x;
                if (labels[i] != OmrMeasurePostProcessor.NOTEHEAD || (gray[i] & 255) >= 170
                        || (original[i] & 255) >= 170) continue;
                ink++;
                float top = left[1] + (right[1] - left[1]) * (x - left[0]) / span;
                if (y >= top - gap * .20f && y <= top + gap * 1.10f) owned++;
            }
            if (ink >= gap * gap * .20f && owned >= ink * .95f) return true;
        }
        return false;
    }

    /** The staff rule can fill the paper between a joined pair of beam rails. */
    static boolean interShaftStaffRailAlias(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component candidate, Staff staff, List<Component> heads,
            java.util.Set<Component> ownedDoubleBeamEnds) {
        float gap = staff.pitchGap;
        boolean upperGrandStaff = staff.count == 2 && staff.index == 0;
        if (raw == null || raw.length != gray.length || staff.count != 1 && !upperGrandStaff
                || gap < 12 || gap > 24 || candidate.maxX() - candidate.minX() + 1 > gap * 1.86f
                || candidate.maxY() - candidate.minY() + 1 > gap * .91f
                || candidate.area() > gap * gap * (upperGrandStaff ? 1.12f : .81f)) return false;
        if (upperGrandStaff && candidate.maxX() - candidate.minX() + 1 < gap * 1.35f) return false;
        var track = staff.pitchTrack == null
                ? StaffPitchTrack.linear(width, staff.pitchBottom, gap, staff.pitchSlope) : staff.pitchTrack;
        var local = track.at(candidate.centerX());
        float position = (local[0] - candidate.centerY()) / local[1];
        int rule = Math.round(position);
        if (rule < 0 || rule > 4 || Math.abs(position - rule) > .19f) return false;
        Component left = null, right = null;
        for (var head : heads) {
            float dx = (head.centerX() - candidate.centerX()) / gap;
            float dy = Math.abs(head.centerY() - candidate.centerY()) / gap;
            if (Math.abs(dx) < .45f || Math.abs(dx) > (upperGrandStaff ? 3.15f : 2.5f) || dy < 1.6f || dy > 4.5f
                    || head.maxX() - head.minX() + 1 < gap * .90f
                    || head.maxY() - head.minY() + 1 < gap * .73f
                    || head.area() < gap * gap * .70f) continue;
            if (dx < 0 && (left == null || head.centerX() > left.centerX())) left = head;
            if (dx > 0 && (right == null || head.centerX() < right.centerX())) right = head;
        }
        if (left == null || right == null
                || (left.centerY() - candidate.centerY()) * (right.centerY() - candidate.centerY()) <= 0)
            return false;
        int direction = left.centerY() > candidate.centerY() ? -1 : 1;
        if (upperGrandStaff && direction != 1) return false;
        if (!staffRailContains(gray, labels, width, height, candidate, left, right, gap,
                        direction, track, upperGrandStaff)
                || !staffRailContains(raw, labels, width, height, candidate, left, right, gap,
                        direction, track, upperGrandStaff)) return false;
        if (upperGrandStaff) ownedDoubleBeamEnds.add(right);
        return true;
    }

    private static boolean staffRailContains(byte[] ink, byte[] labels, int width, int height,
            Component candidate, Component left, Component right, float gap, int direction,
            StaffPitchTrack track, boolean upperGrandStaff) {
        if (!printedFilledOval(ink, width, right, gap)
                || (!upperGrandStaff ? !printedFilledOval(ink, width, left, gap)
                        : printedFilledOval(ink, width, candidate, gap))) return false;
        var budget = new PrintedBeamShafts.Budget(65_000);
        var first = PrintedBeamShafts.at(ink, width, height, left.centerX(), left.centerY(), gap, budget);
        var second = PrintedBeamShafts.at(ink, width, height, right.centerX(), right.centerY(), gap, budget);
        if (budget.refused() || first.size() > 1 || second.size() > 1) return false;
        var borrowed = attachedRawStem(ink, width, height, candidate, gap, 2, 170);
        if (first.isEmpty() && second.isEmpty()
                || upperGrandStaff && (first.isEmpty() || second.isEmpty())) return false;
        boolean oneNarrowOwner = first.isEmpty() || second.isEmpty();
        if (oneNarrowOwner && (borrowed != null || direction != 1
                || hasStemOutOfRail(ink, width, height, candidate, gap))) return false;
        var a = first.isEmpty() ? narrowDownShaft(ink, width, height, left, gap) : first.get(0);
        var b = second.isEmpty() ? narrowDownShaft(ink, width, height, right, gap) : second.get(0);
        if (a == null || b == null) return false;
        if (a.direction() != direction || b.direction() != direction
                || candidate.centerX() <= a.right() || candidate.centerX() >= b.left()
                || candidate.minX() < a.left() - gap * .12f || candidate.maxX() > b.right() + gap * .12f)
            return false;
        if (borrowed != null && (borrowed[2] != -direction
                    || (borrowed[0] < a.left() - 1 || borrowed[0] > a.right() + 1)
                            && (borrowed[0] < b.left() - 1 || borrowed[0] > b.right() + 1)))
            return false;
        float ax = (a.left() + a.right()) * .5f;
        float bx = (b.left() + b.right()) * .5f;
        if (upperGrandStaff) {
            // A wide island must borrow only the right-hand downstem, and must carry
            // no shaft in an independent column between the two printed owners.
            if (bx - ax < gap * 3.45f || bx - ax > gap * 4.65f
                    || candidate.maxX() < b.left() || borrowed == null || borrowed[0] < b.left() - 1
                    || hasStemOutOfRail(ink, width, height, candidate, gap, b.left() - 1, b.right() + 1))
                return false;
        } else if (bx - ax < gap * 1.5f || bx - ax > gap * 3.4f) return false;
        float minimumDepth = upperGrandStaff ? .32f : .34f;
        float maximumDepth = 1.22f + (oneNarrowOwner ? .5f / gap : 0);
        int owned = 0, dark = 0;
        for (int x = candidate.minX(); x <= candidate.maxX(); x++) {
            float end = a.endY() + (b.endY() - a.endY()) * (x - ax) / (bx - ax);
            for (int y = candidate.minY(); y <= candidate.maxY(); y++) {
                int pixel = y * width + x;
                if (labels[pixel] != OmrMeasurePostProcessor.NOTEHEAD) continue;
                float fromEnd = direction * (end - y) / gap;
                if (fromEnd < minimumDepth || fromEnd > maximumDepth) return false;
                if ((ink[pixel] & 255) < 165) dark++;
                owned++;
            }
        }
        return owned == candidate.area() && dark >= owned * (upperGrandStaff ? .98f : 1f)
                && WrappedEighthTriplets.matchesExactlyTwoBeamRails(ink, width, height, a, b, gap, track);
    }

    private static boolean hasStemOutOfRail(
            byte[] ink, int width, int height, Component fragment, float gap) {
        return hasStemOutOfRail(ink, width, height, fragment, gap, 1, 0);
    }

    private static boolean hasStemOutOfRail(
            byte[] ink, int width, int height, Component fragment, float gap,
            int ownedLeft, int ownedRight) {
        int reach = Math.round(1.75f * gap);
        if (fragment.minY() < reach || fragment.maxY() + reach >= height) return true;
        for (int x = fragment.minX(); x <= fragment.maxX(); x++) {
            if (x >= ownedLeft && x <= ownedRight) continue;
            int above = 0, below = 0;
            for (int step = 1; step <= reach; step++) {
                if ((ink[(fragment.minY() - step) * width + x] & 255) < 165) above++;
                if ((ink[(fragment.maxY() + step) * width + x] & 255) < 165) below++;
            }
            if (above >= reach * .89f || below >= reach * .89f) return true;
        }
        return false;
    }

    // A printed alteration beside the head can interrupt the optical shaft search at its top.
    private static PrintedBeamShafts.Shaft narrowDownShaft(
            byte[] ink, int width, int height, Component head, float gap) {
        var attached = attachedRawStem(ink, width, height, head, gap, 2, 170);
        if (attached == null || attached[2] != 1) return null;
        int x = attached[0], end = attached[1];
        float offset = head.centerX() - x, depth = end - head.centerY();
        if (offset < .53f * gap || offset > .78f * gap || x < head.minX() - 2
                || depth < 3.5f * gap || depth > 4.6f * gap) return null;
        int start = Math.round(head.centerY() + .16f * gap);
        int dark = 0;
        for (int y = start; y <= end; y++) {
            if ((ink[y * width + x] & 255) < 170 || (ink[y * width + x + 1] & 255) < 170)
                dark++;
        }
        return dark >= .92f * (end - start + 1)
                ? new PrintedBeamShafts.Shaft(x, x, start, end, 1, List.of()) : null;
    }

    /** A nearby note on a different shaft cannot own a real small/grace note's stem. */
    static boolean paleMarkOverBeam(Component mark, Staff staff, List<Component> heads,
            byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        if (staff == null || gray == raw || !sameRaster(gray, raw)) return false;
        float g = staff.pitchGap;
        float top = staff.pitchBottom - 4 * g + staff.pitchSlope * (mark.centerX() - width * .5f);
        if (top - mark.centerY() < 1.9f * g || top - mark.centerY() > 3.3f * g
                || mark.maxX() - mark.minX() > g || mark.maxY() - mark.minY() > g) return false;
        int x = Math.round(mark.centerX()), y = Math.round(mark.centerY());
        if (!paleMarkOverBeam(labels, gray, width, height, x, y, g)
                || !paleMarkOverBeam(labels, raw, width, height, x, y, g)) return false;
        boolean left = false, right = false;
        for (var peer : heads) {
            float dx = (peer.centerX() - x) / g, dy = (peer.centerY() - y) / g;
            if (peer == mark || Math.abs(dx) > 2.65f || dy < 1.9f || dy > 4.2f) continue;
            if (Math.abs(dx) < .72f) return false;
            if (dx < 0) left = true;
            else right = true;
        }
        return left && right;
    }

    // A faint blot can darken through a much darker beam between adjacent attacks.
    // Its apparent descending stem ends in the beam after less than two spaces.
    static boolean paleMarkOverBeam(byte[] labels, byte[] ink, int w, int h, int x, int y, float g) {
        if (!(g >= 10 && g <= 32 && x > 2 * g && x + 2 * g < w && y > g && y + 2 * g < h)) return false;
        int radius = Math.round(.25f * g), sum = 0, samples = 0;
        for (int j = y - radius; j <= y + radius; j++)
            for (int i = x - radius; i <= x + radius; i++) {
                int k = j * w + i;
                if (labels[k] != OmrMeasurePostProcessor.NOTEHEAD) continue;
                sum += ink[k] & 255;
                samples++;
            }
        if (samples < .17f * g * g || sum < 80 * samples || sum > 162 * samples) return false;
        int middle = sum / samples;
        int dark = 0;
        for (int j = y - radius; j <= y + radius; j++)
            for (int i = x - radius; i <= x + radius; i++)
                if ((ink[j * w + i] & 255) < middle - 32) dark++;
        if (dark > .025f * g * g) return false;
        int beam = 0;
        for (int i = x - Math.round(1.25f * g); i <= x + 1.25f * g; i++) {
            int run = 0;
            for (int j = y + Math.round(.58f * g); j <= y + 1.64f * g; j++) {
                int k = j * w + i;
                if (labels[k] == OmrMeasurePostProcessor.SYMBOL && (ink[k] & 255) <= middle - 32) {
                    if (++run >= .24f * g) { beam++; break; }
                } else run = 0;
            }
        }
        return beam > 1.98f * g;
    }

    /** Recover narrow filled heads when several independent parts show the same segmentation loss. */
    static void recoverEnsembleInk(List<Staff> staffs, List<Component> heads, List<Component> filled,
            List<MeasureRegion> measures, byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        if (staffs.size() < 4 || gray == raw || !sameRaster(gray, raw) || !sameRaster(gray, labels)) return;
        int supported = 0;
        var proposed = new ArrayList<Component>();
        for (var staff : staffs) {
            if (staff.index == 0) {
                supported = 0;
                proposed.clear();
            }
            float g = staff.pitchGap;
            if (staff.count < 4 || g < 10 || g > 24) continue;
            int first = Math.max(Math.round(2*g), Math.round(staff.top - 1.35f*g));
            int last = Math.min(h - 1 - Math.round(2*g), Math.round(staff.bottom + 1.35f*g));
            int d = Math.round(.23f*g);
            var candidates = new ArrayList<Component>();
            for (var bar : measures) {
                if (bar.bottom()*h < staff.top || bar.top()*h > staff.bottom) continue;
                int left = Math.max(Math.round(1.25f*g), Math.round(bar.left()*w));
                int right = Math.min(w - 1 - Math.round(1.25f*g), Math.round(bar.right()*w));
                for (int y = first; y <= last; y++) for (int x = left; x <= right; x++) {
                    int p = y*w + x;
                    if ((gray[p]&255) > 112 || (raw[p]&255) > 161) continue;
                    if ((gray[p-d]&255) > 132 || (gray[p+d]&255) > 132 || (gray[p-d*w]&255) > 132
                            || (gray[p+d*w]&255) > 132) continue;
                    if (!narrowFolioInk(gray, raw, w, h, x, y, g)) continue;
                    if (ensembleNeighbor(heads, x, y, .74f*g, .69f*g, null)) continue;
                    mergeFolioCenter(candidates, x, y, g);
                }
            }
            int start = proposed.size();
            for (var c : candidates) {
                if (c.area() < 2) continue;
                int x = Math.round(c.centerX()), y = Math.round(c.centerY());
                byte label = labels[y*w+x];
                if (label != OmrMeasurePostProcessor.SYMBOL && label != OmrMeasurePostProcessor.STEM_OR_REST) continue;
                if (folioSign(gray, w, x, y, g)) continue;
                // Stacked blobs are often rest curls. Never extend an existing chord from this evidence.
                if (ensembleNeighbor(candidates, c.centerX(), c.centerY(), .66f*g, h, c)
                        || ensembleNeighbor(heads, c.centerX(), c.centerY(), .66f*g, 4*g, null)) continue;
                int r = Math.round(.37f*g);
                proposed.add(new Component(Math.round(.56f*g*g), x-r, x+r, y-r, y+r, c.centerX(), c.centerY()));
            }
            if (proposed.size() - start < 2) proposed.subList(start, proposed.size()).clear();
            else supported++;
            if (staff.index == staff.count - 1 && supported >= 3 && proposed.size() >= 9) {
                heads.addAll(proposed);
                filled.addAll(proposed);
            }
        }
    }

    private static boolean ensembleNeighbor(List<Component> heads, float x, float y, float dx, float dy,
            Component skip) {
        for (var c : heads)
            if (c != skip && Math.abs(c.centerX()-x) < dx && Math.abs(c.centerY()-y) < dy) return true;
        return false;
    }

    private static void mergeFolioCenter(List<Component> candidates, int x, int y, float g) {
        for (int i = 0; i < candidates.size(); i++) {
            var c = candidates.get(i);
            if (Math.abs(c.centerX()-x) >= .65f*g || Math.abs(c.centerY()-y) >= .65f*g) continue;
            int count = c.area() + 1;
            float cx = c.centerX() + (x-c.centerX())/count;
            float cy = c.centerY() + (y-c.centerY())/count;
            candidates.set(i, new Component(count, x, x, y, y, cx, cy));
            return;
        }
        candidates.add(new Component(1, x, x, y, y, x, y));
    }

    // Reject the flank of a broad hollow note and the crossing bars of a sharp or natural.
    static boolean folioSign(byte[] gray, int w, int x, int y, float g) {
        int sides = 0;
        int r = Math.round(.44f*g), limit = Math.round(1.18f*g);
        for (int dir = -1; dir <= 1; dir += 2) {
            int stem = 0;
            for (int i = -r; i <= r; i++) {
                int dark = 0;
                for (int j = r; j <= limit; j++)
                    if ((gray[(y+dir*j)*w+x+i]&255) < 117) dark++;
                stem = Math.max(stem, dark);
            }
            if (stem >= .75f*(limit-r+1)) sides++;
            int wings = 0;
            for (int j = -r; j <= r; j++) {
                int dark = 0;
                for (int i = 0; i <= limit; i++)
                    if ((gray[(y+j)*w+x+dir*i]&255) < 100) dark++;
                if (dark >= .9f*limit) wings++;
            }
            if (wings >= .24f*g) return true;
        }
        return sides == 2;
    }

    /** A compact dark body in both scans, clear flanks, and a sustained shaft on only one side. */
    static boolean narrowFolioInk(byte[] gray, byte[] raw, int w, int h, int x, int y, float g) {
        if (!(g >= 10 && g <= 24 && x >= g && x+g < w && y > 1.8f*g && y+1.8f*g < h)) return false;
        int r = Math.round(.34f*g), filled = 0;
        for (int j = -r; j <= r; j++) for (int i = -r; i <= r; i++) {
            int k = (y+j)*w + x + i;
            if ((gray[k]&255) < 129 && (raw[k]&255) < 162) filled++;
        }
        if (filled < .79f*(2*r+1)*(2*r+1)) return false;
        int edge = Math.round(.62f*g);
        for (int dir = -1; dir <= 1; dir += 2) {
            int side = 0, tip = 0;
            for (int j = -r; j <= r; j++) {
                if ((gray[(y+j)*w+x+dir*edge]&255) < 120) side++;
                if ((gray[(y+dir*edge)*w+x+j]&255) < 120) tip++;
            }
            if (side > .38f*g || tip > .57f*g) return false;
        }
        int lo = Math.round(g*.28f), hi = Math.round(1.62f*g);
        for (int dir = -1; dir <= 1; dir += 2) {
            int occupied = 0;
            for (int j = lo; j <= hi; j++)
                if ((gray[(y-dir*j)*w+x-dir*Math.round(.42f*g)]&255) < 120) occupied++;
            if (occupied > .61f*g) continue;
            for (int off = Math.round(.08f*g); off <= .5f*g; off++) {
                int dark = 0;
                for (int j = lo; j <= hi; j++) {
                    int k = (y-dir*j)*w + x + dir*off;
                    if ((gray[k]&255) < 174 || (gray[k-1]&255) < 174 || (gray[k+1]&255) < 174) dark++;
                }
                if (dark >= .82f*(hi-lo+1)) return true;
            }
        }
        return false;
    }
}
