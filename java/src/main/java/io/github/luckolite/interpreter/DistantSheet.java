// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Finds a distant sheet without assuming the camera was centered on it. */
final class DistantSheet {
    private DistantSheet() {}

    interface Segmenter {
        byte[] predict(byte[] gray, int width, int height) throws Exception;
    }

    interface Reader {
        ScorePageInterpretation decode(CameraPerspective.Rasters page) throws Exception;
    }

    // Reusing the small source mask loses heads no subsequent enlargement can recover.
    // The adapters supply only the existing model and page decoder for their platform.
    static ScorePageInterpretation read(CameraPerspective camera, byte[] gray, int width, int height,
            Segmenter segmenter, Reader reader) throws Exception {
        return read(camera, gray, width, height, null, segmenter, reader);
    }

    record Original(byte[] pixels, int width, int height) {
        Original {
            if (width < 1 || height < 1 || (long) width * height != pixels.length)
                throw new IllegalArgumentException("Invalid original raster");
        }
    }

    static Original readOriginal(java.nio.file.Path path) throws java.io.IOException {
        if (path == null) return null;
        try (var in = new java.io.DataInputStream(new java.io.BufferedInputStream(
                java.nio.file.Files.newInputStream(path)))) {
            int width = in.readInt(), height = in.readInt();
            long size = (long) width * height;
            if (width < 1 || height < 1 || size > 48_000_000)
                throw new java.io.IOException("Invalid original image size");
            byte[] pixels = new byte[(int) size];
            in.readFully(pixels);
            if (in.read() != -1) throw new java.io.IOException("Trailing original image pixels");
            return new Original(pixels, width, height);
        }
    }

    static CameraPerspective.Rasters crop(CameraPerspective camera, byte[] gray, int width, int height,
            Original original) {
        if (original == null) return camera.crop(gray, width, height, width);
        if (original.width() <= width || Math.abs((double) original.height() * width / original.width() - height) > 1)
            throw new IllegalArgumentException("Original and preview dimensions disagree");
        return camera.crop(original.pixels(), original.width(), original.height(), width);
    }

    static ScorePageInterpretation read(CameraPerspective camera, byte[] gray, int width, int height,
            Original original, Segmenter segmenter, Reader reader) throws Exception {
        if (!TablatureDecoder.detect(gray, width, height).isEmpty()) return null;
        try {
            var page = crop(camera, gray, width, height, original);
            if (page == null || !TablatureDecoder.detect(page.gray(), page.width(), page.height()).isEmpty())
                return null;
            byte[] labels = segmenter.predict(page.gray(), page.width(), page.height());
            var score = reader.decode(new CameraPerspective.Rasters(
                    labels, page.gray(), page.gray(), page.width(), page.height()));
            return CameraPaperBoundary.acceptsRectified(score) ? score : null;
        } catch (IllegalArgumentException | java.io.IOException unusableCrop) {
            return null;
        }
    }

    // A source-only rescue lacks independent preview staff support. Require
    // resolved pitches throughout, rather than exporting guessed staff defaults.
    static boolean acceptsRescue(ScorePageInterpretation score, CameraPerspective camera, Original source) {
        if (score == null || source == null || score.notes().isEmpty()) return false;
        // In a dense multi-staff system unresolved barlines can merge whole
        // measures. Require real samples across the 1024-column staff proof.
        double columns = (camera.source(1, .5).x() - camera.source(0, .5).x()) * source.width();
        for (var note : score.notes()) {
            if (note.clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN
                    || (note.staffCount() > 1 && columns < 1024)) return false;
        }
        return true;
    }

    static CameraPerspective detect(byte[] gray, int width, int height) {
        return DistantPaperOutline.detect(gray, width, height);
    }

    static CameraPerspective checked(CameraPerspective.Point tl, CameraPerspective.Point tr,
            CameraPerspective.Point br, CameraPerspective.Point bl, byte[] gray, int width, int height) {
        return checked(tl, tr, br, bl, gray, width, height, null);
    }

    // Retain only the first four-edge fit. An outline alone never authorizes inference.
    static final class Probe {
        private CameraPerspective outline;
        private double aspect;

        boolean pending() { return outline != null; }

        CameraPerspective verify(Original source, int width, int height) {
            if (outline == null || source == null || source.width() <= width
                    || Math.abs((double) source.height() * width / source.width() - height) > 1) return null;
            return prove(outline, aspect, source.pixels(), source.width(), source.height(), width);
        }
    }

    static CameraPerspective checked(CameraPerspective.Point tl, CameraPerspective.Point tr,
            CameraPerspective.Point br, CameraPerspective.Point bl, byte[] gray, int width, int height, Probe probe) {
        double span = (tr.x() - tl.x() + br.x() - bl.x()) * .5;
        double ratio = (bl.y() - tl.y() + br.y() - tr.y()) * .5 * height / (span * width);
        // Beyond 4x magnification require enough source pixels to resolve the rules.
        if (span < .25 && span * width < 270) return null;
        if (!(span >= .14 && span <= .79 && ratio >= .68 && ratio <= 1.72)) return null;
        var candidate = CameraPerspective.distantSheet(tl, tr, br, bl, (int) Math.round(width * ratio));
        if (candidate == null) return null;
        var result = prove(candidate, ratio, gray, width, height, width);
        if (result == null && probe != null && !probe.pending() && span * width < 768) {
            probe.outline = candidate;
            probe.aspect = ratio;
        }
        return result;
    }

    private static CameraPerspective prove(CameraPerspective candidate, double ratio,
            byte[] gray, int sourceWidth, int sourceHeight, int width) {
        int rows = (int) Math.round(1024 * ratio);
        int[] intensity = new int[rows];
        byte[] samples = new byte[rows * 128];
        if (!candidate.samplePaper(gray, sourceWidth, sourceHeight, intensity, 0, samples)) return null;
        int gap = staffGap(intensity, 128);
        double slope = residualSlope(samples, rows);
        if (slope != 0) {
            int aligned = alignedGap(samples, rows, slope);
            if (aligned > 0) {
                var adjusted = candidate.adjustedPaper(analysisWidth(width, aligned), ratio, slope);
                if (adjusted != null) return adjusted;
            }
        }
        if (gap == 0) gap = alignedGap(samples, rows, 0);
        if (gap == 0) return null;
        int target = analysisWidth(width, gap);
        return target == width ? candidate : candidate.adjustedPaper(target, ratio, 0);
    }

    // Only reduce an oversized staff. Keep dense music and smaller caller widths intact.
    private static int analysisWidth(int width, int gap) {
        if (gap * width < 28 * 1024) return width;
        return Math.min(width, Math.max(1024, 64 * Math.round(18 * 16f / gap)));
    }

    private static int alignedGap(byte[] samples, int rows, double slope) {
        int[] intensity = new int[rows];
        for (int inset : new int[]{0, 36}) {
            if (slope == 0 && inset == 0) continue;
            java.util.Arrays.fill(intensity, 0);
            for (int x = inset; x < 128 - inset; x++) {
                int offset = (int) Math.round(slope * (8 * x - 508));
                for (int y = 0; y < rows; y++) {
                    int sy = y + offset;
                    intensity[y] += sy < 0 || sy >= rows ? 255 : samples[sy * 128 + x] & 255;
                }
            }
            int gap = staffGap(intensity, 128 - 2 * inset);
            if (gap > 0) return gap;
        }
        return 0;
    }

    // The printed staves can be rotated relative to the sheet. Vote with local
    // horizontal ridges, then require actual five-line groups at the winning slope.
    private static double residualSlope(byte[] samples, int rows) {
        int[] ridges = new int[samples.length / 4];
        int n = 0;
        for (int y = 5; y < rows - 5; y++) {
            for (int x = 5; x < 123; x++) {
                int i = y * 128 + x;
                int tone = samples[i] & 255;
                if (tone + 20 > Math.min(samples[i - 384] & 255, samples[i + 384] & 255)) continue;
                if (n == ridges.length) return 0;
                ridges[n++] = i;
            }
        }
        if (n < 500) return 0;
        int[] counts = new int[rows + 64], shifts = new int[128];
        long best = 0, level = 0;
        int rise = 0;
        for (int pass = 0; pass < 2; pass++) {
            int center = rise, limit = pass == 0 ? 48 : 2;
            for (int delta = -limit; delta <= limit; delta += pass == 0 ? 4 : 1) {
                int trial = center + delta;
                for (int x = 0; x < shifts.length; x++)
                    shifts[x] = 32 - Math.round(trial * (x - 63.5f) / 128);
                java.util.Arrays.fill(counts, 0);
                long score = 0;
                for (int i = 0; i < n; i++) {
                    int at = ridges[i];
                    score += counts[(at >> 7) + shifts[at & 127]]++;
                }
                if (trial == 0) level = score;
                if (score > best || (score == best && Math.abs(trial) < Math.abs(rise))) {
                    best = score;
                    rise = trial;
                }
            }
        }
        return Math.abs(rise) >= 4 && best > level * 1.35 ? rise / 1024.0 : 0;
    }

    private static int staffGap(int[] intensity, int columns) {
        int rows = intensity.length;
        int[] strength = new int[rows];
        for (int y = 4; y < rows - 4; y++) {
            int paper = Math.min(Math.max(intensity[y - 3], intensity[y - 4]),
                    Math.max(intensity[y + 3], intensity[y + 4]));
            strength[y] = Math.max(0, (paper - intensity[y]) / columns);
        }
        int first = -1, firstGap = 0;
        for (var staff : RawStaffLineDetector.detectFromStrength(strength, 16, rows)) {
            int[] lines = staff.rows();
            int gap = Math.round(staff.gap());
            int quiet = 0;
            for (int i = 1; i < 5; i++) {
                int a = lines[i - 1], b = lines[i];
                if (strength[(a + b) / 2] * 3 < Math.min(strength[a], strength[b])) quiet++;
            }
            if (quiet < 3 || continuing(strength, staff.top() - gap)
                    || continuing(strength, staff.bottom() + gap)) continue;
            if (first < 0) {
                first = staff.top();
                firstGap = gap;
            } else if (staff.top() - first >= 12 * Math.max(firstGap, gap)
                    && Math.max(firstGap, gap) <= 1.5 * Math.min(firstGap, gap)) return Math.min(firstGap, gap);
        }
        return 0;
    }

    private static boolean continuing(int[] strength, int y) {
        return y > 0 && y < strength.length - 1
                && Math.max(strength[y], Math.max(strength[y - 1], strength[y + 1])) >= 16;
    }
}
