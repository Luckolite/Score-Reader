// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Independent rounded-bulb and diagonal-shaft proof on the unchanged raster. */
final class RawBeamedTwoBulbRests {
    record Core(float x, float y) {}

    record Edge(int y, float x, int stroke) {}

    record Glyph(int left, int top, int right, int bottom, Core upper, Core lower) {}

    static final class Budget {
        long left;
        boolean refused;

        Budget(long amount) {
            left = amount;
        }

        boolean take(long amount) {
            if (amount < 0 || left < amount) {
                refused = true;
                return false;
            }
            left -= amount;
            return true;
        }
    }

    static SixteenthRestDetector.Detection add(
            SixteenthRestDetector.Detection current,
            byte[] g,
            int w,
            int h,
            List<MeasureRegion> bars,
            List<SixteenthRestDetector.Staff> staffs,
            List<ScoreNoteEvent> notes) {
        return add(current, g, w, h, bars, staffs, notes, 8_000_000);
    }

    static SixteenthRestDetector.Detection add(
            SixteenthRestDetector.Detection current,
            byte[] g,
            int w,
            int h,
            List<MeasureRegion> bars,
            List<SixteenthRestDetector.Staff> staffs,
            List<ScoreNoteEvent> notes,
            long allowance) {
        if (current == null
                || g == null
                || g.length != (long) w * h
                || w < 3
                || h < 3
                || w > 8192
                || h > 16384
                || bars == null
                || staffs == null
                || notes == null) return current;
        Budget budget = new Budget(allowance);
        Budget eighthBudget = new Budget(Math.min(allowance, 1_000_000));
        var result = new ArrayList<>(current.rests());
        for (var before : notes) {
            if (before == null
                    || before.beamCount() < 1
                    || before.crossStaffBeam()
                    || (before.articulations() & NoteOrnament.GRACE) != 0
                    || before.measureIndex() < 0
                    || before.measureIndex() >= bars.size()) continue;
            ScoreNoteEvent after = null;
            for (var n : notes)
                if (n != null
                        && n.measureIndex() == before.measureIndex()
                        && n.staffIndex() == before.staffIndex()
                        && n.staffCount() == before.staffCount()
                        && (n.articulations() & NoteOrnament.GRACE) == 0
                        && n.positionInMeasure() > before.positionInMeasure() + .018f
                        && (after == null || n.positionInMeasure() < after.positionInMeasure()))
                    after = n;
            if (after == null || after.beamCount() < 1 || after.crossStaffBeam()) continue;
            final ScoreNoteEvent next = after;
            if (result.stream()
                    .anyMatch(
                            r ->
                                    r.measureIndex() == before.measureIndex()
                                            && r.staffIndex() == before.staffIndex()
                                            && r.staffCount() == before.staffCount()
                                            && r.durationBeats() == .25
                                            && r.positionInMeasure() > before.positionInMeasure()
                                            && r.positionInMeasure() < next.positionInMeasure()))
                continue;
            MeasureRegion bar = bars.get(before.measureIndex());
            float middle = (before.pageY() + after.pageY()) * h * .5f;
            SixteenthRestDetector.Staff frame = null;
            float distance = Float.MAX_VALUE;
            for (var s : staffs)
                if (s.pitchTrack() == null
                        && s.index() == before.staffIndex()
                        && s.count() == before.staffCount()
                        && (s.top() + s.bottom()) * .5f >= bar.top() * h
                        && (s.top() + s.bottom()) * .5f <= bar.bottom() * h) {
                    float d = Math.abs((s.top() + s.bottom()) * .5f - middle);
                    if (d < distance) {
                        distance = d;
                        frame = s;
                    }
                }
            if (frame == null) continue;
            float gap = frame.gap();
            if (!Float.isFinite(gap) || gap < 8 || gap > 64) continue;
            float span = (bar.right() - bar.left()) * w,
                    ax = bar.left() * w + before.positionInMeasure() * span,
                    bx = bar.left() * w + after.positionInMeasure() * span;
            if (bx - ax < gap * 3 || bx - ax > gap * 18) continue;
            int left = Math.max(0, Math.round(ax + gap * .65f)),
                    right = Math.min(w - 1, Math.round(bx - gap * .65f));
            int top =
                    Math.max(0, Math.round(Math.min(before.pageY(), after.pageY()) * h - gap * 3));
            int bottom =
                    Math.min(
                            h - 1,
                            Math.round(Math.max(before.pageY(), after.pageY()) * h + gap * 4));
            for (var body : find(g, w, h, left, top, right, bottom, gap, budget)) {
                float cx = (body.left + body.right) * .5f, cy = (body.top + body.bottom) * .5f;
                boolean occupied = false;
                for (var n : notes)
                    if (n != null
                            && n.measureIndex() == before.measureIndex()
                            && n.staffIndex() == before.staffIndex()
                            && n.staffCount() == before.staffCount()) {
                        float x = bar.left() * w + n.positionInMeasure() * span;
                        if (x >= body.left - gap * .25f
                                && x <= body.right + gap * .25f
                                && n.pageY() * h >= body.top - gap * .25f
                                && n.pageY() * h <= body.bottom + gap * .25f) {
                            occupied = true;
                            break;
                        }
                    }
                if (occupied || dot(g, w, h, body, gap, budget)) continue;
                var rest =
                        new ScoreRestEvent(
                                before.measureIndex(),
                                (cx - bar.left() * w) / span,
                                cy / h,
                                (body.bottom - body.top + 1f) / h,
                                before.staffIndex(),
                                before.staffCount(),
                                .25);
                if (!BeamedRestVoice.owns(rest, before, notes, bar, g, w, h, gap)
                        && !(after.beamCount() == 1 && subdivision(rest, before, after, notes, span, gap)))
                    continue;
                int duplicate = -1;
                boolean blocked = false;
                for (int i = 0; i < result.size(); i++) {
                    var old = result.get(i);
                    if (old.measureIndex() != rest.measureIndex()
                            || old.staffIndex() != rest.staffIndex()
                            || old.staffCount() != rest.staffCount()) continue;
                    float ox = bar.left() * w + old.positionInMeasure() * span,
                            oy = old.pageY() * h,
                            oh = old.pageHeight() * h;
                    if (Math.abs(ox - cx) > gap * .55f
                            || Math.abs(oy - cy) > Math.max(oh, body.bottom - body.top + 1) * .5f)
                        continue;
                    if (old.durationBeats() == .25) {
                        blocked = true;
                        break;
                    }
                    if (old.kind() != ScoreRestEvent.Kind.LITERAL
                            || old.durationBeats() != 1
                            || body.upper.y < oy - oh * .5f
                            || body.lower.y > oy + oh * .5f) {
                        blocked = true;
                        break;
                    }
                    duplicate = i;
                }
                if (blocked) continue;
                if (duplicate < 0) result.add(rest);
                else result.set(duplicate, rest);
            }
            if (!eighthBudget.refused && before.beamCount() == 1 && after.beamCount() == 1
                    && before.stemDirection() <= 0 && after.stemDirection() <= 0
                    && bx - ax >= 4 * gap && bx - ax <= 9 * gap
                    && Math.abs(before.pageY() - after.pageY()) * h <= .6f * gap
                    && result.stream().noneMatch(rest ->
                            rest.measureIndex() == before.measureIndex()
                                    && rest.staffIndex() == before.staffIndex()
                                    && rest.staffCount() == before.staffCount()
                                    && rest.positionInMeasure() > before.positionInMeasure()
                                    && rest.positionInMeasure() < next.positionInMeasure())) {
                Glyph eighth = attachedEighth(g, w, h, (ax + bx) * .5f, middle, gap, eighthBudget);
                if (eighth != null
                        && PrintedStemDirection.detect(g, w, h, ax, before.pageY() * h, gap) == -1
                        && !dot(g, w, h, eighth, gap, eighthBudget)) {
                    float cx = (eighth.left + eighth.right) * .5f;
                    var rest = new ScoreRestEvent(before.measureIndex(),
                            (cx - bar.left() * w) / span,
                            (eighth.top + eighth.bottom) * .5f / h,
                            (eighth.bottom - eighth.top + 1f) / h,
                            before.staffIndex(), before.staffCount(), .5);
                    if (BeamedRestVoice.owns(rest, before, notes, bar, g, w, h, gap))
                        result.add(rest);
                }
            }
            if (budget.refused) return current;
        }
        if (!budget.refused) vacantSlots(g, w, h, bars, staffs, notes, result, budget);
        if (budget.refused || result.equals(current.rests())) return current;
        result.sort(
                Comparator.comparingInt(ScoreRestEvent::measureIndex)
                        .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return new SixteenthRestDetector.Detection(
                List.copyOf(result),
                current.dots().stream().filter(d -> result.contains(d.rest())).toList());
    }

    // A downstem beam can run to a raised rest at either end. Resolve a
    // vacant slot only when three stems establish both its spacing and rails.
    private static void vacantSlots(byte[] g, int w, int h, List<MeasureRegion> bars,
            List<SixteenthRestDetector.Staff> staffs, List<ScoreNoteEvent> notes,
            List<ScoreRestEvent> result, Budget budget) {
        if (notes.size() < 3 || notes.size() > 2048 || result.size() > 1024) return;
        int shortNotes = 0;
        for (var n : notes) if (n != null && n.beamCount() == 2 && ++shortNotes == 3) break;
        if (shortNotes < 3) return;
        var lanes = new LinkedHashMap<RestLane, List<ScoreNoteEvent>>();
        for (var n : notes) {
            if (n == null || n.measureIndex() < 0 || n.measureIndex() >= bars.size()) continue;
            var key = new RestLane(n.measureIndex(), n.staffIndex(), n.staffCount());
            lanes.computeIfAbsent(key, k -> new ArrayList<>()).add(n);
        }
        for (var entry : lanes.entrySet()) {
            var lane = entry.getValue();
            if (lane.size() < 3 || lane.size() > 64) continue;
            var key = entry.getKey();
            var bar = bars.get(key.bar());
            float span = (bar.right() - bar.left()) * w;
            float gap = 0;
            for (var s : staffs) {
                if (s.index() != key.staff() || s.count() != key.count() || s.pitchTrack() != null) continue;
                float mid = (s.top() + s.bottom()) * .5f / h;
                if (mid <= bar.top() || mid >= bar.bottom()) continue;
                if (gap != 0) { gap = 0; break; }
                gap = s.gap();
            }
            if (!(gap >= 10 && gap <= 32 && span > 5 * gap)) continue;
            lane.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            int run = 0;
            for (int i = 0; i < lane.size(); i++) {
                var n = lane.get(i);
                run = n.beamCount() == 2 && n.stemDirection() <= 0 && !n.crossStaffBeam()
                        && n.tupletDivisor() == 1 && !ScoreNoteTiming.grace(n) && n.kind() == ScoreNoteEvent.Kind.PITCHED ? run + 1 : 0;
                if (run < 3) continue;
                float a = lane.get(i - 2).positionInMeasure(), b = lane.get(i - 1).positionInMeasure();
                float c = n.positionInMeasure();
                float step = Math.min(b-a, c-b);
                if (step * span < 1.6f * gap || step * span > 4 * gap) continue;
                if (!budget.take(8L * Math.round(gap) * Math.round(gap))) return;
                if (Math.abs(b - a - (c - b)) < step * .12f) {
                    vacantSlot(g, w, h, bar, gap, lane, i, a - step, -1, result);
                    vacantSlot(g, w, h, bar, gap, lane, i, c + step, 1, result);
                } else if (Math.abs(c - a - 3 * step) < .15f * step) {
                    vacantSlot(g, w, h, bar, gap, lane, i, b - a > c - b ? (a + b) * .5f : (b + c) * .5f, 0, result);
                }
            }
        }
    }

    private static void vacantSlot(byte[] g, int w, int h, MeasureRegion bar, float gap,
            List<ScoreNoteEvent> lane, int i, float pos, int side, List<ScoreRestEvent> result) {
        float span = (bar.right() - bar.left()) * w;
        float x = bar.left() * w + pos * span;
        if (!(pos > 0 && pos < 1 && x >= gap && x + gap < w)) return;
        for (var n : lane) if (Math.abs(n.positionInMeasure() - pos) * span < 1.1f * gap) return;
        var owner = lane.get(i);
        for (var r : result)
            if (r.measureIndex() == owner.measureIndex() && r.staffIndex() == owner.staffIndex()
                    && Math.abs(r.positionInMeasure() - pos) * span < 1.1f * gap) return;
        float y = lane.get(side < 0 ? i - 2 : i).pageY() * h;
        if (!(y >= 0 && y < h)) return;
        int center = Math.round(y - .5f * gap);
        while (center <= y + 3 * gap && !FlaggedRestContourEvidence.doublePost(g, w, x, center, gap, .54f))
            center++;
        if (center > y + 3 * gap) return;
        var stems = new PairedTremoloInk.Stem[3];
        for (int k = 0; k < 3; k++) {
            var n = lane.get(i - 2 + k);
            stems[k] = PairedTremoloInk.stem(g, w, h, bar.left() * w + n.positionInMeasure() * span,
                    n.pageY() * h, gap, -1, 165);
        }
        if (!OpposedSixteenthVoice.doubleRails(g, w, h, gap, -1, stems, 0, 2, 2f, .65f, 150)) return;
        float slope = (stems[2].endY() - stems[0].endY()) / (float)(stems[2].x() - stems[0].x());
        float bottom = stems[0].endY() + slope * (x - stems[0].x());
        if (bottom - center < 1.65f * gap || bottom - center > 4 * gap) return;
        if (side != 0) {
            // The rail sampler skips the stem width at each endpoint. Extend
            // the sampling window to include the rest column itself.
            int edge = Math.round(x + side * .45f * gap);
            var tip = new PairedTremoloInk.Stem(edge, center, Math.round(bottom + slope * (edge - x)));
            var pair = side < 0 ? new PairedTremoloInk.Stem[]{tip, stems[0]}
                    : new PairedTremoloInk.Stem[]{stems[2], tip};
            if (!OpposedSixteenthVoice.doubleRails(g, w, h, gap, -1, pair, 0, 1, 1.7f, .65f, 150)) return;
        }
        result.add(new ScoreRestEvent(owner.measureIndex(), pos, (center - .3f * gap) / h,
                2.6f * gap / h, owner.staffIndex(), owner.staffCount(), .25));
    }

    /** Preserve two printed sixteenth rests around a pair of dotted eighths. */
    static SixteenthRestDetector.Detection addDottedNoteRests(
            SixteenthRestDetector.Detection current, byte[] ink, int width, int height,
            List<MeasureRegion> bars, List<SixteenthRestDetector.Staff> staffs, List<ScoreNoteEvent> notes) {
        if (ink == null || ink.length != (long) width * height) return current;
        var byBar = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var note : notes)
            if (note.staffCount() == 1)
                byBar.computeIfAbsent(note.measureIndex(), ignored -> new ArrayList<>(6)).add(note);
        var result = new ArrayList<>(current.rests());
        var budget = new Budget(500_000);
        for (var entry : byBar.entrySet()) {
            var row = entry.getValue();
            if (row.size() != 6 || entry.getKey() < 0 || entry.getKey() >= bars.size()) continue;
            row.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            var first = row.get(0);
            boolean literal = true;
            for (int i = 0; i < row.size(); i++) {
                var note = row.get(i);
                literal &= note.kind() == ScoreNoteEvent.Kind.PITCHED && note.staffIndex() == first.staffIndex()
                        && note.beamCount() == 1
                        && note.augmentationDots() == (i < 2 ? 1 : 0)
                        && note.tupletDivisor() == 1 && !note.crossStaffBeam()
                        && (note.articulations() & NoteOrnament.GRACE) == 0;
            }
            if (!literal) continue;
            var bar = bars.get(entry.getKey());
            float span = (bar.right() - bar.left()) * width;
            var staff = staffs.stream().filter(s -> s.index() == first.staffIndex() && s.count() == 1
                    && (s.top() + s.bottom()) * .5f >= bar.top() * height
                    && (s.top() + s.bottom()) * .5f <= bar.bottom() * height).findFirst().orElse(null);
            if (staff == null || staff.gap() < 10 || staff.gap() > 24) continue;
            float gap = staff.gap();
            float ax = bar.left() * width + first.positionInMeasure() * span;
            float bx = bar.left() * width + row.get(1).positionInMeasure() * span;
            float cx = bar.left() * width + row.get(2).positionInMeasure() * span;
            if (bx - ax < gap * 5 || bx - ax > gap * 12 || cx - bx < gap * 5 || cx - bx > gap * 12)
                continue;
            if (!separatePrintedBeamGroups(ink, width, height, bar, row, gap)) continue;
            var a = detachedDottedRest(ink, width, height, staff, ax, bx, budget);
            var b = detachedDottedRest(ink, width, height, staff, bx, cx, budget);
            if (a == null || b == null || budget.refused) continue;
            var rests = new ArrayList<ScoreRestEvent>(2);
            for (var glyph : List.of(a, b)) {
                float x = (glyph.upper.x + glyph.lower.x) * .5f;
                float position = (x - bar.left() * width) / span;
                var existing = result.stream().filter(rest -> rest.measureIndex() == first.measureIndex()
                        && rest.staffIndex() == first.staffIndex()
                        && Math.abs(rest.positionInMeasure() - position) * span <= gap).toList();
                if (existing.stream().anyMatch(rest -> rest.durationBeats() != .25)) {
                    rests.clear();
                    break;
                }
                if (existing.isEmpty())
                    rests.add(new ScoreRestEvent(first.measureIndex(), position,
                            (glyph.top + glyph.bottom) * .5f / height,
                            (glyph.bottom - glyph.top + 1f) / height,
                            first.staffIndex(), first.staffCount(), .25));
            }
            result.addAll(rests);
        }
        if (result.size() == current.rests().size()) return current;
        result.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return new SixteenthRestDetector.Detection(List.copyOf(result), current.dots());
    }

    private static boolean separatePrintedBeamGroups(byte[] ink, int width, int height,
            MeasureRegion bar, List<ScoreNoteEvent> row, float gap) {
        float left = bar.left() * width, span = (bar.right() - bar.left()) * width;
        int direction = PrintedStemDirection.detect(ink, width, height,
                left + span * row.get(0).positionInMeasure(), row.get(0).pageY() * height, gap);
        if (direction == 0) return false;
        for (int i = 1; i < row.size(); i++) {
            var a = row.get(i - 1);
            var b = row.get(i);
            boolean joined = PrintedTupletBeamOwner.connectedHeads(ink, width, height,
                    left + span * a.positionInMeasure(), a.pageY() * height,
                    left + span * b.positionInMeasure(), b.pageY() * height, gap, direction);
            if (joined != (i != 2)) return false;
        }
        return true;
    }

    private static Glyph detachedDottedRest(byte[] ink, int width, int height,
            SixteenthRestDetector.Staff staff, float before, float after, Budget budget) {
        float gap = staff.gap(), center = (before + after) * .5f;
        float bottom = staff.pitchTrack() == null ? staff.bottom() : staff.pitchTrack().at(center)[0];
        int left = Math.round(before + (after - before) * .31f);
        int right = Math.round(before + (after - before) * .72f);
        int top = Math.round(bottom - gap * 3.8f), limit = Math.round(bottom + gap * 1.7f);
        if (left < 0 || right >= width || top < 0 || limit >= height
                || !budget.take((long) (right - left + 1) * (limit - top + 1))) return null;

        // Light paper correction keeps two compact bulbs even when the original staff rules
        // connect to their cap. At this scale the bulbs have a two-pixel dark core.
        var cores = compactCores(ink, width, left, top, right, limit, gap * .76f, budget);
        Glyph found = null;
        for (var upper : cores) {
            for (var lower : cores) {
                float dy = lower.y - upper.y, dx = upper.x - lower.x;
                if (dy < gap * .79f || dy > gap * 1.19f || dx < gap * .24f || dx > gap * .51f)
                    continue;
                int end = detachedTailEnd(ink, width, height, upper, lower, gap, budget);
                if (end < 0) continue;
                if (found != null && Math.abs(found.upper.x - upper.x) > gap * .25f) return null;
                found = new Glyph(left, Math.round(upper.y - gap * .35f), right, end, upper, lower);
            }
        }
        return found;
    }

    private static int detachedTailEnd(byte[] ink, int width, int height, Core upper, Core lower,
            float gap, Budget budget) {
        int first = Math.round(upper.y + gap * .26f);
        int minEnd = Math.round(lower.y + gap * 1.14f), maxEnd = Math.round(lower.y + gap * 1.75f);
        if (maxEnd + 4 >= height || upper.x < gap * 2 || upper.x + gap * 2 >= width) return -1;
        int best = -1, bestSupport = 0;
        for (int start = Math.round(upper.x + gap * .53f); start <= upper.x + gap * .95f; start++) {
            for (int lean = 23; lean <= 47; lean += 4) {
                if (!budget.take((long) (maxEnd - first + 5) * 6)) return -1;
                int end = first - 1, support = 0, missing = 0;
                for (int y = first; y <= maxEnd + 4; y++) {
                    int x = Math.round(start - lean * .01f * (y - upper.y));
                    if ((ink[y * width + x - 1] & 255) < 145
                            || (ink[y * width + x] & 255) < 145
                            || (ink[y * width + x + 1] & 255) < 145) {
                        if (missing >= 3) break;
                        support++;
                        end = y;
                        missing = 0;
                    } else if (++missing >= 3) {
                        break;
                    }
                }
                if (end < minEnd || end > maxEnd || missing < 3 || support < (end - first + 1) * .9f)
                    continue;
                float xEnd = start - lean * .01f * (end - upper.y);
                if (xEnd < lower.x - gap * .3f || xEnd > lower.x + gap * .35f) continue;
                if (support > bestSupport) {
                    bestSupport = support;
                    best = end;
                }
            }
        }
        return best;
    }



    /** Recover a small two-hook rest suspended above an independently proved double beam. */
    // A rest crossing a staff rule can lose its upper bulb. Only overrule the
    // classified value when two distinct marks carry the same two-bulb proof.
    static List<ScoreRestEvent> confirmRepeatedSixteenths(List<ScoreRestEvent> rests,
            List<MeasureRegion> bars, List<SixteenthRestDetector.Staff> staffs, byte[] labels,
            byte[] prepared, byte[] raw, int width, int height) {
        if (rests.size() < 2 || prepared == raw || raw == null || labels == null || prepared == null
                || raw.length != (long) width * height || labels.length != raw.length
                || prepared.length != raw.length) return rests;
        List<ScoreRestEvent> result = null;
        for (int start = 0, end; start < rests.size(); start = end) {
            int m = rests.get(start).measureIndex();
            end = start + 1;
            while (end < rests.size() && rests.get(end).measureIndex() == m) end++;
            if (end - start < 2 || m < 0 || m >= bars.size()) continue;
            var bar = bars.get(m);
            float mid = (bar.top() + bar.bottom()) * height * .5f;
            float left = bar.left() * width, span = bar.right() * width - left;
            for (var staff : staffs) {
                float g = staff.gap();
                if (staff.count() != 1 || !Float.isFinite(mid + span) || !(g >= 9 && g <= 26)
                        || span < 4 * g) continue;
                // A tilted line can leave the page-wide staff outside this
                // bar. Only admit the same tracked row at the bar center.
                if (Math.abs(staff.bottom() - 2 * g - mid) > g) {
                    if (staff.pitchTrack() == null) continue;
                    var local = staff.pitchTrack().at(left + span * .5f);
                    if (!(Math.abs(local[1] - g) <= .15f * g
                            && Math.abs(local[0] - 2 * local[1] - mid) <= .55f * g)) continue;
                }
                int first = -1;
                float previous = Float.NEGATIVE_INFINITY;
                for (int j = start; j < end; j++) {
                    var r = rests.get(j);
                    float x = left + r.positionInMeasure() * span;
                    if (r.staffCount() != 1 || !Float.isFinite(x + r.pageY()) || r.kind() != ScoreRestEvent.Kind.LITERAL
                            || r.durationBeats() != .25 && r.durationBeats() != .5 && r.durationBeats() != 1
                            || Math.abs(r.pageY() * height - mid) > g) continue;
                    var glyph = dyadPrefixInk(labels, prepared, raw, width, height,
                            x - 1.25f * g, 2.75f * g, mid + 2 * g, g, true);
                    if (glyph == null || Math.abs(glyph.upper().x() - x) > .46f * g
                            || glyph.upper().x() - previous < 1.3f * g) continue;
                    previous = glyph.upper().x();
                    if (first < 0) {
                        first = j;
                        continue;
                    }
                    if (result == null) result = new ArrayList<>(rests);
                    if (result.get(first).durationBeats() != .25) result.set(first, sixteenth(rests.get(first)));
                    if (r.durationBeats() != .25) result.set(j, sixteenth(r));
                }
                break;
            }
        }
        return result == null ? rests : List.copyOf(result);
    }

    private static ScoreRestEvent sixteenth(ScoreRestEvent rest) {
        return new ScoreRestEvent(rest.measureIndex(), rest.positionInMeasure(), rest.pageY(),
                rest.pageHeight(), rest.staffIndex(), rest.staffCount(), .25);
    }


    // A repeated pair in the gap between attacks can be reduced to a single
    // rest proposal. Verify both marks and the separated opening mark from
    // both rasters before changing any proposals or adding a missing rest.
    private static List<ScoreRestEvent> completeRepeatedRests(List<ScoreRestEvent> rests,
            List<ScoreNoteEvent> notes, List<MeasureRegion> bars, byte[] labels, byte[] ready,
            byte[] raw, int w, int h) {
        if (rests.isEmpty()) return rests;
        var byBar = new HashMap<Integer, List<ScoreRestEvent>>();
        for (var r : rests) byBar.computeIfAbsent(r.measureIndex(), k -> new ArrayList<>()).add(r);
        var attacks = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var n : notes)
            if (byBar.containsKey(n.measureIndex()))
                attacks.computeIfAbsent(n.measureIndex(), k -> new ArrayList<>()).add(n);
        List<ScoreRestEvent> result = null;
        for (var entry : attacks.entrySet()) {
            int m = entry.getKey();
            var v = entry.getValue();
            var prior = byBar.get(m);
            if (m < 0 || m >= bars.size() || prior.size() > 3 || prior.size() == 3
                    && prior.stream().allMatch(r -> r.durationBeats() == .25) || v.size() < 4 || v.size() > 32) continue;
            v.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            var a = v.get(0);
            var b = v.get(1);
            int delta = b.staffStep() - a.staffStep();
            if (Math.abs(delta) < 2 || Math.abs(delta) > 6 || a.beamCount() == 0 || b.beamCount() == 0)
                continue;
            float g = 2 * (a.pageY() - b.pageY()) * h / delta;
            var bar = bars.get(m);
            float left = bar.left() * w, span = bar.right() * w - left;
            float start = a.positionInMeasure() * span;
            if (!(g >= 9 && g <= 26 && start >= 2.1f * g && start <= 4 * g
                    && (b.positionInMeasure() - a.positionInMeasure()) * span < .35f * g)) continue;
            float floor = a.pageY() * h + a.staffStep() * g * .5f;
            float anchor = prior.get(prior.size() - 1).positionInMeasure() * span;
            float before = 0, after = span;
            boolean valid = true;
            for (var n : v) {
                if (n.staffCount() != 1 || n.crossStaffBeam() || n.tupletDivisor() != 1
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(n)) valid = false;
                float x = n.positionInMeasure() * span;
                if (x < anchor) before = Math.max(before, x);
                else after = Math.min(after, x);
            }
            if (!valid || before < start || after == span || after - before < 4.3f * g
                    || after - before > 7.2f * g) continue;
            float middle = left + (before + after) * .5f;
            Glyph opening = null, first = null, second = null;
            for (int attempt = 0; attempt < 3; attempt++) {
                float scale = g * (attempt == 0 ? 1 : attempt == 1 ? .95f : .9f);
                opening = dyadPrefixInk(labels, ready, raw, w, h, left, start, floor, scale, true);
                if (opening == null) continue;
                first = dyadPrefixInk(labels, ready, raw, w, h, left + before,
                        middle - left - before + .75f * scale, floor, scale, true);
                second = dyadPrefixInk(labels, ready, raw, w, h, middle - .75f * scale,
                        left + after - middle + .75f * scale, floor, scale, true);
                if (first != null && second != null) break;
            }
            if (opening == null || first == null || second == null || second.upper.x - first.upper.x < 1.3f * g
                    || Math.abs(first.upper.y - second.upper.y) > .5f * g
                    || Math.abs(first.upper.y - opening.upper.y) > .6f * g) continue;
            int matched = 0;
            for (var r : prior) {
                float x = left + r.positionInMeasure() * span;
                int bit = Math.abs(x - first.upper.x) <= .48f * g ? 1
                        : Math.abs(x - second.upper.x) <= .48f * g ? 2
                        : Math.abs(x - opening.upper.x) <= .48f * g ? 4 : 0;
                if (bit == 0 || (matched & bit) != 0 || r.kind() != ScoreRestEvent.Kind.LITERAL
                        || r.staffCount() != 1 || r.durationBeats() != .25 && r.durationBeats() != .5
                        && r.durationBeats() != 1 && !(r.durationBeats() == 4 && r.pageHeight()*h < .5f*g)) valid = false;
                matched |= bit;
            }
            if (!valid || (matched & 3) == 0) continue;
            if (result == null) result = new ArrayList<>(rests);
            result.removeAll(prior);
            for (var glyph : List.of(opening, first, second))
                result.add(new ScoreRestEvent(m, (glyph.upper.x - left) / span,
                        (glyph.top + glyph.bottom) / (2f * h), (glyph.bottom - glyph.top + 1f) / h, 0, 1, .25));
        }
        if (result == null) return rests;
        result.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return List.copyOf(result);
    }

    static List<ScoreRestEvent> recoverCompactBeamRests(
            List<ScoreRestEvent> rests, List<ScoreNoteEvent> notes, List<MeasureRegion> bars,
            List<SixteenthRestDetector.Staff> staffs, byte[] labels, byte[] prepared,
            byte[] original, int width, int height) {
        if (original == null || prepared == original || original.length != (long) width * height
                || prepared.length != original.length || labels.length != original.length) return rests;
        rests = completeRepeatedRests(rests, notes, bars, labels, prepared, original, width, height);
        rests = confirmRepeatedSixteenths(rests, bars, staffs, labels, prepared, original, width, height);
        var notesByBar = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var note : notes)
            if (note.staffIndex() == 0 && note.staffCount() == 2
                    && note.measureIndex() >= 0 && note.measureIndex() < bars.size())
                notesByBar.computeIfAbsent(note.measureIndex(), key -> new ArrayList<>()).add(note);
        List<ScoreRestEvent> result = null;
        for (var entry : notesByBar.entrySet()) {
            int measure = entry.getKey();
            var bar = bars.get(measure);
            float left = bar.left() * width, span = (bar.right() - bar.left()) * width;
            var attacks = entry.getValue();
            attacks.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            for (int i = 1; i < attacks.size(); i++) {
                var a = attacks.get(i - 1);
                var b = attacks.get(i);
                if (a.staffStep() != b.staffStep() || !compactBeamEndpoints(a, b)) continue;
                float x1 = left + a.positionInMeasure() * span, x2 = left + b.positionInMeasure() * span;
                float y1 = a.pageY() * height, y2 = b.pageY() * height;
                float middle = (x1 + x2) / 2;
                for (var staff : staffs) {
                    if (staff.index() != 0 || staff.count() != 2) continue;
                    float[] frame = staff.pitchTrack() == null ? null : staff.pitchTrack().at(middle);
                    float bottom = frame == null ? staff.bottom() : frame[0];
                    float gap = frame == null ? staff.gap() : frame[1];
                    if (!compactRestFrame(x1, y1, x2, y2, a.staffStep(), bottom, gap)) continue;
                    if (rests.stream().anyMatch(rest -> rest.measureIndex() == measure && rest.staffIndex() == 0
                            && rest.positionInMeasure() > a.positionInMeasure()
                            && rest.positionInMeasure() < b.positionInMeasure())) break;
                    var glyph = compactRestBetweenBeamEndpoints(
                            labels, prepared, original, width, height, x1, y1, x2, y2, a.staffStep(), bottom, gap);
                    if (glyph == null) break;
                    if (result == null) result = new ArrayList<>(rests);
                    float x = (glyph.upper().x() + glyph.lower().x()) / 2;
                    result.add(new ScoreRestEvent(measure, (x - left) / span,
                            (glyph.top() + glyph.bottom()) / (2f * height),
                            (glyph.bottom() - glyph.top() + 1f) / height, 0, 2, .25));
                    break;
                }
            }
        }
        if (result == null) return rests;
        result.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return List.copyOf(result);
    }

    static boolean compactBeamEndpoints(ScoreNoteEvent a, ScoreNoteEvent b) {
        return a.beamCount() == 2 && b.beamCount() == 2 && !a.crossStaffBeam() && !b.crossStaffBeam()
                && a.stemDirection() <= 0 && b.stemDirection() <= 0
                && a.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && b.visualSize() == ScoreNoteEvent.VisualSize.FULL;
    }

    private static boolean compactRestFrame(
            float x1, float y1, float x2, float y2, int step, float bottom, float gap) {
        return gap >= 12 && gap <= 28 && x2 - x1 >= 3.1f * gap && x2 - x1 <= 4.1f * gap
                && Math.abs(y1 - y2) <= .32f * gap
                && Math.abs((y1 + y2) / 2 - (bottom - step * gap / 2)) <= .50f * gap;
    }

    static Glyph compactRestBetweenBeamEndpoints(
            byte[] labels, byte[] prepared, byte[] original, int width, int height,
            float x1, float y1, float x2, float y2, int step, float bottom, float gap) {
        if (!compactRestFrame(x1, y1, x2, y2, step, bottom, gap)) return null;
        float middle = (x1 + x2) / 2;
        var glyph = compactTwoBulbRest(labels, prepared, original, width, height,
                Math.round(middle - .93f * gap), Math.round(middle + .77f * gap),
                bottom - 1.65f * gap, gap, Math.round(x2 - .65f * gap));
        if (glyph == null || glyph.bottom() < y1 + 1.4f * gap || glyph.bottom() > y1 + 2.3f * gap
                || !compactRestBeam(prepared, width, height, x1, x2, glyph.bottom(), gap)
                || !compactRestBeam(original, width, height, x1, x2, glyph.bottom(), gap)) return null;
        return glyph;
    }

    /** Thick, slightly sloped rails may touch in some columns but retain a pale separator. */
    private static boolean compactRestBeam(byte[] plane, int width, int height,
            float leftHead, float rightHead, int tail, float gap) {
        int from = Math.round(leftHead - .05f * gap), to = Math.round(rightHead - .78f * gap);
        float center = (from + to) / 2f;
        if (from < 0 || to >= width || tail < gap || tail + 3 * gap >= height || to <= from) return false;
        int columns = to - from + 1;
        for (float slope : new float[] {-.16f, -.08f, 0, .08f, .16f}) {
            for (float offset : new float[] {.58f, .73f, .88f}) {
                int paired = 0, divided = 0;
                for (int x = from; x <= to; x++) {
                    float phase = tail + offset * gap + (x - center) * slope;
                    int upper = plane[Math.round(phase) * width + x] & 255;
                    int lower = plane[Math.round(phase + .88f * gap) * width + x] & 255;
                    if (Math.max(upper, lower) >= 153) continue;
                    paired++;
                    int divider = plane[Math.round(phase + .46f * gap) * width + x] & 255;
                    if (divider - Math.max(upper, lower) >= 35) divided++;
                }
                if (paired >= .88f * columns && divided >= .48f * columns) return true;
            }
        }
        return false;
    }

    // A staff rule can hide both bulbs of an opening rest. Project the
    // local spacing from the first chord, then verify each lobe and the
    // descending shaft independently of the global staff mask.
    static List<ScoreRestEvent> recoverOpeningDyadRests(List<ScoreRestEvent> rests,
            List<ScoreNoteEvent> notes, List<MeasureRegion> bars, byte[] labels,
            byte[] prepared, byte[] original, int width, int height) {
        return recoverOpeningDyadRests(rests, notes, bars, labels, prepared, original, width, height, null);
    }

    static List<ScoreRestEvent> recoverOpeningDyadRests(List<ScoreRestEvent> rests,
            List<ScoreNoteEvent> notes, List<MeasureRegion> bars, byte[] labels,
            byte[] prepared, byte[] original, int width, int height,
            Map<ScoreNoteEvent, ScoreNoteEvent> repaired) {
        return recoverOpeningDyadRests(rests, notes, bars, labels, prepared, original, width, height, repaired, null);
    }

    static List<ScoreRestEvent> recoverOpeningDyadRests(List<ScoreRestEvent> rests,
            List<ScoreNoteEvent> notes, List<MeasureRegion> bars, byte[] labels,
            byte[] prepared, byte[] original, int width, int height,
            Map<ScoreNoteEvent, ScoreNoteEvent> repaired, AliasRelease release) {
        if (labels == null || prepared == null || original == null || prepared == original
                || labels.length != (long) width * height || prepared.length != labels.length
                || original.length != labels.length) return rests;
        var occupied = new HashSet<Integer>();
        var proposals = new HashMap<Integer, ScoreRestEvent>();
        for (var r : rests) {
            if (r.staffCount() != 1 || r.staffIndex() != 0 || r.durationBeats() != .5 && r.durationBeats() != 1
                    || proposals.putIfAbsent(r.measureIndex(), r) != null) occupied.add(r.measureIndex());
        }
        var groups = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var n : notes) {
            int i = n.measureIndex();
            if (i < 0 || i >= bars.size() || occupied.contains(i)) continue;
            if (n.staffCount() != 1 || n.staffIndex() != 0 || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.tupletDivisor() != 1 || (n.articulations() & NoteOrnament.GRACE) != 0) {
                occupied.add(i);
                continue;
            }
            groups.computeIfAbsent(i, ignored -> new ArrayList<>()).add(n);
        }
        List<ScoreRestEvent> result = null;
        for (var e : groups.entrySet()) {
            int i = e.getKey();
            var v = e.getValue();
            if (occupied.contains(i) || v.size() < 4 || v.size() > 32) continue;
            v.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            // One of the two rest bulbs or the short flag on the first
            // shaft can own a head mask. Keep it until all ink checks pass.
            ScoreNoteEvent alias = null;
            if (release != null && repaired != null && !proposals.containsKey(i)
                    && v.size()>=7 && v.size()%2==1) {
                var prefix = maskedPrefix(v, bars.get(i), labels, prepared, original, width, height, release);
                if (prefix != null) {
                    if (result == null) result = new ArrayList<>(rests);
                    result.add(prefix);
                    continue;
                }
                if (v.size()<9) continue;
                int slot = v.get(0).staffStep()>v.get(1).staffStep()+2
                        && v.get(0).staffStep()>v.get(2).staffStep()+2 ? 0 : 2;
                var n=v.get(slot);
                if (n.stemDirection()==0 && n.articulations()==0 && n.boundaryTies()==0
                        && !n.tiedFromPrevious() && (n.augmentationDots()==0 || slot==0 && n.augmentationDots()==1)
                        && n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && n.beamCount()==(slot==0 ? 0:2)) alias=v.remove(slot);
            }
            var a = v.get(0);
            var b = v.get(1);
            var priorRest = proposals.get(i);
            int delta = b.staffStep() - a.staffStep();
            if (Math.abs(delta) < 2 || Math.abs(delta) > 6) continue;
            float gap = 2 * (a.pageY() - b.pageY()) * height / delta;
            var bar = bars.get(i);
            float left = bar.left() * width, span = (bar.right() - bar.left()) * width;
            if (alias == null && a.beamCount() == 2 && b.beamCount() == 2
                    && v.get(2).beamCount() == 1 && v.get(3).beamCount() == 1) {
                var raised = raisedPrefix(v, priorRest, labels, prepared, original, width, height, left, span, gap);
                if (raised != null) {
                    if (result == null) result = new ArrayList<>(rests);
                    if (priorRest != null) result.remove(priorRest);
                    result.add(raised);
                    continue;
                }
            }
            boolean rowStart = i > 0 && bar.left() < bars.get(i - 1).left() && bar.top() > bars.get(i - 1).top();
            if (alias == null && v.size() == 6) {
                var entrance = hookedEntrance(v, priorRest, bar, rowStart, labels, prepared, original, width, height);
                if (entrance != null) {
                    if (result == null) result = new ArrayList<>(rests);
                    if (priorRest != null) result.remove(priorRest);
                    result.add(entrance);
                    continue;
                }
            }
            boolean repeated = alias == null && repeatedColumns(v, span, gap)
                    && (priorRest == null || priorRest.kind() == ScoreRestEvent.Kind.LITERAL
                    && priorRest.positionInMeasure() < a.positionInMeasure());
            boolean hook = !repeated && priorRest != null && priorRest.durationBeats() == 1;
            boolean shortRest = priorRest != null && rowStart && priorRest.durationBeats()==.5
                    && priorRest.kind()==ScoreRestEvent.Kind.LITERAL && priorRest.positionInMeasure()<a.positionInMeasure()
                    && a.beamCount()==2 && b.beamCount()==2 && v.get(2).beamCount()==1 && v.get(3).beamCount()==1;
            boolean split = (priorRest == null || shortRest) && repaired != null
                    && splitOpeningPair(v, alias != null, shortRest);
            if (alias != null && !split) continue;
            if (hook && (repaired == null || a.beamCount() != 1 || b.beamCount() != 1 || a.stemDirection() < 0
                    || b.stemDirection() < 0 || NoteOrnament.tremoloBeams(a.articulations()) != 2
                    || NoteOrnament.tremoloBeams(b.articulations()) != 2 || v.get(2).beamCount() != 1
                    || v.get(2).stemDirection() < 0)) continue;

            if (a.tiedFromPrevious() || b.tiedFromPrevious()
                    || !hook && !split && (a.beamCount() != 2 || b.beamCount() != 2) || a.augmentationDots() != 0
                    || b.augmentationDots() != 0) continue;
            float start = a.positionInMeasure() * span;
            if (alias != null) {
                if (!(gap >= 9 && gap <= 26)) continue;
                float separation = Math.abs(a.pageY()-b.pageY())*height;
                boolean sameHeight = true;
                for (int j=2; j<v.size(); j+=2)
                    if (Math.abs(Math.abs(v.get(j).pageY()-v.get(j+1).pageY())*height-separation)>.24f*gap)
                        sameHeight=false;
                if (!sameHeight) continue;
                float x = left + span * (a.pageY() < b.pageY() ? a : b).positionInMeasure();
                float next = left + span*v.get(2).positionInMeasure();
                float top = Math.min(a.pageY(), b.pageY())*height;
                float local = gap;
                for (int attempt=0; attempt<3; attempt++) {
                    float candidate = gap*(attempt==0 ? 1 : attempt==1 ? .95f : 1.05f);
                    if (ruledOpeningHook(prepared,original,width,height,x,next,top,candidate)
                            && dyadPrefixInk(labels,prepared,original,width,height,left,start,
                            a.pageY()*height+a.staffStep()*candidate*.5f,candidate,false,alias.beamCount()==0)!=null) {
                        local = candidate;
                        break;
                    }
                }
                gap = local;
            }
            // A new system's estimated clef margin can bisect the opening rest.
            // Only extend past it when the first short hook is visible too.
            boolean atMargin = rowStart && repeated && priorRest == null && start < 2 * gap
                    && start >= 1.45f * gap && ruledOpeningHook(prepared, original, width, height,
                    left + span * (a.pageY() < b.pageY() ? a : b).positionInMeasure(),
                    left + span * v.get(2).positionInMeasure(), Math.min(a.pageY(), b.pageY()) * height, gap);
            if (!(gap >= 8 && gap <= 28 && (atMargin || start >= 2 * gap) && start <= 4 * gap)
                    || (b.positionInMeasure() - a.positionInMeasure()) * span > (split || repeated ? .37f : .22f) * gap
                    || (v.get(2).positionInMeasure() - a.positionInMeasure()) * span < gap) continue;
            // The proposed rest must complete a whole number of beats with
            // one consistent duration per column. Do not guess across voices.
            double beats = .25, prior = -1;
            // When a rest bulb is clipped and a lower head misses the
            // second beam, recheck all three marks at one shared scale.
            Glyph confirmed = null;
            if (split && shortRest) {
                float x = left + span*(a.pageY() < b.pageY() ? a : b).positionInMeasure();
                float next = left + span*v.get(2).positionInMeasure();
                float top = Math.min(a.pageY(),b.pageY())*height;

                for (int attempt=0; attempt<3; attempt++) {
                    float local = gap*(1-.05f*attempt);
                    if (!(ruledOpeningHook(prepared,original,width,height,x,next,top,local)
                            || openingHook(labels,prepared,original,width,height,x,next,top,local))
                            || !doubleRun(v,prepared,original,width,height,left,span,local)) continue;
                    confirmed=dyadPrefixInk(labels,prepared,original,width,height,left,start,
                            top+Math.max(a.staffStep(),b.staffStep())*local*.5f,local,true,false,true);
                    if (confirmed==null) continue;
                    gap=local;

                    break;
                }
                if (confirmed==null) continue;
            } else if (split && !doubleRun(v,prepared,original,width,height,left,span,gap)) continue;
            float last = -Float.MAX_VALUE;
            for (var n : v) {
                double duration = (hook || split) && (n == a || n == b) ? .25
                        : split ? (n == v.get(2) || n == v.get(3) ? .5 : .25) : ScoreNoteTiming.writtenDurationBeats(n);
                if ((n.positionInMeasure() - last) * span <= (split || repeated ? .37f : .25f) * gap) {
                    if (duration != prior) { beats = Double.NaN; break; }
                } else {
                    beats += duration;
                    prior = duration;
                    last = n.positionInMeasure();
                }
            }
            if (!Double.isFinite(beats) || beats != Math.rint(beats)) continue;
            if (repeated && rowStart && priorRest != null && priorRest.durationBeats() == .5)
                repeated = openingHook(labels, prepared, original, width, height,
                        left + span * (a.pageY() < b.pageY() ? a : b).positionInMeasure(),
                        left + span * v.get(2).positionInMeasure(), Math.min(a.pageY(), b.pageY()) * height, gap);
            boolean clipped = split && shortRest || priorRest != null && priorRest.durationBeats()==.5
                    && priorRest.kind()==ScoreRestEvent.Kind.LITERAL && priorRest.positionInMeasure()<a.positionInMeasure()
                    && rowStart
                    && v.size()>=8 && a.beamCount()==2 && b.beamCount()==2
                    && v.get(2).beamCount()==1 && v.get(3).beamCount()==1
                    && ruledOpeningHook(prepared,original,width,height,
                            left + span*(a.pageY() < b.pageY() ? a:b).positionInMeasure(),
                            left + span*v.get(2).positionInMeasure(),Math.min(a.pageY(),b.pageY())*height,gap);
            if (!repeated && !clipped && priorRest != null && (priorRest.positionInMeasure() >= a.positionInMeasure()
                    || v.stream().skip(2).noneMatch(n -> NoteOrnament.tremoloBeams(n.articulations()) == 2))) continue;
            float floor = a.pageY() * height + a.staffStep() * gap * .5f;
            float margin = atMargin ? gap : 0;
            var glyph = confirmed != null ? confirmed : dyadPrefixInk(labels, prepared, original, width, height, left - margin, start + margin,
                    floor, gap, priorRest != null, alias != null && alias.beamCount()==0);
            if (glyph == null && repeated && !atMargin) {
                // A flat-like bulb can share the key mask. Require both bulbs,
                // the descending stroke and clear paper in both rasters.
                for (int attempt = 0; attempt < 3 && glyph == null; attempt++) {
                    float local = gap * (attempt == 0 ? 1 : attempt == 1 ? .95f : 1.05f);
                    glyph = dyadPrefixInk(labels, prepared, original, width, height, left, start,
                            a.pageY() * height + a.staffStep() * local * .5f, local, true, false, true);
                }
            }
            if (glyph == null) continue;
            if (priorRest != null) {
                float previousX = left + priorRest.positionInMeasure() * span;
                float previousY = priorRest.pageY() * height;
                if (Math.abs(previousX - (glyph.left() + glyph.right()) * .5f) > .42f * gap
                        || previousY < glyph.top() || previousY > glyph.bottom()) continue;
            }
            if (split) {
                float x = left + span * (a.pageY() < b.pageY() ? a : b).positionInMeasure();
                if (!shortRest && !ruledOpeningHook(prepared, original, width, height, x,
                        left + span*v.get(2).positionInMeasure(), Math.min(a.pageY(), b.pageY())*height, gap))
                    continue;
                if (alias != null) {
                    float dx = left + span*alias.positionInMeasure();
                    float y = alias.pageY()*height;
                    float top = Math.min(a.pageY(), b.pageY())*height;
                    boolean owns = alias.beamCount()==0
                            ? Math.abs(dx-glyph.lower().x())<.35f*gap && Math.abs(y-glyph.lower().y())<.35f*gap
                            : dx-x>.65f*gap && dx-x<1.45f*gap && top-y>1.75f*gap && top-y<2.95f*gap;
                    if (!owns || !release.claim(alias,gap)) continue;
                }
                for (int j=0; j<v.size(); j++) {
                    var n=v.get(j);
                    repaired.put(n,n.withBeamAndStem(j==2 || j==3 ? 1 : 2,1,0));
                }
            }
            if (hook) {
                if (!openingHook(labels, prepared, original, width, height, left + start,
                        left + span * v.get(2).positionInMeasure(), Math.min(a.pageY(), b.pageY()) * height, gap))
                    continue;
                for (var n : List.of(a, b)) {
                    repaired.put(n, n.withBeamAndStem(2, 1, 0)
                            .withArticulations(NoteOrnament.withTremolo(n.articulations(), 0)));
                }
            }
            if (result == null) result = new ArrayList<>(rests);
            if (priorRest != null) result.remove(priorRest);
            result.add(new ScoreRestEvent(i, Math.max(0, (glyph.left() + glyph.right()) * .5f - left) / span,
                    (glyph.top() + glyph.bottom()) * .5f / height,
                    (glyph.bottom() - glyph.top() + 1f) / height, 0, 1, .25));
        }
        if (result == null) return rests;
        result.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return List.copyOf(result);
    }

    // A proved single hook can arrive after the initial two-beam estimate
    // excluded a raised rest. Measure both stem positions from the upper
    // heads, even when the lower member of a tilted chord sorts first.
    static ScoreRestEvent verifiedDyadLead(List<ScoreNoteEvent> notes, MeasureRegion bar,
            byte[] labels, byte[] prepared, byte[] raw, int w, int h, float gap) {
        if (labels == null || labels.length != prepared.length || !(gap >= 9 && gap <= 26)) return null;
        var order = new ArrayList<>(notes);
        for (int i = 0; i < 4; i++)
            order.set(i, notes.get(i).withBeamAndStem(i < 2 ? 2 : 1, 1, 0));
        if (order.get(2).pageY() > order.get(3).pageY()) java.util.Collections.swap(order, 2, 3);
        var lead = hookedEntrance(order, null, bar, false, labels, prepared, raw, w, h);
        float left = bar.left() * w, span = (bar.right() - bar.left()) * w;
        if (lead == null) lead = raisedPrefix(order, null, labels, prepared, raw, w, h, left, span, gap);
        if (lead != null) return lead;

        // After the hook and shafts have been proved, a preceding sharp
        // can explain both rest bulbs sharing its key mask. Require the
        // complete slanted rest clear of the accidental and the notehead.
        var top = order.get(0).pageY() < order.get(1).pageY() ? order.get(0) : order.get(1);
        float attack = top.positionInMeasure() * span;
        if (top.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP || attack < 3.5f*gap
                || attack > 5*gap || top.tiedFromPrevious() || top.boundaryTies() != 0) return null;
        float floor = top.pageY()*h + top.staffStep()*.5f*gap;
        var glyph = dyadPrefixInk(labels, prepared, raw, w, h, left, attack, floor, gap, true, false, true);
        if (glyph == null || glyph.right() > left+attack-1.35f*gap) return null;
        return new ScoreRestEvent(top.measureIndex(), (glyph.upper().x()-left)/span,
                (glyph.top()+glyph.bottom())*.5f/h, (glyph.bottom()-glyph.top()+1f)/h, 0, 1, .25);
    }

    // A later stroke can still be assigned to the wrong chord, so confirm
    // this entrance independently of the closing duration. Use the upper
    // head's printed rule when the pitch interval gives an impossible gap.
    private static ScoreRestEvent hookedEntrance(List<ScoreNoteEvent> notes, ScoreRestEvent prior,
            MeasureRegion bar, boolean rowStart, byte[] labels, byte[] ready, byte[] raw, int w, int h) {
        var a = notes.get(0);
        var b = notes.get(1);
        var u = a.pageY() < b.pageY() ? a : b;
        float left = bar.left() * w, span = (bar.right() - bar.left()) * w;
        float x = left + u.positionInMeasure() * span, y = u.pageY() * h;
        float next = left + notes.get(2).positionInMeasure() * span;
        float estimate = (bar.bottom() - bar.top()) * h / 8.3f;
        if (!(estimate >= 8 && estimate <= 28 && x - left >= 1.4f * estimate && x - left <= 5.5f * estimate
                && next - x >= 1.9f * estimate && next - x <= 4.3f * estimate)
                || (notes.get(4).positionInMeasure() - notes.get(3).positionInMeasure()) * span < estimate
                || (notes.get(5).positionInMeasure() - notes.get(4).positionInMeasure()) * span > .4f * estimate
                || u.staffStep() < -2 || u.staffStep() > 4
                || prior != null && (prior.kind() != ScoreRestEvent.Kind.LITERAL
                || prior.positionInMeasure() >= a.positionInMeasure())) return null;
        for (int j = 0; j < 4; j++) {
            var n = notes.get(j);
            if (n.stemDirection() < 0 || n.tiedFromPrevious() || n.augmentationDots() != 0
                    || n.beamCount() < (j < 2 ? 2 : 1) || n.beamCount() > 2
                    || Math.abs(n.positionInMeasure() - notes.get(j ^ 1).positionInMeasure()) * span > .35f * estimate)
                return null;
        }
        int interval = Math.abs(a.staffStep() - b.staffStep());
        float measured = 2 * Math.abs(a.pageY() - b.pageY()) * h / interval;
        float floor = y + u.staffStep() * .5f * estimate;
        var p = PrintedDirectionStaff.printedRules(ready, w, h, x, floor, estimate);
        var q = PrintedDirectionStaff.printedRules(raw, w, h, x, floor, estimate);
        float g;
        if (p != null && q != null && Math.abs(p[0] - q[0]) <= .18f * estimate
                && Math.abs(p[1] - q[1]) <= .07f * estimate) {
            g = p[1];
            floor = p[0];
        } else {
            if (u.staffStep() != Math.max(a.staffStep(), b.staffStep())
                    || !(measured >= .78f * estimate && measured <= 1.22f * estimate)) return null;
            g = measured;
            floor = y + u.staffStep() * .5f * g;
        }
        if (!(g >= 9 && g <= 26)) return null;
        boolean clipped = rowStart && x - left < 2.55f * g;
        float begin = clipped ? left - 2 * g : left;
        var glyph = dyadPrefixInk(labels, ready, raw, w, h, begin, x - begin, floor, g, clipped, false, clipped);
        if (glyph == null || glyph.right() >= x - .45f * g || prior != null
                && Math.abs(left + prior.positionInMeasure() * span - glyph.upper().x()) > .5f * g) return null;
        if (!ruledOpeningHook(ready, raw, w, h, x, next, y, g, false, clipped)) {
            float lean = (x - left - (u == a ? b : a).positionInMeasure() * span)
                    / (Math.abs(a.pageY() - b.pageY()) * h);
            if (Math.abs(lean) < .03f) {
                var upper = notes.get(2).pageY() < notes.get(3).pageY() ? notes.get(2) : notes.get(3);
                if (upper.staffStep() != u.staffStep()) return null;
                lean = (y - upper.pageY() * h) / (next - x);
            }
            if (!(Math.abs(lean) <= .18f) || !ruledOpeningHook(ready, raw, w, h, x + 2.5f * lean * g, next, y, g))
                return null;
        }
        return new ScoreRestEvent(u.measureIndex(), Math.max(0, glyph.upper().x() - left) / span,
                (glyph.top() + glyph.bottom()) * .5f / h, (glyph.bottom() - glyph.top() + 1f) / h, 0, 1, .25);
    }

    // The first beat can be read before the closing voices resolve. The
    // two-bulb rest, first short hook and following eighth must all agree.
    private static ScoreRestEvent raisedPrefix(List<ScoreNoteEvent> v, ScoreRestEvent priorRest,
            byte[] labels, byte[] prepared, byte[] original, int width, int height,
            float left, float span, float gap) {
        var a = v.get(0);
        var b = v.get(1);
        float attack = a.positionInMeasure() * span;
        if (!(gap >= 9 && gap <= 26 && attack >= 2 * gap && attack <= 4 * gap)
                // Stem assignment can still be pending. The ruled hook below proves its direction.
                || a.stemDirection() < 0 || b.stemDirection() < 0 || a.tiedFromPrevious() || b.tiedFromPrevious()
                || a.augmentationDots() != 0 || b.augmentationDots() != 0
                || v.get(2).augmentationDots() != 0 || v.get(3).augmentationDots() != 0
                || (b.positionInMeasure() - a.positionInMeasure()) * span > .22f * gap
                || (v.get(3).positionInMeasure() - v.get(2).positionInMeasure()) * span > .22f * gap
                || priorRest != null && (priorRest.kind() != ScoreRestEvent.Kind.LITERAL
                        || priorRest.positionInMeasure() >= a.positionInMeasure())) return null;
        float x = left + attack, next = left + span * v.get(2).positionInMeasure();
        float top = Math.min(a.pageY(), b.pageY()) * height;
        float floor = a.pageY() * height + a.staffStep() * gap * .5f;
        if (floor < 4.5f * gap || !ruledOpeningHook(prepared, original, width, height, x, next, top, gap)
                && (priorRest == null || priorRest.durationBeats() != .5
                    || !ruledOpeningHook(prepared, original, width, height, x, next, top, gap, true)))
            return null;
        var glyph = dyadPrefixInk(labels, prepared, original, width, height, left, attack, floor,
                gap, false, false, false, true);
        if (glyph == null || priorRest != null
                && (Math.abs(left + priorRest.positionInMeasure() * span - glyph.upper().x()) >= .45f * gap
                || priorRest.pageY() * height < glyph.top() || priorRest.pageY() * height > glyph.bottom())) return null;
        return new ScoreRestEvent(a.measureIndex(), (glyph.upper().x() - left) / span,
                (glyph.top() + glyph.bottom()) * .5f / height,
                (glyph.bottom() - glyph.top() + 1f) / height, 0, 1, .25);
    }

    // A short secondary beam on the first stem can touch a rule. Require
    // ink continuing to the next stem above it and blank paper on both
    // sides of the hook. A genuine stem-crossing stroke has no such gap.
    static boolean openingHook(byte[] labels, byte[] prepared, byte[] original,
            int width, int height, float x, float next, float top, float gap) {
        if (gap < 8 || gap > 28 || next - x < 1.65f * gap || next - x > 4 * gap
                || x < gap || next + gap >= width || top < gap * 5 || top >= height) return false;
        for (int stem = Math.round(x + gap * .4f); stem <= Math.round(x + gap * .7f); stem++) {
            for (int row = Math.round(top - gap * 3); row <= Math.round(top - gap * 1.5f); row++) {
                int rail = 0, hook = 0;
                for (int y = row - Math.round(gap * 1.25f); y <= row - Math.round(gap * .6f); y++) {
                    int n = 0, count = 0;
                    for (int col = stem + 1; col < next; col++) {
                        int i = y * width + col;
                        if (labels[i] == OmrMeasurePostProcessor.SYMBOL
                                && (prepared[i] & 255) < 110 && (original[i] & 255) < 120) n++;
                        count++;
                    }
                    if (n >= count * .8f) rail++;
                }
                if (rail < .27f * gap) continue;
                for (int y = row; y <= row + Math.round(.5f * gap); y++) {
                    int i = y * width + stem;
                    int left = i - Math.round(gap * .5f), right = i + Math.round(gap * 1.1f);
                    if ((prepared[left] & 255) < 155 || (original[left] & 255) < 135
                            || (prepared[right] & 255) < 155 || (original[right] & 255) < 135) continue;
                    int end = i + Math.round(gap * .46f);
                    while (i <= end && labels[i] == OmrMeasurePostProcessor.SYMBOL
                            && (prepared[i] & 255) < 115 && (original[i] & 255) < 125) i++;
                    if (i > end) hook++;
                }
                if (hook >= gap * .25f) return true;
            }
        }
        return false;
    }
    static Glyph dyadPrefixInk(byte[] labels, byte[] prepared, byte[] original, int width,
            int height, float left, float start, float floor, float gap, boolean recheck) {
        return dyadPrefixInk(labels, prepared, original, width, height, left, start, floor, gap, recheck, false);
    }

    interface AliasRelease { boolean claim(ScoreNoteEvent note, float gap); }

    private static Glyph dyadPrefixInk(byte[] labels, byte[] prepared, byte[] original, int width,
            int height, float left, float start, float floor, float gap, boolean recheck, boolean lowerMask) {
        return dyadPrefixInk(labels, prepared, original, width, height, left, start,
                floor, gap, recheck, lowerMask, false);
    }

    private static Glyph dyadPrefixInk(byte[] labels, byte[] prepared, byte[] original, int width,
            int height, float left, float start, float floor, float gap, boolean recheck,
            boolean lowerMask, boolean upperKeyMask) {
        return dyadPrefixInk(labels, prepared, original, width, height, left, start, floor, gap,
                recheck, lowerMask, upperKeyMask, false);
    }

    private static Glyph dyadPrefixInk(byte[] labels, byte[] prepared, byte[] original, int width,
            int height, float left, float start, float floor, float gap, boolean recheck,
            boolean lowerMask, boolean upperKeyMask, boolean raised) {
        if (left < gap || left + start + gap >= width || floor - gap * 4 < 0 || floor >= height)
            return null;
        int radius = Math.round(.16f * gap), flank = Math.round(.5f * gap);
        int low = Math.round(left + .85f * gap), high = Math.round(left + start - .95f * gap);
        int best = 0, bx = -1, by = -1;
        for (int x = low; x < high; x++) {
            for (int y = Math.round(floor - (raised ? 4.08f : 3.45f) * gap);
                    y <= Math.round(floor - (raised ? 3.48f : 2.48f) * gap); y++) {
                int a = pairedBulb(labels, prepared, original, width, x, y, radius, upperKeyMask, upperKeyMask && lowerMask);
                if (a == 0) continue;
                int b = pairedBulb(labels, prepared, original, width, x - flank, y + Math.round(gap), radius, recheck, lowerMask);
                if (b == 0) continue;
                int shaft = 0, tail = 0, paper = 0, outer = 0;
                for (int t = Math.round(.2f * gap); t < Math.round(2.2f * gap); t++) {
                    int center = Math.round(x + .88f * gap - .58f * t);
                    int at = (y + t) * width + center;
                    for (int k = at - 2; k <= at + 2; k++) {
                        if ((prepared[k] & 255) >= 120 || (original[k] & 255) >= 125
                                || labels[k] == 0 || labels[k] == OmrMeasurePostProcessor.STAFF
                                || labels[k] == OmrMeasurePostProcessor.NOTEHEAD) continue;
                        shaft++;
                        if (t >= 1.45f * gap) tail++;
                        break;
                    }
                    if (raised && t > .65f * gap) {
                        int edge = at + flank;
                        if ((prepared[edge] & 255) > 158 && (original[edge] & 255) > 125) outer++;
                    }
                    if (t > .36f * gap && t < .7f * gap || t > 1.36f * gap && t < 1.72f * gap) {
                        int flankAt = at - Math.round(.53f * gap);
                        if ((prepared[flankAt] & 255) > 158 && (original[flankAt] & 255) > 125) paper++;
                    }
                }
                int score = a + b + shaft + tail + paper;
                // The raised bulb crosses the inner paper probe. Require
                // extra shaft and exposed outer paper before relaxing that probe.
                boolean contour = raised ? shaft >= gap * 1.8f && outer >= gap * .78f && paper >= gap * .2f
                        : shaft >= gap * 1.5f && paper >= gap * .36f;
                if (contour && tail >= gap * .48f && score > best) {
                    best = score;
                    bx = x;
                    by = y;
                }
            }
        }
        if (best == 0) return null;
        return new Glyph(Math.round(bx - .82f * gap), Math.round(by - .33f * gap),
                Math.round(bx + .88f * gap), Math.round(by + 2.32f * gap),
                new Core(bx, by), new Core(bx - flank, by + gap));
    }

    private static int pairedBulb(byte[] labels, byte[] prepared, byte[] original,
            int width, int x, int y, int radius, boolean allowKeyMask, boolean lowerMask) {
        int ink = 0, marked = 0;
        for (int i = y - radius; i <= y + radius; i++)
            for (int j = x - radius; j <= x + radius; j++) {
                int k = i * width + j;
                if ((prepared[k] & 255) < 120 && (original[k] & 255) < 125) ink++;
                if (labels[k] == OmrMeasurePostProcessor.STEM_OR_REST
                        || labels[k] == OmrMeasurePostProcessor.SYMBOL
                        || allowKeyMask && labels[k] == OmrMeasurePostProcessor.CLEF_OR_KEY) marked++;
                if (labels[k] == OmrMeasurePostProcessor.NOTEHEAD) {
                    if (!lowerMask) return 0;
                    marked++;
                }
            }
        int count = (2 * radius + 1) * (2 * radius + 1);
        return ink >= count * .78f && marked >= count * .5f ? ink + marked : 0;
    }

    /** Recover a sixteenth rest close to the barline, before a distant double-beamed attack. */
    static List<ScoreRestEvent> recoverBarlineSixteenths(
            List<ScoreRestEvent> rests, List<ScoreNoteEvent> notes, List<MeasureRegion> bars,
            byte[] prepared, byte[] original, int width, int height) {
        if (prepared == null || original == null || prepared.length != (long) width * height
                || original.length != prepared.length) return rests;
        var upperByBar = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var note : notes)
            if (note.staffIndex() == 0 && note.staffCount() == 2
                    && note.measureIndex() > 0 && note.measureIndex() < bars.size())
                upperByBar.computeIfAbsent(note.measureIndex(), key -> new ArrayList<>()).add(note);
        List<ScoreRestEvent> result = null;
        for (var entry : upperByBar.entrySet()) {
            int measure = entry.getKey();
            var upper = entry.getValue();
            if (upper.size() < 2) continue;
            upper.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            var first = upper.get(0);
            var second = upper.get(1);
            // A below-staff fast-lane note can share the second attack's column.
            if (second.staffStep() < 0 && second.beamCount() >= 3 && upper.size() > 2
                    && upper.get(2).positionInMeasure() - second.positionInMeasure() <= .013f)
                second = upper.get(2);
            int steps = second.staffStep() - first.staffStep();
            if (!doubleBeamNote(first) || !doubleBeamNote(second)
                    || first.augmentationDots() != 0 || second.augmentationDots() != 0
                    || first.tiedFromPrevious() || second.tiedFromPrevious() || steps < 3 || steps > 6
                    || first.clefBottomDiatonic() != second.clefBottomDiatonic()) continue;
            float gap = (first.pageY() - second.pageY()) * height * 2 / steps;
            if (!(gap >= 12 && gap <= 26)) continue;
            var bar = bars.get(measure);
            float left = bar.left() * width, span = (bar.right() - bar.left()) * width;
            float firstX = left + first.positionInMeasure() * span;
            float secondX = left + second.positionInMeasure() * span;
            float firstY = first.pageY() * height, secondY = second.pageY() * height;
            if (firstX - left < 3.6f * gap || firstX - left > 6.1f * gap
                    || secondX - firstX < 2.5f * gap || secondX - firstX > 4.5f * gap) continue;
            var openingRests = rests.stream().filter(rest -> rest.measureIndex() == measure
                    && rest.staffCount() == 2 && rest.staffIndex() == 0
                    && rest.positionInMeasure() < first.positionInMeasure()).toList();
            if (openingRests.size() > 1 || !openingRests.isEmpty()
                    && (openingRests.get(0).kind() != ScoreRestEvent.Kind.LITERAL
                        || openingRests.get(0).durationBeats() != .125)) continue;
            var raw = barlineRest(original, width, height, left, firstY, gap);
            if (raw == null) continue;
            var clean = prepared == original ? raw : barlineRest(prepared, width, height, left, firstY, gap);
            if (clean == null || !sameBulb(raw.upper(), clean.upper(), gap)
                    || !sameBulb(raw.lower(), clean.lower(), gap)
                    || !attachedDoubleBeam(original, width, height, firstX, firstY, secondX, secondY, gap, 165)
                    || prepared != original
                        && !attachedDoubleBeam(prepared, width, height, firstX, firstY, secondX, secondY, gap, 165))
                continue;
            float position = ((raw.left() + raw.right()) * .5f - left) / span;
            int replacement = -1;
            if (!openingRests.isEmpty()) {
                var prior = openingRests.get(0);
                if (Math.abs(prior.positionInMeasure() - position) * span > .5f * gap
                        || Math.abs(prior.pageY() * height - (raw.top() + raw.bottom()) * .5f) > .6f * gap)
                    continue;
                replacement = rests.indexOf(prior);
            }
            var rest = new ScoreRestEvent(measure, position, (raw.top() + raw.bottom()) * .5f / height,
                    (raw.bottom() - raw.top() + 1f) / height, 0, 2, .25);
            if (result == null) result = new ArrayList<>(rests);
            if (replacement < 0) result.add(rest);
            else result.set(replacement, rest);
        }
        if (result == null) return rests;
        result.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return List.copyOf(result);
    }

    private static boolean doubleBeamNote(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.stemDirection() <= 0 && note.beamCount() == 2 && !note.crossStaffBeam()
                && note.tupletDivisor() == 1
                && (note.articulations() & NoteOrnament.GRACE) == 0;
    }

    /** Recheck a retained opening rest whose body sits close to the barline. */
    static boolean provesRetainedBarlineSixteenth(ScoreRestEvent rest, MeasureRegion bar,
            ScoreNoteEvent first, byte[] prepared, byte[] original, int width, int height, float gap) {
        float left = bar.left() * width, y = first.pageY() * height;
        var raw = barlineRest(original, width, height, left, y, gap);
        var clean = original == prepared ? raw : barlineRest(prepared, width, height, left, y, gap);
        if (raw == null || clean == null || !sameBulb(raw.upper(), clean.upper(), gap)
                || !sameBulb(raw.lower(), clean.lower(), gap)) return false;
        float x = left + rest.positionInMeasure() * (bar.right() - bar.left()) * width;
        return Math.abs(x - (raw.left() + raw.right()) * .5f) <= gap * .45f
                && Math.abs(rest.pageY() * height - (raw.top() + raw.bottom()) * .5f) <= gap * .50f;
    }


    private static Glyph barlineRest(byte[] ink, int width, int height, float left, float y, float gap) {
        var rest = openingRest(ink, width, height, Math.round(left + .40f * gap),
                Math.round(left + 1.45f * gap), y, gap, 1.28f);
        // The wider search excludes a dark divider fringe. Its tighter counterpart can
        // resolve a glyph closer to the divider without pairing it with nearby rule ink.
        if (rest == null) rest = openingRest(ink, width, height, Math.round(left + .10f * gap),
                Math.round(left + .95f * gap), y, gap, 1.28f);
        return rest != null && !dot(ink, width, height, rest, gap, new Budget(160_000), true) ? rest : null;
    }

    private static boolean attachedDoubleBeam(byte[] ink, int width, int height,
            float firstX, float firstY, float secondX, float secondY, float gap, int shaftCutoff) {
        var first = PairedTremoloInk.stem(ink, width, height, firstX, firstY, gap, -1, shaftCutoff);
        var second = PairedTremoloInk.stem(ink, width, height, secondX, secondY, gap, -1, shaftCutoff);
        return OpposedSixteenthVoice.doubleRails(ink, width, height, gap, -1,
                new PairedTremoloInk.Stem[] {first, second}, 0, 1, 2f, .65f, 150);
    }

    /** Reclassify undotted sixteenths once both rasters confirm a detached or beamed rest. */
    static List<ScoreRestEvent> refineClosingQuarterProposals(
            List<ScoreRestEvent> rests, List<ScoreNoteEvent> notes, List<MeasureRegion> bars,
            List<SixteenthRestDetector.Staff> staffs, byte[] prepared, byte[] original, int width, int height) {
        if (prepared == null || original == null || prepared.length != (long) width * height
                || original.length != prepared.length) return rests;
        List<ScoreRestEvent> result = null;
        for (int i = 0; i < rests.size(); i++) {
            var rest = rests.get(i);
            if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != 1 && rest.durationBeats() != .5
                    || rest.measureIndex() < 0 || rest.measureIndex() >= bars.size()) continue;
            var bar = bars.get(rest.measureIndex());
            float span = (bar.right() - bar.left()) * width;
            float x = bar.left() * width + rest.positionInMeasure() * span;
            float y = rest.pageY() * height, h = rest.pageHeight() * height;
            float gap = 0, nearby = 0, lower = 0;
            for (var staff : staffs) {
                if (staff.index() != rest.staffIndex() || staff.count() != rest.staffCount()) continue;
                float[] pitch = staff.pitchTrack() == null ? null : staff.pitchTrack().at(x);
                float bottom = pitch == null ? staff.bottom() : pitch[0];
                float spacing = pitch == null ? staff.gap() : pitch[1];
                float distance = Math.abs(y - (bottom - 2 * spacing));
                if (y >= bottom - 1.5f * spacing && y <= bottom + spacing) lower = spacing;
                if (distance <= 1.65f * spacing) nearby = spacing;
                if (distance <= .85f * spacing) {
                    gap = spacing;
                    break;
                }
            }
            // A cropped rest below an upstem beam can lose one bulb or
            // include a staff rule in its bounding box. Recheck both planes.
            boolean belowBeam = lower >= 10 && lower <= 32 && h >= 2 * lower && h <= 3.65f * lower
                    && x - bar.left() * width >= .90f * lower && bar.right() * width - x >= .60f * lower
                    && beamEdgeSixteenth(rest, notes, bar, prepared, original, width, height, lower, 1, rests);
            if (!belowBeam) {
                if (rest.durationBeats() != 1 || !(nearby >= 10 && nearby <= 34
                        && h >= 2.35f * nearby && h <= 3.65f * nearby)
                        || x - bar.left() * width < .85f * nearby || bar.right() * width - x < 1.2f * nearby) continue;
                boolean nearBar = x - bar.left() * width < 1.2f * nearby;
                boolean detached = !nearBar && gap > 0 && h >= 2.45f * gap && h <= 3.55f * gap
                        && followsLastAttack(rest, notes, span, y, h, height, gap)
                        && provesDetachedUndottedSixteenth(prepared, original, width, height, x, y, h, gap);
                if (!detached && !beamEdgeSixteenth(rest, notes, bar, prepared, original, width, height, nearby, -1, rests)
                        && (nearBar || !interiorSixteenth(rest, notes, bar, prepared, original, width, height, nearby)))
                    continue;
            }
            if (result == null) result = new ArrayList<>(rests);
            result.set(i, new ScoreRestEvent(rest.measureIndex(), rest.positionInMeasure(), rest.pageY(),
                    rest.pageHeight(), rest.staffIndex(), rest.staffCount(), .25));
        }
        return result == null ? rests : List.copyOf(result);
    }

    // A rest at the end of a beamed group may be classified as a quarter
    // when the beam crosses its bounding box. Require both bulbs, the thin
    // tail and a continuation of both rails from two equally spaced attacks.
    static boolean beamEdgeSixteenth(ScoreRestEvent rest, List<ScoreNoteEvent> notes,
            MeasureRegion bar, byte[] prepared, byte[] original, int w, int h, float gap) {
        return beamEdgeSixteenth(rest, notes, bar, prepared, original, w, h, gap, -1, List.of());
    }

    private static int confirmedPost(byte[] prepared, byte[] original, int w, float x, float y, float gap,
            int cutoff) {
        int center = Math.round(y - .25f * gap);
        while (center <= y + .80f * gap) {
            if (FlaggedRestContourEvidence.doublePost(prepared, w, x, center, gap, .54f, cutoff)
                    && (original == prepared || FlaggedRestContourEvidence.doublePost(original, w, x, center, gap, .54f)
                    || FlaggedRestContourEvidence.doublePost(original, w, x, center, gap, .54f, 175))) return center;
            center++;
        }
        return -1;
    }

    // Stems one and three slots from the edge can prove the same
    // group only if the intervening slot also has a visible sixteenth rest.
    private static boolean interveningPost(ScoreRestEvent edge, List<ScoreRestEvent> rests, float anchor, float x,
            float span, float gap, byte[] prepared, byte[] original, int w, int h) {
        for (var r : rests) {
            if (r.measureIndex() != edge.measureIndex() || r.staffIndex() != edge.staffIndex()
                    || r.staffCount() != edge.staffCount() || r.kind() != ScoreRestEvent.Kind.LITERAL
                    || r.durationBeats() != .25 || Math.abs(r.pageY() - edge.pageY()) * h > 3 * gap) continue;
            float offset = (r.positionInMeasure() - edge.positionInMeasure()) * span;
            if (Math.abs(anchor + offset - x) > .22f * gap) continue;
            // A thickened staff rule can meet one of the interior bulbs.
            // Keep the independent source test when checking the darker core.
            float px = anchor + offset, py = r.pageY() * h;
            if (confirmedPost(prepared, original, w, px, py, gap, 145) >= 0
                    || prepared != original && confirmedPost(prepared, original, w, px, py, gap, 125) >= 0)
                return true;
        }
        return false;
    }

    private static boolean beamEdgeSixteenth(ScoreRestEvent rest, List<ScoreNoteEvent> notes,
            MeasureRegion bar, byte[] prepared, byte[] original, int w, int h, float gap, int sign, List<ScoreRestEvent> rests) {
        float span = (bar.right() - bar.left()) * w;
        float x = bar.left() * w + rest.positionInMeasure() * span;
        float y = rest.pageY() * h;
        int center = confirmedPost(prepared, original, w, x, y, gap, 145);
        if (center < 0) return false;
        // Do not collapse a dotted value. Limit the dot search before the
        // next attack, whose left edge may be close to the rest.
        int stop = Math.round(x + 1.15f * gap);
        for (var n : notes) {
            if (n.measureIndex() != rest.measureIndex() || n.staffIndex() != rest.staffIndex()
                    || n.staffCount() != rest.staffCount()) continue;
            float dx = (n.positionInMeasure() - rest.positionInMeasure()) * span;
            if (dx > 0 && dx < 2 * gap)
                stop = Math.min(stop, (int) Math.floor(x + dx - .70f * gap));
        }
        if (!undottedPost(prepared, original, w, h, x, center, gap, stop)) return false;
        for (int side = -1; side <= 1; side += 2) {
            ScoreNoteEvent near = null, far = null;
            float d1 = Float.POSITIVE_INFINITY, d2 = Float.POSITIVE_INFINITY;
            for (var n : notes) {
                if (n.measureIndex() != rest.measureIndex() || n.staffIndex() != rest.staffIndex()
                        || n.staffCount() != rest.staffCount()) continue;
                float d = side * (n.positionInMeasure() - rest.positionInMeasure()) * span;
                if (Math.abs(d) < gap) return false;
                if (d < 0 || d > 6 * gap) continue;
                if (d < d1 - .4f * gap) {
                    far = near;
                    d2 = d1;
                    near = n;
                    d1 = d;
                } else if (d > d1 + .4f * gap && d < d2) {
                    far = n;
                    d2 = d;
                }
            }
            if (near == null || far == null || d1 < 1.5f * gap
                    || near.beamCount() != 2 || far.beamCount() != 2
                    || near.stemDirection() * sign < 0 || far.stemDirection() * sign < 0
                    || near.augmentationDots() != 0) continue;
            // In a rest followed by two upstems, a dot beyond the second
            // attack cannot extend either interval used to verify spacing.
            if (far.augmentationDots() != 0
                    && !(sign > 0 && side > 0 && far.augmentationDots() == 1)) continue;
            if (Math.abs(d2 - 2 * d1) > .35f * gap || sign > 0 && bar.right() * w - x < 1.2f * gap
                    || sign < 0 && x - bar.left() * w < 1.2f * gap) {
                if (Math.abs(d2 - 3 * d1) > .35f * gap
                        || !interveningPost(rest, rests, x, x + side * (d1 + d2) * .5f, span,
                                gap, prepared, original, w, h)) continue;
            }
            var a = PairedTremoloInk.stem(prepared, w, h, x + side * d1, near.pageY() * h, gap, sign, 165);
            var b = PairedTremoloInk.stem(prepared, w, h, x + side * d2, far.pageY() * h, gap, sign, 165);
            if (a == null || b == null || (b.x() - a.x()) * side < gap) continue;
            float slope = (b.endY() - a.endY()) / (float) (b.x() - a.x());
            int edge = Math.round(x - side * .45f * gap);
            int end = Math.round(a.endY() + slope * (edge - a.x()));
            int depth = sign * (center - end);
            if (edge < 0 || edge >= w || depth < 1.65f * gap || depth > (sign > 0 ? 7.5f : 5.5f) * gap) continue;
            var tip = new PairedTremoloInk.Stem(edge, center, end);
            var line = side > 0 ? new PairedTremoloInk.Stem[]{tip, a, b} : new PairedTremoloInk.Stem[]{b, a, tip};
            if (OpposedSixteenthVoice.doubleRails(original, w, h, gap, sign, line, 0, 2, 2.5f, .65f, original == prepared ? 150 : 175)
                    && (prepared == original
                    || OpposedSixteenthVoice.doubleRails(prepared, w, h, gap, sign, line, 0, 2, 2.5f, .65f, 150)))
                return true;
        }
        return false;
    }

    private static boolean followsLastAttack(ScoreRestEvent rest, List<ScoreNoteEvent> notes,
            float span, float y, float restHeight, int imageHeight, float gap) {
        boolean previous = false;
        for (var note : notes) {
            if (note.measureIndex() != rest.measureIndex() || note.staffIndex() != rest.staffIndex()
                    || note.staffCount() != rest.staffCount()) continue;
            float dx = (note.positionInMeasure() - rest.positionInMeasure()) * span;
            if (Math.abs(dx) <= gap && Math.abs(note.pageY() * imageHeight - y) <= restHeight / 2 + .45f * gap)
                return false;
            // Leave room for barline ink that was assigned to the clipped boundary itself.
            if (dx > 0 && (1 - note.positionInMeasure()) * span >= .45f * gap) return false;
            if (dx < -gap && (note.articulations() & NoteOrnament.GRACE) == 0) previous = true;
        }
        return previous;
    }

    private static boolean sameBulb(Core a, Core b, float gap) {
        return Math.abs(a.x - b.x) <= .27f * gap && Math.abs(a.y - b.y) <= .32f * gap;
    }

    static boolean provesDetachedUndottedSixteenth(byte[] prepared, byte[] original, int width,
            int height, float x, float y, float restHeight, float gap) {
        if (restHeight < 2.45f * gap || restHeight > 3.55f * gap) return false;
        var raw = detachedQuarterProposal(original, width, height, x, y, restHeight, gap);
        if (raw == null) return false;
        var clean = prepared == original ? raw : detachedQuarterProposal(prepared, width, height, x, y, restHeight, gap);
        return clean != null && sameBulb(raw.upper, clean.upper, gap) && sameBulb(raw.lower, clean.lower, gap)
                && Math.abs(raw.bottom - clean.bottom) <= .30f * gap;
    }

    /** Preserve a rest whose optical tail was segmented as an accidental. */
    static Glyph restAboveClosedDownstemTrio(byte[] labels, byte[] prepared, byte[] original,
            int width, int height, float[] xs, float[] ys, float gap) {
        if (xs.length != 3 || ys.length != 3 || xs[1] - xs[0] < gap * 2.65f
                || xs[1] - xs[0] > gap * 3.35f || xs[2] - xs[1] < gap * 1.25f
                || xs[2] - xs[1] > gap * 1.80f || Math.abs(ys[0] - ys[1]) > gap * .23f
                || ys[2] - ys[1] < gap * .35f || ys[2] - ys[1] > gap * .83f) return null;
        int left = Math.round(xs[0] + gap * .48f), right = Math.round(xs[1] - gap * .60f);
        if (left < gap || right + gap >= width) return null;
        var glyph = compactTwoBulbRest(labels, prepared, original, width, height, left, right,
                ys[0] + gap * .46f, gap, right, true);
        if (glyph == null || Math.abs(glyph.upper.y - ys[0]) > gap * .28f
                || glyph.bottom - ys[0] < gap * 1.45f || glyph.bottom - ys[0] > gap * 2.14f) return null;
        var rails = PairedGraceBeamInk.closedDownstemRestTrio(prepared, original, width, height, xs, ys, gap);
        if (rails == null) return null;
        float paper = rails.top() + rails.offset(glyph.lower.x) - glyph.bottom;
        return paper >= gap * .34f && paper <= gap * 1.0f ? glyph : null;
    }

    /** Short rest tails can fade where the rest crosses a printed staff line. */
    static Glyph compactTwoBulbRest(byte[] labels, byte[] prepared, byte[] original, int width,
            int height, int left, int right, float centerY, float gap) {
        return compactTwoBulbRest(labels, prepared, original, width, height, left, right, centerY, gap, width);
    }

    private static Glyph compactTwoBulbRest(byte[] labels, byte[] prepared, byte[] original,
            int width, int height, int left, int right, float centerY, float gap, int lastDotX) {
        return compactTwoBulbRest(labels, prepared, original, width, height, left, right,
                centerY, gap, lastDotX, false);
    }

    private static Glyph compactTwoBulbRest(byte[] labels, byte[] prepared, byte[] original,
            int width, int height, int left, int right, float centerY, float gap, int lastDotX,
            boolean allowAccidentalTail) {
        int top = Math.round(centerY - gap * 1.7f), bottom = Math.round(centerY + gap * 1.6f);
        int flank = Math.round(gap * .52f);
        if (prepared == original || gap < 12 || gap > 28 || left - flank < 0
                || right + flank >= width || right - left < gap || right - left > gap * 2.7f
                || top < 0 || bottom >= height) return null;
        var ready = compactCores(prepared, width, left, top, right, bottom, gap, new Budget(90_000));
        var raw = compactCores(original, width, left, top, right, bottom, gap * .79f, new Budget(90_000));
        List<Core> lowerHooks = ready;
        if (lastDotX < width) {
            lowerHooks = new ArrayList<>(ready);
            for (var smaller : compactCores(prepared, width, left, top, right, bottom, gap * .79f,
                    new Budget(90_000)))
                if (ready.stream().noneMatch(core -> sameBulb(core, smaller, gap))) lowerHooks.add(smaller);
        }
        Glyph chosen = null;
        for (var upper : ready) {
            for (var lower : lowerHooks) {
                float fall = lower.y - upper.y, inset = upper.x - lower.x;
                if (fall < gap * .48f || fall > gap * .96f || inset < gap * .12f
                        || inset > gap * .40f || raw.stream().noneMatch(c -> sameBulb(c, upper, gap))
                        || raw.stream().noneMatch(c -> sameBulb(c, lower, gap))) continue;
                int end = sharedCompactTail(labels, prepared, original, width, height, lower, gap, allowAccidentalTail);
                if (end < 0) continue;
                var glyph = new Glyph(Math.round(lower.x - gap * .32f), Math.round(upper.y - gap * .34f),
                        Math.round(upper.x + gap * .55f), end, upper, lower);
                if (dot(prepared, width, height, glyph, gap, new Budget(75_000), true, lastDotX)
                        && dot(original, width, height, glyph, gap, new Budget(75_000), true, lastDotX)) continue;
                if (chosen != null) return null;
                chosen = glyph;
            }
        }
        return chosen;
    }

    private static int sharedCompactTail(byte[] labels, byte[] prepared, byte[] raw, int width,
            int height, Core lower, float gap, boolean allowAccidentalTail) {
        int left = Math.round(lower.x + gap * .18f), right = Math.round(lower.x + gap * .68f);
        int first = Math.round(lower.y + gap * .19f), last = Math.round(lower.y + gap);
        int flank = Math.max(3, Math.round(gap * .39f));
        if (left - flank < 0 || right + flank >= width || first < 0 || last >= height) return -1;
        int accepted = 0, end = -1, previous = -1;
        for (int y = first; y <= last; y++) {
            int best = -1, strength = 0;
            for (int x = left; x <= right; x++) {
                int at = y * width + x, tag = labels[at];
                if (tag != OmrMeasurePostProcessor.STEM_OR_REST && tag != OmrMeasurePostProcessor.SYMBOL
                        && !(allowAccidentalTail && tag == OmrMeasurePostProcessor.CLEF_OR_KEY)) continue;
                int a = tailContrast(prepared, at, flank), b = tailContrast(raw, at, flank);
                if (a >= 27 && b >= 14 && a + b > strength) {
                    strength = a + b;
                    best = x;
                }
            }
            if (best < 0) continue;
            if (previous >= 0 && (best > previous + (accepted < 2 ? 3 : 2)
                    || best < previous - Math.round(gap * .30f)
                    || y - end > gap * .22f)) return -1;
            previous = best;
            end = y;
            accepted++;
        }
        return accepted >= gap * .44f && end - lower.y >= gap * .66f ? end : -1;
    }

    private static int tailContrast(byte[] ink, int at, int flank) {
        return Math.max(ink[at - flank] & 255, ink[at + flank] & 255) - (ink[at] & 255);
    }

    // A complete downstem beam can own a sixteenth whose two bulbs and tail
    // were classified as a quarter in the broader staff window.
    private static boolean interiorSixteenth(ScoreRestEvent rest, List<ScoreNoteEvent> notes,
            MeasureRegion bar, byte[] prepared, byte[] original, int width, int height, float gap) {
        if (rest.staffCount() < 2) return false;
        float span = (bar.right() - bar.left()) * width;
        ScoreNoteEvent before = null, after = null;
        for (var n : notes) {
            if (n.measureIndex() != rest.measureIndex() || n.staffIndex() != rest.staffIndex()
                    || n.staffCount() != rest.staffCount()) continue;
            float dx = (n.positionInMeasure() - rest.positionInMeasure()) * span;
            if (Math.abs(dx) < 1.35f * gap) return false;
            if (dx < 0) {
                if (before == null || before.positionInMeasure() < n.positionInMeasure()) before = n;
            } else if (after == null || after.positionInMeasure() > n.positionInMeasure()) after = n;
        }
        if (before == null || after == null || before.beamCount() != 2 || after.beamCount() != 2
                || before.stemDirection() > 0 || after.stemDirection() > 0
                || before.tupletDivisor() != 1 || after.tupletDivisor() != 1
                || before.kind() != ScoreNoteEvent.Kind.PITCHED || after.kind() != ScoreNoteEvent.Kind.PITCHED
                || Math.abs(before.positionInMeasure() + after.positionInMeasure()
                        - 2 * rest.positionInMeasure()) * span > .55f * gap) return false;
        // Stem metadata and dot ownership are still provisional here.
        if (before.stemDirection() == 0 && PrintedStemDirection.detect(prepared, width, height,
                bar.left() * width + before.positionInMeasure() * span, before.pageY() * height, gap) != -1)
            return false;
        var shortRest = new ScoreRestEvent(rest.measureIndex(), rest.positionInMeasure(), rest.pageY(),
                rest.pageHeight(), rest.staffIndex(), rest.staffCount(), .25);
        if (!BeamedRestVoice.owns(shortRest, before, notes, bar, prepared, width, height, gap)) return false;
        if (original != prepared && !BeamedRestVoice.owns(shortRest, before, notes, bar, original, width, height, gap)
                && !faintInteriorBeam(before, after, notes, bar, prepared, original, width, height, gap)) return false;
        float x = bar.left() * width + rest.positionInMeasure() * span;
        float y = rest.pageY() * height;
        int last = (int) Math.floor(bar.left() * width + after.positionInMeasure() * span - .70f * gap);
        // A rule through one bulb can prevent isolation as a round core.
        // Require the hooks and post at the same offset on both images.
        for (int center = Math.round(y - .25f * gap); center <= y + .8f * gap; center++) {
            if (!FlaggedRestContourEvidence.doublePost(prepared, width, x, center, gap, .54f)
                    || original != prepared && !FlaggedRestContourEvidence.doublePost(original,
                            width, x, center, gap, .54f, 180)) continue;
            return undottedPost(prepared, original, width, height, x, center, gap, last);
        }
        var a = interiorGlyph(prepared, width, height, x, y, gap, last);
        if (a == null) return false;
        var b = prepared == original ? a : interiorGlyph(original, width, height, x, y, gap, last);
        return b != null && sameBulb(a.upper, b.upper, gap) && sameBulb(a.lower, b.lower, gap)
                && Math.abs(a.bottom - b.bottom) <= .30f * gap;
    }

    // One thin shaft can fade in the original while both beam rails stay dark.
    // Require the other downstem, no competing voices, and two attached rails
    // on both images before checking the rest's bulbs and dot clearance.
    private static boolean faintInteriorBeam(ScoreNoteEvent before, ScoreNoteEvent after,
            List<ScoreNoteEvent> notes, MeasureRegion bar, byte[] prepared, byte[] original,
            int width, int height, float gap) {
        // The first bulb may still be assigned to the preceding head as a dot.
        if (!doubleBeamNote(before) || !doubleBeamNote(after)
                || before.augmentationDots() > 1 || after.augmentationDots() != 0) return false;
        for (var note : notes) {
            if (note != before && note != after && note.measureIndex() == before.measureIndex()
                    && note.staffIndex() == before.staffIndex()
                    && note.positionInMeasure() >= before.positionInMeasure() - .018f
                    && note.positionInMeasure() <= after.positionInMeasure() + .018f) return false;
        }
        float span = (bar.right() - bar.left()) * width;
        float ax = bar.left() * width + before.positionInMeasure() * span, ay = before.pageY() * height;
        float bx = bar.left() * width + after.positionInMeasure() * span, by = after.pageY() * height;
        int first = PrintedStemDirection.detect(original, width, height, ax, ay, gap);
        int last = PrintedStemDirection.detect(original, width, height, bx, by, gap);
        return ((first == 0 && last == -1) || (first == -1 && last == 0))
                && attachedDoubleBeam(prepared, width, height, ax, ay, bx, by, gap, 165)
                && attachedDoubleBeam(original, width, height, ax, ay, bx, by, gap, 180);
    }

    static boolean undottedPost(byte[] prepared, byte[] original, int width, int height,
            float x, int center, float gap, int last) {
        var bounds = postBounds(x, center, gap);
        var budget = new Budget(1_000_000);
        return !dot(prepared, width, height, bounds, gap, budget, true, last)
                && (prepared == original || !dot(original, width, height, bounds, gap, budget, true, last));
    }

    private static Glyph postBounds(float x, int center, float gap) {
        return new Glyph(Math.round(x - .75f * gap), Math.round(center - 1.8f * gap),
                Math.round(x + .5f * gap), center, new Core(x, center - 1.5f * gap),
                new Core(x - .33f * gap, center - .5f * gap));
    }

    private static Glyph interiorGlyph(byte[] ink, int w, int h, float x, float y, float gap, int last) {
        var budget = new Budget(500_000);
        var candidates = find(ink, w, h, Math.round(x - gap), Math.round(y - 2 * gap),
                Math.round(x + gap), Math.round(y + 2 * gap), gap, budget);
        if (candidates.size() != 1) return null;
        var body = candidates.get(0);
        if (Math.abs(.5f * (body.left + body.right) - x) > .4f * gap
                || Math.abs(.5f * (body.top + body.bottom) - y) > .4f * gap
                || dot(ink, w, h, body, gap, budget, true, last)) return null;
        return body;
    }

    private static Glyph detachedQuarterProposal(byte[] ink, int w, int h, float x, float y, float height, float gap) {
        int left = Math.round(x - gap), right = Math.round(x + gap);
        int top = Math.round(y - height / 2 - .62f * gap), bottom = Math.round(y + height / 2 + .22f * gap);
        if (left < 1 || right + 1 >= w || top < 1 || bottom + 1 >= h) return null;
        var budget = new Budget(85_000);
        var cores = compactCores(ink, w, left, top, right, bottom, gap, budget);
        Glyph found = null;
        for (var upper : cores) {
            for (var lower : cores) {
                float fall = lower.y - upper.y, inset = upper.x - lower.x;
                if (fall < .73f * gap || fall > 1.20f * gap || inset < .16f * gap || inset > .48f * gap
                        || Math.abs((upper.x + lower.x) * .5f - x) > .42f * gap
                        || upper.y < y - height / 2 + .28f * gap
                        || upper.y > y - .30f * gap || lower.y > y + .68f * gap) continue;
                int end = detachedTailEnd(ink, w, h, upper, lower, gap, budget);
                if (end < 0 || Math.abs(end - (y + height / 2)) > .42f * gap) continue;
                if (cores.stream().anyMatch(core -> !sameBulb(core, upper, gap) && !sameBulb(core, lower, gap)))
                    continue;
                var glyph = new Glyph(left, Math.round(upper.y - .38f * gap),
                        Math.round(upper.x + gap), end, upper, lower);
                if (dot(ink, w, h, glyph, gap, budget, true)) continue;
                if (found != null && (!sameBulb(found.upper, upper, gap) || !sameBulb(found.lower, lower, gap)))
                    return null;
                found = glyph;
            }
        }
        return budget.refused ? null : found;
    }

    static List<Glyph> find(byte[] g, int w, int h, int l, int t, int r, int b, float gap) {
        return find(g, w, h, l, t, r, b, gap, new Budget(8_000_000));
    }

    private static List<Glyph> find(
            byte[] g, int w, int h, int l, int t, int r, int b, float gap, Budget budget) {
        if (g == null
                || g.length != (long) w * h
                || w < 3
                || h < 3
                || !Float.isFinite(gap)
                || gap < 8
                || gap > 64
                || l < 0
                || t < 0
                || r >= w
                || b >= h
                || r < l
                || b < t
                || r - l > gap * 18
                || b - t > gap * 16) return List.of();
        var centers = compactCores(g, w, l, t, r, b, gap, budget);
        if (budget.refused) return List.of();
        centers.sort(Comparator.comparingDouble(Core::y));
        var result = new ArrayList<Glyph>();
        for (int i = 0; i < centers.size(); i++)
            for (int j = i + 1; j < centers.size(); j++) {
                Core a = centers.get(i), c = centers.get(j);
                float dy = c.y - a.y, dx = c.x - a.x;
                if (dy < gap * .7f || dy > gap * 1.3f || dx > gap * .12f || dx < -gap * .45f)
                    continue;
                if (!budget.take((long) Math.ceil(gap * gap * (64 + gap * 8)))) return List.of();
                Glyph glyph = prove(g, w, h, a, c, gap);
                if (glyph != null
                        && result.stream()
                                .noneMatch(
                                        old ->
                                                Math.abs(old.upper.x - a.x) < gap * .3f
                                                        && Math.abs(old.upper.y - a.y) < gap * .3f))
                    result.add(glyph);
            }
        return result;
    }

    static boolean twoBulbsAndDescendingTail(byte[] gray, int width, int height, float x, float y, float gap) {
        int left = Math.round(x - gap), right = Math.round(x + gap * 1.3f);
        int top = Math.round(y - gap * 2.05f), bottom = Math.round(y + gap);
        if (left < 1 || right + 1 >= width || top < 0 || bottom >= height) return false;
        var cores = compactCores(gray, width, left, top, right, bottom, gap, new Budget(45000));
        if (cores.size() != 2) return false;
        var a = cores.get(0);
        var b = cores.get(1);
        if (a.y() > b.y()) {
            var swap = a;
            a = b;
            b = swap;
        }
        float fall = b.y() - a.y(), inset = a.x() - b.x();
        if (fall < gap * .73f || fall > gap * 1.16f || inset < gap * .10f || inset > gap * .47f
                || Math.abs(x - (a.x() + b.x()) * .5f) > gap * .25f) return false;
        return descendingTail(gray, width, height, b, gap);
    }

    /** Find a sixteenth-rest body in the bounded leading space of a separate printed beam. */
    static Glyph openingRest(byte[] gray, int width, int height, float headX, float headY, float gap) {
        int left = Math.round(headX - gap * 3.05f), right = Math.round(headX - gap * 1.61f);
        return openingRest(gray, width, height, left, right, headY, gap, 1.18f);
    }

    private static Glyph openingRest(byte[] gray, int width, int height, int left, int right,
            float headY, float gap, float maxFall) {
        int top = Math.round(headY - gap * .75f), bottom = Math.round(headY + gap * 2.6f);
        if (left < 1 || right + 1 >= width || top < 0 || bottom >= height) return null;
        var cores = compactCores(gray, width, left, top, right, bottom, gap, new Budget(45000));
        if (cores.size() < 2 || cores.size() > 4) return null;
        var ordered = new ArrayList<>(cores);
        ordered.sort(Comparator.comparingDouble(Core::y));
        var a = ordered.get(0);
        var b = ordered.get(ordered.size() - 1);
        float fall = b.y() - a.y(), inset = a.x() - b.x();
        if (fall < .77f * gap || fall > maxFall * gap || inset < .04f * gap || inset > .42f * gap) return null;
        for (int i = 1; i < ordered.size() - 1; i++) {
            var extra = ordered.get(i);
            if (Math.abs(extra.x() - a.x()) > .27f * gap || extra.y() - a.y() > .38f * gap) return null;
        }
        if (!descendingTail(gray, width, height, b, gap)) return null;
        return new Glyph(Math.round(b.x() - gap * .31f), Math.round(a.y() - gap * .33f),
                Math.round(a.x() + gap * .55f), Math.round(b.y() + gap * 1.03f), a, b);
    }

    /** A prepared glyph can locate each original lobe where staff ink joins neighboring stems. */
    static boolean confirmsOpeningRest(byte[] ink, int width, int height, Glyph prepared, float gap) {
        return compactOpeningRestLobe(ink, width, height, prepared.upper(), gap)
                && compactOpeningRestLobe(ink, width, height, prepared.lower(), gap)
                && descendingTail(ink, width, height, prepared.lower(), gap);
    }

    private static boolean compactOpeningRestLobe(byte[] ink, int width, int height, Core lobe, float gap) {
        int x = Math.round(lobe.x()), y = Math.round(lobe.y());
        int radius = Math.max(2, Math.round(gap * .21f));
        int flank = Math.round(gap * .49f);
        if (x - flank < 0 || x + flank >= width || y - radius < 0 || y + radius >= height) return false;
        int tested = 0, dark = 0, leftPaper = 0, rightPaper = 0;
        for (int dy = -radius; dy <= radius; dy++) {
            int row = (y + dy) * width;
            for (int dx = -radius; dx <= radius; dx++) {
                if (dx * dx + dy * dy > radius * radius) continue;
                tested++;
                if ((ink[row + x + dx] & 255) < 170) dark++;
            }
            if ((ink[row + x - flank] & 255) >= 178) leftPaper++;
            if ((ink[row + x + flank] & 255) >= 178) rightPaper++;
        }
        return dark >= tested * .84f && Math.max(leftPaper, rightPaper) >= radius;
    }

    private static boolean descendingTail(byte[] gray, int width, int height, Core b, float gap) {
        int tailStart = Math.round(b.y() + gap * .54f), tailEnd = Math.round(b.y() + gap * 1.1f);
        int tailLeft = Math.round(b.x() + gap * .14f), tailRight = Math.round(b.x() + gap * .72f);
        if (tailStart < 0 || tailEnd >= height || tailLeft < 0 || tailRight >= width) return false;
        float previous = Float.NaN;
        int witnessed = 0;
        for (int row = tailStart; row <= tailEnd; row++) {
            if (rule(gray, width, height, row, Math.round(b.x()), gap)) continue;
            int first = width, last = -1;
            for (int px = tailLeft; px <= tailRight; px++) {
                if ((gray[row * width + px] & 255) < 145) {
                    first = Math.min(first, px);
                    last = px;
                }
            }
            if (last < first || last - first > gap * .42f) continue;
            float center = (first + last) * .5f;
            if (Float.isFinite(previous) && center > previous + 1) return false;
            previous = center;
            witnessed++;
        }
        return witnessed >= gap * .30f;
    }

    private static List<Core> compactCores(byte[] g, int w, int l, int t, int r, int b,
            float gap, Budget budget) {
        int radius = Math.max(2, Math.round(gap * .22f)), sw = r - l + 1, sh = b - t + 1;
        boolean[] core = new boolean[sw * sh];
        for (int y = t + radius; y <= b - radius; y++)
            for (int x = l + radius; x <= r - radius; x++) {
                if (!budget.take(1)) return List.of();
                if ((g[y * w + x] & 255) >= 170) continue;
                boolean filled = true;
                for (int dy = -radius; dy <= radius && filled; dy++)
                    for (int dx = -radius; dx <= radius; dx++)
                        if (dx * dx + dy * dy <= radius * radius) {
                            if (!budget.take(1)) return List.of();
                            if ((g[(y + dy) * w + x + dx] & 255) >= 170) {
                                filled = false;
                                break;
                            }
                        }
                core[(y - t) * sw + x - l] = filled;
            }
        var centers = new ArrayList<Core>();
        int[] queue = new int[core.length];
        for (int seed = 0; seed < core.length; seed++)
            if (core[seed]) {
                int count = 1, cursor = 0, minX = r, maxX = l, minY = b, maxY = t;
                long sx = 0, sy = 0;
                queue[0] = seed;
                core[seed] = false;
                while (cursor < count) {
                    int p = queue[cursor++], x = l + p % sw, y = t + p / sw;
                    sx += x;
                    sy += y;
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dx = -1; dx <= 1; dx++) {
                            int xx = x + dx, yy = y + dy;
                            if (xx < l || xx > r || yy < t || yy > b) continue;
                            int at = (yy - t) * sw + xx - l;
                            if (core[at]) {
                                core[at] = false;
                                queue[count++] = at;
                            }
                        }
                }
                if (maxX - minX <= gap * .55f && maxY - minY <= gap * .55f)
                    centers.add(new Core(sx / (float) count, sy / (float) count));
                if (centers.size() > 64) {
                    budget.refused = true;
                    return List.of();
                }
            }
        return centers;
    }

    /** A hanging eighth rest can join the upper edge of the beam that connects its notes. */
    private static Glyph attachedEighth(byte[] g, int w, int h, float x, float noteY,
            float gap, Budget budget) {
        if (gap < 10 || gap > 28) return null;
        int xc = Math.round(x), reach = Math.round(gap * 1.2f);
        int first = Math.round(noteY + gap * 2.1f), last = Math.round(noteY + gap * 4.2f);
        if (xc - 3 * reach < 0 || xc + 3 * reach >= w || first < 1 || last >= h - 1
                || !budget.take((long) Math.ceil(gap * gap * 32))) return null;
        int beamTop = -1, runStart = -1;
        for (int y = first; y <= last; y++) {
            int ink = 0;
            for (int xx = xc - reach; xx <= xc + reach; xx++)
                if ((g[y * w + xx] & 255) < 170) ink++;
            if (ink >= (2 * reach + 1) * .9f && y < last) {
                if (runStart < 0) runStart = y;
            } else if (runStart >= 0) {
                if (y - runStart >= Math.max(3, Math.round(gap * .25f))) {
                    if (beamTop >= 0 || y - runStart > gap * .75f) return null;
                    beamTop = runStart;
                }
                runStart = -1;
            }
        }
        if (beamTop < 0) return null;
        int t = Math.round(beamTop - gap * 2.15f), b = Math.round(beamTop - gap * .6f);
        if (t < 1 || b >= h - 1) return null;
        Glyph result = null;
        for (Core core : compactCores(g, w, xc - reach, t, xc + reach, b, gap, budget)) {
            if (Math.abs(core.x - x) > gap * .65f
                    || beamTop - core.y < gap * 1.05f || beamTop - core.y > gap * 1.85f)
                continue;
            if (!hangingDiagonal(g, w, h, core, beamTop, gap)) continue;
            if (result != null) return null;
            result = new Glyph(Math.round(core.x - gap * .4f), Math.round(core.y - gap * .4f),
                    Math.round(core.x + gap * .8f), beamTop - 1, core, core);
        }
        return result;
    }

    private static boolean hangingDiagonal(byte[] g, int w, int h, Core core, int beamTop,
            float gap) {
        int cx = Math.round(core.x), from = Math.round(core.y + gap * .52f);
        int firstX = Math.round(core.x - gap * .2f), lastX = Math.round(core.x + gap);
        float start = Float.NaN, trailing = Float.NaN;
        int samples = 0;
        for (int y = from; y < beamTop; y++) {
            if (rule(g, w, h, y, cx, gap)) continue;
            int min = lastX + 1, max = firstX - 1;
            for (int x = firstX; x <= lastX; x++) {
                if ((g[y * w + x] & 255) >= 170) continue;
                min = Math.min(min, x);
                max = Math.max(max, x);
            }
            if (min > max || max - min + 1 > gap * .32f) return false;
            float middle = (min + max) * .5f;
            if (Float.isNaN(start)) start = middle;
            if (Float.isFinite(trailing) && (middle > trailing + 1 || trailing - middle > gap * .16f))
                return false;
            trailing = middle;
            samples++;
        }
        return samples >= Math.max(5, gap * .45f)
                && start - core.x >= gap * .3f && start - core.x <= gap * .95f
                && trailing - core.x >= 0 && trailing - core.x <= gap * .5f
                && start - trailing >= gap * .18f
                && (g[(beamTop - 1) * w + Math.round(trailing)] & 255) < 170;
    }

    private static Glyph prove(byte[] g, int w, int h, Core a, Core b, float gap) {
        var samples = new ArrayList<Edge>();
        float previous = Float.NaN;
        for (int y = Math.round(b.y + gap * .45f);
                y <= Math.min(h - 1, Math.round(b.y + gap * 1.8f));
                y++) {
            if (rule(g, w, h, y, Math.round(b.x), gap)) continue;
            int left = Math.max(0, Math.round(b.x - gap * .05f)),
                    right = Math.min(w - 1, Math.round(b.x + gap));
            Edge chosen = null;
            for (int x = left; x <= right; ) {
                if ((g[y * w + x] & 255) >= 170) {
                    x++;
                    continue;
                }
                int start = x;
                while (x <= right && (g[y * w + x] & 255) < 170) x++;
                if (x - start <= gap * .5f) {
                    chosen = new Edge(y, (start + x - 1) * .5f, x - start);
                    break;
                }
            }
            if (chosen == null) {
                if (!samples.isEmpty()) break;
                continue;
            }
            if (Float.isFinite(previous)
                    && (chosen.x > previous + 1 || previous - chosen.x > gap * .25f)) break;
            samples.add(chosen);
            previous = chosen.x;
        }
        if (samples.size() < Math.max(4, Math.ceil(gap * .4f))) return null;
        int lastY = samples.get(samples.size() - 1).y, firstY = samples.get(0).y;
        if (lastY - firstY < gap * .5f || lastY - b.y < gap * .8f || lastY - b.y > gap * 1.9f)
            return null;
        double sx = 0, sy = 0, sxx = 0, sxy = 0;
        for (var p : samples) {
            double y = p.y - firstY;
            sx += y;
            sy += p.x;
            sxx += y * y;
            sxy += y * p.x;
        }
        double n = samples.size(), den = n * sxx - sx * sx;
        if (den <= 0) return null;
        double slope = (n * sxy - sx * sy) / den, intercept = (sy - slope * sx) / n;
        if (slope > -.025 || slope < -.55) return null;
        for (var p : samples)
            if (Math.abs(p.x - (intercept + slope * (p.y - firstY))) > Math.max(1, gap * .08f))
                return null;
        for (var p : new Core[] {a, b}) {
            double offset = intercept + slope * (p.y - firstY) - p.x;
            if (offset < gap * .25f || offset > gap) return null;
        }
        int visible = 0, connected = 0, axisRadius = Math.max(1, Math.round(gap * .15f));
        int top = Math.max(0, Math.round(a.y - gap * .4f));
        for (int y = Math.round(a.y - gap * .15f); y <= lastY; y++) {
            if (rule(g, w, h, y, Math.round(b.x), gap)) continue;
            visible++;
            int x = (int) Math.round(intercept + slope * (y - firstY)), ink = 0;
            for (int xx = Math.max(0, x - axisRadius); xx <= Math.min(w - 1, x + axisRadius); xx++)
                if ((g[y * w + xx] & 255) < 170) ink++;
            if (ink >= 2) connected++;
        }
        if (visible < gap || connected < visible * .9f) return null;
        int[] strokes = samples.stream().mapToInt(Edge::stroke).sorted().toArray();
        int requiredClear = Math.max(3, strokes[strokes.length / 2]);
        int clear = 0;
        for (int y = lastY + 1; y <= Math.min(h - 1, lastY + Math.round(gap * 1.5f)); y++) {
            if (rule(g, w, h, y, Math.round(b.x), gap)) continue;
            int x = (int) Math.round(intercept + slope * (y - firstY));
            boolean paper = true;
            for (int xx = Math.max(0, x - 1); xx <= Math.min(w - 1, x + 1); xx++)
                if ((g[y * w + xx] & 255) < 170) paper = false;
            if (!paper) break;
            if (++clear >= requiredClear) break;
        }
        if (clear < requiredClear) return null;
        int left = Math.max(0, (int) Math.floor(Math.min(a.x, b.x) - gap * .5f));
        int
                right =
                        Math.min(
                                w - 1,
                                (int) Math.ceil(intercept + slope * (top - firstY) + gap * .25f)),
                outside = 0;
        if (!completeUpperCap(g, w, h, a, b, gap, left, top, right, intercept, slope, firstY))
            return null;
        for (int y = top; y <= lastY; y++) {
            if (rule(g, w, h, y, Math.round(b.x), gap)) continue;
            double axis = intercept + slope * (y - firstY);
            for (int x = left; x <= right; x++)
                if ((g[y * w + x] & 255) < 170) {
                    boolean bulb = false;
                    for (var p : new Core[] {a, b})
                        if (Math.pow((x - p.x) / (gap * .5), 2)
                                        + Math.pow((y - p.y) / (gap * .4), 2)
                                <= 1) bulb = true;
                    if (!bulb
                            && Math.abs(x - axis) > gap * .25f
                            && ++outside > Math.max(2, gap * .2f)) return null;
                }
        }
        return new Glyph(left, top, right, lastY, a, b);
    }

    /** The selected upper bulb must own a closed cap, not the lower part of a larger glyph. */
    private static boolean completeUpperCap(
            byte[] g,
            int w,
            int h,
            Core upper,
            Core lower,
            float gap,
            int left,
            int top,
            int right,
            double intercept,
            double slope,
            int firstY) {
        if (left <= 0 || right >= w - 1 || top <= 0) return false;
        int l = Math.max(0, left - 1),
                r = Math.min(w - 1, right + 1),
                t = Math.max(0, top - (int) Math.ceil(gap));
        int bottom = Math.min(h - 1, Math.round(upper.y + gap * .4f)),
                sw = r - l + 1,
                sh = bottom - t + 1;
        if (sw < 1 || sh < 1 || top <= t) return false;
        boolean[] staff = new boolean[sh], seen = new boolean[sw * sh];
        int[] queue = new int[seen.length];
        for (int y = t; y <= bottom; y++)
            staff[y - t] = exactRuleRow(g, w, h, y, Math.round(lower.x), gap);
        int sy = Math.round(upper.y), count = 0, cursor = 0;
        // Rule contact can hide a bulb-to-shaft neck. Both independently proved roles own the cap.
        for (int sx :
                new int[] {
                    Math.round(upper.x), (int) Math.round(intercept + slope * (sy - firstY))
                })
            for (int y = Math.max(top, sy - 1); y <= Math.min(bottom, sy + 1); y++)
                for (int x = Math.max(left, sx - 1); x <= Math.min(right, sx + 1); x++)
                    if (!staff[y - t] && (g[y * w + x] & 255) < 170) {
                        int at = (y - t) * sw + x - l;
                        if (!seen[at]) {
                            seen[at] = true;
                            queue[count++] = at;
                        }
                    }
        if (count == 0) return false;
        while (cursor < count) {
            int at = queue[cursor++], x = l + at % sw, y = t + at / sw;
            for (int dy = -1; dy <= 1; dy++) {
                int yy = y + dy, skipped = 0;
                while (yy >= t && yy <= bottom && staff[yy - t]) {
                    if (dy == 0) break;
                    yy += dy;
                    skipped++;
                }
                if (yy < t) {
                    if (skipped > 0) return false;
                    continue;
                }
                if (yy > bottom || staff[yy - t]) continue;
                int reach = skipped == 0 ? 1 : 1 + (int) Math.ceil(.55 * skipped);
                for (int xx = Math.max(l, x - reach); xx <= Math.min(r, x + reach); xx++) {
                    if ((g[yy * w + xx] & 255) >= 170) continue;
                    if (xx < left || xx > right || yy < top) return false;
                    int next = (yy - t) * sw + xx - l;
                    if (!seen[next]) {
                        seen[next] = true;
                        queue[count++] = next;
                    }
                }
            }
        }
        return true;
    }

    /** Cap connectivity removes actual rule ink, preserving paper next to a padded rule band. */
    private static boolean exactRuleRow(byte[] g, int w, int h, int y, int cx, float gap) {
        for (int direction : new int[] {-1, 1}) {
            int samples = 0, ink = 0;
            for (int dx = Math.round(gap * 2); dx <= Math.round(gap * 4); dx++) {
                int x = cx + direction * dx;
                if (x < 0 || x >= w) continue;
                samples++;
                if ((g[y * w + x] & 255) < 170) ink++;
            }
            if (samples < Math.max(6, Math.round(gap)) || ink < samples * .85f) return false;
        }
        return true;
    }

    private static boolean rule(byte[] g, int w, int h, int y, int x, float gap) {
        return FlagRootStaffRule.matches(g, w, h, y, x, gap, 170);
    }

    private static boolean dot(byte[] g, int w, int h, Glyph body, float gap, Budget budget) {
        return dot(g, w, h, body, gap, budget, false);
    }

    private static boolean dot(byte[] g, int w, int h, Glyph body, float gap, Budget budget,
            boolean ignoreStaffRule) {
        return dot(g, w, h, body, gap, budget, ignoreStaffRule, w);
    }

    private static boolean dot(byte[] g, int w, int h, Glyph body, float gap, Budget budget,
            boolean ignoreStaffRule, int lastDotX) {
        int radius = Math.max(1, Math.round(gap * .12f));
        if (!budget.take((long) Math.ceil(gap * gap * (16 + gap * 6)))) return true;
        for (int y = Math.max(radius, Math.round(body.upper.y - gap * .3f));
                y <= Math.min(h - 1 - radius, Math.round(body.lower.y + gap * .3f));
                y++) {
            if (ignoreStaffRule && exactRuleRow(g, w, h, y, body.right, gap)) continue;
            for (int x = Math.max(radius, Math.round(body.right + gap * .25f));
                    x <= Math.min(lastDotX, Math.min(w - 1 - radius, Math.round(body.right + gap)));
                    x++) {
                if ((g[y * w + x] & 255) >= 170) continue;
                boolean filled = true;
                for (int dy = -radius; dy <= radius && filled; dy++)
                    for (int dx = -radius; dx <= radius; dx++)
                        if (dx * dx + dy * dy <= radius * radius
                                && (g[(y + dy) * w + x + dx] & 255) >= 170) {
                            filled = false;
                            break;
                        }
                if (filled) return true;
            }
        }
        return false;
    }

    // A small unstemmed head mask can own a rest bulb or its tapered tip.
    // Keep all surrounding notes intact. Both beam groups must already agree
    // with the page and each other before releasing the isolated mask.
    private static ScoreRestEvent maskedPrefix(List<ScoreNoteEvent> notes, MeasureRegion bar, byte[] labels,
            byte[] prepared, byte[] original, int w, int h, AliasRelease release) {
        var mask = notes.get(0);
        if (mask.stemDirection() != 0 || mask.articulations() != 0 || mask.boundaryTies() != 0
                || mask.tiedFromPrevious() || mask.augmentationDots() != 0
                || mask.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return null;
        var run = notes.subList(1, notes.size());
        boolean strokes = run.size() == 6;
        var a = run.get(0);
        var b = run.get(1);
        int delta = b.staffStep() - a.staffStep();
        if (Math.abs(delta) < 2 || Math.abs(delta) > 6) return null;
        float gap = 2 * (a.pageY() - b.pageY()) * h / delta;
        float left = bar.left() * w, span = (bar.right() - bar.left()) * w;
        float start = a.positionInMeasure() * span;
        if (!(gap >= 9 && gap <= 26 && start >= 2 * gap && start <= 4 * gap
                && (a.positionInMeasure() - mask.positionInMeasure()) * span > 1.25f * gap)) return null;
        float separation = Math.abs(a.pageY() - b.pageY()) * h;
        double beats = .25;
        for (int j = 0; j < run.size(); j += 2) {
            var n = run.get(j);
            var m = run.get(j + 1);
            if (Math.abs(Math.abs(n.pageY() - m.pageY()) * h - separation) > .3f * gap) return null;
            // A measured tremolo shaft can close the group in place of
            // the second double beam. Require both heads to own the cuts.
            if (strokes && j == 4) {
                float dx = (n.positionInMeasure()-run.get(2).positionInMeasure())*span;
                if (dx < 1.35f*gap || dx > 4*gap
                        || (m.positionInMeasure()-n.positionInMeasure())*span > .28f*gap) return null;
                for (var q : List.of(n,m)) {
                    if (q.beamCount() != 0 || q.stemDirection() != 1 || q.augmentationDots() != 0
                            || NoteOrnament.tremoloBeams(q.articulations()) != 2
                            || ScoreNoteTiming.writtenDurationBeats(q) != 1) return null;
                }
                beats += 1;
                continue;
            }
            for (var q : List.of(n, m))
                if (q.beamCount() != (j == 2 ? 1 : 2) || q.stemDirection() < 0 || q.augmentationDots() != 0
                        || j < 4 && q.tiedFromPrevious() || NoteOrnament.tremoloBeams(q.articulations()) != 0)
                    return null;
            beats += ScoreNoteTiming.writtenDurationBeats(n);
        }
        if (beats != Math.rint(beats)) return null;
        float x = left + span * (a.pageY() < b.pageY() ? a : b).positionInMeasure();
        float next = left + span * run.get(2).positionInMeasure();
        float top = h * Math.min(a.pageY(), b.pageY());
        float mx = left + span * mask.positionInMeasure(), my = h * mask.pageY();
        for (int attempt = 0; attempt < 3; attempt++) {
            float local = gap * (1 - .05f * attempt);
            if (!ruledOpeningHook(prepared, original, w, h, x, next, top, local)
                    && !openingHook(labels, prepared, original, w, h, x, next, top, local)) continue;
            var glyph = dyadPrefixInk(labels, prepared, original, w, h, left, start,
                    a.pageY() * h + a.staffStep() * local * .5f, local, true, true, true);
            if (glyph == null || !strokes && !doubleRun(run, prepared, original, w, h, left, span, local)) continue;
            float dx = (mx - glyph.upper().x()) / local;
            float dy = (my - glyph.upper().y()) / local;
            if (!(Math.hypot(dx, dy) < .3 || Math.hypot(dx + .5, dy - 1) < .3
                    || dy > 1.75f && dy < 2.2f && Math.abs(dx - (.88f - .58f * dy)) < .28f)) continue;
            if (!release.claim(mask, local)) return null;
            return new ScoreRestEvent(mask.measureIndex(), ((glyph.left() + glyph.right()) * .5f - left) / span,
                    (glyph.top() + glyph.bottom()) * .5f / h, (glyph.bottom() - glyph.top() + 1f) / h, 0, 1, .25);
        }
        return null;
    }

    // Repeated, equally beamed dyads give an independent written clock.
    // Use it only to reopen the rest glyph, never to change notes or beams.
    private static boolean repeatedColumns(List<ScoreNoteEvent> notes, float span, float gap) {
        if (notes.size() < 8 || notes.size() % 2 != 0 || notes.get(0).beamCount() != 2
                || notes.get(2).beamCount() != 1) return false;
        int a = notes.get(0).staffStep(), b = notes.get(1).staffStep();
        for (int i = 0; i < notes.size(); i += 2) {
            var n = notes.get(i);
            var m = notes.get(i + 1);
            if ((m.positionInMeasure() - n.positionInMeasure()) * span > .37f * gap
                    || i > 0 && (n.positionInMeasure() - notes.get(i - 2).positionInMeasure()) * span < 1.2f * gap
                    || Math.min(n.staffStep(), m.staffStep()) != Math.min(a, b)
                    || Math.max(n.staffStep(), m.staffStep()) != Math.max(a, b)
                    || n.beamCount() != m.beamCount() || n.beamCount() < 1 || n.beamCount() > 2
                    || n.stemDirection() < 0 || m.stemDirection() < 0
                    || n.augmentationDots() != 0 || m.augmentationDots() != 0
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0
                    || NoteOrnament.tremoloBeams(m.articulations()) != 0) return false;
        }
        return true;
    }

    // A model can assign two different flags to heads on one shaft.
    // Reopen only repeated, unornamented dyads, with independent evidence
    // for a short opening hook and the two closing continuous rails.
    private static boolean splitOpeningPair(List<ScoreNoteEvent> v, boolean alias, boolean clipped) {
        if (v.size()<8 || v.size()%2!=0) return false;
        int a=v.get(0).staffStep(), b=v.get(1).staffStep();
        boolean conflict=false;
        for (int j=0; j<v.size(); j+=2) {
            var n=v.get(j);
            var m=v.get(j+1);
            if (Math.abs(Math.min(n.staffStep(),m.staffStep())-Math.min(a,b))>(alias ? 1:0)
                    || Math.max(n.staffStep(),m.staffStep())!=Math.max(a,b)) return false;
            for (var q: List.of(n,m)) {
                if (q.stemDirection()<0 || q.beamCount()<1 && !(alias && j==2) || q.beamCount()>2 || q.augmentationDots()!=0
                        || j<4 && q.tiedFromPrevious() || NoteOrnament.tremoloBeams(q.articulations())!=0) return false;
            }
            if (alias && j==2 && Math.min(n.beamCount(),m.beamCount())==0 && Math.max(n.beamCount(),m.beamCount())!=1) return false;
            if (j>=4 && Math.max(n.beamCount(),m.beamCount())!=2) return false;
            if ((j<4 || clipped) && n.beamCount()!=m.beamCount()) conflict=true;
        }
        return alias || conflict;
    }

    private static boolean doubleRun(List<ScoreNoteEvent> notes, byte[] a, byte[] b,
            int w, int h, float left, float span, float gap) {
        float start=0, end=0, y0=0, y1=0, prior=0;
        for (int j=0; j<notes.size(); j+=2) {
            var n=notes.get(j);
            var m=notes.get(j+1);
            float x=left+span*(n.pageY()<m.pageY() ? n:m).positionInMeasure();
            float y=h*Math.min(n.pageY(),m.pageY());
            if ((m.positionInMeasure()-n.positionInMeasure())*span>.37f*gap
                    || j>0 && (x-prior<1.35f*gap || x-prior>4*gap)) return false;
            prior=x;
            if (j==4) {start=x; y0=y;}
            end=x;
            y1=y;
        }
        float slope=(y1-y0)/(end-start);
        if (start<gap || end+gap>=w || Math.abs(slope)>.2f || y0<gap*5 || y1<gap*5
                || y0>=h || y1>=h) return false;
        int first=Math.round(start+.9f*gap), last=Math.round(end+.35f*gap);
        for (int offset=Math.round(2.5f*gap); offset<=Math.round(4.2f*gap); offset++) {
            int pair=0;
            for (int x=first; x<=last; x++) {
                int y=Math.round(y0-offset+(x-start)*slope);
                int radius=Math.round(.33f*gap);
                if (depth(a,b,w,x,y,radius)<.44f*gap
                        || depth(a,b,w,x,y+Math.round(gap),radius)<.44f*gap) continue;
                if (!black(a,b,(y+Math.round(.5f*gap))*w+x)) pair++;
            }
            if (pair >= .58f*(last-first+1)) return true;
        }
        return false;
    }


    // A short secondary hook printed directly on a staff rule has no white
    // shoulder. Require a thickening attached to the first shaft only, a
    // narrow rule on both sides and a distinct continuous primary beam.
    static boolean ruledOpeningHook(byte[] a, byte[] b, int w, int h,
            float x, float next, float top, float gap) {
        return ruledOpeningHook(a,b,w,h,x,next,top,gap,false);
    }

    // Rectification can erase one sample of the rule beside the stem. Keep the
    // depth and rail thresholds, but cover the whole pixel at the probe edge.
    static boolean ruledOpeningHook(byte[] a, byte[] b, int w, int h,
            float x, float next, float top, float gap, boolean coverEdge) {
        return ruledOpeningHook(a,b,w,h,x,next,top,gap,coverEdge,false);
    }

    private static boolean ruledOpeningHook(byte[] a, byte[] b, int w, int h,
            float x, float next, float top, float gap, boolean coverEdge, boolean clipped) {
        if (a == null || b == null || a == b || a.length != (long) w*h || b.length != a.length
                || !(gap >= 9 && gap <= 26 && x >= gap && next + gap < w
                && next-x >= 2.2f*gap && next-x <= 4*gap && top > 5*gap && top < h)) return false;
        int radius = coverEdge ? (int)Math.ceil(.42f*gap) : Math.round(.42f*gap);
        for (int stem = Math.round(x+.40f*gap); stem <= Math.round(x+.9f*gap); stem++) {
            for (int y = Math.round(top-3*gap); y <= Math.round(top-1.7f*gap); y++) {
                int left = stem - Math.round(.56f*gap), near = stem + Math.round(.25f*gap);
                int end = stem + Math.round(.55f*gap), far = stem + Math.round(1.18f*gap);
                int l = depth(a,b,w,left,y,radius), r = depth(a,b,w,far,y,radius);
                if (coverEdge && l == 0) l = depth(a,b,w,left-1,y,radius);
                // When a clef clips a proved rest, a faint rule may remain
                // visible only after contrast correction. Keep the dark beam,
                // shaft and opposite flank mandatory on both exposures.
                if (clipped && l == 0 && r > 0) {
                    for (int j = y-radius; j <= y+radius; j++)
                        if ((a[j*w+left]&255)<125 && (b[j*w+left]&255)<155) l++;
                }
                if (l < 1 || r < 1 || Math.max(l,r) > .33f*gap) continue;
                int need = Math.max(Math.round(.45f*gap), Math.max(l,r)+Math.round(.24f*gap));
                int col = near;
                while (col <= end && depth(a,b,w,col,y,radius) >= need) col++;
                if (col <= end) continue;
                int shaft = 0;
                for (int j = y-Math.round(gap); j < y+gap; j++)
                    if (black(a,b,j*w+stem)) shaft++;
                if (shaft < 1.78f*gap) continue;
                int rail = 0;
                for (int j = y-Math.round(1.36f*gap); j <= y-Math.round(.55f*gap); j++) {
                    int hits=0;
                    for (int u=stem; u<next; u++) if (black(a,b,j*w+u)) hits++;
                    if (hits >= .85f*(next-stem)) rail++;
                }
                if (rail >= .35f*gap) return true;
            }
        }
        return false;
    }

    private static boolean black(byte[] a, byte[] b, int at) {
        return (a[at]&255) < 130 && (b[at]&255) < 125;
    }

    private static int depth(byte[] a, byte[] b, int w, int x, int y, int radius) {
        int count = 0;
        for (int j = y-radius; j <= y+radius; j++) if (black(a,b,j*w+x)) count++;
        return count;
    }

    private record RestLane(int bar, int staff, int count) {}
    private record Match(int x, float score) {}

    // Thresholding can split the lower hook or clip the tail of a repeated sign.
    // Compare all three parts with a complete local exemplar on the unchanged staff.
    static SixteenthRestDetector.Detection repeated(SixteenthRestDetector.Detection current,
            byte[] ink, int w, int h, List<MeasureRegion> bars) {
        if (current.rests().size() < 3 || ink == null || ink.length != (long) w * h) return current;
        var rows = new LinkedHashMap<RestLane, List<ScoreRestEvent>>();
        for (var r : current.rests()) {
            if (r.staffCount() != 2 || r.measureIndex() < 0 || r.measureIndex() >= bars.size()) continue;
            rows.computeIfAbsent(new RestLane(r.measureIndex(), r.staffIndex(), r.staffCount()),
                    k -> new ArrayList<>()).add(r);
        }
        List<ScoreRestEvent> result = null;
        long budget = 12_000_000;
        for (var row : rows.values()) {
            if (row.size() < 3 || row.size() > 32) continue;
            ScoreRestEvent seed = null;
            int shortSigns = 0;
            for (var r : row) {
                if (r.durationBeats() == .25 || r.durationBeats() == .5) shortSigns++;
                if (r.durationBeats() == .25 && seed == null) seed = r;
            }
            if (seed == null || shortSigns < 3) continue;
            var bar = bars.get(seed.measureIndex());
            int left = Math.round(w * bar.left()), right = Math.round(w * bar.right());
            int span = right - left, size = Math.round(h * seed.pageHeight());
            if (size < 22 || size > 96 || left < 0 || right > w || span < 2 * size) continue;
            int cx = left + Math.round(seed.positionInMeasure() * span);
            int top = Math.round(seed.pageY() * h) - size / 2;
            int radius = size / 4;
            if (cx < left + radius || cx >= right - radius || top < 0 || top + size >= h) continue;
            if (!twoHooks(ink, w, top, cx, radius, size)) continue;
            budget -= (long) span * size * (2 * radius + 1);
            if (budget < 0) break;
            var matches = new ArrayList<Match>();
            for (int x = left + radius; x < right - radius; x++) {
                float score = similarity(ink, w, top, cx, x, radius, size);
                if (score < .65f) continue;
                int last = matches.size() - 1;
                if (last < 0 || x - matches.get(last).x() > size * .36f)
                    matches.add(new Match(x, score));
                else if (score > matches.get(last).score()) matches.set(last, new Match(x, score));
            }
            if (matches.size() < 3 || matches.size() > 32) continue;
            for (var hit : matches) {
                ScoreRestEvent previous = null;
                for (var old : row) {
                    if (Math.abs(old.positionInMeasure() * span + left - hit.x()) < .28f * size) {
                        previous = old;
                        break;
                    }
                }
                if (previous != null && (previous.durationBeats() != .5 && previous.durationBeats() != 1
                        || Math.abs(previous.pageY() - seed.pageY()) * h > .3f * size)) continue;
                if (result == null) result = new ArrayList<>(current.rests());
                if (previous != null) result.remove(previous);
                result.add(new ScoreRestEvent(seed.measureIndex(), (hit.x() - left) / (float) span,
                        seed.pageY(), seed.pageHeight(), seed.staffIndex(), seed.staffCount()));
            }
        }
        return result == null ? current : SixteenthRestDetector.collected(result, current.dots());
    }

    private static boolean twoHooks(byte[] ink, int width, int top, int x, int radius, int size) {
        int[] pixels = new int[3], moments = new int[3];
        for (int band = 0; band < 3; band++) {
            for (int row = band * size / 3; row < (band + 1) * size / 3; row++) {
                int center = (top + row) * width + x;
                for (int dx = -radius; dx <= radius; dx++) {
                    if ((ink[center + dx] & 255) >= 144) continue;
                    pixels[band]++;
                    moments[band] += dx;
                }
            }
        }
        // Bulbs descend to the left; the last band is the much narrower tail.
        int area = (2 * radius + 1) * size / 3;
        return pixels[0] >= .19f * area && pixels[1] >= .19f * area
                && pixels[0] <= .7f * area && pixels[1] <= .7f * area
                && pixels[2] >= .055f * area && pixels[2] < .8f * Math.min(pixels[0], pixels[1])
                && (float) moments[0] / pixels[0] - (float) moments[1] / pixels[1] > .028f * size;
    }

    private static float similarity(byte[] ink, int width, int top, int seed, int x, int radius, int size) {
        float score = 0;
        for (int band = 0; band < 3; band++) {
            int a = 0, b = 0, shared = 0;
            for (int y = top + band * size / 3; y < top + (band + 1) * size / 3; y++) {
                for (int i = y * width - radius; i <= y * width + radius; i++) {
                    boolean ref = (ink[i + seed] & 255) < 144, match = (ink[i + x] & 255) < 144;
                    if (ref) a++;
                    if (match) b++;
                    if (ref && match) shared++;
                }
            }
            if (a < size * (band == 2 ? .45f : 1.2f) || b < a * .45f || b > a * 1.85f
                    || 2 * shared < .47f * (a + b)) return 0;
            score += 2f * shared / (a + b);
        }
        return score / 3;
    }

    record Subdivisions(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests) {}

    // A rest at a beam break can sit outside the staff. Verify the two bulbs
    // against the input raster before assigning the gap to the moving voice.
    static Subdivisions interiorSixteenths(
            List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests, List<MeasureRegion> measures,
            List<SixteenthRestDetector.Staff> staffs, byte[] ink, byte[] source, int w, int h) {
        if (ink == null || source == null || ink.length != (long) w * h || source.length != ink.length
                || (long) rests.size() * (notes.size() + staffs.size()) > 500_000) return null;
        ArrayList<ScoreNoteEvent> changed = null;
        ArrayList<ScoreRestEvent> corrected = null;
        for (int i = 0; i < rests.size(); i++) {
            var r = rests.get(i);
            if (r.kind() != ScoreRestEvent.Kind.LITERAL || r.measureIndex() < 0
                    || r.measureIndex() >= measures.size() || r.staffCount() > 2
                    || r.durationBeats() != .25 && r.durationBeats() != .5 && r.durationBeats() != 1) continue;
            var bar = measures.get(r.measureIndex());
            float span = (bar.right() - bar.left()) * w;
            float x = bar.left() * w + r.positionInMeasure() * span, y = r.pageY() * h;
            int left = -1, right = -1;
            float a = Float.MAX_VALUE, b = Float.MAX_VALUE;
            for (int k = 0; k < notes.size(); k++) {
                var n = notes.get(k);
                if (n.measureIndex() != r.measureIndex() || n.staffIndex() != r.staffIndex()
                        || n.staffCount() != r.staffCount()) continue;
                float dx = (n.positionInMeasure() - r.positionInMeasure()) * span;
                if (dx < 0 && -dx < a) { a = -dx; left = k; }
                if (dx >= 0 && dx < b) { b = dx; right = k; }
            }
            if (left < 0 || right < 0) continue;
            var before = notes.get(left);
            var after = notes.get(right);
            if (before.followingRestBeats() != 0 && before.followingRestBeats() != r.durationBeats()
                    || before.followingRestBeats() == .25) continue;
            float gap = 0;
            for (var s : staffs) {
                if (s.index() != r.staffIndex() || s.count() != r.staffCount()) continue;
                if (Math.abs(y - (s.top() + s.bottom()) * .5f) <= 5 * s.gap()
                        && s.top() >= bar.top() * h && s.bottom() <= bar.bottom() * h) {
                    gap = s.gap();
                    break;
                }
            }
            if (!subdivision(r, before, after, notes, span, gap)) continue;
            int center = confirmedPost(ink, source, w, x, y, gap, 145);
            // A printed accidental to the right can occupy the normal dot search.
            float margin = after.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY ? .70f : 1.85f;
            int stop = Math.round(x + Math.min(gap * 1.15f, b - margin * gap));
            if (center < 0 || !undottedPost(ink, source, w, h, x, center, gap, stop)) continue;
            if (changed == null) {
                changed = new ArrayList<>(notes);
                corrected = new ArrayList<>(rests);
            }
            changed.set(left, before.withoutAugmentationDots().withFollowingRest(.25f));
            corrected.set(i, sixteenth(r));
            if (r.staffCount() == 2)
                alignLowerRest(changed, corrected, r.measureIndex(), span, gap, h);
        }
        return changed == null ? null : new Subdivisions(changed, corrected);
    }

    // A group of beamed sixteenths can end in a rest before a new beam.
    // Require a third attack establishing a subdivision on one side of the gap.
    private static boolean subdivision(ScoreRestEvent r, ScoreNoteEvent before, ScoreNoteEvent after,
            List<ScoreNoteEvent> notes, float span, float gap) {
        float a = (r.positionInMeasure() - before.positionInMeasure()) * span;
        float b = (after.positionInMeasure() - r.positionInMeasure()) * span;
        if (!(gap >= 10 && gap <= 32 && a >= 1.38f * gap && a <= 3.2f * gap
                && b >= .80f * a && b <= (after.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        ? 1.25f : 1.85f) * a) || before.beamCount() != 2
                || after.beamCount() < 1 || after.beamCount() > 2 || before.crossStaffBeam()
                || after.crossStaffBeam() || before.tupletDivisor() != 1 || after.tupletDivisor() != 1
                || before.augmentationDots() > 1 || after.leadingRestBeats() != 0
                || before.stemDirection() * after.stemDirection() < 0
                || ScoreNoteTiming.grace(before) || ScoreNoteTiming.grace(after)) return false;
        boolean aligned = false;
        for (var n : notes) {
            if (n == before || n == after || n.measureIndex() != r.measureIndex()
                    || n.staffIndex() != r.staffIndex() || n.staffCount() != r.staffCount()) continue;
            float left = (before.positionInMeasure() - n.positionInMeasure()) * span;
            float right = (n.positionInMeasure() - after.positionInMeasure()) * span;
            if (Math.abs(left) < .65f * gap || left < 0 && right < -.65f * gap) return false;
            if (n.beamCount() != 2 || n.crossStaffBeam() || n.tupletDivisor() != 1
                    || n.augmentationDots() != 0 || ScoreNoteTiming.grace(n)
                    || n.stemDirection() * before.stemDirection() < 0) continue;
            if (Math.abs(left - a) <= .24f * gap || after.beamCount() == 2
                    && Math.abs(right - a) <= .24f * gap) aligned = true;
        }
        return aligned;
    }

    private static void alignLowerRest(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            int m, float span, float gap, int height) {
        // A high bass chord can pull its preceding eighth rest onto the treble
        // staff. Require simultaneous upper quarters and a complete bass tail.
        int index = -1;
        for (int i = 0; i < rests.size(); i++) {
            var r = rests.get(i);
            if (r.measureIndex() != m || r.durationBeats() == .25 && r.staffIndex() == 0) continue;
            if (index >= 0 || r.durationBeats() != .5 || r.isFullMeasure() || r.staffIndex() != 0) return;
            index = i;
        }
        if (index < 0) return;
        var rest = rests.get(index);
        int upper = 0, lower = 0;
        float attack = -1;
        boolean held = false;
        for (var n : notes) {
            if (n.measureIndex() != m) continue;
            if (n.staffCount() != 2 || n.crossStaffBeam() || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n))
                return;
            float dx = (n.positionInMeasure() - rest.positionInMeasure()) * span / gap;
            if (n.staffIndex() == 0) {
                if (dx < -.65f) continue;
                if (Math.abs(dx) > .35f || n.unbeamedDurationBeats() != 1 || n.beamCount() != 0
                        || n.augmentationDots() != 0 || (rest.pageY() - n.pageY()) * height < 2 * gap)
                    return;
                upper++;
            } else if (dx < -1) {
                if (n.beamCount() != 0 || n.unbeamedDurationBeats() != 2 || n.augmentationDots() != 0
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0) return;
                held = true;
            } else {
                if (dx < 2 || dx > 5 || n.beamCount() != 1 || n.augmentationDots() != 0
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || lower > 0 && Math.abs(dx - attack) > .35f) return;
                attack = dx;
                lower++;
            }
        }
        if (!held || upper < 2 || lower < 2) return;
        rests.set(index, new ScoreRestEvent(m, rest.positionInMeasure(), rest.pageY(),
                rest.pageHeight(), 1, 2, .5));
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() == m && n.staffIndex() == 1 && n.positionInMeasure() > rest.positionInMeasure())
                notes.set(i, n.withLeadingRest(.5f));
        }
    }
}
