// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Trace an isolated curve first, then look for owners at either head or stem height. */
final class IsolatedSlurStrokes {
    private static final int LEVEL = 170;
    private static final int MAX_CURVES = 256;
    private IsolatedSlurStrokes() {}

    // Reuse the storage for terminated strokes. Long staff lines must not grow the buffer.
    private static final class Stroke {
        int left, top, bottom, length, ink;
        float[] centers = new float[32];

        void start(int x) {
            left = x;
            length = ink = 0;
        }

        void extend(int first, int last, int limit) {
            top = first;
            bottom = last;
            if (length > limit) return;
            if (length == centers.length) centers = Arrays.copyOf(centers, length * 2);
            centers[length++] = (first + last) * .5f;
            ink += last - first + 1;
        }
    }

    static List<ScoreSlurPages.Span> find(int page,
            List<? extends PrintedSlurPageCapture.Frame<?>> frames, List<ScoreNoteEvent> notes,
            byte[] raw, byte[] gray, int width, int height) {
        if (width < 5 || height < 5 || (long) width * height != gray.length
                || raw == null || raw == gray || raw.length != gray.length) return List.of();
        var found = new ArrayList<ScoreSlurPages.Span>();
        long budget = 12_000_000L;
        for (var frame : frames) {
            if (frame.heads().size() < 2 || frame.heads().size() > 512
                    || frame.right() >= width || frame.bottom() >= height) continue;
            float gap = frame.track().at(frame.left() + (frame.right() - frame.left()) * .5f)[1];
            if (!(gap >= 6 && gap <= 45)) continue;
            budget -= (long) (frame.right() - frame.left() + 1) * (frame.bottom() - frame.top() + 1);
            if (budget < 0 || found.size() >= MAX_CURVES) break;
            scan(found, page, frame, notes, raw, gray, width, gap);
        }
        return found;
    }

    private static void scan(List<ScoreSlurPages.Span> found, int page,
            PrintedSlurPageCapture.Frame<?> frame, List<ScoreNoteEvent> notes,
            byte[] raw, byte[] gray, int width, float gap) {
        int limit = (int) (24 * gap);
        var pool = new ArrayDeque<Stroke>();
        var previous = new ArrayList<Stroke>();
        var current = new ArrayList<Stroke>();
        for (int x = frame.left(); x <= frame.right() + 1; x++) {
            int cursor = 0;
            if (x <= frame.right()) {
                for (int y = frame.top(); y <= frame.bottom(); y++) {
                    if ((gray[y * width + x] & 255) > LEVEL) continue;
                    int top = y;
                    while (y < frame.bottom() && (gray[(y + 1) * width + x] & 255) <= LEVEL) y++;
                    if (y - top + 1 > .46f * gap) continue;
                    while (cursor < previous.size() && previous.get(cursor).bottom < top - 1) cursor++;
                    Stroke stroke = null;
                    if (cursor < previous.size()) {
                        var next = previous.get(cursor);
                        if (next.top <= y + 1 && Math.abs(next.top + next.bottom - top - y) <= 3)
                            stroke = previous.set(cursor++, null);
                    }
                    if (stroke == null) {
                        stroke = pool.isEmpty() ? new Stroke() : pool.pop();
                        stroke.start(x);
                    }
                    stroke.extend(top, y, limit);
                    current.add(stroke);
                }
            }
            for (var stroke : previous) {
                if (stroke == null) continue;
                if (stroke.length >= 1.4f * gap && stroke.length <= limit
                        && stroke.ink <= stroke.length * .34f * gap) {
                    inspect(found, page, stroke, gap, frame, notes, raw, gray, width);
                    if (found.size() >= MAX_CURVES) return;
                }
                pool.push(stroke);
            }
            previous.clear();
            var spare = previous;
            previous = current;
            current = spare;
        }
    }

    private static void inspect(List<ScoreSlurPages.Span> found, int page, Stroke stroke, float gap,
            PrintedSlurPageCapture.Frame<?> frame, List<ScoreNoteEvent> notes,
            byte[] raw, byte[] gray, int width) {
        int n = stroke.length, left = stroke.left, right = left + n - 1;
        float first = stroke.centers[0], last = stroke.centers[n - 1];
        if (!clear(gray, width, left - 1, Math.round(first))
                || !clear(gray, width, right + 1, Math.round(last))) return;

        // Least squares on [-1, 1]. Symmetry cancels the odd moments.
        double sum = 0, linear = 0, quadratic = 0, second = 0, fourth = 0;
        // The original scan must show a narrow dark stroke too. A filled region
        // or an enhancement artifact can have the same dark centerline.
        int hits = 0, isolated = 0;
        int margin = Math.round(.36f * gap) * width;
        for (int i = 0; i < n; i++) {
            double t = 2.0 * i / (n - 1) - 1;
            float y = stroke.centers[i];
            sum += y;
            linear += t * y;
            quadratic += t * t * y;
            second += t * t;
            fourth += t * t * t * t;
            int index = Math.round(y) * width + left + i;
            int value = raw[index] & 255;
            if (value < 189) hits++;
            if (index >= margin && index < raw.length - margin
                    && (raw[index - margin] & 255) >= value + 36
                    && (raw[index + margin] & 255) >= value + 36) isolated++;
        }
        if (hits < .94 * n || isolated < .78 * n) return;
        double bend = (quadratic - second * sum / n) / (fourth - second * second / n);
        double tilt = linear / second, center = (sum - bend * second) / n;
        if (Math.abs(bend) < .28 * gap || Math.abs(bend) > 3 * gap
                || Math.abs(tilt) > (n - 1) * .48 || Math.abs(bend) < .44 * Math.abs(tilt)) return;
        double error = 0;
        for (int i = 0; i < n; i++) {
            double t = 2.0 * i / (n - 1) - 1;
            double delta = stroke.centers[i] - (center + tilt * t + bend * t * t);
            error += delta * delta;
        }
        float rms = (float) Math.sqrt(error / n) / gap;
        if (rms > .075f) return;
        int side = bend > 0 ? -1 : 1;
        var a = owner(frame, notes, left, first, gap, side, 1);
        var b = owner(frame, notes, right, last, gap, side, -1);
        if (a == null || b == null || a.owner() >= b.owner() || b.x() - a.x() < 1.3f * gap
                || a.staffIndex() != b.staffIndex() || a.staffCount() != b.staffCount()) return;
        var start = notes.get(a.owner());
        var end = notes.get(b.owner());
        if (start.measureIndex() != end.measureIndex() || end.tiedFromPrevious()
                || start.diatonicPitchIdentity() == end.diatonicPitchIdentity()) return;
        var bow = new PrintedSlurContours.Bow(List.of(new PrintedSlurContours.Point(left, first),
                new PrintedSlurContours.Point(right, last)), side < 0, (float) Math.abs(bend) / gap, rms);
        String id = "printed-page-" + page + "-ribbon-" + a.owner() + "-" + b.owner() + "-" + side;
        found.add(PrintedSlurOwners.geometryBinding(id, page, bow, a, b, width, raw.length / width)
                .span().orElseThrow());
    }

    private static boolean clear(byte[] gray, int width, int x, int y) {
        if (x < 0 || x >= width || y < 1 || y >= gray.length / width - 1) return false;
        for (int j = y - 1; j <= y + 1; j++)
            if ((gray[j * width + x] & 255) <= LEVEL) return false;
        return true;
    }

    private static PrintedSlurOwners.Location owner(PrintedSlurPageCapture.Frame<?> frame,
            List<ScoreNoteEvent> notes, float x, float y, float gap, int side, int direction) {
        double best = 1.15, runnerUp = Double.POSITIVE_INFINITY;
        PrintedSlurOwners.Location winner = null;
        for (var head : frame.heads()) {
            float dx = (x - head.x()) / gap, dy = side * (y - head.y()) / gap;
            if (Math.abs(dx) > 2 || dy < .32f || dy > 6 || head.owner() < 0 || head.owner() >= notes.size())
                continue;
            var note = notes.get(head.owner());
            if (head.grace() || note.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
            double cost = Math.abs(dx - .29 * direction) + Math.abs(dy - .95) * .37;
            if (note.stemDirection() == -side && dy >= 2.65)
                cost = Math.min(cost, Math.abs(dx + .55 * side - .15 * direction) + .24 * Math.abs(dy - 4));
            if (cost < best) {
                runnerUp = winner == null ? runnerUp : best;
                best = cost;
                winner = head;
            } else runnerUp = Math.min(runnerUp, cost);
        }
        return runnerUp - best < .1 ? null : winner;
    }
}
