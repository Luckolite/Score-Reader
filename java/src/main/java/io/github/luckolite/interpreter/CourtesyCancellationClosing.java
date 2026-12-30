// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.CLEF_OR_KEY;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.NOTEHEAD;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.STEM_OR_REST;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.countLabel;

import java.util.ArrayList;
import java.util.List;

/** Trims the playable extent when a double bar owns an adjacent cancellation preview. */
final class CourtesyCancellationClosing {
    private CourtesyCancellationClosing() {}

    static int find(byte[] labels, byte[] normalized, byte[] source, int width, int height,
            List<Integer> bounds, float bottom, float gap) {
        if (source == null || normalized == null || source == normalized || bounds.size() < 3
                || gap < 9 || gap > 25) return -1;
        int end = bounds.get(bounds.size() - 1);
        int previous = bounds.get(bounds.size() - 2);
        int from = Math.max(previous + Math.round(gap * 3), end - Math.round(gap * 5));
        int to = end - Math.round(gap * 1.8f);
        if (from <= 2 * gap || end >= width - 1 || from >= to) return -1;
        // Avoid fitting new geometry until there is a semantic signature seed near the edge.
        if (countLabel(labels, width, height, CLEF_OR_KEY, from, end,
                Math.round(bottom - gap * 5), Math.round(bottom + gap)) < gap * .55f) return -1;
        var frame = fitStaff(normalized, source, width, height, from - Math.round(gap * 1.3f), bottom, gap);
        if (frame == null) return -1;
        gap = frame[1];
        int top = Math.round(frame[0] - 4 * gap);
        if (top < gap * 3 || frame[0] >= height - gap * 3) return -1;
        var closing = closedDoubleRule(normalized, source, width, from, to, top, gap);
        if (closing == null) return -1;
        return prove(labels, normalized, source, width, end, top, frame, closing) != null
                ? closing.center() : -1;
    }

    record Witness(int boundary, float x, float pitchY, float staffBottom, float gap) {}

    /** A detected short last slice can be entirely outside the last playable bar. */
    static int trailingPreview(byte[] labels, byte[] normalized, byte[] source, int width, int height,
            List<Integer> bounds, float bottom, float gap) {
        if (bounds.size() < 4) return -1;
        int last = bounds.get(bounds.size() - 1);
        int previous = bounds.get(bounds.size() - 2);
        if (last - previous < gap * 1.5f || last - previous > gap * 3.7f) return -1;
        var proof = atEnding(labels, normalized, source, width, height, previous, bottom, gap, last);
        return proof == null ? -1 : proof.boundary();
    }

    /** Reread the literal natural and local staff scale at an already located row ending. */
    static Witness atEnding(byte[] labels, byte[] normalized, byte[] source, int width, int height,
            float boundary, float bottom, float gap) {
        return atEnding(labels, normalized, source, width, height, boundary, bottom, gap, -1);
    }

    /**
     * A rectangular end can enclose the courtesy itself. Fit the local rails
     * on the music side and look for the closing pair within that short envelope.
     */
    static Witness atPaddedEnding(byte[] labels, byte[] normalized, byte[] source,
            int width, int height, float end, float bottom, float gap) {
        if (source == null || normalized == null || source == normalized || gap < 9 || gap > 25
                || end < gap * 9 || end + gap * 4 >= width
                || bottom < gap * 12 || bottom + gap * 3 >= height) return null;
        if (countLabel(labels, width, height, CLEF_OR_KEY, Math.round(end - gap * 3.5f),
                Math.round(end + gap * 1.6f), Math.round(bottom - gap * 9), Math.round(bottom + gap))
                < gap * .55f) return null;

        int anchor = Math.round(end - gap * 5);
        LocalFrame frame = localEndingFrame(normalized, source, width, anchor, bottom, gap);
        if (frame == null) return null;

        // Reread only this small source-owned patch. The two images retain independent ink.
        Witness proof = endingPatch(labels, normalized, source, width, height, end, anchor, frame, 1);
        if (proof != null) return proof;
        return endingPatch(labels, normalized, source, width, height, end, anchor, frame, 1.5f);
    }

    private record LocalFrame(float bottom, float gap, float slope, int strength) {}

    private static LocalFrame localEndingFrame(byte[] normalized, byte[] source, int width,
            int anchor, float nominalBottom, float nominalGap) {
        int radius = Math.round(nominalGap * 2.25f);
        int flank = Math.max(2, Math.round(nominalGap * .28f));
        LocalFrame best = null;
        for (int slant = -8; slant <= 8; slant++) {
            float slope = slant * .04f;
            for (int spacing = -2; spacing <= 2; spacing++) {
                float gap = nominalGap * (1 + spacing * .06f);
                for (float bottom = nominalBottom - nominalGap * 5;
                        bottom <= nominalBottom + nominalGap * .6f; bottom += .8f) {
                    int strength = weakestRail(normalized, source, width, anchor,
                            bottom, gap, slope, radius, flank);
                    if (strength <= 0) continue;
                    if (best == null || strength > best.strength()) {
                        best = new LocalFrame(bottom, gap, slope, strength);
                    }
                }
            }
        }
        return best;
    }

    private static int weakestRail(byte[] normalized, byte[] source, int width, int anchor,
            float bottom, float gap, float slope, int radius, int flank) {
        int samples = radius + 1;
        int weakest = Integer.MAX_VALUE;
        for (int rule = 0; rule < 5; rule++) {
            float rail = bottom - rule * gap;
            int total = 0, supported = 0;
            for (int dx = -radius; dx <= radius; dx += 2) {
                int pixel = Math.round(rail + slope * dx) * width + anchor + dx;
                int contrast = Math.min(railContrast(normalized, width, pixel, flank),
                        railContrast(source, width, pixel, flank));
                if (contrast >= 25) {
                    total += Math.min(contrast, 110);
                    supported++;
                }
            }
            if (supported * 5 < samples * 3) return 0;
            weakest = Math.min(weakest, total);
        }
        return weakest;
    }

    private static int railContrast(byte[] ink, int width, int at, int flank) {
        int offset = flank * width;
        return Math.max(ink[at - offset] & 255, ink[at + offset] & 255) - (ink[at] & 255);
    }

    private static Witness endingPatch(byte[] labels, byte[] normalized, byte[] source,
            int width, int height, float end, int anchor, LocalFrame frame, float scale) {
        float gap = frame.gap();
        int left = Math.round(end - 8 * gap), top = Math.round(frame.bottom() - 8 * gap);
        int w = Math.round(13 * gap * scale), h = Math.round(12 * gap * scale);
        if (left < 0 || left + w / scale + 1 >= width || top < 0
                || top + h / scale + gap * 3 >= height) return null;
        byte[] localLabels = new byte[w * h], localNormalized = new byte[w * h], localSource = new byte[w * h];
        for (int x = 0; x < w; x++) {
            float xx = left + x / scale;
            float shift = frame.slope() * (xx - anchor);
            for (int y = 0; y < h; y++) {
                float yy = top + y / scale + shift;
                if (yy < 0 || yy + 1 >= height) return null;
                int at = y * w + x;
                localLabels[at] = labels[Math.round(yy) * width + Math.round(xx)];
                localNormalized[at] = interpolate(normalized, width, xx, yy);
                localSource[at] = interpolate(source, width, xx, yy);
            }
        }
        float localBottom = (frame.bottom() - top) * scale, localGap = gap * scale;
        int localTop = Math.round(localBottom - 4 * localGap);
        int edge = Math.round((end - left) * scale);
        int from = edge - Math.round(localGap * 3.5f), to = edge + Math.round(localGap * .55f);
        Witness accepted = null;
        // A window wider than a double rule can combine unrelated shafts.
        int stride = Math.max(2, Math.round(localGap * .35f));
        for (int x = from; x < to; x += stride) {
            var closing = closedDoubleRule(localNormalized, localSource, w, x, x + stride, localTop, localGap);
            if (closing == null) continue;
            int tail = closing.center() + Math.round(localGap * 3);
            var localRules = fitStaff(localNormalized, localSource, w, h,
                    closing.center() - Math.round(localGap * 2), localBottom, localGap);
            if (localRules == null || Math.abs(localRules[0] - localBottom) > localGap * .3f
                    || Math.abs(localRules[1] - localGap) > localGap * .12f) continue;
            var proof = prove(localLabels, localNormalized, localSource, w, tail,
                    Math.round(localRules[0] - 4 * localRules[1]), localRules, closing, true);
            // The estimated end may be the left shaft (or its leading edge).
            // Allow the width of the double bar only with a nearby proved right shaft.
            if (proof == null || Math.abs(proof.x() - edge) > localGap * 2
                    && (closing.center() <= edge || closing.center() > edge + localGap * 1.3f
                            || proof.x() > edge + localGap * 2.6f)) continue;
            if (accepted != null && (Math.abs(proof.x() - accepted.x()) > localGap * .4f
                    || Math.abs(proof.pitchY() - accepted.pitchY()) > localGap * .3f)) return null;
            accepted = proof;
        }
        if (accepted == null) return null;
        float x = left + accepted.x() / scale;
        float shift = frame.slope() * (x - anchor);
        return new Witness(Math.round(left + accepted.boundary() / scale), x,
                top + accepted.pitchY() / scale + shift,
                top + accepted.staffBottom() / scale + shift, accepted.gap() / scale);
    }

    static Witness atTracedEnding(byte[] labels, byte[] prepared, byte[] source, int width, int height,
            int fringe, float gap, StaffPitchTrack track) {
        if (gap < 10 || gap > 24 || fringe < gap * 10 || fringe + gap * 4 >= width) return null;
        final float scale=1.5f;
        int left=Math.round(fringe-10*gap), right=Math.round(fringe+4*gap);
        int w=Math.round((right-left)*scale), h=Math.round(11*gap*scale);
        float bottom=8*gap*scale, localGap=gap*scale;
        byte[] localLabels=new byte[w*h], localPrepared=new byte[w*h], localSource=new byte[w*h];
        for(int x=0;x<w;x++) {
            float column=left+x/scale;
            float[] rail=track.at(column);
            if(rail==null||rail[1]<gap*.8f||rail[1]>gap*1.2f) return null;
            for(int y=0;y<h;y++) {
                float row=rail[0]+(y-bottom)*rail[1]/localGap;
                if(row<0 || row+1>=height)return null;
                int at=y*w+x;
                localLabels[at]=labels[Math.round(row)*width+Math.round(column)];
                localPrepared[at]=interpolate(prepared,width,column,row);
                localSource[at]=interpolate(source,width,column,row);
            }
        }
        int from=Math.round((fringe-left)*scale-4.2f*localGap);
        int to=Math.round((fringe-left)*scale+.2f*localGap);
        int step=Math.max(2,Math.round(localGap*.35f));
        Witness accepted=null;
        for(int dy=-2;dy<=2;dy++) {
            int top=Math.round(bottom-4*localGap)+dy;
            float[] rails={bottom+dy,localGap};
            for(int x=from;x<to;x+=step) {
                var closing=closedDoubleRule(localPrepared,localSource,w,x,x+step,top,localGap);
                if(closing==null)continue;
                int end=closing.center()+Math.round(3*localGap);
                var proof=prove(localLabels,localPrepared,localSource,w,end,top,rails,closing,true);
                if(proof==null)continue;
                if(accepted!=null && Math.abs(proof.boundary()-accepted.boundary())>localGap*.28f)return null;
                accepted=proof;
            }
        }
        if(accepted==null)return null;
        float x=left+accepted.x()/scale;
        float[] phase=track.at(x);
        float pitchY=phase[0]+(accepted.pitchY()-bottom)*phase[1]/localGap;
        return new Witness(Math.round(left+accepted.boundary()/scale),x,pitchY,phase[0],phase[1]);
    }

    /**
     * Camera shear can move the vertical strokes several columns between the rails.
     * Test shape in the local patch, then report pitch from the independently traced rails.
     */
    static Witness atShearedTracedEnding(byte[] labels, byte[] prepared, byte[] source, int width, int height,
            int fringe, float gap, StaffPitchTrack track) {
        if (gap < 10 || gap > 24 || fringe < gap * 12 || fringe + gap * 6 >= width || track == null) return null;
        final float scale=1.5f;
        int left=Math.round(fringe-11*gap), right=Math.round(fringe+4*gap);
        int w=Math.round((right-left)*scale), h=Math.round(11*gap*scale);
        float bottom=8*gap*scale, localGap=gap*scale;
        Witness accepted=null;
        int from=Math.round((fringe-left)*scale-5.1f*localGap);
        int to=Math.round((fringe-left)*scale-.5f*localGap);
        int step=Math.max(2,Math.round(localGap*.35f));
        for(float shear:new float[]{-.20f,-.15f,-.10f,-.05f,.05f,.10f,.15f,.20f}) {
            byte[] localLabels=new byte[w*h], localPrepared=new byte[w*h], localSource=new byte[w*h];
            for(int y=0;y<h;y++) for(int x=0;x<w;x++) {
                float column=left+(x+(y-bottom)*shear)/scale;
                if (column < 0 || column + 1 >= width) return null;
                float[] rail=track.at(column);
                if(rail==null||rail[1]<gap*.8f||rail[1]>gap*1.2f) return null;
                float row=rail[0]+(y-bottom)*rail[1]/localGap;
                if(row<0 || row+1>=height)return null;
                int at=y*w+x;
                localLabels[at]=labels[Math.round(row)*width+Math.round(column)];
                localPrepared[at]=interpolate(prepared,width,column,row);
                localSource[at]=interpolate(source,width,column,row);
            }
            for(float visualGap:new float[]{localGap*.87f,localGap*.92f,localGap*.98f,localGap}) {
                for(int slide=-Math.round(localGap*1.2f);slide<=Math.round(localGap*1.2f);slide+=2) {
                    int top=Math.round(bottom-4*visualGap)+slide;
                    for(int x=from;x<to;x+=step) {
                        var closed=closedDoubleRule(localPrepared,localSource,w,x,x+step,top,visualGap);
                        if(closed==null)continue;
                        int end=closed.center()+Math.round(3*visualGap);
                        var shape=prove(localLabels,localPrepared,localSource,w,end,top,
                                new float[]{top+4*visualGap,visualGap},closed,true);
                        if(shape==null)continue;
                        float sourceX=left+(shape.x()+(shape.pitchY()-bottom)*shear)/scale;
                        float[] rail=track.at(sourceX);
                        float pitchY=rail[0]+(shape.pitchY()-bottom)*rail[1]/localGap;
                        if(Math.abs(sourceX-fringe)>gap*3 || Math.abs((rail[0]-pitchY)*2/rail[1]
                                - Math.round((rail[0]-pitchY)*2/rail[1]))>.43f) continue;
                        int boundary=Math.round(left+(closed.center()+(-2*localGap)*shear)/scale);
                        var known=new Witness(boundary,sourceX,pitchY,rail[0],rail[1]);
                        if(accepted!=null&&(Math.abs(accepted.x()-sourceX)>gap*.42f
                                || Math.abs(accepted.pitchY()-pitchY)>gap*.28f)) return null;
                        accepted=known;
                    }
                }
            }
        }
        return accepted;
    }

    private static byte interpolate(byte[] ink, int width, float x, float y) {
        int left = (int) x, top = (int) y, at = top * width + left;
        float dx = x - left, dy = y - top;
        float a = (ink[at] & 255) * (1 - dx) + (ink[at + 1] & 255) * dx;
        float b = (ink[at + width] & 255) * (1 - dx) + (ink[at + width + 1] & 255) * dx;
        return (byte) Math.round(a * (1 - dy) + b * dy);
    }

    private static Witness atEnding(byte[] labels, byte[] normalized, byte[] source, int width, int height,
            float boundary, float bottom, float gap, int tailEnd) {
        if (normalized == null || source == null || normalized == source || gap < 9 || gap > 25
                || boundary < gap * 4 || boundary + gap * 4 >= width) return null;
        int edge = Math.round(boundary);
        var frame = fitStaff(normalized, source, width, height, edge - Math.round(gap * 2), bottom, gap);
        if (frame == null) return null;
        gap = frame[1];
        int top = Math.round(frame[0] - 4 * gap);
        if (top < gap * 3 || frame[0] >= height - gap * 3) return null;
        var closing = closedDoubleRule(normalized, source, width,
                edge - Math.round(gap * .65f), edge + Math.round(gap * .65f), top, gap, tailEnd);
        if (closing == null || Math.abs(closing.center() - edge) > gap * .85f) return null;
        int end = tailEnd >= 0 ? tailEnd : Math.min(width - 2, closing.center() + Math.round(gap * 3));
        if (end >= width - 1 || end < closing.center() + gap * 1.65f) return null;
        return prove(labels, normalized, source, width, end, top, frame, closing);
    }

    private static Witness prove(byte[] labels, byte[] normalized, byte[] source, int width,
            int end, int top, float[] frame, ClosingRule closing) {
        return prove(labels, normalized, source, width, end, top, frame, closing, false);
    }

    private static Witness prove(byte[] labels, byte[] normalized, byte[] source, int width,
            int end, int top, float[] frame, ClosingRule closing, boolean refinedPitch) {
        float gap = frame[1];
        var sign = cancellation(normalized, source, width, closing.center(), end, top, gap, refinedPitch);
        if (sign == null) return null;
        // Ink belonging to the two ruled shafts or the literal cancellation is not timed ink.
        int key = 0;
        int attachedEdgePixels = 0;
        for (int y = top - Math.round(gap); y <= top + Math.round(gap * 5.25f); y++) {
            for (int x = closing.center() + 2; x <= end; x++) {
                byte label = labels[y * width + x];
                boolean glyphOwned = sign.contains(x, y);
                boolean ruleOwned = x <= closing.right() + Math.round(gap * .15f)
                        && y >= top && y <= frame[0] + 1;
                if (glyphOwned && label == CLEF_OR_KEY) key++;
                if (glyphOwned || ruleOwned) continue;
                if (label == NOTEHEAD) return null;
                if (label == STEM_OR_REST) {
                    if (refinedPitch && unsupportedVerticalLabel(normalized, source, width, x, y, gap)) continue;
                    // A label under the natural may belong to the lowest staff rule.
                    // Require a paper break on both sides of the rule in both exposures.
                    if (refinedPitch && x >= sign.left() && x <= sign.right()
                            && y > sign.bottom() && Math.abs(y - frame[0]) <= gap * .28f
                            && separatedRule(normalized, width, x, frame[0], gap)
                            && separatedRule(source, width, x, frame[0], gap)) continue;

                    int fringe = Math.max(1, Math.round(gap * .25f));
                    if (x <= sign.right() || x > sign.right() + fringe
                            || Math.abs(y - sign.pitchY()) > gap * .35f
                            || ++attachedEdgePixels > Math.max(1, Math.round(gap * gap * .015f))
                            || !(hasNaturalEdge(normalized, width, x, y, fringe, sign)
                                    && hasNaturalEdge(source, width, x, y, fringe, sign))) return null;
                }
            }
        }
        return key >= gap * .55f ? new Witness(closing.center(), (sign.left() + sign.right()) * .5f, sign.pitchY(), frame[0], gap) : null;
    }

    private static boolean separatedRule(byte[] ink, int width, int x, float bottom, float gap) {
        int at = Math.round(bottom) * width + x;
        int distance = Math.round(gap * .45f) * width;
        int paper = Math.min(ink[at - distance] & 255, ink[at + distance] & 255);
        return paper >= 170 && paper - (ink[at] & 255) >= 60;
    }

    private static boolean unsupportedVerticalLabel(byte[] normalized, byte[] source, int width,
            int x,int y,float gap) {
        int at=y*width+x;
        int across=Math.max(2,Math.round(gap*.3f));
        int along=Math.max(2,Math.round(gap*.3f));
        if ((normalized[at]&255)<160 || x<across || x+across>=width) return false;
        int contrast=0;
        for (int dy=-along;dy<=along;dy++) {
            int pixel=at+dy*width;
            int a=Math.min(source[pixel-across]&255,source[pixel+across]&255)-(source[pixel]&255);
            int b=Math.min(normalized[pixel-across]&255,normalized[pixel+across]&255)-(normalized[pixel]&255);
            if(a>=14 || b>=22) contrast++;
        }
        return contrast<=2;
    }

    private static boolean hasNaturalEdge(byte[] ink, int width, int x, int y,
            int fringe, Cancellation sign) {
        if (x + fringe >= width) return false;
        int row = y * width;
        int paper = ink[row + x + fringe] & 255;
        int outside = ink[row + x] & 255;
        if (paper - outside < 18) return false;
        for (int xx = sign.right() - fringe; xx < x; xx++) {
            if ((ink[row + xx] & 255) > outside + 12) return false;
        }
        return true;
    }
    private static float[] fitStaff(byte[] normalized, byte[] source,
            int width, int height, int anchor, float bottom, float gap) {
        for (float phase : new float[]{0, -.4f, .4f, -.7f, .7f}) {
            var raw = PrintedDirectionStaff.printedRules(source, width, height, anchor, bottom + gap * phase, gap);
            var fixed = PrintedDirectionStaff.printedRules(normalized, width, height, anchor, bottom + gap * phase, gap);
            if (raw != null && fixed != null && Math.abs(raw[0] - fixed[0]) <= gap * .2f
                    && Math.abs(raw[1] - fixed[1]) <= gap * .06f) return raw;
        }
        return null;
    }

    // A short courtesy natural can extend the terminal box past the
    // physical double bar. A sign over that bar still belongs to the close.
    static boolean atClosingSign(byte[] prepared, byte[] source, int width, int height,
            MeasureRegion previous, MeasureRegion bar, float x, float nominalGap) {
        float edge = bar.right() * width;
        if (!(x >= bar.left() * width && edge - x > 0 && edge - x <= 3.7f * nominalGap)) return false;
        var rails = LocalDirectionRails.at(prepared, source, width, height, previous, bar, x - nominalGap, nominalGap);
        if (rails == null) return false;
        float gap = rails.gap();
        int top = Math.round(rails.bottom() - 4 * gap);
        if (!(gap >= 8 && gap <= 30 && top >= 2 * gap && top + 6 * gap < height
                && x >= 3 * gap && edge + 2 * gap < width)) return false;
        int end = Math.round(edge + gap);
        var rule = closedDoubleRule(prepared, source, width, Math.round(x - .6f * gap),
                Math.round(x + .4f * gap), top, gap, end);
        if (rule == null || Math.abs(rule.center() - x) > gap || rule.right() >= edge) return false;
        var natural = cancellation(prepared, source, width, rule.center(), end, top, gap, false);
        return natural != null && natural.left() > rule.right() && Math.abs(natural.right() - edge) <= gap;
    }

    private record ClosingRule(int center, int right) {}

    private static ClosingRule closedDoubleRule(byte[] normalized, byte[] source, int width,
            int from, int to, int top, float gap) {
        return closedDoubleRule(normalized, source, width, from, to, top, gap, -1);
    }

    private static ClosingRule closedDoubleRule(byte[] normalized, byte[] source, int width,
            int from, int to, int top, float gap, int tailEnd) {
        var borders = new ArrayList<Integer>();
        int limit = Math.round(gap * .4f);
        int[] viable = new int[2 * limit + 1];
        int minSpan = Math.round(gap * .42f), maxSpan = Math.round(gap * .95f);
        for (int left = from; left <= to; left++) {
            int last = Math.min(left + maxSpan, width - limit - 8);
            if (last < left + minSpan) break;
            // Every paired row needs contrast on its left stroke. Test this
            // necessary condition once per drift, independent of separation.
            // Keep the original drift order and the first vote for each pair.
            int count = 0;
            for (int drift = -limit; drift <= limit; drift++) {
                if (ruleSupport(normalized, width, left, left, drift, top, gap, true))
                    viable[count++] = drift;
            }
            if (count == 0) continue;
            for (int right = left + minSpan; right <= last; right++) {
                for (int i = 0; i < count; i++) {
                    int drift = viable[i];
                    if (ruleSupport(normalized, width, left, right, drift, top, gap, false)
                            && ruleSupport(source, width, left, right, drift, top, gap, false)) {
                        borders.add(right + Math.round(drift * .5f));
                        break;
                    }
                }
            }
        }
        if (borders.isEmpty()) return null;
        borders.sort(Integer::compareTo);
        int first = borders.get(0), last = borders.get(borders.size() - 1);
        if (last - first <= gap * .65f) return new ClosingRule(borders.get(borders.size() / 2), last);
        // A natural shaft can pair with the final barline. Accept a split vote
        // only when every competing edge belongs to the same two-plane sign.
        if (tailEnd <= last || tailEnd >= width - 1) return null;
        int split = 1;
        while (split < borders.size() && borders.get(split) - first <= gap * .65f) split++;
        if (split < 3 || split * 2 <= borders.size()
                || borders.get(split) - borders.get(split - 1) < gap * .55f) return null;
        int center = borders.get(split / 2);
        var sign = cancellation(normalized, source, width, center, tailEnd, top, gap, false);
        if (sign == null || sign.left() <= borders.get(split - 1)
                || borders.get(split) < sign.left() || last > sign.right()) return null;
        return new ClosingRule(center, borders.get(split - 1));
    }

    private record Cancellation(int left, int right, int top, int bottom, float pitchY) {
        boolean contains(int x, int y) {
            return x >= left && x <= right && y >= top && y <= bottom;
        }
    }

    private static Cancellation cancellation(byte[] normalized, byte[] source, int width,
            int edge, int end, int top, float gap, boolean refinedPitch) {
        double pitchSum = 0, weightSum = 0;
        int glyphLeft = Integer.MAX_VALUE, glyphRight = -1;
        int glyphTop = Integer.MAX_VALUE, glyphBottom = -1;
        for (int a = edge + Math.round(gap * .73f); a < end - Math.round(gap * 1.2f); a++) {
            int last = Math.min(width - 6, Math.min(end - 2, a + Math.round(gap * .87f)));
            for (int b = a + Math.round(gap * .46f); b <= last; b++) {
                for (int y = Math.round(top + gap * .7f); y <= Math.round(top + gap * 3.2f); y++) {
                    if (!staggered(normalized, width, a, b, y, gap) || !staggered(source, width, a, b, y, gap))
                        continue;
                    glyphLeft = Math.min(glyphLeft, a - 4);
                    glyphRight = Math.max(glyphRight, b + 4);
                    glyphTop = Math.min(glyphTop, y - Math.round(gap * 1.55f));
                    glyphBottom = Math.max(glyphBottom, y + Math.round(gap * 1.55f));
                    if (refinedPitch) {
                        float[] before = crossbar(normalized, source, width, a, b, y, -1, gap);
                        float[] after = crossbar(normalized, source, width, a, b, y, 1, gap);
                        double weight = Math.min(before[1], after[1]);
                        pitchSum += (before[0] + after[0]) * .5 * weight;
                        weightSum += weight;
                    }
                }
            }
        }
        return glyphRight >= 0 && glyphRight - glyphLeft <= gap * 1.8f && glyphBottom - glyphTop <= gap * 3.65f
                ? new Cancellation(glyphLeft, glyphRight, glyphTop, glyphBottom,
                        weightSum > 0 ? (float) (pitchSum / weightSum) : (glyphTop + glyphBottom) * .5f) : null;
    }

    private static float[] crossbar(byte[] normalized, byte[] source, int width,
            int left, int right, int center, int side, float gap) {
        float offset = 0, weight = 0;
        int middle = (left + right) / 2;
        for (int i = Math.round(gap * .46f); i <= Math.round(gap * .85f); i++) {
            int row = (center + side * i) * width;
            int support = Math.min(bridgeContrast(normalized, row, left, middle, right),
                    bridgeContrast(source, row, left, middle, right));
            if (support < 25) continue;
            weight += support;
            offset += support * side * i;
        }
        return new float[] {center + (weight > 0 ? offset / weight : 0), weight};
    }

    private static int bridgeContrast(byte[] ink, int row, int left, int middle, int right) {
        int paper = Math.min(ink[row + left - 5] & 255, ink[row + right + 5] & 255);
        return paper - (ink[row + middle] & 255);
    }

    private static boolean ruleSupport(byte[] ink, int width, int first, int last,
            int drift, int top, float gap, boolean leftOnly) {
        int distinct = 0, rows = 0, spaces = 0;
        for (int space = 0; space < 4; space++) {
            int matches = 0, tested = 0;
            int from = Math.round(top + (space + .26f) * gap);
            int to = Math.round(top + (space + .74f) * gap);
            for (int y = from; y <= to; y++) {
                int shift = Math.round((y - top) * drift / (4 * gap));
                int left = first + shift, right = last + shift, row = y * width;
                tested++;
                int leftInk = lowest(ink, row, left);
                if ((ink[row + left - 6] & 255) < leftInk + 30) continue;
                if (leftOnly) {
                    matches++;
                    continue;
                }
                int rightInk = lowest(ink, row, right);
                if ((ink[row + right + 7] & 255) < rightInk + 30) continue;
                int middle = ((ink[row + (left + right) / 2] & 255)
                        + (ink[row + (left + right + 1) / 2] & 255)) / 2;
                if (middle >= Math.max(leftInk, rightInk) + 19) matches++;
            }
            if (matches >= tested * .60f) spaces++;
            else if (space > spaces) return false;
            distinct += matches;
            rows += tested;
        }
        return spaces >= 3 && distinct >= rows * .62f;
    }

    private static int lowest(byte[] ink, int row, int x) {
        return Math.min(ink[row + x] & 255, Math.min(ink[row + x - 1] & 255, ink[row + x + 1] & 255));
    }

    private static boolean staggered(byte[] ink, int width, int left, int right, int y, float gap) {
        // A cancellation has exposed tails on opposite sides of its two crossbars.
        int at = y * width, above = 0, below = 0, clear = 0;
        for (int i = Math.round(gap * 1.18f); i <= Math.round(gap * 1.5f); i++) {
            int up = (y - i) * width, down = (y + i) * width;
            int leftInk = lowest(ink, up, left), rightInk = lowest(ink, down, right);
            int leftPaper = ink[down + left - 3] & 255;
            int rightPaper = ink[up + right + 3] & 255;
            if ((ink[up + right] & 255) >= leftInk + 35 && rightPaper >= leftInk + 35) above++;
            if ((ink[down + left] & 255) >= rightInk + 35 && leftPaper >= rightInk + 35) below++;
        }
        if (above < 3 || below < 3) return false;
        int middle = (left + right) / 2;
        for (int i = -Math.round(gap * .34f); i <= Math.round(gap * .34f); i++) {
            int row = at + i * width;
            int core = ink[row + middle] & 255;
            if (core >= Math.max(lowest(ink, row, left), lowest(ink, row, right)) + 35) clear++;
        }
        if (clear < 2) return false;
        for (int sign : new int[]{-1, 1}) {
            int bars = 0;
            for (int i = Math.round(.46f * gap); i <= Math.round(.85f * gap); i++) {
                int row = at + sign * i * width, body = ink[row + middle] & 255;
                int leftPaper = ink[row + left - 5] & 255, rightPaper = ink[row + right + 5] & 255;
                if (leftPaper >= body + 25 && rightPaper >= body + 25
                        && body <= Math.max(lowest(ink, row, left), lowest(ink, row, right)) + 18) bars++;
            }
            if (bars < 3) return false;
        }
        return true;
    }
}
