// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.LedgerHeadRecovery.competingPrintedCore;
import static io.github.luckolite.interpreter.LedgerHeadRecovery.completeUpperLedgerBody;
import static io.github.luckolite.interpreter.LedgerLineEvidence.printedLedgerLine;
import static io.github.luckolite.interpreter.OpposedBeamEvidence.filledBeamEndpointCore;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StaffHeadAssignment.staffForHead;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class UpperLedgerEvidence {
    private UpperLedgerEvidence() {}

    /** In a beamed dyad, a widened first ledger still separates its line from the space above. */
    // A widened first ledger can lie almost two nominal gaps above the
    // staff. Resolve the upper head from the ledger itself and require a
    // continuous left shaft into the lower chord member.
    static int soloLedgerColumn(byte[] gray, byte[] raw, int w, int h, Component head,
            Staff staff, List<Component> heads) {
        float gap = staff.pitchGap;
        if (!(gap >= 10 && gap <= 24) || raw == gray || !sameRaster(gray, raw)
                || staff.top - head.centerY() < .86f * gap || staff.top - head.centerY() > 2.92f * gap
                || head.area() < .52f * gap * gap || head.area() > 2.65f * gap * gap) return 0;
        Component lower = null, adjacent = null;
        for (var p : heads) {
            float dy = p.centerY() - head.centerY();
            if (dy >= .88f * gap && dy <= 1.36f * gap && Math.abs(p.centerX() - head.centerX()) <= .25f * gap
                    && p.area() >= .5f * gap * gap && p.area() <= 2.65f * gap * gap
                    && p.centerY() < staff.top - .68f * gap) {
                if (adjacent != null) return 0;
                adjacent = p;
            }
            if (dy < 1.76f * gap || dy > 3.42f * gap || Math.abs(p.centerX() - head.centerX()) > .34f * gap
                    || p.area() < .5f * gap * gap || p.area() > 2.65f * gap * gap
                    || p.centerY() < staff.top - .22f * gap || p.centerY() > staff.top + 2 * gap) continue;
            if (lower != null) return 0;
            lower = p;
        }
        if (adjacent != null && lower == null) lower = adjacent;
        else if (staff.top - head.centerY() > 2.5f * gap) return 0;
        if (lower == null) return 0;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY()), end = Math.round(lower.centerY());
        int step = UpperLedgerChains.extendedLedgerColumn(gray, w, h, x, y, end, gap);
        return step != 0 && step == UpperLedgerChains.extendedLedgerColumn(raw, w, h, x, y, end, gap) ? step : 0;
    }

    static float expandedTrebleDyadLedger(byte[] ink, int width, int height,
            Component upper, Component lower, float top, float gap) {
        if (!FilledSparseBeamHead.completeInterior(ink, width, height, upper.centerX(), upper.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(ink, width, height, lower.centerX(), lower.centerY(), gap))
            return Float.NaN;
        float rule = printedLedgerLine(ink, width, height, lower, top, gap, false);
        if (!Float.isFinite(rule) || Math.abs(rule - lower.centerY()) > gap * .75f) return Float.NaN;
        float ledger = RemoteLedgerEvidence.ledgerLineWithSingleWing(ink, width, height, upper, rule - gap * 1.52f, gap);
        if (rule - ledger < gap * 1.32f || rule - ledger > gap * 1.65f
                || Float.isFinite(RemoteLedgerEvidence.ledgerLineWithSingleWing(ink, width, height, upper, ledger - gap, gap)))
            return Float.NaN;
        return ledger;
    }

    /** Short rules and a single rail can establish a filled upper-ledger head together. */
    /** Closely spaced chord and beamed voices share ledger lines. An individual ledger
     * need not end between their heads when both rasters prove every rail and a shaft. */
    private static boolean pairedLedgerStack(byte[] gray, byte[] raw, int width, int height,
            Component head, Staff physical, Staff owner, List<Component> heads) {
        float gap = physical.pitchGap;
        if (gap < 8 || gap > 36 || !sameRaster(gray, raw)
                || Math.abs(physical.pitchBottom - owner.pitchBottom) > gap
                || head.area() < gap * gap * .60f || head.area() > gap * gap * 1.75f
                || head.maxX() - head.minX() < gap * .85f || head.maxX() - head.minX() > gap * 1.65f
                || head.maxY() - head.minY() < gap * .65f || head.maxY() - head.minY() > gap * 1.4f) return false;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        float edge = PrintedStaffDiscovery.staffRuleAt(physical, 0, x, width);
        float depth = (edge - head.centerY()) / gap;
        int count = Math.round(2 * depth) / 2;
        if (count < 2 || count > 6 || x < gap * 1.25f || x >= width - gap * 1.25f
                || y < gap || y >= height - gap
                || !FilledSparseBeamHead.matches(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.matches(raw, width, height, head.centerX(), head.centerY(), gap)) return false;
        if (!ledgerShaft(gray, raw, width, height, head.minX(), y, gap, 1, 2.3f)
                && !ledgerShaft(gray, raw, width, height, head.maxX(), y, gap, -1, 2.3f)) {
            // A short upward stem can belong to the upper voice of an opposing chord.
            if (!ledgerShaft(gray, raw, width, height, head.maxX(), y, gap, -1, 1.3f)) return false;
            boolean companion = false;
            for (var peer : heads) {
                if (Math.abs(peer.centerX() - head.centerX()) < .25f * gap && peer.centerY() > y + gap * .75f
                        && peer.centerY() < y + gap * 1.35f && peer.area() > gap * gap * .55f
                        && FilledSparseBeamHead.matches(raw, width, height, peer.centerX(), peer.centerY(), gap)) {
                    companion = true;
                    break;
                }
            }
            if (!companion) return false;
        }
        int reach = Math.round(gap * .95f), tolerance = Math.round(gap * .24f);
        for (int line = 1; line <= count; line++) {
            int target = Math.round(edge - line * gap);
            boolean found = false;
            for (int row = Math.max(0, target - tolerance); row <= Math.min(height - 1, target + tolerance); row++) {
                int dark = 0;
                for (int k = row * width + x - reach; k <= row * width + x + reach; k++)
                    if ((gray[k] & 255) < 175 && (raw[k] & 255) < 175) dark++;
                if (dark >= Math.round((2 * reach + 1) * .75f)) {
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    }

    // Ownership can fall on the preceding system when the head is near the
    // midpoint. Only admit a transfer if the full ladder faces the next staff.
    static Staff upperLedgerOwner(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, Staff proposed, List<Staff> staffs) {
        if (proposed.count != 2) return null;
        Staff owner = proposed;
        if (proposed.index == 1) {
            if (head.centerY() < proposed.bottom + 2.25f * proposed.gap
                    || head.centerY() > proposed.bottom + 5 * proposed.gap) return null;
            owner = null;
            for (var row : staffs)
                if (row.top > head.centerY() && (owner == null || row.top < owner.top)) owner = row;
            if (owner == null || owner.count != 2 || owner.index != 0) return null;
        }
        float gap = owner.pitchGap;
        if (head.centerY() >= owner.top - gap || head.area() < .58f * gap * gap
                || head.area() > 1.55f * gap * gap) return null;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        float top = PrintedStaffDiscovery.staffRuleAt(owner, 0, x, width);
        return shortUpperLedger(labels, gray, raw, width, height, x, y, head.maxX(), top, gap) ? owner : null;
    }

    // A rising upper voice can have short shafts to leave space above a piano system.
    // Verify the printed ledger stack and the same filled oval and shaft on both planes.
    static boolean shortUpperLedger(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            int x, int y, int stemX, float edge, float gap) {
        if (!(gap >= 10 && gap <= 26) || !sameRaster(gray, raw) || !sameRaster(labels, gray)
                || (long)width * height != gray.length || !Float.isFinite(edge)
                || x < gap || x + gap >= width || y < 2 * gap || edge >= height
                || stemX < x + .25f * gap || stemX > x + .8f * gap) return false;
        int phase = Math.round((edge-y) * 2 / gap);
        if (phase < 5 || phase > 9 || labels[y*width+x] != OmrMeasurePostProcessor.NOTEHEAD
                || (!ledgerShaft(gray, raw, width, height, stemX, y, gap, -1, 1.65f)
                    && !insetUpperShaft(labels, gray, raw, width, x, y, stemX, gap))) return false;
        int radius = Math.round(.24f * gap), dark = 0;
        for (int row = y - radius; row <= y + radius; row++)
            for (int p = row * width + x - radius; p <= row * width + x + radius; p++)
                if ((gray[p] & 255) < 165 && (raw[p] & 255) < 165) dark++;
        if (dark < (2*radius + 1)*(2*radius + 1)*.80f) return false;
        int reach = Math.round(.71f * gap);
        for (int i = 1; i <= phase / 2; i++) {
            int target = Math.round(edge - gap * i);
            int drift = Math.round(.28f * gap);
            boolean found = false;
            for (int row = target - drift; row <= target + drift; row++) {
                if (phase == 5 && i == 2 && row < y + .34f * gap) continue;
                int ink = 0;
                for (int p = row*width+x-reach; p <= row*width+x+reach; p++)
                    if ((gray[p]&255) < 165 && (raw[p]&255) < 165) ink++;
                if (ink >= (2*reach + 1) * .74f) {
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    }

    // Rounding a curved staff can place an on-line head one space too high.
    // A space has its nearest rule half a gap below, not a full gap.
    static boolean ledgerLineInsteadOfSpace(byte[] gray, byte[] raw, int width, int x, int y, float gap) {
        int reach = Math.round(.70f * gap);
        boolean line = false, next = false, clear = false;
        for (int row = y - Math.round(.18f * gap); row <= y + Math.round(1.15f * gap); row++) {
            int both = 0, either = 0;
            for (int p = row * width + x - reach; p <= row * width + x + reach; p++) {
                boolean a = (gray[p] & 255) < 165, b = (raw[p] & 255) < 165;
                if (a && b) both++;
                if (a || b) either++;
            }
            float dy = (row - y) / gap;
            if (dy >= .42f && dy <= .68f) {
                // Shadows can darken one plane. Require a shared clear row and
                // reject a printed ledger across the gap in either exposure.
                int span = reach * 2 + 1;
                if (both > .56f * span || either > .95f * span) return false;
                if (both <= .15f * span && either < .50f * span) clear = true;
            }
            if (both >= .80f * (reach * 2 + 1)) {
                if (dy <= .17f) line = true;
                if (dy >= .78f) next = true;
            }
        }
        return line && next && clear;
    }

    // A ledger joined to the mask can push its right bound past the actual
    // upstem. Accept an inset column only with both semantic and optical ink.
    private static boolean insetUpperShaft(byte[] labels, byte[] gray, byte[] raw,
            int width, int x, int y, int stemX, float gap) {
        int end = stemX - Math.round(.22f * gap);
        int span = Math.round(1.65f * gap);
        for (int col = x + Math.round(.30f * gap); col < end; col++) {
            int marked = 0, dark = 0;
            for (int row = y - span; row <= y; row++) {
                int p = row * width + col;
                if ((gray[p] & 255) < 175 && (raw[p] & 255) < 175) {
                    dark++;
                    if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST) marked++;
                }
            }
            if (marked >= gap && dark >= .94f * (span + 1)) return true;
        }
        return false;
    }

    private static boolean ledgerShaft(byte[] gray, byte[] raw, int width, int height, int x, int y,
            float gap, int direction, float length) {
        int span = Math.round(length * gap), radius = Math.round(.22f * gap);
        if (y + span * direction < 0 || y + span * direction >= height) return false;
        for (int col = Math.max(0, x - radius); col <= Math.min(width - 1, x + radius); col++) {
            int dark = 0;
            for (int dy = 0; dy <= span; dy++) {
                int p = (y + direction * dy) * width + col;
                if ((gray[p] & 255) < 175 && (raw[p] & 255) < 175) dark++;
            }
            if (dark >= .94f * (span + 1)) return true;
        }
        return false;
    }

    static boolean upperLedgerHeadOnSingleRail(
            byte[] labels,
            byte[] gray,
            byte[] raw,
            int width,
            int height,
            Component head,
            Staff physical,
            Staff owner,
            List<Staff> staffs,
            List<Component> heads, List<MeasureRegion> measures) {
        if (owner.count == 2 && owner.index == 0)
            return pairedLedgerStack(gray, raw, width, height, head, physical, owner, heads);
        if (raw == null || owner.count != 1) return false;
        if (Math.abs(physical.pitchBottom - owner.pitchBottom) > physical.pitchGap) {
            var preceding = physical;
            physical = lowerStaffForLedgerRail(labels, gray, raw, width, height, head, preceding, owner);
            if (physical == null)
                return trackedLowerStaffApex(labels, gray, raw, width, height,
                        head, preceding, owner, staffs, heads, measures);
        }
        float gap = physical.pitchGap;
        if (gap < 12
                || gap > 26
                || Math.abs(physical.pitchBottom - owner.pitchBottom) > gap
                || competingPrintedCore(labels, gray, width, height, head, owner, staffs))
            return false;
        float position = (physical.pitchBottom - head.centerY()) / (gap * .5f);
        int step = Math.round(position);
        boolean onLine = step % 2 == 0;
        if (step == 21 && Math.abs(position - step) <= .47f
                && highTripletApex(labels, gray, raw, width, height, head, physical, owner, staffs, heads))
            return true;
        if (step < 13 || step > (onLine ? 20 : 17) || Math.abs(position - step) > .49f)
            return false;
        if (!(filledBeamEndpointCore(gray, width, height, head, gap)
                        && filledBeamEndpointCore(raw, width, height, head, gap))
                && !(step == 17
                        && FilledSparseBeamHead.completeInterior(
                                gray, width, height, head.centerX(), head.centerY(), gap)
                        && FilledSparseBeamHead.completeInterior(
                                raw, width, height, head.centerX(), head.centerY(), gap))) return false;
        if (onLine
                && (!completeUpperLedgerBody(gray, width, height, head, gap)
                        || !completeUpperLedgerBody(raw, width, height, head, gap))) return false;
        var budget = new PrintedBeamShafts.Budget(200_000);
        var first = downShaft(gray, width, height, head, gap, budget);
        if (first == null
                || Math.abs(first.left() - head.minX()) > gap * .25f
                || first.endY() < physical.top + gap * 1.8f
                || first.endY() > physical.bottom + gap * .7f) return false;
        for (int ledger = 10; ledger <= step; ledger += 2) {
            float row = physical.pitchBottom - ledger * gap * .5f;
            boolean touchesBody = ledger >= step - 1;
            if (ledger == step
                    && (!Float.isFinite(
                                    printedLedgerLine(gray, width, height, head, row, gap, true))
                            || !Float.isFinite(
                                    printedLedgerLine(raw, width, height, head, row, gap, true))))
                return false;
            if (!shortUpperSpaceLedger(
                            gray, width, height, head, first.left(), row, gap, touchesBody)
                    || !shortUpperSpaceLedger(
                            raw, width, height, head, first.left(), row, gap, touchesBody))
                return false;
        }
        Component before = null, after = null, later = null;
        Component earlier = null, followingBody = null;
        for (var peer : heads) {
            float dx = peer.centerX() - head.centerX();
            if (step == 17 && dx >= gap * 1.4f && dx <= gap * 2.8f + 1
                    && peer.centerY() < head.centerY() - gap * .75f
                    && completeUpperLedgerBody(gray, width, height, peer, gap)
                    && completeUpperLedgerBody(raw, width, height, peer, gap)
                    && staffForHead(labels, gray, width, height, staffs, peer) == owner
                    && (followingBody == null || peer.centerX() < followingBody.centerX()))
                followingBody = peer;
            // Allow a one-pixel endpoint rounding error before checking both physical rails.
            if (dx < -(step == 17 ? gap * 5.65f : gap * 2.8f) - 1
                    || dx > gap * 5.2f
                    || Math.abs(dx) < gap * 1.4f
                    || Math.abs(peer.centerY() - head.centerY()) > gap * 2.9f
                    || !filledBeamEndpointCore(gray, width, height, peer, gap)
                    || staffForHead(labels, gray, width, height, staffs, peer) != owner
                    || !CrossedChordRecovery.hasHeadLedgerSupport(
                            labels, gray, width, height, peer, owner, false, staffs)) continue;
            if (dx < 0) {
                if (before == null || peer.centerX() > before.centerX()) {
                    earlier = before;
                    before = peer;
                } else if (earlier == null || peer.centerX() > earlier.centerX()) earlier = peer;
            } else if (after == null || peer.centerX() < after.centerX()) {
                later = after;
                after = peer;
            } else if (later == null || peer.centerX() < later.centerX()) later = peer;
        }
        if (step == 17 && before != null && earlier != null && followingBody != null
                && head.centerX() - before.centerX() <= gap * 2.8f + 1
                && before.centerX() - earlier.centerX() >= gap * 1.4f
                && before.centerX() - earlier.centerX() <= gap * 2.8f + 1
                && before.centerY() - head.centerY() >= gap * .7f
                && earlier.centerY() - before.centerY() >= gap * .7f
                && closedUpperSpaceRailEnd(gray, raw, width, height, earlier, before, first,
                        followingBody, gap, budget)) return true;
        if (after == null || after.centerX() - head.centerX() > gap * 2.8f) return false;
        var next = downShaft(gray, width, height, after, gap, budget);
        if (!singleRailOnBothPlanes(gray, raw, width, height, first, next, gap)) return false;
        if (before != null && head.centerX() - before.centerX() <= gap * 2.8f + 1
                && singleRailOnBothPlanes(
                        gray,
                        raw,
                        width,
                        height,
                        downShaft(gray, width, height, before, gap, budget),
                        first,
                        gap)) return true;
        if (later == null
                || later.centerX() - after.centerX() < gap * 1.4f
                || later.centerX() - after.centerX() > gap * 2.8f) return false;
        return singleRailOnBothPlanes(
                gray,
                raw,
                width,
                height,
                next,
                downShaft(gray, width, height, later, gap, budget),
                gap);
    }

    /** A tall shaft can reach the next staff while the original ledger probe sees the preceding system. */
    private static boolean trackedLowerStaffApex(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, Staff preceding, Staff owner, List<Staff> staffs, List<Component> heads,
            List<MeasureRegion> measures) {
        if (owner.pitchGap < 12 || owner.pitchGap > 26 || head.centerY() >= owner.top
                || head.centerY() < preceding.bottom + preceding.pitchGap * 3) return false;
        int index = ScoreGeometry.containingMeasureForStaff(measures, head.centerX() / width, head.centerY() / height, owner, height);
        if (index < 0) return false;
        var bar = measures.get(index);
        var normalized = WrappedMeasureBoundaries.verifiedTripletStaff(gray, width, height, bar);
        var printed = WrappedMeasureBoundaries.verifiedTripletStaff(raw, width, height, bar);
        if (normalized == null || printed == null
                || !normalized.verifiedAt(head.centerX()) || !printed.verifiedAt(head.centerX())) return false;
        var n = normalized.at(head.centerX());
        var p = printed.at(head.centerX());
        if (Math.abs(n[0] - p[0]) > .06f * p[1] || Math.abs(n[1] - p[1]) > .04f * p[1]
                || Math.abs(p[0] - owner.pitchBottom) > .5f * p[1]
                || Math.abs((p[0] - head.centerY()) * 2f / p[1] - 21) > .47f
                || Math.abs((n[0] - head.centerY()) * 2f / n[1] - 21) > .47f) return false;
        var local = new Staff(p[0] - 4 * p[1], p[0], p[1]);
        return highTripletApex(labels, gray, raw, width, height, head, local, owner, staffs, heads);
    }

    /** Paired down-stem triplets can use slightly extended spacing above their staff. */
    static int pairedUpperTripletLedgerStep(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component head, Staff physical, Staff owner, List<Staff> staffs, List<Component> heads) {
        float gap = physical.pitchGap;
        if (owner.count != 1 || gap < 12 || gap > 26
                || Math.abs(physical.pitchBottom - owner.pitchBottom) > gap) return 0;
        float approximate = (physical.pitchBottom - head.centerY()) * 2 / gap;
        if (approximate < 19.48f || approximate > 22.05f
                || !FilledSparseBeamHead.completeInterior(gray, w, h, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, w, h, head.centerX(), head.centerY(), gap))
            return 0;
        int step = literalUpperLedgerSpace(gray, w, h, head, physical);
        if (step == 0 || Math.abs(approximate - step) > 1.05f
                || literalUpperLedgerSpace(raw, w, h, head, physical) != step) return 0;
        int direction = step == 19 ? 1 : -1;
        Component counterpart = null;
        for (Component peer : heads) {
            float dx = (peer.centerX() - head.centerX()) * direction;
            float dy = (head.centerY() - peer.centerY()) * direction;
            if (dx < gap * 1.55f || dx > gap * 2.45f || dy < gap * .7f || dy > gap * 1.35f
                    || staffForHead(labels, gray, w, h, staffs, peer) != owner) continue;
            if (counterpart != null) return 0;
            counterpart = peer;
        }
        if (counterpart == null || literalUpperLedgerSpace(gray, w, h, counterpart, physical) != 40 - step
                || literalUpperLedgerSpace(raw, w, h, counterpart, physical) != 40 - step) return 0;
        Component low = step == 19 ? head : counterpart, high = step == 19 ? counterpart : head;
        var left = outsideLedgerPeers(labels, gray, w, h, heads, staffs, owner, low, -1, gap);
        var right = outsideLedgerPeers(labels, gray, w, h, heads, staffs, owner, high, 1, gap);
        if (left.size() != 2 || right.size() != 2) return 0;
        return pairedUpperTripletPlane(gray, w, h, physical.top, gap, left, low, high, right)
                && pairedUpperTripletPlane(raw, w, h, physical.top, gap, left, low, high, right) ? step : 0;
    }

    private static List<Component> outsideLedgerPeers(byte[] labels, byte[] plane, int w, int h,
            List<Component> heads, List<Staff> staffs, Staff owner, Component start, int direction, float gap) {
        var result = new ArrayList<Component>(2);
        var from = start;
        for (int i = 0; i < 2; i++) {
            Component selected = null;
            for (var peer : heads) {
                float dx = (peer.centerX() - from.centerX()) * direction;
                float dy = peer.centerY() - from.centerY();
                if (dx < 1.55f * gap || dx > 3.35f * gap || dy < .75f * gap || dy > 1.9f * gap
                        || !FilledSparseBeamHead.completeInterior(plane, w, h, peer.centerX(), peer.centerY(), gap)
                        || staffForHead(labels, plane, w, h, staffs, peer) != owner) continue;
                if (selected != null) return List.of();
                selected = peer;
            }
            if (selected == null) return List.of();
            result.add(selected);
            from = selected;
        }
        return result;
    }

    private static int literalUpperLedgerSpace(byte[] plane, int w, int h, Component head, Staff staff) {
        float gap = staff.pitchGap;
        int a = Math.round(head.centerX() - .32f * gap), b = Math.round(head.centerX() + .68f * gap);
        int top = Math.round(head.centerY() + gap * .56f), bottom = Math.round(staff.top - gap * .48f);
        if (a < 0 || b >= w || top < 0 || bottom >= h || bottom <= top) return 0;
        int rules = 0, first = -1, previous = -1;
        for (int y = top; y <= bottom + 1; y++) {
            int ink = 0;
            if (y <= bottom)
                for (int x = a; x <= b; x++) if ((plane[y * w + x] & 255) < 205) ink++;
            if (ink >= .85f * (b - a + 1)) {
                if (first < 0) first = y;
                continue;
            }
            if (first < 0) continue;
            float center = (first + y - 1) * .5f;
            if (y - first > gap * .45f || y - first < gap * .18f
                    || previous < 0 && (center - head.centerY() < gap * .49f || center - head.centerY() > gap * .91f)
                    || previous >= 0 && (center - previous < gap * .80f || center - previous > gap * 1.22f))
                return 0;
            previous = Math.round(center);
            rules++;
            first = -1;
        }
        if ((rules != 5 && rules != 6)
                || staff.top - previous < gap * .84f || staff.top - previous > gap * 1.24f) return 0;
        return 9 + 2 * rules;
    }

    private static boolean pairedUpperTripletPlane(byte[] plane, int w, int h, float top, float gap,
            List<Component> left, Component low, Component high, List<Component> right) {
        var budget = new PrintedBeamShafts.Budget(220_000);
        var a = downShaft(plane, w, h, left.get(left.size() - 1), gap, budget);
        var b = downShaft(plane, w, h, left.get(0), gap, budget);
        var c = downShaft(plane, w, h, low, gap, budget);
        var d = downShaft(plane, w, h, high, gap, budget);
        var e = downShaft(plane, w, h, right.get(0), gap, budget);
        var f = downShaft(plane, w, h, right.get(right.size() - 1), gap, budget);
        return a != null && b != null && c != null && d != null && e != null && f != null && !budget.refused()
                && WrappedEighthTriplets.matchesContinuedLowerRail(plane, w, h, a, b, gap)
                && WrappedEighthTriplets.matchesRailBridge(plane, w, h, b, c, gap, true)
                && WrappedEighthTriplets.matchesLowerStaffCut(plane, w, h, c, d, top, gap)
                && WrappedEighthTriplets.matchesRailBridge(plane, w, h, d, e, gap, true)
                && WrappedEighthTriplets.matchesRailBridge(plane, w, h, e, f, gap, true);
    }

    /** Six owned ledgers and two full rails distinguish an extreme descending triplet apex. */
    private static boolean highTripletApex(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, Staff physical, Staff owner, List<Staff> staffs, List<Component> heads) {
        float gap = physical.pitchGap;
        if (!FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap))
            return false;
        Component next = nextDescendingLedgerPeer(head, gap, labels, gray, width, height, owner, staffs, heads);
        if (next == null) return false;
        Component last = nextDescendingLedgerPeer(next, gap, labels, gray, width, height, owner, staffs, heads);
        if (last == null) return false;
        return highTripletApexPlane(gray, width, height, head, next, last, physical)
                && highTripletApexPlane(raw, width, height, head, next, last, physical);
    }

    private static Component nextDescendingLedgerPeer(Component head, float gap, byte[] labels,
            byte[] gray, int width, int height, Staff owner, List<Staff> staffs, List<Component> heads) {
        return nextDescendingLedgerPeer(head, gap, 2.5f, labels, gray, width, height, owner, staffs, heads);
    }

    static Component nextDescendingLedgerPeer(Component head, float gap, float span, byte[] labels,
            byte[] gray, int width, int height, Staff owner, List<Staff> staffs, List<Component> heads) {
        Component next = null;
        for (Component peer : heads) {
            float dx = peer.centerX() - head.centerX(), dy = peer.centerY() - head.centerY();
            if (dx < gap * 1.5f || dx > gap * span || dy < gap * .71f || dy > gap * 1.65f
                    || !FilledSparseBeamHead.completeInterior(gray, width, height, peer.centerX(), peer.centerY(), gap)
                    || staffForHead(labels, gray, width, height, staffs, peer) != owner) continue;
            if (next != null) return null;
            next = peer;
        }
        return next;
    }

    private static boolean highTripletApexPlane(byte[] plane, int width, int height, Component head,
            Component next, Component last, Staff staff) {
        float gap = staff.pitchGap;
        var budget = new PrintedBeamShafts.Budget(200_000);
        var first = downShaft(plane, width, height, head, gap, budget);
        var middle = downShaft(plane, width, height, next, gap, budget);
        var end = downShaft(plane, width, height, last, gap, budget);
        if (first == null || middle == null || end == null || budget.refused()
                || Math.abs(first.left() - head.minX()) > gap * .25f
                || first.endY() < staff.top + gap * 1.8f || first.endY() > staff.bottom + gap * .7f
                || !WrappedEighthTriplets.matchesRailBridge(plane, width, height, first, middle, gap, true)
                || !WrappedEighthTriplets.matchesRailBridge(plane, width, height, middle, end, gap, true))
            return false;
        for (int step = 10; step <= 20; step += 2)
            if (!shortUpperSpaceLedger(plane, width, height, head, first.left(),
                    staff.pitchBottom - step * gap * .5f, gap, step == 20)) return false;
        return true;
    }

    private static boolean closedUpperSpaceRailEnd(byte[] gray, byte[] raw, int width, int height,
            Component earlier, Component before, PrintedBeamShafts.Shaft end,
            Component following, float gap, PrintedBeamShafts.Budget budget) {
        var initial = downShaft(gray, width, height, earlier, gap, budget);
        var middle = downShaft(gray, width, height, before, gap, budget);
        var next = downShaft(gray, width, height, following, gap, budget);
        return next != null
                && singleRailOnBothPlanes(gray, raw, width, height, initial, middle, gap)
                && singleRailOnBothPlanes(gray, raw, width, height, middle, end, gap)
                && WrappedEighthTriplets.matchesRailBridge(gray, width, height, end, next, gap, false)
                && WrappedEighthTriplets.matchesRailBridge(raw, width, height, end, next, gap, false);
    }

    private static Staff lowerStaffForLedgerRail(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, Staff previous, Staff owner) {
        // The competing frame ends well above this head. The assigned lower staff needs
        // its own local five-line evidence on both planes before validating the ledger rail.
        float gap = owner.pitchGap;
        if (gap < 12 || gap > 26
                || previous.bottom + previous.pitchGap * 3 > head.centerY()
                || owner.top <= head.centerY()) return null;
        float bottom = owner.pitchBottom + owner.pitchSlope * (head.centerX() - width * .5f);
        float[] normalized = StaffLocalRules.localPrintedRules(labels, gray, width, height,
                head.centerX(), head.minX(), head.maxX(), bottom, gap);
        float[] source = StaffLocalRules.localPrintedRules(labels, raw, width, height,
                head.centerX(), head.minX(), head.maxX(), bottom, gap);
        if (normalized == null || source == null
                || Math.abs(normalized[0] - source[0]) > gap * .06f
                || Math.abs(normalized[1] - source[1]) > gap * .04f) return null;
        return new Staff(normalized[0] - normalized[1] * 4, normalized[0], normalized[1]);
    }

    private static boolean singleRailOnBothPlanes(
            byte[] gray,
            byte[] raw,
            int width,
            int height,
            PrintedBeamShafts.Shaft left,
            PrintedBeamShafts.Shaft right,
            float gap) {
        return left != null
                && right != null
                && WrappedEighthTriplets.matchesRailBridge(
                        gray, width, height, left, right, gap, true)
                && WrappedEighthTriplets.matchesRailBridge(
                        raw, width, height, left, right, gap, true);
    }

    static PrintedBeamShafts.Shaft downShaft(
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            PrintedBeamShafts.Budget budget) {
        var shafts =
                PrintedBeamShafts.at(gray, width, height, head.centerX(), head.centerY(), gap, budget);
        return shafts.size() == 1 && shafts.get(0).direction() == 1 ? shafts.get(0) : null;
    }

    static boolean shortUpperSpaceLedger(
            byte[] gray,
            int width,
            int height,
            Component head,
            int shaftX,
            float expected,
            float gap,
            boolean touchesBody) {
        int left = shaftX + Math.round(gap * .28f);
        int right = Math.round(head.centerX() + gap * .45f);
        int flank = Math.round(gap * .42f);
        int radius = Math.round(gap * .20f);
        int mid = Math.round(expected);
        if (left < 0
                || right >= width
                || right - left + 1 < gap * .70f
                || mid - radius - flank < 0
                || mid + radius + flank >= height) return false;
        for (int y = mid - radius; y <= mid + radius; y++) {
            if ((gray[y * width + shaftX] & 255) >= 165
                    || !UpperLedgerChains.shortLedgerRule(gray, width, y, head, gap)) continue;
            int along = 0, clear = 0;
            for (int x = left; x <= right; x++) {
                if ((gray[y * width + x] & 255) < 165) along++;
                if ((gray[(y + flank) * width + x] & 255) >= 210
                        && (touchesBody || (gray[(y - flank) * width + x] & 255) >= 210)) clear++;
            }
            int count = right - left + 1;
            if (along >= count * .90f && clear >= count * .86f) return true;
        }
        return false;
    }

    /** A high chord sixth can cover two inner ledger rules with its lower head. */
    static boolean sharedWideUpperLedgerChord(
            byte[] labels,
            byte[] gray,
            byte[] raw,
            int width,
            int height,
            Component head,
            Staff physical,
            Staff owner,
            List<Staff> staffs,
            List<Component> heads) {
        float gap = physical.pitchGap;
        if (raw == null
                || owner.count != 1
                || gap < 12
                || gap > 26
                || Math.abs(physical.pitchBottom - owner.pitchBottom) > gap
                || head.centerY() > physical.top - gap * 3.8f) return false;
        float position = (physical.pitchBottom - head.centerY()) / (gap * .5f);
        int upperStep = Math.round(position);
        if (upperStep < 16
                || upperStep > 20
                || upperStep % 2 != 0
                || Math.abs(position - upperStep) > .34f
                || !filledBeamEndpointCore(gray, width, height, head, gap)
                || !filledBeamEndpointCore(raw, width, height, head, gap)
                || !hasLedgerInk(gray, width, height, head, gap, false)
                || !hasLedgerInk(raw, width, height, head, gap, false)
                || competingPrintedCore(labels, gray, width, height, head, physical, staffs))
            return false;
        int[] shaft = attachedRawStem(gray, width, height, head, gap, 2, 170);
        int[] printedShaft = attachedRawStem(raw, width, height, head, gap, 2, 170);
        if (shaft == null
                || shaft[2] != 1
                || !sameDownwardLedgerShaft(shaft, printedShaft)
                || Math.abs(shaft[0] - head.minX()) > gap * .22f
                || shaft[1] < physical.top + gap * 1.8f
                || shaft[1] > physical.bottom + gap * .6f) return false;

        Component lower = null;
        for (var peer : heads) {
            float lowerPosition = (physical.pitchBottom - peer.centerY()) / (gap * .5f);
            if (Math.abs(peer.centerX() - head.centerX()) > gap * .2f
                    || Math.abs(lowerPosition - (upperStep - 5)) > .40f
                    || !filledBeamEndpointCore(gray, width, height, peer, gap)
                    || !filledBeamEndpointCore(raw, width, height, peer, gap)
                    || staffForHead(labels, gray, width, height, staffs, peer) != owner
                    || !sameDownwardLedgerShaft(
                            shaft, attachedRawStem(gray, width, height, peer, gap, 2, 170))
                    || !sameDownwardLedgerShaft(
                            printedShaft, attachedRawStem(raw, width, height, peer, gap, 2, 170)))
                continue;
            if (lower != null) return false;
            lower = peer;
        }
        if (lower == null) return false;
        int witnessed = 0;
        int highestLedger = (upperStep - 8) / 2;
        for (int rule = 1; rule < highestLedger; rule++) {
            float row = physical.top - rule * gap;
            if (row >= lower.minY() - gap * .16f && row <= lower.maxY() + gap * .16f) continue;
            if (!finiteStemsideLedger(gray, width, height, head.centerX(), shaft[0], row, gap)
                    || !finiteStemsideLedger(
                            raw, width, height, head.centerX(), printedShaft[0], row, gap))
                return false;
            witnessed++;
        }
        return witnessed >= 2
                && (shaft[1] >= physical.top + gap * 2.2f
                        || shorterLedgerSixthHasBeamBoundary(
                                labels, gray, raw, width, height, head, physical, owner, staffs, heads)
                        || upperStep == 20 && widelySpacedLedgerSixthAfterBarline(
                                labels, gray, raw, width, height, head, physical, owner, staffs, heads));
    }

    /** The highest head of a short shared stem can begin a widely spaced beamed group. */
    private static boolean widelySpacedLedgerSixthAfterBarline(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component head,
            Staff physical, Staff owner, List<Staff> staffs, List<Component> heads) {
        float gap = physical.pitchGap;
        Component before = null;
        Component after = null;
        for (var peer : heads) {
            float dx = peer.centerX() - head.centerX();
            if ((dx < 0 ? dx > -gap * 3.8f || dx < -gap * 6.0f
                        : dx < gap * 3.2f || dx > gap * 4.6f)
                    || Math.abs((physical.pitchBottom - peer.centerY()) * 2 / gap - 19) > .38f
                    || !filledBeamEndpointCore(gray, width, height, peer, gap)
                    || !filledBeamEndpointCore(raw, width, height, peer, gap)
                    || staffForHead(labels, gray, width, height, staffs, peer) != owner) continue;
            if (dx < 0 && (before == null || peer.centerX() > before.centerX())) before = peer;
            if (dx > 0 && (after == null || peer.centerX() < after.centerX())) after = peer;
        }
        if (before == null || after == null
                || !rightDoubleRailsAfterBarline(gray, width, height, before, head, after, physical)
                || !rightDoubleRailsAfterBarline(raw, width, height, before, head, after, physical))
            return false;

        float ledgerY = physical.pitchBottom - 10 * gap;
        float normalized = printedLedgerLine(gray, width, height, head, ledgerY, gap, true);
        float original = printedLedgerLine(raw, width, height, head, ledgerY, gap, true);
        return Float.isFinite(normalized) && Float.isFinite(original)
                && Math.abs(normalized - original) <= .12f * gap;
    }

    private static boolean rightDoubleRailsAfterBarline(
            byte[] gray, int width, int height, Component before, Component head,
            Component after, Staff staff) {
        float gap = staff.pitchGap;
        var budget = new PrintedBeamShafts.Budget(100_000);
        var left = downShaft(gray, width, height, before, gap, budget);
        var shaft = downShaft(gray, width, height, head, gap, budget);
        var right = downShaft(gray, width, height, after, gap, budget);
        if (left == null || shaft == null || right == null
                || !WrappedEighthTriplets.matchesBeamRails(gray, width, height, shaft, right, gap, 2)
                || WrappedEighthTriplets.matchesBeamRails(gray, width, height, left, shaft, gap, 2))
            return false;
        int from = Math.max(left.right() + Math.round(gap), (int) Math.ceil(shaft.left() - gap * 3.4f));
        int to = (int) Math.floor(shaft.left() - gap * 1.2f);
        int top = Math.round(staff.top), bottom = Math.round(staff.bottom);
        if (top < 0 || bottom >= height) return false;
        for (int x = from; x <= to; x++)
            if (OmrMeasurePostProcessor.verticalRuleAt(gray, width, x, top, bottom, gap)) return true;
        return false;
    }

    /** At a beam group edge, both paper planes can establish the shorter shared stem. */
    private static boolean shorterLedgerSixthHasBeamBoundary(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component head,
            Staff physical, Staff owner, List<Staff> staffs, List<Component> heads) {
        float gap = physical.pitchGap;
        Component before = null, after = null;
        for (var peer : heads) {
            float dx = peer.centerX() - head.centerX();
            if (Math.abs(dx) < gap * 1.55f
                    || Math.abs(dx) > gap * 2.8f
                    || Math.abs(peer.centerY() - head.centerY()) > gap * 1.45f
                    || !filledBeamEndpointCore(gray, width, height, peer, gap)
                    || !filledBeamEndpointCore(raw, width, height, peer, gap)
                    || staffForHead(labels, gray, width, height, staffs, peer) != owner) continue;
            if (dx < 0 && (before == null || peer.centerX() > before.centerX())) before = peer;
            if (dx > 0 && (after == null || peer.centerX() < after.centerX())) after = peer;
        }
        return before != null && after != null
                && ((separatedDownstemDoubleBeam(gray, width, height, before, head, after, physical)
                        && separatedDownstemDoubleBeam(raw, width, height, before, head, after, physical))
                        || (separatedDownstemDoubleBeam(gray, width, height, after, head, before, physical)
                                && separatedDownstemDoubleBeam(raw, width, height, after, head, before, physical)));
    }

    /** A shared octave shaft and both adjacent double beams retain a high note crossed by long ledgers. */
    /** Short ledgers can end at the lower rim of a filled upper octave head. */
    // In widely spaced engraving a note beyond a single short ledger may sit almost two
    // spaces from the staff. A second rule would extend past the head on both sides.
    static int stretchedOuterSpace(Component head, Staff physical, Staff owner,
            List<Component> heads, byte[] gray, byte[] raw, int width, int height) {
        if (physical == null || owner == null || physical.count != 1 || owner.count != 1
                || gray == null || raw == null || width < 6L * height) return 0;
        float gap = physical.pitchGap;
        if (gap < 12 || head.area() < .65f * gap * gap || head.area() > 1.25f * gap * gap
                || head.maxX() - head.minX() < .80f * gap || head.maxX() - head.minX() > 1.30f * gap
                || head.maxY() - head.minY() < .80f * gap || head.maxY() - head.minY() > 1.30f * gap) return 0;
        int sign = head.centerY() < physical.top ? 1 : -1;
        float edge = (sign > 0 ? physical.top : physical.bottom)
                + (head.centerX() - width * .5f) * physical.pitchSlope;
        float offset = sign * (edge - head.centerY()) / gap;
        if (offset < 1.68f || offset > 2.15f) return 0;
        boolean peer = false;
        for (var other : heads) {
            if (other.area() < gap * gap * .58f || other.area() > 1.30f * gap * gap) continue;
            float dy = sign * (other.centerY() - head.centerY()) / gap;
            float dx = (head.centerX() - other.centerX()) / gap;
            if (sign < 0 ? Math.abs(dx) < .21f && dy > 2.70f && dy < 3.25f
                    : dx > .84f && dx < 1.35f && dy > 1.24f && dy < 1.75f) {
                peer = true;
                break;
            }
        }
        if (!peer || !outerSpaceInk(gray, width, height, head, gap, sign)
                || !outerSpaceInk(raw, width, height, head, gap, sign)) return 0;
        return sign > 0 ? 11 : -3;
    }

    private static boolean outerSpaceInk(byte[] gray, int w, int h, Component head, float gap, int sign) {
        int x = Math.round(head.centerX()), y = Math.round(head.centerY()), reach = Math.round(.86f * gap);
        if (x < reach || x + reach >= w || y < reach || y + reach >= h
                || y + sign * 2.9f * gap < 0 || y + sign * 2.9f * gap >= h) return false;
        int rule = 0, staffward = 0, start = Math.round(.43f * gap), end = Math.round(2.84f * gap);
        for (int d = -Math.round(.25f * gap); d <= end; d++) {
            int at = (y + d * sign) * w + x;
            if (Math.abs(d) <= .25f * gap) {
                int wings = 0, core = 0;
                for (int i = -reach; i <= reach; i++) {
                    if ((gray[at + i] & 255) >= 160) continue;
                    if (Math.abs(i) > .62f * gap) wings++;
                    if (Math.abs(i) <= .26f * gap) core++;
                }
                if (wings > .13f * gap || core < .40f * gap) return false;
            }
            if (d < start) continue;
            for (int i = Math.round(.28f * gap); i <= .68f * gap; i++)
                if ((gray[at - sign * i] & 255) < 170) {
                    staffward++;
                    break;
                }
            if (d < .78f * gap || d > 1.18f * gap) continue;
            int dark = 0;
            for (int i = -reach; i <= reach; i++) if ((gray[at + i] & 255) < 160) dark++;
            if (dark >= gap) rule++;
        }
        return rule >= 2 && staffward >= .82f * (end - start + 1);
    }

    static boolean shortLedgerSpaceOctave(
            byte[] gray, byte[] raw, int width, int height, Component head,
            Staff physical, Staff owner, List<Component> heads) {
        float gap = physical.pitchGap;
        if (raw == null || raw.length != gray.length || owner.count != 1
                || Math.abs(physical.pitchBottom - owner.pitchBottom) > gap) return false;
        float phase = (physical.pitchBottom - head.centerY()) * 2 / gap;
        int step = Math.round(phase);
        if (gap < 12 || gap > 24 || (step != 13 && step != 15)
                || !filledBeamEndpointCore(gray, width, height, head, gap)
                || !filledBeamEndpointCore(raw, width, height, head, gap)) return false;
        Component lower = null;
        for (Component peer : heads) {
            if (Math.abs(peer.centerX() - head.centerX()) > gap * .22f
                    || Math.abs(peer.centerY() - head.centerY() - 3.5f * gap) > gap * .22f
                    || !filledBeamEndpointCore(gray, width, height, peer, gap)
                    || !filledBeamEndpointCore(raw, width, height, peer, gap)) continue;
            if (lower != null) return false;
            lower = peer;
        }
        if (lower == null) return false;
        var budget = new PrintedBeamShafts.Budget(80_000);
        var shaft = downShaft(gray, width, height, head, gap, budget);
        var originalShaft = downShaft(raw, width, height, head, gap, budget);
        if (shaft == null || originalShaft == null || !sameOctaveDownshaft(shaft, originalShaft)
                || Math.abs(shaft.left() - head.minX()) > gap * .22f
                || shaft.endY() < lower.centerY() + gap * 1.15f
                || !octaveLowerEndMatches(gray, width, height, lower, gap, shaft, budget)
                || !octaveLowerEndMatches(raw, width, height, lower, gap, originalShaft, budget)) return false;
        int ledgers = (step - 8) / 2;
        for (int rule = 1; rule <= ledgers; rule++) {
            float y = physical.pitchBottom - (4 + rule) * gap;
            if (!shortUpperSpaceLedger(gray, width, height, head, shaft.left(), y, gap, rule == ledgers)
                    || !shortUpperSpaceLedger(raw, width, height, head, originalShaft.left(), y, gap, rule == ledgers))
                return false;
        }
        for (Component peer : heads) {
            float dx = peer.centerX() - lower.centerX();
            if (Math.abs(dx) < gap * 1.25f || Math.abs(dx) > gap * 2.5f
                    || Math.abs(peer.centerY() - lower.centerY()) > gap * 1.35f
                    || !filledBeamEndpointCore(gray, width, height, peer, gap)
                    || !filledBeamEndpointCore(raw, width, height, peer, gap)) continue;
            var near = octaveDownshaft(gray, width, height, peer, gap, budget);
            var originalNear = octaveDownshaft(raw, width, height, peer, gap, budget);
            if (near == null || originalNear == null || !sameOctaveDownshaft(near, originalNear)) continue;
            if (FingeringAnnotationFilter.pairedBeamRails(gray, width, height,
                            dx < 0 ? near : shaft, dx < 0 ? shaft : near, gap)
                    && FingeringAnnotationFilter.pairedBeamRails(raw, width, height,
                            dx < 0 ? originalNear : originalShaft, dx < 0 ? originalShaft : originalNear, gap))
                return true;
        }
        return false;
    }

    static boolean sameOctaveDownshaft(PrintedBeamShafts.Shaft first, PrintedBeamShafts.Shaft second) {
        return Math.max(first.left(), second.left()) <= Math.min(first.right(), second.right()) + 1
                && Math.abs(first.endY() - second.endY()) <= 2;
    }

    private static boolean octaveLowerEndMatches(
            byte[] plane, int width, int height, Component lower, float gap, PrintedBeamShafts.Shaft upper,
            PrintedBeamShafts.Budget budget) {
        var shaft = octaveDownshaft(plane, width, height, lower, gap, budget);
        return shaft != null && sameOctaveDownshaft(upper, shaft);
    }

    private static PrintedBeamShafts.Shaft octaveDownshaft(
            byte[] plane, int width, int height, Component head, float gap, PrintedBeamShafts.Budget budget) {
        PrintedBeamShafts.Shaft result = null;
        for (var shaft : PrintedBeamShafts.at(plane, width, height, head.centerX(), head.centerY(), gap, budget)) {
            if (shaft.direction() != 1) continue;
            if (result != null) return null;
            result = shaft;
        }
        return result;
    }

    static boolean sharedBeamedUpperOctave(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component head,
            Staff physical, Staff owner, List<Staff> staffs, List<Component> heads,
            boolean legacyJoinedSupport) {
        float gap = physical.pitchGap;
        if (raw == null || owner.count != 1
                || gap < 12 || gap > 26
                || Math.abs(physical.pitchBottom - owner.pitchBottom) > gap
                || !filledBeamEndpointCore(gray, width, height, head, gap)
                || !filledBeamEndpointCore(raw, width, height, head, gap)
                || !hasLedgerInk(gray, width, height, head, gap, false)
                || !hasLedgerInk(raw, width, height, head, gap, false)) return false;
        float phase = (physical.pitchBottom - head.centerY()) / (gap * .5f);
        int step = Math.round(phase);
        if (step < 16 || step > 20 || (step & 1) != 0 || Math.abs(phase - step) > .36f) return false;
        int[] shaft = attachedRawStem(gray, width, height, head, gap, 2, 170);
        int[] rawShaft = attachedRawStem(raw, width, height, head, gap, 2, 170);
        if (shaft == null || shaft[2] != 1 || !sameDownwardLedgerShaft(shaft, rawShaft)
                || Math.abs(shaft[0] - head.minX()) > gap * .24f
                || shaft[1] < physical.top + gap * 1.8f || shaft[1] > physical.bottom + gap * .6f)
            return false;
        int ledgers = (step - 8) / 2;
        if (!UpperLedgerChains.highSoloStaffLedgerShaft(gray, width, height, head, physical, shaft, ledgers)
                || !UpperLedgerChains.highSoloStaffLedgerShaft(raw, width, height, head, physical, rawShaft, ledgers))
            return false;

        Component lower = null, before = null, after = null;
        for (Component peer : heads) {
            float dx = peer.centerX() - head.centerX(), dy = peer.centerY() - head.centerY();
            if (Math.abs(dx) <= gap * .22f && Math.abs(dy - gap * 3.5f) <= gap * .22f
                    && FilledSparseBeamHead.completeInterior(
                            gray, width, height, peer.centerX(), peer.centerY(), gap)
                    && FilledSparseBeamHead.completeInterior(
                            raw, width, height, peer.centerX(), peer.centerY(), gap)
                    && sameDownwardLedgerShaft(
                            shaft, attachedRawStem(gray, width, height, peer, gap, 2, 170))
                    && sameDownwardLedgerShaft(
                            rawShaft, attachedRawStem(raw, width, height, peer, gap, 2, 170))) {
                if (lower != null) return false;
                lower = peer;
            } else if (Math.abs(dx) >= gap * 1.4f && Math.abs(dx) <= gap * 2.8f
                    && Math.abs(dy) <= gap * 2.1f) {
                if (dx < 0 && (before == null || peer.centerX() > before.centerX())) before = peer;
                if (dx > 0 && (after == null || peer.centerX() < after.centerX())) after = peer;
            }
        }
        if (lower == null || before == null || after == null) return false;
        if (legacyJoinedSupport
                && doubleBeamOnBothSides(gray, width, height, before, head, after, gap)
                && doubleBeamOnBothSides(raw, width, height, before, head, after, gap)) return true;
        return !competingPrintedCore(labels, gray, width, height, head, physical, staffs)
                && separatedDownstemDoubleBeam(gray, width, height, before, head, after, physical)
                && separatedDownstemDoubleBeam(raw, width, height, before, head, after, physical);
    }

    /** The outside shaft remains separate from the two connected shafts at a double-beam edge. */
    private static boolean separatedDownstemDoubleBeam(
            byte[] plane, int width, int height,
            Component outside, Component head, Component inside, Staff staff) {
        float gap = staff.pitchGap;
        var budget = new PrintedBeamShafts.Budget(100_000);
        var unconnected = downShaft(plane, width, height, outside, gap, budget);
        var middle = downShaft(plane, width, height, head, gap, budget);
        var connected = downShaft(plane, width, height, inside, gap, budget);
        if (unconnected == null || middle == null || connected == null) return false;
        boolean first = outside.centerX() < head.centerX();
        if (!WrappedEighthTriplets.matchesBeamRails(plane, width, height,
                        first ? middle : connected, first ? connected : middle, gap, 2)
                || WrappedEighthTriplets.matchesBeamRails(plane, width, height,
                        first ? unconnected : middle, first ? middle : unconnected, gap, 2)) return false;
        var left = first ? unconnected : middle;
        var right = first ? middle : unconnected;
        int margin = Math.round(gap * .5f);
        int begin = left.right() + margin, finish = right.left() - margin;
        int top = Math.round(Math.min(left.endY(), right.endY()) - gap * 1.2f);
        int bottom = Math.round(Math.max(left.endY(), right.endY()) + gap * .45f);
        if (begin < 0 || finish >= width || top < 0 || bottom >= height
                || finish - begin + 1 < gap * .60f) return false;
        int clearColumns = 0;
        for (int x = begin; x <= finish; x++) {
            int offStaff = 0, clear = 0;
            for (int y = top; y <= bottom; y++) {
                float line = (staff.pitchBottom - y) / gap;
                if (line > -.22f && line < 4.22f && Math.abs(line - Math.round(line)) < .22f)
                    continue;
                offStaff++;
                if ((plane[y * width + x] & 255) >= 205) clear++;
            }
            if (offStaff >= gap && clear >= offStaff * .93f) clearColumns++;
        }
        return clearColumns >= Math.ceil(gap * .60f);
    }

    /** Promote a filled terminal octave only when both planes give it two leftward rails. */
    static boolean separatedTerminalOctaveRails(
            byte[] gray, byte[] raw, int width, int height,
            Component head, Staff physical, List<Component> heads) {
        float gap = physical.pitchGap;
        if (raw == null || gap < 12 || gap > 24
                || head.centerY() < physical.top - gap * 7
                || head.centerY() > physical.top - gap * 1.1f
                || !filledBeamEndpointCore(gray, width, height, head, gap)
                || !filledBeamEndpointCore(raw, width, height, head, gap)) return false;
        var shaft = attachedRawStem(gray, width, height, head, gap, 2, 170);
        var printed = attachedRawStem(raw, width, height, head, gap, 2, 170);
        if (shaft == null || shaft[2] != 1 || !sameDownwardLedgerShaft(shaft, printed))
            return false;
        Component mate = null;
        for (var peer : heads) {
            if (Math.abs(peer.centerX() - head.centerX()) > gap * .22f
                    || Math.abs(Math.abs(peer.centerY() - head.centerY()) - gap * 3.5f) > gap * .25f
                    || !filledBeamEndpointCore(gray, width, height, peer, gap)
                    || !filledBeamEndpointCore(raw, width, height, peer, gap)
                    || !sameDownwardLedgerShaft(
                            shaft, attachedRawStem(gray, width, height, peer, gap, 2, 170))
                    || !sameDownwardLedgerShaft(
                            printed, attachedRawStem(raw, width, height, peer, gap, 2, 170))) continue;
            if (mate != null) return false;
            mate = peer;
        }
        if (mate == null) return false;
        var upper = head.centerY() < mate.centerY() ? head : mate;
        float step = (physical.pitchBottom - upper.centerY()) / (gap * .5f);
        if (step < 17.5f || step > 21.3f || Math.abs(step - Math.round(step)) > .35f)
            return false;
        Component before = null, after = null;
        for (var peer : heads) {
            float dx = peer.centerX() - upper.centerX();
            if (Math.abs(dx) < gap * 1.50f || Math.abs(dx) > gap * 2.65f
                    || Math.abs(peer.centerY() - upper.centerY()) > gap * 2.0f
                    || !filledBeamEndpointCore(gray, width, height, peer, gap)
                    || !filledBeamEndpointCore(raw, width, height, peer, gap)) continue;
            if (dx < 0 && (before == null || before.centerX() < peer.centerX())) before = peer;
            if (dx > 0 && (after == null || after.centerX() > peer.centerX())) after = peer;
        }
        return before != null && after != null
                && separatedDownstemDoubleBeam(gray, width, height, after, upper, before, physical)
                && separatedDownstemDoubleBeam(raw, width, height, after, upper, before, physical);
    }

    private static boolean doubleBeamOnBothSides(
            byte[] plane, int width, int height, Component a, Component b, Component c, float gap) {
        var budget = new PrintedBeamShafts.Budget(200_000);
        var left = downShaft(plane, width, height, a, gap, budget);
        var middle = downShaft(plane, width, height, b, gap, budget);
        var right = downShaft(plane, width, height, c, gap, budget);
        return left != null && middle != null && right != null
                && WrappedEighthTriplets.matchesBeamRails(plane, width, height, left, middle, gap, 2)
                && WrappedEighthTriplets.matchesBeamRails(plane, width, height, middle, right, gap, 2);
    }

    // Ledger admission must see this evidence before a shaft crossing a
    // sloped staff is counted as a beam or the head is discarded altogether.
    static boolean dividedUpperHalf(byte[] gray, byte[] raw, int w, int h,
            Component head, Staff staff, List<Component> heads) {
        float gap = staff.gap;
        if (staff.count != 2 || staff.index != 0 || head.centerY() > staff.top
                || gap < 10 || gap > 25 || !sameRaster(gray, raw) || gray == raw
                || head.area() < .86f * gap * gap || head.area() > 3.5f * gap * gap
                || head.maxX() - head.minX() < gap || head.maxY() - head.minY() < .75f * gap) return false;
        int[] shaft = attachedRawStem(gray, w, h, head, gap);
        if (shaft == null || shaft[2] != 1 || !sameDownwardLedgerShaft(shaft, attachedRawStem(raw, w, h, head, gap)))
            return false;
        float local = (shaft[1] - head.centerY()) / 4.2f;
        if (head.area() > gap*gap*2.3f) {
            float pitch=(shaft[1]-head.centerY())/4f;
            return pitch>=gap*.86f && pitch<=gap*1.14f
                && WholeHeadPocketEvidence.shadedLedgerHalf(gray,raw,w,h,head.centerX(),head.centerY(),pitch*1.08f)
                && PlainQuarterShaftInk.ledgerStem(gray,w,h,head.centerX(),head.centerY(),pitch,2)
                && PlainQuarterShaftInk.ledgerStem(raw,w,h,head.centerX(),head.centerY(),pitch,2);
        }
        if (local < gap * .8f || local > gap * 1.3f
                || !WholeHeadPocketEvidence.shadedLedgerHalf(gray, raw, w, h, head.centerX(), head.centerY(), local)
                || !StaffLocalRules.bareSecondLedger(gray, w, h, head.centerX(), head.centerY(), local,
                        shaft[0], shaft[1], new int[]{0})) return false;
        for (var peer : heads)
            if (peer != head && Math.abs(peer.centerX() - head.centerX()) < local
                    && Math.abs(peer.centerY() - head.centerY()) < 4 * local) return false;
        return true;
    }

    // A shallow crossing at a staff rule can be read as a single slash.
    // Veto only a registered crossing supported by both source planes.
    static boolean dividedHalfCrossing(byte[] gray, byte[] raw, int w, int h, Component head, int[] stroke) {
        if (stroke.length != 6 || stroke[0] != 1) return false;
        float gap = (stroke[4] - head.centerY()) / 4.2f;
        return StaffLocalRules.bareSecondLedger(gray, w, h, head.centerX(), head.centerY(), gap,
                        stroke[3], stroke[4], stroke)
                && StaffLocalRules.bareSecondLedger(raw, w, h, head.centerX(), head.centerY(), gap,
                        stroke[3], stroke[4], stroke);
    }

    // A dark exposure can compress both openings of a split half head.
    // Require the dividing line and both lower ledgers in the same frame.
    private static boolean dimHighHalf(byte[] gray, byte[] raw, int w, int h, float x, float y, float g) {
        if (!WholeHeadPocketEvidence.dimLedgerHalf(gray, raw, w, h, x, y, g)
                || x < 3*g || x + 3*g >= w || y + 3*g >= h) return false;
        int cx = Math.round(x), span = Math.round(.46f*g);
        for (int i = 1; i <= 2; i++) {
            float row = y+i*g;
            float a = LedgerLineEvidence.ledgerLineInStaffFrame(gray,w,h,x,cx-span,cx+span,row,g,true,160,0);
            float b = LedgerLineEvidence.ledgerLineInStaffFrame(raw,w,h,x,cx-span,cx+span,row,g,true,160,0);
            if (!(Math.abs(a-row) < .22f*g && Math.abs(b-a) < .12f*g)) return false;
        }
        return true;
    }

    static boolean isolatedDividedHalf(byte[] gray, byte[] raw, int w, int h,
            Component head, List<Component> heads, float gap) {
        if (!WholeHeadPocketEvidence.dividedHalf(gray, raw, w, h, head.centerX(), head.centerY(), gap)
                && !dimHighHalf(gray, raw, w, h, head.centerX(), head.centerY(), gap))
            return false;
        int[] shaft = attachedRawStem(gray, w, h, head, gap);
        if (shaft == null || shaft[2] != 1 || shaft[1] - head.centerY() < 2.4f*gap) return false;
        int[] source = attachedRawStem(raw, w, h, head, gap);
        if (!sameDownwardLedgerShaft(shaft, source)
                && !shadedHalfShaft(gray, raw, w, h, head.centerX(), head.centerY(), gap, shaft, source))
            return false;
        for (var peer : heads)
            if (peer != head && Math.abs(peer.centerX() - head.centerX()) < gap
                    && Math.abs(peer.centerY() - head.centerY()) < 4*gap) return false;
        return true;
    }

    // A dark photograph can bridge a faded stem tip to the next staff rule.
    // Verify the original axis at the local paper contrast, retaining both
    // the divided-oval proof and the original two-pixel endpoint tolerance.
    static boolean shadedHalfShaft(byte[] gray, byte[] raw, int w, int h,
            float x, float y, float gap, int[] shaft, int[] source) {
        if (source == null || source[2] != 1 || Math.abs(source[0] - shaft[0]) > 2
                || source[1] - shaft[1] < .65f * gap || source[1] - shaft[1] > 1.4f * gap
                || PrintedStemDirection.detect(gray, w, h, x, y, gap) != -1
                || PrintedStemDirection.detect(raw, w, h, x, y, gap) != -1) return false;
        int cy = Math.round(y);
        int threshold = BeamInkThreshold.at(raw, w, h, shaft[0], cy, shaft[1], gap);
        if (threshold > 150) return false;
        int end = cy, blank = 0;
        for (int row = cy; row <= source[1]; row++) {
            if ((raw[row * w + shaft[0]] & 255) < threshold - 5) {
                end = row;
                blank = 0;
            } else if (++blank > 2) break;
        }
        return Math.abs(shaft[1] - end) <= 2;
    }

    static boolean sameDownwardLedgerShaft(int[] own, int[] other) {
        return other != null
                && other[2] == 1
                && Math.abs(own[0] - other[0]) <= 2
                && Math.abs(own[1] - other[1]) <= 2;
    }

    /** A connected downward sixth can carry abbreviated ledgers near the two head outlines. */
    static boolean sharedBeamedUpperSixthLedger(
            byte[] labels,
            byte[] gray,
            byte[] raw,
            int width,
            int height,
            Component head,
            Staff physical,
            Staff owner,
            List<Staff> staffs,
            List<Component> heads) {
        float gap = physical.pitchGap;
        float position = (physical.pitchBottom - head.centerY()) * 2 / gap;
        int step = Math.round(position);
        boolean highSpace = step == 19;
        if (raw == null
                || owner.count != 1
                || gap < 12
                || gap > 26
                || (!highSpace && (step < 12 || step > 15))
                || Math.abs(position - step) > (highSpace ? .48f : .35f)
                || Math.abs(physical.pitchBottom - owner.pitchBottom) > gap
                || !filledBeamEndpointCore(gray, width, height, head, gap)
                || !filledBeamEndpointCore(raw, width, height, head, gap)
                || competingPrintedCore(labels, gray, width, height, head, physical, staffs))
            return false;

        int[] own = attachedRawStem(gray, width, height, head, gap, 2, 170);
        int[] printed = attachedRawStem(raw, width, height, head, gap, 2, 170);
        if (own == null
                || own[2] != 1
                || !sameDownwardLedgerShaft(own, printed)
                || Math.abs(own[0] - head.minX()) > gap * .22f
                || own[1] < physical.top + gap * (highSpace ? 2.1f : 2.2f)
                || own[1] > physical.bottom + gap * .6f) return false;

        Component lower = null;
        for (var peer : heads) {
            float lowerPosition = (physical.pitchBottom - peer.centerY()) * 2 / gap;
            if (Math.abs(peer.centerX() - head.centerX()) > gap * .20f
                    || Math.abs(lowerPosition - (step - 5)) > .36f
                    || !filledBeamEndpointCore(gray, width, height, peer, gap)
                    || !filledBeamEndpointCore(raw, width, height, peer, gap)
                    || staffForHead(labels, gray, width, height, staffs, peer) != owner
                    || !sameDownwardLedgerShaft(
                            own, attachedRawStem(gray, width, height, peer, gap, 2, 170))
                    || !sameDownwardLedgerShaft(
                            printed, attachedRawStem(raw, width, height, peer, gap, 2, 170)))
                continue;
            if (lower != null) return false;
            lower = peer;
        }
        if (lower == null) return false;

        for (int ledger = 10; ledger <= step; ledger += 2) {
            float row = physical.pitchBottom - ledger * gap * .5f;
            Component onLedger = ledger == step ? head : ledger == step - 5 ? lower : null;
            if (onLedger != null) {
                // At a high sixth the lower head's ledger can meet the preceding
                // chord's rule. The matching peaks on both flanks still identify its row.
                float corrected = printedLedgerLine(gray, width, height, onLedger, row, gap, !highSpace);
                float source = printedLedgerLine(raw, width, height, onLedger, row, gap, !highSpace);
                if (!Float.isFinite(corrected)
                        || !Float.isFinite(source)
                        || Math.abs(corrected - source) > gap * .12f) return false;
                continue;
            }
            boolean touchesHead = ledger == step - 1;
            if (!shortUpperSpaceLedger(gray, width, height, head, own[0], row, gap, touchesHead)
                    || !shortUpperSpaceLedger(
                            raw, width, height, head, printed[0], row, gap, touchesHead))
                return false;
        }

        var budget = new PrintedBeamShafts.Budget(200_000);
        var shaft = downShaft(gray, width, height, head, gap, budget);
        var rawShaft = downShaft(raw, width, height, head, gap, budget);
        if (shaft == null
                || rawShaft == null
                || Math.abs(shaft.left() - own[0]) > 2
                || Math.abs(rawShaft.left() - printed[0]) > 2
                || Math.abs(shaft.endY() - own[1]) > 2
                || Math.abs(rawShaft.endY() - printed[1]) > 2) return false;
        // Far above the staff, follow the lower head into the previous column's
        // double rail. Its filled body stays distinct from the upper ledger ends.
        float neighborY = highSpace ? lower.centerY() : head.centerY();
        for (var peer : heads) {
            float dx = peer.centerX() - head.centerX();
            if (highSpace && dx >= 0
                    || Math.abs(dx) < gap * 1.5f
                    || Math.abs(dx) > gap * 2.4f
                    || Math.abs(peer.centerY() - neighborY) > gap * (highSpace ? 1.2f : 1.6f)
                    || staffForHead(labels, gray, width, height, staffs, peer) != owner
                    || !filledBeamEndpointCore(gray, width, height, peer, gap)
                    || !filledBeamEndpointCore(raw, width, height, peer, gap)) continue;
            var other = downShaft(gray, width, height, peer, gap, budget);
            var rawOther = downShaft(raw, width, height, peer, gap, budget);
            if (other == null
                    || rawOther == null
                    || Math.abs(other.left() - rawOther.left()) > 2
                    || Math.abs(other.endY() - rawOther.endY()) > 2) continue;
            if (WrappedEighthTriplets.matchesBeamRails(
                            gray,
                            width,
                            height,
                            dx < 0 ? other : shaft,
                            dx < 0 ? shaft : other,
                            gap,
                            2)
                    && WrappedEighthTriplets.matchesBeamRails(
                            raw,
                            width,
                            height,
                            dx < 0 ? rawOther : rawShaft,
                            dx < 0 ? rawShaft : rawOther,
                            gap,
                            2)) return true;
        }
        return false;
    }

    /** A compact downstem chord can have ledgers aligned to its shaft rather than the oval rim. */
    /** A complete lower head can supply the ledger position of a shared-shaft harmonic. */
    static boolean lowerHarmonicOnSharedUpstem(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            Component stop, Staff staff, List<Component> heads) {
        if (source == null || source.length != gray.length || staff.count != 1) return false;
        float gap = staff.gap;
        float depth = stop.centerY() - staff.bottom;
        int span = stop.maxX() - stop.minX() + 1, heightOfHead = stop.maxY() - stop.minY() + 1;
        if (gap < 10 || gap > 26 || depth < gap * 1.65f || depth > gap * 2.3f
                || span < gap * 1.08f || span > gap * 1.65f || heightOfHead < gap * .87f
                || heightOfHead > gap * 1.28f || stop.area() < span * heightOfHead * .68f) return false;
        Component touch = null;
        for (var candidate : heads) {
            if (candidate.area() > gap * gap * .28f
                    || Math.abs(candidate.centerX() - stop.centerX()) > gap * .25f
                    || Math.abs(stop.centerY() - candidate.centerY() - gap * 1.5f) > gap * .28f) continue;
            if (touch != null) return false;
            touch = candidate;
        }
        if (touch == null || HollowHeadEvidence.hasOpenCenter(labels, gray, width, height, stop, gap)
                || HollowHeadEvidence.hasOpenCenter(labels, source, width, height, stop, gap))
            return false;
        if (!ArtificialHarmonics.joinedQuarterStem(
                    gray, width, height, stop.centerX(), stop.centerY(), gap, 1)
                || !ArtificialHarmonics.joinedQuarterStem(
                    source, width, height, stop.centerX(), stop.centerY(), gap, 1))
            return false;

        var budget = new PrintedBeamShafts.Budget(150_000);
        var a = PrintedBeamShafts.at(gray, width, height, stop.centerX(), stop.centerY(), gap, budget);
        var b = PrintedBeamShafts.at(source, width, height, stop.centerX(), stop.centerY(), gap, budget);
        if (budget.refused() || a.size() != 1 || b.size() != 1
                || a.get(0).direction() != -1 || b.get(0).direction() != -1) return false;
        for (int col = Math.max(a.get(0).left(), b.get(0).left());
                col <= Math.min(a.get(0).right(), b.get(0).right()); col++)
            if (ArtificialHarmonics.shaftCrossedDiamond(
                        gray, width, height, stop.centerX(), stop.centerY() - gap * 1.5f, gap, col, 1, true)
                    && ArtificialHarmonics.shaftCrossedDiamond(
                        source, width, height, stop.centerX(), stop.centerY() - gap * 1.5f, gap, col, 1, true)) return true;
        return false;
    }

    static boolean filledBeamedDyadLedger(
            byte[] labels,
            byte[] gray,
            byte[] raw,
            int width,
            int height,
            Component head,
            Staff staff,
            List<Staff> staffs,
            List<Component> heads) {
        float gap = staff.pitchGap;
        float depth = (staff.top - head.centerY()) / gap;
        if (raw == null
                || gap < 10
                || gap > 28
                || depth < 1.8f
                || depth > 5.8f
                || !filledBeamEndpointCore(gray, width, height, head, gap)
                || competingPrintedCore(labels, gray, width, height, head, staff, staffs))
            return false;
        int[] stem = attachedRawStem(gray, width, height, head, gap, 2, 170);
        if (sharedLedgerDyad(gray, raw, width, height, head, staff, heads, stem)) return true;
        if (stem == null || stem[2] != 1 || stem[1] < staff.top + gap) return false;
        Component sameShaft = null;
        for (var peer : heads) {
            float dy = Math.abs(head.centerY() - peer.centerY());
            if (Math.abs(head.centerX() - peer.centerX()) > gap * .15f
                    || dy < gap * .78f
                    || dy > gap * 1.22f
                    || !filledBeamEndpointCore(gray, width, height, peer, gap)) continue;
            int[] other = attachedRawStem(gray, width, height, peer, gap, 2, 170);
            if (other == null
                    || other[2] != 1
                    || Math.abs(other[0] - stem[0]) > 2
                    || Math.abs(other[1] - stem[1]) > 2) continue;
            if (sameShaft != null) return false;
            sameShaft = peer;
        }
        if (sameShaft == null) return false;
        float ledgerCenter = (head.centerX() + sameShaft.centerX()) * .5f;
        int ledgerCount = 0;
        for (int step = 1; step < depth - .38f; step++) {
            float y = staff.top - gap * step;
            if (y >= sameShaft.minY() - gap * .16f && y <= sameShaft.maxY() + gap * .16f) continue;
            if (!finiteStemsideLedger(gray, width, height, ledgerCenter, stem[0], y, gap)
                    || !finiteStemsideLedger(raw, width, height, ledgerCenter, stem[0], y, gap))
                return false;
            ledgerCount++;
        }
        if (ledgerCount == 0) return false;
        for (var peer : heads) {
            float dx = Math.abs(peer.centerX() - head.centerX());
            if (dx < gap * 1.8f
                    || dx > gap * 3.15f
                    || Math.abs(peer.centerY() - head.centerY()) > gap * 2.2f
                    || !filledBeamEndpointCore(gray, width, height, peer, gap)) continue;
            int[] other = attachedRawStem(gray, width, height, peer, gap, 2, 170);
            if (other == null || other[2] != 1 || other[1] < staff.top + gap) continue;
            int[] left = stem[0] < other[0] ? stem : other;
            int[] right = left == stem ? other : stem;
            if (LinkedFilledThirds.joined(gray, width, gap, left, right)
                    && LinkedFilledThirds.joined(raw, width, gap, left, right)) return true;
        }
        return false;
    }

    // A shaft can cross the visible wing of a pale ledger. The upper stem
    // search can also stop at its search limit before reaching the beam.
    // Check the shaft through both ovals instead of comparing its two tips.
    private static boolean sharedLedgerDyad(byte[] prepared, byte[] raw, int width, int height,
            Component head, Staff staff, List<Component> heads, int[] stem) {
        float gap = staff.pitchGap;
        if (stem == null || prepared == raw || !sameRaster(prepared,raw)
                || !filledBeamEndpointCore(raw,width,height,head,gap)) return false;
        Component partner = null;
        for (var peer : heads) {
            if (peer == head || Math.abs(peer.centerX()-head.centerX()) > .16f*gap) continue;
            float span = Math.abs(head.centerY()-peer.centerY())/gap;
            if (Math.min(Math.abs(span-1),Math.abs(span-2)) > .16f
                    || staff.top-peer.centerY() < 1.7f*gap || staff.top-peer.centerY() > 5*gap
                    || !filledBeamEndpointCore(prepared,width,height,peer,gap)
                    || !filledBeamEndpointCore(raw,width,height,peer,gap)) continue;
            if (partner != null) return false;
            partner = peer;
        }
        if (partner == null) return false;
        int shaft = stem[0], direction = stem[2];
        var other = attachedRawStem(prepared,width,height,partner,gap,2,170);
        if (other == null || other[2] != direction || Math.abs(other[0]-shaft) > .16f*gap
                || Math.abs(shaft - (direction > 0 ? head.minX() : head.maxX())) > .32f*gap
                || Math.abs(shaft - (direction > 0 ? partner.minX() : partner.maxX())) > .32f*gap)
            return false;
        float top = Math.min(head.centerY(),partner.centerY()), bottom = Math.max(head.centerY(),partner.centerY());
        int from = Math.round(direction > 0 ? top : top-1.25f*gap);
        int to = Math.round(direction > 0 ? bottom+1.25f*gap : bottom);
        if (from < 0 || to >= height || shaft <= 0 || shaft+1 >= width
                || !hasLedgerInk(prepared,width,height,head,gap,false)) return false;
        for (int y = from; y <= to; y++) {
            int at = y*width+shaft;
            if (Math.min(raw[at]&255,Math.min(raw[at-1]&255,raw[at+1]&255)) > 200
                    || Math.min(prepared[at]&255,Math.min(prepared[at-1]&255,prepared[at+1]&255)) > 175)
                return false;
        }
        int cx = Math.round((head.centerX()+partner.centerX())*.5f), half = Math.round(.7f*gap);
        int exposed = 0;
        for (int line = 1; line <= 5; line++) {
            float row = staff.top-line*gap;
            if (row < top+.6f*gap) break;
            if (Math.abs(row-bottom) < .62f*gap) continue;
            if (!BilateralLedgerContrast.proved(prepared,width,height,cx-half,cx+half,row,gap,shaft)
                    || !BilateralLedgerContrast.proved(raw,width,height,cx-half,cx+half,row,gap,shaft)) return false;
            boolean finite = false;
            for (int y = Math.max(0,Math.round(row-gap*.23f)); y <= Math.min(height-1,Math.round(row+gap*.23f)); y++)
                if (UpperLedgerChains.shortLedgerRule(prepared,width,y,head,gap)) finite = true;
            if (!finite) return false;
            exposed++;
        }
        return exposed > 0;
    }

    static boolean finiteStemsideLedger(
            byte[] plane, int width, int height, float centerX, int stem, float y, float gap) {
        int cx = Math.round(centerX);
        int limit = Math.round(gap * 1.8f);
        int tolerance = Math.max(2, Math.round(gap * .20f));
        int first = Math.max(2, Math.round(y) - tolerance);
        int last = Math.min(height - 3, Math.round(y) + tolerance);
        if (cx - limit < 1 || cx + limit >= width - 1) return false;
        for (int row = first; row <= last; row++) {
            if ((plane[row * width + cx] & 255) >= 165) continue;
            int left = cx, right = cx;
            while (left > cx - limit && (plane[row * width + left - 1] & 255) < 165) left--;
            while (right < cx + limit && (plane[row * width + right + 1] & 255) < 165) right++;
            int span = right - left + 1;
            if (left == cx - limit
                    || right == cx + limit
                    || left > stem + gap * .3f
                    || right - cx < gap * .50f
                    || span < gap * 1.35f
                    || span > gap * 3.25f) continue;
            int inspected = 0, thin = 0;
            for (int x = Math.max(stem + Math.round(gap * .35f), left); x <= right; x++) {
                inspected++;
                if (ShadedLedgerRule.thin(plane, width, height, x, row, gap)) thin++;
            }
            if (inspected >= gap * .85f && thin >= inspected * .75f) return true;
        }
        return false;
    }

    static int[] ledgerInkLimits(
            byte[] gray, int width, int height, Component head, float gap) {
        int[] normal = {160, 185};
        if (gray == null) return normal;
        int[] ink = new int[256], paper = new int[256];
        int ni = 0, np = 0;
        for (int y = Math.max(0, head.minY()); y <= Math.min(height - 1, head.maxY()); y++)
            for (int x = Math.max(0, head.minX()); x <= Math.min(width - 1, head.maxX()); x++) {
                ink[gray[y * width + x] & 255]++;
                ni++;
            }
        int radius = Math.max(8, Math.round(gap * 2));
        for (int y = Math.max(0, head.minY() - radius);
                y <= Math.min(height - 1, head.maxY() + radius);
                y += 2)
            for (int x = Math.max(0, head.minX() - radius);
                    x <= Math.min(width - 1, head.maxX() + radius);
                    x += 2) {
                paper[gray[y * width + x] & 255]++;
                np++;
            }
        if (ni < 6 || np < 12) return normal;
        int dark = 0, light = 0, sum = 0;
        for (int i = 0; i < 256; i++) {
            sum += ink[i];
            if (sum >= Math.max(1, ni / 4)) {
                dark = i;
                break;
            }
        }
        sum = 0;
        for (int i = 0; i < 256; i++) {
            sum += paper[i];
            if (sum >= np * .9f) {
                light = i;
                break;
            }
        }
        if (dark < 70 || dark > 205 || light - dark < 45) return normal;
        // A pale antialiased curve on an otherwise crisp scan is not faded ink.
        // Bound the head estimate by the surrounding printed strokes.
        sum = 0;
        for (int i = 0; i < 256; i++) {
            sum += paper[i];
            if (sum >= np * .05f) {
                dark = Math.min(dark, i);
                break;
            }
        }
        if (dark < 70 || dark > 205 || light - dark < 45) return normal;
        return new int[] {
            Math.min(225, Math.max(160, Math.round(dark + (light - dark) * 160f / 255))),
            Math.min(235, Math.max(185, Math.round(dark + (light - dark) * 185f / 255)))
        };
    }

    static boolean hasLedgerInk(
            byte[] gray, int width, int height, Component head, float gap, boolean roundedGrace) {
        int[] limits = ledgerInkLimits(gray, width, height, head, gap);
        // Use the same local contrast for a ledger note's stem and horizontal rules.
        int stemInk = Math.min(limits[1], limits[0] + 10);
        boolean stemless =
                attachedRawStem(
                                gray,
                                width,
                                height,
                                head,
                                gap,
                                Math.max(1, Math.round(gap * .16f)),
                                stemInk)
                        == null;
        boolean reduced = roundedGrace || LedgerHeadRecovery.reducedLedgerHead(gray, width, height, head, gap);
        float minimum = LedgerHeadRecovery.ledgerRunMinimum(head, gap, reduced);
        int left = Math.max(0, Math.round(head.centerX() - gap * 1.2f));
        int right = Math.min(width - 1, Math.round(head.centerX() + gap * 1.2f));
        float headReach = !stemless && !reduced ? .9f : .65f;
        for (int y = Math.max(0, Math.round(head.centerY() - gap * headReach));
                y <= Math.min(height - 1, Math.round(head.centerY() + gap * headReach));
                y++) {
            int run = 0, strongInRun = 0;
            for (int x = left; x <= right; x++) {
                boolean strong = (gray[y * width + x] & 255) < limits[0];
                if (!strong && y > 0 && y + 1 < height)
                    strong =
                            (gray[(y - 1) * width + x] & 255) < limits[0]
                                    || (gray[(y + 1) * width + x] & 255) < limits[0];
                boolean dark = strong || (gray[y * width + x] & 255) < limits[1];
                if (!dark && y > 0 && y + 1 < height)
                    dark =
                            (gray[(y - 1) * width + x] & 255) < limits[1]
                                    || (gray[(y + 1) * width + x] & 255) < limits[1];
                run = dark ? run + 1 : 0;
                strongInRun = dark ? strongInRun + (strong ? 1 : 0) : 0;
                // A horizontal instruction arrow also ends in a head-like blob.
                // A stemless ledger note has rule ink on both sides of its oval.
                if (run >= minimum
                        && strongInRun >= minimum * .6f
                        && (!stemless && !reduced || (x - run + 1 < head.minX() && x > head.maxX())))
                    return true;
            }
        }
        return false;
    }

    /**
     * Rounded grace heads must survive ledger validation before ornament grouping. Require a short,
     * beamed prefix and a substantially larger following principal.
     */
    static List<Component> roundedLedgerGraceHeads(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<Component> heads,
            List<Staff> staffs) {
        List<Component> result = new ArrayList<>();
        if (gray == null) return result;
        List<Component> ordered = new ArrayList<>(heads);
        ordered.sort(Comparator.comparingDouble(h -> h.centerX()));
        for (int i = 0; i < ordered.size(); i++) {
            Component first = ordered.get(i);
            Staff staff = StaffHeadAssignment.nearestHeadStaff(staffs, first.centerY());
            if (staff == null || !roundedRawGraceHead(labels, gray, width, height, first, staff))
                continue;
            List<Component> prefix = new ArrayList<>();
            prefix.add(first);
            Component previous = first;
            for (int j = i + 1; j < ordered.size(); j++) {
                Component next = ordered.get(j);
                float dx = next.centerX() - previous.centerX();
                // Later heads cannot be closer once this x-sorted prefix is out of reach.
                if (dx > staff.pitchGap * 2.8f) break;
                if (StaffHeadAssignment.nearestHeadStaff(staffs, next.centerY()) != staff) continue;
                if (dx < staff.pitchGap * .65f
                        || Math.abs(next.centerY() - previous.centerY()) > staff.pitchGap * 2.5f) break;
                if (roundedRawGraceHead(labels, gray, width, height, next, staff)
                        && graceStemsShareBeam(
                                labels, gray, width, height, previous, next, staff.pitchGap)) {
                    prefix.add(next);
                    previous = next;
                    continue;
                }
                if (prefix.size() >= 2
                        && next.maxX() - next.minX() + 1 > staff.pitchGap * 1.05f
                        && prefix.stream().allMatch(head -> next.area() > head.area() * 1.65f))
                    result.addAll(prefix);
                break;
            }
        }
        return result;
    }

    static boolean graceStemsShareBeam(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component first,
            Component next,
            float gap) {
        return graceStemsShareBeam(labels, gray, width, height, first, next, gap, false);
    }

    static boolean graceStemsShareBeam(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component first,
            Component next,
            float gap,
            boolean requireEndpoints) {
        int[] a = attachedRawStem(gray, width, height, first, gap * .65f),
                b = attachedRawStem(gray, width, height, next, gap * .65f);
        if (a == null || b == null || a[2] != b[2] || b[0] - a[0] < gap * .6f) return false;
        for (int offset = 0; offset <= Math.round(gap * .8f); offset++) {
            int hits = 0, clear = 0, samples = 0;
            int nearFirst = 0, nearLast = 0, firstInk = 0, lastInk = 0;
            int endpointWindow = Math.max(4, Math.round(gap * .3f));
            for (int x = a[0] + 2; x <= b[0] - 2; x++) {
                float t = (x - a[0]) / (float) (b[0] - a[0]);
                int y = Math.round(a[1] + t * (b[1] - a[1]) - a[2] * offset);
                boolean ink = false, nonStaff = false;
                for (int dy = -1; dy <= 1; dy++)
                    if (y + dy >= 0 && y + dy < height) {
                        int at = (y + dy) * width + x;
                        if ((gray[at] & 255) <= 165) {
                            ink = true;
                            if (labels == null
                                    || labels[at] != OmrMeasurePostProcessor.STAFF
                                            && labels[at] != OmrMeasurePostProcessor.NOTEHEAD)
                                nonStaff = true;
                        }
                    }
                samples++;
                if (ink) hits++;
                if (nonStaff) clear++;
                if (x <= a[0] + endpointWindow) {
                    nearFirst++;
                    if (ink) firstInk++;
                }
                if (x >= b[0] - endpointWindow) {
                    nearLast++;
                    if (ink) lastInk++;
                }
            }
            // Ordinary-beam ownership must reach both independently found shafts.
            // Dense nearby beam/tuplet ink cannot hide a white gap at either end.
            boolean endpoints =
                    !requireEndpoints
                            || nearFirst > 0
                                    && nearLast > 0
                                    && firstInk * 3 >= nearFirst * 2
                                    && lastInk * 3 >= nearLast * 2;
            if (samples >= 6 && hits >= samples * .85f && clear >= samples * .65f && endpoints)
                return true;
        }
        return false;
    }

    private static boolean roundedRawGraceHead(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        if (head.maxX() - head.minX() + 1 > Math.round(staff.pitchGap * 1.10f)
                || head.maxY() - head.minY() + 1 > Math.round(staff.pitchGap)
                || head.area() > staff.pitchGap * staff.pitchGap * .80f) return false;
        int[] stem = attachedRawStem(gray, width, height, head, staff.pitchGap * .65f);
        if (stem == null || Math.abs(stem[1] - head.centerY()) > staff.pitchGap * 3.1f) return false;
        int beams = BeamCountEvidence.detectBeamCount(labels, gray, width, height, head, staff);
        return beams > 0
                && PrintedNoteValues.detectUnbeamedDuration(labels, gray, width, height, head, staff.pitchGap, beams)
                        < ScoreNoteEvent.DURATION_HALF;
    }
}
