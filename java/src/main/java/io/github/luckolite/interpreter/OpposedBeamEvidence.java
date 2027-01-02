// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.BeamCountEvidence.continuousBeamRail;
import static io.github.luckolite.interpreter.DetachedDotEvidence.twoSharedBeamRails;
import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.PrintedNoteValues.completeHeadMembers;
import static io.github.luckolite.interpreter.SingleShaftChords.directionalVoiceShaft;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

final class OpposedBeamEvidence {
    private OpposedBeamEvidence() {}

    /** A full grand-staff barline is not a head's longer opposed shaft. */
    static int barlineOpposedDoubleBeamCount(
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff owner,
            Staff frame,
            List<Staff> staffs,
            List<Component> heads,
            MeasureRegion measure,
            int count,
            RawCourtesyBudget budget) {
        float gap = frame.gap;
        if (count >= 2
                || gray == null
                || width <= 0
                || height <= 0
                || gray.length != (long) width * height
                || owner.count < 2
                || heads == null
                || !Float.isFinite(gap)
                || gap < 8
                || gap > 48
                || Math.min(
                                Math.abs(head.centerY() - frame.top),
                                Math.abs(head.centerY() - frame.bottom))
                        > gap * 1.2f
                || head.maxX() - head.minX() + 1 < gap * 1.05f
                || head.maxX() - head.minX() + 1 > gap * 1.8f
                || head.maxY() - head.minY() + 1 < gap * .7f
                || head.maxY() - head.minY() + 1 > gap * 1.3f
                || (long) (head.maxX() - head.minX() + 1) * (head.maxY() - head.minY() + 1) > 4096
                || head.area() < gap * gap * .8f
                || budget == null
                || !prepayBarlineProof(budget, 256L + heads.size(), 0)) return count;
        // Preserve the existing opposed-voice choice: an aligned neighbouring head
        // makes this additional acquisition ambiguous even before shaft interpretation.
        for (Component other : heads) {
            float dy = Math.abs(other.centerY() - head.centerY());
            if (other != head
                    && dy >= gap * .75f
                    && dy <= gap * 1.3f
                    && Math.abs(other.centerX() - head.centerX()) <= gap * .3f) return count;
        }
        boolean axisCandidate = false;
        int radius = Math.max(2, Math.round(gap * .3f));
        for (int edge : new int[] {head.minX(), head.maxX()})
            for (int x = Math.max(1, edge - radius); x <= Math.min(width - 2, edge + radius); x++) {
                boolean ink = true;
                for (int line = 0; line < 4; line++) {
                    int y = Math.round(frame.top + (line + .5f) * gap);
                    if (y < 0 || y >= height || (gray[y * width + x] & 255) >= 165) {
                        ink = false;
                        break;
                    }
                }
                if (ink) axisCandidate = true;
            }
        if (!axisCandidate
                || !prepayBarlineProof(budget, (long) Math.ceil(8192 + 256 * gap * gap), 4096))
            return count;
        int[] competing = StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap);
        if (competing == null
                || Math.abs(competing[1] - head.centerY()) <= gap * 5.5f
                || !printedFilledOval(gray, width, head, gap)) return count;
        int direction = -competing[2];
        int[] own = directionalVoiceShaft(gray, width, height, head, gap, direction);
        if (own == null || Math.abs(own[1] - head.centerY()) > gap * 5.5f) return count;
        if (!prepayBarlineProof(budget, staffs.size(), 0)) return count;
        float systemTop = Float.POSITIVE_INFINITY, systemBottom = Float.NEGATIVE_INFINITY;
        int found = 0;
        for (Staff other : staffs) {
            if (other.count != owner.count
                    || other.top < measure.top() * height - gap * .5f
                    || other.bottom > measure.bottom() * height + gap * .5f
                    || Math.abs(other.gap - gap) > gap * .2f) continue;
            systemTop = Math.min(systemTop, other.top);
            systemBottom = Math.max(systemBottom, other.bottom);
            found++;
        }
        if (found != owner.count
                || found < 2
                || systemBottom - systemTop > gap * 22
                || systemBottom - systemTop < gap * 6) return count;
        int bar = -1, barRadius = Math.max(1, Math.round(gap * .22f));
        int firstColumn = Math.max(1, competing[0] - barRadius),
                lastColumn = Math.min(width - 2, competing[0] + barRadius);
        int firstRow = Math.max(0, Math.round(systemTop)),
                lastRow = Math.min(height - 1, Math.round(systemBottom));
        int barColumns = Math.max(0, lastColumn - firstColumn + 1),
                barRows = Math.max(0, lastRow - firstRow + 1);
        if (barColumns == 0 || barRows == 0) return count;
        long oldBarWork = (long) Math.ceil(4096 + 128 * gap * gap) + heads.size();
        long explicitBarWork = 256L + barColumns * (barRows + (long) heads.size());
        if (!prepayBarlineProof(budget, Math.max(oldBarWork, explicitBarWork), 4096)) return count;
        for (int x = firstColumn; x <= lastColumn; x++) {
            if (competing[2] < 0 ? x < head.maxX() + 2 : x > head.minX() - 2) continue;
            if (x < measure.left() * width - gap || x > measure.right() * width + gap) continue;
            int hits = 0, total = 0, blank = 0, longest = 0;
            for (int y = firstRow; y <= lastRow; y++) {
                total++;
                if ((gray[y * width + x] & 255) < 165) {
                    hits++;
                    blank = 0;
                } else {
                    blank++;
                    longest = Math.max(longest, blank);
                }
            }
            if (hits < total * .94f || longest > 1) continue;
            boolean otherHead = false;
            for (Component h : heads)
                if (h != head
                        && h.area() >= gap * gap * .5f
                        && x >= h.minX()
                        && x <= h.maxX()
                        && h.centerY() >= systemTop - gap * .5f
                        && h.centerY() <= systemBottom + gap * .5f) {
                    otherHead = true;
                    break;
                }
            if (!otherHead) {
                bar = x;
                break;
            }
        }
        if (bar < 0) return count;
        for (Component peer : heads) {
            if (!prepayBarlineProof(budget, 1, 0)) return count;
            float dx = peer.centerX() - head.centerX();
            if (peer == head
                    || dx * (bar - head.centerX()) >= 0
                    || Math.abs(dx) < gap * .95f
                    || Math.abs(dx) > gap * 3
                    || Math.abs(peer.centerY() - head.centerY()) > gap * 2
                    || peer.maxX() - peer.minX() + 1 < gap * 1.05f
                    || peer.maxX() - peer.minX() + 1 > gap * 1.8f
                    || peer.maxY() - peer.minY() + 1 < gap * .7f
                    || peer.maxY() - peer.minY() + 1 > gap * 1.3f
                    || (long) (peer.maxX() - peer.minX() + 1) * (peer.maxY() - peer.minY() + 1) > 4096
                    || peer.area() < gap * gap * .8f) continue;
            if (!prepayBarlineProof(
                    budget,
                    (long) Math.ceil(8192 + 512 * gap * gap),
                    (long) Math.ceil(8192 + 64 * gap * gap))) return count;
            if (!printedFilledOval(gray, width, peer, gap)) continue;
            int[] pair = directionalVoiceShaft(gray, width, height, peer, gap, direction);
            if (pair == null || Math.abs(pair[1] - peer.centerY()) > gap * 8) continue;
            if (PairedGraceBeamInk.countPrintedSize(
                            gray, width, height, own, pair, gap, frame.top, frame.pitchTrack)
                    == 2) return 2;
        }
        return count;
    }

    /** Refusing this optional proof must not exhaust later legacy raw paths. */
    private static boolean prepayBarlineProof(RawCourtesyBudget budget, long work, long bytes) {
        return budget != null
                && !budget.exhausted
                && work >= 0
                && bytes >= 0
                && work <= budget.workLimit - budget.workUsed
                && bytes <= budget.byteLimit - budget.bytesUsed
                && budget.prepay(work, bytes);
    }

    /** Written beam recovery only; no head admission or performance voice is changed. */
    /** A filled treble head may own a long stem ending on a bass-staff arpeggio beam. */
    static boolean longDownstemSingleBeam(
            byte[] gray, int width, int height, Component head, Staff staff,
            List<Staff> staffs, List<Component> heads) {
        if (gray == null || staff.count != 2 || staff.index != 0) return false;
        int next = staffs.indexOf(staff) + 1;
        if (next <= 0 || next >= staffs.size()) return false;
        Staff lower = staffs.get(next);
        float gap = staff.pitchGap;
        if (lower.index != 1 || lower.count != 2 || gap < 8
                || lower.top - head.centerY() <= gap * 5.5f
                || lower.top - head.centerY() >= gap * 12
                || !printedFilledOval(gray, width, head, gap)) return false;
        int blank = Math.max(1, Math.round(gap * .12f));
        int[] end = StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap, blank, 170, 16);
        if (end == null || end[2] != 1 || end[1] - head.centerY() < gap * 12
                || end[1] < lower.bottom + gap * .5f || end[1] > lower.bottom + gap * 4.5f) return false;
        Component previous = null;
        for (Component other : heads) {
            float dx = head.centerX() - other.centerX();
            if (dx < gap * 2 || dx > gap * 6
                    || Math.abs(other.centerY() - head.centerY()) > gap * 2.5f) continue;
            if (previous == null || other.centerX() > previous.centerX()) previous = other;
        }
        if (previous == null || !printedFilledOval(gray, width, previous, gap)) return false;
        int[] start = StemAttachmentEvidence.attachedRawStem(gray, width, height, previous, gap, blank, 170, 16);
        return start != null && start[2] == 1
                && start[1] >= lower.bottom + gap * .5f && start[1] <= lower.bottom + gap * 4.5f
                && StemOwnedBeamTip.matches(gray, width, height, start, end,
                        end[0], end[1], 1, 1, 1, gap);
    }

    /** A long stem can end at a sloped primary beam hidden by a printed staff rule. */
    /**
     * An interior stem in an open-spaced beam group may meet the rail where it crosses a
     * staff rule. Require a continuous dark symbol band to independently owned beams on
     * both sides before recovering an eighth.
     */
    static boolean wideInteriorSingleBeam(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff,
            List<Component> heads, int staffCount, MeasureRegion measure) {
        float gap = staff.gap;
        if (gray == null || gap < 8 || !filledBeamEndpointCore(gray, width, height, head, gap))
            return false;
        int[] stem = StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap);
        if (stem == null || Math.abs(stem[1] - head.centerY()) < gap * 2.6f) return false;
        int root = stem[1] - stem[2] * Math.max(1, Math.round(gap * .13f));
        int shoulder = Math.round(gap * .8f);
        if (!RawBeamShapeEvidence.darkSymbolBand(labels, gray, width, height, stem[0] - shoulder, root, gap)
                || !RawBeamShapeEvidence.darkSymbolBand(labels, gray, width, height, stem[0] + shoulder, root, gap))
            return false;
        boolean left = false, right = false;
        for (Component peer : heads) {
            float dx = peer.centerX() - head.centerX();
            if (Math.abs(dx) < gap * 2.8f || Math.abs(dx) > gap * 8
                    || (dx < 0 ? left : right)
                    || Math.abs(peer.centerY() - head.centerY()) > gap * 1.5f
                    || peer.centerX() < measure.left() * width
                    || peer.centerX() > measure.right() * width
                    || !filledBeamEndpointCore(gray, width, height, peer, gap)) continue;
            int[] other = directionalVoiceShaft(gray, width, height, peer, gap, stem[2]);
            if (!DisplacedChordAlignment.parallelEighthRail(gray, width, height, stem, other, gap)
                    || !RawBeamShapeEvidence.fullSingleBeamSymbolBand(labels, gray, width, height, stem, other, gap)
                    || BeamCountEvidence.detectBeamCount(labels, gray, width, height, peer, staff, heads, staffCount)
                            != 1) continue;
            if (dx < 0) left = true;
            else right = true;
            if (left && right) return true;
        }
        return false;
    }

    /** A distant upper head can share the long downstem of a beamed lower chord member. */
    static boolean sharedLongChordBeam(byte[] labels, byte[] gray, byte[] raw, int width,
            int height, Component head, float gap, List<Component> heads, MeasureRegion measure) {
        if (gray == raw || !RasterEvidence.sameRaster(gray, raw) || gap < 12 || gap > 28) return false;
        float right = measure.right() * width;
        Component lower = null;
        for (Component peer : heads) {
            float below = peer.centerY() - head.centerY();
            if (Math.abs(peer.centerX() - head.centerX()) > .15f * gap
                    || Math.abs(peer.minX() - head.minX()) > .22f * gap
                    || below < 1.65f * gap || below > 3.15f * gap) continue;
            if (lower != null) return false;
            lower = peer;
        }
        if (lower == null || !printedFilledOval(gray, width, head, gap)
                || !printedFilledOval(raw, width, head, gap)
                || !printedFilledOval(gray, width, lower, gap)
                || !printedFilledOval(raw, width, lower, gap)) return false;
        int blanks = Math.max(2, Math.round(gap * .21f));
        int[] own = attachedRawStem(gray, width, height, head, gap, blanks, 180);
        int[] original = attachedRawStem(raw, width, height, head, gap, blanks, 180);
        if (!matchingDownshaft(own, original, gap) || own[2] != 1 || original[2] != 1
                || own[1] - head.centerY() < 3.9f * gap || own[1] - head.centerY() > 5.4f * gap
                || own[1] - lower.centerY() < 1.7f * gap || own[1] - lower.centerY() > 3.1f * gap
                || Math.abs(own[0] - lower.minX()) > .19f * gap
                || Math.abs(original[0] - lower.minX()) > .19f * gap) return false;
        for (Component peer : heads) {
            float advance = peer.centerX() - head.centerX();
            if (advance < 1.85f * gap || advance > 3.75f * gap || peer.centerX() > right
                    || Math.abs(peer.centerY() - lower.centerY()) > 1.2f * gap
                    || !printedFilledOval(gray, width, peer, gap)
                    || !printedFilledOval(raw, width, peer, gap)) continue;
            int[] end = attachedRawStem(gray, width, height, peer, gap, blanks, 180);
            int[] rawEnd = attachedRawStem(raw, width, height, peer, gap, blanks, 180);
            if (matchingDownshaft(end, rawEnd, gap) && end[2] == 1 && rawEnd[2] == 1
                    && isolatedInclinedSingleRail(labels, gray, width, height, own, end, gap)
                    && isolatedInclinedSingleRail(labels, raw, width, height, original, rawEnd, gap))
                return true;
        }
        return false;
    }

    static boolean longSameStaffBeamEndpoint(
            byte[] gray, int width, int height, Component head, Staff staff,
            List<Component> heads, MeasureRegion measure) {
        float gap = staff.gap;
        if (gray == null || gap < 8 || !filledBeamEndpointCore(gray, width, height, head, gap))
            return false;
        int[] own = attachedRawStem(gray, width, height, head, gap, 2, 170);
        if (own == null || Math.abs(own[1] - head.centerY()) < gap * 3.7f) return false;
        for (Component peer : heads) {
            float separation = Math.abs(peer.centerX() - head.centerX());
            if (separation < gap * 2 || separation > gap * 4
                    || Math.abs(peer.centerY() - head.centerY()) > gap * 1.5f
                    || peer.centerX() < measure.left() * width
                    || peer.centerX() > measure.right() * width
                    || !filledBeamEndpointCore(gray, width, height, peer, gap)) continue;
            int[] other = attachedRawStem(gray, width, height, peer, gap, 2, 170);
            if (other == null || other[2] != own[2]
                    || Math.abs(other[1] - peer.centerY()) < gap * 3.4f) continue;
            if (RawBeamShapeEvidence.completeSlopedBeam(gray, width, height, own, other, gap)) return true;
        }
        return false;
    }

    /** A rising single beam may overlap the bottom rule without becoming that rule. */
    static boolean gradualBeamCrossingBottomRule(
            byte[] gray, byte[] raw, int width, int height, Component head,
            Staff staff, List<Component> heads, MeasureRegion measure) {
        float gap = staff.gap;
        if (!RasterEvidence.sameRaster(gray, raw) || gap < 11 || gap > 25
                || head.centerY() > staff.bottom - gap * 1.5f
                || head.centerY() < staff.bottom - gap * 3.2f
                || !filledBeamEndpointCore(gray, width, height, head, gap)
                || !filledBeamEndpointCore(raw, width, height, head, gap)) return false;
        int[] own = directionalVoiceShaft(gray, width, height, head, gap, 1);
        if (own == null || own[1] <= staff.bottom + gap * .3f
                || own[1] > staff.bottom + gap * .72f
                || !matchingDownshaft(own, directionalVoiceShaft(raw, width, height, head, gap, 1), gap))
            return false;
        for (Component peer : heads) {
            float advance = peer.centerX() - head.centerX();
            float step = head.centerY() - peer.centerY();
            if (advance < gap * 3.6f || advance > gap * 5.3f || step < gap * .6f
                    || step > gap * 1.4f || peer.centerX() > measure.right() * width
                    || !filledBeamEndpointCore(gray, width, height, peer, gap)
                    || !filledBeamEndpointCore(raw, width, height, peer, gap)) continue;
            int[] end = directionalVoiceShaft(gray, width, height, peer, gap, 1);
            if (end == null || Math.abs(end[1] - staff.bottom) > gap * .24f
                    || !matchingDownshaft(end, directionalVoiceShaft(raw, width, height, peer, gap, 1), gap))
                continue;
            float slope = (end[1] - own[1]) / (float) (end[0] - own[0]);
            if (slope < -.20f || slope > -.075f) continue;
            if (bottomRuleBeamBody(gray, raw, width, height, own, end, gap, slope)) return true;
        }
        return false;
    }

    private static boolean bottomRuleBeamBody(
            byte[] gray, byte[] raw, int width, int height, int[] left, int[] right,
            float gap, float slope) {
        var ink = new BeamBodyInk(gray, raw, width, 145, 145);
        int margin = Math.round(gap * .25f);
        int from = left[0] + margin, to = right[0] - margin;
        int center = left[1] - Math.round(gap * .24f);
        int core = Math.round(gap * .14f);
        int search = Math.round(gap * 1.43f);
        if (left[1] >= height || right[1] - search < 0) return false;
        for (int y = center - core; y <= center + core; y++)
            if (!BeamBandEvidence.continuousBeamBodySegment(ink, from, to, left[0], y, slope)) return false;
        // An extra rail at this end must leave a complete body over at least the first
        // staff gap. Both full secondary beams and shorter hooks disqualify the rescue.
        int hookEnd = Math.min(to, left[0] + Math.round(gap * 1.15f));
        for (int y = left[1] - search; y <= left[1] - Math.round(gap * .72f); y++) {
            if (BeamBandEvidence.continuousBeamBodySegment(ink, from, hookEnd, left[0], y, slope)
                    && BeamBandEvidence.continuousBeamBodySegment(ink, from, hookEnd, left[0], y + 2, slope))
                return false;
        }
        return true;
    }

    /** Recover a single rail where a slightly inclined long downstem defeats the vertical scan. */
    static boolean inclinedLedgerSingleBeam(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, Staff owner, Staff local, List<Staff> staffs,
            List<Component> heads, MeasureRegion measure) {
        boolean solo = owner.count == 1;
        // Use the parent staff scale for a wide beam whose two ends have different local pitch fits.
        float gap = solo ? owner.gap : local.gap;
        if (gray == null || raw == null || gap < 10 || gap > 34
                || solo && (gray == raw || measure.right() * width - head.centerX() > gap * 5.4f)
                || head.centerY() > local.top - gap * (solo ? 1.1f : 1.65f)
                || (solo ? !FilledSparseBeamHead.completeInterior(
                                gray, width, height, head.centerX(), head.centerY(), gap)
                            || !FilledSparseBeamHead.completeInterior(
                                raw, width, height, head.centerX(), head.centerY(), gap)
                        : !filledBeamEndpointCore(gray, width, height, head, gap)
                            || !filledBeamEndpointCore(raw, width, height, head, gap))) return false;
        int[] stem = slightlyInclinedDownshaft(gray, width, height, head, gap);
        int[] original = raw == gray ? stem : slightlyInclinedDownshaft(raw, width, height, head, gap);
        if (!matchingDownshaft(stem, original, gap)
                || stem[1] < local.bottom - gap * 1.35f
                || stem[1] > local.bottom + gap * 2.2f) return false;
        if (solo) {
            int shoulder = stem[0] + Math.round(gap * .7f);
            int root = stem[1] - Math.round(gap * .13f);
            if (RawBeamShapeEvidence.darkSymbolBand(labels, gray, width, height, shoulder, root, gap)
                    || RawBeamShapeEvidence.darkSymbolBand(labels, raw, width, height, shoulder, root, gap)) return false;
        }
        for (Component peer : heads) {
            float dx = head.centerX() - peer.centerX();
            float below = peer.centerY() - head.centerY();
            if ((solo ? dx < gap * 3.5f || dx > gap * 7 || below < gap * 2 || below > gap * 4.4f
                            : Math.abs(dx) < gap * 1.5f || Math.abs(dx) > gap * 3.5f)
                    || peer.centerX() < measure.left() * width || peer.centerX() > measure.right() * width
                    || StaffHeadAssignment.staffForHead(labels, gray, width, height, staffs, peer) != owner
                    || !filledBeamEndpointCore(gray, width, height, peer, gap)
                    || !filledBeamEndpointCore(raw, width, height, peer, gap)) continue;
            int[] other = slightlyInclinedDownshaft(gray, width, height, peer, gap);
            int[] rawOther = raw == gray ? other : slightlyInclinedDownshaft(raw, width, height, peer, gap);
            if (matchingDownshaft(other, rawOther, gap)
                    && isolatedInclinedSingleRail(labels, gray, width, height, stem, other, gap)
                    && (raw == gray || isolatedInclinedSingleRail(
                            labels, raw, width, height, original, rawOther, gap))) return true;
        }
        return false;
    }

    /** A leaning opening shaft can join a single rail that gains a secondary rail at its middle head. */
    static boolean inclinedOpeningEighth(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, float gap, List<Component> heads, MeasureRegion measure) {
        float start = measure.left() * width, inset = head.centerX() - start;
        if (gray == null || raw == null || gray == raw || gray.length != raw.length
                || gap < 11 || gap > 22 || inset < gap * 1.5f || inset > gap * 3.4f) return false;
        Component middle = null, third = null;
        for (var candidate : heads) {
            float dx = candidate.centerX() - head.centerX();
            if (dx <= 0 && candidate != head && candidate.centerX() >= start
                    && Math.abs(candidate.centerY() - head.centerY()) <= 3 * gap) return false;
            if (dx <= gap * .5f || dx > gap * 16 || candidate.centerX() > measure.right() * width
                    || Math.abs(candidate.centerY() - head.centerY()) > 2 * gap) continue;
            if (middle == null || candidate.centerX() < middle.centerX()) {
                third = middle;
                middle = candidate;
            } else if (third == null || candidate.centerX() < third.centerX()) {
                third = candidate;
            }
        }
        if (middle == null || third == null) return false;
        float advance = middle.centerX() - head.centerX(), next = third.centerX() - middle.centerX();
        if (advance < gap * 3.5f || advance > gap * 7.6f
                || Math.abs(next - advance) > gap * .65f || Math.abs(third.centerY() - middle.centerY()) > gap * 1.2f)
            return false;
        for (var endpoint : List.of(head, middle, third))
            if (!FilledSparseBeamHead.completeInterior(gray, width, height, endpoint.centerX(), endpoint.centerY(), gap)
                    || !FilledSparseBeamHead.completeInterior(raw, width, height, endpoint.centerX(), endpoint.centerY(), gap))
                return false;
        int[] a = openingLeaningDownshaft(gray, width, height, head, gap);
        int[] rawA = openingLeaningDownshaft(raw, width, height, head, gap);
        int[] b = slightlyInclinedDownshaft(gray, width, height, middle, gap);
        int[] rawB = slightlyInclinedDownshaft(raw, width, height, middle, gap);
        int[] c = slightlyInclinedDownshaft(gray, width, height, third, gap);
        int[] rawC = slightlyInclinedDownshaft(raw, width, height, third, gap);
        return matchingDownshaft(a, rawA, gap) && matchingDownshaft(b, rawB, gap) && matchingDownshaft(c, rawC, gap)
                && a[0] < b[0] && b[0] < c[0] && Math.abs(a[1] - b[1]) <= gap * .65f
                && RawBeamShapeEvidence.fullSingleBeamSymbolBand(labels, gray, width, height, a, b, gap)
                && RawBeamShapeEvidence.fullSingleBeamSymbolBand(labels, raw, width, height, rawA, rawB, gap)
                && StemOwnedBeamTip.terminalWideSingleBeam(gray, width, height, a, b, gap)
                && StemOwnedBeamTip.terminalWideSingleBeam(raw, width, height, rawA, rawB, gap)
                && !twoSharedBeamRails(gray, width, height, a, b, gap, 1.45f)
                && !twoSharedBeamRails(raw, width, height, rawA, rawB, gap, 1.45f)
                && twoSharedBeamRails(gray, width, height, b, c, gap, 1.45f)
                && twoSharedBeamRails(raw, width, height, rawB, rawC, gap, 1.45f);
    }

    private static int[] openingLeaningDownshaft(byte[] ink, int width, int height, Component head, float gap) {
        int[] best = null;
        int bestNarrow = 0;
        int start = Math.round(head.centerY()), limit = Math.min(height - 2, start + Math.round(gap * 5.0f));
        int guard = Math.max(3, Math.round(gap * .35f));
        for (int x0 = head.minX() - 1; x0 <= head.minX() + Math.round(gap * .35f); x0++) {
            for (int slope = -9; slope <= -4; slope++) {
                int end = start, endX = x0, misses = 0, narrow = 0;
                for (int y = start; y <= limit; y++) {
                    int x = x0 + Math.round((y - start) * slope * .025f);
                    if (x - guard < 0 || x + guard >= width) break;
                    int at = y * width + x;
                    if ((ink[at] & 255) >= 160 && (ink[at - 1] & 255) >= 160 && (ink[at + 1] & 255) >= 160) {
                        if (++misses > 1) break;
                        continue;
                    }
                    misses = 0;
                    end = y;
                    endX = x;
                    if (y > head.maxY() && (ink[at - guard] & 255) >= 165 && (ink[at + guard] & 255) >= 165)
                        narrow += (ink[at] & 255) < 145 ? 2 : 0;
                }
                float drop = end - head.centerY();
                if (drop < gap * 3.1f || drop > gap * 4.6f || narrow < drop * .64f) continue;
                if (best == null || end > best[1] || end == best[1] && narrow > bestNarrow) {
                    best = new int[]{endX, end, 1};
                    bestNarrow = narrow;
                }
            }
        }
        return best;
    }

    /** An isolated terminal rail can nearly share a rule under two equally high ledger heads. */
    static boolean terminalLedgerEighthPair(byte[] labels, byte[] gray, byte[] raw, int width,
            int height, Component head, Staff staff, List<Component> heads, MeasureRegion measure) {
        float gap = staff.gap, boundary = measure.right() * width;
        if (gray == null || raw == null || raw == gray || raw.length != gray.length
                || gap < 10 || gap > 24 || boundary - head.centerX() < 3 * gap
                || boundary - head.centerX() > 16 * gap) return false;
        Component previous = null, last = null;
        for (var candidate : heads) {
            if (candidate.centerX() < Math.max(measure.left() * width, boundary - 17 * gap)
                    || candidate.centerX() >= boundary
                    || Math.abs(candidate.centerY() - head.centerY()) > 1.5f * gap) continue;
            if (last == null || candidate.centerX() > last.centerX()) {
                previous = last;
                last = candidate;
            } else if (previous == null || candidate.centerX() > previous.centerX()) {
                previous = candidate;
            }
        }
        if (previous == null || last == null || head != previous && head != last) return false;
        float advance = last.centerX() - previous.centerX(), clearance = boundary - last.centerX();
        if (advance < gap * 3.5f || advance > gap * 7.8f
                || clearance < advance * .65f || clearance > advance * 1.25f
                || Math.abs(last.centerY() - previous.centerY()) > gap * 1.05f) return false;
        for (var endpoint : List.of(previous, last)) {
            if (!FilledSparseBeamHead.completeInterior(gray, width, height, endpoint.centerX(), endpoint.centerY(), gap)
                    || !FilledSparseBeamHead.completeInterior(raw, width, height, endpoint.centerX(), endpoint.centerY(), gap))
                return false;
        }
        int[] a = slightlyInclinedDownshaft(gray, width, height, previous, gap);
        int[] b = slightlyInclinedDownshaft(gray, width, height, last, gap);
        int[] sourceA = slightlyInclinedDownshaft(raw, width, height, previous, gap);
        int[] sourceB = slightlyInclinedDownshaft(raw, width, height, last, gap);
        return matchingDownshaft(a, sourceA, gap) && matchingDownshaft(b, sourceB, gap)
                && a[1] - previous.centerY() >= gap * 4 && b[1] - last.centerY() >= gap * 4
                && isolatedTerminalLedgerRail(labels, gray, width, height, a, b, gap)
                && isolatedTerminalLedgerRail(labels, raw, width, height, sourceA, sourceB, gap);
    }

    private static boolean isolatedTerminalLedgerRail(byte[] labels, byte[] gray, int width, int height,
            int[] left, int[] right, float gap) {
        int inset = Math.max(1, Math.round(gap * .13f));
        int shoulder = Math.round(gap * .75f);
        float slope = (right[1] - left[1]) / (float) (right[0] - left[0]);
        if (Math.abs(slope) > .2f) return false;
        int offset = Math.round(slope * shoulder);
        return !RawBeamShapeEvidence.darkSymbolBand(labels, gray, width, height, left[0] - shoulder, left[1] - inset - offset, gap)
                && !RawBeamShapeEvidence.darkSymbolBand(labels, gray, width, height, right[0] + shoulder, right[1] - inset + offset, gap)
                && RawBeamShapeEvidence.fullSingleBeamSymbolBand(labels, gray, width, height, left, right, gap)
                && StemOwnedBeamTip.terminalWideSingleBeam(gray, width, height, left, right, gap)
                && !twoSharedBeamRails(gray, width, height, left, right, gap, 1.45f);
    }

    static boolean matchingDownshaft(int[] first, int[] second, float gap) {
        return first != null && second != null
                && Math.abs(first[0] - second[0]) <= gap * .25f
                && Math.abs(first[1] - second[1]) <= gap * .25f;
    }

    private static boolean isolatedInclinedSingleRail(
            byte[] labels, byte[] gray, int width, int height, int[] first, int[] second, float gap) {
        if (Math.abs(first[0] - second[0]) < gap * 1.45f
                || !RawBeamShapeEvidence.fullSingleBeamSymbolBand(labels, gray, width, height, first, second, gap)
                || !(RawBeamShapeEvidence.completeSlopedBeam(gray, width, height, first, second, gap)
                        || StemOwnedBeamTip.wideSingleBeam(
                                gray, width, height, first, second, first[0], first[1], 1, 1, 1, gap)))
            return false;
        int[] left = first[0] < second[0] ? first : second;
        int[] right = left == first ? second : first;
        return !twoSharedBeamRails(gray, width, height, left, right, gap, 1.45f);
    }

    /** Read connected rails on far-above-staff downstems that are tilted away from the staff scan. */
    static boolean pairedInclinedLedgerEighth(byte[] gray, byte[] original, int width, int height,
            Component head, float gap, MeasureRegion measure, List<Component> heads, boolean excessRail) {
        if (!RasterEvidence.sameRaster(gray, original) || original == gray || gap < 12 || gap > 26) return false;
        Component left = null, right = null, next = null;
        float first = measure.left() * width, last = measure.right() * width;
        for (var peer : heads) {
            if (peer == head || peer.centerX() < first || peer.centerX() > last
                    || Math.abs(peer.centerY() - head.centerY()) > gap * 1.65f) continue;
            if (peer.centerX() < head.centerX() && (left == null || peer.centerX() > left.centerX())) left = peer;
            if (peer.centerX() > head.centerX() && (right == null || peer.centerX() < right.centerX())) right = peer;
        }
        if (right == null || right.centerX() - head.centerX() < gap * 2.1f
                || right.centerX() - head.centerX() > gap * 5) return false;
        if (excessRail) {
            if (left != null || head.centerX() - first > gap * 4) return false;
            for (var peer : heads)
                if (peer.centerX() > right.centerX() && peer.centerX() <= last
                        && Math.abs(peer.centerY() - head.centerY()) <= gap * 1.65f
                        && (next == null || peer.centerX() < next.centerX())) next = peer;
            if (next == null || next.centerX() - right.centerX() < gap * 2.1f
                    || next.centerX() - right.centerX() > gap * 5) return false;
        } else if (left == null || head.centerX() - left.centerX() < gap * 2.1f
                || head.centerX() - left.centerX() > gap * 5) return false;

        var own = pairedInclinedLedgerTip(gray, original, width, height, head, gap);
        var following = pairedInclinedLedgerTip(gray, original, width, height, right, gap);
        if (own == null || following == null) return false;
        int forward = countInclinedLedgerRails(gray, original, width, height, own, following, gap, RailWindow.FULL);
        int nearForward = countInclinedLedgerRails(gray, original, width, height, own, following, gap,
                RailWindow.FROM_LEFT);
        if (excessRail) {
            if (forward != 1 || nearForward != 1
                    || countInclinedLedgerRails(gray, original, width, height, own, following, gap,
                            RailWindow.BEFORE_LEFT) != 0) return false;
            var neighbor = pairedInclinedLedgerTip(gray, original, width, height, next, gap);
            return neighbor != null
                    && countInclinedLedgerRails(gray, original, width, height, following, neighbor, gap, RailWindow.FULL) == 2;
        }
        if (forward != 0 || nearForward != 0) return false;
        var previous = pairedInclinedLedgerTip(gray, original, width, height, left, gap);
        return previous != null
                && countInclinedLedgerRails(gray, original, width, height, previous, own, gap, RailWindow.FULL) == 1
                && countInclinedLedgerRails(gray, original, width, height, previous, own, gap,
                        RailWindow.TO_RIGHT) == 1;
    }

    private static int[] pairedInclinedLedgerTip(byte[] gray, byte[] original, int width, int height,
            Component head, float gap) {
        if (!FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(original, width, height, head.centerX(), head.centerY(), gap))
            return null;
        int start = Math.round(head.centerY() + gap * .36f);
        int limit = Math.round(head.centerY() + gap * 6.2f);
        if (start < 0 || limit >= height) return null;
        int[] best = null;
        int bestInk = 0, bestNarrow = 0;
        for (int x0 = Math.round(head.centerX() - gap * .85f);
                x0 <= Math.round(head.centerX() - gap * .35f); x0++) {
            for (int tilt = -10; tilt <= -3; tilt++) {
                int ink = 0, narrow = 0, blanks = 0, end = -1, tipX = -1;
                for (int y = start; y < limit; y++) {
                    int x = x0 + Math.round((y - head.centerY()) * tilt * .025f);
                    if (x < 4 || x + 4 >= width) break;
                    int at = y * width + x;
                    if (!inclinedShaftPixel(gray, at) || !inclinedShaftPixel(original, at)) {
                        if (++blanks > 2) break;
                        continue;
                    }
                    blanks = 0;
                    ink++;
                    end = y;
                    tipX = x;
                    if ((gray[at - 4] & 255) >= 165 && (gray[at + 4] & 255) >= 165
                            && (original[at - 4] & 255) >= 165 && (original[at + 4] & 255) >= 165) narrow++;
                }
                if (end >= limit - 3 || ink < gap * 2.55f || narrow < gap * 1.4f
                        || ink < (end - start + 1) * .92f
                        || ink < bestInk || ink == bestInk && narrow <= bestNarrow) continue;
                best = new int[] {tipX, end};
                bestInk = ink;
                bestNarrow = narrow;
            }
        }
        return best;
    }

    static boolean inclinedShaftPixel(byte[] gray, int at) {
        return (gray[at - 1] & 255) < 145 || (gray[at] & 255) < 145 || (gray[at + 1] & 255) < 145;
    }

    private enum RailWindow { FULL, FROM_LEFT, TO_RIGHT, BEFORE_LEFT }

    private static int countInclinedLedgerRails(byte[] gray, byte[] original, int width, int height,
            int[] left, int[] right, float gap, RailWindow window) {
        int span = right[0] - left[0];
        if (span < gap * 2 || span > gap * 5) return -1;
        float slope = (right[1] - left[1]) / (float) span;
        if (Math.abs(slope) > .25f) return -1;
        int inset = Math.round(gap * .45f);
        int near = Math.round(gap * .27f), far = Math.round(gap);
        // A short beamlet at one endpoint would be lost in the average across the full rail.
        int first = switch (window) {
            case FULL -> left[0] + inset;
            case FROM_LEFT -> left[0] + near;
            case TO_RIGHT -> right[0] - far;
            case BEFORE_LEFT -> left[0] - far;
        };
        int last = switch (window) {
            case FULL -> right[0] - inset;
            case FROM_LEFT -> left[0] + far;
            case TO_RIGHT -> right[0] - near;
            case BEFORE_LEFT -> left[0] - near;
        };
        if (first < 0 || last >= width || first > last) return -1;
        int limit = Math.round(gap * 1.55f), bandStart = -3, count = 0;
        for (int depth = -2; depth <= limit + 1; depth++) {
            int ink = 0;
            if (depth <= limit)
                for (int x = first; x <= last; x++) {
                    int y = RailJunctionHeads.railAxis(left, slope, x) - depth;
                    if (y < 0 || y >= height) return -1;
                    int at = y * width + x;
                    if ((gray[at] & 255) < 145 && (original[at] & 255) < 145) ink++;
                }
            if (ink >= (last - first + 1) * .90f) {
                if (bandStart == -3) bandStart = depth;
            } else if (bandStart != -3) {
                if (depth - bandStart >= gap * .29f) {
                    if (count == 0 && bandStart > gap * .27f) return -1;
                    count++;
                }
                bandStart = -3;
            }
        }
        return count;
    }

    static int[] slightlyInclinedDownshaft(byte[] gray, int width, int height, Component head, float gap) {
        int best = 0;
        int[] result = null;
        int startY = Math.round(head.centerY());
        int reach = Math.max(2, Math.round(gap * .23f));
        int limit = Math.min(height - 1, startY + Math.round(gap * 8.5f));
        for (int x0 = Math.max(2, head.minX() - reach); x0 <= Math.min(width - 3, head.minX() + reach); x0++) {
            for (int angle = -3; angle <= 3; angle++) {
                int blanks = 0, end = startY, endX = x0;
                for (int y = startY; y <= limit; y++) {
                    int x = x0 + Math.round((y - startY) * angle * .025f);
                    if (x < 1 || x >= width - 1) break;
                    int at = y * width + x;
                    if ((gray[at] & 255) < 155 || (gray[at - 1] & 255) < 155 || (gray[at + 1] & 255) < 155) {
                        end = y;
                        endX = x;
                        blanks = 0;
                    } else if (++blanks > 2) break;
                }
                if (end - startY > best && end < limit - 2
                        && SingleShaftChords.thinShaftRun(gray, width, height, head, x0, Math.min(end, startY + Math.round(gap * 2)),
                            1, gap, 165)) {
                    best = end - startY;
                    result = new int[] {endX, end, 1};
                }
            }
        }
        return best >= gap * 2.3f ? result : null;
    }

    static boolean filledBeamEndpointCore(
            byte[] gray, int width, int height, Component head, float gap) {
        int halfWidth = Math.round(gap * .22f), halfHeight = Math.round(gap * .24f);
        if (head.maxX() - head.minX() + 1 < gap * 1.1f
                || head.maxY() - head.minY() + 1 < gap * .85f
                || head.maxY() - head.minY() + 1 > gap * 1.3f) return false;
        int cx = Math.round(head.centerX()), cy = Math.round(head.centerY());
        if (cx - halfWidth < 0 || cx + halfWidth >= width
                || cy - halfHeight < 0 || cy + halfHeight >= height) return false;
        for (int y = cy - halfHeight; y <= cy + halfHeight; y++) {
            int ink = 0;
            for (int x = cx - halfWidth; x <= cx + halfWidth; x++)
                if ((gray[y * width + x] & 255) < 165) ink++;
            if (ink < halfWidth * 2) return false;
        }
        return true;
    }

    /**
     * A narrow surviving note mask may miss most of the lower body where an over-staff dyad
     * sits on ledger ink. Require its own filled core, common shaft, and terminating third hook.
     */
    static Component closedTerminalLowerLobe(
            byte[] labels, byte[] gray, int width, int height, List<MeasureRegion> measures,
            List<Staff> staffs, List<Component> heads, List<Component> fragments) {
        if (gray == null || fragments.isEmpty()) return null;
        var end = measures.get(measures.size() - 1);
        Component found = null;
        var budget = new PrintedBeamShafts.Budget(500_000);
        for (var fragment : fragments) {
            var staff = nearestHeadStaff(staffs, fragment.centerY());
            if (staff == null || staff.count != 1) continue;
            float gap = staff.gap;
            float remaining = end.right() * width - fragment.centerX();
            if (gap < 12 || remaining < gap * 1.65f || remaining > gap * 2.9f
                    || fragment.centerY() > staff.top - gap * 1.9f
                    || fragment.centerY() < staff.top - gap * 4
                    || ScoreGeometry.containingMeasureForStaff(measures, fragment.centerX() / width,
                            fragment.centerY() / height, staff, height) != measures.size() - 1)
                continue;
            Component upper = null, peerUpper = null, peerLower = null;
            boolean rival = false;
            for (var head : heads) {
                if (nearestHeadStaff(staffs, head.centerY()) != staff) continue;
                float dx = fragment.centerX() - head.centerX();
                float dy = fragment.centerY() - head.centerY();
                if (Math.abs(dx) < gap * .80f && Math.abs(dy) < gap * .63f) {
                    rival = true;
                    break;
                }
                if (dx < -.80f * gap && dx > -remaining && Math.abs(dy) < gap * 4) {
                    rival = true;
                    break;
                }
                if (Math.abs(dx) < gap * .60f && dy >= gap * .8f && dy <= gap * 1.2f) {
                    if (upper != null) {
                        rival = true;
                        break;
                    }
                    upper = head;
                }
                if (dx < gap * 1.7f || dx > gap * 3.35f) continue;
                if (dy >= gap * .12f && dy <= gap * .5f) {
                    if (peerUpper != null) {
                        rival = true;
                        break;
                    }
                    peerUpper = head;
                }
                if (dy >= -gap * .95f && dy <= -gap * .52f) {
                    if (peerLower != null) {
                        rival = true;
                        break;
                    }
                    peerLower = head;
                }
            }
            if (rival || upper == null || peerUpper == null || peerLower == null
                    || Math.abs(peerUpper.centerX() - peerLower.centerX()) > gap * .22f
                    || !terminalLobeBarline(gray, width, height, staff, end)
                    || !FilledSparseBeamHead.matches(
                            gray, width, height, upper.centerX(), upper.centerY(), gap)
                    || !FilledSparseBeamHead.matches(
                            gray, width, height, peerUpper.centerX(), peerUpper.centerY(), gap)
                    || !FilledSparseBeamHead.matches(
                            gray, width, height, peerLower.centerX(), peerLower.centerY(), gap))
                continue;
            float x = fragment.centerX() + gap * .13f;
            float y = upper.centerY() + staff.pitchGap;
            if (Math.abs(y - fragment.centerY()) > gap * .2f
                    || !FilledSparseBeamHead.completeInterior(gray, width, height, x, y, gap)
                    || !OwnedTertiaryBeamlets.provesClosingDyadHook(
                            gray, width, height, x, y, upper.centerX(), upper.centerY(),
                            peerUpper.centerX(), peerUpper.centerY(), peerLower.centerX(),
                            peerLower.centerY(), gap, budget)) continue;
            int halfWidth = Math.round(gap * .67f), halfHeight = Math.round(gap * .46f);
            int left = Math.round(x) - halfWidth, right = Math.round(x) + halfWidth;
            int top = Math.round(y) - halfHeight, bottom = Math.round(y) + halfHeight;
            int area = 0, symbols = 0;
            for (int yy = top; yy <= bottom; yy++) {
                for (int xx = left; xx <= right; xx++) {
                    int at = yy * width + xx;
                    if ((gray[at] & 255) >= 170) continue;
                    area++;
                    if (labels[at] == OmrMeasurePostProcessor.SYMBOL) symbols++;
                }
            }
            if (symbols < gap * gap * .37f || area < gap * gap * .57f) continue;
            if (found != null) return null;
            found = new Component(area, left, right, top, bottom, x, y);
        }
        return found;
    }

    private static boolean terminalLobeBarline(
            byte[] gray, int width, int height, Staff staff, MeasureRegion end) {
        int left = Math.round(end.right() * width - staff.gap * .28f);
        int right = Math.round(end.right() * width + staff.gap * .28f);
        int top = Math.round(staff.top + staff.gap * .25f);
        int bottom = Math.round(staff.bottom - staff.gap * .25f);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return false;
        int run = 0;
        for (int x = left; x <= right; x++) {
            int dark = 0;
            for (int y = top; y <= bottom; y++)
                if ((gray[y * width + x] & 255) < 165) dark++;
            run = dark >= (bottom - top + 1) * .91f ? run + 1 : 0;
            if (run >= Math.max(2, Math.round(staff.gap * .12f))) return true;
        }
        return false;
    }

    private record TerminalBeamOwner(Component head, int[] stem) {}

    /** A terminal beam fragment can borrow its own dyad's shaft in the reverse direction. */
    static List<Component> terminalBeamShaftEndHeads(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            List<Component> heads, List<Staff> staffs, List<MeasureRegion> measures) {
        if (gray == null || source == null) return List.of();
        var rejected = new ArrayList<Component>();
        for (var fragment : heads) {
            var staff = nearestHeadStaff(staffs, fragment.centerY());
            if (staff == null || staff.count != 1) continue;
            float gap = staff.gap;
            float fw = fragment.maxX() - fragment.minX() + 1;
            float fh = fragment.maxY() - fragment.minY() + 1;
            if (gap < 8 || fw < gap * .52f || fw > gap * .90f
                    || fh < gap * .88f || fh > gap * 1.40f
                    || fragment.area() < gap * gap * .36f || fragment.area() > gap * gap * .76f) continue;
            int measure = ScoreGeometry.containingMeasureForStaff(
                    measures, fragment.centerX() / width, fragment.centerY() / height, staff, height);
            if (measure < 0) continue;
            var region = measures.get(measure);
            float toEnd = region.right() * width - fragment.centerX();
            if (toEnd < gap * 1.2f) continue;
            boolean beforeCadence = toEnd > gap * 3.4f;
            int[] borrowed = attachedRawStem(gray, width, height, fragment, gap, 2, 170);
            if (borrowed == null || (borrowed[1] - fragment.centerY()) * borrowed[2] < gap * 4.6f)
                continue;

            var previous = new ArrayList<TerminalBeamOwner>(2);
            var terminal = new ArrayList<TerminalBeamOwner>(2);
            boolean followingShaft = false;
            for (var head : heads) {
                if (head == fragment) continue;
                float delta = (head.centerY() - fragment.centerY()) * borrowed[2];
                float dx = head.centerX() - borrowed[0];
                if (delta < gap * 2.4f
                        || delta > gap * 7f
                        || dx < -gap * 2.7f
                        || nearestHeadStaff(staffs, head.centerY()) != staff) continue;
                if (!beforeCadence) {
                    if (delta > gap * 6.3f
                            || dx > gap * .85f
                            || !filledBeamEndpointCore(gray, width, height, head, gap)) continue;
                } else if (dx > gap * 2.9f
                        || head.area() < gap * gap * 1.05f
                        || head.maxX() - head.minX() + 1 < gap
                        || head.maxY() - head.minY() + 1 < gap * .9f) continue;
                int[] stem = attachedRawStem(gray, width, height, head, gap, 2, 170);
                if (stem == null || stem[2] != -borrowed[2]
                        || (stem[1] - head.centerY()) * stem[2] < gap * 2.9f) continue;
                float fromBorrowed = borrowed[0] - stem[0];
                if (beforeCadence
                        && dx >= gap * 1.4f
                        && dx <= gap * 2.9f
                        && -fromBorrowed >= gap * 1.35f
                        && -fromBorrowed <= gap * 2.3f
                        && head.centerX() + gap < region.right() * width
                        && Math.abs(stem[1] - fragment.centerY()) <= gap * .35f) {
                    followingShaft = true;
                    continue;
                }
                if (beforeCadence && dx > gap * .85f) continue;
                if (Math.abs(fromBorrowed) <= gap * .18f) terminal.add(new TerminalBeamOwner(head, stem));
                else if (fromBorrowed >= gap * 1.95f && fromBorrowed <= gap * 3.85f)
                    previous.add(new TerminalBeamOwner(head, stem));
            }
            if (!terminalBeamDyad(previous, gap) || !terminalBeamDyad(terminal, gap)) continue;
            int[] members = completeHeadMembers(labels, width, height, fragment);
            if (members == null) continue;
            int[] left = previous.get(0).stem(), right = terminal.get(0).stem();
            if (beforeCadence) {
                if (followingShaft
                        && TerminalBeamShaftEnd.provesMergedBeforeCadence(
                                gray, width, gap, members, borrowed, left, right)
                        && TerminalBeamShaftEnd.provesMergedBeforeCadence(
                                source, width, gap, members, borrowed, left, right))
                    rejected.add(fragment);
            } else if (TerminalBeamShaftEnd.proves(gray, width, gap, members, borrowed, left, right)
                    && TerminalBeamShaftEnd.proves(
                            source, width, gap, members, borrowed, left, right)) {
                rejected.add(fragment);
            }
        }
        return rejected;
    }

    private static boolean terminalBeamDyad(List<TerminalBeamOwner> owners, float gap) {
        if (owners.size() != 2) return false;
        var a = owners.get(0);
        var b = owners.get(1);
        float vertical = Math.abs(a.head().centerY() - b.head().centerY());
        return java.util.Arrays.equals(a.stem(), b.stem())
                && Math.abs(a.head().centerX() - b.head().centerX()) <= gap * .23f
                && vertical >= gap * 1.65f && vertical <= gap * 3.2f;
    }

    static List<Component> innerBeamShaftEndHeads(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            List<Component> heads, List<Staff> staffs, List<Component> owners) {
        if (gray == null || source == null) return List.of();
        var rejected = new ArrayList<Component>();
        for (var fragment : heads) {
            var staff = nearestHeadStaff(staffs, fragment.centerY());
            if (staff == null || staff.count != 1) continue;
            float gap = staff.gap;
            float extent = fragment.maxX() - fragment.minX() + 1;
            float heightInGaps = (fragment.maxY() - fragment.minY() + 1) / gap;
            if (gap < 10) continue;
            float relativeArea = fragment.area() / (gap * gap);
            boolean compact = extent >= gap * .75f && extent <= gap * 1.02f
                    && heightInGaps >= .36f && heightInGaps <= .55f
                    && relativeArea >= .17f && relativeArea <= .30f;
            if (!compact && (extent < gap * 1.20f || extent > gap * 1.55f
                    || heightInGaps < .8f || heightInGaps > 1.13f
                    || relativeArea < .84f || relativeArea > 1.10f)) continue;
            int[] borrowed = attachedRawStem(gray, width, height, fragment, gap, 2, 170);
            if (borrowed == null || borrowed[2] != -1
                    || fragment.centerY() - borrowed[1] < gap * 4.7f
                    || borrowed[0] - fragment.centerX() < gap * .38f
                    || borrowed[0] - fragment.centerX() > gap * .69f) continue;

            var terminal = new ArrayList<TerminalBeamOwner>(2);
            var preceding = new ArrayList<TerminalBeamOwner>(2);
            int[] earlier = null;
            boolean ambiguousEarlier = false;
            for (var head : heads) {
                float dx = borrowed[0] - head.centerX();
                float dy = fragment.centerY() - head.centerY();
                if (head == fragment || dx < -gap || dx > gap * 6.7f
                        || dy < gap * 1.35f || dy > gap * 7.4f
                        || nearestHeadStaff(staffs, head.centerY()) != staff
                        || !filledBeamEndpointCore(gray, width, height, head, gap)) continue;
                int[] stem = attachedRawStem(gray, width, height, head, gap, 2, 170);
                if (stem == null || stem[2] != 1 || stem[1] - head.centerY() < gap * 1.9f)
                    continue;
                float distance = borrowed[0] - stem[0];
                if (Math.abs(distance) <= gap * .22f) terminal.add(new TerminalBeamOwner(head, stem));
                else if (distance >= gap * 2.10f && distance <= gap * 3.7f)
                    preceding.add(new TerminalBeamOwner(head, stem));
                else if (distance >= gap * 5.15f && distance <= gap * 6.7f) {
                    if (earlier != null && Math.abs(earlier[0] - stem[0]) > 1)
                        ambiguousEarlier = true;
                    earlier = stem;
                }
            }
            if (earlier == null || ambiguousEarlier || !alignedBeamDyad(preceding, gap)
                    || !alignedBeamDyad(terminal, gap)) continue;
            int[] mask = completeHeadMembers(labels, width, height, fragment);
            if (mask == null) continue;
            int[] prior = preceding.get(0).stem(), last = terminal.get(0).stem();
            if (compact) {
                var upper = terminal.stream().min(Comparator.comparingDouble(o -> o.head().centerY())).orElseThrow();
                if (Math.abs(borrowed[1] - upper.head().centerY()) > gap * .3f
                        || !InnerBeamShaftEnd.provesCompactOctaveEndpoint(
                                gray, width, gap, mask, earlier, prior, last)
                        || !InnerBeamShaftEnd.provesCompactOctaveEndpoint(
                                source, width, gap, mask, earlier, prior, last)) continue;
            } else if (!InnerBeamShaftEnd.proves(gray, width, gap, mask, earlier, prior, last)
                    || !InnerBeamShaftEnd.proves(source, width, gap, mask, earlier, prior, last)) continue;
            rejected.add(fragment);
            for (var owner : terminal) owners.add(owner.head());
        }
        return rejected;
    }

    /** A stem-adjacent mask can be the fused cap of two printed rails. */
    static List<Component> closedPairedBeamCapMasks(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, List<Component> heads, List<Staff> staffs, List<Component> owners) {
        if (gray == null || raw == null || gray.length != raw.length) return List.of();
        var rejected = new ArrayList<Component>();
        for (var mask : heads) {
            var staff = nearestHeadStaff(staffs, mask.centerY());
            if (staff == null || staff.count != 2 || staff.index != 0) continue;
            float gap = staff.gap;
            int across = mask.maxX() - mask.minX() + 1, depth = mask.maxY() - mask.minY() + 1;
            if (gap < 10 || gap > 24 || across < gap * .65f || across > gap * 1.05f
                    || depth < gap * .80f || depth > gap * 1.20f
                    || mask.area() < gap * gap * .40f || mask.area() > gap * gap * .78f
                    || filledBeamEndpointCore(gray, width, height, mask, gap)
                    || filledBeamEndpointCore(raw, width, height, mask, gap)) continue;
            int[] reverse = attachedRawStem(gray, width, height, mask, gap, 2, 170);
            if (reverse == null || reverse[2] != -1
                    || Math.abs(reverse[0] - mask.maxX()) > gap * .18f
                    || mask.centerY() - reverse[1] < gap * 2.9f
                    || mask.centerY() - reverse[1] > gap * 4.3f
                    || !Arrays.equals(reverse, attachedRawStem(raw, width, height, mask, gap, 2, 170)))
                continue;

            int[] previous = null;
            TerminalBeamOwner end = null;
            boolean ambiguous = false;
            for (var head : heads) {
                if (head.centerX() < reverse[0] - gap * 2.6f || head.centerX() > reverse[0] + gap
                        || mask.centerY() - head.centerY() < gap * 2.55f
                        || mask.centerY() - head.centerY() > gap * 5.1f
                        || nearestHeadStaff(staffs, head.centerY()) != staff
                        || !filledBeamEndpointCore(gray, width, height, head, gap)
                        || !filledBeamEndpointCore(raw, width, height, head, gap)) continue;
                int[] shaft = attachedRawStem(gray, width, height, head, gap, 2, 170);
                if (shaft == null || shaft[2] != 1 || shaft[1] - head.centerY() < gap * 3.3f
                        || !Arrays.equals(shaft, attachedRawStem(raw, width, height, head, gap, 2, 170))) continue;
                float distance = reverse[0] - shaft[0];
                if (Math.abs(distance) <= gap * .15f && Math.abs(reverse[1] - head.centerY()) <= gap * .23f) {
                    if (end != null) ambiguous = true;
                    end = new TerminalBeamOwner(head, shaft);
                } else if (distance >= gap * 1.55f && distance <= gap * 2.5f) {
                    if (previous != null) ambiguous = true;
                    previous = shaft;
                }
            }
            if (ambiguous || previous == null || end == null) continue;
            int[] pixels = completeHeadMembers(labels, width, height, mask);
            if (pixels != null && InnerBeamShaftEnd.provesClosedPairedCap(
                    gray, raw, width, gap, pixels, previous, end.stem())) {
                rejected.add(mask);
                owners.add(end.head());
            }
        }
        return rejected;
    }

    /** A small mask at a closed lower beam can trace its owner's shaft in reverse. */
    static List<Component> staffBeamTipMasks(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            List<Component> heads, List<Staff> staffs, List<Component> owners) {
        if (gray == null || raw == null) return List.of();
        var rejected = new ArrayList<Component>();
        for (var mask : heads) {
            var staff = nearestHeadStaff(staffs, mask.centerY());
            if (staff == null || staff.count != 1) continue;
            float gap = staff.gap;
            if (gap < 10 || gap > 24
                    || staff.bottom - mask.centerY() < .48f * gap
                    || staff.bottom - mask.centerY() > .94f * gap
                    || (mask.maxX() - mask.minX() + 1) < .42f * gap
                    || (mask.maxX() - mask.minX() + 1) > .64f * gap
                    || (mask.maxY() - mask.minY() + 1) < .44f * gap
                    || (mask.maxY() - mask.minY() + 1) > .69f * gap
                    || mask.area() < .13f * gap * gap || mask.area() > .21f * gap * gap) continue;
            var reverse = attachedRawStem(gray, width, height, mask, gap, 2, 170);
            var rawReverse = attachedRawStem(raw, width, height, mask, gap, 2, 170);
            if (reverse == null || rawReverse == null || reverse[2] != -1 || rawReverse[2] != -1
                    || Math.abs(reverse[0] - rawReverse[0]) > 1
                    || Math.abs(reverse[1] - rawReverse[1]) > 2
                    || reverse[0] < mask.minX() || reverse[0] > mask.maxX()
                    || mask.centerY() - reverse[1] < 3.75f * gap
                    || mask.centerY() - reverse[1] > 4.6f * gap) continue;
            var witnesses = new ArrayList<TerminalBeamOwner>(3);
            for (var head : heads) {
                if (head == mask || head.centerX() <= reverse[0] - 4.8f * gap
                        || head.centerX() > reverse[0] + .93f * gap
                        || mask.centerY() - head.centerY() < 3.15f * gap
                        || mask.centerY() - head.centerY() > 4.35f * gap
                        || nearestHeadStaff(staffs, head.centerY()) != staff
                        || !filledBeamEndpointCore(gray, width, height, head, gap)
                        || !filledBeamEndpointCore(raw, width, height, head, gap)) continue;
                var shaft = attachedRawStem(gray, width, height, head, gap, 2, 170);
                if (shaft != null && shaft[2] == 1 && shaft[1] - head.centerY() >= 3.45f * gap
                        && Math.abs(shaft[1] - mask.centerY()) < .84f * gap)
                    witnesses.add(new TerminalBeamOwner(head, shaft));
            }
            if (witnesses.size() != 3) continue;
            witnesses.sort(Comparator.comparingInt(owner -> owner.stem()[0]));
            var end = witnesses.get(witnesses.size() - 1);
            if (Math.abs(reverse[0] - end.stem()[0]) > .14f * gap
                    || Math.abs(reverse[1] - end.head().centerY()) > .26f * gap) continue;
            int[] members = completeHeadMembers(labels, width, height, mask);
            if (members == null) continue;
            int[] first = witnesses.get(0).stem(), second = witnesses.get(1).stem();
            if (InnerBeamShaftEnd.provesSmallStaffTip(gray, width, gap, members, first, second, end.stem())
                    && InnerBeamShaftEnd.provesSmallStaffTip(raw, width, gap, members, first, second, end.stem())) {
                rejected.add(mask);
                owners.add(end.head());
            }
        }
        return rejected;
    }

    /** A lower rail mask can borrow a long downstem from a single high-ledger endpoint. */
    static List<Component> singleLedgerBeamEndHeads(
            byte[] labels,
            byte[] gray,
            byte[] source,
            int width,
            int height,
            List<Component> heads,
            List<Staff> staffs,
            List<MeasureRegion> measures,
            List<Component> owners) {
        if (gray == null || source == null) return List.of();
        var rejected = new ArrayList<Component>();
        for (var fragment : heads) {
            var staff = nearestHeadStaff(staffs, fragment.centerY());
            if (staff == null || staff.count != 1) continue;
            float gap = staff.gap;
            float span = fragment.maxX() - fragment.minX() + 1,
                    depth = fragment.maxY() - fragment.minY() + 1;
            if (gap < 10
                    || span < gap
                    || span > gap * 1.22f
                    || depth < gap * 1.16f
                    || depth > gap * 1.4f
                    || fragment.area() < gap * gap * .83f
                    || fragment.area() > gap * gap * 1.08f
                    || filledBeamEndpointCore(gray, width, height, fragment, gap)) continue;
            int bar =
                    ScoreGeometry.containingMeasureForStaff(
                            measures,
                            fragment.centerX() / width,
                            fragment.centerY() / height,
                            staff,
                            height);
            if (bar < 0) continue;
            var region = measures.get(bar);
            float toEnd = region.right() * width - fragment.centerX();
            if (toEnd < gap * 2 || toEnd > gap * 3.4f) continue;
            var reverse = attachedRawStem(gray, width, height, fragment, gap, 2, 170);
            if (reverse == null
                    || reverse[2] != -1
                    || fragment.centerY() - reverse[1] < gap * 4.4f
                    || reverse[0] < fragment.minX()
                    || reverse[0] > fragment.maxX()) continue;

            var witnesses = new ArrayList<TerminalBeamOwner>(3);
            for (var head : heads) {
                if (head == fragment
                        || head.centerX() <= reverse[0] - gap * 4.8f
                        || head.centerX() > reverse[0] + gap * .95f
                        || staff.top - head.centerY() < gap * 2.25f
                        || fragment.centerY() - head.centerY() > gap * 7
                        || nearestHeadStaff(staffs, head.centerY()) != staff
                        || !filledBeamEndpointCore(gray, width, height, head, gap)) continue;
                var shaft = attachedRawStem(gray, width, height, head, gap, 2, 170);
                if (shaft == null
                        || shaft[2] != 1
                        || shaft[1] - head.centerY() < gap * 4.2f
                        || Math.abs(shaft[1] - fragment.centerY()) > gap * .7f) continue;
                witnesses.add(new TerminalBeamOwner(head, shaft));
            }
            if (witnesses.size() != 3) continue;
            witnesses.sort(Comparator.comparingInt(w -> w.stem()[0]));
            var end = witnesses.get(2);
            if (Math.abs(reverse[0] - end.stem()[0]) > gap * .15f
                    || Math.abs(reverse[1] - end.head().centerY()) > gap * .4f) continue;
            var earlier = witnesses.get(0).stem();
            var previous = witnesses.get(1).stem();
            int[] mask = completeHeadMembers(labels, width, height, fragment);
            if (mask == null
                    || !InnerBeamShaftEnd.provesLedgerEndpoint(
                            gray, width, gap, mask, earlier, previous, end.stem())
                    || !InnerBeamShaftEnd.provesLedgerEndpoint(
                            source, width, gap, mask, earlier, previous, end.stem())) continue;
            rejected.add(fragment);
            owners.add(end.head());
        }
        return rejected;
    }

    private static boolean alignedBeamDyad(List<TerminalBeamOwner> pair, float gap) {
        if (pair.size() != 2) return false;
        var a = pair.get(0);
        var b = pair.get(1);
        float separation = Math.abs(a.head().centerY() - b.head().centerY());
        return Math.abs(a.stem()[0] - b.stem()[0]) <= 1
                && Math.abs(a.stem()[1] - b.stem()[1]) <= 1
                && Math.abs(a.head().centerX() - b.head().centerX()) <= gap * .20f
                && separation >= gap * 2.95f && separation <= gap * 3.75f;
    }

    private record ShortDyadEnd(Component upper, Component lower, int[] shaft) {}

    /** Before rhythm analysis, let the printed beam own a mask that borrows its closing shaft. */
    static List<Component> shortDyadBeamEndFragments(
            byte[] labels, byte[] gray, byte[] source, int width, int height, List<Component> heads,
            List<Staff> staffs, java.util.IdentityHashMap<Component, Boolean> beamOwners) {
        if (gray == null || source == null) return List.of();
        var rejected = new ArrayList<Component>();
        for (var fragment : heads) {
            var staff = nearestHeadStaff(staffs, fragment.centerY());
            if (staff == null || staff.count != 1) continue;
            float gap = staff.gap;
            float boxWidth = fragment.maxX() - fragment.minX() + 1;
            float boxHeight = fragment.maxY() - fragment.minY() + 1;
            if (gap < 10 || gap > 26 || boxWidth < gap * .94f || boxWidth > gap * 1.25f
                    || boxHeight < gap * .82f || boxHeight > gap * 1.62f
                    || fragment.area() < gap * .75f * gap || fragment.area() > gap * 1.19f * gap
                    || fragment.centerY() < staff.top + gap * 1.48f
                    || fragment.centerY() > staff.top + gap * 2.45f) continue;
            int[] reverse = attachedRawStem(gray, width, height, fragment, gap, 2, 170);
            if (reverse == null || reverse[2] != -1
                    || reverse[0] - fragment.centerX() < gap * .35f
                    || reverse[0] - fragment.centerX() > gap * .65f
                    || fragment.centerY() - reverse[1] < gap * 3.65f) continue;

            ShortDyadEnd last = closingThirdAround(gray, width, height, heads,
                    reverse[0], reverse[1], gap);
            if (last == null) continue;
            ShortDyadEnd previous = precedingClosingThird(gray, width, height, heads, last, gap);
            if (previous == null) continue;
            ShortDyadEnd earlier = precedingClosingThird(gray, width, height, heads, previous, gap);
            if (earlier == null) continue;
            var members = completeHeadMembers(labels, width, height, fragment);
            if (members == null) {
                // This label can have already split into two parts against the staff rule.
                // Keep an exhaustive traversal of only this rectangular child.
                members = headMembersInBox(labels, width, fragment);
            }
            if (members == null
                    || !ShortDyadBeamEnd.proves(gray, width, gap, members, earlier.shaft, previous.shaft, last.shaft)
                    || !ShortDyadBeamEnd.proves(source, width, gap, members, earlier.shaft, previous.shaft, last.shaft))
                continue;
            rejected.add(fragment);
            beamOwners.put(last.upper, true);
            beamOwners.put(last.lower, true);
        }
        return rejected;
    }

    private static int[] headMembersInBox(byte[] labels, int width, Component fragment) {
        int[] members = new int[fragment.area()];
        int count = 0;
        for (int y = fragment.minY(); y <= fragment.maxY(); y++)
            for (int x = fragment.minX(); x <= fragment.maxX(); x++) {
                int pixel = y * width + x;
                if (labels[pixel] != OmrMeasurePostProcessor.NOTEHEAD) continue;
                if (count == members.length) return null;
                members[count++] = pixel;
            }
        return count == members.length ? members : null;
    }

    private static ShortDyadEnd closingThirdAround(byte[] gray, int width, int height,
            List<Component> heads, int borrowedX, int borrowedY, float gap) {
        Component upper = null, lower = null;
        for (var head : heads) {
            float dx = head.centerX() - borrowedX, dy = head.centerY() - borrowedY;
            if (dx < gap * .43f || dx > gap * .83f
                    || !filledBeamEndpointCore(gray, width, height, head, gap)) continue;
            if (dy >= -gap * .18f && dy <= gap * .45f) {
                if (upper != null) return null;
                upper = head;
            } else if (dy >= gap * .66f && dy <= gap * 1.43f) {
                if (lower != null) return null;
                lower = head;
            }
        }
        var shaft = closingThirdShaft(gray, width, height, upper, lower, gap);
        if (shaft == null || Math.abs(shaft[0] - borrowedX) > Math.round(gap * .21f))
            return null;
        return new ShortDyadEnd(upper, lower, shaft);
    }

    private static ShortDyadEnd precedingClosingThird(byte[] gray, int width, int height,
            List<Component> heads, ShortDyadEnd next, float gap) {
        Component upper = null, lower = null;
        for (var head : heads) {
            float dx = next.upper.centerX() - head.centerX();
            float dy = head.centerY() - next.upper.centerY();
            if (dx < gap * 1.92f || dx > gap * 2.76f
                    || !filledBeamEndpointCore(gray, width, height, head, gap)) continue;
            if (dy >= gap * .38f && dy <= gap * .67f) {
                if (upper != null) return null;
                upper = head;
            } else if (dy >= gap * 1.29f && dy <= gap * 1.68f) {
                if (lower != null) return null;
                lower = head;
            }
        }
        var shaft = closingThirdShaft(gray, width, height, upper, lower, gap);
        return shaft == null ? null : new ShortDyadEnd(upper, lower, shaft);
    }

    private static int[] closingThirdShaft(byte[] gray, int width, int height,
            Component upper, Component lower, float gap) {
        if (upper == null || lower == null || Math.abs(upper.centerX() - lower.centerX()) > gap * .14f
                || lower.centerY() - upper.centerY() < gap * .84f
                || lower.centerY() - upper.centerY() > gap * 1.14f) return null;
        int[] a = attachedRawStem(gray, width, height, upper, gap, 2, 170);
        int[] b = attachedRawStem(gray, width, height, lower, gap, 2, 170);
        if (a == null || b == null || a[2] != 1 || b[2] != 1
                || Math.abs(a[0] - b[0]) > 2 || Math.abs(a[1] - b[1]) > 2
                || a[1] - lower.centerY() < gap * 2.6f) return null;
        return a;
    }

    /** Both owned rails can meet a staff rule where the beam mask is observed. */
    /** Detect a head label confined to the ink between two independently stemmed beam rails. */
    static List<Component> enclosedDoubleRailIslands(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            List<Component> masks, List<Component> unsplitHeads, List<Staff> staffs) {
        if (gray == null || raw == null || gray.length != raw.length) return List.of();
        var rejected = new ArrayList<Component>();
        for (var mask : masks) {
            var staff = nearestHeadStaff(staffs, mask.centerY());
            if (staff == null || staff.count != 1 || staff.gap < 10 || staff.gap > 25) continue;
            float gap = staff.gap;
            int across = mask.maxX() - mask.minX() + 1;
            int depth = mask.maxY() - mask.minY() + 1;
            if (across < .35f * gap || across > 1.12f * gap || depth < .25f * gap
                    || depth > .92f * gap || mask.area() > .64f * gap * gap) continue;
            int[] borrowed = attachedRawStem(gray, width, height, mask, gap, 2, 170);
            if (!Arrays.equals(borrowed, attachedRawStem(raw, width, height, mask, gap, 2, 170)))
                continue;
            if (borrowed == null && (across > .65f * gap || depth > .47f * gap
                    || mask.area() > .22f * gap * gap)) continue;
            if (borrowed != null && (mask.centerY() - borrowed[1]) * -borrowed[2] < 3.4f * gap)
                continue;
            var stems = new ArrayList<int[]>();
            for (var note : unsplitHeads) {
                float dx = note.centerX() - mask.centerX();
                float dy = mask.centerY() - note.centerY();
                if (Math.abs(dx) < gap * .47f || Math.abs(dx) > gap * 3.65f
                        || Math.abs(dy) < gap * 2.6f || Math.abs(dy) > gap * 5.4f
                        || note.area() < .99f * gap * gap
                        || nearestHeadStaff(staffs, note.centerY()) != staff) continue;
                int[] stem = attachedRawStem(gray, width, height, note, gap, 2, 170);
                if (stem == null || dy * stem[2] < 2.6f * gap || !Arrays.equals(stem,
                        attachedRawStem(raw, width, height, note, gap, 2, 170))) continue;
                if (stem[2] * (stem[1] - note.centerY()) < 3.15f * gap) continue;
                if (stems.stream().noneMatch(existing -> Arrays.equals(existing, stem))) stems.add(stem);
            }
            int[] members = completeHeadMembers(labels, width, height, mask);
            if (members == null) continue;
            int ownedBy = 0;
            for (int[] a : stems) {
                for (int[] b : stems) {
                    if (a[0] >= mask.minX() - gap * .27f || b[0] <= mask.centerX()
                            || a[2] != b[2] || b[0] - a[0] < 1.9f * gap || b[0] - a[0] > 3.2f * gap)
                        continue;
                    if (borrowed == null) {
                        if (a[0] + gap * .62f > mask.minX() || b[0] - gap * .62f < mask.maxX()) continue;
                    } else if (borrowed[2] == a[2]
                            || Math.min(Math.abs(borrowed[0] - a[0]), Math.abs(borrowed[0] - b[0])) > .22f * gap
                            || mask.maxX() > b[0] + .24f * gap) continue;
                    if (enclosedDoubleRailInk(gray, raw, width, height, a, b, mask, members, gap)) ownedBy++;
                }
            }
            if (ownedBy == 1) rejected.add(mask);
        }
        return rejected;
    }

    private static boolean enclosedDoubleRailInk(byte[] gray, byte[] raw, int width, int height,
            int[] a, int[] b, Component mask, int[] members, float gap) {
        float slope = (b[1] - a[1]) / (float) (b[0] - a[0]);
        if (Math.abs(slope) < .085f || Math.abs(slope) > .31f) return false;
        float min = Float.POSITIVE_INFINITY, max = Float.NEGATIVE_INFINITY;
        for (int pixel : members) {
            if ((gray[pixel] & 255) >= 165 || (raw[pixel] & 255) >= 165) return false;
            float depth = a[2] * (a[1] + slope * (pixel % width - a[0]) - pixel / width);
            min = Math.min(min, depth);
            max = Math.max(max, depth);
        }
        int margin = Math.round(gap * .24f);
        int left = a[0] + margin, right = b[0] - margin;
        for (int near = Math.round(gap * .22f); near <= Math.round(gap * .48f); near++) {
            if (min < near - gap * .27f
                    || !continuousBeamRail(gray, width, height, a, slope, left, right, near)
                    || !continuousBeamRail(raw, width, height, a, slope, left, right, near)) continue;
            for (int far = Math.round(gap * .90f); far <= Math.round(gap * 1.38f); far++) {
                if (far - near < gap * .57f || max > far + gap * .27f
                        || !continuousBeamRail(gray, width, height, a, slope, left, right, far)
                        || !continuousBeamRail(raw, width, height, a, slope, left, right, far)) continue;
                int open = 0, seam = (near + far + 1) / 2;
                for (int x = left; x <= right; x++) {
                    int row = Math.round(a[1] + slope * (x - a[0])) - a[2] * seam;
                    if (row < 1 || row >= height - 1) return false;
                    if ((x < mask.minX() || x > mask.maxX())
                            && !BeamCountEvidence.beamCore(gray, width, height, x, row, 1)
                            && !BeamCountEvidence.beamCore(raw, width, height, x, row, 1)) {
                        if (++open >= Math.round(.49f * gap)) return true;
                    } else open = 0;
                }
            }
        }
        return false;
    }
}
