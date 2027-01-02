// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.CurvedFlagEvidence.hasCurvedFlag;
import static io.github.luckolite.interpreter.FlaggedDyadRails.fittedDyadShaft;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class StemAttachmentEvidence {
    private StemAttachmentEvidence() {}

    static int[] paleStemToSupportedBeamAtThreshold(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            boolean allowSinglePale,
            int inkThreshold) {
        return paleStemToSupportedBeamAtThreshold(
                labels, gray, width, height, head, staff, allowSinglePale, inkThreshold, false);
    }

    static int[] paleStemToSupportedBeamAtThreshold(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            boolean allowSinglePale,
            int inkThreshold,
            boolean gradientPaper) {
        if (gray == null) return null;
        float gap = staff.gap;
        int[] trace =
                attachedRawStem(
                        gray,
                        width,
                        height,
                        head,
                        gap,
                        Math.max(1, Math.round(gap * .16f)),
                        inkThreshold);
        if (trace == null
                || Math.abs(trace[1] - head.centerY()) > gap * (allowSinglePale ? 10f : 7.5f))
            return null;
        int flank = Math.max(3, Math.round(gap * .45f)), direction = trace[2];
        int centerRadius = Math.max(2, Math.round(gap * .3f));
        if (gradientPaper)
            centerRadius += Math.abs(trace[0] - (direction < 0 ? head.maxX() : head.minX()));
        for (int step = -centerRadius; step <= centerRadius; step++) {
            int ordinal = step + centerRadius;
            int offset = (ordinal + 1) / 2 * (ordinal % 2 == 1 ? -1 : 1);
            int x = trace[0] + offset;
            int edge = direction < 0 ? head.maxX() : head.minX();
            if (x - flank < 0 || x + flank >= width || Math.abs(x - edge) > Math.round(gap * .3f))
                continue;
            int blanks = 0;
            boolean connected = true;
            for (int y = Math.round(head.centerY());
                    (trace[1] - y) * direction >= 0;
                    y += direction) {
                if ((gray[y * width + x] & 255) < inkThreshold) blanks = 0;
                else if (++blanks > Math.max(1, Math.round(gap * .16f))) {
                    connected = false;
                    break;
                }
            }
            if (!connected) continue;
            boolean boundedFlag =
                    inkThreshold < 245
                            && Math.abs(trace[1] - head.centerY()) <= gap * 5.5f
                            && rootedPaleFlag(
                                    labels,
                                    gray,
                                    width,
                                    height,
                                    head,
                                    gap,
                                    x,
                                    trace[1],
                                    direction < 0);
            if (inkThreshold < 245 && !boundedFlag) continue;
            float localGap = staff.pitchGap,
                    localBottom = staff.pitchBottom + staff.pitchSlope * (x - width * .5f);
            if (staff.pitchTrack != null) {
                float[] local = staff.pitchTrack.at(x);
                localBottom = local[0];
                localGap = local[1];
            }
            int first = Math.round(head.centerY()) + direction * Math.round(gap * .85f);
            int last = trace[1] - direction * Math.round(gap * 1.35f),
                    samples = 0,
                    support = 0,
                    gradientSupport = 0,
                    agreedPaper = 0;
            for (int y = first; (last - y) * direction >= 0; y += direction) {
                float rule = localBottom + Math.round((y - localBottom) / localGap) * localGap;
                if (Math.abs(y - rule) <= localGap * .2f) continue;
                if (boundedFlag
                        && labels[y * width + x - flank] == OmrMeasurePostProcessor.NOTEHEAD)
                    continue;
                int ink = gray[y * width + x] & 255;
                samples++;
                int contrast = inkThreshold == 245 ? 8 : 25;
                if (gradientPaper && x - 2 * flank >= 0 && x + 2 * flank < width) {
                    int leftPaper = gray[y * width + x - flank] & 255;
                    int rightPaper = gray[y * width + x + flank] & 255;
                    if (ink < inkThreshold && leftPaper + rightPaper >= 2 * (ink + contrast)) {
                        gradientSupport++;
                        int leftCenter = 2 * leftPaper - (gray[y * width + x - 2 * flank] & 255);
                        int rightCenter = 2 * rightPaper - (gray[y * width + x + 2 * flank] & 255);
                        if (Math.abs(leftCenter - rightCenter) <= 2 * contrast) agreedPaper++;
                    }
                }
                if (ink < inkThreshold
                        && (gray[y * width + x - flank] & 255) >= ink + contrast
                        && (boundedFlag || (gray[y * width + x + flank] & 255) >= ink + contrast))
                    support++;
            }
            int minimumSamples = Math.max(8, Math.round(gap * .6f));
            if (samples < minimumSamples) continue;
            if (gradientPaper) {
                if (gradientSupport < samples * .75f
                        || agreedPaper < Math.max(minimumSamples, samples * .5f)) continue;
            } else if (support < samples * .75f) continue;
            if (!gradientPaper
                    && Math.abs(trace[1] - head.centerY()) <= gap * 5.5f
                    && rootedPaleFlag(
                            labels, gray, width, height, head, gap, x, trace[1], direction < 0))
                return new int[] {x, trace[1], direction};
            int top = Math.max(0, trace[1] - Math.round(gap * (direction < 0 ? .2f : 1.85f)));
            int bottom =
                    Math.min(
                            height - 1, trace[1] + Math.round(gap * (direction < 0 ? 1.85f : .2f)));
            for (int side : new int[] {-1, 1}) {
                int inner = x + side * Math.round(gap * .4f),
                        outer = x + side * Math.round(gap * .65f);
                int innerBeams =
                        SingleShaftChords.thickNonHeadBands(gray, labels, width, height, inner, top, bottom, staff);
                int outerBeams =
                        SingleShaftChords.thickNonHeadBands(
                                gray, labels, width, height, outer, top, bottom, staff, inner);
                if (innerBeams == outerBeams
                        && (innerBeams == 2
                                || allowSinglePale
                                        && innerBeams == 1
                                        && PaleSingleBeamInk.supports(
                                                gray,
                                                width,
                                                height,
                                                new int[] {x, trace[1], direction},
                                                gap))) return new int[] {x, trace[1], direction};
            }
        }
        return null;
    }

    /** A normalized dot inside a complete flag's observed shaft is owned notation. */
    static boolean flagStemOwnsDot(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            float hx,
            float hy,
            float gap,
            int[] pixels) {
        if (labels == null
                || gray == null
                || width <= 0
                || height <= 0
                || labels.length != (long) width * height
                || gray.length != labels.length
                || pixels == null
                || pixels.length < 3
                || !Float.isFinite(hx + hy + gap)
                || gap < 6
                || hx < 0
                || hy < 0
                || hx >= width
                || hy >= height) return false;
        int left = Math.max(0, Math.round(hx - gap)),
                right = Math.min(width - 1, Math.round(hx + gap));
        int top = Math.max(0, Math.round(hy - gap * .6f)),
                bottom = Math.min(height - 1, Math.round(hy + gap * .6f));
        int columns = right - left + 1, seed = -1, near = Math.max(1, Math.round(gap * .2f));
        for (int dy = -near; dy <= near && seed < 0; dy++)
            for (int dx = -near; dx <= near; dx++) {
                int x = Math.round(hx) + dx, y = Math.round(hy) + dy;
                if (x >= left
                        && x <= right
                        && y >= top
                        && y <= bottom
                        && labels[y * width + x] == OmrMeasurePostProcessor.NOTEHEAD) {
                    seed = y * width + x;
                    break;
                }
            }
        if (seed < 0) return false;
        boolean[] seen = new boolean[columns * (bottom - top + 1)];
        int[] queue = new int[seen.length];
        int read = 0, size = 1;
        queue[0] = (seed / width - top) * columns + seed % width - left;
        seen[queue[0]] = true;
        int minX = width, maxX = 0, minY = height, maxY = 0;
        while (read < size) {
            int cell = queue[read++], x = left + cell % columns, y = top + cell / columns;
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) {
                    int xx = x + dx, yy = y + dy;
                    if (xx < left || xx > right || yy < top || yy > bottom) continue;
                    int at = (yy - top) * columns + xx - left;
                    if (!seen[at] && labels[yy * width + xx] == OmrMeasurePostProcessor.NOTEHEAD) {
                        seen[at] = true;
                        queue[size++] = at;
                    }
                }
        }
        if (size < 4
                || minX == left
                || maxX == right
                || minY == top
                || maxY == bottom
                || maxX - minX + 1 > gap * 1.6f
                || maxY - minY + 1 > gap * .95f) return false;
        Component head = new Component(size, minX, maxX, minY, maxY, hx, hy);
        int[] stem = attachedRawStem(gray, width, height, head, gap);
        if (stem == null
                || !hasCurvedFlag(
                        labels, gray, width, height, head, gap, stem[0], stem[1], stem[2] < 0)
                || !rootedPaleFlag(
                        labels, gray, width, height, head, gap, stem[0], stem[1], stem[2] < 0))
            return false;
        int a = Math.min(Math.round(hy), stem[1]), b = Math.max(Math.round(hy), stem[1]);
        int radius = Math.max(1, Math.round(gap * .16f)), semantic = 0;
        for (int pixel : pixels) {
            if (pixel < 0 || pixel >= gray.length) return false;
            int x = pixel % width, y = pixel / width;
            if (Math.abs(x - stem[0]) > radius || y < a + gap * .5f || y > b - gap * .5f)
                return false;
            if (labels[pixel] == OmrMeasurePostProcessor.STEM_OR_REST
                    || labels[pixel] == OmrMeasurePostProcessor.CLEF_OR_KEY) semantic++;
        }
        if (semantic < pixels.length * .75f) return false;
        int
                threshold =
                        Math.min(
                                185,
                                BeamInkThreshold.at(gray, width, height, stem[0], a, b, gap) + 15),
                hits = 0,
                missing = 0,
                longest = 0;
        for (int y = a; y <= b; y++) {
            boolean ink = false;
            for (int dx = -1; dx <= 1; dx++) {
                int x = stem[0] + dx;
                if (x >= 0 && x < width && (gray[y * width + x] & 255) < threshold) ink = true;
            }
            if (ink) {
                hits++;
                missing = 0;
            } else longest = Math.max(longest, ++missing);
        }
        return hits >= (b - a + 1) * .95f && longest <= 1;
    }

    static boolean rootedPaleFlag(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            int x,
            int end,
            boolean upward) {
        if (!CurvedFlagEvidence.hasCurvedFlag(labels, gray, width, height, head, gap, x, end, upward, true))
            return false;
        int direction = upward ? 1 : -1, rows = 0, span = Math.max(3, Math.round(gap * .3f));
        int threshold =
                BeamInkThreshold.at(
                        gray,
                        width,
                        height,
                        x,
                        Math.max(0, end - Math.round(gap)),
                        Math.min(height - 1, end + Math.round(gap)),
                        gap);
        if (threshold == 165) threshold = 205;
        if (x < 0 || x + span >= width) return false;
        for (int d = 0; d <= Math.round(gap * 1.15f); d++) {
            int y = end + direction * d;
            if (y < 0 || y >= height) continue;
            if (FlagRootStaffRule.matches(gray, width, height, y, x, gap, threshold)) continue;
            int ink = 0;
            for (int xx = x; xx <= x + span; xx++)
                if ((gray[y * width + xx] & 255) < threshold) ink++;
            if (ink >= (span + 1) * .85f) rows++;
        }
        return rows >= Math.max(2, Math.round(gap * .16f))
                && FlagRootStaffRule.independentHook(gray, labels, width, height, x, end, upward, gap, threshold);
    }

    /**
     * A slightly leaning stem can leave every fixed column before its flag root. Follow only
     * connected ink in a narrow corridor, and require the existing returning-hook proof at the
     * recovered endpoint before changing the trace.
     */
    static int[] stemToReturningFlag(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            int[] stem) {
        if (stem == null
                || gray == null
                || hasCurvedFlag(
                        labels, gray, width, height, head, gap, stem[0], stem[1], stem[2] < 0))
            return stem;
        // A continuation must contrast with local paper before it can join a hook.
        int threshold =
                BeamInkThreshold.at(
                                gray,
                                width,
                                height,
                                stem[0],
                                Math.round(head.centerY() - gap * 5),
                                Math.round(head.centerY() + gap * 5),
                                gap)
                        + 5;
        int radius = Math.max(1, Math.round(gap * .22f)), x = stem[0], end = stem[1];
        for (int distance = 1; distance <= Math.round(gap * 1.8f); distance++) {
            int y = stem[1] + stem[2] * distance;
            if (y < 0 || y >= height || Math.abs(y - head.centerY()) > gap * 5) break;
            int next = -1;
            for (int offset : new int[] {0, -1, 1}) {
                int candidate = x + offset;
                if (candidate < 1
                        || candidate >= width - 1
                        || Math.abs(candidate - stem[0]) > radius) continue;
                if ((gray[y * width + candidate] & 255) < threshold
                        && ((gray[y * width + candidate - 1] & 255) < threshold + 35
                                || (gray[y * width + candidate + 1] & 255) < threshold + 35)) {
                    next = candidate;
                    break;
                }
            }
            if (next < 0) break;
            x = next;
            end = y;
        }
        if (Math.abs(end - stem[1]) < gap * .5f) return stem;
        return hasCurvedFlag(labels, gray, width, height, head, gap, x, end, stem[2] < 0)
                ? new int[] {x, end, stem[2]}
                : stem;
    }

    static int[] attachedRawStem(
            byte[] gray, int width, int height, Component head, float gap) {
        return attachedRawStem(gray, width, height, head, gap, Math.max(1, Math.round(gap * .16f)));
    }

    static int[] attachedRawStem(
            byte[] gray, int width, int height, Component head, float gap, int maxBlank) {
        return attachedRawStem(gray, width, height, head, gap, maxBlank, 170);
    }

    static int[] attachedRawStem(
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            int maxBlank,
            int inkThreshold) {
        return attachedRawStem(gray, width, height, head, gap, maxBlank, inkThreshold, 9);
    }

    static int[] attachedRawStem(
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            int maxBlank,
            int inkThreshold,
            int maxStemGaps) {
        return attachedRawStem(
                gray, width, height, head, gap, maxBlank, inkThreshold, maxStemGaps, null);
    }

    static int[] attachedRawStem(
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            int maxBlank,
            int inkThreshold,
            int maxStemGaps,
            int[] restBand) {
        return attachedRawStem(gray, width, height, head, gap, maxBlank, inkThreshold, maxStemGaps,
                restBand, 2.3f);
    }

    static int[] attachedRawStem(
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            int maxBlank,
            int inkThreshold,
            int maxStemGaps,
            int[] restBand,
            float minimumLength) {
        if (gray == null) return null;
        // A photographed page can be darker than the fixed stem threshold.
        // Retain the pale-ink fallback on light paper; shaded paper must have
        // contrast against its local background before it can supply a shaft.
        int localInk =
                BeamInkThreshold.at(
                        gray, width, height, Math.round(head.centerX()), head.minY(), head.maxY(), gap);
        if (localInk < 185 - 32) inkThreshold = Math.min(inkThreshold, localInk + 15);
        int bestLength = 0;
        int bestX = 0, bestEnd = 0, bestDirection = 0;
        int centerY = Math.round(head.centerY());
        int edgeReach = Math.round(gap * .3f);
        int scanLength = Math.round(gap * maxStemGaps);
        int firstColumn = 1, lastColumn = width - 2;
        if (restBand != null) {
            int leftGuard = restBand[0] + restBand[4];
            int rightGuard = restBand[1] - restBand[4];
            if (leftGuard >= lastColumn || rightGuard <= firstColumn) return null;
            firstColumn = Math.max(firstColumn, leftGuard + 1);
            lastColumn = Math.min(lastColumn, rightGuard - 1);
            if (firstColumn > lastColumn) return null;
        }
        for (int direction = -1; direction <= 1; direction += 2) {
            int edge = direction < 0 ? head.maxX() : head.minX();
            int rows = rawStemRows(height, centerY, direction, scanLength);
            int maxLength = rows - 1;
            if (maxLength <= bestLength
                    || !rawStemClearsRest(restBand, centerY + direction * maxLength, direction))
                continue;
            for (int x = Math.max(firstColumn, edge - edgeReach);
                    bestLength < maxLength && x <= Math.min(lastColumn, edge + edgeReach);
                    x++) {
                int end = rawStemEnd(
                        gray, width, x, centerY, direction, rows, maxBlank, inkThreshold);
                int length = Math.abs(end - centerY);
                if (length > bestLength && rawStemClearsRest(restBand, end, direction)) {
                    bestLength = length;
                    bestX = x;
                    bestEnd = end;
                    bestDirection = direction;
                }
            }
        }
        // Touching seconds occupy opposite sides of their shared stem, so
        // the stem lies inside the fused head component rather than at its edge.
        if (bestLength < gap * minimumLength
                && head.maxX() - head.minX() + 1 >= gap * 1.8f
                && head.maxX() - head.minX() + 1 <= gap * 3.2f
                && head.maxY() - head.minY() + 1 >= gap * .95f
                && head.maxY() - head.minY() + 1 <= gap * 2.1f) {
            int directions = 0;
            int innerReach = Math.round(gap * .55f);
            for (int direction = -1; direction <= 1; direction += 2) {
                int rows = rawStemRows(height, centerY, direction, scanLength);
                if (rows <= 0) continue;
                int furthest = centerY + direction * (rows - 1);
                int possibleOutside = direction < 0 ? head.minY() - furthest : furthest - head.maxY();
                if (possibleOutside < gap * 2 || !rawStemClearsRest(restBand, furthest, direction))
                    continue;
                for (int x = Math.max(firstColumn, head.minX() + innerReach);
                        x <= Math.min(lastColumn, head.maxX() - innerReach);
                        x++) {
                    int end = rawStemEnd(
                            gray, width, x, centerY, direction, rows, maxBlank, inkThreshold);
                    int outside = direction < 0 ? head.minY() - end : end - head.maxY();
                    int length = Math.abs(end - centerY);
                    if (outside >= gap * 2 && rawStemClearsRest(restBand, end, direction)) {
                        // One interior shaft on each side makes the direction ambiguous.
                        directions |= direction < 0 ? 1 : 2;
                        if (directions == 3) return null;
                        if (length > bestLength) {
                            bestLength = length;
                            bestX = x;
                            bestEnd = end;
                            bestDirection = direction;
                        }
                    }
                }
            }
        }
        return bestDirection != 0 && bestLength >= gap * minimumLength
                ? new int[] {bestX, bestEnd, bestDirection} : null;
    }

    static int rawStemEnd(
            byte[] gray, int width, int x, int centerY,
            int direction, int rows, int maxBlank, int inkThreshold) {
        int end = centerY, blank = 0, step = direction * width;
        for (int d = 0, at = centerY * width + x; d < rows; d++, at += step) {
            if ((gray[at] & 255) < inkThreshold) {
                end = centerY + direction * d;
                blank = 0;
            } else if (++blank > maxBlank) break;
        }
        return end;
    }

    static int rawStemRows(int height, int centerY, int direction, int scanLength) {
        if (centerY < 0 || centerY >= height) return 0;
        return Math.min(scanLength, direction < 0 ? centerY + 1 : height - centerY);
    }

    private static boolean rawStemClearsRest(int[] band, int end, int direction) {
        return band == null || (direction < 0 ? end < band[2] : end > band[3]);
    }

    static boolean slopingStackStem(byte[] raw, byte[] gray, int w, int h,
            float x, float y, float mx, float my, float lx, float ly, float gap) {
        if (my - y < .85f * gap || ly - my < .85f * gap || Math.abs(lx - x) < .25f * gap
                || Math.abs(mx - x - (lx - x) * (my - y) / (ly - y)) > .16f * gap) return false;
        return sharedSlopingStem(raw, gray, w, h, x, y, lx, ly, gap)
                && sharedSlopingStem(raw, gray, w, h, x, y, mx, my, gap);
    }

    static boolean sharedSlopingStem(byte[] raw, byte[] gray, int w, int h,
            float x, float y, float lowerX, float lowerY, float gap) {
        if (raw == null || gray == null || raw == gray || raw.length != (long) w * h || gray.length != raw.length
                || !(gap >= 8 && gap <= 32 && x >= gap && x < w - gap && lowerX >= gap && lowerX < w - gap
                    && lowerY > y && y >= 2 * gap && lowerY < h)) return false;
        if (PrintedStemDirection.detect(gray, w, h, lowerX, lowerY, gap) < 0
                || PrintedStemDirection.detect(raw, w, h, lowerX, lowerY, gap) < 0) return false;
        float tilt = (x - lowerX) / (lowerY - y);
        if (Math.abs(tilt) > .25f || lowerDyadShaft(raw, w, h, lowerX, lowerY, gap, tilt)
                || lowerDyadShaft(gray, w, h, lowerX, lowerY, gap, tilt)) return false;
        for (int i = -1; i <= 1; i++) {
            float slope = tilt + i * .04f;
            if (PrintedPitchSteps.slopedUpstem(raw, gray, w, h, x, y, lowerX, lowerY, gap, slope)) return true;
        }
        return false;
    }

    // The ordinary direction detector returns unknown if shafts extend
    // both ways. Check the opposite edge along the observed normal too.
    static boolean lowerDyadShaft(byte[] ink, int w, int h, float x, float y, float gap, float tilt) {
        int first = Math.round(y + .45f * gap), last = Math.round(y + 1.9f * gap);
        if (last >= h) return true;
        for (int dx = Math.round(.42f * gap); dx <= .8f * gap; dx++) {
            int hits = 0;
            for (int row = first; row <= last; row++) {
                int col = Math.round(x - dx - (row - y) * tilt);
                if (col <= 0 || col >= w - 1) return true;
                int p = row * w + col;
                int dark = Math.min(ink[p] & 255, Math.min(ink[p - 1] & 255, ink[p + 1] & 255));
                int flank = Math.min(col, Math.round(.55f * gap));
                for (int d = 3; d <= flank; d++) {
                    if ((ink[p - d] & 255) - dark < 26) continue;
                    hits++;
                    break;
                }
            }
            if (hits >= (last - first + 1) * .65f) return true;
        }
        return false;
    }

    // A tie through the returning flag can look like an additional beam on
    // the upper head. Look for an open flag interior on the shared shaft.
    private static void repeatedFlagDyad(List<DetectedNote> notes, List<Integer> lane,
            Map<Component,Integer> cuts, byte[] prepared, byte[] raw, int w, int h) {
        if (lane.size() != 4) return;
        var order = new ArrayList<>(lane);
        order.sort(Comparator.comparingDouble(i -> notes.get(i).head().centerX()));
        for (int k : new int[]{0, 2}) {
            if (notes.get(order.get(k)).head().centerY() > notes.get(order.get(k + 1)).head().centerY())
                java.util.Collections.swap(order, k, k + 1);
        }
        var a = notes.get(order.get(0));
        var b = notes.get(order.get(1));
        var c = notes.get(order.get(2));
        var d = notes.get(order.get(3));
        float gap = a.staffGap();
        // When the row estimate disagrees with two equal printed intervals,
        // let the continuous shafts and crossed cuts verify the local scale.
        if (a.event().beamCount()==1 && b.event().beamCount()==1 && c.event().beamCount()==0
                && d.event().beamCount()==0 && a.event().staffStep()==c.event().staffStep()
                && b.event().staffStep()==d.event().staffStep() && !cuts.containsKey(a.head())
                && !cuts.containsKey(b.head()) && Integer.valueOf(1).equals(cuts.get(c.head()))
                && Integer.valueOf(1).equals(cuts.get(d.head()))) {
            int steps=a.event().staffStep()-b.event().staffStep();
            if (steps<3 || steps>6) return;
            float left=2*(b.head().centerY()-a.head().centerY())/steps;
            float right=2*(d.head().centerY()-c.head().centerY())/steps;
            float g=(left+right)*.5f;
            if (g<8 || g>28 || Math.abs(left-right)>.08f*g
                    || c.head().centerX()-a.head().centerX()<2*g) return;
            for (int k : order) {
                var event=notes.get(k).event();
                if (event.staffCount()!=1 || !plainStemMember(event)) return;
            }
            var tail=fittedDyadShaft(prepared,raw,w,h,c.head(),d.head(),g,32);
            if (tail==null || !StemSlashEvidence.obliqueDyadCuts(prepared,raw,w,h,tail.x(),tail.lean(),
                    Math.round(c.head().centerY()-3.25f*g),g)
                    || fittedDyadShaft(prepared,raw,w,h,a.head(),b.head(),g,32)==null) return;
            for (int k=0;k<4;k++) {
                var n=notes.get(order.get(k));
                var event=n.event().withStemDirection(1)
                        .withPositionInMeasure((k<2 ? a : c).event().positionInMeasure());
                notes.set(order.get(k),new DetectedNote(event,n.head(),g));
            }
            return;
        }

        // Three staff intersections can appear as three short beams on
        // a single flag. Require its open interior and the same two ledger
        // pitches as the independently measured stroke chord.
        if (a.event().beamCount() == 3 && b.event().beamCount() == 3 && gap >= 9 && gap <= 30
                && a.event().staffStep()==c.event().staffStep() && d.event().staffStep() <= -3
                && b.event().staffStep() >= -2 && c.head().centerX()-a.head().centerX() > gap*1.9f
                && Integer.valueOf(1).equals(cuts.get(c.head())) && Integer.valueOf(1).equals(cuts.get(d.head()))
                && !cuts.containsKey(a.head()) && !cuts.containsKey(b.head())
                && a.event().staffCount()==1 && b.event().staffCount()==1 && c.event().staffCount()==1 && d.event().staffCount()==1
                && plainStemMember(a.event()) && plainStemMember(b.event()) && plainStemMember(c.event()) && plainStemMember(d.event())
                && printedLedgerPartner(a,b,prepared,raw,w,h)==d.event().staffStep()
                && printedLedgerPartner(c,d,prepared,raw,w,h)==d.event().staffStep()) {
            // Measure local scale from the confirmed ledger interval. The row
            // average drifts under perspective, clipping the start of the hook.
            float local = 2 * (b.head().centerY()-a.head().centerY()) / (a.event().staffStep()-d.event().staffStep());
            if (Math.abs(local-gap) > .12f*gap) return;
            gap = local;
            var shaft=fittedDyadShaft(prepared,raw,w,h,a.head(),b.head(),gap,32);
            int[] tip=attachedRawStem(prepared,w,h,a.head(),gap,1);
            if (shaft==null || tip==null || tip[2]!=-1 || Math.abs(shaft.x()-tip[0])>.22f*gap
                    || a.head().centerY()-tip[1] < 3*gap || a.head().centerY()-tip[1] > 4.3f*gap) return;
            for (var image : new byte[][]{prepared,raw})
                if (!openFlagInterior(image,w,h,a.head(),tip[0],gap)
                        || !ChordAccidentalEvidence.openingHook(image,w,h,tip[0],shaft.x(),tip[1],Math.round(a.head().centerY()),gap)) return;
            notes.set(order.get(0), new DetectedNote(a.event().withBeamAndStem(1,1,0),a.head(),gap));
            var base=b.event().withBeamAndStem(1,1,0).withStaffStep(d.event().staffStep())
                    .withPositionInMeasure(a.event().positionInMeasure());
            notes.set(order.get(1), new DetectedNote(base,b.head(),b.staffGap()));
            return;
        }
        if (gap < 8 || gap > 40 || a.event().beamCount() != 2 || b.event().beamCount() != 1
                || a.event().staffStep() != c.event().staffStep() || b.event().staffStep() != d.event().staffStep()
                || !Integer.valueOf(1).equals(cuts.get(c.head())) || !Integer.valueOf(1).equals(cuts.get(d.head()))
                || cuts.containsKey(a.head()) || cuts.containsKey(b.head())
                || c.head().centerX() - a.head().centerX() < gap * 1.9f) return;
        for (int k : order) {
            var event = notes.get(k).event();
            if (event.staffCount() != 1 || !plainStemMember(event)) return;
        }
        for (int k : new int[]{0, 2}) {
            var top = notes.get(order.get(k)).head();
            var base = notes.get(order.get(k + 1)).head();
            if (Math.abs(base.centerX() - top.centerX()) > gap * .25f
                    || base.centerY() - top.centerY() < gap * 1.4f || base.centerY() - top.centerY() > gap * 3) return;
            int[] tip = attachedRawStem(prepared, w, h, top, gap, 1);
            int[] stem = attachedRawStem(raw, w, h, base, gap, 1);
            if (tip == null || stem == null || tip[2] != -1 || stem[2] != -1
                    || Math.abs(tip[0] - stem[0]) > .32f * gap || top.centerY() - stem[1] < gap
                    || !shaftBetween(prepared, w, h, top, base, tip[0], gap)
                    || !shaftBetween(raw, w, h, top, base, tip[0], gap)) return;
            if (k == 0) {
                int[] up = attachedRawStem(raw, w, h, top, gap, 1);
                if (up == null || up[2] != -1 || Math.abs(up[0] - tip[0]) > gap * .2f
                        || !hasCurvedFlag(null, raw, w, h, top, gap, up[0], up[1], true)
                        || !openFlagInterior(prepared, w, h, top, tip[0], gap)
                        || !openFlagInterior(raw, w, h, top, tip[0], gap)) return;
            }
        }
        notes.set(order.get(0), new DetectedNote(a.event().withBeamAndStem(1, 1, 0), a.head(), gap));
        notes.set(order.get(1), new DetectedNote(b.event().withPositionInMeasure(a.event().positionInMeasure()), b.head(), b.staffGap()));
        notes.set(order.get(3), new DetectedNote(d.event().withPositionInMeasure(c.event().positionInMeasure()), d.head(), d.staffGap()));
    }

    private static boolean openFlagInterior(byte[] ink, int w, int h, Component top, int x, float gap) {
        int start = Math.round(top.centerY() - gap * 2.65f), end = Math.round(top.centerY() - gap * 1.5f);
        if (start < 0 || end >= h || x < 0 || x + 1.7f * gap >= w) return false;
        int open = 0;
        for (int y = start; y <= end; y++) {
            int i = y * w + x;
            int first = Math.round(.16f * gap), last = Math.round(.95f * gap);
            int white = 0;
            for (int u = first; u <= last; u++) {
                if ((ink[i + u] & 255) >= 158) white++;
                else if (white >= gap * .24f && u >= gap * .45f
                        && Math.min(ink[i + u + 1] & 255, ink[i + u + 2] & 255) < 115
                        && (ink[i + Math.round(1.55f * gap)] & 255) >= 150) {
                    open++;
                    break;
                } else white = 0;
            }
        }
        return open >= Math.round(gap * .25f);
    }

    // A partially erased shaft can leave its low member looking like an
    // independent quarter. Resolve the attack before searching for silence.
    private record BentThird(int high, int low, int centerStep, float gap, DyadShaft stem) {}

    // Perspective can move two heads on one shaft beyond the onset
    // tolerance in a narrow bar. Retain the physical centres for later
    // optical tests, but use the upper attack after proving that shaft.
    static void alignInclinedShafts(List<DetectedNote> notes, Map<Component,Component> separate,
            byte[] labels, byte[] ink, byte[] raw, int w, int h) {
        if (ink == raw || !sameRaster(ink,raw) || !sameRaster(labels,ink) || ink.length != (long)w*h) return;
        for (int i=0; i+1<notes.size(); i++) {
            var a = notes.get(i);
            var b = notes.get(i+1);
            float delta = b.event().positionInMeasure()-a.event().positionInMeasure();
            if (delta <= ScoreNoteTiming.SAME_ONSET_POSITION || delta > .035f
                    || a.event().measureIndex() != b.event().measureIndex()
                    || a.event().staffCount() != 1 || b.event().staffCount() != 1
                    || !plainStemMember(a.event()) || !plainStemMember(b.event())
                    || a.event().beamCount() != b.event().beamCount()
                    || a.event().unbeamedDurationBeats() != b.event().unbeamedDurationBeats()
                    || a.event().boundaryTies() != 0 || b.event().boundaryTies() != 0
                    || separate != null && (separate.containsKey(a.head()) || separate.containsKey(b.head()))) continue;
            var upper = a.head().centerY() < b.head().centerY() ? a : b;
            var lower = upper == a ? b : a;
            var top = upper.head();
            var low = lower.head();
            int steps = upper.event().staffStep() - lower.event().staffStep();
            if (steps < 2 || steps > 5) continue;
            float rise = low.centerY()-top.centerY(), gap = 2*rise/steps;
            float skew = top.centerX()-low.centerX();
            if (gap < 9 || gap > 26 || Math.abs(skew) > .3f*gap || Math.abs(skew) < .1f*gap
                    || Math.abs(top.maxX()-top.minX()+1-1.4f*gap) > .28f*gap
                    || Math.abs(low.maxX()-low.minX()+1-1.4f*gap) > .28f*gap
                    || top.area() < .55f*gap*gap || low.area() < .55f*gap*gap
                    || i > 0 && notes.get(i-1).event().measureIndex() == a.event().measureIndex()
                        && a.head().centerX() - notes.get(i-1).head().centerX() < .75f*gap
                    || i+2 < notes.size() && notes.get(i+2).event().measureIndex() == b.event().measureIndex()
                        && notes.get(i+2).head().centerX() - b.head().centerX() < .75f*gap
                    || UpperLedgerChains.attachedStemReach(labels,w,h,low,gap,false) >= .5f*gap) continue;
            int cuts = NoteOrnament.tremoloBeams(upper.event().articulations());
            if (cuts != NoteOrnament.tremoloBeams(lower.event().articulations())
                    || (cuts == 0 ? upper.event().beamCount() < 1 || upper.event().beamCount() > 2
                            || UpperLedgerChains.attachedStemReach(labels,w,h,top,gap,true) < gap
                            : upper.event().beamCount() != 0 || cuts != 2)) continue;
            var shaft = FlaggedDyadRails.fittedDyadShaft(ink,raw,w,h,top,low,gap,32,3f);
            if (shaft == null || Math.abs(shaft.lean()) < .05f || Math.abs(skew-shaft.lean()*rise) > .08f*gap)
                continue;
            notes.set(upper == a ? i+1 : i, new DetectedNote(
                    lower.event().withPositionInMeasure(upper.event().positionInMeasure()),low,lower.staffGap()));
            i++;
        }
    }

    // A skewed cut through one chord mask can put its two centroids on
    // different attack columns. Resolve their common shaft and pitch frame
    // while the physical parent and both printed planes are still available.
    static void alignBentThirds(List<DetectedNote> notes, Map<Component,Integer> cuts,
            byte[] gray, byte[] raw, int w, int h, List<Staff> staffs,
            Map<Component,List<Component>> splits) {
        carryUpstemRhythm(notes, cuts, gray, raw, w, h);
        if (cuts.isEmpty() || gray == raw || !sameRaster(gray, raw)) return;
        var affected = new java.util.HashSet<Integer>();
        for (var note : notes) if (cuts.containsKey(note.head()) && note.event().staffCount() == 1)
            affected.add(note.event().measureIndex());
        if (affected.isEmpty()) return;
        var index = new IdentityHashMap<Component,Integer>();
        for (int i=0; i<notes.size(); i++) {
            var n = notes.get(i);
            if (n.event().staffCount() == 1 && n.head().centerX() > w*.5f && affected.contains(n.event().measureIndex())) index.put(n.head(), i);
        }
        var groups = new HashMap<Integer,List<BentThird>>();
        for (var entry : splits.entrySet()) {
            var parts = entry.getValue();
            if (parts.size() != 2) continue;
            Integer a = index.get(parts.get(0)), b = index.get(parts.get(1));
            if (a == null || b == null) continue;
            var up = notes.get(a);
            var lo = notes.get(b);
            if (up.head().centerY() > lo.head().centerY()) {
                var swap = a; a = b; b = swap; up = notes.get(a); lo = notes.get(b);
            }
            if (up.event().measureIndex() != lo.event().measureIndex()
                    || !plainStemMember(up.event()) || !plainStemMember(lo.event())) continue;
            var p = entry.getKey();
            int height = p.maxY()-p.minY()+1, width = p.maxX()-p.minX()+1;
            if (height < 18 || height > 65 || p.area() < .60f*height*width) continue;
            float mid = (p.minY()+p.maxY())*.5f;
            for (var staff : staffs) {
                if (staff.count != 1 || staff.printedPhase || staff.clipped != null
                        || staff.pitchTrack != null && staff.pitchTrack.verified()
                        || Math.abs(staff.pitchBottom-mid) > 12*staff.pitchGap) continue;
                if (staff.curl == null) staff.curl = new StaffLocalRules.Curl(gray, raw, w, h,
                        staff.pitchBottom, staff.pitchGap, staff.pitchSlope);
                var phase = staff.curl.displaced(p.centerX(), staff.pitchBottom, staff.pitchGap, staff.pitchSlope);
                if (phase == null) continue;
                float gap = phase[1], slot = (phase[0]-mid)*2/gap;
                if (staff.verifiedSuffix != null && (up.event().staffStep() != Math.round(slot) + 1
                        || lo.event().staffStep() != Math.round(slot) - 1)) continue;
                float rise = lo.head().centerY()-up.head().centerY();
                if (height < 1.86f*gap || height > 2.45f*gap || width < 1.14f*gap || width > 1.85f*gap
                        || slot < .65f || slot > 7.35f || Math.abs(slot-Math.round(slot)) > .36f
                        || rise < .82f*gap || rise > 1.25f*gap
                        || Math.abs(up.head().centerX()-lo.head().centerX()) > .34f*gap) continue;
                var shaft = FlaggedDyadRails.fittedDyadShaft(gray,raw,w,h,up.head(),lo.head(),gap,32,3f);
                if (shaft == null) shaft = FlaggedDyadRails.fittedDyadShaft(gray,raw,w,h,up.head(),lo.head(),gap,32,2.75f);
                if (shaft == null) continue;
                groups.computeIfAbsent(up.event().measureIndex(), k -> new ArrayList<>())
                        .add(new BentThird(a,b,Math.round(slot),gap,shaft));
                break;
            }
        }
        for (var lane : groups.values()) {
            lane.sort(Comparator.comparingInt(a -> a.stem.x()));
            for (int i=1; i+1<lane.size(); i++) {
                var a = lane.get(i-1); var b = lane.get(i);
                var u = notes.get(a.high); var v = notes.get(b.high);
                float gap = (a.gap+b.gap)*.5f;
                if (a.centerStep != b.centerStep || Math.abs(a.gap-b.gap) > .1f*gap
                        || Math.abs(a.stem.lean()-b.stem.lean()) > .1f
                        || u.event().beamCount() < 1 || v.event().beamCount() < 1
                        || !singleCurvedBand(gray,raw,w,h,a.stem.x(),b.stem.x(),u.head().centerY(),v.head().centerY(),gap)) continue;
                var c = lane.get(i+1);
                if (c.centerStep != b.centerStep || c.stem.x()-b.stem.x() >= 4*gap
                        || !cuts.containsKey(notes.get(c.high).head()) || !cuts.containsKey(notes.get(c.low).head()))
                    continue;
                alignThird(notes,a,1);
                alignThird(notes,b,1);
                alignThird(notes,c,0);
            }
        }
    }

    private static void alignThird(List<DetectedNote> notes, BentThird pair, int beams) {
        float x = (notes.get(pair.high).event().positionInMeasure()+notes.get(pair.low).event().positionInMeasure())*.5f;
        for (int index : new int[]{pair.high,pair.low}) {
            var old = notes.get(index);
            var value = old.event().withPositionInMeasure(x).withStaffStep(pair.centerStep+(index==pair.high ? 1 : -1));
            if (beams != 0) value=value.withBeamAndStem(beams,1,0);
            notes.set(index,new DetectedNote(value,old.head(),pair.gap));
        }
    }

    static boolean singleCurvedBand(byte[] gray, byte[] raw, int w, int h, int x1, int x2,
            float y1, float y2, float gap) {
        if (x2-x1 < 1.8f*gap || x2-x1 > 4*gap || Math.abs(y2-y1) > .25f*(x2-x1)
                || x1 < 0 || x2 >= w || Math.min(y1,y2) < 4.2f*gap || Math.max(y1,y2) >= h) return false;
        float primary = oneRail(gray, w, x1, x2, y1, y2, gap);
        return primary > 0 && Math.abs(primary-oneRail(raw, w, x1, x2, y1, y2, gap)) <= .2f*gap;
    }

    private static float oneRail(byte[] plane, int w, int x1, int x2, float y1, float y2, float gap) {
        return oneRail(plane,w,x1,x2,y1,y2,gap,false);
    }

    static float oneRail(byte[] plane, int w, int x1, int x2, float y1, float y2, float gap, boolean below) {
        int inset = Math.round(.27f*gap), length = x2-x1+1-2*inset;
        int run=0;
        float band=0;
        for (int dy=Math.round(4*gap); dy>=Math.round(1.3f*gap); dy--) {
            int dark=0;
            for (int x=x1+inset; x<=x2-inset; x++) {
                int y=Math.round(y1+(y2-y1)*(x-x1)/(x2-x1))+(below ? dy : -dy);
                int k=y*w+x;
                if ((plane[k]&255)<125) dark++;
            }
            if (dark >= .88f*length) run++;
            else {
                if (run >= .31f*gap) {
                    float center=dy+(run+1)*.5f;
                    if (band > 0 || center < 2.45f*gap || center > 3.5f*gap || run > .82f*gap) return 0;
                    band=center;
                }
                run=0;
            }
        }
        return run < .31f*gap ? band : 0;
    }

    // The lower head can be leased to an adjacent system even though
    // both images show its shaft continuing down from this staff.
    private static int printedLedgerPartner(DetectedNote top, DetectedNote lower,
            byte[] ink, byte[] raw, int w, int h) {
        float gap = top.staffGap();
        int step = top.event().staffStep();
        if (step < 0 || step > 1 || gap < 9 || gap > 30
                || Math.abs(top.head().centerX()-lower.head().centerX()) > .28f*gap) return 0;
        float hint=top.head().centerY()+step*gap*.5f;
        var a=PrintedDirectionStaff.printedRules(ink,w,h,top.head().centerX(),hint,gap);
        if (a == null || Math.abs(a[0]-hint) > .3f*gap) return 0;
        var b=PrintedDirectionStaff.printedRules(raw,w,h,top.head().centerX(),hint,gap);
        // A perspective-compressed row can clip the raw bottom rule. Seed a
        // second search from the shaft interval, but still require both sets
        // of measured rules and the ledger wings on both images.
        boolean clipped = b == null;
        if (clipped) {
            float rise = lower.head().centerY() - top.head().centerY();
            int interval = Math.round(2 * rise / a[1]);
            if (interval < 3 || interval > 6) return 0;
            float local = 2 * rise / interval;
            if (Math.abs(local-gap) > .15f*gap) return 0;
            b = PrintedDirectionStaff.printedRules(raw,w,h,top.head().centerX(),hint,local);
        }
        if (b == null || Math.abs(a[0]-b[0]) > .18f*gap || Math.abs(a[1]-b[1]) > .06f*gap) return 0;
        float floor=(a[0]+b[0])*.5f, space=(a[1]+b[1])*.5f;
        float slot=2*(floor-lower.head().centerY())/space;
        int pitch=Math.round(slot);
        float relative = step + 2*(top.head().centerY()-lower.head().centerY())/space;
        if (clipped && Math.abs(relative-Math.round(relative)) < .38f && Math.abs(slot-Math.round(relative)) <= .62f
                && Math.abs(slot-pitch) > .4f) {
            pitch = Math.round(relative);
            slot = relative;
        }
        if (pitch < -5 || pitch > -3 || Math.abs(slot-pitch) > .45f
                || !RegionalPitchFrames.provedMeasuredLedgerStep(raw,ink,w,h,lower.head(),floor,space,pitch)) return 0;
        return pitch;
    }

    private static void alignMeasuredDyad(List<DetectedNote> notes, List<Integer> lane,
            Map<Component,Integer> cuts, byte[] ink, byte[] raw, int w, int h) {
        for (int i : lane) {
            var up = notes.get(i);
            float gap = up.staffGap();
            if (!Integer.valueOf(1).equals(cuts.get(up.head())) || up.event().staffCount()!=1
                    || gap < 8 || gap > 32 || !plainStemMember(up.event())) continue;
            for (int j : lane) {
                var lo = notes.get(j);
                float rise=lo.head().centerY()-up.head().centerY();
                float skew=Math.abs(up.head().centerX()-lo.head().centerX());
                if (rise < 1.35f*gap || rise > 3.1f*gap || skew > .38f*gap
                        || !Integer.valueOf(1).equals(cuts.get(lo.head())) || !plainStemMember(lo.event())
                        || lo.event().staffCount()!=1 || fittedDyadShaft(ink,raw,w,h,up.head(),lo.head(),gap,32)==null)
                    continue;
                var value=lo.event();
                if (skew > .12f*gap) value=value.withPositionInMeasure(up.event().positionInMeasure());
                if (value.staffStep() >= -2 && up.event().staffStep()-value.staffStep() <= 2) {
                    int pitch=printedLedgerPartner(up,lo,ink,raw,w,h);
                    if (pitch != 0) value=value.withStaffStep(pitch);
                }
                if (value != lo.event()) notes.set(j,new DetectedNote(value,lo.head(),lo.staffGap()));
                break;
            }
        }
    }

    private static void carryUpstemRhythm(List<DetectedNote> notes, Map<Component,Integer> cuts,
            byte[] prepared, byte[] raw, int w, int h) {
        if (cuts.isEmpty() || !sameRaster(prepared, raw) || prepared == raw) return;
        var measures = new HashMap<Integer, List<Integer>>();
        for (var n : notes) if (Integer.valueOf(1).equals(cuts.get(n.head())))
            measures.computeIfAbsent(n.event().measureIndex(), key -> new ArrayList<>());
        for (int i = 0; i < notes.size(); i++) {
            var lane = measures.get(notes.get(i).event().measureIndex());
            if (lane != null) lane.add(i);
        }
        for (var lane : measures.values()) alignMeasuredDyad(notes, lane, cuts, prepared, raw, w, h);
        for (var lane : measures.values()) repeatedFlagDyad(notes, lane, cuts, prepared, raw, w, h);
        for (var lane : measures.values()) for (int i : lane) {
            var upper = notes.get(i);
            var a = upper.event();
            if (a.staffCount() != 1 || a.beamCount() < 1 || a.beamCount() > 2 || !plainStemMember(a)) continue;
            float gap = upper.staffGap();
            if (gap < 8 || gap > 40) continue;
            for (int j : lane) {
                var lower = notes.get(j);
                var b = lower.event();
                float dy = lower.head().centerY() - upper.head().centerY();
                float dx = Math.abs(upper.head().centerX() - lower.head().centerX());
                if (b.staffCount() != 1 || !plainStemMember(b) || cuts.containsKey(lower.head())
                        || dx > .45f * gap || dy < 1.4f * gap || dy > 2.9f * gap
                        || b.beamCount() != 0 && (b.beamCount() != a.beamCount() || dx <= .12f * gap)
                        || b.beamCount() == 0 && b.unbeamedDurationBeats() != 1) continue;
                int[] up = attachedRawStem(prepared, w, h, upper.head(), gap, 1);
                int[] shaft = attachedRawStem(raw, w, h, lower.head(), gap, 1);
                if (up == null || shaft == null || up[2] != -1 || shaft[2] != -1
                        || Math.abs(up[0] - shaft[0]) > .25f * gap
                        || upper.head().centerY() - shaft[1] < gap * 2
                        || !shaftBetween(prepared, w, h, upper.head(), lower.head(), up[0], gap)
                        || !shaftBetween(raw, w, h, upper.head(), lower.head(), up[0], gap)) continue;
                float pos = dx > .12f * gap ? a.positionInMeasure() : b.positionInMeasure();
                notes.set(j, new DetectedNote(b.withBeamAndStem(a.beamCount(), 1, 0)
                        .withPositionInMeasure(pos), lower.head(), lower.staffGap()));
            }
        }
    }

    static boolean openingDyadHook(byte[] prepared, byte[] raw, int w, int h,
            float x, float middle, float gap) {
        if (!(gap>=8 && gap<=28 && x>=gap && x+gap<w && middle>=1.5f*gap && middle+1.5f*gap<h)
                || raw==prepared || !sameRaster(prepared,raw) || raw.length!=(long)w*h) return false;
        int top=Math.round(middle-gap), base=Math.round(middle+gap);
        int left=Math.round(x-.55f*gap), right=Math.round(x+.55f*gap);
        int paper=0;
        for (int y=top;y<=base;y++)
            for (int i=left;i<=right;i++) paper=Math.max(paper,raw[y*w+i]&255);
        return paper>=125 && StaffRestSilhouette.descendingHook(prepared,w,left,right,top,base,gap,155)
                && StaffRestSilhouette.descendingHook(raw,w,left,right,top,base,gap,Math.min(155,Math.round(.63f*paper)));
    }

    // Restore only literal source-plane eighths. No timing deficit is used
    // to manufacture a rest or to choose its duration.
    static List<ScoreRestEvent> rawDyadEntrances(List<ScoreRestEvent> rests,
            List<DetectedNote> notes, Map<Component,Integer> cuts, List<MeasureRegion> bars,
            byte[] prepared, byte[] raw, int w, int h) {
        if (cuts.isEmpty() || !sameRaster(prepared, raw) || prepared == raw) return rests;
        var checked = new java.util.HashSet<Integer>();
        for (var owner : notes) {
            if (!Integer.valueOf(1).equals(cuts.get(owner.head())) || owner.event().staffCount() != 1) continue;
            int m = owner.event().measureIndex();
            if (m < 0 || m >= bars.size() || !checked.add(m)
                    || rests.stream().anyMatch(r -> r.measureIndex() == m)) continue;
            var first = notes.stream().filter(n -> n.event().measureIndex() == m)
                    .min(Comparator.comparingDouble(n -> n.event().positionInMeasure())).orElseThrow();
            if (first.event().beamCount() != 1 || !plainStemMember(first.event())) continue;
            var bar = bars.get(m);
            float gap = first.staffGap();
            float span = (bar.right() - bar.left()) * w;
            if (gap < 8 || gap > 40 || first.event().positionInMeasure() * span < 2.1f * gap
                    || (owner.event().positionInMeasure() - first.event().positionInMeasure()) * span < 1.5f * gap)
                continue;
            float hint = first.head().centerY() + first.event().staffStep() * gap * .5f;
            float x = bar.left() * w + gap;
            float[] frame = PrintedDirectionStaff.printedRules(raw, w, h, x, hint, gap);
            if (frame == null || Math.abs(frame[0] - hint) > .5f * gap) continue;
            float[] proof = PrintedDirectionStaff.printedRules(prepared, w, h, x, hint, gap);
            if (proof == null || Math.abs(proof[0] - frame[0]) > .2f * gap
                    || Math.abs(proof[1] - frame[1]) > .07f * gap) continue;
            var staff = new SixteenthRestDetector.Staff(frame[0] - 4 * frame[1], frame[0], frame[1], 0, 1);
            var found = SixteenthRestDetector.detect(raw, w, h, List.of(bar), List.of(staff), List.of());
            // Flags and slashes beyond the first onset can also resemble rests.
            // Only the unoccupied lead-in is eligible for source-plane recovery.
            ScoreRestEvent rest = null;
            for (var candidate : found) {
                if (candidate.positionInMeasure() >= first.event().positionInMeasure()) continue;
                if (rest != null) { rest = null; break; }
                rest = candidate;
            }
            if (rest == null && found.isEmpty() && first.event().positionInMeasure()*span>=2.45f*gap
                    && openingDyadHook(prepared,raw,w,h,x-.15f*gap,frame[0]-2*frame[1],frame[1]))
                rest=new ScoreRestEvent(m,.85f*gap/span,(frame[0]-2*frame[1])/h,2*frame[1]/h,0,1,.5);

            if (rest == null || rest.durationBeats() != .5 || rest.kind() != ScoreRestEvent.Kind.LITERAL
                    || (first.event().positionInMeasure() - rest.positionInMeasure()) * span < 1.55f * gap) continue;
            rests = new ArrayList<>(rests);
            rests.add(rest.withMeasureIndex(m));
        }
        return rests;
    }

    static boolean plainStemMember(ScoreNoteEvent e) {
        return e.kind() == ScoreNoteEvent.Kind.PITCHED && e.stemDirection() >= 0
                && e.augmentationDots() == 0 && !e.crossStaffBeam() && e.tupletDivisor() == 1
                && (e.articulations() & NoteOrnament.GRACE) == 0 && e.visualSize() == ScoreNoteEvent.VisualSize.FULL;
    }

    // The first shaft of a beam has no rail on its left. A tilted stem
    // can place the two heads in separate horizontal attack windows.
    static boolean inclinedBeamStart(DetectedNote first, DetectedNote second,
            byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        var up = first.head().centerY() < second.head().centerY() ? first : second;
        var low = up == first ? second : first;
        var a = up.event();
        var b = low.event();
        float gap = up.staffGap();
        int x = low.head().minX(), y = Math.round(low.head().centerY());
        if (a.staffCount() != 1 || a.beamCount() != 0 || b.beamCount() != 1
                || a.unbeamedDurationBeats() != 1 || a.stemDirection() > 0 || b.stemDirection() > 0
                || !BassDyadRecovery.regularDenseBeamHead(a) || !BassDyadRecovery.regularDenseBeamHead(b)
                || (a.articulations() & ~NoteArticulation.STACCATO) != 0 || b.articulations() != 0
                || a.boundaryTies() != 0 || b.boundaryTies() != 0
                || !(gap >= 9 && gap <= 26) || gray == raw || !sameRaster(gray, raw)
                || labels == null || labels.length != gray.length || labels.length != (long) w*h
                || x < 3*gap || x + 3*gap >= w || y + 6*gap >= h || up.head().centerY() < 2*gap
                || y - up.head().centerY() < 1.25f*gap || y - up.head().centerY() > 2.7f*gap
                || UpperLedgerChains.attachedStemReach(labels,w,h,up.head(),gap,true) > .5f*gap
                || !ChordAccidentalEvidence.tiltedSignShaft(gray,raw,w,low.head(),up.head(),gap)) return false;
        int radius = Math.round(.26f*gap), reach = Math.round(2*gap);
        int band = 0, end = 0, missing = 0;
        for (int row = y + Math.round(.65f*gap); row <= y + 5.5f*gap; row++) {
            int p = row*w+x;
            if (row >= y + 1.6f*gap) {
                int left = 0, right = 0;
                for (int off = radius + 1; off <= reach; off++) {
                    if (labels[p+off] == OmrMeasurePostProcessor.SYMBOL
                            && (gray[p+off]&255) < 145 && (raw[p+off]&255) < 145) right++;
                    if (labels[p-off] == OmrMeasurePostProcessor.SYMBOL
                            && (gray[p-off]&255) < 145 && (raw[p-off]&255) < 145) left++;
                }
                if (right >= .8f*(reach-radius)) {
                    if (left > radius || end != 0 || ++band > .9f*gap) return false;
                    continue;
                }
            }
            if (band > 0) {
                if (band < .3f*gap) return false;
                if (end == 0) end = row;
                if (row > end + gap) return true;
                continue;
            }
            boolean stem = false;
            for (int k = p-radius; k <= p+radius; k++)
                if (labels[k] == OmrMeasurePostProcessor.STEM_OR_REST
                        && (gray[k]&255) < 145 && (raw[k]&255) < 145) stem = true;
            if (stem) missing = 0;
            else if (++missing > .25f*gap) return false;
        }
        return false;
    }

    static boolean shaftBetween(byte[] ink, int w, int h, Component upper, Component lower, int x, float gap) {
        int y0 = Math.round(upper.centerY() + .48f * gap), y1 = Math.round(lower.centerY() - .48f * gap);
        int r = Math.round(gap * .24f);
        if (x < r + 1 || x + r + 1 >= w || y0 < 0 || y1 >= h) return false;
        int thin = 0;
        for (int y = y0; y <= y1; y++) {
            int p = y * w + x, dark = 0;
            for (int i = -r; i <= r; i++) if ((ink[p + i] & 255) < 171) dark++;
            if (dark == 0) return false;
            if (dark <= gap * .35f) thin++;
        }
        return thin >= Math.round(.22f * gap);
    }
}
