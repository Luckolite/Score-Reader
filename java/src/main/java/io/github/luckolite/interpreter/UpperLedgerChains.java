// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.LedgerLineEvidence.printedLedgerLine;
import static io.github.luckolite.interpreter.PrintedPitchSteps.samePrintedPhase;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StaffHeadAssignment.ownershipFrame;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.List;

final class UpperLedgerChains {
    private UpperLedgerChains() {}

    /** High piano chord tones can extend eight gaps; emission still requires ledger ink. */
    static final float MAX_HEAD_LEDGER_GAPS = 8f;

    static Staff nearestStaff(List<Staff> staffs, float y) {
        return nearestStaff(staffs, y, 5f);
    }

    /** A short stem can point away from the single ledger of a note in the next space. */
    static boolean shortAwayLedger(byte[] labels, byte[] gray, int width, int height, Component head,
            Staff own, Staff other, int direction) {
        float gap = own.gap;
        float edge = direction > 0 ? own.bottom : own.top;
        float oppositeEdge = direction > 0 ? other.top : other.bottom;
        float distance = (head.centerY() - edge) * direction;
        float oppositeDistance = (oppositeEdge - head.centerY()) * direction;
        if (gray == null || gap < 6 || Math.abs(distance / gap - 1.5f) > .18f
                || oppositeDistance < gap * 1.95f) return false;
        boolean ordinary = printedFilledOval(gray, width, head, gap);
        // Grace-sized heads still follow the surrounding staff's ledger phase. Measure the
        // oval itself for shape evidence, while all distances, rails and stem length use the staff gap.
        float w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        float measuredGap = Math.max(w / 1.3f, h / .88f);
        boolean compact = w >= gap * .55f && w <= gap * 1.05f
                && h >= gap * .38f && h <= gap * .75f && w >= h * 1.05f && w <= h * 1.9f
                && printedFilledOval(gray, width, head, measuredGap);
        if (!ordinary && !compact) return false;
        // The shaft must genuinely belong to this head yet stop short of both staff systems.
        int[] shaft = attachedRawStem(gray, width, height, head, gap,
                Math.max(1, Math.round(gap * .10f)), 170, 3, null, 1.2f);
        boolean ordinaryShaft = ordinary && shaft != null && shaft[2] == direction
                && (shaft[1] - head.centerY()) * direction <= gap * 2.1f
                && (oppositeEdge - shaft[1]) * direction >= gap * .18f;
        if (!ordinaryShaft) {
            if (!compact) return false;
            // A reduced shaft can finish very close to the next staff's rule. Confirm its
            // actual tip without bridging the short white interval to that unrelated rail.
            shaft = attachedRawStem(gray, width, height, head, gap, 1, 170, 3, null, 1.2f);
            if (shaft == null || shaft[2] != direction || (shaft[1] - head.centerY()) * direction > gap * 2.1f
                    || (oppositeEdge - shaft[1]) * direction < gap * .12f
                    || Math.abs(shaft[0] - (direction < 0 ? head.maxX() : head.minX()))
                            > gap * .18f) return false;
        }
        // Trust the short rule only on an independently corroborated printed staff phase.
        if ((!physicalInterstaffLedgerRules(gray, width, height, head, edge, gap, direction, 1, .13f, .18f)
                        && !faintPhysicalInterstaffLedgerRule(labels, gray, width, height, head,
                                edge + direction * gap, gap))
                || physicalInterstaffLedgerRules(gray, width, height, head, oppositeEdge,
                        other.gap, -direction, 1, .18f, .18f)
                || faintPhysicalInterstaffLedgerRule(labels, gray, width, height, head,
                        oppositeEdge - direction * other.gap, other.gap, shaft[0])) return false;
        if (!samePrintedPhase(PrintedDirectionStaff.printedRules(gray, width, height,
                        head.centerX(), own.bottom, gap), own.bottom, gap)) return false;
        if (samePrintedPhase(PrintedDirectionStaff.printedRules(gray, width, height,
                        head.centerX(), other.bottom, other.gap), other.bottom, other.gap)) return true;
        // A miniature beam can obscure the competing staff's adjacent rule locally.
        // Both unobscured flanks must nevertheless corroborate the same printed phase.
        if (ordinaryShaft) return false;
        float[] before = PrintedPitchSteps.nearbyPrintedPhase(gray, width, height, head.minX(), other.bottom, other.gap, -1);
        float[] after = PrintedPitchSteps.nearbyPrintedPhase(gray, width, height, head.maxX(), other.bottom, other.gap, 1);
        return samePrintedPhase(before, other.bottom, other.gap)
                && samePrintedPhase(after, other.bottom, other.gap)
                && Math.abs(before[0] - after[0]) <= other.gap * .14f;
    }

    /** A pale ledger still supplies a short printed rail when the entire row contrasts with both flanks. */
    private static boolean faintPhysicalInterstaffLedgerRule(byte[] labels, byte[] gray, int width,
            int height, Component head, float lineY, float gap) {
        return faintPhysicalInterstaffLedgerRule(labels, gray, width, height, head, lineY, gap, -1);
    }

    private static boolean faintPhysicalInterstaffLedgerRule(byte[] labels, byte[] gray, int width,
            int height, Component head, float lineY, float gap, int shaftColumn) {
        if (labels == null || gray == null || gap < 6 || !Float.isFinite(lineY + gap)) return false;
        int left = Math.max(0, Math.round(head.minX() - gap * .3f));
        int right = Math.min(width - 1, Math.round(head.maxX() + gap * .3f));
        int margin = Math.max(1, Math.round(gap * .18f));
        int probe = Math.max(2, Math.round(gap * .32f));
        int limit = Math.round(gap * 4.5f), center = Math.round(head.centerX());
        for (int y = Math.max(probe, Math.round(lineY - gap * .13f));
                y <= Math.min(height - 1 - probe, Math.round(lineY + gap * .13f)); y++) {
            int support = 0, supportedLeft = 0, supportedRight = 0;
            int faintLeft = 0, faintRight = 0, blanks = 0;
            int first = right + 1, last = left - 1;
            boolean interrupted = false;
            for (int x = left; x <= right; x++) {
                if (!faintLedgerBodyContrast(labels, gray, width, head, x, y, probe)
                        && !faintLedgerShaftOcclusion(labels, gray, width, x, y, gap, shaftColumn)) {
                    if (++blanks > 1) interrupted = true;
                    continue;
                }
                blanks = 0;
                support++;
                first = Math.min(first, x);
                last = Math.max(last, x);
                byte label = labels[y * width + x];
                if (label != OmrMeasurePostProcessor.STAFF && label != OmrMeasurePostProcessor.SYMBOL) continue;
                boolean faint = (gray[y * width + x] & 255) >= 165;
                if (x < head.minX()) {
                    supportedLeft++;
                    if (faint) faintLeft++;
                }
                if (x > head.maxX()) {
                    supportedRight++;
                    if (faint) faintRight++;
                }
            }
            if (interrupted || support < (right - left + 1) * .85f
                    || supportedLeft < margin || supportedRight < margin
                    || faintLeft == 0 || faintRight == 0
                    || !faintLedgerBodyContrast(labels, gray, width, head, center, y, probe)
                            && !faintLedgerShaftOcclusion(labels, gray, width, center, y, gap, shaftColumn)) continue;
            while (first > 0 && center - first <= limit
                    && localLedgerContrast(gray, width, first - 1, y, probe)) first--;
            while (last + 1 < width && last - center <= limit
                    && localLedgerContrast(gray, width, last + 1, y, probe)) last++;
            if (last - first + 1 <= limit) return true;
        }
        return false;
    }

    private static boolean faintLedgerBodyContrast(byte[] labels, byte[] gray, int width,
            Component head, int x, int y, int probe) {
        int pixel = y * width + x, value = gray[pixel] & 255;
        boolean above = (gray[pixel - probe * width] & 255) >= value + 32;
        boolean below = (gray[pixel + probe * width] & 255) >= value + 32;
        if (above && below) return true;
        // The adjacent oval can obstruct a paper probe over the body. Exposed wings
        // still have to show independent contrast on both sides of the short rule.
        if (x < head.minX() || x > head.maxX()) return false;
        boolean coveredAbove = y - probe >= head.minY() && y - probe <= head.maxY();
        boolean coveredBelow = y + probe >= head.minY() && y + probe <= head.maxY();
        return above && coveredBelow || below && coveredAbove
                || coveredAbove && coveredBelow && labels[pixel] == OmrMeasurePostProcessor.NOTEHEAD
                        && value < 165;
    }

    /** For a competing ledger veto, its narrow crossing by the already proved shaft can hide contrast. */
    private static boolean faintLedgerShaftOcclusion(byte[] labels, byte[] gray, int width,
            int x, int y, float gap, int shaftColumn) {
        return shaftColumn >= 0 && Math.abs(x - shaftColumn) <= Math.max(1, Math.round(gap * .18f))
                && labels[y * width + x] == OmrMeasurePostProcessor.STEM_OR_REST
                && (gray[y * width + x] & 255) < 165;
    }

    static boolean localLedgerContrast(byte[] gray, int width, int x, int y, int probe) {
        int value = gray[y * width + x] & 255;
        return (gray[(y - probe) * width + x] & 255) >= value + 32
                && (gray[(y + probe) * width + x] & 255) >= value + 32;
    }

    static boolean roundsToHighSoloStaff(byte[] gray, byte[] raw, int width, int height,
            Component head, Staff upper, Staff lower) {
        float distance = lower.top - head.centerY();
        float maximum = lower.gap * 6.75f;
        return distance > maximum && distance <= maximum + 1
                && highSoloLowerStaff(gray, width, height, head, upper, lower, 1)
                && highSoloLowerStaff(raw, width, height, head, upper, lower, 1);
    }

    static boolean highSoloLowerStaff(
            byte[] gray, int width, int height, Component head, Staff upper, Staff lower) {
        return highSoloLowerStaff(gray, width, height, head, upper, lower, 0);
    }

    private static boolean highSoloLowerStaff(byte[] gray, int width, int height,
            Component head, Staff upper, Staff lower, float rounding) {
        // A long shaft and its short rules can identify the following solo staff.
        if (gray != null && upper.count == 1 && lower.count == 1
                && lower.top - head.centerY() >= lower.gap * 4.5f
                && lower.top - head.centerY() <= lower.gap * 6.75f + rounding
                && head.centerY() - upper.bottom >= upper.gap * 4.5f
                && printedFilledOval(gray, width, head, lower.gap)) {
            int[] raw = attachedRawStem(gray, width, height, head, lower.gap);
            if (raw != null && raw[2] == 1 && raw[1] >= lower.top + lower.gap * 2
                    && Math.abs(raw[0] - head.minX()) <= lower.gap * .25f
                    && highSoloStaffLedgerShaft(gray, width, height, head, lower, raw,
                            lower.top - head.centerY() > lower.gap * 6.5f ? 6 : 4)) return true;
        }
        return false;
    }

    static boolean highSoloStaffLedgerShaft(
            byte[] gray, int width, int height, Component head, Staff lower, int[] shaft, int expectedRules) {
        float gap = lower.gap;
        int left = shaft[0] + Math.round(gap * .25f);
        int right = Math.round(head.centerX() + gap * .65f);
        if (left < 0 || right >= width || right - left < gap * .7f) return false;
        int rules = 0;
        for (int i = 1; i <= expectedRules; i++) {
            int expected = Math.round(lower.top - i * gap);
            int tolerance = Math.round(gap * .25f);
            boolean found = false;
            for (int y = Math.max(1, expected - tolerance); y <= Math.min(height - 2, expected + tolerance); y++) {
                if ((gray[y * width + shaft[0]] & 255) >= 170) continue;
                int ink = 0;
                for (int x = left; x <= right; x++)
                    if ((gray[y * width + x] & 255) < 165) ink++;
                if (ink >= (right - left + 1) * .82f) {
                    found = true;
                    break;
                }
            }
            if (found) rules++;
        }
        return rules >= expectedRules - 1;
    }

    /** A complete distant ledger chain can be stronger than proximity to another staff. */
    private static Staff printedLedgerOwner(
            byte[] gray, int width, int height, List<Staff> staffs, Component head) {
        return labeledLedgerOwner(null, gray, width, height, staffs, head);
    }

    static Staff labeledLedgerOwner(
            byte[] labels, byte[] gray, int width, int height, List<Staff> staffs, Component head) {
        if (gray == null) return null;
        Staff upper = null, lower = null;
        Staff upperOwner = null, lowerOwner = null;
        for (Staff staff : staffs) {
            Staff frame = ownershipFrame(staff, gray, width, height, head);
            if (head.centerY() >= frame.top && head.centerY() <= frame.bottom) return null;
            if (frame.bottom < head.centerY() && (upper == null || frame.bottom > upper.bottom)) {
                upper = frame;
                upperOwner = staff;
            }
            if (frame.top > head.centerY() && (lower == null || frame.top < lower.top)) {
                lower = frame;
                lowerOwner = staff;
            }
        }
        if (upper == null || lower == null) return null;
        int above = innerLedgerCount(gray, width, height, head, upper);
        int below = innerLedgerCount(gray, width, height, head, lower);
        float upperBottom = upper.pitchBottom + upper.pitchSlope * (head.centerX() - width * .5f);
        float lowerTop =
                lower.pitchBottom
                        + lower.pitchSlope * (head.centerX() - width * .5f)
                        - lower.pitchGap * 4;
        if (upper.pitchTrack != null && upper.pitchTrack.activeAt(head.centerX()))
            upperBottom = upper.pitchTrack.at(head.centerX())[0];
        if (lower.pitchTrack != null && lower.pitchTrack.activeAt(head.centerX())) {
            float[] local = lower.pitchTrack.at(head.centerX());
            lowerTop = local[0] - local[1] * 4;
        }
        // In a closely spaced piano system, unrelated short ink can fall
        // on an upper-staff ledger phase. Two short rules and the head's
        // own shaft into the nearer staff are stronger evidence.
        float lowerDistance = lowerTop - head.centerY();
        float upperDistance = head.centerY() - upperBottom;
        boolean upperWholeLedger = stemlessDistantLedgerEvidence(labels, gray, width, height, head,
                upperBottom, upper.pitchGap, 1, lowerTop, lower.pitchGap);
        boolean lowerWholeLedger = stemlessDistantLedgerEvidence(labels, gray, width, height, head,
                lowerTop, lower.pitchGap, -1, upperBottom, upper.pitchGap);
        if (upperWholeLedger != lowerWholeLedger) return upperWholeLedger ? upperOwner : lowerOwner;
        boolean upperShortShaft = nearBoundaryStemmedLedgerEvidence(gray, width, height, head,
                upperBottom, upper.pitchGap, 1, lowerTop, lower.pitchGap);
        boolean lowerShortShaft = nearBoundaryStemmedLedgerEvidence(gray, width, height, head,
                lowerTop, lower.pitchGap, -1, upperBottom, upper.pitchGap);
        if (upperShortShaft != lowerShortShaft) return upperShortShaft ? upperOwner : lowerOwner;
        if (upper.count > 1 && lower.count > 1 && upper.index == upper.count - 1 && lower.index == 0) {
            boolean upperBoundaryLedger = systemBoundaryLedgerEvidence(gray, width, height, head,
                    upperBottom, upper.pitchGap, 1, lowerTop, lower.pitchGap);
            boolean lowerBoundaryLedger = systemBoundaryLedgerEvidence(gray, width, height, head,
                    lowerTop, lower.pitchGap, -1, upperBottom, upper.pitchGap);
            if (upperBoundaryLedger != lowerBoundaryLedger)
                return upperBoundaryLedger ? upperOwner : lowerOwner;
        }
        if (above == 0 && below == 0 && upper.count >= 3 && upper.count == lower.count
                && upper.index + 1 == lower.index
                && LedgerSpaceRails.belowBetween(gray, labels, width, height, Math.round(head.centerX()),
                        Math.round(head.centerY()), upperDistance, lowerDistance, upper.pitchGap)) {
            int[] shaft = attachedRawStem(gray, width, height, head, upper.pitchGap);
            if (shaft != null && shaft[2] < 0 && shaft[1] <= upperBottom) return upper;
        }
        if (above == 1 && below == 0 && upper.index == 0 && lower.index == 1
                && upper.count == 2 && lower.count == 2
                && lowerDistance < upperDistance && upperDistance <= lowerDistance * 1.65f
                && lowerDistance >= lower.pitchGap * 2.55f && lowerDistance <= lower.pitchGap * 3.2f
                && printedFilledOval(gray, width, head, lower.pitchGap)) {
            int[] shaft = attachedRawStem(gray, width, height, head, lower.pitchGap);
            if (shaft != null && shaft[2] > 0 && shaft[1] >= lowerTop + lower.pitchGap
                    && physicalInterstaffLedgerRules(gray, width, height, head,
                            lowerTop, lower.pitchGap, -1, 2, .31f, .14f)) return lowerOwner;
        }
        // A head half a space beyond the second ledger has only one *inner*
        // rule: the second rule lies beside its oval. Its continuous shaft
        // still proves the upper staff, including just beyond the close-staff band.
        if (above >= 1
                && below == 0
                && head.centerY() - upperBottom >= upper.gap * 2.2f
                && head.centerY() - upperBottom <= upper.gap * 3.2f) {
            int[] shaft =
                    attachedRawStem(gray, width, height, head, Math.min(upper.gap, lower.gap));
            if (shaft != null && shaft[2] < 0 && shaft[1] <= upperBottom) return upperOwner;
        }
        // A head beyond the second upper ledger has one intervening short rule.
        // A short rule beside the oval and a shaft reaching its own printed staff
        // may prove a larger or more distant lower staff independently of proximity.
        if (below == 1 && above == 0
                && lowerDistance >= lower.gap * 2.2f && lowerDistance <= lower.gap * 3.2f) {
            boolean nearby = upper.count == lower.count && upper.index + 1 == lower.index
                    && Math.max(upperDistance, lowerDistance) <= Math.min(upperDistance, lowerDistance) * 1.55f;
            float ownGap = nearby ? Math.min(upper.gap, lower.gap) : lower.pitchGap;
            if (printedFilledOval(gray, width, head, ownGap)) {
                int[] shaft = attachedRawStem(gray, width, height, head, ownGap);
                if (shaft != null && shaft[2] > 0 && shaft[1] >= lowerTop
                        && (nearby || completePhysicalInterstaffLedgerSeries(
                                gray, width, height, head, lowerTop, lower.pitchGap, -1)))
                    return lowerOwner;
            }
        }
        // The second lower ledger can sit through the oval instead of between it and
        // the staff. Require both phase-bound physical rules and its own staff-reaching
        // shaft before unrelated opposite ledgers may override that printed position.
        if (above == 1
                && Math.abs(head.centerY() - upperBottom - 2 * upper.pitchGap)
                        <= upper.pitchGap * .18f
                && head.centerY() - upperBottom < lowerTop - head.centerY()
                && printedFilledOval(gray, width, head, upper.pitchGap)
                && completeSecondLowerLedgerRules(
                        gray, width, height, head, upperBottom, upper.pitchGap)) {
            int[] shaft =
                    attachedRawStem(gray, width, height, head, Math.min(upper.gap, lower.gap));
            if (shaft != null && shaft[2] < 0 && shaft[1] <= upperBottom) return upperOwner;
        }
        // Close staves can surround a long ledger stem. Require that stem to reach
        // its own staff before allowing the distant ledger chain to win.
        if (head.centerY() - upperBottom <= upper.gap * 1.8f
                || lowerTop - head.centerY() <= lower.gap * 1.8f) {
            int[] stem = attachedRawStem(gray, width, height, head, Math.min(upper.gap, lower.gap));
            if (stem == null) return null;
            if (above >= 2 && below == 0 && stem[2] < 0 && stem[1] <= upperBottom) return upperOwner;
            if (below >= 2 && above == 0 && stem[2] > 0 && stem[1] >= lowerTop) return lowerOwner;
            return null;
        }
        // Distant lower chord tones require every intervening short ledger rule,
        // rather than extending nearest-staff ownership into text/footer regions.
        if (below == 0
                && completeLowerLedgerChain(gray, width, height, head, upper)
                && LedgerSpaceOwnership.plausibleHead(head, upper.pitchGap)) return upperOwner;
        // One incidental short stroke need not outweigh a complete opposite ledger chain.
        // Require every expected inner rule and a shaft reaching that physical staff.
        if (above > 0 && below > 0) {
            int upperRequired =
                    Math.max(
                            0,
                            (int)
                                            Math.ceil(
                                                    (head.centerY() - upper.pitchBottom)
                                                                    / upper.pitchGap
                                                            - .65f)
                                    - 1);
            int lowerRequired =
                    Math.max(
                            0,
                            (int)
                                            Math.ceil(
                                                    (lower.pitchBottom
                                                                            - lower.pitchGap * 4
                                                                            - head.centerY())
                                                                    / lower.pitchGap
                                                            - .65f)
                                    - 1);
            boolean completeUpper = upperRequired >= 2 && above == upperRequired;
            boolean completeLower = lowerRequired >= 2 && below == lowerRequired;
            if (completeUpper != completeLower) {
                int[] shaft =
                        attachedRawStem(gray, width, height, head, Math.min(upper.gap, lower.gap));
                if (shaft != null) {
                    if (completeUpper
                            && shaft[2] < 0
                            && shaft[1] <= upperBottom
                            && head.centerY() - upper.bottom <= upper.gap * 6.75f) return upperOwner;
                    if (completeLower
                            && shaft[2] > 0
                            && shaft[1] >= lowerTop
                            && lower.top - head.centerY() <= lower.gap * MAX_HEAD_LEDGER_GAPS)
                        return lowerOwner;
                }
            }
        }
        // Two inner rules can establish ownership; the rule beside/through the head is excluded.
        if (above >= 2 && above >= below + 2 && head.centerY() - upper.bottom <= upper.gap * 6.75f)
            return upperOwner;
        if (below >= 2
                && below >= above + 2
                && lower.top - head.centerY() <= lower.gap * MAX_HEAD_LEDGER_GAPS) return lowerOwner;
        Staff crossed = crossedCompleteLedgerOwner(gray, width, height, head, upper, lower);
        return crossed == upper ? upperOwner : crossed == lower ? lowerOwner : null;
    }

    private static Staff crossedCompleteLedgerOwner(
            byte[] gray, int width, int height, Component head, Staff upper, Staff lower) {
        if (gray == null
                || upper == null
                || lower == null
                || upper.count != 2
                || lower.count != 2
                || upper.index != 0
                || lower.index != 1
                || !Float.isFinite(upper.pitchGap)
                || !Float.isFinite(lower.pitchGap)
                || Math.abs(upper.pitchGap - lower.pitchGap)
                        > Math.min(upper.pitchGap, lower.pitchGap) * .15f) return null;
        float gap = Math.min(upper.pitchGap, lower.pitchGap);
        if (gap < 6
                || gap > 64
                || head.maxX() - head.minX() + 1 > gap * 1.8f
                || head.maxY() - head.minY() + 1 > gap * 1.3f) return null;
        float upperBottom = upper.pitchBottom + upper.pitchSlope * (head.centerX() - width * .5f);
        float lowerTop =
                lower.pitchBottom
                        + lower.pitchSlope * (head.centerX() - width * .5f)
                        - 4 * lower.pitchGap;
        if (upper.pitchTrack != null && upper.pitchTrack.activeAt(head.centerX()))
            upperBottom = upper.pitchTrack.at(head.centerX())[0];
        if (lower.pitchTrack != null && lower.pitchTrack.activeAt(head.centerX())) {
            float[] at = lower.pitchTrack.at(head.centerX());
            lowerTop = at[0] - 4 * at[1];
        }
        if (head.centerY() <= upperBottom || head.centerY() >= lowerTop) return null;
        boolean aboveLower = Math.abs((lowerTop - head.centerY()) / lower.pitchGap - 3.5f) <= .2f;
        boolean belowUpper = Math.abs((head.centerY() - upperBottom) / upper.pitchGap - 3.5f) <= .2f;
        if (!aboveLower && !belowUpper) return null;
        if (!printedFilledOval(gray, width, head, gap)) return null;
        int[] shaft = attachedRawStem(gray, width, height, head, gap);
        if (shaft == null
                || shaft[1] <= upperBottom + gap * .5f
                || shaft[1] >= lowerTop - gap * .5f) return null;
        boolean lowerSeries =
                completePhysicalInterstaffLedgerSeries(
                        gray, width, height, head, lowerTop, lower.pitchGap, -1);
        boolean upperSeries =
                completePhysicalInterstaffLedgerSeries(
                        gray, width, height, head, upperBottom, upper.pitchGap, 1);
        if (lowerSeries == upperSeries) return null;
        if (aboveLower && lowerSeries && shaft[2] < 0) return lower;
        if (belowUpper && upperSeries && shaft[2] > 0) return upper;
        return null;
    }

    /** A genuine stemless oval can identify its own pitch staff through its complete ledger series. */
    private static boolean stemlessDistantLedgerEvidence(
            byte[] gray, int width, int height, Component head, float edge, float gap,
            int direction, float otherEdge, float otherGap) {
        return stemlessDistantLedgerEvidence(null, gray, width, height, head, edge, gap,
                direction, otherEdge, otherGap);
    }

    private static boolean stemlessDistantLedgerEvidence(byte[] labels,
            byte[] gray, int width, int height, Component head, float edge, float gap,
            int direction, float otherEdge, float otherGap) {
        if (gray == null || gap < 6 || gap > 64 || otherGap < 6 || otherGap > 64) return false;
        float distance = direction * (head.centerY() - edge) / gap;
        float otherDistance = direction * (otherEdge - head.centerY()) / otherGap;
        if (distance < 2.9f || distance > 4.1f || otherDistance < .9f
                || Math.abs(distance * 2 - Math.round(distance * 2)) > .22f
                || Math.abs(otherDistance * 2 - Math.round(otherDistance * 2)) < .28f) return false;
        float w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (w < gap * .95f || w > gap * 1.9f || h < gap * .62f || h > gap * 1.25f
                || w < h * 1.12f || head.minX() < 0 || head.maxX() >= width
                || head.minY() < 0 || head.maxY() >= height) return false;
        int cx = Math.round(head.centerX()), cy = Math.round(head.centerY());
        int radius = Math.max(1, Math.round(w * .12f));
        for (int x = cx - radius; x <= cx + radius; x++) {
            boolean top = false, bottom = false;
            for (int y = head.minY(); y <= cy - Math.round(h * .2f); y++)
                top |= (gray[y * width + x] & 255) < 165;
            for (int y = cy + Math.round(h * .2f); y <= head.maxY(); y++)
                bottom |= (gray[y * width + x] & 255) < 165;
            if (!top || !bottom) return false;
        }
        return MergedHeadGroups.hasRawUnisonHollowCore(gray, width, height, head)
                && HollowChordRecovery.enclosedHollowInk(gray, width, head, true)
                && attachedRawStem(gray, width, height, head, gap,
                        Math.max(1, Math.round(gap * .10f)), 170, 5, null, 1.5f) == null
                && completeContrastInterstaffLedgerSeries(labels, gray, width, height, head, edge, gap, direction)
                && !completeContrastInterstaffLedgerSeries(labels, gray, width, height, head, otherEdge, otherGap, -direction);
    }

    /** The same independent stemless chain must survive in prepared and source ink before extra admission. */
    static boolean faintStemlessLedgerAdmission(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff owner, List<Staff> staffs) {
        if (labels == null || gray == null || raw == null) return false;
        Staff principal = ownershipFrame(owner, gray, width, height, head);
        if (LedgerShaftOwnership.distantOpenHead(gray, raw, width, height, head, principal) != 0
                || LedgerShaftOwnership.firstSpaceWhole(gray, raw, width, height, head, principal)) return true;
        float gap = principal.pitchGap;
        int direction = head.centerY() > principal.bottom ? 1 : head.centerY() < principal.top ? -1 : 0;
        if (direction == 0) return false;
        float edge = direction > 0 ? principal.bottom : principal.top;
        float depth = direction * (head.centerY() - edge) / gap;
        if (depth < 2.9f || depth > 4.1f) return false;
        if (completePhysicalInterstaffLedgerSeries(gray, width, height, head, edge, gap, direction)
                && completePhysicalInterstaffLedgerSeries(raw, width, height, head, edge, gap, direction))
            return false;
        Staff neighbor = null;
        float otherEdge = 0;
        for (Staff candidate : staffs) {
            if (candidate == owner) continue;
            Staff local = ownershipFrame(candidate, gray, width, height, head);
            if (head.centerY() >= local.top && head.centerY() <= local.bottom) return false;
            float other = direction > 0 ? local.top : local.bottom;
            if (direction * (other - head.centerY()) <= 0) continue;
            if (neighbor == null || direction * (other - otherEdge) < 0) {
                neighbor = local;
                otherEdge = other;
            }
        }
        return neighbor != null
                && stemlessDistantLedgerEvidence(labels, gray, width, height, head, edge, gap,
                        direction, otherEdge, neighbor.pitchGap)
                && stemlessDistantLedgerEvidence(labels, raw, width, height, head, edge, gap,
                        direction, otherEdge, neighbor.pitchGap);
    }

    /** A short shaft ending just before its own staff can still prove the complete ledger series. */
    private static boolean nearBoundaryStemmedLedgerEvidence(
            byte[] gray, int width, int height, Component head, float edge, float gap,
            int direction, float otherEdge, float otherGap) {
        if (gray == null || gap < 6 || gap > 64 || otherGap < 6 || otherGap > 64) return false;
        float ownDistance = direction * (head.centerY() - edge);
        float otherDistance = direction * (otherEdge - head.centerY());
        if (Math.abs(ownDistance / gap - 3.5f) > .12f || otherDistance < otherGap * .9f
                || ownDistance <= otherDistance) return false;
        if (!printedFilledOval(gray, width, head, gap)) return false;
        int[] shaft = attachedRawStem(gray, width, height, head, gap);
        if (shaft == null || shaft[2] != -direction
                || direction * (shaft[1] - edge) < 0
                || direction * (shaft[1] - edge) > gap * .4f) return false;
        return completePhysicalInterstaffLedgerSeries(gray, width, height, head, edge, gap, direction)
                && !completePhysicalInterstaffLedgerSeries(gray, width, height, head, otherEdge, otherGap, -direction);
    }

    /** Across separate printed systems, a complete independent chain outweighs a short shaft's direction. */
    private static boolean systemBoundaryLedgerEvidence(
            byte[] gray, int width, int height, Component head, float edge, float gap,
            int direction, float otherEdge, float otherGap) {
        if (gray == null || gap < 6 || gap > 64 || otherGap < 6 || otherGap > 64) return false;
        float depth = direction * (head.centerY() - edge) / gap;
        float otherDistance = direction * (otherEdge - head.centerY());
        if (depth < 2.4f || depth > 3.6f || otherDistance < gap * 1.9f
                || otherDistance > depth * gap + 1
                || Math.abs(depth * 2 - Math.round(depth * 2)) > .22f) return false;
        float w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (w < gap * .95f || w > gap * 1.9f || h < gap * .62f || h > gap * 1.25f
                || w < h * 1.12f || head.minX() < 0 || head.maxX() >= width
                || head.minY() < 0 || head.maxY() >= height) return false;
        if (!completePhysicalInterstaffLedgerSeries(gray, width, height, head, edge, gap, direction)
                || completePhysicalInterstaffLedgerSeries(gray, width, height, head, otherEdge, otherGap, -direction))
            return false;
        int[] shaft = attachedRawStem(gray, width, height, head, gap,
                Math.max(1, Math.round(gap * .10f)), 170, 5, null, 1.35f);
        if (shaft != null) {
            // Do not interpret a stem descending into the next system as an isolated local note.
            return direction * (otherEdge - shaft[1]) >= gap * .1f
                    && printedFilledOval(gray, width, head, gap);
        }
        int cx = Math.round(head.centerX()), cy = Math.round(head.centerY());
        int radius = Math.max(1, Math.round(w * .12f));
        for (int x = cx - radius; x <= cx + radius; x++) {
            boolean top = false, bottom = false;
            for (int y = head.minY(); y <= cy - Math.round(h * .2f); y++)
                top |= (gray[y * width + x] & 255) < 165;
            for (int y = cy + Math.round(h * .2f); y <= head.maxY(); y++)
                bottom |= (gray[y * width + x] & 255) < 165;
            if (!top || !bottom) return false;
        }
        return MergedHeadGroups.hasRawUnisonHollowCore(gray, width, height, head)
                && HollowChordRecovery.enclosedHollowInk(gray, width, head, true);
    }

    /** Preserve the dark proof, allowing independent contrast only at every required printed phase. */
    static boolean completeContrastInterstaffLedgerSeries(byte[] labels, byte[] gray,
            int width, int height, Component head, float edge, float gap, int direction) {
        if (completePhysicalInterstaffLedgerSeries(gray, width, height, head, edge, gap, direction)) return true;
        if (labels == null || gray == null || gap < 6 || gap > 64) return false;
        float depth = direction * (head.centerY() - edge) / gap;
        if (!Float.isFinite(depth) || depth < 1 || depth > 8) return false;
        int count = (int) Math.floor(depth + .18f);
        for (int rule = 1; rule <= count; rule++) {
            float line = edge + direction * rule * gap;
            if (!physicalInterstaffLedgerRules(gray, width, height, head, line - direction * gap, gap,
                    direction, 1, .18f, .18f)
                    && !faintPhysicalInterstaffLedgerRule(labels, gray, width, height, head, line, gap)) return false;
        }
        return count >= 1;
    }

    static boolean completePhysicalInterstaffLedgerSeries(
            byte[] gray,
            int width,
            int height,
            Component head,
            float edge,
            float gap,
            int direction) {
        float distance = (head.centerY() - edge) * direction / gap;
        if (!Float.isFinite(distance) || distance < 1 || distance > 8) return false;
        int required = (int) Math.floor(distance + .18f);
        return required >= 1 && required <= 8
                && physicalInterstaffLedgerRules(
                        gray, width, height, head, edge, gap, direction, required, .18f, .18f);
    }

    static boolean physicalInterstaffLedgerRules(
            byte[] gray, int width, int height, Component head,
            float edge, float gap, int direction, int required, float tolerance, float wing) {
        int left = Math.max(0, Math.round(head.minX() - gap * .3f));
        int right = Math.min(width - 1, Math.round(head.maxX() + gap * .3f));
        int margin = Math.max(1, Math.round(gap * wing));
        for (int rule = 1; rule <= required; rule++) {
            float line = edge + direction * rule * gap;
            boolean found = false;
            for (int y = Math.max(0, Math.round(line - gap * tolerance));
                    y <= Math.min(height - 1, Math.round(line + gap * tolerance));
                    y++) {
                int ink = 0, l = 0, r = 0;
                for (int x = left; x <= right; x++)
                    if ((gray[y * width + x] & 255) < 165) {
                        ink++;
                        if (x < head.minX() && ShadedLedgerRule.thin(gray, width, height, x, y, gap))
                            l++;
                        if (x > head.maxX() && ShadedLedgerRule.thin(gray, width, height, x, y, gap))
                            r++;
                    }
                if (ink >= (right - left + 1) * .85f
                        && l >= margin
                        && r >= margin
                        && shortLedgerRule(gray, width, y, head, gap)) {
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    }

    private static boolean completeSecondLowerLedgerRules(
            byte[] gray, int width, int height, Component head, float bottom, float gap) {
        int left = Math.max(0, Math.round(head.minX() - gap * .3f));
        int right = Math.min(width - 1, Math.round(head.maxX() + gap * .3f));
        int margin = Math.max(1, Math.round(gap * .18f));
        for (int rule = 1; rule <= 2; rule++) {
            float line = bottom + rule * gap;
            boolean found = false;
            for (int y = Math.max(0, Math.round(line - gap * .18f));
                    y <= Math.min(height - 1, Math.round(line + gap * .18f));
                    y++) {
                int ink = 0, l = 0, r = 0;
                for (int x = left; x <= right; x++)
                    if ((gray[y * width + x] & 255) < 165) {
                        ink++;
                        if (x < head.minX() && ShadedLedgerRule.thin(gray, width, height, x, y, gap))
                            l++;
                        if (x > head.maxX() && ShadedLedgerRule.thin(gray, width, height, x, y, gap))
                            r++;
                    }
                if (ink >= (right - left + 1) * .85f
                        && l >= margin
                        && r >= margin
                        && shortLedgerRule(gray, width, y, head, gap)) {
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    }

    /** Complete distant lower rails may cross another head; both exposed flanks stay thin. */
    static boolean completeLowerLedgerChain(
            byte[] gray, int width, int height, Component head, Staff staff) {
        if (gray == null) return false;
        float gap = staff.pitchGap, distance = (head.centerY() - staff.pitchBottom) / gap;
        if (distance <= 4.5f || distance > 12f) return false;
        int required = Math.max(0, (int) Math.ceil(distance - .65f) - 1);
        if (required < 4) return false;
        int left = Math.max(0, Math.round(head.minX() - gap * .3f));
        int right = Math.min(width - 1, Math.round(head.maxX() + gap * .3f));
        int margin = Math.max(1, Math.round(gap * .18f));
        for (int rule = 1; rule <= required; rule++) {
            float line = staff.pitchBottom + rule * gap;
            boolean found = false;
            for (int y = Math.max(0, Math.round(line - gap * .18f));
                    y <= Math.min(height - 1, Math.round(line + gap * .18f));
                    y++) {
                int ink = 0, l = 0, r = 0;
                for (int x = left; x <= right; x++)
                    if ((gray[y * width + x] & 255) < 165) {
                        ink++;
                        if (x < head.minX() && ShadedLedgerRule.thin(gray, width, height, x, y, gap))
                            l++;
                        if (x > head.maxX() && ShadedLedgerRule.thin(gray, width, height, x, y, gap))
                            r++;
                    }
                if (ink >= (right - left + 1) * .85f
                        && l >= margin
                        && r >= margin
                        && shortLedgerRule(gray, width, y, head, gap)) {
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    }

    static boolean completeUpperLedgerChain(
            byte[] gray, int width, int height, Component head, Staff staff) {
        if (gray == null) return false;
        float gap = staff.pitchGap, distance = (staff.pitchBottom - 4 * gap - head.centerY()) / gap;
        if (distance <= 4.5f || distance > MAX_HEAD_LEDGER_GAPS) return false;
        int required = Math.max(0, (int) Math.ceil(distance - .65f) - 1);
        if (required < 4) return false;
        int left = Math.max(0, Math.round(head.minX() - gap * .3f));
        int right = Math.min(width - 1, Math.round(head.maxX() + gap * .3f));
        int margin = Math.max(1, Math.round(gap * .18f));
        for (int rule = 1; rule <= required; rule++) {
            float line = staff.pitchBottom - 4 * gap - rule * gap;
            boolean found = false;
            for (int y = Math.max(0, Math.round(line - gap * .18f));
                    y <= Math.min(height - 1, Math.round(line + gap * .18f));
                    y++) {
                int ink = 0, l = 0, r = 0;
                for (int x = left; x <= right; x++)
                    if ((gray[y * width + x] & 255) < 165) {
                        ink++;
                        if (x < head.minX() && ShadedLedgerRule.thin(gray, width, height, x, y, gap))
                            l++;
                        if (x > head.maxX() && ShadedLedgerRule.thin(gray, width, height, x, y, gap))
                            r++;
                    }
                if (ink >= (right - left + 1) * .85f
                        && l >= margin
                        && r >= margin
                        && shortLedgerRule(gray, width, y, head, gap)) {
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    }

    static boolean completeFourUpperLedgerChain(
            byte[] gray, int width, int height, Component head, Staff staff) {
        if (gray == null) return false;
        float gap = staff.pitchGap, distance = (staff.pitchBottom - 4 * gap - head.centerY()) / gap;
        if (distance <= 4.5f || distance > 4.65f) return false;
        // The near-boundary route still needs four observed physical rules, not a reduced count.
        int required = 4;
        int left = Math.max(0, Math.round(head.minX() - gap * .3f));
        int right = Math.min(width - 1, Math.round(head.maxX() + gap * .3f));
        int margin = Math.max(1, Math.round(gap * .18f));
        for (int rule = 1; rule <= required; rule++) {
            float line = staff.pitchBottom - 4 * gap - rule * gap;
            boolean found = false;
            for (int y = Math.max(0, Math.round(line - gap * .18f));
                    y <= Math.min(height - 1, Math.round(line + gap * .18f));
                    y++) {
                int ink = 0, l = 0, r = 0;
                for (int x = left; x <= right; x++)
                    if ((gray[y * width + x] & 255) < 165) {
                        ink++;
                        if (x < head.minX() && ShadedLedgerRule.thin(gray, width, height, x, y, gap))
                            l++;
                        if (x > head.maxX() && ShadedLedgerRule.thin(gray, width, height, x, y, gap))
                            r++;
                    }
                if (ink >= (right - left + 1) * .85f
                        && l >= margin
                        && r >= margin
                        && shortLedgerRule(gray, width, y, head, gap)) {
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    }

    static int innerLedgerCount(
            byte[] gray, int width, int height, Component head, Staff staff) {
        if (gray == null) return 0;
        staff = ownershipFrame(staff, gray, width, height, head);
        float gap = staff.pitchGap;
        boolean above = head.centerY() < staff.pitchBottom - gap * 4;
        float outer = above ? staff.pitchBottom - gap * 4 : staff.pitchBottom;
        float direction = above ? -1 : 1;
        int left = Math.max(0, Math.round(head.minX() - gap * .3f));
        int right = Math.min(width - 1, Math.round(head.maxX() + gap * .3f));
        // A ledger just beside the note belongs to its written pitch position,
        // rather than the intervening chain. A fractional center error cannot
        // turn that adjacent rule into stronger remote-staff evidence.
        int depth = Math.round(direction * (head.centerY() - outer) * 2 / gap);
        int innerRules = Math.max(0, (depth - 2) / 2);
        int count = 0;
        for (int rule = 1; rule <= innerRules; rule++) {
            float line = outer + direction * rule * gap;
            boolean found = false;
            for (int y = Math.max(0, Math.round(line - gap * .18f));
                    y <= Math.min(height - 1, Math.round(line + gap * .18f));
                    y++) {
                int ink = 0, leftInk = 0, rightInk = 0;
                for (int x = left; x <= right; x++)
                    if ((gray[y * width + x] & 255) < 165) {
                        ink++;
                        if (x < head.minX()) leftInk++;
                        if (x > head.maxX()) rightInk++;
                    }
                int margin = Math.max(1, Math.round(gap * .18f));
                if (ink >= (right - left + 1) * .85f
                        && leftInk >= margin
                        && rightInk >= margin
                        && shortLedgerRule(gray, width, y, head, gap)) found = true;
            }
            if (found) count++;
        }
        return count;
    }

    static int extendedLedgerColumn(byte[] ink, int w, int h, int x, int y, int end, float gap) {
        if (ink == null || ink.length != (long) w*h || !(gap >= 10 && gap <= 24)
                || x < 2.5f*gap || x + 2.5f*gap >= w || y < gap || y + 5*gap >= h
                || end < y + .8f*gap || end > y + 3.5f*gap) return 0;
        boolean stacked = end <= y + 1.4f * gap;
        if (!stacked && end < y + 1.7f * gap) return 0;
        boolean centered = (stacked || end >= y + 2.6f * gap)
                && throughLedger(ink, w, x, y, gap)
                && (!stacked || throughLedger(ink, w, x, end, gap))
                && widenedLedgerBase(ink, w, x, stacked ? end : y, gap);
        if (stacked && !centered) return 0;
        // Shaded paper can be darker than the ordinary shaft cutoff.
        int shaftInk = centered ? 110 : 145;
        int finish = end + Math.round(.65f*gap);
        boolean joined = false;
        for (int d = Math.round(.32f*gap); d <= .86f*gap; d++) {
            int hits = 0;
            for (int row = y; row <= finish; row++) if ((ink[row*w+x-d]&255) < shaftInk) hits++;
            if (hits >= .86f*(finish-y+1)) { joined = true; break; }
        }
        if (!joined) return 0;
        if (centered) return stacked ? 12 : 10;
        int radius = Math.round(.82f*gap);
        int first = h, last = -1;
        int middle = 0;
        for (int d = 1; d <= gap; d++) if ((ink[y*w+x+d]&255) < 145) middle = d;
        for (int row = y - Math.round(.25f*gap); row <= y + .81f*gap; row++) {
            int hits = 0, outer = 0, p = row*w+x;
            for (int d = -radius; d <= radius; d++) if ((ink[p+d]&255) < 145) hits++;
            if (hits < .82f*(2*radius+1)) continue;
            int wing = 0;
            for (int d = 1; d <= gap * 1.2f; d++) if ((ink[p+d]&255) < 145) wing = d;
            if (row < y + .28f*gap || wing < middle + .14f*gap) continue;
            for (int d = Math.round(1.38f*gap); d <= 1.85f*gap; d++)
                if ((ink[p-d]&255) < 150 || (ink[p+d]&255) < 150) outer++;
            if (outer > .18f*gap) continue;
            if (last >= 0 && row-last > 2) return 0;
            first = Math.min(first,row);
            last = row;
        }
        if (last < 0 || last-first > .58f*gap) return 0;
        float ledger = .5f*(first+last);
        if (ledger-y < .32f*gap || ledger-y > .76f*gap || last-first < 1) return 0;
        int near = Math.round(1.3f*gap), far = Math.round(2.2f*gap);
        for (int side : new int[]{-1,1}) {
            boolean ruled = false;
            for (int row = Math.round(ledger + .85f*gap); row <= ledger + 1.67f*gap; row++) {
                int hits = 0;
                for (int d = near; d <= far; d++) if ((ink[row*w+x+side*d]&255) < 150) hits++;
                if (hits >= .76f*(far-near+1)) { ruled = true; break; }
            }
            if (!ruled) return 0;
        }
        return 11;
    }

    // Count a through-ledger only if both wings terminate before the staff
    // flanks. The rule below must extend across both flanks at the same level.
    private static boolean throughLedger(byte[] ink, int w, int x, int y, float gap) {
        int span = Math.round(.9f * gap), flank = Math.round(1.47f * gap);
        int rows = 0;
        for (int j = -Math.round(.22f * gap); j <= .22f * gap; j++) {
            int p = (y + j) * w + x;
            int paper = Math.min(ink[p - flank] & 255, ink[p + flank] & 255);
            int threshold = Math.min(145, paper - 35);
            int dark = 0;
            for (int i = -span; i <= span; i++)
                if ((ink[p + i] & 255) < threshold) dark++;
            rows = paper >= 125 && dark >= .90f * (2 * span + 1) ? rows + 1 : 0;
            if (rows >= 2) return true;
        }
        return false;
    }

    private static boolean widenedLedgerBase(byte[] ink, int w, int x, int y, float gap) {
        int near = Math.round(1.4f * gap), far = Math.round(2.18f * gap);
        int a = -1, b = -1;
        for (int j = Math.round(1.08f * gap); j <= 1.78f * gap; j++) {
            int p = (y + j) * w + x, left = 0, right = 0;
            for (int d = near; d <= far; d++) {
                if ((ink[p - d] & 255) < 110) left++;
                if ((ink[p + d] & 255) < 110) right++;
            }
            if (left >= .8f * (far - near + 1)) a = j;
            if (right >= .8f * (far - near + 1)) b = j;
            if (a >= 0 && b >= 0 && Math.abs(a - b) <= .22f * gap) return true;
        }
        return false;
    }

    static boolean attachedDyadLedgerWing(
            byte[] ink, int width, int height, Component head, float ledger, float gap) {
        int row = Math.round(ledger), flank = Math.round(gap * .30f);
        int minimum = Math.max(2, Math.round(gap * .16f));
        if (row - flank < 0 || row + flank >= height
                || head.minX() - minimum < 0 || head.maxX() + minimum >= width) return false;
        for (int direction : new int[] {-1, 1}) {
            int edge = direction < 0 ? head.minX() : head.maxX();
            int connected = 0;
            for (int offset = 1; offset <= minimum; offset++) {
                int pixel = row * width + edge + direction * offset;
                int tone = ink[pixel] & 255;
                if (tone >= 195 || (ink[pixel - flank * width] & 255) <= tone + 28
                        || (ink[pixel + flank * width] & 255) <= tone + 28) break;
                connected++;
            }
            if (connected == minimum) return true;
        }
        return false;
    }

    static int expandedDyadStem(byte[] ink, int width, int height, Component head, float gap) {
        int top = head.minY() - Math.round(gap * 1.82f);
        int end = head.minY() - Math.round(gap * .22f);
        int flank = Math.round(gap * .22f), radius = Math.round(gap * .21f);
        if (top < 0 || end >= height || head.maxX() - radius - flank < 0
                || head.maxX() + radius + flank >= width) return -1;
        for (int x = head.maxX() - radius; x <= head.maxX() + radius; x++) {
            int narrow = 0;
            for (int y = top; y <= end; y++) {
                int row = y * width;
                int paper = Math.min(ink[row + x - flank] & 255, ink[row + x + flank] & 255);
                if (paper - (ink[row + x] & 255) >= 18) narrow++;
            }
            if (narrow >= (end - top + 1) * .64f) return x;
        }
        return -1;
    }

    /** A nearby detached slur does not extend the first ledger through a filled head. */
    static boolean expandedFirstUpperLedger(byte[] gray, byte[] raw, int width, int height,
            Component head, float bottom, float gap) {
        if (!sameRaster(gray, raw) || gap < 12 || gap > 24) return false;
        float phase = (bottom - head.centerY()) * 2 / gap - 10;
        if (phase < .50f || phase > .98f) return false;
        float expectedTop = bottom - 4 * gap;
        float prepared = expandedFirstUpperLedgerRow(gray, width, height, head, expectedTop, gap);
        if (!Float.isFinite(prepared)) return false;
        float original = expandedFirstUpperLedgerRow(raw, width, height, head, expectedTop, gap);
        return Math.abs(prepared - original) <= .12f * gap;
    }

    private static float expandedFirstUpperLedgerRow(byte[] ink, int width, int height,
            Component head, float expectedTop, float gap) {
        if (!FilledSparseBeamHead.completeInterior(ink, width, height, head.centerX(), head.centerY(), gap))
            return Float.NaN;
        float top = printedLedgerLine(ink, width, height, head, expectedTop, gap, false);
        float line = printedLedgerLine(ink, width, height, head, head.centerY(), gap, false);
        if (!Float.isFinite(top) || !Float.isFinite(line)
                || top - line < 1.20f * gap || top - line > 1.50f * gap
                || Math.abs(line - head.centerY()) > .12f * gap
                || shortLedgerRule(ink, width, Math.round(top), head, gap)) return Float.NaN;
        int center = Math.round(head.centerX());
        int limit = Math.round(gap * 1.20f), minimum = Math.round(gap * .64f);
        if (center - limit < 0 || center + limit >= width) return Float.NaN;
        int row = Math.round(line) * width + center;
        if ((ink[row] & 255) >= 165) return Float.NaN;
        for (int direction : new int[] {-1, 1}) {
            int run = 0;
            while (run < limit && (ink[row + (run + 1) * direction] & 255) < 165) run++;
            if (run < minimum || run == limit) return Float.NaN;
        }
        return line;
    }

    /** A wide or inclined first ledger still crosses the filled head, even if the staff phase rounds high. */
    static boolean pairedRaisedFirstUpperLedger(
            byte[] gray, byte[] raw, int width, int height, Component head, float bottom, float gap) {
        if (!sameRaster(gray, raw) || gray == raw || gap < 12 || gap > 24) return false;
        float distance = (bottom - head.centerY()) / gap - 4;
        if (distance < 1.29f || distance > 1.70f) return false;
        float a = raisedFirstUpperLedger(gray, width, height, head, bottom, gap);
        float b = raisedFirstUpperLedger(raw, width, height, head, bottom, gap);
        return Math.abs(a - b) <= gap * .13f;
    }

    private static float raisedFirstUpperLedger(
            byte[] ink, int width, int height, Component head, float bottom, float gap) {
        var frame = PrintedDirectionStaff.printedRules(ink, width, height, head.centerX(), bottom, gap);
        if (frame == null || Math.abs(frame[0] - bottom) > gap * .38f
                || Math.abs(frame[1] - gap) > gap * .10f
                || !FilledSparseBeamHead.completeInterior(ink, width, height, head.centerX(), head.centerY(), gap))
            return Float.NaN;
        float top = frame[0] - 4 * frame[1];
        int low = Math.round(head.centerY() - gap * .34f), high = Math.round(head.centerY() + gap * .17f);
        int left = shortUpperLedgerWing(ink, width, height, head.minX() - 1, -1, low, high, gap);
        int right = shortUpperLedgerWing(ink, width, height, head.maxX() + 1, 1, low, high, gap);
        if (left < 0 || right < 0 || Math.abs(left - right) > gap * .25f) return Float.NaN;
        float row = (left + right) * .5f;
        float lift = (top - row) / frame[1];
        if (Math.abs(row - head.centerY()) > gap * .23f || lift < 1.43f || lift > 1.77f)
            return Float.NaN;
        // An intermediate short rule would make this the second ledger, not the first.
        int middle = Math.round((row + top) * .5f), radius = Math.round(gap * .17f);
        int widthOutside = Math.round(gap * .39f);
        for (int y = middle - radius; y <= middle + radius; y++) {
            int leftInk = 0, rightInk = 0;
            for (int d = 1; d <= widthOutside; d++) {
                if ((ink[y * width + head.minX() - d] & 255) < 180) leftInk++;
                if ((ink[y * width + head.maxX() + d] & 255) < 180) rightInk++;
            }
            if (Math.min(leftInk, rightInk) >= widthOutside * .82f) return Float.NaN;
        }
        return row;
    }

    static int shortUpperLedgerWing(
            byte[] ink, int width, int height, int edge, int direction, int low, int high, float gap) {
        int flank = Math.round(gap * .23f), length = Math.round(gap * .39f);
        int far = edge + direction * Math.round(gap * .96f);
        if (Math.min(edge, far) < 0 || Math.max(edge, far) >= width
                || low - flank < 0 || high + flank >= height) return -1;
        int best = -1, bestWeight = 0;
        for (int y = low; y <= high; y++) {
            // The far probe can land on the next stem or ledger. A continuous paper
            // gap beyond the wing still proves that this stroke ends before it.
            if ((ink[y * width + far] & 255) < 185) {
                int blank = 0, required = Math.max(3, Math.round(gap * .22f));
                for (int x = edge + direction * length; x != far; x += direction) {
                    blank = (ink[y * width + x] & 255) >= 185 ? blank + 1 : 0;
                    if (blank >= required) break;
                }
                if (blank < required) continue;
            }
            int hits = 0, weight = 0;
            for (int i = 0; i < length; i++) {
                int at = y * width + edge + direction * i;
                int tone = ink[at] & 255;
                int contrast = Math.min(ink[at - flank * width] & 255, ink[at + flank * width] & 255) - tone;
                if (tone <= 195 && contrast >= 14) {
                    hits++;
                    weight += contrast;
                }
            }
            if (hits >= length * .82f && weight > bestWeight) {
                best = y;
                bestWeight = weight;
            }
        }
        return best;
    }

    /** Count short rows from the actual staff top when the head sits on an expanded ledger. */
    static boolean expandedUpperLedgerLine(byte[] gray, byte[] raw, int width, int height,
            Component head, float bottom, float gap, int step) {
        if (step < 15 || step > 23 || step % 2 == 0 || gap < 12 || gap > 24
                || !sameRaster(gray, raw)) return false;
        int lineStep = step - 1;
        float phase = (bottom - head.centerY()) * 2 / gap - lineStep;
        if (phase < .50f || phase > .90f) return false;
        int count = (lineStep - 8) / 2;
        float expectedTop = bottom - 4 * gap;
        var prepared = expandedUpperLedgerRows(gray, width, height, head, expectedTop, gap, count);
        if (prepared == null) return false;
        var original = expandedUpperLedgerRows(raw, width, height, head, expectedTop, gap, count);
        if (original == null) return false;
        for (int i = 0; i < count; i++)
            if (Math.abs(prepared[i] - original[i]) > gap * .12f) return false;
        return true;
    }

    /** A phrase stroke can cover the left wing of a ledger crossed by the head's downstem. */
    static boolean crossedFourthUpperLedger(byte[] prepared, byte[] original,
            int width, int height, Component head, float bottom, float gap) {
        float heightAboveStaff = (bottom - head.centerY()) / gap - 4;
        if (gap < 12 || gap > 24 || heightAboveStaff < 3.72f || heightAboveStaff > 4.32f
                || !sameRaster(prepared, original)) return false;
        float[] rawRows = crossedFourthUpperLedgerRows(original, width, height, head, bottom, gap);
        if (rawRows == null) return false;
        float[] preparedRows = crossedFourthUpperLedgerRows(prepared, width, height, head, bottom, gap);
        if (preparedRows == null) return false;
        for (int i = 0; i < rawRows.length; i++)
            if (Math.abs(rawRows[i] - preparedRows[i]) > gap * .15f) return false;
        return true;
    }

    private static float[] crossedFourthUpperLedgerRows(byte[] ink, int width, int height,
            Component head, float bottom, float gap) {
        float[] staff = PrintedDirectionStaff.printedRules(ink, width, height, head.centerX(), bottom, gap);
        if (staff == null || Math.abs(staff[1] - gap) > gap * .07f) return null;
        gap = staff[1];
        float top = staff[0] - 4 * gap;
        if (!FilledSparseBeamHead.completeInterior(ink, width, height, head.centerX(), head.centerY(), gap))
            return null;
        int[] shaft = StemAttachmentEvidence.attachedRawStem(ink, width, height, head, gap, 2, 170);
        if (shaft == null || shaft[2] != 1 || shaft[1] < top + gap * 1.5f
                || Math.abs(shaft[0] - head.minX()) > gap * .16f) return null;
        int wingStart = head.maxX() + 1, wingEnd = head.maxX() + Math.round(gap * .19f);
        int flank = Math.round(gap * .37f);
        float outer = RemoteLedgerEvidence.ledgerLineWithSingleWing(ink, width, height, head, head.centerY(), gap);
        if (!Float.isFinite(outer) || Math.abs(outer - head.centerY()) > gap * .13f
                || wingEnd >= width || outer - flank < 0 || outer + flank >= height) return null;
        int y = Math.round(outer);
        for (int x = wingStart; x <= wingEnd; x++) {
            int tone = ink[y * width + x] & 255;
            if (tone >= 170 || (ink[(y - flank) * width + x] & 255) < tone + 28
                    || (ink[(y + flank) * width + x] & 255) < tone + 28) return null;
        }

        float[] rows = new float[5];
        rows[0] = top;
        rows[4] = outer;
        for (int i = 1; i <= 3; i++) {
            int row = crossedInnerLedgerRow(ink, width, height, head, shaft[0], top - i * gap, gap, .30f, false);
            if (row < 0) return null;
            rows[i] = row;
        }
        return spacedCrossedLedgerRows(rows, gap) ? rows : null;
    }

    private static int crossedInnerLedgerRow(byte[] ink, int width, int height, Component head,
            int shaft, float expected, float gap, float shaftClearance, boolean adjacentLedgers) {
        int left = shaft + Math.round(gap * shaftClearance), right = Math.round(head.centerX() + gap * .39f);
        if (left < 0 || right >= width || right - left + 1 < Math.round(gap * .72f)) return -1;
        int radius = Math.round(gap * .19f), center = Math.round(expected);
        int best = -1, mostSupport = 0;
        for (int row = Math.max(1, center - radius); row <= Math.min(height - 2, center + radius); row++) {
            if ((ink[row * width + shaft] & 255) >= 170
                    || !shortLedgerRule(ink, width, row, head, gap)
                            && (!adjacentLedgers || !rightLedgerEnd(ink, width, row, head, gap))) continue;
            int support = 0;
            for (int x = left; x <= right; x++) {
                if ((ink[row * width + x] & 255) < 165
                        && ShadedLedgerRule.thin(ink, width, height, x, row, gap)) support++;
            }
            if (support > mostSupport) {
                mostSupport = support;
                best = row;
            }
        }
        return mostSupport >= (right - left + 1) * .88f ? best : -1;
    }

    /** The lowest ledger can abut preceding short rules and still end beside this shaft. */
    private static boolean rightLedgerEnd(byte[] ink, int width, int row, Component head, float gap) {
        int left = Math.round(head.centerX() + .64f * gap);
        int right = Math.round(head.centerX() + .93f * gap);
        if (right >= width) return false;
        for (int x = left; x <= right; x++)
            if ((ink[row * width + x] & 255) < 165) return false;
        return true;
    }

    private static boolean spacedCrossedLedgerRows(float[] rows, float gap) {
        for (int i = 1; i < rows.length; i++) {
            float spacing = (rows[i - 1] - rows[i]) / gap;
            if (spacing < .78f || spacing > 1.28f) return false;
        }
        return true;
    }

    /** A filled head can sit just above three short rules crossed by its own shaft. */
    static float[] crossedThirdUpperLedgerSpace(byte[] gray, byte[] raw,
            int width, int height, Component head, float bottom, float gap, boolean beamedBass) {
        float phase = 16 - (bottom - head.centerY()) * 2 / gap;
        if (gap < 12 || gap > 24 || phase < .10f || phase > .50f || !sameRaster(gray, raw)) return null;
        float[] original = crossedThirdUpperLedgerRows(raw, width, height, head, bottom, gap, Float.NaN);
        if (original == null) return null;
        // A dense beam can obscure a rule in the prepared frame. The original supplies
        // the staff top, while the prepared head, shaft and all three ledgers still have to match.
        float[] prepared = crossedThirdUpperLedgerRows(gray, width, height, head, bottom, gap,
                beamedBass ? original[0] : Float.NaN);
        if (prepared == null) return null;
        for (int i = 0; i < original.length; i++)
            if (Math.abs(prepared[i] - original[i]) > gap * .15f) return null;
        return prepared;
    }

    private static float[] crossedThirdUpperLedgerRows(byte[] ink, int width, int height,
            Component head, float bottom, float gap, float originalTop) {
        float[] staff = PrintedDirectionStaff.printedRules(ink, width, height, head.centerX(), bottom, gap);
        float top = originalTop;
        if (staff != null && Math.abs(staff[1] - gap) <= gap * .07f) {
            gap = staff[1];
            top = staff[0] - 4 * gap;
        }
        if (!Float.isFinite(top)) return null;
        int[] shaft = StemAttachmentEvidence.attachedRawStem(ink, width, height, head, gap, 2, 170);
        if (shaft == null || shaft[2] != 1 || shaft[1] < top + 1.55f * gap
                || Math.abs(shaft[0] - head.minX()) > .16f * gap
                || !FilledSparseBeamHead.completeInterior(ink, width, height, head.centerX(), head.centerY(), gap)
                || Float.isFinite(RemoteLedgerEvidence.ledgerLineWithSingleWing(ink, width, height, head, head.centerY(), gap))) return null;
        int first = crossedInnerLedgerRow(ink, width, height, head, shaft[0], top - gap, gap, .24f, true);
        int second = crossedInnerLedgerRow(ink, width, height, head, shaft[0], top - 2 * gap, gap, .24f, false);
        int near = wingBelowFilledHead(ink, width, height, head, shaft[0], gap);
        if (first < 0 || second < 0 || near < 0) return null;
        float[] rows = {top, first, second, near};
        return spacedCrossedLedgerRows(rows, gap) ? rows : null;
    }

    /** The head can cover the right end of the uppermost rule, leaving its left wing exposed. */
    private static int wingBelowFilledHead(byte[] ink, int width, int height,
            Component head, int shaft, float gap) {
        int left = head.minX() - Math.round(.31f * gap);
        int right = Math.round(head.centerX() + .29f * gap);
        int flank = Math.round(.32f * gap);
        int start = Math.max(head.maxY(), Math.round(head.centerY() + .53f * gap));
        int end = Math.round(head.centerY() + .74f * gap);
        if (left < 0 || right >= width || start < flank || end + flank >= height) return -1;
        int best = -1, strongest = 0;
        for (int y = start; y <= end; y++) {
            if (!shortLedgerRule(ink, width, y, head, gap)) continue;
            int contrast = 0;
            for (int x = left; x < Math.min(shaft, head.minX()); x++) {
                int tone = ink[y * width + x] & 255;
                int paper = Math.min(ink[(y - flank) * width + x] & 255,
                        ink[(y + flank) * width + x] & 255);
                if (tone < 165 && paper >= tone + 25) contrast += paper - tone;
            }
            int dark = 0;
            for (int x = left; x <= right; x++) if ((ink[y * width + x] & 255) < 165) dark++;
            if (contrast > strongest && contrast >= (head.minX() - left) * 35
                    && dark >= (right - left + 1) * .90f) {
                best = y;
                strongest = contrast;
            }
        }
        return best;
    }

    private static float[] expandedUpperLedgerRows(byte[] ink, int width, int height,
            Component head, float expectedTop, float gap, int count) {
        if (!FilledSparseBeamHead.completeInterior(ink, width, height, head.centerX(), head.centerY(), gap))
            return null;
        float top = printedLedgerLine(ink, width, height, head, expectedTop, gap, false);
        if (!Float.isFinite(top) || shortLedgerRule(ink, width, Math.round(top), head, gap)) return null;
        var rows = new float[count];
        float prior = top;
        for (int i = 0; i < count; i++) {
            float expected = i == count - 1 ? head.centerY() : prior - gap;
            float row = printedLedgerLine(ink, width, height, head, expected, gap, i == count - 1);
            float spacing = (prior - row) / gap;
            if (!Float.isFinite(row) || spacing < .83f || spacing > 1.24f
                    || !shortLedgerRule(ink, width, Math.round(row), head, gap)) return null;
            rows[i] = row;
            prior = row;
        }
        if (Math.abs(prior - head.centerY()) > gap * .13f) return null;
        return rows;
    }

    static NoteArticulationDetector.LedgerRows pairedOccupiedUpperLedgerRows(
            byte[] prepared, byte[] original, int width, int height, Component head, float top, float gap) {
        if (gap < 12 || gap > 24 || top - head.centerY() < gap * 1.8f || top - head.centerY() > gap * 2.5f)
            return null;
        var ready = expandedUpperLedgerRows(prepared, width, height, head, top, gap, 2);
        if (ready == null) return null;
        var source = expandedUpperLedgerRows(original, width, height, head, top, gap, 2);
        return source != null && Math.abs(ready[0] - source[0]) <= gap * .12f
                && Math.abs(ready[1] - source[1]) <= gap * .12f
                ? new NoteArticulationDetector.LedgerRows(source[1], source[0]) : null;
    }

    /** Ending brackets and long beams do not identify a ledger pitch. */
    static boolean shortLedgerRule(
            byte[] gray, int width, int y, Component head, float gap) {
        int center = Math.max(0, Math.min(width - 1, Math.round(head.centerX())));
        if ((gray[y * width + center] & 255) >= 165) return false;
        int left = center, right = center, limit = Math.max(4, Math.round(gap * 4.5f));
        while (left > 0 && center - left <= limit && (gray[y * width + left - 1] & 255) < 165)
            left--;
        while (right + 1 < width
                && right - center <= limit
                && (gray[y * width + right + 1] & 255) < 165) right++;
        return right - left + 1 <= limit;
    }

    static int attachedStemReach(
            byte[] labels, int width, int height, Component head, float gap, boolean upward) {
        return attachedStemReach(labels, width, height, head, gap, upward, 0);
    }

    static int attachedStemReach(
            byte[] labels, int width, int height, Component head, float gap, boolean upward, int start) {
        int left = Math.max(start, Math.round(head.minX() - gap * .42f));
        int right = Math.min(width - 1, Math.round(head.maxX() + gap * .42f));
        int first = upward ? head.minY() - 1 : head.maxY() + 1;
        int limit =
                upward
                        ? Math.max(0, Math.round(head.centerY() - gap * 4.8f))
                        : Math.min(height - 1, Math.round(head.centerY() + gap * 4.8f));
        int reach = 0, blanks = 0;
        for (int y = first; upward ? y >= limit : y <= limit; y += upward ? -1 : 1) {
            boolean stem = false;
            for (int x = left; x <= right; x++)
                if (labels[y * width + x] == OmrMeasurePostProcessor.STEM_OR_REST) {
                    stem = true;
                    break;
                }
            if (stem) {
                reach++;
                blanks = 0;
            } else if (++blanks > 1) break;
        }
        return reach;
    }

    static Staff nearestStaff(List<Staff> staffs, float y, float maximumGapDistance) {
        Staff best = null;
        float distance = Float.MAX_VALUE;
        for (Staff staff : staffs) {
            float candidate =
                    y < staff.top ? staff.top - y : y > staff.bottom ? y - staff.bottom : 0;
            if (candidate < distance) {
                distance = candidate;
                best = staff;
                if (distance == 0) break;
            }
        }
        return best != null && distance <= best.gap * maximumGapDistance ? best : null;
    }

    static boolean sharedLedgerBody(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            List<Staff> staffs,
            List<Component> roster,
            java.util.IdentityHashMap<Component, Component> exactStackOwners,
            RawCourtesyBudget work) {
        float gap = staff.pitchGap;
        if (work == null || !work.prepay(1, 0)) return false;
        if (gray == null
                || gray.length != (long) width * height
                || !Float.isFinite(gap)
                || gap < 8
                || gap > 48
                || head.centerY() >= staff.top - gap * 2.2f
                || head.centerY() < staff.top - gap * 8
                || (long) (head.maxX() - head.minX() + 1) * (head.maxY() - head.minY() + 1) > 4096)
            return false;
        // Existing strict admissions need no additional shared-body authority.
        if (!work.prepay(
                (long) Math.ceil(4096 + 128 * gap * gap), (long) Math.ceil(4096 + 96 * gap * gap)))
            return false;
        if (LedgerHeadRecovery.hasInnerLedgerInk(gray, width, height, head, staff, false)
                || LedgerHeadRecovery.completeUpperLedgerBody(gray, width, height, head, gap)) return false;
        long cost = (long) Math.ceil(4096 + 256 * gap * gap);
        if (!work.prepay(cost, (long) Math.ceil(8192 + 64 * gap * gap))) return false;
        if (!printedFilledOval(gray, width, head, staff.pitchGap)
                || !UpperLedgerEvidence.hasLedgerInk(gray, width, height, head, staff.pitchGap, false)
                || !(completeUpperLedgerChain(gray, width, height, head, staff)
                        || completeFourUpperLedgerChain(gray, width, height, head, staff))
                || LedgerHeadRecovery.competingPrintedCore(labels, gray, width, height, head, staff, staffs))
            return false;
        int[] stem = attachedRawStem(gray, width, height, head, staff.pitchGap);
        if (stem == null) return false;
        for (Component peer : roster) {
            if (!work.prepay(1, 0)) return false;
            if (peer == head
                    || Math.abs(peer.centerY() - head.centerY()) < gap * .6f
                    || Math.abs(peer.centerY() - head.centerY()) > gap * 4.1f
                    || Math.abs(peer.centerX() - head.centerX()) > gap * .25f) continue;
            long peerCost = (long) Math.ceil(1024 + 128 * gap * gap);
            if (!work.prepay(peerCost, (long) Math.ceil(4096 + 32 * gap * gap))) return false;
            if (!printedFilledOval(gray, width, peer, gap)
                    || !CrossedChordRecovery.hasHeadLedgerSupport(
                            labels, gray, width, height, peer, staff, false, staffs)) continue;
            int[] ps = attachedRawStem(gray, width, height, peer, gap);
            if (ps == null || ps[2] != stem[2] || Math.abs(ps[0] - stem[0]) > 1) continue;
            int shaftRadius = Math.max(1, Math.round(gap * .12f));
            boolean continuous = true;
            for (int y = Math.round(Math.min(head.centerY(), peer.centerY()));
                    y <= Math.round(Math.max(head.centerY(), peer.centerY()));
                    y++) {
                boolean ink = false;
                for (int x = stem[0] - shaftRadius; x <= stem[0] + shaftRadius; x++)
                    if (x >= 0 && x < width && (gray[y * width + x] & 255) < 185) ink = true;
                if (!ink) {
                    continuous = false;
                    break;
                }
            }
            boolean sameSplit =
                    exactStackOwners.containsKey(head)
                            && exactStackOwners.get(head) == exactStackOwners.get(peer);
            if (continuous
                    && sharedBodyEnvelope(gray, width, height, head, peer, gap, stem, sameSplit))
                return true;
        }
        return false;
    }

    private static boolean sharedBodyEnvelope(
            byte[] gray,
            int width,
            int height,
            Component head,
            Component peer,
            float gap,
            int[] stem,
            boolean sameSplit) {
        if (head.minX() < 2 || head.maxX() >= width - 2 || head.minY() < 2 || head.maxY() >= height - 2)
            return false;
        int shaftRadius = Math.max(1, Math.round(gap * .12f));
        int left = head.minX(), right = head.maxX(), top = head.minY(), bottom = head.maxY();
        boolean exactSeam =
                sameSplit
                        && peer.minY() == head.maxY() + 1
                        && Math.abs(peer.minX() - head.minX()) <= 1
                        && Math.abs(peer.maxX() - head.maxX()) <= 1;
        int peerTop =
                peer.minY()
                        - (exactSeam || sharedUpperModelTip(gray, width, peer, gap, stem) ? 1 : 0);
        // One model-edge row is allowed only while the next raw row closes the contour.
        for (int extra = 0; extra <= 1; extra++) {
            if (extra == 1) {
                if (!sharedUpperModelTip(gray, width, head, gap, stem)) continue;
            }
            int t = top - extra, b = bottom;
            boolean closed = true;
            int inset = Math.max(1, Math.round((right - left + 1) * .25f));
            for (int y = t - 1; y <= b + 1 && closed; y++)
                for (int x = left + 1; x <= right - 1; x++) {
                    boolean exterior =
                            (y == t - 1 || y == b + 1) && x >= left + inset && x <= right - inset;
                    boolean corner = (y == t || y == b) && (x == left + 1 || x == right - 1);
                    if (!exterior && !corner) continue;
                    if ((gray[y * width + x] & 255) >= 225) continue;
                    if (Math.abs(x - stem[0]) <= shaftRadius) continue;
                    if (x >= peer.minX() && x <= peer.maxX() && y >= peerTop && y <= peer.maxY())
                        continue;
                    if (sharedLedgerRow(gray, width, height, left, right, y, gap)) continue;
                    closed = false;
                    break;
                }
            if (closed) return true;
        }
        return false;
    }

    private static boolean sharedUpperModelTip(
            byte[] gray, int width, Component head, float gap, int[] stem) {
        if (head.minY() < 1) return false;
        int radius = Math.max(1, Math.round(gap * .12f));
        int first = -1, last = -1, n = 0;
        for (int x = head.minX(); x <= head.maxX(); x++) {
            if (Math.abs(x - stem[0]) <= radius) continue;
            if ((gray[(head.minY() - 1) * width + x] & 255) >= 225) continue;
            if ((gray[head.minY() * width + x] & 255) >= 225) return false;
            if (first < 0) first = x;
            last = x;
            n++;
        }
        return n > 0
                && first > head.minX()
                && last < head.maxX()
                && last - first + 1 == n
                && n <= Math.round((head.maxX() - head.minX() + 1) * .75f);
    }

    private static boolean sharedLedgerRow(
            byte[] gray, int width, int height, int left, int right, int y, float gap) {
        int span = Math.max(3, Math.round(gap * .35f));
        if (left - span < 0 || right + span >= width || y < 1 || y >= height - 1) return false;
        for (int x : new int[] {left - span, right + span}) {
            int maximum = Math.max(2, Math.round(gap * .25f));
            int a = y, b = y;
            while (a > 0 && y - a <= maximum && (gray[(a - 1) * width + x] & 255) < 185) a--;
            while (b < height - 1 && b - y <= maximum && (gray[(b + 1) * width + x] & 255) < 185)
                b++;
            if ((gray[y * width + x] & 255) >= 185 || b - a + 1 > maximum) return false;
        }
        for (int x = left - span; x <= right + span; x++)
            if ((gray[y * width + x] & 255) >= 225) return false;
        return true;
    }

    static boolean completeSharedUpperLedgerChain(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            List<Staff> staffs,
            List<Component> roster,
            java.util.IdentityHashMap<Component, Staff> owners,
            long[] work) {
        if (work == null || work.length != 1 || work[0] < 1) return false;
        work[0]--;
        float gap = staff.pitchGap;
        float top = staff.pitchBottom - 4 * gap;
        float distance = (top - head.centerY()) / gap;
        if (gray == null
                || !Float.isFinite(gap)
                || gap < 8
                || gap > 48
                || distance <= 4.5f
                || distance > MAX_HEAD_LEDGER_GAPS) return false;
        long cost = (long) Math.ceil(8192 + 1024 * gap * gap);
        if (work[0] < cost) {
            work[0] = 0;
            return false;
        }
        work[0] -= cost;
        if (!printedFilledOval(gray, width, head, gap)
                || !LedgerHeadRecovery.completeUpperLedgerBody(gray, width, height, head, gap)
                || !UpperLedgerEvidence.hasLedgerInk(gray, width, height, head, gap, false)
                || LedgerHeadRecovery.competingPrintedCore(labels, gray, width, height, head, staff, staffs))
            return false;
        int[] shaft = attachedRawStem(gray, width, height, head, gap);
        if (shaft == null || shaft[2] <= 0 || shaft[1] < top) return false;
        int required = Math.max(0, (int) Math.ceil(distance - .65f) - 1);
        if (required < 4) return false;
        for (Component peer : roster) {
            if (work[0] < 1) return false;
            work[0]--;
            if (peer == head
                    || Math.abs(peer.centerX() - head.centerX()) < gap * 1.5f
                    || Math.abs(peer.centerX() - head.centerX()) > gap * 3
                    || Math.abs(peer.centerY() - head.centerY()) > gap * .75f) continue;
            long peerCost = (long) Math.ceil(8192 + 128 * gap * gap);
            if (work[0] < peerCost) {
                work[0] = 0;
                return false;
            }
            work[0] -= peerCost;
            if (!printedFilledOval(gray, width, peer, gap)
                    || !CrossedChordRecovery.hasHeadLedgerSupport(
                            labels, gray, width, height, peer, staff, false, staffs)
                    || owners.get(peer) != staff) continue;
            int[] other = attachedRawStem(gray, width, height, peer, gap);
            if (other == null
                    || other[2] <= 0
                    || other[1] < top
                    || Math.abs(other[0] - shaft[0]) < gap) continue;
            int left = Math.max(0, Math.round(head.minX() - gap * .3f));
            int right = Math.min(width - 1, Math.round(head.maxX() + gap * .3f));
            int margin = Math.max(1, Math.round(gap * .18f));
            boolean complete = true, shared = false;
            for (int rule = 1; rule <= required; rule++) {
                float line = top - rule * gap;
                boolean found = false;
                for (int y = Math.max(0, Math.round(line - gap * .18f));
                        y <= Math.min(height - 1, Math.round(line + gap * .18f));
                        y++) {
                    int ink = 0, l = 0, rr = 0;
                    for (int x = left; x <= right; x++)
                        if ((gray[y * width + x] & 255) < 165) {
                            ink++;
                            if (x < head.minX()
                                    && ShadedLedgerRule.thin(gray, width, height, x, y, gap)) l++;
                            if (x > head.maxX()
                                    && ShadedLedgerRule.thin(gray, width, height, x, y, gap)) rr++;
                        }
                    if (ink < (right - left + 1) * .85f || l < margin || rr < margin) continue;
                    if (finiteSharedLedgerRow(
                            gray, width, height, y, head, peer, shaft, other, gap)) {
                        found = true;
                        shared = true;
                        break;
                    }
                    if (shortLedgerRule(gray, width, y, head, gap)) {
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    complete = false;
                    break;
                }
            }
            if (complete && shared) return true;
        }
        return false;
    }

    private static boolean finiteSharedLedgerRow(
            byte[] gray,
            int width,
            int height,
            int y,
            Component head,
            Component peer,
            int[] shaft,
            int[] other,
            float gap) {
        int center = Math.round(head.centerX()), left = center, right = center;
        int maximum = (int) Math.ceil(gap * 6);
        if (center < 1 || center >= width - 1 || (gray[y * width + center] & 255) >= 165)
            return false;
        while (left > 0 && center - left <= maximum && (gray[y * width + left - 1] & 255) < 165)
            left--;
        while (right < width - 1
                && right - center <= maximum
                && (gray[y * width + right + 1] & 255) < 165) right++;
        if (left < 1 || right >= width - 1 || right - left + 1 > maximum) return false;
        int outerLeft = Math.min(head.minX(), peer.minX()), outerRight = Math.max(head.maxX(), peer.maxX());
        int reach = Math.max(1, Math.round(gap * .65f));
        if (left >= outerLeft
                || right <= outerRight
                || left < outerLeft - reach
                || right > outerRight + reach
                || shaft[0] < left
                || shaft[0] > right
                || other[0] < left
                || other[0] > right) return false;
        int shaftRadius = Math.max(1, Math.round(gap * .12f));
        for (int x = left; x <= right; x++) {
            if (Math.abs(x - shaft[0]) <= shaftRadius || Math.abs(x - other[0]) <= shaftRadius)
                continue;
            if (x >= head.minX() && x <= head.maxX() && y >= head.minY() && y <= head.maxY()) continue;
            if (x >= peer.minX() && x <= peer.maxX() && y >= peer.minY() && y <= peer.maxY()) continue;
            if (!ShadedLedgerRule.thin(gray, width, height, x, y, gap)) return false;
        }
        return true;
    }
}
