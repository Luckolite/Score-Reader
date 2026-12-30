// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;

/** Owns an entire returning flag subtree, including only a raw-proved shaft-end collar. */
final class DownFlagBranchOwnership {
    private DownFlagBranchOwnership() {}

    static Set<Integer> leaves(
            byte[] raw,
            int w,
            int h,
            List<NoteSlideDetector.Head> heads,
            List<Integer> localHeads,
            Set<Integer> downShafts,
            Map<Integer, PrintedSlurContours.HeadEvidence> evidence,
            List<Integer> nodes,
            List<Integer> leaves,
            IntFunction<List<Integer>> adjacent,
            IntUnaryOperator original,
            AttachedApproachBranches.Budget budget) {
        var result = new HashSet<Integer>();
        var leafSet = Set.copyOf(leaves);
        for (int owner : localHeads) {
            if (!downShafts.contains(owner)) continue;
            var head = heads.get(owner);
            float gap = head.gap();
            if (!budget.take((long) Math.ceil(gap * gap * 6))) return Set.of();
            int[] shaft = shaft(raw, w, h, head);
            if (shaft == null) continue;
            int sx = shaft[0], end = shaft[1];
            var caps = new ArrayList<Integer>();
            int minX = w, maxX = 0, minY = h, maxY = 0;
            for (int leaf : leaves) {
                int at = original.applyAsInt(leaf), x = at % w, y = at / w;
                if (x <= sx + gap * .35f
                        || x > sx + gap * 1.5f
                        || y < end - gap * 2.3f
                        || y > end - gap * .4f) continue;
                caps.add(leaf);
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
            if (caps.isEmpty()
                    || caps.size() > 3
                    || maxX - minX > gap * .25f
                    || maxY - minY > gap * .25f) continue;
            if (!budget.take(
                    (long) nodes.size() * 32 + (long) Math.ceil(gap * gap * (gap * 16 + 32))))
                return Set.of();
            if (!matchesFlagProfile(raw, w, h, head, sx, end, gap)) continue;
            var seeds = new HashSet<Integer>();
            for (int node : nodes) {
                int at = original.applyAsInt(node), x = at % w, y = at / w;
                if (evidence.get(owner).contains(x, y)
                        || (Math.abs(x - sx) <= Math.max(1, gap * .18f)
                                && y >= head.y() + gap * .15f
                                && y <= end)) seeds.add(node);
            }
            if (seeds.isEmpty()) continue;
            // Flood the entire off-shaft glyph, including split cap pixels and cycles.
            // Every connection must terminate on the independently raw-proved shaft;
            // an untyped branch is inspected in full and cannot disappear in a path tie.
            var glyph = new HashSet<Integer>();
            var queue = new ArrayDeque<Integer>();
            for (int cap : caps) if (glyph.add(cap)) queue.add(cap);
            var capSet = Set.copyOf(caps);
            boolean complete = true, root = false;
            while (!queue.isEmpty() && complete) {
                int node = queue.remove();
                if (seeds.contains(node)) {
                    root = true;
                    continue;
                }
                int at = original.applyAsInt(node), x = at % w, y = at / w;
                if (x < sx - gap * .15f
                        || x > sx + gap * 1.5f
                        || y < head.y() + gap * .2f
                        || y > end + gap * .2f) {
                    complete = false;
                    break;
                }
                if (leafSet.contains(node) && !capSet.contains(node)) {
                    complete = false;
                    break;
                }
                for (int next : adjacent.apply(node)) if (glyph.add(next)) queue.add(next);
            }
            if (!complete || !root) continue;
            var rooted = new HashSet<Integer>();
            queue.clear();
            for (int node : glyph)
                if (seeds.contains(node)) {
                    rooted.add(node);
                    queue.add(node);
                }
            while (!queue.isEmpty())
                for (int next : adjacent.apply(queue.remove()))
                    if (seeds.contains(next) && rooted.add(next)) queue.add(next);
            result.addAll(caps);
            for (int leaf : leaves) {
                int at = original.applyAsInt(leaf);
                if (rooted.contains(leaf)
                        && Math.abs(at % w - sx) <= gap * .2f
                        && Math.abs(at / w - end) <= gap * .35f) result.add(leaf);
            }
        }
        return Set.copyOf(result);
    }

    static int[] shaft(byte[] raw, int w, int h, NoteSlideDetector.Head head) {
        float gap = head.gap();
        int start = Math.max(0, Math.round(head.y() + gap * .2f)),
                limit = Math.min(h - 2, Math.round(head.y() + gap * 7));
        int bestX = -1, end = -1, minimum = h, maximum = -1;
        for (int x = Math.round(head.x() - gap * .8f); x <= head.x() - gap * .4f; x++) {
            if (x < 1 || x >= w - 1) continue;
            int last = start - 1, blank = 0, hits = 0;
            for (int y = start; y <= limit; y++) {
                if ((raw[y * w + x] & 255) < 150) {
                    last = y;
                    blank = 0;
                    hits++;
                } else if (++blank > 1) break;
            }
            int span = last - start + 1;
            if (span < gap * 2 || last >= limit - 1 || hits < span * .95f) continue;
            minimum = Math.min(minimum, last);
            maximum = Math.max(maximum, last);
            if (last > end) {
                end = last;
                bestX = x;
            }
        }
        return bestX < 0 || maximum - minimum > gap * .3f ? null : new int[] {bestX, end};
    }

    static boolean provesDownFlag(byte[] raw, int width, int height, NoteSlideDetector.Head head) {
        var cap = shaft(raw, width, height, head);
        return cap != null && matchesFlagProfile(raw, width, height, head, cap[0], cap[1], head.gap());
    }

    /** A small mask island can be part of the returning tail of an owned flag. */
    static boolean ownsReturningFragment(byte[] raw, int w, int h, NoteSlideDetector.Head head,
            int minX, int minY, int maxX, int maxY) {
        float gap = head.gap();
        int[] cap = shaft(raw, w, h, head);
        if (cap == null) return false;
        int sx = cap[0], end = cap[1];
        int left = sx + Math.max(2, Math.round(gap * .22f));
        int right = sx + Math.round(gap * 1.48f);
        int from = end - Math.round(gap * 2.25f);
        if (from < 0 || right >= w || minX < sx || maxX > right || minY < from
                || maxY > end || (minY + maxY) * .5f < end - gap * 1.45f
                || !matchesFlagProfile(raw, w, h, head, sx, end, gap)) return false;

        // The staff crossing can close paper against the shaft. Search for a counter
        // specifically in the flag wing where a separate hollow head would live.
        int pad = Math.max(2, Math.round(gap * .45f));
        if (WholeHeadPocketEvidence.hasEnclosedOpening(raw, w, h, left, minY - pad,
                Math.min(w - 1, right + 1), maxY + pad,
                (minX + maxX) * .5f, (minY + maxY) * .5f, gap)) return false;

        int peak = -1, matched = 0, visible = 0;
        int lastRight = -1, lastY = -1;
        for (int y = from; y <= maxY; y++) {
            if (FlagRootStaffRule.matches(raw, w, h, y, sx, gap, 199)) continue;
            int lo = right + 1, hi = left - 1;
            for (int x = left; x <= right; x++) {
                if ((raw[y * w + x] & 255) >= 150) continue;
                if (hi >= left && x > hi + 1) return false;
                lo = Math.min(lo, x);
                hi = x;
            }
            if (hi < lo) {
                if (lastY >= 0 && y - lastY <= 2 && y < minY) continue;
                return false;
            }
            if (hi - lo + 1 > gap * .66f || lastRight >= 0 && hi > lastRight + 1
                    || lastY >= 0 && y - lastY > gap * .67f) return false;
            if (y < minY) peak = Math.max(peak, hi);
            else {
                visible++;
                if (hi >= minX && lo <= maxX) matched++;
            }
            lastRight = hi;
            lastY = y;
        }
        return matched >= 3 && matched == visible && lastY >= maxY - gap * .4f
                && peak - lastRight >= gap * .32f && lastRight - sx <= gap * .75f;
    }

    /** Use an independently traced downstem when a staff crossing interrupted its strict cap scan. */
    static boolean provesDownFlag(byte[] raw, int width, int height, NoteSlideDetector.Head head,
            PrintedBeamShafts.Shaft shaft) {
        return shaft.direction() == 1 && shaft.columns().stream()
                .anyMatch(column -> matchesFlagProfile(raw, width, height, head, column.x(), column.endY(), head.gap()));
    }

    /** The only upper attack after printed rests can be a single flag crossed by a staff rule. */
    static List<ScoreNoteEvent> restoreTerminalDyads(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            List<MeasureRegion> bars, byte[] gray, byte[] raw, int width, int height) {
        if (rests.isEmpty() || gray == null || raw == null || gray == raw || width <= 0 || height <= 0
                || gray.length != (long) width * height || raw.length != gray.length) return notes;
        var candidates = new HashMap<Integer, List<Integer>>();
        for (var n : notes)
            if (terminalMember(n) && n.measureIndex() >= 0 && n.measureIndex() < bars.size())
                candidates.computeIfAbsent(n.measureIndex(), k -> new ArrayList<>(2));
        if (candidates.isEmpty()) return notes;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            var row = candidates.get(n.measureIndex());
            if (row != null && n.staffIndex() == 0) row.add(i);
        }
        var silence = new HashMap<Integer, Double>();
        for (var rest : rests) {
            var row = candidates.get(rest.measureIndex());
            if (row == null || row.size() != 2 || rest.staffIndex() != 0) continue;
            if (rest.staffCount() != 2 || rest.isFullMeasure()
                    || rest.durationBeats() != .5 && rest.durationBeats() != 1 && rest.durationBeats() != 2
                    || !(rest.positionInMeasure() < notes.get(row.get(0)).positionInMeasure() - .05f)) {
                candidates.remove(rest.measureIndex());
                continue;
            }
            silence.merge(rest.measureIndex(), rest.durationBeats(), Double::sum);
        }
        List<ScoreNoteEvent> result = null;
        for (var entry : candidates.entrySet()) {
            var row = entry.getValue();
            if (row.size() != 2) continue;
            var a = notes.get(row.get(0));
            var b = notes.get(row.get(1));
            if (!terminalMember(a) || !terminalMember(b) || a.leadingRestBeats() != b.leadingRestBeats()
                    || a.leadingRestBeats() != silence.getOrDefault(entry.getKey(), 0d)
                    || a.clefBottomDiatonic() != b.clefBottomDiatonic()) continue;
            var low = a.staffStep() < b.staffStep() ? a : b;
            var high = a == low ? b : a;
            int interval = high.staffStep() - low.staffStep();
            if (interval < 2 || interval > 7) continue;
            float gap = (low.pageY() - high.pageY()) * 2 * height / interval;
            var bar = bars.get(entry.getKey());
            float span = (bar.right() - bar.left()) * width;
            float x = bar.left() * width + span * low.positionInMeasure();
            if (!(gap >= 12 && gap <= 40 && span > 4 * gap
                    && Math.abs(a.positionInMeasure() - b.positionInMeasure()) * span <= .22f * gap)) continue;
            var head = new NoteSlideDetector.Head(x, low.pageY() * height, gap, 0, entry.getKey());
            if (!provesPairedTracedDownFlag(gray, raw, width, height, head, true)) continue;
            if (result == null) result = new ArrayList<>(notes);
            for (int i : row) result.set(i, notes.get(i).withBeamCount(1));
        }
        return result == null ? notes : result;
    }

    private static boolean terminalMember(ScoreNoteEvent n) {
        return n.staffCount() == 2 && n.staffIndex() == 0 && n.stemDirection() == -1
                && n.beamCount() == 2 && n.unbeamedDurationBeats() == 0 && n.tupletDivisor() == 1
                && n.augmentationDots() == 0 && n.leadingRestBeats() >= .5f
                && n.leadingRestBeats() % 1 == .5f && n.followingRestBeats() == 0
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.articulations() == 0 && !n.crossStaffBeam() && !n.tiedFromPrevious() && n.boundaryTies() == 0;
    }

    /** A single narrow arc leaves an open channel before returning to the shaft.
     * A second hook crosses that channel or produces two separate branches. */
    private static boolean singleReturn(byte[] ink, int width, int height, float gap, int sx, int end) {
        int left = sx + Math.round(.29f * gap), right = sx + Math.round(1.36f * gap);
        int from = end - Math.round(2.65f * gap), to = end - Math.round(1.39f * gap);
        if (from < 0 || right >= width) return false;
        int open = 0, blocked = 0;
        for (int y = from; y <= to; y++) {
            if (FlagRootStaffRule.matches(ink, width, height, y, sx, gap, 150)) continue;
            int first = -1, last = -1;
            for (int x = left; x <= right; x++) {
                if ((ink[y * width + x] & 255) >= 150) continue;
                if (last >= 0 && x - last > 2) return false;
                if (first < 0) first = x;
                last = x;
            }
            if (first < 0) continue;
            if (first - sx >= .59f * gap && last - first < .34f * gap) open++;
            else if (++blocked >= 2) return false;
        }
        return open >= .50f * gap;
    }

    /** A line crossing may interrupt the strict shaft without obscuring its returning flag. */
    static boolean provesPairedTracedDownFlag(
            byte[] gray, byte[] raw, int width, int height, NoteSlideDetector.Head head) {
        return provesPairedTracedDownFlag(gray, raw, width, height, head, false);
    }

    private static boolean provesPairedTracedDownFlag(
            byte[] gray, byte[] raw, int width, int height, NoteSlideDetector.Head head, boolean requireSingle) {
        if (gray == null || raw == null || gray == raw || gray.length != (long) width * height
                || raw.length != gray.length) return false;
        float gap = head.gap();
        var prepared = PairedTremoloInk.stem(gray, width, height, head.x(), head.y(), gap, -1, 165);
        var original = PairedTremoloInk.stem(raw, width, height, head.x(), head.y(), gap, -1, 165);
        return prepared != null && original != null
                && Math.abs(prepared.x() - original.x()) <= gap * .15f
                && Math.abs(prepared.endY() - original.endY()) <= gap * .20f
                && matchesFlagProfile(gray, width, height, head, prepared.x(), prepared.endY(), gap)
                && matchesFlagProfile(raw, width, height, head, original.x(), original.endY(), gap)
                && (!requireSingle || singleReturn(gray, width, height, gap, prepared.x(), prepared.endY())
                        && singleReturn(raw, width, height, gap, original.x(), original.endY()));
    }

    /** Raw counterpart of the existing narrow curved-flag profile, without invented labels. */
    static boolean matchesFlagProfile(
            byte[] raw, int w, int h, NoteSlideDetector.Head head, int sx, int end, float gap) {
        int left = Math.max(0, (int) Math.floor(sx + gap * .25f)),
                right = Math.min(w - 1, Math.round(sx + gap * 1.5f));
        int rows = 0, near = 0, bulge = 0, exterior = 0, roots = 0;
        for (int y = Math.max(0, Math.round(end - gap * 2.3f)); y <= end && y < h; y++) {
            if (Math.abs(y - head.y()) < gap * .65f
                    || FlagRootStaffRule.matches(raw, w, h, y, sx, gap, 150)) continue;
            int first = right + 1, last = left - 1;
            for (int x = left; x <= right; x++)
                if ((raw[y * w + x] & 255) < 150) {
                    if (last >= left && x - last > 2) break;
                    first = Math.min(first, x);
                    last = x;
                }
            if (last < first || Math.abs(y - end) < gap * .5f && first - sx > gap * .6f) continue;
            rows++;
            if (end - y <= gap * 1.45f) near++;
            if (end - y <= gap * 1.45f && first - sx <= gap * .5f) roots++;
            if (last - sx >= gap * .55f) bulge++;
            if (last >= right - 1) exterior++;
        }
        return roots >= Math.max(2, Math.round(gap * .16f))
                && rows >= Math.max(4, Math.round(gap * .65f))
                && near >= Math.max(2, Math.round(gap * .16f))
                && bulge >= Math.max(3, Math.round(gap * .3f))
                && exterior <= Math.max(1, Math.round(rows * .15f));
    }

    // Check a complete down-flag return where the narrow left shaft can
    // disappear between two printed rules. Never infer a flag from space.
    static boolean singleDownFlag(byte[] ink, int w, int h, int x, int y, float g) {
        if (ink == null || ink.length != (long) w * h || !(g >= 9 && g <= 25)
                || x < 2*g || x+2*g >= w || y < g || y+4*g >= h) return false;
        int lo = 255, hi = 0;
        for (int row=y; row<y+3*g; row++) {
            int at = row*w+x;
            lo = Math.min(lo, ink[at] & 255);
            hi = Math.max(hi, ink[at + Math.round(g)] & 255);
        }
        if (hi-lo < 60) return false;
        int cut = lo + (hi-lo)*3/5;
        int open=0, slant=0, tail=0, head=0;
        for (int dy = 0; dy<=Math.round(g*3.7f); dy++) {
            int at = (y+dy)*w+x;
            float down = dy/g;
            if (down < .4f) {
                if (hasInk(ink,at,g,-.42f,cut) && hasInk(ink,at,g,.18f,cut)) head++;
            } else if (down < 1.8f) {
                if (!hasInk(ink,at,g,0,cut)
                        && (hasInk(ink,at,g,-.76f,cut)||hasInk(ink,at,g,-.95f,cut))
                        && (hasInk(ink,at,g,.33f,cut)||hasInk(ink,at,g,.53f,cut))
                        && !hasInk(ink,at,g,.98f,cut)) open++;
            } else if (down >= 2.12f && down <= 2.72f) {
                if (hasInk(ink,at,g,.16f-(down-2.12f)*1.24f,cut)
                        && !hasInk(ink,at,g,.69f,cut) && !hasInk(ink,at,g,-1.44f,cut)) slant++;
            } else if (down > 3.1f && !hasInk(ink,at,g,0,cut)
                    && (hasInk(ink,at,g,-.62f,cut)||hasInk(ink,at,g,-.89f,cut))) tail++;
        }
        return head>=.25f*g && open>=.35f*g && slant>=.25f*g && tail>=.17f*g;
    }

    private static boolean hasInk(byte[] ink,int at,float g,float offset,int cut) {
        int i=at+Math.round(g*offset);
        return (ink[i-1]&255)<cut || (ink[i]&255)<cut || (ink[i+1]&255)<cut;
    }
}
