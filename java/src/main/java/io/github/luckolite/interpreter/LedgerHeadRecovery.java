// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.RemoteLedgerEvidence.ledgerLineWithSingleWing;
import static io.github.luckolite.interpreter.ScoreGeometry.containingMeasureForStaff;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class LedgerHeadRecovery {
    private LedgerHeadRecovery() {}

    /** A compact double-beamed pair can own a first ledger at normal staff spacing. */
    static boolean palePairedLedgerGrace(
            byte[] gray, byte[] raw, int width, int height, Component head,
            Staff physical, Staff owner, List<Staff> staffs, List<Component> heads,
            List<MeasureRegion> measures) {
        float gap = physical.pitchGap;
        float distance = (physical.top - head.centerY()) / gap;
        if (raw == null || raw.length != gray.length || distance < .8f || distance > 1.25f
                || !compactOpticalGraceHead(head, gap)) return false;
        int bar = containingMeasureForStaff(measures, head.centerX() / width, head.centerY() / height, owner, height);
        if (bar < 0) return false;
        Component previous = null, next = null;
        for (Component candidate : heads) {
            if (candidate == head || Math.abs(candidate.centerX() - head.centerX()) > gap * 4
                    || nearestHeadStaff(staffs, candidate.centerY()) != owner
                    || containingMeasureForStaff(measures, candidate.centerX() / width,
                            candidate.centerY() / height, owner, height) != bar) continue;
            if (candidate.centerX() < head.centerX()
                    && (previous == null || candidate.centerX() > previous.centerX())) previous = candidate;
            if (candidate.centerX() > head.centerX()
                    && (next == null || candidate.centerX() < next.centerX())) next = candidate;
        }
        if (previous == null || next == null || !compactOpticalGraceHead(previous, gap)
                || head.centerX() - previous.centerX() < gap * .95f || head.centerX() - previous.centerX() > gap * 3
                || Math.abs(head.centerY() - previous.centerY()) > gap * 1.3f
                || next.centerX() - head.centerX() < gap * .65f
                || next.area() <= Math.max(head.area(), previous.area()) * 1.65f
                || next.maxX() - next.minX() + 1 <= gap * 1.05f
                || !hasInnerLedgerInk(gray, width, height, head, physical, true)
                || !hasInnerLedgerInk(raw, width, height, head, physical, true)) return false;
        return paleGraceShafts(gray, width, height, previous, head, gap) != null
                && paleGraceShafts(raw, width, height, previous, head, gap) != null;
    }

    static boolean compactOpticalGraceHead(Component head, float gap) {
        return head.maxX() - head.minX() + 1 <= Math.ceil(gap * .95f)
                && head.maxY() - head.minY() + 1 <= Math.ceil(gap * .78f)
                && head.area() <= gap * gap * .65f;
    }

    static int[][] paleGraceShafts(
            byte[] gray, int width, int height, Component first, Component last, float gap) {
        int blank = Math.max(2, Math.round(gap * .16f));
        int[] a = attachedRawStem(gray, width, height, first, gap * .65f, blank, 205);
        int[] b = attachedRawStem(gray, width, height, last, gap * .65f, blank, 205);
        return PairedGraceBeamInk.count(gray, width, height, a, b, gap) == 2 ? new int[][] {a, b} : null;
    }

    /** A proved single grace still needs every short rule at its written staff position. */
    static boolean slashedGraceLedgerChain(
            byte[] gray, byte[] raw, int width, int height, Component head,
            Staff physical, Staff owner, List<Staff> staffs, List<Component> heads,
            List<MeasureRegion> measures) {
        if (raw == null || raw.length != gray.length) return false;
        float gap = physical.pitchGap;
        float distance = (physical.top - head.centerY()) / gap;
        if (distance < 1.8f || distance >= 4
                || !reducedLedgerHead(gray, width, height, head, gap)
                || !CurvedFlagEvidence.openingGraceFlag(gray, width, height, head, gap)) return false;
        int measure = containingMeasureForStaff(measures, head.centerX() / width, head.centerY() / height, owner, height);
        if (measure < 0) measure = CurvedFlagEvidence.openingGraceMeasure(measures, head.centerX(), owner, width, height);
        if (measure < 0) return false;
        boolean principal = false;
        for (var candidate : heads) {
            float dx = candidate.centerX() - head.centerX();
            if (dx < gap * .65f || dx > gap * 3.5f
                    || Math.abs(candidate.centerY() - head.centerY()) > gap * 2.5f
                    || candidate.area() <= head.area() * 1.65f
                    || nearestHeadStaff(staffs, candidate.centerY()) != owner
                    || containingMeasureForStaff(measures, candidate.centerX() / width, candidate.centerY() / height,
                            owner, height) != measure
                    || attachedRawStem(gray, width, height, candidate, gap * .65f) == null) continue;
            principal = true;
            break;
        }
        if (!principal) return false;
        int count = (int) Math.floor(distance + .14f);
        for (int i = 1; i <= count; i++) {
            float y = physical.top - gap * i;
            if (!shortGraceLedgerRule(gray, width, height, head, gap, y)
                    || !shortGraceLedgerRule(raw, width, height, head, gap, y)) return false;
        }
        return true;
    }

    private static boolean shortGraceLedgerRule(
            byte[] gray, int width, int height, Component head, float gap, float center) {
        int margin = Math.max(2, Math.round(gap * .3f));
        int tol = Math.max(1, Math.round(gap * .18f));
        int outer = Math.max(2, Math.round(gap * .2f));
        int middle = Math.round(head.centerX()), y0 = Math.round(center);
        if (head.minX() - margin < 0 || head.maxX() + margin >= width
                || y0 - tol - outer < 0 || y0 + tol + outer >= height) return false;
        for (int y = y0 - tol; y <= y0 + tol; y++) {
            int threshold = Math.min(205,
                    BeamInkThreshold.at(gray, width, height, middle, y, y, gap) + 30);
            int left = middle, right = middle;
            if ((gray[y * width + middle] & 255) >= threshold) continue;
            while (left > head.minX() - margin && (gray[y * width + left - 1] & 255) < threshold) left--;
            while (right < head.maxX() + margin && (gray[y * width + right + 1] & 255) < threshold) right++;
            if (left >= head.minX() || right <= head.maxX()
                    || left == head.minX() - margin || right == head.maxX() + margin) continue;
            int thin = 0;
            boolean touchesOval = y > head.maxY() && y - outer >= head.minY() && y - outer <= head.maxY();
            for (int x = left; x <= right; x++)
                if (((gray[(y - outer) * width + x] & 255) >= threshold
                                || touchesOval && x >= head.minX() && x <= head.maxX())
                        && (gray[(y + outer) * width + x] & 255) >= threshold) thin++;
            if (thin * 4 >= (right - left + 1) * 3) return true;
        }
        return false;
    }

    /** Grace-sized heads use shorter ledger rules but retain the normal staff spacing. */
    static boolean reducedLedgerHead(
            byte[] gray, int width, int height, Component head, float gap) {
        if (head.maxX() - head.minX() + 1 > Math.round(gap * 1.05f)
                || head.maxY() - head.minY() + 1 > Math.round(gap * .95f)
                || head.area() > gap * gap * .72f
                || attachedRawStem(gray, width, height, head, gap * .65f) == null) return false;
        if (head.maxX() - head.minX() + 1 <= Math.round(gap * .95f) && head.area() <= gap * gap * .60f)
            return true;
        // Slightly wider grace masks need the printed oblique oval. Rounded
        // blobs still require the separate shared-beam/prefix proof.
        double sx = 0, sy = 0, sxx = 0, syy = 0, sxy = 0;
        int count = 0;
        for (int y = head.minY(); y <= head.maxY(); y++)
            for (int x = head.minX(); x <= head.maxX(); x++)
                if ((gray[y * width + x] & 255) < 165) {
                    double dx = x - head.minX(), dy = y - head.minY();
                    count++;
                    sx += dx;
                    sy += dy;
                    sxx += dx * dx;
                    syy += dy * dy;
                    sxy += dx * dy;
                }
        if (count < 8) return false;
        double variance = (sxx - sx * sx / count) * (syy - sy * sy / count);
        return variance > 0 && (sxy - sx * sy / count) / Math.sqrt(variance) < -.18;
    }

    static float ledgerRunMinimum(Component head, float gap, boolean reduced) {
        return reduced
                ? Math.max(
                        gap,
                        head.maxX() - head.minX() + 1 + 2 * Math.max(1, (int) Math.floor(gap * .1f)))
                : Math.round(gap * 1.5f);
    }

    private static boolean narrowShadedLedgerCrossing(
            byte[] gray, int width, int height, int x, int y, float gap, int inkLimit) {
        int core = 255;
        for (int yy = y - 1; yy <= y + 1; yy++) core = Math.min(core, gray[yy * width + x] & 255);
        if (core
                >= Math.max(
                        inkLimit > 160 ? inkLimit : 0,
                        BeamInkThreshold.at(gray, width, height, x, y, y, gap) + 15)) return false;
        int maximum = Math.max(1, Math.round(gap * .18f));
        int left = 0, right = 0;
        for (int d = 1; d <= maximum + 1; d++) {
            if (left == 0
                    && x - d >= 0
                    && ShadedLedgerRule.thin(gray, width, height, x - d, y, gap)) left = d;
            if (right == 0
                    && x + d < width
                    && ShadedLedgerRule.thin(gray, width, height, x + d, y, gap)) right = d;
        }
        return left > 0 && right > 0 && left + right - 1 <= maximum;
    }

    /** A new remote admission cannot borrow a complete oval from another printed staff core. */
    static boolean competingPrintedCore(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff owner,
            List<Staff> staffs) {
        if (staffs == null) return true;
        for (Staff other : staffs) {
            float[] frame = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, other, head);
            float bottom = frame[0], gap = frame[1], top = bottom - 4 * gap;
            if (head.maxY() < top || head.minY() > bottom) continue;
            if (Math.abs(bottom - owner.pitchBottom) < gap * .5f) continue;
            // findStaffs already admitted this independent frame. Missing local contrast
            // cannot establish unique remote ownership for a body crossing its core.
            return true;
        }
        return false;
    }

    static boolean completeUpperLedgerBody(
            byte[] gray, int width, int height, Component head, float gap) {
        int[] stem = attachedRawStem(gray, width, height, head, gap);
        return ClosedLedgerHeadBody.provedModelBoundary(gray, width, height,
                        head.minX(), head.minY(), head.maxX(), head.maxY(), gap, stem)
                || HollowLedgerModelEnvelope.proved(gray, width, height,
                        head.minX(), head.minY(), head.maxX(), head.maxY(), gap, stem);
    }

    static List<CompactGraceRail> recoverAttachedGracePairs(
            byte[] gray, byte[] source, int width, int height, List<Staff> staffs,
            List<Component> originalHeads, List<Component> symbols, List<Component> heads,
            Map<Component, Integer> graces, List<Component> faded,
            List<Component> filled) {
        if (gray == null || source == null) return List.of();
        List<CompactGraceRail> rails = new ArrayList<>();
        for (var first : originalHeads) {
            Staff staff = nearestHeadStaff(staffs, first.centerY());
            if (staff == null || graces.containsKey(first)) continue;
            float gap = staff.gap;
            if (!smallGracePairMember(first, gap)) continue;
            var a = compactDownstem(source, width, height, first, gap);
            if (a == null) continue;
            Component principal = null;
            for (var note : originalHeads) {
                float dx = note.centerX() - first.centerX();
                if (dx < gap * 2.8f || dx > gap * 4.7f
                        || Math.abs(note.centerY() - first.centerY()) > gap * .45f
                        || note.area() < first.area() * 1.8f || note.maxX() - note.minX() + 1 < gap * 1.25f)
                    continue;
                if (principal == null || note.centerX() < principal.centerX()) principal = note;
            }
            if (principal == null) continue;
            Component second = null, partial = null;
            int beam = -1;
            for (List<Component> candidates : List.of(originalHeads, symbols)) {
                for (var seed : candidates) {
                    float dx = seed.centerX() - first.centerX(), dy = first.centerY() - seed.centerY();
                    if (dx < gap * .9f || dx > gap * 2
                            || dy < gap * .35f || dy > gap * 1.35f
                            || principal.centerX() - seed.centerX() < gap * 1.15f) continue;
                    Component note = seed;
                    if (candidates == originalHeads && !smallGracePairMember(seed, gap)) {
                        note = completeCompactGraceSeed(source, gray, width, height, seed, gap);
                        if (note == null) continue;
                    }
                    if (principal.area() < note.area() * 1.55f || note.area() < first.area() * .65f
                            || !smallGracePairMember(note, gap)) continue;
                    var b = compactDownstem(source, width, height, note, gap);
                    // A staff crossing can extend one observed shaft beyond the connecting beam.
                    float endTolerance = gap * (note == seed ? .65f : 1.10f);
                    if (b == null || b[0] - a[0] < gap * .85f
                            || Math.abs(a[1] - b[1]) > endTolerance) continue;
                    int y = compactGraceRail(source, width, height, a, b, gap);
                    int painted = compactGraceRail(gray, width, height, a, b, gap);
                    if (y < 0 || painted < 0 || Math.abs(y - painted) > gap * .22f) continue;
                    if (second == null || note.area() > second.area()) {
                        second = note;
                        partial = note == seed ? null : seed;
                        beam = y;
                    }
                }
                if (second != null) break;
            }
            if (second == null) continue;
            if (partial != null) heads.remove(partial);
            if (!heads.contains(second)) {
                heads.add(second);
                faded.add(second);
                filled.add(second);
            }
            graces.put(first, 1);
            graces.put(second, 1);
            rails.add(new CompactGraceRail(first.centerX(), second.centerX(), beam, gap));
        }
        return List.copyOf(rails);
    }

    /** Recover a reduced grace pair when a staff rule interrupts the first semantic head. */
    static void recoverSplitTripleGracePairs(byte[] prepared, byte[] raw, int width, int height,
            List<Staff> staffs, List<Component> seeds, List<Component> heads,
            Map<Component, Integer> recovered, List<Component> filled, List<Component> owned) {
        if (!sameRaster(prepared, raw) || prepared == raw) return;
        for (var seed : seeds) {
            var staff = nearestHeadStaff(staffs, seed.centerY());
            if (staff == null || staff.index != 0 || staff.count != 2 || recovered.containsKey(seed)) continue;
            float gap = staff.gap;
            if (gap < 14 || gap > 26 || seed.area() < gap * gap * .06f || seed.area() > gap * gap * .14f
                    || seed.maxX() - seed.minX() + 1 > gap * .48f || seed.maxY() - seed.minY() + 1 > gap * .39f)
                continue;
            Component before = null, second = null, after = null;
            for (var other : seeds) {
                float dx = other.centerX() - seed.centerX(), dy = seed.centerY() - other.centerY();
                if (dx >= -gap * 1.9f && dx <= -gap * 1.05f && dy >= gap * .25f
                        && dy <= gap && other.area() >= gap * gap * .64f) before = other;
                if (dx >= gap * 1.12f && dx <= gap * 1.55f
                        && dy >= gap * .40f && dy <= gap * .76f
                        && other.area() >= gap * gap * .18f && other.area() <= gap * gap * .39f
                        && other.maxX() - other.minX() + 1 <= gap * .72f
                        && other.maxY() - other.minY() + 1 <= gap * .80f
                        && !recovered.containsKey(other)) second = other;
                if (dx >= gap * 2.55f && dx <= gap * 3.20f
                        && Math.abs(dy) <= gap * .28f && other.area() >= gap * gap * .64f) after = other;
            }
            if (before == null || second == null || after == null) continue;
            var first = splitTripleGraceLobe(prepared, raw, width, height, seed, gap);
            if (first == null || !splitTripleGraceCap(prepared, raw, width, height, first, second, gap))
                continue;
            heads.remove(seed);
            heads.add(first);
            filled.add(first);
            recovered.put(first, 3);
            recovered.put(second, 3);
            owned.add(first);
            owned.add(second);
        }
    }

    private static Component splitTripleGraceLobe(byte[] prepared, byte[] raw, int width, int height,
            Component seed, float gap) {
        int left = seed.minX() - Math.round(gap * .23f), top = seed.minY() - Math.round(gap * .33f);
        int right = seed.maxX() + Math.round(gap * .26f), bottom = seed.maxY() + Math.round(gap * .16f);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return null;
        int columns = right - left + 1, rows = bottom - top + 1;
        byte[] mask = new byte[columns * rows];
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++)
                if ((prepared[y * width + x] & 255) <= 150 && (raw[y * width + x] & 255) <= 150)
                    mask[(y - top) * columns + x - left] = OmrMeasurePostProcessor.NOTEHEAD;
        Component result = null;
        for (var body : ComponentExtraction.findComponents(mask, columns, rows, OmrMeasurePostProcessor.NOTEHEAD)) {
            if (body.area() < gap * gap * .16f || body.area() > gap * gap * .37f
                    || body.minX() == 0 || body.maxX() == columns - 1 || body.maxY() == rows - 1
                    || body.maxX() - body.minX() + 1 < gap * .40f
                    || body.maxY() - body.minY() + 1 < gap * .48f
                    || seed.centerX() < body.minX() + left || seed.centerX() > body.maxX() + left
                    || seed.centerY() < body.minY() + top || seed.centerY() > body.maxY() + top) continue;
            if (result != null) return null;
            result = new Component(body.area(), body.minX() + left, body.maxX() + left, body.minY() + top,
                    body.maxY() + top, body.centerX() + left, body.centerY() + top);
        }
        return result;
    }

    private static boolean splitTripleGraceCap(byte[] prepared, byte[] raw, int width, int height,
            Component first, Component second, float gap) {
        int left = first.maxX(), right = second.maxX() - 1;
        int from = Math.round(first.centerY() - gap * 3.15f);
        int to = Math.round(first.centerY() - gap * 2.75f);
        int flank = Math.round(gap * .24f), radius = Math.round(gap * .13f);
        if (left - flank - 2 < 0 || right + flank + 2 >= width || from - gap < 0
                || first.maxY() >= height || second.maxY() >= height) return false;
        for (int base = from; base <= to; base++) {
            for (int slopeStep = -9; slopeStep <= -2; slopeStep++) {
                float slope = slopeStep * .05f;
                int witnessed = 0;
                for (int sample = 0; sample < 8; sample++) {
                    int x = Math.round(left + (right - left) * (.15f + sample * .095f));
                    float y = base + (x - left) * slope;
                    if (GraceNoteOwnership.tripleGraceRailColumn(prepared, width, height, x, y, gap, radius)
                            && GraceNoteOwnership.tripleGraceRailColumn(raw, width, height, x, y, gap, radius)) witnessed++;
                }
                if (witnessed < 6) continue;
                int leftBottom = Math.round(base + gap * .99f);
                int rightBottom = Math.round(base + (right - left) * slope + gap * .99f);
                if (splitTripleGraceShaft(prepared, raw, width, left, leftBottom, first.minY(), flank, gap)
                        && splitTripleGraceShaft(prepared, raw, width, right, rightBottom, second.minY(),
                                flank, gap)) return true;
            }
        }
        return false;
    }

    private static boolean splitTripleGraceShaft(byte[] prepared, byte[] raw, int width,
            int edge, int first, int last, int flank, float gap) {
        int length = last - first + 1;
        if (length < gap * .97f || length > gap * 2.2f) return false;
        for (int x = edge - 2; x <= edge + 2; x++) {
            int support = 0, missing = 0, longest = 0;
            for (int y = first; y <= last; y++) {
                int at = y * width + x;
                int rawContrast = Math.min(raw[at - flank] & 255, raw[at + flank] & 255)
                        - (raw[at] & 255);
                int preparedContrast = Math.min(prepared[at - flank] & 255, prepared[at + flank] & 255)
                        - (prepared[at] & 255);
                if (rawContrast >= 5 && preparedContrast >= 10) {
                    support++;
                    missing = 0;
                } else longest = Math.max(longest, ++missing);
            }
            if (support >= length * .72f && longest <= gap * .43f) return true;
        }
        return false;
    }

    static boolean splitTripleGraceDot(byte[] labels, byte[] prepared, byte[] raw,
            int width, int height, Component head, float gap, List<Component> dots) {
        for (var dot : dots) {
            if (dot.minX() > head.maxX() && dot.centerX() - head.centerX() <= gap * 1.15f
                    && Math.abs(dot.centerY() - head.centerY()) <= gap * .42f
                    && LedgerSpaceOwnership.rawRoundArticulationDot(labels, raw, width, height, dot, gap)
                    && LedgerSpaceOwnership.rawRoundArticulationDot(labels, prepared, width, height, dot, gap)) return true;
        }
        return false;
    }

    /** A tiny semantic lobe can seed an independently printed compact grace body. */
    private static Component completeCompactGraceSeed(
            byte[] source, byte[] gray, int width, int height, Component seed, float gap) {
        if (seed.maxX() - seed.minX() + 1 > gap * .7f || seed.maxY() - seed.minY() + 1 > gap * .64f
                || seed.area() < gap * .062f) return null;
        int left = Math.max(0, seed.minX() - Math.round(gap * .33f));
        int right = Math.min(width - 1, seed.maxX() + Math.round(gap * .55f));
        int top = Math.max(0, seed.minY() - Math.round(gap * .32f));
        int bottom = Math.min(height - 1, seed.maxY() + Math.round(gap * .30f));
        int cropWidth = right - left + 1, cropHeight = bottom - top + 1;
        var body = new byte[cropWidth * cropHeight];
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++) {
                int index = y * width + x;
                if ((source[index] & 255) <= 105 && (gray[index] & 255) <= 105)
                    body[(y - top) * cropWidth + x - left] = OmrMeasurePostProcessor.NOTEHEAD;
            }
        Component claimed = null;
        for (var piece : ComponentExtraction.findComponents(body, cropWidth, cropHeight, OmrMeasurePostProcessor.NOTEHEAD)) {
            int x0 = piece.minX() + left, x1 = piece.maxX() + left;
            int y0 = piece.minY() + top, y1 = piece.maxY() + top;
            if (seed.centerX() < x0 || seed.centerX() > x1 || seed.centerY() < y0 || seed.centerY() > y1
                    || y0 == top || x0 == left || x1 == right || piece.area() < gap * gap * .17f) continue;
            var complete = new Component(piece.area(), x0, x1, y0, y1,
                    piece.centerX() + left, piece.centerY() + top);
            if (!smallGracePairMember(complete, gap)) continue;
            if (claimed != null) return null;
            claimed = complete;
        }
        return claimed;
    }

    static boolean onCompactGraceRail(Component head, List<CompactGraceRail> rails) {
        for (var rail : rails)
            if (head.centerX() > rail.left() && head.centerX() < rail.right()
                    && Math.abs(head.centerY() - rail.y()) <= rail.gap() * .4f
                    && head.maxY() - head.minY() + 1 <= rail.gap() * 1.2f) return true;
        return false;
    }

    private static int[] compactDownstem(
            byte[] ink, int width, int height, Component head, float gap) {
        int[] shaft = attachedRawStem(ink, width, height, head, gap * .65f,
                Math.max(1, Math.round(gap * .16f)), 205);
        return shaft != null && shaft[2] == 1 ? shaft : null;
    }

    private static boolean smallGracePairMember(Component note, float gap) {
        return note.maxX() - note.minX() + 1 >= gap * .65f
                && note.maxX() - note.minX() + 1 <= gap * 1.15f
                && note.maxY() - note.minY() + 1 >= gap * .50f
                && note.maxY() - note.minY() + 1 <= gap * .85f;
    }

    private static int compactGraceRail(
            byte[] ink, int width, int height, int[] a, int[] b, float gap) {
        int first = a[0] + 3, last = b[0] - 3;
        int flank = Math.max(4, Math.round(gap * .45f));
        if (first > last || a[0] - flank < 0 || b[0] + flank >= width) return -1;
        int tip = Math.min(a[1], b[1]);
        for (int y = Math.max(0, Math.round(tip - gap * .58f)); y <= Math.min(height - 1, tip); y++) {
            int rail = 0, paper = 0, maxInk = 0;
            for (int x = first; x <= last; x++) {
                int value = ink[y * width + x] & 255;
                rail += value;
                maxInk = Math.max(maxInk, value);
            }
            for (int i = 4; i <= flank; i++)
                paper += (ink[y * width + a[0] - i] & 255) + (ink[y * width + b[0] + i] & 255);
            if (maxInk <= 120 && rail / (last - first + 1) + 43 <= paper / (2 * (flank - 3)))
                return y;
        }
        return -1;
    }

    /** A small patch just outside the staff needs a head core, shaft, or printed ledger. */
    // A note printed to the right of a shaft can lose its outer half in the
    // semantic mask. Require two normal heads sharing that shaft on the left.
    static Component displacedLedgerOwner(byte[] gray, byte[] raw, int width, int height,
            Component seed, Staff staff, List<Component> heads) {
        float gap = staff.pitchGap;
        if (gap < 10 || gap > 28 || seed.area() < .16f * gap * gap || seed.area() > .52f * gap * gap
                || Math.abs(seed.centerY() - staff.pitchBottom - 1.5f * gap) > .3f * gap) return null;
        Component lower = null, upper = null;
        for (var peer : heads) {
            float dx = seed.centerX() - peer.centerX(), dy = peer.centerY() - seed.centerY();
            if (dx < .65f * gap || dx > 1.35f * gap || peer.maxX() - peer.minX() + 1 < .8f * gap
                    || peer.area() < .45f * gap * gap) continue;
            if (dy > .3f * gap && dy < .8f * gap) lower = peer;
            if (dy < -.6f * gap && dy > -1.25f * gap) upper = peer;
        }
        if (lower == null || upper == null || Math.abs(lower.centerX() - upper.centerX()) > .25f * gap
                || Math.abs(lower.centerY() - upper.centerY() - 1.5f * gap) > .25f * gap) return null;
        return ledgerSecondInk(gray, width, height, upper.centerX(), upper.centerY(), seed.centerX(), seed.centerY(), gap)
                && ledgerSecondInk(raw, width, height, upper.centerX(), upper.centerY(), seed.centerX(), seed.centerY(), gap)
                ? lower : null;
    }

    static boolean ledgerSecondInk(byte[] gray, int width, int height, float x, float y,
            float seedX, float seedY, float gap) {
        int shaft = DottedOpenChordInk.stem(gray, width, height, x, y - 2.5f * gap, y, gap, 1);
        if (shaft < 0 || shaft >= seedX || seedX + gap >= width || seedY + gap >= height || seedY < gap)
            return false;
        int fullRows = 0;
        for (int dy = 0; dy < .55f * gap; dy++) {
            int dark = 0;
            for (int dx = 0; dx < .55f * gap; dx++)
                if ((gray[(Math.round(seedY) + dy) * width + Math.round(seedX) + dx] & 255) < 155) dark++;
            if (dark >= .42f * gap) fullRows++;
        }
        return fullRows >= .38f * gap;
    }

    // A mask or a dark-core threshold can cut a small island out of a
    // thick staff rule. Require both ruled shoulders and a parallel line
    // on the same slope, plus uninterrupted ink through the false island.
    static boolean joinedRuleFleck(byte[] gray, byte[] raw, int w, int h, Component mark,
            float gap, boolean dot) {
        if (gray == raw || !sameRaster(gray, raw) || gray.length != (long) w * h
                || !(gap >= 12 && gap <= 24)) return false;
        int x = Math.round(mark.centerX()), y = Math.round(mark.centerY());
        if (x < gap * 2 || x + gap * 2 >= w || y < gap * 2 || y + gap * 2 >= h) return false;
        // Reject a small semantic seed inside a full-sized printed oval.
        int above = y, below = y;
        while (above > y - gap && (gray[(above - 1) * w + x] & 255) < 105) above--;
        while (below < y + gap && (gray[(below + 1) * w + x] & 255) < 105) below++;
        if (below - above + 1 > .76f * gap) return false;
        int inner = Math.round(.65f * gap), outer = Math.round(1.10f * gap);
        int offset = Math.round((dot ? .1f : .26f) * gap);
        for (int row = y - offset; row <= y + offset; row++) {
            boolean connected = true;
            for (int v = Math.min(row, y); v <= Math.max(row, y); v++)
                if (Math.max(gray[v * w + x] & 255, raw[v * w + x] & 255) > 145) connected = false;
            if (!connected) continue;
            for (int k = -5; k <= 5; k++) {
                float slope = .04f * k;
                if (!ruledShoulder(gray, raw, w, x, row, gap, slope, -1, inner, outer)
                        || !ruledShoulder(gray, raw, w, x, row, gap, slope, 1, inner, outer)) continue;
                boolean solid = true;
                for (int dx = -inner; dx <= inner; dx++) {
                    int pos = Math.round(row + dx * slope) * w + x + dx;
                    if ((gray[pos] & 255) > 145 || (raw[pos] & 255) > 145) {
                        solid = false;
                        break;
                    }
                }
                if (!solid) continue;
                for (int side = -1; side <= 1; side += 2) {
                    int parallel = Math.round(row + side * gap);
                    for (int dir = -1; dir <= 1; dir += 2)
                        if (ruledShoulder(gray, raw, w, x, parallel, gap, slope, dir, inner, outer))
                            return true;
                }
            }
        }
        return false;
    }

    static boolean ruledShoulder(byte[] gray, byte[] raw, int w, int x, int y, float gap,
            float slope, int dir, int inner, int outer) {
        int hit = 0, offset = w * Math.round(.33f * gap);
        for (int dx = inner; dx <= outer; dx++) {
            int pos = Math.round(y + dir * dx * slope) * w + x + dir * dx;
            if ((gray[pos] & 255) < 135 && (raw[pos] & 255) < 140
                    && (gray[pos - offset] & 255) > 165 && (gray[pos + offset] & 255) > 165) hit++;
        }
        return hit >= .8f * (outer - inner + 1);
    }

    private static boolean smallRuleMask(Component head, float gap) {
        return head.area() <= .44f * gap * gap
                && head.maxX() - head.minX() + 1 <= gap * .74f && head.maxY() - head.minY() + 1 <= gap * .76f;
    }

    static boolean unsupportedCompactLowerHead(
            byte[] gray, byte[] source, int width, int height, Component head, Staff staff, List<Component> heads) {
        if (gray == null || source == null) return false;
        float gap = staff.pitchGap, distance = (head.centerY() - staff.pitchBottom) / gap;
        // A small mask below a bowed rule may still be attached to its ink.
        boolean lowerFleck = distance > .3f && distance <= .45f && head.area() <= .16f * gap * gap
                && head.maxX() - head.minX() + 1 <= .5f * gap && head.maxY() - head.minY() + 1 <= .55f * gap;
        if (distance >= -4.3f && (distance <= .3f || lowerFleck) && head.area() <= .48f * gap * gap
                && head.maxX() - head.minX() + 1 <= gap * .76f && head.maxY() - head.minY() + 1 <= gap * .76f
                && attachedRawStem(gray, width, height, head, gap) == null
                && attachedRawStem(source, width, height, head, gap) == null
                && joinedRuleFleck(gray, source, width, height, head, gap, false)) {
            if (smallRuleMask(head, gap)) return true;
            // A slightly larger island needs a second independent fleck on
            // the adjacent rule. Preserve stemmed pairs and full-sized chords.
            for (Component other : heads) {
                if (Math.abs(other.centerX() - head.centerX()) <= .14f * gap
                        && Math.abs(Math.abs(other.centerY() - head.centerY()) - gap) <= .2f * gap
                        && smallRuleMask(other, gap)
                        && attachedRawStem(gray, width, height, other, gap) == null
                        && attachedRawStem(source, width, height, other, gap) == null
                        && joinedRuleFleck(gray, source, width, height, other, gap, false)) return true;
            }
        }
        if (distance < 1.3f || distance > 2.1f
                || head.maxX() - head.minX() + 1 > gap * .85f
                || head.maxY() - head.minY() + 1 > gap * .65f) return false;
        float rule = staff.pitchBottom + gap;
        return !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                && !FilledSparseBeamHead.completeInterior(source, width, height, head.centerX(), head.centerY(), gap)
                && attachedRawStem(gray, width, height, head, gap) == null
                && attachedRawStem(source, width, height, head, gap) == null
                && !shortGraceLedgerRule(gray, width, height, head, gap, rule)
                && !shortGraceLedgerRule(source, width, height, head, gap, rule);
    }

    /** Opening ledgers and the owning shaft may remain visible only as local contrast. */
    static int paleOpeningUpperLedgerStep(byte[] gray, byte[] raw, int width, int height,
            Component head, Staff physical, Staff owner, List<Component> heads, List<MeasureRegion> measures) {
        if (gray == null || raw == null || gray == raw || gray.length != (long) width * height
                || raw.length != gray.length || owner.index != 0) return 0;
        float gap = physical.pitchGap;
        float depth = (physical.top - head.centerY()) / gap;
        if (gap < 12 || gap > 26 || depth < 1.85f || depth > 4.05f) return 0;
        int bar = containingMeasureForStaff(measures, head.centerX() / width, head.centerY() / height, owner, height);
        if (bar < 0) return 0;
        var measure = measures.get(bar);
        if (bar > 0 && measures.get(bar - 1).bottom() >= measure.top()) return 0;
        float inset = head.centerX() - measure.left() * width;
        if (inset < 0 || inset > gap * 3.4f) return 0;

        if (depth >= 3.35f && paleOpeningLedgerQuarter(gray, raw, width, height, head, physical))
            return 15;
        if (depth > 2.4f || inset > gap * 1.15f || !compactOpticalGraceHead(head, gap)) return 0;
        Component principal = null;
        for (var peer : heads) {
            float dx = peer.centerX() - head.centerX();
            if (dx < gap * .75f || dx > gap * 2.8f || head.centerY() - peer.centerY() < gap * 1.05f
                    || head.centerY() - peer.centerY() > gap * 2.1f || peer.area() <= head.area() * 1.65f
                    || containingMeasureForStaff(measures, peer.centerX() / width, peer.centerY() / height,
                            owner, height) != bar) continue;
            if (principal == null || peer.centerX() < principal.centerX()) principal = peer;
        }
        if (principal == null || !paleOpeningLedgerQuarter(gray, raw, width, height, principal, physical)
                || !pairedOpeningLedgerContrast(gray, raw, width, height, head, gap, head.centerY(), true)
                || !pairedOpeningLedgerContrast(gray, raw, width, height, head, gap, head.centerY() + gap, false))
            return 0;
        int from = Math.round(head.centerY() - gap * 1.72f), to = Math.round(head.centerY() - gap * .36f);
        for (int x = Math.round(head.centerX()); x <= Math.round(head.centerX() + gap * .30f); x++)
            if (pairedOpeningLedgerShaft(gray, raw, width, height, x, from, to, gap)
                    && SlashedGraceFlagInk.count(gray, width, height, head.centerX(), head.centerY(), x, gap) == 1
                    && SlashedGraceFlagInk.count(raw, width, height, head.centerX(), head.centerY(), x, gap) == 1)
                return 12;
        return 0;
    }

    /** Three corroborated rules place the head in the space above the third rule. */
    private static boolean paleOpeningLedgerQuarter(
            byte[] gray, byte[] raw, int width, int height, Component head, Staff staff) {
        float gap = staff.pitchGap;
        float depth = (staff.top - head.centerY()) / gap;
        int span = head.maxX() - head.minX() + 1, tall = head.maxY() - head.minY() + 1;
        if (depth < 3.35f || depth > 4.05f || span < gap * .78f || span > gap * 1.22f
                || tall < gap * .72f || tall > gap * 1.22f || head.area() < gap * gap * .52f
                || !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap))
            return false;
        int[] stem = attachedRawStem(gray, width, height, head, gap);
        if (stem == null || stem[2] <= 0 || stem[1] - head.centerY() < gap * 4.25f
                || stem[1] - head.centerY() > gap * 5.75f
                || !pairedOpeningLedgerShaft(gray, raw, width, height, stem[0],
                        Math.round(head.centerY() + gap * .28f), stem[1] - 2, gap)) return false;
        for (int i = 0; i < 3; i++)
            if (!pairedOpeningLedgerContrast(gray, raw, width, height, head, gap,
                    head.centerY() + gap * (i + .5f), i == 0)) return false;
        return true;
    }

    private static boolean pairedOpeningLedgerShaft(byte[] gray, byte[] raw, int width, int height,
            int x, int from, int to, float gap) {
        int flank = Math.max(4, Math.round(gap * .29f));
        if (x - flank - 1 < 0 || x + flank + 1 >= width || from < 0 || to >= height || from >= to)
            return false;
        int count = 0, blank = 0;
        for (int y = from; y <= to; y++) {
            int pixel = y * width + x;
            if (RemoteLedgerEvidence.shaftPaperContrast(gray, pixel, flank) >= 18 && RemoteLedgerEvidence.shaftPaperContrast(raw, pixel, flank) >= 12) {
                count++;
                blank = 0;
            } else if (++blank > gap * .22f) return false;
        }
        return count >= (to - from + 1) * .87f;
    }

    /** A tiny faded rule may be interrupted locally; admit only one two-plane row fit. */
    static boolean pairedOpeningLedgerContrast(byte[] gray, byte[] raw, int width, int height,
            Component head, float gap, float nominal, boolean wings) {
        int center = Math.round(head.centerX()), y0 = Math.round(nominal);
        int reach = Math.max(2, Math.round(gap * .31f));
        int half = Math.max(3, Math.round(gap * .61f));
        int left = wings ? head.minX() - reach : center - half;
        int right = wings ? head.maxX() + reach : center + half;
        int clear = Math.max(3, Math.round(gap * .24f));
        int search = Math.max(2, Math.round(gap * .18f));
        int slopeRise = Math.round(Math.max(center - left, right - center) * .18f);
        if (left < 0 || right >= width || y0 - search - slopeRise - clear < 0
                || y0 + search + slopeRise + clear >= height) return false;
        for (int y = y0 - search; y <= y0 + search; y++)
            for (int tilt = -2; tilt <= 2; tilt++) {
                int l = 0, r = 0;
                for (int x = left; x <= right; x++) {
                    if (x == center || wings && x >= head.minX() && x <= head.maxX()) continue;
                    int row = y + Math.round((x - center) * tilt * .09f);
                    int at = row * width + x, offset = clear * width;
                    if (Math.min(gray[at - offset] & 255, gray[at + offset] & 255) - (gray[at] & 255) < 24
                            || Math.min(raw[at - offset] & 255, raw[at + offset] & 255) - (raw[at] & 255) < 13)
                        continue;
                    if (x < center) l++;
                    else r++;
                }
                if (wings ? l >= gap * .105f && r >= gap * .105f
                        : l >= half * .50f && r >= half * .50f && l + r >= 2 * half * .62f) return true;
            }
        return false;
    }

    /** A wide first ledger can belong to a descending bass run with separate printed stems. */
    static boolean sharedDescendingBassLedger(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff owner, List<Component> heads) {
        if (!sameRaster(gray, raw) || gray == raw || owner.count != 2 || owner.index != 1) return false;
        float roughStep = (owner.pitchBottom - head.centerY()) * 2 / owner.pitchGap;
        if (roughStep < 11.2f || roughStep > 12.9f) return false;
        float[] frame = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, owner, head);
        return descendingBassLedgerInk(gray, raw, width, height, head, heads, frame[0], frame[1]);
    }

    private static boolean descendingBassLedgerInk(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, float bottom, float gap) {
        if (gap < 12 || gap > 24 || Math.abs((bottom - head.centerY()) * 2 / gap - 12) > .45f
                || !printedFilledOval(gray, width, head, gap) || !printedFilledOval(raw, width, head, gap)
                || !RemoteLedgerEvidence.denseRunLedgerWing(gray, raw, width, height, head.centerX(), bottom - 5 * gap, gap))
            return false;
        float occupied = ledgerLineWithSingleWing(gray, width, height, head, head.centerY(), gap);
        float originalOccupied = ledgerLineWithSingleWing(raw, width, height, head, head.centerY(), gap);
        if (!Float.isFinite(occupied) || !Float.isFinite(originalOccupied)
                || Math.abs(occupied - originalOccupied) > .16f * gap
                || Math.abs(occupied - head.centerY()) > .21f * gap) return false;

        Component left = null, right = null;
        for (var peer : heads) {
            float dx = peer.centerX() - head.centerX(), dy = peer.centerY() - head.centerY();
            if (Math.abs(dx) < 1.28f * gap || Math.abs(dx) > 2.14f * gap
                    || dx * dy <= 0 || Math.abs(dy) < .80f * gap || Math.abs(dy) > 1.25f * gap
                    || !printedFilledOval(gray, width, peer, gap)
                    || !printedFilledOval(raw, width, peer, gap)) continue;
            if (dx < 0 && (left == null || peer.centerX() > left.centerX())) left = peer;
            if (dx > 0 && (right == null || peer.centerX() < right.centerX())) right = peer;
        }
        if (left == null || right == null) return false;

        var a = descendingLedgerShafts(gray, raw, width, height, left, gap);
        var b = descendingLedgerShafts(gray, raw, width, height, head, gap);
        var c = descendingLedgerShafts(gray, raw, width, height, right, gap);
        return a != null && b != null && c != null
                && RepeatedTripleRailBass.provesDownstemTripleBridge(
                        gray, width, height, bottom, gap, a[0], b[0], c[0])
                && RepeatedTripleRailBass.provesDownstemTripleBridge(
                        raw, width, height, bottom, gap, a[1], b[1], c[1]);
    }

    private static PairedTremoloInk.Stem[] descendingLedgerShafts(
            byte[] gray, byte[] raw, int width, int height, Component head, float gap) {
        var a = SingleShaftChords.directionalVoiceShaft(gray, width, height, head, gap, 1);
        var b = SingleShaftChords.directionalVoiceShaft(raw, width, height, head, gap, 1);
        int y = Math.round(head.centerY());
        if (SharedVoiceStems.corroboratesVoiceShaft(a, b, gap))
            return new PairedTremoloInk.Stem[] {
                    new PairedTremoloInk.Stem(a[0], y, a[1]), new PairedTremoloInk.Stem(b[0], y, b[1])};

        // At a staff crossing a faint cap can disappear briefly from the prepared trace.
        var prepared = RepeatedTripleRailBass.traceInterruptedShaft(
                gray, width, height, head.centerX(), head.centerY(), gap, -1, 3.1f, 9f);
        var original = RepeatedTripleRailBass.traceInterruptedShaft(
                raw, width, height, head.centerX(), head.centerY(), gap, -1, 3.1f, 9f);
        return prepared != null && original != null && Math.abs(prepared.x() - original.x()) <= .19f * gap
                && Math.abs(prepared.endY() - original.endY()) <= .23f * gap
                && Math.abs(prepared.x() - head.minX()) <= .27f * gap
                && Math.abs(original.x() - head.minX()) <= .27f * gap
                ? new PairedTremoloInk.Stem[] {prepared, original} : null;
    }

    /** An octave chord can place its upper whole oval directly through the fifth ledger. */
    static boolean upperWholeOctaveOnLedger(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff physical,
            Staff owner, List<Staff> staffs, List<Component> heads) {
        float gap = physical.pitchGap;
        float distance = (physical.top - head.centerY()) / gap;
        if (owner.count < 2 || owner.index != 0
                || distance < 4.8f || distance > 5.2f
                || !HollowHeadEvidence.hasOpenCenter(labels, gray, width, height, head, gap)
                || attachedRawStem(gray, width, height, head, gap) != null
                || UpperLedgerChains.innerLedgerCount(gray, width, height, head, physical) < 4) return false;
        for (Component lower : heads) {
            float separation = lower.centerY() - head.centerY();
            if (separation < gap * 3.32f || separation > gap * 3.68f
                    || Math.abs(lower.centerX() - head.centerX()) > gap * .22f
                    || StaffHeadAssignment.staffForHead(labels, gray, width, height, staffs, lower) != owner
                    || !HollowHeadEvidence.hasOpenCenter(labels, gray, width, height, lower, gap)
                    || attachedRawStem(gray, width, height, lower, gap) != null) continue;
            return true;
        }
        return false;
    }

    /** Loose strokes around an upper ledger head must agree with the printed staff phase. */
    /** A curved staff can leave an otherwise supported beam end out of phase
     * with the page-wide staff estimate. Re-read the intervening ledgers at
     * the head and require a single beam back to an independent downstem. */
    static boolean curvedLedgerBeamEnd(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff staff, List<Staff> staffs, List<Component> heads) {
        float gap = staff.pitchGap;
        if (staff.count != 1 || raw == null || raw == gray || !sameRaster(gray, raw)
                || gap < 10 || gap > 28 || staff.top - head.centerY() < gap * 1.8f
                || staff.top - head.centerY() > gap * 4.5f
                || head.area() < .44f * gap * gap || head.area() > 1.6f * gap * gap
                || head.maxX() - head.minX() > gap * 1.55f || head.maxY() - head.minY() > gap * 1.25f
                || !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap)
                || competingPrintedCore(labels, gray, width, height, head, staff, staffs)) return false;
        Component left = null;
        for (var peer : heads) {
            float dx = head.centerX() - peer.centerX();
            if (dx <= 0 || dx > 8 * gap || peer.centerY() < staff.top - 4 * gap
                    || peer.centerY() > staff.bottom + gap) continue;
            if (left == null || peer.centerX() > left.centerX()) left = peer;
        }
        if (left == null || head.centerX() - left.centerX() < 2 * gap
                || left.centerY() < staff.top - gap || left.centerY() > staff.bottom) return false;
        var frame = PrintedDirectionStaff.printedRules(gray, width, height, head.centerX(), staff.pitchBottom, gap);
        if (frame == null || Math.abs(frame[1] - gap) > gap * .1f
                || Math.abs(frame[0] - staff.pitchBottom) > gap * .55f) return false;
        var other = PrintedDirectionStaff.printedRules(raw, width, height, head.centerX(), staff.pitchBottom, gap);
        if (other == null || Math.abs(frame[1] - other[1]) > .05f * gap
                || Math.abs(frame[0] - other[0]) > .12f * gap) return false;
        float level = (frame[0] - head.centerY()) * 2 / frame[1];
        int step = Math.round(level);
        if (step < 12 || step > 17 || Math.abs(level - step) > .33f
                || Math.abs((other[0] - head.centerY()) * 2 / other[1] - step) > .33f) return false;
        for (int i = 1; i <= (step - 8) / 2; i++) {
            float a = frame[0] - (4 + i) * frame[1], b = other[0] - (4 + i) * other[1];
            float y = ledgerLineWithSingleWing(gray, width, height, head, a, frame[1]);
            float z = ledgerLineWithSingleWing(raw, width, height, head, b, other[1]);
            if (!Float.isFinite(y + z) || Math.abs(y - z) > gap * .12f
                    || Math.abs(y - a) > .18f * gap || Math.abs(z - b) > .18f * gap) return false;
        }
        for (byte[] ink : List.of(gray, raw)) {
            if (!FilledSparseBeamHead.completeInterior(ink, width, height, left.centerX(), left.centerY(), gap))
                return false;
            int[] a = attachedRawStem(ink, width, height, left, gap, 2, 170);
            int[] b = attachedRawStem(ink, width, height, head, gap, 2, 170);
            if (a == null || b == null || a[2] != 1 || b[2] != 1 || b[1] < frame[0] - 2 * gap
                    || Math.abs(b[0] - head.minX()) > gap * .22f || Math.abs(a[0] - left.minX()) > gap * .22f
                    || !WrappedEighthTriplets.matchesBeamRails(ink, width, height,
                            SharedVoiceStems.openingDownShaft(left, a), SharedVoiceStems.openingDownShaft(head, b), gap, 1)) return false;
        }
        return true;
    }

    static boolean upperLedgerSourcePhase(
            byte[] raw, int width, int height, Component head, Staff staff, Staff owner, byte[] prepared) {
        if (raw == null) return true;
        float gap = staff.pitchGap, distance = (staff.top - head.centerY()) / gap;
        if (distance < 1.8f) return true;
        int inner = Math.max(1, (int) Math.floor(distance - .65f));
        for (int line = 1; line <= inner; line++) {
            float row = staff.top - line * gap;
            if (Float.isFinite(ledgerLineWithSingleWing(raw, width, height, head, row, gap))
                    || Float.isFinite(LedgerLineEvidence.printedLedgerLine(raw, width, height, head, row, gap, true, 196))
                    || shortGraceLedgerRule(raw, width, height, head, gap, row)
                    || BilateralLedgerContrast.proved(
                            raw, width, height, head.minX(), head.maxX(), row, gap))
                return true;
        }
        if (owner.index == 0 && owner.count == 2 && distance <= 2.65f
                && LedgerShaftOwnership.fusedLedgerHalf(prepared, raw, width, height, head, staff)) return true;
        return false;
    }

    static boolean hasInnerLedgerInk(
            byte[] gray, int width, int height, Component head, Staff staff, boolean roundedGrace) {
        if (UpperLedgerChains.completeLowerLedgerChain(gray, width, height, head, staff)) return true;
        // Beyond two staff spaces, real notation needs another ledger toward
        // the staff. One instruction arrow or underline is insufficient.
        float gap = staff.pitchGap;
        boolean shadedLedger =
                ShadedLedgerRule.shaded(
                        gray, width, height, head.minX(), head.minY(), head.maxX(), head.maxY(), gap);
        int[] limits = UpperLedgerEvidence.ledgerInkLimits(gray, width, height, head, staff.pitchGap);
        // Match the ledger's contrast when proving a pale shaft crossing its rules.
        int[] shaft = attachedRawStem(gray, width, height, head, gap,
                Math.max(1, Math.round(gap * .16f)), Math.min(limits[1], limits[0] + 10));
        boolean stemless = shaft == null;
        boolean reduced = roundedGrace || reducedLedgerHead(gray, width, height, head, gap);
        float minimum = ledgerRunMinimum(head, gap, reduced);
        float direction = head.centerY() < staff.top ? 1 : -1;
        float distance =
                head.centerY() < staff.top ? staff.top - head.centerY() : head.centerY() - staff.bottom;
        // A remote head needs more than a pair of nearby horizontal strokes.
        // A stemless oval at the third ledger needs both inner ledgers;
        // a nearby lettering stroke cannot supply that stack. Keep the
        // wider legacy tolerance when a shaft independently owns the head.
        int required =
                distance > gap * (stemless && !roundedGrace && !reduced ? 2.8f : 3.5f) ? 2 : 1;
        // Distant ledger notes need the intervening chain, not only strokes beside the oval.
        if (distance > gap * 4.5f)
            required = Math.max(required, (int) Math.floor(distance / gap) - 1);
        int left = Math.max(0, Math.round(head.centerX() - gap * 1.2f));
        int right = Math.min(width - 1, Math.round(head.centerX() + gap * 1.2f));
        float totalStrongSupport = 0;
        for (int inner = 1; inner <= required; inner++) {
            float center = head.centerY() + direction * gap * inner;
            float bestSupport = 0;
            for (int y = Math.max(1, Math.round(center - gap * .55f));
                    y <= Math.min(height - 2, Math.round(center + gap * .55f));
                    y++) {
                int run = 0, strongInRun = 0;
                for (int x = left; x <= right; x++) {
                    boolean strong =
                            (gray[y * width + x] & 255) < limits[0]
                                    || (gray[(y - 1) * width + x] & 255) < limits[0]
                                    || (gray[(y + 1) * width + x] & 255) < limits[0];
                    boolean dark =
                            strong
                                    || (gray[y * width + x] & 255) < limits[1]
                                    || (gray[(y - 1) * width + x] & 255) < limits[1]
                                    || (gray[(y + 1) * width + x] & 255) < limits[1];
                    // Relaxed contrast also admits broad illustration strokes on light paper.
                    // Require a thin printed rule, retaining a bounded shaft crossing.
                    if (shadedLedger || limits[0] > 160 || distance > gap * 4.5f) {
                        boolean thin = ShadedLedgerRule.thin(gray, width, height, x, y, gap);
                        // A real shaft or flag can cross its own inner ledger.
                        // Bridge only a narrow crossing at the head or its stem edge,
                        // with a thin horizontal rule visible on both sides.
                        if (!thin
                                && !stemless
                                && x >= head.minX() - gap * .18f
                                && x <= head.maxX() + gap * .18f)
                            thin =
                                    narrowShadedLedgerCrossing(
                                            gray, width, height, x, y, gap, limits[0]);
                        strong &= thin;
                        dark &= thin;
                    }
                    run = dark ? run + 1 : 0;
                    strongInRun = dark ? strongInRun + (strong ? 1 : 0) : 0;
                    // Faded portions may complete a printed rule, but pale underlines alone
                    // cannot supply the additional ledger required for a remote note.
                    if (run >= minimum && (!reduced || (x - run + 1 < head.minX() && x > head.maxX())))
                        bestSupport = Math.max(bestSupport, Math.min(1, strongInRun / minimum));
                }
            }
            // A faded middle rule can be supported by the next complete rule,
            // but every required rule must retain a continuous visible span
            // and its own dark core. One strong underline cannot replace it.
            if (bestSupport < (inner < required && !reduced ? .4f : .6f)) {
                // A darker oval must not set the ink threshold for a separately faded
                // inner rule. Require both thin flanks and a connected rule at its phase;
                // broad vertical lettering still cannot supply the crossing.
                if (required != 1
                        || reduced
                        || distance < gap * 1.6f
                        || distance > gap * 2.6f
                        || !BilateralLedgerContrast.proved(
                                gray, width, height, head.minX(), head.maxX(), center, gap)
                                && !(shaft != null
                                        && shaft[2] == 1
                                        && head.centerY() < staff.top
                                        && distance >= gap * 1.75f
                                        && distance <= gap * 2.2f
                                        && printedFilledOval(gray, width, head, gap)
                                        && BilateralLedgerContrast.proved(gray, width, height,
                                                head.minX(), head.maxX(), center, gap, shaft[0])))
                    return false;
                bestSupport = .6f;
            }
            totalStrongSupport += bestSupport;
        }
        return totalStrongSupport >= required * .6f;
    }

    /**
     * Rejected slur islands must not continue masking a real tie's curve. Keep the caller's
     * segmentation and every retained head unchanged.
     */
    static byte[] tieLabelsWithoutSlurHeads(
            byte[] labels, int width, List<Component> rejected, List<Component> retained) {
        if (rejected.isEmpty()) return labels;
        byte[] result = labels.clone();
        for (Component head : rejected)
            for (int y = head.minY(); y <= head.maxY(); y++)
                for (int x = head.minX(); x <= head.maxX(); x++) {
                    if (result[y * width + x] != OmrMeasurePostProcessor.NOTEHEAD) continue;
                    boolean protectedHead = false;
                    for (Component other : retained)
                        if (x >= other.minX()
                                && x <= other.maxX()
                                && y >= other.minY()
                                && y <= other.maxY()) {
                            protectedHead = true;
                            break;
                        }
                    if (!protectedHead) result[y * width + x] = OmrMeasurePostProcessor.SYMBOL;
                }
        return result;
    }

    /**
     * A thin slur fragment joined to a staff line can form a false semantic oval. Require a stem
     * for this unusually flat shape; normal whole notes are taller.
     */

    /**
     * A short tie clipped by a staff rule can look like a complete small oval. Require two larger
     * stemmed endpoints and a continuous arc through it.
     */
    static List<Component> shortTieBowlHeads(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<Component> heads,
            List<Staff> staffs) {
        List<Component> result = new ArrayList<>();
        if (gray == null) return result;
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (head.maxX() - head.minX() + 1 > gap * 1.4f
                    || head.maxY() - head.minY() + 1 > gap * .7f
                    || head.area() > gap * gap * .6f
                    || attachedRawStem(gray, width, height, head, gap * .65f) != null) continue;
            Component left = null, right = null;
            for (Component other : heads) {
                float dx = other.centerX() - head.centerX(),
                        dy = Math.abs(other.centerY() - head.centerY());
                if (other == head
                        || Math.abs(dx) < gap * .9f
                        || Math.abs(dx) > gap * 3.3f
                        || dy < gap * .4f
                        || dy > gap * 1.4f
                        || other.area() < head.area() * 1.8f
                        || other.maxX() - other.minX() + 1 < gap * 1.1f
                        || attachedRawStem(gray, width, height, other, gap * .65f) == null)
                    continue;
                if (dx < 0 && (left == null || other.centerX() > left.centerX())) left = other;
                if (dx > 0 && (right == null || other.centerX() < right.centerX())) right = other;
            }
            if (left == null
                    || right == null
                    || Math.abs(left.centerY() - right.centerY()) > gap * .2f
                    || head.minX() <= left.maxX()
                    || head.maxX() >= right.minX()) continue;
            int a = left.maxX() + 1, b = right.minX() - 1;
            if (b - a <= 2 || b - a + 1 > gap * 4.5f || right.centerX() - left.centerX() < gap * 1.8f)
                continue;
            List<Component> retained = new ArrayList<>(heads);
            retained.remove(head);
            byte[] arcLabels = tieLabelsWithoutSlurHeads(labels, width, List.of(head), retained);
            float center = (left.centerY() + right.centerY()) * .5f;
            boolean proved =
                    TieArcEvidence.hasContinuousTieArc(arcLabels, gray, width, height, a, b, center, gap, head);
            // A compact tie returns under the heads. Its full dark curve must
            // pass through the small island, with both stemmed endpoints retained.
            // Reduced grace heads can leave a wider gap while owning the same shoulders.
            if (!proved && b - a + 1 < gap * 2.1f) {
                int overlap = Math.round(gap * .6f), step = Math.max(1, Math.round(gap * .1f));
                int arcLeft = Math.max(Math.round(left.centerX()), a - overlap);
                int arcRight = Math.min(Math.round(right.centerX()), b + overlap);
                int count = (int) Math.ceil(gap * .75f / step);
                for (int first = 0; first <= count && !proved; first++)
                    for (int last = 0; last <= count && !proved; last++) {
                        int from = arcLeft + first * step, to = arcRight - last * step;
                        if (to - from >= gap)
                            proved =
                                    TieArcEvidence.hasContinuousTieArc(
                                            arcLabels, gray, width, height, from, to, center, gap,
                                            head);
                    }
            }
            if (proved) result.add(head);
        }
        return result;
    }

    static List<Component> returningSlurTips(
            byte[] gray, byte[] original, int width, int height, List<Component> heads, List<Staff> staffs) {
        List<Component> result = new ArrayList<>();
        if (gray == null || original == null) return result;
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff != null && staff.gap >= 8 && staff.gap <= 32
                    && returningSlurTip(gray, original, width, height, head, staff, heads, staffs)) {
                result.add(head);
            }
        }
        return result;
    }

    /** A lower slur can cross the bottom rule and leave a head-sized label at its returning tip. */
    private static boolean returningSlurTip(
            byte[] gray, byte[] original, int width, int height, Component head, Staff staff,
            List<Component> heads, List<Staff> staffs) {
        float gap = staff.gap;
        int x = Math.round(head.centerX());
        float belowRule = head.centerY() - PrintedStaffDiscovery.staffRuleAt(staff, 4, x, width);
        if (belowRule < gap * .20f || belowRule > gap * .50f
                || head.area() > gap * gap * .42f
                || head.maxX() - head.minX() + 1 > gap || head.maxY() - head.minY() + 1 > gap * .72f
                || attachedRawStem(gray, width, height, head, gap * .65f) != null) return false;
        Component left = null, right = null;
        for (Component neighbor : heads) {
            float dy = head.centerY() - neighbor.centerY();
            float dx = neighbor.centerX() - head.centerX();
            if (dy < gap * 1.1f || dy > gap * 2.75f || Math.abs(dx) > gap * 3.65f
                    || neighbor.area() < gap * gap * .70f
                    || nearestHeadStaff(staffs, neighbor.centerY()) != staff) continue;
            if (dx <= -gap * 2.15f && (left == null || neighbor.centerX() > left.centerX())) left = neighbor;
            if (dx >= gap * .48f && dx <= gap * 1.12f
                    && (right == null || neighbor.centerX() < right.centerX())) right = neighbor;
        }
        if (left == null || right == null
                || attachedRawStem(gray, width, height, left, gap * .65f) == null
                || attachedRawStem(gray, width, height, right, gap * .65f) == null) return false;
        int start = Math.round(left.centerX()), end = Math.round(right.centerX());
        return thinReturningBowl(gray, width, height, head, staff, start, end)
                && thinReturningBowl(original, width, height, head, staff, start, end);
    }

    private static boolean thinReturningBowl(
            byte[] gray, int width, int height, Component head, Staff staff, int start, int end) {
        float gap = staff.gap;
        var bow = DetachedPrintedBow.returningBelowRule(gray, width, height, start, end, gap,
                (line, x) -> PrintedStaffDiscovery.staffRuleAt(staff, line, x, width));
        return bow != null && bow.first() < head.minX() - gap && bow.last() >= head.maxX() - 1
                && bow.peakX() < head.centerX() - gap * .42f;
    }

    /** An independently stemmed note at each end owns a returning lower slur. */
    static List<Component> stemmedSlurHeads(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        List<Component> result = new ArrayList<>();
        if (gray == null) return result;
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (head.area() > gap * gap * .85f
                    || head.maxX() - head.minX() + 1 > gap * 1.4f
                    || head.maxY() - head.minY() + 1 > gap
                    || attachedRawStem(gray, width, height, head, gap * .65f) != null) continue;
            boolean left = false, right = false;
            for (Component other : heads) {
                if (other == head
                        || other.area() < gap * gap * .9f
                        || other.maxX() - other.minX() + 1 < gap) continue;
                float dx = other.centerX() - head.centerX(), dy = head.centerY() - other.centerY();
                if (Math.abs(dx) < gap * .5f
                        || Math.abs(dx) > gap * 3
                        || dy < gap * .35f
                        || dy > gap * 2.2f
                        || nearestHeadStaff(staffs, other.centerY()) != staff
                        || attachedRawStem(gray, width, height, other, gap * .65f) == null)
                    continue;
                if (dx < 0) left = true;
                else right = true;
                if (left && right) break;
            }
            if (!left || !right) continue;
            int threshold = CurvedStrokeExclusions.slurInkThreshold(gray, width, height, head, gap);
            for (float fraction : new float[] {1f, .85f, .7f, .55f}) {
                if (CurvedStrokeExclusions.rawSlurBowl(
                        gray, width, height, head, gap, Math.round(threshold * fraction), true)) {
                    result.add(head);
                    break;
                }
            }
        }
        return result;
    }

    /** A small detached hook below a regular stemmed attack has no notehead of its own. */
    static List<Component> openingSlurHookHeads(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        var rejected = new ArrayList<Component>();
        if (gray == null) return rejected;
        for (var head : heads) {
            var staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (head.centerY() < staff.bottom + gap * .65f
                    || head.maxX() - head.minX() + 1 > gap * .65f
                    || head.maxY() - head.minY() + 1 > gap * .65f
                    || head.area() > gap * gap * .23f) continue;
            for (var owner : heads) {
                float dx = owner.centerX() - head.centerX(), dy = head.centerY() - owner.centerY();
                if (dx < gap * .35f || dx > gap * 1.25f
                        || dy < gap * 2.2f || dy > gap * 3.5f
                        || owner.area() < gap * gap * .8f
                        || nearestHeadStaff(staffs, owner.centerY()) != staff) continue;
                if (attachedRawStem(gray, width, height, owner, gap * .65f) == null
                        || attachedRawStem(gray, width, height, head, gap * .65f) != null) continue;
                int tone = Math.min(120, Math.round(CurvedStrokeExclusions.slurInkThreshold(gray, width, height, head, gap) * .82f));
                if (thinOpeningHook(gray, width, height, head, gap, tone)) {
                    rejected.add(head);
                    break;
                }
            }
        }
        return rejected;
    }

    private static boolean thinOpeningHook(
            byte[] gray, int width, int height, Component head, float gap, int tone) {
        int left = Math.max(0, Math.round(head.centerX() - gap * 2.2f));
        int right = Math.min(width - 1, Math.round(head.centerX() + gap * 1.5f));
        int top = Math.max(0, Math.round(head.centerY() - gap * 1.4f));
        int bottom = Math.min(height - 1, Math.round(head.centerY() + gap));
        int w = right - left + 1, h = bottom - top + 1;
        byte[] ink = new byte[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                if ((gray[(top + y) * width + left + x] & 255) <= tone) ink[y * w + x] = 1;
        for (var c : ComponentExtraction.findComponents(ink, w, h, (byte) 1)) {
            int span = c.maxX() - c.minX() + 1;
            if (span < gap * 1.6f || span > gap * 2.3f
                    || c.maxY() - c.minY() + 1 < gap * .65f || c.maxY() - c.minY() + 1 > gap * 1.35f
                    || c.minX() == 0 || c.maxX() == w - 1 || c.minY() == 0 || c.maxY() == h - 1
                    || head.centerX() - left < c.minX() + span * .45f
                    || head.centerX() - left >= c.maxX() || head.centerY() - top < c.maxY() - gap * .55f)
                continue;
            var sums = new int[3];
            var counts = new int[3];
            int overlap = 0;
            boolean thin = true;
            for (int x = c.minX(); x <= c.maxX(); x++) {
                int lo = h, hi = -1, count = 0;
                int band = (x - c.minX()) * 3 / span;
                for (int y = c.minY(); y <= c.maxY(); y++) {
                    if (ink[y * w + x] == 0) continue;
                    lo = Math.min(lo, y);
                    hi = y;
                    count++;
                    sums[band] += y;
                    if (x + left >= head.minX() && x + left <= head.maxX()
                            && y + top >= head.minY() && y + top <= head.maxY()) overlap++;
                }
                if (count == 0 || count > gap * .48f || hi - lo + 1 != count) {
                    thin = false;
                    break;
                }
                counts[band] += count;
            }
            if (!thin || overlap < head.area() * .5f) continue;
            float a = (float) sums[0] / counts[0], b = (float) sums[1] / counts[1],
                    cEnd = (float) sums[2] / counts[2];
            if (Math.abs(a - b) <= gap * .16f && b - cEnd >= gap * .28f) return true;
        }
        return false;
    }

    private static boolean ownedGraceHookAcrossContrasts(
            byte[] gray, int width, int height, Component head, float gap, int threshold) {
        for (float fraction : new float[] {1f, .85f, .7f, .55f, .4f, .25f})
            if (GraceConnectorInk.isHook(
                    gray,
                    width,
                    height,
                    head.minX(),
                    head.minY(),
                    head.maxX(),
                    head.maxY(),
                    head.centerX(),
                    head.centerY(),
                    head.area(),
                    gap,
                    Math.round(threshold * fraction))) return true;
        return false;
    }

    /**
     * The small curved connector below a grace and its principal note has no independent stem. Its
     * unequal endpoints are not the geometry of a tie.
     */
    static List<Component> graceSlurHeads(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        List<Component> result = new ArrayList<>();
        if (gray == null) return result;
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float g = staff.gap;
            boolean compact = head.area() <= g * g * .65f && head.maxY() - head.minY() + 1 <= g * .85f;
            if (head.area() > g * g * .8f
                    || head.maxX() - head.minX() + 1 > g * 1.15f
                    || head.maxY() - head.minY() + 1 > g * .95f) continue;
            int threshold = CurvedStrokeExclusions.slurInkThreshold(gray, width, height, head, g);
            if (attachedRawStem(
                            gray,
                            width,
                            height,
                            head,
                            g * .65f,
                            Math.max(1, Math.round(g * .1f)),
                            threshold)
                    != null) continue;
            boolean grace = false, principal = false;
            Component small = null, main = null;
            for (Component other : heads) {
                float dx = other.centerX() - head.centerX(), dy = head.centerY() - other.centerY();
                if (other == head
                        || nearestHeadStaff(staffs, other.centerY()) != staff
                        || dy < g * .25f
                        || dy > g * 1.8f) continue;
                if (dx < -g * .35f
                        && dx > -g * 1.6f
                        && other.area() >= g * g * .35f
                        && other.maxX() - other.minX() + 1 <= g * 1.1f) {
                    int[] stem = attachedRawStem(gray, width, height, other, g * .65f);
                    if (stem != null) {
                        grace = true;
                        if (stem[2] == -1) small = other;
                    }
                }
                if (dx > g * .5f
                        && dx < g * 2.8f
                        && other.area() >= Math.max(head.area() * 1.8f, g * g * .8f)
                        && other.maxX() - other.minX() + 1 >= g) {
                    int[] stem = attachedRawStem(gray, width, height, other, g * .65f);
                    if (stem != null) {
                        principal = true;
                        if (stem[2] == -1) main = other;
                    }
                }
            }
            if (small != null && main != null && main.centerY() < small.centerY() - g * .2f
                    && GraceConnectorInk.bowedBelowRule(
                            gray, width, height, head.centerX(), head.centerY(), small.centerX(),
                            main.centerX(), g, Math.min(135, threshold))) {
                result.add(head);
                continue;
            }
            if (compact && grace
                    && principal
                    && (CurvedStrokeExclusions.rawSlurBowl(gray, width, height, head, g, threshold, true)
                            || CurvedStrokeExclusions.rawSlurBowl(
                                    gray,
                                    width,
                                    height,
                                    head,
                                    g,
                                    Math.min(100, Math.round(threshold * .7f)),
                                    true)
                            || GraceConnectorInk.isHook(
                                    gray,
                                    width,
                                    height,
                                    head.minX(),
                                    head.minY(),
                                    head.maxX(),
                                    head.maxY(),
                                    head.centerX(),
                                    head.centerY(),
                                    head.area(),
                                    g,
                                    Math.min(100, Math.round(threshold * .7f)))
                            || GraceConnectorInk.isHook(
                                    gray,
                                    width,
                                    height,
                                    head.minX(),
                                    head.minY(),
                                    head.maxX(),
                                    head.maxY(),
                                    head.centerX(),
                                    head.centerY(),
                                    head.area(),
                                    g,
                                    Math.min(90, Math.round(threshold * .62f)))
                            || GraceConnectorInk.isHook(
                                    gray,
                                    width,
                                    height,
                                    head.minX(),
                                    head.minY(),
                                    head.maxX(),
                                    head.maxY(),
                                    head.centerX(),
                                    head.centerY(),
                                    head.area(),
                                    g,
                                    Math.min(65, Math.round(threshold * .45f)))
                            || ownedGraceHookAcrossContrasts(
                                    gray, width, height, head, g, threshold))) result.add(head);
        }
        return result;
    }

    /** A finite secondary lane belongs to two independently recognized stem owners. */
    static List<Component> mergedPartialBeamMaskHeads(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        List<Component> rejected = new ArrayList<>();
        if (gray == null) return rejected;
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.pitchTrack == null ? staff.gap : staff.pitchTrack.at(head.centerX())[1];
            if (head.maxX() - head.minX() + 1 > gap * 1.5f
                    || head.maxY() - head.minY() + 1 > gap * 1.8f
                    || head.area() > gap * gap * 1.8f) continue;
            boolean compactPocket =
                    head.maxY() - head.minY() + 1 <= gap * 1.05f
                            && head.area() <= gap * gap * 1.2f
                            && HollowHeadEvidence.hasOpenCenter(null, gray, width, height, head, gap)
                            && !HollowChordRecovery.enclosedHollowInk(gray, width, head, true)
                            && !HollowChordRecovery.independentHollowContours(gray, width, height, head, gap)
                            && attachedRawStem(gray, width, height, head, gap) == null;
            if (head.maxY() - head.minY() + 1 <= gap * 1.05f
                    && head.area() <= gap * gap * 1.2f
                    && !compactPocket) continue;
            List<int[]> owners = new ArrayList<>();
            for (Component main : heads) {
                float verticalClearance = Math.max(head.minY() - main.maxY(), main.minY() - head.maxY());
                if (main == head
                        || main.area() < gap * gap * .9f
                        || Math.abs(main.centerX() - head.centerX()) > gap * 6
                        || verticalClearance < gap * .45f
                        || Math.abs(main.centerY() - head.centerY()) > gap * 7
                        || nearestHeadStaff(staffs, main.centerY()) != staff) continue;
                int[] stem = attachedRawStem(gray, width, height, main, gap);
                if (stem != null
                        && (head.centerY() - main.centerY()) * stem[2] > 0
                        && Math.abs(stem[1] - head.centerY()) <= gap * 1.8f) owners.add(stem);
            }
            boolean found = false;
            for (int i = 0; i < owners.size() && !found; i++)
                for (int j = i + 1; j < owners.size() && !found; j++)
                    found =
                            PartialBeamHeadContour.provedMergedOrCompactPocket(
                                    compactPocket,
                                    gray,
                                    width,
                                    height,
                                    owners.get(i),
                                    owners.get(j),
                                    head.centerX(),
                                    head.centerY(),
                                    head.minX(),
                                    head.minY(),
                                    head.maxX(),
                                    head.maxY(),
                                    head.area(),
                                    gap);
            if (found) rejected.add(head);
        }
        return rejected;
    }
}
