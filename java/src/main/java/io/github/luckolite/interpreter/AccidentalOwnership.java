// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.AccidentalPitchCenters.isNaturalGlyph;
import static io.github.luckolite.interpreter.AccidentalPitchCenters.sharedAccidentalChordShaft;
import static io.github.luckolite.interpreter.AccidentalRailEvidence.rawNaturalAtSeed;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.List;
import java.util.Map;

final class AccidentalOwnership {
    private AccidentalOwnership() {}

    // A rule can interrupt the label of a flat's pole. Confirm that both rasters retain a
    // single left stroke above the bowl, even if the label starts below the printed tip.
    private static boolean singlePole(byte[] ink, int w, Component sign, float y, float gap) {
        int top = Math.round(y - 1.48f * gap), end = Math.round(y - .64f * gap);
        int split = sign.minX() + Math.round((sign.maxX() - sign.minX()) * .49f);
        if (top < 0 || end >= ink.length / w || split >= sign.maxX() || sign.minX() < 0 || sign.maxX() >= w) return false;
        int hits = 0;
        for (int row = top; row <= end; row++)
            if (RasterEvidence.grayInk(ink, w, sign.minX(), split, row, row, 155) >= 2
                    && RasterEvidence.grayInk(ink, w, split + 1, sign.maxX(), row, row, 155) == 0) hits++;
        return hits >= .32f * gap;
    }

    private static boolean isolatedFlatBowl(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component sign, Component head, float gap) {
        return gray != raw && sameRaster(gray, raw) && sign.maxX() < head.minX()
                && head.minX() - sign.maxX() <= .45f * gap && sign.maxX() - sign.minX() <= 1.18f * gap
                && sign.maxY() - head.centerY() >= .42f * gap && sign.maxY() - head.centerY() <= .90f * gap
                && head.centerY() - sign.minY() >= 1.36f * gap && head.centerY() - sign.minY() <= 1.88f * gap
                && PrintedFlatGlyph.matchesOwnedInk(labels, gray, w, h, head.centerX(), head.centerY(), gap)
                && PrintedFlatGlyph.matchesOwnedInk(labels, raw, w, h, head.centerX(), head.centerY(), gap);
    }

    static boolean pairedFlatBeforeSharp(byte[] gray, byte[] raw, int width, int height,
            Component sign, Component head, float gap) {
        if (sign == null || gray == raw || !sameRaster(gray, raw) || gap < 10 || gap > 26
                || head.minX() - sign.maxX() < 1 || head.minX() - sign.maxX() > gap * .55f
                || sign.maxX() - sign.minX() > gap * 1.18f
                || head.centerY() - sign.minY() < gap * .95f || head.centerY() - sign.minY() > gap * 1.88f
                || sign.maxY() - head.centerY() < gap * .42f || sign.maxY() - head.centerY() > gap * .90f)
            return false;
        if ((head.minX() - sign.maxX() > gap * .45f || sign.maxX() - sign.minX() > gap * .95f
                || head.centerY() - sign.minY() < gap * 1.36f || sign.maxY() - head.centerY() > gap * .84f)
                && !(singlePole(gray, width, sign, head.centerY(), gap)
                    && singlePole(raw, width, sign, head.centerY(), gap))) return false;
        return PrintedFlatGlyph.matches(gray, width, height, sign.minX(), sign.minY(), sign.maxX(), sign.maxY(), gap)
                && PrintedFlatGlyph.matches(raw, width, height, sign.minX(), sign.minY(), sign.maxX(), sign.maxY(), gap);
    }

    private static boolean priorDoubleFlag(byte[] labels, byte[] gray, int width, int height,
            Component glyph, Component target, List<Component> heads, float gap) {
        if (gray == null || heads == null) return false;
        if (gap >= 6 && gap <= 24 && glyph.maxX() - glyph.minX() <= 1.4f * gap
                && glyph.maxY() - glyph.minY() >= 1.7f * gap && glyph.maxY() - glyph.minY() <= 3.2f * gap) {
            for (var prior : heads) {
                if (prior == target || prior.centerX() >= target.centerX() - gap
                        || Math.abs(prior.centerX() - glyph.minX()) > gap) continue;
                int sign = prior.centerY() > glyph.maxY() ? 1 : -1;
                int tip = sign > 0 ? glyph.minY() : glyph.maxY();
                float length = sign * (prior.centerY() - tip);
                if (length < 2.8f * gap || length > 4.5f * gap) continue;
                // A displaced second has a shaft between the two oval cores.
                // Probe the inner axis only after both cores have been confirmed.
                for (int side = 0; side <= 1; side++) {
                    if (side == 1 && (Math.abs(prior.centerX() - glyph.minX()) > .22f * gap
                            || !HollowHeadEvidence.filledSecondCores(labels, gray, width, prior, gap))) break;
                    double x = prior.centerX() - side * sign * .55 * gap;
                    var stem = PairedTremoloInk.stem(gray, width, height, x, prior.centerY(), gap, sign, 205);
                    // At small sizes a pale rule can extend the shaft past
                    // the first flag pixel. Refit using only the darker stroke.
                    if (stem != null && sign * (tip - stem.endY()) > .25f * gap
                            && sign * (tip - stem.endY()) <= .55f * gap
                            && StemStrokeEvidence.rawRuleBeyondFlag(gray, width, stem.endY(), stem.x(), gap, 205))
                        stem = PairedTremoloInk.stem(gray, width, height, x, prior.centerY(), gap, sign);
                    if (stem != null && Math.abs(stem.x() - glyph.minX()) <= .22f * gap
                            && Math.abs(stem.endY() - tip) <= .25f * gap
                            && PairedTremoloInk.doubleHook(gray, width, height, stem, gap, sign,
                                    Math.max(2, Math.round(.31f * gap)))) return true;
                }
            }
        }
        return false;
    }

    /** A hooked flag may be labelled as a natural between two attacks. */
    private static boolean naturalOnPreviousFlag(
            byte[] labels, byte[] gray, int width, int height, Component glyph,
            Component target, List<Component> heads, float gap) {
        if (gray == null || heads == null) return false;
        if (priorDoubleFlag(labels, gray, width, height, glyph, target, heads, gap)) return true;
        if (glyph.maxY() - glyph.minY() < gap * 2.6f)
            return naturalOnCompactGraceFlag(gray, width, height, glyph, target, heads, gap);
        for (var prior : heads) {
            if (prior == target || prior.centerX() >= target.centerX() - gap
                    || prior.centerX() < glyph.minX() - gap * 1.3f
                    || prior.centerY() < glyph.maxY() - gap * .35f
                    || prior.centerY() > glyph.maxY() + gap * 1.2f) continue;
            int[] stem = StemAttachmentEvidence.attachedRawStem(gray, width, height, prior, gap);
            if (stem == null || stem[2] != -1
                    || Math.abs(stem[0] - glyph.minX()) > gap * .26f
                    || Math.abs(stem[1] - glyph.minY()) > gap * .8f
                    || glyph.maxX() - stem[0] > gap * 1.25f) continue;
            if (CurvedFlagEvidence.hasCurvedFlag(labels, gray, width, height, prior, gap, stem[0], stem[1], true))
                return true;
        }
        return false;
    }

    /** A reduced two-hook flag can resemble a natural even though its shaft continues into a head. */
    private static boolean naturalOnCompactGraceFlag(
            byte[] gray, int width, int height, Component glyph, Component target,
            List<Component> heads, float gap) {
        float glyphWidth = glyph.maxX() - glyph.minX() + 1, glyphHeight = glyph.maxY() - glyph.minY() + 1;
        if (glyphWidth < gap * .45f || glyphWidth > gap * .95f
                || glyphHeight < gap * 1.55f || glyphHeight > gap * 2.4f) return false;
        for (var prior : heads) {
            float separation = target.centerX() - prior.centerX();
            if (prior == target || separation < gap * 1.25f || separation > gap * 2.9f
                    || prior.centerY() < glyph.maxY() - gap * .15f || prior.centerY() > glyph.maxY() + gap * .65f
                    || prior.centerX() < glyph.minX() - gap * .85f || prior.centerX() >= glyph.minX()
                    || prior.area() * 1.35f > target.area() || !LedgerHeadRecovery.compactOpticalGraceHead(prior, gap)) continue;
            int[] stem = StemAttachmentEvidence.attachedRawStem(gray, width, height, prior, gap * .65f);
            if (stem == null || stem[2] >= 0 || Math.abs(stem[0] - glyph.minX()) > gap * .18f
                    || Math.abs(stem[1] - glyph.minY()) > gap * .28f) continue;
            if (ShortDownstemGrace.unslashedDoubleUpFlags(gray, width, height, prior.centerX(), prior.centerY(), gap))
                return true;
        }
        return false;
    }

    private static boolean flatFragmentOnOwnedShaft(
            byte[] gray,
            int width,
            int height,
            Component glyph,
            Component head,
            List<Component> heads,
            float gap) {
        if (gray == null || heads == null) return false;
        for (Component other : heads) {
            if (other == head
                    || other.centerX() >= head.centerX() - gap * .7f
                    || other.centerY() <= glyph.maxY() + gap * .35f
                    || other.centerY() - glyph.maxY() > gap * 2.5f) continue;
            int[] shaft =
                    StemAttachmentEvidence.attachedRawStem(
                            gray,
                            width,
                            height,
                            other,
                            gap,
                            Math.max(1, Math.round(gap * .16f)),
                            205);
            if (shaft == null
                    || shaft[2] != -1
                    || shaft[1] >= glyph.minY() - gap * .3f
                    || Math.abs(shaft[0] - glyph.minX()) > gap * .35f
                    || glyph.maxX() - shaft[0] > gap * .8f) continue;
            return true;
        }
        return false;
    }

    private static boolean flatFragmentOnRomanStrings(
            byte[] gray,
            int width,
            int height,
            Component glyph,
            Component head,
            List<Component> heads,
            float gap) {
        if (gray == null || heads == null) return false;
        var fragment =
                new PrintedRomanStrings.Box(glyph.minX(), glyph.minY(), glyph.maxX() + 1, glyph.maxY() + 1);
        for (var other : heads) {
            if (head.centerX() - other.centerX() < gap * 2.1f
                    || head.centerX() - other.centerX() > gap * 3.55f
                    || Math.abs(other.centerX() - glyph.centerX()) > gap * .65f
                    || other.centerY() - glyph.maxY() < gap * .85f
                    || other.centerY() - glyph.maxY() > gap * 2.3f) continue;
            if (PrintedRomanStrings.ownsAccidentalFragment(
                    gray, width, height, fragment, other.centerX(), other.centerY(), gap)) return true;
        }
        return false;
    }

    private static boolean croppedFlatBowlOwnsNaturalCandidate(
            byte[] gray, int width, int height, List<AccidentalCandidate> candidates,
            AccidentalCandidate clipped, Component head, float gap) {
        var c = clipped.component();
        if (clipped.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                || head.minX() - c.maxX() < gap * .10f || head.minX() - c.maxX() > gap * .45f
                || c.maxY() - c.minY() + 1 < gap * 2.15f || c.maxY() - c.minY() + 1 > gap * 2.55f
                || !DoubleSharpEvidence.hasSingleUpperFlatSpine(gray, width, c, gap)) return false;
        for (var candidate : candidates) {
            var whole = candidate.component();
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || whole.minX() != c.minX() || whole.maxX() != c.maxX() || whole.minY() != c.minY()
                    || whole.maxY() - c.maxY() < gap * .20f || whole.maxY() - c.maxY() > gap * .40f
                    || !ChordAccidentalEvidence.rawFlatFromBowl(gray, width, height, List.of(candidate), head, gap)) continue;
            return true;
        }
        return false;
    }

    // A flat-shaped sign can be a natural whose middle crosses a rule.
    // Preserve the original reading for later ink checks only when the
    // alternative adds a tiny piece of the same continuous staff line.
    private static boolean staffJoinedFlatSource(
            byte[] labels, byte[] gray, int width, AccidentalCandidate first,
            AccidentalCandidate second, float gap, Map<Object, List<Object>> fragments) {
        if (gray == null || labels == null || fragments == null
                || (first.label() == 0 ? second.label() : first.label()) != OmrMeasurePostProcessor.CLEF_OR_KEY
                || first.label() != 0 && second.label() != 0) return false;
        var joined = (first.label() == 0 ? first : second).component();
        var original = (first.label() == 0 ? second : first).component();
        if (joined.minX() != original.minX() || joined.maxX() != original.maxX()
                || joined.minY() != original.minY() || joined.maxY() != original.maxY()) return false;
        var parents = fragments.get(joined);
        if (parents == null || parents.size() != 2) return false;
        if (!(parents.get(0) instanceof Component a) || !(parents.get(1) instanceof Component b)) return false;
        Component piece = a == original ? b : b == original ? a : null;
        return piece != null && piece != original
                && joined.area() == original.area() + piece.area()
                && piece.maxY() - piece.minY() + 1 <= .20f * gap && piece.area() <= original.area() / 16
                && NaturalSignEvidence.staffOwnsAccidentalFragment(labels, gray, width, piece, joined, gap);
    }

    static WrittenAccidentalChoice chooseWrittenAccidental(
            byte[] labels,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap,
            List<Component> heads,
            byte[] gray) {
        return chooseWrittenAccidental(labels, width, height, candidates, head, gap, heads,
                gray, Map.of());
    }

    // A second join flattens the fragment list of a previously assembled sign.
    private static boolean sameCrossbarInk(AccidentalCandidate joined, AccidentalCandidate sign,
            Map<Object, List<Object>> fragments) {
        if (joined.label() != 0 || sign.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) return false;
        var a = joined.component();
        var b = sign.component();
        if (a.minX() != b.minX() || a.maxX() != b.maxX() || a.minY() != b.minY() || a.maxY() != b.maxY())
            return false;
        var full = fragments.get(a);
        if (full == null) return false;
        var source = fragments.get(b);
        return source == null ? full.contains(b) : !source.isEmpty() && full.containsAll(source);
    }

    // A heavy natural can resemble a sharp in the labels. Require the two ink
    // bridges and the empty corners opposite the extended spines in both rasters.
    private static float openCornerNatural(byte[] labels, byte[] gray, byte[] original,
            int width, int height, Component glyph, Component head, float gap) {
        int w = glyph.maxX() - glyph.minX() + 1, h = glyph.maxY() - glyph.minY() + 1;
        if (!Float.isFinite(gap) || gap < 7 || gap > 30 || w < gap * .68f || w > gap * 1.42f
                || h < gap * 2.35f || h > gap * 3.6f || Math.abs(head.centerY() - glyph.centerY()) > gap * .5f
                || head.centerX() - glyph.maxX() < gap * .3f || head.centerX() - glyph.maxX() > gap * 1.4f
                || gray == original || !sameRaster(gray, original) || gray.length != (long) width * height
                || labels == null || labels.length != gray.length
                || glyph.minX() < 2 || glyph.maxX() >= width - 2 || glyph.minY() < 2 || glyph.maxY() >= height - 2)
            return Float.NaN;
        int mid = Math.round(glyph.centerX());
        // With a clipped left stem, the adjoining symbol may own its tip.
        int x0 = mid - (int) (.30f * h), y0 = glyph.minY() - (h > 2.9f * w ? (int) (.225f * h) : 0);
        if (x0 < 0 || y0 < 0 || mid >= glyph.maxX()) return Float.NaN;
        int cut = signCut(gray, width, glyph), rawCut = signCut(original, width, glyph);
        if (cut < 0 || rawCut < 0) return Float.NaN;
        var a = naturalCorners(labels, gray, width, x0, mid, glyph.maxX(), y0, glyph.maxY(), cut);
        if (a == null) {
            // Soft crossbars can be thinner than the dark-core threshold allows.
            // Require the complete sign on the original before retrying the
            // corrected plane, where a rule can bleed into the last tip row.
            var source = naturalCorners(labels, original, width, x0, mid, glyph.maxX(), y0, glyph.maxY(),
                    signCut(original, width, glyph, .5f));
            if (source == null) return Float.NaN;
            int soft = signCut(gray, width, glyph, .5f);
            a = naturalCorners(labels, gray, width, x0, mid, glyph.maxX(), y0, glyph.maxY(), soft);
            if (a == null) a = naturalCorners(labels, gray, width, x0, mid, glyph.maxX(),
                    y0, source.bottom() - 1, soft);
            return a == null ? Float.NaN : WrittenAccidentalSelection.pairedCornerPitch(a, source, null, null, gap, head.centerY());
        }
        var b = naturalCorners(labels, original, width, x0, mid, glyph.maxX(), y0, glyph.maxY(), rawCut);
        NaturalCorners paper = null, source = null;
        if (b != null && (Math.abs(a.top()-b.top()) > 1 || Math.abs(a.bottom()-b.bottom()) > 1)) {
            paper = naturalCorners(labels,gray,width,x0,mid,glyph.maxX(),y0,glyph.maxY(),
                    signCut(gray,width,glyph,.5f));
            source = naturalCorners(labels,original,width,x0,mid,glyph.maxX(),y0,glyph.maxY(),
                    signCut(original,width,glyph,.5f));
        }
        return WrittenAccidentalSelection.pairedCornerPitch(a, b, paper, source, gap, head.centerY());
    }

    // Joining the slur or staff at the top of a natural can extend its box
    // toward the note. Verify the offset poles inside the two outer rules
    // only when the smaller sign survives inside the expanded candidate.
    private static float expandedNatural(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component box, Component head, float g, List<AccidentalCandidate> candidates) {
        if (!(g >= 9 && g <= 28 && box.maxX()-box.minX() >= .9f*g && box.maxX()-box.minX() <= 1.5f*g
                && box.maxX() <= head.minX() && head.minX()-box.maxX() <= .25f*g
                && head.centerY()-box.minY() >= 1.35f*g && head.centerY()-box.minY() <= 1.8f*g
                && box.maxY()-head.centerY() >= 1.45f*g && box.maxY()-head.centerY() <= 2*g)
                || gray == raw || !sameRaster(gray,raw) || labels == null || labels.length != gray.length
                || labels.length != (long)w*h || box.minX() < 2 || box.maxX() >= w-2
                || box.minY() < 2 || box.maxY() >= h-2) return Float.NaN;
        for (var c : candidates) {
            var body = c.component();
            if (c.label() != OmrMeasurePostProcessor.CLEF_OR_KEY || body.minX() != box.minX()
                    || body.maxY() != box.maxY() || body.minY() <= box.minY() || body.minY()-box.minY() > .35f*g
                    || body.maxX() >= box.maxX() || box.maxX()-body.maxX() > .4f*g
                    || body.area() < .75f*box.area()) continue;
            int a = signCut(gray,w,box), b = signCut(raw,w,box);
            if (a < 0 || b < 0) return Float.NaN;
            return innerNaturalPitch(labels,gray,raw,w,box.minX(),Math.round(body.centerX()),body.maxX(),
                    head.centerY(),g,a,b);
        }
        return Float.NaN;
    }

    static float innerNaturalPitch(byte[] labels, byte[] gray, byte[] raw, int w,
            int left, int mid, int right, float y, float g, int cut, int rawCut) {
        int start = Math.round(y-g), end = Math.round(y+1.25f*g);
        var a = naturalCorners(labels,gray,w,left,mid,right,start,end,cut);
        if (a == null) return Float.NaN;
        var b = naturalCorners(labels,raw,w,left,mid,right,start,end,rawCut);
        return WrittenAccidentalSelection.pairedCornerPitch(a,b,null,null,g,y);
    }

    static NaturalCorners naturalCorners(byte[] labels, byte[] plane, int width,
            int x0, int mid, int x1, int y0, int y1, int cut) {
        int left = 0, right = 0, top = 0, bottom = 0, upper = 0, lower = 0, nl = 0, nr = 0;
        for (int x = x0; x <= x1; x++) {
            int first = y1, last = y0, n = 0;
            for (int y = y0; y <= y1; y++) {
                if (!signInk(labels, plane, y * width + x, cut)) continue;
                if (n++ == 0) first = y;
                last = y;
            }
            // Break ties inward toward the aperture.
            if (x < mid && n >= nl) {
                left = x; top = first; lower = last; nl = n;
            } else if (x >= mid && n > nr) {
                right = x; upper = first; bottom = last; nr = n;
            }
        }
        int h = bottom - top + 1, span = right - left + 1;
        if (h < 16 || Math.min(nl, nr) < .65f * h || Math.min(upper - top, bottom - lower) < .10f * h
                || span - 1 < .15f * h || span - 1 > .30f * h) return null;
        // Look beside each selected column too. An inclined sharp's long
        // stems may cross a neighbouring column near either extreme.
        int radius = Math.max(2, Math.round(h * .09f));
        int tr = 0, bl = 0;
        for (int i = 0; i < radius; i++) {
            for (int x = Math.max(x0, right - radius); x <= Math.min(x1, right + radius); x++) {
                int k = (top + i) * width + x;
                if (labels[k] != OmrMeasurePostProcessor.STAFF && (plane[k] & 255) <= cut) tr++;
            }
            for (int x = Math.max(x0, left - radius); x <= Math.min(x1, left + radius); x++) {
                int k = (bottom - i) * width + x;
                if (labels[k] != OmrMeasurePostProcessor.STAFF && (plane[k] & 255) <= cut) bl++;
            }
        }
        if (tr >= radius || bl >= radius) return null;
        int bridges = 0, run = 0, end = 0;
        boolean open = false;
        for (int y = top; y <= bottom; y++) {
            int count = 0;
            for (int x = left; x <= right; x++)
                if (signInk(labels, plane, y * width + x, cut)) count++;
            if (count >= .85f * span) {
                run++;
                if (run == (int) Math.ceil(h * .13f)) {
                    if (++bridges > 2 || bridges == 2 && (!open || y - run - end < 2)) return null;
                }
                if (bridges == 1 && run >= .13f * h) end = y;
            } else {
                run = 0;
                if (bridges == 1 && count <= .58f * span) open = true;
            }
        }
        return bridges == 2 ? new NaturalCorners(left, right, top, bottom) : null;
    }

    private static boolean signInk(byte[] labels, byte[] plane, int k, int cut) {
        return (labels[k] == OmrMeasurePostProcessor.CLEF_OR_KEY || labels[k] == OmrMeasurePostProcessor.SYMBOL)
                && (plane[k] & 255) <= cut;
    }

    // A rule crossing the upper bar of a sharp can divide it among three
    // semantic classes. Recheck the bounded ink without the class mask, but
    // only after the ordinary reading failed on both sign and counter.
    static float dividedSharp(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            int x0, int x1, int y0, int y1, float gap, float noteY) {
        return dividedSharp(labels,gray,raw,width,height,x0,x1,y0,y1,gap,noteY,false);
    }

    static float dividedSharp(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            int x0, int x1, int y0, int y1, float gap, float noteY, boolean split) {
        int w = x1-x0+1, h = y1-y0+1;
        if (!(gap >= 9 && gap <= 28) || w < .85f*gap || w > 1.42f*gap
                || h < 2.5f*gap || h > 3.25f*gap || x0 < 2 || y0 < 2 || x1 >= width-2 || y1 >= height-2
                || Math.abs(.5f*(y0+y1)-noteY) > .26f*gap || gray == raw || !sameRaster(gray,raw)
                || labels == null || labels.length != gray.length || gray.length != (long) width*height)
            return Float.NaN;
        int head = 0, rule = 0, lower = 0, second = 0;
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
            byte label = labels[y*width+x];
            if (label == OmrMeasurePostProcessor.NOTEHEAD) {
                if (y > noteY+.1f*gap) {
                    if (split || y > noteY+.82f*gap) return Float.NaN;
                    second++;
                } else head++;
            }
            if (label == OmrMeasurePostProcessor.STAFF && y < noteY) rule++;
            if (label == OmrMeasurePostProcessor.CLEF_OR_KEY && y > noteY) lower++;
        }
        if (head < .22f*gap*gap || (!split && rule < gap) || lower < .58f*gap*gap) return Float.NaN;
        // Blur can fill both crossbars with head labels. Admit only a small,
        // separate lower fragment, then require the masked two-plane sharp.
        if (second != 0) {
            if (second < .10f*gap*gap || second > .34f*gap*gap || second >= head) return Float.NaN;
            split = true;
        }
        var box = new Component(head+lower,x0,x1,y0,y1,.5f*(x0+x1),.5f*(y0+y1));
        float fraction = split ? .64f : .52f;
        int cut = signCut(gray,width,box,fraction), rawCut = signCut(raw,width,box,fraction);
        if (cut < 0 || rawCut < 0) return Float.NaN;
        int pad = Math.round(h*.12f)+2, stride = w+2*pad, depth = h+4;
        byte[] ink = new byte[stride*depth];
        float sum = 0;
        int count = 0;
        for (int shear=-8; shear<=8; shear++) {
            var a = registeredPlane(split ? labels : null,gray,width,box,gap,cut,ink,stride,depth,pad,shear,noteY,split);
            var b = registeredPlane(split ? labels : null,raw,width,box,gap,rawCut,ink,stride,depth,pad,shear,noteY,split);
            if (a != null && a.accidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                    || b != null && b.accidental() != ScoreNoteEvent.ACCIDENTAL_SHARP) return Float.NaN;
            if (a == null || b == null || Math.abs(a.pitch()-b.pitch()) > gap*.13f) continue;
            count++;
            sum += .5f*(a.pitch()+b.pitch());
        }
        return count >= 10 && Math.abs(sum/count-noteY) < .25f*gap ? sum/count : Float.NaN;
    }

    static int signCut(byte[] plane, int width, Component glyph) {
        return signCut(plane, width, glyph, .34f);
    }

    static int signCut(byte[] plane, int width, Component glyph, float fraction) {
        int[] bins = new int[256];
        for (int y = glyph.minY() - 2; y <= glyph.maxY() + 2; y++)
            for (int x = glyph.minX() - 2; x <= glyph.maxX() + 2; x++) bins[plane[y * width + x] & 255]++;
        int low = 0, high = 255, sum = 0;
        float tail = .08f * (glyph.maxX() - glyph.minX() + 5) * (glyph.maxY() - glyph.minY() + 5);
        while (low < 255 && (sum += bins[low]) < tail) low++;
        sum = 0;
        while (high > 0 && (sum += bins[high]) < tail) high--;
        return high - low < 48 ? -1 : low + Math.round(fraction * (high - low));
    }

    static RegisteredSign registeredPlane(byte[] labels, byte[] plane, int width,
            Component glyph, float gap, int threshold, byte[] ink, int stride, int depth,
            int pad, int shear, float noteY, boolean includeHead) {
        java.util.Arrays.fill(ink, (byte) 0);
        int left = stride, right = 0, top = depth, bottom = 0, area = 0, sx = 0, sy = 0;
        for (int y = glyph.minY(); y <= glyph.maxY(); y++) {
            int shift = pad + Math.round((y - (glyph.minY() + glyph.maxY()) * .5f) * shear * .02f);
            for (int x = glyph.minX(); x <= glyph.maxX(); x++) {
                int pos = y * width + x;
                if ((labels != null && labels[pos] != OmrMeasurePostProcessor.CLEF_OR_KEY
                        && !(includeHead && labels[pos] == OmrMeasurePostProcessor.NOTEHEAD)) || (plane[pos] & 255) > threshold)
                    continue;
                int u = x - glyph.minX() + shift, v = y - glyph.minY() + 2;
                ink[v * stride + u] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                left = Math.min(left, u);
                right = Math.max(right, u);
                top = Math.min(top, v);
                bottom = Math.max(bottom, v);
                sx += u;
                sy += v;
                area++;
            }
        }
        if (area < glyph.area() * .40f) return null;
        var sign = new AccidentalCandidate(new Component(area, left, right, top, bottom,
                (float) sx / area, (float) sy / area), OmrMeasurePostProcessor.CLEF_OR_KEY);
        float natural = AccidentalPitchCenters.naturalGlyphPitch(ink, stride, depth, sign, gap);
        float sharp = AccidentalPitchCenters.sharpPitchCenter(ink, stride, depth, sign, gap);
        boolean counter = !Float.isFinite(natural) && !Float.isFinite(sharp)
                && offsetSpineAccidental(ink, stride, depth, sign, gap, true) == ScoreNoteEvent.ACCIDENTAL_NATURAL;
        if (counter) natural = (top + bottom) * .5f;
        if (Float.isFinite(natural) == Float.isFinite(sharp)) return null;
        float pitch = (Float.isFinite(natural) ? natural : sharp) + glyph.minY() - 2;
        if (Math.abs(pitch - noteY) > gap * .44f) return null;
        return new RegisteredSign(Float.isFinite(natural)
                ? ScoreNoteEvent.ACCIDENTAL_NATURAL : ScoreNoteEvent.ACCIDENTAL_SHARP, pitch, counter);
    }

    static WrittenAccidentalChoice chooseWrittenAccidental(
            byte[] labels,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap,
            List<Component> heads,
            byte[] gray,
            Map<Object, List<Object>> accidentalFragments) {
        return chooseWrittenAccidental(labels, width, height, candidates, head, gap, heads,
                gray, accidentalFragments, null);
    }

    // The staff may cut a natural just above its counter. Both the short and
    // the rejoined labels then look sharp, but the two rasters retain the poles.
    private static AccidentalCandidate splitNaturalPole(
            byte[] labels, byte[] gray, byte[] original, int width, int height, float gap, Component head,
            AccidentalCandidate a, AccidentalCandidate b, Map<Object, List<Object>> fragments) {
        if (a.label() != OmrMeasurePostProcessor.CLEF_OR_KEY || b.label() != a.label()
                || gray == original || !sameRaster(gray, original) || fragments == null) return null;
        var body = a.component().minY() > b.component().minY() ? a : b;
        var sign = body == a ? b : a;
        var whole = sign.component();
        var part = body.component();
        var pieces = fragments.get(whole);
        int extension = part.minY() - whole.minY();
        if (pieces == null || pieces.size() != 2 || !pieces.contains(part)
                || whole.minX() != part.minX() || whole.maxX() != part.maxX() || whole.maxY() != part.maxY()
                || extension < gap * .25f || extension > gap * .9f
                || Math.abs((whole.minY() + whole.maxY()) * .5f - head.centerY()) > gap * .20f)
            return null;
        var pole = (Component) pieces.get(pieces.get(0) == part ? 1 : 0);
        if (pole.minY() != whole.minY() || pole.maxY() >= part.minY()
                || pole.maxX() - whole.minX() > gap * .35f
                || labels[(pole.maxY() + 1) * width + pole.minX()] != OmrMeasurePostProcessor.STAFF)
            return null;
        return rawNaturalAtSeed(gray, width, height, whole, head, gap)
                && rawNaturalAtSeed(original, width, height, whole, head, gap) ? body : null;
    }

    // A staff rule can separate the upper pole of a flat. Its bowl alone
    // may look sharp. Require the very same bowl and a continuous left pole.
    private static boolean splitFlatPole(
            byte[] labels, byte[] gray, int width, int height, float gap, Component head,
            AccidentalCandidate bowl, AccidentalCandidate flat, Map<Object, List<Object>> fragments) {
        if (gray == null || fragments == null || bowl.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                || flat.label() != 0 && flat.label() != bowl.label() || gap < 7) return false;
        Component part = bowl.component(), whole = flat.component();
        if (part.maxX() != whole.maxX() || part.maxY() != whole.maxY()
                || part.minX() < whole.minX() || part.minX() - whole.minX() > gap * .20f
                || part.minY() - whole.minY() < gap * .40f || part.minY() - whole.minY() > gap
                || part.maxY() - part.minY() + 1 > gap * 2.20f
                || whole.maxY() - whole.minY() + 1 < gap * 2.35f
                || Math.abs(AccidentalPitchCenters.flatPitchCenter(labels, width, flat, gap) - head.centerY()) > gap * .30f)
            return false;
        var pieces = fragments.get(whole);
        if (pieces == null || !pieces.contains(part)
                || !AccidentalPitchCenters.isFlatGlyph(labels, width, height, bowl, gap)) return false;
        int edge = Math.min(whole.maxX(), whole.minX() + Math.round(gap * .40f)), clear = 0, rule = 0;
        // The bowl label can extend into a staff crossing a few rows below its top.
        int end = Math.min(whole.maxY(), part.minY() + Math.round(gap * .20f));
        for (int y = whole.minY(); y <= end; y++) {
            if (y > part.minY() && rule > 0) break;
            int row = y * width, x = whole.minX();
            while (x <= edge && (gray[row + x] & 255) >= 180) x++;
            if (x > edge) return false;
            int right = 0, staff = 0;
            for (x = edge + 1; x <= whole.maxX(); x++) {
                if ((gray[row + x] & 255) < 108) right++;
                if (labels[row + x] == OmrMeasurePostProcessor.STAFF) staff++;
            }
            if (right == 0) {
                if (y <= part.minY()) clear++;
            } else if (staff >= gap * .30f) rule++;
            else return false;
        }
        return clear >= gap * .30f && rule > 0;
    }

    static WrittenAccidentalChoice chooseWrittenAccidental(
            byte[] labels,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap,
            List<Component> heads,
            byte[] gray,
            Map<Object, List<Object>> accidentalFragments, byte[] original) {
        AccidentalCandidate best = null, recovered = null, ruled = null;
        int recoveredSign = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        boolean disputed = false;
        int bestAccidental = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        float bestDistance = Float.MAX_VALUE;
        boolean ambiguous = false, repeatedSharp = false;
        Component printedBowl = null;
        AccidentalCandidate assembled = null;
        for (AccidentalCandidate candidate : candidates) {
            Component glyph = candidate.component();
            if (candidate.label() == OmrMeasurePostProcessor.CLEF_OR_KEY && original != null
                    && head.minX() - glyph.minX() >= .65f * gap && head.minX() - glyph.minX() <= 1.5f * gap
                    && head.centerY() - glyph.minY() >= 1.05f * gap && head.centerY() - glyph.minY() <= 1.85f * gap
                    && glyph.maxY() - head.centerY() >= 1.25f * gap && glyph.maxY() - head.centerY() <= 3 * gap
                    && glyph.maxX() >= head.minX() - .48f * gap
                    && (ruled == null || glyph.area() > ruled.component().area())) ruled = candidate;
            float horizontal = head.minX() - glyph.maxX();
            if (horizontal < -gap * .35f
                    || horizontal > gap * (heads == null ? 1.35f : 4.2f)
                    || head.centerX() - glyph.centerX() < gap * .65f) continue;
            if (Math.abs(glyph.centerY() - head.centerY()) > gap * 1.8f) continue;
            float enclosedNatural = WrittenAccidentalSelection.enclosedNaturalPitch(labels, gray, width, candidate, gap);
            float doubleFlatCenter = AccidentalPitchCenters.doubleFlatPitchCenter(labels, width, height, candidate, gap);
            float sharpCenter = AccidentalPitchCenters.sharpPitchCenter(labels, width, height, candidate, gap);
            if (Float.isFinite(sharpCenter) && candidate.label() == OmrMeasurePostProcessor.CLEF_OR_KEY) {
                // An overlapping accidental can lend a second spine to a flat's bounding box.
                var owned = AccidentalPitchCenters.isolatedAccidentalInk(labels, width, height, candidate, gap);
                if (owned == null && AccidentalPitchCenters.isFlatGlyphCore(labels, width, height, candidate, gap)
                        && !Float.isFinite(AccidentalPitchCenters.uprightSharpPitchCenter(labels, width, height, candidate, gap, null))
                        && Math.abs(AccidentalPitchCenters.flatPitchCenter(labels, width, candidate, gap) - head.centerY()) <= gap * .25f
                        && (pairedFlatBeforeSharp(gray, original, width, height, glyph, head, gap)
                            || isolatedFlatBowl(labels, gray, original, width, height, glyph, head, gap)))
                    sharpCenter = Float.NaN;
                if (owned != null
                        && AccidentalPitchCenters.isFlatGlyphCore(owned.labels(), owned.width(), owned.height(), owned.candidate(), gap)
                        && !Float.isFinite(AccidentalPitchCenters.uprightSharpPitchCenter(
                                owned.labels(), owned.width(), owned.height(), owned.candidate(), gap, null)))
                    sharpCenter = Float.NaN;
            }
            int offsetSpine = offsetSpineAccidental(labels, width, height, candidate, gap);
            int accidental =
                    Float.isFinite(enclosedNatural)
                            ? ScoreNoteEvent.ACCIDENTAL_NATURAL
                            : Float.isFinite(doubleFlatCenter)
                            ? ScoreNoteEvent.ACCIDENTAL_DOUBLE_FLAT
                            : DoubleSharpGlyph.matches(
                                            labels,
                                            width,
                                            height,
                                            glyph.minX(),
                                            glyph.minY(),
                                            glyph.maxX(),
                                            glyph.maxY(),
                                            (byte) 0,
                                            gap)
                                    ? ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP
                                    : offsetSpine != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                                            ? offsetSpine
                                            : isNaturalGlyph(labels, width, height, candidate, gap)
                                                    ? ScoreNoteEvent.ACCIDENTAL_NATURAL
                                                    : Float.isFinite(sharpCenter)
                                                            ? ScoreNoteEvent.ACCIDENTAL_SHARP
                                                            : AccidentalPitchCenters.isFlatGlyph(
                                                                            labels, width, height,
                                                                            candidate, gap)
                                                                    ? ScoreNoteEvent.ACCIDENTAL_FLAT
                                                                    : ScoreNoteEvent
                                                                            .ACCIDENTAL_FROM_KEY;
            RegisteredSign registered = null;
            if (original != null && accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                registered = WrittenAccidentalSelection.registeredSign(labels, gray, original, width, height, candidate, head, gap);
                if (registered != null) {
                    accidental = registered.accidental();
                    if (accidental == ScoreNoteEvent.ACCIDENTAL_SHARP) sharpCenter = registered.pitch();
                }
            }
            if (original != null && candidate.label() == OmrMeasurePostProcessor.CLEF_OR_KEY
                    && (accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY || accidental == ScoreNoteEvent.ACCIDENTAL_SHARP)) {
                float pitch = openCornerNatural(labels, gray, original, width, height, glyph, head, gap);
                if (!Float.isFinite(pitch) && accidental == ScoreNoteEvent.ACCIDENTAL_SHARP)
                    pitch = expandedNatural(labels,gray,original,width,height,glyph,head,gap,candidates);
                if (Float.isFinite(pitch)) {
                    registered = null;
                    enclosedNatural = pitch;
                    accidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                }
            }
            if (candidate.label() == 0 && horizontal >= gap && heads != null
                    && (accidental == ScoreNoteEvent.ACCIDENTAL_NATURAL
                            || accidental == ScoreNoteEvent.ACCIDENTAL_SHARP)
                    && previousHeadOwnsJoinedNatural(labels, gray, width, height, candidates,
                            heads, head, glyph, gap)) continue;
            if (accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            if (accidental == ScoreNoteEvent.ACCIDENTAL_SHARP
                    && candidate.label() == 0
                    && NaturalSignEvidence.joinsNaturalToHeadAndStaff(
                            labels, gray, width, height, candidates, head, gap, glyph,
                            accidentalFragments.get(glyph))) continue;
            if (accidental == ScoreNoteEvent.ACCIDENTAL_NATURAL
                    && croppedFlatBowlOwnsNaturalCandidate(gray, width, height, candidates, candidate, head, gap))
                continue;
            if (accidental == ScoreNoteEvent.ACCIDENTAL_NATURAL
                    && naturalOnPreviousFlag(labels, gray, width, height, glyph, head, heads, gap))
                continue;
            if (accidental == ScoreNoteEvent.ACCIDENTAL_SHARP
                    && priorDoubleFlag(labels, gray, width, height, glyph, head, heads, gap))
                continue;
            if (accidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                    && flatFragmentOnOwnedShaft(gray, width, height, glyph, head, heads, gap))
                continue;
            if (accidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                    && horizontal > gap * 1.7f
                    && candidate.label() == OmrMeasurePostProcessor.SYMBOL
                    && flatFragmentOnRomanStrings(gray, width, height, glyph, head, heads, gap))
                continue;
            if (accidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                    && (containsCompleteNatural(labels, width, height, candidate, candidates, gap)
                            || heads != null
                                    && containsPrintedNatural(
                                            gray,
                                            width,
                                            height,
                                            candidate,
                                            candidates,
                                            heads,
                                            gap))) continue;
            if (accidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                    && glyph.maxX() > head.minX()
                    && glyph.minX() > head.minX() - gap * .55f
                    && glyph.maxY() <= head.maxY()) continue;
            // A sharp belongs at the centre of its crossbars. Extra staff ink can
            // shift its pixel centroid toward another head in the same chord.
            float pitchCenter =
                    accidental == ScoreNoteEvent.ACCIDENTAL_DOUBLE_FLAT
                            ? doubleFlatCenter
                            : accidental == ScoreNoteEvent.ACCIDENTAL_SHARP
                                            && Float.isFinite(sharpCenter)
                                    ? sharpCenter
                                    : accidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                                            ? AccidentalPitchCenters.flatPitchCenter(labels, width, candidate, gap)
                                            : glyph.centerY();
            float measuredNatural = Float.NaN;
            if (accidental == ScoreNoteEvent.ACCIDENTAL_NATURAL) {
                measuredNatural = registered != null ? registered.pitch() : Float.isFinite(enclosedNatural) ? enclosedNatural
                        : AccidentalPitchCenters.naturalGlyphPitch(labels, width, height, candidate, gap);
                if (Float.isFinite(measuredNatural)) pitchCenter = measuredNatural;
            }
            boolean alignedNatural = Float.isFinite(measuredNatural)
                    && Math.abs(measuredNatural - head.centerY()) <= gap * .20f;
            // A sharp's measured crossbar centre must not reach the next staff
            // position. Keep subpixel/font tolerance below the half-gap step.
            float tolerance =
                    accidental == ScoreNoteEvent.ACCIDENTAL_NATURAL
                            ? .90f
                            : accidental == ScoreNoteEvent.ACCIDENTAL_SHARP ? .45f : .65f;
            if (Math.abs(pitchCenter - head.centerY()) > gap * tolerance) continue;
            if (heads != null) {
                boolean otherOwner = false;
                boolean displacedNaturalOwner = false;
                for (Component other : heads) {
                    if (other == head) continue;
                    if (Math.abs(other.centerX() - head.centerX()) < gap * .7f
                            && Math.abs(other.centerY() - pitchCenter) + gap * .12f
                                    < Math.abs(head.centerY() - pitchCenter)) otherOwner = true;
                    if (Float.isFinite(measuredNatural)
                            && Math.abs(other.centerX() - head.centerX()) >= gap * .70f
                            && Math.abs(other.centerX() - head.centerX()) <= gap * 1.55f
                            && Math.abs(other.centerY() - head.centerY()) >= gap * .36f
                            && Math.abs(other.centerY() - head.centerY()) <= gap * .68f
                            && sharedAccidentalChordShaft(labels, width, height, head, other, gap)) {
                        if (Math.abs(other.centerY() - measuredNatural) <= gap * .20f
                                && Math.abs(head.centerY() - measuredNatural) >= gap * .35f) otherOwner = true;
                        if (alignedNatural && other.centerX() < head.centerX()) displacedNaturalOwner = true;
                    }
                    if (horizontal > gap * 1.35f
                            && other.centerX() > glyph.maxX() + gap * .2f
                            && other.centerX() < head.minX() - gap * .3f
                            && Math.abs(other.centerY() - head.centerY()) < gap * 2
                            && !(accidental == ScoreNoteEvent.ACCIDENTAL_NATURAL
                                    && candidate.label() == OmrMeasurePostProcessor.CLEF_OR_KEY
                                    && Math.abs(pitchCenter - head.centerY()) <= gap * .2f
                                    && head.centerX() - other.centerX() <= gap * 1.6f
                                    && maskedChordSeam(labels, gray, original, width, height,
                                            other.maxX(), head.minX(), Math.round(other.centerY()),
                                            Math.round(head.centerY()), gap))
                            && (!sharedAccidentalChordShaft(labels, width, height, head, other, gap)
                                    || accidental == ScoreNoteEvent.ACCIDENTAL_SHARP
                                            && sharpOwnedByEarlierCompactDyad(
                                                    gray,
                                                    width,
                                                    height,
                                                    head,
                                                    other,
                                                    heads,
                                                    glyph,
                                                    pitchCenter,
                                                    gap))) otherOwner = true;
                }
                if (otherOwner) continue;
                if (horizontal > gap * 1.35f
                        && (Math.abs(pitchCenter - head.centerY()) > gap * .45f
                                || accidental != ScoreNoteEvent.ACCIDENTAL_NATURAL
                                        && accidental != ScoreNoteEvent.ACCIDENTAL_SHARP
                                        && accidental != ScoreNoteEvent.ACCIDENTAL_FLAT)) continue;
                if (horizontal > gap * 1.35f
                        && !(displacedNaturalOwner && horizontal <= gap * 1.8f)
                        && !(accidental == ScoreNoteEvent.ACCIDENTAL_SHARP
                                && candidate.label() == OmrMeasurePostProcessor.CLEF_OR_KEY
                                && horizontal <= gap * 1.8f
                                && Math.abs(pitchCenter - head.centerY()) <= gap * .20f
                                && heads.stream().anyMatch(other -> other != head
                                        && head.centerX() - other.centerX() >= gap * .70f
                                        && Math.abs(other.centerY() - head.centerY()) >= gap * .32f
                                        && Math.abs(other.centerY() - head.centerY()) <= gap * 1.15f
                                        && sharedAccidentalChordShaft(
                                                labels, width, height, head, other, gap)))) {
                    int chordHeads = 0;
                    boolean displacedPartner = false, headInsideGlyph = false;
                    for (Component other : heads) {
                        if ((Math.abs(other.centerX() - head.centerX()) < gap * .7f
                                        || sharedAccidentalChordShaft(
                                                labels, width, height, head, other, gap))
                                && Math.abs(other.centerY() - head.centerY()) < gap * 4) chordHeads++;
                        if (other.centerX() >= glyph.minX() - gap * .2f
                                && other.centerX() <= glyph.maxX() + gap * .2f
                                && other.centerY() >= glyph.minY()
                                && other.centerY() <= glyph.maxY()) headInsideGlyph = true;
                    }
                    for (AccidentalCandidate partner : candidates) {
                        Component p = partner.component();
                        if (Math.abs(p.centerX() - glyph.centerX()) <= gap * .4f
                                || p.centerX() > head.minX() - gap * .2f
                                || Math.abs(p.centerX() - glyph.centerX()) > gap * 2.5f
                                || Math.abs(p.centerY() - pitchCenter) > gap * 4) continue;
                        if (isNaturalGlyph(labels, width, height, partner, gap)
                                || AccidentalPitchCenters.isSharpGlyph(labels, width, height, partner, gap)
                                || AccidentalPitchCenters.isFlatGlyph(labels, width, height, partner, gap))
                            displacedPartner = true;
                    }
                    if (chordHeads < 2 || headInsideGlyph || !displacedPartner) continue;
                }
            }
            // Optical recovery never competes with a recognized accidental or resolves a tie.
            if (registered != null) {
                // A connected component can reach us from two candidate lists.
                // Only distinct evidence can conflict with an optical reading.
                if (recovered != null && (!candidate.equals(recovered) || accidental != recoveredSign))
                    disputed = true;
                recovered = candidate;
                recoveredSign = accidental;
                continue;
            }
            if (horizontal < bestDistance) {
                best = candidate;
                bestAccidental = accidental;
                bestDistance = horizontal;
                ambiguous = false;
                repeatedSharp = false;
                printedBowl = null;
            } else if (horizontal == bestDistance && candidate != best) {
                if (bestAccidental == ScoreNoteEvent.ACCIDENTAL_SHARP) {
                    if (candidate.equals(best)) {
                        repeatedSharp = true;
                        continue;
                    }
                    if (accidental == ScoreNoteEvent.ACCIDENTAL_SHARP) {
                        var body = splitNaturalPole(labels, gray, original, width, height, gap, head,
                                best, candidate, accidentalFragments);
                        if (body != null) {
                            best = body;
                            bestAccidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                            repeatedSharp = false;
                            continue;
                        }
                    }
                    if (accidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                            && splitFlatPole(labels, gray, width, height, gap, head, best, candidate, accidentalFragments)) {
                        printedBowl = best.component();
                        best = candidate;
                        bestAccidental = accidental;
                        repeatedSharp = false;
                        continue;
                    }
                } else if (bestAccidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                        && accidental == ScoreNoteEvent.ACCIDENTAL_SHARP
                        && splitFlatPole(labels, gray, width, height, gap, head, candidate, best, accidentalFragments)) {
                    printedBowl = candidate.component();
                    continue;
                }
                if (accidental == ScoreNoteEvent.ACCIDENTAL_SHARP && bestAccidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                        && NaturalSignEvidence.assembledSharp(labels, gray, original, width, height, gap,
                                head, head, candidate, best, accidentalFragments)) {
                    best = assembled = candidate;
                    bestAccidental = accidental;
                    printedBowl = null;
                    continue;
                }
                if (bestAccidental == ScoreNoteEvent.ACCIDENTAL_SHARP && accidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                        && NaturalSignEvidence.assembledSharp(labels, gray, original, width, height, gap,
                                head, head, best, candidate, accidentalFragments)) {
                    assembled = best;
                    continue;
                }
                if (accidental == bestAccidental && accidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                        && staffJoinedFlatSource(labels, gray, width, best, candidate, gap, accidentalFragments)) {
                    if (best.label() == 0) best = candidate;
                    continue;
                }
                AccidentalCandidate sourceNatural =
                        accidental == bestAccidental && accidental == ScoreNoteEvent.ACCIDENTAL_NATURAL
                                ? naturalBeforeSameBoundsStaffFragment(
                                        labels, gray, width, best, candidate, gap, accidentalFragments)
                                : null;
                if (sourceNatural != null) {
                    best = sourceNatural;
                } else if (accidental != ScoreNoteEvent.ACCIDENTAL_SHARP
                        || bestAccidental != accidental
                        || !sameSharpSource(best, candidate, accidentalFragments)) {
                    ambiguous = true;
                } else if (best.label() == 0) {
                    best = candidate;
                }
            }
        }
        ambiguous |= repeatedSharp;
        // A joined flat on the very same ink is a competing reading of
        // that source, not independent evidence against its two crossbars.
        if (!ambiguous && !disputed && recovered != null && best != null
                && recoveredSign == ScoreNoteEvent.ACCIDENTAL_SHARP
                && bestAccidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                && sameCrossbarInk(best, recovered, accidentalFragments)) {
            var b = recovered.component();
            if (Float.isFinite(dividedSharp(labels,gray,original,width,height,
                    b.minX(),b.maxX(),b.minY(),b.maxY(),gap,head.centerY()))) {
                best = assembled = recovered;
                bestAccidental = recoveredSign;
                printedBowl = null;
            }
        }
        if (best == null && !ambiguous && !disputed && recovered != null) {
            best = recovered;
            bestAccidental = recoveredSign;
        }
        if (!ambiguous && bestAccidental == ScoreNoteEvent.ACCIDENTAL_NATURAL) {
            best =
                    originalNaturalBeforeStaffFragment(
                            labels,
                            gray,
                            width,
                            height,
                            candidates,
                            head,
                            gap,
                            best,
                            accidentalFragments.get(best.component()));
        }
        if (best == null && !ambiguous && !disputed && ruled != null) {
            var ink = ruled.component();
            if (BeamOccludedNatural.ruledNatural(labels, gray, original, width, height,
                    ink.minX(), head.minX(), head.centerY(), gap)
                    && (heads == null || heads.stream().noneMatch(peer -> peer != head
                            && peer.centerX() > ink.minX() && peer.centerX() < head.centerX()
                            && Math.abs(peer.centerY() - head.centerY()) < .64f * gap))) {
                best = ruled;
                bestAccidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
            }
        }
        var choice = new WrittenAccidentalChoice(
                best == null ? ScoreNoteEvent.ACCIDENTAL_FROM_KEY : bestAccidental,
                best == null ? null : printedBowl != null ? printedBowl : best.component(),
                head,
                candidates.size(),
                heads == null ? 0 : heads.size(),
                ambiguous);
        return assembled != null && assembled == best && !ambiguous ? choice.withProvedSharp() : choice;
    }

    /** A neighboring downstem can make the outer edge of a natural look like a sharp. */
    static boolean naturalClippedAtHarmonicStem(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            Component glyph, Component head, float gap) {
        if (source == null || source.length != gray.length || gap < 10 || gap > 26) return false;
        int span = glyph.maxX() - glyph.minX() + 1, depth = glyph.maxY() - glyph.minY() + 1;
        if (span < gap * 1.14f || span > gap * 1.51f
                || depth < gap * 2.75f || depth > gap * 3.35f
                || head.minX() - glyph.minX() < gap * .98f || head.minX() - glyph.minX() > gap * 1.30f
                || glyph.maxX() < head.minX() || glyph.maxX() - head.minX() > gap * .26f
                || Math.abs(glyph.centerY() - head.centerY()) > gap * .25f) return false;
        float touch = head.centerY() - gap * 1.5f;
        if (!ArtificialHarmonics.symbolDiamond(labels, gray, width, height, head.centerX(), touch, gap)
                || !ArtificialHarmonics.symbolDiamond(labels, source, width, height, head.centerX(), touch, gap)
                || !ArtificialHarmonics.joinedQuarterStem(gray, width, height, head.centerX(), head.centerY(), gap, -1)
                || !ArtificialHarmonics.joinedQuarterStem(source, width, height, head.centerX(), head.centerY(), gap, -1))
            return false;
        // The crossbars and open spine endpoints must survive in the same crop to the left of the stem.
        int right = head.minX() - Math.round(gap * .18f);
        var clipped = new Component(1, glyph.minX(), right, glyph.minY(), glyph.maxY(),
                (glyph.minX() + right) * .5f, glyph.centerY());
        return AccidentalRailEvidence.rawNaturalAtSeed(gray, width, height, clipped, head, gap, 0, 180)
                && AccidentalRailEvidence.rawNaturalAtSeed(source, width, height, clipped, head, gap, 0, 180);
    }

    /** A narrow upper-ledger natural can share a semantic island with the entering slur. */
    static boolean printedNaturalOnUpperLedger(
            byte[] gray, int width, int height, Component glyph, Component head,
            float gap, float staffBottom) {
        float firstLine = staffBottom - 4 * gap;
        int span = glyph.maxX() - glyph.minX() + 1;
        int depth = glyph.maxY() - glyph.minY() + 1;
        float advance = head.minX() - glyph.maxX();
        if (gray == null || !Float.isFinite(firstLine) || gap < 9 || gap > 27
                || firstLine - head.centerY() < gap * 1.30f
                || span < gap * .76f || span > gap * 1.12f
                || depth < gap * 2.56f || depth > gap * 3.24f
                || glyph.area() < span * depth * .45f
                || advance < gap * .25f || advance > gap * .98f
                || Math.abs(glyph.centerY() - head.centerY()) > gap * .23f) return false;

        if (provesOwnedLedgerNatural(gray, width, height, glyph, head, gap, firstLine)) return true;
        for (int side : new int[] {1, -1}) {
            var lines = PrintedDirectionStaff.printedRules(
                    gray, width, height, head.centerX() + side * gap * .6f, staffBottom, gap);
            if (lines == null || Math.abs(lines[0] - staffBottom) > gap * .25f
                    || Math.abs(lines[1] - gap) > gap * .07f) continue;
            float printedGap = Math.round(lines[1]);
            if (provesOwnedLedgerNatural(
                    gray, width, height, glyph, head, printedGap, lines[0] - 4 * printedGap)) return true;
        }
        return false;
    }

    private static boolean provesOwnedLedgerNatural(
            byte[] gray, int width, int height, Component glyph, Component head, float gap, float firstLine) {
        var component = new AccidentalCandidate(glyph, OmrMeasurePostProcessor.SYMBOL);
        if (Float.isFinite(EnsembleKeySignatures.printedSignatureSharp(gray, width, height, component, gap, true))) return false;
        for (int dx = -1; dx <= 1; dx++)
            for (int dy = -2; dy <= 2; dy++)
                if (AccidentalPitchCenters.provesNaturalMeterInk(gray, width, height, glyph.minX() + dx, glyph.maxX() + dx,
                        head.centerY() + dy, gap, Math.round(firstLine))) return true;
        return false;
    }

    /** A fused mask can join two chords even though their raw upward shafts are distinct. */
    private static boolean sharpOwnedByEarlierCompactDyad(
            byte[] gray,
            int width,
            int height,
            Component head,
            Component earlier,
            List<Component> heads,
            Component sharp,
            float pitchCenter,
            float gap) {
        float spacing = head.centerX() - earlier.centerX();
        float glyphGap = earlier.minX() - sharp.maxX();
        float earlyError = Math.abs(pitchCenter - earlier.centerY());
        if (gray == null
                || spacing < gap * 1.38f
                || spacing > gap * 1.77f
                || glyphGap < gap * .1f
                || glyphGap > gap * 1.3f
                || earlyError > gap * .24f
                || earlyError + gap * .08f >= Math.abs(pitchCenter - head.centerY())) return false;

        var budget = new PrintedBeamShafts.Budget(60_000);
        var previous =
                PrintedBeamShafts.at(
                        gray, width, height, earlier.centerX(), earlier.centerY(), gap, budget);
        if (previous.size() != 1 || previous.get(0).direction() != -1) return false;
        Component partner = null;
        for (Component other : heads) {
            float pitchSpace = head.centerY() - other.centerY();
            if (Math.abs(head.centerX() - other.centerX()) > gap * .17f
                    || pitchSpace < gap * .8f
                    || pitchSpace > gap * 1.2f) continue;
            if (partner != null) return false;
            partner = other;
        }
        if (partner == null) return false;
        var current =
                PrintedBeamShafts.at(
                        gray, width, height, partner.centerX(), partner.centerY(), gap, budget);
        if (current.size() != 1 || current.get(0).direction() != -1) return false;
        var before = previous.get(0);
        var after = current.get(0);
        int column = (after.left() + after.right()) / 2;
        return after.left() - before.right() >= gap * 1.25f
                && Math.abs(after.endY() - before.endY()) <= gap * .42f
                && column - head.centerX() >= gap * .46f
                && column - head.centerX() <= gap * .82f
                && StackedHeadSplitting.darkColumn(
                        gray,
                        width,
                        column,
                        Math.round(partner.centerY()),
                        Math.round(head.centerY() - gap * .16f),
                        .92f);
    }

    /** Keep the complete natural's source when a staff fragment extends its right edge. */
    private static AccidentalCandidate originalNaturalBeforeStaffFragment(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap,
            AccidentalCandidate joined,
            List<Object> parents) {
        if (gray == null
                || joined.label() != 0
                || parents == null
                || parents.size() != 2
                || joined.component().maxX() < head.minX()) return joined;
        var left = (Component) parents.get(0);
        var right = (Component) parents.get(1);
        if (left.minX() > right.minX()) {
            var swap = left;
            left = right;
            right = swap;
        }
        if (right.minX() <= left.maxX()
                || right.maxX() != joined.component().maxX()
                || right.minY() < left.minY()
                || right.maxY() > left.maxY()
                || right.maxY() - right.minY() + 1 > gap * .20f
                || right.area() * 16 > left.area()
                || left.maxX() >= head.minX()
                || head.minX() - left.maxX() > gap * .65f
                || Math.abs(left.centerY() - head.centerY()) > gap * .35f
                || !staffRuleBetweenFragments(labels, gray, width, left, right)) return joined;
        for (var original : candidates) {
            if (original.component() == left
                    && original.label() == OmrMeasurePostProcessor.CLEF_OR_KEY
                    && isNaturalGlyph(labels, width, height, original, gap)
                    && rawNaturalAtSeed(gray, width, height, left, head, gap)) return original;
        }
        return joined;
    }

    private static boolean staffRuleBetweenFragments(
            byte[] labels, byte[] gray, int width, Component left, Component right) {
        int bridge = right.minX() - left.maxX() - 1;
        if (bridge < 2) return false;
        for (int y = right.minY(); y <= right.maxY(); y++) {
            int staff = 0, dark = 0;
            for (int x = left.maxX() + 1; x < right.minX(); x++) {
                int index = y * width + x;
                if (labels[index] == OmrMeasurePostProcessor.STAFF) staff++;
                if ((gray[index] & 255) < 225) dark++;
            }
            if (dark == bridge && staff * 2 >= bridge) return true;
        }
        return false;
    }

    // Joining a staff fragment to a natural can move its right edge
    // inside the earlier head. Use the intact sign to test ownership.
    private static boolean previousHeadOwnsJoinedNatural(byte[] labels, byte[] gray, int width, int height,
            List<AccidentalCandidate> candidates, List<Component> heads, Component head,
            Component joined, float gap) {
        if (gray == null || Math.abs(head.centerY() - joined.centerY()) < .35f * gap) return false;
        for (var other : heads) {
            if (other.minX() > joined.maxX() || other.centerX() <= joined.maxX()
                    || head.centerX() - other.centerX() < 1.55f * gap
                    || Math.abs(other.centerY() - joined.centerY()) > .20f * gap) continue;
            for (var candidate : candidates) {
                var sign = candidate.component();
                if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                        || sign.minX() != joined.minX() || sign.minY() != joined.minY() || sign.maxY() != joined.maxY()
                        || sign.maxX() >= other.minX() || other.minX() - sign.maxX() > .65f * gap
                        || Math.abs(sign.centerY() - other.centerY()) > .20f * gap) continue;
                if (isNaturalGlyph(labels, width, height, candidate, gap)
                        && NaturalSignEvidence.naturalInOriginalInk(labels, gray, width, candidate, gap)) return true;
            }
        }
        return false;
    }

    /** A staff island inside the same box does not give the same natural a second owner. */
    private static AccidentalCandidate naturalBeforeSameBoundsStaffFragment(
            byte[] labels,
            byte[] gray,
            int width,
            AccidentalCandidate first,
            AccidentalCandidate second,
            float gap,
            Map<Object, List<Object>> fragments) {
        var a = first.component();
        var b = second.component();
        if (gray == null
                || first.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                || second.label() != first.label()
                || a.minX() != b.minX() || a.maxX() != b.maxX()
                || a.minY() != b.minY() || a.maxY() != b.maxY()
                || a.area() == b.area()) return null;
        var original = a.area() < b.area() ? first : second;
        var merged = original == first ? b : a;
        var parents = fragments.get(merged);
        if (parents == null || parents.size() != 2) return null;
        int source = parents.get(0) == original.component() ? 0
                : parents.get(1) == original.component() ? 1 : -1;
        if (source < 0) return null;
        var island = (Component) parents.get(1 - source);
        return island.maxY() - island.minY() + 1 <= gap * .20f
                        && island.area() * 16 <= original.component().area()
                        && NaturalSignEvidence.staffOwnsAccidentalFragment(labels, gray, width, island, merged, gap)
                        && NaturalSignEvidence.naturalInOriginalInk(labels, gray, width, original, gap)
                ? original : null;
    }

    /** A raw join with unchanged bounds can retain the original sharp's source owner. */
    private static boolean sameSharpSource(
            AccidentalCandidate first, AccidentalCandidate second,
            Map<Object, List<Object>> accidentalFragments) {
        var joined = first.label() == 0 ? first : second;
        var original = joined == first ? second : first;
        if (joined.label() != 0 || original.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) return false;
        var joinedBounds = joined.component();
        var originalBounds = original.component();
        if (joinedBounds.minX() != originalBounds.minX() || joinedBounds.maxX() != originalBounds.maxX()
                || joinedBounds.minY() != originalBounds.minY() || joinedBounds.maxY() != originalBounds.maxY())
            return false;
        var fragments = accidentalFragments.get(joinedBounds);
        return fragments != null && fragments.stream().anyMatch(piece -> piece == originalBounds);
    }

    /** A repaired union cannot turn an intact natural plus stray rule ink into a flat. */
    private static boolean containsPrintedNatural(
            byte[] gray,
            int width,
            int height,
            AccidentalCandidate candidate,
            List<AccidentalCandidate> originals,
            List<Component> heads,
            float gap) {
        if (gray == null || candidate.label() != 0) return false;
        Component union = candidate.component();
        // A clipped semantic sharp may resemble a flat while its complete printed
        // crossbars still establish a sharp for another chord tone.
        for (Component head : heads)
            if (DoubleSharpEvidence.rawSharpFromSeed(gray, width, height, List.of(candidate), head, gap)) return false;
        for (AccidentalCandidate original : originals) {
            Component core = original.component();
            if (original.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || core.area() < union.area() * .65f
                    || core.minX() < union.minX()
                    || core.maxX() > union.maxX()
                    || core.minY() < union.minY()
                    || core.maxY() > union.maxY()) continue;
            for (Component head : heads) {
                if (head.minX() - core.maxX() < gap * .1f
                        || head.minX() - core.maxX() > gap * 1.35f
                        || Math.abs(head.centerY() - core.centerY()) > gap * .9f) continue;
                if (rawNaturalAtSeed(gray, width, height, core, head, gap)) return true;
            }
        }
        return false;
    }

    private static boolean containsCompleteNatural(
            byte[] labels,
            int width,
            int height,
            AccidentalCandidate candidate,
            List<AccidentalCandidate> originals,
            float gap) {
        if (candidate.label() != 0) return false;
        Component union = candidate.component();
        for (AccidentalCandidate original : originals) {
            Component core = original.component();
            if (original.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || core.area() < union.area() * .65f
                    || core.minX() < union.minX()
                    || core.maxX() > union.maxX()
                    || core.minY() < union.minY()
                    || core.maxY() > union.maxY()) continue;
            if (isNaturalGlyph(labels, width, height, original, gap)) return true;
        }
        return false;
    }

    // A staggered chord can put the seam between two open heads in the
    // accidental mask. Follow that exact column into the visible downstem.
    static boolean maskedChordSeam(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            int upperRight, int lowerLeft, int upperY, int lowerY, float gap) {
        if (gray == null || raw == null || labels == null || gray == raw
                || gray.length != (long) width * height || raw.length != gray.length || labels.length != gray.length
                || gap < 8 || gap > 32 || upperY < 0 || lowerY + 2.3f * gap >= height
                || lowerY - upperY < .8f * gap || lowerY - upperY > 2 * gap
                || Math.abs(upperRight - lowerLeft) > .36f * gap) return false;
        int radius = Math.round(.22f * gap);
        int first = Math.max(upperRight, lowerLeft) - radius;
        int last = Math.min(upperRight, lowerLeft) + radius;
        int tail = lowerY + Math.round(.6f * gap), end = lowerY + Math.round(2.2f * gap);
        for (int x = Math.max(first, 0); x <= Math.min(width - 1, last); x++) {
            int masked = 0, shaft = 0, ink = 0;
            for (int y = upperY; y < end; y++) {
                int p = y * width + x;
                if (y < lowerY && labels[p] == OmrMeasurePostProcessor.CLEF_OR_KEY) masked++;
                if (y >= tail && labels[p] == OmrMeasurePostProcessor.STEM_OR_REST) shaft++;
                if ((gray[p] & 255) < 185 && (raw[p] & 255) < 196) ink++;
            }
            if (masked >= gap * .32f && shaft >= .84f * (end - tail)
                    && ink >= .94f * (end - upperY)) return true;
        }
        return false;
    }

    /** Offset spine endpoints survive partially erased natural and sharp crossbars. */
    // Dense rules can hide the aperture in the label mask. In a deskewed
    // contrast plane the two solid bridges must reach the short spine ends
    // with a clear break between them and opposite, extended outer stems.
    static boolean joinedNaturalCounter(byte[] ink, int width, int left, int right,
            int first, int last, float gap) {
        int span = right - left + 1;
        if (right - left < gap * .36f || right - left > gap * .77f
                || last - first < gap || last - first > gap * 1.8f) return false;
        int above = 0, below = 0, aperture = 0;
        for (int row = first; row <= last; row++) {
            int hits = 0;
            for (int x = left; x <= right; x++)
                if (ink[row * width + x] != 0) hits++;
            if (hits >= span * .82f) {
                if (aperture == 0) above++;
                else below++;
            } else if (hits <= span * .4f) {
                if (above == 0 && row - first <= gap * .2f) continue;
                if (below != 0 || above == 0) return false;
                aperture++;
            }
        }
        return above >= gap * .35f && below >= gap * .35f && aperture >= 2;
    }

    private static int offsetSpineAccidental(
            byte[] labels, int width, int height, AccidentalCandidate candidate, float gap) {
        return offsetSpineAccidental(labels, width, height, candidate, gap, false);
    }

    private static int offsetSpineAccidental(byte[] labels, int width, int height,
            AccidentalCandidate candidate, float gap, boolean registered) {
        Component glyph = candidate.component();
        int w = glyph.maxX() - glyph.minX() + 1, h = glyph.maxY() - glyph.minY() + 1;
        if (w < gap * .6f
                || w > gap * 1.25f
                || h < gap * 2.2f
                || h > gap * 3.2f
                || glyph.area() < gap * gap * (registered ? 1.25f : .65f)
                || glyph.area() > gap * gap * (registered ? 2.30f : 1.5f)) return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        int[] counts = new int[w], first = new int[w], last = new int[w];
        java.util.Arrays.fill(first, height);
        for (int y = glyph.minY(); y <= glyph.maxY(); y++)
            for (int x = glyph.minX(); x <= glyph.maxX(); x++)
                if (candidate.matches(labels[y * width + x])) {
                    int i = x - glyph.minX();
                    counts[i]++;
                    first[i] = Math.min(first[i], y);
                    last[i] = y;
                }
        int left = 0, right = w / 2;
        for (int i = 1; i < w / 2; i++) if (counts[i] > counts[left]) left = i;
        for (int i = w / 2 + 1; i < w; i++) if (counts[i] > counts[right]) right = i;
        if (right - left < gap * .25f || counts[left] < h * .6f || counts[right] < h * .6f)
            return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        int topShift = first[right] - first[left], bottomShift = last[right] - last[left];
        if (topShift >= gap * .3f && bottomShift >= gap * .3f
                && (!registered || joinedNaturalCounter(labels, width, glyph.minX() + left,
                        glyph.minX() + right, first[right], last[left], gap)))
            return ScoreNoteEvent.ACCIDENTAL_NATURAL;
        if (topShift <= -gap * .18f && bottomShift <= -gap * .18f)
            return ScoreNoteEvent.ACCIDENTAL_SHARP;
        return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
    }
}
