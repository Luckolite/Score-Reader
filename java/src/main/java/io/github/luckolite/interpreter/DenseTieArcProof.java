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
    static boolean hasLongReturningBow(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            float startX, float startY, float endX, float endY, float gap) {
        int clearance = (int) Math.ceil(gap * 4);
        if (startX < 1 || endX >= width || Math.min(startY, endY) < clearance
                || Math.max(startY, endY) + clearance >= height) return false;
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
                                    return true;
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    private record LongBowProfile(int left, int right, float start, float end, float bend) {
        int row(int x) {
            float t = (x - left) / (float) (right - left);
            return Math.round(start + (end - start) * t + bend * 4 * t * (1 - t));
        }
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
