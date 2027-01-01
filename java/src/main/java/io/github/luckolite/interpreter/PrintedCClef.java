// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Confirms the two spines, paired bowls and central notch of a printed C clef. */
final class PrintedCClef {
    private PrintedCClef() {}

    /** A split opening may leave neither bowl tall enough for a component probe. */
    static int pairedOpening(byte[] gray, byte[] source, int w, int h, float bottom, float gap, float first) {
        if (gray == null || gray.length != (long) w * h || source == null || source.length != gray.length
                || !(gap >= 9 && gap <= 32 && first > 3 * gap && first < w)
                || !(bottom >= 4.2f * gap && bottom + .2f * gap < h)) return ScoreNoteEvent.CLEF_UNKNOWN;
        boolean alto = pairedShape(gray, source, w, h, gap, first, bottom - 2 * gap);
        boolean tenor = bottom >= 5.2f * gap && pairedShape(gray, source, w, h, gap, first, bottom - 3 * gap);
        if (alto && tenor) return ScoreNoteEvent.CLEF_UNKNOWN;
        if (alto) return ScoreNoteEvent.CLEF_ALTO;
        if (tenor) return ScoreNoteEvent.CLEF_TENOR;
        var found = openingBody(gray, source, w, h, bottom, gap, first, 9, false);
        return found != null && found.right() < first && (found.clef() == ScoreNoteEvent.CLEF_ALTO
                || found.clef() == ScoreNoteEvent.CLEF_TENOR) ? found.clef() : ScoreNoteEvent.CLEF_UNKNOWN;
    }

    private static boolean pairedShape(byte[] gray, byte[] source, int w, int h, float gap, float first, float center) {
        int begin = Math.max(0, Math.round(first - 16 * gap));
        int end = Math.round(first - 2.65f * gap);
        int row = Math.round(center - 1.25f * gap) * w;
        for (float i = begin; i < end; i += .5f) {
            if ((gray[row + Math.round(i)] & 255) >= 165 || (source[row + Math.round(i)] & 255) >= 165) continue;
            if (ink(gray, w, h, i, center + 2.35f * gap, 0)
                    || ink(gray, w, h, i, center - 2.35f * gap, 0)) continue;
            for (int shift = -1; shift <= 1; shift++) {
                float y = center + shift * .06f * gap;
                if (closeBowls(gray, w, h, i, y, gap)
                        && (source == gray || closeBowls(source, w, h, i, y, gap))) return true;
            }
            for (int stretch = 9; stretch <= 11; stretch++) {
                float sx = gap * stretch * .1f;
                for (int shift = -1; shift <= 1; shift++) {
                    float y = center + shift * .06f * gap;
                    if (matches(gray, w, h, i, y, sx, gap, 165)
                            && (source == gray || matches(source, w, h, i, y, sx, gap, 165))) return true;
                }
            }
        }
        return false;
    }

    // Some compact clefs have a broader central wedge and two smaller,
    // mirrored counters. Verify the separate uprights off the staff lines.
    private static boolean closeBowls(byte[] gray, int w, int h, float x, float y, float gap) {
        float pad = .055f * gap;
        if (x + 2.5f * gap >= w || y < 2.4f * gap || y + 2.4f * gap >= h) return false;
        int spines = 0;
        for (int i = -7; i <= 7; i += 2) {
            float row = y + i * .25f * gap;
            if (ink(gray,w,h,x,row,0) && !ink(gray,w,h,x+.27f*gap,row,0)
                    && ink(gray,w,h,x+.48f*gap,row,pad)) spines++;
        }
        if (spines < 7) return false;
        for (int sign : Probes.SIGNS) {
            float d = gap * sign;
            if (!ink(gray,w,h,x+.85f*gap,y+.25f*d,pad)
                    || !ink(gray,w,h,x+1.39f*gap,y+.5f*d,pad)
                    || !ink(gray,w,h,x+1.05f*gap,y+1.25f*d,pad)
                    || !ink(gray,w,h,x+1.79f*gap,y+1.25f*d,pad)
                    || !ink(gray,w,h,x+1.72f*gap,y+1.7f*d,pad)
                    || ink(gray,w,h,x+1.4f*gap,y+1.25f*d,pad)
                    || ink(gray,w,h,x+1.4f*gap,y+1.55f*d,pad)
                    || ink(gray,w,h,x+1.75f*gap,y+.25f*d,pad)) return false;
        }
        return true;
    }

    static int detect(
            byte[] gray,
            int width,
            int height,
            int minX,
            int maxX,
            int minY,
            int maxY,
            float bottom,
            float gap) {
        if (gray == null
                || gray.length != (long) width * height
                || gap < 4
                || !Float.isFinite(gap)
                || maxY - minY < gap * 2
                || maxY - minY > gap * 5
                || maxX - minX > gap * 3.2f) return ScoreNoteEvent.CLEF_UNKNOWN;
        for (int line : Probes.CLEF_LINES) {
            float center = bottom - line * gap;
            // Segmentation can split a bowl; the raw probes below still require the whole glyph.
            if (minY > center - gap * .5f || maxY < center + gap * .5f) continue;
            for (float stretch : new float[] {.9f, 1f, 1.1f}) {
                float horizontal = gap * stretch;
                for (float x = Math.round(minX - gap * .9f); x <= minX + gap * .3f; x += .5f) {
                    if (matches(gray, width, height, x, center, horizontal, gap, 165)) {
                        // A staff-wide mean may be displaced by one full line.
                        // Require local evidence before assigning an outer position.
                        if (line != 2 && line != 3 && !adjacentRules(gray, width, height, maxX, bottom, gap))
                            return ScoreNoteEvent.CLEF_UNKNOWN;
                        return ScoreNoteEvent.CLEF_SOPRANO - 2 * line;
                    }
                }
            }
        }
        return ScoreNoteEvent.CLEF_UNKNOWN;
    }

    /** Bounded stacked-meter alternative with the identical paired C-clef shape probes.
     * A separate neighboring numerator or denominator must not be swallowed by a clef body. */
    static OpeningBody meterCropBody(byte[] gray, int width, int height, MeterChangeDetector.Crop crop) {
        float gap = crop.gap();
        if (gray == null || gray.length != (long) width * height || !Float.isFinite(gap)
                || gap < 9 || gap > 48 || crop.right() - crop.left() < gap * 1.75f
                || crop.right() - crop.left() > gap * 3.45f) return null;
        float center = crop.firstLine() + 2 * gap;
        if (crop.top() > center - 1.7f * gap || crop.bottom() < center + 1.7f * gap) return null;
        for (float x = Math.max(0, crop.left() - gap * .12f); x < crop.left() + gap * .65f; x += .5f) {
            for (int stretch = 9; stretch <= 11; stretch++) {
                float sx = gap * stretch * .1f;
                int right = Math.round(x + 2.6f * sx);
                if (right < crop.right() - gap * .65f || right > crop.right() + gap * .15f) continue;
                for (int shift = -1; shift <= 1; shift++) {
                    float mid = center + shift * .06f * gap;
                    if (matches(gray, width, height, x, mid, sx, gap, 165))
                        return new OpeningBody(ScoreNoteEvent.CLEF_ALTO, Math.round(x), right, mid);
                }
            }
        }
        return null;
    }

    /** Checks a narrow photographed glyph against a fresh local five-rule reading. */
    static int detectCompressed(
            byte[] gray, int width, int height, int minX, int maxX, int minY, int maxY,
            float trackedBottom, float trackedGap) {
        return detectCompressed(gray, width, height, minX, maxX, minY, maxY, trackedBottom, trackedGap, 165);
    }

    /** An inline cue-size C clef can precede the owning measure boundary. */
    static int detectCueBeforeBar(byte[] gray, int width, int height, int minX, int maxX,
            int minY, int maxY, float bottom, float gap) {
        if (gray == null || gray.length != (long) width * height || gap < 6 || !Float.isFinite(gap)
                || maxX - minX < gap * .9f || maxX - minX > gap * 2.2f
                || maxY - minY < gap * 1.8f || maxY - minY > gap * 3.5f)
            return ScoreNoteEvent.CLEF_UNKNOWN;
        int top = Math.round(bottom - 4 * gap);
        if (top < 0 || Math.round(bottom) >= height) return ScoreNoteEvent.CLEF_UNKNOWN;
        boolean bar = false;
        for (int x = Math.max(0, Math.round(maxX + gap * .15f));
                x < Math.min(width, maxX + gap * 1.1f); x++) {
            if (OmrMeasurePostProcessor.verticalRuleAt(gray, width, x, top,
                    Math.round(bottom), gap)) {
                bar = true;
                break;
            }
        }
        if (!bar) return ScoreNoteEvent.CLEF_UNKNOWN;
        int result = ScoreNoteEvent.CLEF_UNKNOWN;
        for (int line = 2; line <= 3; line++) {
            float center = bottom - line * gap;
            if (minY > center - gap * .5f || maxY < center + gap * .5f) continue;
            boolean found = false;
            for (float sy : new float[]{.68f, .72f, .76f, .8f})
                for (float sx : new float[]{.64f, .68f, .72f, .76f, .8f})
                    for (float x = Math.round(minX - gap * .65f); !found && x <= minX + gap * .15f; x += .5f)
                        found = matches(gray, width, height, x, center, gap * sx, gap * sy, 165);
            if (found) {
                if (result != ScoreNoteEvent.CLEF_UNKNOWN) return ScoreNoteEvent.CLEF_UNKNOWN;
                result = line == 2 ? ScoreNoteEvent.CLEF_ALTO : ScoreNoteEvent.CLEF_TENOR;
            }
        }
        return result;
    }

    static boolean splitAlto(byte[] source, byte[] gray, int width, int height, int minX,
            int maxX, int minY, int maxY, float bottom, float gap) {
        return detectCompressed(gray, width, height, minX, maxX, minY, maxY, bottom, gap)
                        == ScoreNoteEvent.CLEF_ALTO
                && detectCompressed(source, width, height, minX, maxX, minY, maxY, bottom, gap, 130)
                        == ScoreNoteEvent.CLEF_ALTO;
    }

    /** Confirm the compressed clef in both the prepared and original shaded header. */
    static int detectShadedOpening(byte[] source, byte[] gray, int width, int height,
            int minX, int maxX, int minY, int maxY, float bottom, float gap) {
        if (source == gray) return ScoreNoteEvent.CLEF_UNKNOWN;
        int margin = Math.round(gap);
        int limit = ShadedInkWindow.limit(source, width, height,
                minX - margin, minY, maxX + margin, maxY, 165);
        if (limit >= 165) return ScoreNoteEvent.CLEF_UNKNOWN;
        int prepared = detectCompressed(gray, width, height, minX, maxX, minY, maxY, bottom, gap);
        if (prepared == ScoreNoteEvent.CLEF_UNKNOWN) return prepared;
        // Recover the shaded paper gaps while allowing lighter strokes near the shoulders.
        int original = detectCompressed(source, width, height, minX, maxX, minY, maxY,
                bottom, gap, (limit + 165) / 2);
        return original == prepared ? original : ScoreNoteEvent.CLEF_UNKNOWN;
    }

    private static int detectCompressed(byte[] gray, int width, int height, int minX, int maxX,
            int minY, int maxY, float trackedBottom, float trackedGap, int inkLimit) {
        float boxWidth = maxX - minX + 1, boxHeight = maxY - minY + 1;
        if (!Float.isFinite(trackedBottom) || !Float.isFinite(trackedGap) || trackedGap < 4
                || boxWidth < trackedGap * 1.1f || boxWidth > trackedGap * 2.05f
                || boxHeight < trackedGap * 2.6f || boxHeight > trackedGap * 4.55f)
            return ScoreNoteEvent.CLEF_UNKNOWN;
        float[] rules = PrintedDirectionStaff.printedRules(gray, width, height,
                maxX + trackedGap * 1.3f, trackedBottom, trackedGap);
        if (rules == null || Math.abs(rules[0] - trackedBottom) >= trackedGap * .26f
                || Math.abs(rules[1] - trackedGap) >= trackedGap * .12f)
            return ScoreNoteEvent.CLEF_UNKNOWN;
        float bottom = rules[0], gap = rules[1];
        for (int line = 2; line <= 3; line++) {
            float center = bottom - line * gap;
            if (minY > center - gap * .5f || maxY < center + gap * .5f) continue;
            for (float stretch : Probes.COMPRESSED_WIDTHS)
                for (float phase : Probes.COMPRESSED_PHASES)
                    for (float x = Math.round(minX - gap * .9f); x <= minX + gap * .2f; x += .5f)
                        if (matches(gray, width, height, x, center + phase * gap, gap * stretch, gap, inkLimit))
                            return line == 2 ? ScoreNoteEvent.CLEF_ALTO : ScoreNoteEvent.CLEF_TENOR;
        }
        return ScoreNoteEvent.CLEF_UNKNOWN;
    }

    record Courtesy(float x, float y, float gap) {
        boolean ownsBowl(float px, float py) {
            float dx = (px - x) / gap, dy = Math.abs(py - y) / gap;
            return dx >= .53f && dx <= 2.02f && dy >= .34f && dy <= 1.68f;
        }
    }

    /** A compact terminal C clef can have two narrow, tall, reflected bowls. */
    static Courtesy findCourtesy(
            byte[] gray, int w, int h, int left, int right, float bottom, float gap) {
        for (int line = 2; line <= 3; line++) {
            float center = bottom - line * gap;
            for (float x = left; x <= right; x += .5f)
                for (float phase : Probes.COMPRESSED_PHASES) {
                    float y = center + phase * gap;
                    if (matchesCourtesy(gray, w, h, x, y, gap))
                        return new Courtesy(x, y, gap);
                }
        }
        return null;
    }

    private static boolean matchesCourtesy(byte[] gray, int w, int h, float x, float y, float gap) {
        if (x - gap * .15f < 0 || x + gap * 2.1f >= w
                || y - gap * 1.55f < 0 || y + gap * 1.55f >= h) return false;
        for (int sign : Probes.SIGNS) {
            for (float d : Probes.COURTESY_ROWS) {
                float yy = y + sign * d * gap;
                if (!ink(gray, w, h, x, yy, 0)
                        || !ink(gray, w, h, x + gap * .48f, yy, 0)
                        || ink(gray, w, h, x + gap * .31f, yy, 0)
                        || ink(gray, w, h, x + gap * 1.27f, yy, 0)
                        || !ink(gray, w, h, x + gap * 1.72f, yy, 0)) return false;
            }
            float bulb = y + sign * gap * 1.16f;
            float waist = y + sign * gap * .18f;
            if (!ink(gray, w, h, x + gap * .77f, bulb, 0)
                    || !ink(gray, w, h, x + gap * .95f, waist, 0)
                    || ink(gray, w, h, x + gap * 1.87f, waist, 0)) return false;
        }
        return true;
    }

    private static boolean matches(
            byte[] gray, int w, int h, float x, float y, float sx, float sy, int inkLimit) {
        if (x - sx * .2f < 0 || x + sx * 2.6f >= w || y - sy * 2.1f < 0 || y + sy * 2.1f >= h)
            return false;
        // Sample between the staff rules: horizontal staff ink cannot supply a spine.
        int first = 0, second = 0, separation = 0;
        for (int i = -7; i <= 7; i += 2) {
            float dy = i * .25f;
            if (ink(gray, w, h, x, y + dy * sy, sx * .08f, inkLimit)) first++;
            if (ink(gray, w, h, x + sx * .55f, y + dy * sy, sx * .09f, inkLimit)) second++;
            if (!ink(gray, w, h, x + sx * .38f, y + dy * sy, 0, inkLimit)) separation++;
        }
        if (first < 7 || second < 7 || separation < 6) return false;
        int strokes = 0, holes = 0;
        for (int sign : Probes.SIGNS) {
            for (float[] p : Probes.BOWLS)
                if (ink(gray, w, h, x + p[0] * sx, y + sign * p[1] * sy, sx * .12f, inkLimit)) strokes++;
            for (float dy : Probes.HOLE_ROWS)
                if (!ink(gray, w, h, x + sx * 1.6f, y + sign * dy * sy, sx * .10f, inkLimit)) holes++;
        }
        return strokes >= 11 && holes >= 7;
    }

    // Blur can merge the hairline spine with its surround. A single such glyph
    // is ambiguous. Callers must corroborate it on another system.
    static boolean softAlto(byte[] gray, int w, int h, int left, int right, float bottom, float gap) {
        if (gray == null || gray.length != (long) w * h || !Float.isFinite(bottom) || !(gap >= 6 && gap <= 40)) return false;
        float y = bottom - 2 * gap;
        if (y - 2.5f * gap < 0 || y + 2.5f * gap >= h) return false;
        for (int x = Math.max(0, left); x <= left + .55f * gap && x + 2.5f * gap < w; x++) {
            if (right - x < 1.85f * gap || right - x > 2.65f * gap) continue;
            int spine = 0;
            for (int i = -7; i <= 7; i += 2) {
                int row = Math.round(y + i * .25f * gap) * w + x;
                int core = gray[row] & 255;
                if (core < 130 && (gray[row + Math.round(.47f * gap)] & 255) >= core + 48) spine++;
            }
            if (spine < 7 || ink(gray, w, h, x,y - 2.4f * gap, 0)
                    || ink(gray, w, h, x,y + 2.4f * gap, 0)) continue;
            int bowls = 0;
            for (int sign : Probes.SIGNS) {
                float dy = gap * sign;
                if (ink(gray, w, h, x + gap, y + .23f * dy, .08f * gap, 135)
                        && ink(gray, w, h, x + 1.05f * gap, y + 1.48f * dy, .08f * gap, 135)
                        && ink(gray, w, h, x + 2.12f * gap, y + .75f * dy, .08f * gap, 135)
                        && ink(gray, w, h, x + 2.12f * gap, y + 1.25f * dy, .08f * gap, 135)
                        && !ink(gray, w, h, x + 1.55f * gap, y + 1.25f * dy, .08f * gap)
                        && !ink(gray, w, h, x + 2.15f * gap, y + .23f * dy, .08f * gap)) bowls++;
            }
            if (bowls == 2) return true;
        }
        return false;
    }

    private static final class Probes {
        private static final int[] SIGNS = {-1, 1};
        private static final float[] COURTESY_ROWS = {.4f, .8f, 1.18f};
        private static final float[][] BOWLS = {
            {.95f, .25f},
            {1.5f, .25f},
            {2.1f, .5f},
            {2.3f, .75f},
            {2.3f, 1.25f},
            {2.1f, 1.5f},
            {1.9f, 1.75f}
        };
        private static final float[] HOLE_ROWS = {.5f, .75f, 1.25f, 1.5f};
        private static final float[] COMPRESSED_WIDTHS = {.72f, .78f, .84f};
        private static final float[] COMPRESSED_PHASES = {0, -.05f, .05f, -.1f, .1f};

        private static final int[] CLEF_LINES = {2, 3, 0, 1, 4};
        private Probes() {}
    }

    private static boolean ink(byte[] gray, int w, int h, float x, float y, float radius) {
        return ink(gray, w, h, x, y, radius, 165);
    }

    private static boolean ink(byte[] gray, int w, int h, float x, float y, float radius, int inkLimit) {
        int left = Math.max(0, Math.round(x - radius)),
                right = Math.min(w - 1, Math.round(x + radius));
        int top = Math.max(0, Math.round(y - radius)),
                bottom = Math.min(h - 1, Math.round(y + radius));
        int dark = 0, total = 0;
        for (int yy = top; yy <= bottom; yy++)
            for (int xx = left; xx <= right; xx++) {
                total++;
                if ((gray[yy * w + xx] & 255) < inkLimit) dark++;
            }
        return total > 0 && dark >= total * .5f;
    }

    /**
     * Historical movable C: two parallel spines just inside the opening rule,
     * and two opposed lobes straddling a staff line. The spines can be split
     * into separate strokes by the type used to print the staff.
     */
    static int opening(byte[] gray, int w, int h, float bottom, float g, float first) {
        var found = historic(gray, w, h, bottom, g, first);
        return found == null ? ScoreNoteEvent.CLEF_UNKNOWN : found.clef;
    }

    record OpeningBody(int clef, int left, int right, float center) {}

    // A large C clef may split into individual spines and bowls.
    // Locate the paired spines directly, then prove both bowls in both rasters.
    static OpeningBody openingBody(byte[] gray, byte[] source, int w, int h,
            float bottom, float gap, float first) {
        return openingBody(gray, source, w, h, bottom, gap, first, 12, false);
    }

    static OpeningBody clippedOpening(byte[] gray, byte[] source, int w, int h,
            float bottom, float gap, float first) {
        if (!(first < w * .4f && gap <= 32)) return null;
        return openingBody(gray, source, w, h, bottom, gap, first, 9, true);
    }

    private static OpeningBody openingBody(byte[] gray, byte[] source, int w, int h,
            float bottom, float gap, float first, int minimum, boolean clipped) {
        if (gray == null || source == null || gray.length != (long) w * h || source.length != gray.length
                || !Float.isFinite(bottom) || !(gap >= minimum && gap <= 48 && first >= gap && first < w)) return null;
        int begin = Math.max(0, Math.round(first - 14 * gap));
        // A segmented prediction may start on the clef's own left spine.
        int end = Math.min(Math.round(first) + 1, w - Math.round(3 * gap));
        for (int line : Probes.CLEF_LINES) {
            float y = bottom - line * gap;
            if (y < 2.5f * gap || y + 2.5f * gap >= h) continue;
            for (int x = begin; x < end; x++) {
                if (clipped) {
                    if ((line != 2 && line != 3) || x + 3 * gap >= first
                            || !edgeSpine(gray, w, h, x, y, gap)
                            || source != gray && !edgeSpine(source, w, h, x, y, gap)) continue;
                } else {
                    if ((gray[Math.round(y - 1.25f * gap) * w + x] & 255) >= 160) continue;
                    if (!bodySpines(gray, w, h, x, y, gap)) continue;
                    if (source != gray && !bodySpines(source, w, h, x, y, gap)) continue;
                }
                for (float sx : new float[] {gap, gap * 1.12f}) {
                    for (float shift : Probes.COMPRESSED_PHASES) {
                        float mid = y + shift * gap;
                        if (!bodyBowls(gray, w, h, x, mid, sx, gap)
                                || source != gray && !bodyBowls(source, w, h, x, mid, sx, gap)) continue;
                        int right = x + Math.round(2.45f * sx);
                        if (!adjacentRules(gray, w, h, right, bottom, gap)
                                || clipped && source != gray && !adjacentRules(source, w, h, right, bottom, gap)) continue;
                        return new OpeningBody(ScoreNoteEvent.CLEF_SOPRANO - 2 * line, x, right, mid);
                    }
                }
            }
        }
        return null;
    }

    private static boolean edgeSpine(byte[] gray, int w, int h, int x, float y, float gap) {
        if (x < 2 * gap) return false;
        int spine = x + Math.round(gap * .86f);
        // Require the inner spine to survive end to end. Along its left
        // the page must be blank, including where staff lines would pass.
        int left = x - Math.round(gap * .5f);
        for (int row = Math.round(y - 1.85f * gap); row <= y + 1.85f * gap; row++) {
            if ((gray[row * w + spine] & 255) >= 160) return false;
        }
        for (int row = Math.round(y - 2.15f * gap); row <= y + 2.15f * gap; row++)
            for (int col = left; col <= x; col++)
                if ((gray[row * w + col] & 255) < 160) return false;
        int clear = 0;
        for (int i = -7; i <= 7; i += 2) {
            int row = Math.round(y + i * .25f * gap) * w;
            if ((gray[row + spine - Math.round(.16f * gap)] & 255) >= 160
                    && (gray[row + spine + Math.round(.16f * gap)] & 255) >= 160) clear++;
        }
        if (clear < 7) return false;
        for (int sign : Probes.SIGNS)
            if (ink(gray, w, h, spine, y + sign * 2.25f * gap, .07f * gap)) return false;
        return true;
    }

    private static boolean bodySpines(byte[] image, int w, int h, int x, float y, float gap) {
        int misses = 0;
        for (int i = -7; i <= 7; i += 2) {
            int row = Math.round(y + i * .25f * gap) * w + x;
            if ((image[row] & 255) < 160 && (image[row + Math.round(.3f * gap)] & 255) < 160
                    && (image[row + Math.round(.59f * gap)] & 255) >= 160
                    && (image[row + Math.round(.81f * gap)] & 255) < 160) continue;
            if (++misses > 1) return false;
        }
        for (int sign : Probes.SIGNS)
            if (ink(image, w, h, x + .25f * gap, y + sign * 2.25f * gap, .07f * gap)) return false;
        return true;
    }

    private static boolean bodyBowls(byte[] image, int w, int h, int x, float y, float sx, float gap) {
        for (int sign : Probes.SIGNS) {
            float dy = sign * gap;
            if (!ink(image, w, h, x + 1.15f * sx, y + .25f * dy, .10f * gap)) return false;
            // Inner terminals may sit slightly farther outward on either bowl.
            boolean terminal = ink(image, w, h, x + 1.30f * sx, y + 1.25f * dy, .10f * gap)
                    || ink(image, w, h, x + 1.30f * sx, y + 1.35f * dy, .10f * gap);
            if (!terminal
                    || ink(image, w, h, x + 1.61f * sx, y + 1.25f * dy, .05f * gap)
                    || ink(image, w, h, x + 1.56f * sx, y + .75f * dy, .05f * gap)) return false;
            for (float p : new float[] {.75f, 1.25f, 1.75f})
                if (!ink(image, w, h, x + 2.08f * sx, y + p * dy, .11f * gap)) return false;
        }
        return true;
    }

    private record Header(int clef, int x, int base) {}

    static Header historic(byte[] gray, int w, int h, float bottom, float g, float first) {
        if (gray == null || gray.length != (long) w * h || !(g >= 8 && g <= 45)
                || bottom < 3.5f * g || bottom >= h || first <= g) return null;
        int limit = Math.min(Math.round(first - .5f * g), Math.min(w - Math.round(3.5f * g), Math.round(16 * g)));
        int top = Math.max(0, Math.round(bottom - 3.5f * g)), end = Math.round(bottom - .45f * g);
        for (int x = 0; x < limit; x++) {
            int holes = 0;
            for (int y = top; y <= end; y++) {
                if ((gray[y * w + x] & 255) >= 165 && ++holes > .23f * g) break;
            }
            if (holes > .23f * g) continue;
            int base = openingRules(gray, w, h, x, bottom, g);
            if (base < 0 || base + g >= h || base - 4.8f * g < 0
                    || (gray[Math.round(base + .75f * g) * w + x] & 255) < 165
                    || (gray[Math.round(base - 4.75f * g) * w + x] & 255) < 165) continue;
            for (int line = 0; line < 5; line++) {
                int y = Math.round(base - line * g);
                if (historicBody(gray, w, h, x, y, g)) return new Header(ScoreNoteEvent.CLEF_SOPRANO - 2 * line, x, base);
            }
            // Skip the remaining width of this rule.
            x += Math.round(g * .5f);
        }
        return null;
    }

    private static int openingRules(byte[] gray, int w, int h, int x, float bottom, float g) {
        // Check the top and bottom rules locally. Reject internal barlines
        // where all five rules already extend to the left.
        int best = 0, base = -1;
        for (int y = Math.round(bottom - .6f * g); y <= bottom + .6f * g; y++) {
            int top = Math.round(y - 4 * g);
            if (top < 0 || y >= h) continue;
            int right = 0, left = 0;
            for (int j = 1; j <= 20; j++) {
                int dx = Math.round(j * g * .15f);
                if ((gray[top * w + x + dx] & 255) < 165) right++;
                if ((gray[y * w + x + dx] & 255) < 165) right++;
                if (x >= dx && (gray[top * w + x - dx] & 255) < 165) left++;
                if (x >= dx && (gray[y * w + x - dx] & 255) < 165) left++;
            }
            if (right >= 33 && left < 17 && right > best) {
                best = right;
                base = y;
            }
        }
        return base;
    }

    private static boolean historicBody(byte[] gray, int w, int h, int x, int y, float g) {
        if (y < 2.8f * g || y + 1.6f * g >= h) return false;
        for (int a = x + Math.round(.5f * g); a <= x + 1.2f * g; a++) {
            if (!spine(gray, w, a, y, g)) continue;
            for (int b = a + Math.round(.35f * g); b <= a + .75f * g; b++) {
                if (!spine(gray, w, b, y, g)) continue;
                int open = 0;
                for (int j = -17; j <= 4; j++)
                    if ((gray[Math.round(y + j * .1f * g) * w + (a + b) / 2] & 255) >= 165) open++;
                if (open < 12) continue;
                int top = 0, low = 0, clear = 0;
                for (int j = 2; j <= 15; j++) {
                    int col = b + Math.round(j * .1f * g);
                    if ((gray[Math.round(y - .46f * g) * w + col] & 255) < 165) top++;
                    if ((gray[Math.round(y + .46f * g) * w + col] & 255) < 165) low++;
                    if ((gray[Math.round(y - 1.45f * g) * w + col] & 255) >= 165
                            && (gray[Math.round(y + 1.45f * g) * w + col] & 255) >= 165) clear++;
                }
                if (top >= 4 && low >= 4 && clear >= 9) return true;
            }
        }
        return false;
    }

    private static boolean spine(byte[] gray, int w, int x, int y, float g) {
        int dark = 0;
        for (int j = -18; j <= 4; j++)
            if ((gray[Math.round(y + j * .1f * g) * w + x] & 255) < 165) dark++;
        return dark >= 17 && (gray[Math.round(y - 2.65f * g) * w + x] & 255) >= 165
                && (gray[Math.round(y + 1.4f * g) * w + x] & 255) >= 165;
    }

    private static boolean adjacentRules(byte[] gray, int w, int h, int right, float bottom, float g) {
        int left = right + Math.round(.3f * g), stop = Math.min(w, right + Math.round(2.1f * g));
        if (left < 0 || stop - left < g) return false;
        for (int line = 0; line < 5; line++) {
            int y = Math.round(bottom - line * g), supported = 0;
            int radius = Math.round(.15f * g);
            for (int x = left; x < stop; x++)
                for (int row = Math.max(0, y - radius); row <= Math.min(h - 1, y + radius); row++)
                    if ((gray[row * w + x] & 255) < 165) {
                        supported++;
                        break;
                    }
            if (supported < .75f * (stop - left)) return false;
        }
        return true;
    }
    record KeyInk(int fifths, float left, float base, float g, float f, float c, float last) {
        boolean owns(float x, float y) {
            if (x - left < 2.95f * g && x > left && Math.abs(y - base) < .9f * g) return true;
            if (fifths <= 0 || x < left + 3.5f * g || x > last + .55f * g) return false;
            return Math.abs(x - f) < .42f * g && Math.abs(y - (base - 1.5f * g)) < .48f * g
                    || fifths >= 2 && Math.abs(x - c) < .42f * g && Math.abs(y - (base - 3.5f * g)) < .48f * g
                    || fifths >= 3 && Math.abs(x - last) < .42f * g && Math.abs(y - (base - 2 * g)) < .48f * g;
        }
    }

    // Earlier type uses a crossed mark in a single space for a sharp.
    // Decode only the initial ordered signature, never an isolated mid-bar mark.
    static KeyInk signature(byte[] gray, int w, int h, float bottom, float gap) {
        var header = historic(gray, w, h, bottom, gap, w);
        if (header == null || header.clef != ScoreNoteEvent.CLEF_SOPRANO) return null;
        int left = header.x, y = header.base;
        if (left + 10 * gap >= w) return null;
        int f = cross(gray, w, y - 1.5f * gap, left + 3.7f * gap, left + 5.9f * gap, gap);
        if (f < 0) {
            for (int x = Math.round(left + 3.9f * gap); x <= left + 6 * gap; x++)
                if (flat(gray, w, x, Math.round(y - 3 * gap), gap))
                    return new KeyInk(-1, left, y, gap, -1, -1, x);
            return null;
        }
        int c = cross(gray, w, y - 3.5f * gap, f + .95f * gap, f + 1.6f * gap, gap);
        if (c < 0) return new KeyInk(1, left, y, gap, f, -1, f);
        int g = cross(gray, w, y - 2 * gap, c + .95f * gap, c + 1.65f * gap, gap);
        return new KeyInk(g < 0 ? 2 : 3, left, y, gap, f, c, g < 0 ? c : g);
    }

    static boolean flat(byte[] gray, int w, int x, int y, float g) {
        int upright = 0, loop = 0, open = 0;
        for (int i = -8; i <= 4; i++) {
            int row = Math.round(y + i * .1f * g) * w;
            if ((gray[row + x] & 255) < 165) upright++;
            if (i < -2 && (gray[row + x + Math.round(.5f * g)] & 255) >= 165) open++;
            if (i >= -2 && (gray[row + x + Math.round(.49f * g)] & 255) < 165) loop++;
        }
        return upright >= 11 && open >= 4 && loop >= 4;
    }

    static int cross(byte[] gray, int width, float y, float start, float end, float gap) {
        if (y < gap || y + gap >= gray.length / width || start < gap || end + gap >= width) return -1;
        int best = -1, score = 0;
        for (int x = Math.round(start); x <= end; x++) {
            int top = 0, waist = 0, low = 0, outside = 0, center = 0;
            for (int i = -6; i <= 6; i++) {
                int col = Math.round(x + i * .1f * gap);
                if ((gray[Math.round(y - .3f * gap) * width + col] & 255) < 165) top++;
                if ((gray[Math.round(y + .3f * gap) * width + col] & 255) < 165) low++;
                if ((gray[Math.round(y) * width + col] & 255) < 165) {
                    waist++;
                    if (Math.abs(i) <= 2) center++;
                }
                if ((gray[Math.round(y - .7f * gap) * width + col] & 255) < 165) outside++;
                if ((gray[Math.round(y + .7f * gap) * width + col] & 255) < 165) outside++;
            }
            int support = top + low + center * 2 - waist;
            if (center >= 4 && top >= 6 && low >= 6 && waist >= 4 && waist <= 9
                    && outside <= 6 && top + low > 2 * waist && support > score) {
                score = support;
                best = x;
            }
        }
        return best;
    }
    // Short, square naturals in older type have two uprights but no
    // projecting crossbars. A sharp reaches beyond its parallel stems.
    static boolean squareNatural(byte[] gray, int w, int h, int x, int y, float gap) {
        if (gray == null || gray.length != (long) w * h || !(gap >= 10 && gap <= 36)
                || x < gap || x + gap >= w || y < gap || y + gap >= h) return false;
        int half = Math.round(.27f * gap), outer = Math.round(.48f * gap);
        for (int dir : new int[]{-1, 1}) {
            int spine = 0, bar = 0, open = 0;
            for (int dy = 0; dy <= .72f * gap; dy++) {
                int row = (y + dir * dy) * w + x;
                if ((gray[row - half] & 255) < 165 && (gray[row + half] & 255) < 165) spine++;
                if (dy < .25f * gap || dy > .62f * gap) continue;
                if ((gray[row - outer] & 255) > 165 && (gray[row + outer] & 255) > 165) {
                    open++;
                    int dark = 0;
                    for (int dx = -half; dx <= half; dx++) if ((gray[row + dx] & 255) < 165) dark++;
                    if (dark >= 1.65f * half) bar++;
                }
            }
            if (spine < .53f * gap || bar < .11f * gap || open < .17f * gap) return false;
        }
        return true;
    }

    // Tall parallel stems require a natural, even if a staff rule splits the center.
    static boolean boxedNatural(byte[] gray, int w, int h, float px, float py, float gap) {
        if (gray == null || gray.length != (long) w * h || !(gap >= 12 && gap <= 36 && px >= 3 * gap
                && py >= 2 * gap && py + 2 * gap < h && px < w)) return false;
        int y = Math.round(py), half = Math.round(.27f * gap);
        for (int x = Math.round(px - 1.4f * gap); x <= px - .89f * gap; x++) {
            int left = 0, right = 0, top = 0, bottom = 0, outside = 0;
            for (int dy = -Math.round(.74f * gap); dy <= .74f * gap; dy++) {
                int row = (y + dy) * w + x;
                if ((gray[row - half] & 255) < 165 || (gray[row - half + 1] & 255) < 165) left++;
                if ((gray[row + half] & 255) < 165 || (gray[row + half - 1] & 255) < 165) right++;
                if (Math.abs(dy) < .25f * gap) continue;
                if ((gray[row - Math.round(.47f * gap)] & 255) < 165
                        || (gray[row + Math.round(.47f * gap)] & 255) < 165) outside++;
                int dark = 0;
                for (int dx = -half; dx <= half; dx++) if ((gray[row + dx] & 255) < 165) dark++;
                if (dark > 1.65f * half) {
                    if (dy > 0) bottom++;
                    else top++;
                }
            }
            if (left >= 1.22f * gap && right >= 1.22f * gap && Math.min(top, bottom) >= .16f * gap
                    && outside <= .21f * gap) return true;
        }
        return false;
    }

}
