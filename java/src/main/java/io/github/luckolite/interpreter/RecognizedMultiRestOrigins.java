// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Invocation-local semantic fact from an actual accepted multi-rest, not AA ownership. */
final class RecognizedMultiRestOrigins {
    record Admission(
            Object invocation,
            MeasureNumberReconciler.NumberToken token,
            MultiMeasureRestDetector.RestBarCandidate candidate,
            MeasureRegion parent,
            int rawIndex,
            List<RestLane> pairedLanes) {}

    record RestLane(float y, float gap) {}

    private final SelectedMeasureOrigins physical;
    private final IdentityHashMap<MeasureRegion, Admission> entries = new IdentityHashMap<>();
    private Object invocation;
    private byte[] labels, gray;
    private int w, h;
    private List<MeasureRegion> raw, rawOrder = List.of();
    private boolean incomplete = true;
    private final IdentityHashMap<MeasureRegion, int[]> expandedRuns = new IdentityHashMap<>();
    private boolean sealed;

    RecognizedMultiRestOrigins(SelectedMeasureOrigins physical) {
        this.physical = physical;
    }

    void begin(byte[] l, byte[] g, int width, int height, List<MeasureRegion> m) {
        entries.clear();
        expandedRuns.clear();
        sealed = false;
        invocation = new Object();
        labels = l;
        gray = g;
        w = width;
        h = height;
        raw = m;
        rawOrder = List.of();
        incomplete =
                l == null
                        || g == null
                        || w < 1
                        || h < 1
                        || (long) w * h > 32000000
                        || l.length != (long) w * h
                        || g.length != l.length
                        || m == null
                        || m.size() > 4096
                        || physical == null;
        if (incomplete) return;
        var unique = new IdentityHashMap<MeasureRegion, Boolean>();
        for (var parent : m)
            if (parent == null || unique.put(parent, Boolean.TRUE) != null) {
                incomplete = true;
                return;
            }
        rawOrder = List.copyOf(m);
    }

    void admitted(
            MeasureNumberReconciler.NumberToken token,
            MultiMeasureRestDetector.RestBarCandidate candidate,
            int index,
            List<MeasureNumberReconciler.NumberToken> readings) {
        if (incomplete) return;
        if (token == null
                || candidate == null
                || candidate.measureIndex() != index
                || index < 0
                || index >= rawOrder.size()
                || token.value() < 2
                || token.value() > 32
                || entries.size() >= 4096) {
            incomplete = true;
            return;
        }
        var parent = rawOrder.get(index);
        if (entries.containsKey(parent)) {
            incomplete = true;
            return;
        }
        entries.put(parent, new Admission(invocation, token, candidate, parent, index,
                pairedLanes(parent, token, readings)));
    }

    /** Use the accepted local rail frame when an OCR numeral overlaps its purported rest staff. */
    boolean countAboveSelectedStaff(int index, MeasureNumberReconciler.NumberToken token) {
        if (incomplete || index < 0 || index >= rawOrder.size()) return true;
        var owner = physical(rawOrder.get(index));
        if (owner == null) return true;
        int x = Math.round((token.left() + token.right()) * .5f * w);
        boolean registered = false;
        for (var member : owner.members) {
            var rows = member.physicalRows(x, w);
            if (rows == null) continue;
            registered = true;
            float gap = (rows[4] - rows[0]) * .25f;
            if (token.bottom() * h <= rows[0] + gap * .28f) return true;
        }
        return !registered;
    }

    /** Some keyboard engravings center one count between two H-rests. The count has to
     * belong to both physical bars before either lane can create logical measures. */
    MeasureNumberReconciler.NumberToken sharedCount(
            MultiMeasureRestDetector.RestBarCandidate candidate,
            List<MeasureNumberReconciler.NumberToken> readings) {
        int index = candidate.measureIndex();
        if (incomplete || index < 0 || index >= rawOrder.size() || entries.size() >= 4096
                || candidate.compoundOpening() || candidate.courtesyClef() != null) return null;
        var parent = rawOrder.get(index);
        if (entries.containsKey(parent) || !MultiRestCountPlacement.nearbyRestCounts(parent, readings).isEmpty())
            return null;
        var source = physical(parent);
        if (source == null || source.members.size() != 2) return null;
        int l = Math.round(parent.left() * w), r = Math.round(parent.right() * w);
        int center = (l + r) / 2;
        var a = source.members.get(0).physicalRows(center, w);
        var b = source.members.get(1).physicalRows(center, w);
        if (a == null || b == null || a[4] >= b[0]) return null;
        float ga = (a[4] - a[0]) / 4, gb = (b[4] - b[0]) / 4;
        float gap = (ga + gb) * .5f;
        if (!(gap >= 6 && gap <= 64) || Math.abs(ga - gb) > .18f * gap || r - l < 6 * gap
                || r - l > 24 * gap || b[0] - a[4] < 3 * gap || b[0] - a[4] > 12 * gap
                || l < 0 || r >= w || a[0] < 0 || b[4] >= h - .5f || a[2] < ga || b[2] + gb >= h) return null;
        for (int y = Math.round(a[0]); y <= Math.round(b[4]); y++)
            for (int x = l; x <= r; x++)
                if (labels[y * w + x] == 2) return null;
        int upper = barCenter(gray, w, l, r, Math.round(a[2]), ga);
        int lower = barCenter(gray, w, l, r, Math.round(b[2]), gb);
        if (upper < 0 || lower < 0 || Math.abs(upper - lower) > gap * .42f) return null;
        var count = betweenBars(gray, w, h, l, r, Math.round(a[4] + gap * .48f),
                Math.round(b[0] - gap * .48f), gap);
        if (count == null || Math.abs((count.left() + count.right()) * w - (upper + lower)) > gap * 1.2f)
            return null;
        entries.put(parent, new Admission(invocation, count, candidate, parent, index,
                List.of(new RestLane(a[2] / h, ga / h), new RestLane(b[2] / h, gb / h))));
        return count;
    }

    static int barCenter(byte[] gray, int w, int l, int r, int y, float gap) {
        int half = Math.round(.37f * gap), first = -1, last = -1, solid = 0;
        for (int x = l; x <= r; x++) {
            int dark = 0;
            for (int i = y - half; i <= y + half; i++)
                if ((gray[i * w + x] & 255) <= 150) dark++;
            if (dark < .45f * gap) continue;
            if (first < 0) first = x;
            last = x;
            solid++;
        }
        int span = last - first + 1;
        if (span < gap * 4 || solid < span * .91f || Math.abs(first + last - l - r) > gap * 1.3f
                || first - l < .2f * gap || r - last < .2f * gap) return -1;
        // Both end strokes extend above and below the bar, unlike a thick staff rule.
        for (int end : new int[] {first, last}) {
            boolean cap = false;
            for (int x = Math.max(l, end - half); x <= Math.min(r, end + half); x++) {
                int above = 0, below = 0;
                for (int d = half + 1; d <= gap * .92f; d++) {
                    if ((gray[(y - d) * w + x] & 255) < 185) above++;
                    if ((gray[(y + d) * w + x] & 255) < 185) below++;
                }
                if (Math.min(above, below) >= .20f * gap) { cap = true; break; }
            }
            if (!cap) return -1;
        }
        return (first + last) / 2;
    }

    static MeasureNumberReconciler.NumberToken betweenBars(byte[] gray, int w, int h, int l, int r,
            int top, int bottom, float gap) {
        int first = -1, last = -1, up = bottom, down = top, value = 0;
        for (int x = l; x <= r; x++) {
            int t = bottom, b = top, start = x;
            while (x <= r) {
                int ink = 0, a = bottom, z = top;
                for (int y = top; y <= bottom; y++)
                    if ((gray[y * w + x] & 255) < 150) {
                        ink++;
                        a = Math.min(a, y);
                        z = Math.max(z, y);
                    }
                if (ink < Math.max(2, .23f * gap)) break;
                t = Math.min(t, a);
                b = Math.max(b, z);
                x++;
            }
            if (x == start) continue;
            int height = b - t + 1;
            if (height < 1.45f * gap || height > 2.8f * gap || x - start > height
                    || Math.abs(t + b - top - bottom) > gap || value >= 10
                    || last >= 0 && (start - last > 1.1f * gap || Math.abs(t - up) > .28f * gap
                            || Math.abs(b - down) > .28f * gap)) return null;
            int left = start;
            // A slender one may retain only a pale projecting flag. A plain upright is insufficient.
            if (x - start < height * .41f) {
                int extent = 0;
                for (int c = start - 1; c >= l && start - c <= height * .19f; c--) {
                    int ink = 0, paper = gray[(t + height / 2) * w + c] & 255;
                    for (int y = t; y < t + height * .43f; y++)
                        if ((gray[y * w + c] & 255) < Math.min(210, paper - 24)) ink++;
                    if (ink >= 2) extent = start - c;
                }
                if (extent < height * .08f) return null;
                left -= extent;
            }
            var digit = JoinedDigitTemplates.inspect(gray, w, h, new BitSet(), left, t, x - 1, b,
                    () -> {}, true);
            if (digit == null || digit.digit() < 0 || digit.best() < .62f
                    || digit.digit() == 0 && first < 0) return null;
            value = 10 * value + digit.digit();
            if (first < 0) first = left;
            last = x - 1;
            up = Math.min(up, t);
            down = Math.max(down, b);
        }
        return value >= 2 && value <= 32 ? new MeasureNumberReconciler.NumberToken(value,
                first / (float) w, up / (float) h, (last + 1f) / w, (down + 1f) / h) : null;
    }


    /** Both physical staves must have their own count above their own printed rest. */
    private List<RestLane> pairedLanes(
            MeasureRegion parent, MeasureNumberReconciler.NumberToken count,
            List<MeasureNumberReconciler.NumberToken> readings) {
        var source = physical(parent);
        if (source == null || source.members.size() != 2) return List.of();
        float countX = (count.left() + count.right()) * .5f * w;
        var lanes = new ArrayList<RestLane>(2);
        for (var staff : source.members) {
            float gap = staff.gap;
            int span = staff.right - staff.left;
            if (staff.track != null || staff.slope != 0 || staff.rows == null
                    || gap < 5 || span < 9 * gap || span > 32 * gap) return List.of();
            int center = ShortFinalStaff.countedRestCenter(gray, w, h, staff.rows[0], staff.rows[2],
                    gap, staff.left, staff.right);
            if (center < parent.left() * w || center > parent.right() * w
                    || Math.abs(center - countX) > gap * .55f) return List.of();
            boolean matched = false;
            for (var reading : readings) {
                float x = (reading.left() + reading.right()) * .5f * w;
                float bottom = reading.bottom() * h;
                if (Math.abs(x - center) > gap * .55f || bottom > staff.rows[0] + gap * .12f
                        || bottom < staff.rows[0] - gap
                        || reading.top() * h < staff.rows[0] - gap * 3.15f) continue;
                if (reading.value() != count.value()) return List.of();
                matched = true;
            }
            if (!matched) return List.of();
            lanes.add(new RestLane(staff.rows[2] / (float) h, gap / h));
        }
        lanes.sort(Comparator.comparingDouble(RestLane::y));
        return List.copyOf(lanes);
    }

    void expanded(List<MeasureRegion> input, List<MeasureRegion> logical) {
        expandedRuns.clear();
        sealed = false;
        if (incomplete || input != raw || logical == null || logical.size() > 4096) return;
        var seen = new IdentityHashMap<MeasureRegion, Boolean>();
        for (int first = 0; first < logical.size(); ) {
            var parent = logical.get(first);
            int end = first + 1;
            while (end < logical.size() && logical.get(end) == parent) end++;
            if (seen.put(parent, Boolean.TRUE) != null) {
                expandedRuns.remove(parent);
                first = end;
                continue;
            }
            var a = admission(parent);
            if (a != null && end - first == a.token().value())
                expandedRuns.put(parent, new int[] {first, end});
            first = end;
        }
        sealed = true;
    }

    /** Relocate only a previously accepted identity run after earlier bars are repaired. */
    void reindexed(List<MeasureRegion> logical) {
        var accepted = new IdentityHashMap<>(expandedRuns);
        expandedRuns.clear();
        if (incomplete || !sealed || logical == null || logical.size() > 4096) return;
        var seen = new IdentityHashMap<MeasureRegion, Boolean>();
        for (int first = 0; first < logical.size(); ) {
            var parent = logical.get(first);
            int end = first + 1;
            while (end < logical.size() && logical.get(end) == parent) end++;
            if (seen.put(parent, Boolean.TRUE) != null) {
                expandedRuns.remove(parent);
                first = end;
                continue;
            }
            var previous = accepted.get(parent);
            if (parent != null && previous != null && end - first == previous[1] - previous[0])
                expandedRuns.put(parent, new int[] {first, end});
            first = end;
        }
    }

    boolean expansion(MeasureRegion parent, int first, int end) {
        var run = expandedRuns.get(parent);
        return sealed && run != null && run[0] == first && run[1] == end;
    }

    boolean matches(byte[] l, byte[] g, int width, int height) {
        if (incomplete
                || !sealed
                || labels != l
                || gray != g
                || width != w
                || height != h
                || raw == null
                || raw.size() != rawOrder.size()) return false;
        for (int i = 0; i < rawOrder.size(); i++) if (raw.get(i) != rawOrder.get(i)) return false;
        return true;
    }

    Admission admission(MeasureRegion parent) {
        var a = entries.get(parent);
        return a != null && a.invocation() == invocation ? a : null;
    }

    SelectedMeasureOrigins.Origin physical(MeasureRegion parent) {
        return physical == null ? null : physical.origin(parent, labels, gray, w, h);
    }
}
