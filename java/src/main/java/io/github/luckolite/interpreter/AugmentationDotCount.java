// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.DetachedDotEvidence.isolatedLowerStaccato;
import static io.github.luckolite.interpreter.DetachedDotEvidence.isolatedUpperStaccato;
import static io.github.luckolite.interpreter.DetachedDotEvidence.twoSharedBeamRails;
import static io.github.luckolite.interpreter.DotRestOwnership.dotNeighborBody;
import static io.github.luckolite.interpreter.FadedBeamEvidence.minimumBodyInk;
import static io.github.luckolite.interpreter.OpposedBeamEvidence.filledBeamEndpointCore;
import static io.github.luckolite.interpreter.RasterEvidence.grayInk;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class AugmentationDotCount {
    private AugmentationDotCount() {}

    /** Distinguish isolated dots from a staff-line threshold island and from
     * fragments of a following accidental. Inspect the uncorrected ink too. */
    private static boolean eighthDotAlias(DotAccidentalSource source, byte[] gray, int width, int height,
            Component dot, float gap, List<Component> heads) {
        byte[] raw = source.original();
        if (gray == raw || !sameRaster(gray, raw) || source.labels() == null || source.labels().length != gray.length
                || gray.length != (long) width * height || gap < 10) return false;
        int darkest = 255;
        boolean rule = true;
        for (int y = dot.minY(); y <= dot.maxY(); y++) {
            for (int x = dot.minX(); x <= dot.maxX(); x++) {
                int p = y * width + x;
                darkest = Math.min(darkest, raw[p] & 255);
                if (source.labels()[p] != OmrMeasurePostProcessor.STAFF) rule = false;
            }
        }
        if (rule && darkest >= 120) return true;
        for (var next : heads) {
            float dx = next.centerX() - dot.centerX(), dy = Math.abs(next.centerY() - dot.centerY());
            if (dx < gap * 1.2f || dx > gap * 2.05f || next.minX() <= dot.maxX()
                    || next.area() < gap * gap * .6f) continue;
            if (dy < gap * .8f && SoftPrintedGlyph.brokenNatural(gray, raw, width, height,
                    dot.centerX(), next.centerY(), gap)) return true;
            if (dot.area() > gap * gap * .05f || darkest < 120 || dy > gap * 1.9f) continue;
            // A pale tip with the accidental label and a pair of crossbars below it.
            int center = Math.round(dot.centerY()) * width + Math.round(dot.centerX());
            if (source.labels()[center] == OmrMeasurePostProcessor.CLEF_OR_KEY
                    && SoftPrintedGlyph.brokenNatural(gray, raw, width, height,
                            dot.centerX() + gap * .25f, next.centerY(), gap)) return true;
            // A tiny, pale island at the tip of a taller accidental.
            for (var seed : source.candidates()) {
                var sign = seed.component();
                if (seed.label() == OmrMeasurePostProcessor.CLEF_OR_KEY
                        && Math.abs(sign.centerX() - dot.centerX()) < gap * .52f
                        && Math.abs(sign.centerY() - next.centerY()) < gap * 1.1f
                        && Math.abs(sign.centerY() - dot.centerY()) < gap * 1.45f
                        && sign.area() > gap * gap * .10f) return true;
            }
        }
        return false;
    }

    /** An apparent dot can be the dark tip of a nearby slashed grace flag. */
    private static boolean followingGraceFlagOwnsDot(byte[] gray, byte[] original, int width, int height,
            Component note, Component dot, float gap, List<Component> heads) {
        if (original == null || dot.centerX() - note.centerX() < 1.45f * gap) return false;
        for (var grace : heads) {
            float separation = grace.centerX() - note.centerX();
            if (separation < .9f * gap || separation > 1.70f * gap
                    || grace.maxX() - grace.minX() + 1 > .85f * gap
                    || grace.maxY() - grace.minY() + 1 > .77f * gap
                    || grace.area() >= note.area() * .68f
                    || grace.centerY() - dot.centerY() < .70f * gap
                    || grace.centerY() - dot.centerY() > 1.70f * gap) continue;
            boolean principal = false;
            for (var head : heads) {
                float dx = head.centerX() - grace.centerX();
                if (dx > 1.1f * gap && dx <= 2.4f * gap && head.centerX() > dot.centerX()
                        && Math.abs(head.centerY() - grace.centerY()) <= .32f * gap
                        && head.area() > grace.area() * 1.5f) {
                    principal = true;
                    break;
                }
            }
            if (!principal) continue;
            int radius = Math.max(1, Math.round(.10f * gap));
            for (int x = grace.maxX() - radius; x <= grace.maxX() + 1; x++) {
                if (SlashedGraceFlagInk.ownsDot(gray, original, width, height,
                        grace.centerX(), grace.centerY(), x, dot.centerX(), dot.centerY(), gap)) return true;
            }
        }
        return false;
    }

    // A late isolated fleck beside the next downstem can incorrectly dot a whole
    // dyad. Require the lower head to return at the same pulse, and the intervening
    // attack to sit inside the dyad. Ordinary dot slots never enter this check.
    private static boolean lateDyadFleck(byte[] gray, int width, int height, Component head,
            Component dot, List<Component> nearby, float gap) {
        if (dot.centerX() - head.centerX() < gap * 1.91f
                || head.centerY() - dot.centerY() < gap * .30f
                || dot.maxX() - dot.minX() + 1 > gap * .34f
                || dot.maxY() - dot.minY() + 1 > gap * .36f) return false;
        for (var next : nearby) {
            float dx = next.centerX() - dot.centerX(), dy = dot.centerY() - next.centerY();
            if (dx < gap * .68f || dx > gap * 1.03f || dy < gap * .78f || dy > gap * 1.25f
                    || !dotNeighborBody(gray, width, height, next, gap)) continue;
            int y0 = Math.round(dot.centerY() - gap * .42f), y1 = Math.round(dot.centerY() + gap * 1.2f);
            int flank = Math.round(gap * .22f);
            int left = Math.round(dot.centerX() + gap * .24f), right = Math.round(dot.centerX() + gap * .46f);
            if (left - flank < 0 || right + flank >= width || y0 < 0 || y1 >= height) continue;
            boolean stem = false;
            for (int x = left; x <= right && !stem; x++) {
                int hits = 0;
                for (int y = y0; y <= y1; y++) {
                    int i = y * width + x;
                    if (Math.min(gray[i - flank] & 255, gray[i + flank] & 255) - (gray[i] & 255) >= 32)
                        hits++;
                }
                stem = hits >= gap * 1.02f;
            }
            if (!stem) continue;
            boolean higher = false, repeat = false;
            float pulse = next.centerX() - head.centerX();
            for (var other : nearby) {
                if (Math.abs(other.centerX() - head.centerX()) <= gap * .20f
                        && next.centerY() - other.centerY() >= gap * .79f
                        && next.centerY() - other.centerY() <= gap * 2.2f
                        && dotNeighborBody(gray, width, height, other, gap)) higher = true;
                if (Math.abs(other.centerY() - head.centerY()) <= gap * .25f
                        && Math.abs(other.centerX() - next.centerX() - pulse) <= pulse * .16f
                        && dotNeighborBody(gray, width, height, other, gap)) repeat = true;
            }
            if (higher && repeat) return true;
        }
        return false;
    }

    /** A round fragment cannot be a duration dot inside the next head or past its accidental. */
    private static boolean followingHeadColumnOwnsDot(byte[] gray, byte[] original, int width, int height,
            Component head, Component dot, List<Component> nearby, float gap) {
        if (gray == null || gap < 10 || gap > 28) return false;
        if (lateDyadFleck(gray, width, height, head, dot, nearby, gap)) return true;
        for (var next : nearby) {
            float advance = next.centerX() - head.centerX(), descent = next.centerY() - head.centerY();
            if (advance < gap * .82f || advance > gap * 2.05f
                    || descent < gap * .32f || descent > gap * .68f
                    || dot.minX() < next.minX() - gap * .08f || dot.maxX() > next.maxX()
                    || Math.abs(dot.centerX() - next.centerX()) > gap * .32f) continue;
            if (!dotNeighborBody(gray, width, height, next, gap)) continue;
            // The earlier head cannot own a component wholly inside its neighbor's inked oval.
            if (dot.minY() >= next.minY() && dot.maxY() <= next.maxY()
                    && Math.abs(dot.centerY() - next.centerY()) <= gap * .20f)
                return true;
            // A fingering fleck above the next head can be round. An independently
            // inked accidental stem between attacks puts it past the first head's dot slot.
            boolean dual = original != null && original.length == gray.length && original != gray;
            if (dot.centerX() - head.centerX() < gap * 1.34f
                    || next.centerY() - dot.centerY() < gap * .79f || next.centerY() - dot.centerY() > gap * 1.16f
                    || dot.maxX() - dot.minX() + 1 > gap * .30f || dot.maxY() - dot.minY() + 1 > gap * .30f
                    || dual && !dotNeighborBody(original, width, height, next, gap)) continue;
            int left = head.maxX() + Math.round(gap * .21f), right = dot.minX() - Math.round(gap * .16f);
            int top = Math.round(head.centerY() - gap * .32f), bottom = Math.round(head.centerY() + gap * .70f);
            int flank = Math.max(2, Math.round(gap * .16f));
            if (left - flank < 0 || right + flank >= width || top < 0 || bottom >= height) continue;
            for (int x = left; x <= right; x++) {
                int shaft = 0;
                for (int y = top; y <= bottom; y++) {
                    int at = y * width + x;
                    if (Math.max(gray[at - flank] & 255, gray[at + flank] & 255) - (gray[at] & 255)
                                >= (dual ? 20 : 30)
                            && (!dual || Math.max(original[at - flank] & 255, original[at + flank] & 255)
                                - (original[at] & 255) >= 12))
                        shaft++;
                }
                if (shaft >= gap * (dual ? .60f : .70f)) return true;
            }
        }
        return false;
    }

    /** A tiny dark core can be the faint lower-left edge of the following higher notehead. */
    private static boolean followingHeadOwnsDotFragment(
            byte[] gray, byte[] original, int width, int height, Component head, Component dot,
            float gap, List<Component> heads) {
        if (gray == null || original == null || original.length != gray.length || gap < 10 || gap > 26
                || dot.maxX() - dot.minX() + 1 > gap * .24f || dot.maxY() - dot.minY() + 1 > gap * .24f)
            return false;
        for (var next : heads) {
            float advance = next.centerX() - dot.centerX();
            float ascent = head.centerY() - next.centerY();
            float below = dot.centerY() - next.centerY();
            if (advance < .48f * gap || advance > .82f * gap || ascent < .78f * gap
                    || ascent > 1.16f * gap || below < .36f * gap || below > .65f * gap)
                continue;
            int x = Math.round(dot.centerX()), y = Math.round(dot.centerY());
            int nextX = Math.round(next.centerX()), nextY = Math.round(next.centerY());
            if (filledBeamEndpointCore(gray, width, height, next, gap)
                    && filledBeamEndpointCore(original, width, height, next, gap)
                    && BeamInkConnectivity.connected(gray, width, height, x, y, nextX, nextY, gap)
                    && BeamInkConnectivity.connected(original, width, height, x, y, nextX, nextY, gap))
                return true;
        }
        return false;
    }

    // Thresholding can detach the foot of a rest at a staff line. Follow
    // the ink up and right into a broad left-facing bulb in both images.
    private static boolean attachedRestFoot(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component dot, float gap) {
        if (!(gap >= 6) || dot.area() > .14f * gap * gap || dot.maxX() - dot.minX() > .5f * gap
                || !sameRaster(gray, raw) || !sameRaster(gray, labels) || gray.length != (long) w * h)
            return false;
        int x = Math.round(dot.centerX()), y = dot.maxY();
        if (x < gap || x + 2 * gap >= w || y < 1.6f * gap || y >= h) return false;
        int trace = x, clear = 0, pad = Math.round(.48f * gap);
        for (int dy = 0; dy <= Math.round(1.35f * gap); dy++) {
            int row = (y - dy) * w;
            int best = -1, tone = 120;
            for (int i = trace; i <= Math.min(trace + 1, x + gap); i++) {
                int shade = Math.max(gray[row + i] & 255, raw[row + i] & 255);
                if (shade < tone) {
                    best = i;
                    tone = shade;
                }
            }
            if (best < 0) return false;
            trace = best;
            int at = row + trace;
            if (dy < .85f * gap) {
                int paper = Math.min(gray[at - pad] & 255, gray[at + pad] & 255);
                int original = Math.min(raw[at - pad] & 255, raw[at + pad] & 255);
                // Shadowed paper can be dark even on both empty flanks.
                // Require strong contrast against the traced stroke in both views.
                if (paper > 150 && original > 150
                        || paper > 200 && original > 120 && original - (raw[at] & 255) >= 75) clear++;
            }
        }
        if (clear < .36f * gap || trace - x < .32f * gap || trace - x > .85f * gap) return false;
        int rows = 0;
        for (int dy = Math.round(1.23f * gap); dy <= 1.6f * gap; dy++) {
            int at = (y - dy) * w + trace;
            if (labels[at] == OmrMeasurePostProcessor.SYMBOL
                    && labels[at - pad] == OmrMeasurePostProcessor.SYMBOL
                    && (gray[at] & 255) < 105 && (raw[at] & 255) < 105
                    && (gray[at - pad] & 255) < 105 && (raw[at - pad] & 255) < 105) rows++;
        }
        return rows >= .24f * gap;
    }

    // Paper correction can darken a single pixel on a fine line. A printed
    // dot at this scale should have a body in both axes in the original.
    // A small detached hook below a stacked chord can be nearly round in
    // the mask. A true printed dot does not bend right then return left.
    private static boolean bentLowerSpeck(byte[] gray, byte[] raw, int w, int h,
            Component head, Component dot, float gap, List<Component> peers, List<Component> masks) {
        int width = dot.maxX() - dot.minX() + 1, height = dot.maxY() - dot.minY() + 1;
        if (gray == raw || !sameRaster(gray, raw) || peers == null || width < 4 || height < 6
                || height < 1.15f * width || height > .72f * gap || width > .56f * gap
                || dot.centerY() - head.centerY() < .26f * gap || dot.centerY() - head.centerY() > .62f * gap
                || dot.centerX() - head.centerX() > 1.5f * gap || dot.minX() < 2 || dot.maxX() >= w - 2
                || dot.minY() < 2 || dot.maxY() >= h - 2) return false;
        for (Component peer : peers) {
            if (Math.abs(peer.centerX() - head.centerX()) > gap * .24f
                    || head.centerY() - peer.centerY() < gap * .75f || head.centerY() - peer.centerY() > gap * 1.25f)
                continue;
            float core = speckBend(gray,w,dot.minX(),dot.minY(),width,height);
            if (core <= width * .06f || speckBend(raw,w,dot.minX(),dot.minY(),width,height) <= width * .06f)
                return false;
            if (core > width * .10f) return true;
            // Threshold deduplication keeps the dark core. A faint curved end can be visible
            // only in the next larger mask of the same speck. Require both turns there too.
            for (Component body : masks) {
                if (body.minY() != dot.minY() - 1 || body.maxY() != dot.maxY() + 1
                        || body.minX() > dot.minX() || body.minX() < dot.minX() - 1
                        || body.maxX() < dot.maxX() || body.maxX() > dot.maxX() + 1
                        || body.minX() < 2 || body.maxX() >= w - 2 || body.minY() < 2 || body.maxY() >= h - 2)
                    continue;
                int span = body.maxX() - body.minX() + 1;
                if (span > gap * .56f || height + 2 > gap * .72f || height + 2 < span * 1.15f) continue;
                return speckBend(gray,w,body.minX(),body.minY(),span,height+2) > span * .10f
                        && speckBend(raw,w,body.minX(),body.minY(),span,height+2) > span * .10f;
            }
            return false;
        }
        return false;
    }

    static float speckBend(byte[] ink, int w, int x, int y, int width, int height) {
        int paper = 0;
        for (int i = -2; i < height + 2; i++)
            for (int j = -2; j < width + 2; j++)
                paper = Math.max(paper, ink[(y + i) * w + x + j] & 255);
        float bend = 0;
        for (int row = 0; row < height; row++) {
            int sum = 0, mass = 0;
            for (int dx = 0; dx < width; dx++) {
                int weight = paper - (ink[(y + row) * w + x + dx] & 255);
                sum += dx * weight;
                mass += weight;
            }
            if (mass == 0) return 0;
            float axis = (float) sum / mass;
            if (Math.abs(row - height / 2) <= 1) bend += axis / 3;
            if (row < 2 || row >= height - 2) bend -= axis / 4;
        }
        return bend;
    }

    private static boolean correctedDotSpeck(byte[] gray, byte[] raw, int width, int height,
            Component dot, float gap) {
        if (dot.area() != 1 || !(gap >= 6) || gray == raw || !sameRaster(gray, raw)
                || gray.length != (long) width * height) return false;
        int x = dot.minX(), y = dot.minY();
        if (x < 1 || x >= width - 1 || y < 1 || y >= height - 1) return false;
        int i = y * width + x;
        int tone = raw[i] & 255;
        if (tone < 120 || tone - (gray[i] & 255) < 24) return false;
        int cutoff = tone + 24;
        boolean left = (raw[i - 1] & 255) <= cutoff, right = (raw[i + 1] & 255) <= cutoff;
        boolean above = (raw[i - width] & 255) <= cutoff, below = (raw[i + width] & 255) <= cutoff;
        return left == right && above == below && left != above;
    }

    // A break in a faint staff rule can isolate a round island. Require
    // the same line and its two neighbors on both sides of the head.
    private static boolean brokenRuleDot(byte[] gray, byte[] raw, int w, int h,
            Component head, Component dot, float gap) {
        if (gray == raw || !sameRaster(gray, raw) || gray.length != (long) w * h
                || !(gap >= 9 && gap <= 26) || dot.maxY() - dot.minY() + 1 > .45f * gap
                || Math.abs(head.centerY() - dot.centerY()) < .25f * gap) return false;
        int a = minimumBodyInk(gray, w, dot, 0), b = minimumBodyInk(raw, w, dot, 0);
        if (a < minimumBodyInk(gray, w, head, 0) + 32 || b < minimumBodyInk(raw, w, head, 0) + 24)
            return false;
        float x = dot.centerX(), y = dot.centerY();
        if (x < 4 * gap || x + 2 * gap >= w || y < 2.5f * gap || y + 2.5f * gap >= h)
            return false;
        for (int k = -4; k <= 4; k++) {
            float slope = k * .04f;
            if (continuesOnBothSides(gray, w, x, y, gap, slope, a)
                    && continuesOnBothSides(raw, w, x, y, gap, slope, b)) return true;
        }
        return false;
    }

    private static boolean continuesOnBothSides(byte[] ink, int w, float x, float y, float gap,
            float slope, int tone) {
        int flank = Math.round(.31f * gap), samples = Math.round(1.2f * gap);
        for (int side = -1; side <= 1; side += 2) {
            int start = Math.round(x + (side < 0 ? -3.5f : .55f) * gap);
            for (int line = -1; line <= 1; line++) {
                int hits = 0;
                int radius = line == 0 ? 1 : Math.round(.22f * gap);
                float center = y + line * gap;
                for (int col = start; col < start + samples; col++) {
                    int row = Math.round(center + (col - x) * slope);
                    for (int r = row - radius; r <= row + radius; r++) {
                        int i = r * w + col, value = ink[i] & 255;
                        if (value <= tone + 48 && (ink[i - flank * w] & 255) >= value + 22
                                && (ink[i + flank * w] & 255) >= value + 22) {
                            hits++;
                            break;
                        }
                    }
                }
                if (hits < .7f * samples) return false;
            }
        }
        return true;
    }

    // A model accidental box can wrap an entire upstem and a separate round dot.
    // Yield only the dot that is optically separated from that same shaft.
    private static boolean detachedShaftDot(byte[] gray, int width, int height, Component head,
            Component mark, Component dot, float gap) {
        if (gray == null || gray.length != (long) width * height || gap < 8
                || mark.minX() < head.centerX() || mark.minX() > head.maxX()
                || mark.maxX() > dot.maxX() + gap * .2f || mark.minY() > head.centerY() - 2 * gap
                || Math.abs(dot.centerY() - head.centerY()) > .18f * gap
                || dot.minX() < head.maxX() + .24f * gap || dot.area() < .08f * gap * gap
                || dot.maxX() - dot.minX() < .25f * gap || dot.maxY() - dot.minY() < .25f * gap)
            return false;
        int[] stem = StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap,
                Math.max(1, Math.round(gap * .16f)), 170, 4, null, 2.1f);
        if (stem == null || stem[2] != -1 || stem[0] < mark.minX() || stem[0] > head.maxX()
                || Math.abs(stem[1] - mark.minY()) > .3f * gap) return false;
        int blank = 0;
        for (int x = head.maxX() + 1; x < dot.minX(); x++) {
            int y = dot.minY();
            while (y <= dot.maxY() && (gray[y * width + x] & 255) >= 185) y++;
            blank = y > dot.maxY() ? blank + 1 : 0;
            if (blank >= .1f * gap) return true;
        }
        return false;
    }

    // In opposed seconds the upper half and the right-hand filled note use a
    // common dot column measured from the rightmost head, not the upper one.
    private static boolean opposedDotColumn(byte[] gray, int width, int height, Component head,
            Component dot, List<Component> dots, List<Component> heads, float gap) {
        if (gray == null || heads == null || gap < 8 || dot.area() < gap * gap * .07f
                || head.centerY() - dot.centerY() < .32f * gap || head.centerY() - dot.centerY() > .65f * gap)
            return false;
        int[] up = attachedRawStem(gray, width, height, head, gap);
        if (up == null || up[2] != -1) return false;
        for (var right : heads) {
            float dx = right.centerX() - head.centerX(), dy = right.centerY() - head.centerY();
            if (dx < .9f * gap || dx > 1.5f * gap || dy < .32f * gap || dy > .72f * gap
                    || dot.centerX() - right.maxX() < .22f * gap || dot.centerX() - right.maxX() > gap)
                continue;
            int[] down = attachedRawStem(gray, width, height, right, gap);
            if (down == null || down[2] != 1 || Math.abs(up[0] - down[0]) > .18f * gap) continue;
            for (var lower : dots) {
                if (Math.abs(lower.centerX() - dot.centerX()) <= .15f * gap
                        && Math.abs(lower.centerY() - right.centerY()) <= .2f * gap
                        && Math.abs(lower.centerY() - dot.centerY() - gap) <= .2f * gap
                        && lower.area() >= dot.area() * .6f && lower.area() <= dot.area() * 1.6f
                        && lower.maxX() - lower.minX() <= .7f * gap && lower.maxY() - lower.minY() <= .7f * gap)
                    return true;
            }
        }
        return false;
    }

    static int countAugmentationDots(
            List<Component> candidates,
            Component head,
            float gap,
            byte[] gray,
            int width,
            int height,
            boolean hollowHead) {
        return countAugmentationDots(
                candidates, head, gap, gray, width, height, hollowHead, List.of());
    }

    private static int countAugmentationDots(
            List<Component> candidates,
            Component head,
            float gap,
            byte[] gray,
            int width,
            int height,
            boolean hollowHead,
            List<Component> excluded) {
        return countAugmentationDots(
                candidates, head, gap, gray, width, height, hollowHead, excluded, List.of());
    }

    private static int countAugmentationDots(
            List<Component> candidates,
            Component head,
            float gap,
            byte[] gray,
            int width,
            int height,
            boolean hollowHead,
            List<Component> excluded,
            List<Component> neighboringHeads) {
        return countAugmentationDots(
                candidates,
                head,
                gap,
                gray,
                width,
                height,
                hollowHead,
                excluded,
                neighboringHeads,
                Float.NaN);
    }

    private static int countAugmentationDots(
            List<Component> candidates,
            Component head,
            float gap,
            byte[] gray,
            int width,
            int height,
            boolean hollowHead,
            List<Component> excluded,
            List<Component> neighboringHeads,
            float sustainedSlope) {
        return countAugmentationDots(
                candidates,
                head,
                gap,
                gray,
                width,
                height,
                hollowHead,
                excluded,
                neighboringHeads,
                sustainedSlope,
                null);
    }

    private static int countAugmentationDots(
            List<Component> candidates,
            Component head,
            float gap,
            byte[] gray,
            int width,
            int height,
            boolean hollowHead,
            List<Component> excluded,
            List<Component> neighboringHeads,
            float sustainedSlope,
            StaffPitchTrack sustainedTrack) {
        return countAugmentationDots(
                candidates,
                head,
                gap,
                gray,
                width,
                height,
                hollowHead,
                excluded,
                neighboringHeads,
                sustainedSlope,
                sustainedTrack,
                null);
    }

    private static int countAugmentationDots(
            List<Component> candidates,
            Component head,
            float gap,
            byte[] gray,
            int width,
            int height,
            boolean hollowHead,
            List<Component> excluded,
            List<Component> neighboringHeads,
            float sustainedSlope,
            StaffPitchTrack sustainedTrack,
            java.util.Set<Component> portatoOwners) {
        return countAugmentationDots(candidates, head, gap, gray, width, height, hollowHead,
                excluded, neighboringHeads, sustainedSlope, sustainedTrack, portatoOwners, null, null, null);
    }

    private static int countAugmentationDots(
            List<Component> candidates,
            Component head,
            float gap,
            byte[] gray,
            int width,
            int height,
            boolean hollowHead,
            List<Component> excluded,
            List<Component> neighboringHeads,
            float sustainedSlope,
            StaffPitchTrack sustainedTrack,
            java.util.Set<Component> portatoOwners,
            DotAccidentalSource eighthSource, DotAccidentalSource accidentalSource,
            byte[] original) {
        return countAugmentationDots(
                candidates, head, gap, gray, width,
                height, hollowHead, excluded, neighboringHeads, sustainedSlope,
                sustainedTrack, portatoOwners, eighthSource, accidentalSource, original, null);
    }

    /** Tight thirty-seconds put the next articulation inside the preceding augmentation slot. */
    private static boolean followingTripleBeamMark(byte[] gray, byte[] raw, int width, int height,
            Component head, Component dot, List<Component> heads, float gap) {
        if (raw == null || gray == null || raw.length != gray.length || gap < 8 || gap > 28
                || head.centerY() - dot.centerY() < .35f * gap || head.centerY() - dot.centerY() > .70f * gap)
            return false;
        for (var next : heads) {
            float distance = next.centerX() - head.centerX();
            if (distance < 1.35f * gap || distance > 2.4f * gap || next.maxX() - next.minX() + 1 < .8f * gap)
                continue;
            float offset = next.centerX() - dot.centerX();
            float rise = next.centerY() - dot.centerY();
            boolean centered = Math.abs(offset) <= .16f * gap && rise >= .88f * gap && rise <= 1.26f * gap
                    && next.minY() - dot.maxY() >= .18f * gap && dot.area() >= .035f * gap * gap;
            boolean fringe = offset > .75f * gap && offset < 1.15f * gap && Math.abs(rise) < .17f * gap
                    && dot.maxX() - dot.minX() + 1 <= .25f * gap && dot.maxY() - dot.minY() + 1 <= .32f * gap;
            if (!centered && !fringe) continue;
            var a = attachedRawStem(gray, width, height, head, gap);
            var b = attachedRawStem(gray, width, height, next, gap);
            if (a == null || b == null || a[2] != 1 || b[2] != 1) continue;
            boolean shared = twoSharedBeamRails(gray, width, height, a, b, gap, 1.25f);
            if (centered && (shared || centeredRunDot(gray, width, height, head, gap, .8f, 1.35f)
                    && centeredRunDot(gray, width, height, next, gap, .8f, 1.35f))) return true;
            if (fringe && shared) {
                // A broken ledger cap still joins the following head across two adjacent scanlines.
                int right = Math.round(next.centerX());
                int joined = 0;
                for (int y = dot.minY(); y <= dot.maxY(); y++) {
                    int x = dot.maxX();
                    while (x <= right && (gray[y * width + x] & 255) < 180
                            && (raw[y * width + x] & 255) < 180) x++;
                    joined = x > right ? joined + 1 : 0;
                    if (joined >= 2) return true;
                }
            }
        }
        return false;
    }

    static int countAugmentationDots(
            List<Component> candidates,
            Component head,
            float gap,
            byte[] gray,
            int width,
            int height,
            boolean hollowHead,
            List<Component> excluded,
            List<Component> neighboringHeads,
            float sustainedSlope,
            StaffPitchTrack sustainedTrack,
            java.util.Set<Component> portatoOwners,
            DotAccidentalSource eighthSource, DotAccidentalSource accidentalSource,
            byte[] original,
            byte[] tripleSource) {
        return countAugmentationDots(candidates, head, gap, gray, width, height, hollowHead, excluded,
                neighboringHeads, sustainedSlope, sustainedTrack, portatoOwners, eighthSource, accidentalSource,
                original, tripleSource, original);
    }

    static int countAugmentationDots(
            List<Component> candidates,
            Component head,
            float gap,
            byte[] gray,
            int width,
            int height,
            boolean hollowHead,
            List<Component> excluded,
            List<Component> neighboringHeads,
            float sustainedSlope,
            StaffPitchTrack sustainedTrack,
            java.util.Set<Component> portatoOwners,
            DotAccidentalSource eighthSource, DotAccidentalSource accidentalSource,
            byte[] original,
            byte[] tripleSource, byte[] dotSource) {
        // Semantic boundaries can cut a tiny round island out of a slur, stem
        // or ledger line. When the page is available, require an isolated raw
        // ink component; the model's artificial boundary is not a printed dot.
        List<Component> combined =
                gray != null && gray.length == width * height
                        ? new ArrayList<>(DetachedDotEvidence.findDarkDotComponents(gray, width, height, head, gap))
                        : new ArrayList<>(candidates);
        // Contrast preparation can stretch a quarter-note dot toward a
        // staff rule. Restore only a compact, isolated source component.
        if (!hollowHead && dotSource != null && dotSource != gray && gray != null
                && dotSource.length == (long)width * height && gray.length == dotSource.length
                && upperDotSlot(gray,dotSource,width,height,head.centerX(),head.centerY(),gap)) {
            for (var dot : DetachedDotEvidence.findDarkDotComponents(dotSource,width,height,head,gap)) {
                float dx = (dot.centerX()-head.centerX())/gap, dy = Math.abs(dot.centerY()-head.centerY())/gap;
                int dw = dot.maxX()-dot.minX()+1, dh = dot.maxY()-dot.minY()+1;
                if (Math.max(dw,dh)>1.5f*Math.min(dw,dh) || dx < 1.15f || dx > 1.55f || dy > .6f || dy > .2f && dy < .35f
                        || dot.area() < .08f*gap*gap || dot.area() > .21f*gap*gap
                        || dot.maxX()-dot.minX()+1 < .28f*gap || dot.maxY()-dot.minY()+1 < .28f*gap) continue;
                int core = 0, fringe = 0;
                for (int y=dot.minY()-1; y<=dot.maxY()+1; y++) for (int x=dot.minX()-1; x<=dot.maxX()+1; x++) {
                    int p = y*width+x, a = gray[p]&255, b = dotSource[p]&255;
                    if (a < 110 && b < 110) core++;
                    if (a <= 135 && b > 135) fringe++;
                }
                if (core >= dot.area()*.42 && fringe >= .014*gap*gap) combined.add(dot);
            }
        }
        // Antialiasing can join a round dot to a nearby tie. Its dark core remains
        // separate; retain the same bounds, shape and engraving-slot checks below.
        if (gray != null && gray.length == width * height)
            for (int coreThreshold : new int[] {70, 40})
                for (Component core :
                        DetachedDotEvidence.findDarkDotComponents(gray, width, height, head, gap, coreThreshold))
                    if (core.area() >= gap * gap * .06f
                            && core.maxX() - core.minX() + 1 >= gap * .22f
                            && core.maxY() - core.minY() + 1 >= gap * .22f
                            && roundDarkDotCore(gray, width, core, coreThreshold))
                        combined.add(core);
        if (gray != null && gray.length == width * height)
            combined.addAll(DetachedDotEvidence.fadedAugmentationDots(gray, width, height, head, gap));
        if (gray != null
                && gray.length == width * height
                && hollowHead
                && Float.isFinite(sustainedSlope)
                && PrintedStemMetadata.detect(
                                gray,
                                width,
                                height,
                                head.minX(),
                                head.maxX(),
                                head.minY(),
                                head.maxY(),
                                head.centerX(),
                                head.centerY(),
                                gap,
                                sustainedSlope)
                        != 0)
            for (Component dot : shadedAugmentationDots(gray, width, height, head, gap))
                if (!DetachedDotEvidence.shadedDotInkOwner(
                        gray, width, height, dot, gap, neighboringHeads, sustainedTrack))
                    combined.add(dot);
        if (gray != null && gray.length == width * height)
            combined.addAll(OpposedStemTips.tieTouchingDotCores(gray, width, height, head, gap, neighboringHeads));
        // Keep the full original roster first. A pale rounded body may exist only
        // between the four original cutoffs; all ordinary owner checks still apply.
        if (gray != null && gray.length == width * height)
            combined.addAll(DetachedDotEvidence.fadedAugmentationDots(gray, width, height, head, gap, true));
        List<Component> aligned = new ArrayList<>();
        boolean accidentalDot = false;
        for (Component dot : combined) {
            if (excluded.stream()
                    .anyMatch(
                            c ->
                                    dot.centerX() >= c.minX()
                                            && dot.centerX() <= c.maxX()
                                            && dot.centerY() >= c.minY()
                                            && dot.centerY() <= c.maxY()
                                            && !(hollowHead && detachedShaftDot(
                                                    gray, width, height, head, c, dot, gap)))) continue;
            float dotWidth = dot.maxX() - dot.minX() + 1f;
            float dotHeight = dot.maxY() - dot.minY() + 1f;
            float horizontal = dot.centerX() - head.maxX();
            if (horizontal < gap * .12f || horizontal > gap * 2.2f) continue;
            // Raw antialiasing often leaves a 2-4 px island just beyond the semantic oval.
            // A compact engraving slot can fall just inside one staff gap. Require a
            // separated round body there; tiny edge islands remain part of the head.
            if (dot.centerX() - head.centerX() < gap
                    && (gray == null
                            || dot.centerX() - head.centerX() < gap * .85f
                            || dot.minX() - head.maxX() < gap * .18f
                            || Math.min(dotWidth, dotHeight) < gap * .22f
                            || dot.area() < gap * gap * .045f
                            || dot.area() >= dotWidth * dotHeight)) continue;
            // Augmentation dots sit beside the head (with at most the usual line-to-space
            // engraving offset). A detached bowing/staccato mark near the next note is not a dot.
            if (Math.abs(dot.centerY() - head.centerY()) > gap * .65f) continue;
            if (DetachedDotEvidence.staccatoAtNextHead(dot, head, neighboringHeads, gap, gray, width, height, hollowHead))
                continue;
            if (!hollowHead && gray != null
                    && followingPortatoOwnsDot(gray, width, height, head, dot, neighboringHeads, gap))
                continue;
            if (!hollowHead
                    && gray != null
                    && leftSideOfFollowingTouchDiamond(
                            gray, width, height, head, dot, neighboringHeads, gap)) continue;
            if (dotWidth < Math.max(1f, gap * .10f)
                    || dotHeight < Math.max(1f, gap * .10f)
                    || dotWidth > gap * .68f
                    || dotHeight > gap * .68f
                    // Preserve faint hollow-head cores; a resolved filled-note
                    // dot needs slightly more ink than a tiny scan-texture island.
                    || dot.area() < Math.max(1, Math.round(gap * gap * (hollowHead ? .018f : .02f)))
                    // Run's dotted half has a round 8x8, 52-pixel dot at a 13.75-pixel staff gap.
                    // Allow that slightly heavier ink only beside a verified hollow head.
                    || dot.area() > gap * gap * (hollowHead ? .34f : .26f)) continue;
            if (gray != null && !DetachedDotEvidence.augmentationDotContrast(gray, width, height, dot, gap)) continue;
            if (gray != null && fadedRuleFragment(gray, width, height, dot, gap)) continue;
            if (gray != null && DetachedDotEvidence.fadedStemFragment(gray, width, height, dot, gap)) continue;
            if (gray != null
                    && DetachedDotEvidence.dotOnPrintedRuleEnd(gray, width, height, dot, gap, neighboringHeads))
                continue;
            if (gray != null
                    && AccidentalDotInk.matches(
                            gray, width, height, dot.minX(), dot.minY(), dot.maxX(), dot.maxY(), gap))
                continue;
            // Round the required pixel count once, only for a substantial compact core.
            if (Math.max(dotWidth, dotHeight) > 1.5f * Math.min(dotWidth, dotHeight)
                    || !PrintedTremoloOwnership.compactDotFill(dot.area(), dotWidth, dotHeight)) continue;
            boolean duplicate = false;
            for (Component existing : aligned)
                if (Math.abs(existing.centerX() - dot.centerX()) <= gap * .28f
                        && Math.abs(existing.centerY() - dot.centerY()) <= gap * .28f) {
                    duplicate = true;
                    break;
                }
            if (!duplicate
                    && !followingGraceFlagOwnsDot(gray, original, width, height, head, dot, gap, neighboringHeads)
                    && !DotRestOwnership.graceOwnedDot(gray, width, height, head, dot, gap, neighboringHeads)
                    && !followingHeadColumnOwnsDot(gray,
                            accidentalSource == null ? original : accidentalSource.original(),
                            width, height, head, dot, neighboringHeads, gap)
                    && !followingHeadOwnsDotFragment(gray, accidentalSource == null ? null : accidentalSource.original(),
                            width, height, head, dot, gap, neighboringHeads)) {
                // A flat before the next eighth can leave a tiny dark island on the rule.
                // Only apply the flat proof here, leaving the shorter-note checks separate.
                if (eighthSource != null && (followingFlatBowlOwnsDot(
                        eighthSource, gray, width, height, dot, gap, neighboringHeads)
                        || eighthDotAlias(eighthSource, gray, width, height, dot, gap, neighboringHeads))) {
                    accidentalDot = true;
                    continue;
                }
                if (accidentalSource != null && (followingFlatBowlOwnsDot(
                            accidentalSource, gray, width, height, dot, gap, neighboringHeads)
                        || followingDoubleSharpOwnsDot(
                            accidentalSource, gray, width, height, dot, gap, neighboringHeads)
                        || followingNaturalStemOwnsDot(
                            accidentalSource, gray, width, height, head, dot, gap, neighboringHeads))) {
                    accidentalDot = true;
                    continue;
                }
                if (PrintedRepeatGlyphs.outgoingDot(gray, width, height, dot.centerX(), dot.centerY(), gap)) {
                    accidentalDot = true;
                    continue;
                }
                aligned.add(dot);
            }
        }
        aligned.sort(Comparator.comparingDouble(Component::centerX));
        if (aligned.isEmpty())
            return hollowHead || accidentalDot ? 0 : staffRuleBridgedDot(
                    gray, width, height, head, gap, excluded, neighboringHeads);
        Component first = aligned.get(0);
        if (first.centerX() - head.maxX() > gap * 1.55f)
            return hollowHead && opposedDotColumn(
                    gray, width, height, head, first, combined, neighboringHeads, gap) ? 1 : 0;
        if (aligned.size() == 1) {
            if (hollowHead && gray != null && ledgerPairOwnsDot(gray, width, height, head, first, gap))
                return 0;
            if (hollowHead || gray == null) return 1;
            if (original != null && first.area() <= .10f * gap * gap
                    && first.centerX() - head.centerX() > gap * 1.65f
                    && first.centerY() - head.centerY() > gap * .35f
                    && LedgerHeadRecovery.joinedRuleFleck(gray, original, width, height, first, gap, true)) return 0;
            if (original != null && pairedLowerMarks(gray, original, width, height,
                    head, first, neighboringHeads, gap, true)) return 0;
            if (bentLowerSpeck(gray, original, width, height, head, first, gap, neighboringHeads, combined)) return 0;
            // The bottom of a following rest can be segmented as a dot
            // beside either beam value. Trace it back to its printed bulb.
            var restSource = eighthSource != null ? eighthSource : accidentalSource;
            if (restSource != null && attachedRestFoot(restSource.labels(), gray, restSource.original(),
                    width, height, first, gap)) return 0;
            if (eighthSource != null
                    && (correctedDotSpeck(gray, eighthSource.original(), width, height, first, gap)
                            || brokenRuleDot(gray, eighthSource.original(), width, height, head, first, gap)
                            || DotRestOwnership.returningFlagTip(eighthSource.labels(), gray, eighthSource.original(),
                                    width, height, head, first, gap))) return 0;
            if (followingTripleBeamMark(gray, tripleSource, width, height, head, first, neighboringHeads, gap))
                return 0;
            if (adjacentDescendingStaccato(gray, width, height, head, first, neighboringHeads, gap)
                    || adjacentAscendingStaccato(
                            gray, width, height, head, first, neighboringHeads, gap)
                    || followingDetachedStaccatoInDoubleBeams(
                            gray, width, height, head, first, neighboringHeads, gap)
                    || adjacentShortStepStaccatoRun(
                            gray, width, height, head, first, neighboringHeads, gap)
                    || (accidentalSource != null && (followingUpstemStaccatoOwnsDot(
                                    gray, accidentalSource.original(), width, height, head, first, neighboringHeads, gap)
                            || pairedLowerMarks(gray, accidentalSource.original(), width, height,
                                    head, first, neighboringHeads, gap)
                            || followingOpposedStemStaccatoOwnsDot(
                                    gray, accidentalSource.original(), width, height, head, first, neighboringHeads, gap)))
                    || DetachedDotEvidence.followingFingeringTwoOwnsDot(
                            gray, width, height, head, first, neighboringHeads, gap)
                    || (accidentalSource != null && followingFingeringThreeOwnsDot(
                            gray, accidentalSource.original(), width, height, head, first, neighboringHeads, gap)))
                return 0;
            var owners =
                    nextOctaveOwnsPortatoDot(
                            gray, width, height, head, first, neighboringHeads, gap);
            if (owners.isEmpty()) return 1;
            if (portatoOwners != null) portatoOwners.addAll(owners);
            return 0;
        }
        Component second = aligned.get(1);
        float spacing = second.centerX() - first.centerX();
        boolean doubleDot =
                spacing >= gap * .18f
                        && spacing <= gap * 1.45f
                        && Math.abs(second.centerY() - first.centerY()) <= gap * .40f;
        // A weak, shallow fragment of the first dot can look like a second
        // dot after contrast normalization. Preserve a full or equally dark mark.
        if (doubleDot && hollowHead && gray != null
                && second.maxY() - second.minY() + 1 <= .23f * gap && first.maxY() - first.minY() + 1 >= .36f * gap
                && second.area() * 3 <= first.area()
                && minimumBodyInk(gray, width, second, 0) >= minimumBodyInk(gray, width, first, 0) + 48)
            return 1;
        // A faint fleck touching the edge of the dot slot can survive core extraction.
        if (doubleDot && !hollowHead && gray != null
                && spacing <= gap * .54f
                && second.centerX() - head.maxX() <= gap * 1.55f
                && first.area() * 5 <= second.area()
                && Math.max(first.maxX() - first.minX() + 1, first.maxY() - first.minY() + 1) <= gap * .24f
                && Math.min(second.maxX() - second.minX() + 1, second.maxY() - second.minY() + 1) >= gap * .38f
                && minimumBodyInk(gray, width, first, 0) >= minimumBodyInk(gray, width, second, 0) + 48)
            return 1;
        if (doubleDot
                && !hollowHead
                && gray != null
                && (ascendingStaccatoPair(
                                gray, width, height, head, first, second, neighboringHeads, gap)
                        || descendingStaccatoPair(
                                gray, width, height, head, first, second, neighboringHeads, gap)
                        || DetachedDotEvidence.widelySpacedStaccatoPair(
                                gray, width, height, head, first, second, neighboringHeads, gap)))
            return 1;
        return doubleDot ? 2 : 1;
    }

    /** One arm of a staff-joined X can look round after isolating the darkest ink. */
    private static boolean followingDoubleSharpOwnsDot(
            DotAccidentalSource source, byte[] gray, int width, int height,
            Component dot, float gap, List<Component> heads) {
        if (gray == null || source.original() == null) return false;
        for (var seed : source.candidates()) {
            var cross = seed.component();
            if (seed.label() != OmrMeasurePostProcessor.SYMBOL
                    || dot.minX() < cross.minX() || dot.maxX() > cross.maxX()
                    || dot.minY() < cross.minY() || dot.maxY() > cross.maxY()
                    || cross.maxX() - cross.minX() + 1 > gap * 1.65f
                    || cross.maxY() - cross.minY() + 1 > gap * 1.65f) continue;
            var core = DoubleSharpGlyph.isolatedRawCrop(
                    gray, source.original(), width, height, DoubleSharpEvidence.doubleSharpBounds(cross), gap);
            if (core == null || dot.minX() < core.left() || dot.maxX() > core.right()
                    || dot.minY() < core.top() || dot.maxY() > core.bottom()) continue;
            for (var head : heads) {
                float distance = head.minX() - core.right();
                if (distance >= gap * .12f && distance <= gap * 1.1f
                        && Math.abs(head.centerY() - (core.top() + core.bottom()) * .5f) <= gap * .35f)
                    return true;
            }
        }
        return false;
    }

    /** A broken semantic spine can leave the following flat's bowl eligible as a dot. */
    private static boolean followingFlatBowlOwnsDot(
            DotAccidentalSource source, byte[] gray, int width, int height,
            Component dot, float gap, List<Component> heads) {
        if (source.original() == null || source.original().length != (long) width * height || gray == null)
            return false;
        int owned = 0;
        int area = (dot.maxX() - dot.minX() + 1) * (dot.maxY() - dot.minY() + 1);
        int samples = area;
        for (int y = dot.minY(); y <= dot.maxY(); y++)
            for (int x = dot.minX(); x <= dot.maxX(); x++) {
                byte label = source.labels()[y * width + x];
                if (label == OmrMeasurePostProcessor.CLEF_OR_KEY) owned++;
                else if (label == OmrMeasurePostProcessor.STAFF) samples--;
            }
        if (owned * 2 <= samples || owned * 5 < area * 2) return false;
        for (var seed : source.candidates()) {
            var bowl = seed.component();
            if (seed.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || dot.minX() < bowl.minX() || dot.maxX() > bowl.maxX()
                    || dot.minY() < bowl.minY() || dot.maxY() > bowl.maxY()) continue;
            for (var head : heads) {
                if (bowl.maxX() >= head.minX() || head.minX() - bowl.maxX() > gap * .55f
                        || Math.abs(head.centerY() - dot.centerY()) > gap * .34f) continue;
                var candidate = List.of(seed);
                if (ChordAccidentalEvidence.rawFlatFromBowl(gray, width, height, candidate, head, gap)
                        && ChordAccidentalEvidence.rawFlatFromBowl(source.original(), width, height, candidate, head, gap)) return true;
            }
        }
        return false;
    }

    /** Gray ink can connect a round dark region to the upper end of the next natural's stem. */
    private static boolean followingNaturalStemOwnsDot(
            DotAccidentalSource source, byte[] gray, int width, int height,
            Component before, Component dot, float gap, List<Component> heads) {
        if (gray == null || source.original() == null || source.original().length != gray.length
                || source.labels().length != gray.length || gap < 12 || gap > 24
                || dot.centerX() - before.centerX() < 1.55f * gap
                || dot.centerX() - before.centerX() > 1.98f * gap
                || dot.centerY() < before.centerY() - .34f * gap
                || dot.centerY() > before.centerY() + .05f * gap) return false;
        int left = Math.round(dot.centerX() - .43f * gap);
        int right = Math.round(dot.centerX() + .87f * gap);
        if (left < 0 || right >= width
                || !naturalStemContinues(gray, source.labels(), width, height, dot, gap)
                || !naturalStemContinues(source.original(), source.labels(), width, height, dot, gap)) return false;
        for (var next : heads) {
            float advance = next.centerX() - dot.centerX();
            float descent = next.centerY() - dot.centerY();
            if (right >= next.minX() || advance < 1.48f * gap || advance > 1.98f * gap
                    || descent < 1.55f * gap || descent > 2.02f * gap) continue;
            int line = Math.round(next.centerY() - .5f * gap);
            for (int y = line - 1; y <= line; y++)
                if (AccidentalPitchCenters.provesNaturalMeterInk(gray, width, height, left, right, next.centerY(), gap, y)
                        && AccidentalPitchCenters.provesNaturalMeterInk(source.original(), width, height, left, right, next.centerY(), gap, y))
                    return true;
        }
        return false;
    }

    private static boolean naturalStemContinues(
            byte[] gray, byte[] labels, int width, int height, Component dot, float gap) {
        int start = Math.round(dot.centerY());
        int end = dot.maxY() + Math.round(.68f * gap);
        int left = Math.max(dot.minX(), Math.round(dot.centerX() - .17f * gap));
        int right = Math.min(dot.maxX(), Math.round(dot.centerX() + .17f * gap));
        if (start < 0 || end >= height || left < 0 || right >= width) return false;
        for (int x = left; x <= right; x++) {
            int y = start, stem = 0;
            while (y <= end && (gray[y * width + x] & 255) <= 205) {
                if (y > dot.maxY() && labels[y * width + x] == OmrMeasurePostProcessor.CLEF_OR_KEY)
                    stem++;
                y++;
            }
            if (y > end && stem >= .62f * (end - dot.maxY())) return true;
        }
        return false;
    }

    /** A clipped left vertex of the following harmonic's touch can look like a dot. */
    private static boolean leftSideOfFollowingTouchDiamond(
            byte[] gray,
            int width,
            int height,
            Component head,
            Component dot,
            List<Component> heads,
            float gap) {
        float advance = dot.centerX() - head.centerX();
        if (gap < 9
                || gap > 25
                || advance < gap * 1.71f
                || advance > gap * 2.05f
                || dot.maxX() - dot.minX() + 1 < gap * .42f
                || dot.maxY() - dot.minY() + 1 < gap * .27f) return false;
        for (var next : heads) {
            float column = next.centerX() - head.centerX();
            float fromDot = next.centerX() - dot.centerX();
            float touchY = next.centerY() - gap * 1.5f;
            if (column < gap * 2.30f
                    || column > gap * 2.79f
                    || fromDot < gap * .49f
                    || fromDot > gap * .74f
                    || Math.abs(dot.centerY() - touchY) > gap * .22f
                    || dot.maxX() > next.centerX() - gap * .20f) continue;
            var following = attachedRawStem(gray, width, height, next, gap, 0);
            if (following == null
                    || following[2] != -1
                    || !ArtificialHarmonics.shaftCrossedDiamond(
                            gray, width, height, next.centerX(), touchY, gap, following[0], 1, true))
                continue;
            var before = attachedRawStem(gray, width, height, head, gap, 0);
            if (before != null
                    && before[2] == -1
                    && ArtificialHarmonics.shaftCrossedDiamond(
                            gray,
                            width,
                            height,
                            head.centerX(),
                            head.centerY() - gap * 1.5f,
                            gap,
                            before[0],
                            1,
                            false)) return true;
        }
        return false;
    }

    // With a rising pair of upstems, the second staccato can be level with
    // the first head. Resolve its column before propagating a chord's dots.
    // The corrected plane can lose narrow stems where they meet rules. Use the original
    // endpoints only when both rasters independently show the full pair of rails.
    static boolean projectedDoubleBeam(byte[] gray, byte[] source, int width, int height,
            Component head, Component next, float gap) {
        for (int pixel = 0; pixel <= 1; pixel++) {
            float scale = gap + pixel;
            int[] a = attachedRawStem(source, width, height, head, scale, 1);
            int[] b = attachedRawStem(source, width, height, next, scale, 1);
            if (a == null || b == null || a[2] != -1 || b[2] != -1
                    || !twoSharedBeamRails(source, width, height, a, b, scale, 1.55f, 1)
                    || !twoSharedBeamRails(gray, width, height, a, b, scale, 1.55f, 1)) continue;
            return true;
        }
        return false;
    }

    private static boolean matchingDoubleBeam(byte[] gray, byte[] source, int width, int height,
            Component head, Component next, float gap) {
        int[] a = attachedRawStem(gray, width, height, head, gap, 0);
        int[] b = attachedRawStem(gray, width, height, next, gap, 0);
        if (a == null || b == null || a[2] != -1 || b[2] != -1
                || !twoSharedBeamRails(gray, width, height, a, b, gap, 1.65f, 1)) return false;
        int[] c = attachedRawStem(source, width, height, head, gap, 0);
        int[] d = attachedRawStem(source, width, height, next, gap, 0);
        if (c == null || d == null || c[2] != -1 || d[2] != -1
                || Math.abs(a[0] - c[0]) > .16f * gap || Math.abs(a[1] - c[1]) > .16f * gap
                || Math.abs(b[0] - d[0]) > .16f * gap || Math.abs(b[1] - d[1]) > .16f * gap
                || !twoSharedBeamRails(source, width, height, c, d, gap, 1.65f, 1)) return false;
        return true;
    }

    private static boolean pairedLowerMarks(byte[] gray, byte[] source, int width, int height,
            Component head, Component dot, List<Component> nearby, float gap) {
        return pairedLowerMarks(gray, source, width, height, head, dot, nearby, gap, false);
    }

    private static boolean pairedLowerMarks(byte[] gray, byte[] source, int width, int height,
            Component head, Component dot, List<Component> nearby, float gap, boolean quarter) {
        if (gap < 9 || gap > 25 || source == gray || !sameRaster(gray, source)
                || Math.abs(dot.centerY() - head.centerY()) > .32f * gap
                || dot.centerX() - head.centerX() < 1.72f * gap || dot.centerX() - head.centerX() > 2.28f * gap
                || head.maxX() - head.minX() + 1 < .9f * gap || !FloatingTremoloPairs.floatingSmallDot(dot, gap)) return false;
        Component next = null;
        for (var peer : nearby) {
            if (Math.abs(peer.centerX() - dot.centerX()) > .20f * gap) continue;
            float below = dot.centerY() - peer.centerY();
            if (below < .88f * gap || below > 1.58f * gap) continue;
            if (next != null || peer.maxX() - peer.minX() + 1 < .9f * gap
                    || dot.minY() - peer.maxY() < .16f * gap) return false;
            next = peer;
        }
        if (next == null || !isolatedLowerStaccato(gray, width, height, head, gap, .85f, 1.55f, .60)
                || !isolatedLowerStaccato(source, width, height, head, gap, .85f, 1.55f, .60))
            return false;
        if ((quarter || !matchingDoubleBeam(gray, source, width, height, head, next, gap))
                && !projectedDoubleBeam(gray, source, width, height, head, next, gap)) return false;
        for (var mark : DetachedDotEvidence.findDarkDotComponents(source, width, height, head, gap, 105))
            if (FloatingTremoloPairs.floatingSmallDot(mark, gap) && Math.abs(mark.centerX() - dot.centerX()) <= .12f * gap
                    && Math.abs(mark.centerY() - dot.centerY()) <= .12f * gap) return true;
        return false;
    }

    /** A wide dot beneath the following higher head belongs to its up-stem beamed attack. */
    /** A pair of centered staccatos on one rising double beam can share a dot's augmentation corridor. */
    private static boolean followingUpstemStaccatoOwnsDot(
            byte[] gray, byte[] source, int width, int height, Component head, Component dot,
            List<Component> nearby, float gap) {
        float advance = dot.centerX() - head.centerX();
        if (source == null || source.length != gray.length || gap < 10 || gap > 24
                || advance < gap * 1.9f || advance > gap * 2.3f) return false;
        Component next = null;
        for (Component peer : nearby) {
            float ascent = head.centerY() - peer.centerY();
            float below = dot.centerY() - peer.centerY();
            float centerDistance = Math.abs(peer.centerX() - dot.centerX());
            // A fourth can put the following articulation level with this head.
            // Require close centering for that wider leap and both printed marks below.
            if (ascent < gap * .92f || ascent > gap * 1.60f
                    || (ascent > gap * 1.22f && (ascent < gap * 1.38f || centerDistance > gap * .12f))
                    || below < gap * .94f || below > gap * 1.65f
                    || centerDistance > gap * (below > gap * 1.36f ? .12f : .20f)
                    || dot.minY() - peer.maxY() < Math.round(gap * .31f)) continue;
            if (next != null) return false;
            next = peer;
        }
        if (next == null
                || !filledBeamEndpointCore(gray, width, height, head, gap)
                || !filledBeamEndpointCore(source, width, height, head, gap)
                || !filledBeamEndpointCore(gray, width, height, next, gap)
                || !filledBeamEndpointCore(source, width, height, next, gap)) return false;
        float below = (dot.centerY() - next.centerY()) / gap;
        var budget = new PrintedBeamShafts.Budget(50_000);
        var left = PrintedBeamShafts.at(gray, width, height, head.centerX(), head.centerY(), gap, budget);
        var right = PrintedBeamShafts.at(gray, width, height, next.centerX(), next.centerY(), gap, budget);
        if (left.size() != 1 || right.size() != 1
                || left.get(0).direction() != -1 || right.get(0).direction() != -1
                || !WrappedEighthTriplets.matchesBeamRails(gray, width, height, left.get(0), right.get(0), gap, 2))
            return false;
        return left.equals(PrintedBeamShafts.at(source, width, height, head.centerX(), head.centerY(), gap, budget))
                && right.equals(PrintedBeamShafts.at(source, width, height, next.centerX(), next.centerY(), gap, budget))
                && WrappedEighthTriplets.matchesBeamRails(source, width, height, left.get(0), right.get(0), gap, 2)
                && isolatedLowerStaccato(gray, width, height, head, gap, .78f, 1.65f, .60)
                && isolatedLowerStaccato(source, width, height, head, gap, .78f, 1.65f, .60)
                && isolatedLowerStaccato(gray, width, height, next, gap, below - .14f, below + .14f, .60)
                && isolatedLowerStaccato(source, width, height, next, gap, below - .14f, below + .14f, .60);
    }

    private static boolean adjacentAscendingStaccato(
            byte[] gray,
            int width,
            int height,
            Component head,
            Component dot,
            List<Component> nearby,
            float gap) {
        float advance = dot.centerX() - head.centerX();
        if (gap < 8
                || advance < gap * 1.70f
                || advance > gap * 2.30f
                || head.maxX() - head.minX() + 1 < gap) return false;
        Component next = null;
        for (Component candidate : nearby) {
            float ascent = head.centerY() - candidate.centerY();
            float below = dot.centerY() - candidate.centerY();
            if (ascent < gap * .85f
                    || ascent > gap * 1.17f
                    || below < gap * .92f
                    || below > gap * 1.68f
                    || Math.abs(candidate.centerX() - dot.centerX()) > gap * .13f
                    || dot.minY() - candidate.maxY() < gap * .30f
                    || candidate.maxX() - candidate.minX() + 1 < gap) continue;
            if (next != null) return false;
            next = candidate;
        }
        if (next == null) return false;
        float below = (dot.centerY() - next.centerY()) / gap;
        boolean nextMark =
                DetachedDotEvidence.isolatedLowerStaccato(gray, width, height, next, gap, below - .12f, below + .12f);
        boolean matchingMark =
                DetachedDotEvidence.isolatedLowerStaccato(
                        gray,
                        width,
                        height,
                        head,
                        gap,
                        Math.max(.89f, below - .40f),
                        Math.min(1.81f, below + .40f));
        int[] a = attachedRawStem(gray, width, height, head, gap, 0);
        int[] b = attachedRawStem(gray, width, height, next, gap, 0);
        if (a == null || b == null || a[2] != -1 || b[2] != -1) return false;
        if (ownsPrintedPortato(gray, width, height, head, gap, 1, null)
                && ownsPrintedPortato(gray, width, height, next, gap, 1, dot)
                && sharesOneUpwardBeam(gray, width, height, head, next, gap))
            return true;
        if (nextMark
                && advance >= gap * 1.92f
                && matchingMark
                && twoSharedBeamRails(gray, width, height, a, b, gap, 1.86f, 1)) return true;

        if (advance <= gap * 2.12f
                && matchingMark
                && (nextMark
                        || isolatedLowerStaccato(
                                gray, width, height, next, gap, below - .12f, below + .12f, .75))
                && sameOctaveStaccatoStem(gray, width, height, head, a, nearby, gap) != null
                && sameOctaveStaccatoStem(gray, width, height, next, b, nearby, gap) != null
                && twoSharedBeamRails(gray, width, height, a, b, gap, 1.72f, 1)) return true;

        if (!nextMark
                || advance > gap * 2.13f
                || below > 1.28f
                || !hasAscendingStaccatoDyad(gray, width, height, head, a, nearby, gap)
                || !hasAscendingStaccatoDyad(gray, width, height, next, b, nearby, gap)
                || !twoSharedBeamRails(gray, width, height, a, b, gap, 1.65f, 1)) return false;
        if (matchingMark
                || isolatedLowerStaccato(
                        gray,
                        width,
                        height,
                        head,
                        gap,
                        Math.max(.91f, below - .24f),
                        Math.min(1.33f, below + .24f),
                        .66)) return true;
        for (var following : nearby) {
            float spacing = following.centerX() - next.centerX();
            if (spacing < gap * 1.70f
                    || spacing > gap * 2.25f
                    || Math.abs(following.centerY() - next.centerY()) > gap * .70f
                    || !isolatedLowerStaccato(
                            gray,
                            width,
                            height,
                            following,
                            gap,
                            Math.max(.91f, below - .24f),
                            Math.min(1.33f, below + .24f),
                            .66)) continue;
            int[] c = attachedRawStem(gray, width, height, following, gap, 0);
            if (c != null
                    && c[2] == -1
                    && hasAscendingStaccatoDyad(gray, width, height, following, c, nearby, gap)
                    && twoSharedBeamRails(gray, width, height, b, c, gap, 1.65f, 1)) return true;
        }
        return false;
    }

    private static boolean hasAscendingStaccatoDyad(
            byte[] gray,
            int width,
            int height,
            Component lower,
            int[] shaft,
            List<Component> nearby,
            float gap) {
        Component upper = null;
        for (var partner : nearby) {
            float separation = lower.centerY() - partner.centerY();
            if (Math.abs(lower.centerX() - partner.centerX()) > gap * .16f
                    || separation < gap * .88f
                    || separation > gap * 1.15f
                    || partner.maxX() - partner.minX() + 1 < gap) continue;
            if (upper != null) return false;
            upper = partner;
        }
        if (upper == null) return false;
        int[] peerShaft = attachedRawStem(gray, width, height, upper, gap, 0);
        return peerShaft != null
                && peerShaft[2] == -1
                && Math.abs(peerShaft[0] - shaft[0]) <= 1
                && Math.abs(peerShaft[1] - shaft[1]) <= gap * .16f;
    }

    private static Component sameOctaveStaccatoStem(
            byte[] gray,
            int width,
            int height,
            Component head,
            int[] shaft,
            List<Component> nearby,
            float gap) {
        Component peer = null;
        for (var other : nearby) {
            float spacing = (other.centerY() - head.centerY()) * shaft[2];
            if (spacing < gap * 3.32f
                    || spacing > gap * 3.76f
                    || Math.abs(other.centerX() - head.centerX()) > gap * .12f
                    || other.maxX() - other.minX() + 1 < gap) continue;
            if (peer != null) return null;
            peer = other;
        }
        if (peer == null) return null;
        var otherShaft = attachedRawStem(gray, width, height, peer, gap, 0);
        return otherShaft != null
                        && otherShaft[2] == shaft[2]
                        && Math.abs(otherShaft[0] - shaft[0]) <= 1
                        && Math.abs(otherShaft[1] - shaft[1]) <= gap * .15f
                ? peer
                : null;
    }

    private static List<Component> nextOctaveOwnsPortatoDot(
            byte[] gray,
            int width,
            int height,
            Component head,
            Component dot,
            List<Component> nearby,
            float gap) {
        float advance = dot.centerX() - head.centerX();
        if (gap < 9
                || gap > 24
                || advance < gap * 1.67f
                || advance > gap * 2.10f
                || head.maxX() - head.minX() + 1 < gap) return List.of();
        Component next = null;
        for (var other : nearby) {
            float descent = other.centerY() - head.centerY();
            float above = other.centerY() - dot.centerY();
            if (descent < gap * .36f
                    || descent > gap * .62f
                    || above < gap * .94f
                    || above > gap * 1.20f
                    || Math.abs(dot.centerX() - other.centerX()) > gap * .14f
                    || other.minY() - dot.maxY() < gap * .25f) continue;
            if (next != null) return List.of();
            next = other;
        }
        if (next == null || !ownsPrintedPortato(gray, width, height, next, gap)) return List.of();

        var a = attachedRawStem(gray, width, height, head, gap, 0);
        var b = attachedRawStem(gray, width, height, next, gap, 0);
        if (a == null
                || b == null
                || a[2] != 1
                || b[2] != 1
                || sameOctaveStaccatoStem(gray, width, height, head, a, nearby, gap) == null)
            return List.of();
        var lower = sameOctaveStaccatoStem(gray, width, height, next, b, nearby, gap);
        if (lower == null) return List.of();
        boolean currentPortato = ownsPrintedPortato(gray, width, height, head, gap);
        if (twoSharedBeamRails(gray, width, height, a, b, gap, 1.65f)) {
            return currentPortato
                            || adjoiningPortatoOctave(gray, width, height, next, b, nearby, gap, 1)
                    ? List.of(next, lower)
                    : List.of();
        }
        if (currentPortato
                && closedPaperBetweenBeamGroups(gray, width, height, a, b, gap)
                && adjoiningPortatoOctave(gray, width, height, head, a, nearby, gap, -1)
                && adjoiningPortatoOctave(gray, width, height, next, b, nearby, gap, 1))
            return List.of(next, lower);
        return List.of();
    }

    private static boolean adjoiningPortatoOctave(
            byte[] gray,
            int width,
            int height,
            Component head,
            int[] shaft,
            List<Component> nearby,
            float gap,
            int side) {
        for (var other : nearby) {
            float spacing = (other.centerX() - head.centerX()) * side;
            if (spacing < gap * 1.69f
                    || spacing > gap * 2.22f
                    || Math.abs(other.centerY() - head.centerY()) > gap * 1.12f
                    || !ownsPrintedPortato(gray, width, height, other, gap)) continue;
            var peer = attachedRawStem(gray, width, height, other, gap, 0);
            if (peer != null
                    && peer[2] == 1
                    && sameOctaveStaccatoStem(gray, width, height, other, peer, nearby, gap) != null
                    && twoSharedBeamRails(
                            gray,
                            width,
                            height,
                            side < 0 ? peer : shaft,
                            side < 0 ? shaft : peer,
                            gap,
                            1.65f)) return true;
        }
        return false;
    }

    private static boolean closedPaperBetweenBeamGroups(
            byte[] gray, int width, int height, int[] a, int[] b, float gap) {
        int left = a[0] + Math.round(gap * .34f), right = b[0] - Math.round(gap * .34f);
        int top = Math.min(a[1], b[1]) - Math.round(gap * 1.37f), bottom = Math.max(a[1], b[1]);
        return left >= 0
                && right < width
                && top >= 0
                && bottom < height
                && right - left >= gap * .85f
                && Math.abs(a[1] - b[1]) <= gap * .38f
                && grayInk(gray, width, left, right, top, bottom, 180) == 0;
    }

    /** Two disconnected printed components, a round dot and the more distant tenuto dash. */
    private static boolean ownsPrintedPortato(
            byte[] gray, int width, int height, Component head, float gap) {
        return ownsPrintedPortato(gray, width, height, head, gap, -1, null);
    }

    private static boolean ownsPrintedPortato(
            byte[] gray, int width, int height, Component head, float gap,
            int side, Component selectedDot) {
        return ownsPrintedPortato(
                gray, width, height, head.centerX(), head.centerY(), gap, side, selectedDot, .34f);
    }

    /** The connected strokes can be slightly taller in a closed double-beam group. */
    static boolean ownsAbovePortato(byte[] gray, int width, int height, float x, float y, float gap) {
        return ownsPrintedPortato(gray, width, height, x, y, gap, -1, null, .40f);
    }

    private static boolean ownsPrintedPortato(
            byte[] gray, int width, int height, float x, float y, float gap,
            int side, Component selectedDot, float maximumDashHeight) {
        int x0 = Math.round(x - gap * .96f), x1 = Math.round(x + gap * .96f);
        int y0 = Math.round(y + gap * (side < 0 ? -2.20f : .70f));
        int y1 = Math.round(y + gap * (side < 0 ? -.70f : 2.36f));
        if (gray == null || x0 < 0 || x1 >= width || y0 < 0 || y1 >= height) return false;
        RawNumeralComponents.Component dot = null, dash = null;
        var source =
                RawNumeralComponents.capture(
                        gray, width, height, x0, y0, x1, y1, 155, () -> {}, () -> {});
        for (var item : source.components()) {
            if (item.left <= x0 || item.right >= x1 || item.top <= y0 || item.bottom >= y1)
                continue;
            int w = item.right - item.left + 1, h = item.bottom - item.top + 1;
            float midX = (item.left + item.right) * .5f, midY = (item.top + item.bottom) * .5f;
            float distance = side * (midY - y) / gap;
            if (distance >= .93f
                    && distance <= 1.22f
                    && Math.abs(midX - x) <= gap * .17f
                    && w >= gap * .19f
                    && w <= gap * .46f
                    && h >= gap * .19f
                    && h <= gap * .47f
                    && Math.max(w, h) <= Math.min(w, h) * 1.62f
                    && item.size() >= w * h * .55f) {
                if (dot != null) return false;
                dot = item;
            }
            if (distance >= 1.60f
                    && distance <= (side < 0 ? 2.02f : 2.17f)
                    && Math.abs(midX - x) <= gap * .25f
                    && w >= gap * .86f
                    && w <= gap * 1.48f
                    && h >= gap * .12f
                    && h <= gap * maximumDashHeight
                    && item.size() >= w * h * .53f) {
                if (dash != null) return false;
                dash = item;
            }
        }
        if (dot == null || dash == null) return false;
        if (selectedDot != null
                && (Math.abs((dot.left + dot.right) * .5f - selectedDot.centerX()) > gap * .16f
                        || Math.abs((dot.top + dot.bottom) * .5f - selectedDot.centerY()) > gap * .16f))
            return false;
        int clearance = side < 0 ? dot.top - dash.bottom : dash.top - dot.bottom;
        return clearance >= gap * .27f && clearance <= gap * (side < 0 ? .65f : .80f);
    }

    private static boolean sharesOneUpwardBeam(
            byte[] gray, int width, int height, Component left, Component right, float gap) {
        var budget = new PrintedBeamShafts.Budget(160_000);
        var a = PrintedBeamShafts.at(gray, width, height, left.centerX(), left.centerY(), gap, budget);
        var b = PrintedBeamShafts.at(gray, width, height, right.centerX(), right.centerY(), gap, budget);
        return a.size() == 1 && b.size() == 1
                && a.get(0).direction() == -1 && b.get(0).direction() == -1
                && WrappedEighthTriplets.matchesRailBridge(
                        gray, width, height, a.get(0), b.get(0), gap, true);
    }

    /**
     * A round augmentation mark can touch both staff rules after scanning. Remove
     * the rule rows from its bounded slot and check the exposed core for ownership.
     */
    private static int staffRuleBridgedDot(
            byte[] gray, int width, int height, Component head, float gap,
            List<Component> excluded, List<Component> neighboringHeads) {
        if (gray == null || gray.length != width * height || gap < 8 || gap > 14
                || head.maxX() - head.minX() + 1 < gap * 1.12f
                || head.area() < gap * gap * .9f) return 0;
        int nominal = Math.round(head.centerY());
        int left = Math.round(head.maxX() + gap * .38f), right = Math.round(head.maxX() + gap * 1.3f);
        int flank = Math.round(gap * .67f);
        if (left - flank < 0 || right + gap * 2.6f >= width
                || nominal - gap * 1.4f < 0 || nominal + gap >= height) return 0;
        for (int x = left; x <= right; x++) {
            int top = -1, bottom = -1;
            for (int y = Math.round(nominal - gap * 1.17f);
                    y <= Math.round(nominal - gap * .66f); y++)
                if (dotRuleRow(gray, width, head, x, y, gap)) top = y;
            for (int y = Math.round(nominal - gap * .30f);
                    y <= Math.round(nominal + gap * .12f); y++)
                if (dotRuleRow(gray, width, head, x, y, gap)) {
                    bottom = y;
                    break;
                }
            if (top < 0 || bottom < 0 || bottom - top - 3 < gap * .38f
                    || bottom - top - 3 > gap * .74f) continue;
            // Skip one scan fringe row on the inner edge of each detected rule.
            int first = top + 2, last = bottom - 2;
            int firstWidth = 0, lastWidth = 0, widest = 0, area = 0;
            for (int y = first; y <= last; y++) {
                if ((gray[y * width + x] & 255) > 115
                        || (gray[y * width + x - flank] & 255) < 160
                        || (gray[y * width + x + flank] & 255) < 160) {
                    area = 0;
                    break;
                }
                int a = x, b = x;
                while (a > x - flank && (gray[y * width + a - 1] & 255) <= 115) a--;
                while (b < x + flank && (gray[y * width + b + 1] & 255) <= 115) b++;
                int run = b - a + 1;
                if (y == first) firstWidth = run;
                if (y == last) lastWidth = run;
                widest = Math.max(widest, run);
                area += run;
            }
            if (area < gap * gap * .20f || widest < gap * .43f || widest > gap * .72f
                    || Math.min(firstWidth, lastWidth) >= widest
                    || (gray[(top + 1) * width + x] & 255) > 150
                    || (gray[(bottom - 1) * width + x] & 255) > 150) continue;
            var dot = new Component(area, x - widest / 2, x + widest / 2,
                    first, last, x, (top + bottom) * .5f);
            if (excluded.stream().anyMatch(c -> c.minX() <= dot.centerX() && c.maxX() >= dot.centerX()
                            && c.minY() <= dot.centerY() && c.maxY() >= dot.centerY())
                    || DetachedDotEvidence.staccatoAtNextHead(dot, head, neighboringHeads, gap, gray, width, height, false)
                    || followingPortatoOwnsDot(gray, width, height, head, dot, neighboringHeads, gap)
                    || DetachedDotEvidence.dotOnPrintedRuleEnd(gray, width, height, dot, gap, neighboringHeads)
                    || AccidentalDotInk.matches(
                            gray, width, height, dot.minX(), dot.minY(), dot.maxX(), dot.maxY(), gap))
                continue;
            int[] stem = attachedRawStem(gray, width, height, head, gap);
            return stem != null && stem[2] == 1 ? 1 : 0;
        }
        return 0;
    }

    private static boolean dotRuleRow(
            byte[] gray, int width, Component head, int x, int y, float gap) {
        int span = Math.round(gap * 1.5f);
        int left = Math.round(head.minX() - gap * 1.7f);
        int right = Math.round(x + gap * .9f);
        return left >= 0
                && grayInk(gray, width, left, left + span, y, y, 145) >= span * .72f
                && grayInk(gray, width, right, right + span, y, y, 145) >= span * .72f;
    }

    /** At a down-step the next attack's portato dot can land in the preceding dot slot. */
    private static boolean followingPortatoOwnsDot(
            byte[] gray, int width, int height, Component head, Component dot,
            List<Component> nearby, float gap) {
        float advance = dot.centerX() - head.centerX();
        if (gap < 8 || gap > 28 || advance < gap * 1.72f || advance > gap * 2.16f
                || head.maxX() - head.minX() + 1 < gap) return false;
        Component next = null;
        for (var peer : nearby) {
            float descent = peer.centerY() - head.centerY();
            float markHeight = peer.centerY() - dot.centerY();
            if (descent < gap * .36f || descent > gap * .65f
                    || markHeight < gap * .92f || markHeight > gap * 1.24f
                    || Math.abs(peer.centerX() - dot.centerX()) > gap * .16f
                    || peer.minY() - dot.maxY() < gap * .32f
                    || peer.maxX() - peer.minX() + 1 < gap) continue;
            if (next != null) return false;
            next = peer;
        }
        if (next == null) return false;
        var owned = upperPortatoDot(gray, width, height, next, gap);
        if (owned == null || dot.maxX() < owned.left || dot.minX() > owned.right
                || dot.maxY() < owned.top || dot.minY() > owned.bottom
                || upperPortatoDot(gray, width, height, head, gap) == null) return false;
        int[] a = attachedRawStem(gray, width, height, head, gap);
        int[] b = attachedRawStem(gray, width, height, next, gap);
        return a != null && b != null && a[2] == 1 && b[2] == 1
                && twoSharedBeamRails(gray, width, height, a, b, gap, 1.71f);
    }

    private static RawNumeralComponents.Component upperPortatoDot(
            byte[] gray, int width, int height, Component head, float gap) {
        int left = Math.round(head.centerX() - gap * .90f);
        int right = Math.round(head.centerX() + gap * .90f);
        int top = Math.round(head.centerY() - gap * 1.99f);
        int bottom = Math.round(head.centerY() - gap * .80f);
        if (left < 0 || top < 0 || right >= width || bottom >= height) return null;
        var ink = RawNumeralComponents.capture(
                gray, width, height, left, top, right, bottom, 155, () -> {}, () -> {});
        RawNumeralComponents.Component dash = null, dot = null;
        for (var part : ink.components()) {
            if (part.left <= left || part.right >= right || part.top <= top || part.bottom >= bottom)
                continue;
            int w = part.right - part.left + 1, h = part.bottom - part.top + 1;
            if (Math.abs((part.left + part.right) * .5f - head.centerX()) > gap * .17f)
                continue;
            float fill = part.size() / (float) (w * h);
            if (w >= gap * .90f && w <= gap * 1.62f
                    && h <= gap * .40f && w >= h * 3.1f && fill >= .70f) {
                if (dash != null) return null;
                dash = part;
            } else if (w >= gap * .19f && w <= gap * .44f && h >= gap * .19f && h <= gap * .44f
                    && Math.max(w, h) <= Math.min(w, h) * 1.5f && fill >= .55f) {
                if (dot != null) return null;
                dot = part;
            }
        }
        if (dash == null || dot == null) return null;
        int separation = dot.top - dash.bottom;
        return separation >= gap * .12f && separation <= gap * .42f ? dot : null;
    }

    private static boolean adjacentDescendingStaccato(
            byte[] gray,
            int width,
            int height,
            Component head,
            Component dot,
            List<Component> nearby,
            float gap) {
        float advance = dot.centerX() - head.centerX();
        if (gap < 8
                || advance < gap * 1.72f
                || advance > gap * 2.08f
                || head.maxX() - head.minX() + 1 < gap) return false;
        Component next = null;
        for (Component candidate : nearby) {
            float descent = candidate.centerY() - head.centerY();
            float above = candidate.centerY() - dot.centerY();
            if (descent < gap * .37f
                    || descent > gap * .57f
                    || above < gap * .94f
                    || above > gap * 1.20f
                    || Math.abs(candidate.centerX() - dot.centerX()) > gap * .13f
                    || candidate.minY() - dot.maxY() < gap * .25f
                    || candidate.maxX() - candidate.minX() + 1 < gap) continue;
            if (next != null) return false;
            next = candidate;
        }
        if (next == null) return false;
        int[] a = attachedRawStem(gray, width, height, head, gap);
        int[] b = attachedRawStem(gray, width, height, next, gap);
        return a != null
                && b != null
                && a[2] == 1
                && b[2] == 1
                && descendingStaccatoAboveHead(gray, width, height, head, gap)
                && isolatedUpperStaccato(gray, width, height, next, gap, .93f, 1.25f)
                && twoSharedBeamRails(gray, width, height, a, b, gap, 1.72f);
    }

    /** A descending head can own an upper dot even at the opening of the next pair of rails. */
    private static boolean followingDetachedStaccatoInDoubleBeams(
            byte[] gray, int width, int height, Component head, Component dot,
            List<Component> nearby, float gap) {
        float advance = (dot.centerX() - head.centerX()) / gap;
        if (gap < 10 || gap > 25 || advance < 1.80f || advance > 2.22f
                || head.maxX() - head.minX() + 1 < gap) return false;
        Component following = null;
        for (var candidate : nearby) {
            float descent = (candidate.centerY() - head.centerY()) / gap;
            float dotHeight = (candidate.centerY() - dot.centerY()) / gap;
            if (descent < .40f || descent > .62f || dotHeight < .90f || dotHeight > 1.27f
                    || Math.abs(candidate.centerX() - dot.centerX()) > gap * .17f
                    || candidate.minY() - dot.maxY() < gap * .21f
                    || candidate.maxX() - candidate.minX() + 1 < gap) continue;
            if (following != null) return false;
            following = candidate;
        }
        if (following == null) return false;
        float dotHeight = (following.centerY() - dot.centerY()) / gap;
        if (!isolatedUpperStaccato(gray, width, height, following, gap,
                dotHeight - .10f, dotHeight + .10f)) return false;
        Component successor = null;
        for (var candidate : nearby) {
            float spacing = (candidate.centerX() - following.centerX()) / gap;
            float ascent = (following.centerY() - candidate.centerY()) / gap;
            if (spacing < 1.95f || spacing > 2.65f || ascent < .80f || ascent > 1.16f
                    || candidate.maxX() - candidate.minX() + 1 < gap) continue;
            if (successor != null) return false;
            successor = candidate;
        }
        if (successor == null) return false;
        int[] owner = attachedRawStem(gray, width, height, head, gap);
        int[] next = attachedRawStem(gray, width, height, following, gap);
        int[] after = attachedRawStem(gray, width, height, successor, gap);
        if (owner == null || next == null || after == null
                || owner[2] != 1 || next[2] != 1 || after[2] != 1
                || !twoSharedBeamRails(gray, width, height, next, after, gap, 1.72f)) return false;
        if (twoSharedBeamRails(gray, width, height, owner, next, gap, 1.72f))
            return isolatedUpperStaccato(gray, width, height, successor, gap, .80f, 1.35f);
        float beamStep = (owner[1] - next[1]) / gap;
        if (beamStep < .72f || beamStep > 1.20f
                || !isolatedUpperStaccato(gray, width, height, head, gap, .94f, 1.50f)) return false;
        Component previous = null;
        for (var candidate : nearby) {
            float spacing = (head.centerX() - candidate.centerX()) / gap;
            float ascent = (candidate.centerY() - head.centerY()) / gap;
            if (spacing < 1.95f || spacing > 2.65f || ascent < .80f || ascent > 1.16f
                    || candidate.maxX() - candidate.minX() + 1 < gap) continue;
            if (previous != null) return false;
            previous = candidate;
        }
        if (previous == null) return false;
        int[] before = attachedRawStem(gray, width, height, previous, gap);
        return before != null && before[2] == 1
                && twoSharedBeamRails(gray, width, height, before, owner, gap, 1.72f);
    }

    /** Two neighboring staccatos may straddle the turn between downward and upward beam groups. */
    private static boolean followingOpposedStemStaccatoOwnsDot(
            byte[] gray, byte[] raw, int width, int height, Component head, Component dot,
            List<Component> nearby, float gap) {
        float advance = (dot.centerX() - head.centerX()) / gap;
        float rise = (head.centerY() - dot.centerY()) / gap;
        if (raw == null || raw.length != gray.length || gap < 10 || gap > 24
                || advance < 1.48f || advance > 1.84f || rise < .36f || rise > .62f) return false;
        var following = descendingBeamNeighbor(head, nearby, gap, 1);
        if (following == null) return false;
        float alignment = (following.centerX() - dot.centerX()) / gap;
        float heightInSpace = (following.centerY() - dot.centerY()) / gap;
        if (alignment < .08f || alignment > .23f || heightInSpace < .91f || heightInSpace > 1.15f
                || following.minY() - dot.maxY() < Math.round(gap * .22f)) return false;
        var before = descendingBeamNeighbor(head, nearby, gap, -1);
        var after = descendingBeamNeighbor(following, nearby, gap, 1);
        if (before == null || after == null) return false;

        var heads = List.of(before, head, following, after);
        for (byte[] plane : new byte[][] {raw, gray}) {
            if (!isolatedUpperStaccato(plane, width, height, head, gap, 1.35f, 1.76f)
                    || !isolatedUpperStaccato(plane, width, height, following, gap,
                            heightInSpace - .10f, heightInSpace + .10f)) return false;
            var shafts = new ArrayList<PrintedBeamShafts.Shaft>(4);
            var budget = new PrintedBeamShafts.Budget(90_000);
            for (var member : heads) {
                if (!filledBeamEndpointCore(plane, width, height, member, gap)) return false;
                var owned = PrintedBeamShafts.at(plane, width, height, member.centerX(), member.centerY(), gap, budget);
                if (owned.size() != 1 || budget.refused()
                        || owned.get(0).direction() != (shafts.size() < 2 ? 1 : -1)) return false;
                shafts.add(owned.get(0));
            }
            if (!WrappedEighthTriplets.matchesBeamRails(
                            plane, width, height, shafts.get(0), shafts.get(1), gap, 2)
                    || !WrappedEighthTriplets.matchesBeamRails(
                            plane, width, height, shafts.get(2), shafts.get(3), gap, 2)) return false;
        }
        return true;
    }

    private static Component descendingBeamNeighbor(
            Component head, List<Component> nearby, float gap, int direction) {
        Component owner = null;
        for (var note : nearby) {
            float advance = (note.centerX() - head.centerX()) * direction;
            float descent = (note.centerY() - head.centerY()) * direction;
            if (advance < gap * 1.66f || advance > gap * 2.28f
                    || descent < gap * .38f || descent > gap * .64f
                    || note.maxX() - note.minX() + 1 < gap) continue;
            if (owner != null) return null;
            owner = note;
        }
        return owner;
    }

    /** Short-step staccatos over three downward, doubly beamed attacks. */
    private static boolean adjacentShortStepStaccatoRun(
            byte[] gray, int width, int height, Component head, Component dot,
            List<Component> nearby, float gap) {
        return adjacentShortStepStaccatoRun(gray, width, height, head, dot, nearby, gap, false)
                || adjacentShortStepStaccatoRun(gray, width, height, head, dot, nearby, gap, true)
                || descendingMiddleStaccato(gray, width, height, head, dot, nearby, gap);
    }

    private static boolean adjacentShortStepStaccatoRun(
            byte[] gray, int width, int height, Component head, Component dot,
            List<Component> nearby, float gap, boolean turn) {
        float advance = dot.centerX() - head.centerX();
        if (gap < 8 || gap > 26 || advance < gap * 1.76f || advance > gap * 2.20f
                || head.maxX() - head.minX() + 1 < gap) return false;
        Component following = null;
        for (var next : nearby) {
            float step = next.centerY() - head.centerY();
            float markHeight = next.centerY() - dot.centerY();
            if ((turn ? step < gap * .35f : step <= gap * .57f) || step > gap * .64f
                    || markHeight < gap * .94f || markHeight > gap * 1.22f
                    || Math.abs(next.centerX() - dot.centerX()) > gap * .13f
                    || next.minY() - dot.maxY() < gap * .25f
                    || next.maxX() - next.minX() + 1 < gap) continue;
            if (following != null) return false;
            following = next;
        }
        if (following == null) return false;
        // The next step can continue downward or turn back up. In either
        // case require a separate centered articulation above all three heads.
        Component third = null;
        for (var next : nearby) {
            float spacing = next.centerX() - following.centerX();
            float step = (next.centerY() - following.centerY()) * (turn ? -1 : 1);
            if (spacing < gap * 1.80f || spacing > gap * (turn ? 2.35f : 2.18f)
                    || step < gap * .35f || step > gap * .62f
                    || next.maxX() - next.minX() + 1 < gap) continue;
            if (third != null) return false;
            third = next;
        }
        if (third == null) return false;
        if (turn) {
            if (dot.area() < .04f * gap * gap || dot.area() > .20f * gap * gap
                    || !centeredRunDot(gray, width, height, head, gap)
                    || !centeredRunDot(gray, width, height, third, gap)) return false;
        } else if (!isolatedUpperStaccato(gray, width, height, head, gap, .94f, 1.27f)
                || !isolatedUpperStaccato(gray, width, height, following, gap, .94f, 1.27f)
                || !isolatedUpperStaccato(gray, width, height, third, gap, .94f, 1.27f)) return false;
        int[] a = attachedRawStem(gray, width, height, head, gap);
        int[] b = attachedRawStem(gray, width, height, following, gap);
        int[] c = attachedRawStem(gray, width, height, third, gap);
        if (a == null || b == null || c == null || a[2] != 1 || b[2] != 1 || c[2] != 1) return false;
        // Separately rounded stem tips and inner rails can be a pixel apart.
        // At a turn both spans must still resolve at the same scale.
        for (int i = 0; i <= (turn ? 3 : 0); i++) {
            float scale = gap + (i == 0 ? 0 : i == 1 ? -.5f : i == 2 ? .5f : 1f);
            if (twoSharedBeamRails(gray, width, height, a, b, scale, 1.72f)
                    && twoSharedBeamRails(gray, width, height, b, c, scale, 1.72f)) return true;
        }
        return false;
    }

    // A line note in a descending run has its own dot a space and a half above.
    // The next note's articulation then lies in the apparent augmentation lane.
    private static boolean descendingMiddleStaccato(byte[] gray, int width, int height,
            Component head, Component dot, List<Component> nearby, float gap) {
        float advance = dot.centerX() - head.centerX();
        if (gap < 9 || gap > 24 || advance < gap * 1.65f || advance > gap * 2.23f
                || head.centerY() - dot.centerY() < gap * .32f || head.centerY() - dot.centerY() > gap * .72f
                || dot.area() < .03f * gap * gap || dot.area() > .18f * gap * gap) return false;
        Component first = null, last = null;
        for (var n : nearby) {
            float dx = n.centerX() - head.centerX();
            float dy = (n.centerY() - head.centerY()) * Math.signum(dx);
            if (Math.abs(dx) < gap * 1.73f || Math.abs(dx) > gap * 2.43f
                    || dy < gap * .35f || dy > gap * .63f || n.maxX() - n.minX() + 1 < gap) continue;
            if (dx < 0) {
                if (first != null) return false;
                first = n;
            } else {
                if (last != null) return false;
                last = n;
            }
        }
        if (first == null || last == null || Math.abs(last.centerX() - dot.centerX()) > gap * .15f
                || last.centerY() - dot.centerY() < gap * .91f || last.centerY() - dot.centerY() > gap * 1.22f
                || last.minY() - dot.maxY() < gap * .23f
                || !centeredRunDot(gray, width, height, first, gap)
                || !centeredRunDot(gray, width, height, head, gap, 1.35f, 1.68f)) return false;
        int[] a = attachedRawStem(gray, width, height, first, gap);
        int[] b = attachedRawStem(gray, width, height, head, gap);
        int[] c = attachedRawStem(gray, width, height, last, gap);
        if (a == null || b == null || c == null || a[2] != 1 || b[2] != 1 || c[2] != 1) return false;
        for (float scale = gap; scale >= gap - 1; scale -= .5f)
            if (twoSharedBeamRails(gray, width, height, a, b, scale, 1.72f)
                    && twoSharedBeamRails(gray, width, height, b, c, scale, 1.72f)) return true;
        return false;
    }

    private static boolean centeredRunDot(byte[] gray, int width, int height, Component head, float gap) {
        return centeredRunDot(gray, width, height, head, gap, .94f, 1.27f);
    }

    private static boolean centeredRunDot(byte[] gray, int width, int height, Component head, float gap,
            float near, float far) {
        if (isolatedUpperStaccato(gray, width, height, head, gap, near, far)) return true;
        // At small scales the core may be only two pixels wide.
        int left = Math.round(head.centerX() - .53f * gap), right = Math.round(head.centerX() + .53f * gap);
        int top = Math.round(head.centerY() - (far + .38f) * gap), bottom = Math.round(head.centerY() - (near - .36f) * gap);
        if (left < 0 || top < 0 || right >= width || bottom >= height) return false;
        var marks = DetachedDotEvidence.darkDotComponentsInBox(gray, width, left, right, top, bottom, gap, 145);
        if (marks.size() != 1) return false;
        var mark = marks.get(0);
        float above = head.centerY() - mark.centerY();
        return above >= near * gap && above <= far * gap
                && Math.abs(mark.centerX() - head.centerX()) < .14f * gap
                && mark.area() >= (near > 1.3f ? Math.round(.04f * gap * gap) : .04f * gap * gap)
                && mark.area() <= .19f * gap * gap;
    }

    /** A detached core belongs to the full fingering numeral above the following attack. */
    /** A fingering that touches a slur can leave its lower bowl as an apparent dot. */
    private static boolean followingFingeringThreeOwnsDot(byte[] gray, byte[] raw, int width, int height,
            Component head, Component dot, List<Component> nearby, float gap) {
        float advance = dot.centerX() - head.centerX();
        if (raw == null || raw.length != gray.length || gap < 10 || gap > 26
                || advance < gap * 1.95f || advance > gap * 2.4f
                || head.centerY() - dot.centerY() < gap * .25f || head.centerY() - dot.centerY() > gap * .55f)
            return false;
        Component following = null;
        for (var n : nearby) {
            float descent = n.centerY() - head.centerY(), offset = n.centerX() - dot.centerX();
            if (descent < gap * .50f || descent > gap * .80f
                    || offset < gap * .12f || offset > gap * .37f
                    || n.minY() - dot.maxY() < gap * .22f || n.minY() - dot.maxY() > gap * .60f
                    || n.maxX() - n.minX() + 1 < gap * 1.1f) continue;
            if (following != null) return false;
            following = n;
        }
        return following != null
                && fingeringThreeBowl(gray, width, height, head, following, dot, gap)
                && fingeringThreeBowl(raw, width, height, head, following, dot, gap);
    }

    private static boolean fingeringThreeBowl(byte[] gray, int width, int height, Component head,
            Component following, Component dot, float gap) {
        var budget = new PrintedBeamShafts.Budget(36_000);
        var first = UpperLedgerEvidence.downShaft(gray, width, height, head, gap, budget);
        var next = UpperLedgerEvidence.downShaft(gray, width, height, following, gap, budget);
        if (first == null || next == null || !FingeringAnnotationFilter.pairedBeamRails(
                gray, width, height, first, next, gap)) return false;
        int left = Math.round(following.centerX() - gap * .91f);
        int right = Math.round(following.centerX() + gap * .66f);
        int phase = Math.round(following.centerY() - gap * 1.86f);
        int bottom = following.minY() - 1;
        if (left < 0 || right >= width || phase < 2 || bottom >= height || phase + 2 >= bottom) return false;
        int lastRead = -2;
        // Test adjacent top cuts under the touching slur. Both must retain the same lower bowl.
        for (int top = phase - 2; top <= phase + 2; top++) {
            var graph = RawNumeralComponents.capture(
                    gray, width, height, left, top, right, bottom, 205, () -> {}, () -> {});
            for (var glyph : graph.components()) {
                int w = glyph.right - glyph.left + 1, h = glyph.bottom - glyph.top + 1;
                if (glyph.left <= left || glyph.right >= right || glyph.bottom >= bottom
                        || w < gap * .66f || w > gap * 1.03f || h < gap * .90f || h > gap * 1.28f
                        || Math.abs((glyph.left + glyph.right) * .5f - following.centerX()) > gap * .24f
                        || dot.minX() < glyph.left || dot.maxX() > glyph.right || dot.minY() < glyph.top
                        || dot.maxY() > glyph.bottom || dot.centerX() > glyph.left + w * .43f
                        || dot.centerY() < glyph.top + h * .55f) continue;
                int owned = 0;
                for (int j = 0; j < glyph.size(); j++) {
                    int pixel = glyph.pixel(j), x = pixel % width, y = pixel / width;
                    if (x >= dot.minX() && x <= dot.maxX() && y >= dot.minY() && y <= dot.maxY()
                            && (gray[pixel] & 255) <= 165) owned++;
                }
                if (owned < dot.area() * .9f) continue;
                var reading = JoinedDigitTemplates.inspect(gray, width, height, new java.util.BitSet(),
                        glyph.left, glyph.top, glyph.right, glyph.bottom, () -> {});
                if (reading != null && reading.digit() == 3) {
                    if (lastRead == top - 1) return true;
                    lastRead = top;
                    break;
                }
            }
        }
        return false;
    }

    private static boolean ascendingStaccatoPair(byte[] gray, int width, int height,
            Component head, Component first, Component second, List<Component> nearby, float gap) {
        if (gap < 8 || first.centerX() - head.centerX() < gap * .85f
                || first.centerX() - head.centerX() > gap * 1.36f
                || head.maxX() - head.minX() + 1 < gap * .85f)
            return false;
        Component next = null;
        for (Component candidate : nearby) {
            float advance = candidate.centerX() - head.centerX();
            float ascent = head.centerY() - candidate.centerY();
            float below = second.centerY() - candidate.centerY();
            if (advance < gap * 1.8f || advance > gap * 2.65f
                    || ascent < gap * .78f || ascent > gap * 1.16f
                    || below < gap * .82f || below > gap * 1.18f
                    || Math.abs(second.centerX() - candidate.centerX()) > gap * .20f
                    || candidate.maxX() - candidate.minX() + 1 < gap * .90f
                    || second.minY() - candidate.maxY() < gap * .20f) continue;
            if (next != null) return false;
            next = candidate;
        }
        if (next == null) return false;
        int[] stem = attachedRawStem(gray, width, height, head, gap);
        int[] followingStem = attachedRawStem(gray, width, height, next, gap);
        return stem != null && stem[2] == -1 && followingStem != null && followingStem[2] == -1
                && DetachedDotEvidence.isolatedLowerStaccato(gray, width, height, head, gap);
    }

    private static boolean descendingStaccatoPair(byte[] gray, int width, int height,
            Component head, Component first, Component second, List<Component> nearby, float gap) {
        float dotAdvance = first.centerX() - head.centerX();
        if (gap < 8 || dotAdvance < gap || dotAdvance > gap * 1.29f
                || head.maxX() - head.minX() + 1 < gap
                || second.area() >= first.area() || second.maxY() - second.minY() > gap * .45f)
            return false;
        Component next = null;
        for (Component candidate : nearby) {
            float advance = candidate.centerX() - head.centerX();
            float descent = candidate.centerY() - head.centerY();
            float above = candidate.centerY() - second.centerY();
            if (advance < gap * 2.12f || advance > gap * 2.65f
                    || descent < gap * .37f || descent > gap * .57f
                    || above < gap * .90f || above > gap * 1.15f
                    || Math.abs(second.centerX() - candidate.centerX()) > gap * .14f
                    || candidate.maxX() - candidate.minX() + 1 < gap
                    || candidate.minY() - second.maxY() < gap * .28f) continue;
            if (next != null) return false;
            next = candidate;
        }
        if (next == null) return false;
        int[] a = attachedRawStem(gray, width, height, head, gap);
        int[] b = attachedRawStem(gray, width, height, next, gap);
        return a != null && b != null && a[2] == 1 && b[2] == 1
                && descendingStaccatoAboveHead(gray, width, height, head, gap)
                && DetachedDotEvidence.twoSharedBeamRails(gray, width, height, a, b, gap);
    }

    private static boolean descendingStaccatoAboveHead(
            byte[] gray, int width, int height, Component head, float gap) {
        return isolatedUpperStaccato(gray, width, height, head, gap, 1.37f, 1.72f);
    }

    /** A diagonal fragment can have square bounds without a rounded ink body. */
    // Restrict the extra source lookup to an upper attack over an
    // independently inked lower head. Staff lines lack the vertical depth.
    private static boolean upperDotSlot(byte[] gray, byte[] raw, int w, int h, float cx, float cy, float gap) {
        if (!(gap>=9 && gap<=32) || cx<gap || cx+2*gap>=w || cy<gap || cy+3.6f*gap>=h) return false;
        int x = Math.round(cx+1.3f*gap);
        boolean core = false;
        for (int k=-1;k<=1;k++) {
            int p = Math.round(cy+k*.5f*gap)*w+x;
            if ((gray[p]&255)<125 && (raw[p]&255)<125) core = true;
        }
        if (!core) return false;
        int side = Math.round(.25f*gap), run = 0;
        for (int y=Math.round(cy+1.4f*gap); y<cy+3.6f*gap; y++) {
            int p = y*w + Math.round(cx);
            if ((raw[p]&255)<115 && (raw[p-side]&255)<115 && (raw[p+side]&255)<115
                    && (gray[p]&255)<115) {
                if (++run>=.45f*gap) return true;
            } else run = 0;
        }
        return false;
    }

    private static boolean roundDarkDotCore(byte[] gray, int width, Component core, int threshold) {
        double sx = 0, sy = 0, sxx = 0, syy = 0, sxy = 0;
        int count = 0;
        for (int y = core.minY(); y <= core.maxY(); y++)
            for (int x = core.minX(); x <= core.maxX(); x++)
                if ((gray[y * width + x] & 255) < threshold) {
                    double dx = x - core.minX(), dy = y - core.minY();
                    sx += dx;
                    sy += dy;
                    sxx += dx * dx;
                    syy += dy * dy;
                    sxy += dx * dy;
                    count++;
                }
        if (count < 3) return false;
        double xx = sxx - sx * sx / count, yy = syy - sy * sy / count, xy = sxy - sx * sy / count;
        double spread = xx + yy;
        // Bound the principal-axis variance ratio to three, including diagonal orientation.
        return spread > 0 && 4 * ((xx - yy) * (xx - yy) + 4 * xy * xy) <= spread * spread;
    }

    // Two high notes can carry staccatos below their ledger lines, level with
    // a sustained voice. Require both printed columns even if the head mask
    // omitted the upper voice. A single remote fleck cannot displace a dot.
    private static boolean ledgerPairOwnsDot(byte[] gray, int w, int h, Component head, Component dot, float gap) {
        if (!(gap >= 9 && gap <= 28) || gray.length != (long) w * h || dot.centerX() - head.centerX() < 1.7f * gap
                || Math.abs(dot.centerY() - head.centerY()) > .4f * gap
                || dot.centerY() < 4.2f * gap || dot.centerY() + 1.2f * gap >= h
                || dot.centerX() + 3.5f * gap >= w || dot.centerX() < gap) return false;
        int x = Math.round(dot.centerX()), y = Math.round(dot.centerY());
        int unit = Math.round(gap);
        if (!ledgerDotColumn(gray, w, x, y, gap)) return false;
        for (var peer : DetachedDotEvidence.darkDotComponentsInBox(gray, w, x + unit, x + 3 * unit,
                y - unit, y + unit, gap, 115)) {
            float distance = peer.centerX() - dot.centerX();
            if (distance < 1.36f * gap || distance > 2.5f * gap
                    || Math.abs(peer.centerY() - dot.centerY()) > .32f * gap
                    || peer.area() < .06f * gap * gap || peer.area() > .3f * gap * gap
                    || peer.maxX() - peer.minX() + 1 > .6f * gap || peer.maxY() - peer.minY() + 1 > .65f * gap)
                continue;
            if (ledgerDotColumn(gray, w, Math.round(peer.centerX()), Math.round(peer.centerY()), gap)) return true;
        }
        return false;
    }

    // Read upwards from the mark. Two narrow separated ledger strokes
    // precede the deeper ink of the filled head. A staff rule has no side gap.
    private static boolean ledgerDotColumn(byte[] gray, int w, int x, int y, float gap) {
        int left = x + Math.round(.12f * gap), right = x + Math.round(.76f * gap);
        int flank = x - Math.round(.8f * gap), edge = x - Math.round(.3f * gap);
        int count = 0, previous = 0, start = 0;
        for (int offset = Math.round(.32f * gap); offset <= 3.6f * gap; offset++) {
            int row = y - offset;
            if (grayInk(gray, w, left, right, row, row, 135) >= .82f * (right - left + 1)
                    && grayInk(gray, w, flank, edge, row, row, 146) < edge - flank) {
                if (start == 0) start = offset;
                if (count == 2 && offset - start + 1 >= .48f * gap)
                    return start - previous >= .48f * gap && start - previous <= 1.38f * gap;
            } else if (start != 0) {
                int middle = (start + offset - 1) / 2;
                if (count == 2 || offset - start < .12f * gap || offset - start > .52f * gap
                        || count == 0 && (middle < .36f * gap || middle > .94f * gap)
                        || count == 1 && (middle - previous < .64f * gap || middle - previous > 1.34f * gap))
                    return false;
                previous = middle;
                start = 0;
                count++;
            }
        }
        return false;
    }

    /** Resolve isolated raw ink against local shaded paper; normal dot owners still apply. */
    private static List<Component> shadedAugmentationDots(
            byte[] gray, int width, int height, Component head, float gap) {
        int left = Math.max(0, Math.round(head.maxX() + gap * .08f));
        int right = Math.min(width - 1, Math.round(head.maxX() + gap * 2.3f));
        int top = Math.max(0, Math.round(head.centerY() - gap * 1.4f));
        int bottom = Math.min(height - 1, Math.round(head.centerY() + gap * 1.4f));
        if (left > right || top > bottom) return List.of();
        int span = right - left + 1;
        int count = span * (bottom - top + 1);
        int upperRank = (int) (count * 15L / 100) + 1;
        int first = top * width + left;
        // Confirm bright paper by rank before allocating a histogram.
        if ((gray[first + span / 2] & 255) >= 185) {
            int bright = 0;
            for (int y = top, row = first; y <= bottom; y++, row += width) {
                int hits = 0;
                for (int pixel = row, end = row + span; pixel < end; pixel++)
                    hits += ((gray[pixel] & 255) + 71) >>> 8;
                bright += hits;
                if (bright >= upperRank) return List.of();
                if (hits * 2 < span) break;
            }
        }
        int[] histogram = new int[256];
        for (int y = top, row = first; y <= bottom; y++, row += width)
            for (int pixel = row, end = row + span; pixel < end; pixel++)
                histogram[gray[pixel] & 255]++;
        int paper = 255;
        for (; paper >= 60; paper--) {
            upperRank -= histogram[paper];
            if (upperRank <= 0) break;
        }
        if (paper < 60 || paper >= 185) return List.of();
        List<Component> result = null;
        int minThreshold = Math.max(20, paper - 95);
        for (int threshold = paper - 35; threshold >= minThreshold; threshold -= 15) {
            var components = DetachedDotEvidence.findDarkDotComponents(gray, width, height, head, gap, threshold);
            if (components.isEmpty()) continue;
            if (result == null) result = new ArrayList<>();
            result.addAll(components);
        }
        return result == null ? List.of() : result;
    }

    /** Thresholding can isolate a darker fleck along a faded staff rule. */
    private static boolean fadedRuleFragment(
            byte[] gray, int width, int height, Component dot, float gap) {
        if (dot.maxY() - dot.minY() + 1 > gap * .25f) return false;
        int row = Math.round(dot.centerY()),
                flank = Math.max(2, Math.round(gap * .3f)),
                band = Math.max(1, Math.round(gap * .16f));
        if (row < flank || row + flank >= height) return false;
        int matching = 0;
        for (int line = -4; line <= 4; line++) {
            if (line == 0) continue;
            int center = Math.round(row + line * gap), supported = 0, samples = 0;
            if (center < flank + band || center + flank + band >= height) continue;
            for (int x = Math.max(0, Math.round(dot.centerX() - gap * 2f));
                    x <= Math.min(width - 1, Math.round(dot.centerX() + gap * 2f));
                    x++) {
                samples++;
                boolean ink = false;
                for (int y = center - band; y <= center + band; y++) {
                    int value = gray[y * width + x] & 255;
                    if (value <= 240
                            && (gray[(y - flank) * width + x] & 255) >= value + 12
                            && (gray[(y + flank) * width + x] & 255) >= value + 12) ink = true;
                }
                if (ink) supported++;
            }
            if (samples >= 12 && supported >= samples * .55f) matching++;
        }
        return matching >= 3;
    }
}
