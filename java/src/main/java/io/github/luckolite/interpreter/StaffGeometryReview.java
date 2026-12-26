// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Optical uncertainty only. A midpoint between staff positions is never evidence for changing the pitch. */
final class StaffGeometryReview {
    private StaffGeometryReview() {}

    record Flag(int measureIndex, int staffIndex, int sourceNoteIndex,
            int step, float opticalPosition, float gap) {}

    static List<Flag> inspect(ScorePageInterpretation score, byte[] labels, byte[] original,
            int width, int height) {
        return measure(score, labels, original, width, height, -1);
    }

    static List<Flag> measure(ScorePageInterpretation score, byte[] labels, byte[] original,
            int width, int height, int only) {
        if (score == null || labels == null || original == null || width < 97 || height < 24
                || labels.length != (long) width * height || original.length != labels.length)
            return List.of();
        var result = new ArrayList<Flag>();
        float[] rows = new float[32];
        boolean[] bilateral = new boolean[rows.length];
        for (int i = Math.max(0, only); i < score.notes().size() && (only < 0 || i == only); i++) {
            var n = score.notes().get(i);
            int bar = n.measureIndex(), step = n.staffStep();
            if (bar < 0 || bar >= score.measures().size() || !Float.isFinite(n.pageY())
                    || !Float.isFinite(n.positionInMeasure()) || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || step < -2 || step > 10
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) continue;
            var m = score.measures().get(bar);
            float y = n.pageY() * height;
            int x = Math.round(width * (m.left() + (m.right() - m.left()) * n.positionInMeasure()));
            if (x < 48 || x >= width - 48 || Math.round(y) < 3 || Math.round(y) >= height - 3
                    || !hasHead(labels, original, width, x, Math.round(y))) continue;
            int start = Math.max(0, Math.round(y - Math.max(1, 9 - step) * 16));
            int stop = Math.min(height - 1, Math.round(y + Math.max(1, step + 1) * 16));
            int count = findRules(labels, original, width, x, start, stop, rows, bilateral);
            float chosenGap = 0, chosenPosition = 0;
            for (int a = 0; a + 4 < count; a++) {
                // Least-squares fit limits the effect of a partially occluded outer rule.
                float gap = (2 * (rows[a + 4] - rows[a]) + rows[a + 3] - rows[a + 1]) / 10;
                float middle = 0;
                int supported = 0;
                for (int j = a; j <= a + 4; j++) {
                    middle += rows[j];
                    if (bilateral[j]) supported++;
                }
                middle *= .2f;
                if (supported < 3) continue;
                if (gap < 6 || gap > 32) continue;
                float position = 4 + (middle - y) * 2 / gap;
                float distance = Math.abs(position - step);
                if (distance > .8f || !regular(rows, a, middle, gap)) continue;
                if (chosenGap != 0) {
                    chosenGap = 0;
                    break;
                }
                chosenGap = gap;
                chosenPosition = position;
            }
            if (chosenGap != 0 && (only >= 0 || Math.abs(chosenPosition - step) >= .38f))
                result.add(new Flag(bar, n.staffIndex(), i, step, chosenPosition, chosenGap));
        }
        return List.copyOf(result);
    }

    private static boolean hasHead(byte[] labels, byte[] original, int w, int x, int y) {
        int hits = 0, darkRows = 0;
        for (int j = y - 3; j <= y + 3; j++) {
            int dark = 0;
            for (int p = j * w + x - 4; p <= j * w + x + 4; p++) {
                if (labels[p] == OmrMeasurePostProcessor.SYMBOL && (original[p] & 255) < 120)
                    dark++;
                if (labels[p] == OmrMeasurePostProcessor.NOTEHEAD && (original[p] & 255) < 205
                        && ++hits >= 3) return true;
            }
            if (dark >= 6) darkRows++;
        }
        return darkRows >= 5;
    }

    // Sample both wings outside the head. Raw ink, weighted by contrast, refines the
    // centre of the labelled band to avoid a one-pixel shift from a ragged mask.
    private static int findRules(byte[] labels, byte[] source, int w, int x, int start, int stop,
            float[] rows, boolean[] bilateral) {
        int count = 0, mass = 0;
        long moment = 0;
        boolean both = false;
        for (int y = start; y <= stop; y++) {
            int p = y * w + x, left = 0, right = 0;
            for (int d = 12; d <= 48; d += 2) {
                if (labels[p - d] == OmrMeasurePostProcessor.STAFF)
                    left += Math.max(0, 215 - (source[p - d] & 255));
                if (labels[p + d] == OmrMeasurePostProcessor.STAFF)
                    right += Math.max(0, 215 - (source[p + d] & 255));
            }
            if (left + right >= 275) {
                both |= left >= 80 && right >= 80;
                mass += left + right;
                moment += (long) y * (left + right);
            } else if (mass > 0) {
                if (count == rows.length) return 0;
                bilateral[count] = both;
                both = false;
                rows[count++] = moment / (float) mass;
                moment = mass = 0;
            }
        }
        return count;
    }

    private static boolean regular(float[] rows, int a, float middle, float gap) {
        for (int i = 0; i < 5; i++)
            if (Math.abs(rows[a + i] - middle - (i - 2) * gap) > gap * .12f) return false;
        return true;
    }

    // Small staves can lose most of a voice yet leave a plausible clock.
    // Use the original paper for both frames, independently of segmented lines.
    record Pair(float upper, float lower, float step, float unitX, float contrast, int width, byte[] source) {}

    // An unjoined preview can mistake the two hooks for an isolated
    // approach. Keep that approach if any oblique ink survives on the
    // incoming side of the target away from the staff rules.
    static boolean clearApproach(Pair frame, ScoreNoteEvent n, float x) {
        if (frame == null || frame.source() == null || frame.width() <= 0) return false;
        int w = frame.width(), h = frame.source().length / w;
        float g = w * frame.unitX();
        int left = Math.round(x * w - 1.6f * g), right = Math.round(x * w - .8f * g);
        int first = Math.round(n.pageY() * h), last = first + Math.round(1.6f * g);
        float bottom = (n.staffIndex() == 0 ? frame.upper() : frame.lower()) * h;
        if (!(g >= 9 && g <= 24 && left >= 0 && right < w && first >= 0 && last < h)) return false;
        for (int row = first; row <= last; row++) {
            float phase = (bottom - row) / g;
            int line = Math.round(phase);
            if (line >= 0 && line <= 4 && Math.abs(phase - line) < .14f) continue;
            for (int col = left; col <= right; col++)
                if ((frame.source()[row * w + col] & 255) < 190) return false;
        }
        return true;
    }

    static Pair frame(byte[] gray, int w, int h, float start, float end) {
        return fit(gray, w, h, start, end, 10);
    }

    // For an isolated staff both outer staff positions coincide.
    static Pair single(byte[] gray, int w, int h) {
        return fit(gray, w, h, .1f, .94f, 5);
    }

    private static Pair fit(byte[] gray, int w, int h, float start, float end, int rules) {
        if (w < 1024 || w > 2048 || !Float.isFinite(start + end) || h < 48 || gray == null || gray.length != (long) w * h) return null;
        int left = Math.round(start * w), right = Math.round(end * w);
        if (left < 0 || right > w || right - left < .55f * w) return null;
        int[] rows = new int[rules];
        int stride = w / 256, required = Math.round(.72f * (right - left) / stride);
        int count = 0, peak = 0;
        for (int y = 1; y < h - 1; y++) {
            int hits = 0, mass = 0;
            for (int x = left; x < right; x += stride)
                if ((gray[y * w + x] & 255) < 220) {
                    hits++;
                    mass += 255 - (gray[y * w + x] & 255);
                }
            if (hits < required) peak = 0;
            else {
                if (peak == 0 && ++count > rows.length) return null;
                if (mass > peak) rows[count - 1] = y;
                peak = Math.max(peak, mass);
            }
        }
        if (count != rows.length) return null;
        float gap = rules == 5 ? (rows[4] - rows[0]) * .25f : (rows[4] - rows[0] + rows[9] - rows[5]) * .125f;
        if (gap < 4 || gap > 22 || rules == 10 && (rows[5] - rows[4] < 2 * gap || rows[5] - rows[4] > 12 * gap))
            return null;
        for (int i = 1; i < rows.length; i++)
            if (i != 5 && Math.abs(rows[i] - rows[i - 1] - gap) > .25f * gap) return null;
        // A sharper rule is independent source evidence. An enlarged
        // preview without that gain needs per-head confirmation.
        int contrast = 0, samples = 0;
        for (int row : rows) {
            for (int x = left; x < right; x += stride) {
                int at = row * w + x;
                contrast += Math.min(gray[at - w] & 255, gray[at + w] & 255) - (gray[at] & 255);
                samples++;
            }
        }
        return new Pair((float) rows[4] / h, (float) rows[rules - 1] / h, gap / h, gap / w, (float) contrast / samples, w, gray);
    }

    static Pair undersampled(ScorePageInterpretation score, byte[] labels, byte[] gray, int w, int h) {
        return undersampled(score, labels, gray, w, h, false);
    }

    // When the clock already requires a reread, keep its source geometry
    // for checking flagged durations even on slightly larger staves.
    static Pair undersampled(ScorePageInterpretation score, byte[] labels, byte[] gray, int w, int h,
            boolean rhythm) {
        if (score == null || w >= 2048 || w < 1024 || labels == null || labels.length != (long) w * h
                || score.meterChanges().size() > 2
                || score.measures().size() < 3 || score.notes().size() < 8 || score.openingPickup()
                || !score.rests().isEmpty() || !score.multiRestGroups().isEmpty()) return null;
        int count = score.notes().get(0).staffCount();
        if (count < 1 || count > 2) return null;
        for (var n : score.notes())
            if (n.staffCount() != count || n.staffIndex() < 0 || n.staffIndex() >= count
                    || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()) return null;
        var first = score.measures().get(0);
        var last = score.measures().get(score.measures().size() - 1);
        if (Math.abs(last.bottom() - first.top()) * h > 280) return null;
        var frame = frame(gray, w, h, first.left(), last.right());
        // Dense subdivisions can still lose the channel between two
        // hooks above ten pixels. Only use additional detail if a
        // clock is disputed and the target staff still fits the raster.
        if (frame == null || frame.step() * h > Math.max(10f, 22f * w / 2048)
                || frame.step() * h > 7.5f && !rhythm) return null;
        int gap = Math.round(frame.step() * h);
        for (int hand = 0; hand < 2; hand++) {
            int bottom = Math.round((hand == 0 ? frame.upper() : frame.lower()) * h);
            int occupied = 0;
            for (int zone = 0; zone < 4; zone++) {
                int ink = 0;
                for (int y = Math.max(0, bottom - 4 * gap); y <= bottom; y++)
                    for (int x = w * zone / 4; x < w * (zone + 1) / 4; x++)
                        if (labels[y * w + x] == OmrMeasurePostProcessor.NOTEHEAD
                                && (gray[y * w + x] & 255) < 160) ink++;
                if (ink >= gap * gap * .7f) occupied++;
            }
            if (occupied < 3) return null;
        }
        if (count == 1) {
            int top = Math.round((frame.lower() - 4 * frame.step()) * h);
            int bottom = Math.round(frame.upper() * h);
            int firstJoin = -1;
            for (int x = 0; x < w; x++) {
                int ink = 0;
                for (int y = bottom + 1; y < top; y++)
                    if ((gray[y * w + x] & 255) < 238) ink++;
                if (ink < .9f * (top - bottom - 1)) continue;
                if (firstJoin < 0) firstJoin = x;
                else if (x - firstJoin > w * .15f) return frame;
            }
            return null;
        }
        return frame;
    }


    // Require physical connectors at the proposed internal bar boundaries.
    static boolean joined(ScorePageInterpretation score, Pair frame, byte[] gray, int w, int h) {
        int top = Math.round(frame.upper() * h) + 1;
        int bottom = Math.round((frame.lower() - 4 * frame.step()) * h);
        int spread = Math.round(.8f * frame.unitX() * w);
        for (int i = 1; i < score.measures().size(); i++) {
            var left = score.measures().get(i - 1);
            var right = score.measures().get(i);
            if (!(left.left() < left.right() && left.right() <= right.left()
                    && right.left() < right.right())) return false;
            int x = Math.round((left.right() + right.left()) * .5f * w);
            if (!(ruleCoverage(gray, w, x, spread, top, bottom) >= .9f)) return false;
        }
        return true;
    }

    private static float ruleCoverage(byte[] gray, int w, int x, int spread, int top, int bottom) {
        if (gray == null || w <= 0 || top < 0 || bottom <= top || bottom > gray.length / w) return Float.NaN;
        int peak = 0;
        for (int j = Math.max(0, x - spread); j <= Math.min(w - 1, x + spread); j++) {
            int ink = 0;
            for (int y = top; y < bottom; y++)
                if ((gray[y * w + j] & 255) < 238) ink++;
            peak = Math.max(peak, ink);
        }
        return (float) peak / (bottom - top);
    }

    // Aligned stems can be mistaken for a bar. Every retained boundary
    // must still be joined in both images, with a single unsupported cut.
    static boolean unsupportedCut(ScorePageInterpretation a, ScorePageInterpretation b,
            Pair preview, Pair detail) {
        if (a.measures().size() != b.measures().size() + 1
                || preview.source() == null || preview.width() <= 0
                || !joined(b, preview, preview.source(), preview.width(), preview.source().length / preview.width()))
            return false;
        boolean skipped = false;
        for (int i = 1, j = 1; i < a.measures().size(); i++) {
            var left = a.measures().get(i - 1);
            var right = a.measures().get(i);
            if (!(left.left() < left.right() && left.right() <= right.left() && right.left() < right.right()))
                return false;
            float cut = (left.right() + right.left()) * .5f;
            if (j < b.measures().size()) {
                float next = (b.measures().get(j - 1).right() + b.measures().get(j).left()) * .5f;
                if (Math.abs(cut - next) < .6f * preview.unitX()) {
                    j++;
                    continue;
                }
            }
            if (skipped || !openBetween(preview, cut, .95f) || !openBetween(detail, cut, .85f)) return false;
            skipped = true;
        }
        return skipped;
    }

    private static boolean openBetween(Pair frame, float cut, float maximum) {
        byte[] gray = frame.source();
        if (gray == null || frame.width() <= 0) return false;
        int w = frame.width(), h = gray.length / w;
        int x = Math.round(cut * w), spread = Math.round(.8f * frame.unitX() * w);
        int top = Math.round(frame.upper() * h), bottom = Math.round((frame.lower() - 4 * frame.step()) * h);
        int span = Math.round(4 * frame.step() * h);
        return x >= spread && x + spread < w
                && ruleCoverage(gray, w, x, spread, top + 1, bottom) < .3f
                && ruleCoverage(gray, w, x, spread, top - span, top) < maximum
                && ruleCoverage(gray, w, x, spread, bottom, bottom + span) < maximum;
    }

    // An explicit cancellation needs ink before the note, independently of pitch carry.
    static boolean sign(Pair frame, byte[] gray, byte[] labels, int w, int h, float x, float y) {
        int gap = Math.round(frame.unitX() * w);
        int rows = 0, hits = 0;
        for (int j = Math.max(0, Math.round(y * h) - gap); j <= Math.min(h - 1, Math.round(y * h) + gap); j++) {
            int before = hits;
            for (int i = Math.max(0, Math.round(x * w) - 2 * gap); i < Math.round(x * w) - gap / 2; i++) {
                int p = j * w + i;
                if (labels[p] == OmrMeasurePostProcessor.CLEF_OR_KEY && (gray[p] & 255) < 160) hits++;
            }
            if (hits > before) rows++;
        }
        return rows >= gap && hits >= gap * gap * .25f;
    }


    // A narrow preview can quantize the outer edge of a shared head to
    // another staff step. Check the full extent, including the second head.
    static boolean outline(Pair frame, byte[] labels, byte[] gray, int width, int height,
            float x, float y, int step, int staff, int companion) {
        float gap = frame.step() * height;
        float bottom = (staff == 0 ? frame.upper() : frame.lower()) * height;
        float cy = bottom - .5f * step * gap;
        if (gap < 9 || Math.abs(cy - y * height) > .14f * gap) return false;
        float other = cy - companion * .5f * gap;
        int cx = Math.round(x * width);
        int half = Math.round(1.32f * gap);
        int lo = Math.round(Math.min(cy, other) - gap);
        int hi = Math.round(Math.max(cy, other) + gap);
        if (lo < 0 || hi >= height || cx < half || cx + half >= width) return false;
        int first = -1, last = -1, peak = 0;
        for (int j = lo; j <= hi; j++) {
            int ink = 0;
            for (int i = cx - half; i <= cx + half; i++) {
                int p = j * width + i;
                if (labels[p] == OmrMeasurePostProcessor.NOTEHEAD && (gray[p] & 255) < 170) ink++;
            }
            if (ink < .45f * gap) continue;
            if (first < 0) first = j;
            else if (j != last + 1) return false;
            last = j;
            peak = Math.max(peak, ink);
        }
        return peak >= (companion == 0 ? .9f : 1.52f) * gap
                && peak < (companion == 0 ? 1.52f : 2.6f) * gap
                && Math.abs(first - Math.min(cy, other) + .45f * gap) < .2f * gap
                && Math.abs(last - Math.max(cy, other) - .45f * gap) < .2f * gap;
    }


    // Enlargement can separate touching labels but supplies no new ink.
    // Every proposed head needs a broad footprint at its original location
    // and a segmented body above and below the fitted center on the retry.
    static boolean supported(Pair original, Pair frame, byte[] gray, byte[] labels, int w, int h,
            float x, ScoreNoteEvent n) {
        if (w < 1.5f * original.width() || frame.unitX() * w < 9
                || frame.contrast() < 3 || !Float.isFinite(n.pageY())) return false;
        float bottom = n.staffIndex() == 0 ? frame.upper() : frame.lower();
        float center = bottom - n.staffStep() * frame.step() * .5f;
        return footprint(original.source(), null, original.width(), original.unitX(), x, n.pageY())
                && footprint(gray, labels, w, frame.unitX(), x, center);
    }

    private static boolean footprint(byte[] gray, byte[] labels, int w, float spacing, float x, float y) {
        int h = gray.length / w;
        float gap = w * spacing;
        int r = Math.round(.95f * gap), cx = Math.round(x * w);
        int top = Math.round(y * h - .43f * gap), bottom = Math.round(y * h + .43f * gap);
        if (gray == null || w <= 0 || top < 0 || bottom >= h || cx < r || cx + r >= w) return false;
        int total = 0, rows = 0, wings = 0;
        for (int j = top; j <= bottom; j++) {
            int ink = 0;
            for (int i = cx - r; i <= cx + r; i++) {
                int p = j * w + i;
                if ((gray[p] & 255) < 155 && (labels == null || labels[p] == OmrMeasurePostProcessor.NOTEHEAD))
                    ink++;
            }
            total += ink;
            if (ink >= .4f * gap) rows++;
            if (ink >= 2 && Math.abs(j - y * h) >= .12f * gap) wings |= j < y * h ? 1 : 2;
        }
        float minimum = labels == null ? .55f : .35f;
        return wings == 3 && total >= minimum * gap * gap && rows >= minimum * gap;
    }

}
