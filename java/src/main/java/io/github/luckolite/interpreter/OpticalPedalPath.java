// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import java.util.function.IntUnaryOperator;
import static io.github.luckolite.interpreter.PlayingTechniqueDetector.Staff;
import static io.github.luckolite.interpreter.PedalBracketAnchors.Hook;

/** Printed pedal paths, independent of damper playback. Every vertex needs a written owner. */
final class OpticalPedalPath {
    static final String SOURCE = "printed-pedal-path-v1";
    private static final String PREFIX = "pedal-path-v1:";
    private record Box(int l, int t, int r, int b) {
        int width() { return r - l; }
        int height() { return b - t; }
        Box union(Box other) {
            return new Box(Math.min(l, other.l), Math.min(t, other.t), Math.max(r, other.r), Math.max(b, other.b));
        }
    }
    private record Sign(Box box, int kind) {
        float x() { return box.l + box.width() * (kind == 2 ? .5f : .32f); }
    }
    private record Rail(Box box, boolean start, boolean stop, List<Float> changes) {}
    private record Point(String style, Hook column, float x) {}
    private record Open(Staff staff, Rail rail, List<Point> points, int lastMeasure) {}

    static ScorePageInterpretation capture(ScorePageInterpretation score, byte[] gray, int width,
            int height, List<Staff> staffs, PrintedPedalGlyphs reader, int page) {
        if (gray == null || width < 1 || height < 1 || gray.length != (long) width * height
                || staffs.size() > 512 || score.measures().isEmpty()) return score;
        var events = new ArrayList<>(score.expressiveEvents());
        var components = new PrintedInkComponents();
        var pending = new HashMap<Integer, Open>();
        for (var staff : staffs) {
            float g = staff.gap();
            if (!Float.isFinite(g + staff.top() + staff.bottom()) || g < 7 || g > height / 8f
                    || staff.top() >= staff.bottom() || staff.index() < 0 || staff.index() >= staff.count()) continue;
            int top = Math.max(0, (int) (staff.bottom() + .5f * g));
            int limit = Math.min(height, (int) (staff.bottom() + 12 * g));
            for (var other : staffs) if (other.top() > staff.bottom())
                limit = Math.min(limit, (int) (other.top() - .5f * g));
            final int bottom = limit;
            if (bottom - top < g) continue;
            var boxes = new ArrayList<Box>();
            var rails = new ArrayList<Rail>();
            if (!components.scan(gray, width, 0, top, width, bottom, 164, (l,t,r,b,n) -> {
                if (t <= top || b >= bottom || n < 3) return true;
                var box = new Box(l,t,r,b);
                if (box.width() >= 4 * g && box.height() <= 2 * g + box.width() * .15f) {
                    Rail rail = rail(gray, width, box, g);
                    if (rail != null) rails.add(rail);
                } else if (box.height() <= 3.3f * g && box.width() <= 5.8f * g) boxes.add(box);
                return boxes.size() < 512 && rails.size() < 64;
            })) continue;
            boxes.sort(Comparator.comparingInt(Box::l));
            var signs = signs(boxes, reader, gray, width, g);
            rails.sort(Comparator.comparingInt(r -> r.box.l));
            Open prior = pending.remove(staff.index());
            var consumed = new HashSet<Sign>();
            for (int i = 0; i < rails.size(); i++) {
                Rail rail = rails.get(i);
                Sign sign = rail.start ? null : adjacent(signs, rail.box, g, false);
                if (rail.start && rail.stop && rail.changes.isEmpty()) continue; // legacy bracket
                var points = new ArrayList<Point>();
                if (rail.start || sign != null) {
                    float x = sign == null ? rail.box.l : sign.x();
                    if (!add(points, sign == null ? "start:1:100" : opening(sign, true),
                            x, true, score, staff, width, height)) continue;
                } else if (prior != null && prior.staff.count() == staff.count()
                        && Math.abs(prior.staff.gap() - g) <= .2f*g
                        && prior.staff.bottom() < staff.top()
                        && Math.abs((prior.rail.box.b - prior.staff.bottom()) / prior.staff.gap()
                                - (rail.box.b - staff.bottom()) / g) < .6f) {
                    Hook seam = PedalBracketAnchors.geometryEndpoint(score, rail.box.l, staff, width, height, true);
                    if (seam == null || seam.kind() != 0 || seam.measure() != prior.lastMeasure) continue;
                    points.addAll(prior.points);
                    points.add(new Point("continue:1:100", seam, rail.box.l));
                    prior = null;
                } else continue;
                if (!changes(points, rail, score, staff, width, height)) continue;
                Sign lift = rail.stop ? null : adjacent(signs, rail.box, g, true);
                if (!rail.stop && lift == null) {
                    Hook end = PedalBracketAnchors.geometryEndpoint(score, rail.box.r - 1, staff, width, height, false);
                    if (end == null) continue;
                    if (end.kind() == 0 && end.measure() < score.measures().size()
                            && score.measures().get(end.measure()).top() > staff.bottom() / height) {
                        pending.put(staff.index(), new Open(staff, rail, points, end.measure()));
                        continue;
                    }
                    if (i + 1 == rails.size()) continue;
                    var next = rails.get(i + 1);
                    float space = next.box.l - rail.box.r;
                    if (next.start || !next.stop || space < g || space > 16*g
                            || Math.abs(next.box.b - rail.box.b) > .18f*g
                            || adjacent(signs, next.box, g, false) != null) continue;
                    if (boxes.stream().anyMatch(b -> b.l >= next.box.l - space && b.l < next.box.l
                            && b.b > next.box.b - g && b.t < next.box.b + g)) continue;
                    points.add(new Point("discontinue:1:100", end, rail.box.r - 1));
                    if (!add(points, "resume:1:100", next.box.l, true, score, staff, width, height)
                            || !changes(points, next, score, staff, width, height)) continue;
                    rail = next;
                    i++;
                }
                if (!add(points, lift == null ? "stop:1:100" : "stop:1:110",
                        lift == null ? rail.box.r - 1 : lift.x(), false, score, staff, width, height)) continue;
                if (retain(events, points, staff, page, width, rail.box.b)) {
                    if (sign != null) consumed.add(sign);
                    if (lift != null) consumed.add(lift);
                }
            }
            // A lone letter, dynamic or script capital is never sufficient.
            for (int i = 0; i + 1 < signs.size(); i++) {
                var start = signs.get(i);
                var end = signs.get(i + 1);
                if (start.kind < 3 || end.kind != 2 || consumed.contains(start) || consumed.contains(end)
                        || end.box.l - start.box.r < g || Math.abs(end.box.b - start.box.b) > .5f*g
                        || rails.stream().anyMatch(r -> r.box.r > start.box.r && r.box.l < end.box.l)) continue;
                var points = new ArrayList<Point>();
                if (add(points, opening(start, false), start.x(), true, score, staff, width, height)
                        && add(points, "stop:1:010", end.x(), false, score, staff, width, height))
                    retain(events, points, staff, page, width, start.box.b);
            }
        }
        return events.equals(score.expressiveEvents()) ? score : score.withExpressiveEvents(events);
    }

    private static String opening(Sign s, boolean line) {
        return (s.kind >= 4 ? "sostenuto" : "start") + ":1:" + (line ? "1" : "0")
                + (s.kind == 3 || s.kind == 5 ? "11" : "10");
    }

    private static Sign adjacent(List<Sign> signs, Box rail, float gap, boolean end) {
        Sign match = null;
        for (var sign : signs) {
            float distance = end ? sign.box.l - rail.r : rail.l - sign.box.r;
            if ((sign.kind == 2) != end || distance < 0 || distance > gap * 1.3f
                    || Math.abs(sign.box.b - rail.b) > gap * .55f) continue;
            if (match != null) return null;
            match = sign;
        }
        return match;
    }

    private static List<Sign> signs(List<Box> boxes, PrintedPedalGlyphs reader, byte[] gray, int width, float gap) {
        var signs = new ArrayList<Sign>();
        for (int i = 0; i < boxes.size(); i++) {
            Box b = boxes.get(i);
            if (b.height() < gap * 1.15f || b.width() < gap * .7f) continue;
            // Include the trailing script and period before matching a capital as a short sign.
            int j = i + 1;
            for (; j < boxes.size() && j <= i + 5; j++) {
                var next = boxes.get(j);
                if (next.l - b.r > gap * .42f || next.t > b.b || next.b < b.t
                        || next.r - b.l > gap * 6) break;
                b = b.union(next);
            }
            var match = reader.styles.templateMatch(gray, width,
                    new PortableNoteOrnaments.Bounds(b.l, b.t, b.r, b.b));
            if (match.score() < .54f || match.margin() < .10f) continue;
            signs.add(new Sign(b, match.kind()));
            i = j - 1;
        }
        return signs;
    }

    /** Thin baseline with short upturned ends and zero or more complete inverted Vs. */
    private static Rail rail(byte[] gray, int width, Box b, float gap) {
        int n = b.width(), edge = Math.max(2, Math.round(.26f * gap));
        int[] floor = new int[n], roof = new int[n];
        for (int x = 0; x < n; x++) {
            int y = b.b - 1;
            while (y >= b.t && (gray[y * width + b.l + x] & 255) >= 165) y--;
            if (y < b.t) return null;
            floor[x] = y;
            while (y > b.t && (gray[(y - 1) * width + b.l + x] & 255) < 165) y--;
            roof[x] = y;
        }
        double slope = (floor[n - 1] - floor[0]) / (double) (n - 1);
        if (Math.abs(slope) > .15) return null;
        double left = 0, right = 0;
        double[] rise = new double[n];
        for (int x = 0; x < n; x++) {
            rise[x] = floor[0] + x * slope - floor[x];
            if (rise[x] < -Math.max(1.5, gap * .10) || rise[x] > 1.7 * gap) return null;
            if (x < edge) left = Math.max(left, floor[x] - roof[x]);
            else if (x >= n - edge) right = Math.max(right, floor[x] - roof[x]);
            else if (floor[x] - roof[x] > Math.max(2, gap * .24)) return null;
        }
        if (left > 1.8 * gap || right > 1.8 * gap) return null;
        var changes = new ArrayList<Float>();
        double noise = Math.max(1.2, gap * .1);
        for (int x = edge; x < n - edge; x++) {
            if (rise[x] <= noise) continue;
            int a = x - 1, peak = x;
            while (x < n - edge && rise[x] > noise) {
                if (rise[x] > rise[peak]) peak = x;
                x++;
            }
            int l = peak - a, r = x - peak;
            if (rise[peak] < .45 * gap || Math.min(l,r) < .26 * gap || Math.max(l,r) > 1.8 * gap
                    || Math.max(l,r) > 2 * Math.min(l,r) || x >= n - edge || changes.size() >= 24) return null;
            for (int k = a; k <= x; k++) {
                double expected = k < peak ? rise[a] + (rise[peak] - rise[a]) * (k-a)/l
                        : rise[x] + (rise[peak] - rise[x]) * (x-k)/r;
                if (Math.abs(expected - rise[k]) > Math.max(1.5, gap * .12)) return null;
            }
            changes.add((float) b.l + peak);
        }
        return new Rail(b, left >= gap * .4, right >= gap * .4, changes);
    }

    private static boolean changes(List<Point> points, Rail rail, ScorePageInterpretation score,
            Staff staff, int width, int height) {
        for (float x : rail.changes)
            if (!add(points, "change:1:100", x, true, score, staff, width, height)) return false;
        return true;
    }

    private static boolean add(List<Point> points, String style, float x, boolean start,
            ScorePageInterpretation score, Staff staff, int width, int height) {
        Hook hook = PedalBracketAnchors.geometryEndpoint(score, x, staff, width, height, start);
        if (hook == null) return false;
        points.add(new Point(style, hook, x));
        return true;
    }

    private static boolean retain(List<ScoreExpressiveEvent> events, List<Point> points,
            Staff staff, int page, int width, int row) {
        String id = SOURCE + ":" + page + ":" + staff.index() + ":" + row + ":" + points.get(0).x;
        if (points.size() > 30) return false;
        // Guide targets are capped at 256 bytes. Keep remappable measure IDs separate.
        var targets = new StringJoiner(";", PREFIX, "");
        var styles = new StringJoiner(";");
        var evidence = new ArrayList<ScoreExpressiveEvent.Evidence>();
        var seen = new HashSet<Hook>();
        for (var point : points) {
            var h = point.column;
            if (!seen.add(h)) return false;
            targets.add(Integer.toString(h.measure(), 36));
            styles.add(point.style + ":" + h.kind() + ":" + Float.floatToIntBits(h.position())
                    + ":" + Float.floatToIntBits(h.tolerance()));
            evidence.add(new ScoreExpressiveEvent.Evidence(SOURCE, page, point.x / width,
                    staff.index(), staff.count(), ""));
        }
        if (events.stream().anyMatch(e -> e.eventId().equals(id))) return false;
        // Only a glyph on this physical staff row can be the same sign.
        events.removeIf(e -> e.staffIndex() == staff.index() && e.staffCount() == staff.count()
                && sameSign(e, points, row, page, staff.gap()));
        events.add(new ScoreExpressiveEvent(id, ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION,
                Optional.empty(), Optional.empty(), ScoreExpressiveEvent.Scope.UNRESOLVED,
                staff.index(), staff.count(), Optional.of(targets.toString()),
                ScoreExpressiveEvent.Strength.UNSPECIFIED, styles.toString(), evidence));
        return true;
    }

    private static boolean sameSign(ScoreExpressiveEvent event, List<Point> points,
            int row, int page, float gap) {
        if (!event.eventId().startsWith("printed-pedal-glyph:" + page + ":")) return false;
        var fields = event.eventId().split(":");
        if (fields.length != 5) return false;
        try {
            boolean down = fields[2].equals("1");
            var point = points.get(down ? 0 : points.size() - 1);
            float dy = row - Integer.parseInt(fields[4]);
            return point.style.charAt(point.style.length() - 2) == '1'
                    && dy > .6f * gap && dy < 3.8f * gap
                    && Math.abs(Integer.parseInt(fields[3]) - point.x) < 2 * gap;
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    static boolean owns(ScoreExpressiveEvent event) {
        return event.kind() == ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION
                && event.targetEventId().orElse("").startsWith(PREFIX)
                && event.evidence().stream().allMatch(e -> e.sourceId().equals(SOURCE)
                    && e.staffIndex() == event.staffIndex() && e.staffCount() == event.staffCount());
    }

    static String remap(ScoreExpressiveEvent event, IntUnaryOperator map) {
        var result = new StringJoiner(";", PREFIX, "");
        for (String target : event.targetEventId().orElseThrow().substring(PREFIX.length()).split(";")) {
            result.add(Integer.toString(map.applyAsInt(Integer.parseInt(target, 36)), 36));
        }
        return result.toString();
    }

    /** Resolve all columns against the final written clock, or omit the entire uncertain path. */
    static List<ScoreExpressiveEvent> expand(ScoreExpressiveEvent event, ScorePageInterpretation score,
            ScoreMeterMap meter) {
        String[] targets = event.targetEventId().orElseThrow().substring(PREFIX.length()).split(";", -1);
        String[] styles = event.qualifierText().split(";", -1);
        if (targets.length != styles.length || targets.length != event.evidence().size() || targets.length < 2)
            return List.of();
        var result = new ArrayList<ScoreExpressiveEvent>();
        ScoreAnchor previous = null;
        for (int i = 0; i < targets.length; i++) {
            String[] f = styles[i].split(":", -1);
            if (f.length != 6) return List.of();
            Hook h;
            try {
                h = new Hook(Integer.parseInt(targets[i], 36), Integer.parseInt(f[3]),
                        Float.intBitsToFloat(Integer.parseInt(f[4])), Float.intBitsToFloat(Integer.parseInt(f[5])));
            } catch (IllegalArgumentException malformed) {
                return List.of();
            }
            var at = PedalBracketAnchors.anchor(h, score, event.staffIndex(), event.staffCount(), meter);
            if (at.isEmpty() || previous != null && previous.compareTo(at.get()) >= 0) return List.of();
            previous = at.get();
            var proof = event.evidence().get(i);
            result.add(new ScoreExpressiveEvent(event.eventId() + ":" + i, event.kind(), at, Optional.empty(),
                    ScoreExpressiveEvent.Scope.PART, event.staffIndex(), event.staffCount(), Optional.empty(),
                    event.strength(), f[0] + ":" + f[1] + ":" + f[2], List.of(new ScoreExpressiveEvent.Evidence(
                            "printed-pedal-direction-v1", proof.pageIndex(), proof.visualX(),
                            event.staffIndex(), event.staffCount(), ""))));
        }
        return result;
    }
}
