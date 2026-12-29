// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Set;
import java.util.ArrayList;
/** Two independently attached downstems and a complete pair of rails through staff-rule ink. */
final class PickupPairedGroupProof {
    private static final int MAX_FRAGMENT_MEMBERS = 2048;

    private PickupPairedGroupProof() {}

    private record BeamInkBand(int top,int bottom) {}
    record Proof(int left, int right, int axisY, float slope, int upperTop, int upperBottom,
            int lowerTop, int lowerBottom, int margin) {
        boolean ownsComponent(byte[] labels, byte[] prepared, byte[] original, int width, int height,
                int x, int y, Set<Integer> visited) {
            int seed = y * width + x;
            if (!visited.add(seed)) return true;
            var pending = new ArrayDeque<Integer>();
            pending.add(seed);
            while (!pending.isEmpty()) {
                int at = pending.removeFirst();
                int px = at % width, py = at / width;
                if (!ownsInk(prepared, original, width, px, py)) return false;
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                    int nx = px + dx, ny = py + dy;
                    if (nx < 0 || nx >= width || ny < 0 || ny >= height) continue;
                    int next = ny * width + nx;
                    if (labels[next] != OmrMeasurePostProcessor.NOTEHEAD || !visited.add(next)) continue;
                    if (visited.size() > MAX_FRAGMENT_MEMBERS) return false;
                    pending.addLast(next);
                }
            }
            return true;
        }

        private boolean ownsInk(byte[] prepared, byte[] original, int width, int x, int y) {
            if (x < left-margin || x > right+margin) return false;
            int offset=y-Math.round(axisY+slope*(x-left));
            boolean band=offset>=upperTop-margin && offset<=upperBottom+margin
                    || offset>=lowerTop-margin && offset<=lowerBottom+margin;
            boolean shaft=(Math.abs(x-left)<=margin || Math.abs(x-right)<=margin)
                    && offset>=upperTop && offset<=lowerBottom+margin;
            int pixel=y*width+x;
            return (band || shaft) && (prepared[pixel]&255)<175 && (original[pixel]&255)<175;
        }
    }

    static Proof find(byte[] gray, byte[] original, int width, int height,
            float[] xs, float[] ys, float floor, float gap, int direction) {
        if (gray == original || xs.length != 2 || ys.length != 2 || direction != -1 || gap < 9 || gap > 29)
            return null;
        var rawLeft = PairedTremoloInk.stem(original, width, height, xs[0], ys[0], gap, direction, 165);
        var rawRight = PairedTremoloInk.stem(original, width, height, xs[1], ys[1], gap, direction, 165);
        var preparedLeft = PairedTremoloInk.stem(gray, width, height, xs[0], ys[0], gap, direction, 165);
        var preparedRight = PairedTremoloInk.stem(gray, width, height, xs[1], ys[1], gap, direction, 165);
        if (!sameShaft(rawLeft, preparedLeft, gap) || !sameShaft(rawRight, preparedRight, gap)
                || Math.abs(rawLeft.endY() - floor) > gap*.70f
                || Math.abs(rawRight.endY() - floor) > gap*.70f) return null;
        int[] a={rawLeft.x(),rawLeft.endY(),1}, b={rawRight.x(),rawRight.endY(),1};
        int span = b[0] - a[0];
        if (span < gap * 1.2f || span > gap * 3.4f
                || Math.abs(a[1] - b[1]) > gap * .63f) return null;
        int inside = Math.round(gap * .22f), outside = Math.round(gap * .95f);
        if (a[0] - outside < 0 || b[0] + outside >= width) return null;
        float rise = (b[1] - a[1]) / (float) span;
        for (float shift : new float[] {0, -.10f, .10f, -.18f, .18f}) {
            float slope = rise + shift;
            for (float inset : new float[] {1.55f, 1.35f, 1.15f}) {
                int[] ray = {a[0], a[1] - Math.round(gap * inset), a[2]};
                var rails = thickPairedRailBands(gray, original, width, height, ray, b, slope, gap, true);
                if (rails.size() != 2) continue;
                int terminal = rails.get(1).bottom;
                if (Math.abs(railAxis(ray,slope,a[0]) + terminal - a[1]) > gap * .40f
                        || Math.abs(railAxis(ray,slope,b[0]) + terminal - b[1]) > gap * .40f) continue;
                boolean proved = true;
                for (BeamInkBand band : rails) {
                    if (band.bottom - band.top + 1 < gap * .36f
                            || !thinContinuedRule(gray, original, width, height, ray, slope,
                                    a[0] - outside, a[0] - inside, band)
                            || !thinContinuedRule(gray, original, width, height, ray, slope,
                                    b[0] + inside, b[0] + outside, band)) {
                        proved = false;
                        break;
                    }
                }
                if (proved && noExtraShaft(gray, original, width, height, ray, slope,
                        a[0]+inside, b[0]-inside, rails.get(0).top, gap)) {
                    return new Proof(a[0], b[0], ray[1], slope,
                            rails.get(0).top, rails.get(0).bottom, rails.get(1).top, rails.get(1).bottom,
                            Math.max(1, Math.round(gap*.19f)));
                }
            }
        }
        return null;
    }

    private static boolean sameShaft(PairedTremoloInk.Stem source, PairedTremoloInk.Stem prepared, float gap) {
        return source != null && prepared != null && Math.abs(source.x()-prepared.x()) <= gap*.18f
                && Math.abs(source.endY()-prepared.endY()) <= gap*1.1f;
    }

    private static boolean noExtraShaft(byte[] ready, byte[] source, int width, int height,
            int[] ray, float slope, int from, int to, int railNearHead, float gap) {
        for (int x=from; x<=to; x++) {
            int start=railAxis(ray,slope,x)+railNearHead;
            int blank=0;
            for (int depth=0; depth<=Math.round(gap*2); depth++) {
                int y=start-depth;
                if (y<0 || y>=height) return false;
                int p=y*width+x;
                if ((ready[p]&255)<165 && (source[p]&255)<165) {
                    if (depth>=Math.round(gap*2)) return false;
                    blank=0;
                } else if (++blank>1) break;
            }
        }
        return true;
    }

    private static List<BeamInkBand> thickPairedRailBands(byte[] gray, byte[] raw, int width, int height,
            int[] left, int[] right, float slope, float gap, boolean localSeamContrast) {
        int inset = Math.round(gap * .24f);
        int from = left[0] + inset, to = right[0] - inset;
        int limit = Math.round(gap * 2.45f), start = -3;
        var bands = new ArrayList<BeamInkBand>();
        for (int depth = -2; depth <= limit + 1; depth++) {
            int ink = 0;
            if (depth <= limit) for (int x = from; x <= to; x++) {
                int y = railAxis(left, slope, x) + depth;
                if (y < 0 || y >= height) return List.of();
                int pixel = y * width + x;
                if ((gray[pixel] & 255) < 165 && (raw[pixel] & 255) < 165) ink++;
            }
            if (ink >= (to - from + 1) * .90f) {
                if (start == -3) start = depth;
            } else if (start != -3) {
                if (depth - start >= gap * .32f) bands.add(new BeamInkBand(start, depth - 1));
                start = -3;
            }
        }
        if (bands.size() != 2 || bands.get(0).top > gap * .42f) return List.of();
        int seam = (bands.get(0).bottom + bands.get(1).top) / 2;
        int paper = 0;
        int firstCore = (bands.get(0).top + bands.get(0).bottom) / 2;
        int lastCore = (bands.get(1).top + bands.get(1).bottom) / 2;
        for (int x = from; x <= to; x++) {
            int axis = railAxis(left, slope, x) * width + x;
            int pixel = axis + seam * width;
            if ((gray[pixel] & 255) >= 190 && (raw[pixel] & 255) >= 190
                    || localSeamContrast && brighterInterrailPaper(gray, pixel,
                            axis + firstCore * width, axis + lastCore * width)
                        && brighterInterrailPaper(raw, pixel,
                            axis + firstCore * width, axis + lastCore * width)) paper++;
        }
        return paper >= (to - from + 1) * .55f ? bands : List.of();
    }

    private static int railAxis(int[] shaft, float slope, int x) {
        return Math.round(shaft[1] + slope * (x - shaft[0]));
    }

    private static boolean brighterInterrailPaper(byte[] gray, int seam, int first, int last) {
        return (gray[seam] & 255) >= Math.max(gray[first] & 255, gray[last] & 255) + 55;
    }

    private static boolean thinContinuedRule(byte[] gray, byte[] original, int width, int height,
            int[] ray, float slope, int from, int to, BeamInkBand band) {
        int thin = 0;
        int thick = band.bottom - band.top + 1;
        for (int x = from; x <= to; x++) {
            int y0 = railAxis(ray, slope, x) + band.top - 2;
            int y1 = y0 + thick + 3;
            if (y0 < 0 || y1 >= height) return false;
            int count = 0;
            for (int y = y0; y <= y1; y++) {
                int pixel = y * width + x;
                if ((gray[pixel] & 255) < 165 && (original[pixel] & 255) < 165) count++;
            }
            if (count >= 2 && count <= thick * .53f) thin++;
        }
        return thin >= (to - from + 1) * .68f;
    }
}
