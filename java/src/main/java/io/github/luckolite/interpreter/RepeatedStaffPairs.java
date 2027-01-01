// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.*;

import java.util.ArrayList;
import java.util.List;

/** Recover fragmented piano systems between two established, regularly spaced grand staffs. */
final class RepeatedStaffPairs {
    private RepeatedStaffPairs() {}

    static void recover(List<SystemRun> systems, byte[] labels, byte[] gray, byte[] source,
            int w, int h, SelectedMeasureOrigins origins) {
        if (gray == null || source == null || source.length != gray.length || systems.size() < 5
                || systems.size() > 64 || systems.stream().anyMatch(r -> r.members.size() > 2)) return;
        var steps = new ArrayList<Integer>();
        for (int i = 1; i < systems.size(); i++) {
            var a = systems.get(i - 1);
            var b = systems.get(i);
            if (a.members.size() == 2 && b.members.size() == 2)
                steps.add(b.top - a.top);
        }
        if (steps.size() < 2) return;
        steps.sort(Integer::compareTo);
        int step = steps.get(steps.size() / 2);
        if (steps.stream().filter(s -> Math.abs(s - step) < step * .045f).count() < 2) return;

        int before = -1;
        for (int after = 0; after < systems.size(); after++) {
            var next = systems.get(after);
            if (next.members.size() != 2) continue;
            int start = before + 1;
            before = after;
            if (start == 0 || start == after) continue;
            var prev = systems.get(start - 1);
            int distance = next.top - prev.top;
            if (step <= 0 || distance <= 0) continue;
            int intervals = Math.round(distance / (float) step);
            if (intervals < 1 || intervals > 4 || Math.abs(intervals * step - distance) > .05f * step) continue;
            float gap = (prev.firstStaff.gap() + next.firstStaff.gap()) * .5f;
            if (!(gap >= 7 && gap <= 22) || step < 19 * gap || step > 38 * gap
                    || Math.abs(prev.firstStaff.slope()) > .004f || Math.abs(next.firstStaff.slope()) > .004f
                    || Math.abs(prev.firstStaff.gap() - next.firstStaff.gap()) > .16f * gap) continue;
            var fragments = systems.subList(start, after);
            if (intervals == 1) {
                // A short spurious row in the whitespace between systems can be a lyric or ornament.
                if (fragments.size() != 1) continue;
                var frag = fragments.get(0);
                if (frag.boundaries.size() != 2 || frag.boundaries.get(1) - frag.boundaries.get(0) > 8 * gap
                        || frag.gap >= .7f * gap || frag.top <= prev.bottom || frag.bottom >= next.top
                        || !weakRails(labels, w, frag) || !isolatedSymbol(labels, w, h, frag)) continue;
                fragments.clear();
                before = --after;
                continue;
            }
            int offset = prev.lastStaff.top() - prev.top;
            if (offset < 8 * gap || offset > 15 * gap || Math.abs(next.lastStaff.top() - next.top - offset) > gap
                    || fragments.stream().anyMatch(f -> f.top <= prev.bottom || f.bottom >= next.top
                        || f.gap > 1.2f * gap || f.members.size() != 1)) continue;
            var recovered = new ArrayList<SystemRun>();
            for (int i = 1; i < intervals; i++) {
                int top = prev.top + Math.round(distance * (float) i / intervals);
                var pair = pair(labels, gray, source, w, h, top, top + offset, gap);
                if (pair == null) break;
                recovered.add(pair);
            }
            if (recovered.size() != intervals - 1) continue;
            // Do not replace a separate staff with independently supported rails.
            if (fragments.stream().anyMatch(f -> recovered.stream().noneMatch(pair ->
                    pair.members.stream().anyMatch(m -> Math.abs(m.top() - f.top) <= 2.5f * gap))
                    && !weakRails(labels, w, f))) continue;
            if (origins != null) for (var pair : recovered) for (var staff : pair.members) {
                int[] rows = new int[5];
                for (int k = 0; k < 5; k++) rows[k] = Math.round(staff.top() + k * staff.gap());
                origins.born(staff, rows, staff.gap(), staff.left(), staff.right(), 0, staff.track());
                origins.member(staff, staff.gap(), staff.left(), staff.right(), 0, staff.track()).recoveredStaffPair = true;
            }
            fragments.clear();
            systems.addAll(start, recovered);
            before = after = start + recovered.size();
        }
    }

    // A horizontal scan seam breaks otherwise continuous bars on a shared line.
    // Require the break in several distinct aligned bars, not merely similar spacing.
    static boolean interrupted(SystemRun previous, StaffRun lower, byte[] gray, byte[] source, int w, int h) {
        if (previous.members.size() != 1 || gray == null || source == null || source.length != gray.length) return false;
        var upper = previous.firstStaff;
        float gap = Math.max(upper.gap(), lower.gap());
        int distance = lower.top() - upper.bottom();
        var a = upper.boundaries();
        var b = lower.boundaries();
        if (!(gap >= 7 && gap <= 32) || distance < gap * 4 || distance > gap * 12
                || Math.abs(upper.gap() - lower.gap()) > gap * .22f
                || a.size() < 5 || b.size() < 5 || a.size() > 40 || b.size() > 40) return false;
        int matched = 0, last = -w, seam = 0;
        for (int i = 1, j = 1; i + 1 < a.size(); i++) {
            int x = a.get(i);
            if (x - last < 5 * gap) continue;
            while (j + 1 < b.size() && b.get(j) < x - gap) j++;
            if (j + 1 >= b.size() || Math.abs(b.get(j) - x) > gap) continue;
            int span = interruptedSpan(upper, lower, gray, source, w, h, x, b.get(j), gap);
            if (span == 0 || matched > 0 && Math.abs(span - seam) > .6f * gap) continue;
            if (++matched == 3) return true;
            seam = span;
            last = x;
            j++;
        }
        return false;
    }

    private static int interruptedSpan(StaffRun upper, StaffRun lower, byte[] gray, byte[] source,
            int w, int h, int x, int other, float gap) {
        int top = Math.round(upper.bottom() + upper.slope() * (x - w * .5f));
        int bottom = Math.round(lower.top() + lower.slope() * (other - w * .5f));
        if (upper.track() != null) top = Math.round(upper.track().at(x)[0]);
        if (lower.track() != null) {
            float[] pitch = lower.track().at(other);
            bottom = Math.round(pitch[0] - 4 * pitch[1]);
        }
        int radius = Math.round(.35f * gap), flank = Math.round(.65f * gap);
        if (top < 0 || bottom >= h || bottom - top < 4 * gap || bottom - top > 12 * gap
                || Math.min(x, other) < radius + flank || Math.max(x, other) + radius + flank >= w) return 0;
        int breaks = 0, longest = 0, run = 0, end = 0;
        for (int y = top; y <= bottom; y++) {
            int at = y * w + x + Math.round((other - x) * (y - top) / (float) (bottom - top));
            boolean stroke = false;
            for (int p = at - radius; p <= at + radius; p++) {
                int ink = source[p] & 255;
                if (ink < RAW_BARLINE_DARK && (gray[p] & 255) < RAW_BARLINE_DARK
                        && (source[p - flank] & 255) >= ink + 15 && (source[p + flank] & 255) >= ink + 15) {
                    stroke = true;
                    break;
                }
            }
            if (stroke) run = 0;
            else {
                breaks++;
                if (++run > longest) {
                    longest = run;
                    end = y;
                }
            }
        }
        return longest >= .8f * gap && longest <= 2.65f * gap && breaks - longest < 1.55f * gap
                && end - longest - top >= .65f * gap && bottom - end >= .65f * gap ? longest : 0;
    }


    // Note recognition has a separate row detector. Reuse the verified pair only
    // where it split those same rows into a group of smaller competing fragments.
    static void resolveFragments(List<OmrScoreInterpreter.Staff> decoded,
            List<List<SelectedMeasureOrigins.PhysicalMember>> systems) {
        for (var pair : systems) {
            if (pair.size() != 2 || !pair.get(0).recoveredStaffPair || !pair.get(1).recoveredStaffPair) continue;
            var upper = pair.get(0);
            var lower = pair.get(1);
            for (int i = 0; i < decoded.size(); i++) {
                var first = decoded.get(i);
                if (first.index != 0 || first.count < 3 || first.count > 4 || i + first.count > decoded.size()
                        || Math.abs(first.top - upper.rows[0]) > 4 * upper.gap) continue;
                var group = decoded.subList(i, i + first.count);
                var last = group.get(group.size() - 1);
                if (Math.abs(last.bottom - lower.rows[4]) > 4 * lower.gap
                        || group.stream().noneMatch(f -> Math.abs(f.top - upper.rows[0]) <= upper.gap)
                        || group.stream().noneMatch(f -> Math.abs(f.top - lower.rows[0]) <= lower.gap)
                        || group.stream().noneMatch(f -> f.gap < .85f * upper.gap)) continue;
                group.clear();
                for (int k = 0; k < pair.size(); k++) {
                    var frame = pair.get(k);
                    var staff = new OmrScoreInterpreter.Staff(frame.rows[0], frame.rows[4], frame.gap);
                    staff.pitchTrack = frame.track;
                    staff.index = k;
                    staff.count = 2;
                    decoded.add(i + k, staff);
                }
                break;
            }
        }
    }

    private static boolean isolatedSymbol(byte[] labels, int w, int h, SystemRun row) {
        int left = Math.max(0, row.boundaries.get(0) - Math.round(row.gap));
        int right = Math.min(w - 1, row.boundaries.get(1) + Math.round(row.gap));
        int symbols = 0;
        for (int y = Math.max(0, row.top - Math.round(row.gap)); y <= Math.min(h - 1, row.bottom + row.gap); y++) {
            for (int x = left; x <= right; x++) {
                byte mark = labels[y * w + x];
                if (mark == NOTEHEAD || mark == CLEF_OR_KEY) return false;
                if (mark == SYMBOL) symbols++;
            }
        }
        return symbols >= row.gap * row.gap;
    }

    private static boolean weakRails(byte[] labels, int width, SystemRun row) {
        for (int y = row.top; y <= row.bottom; y++) {
            int count = 0;
            for (int x = 0; x < width; x++) if (labels[y * width + x] == STAFF) count++;
            if (count >= width * .18f) return false;
        }
        return true;
    }

    private record Rail(int top, int bottom, float gap) {
        StaffRun member(List<Integer> cuts, byte[] gray, int w, int h) {
            return new StaffRun(top, bottom, gap, cuts.get(0), cuts.get(cuts.size() - 1), cuts, 0,
                    StaffPitchTrack.detectForMeasures(gray, w, h, top, bottom, gap));
        }
    }

    private static Rail rails(byte[] labels, int w, int h, int expected, float gap) {
        int from = expected - Math.round(gap), to = expected + Math.round(6 * gap);
        if (from < 0 || to >= h) return null;
        int[] counts = new int[to - from + 1];
        for (int y = from; y <= to; y++)
            for (int x = 0; x < w; x++) if (labels[y * w + x] == STAFF) counts[y - from]++;
        float best = 0;
        Rail winner = null;
        int reach = Math.round(.65f * gap);
        for (int top = expected - reach; top <= expected + reach; top++) {
            for (int span = Math.round(gap * 3.6f); span <= Math.round(gap * 4.4f); span++) {
                int strength = 0;
                for (int i = 0; i < 5; i++) {
                    int y = top - from + Math.round(i * span * .25f);
                    int vote = Math.max(counts[y], Math.max(counts[y - 1], counts[y + 1]));
                    if (vote < w * .15f) { strength = 0; break; }
                    strength += vote;
                }
                float score = strength - w * (.4f * Math.abs(top - expected) + 1.5f * Math.abs(span * .25f - gap)) / gap;
                if (score > best) {
                    best = score;
                    winner = new Rail(top, top + span, span * .25f);
                }
            }
        }
        return winner;
    }

    private static SystemRun pair(byte[] labels, byte[] gray, byte[] source, int w, int h,
            int top, int lowerTop, float gap) {
        Rail u = rails(labels, w, h, top, gap), l = rails(labels, w, h, lowerTop, gap);
        if (u == null || l == null || Math.abs(u.gap - l.gap) > gap * .16f) return null;
        int first = u.bottom + Math.round(gap * .5f), last = l.top - Math.round(gap * .5f);
        var cuts = new ArrayList<Integer>();
        int best = 0, radius = Math.max(1, Math.round(gap * .26f));
        for (int x = radius; x < w - radius; x++) {
            int stems = 0;
            for (int y = first; y <= last; y++) if (labels[y * w + x] == STEM_OR_REST) stems++;
            if (stems < .75f * (last - first + 1)) continue;
            int upper = support(gray, source, w, x, radius, u.top, u.bottom);
            int gutter = support(gray, source, w, x, radius, first, last);
            int lower = support(gray, source, w, x, radius, l.top, l.bottom);
            if (upper < .78f * (u.bottom - u.top) || lower < .78f * (l.bottom - l.top)
                    || gutter < .88f * (last - first)) continue;
            int score = stems + upper + gutter + lower;
            if (cuts.isEmpty() || x - cuts.get(cuts.size() - 1) > gap * 2) {
                cuts.add(x);
                best = score;
            } else if (score > best) {
                cuts.set(cuts.size() - 1, x);
                best = score;
            }
        }
        if (cuts.size() < 5 || cuts.size() > 32 || cuts.get(cuts.size() - 1) - cuts.get(0) < .75f * w) return null;
        var bars = List.copyOf(cuts);
        var result = new SystemRun(u.member(bars, gray, w, h));
        result.lastStaff = l.member(bars, gray, w, h);
        result.bottom = l.bottom;
        result.members.add(result.lastStaff);
        result.gap = .5f * (u.gap + l.gap);
        return result;
    }

    private static int support(byte[] gray, byte[] source, int w, int x, int radius, int top, int bottom) {
        int hits = 0;
        for (int y = top; y <= bottom; y++) {
            int at = y * w + x;
            for (int p = at - radius; p <= at + radius; p++) {
                if ((gray[p] & 255) < 175 && (source[p] & 255) < 175) {
                    hits++;
                    break;
                }
            }
        }
        return hits;
    }
}
