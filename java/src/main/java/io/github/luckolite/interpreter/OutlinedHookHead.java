// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** A small inner outlined hook lies opposite its actual note across one common stem. */
final class OutlinedHookHead {
    private OutlinedHookHead() {}

    // Follow a primary to its neighbour. A secondary belongs only to
    // that neighbour when a paper break separates it from this shaft
    // and the shaft has no continuing beam on its other side.
    static boolean detached(byte[] labels, byte[] gray, int w, int h, int[] stem, int[] peer, float gap) {
        int span = Math.abs(peer[0] - stem[0]), side = Integer.signum(peer[0] - stem[0]), sign = stem[2];
        if (span < 1.45f * gap || span > 2.5f * gap || Math.abs(peer[1] - stem[1]) > span * .32f
                || stem[0] < gap || stem[0] >= w - gap || peer[0] < 0 || peer[0] >= w
                || stem[1] < gap * 2.5f || stem[1] >= h - gap * 2.5f) return false;
        int near = Math.round(gap * .20f), support = 0;
        for (int d = near; d <= span - near; d++) {
            int x = stem[0] + side * d;
            float edge = stem[1] + (peer[1] - stem[1]) * (d / (float) span);
            int primary = Math.round(edge - sign * gap * .24f);
            if ((gray[primary * w + x] & 255) > 125) return false;
            if (labels[primary * w + x] == OmrMeasurePostProcessor.SYMBOL) support++;
            if (d <= Math.round(gap * .36f)) {
                int opposite = stem[0] - side * d;
                for (int depth = 0; depth <= Math.round(gap * 1.1f); depth++)
                    if ((gray[(stem[1] - sign * depth) * w + opposite] & 255) < 145) return false;
                for (int depth = Math.round(gap * .74f); depth <= Math.round(gap * 1.08f); depth++)
                    if ((gray[Math.round(edge - sign * depth) * w + x] & 255) < 155) return false;
            } else if (span - d <= Math.round(gap * .78f)) {
                int hook = Math.round(edge - sign * gap * .96f);
                if ((gray[hook * w + x] & 255) > 125
                        || labels[hook * w + x] != OmrMeasurePostProcessor.SYMBOL
                        || (gray[Math.round(edge - sign * gap * .60f) * w + x] & 255) < 145)
                    return false;
            }
        }
        return support >= span * .55f;
    }

    static boolean matches(
            byte[] gray,
            int width,
            int height,
            float x,
            float y,
            int boxWidth,
            int boxHeight,
            int area,
            float mainX,
            float mainY,
            int mainArea,
            int[] stem,
            float gap) {
        if (gray == null
                || width < 1
                || height < 1
                || gray.length != (long) width * height
                || stem == null
                || stem.length < 3
                || gap < 8
                || !Float.isFinite(gap)
                || !Float.isFinite(x)
                || !Float.isFinite(y)
                || !Float.isFinite(mainX)
                || !Float.isFinite(mainY)
                || boxWidth < 1
                || boxHeight < 1
                || area < 1
                || mainArea < 1
                || x < 0
                || x >= width
                || y < 0
                || y >= height
                || mainX < 0
                || mainX >= width
                || mainY < 0
                || mainY >= height
                || stem[0] < 0
                || stem[0] >= width
                || stem[1] < 0
                || stem[1] >= height
                || Math.abs(stem[2]) != 1
                || boxWidth > gap * .65f
                || boxHeight > gap * .6f
                || area > gap * gap * .25f
                || mainArea < area * 3
                || mainArea < gap * gap * .55f) return false;
        float separation = (y - mainY) * stem[2], fromTip = (stem[1] - y) * stem[2];
        if (separation < gap * 1.65f
                || separation > gap * 4.5f
                || fromTip < gap * .6f
                || fromTip > gap * 1.65f
                || Math.abs(x - stem[0]) > gap * .85f
                || Math.abs(x - mainX) > gap * 1.5f
                || (x - stem[0]) * (mainX - stem[0]) >= 0) return false;
        return OutlinedBeamInk.count(gray, width, height, stem, mainY, gap) >= 2;
    }

    // Follow the outer rail away from the owner. The inner rail must
    // terminate on paper, with a clear slit between both strokes.
    static boolean shortRail(byte[] labels, byte[] gray, int w, int h, int[] stem, float x, float y, float gap) {
        int sign = stem[2], side = x < stem[0] ? -1 : 1;
        float offset = Math.abs(x - stem[0]), inset = sign * (stem[1] - y);
        if (offset < gap * .24f || offset > gap * .85f || inset < gap * .45f || inset > gap * 1.3f
                || stem[0] < 2 * gap || stem[0] >= w - 2 * gap
                || stem[1] < 3 * gap || stem[1] >= h - 3 * gap) return false;
        int tip = stem[1], support = 0, shortEnd = Math.round(gap * .9f);
        for (int d = Math.round(gap * .24f); d <= Math.round(gap * 1.9f); d++) {
            int col = stem[0] + side * d;
            int outer = tip + 2 * sign;
            while ((outer - tip) * sign >= -2 && (gray[outer * w + col] & 255) > 140) outer -= sign;
            if (Math.abs(outer - tip) > 2 || Math.abs(outer - stem[1]) > gap * .85f) return false;
            int inner = outer;
            while ((outer - inner) * sign <= gap * .72f && (gray[inner * w + col] & 255) <= 140)
                inner -= sign;
            int thickness = (outer - inner) * sign;
            if (thickness < gap * .32f || thickness > gap * .72f) return false;
            if (labels[(outer - sign * (thickness / 2)) * w + col] == OmrMeasurePostProcessor.SYMBOL)
                support++;
            tip = outer;
            if (d >= gap * 1.45f) {
                if ((gray[(outer - sign * Math.round(gap * .92f)) * w + col] & 255) <= 140) return false;
            } else if (d <= shortEnd) {
                int hook = inner;
                while ((inner - hook) * sign <= gap * .42f && (gray[hook * w + col] & 255) > 140)
                    hook -= sign;
                if ((inner - hook) * sign > gap * .42f) return false;
                int edge = hook;
                while ((hook - edge) * sign <= gap * .75f && (gray[edge * w + col] & 255) <= 140)
                    edge -= sign;
                int depth = (hook - edge) * sign;
                if (depth < gap * .32f || depth > gap * .75f
                        || Math.abs(d - offset) < 1 && Math.abs(y - (hook + edge) * .5f) > gap * .33f)
                    return false;
            }
        }
        return support >= gap * 1.1f;
    }
}
