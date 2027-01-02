// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.CurvedFlagEvidence.hasCurvedFlag;
import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class FadedBeamEvidence {
    private FadedBeamEvidence() {}

    /** A small pale projection from darker lettering cannot own a head above the staff. */
    /** Pale image ink needs independent notation when darker printed heads set the local tone. */
    static boolean unownedArtworkHead(
            byte[] source, int width, int height, Component head, Staff staff, List<Component> heads, boolean illustrated) {
        float gap = staff.gap;
        if (gap < 6 || gap > 64) return false;
        boolean ledger = head.centerY() < staff.top - gap || head.centerY() > staff.bottom + gap;
        int darkest = minimumBodyInk(source, width, head, illustrated && ledger ? 75 : 112);
        if (darkest < 112 && !(illustrated && ledger && darkest >= 75)) return false;
        int radius = Math.round(gap * 3);
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        if (!illustrated && !PrintedPageArtworkPolicy.hasArtworkTexture(source, width,
                Math.max(0, x - radius), Math.min(width - 1, x + radius),
                Math.max(0, y - radius), Math.min(height - 1, y + radius), Math.max(2, Math.round(gap * .25f)),
                .45f, .022f)) return false;
        int witnessed = 0;
        float middle = (staff.top + staff.bottom) * .5f;
        for (var neighbor : heads) {
            if (Math.abs(neighbor.centerX() - head.centerX()) > gap * 16
                    || Math.abs(neighbor.centerY() - middle) > gap * 4.75f
                    || neighbor.maxX() - neighbor.minX() + 1 < gap * .65f
                    || neighbor.maxY() - neighbor.minY() + 1 < gap * .50f) continue;
            if (minimumBodyInk(source, width, neighbor, 78) < 78 && ++witnessed >= 3) break;
        }
        if (illustrated && ledger && witnessed > 0
                && head.area() <= gap * gap * .8f
                && !LedgerRuleContrast.proved(source, width, height, head.minX(), head.maxX(),
                        head.centerY(), gap, darkest - 24)
                && attachedRawStem(source, width, height, head, gap,
                        Math.max(1, Math.round(gap * .16f)), darkest - 24) == null) return true;
        if (darkest < 112 || witnessed < 3) return false;
        int ink = darkest - 24;
        if (attachedRawStem(source, width, height, head, gap,
                Math.max(1, Math.round(gap * .16f)), ink) != null) return false;
        PrintedStaffAdmission.Rules rules = (line, col) -> staff.top + line * gap;
        int wide = Math.round(gap * 6);
        var nearby = PrintedStaffAdmission.railEvidence(
                source, width, height, x - wide, x + wide, gap, rules);
        if (nearby.alignedColumns() < gap * 1.75f) return false;
        if (head.centerY() < staff.top - gap * .72f || head.centerY() > staff.bottom + gap * .72f) {
            return !LedgerRuleContrast.proved(source, width, height, head.minX(), head.maxX(),
                    head.centerY(), gap, ink);
        }
        int near = Math.max(3, Math.round(gap * .55f));
        return PrintedStaffAdmission.railEvidence(
                source, width, height, x - near, x + near, gap, rules).alignedColumns() <= 1;
    }

    static int minimumBodyInk(byte[] gray, int width, Component head, int stopAt) {
        int ink = 255;
        for (int y = head.minY(); y <= head.maxY(); y++) {
            for (int x = head.minX(); x <= head.maxX(); x++) {
                ink = Math.min(ink, gray[y * width + x] & 255);
                if (ink < stopAt) return ink;
            }
        }
        return ink;
    }

    static boolean paleHeaderInkHead(
            byte[] gray, int width, int height, Component head, Staff staff) {
        if (gray == null) return false;
        float gap = staff.gap;
        float above = staff.top - head.centerY();
        if (gap < 6 || gap > 64 || above < gap * .25f || above > gap
                || head.maxX() - head.minX() + 1 > gap * .85f
                || head.maxY() - head.minY() + 1 > gap * .65f
                || head.area() > gap * gap * .34f) return false;
        for (int y = head.minY(); y <= head.maxY(); y++)
            for (int x = head.minX(); x <= head.maxX(); x++)
                if ((gray[y * width + x] & 255) < 120) return false;
        if (attachedRawStem(gray, width, height, head, gap) != null) return false;

        int left = Math.max(0, head.minX() - Math.round(gap));
        int right = Math.min(width - 1, head.maxX() + Math.round(gap));
        int top = Math.max(0, head.minY() - Math.round(1.75f * gap));
        int bottom = Math.min(height - 1, head.maxY());
        int columns = right - left + 1, rows = bottom - top + 1;
        boolean[] seen = new boolean[columns * rows];
        int[] queue = new int[seen.length];
        int size = 0;
        for (int y = head.minY(); y <= head.maxY(); y++) {
            for (int x = head.minX(); x <= head.maxX(); x++) {
                if ((gray[y * width + x] & 255) >= 150) continue;
                int index = (y - top) * columns + x - left;
                seen[index] = true;
                queue[size++] = index;
            }
        }
        int strong = 0;
        for (int next = 0; next < size; next++) {
            int x = queue[next] % columns, y = queue[next] / columns;
            if (top + y <= head.minY() - gap * .75f
                    && (gray[(top + y) * width + left + x] & 255) < 110
                    && ++strong >= gap) return true;
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    int xx = x + dx, yy = y + dy;
                    if (xx < 0 || xx >= columns || yy < 0 || yy >= rows) continue;
                    int index = yy * columns + xx;
                    if (seen[index] || (gray[(top + yy) * width + left + xx] & 255) >= 150)
                        continue;
                    seen[index] = true;
                    queue[size++] = index;
                }
            }
        }
        return false;
    }

    /** A closed annotation counter attached to a long downstem is not a returning flag. */
    static boolean stemEndsInClosedLetter(
            byte[] gray, int width, int height, Component head, float gap) {
        if (gray == null) return false;
        int[] stem = attachedRawStem(gray, width, height, head, gap);
        if (stem == null || stem[2] != 1 || stem[1] - head.centerY() < gap * 5.2f) return false;
        int x = stem[0], tip = stem[1];
        if (x < gap || x + gap >= width || tip < gap * 2.5f || tip + 2 >= height) return false;
        int inner = x + Math.round(gap * .28f);
        int left = x - Math.round(gap * .18f), right = x + Math.round(gap * .95f);
        int first = tip - Math.round(gap * 2.4f);
        int consecutive = 0, closesBy = -1;
        boolean capAbove = false;
        for (int y = first; y <= tip + 1; y++) {
            int row = y * width;
            boolean darkCenter = (gray[row + inner] & 255) < 150;
            if (darkCenter) {
                if (y <= closesBy) return true;
                capAbove = true;
                consecutive = 0;
                continue;
            }
            boolean leftInk = false, rightInk = false;
            for (int i = left; i < inner - 2; i++) leftInk |= (gray[row + i] & 255) < 150;
            for (int i = inner + 2; i <= right; i++) rightInk |= (gray[row + i] & 255) < 150;
            boolean white = (gray[row + inner - 1] & 255) > 190
                    && (gray[row + inner] & 255) > 190 && (gray[row + inner + 1] & 255) > 190;
            consecutive = capAbove && leftInk && rightInk && white ? consecutive + 1 : 0;
            if (consecutive >= Math.ceil(gap * .8f)) closesBy = y + (int) Math.ceil(gap * .25f);
        }
        return false;
    }

    /** An opening octave keeps its upper head's bare common upstem across pale staff rules. */
    static boolean openingBassOctaveQuarter(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component low, float gap, List<Component> heads, MeasureRegion measure) {
        float inset = low.centerX() - measure.left() * width;
        if (gray == raw || !sameRaster(gray, raw) || gap < 12 || gap > 28
                || inset < gap * .60f || inset > gap * 1.80f) return false;
        Component high = null;
        for (Component peer : heads) {
            float separation = low.centerY() - peer.centerY();
            if (Math.abs(peer.centerX() - low.centerX()) > gap * .15f
                    || Math.abs(peer.maxX() - low.maxX()) > gap * .19f
                    || separation < gap * 3.25f || separation > gap * 3.75f) continue;
            if (high != null) return false;
            high = peer;
        }
        if (high == null || !printedFilledOval(gray, width, low, gap)
                || !printedFilledOval(raw, width, low, gap)
                || !printedFilledOval(gray, width, high, gap)
                || !printedFilledOval(raw, width, high, gap)) return false;
        int blanks = Math.max(2, Math.round(gap * .21f));
        int[] prepared = attachedRawStem(gray, width, height, high, gap, blanks, 180);
        int[] original = attachedRawStem(raw, width, height, high, gap, blanks, 180);
        if (!BassLedgerEvidence.pairedUpstem(prepared, original, high, gap, 2.85f)
                || !BassLedgerEvidence.clearQuarterTip(gray, width, prepared[0], prepared[1], gap)
                || !BassLedgerEvidence.clearQuarterTip(raw, width, original[0], original[1], gap)
                || hasCurvedFlag(labels, gray, width, height, high, gap, prepared[0], prepared[1], true)
                || hasCurvedFlag(labels, raw, width, height, high, gap, original[0], original[1], true))
            return false;
        int first = high.maxY() + 1, last = low.minY() - 1;
        int flank = Math.round(gap * .32f);
        int radius = Math.max(1, Math.round(gap * .10f));
        for (int x = prepared[0] - radius; x <= prepared[0] + radius; x++) {
            if (x - flank < 0 || x + flank >= width || Math.abs(x - original[0]) > gap * .17f
                    || Math.abs(x - low.maxX()) > gap * .23f) continue;
            if (BassDyadRecovery.bassShaftContrast(gray, raw, width, x, first, last, flank, true, .72f, gap * .37f))
                return true;
        }
        return false;
    }

    /** A bare bass upstem does not acquire an eighth from a separated overhead rail. */
    static boolean bassQuarterBelowDetachedBeam(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, float gap) {
        if (gray == raw || !sameRaster(gray, raw) || gap < 12 || gap > 28
                || !printedFilledOval(gray, width, head, gap) || !printedFilledOval(raw, width, head, gap))
            return false;
        float rule = head.centerY() + gap;
        float preparedRule = RemoteLedgerEvidence.ledgerLineWithSingleWing(gray, width, height, head, rule, gap);
        float originalRule = RemoteLedgerEvidence.ledgerLineWithSingleWing(raw, width, height, head, rule, gap);
        if (!Float.isFinite(preparedRule) || !Float.isFinite(originalRule)
                || Math.abs(preparedRule - originalRule) > gap * .16f) return false;
        int blanks = Math.max(2, Math.round(gap * .21f));
        int[] prepared = attachedRawStem(gray, width, height, head, gap, blanks, 180);
        int[] original = attachedRawStem(raw, width, height, head, gap, blanks, 180);
        if (!sameUpstem(prepared, original, gap)) return false;
        int cap = detachedBassQuarterCap(labels, gray, width, height, head, prepared, gap);
        int sourceCap = detachedBassQuarterCap(labels, raw, width, height, head, original, gap);
        return cap >= 0 && sourceCap >= 0 && Math.abs(cap - sourceCap) <= gap * .16f;
    }

    private static int detachedBassQuarterCap(byte[] labels, byte[] ink, int width, int height,
            Component head, int[] allegedFlag, float gap) {
        int x = allegedFlag[0], seed = allegedFlag[1];
        int reach = Math.round(gap * .83f), shoulder = Math.round(gap * .54f);
        int first = seed - Math.round(gap * .28f), last = seed + Math.round(gap * .73f);
        if (x - reach < 0 || x + reach >= width || first < 0 || last >= height) return -1;

        int railRows = 0, railEnd = -1;
        for (int y = first; y <= last; y++) {
            int dark = 0, symbol = 0, offset = y * width + x;
            for (int dx = -reach; dx <= reach; dx++) {
                if ((ink[offset + dx] & 255) < 150) dark++;
                if (labels[offset + dx] == OmrMeasurePostProcessor.SYMBOL) symbol++;
            }
            if (dark >= (2 * reach + 1) * .87f && symbol >= (2 * reach + 1) * .80f) {
                railRows++;
                railEnd = y;
            } else if (railRows > 0) break;
        }
        if (railRows < gap * .26f || railRows > gap * .73f) return -1;

        int cap = -1;
        for (int y = railEnd + 1; y <= railEnd + Math.round(gap * .22f); y++) {
            boolean clear = true;
            for (int dx = -shoulder; dx <= shoulder; dx++)
                if ((ink[y * width + x + dx] & 255) < 195) {
                    clear = false;
                    break;
                }
            if (clear) {
                cap = y + 1;
                break;
            }
        }
        if (cap < 0 || head.centerY() - cap < gap * 1.7f || head.centerY() - cap > gap * 2.75f) return -1;

        int inner = Math.max(2, Math.round(gap * .21f));
        int bareEnd = cap + Math.round(gap * 1.17f);
        int headJoin = head.minY() + Math.round(gap * .16f);
        int narrow = 0, firstShaft = -1;
        for (int y = cap; y <= headJoin; y++) {
            int offset = y * width + x;
            int center = Math.min(ink[offset] & 255, Math.min(ink[offset - 1] & 255, ink[offset + 1] & 255));
            int flank = Math.min(ink[offset - inner] & 255, ink[offset + inner] & 255);
            if (center + 20 <= flank) {
                if (firstShaft < 0) firstShaft = y;
                narrow++;
            }
            if (y > bareEnd) continue;
            for (int dx = inner; dx <= shoulder; dx++)
                if ((ink[offset - dx] & 255) < 194 || (ink[offset + dx] & 255) < 194)
                    return -1;
        }
        return firstShaft >= 0 && firstShaft - cap <= gap * .15f
                && narrow >= (headJoin - cap + 1) * .69f ? cap : -1;
    }

    /** An isolated high bass stem can touch a rail already owned by the upper voice. */
    static boolean highQuarterTouchesUpperStaffBeam(
            byte[] gray, int width, int height, Component head, Staff staff,
            List<Component> heads, List<Staff> staffs) {
        float gap = staff.pitchGap;
        if (gray == null || staff.index != 1 || head.centerY() > staff.top - 2.5f * gap) return false;
        int[] stem = attachedRawStem(gray, width, height, head, gap);
        if (stem == null || stem[2] != -1 || head.centerY() - stem[1] < gap * 2.1f
                || head.centerY() - stem[1] > gap * 2.9f) return false;
        for (Staff upper : staffs) {
            if (upper.count != 2 || upper.index != 0 || Math.abs(upper.bottom - stem[1]) > gap * .3f)
                continue;
            int left = -1, right = width;
            for (Component peer : heads) {
                if (Math.abs(peer.centerX() - head.centerX()) > gap * 7
                        || peer.centerY() > upper.bottom - gap * 1.8f
                        || peer.centerY() < upper.top - gap * 1.5f) continue;
                int[] owner = attachedRawStem(gray, width, height, peer, upper.pitchGap);
                if (owner == null || owner[2] != 1 || Math.abs(owner[1] - stem[1]) > gap * .65f)
                    continue;
                if (owner[0] < stem[0] - gap * .8f) left = Math.max(left, owner[0]);
                if (owner[0] > stem[0] + gap * .8f) right = Math.min(right, owner[0]);
            }
            if (left < 0 || right == width) continue;
            int fullRows = 0;
            for (int y = stem[1]; y <= stem[1] + Math.round(gap * .65f) && y < height; y++) {
                int dark = 0;
                for (int x = left; x <= right; x++) if ((gray[y * width + x] & 255) < 155) dark++;
                if (dark >= (right - left + 1) * .94f) fullRows++;
            }
            if (fullRows >= gap * .30f) return true;
        }
        return false;
    }

    /** A thick backward hook and its preceding dot remain readable when both stems are pale. */
    static int paleDottedOpeningPair(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, MeasureRegion measure, float gap) {
        if (gap < 12 || gap > 26 || gray == raw || !sameRaster(gray, raw)) return 0;
        float edge = measure.left() * width;
        float position = head.centerX() - edge;
        boolean opening = position >= 0 && position <= gap * 2.7f;
        boolean ending = position >= gap * 4.25f && position <= gap * 8.7f;
        if (!opening && !ending) return 0;
        Component partner = null;
        for (var other : heads) {
            if (other == head || Math.abs(other.centerY() - head.centerY()) > gap * .88f
                    || other.centerX() < edge || other.centerX() >= measure.right() * width) continue;
            float distance = opening ? other.centerX() - head.centerX() : head.centerX() - other.centerX();
            if (distance <= 0 || distance > gap * 6f) continue;
            if (partner == null || Math.abs(partner.centerX() - head.centerX()) > distance) partner = other;
        }
        if (partner == null || Math.abs(partner.centerX() - head.centerX()) < gap * 4.25f) return 0;
        var first = opening ? head : partner;
        var last = opening ? partner : head;
        if (first.centerX() - edge > gap * 2.7f
                || !paleOpeningShaft(raw, width, height, first, gap, 2.1f)
                || !paleOpeningShaft(raw, width, height, last, gap, 1.62f)
                || !palePairDot(gray, width, height, first, gap)
                || !palePairDot(raw, width, height, first, gap)
                || !palePairHook(gray, width, height, first, last, gap)
                || !palePairHook(raw, width, height, first, last, gap)) return 0;
        return opening ? 1 : 2;
    }

    private static boolean palePairDot(byte[] ink, int width, int height, Component head, float gap) {
        int left = head.maxX() + Math.round(gap * .32f);
        int right = head.maxX() + Math.round(gap * 1.55f);
        int top = Math.round(head.centerY() - gap * 1.28f), bottom = Math.round(head.centerY() - gap * .31f);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return false;
        var dots = DetachedDotEvidence.darkDotComponentsInBox(ink, width, left, right, top, bottom, gap, 150);
        if (dots.size() != 1) return false;
        var dot = dots.get(0);
        int w = dot.maxX() - dot.minX() + 1, h = dot.maxY() - dot.minY() + 1;
        return Math.min(w, h) >= gap * .26f && Math.max(w, h) <= gap * .58f
                && Math.abs(w - h) <= gap * .14f && dot.area() >= w * h * .62f
                && head.centerY() - dot.centerY() >= gap * .63f && head.centerY() - dot.centerY() <= gap * .90f;
    }

    private static boolean palePairHook(byte[] ink, int width, int height,
            Component first, Component last, float gap) {
        int left = first.maxX() + Math.round(gap * .38f);
        int right = last.maxX() + Math.round(gap * .35f);
        int innerEnd = last.maxX() - Math.round(gap * 1.25f);
        int x = (left + innerEnd) / 2;
        int top = Math.round(Math.min(first.centerY(), last.centerY()) - gap * 4.1f);
        int bottom = Math.round(Math.min(first.centerY(), last.centerY()) - gap * 2.25f);
        if (left < 0 || right >= width || top < 0 || bottom + gap >= height || top >= bottom)
            return false;
        int start = top;
        while (start <= bottom && (ink[start * width + x] & 255) >= 155) start++;
        int end = start;
        while (end <= bottom && (ink[end * width + x] & 255) < 155) end++;
        if (end - start < gap * .48f || end - start > gap * .9f || end > bottom) return false;
        int main = (start + end - 1) / 2;
        int hook = end + Math.round(gap * .36f);
        for (int col = left; col <= innerEnd; col++) {
            if ((ink[main * width + col] & 255) >= 155
                    || (ink[hook * width + col] & 255) < 155) return false;
        }
        int firstHook = last.maxX() - Math.round(gap * .67f);
        int lastHook = last.maxX() - Math.round(gap * .28f);
        for (int col = firstHook; col <= lastHook; col++) {
            if ((ink[main * width + col] & 255) >= 155
                    || (ink[hook * width + col] & 255) >= 155
                    || (ink[(hook + Math.round(gap * .23f)) * width + col] & 255) >= 165) return false;
        }
        return (ink[main * width + right] & 255) >= 170 && (ink[hook * width + right] & 255) >= 170;
    }

    private static boolean paleOpeningShaft(byte[] ink, int width, int height,
            Component head, float gap, float span) {
        int x = head.maxX(), left = x - Math.round(gap * .25f), right = x + Math.round(gap * .12f);
        int flank = Math.round(gap * .5f);
        int top = Math.round(head.centerY() - gap * span), bottom = head.minY() - 1;
        if (top < 0 || bottom >= height || top >= bottom || x - flank < 0 || x + flank >= width)
            return false;
        int supported = 0;
        for (int y = top; y <= bottom; y++) {
            int row = y * width, dark = 255;
            for (int col = left; col <= right; col++) dark = Math.min(dark, ink[row + col] & 255);
            int paper = Math.min(ink[row + x - flank] & 255, ink[row + x + flank] & 255);
            if (dark + 7 <= paper) supported++;
        }
        return supported >= (bottom - top + 1) * .72f;
    }

    /** Two short, separately sloped roots within the barline own a regular 16th flag. */
    static boolean terminalPairedFlags(byte[] gray, byte[] raw, int width, int height,
            Component head, MeasureRegion measure, float gap) {
        float clearance = measure.right() * width - head.maxX();
        if (gap < 12 || gap > 26 || gray == raw || !sameRaster(gray, raw)
                || clearance < gap * .8f || clearance > gap * 1.6f
                || head.maxX() - head.minX() + 1 < gap || head.area() < gap * .82f * gap) return false;
        return distinctFlagRoots(gray, width, height, head, gap)
                && distinctFlagRoots(raw, width, height, head, gap);
    }

    private static boolean distinctFlagRoots(byte[] ink, int width, int height, Component head, float gap) {
        int near = head.maxX() + 1, far = head.maxX() + Math.round(gap * .35f);
        int top = Math.round(head.centerY() - gap * 3.22f), bottom = Math.round(head.centerY() - gap * .63f);
        int left = head.maxX() - Math.round(gap * .48f), right = head.maxX() + Math.round(gap * 1.40f);
        if (top < 0 || bottom >= height || left < 0 || right >= width) return false;
        int[] nearRoots = hangingFlagBands(ink, width, near, top, bottom, gap);
        int[] farRoots = hangingFlagBands(ink, width, far, top, bottom, gap);
        if (nearRoots == null || farRoots == null) return false;
        for (int i = 0; i < 2; i++) {
            int shift = farRoots[i] - nearRoots[i];
            if (shift < gap * .30f || shift > gap * .78f
                    || (ink[nearRoots[i] * width + left] & 255) < 165
                    || (ink[farRoots[i] * width + right] & 255) < 165) return false;
        }
        return true;
    }

    private static int[] hangingFlagBands(byte[] ink, int width, int x, int top, int bottom, float gap) {
        int[] roots = new int[2];
        int count = 0, first = -1;
        for (int y = top; y <= bottom + 1; y++) {
            if (y <= bottom && (ink[y * width + x] & 255) < 165) {
                if (first < 0) first = y;
            } else if (first >= 0) {
                if (y - first >= gap * .2f) {
                    if (count == 2 || y - first > gap * .85f) return null;
                    roots[count++] = (first + y - 1) / 2;
                }
                first = -1;
            }
        }
        return count == 2 && roots[1] - roots[0] >= gap * .76f && roots[1] - roots[0] <= gap * 1.35f
                ? roots : null;
    }

    /** A neighboring secondary hook cannot shorten a dotted head across a printed white break. */
    static boolean onlyNeighborOwnsBeamHook(
            byte[] gray, int width, int height, Component head, List<Component> heads, float gap) {
        if (gray == null) return false;
        int[] stem = attachedRawStem(gray, width, height, head, gap);
        if (stem == null) return false;
        for (Component peer : heads) {
            float distance = Math.abs(peer.centerX() - head.centerX());
            if (distance < gap * .9f || distance > gap * 2.5f
                    || Math.abs(peer.centerY() - head.centerY()) > gap * 1.25f) continue;
            int[] other = attachedRawStem(gray, width, height, peer, gap);
            if (other == null || other[2] != stem[2]
                    || Math.abs(other[1] - stem[1]) > gap * .2f) continue;
            int dx = stem[0] - other[0];
            if (Math.abs(dx) < gap * .9f || Math.abs(dx) > gap * 2.5f) continue;
            int side = Integer.signum(dx), towardHead = -stem[2];
            if (Math.min(stem[0], other[0]) < gap || Math.max(stem[0], other[0]) >= width - gap
                    || Math.min(stem[1], other[1]) < gap * 1.5f
                    || Math.max(stem[1], other[1]) >= height - gap * 1.5f) continue;
            boolean joined = true;
            for (float fraction : new float[]{.2f, .5f, .8f}) {
                int x = other[0] + Math.round(dx * fraction);
                int tip = Math.round(other[1] + (stem[1] - other[1]) * fraction);
                int dark = 0;
                for (int k = 0; k <= Math.round(gap * .45f); k++)
                    if ((gray[(tip + towardHead * k) * width + x] & 255) < 150) dark++;
                if (dark < gap * .2f) joined = false;
            }
            if (!joined) continue;
            int nearPeer = other[0] + side * Math.round(gap * .32f);
            int farPeer = other[0] + side * Math.round(gap * .62f);
            int flank = Math.max(2, Math.round(gap * .24f)), rows = 0;
            for (int k = Math.round(gap * .58f); k <= Math.round(gap * 1.18f); k++) {
                int a = (other[1] + towardHead * k) * width;
                int b = (stem[1] + towardHead * k) * width;
                boolean hook = (gray[a + nearPeer] & 255) < 140 && (gray[a + farPeer] & 255) < 140;
                boolean open = (gray[b + stem[0] - flank] & 255) > 195
                        && (gray[b + stem[0] + flank] & 255) > 195;
                rows = hook && open ? rows + 1 : 0;
                if (rows >= Math.ceil(gap * .24f)) return true;
            }
        }
        return false;
    }

    /** A separated staff rule can look like the second rail of a short beamed group. */
    private static boolean straightBeamAboveCompleteTopRule(
            byte[] gray, int width, int height, Component head, Staff staff, List<Component> heads, int[] stem) {
        int stemX = stem[0], stemEnd = stem[1];
        float gap = staff.gap;
        float separation = staff.top - stemEnd;
        if (separation < gap || separation > gap * 1.6f) return false;
        int threshold = 165;
        int firstRow = Math.round(staff.top - gap * .42f);
        int lastRow = Math.round(staff.top + gap * .22f);
        int span = Math.round(gap * 4);
        int tolerance = Math.max(1, Math.round(gap * .28f));
        boolean proved = false;
        boolean terminalBody = false;
        for (int side : new int[] {-1, 1}) {
            int x = stemX + side * Math.round(gap * .65f);
            if (x < 1 || x >= width - 1 || firstRow < 1 || lastRow >= height - 1)
                return false;
            int first = firstRow;
            while (first <= lastRow && (gray[first * width + x] & 255) >= threshold)
                first++;
            if (first > lastRow) continue;
            int last = first;
            while (last <= lastRow && (gray[(last + 1) * width + x] & 255) < threshold)
                last++;
            if (last > lastRow
                    || last - first + 1 > Math.ceil(gap * .35f)
                    || !CompleteStaffRuleBeamBand.matches(
                            gray, width, height, x, staff.top, gap, threshold, first, last))
                return false;
            int beamEnd = first - Math.max(2, Math.round(gap * .18f));
            int contiguousBeamRows = 0;
            for (int y = stemEnd; y < beamEnd; y++) {
                if ((gray[y * width + x] & 255) < threshold
                        && StemStrokeEvidence.darkRunAtStem(
                                        gray, width, y, Math.max(0, stemX - span),
                                        Math.min(width - 1, stemX + span), stemX, tolerance, 1)
                                >= gap * 1.3f)
                    contiguousBeamRows++;
                else if (contiguousBeamRows > 0)
                    break;
            }
            terminalBody |= contiguousBeamRows >= Math.ceil(gap * .35f);
            proved = true;
        }
        if (!proved || !terminalBody) return false;
        for (Component peer : heads) {
            float distance = Math.abs(peer.centerX() - head.centerX());
            if (distance < gap * 1.5f || distance > gap * 3.3f
                    || Math.abs(peer.centerY() - head.centerY()) > gap * 1.25f) continue;
            int[] neighbor = attachedRawStem(gray, width, height, peer, gap);
            if (neighbor == null || neighbor[2] >= 0 || Math.abs(neighbor[1] - stemEnd) > gap * .16f)
                continue;
            boolean oneRail = true;
            for (float fraction : new float[] {.25f, .5f, .75f}) {
                int x = stemX + Math.round((neighbor[0] - stemX) * fraction);
                int y = stemEnd;
                while (y < firstRow && (gray[y * width + x] & 255) >= threshold) y++;
                int top = y;
                while (y < firstRow && (gray[y * width + x] & 255) < threshold) y++;
                int bottom = y;
                while (y <= lastRow && (gray[y * width + x] & 255) >= threshold) y++;
                int ruleFirst = y;
                while (y <= lastRow && (gray[y * width + x] & 255) < threshold) y++;
                if (bottom - top < Math.ceil(gap * .35f)
                        || ruleFirst - bottom < Math.max(2, Math.round(gap * .16f))
                        || !CompleteStaffRuleBeamBand.matches(
                                gray, width, height, x, staff.top, gap, threshold, ruleFirst, y - 1)) {
                    oneRail = false;
                    break;
                }
            }
            if (oneRail) return true;
        }
        return false;
    }

    /** Correct an interior second rail only when both adjacent stem intervals prove one beam. */
    static boolean oneBeamOnStaffRule(
            byte[] labels, byte[] gray, int width, int height,
            Component head, Staff staff, List<Component> heads) {
        if (gray == null) return false;
        float gap = staff.gap;
        int[] stem = attachedRawStem(gray, width, height, head, gap);
        if (stem == null) return false;
        if (stem[2] < 0 && straightBeamAboveCompleteTopRule(
                gray, width, height, head, staff, heads, stem)) return true;
        float phase = (stem[1] - staff.top) / gap;
        if (phase < -.24f || phase > 4.24f || Math.abs(phase - Math.round(phase)) > .24f)
            return false;
        Component left = null, right = null;
        for (Component peer : heads) {
            float dx = peer.centerX() - head.centerX();
            if (peer == head || Math.abs(dx) < gap * .65f || Math.abs(dx) > gap * 3.3f
                    || Math.abs(peer.centerY() - head.centerY()) > gap * 1.6f) continue;
            if (dx < 0 && (left == null || peer.centerX() > left.centerX())) left = peer;
            if (dx > 0 && (right == null || peer.centerX() < right.centerX())) right = peer;
        }
        if (left == null || right == null
                || BassClefHeaders.rawDetachedFlags(gray, labels, width, height, head, gap) != 0) return false;
        if (BeamCountEvidence.detectBeamCount(labels, gray, width, height, left, staff, heads) != 1
                || BeamCountEvidence.detectBeamCount(labels, gray, width, height, right, staff, heads) != 1)
            return false;
        int above = Math.round(gap * (stem[2] < 0 ? .3f : 1.85f));
        int below = Math.round(gap * (stem[2] < 0 ? 1.85f : .3f));
        int top = Math.max(0, stem[1] - above), bottom = Math.min(height - 1, stem[1] + below);
        for (Component peer : new Component[] {left, right}) {
            int[] neighbor = attachedRawStem(gray, width, height, peer, gap);
            if (neighbor == null || neighbor[2] != stem[2]
                    || Math.abs(neighbor[1] - stem[1]) > gap * .3f
                    || Math.abs(neighbor[0] - stem[0]) < gap * 1.4f) return false;
            for (float fraction : new float[] {.15f, .35f, .65f, .85f}) {
                int x = stem[0] + Math.round(fraction * (neighbor[0] - stem[0]));
                for (int threshold : new int[] {150, 185})
                    if (BeamBandEvidence.thickNonHeadBandsAtThreshold(
                            gray, labels, width, height, x, top, bottom, staff, threshold, stem[0]) != 1)
                        return false;
            }
        }
        return true;
    }

    /** A short, isolated quarter stem can terminate directly on a staff rule. */
    /** Distinguish a high downstem crossing staff rules from an owned single beam. */
    static boolean isolatedHighStemOnStaffRules(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        float gap = staff.gap;
        if (gray == null || head.centerY() > staff.top - gap * .85f) return false;
        int[] stem = attachedRawStem(gray, width, height, head, gap);
        if (stem == null || stem[2] != 1 || stem[1] - head.centerY() < gap * 3
                || stem[1] - head.centerY() > gap * 4.1f
                || hasCurvedFlag(labels, gray, width, height, head, gap, stem[0], stem[1], false))
            return false;
        int x = stem[0], tip = stem[1];
        int near = Math.round(gap * .34f), far = Math.round(gap * 1.28f);
        int top = tip - Math.round(gap * 1.5f), bottom = tip + Math.round(gap * .55f);
        if (x - far < 0 || x + far >= width || top < 0 || bottom >= height) return false;
        int rowLength = far - near + 1, run = 0, rules = 0;
        for (int y = top; y <= bottom; y++) {
            int left = 0, right = 0;
            for (int dx = near; dx <= far; dx++) {
                if ((gray[y * width + x - dx] & 255) < 165) left++;
                if ((gray[y * width + x + dx] & 255) < 165) right++;
            }
            if (left == 0 && right == 0) {
                run = 0;
                continue;
            }
            float phase = (y - staff.top) / gap;
            int rule = Math.round(phase);
            if (rule < 0 || rule > 4 || Math.abs(phase - rule) > .23f
                    || Math.min(left, right) < rowLength * .9f
                    || ++run > Math.ceil(gap * .27f)) return false;
            if (run == 1) rules++;
        }
        return rules >= 2;
    }

    /** A second complete zigzag can carry different segmentation labels from the first. */
    // A single pickup attack may have a printed rest in the opposite hand.
    // The narrow first bar only locates the ink. Require the rest's own
    // labeled contour on both image planes before changing the opening clock.
    static List<ScoreRestEvent> alignedPickupRest(List<ScoreRestEvent> rests, List<ScoreNoteEvent> notes,
            List<MeasureRegion> measures, List<SixteenthRestDetector.Staff> staffs, byte[] labels,
            byte[] gray, byte[] raw, int width, int height) {
        if (measures.size() < 3 || staffs.size() < 2 || gray == null || raw == null || gray == raw
                || labels == null || labels.length != (long) width * height
                || gray.length != labels.length || raw.length != labels.length) return rests;
        var bar = measures.get(0);
        float span = bar.right() - bar.left();
        if (!(span > 0 && span < .6f * (measures.get(1).right() - measures.get(1).left())
                && span < .6f * (measures.get(2).right() - measures.get(2).left()))) return rests;
        ScoreNoteEvent attack = null;
        for (var n : notes) {
            if (n.measureIndex() != 0) continue;
            if (attack != null || n.staffCount() != 2 || n.staffIndex() != 0 || n.augmentationDots() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tiedFromPrevious()
                    || n.positionInMeasure() < .4f || n.positionInMeasure() > .8f
                    || (n.articulations() & NoteOrnament.GRACE) != 0) return rests;
            attack = n;
        }
        if (attack == null || (attack.beamCount() != 1
                && !(attack.beamCount() == 0 && attack.unbeamedDurationBeats() == 1))) return rests;
        for (var r : rests) if (r.measureIndex() == 0) return rests;
        var upper = staffs.get(0);
        var lower = staffs.get(1);
        if (upper.count() != 2 || lower.count() != 2 || upper.index() != 0 || lower.index() != 1
                || lower.top() <= upper.bottom() || lower.bottom() > bar.bottom() * height
                || upper.top() < bar.top() * height) return rests;
        float x = (bar.left() + span * attack.positionInMeasure()) * width;
        boolean quarter = attack.beamCount() == 0;
        float center = pickupRestCenter(labels, gray, raw, width, height, lower, x, quarter);
        if (!Float.isFinite(center) || Math.abs(center - x) > .06f * span * width) return rests;
        if (quarter) {
            // A high note above two matching rests belongs to a separate voice.
            if (attack.pageY() * height >= upper.top() - .35f * upper.gap()) return rests;
            float other = pickupRestCenter(labels, gray, raw, width, height, upper, x, true);
            if (!Float.isFinite(other) || Math.abs(center - other) > .2f * lower.gap()) return rests;
        }
        var result = new ArrayList<>(rests);
        result.add(new ScoreRestEvent(0, (center / width - bar.left()) / span,
                (lower.bottom() - 2 * lower.gap()) / height, (quarter ? 3 : 1.7f) * lower.gap() / height,
                1, 2, quarter ? 1 : .5));
        return result;
    }

    private static float pickupRestCenter(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            SixteenthRestDetector.Staff staff, float x, boolean quarter) {
        float g = staff.gap(), middle = staff.bottom() - 2 * g;
        if (!(g >= 10 && g <= 32 && x > 1.5f * g && x < width - 1.5f * g
                && middle > 2 * g && middle < height - 2 * g)) return Float.NaN;
        int left = Math.round(x - 1.3f * g), right = Math.round(x + 1.3f * g);
        int top = Math.round(middle - 1.85f * g), end = Math.round(middle + 1.85f * g);
        int min = right, max = left, first = end, last = top, headPixels = 0;
        for (int y = top; y <= end; y++) {
            for (int col = left; col <= right; col++) {
                int p = y * width + col;
                // Allow isolated speckles, but no competing notehead fragment.
                if (labels[p] == OmrMeasurePostProcessor.NOTEHEAD && ++headPixels >= 4) return Float.NaN;
                if (labels[p] != OmrMeasurePostProcessor.STEM_OR_REST) continue;
                min = Math.min(col, min);
                max = Math.max(col, max);
                first = Math.min(first, y);
                last = Math.max(last, y);
            }
        }
        int h = last - first + 1;
        if (max - min < .78f * g || max - min > 1.32f * g
                || Math.abs((first + last) * .5f - middle) > .24f * g
                || Math.abs(h - (quarter ? 3.1f : 1.75f) * g) > .32f * g) return Float.NaN;
        int[] count = new int[5], sum = new int[5];
        for (int y = first; y <= last; y++) {
            int band = (y - first) * 5 / h;
            for (int col = min; col <= max; col++) {
                int p = y * width + col;
                if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST
                        && (gray[p] & 255) < 175 && (raw[p] & 255) < 175) {
                    count[band]++;
                    sum[band] += col - min;
                }
            }
        }
        float[] cx = new float[5];
        for (int i = 0; i < 5; i++) {
            if (count[i] < .015f * g * h) return Float.NaN;
            cx[i] = sum[i] / (float) count[i];
        }
        if (quarter) {
            if (cx[1] - cx[0] < .13f * g || cx[1] - cx[4] < .25f * g
                    || count[1] < 1.7f * count[0] || count[3] < 1.6f * count[4]) return Float.NaN;
        } else if (count[0] < 1.75f * count[3] || cx[2] - cx[0] < .19f * g
                || cx[2] - cx[4] < .04f * g || cx[4] < .57f * g) return Float.NaN;
        return (min + max) * .5f;
    }

    // A quarter rest can be split into a flat-like upper stroke and a separate
    // lower hook. Settle ownership before the two pieces can vote as signs.
    static List<ScoreRestEvent> splitQuarterTurns(List<AccidentalCandidate> candidates,
            List<Component> heads, List<Staff> staffs, List<MeasureRegion> measures,
            byte[] labels, byte[] prepared, byte[] original, int width, int height) {
        List<ScoreRestEvent> found = new ArrayList<>();
        for (var candidate : candidates) {
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
            var c = candidate.component();
            var staff = StaffHeadAssignment.nearestHeadStaff(staffs, c.centerY());
            if (staff == null || staff.count != 1) continue;
            float gap = staff.pitchGap;
            int w = c.maxX() - c.minX() + 1, h = c.maxY() - c.minY() + 1;
            if (!(gap >= 8 && gap <= 26 && w >= .65f * gap && w <= 1.3f * gap
                    && h >= 1.7f * gap && h <= 3.15f * gap && c.area() > .65f * gap * gap)) continue;
            int x = Math.round(c.centerX());
            float middle = c.minY() + 1.5f * gap;
            int index = ScoreGeometry.containingMeasureForStaff(measures, (float) x / width, middle / height, staff, height);
            if (index < 0) continue;
            var bar = measures.get(index);
            float start = bar.left() * width, span = (bar.right() - bar.left()) * width;
            if (!(x - start >= .8f * gap && x - start < 2 * gap && x - start < .3f * span)
                    || !splitQuarterInk(labels, prepared, original, width, height, x, c.minY(), gap)) continue;
            int count = 0;
            for (var head : heads) {
                if (Math.abs(head.centerY() - middle) > 2.2f * gap || head.centerX() < start) continue;
                float dx = head.centerX() - x;
                if (dx < 1.4f * gap) { count = 0; break; }
                if (dx <= 2.7f * gap && head.centerX() < start + span) count++;
            }
            if (count >= 2)
                found.add(new ScoreRestEvent(index, (x - start) / span, middle / height,
                        3 * gap / height, 0, 1, 1));
        }
        if (!found.isEmpty()) candidates.removeIf(candidate -> {
            var c = candidate.component();
            for (var rest : found) {
                var bar = measures.get(rest.measureIndex());
                float x = (bar.left() + (bar.right() - bar.left()) * rest.positionInMeasure()) * width;
                float gap = rest.pageHeight() * height / 3;
                if (c.minX() >= x - .85f * gap && c.maxX() <= x + .85f * gap
                        && c.minY() >= rest.pageY() * height - 1.65f * gap
                        && c.maxY() <= rest.pageY() * height + 1.65f * gap) return true;
            }
            return false;
        });
        return found;
    }

    static List<ScoreRestEvent> addSplitQuarters(List<ScoreRestEvent> rests,
            List<ScoreRestEvent> turns) {
        if (turns.isEmpty()) return rests;
        var result = new ArrayList<>(rests);
        for (var turn : turns)
            if (result.stream().noneMatch(r -> r.measureIndex() == turn.measureIndex()
                    && r.positionInMeasure() < .32f)) result.add(turn);
        result.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return result;
    }

    static boolean splitQuarterInk(byte[] labels, byte[] prepared, byte[] original,
            int width, int height, int x, int y, float gap) {
        if (prepared == null || original == null || prepared == original || labels == null
                || labels.length != (long) width * height || original.length != labels.length
                || prepared.length != labels.length || !(gap >= 8 && gap <= 26)
                || x < gap || x + gap >= width || y < gap || y + 3.3f * gap >= height) return false;
        int upper = 0, lower = 0;
        for (int row = 0; row < 2.65f * gap; row++) {
            boolean ink = false;
            for (int i = -Math.round(.55f * gap); i <= Math.round(.55f * gap); i++) {
                int at = (y + row) * width + x + i;
                if ((prepared[at] & 255) >= 135 || (original[at] & 255) >= 135) continue;
                ink = true;
                if (labels[at] == OmrMeasurePostProcessor.NOTEHEAD) return false;
                if (row < 1.45f * gap && labels[at] == OmrMeasurePostProcessor.CLEF_OR_KEY) upper++;
                if (row > 1.9f * gap && row < 2.45f * gap && (labels[at] == OmrMeasurePostProcessor.SYMBOL
                        || labels[at] == OmrMeasurePostProcessor.STEM_OR_REST)) lower++;
            }
            if (!ink && row >= .12f * gap) return false;
        }
        if (upper < .32f * gap * gap || lower < .12f * gap * gap) return false;
        // A fractional staff estimate can place a sample on a rule. Both
        // views must support the same local scale within roughly six percent.
        int radius = Math.round(.24f * gap);
        for (int shift = -radius; shift <= radius; shift++) {
            float local = (Math.round(4 * gap) + shift) * .25f;
            if (quarterTurns(prepared, width, x, y, local)
                    && quarterTurns(original, width, x, y, local)) return true;
        }
        return false;
    }

    private static boolean quarterTurns(byte[] image, int width, int x, int y, float gap) {
        // Read between the staff lines. Follow both reversals, the pinched
        // waist, the broad hook and its thin return to the left.
        float[] sample = {.15f, .75f, 1.17f, 1.78f, 2.2f, 2.75f};
        float[] center = new float[sample.length], size = new float[sample.length];
        int radius = Math.round(.78f * gap);
        for (int j = 0; j < sample.length; j++) {
            int row = (y + Math.round(sample[j] * gap)) * width + x;
            int left = -radius, right = radius;
            while (left <= right && (image[row + left] & 255) >= 133) left++;
            while (right >= left && (image[row + right] & 255) >= 133) right--;
            if (left > right || left == -radius || right == radius) return false;
            for (int i = left + 1; i < right; i++) if ((image[row + i] & 255) >= 160) return false;
            center[j] = (left + right) * .5f / gap;
            size[j] = (right - left + 1) / gap;
        }
        return size[0] <= .53f && center[1] - center[0] >= .12f && center[1] - center[2] >= .12f
                && center[3] > center[2] && size[3] < .72f && size[4] > .7f
                && size[4] - size[3] >= .2f && size[5] < .55f && center[5] < center[4] - .06f;
    }

    static List<ScoreRestEvent> recoverOpeningQuarterRest(
            byte[] gray, int width, int height, List<MeasureRegion> measures,
            List<SixteenthRestDetector.Staff> staffs, List<ScoreNoteEvent> notes,
            List<ScoreRestEvent> rests) {
        if (gray == null || measures.isEmpty() || rests.isEmpty()) return rests;
        ScoreNoteEvent finalNote = null;
        for (var note : notes) {
            if (note.measureIndex() != 0) continue;
            if (finalNote != null || note.staffCount() != 1 || note.beamCount() != 0
                    || note.unbeamedDurationBeats() != 1 || note.kind() != ScoreNoteEvent.Kind.PITCHED)
                return rests;
            finalNote = note;
        }
        if (finalNote == null || finalNote.positionInMeasure() < .7f) return rests;
        ScoreRestEvent seed = null;
        for (var rest : rests) {
            if (rest.measureIndex() != 0) continue;
            if (seed != null || rest.staffCount() != 1 || rest.durationBeats() != 1)
                return rests;
            seed = rest;
        }
        if (seed == null || seed.positionInMeasure() >= finalNote.positionInMeasure()) return rests;
        float y = seed.pageY() * height;
        SixteenthRestDetector.Staff staff = null;
        for (var frame : staffs) {
            if (frame.index() != seed.staffIndex() || frame.count() != 1
                    || y < frame.top() || y > frame.bottom()) continue;
            if (staff != null) return rests;
            staff = frame;
        }
        if (staff == null) return rests;
        float gap = staff.gap();
        if (gap < 7 || gap > 32) return rests;
        var bar = measures.get(0);
        float left = bar.left() * width, span = (bar.right() - bar.left()) * width;
        int x = Math.round(left + seed.positionInMeasure() * span);
        float lastX = left + finalNote.positionInMeasure() * span;
        int halfWidth = Math.round(gap * .79f), halfHeight = Math.round(gap * 1.55f);
        int centerY = Math.round(y);
        if (x < halfWidth || centerY < halfHeight || centerY + halfHeight >= height)
            return rests;
        int from = x + Math.round(gap * 1.65f);
        int to = Math.min(width - halfWidth - 1,
                Math.min(x + Math.round(gap * 2.7f), Math.round(lastX - gap * 1.65f)));
        int best = -1;
        float bestMatch = .86f;
        for (int candidate = from; candidate <= to; candidate++) {
            float match = repeatedRestInk(
                    gray, width, x, candidate, centerY, halfWidth, halfHeight, staff);
            if (match > bestMatch) {
                bestMatch = match;
                best = candidate;
            }
        }
        if (best < 0) return rests;
        List<ScoreRestEvent> recovered = new ArrayList<>(rests);
        recovered.add(recovered.indexOf(seed) + 1, new ScoreRestEvent(
                0, (best - left) / span, seed.pageY(), seed.pageHeight(),
                seed.staffIndex(), seed.staffCount(), 1));
        return recovered;
    }

    /**
     * The complete lower-staff rhythm can locate a fourth-column rest in the upper staff.
     * Require both a one-quarter gap in the matching notes and the printed rest contour.
     */
    static List<ScoreRestEvent> recoverPairedOpeningQuarterRest(
            byte[] gray, int width, int height, List<MeasureRegion> measures,
            List<SixteenthRestDetector.Staff> staffs, List<ScoreNoteEvent> notes,
            List<ScoreRestEvent> rests) {
        if (gray == null || measures.isEmpty() || rests.size() < 3) return rests;
        List<ScoreNoteEvent> upperNotes = new ArrayList<>(3);
        ScoreNoteEvent lowerNote = null;
        for (var note : notes) {
            if (note.measureIndex() != 0) continue;
            if (note.staffCount() != 2 || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.beamCount() != 0 || note.unbeamedDurationBeats() != 1
                    || note.augmentationDots() != 0 || note.tiedFromPrevious()) return rests;
            if (note.staffIndex() == 0) upperNotes.add(note);
            else if (note.staffIndex() == 1 && lowerNote == null) lowerNote = note;
            else return rests;
        }
        if (upperNotes.size() != 3 || lowerNote == null) return rests;
        List<ScoreRestEvent> lowerRests = new ArrayList<>(3);
        for (var rest : rests) {
            if (rest.measureIndex() != 0) continue;
            if (rest.staffCount() != 2 || rest.staffIndex() != 1
                    || rest.durationBeats() != 1 || rest.isFullMeasure()) return rests;
            lowerRests.add(rest);
        }
        if (lowerRests.size() != 3) return rests;
        upperNotes.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        lowerRests.sort(Comparator.comparingDouble(ScoreRestEvent::positionInMeasure));
        float first = upperNotes.get(0).positionInMeasure();
        float second = upperNotes.get(1).positionInMeasure();
        float third = upperNotes.get(2).positionInMeasure();
        var seed = lowerRests.get(2);
        float step = (third - first) / 2;
        if (step < .1f || Math.abs(second - first - step) > step * .2f
                || Math.abs(seed.positionInMeasure() - third - step) > step * .25f
                || Math.abs(first - lowerRests.get(0).positionInMeasure()) > step * .25f
                || Math.abs(second - lowerRests.get(1).positionInMeasure()) > step * .25f
                || Math.abs(third - lowerNote.positionInMeasure()) > step * .25f) return rests;

        var bar = measures.get(0);
        SixteenthRestDetector.Staff upper = null, lower = null;
        for (var staff : staffs) {
            float middle = (staff.top() + staff.bottom()) / (2 * height);
            if (staff.count() != 2 || middle < bar.top() || middle > bar.bottom()) continue;
            if (staff.index() == 0 && upper == null) upper = staff;
            else if (staff.index() == 1 && lower == null) lower = staff;
            else return rests;
        }
        if (upper == null || lower == null || lower.gap() < 7 || lower.gap() > 32
                || Math.abs(upper.gap() - lower.gap()) > lower.gap() * .1f) return rests;
        float left = bar.left() * width, span = (bar.right() - bar.left()) * width;
        int x = Math.round(left + seed.positionInMeasure() * span);
        int sourceY = Math.round(seed.pageY() * height);
        int targetY = Math.round(upper.bottom()
                - (lower.bottom() - sourceY) * upper.gap() / lower.gap());
        int halfWidth = Math.round(lower.gap() * .79f), halfHeight = Math.round(lower.gap() * 1.55f);
        int tolerance = Math.round(lower.gap() * .35f);
        int margin = halfWidth + tolerance + 3;
        if (sourceY < lower.top() || sourceY > lower.bottom()
                || x - margin < left || x + margin >= left + span
                || x - margin < 0 || x + margin >= width
                || sourceY - halfHeight < 0 || sourceY + halfHeight >= height
                || targetY - halfHeight - tolerance < 0
                || targetY + halfHeight + tolerance >= height) return rests;

        int rowWidth = 2 * halfWidth + 1;
        int[] exemplar = new int[rowWidth * (2 * halfHeight + 1)];
        int[] trial = new int[exemplar.length];
        quarterRestContrast(gray, width, x, sourceY, halfWidth, halfHeight, exemplar);
        double best = .86;
        int bestX = x, bestY = targetY;
        for (int dy = -tolerance; dy <= tolerance; dy++) {
            for (int dx = -tolerance; dx <= tolerance; dx++) {
                quarterRestContrast(gray, width, x + dx, targetY + dy, halfWidth, halfHeight, trial);
                double match = quarterRestContourMatch(exemplar, trial, rowWidth, halfHeight);
                if (match > best) {
                    best = match;
                    bestX = x + dx;
                    bestY = targetY + dy;
                }
            }
        }
        if (best == .86) return rests;
        List<ScoreRestEvent> recovered = new ArrayList<>(rests);
        recovered.add(recovered.indexOf(seed), new ScoreRestEvent(
                0, (bestX - left) / span, (float) bestY / height,
                seed.pageHeight() * upper.gap() / lower.gap(), 0, 2, 1));
        return recovered;
    }

    private static void quarterRestContrast(
            byte[] gray, int width, int x, int y, int halfWidth, int halfHeight, int[] profile) {
        int k = 0;
        for (int row = y - halfHeight; row <= y + halfHeight; row++) {
            int left = row * width + x - halfWidth, right = row * width + x + halfWidth;
            // Adjacent paper and staff rules give the local reference for this row.
            int leftReference = Math.max(gray[left - 3] & 255, gray[left - 2] & 255);
            int rightReference = Math.max(gray[right + 2] & 255, gray[right + 3] & 255);
            int paper = Math.min(leftReference, rightReference);
            for (int i = left; i <= right; i++) {
                profile[k++] = Math.max(0, paper - (gray[i] & 255) - 8);
            }
        }
    }

    private static double quarterRestContourMatch(
            int[] exemplar, int[] trial, int rowWidth, int halfHeight) {
        int from = 0;
        double least = 1;
        for (int section = 1; section <= 3; section++) {
            int to = section == 3 ? exemplar.length : rowWidth * (section * halfHeight * 2 / 3);
            long joined = 0, exemplarEnergy = 0, trialEnergy = 0;
            for (int i = from; i < to; i++) {
                int a = exemplar[i], b = trial[i];
                joined += (long) a * b;
                exemplarEnergy += (long) a * a;
                trialEnergy += (long) b * b;
            }
            if (exemplarEnergy < 160000 || trialEnergy < 160000) return 0;
            least = Math.min(least, joined / Math.sqrt((double) exemplarEnergy * trialEnergy));
            from = to;
        }
        return least;
    }

    private static float repeatedRestInk(
            byte[] gray, int width, int source, int candidate, int centerY, int halfWidth,
            int halfHeight, SixteenthRestDetector.Staff staff) {
        int joint = 0, either = 0;
        for (int section = -1; section <= 1; section++) {
            int common = 0, union = 0;
            int first = section == -1 ? -halfHeight : (section * 2 - 1) * halfHeight / 3;
            int last = section == 1 ? halfHeight + 1 : (section * 2 + 1) * halfHeight / 3;
            for (int dy = first; dy < last; dy++) {
                int row = centerY + dy;
                float phase = (staff.bottom() - row) / staff.gap();
                int rule = Math.round(phase);
                if (rule >= 0 && rule <= 4 && Math.abs(phase - rule) <= .25f) continue;
                for (int dx = -halfWidth; dx <= halfWidth; dx++) {
                    boolean a = (gray[row * width + source + dx] & 255) < 165;
                    boolean b = (gray[row * width + candidate + dx] & 255) < 165;
                    if (a || b) union++;
                    if (a && b) common++;
                }
            }
            if (common < staff.gap() || common < union * .78f) return 0;
            joint += common;
            either += union;
        }
        return (float) joint / either;
    }

    /** A physically separate barline cannot supply a flag to the preceding bare shaft. */
    static boolean bareQuarterBesideBarline(
            byte[] gray, int width, int height, Component head, Staff staff, List<Component> peers,
            MeasureRegion measure) {
        if (gray == null || staff.gap < 7 || staff.gap > 32) return false;
        float gap = staff.gap;
        int edge = Math.round(measure.right() * width);
        if (edge - head.centerX() < gap || edge - head.centerX() > gap * 2.1f) return false;
        int top = Math.max(0, Math.round(staff.top + gap * .38f));
        int bottom = Math.min(height - 1, Math.round(staff.bottom - gap * .38f));
        int limit = Math.min(width - 1, edge + Math.round(gap * 1.45f));
        for (int x = edge; x <= limit; x++) {
            int dark = 0;
            for (int y = top; y <= bottom; y++)
                if ((gray[y * width + x] & 255) < 165) dark++;
            if (dark < (bottom - top + 1) * .87f
                    || !OmrMeasurePostProcessor.verticalRuleAt(gray, width, x, top, bottom, gap))
                continue;
            return bareRuleTerminatedStem(gray, width, height, head, staff, peers, x - 2);
        }
        return false;
    }

    /** A shared chord shaft can cross broken staff rails beneath a completely bare upper cap. */
    static boolean bareSplitRasterChordCap(byte[] gray, byte[] raw, int width, int height,
            Component head, Staff staff, List<Component> heads) {
        float gap = staff.gap;
        if (gray == null || raw == null || raw == gray || gap < 20 || gap > 42) return false;
        int x = Math.round(head.centerX());
        float top = PrintedStaffDiscovery.staffRuleAt(staff, 0, x, width);
        if (head.centerY() < top + gap * 2.7f || head.centerY() > top + gap * 3.25f) return false;
        int blank = Math.max(1, Math.round(gap * .16f));
        int[] sourceStem = attachedRawStem(raw, width, height, head, gap, blank, 202);
        int[] analysisStem = attachedRawStem(gray, width, height, head, gap, blank, 202);
        if (!sameUpstem(sourceStem, analysisStem, gap)
                || head.centerY() - sourceStem[1] < gap * 3.1f || head.centerY() - sourceStem[1] > gap * 4.1f
                || !unadornedUpstemCap(raw, width, height, staff, sourceStem)
                || !unadornedUpstemCap(gray, width, height, staff, analysisStem)
                || !printedFilledOval(raw, width, head, gap) || !printedFilledOval(gray, width, head, gap))
            return false;
        for (Component mate : heads) {
            float dy = mate.centerY() - head.centerY();
            if (Math.abs(mate.centerX() - head.centerX()) > gap * .18f
                    || dy < gap * .82f || dy > gap * 1.20f) continue;
            int[] otherSource = attachedRawStem(raw, width, height, mate, gap, blank, 202);
            int[] otherAnalysis = attachedRawStem(gray, width, height, mate, gap, blank, 202);
            if (sameUpstem(sourceStem, otherSource, gap) && sameUpstem(analysisStem, otherAnalysis, gap)
                    && printedFilledOval(raw, width, mate, gap) && printedFilledOval(gray, width, mate, gap))
                return true;
        }
        return false;
    }

    static boolean sameUpstem(int[] a, int[] b, float gap) {
        return a != null && b != null && a[2] == -1 && b[2] == -1
                && Math.abs(a[0] - b[0]) <= gap * .13f && Math.abs(a[1] - b[1]) <= gap * .18f;
    }

    private static boolean unadornedUpstemCap(byte[] gray, int width, int height, Staff staff, int[] stem) {
        float gap = staff.gap;
        int x = stem[0], y = stem[1], inner = Math.round(gap * .25f), outer = Math.round(gap * 1.08f);
        int first = y - Math.round(gap * .28f), last = y + Math.round(gap * 1.82f);
        float distance = PrintedStaffDiscovery.staffRuleAt(staff, 0, x, width) - y;
        if (distance < gap * .34f || distance > gap * .74f
                || x - outer < 0 || x + outer >= width || first < 0 || last >= height) return false;
        for (int column = x - outer; column <= x + outer; column++) {
            if (Math.abs(column - x) < inner) continue;
            float rule = PrintedStaffDiscovery.staffRuleAt(staff, 0, column, width);
            for (int row = first; row <= last; row++) {
                float phase = (row - rule) / staff.pitchGap;
                int index = Math.round(phase);
                // A pale rule may cross the shaft after the physical tip, with two bare flanks at the tip.
                if (row > y + gap * .30f && index >= 0 && index < 5 && Math.abs(phase - index) <= .25f)
                    continue;
                if ((gray[row * width + column] & 255) < 205) return false;
            }
        }
        return true;
    }

    /** Staff stripes from a tilted scan must meet both flanks at the same corrected row. */
    private static boolean clearSlopingQuarterShaft(byte[] labels, byte[] gray, int width, int height,
            int[] shaft, float bottom, float gap) {
        return clearSlopingQuarterShaft(labels, gray, width, height, shaft, bottom, gap, false);
    }

    private static boolean clearSlopingQuarterShaft(byte[] labels, byte[] gray, int width, int height,
            int[] shaft, float bottom, float gap, boolean leftDivider) {
        int x = shaft[0], tip = shaft[1], direction = shaft[2];
        int sample = Math.round(gap * 4.5f);
        var left = PrintedDirectionStaff.printedRules(gray, width, height, x - sample, bottom, gap);
        var right = PrintedDirectionStaff.printedRules(gray, width, height, x + sample, bottom, gap);
        if (left == null || right == null || Math.abs(left[1] - right[1]) > gap * .12f) return false;
        float slope = (right[0] - left[0]) / (2 * sample);
        if (Math.abs(slope) < .025f || Math.abs(slope) > .10f) return false;
        int radius = (int) Math.ceil(gap * (leftDivider ? 2.65f : 2.15f)) + 1;
        int size = 2 * radius + 1;
        int yReach = radius + Math.round(radius * Math.abs(slope)) + 1;
        if (x < radius || x + radius >= width || tip < yReach || tip + yReach >= height) return false;
        byte[] ink = new byte[size * size], roles = new byte[ink.length];
        for (int column = 0; column < size; column++) {
            int dx = column - radius;
            int from = (tip - radius + Math.round(dx * slope)) * width + x + dx;
            for (int y = 0, at = column; y < size; y++, at += size, from += width) {
                ink[at] = gray[from];
                roles[at] = labels[from];
            }
        }
        return leftDivider
                ? PlainQuarterShaftInk.clearBesideLeftDivider(roles, ink, size, size, radius, radius, direction, gap)
                : PlainQuarterShaftInk.clear(roles, ink, size, size, radius, radius, direction, gap);
    }

    /** A lower fermata can intersect a quarter shaft and masquerade as the note's flag. */
    static boolean invertedFermataOwnsShaftTip(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, float gap) {
        if (!sameRaster(gray, raw) || gray == raw || gap < 11 || gap > 26
                || !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap))
            return false;
        int[] up = attachedRawStem(gray, width, height, head, gap);
        int[] down = attachedRawStem(raw, width, height, head, gap);
        if (up == null || down == null || up[2] != 1 || down[2] != 1
                || !FloatingTremoloPairs.corroboratesVoiceShaft(up, down, gap)) return false;
        var prepared = NoteArticulationDetector.invertedAtShaft(
                labels, gray, width, height, head.centerX(), head.centerY(), gap, up[1]);
        var original = NoteArticulationDetector.invertedAtShaft(
                labels, raw, width, height, head.centerX(), head.centerY(), gap, down[1]);
        return prepared != null && original != null
                && Math.abs(prepared.x() - original.x()) <= gap * .12f
                && Math.abs(prepared.y() - original.y()) <= gap * .12f
                && cleanShaftBeforeFermataDot(gray, width, head, gap, up[0], prepared.y())
                && cleanShaftBeforeFermataDot(raw, width, head, gap, down[0], original.y());
    }

    private static boolean cleanShaftBeforeFermataDot(
            byte[] ink, int width, Component head, float gap, int x, float dotY) {
        int first = Math.max(head.maxY() + 1, Math.round(head.centerY() + gap * .8f));
        int last = Math.round(dotY - gap * .3f);
        int center = Math.round(gap * .20f), flank = Math.round(gap * .72f);
        if (last - first < gap * .45f || x < flank || x + flank >= width) return false;
        for (int y = first; y <= last; y++) {
            int sideInk = 0;
            for (int dx = -flank; dx <= flank; dx++)
                if (Math.abs(dx) > center && (ink[y * width + x + dx] & 255) < 146) sideInk++;
            if (sideInk > gap * .14f) return false;
        }
        return true;
    }

    private static boolean barePrintedQuarterShaft(
            byte[] labels, byte[] gray, byte[] original, int width, int height, Component head, float gap, float bottom) {
        return barePrintedQuarterShaft(labels, gray, original, width, height, head, gap, bottom,
                Float.NEGATIVE_INFINITY);
    }

    static boolean barePrintedQuarterShaft(byte[] labels, byte[] gray, byte[] original,
            int width, int height, Component head, float gap, float bottom, float boundary) {
        if (gray == null || original == null || gray == original || gap < 8 || gap > 25
                || head.maxX() - head.minX() + 1 < gap * 1.16f || head.maxY() - head.minY() + 1 < gap * .96f
                || head.maxX() - head.minX() + 1 > (gap < 12 ? Math.ceil(gap * 1.75f) : gap * 1.75f) || head.maxY() - head.minY() + 1 > gap * 1.45f
                || head.area() < gap * gap * .77f
                || HollowHeadEvidence.hasOpenCenter(labels, gray, width, height, head, gap)
                || HollowHeadEvidence.hasOpenCenter(labels, original, width, height, head, gap)) return false;
        int[] prepared = attachedRawStem(gray, width, height, head, gap);
        int[] source = attachedRawStem(original, width, height, head, gap);
        if (prepared == null || source == null || source[2] != prepared[2]
                || Math.abs(source[0] - prepared[0]) > gap * .17f
                || Math.abs(source[1] - prepared[1]) > gap * .17f) return false;
        float length = (source[1] - head.centerY()) * source[2];
        if (gap < 12 && source[2] == 1 && length >= gap * 2.15f && length < gap * 2.9f)
            return bareShortDownstem(labels, gray, original, width, height, head, source, gap, bottom);
        return length >= gap * 2.9f && length <= gap * 3.9f
                && (gap < 12
                        ? clearSlopingQuarterShaft(labels, gray, width, height, prepared, bottom, gap)
                                        && clearSlopingQuarterShaft(labels, original, width, height, source, bottom, gap)
                                || prepared[2] == 1 && head.centerX() - boundary >= gap * 1.25f
                                        && head.centerX() - boundary <= gap * 2.4f
                                        && leftDividerBesideQuarterTip(gray, original, width, height,
                                                prepared, source, boundary, bottom, gap)
                                        && clearSlopingQuarterShaft(labels, gray, width, height,
                                                prepared, bottom, gap, true)
                                        && clearSlopingQuarterShaft(labels, original, width, height,
                                                source, bottom, gap, true)
                        : PlainQuarterShaftInk.clear(labels, gray, width, height, prepared[0], prepared[1], prepared[2], gap)
                                && PlainQuarterShaftInk.clear(labels, original, width, height, source[0], source[1], source[2], gap))
                // A narrow flag can pass the broad branch test. Its own hook in both planes
                // is positive evidence against treating this shaft as bare.
                && !(hasCurvedFlag(labels, gray, width, height, head, gap,
                                prepared[0], prepared[1], prepared[2] < 0)
                        && hasCurvedFlag(labels, original, width, height, head, gap,
                                source[0], source[1], source[2] < 0)
                        && (gap >= 12 || BeamCountEvidence.attachedFlagShoulder(gray, width, height, prepared[0], prepared[1], gap)
                                && BeamCountEvidence.attachedFlagShoulder(original, width, height, source[0], source[1], gap)));
    }

    /** A full-height neighboring barline can darken the outside paper sample of a bare downstem. */
    /** Follows a short grayscale hit to the finite optical cap of its bent downstem. */
    private static boolean bareShortDownstem(
            byte[] labels, byte[] gray, byte[] original, int width, int height,
            Component head, int[] shortShaft, float gap, float bottom) {
        int x = shortShaft[0], margin = Math.round(gap * .36f);
        int start = head.maxY() + 1, limit = Math.round(head.centerY() + gap * 3.35f);
        if (head.minX() - margin < 0 || head.minX() + margin >= width || start < 0
                || limit >= height || start > shortShaft[1]) return false;
        int tip = start - 1;
        for (int y = start; y <= limit; y++) {
            int next = x, darkest = 185;
            for (int column = Math.max(x - 1, head.minX() - margin);
                    column <= Math.min(x + 1, head.minX() + margin); column++) {
                int at = y * width + column;
                if (labels[at] != OmrMeasurePostProcessor.STEM_OR_REST) continue;
                int tone = Math.max(gray[at] & 255, original[at] & 255);
                if (tone >= darkest) continue;
                darkest = tone;
                next = column;
            }
            if (darkest == 185) break;
            x = next;
            tip = y;
        }
        if (tip - shortShaft[1] < gap * .36f || tip >= limit
                || tip - head.centerY() < gap * 2.9f
                || tip - bottom < gap * .65f || tip - bottom > gap * 1.35f)
            return false;
        int[] cap = {x, tip, 1};
        return clearSlopingQuarterShaft(labels, gray, width, height, cap, bottom, gap)
                && clearSlopingQuarterShaft(labels, original, width, height, cap, bottom, gap)
                && !hasCurvedFlag(labels, gray, width, height, head, gap, x, tip, false)
                && !hasCurvedFlag(labels, original, width, height, head, gap, x, tip, false);
    }

    private static boolean leftDividerBesideQuarterTip(byte[] gray, byte[] original, int width, int height,
            int[] tip, int[] rawTip, float boundary, float bottom, float gap) {
        int divider = Math.round(boundary - gap * .61f);
        if (tip[0] - divider < gap * 1.55f || tip[0] - divider > gap * 2.18f) return false;
        var staff = PrintedDirectionStaff.printedRules(gray, width, height, divider, bottom, gap);
        var rawStaff = PrintedDirectionStaff.printedRules(original, width, height, divider, bottom, gap);
        if (staff == null || rawStaff == null || Math.abs(staff[0] - rawStaff[0]) > gap * .17f
                || Math.abs(staff[1] - rawStaff[1]) > gap * .10f
                || Math.abs(tip[1] - staff[0]) > gap * .23f
                || Math.abs(rawTip[1] - rawStaff[0]) > gap * .23f) return false;
        int end = Math.round(staff[0] - staff[1] * .16f);
        int start = Math.round(staff[0] - staff[1] * 3.84f);
        if (start < 0 || end >= height || divider < 8 || divider + 8 >= width) return false;
        for (int x0 = divider - 2; x0 <= divider + 2; x0++) {
            for (int drift = -2; drift <= 2; drift++) {
                int length = end - start + 1, ink = 0, narrow = 0;
                for (int y = start; y <= end; y++) {
                    int x = x0 + Math.round((y - (start + end) * .5f) * drift * .04f);
                    int at = y * width + x;
                    if ((gray[at] & 255) >= 155 || (original[at] & 255) >= 155) continue;
                    ink++;
                    if ((gray[at - 4] & 255) >= 170 && (gray[at + 4] & 255) >= 170
                            && (original[at - 4] & 255) >= 170 && (original[at + 4] & 255) >= 170) narrow++;
                }
                if (ink >= length * .90f && narrow >= length * .55f) return true;
            }
        }
        return false;
    }

    // Two shafts can terminate on the same staff line. The connection is
    // not a beam when both flanks contain only ordinary ruling and the
    // spaces where the flag would return are clear on both exposures.
    static boolean lowerRuleCandidate(int count, int index, int step, int beams, boolean recovered) {
        if (count == 1) return step == 7 && beams == 1 && !recovered;
        return count == 2 && index == 1 && ((step == 7 || step == 8) && (beams == 1 || beams == 2)
                || step == 5 && beams == 1 && !recovered);
    }

    static boolean lowerRuleStem(byte[] gray, byte[] raw, int w, int h,
            Component head, float bottom, float gap, boolean extendsBelow) {
        if (gray == raw || !sameRaster(gray, raw) || !(gap >= 10 && gap <= 24)
                || !Float.isFinite(bottom) || Math.abs(head.centerY() - bottom
                        + (extendsBelow ? 2.5f : 3.75f) * gap) > (extendsBelow ? .25f : .50f) * gap)
            return false;
        var shaft = attachedRawStem(gray, w, h, head, gap);
        if (shaft == null || shaft[2] != 1 || !extendsBelow && Math.abs(shaft[1] - bottom) > .46f * gap
                || head.centerX() - shaft[0] < .30f * gap || head.centerX() - shaft[0] > .96f * gap) return false;
        int x = shaft[0], tip = Math.round(bottom);
        int cut = BeamInkThreshold.at(raw, w, h, x, Math.round(head.centerY()), tip, gap);
        var second = attachedRawStem(raw, w, h, head, gap, Math.max(1, Math.round(gap * .16f)), cut);
        if (second == null || second[2] != 1 || Math.abs(second[1] - shaft[1]) > .22f * gap
                || Math.abs(second[0] - x) > .22f * gap) return false;
        if (extendsBelow && (!exposedLowerTip(gray, w, h, x, shaft[1], bottom, gap, 145)
                || !exposedLowerTip(raw, w, h, second[0], second[1], bottom, gap, cut))) return false;
        x = Math.max(x, second[0]);
        return thinRuleTip(gray, w, h, x, bottom, gap, 124, extendsBelow)
                && thinRuleTip(raw, w, h, x, bottom, gap, Math.round(.73f * cut), extendsBelow);
    }

    // When the downstem crosses the bottom line, the bare extension
    // must continue into white space with neither a beam nor a flag.
    static boolean exposedLowerTip(byte[] ink, int w, int h, int x, int tip, float bottom, float gap, int cut) {
        if (ink == null || ink.length != (long) w * h || !(gap >= 10 && gap <= 24)
                || x < 2 * gap || x + 2 * gap >= w || !(bottom > gap)
                || tip - bottom < .68f * gap || tip - bottom > 1.20f * gap
                || tip + gap >= h) return false;
        int inner = Math.round(.29f * gap), outer = Math.round(1.12f * gap);
        int dark = 0;
        for (int row = Math.round(bottom + .40f * gap); row <= tip + .32f * gap; row++) {
            boolean shaft = false;
            for (int dx = -outer; dx <= outer; dx++) {
                if ((ink[row * w + x + dx] & 255) >= cut) continue;
                if (Math.abs(dx) >= inner || row >= tip + .19f * gap) return false;
                shaft = true;
            }
            if (shaft) dark++;
        }
        return dark >= .25f * gap;
    }

    static boolean thinRuleTip(byte[] ink, int w, int h, int x, float bottom, float gap, int cut) {
        return thinRuleTip(ink, w, h, x, bottom, gap, cut, false);
    }

    static boolean thinRuleTip(byte[] ink, int w, int h, int x, float bottom, float gap,
            int cut, boolean exposed) {
        if (ink == null || ink.length != (long) w * h || !(gap >= 10 && gap <= 24)
                || x < 2 * gap || x + 2 * gap >= w || !(bottom >= 3 * gap && bottom + gap < h)) return false;
        int first = Math.round(1.17f * gap), last = Math.round(1.72f * gap);
        boolean softened = false;
        for (int side = -1; side <= 1; side += 2) {
            int support = 0, dark = 0, upper = 0;
            for (int dx = first; dx <= last; dx++) {
                int col = x + side * dx, count = 0;
                for (int row = Math.round(bottom - .44f * gap); row <= bottom + .45f * gap; row++)
                    if ((ink[row * w + col] & 255) < cut) count++;
                for (int row = Math.round(bottom - 1.44f * gap); row < bottom - .55f * gap; row++)
                    if ((ink[row * w + col] & 255) < cut) upper++;
                if (count > 0) support++;
                dark += count;
            }
            int columns = last - first + 1;
            if (support < .85f * columns || upper > columns * gap * .36f) return false;
            if (dark > columns * gap * .37f) {
                // Only a proved free extension can tolerate a blurred edge on
                // one flank. Require an unbroken narrow core at half intensity.
                if (!exposed || softened || dark > columns * (gap * .37f + 2)) return false;
                int core = 0, widest = 0;
                for (int row = Math.round(bottom - .44f * gap); row <= bottom + .45f * gap; row++) {
                    int count = 0;
                    for (int dx = first; dx <= last; dx++)
                        if ((ink[row * w + x + side * dx] & 255) < cut / 2) count++;
                    core += count;
                    widest = Math.max(widest, count);
                }
                if (widest != columns || core > columns * gap * .37f) return false;
                softened = true;
            }
            if (side < 0) continue;
            int filled = 0;
            for (int dx = Math.round(.36f * gap); dx <= last; dx++) {
                int col = x + side * dx, count = 0;
                for (int row = Math.round(bottom - 1.66f * gap); row <= bottom + .55f * gap; row++)
                    if ((ink[row * w + col] & 255) < cut) count++;
                if (count > gap) filled++;
            }
            if (filled > gap * .16f) return false;
        }
        // A downstem flag curls up to the right. It must cross the
        // intervening space even when the root is hidden in a rule.
        int clear = 0;
        for (int row = Math.round(bottom - .78f * gap); row <= bottom - .25f * gap; row++) {
            boolean light = true;
            for (int dx = Math.round(.27f * gap); dx <= last; dx++) {
                if ((ink[row * w + x + dx] & 255) >= cut) continue;
                light = false;
                break;
            }
            if (light) clear++;
        }
        return clear >= .13f * gap;
    }

    // A slanted scan can leave a few dark pixels outside a semantic rule.
    // Require three full bilateral rules and no intervening flag or beam shoulder.
    static boolean bareRuledTip(byte[] ink, int w, int h, int x, int tip, float top, float gap) {
        if (ink == null || !(gap >= 9 && gap <= 32)) return false;
        float phase = (tip - top) / gap;
        int line = Math.round(phase);
        if (line < 2 || line > 4 || Math.abs(phase - line) > .35f) return false;
        int inner = Math.round(gap * .4f), outer = Math.round(gap * 1.65f);
        int lo = tip - Math.round(gap * 2.5f), hi = tip + Math.round(gap * .46f);
        if (x - outer < 0 || x + outer >= w || lo < 0 || hi >= h) return false;
        int width = outer - inner + 1;
        int previous = -1, bands = 0, run = 0, excess = 0, pending = 0;
        int leftInk = 0, rightInk = 0;
        for (int y = lo; y <= hi; y++) {
            int left = 0, right = 0;
            for (int dx = inner; dx <= outer; dx++) {
                if ((ink[y * w + x - dx] & 255) < 165) left++;
                if ((ink[y * w + x + dx] & 255) < 165) right++;
            }
            if (Math.min(left, right) < width * .7f) {
                // Forgive one fringe row on either edge of a proved rule.
                excess += pending;
                if (excess > width * .5f) return false;
                pending = run == 0 ? left + right : 0;
                // Include the fringes in each flank's thickness. A beam laid
                // against a staff line can otherwise hide in the tolerated edge.
                if (run != 0 && (Math.max(leftInk + left, rightInk + right) > gap * width * .38f
                        || Math.abs(leftInk + left - rightInk - right) > gap * width * .12f)) return false;
                leftInk = left;
                rightInk = right;
                run = 0;
                continue;
            }
            leftInk += left;
            rightInk += right;
            pending = 0;
            if (run++ == 0) {
                if (previous >= 0 && Math.abs(y - previous - gap) > gap * .23f) return false;
                previous = y;
                bands++;
            }
            if (run > Math.ceil(gap * .31f)) return false;
        }
        return bands == 3 && run == 0 && Math.abs(previous - tip) <= gap * .36f;
    }

    static boolean bareRuleTerminatedStem(
            byte[] gray, int width, int height, Component head, Staff staff, List<Component> heads) {
        return bareRuleTerminatedStem(gray, width, height, head, staff, heads, width - 1);
    }

    private static boolean bareRuleTerminatedStem(
            byte[] gray, int width, int height, Component head, Staff staff, List<Component> heads,
            int rightLimit) {
        if (gray == null) return false;
        float gap = staff.gap;
        int[] stem = attachedRawStem(gray, width, height, head, gap);
        if (stem == null) return false;
        int x = stem[0], tip = stem[1], direction = stem[2];
        float length = (tip - head.centerY()) * direction;
        if (direction == 1 && rightLimit == width - 1
                && length >= gap * 3 && length <= gap * 6.5f
                && bareRuledTip(gray, width, height, x, tip, staff.top, gap)) return true;
        if (length < gap * 3 || length > gap * 4.5f) return false;
        float phase = (tip - staff.top) / gap;
        int rule = Math.round(phase);
        if (rule < 0 || rule > 4 || Math.abs(phase - rule) > .24f) return false;
        int inner = Math.round(gap * .4f), outer = Math.round(gap * 1.4f);
        int rightOuter = Math.min(outer, rightLimit - x);
        if (rightOuter < gap * .8f) return false;
        int from = Math.round(-gap * .32f), to = Math.round(gap * 1.65f);
        if (x - outer < 0 || x + outer >= width
                || tip - to < 0 || tip + to >= height) return false;
        for (Component peer : heads) {
            if (peer == head || peer.minX() > rightLimit || Math.abs(peer.centerX() - head.centerX()) > gap * 4
                    || Math.abs(peer.centerY() - head.centerY()) > gap * 7) continue;
            int[] other = attachedRawStem(gray, width, height, peer, gap);
            if (other != null && other[2] == direction && Math.abs(other[1] - tip) < gap * .65f)
                return false;
        }
        int rules = 0;
        for (int offset = from; offset <= to; offset++) {
            int row = tip - direction * offset;
            int left = 0, right = 0;
            for (int dx = inner; dx <= outer; dx++) {
                if ((gray[row * width + x - dx] & 255) < 200) left++;
                if (dx <= rightOuter && (gray[row * width + x + dx] & 255) < 200)
                    right++;
            }
            if (left == 0 && right == 0) continue;
            float rowPhase = (row - staff.top) / gap;
            int rowRule = Math.round(rowPhase);
            if (rightLimit < width - 1 && rowRule >= 0 && rowRule <= 4
                    && Math.abs(rowPhase - rowRule) <= .31f
                    && !darkStemFlank(gray, width, row, x, inner, outer, rightOuter)) continue;
            if (rowRule < 0 || rowRule > 4 || Math.abs(rowPhase - rowRule) > .24f
                    || left < (outer - inner + 1) * .9f
                    || right < (rightOuter - inner + 1) * .9f) return false;
            if (rowRule == rule) rules++;
        }
        return rules > 0 && rules <= Math.ceil(gap * .26f);
    }

    private static boolean darkStemFlank(byte[] gray, int width, int row, int x,
            int inner, int leftOuter, int rightOuter) {
        for (int dx = inner; dx <= leftOuter; dx++)
            if ((gray[row * width + x - dx] & 255) < 165
                    || dx <= rightOuter && (gray[row * width + x + dx] & 255) < 165) return true;
        return false;
    }

    /** Reject a false semantic endpoint only when the longer raw shaft is bare. */
    static boolean barePaleStemEndpoint(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        float gap = staff.gap;
        int threshold =
                BeamInkThreshold.at(
                                gray,
                                width,
                                height,
                                Math.round(head.centerX()),
                                Math.round(head.centerY() - gap * 5),
                                Math.round(head.centerY() + gap * 5),
                                gap)
                        + 5;
        if (attachedRawStem(
                        gray,
                        width,
                        height,
                        head,
                        gap,
                        Math.max(1, Math.round(gap * .16f)),
                        threshold)
                != null) return false;
        int[] stem = paleStemEndpoint(labels, gray, width, height, head, staff);
        if (stem == null) return false;
        boolean up = stem[2] < 0;
        int[] flagged = paleStemToDoubleBeam(labels, gray, width, height, head, staff);
        if (flagged != null
                && StemAttachmentEvidence.rootedPaleFlag(
                        labels,
                        gray,
                        width,
                        height,
                        head,
                        gap,
                        flagged[0],
                        flagged[1],
                        flagged[2] < 0)) return false;
        if (hasCurvedFlag(labels, gray, width, height, head, gap, stem[0], stem[1], up)
                || StemAttachmentEvidence.rootedPaleFlag(labels, gray, width, height, head, gap, stem[0], stem[1], up)
                || OutlinedBeamInk.count(gray, width, height, stem, head.centerY(), gap) > 0)
            return false;
        int top = Math.max(0, stem[1] - Math.round(gap * (up ? .2f : 1.85f)));
        int bottom = Math.min(height - 1, stem[1] + Math.round(gap * (up ? 1.85f : .2f)));
        for (float offset : new float[] {-.65f, -.4f, .4f, .65f}) {
            int x = stem[0] + Math.round(offset * gap);
            int inner = stem[0] + Math.round(Math.copySign(.4f, offset) * gap);
            if (SingleShaftChords.thickNonHeadBands(gray, labels, width, height, x, top, bottom, staff, inner, true)
                    > 0) return false;
        }
        return true;
    }

    // Called only after independent shafts and two full printed rails agree.
    static int[] paleDoubleRailBodyEndpoint(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        if (gray == null) return null;
        float gap = staff.gap;
        int[] trace =
                attachedRawStem(
                        gray, width, height, head, gap, Math.max(1, Math.round(gap * .16f)), 245);
        if (trace == null || Math.abs(trace[1] - head.centerY()) > gap * 5.5f) return null;
        int flank = Math.max(3, Math.round(gap * .45f)), direction = trace[2];
        int centerRadius = Math.max(2, Math.round(gap * .3f));
        for (int offset = -centerRadius; offset <= centerRadius; offset++) {
            int x = trace[0] + offset;
            int edge = direction < 0 ? head.maxX() : head.minX();
            if (x - flank < 0 || x + flank >= width || Math.abs(x - edge) > Math.round(gap * .3f))
                continue;
            int blanks = 0;
            boolean connected = true;
            for (int y = Math.round(head.centerY());
                    (trace[1] - y) * direction >= 0;
                    y += direction) {
                if ((gray[y * width + x] & 255) < 245) blanks = 0;
                else if (++blanks > Math.max(1, Math.round(gap * .16f))) {
                    connected = false;
                    break;
                }
            }
            if (!connected) continue;
            float localGap = staff.pitchGap,
                    localBottom = staff.pitchBottom + staff.pitchSlope * (x - width * .5f);
            if (staff.pitchTrack != null) {
                float[] local = staff.pitchTrack.at(x);
                localBottom = local[0];
                localGap = local[1];
            }
            int first = direction < 0 ? head.minY() - 1 : head.maxY() + 1;
            int last = trace[1] - direction * Math.round(gap * 2.2f), samples = 0, support = 0;
            for (int y = first; (last - y) * direction >= 0; y += direction) {
                float rule = localBottom + Math.round((y - localBottom) / localGap) * localGap;
                if (Math.abs(y - rule) <= localGap * .2f) continue;
                int ink = gray[y * width + x] & 255;
                samples++;
                if (ink < 245
                        && (gray[y * width + x - flank] & 255) >= ink + 8
                        && (gray[y * width + x + flank] & 255) >= ink + 8) support++;
            }
            if (samples < Math.max(8, Math.round(gap * .6f)) || support < samples * .75f) continue;
            return new int[] {x, trace[1], direction};
        }
        return null;
    }

    /** A complete detached down-bow can extend a pale shaft trace beyond its real tip. */
    private static boolean detachedBowSeparatesStem(
            byte[] gray, int width, int height, int[] old, int[] stem, float gap) {
        if (old[2] != -1
                || stem[2] != -1
                || Math.abs(old[0] - stem[0]) > gap * .3f
                || stem[1] - old[1] < gap) return false;
        int left = Math.max(0, old[0] - Math.round(gap * 2)),
                right = Math.min(width - 1, old[0] + Math.round(gap * 2));
        int top = Math.max(0, old[1] - Math.round(gap * .5f)),
                bottom = Math.min(height - 1, stem[1] - 1);
        int w = right - left + 1, h = bottom - top + 1;
        if (h <= 0 || h > gap * 5) return false;
        boolean[] seen = new boolean[w * h];
        int[] queue = new int[w * h];
        for (int sy = top; sy <= Math.min(bottom, old[1] + Math.round(gap * .7f)); sy++)
            for (int sx = left + 1; sx < right; sx++) {
                int seed = (sy - top) * w + sx - left;
                if (seen[seed] || (gray[sy * width + sx] & 255) > 205) continue;
                int size = 1, take = 0;
                queue[0] = seed;
                seen[seed] = true;
                int minX = right, maxX = left, minY = bottom, maxY = top;
                while (take < size) {
                    int at = queue[take++], x = at % w, y = at / w;
                    minX = Math.min(minX, left + x);
                    maxX = Math.max(maxX, left + x);
                    minY = Math.min(minY, top + y);
                    maxY = Math.max(maxY, top + y);
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dx = -1; dx <= 1; dx++) {
                            int xx = x + dx, yy = y + dy;
                            if (xx < 0 || xx >= w || yy < 0 || yy >= h) continue;
                            int next = yy * w + xx;
                            if (!seen[next]
                                    && (gray[(top + yy) * width + left + xx] & 255) <= 205) {
                                seen[next] = true;
                                queue[size++] = next;
                            }
                        }
                }
                int gw = maxX - minX + 1, gh = maxY - minY + 1;
                if (minX <= left
                        || maxX >= right
                        || minY <= top
                        || maxY >= bottom
                        || old[0] < minX
                        || old[0] > maxX
                        || Math.abs(minY - old[1]) > gap * .5f
                        || gw < gap * .65f
                        || gw > gap * 1.8f
                        || gh < gap * .65f
                        || gh > gap * 1.8f) continue;
                boolean[] member = new boolean[w * h];
                for (int i = 0; i < size; i++) member[queue[i]] = true;
                int cap = 0, legs = 0, total = 0;
                for (int y = minY; y <= maxY; y++) {
                    int row = 0, a = 0, b = 0, middle = 0;
                    for (int x = minX; x <= maxX; x++)
                        if (member[(y - top) * w + x - left]) {
                            row++;
                            if (x < minX + gw * .25f) a++;
                            else if (x > maxX - gw * .25f) b++;
                            else middle++;
                        }
                    if (y < minY + gh * .4f && row >= gw * .75f) cap++;
                    if (y >= minY + gh * .45f && y < minY + gh * .85f) {
                        total++;
                        if (a > 0 && b > 0 && middle <= gw * .1f) legs++;
                    }
                }
                if (cap < Math.max(2, Math.round(gh * .18f)) || total < 3 || legs < total * .9f)
                    continue;
                int blanks = 0, longest = 0;
                for (int y = maxY + 1; y < stem[1]; y++) {
                    boolean blank = true;
                    for (int x = Math.max(0, stem[0] - 1);
                            x <= Math.min(width - 1, stem[0] + 1);
                            x++) if ((gray[y * width + x] & 255) < 205) blank = false;
                    blanks = blank ? blanks + 1 : 0;
                    longest = Math.max(longest, blanks);
                }
                if (longest >= Math.max(2, Math.round(gap * .16f))) return true;
            }
        return false;
    }

    static int[] paleStemEndpoint(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        if (gray == null) return null;
        float gap = staff.gap;
        int[] trace =
                attachedRawStem(
                        gray, width, height, head, gap, Math.max(1, Math.round(gap * .16f)), 245);
        if (trace != null && Math.abs(trace[1] - head.centerY()) > gap * 5.5f) {
            int[] strict =
                    attachedRawStem(
                            gray,
                            width,
                            height,
                            head,
                            gap,
                            Math.max(1, Math.round(gap * .16f)),
                            205);
            if (strict != null
                    && Math.abs(strict[1] - head.centerY()) <= gap * 5.5f
                    && detachedBowSeparatesStem(gray, width, height, trace, strict, gap))
                trace = strict;
        }
        if (trace == null || Math.abs(trace[1] - head.centerY()) > gap * 5.5f) return null;
        int flank = Math.max(3, Math.round(gap * .45f)), direction = trace[2];
        int centerRadius = Math.max(2, Math.round(gap * .3f));
        for (int offset = -centerRadius; offset <= centerRadius; offset++) {
            int x = trace[0] + offset;
            int edge = direction < 0 ? head.maxX() : head.minX();
            if (x - flank < 0 || x + flank >= width || Math.abs(x - edge) > Math.round(gap * .3f))
                continue;
            int blanks = 0;
            boolean connected = true;
            for (int y = Math.round(head.centerY());
                    (trace[1] - y) * direction >= 0;
                    y += direction) {
                if ((gray[y * width + x] & 255) < 245) blanks = 0;
                else if (++blanks > Math.max(1, Math.round(gap * .16f))) {
                    connected = false;
                    break;
                }
            }
            if (!connected) continue;
            float localGap = staff.pitchGap,
                    localBottom = staff.pitchBottom + staff.pitchSlope * (x - width * .5f);
            if (staff.pitchTrack != null) {
                float[] local = staff.pitchTrack.at(x);
                localBottom = local[0];
                localGap = local[1];
            }
            int first = Math.round(head.centerY()) + direction * Math.round(gap * .85f);
            int last = trace[1] - direction * Math.round(gap * 1.35f), samples = 0, support = 0;
            for (int y = first; (last - y) * direction >= 0; y += direction) {
                float rule = localBottom + Math.round((y - localBottom) / localGap) * localGap;
                if (Math.abs(y - rule) <= localGap * .2f) continue;
                int ink = gray[y * width + x] & 255;
                samples++;
                if (ink < 245
                        && (gray[y * width + x - flank] & 255) >= ink + 8
                        && (gray[y * width + x + flank] & 255) >= ink + 8) support++;
            }
            if (samples < Math.max(8, Math.round(gap * .6f)) || support < samples * .75f) continue;
            return new int[] {x, trace[1], direction};
        }
        return null;
    }

    /**
     * A very pale shaft needs two dark beams and a continuous centered ink path. Staff crossings
     * cannot supply its contrast; inspect the clear spaces instead.
     */
    static int[] paleStemToDoubleBeam(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        return paleStemToSupportedBeam(labels, gray, width, height, head, staff, false);
    }

    static int[] paleStemToSupportedBeam(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            boolean allowSinglePale) {
        int[] original =
                StemAttachmentEvidence.paleStemToSupportedBeamAtThreshold(
                        labels, gray, width, height, head, staff, allowSinglePale, 245);
        return original != null
                ? original
                : StemAttachmentEvidence.paleStemToSupportedBeamAtThreshold(
                        labels, gray, width, height, head, staff, allowSinglePale, 225);
    }
}
