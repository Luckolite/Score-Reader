// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Distinguish cursive lyric glyphs and punctuation from isolated noteheads. */
final class LyricOpenBodies {
    private LyricOpenBodies() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, byte[] raw,
            int width, int height, List<PlayingTechniqueDetector.Staff> rows) {
        if (gray == null || raw == null || gray == raw || gray.length != (long) width * height
                || raw.length != gray.length || rows.size() < 3 || score.measures().isEmpty()
                || score.notes().size() > 2048) return score;
        var context = score.clockContextSource();
        if (context.noteCount() != score.notes().size() || context.partWords().isEmpty()) return score;
        var opaque = new BitSet();
        for (var value : context.printedValues())
            if ("OPAQUE_DEFAULT_QUARTER".equals(value.originalExit())) opaque.set(value.noteIndex());
        var bound = new BitSet();
        for (var group : score.beamSource().resolve().groups())
            for (var column : group.columns()) column.owners().forEach(bound::set);
        for (var column : score.beamSource().resolve().detachedColumns()) column.owners().forEach(bound::set);
        var kept = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            boolean punctuation = n.unbeamedDurationBeats() == 1 && opaque.get(i);
            if (!bound.get(i) && !context.ownsNote(i)
                    && n.staffCount() >= 3 && n.staffStep() < 0 && n.staffStep() >= -2
                    && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.stemDirection() == 0
                    && n.beamCount() == 0 && (n.unbeamedDurationBeats() == 4 || punctuation)
                    && n.tupletDivisor() == 1 && n.augmentationDots() == 0
                    && !n.tiedFromPrevious() && n.boundaryTies() == 0 && !n.crossStaffBeam()
                    && n.articulations() == 0 && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                var bar = score.measures().get(n.measureIndex());
                float x = bar.left() + n.positionInMeasure() * (bar.right() - bar.left());
                float y = n.pageY();
                boolean word = context.partWords().stream().anyMatch(t -> {
                    var b = t.bounds();
                    return t.role() == ScoreClockContextSource.WordRole.OUTSIDE_PART_SLOT
                            && t.text().chars().filter(Character::isLetter).count() >= (punctuation ? 2 : 5)
                            && b.left() <= x && x <= b.right() && b.top() <= y && y <= b.bottom();
                });
                if (word) {
                    PlayingTechniqueDetector.Staff row = null;
                    float distance = Float.POSITIVE_INFINITY;
                    for (var candidate : rows) {
                        if (candidate.index() != n.staffIndex() || candidate.count() != n.staffCount()
                                || candidate.bottom() / height < bar.top()
                                || candidate.top() / height > bar.bottom()) continue;
                        float delta = Math.abs(y * height - candidate.bottom());
                        if (delta < distance) { row = candidate; distance = delta; }
                    }
                    if (row != null && distance > .3f * row.gap() && distance < 2.4f * row.gap()) {
                        int u = Math.round(x * width), v = Math.round(y * height);
                        float gap = row.gap();
                        if (punctuation ? dot(gray, width, height, u, v, gap) && dot(raw, width, height, u, v, gap)
                                : letter(gray, width, height, u, v, gap) && letter(raw, width, height, u, v, gap))
                            continue;
                    }
                }
            }
            kept.add(n);
            owners.add(i);
        }
        if (kept.size() == score.notes().size()) return score;
        return score.withNotes(kept, owners).withClockContextSource(context.afterNoteInsertions(owners));
    }

    static boolean dot(byte[] raster, int width, int height, int x, int y, float gap) {
        if (gap < 7 || gap > 32 || raster.length != (long) width * height) return false;
        int radius = Math.round(.84f * gap);
        int left = x - radius, top = y - radius, right = x + radius + 1, bottom = y + radius + 1;
        if (left < 0 || top < 0 || right > width || bottom > height) return false;
        int[] central = {0};
        boolean clean = new PrintedInkComponents().scan(raster, width, left, top, right, bottom, 159,
                (l, t, r, b, mass) -> {
                    if (r < x - .28f * gap || l > x + .28f * gap
                            || b < y - .28f * gap || t > y + .28f * gap) return true;
                    if (l == left || t == top || r == right || b == bottom
                            || r - l > .67f * gap || b - t > .59f * gap
                            || mass > .24f * gap * gap) return false;
                    if (mass >= .06f * gap * gap && Math.abs((l+r)/2f - x) < .3f * gap
                            && Math.abs((t+b)/2f - y) < .3f * gap) central[0]++;
                    return central[0] <= 1;
                });
        return clean && central[0] == 1;
    }

    static boolean letter(byte[] raster, int width, int height, int x, int y, float gap) {
        if (gap < 7 || gap > 32 || raster == null || raster.length != (long) width * height) return false;
        int rx = Math.round(1.9f * gap), above = Math.round(2.8f * gap), below = Math.round(1.9f * gap);
        int left = x - rx, top = y - above, w = 2 * rx + 1, h = above + below + 1;
        if (left < 0 || top < 0 || left + w > width || top + h > height) return false;
        boolean[] ink = new boolean[w * h];
        for (int v = 0; v < h; v++) for (int u = 0; u < w; u++)
            ink[v * w + u] = (raster[(v + top) * width + u + left] & 255) < 170;
        // A genuine open body has a closed local counter. Staff ink may divide the
        // counter, so any independently closed cavity in the expected head is sufficient.
        if (localCounter(ink, w, h, rx, above, gap)) return false;
        var seen = new BitSet(ink.length);
        int sx = Math.round(.46f * gap), sy = Math.round(.38f * gap);
        for (int v = above - sy; v <= above + sy; v++)
            for (int u = rx - sx; u <= rx + sx; u++) {
                int seed = v * w + u;
                if (!ink[seed] || seen.get(seed)) continue;
                var component = fill(ink, w, h, seed, true, seen);
                int minX = w, maxX = -1, minY = h, maxY = -1;
                for (int p : component) {
                    minX = Math.min(minX, p % w);
                    maxX = Math.max(maxX, p % w);
                    minY = Math.min(minY, p / w);
                    maxY = Math.max(maxY, p / w);
                }
                if (maxY - above >= 1.2f * gap && maxY - minY >= 1.68f * gap
                        && maxX - minX >= 1.25f * gap && component.size() >= .45f * gap * gap)
                    return true;
            }
        return false;
    }

    private static boolean localCounter(boolean[] ink, int w, int h, int x, int y, float gap) {
        int rx = Math.round(.85f * gap), ry = Math.round(.62f * gap);
        int left = x - rx, top = y - ry, width = 2 * rx + 1, height = 2 * ry + 1;
        boolean[] body = new boolean[width * height];
        for (int v = 0; v < height; v++)
            System.arraycopy(ink, (top + v) * w + left, body, v * width, width);
        var seen = new BitSet(body.length);
        for (int p = 0; p < body.length; p++) {
            if (body[p] || seen.get(p)) continue;
            var cavity = fill(body, width, height, p, false, seen);
            if (cavity.size() < .025f * gap * gap) continue;
            boolean edge = cavity.stream().anyMatch(i -> i % width == 0 || i % width == width - 1
                    || i / width == 0 || i / width == height - 1);
            if (!edge) return true;
        }
        return false;
    }

    private static List<Integer> fill(boolean[] ink, int width, int height, int seed,
            boolean value, BitSet seen) {
        var points = new ArrayList<Integer>();
        var queue = new ArrayDeque<Integer>();
        queue.add(seed);
        seen.set(seed);
        while (!queue.isEmpty()) {
            int p = queue.removeFirst();
            points.add(p);
            int x = p % width, y = p / width;
            for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                if (dx == 0 && dy == 0 || !value && dx != 0 && dy != 0) continue;
                int u = x + dx, v = y + dy;
                if (u < 0 || u >= width || v < 0 || v >= height) continue;
                int next = v * width + u;
                if (!seen.get(next) && ink[next] == value) { seen.set(next); queue.add(next); }
            }
        }
        return points;
    }
}
