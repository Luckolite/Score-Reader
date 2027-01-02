// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.CompactLedgerSteps.seamStem;
import static io.github.luckolite.interpreter.ComponentExtraction.componentSlice;
import static io.github.luckolite.interpreter.FilledHeadContours.compactLedgerThird;
import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.LedgerSpaceOwnership.plausibleHead;
import static io.github.luckolite.interpreter.OpposedBeamEvidence.filledBeamEndpointCore;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class MergedHeadGroups {
    private MergedHeadGroups() {}

    static List<Component> sideBySideUnison(
            byte[] labels, byte[] gray, int width, int height, Component head, float gap) {
        float w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        // Compare component bounds on their integer-pixel grid when staff spacing is fractional.
        if (gray == null
                || w < gap * 1.8f
                || w > Math.round(gap * 3.1f)
                || h < gap * .65f
                || h > gap * 1.4f) return List.of();
        int middle = (head.minX() + head.maxX()) / 2;
        Component left = CompactLedgerSteps.horizontalHeadSlice(labels, width, head, head.minX(), middle);
        Component right = CompactLedgerSteps.horizontalHeadSlice(labels, width, head, middle + 1, head.maxX());
        if (left == null
                || right == null
                || Math.abs(left.centerY() - right.centerY()) > gap * .3f
                || left.area() < gap * gap * .35f
                || right.area() < gap * gap * .3f
                || !LedgerSpaceOwnership.hasAttachedStem(labels, width, height, left, gap)
                || !LedgerSpaceOwnership.hasAttachedStem(labels, width, height, right, gap)
                || attachedRawStem(
                                gray,
                                width,
                                height,
                                left,
                                gap,
                                Math.max(1, Math.round(gap * .16f)),
                                205)
                        == null
                || attachedRawStem(
                                gray,
                                width,
                                height,
                                right,
                                gap,
                                Math.max(1, Math.round(gap * .16f)),
                                205)
                        == null) return List.of();
        // Nearby semantic paint can come from a detached bow mark. Each voice must
        // retain a printed shaft attached to its own oval before splitting the attack.
        boolean leftOpen = HollowHeadEvidence.hasOpenCenter(labels, gray, width, height, left, gap);
        boolean rightOpen = HollowHeadEvidence.hasOpenCenter(labels, gray, width, height, right, gap);
        if (leftOpen == rightOpen) return List.of();
        Component hollow = leftOpen ? left : right, filled = leftOpen ? right : left;
        if (!hasRawUnisonHollowCore(gray, width, height, hollow)) return List.of();
        return List.of(filled, hollow);
    }

    // A ledger can fill the valley between two spaces. The lower chord member on
    // that same shaft may then resemble a flag. Require the full bare tail beyond it.
    private static List<Component> ledgerThirdOnBareShaft(byte[] labels, byte[] prepared, byte[] source,
            int width, int height, Component parent, Staff owner, List<Component> heads,
            ExactComponentMembers.Collector collector, IdentityHashMap<Component, TailChordAttack> attacks) {
        if (owner.gap < 9 || owner.gap > 26 || parent.maxY() - parent.minY() < 1.8f * owner.gap
                || parent.maxY() - parent.minY() > 2.6f * owner.gap
                || Math.abs(parent.centerY() - owner.top + owner.gap) > .65f * owner.gap) return List.of();
        var frame = RegionalPitchFrames.localStaffPitch(labels, prepared, width, height, owner, parent);
        float gap = frame[1], ledger = frame[0] - 5 * gap;
        if (gap < 9 || gap > 26 || Math.abs(parent.centerY() - ledger) > .16f * gap) return List.of();
        Component base = null;
        for (var peer : heads) {
            if (peer == parent || Math.abs(peer.centerX() - parent.centerX()) > .42f * gap
                    || peer.centerY() <= parent.maxY() || peer.centerY() > frame[0]) continue;
            if (base != null || Math.abs(peer.centerY() - frame[0] + gap) > .16f * gap
                    || !plausibleHead(peer, gap)) return List.of();
            base = peer;
        }
        if (base == null) return List.of();
        int cut = Math.round(ledger);
        var top = componentSlice(labels, width, parent, parent.minY(), cut);
        var middle = componentSlice(labels, width, parent, cut + 1, parent.maxY());
        if (top == null || middle == null || Math.abs(top.centerY() - ledger + gap * .5f) > .12f * gap
                || Math.abs(middle.centerY() - ledger - gap * .5f) > .12f * gap) return List.of();
        int previous = -1;
        for (var ink : List.of(prepared, source)) {
            if (!FilledHeadContours.pairedFilledHeads(labels, ink, width, height, parent, top, middle, gap)
                    || !FilledHeadContours.filledThirdCore(labels, ink, width, base, gap)
                    || SingleShaftChords.directionalVoiceShaft(ink, width, height, top, gap, -1) != null) return List.of();
            int threshold = BeamInkThreshold.at(ink, width, height,
                    Math.round(parent.centerX()), parent.minY(), parent.maxY(), gap);
            float line = LedgerLineEvidence.printedLedgerLine(ink, width, height, parent, ledger, gap, true, threshold);
            if (!Float.isFinite(line) || Math.abs(line - ledger) > .14f * gap) return List.of();
            int end = BeamCountEvidence.plainTail(ink, width, height, Math.round(top.centerX()), Math.round(top.centerY()),
                    Math.round(base.centerX()), Math.round(base.centerY()), gap, true);
            if (end < 0 || previous >= 0 && Math.abs(end - previous) > gap * .18f) return List.of();
            previous = end;
        }
        var lineage = collector == null ? null : collector.beginSplit(parent, labels, width);
        if (collector != null && lineage == null) return List.of();
        var parts = List.of(componentSlice(labels, width, parent, parent.minY(), cut, lineage),
                componentSlice(labels, width, parent, cut + 1, parent.maxY(), lineage));
        if (lineage != null && !lineage.commit(parts)) return List.of();
        var attack = new TailChordAttack(0, parent.centerX());
        for (var part : parts) attacks.put(part, attack);
        attacks.put(base, attack);
        return parts;
    }

    static List<Component> splitTerminalHeadGroup(byte[] labels, byte[] prepared, byte[] source,
            int width, int height, Component parent, List<Staff> staffs, List<Component> heads,
            ExactComponentMembers.Collector collector, IdentityHashMap<Component, TailChordAttack> sharedBeams) {
        var existing = splitTerminalUpThird(labels, prepared, source, width, height,
                parent, staffs, heads, collector);
        if (!existing.isEmpty() || !sameRaster(source, prepared) || source == prepared) return existing;

        var owner = nearestHeadStaff(staffs, parent.centerY());
        if (owner != null && owner.count == 2 && owner.index == 1) {
            var triad = ledgerThirdOnBareShaft(labels, prepared, source, width, height,
                    parent, owner, heads, collector, sharedBeams);
            if (!triad.isEmpty()) return triad;
        }
        var frame = owner == null ? null : owner.provedContinuation;
        if (frame == null || !frame.continuationSuffixOnly || frame.verifiedSuffix == null
                || parent.centerX() < frame.continuationStart
                || parent.centerX() >= frame.continuationEnd) return List.of();
        float[] local = frame.verifiedSuffix.at(parent.centerX());
        if (local == null) return List.of();
        float gap = local[1];
        int bodyHeight = parent.maxY() - parent.minY() + 1;
        if (bodyHeight < gap * 1.65f || bodyHeight > gap * 2.3f
                || parent.maxX() - parent.minX() + 1 > gap * 1.85f) return List.of();
        int[] originalStem = attachedRawStem(source, width, height, parent, gap);
        int[] preparedStem = attachedRawStem(prepared, width, height, parent, gap);
        if (!matchedTailDownstem(originalStem, preparedStem, gap)) return List.of();

        int stemX = Math.round((originalStem[0] + preparedStem[0]) * .5f);
        int stemEnd = Math.min(originalStem[1], preparedStem[1]);
        int verifiedBeams = 0;
        Component lower = null;
        for (int step = (int) Math.ceil(2 * (local[0] - parent.maxY() - gap * 1.6f) / gap);
                step <= (int) Math.floor(2 * (local[0] - parent.maxY() - gap * .65f) / gap); step++) {
            int y = Math.round(local[0] - step * gap / 2);
            if (step < 0 || step > 8 || stemEnd - y < gap * .8f
                    || !tailHeadNeck(source, prepared, width, parent.maxY(), y, stemX, gap)) continue;
            for (int sideways : new int[]{0, -1, 1, -2, 2}) {
                int x = Math.round(parent.centerX() - gap * .22f) + sideways;
                if (heads.stream().anyMatch(other -> other != parent && plausibleHead(other, gap)
                        && Math.abs(other.centerX() - x) < gap * .9f && Math.abs(other.centerY() - y) < gap * .6f))
                    continue;
                int side = Math.round(gap * .58f), rise = Math.round(gap * .46f);
                var body = new Component(Math.round(gap * gap * .96f), x - side, x + side, y - rise, y + rise, x, y);
                if (!filledBeamEndpointCore(source, width, height, body, gap)
                        || !filledBeamEndpointCore(prepared, width, height, body, gap)
                        || !printedFilledOval(source, width, body, gap)
                        || !printedFilledOval(prepared, width, body, gap)) continue;
                int[] raw = attachedRawStem(source, width, height, body, gap);
                int[] corrected = attachedRawStem(prepared, width, height, body, gap);
                if (!matchedTailDownstem(raw, corrected, gap)
                        || Math.abs(stemX - raw[0]) > gap * .43f
                        || Math.abs(stemX - corrected[0]) > gap * .43f) continue;
                if (lower != null) return List.of();
                if (Math.abs(raw[0] - corrected[0]) <= gap * .16f
                        && Math.abs(raw[1] - corrected[1]) <= gap * .26f) {
                    var rhythmStaff = new Staff(local[0] - 4 * gap, local[0], gap);
                    int a = BeamCountEvidence.detectBeamCount(labels, source, width, height, body, rhythmStaff, false, false, raw);
                    int b = BeamCountEvidence.detectBeamCount(labels, prepared, width, height, body, rhythmStaff, false, false, corrected);
                    if (a > 0 && a == b) verifiedBeams = a;
                }
                lower = body;
                break;
            }
        }
        if (lower == null) return List.of();
        var lobes = refitMergedTailPair(labels, prepared, source, width, height, parent, frame, local, collector);
        var chord = lobes.isEmpty() ? List.of(parent, lower) : List.of(lobes.get(0), lobes.get(1), lower);
        if (verifiedBeams > 0) {
            var attack = new TailChordAttack(verifiedBeams, parent.centerX());
            for (var head : chord) sharedBeams.put(head, attack);
        }
        return chord;
    }

    private record ChordInkSample(float x, float y, float step, boolean sourceInk, boolean preparedInk) {}

    private record TailPair(int upper, int lower, float x, float slope, float source, float prepared) {
        float score() { return (source + prepared) * .5f; }
    }

    /** Fit filled head outlines in source staff coordinates without using the merged head's step. */
    private static List<Component> refitMergedTailPair(byte[] labels, byte[] prepared, byte[] source,
            int width, int height, Component parent, SelectedMeasureOrigins.PhysicalMember frame,
            float[] phase, ExactComponentMembers.Collector collector) {
        float gap = phase[1], middle = 2 * (phase[0] - parent.centerY()) / gap;
        int left = Math.max(0, Math.round(parent.centerX() - gap * .55f));
        int right = Math.min(width - 1, Math.round(parent.centerX() + gap * 1.43f));
        int top = Math.max(0, parent.minY() - Math.round(gap * .35f));
        int bottom = Math.min(height - 1, parent.maxY() + Math.round(gap * .26f));
        var samples = new ArrayList<ChordInkSample>();
        int rawCount = 0, preparedCount = 0;
        for (int x = left; x <= right; x++) {
            var local = frame.track.at(x);
            for (int y = top; y <= bottom; y++) {
                float step = 2 * (local[0] - y) / local[1];
                if (Math.abs(step - middle) > 2.4f || Math.abs(step / 2 - Math.round(step / 2)) <= .13f)
                    continue;
                boolean a = (source[y * width + x] & 255) < 153;
                boolean b = (prepared[y * width + x] & 255) < 145;
                if (a) rawCount++;
                if (b) preparedCount++;
                samples.add(new ChordInkSample(x, y, step, a, b));
            }
        }
        if (rawCount < gap * gap * .55f || preparedCount < gap * gap * .55f) return List.of();
        TailPair best = null;
        float rivalRaw = 0, rivalPrepared = 0;
        var fits = new ArrayList<TailPair>();
        int low = (int) Math.ceil(middle - 2), high = (int) Math.floor(middle + 2.25f);
        for (int a = low; a <= high; a++)
            for (int b = a; b <= Math.min(high, a + 3); b++) {
                if (a < 0 || b > 8) continue;
                var fit = bestTailPair(samples, rawCount, preparedCount, parent, gap, middle, b, a);
                if (fit == null) continue;
                fits.add(fit);
                if (a != b && (best == null || fit.score() > best.score())) best = fit;
            }
        if (best == null || best.source < .83f || best.prepared < .83f) return List.of();
        for (var fit : fits) {
            if (fit.upper == best.upper && fit.lower == best.lower) continue;
            rivalRaw = Math.max(rivalRaw, fit.source);
            rivalPrepared = Math.max(rivalPrepared, fit.prepared);
        }
        if (best.source - rivalRaw < .035f || best.prepared - rivalPrepared < .035f) return List.of();
        var lineage = collector == null ? null : collector.beginSplit(parent, labels, width);
        float hiY = phase[0] - best.upper * gap / 2, loY = phase[0] - best.lower * gap / 2;
        int cut = Math.round((hiY + loY) * .5f);
        var hi = componentSlice(labels, width, parent, parent.minY(), cut, lineage);
        var lo = componentSlice(labels, width, parent, cut + 1, parent.maxY(), lineage);
        if (hi == null || lo == null || !plausibleHead(hi, gap) || !plausibleHead(lo, gap)) return List.of();
        var split = List.of(hi, lo);
        return lineage == null || lineage.commit(split) ? split : List.of();
    }

    private static TailPair bestTailPair(List<ChordInkSample> samples, int rawCount, int preparedCount,
            Component parent, float gap, float middle, int upper, int lower) {
        TailPair best = null;
        for (float width : new float[]{.58f, .67f, .76f})
            for (float height : new float[]{.75f, .90f, 1.05f, 1.18f})
                for (float slope : new float[]{-.25f, -.12f, 0, .12f})
                    for (int shift = -1; shift <= 2; shift++) {
                        float origin = parent.centerX() + shift;
                        int pixels = 0, raw = 0, prepared = 0;
                        for (var pixel : samples) {
                            float dx = pixel.x - origin - slope * (pixel.y - parent.centerY());
                            if (!tailOval(dx, pixel.step, upper, middle, width * gap, height)
                                    && !tailOval(dx, pixel.step, lower, middle, width * gap, height)) continue;
                            pixels++;
                            if (pixel.sourceInk) raw++;
                            if (pixel.preparedInk) prepared++;
                        }
                        var fit = new TailPair(upper, lower, origin, slope,
                                2f * raw / (pixels + rawCount), 2f * prepared / (pixels + preparedCount));
                        if (best == null || fit.score() > best.score()) best = fit;
                    }
        return best;
    }

    private static boolean tailOval(float dx, float step, int center, float middle, float width, float height) {
        float x = dx - .65f * (center - middle);
        float y = step - center - .12f * x;
        return x * x / (width * width) + y * y / (height * height) <= 1f;
    }

    private static boolean matchedTailDownstem(int[] raw, int[] prepared, float gap) {
        return raw != null && prepared != null && raw[2] == 1 && prepared[2] == 1
                && Math.abs(raw[0] - prepared[0]) <= gap * .28f;
    }

    private static boolean tailHeadNeck(byte[] source, byte[] prepared, int width,
            int upperBottom, int y, int stemX, float gap) {
        int left = stemX + Math.round(gap * .40f);
        int right = left + Math.round(gap * .64f);
        int consecutive = 0;
        for (int row = upperBottom + 1; row <= y - gap * .48f; row++) {
            int raw = 0, normalized = 0;
            for (int x = left; x <= right; x++) {
                if ((source[row * width + x] & 255) < 153) raw++;
                if ((prepared[row * width + x] & 255) < 153) normalized++;
            }
            if (raw <= (right - left + 1) * .5f && normalized <= (right - left + 1) * .5f) {
                if (++consecutive >= 2) return true;
            } else consecutive = 0;
        }
        return false;
    }

    /** Two neighboring thirds and a closed pair of beam rails establish the final upstem third. */
    private static List<Component> splitTerminalUpThird(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component parent,
            List<Staff> staffs, List<Component> heads, ExactComponentMembers.Collector collector) {
        if (gray == null || raw == null || gray.length != raw.length) return List.of();
        var staff = nearestHeadStaff(staffs, parent.centerY());
        if (staff == null || staff.count != 1 || staff.gap < 12 || staff.gap > 24
                || !compactLedgerThird(parent, staff.gap, 2.35f)) return List.of();
        float gap = staff.gap;
        if (parent.centerY() < staff.bottom - 1.15f * gap
                || parent.centerY() > staff.bottom + .38f * gap) return List.of();
        int cut = (parent.minY() + parent.maxY()) / 2;
        var upper = componentSlice(labels, width, parent, parent.minY(), cut);
        var lower = componentSlice(labels, width, parent, cut + 1, parent.maxY());
        int[] axis = sharedFilledThirdShaft(gray, width, height, upper, lower, gap, true, -1);
        if (axis == null || !Arrays.equals(axis,
                sharedFilledThirdShaft(raw, width, height, upper, lower, gap, true, -1))) return List.of();
        var previous = linkedFilledThirdPeer(labels, gray, width, height, parent, staff, heads, -1, -1);
        if (previous == null || !Arrays.equals(previous.axis(),
                neighboringThirdShaft(labels, raw, width, height, previous.parent(), staff, -1))) return List.of();
        var earlier = linkedFilledThirdPeer(labels, gray, width, height, previous.parent(), staff, heads, -1, -1);
        if (earlier == null || !Arrays.equals(earlier.axis(),
                neighboringThirdShaft(labels, raw, width, height, earlier.parent(), staff, -1))) return List.of();
        if (!LinkedFilledThirds.joinedUp(gray, width, gap, earlier.axis(), previous.axis())
                || !LinkedFilledThirds.joinedUp(raw, width, gap, earlier.axis(), previous.axis())
                || !LinkedFilledThirds.endsUp(gray, width, gap, previous.axis(), axis)
                || !LinkedFilledThirds.endsUp(raw, width, gap, previous.axis(), axis)) return List.of();
        if (collector == null) return List.of(upper, lower);
        var lineage = collector.beginSplit(parent, labels, width);
        if (lineage == null) return List.of();
        var parts = List.of(
                componentSlice(labels, width, parent, parent.minY(), cut, lineage),
                componentSlice(labels, width, parent, cut + 1, parent.maxY(), lineage));
        return lineage.commit(parts) ? parts : List.of();
    }

    /** Two filled heads and a closed four-chord double beam can establish a fused opening third. */
    static List<Component> splitOpeningDownThird(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component parent,
            List<Staff> staffs, List<Component> heads, List<MeasureRegion> measures,
            ExactComponentMembers.Collector collector) {
        if (gray == null || raw == null || gray.length != raw.length) return List.of();
        var staff = nearestHeadStaff(staffs, parent.centerY());
        if (staff == null || staff.count != 1 || staff.gap < 12 || staff.gap > 24
                || !compactLedgerThird(parent, staff.gap, 2.34f)) return List.of();
        float gap = staff.gap;
        if (parent.centerY() < staff.top - gap || parent.centerY() > staff.top + .18f * gap)
            return List.of();
        MeasureRegion bar = null;
        for (var region : measures) {
            float inset = parent.centerX() - region.left() * width;
            if (inset >= .85f * gap && inset <= 2.15f * gap
                    && parent.centerY() >= region.top() * height
                    && parent.centerY() <= region.bottom() * height) {
                if (bar != null) return List.of();
                bar = region;
            }
        }
        if (bar == null) return List.of();
        int cut = (parent.minY() + parent.maxY()) / 2;
        var upper = componentSlice(labels, width, parent, parent.minY(), cut);
        var lower = componentSlice(labels, width, parent, cut + 1, parent.maxY());
        var frame = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, staff, parent);
        if (upper == null || lower == null) return List.of();
        float step = (frame[0] - lower.centerY()) * 2 / frame[1];
        float highStep = (frame[0] - upper.centerY()) * 2 / frame[1];
        if (Math.abs(step - Math.round(step)) > .20f || Math.abs(highStep - Math.round(step) - 2) > .20f)
            return List.of();
        var grayAxis = sharedFilledThirdShaft(gray, width, height, upper, lower, gap, true);
        if (grayAxis == null || !Arrays.equals(grayAxis,
                sharedFilledThirdShaft(raw, width, height, upper, lower, gap, true))) return List.of();
        var columns = new ClosedFourDyadBeam.Head[4];
        columns[0] = new ClosedFourDyadBeam.Head(parent.centerX(), upper.centerY(), lower.centerY());
        var previous = parent;
        for (int i = 1; i < 4; i++) {
            Component found = null;
            for (var peer : heads) {
                float dx = peer.centerX() - previous.centerX();
                if (dx < 1.55f * gap || dx > 2.65f * gap || peer.centerX() >= bar.right() * width
                        || Math.abs(peer.centerY() - previous.centerY()) > 1.43f * gap
                        || peer.maxY() - peer.minY() + 1 < 1.65f * gap
                        || peer.maxY() - peer.minY() + 1 > 2.45f * gap
                        || peer.maxX() - peer.minX() + 1 < 1.10f * gap
                        || peer.maxX() - peer.minX() + 1 > 1.65f * gap) continue;
                if (found != null) return List.of();
                found = peer;
            }
            if (found == null) return List.of();
            int peerCut = (found.minY() + found.maxY()) / 2;
            var hi = componentSlice(labels, width, found, found.minY(), peerCut);
            var lo = componentSlice(labels, width, found, peerCut + 1, found.maxY());
            if (hi == null || lo == null) return List.of();
            columns[i] = new ClosedFourDyadBeam.Head(found.centerX(), hi.centerY(), lo.centerY());
            previous = found;
        }
        if (!ClosedFourDyadBeam.provesAcrossDistinctStaffRules(gray, width, height, columns, gap, frame[0], 1)
                || !ClosedFourDyadBeam.provesAcrossDistinctStaffRules(
                        raw, width, height, columns, gap, frame[0], 1)) return List.of();
        if (collector == null) return List.of(upper, lower);
        var lineage = collector.beginSplit(parent, labels, width);
        if (lineage == null) return List.of();
        var parts = List.of(componentSlice(labels, width, parent, parent.minY(), cut, lineage),
                componentSlice(labels, width, parent, cut + 1, parent.maxY(), lineage));
        return lineage.commit(parts) ? parts : List.of();
    }

    /** A ledger-bound third can have a full-height mask even when both noteheads are printed. */
    static List<Component> splitWidelyBeamedLedgerThird(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component parent,
            List<Staff> staffs, List<Component> heads, List<MeasureRegion> measures,
            ExactComponentMembers.Collector collector) {
        return splitRailOwnedThird(labels, gray, raw, width, height, parent, staffs, heads,
                measures, collector, false);
    }

    /** A filled midpoint mask can conceal a third even with two independently attached beam rails. */
    static List<Component> splitRailOwnedThird(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component parent,
            List<Staff> staffs, List<Component> heads, List<MeasureRegion> measures,
            ExactComponentMembers.Collector collector, boolean staffAdjacent) {
        if (gray == null || raw == null || gray.length != raw.length) return List.of();
        var staff = nearestHeadStaff(staffs, parent.centerY());
        if (staff == null || staff.count != 1 || staff.gap < 12 || staff.gap > 24) return List.of();
        float gap = staff.gap;
        float minHeight = staffAdjacent ? .85f : 2.9f;
        float maxHeight = staffAdjacent ? 2.9f : 5.1f;
        if (!compactLedgerThird(parent, gap, 2.42f)
                || parent.centerY() > staff.top - minHeight * gap || parent.centerY() < staff.top - maxHeight * gap)
            return List.of();
        MeasureRegion bar = null;
        for (var region : measures) {
            if (parent.centerX() <= region.left() * width || parent.centerX() >= region.right() * width
                    || parent.centerY() < region.top() * height - 3f * gap
                    || parent.centerY() >= region.bottom() * height) continue;
            if (bar != null) return List.of();
            bar = region;
        }
        if (bar == null) return List.of();
        int cut = (parent.minY() + parent.maxY()) / 2;
        var upper = componentSlice(labels, width, parent, parent.minY(), cut);
        var lower = componentSlice(labels, width, parent, cut + 1, parent.maxY());
        if (upper == null || lower == null) return List.of();
        if (staffAdjacent && !agreesOnThirdPitch(
                labels, gray, raw, width, height, staff, parent, upper, lower)) return List.of();
        for (var ink : List.of(gray, raw)) {
            var budget = new PrintedBeamShafts.Budget(100_000);
            var target = wideLedgerThirdShaft(ink, width, height, upper, lower, gap, budget);
            if (target == null) return List.of();
            var left = linkedWideLedgerThird(labels, ink, width, height, heads, bar, parent, target, -1, gap, budget, staffAdjacent);
            var right = linkedWideLedgerThird(labels, ink, width, height, heads, bar, parent, target, 1, gap, budget, staffAdjacent);
            if (left == null && right == null) return List.of();
            if (left == null || right == null) {
                var single = left == null ? right : left;
                int direction = left == null ? 1 : -1;
                if (linkedWideLedgerThird(labels, ink, width, height, heads, bar, single.head(), single.shaft(),
                        direction, gap, budget, staffAdjacent) == null) return List.of();
            }
        }
        if (collector == null) return List.of(upper, lower);
        var lineage = collector.beginSplit(parent, labels, width);
        if (lineage == null) return List.of();
        var parts = List.of(componentSlice(labels, width, parent, parent.minY(), cut, lineage),
                componentSlice(labels, width, parent, cut + 1, parent.maxY(), lineage));
        return lineage.commit(parts) ? parts : List.of();
    }

    private static boolean agreesOnThirdPitch(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Staff staff, Component parent, Component upper, Component lower) {
        int predicted = Integer.MIN_VALUE;
        for (var ink : List.of(gray, raw)) {
            var fit = RegionalPitchFrames.localStaffPitch(labels, ink, width, height, staff, parent);
            float low = (fit[0] - lower.centerY()) * 2 / fit[1];
            float high = (fit[0] - upper.centerY()) * 2 / fit[1];
            int step = Math.round(low);
            if (Math.abs(low - step) > .23f || Math.abs(high - step - 2) > .23f
                    || predicted != Integer.MIN_VALUE && step != predicted) return false;
            predicted = step;
        }
        return true;
    }

    private record LedgerThirdBeam(Component head, PrintedBeamShafts.Shaft shaft) {}

    private static LedgerThirdBeam linkedWideLedgerThird(byte[] labels, byte[] ink, int width, int height,
            List<Component> heads, MeasureRegion bar, Component parent, PrintedBeamShafts.Shaft axis,
            int direction, float gap, PrintedBeamShafts.Budget budget, boolean staffAdjacent) {
        Component closest = null;
        float distance = 5.65f * gap;
        for (var peer : heads) {
            float dx = direction * (peer.centerX() - parent.centerX());
            if (dx < 1.8f * gap || dx >= distance || Math.abs(peer.centerY() - parent.centerY()) > 1.33f * gap
                    || peer.centerX() <= bar.left() * width || peer.centerX() >= bar.right() * width
                    || !compactLedgerThird(peer, gap, 2.42f)) continue;
            closest = peer;
            distance = dx;
        }
        if (closest == null) return null;
        int cut = (closest.minY() + closest.maxY()) / 2;
        var above = componentSlice(labels, width, closest, closest.minY(), cut);
        var below = componentSlice(labels, width, closest, cut + 1, closest.maxY());
        var shaft = wideLedgerThirdShaft(ink, width, height, above, below, gap, budget);
        if (shaft == null && staffAdjacent)
            shaft = staffAdjacentThirdPeerShaft(ink, width, height, above, below, gap, budget);
        return shaft != null && WrappedEighthTriplets.matchesBeamRails(ink, width, height,
                direction < 0 ? shaft : axis, direction < 0 ? axis : shaft, gap, 2)
                ? new LedgerThirdBeam(closest, shaft) : null;
    }

    private static PrintedBeamShafts.Shaft staffAdjacentThirdPeerShaft(
            byte[] ink, int width, int height, Component upper, Component lower,
            float gap, PrintedBeamShafts.Budget budget) {
        var upperShaft = FilledHeadContours.beamedThirdShaft(ink, width, height, upper, lower, gap, budget);
        if (upperShaft != null) return upperShaft;
        var axis = sharedFilledThirdShaft(ink, width, height, upper, lower, gap, false);
        if (axis == null) return null;
        var shaft = UpperLedgerEvidence.downShaft(ink, width, height, lower, gap, budget);
        if (shaft == null || budget.refused() || Math.abs(axis[0] - shaft.left()) > 2) return null;
        // A continuing rule can lengthen the raw shaft. The two connecting rails
        // still have to corroborate the shorter endpoint before the peer is used.
        int excess = axis[1] - shaft.endY();
        return excess >= 0 && excess <= gap * .45f ? shaft : null;
    }

    private static PrintedBeamShafts.Shaft wideLedgerThirdShaft(byte[] ink, int width, int height,
            Component upper, Component lower, float gap, PrintedBeamShafts.Budget budget) {
        var axis = sharedFilledThirdShaft(ink, width, height, upper, lower, gap, false);
        if (axis == null) return null;
        var shaft = UpperLedgerEvidence.downShaft(ink, width, height, lower, gap, budget);
        return shaft != null && !budget.refused() && Math.abs(axis[0] - shaft.left()) <= 2
                && Math.abs(axis[1] - shaft.endY()) <= 2 ? shaft : null;
    }

    static LinkedThird linkedFilledThirdPeer(
            byte[] labels, byte[] gray, int width, int height, Component parent,
            Staff staff, List<Component> heads, int side) {
        return linkedFilledThirdPeer(labels, gray, width, height, parent, staff, heads, side, 1);
    }

    private static LinkedThird linkedFilledThirdPeer(
            byte[] labels, byte[] gray, int width, int height, Component parent,
            Staff staff, List<Component> heads, int side, int direction) {
        float gap = staff.gap;
        LinkedThird result = null;
        for (var peer : heads) {
            float dx = (peer.centerX() - parent.centerX()) * side;
            float dy = Math.abs(peer.centerY() - parent.centerY());
            if (dx < gap * 1.85f || dx > gap * 3.05f
                    || dy < gap * .33f || dy > gap * .65f
                    || peer.maxY() - peer.minY() + 1 < gap * 1.75f
                    || peer.maxY() - peer.minY() + 1 > gap * (direction < 0 ? 2.35f : 2.25f)
                    || peer.maxX() - peer.minX() + 1 < gap * 1.12f
                    || peer.maxX() - peer.minX() + 1 > gap * 1.65f) continue;
            var shaft = neighboringThirdShaft(labels, gray, width, height, peer, staff, direction);
            if (shaft != null) {
                if (result != null) return null;
                result = new LinkedThird(peer, shaft);
            }
        }
        return result;
    }

    private static int[] neighboringThirdShaft(byte[] labels, byte[] gray, int width, int height,
            Component parent, Staff staff, int direction) {
        var original = StackedHeadSplitting.splitRegularStack(labels, width, parent, staff);
        if (original.size() == 2)
            return sharedFilledThirdShaft(gray, width, height, original.get(0), original.get(1), staff.gap, false, direction);
        int cut = (parent.minY() + parent.maxY()) / 2;
        return sharedFilledThirdShaft(gray, width, height,
                componentSlice(labels, width, parent, parent.minY(), cut),
                componentSlice(labels, width, parent, cut + 1, parent.maxY()), staff.gap, true, direction);
    }

    static int[] sharedFilledThirdShaft(byte[] gray, int width, int height,
            Component a, Component b, float gap, boolean requireOval) {
        return sharedFilledThirdShaft(gray, width, height, a, b, gap, requireOval, 1);
    }

    private static int[] sharedFilledThirdShaft(byte[] gray, int width, int height,
            Component a, Component b, float gap, boolean requireOval, int direction) {
        if (a == null || b == null || Math.abs(a.centerX() - b.centerX()) > gap * .13f
                || b.centerY() - a.centerY() < gap * .83f || b.centerY() - a.centerY() > gap * 1.13f
                || !filledBeamEndpointCore(gray, width, height, a, gap)
                || !filledBeamEndpointCore(gray, width, height, b, gap)
                || requireOval && (!printedFilledOval(gray, width, a, gap)
                        || !printedFilledOval(gray, width, b, gap)))
            return null;
        int[] x = attachedRawStem(gray, width, height, a, gap, 2, 170);
        int[] y = attachedRawStem(gray, width, height, b, gap, 2, 170);
        if (x == null || y == null || x[2] != direction || y[2] != direction
                || Math.abs(x[0] - y[0]) > 2 || Math.abs(x[1] - y[1]) > 2) return null;
        float exposedStem = direction > 0 ? Math.min(x[1], y[1]) - b.centerY()
                : a.centerY() - Math.max(x[1], y[1]);
        if (exposedStem < gap * 2.15f) return null;
        return x;
    }

    /** Register only the actual exhaustive producer traversal, before the collector seals. */
    static List<Component> captureStemlessWholeUnison(
            byte[] labels, byte[] gray, int width, int height, Component head, float gap,
            ExactComponentMembers.Collector collector) {
        List<Component> chosen = FilledHeadContours.stemlessWholeUnison(labels, gray, width, height, head, gap);
        if (chosen.isEmpty()) return List.of();
        var split = collector.beginSplit(head, labels, width);
        if (split == null) return List.of();
        List<Component> captured = new ArrayList<>();
        for (Component part : chosen) {
            Component child = CompactLedgerSteps.horizontalHeadSlice(labels, width, head, part.minX(), part.maxX(), split);
            if (child == null) return List.of();
            captured.add(child);
        }
        return split.commit(captured) ? List.copyOf(captured) : List.of();
    }

    /** Only a previously rejected remote compound can acquire this exact two-shaft ledger route. */
    static List<Component> captureLedgerHalfUnison(
            byte[] labels, byte[] gray, int width, int height, Component parent, Staff owner,
            List<Staff> staffs, ExactComponentMembers.Collector collector, long[] work) {
        if (work == null || work.length == 0 || work[0] < 1) return List.of();
        work[0]--;
        float gap = owner.pitchGap;
        long pixels = ((long) parent.maxX() - parent.minX() + 1) * (parent.maxY() - parent.minY() + 1);
        float top = owner.pitchBottom - 4 * gap;
        float remote = Math.max(top - parent.centerY(), parent.centerY() - owner.pitchBottom) / gap;
        if (gray == null || !Float.isFinite(gap + remote) || gap < 8 || remote <= 1.8f
                || remote > 4.5f || pixels < 1 || pixels > 4096
                || parent.maxX() - parent.minX() + 1 < gap * 1.8f
                || parent.maxX() - parent.minX() + 1 > Math.round(gap * 3.1f)
                || parent.maxY() - parent.minY() + 1 < gap * .65f
                || parent.maxY() - parent.minY() + 1 > gap * 1.4f) return List.of();
        long cost = (long) Math.ceil(2048 * gap * gap + 128 * pixels + 4096);
        if (cost > work[0]) { work[0] = 0; return List.of(); }
        work[0] -= cost;
        if (UpperLedgerEvidence.hasLedgerInk(gray, width, height, parent, gap, false)
                || CrossedChordRecovery.hasHeadLedgerSupport(labels, gray, width, height, parent, owner, false, staffs))
            return List.of();
        List<Component> chosen = sideBySideUnison(labels, gray, width, height, parent, gap);
        if (chosen.size() != 2 || !printedFilledOval(gray, width, chosen.get(0), gap)) return List.of();
        for (Component part : chosen)
            if (!UpperLedgerEvidence.hasLedgerInk(gray, width, height, part, gap, false)
                    || !LedgerHeadRecovery.hasInnerLedgerInk(gray, width, height, part, owner, false)
                    || !CrossedChordRecovery.hasHeadLedgerSupport(labels, gray, width, height, part, owner, false, staffs))
                return List.of();
        var split = collector.beginSplit(parent, labels, width);
        if (split == null) return List.of();
        List<Component> children = new ArrayList<>();
        for (Component part : chosen) {
            Component child = CompactLedgerSteps.horizontalHeadSlice(labels, width, parent, part.minX(), part.maxX(), split);
            if (child == null) return List.of();
            children.add(child);
        }
        return split.commit(children) ? List.copyOf(children) : List.of();
    }

    /** Exact raw-light islands identify a physical whole counter across candidate seams. */
    static List<Integer> wholeUnisonOpening(
            byte[] gray, int stride, Component head, float gap) {
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        boolean[] seen = new boolean[w * h];
        int[] queue = new int[w * h];
        List<Integer> opening = new ArrayList<>();
        for (int seed = 0; seed < w * h; seed++) {
            if (seen[seed] || (gray[(head.minY() + seed / w) * stride + head.minX() + seed % w] & 255) < 205)
                continue;
            int read = 0, end = 1;
            queue[0] = seed;
            seen[seed] = true;
            boolean edge = false;
            while (read < end) {
                int p = queue[read++], x = p % w, y = p / w;
                edge |= x == 0 || x == w - 1 || y == 0 || y == h - 1;
                for (int delta : new int[] {-1, 1, -w, w}) {
                    int n = p + delta;
                    if (n < 0 || n >= w * h || seen[n]
                            || Math.abs(n % w - x) + Math.abs(n / w - y) != 1) continue;
                    if ((gray[(head.minY() + n / w) * stride + head.minX() + n % w] & 255) >= 205) {
                        seen[n] = true;
                        queue[end++] = n;
                    }
                }
            }
            if (edge || end < Math.max(2, gap * gap * .025f)) continue;
            for (int i = 0; i < end; i++)
                opening.add((head.minY() + queue[i] / w) * stride + head.minX() + queue[i] % w);
        }
        opening.sort(Integer::compareTo);
        return opening;
    }

    /** A white notch above a filled head is not the interior of a second, held oval. */
    static boolean hasRawUnisonHollowCore(
            byte[] gray, int width, int height, Component head) {
        int rx = Math.max(1, Math.round((head.maxX() - head.minX() + 1) * .18f));
        int ry = Math.max(1, Math.round((head.maxY() - head.minY() + 1) * .1f));
        int cx = Math.round(head.centerX()), cy = Math.round(head.centerY());
        int bright = 0, samples = 0;
        for (int y = Math.max(head.minY(), cy - ry); y <= Math.min(head.maxY(), cy + ry); y++)
            for (int x = Math.max(head.minX(), cx - rx); x <= Math.min(head.maxX(), cx + rx); x++) {
                if (x < 0 || x >= width || y < 0 || y >= height) continue;
                samples++;
                if ((gray[y * width + x] & 255) >= 185) bright++;
            }
        if (samples >= 3 && bright >= Math.max(2, Math.round(samples * .34f))) return true;
        // A printed staff rule can fill the centre of an otherwise open oval.
        // Require separate white pockets on both sides of that dark rule;
        // a filled note with only an upper white notch still fails.
        int innerLeft = Math.max(head.minX(), cx - rx), innerRight = Math.min(head.maxX(), cx + rx);
        // The semantic oval centroid can round one pixel below a two-pixel
        // staff rule. Centre the two-pocket proof on the actual dark rule.
        int bestRule = 0, ruleY = cy;
        for (int y = Math.max(head.minY(), cy - 1); y <= Math.min(head.maxY(), cy + 1); y++) {
            int dark = 0;
            for (int x = innerLeft; x <= innerRight; x++)
                if ((gray[y * width + x] & 255) < 130) dark++;
            if (dark > bestRule) {
                bestRule = dark;
                ruleY = y;
            }
        }
        if (bestRule >= (innerRight - innerLeft + 1) * .7f) cy = ruleY;
        int upperStart =
                Math.max(
                        head.minY() + 1,
                        cy - Math.max(3, Math.round((head.maxY() - head.minY() + 1) * .35f)));
        int upperEnd = cy - 2, lowerStart = cy + 2;
        int lowerEnd =
                Math.min(
                        head.maxY() - 1,
                        cy + Math.max(3, Math.round((head.maxY() - head.minY() + 1) * .35f)));
        if (upperEnd < upperStart || lowerEnd < lowerStart) return false;
        int upperWhite = 0,
                lowerWhite = 0,
                upperCount = 0,
                lowerCount = 0,
                darkRule = 0,
                ruleCount = 0;
        for (int x = innerLeft; x <= innerRight; x++) {
            if (x < 0 || x >= width) continue;
            for (int y = upperStart; y <= upperEnd; y++)
                if (y >= 0 && y < height) {
                    upperCount++;
                    if ((gray[y * width + x] & 255) >= 185) upperWhite++;
                }
            for (int y = lowerStart; y <= lowerEnd; y++)
                if (y >= 0 && y < height) {
                    lowerCount++;
                    if ((gray[y * width + x] & 255) >= 185) lowerWhite++;
                }
            if (cy >= 0 && cy < height) {
                ruleCount++;
                if ((gray[cy * width + x] & 255) < 130) darkRule++;
            }
        }
        return upperCount >= 4
                && lowerCount >= 4
                && ruleCount >= 3
                && upperWhite >= Math.max(2, Math.round(upperCount * .3f))
                && lowerWhite >= Math.max(2, Math.round(lowerCount * .1f))
                && darkRule >= Math.round(ruleCount * .7f);
    }

    static OpposedSecond opposedSecond(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, List<Component> seconds, float gap) {
        return opposedSecond(labels, gray, raw, width, height, seconds, gap, null);
    }

    static OpposedSecond opposedSecond(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, List<Component> seconds, float gap, Component end) {
        if (seconds.size() != 2 || !(gap >= 5 && gap <= 16)
                || !sameRaster(gray, raw) || !sameRaster(gray, labels)) return null;
        var left = seconds.get(0);
        var right = seconds.get(1);
        float dy = right.centerY() - left.centerY(), dx = right.centerX() - left.centerX();
        if (dy < .3f * gap || dy > .72f * gap || dx < .75f * gap || dx > 1.55f * gap
                || left.minX() < gap * 2 || right.maxX() + gap * 2 >= width
                || left.minY() < gap * 2 || right.maxY() + gap * 2 >= height) return null;
        int seam = Math.round((left.centerX() + right.centerX()) * .5f);
        int top = Math.min(left.minY(), right.minY()), bottom = Math.max(left.maxY(), right.maxY());
        if (end != null) {
            if (end.maxY() + gap * 2 >= height || end.minX() < gap || end.maxX() + gap >= width
                    || !seamStem(labels, gray, raw, width, height, seam, top, bottom, gap, 1, false)
                    || opposedBody(gray, width, end, gap) != -1
                    || opposedBody(raw, width, end, gap) != -1) return null;
            bottom = end.maxY();
        }
        if (!seamStem(labels, gray, raw, width, height, seam, top, bottom, gap, -1, true)
                || !seamStem(labels, gray, raw, width, height, seam, top, bottom, gap, 1, true)) return null;
        int a = opposedBody(gray, width, left, gap);
        int b = opposedBody(gray, width, right, gap);
        if (a * b != -1 || raw != gray && (a != opposedBody(raw, width, left, gap)
                || b != opposedBody(raw, width, right, gap))) return null;
        return new OpposedSecond(left, a > 0 ? left : right);
    }

    private static int opposedBody(byte[] plane, int width, Component head, float gap) {
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        int r = Math.round(gap * .2f), size = (2 * r + 1) * (2 * r + 1);
        int sum = 0;
        for (int j = -r; j <= r; j++)
            for (int i = -r; i <= r; i++) sum += plane[(y + j) * width + x + i] & 255;
        int slit = HollowChordRecovery.miniatureSlit(plane, width, x, y, gap);
        if (sum > size * 130 && slit > 95) return 1;
        if (sum < size * 55 && slit < 35) return -1;
        return 0;
    }

    // Paired tremolos are resolved by component identity after recognition.
    // Never split or replace a head that has already become an endpoint.
    static java.util.Set<Component> tremoloEndpoints(List<PairedTremoloInk.Pair> pairs,
            Map<Integer, Component> components) {
        if (pairs.isEmpty()) return java.util.Set.of();
        var anchors = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Component, Boolean>());
        for (var pair : pairs) {
            for (int id : pair.firstIds()) anchors.add(components.get(id));
            for (int id : pair.secondIds()) anchors.add(components.get(id));
        }
        return anchors;
    }

    /** A compact third can lose its lower head to the key or symbol mask.
     * Check both lobes and the shaft on the original and prepared paper. */
    private static Component compactLowerThird(Component upper, Staff staff, byte[] labels, byte[] gray,
            byte[] raw, int width, int height) {
        float g = staff.pitchGap;
        if (g < 5 || g > 8 || upper.area() < .5f * g * g || upper.maxX() - upper.minX() + 1 < .75f * g
                || upper.maxX() - upper.minX() + 1 > 1.48f * g || upper.maxY() - upper.minY() + 1 < .8f * g
                || upper.maxY() - upper.minY() + 1 > 1.63f * g) return null;
        float bottom = staff.pitchBottom + staff.pitchSlope * (upper.centerX() - width * .5f);
        int step = Math.round((bottom - upper.centerY()) * 2 / g);
        int x = Math.round(upper.centerX()), y = Math.round(bottom - step * g * .5f);
        if (step < 1 || step > 10 || x < g || x + g >= width || y < g || y + 2.7f * g >= height) return null;
        int r = Math.round(.72f * g), center = Math.round(y + g);
        int mixed = 0;
        for (int row = center - 1; row <= center + 1; row++) {
            for (int col = x - r; col <= x + r; col++) {
                int at = row * width + col;
                if ((labels[at] == OmrMeasurePostProcessor.SYMBOL || labels[at] == OmrMeasurePostProcessor.CLEF_OR_KEY)
                        && (gray[at] & 255) < 130 && (raw[at] & 255) < 130) mixed++;
            }
        }
        if (mixed < 1.8f * g) return null;
        int waist = width;
        for (int row = y - 1; row <= center + 1; row++) {
            int ink = 0;
            for (int col = x - r; col <= x + r; col++) {
                int at = row * width + col;
                if ((raw[at] & 255) < 130 && (gray[at] & 255) < 130) ink++;
            }
            if (ink > 1.48f * g || ink < .36f * g) return null;
            if (row <= y + 1 || row >= center - 1) {
                if (ink < .78f * g) return null;
            } else waist = Math.min(waist, ink);
        }
        if (waist > .84f * g) return null;
        for (int edge : new int[] {Math.round(y - .7f * g), Math.round(y + 1.7f * g)}) {
            int ink = 0;
            for (int col = x - r; col <= x + r; col++) {
                int at = edge * width + col;
                if ((raw[at] & 255) < 130 || (gray[at] & 255) < 130) ink++;
            }
            if (ink > .58f * g) return null;
        }
        int start = Math.round(y + g * 1.55f), end = Math.round(y + g * 2.5f);
        for (int col = x - r; col <= x - .3f * g; col++) {
            int shaft = 0;
            for (int row = start; row < end; row++) {
                int at = row * width + col;
                if (labels[at] == OmrMeasurePostProcessor.STEM_OR_REST
                        && (gray[at] & 255) < 180 && (raw[at] & 255) < 180) shaft++;
            }
            if (shaft < (end - start) * .65f) continue;
            int radius = Math.round(g * .5f);
            return new Component(Math.round(.7f * g * g), x - radius, x + radius,
                    center - radius, center + radius, upper.centerX(), bottom - (step - 2) * g * .5f);
        }
        return null;
    }

    private static void recoverCompactThirds(List<Staff> staffs, List<Component> heads,
            List<Component> filled, byte[] labels, byte[] gray, byte[] raw, int width, int height,
            java.util.Set<Component> protectedHeads) {
        int count = heads.size();
        for (int i = 0; i < count; i++) {
            var upper = heads.get(i);
            var staff = nearestHeadStaff(staffs, upper.centerY());
            if (staff == null || staff.count != 2 || protectedHeads.contains(upper)) continue;
            var partner = compactLowerThird(upper, staff, labels, gray, raw, width, height);
            if (partner == null || filled.contains(upper)) continue;
            float g = staff.pitchGap;
            int fragment = -1;
            for (int j = 0; j < heads.size(); j++) {
                var other = heads.get(j);
                if (other == upper || Math.abs(other.centerX() - partner.centerX()) >= .8f * g
                        || Math.abs(other.centerY() - partner.centerY()) >= .8f * g) continue;
                if (fragment >= 0 || other.area() > .18f * g * g || protectedHeads.contains(other)
                        || Math.abs(other.centerY() - partner.centerY()) > .48f * g) {
                    fragment = -2;
                    break;
                }
                fragment = j;
            }
            if (fragment == -2) continue;
            if (fragment >= 0) {
                filled.remove(heads.set(fragment, partner));
            } else heads.add(partner);
            filled.add(partner);
        }
    }

    // At small scales the two heads may be one symbol with only a small
    // notehead fragment surviving. Hand the complete body to rhythm detection
    // so both pitches use the same center stem, onset and number of flags.
    static void recoverCompactFilledChords(List<Staff> staffs, List<Component> heads,
            List<Component> filled, List<Component> symbols, byte[] labels, byte[] gray,
            byte[] raw, int width, int height, java.util.Set<Component> protectedHeads) {
        if (!sameRaster(gray, raw) || !sameRaster(gray, labels) || !hasCompactStaff(staffs)) return;
        recoverCompactThirds(staffs, heads, filled, labels, gray, raw, width, height, protectedHeads);
        for (var symbol : symbols) {
            if (symbol.area() < 16 || symbol.area() > 160) continue;
            var staff = nearestHeadStaff(staffs, symbol.centerY());
            if (staff == null) continue;
            float g = staff.pitchGap;
            var pair = compactFilledPair(labels, gray, raw, width, height, symbol, g);
            if (pair == null) continue;
            var pieces = pair.heads();
            float x = (pieces.get(0).centerX() + pieces.get(1).centerX()) * .5f;
            float y = (pieces.get(0).centerY() + pieces.get(1).centerY()) * .5f;
            Component fragment = null;
            boolean occupied = false;
            for (var head : heads) {
                // A few detached mask pixels at the rim otherwise survive as
                // an additional note beside the reconstructed chord.
                float reach = head.area() < .25f * g * g ? .9f : .7f;
                if (Math.abs(head.centerX() - x) >= 1.1f * g || Math.abs(head.centerY() - y) >= reach * g) continue;
                if (fragment != null || head.area() > 1.3f * g * g || head.maxX() - head.minX() > 1.75f * g) {
                    occupied = true;
                    break;
                }
                fragment = head;
            }
            if (occupied || fragment != null && protectedHeads.contains(fragment)) continue;
            if (fragment != null) heads.remove(fragment);
            var left = pieces.get(0);
            var right = pieces.get(1);
            var parent = new Component(left.area() + right.area(), left.minX(), right.maxX(),
                    right.minY(), left.maxY(), x, y);
            heads.add(parent);
            filled.add(parent);
        }
    }

    static boolean hasCompactStaff(List<Staff> staffs) {
        for (var staff : staffs)
            if (staff.pitchGap >= 5 && staff.pitchGap <= 8) return true;
        return false;
    }

    static StemmedPair compactFilledPair(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component parent, float gap) {
        float w = parent.maxX() - parent.minX() + 1, h = parent.maxY() - parent.minY() + 1;
        if (!(gap >= 5 && gap <= 8) || w < gap * 1.4f || w > gap * 2.8f
                || h < gap || h > gap * 1.9f || parent.area() < .63f * gap * gap
                || parent.centerX() < 2 * gap || parent.centerX() >= width - 2 * gap
                || parent.centerY() < 3 * gap || parent.centerY() >= height - 3 * gap
                || !sameRaster(gray, raw) || !sameRaster(gray, labels)
                || gray.length != (long) width * height) return null;
        int mid = Math.round(parent.centerY());
        int seam = 0, best = 0, stem = 0;
        for (int x = Math.round(parent.centerX() - .46f * gap); x <= Math.round(parent.centerX() + .46f * gap); x++) {
            for (int direction = -1; direction <= 1; direction += 2) {
                int hits = 0, ink = 0;
                for (int d = Math.round(.92f * gap); d <= Math.round(2.7f * gap); d++) {
                    int at = (mid + d * direction) * width + x;
                    int value = Math.max(gray[at] & 255, raw[at] & 255);
                    if (labels[at] == OmrMeasurePostProcessor.STEM_OR_REST && value < 200) {
                        hits++;
                        ink += 255 - value;
                    }
                }
                // A clef mask can cover a one-pixel shaft. Require a surviving
                // stem seed and a narrow ridge on both source planes.
                if (hits < 1.15f * gap) {
                    if (hits < .4f * gap) continue;
                    int narrow = 0, clef = 0;
                    for (int d = Math.round(.92f * gap); d <= Math.round(2.7f * gap); d++) {
                        int at = (mid + d * direction) * width + x;
                        int value = Math.max(gray[at] & 255, raw[at] & 255);
                        if (value < 170 && Math.min(gray[at - 1] & 255, raw[at - 1] & 255) >= value + 56
                                && Math.min(gray[at + 1] & 255, raw[at + 1] & 255) >= value + 56) {
                            narrow++;
                            if (labels[at] == OmrMeasurePostProcessor.CLEF_OR_KEY) clef++;
                        }
                    }
                    if (clef < .5f * gap || narrow < 1.75f * gap) continue;
                }
                if (stem == direction) return null; // Opposed stems belong to separate voices.
                if (ink > best) {
                    seam = x;
                    best = ink;
                    stem = -direction;
                }
            }
        }
        if (stem == 0) return null;
        float leftY = compactSolidCenter(gray, width, seam, mid, -1, gap);
        float rightY = compactSolidCenter(gray, width, seam, mid, 1, gap);
        float separation = leftY - rightY;
        if (!(separation > .3f * gap && separation < .72f * gap)) return null;
        float axis = (leftY + rightY) * .5f;
        mid = Math.round(axis);
        // Both tilted elliptical cores must be dense. Check the opposite
        // corners for paper so a solid block or touching rest cannot qualify.
        for (int sign = -1; sign <= 1; sign += 2) {
            int core = 0, solid = 0, exterior = 0, clear = 0;
            for (int dx = 1; dx <= Math.round(.98f * gap); dx++) {
                for (int dy = 0; dy <= Math.round(.87f * gap); dy++) {
                    float rx = dx / gap - .55f;
                    float ry = dy / gap - .25f - .35f * rx;
                    if (rx * rx / (.56f * .56f) + ry * ry / (.43f * .43f) < .76f) {
                        int p = (mid - sign * dy) * width + seam + sign * dx;
                        core++;
                        if (Math.max(gray[p] & 255, raw[p] & 255) < 155) solid++;
                    }
                    if (dx > .3f * gap && dy > .45f * gap) {
                        int p = (mid + sign * dy) * width + seam + sign * dx;
                        exterior++;
                        if (Math.min(gray[p] & 255, raw[p] & 255) > 155) clear++;
                    }
                }
            }
            if (solid < .8f * core || clear < .65f * exterior) return null;
        }
        int dx = Math.round(.55f * gap), dy = Math.round(.43f * gap);
        int area = Math.round(gap * gap);
        var left = new Component(area, seam - 2 * dx, seam, mid - dy + Math.round(.25f * gap),
                mid + dy + Math.round(.25f * gap), seam - .55f * gap, axis + .25f * gap);
        var right = new Component(area, seam, seam + 2 * dx, mid - dy - Math.round(.25f * gap),
                mid + dy - Math.round(.25f * gap), seam + .55f * gap, axis - .25f * gap);
        return new StemmedPair(List.of(left, right), stem);
    }

    private static float compactSolidCenter(byte[] gray, int width, int seam, int mid,
            int side, float gap) {
        int total = 0, weighted = 0;
        for (int dx = Math.round(.28f * gap); dx <= .87f * gap; dx++) {
            for (int dy = -Math.round(gap); dy <= Math.round(gap); dy++) {
                int weight = 165 - (gray[(mid + dy) * width + seam + side * dx] & 255);
                if (weight > 0) {
                    weighted += weight * dy;
                    total += weight;
                }
            }
        }
        return total == 0 ? Float.NaN : mid + (float) weighted / total;
    }

    /** A segmented second may keep both heads but lose the single flag on their common stem. */
    static int sharedSecondFlag(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> parts, float gap) {
        if (gray == raw || !sameRaster(gray, raw) || !sameRaster(gray, labels)
                || gray.length != (long) width * height || parts.size() != 2 || gap < 8
                || head.maxX() + gap * 1.4f >= width) return 0;
        Component left = parts.get(0), right = parts.get(1);
        if (left.centerY() <= right.centerY()) return 0;
        int x = Math.round((left.centerX() + right.centerX()) * .5f);
        boolean up = seamStem(labels, gray, raw, width, height, x, head.minY(), head.maxY(), gap, -1, false);
        boolean down = seamStem(labels, gray, raw, width, height, x, head.minY(), head.maxY(), gap, 1, false);
        if (up == down) return 0;
        int direction = up ? 1 : -1;
        if (!seamStem(labels, gray, raw, width, height, x, head.minY(), head.maxY(), gap, -direction, true)
                || !smallSecondFlag(labels, gray, raw, width, height, parts, gap, direction)) return 0;
        for (Component member : parts)
            if (!printedFilledOval(gray, width, member, gap) || !printedFilledOval(raw, width, member, gap)) return 0;
        return direction;
    }

    // Outside-edge flag detection can miss the hook when the shaft is in
    // the middle of a chord. Require an attached root and an outward sweep.
    static boolean smallSecondFlag(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, List<Component> parts, float gap, int direction) {
        var a = parts.get(0);
        var b = parts.get(1);
        int x = Math.round((a.centerX() + b.centerX()) * .5f);
        int mid = Math.round((a.centerY() + b.centerY()) * .5f);
        int length = Math.round(.95f * gap);
        while (length <= gap * 4.8f) {
            int y = mid - length * direction;
            if (y < 0 || y >= height) return false;
            if (Math.max(gray[y * width + x] & 255, raw[y * width + x] & 255) >= 205) break;
            length++;
        }
        length--;
        if (length < gap * 2.8f || length > gap * 4.7f) return false;
        int tip = mid - direction * length;
        int symbols = 0, root = 0, hook = 0;
        for (int dy = 0; dy < gap * 2; dy++) {
            boolean attached = false, curved = false;
            for (int dx = Math.round(.3f * gap); dx <= gap * 1.4f; dx++) {
                int p = (tip + direction * dy) * width + x + dx;
                if (labels[p] != OmrMeasurePostProcessor.SYMBOL
                        || Math.max(gray[p] & 255, raw[p] & 255) >= 165) continue;
                symbols++;
                if (dy < gap && dx <= .55f * gap) attached = true;
                if (dy > gap && dx > .65f * gap && dx <= 1.1f * gap) curved = true;
            }
            if (attached) root++;
            if (curved) hook++;
        }
        if (symbols < .22f * gap * gap) return false;
        if (root >= .5f * gap && hook >= .58f * gap) return true;
        return CurvedFlagEvidence.hasCurvedFlag(labels, gray, width, height, a, gap, x, tip, direction > 0)
                && CurvedFlagEvidence.hasCurvedFlag(labels, raw, width, height, a, gap, x, tip, direction > 0);
    }

    static boolean opposedSecond(DetectedNote low, DetectedNote high) {
        var a = low.event();
        var b = high.event();
        float gap = low.staffGap(), dx = low.head().centerX()-high.head().centerX(), dy = low.head().centerY()-high.head().centerY();
        return a.kind() == ScoreNoteEvent.Kind.PITCHED && a.kind() == b.kind()
                && a.measureIndex() == b.measureIndex() && a.staffIndex() == b.staffIndex()
                && a.staffCount() == b.staffCount() && a.staffStep()+1 == b.staffStep()
                && a.positionInMeasure() == b.positionInMeasure() && a.beamCount() == 1 && b.beamCount() == 1
                && a.visualSize() == ScoreNoteEvent.VisualSize.FULL && a.visualSize() == b.visualSize()
                && !a.tiedFromPrevious() && !b.tiedFromPrevious() && !a.crossStaffBeam() && !b.crossStaffBeam()
                && ((a.articulations() | b.articulations()) & NoteOrnament.GRACE) == 0
                && dx > .9f*gap && dx < 1.55f*gap && dy > .34f*gap && dy < .66f*gap;
    }

    record LinkedThird(Component parent, int[] axis) {}
}
