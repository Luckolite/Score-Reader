// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Preserve printed bows across rising grand-staff runs and the opposing bass return.
 * Classification waits for joined part ownership. Separate parts cannot share a slur. */
final class RisingCrossStaffSlurs {
    private RisingCrossStaffSlurs() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] raw, byte[] ready,
            int width, int height) {
        var source = score.slurSource();
        var notes = score.notes();
        if (!source.hasOriginalOwners() || source.noteOrigins().size() != notes.size()
                || raw == null || ready == null || raw == ready || width < 1 || height < 1
                || raw.length != (long) width * height || raw.length != ready.length) return score;
        var candidates = new ArrayList<>(source.candidates());
        for (int i = 0; i < notes.size(); i++) {
            var a = notes.get(i);
            if (a.staffIndex() != 1 || !regular(a) || a.beamCount() != 2 || a.stemDirection() == 0
                    || a.measureIndex() < 0 || a.measureIndex() >= score.measures().size()) continue;
            var bar = score.measures().get(a.measureIndex());
            float g = (bar.bottom() - bar.top()) * height / 20;
            float span = (bar.right() - bar.left()) * width;
            if (!(g >= 10 && g <= 32 && span > g * 6)) continue;
            boolean rising = a.stemDirection() > 0;
            int last = end(notes, i, span, g, rising, height);
            if (last < 0) continue;
            var firstOrigin = source.noteOrigins().get(i).orElse(null);
            var lastOrigin = source.noteOrigins().get(last).orElse(null);
            if (firstOrigin == null || lastOrigin == null || firstOrigin.pageIndex() != lastOrigin.pageIndex()
                    || firstOrigin.noteIndex() >= lastOrigin.noteIndex()) continue;
            var b = notes.get(last);
            float ax = bar.left() * width + a.positionInMeasure() * span;
            float bx = bar.left() * width + b.positionInMeasure() * span;
            float ay = a.pageY() * height, by = b.pageY() * height;
            if (rising ? bx - ax < 10 * g || bx - ax > 24 * g || ay - by < 8 * g || ay - by > 19 * g
                    : bx - ax < 7 * g || bx - ax > 15 * g || by - ay < 4 * g || by - ay > 9 * g) continue;
            var arc = trace(raw, ready, width, height, g, firstOrigin.pageIndex(), rising,
                    ax + (rising ? .25f * g : 0), ay - (rising ? 5 : .9f) * g,
                    bx + .25f * g, by - (rising ? 4.5f : 5) * g, false);
            if (arc == null || java.util.stream.Stream.concat(source.spans().stream(), candidates.stream())
                    .anyMatch(s -> s.start().equals(firstOrigin) || s.end().equals(lastOrigin))) continue;
            candidates.add(new ScoreSlurPages.Span(
                    "printed-grand-run:" + firstOrigin.pageIndex() + ":" + firstOrigin.noteIndex(),
                    firstOrigin, lastOrigin, ScoreSlurSpan.Placement.ABOVE,
                    ScoreSlurSpan.LineType.SOLID, List.of(arc)));
        }
        return candidates.size() == source.candidates().size() ? score
                : score.withSlurSource(new ScoreSlurSource(source.spans(), source.noteOrigins(), candidates))
                            .withClockContextSource(score.clockContextSource());
    }

    /** Bind the optical tips while indices are still physical page slots. Defer
     * classification until both endpoints are known to belong to one part. */
    static ScoreSlurSource appendEighths(ScoreSlurSource source, ScorePageInterpretation score,
            int page, byte[] raw, byte[] ready, int w, int h) {
        var notes = score.notes();
        if (page < 0 || raw == null || ready == null || raw == ready || w <= 0 || h <= 0
                || raw.length != (long) w * h || raw.length != ready.length
                || source.noteOrigins().size() != notes.size()) return source;
        var candidates = new ArrayList<>(source.candidates());
        for (int i = 0; i + 5 < notes.size(); i++) {
            var a = notes.get(i);
            int m = a.measureIndex();
            if (m < 0 || m >= score.measures().size() || a.staffIndex() != 1
                    || a.beamCount() != 1 || a.stemDirection() != 1) continue;
            var bar = score.measures().get(m);
            float g = (bar.bottom() - bar.top()) * h / 17;
            float span = (bar.right() - bar.left()) * w;
            if (!(g >= 9 && g <= 36 && span > 8 * g)) continue;
            int last = eighthEnd(notes, i, span, g, h);
            if (last < 0) continue;
            var b = notes.get(last);
            float ax = bar.left() * w + a.positionInMeasure() * span + .25f * g;
            float bx = bar.left() * w + b.positionInMeasure() * span + .25f * g;
            float ay = a.pageY() * h - 6.25f * g, by = b.pageY() * h - 3.5f * g;
            if (!(ay - by > 5 * g && ay - by < 13 * g)) continue;
            var arc = trace(raw, ready, w, h, g, page, true, ax, ay, bx, by, true);
            if (arc == null) continue;
            var start = new ScoreSlurPages.Anchor(page, i);
            var end = new ScoreSlurPages.Anchor(page, last);
            if (java.util.stream.Stream.concat(source.spans().stream(), candidates.stream())
                    .anyMatch(s -> s.start().equals(start) || s.end().equals(end))) continue;
            candidates.add(new ScoreSlurPages.Span("printed-rising-eighths:" + page + ":" + i,
                    start, end, ScoreSlurSpan.Placement.ABOVE, ScoreSlurSpan.LineType.SOLID, List.of(arc)));
        }
        return candidates.size() == source.candidates().size() ? source
                : ScoreSlurSource.capture(source.spans(), candidates,
                        List.of(new ScoreSlurPages.Page(page, notes.size())));
    }

    private static int eighthEnd(List<ScoreNoteEvent> notes, int start, float span, float g, int h) {
        var previous = notes.get(start);
        int count = 0;
        for (int i = start; i < notes.size() && i <= start + 6; i++) {
            var n = notes.get(i);
            if (n.measureIndex() != previous.measureIndex() || !regular(n)
                    || n.beamCount() != 1 || n.augmentationDots() != 0) return -1;
            float dx = (n.positionInMeasure() - previous.positionInMeasure()) * span;
            // A simultaneous down-stem bass voice is independent of the treble run.
            if (count >= 4 && n.staffIndex() == 1 && n.stemDirection() == -1
                    && Math.abs(dx) < .35f * g) continue;
            if (n.staffIndex() != (count < 3 ? 1 : 0) || n.stemDirection() != 1) return -1;
            if (count > 0 && !(dx >= 1.25f * g && dx <= 3.5f * g
                    && (previous.pageY() - n.pageY()) * h >= .4f * g)) return -1;
            if (++count == 6) return i;
            previous = n;
        }
        return -1;
    }

    private static boolean regular(ScoreNoteEvent n) {
        return n.staffCount() == 2 && n.kind() == ScoreNoteEvent.Kind.PITCHED
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && !n.crossStaffBeam()
                && !n.tiedFromPrevious() && n.tupletDivisor() == 1 && !ScoreNoteTiming.grace(n);
    }

    private static int end(List<ScoreNoteEvent> notes, int start, float width, float gap, boolean rising, int height) {
        var a = notes.get(start);
        var prev = a;
        int count = 1, upper = 0;
        boolean turned = false;
        for (int j = start + 1; j < notes.size() && j <= start + 16; j++) {
            var n = notes.get(j);
            if (n.measureIndex() != a.measureIndex()) break;
            if (!rising && n.staffIndex() == 0) continue;
            float dx = width * (n.positionInMeasure() - prev.positionInMeasure());
            if (dx == 0 && n.staffIndex() == prev.staffIndex() && n.staffStep() == prev.staffStep()
                    && n.beamCount() == 0 && n.stemDirection() == -prev.stemDirection()) continue;
            if (!regular(n) || dx < gap || dx > 3.5f * gap) break;
            if (rising) {
                if (n.pageY() >= prev.pageY() || n.staffIndex() == prev.staffIndex()
                        && n.staffStep() <= prev.staffStep()) break;
                if (n.staffIndex() == 0) {
                    if (count < 4 || n.stemDirection() != 1) break;
                    if (n.beamCount() == 0) return upper >= 3 ? j : -1;
                    if (n.beamCount() != 2) break;
                    upper++;
                } else if (upper != 0 || n.beamCount() == 2 && n.stemDirection() != 1
                        || n.beamCount() != 2 && (n.beamCount() != 0 || count < 4)) break;
            } else {
                if (n.beamCount() != 2 || n.stemDirection() == 0 || n.pageY() < prev.pageY() - .18f * gap / height
                        || n.staffStep() > prev.staffStep()) break;
                if (n.stemDirection() == 1) turned = true;
                if (turned && n.stemDirection() != 1) break;
                if (turned && count >= 5 && (j + 1 == notes.size()
                        || notes.get(j + 1).measureIndex() != a.measureIndex())) return j;
            }
            prev = n;
            count++;
        }
        return -1;
    }

    /** Sample both planes normal to the chord. Curvature can vary gradually as the
     * arc approaches a stem, but a straight rail or an interrupted beam cannot fill it. */
    private static ScoreSlurSpan.ArcEvidence trace(byte[] raw, byte[] ready, int w, int h,
            float g, int page, boolean rising, float ax, float ay, float bx, float by, boolean eighths) {
        float dx = bx - ax, dy = by - ay, length = (float) Math.hypot(dx, dy);
        float nx = dy / length, ny = -dx / length;
        int wingX = Math.round(.4f * g * nx), wingY = Math.round(.4f * g * ny);
        int wing = wingY * w + wingX;
        int tolerance = Math.round((eighths ? .38f : .26f) * g), offset = 0, hits = 0, blank = 0, first = -1, last = -1;
        for (int i = 0; i <= 40; i++) {
            float t = i / 40f;
            float lift = length * 4 * t * (1 - t) * (eighths ? .215f : rising ? .21f * (1 + .32f * (t - .5f)) : .11f);
            int found = -1;
            for (int k = 0; k <= 2 * tolerance; k++) {
                int delta = offset + (k % 2 == 0 ? -k / 2 : (k + 1) / 2);
                if (Math.abs(delta) > (rising ? g : .45f * g)) continue;
                int x = Math.round(ax + dx * t + nx * (lift + delta));
                int y = Math.round(ay + dy * t + ny * (lift + delta));
                if (x < Math.abs(wingX) || x >= w - Math.abs(wingX)
                        || y < Math.abs(wingY) || y >= h - Math.abs(wingY)) continue;
                int p = y * w + x;
                if (!ridge(raw, p, wing) || !ridge(ready, p, wing)) continue;
                found = p;
                if (!eighths) offset = delta;
                break;
            }
            if (found < 0) {
                if (++blank > 3) return null;
            } else {
                if (first < 0) first = found;
                last = found;
                hits++;
                blank = 0;
            }
        }
        return hits < 35 ? null : new ScoreSlurSpan.ArcEvidence(page,
                (first % w) / (float) w, (first / w) / (float) h,
                (last % w) / (float) w, (last / w) / (float) h);
    }

    private static boolean ridge(byte[] ink, int p, int wing) {
        int v = ink[p] & 255;
        return v < 178 && Math.min(ink[p + wing] & 255, ink[p - wing] & 255) > v + 16;
    }
}
