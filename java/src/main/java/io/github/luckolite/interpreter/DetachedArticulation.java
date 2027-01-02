// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import io.github.luckolite.interpreter.NoteArticulationDetector.Anchor;

/** Detached signs at a staff margin. Resolve after stem and chord ownership are known. */
final class DetachedArticulation {
    private DetachedArticulation() {}

    static void recover(List<ScoreNoteEvent> notes, List<Anchor> anchors, byte[] ink, byte[] source,
            int width, int height) {
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            var a = anchors.get(i);
            float g = a.gap();
            if (note.articulations() != 0 || note.crossStaffBeam() || note.tiedFromPrevious()
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || !(g >= 5 && g <= 34 && a.staffBottom() > a.staffTop()
                            && a.staffIndex() == note.staffIndex() && a.staffCount() == note.staffCount())) continue;
            int above = read(notes, anchors, i, ink, source, width, height, -1);
            int below = read(notes, anchors, i, ink, source, width, height, 1);
            if ((above != 0) == (below != 0)) continue;
            int mark = above | below;
            notes.set(i, note.withArticulations(mark));
            if (mark == NoteArticulation.ACCENT && note.stemDirection() != 0)
                shareAccent(notes, anchors, i, ink, source, width, height);
        }
    }

    // One surviving accent may belong to an entire newly resolved chord. Verify the
    // printed sign at its original head and the single shaft before sharing it.
    static boolean sharedAccent(ScoreNoteEvent kept, ScoreNoteEvent extra, Anchor a, Anchor b,
            byte[] raw, int width, int height) {
        if (kept.articulations() != NoteArticulation.ACCENT || extra.articulations() != NoteArticulation.ACCENT
                || kept.stemDirection() == 0 || kept.tiedFromPrevious() || kept.crossStaffBeam()) return false;
        if (kept.beamCount() != 1 || kept.augmentationDots() != 0) return false;
        var stem = PairedTremoloInk.stem(raw, width, height, a.x(), a.y(), a.gap(), kept.stemDirection(), 176);
        if (stem == null || !FloatingTremoloPairs.printedFlag(raw, width, height, stem, a.gap(),
                kept.stemDirection() > 0)) return false;
        // A second angle touching the shaft can disappear into the flag component.
        // Beyond the last staff line a single hook has only one band at its neck.
        int sign = kept.stemDirection(), edge = Math.round(sign > 0 ? a.staffTop() : a.staffBottom());
        int start = edge - sign * Math.round(.25f * a.gap());
        int x = Math.round(a.x());
        if (x < 0 || x >= width || start < 0 || start >= height) return false;
        int bands = 0;
        boolean dark = false;
        for (int y = start; (y - stem.endY()) * sign >= 0; y -= sign) {
            boolean ink = (raw[y * width + x] & 255) < 176;
            if (ink && !dark && ++bands > 1) return false;
            dark = ink;
        }
        var notes = new java.util.ArrayList<>(List.of(kept, extra.withArticulations(0)));
        var heads = List.of(a, b);
        int above = read(notes, heads, 0, raw, raw, width, height, -1);
        int below = read(notes, heads, 0, raw, raw, width, height, 1);
        if ((above | below) != NoteArticulation.ACCENT || above == below
                || read(notes, heads, 1, raw, raw, width, height, -1) != 0
                || read(notes, heads, 1, raw, raw, width, height, 1) != 0) return false;
        shareAccent(notes, heads, 0, raw, raw, width, height);
        return notes.get(1).articulations() == NoteArticulation.ACCENT;
    }

    // Detached and ordinary components must agree on a single printed chord.
    // Share only when both images show one continuous shaft joining the heads.
    private static void shareAccent(List<ScoreNoteEvent> notes, List<Anchor> heads, int owner,
            byte[] ink, byte[] source, int width, int height) {
        var a = heads.get(owner);
        var n = notes.get(owner);
        for (int j = 0; j < heads.size(); j++) {
            var b = heads.get(j);
            if (owner == j || a.staff() != b.staff() || Math.abs(a.x() - b.x()) > .22f * a.gap()
                    || Math.abs(a.y() - b.y()) < .7f * a.gap()) continue;
            var other = notes.get(j);
            if (n.measureIndex() != other.measureIndex() || n.staffIndex() != other.staffIndex()
                    || n.staffCount() != other.staffCount() || other.articulations() != 0
                    || other.kind() != n.kind() || other.visualSize() != n.visualSize()
                    || other.crossStaffBeam() || other.tiedFromPrevious()
                    || n.stemDirection() != other.stemDirection() || n.beamCount() != other.beamCount()
                    || n.augmentationDots() != other.augmentationDots()
                    || n.unbeamedDurationBeats() != other.unbeamedDurationBeats()
                    || n.tupletDivisor() != other.tupletDivisor() || n.tupletNormalNotes() != other.tupletNormalNotes()) continue;
            var prepared = commonStem(a, b, n.stemDirection(), ink, width, height);
            if (prepared == null) continue;
            var raw = commonStem(a, b, n.stemDirection(), source, width, height);
            if (raw != null && Math.abs(prepared.x() - raw.x()) <= 1
                    && Math.abs(prepared.endY() - raw.endY()) <= .25f * a.gap())
                notes.set(j, other.withArticulations(NoteArticulation.ACCENT));
        }
    }

    private static PairedTremoloInk.Stem commonStem(Anchor a, Anchor b, int direction,
            byte[] gray, int w, int h) {
        var first = PairedTremoloInk.stem(gray, w, h, a.x(), a.y(), a.gap(), direction, 176);
        if (first == null) return null;
        var second = PairedTremoloInk.stem(gray, w, h, b.x(), b.y(), b.gap(), direction, 176);
        return second != null && Math.abs(first.x() - second.x()) <= 1
                && Math.abs(first.endY() - second.endY()) <= 1 ? first : null;
    }

    private static int read(List<ScoreNoteEvent> notes, List<Anchor> heads, int i, byte[] ink,
            byte[] source, int width, int height, int side) {
        Anchor a = heads.get(i);
        float g = a.gap();
        float line = side < 0 ? a.staffTop() : a.staffBottom();
        if ((line - a.y()) * side > 5.45f * g) return 0;
        int left = Math.round(a.x() - 1.35f * g), right = Math.round(a.x() + 1.35f * g);
        boolean stemSide = notes.get(i).stemDirection() == -side;
        boolean insideDot = stemSide && Math.abs((line - a.y()) * side - 4.7f * g) <= 1.35f * g;
        int near = Math.round(line - side * (insideDot ? .97f : .12f) * g);
        int far = Math.round(line + side * 3.4f * g);
        int top = Math.max(0, Math.min(near, far)), bottom = Math.min(height - 1, Math.max(near, far));
        if (left < 0 || right >= width || top >= bottom) return 0;
        // Probe the sign centre and stem column before labelling a full window.
        if (!inkAlong(ink, width, Math.round(a.x()), top, bottom, line, side, g)
                && !(stemSide && inkAlong(ink, width, Math.round(a.x() - side * .56f * g),
                        top, bottom, line, 0, g))) return 0;
        var window = RawNumeralComponents.captureWindow(ink, width, height, left, top, right, bottom, 176);
        if (window == null) return 0;
        int candidate = 0;
        for (var body : window.components()) {
            if (body.left <= left || body.right >= right || body.top <= top || body.bottom >= bottom) continue;
            float x = (body.left + body.right) * .5f;
            float y = (body.top + body.bottom) * .5f;
            float dy = (y - a.y()) * side / g;
            float dx = (x - a.x()) / g;
            if (dy < 1.05f || dy > 6.2f) continue;
            int w = body.right - body.left + 1, h = body.bottom - body.top + 1;
            int kind = 0;
            if (Math.abs(x - a.x()) <= .25f * g + 1.5f && (y - line) * side >= .5f * g
                    && w >= 5 && h >= 5 && w < g * 1.78f && h < g * 1.45f) {
                if (w > h * 1.17f && w >= g * 1.06f && h >= g * .68f && chevron(body, width, 0))
                    kind = NoteArticulation.ACCENT;
                else if (w >= g * .68f && h >= g * .77f && h >= w * .76f && h <= w * 1.53f
                        && chevron(body, width, side)) kind = NoteArticulation.MARCATO;
                if (kind != 0 && !unique(heads, i, x, y)) continue;
            } else if (dy >= 3.1f && dy <= 5.4f && notes.get(i).stemDirection() == -side
                    && dx * -side >= .36f && dx * -side <= .79f
                    && w >= 2 && h >= 2 && w >= g * .23f && h >= g * .23f
                    && w <= g * .55f && h <= g * .55f && Math.abs(w - h) <= 1
                    && body.size() >= w * h * .62f && body.size() >= g * g * .069f
                    && stem(ink, width, height, a, x, y, side) && stem(source, width, height, a, x, y, side))
                kind = NoteArticulation.STACCATO;
            if (kind == 0 || !confirmed(body, source, width)) continue;
            if (candidate != 0) return 0;
            candidate = kind;
        }
        return candidate;
    }

    private static boolean inkAlong(byte[] ink, int width, int x, int top, int bottom,
            float line, int side, float gap) {
        for (int y = top; y <= bottom; y++) {
            if ((side == 0 ? Math.abs(y - line) : (y - line) * side) < .28f * gap) continue;
            if ((ink[y * width + x] & 255) <= 176) return true;
        }
        return false;
    }

    private static boolean unique(List<Anchor> heads, int index, float x, float y) {
        var a = heads.get(index);
        float g = a.gap();
        for (int j = 0; j < heads.size(); j++) {
            if (index == j) continue;
            var b = heads.get(j);
            if (Math.abs(b.x() - x) <= .55f * g &&
                    Math.abs(b.y() - y) < Math.abs(a.y() - y) + .16f * g) return false;
        }
        return true;
    }

    private static boolean stem(byte[] pixels, int width, int height, Anchor a,
            float x, float y, int side) {
        var stem = PairedTremoloInk.stem(pixels, width, height, a.x(), a.y(), a.gap(), -side, 176);
        if (stem == null || Math.abs(x - stem.x()) > .21 * a.gap()) return false;
        float distance = (y - stem.endY()) * side;
        if (distance >= .38f * a.gap() && distance <= 1.5f * a.gap()) return true;
        // A gap-tolerant shaft trace can cross the white slit and end inside the dot.
        if (Math.abs(distance) > .25f * a.gap()) return false;
        int start = Math.round(y - side * .62f * a.gap());
        for (int j = 0; j <= a.gap(); j++) {
            int row = start - side * j;
            if (row < 0 || row >= height || (pixels[row * width + stem.x()] & 255) > 176) return false;
        }
        return true;
    }

    private static boolean confirmed(RawNumeralComponents.Component body, byte[] pixels, int width) {
        int count = 0;
        for (int i = 0; i < body.size(); i++)
            if ((pixels[body.pixel(i)] & 255) <= 188) count++;
        if (count < .92 * body.size()) return false;
        // Exclude shapes carved out of a larger glyph by thresholding or staff removal.
        int overlap = 0;
        for (int y = body.top - 1; y <= body.bottom + 1; y++)
            for (int x = body.left - 1; x <= body.right + 1; x++)
                if ((pixels[y * width + x] & 255) <= 158) overlap++;
        return overlap <= body.size() * 1.12f;
    }

    /** Follow both outer edges from the open mouth to the common tip.
     * The two arms can have markedly different printed weights. */
    private static boolean chevron(RawNumeralComponents.Component c, int width, int side) {
        int w = c.right - c.left + 1, h = c.bottom - c.top + 1;
        int length = side == 0 ? w : h, span = side == 0 ? h : w;
        if (c.size() < .2 * w * h || c.size() > .59 * w * h) return false;
        int[] lo = new int[length], hi = new int[length], count = new int[length];
        Arrays.fill(lo, span);
        for (int i = 0; i < c.size(); i++) {
            int p = c.pixel(i), x = p % width - c.left, y = p / width - c.top;
            int t = side == 0 ? x : side < 0 ? h - 1 - y : y, v = side == 0 ? y : x;
            lo[t] = Math.min(lo[t], v);
            hi[t] = Math.max(hi[t], v);
            count[t]++;
        }
        int open = 0;
        for (int t = 0; t < length; t++) {
            float expected = .5f * (span - 1) * t / (length - 1);
            if (count[t] == 0) return false;
            if (t < length / 2 && hi[t] - lo[t] + 1 > count[t]) open++;
            if (t == 0 && hi[t] - lo[t] < span / 2) continue;
            float tolerance = .075f * span + .86f;
            if (Math.abs(lo[t] - expected) > tolerance || Math.abs(span - 1 - hi[t] - expected) > tolerance)
                return false;
        }
        return open >= Math.max(2, length * .25) && hi[length - 1] - lo[length - 1] <= .28 * span;
    }
}
