// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.MAX_HEAD_LEDGER_GAPS;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.NOTEHEAD;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.findBoundaries;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.thinHorizontalInk;

/** Follows printed staff rules and admits supported notes beyond the initial staff bounds. */
final class StaffEndpointInk {
    private StaffEndpointInk() {}

    static int[] rawStaffColumns(
            byte[] gray, int width, int height, int[] rows, float gap) {
        return rawStaffColumns(gray, width, height, rows, gap, 0f);
    }

    static int[] rawStaffColumns(
            byte[] gray, int width, int height, int[] rows, float gap, float slope) {
        return rawStaffColumns(gray, width, height, rows, gap, slope, null);
    }

    static int[] rawStaffColumns(
            byte[] gray,
            int width,
            int height,
            int[] rows,
            float gap,
            float slope,
            StaffPitchTrack track) {
        int[] columns = new int[width];
        int radius = Math.max(2, Math.round(gap * .30f));
        for (int x = 0; x < width; x++) {
            float[] physical = track == null ? null : track.at(x);
            for (int line = 0; line < 5; line++) {
                int printedRow =
                        physical == null
                                ? Math.round(rows[line] + slope * (x - width * .5f))
                                : Math.round(physical[0] - (4 - line) * physical[1]);
                if (thinHorizontalInk(gray, width, height, x, printedRow, radius, gap))
                    columns[x]++;
            }
        }
        return columns;
    }

    /** Recover a trimmed ending only when it excludes an actual detected head.
     * A decorative or courtesy-only tail must not create another timed measure. */
    static boolean clippedClosingHead(
            byte[] labels,
            int width,
            int height,
            int right,
            int end,
            int[] rows,
            float gap,
            float slope) {
        return clippedClosingHead(labels, width, height, right, end, rows[0], rows[4], gap, slope);
    }

    static boolean clippedClosingHead(
            byte[] labels, int width, int height, int right, int end,
            int staffTop, int staffBottom, float gap, float slope) {
        if (end <= right) return false;
        int left = Math.max(0, Math.round(right - gap * 2f));
        int shift = Math.round(slope * ((right + end) * .5f - width * .5f));
        int top = Math.max(0, Math.round(staffTop + shift - gap * MAX_HEAD_LEDGER_GAPS));
        int bottom = Math.min(height - 1, Math.round(staffBottom + shift + gap * MAX_HEAD_LEDGER_GAPS));
        int w = end - left + 1, h = bottom - top + 1;
        if (w <= 0 || h <= 0) return false;
        boolean[] seen = new boolean[w * h];
        int[] queue = new int[w * h];
        for (int i = 0; i < seen.length; i++) {
            if (seen[i] || labels[(top + i / w) * width + left + i % w] != NOTEHEAD) continue;
            int read = 0, size = 1, minX = w, maxX = 0, minY = h, maxY = 0;
            long sumX = 0;
            seen[i] = true;
            queue[0] = i;
            while (read < size) {
                int at = queue[read++], x = at % w, y = at / w;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                sumX += x;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx, ny = y + dy;
                        if (nx < 0 || nx >= w || ny < 0 || ny >= h) continue;
                        int next = ny * w + nx;
                        if (!seen[next] && labels[(top + ny) * width + left + nx] == NOTEHEAD) {
                            seen[next] = true;
                            queue[size++] = next;
                        }
                    }
            }
            float center = left + sumX / (float) size;
            int headWidth = maxX - minX + 1, headHeight = maxY - minY + 1;
            int inset = Math.max(1, Math.round(gap * .12f));
            if (size >= gap * gap * .14f
                    && headWidth >= gap * .35f
                    && headWidth <= gap * 2.5f
                    && headHeight >= gap * .25f
                    && headHeight <= gap * 1.6f
                    && left + maxX > right - inset
                    && center <= end - inset) return true;
        }
        return false;
    }

    static int contrastedClosingExtent(
            byte[] gray,
            int width,
            int height,
            int right,
            int[] rows,
            float gap,
            float slope,
            StaffPitchTrack track) {
        int last = right, missing = 0;
        int radius = Math.max(2, Math.round(gap * .30f)),
                flank = Math.max(2, Math.round(gap * .32f));
        for (int x = right + 1; x < width; x++) {
            int matched = 0;
            float[] frame = track == null ? null : track.at(x);
            for (int line = 0; line < 5; line++) {
                int row =
                        frame == null
                                ? Math.round(rows[line] + slope * (x - width * .5f))
                                : Math.round(frame[0] - (4 - line) * frame[1]);
                for (int y = Math.max(flank, row - radius);
                        y <= Math.min(height - flank - 1, row + radius);
                        y++) {
                    int ink = gray[y * width + x] & 255;
                    if (ink <= 225
                            && (gray[(y - flank) * width + x] & 255) >= ink + 20
                            && (gray[(y + flank) * width + x] & 255) >= ink + 20) {
                        matched++;
                        break;
                    }
                }
            }
            if (matched >= 4) {
                last = x;
                missing = 0;
            } else if (++missing > Math.max(2, Math.round(gap))) break;
        }
        return last;
    }

    /** A broad terminal stroke joins all five rails even when the two bars blur together. */
    record ClosingCap(int edge, float bottom, float gap) {}
    record ClosingRest(ClosingCap cap, float x, float y, float height) {
        boolean owns(float x, float y) {
            var gap = cap.gap();
            boolean restBody = Math.abs(x - this.x) <= gap * .78f && Math.abs(y - this.y) <= height * .55f;
            boolean closingStroke = x >= cap.edge() - gap * .95f && x <= cap.edge() + gap * .15f
                    && y >= cap.bottom() - gap * 4.3f && y <= cap.bottom() + gap * .35f;
            return restBody || closingStroke;
        }
    }

    static int closedRailCap(byte[] source, byte[] prepared, int width, int height,
            int right, float bottom, float gap) {
        var cap = closingCap(source, prepared, width, height, right, bottom, gap);
        return cap == null ? -1 : cap.edge();
    }

    static ClosingRest closingRest(byte[] source, byte[] prepared, int width, int height,
            int right, float bottom, float gap) {
        var cap = closingCap(source, prepared, width, height, right, bottom, gap);
        if (cap == null) return null;
        ClosingRest supported = null;
        int matches = 0, radius = Math.max(2, Math.round(gap * .28f));
        for (int delta = -radius; delta <= radius; delta++) {
            var local = new ClosingCap(cap.edge(), cap.bottom() + delta, gap);
            var tight = readClosingRest(source, width, height, local, 4.65f, 1.6f);
            var wide = readClosingRest(source, width, height, local, 5.2f, 1.25f);
            if (tight == null || wide == null || Math.abs(tight.x() - wide.x()) > gap * .16f
                    || Math.abs(tight.y() - wide.y()) > gap * .16f) continue;
            if (supported != null && (Math.abs(supported.x() - tight.x()) > gap * .16f
                    || Math.abs(supported.y() - tight.y()) > gap * .16f)) return null;
            supported = tight;
            matches++;
        }
        return matches >= 2 ? supported : null;
    }

    private static ClosingRest readClosingRest(byte[] source, int width, int height,
            ClosingCap cap, float leftReach, float rightReach) {
        float gap = cap.gap(), floor = cap.bottom();
        int left = Math.round(cap.edge() - leftReach * gap);
        int right = Math.round(cap.edge() - rightReach * gap);
        int top = Math.round(floor - 6 * gap), bottom = Math.round(floor + 2.6f * gap);
        if (left < 0 || top < 0 || bottom >= height || right >= width) return null;
        int columns = right - left, rows = bottom - top;
        byte[] crop = new byte[columns * rows];
        for (int y = 0; y < rows; y++)
            System.arraycopy(source, (top + y) * width + left, crop, y * columns, columns);
        var staff = new SixteenthRestDetector.Staff(floor - top - 4 * gap, floor - top, gap, 0, 1);
        var rests = SixteenthRestDetector.detect(crop, columns, rows,
                java.util.List.of(new MeasureRegion(0, 1, 0, 1)), java.util.List.of(staff), java.util.List.of());
        ClosingRest found = null;
        for (var rest : rests) {
            float x = left + rest.positionInMeasure() * columns;
            if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .5
                    || x < cap.edge() - 3.8f * gap || x > cap.edge() - 2.2f * gap) continue;
            if (found != null) return null;
            found = new ClosingRest(cap, x, top + rest.pageY() * rows, rest.pageHeight() * rows);
        }
        return found;
    }

    private static ClosingCap closingCap(byte[] source, byte[] prepared, int width, int height,
            int right, float bottom, float gap) {
        if (source == null || prepared == null || source == prepared
                || source.length != (long) width * height || prepared.length != source.length
                || !Float.isFinite(bottom) || !Float.isFinite(gap) || gap < 8 || gap > 26 || right < gap * 6 || right + gap * 3 >= width
                || bottom - gap * 5.7f < 0 || bottom + gap * 1.5f >= height) return null;
        int reach = Math.round(gap * 4), span = Math.round(gap * 4);
        int from = Math.round(right + gap * .8f), to = Math.min(width - Math.round(gap * 2) - 1, right + reach);
        int margin = Math.max(3, Math.round(gap * .45f));
        int inner = Math.max(2, Math.round(gap * .28f));
        for (int x = from; x <= to; x++) {
            int probe = Math.round(bottom - gap * 2.1f);
            if (!capInk(source, width, x, probe, margin, inner)
                    || !capInk(prepared, width, x, probe, margin, inner)) continue;
            for (int shift = -Math.round(gap * .75f); shift <= Math.round(gap * .25f); shift++) {
                int capBottom = Math.round(bottom) + shift, top = capBottom - span;
                if (!capStroke(source, width, x, top, capBottom, margin, inner)
                        || !capStroke(prepared, width, x, top, capBottom, margin, inner)) continue;
                if (shoulderRails(source, width, x, capBottom, gap, -1) != 5
                        || shoulderRails(prepared, width, x, capBottom, gap, -1) != 5
                        || shoulderRails(source, width, x, capBottom, gap, 1) >= 2
                        || shoulderRails(prepared, width, x, capBottom, gap, 1) >= 2) continue;
                int bridge = x - Math.round(gap * .8f);
                if (shoulderRails(source, width, bridge, capBottom, gap, -1) < 4
                        || shoulderRails(prepared, width, bridge, capBottom, gap, -1) < 4) continue;
                int first = right - Math.round(gap * .2f), last = x - Math.round(gap * 1.15f);
                for (int col = first; col <= last; col++) {
                    int slack = Math.max(2, Math.round(gap * .18f));
                    int low = Math.min(capBottom, Math.round(bottom)) - slack;
                    int high = Math.max(capBottom, Math.round(bottom)) + slack;
                    for (int phase = low; phase <= high; phase++) {
                        if (ClosedStaffBarPhase.provesClosingRule(source, width, height, col, phase, gap)
                                && ClosedStaffBarPhase.provesClosingRule(prepared, width, height, col, phase, gap))
                            return null;
                    }
                }
                return new ClosingCap(rightInkEdge(source, prepared, width, x, top, capBottom, margin, inner), capBottom, gap);
            }
        }
        return null;
    }

    private static boolean capInk(byte[] raster, int width, int x, int y, int margin, int inner) {
        int at = y * width + x;
        int ink = raster[at] & 255;
        return ink < 155 && (raster[at - inner] & 255) < 166
                && (raster[at + margin] & 255) >= ink + 30
                && (raster[at + 2 * margin] & 255) >= ink + 30;
    }

    private static boolean capStroke(byte[] raster, int width, int x, int top, int bottom,
            int margin, int inner) {
        int supported = 0;
        for (int y = top; y <= bottom; y++) if (capInk(raster, width, x, y, margin, inner)) supported++;
        if (supported < (bottom - top + 1) * .90f) return false;
        int outside = 0;
        for (int y : new int[] {top - margin, bottom + margin}) {
            for (int d = -inner; d < margin; d++)
                if (capInk(raster, width, x + d, y, margin, inner)) outside++;
        }
        return outside <= 1;
    }

    private static int shoulderRails(byte[] raster, int width, int x, int bottom, float gap, int direction) {
        int outer = Math.round(gap * (direction < 0 ? 2.25f : 1.8f)), inner = Math.round(gap * .85f);
        int flank = Math.max(2, Math.round(gap * .36f)), radius = Math.max(2, Math.round(gap * .22f));
        int rules = 0;
        for (int line = 0; line < 5; line++) {
            int support = 0;
            for (int distance = inner; distance <= outer; distance++) {
                int at = Math.round(bottom - line * gap) * width + x + direction * distance;
                for (int dy = -radius; dy <= radius; dy++) {
                    int p = at + dy * width, ink = raster[p] & 255;
                    if (ink < 170 && (raster[p - flank * width] & 255) >= ink + 18
                            && (raster[p + flank * width] & 255) >= ink + 18) {
                        support++;
                        break;
                    }
                }
            }
            if (support >= (outer - inner + 1) * .66f) rules++;
        }
        return rules;
    }

    private static int rightInkEdge(byte[] source, byte[] prepared, int width, int x,
            int top, int bottom, int margin, int inner) {
        int last = x;
        for (int edge = x + 1; edge < x + margin; edge++) {
            if (!capStroke(source, width, edge, top, bottom, margin, inner)
                    || !capStroke(prepared, width, edge, top, bottom, margin, inner)) break;
            last = edge;
        }
        return last;
    }

    /** Follow at least four printed rules, bridging short ink interruptions. */
    static int continuousPrintedRight(int[] columns, int right, float gap) {
        int last = right, missing = 0;
        for (int x = right + 1; x < columns.length; x++) {
            if (columns[x] >= 4) {
                last = x;
                missing = 0;
            } else if (++missing > Math.max(2, Math.round(gap))) break;
        }
        return last;
    }

    static int percentileColumn(int[] counts, int total, float percentile) {
        if (total <= 0) return percentile < 0.5f ? 0 : Math.max(0, counts.length - 1);
        int target = Math.max(1, Math.round(total * percentile)), accumulated = 0;
        for (int x = 0; x < counts.length; x++) {
            accumulated += counts[x];
            if (accumulated >= target) return x;
        }
        return counts.length - 1;
    }

    static boolean continuousStaffExtension(int[] columns, int left, int right) {
        int supported = 0;
        for (int x = left; x <= right; x++) if (columns[x] >= 4) supported++;
        return supported >= (right - left + 1) * .90f;
    }

    /** Recheck an existing closing edge with ordinary bar and attached-head guards. */
    static boolean verifiedClosingBoundary(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int edge,
            int[] rows,
            float gap,
            float slope,
            StaffPitchTrack track) {
        if (labels == null
                || gray == null
                || width < 1
                || height < 1
                || labels.length != (long) width * height
                || gray.length != labels.length
                || rows == null
                || rows.length != 5
                || !Float.isFinite(gap)
                || gap < 6
                || !Float.isFinite(slope)
                || edge < gap * 4
                || edge + gap * 4 >= width) return false;
        // A nearby false candidate can suppress a real closing bar through minimum
        // measure width. Center this independent check on the previously proved edge.
        var boundaries =
                findBoundaries(
                        labels,
                        gray,
                        width,
                        height,
                        rows,
                        gap,
                        Math.round(edge - gap * 4),
                        Math.round(edge + gap * 4),
                        slope,
                        track);
        for (int i = 1; i + 1 < boundaries.size(); i++)
            if (Math.abs(boundaries.get(i) - edge) <= 2) return true;
        return false;
    }

    static float[] localRules(
            byte[] gray, int width, int height, float x, float floor, float gap, int threshold) {
        int center = Math.round(x);
        int halfWidth = Math.round(gap * 2.7f);
        int flank = Math.round(gap * .27f);
        int range = Math.round(gap * .32f);
        int left = Math.max(0, center - halfWidth);
        int right = Math.min(width - 1, center + halfWidth);
        int[] rows = new int[5];
        for (int level = 0; level < 5; level++) {
            int expected = Math.round(floor - level * gap);
            int best = 0;
            for (int y = Math.max(0, expected - range); y <= Math.min(height - 1, expected + range); y++) {
                int hits = 0;
                int row = y * width;
                int above = y - flank, below = y + flank;
                boolean hasAbove = above >= 0 && above < height;
                boolean hasBelow = below >= 0 && below < height;
                int aboveRow = above * width, belowRow = below * width;
                for (int column = left; column <= right; column++) {
                    if ((gray[row + column] & 255) < threshold
                            && (!hasAbove || (gray[aboveRow + column] & 255) >= threshold)
                            && (!hasBelow || (gray[belowRow + column] & 255) >= threshold)) hits++;
                }
                if (hits > best) {
                    best = hits;
                    rows[level] = y;
                }
            }
            if (best < halfWidth * .53f) return null;
            if (level > 0 && Math.abs(rows[level - 1] - rows[level] - gap) > gap * .3f) return null;
        }
        float measuredGap = (rows[0] - rows[4]) / 4f;
        if (measuredGap < gap * .85f || measuredGap > gap * 1.15f) return null;
        return new float[]{rows[0], measuredGap};
    }

}
