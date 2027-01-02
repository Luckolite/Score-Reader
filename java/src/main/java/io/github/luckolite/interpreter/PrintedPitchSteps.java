// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.LedgerLineEvidence.printedLedgerLine;
import static io.github.luckolite.interpreter.OpposedBeamEvidence.filledBeamEndpointCore;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.RegionalPitchFrames.provedMeasuredLedgerStep;
import static io.github.luckolite.interpreter.RemoteLedgerEvidence.ledgerLineWithSingleWing;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;
import static io.github.luckolite.interpreter.UpperLedgerChains.shortLedgerRule;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

final class PrintedPitchSteps {
    private PrintedPitchSteps() {}

    private static boolean faintUpperPair(byte[] labels, byte[] gray, byte[] raw, int w,
            Component head, List<Component> heads, float gap) {
        if (gray == null || raw == null || labels == null || heads == null
                || gap < 8 || gap > 36 || head.centerY() < gap * 4.8f
                || !FilledHeadContours.filledThirdCore(labels, gray, w, head, gap)) return false;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        if (!PrintedNoteValues.stackedOpenPockets(gray, w, x, Math.round(head.centerY() + gap), gap)
                || !PrintedNoteValues.stackedOpenPockets(raw, w, x, Math.round(head.centerY() + gap), gap)) return false;
        Component next = null;
        for (var peer : heads) {
            float dx = peer.centerX() - head.centerX();
            if (dx < .7f * gap || dx > 3.8f * gap || Math.abs(peer.centerY() - y) > gap * .45f) continue;
            if (next == null || peer.centerX() < next.centerX()) next = peer;
        }
        if (next == null || next.centerX() - head.centerX() < gap * 1.8f
                || !FilledHeadContours.filledThirdCore(labels, gray, w, next, gap)) return false;
        int a = Math.round(head.centerX() + .62f * gap), b = Math.round(next.centerX() + .62f * gap);
        return faintPairedRails(gray, w, a, b, y, gap) && faintPairedRails(raw, w, a, b, y, gap);
    }

    // Dark parallel bands alone could belong to another voice. Follow both
    // faint uprights down to the heads, using the local paper as reference.
    static boolean faintPairedRails(byte[] ink, int w, int a, int b, int y, float gap) {
        return faintPairedRails(ink, w, a, b, y, gap, 2);
    }

    static boolean faintPairedRails(byte[] ink, int w, int a, int b, int y, float gap, int levels) {
        int margin = Math.max(2, Math.round(gap * .30f));
        int top = y - Math.round(gap * 4.5f), bottom = y - Math.round(gap * 1.75f);
        if (ink == null || w < 1 || gap < 8 || gap > 36 || top < 0 || a < margin || b + margin >= w || b - a < gap * 1.75f || y >= ink.length / w)
            return false;
        int start = -1, end = -1, rails = 0;
        for (int row = top; row <= bottom; row++) {
            int dark = 0;
            for (int x = a; x <= b; x++) if ((ink[row*w+x] & 255) < 120) dark++;
            if (dark >= (b - a + 1) * .88f) {
                if (start < 0) start = row;
            } else if (start >= 0) {
                if (row - start < gap*.24f || row - start > gap*.60f
                        || end >= 0 && (start - end < gap*.16f || start - end > gap*.58f)) return false;
                rails++;
                end = row;
                start = -1;
            }
        }
        if (rails != levels || start >= 0 || y - end < gap * 1.85f) return false;
        int stop = y - Math.round(gap * .58f);
        for (int axis : new int[]{a, b}) {
            int support = 0;
            for (int row = end; row < stop; row++) {
                int i = row*w + axis;
                int paper = Math.min(ink[i-margin] & 255, ink[i+margin] & 255);
                int stem = Math.min(ink[i] & 255, Math.min(ink[i-1] & 255, ink[i+1] & 255));
                if (stem < 225 && paper - stem >= 18) support++;
            }
            if (support < (stop - end) * .53f) return false;
        }
        return true;
    }

    /** A distant note on a short final system needs the ledger series connected to its staff. */
    private static boolean hasCompactTerminalLedger(
            byte[] gray, int width, int height, Component head, float bottom, float gap) {
        if (gray == null) return true;
        float top = bottom - 4 * gap;
        int direction = head.centerY() < top ? -1 : 1;
        float edge = direction < 0 ? top : bottom;
        int ledgers = Math.round(Math.abs(head.centerY() - edge) / gap - .24f);
        for (int line = 1; line <= ledgers; line++)
            if (!Float.isFinite(printedLedgerLine(
                    gray, width, height, head, edge + direction * line * gap, gap, true)))
                return false;
        return true;
    }

    private static float upperHollowFirst(byte[] ink, int width, int height,
            Component head, float bottom, float gap) {
        float line = hollowFirstLedger(ink, width, height, head, head.centerY(), gap);
        if (!Float.isFinite(line)) return Float.NaN;
        // The next inward line must be a staff rule, not a second short ledger.
        int x = Math.round(head.centerX()), arm = Math.round(2.4f * gap);
        int top = Math.round(bottom - gap * 4), tolerance = Math.round(gap * .18f);
        if (x < arm || x + arm >= width || top < tolerance || top + tolerance >= height) return Float.NaN;
        for (int y = top - tolerance; y <= top + tolerance; y++)
            if (RasterEvidence.grayInk(ink, width, x - arm, x + arm, y, y, 165) >= (2 * arm + 1) * .91f)
                return line;
        return Float.NaN;
    }

    // A neighbouring ledger can occupy the outer probe. Bound the connected
    // stroke through the whole note, and require a white pocket on either side.
    private static float hollowFirstLedger(byte[] gray, int width, int height,
            Component head, float expectedY, float gap) {
        float line = printedLedgerLine(gray, width, height, head, expectedY, gap, false);
        return Math.abs(line - head.centerY()) <= gap * .16f
                && shortLedgerRule(gray, width, Math.round(line), head, gap)
                && HollowLedgerCenter.straddles(gray, width, height, head.centerX(), line, gap) ? line : Float.NaN;
    }

    /** A ledger crossing a compact head can split its semantic mask above the true center. */
    private static boolean compactFirstLedger(
            byte[] gray, int width, int height, Component head, float bottom, float gap) {
        float line = printedLedgerLine(gray, width, height, head, bottom - 5 * gap, gap, false);
        if (!Float.isFinite(line) || Math.abs(line - head.centerY()) > gap * .25f) return false;
        int y = Math.round(line), x = Math.round(head.centerX());
        int wing = Math.round(.85f * gap), flank = Math.round(.32f * gap);
        if (x < wing || x + wing >= width || y < flank || y + flank >= height
                || !shortLedgerRule(gray, width, y, head, gap)) return false;
        // The same short stroke must cross the body and emerge into clear paper on both sides.
        for (int dx = -wing; dx <= wing; dx++) {
            int at = y * width + x + dx;
            if ((gray[at] & 255) >= 165) return false;
            if (Math.abs(dx) >= gap * .65f
                    && ((gray[at - flank * width] & 255) < 175
                            || (gray[at + flank * width] & 255) < 175)) return false;
        }
        // A stem alone below the rule is insufficient. Require a filled lobe on either side.
        int radius = Math.round(.15f * gap), depth = Math.round(.23f * gap);
        for (int dy = -depth; dy <= depth; dy++)
            for (int dx = -radius; dx <= radius; dx++)
                if ((gray[(y + dy) * width + x + dx] & 255) >= 165) return false;
        return true;
    }

    static int printedPitchStep(
            byte[] gray, byte[] raw, int width, int height, Component head, float bottom, float gap) {
        int step = printedPitchStep(gray, width, height, head, bottom, gap);
        if (step == 11 && gap >= 9 && gap <= 32 && gray != null && raw != null && raw != gray
                && raw.length == gray.length && head.maxX() - head.minX() + 1 <= gap
                && head.maxY() - head.minY() + 1 <= gap
                && Math.abs((bottom - head.centerY()) * 2 / gap - 10.5f) <= .12f
                && compactFirstLedger(gray, width, height, head, bottom, gap)
                && compactFirstLedger(raw, width, height, head, bottom, gap)) return 10;
        // A hollow head can share its mask with the ledger and the start of a slur.
        // At the line/space boundary, locate the short rule through the two open pockets.
        if (step == 11 && gap >= 10 && gap <= 30 && gray != raw && sameRaster(gray, raw)
                && head.maxX() - head.minX() + 1 <= gap * 2.2f && head.maxY() - head.minY() + 1 <= gap * 1.8f
                && head.area() >= gap * gap * .65f && Math.abs((bottom - head.centerY()) / gap - 5) <= .38f) {
            float a = upperHollowFirst(gray, width, height, head, bottom, gap);
            if (Float.isFinite(a) && Math.abs(a - upperHollowFirst(raw, width, height, head, bottom, gap))
                    <= gap * .1f) return 10;
        }
        if (step == -3 && gap >= 10 && gap <= 30 && gray != raw && sameRaster(gray, raw)
                && head.maxX() - head.minX() + 1 > gap * 1.8f && head.maxX() - head.minX() + 1 <= gap * 2.4f
                && head.maxY() - head.minY() + 1 <= gap * 1.45f
                && Math.abs((head.centerY() - bottom) / gap - 1) <= .36f) {
            float a = hollowFirstLedger(gray, width, height, head, bottom + gap, gap);
            if (Float.isFinite(a) && Math.abs(a - hollowFirstLedger(raw, width, height, head, bottom + gap, gap))
                    <= gap * .1f) return -2;
        }
        if (LedgerPitchCorrection.expandedSecondLowerLedger(gray, raw, width, height, head, bottom, gap, step)) return -4;
        if (step == -6 && raw != gray && head.centerY()-bottom < gap*3.06f
                && head.centerY()-bottom > gap*2.72f && head.maxX()-head.minX()+1 >= gap*.85f
                && head.maxX()-head.minX()+1 <= gap*1.55f && head.maxY()-head.minY()+1 <= gap*1.4f
                && stretchedLedgerPair(gray,width,height,head.centerX(),head.centerY(),gap)
                && stretchedLedgerPair(raw,width,height,head.centerX(),head.centerY(),gap)
                && filledBeamEndpointCore(gray,width,height,head,gap)
                && filledBeamEndpointCore(raw,width,height,head,gap)) return -5;
        if (step != -6 || raw == null || gray == null || raw.length != gray.length || gap < 12 || gap > 24)
            return step;
        float toward = 6 + (bottom - head.centerY()) * 2 / gap;
        if (toward < -.22f || toward > .5f
                || !filledBeamEndpointCore(gray, width, height, head, gap)
                || !filledBeamEndpointCore(raw, width, height, head, gap)
                || LedgerPitchCorrection.hasOuterLowerLedgerWing(gray, raw, width, height, head, gap)
                || LedgerPitchCorrection.hasOuterLowerLedgerWing(raw, gray, width, height, head, gap)) return step;
        if (toward >= 0 && toward < .20f) {
            float first = lowerLedgerSpaceInnerRow(gray, width, height, head, bottom + gap, gap);
            float second = lowerLedgerSpaceInnerRow(gray, width, height, head, bottom + 2 * gap, gap);
            if (stretchedLowerLedgerSpace(head, gap, first, second)) {
                float rawFirst = lowerLedgerSpaceInnerRow(raw, width, height, head, bottom + gap, gap);
                float rawSecond = lowerLedgerSpaceInnerRow(raw, width, height, head, bottom + 2 * gap, gap);
                if (stretchedLowerLedgerSpace(head, gap, rawFirst, rawSecond)
                        && Math.abs(rawFirst - first) <= .12f * gap
                        && Math.abs(rawSecond - second) <= .12f * gap) return -5;
            }
        }
        // The inner rule can have no left wing beyond the full head's box.
        // Measure the two complete short stripes relative to the oval center.
        int center = Math.round(head.centerX()), shift = Math.round(gap * .10f);
        for (int x : new int[] {center, center + shift, center - shift}) {
            int[] preparedRows = LedgerPitchCorrection.fadedLowerLedgerRows(gray, width, height, x, bottom, gap, 169);
            int[] originalRows = LedgerPitchCorrection.fadedLowerLedgerRows(raw, width, height, x, bottom, gap, 153);
            if (preparedRows == null || originalRows == null
                    || Math.abs(preparedRows[0] - originalRows[0]) > gap * .12f
                    || Math.abs(preparedRows[1] - originalRows[1]) > gap * .12f
                    || Math.max(preparedRows[1], originalRows[1]) >= head.minY()) continue;
            float offset = (head.centerY() - originalRows[1]) / gap;
            if (offset >= .60f && offset <= .93f) return -5;
        }
        return step;
    }

    // For a stretched ledger space, the two ledger lines above the oval carry the
    // local spacing. Reject a third bar through the oval or an isolated flag.
    static boolean stretchedLedgerPair(byte[] a, int w, int h, float x, float y, float gap) {
        if (a == null || a.length != (long)w*h || gap < 9 || gap > 22 || x < gap || x + 1.3f*gap >= w
                || y < 2.3f*gap || y + .5f*gap >= h) return false;
        int left = Math.round(x-.50f*gap), right = Math.round(x+.81f*gap);
        int first = -1;
        for (int i=0; i<2; i++) {
            int start = Math.round(y - (i==0 ? 2.0f : .82f)*gap);
            int end = Math.round(y - (i==0 ? 1.48f : .48f)*gap);
            int best = -1, min = Integer.MAX_VALUE;
            for (int row=start; row<=end; row++) {
                int sum = 0;
                for (int col=left; col<=right; col++) {
                    int v = a[row*w+col]&255;
                    if (v > 153) { sum=Integer.MAX_VALUE; break; }
                    sum += v;
                }
                if (sum < min) { min=sum; best=row; }
            }
            if (best < 0 || min > (right-left+1)*105) return false;
            if (i==0) first=best;
            else if (best-first < .96f*gap || best-first > 1.26f*gap
                    || y-best < .48f*(best-first) || y-best > .73f*(best-first)) return false;
        }
        int mid = Math.round(y-1.17f*gap), shaft = 0;
        int paper = ((a[mid*w+left]&255) + (a[mid*w+Math.round(x)]&255))/2;
        if (paper < 155) return false;
        for (int col=left; col<=right; col++)
            if ((a[mid*w+col]&255) < paper-48) {
                if (col < x+.27f*gap) return false;
                shaft++;
            }
        if (shaft < 1 || shaft > Math.round(.4f*gap)) return false;
        for (int row=Math.round(y-.18f*gap); row<=y+.45f*gap; row++)
            if ((a[row*w+right]&255)<130 || (a[row*w+Math.round(x-.85f*gap)]&255)<130) return false;
        return true;
    }

    private static float lowerLedgerSpaceInnerRow(
            byte[] gray, int width, int height, Component head, float expected, float gap) {
        float line = printedLedgerLine(gray, width, height, head, expected, gap, true);
        return Float.isFinite(line) && shortLedgerRule(gray, width, Math.round(line), head, gap)
                ? line : Float.NaN;
    }

    private static boolean stretchedLowerLedgerSpace(Component head, float gap, float first, float second) {
        float spacing = (second - first) / gap;
        float offset = (head.centerY() - second) / gap;
        return second < head.minY() && spacing >= .86f && spacing <= 1.14f
                && offset >= .79f && offset <= .95f;
    }

    static int printedPitchStep(
            byte[] gray, int width, int height, Component head, float bottom, float gap) {
        return printedPitchStep(gray, width, height, head, bottom, gap, true);
    }

    // A neighbouring chord head can imitate a short ledger inside the mask.
    // Allow slight overlap only for a through-stroke with paper beyond the body.
    private static boolean distinctInwardLedger(byte[] gray, int width, int height,
            Component head, float inner, int inward, float gap) {
        float overlap = inward < 0 ? head.maxY() - inner : inner - head.minY();
        if (overlap <= 0) return true;
        if (overlap > gap * .15f) return false;
        int y = Math.round(inner), beyond = y - inward * Math.round(gap * .35f);
        int flank = Math.round(gap * .20f);
        int left = head.minX() - flank, right = head.maxX() + flank;
        if (left < 0 || right >= width || beyond < 0 || beyond >= height) return false;
        for (int x = left; x <= right; x++)
            if ((gray[y * width + x] & 255) >= 165) return false;
        int center = Math.round(head.centerX());
        for (int x = center - flank; x <= center + flank; x++)
            if ((gray[beyond * width + x] & 255) < 165) return false;
        return true;
    }

    private static int printedPitchStep(
            byte[] gray,
            int width,
            int height,
            Component head,
            float bottom,
            float gap,
            boolean calibrateFrame) {
        float position = (bottom - head.centerY()) / (gap * .5f);
        int original = Math.round(position);
        int ledger = original & ~1;
        if (gray != null
                && gap >= 10
                && gap <= 24
                && ledger >= 12
                && position - ledger >= .34f
                && position - ledger <= .66f
                && upperSpaceAtLedgerBoundary(gray, width, height, head, bottom, gap, ledger))
            return ledger + 1;
        if (gray != null && gap >= 8 && (original >= 10 || original <= -2)) {
            int inward = original < 0 ? 1 : -1;
            if (original % 2 != 0 && filledBeamEndpointCore(gray, width, height, head, gap)) {
                for (int lineStep : new int[] {original + inward, original - inward}) {
                    if (Math.abs(position - lineStep) > .73f) continue;
                    float line = printedLedgerLine(gray, width, height, head,
                            bottom - lineStep * gap * .5f, gap, false);
                    if (Float.isFinite(line) && Math.abs(line - head.centerY()) <= gap * .14f
                            && shortLedgerRule(gray, width, Math.round(line), head, gap))
                        return lineStep;
                }
            }
            if ((original >= 12 || original <= -4) && original % 2 == 0
                    && (position - original) * inward >= .25f
                    && filledBeamEndpointCore(gray, width, height, head, gap)) {
                float outer = printedLedgerLine(gray, width, height, head,
                        bottom - original * gap * .5f, gap, false);
                float inner = printedLedgerLine(gray, width, height, head,
                        bottom - (original + inward * 2) * gap * .5f, gap, false);
                float second = printedLedgerLine(gray, width, height, head,
                        bottom - (original + inward * 4) * gap * .5f, gap, false);
                if (!Float.isFinite(outer) && Float.isFinite(inner) && Float.isFinite(second)
                        && shortLedgerRule(gray, width, Math.round(inner), head, gap)
                        && distinctInwardLedger(gray, width, height, head, inner, inward, gap)
                        && Math.abs(Math.abs(second - inner) - gap) <= gap * .25f
                        && (head.centerY() - inner) * inward >= gap * .49f
                        && (head.centerY() - inner) * inward <= gap * .73f) return original + inward;
            }
        }
        if (gray != null
                && gap >= 8
                && original % 2 != 0
                && (original <= -3 || original >= 11)
                && head.maxX() - head.minX() + 1 >= gap * .7f
                && head.maxX() - head.minX() + 1 <= gap * 1.8f
                && head.maxY() - head.minY() + 1 <= gap * 1.25f) {
            int lineStep = original + (original < 0 ? 1 : -1);
            if (Math.abs(position - lineStep) <= .72f) {
                float line =
                        printedLedgerLine(
                                gray,
                                width,
                                height,
                                head,
                                bottom - lineStep * gap * .5f,
                                gap,
                                true);
                if (Float.isFinite(line)
                        && HollowLedgerCenter.straddles(
                                gray, width, height, head.centerX(), line, gap)) return lineStep;
            }
        }
        if (gray != null && gap >= 8 && original % 2 == 0 && (original <= -2 || original >= 10)) {
            int inward = original < 0 ? 1 : -1;
            float outer =
                    printedLedgerLine(
                            gray, width, height, head, bottom - original * gap * .5f, gap, false);
            float first =
                    printedLedgerLine(
                            gray,
                            width,
                            height,
                            head,
                            bottom - (original + inward * 2) * gap * .5f,
                            gap,
                            true);
            float second =
                    printedLedgerLine(
                            gray,
                            width,
                            height,
                            head,
                            bottom - (original + inward * 4) * gap * .5f,
                            gap,
                            false);
            int secondStep = original + inward * 4;
            // A tie can continue at the end of the nearest ledger. The actual
            // staff rule one space inward independently fixes its phase.
            if (!Float.isFinite(first)
                    && secondStep >= 0
                    && secondStep <= 8
                    && Float.isFinite(second))
                first =
                        printedLedgerLine(
                                gray,
                                width,
                                height,
                                head,
                                bottom - (original + inward * 2) * gap * .5f,
                                gap,
                                false);
            // Faded ink is not proof of a missing outer ledger.
            if (!Float.isFinite(outer)) {
                int threshold = UpperLedgerEvidence.ledgerInkLimits(gray, width, height, head, gap)[0];
                if (threshold > 180)
                    outer =
                            LedgerLineEvidence.printedLedgerLine(
                                    gray,
                                    width,
                                    height,
                                    head,
                                    bottom - original * gap * .5f,
                                    gap,
                                    false,
                                    threshold);
            }
            // Independent inner rules, including a physical staff rule, may repair a compressed
            // local scale. Re-enter the existing oval proof only once; retain all shape limits.
            if (calibrateFrame
                    && !Float.isFinite(outer)
                    && Float.isFinite(first)
                    && Float.isFinite(second)
                    && secondStep >= 0
                    && secondStep <= 8
                    && (first - second) * inward > 0) {
                float printedGap = Math.abs(first - second);
                if (Math.abs(printedGap - gap) >= gap * .06f
                        && Math.abs(printedGap - gap) <= gap * .12f) {
                    float printedBottom = second + secondStep * printedGap * .5f;
                    int refined =
                            printedPitchStep(
                                    gray, width, height, head, printedBottom, printedGap, false);
                    if (refined == original + inward) return refined;
                }
            }
            if (original >= 12 && original - position >= .25f
                    && !Float.isFinite(first) && !Float.isFinite(outer)
                    && Float.isFinite(second)
                    && filledBeamEndpointCore(gray, width, height, head, gap)) {
                int lineY = Math.round(second - gap);
                int cx = Math.round(head.centerX());
                int span = Math.round(gap * .72f);
                int lift = Math.round(gap * .27f);
                if (cx >= span && cx + span < width && lineY >= lift + 2
                        && lineY + lift + 2 < height) {
                    for (int y = lineY - 2; y <= lineY + 2; y++) {
                        if (y < head.centerY() + gap * .48f || y > head.centerY() + gap * .75f
                                || Math.abs(y - head.maxY()) > gap * .24f) continue;
                        int rail = 0, paperBelow = 0;
                        for (int x = cx - span; x <= cx + span; x++) {
                            if ((gray[y * width + x] & 255) < 155) rail++;
                            if ((gray[(y + lift) * width + x] & 255) > 180) paperBelow++;
                        }
                        if (rail >= 2 * span - 1 && paperBelow >= span * 1.6f)
                            return original - 1;
                    }
                }
            }
            // The short ledger needs exposed wings. The staff rule above it
            // can be measured inside the head's x span, away from nearby stems.
            if (original == -4 && !Float.isFinite(outer) && Float.isFinite(first)
                    && !Float.isFinite(second) && position >= -3.8f && head.minY() > first
                    && head.maxX() - head.minX() + 1 >= gap) {
                int x = Math.round(head.centerX()), inset = Math.round(.3f * gap);
                second = LedgerLineEvidence.ledgerLineInStaffFrame(gray, width, height, head.centerX(),
                        x - inset, x + inset, bottom, gap, false, 180, 0);
            }
            int space = LedgerSpacePhase.resolve(position, head.centerY(), gap, outer, first, second);
            if (space != original) return space;
        }
        if (gray == null
                || Math.abs(position - (float) Math.floor(position) - .5f) > .12f
                || gap < 8) return original;
        int cx = Math.round(head.centerX()), cy = Math.round(head.centerY());
        if ((gray[cy * width + cx] & 255) > 140) return original;
        int radius = Math.round(gap * 1.15f),
                left = cx - radius,
                top = cy - radius,
                size = radius * 2 + 1;
        if (left < 0 || top < 0 || left + size > width || top + size > height) return original;
        int rx = Math.max(2, Math.round(gap * .20f)), ry = Math.max(1, Math.round(gap * .125f));
        List<int[]> kernel = new ArrayList<>();
        for (int dy = -ry; dy <= ry; dy++) {
            int extent = Math.round(rx * (float) Math.sqrt(1 - dy * dy / (float) (ry * ry)));
            for (int dx = -extent; dx <= extent; dx++) kernel.add(new int[] {dx, dy});
        }
        int agreed = Integer.MIN_VALUE;
        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int threshold : new int[] {60, 100, 140}) {
            boolean[] opened = new boolean[size * size];
            for (int y = ry; y < size - ry; y++)
                for (int x = rx; x < size - rx; x++) {
                    boolean solid = true;
                    for (int[] k : kernel)
                        if ((gray[(top + y + k[1]) * width + left + x + k[0]] & 255) >= threshold) {
                            solid = false;
                            break;
                        }
                    if (solid) for (int[] k : kernel) opened[(y + k[1]) * size + x + k[0]] = true;
                }
            int seed = radius * size + radius;
            if (!opened[seed]) return original;
            int[] queue = new int[size * size];
            int count = 1, read = 0;
            queue[0] = seed;
            opened[seed] = false;
            long sumY = 0, sumX = 0;
            int minX = size, maxX = 0, minRow = size, maxRow = 0;
            while (read < count) {
                int at = queue[read++], y = at / size, x = at % size;
                sumY += y;
                sumX += x;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minRow = Math.min(minRow, y);
                maxRow = Math.max(maxRow, y);
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int xx = x + dx, yy = y + dy;
                        if (xx < 0 || xx >= size || yy < 0 || yy >= size) continue;
                        int next = yy * size + xx;
                        if (opened[next]) {
                            opened[next] = false;
                            queue[count++] = next;
                        }
                    }
            }
            float y = top + sumY / (float) count, x = left + sumX / (float) count;
            if (count < gap * gap * .35f
                    || count > gap * gap * 1.7f
                    || maxX - minX < gap * .65f
                    || maxX - minX > gap * 1.8f
                    || maxRow - minRow < gap * .4f
                    || maxRow - minRow > gap * 1.3f
                    || Math.abs(x - head.centerX()) > gap * .2f
                    || Math.abs(y - head.centerY()) > gap * .15f) return original;
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
            int pitch = Math.round((bottom - y) / (gap * .5f));
            if (pitch == original) return original;
            if (agreed != Integer.MIN_VALUE && agreed != pitch) return original;
            agreed = pitch;
        }
        if (maxY - minY > gap * .04f) return original;
        if (original >= 13 && original % 2 == 1 && agreed == original - 1
                && preservesUpperLedgerSpace(gray, width, height, head.centerX(), head.centerY(),
                        maxY, bottom, gap, agreed)) return original;
        return agreed;
    }

    /** Two short rules below a solid head fix the pitch on either side of a rounding boundary. */
    private static boolean upperSpaceAtLedgerBoundary(
            byte[] gray,
            int width,
            int height,
            Component head,
            float bottom,
            float gap,
            int ledger) {
        float hint = bottom - ledger * gap * .5f;
        float first = compactLedgerBand(gray, width, height, head.centerX(), hint, gap, true);
        if (!Float.isFinite(first) || Math.abs(first - hint) > .32f * gap) return false;
        float second = compactLedgerBand(gray, width, height, head.centerX(), hint + gap, gap, true);
        float spacing = second - first;
        float above = first - head.centerY();
        if (!Float.isFinite(second)
                || spacing < .80f * gap
                || spacing > 1.14f * gap
                || above < .37f * spacing
                || above > .67f * spacing) return false;
        return filledBeamEndpointCore(gray, width, height, head, gap)
                && !Float.isFinite(
                        printedLedgerLine(gray, width, height, head, head.centerY(), gap, true))
                && !Float.isFinite(
                        printedLedgerLine(gray, width, height, head, hint - gap, gap, true));
    }

    /** A lower staff-space oval may contain a thin row from its first ledger. */
    static boolean pairedInnerRulesBelowFilledSpace(
            byte[] gray, byte[] raw, int width, int height, Component head,
            float bottom, float gap, int step) {
        if (raw == null || gray == null || raw.length != gray.length
                || gap < 12 || gap > 24 || step < 14 || step > 18 || step % 2 != 0
                || head.maxY() - head.minY() + 1 > gap * 1.36f
                || head.maxX() - head.minX() + 1 > gap * 1.75f) return false;
        float phase = step - (bottom - head.centerY()) * 2 / gap;
        if (phase < .35f || phase > .50f) return false;
        int[] shaft = attachedRawStem(gray, width, height, head, gap, 2, 170);
        int[] source = attachedRawStem(raw, width, height, head, gap, 2, 170);
        return shaft != null && shaft[2] == 1 && UpperLedgerEvidence.sameDownwardLedgerShaft(shaft, source)
                && Math.abs(shaft[0] - head.minX()) <= gap * .25f
                && shaft[1] > bottom - gap * 2.75f
                && innerRulesBelowFilledSpace(gray, width, height, head, bottom, gap, step, shaft[0])
                && innerRulesBelowFilledSpace(raw, width, height, head, bottom, gap, step, source[0]);
    }

    private static boolean innerRulesBelowFilledSpace(
            byte[] gray, int width, int height, Component head,
            float bottom, float gap, int step, int shaft) {
        if (!FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap))
            return false;
        float suspectedLine = bottom - step * gap * .5f;
        if (Float.isFinite(printedLedgerLine(gray, width, height, head, suspectedLine, gap, false))
                || Float.isFinite(printedLedgerLine(gray, width, height, head, head.centerY(), gap, true)))
            return false;
        float first = printedLedgerLine(gray, width, height, head, suspectedLine + gap, gap, false);
        if (!Float.isFinite(first)
                || first < head.maxY() - 1
                || !shortLedgerRule(gray, width, Math.round(first), head, gap)
                || first - head.centerY() < gap * .50f || first - head.centerY() > gap * .70f)
            return false;
        if (step == 14) {
            // At this height the third inward rule is the top staff line. It can confirm
            // the spacing even when the downward shaft covers a flank of the inner ledger.
            float staffRule = printedLedgerLine(gray, width, height, head, bottom - 4 * gap, gap, false);
            if (Float.isFinite(staffRule)
                    && Math.abs(staffRule - first - 2 * gap) <= gap * .20f
                    && !shortLedgerRule(gray, width, Math.round(staffRule), head, gap)
                    && UpperLedgerEvidence.finiteStemsideLedger(gray, width, height, head.centerX(), shaft, first + gap, gap))
                return true;
        }
        float second = printedLedgerLine(gray, width, height, head, suspectedLine + 2 * gap, gap, false);
        return Float.isFinite(second) && Math.abs(second - first - gap) <= gap * .16f
                && UpperLedgerEvidence.finiteStemsideLedger(gray, width, height, head.centerX(), shaft, second, gap)
                && UpperLedgerEvidence.finiteStemsideLedger(gray, width, height, head.centerX(), shaft, second + gap, gap);
    }

    /** Long downstems can join the left end of a short ledger without changing its pitch. */
    static boolean solidDownstemLedgerStepIsOneHigh(
            byte[] gray, byte[] raw, int width, int height, Component head, float bottom, float gap, int step) {
        if (raw == null || raw.length != gray.length || gap < 12 || gap > 24
                || step != 13 && step != 16 && step != 17 && step != 18
                || head.maxY() - head.minY() + 1 > gap * 1.40f
                || head.maxX() - head.minX() + 1 > gap * 1.75f) return false;
        boolean centered = step % 2 != 0;
        float position = (bottom - head.centerY()) * 2 / gap, phase = step - position;
        if (centered ? position < step - 1.05f || position > step - .18f
                : phase < (step == 18 ? .08f : .24f) || phase > .50f) return false;
        int[] shaft = attachedRawStem(gray, width, height, head, gap, 2, 170);
        int[] source = attachedRawStem(raw, width, height, head, gap, 2, 170);
        if (shaft == null || shaft[2] != 1 || !UpperLedgerEvidence.sameDownwardLedgerShaft(shaft, source)
                || Math.abs(shaft[0] - head.minX()) > gap * .25f
                || Math.abs(shaft[1] - (bottom - gap * 2)) > gap * .57f) return false;
        float line = bottom - (step & ~1) * gap * .5f;
        if (centered) {
            if (step == 13 && Math.round(position) == 12
                    && centeredFilledLedgerRule(gray, width, height, head, line, gap)
                    && centeredFilledLedgerRule(raw, width, height, head, line, gap)) return true;
            return centeredRuleWithInwardChain(gray, width, height, head, line, gap, step)
                    && centeredRuleWithInwardChain(raw, width, height, head, line, gap, step);
        }
        if (phase >= .28f
                && threeCompactRulesBelowFilledSpace(gray, width, height, head, line, gap)
                && threeCompactRulesBelowFilledSpace(raw, width, height, head, line, gap)) return true;
        int inward = step == 18 ? 4 : 3;
        return independentlyRuledSpace(gray, width, height, head, line, gap, inward)
                && independentlyRuledSpace(raw, width, height, head, line, gap, inward);
    }

    private static boolean centeredFilledLedgerRule(
            byte[] gray, int width, int height, Component head, float hint, float gap) {
        if (!filledBeamEndpointCore(gray, width, height, head, gap)) return false;
        float row = printedLedgerLine(gray, width, height, head, hint, gap, false);
        if (!Float.isFinite(row) || Math.abs(row - head.centerY()) > gap * .15f
                || !shortLedgerRule(gray, width, Math.round(row), head, gap)) return false;
        float below = compactLedgerBand(gray, width, height, head.centerX(), row + gap, gap, true);
        return Float.isFinite(below) && Math.abs(below - row - gap) <= gap * .16f;
    }

    private static boolean centeredRuleWithInwardChain(
            byte[] gray, int width, int height, Component head, float hint, float gap, int step) {
        if (!FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap))
            return false;
        float row = printedLedgerLine(gray, width, height, head, head.centerY(), gap, false);
        if (!Float.isFinite(row) || Math.abs(row - head.centerY()) > gap * .15f
                || Math.abs(row - hint) > gap * .44f
                || !shortLedgerRule(gray, width, Math.round(row), head, gap)) return false;
        float first = supportedDownstemLedger(gray, width, height, head, row + gap, gap);
        if (!Float.isFinite(first) || !shortLedgerRule(gray, width, Math.round(first), head, gap)
                || Math.abs(first - row - gap) > gap * .23f) return false;
        if (step == 17) return inwardLedgerChain(gray, width, height, head, first, gap, 2);
        // The next inward line is the full top staff rule, not a third ledger.
        float top = printedLedgerLine(gray, width, height, head, hint + 2 * gap, gap, false);
        return Float.isFinite(top) && !shortLedgerRule(gray, width, Math.round(top), head, gap)
                && Math.abs(top - first - gap) <= gap * .30f;
    }

    private static boolean independentlyRuledSpace(
            byte[] gray, int width, int height, Component head, float outer, float gap, int rules) {
        if (!FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || Float.isFinite(printedLedgerLine(gray, width, height, head, outer, gap, false))
                || Float.isFinite(printedLedgerLine(gray, width, height, head, head.centerY(), gap, false))) return false;
        float first = supportedDownstemLedger(gray, width, height, head, outer + gap, gap);
        if (!Float.isFinite(first) || Math.abs(first - outer - gap) > gap * .34f
                || first < head.maxY() - gap * .11f || !shortLedgerRule(gray, width, Math.round(first), head, gap)
                || first - head.centerY() < gap * .50f || first - head.centerY() > gap * .75f) return false;
        return inwardLedgerChain(gray, width, height, head, first, gap, rules - 1);
    }

    private static boolean inwardLedgerChain(
            byte[] gray, int width, int height, Component head, float first, float gap, int count) {
        float previous = first;
        for (int i = 0; i < count; i++) {
            float row = supportedDownstemLedger(gray, width, height, head, previous + gap, gap);
            if (!Float.isFinite(row) || Math.abs(row - previous - gap) > gap * .19f
                    || !shortLedgerRule(gray, width, Math.round(row), head, gap)) return false;
            previous = row;
        }
        return true;
    }

    private static float supportedDownstemLedger(
            byte[] gray, int width, int height, Component head, float hint, float gap) {
        float row = compactLedgerBand(gray, width, height, head.centerX(), hint, gap, true);
        return Float.isFinite(row) ? row : printedLedgerLine(gray, width, height, head, hint, gap, false);
    }

    private static boolean threeCompactRulesBelowFilledSpace(
            byte[] gray, int width, int height, Component head, float outer, float gap) {
        if (!FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || Float.isFinite(printedLedgerLine(gray, width, height, head, outer, gap, false))
                || Float.isFinite(printedLedgerLine(gray, width, height, head, head.centerY(), gap, false))) return false;
        float first = compactLedgerBand(gray, width, height, head.centerX(), outer + gap, gap, true);
        if (!Float.isFinite(first) || Math.abs(first - outer - gap) > gap * .32f
                || first < head.maxY() - gap * .11f
                || first - head.centerY() < gap * .50f || first - head.centerY() > gap * .70f) return false;
        float second = compactLedgerBand(gray, width, height, head.centerX(), first + gap, gap, true);
        float third = compactLedgerBand(gray, width, height, head.centerX(), first + 2 * gap, gap, true);
        return Float.isFinite(second) && Float.isFinite(third)
                && Math.abs(second - first - gap) <= gap * .16f
                && Math.abs(third - second - gap) <= gap * .16f;
    }

    /** Read a filled upper space where its lower ledger meets the preceding sharp. */
    static boolean sharpJoinedUpperLedgerSpace(
            byte[] gray, byte[] source, int width, int height, Component head, float bottom, float gap, int step) {
        if (source == null || source.length != gray.length || gap < 10 || gap > 24
                || step < 16 || step % 2 != 0) return false;
        float offset = step - (bottom - head.centerY()) / (gap * .5f);
        if (offset < .30f || offset > .50f) return false;
        return sharpJoinedUpperLedgerSpaceIn(gray, width, height, head, bottom, gap, step)
                && sharpJoinedUpperLedgerSpaceIn(source, width, height, head, bottom, gap, step);
    }

    private static boolean sharpJoinedUpperLedgerSpaceIn(
            byte[] gray, int width, int height, Component head, float bottom, float gap, int step) {
        float hint = bottom - (step - 2) * gap * .5f;
        float second = compactLedgerBand(gray, width, height, head.centerX(), hint + gap, gap, true);
        if (!Float.isFinite(second)) return false;
        int seam = Math.round(head.centerX() - gap * 1.5f);
        if (!DoubleSharpEvidence.printedSharpBeforeDyad(gray, width, height, seam, head.centerX(), head.centerY(), gap)) return false;
        float first = compactLedgerBand(gray, width, height, head.centerX(), hint, gap, true, true);
        float spacing = second - first, above = first - head.centerY();
        if (!Float.isFinite(first) || Math.abs(first - hint) > gap * .32f
                || spacing < gap * .80f || spacing > gap * 1.21f
                || above < spacing * .37f || above > spacing * .67f) return false;
        // The attached ledger can contribute the bottom rows of the semantic notehead.
        var body = new Component(head.area(), head.minX(), head.maxX(), head.minY(),
                Math.min(head.maxY(), Math.round(first - gap * .14f)), head.centerX(), head.centerY());
        return filledBeamEndpointCore(gray, width, height, body, gap)
                && !Float.isFinite(printedLedgerLine(gray, width, height, head, head.centerY(), gap, true))
                && !Float.isFinite(printedLedgerLine(gray, width, height, head, hint - gap, gap, true));
    }

    /** A close ledger can survive the oval opening and pull its centroid down. */
    static boolean preservesUpperLedgerSpace(byte[] gray, int width, int height, float x, float headY,
            float openedY, float staffBottom, float gap, int lineStep) {
        if (gray == null || gray.length != (long) width * height || width < 1 || height < 1
                || !Float.isFinite(x + headY + openedY + staffBottom + gap)
                || gap < 9 || gap > 30 || lineStep < 12 || lineStep % 2 != 0) return false;
        float lineHint = staffBottom - lineStep * gap * .5f;
        float first = compactLedgerBand(gray, width, height, x, lineHint, gap);
        float second = compactLedgerBand(gray, width, height, x, lineHint + gap, gap);
        if (!Float.isFinite(first) || !Float.isFinite(second)) return false;
        float spacing = second - first;
        return spacing >= gap * .82f && spacing <= gap * 1.15f
                && first - openedY >= spacing * .34f
                && first - headY <= spacing * .70f;
    }

    private static float compactLedgerBand(
            byte[] gray, int width, int height, float headX, float centerY, float gap) {
        return compactLedgerBand(gray, width, height, headX, centerY, gap, false);
    }

    private static float compactLedgerBand(
            byte[] gray,
            int width,
            int height,
            float headX,
            float centerY,
            float gap,
            boolean verifySeparatedEnds) {
        return compactLedgerBand(gray, width, height, headX, centerY, gap, verifySeparatedEnds, false);
    }

    private static float compactLedgerBand(
            byte[] gray, int width, int height, float headX, float centerY, float gap,
            boolean verifySeparatedEnds, boolean joinedSharpOnLeft) {
        int x = Math.round(headX), y = Math.round(centerY);
        int span = Math.round(gap * .81f), reach = Math.round(gap * .43f);
        int flank = Math.round(gap * 1.13f), margin = Math.round(gap * .40f);
        if (x - flank - 1 < 0 || x + flank + 1 >= width
                || y - reach - margin < 0 || y + reach + margin >= height) return Float.NaN;
        int top = -1, bottom = -1;
        for (int row = y - reach; row <= y + reach; row++) {
            int dark = 0;
            for (int col = x - span; col <= x + span; col++) {
                if ((gray[row * width + col] & 255) < 155) dark++;
            }
            if (dark < (2 * span + 1) * .91f) continue;
            if (bottom >= 0 && row != bottom + 1) return Float.NaN;
            if (top < 0) top = row;
            bottom = row;
        }
        if (top < 0 || bottom - top + 1 > gap * .40f || top == y - reach || bottom == y + reach)
            return Float.NaN;
        int row = (top + bottom) / 2;
        for (int side : new int[] {-1, 1}) {
            if (side < 0 && joinedSharpOnLeft) continue;
            int outside = x + side * flank;
            int paper = 0;
            for (int yy = row - 1; yy <= row + 1; yy++) {
                for (int col = outside - 1; col <= outside + 1; col++) {
                    if ((gray[yy * width + col] & 255) > 180) paper++;
                }
            }
            if (paper < 7
                    && (!verifySeparatedEnds
                            || !paperBeforeNeighboringInk(
                                    gray,
                                    width,
                                    x + side * (span - 1),
                                    outside,
                                    top,
                                    bottom,
                                    side,
                                    Math.max(2, Math.round(gap * .14f))))) return Float.NaN;
        }
        int paperBelow = 0;
        for (int col = x - span; col <= x + span; col++) {
            if ((gray[(row + margin) * width + col] & 255) > 180) paperBelow++;
        }
        return paperBelow >= (2 * span + 1) * .74f ? (top + bottom) * .5f : Float.NaN;
    }

    /** The short rule must end before separate ink in its outer aperture. */
    private static boolean paperBeforeNeighboringInk(
            byte[] gray,
            int width,
            int start,
            int end,
            int top,
            int bottom,
            int side,
            int required) {
        int clear = 0;
        for (int x = start; (end - x) * side >= 0; x += side) {
            boolean paper = true;
            for (int y = top; y <= bottom; y++) {
                if ((gray[y * width + x] & 255) <= 180) {
                    paper = false;
                    break;
                }
            }
            clear = paper ? clear + 1 : 0;
            if (clear == required) return true;
        }
        return false;
    }

    /** A shallow mask can retain only the top half of a filled space head touching an upper rule. */
    static boolean clippedUpperStaffSpace(
            byte[] gray, byte[] raw, int width, int height, Component head, float bottom, float gap) {
        float upperRule = bottom - 4 * gap;
        float widthInGaps = (head.maxX() - head.minX() + 1) / gap;
        float offset = (head.centerY() - upperRule) / gap;
        if (!sameRaster(gray, raw) || gap < 8 || widthInGaps < .85f || widthInGaps > 1.55f
                || head.maxY() - head.minY() + 1 > .58f * gap || offset < .13f || offset > .26f
                || Math.abs(head.minY() - upperRule) > .2f * gap || head.maxY() > upperRule + .46f * gap)
            return false;
        return upperSpaceFilledBody(gray, width, height, head.centerX(), bottom, gap)
                && upperSpaceFilledBody(raw, width, height, head.centerX(), bottom, gap);
    }

    private static boolean upperSpaceFilledBody(
            byte[] ink, int width, int height, float x, float bottom, float gap) {
        float roughUpper = bottom - 4 * gap;
        if (!FilledSparseBeamHead.completeInterior(ink, width, height, x, roughUpper + .5f * gap, gap))
            return false;
        // Establish the true adjacent spaces from the complete printed frame, not the clipped mask.
        var rules = PrintedDirectionStaff.printedRules(ink, width, height, x, bottom, gap);
        if (!samePrintedPhase(rules, bottom, gap)) return false;
        float upper = rules[0] - 4 * rules[1];
        return !FilledSparseBeamHead.completeInterior(ink, width, height, x, upper, rules[1])
                && FilledSparseBeamHead.completeInterior(ink, width, height, x, upper + .5f * rules[1], rules[1]);
    }

    static boolean samePrintedPhase(float[] phase, float bottom, float gap) {
        return phase != null && Math.abs(phase[0] - bottom) <= gap * .2f
                && Math.abs(phase[1] - gap) <= gap * .08f;
    }

    static float[] closingSecondLedgerSpaceRows(
            byte[] gray, int width, int height, Component head, float[] phase) {
        float bottom = phase[0], gap = phase[1], near = bottom - 6 * gap;
        if (!FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || Float.isFinite(ledgerLineWithSingleWing(gray, width, height, head, head.centerY(), gap))
                || Float.isFinite(ledgerLineWithSingleWing(gray, width, height, head, near - gap, gap)))
            return null;
        float outer = ledgerLineWithSingleWing(gray, width, height, head, near, gap);
        float inner = ledgerLineWithSingleWing(gray, width, height, head, near + gap, gap);
        float offset = outer - head.centerY(), separation = inner - outer;
        return offset >= gap * .34f && offset <= gap * .65f
                        && separation >= gap * .87f && separation <= gap * 1.13f
                ? new float[] {outer, inner} : null;
    }

    static boolean displacedRuledHalf(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            Component head, float rule, float gap, float closingX) {
        if (closingX - head.centerX() > gap * 2.5f || Math.abs(rule - head.centerY()) > gap * .18f
                || !HollowLedgerCenter.straddlesShadedStaffRule(gray, width, height, head.centerX(), rule, gap)
                || !HollowLedgerCenter.straddlesShadedStaffRule(source, width, height, head.centerX(), rule, gap))
            return false;
        int[] prepared = attachedRawStem(gray, width, height, head, gap);
        int[] original = attachedRawStem(source, width, height, head, gap);
        return FadedBeamEvidence.sameUpstem(prepared, original, gap)
                && !CurvedFlagEvidence.hasCurvedFlag(labels, gray, width, height, head, gap, prepared[0], prepared[1], true)
                && !CurvedFlagEvidence.hasCurvedFlag(labels, source, width, height, head, gap, original[0], original[1], true);
    }

    /** A staff can be tracked one rule off where the closing beam overlaps its lower rules. */
    static int pitchAtClosingStaffRule(
            byte[] gray, byte[] source, int width, int height, Component head, float closingX,
            float bottom, float gap, int step) {
        float distance = closingX - head.centerX();
        if (distance < gap * 1.35f || distance > gap * 3.8f
                || !sameRaster(gray, source) || gray == source) return step;
        float[] prepared = ClosedStaffBarPhase.resolve(gray, width, height, head.centerX(),
                head.centerY(), head.minX(), head.maxX(), bottom, gap);
        if (prepared == null || Math.abs(prepared[0] - bottom) < gap * .55f) return step;
        float[] original = ClosedStaffBarPhase.resolve(source, width, height, head.centerX(),
                head.centerY(), head.minX(), head.maxX(), bottom, gap);
        if (original == null || Math.abs(original[0] - prepared[0]) > gap * .14f
                || Math.abs(original[1] - prepared[1]) > gap * .065f) return step;
        int written = Math.round((prepared[0] - head.centerY()) * 2 / prepared[1]);
        int sourceStep = Math.round((original[0] - head.centerY()) * 2 / original[1]);
        if (written < 0 || written > 8 || written != sourceStep || Math.abs(written - step) != 2) return step;
        return written;
    }

    /** A complete five-rule frame can distinguish the low spaces from nearby filled line heads. */
    static float[] pairedClosingLowerSpacePhase(
            byte[] gray, byte[] source, int width, int height, Component head,
            float closingX, float gap, int lineStep) {
        float distance = closingX - head.centerX();
        if (gray == source || !sameRaster(gray, source) || gap < 10 || gap > 26
                || distance < gap * 2 || distance > gap * 13) return null;
        int writtenStep = lineStep + 1;
        float hint = head.centerY() + gap * writtenStep * .5f;
        var prepared = PrintedDirectionStaff.printedRules(gray, width, height, head.centerX(), hint, gap);
        var original = PrintedDirectionStaff.printedRules(source, width, height, head.centerX(), hint, gap);
        if (prepared == null || !samePrintedPhase(original, prepared[0], prepared[1])
                || Math.abs((prepared[0] - head.centerY()) * 2 / prepared[1] - writtenStep) > .24f
                || Math.abs((original[0] - head.centerY()) * 2 / original[1] - writtenStep) > .24f
                || !FilledHeadContours.printedFilledOval(gray, width, head, prepared[1])
                || !FilledHeadContours.printedFilledOval(source, width, head, original[1])) return null;
        int[] preparedStem = attachedRawStem(gray, width, height, head, prepared[1]);
        int[] originalStem = attachedRawStem(source, width, height, head, original[1]);
        return FadedBeamEvidence.sameUpstem(preparedStem, originalStem, gap) ? prepared : null;
    }

    static boolean pairedCompleteFlatAtSpace(
            byte[] gray, byte[] source, int width, int height, Component head, float gap) {
        int left = Math.max(0, Math.round(head.centerX() - gap * 1.52f));
        int right = head.minX() - 1;
        int top = Math.max(0, Math.round(head.centerY() - gap * 2.1f));
        int bottom = Math.min(height - 1, Math.round(head.centerY() + gap * .65f));
        return right - left >= gap * .65f
                && WrittenAccidentalSelection.splitFlatAtPitch(gray, width, height, left, top, right, bottom, head, gap)
                && WrittenAccidentalSelection.splitFlatAtPitch(source, width, height, left, top, right, bottom, head, gap);
    }

    /** Resolve a line head when beams have displaced the local half-rule phase. */
    static int pitchOnPrintedStaffLine(
            byte[] gray, byte[] source, int width, int height, Component head, float bottom, float gap, int step) {
        if (!sameRaster(gray, source) || gray == source || gap < 8 || gap > 32) return step;
        float writtenLine = printedLedgerLine(gray, width, height, head, head.centerY(), gap, false);
        if (!Float.isFinite(writtenLine) || Math.abs(writtenLine - head.centerY()) > gap * .14f) return step;
        float[] prepared = PrintedDirectionStaff.printedRules(gray, width, height, head.centerX(), bottom, gap);
        if (prepared == null) return step;
        int written = Math.round((prepared[0] - writtenLine) * 2 / prepared[1]);
        if (written < 0 || written > 8 || (written & 1) != 0 || Math.abs(written - step) != 1
                || Math.abs(prepared[0] - written * prepared[1] * .5f - writtenLine) > gap * .11f)
            return step;
        float actualLine = printedLedgerLine(source, width, height, head, head.centerY(), gap, false);
        if (!Float.isFinite(actualLine) || Math.abs(actualLine - writtenLine) > gap * .11f) return step;
        float[] original = PrintedDirectionStaff.printedRules(source, width, height, head.centerX(), bottom, gap);
        if (original == null || Math.abs(original[1] - prepared[1]) > gap * .07f
                || Math.abs(original[0] - written * original[1] * .5f - actualLine) > gap * .11f)
            return step;
        return written;
    }

    static float[] nearbyPrintedPhase(
            byte[] gray, int width, int height, float edge, float bottom, float gap, int direction) {
        for (int offset = 2; offset <= 5; offset++) {
            float[] phase = PrintedDirectionStaff.printedRules(
                    gray, width, height, edge + direction * offset * gap, bottom, gap);
            if (samePrintedPhase(phase, bottom, gap)) return phase;
        }
        return null;
    }

    // A beam touching an outer rule can pull a curved track one full space
    // away. Shift only when the old edge is blank and five rows agree.
    static int missingOuterRule(byte[] gray, int width, int height, float x, float bottom, float gap) {
        if (gray == null || gap < 9 || gap > 32 || !Float.isFinite(gap + x + bottom)
                || bottom < 5.25f * gap || bottom + 1.25f * gap >= height) return 0;
        int center = Math.round(x), reach = Math.round(2.5f * gap), band = Math.round(.16f * gap);
        if (center < reach || center + reach >= width) return 0;
        int length = reach * 2 + 1;
        int first = ruleColumns(gray, width, center, Math.round(bottom - 4 * gap), reach, band);
        int last = ruleColumns(gray, width, center, Math.round(bottom), reach, band);
        int shift = first < .18f * length ? 1 : last < .18f * length ? -1 : 0;
        if (shift == 0 || Math.max(first, last) < .86f * length) return 0;
        for (int line = -4 + shift; line <= shift; line++) {
            if (line == -4 || line == 0) continue;
            int y = Math.round(bottom + line * gap);
            if (ruleColumns(gray, width, center, y, reach, band) < .86f * length) return 0;
        }
        return shift;
    }

    private static int ruleColumns(byte[] gray, int width, int center, int row, int reach, int band) {
        int support = 0;
        for (int col = center - reach; col <= center + reach; col++)
            for (int y = row - band; y <= row + band; y++)
                if ((gray[y * width + col] & 255) < 160) {
                    support++;
                    break;
                }
        return support;
    }

    static float[] verifiedContinuationPhase(Staff staff,float x,int width) {
        var continuation=staff.provedContinuation;
        if(continuation!=null && x>continuation.continuationStart
                && x<=continuation.continuationEnd) {
            float[] proved=continuation.track.at(x);
            float[] alternate=staff.pitchTrack!=null ? staff.pitchTrack.at(x)
                    : new float[]{staff.pitchBottom+staff.pitchSlope*(x-width*.5f),staff.pitchGap};
            // A separated five-line group cannot own a head on the proved continuation.
            // Keep an agreeing sub-line phase for precision in faded local ink.
            if(Math.abs(proved[0]-alternate[0])>proved[1]*1.5f) return proved;
        }
        return null;
    }

    static boolean nonNoteAtRule(List<MeasureRegion> measures, int index, MeasureRegion measure,
            Staff staff, Component head, byte[] gray, byte[] annotationGray, int width, int height) {
        // Repeated geometry represents an expanded multi-measure rest. Its printed count
        // can look like a hollow notehead, but every logical bar in that span is silent.
        if ((index > 0 && measure.equals(measures.get(index - 1)))
                || (index + 1 < measures.size() && measure.equals(measures.get(index + 1)))) return true;
        if (staff.count == 1 && head.maxX() < measure.left() * width && head.centerX() < width * .27f) {
            Staff local = EnsembleKeySignatures.headerPrintedFrame(staff, head.centerX());
            if (OpeningTrebleInk.ownsPrecedingFragment(gray, annotationGray, width, height,
                    head.centerX(), head.centerY(), head.area(), local.bottom, local.gap, measure.left() * width))
                return true;
        }
        return staff.count == 1 && RepeatBarlineNoteAliases.lowerRepeatWingAtEdge(
                gray, annotationGray, width, height, measure, staff.gap,
                head.centerX(), head.centerY());
    }

    static int noteMeasure(Component head, Staff staff, List<MeasureRegion> measures, byte[] gray,
            int width, int height, RecoveredStaffHead recovered, boolean longLedger) {
        if (recovered != null) return measures.indexOf(recovered.measure());
        float x = head.centerX() / width, y = head.centerY() / height;
        int index = ScoreGeometry.containingMeasureForStaff(measures, x, y, staff, height);
        if (index < 0 && LedgerHeadRecovery.reducedLedgerHead(gray, width, height, head, staff.pitchGap)
                && CurvedFlagEvidence.openingGraceFlag(gray, width, height, head, staff.pitchGap)) {
            index = CurvedFlagEvidence.openingGraceMeasure(measures, head.centerX(), staff, width, height);
        }
        if (index < 0 && longLedger) {
            for (int i = 0; i < measures.size(); i++) {
                var region = measures.get(i);
                if (x >= region.left() && x <= region.right()) {
                    index = i;
                    break;
                }
            }
        }
        var closing = staff.recoveredClosingFrame;
        if (index < 0 || closing == null || head.centerX() <= closing.recoveredClosing.formerRight())
            return index;
        var measure = measures.get(index);
        return recoveredTerminalMeasure(closing, measure, width) ? -1 : index;
    }

    private static boolean recoveredTerminalMeasure(SelectedMeasureOrigins.PhysicalMember frame,
            MeasureRegion region, int width) {
        if (!frame.resolvedRegions.containsKey(region)
                || region.right() * width <= frame.recoveredClosing.formerRight()) return false;
        for (var peer : frame.resolvedRegions.keySet()) {
            if (peer != region && peer.right() >= region.right()) return false;
        }
        return true;
    }

    private static float[] refitBeforeRecoveredClosing(SelectedMeasureOrigins.PhysicalMember frame,
            Component head, byte[] prepared, byte[] raw, int width, int height) {
        var proof = frame.recoveredClosing.pitch();
        int start = proof.spans().get(0).left();
        float lead = start - head.centerX();
        if (lead <= 0 || lead > frame.gap * 3 || head.area() < frame.gap * frame.gap * .23f) return null;
        var first = proof.at(start);
        float window = frame.gap * 3;
        var next = proof.at(start + window);
        if (next == null) return null;
        float slope = (next[0] - first[0]) / window;
        float expected = first[0] - lead * slope;
        var fit = StaffLocalRules.confirmedCurvedPhase(prepared, raw, width, height,
                head.centerX(), head.centerY(), head.minX(), head.maxX(), expected, frame.gap, slope);
        if (fit == null || !Float.isFinite(fit.slope()) || Math.abs(fit.bottom() - expected) > frame.gap * .70f)
            return null;
        return new float[]{fit.bottom(),fit.gap()};
    }

    static boolean unsupportedTerminalHead(Staff staff, List<MeasureRegion> measures, int measureIndex,
            MeasureRegion measure, int width, int height, float normalizedY, boolean continued, byte[] gray,
            Component head, float[] localPitch, float localGap) {
        return staff.count == 1 && measureIndex + 1 == measures.size()
                    && (measureIndex == 0 || measures.get(measureIndex - 1).bottom() < measure.top())
                    && (measure.right() - measure.left()) * width <= localGap * 22f
                    && (normalizedY < measure.top() || normalizedY > measure.bottom())
                    && !continued
                    && !hasCompactTerminalLedger(gray, width, height, head, localPitch[0], localGap);
    }

    // After a row moves, a mark inside its old box can be closest to a
    // different row. Distance alone cannot establish the new ledger lines.
    static boolean unsupportedClosingTransfer(List<Staff> frames, Staff owner, Component head,
            float[] pitch, byte[] labels, byte[] prepared, byte[] raw, int width, int height) {
        if (owner.count != 1 || raw == null || prepared == null || raw == prepared) return false;
        float step = 2 * (pitch[0] - head.centerY()) / pitch[1];
        if (step > -1.5f && step < 9.5f) return false;
        for (var neighbor : frames) {
            var frame = neighbor.recoveredClosingFrame;
            if (neighbor == owner || frame == null || head.centerY() < neighbor.top || head.centerY() > neighbor.bottom
                    || frame.right - frame.recoveredClosing.formerRight() <= neighbor.gap * 8) continue;
            var local = frame.recoveredClosing.pitch().at(head.centerX());
            if (local == null || head.centerY() >= local[0] - 5 * local[1] && head.centerY() <= local[0] + local[1])
                continue;
            int direction = step < 0 ? 1 : -1;
            float edge = direction > 0 ? pitch[0] : pitch[0] - 4 * pitch[1];
            return !UpperLedgerChains.completeContrastInterstaffLedgerSeries(labels, raw, width, height, head, edge, pitch[1], direction)
                    || !UpperLedgerChains.completeContrastInterstaffLedgerSeries(labels, prepared, width, height, head, edge, pitch[1], direction);
        }
        return false;
    }

    // A short ledger beside an outside space can refine a displaced row
    // where the ruled lines and the note diverge slightly under perspective.
    private static float[] closingLedgerSpace(byte[] raw, byte[] prepared, int width, int height,
            Component head, float[] phase, StaffPitchTrack track) {
        return closingLedgerSpace(raw, prepared, width, height, head, phase, track, false);
    }

    private static float[] closingLedgerSpace(byte[] raw, byte[] prepared, int width, int height,
            Component head, float[] phase, StaffPitchTrack track, boolean opening) {
        float gap = phase[1], step = 2 * (phase[0] - head.centerY()) / gap;
        int direction = step < 0 ? 1 : -1;
        if (Math.abs(step - (direction == 1 ? -3 : 11)) > (opening && direction == 1 ? .85f : .60f) || track == null
                || raw == null || prepared == null || raw == prepared) return null;
        float edge = direction == 1 ? phase[0] : phase[0] - gap * 4;
        int x = Math.round(head.centerX()), reach = Math.round(gap * 1.75f);
        if (x < reach || x + reach >= width) return null;
        float tangent = (track.at(x + gap)[0] - track.at(x - gap)[0]) / (2 * gap);
        if (Math.abs(tangent) > .5f) return null;
        int flank = Math.max(3, Math.round(gap * .22f));
        float expected = edge + direction * gap;
        for (int y = (int)Math.ceil(expected - gap * .30f); y <= expected + gap * .30f; y++) {
            if (Math.abs((head.centerY() - y) * direction - gap * .5f) > gap * .15f
                    || y < reach + flank + 2 || y + reach + flank + 2 >= height) continue;
            for (int turn = -2; turn <= 2; turn++) {
                float slope = tangent + turn * .06f;
                if (finiteSlopedLedger(raw, width, x, y, gap, reach, flank, slope, direction, true)
                        && finiteSlopedLedger(prepared, width, x, y, gap, reach, flank, slope, direction, true))
                    return new float[] { phase[0] + y - expected, gap };
            }
        }
        return null;
    }

    // A failed sample can divide the same registered bar in two. Only use
    // the bridge for a column with an independently visible ledger space.
    static boolean shortRegisteredBreak(SelectedMeasureOrigins.RegisteredPitch pitch,
            MeasureRegion bar, int width, float x) {
        if (pitch == null || pitch.spans().size() < 2) return false;
        var spans = pitch.spans();
        for (int i = 1; i < spans.size(); i++) {
            var left = spans.get(i - 1);
            var right = spans.get(i);
            int a = left.right(), b = right.left();
            if (x < left.left() || x > right.right() || a < bar.left() * width || b > bar.right() * width
                    || a >= b) continue;
            float[] p = pitch.at(a), q = pitch.at(b);
            float gap = Math.min(p[1], q[1]);
            if (gap >= 9 && gap <= 26 && b - a <= 5.5f * gap
                    && Math.abs(p[1] - q[1]) <= .1f * gap && Math.abs(p[0] - q[0]) <= .42f * (b - a)) return true;
        }
        return false;
    }

    private static RecoveredStaffHead registeredLedgerColumn(Staff staff, Component head, List<Component> heads,
            byte[] prepared, byte[] raw, int w, int h) {
        if (staff == null || staff.count != 1 || staff.registeredPitch == null || staff.producedRegions == null
                || staff.pitchTrack == null || staff.registeredPitch.spans().size() < 2) return null;
        var pitch = staff.registeredPitch;
        float x = head.centerX();
        var phase = pitch.track().at(x);
        float gap = phase[1], step = 2 * (phase[0] - head.centerY()) / gap;
        boolean upper = Math.abs(step - 1) <= .4f;
        if ((!upper && Math.abs(step + 3) > .6f) || head.area() < .45f * gap * gap
                || Math.abs(staff.pitchTrack.at(x)[0] - phase[0]) < 2 * gap) return null;
        MeasureRegion owner = null;
        for (var bar : staff.producedRegions.keySet()) {
            if (x < bar.left() * w || x > bar.right() * w || head.centerY() < bar.top() * h
                    || head.centerY() > bar.bottom() * h || !shortRegisteredBreak(pitch, bar, w, x)) continue;
            if (owner != null) return null;
            owner = bar;
        }
        if (owner == null) return null;
        Component peer = null;
        for (var other : heads) {
            if (other == head || Math.abs(other.centerX() - x) > .3f * gap
                    || other.area() < .45f * gap * gap
                    || Math.abs((other.centerY() - head.centerY()) / gap - (upper ? 2 : -2)) > .25f) continue;
            if (peer != null) return null;
            peer = other;
        }
        if (peer == null) return null;
        var high = upper ? head : peer;
        var low = upper ? peer : head;
        var top = pitch.track().at(high.centerX());
        if (Math.abs(2 * (top[0] - high.centerY()) / top[1] - 1) > .4f) return null;
        var lower = closingLedgerSpace(raw, prepared, w, h, low, pitch.track().at(low.centerX()), pitch.track());
        return lower == null ? null : new RecoveredStaffHead(staff, owner, upper ? top : lower);
    }

    /** A bowed edge may lose the centre-line extrapolation entirely. Require the
     * same short ledgers and aperture in both images at the locally followed gap. */
    static RecoveredStaffHead curvedOpenLedger(Staff staff, Component head, List<Component> heads,
            List<MeasureRegion> measures, byte[] prepared, byte[] raw, int w, int h) {
        if (staff == null || staff.index != 0 || staff.count > 2 || staff.printedPhase
                || staff.pitchTrack == null || staff.pitchTrack.verifiedAt(head.centerX())
                || staff.clipped != null || staff.bowedPair != null || staff.verifiedSuffix != null
                || staff.ledgerStepOffset != 0 || head.centerX() <= w * .5f + 5 * staff.pitchGap
                || head.maxX() - head.minX() + 1 < 1.12f * staff.pitchGap
                || head.centerY() > staff.bottom || raw == prepared || !sameRaster(raw, prepared)) return null;
        if (staff.registeredPitch != null && staff.registeredPitch.at(head.centerX()) != null) {
            // A lower ledger space can lie outside the registered interior pitch range.
            // Verify it with its upper partner before the ordinary ledger filter runs.
            float[] track = staff.pitchTrack.at(head.centerX());
            if (staff.count != 1 || staff.regionalPitchFrame == null || track[0] - head.centerY() <= 5.8f * track[1])
                return null;
            int index = ScoreGeometry.containingMeasureForStaff(measures, head.centerX() / w, head.centerY() / h, staff, h);
            if (index < 0) return null;
            var measure = measures.get(index);
            var phase = RegionalPitchFrames.lowerHeadOnPrintedLedger(staff, head, heads, prepared, raw, w, h, measure, track);
            return phase == null ? null : new RecoveredStaffHead(staff, measure, phase);
        }
        if (staff.curl == null) staff.curl = new StaffLocalRules.Curl(prepared, raw, w, h,
                staff.pitchBottom, staff.pitchGap, staff.pitchSlope);
        float[] nominal = staff.pitchTrack.at(head.centerX());
        var local = staff.curl.shifted(head.centerX(), nominal[0], nominal[1]);
        if (local == null || local[0] <= nominal[0]) return null;
        var measured = new Staff(local[0] - 4 * local[1], local[0], local[1]);
        int step = LedgerShaftOwnership.distantOpenHead(prepared, raw, w, h, head, measured);
        if (step == 0 && staff.count == 1 && LedgerShaftOwnership.firstSpaceWhole(prepared, raw, w, h, head, measured))
            step = 11;
        if (step == 0 || Math.abs(2 * (local[0] - head.centerY()) / local[1] - step) > 1.1f) return null;
        int bar = ScoreGeometry.containingMeasureForStaff(measures, head.centerX() / w, head.centerY() / h, staff, h);
        return bar < 0 ? null : new RecoveredStaffHead(staff, measures.get(bar), local);
    }

    // On a steep staff the bottom rule itself can cross the nominal ledger clearance.
    // Keep the column together only on a verified track with a shaft and the printed ledger(s).
    private static RecoveredStaffHead tiltedLedgerColumn(List<Staff> candidates, Staff ordinary, Component head,
            List<Component> heads, byte[] prepared, byte[] raw, int w, int h) {
        if (ordinary == null || ordinary.count != 1) return null;
        RecoveredStaffHead found = null;
        for (var staff : candidates) {
            if (staff.count != 1 || staff.pitchTrack == null || staff.producedRegions == null
                    || staff.bottom > ordinary.bottom || head.centerY() < staff.bottom + staff.gap * 3
                    || head.centerY() > staff.bottom + staff.gap * 8 || !staff.pitchTrack.verifiedAt(head.centerX())) continue;
            if (staff != ordinary && ordinary.pitchTrack != null && ordinary.pitchTrack.verifiedAt(head.centerX())) {
                var own = ordinary.pitchTrack.at(head.centerX());
                float local = (own[0] - head.centerY()) / own[1];
                if (local >= -.5f && local <= 4.5f) continue;
            }
            var phase = staff.pitchTrack.at(head.centerX());
            float gap = phase[1], step = 2 * (phase[0] - head.centerY()) / gap;
            int written = Math.round(step);
            if ((written != 0 && written != -2 && written != -5) || Math.abs(step - written) > .44f
                    || phase[0] < staff.bottom + 3 * gap || head.area() < .55f * gap * gap) continue;
            for (var peer : heads) {
                if (peer == head || Math.abs(peer.centerX() - head.centerX()) > gap * .55f
                        || peer.area() < gap * gap * .55f || !staff.pitchTrack.verifiedAt(peer.centerX())) continue;
                var upper = written == 0 ? head : peer;
                var lower = written == 0 ? peer : head;
                var floor = staff.pitchTrack.at(upper.centerX());
                var low = staff.pitchTrack.at(lower.centerX());
                float position = 2 * (low[0] - lower.centerY()) / low[1];
                int stepLow = Math.round(position);
                if ((stepLow != -2 && stepLow != -5) || Math.abs(position - stepLow) > .44f
                        || Math.abs(floor[0] - upper.centerY()) > gap * .18f
                        || !tiltedColumnInk(raw, prepared, w, h, upper, lower, gap)
                        || !(provedMeasuredLedgerStep(raw, prepared, w, h, lower, low[0], low[1], stepLow)
                            || slopedLedgerPair(raw, prepared, w, h, lower, low, stepLow, staff.pitchTrack))) continue;
                for (var bar : staff.producedRegions.keySet()) {
                    if (Math.min(head.centerX(), peer.centerX()) < bar.left() * w
                            || Math.max(head.centerX(), peer.centerX()) > bar.right() * w
                            || upper.centerY() < bar.top() * h || upper.centerY() > bar.bottom() * h) continue;
                    if (found != null) return null;
                    found = new RecoveredStaffHead(staff, bar, phase);
                }
            }
        }
        return found;
    }

    static boolean tiltedColumnInk(byte[] raw, byte[] prepared, int w, int h, Component upper, Component lower, float gap) {
        float slope = (upper.centerX() - lower.centerX()) / (lower.centerY() - upper.centerY());
        return slope >= .06f && slopedUpstem(raw, prepared, w, h, upper.centerX(), upper.centerY(),
                lower.centerX(), lower.centerY(), gap, slope);
    }

    // A bowed solo row can cross the nominal boundary above a grand staff.
    // Keep a shared downstem together only when its top member lies inside
    // the preceding bar and both flanks trace five uninterrupted staff lines.
    private static RecoveredStaffHead displacedLedgerDyad(List<Staff> staffs, Staff ordinary,
            Component head, List<Component> heads, byte[] gray, byte[] raw, int w, int h) {
        if (ordinary == null || ordinary.count != 2 || ordinary.index != 0
                || head.centerY() > ordinary.top - ordinary.gap || head.centerY() < ordinary.top - 3 * ordinary.gap
                || ordinary.pitchTrack != null && ordinary.pitchTrack.verifiedAt(head.centerX())
                || gray == raw || !sameRaster(gray, raw)) return null;
        Staff prior = null;
        for (var s : staffs) if (s.bottom < head.centerY() && (prior == null || prior.bottom < s.bottom)) prior = s;
        if (prior == null || prior.count != 1 || prior.producedRegions == null
                || head.centerY() < prior.bottom + 3 * prior.gap || head.centerY() > prior.bottom + 7 * prior.gap
                || prior.pitchTrack != null && prior.pitchTrack.verifiedAt(head.centerX())) return null;
        float gap = prior.gap;
        Component peer = null;
        for (var p : heads) {
            if (Math.abs(p.centerX() - head.centerX()) > .35f * gap
                    || Math.abs(head.centerY() - p.centerY() - 2 * gap) > .36f * gap) continue;
            if (peer != null) return null;
            peer = p;
        }
        if (peer == null) return null;
        MeasureRegion bar = null;
        for (var b : prior.producedRegions.keySet()) {
            if (Math.min(peer.centerX(), head.centerX()) < b.left() * w || Math.max(peer.centerX(), head.centerX()) > b.right() * w
                    || peer.centerY() < b.top() * h || peer.centerY() > b.bottom() * h || head.centerY() > b.bottom() * h + gap) continue;
            if (bar != null) return null;
            bar = b;
        }
        if (bar == null) return null;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        float[] a = descendingLedgerFrame(gray, w, h, x, y, gap);
        if (a == null) return null;
        float[] b = descendingLedgerFrame(raw, w, h, x, y, gap);
        if (b == null || Math.abs(a[0] - b[0]) > .15f * gap || Math.abs(a[1] - b[1]) > .1f * gap
                || Math.abs(a[0] - peer.centerY() - .5f * a[1]) > .22f * gap) return null;
        return new RecoveredStaffHead(prior, bar, a);
    }

    static float[] descendingLedgerFrame(byte[] ink, int w, int h, int x, int y, float gap) {
        if (ink == null || ink.length != (long) w * h || !(gap >= 10 && gap <= 28)
                || x < 3 * gap || x + 3 * gap >= w || y < 8 * gap || y + 2 * gap >= h) return null;
        int start = Math.round(y - 2 * gap), end = Math.round(y + gap);
        boolean stem = false;
        for (int dx = Math.round(.35f * gap); dx <= .85f * gap; dx++) {
            int hits = 0;
            for (int i = start; i <= end; i++) if ((ink[i*w+x-dx] & 255) < 160) hits++;
            if (hits >= .88f * (end - start + 1)) { stem = true; break; }
        }
        if (!stem) return null;
        float bottom = 0, spacing = 0;
        int sides = 0;
        for (int d = Math.round(1.5f * gap); d <= 2.35f * gap; d += 2) {
            float[] left = descendingRules(ink, w, x-d, y, gap);
            if (left == null) continue;
            float[] right = descendingRules(ink, w, x+d, y, gap);
            if (right == null || Math.abs(left[1] - right[1]) > .12f * gap
                    || Math.abs(right[0] - left[0]) > .55f * d) continue;
            bottom += (left[0] + right[0]) * .5f;
            spacing += (left[1] + right[1]) * .5f;
            sides++;
        }
        if (sides < 3) return null;
        bottom /= sides;
        spacing /= sides;
        if (Math.abs(y - bottom - 1.5f * spacing) > .2f * spacing) return null;
        int radius = Math.round(.84f * spacing);
        for (int row = Math.round(y - .7f * spacing); row <= y - .36f * spacing; row++) {
            int hits = 0;
            for (int dx = -radius; dx <= radius; dx++) if ((ink[row*w+x+dx] & 255) < 155) hits++;
            if (hits >= 1.7f * radius) return new float[]{bottom, spacing};
        }
        return null;
    }

    private static float[] descendingRules(byte[] ink, int w, int x, int y, float gap) {
        float bottom = 0, previous = 0;
        int count = 0, run = 0;
        for (int row = Math.round(y - .72f * gap); row >= y - 7 * gap; row--) {
            if ((ink[row*w+x] & 255) < 158) { run++; continue; }
            if (run == 0) continue;
            if (run > .57f * gap) return null;
            float center = row + (run + 1) * .5f;
            if (count == 0) bottom = center;
            else if (Math.abs(previous - center - gap) > .24f * gap) return null;
            if (++count == 5) return new float[]{bottom, (bottom - center) * .25f};
            previous = center;
            run = 0;
        }
        return null;
    }

    // At a bowed system end a displaced chord can straddle a nominal staff
    // boundary. Require both heads inside one measured stave and a common shaft.
    private static RecoveredStaffHead bowedInteriorDyad(List<Staff> staffs, Staff ordinary,
            Component head, List<Component> heads, byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        if (ordinary == null || ordinary.count != 2 || head.centerX() < w*.5f + 5*ordinary.gap
                || head.centerY() > ordinary.top - 1.65f*ordinary.gap || head.centerY() < ordinary.top - 6*ordinary.gap
                || ordinary.pitchTrack == null || ordinary.pitchTrack.verifiedAt(head.centerX())
                || gray == raw || !sameRaster(gray,raw)) return null;
        Staff prior = null;
        for (var s : staffs) if (s.bottom < head.centerY() && (prior == null || s.bottom > prior.bottom)) prior = s;
        if (prior == null || prior.index != 0 || prior.count != ordinary.index + 1
                || prior.pitchTrack == null || prior.pitchTrack.verifiedAt(head.centerX())
                || prior.producedRegions == null || prior.printedPhase || prior.clipped != null
                || prior.verifiedSuffix != null || prior.ledgerStepOffset != 0) return null;
        float g = prior.pitchGap;
        if (head.centerY() < prior.bottom + 1.5f*g || head.centerY() > prior.bottom + 6*g
                || head.area() < .55f*g*g || head.area() > 1.55f*g*g) return null;
        Component peer = null;
        for (var p : heads) {
            if (p == head || Math.abs(p.centerX()-head.centerX()) > .32f*g || p.area() < .55f*g*g
                    || Math.abs(p.centerY()-head.centerY()) > 2.35f*g) continue;
            if (peer != null) return null;
            peer = p;
        }
        if (peer == null) return null;
        var upper = peer.centerY() < head.centerY() ? peer : head;
        var lower = upper == head ? peer : head;
        if (!FragmentedHeadRecovery.dyadShaft(labels,gray,raw,w,h,Math.round(lower.centerX()),Math.round(lower.centerY()),g)
                && !BeamCountEvidence.sharedDownstem(gray,raw,w,h,head,heads,g,true)) return null;
        var priorPitch = prior.pitchTrack.at(head.centerX());
        if (prior.curl == null) prior.curl = new StaffLocalRules.Curl(gray,raw,w,h,
                prior.pitchBottom,prior.pitchGap,prior.pitchSlope);
        var bend = prior.curl.shifted(head.centerX(), priorPitch[0],priorPitch[1]);
        if (bend == null || bend[0]-priorPitch[0] < 1.6f*g) return null;
        var phase = StaffLocalRules.confirmedCurvedPhase(gray,raw,w,h,head.centerX(),head.centerY(),
                head.minX(),head.maxX(),bend[0],bend[1],prior.pitchSlope);
        if (phase == null || !interiorDyadSteps(upper.centerY(),lower.centerY(),phase.bottom(),phase.gap()))
            return null;
        MeasureRegion owner = null;
        for (var m : prior.producedRegions.keySet()) {
            if (Math.min(head.centerX(),peer.centerX()) < m.left()*w
                    || Math.max(head.centerX(),peer.centerX()) > m.right()*w) continue;
            if (owner != null) return null;
            owner = m;
        }
        return owner == null ? null : new RecoveredStaffHead(prior,owner,new float[]{phase.bottom(),phase.gap()});
    }

    static boolean interiorDyadSteps(float top, float bottom, float floor, float gap) {
        float hi = 2*(floor-top)/gap, lo = 2*(floor-bottom)/gap;
        int a = Math.round(hi), b = Math.round(lo);
        return a <= 8 && b >= 0 && (a-b == 2 || a-b == 4)
                && Math.abs(hi-a) <= .32f && Math.abs(lo-b) <= .32f;
    }

    static RecoveredStaffHead recoveredStaffHead(List<Staff> all, List<Staff> candidates, Staff ordinary, Component head, List<Component> heads,
            IdentityHashMap<Component, SplitThirdFrame> frames, byte[] labels, byte[] prepared, byte[] raw, int width, int height) {
        var interior = bowedInteriorDyad(all, ordinary, head, heads, labels, prepared, raw, width, height);
        if (interior != null) return interior;
        var edgeOwner = displacedLedgerDyad(all, ordinary, head, heads, prepared, raw, width, height);
        if (edgeOwner != null) return edgeOwner;
        var column = registeredLedgerColumn(ordinary, head, heads, prepared, raw, width, height);
        if (column != null) return column;
        if (candidates.isEmpty() || raw == null || prepared == null || raw == prepared) return null;
        var split = frames.get(head);
        if (split != null && split.owner() != null) return split.owner();
        var tilted = tiltedLedgerColumn(candidates, ordinary, head, heads, prepared, raw, width, height);
        if (tilted != null) return tilted;
        RecoveredStaffHead result = null;
        float x = head.centerX() / width, y = head.centerY() / height;
        for (var candidate : candidates) {
            var frame = candidate.recoveredOpeningFrame;
            float[] measured = frame == null ? null : frame.recoveredOpening.pitch().at(head.centerX());
            boolean opening = measured != null;
            if (!opening) {
                frame = candidate.recoveredClosingFrame;
                if (frame == null) continue;
                measured = frame.recoveredClosing.pitch().at(head.centerX());
                if (measured == null) measured = refitBeforeRecoveredClosing(frame, head, prepared, raw, width, height);
            }
            if (measured == null) continue;
            float gap = measured[1];
            boolean displaced = !opening && frame.recoveredClosing.formerRight() + gap * 8 < frame.right;
            // A bowed first ledger may place a space head just outside the
            // usual rounding tolerance. Keep a visibly ruled second ledger.
            float stepsBelow = 2 * (head.centerY() - measured[0]) / gap;
            var ledger = opening && stepsBelow > 3.47f && stepsBelow <= 3.85f
                    && !provedMeasuredLedgerStep(raw, prepared, width, height, head, measured[0], gap, -4)
                    ? closingLedgerSpace(raw, prepared, width, height, head, measured,
                            frame.recoveredOpening.pitch().track(), true)
                    : displaced ? closingLedgerSpace(raw, prepared, width, height, head, measured,
                            frame.recoveredClosing.pitch().track()) : null;
            if (ledger != null) measured = ledger;
            float step = 2 * (measured[0] - head.centerY()) / gap;
            int written = Math.round(step);
            if (Math.abs(step - written) > (opening && (written < -1 || written > 9) ? .47f : .40f)
                    || head.area() < gap * gap * .23f) continue;
            if (opening) {
                if (!provedMeasuredLedgerStep(raw, prepared, width, height, head, measured[0], gap, written))
                    continue;
            } else if (ledger == null && (written < 0 || written > 8)) continue;
            if (ordinary != null && ordinary != candidate) {
                var nominal = RegionalPitchFrames.ownedHeadPitch(labels, prepared, width, height, ordinary, head);
                float nominalStep = 2 * (nominal[0] - head.centerY()) / nominal[1];
                if (nominalStep >= -.45f && nominalStep <= 8.45f) continue;
            }
            for (var measure : frame.resolvedRegions.keySet()) {
                if (x < measure.left() || x > measure.right() || !displaced && (y < measure.top() || y > measure.bottom())
                        || !(opening ? measure.right() * width <= frame.recoveredOpening.formerLeft()
                                : recoveredTerminalMeasure(frame, measure, width))) continue;
                if (result != null) return null;
                result = new RecoveredStaffHead(candidate, measure, measured);
            }
        }
        if (result != null) return result;
        var tail = measuredTailHead(candidates, ordinary, head, heads, prepared, raw, width, height);
        return tail != null ? tail : localColumnHead(candidates, ordinary, head, heads, prepared, raw, width, height);
    }

    // A compressed owner can lose a ledger head before the floor has drifted a full gap.
    // Use the regional displacement gate only within that owner. A transfer still needs
    // the larger displacement, and both paths require the complete column proof below.
    static boolean displacedColumnFrame(float shift, float gap, float ownerGap, boolean sameOwner) {
        return shift >= gap * (sameOwner && ownerGap < .80f * gap ? .68f : .95f);
    }

    // A displaced staff can split a chord between adjacent systems. The box is
    // only a search window. Both rasters must confirm the rules, ledger and stem.
    private static RecoveredStaffHead localColumnHead(List<Staff> candidates, Staff ordinary, Component head,
            List<Component> heads, byte[] prepared, byte[] raw, int width, int height) {
        if (ordinary == null || ordinary.count != 1 || ordinary.clipped != null
                || ordinary.pitchTrack != null && ordinary.pitchTrack.verifiedAt(head.centerX())) return null;
        int x = Math.round(head.centerX());
        if (head.centerY() >= PrintedStaffDiscovery.staffRuleAt(ordinary, 0, x, width) - ordinary.pitchGap * .6f
                && head.centerY() <= PrintedStaffDiscovery.staffRuleAt(ordinary, 4, x, width) + ordinary.pitchGap * .75f) return null;
        RecoveredStaffHead result = null;
        for (var candidate : candidates) {
            if (candidate.regionalPitchFrame == null || candidate.top > ordinary.top) continue;
            var frame = candidate.regionalPitchFrame.physical;
            float gap = frame.gap;
            if (head.area() < gap * gap * .23f) continue;
            float[] rows = frame.physicalRows(x, width);
            if (rows == null || Math.abs(rows[4] - head.centerY()) > gap * 4.2f
                    || !displacedColumnFrame(rows[4] - PrintedStaffDiscovery.staffRuleAt(candidate, 4, x, width),
                            gap, candidate.pitchGap, candidate == ordinary)) continue;
            for (var measure : frame.resolvedRegions.keySet()) {
                if (head.centerX() < measure.left() * width || head.centerX() > measure.right() * width
                        || head.centerY() < measure.top() * height || head.centerY() > measure.bottom() * height) continue;
                Component other = null;
                for (var peer : heads) {
                    if (Math.abs(peer.centerX() - head.centerX()) > gap * .42f || peer.area() < gap * gap * .23f
                            || Math.abs(peer.centerY() - head.centerY()) < gap * .84f
                            || Math.abs(peer.centerY() - head.centerY()) > gap * 3.2f
                            || peer.centerX() < measure.left() * width || peer.centerX() > measure.right() * width
                            || peer.centerY() < measure.top() * height || peer.centerY() > measure.bottom() * height) continue;
                    if (other != null) {
                        other = null;
                        break;
                    }
                    other = peer;
                }
                if (other == null) continue;
                var upper = other.centerY() < head.centerY() ? other : head;
                var lower = other == upper ? head : other;
                if (Math.abs(upper.centerY() - rows[4]) > gap * 1.55f) continue;
                var phase = StaffLocalRules.confirmedCurvedPhase(prepared, raw, width, height, upper.centerX(),
                        upper.centerY(), upper.minX(), upper.maxX(), rows[4], gap, frame.slope);
                if (phase == null) phase = StaffLocalRules.confirmedCurvedPhase(prepared, raw, width, height,
                        lower.centerX(), lower.centerY(), lower.minX(), lower.maxX(), rows[4], gap, frame.slope);
                if (phase == null) phase = neighboringColumnPhase(prepared, raw, width, height,
                        upper, rows[4], gap, frame.slope);
                if (phase == null) continue;
                float topStep = 2 * (phase.bottom() - upper.centerY()) / phase.gap();
                float bottomStep = 2 * (phase.bottom() - lower.centerY()) / phase.gap();
                int lo = Math.round(bottomStep), hi = Math.round(topStep);
                if (hi < 0 || hi > 3 || lo < -3 || lo > -1
                        || Math.abs(topStep - hi) > .36f || Math.abs(bottomStep - lo) > .36f
                        || !slopedUpstem(raw, prepared, width, height, upper.centerX(), upper.centerY(),
                                lower.centerX(), lower.centerY(), phase.gap(), phase.slope())
                        || !provedMeasuredLedgerStep(raw, prepared, width, height, lower, phase.bottom(), phase.gap(), lo))
                    continue;
                if (result != null) return null;
                result = new RecoveredStaffHead(candidate, measure, new float[]{phase.bottom(), phase.gap()});
            }
        }
        return result;
    }

    // Follow the local staff normal. Require a continuous dark shaft, narrow
    // above the upper head and separated from the paper on the outside of both.
    static boolean slopedUpstem(byte[] raw, byte[] prepared, int width, int height,
            float upperX, float upperY, float lowerX, float lowerY, float gap, float slope) {
        if (!Float.isFinite(slope) || Math.abs(slope) > .25f || gap < 7 || raw == prepared
                || Math.abs(lowerX - upperX + (lowerY - upperY) * slope) > gap * .25f) return false;
        int first = Math.round(upperY - gap * 1.85f);
        int end = Math.round(lowerY - gap * .16f);
        int split = Math.round(upperY - gap * .62f);
        int flank = Math.round(gap * .65f);
        if (first < 0 || end > height || split <= first || split >= end) return false;
        for (int dx = Math.round(gap * .45f); dx <= Math.round(gap * .84f); dx++) {
            int lightA = 0, lightB = 0, darkA = 0, darkB = 0;
            int thin = 0, extension = 0, side = 0;
            for (int y = first; y < end; y++) {
                int x = Math.round(upperX + dx - (y - upperY) * slope);
                if (x < flank || x + flank >= width) return false;
                int at = y * width + x;
                int a = Math.min(raw[at] & 255, Math.min(raw[at - 1] & 255, raw[at + 1] & 255));
                int b = Math.min(prepared[at] & 255, Math.min(prepared[at - 1] & 255, prepared[at + 1] & 255));
                int al = 0, ar = 0, bl = 0, br = 0;
                for (int k = 3; k <= flank; k++) {
                    al = Math.max(al, raw[at - k] & 255);
                    ar = Math.max(ar, raw[at + k] & 255);
                    bl = Math.max(bl, prepared[at - k] & 255);
                    br = Math.max(br, prepared[at + k] & 255);
                }
                darkA = Math.max(darkA, a);
                darkB = Math.max(darkB, b);
                lightA += Math.max(al, ar);
                lightB += Math.max(bl, br);
                if (ar - a < 26 || br - b < 26) continue;
                if (y >= split) side++;
                else {
                    extension++;
                    if (al - a >= 26 && bl - b >= 26) thin++;
                }
            }
            if (lightA > (darkA + 32) * (end - first) && lightB > (darkB + 32) * (end - first)
                    && thin >= .70f * (split - first) && extension >= .80f * (split - first)
                    && side >= .87f * (end - split)) return true;
        }
        return false;
    }

    // When the shaft and heads mask a rule, shift the projection window
    // while still excluding the chord. Transport the measured slope back.
    private static StaffLocalRules.CurvedPhase neighboringColumnPhase(byte[] prepared, byte[] raw, int width, int height,
            Component upper, float floor, float gap, float slope) {
        if (!Float.isFinite(slope)) return null;
        var phaseLeft = columnEdgePhase(prepared, raw, width, height, upper, floor, gap, slope, -1);
        var phaseRight = columnEdgePhase(prepared, raw, width, height, upper, floor, gap, slope, 1);
        if (phaseLeft == null) return phaseRight;
        if (phaseRight == null) return phaseLeft;
        return Math.abs(phaseLeft.bottom() - phaseRight.bottom()) < gap * .14f
                && Math.abs(phaseLeft.gap() - phaseRight.gap()) < gap * .08f ? phaseRight : null;
    }

    private static StaffLocalRules.CurvedPhase columnEdgePhase(byte[] prepared, byte[] raw, int width, int height,
            Component upper, float floor, float gap, float slope, int direction) {
        int offset = direction * Math.round(gap * 1.25f);
        var found = StaffLocalRules.confirmedCurvedPhase(prepared, raw, width, height,
                upper.centerX() + offset, upper.centerY() + slope * offset,
                Math.round(upper.centerX() - gap * 1.55f), Math.round(upper.centerX() + gap * 1.55f),
                floor + slope * offset, gap, slope);
        if (found == null || !Float.isFinite(found.slope()) || Math.abs(found.slope() - slope) > .065f) return null;
        return new StaffLocalRules.CurvedPhase(found.bottom() - offset * found.slope(), found.gap(), found.slope());
    }

    // A pair of heads can occlude several tracking windows. Use the
    // neighboring spans only to seed the search. Verify the five local
    // rules, the shared upstem and the first ledger on both exposures.
    private static float[] measuredGapDyad(SelectedMeasureOrigins.RegisteredPitch tail,
            Component head, List<Component> heads, byte[] prepared, byte[] raw, int w, int h) {
        var spans = tail.spans();
        for (int i = 1; i < spans.size(); i++) {
            int left = spans.get(i-1).right(), right = spans.get(i).left();
            float x = head.centerX();
            if (x <= left || x >= right) continue;
            var a = tail.at(left);
            var b = tail.at(right);
            float gap = (a[1] + b[1]) * .5f;
            float slope = (b[0] - a[0]) / (right - left);
            float floor = a[0] + slope * (x - left);
            if (gap < 9 || gap > 24 || right-left > gap*7 || right-left <= gap*3.65f
                    || Math.abs(a[1]-b[1]) > gap*.12f || Math.abs(slope) < .08f || Math.abs(slope) > .25f
                    || Math.abs(head.centerY()-floor-gap) > .32f*gap || head.area() < .55f*gap*gap) return null;
            Component top = null;
            for (var peer : heads) {
                if (Math.abs(peer.centerX()-x) > .32f*gap || peer.area() < .55f*gap*gap
                        || Math.abs(peer.centerY()-floor+.5f*gap) > .26f*gap) continue;
                if (top != null) return null;
                top = peer;
            }
            if (top == null || FlaggedDyadRails.fittedDyadShaft(prepared,raw,w,h,top,head,gap,32,2.5f) == null) return null;
            var phase = StaffLocalRules.confirmedCurvedPhase(prepared, raw, w, h, top.centerX(), top.centerY(),
                    top.minX(), top.maxX(), floor + slope * (top.centerX()-x), gap, slope);
            if (phase == null || !Float.isFinite(phase.slope()) || Math.abs(phase.slope()-slope) > .055f
                    || Math.abs(phase.gap()-gap) > .09f*gap || Math.abs(phase.bottom()-floor) > .16f*gap
                    || Math.abs(phase.bottom()-top.centerY()-.5f*phase.gap()) > .18f*gap
                    || Math.abs(head.centerY()-phase.bottom()-phase.gap()) > .28f*gap) return null;
            float[] fitted = {head.centerY()-phase.gap(), phase.gap()};
            return provedMeasuredLedgerStep(raw,prepared,w,h,head,fitted[0],fitted[1],-2) ? fitted : null;
        }
        return null;
    }

    private static RecoveredStaffHead measuredTailHead(List<Staff> candidates, Staff ordinary, Component head, List<Component> heads,
            byte[] prepared, byte[] raw, int width, int height) {
        if (ordinary == null || ordinary.count != 1) return null;
        var ordinaryProof = ordinary.measuredTailFrame == null ? null
                : ordinary.measuredTailFrame.measuredTail.at(head.centerX());
        if (ordinaryProof != null) {
            float step = 2 * (ordinaryProof[0] - head.centerY()) / ordinaryProof[1];
            if (step >= -1.45f && step <= 9.45f) return null;
        }
        RecoveredStaffHead result = null;
        float x = head.centerX() / width;
        for (var candidate : candidates) {
            if (candidate.measuredTailFrame == null || candidate.count != 1) continue;
            var origin = candidate.measuredTailFrame;
            var measured = candidate == ordinary ? ordinaryProof : origin.measuredTail.at(head.centerX());
            if (candidate == ordinary && ordinaryProof == null) {
                // A locally projected ledger can already have the right owner,
                // yet lose it again when admission falls back to straight rows.
                if (head.centerY() < ordinary.bottom + 3 * ordinary.gap) continue;
                var local = StaffHeadAssignment.ownershipFrame(ordinary, prepared, width, height, head);
                if (Math.abs(head.centerY() - local.bottom - local.gap) > .3f * local.gap) continue;
                measured = measuredGapDyad(origin.measuredTail, head, heads, prepared, raw, width, height);
                if (measured == null || Math.abs(measured[0] - local.bottom) > .3f * local.gap) continue;
            } else if (candidate == ordinary) {
                // A bent staff can keep the upper head on its own row while the
                // lower head falls outside the interior pitch window. Require a
                // measured second ledger and the same two-plane proof as a transfer.
                if (ordinaryProof[0] - ordinary.bottom <= ordinaryProof[1]
                        || Math.round(2 * (ordinaryProof[0] - head.centerY()) / ordinaryProof[1]) != -4) continue;
            } else if (candidate.bottom >= ordinary.top || ordinary.top - candidate.bottom > ordinary.gap * 9)
                continue;
            if (measured == null) measured = RegionalPitchFrames.refitMeasuredTailGap(origin, head, prepared, raw, width, height);
            if (measured == null && ordinaryProof != null && candidate != ordinary
                    && head.centerY() < ordinaryProof[0] - 6 * ordinaryProof[1])
                measured = measuredGapDyad(origin.measuredTail, head, heads, prepared, raw, width, height);
            if (measured == null) continue;
            float gap = measured[1], step = 2 * (measured[0] - head.centerY()) / gap;
            int written = Math.round(step);
            if (Math.abs(step - written) > .43f || head.area() < gap*gap*.25f
                    || !(provedMeasuredLedgerStep(raw, prepared, width, height, head, measured[0], gap, written)
                            || slopedLedgerPair(raw, prepared, width, height, head, measured,
                                    written, origin.measuredTail.track())))
                continue;
            if (ordinaryProof == null) {
                float floor = ordinary.pitchBottom + ordinary.pitchSlope * (head.centerX() - width*.5f);
                var peer = StaffLocalRules.confirmedCurvedPhase(prepared,raw,width,height,head.centerX(),
                        head.centerY(),head.minX(),head.maxX(),floor,ordinary.pitchGap,ordinary.pitchSlope);
                if (peer != null && head.centerY() >= peer.bottom() - peer.gap()*4.45f
                        && head.centerY() <= peer.bottom()+peer.gap()*.45f) continue;
            }
            for (var measure : origin.resolvedRegions.keySet()) {
                if (x < measure.left() || x > measure.right()) continue;
                if (result != null) return null;
                result = new RecoveredStaffHead(candidate, measure, measured);
            }
        }
        return result;
    }

    // Follow both heads to the same tip. The lower trace alone may stop at
    // the returning edge and count one tilted staff crossing as another root.
    private static boolean registeredDyadFlag(byte[] gray, byte[] raw, int w, int h,
            Component head, List<Component> heads, SelectedMeasureOrigins.RegisteredPitch registered) {
        if (registered == null || raw == gray || !sameRaster(raw,gray)) return false;
        float x = head.centerX();
        var phase = registered.at(x);
        if (phase == null) return false;
        float gap = phase[1];
        float step = 2*(phase[0]-head.centerY())/gap;
        boolean top = Math.abs(step-1) <= .30f;
        if (!top && Math.abs(step+3) > .48f) return false;
        float slope = (phase[0]-registered.track().at(x-2*gap)[0])/(2*gap);
        if (Math.abs(slope) < .08f || Math.abs(slope) > .28f) return false;
        Component peer = null;
        for (var other : heads) {
            if (other == head || Math.abs(other.centerX()-x) > .30f*gap
                    || Math.abs(other.centerY()-head.centerY()-(top ? 2 : -2)*gap) > .18f*gap) continue;
            if (peer != null) return false;
            peer = other;
        }
        if (peer == null) return false;
        var upper = top ? head : peer;
        var lower = top ? peer : head;
        float axis = (upper.centerX()-lower.centerX())/(lower.centerY()-upper.centerY());
        return RegionalPitchFrames.anchoredLedgerPitch(upper.centerX(),upper.centerY(),lower.centerX(),lower.centerY(),phase[0],gap) != null
                && slopedUpstem(raw,gray,w,h,upper.centerX(),upper.centerY(),lower.centerX(),lower.centerY(),gap,axis)
                && StemStrokeEvidence.singleSpaceFlag(gray,raw,w,h,upper.centerX(),upper.centerY(),gap,slope,axis);
    }

    private static boolean ruleOnlyStem(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component head, List<Component> heads, Staff staff) {
        if (heads == null || gray == raw || gray == null || raw == null) return false;
        float gap = staff.gap;
        int[] stem = attachedRawStem(gray, w, h, head, gap);
        if (stem == null || stem[2] != 1 || MergedHeadGroups.hasRawUnisonHollowCore(gray, w, h, head)) return false;
        boolean closeChord = false;
        for (var peer : heads) {
            float dx = Math.abs(peer.centerX() - head.centerX());
            if (dx >= 3.5f * gap) continue;
            float dy = Math.abs(peer.centerY() - head.centerY());
            // A moving pair may have a common rail over a rule.
            if (dx > gap && dy < 1.5f * gap) return false;
            if (StaffLocalRules.competingStemTip(dx, peer.centerY() - head.centerY(), peer.area(), gap)) return false;
            if (peer.area() >= .65f * gap * gap && dx <= .2f * gap
                    && dy >= .85f * gap && dy <= 1.4f * gap) closeChord = true;
        }
        return StaffLocalRules.ruleOnlyDownstem(labels, gray, raw, w, h, head.centerX(), head.centerY(),
                staff.pitchBottom, gap, stem, closeChord);
    }

    static int countBeamsOnOwnedStaff(byte[] labels, byte[] gray, int width, int height,
            Component head, Staff nominal, List<Component> heads, int staffCount, byte[] raw,
            RecoveredStaffHead recovered) {
        if (recovered != null && recovered.staff().registeredPitch != null
                && shortRegisteredBreak(recovered.staff().registeredPitch, recovered.measure(), width, head.centerX())) {
            var pitch = recovered.staff().registeredPitch.track();
            var frame = pitch.at(head.centerX());
            if (Math.abs(frame[0] - recovered.phase()[0]) < .3f * frame[1]
                    && Math.abs(frame[1] - recovered.phase()[1]) < .1f * frame[1]) {
                nominal = new Staff(frame[0] - 4 * frame[1], frame[0], frame[1]);
                nominal.pitchTrack = pitch;
            }
        }
        int count = BeamCountEvidence.detectBeamCount(labels, gray, width, height, head, nominal, heads, staffCount, raw);
        if (count == 0 && staffCount > 1 && faintUpperPair(
                labels, gray, raw, width, head, heads, nominal.gap)) return 2;
        if (staffCount <= 2 && (count == 1 || count == 2) && head.area() >= .65f*nominal.gap*nominal.gap
                && head.centerY() < nominal.bottom - 2*nominal.gap
                && ruleOnlyStem(labels, gray, raw, width, height, head, heads, nominal)) return 0;
        if (staffCount == 2 && (count == 1 || count == 2) && nominal.pitchSlope < -.025f
                && head.area() >= .65f * nominal.gap * nominal.gap
                && StaffLocalRules.bareSlopingDownstem(labels, gray, raw, width, height,
                        Math.round(head.centerX()), Math.round(head.centerY()), nominal.gap, nominal.pitchBottom)) return 0;
        if (staffCount == 1 && (count == 1 || count == 2) && head.centerY() > nominal.bottom + nominal.gap
                && bareLedgerStack(gray, raw, width, height, head, heads, nominal.gap)) return 0;
        if (staffCount == 1 && count == 2 && registeredDyadFlag(gray,raw,width,height,head,heads,
                recovered == null ? nominal.registeredPitch : recovered.staff().registeredPitch)) return 1;
        if (staffCount == 1 && count > 0 && recovered != null && recovered.staff().measuredTailFrame != null) {
            float gap = recovered.phase()[1], x = head.centerX();
            var track = recovered.staff().measuredTailFrame.measuredTail.track();
            float slope = (track.at(x + gap)[0] - track.at(x - gap)[0]) / (2 * gap);
            int observed = StemStrokeEvidence.tiltedLedgerStem(gray, raw, width, height,
                    x, head.centerY(), recovered.phase()[0], gap, slope);
            if (observed >= 0 && observed < count) return observed;
        }
        if (staffCount == 1 && count <= 1 && head.centerY() > nominal.bottom + 1.7f*nominal.gap
                && head.centerY() < nominal.bottom + 3*nominal.gap
                && LedgerPitchCorrection.lowerLedgerBeamEnd(gray, raw, width, height, head, nominal.gap)) return 2;
        if (staffCount == 1 && count == 1
                && BeamCountEvidence.sharedDownstem(gray, raw, width, height, head, heads, nominal.gap, true))
            return 0;
        if (count != 2 || recovered == null || !materiallyUnderestimatedGap(nominal, recovered)) return count;
        float bottom = recovered.phase()[0], gap = recovered.phase()[1];
        var phaseOnly = new Staff(bottom - 4 * nominal.gap, bottom, nominal.gap);
        phaseOnly.pitchTrack = recovered.staff().measuredTailFrame.measuredTail.track();
        phaseOnly.printedPhase = true;
        if (BeamCountEvidence.detectBeamCount(labels, gray, width, height, head, phaseOnly, heads, staffCount, raw) != 1)
            return count;
        var measured = new Staff(bottom - 4 * gap, bottom, gap);
        measured.pitchTrack = phaseOnly.pitchTrack;
        measured.printedPhase = true;
        return BeamCountEvidence.detectBeamCount(labels, gray, width, height, head, measured, heads, staffCount, raw) == 1
                ? 1 : count;
    }

    private static boolean materiallyUnderestimatedGap(Staff nominal, RecoveredStaffHead recovered) {
        if (recovered.staff().measuredTailFrame == null || recovered.phase()[1] <= nominal.gap * 1.25f)
            return false;
        return recovered.staff().recoveredOpeningFrame == null
                && recovered.staff().recoveredClosingFrame == null;
    }

    static float physicalSplitGap(Staff staff, float[] measured, RecoveredStaffHead recovered) {
        return measured != null && (recovered != null || staff.measuredTailFrame != null)
                ? measured[1] : staff.gap;
    }

    private static boolean slopedLedgerPair(byte[] raw, byte[] prepared, int width, int height,
            Component head, float[] phase, int step, StaffPitchTrack track) {
        int direction = step < 0 ? 1 : -1;
        int stepsOutside = direction == 1 ? -step : step - 8;
        if (stepsOutside != 4 && stepsOutside != 5) return false;
        float gap = phase[1];
        int x = Math.round(head.centerX()), reach = Math.round(gap * 1.75f);
        if (x < reach || x + reach >= width) return false;
        float edge = direction == 1 ? phase[0] : phase[0] - gap * 4;
        float tangent = (track.at(x + gap)[0] - track.at(x - gap)[0]) / (2 * gap);
        int outer = Math.round(gap * .30f), flank = Math.max(3, Math.round(gap * .22f));
        for (int turn = -2; turn <= 2; turn++) {
            float slope = tangent + turn * .06f;
            boolean proved = true;
            for (int rule = 1; rule <= 2; rule++) {
                int expected = Math.round(edge + direction * gap * rule);
                boolean supported = false;
                for (int y = expected - outer; y <= expected + outer; y++) {
                    if (y - reach - flank - 2 < 0 || y + reach + flank + 2 >= height) continue;
                    // Along a tilted staff, the center of a ledger line moves
                    // horizontally with its distance from the head.
                    int projected = ledgerColumn(x, head.centerY(), y, slope, gap);
                    if (projected != x && projected >= reach && projected + reach < width
                            && finiteSlopedLedger(raw, width, projected, y, gap, reach, flank, slope, direction, rule == 2)
                            && finiteSlopedLedger(prepared, width, projected, y, gap, reach, flank, slope, direction, rule == 2)) {
                        supported = true;
                        break;
                    }
                    if (finiteSlopedLedger(raw, width, x, y, gap, reach, flank, slope, direction, rule == 2)
                            && finiteSlopedLedger(prepared, width, x, y, gap, reach, flank, slope, direction, rule == 2)) {
                        supported = true;
                        break;
                    }
                }
                if (!supported) {
                    proved = false;
                    break;
                }
            }
            if (proved) return true;
        }
        return false;
    }

    static int ledgerColumn(int x, float headY, int y, float slope, float gap) {
        float shift = (headY - y) * slope;
        return Math.abs(shift) <= gap * .35f ? x + Math.round(shift) : x;
    }

    private static boolean finiteSlopedLedger(byte[] plane, int width, int x, int y, float gap,
            int reach, int flank, float slope, int direction, boolean atHead) {
        if (!RegionalPitchFrames.slopedLedgerContrast(plane, width, x, y, 0, gap, flank, slope, direction, atHead)) return false;
        int left = 0, right = 0;
        while (left > -reach && RegionalPitchFrames.slopedLedgerContrast(plane, width, x, y, left - 1, gap, flank, slope,
                direction, atHead)) left--;
        while (right < reach && RegionalPitchFrames.slopedLedgerContrast(plane, width, x, y, right + 1, gap, flank, slope,
                direction, atHead)) right++;
        int length = right - left + 1;
        int leftSupport = Math.round(gap * (atHead ? .30f : .53f));
        int rightSupport = Math.round(gap * (atHead ? .35f : .53f));
        return left > -reach + 1 && right < reach - 1 && left <= -leftSupport
                && right >= rightSupport && length >= gap * 1.14f && length <= gap * 2.25f;
    }

    // Ledger rules crossing a tall chord can look like one or two flags to the
    // lowest head. Require a continuous shared shaft and a clear, unflagged tip.
    private static boolean bareLedgerStack(byte[] gray, byte[] raw, int width, int height,
            Component bottom, List<Component> heads, float gap) {
        if (heads == null || !(gap >= 8 && gap <= 30) || gray == raw || !sameRaster(gray, raw)
                || gray.length != (long) width * height) return false;
        Component top = bottom;
        int peers = 0;
        for (var peer : heads) {
            if (peer == bottom || Math.abs(peer.centerX() - bottom.centerX()) > .28f * gap) continue;
            float dy = bottom.centerY() - peer.centerY();
            if (dy > 11 * gap || dy < -2.8f * gap) continue;
            if (dy < .8f * gap || peer.maxX() - peer.minX() + 1 < .95f * gap || peer.maxY() - peer.minY() + 1 < .7f * gap) return false;
            if (peer.centerY() < top.centerY()) top = peer;
            peers++;
        }
        if (peers < 2 || bottom.centerY() - top.centerY() < 4 * gap
                || SingleShaftChords.directionalVoiceShaft(gray, width, height, bottom, gap, -1) != null
                || SingleShaftChords.directionalVoiceShaft(gray, width, height, top, gap, -1) != null) return false;
        int x = Math.round(top.centerX()), y = Math.round(top.centerY());
        int u = Math.round(bottom.centerX()), z = Math.round(bottom.centerY());
        int end = BeamCountEvidence.plainTail(gray, width, height, x, y, u, z, gap);
        return end > z && Math.abs(end - BeamCountEvidence.plainTail(raw, width, height, x, y, u, z, gap)) < .18f * gap;
    }
}
