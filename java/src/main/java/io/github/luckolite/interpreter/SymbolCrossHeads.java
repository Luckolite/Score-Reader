// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.*;

/** Recovers printed percussion crosses without a semantic notehead seed. */
final class SymbolCrossHeads {
    private SymbolCrossHeads() {}

    record Cross(int x, int y, int radius, int score) {}

    static List<Cross> find(byte[] labels, byte[] ink, int w, int h, float top, float gap) {
        if (ink == null || labels == null || gap < 9 || gap > w / 8f
                || ink.length != (long) w * h || labels.length != ink.length) return List.of();
        int r = Math.round(.5f * gap);
        int margin = Math.round(1.4f * gap);
        int last = Math.min(h - margin - 1, Math.round(top + 5.26f * gap));
        var candidates = new ArrayList<Cross>();
        for (int y = Math.max(margin, Math.round(top - 1.26f * gap)); y <= last; y++) {
            for (int x = margin; x < w - margin; x++) {
                int p = y * w + x;
                if ((ink[p] & 255) > 155 || labels[p] == NOTEHEAD) continue;
                int score = score(labels, ink, w, p, gap);
                if (score < 0) continue;
                var candidate = new Cross(x, y, r, score);
                int i = candidates.size() - 1;
                while (i >= 0 && (Math.abs(candidates.get(i).x - x) >= r
                        || y - candidates.get(i).y >= r)) i--;
                if (i < 0) candidates.add(candidate);
                else if (score > candidates.get(i).score) candidates.set(i, candidate);
            }
        }
        // A solitary accidental or letter can have diagonal edges too. Require
        // a finite ledger outside the staff or repeated attacks on one lane.
        if (candidates.isEmpty()) return List.of();
        var retained = new ArrayList<Cross>();
        for (var cross : candidates) {
            if ((cross.y < top - .75f * gap || cross.y > top + 4.75f * gap)
                    && ledger(ink, w, cross.y * w + cross.x, gap)) {
                retained.add(cross);
                continue;
            }
            int peers = 0;
            for (var other : candidates) {
                int dx = Math.abs(other.x - cross.x);
                if (dx <= gap || dx >= 36 * gap || Math.abs(other.y - cross.y) > gap * .27f) continue;
                if (++peers == 2) {
                    retained.add(cross);
                    break;
                }
            }
        }
        return retained;
    }

    private static boolean ledger(byte[] ink, int w, int p, float gap) {
        int r = Math.round(.85f * gap), end = Math.round(1.25f * gap);
        int inset = r * 2 / 3, offset = Math.round(gap * .22f) * w;
        for (int dy = -1; dy <= 1; dy++) {
            int q = p + dy * w;
            if ((ink[q] & 255) >= 90 || (ink[q - 1] & 255) >= 90 || (ink[q + 1] & 255) >= 90
                    || (ink[q - end] & 255) <= 165 || (ink[q + end] & 255) <= 165) continue;
            int k = -r;
            while (k <= r && (ink[q + k] & 255) < 165) k++;
            if (k <= r) continue;
            int white = 0;
            for (int side = -1; side <= 1; side += 2)
                for (int dir = -1; dir <= 1; dir += 2)
                    if ((ink[q + side * inset + dir * offset] & 255) > 175) white++;
            if (white >= 2) return true;
        }
        return false;
    }

    // A cross meets its shaft at a corner. Check for corroborating stem
    // labels before the interpreter establishes its full length and direction.
    private static boolean shaft(byte[] labels, byte[] ink, int w, int p, float gap) {
        int first = Math.round(.39f * gap), last = Math.round(.7f * gap);
        int length = Math.round(2.4f * gap);
        for (int dir = -1; dir <= 1; dir += 2) {
            for (int d = first; d <= last; d++) {
                int dark = 0, tagged = 0;
                for (int k = 0; k <= length; k++) {
                    int q = p - dir * d + dir * k * w;
                    if (q < 0 || q >= ink.length) break;
                    if ((ink[q] & 255) < 180) dark++;
                    if (labels[q] == STEM_OR_REST) tagged++;
                }
                if (dark >= 1.77f * gap && tagged >= gap * .65f) return true;
            }
        }
        return false;
    }

    // Thin strokes can be only one pixel wide. Trace all four diagonals
    // independently, allowing a one-pixel displacement at each sample.
    private static int score(byte[] labels, byte[] ink, int w, int p, float gap) {
        int outer = Math.round(.38f * gap), start = Math.round(.26f * gap);
        if (start >= outer) return -1;
        int score = 0, symbols = 0, clefs = 0;
        for (int dir = -1; dir <= 1; dir += 2) {
            for (int dy = start; dy <= outer; dy++) {
                int q = p + dy * dir * w;
                if (dy == start && (ink[q] & 255) < 134
                        || dy == outer && (ink[q] & 255) < 90 && (ink[p + dir * 2 * w] & 255) < 160)
                    return -1;
                for (int side = -1; side <= 1; side += 2) {
                    int target = q + side * dy;
                    int best = 0;
                    for (int dx = -1; dx <= 1; dx++) {
                        int at = target + dx;
                        if (labels[at] == NOTEHEAD) return -1;
                        if (labels[at] == CLEF_OR_KEY) clefs++;
                        if (labels[at] == SYMBOL) symbols++;
                        best = Math.max(best, 255 - (ink[at] & 255) - 18 * Math.abs(dx));
                    }
                    if (best < 50) return -1;
                    if (dy == start) {
                        int run = 0;
                        for (int dx = 1; dx <= Math.round(.7f * gap); dx++) {
                            run = (ink[q + side * dx] & 255) < 145 ? run + 1 : 0;
                            if (run > .4f * gap) return -1;
                        }
                    }
                    score += best;
                }
            }
        }
        int white = 0;
        for (int side = -1; side <= 1; side += 2) {
            for (int dy = -2; dy <= 2; dy++) {
                int q = p + side * outer + dy * w;
                if (labels[q] == CLEF_OR_KEY) clefs++;
                if ((ink[q] & 255) >= 165) white++;
            }
            // Each arm also needs ink near the common junction.
            int q = p + side * 2 * w;
            for (int dir = -1; dir <= 1; dir += 2) {
                int v = q + dir * 2;
                if ((ink[v] & 255) > 205 && (ink[v - 1] & 255) > 205 && (ink[v + 1] & 255) > 205)
                    return -1;
            }
        }
        if (score < 4 * (outer - start + 1) * 156 || clefs > 15 || white == 0 || symbols < 3) return -1;
        return shaft(labels, ink, w, p, gap) ? score : -1;
    }
}
