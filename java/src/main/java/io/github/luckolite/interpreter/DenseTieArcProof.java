// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.DenseTieArcContinuity.StraightRows;

/** Continuity and gap limits for a qualified tie arc. */
final class DenseTieArcProof {
    private DenseTieArcProof() {}

    private static final float[] LONG_BOW_START = {0, .15f, .45f, .75f, .9f};
    private static final float[] LONG_BOW_END = {-.85f, -.55f, -.25f, 0};
    private static final float[] LONG_BOW_SHOULDER = {.45f, .6f, .75f, .9f, 1.05f};

    /** Both the bare curve and the ink crossing it must follow one smooth returning path. */
    static LongBowProfile findLongReturningBow(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            float startX, float startY, float endX, float endY, float gap) {
        int clearance = (int) Math.ceil(gap * 4);
        if (startX < 1 || endX >= width || Math.min(startY, endY) < clearance
                || Math.max(startY, endY) + clearance >= height) return null;
        var ink = new LongBowInk(labels, gray, raw, width, Math.max(2, Math.round(gap * .12f)),
                Math.max(4, Math.round(gap * .29f)));
        for (float start : LONG_BOW_START) {
            int left = Math.round(startX + gap * start);
            for (float end : LONG_BOW_END) {
                int right = Math.round(endX + gap * end);
                for (int side = -1; side <= 1; side += 2) {
                    for (float shoulder : LONG_BOW_SHOULDER) {
                        float first = startY + side * gap * shoulder;
                        for (float returnShoulder : LONG_BOW_SHOULDER) {
                            float last = endY + side * gap * returnShoulder;
                            if (Math.abs(first - last) > gap * .42f
                                    || ink.at(left + (right - left) / 40, Math.round(first)) == 0
                                            && ink.at(left + (right - left) / 40,
                                                    Math.round(first + side * gap * .24f)) == 0) continue;
                            for (int bend = 4; bend <= 16; bend++) {
                                var profile = new LongBowProfile(left, right, first, last,
                                        side * gap * bend * .145f);
                                if (longBowSamples(ink, profile) && longBowConnection(ink, profile))
                                    return profile;
                            }
                        }
                    }
                }
            }
        }
        return null;
    }

    record LongBowProfile(int left, int right, float start, float end, float bend) {
        int row(int x) {
            float t = (x - left) / (float) (right - left);
            return Math.round(start + (end - start) * t + bend * 4 * t * (1 - t));
        }
    }

    /** Mask only a narrow connected component whose center follows the already-owned bow. */
    static int maskOwnedBow(byte[] gray, byte[] masked, byte[] labels, int width,
            int first, int last, LongBowProfile profile, float gap) {
        int radius = Math.max(2, Math.round(gap * .16f));
        int reach = Math.max(5, Math.round(gap * .40f)), covered = 0;
        for (int x = first; x <= last; x++) {
            int y = profile.row(x);
            int match = Integer.MIN_VALUE;
            for (int offset = 0; offset <= radius; offset++) {
                if ((gray[(y - offset) * width + x] & 255) < 150) {
                    match = y - offset;
                    break;
                }
                if ((gray[(y + offset) * width + x] & 255) < 150) {
                    match = y + offset;
                    break;
                }
            }
            if (match == Integer.MIN_VALUE) continue;
            int top = match, bottom = match;
            while (top > y - reach && (gray[(top - 1) * width + x] & 255) < 178) top--;
            while (bottom < y + reach && (gray[(bottom + 1) * width + x] & 255) < 178) bottom++;
            if (top == y - reach || bottom == y + reach || bottom - top + 1 > gap * .5f) continue;
            for (int yy = top; yy <= bottom; yy++) {
                int pixel = yy * width + x;
                if (labels[pixel] != OmrMeasurePostProcessor.NOTEHEAD) masked[pixel] = (byte) 255;
            }
            covered++;
        }
        return covered;
    }

    /** In a shared-ink window, each shoulder must turn around the same visible crest. */
    static boolean detachedShortReturn(byte[] labels, byte[] ink, int width, int height,
            int near, int far, float y, float gap) {
        int clearance = Math.round(gap * 3);
        if (near - gap < 1 || far + gap >= width || y < clearance || y + clearance >= height)
            return false;
        for (int shoulder = 0; shoulder <= 2; shoulder++) {
            int left = near + 1 + Math.round(shoulder * gap * .07f);
            for (int end = 0; end <= 2; end++) {
                int right = far - 1 - Math.round(end * gap * .07f);
                if (right - left < gap * .45f) continue;
                for (int side = -1; side <= 1; side += 2)
                    for (int depth = 2; depth <= 8; depth++)
                        for (int bend = 2; bend <= 7; bend++) {
                            float margin = y + side * gap * depth * .13f;
                            var curve = new LongBowProfile(left, right, margin, margin,
                                    side * gap * bend * .12f);
                            if (shortReturnShoulders(labels, ink, width, height, curve, side, gap))
                                return true;
                        }
            }
        }
        return false;
    }

    private static boolean shortReturnShoulders(byte[] labels, byte[] ink, int width, int height,
            LongBowProfile curve, int side, float gap) {
        int radius = Math.max(1, Math.round(gap * .12f));
        int reach = Math.round(gap * .36f);
        float previous = Float.NaN, first = Float.NaN, crest = Float.NaN, last = Float.NaN;
        int seen = 0, start = 0, center = 0, end = 0, previousX = 0, firstX = 0;
        for (int x = curve.left; x <= curve.right; x++) {
            int expected = curve.row(x);
            float found = Float.NaN, distance = radius + 1;
            for (int yy = expected - radius; yy <= expected + radius; yy++) {
                int at = yy * width + x;
                if ((ink[at] & 255) >= 150 || labels[at] == OmrMeasurePostProcessor.NOTEHEAD) continue;
                float stroke = strokeCenter(ink, width, height, x, yy, 150, reach, gap * .50f);
                if (Float.isFinite(stroke) && Math.abs(stroke - expected) < distance) {
                    found = stroke;
                    distance = Math.abs(stroke - expected);
                }
            }
            if (!Float.isFinite(found)) continue;
            if (Float.isFinite(previous) && (x - previousX > Math.max(2, gap * .2f)
                    || Math.abs(found - previous) > (x - previousX) * 1.15f + .4f)) return false;
            if (seen == 0) firstX = x;
            previous = found;
            previousX = x;
            float t = (x - curve.left) / (float) (curve.right - curve.left);
            float row = side * found;
            if (t <= .22f) {
                first = start++ == 0 ? row : Math.max(first, row);
            } else if (t >= .78f) {
                last = end++ == 0 ? row : Math.max(last, row);
            } else if (t > .36f && t < .64f) {
                crest = center++ == 0 ? row : Math.max(crest, row);
            }
            seen++;
        }
        return start >= 2 && center >= 2 && end >= 2 && seen >= (curve.right - curve.left + 1) * .78f
                && firstX <= curve.left + radius && previousX >= curve.right - radius
                && crest - Math.max(first, last) >= gap * .12f;
    }

    private record LongBowInk(byte[] labels, byte[] gray, byte[] raw, int width, int radius, int flank) {
        int at(int x, int y) {
            int kind = 0;
            for (int dy = -radius; dy <= radius; dy++) {
                int pixel = (y + dy) * width + x;
                if ((gray[pixel] & 255) >= 150 || (raw[pixel] & 255) >= 150) continue;
                if (labels[pixel] != OmrMeasurePostProcessor.NOTEHEAD
                        && bothPaper(pixel - flank * width) && bothPaper(pixel + flank * width)) return 2;
                kind = 1;
            }
            return kind;
        }

        private boolean bothPaper(int pixel) {
            return (gray[pixel] & 255) >= 170 && (raw[pixel] & 255) >= 170;
        }
    }

    private static boolean longBowSamples(LongBowInk ink, LongBowProfile profile) {
        int visible = 0;
        for (int section = 0; section < 5; section++) {
            int total = 0, clear = 0;
            for (int sample = 0; sample < 8; sample++) {
                int x = profile.left + Math.round((profile.right - profile.left)
                        * (section * 8 + sample + .5f) / 40f);
                int sampleKind = ink.at(x, profile.row(x));
                if (sampleKind != 0) total++;
                if (sampleKind == 2) clear++;
            }
            if (total < 7 || clear < (section == 0 || section == 4 ? 4 : 2)) return false;
            visible += clear;
        }
        return visible >= 29;
    }

    private static boolean longBowConnection(LongBowInk ink, LongBowProfile profile) {
        int misses = 0, consecutive = 0;
        int span = profile.right - profile.left;
        // Ignore the last pixel or two of each tapered shoulder, but require the intervening ink.
        int guard = Math.max(3, Math.round(span * .025f));
        for (int x = profile.left + guard; x < profile.right - guard; x++) {
            if (ink.at(x, profile.row(x)) != 0) consecutive = 0;
            else if (++consecutive > 3 || ++misses > span * .035f) return false;
        }
        return true;
    }

    static boolean proved(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            float centerY,
            float gap,
            int side,
            float offset,
            float bend,
            boolean flat,
            int inkLimit,
            boolean contrast,
            StraightRows straightRows,
            int[] contrastOffsets) {
        if (left < 0
                || right >= width
                || right <= left
                || gap < 2
                || gray == null
                || labels == null
                || gray.length != (long) width * height
                || labels.length != gray.length) return false;
        int radius = Math.max(1, Math.round(gap * .1f));
        int top = Math.max(0, (int) Math.floor(centerY - gap * 3.3f - radius));
        int bottom = Math.min(height - 1, (int) Math.ceil(centerY + gap * 3.3f + radius));
        if (bottom < top) return false;
        int count = bottom - top + 1, rise = Math.max(1, (int) Math.ceil(gap * .1f) + 1);
        boolean[] densePrevious, denseSkipped, denseNext, denseNextSkipped;
        int[] sparsePrevious, sparseSkipped, sparseNext;
        int previousSize, skippedSize;
        if (DenseTieArcContinuity.SPARSE_FRONTIERS) {
            int capacity = (int) Math.min(count, 2L * radius + 1);
            // Only the populated prefix is read. Sizes start at zero for each arc search.
            straightRows.ensureFrontiers(capacity);
            sparsePrevious = straightRows.previousFrontier;
            sparseSkipped = straightRows.skippedFrontier;
            sparseNext = straightRows.nextFrontier;
            previousSize = 0;
            skippedSize = 0;
        } else {
            densePrevious = new boolean[count];
            denseSkipped = new boolean[count];
            denseNext = new boolean[count];
            denseNextSkipped = new boolean[count];
        }
        int covered = 0;
        int span = right - left + 1;
        int edgeSlack = Math.min(Math.round(gap * 1.4f), (int) Math.floor(span * .15f));
        boolean started = false;
        boolean previousConnected;
        int strokeReach;
        float maximumThickness;
        if (DenseTieArcContinuity.SPARSE_FRONTIERS) {
            previousConnected = false;
            strokeReach = Math.max(2, Math.round(gap * .4f));
            maximumThickness = gap * .6f;
        }
        for (int x = left; x <= right; x++) {
            int nextSize, previousCursor, skippedCursor;
            if (DenseTieArcContinuity.SPARSE_FRONTIERS) {
                nextSize = 0;
                previousCursor = 0;
                skippedCursor = 0;
            } else {
                java.util.Arrays.fill(denseNext, false);
                java.util.Arrays.fill(denseNextSkipped, false);
            }
            float t = (x - left) / (float) (right - left);
            float profile = flat
                    ? (DenseTieArcContinuity.SPARSE_FRONTIERS ? straightRows.flatColumn(x, left, right) : DenseTieArcProfile.flatProfile(t))
                    : 4 * t * (1 - t);
            int requestedY = Math.round(centerY + side * gap * (offset + bend * profile));
            boolean connected, canSkip;
            if (!DenseTieArcContinuity.SPARSE_FRONTIERS) {
                connected = false;
                canSkip = false;
            }
            for (int y = Math.max(top, requestedY - radius);
                    y <= Math.min(bottom, requestedY + radius);
                    y++) {
                int at = y * width + x, shade = gray[at] & 255;
                if (shade > inkLimit || labels[at] == OmrMeasurePostProcessor.NOTEHEAD) continue;
                if (contrast && shade > 125) {
                    int paper = 0;
                    for (int distance : contrastOffsets) {
                        if (y >= distance)
                            paper = Math.max(paper, gray[(y - distance) * width + x] & 255);
                        if (y + distance < height)
                            paper = Math.max(paper, gray[(y + distance) * width + x] & 255);
                        if (paper >= shade + 20) break;
                    }
                    if (paper < shade + 20) continue;
                }
                // A staff crossing may be obscured only by real raw ink at this column.
                // Outside a rule, thick vertical objects cannot supply the curve corridor.
                if (DenseTieArcContinuity.SPARSE_FRONTIERS) {
                    if (!straightRows.contains(y)
                            && Float.isNaN(straightRows.strokeCenter(at, y, height, strokeReach, maximumThickness)))
                        continue;
                    // Both frontiers and candidate rows are ordered, so cursors only advance.
                    while (previousCursor < previousSize && sparsePrevious[previousCursor] < y - rise)
                        previousCursor++;
                    while (skippedCursor < skippedSize && sparseSkipped[skippedCursor] < y - rise * 2)
                        skippedCursor++;
                    if (!started
                            || (previousCursor < previousSize && sparsePrevious[previousCursor] <= y + rise)
                            || (skippedCursor < skippedSize && sparseSkipped[skippedCursor] <= y + rise * 2))
                        sparseNext[nextSize++] = y;
                } else {
                    if (!straightRows.test(y)) {
                        int reach = Math.max(2, Math.round(gap * .4f));
                        if (Float.isNaN(strokeCenter(
                                gray, width, height, x, y, inkLimit, reach, gap * .6f))) continue;
                    }
                    int index = y - top;
                    if (!started
                            || reaches(densePrevious, index, rise)
                            || reaches(denseSkipped, index, rise * 2)) {
                        denseNext[index] = true;
                        connected = true;
                    }
                }
            }
            // One column of missing raster ink is tolerated; two consecutive empty
            // columns cannot inherit a frontier. No semantic label invents pixels.
            if (DenseTieArcContinuity.SPARSE_FRONTIERS) {
                connected = nextSize != 0;
            } else {
                for (int i = 0; i < count; i++) {
                    denseNextSkipped[i] = densePrevious[i];
                    canSkip |= densePrevious[i];
                }
            }
            if (!connected && !(DenseTieArcContinuity.SPARSE_FRONTIERS ? previousConnected : canSkip)) {
                if (!started) {
                    if (x - left >= edgeSlack) return false;
                    continue;
                }
                // The existing head-clearance proofs allow detached printed ends.
                // Trim only the bounded outer shoulder; never restart after an interior gap.
                return right - x <= edgeSlack && covered >= span * .8f;
            }
            started |= connected;
            if (connected) covered++;
            if (DenseTieArcContinuity.SPARSE_FRONTIERS) {
                previousConnected = connected;
                int[] reusable = sparseSkipped;
                sparseSkipped = sparsePrevious;
                skippedSize = previousSize;
                sparsePrevious = sparseNext;
                previousSize = nextSize;
                sparseNext = reusable;
            } else {
                boolean[] swap = densePrevious;
                densePrevious = denseNext;
                denseNext = swap;
                swap = denseSkipped;
                denseSkipped = denseNextSkipped;
                denseNextSkipped = swap;
            }
        }
        return covered >= (right - left + 1) * .8f;
    }

    private static boolean reaches(boolean[] frontier, int index, int radius) {
        for (int i = Math.max(0, index - radius);
                i <= Math.min(frontier.length - 1, index + radius);
                i++) if (frontier[i]) return true;
        return false;
    }

    static float strokeCenter(byte[] gray, int width, int height, int x, int y,
            int inkLimit, int reach, float maximumThickness) {
        int top = y, bottom = y, first = Math.max(0, y - reach), last = Math.min(height - 1, y + reach);
        while (top > first && (gray[(top - 1) * width + x] & 255) <= inkLimit) {
            top--;
            if (y - top > maximumThickness) return Float.NaN;
        }
        while (bottom < last && (gray[(bottom + 1) * width + x] & 255) <= inkLimit) {
            bottom++;
            if (bottom - top > maximumThickness) return Float.NaN;
        }
        return (top + bottom) * .5f;
    }
}
