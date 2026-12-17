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
        if (!TablatureDecoder.detect(gray, width, height).isEmpty()) return null;
        try {
            var page = camera.rectify(null, gray, gray, width, height);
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

    static CameraPerspective detect(byte[] gray, int width, int height) {
        return DistantPaperOutline.detect(gray, width, height);
    }

    static CameraPerspective checked(CameraPerspective.Point tl, CameraPerspective.Point tr,
            CameraPerspective.Point br, CameraPerspective.Point bl, byte[] gray, int width, int height) {
        double span = (tr.x() - tl.x() + br.x() - bl.x()) * .5;
        double ratio = (bl.y() - tl.y() + br.y() - tr.y()) * .5 * height / (span * width);
        // Beyond 4x magnification require enough source pixels to resolve the rules.
        if (span < .25 && span * width < 270) return null;
        if (!(span >= .14 && span <= .79 && ratio >= .68 && ratio <= 1.72)) return null;
        var candidate = CameraPerspective.distantSheet(tl, tr, br, bl, (int) Math.round(width * ratio));
        if (candidate == null) return null;
        return printedStaffs(candidate, gray, width, height, ratio, 0)
                || printedStaffs(candidate, gray, width, height, ratio, 36) ? candidate : null;
    }

    private static boolean printedStaffs(CameraPerspective camera, byte[] gray,
            int width, int height, double ratio, int inset) {
        // Count visible horizontal ridges relative to their local paper. A fixed dark
        // threshold loses thin lines in reduced images and floods the shadowed side.
        int rows = (int) Math.round(1024 * ratio);
        int[] intensity = new int[rows];
        int[] strength = new int[rows];
        if (!camera.samplePaperRows(gray, width, height, intensity, inset)) return false;
        for (int y = 4; y < rows - 4; y++) {
            int paper = Math.min(Math.max(intensity[y - 3], intensity[y - 4]),
                    Math.max(intensity[y + 3], intensity[y + 4]));
            strength[y] = Math.max(0, (paper - intensity[y]) / (128 - 2 * inset));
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
                    && Math.max(firstGap, gap) <= 1.5 * Math.min(firstGap, gap)) return true;
        }
        return false;
    }

    private static boolean continuing(int[] strength, int y) {
        return y > 0 && y < strength.length - 1
                && Math.max(strength[y], Math.max(strength[y - 1], strength[y + 1])) >= 16;
    }
}
