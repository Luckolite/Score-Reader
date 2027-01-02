// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.AccidentalPitchCenters.flatPitchCenter;
import static io.github.luckolite.interpreter.AccidentalPitchCenters.isFlatGlyph;
import static io.github.luckolite.interpreter.AccidentalPitchCenters.isNaturalGlyph;
import static io.github.luckolite.interpreter.AccidentalPitchCenters.isSharpGlyph;
import static io.github.luckolite.interpreter.AccidentalRailEvidence.retainSeedConnectedInk;
import static io.github.luckolite.interpreter.DoubleSharpEvidence.doubleSharpBesideHead;
import static io.github.luckolite.interpreter.EnsembleKeySignatures.signatureSlice;
import static io.github.luckolite.interpreter.RasterEvidence.grayInk;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class ChordAccidentalEvidence {
    private ChordAccidentalEvidence() {}

    static boolean rawStrokeLeavesCrop(
            byte[] gray,
            int width,
            int height,
            byte[] ink,
            int w,
            int h,
            int left,
            int top,
            float gap) {
        return rawStrokeLeavesCropAtThreshold(gray, width, height, ink, w, h, left, top, gap, 224);
    }

    static boolean rawStrokeLeavesCropAtThreshold(
            byte[] gray,
            int width,
            int height,
            byte[] ink,
            int w,
            int h,
            int left,
            int top,
            float gap,
            int threshold) {
        int reach = Math.max(2, Math.round(gap * .16f));
        for (int side = -1; side <= 1; side += 2) {
            int edge = side < 0 ? 0 : h - 1;
            int startRow = top + edge + side, lastRow = top + edge + side * reach;
            if (startRow < 0 || startRow >= height || lastRow < 0 || lastRow >= height) continue;
            int edgeOffset = edge * w, first = startRow * width + left;
            int stride = side * width;
            for (int x = 0; x < w; x++) {
                if (ink[edgeOffset + x] == 0) continue;
                int count = 0, at = first + x;
                while (count < reach && (gray[at] & 255) <= threshold) {
                    count++;
                    at += stride;
                }
                if (count == reach) return true;
            }
        }
        return false;
    }

    /**
     * A complete sharp already has stronger shape evidence than a cropped raw bowl. Do not
     * reinterpret it as a flat after pitch alignment rejected it.
     */
    static List<AccidentalCandidate> rawFlatCandidates(
            byte[] labels, byte[] gray, byte[] original, int width, int height,
            List<AccidentalCandidate> candidates, Component head, List<Component> heads, float gap) {
        List<AccidentalCandidate> result = null;
        for (AccidentalCandidate candidate : candidates) {
            if (!nearFlatBowl(candidate, head, gap)
                    || isSharpGlyph(labels, width, height, candidate, gap)
                    || flatSeedPrecedesEarlierAttack(labels, gray, original, width, height,
                            candidate, head, heads, gap)) continue;
            if (result == null) result = new ArrayList<>();
            result.add(candidate);
        }
        return result == null ? List.of() : result;
    }

    /**
     * A stem/bowl reconstruction can look like a flat after the true sign and an entire
     * intermediate attack have been passed. Verify that attack's own downstem before
     * excluding its sign, so displaced chord heads cannot steal a real accidental.
     */
    private static boolean flatSeedPrecedesEarlierAttack(byte[] labels, byte[] gray, byte[] original,
            int width, int height, AccidentalCandidate seed, Component target, List<Component> heads, float gap) {
        if (seed.label() != OmrMeasurePostProcessor.CLEF_OR_KEY || gray == original
                || !sameRaster(gray, original) || gap < 13 || gap > 27) return false;
        var glyph = seed.component();
        if (target.minX() - glyph.maxX() < gap * .88f
                || glyph.maxX() - glyph.minX() + 1 > gap * .53f
                || glyph.maxY() - glyph.minY() + 1 < gap * 1.15f) return false;
        for (var prior : heads) {
            float advance = target.centerX() - prior.centerX(), descent = target.centerY() - prior.centerY();
            float gapAfterSign = prior.minX() - glyph.maxX();
            if (advance < gap * .77f || advance > gap * 1.13f
                    || descent < gap * .34f || descent > gap * .65f
                    || gapAfterSign < gap * .12f || gapAfterSign > gap * .50f
                    || target.minX() - prior.maxX() < gap * .15f
                    || Math.abs(glyph.centerY() - prior.centerY()) > gap * .37f
                    || glyph.minY() >= prior.centerY() - gap * .30f
                    || !DotRestOwnership.dotNeighborBody(gray, width, height, prior, gap)
                    || !DotRestOwnership.dotNeighborBody(original, width, height, prior, gap)) continue;
            if (separatedAttackDownstem(labels, gray, original, width, height, prior, gap)
                    && separatedAttackDownstem(labels, gray, original, width, height, target, gap)) return true;
        }
        return false;
    }

    private static boolean separatedAttackDownstem(byte[] labels, byte[] gray, byte[] original,
            int width, int height, Component head, float gap) {
        int top = Math.round(head.centerY() + gap * .46f), bottom = Math.round(head.centerY() + gap * 2.40f);
        int first = head.minX() - Math.round(gap * .12f), last = head.minX() + Math.round(gap * .20f);
        int flank = Math.round(gap * .20f), span = bottom - top + 1;
        if (top < 0 || bottom >= height || first - flank < 0 || last + flank >= width) return false;
        for (int x = first; x <= last; x++) {
            int visible = 0, semantic = 0;
            for (int y = top; y <= bottom; y++) {
                int at = y * width + x;
                if (RemoteLedgerEvidence.fourRailShaftContrast(gray, at, flank) >= 4
                        && RemoteLedgerEvidence.fourRailShaftContrast(original, at, flank) >= 4) visible++;
                if (labels[at - 1] == OmrMeasurePostProcessor.STEM_OR_REST
                        || labels[at] == OmrMeasurePostProcessor.STEM_OR_REST
                        || labels[at + 1] == OmrMeasurePostProcessor.STEM_OR_REST) semantic++;
            }
            if (visible >= span * .53f && semantic >= span * .50f) return true;
        }
        return false;
    }

    private static boolean nearFlatBowl(AccidentalCandidate seed, Component head, float gap) {
        if (seed.label() != OmrMeasurePostProcessor.CLEF_OR_KEY && seed.label() != 0) return false;
        Component c = seed.component();
        return !(c.maxX() >= head.minX()
                || head.minX() - c.maxX() > gap * 1.35f
                || c.maxX() - c.minX() + 1 < gap * .24f
                || c.maxX() - c.minX() + 1 > gap * 1.25f
                || Math.abs(c.centerY() - head.centerY()) > gap * .8f);
    }

    /** A flat's bowl can keep its accidental label while its tall spine is labelled as a stem. */
    static boolean rawFlatFromBowl(
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap) {
        return recoverFlatFromBowl(gray, width, height, candidates, head, gap, 180)
                || recoverFlatFromBowl(gray, width, height, candidates, head, gap, 225)
                || recoverFlatFromBowl(gray, width, height, candidates, head, gap, 235);
    }

    // A pale staff crossing may leave a thin, separately labelled upper spine.
    // Require a single pole above the bowl and its original hollow below it.
    static boolean detachedFlatPole(byte[] labels, byte[] ink, int w, int h,
            int left, int right, int top, int bottom, float y, float gap) {
        if (!(gap >= 10 && gap <= 26 && left > 0 && right < w && y > 2 * gap && bottom < h
                && top < y - .39f * gap && top > y - .8f * gap && bottom > y + .38f * gap
                && bottom < y + .85f * gap && right - left > .62f * gap && right - left < 1.08f * gap))
            return false;
        int split = left + Math.round(.32f * (right - left)), pole = 0, start = top;
        for (int row = top - 1; row >= y - 1.8f * gap; row--) {
            boolean dark = false;
            for (int x = left; x <= right; x++) {
                int i = row * w + x;
                if (labels[i] != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
                if (x > split) return false;
                if ((ink[i] & 255) < 210) dark = true;
            }
            if (dark) {
                pole++;
                start = row;
            }
        }
        if (pole < .65f * gap || start > y - 1.34f * gap) return false;
        int area = 0;
        for (int row = start; row <= bottom; row++)
            for (int x = left; x <= right; x++)
                if (labels[row * w + x] == OmrMeasurePostProcessor.CLEF_OR_KEY) area++;
        var box = new Component(area, left, right, start, bottom,
                (left + right) * .5f, (start + bottom) * .5f);
        var sign = new AccidentalCandidate(box, OmrMeasurePostProcessor.CLEF_OR_KEY);
        if (!AccidentalPitchCenters.isFlatGlyphCore(labels, w, h, sign, gap)
                || Math.abs(AccidentalPitchCenters.flatPitchCenterCore(labels, w, sign, gap) - y) > .28f * gap) return false;
        int open = 0, foot = 0;
        for (int row = top; row <= bottom; row++) {
            int x = left + Math.round(.43f * (right - left));
            int center = ink[row * w + x] & 255;
            if (row < y && center > 200 && grayInk(ink, w, left, split, row, row, center - 30) >= 1
                    && grayInk(ink, w, right - Math.round(.2f * gap), right, row, row, 145) >= 2) open++;
            if (row > y + .32f * gap && grayInk(ink, w, left, split, row, row, 170) >= 2
                    && grayInk(ink, w, x + 1, right, row, row, 200) == 0) foot++;
        }
        return open >= .19f * gap && foot >= .1f * gap;
    }

    // A crossing rule can join the semantic bowl to the barline. Retain the
    // labelled bowl and restore only a continuous, independently visible pole.
    private static boolean ruledFlatBowl(byte[] labels, byte[] plane, int w, int h,
            Component box, float y, float gap) {
        if (gap < 10 || gap > 26 || box.minX() < 2 || box.maxX()+2 >= w
                || box.minY() < 2 || box.maxY()+2 >= h || y < 2.5f*gap || y+1.5f*gap >= h || y-box.minY() > .82f*gap
                || box.maxY()-y < .4f*gap || box.maxY()-y > .96f*gap) return false;
        if (detachedFlatPole(labels, plane, w, h, box.minX(), box.maxX(), box.minY(), box.maxY(), y, gap)) return true;
        int cut = AccidentalOwnership.signCut(plane,w,box,.46f);
        if (cut < 0) return false;
        int left = box.minX(), right = box.maxX();
        int top = Math.round(y-1.35f*gap), last = Math.round(y-.65f*gap);
        int width = right-left+1, height = box.maxY()-top+1;
        int split = left + Math.round(width*.43f);
        int sole = 0;
        for (int row = top; row <= last; row++) {
            if (grayInk(plane,w,left,split,row,row,cut) >= 2
                    && grayInk(plane,w,split+1,right,row,row,cut) == 0) sole++;
        }
        if (sole < .45f*gap) return false;
        int poles = 0;
        byte[] ink = new byte[width*height];
        for (int x = left; x <= right; x++) {
            int upper = 0, lower = 0;
            for (int row = Math.round(y-2.25f*gap); row <= y-1.65f*gap; row++)
                if ((plane[row*w+x]&255) < cut) upper++;
            for (int row = Math.round(y+.96f*gap); row <= y+1.28f*gap; row++)
                if ((plane[row*w+x]&255) < cut) lower++;
            if (upper > .21f*gap || lower > .20f*gap) return false;
            int span = 0;
            if (x <= split)
                for (int row = top; row <= Math.round(y-.2f*gap); row++)
                    if ((plane[row*w+x]&255) < cut) span++;
            boolean pole = span >= .99f*gap;
            if (pole) poles++;
            for (int row = top; row <= box.maxY(); row++) {
                int i = row*w+x;
                if ((pole || labels[i] == OmrMeasurePostProcessor.CLEF_OR_KEY) && (plane[i]&255) < cut)
                    ink[(row-top)*width+x-left] = OmrMeasurePostProcessor.SYMBOL;
            }
        }
        if (poles < 2 || poles > .42f*gap) return false;
        var body = retainSeedConnectedInk(ink,width,height,box,left,top);
        if (body == null) return false;
        var sign = new AccidentalCandidate(body,OmrMeasurePostProcessor.SYMBOL);
        return isFlatGlyph(ink,width,height,sign,gap)
                && !isNaturalGlyph(ink,width,height,sign,gap) && !isSharpGlyph(ink,width,height,sign,gap)
                && Math.abs(top+flatPitchCenter(ink,width,sign,gap)-y) < .32f*gap;
    }

    /** A flat may retain only its bowl when the pole crosses a rule or a beamed stem. */
    static boolean flatBowlWithCrossingInk(
            byte[] labels,
            byte[] gray, byte[] original,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap) {
        if (gray == null || gray.length != width * height) return false;
        for (AccidentalCandidate seed : candidates) {
            if (seed.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
            Component c = seed.component();
            int bowlHeight = c.maxY() - c.minY() + 1, bowlWidth = c.maxX() - c.minX() + 1;
            if (c.maxX() >= head.minX()
                    || head.minX() - c.maxX() > gap * .45f
                    || bowlWidth < gap * .7f
                    || bowlWidth > gap * 1.1f
                    || bowlHeight < Math.round(gap * 1.1f)
                    || bowlHeight > Math.round(gap * 1.8f)
                    || Math.abs(c.centerY() - head.centerY()) > gap * .25f) continue;
            if (original != gray && sameRaster(gray,original)
                    && !isSharpGlyph(labels,width,height,seed,gap)
                    && !isNaturalGlyph(labels,width,height,seed,gap)
                    && ruledFlatBowl(labels,gray,width,height,c,head.centerY(),gap)
                    && ruledFlatBowl(labels,original,width,height,c,head.centerY(),gap)) return true;
            if (bowlHeight > Math.round(gap * 1.5f)) continue;
            int stemInk = 0, beamInk = 0;
            int xLeft = Math.max(0, c.minX()),
                    xRight = Math.min(width - 1, c.minX() + Math.max(2, Math.round(gap * .2f)));
            int top = Math.max(0, Math.round(c.minY() - gap * 3.6f));
            for (int y = top; y < c.minY() - Math.round(gap * .5f); y++)
                for (int x = xLeft; x <= xRight; x++) {
                    byte label = labels[y * width + x];
                    if (label == OmrMeasurePostProcessor.STEM_OR_REST) stemInk++;
                    if (label == OmrMeasurePostProcessor.SYMBOL) beamInk++;
                }
            if (stemInk < gap * .8f || beamInk < 2) continue;
            int margin = Math.max(1, Math.round(gap * .16f));
            int left = Math.max(0, c.minX() - margin),
                    right = Math.min(width - 1, Math.min(c.maxX() + margin, head.minX() - 2));
            int cropTop = Math.max(0, Math.round(head.centerY() - gap * 1.9f));
            int bottom = Math.min(height - 1, Math.round(head.centerY() + gap * .8f));
            int w = right - left + 1, h = bottom - cropTop + 1;
            if (w <= 0 || h <= 0) continue;
            byte[] ink =
                    flatInkAtThreshold(gray, width, height, left, right, cropTop, bottom, gap, 180);
            clearCrossingBeamInk(ink, labels, width, left, cropTop, w, h, c, gap, candidates);
            Component connected = retainSeedConnectedInk(ink, w, h, c, left, cropTop);
            if (connected == null) continue;
            var glyph = new AccidentalCandidate(connected, OmrMeasurePostProcessor.SYMBOL);
            if (isNaturalGlyph(ink, w, h, glyph, gap)
                    || isSharpGlyph(ink, w, h, glyph, gap)
                    || !isFlatGlyph(ink, w, h, glyph, gap)
                    || Math.abs(cropTop + flatPitchCenter(ink, w, glyph, gap) - head.centerY())
                            > gap * .45f) continue;
            byte[] fullInk =
                    flatInkAtThreshold(gray, width, height, left, right, cropTop, bottom, gap, 235);
            clearCrossingBeamInk(fullInk, labels, width, left, cropTop, w, h, c, gap, candidates);
            Component full = retainSeedConnectedInk(fullInk, w, h, c, left, cropTop);
            if (full == null) continue;
            var fullGlyph = new AccidentalCandidate(full, OmrMeasurePostProcessor.SYMBOL);
            if (isNaturalGlyph(fullInk, w, h, fullGlyph, gap)
                    || isSharpGlyph(fullInk, w, h, fullGlyph, gap)
                    || separatedUpperFlatStrokes(fullInk, w, full, gap)) continue;
            return true;
        }
        return false;
    }

    /**
     * Recover faded spines only with a semantic bowl and the complete flat shape. Disconnected
     * neighboring marks cannot supply strokes or clip the accidental.
     */
    private static boolean recoverFlatFromBowl(
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap,
            int threshold) {
        if (gray == null || gray.length != width * height) return false;
        for (AccidentalCandidate seed : candidates) {
            if (!nearFlatBowl(seed, head, gap)) continue;
            Component c = seed.component();
            int margin = Math.max(1, Math.round(gap * .16f));
            int left = Math.max(0, c.minX() - margin),
                    right = Math.min(width - 1, Math.min(c.maxX() + margin, head.minX() - 2));
            int top = Math.max(0, Math.round(head.centerY() - gap * 2.7f)),
                    bottom = Math.min(height - 1, Math.round(head.centerY() + gap * .8f));
            int w = right - left + 1, h = bottom - top + 1;
            if (w <= 0 || h <= 0) continue;
            byte[] ink =
                    flatInkAtThreshold(
                            gray, width, height, left, right, top, bottom, gap, threshold);
            // An arpeggio arrow or another tall mark can resemble a flat when clipped.
            // Its printed stroke must finish inside the inspected column.
            Component connected = retainSeedConnectedInk(ink, w, h, c, left, top);
            // Reinspect a laterally clipped seed using the maximum accepted flat width.
            // With padding >= 1.75 gaps, a seed-connected component reaching either
            // interior side would exceed isFlatGlyphCore's 1.75-gap width bound.
            // Read past the target-head bound: separate ink is discarded by ownership.
            if (connected != null && (connected.minX() == 0 || connected.maxX() == w - 1)) {
                int padding = Math.max(margin, (int) Math.ceil(gap * 1.75f));
                left = Math.max(0, c.minX() - padding);
                right = Math.min(width - 1, c.maxX() + padding);
                w = right - left + 1;
                ink =
                        flatInkAtThreshold(
                                gray, width, height, left, right, top, bottom, gap, threshold);
                connected = retainSeedConnectedInk(ink, w, h, c, left, top);
            }
            if (connected == null
                    || rawStrokeLeavesCropAtThreshold(
                            gray,
                            width,
                            height,
                            ink,
                            w,
                            h,
                            left,
                            top,
                            gap,
                            Math.max(224, threshold))) continue;
            var glyph = new AccidentalCandidate(connected, OmrMeasurePostProcessor.SYMBOL);
            if (!isNaturalGlyph(ink, w, h, glyph, gap)
                    && !isSharpGlyph(ink, w, h, glyph, gap)
                    && isFlatGlyph(ink, w, h, glyph, gap)
                    && Math.abs(top + flatPitchCenter(ink, w, glyph, gap) - head.centerY())
                            <= gap * .45f) {
                // An intermediate cutoff must not hide a faint second spine or
                // a continued stroke that disproves the complete flat shape.
                if (threshold == 225) {
                    byte[] fullInk =
                            flatInkAtThreshold(
                                    gray, width, height, left, right, top, bottom, gap, 235);
                    Component full = retainSeedConnectedInk(fullInk, w, h, c, left, top);
                    if (full == null
                            || rawStrokeLeavesCropAtThreshold(
                                    gray, width, height, fullInk, w, h, left, top, gap, 235))
                        continue;
                    var fullGlyph = new AccidentalCandidate(full, OmrMeasurePostProcessor.SYMBOL);
                    if (isNaturalGlyph(fullInk, w, h, fullGlyph, gap)
                            || isSharpGlyph(fullInk, w, h, fullGlyph, gap)
                            || separatedUpperFlatStrokes(fullInk, w, full, gap)) continue;
                }
                return true;
            }
        }
        return false;
    }

    /** A light second upright must not disappear when recovering a flat's darker spine. */
    private static boolean separatedUpperFlatStrokes(
            byte[] ink, int width, Component glyph, float gap) {
        int end = glyph.minY() + Math.max(2, Math.round((glyph.maxY() - glyph.minY() + 1) * .45f));
        int required = Math.max(2, (int) Math.ceil((end - glyph.minY()) * .68f));
        int separation = Math.max(2, Math.round(gap * .2f));
        int last = -1;
        for (int x = glyph.minX(); x <= glyph.maxX(); x++) {
            int count = 0;
            for (int y = glyph.minY(), at = y * width + x;
                    count < required && required - count <= end - y;
                    y++, at += width) {
                if (ink[at] != 0) count++;
            }
            if (count < required) continue;
            if (last >= 0 && x - last > separation) return true;
            last = x;
        }
        return false;
    }

    static byte[] flatInkAtThreshold(
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            int top,
            int bottom,
            float gap,
            int threshold) {
        int w = right - left + 1, h = bottom - top + 1;
        byte[] ink = new byte[w * h];
        int reach = Math.max(3, Math.round(gap * .6f)), probe = Math.max(2, Math.round(gap * .2f));
        int start = Math.max(0, left - reach), end = Math.min(width - 1, right + reach);
        int outside = left - start + end - right;
        float required = outside * .8f;
        int probeOffset = probe * width;
        for (int y = top; y <= bottom; y++) {
            int row = y * width;
            int dark = 0;
            for (int p = row + start; p < row + left; p++)
                if ((gray[p] & 255) <= threshold) dark++;
            for (int p = row + right + 1; p <= row + end; p++)
                if ((gray[p] & 255) <= threshold) dark++;
            boolean rule = outside > 0 && dark >= required;
            if (rule && (y < probe || y + probe >= height)) continue;
            int source = row + left, dest = (y - top) * w;
            if (rule) {
                for (int x = 0; x < w; x++) {
                    int p = source + x;
                    if ((gray[p] & 255) <= threshold
                            && (gray[p - probeOffset] & 255) <= threshold
                            && (gray[p + probeOffset] & 255) <= threshold)
                        ink[dest + x] = OmrMeasurePostProcessor.SYMBOL;
                }
            } else {
                for (int x = 0; x < w; x++)
                    if ((gray[source + x] & 255) <= threshold)
                        ink[dest + x] = OmrMeasurePostProcessor.SYMBOL;
            }
        }
        return ink;
    }

    /**
     * Raster rounding can make a beamed grace group nearly one staff space tall. Only admit these
     * larger candidates with shortened stems; the caller also requires a group and a substantially
     * larger principal for every member.
     */
    static boolean roundedBeamedGraceHead(
            DetectedNote n, byte[] gray, int width, int height) {
        if (n.head().maxX() - n.head().minX() + 1 > Math.round(n.staffGap() * 1.10f)
                || n.head().maxY() - n.head().minY() + 1 > Math.round(n.staffGap())
                || n.head().area() > n.staffGap() * n.staffGap() * .80f
                || n.event().augmentationDots() != 0
                || n.event().beamCount() < 1
                || n.event().unbeamedDurationBeats() >= ScoreNoteEvent.DURATION_HALF) return false;
        int[] stem = attachedRawStem(gray, width, height, n.head(), n.staffGap() * .65f);
        return stem != null && Math.abs(stem[1] - n.head().centerY()) <= n.staffGap() * 3.1f;
    }

    /** Returns a local accidental immediately left of this head, or key-signature fallback. */
    /** Separate touching chord accidentals only when both pieces explain distinct chord heads. */
    static List<AccidentalCandidate> splitTouchingChordAccidentals(
            byte[] labels,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            List<Component> heads,
            List<Staff> staffs) {
        List<AccidentalCandidate> result = new ArrayList<>(candidates);
        for (AccidentalCandidate candidate : candidates) {
            Component box = candidate.component();
            Staff staff = nearestHeadStaff(staffs, box.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            int glyphWidth = box.maxX() - box.minX() + 1, glyphHeight = box.maxY() - box.minY() + 1;
            if (glyphWidth < gap * 1.65f
                    || glyphWidth > gap * 3.8f
                    || glyphHeight < gap * 2f
                    || glyphHeight > gap * 5.5f
                    || isNaturalGlyph(labels, width, height, candidate, gap)
                    || isSharpGlyph(labels, width, height, candidate, gap)
                    || isFlatGlyph(labels, width, height, candidate, gap)) continue;
            AccidentalCandidate bestLeft = null, bestRight = null;
            int bestBridges = Integer.MAX_VALUE, bestArea = 0;
            int margin = Math.max(2, (int) Math.ceil(gap * .45f));
            for (int cut = box.minX() + margin; cut < box.maxX() - margin; cut++) {
                AccidentalCandidate left = signatureSlice(labels, width, candidate, box.minX(), cut);
                AccidentalCandidate right =
                        signatureSlice(labels, width, candidate, cut + 1, box.maxX());
                if (left == null || right == null) continue;
                int retained = left.component().area() + right.component().area();
                if (retained < box.area() * .90f) continue;
                Component leftHead =
                        chordAccidentalHead(labels, width, height, left, heads, staffs, staff);
                if (leftHead == null) continue;
                Component rightHead =
                        chordAccidentalHead(labels, width, height, right, heads, staffs, staff);
                if (rightHead == null
                        || leftHead == rightHead
                        || Math.abs(leftHead.centerX() - rightHead.centerX()) > gap * .70f
                        || Math.abs(leftHead.centerY() - rightHead.centerY()) < gap * .45f) continue;
                int bridges = 0;
                for (int y = box.minY(); y <= box.maxY(); y++)
                    if (candidate.matches(labels[y * width + cut])
                            && candidate.matches(labels[y * width + cut + 1])) bridges++;
                if (bridges < bestBridges || (bridges == bestBridges && retained > bestArea)) {
                    bestBridges = bridges;
                    bestArea = retained;
                    bestLeft = left;
                    bestRight = right;
                }
            }
            if (bestLeft != null) {
                result.add(bestLeft);
                result.add(bestRight);
            }
        }
        return result;
    }

    // A staff rule can join staggered signs into one mask. Preserve each sign's
    // two uninterrupted spines and require the opposing natural/sharp profiles.
    private record SignSpine(int x, int top, int bottom) {}

    private static boolean opposingSigns(byte[] gray, byte[] raw, int width, Component box,
            ExactComponentMembers.Collector members, List<Component> heads, List<Staff> staffs, Staff staff,
            Map<Component, WrittenAccidentalChoice> separated) {
        float gap = staff.gap;
        int w = box.maxX() - box.minX() + 1, h = box.maxY() - box.minY() + 1;
        if (gap < 9 || gap > 20 || w < 1.8f * gap || w > 2.7f * gap || h < 4.2f * gap || h > 6.3f * gap
                || raw == null || gray == null || raw.length != gray.length || members == null) return false;
        var foot = members.producerFootprint(box, new ExactComponentMembers.Budget(8192, 32768));
        if (foot == null || foot.originalIdentity() != box || foot.parentIdentity() != null) return false;
        var mask = new boolean[w * h];
        var pixels = foot.pixels();
        for (int pixel : pixels)
            mask[(pixel / width - box.minY()) * w + pixel % width - box.minX()] = true;
        var stems = new SignSpine[4];
        int count = 0, start = -1;
        for (int x = 0; x < w; x++) {
            int top = 0, best = 0, end = 0;
            for (int y = 0; y < h; y++) {
                if (!mask[y * w + x]) top = y + 1;
                else if (y + 1 - top > best) {
                    best = y + 1 - top;
                    end = y;
                }
            }
            if (best < gap * 2.05f) {
                start = -1;
                continue;
            }
            // A tilted inner pair can touch in x while their vertical runs
            // end at opposite sides of the same staff rule.
            if (start >= 0 && count == 2 && box.minY() + end < stems[1].top + .35f * gap) start = -1;
            if (start == -1) {
                if (count == 4) return false;
                start = x;
                count++;
            }
            if (x - start > gap * .45f) return false;
            var prior = stems[count - 1];
            if (prior == null || best > prior.bottom - prior.top + 1)
                stems[count - 1] = new SignSpine(box.minX() + x, box.minY() + end + 1 - best, box.minY() + end);
        }
        if (count != 4) return false;
        int lower = signProfile(stems[0], stems[1], gray, raw, width, gap);
        int upper = signProfile(stems[2], stems[3], gray, raw, width, gap);
        if (lower == ScoreNoteEvent.ACCIDENTAL_NATURAL && upper < 0
                && stems[2].top - stems[3].top > .72f * gap) {
            // Only extend a truncated tip through continuous ink in both planes.
            var s = stems[2];
            int y = s.top;
            while (y > stems[3].top && s.top - y < .75f * gap) {
                int p = (y - 1) * width + s.x;
                if ((gray[p] & 255) >= 140 || (raw[p] & 255) >= 140) break;
                y--;
            }
            if (s.top - y >= .22f * gap) {
                stems[2] = new SignSpine(s.x, y, s.bottom);
                upper = signProfile(stems[2], stems[3], gray, raw, width, gap);
            }
        }
        if (lower < 0 || upper < 0 || lower == upper) return false;
        float low = (stems[0].top + stems[0].bottom + stems[1].top + stems[1].bottom) * .25f;
        float high = (stems[2].top + stems[2].bottom + stems[3].top + stems[3].bottom) * .25f;
        if (low - high < gap * 1.35f || low - high > gap * 2.8f) return false;
        Component a = null, b = null;
        for (var head : heads) {
            if (head.minX() < box.maxX() || head.minX() > box.maxX() + gap * .9f) continue;
            if (Math.abs(head.centerY() - low) <= gap * .45f) {
                if (a != null) return false;
                a = head;
            } else if (Math.abs(head.centerY() - high) <= gap * .45f) {
                if (b != null) return false;
                b = head;
            } else if (head.centerY() > high && head.centerY() < low) return false;
        }
        if (a == null || b == null
                || a.centerY() - b.centerY() < gap * 1.25f || a.centerY() - b.centerY() > gap * 2.55f
                || separated.containsKey(a) || separated.containsKey(b)) return false;
        var lowerStaff = nearestHeadStaff(staffs, a.centerY());
        var upperStaff = nearestHeadStaff(staffs, b.centerY());
        // A tilted dyad can cross the midpoint between two solo systems.
        // Bind its signs only if both rasters prove a single uninterrupted stem.
        boolean split = lowerStaff != staff || upperStaff != staff;
        if (split && (lowerStaff == null || upperStaff == null || lowerStaff == upperStaff
                || lowerStaff != staff && upperStaff != staff || lowerStaff.count != 1 || upperStaff.count != 1
                || upperStaff.bottom >= b.centerY() || lowerStaff.top <= a.centerY()
                || Math.abs(lowerStaff.gap - upperStaff.gap) > gap * .15f)) return false;
        if ((split || Math.abs(a.centerX() - b.centerX()) > gap * .18f)
                && !tiltedSignShaft(gray, raw, width, a, b, gap)) return false;
        int cut = (stems[1].x + stems[2].x) / 2;
        Component left = null, right = null;
        for (int side = 0; side < 2; side++) {
            int n = 0, minX = box.maxX(), maxX = box.minX(), minY = box.maxY(), maxY = box.minY();
            for (int p : pixels) {
                int x = p % width, y = p / width;
                if ((x <= cut) != (side == 0)) continue;
                minX = Math.min(x, minX);
                minY = Math.min(y, minY);
                maxX = Math.max(x, maxX);
                maxY = Math.max(y, maxY);
                n++;
            }
            var mark = new Component(n, minX, maxX, minY, maxY, (minX + maxX) * .5f, (minY + maxY) * .5f);
            if (side == 0) left = mark;
            else right = mark;
        }
        separated.put(a, new WrittenAccidentalChoice(lower, left, a, 1, 1, false));
        separated.put(b, new WrittenAccidentalChoice(upper, right, b, 1, 1, false));
        return true;
    }

    static boolean tiltedSignShaft(byte[] gray, byte[] raw, int width,
            Component lower, Component upper, float gap) {
        float dx = lower.centerX() - upper.centerX();
        if (Math.abs(dx) > .48f * gap || upper.centerX() < gap || lower.centerX() < gap) return false;
        for (int k = 4; k <= 8; k++) {
            int hits = 0;
            for (int i = 0; i <= 20; i++) {
                float f = i * .05f;
                int p = Math.round(upper.centerY() + f * (lower.centerY() - upper.centerY())) * width
                        + Math.round(upper.centerX() + f * dx - k * .1f * gap);
                if ((gray[p] & 255) < 145 && (raw[p] & 255) < 145) hits++;
            }
            if (hits >= 19) return true;
        }
        return false;
    }

    private static int signProfile(SignSpine a, SignSpine b, byte[] gray, byte[] raw, int width, float gap) {
        int dx = b.x - a.x;
        if (dx < gap * .40f || dx > gap * .9f
                || Math.max(a.bottom - a.top, b.bottom - b.top) > 3.75f * gap) return -1;
        int top = b.top - a.top, bottom = b.bottom - a.bottom;
        boolean natural = top >= Math.round(.46f * gap) && bottom >= Math.round(.46f * gap) && Math.max(top, bottom) <= gap;
        boolean sharp = top <= .12f * gap && bottom <= .12f * gap && Math.min(top, bottom) >= -.72f * gap;
        if (!natural && !sharp) return -1;
        int mid = Math.round((a.top + b.top + a.bottom + b.bottom) * .25f);
        for (byte[] plane : new byte[][]{gray, raw}) {
            for (var stem : new SignSpine[]{a, b}) {
                int dark = 0;
                for (int y = stem.top + 2; y <= stem.bottom - 2; y++) {
                    int p = y * width + stem.x;
                    if (Math.min(plane[p] & 255, Math.min(plane[p - 1] & 255, plane[p + 1] & 255)) < 130) dark++;
                }
                if (dark < (stem.bottom - stem.top - 3) * .88f) return -1;
            }
        }
        // A blurred stem may shift a narrow sharp's opening by one pixel.
        // Require residual contrast on axis and a common clear column.
        int x = (a.x + b.x + 1) / 2;
        int contrast = signCounter(gray, raw, width, x, mid, gap);
        if (contrast < 24 && (!sharp || contrast < 16 || dx < 6
                || Math.max(signCounter(gray, raw, width, x-1, mid, gap),
                        signCounter(gray, raw, width, x+1, mid, gap)) < 24)) return -1;
        return natural ? ScoreNoteEvent.ACCIDENTAL_NATURAL : ScoreNoteEvent.ACCIDENTAL_SHARP;
    }

    private static int signCounter(byte[] gray, byte[] raw, int width, int x, int mid, float gap) {
        return Math.min(signContrast(gray, width, x, mid, gap), signContrast(raw, width, x, mid, gap));
    }

    private static int signContrast(byte[] plane, int width, int x, int mid, float gap) {
        int above = 255, below = 255, seam = 0;
        for (int d = 0; d <= .84f * gap; d++) {
            int up = plane[(mid - d) * width + x] & 255, down = plane[(mid + d) * width + x] & 255;
            if (d <= .26f * gap) seam = Math.max(seam, Math.max(up, down));
            if (d >= .34f * gap) {
                above = Math.min(above, up);
                below = Math.min(below, down);
            }
        }
        return seam - Math.max(above, below);
    }

    // A staff line through a chord may connect signs in two dimensions.
    // A vertical opening removes thin horizontal bridges. Keep the source
    // labels intact and require a distinct chord member for every sign.
    /** Preserve a complete flat before a nearby same-label speck can enlarge its box. */
    static void retainFlatSeeds(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            List<AccidentalCandidate> seeds, List<AccidentalCandidate> joined, List<Staff> staffs) {
        if (!sameRaster(gray, raw) || gray == raw || gray.length != (long) width * height) return;
        var retained = new IdentityHashMap<Component, Boolean>();
        for (var sign : joined) retained.put(sign.component(), true);
        for (var seed : seeds) {
            if (seed.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
            var box = seed.component();
            var staff = nearestHeadStaff(staffs, box.centerY());
            if (staff == null || box.maxY() - box.minY() < staff.gap * 1.5f
                    || box.maxY() - box.minY() > staff.gap * 3.2f || retained.containsKey(box)) continue;
            if (isFlatGlyph(labels, width, height, seed, staff.gap)
                    && corroboratedFlat(labels, gray, raw, width, height, seed, staff.gap)) joined.add(seed);
        }
    }

    private static boolean corroboratedFlat(byte[] labels, byte[] gray, byte[] raw, int width,
            int height, AccidentalCandidate seed, float gap) {
        var box = seed.component();
        int w = box.maxX() - box.minX() + 1, h = box.maxY() - box.minY() + 1;
        if (gap < 7 || gap > 32 || box.minX() < 2 || box.minY() < 2 || box.maxX() >= width - 2
                || box.maxY() >= height - 2 || w < gap * .45f || w > gap * 1.48f
                || h < gap * 1.5f || h > gap * 3.3f
                || isSharpGlyph(labels, width, height, seed, gap)
                || isNaturalGlyph(labels, width, height, seed, gap)) return false;
        boolean overfilled = !isFlatGlyph(labels, width, height, seed, gap);
        byte[] ink = overfilled ? new byte[w * h] : null;
        for (byte[] plane : new byte[][]{gray, raw}) {
            if (ink != null) java.util.Arrays.fill(ink, (byte) 0);
            int cut = AccidentalOwnership.signCut(plane, width, box);
            if (cut < 0) return false;
            int[] columns = new int[w];
            int area = 0, upper = 0, bowl = 0;
            for (int y = 0; y < h; y++) {
                int reach = -1;
                for (int x = 0; x < w; x++) {
                    int q = (box.minY() + y) * width + box.minX() + x;
                    if (labels[q] != seed.label() || (plane[q] & 255) > cut) continue;
                    if (ink != null) ink[y * w + x] = seed.label();
                    columns[x]++;
                    area++;
                    reach = x;
                }
                if (reach < w * .55f) continue;
                if (y < h * .30f) upper++;
                if (y >= h * .42f && y < h * .90f) bowl++;
            }
            if (overfilled) {
                var isolated = new AccidentalCandidate(new Component(area, 0, w - 1, 0, h - 1,
                        box.centerX() - box.minX(), box.centerY() - box.minY()), seed.label());
                if (!AccidentalPitchCenters.isFlatGlyphCore(ink, w, h, isolated, gap)) return false;
            }
            int spine = 0;
            for (int x = 0; x < w * .45f; x++) spine = Math.max(spine, columns[x]);
            if (area < box.area() * .55f || spine < h * .68f
                    || upper > h * .14f || bowl < h * .24f) return false;
        }
        return true;
    }

    /** A staff line can join a flat bowl to the upper end of the next natural. */
    private static boolean staggeredFlatNatural(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            AccidentalCandidate parent, List<Component> heads, List<Staff> staffs, Staff staff,
            Map<Component, WrittenAccidentalChoice> separated, ExactComponentMembers.Collector members) {
        Component box = parent.component();
        float gap = staff.pitchTrack == null ? staff.gap : staff.pitchTrack.at(box.centerX())[1];
        int w = box.maxX() - box.minX() + 1, h = box.maxY() - box.minY() + 1;
        if (parent.label() != OmrMeasurePostProcessor.CLEF_OR_KEY || members == null || gray == raw
                || !sameRaster(gray, raw) || gray.length != (long) width * height
                || !Float.isFinite(gap) || gap < 7 || gap > 32 || w < gap * 1.55f || w > gap * 3.15f || h < gap * 4 || h > gap * 5.85f)
            return false;
        var foot = members.producerFootprint(box, new ExactComponentMembers.Budget(8192, 32768));
        if (foot == null || foot.originalIdentity() != box || foot.parentIdentity() != null) return false;
        int seam = -1, least = Integer.MAX_VALUE;
        for (int x = box.minX() + Math.round(w * .35f); x <= box.maxX() - Math.round(w * .35f); x++) {
            int total = 0;
            for (int y = box.minY(); y <= box.maxY(); y++)
                if (labels[y * width + x] == parent.label()) total++;
            if (total < least) {
                least = total;
                seam = x;
            }
        }
        if (least > gap * .6f) return false;
        var flat = signatureSlice(labels, width, parent, box.minX(), seam - 1);
        var natural = signatureSlice(labels, width, parent, seam + Math.max(1, Math.round(gap * .16f)), box.maxX());
        if (flat == null || natural == null || flat.component().area() + natural.component().area() < box.area() * .90f
                || !corroboratedFlat(labels, gray, raw, width, height, flat, gap)) return false;
        float high = flatPitchCenter(labels, width, flat, gap);
        float low = AccidentalPitchCenters.naturalGlyphPitch(labels, width, height, natural, gap);
        // A filled mask can fail the area gate. Its centroid only locates the
        // prospective owner. Both raster contours still have to prove the natural.
        if (!Float.isFinite(low)) low = natural.component().centerY();
        if (low - high < gap * 1.35f || low - high > gap * 2.7f) return false;
        Component a = null, b = null;
        for (var head : heads) {
            if (head.minX() < box.maxX() || head.minX() > box.maxX() + gap * .85f
                    || nearestHeadStaff(staffs, head.centerY()) != staff) continue;
            if (Math.abs(head.centerY() - high) < gap * .35f) {
                if (a != null) return false;
                a = head;
            } else if (Math.abs(head.centerY() - low) < gap * .35f) {
                if (b != null) return false;
                b = head;
            } else if (head.centerY() > high && head.centerY() < low) return false;
        }
        if (a == null || b == null || Math.abs(a.centerX() - b.centerX()) > gap * .22f
                || separated.containsKey(a) || separated.containsKey(b)) return false;
        var sign = WrittenAccidentalSelection.registeredSign(labels, gray, raw, width, height, natural, b, gap);
        if (sign == null || sign.accidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL) return false;
        separated.put(a, new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_FLAT, flat.component(), a, 1, 1, false));
        separated.put(b, new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_NATURAL, natural.component(), b, 1, 1, false));
        return true;
    }

    static void separateStackedChordSigns(
            byte[] labels, int width, int height, AccidentalCandidate parent,
            List<Component> heads, List<Staff> staffs, Staff staff,
            Map<Component, WrittenAccidentalChoice> separated,
            byte[] gray, byte[] raw, ExactComponentMembers.Collector members) {
        var box = parent.component();
        int w = box.maxX() - box.minX() + 1, h = box.maxY() - box.minY() + 1;
        float gap = staff.gap;
        if (staff.count == 1 && parent.label() == OmrMeasurePostProcessor.CLEF_OR_KEY
                && gap >= 10 && gap <= 26 && w >= 1.35f * gap && w <= 1.85f * gap
                && h >= 2.9f * gap && h <= 3.55f * gap) {
            Component target = null;
            for (var head : heads) {
                if (!BeamOccludedNatural.widenedNatural(labels, gray, raw, width, height,
                        box.maxX(), box.minY(), box.maxY(), head.minX(), head.centerY(), gap)
                        || nearestHeadStaff(staffs, head.centerY()) != staff) continue;
                if (target != null) return;
                target = head;
            }
            if (target != null && !separated.containsKey(target))
                separated.put(target, new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_NATURAL,
                        box, target, 1, 1, false));
            return;
        }
        if (box.minX() < 0 || box.minY() < 0 || box.maxX() >= width || box.maxY() >= height
                || gap < 10 || gap > 60 || w < .8f * gap || w > 3.5f * gap
                || h < 3.75f * gap || h > 6.5f * gap) return;
        if (parent.label() == OmrMeasurePostProcessor.CLEF_OR_KEY && gray != null
                && gray.length == (long) width * height
                && opposingSigns(gray, raw, width, box, members, heads, staffs, staff, separated)) return;
        if (staggeredFlatNatural(labels, gray, raw, width, height, parent,
                heads, staffs, staff, separated, members)) return;
        int minimum = Math.round(gap * .29f);
        byte[] crop = new byte[w * h];
        for (int x = 0; x < w; x++) {
            int start = 0;
            for (int y = 0; y <= h; y++) {
                if (y < h && parent.matches(labels[(box.minY() + y) * width + box.minX() + x])) continue;
                if (y - start >= minimum)
                    for (int j = start; j < y; j++) crop[j * w + x] = 3;
                start = y + 1;
            }
        }
        var pieces = ComponentExtraction.findComponents(crop, w, h, (byte) 3);
        var found = new ArrayList<WrittenAccidentalChoice>();
        var owners = new ArrayList<Component>();
        int retained = 0;
        for (var p : pieces) {
            int wide = p.maxX() - p.minX() + 1, tall = p.maxY() - p.minY() + 1;
            if (tall < gap * 1.55f || tall > gap * 3.6f) continue;
            int right = p.maxX(), area = p.area();
            boolean split = wide < gap * .45f;
            if (split) {
                for (var bowl : pieces) {
                    if (bowl.minX() <= p.maxX() || bowl.minX() - p.maxX() > gap * .35f
                            || bowl.maxX() - p.minX() > 1.12f * gap || bowl.maxY() - bowl.minY() < .6f * gap
                            || bowl.maxY() - bowl.minY() > 1.4f * gap || bowl.minY() < p.minY() + gap * .65f || Math.abs(bowl.maxY() - p.maxY()) > .42f * gap)
                        continue;
                    right = bowl.maxX();
                    area += bowl.area();
                    break;
                }
            }
            if (right - p.minX() < gap * .48f || right - p.minX() > 1.38f * gap) continue;
            var glyph = new Component(area, p.minX() + box.minX(), right + box.minX(),
                    p.minY() + box.minY(), p.maxY() + box.minY(), box.minX() + (p.minX() + right) * .5f,
                    box.minY() + (p.minY() + p.maxY()) * .5f);
            var part = new AccidentalCandidate(glyph, parent.label());
            int sign;
            float center = glyph.centerY();
            if (split) {
                // Keep only the isolated spine above the bowl. The neighbouring
                // sign can reach into the rectangular bounds of the flat.
                var mask = crop.clone();
                for (int y = p.minY(); y < p.minY() + tall * .4f; y++)
                    for (int x = p.maxX() + 1; x <= right; x++) mask[y * w + x] = 0;
                var local = new AccidentalCandidate(new Component(area, p.minX(), right, p.minY(), p.maxY(),
                        glyph.centerX() - box.minX(), center - box.minY()), (byte) 3);
                if (!AccidentalPitchCenters.isFlatGlyphCore(mask, w, h, local, gap)) return;
                center = box.minY() + flatPitchCenter(mask, w, local, gap);
                sign = ScoreNoteEvent.ACCIDENTAL_FLAT;
            } else if (isNaturalGlyph(labels, width, height, part, gap)) {
                sign = ScoreNoteEvent.ACCIDENTAL_NATURAL;
            } else if (isSharpGlyph(labels, width, height, part, gap)) {
                sign = ScoreNoteEvent.ACCIDENTAL_SHARP;
            } else return;
            Component owner = null;
            for (var head : heads) {
                if (head.centerX() - glyph.maxX() < gap * .55f || head.centerX() - glyph.maxX() > 3.5f * gap
                        || Math.abs(head.centerY() - center) > .35f * gap || nearestHeadStaff(staffs, head.centerY()) != staff)
                    continue;
                if (owner != null) return;
                owner = head;
            }
            if (owner == null || owners.contains(owner) || !owners.isEmpty()
                    && Math.abs(owner.centerX() - owners.get(0).centerX()) > .5f * gap) return;
            found.add(new WrittenAccidentalChoice(sign, glyph, owner, 1, 1, false));
            owners.add(owner);
            retained += area;
        }
        if (found.size() < 2 || retained < .65f * box.area()) return;
        for (int i = 0; i < found.size(); i++) {
            var owner = owners.get(i);
            // Two parent components claiming the same note are ambiguous.
            separated.put(owner, separated.containsKey(owner) ? null : found.get(i));
        }
    }

    private static Component chordAccidentalHead(
            byte[] labels,
            int width,
            int height,
            AccidentalCandidate candidate,
            List<Component> heads,
            List<Staff> staffs,
            Staff staff) {
        Component best = null;
        float distance = Float.MAX_VALUE;
        for (Component head : heads) {
            if (nearestHeadStaff(staffs, head.centerY()) != staff) continue;
            if (detectWrittenAccidental(labels, width, height, List.of(candidate), head, staff.gap)
                    == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            float dx = head.centerX() - candidate.component().centerX();
            if (dx < distance) {
                distance = dx;
                best = head;
            }
        }
        return best;
    }

    static boolean stackedNaturalsForChord(
            byte[] labels,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            List<Component> heads,
            float gap) {
        for (AccidentalCandidate candidate : candidates) {
            Component glyph = candidate.component();
            if (head.minX() - glyph.maxX() < -gap * .2f
                    || head.minX() - glyph.maxX() > gap * 1.6f
                    || head.centerX() - glyph.maxX() < gap * .65f) continue;
            float[] centers =
                    StackedNaturalColumn.centers(
                            labels,
                            width,
                            height,
                            glyph.minX(),
                            glyph.minY(),
                            glyph.maxX(),
                            glyph.maxY(),
                            candidate.label(),
                            gap);
            if (centers.length != 2) continue;
            for (int i = 0; i < 2; i++) {
                if (Math.abs(head.centerY() - centers[i]) > gap * .4f) continue;
                for (Component other : heads) {
                    if (other == head
                            || Math.abs(other.centerX() - head.centerX()) > gap * .7f
                            || Math.abs(other.centerY() - centers[1 - i]) > gap * .4f) continue;
                    return true;
                }
            }
        }
        return false;
    }

    /** A cross adjoining a short ledger can otherwise leave a sharp or carry proposal. */
    static Component isolatedWrittenDoubleSharp(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            List<AccidentalCandidate> candidates, Component head, List<Component> heads, float gap,
            boolean joinedLedger) {
        if (gray == null || source == null) return null;
        Component result = null;
        for (var seed : candidates) {
            var cross = seed.component();
            float distance = head.minX() - cross.maxX();
            if (seed.label() != OmrMeasurePostProcessor.SYMBOL && !(joinedLedger && seed.label() == 0)
                    || distance < -.15f * gap || distance > gap * 1.1f
                    || Math.abs(head.centerY() - cross.centerY()) > gap * .45f
                    || cross.maxX() - cross.minX() + 1 > gap * 1.6f
                    || cross.maxY() - cross.minY() + 1 > gap * 1.6f) continue;
            var core = DoubleSharpGlyph.isolatedRawCrop(
                    gray, source, width, height, new DoubleSharpGlyph.Crop(cross.minX(), cross.minY(),
                            Math.min(cross.maxX(), (int) Math.floor(head.minX() - gap * .12f)), cross.maxY()), gap);
            if (core == null) continue;
            var glyph = new Component(cross.area(), core.left(), core.right(), core.top(), core.bottom(),
                    (core.left() + core.right()) * .5f, (core.top() + core.bottom()) * .5f);
            if (!doubleSharpBesideHead(glyph, head, gap)
                    || !DoubleSharpEvidence.hasDoubleSharpGlyphSupport(labels, gray, source, width, glyph, gap)) continue;
            for (var neighbor : heads)
                if (neighbor != head && doubleSharpBesideHead(glyph, neighbor, gap)) return null;
            if (result != null && !DoubleSharpEvidence.sameDoubleSharpInk(result, glyph)) return null;
            if (result == null || DoubleSharpEvidence.doubleSharpCropArea(glyph) > DoubleSharpEvidence.doubleSharpCropArea(result))
                result = glyph;
        }
        return result;
    }

    /** Isolate a compact cross when neighboring staff stripes join it to other symbol ink. */
    static AccidentalCandidate staffBoundDoubleSharp(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            MeasureRegion measure, Component head, float[] staffPitch, List<Component> heads) {
        if (gray == null || source == null || gray.length != source.length) return null;
        float gap = staffPitch[1], staffBottom = staffPitch[0];
        float position = (staffBottom - head.centerY()) / gap;
        int space = (int) Math.floor(position);
        if (space < 0 || space > 3 || Math.abs(position - space - .5f) > .13f
                || head.area() < gap * gap * .55f || head.maxX() - head.minX() + 1 < gap * .85f)
            return null;
        int left = Math.max((int) Math.ceil(measure.left() * width),
                head.minX() - Math.round(gap * 1.55f));
        int right = head.minX() - Math.max(2, Math.round(gap * .12f));
        int w = right - left + 1;
        if (left < 0 || right >= width || w < gap * .95f) return null;
        float lower = staffBottom - space * gap, upper = lower - gap;
        if (!darkRuleOverCross(gray, source, width, height, left, right, upper, gap)
                || !darkRuleOverCross(gray, source, width, height, left, right, lower, gap))
            return null;

        for (float margin : new float[] {.12f, .08f}) {
            int top = Math.round(upper + margin * gap), bottom = Math.round(lower - margin * gap);
            if (top < 0 || bottom >= height || top >= bottom) continue;
            int h = bottom - top + 1;
            byte[] ink = new byte[w * h];
            for (int y = top; y <= bottom; y++) {
                for (int x = left; x <= right; x++) {
                    int at = y * width + x;
                    if ((labels[at] == OmrMeasurePostProcessor.SYMBOL
                                    || labels[at] == OmrMeasurePostProcessor.CLEF_OR_KEY)
                            && (gray[at] & 255) < 155 && (source[at] & 255) < 155)
                        ink[(y - top) * w + x - left] = 1;
                }
            }
            Component owned = null;
            for (var part : ComponentExtraction.findComponents(ink, w, h, (byte) 1)) {
                if (!DoubleSharpGlyph.matches(ink, w, h, part.minX(), part.minY(),
                        part.maxX(), part.maxY(), (byte) 1, gap)) continue;
                var cross = new Component(part.area(), left + part.minX(), left + part.maxX(),
                        top + part.minY(), top + part.maxY(), left + part.centerX(), top + part.centerY());
                if (!doubleSharpBesideHead(cross, head, gap)
                        || !DoubleSharpGlyph.matchesRaw(
                                gray, width, height, cross.minX(), cross.minY(), cross.maxX(), cross.maxY(), gap)
                        || !DoubleSharpGlyph.matchesRaw(
                                source, width, height, cross.minX(), cross.minY(), cross.maxX(), cross.maxY(), gap))
                    continue;
                if (owned != null) return null;
                owned = cross;
            }
            if (owned == null) continue;
            for (var other : heads)
                if (other != head && doubleSharpBesideHead(owned, other, gap)) return null;
            if (attachedRawStem(gray, width, height, head, gap) != null
                    && attachedRawStem(source, width, height, head, gap) != null)
                return new AccidentalCandidate(owned, OmrMeasurePostProcessor.SYMBOL);
        }
        return null;
    }

    private static boolean darkRuleOverCross(
            byte[] gray, byte[] source, int width, int height, int left, int right, float y, float gap) {
        int reach = Math.max(1, Math.round(gap * .14f));
        int required = (int) Math.ceil((right - left + 1) * .90f);
        for (int row = Math.max(0, Math.round(y) - reach);
                row <= Math.min(height - 1, Math.round(y) + reach); row++) {
            int count = 0;
            for (int x = left; x <= right; x++) {
                int at = row * width + x;
                if ((gray[at] & 255) < 155 && (source[at] & 255) < 155) count++;
            }
            if (count >= required) return true;
        }
        return false;
    }

    /** A printed three above a preceding head cannot supply the next head's cross. */
    static boolean priorHeadOwnsDetachedThree(
            byte[] gray, byte[] source, int width, int height, Component glyph, Component head,
            List<Component> heads, float gap) {
        if (gray == null || source == null || glyph.maxX() >= head.minX()
                || glyph.maxX() - glyph.minX() + 1 > 1.2f * gap
                || glyph.maxY() - glyph.minY() + 1 < .8f * gap
                || glyph.maxY() - glyph.minY() + 1 > 1.6f * gap) return false;
        int owners = 0;
        for (Component prior : heads) {
            if (prior == head || head.centerX() - prior.centerX() < 1.4f * gap
                    || head.centerX() - prior.centerX() > 3.5f * gap
                    || Math.abs(prior.centerX() - glyph.centerX()) > .32f * gap
                    || prior.minY() - glyph.maxY() < .15f * gap
                    || prior.minY() - glyph.maxY() > .9f * gap) continue;
            if (++owners > 1) return false;
        }
        return owners == 1
                && detachedThreeInPlane(gray, width, height, glyph, gap)
                && detachedThreeInPlane(source, width, height, glyph, gap);
    }

    private static boolean detachedThreeInPlane(
            byte[] plane, int width, int height, Component target, float gap) {
        int margin = Math.max(2, Math.round(.22f * gap));
        int left = target.minX() - margin, right = target.maxX() + margin;
        int top = target.minY() - margin, bottom = target.maxY() + margin;
        if (left < 0 || top < 0 || right >= width || bottom >= height) return false;
        var window = RawNumeralComponents.captureLongWindow(
                plane, width, height, left, top, right, bottom, 145);
        for (var glyph : window.components()) {
            if (Math.abs(glyph.left - target.minX()) > margin
                    || Math.abs(glyph.right - target.maxX()) > margin
                    || Math.abs(glyph.top - target.minY()) > margin
                    || Math.abs(glyph.bottom - target.maxY()) > margin) continue;
            if (TripletRhythmDetector.isIsolatedThree(glyph, width)
                    || glyph.left > left && glyph.right < right && glyph.top > top && glyph.bottom < bottom
                            && curledFingeringCore(plane, width, height, glyph, gap))
                return true;
        }
        return false;
    }

    /** A curled fingering can resemble a cross when the segmentation adds an outer fringe. */
    private static boolean curledFingeringCore(byte[] plane, int width, int height,
            RawNumeralComponents.Component glyph, float gap) {
        int w = glyph.right - glyph.left + 1, h = glyph.bottom - glyph.top + 1;
        if (gap < 8 || gap > 28 || w < .57f * gap || w > 1.05f * gap
                || h < .91f * gap || h > 1.25f * gap
                || DoubleSharpGlyph.matchesRaw(plane, width, height,
                        glyph.left, glyph.top, glyph.right, glyph.bottom, gap)) return false;
        var ink = new boolean[h][w];
        for (int i = 0; i < glyph.size(); i++) {
            int p = glyph.pixel(i);
            ink[p / width - glyph.top][p % width - glyph.left] = true;
        }

        // The upper curl surrounds a pocket. A cross has open notches at its ends.
        int pocketRows = 0;
        for (int y = 1; y < h / 2; y++) {
            int x = w / 2 - 1;
            if (ink[y][x]) continue;
            int left = x, right = x, top = y, bottom = y;
            while (left >= 0 && !ink[y][left]) left--;
            while (right < w && !ink[y][right]) right++;
            while (top >= 0 && !ink[top][x]) top--;
            while (bottom < h && !ink[bottom][x]) bottom++;
            if (left >= 0 && right < w && top >= 0 && bottom < h
                    && right - left - 1 >= .19f * w && bottom < .58f * h) pocketRows++;
        }
        if (pocketRows < 2) return false;

        int footLeft = w;
        for (int y = Math.round(h * .68f); y < h; y++)
            for (int x = 0; x < footLeft; x++)
                if (ink[y][x]) footLeft = x;
        if (footLeft > .28f * w) return false;
        for (int y = Math.round(h * .40f); y <= Math.round(h * .63f); y++) {
            int first = 0, last = w - 1;
            while (first < w && !ink[y][first]) first++;
            while (last > first && !ink[y][last]) last--;
            if (first >= .56f * w && last >= .82f * w && last - first + 1 >= .21f * w)
                return true;
        }
        return false;
    }

    static boolean rawCompactDoubleSharp(
            byte[] labels,
            byte[] gray,
            byte[] annotationGray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap,
            List<Component> heads) {
        for (AccidentalCandidate candidate : candidates) {
            Component c = candidate.component();
            float distance = head.minX() - c.maxX();
            float pitch = (c.minY() + c.maxY()) * .5f;
            if (distance < gap * .1f && distance >= -gap * .15f
                    && candidate.label() == 0
                    && Math.abs(pitch - head.centerY()) <= gap * .35f
                    && head.centerX() - c.centerX() >= gap * .85f
                    && heads.stream().noneMatch(other -> other != head
                            && other.centerX() > c.centerX()
                            && other.centerX() <= head.centerX() + gap * .5f
                            && Math.abs(pitch - other.centerY()) + gap * .12f
                                    < Math.abs(pitch - head.centerY()))) {
                // A semantic union can include a column from the adjacent head or shaft.
                // Recover the complete printed cross from the accidental side of the seam.
                int edge = Math.min(c.maxX(), head.minX() - 1);
                if (DoubleSharpGlyph.matchesRaw(
                            gray, width, height, c.minX(), c.minY(), edge, c.maxY(), gap)
                        && DoubleSharpGlyph.matchesRaw(
                            annotationGray, width, height, c.minX(), c.minY(), edge, c.maxY(), gap))
                    return true;
            }
            if (distance < gap * .1f || Math.abs(pitch - head.centerY()) > gap * .35f
                    || (distance > gap * 1.35f && !staggeredChordCrossOwner(
                            labels, width, height, candidates, c, head, heads, gap))) continue;
            if (DoubleSharpGlyph.matchesRaw(
                    gray, width, height, c.minX(), c.minY(), c.maxX(), c.maxY(), gap)) return true;
            int seedWidth = c.maxX() - c.minX() + 1;
            int seedHeight = c.maxY() - c.minY() + 1;
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || distance > gap * .40f || seedWidth < gap * .36f || seedWidth > gap * .70f
                    || seedHeight < gap * .83f || seedHeight > gap * 1.22f
                    || heads.stream().anyMatch(other -> other != head && other.centerX() > c.centerX()
                            && other.centerX() <= head.centerX() + gap * .45f
                            && Math.abs(pitch - other.centerY()) + gap * .12f
                                    < Math.abs(pitch - head.centerY()))) continue;
            // Score curves can claim the left arms. Only a compact cross in
            // both raster planes may complete the right-hand accidental seed.
            for (int pad = Math.round(gap * .44f); pad <= Math.round(gap * .65f); pad++) {
                int left = c.minX() - pad, top = c.minY() - Math.max(1, Math.round(gap * .06f));
                if (DoubleSharpGlyph.matchesRaw(gray, width, height, left, top, c.maxX(), c.maxY(), gap)
                        && DoubleSharpGlyph.matchesRaw(
                                annotationGray, width, height, left, top, c.maxX(), c.maxY(), gap))
                    return true;
            }
        }
        return false;
    }

    /** A farther cross needs a staggered accidental assigned to another chord tone. */
    private static boolean staggeredChordCrossOwner(
            byte[] labels,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component cross,
            Component head,
            List<Component> heads,
            float gap) {
        if (heads == null || head.minX() - cross.maxX() > gap * 2.5f) return false;
        for (Component other : heads) {
            if (other == head
                    || Math.abs(other.centerX() - head.centerX()) > gap * .7f
                    || Math.abs(other.centerY() - head.centerY()) < gap * .45f
                    || Math.abs(other.centerY() - head.centerY()) > gap * 3f) continue;
            for (AccidentalCandidate candidate : candidates) {
                Component glyph = candidate.component();
                if (glyph.minX() <= cross.maxX()
                        || glyph.maxX() >= head.minX()
                        || Math.abs(glyph.centerY() - other.centerY()) > gap * .65f) continue;
                if (detectWrittenAccidental(labels, width, height, List.of(candidate), other, gap)
                        != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return true;
            }
        }
        return false;
    }

    /** A beam may cross the flat's spine, but cannot supply its bowl or upright. */
    private static void clearCrossingBeamInk(
            byte[] ink,
            byte[] labels,
            int width,
            int left,
            int top,
            int cropWidth,
            int cropHeight,
            Component bowl,
            float gap,
            List<AccidentalCandidate> candidates) {
        int spineRight = bowl.minX() + Math.max(2, Math.round(gap * .2f));
        for (AccidentalCandidate candidate : candidates) {
            if (candidate.label() != OmrMeasurePostProcessor.SYMBOL) continue;
            Component beam = candidate.component();
            if (beam.maxX() - beam.minX() < gap * 2 || beam.minY() >= bowl.minY()) continue;
            for (int y = Math.max(top, beam.minY());
                    y < Math.min(bowl.minY(), Math.min(top + cropHeight, beam.maxY() + 1));
                    y++)
                for (int x = Math.max(left, spineRight + 1); x < left + cropWidth; x++)
                    if (x >= beam.minX()
                            && x <= beam.maxX()
                            && labels[y * width + x] == OmrMeasurePostProcessor.SYMBOL)
                        ink[(y - top) * cropWidth + x - left] = 0;
        }
    }

    /**
     * A wide double-sharp box can also contain a neighboring stem and staff rules. Its two white
     * notches still flank a dark waist.
     */
    static boolean rawWideDoubleSharp(
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap) {
        if (gray == null) return false;
        int minArm = Math.max(3, (int) Math.ceil(gap * .35f));
        int flank = Math.max(2, Math.round(gap * .5f));
        for (AccidentalCandidate candidate : candidates) {
            Component glyph = candidate.component();
            int gw = glyph.maxX() - glyph.minX() + 1, gh = glyph.maxY() - glyph.minY() + 1;
            int rightEdge = Math.min(glyph.maxX(), Math.round(head.minX() - gap * .15f));
            if (candidate.label() != OmrMeasurePostProcessor.SYMBOL
                    || gw <= gap * 1.4f
                    || gw > gap * 1.9f
                    || gh < gap * .9f
                    || gh > gap * 2f
                    || glyph.maxX() - head.minX() > gap * .4f
                    || head.minX() - glyph.maxX() > gap * 1.3f
                    || Math.abs(glyph.centerY() - head.centerY()) > gap * .7f) continue;
            List<int[]> notches = new ArrayList<>();
            int top = Math.max(1, Math.max(glyph.minY(), Math.round(head.centerY() - gap * .75f)));
            int bottom =
                    Math.min(
                            height - 2,
                            Math.min(glyph.maxY(), Math.round(head.centerY() + gap * .75f)));
            for (int y = top; y <= bottom; y++)
                for (int x = glyph.minX() + minArm; x <= rightEdge - minArm; x++) {
                    if (x <= 0 || x >= width - 1 || (gray[y * width + x] & 255) < 180) continue;
                    int l = x, r = x;
                    while (l > glyph.minX() && (gray[y * width + l - 1] & 255) >= 180) l--;
                    while (r < rightEdge && (gray[y * width + r + 1] & 255) >= 180) r++;
                    if (r - l + 1 > 3 || x != l) continue;
                    int left = 0, right = 0;
                    while (l - left - 1 >= glyph.minX()
                            && left < gap * .8f
                            && (gray[y * width + l - left - 1] & 255) < 180) left++;
                    while (r + right + 1 <= rightEdge
                            && right < gap * .8f
                            && (gray[y * width + r + right + 1] & 255) < 180) right++;
                    if (left >= minArm && right >= minArm) notches.add(new int[] {y, (l + r) / 2});
                }
            for (int i = 0; i < notches.size(); i++)
                for (int j = i + 1; j < notches.size(); j++) {
                    int[] upper = notches.get(i), lower = notches.get(j);
                    int dy = lower[0] - upper[0];
                    if (dy < gap * .4f
                            || dy > gap * .9f
                            || Math.abs(upper[1] - lower[1]) > gap * .12f) continue;
                    int center = (upper[1] + lower[1]) / 2, waist = 0;
                    if (center - flank < 0 || center + flank >= width) continue;
                    for (int y = upper[0] + 1; y < lower[0]; y++)
                        if ((gray[y * width + center] & 255) < 180
                                && (gray[y * width + center - flank] & 255) >= 180
                                && (gray[y * width + center + flank] & 255) >= 180) waist++;
                    if (waist >= 2) return true;
                }
        }
        return false;
    }

    /** Conflicting SYMBOL ink can follow the preceding shaft into its flag. */
    // Mixed key and symbol labels can split one flag into a short and
    // a long flat. Test the whole shaft and its opening hook on both planes.
    private static boolean mixedFlag(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component glyph, Component target, List<Component> heads, float gap) {
        if (gray == raw || !sameRaster(gray,raw) || gap < 9 || gap > 26
                || glyph.maxX()-glyph.minX() < gap || glyph.maxX()-glyph.minX() > 1.55f*gap
                || glyph.maxY()-glyph.minY() < 1.55f*gap || glyph.maxY()-glyph.minY() > 2.8f*gap
                || target.centerX()-glyph.minX() < 2.2f*gap || target.centerX()-glyph.minX() > 3.8f*gap) return false;
        int symbols=0, keys=0;
        for (int y=glyph.minY(); y<=glyph.maxY(); y++) for (int x=glyph.minX(); x<=glyph.maxX(); x++) {
            int id=labels[y*w+x];
            if (id == OmrMeasurePostProcessor.SYMBOL) symbols++;
            if (id == OmrMeasurePostProcessor.CLEF_OR_KEY) keys++;
        }
        if (keys == 0 || symbols < .65f*gap*gap) return false;
        for (var prior : heads) {
            if (Math.abs(prior.centerX()-glyph.minX()) > .48f*gap
                    || prior.centerY()-glyph.minY() < 3.05f*gap || prior.centerY()-glyph.minY() > 4.15f*gap
                    || prior.maxX()-prior.minX() < .9f*gap || prior.area() < .55f*gap*gap) continue;
            int tip=glyph.minX()+Math.round(.16f*gap), foot=prior.maxX()-Math.round(.10f*gap);
            if (Math.abs(tip-foot) > .56f*gap) continue;
            int bottom=Math.round(prior.centerY());
            if (openingHook(gray,w,h,tip,foot,glyph.minY(),bottom,gap)
                    && openingHook(raw,w,h,tip,foot,glyph.minY(),bottom,gap)) return true;
        }
        return false;
    }

    static boolean openingHook(byte[] pixels, int w, int h, int tip, int foot, int top, int bottom, float gap) {
        if (top < 0 || bottom >= h || Math.min(tip,foot) < gap || Math.max(tip,foot) >= w-2*gap) return false;
        int shoulder=0, pocket=0, shaft=0;
        int inside=Math.round(.32f*gap), outside=Math.round(.8f*gap);
        for (int y=top; y<bottom; y++) {
            int at=y*w+Math.round(tip+(foot-tip)*(y-top)/(float)(bottom-top));
            int core=Math.min(pixels[at]&255, Math.min(pixels[at-1]&255,pixels[at+1]&255));
            if (core >= 145) continue;
            shaft++;
            int inner=pixels[at+inside]&255;
            if (y-top >= .55f*gap && y-top <= 1.2f*gap) {
                if (inner < 115 && (pixels[at+outside]&255) >= Math.max(core,inner)+45) shoulder++;
            } else if (y-top > 1.2f*gap && y-top < 2.5f*gap) {
                int arm=255;
                for (int x=Math.round(.64f*gap); x<=Math.round(1.08f*gap); x++)
                    arm=Math.min(arm,pixels[at+x]&255);
                if (arm < 130 && inner >= Math.max(core,arm)+52) pocket++;
            }
        }
        return shaft >= .9f*(bottom-top) && shoulder >= .23f*gap && pocket >= .42f*gap;
    }

    // The left rail can be assigned a clef mask. It has no flat bowl and
    // reaches all four spaces without an interruption on either exposure.
    static boolean openingRail(byte[] gray, byte[] raw, int w, int h, float x, float boundary,
            float bottom, float g) {
        if (gray==raw || !sameRaster(gray,raw) || gray.length!=(long)w*h
                || !(g>=8 && g<=28 && x>=g && x<w-g && bottom>=4.2f*g && bottom<h-.3f*g
                    && x>=boundary-.6f*g && x<=boundary+.16f*g)) return false;
        int flank=Math.round(.36f*g), cx=Math.round(x);
        for (int offset=-1; offset<=1; offset++) for (int lean=-2; lean<=2; lean++) {
            int count=0, narrow=0, span=0;
            for (int dy=Math.round(.12f*g);dy<=3.88f*g;dy++) {
                int index=(Math.round(bottom)-dy)*w+cx+offset+Math.round(lean*.04f*(dy-2*g));
                span++;
                if (Math.max(gray[index]&255,raw[index]&255)>=155) continue;
                count++;
                if (Math.min(gray[index-flank]&255,raw[index-flank]&255)>=155
                        && Math.min(gray[index+flank]&255,raw[index+flank]&255)>=155) narrow++;
            }
            if (count>=.93f*span && narrow>=.55f*span) return true;
        }
        return false;
    }

    // Continuous shaft through both heads and beyond the upper one.
    // Leave source coordinates intact and align just the written attack.
    static void alignTallShafts(List<DetectedNote> printed, List<ScoreNoteEvent> notes,
            byte[] gray, byte[] raw, int w, int h) {
        if (gray==raw || !sameRaster(gray,raw) || gray.length!=(long)w*h || printed.size()!=notes.size()) return;
        for(int i=0;i+1<notes.size();i++) {
            var a=notes.get(i); var b=notes.get(i+1);
            if (a.staffCount()!=1 || b.staffCount()!=1 || a.measureIndex()!=b.measureIndex()
                    || a.stemDirection()!=1 || b.stemDirection()!=1 || a.beamCount()!=1 || b.beamCount()!=1
                    || Math.abs(a.staffStep()-b.staffStep())!=7 || !BassDyadRecovery.regularDenseBeamHead(a) || !BassDyadRecovery.regularDenseBeamHead(b)
                    || NoteOrnament.tremoloBeams(a.articulations())!=0 || NoteOrnament.tremoloBeams(b.articulations())!=0
                    || b.positionInMeasure()-a.positionInMeasure()<=ScoreNoteTiming.SAME_ONSET_POSITION) continue;
            int j=a.staffStep()>b.staffStep()?0:1;
            var u=printed.get(i+j).head(); var l=printed.get(i+1-j).head();
            float g=printed.get(i).staffGap();
            if (!(g>=8 && g<=26 && Math.abs(l.centerY()-u.centerY()-3.5f*g)<.27f*g)
                    || i>0 && notes.get(i-1).measureIndex()==a.measureIndex()
                            && printed.get(i).head().centerX()-printed.get(i-1).head().centerX()<g
                    || i+2<notes.size() && notes.get(i+2).measureIndex()==b.measureIndex()
                            && printed.get(i+2).head().centerX()-printed.get(i+1).head().centerX()<g
                    || FlaggedDyadRails.fittedDyadShaft(gray,raw,w,h,u,l,g,32,3.25f,155)==null) continue;
            FlaggedDyadRails.alignChordAttack(notes,i,i+2);
        }
    }

    static boolean priorStemOwnsFlatShapedFlag(byte[] labels, byte[] gray, byte[] source,
            int width, int height, Component glyph, Component target, List<Component> heads, float gap) {
        if (mixedFlag(labels, gray, source, width, height, glyph, target, heads, gap)) return true;
        if (!sameRaster(gray, source) || gap < 5.5 || gap > 16
                || glyph.maxX() - glyph.minX() + 1 > 1.32 * gap
                || glyph.maxY() - glyph.minY() + 1 < 1.45 * gap
                || glyph.maxY() - glyph.minY() + 1 > 2.35 * gap) return false;
        int symbol = 0;
        for (int y = glyph.minY(); y <= glyph.maxY(); ++y) {
            for (int x = glyph.minX(); x <= glyph.maxX(); ++x) {
                int id = labels[y * width + x];
                if (id == OmrMeasurePostProcessor.CLEF_OR_KEY) return false;
                if (id == OmrMeasurePostProcessor.SYMBOL) symbol++;
            }
        }
        if (symbol < .28 * gap * gap) return false;
        for (var prior : heads) {
            if (prior.centerX() >= target.centerX() - 1.6 * gap
                    || prior.centerX() < glyph.minX() - .90 * gap || prior.centerX() > glyph.minX() + .25 * gap
                    || prior.centerY() < glyph.maxY() || prior.centerY() > glyph.maxY() + 2.2 * gap) continue;
            int[] a = attachedRawStem(gray, width, height, prior, gap);
            int[] b = attachedRawStem(source, width, height, prior, gap);
            if (a == null || b == null || a[2] >= 0 || b[2] >= 0
                    || Math.abs(a[0] - glyph.minX()) > .21 * gap || Math.abs(b[0] - glyph.minX()) > .21 * gap
                    || Math.abs(glyph.minY() - a[1]) > .25 * gap || Math.abs(glyph.minY() - b[1]) > .25 * gap
                    || Math.abs(a[0] - b[0]) > .18 * gap || Math.abs(a[1] - b[1]) > .18 * gap) continue;
            if (CurvedFlagEvidence.hasCurvedFlag(labels, gray, width, height, prior, gap, a[0], a[1], true)
                    && CurvedFlagEvidence.hasCurvedFlag(labels, source, width, height, prior, gap, b[0], b[1], true)) return true;
        }
        return false;
    }

    /** A labelled ledger/stem fragment cannot become the accidental of a later attack. */
    /** The preceding stopped note owns the diamond and ledger ink grouped as a flat. */
    static boolean priorHarmonicTouchOwnsFlat(
            byte[] labels, byte[] gray, byte[] original, int width, int height,
            Component glyph, Component head, List<Component> heads, float gap) {
        if (original == null || original.length != gray.length
                || glyph.maxX() < head.minX() - gap * .85f) return false;
        for (Component prior : heads) {
            float separation = head.centerX() - prior.centerX();
            if (separation < gap * 1.25f || separation > gap * 2.65f
                    || Math.abs(glyph.centerX() - prior.centerX()) > gap * .35f) continue;
            float x = prior.centerX(), y = prior.centerY();
            float touchY = y - gap * 1.5f;
            if (Math.abs(glyph.centerY() - touchY) > gap * .35f
                    || glyph.minX() > x - gap * .4f || glyph.maxX() < x + gap * .4f
                    || glyph.minY() > touchY - gap * .28f || glyph.maxY() < touchY + gap * .4f)
                continue;
            if (ArtificialHarmonics.symbolDiamond(labels, gray, width, height, x, touchY, gap)
                    && ArtificialHarmonics.symbolDiamond(labels, original, width, height, x, touchY, gap)
                    && ArtificialHarmonics.joinedQuarterStem(gray, width, height, x, y, gap, 1)
                    && ArtificialHarmonics.joinedQuarterStem(original, width, height, x, y, gap, 1))
                return true;
        }
        return false;
    }

    /** Reuse the existing grace font scale only after physical grace ownership is proved. */
    static List<DetectedNote> recoverCompactGraceAccidentals(
            byte[] labels,
            byte[] gray,
            byte[] original,
            int width,
            int height,
            List<DetectedNote> source,
            List<AccidentalCandidate> candidates,
            List<Component> heads,
            List<Staff> staffs,
            Map<Object, WrittenAccidentalChoice> choices) {
        List<ScoreNoteEvent> graceEvents = new ArrayList<>();
        for (DetectedNote note : source) graceEvents.add(note.event());
        GraceNoteOwnership.markGraceHeads(labels, gray, width, height, source, graceEvents);
        List<DetectedNote> result = new ArrayList<>(source);
        for (int i = 0; i < source.size(); i++) {
            DetectedNote note = source.get(i);
            ScoreNoteEvent event = note.event();
            if (event.kind() != ScoreNoteEvent.Kind.PITCHED
                    || event.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || event.beamCount() == 0
                    || (graceEvents.get(i).articulations() & NoteOrnament.GRACE) == 0) continue;
            int accidental = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
            if (LedgerSpaceOwnership.smallGraceHead(note)) {
                Staff staff = StaffHeadAssignment.staffForHead(labels, gray, width, height, staffs, note.head());
                if (staff != null) {
                    float gap = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, staff, note.head())[1] * .65f;
                    accidental = detectWrittenAccidental(
                            labels, width, height, candidates, note.head(), gap, heads, gray);
                }
            }
            if (accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY && event.beamCount() == 2) {
                var glyph = provedCompactGraceSharp(
                        gray, original, width, height, candidates, source, graceEvents, i);
                if (glyph != null) {
                    accidental = ScoreNoteEvent.ACCIDENTAL_SHARP;
                    choices.put(note.head(), new WrittenAccidentalChoice(
                            accidental, glyph, note.head(), 1, 1, false));
                }
            }
            if (accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            ScoreNoteEvent corrected =
                    new ScoreNoteEvent(
                                    event.measureIndex(),
                                    event.positionInMeasure(),
                                    event.staffStep(),
                                    event.staffIndex(),
                                    event.staffCount(),
                                    event.pageY(),
                                    event.tiedFromPrevious(),
                                    event.augmentationDots(),
                                    event.beamCount(),
                                    accidental,
                                    event.unbeamedDurationBeats(),
                                    event.tupletDivisor(),
                                    event.followingRestBeats(),
                                    event.articulations(),
                                    event.clefBottomDiatonic(),
                                    event.crossStaffBeam(),
                                    event.leadingRestBeats(),
                                    event.compactOpening(),
                                    event.octaveShift(),
                                    event.boundaryTies(),
                                    event.tupletNormalNotes(),
                                    event.stemDirection(),
                                    event.kind())
                            .withVisualSize(event.visualSize())
                            .withHarmonicSemitones(event.harmonicSemitones())
                            .withOpenStringTouch(event.openStringTouch());
            result.set(i, new DetectedNote(corrected, note.head(), note.staffGap()));
        }
        return result;
    }

    private static Component provedCompactGraceSharp(
            byte[] gray, byte[] original, int width, int height, List<AccidentalCandidate> candidates,
            List<DetectedNote> notes, List<ScoreNoteEvent> graceEvents, int ownerIndex) {
        if (original == null || original == gray) return null;
        int previousIndex = GraceNoteOwnership.adjacentGraceVoiceIndex(notes, ownerIndex, -1);
        if (previousIndex < 0 || (graceEvents.get(previousIndex).articulations() & NoteOrnament.GRACE) == 0)
            return null;
        var note = notes.get(ownerIndex);
        var previous = notes.get(previousIndex);
        var head = note.head();
        float gap = note.staffGap();
        if (previous.event().beamCount() != 2 || gap < 10 || gap > 24
                || head.maxX() - head.minX() + 1 > Math.ceil(gap * 1.1f)
                || head.maxY() - head.minY() + 1 > Math.ceil(gap * 1.08f)
                || head.area() > gap * gap * .8f
                || head.centerX() - previous.head().centerX() < gap * 1.5f
                || head.centerX() - previous.head().centerX() > gap * 2.4f) return null;

        Component proved = null;
        for (var candidate : candidates) {
            var glyph = candidate.component();
            float columns = glyph.maxX() - glyph.minX() + 1, rows = glyph.maxY() - glyph.minY() + 1;
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || glyph.minX() <= previous.head().maxX()
                    || head.minX() - glyph.maxX() < -gap * .1f || head.minX() - glyph.maxX() > gap * .33f
                    || head.centerX() - glyph.centerX() < gap * .75f || head.centerX() - glyph.centerX() > gap * 1.22f
                    || Math.abs(glyph.centerY() - head.centerY()) > gap * .2f
                    || columns < gap * .64f || columns > gap || rows < gap * 1.55f || rows > gap * 2.2f
                    || !CompactGraceSharpInk.proves(original, gray, width, height,
                            glyph.minX(), glyph.minY(), glyph.maxX(), glyph.maxY(), head.centerY(), gap)) continue;
            if (proved != null) return null;
            proved = glyph;
        }
        return proved;
    }

    static int detectWrittenAccidental(
            byte[] labels,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap) {
        return detectWrittenAccidental(labels, width, height, candidates, head, gap, null);
    }

    private static int detectWrittenAccidental(
            byte[] labels,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap,
            List<Component> heads) {
        return detectWrittenAccidental(labels, width, height, candidates, head, gap, heads, null);
    }

    static int detectWrittenAccidental(
            byte[] labels,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap,
            List<Component> heads,
            byte[] gray) {
        return AccidentalOwnership.chooseWrittenAccidental(labels, width, height, candidates, head, gap, heads, gray)
                .accidental();
    }

    /** A detached one above the preceding attack cannot supply a flat to the next pitch. */
    static boolean priorHeadOwnsFingeringOne(
            byte[] gray, byte[] original, int width, int height, Component glyph, Component head,
            List<Component> heads, float gap, MeasureRegion measure) {
        int wide = glyph.maxX() - glyph.minX() + 1, tall = glyph.maxY() - glyph.minY() + 1;
        if (gray == null || original == null || gray.length != (long) width * height
                || original.length != gray.length || gap < 10 || gap > 24
                || wide < gap * .35f || wide > gap * .9f || tall < gap * .75f || tall > gap * 1.45f)
            return false;
        boolean previousOwner = false;
        for (var prior : heads) {
            float spacing = head.centerX() - prior.centerX();
            if (prior == head || spacing < gap * 1.4f || spacing > gap * 3.5f
                    || prior.minX() < measure.left() * width || prior.maxX() > measure.right() * width
                    || Math.abs(prior.centerX() - glyph.centerX()) > gap * .45f
                    || prior.minY() - glyph.maxY() < gap * .25f || prior.minY() - glyph.maxY() > gap * 1.65f)
                continue;
            if (previousOwner) return false;
            previousOwner = true;
        }
        return previousOwner && completeFingeringOne(gray, width, height, glyph)
                && completeFingeringOne(original, width, height, glyph);
    }

    private static boolean completeFingeringOne(byte[] ink, int width, int height, Component glyph) {
        int left = glyph.minX() - 2, right = glyph.maxX() + 2;
        int top = glyph.minY() - 2, bottom = glyph.maxY() + 2;
        if (left < 0 || right >= width || top < 0 || bottom >= height) return false;
        var window = RawNumeralComponents.captureLongWindow(ink, width, height, left, top, right, bottom);
        int found = 0;
        for (var numeral : window.components()) {
            if (Math.abs(numeral.left - glyph.minX()) > 2 || Math.abs(numeral.right - glyph.maxX()) > 2
                    || Math.abs(numeral.top - glyph.minY()) > 2 || Math.abs(numeral.bottom - glyph.maxY()) > 2
                    || numeral.left <= left || numeral.right >= right || numeral.top <= top || numeral.bottom >= bottom)
                continue;
            if (UnnumberedTripletInk.isUnambiguousOne(ink, width, numeral)
                    && OctaveClefDigit.holes(ink, width, numeral.left, numeral.top,
                            numeral.right - numeral.left + 1, numeral.bottom - numeral.top + 1) == 0) found++;
        }
        return found == 1;
    }
}
