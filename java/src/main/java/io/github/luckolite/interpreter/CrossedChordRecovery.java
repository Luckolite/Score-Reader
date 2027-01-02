// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.BassDyadRecovery.bassShaftContrast;
import static io.github.luckolite.interpreter.BassLedgerEvidence.clearQuarterTip;
import static io.github.luckolite.interpreter.CurvedFlagEvidence.hasCurvedFlag;
import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.LedgerLineEvidence.printedLedgerLine;
import static io.github.luckolite.interpreter.RasterEvidence.grayInk;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.RemoteLedgerEvidence.ledgerLineWithSingleWing;
import static io.github.luckolite.interpreter.StaffHeadAssignment.staffForHead;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class CrossedChordRecovery {
    private CrossedChordRecovery() {}

    static Component compactBassGraceCompanion(byte[] gray, byte[] raw, int width,
            int height, Component head, Staff physical, Staff owner, List<Component> heads) {
        float gap = physical.pitchGap, bottom = physical.pitchBottom;
        if (owner.count < 2 || owner.index != owner.count - 1 || !LedgerHeadRecovery.compactOpticalGraceHead(head, gap)
                || head.area() < .13f * gap * gap || Math.abs((head.centerY() - bottom) / gap - 2.5f) > .30f)
            return null;
        Component upper = null, principal = null;
        for (Component peer : heads) {
            float dx = peer.centerX() - head.centerX(), dy = head.centerY() - peer.centerY();
            if (Math.abs(dx) <= .20f * gap && Math.abs(dy / gap - 3.5f) <= .23f
                    && LedgerHeadRecovery.compactOpticalGraceHead(peer, gap) && peer.area() >= .13f * gap * gap) {
                if (upper != null) return null;
                upper = peer;
            }
            if (dx >= 1.1f * gap && dx <= 2.4f * gap && Math.abs(dy) <= .22f * gap
                    && peer.area() > 2f * head.area()) {
                if (principal != null) return null;
                principal = peer;
            }
        }
        if (upper == null || principal == null || !ShadedLedgerRule.compactLowerSpace(gray, raw,
                width, height, head.centerX(), head.centerY(), bottom, gap)
                || paleDownstemBassChordSpace(gray, raw, width, height, principal, physical, owner, heads) == 0)
            return null;
        for (int x = upper.maxX() - Math.round(.12f * gap); x <= upper.maxX() + 1; x++) {
            if (SlashedGraceFlagInk.count(gray, width, height, upper.centerX(), upper.centerY(), x, gap) == 1
                    && SlashedGraceFlagInk.count(raw, width, height, upper.centerX(), upper.centerY(), x, gap) == 1)
                return upper;
        }
        return null;
    }

    static int paleDownstemBassChordSpace(byte[] gray, byte[] raw, int width, int height,
            Component head, Staff frame, Staff owner, List<Component> heads) {
        float gap = frame.pitchGap, bottom = frame.pitchBottom;
        if (owner.count < 2 || owner.index != owner.count - 1 || !sameRaster(gray, raw)
                || gap < 12 || gap > 26 || Math.abs((head.centerY() - bottom) / gap - 2.5f) > .32f
                || head.area() < .63f * gap * gap || !printedFilledOval(gray, width, head, gap)
                || !printedFilledOval(raw, width, head, gap)) return 0;
        Component closest = null;
        int members = 0;
        for (var peer : heads) {
            if (peer.centerY() < bottom - 3.9f * gap || peer.centerY() > bottom - .55f * gap
                    || Math.abs(peer.centerX() - head.centerX()) > .16f * gap
                    || Math.abs(peer.minX() - head.minX()) > .23f * gap || peer.area() < .55f * gap * gap
                    || !printedFilledOval(gray, width, peer, gap) || !printedFilledOval(raw, width, peer, gap))
                continue;
            members++;
            if (closest == null || peer.centerY() > closest.centerY()) closest = peer;
        }
        return members >= 2 && ShadedLedgerRule.joinedLowerSpace(gray, raw, width, height,
                head.centerX(), head.centerY(), head.minX(), closest.centerY(), closest.minX(), bottom, gap) ? -5 : 0;
    }

    /** A wide first-ledger gap can put the upper space of a printed bass third a step too high. */
    static boolean openingBassLedgerThird(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component upper, Staff physical, Staff owner,
            List<Component> heads, List<MeasureRegion> measures) {
        if (!sameRaster(gray, raw) || gray == raw || owner.count != 2 || owner.index != 1) return false;
        float gap = physical.pitchGap, distance = physical.top - upper.centerY();
        if (gap < 12 || gap > 24 || distance < gap * 1.63f || distance > gap * 2.28f) return false;
        int index = ScoreGeometry.containingMeasureForStaff(measures, upper.centerX() / width, upper.centerY() / height,
                owner, height);
        if (index < 0) return false;
        float inset = upper.centerX() - measures.get(index).left() * width;
        if (inset < gap * .65f || inset > gap * 2.15f) return false;
        Component lower = null;
        for (var peer : heads) {
            float dy = peer.centerY() - upper.centerY();
            if (dy < gap * 1.13f || dy > gap * 1.52f || Math.abs(peer.centerX() - upper.centerX()) > gap * .18f
                    || Math.abs(peer.minX() - upper.minX()) > gap * .16f) continue;
            if (lower != null) return false;
            lower = peer;
        }
        if (lower == null) return false;
        int[] a = bassLedgerThirdShaft(labels, gray, width, height, upper, lower, physical, false);
        int[] b = bassLedgerThirdShaft(labels, raw, width, height, upper, lower, physical, false);
        return FloatingTremoloPairs.corroboratesVoiceShaft(a, b, gap);
    }

    /** A filled bass third can carry a single beam below a wide ledger space. */
    static boolean beamedBassLedgerThird(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component upper, Staff physical, Staff owner, List<Component> heads) {
        if (!sameRaster(gray, raw) || gray == raw || owner.count != 2 || owner.index != 1) return false;
        float gap = physical.pitchGap, distance = physical.top - upper.centerY();
        if (gap < 12 || gap > 24 || distance < gap * 1.62f || distance > gap * 2.20f) return false;
        Component lower = null;
        for (var peer : heads) {
            float dy = peer.centerY() - upper.centerY();
            if (dy < gap * 1.13f || dy > gap * 1.57f || Math.abs(peer.centerX() - upper.centerX()) > gap * .18f
                    || Math.abs(peer.minX() - upper.minX()) > gap * .20f) continue;
            if (lower != null) return false;
            lower = peer;
        }
        if (lower == null) return false;
        int[] a = bassLedgerThirdShaft(labels, gray, width, height, upper, lower, physical, true);
        int[] b = bassLedgerThirdShaft(labels, raw, width, height, upper, lower, physical, true);
        return FloatingTremoloPairs.corroboratesVoiceShaft(a, b, gap);
    }

    /** Admit a second-ledger bass head only with its filled chord partner and a shared single rail. */
    static boolean beamedBassLedgerFifth(byte[] prepared, byte[] original, int width, int height,
            Component upper, Staff physical, Staff owner, List<Component> heads) {
        if (!sameRaster(prepared, original) || prepared == original || owner.count != 2 || owner.index != 1)
            return false;
        float gap = physical.pitchGap;
        float depth = (physical.pitchBottom - upper.centerY()) / gap;
        if (gap < 12 || gap > 26 || depth < 5.60f || depth > 6.35f
                || !printedFilledOval(prepared, width, upper, gap) || !printedFilledOval(original, width, upper, gap))
            return false;
        Component lower = null;
        for (var peer : heads) {
            float interval = (peer.centerY() - upper.centerY()) / gap;
            if (interval < 2.34f || interval > 2.68f || Math.abs(peer.centerX() - upper.centerX()) > gap * .17f
                    || Math.abs(peer.minX() - upper.minX()) > gap * .18f
                    || !printedFilledOval(prepared, width, peer, gap) || !printedFilledOval(original, width, peer, gap))
                continue;
            if (lower != null) return false;
            lower = peer;
        }
        if (lower == null || !LedgerHeadRecovery.pairedOpeningLedgerContrast(prepared, original, width, height,
                    upper, gap, upper.centerY(), true)
                || !LedgerHeadRecovery.pairedOpeningLedgerContrast(prepared, original, width, height,
                    upper, gap, upper.centerY() + gap * .85f, false)) return false;

        int rim = Math.min(upper.minX(), lower.minX());
        int reach = Math.round(gap * 1.22f), flank = Math.round(gap * .24f);
        int from = Math.round(physical.pitchBottom - gap * .10f), to = Math.round(physical.pitchBottom + gap * 1.04f);
        var chord = List.of(upper, lower);
        for (int shaft = rim - Math.round(gap * .18f); shaft <= rim + 1; shaft++) {
            for (int y = from; y <= to; y++) {
                var left = BassRailContinuity.pairedBassBeamStrip(prepared, original, width, height, shaft - reach, y, gap);
                var right = BassRailContinuity.pairedBassBeamStrip(prepared, original, width, height, shaft + reach, y, gap);
                if (left == null || right == null || Math.abs(left.top() - right.top()) > gap * .20f
                        || Math.abs(left.bottom() - right.bottom()) > gap * .20f
                        || !BassRailContinuity.continuousBassBeamStrip(prepared, original, width, height, shaft - reach, shaft + reach,
                                y, gap, true)) continue;
                if (BassDyadRecovery.bassChordShaft(prepared, original, width, shaft, chord,
                        Math.round((left.top() + right.top()) * .5f), flank, gap)) return true;
            }
        }
        return false;
    }

    private static int[] bassLedgerThirdShaft(byte[] labels, byte[] ink,
            int width, int height, Component upper, Component lower, Staff physical, boolean beamed) {
        var rules = PrintedDirectionStaff.printedRules(
                ink, width, height, upper.centerX(), physical.pitchBottom, physical.pitchGap);
        if (rules == null && beamed) {
            float nominalGap = physical.pitchGap;
            float nominalTop = physical.pitchBottom - 4 * nominalGap;
            float a = printedLedgerLine(ink, width, height, upper, nominalTop, nominalGap, false);
            float b = printedLedgerLine(ink, width, height, upper, nominalTop + nominalGap, nominalGap, false);
            float spacing = b - a;
            if (spacing >= .85f * nominalGap && spacing <= 1.16f * nominalGap)
                rules = new float[] {a + 4 * spacing, spacing};
        }
        if (rules == null) return null;
        float gap = rules[1], top = rules[0] - 4 * gap;
        float lowerDepth = (top - lower.centerY()) / gap;
        if (lowerDepth < .40f || lowerDepth > .73f
                || !printedFilledOval(ink, width, upper, gap)
                || !FilledSparseBeamHead.completeInterior(ink, width, height, lower.centerX(), lower.centerY(), gap))
            return null;
        float ledger = ledgerLineWithSingleWing(ink, width, height, upper, top - gap * 1.38f, gap);
        if (!Float.isFinite(ledger) || (ledger - upper.centerY()) / gap < .39f
                || (ledger - upper.centerY()) / gap > .72f
                || (lower.centerY() - ledger) / gap < .67f || (lower.centerY() - ledger) / gap > 1.02f
                || Float.isFinite(ledgerLineWithSingleWing(ink, width, height, upper, ledger - gap, gap))) return null;
        int[] a = SingleShaftChords.directionalVoiceShaft(ink, width, height, upper, gap, 1);
        int[] b = SingleShaftChords.directionalVoiceShaft(ink, width, height, lower, gap, 1);
        if (!FloatingTremoloPairs.corroboratesVoiceShaft(a, b, gap) || Math.abs(a[0] - upper.minX()) > gap * .18f
                || b[1] - lower.centerY() < gap * (beamed ? 1.95f : 3.2f)
                || b[1] - lower.centerY() > gap * (beamed ? 3.45f : 4.0f))
            return null;
        var frame = new Staff(top, rules[0], gap);
        int expected = beamed ? 1 : 0;
        return BeamCountEvidence.detectBeamCount(labels, ink, width, height, upper, frame, false, false, a) == expected
                && BeamCountEvidence.detectBeamCount(labels, ink, width, height, lower, frame, false, false, b) == expected
                ? a : null;
    }

    static boolean hasHeadLedgerSupport(
            byte[] labels, byte[] gray, int width, int height, Component head,
            Staff staff, boolean roundedGrace, List<Staff> staffs) {
        return hasHeadLedgerSupport(labels, gray, width, height, head, staff,
                roundedGrace, staffs, List.of());
    }

    static boolean hasHeadLedgerSupport(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            boolean roundedGrace,
            List<Staff> staffs, List<Component> heads) {
        List<Component> parts = CompactLedgerSteps.sideBySideSeconds(labels, width, head, staff.gap);
        if (parts.isEmpty()) parts = List.of(head);
        for (Component part : parts) {
            if (!UpperLedgerEvidence.hasLedgerInk(gray, width, height, part, staff.pitchGap, roundedGrace))
                return false;
            // Existing admissions retain their original physical evidence and ownership.
            if (LedgerHeadRecovery.hasInnerLedgerInk(gray, width, height, part, staff, roundedGrace)) continue;
            if (shaftCrossedUpperLedgerRules(gray, width, height, part, staff)
                    && !LedgerHeadRecovery.competingPrintedCore(labels, gray, width, height, part, staff, staffs))
                continue;
            if (upperLedgerChord(gray, width, height, part, staff, heads)
                    && !LedgerHeadRecovery.competingPrintedCore(labels, gray, width, height, part, staff, staffs))
                continue;
            if (!(UpperLedgerChains.completeUpperLedgerChain(gray, width, height, part, staff)
                            || UpperLedgerChains.completeFourUpperLedgerChain(gray, width, height, part, staff))
                    || !LedgerHeadRecovery.completeUpperLedgerBody(gray, width, height, part, staff.pitchGap)
                    || LedgerHeadRecovery.competingPrintedCore(labels, gray, width, height, part, staff, staffs))
                return false;
        }
        return true;
    }

    /** Keep the flat's labeled spine and closed original bowl when a slur crosses its upper stroke. */
    static Component flatBesideBassLedgerSpace(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, float gap) {
        int left = Math.round(head.minX() - gap * 1.35f), right = head.minX() - 1;
        int top = Math.round(head.centerY() - gap * 1.85f), bottom = Math.round(head.centerY() + gap * .77f);
        if (left < 0 || top < 0 || right >= width || bottom >= height) return null;
        int minX = right, minY = bottom, maxX = left, maxY = top, area = 0, sx = 0, sy = 0;
        for (int y = top; y <= bottom; y++) {
            for (int x = left; x <= right; x++) {
                int at = y * width + x;
                if (labels[at] != OmrMeasurePostProcessor.CLEF_OR_KEY
                        || (gray[at] & 255) >= 210 || (raw[at] & 255) >= 190) continue;
                minX = Math.min(minX, x);
                minY = Math.min(minY, y);
                maxX = Math.max(maxX, x);
                maxY = Math.max(maxY, y);
                area++;
                sx += x;
                sy += y;
            }
        }
        if (area < gap * gap * .23f || minX == left || minY == top || maxX == right || maxY == bottom
                || head.minX() - maxX > gap * .38f || maxY - head.centerY() < gap * .31f) return null;
        var glyph = new Component(area, minX, maxX, minY, maxY, sx / (float) area, sy / (float) area);
        var marked = new AccidentalCandidate(glyph, OmrMeasurePostProcessor.CLEF_OR_KEY);
        if (!AccidentalPitchCenters.isFlatGlyph(labels, width, height, marked, gap)
                || Math.abs(AccidentalPitchCenters.flatPitchCenter(labels, width, marked, gap) - head.centerY()) > gap * .64f
                || !WholeHeadPocketEvidence.hasEnclosedOpening(raw, width, height, minX - 2,
                        Math.round(head.centerY() - gap * .74f), right, bottom,
                        minX + gap * .32f, head.centerY(), gap, 9, 3)) return null;
        return glyph;
    }

    /** A slur may widen a flat's labeled box without hiding its original spine or bowl. */
    static Component slurJoinedFlatBesideBassLedgerSpace(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, float gap, List<AccidentalCandidate> candidates) {
        if (gray == raw) return null;
        int blank = Math.max(2, Math.round(gap * .16f));
        int[] stem = attachedRawStem(gray, width, height, head, gap, blank, 205);
        int[] sourceStem = attachedRawStem(raw, width, height, head, gap, blank, 205);
        if (!BassLedgerEvidence.pairedUpstem(stem, sourceStem, head, gap)
                || !clearQuarterTip(gray, width, stem[0], stem[1], gap)
                || !clearQuarterTip(raw, width, sourceStem[0], sourceStem[1], gap)
                || hasCurvedFlag(labels, gray, width, height, head, gap, stem[0], stem[1], true)
                || hasCurvedFlag(labels, raw, width, height, head, gap, sourceStem[0], sourceStem[1], true))
            return null;
        Component match = null;
        for (var candidate : candidates) {
            Component c = candidate.component();
            float separation = head.minX() - c.maxX();
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || separation < gap * .10f || separation > gap * .42f
                    || Math.abs(AccidentalPitchCenters.flatPitchCenter(labels, width, candidate, gap) - head.centerY()) > gap * .32f
                    || !PrintedFlatGlyph.matches(gray, width, height, c.minX(), c.minY(), c.maxX(), c.maxY(), gap)
                    || !DoubleSharpEvidence.hasSingleUpperFlatSpine(gray, width, c, gap) || !DoubleSharpEvidence.hasSingleUpperFlatSpine(raw, width, c, gap))
                continue;
            int left = c.minX() - 2, top = Math.round(head.centerY() - gap * .74f);
            int right = head.minX() - 1, bottom = Math.round(head.centerY() + gap * .80f);
            float pocketX = c.minX() + gap * .32f;
            if (!WholeHeadPocketEvidence.hasEnclosedOpening(gray, width, height, left, top, right, bottom,
                            pocketX, head.centerY(), gap, 9, 3)
                    || !WholeHeadPocketEvidence.hasEnclosedOpening(raw, width, height, left, top, right, bottom,
                            pocketX, head.centerY(), gap, 9, 3)) continue;
            if (match != null) return null;
            match = c;
        }
        return match;
    }

    static float upperLedgerWing(
            byte[] gray, int width, int height, Component head, float expected, float gap) {
        float paired = printedLedgerLine(gray, width, height, head, expected, gap, true);
        if (Float.isFinite(paired)) return paired;
        int center = Math.round(head.centerX()), radius = Math.round(gap * .23f);
        int widthOutside = Math.max(2, Math.round(gap * .15f));
        int clear = Math.round(gap * .37f), reach = Math.round(gap * .83f);
        if (center - reach < 0 || center + reach >= width
                || Math.round(expected) - radius - clear < 0
                || Math.round(expected) + radius + clear >= height) return Float.NaN;
        for (int offset = 0; offset <= radius; offset++) {
            for (int y : new int[] {Math.round(expected) + offset, Math.round(expected) - offset}) {
                if (!UpperLedgerChains.shortLedgerRule(gray, width, y, head, gap)) continue;
                for (int side : new int[] {-1, 1}) {
                    int from = side < 0 ? center - head.minX() + 1 : head.maxX() - center + 1;
                    int wing = 0;
                    for (int distance = from; distance <= reach; distance++) {
                        int x = center + side * distance;
                        int tone = gray[y * width + x] & 255;
                        if (tone < 170 && (gray[(y - clear) * width + x] & 255) > tone + 28
                                && (gray[(y + clear) * width + x] & 255) > tone + 28) wing++;
                    }
                    if (wing >= widthOutside) return y;
                }
            }
        }
        return Float.NaN;
    }

    // The nearer system may lie above the head, even though the printed shaft
    // descends through short ledgers to the next staff. Measure from the ink
    // rather than extrapolating through an expanded first ledger interval.
    // A pale ledger can lose one wing against a nearby accidental.
    // Require a complete head and first ledger, with a downstem reaching
    // the same pair of rails on both sides.
    static boolean secondLedgerInRun(byte[] ink, int w, int h, float x, float y, float gap) {
        if (x < 2 * gap || x + 2 * gap >= w || y < gap || y + 7 * gap >= h
                || !FilledSparseBeamHead.completeInterior(ink, w, h, x, y, gap)) return false;
        int cx = Math.round(x), cy = Math.round(y);
        int ledger = Math.round(y + gap);
        int side = Math.round(.8f * gap);
        if (grayInk(ink, w, cx - side, cx + side, ledger - 1, ledger + 1, 195) < 4.1f * gap
                || grayInk(ink, w, cx + Math.round(.72f * gap), cx + side, cy - 1, cy + 1, 185) < 3)
            return false;
        float shaft = x - .58f * gap;
        int left = RepeatedBeamedTriplets.railCenter(ink, w, h, shaft - gap, y, gap, -1);
        int right = RepeatedBeamedTriplets.railCenter(ink, w, h, shaft + gap, y, gap, -1);
        if (left < y + 3 * gap || left > y + 6.5f * gap || Math.abs(left - right) > .28f * gap)
            return false;
        for (int col = Math.round(x - .7f * gap); col <= x - .4f * gap; col++)
            if (grayInk(ink, w, col, col, cy, left, 190) >= .92f * (left - cy)) return true;
        return false;
    }

    private static float outsideFirstSpace(byte[] ink, int w, int h, Component head, float top, float gap) {
        if (!FilledSparseBeamHead.completeInterior(ink,w,h,head.centerX(),head.centerY(),gap)) return Float.NaN;
        float line = printedLedgerLine(ink,w,h,head,top,gap,false);
        float ledger = printedLedgerLine(ink,w,h,head,head.centerY()+.58f*gap,gap,true);
        return line-ledger >= .92f*gap && line-ledger <= 1.34f*gap
                && ledger-head.centerY() >= .43f*gap && ledger-head.centerY() <= .75f*gap
                && FlagRootStaffRule.matches(ink,w,h,Math.round(line),Math.round(head.centerX()),gap,185)
                ? ledger : Float.NaN;
    }

    // Closely spaced attacks shorten ledger strokes to leave white between adjacent
    // notes. Require two separate rules centered on a filled head and its own upstem.
    private static boolean shortSecondLedgerInk(byte[] ink, int w, int h, float x, float y, float gap) {
        if (gap < 10 || gap > 36 || x < 2 * gap || x + 2 * gap >= w || y < 2 * gap || y + gap >= h
                || !FilledSparseBeamHead.completeInterior(ink, w, h, x, y, gap)) return false;
        int cx = Math.round(x);
        for (int i = 0; i < 2; i++) {
            float line = y - i * gap;
            boolean found = false;
            for (int row = Math.round(line - gap * .15f); row <= line + gap * .15f; row++) {
                if ((ink[row * w + cx] & 255) >= 175) continue;
                int left = cx, right = cx;
                while (cx - left < gap && (ink[row * w + left - 1] & 255) < 175) left--;
                while (right - cx < gap && (ink[row * w + right + 1] & 255) < 175) right++;
                if (right - left + 1 < 1.32f * gap || right - left + 1 > 1.85f * gap
                        || Math.abs((left + right) * .5f - x) > gap * .12f
                        || !ShadedLedgerRule.thin(ink, w, h, left, row, gap)
                        || !ShadedLedgerRule.thin(ink, w, h, right, row, gap)) continue;
                found = true;
                break;
            }
            if (!found) return false;
        }
        return true;
    }

    private static boolean closeLedgerRun(byte[] gray, byte[] raw, int w, int h,
            Component head, Staff owner, List<Component> heads) {
        float g = owner.pitchGap, x = head.centerX(), y = head.centerY();
        if (Math.abs(y - owner.pitchBottom - 2 * g) > .18f * g
                || !shortSecondLedgerInk(gray, w, h, x, y, g)
                || !shortSecondLedgerInk(raw, w, h, x, y, g)) return false;
        int[] a = attachedRawStem(gray, w, h, head, g, 2, 170);
        int[] b = attachedRawStem(raw, w, h, head, g, 2, 170);
        if (a == null || b == null || a[2] != -1 || b[2] != -1 || Math.abs(a[0] - b[0]) > .2f * g
                || Math.max(a[1], b[1]) > owner.pitchBottom) return false;
        for (var peer : heads) {
            float dx = Math.abs(peer.centerX() - x);
            if (dx >= 1.25f * g && dx <= 2 * g && Math.abs(peer.centerY() - y) <= .18f * g
                    && shortSecondLedgerInk(raw, w, h, peer.centerX(), peer.centerY(), g)) return true;
        }
        return false;
    }

    static int reachingSoloLedger(byte[] gray, byte[] raw, int w, int h,
            Component head, Staff physical, Staff owner, List<Component> heads) {
        if (physical.count == 1 && owner.count == 1 && gray != raw
                && Math.abs(physical.pitchBottom - owner.pitchBottom) < .5f * owner.pitchGap
                && closeLedgerRun(gray, raw, w, h, head, physical, heads)) return -4;
        if (physical.count != 1 || owner.count != 1
                || physical.bottom >= head.centerY() && physical.top <= head.centerY()
                || owner.top <= head.centerY() || raw == null || gray == raw || !sameRaster(gray, raw)) return 0;
        float gap = owner.pitchGap, top = owner.pitchBottom - 4 * gap;
        if (owner.pitchTrack != null) {
            float[] track = owner.pitchTrack.at(head.centerX());
            gap = track[1];
            top = track[0] - 4 * gap;
        }
        if (top-head.centerY() > 1.4f*gap && top-head.centerY() < 1.98f*gap
                && StaffHeadAssignment.shortOutsideVoices(gray,raw,w,h,head,heads,gap)
                && Math.abs(outsideFirstSpace(gray,w,h,head,top,gap)
                        - outsideFirstSpace(raw,w,h,head,top,gap)) < .12f*gap) return 11;
        if (gap >= 10 && gap <= 26 && Math.abs(top - head.centerY() - 2 * gap) <= .17f * gap
                && head.area() >= .85f * gap * gap && head.area() <= 1.65f * gap * gap
                && head.maxX() - head.minX() < 1.65f * gap && head.maxY() - head.minY() < 1.35f * gap
                && secondLedgerInRun(gray, w, h, head.centerX(), head.centerY(), gap)
                && secondLedgerInRun(raw, w, h, head.centerX(), head.centerY(), gap)) return 12;
        if (gap < 10 || gap > 26 || top - head.centerY() < gap * 2.1f || top - head.centerY() > gap * 3.7f
                || head.area() < gap * gap * .65f || head.maxX() - head.minX() > gap * 1.95f
                || head.maxY() - head.minY() > gap * 1.9f
                || !FilledSparseBeamHead.completeInterior(gray, w, h, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, w, h, head.centerX(), head.centerY(), gap)) return 0;
        int[] shaft = attachedRawStem(gray, w, h, head, gap, 2, 170);
        int[] source = attachedRawStem(raw, w, h, head, gap, 2, 170);
        if (shaft == null || source == null || shaft[2] != 1 || source[2] != 1
                || Math.abs(shaft[0] - source[0]) > .2f * gap
                || Math.min(shaft[1], source[1]) < top + .35f * gap
                || Math.max(shaft[1], source[1]) > top + 2.8f * gap) return 0;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        int step = reachingLedgerInk(gray, w, h, x, y, top, gap);
        return step != 0 && step == reachingLedgerInk(raw, w, h, x, y, top, gap) ? step : 0;
    }

    static int reachingLedgerInk(byte[] ink, int w, int h, int x, int y, float top, float gap) {
        int side = Math.round(gap * 1.55f), core = Math.round(gap * .63f);
        int first = y + Math.round(gap * .68f), end = Math.round(top + gap * 1.5f);
        if (x < side || x + side >= w || y < 2 || end >= h) return 0;
        int threshold = BeamInkThreshold.at(ink, w, h, x, y, end, gap);
        float previous = y;
        int count = 0, start = first, lines = 0;
        for (int row = first; row <= end; row++) {
            if (grayInk(ink, w, x - core, x + core, row, row, threshold) >= .84f * (2 * core + 1)) continue;
            int extent = row - start;
            if (extent >= .11f * gap) {
                float center = (start + row - 1) * .5f;
                int middle = Math.round(center);
                int total = grayInk(ink, w, x - side, x + side, middle, middle, threshold);
                float spacing = (center - previous) / gap;
                if (total >= 2.65f * gap) {
                    if (lines == 1) {
                        if (spacing < .80f || spacing > 1.2f) return 0;
                        // The outer ledger cuts the head on a line and touches its
                        // lower edge in a space. A bare oval is insufficient.
                        int through = 0, edge = 0, offset = Math.round(gap * .48f);
                        int radius = Math.max(1, Math.round(.13f * gap));
                        for (int at = y - radius; at <= y + radius; at++) {
                            through = Math.max(through, grayInk(ink, w, x - side, x + side, at, at, threshold));
                            edge = Math.max(edge, grayInk(ink, w, x - side, x + side,
                                    at + offset, at + offset, threshold));
                        }
                        if (count == 1) return edge >= 1.57f * gap && edge - through >= .13f * gap ? 13 : 0;
                        return through >= 1.63f * gap && through - edge >= .25f * gap ? 14 : 0;
                    }
                    if (count < 1 || count == 1 && previous - y < 1.13f * gap
                            || Math.abs(center - top) > .45f * gap
                            || spacing < .94f || spacing > 1.45f) return 0;
                    lines++;
                } else {
                    if (lines != 0 || total < 1.32f * gap || total > 2.35f * gap
                            || start == first || extent > .56f * gap || ++count > 2
                            || spacing < .78f || spacing > (count == 1 ? 1.55f : 1.2f)) return 0;
                    if (count == 2 && (center - y < gap * 1.72f || center - y > gap * 2.24f)) return 0;
                }
                previous = center;
            }
            start = row + 1;
        }
        return 0;
    }

    /** Three short treble ledgers and the common crossed shaft own a low member of the dyad. */
    static CrossedLedgerDyads sharedLowerCrossedLedgerDyad(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff current, List<Staff> staffs, List<Component> heads) {
        if (current == null || current.count != 2 || gray == raw || !sameRaster(gray, raw)) return null;
        Staff lower = current.index == 1 ? current : BassLedgerEvidence.firstStaffBelow(staffs, head.centerY());
        if (lower == null || lower.count != 2 || lower.index != 1
                || lower.top - head.centerY() < lower.gap * 2.3f
                || lower.top - head.centerY() > lower.gap * 3.15f) return null;
        Staff upper = current.index == 0 ? current : staffs.stream()
                .filter(lane -> lane.index == 0 && lane.count == 2 && lane.bottom < head.centerY())
                .max(Comparator.comparingDouble(lane -> lane.bottom)).orElse(null);
        // The upper staff can slope away from the system-wide bottom at the crossed shaft.
        if (upper == null || Math.abs((head.centerY() - upper.bottom) / upper.gap - 3) > .65f) return null;
        float[] pitch = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, upper, head);
        float bottom = pitch[0], gap = pitch[1];
        if (Math.abs((head.centerY() - bottom) / gap - 3) > .34f) return null;
        if (!printedFilledOval(gray, width, head, gap) || !printedFilledOval(raw, width, head, gap)) return null;
        float outer = Float.NaN;
        for (int i = 1; i <= 3; i++) {
            float expected = bottom + i * gap;
            float a = ledgerLineWithSingleWing(gray, width, height, head, expected, gap);
            float b = ledgerLineWithSingleWing(raw, width, height, head, expected, gap);
            if (!Float.isFinite(a) || !Float.isFinite(b) || Math.abs(a - b) > gap * .13f) return null;
            outer = (a + b) * .5f;
        }
        if (Math.abs(outer - head.centerY()) > gap * .16f) return null;
        Component peer = null, left = null, right = null;
        for (var note : heads) {
            float dx = (note.centerX() - head.centerX()) / gap;
            float dy = (note.centerY() - head.centerY()) / gap;
            if (Math.abs(dx) <= .19f && dy >= -3.8f && dy <= -3.25f) {
                if (peer != null) return null;
                peer = note;
            } else if (dx >= -3.45f && dx <= -2.65f && dy >= 3.8f && dy <= 4.8f) {
                if (left != null) return null;
                left = note;
            } else if (dx >= 1.85f && dx <= 2.55f && dy >= 2.85f && dy <= 3.7f) {
                if (right != null) return null;
                right = note;
            }
        }
        if (peer == null || left == null || right == null) return null;
        var lowerLeft = lowerOctavePeer(heads, left, gap);
        var lowerRight = lowerOctavePeer(heads, right, gap);
        if (lowerLeft == null || lowerRight == null
                || !registeredCrossedTriplet(gray, raw, width, height, head, lowerLeft, lowerRight, gap)) return null;
        int[] a = attachedRawStem(gray, width, height, left, gap, 3, 205);
        if (a == null || a[2] != -1) {
            a = attachedRawStem(gray, width, height, left, gap, Math.max(3, Math.round(gap * .27f)), 205);
            int[] original = attachedRawStem(raw, width, height, left, gap, 3, 205);
            if (!BassLedgerEvidence.pairedUpstem(a, original, left, gap)) return null;
        }
        int rightAxis = right.maxX() - Math.round(gap * .10f);
        if (a == null || a[2] != -1 || rightAxis <= a[0]) return null;
        var l = new PrintedBeamShafts.Shaft(a[0], a[0], Math.round(left.centerY()), a[1], -1, List.of());
        var q = new PrintedBeamShafts.Shaft(rightAxis, rightAxis, Math.round(right.centerY()),
                Math.round(right.centerY() - 2 * gap), -1, List.of());
        var rail = WrappedTripletRailInk.bestRibbon(gray, width, height, l, q, gap);
        var printed = WrappedTripletRailInk.bestRibbon(raw, width, height, l, q, gap);
        if (rail.coverage() < .94f || printed.coverage() < .94f
                || Math.abs(rail.leftY() - printed.leftY()) > gap * .18f
                || Math.abs(rail.rightY() - printed.rightY()) > gap * .18f) return null;
        int flank = Math.round(gap * .27f);
        int rightStart = Math.round(rail.rightY() + gap * .18f);
        int rightEnd = Math.round(right.centerY() - gap * .47f);
        if (rightAxis - flank < 0 || rightAxis + flank >= width || rightStart < 0 || rightEnd >= height
                || rightEnd - rightStart < gap * .85f
                || !bassShaftContrast(gray, raw, width, rightAxis, rightStart, rightEnd, flank, true, .66f, gap * .45f))
            return null;
        for (int x = head.minX() - 2; x <= head.minX() + 2; x++) {
            if (x - flank < 0 || x + flank >= width || x <= a[0] || x >= rightAxis) continue;
            float slope = (rail.rightY() - rail.leftY()) / (float) (rightAxis - a[0]);
            int at = Math.round(rail.leftY() + slope * (x - a[0]));
            int first = Math.round(peer.centerY() + gap * .34f);
            int middle = Math.round(head.centerY() - gap * .34f);
            int after = Math.round(head.centerY() + gap * .42f);
            if (first < 0 || at >= height || at - after < gap * .9f) continue;
            if (bassShaftContrast(gray, raw, width, x, first, middle, flank, false, .66f, gap * .45f)
                    && bassShaftContrast(gray, raw, width, x, after, at - 3, flank, false, .66f, gap * .45f))
                return new CrossedLedgerDyads(upper, List.of(left, lowerLeft, peer, head, right, lowerRight));
        }
        return null;
    }

    /** Each pitch in a crossed octave needs its own printed natural. */
    static void recoverCrossedOctaveNatural(int upperIndex, int lowerIndex,
            List<DetectedNote> printed, List<ScoreNoteEvent> events,
            byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        var upper = events.get(upperIndex);
        var lower = events.get(lowerIndex);
        if (upper.staffIndex() != 1 || lower.staffIndex() != upper.staffIndex()
                || upper.staffStep() - lower.staffStep() != 7
                || upper.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL
                || lower.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || lower.tiedFromPrevious() || lower.boundaryTies() != 0) return;
        var note = printed.get(lowerIndex);
        if (StackedNaturalColumn.naturalBesideCrossedOctave(
                labels, raw, gray, width, height, note.head().centerX(), note.head().centerY(), note.staffGap()))
            events.set(lowerIndex, lower.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL));
    }

    static void recoverCrossedTripletOpeningQuarter(CrossedLedgerDyads group, List<DetectedNote> printed,
            List<ScoreNoteEvent> events, byte[] gray, byte[] raw, int width, int height) {
        var first = printed.stream().filter(n -> n.head() == group.notes().get(0)).findFirst().orElse(null);
        if (first == null) return;
        int measure = first.event().measureIndex();
        float gap = first.staffGap();
        var members = new ArrayList<Integer>(4);
        for (int i = 0; i < events.size(); i++) {
            var n = events.get(i);
            if (n.measureIndex() == measure && n.staffIndex() == 0 && n.positionInMeasure() <= .19f
                    && first.head().centerX() - printed.get(i).head().centerX() >= 2.5f * gap)
                members.add(i);
        }
        if (members.size() != 4
                || members.stream().filter(i -> events.get(i).unbeamedDurationBeats() == 1).count() < 2
                || members.stream().anyMatch(i -> !crossedOpeningChordMember(printed.get(i).head(),
                        events.get(i), gray, raw, width, gap))) return;
        var lowest = members.stream().map(i -> printed.get(i).head())
                .max(Comparator.comparingDouble(h -> h.centerY())).orElseThrow();
        if (members.stream().anyMatch(i -> Math.abs(printed.get(i).head().centerX() - lowest.centerX()) > gap * .18f))
            return;
        int start = Math.round(lowest.centerY() + gap * .50f);
        int end = Math.round(lowest.centerY() + gap * 2.20f);
        int flank = Math.round(gap * .27f);
        if (start < 0 || end >= height) return;
        for (int x = lowest.minX() - 2; x <= lowest.minX() + 2; x++) {
            if (x - flank < 0 || x + flank >= width
                    || !bassShaftContrast(gray, raw, width, x, start, end, flank, true, .74f, gap * .35f)) continue;
            if (quarterTipHasBranch(gray, width, x, end, gap) || quarterTipHasBranch(raw, width, x, end, gap)) continue;
            for (int i : members)
                events.set(i, events.get(i).withBeamDotsAndStem(0, 0, -1, ScoreNoteEvent.DURATION_QUARTER));
            return;
        }
    }

    private static boolean crossedOpeningChordMember(Component head, ScoreNoteEvent event,
            byte[] gray, byte[] raw, int width, float gap) {
        // A previously recognized plain quarter can anchor the shaft even if preparation clips its oval.
        byte[] shape = event.beamCount() == 0 && event.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_QUARTER
                ? raw : gray;
        return DotRestOwnership.ordinaryPaleChordHead(head, event, shape, raw, width, gap);
    }

    /** A lower bass octave head can borrow a rail label even when the two heads share one quarter stem. */
    static void restoreCrossedTripletOpeningBassOctave(List<DetectedNote> printed,
            List<ScoreNoteEvent> events, int measure, float leftTripletX,
            byte[] gray, byte[] raw, int width, int height) {
        int upper = -1, lower = -1;
        for (int i = 0; i < events.size(); i++) {
            var note = events.get(i);
            float earlier = leftTripletX - printed.get(i).head().centerX();
            if (note.measureIndex() != measure || note.staffIndex() != 1 || note.staffCount() != 2
                    || !BassDyadRecovery.regularDenseBeamHead(note) || note.positionInMeasure() > .19f
                    || earlier < 2.5f * printed.get(i).staffGap()) continue;
            if (note.staffStep() == 2 && note.beamCount() == 0 && note.stemDirection() == 1
                    && note.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_QUARTER) {
                if (upper >= 0) return;
                upper = i;
            } else if (note.staffStep() == -5 && note.beamCount() == 1) {
                if (lower >= 0) return;
                lower = i;
            }
        }
        if (upper < 0 || lower < 0) return;
        Component high = printed.get(upper).head(), low = printed.get(lower).head();
        float gap = printed.get(upper).staffGap();
        float spacing = (low.centerY() - high.centerY()) / 3.5f;
        if (Math.abs(high.centerX() - low.centerX()) > gap * .15f || spacing < gap * .84f || spacing > gap * 1.16f
                || !printedFilledOval(gray, width, low, spacing) || !printedFilledOval(raw, width, low, spacing))
            return;
        for (int row = 0; row < 2; row++) {
            float expected = low.centerY() - (row + .60f) * spacing;
            float a = ledgerLineWithSingleWing(gray, width, height, low, expected, spacing);
            float b = ledgerLineWithSingleWing(raw, width, height, low, expected, spacing);
            if (!Float.isFinite(a) || !Float.isFinite(b) || Math.abs(a - b) > spacing * .16f
                    || Math.abs((a + b) * .5f - expected) > spacing * .16f) return;
        }
        int first = Math.round(high.centerY() + spacing * .43f), last = Math.round(low.centerY() - spacing * .56f);
        int flank = Math.round(spacing * .31f);
        if (first < 0 || last >= height) return;
        for (int x = low.maxX() - 2; x <= low.maxX() + 3; x++) {
            if (x - flank < 0 || x + flank >= width || Math.abs(x - high.maxX()) > spacing * .27f) continue;
            if (!bassShaftContrast(gray, raw, width, x, first, last, flank, true, .67f, spacing * .57f)) continue;
            events.set(lower, events.get(lower).withBeamDotsAndStem(0, 0, 1, ScoreNoteEvent.DURATION_QUARTER));
            return;
        }
    }

    /** The centered third ledger and a common right shaft establish the printed upper-staff octave. */
    static void restoreLateLedgerOctavePitches(List<DetectedNote> printed, List<ScoreNoteEvent> events,
            byte[] gray, byte[] raw, int width, int height) {
        if (gray == raw || !sameRaster(gray, raw)) return;
        for (int i = 0; i < events.size(); i++) {
            var lower = events.get(i);
            boolean aliasedBeam = lower.staffStep() == -5 && lower.staffIndex() == 0 && lower.staffCount() == 2
                    && lower.beamCount() > 0 && lower.beamCount() <= 2 && lower.stemDirection() == 1
                    && BassDyadRecovery.regularDenseBeamHead(lower) && NoteOrnament.tremoloBeams(lower.articulations()) == 0;
            if (lower.staffStep() != -5 || lower.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || lower.positionInMeasure() < .68f || !(plainUpperQuarterUpstem(lower) || aliasedBeam)) continue;
            Component low = printed.get(i).head();
            float gap = printed.get(i).staffGap();
            Component high = null;
            for (int j = 0; j < events.size(); j++) {
                var upper = events.get(j);
                if (upper.measureIndex() != lower.measureIndex() || upper.staffStep() != 1
                        || !plainUpperQuarterUpstem(upper)) continue;
                Component peer = printed.get(j).head();
                if (Math.abs(peer.centerX() - low.centerX()) > gap * .16f) continue;
                if (high != null) {
                    high = null;
                    break;
                }
                high = peer;
            }
            if (high == null || !hasSharedLedgerOctave(high, low, gray, raw, width, height, gap)) continue;
            if (aliasedBeam) {
                int blank = Math.max(2, Math.round(gap * .16f));
                int[] ready = attachedRawStem(gray, width, height, high, gap, blank, 205);
                int[] source = attachedRawStem(raw, width, height, high, gap, blank, 205);
                if (!BassLedgerEvidence.pairedUpstem(ready, source, high, gap, 4.05f)
                        || !clearQuarterTip(gray, width, ready[0], ready[1], gap)
                        || !clearQuarterTip(raw, width, source[0], source[1], gap)) continue;
                lower = lower.withBeamAndStem(0, 1, ScoreNoteEvent.DURATION_QUARTER);
            }
            events.set(i, lower.withStaffStep(-6));
        }
    }

    static boolean plainUpperQuarterUpstem(ScoreNoteEvent note) {
        return note.staffIndex() == 0 && note.staffCount() == 2
                && note.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_QUARTER
                && note.stemDirection() == 1 && note.beamCount() == 0 && note.augmentationDots() == 0
                && note.tupletDivisor() == 1 && !note.crossStaffBeam();
    }

    private static boolean hasSharedLedgerOctave(Component high, Component low, byte[] gray, byte[] raw,
            int width, int height, float gap) {
        float spacing = (low.centerY() - high.centerY()) / 3.5f;
        if (spacing < gap * .80f || spacing > gap * 1.16f) return false;
        for (int ledger = 0; ledger < 3; ledger++) {
            float expected = low.centerY() - ledger * spacing;
            float a = ledgerLineWithSingleWing(gray, width, height, low, expected, spacing);
            float b = ledgerLineWithSingleWing(raw, width, height, low, expected, spacing);
            if (!Float.isFinite(a) || !Float.isFinite(b) || Math.abs(a - b) > spacing * .12f
                    || Math.abs((a + b) * .5f - expected) > spacing * .15f) return false;
        }
        int first = Math.round(high.centerY() + spacing * .66f), last = Math.round(low.centerY() - spacing * .67f);
        int flank = Math.round(spacing * .33f);
        if (first < 0 || last >= height) return false;
        for (int x = low.maxX() - 1; x <= low.maxX() + 4; x++) {
            if (x - flank < 0 || x + flank >= width || Math.abs(x - high.maxX()) > spacing * .24f) continue;
            if (bassShaftContrast(gray, raw, width, x, first, last, flank, true, .70f, spacing * .43f)) return true;
        }
        return false;
    }

    private static boolean quarterTipHasBranch(byte[] ink, int width, int x, int end, float gap) {
        int near = Math.round(gap * .22f), far = Math.round(gap * .50f);
        if (x - far < 0 || x + far >= width) return true;
        int first = end - Math.round(gap * .55f);
        for (int y = first; y <= end; y++)
            for (int dx = near; dx <= far; dx++)
                if ((ink[y * width + x - dx] & 255) < 172 || (ink[y * width + x + dx] & 255) < 172) return true;
        return false;
    }

    private static Component lowerOctavePeer(List<Component> heads, Component note, float gap) {
        Component match = null;
        for (var other : heads) {
            float separation = (other.centerY() - note.centerY()) / gap;
            if (Math.abs(note.centerX() - other.centerX()) > gap * .22f || separation < 3.20f || separation > 3.83f)
                continue;
            if (match != null) return null;
            match = other;
        }
        return match;
    }

    private static boolean registeredCrossedTriplet(byte[] gray, byte[] raw, int width, int height,
            Component center, Component left, Component right, float gap) {
        int x = Math.round(center.centerX()), y = Math.round(Math.max(left.centerY(), right.centerY()));
        int from = x - Math.round(gap * .9f), to = x + Math.round(gap * .9f);
        int top = y - Math.round(gap * .55f), bottom = Math.min(height - 1, y + Math.round(gap * 1.4f));
        if (from < 0 || to >= width || top < 0 || bottom - top < gap * 1.25f) return false;
        var a = crossedTripletDigit(gray, width, height, from, top, to, bottom, gap, 151);
        if (a == null) return false;
        var b = crossedTripletDigit(raw, width, height, from, top, to, bottom, gap, 151);
        // An isolated pale loop can retain its raw shape at a slightly higher ink cutoff.
        if (b == null) b = crossedTripletDigit(raw, width, height, from, top, to, bottom, gap, 165);
        return b != null && Math.abs(a.left - b.left) <= gap * .15f
                && Math.abs(a.top - b.top) <= gap * .15f && Math.abs(a.right - b.right) <= gap * .15f
                && Math.abs(a.bottom - b.bottom) <= gap * .15f;
    }

    private static RawNumeralComponents.Component crossedTripletDigit(byte[] ink, int width, int height,
            int left, int top, int right, int bottom, float gap, int threshold) {
        var frame = RawNumeralComponents.captureLongWindow(ink, width, height, left, top, right, bottom, threshold);
        RawNumeralComponents.Component numeral = null;
        for (var digit : frame.components()) {
            int w = digit.right - digit.left + 1, h = digit.bottom - digit.top + 1;
            if (digit.left <= left || digit.right >= right || digit.top <= top || digit.bottom >= bottom
                    || w < gap * .65f || w > gap * 1.05f || h < gap * .82f || h > gap * 1.38f
                    || !TripletRhythmDetector.isIsolatedThree(digit, width)) continue;
            if (numeral != null) return null;
            numeral = digit;
        }
        return numeral;
    }

    /** A bass-space head above two short ledgers can have a faint upstem pointing away from the staff. */
    static NoteArticulationDetector.LedgerRows twoUpperLedgerBassSpace(byte[] gray, byte[] raw, int width, int height,
            Component head, Staff owner) {
        if (owner.count != 2 || owner.index != 1 || !sameRaster(gray, raw)) return null;
        float gap = owner.pitchGap;
        float step = (owner.pitchBottom - head.centerY()) * 2 / gap;
        if (gap < 12 || gap > 26 || Math.abs(step - 13) > .37f
                || !printedFilledOval(gray, width, head, gap) || !printedFilledOval(raw, width, head, gap))
            return null;
        int blank = Math.max(2, Math.round(gap * .16f));
        int[] stem = attachedRawStem(gray, width, height, head, gap, blank, 205);
        int[] source = attachedRawStem(raw, width, height, head, gap, blank, 205);
        if (!BassLedgerEvidence.pairedUpstem(stem, source, head, gap)) return null;
        float outer = owner.pitchBottom - 6 * gap;
        float first = ledgerLineWithSingleWing(gray, width, height, head, outer, gap);
        float second = ledgerLineWithSingleWing(gray, width, height, head, outer + gap, gap);
        float sourceFirst = ledgerLineWithSingleWing(raw, width, height, head, outer, gap);
        float sourceSecond = ledgerLineWithSingleWing(raw, width, height, head, outer + gap, gap);
        return Math.abs(first - sourceFirst) <= gap * .16f && Math.abs(second - sourceSecond) <= gap * .16f
                && Math.abs(second - first - gap) <= gap * .20f
                && first - head.centerY() >= gap * .29f && first - head.centerY() <= gap * .63f
                ? new NoteArticulationDetector.LedgerRows(sourceFirst, sourceSecond) : null;
    }

    /** An isolated short bass upstem can fall beneath an unrelated treble beam. */
    static boolean shortBareBassLedgerUpstem(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, List<Component> heads, float bottom, float gap) {
        if (gray == raw || !sameRaster(gray, raw) || gap < 12 || gap > 26
                || !printedFilledOval(gray, width, head, gap) || !printedFilledOval(raw, width, head, gap))
            return false;
        float ledger = bottom - 5 * gap;
        float preparedRow = ledgerLineWithSingleWing(gray, width, height, head, ledger, gap);
        float originalRow = ledgerLineWithSingleWing(raw, width, height, head, ledger, gap);
        if (!Float.isFinite(preparedRow) || !Float.isFinite(originalRow)
                || Math.abs(preparedRow - originalRow) > gap * .16f
                || preparedRow - head.centerY() < gap * .28f || preparedRow - head.centerY() > gap * .66f)
            return false;

        int blank = Math.round(gap * .20f);
        int[] prepared = StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap, blank, 205, 5, null, 1.55f);
        // Preserve the light gap below the treble beam in the unprepared image.
        int[] original = StemAttachmentEvidence.attachedRawStem(raw, width, height, head, gap, blank, 195, 5, null, 1.55f);
        if (!FadedBeamEvidence.sameUpstem(prepared, original, gap) || head.centerY() - original[1] > gap * 2.10f
                || !FloatingTremoloPairs.bareVoiceTip(gray, width, height, head, gap, prepared)
                || !FloatingTremoloPairs.bareVoiceTip(raw, width, height, head, gap, original)
                || hasCurvedFlag(labels, gray, width, height, head, gap, prepared[0], prepared[1], true)
                || hasCurvedFlag(labels, raw, width, height, head, gap, original[0], original[1], true))
            return false;

        int upperChord = 0;
        for (var other : heads) {
            if (Math.abs(other.centerX() - head.centerX()) > gap * .22f) continue;
            float separation = (head.centerY() - other.centerY()) / gap;
            if (separation >= 5 && separation <= 8.2f
                    && printedFilledOval(gray, width, other, gap) && printedFilledOval(raw, width, other, gap))
                upperChord++;
        }
        return upperChord == 2;
    }

    private static boolean fadedBassLedgerSpace(byte[] gray, byte[] raw, int width, int height,
            Component head, Staff local, Staff owner) {
        float gap = local.pitchGap;
        if (owner.count != 2 || owner.index != 1 || !sameRaster(gray, raw)
                || gap < 12 || gap > 26
                || Math.abs((local.pitchBottom - head.centerY()) * 2 / gap - 13) > .60f
                || !printedFilledOval(gray, width, head, gap)
                || !printedFilledOval(raw, width, head, gap)) return false;
        float outer = head.centerY() + .50f * gap, inner = head.centerY() + 1.40f * gap;
        float rawOuter = ledgerLineWithSingleWing(raw, width, height, head, outer, gap);
        float rawInner = ledgerLineWithSingleWing(raw, width, height, head, inner, gap);
        return Math.abs(rawOuter - ledgerLineWithSingleWing(gray, width, height, head, outer, gap)) <= .14f * gap
                && Math.abs(rawInner - ledgerLineWithSingleWing(gray, width, height, head, inner, gap)) <= .14f * gap
                && rawInner - rawOuter >= .78f * gap && rawInner - rawOuter <= 1.10f * gap;
    }

    /** A returning tie and the two lower heads identify a shared unflagged quarter shaft. */
    static BassLedgerQuarter tiedBassLedgerQuarter(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component head,
            Staff local, Staff owner, List<Staff> staffs, List<Component> heads) {
        float gap = local.pitchGap;
        if (!fadedBassLedgerSpace(gray, raw, width, height, head, local, owner)) return null;
        Component previous = null, middle = null, low = null;
        for (Component peer : heads) {
            float dx = head.centerX() - peer.centerX(), dy = peer.centerY() - head.centerY();
            if (dx >= 1.65f * gap && dx <= 2.55f * gap && Math.abs(dy) <= .18f * gap) {
                if (previous != null) return null;
                previous = peer;
            } else if (Math.abs(dx) <= .14f * gap && dy >= 2.35f * gap && dy <= 4.15f * gap
                    && Math.abs(peer.minX() - head.minX()) <= .20f * gap
                    && printedFilledOval(raw, width, peer, gap)
                    && staffForHead(labels, gray, width, height, staffs, peer) == owner) {
                if (dy < 3.10f * gap && middle == null) middle = peer;
                else if (dy > 3.35f * gap && low == null) low = peer;
                else return null;
            }
        }
        if (previous == null || middle == null || low == null
                || Math.abs(low.centerY() - middle.centerY() - gap) > .23f * gap
                || !bareBassQuarterShaft(labels, gray, raw, width, height, head, low, gap)
                || !closedLedgerTie(gray, raw, width, height, previous, head, gap)) return null;
        Component lowerSource = fadedBassLedgerBeam(labels, gray, raw, width, height,
                previous, local, owner, staffs, heads);
        if (lowerSource == null) return null;
        return new BassLedgerQuarter(previous, low,
                spacedBassChordTie(gray, raw, width, height, lowerSource, low, gap) ? lowerSource : null);
    }

    private static boolean bareBassQuarterShaft(byte[] labels, byte[] gray, byte[] raw, int width,
            int height, Component head, Component low, float gap) {
        int start = Math.round(low.centerY() + .58f * gap), limit = Math.round(low.centerY() + 3.35f * gap);
        int flank = Math.round(.24f * gap), radius = Math.round(.18f * gap);
        int check = Math.max(2, Math.round(.30f * gap));
        if (head.minX() - radius - flank < 0 || head.minX() + radius + flank >= width
                || limit + check >= height) return false;
        for (int x = head.minX() - radius; x <= head.minX() + radius; x++) {
            int match = 0, end = start;
            for (int y = start; y <= limit; y++) {
                int at = y * width + x, tone = raw[at] & 255;
                if (labels[at] == OmrMeasurePostProcessor.STEM_OR_REST
                        && tone + 14 <= (raw[at - flank] & 255)
                        && tone + 14 <= (raw[at + flank] & 255)) {
                    match++;
                    end = y;
                }
            }
            if (end - low.centerY() < 2.55f * gap || end - low.centerY() > 3.2f * gap
                    || match < (end - start + 1) * .70f) continue;
            int bare = 0, reach = Math.round(.56f * gap);
            for (int y = end - check; y <= end + check; y++) {
                int wingInk = 0;
                for (int px = Math.max(0, x - reach); px <= Math.min(width - 1, x + reach); px++)
                    if (Math.abs(px - x) > flank && (raw[y * width + px] & 255) < 155) wingInk++;
                if (wingInk <= 2) bare++;
            }
            if (bare >= check + 1 && (gray[(end + check) * width + x] & 255) > 179) return true;
        }
        return false;
    }

    /** Original ridge must rise in the middle and return to both high noteheads. */
    private static boolean closedLedgerTie(byte[] gray, byte[] raw, int width, int height,
            Component previous, Component current, float gap) {
        float center = (previous.centerY() + current.centerY()) * .5f;
        int radius = Math.max(2, Math.round(.14f * gap)), flank = Math.max(2, Math.round(.14f * gap));
        int left = Math.round(previous.centerX()), right = Math.round(current.centerX());
        if (left < 0 || right >= width || center - 1.25f * gap - radius - flank < 0
                || center + flank >= height) return false;
        int count = 0, leftShoulder = -1, crest = Integer.MAX_VALUE, rightShoulder = -1;
        for (int sample = 2; sample <= 18; sample++) {
            float progress = sample / 20f;
            int x = Math.round(left + (right - left) * progress);
            int predicted = Math.round(center - gap * (.87f + 1.24f * progress * (1 - progress)));
            int row = contrastedTieRidgeRow(gray, raw, width, x, predicted - radius, predicted + radius, flank);
            if (row < 0) continue;
            count++;
            if (sample <= 5) leftShoulder = Math.max(leftShoulder, row);
            if (sample >= 16) rightShoulder = Math.max(rightShoulder, row);
            if (sample >= 8 && sample <= 13) crest = Math.min(crest, row);
        }
        return count >= 13 && leftShoulder >= 0 && rightShoulder >= 0 && crest != Integer.MAX_VALUE
                && Math.min(leftShoulder, rightShoulder) - crest >= .12f * gap;
    }

    /** The lower tie returns inside the staff space, clear of the next printed rule. */
    private static boolean spacedBassChordTie(byte[] gray, byte[] raw, int width, int height,
            Component previous, Component current, float gap) {
        float span = current.centerX() - previous.centerX();
        float center = (previous.centerY() + current.centerY()) * .5f;
        if (span < 3.6f * gap || span > 4.85f * gap
                || Math.abs(previous.centerY() - current.centerY()) > .17f * gap) return false;
        int left = Math.round(previous.centerX() + .19f * span);
        int right = Math.round(previous.centerX() + .81f * span);
        int radius = Math.max(2, Math.round(.14f * gap));
        int ceiling = Math.round(center + .79f * gap);
        if (left < 0 || right >= width || center - radius * 2 < 0 || ceiling + radius >= height)
            return false;
        int leftInk = 0, middleInk = 0, rightInk = 0;
        int leftShoulder = Integer.MAX_VALUE, rightShoulder = Integer.MAX_VALUE, crest = -1;
        for (int x = left; x <= right; x++) {
            float progress = (x - previous.centerX()) / span;
            int predicted = Math.round(center + gap * (.10f + 2.10f * progress * (1 - progress)));
            int row = contrastedTieRidgeRow(gray, raw, width, x, predicted - radius,
                    Math.min(ceiling, predicted + radius), radius);
            if (row < 0) continue;
            if (progress <= .35f) {
                leftInk++;
                leftShoulder = Math.min(leftShoulder, row);
            } else if (progress >= .65f) {
                rightInk++;
                rightShoulder = Math.min(rightShoulder, row);
            } else {
                middleInk++;
                crest = Math.max(crest, row);
            }
        }
        return leftInk >= .14f * gap && rightInk >= .14f * gap && middleInk >= .55f * gap
                && leftInk + middleInk + rightInk >= (right - left + 1) * .56f
                && crest - Math.max(leftShoulder, rightShoulder) >= .12f * gap;
    }

    static int contrastedTieRidgeRow(byte[] gray, byte[] raw, int width, int x,
            int top, int bottom, int flank) {
        int row = -1, best = 14;
        for (int y = top; y <= bottom; y++) {
            int at = y * width + x, ink = raw[at] & 255;
            int contrast = Math.min(raw[at - flank * width] & 255, raw[at + flank * width] & 255) - ink;
            if (ink < 202 && contrast > best && (gray[at] & 255) < 183) {
                best = contrast;
                row = y;
            }
        }
        return row;
    }

    /** Admit a bass ledger endpoint only when the printed downstems connect to the same two rails. */
    static Component fadedBassLedgerBeam(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component head,
            Staff local, Staff owner, List<Staff> staffs, List<Component> heads) {
        float gap = local.pitchGap;
        if (!fadedBassLedgerSpace(gray, raw, width, height, head, local, owner)) return null;

        Component prior = null;
        for (Component peer : heads) {
            float dx = head.centerX() - peer.centerX(), dy = peer.centerY() - head.centerY();
            if (dx < 1.55f * gap || dx > 2.55f * gap || dy < 3.10f * gap || dy > 3.95f * gap
                    || staffForHead(labels, gray, width, height, staffs, peer) != owner
                    || !printedFilledOval(raw, width, peer, gap)) continue;
            if (prior != null) return null;
            prior = peer;
        }
        if (prior == null) return null;
        var rails = fadedDoubleRailSpan(gray, raw, width, height, prior, head, local, 4.1f);
        return rails != null
                && fadedLedgerDownshaft(labels, raw, width, prior, gap, rails.firstAt(prior.minX()))
                && fadedLedgerDownshaft(labels, raw, width, head, gap, rails.firstAt(head.minX()))
                ? prior : null;
    }

    /** Both original rails and all four shafts establish the opening values of the run. */
    static List<Component> fadedBassBeamStarts(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component end, Component penultimate, Staff local, Staff owner, List<Staff> staffs,
            List<Component> heads, MeasureRegion measure) {
        float gap = local.pitchGap;
        float left = measure.left() * width;
        Component second = precedingBassBeamHead(labels, gray, raw, width, height,
                penultimate, gap, 1.45f, 2.55f, .75f, 1.27f, left, owner, staffs, heads);
        if (second == null) return List.of();
        Component first = precedingBassBeamHead(labels, gray, raw, width, height,
                second, gap, 1.45f, 3.35f, 3.15f, 3.85f, left, owner, staffs, heads);
        if (first == null) return List.of();
        var rails = fadedDoubleRailSpan(gray, raw, width, height, first, end, local, 6f);
        if (rails == null
                || !fadedLedgerDownshaft(labels, raw, width, penultimate, gap, rails.firstAt(penultimate.minX()))
                || !fadedLedgerDownshaft(labels, raw, width, end, gap, rails.firstAt(end.minX()))
                || !fadedBassRunStartShaft(labels, gray, raw, width, first, gap, rails.firstAt(first.minX()))
                || !fadedBassRunStartShaft(labels, gray, raw, width, second, gap, rails.firstAt(second.minX())))
            return List.of();
        return List.of(first, second);
    }

    private static Component precedingBassBeamHead(byte[] labels, byte[] gray, byte[] raw, int width,
            int height, Component head, float gap, float minDx, float maxDx, float minDy, float maxDy,
            float barLeft, Staff owner, List<Staff> staffs, List<Component> heads) {
        Component prior = null;
        for (Component peer : heads) {
            float dx = head.centerX() - peer.centerX(), dy = peer.centerY() - head.centerY();
            if (peer.minX() < barLeft || dx < minDx * gap || dx > maxDx * gap || dy < minDy * gap || dy > maxDy * gap
                    || staffForHead(labels, gray, width, height, staffs, peer) != owner
                    || !printedFilledOval(raw, width, peer, gap)) continue;
            if (prior != null) return null;
            prior = peer;
        }
        return prior;
    }

    /** Close to a thick beam the paper on both sides of a genuine stem can darken. */
    private static boolean fadedBassRunStartShaft(byte[] labels, byte[] gray, byte[] raw, int width,
            Component head, float gap, float firstRailCenter) {
        int top = Math.round(head.centerY() + .58f * gap);
        int bottom = Math.round(firstRailCenter - .50f * gap);
        int flank = Math.round(.24f * gap), spread = Math.round(.17f * gap);
        if (head.minX() - spread - flank < 0 || head.minX() + spread + flank >= width
                || bottom - top < .9f * gap) return false;
        int matches = 0, semantic = 0, root = 0, tip = 0;
        int edge = Math.round(.50f * gap);
        for (int y = top; y <= bottom; y++) {
            boolean ink = false, stem = false;
            for (int x = head.minX() - spread; x <= head.minX() + spread; x++) {
                int at = y * width + x, tone = raw[at] & 255;
                if (tone + 6 > (raw[at - flank] & 255) || tone + 6 > (raw[at + flank] & 255)
                        || (gray[at] & 255) > 245) continue;
                ink = true;
                stem |= labels[at] == OmrMeasurePostProcessor.STEM_OR_REST;
            }
            if (ink) {
                matches++;
                if (y < top + edge) root++;
                if (y > bottom - edge) tip++;
            }
            if (stem) semantic++;
        }
        int length = bottom - top + 1;
        return matches >= .67f * length && semantic >= .44f * length
                && root >= .43f * edge && tip >= .29f * edge;
    }

    /** A complete downstem quartet can own one faded shaft on a recovered lower-ledger oval. */
    static boolean fadedLowerLedgerBeam(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, int step, Staff local, Staff owner,
            List<Staff> staffs, List<Component> heads, MeasureRegion measure) {
        float gap = local.pitchGap, leftBound = measure.left() * width, rightBound = measure.right() * width;
        int side = step == -4 ? 1 : -1;
        Component partner = null;
        for (var peer : heads) {
            float dx = (peer.centerX() - head.centerX()) * side, dy = (peer.centerY() - head.centerY()) * side;
            if (peer.minX() < leftBound || peer.maxX() > rightBound + .20f * gap
                    || dx < 2.68f * gap || dx > 3.48f * gap || dy < .28f * gap || dy > .62f * gap
                    || staffForHead(labels, gray, width, height, staffs, peer) != owner) continue;
            if (partner != null) return false;
            partner = peer;
        }
        if (partner == null || fadedSecondLowerLedgerStep(labels, gray, raw, width, height, partner, local, owner)
                != (step == -4 ? -5 : -4)) return false;
        Component centered = step == -4 ? head : partner, last = step == -5 ? head : partner;
        var first = precedingBassBeamHead(labels, gray, raw, width, height, centered, gap,
                1.90f, 2.75f, -.94f, -.50f, leftBound, owner, staffs, heads);
        var third = precedingBassBeamHead(labels, gray, raw, width, height, last, gap,
                1.10f, 1.77f, -1.45f, -.85f, leftBound, owner, staffs, heads);
        return first != null && third != null && first.centerX() < centered.centerX() && centered.centerX() < third.centerX()
                && fadedLowerLedgerBeamInk(labels, gray, raw, width, height, local, first, centered, third, last);
    }

    private static boolean fadedLowerLedgerBeamInk(byte[] labels, byte[] gray, byte[] raw, int width,
            int height, Staff staff, Component first, Component centered, Component third, Component last) {
        float gap = staff.pitchGap;
        var rails = fadedDoubleRailSpan(gray, raw, width, height, first, last, staff, 6.1f, -.12f, .17f);
        if (rails == null
                || !fadedLedgerDownshaft(labels, raw, width, first, gap, rails.firstAt(first.minX()))
                || !fadedLedgerDownshaft(labels, raw, width, third, gap, rails.firstAt(third.minX()))
                || !fadedLedgerDownshaft(labels, raw, width, last, gap, rails.firstAt(last.minX()))
                || !fadedLowerLedgerBeamStem(gray, raw, width, centered, gap, rails.firstAt(centered.minX())))
            return false;
        int start = first.minX(), end = last.minX(), margin = Math.round(.28f * gap), reach = Math.round(.64f * gap);
        if (start - reach < 0 || end + reach >= width) return false;
        for (int off = margin; off <= reach; off++) {
            for (int x : new int[] {start - off, end + off}) {
                int upper = Math.round(rails.firstAt(x)) * width + x;
                int lower = Math.round(rails.secondAt(x)) * width + x;
                if (Math.min(raw[upper] & 255, raw[lower] & 255) < 156
                        || Math.min(gray[upper] & 255, gray[lower] & 255) < 182)
                    return false;
            }
        }
        int thirdRail = 0, radius = Math.max(1, Math.round(.12f * gap));
        for (int x = start + margin; x <= end - margin; x++) {
            int row = Math.round(2 * rails.secondAt(x) - rails.firstAt(x));
            if (row - radius < 0 || row + radius >= height) return false;
            boolean dark = false;
            for (int y = row - radius; y <= row + radius; y++) {
                int at = y * width + x;
                if ((raw[at] & 255) < 141 && (gray[at] & 255) < 135) dark = true;
            }
            thirdRail = dark ? thirdRail + 1 : 0;
            if (thirdRail > gap * .38f) return false;
        }
        return true;
    }

    /** A missing semantic shaft span can still have a weak signed ridge to the beam. */
    private static boolean fadedLowerLedgerBeamStem(byte[] gray, byte[] raw, int width,
            Component head, float gap, float firstRail) {
        int top = head.maxY(), end = Math.round(firstRail - .32f * gap);
        int flank = Math.round(.24f * gap), radius = Math.round(.12f * gap), foot = Math.round(.29f * gap);
        if (end - top < .65f * gap || end - top > 1.75f * gap || head.minX() - radius - flank < 0
                || head.minX() + radius + flank >= width) return false;
        for (int x = head.minX() - radius; x <= head.minX() + radius; x++) {
            int seen = 0, atFoot = 0, gapRun = 0;
            for (int y = top; y <= end; y++) {
                int ix = y * width + x;
                int sourceContrast = Math.min(raw[ix - flank] & 255, raw[ix + flank] & 255) - (raw[ix] & 255);
                int preparedContrast = Math.min(gray[ix - flank] & 255, gray[ix + flank] & 255) - (gray[ix] & 255);
                if (sourceContrast >= 5 && preparedContrast >= 10) {
                    seen++;
                    gapRun = 0;
                    if (y > end - foot) atFoot++;
                } else if (++gapRun > .35f * gap) break;
            }
            if (seen >= .65f * (end - top + 1) && atFoot >= Math.max(2, Math.round(.12f * gap))) return true;
        }
        return false;
    }

    private static FadedDoubleRailSpan fadedDoubleRailSpan(byte[] gray, byte[] raw, int width, int height,
            Component first, Component last, Staff local, float bottomReach) {
        return fadedDoubleRailSpan(gray, raw, width, height, first, last, local, bottomReach, -.72f, -.28f);
    }

    private static FadedDoubleRailSpan fadedDoubleRailSpan(byte[] gray, byte[] raw, int width, int height,
            Component first, Component last, Staff local, float bottomReach, float minSlope, float maxSlope) {
        float gap = local.pitchGap;
        int margin = Math.round(.29f * gap);
        int start = first.minX() + margin, end = last.minX() - margin;
        int top = Math.round(local.pitchBottom + .12f * gap);
        int bottom = Math.round(local.pitchBottom + bottomReach * gap);
        if (start < 0 || end >= width || top < 0 || bottom >= height || end - start < gap)
            return null;
        var left = slopingDoubleRail(raw, width, start, top, bottom, gap);
        var right = slopingDoubleRail(raw, width, end, top, bottom, gap);
        if (left == null || right == null) return null;
        float span = end - start;
        float firstSlope = (right.first() - left.first()) / span;
        float secondSlope = (right.second() - left.second()) / span;
        if (firstSlope < minSlope || firstSlope > maxSlope || Math.abs(firstSlope - secondSlope) > .12f)
            return null;

        int confirmed = 0;
        for (int x = start; x <= end; x++) {
            var rails = slopingDoubleRail(raw, width, x, top, bottom, gap);
            if (rails != null && Math.abs(rails.first() - left.first() - firstSlope * (x - start)) <= .16f * gap
                    && Math.abs(rails.second() - left.second() - secondSlope * (x - start)) <= .16f * gap
                    && (gray[Math.round(rails.first()) * width + x] & 255) < 145
                    && (gray[Math.round(rails.second()) * width + x] & 255) < 145) confirmed++;
        }
        return confirmed >= (end - start + 1) * .82f
                ? new FadedDoubleRailSpan(start, left.first(), firstSlope, left.second(), secondSlope) : null;
    }

    private record FadedDoubleRailSpan(int x, float firstY, float slope, float secondY, float secondSlope) {
        float firstAt(int column) {
            return firstY + slope * (column - x);
        }

        float secondAt(int column) {
            return secondY + secondSlope * (column - x);
        }
    }

    static DoubleRail slopingDoubleRail(byte[] raw, int width, int x, int top, int bottom, float gap) {
        return slopingDoubleRail(raw, width, x, top, bottom, gap, 135, .12f);
    }

    private static DoubleRail slopingDoubleRail(byte[] raw, int width, int x, int top, int bottom,
            float gap, int threshold, float minChannel) {
        int firstEnd = -1, start = -1;
        float firstCenter = 0;
        for (int y = top; y <= bottom; y++) {
            if (y < bottom && (raw[y * width + x] & 255) < threshold) {
                if (start < 0) start = y;
                continue;
            }
            if (start < 0) continue;
            int thickness = y - start;
            if (thickness >= .47f * gap && thickness <= .96f * gap) {
                float center = (start + y - 1) * .5f;
                if (firstEnd >= 0 && start - firstEnd >= minChannel * gap
                        && start - firstEnd <= .43f * gap)
                    return new DoubleRail(firstCenter, center);
                firstCenter = center;
                firstEnd = y;
            }
            start = -1;
        }
        return null;
    }

    static boolean fadedLedgerDownshaft(byte[] labels, byte[] raw, int width, Component head,
            float gap, float firstRailCenter) {
        int top = Math.round(head.centerY() + .58f * gap);
        int bottom = Math.round(firstRailCenter - .32f * gap);
        int flank = Math.round(.24f * gap), radius = Math.round(.14f * gap);
        if (head.minX() - radius - flank < 0 || head.minX() + radius + flank >= width || top >= bottom)
            return false;
        for (int x = head.minX() - radius; x <= head.minX() + radius; x++) {
            int match = 0;
            for (int y = top; y <= bottom; y++) {
                int at = y * width + x, tone = raw[at] & 255;
                if (labels[at] == OmrMeasurePostProcessor.STEM_OR_REST
                        && tone + 16 <= (raw[at - flank] & 255)
                        && tone + 16 <= (raw[at + flank] & 255)) match++;
            }
            if (match >= (bottom - top + 1) * .63f) return true;
        }
        return false;
    }

    /** Follow the two dark rails away from a suspected corner. The paper
     * channel can close locally at a stem or in a heavy, resampled print. */
    static boolean slopingBeamPair(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            float cx, float cy, float gap, boolean atStem) {
        if (raw == gray || gray == null || raw == null || labels == null
                || raw.length != (long) w * h || gray.length != raw.length || labels.length != raw.length
                || !(gap >= 11 && gap <= 32) || cx < 6 * gap || cx + 6 * gap >= w
                || cy < (atStem ? 11 : 5) * gap || cy + 5 * gap >= h) return false;
        int x = Math.round(cx + (atStem ? .56f * gap : 0));
        int top = Math.round(cy - (atStem ? 8.6f : 2.6f) * gap);
        int bottom = Math.round(cy + (atStem ? -.75f : 2.6f) * gap);
        for (int side = -1; side <= 1; side += 2) {
            int start = 0;
            DoubleRail near = null;
            for (int i = 3; i <= 26; i++) {
                start = x + side * Math.round(i * .1f * gap);
                near = slopingDoubleRail(raw, w, start, top, bottom, gap, 110, .08f);
                if (near != null && (!atStem || cy - near.second() >= 1.6f * gap)) break;
            }
            if (near == null || atStem && cy - near.second() < 1.6f * gap) continue;
            for (int j = 40; j >= 20; j -= 2) {
                int end = x + side * Math.round(j * .1f * gap);
                var far = slopingDoubleRail(raw, w, end, Math.max(0, top - Math.round(gap)),
                        Math.min(h - 1, bottom + Math.round(gap)), gap, 110, .08f);
                if (far == null || Math.abs(end - start) < gap) continue;
                float slope = (far.first() + far.second() - near.first() - near.second()) * .5f / (end - start);
                if (Math.abs(slope) < .18f || Math.abs(slope) > .72f) continue;
                float first = near.first() + (x - start) * slope, second = near.second() + (x - start) * slope;
                if (atStem ? cy - second < 1.25f * gap || cy - second > 7.25f * gap
                        : Math.min(Math.abs(first - cy), Math.abs(second - cy)) > gap * .37f) continue;
                int length = Math.abs(x - end);
                int cores = 0, paper = 0, symbols = 0;
                for (int i = 0; i <= length; i++) {
                    int column = x + side * i;
                    float dy = i * side * slope;
                    int a = Math.round(first + dy) * w + column;
                    int b = Math.round(second + dy) * w + column;
                    int mid = Math.round((first + second) * .5f + dy) * w + column;
                    if ((raw[a] & 255) > 115 || (raw[b] & 255) > 115
                            || (gray[a] & 255) > 115 || (gray[b] & 255) > 115) continue;
                    cores++;
                    if ((raw[mid] & 255) > 100 && (gray[mid] & 255) > 80) paper++;
                    if (labels[a] == OmrMeasurePostProcessor.SYMBOL
                            && labels[b] == OmrMeasurePostProcessor.SYMBOL) symbols++;
                }
                if (cores < length * .90f || paper < length * .25f || symbols < length * .45f) continue;
                // A distant second beam can project along an inclined staff
                // rule after that beam has ended at the preceding shaft.
                if (atStem && x - start > gap
                        && ObservedStaffRuleFringe.singleUpstemEnd(labels, gray, raw, w, h, cx, cy, x, gap))
                    continue;
                if (!atStem || connectedUpstem(labels, gray, raw, w, x, cy, second, gap)) return true;
            }
        }
        return false;
    }

    private static boolean connectedUpstem(byte[] labels, byte[] gray, byte[] raw, int w, int x,
            float cy, float second, float gap) {
        int first = Math.round(second + .35f * gap), last = Math.round(cy - .35f * gap);
        int radius = Math.round(.19f * gap);
        for (int col = x - radius; col <= x + radius; col++) {
            int dark = 0, shaft = 0, blank = 0, longest = 0;
            for (int y = first; y <= last; y++) {
                int p = y * w + col;
                if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST) shaft++;
                if ((gray[p] & 255) < 190 && (raw[p] & 255) < 210) {
                    dark++;
                    blank = 0;
                } else longest = Math.max(longest, ++blank);
            }
            if (dark >= (last - first + 1) * .55f && shaft >= (last - first + 1) * .32f
                    && (longest <= gap * .60f || dark >= (last - first + 1) * .70f)) return true;
        }
        return false;
    }

    /** The opposed hooks of one terminal quarter rest can both be labelled as noteheads. */
    static List<ScoreRestEvent> recoverTerminalHookRest(
            List<ScoreRestEvent> rests, List<DetectedNote> suspects, CompactRestArbitration ownership,
            List<DetectedNote> joined, List<ScoreNoteEvent> notes, List<Component> heads,
            List<MeasureRegion> measures, byte[] ready, byte[] raw, int width, int height) {
        if (ready == raw || !sameRaster(ready, raw) || suspects.size() < 2) return rests;
        var recovered = new ArrayList<ScoreRestEvent>();
        for (var eighth : rests) {
            if (eighth.staffCount() != 2 || eighth.staffIndex() != 0
                    || eighth.durationBeats() != .5 || eighth.kind() != ScoreRestEvent.Kind.LITERAL) continue;
            var measure = measures.get(eighth.measureIndex());
            float left = measure.left() * width, span = (measure.right() - measure.left()) * width;
            float restX = left + eighth.positionInMeasure() * span;
            DetectedNote upper = null, lower = null;
            boolean priorAttack = false, ambiguous = false;
            for (var note : joined) {
                var event = note.event();
                if (event.measureIndex() != eighth.measureIndex() || event.staffIndex() != eighth.staffIndex())
                    continue;
                if (note.head().centerX() < restX) {
                    priorAttack |= event.kind() == ScoreNoteEvent.Kind.PITCHED
                            && event.beamCount() == 1
                            && attachedRawStem(ready, width, height, note.head(), note.staffGap()) != null;
                    continue;
                }
                if (!terminalHookAlias(note, suspects, ownership) || lower != null) {
                    ambiguous = true;
                    break;
                }
                if (upper == null) upper = note;
                else if (upper.head().centerY() < note.head().centerY()) lower = note;
                else {
                    lower = upper;
                    upper = note;
                }
            }
            if (ambiguous || !priorAttack || lower == null) continue;
            var a = upper.head();
            var b = lower.head();
            float gap = upper.staffGap();
            float x = (a.centerX() + b.centerX()) * .5f;
            float y = (a.centerY() + b.centerY()) * .5f;
            float dx = a.centerX() - b.centerX(), dy = b.centerY() - a.centerY();
            if (Math.abs(gap - lower.staffGap()) > gap * .1f
                    || dx < gap * .26f || dx > gap * .52f || dy < gap * .71f || dy > gap * 1.02f
                    || x - restX < gap * 1.7f || x - restX > gap * 3.0f
                    || Math.abs(y - eighth.pageY() * height) > gap * .44f
                    || measure.right() * width - x < gap * 1.3f
                    || attachedRawStem(ready, width, height, a, gap) != null
                    || attachedRawStem(ready, width, height, b, gap) != null
                    || attachedRawStem(raw, width, height, a, gap) != null
                    || attachedRawStem(raw, width, height, b, gap) != null) continue;
            int cx = Math.round(x), cy = Math.round(y);
            if (cx < gap || cx + gap >= width || cy < gap || cy + gap >= height
                    || !terminalHookContours(ready, width, cx, cy, gap, 150)
                    || !terminalHookContours(raw, width, cx, cy, gap, 185)) continue;
            joined.remove(upper);
            joined.remove(lower);
            notes.remove(upper.event());
            notes.remove(lower.event());
            heads.remove(a);
            heads.remove(b);
            recovered.add(new ScoreRestEvent(eighth.measureIndex(), (x - left) / span,
                    y / height, (b.maxY() - a.minY() + 1) / (float) height, eighth.staffIndex(), eighth.staffCount(), 1));
        }
        if (recovered.isEmpty()) return rests;
        var merged = new ArrayList<>(rests);
        merged.addAll(recovered);
        return merged;
    }

    private static boolean terminalHookAlias(
            DetectedNote note, List<DetectedNote> suspects, CompactRestArbitration ownership) {
        var event = note.event();
        var head = note.head();
        float gap = note.staffGap();
        return event.kind() == ScoreNoteEvent.Kind.PITCHED && event.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && event.stemDirection() == 0 && event.beamCount() == 0 && event.unbeamedDurationBeats() == 1
                && !event.tiedFromPrevious() && !event.crossStaffBeam() && event.articulations() == 0
                && gap >= 12 && gap <= 27 && suspects.contains(note) && ownership.mayRemove(head)
                && head.maxX() - head.minX() + 1 <= gap * .82f && head.maxY() - head.minY() + 1 <= gap * .80f;
    }

    private static boolean terminalHookContours(byte[] ink, int width, int x, int y, float gap, int cutoff) {
        float square = gap * gap;
        // The opposing outer arms flank a narrow continuous neck. The empty sides
        // of that neck distinguish a zigzag from two heads on adjacent note stems.
        return terminalHookBand(ink, width, x, y, gap, cutoff, -.63f, -.24f, -.60f, -.25f) >= square * .031f
                && terminalHookBand(ink, width, x, y, gap, cutoff, .29f, .57f, .29f, .62f) >= square * .028f
                && terminalHookBand(ink, width, x, y, gap, cutoff, -.14f, .14f, -.10f, .14f) >= square * .034f
                && terminalHookBand(ink, width, x, y, gap, cutoff, -.39f, -.19f, -.10f, .14f) <= square * .012f
                && terminalHookBand(ink, width, x, y, gap, cutoff, .24f, .48f, -.10f, .14f) <= square * .012f
                && terminalHookBand(ink, width, x, y, gap, cutoff, .05f, .43f, -.60f, -.29f) >= square * .10f
                && terminalHookBand(ink, width, x, y, gap, cutoff, -.39f, -.05f, .29f, .62f) >= square * .10f;
    }

    private static int terminalHookBand(byte[] ink, int width, int x, int y, float gap, int cutoff,
            float left, float right, float top, float bottom) {
        return grayInk(ink, width, x + Math.round(left * gap), x + Math.round(right * gap),
                y + Math.round(top * gap), y + Math.round(bottom * gap), cutoff);
    }

    static List<SixteenthRestDetector.UpperChordRest> recoverRaisedChordOwnership(
            List<ScoreRestEvent> rests, List<ScoreNoteEvent> notes, List<DetectedNote> joined,
            List<Component> heads, List<MeasureRegion> bars, List<SixteenthRestDetector.Staff> staffs,
            byte[] labels, byte[] prepared, byte[] raw, int width, int height) {
        var accepted = new ArrayList<SixteenthRestDetector.UpperChordRest>();
        for (var proof : SixteenthRestDetector.recoverUpperChordRests(
                rests, notes, bars, staffs, labels, prepared, raw, width, height)) {
            var aliases = new ArrayList<DetectedNote>();
            boolean occupied = false;
            for (var note : joined) {
                var event = note.event();
                var head = note.head();
                float gap = proof.gap();
                if (event.measureIndex() != proof.rest().measureIndex() || event.staffIndex() != 0
                        || event.staffCount() != 2 || Math.abs(head.centerX() - proof.x()) > gap * .7f
                        || head.centerY() < proof.first() || head.centerY() > proof.last()) continue;
                int[] a = attachedRawStem(prepared, width, height, head, gap, 2, 170);
                int[] b = attachedRawStem(raw, width, height, head, gap, 2, 170);
                if (event.kind() != ScoreNoteEvent.Kind.PITCHED || event.tiedFromPrevious()
                        || event.boundaryTies() != 0 || event.crossStaffBeam()
                        || (event.articulations() & NoteOrnament.GRACE) != 0
                        || head.maxX() - head.minX() + 1 > gap * .95f
                        || head.maxY() - head.minY() + 1 > gap * .93f
                        || outsideRaisedRest(a, proof) || outsideRaisedRest(b, proof)) {
                    occupied = true;
                    break;
                }
                aliases.add(note);
            }
            if (occupied || aliases.size() > 1) continue;
            accepted.add(proof);
            for (var alias : aliases) {
                joined.remove(alias);
                notes.remove(alias.event());
                heads.remove(alias.head());
            }
        }
        return accepted;
    }

    private static boolean outsideRaisedRest(int[] stem, SixteenthRestDetector.UpperChordRest proof) {
        return stem != null && (Math.abs(stem[0] - proof.x()) > proof.gap() * .72f
                || stem[1] < proof.first() - proof.gap() * .17f
                || stem[1] > proof.last() + proof.gap() * .17f);
    }

    // Reassemble rest ink before assigning silence. A flag count can come from
    // the zigzag itself when the mask splits one glyph into multiple labels.
    static void openingQuarterTurns(List<DetectedNote> joined, CompactRestArbitration ownership,
            List<ScoreRestEvent> rests, List<ScoreRestEvent> added, Map<ScoreRestEvent,ScoreRestEvent> corrected,
            List<DetectedNote> removed, byte[] ready, byte[] raw, int w, int h) {
        var bars = new HashMap<Integer,List<DetectedNote>>();
        for (var n : joined)
            if (n.event().staffCount() <= 2)
                bars.computeIfAbsent(n.event().measureIndex(), k -> new ArrayList<>()).add(n);
        for (var group : bars.values()) {
            if (group.size() < 3 || group.size() > 32) continue;
            group.sort(Comparator.comparingDouble(t -> t.head().centerX()));
            var a = group.get(0);
            int m = a.event().measureIndex();
            float g = a.staffGap();
            if (!(g >= 9 && g <= 24) || a.event().positionInMeasure() > .23f) continue;
            if (a.event().staffCount() == 1) {
                var b = group.get(1);
                var anchor = group.get(2);
                if (a.head().centerY() > b.head().centerY()) {
                    var swap = a;
                    a = b;
                    b = swap;
                }
                float x = (a.head().centerX() + b.head().centerX())*.5f;
                float y = (a.head().centerY() + b.head().centerY())*.5f;
                float dy = b.head().centerY() - a.head().centerY();
                if (removed.contains(a) || removed.contains(b) || b.event().staffStep() < 10 || a.event().staffStep() > 16
                        || dy < .85f*g || dy > 1.75f*g || Math.abs(a.head().centerX()-b.head().centerX()) > .55f*g
                        || a.event().stemDirection() != 0 || b.event().stemDirection() != 0
                        || !restTip(a,ownership) || !restTip(b,ownership)
                        || Math.abs(anchor.head().centerX()-x) > .8f*g || anchor.head().centerY()-y < 3*g
                        || anchor.event().stemDirection() > 0 || anchor.event().beamCount() != 0
                        || !StaffRestSilhouette.raisedQuarter(ready,raw,w,h,x,y,g)) continue;
                // Stem metadata may still be unset. The simultaneous downstem must
                // own the lower voice so this rest cannot delay its attack.
                int[] shaft = attachedRawStem(ready,w,h,anchor.head(),g);
                if (shaft == null || shaft[2] != 1) continue;
                removed.add(a);
                removed.add(b);
                added.add(new ScoreRestEvent(m,(a.event().positionInMeasure()+b.event().positionInMeasure())*.5f,
                        y/h,3*g/h,0,1,1));
                continue;
            }
            DetectedNote upper = null, tip = null, first = null;
            for (var n : group) {
                if (n.event().staffIndex() == 0) {
                    if (upper == null) upper = n;
                } else if (n.event().positionInMeasure() < .22f && tip == null) tip = n;
                else if (first == null) first = n;
            }
            if (upper == null || first == null || first.event().staffStep() < 3 || first.event().staffStep() > 5
                    || upper.event().positionInMeasure() > .22f || first.event().beamCount() != 0
                    || first.event().tiedFromPrevious() || first.event().crossStaffBeam()) continue;
            g = first.staffGap();
            float x = upper.head().centerX();
            float dx = first.head().centerX() - x;
            if (dx < 2.5f*g || dx > 9*g || tip != null && (!restTip(tip,ownership)
                    || Math.abs(tip.head().centerX()-x) > .8f*g || tip.event().beamCount() == 0)) continue;
            ScoreRestEvent old = null;
            for (var r : rests)
                if (r.measureIndex() == m && r.staffIndex() == 1
                        && r.positionInMeasure() < first.event().positionInMeasure()) {
                    old = r;
                    if (r.durationBeats() != .25) break;
                }
            if (old != null && (old.durationBeats() != .25
                    || corrected.containsKey(old)
                    || Math.abs(old.positionInMeasure()-upper.event().positionInMeasure()) > .04f)) continue;
            float mid = first.head().centerY() + (first.event().staffStep()-4)*.5f*g;
            var q = StaffRestSilhouette.openingQuarter(ready,raw,w,h,x,mid,g);
            if (q == null || old != null && Math.abs(q[1]-old.pageY()*h) > g || tip != null && (Math.abs(q[0]-tip.head().centerX()) > .72f*g
                    || Math.abs(q[1]-tip.head().centerY()) > 1.3f*g)) continue;
            if (tip != null) {
                if (removed.contains(tip)) continue;
                removed.add(tip);
            }
            float pos = upper.event().positionInMeasure() + (q[0]-x)/dx
                    * (first.event().positionInMeasure()-upper.event().positionInMeasure());
            var rest = new ScoreRestEvent(m,pos,q[1]/h,3*q[2]/h,1,2,1);
            added.add(rest);
            if (old != null) corrected.put(old,rest);
        }
    }

    private static boolean restTip(DetectedNote note, CompactRestArbitration ownership) {
        var n = note.event();
        return ownership.mayRemove(note.head()) && note.head().area() < .78f*note.staffGap()*note.staffGap()
                && !n.tiedFromPrevious() && !n.crossStaffBeam() && n.augmentationDots() == 0
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && n.articulations() == 0
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
    }

    /** A downstem can cross the short left edge of several independently printed ledgers. */
    private static boolean shaftCrossedUpperLedgerRules(
            byte[] gray, int width, int height, Component head, Staff staff) {
        float gap = staff.pitchGap;
        float top = staff.pitchBottom - 4 * gap;
        float distance = (top - head.centerY()) / gap;
        if (distance < 3.8f || distance > 4.4f
                || !OpposedBeamEvidence.filledBeamEndpointCore(gray, width, height, head, gap)) return false;
        int[] stem = attachedRawStem(gray, width, height, head, gap, 2, 170);
        if (stem == null || stem[2] != 1 || stem[1] < top + gap * 1.5f
                || Math.abs(stem[0] - head.minX()) > gap * .2f) return false;
        int left = stem[0] + Math.max(1, Math.round(gap * .28f));
        int right = Math.round(head.centerX() + gap * .72f);
        if (left < 0 || right >= width || right - left < gap) return false;
        int tolerance = Math.max(1, Math.round(gap * .17f));
        for (int rule = 1; rule <= 3; rule++) {
            int center = Math.round(top - rule * gap);
            boolean found = false;
            for (int y = Math.max(1, center - tolerance);
                    y <= Math.min(height - 2, center + tolerance); y++) {
                if ((gray[y * width + stem[0]] & 255) >= 170
                        || !UpperLedgerChains.shortLedgerRule(gray, width, y, head, gap)) continue;
                int run = 0;
                for (int x = left; x <= right; x++) {
                    if ((gray[y * width + x] & 255) < 165
                            && ShadedLedgerRule.thin(gray, width, height, x, y, gap)) run++;
                }
                if (run >= (right - left + 1) * .85f) {
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    }

    /** An upper filled chord head can share a shaft through several short ledgers. */
    private static boolean upperLedgerChord(
            byte[] gray, int width, int height, Component head, Staff staff, List<Component> heads) {
        float gap = staff.pitchGap;
        if (gray == null || staff.top - head.centerY() < gap * 3
                || !OpposedBeamEvidence.filledBeamEndpointCore(gray, width, height, head, gap)) return false;
        int[] shaft = attachedRawStem(gray, width, height, head, gap, 2, 170);
        if (shaft == null || shaft[2] != 1 || shaft[1] < staff.top + gap * 2) return false;
        boolean lowerOwner = false;
        for (Component lower : heads) {
            if (lower.centerY() - head.centerY() < gap * 2.7f
                    || lower.centerY() - head.centerY() > gap * 5.2f
                    || Math.abs(lower.centerX() - head.centerX()) > gap * .36f
                    || !OpposedBeamEvidence.filledBeamEndpointCore(gray, width, height, lower, gap)) continue;
            if (shaft[0] >= lower.minX() - 2 && shaft[0] <= lower.minX() + gap * .35f
                    && shaft[1] >= lower.maxY() + gap * 1.8f) {
                lowerOwner = true;
                break;
            }
        }
        if (!lowerOwner) return false;
        int cx = Math.round(head.centerX());
        int from = Math.max(0, cx - Math.round(gap * .65f));
        int to = Math.min(width - 1, cx + Math.round(gap * .65f));
        int rules = 0;
        for (int step = 1; staff.top - gap * step > head.centerY() + gap * .35f; step++) {
            int line = Math.round(staff.top - gap * step);
            boolean found = false;
            int tolerance = Math.round(gap * .25f);
            for (int y = Math.max(0, line - tolerance);
                    y <= Math.min(height - 1, line + tolerance); y++) {
                if (!UpperLedgerChains.shortLedgerRule(gray, width, y, head, gap)
                        || !ShadedLedgerRule.thin(gray, width, height, to, y, gap)) continue;
                int ink = 0;
                for (int x = from; x <= to; x++) if ((gray[y * width + x] & 255) < 165) ink++;
                if (ink >= (to - from + 1) * .9f) {
                    found = true;
                    break;
                }
            }
            if (found) rules++;
        }
        return rules >= 2;
    }

    /** Short paired ledger stripes can survive even when a faded downstem stops at the head. */
    static int fadedSecondLowerLedgerStep(byte[] labels, byte[] prepared, byte[] raw,
            int width, int height, Component head, Staff local, Staff owner) {
        float gap = local.pitchGap;
        float below = (head.centerY() - local.pitchBottom) / gap;
        if (owner.count == 1 && below >= 2.25f && below <= 2.86f
                && LedgerPitchCorrection.lowerLedgerBeamEnd(prepared, raw, width, height, head, gap)) return -5;
        if (owner.count != 2 || owner.index != 0 || !sameRaster(prepared, raw)
                || gap < 12 || gap > 24 || below < 2.30f || below > 3.10f
                || !printedFilledOval(raw, width, head, gap)
                || !printedFilledOval(prepared, width, head, gap)) return 0;

        int[] sourceRows = LedgerPitchCorrection.fadedLowerLedgerRows(raw, width, height, Math.round(head.centerX()), local.pitchBottom, gap, 153);
        int[] preparedRows = LedgerPitchCorrection.fadedLowerLedgerRows(prepared, width, height, Math.round(head.centerX()), local.pitchBottom, gap, 169);
        if (sourceRows == null || preparedRows == null
                || Math.abs(sourceRows[0] - preparedRows[0]) > gap * .11f
                || Math.abs(sourceRows[1] - preparedRows[1]) > gap * .11f
                || !fadedLowerLedgerShaft(labels, prepared, raw, width, height, head, gap))
            return 0;
        float offset = (head.centerY() - sourceRows[1]) / gap;
        if (Math.abs(offset) <= .22f) return -4;
        return offset >= .61f && offset <= .87f ? -5 : 0;
    }

    private static boolean fadedLowerLedgerShaft(byte[] labels, byte[] prepared, byte[] raw,
            int width, int height, Component head, float gap) {
        int reach = Math.round(.70f * gap), flank = Math.round(.24f * gap);
        int radius = Math.round(.15f * gap);
        if (head.maxY() + reach >= height || head.minX() - radius - flank < 0
                || head.minX() + radius + flank >= width) return false;
        for (int x = head.minX() - radius; x <= head.minX() + radius; x++) {
            int hits = 0, early = 0;
            for (int off = 0; off <= reach; off++) {
                int at = (head.maxY() + off) * width + x, tone = raw[at] & 255;
                int enhanced = prepared[at] & 255;
                if (labels[at] == OmrMeasurePostProcessor.STEM_OR_REST
                        && Math.min(prepared[at - flank] & 255, prepared[at + flank] & 255) - enhanced >= 12
                        && Math.min(raw[at - flank] & 255, raw[at + flank] & 255) - tone >= 11) {
                    hits++;
                    if (off <= .37f * gap) early++;
                }
            }
            if (hits >= .23f * gap && early >= .16f * gap) return true;
        }
        return false;
    }
}
