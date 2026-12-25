// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import java.util.ArrayList;
import io.github.luckolite.interpreter.MeterChangeDetector.Crop;
import io.github.luckolite.interpreter.MeterChangeDetector.OpeningMeterOwnership;

/** Repeated oblique time figures in an ensemble. A single font match cannot settle a worn digit. */
final class RepeatedTimeFigures {
    private RepeatedTimeFigures() {}

    static int read(byte[] gray, int width, int height, Crop crop) {
        float gap = crop.gap();
        int x = (crop.left() + crop.right()) / 2, y = crop.firstLine();
        if (gap < 11 || gap > 32 || x < gap || x + gap >= width || y < 0 || y + gap * 4 >= height) return 0;
        int cap = 0, neck = 0, lower = 0, bowl = 0, diagonal = 0, foot = 0;
        int arm = 0, base = 0, stem = 0, aperture = 0;
        for (int d = 0; d < 4 * gap; d++) {
            float phase = d / gap;
            if (Math.abs(phase - Math.round(phase)) < .13f) continue;
            int start = (y + d) * width + x;
            int left = 0, mid = 0, right = 0, space = 0, last = Integer.MIN_VALUE;
            for (int i = -Math.round(.88f * gap); i <= .88f * gap; i++) {
                if ((gray[start + i] & 255) >= 165) continue;
                if (i < -.20f * gap) left++;
                else if (i > .20f * gap) right++;
                else mid++;
                if (last != Integer.MIN_VALUE) space = Math.max(space, i - last - 1);
                last = i;
            }
            int n = left + mid + right;
            boolean split = left >= .13f * gap && right >= .13f * gap && space >= .16f * gap;
            boolean solid = n >= .91f * gap && mid >= .29f * gap && space < .15f * gap;
            if (phase < .40f && solid) cap++;
            if (phase > .45f && phase < .86f && left < .13f * gap && n >= .19f * gap
                    && n < .73f * gap && right + mid >= .18f * gap) neck++;
            if (phase > 1.13f && phase < 1.86f && split) lower++;
            if (phase > .22f && phase < .86f && split) bowl++;
            if (phase > 1.13f && phase < 1.55f && n >= .12f * gap && n < .73f * gap
                    && left + mid >= .12f * gap && right < .2f * gap) diagonal++;
            if (phase > 1.46f && phase < 1.88f && solid) foot++;
            if (phase > 2.16f && phase < 2.86f && n > .11f * gap && n < .83f * gap) arm++;
            if (phase > 2.5f && phase < 3.5f && split) aperture++;
            if (phase > 3.14f && phase < 3.78f && solid) base++;
            if (phase > 3.40f && phase < 3.88f && left < .12f * gap && mid + right >= .21f * gap) stem++;
        }
        if (arm < .33f * gap || base < .08f * gap || aperture < .08f * gap || stem < .08f * gap) return 0;
        if (cap >= .09f * gap && neck >= .15f * gap && lower >= .25f * gap && foot < .11f * gap) return 3;
        if (bowl >= .24f * gap && diagonal >= .08f * gap && foot >= .12f * gap && cap < .10f * gap) return 2;
        return 0;
    }

    private record Copy(int center, int first, float gap, int beats) {}

    static OpeningMeterOwnership opening(List<Crop> crops, MeasureRegion bar, List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            byte[] gray, byte[] raw, int width, int height) {
        List<Copy> copies = new ArrayList<>();
        int beats = 0;
        for (var c : crops) {
            float gap = c.gap();
            int x = (c.left() + c.right()) / 2;
            if (gap < 11 || gap > 32 || x < bar.left() * width - 2.4f * gap
                    || x > bar.left() * width + 1.4f * gap || c.firstLine() < bar.top() * height - gap
                    || c.firstLine() + 4 * gap > bar.bottom() * height + gap
                    || c.right() - c.left() < 1.15f * gap || c.right() - c.left() > 2.30f * gap) continue;
            if (copies.stream().anyMatch(t -> Math.abs(c.firstLine() - t.first()) < 5 * gap)) continue;
            Copy found = null;
            for (int step = 0; step <= Math.round(.24f * gap) * 2 && found == null; step++) {
                int y = c.firstLine() + ((step & 1) == 1 ? -1 : 1) * ((step + 1) / 2);
                var aligned = new Crop(c.left(), c.top(), c.right(), c.bottom(), y, gap);
                int reading = read(gray, width, height, aligned);
                if (reading != 0 && reading == read(raw, width, height, aligned))
                    found = new Copy(x, y, gap, reading);
            }
            if (found == null) continue;
            if (beats != 0 && beats != found.beats) return null;
            beats = found.beats;
            copies.add(found);
        }
        if (copies.size() < 3) return null;
        // A slanted bracket can shift lower copies horizontally. Still require one column.
        var first = copies.get(0);
        for (var other : copies) {
            if (Math.abs(other.gap - first.gap) > .14f * first.gap
                    || Math.abs(other.center - first.center) >
                            .58f * first.gap + .023f * Math.abs(other.first - first.first)) return null;
        }
        List<ScoreNoteEvent> kept = new ArrayList<>(notes.size());
        outer: for (var n : notes) {
            if (n.measureIndex() == 0) {
                float x = (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * width;
                if (x < first.center - first.gap) return null;
                if (repeatedNumeral(n, x, crops, copies, gray, raw, width, height)
                        || mirroredRest(n, x, first.gap, rests, bar, gray, raw, width, height)) continue;
                if (n.stemDirection() == 0 && n.beamCount() == 0 && !n.tiedFromPrevious()) {
                    for (var copy : copies) {
                        float y = (n.pageY() * height - copy.first) / copy.gap;
                        if (Math.abs(x - copy.center) < .95f * copy.gap && y > 0 && y < 4) continue outer;
                    }
                }
            }
            kept.add(n);
        }
        return new OpeningMeterOwnership(kept, new ScoreMeterChange(0, beats, 4));
    }

    static OpeningMeterOwnership silentPartner(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            List<MeasureRegion> bars, List<ScoreNoteEvent> notes) {
        if (bars.isEmpty() || labels == null || gray == null || raw == null
                || labels.length != (long) w * h || labels.length != gray.length || gray.length != raw.length) return null;
        var first = bars.get(0);
        ScoreNoteEvent suspect = null;
        int run = 0;
        for (var n : notes) {
            if (n.measureIndex() != 0) continue;
            if (n.staffCount() != 2 || n.staffIndex() != 1) return null;
            if (n.beamCount() >= 2) run++;
            if (n.stemDirection() == 0 && n.unbeamedDurationBeats() == 4 && n.beamCount() == 0
                    && n.positionInMeasure() < .10f && n.staffStep() >= 1 && n.staffStep() <= 7
                    && !n.tiedFromPrevious() && n.augmentationDots() == 0) {
                if (suspect != null) return null;
                suspect = n;
            }
        }
        if (run < 4 || suspect == null) return null;
        var alias = suspect;
        var kept = notes.stream().filter(n -> n != alias).toList();
        float span = (first.right() - first.left()) * w;
        float x = first.left() * w + alias.positionInMeasure() * span;
        Crop upper = null, lower = null;
        for (var crop : MeterChangeDetector.candidates(labels, gray, w, h, bars, kept)) {
            float gap = crop.gap(), center = .5f * (crop.left() + crop.right());
            if (gap < 11 || gap > 32 || Math.abs(center - x) > .42f * gap
                    || center < first.left() * w - gap || center > first.left() * w + 1.6f * gap
                    || crop.firstLine() < first.top() * h || crop.firstLine() + 4 * gap > first.bottom() * h
                    || !openSix(gray, w, h, crop) || !openSix(raw, w, h, crop)) continue;
            float delta = alias.pageY() * h - crop.firstLine();
            if (delta > 0 && delta < 4 * gap) lower = crop;
            if (delta > 6 * gap && delta < 18 * gap) upper = crop;
        }
        if (upper == null || lower == null || lower.firstLine() - upper.firstLine() < 6 * upper.gap()
                || Math.abs(upper.gap() - lower.gap()) > .10f * upper.gap()) return null;
        for (var n : kept)
            if (n.measureIndex() == 0 && (n.positionInMeasure() - alias.positionInMeasure()) * span < 2 * upper.gap())
                return null;
        return new OpeningMeterOwnership(kept, new ScoreMeterChange(0, 6, 8));
    }

    // A six opens at its upper right. The other three half-digits have two walls.
    static boolean openSix(byte[] gray, int w, int h, Crop c) {
        float gap = c.gap();
        int x = (c.left() + c.right()) / 2, top = c.firstLine();
        if (x < gap || x + gap >= w || top < 0 || top + 4 * gap >= h) return false;
        int[] pockets = new int[4];
        int open = 0;
        for (int d = 0; d < 4 * gap; d++) {
            float f = d / gap;
            if (Math.abs(f - Math.round(f)) < .16f) continue;
            int left = 0, middle = 0, right = 0;
            for (int dx = -Math.round(.65f * gap); dx <= .65f * gap; dx++) {
                if ((gray[(top + d) * w + x + dx] & 255) >= 165) continue;
                if (dx < -.11f * gap) left++;
                else if (dx > .11f * gap) right++;
                else middle++;
            }
            if (left >= .12f * gap && right >= .12f * gap && middle <= .08f * gap) pockets[(int) f]++;
            if (f > .56f && f < .86f && left >= .13f * gap && right == 0) open++;
        }
        return open >= .09f * gap && pockets[0] >= .08f * gap && pockets[1] >= .28f * gap
                && pockets[2] >= .24f * gap && pockets[3] >= .28f * gap;
    }
    // Adjacent numerals can be mistaken for a head and shaft. Require both digit
    // silhouettes independently on two additional systems of staff lines.
    private static boolean repeatedNumeral(ScoreNoteEvent note, float x, List<Crop> crops, List<Copy> copies,
            byte[] gray, byte[] raw, int width, int height) {
        if (note.tiedFromPrevious() || note.beamCount() != 0 || note.augmentationDots() != 0
                || note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || note.crossStaffBeam()
                || note.staffStep() < 1 || note.staffStep() > 7 || note.unbeamedDurationBeats() != 1) return false;
        var first = copies.get(0);
        float y = note.pageY() * height;
        if (Math.abs(x - first.center) > first.gap + .025f * Math.abs(y - first.first)) return false;
        for (var crop : crops) {
            int cx = (crop.left() + crop.right()) / 2, cy = crop.firstLine();
            float g = crop.gap();
            if (Math.abs(x - cx) > .84f * g || Math.abs(g - first.gap) > .1f * first.gap
                    || Math.abs(y - cy - (4 - note.staffStep() * .5f) * g) > .32f * g
                    || cx < g || cx + g >= width || cy < 0 || cy + 4 * g >= height) continue;
            int count = 0;
            for (var c : copies) {
                if (Math.abs(c.first - cy) < 5 * g) continue;
                if (matchingFigures(gray, width, cx, cy, g, c.center, c.first, c.gap)
                        && matchingFigures(raw, width, cx, cy, g, c.center, c.first, c.gap)
                        && ++count >= 2) return true;
            }
        }
        return false;
    }

    static boolean matchingFigures(byte[] pixels, int width, int x, int y, float g, int u, int v, float scale) {
        for (int start = 0; start < 80; start += 40) {
            int both = 0, total = 0;
            for (int j = start; j < start + 40; j++) {
                if (j % 20 < 3 || j % 20 > 17) continue;
                int a = Math.round(y + j * g / 20) * width + x;
                int b = Math.round(v + j * scale / 20) * width + u;
                for (int i = -16; i <= 16; i++) {
                    boolean left = (pixels[a + Math.round(i * g / 20)] & 255) < 165;
                    boolean right = (pixels[b + Math.round(i * scale / 20)] & 255) < 165;
                    if (left) total++;
                    if (right) total++;
                    if (left && right) both++;
                }
            }
            if (total < 250 || total > 1280 || 2 * both < .78f * total) return false;
        }
        return true;
    }
    // A mirrored short rest can share a horizontal strip with a notehead. Require
    // the thin left tail, clear space on its right, and matching literal rests above.
    private static boolean mirroredRest(ScoreNoteEvent n, float x, float gap, List<ScoreRestEvent> rests,
            MeasureRegion bar, byte[] gray, byte[] source, int width, int height) {
        if (n.staffStep() != 5 || n.stemDirection() != 0 || n.tiedFromPrevious() || n.beamCount() != 0
                || n.augmentationDots() != 0 || n.unbeamedDurationBeats() != 1 || n.crossStaffBeam()
                || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || (bar.right() - bar.left()) * width > 9 * gap) return false;
        int y = Math.round(n.pageY() * height);
        int peers = 0;
        for (var r : rests) {
            if (r.measureIndex() != 0 || r.staffIndex() == n.staffIndex() || r.staffCount() != n.staffCount()
                    || r.kind() != ScoreRestEvent.Kind.LITERAL || r.durationBeats() != .5 && r.durationBeats() != 1) continue;
            float dx = Math.abs(n.positionInMeasure() - r.positionInMeasure()) * (bar.right() - bar.left()) * width;
            if (dx < .55f * gap + .018f * Math.abs(r.pageY() * height - y)) peers++;
        }
        return peers >= 3 && leftTail(gray, width, height, Math.round(x), y, gap)
                && leftTail(source, width, height, Math.round(x), y, gap);
    }

    static boolean leftTail(byte[] gray, int w, int h, int x, int y, float g) {
        if (x < g || x + g >= w || y < g || y + 1.5f * g >= h) return false;
        int body = 0, tail = 0, clear = 0;
        for (int j = -Math.round(.90f * g); j < 1.3f * g; j++) {
            float d = j / g;
            if (Math.abs(Math.abs(d) - .5f) < .2f) continue;
            int left = 0, right = 0;
            for (int i = -Math.round(.85f * g); i <= .75f * g; i++) {
                if ((gray[(y + j) * w + x + i] & 255) >= 165) continue;
                if (i < -.18f * g) left++;
                else right++;
            }
            if (d < -.6f && left + right == 0) clear++;
            if (Math.abs(d) < .28f && left >= .35f * g && right >= .32f * g) body++;
            if (d > .71f && left > .10f * g && left < .35f * g && right == 0) tail++;
        }
        return clear >= .15f * g && body >= .18f * g && tail >= .4f * g;
    }


}
