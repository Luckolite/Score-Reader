// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** Finds paper against clutter or recovers in-plane rotation from cropped staves. */
final class CameraStaffRoll {
    private CameraStaffRoll() {}

    static CameraPerspective detect(byte[] labels, byte[] gray, int width, int height) {
        if (labels == null || gray == null || width < 128 || height < 128
                || (long) width * height != labels.length || gray.length != labels.length) return null;
        var paperFrame = CameraPaperBoundary.clutteredFrame(labels, gray, width, height);
        if (paperFrame != null) return paperFrame;
        float slope = StaffLabelProjection.estimateCameraRoll(labels, width, height);
        if (width > height * 4L && Math.abs(slope) > .001f && Math.abs(slope) < .03f) {
            var strip = narrowPair(labels, gray, width, height, slope);
            if (strip != null) return strip;
        }
        boolean shear = false;
        if (Math.abs(slope) < .155f) {
            if (Math.abs(slope) < .012f || Math.abs(slope) * width < 8) return null;
            int minimumStrength = Math.max(32, width / 3);
            var staves = printedStaves(gray, width, height, slope, minimumStrength);
            if (staves.isEmpty() || !printedStaves(gray, width, height, 0, minimumStrength).isEmpty()) return null;
            shear = hasUprightRulings(gray, width, height, slope, staves);
        }

        double cosine = shear ? 1 : 1 / Math.sqrt(1 + slope * slope);
        double sine = slope * cosine;
        double centerX = width * .5, centerY = height * .5;
        double left = width, right = -width, top = height, bottom = -height;
        int leftStaff = 0, rightStaff = 0, leftPrinted = 0, rightPrinted = 0;
        for (int y = 0; y < height; y++) {
            double dy = y + .5 - centerY;
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                byte label = labels[i];
                if (label == 0) continue;
                double dx = x + .5 - centerX;
                double u = cosine * dx + (shear ? 0 : sine * dy), v = cosine * dy - sine * dx;
                left = Math.min(left, u);
                right = Math.max(right, u);
                top = Math.min(top, v);
                bottom = Math.max(bottom, v);
                if (label == OmrMeasurePostProcessor.STAFF) {
                    boolean printed = (gray[i] & 255) <= 185;
                    if (u < 0) {
                        leftStaff++;
                        if (printed) leftPrinted++;
                    } else {
                        rightStaff++;
                        if (printed) rightPrinted++;
                    }
                }
            }
        }
        // A steep label alias cannot authorize a source transform without real ink on both sides.
        if (leftStaff == 0 || rightStaff == 0 || leftPrinted < leftStaff * .45
                || rightPrinted < rightStaff * .45 || right - left < width * .55
                || bottom - top < Math.min(width, height) * .12) return null;

        double pad = Math.max(4, Math.min(width, height) * .015);
        for (double margin : new double[] {pad, 1}) {
            double l = left - margin, r = right + margin, t = top - margin, b = bottom + margin;
            var tl = source(l, t, cosine, sine, centerX, centerY, shear);
            var tr = source(r, t, cosine, sine, centerX, centerY, shear);
            var br = source(r, b, cosine, sine, centerX, centerY, shear);
            var bl = source(l, b, cosine, sine, centerX, centerY, shear);
            var frame = shear
                    ? CameraPerspective.fromRollCorners(tl, tr, br, bl,
                            (int) Math.round(r - l), (int) Math.round(b - t))
                    : CameraPerspective.fromRollCorners(tl, tr, br, bl,
                            (int) Math.round(width * (b - t) / (r - l)));
            if (frame != null) return frame;
        }
        return null;
    }

    // Only a bordered, complete printed pair can authorize this narrow source crop.
    private static CameraPerspective narrowPair(byte[] labels, byte[] gray,
            int width, int height, float slope) {
        int left = width, right = -1, top = height, bottom = -1;
        for (int y = 0, i = 0; y < height; y++) {
            for (int x = 0; x < width; x++, i++) {
                if (labels[i] == 0 && (gray[i] & 255) > 244) continue;
                left = Math.min(left, x);
                right = Math.max(right, x);
                if (right - left >= width / 3) return null;
                top = Math.min(top, y);
                bottom = Math.max(bottom, y);
            }
        }
        if (right - left < 160 || bottom - top < 64 || Math.abs(slope) * (right - left) < 1) return null;
        int pad = Math.max(8, (bottom - top) / 12);
        if (left < pad || width - 1 - right < pad) return null;
        // A blank band across the middle cannot contain a spanning printed rule.
        int center = (top + bottom) / 2;
        int start = (center - 1) * width + left;
        int end = (center + 1) * width + right;
        while (start <= end && (gray[start] & 255) > OmrMeasurePostProcessor.RAW_BARLINE_DARK) start++;
        if (start > end) return null;
        // Leave paper on both sides so the selected pair can also support pitch estimation.
        int span = 2 * (right - left);
        int x0 = Math.max(0, Math.min(width - span, (left + right - span) / 2));
        int x1 = x0 + span, y0 = top - pad, y1 = bottom + pad + 1;
        double rise = slope * (x1 - x0) * .5;
        if (y0 < Math.abs(rise) || y1 + Math.abs(rise) > height
                || Math.abs(rise) > pad * .8) return null;
        var frame = CameraPerspective.fromRollCorners(
                new CameraPerspective.Point((double) x0 / width, (y0 - rise) / height),
                new CameraPerspective.Point((double) x1 / width, (y0 + rise) / height),
                new CameraPerspective.Point((double) x1 / width, (y1 + rise) / height),
                new CameraPerspective.Point((double) x0 / width, (y1 - rise) / height),
                x1 - x0, y1 - y0);
        if (frame == null) return null;
        var p = frame.rectify(labels, gray, gray, width, height);
        if (p == null) return null;
        var rows = OmrMeasurePostProcessor.detectSystems(p.labels(), p.gray(), p.width(), p.height(), null);
        return rows.joinedCrop(p.labels(), width) ? frame.withPrintedPair(labels, gray, width) : null;
    }

    private static List<RawStaffLineDetector.StaffLines> printedStaves(
            byte[] gray, int width, int height, float slope, int minimumStrength) {
        int[] rows = StaffLabelProjection.projectPrintedRows(gray, width, height, slope);
        StaffLabelProjection.filterBrokenRows(gray, width, height, slope, rows);
        return RawStaffLineDetector.detectFromStrength(rows, minimumStrength, height);
    }

    // A shifted scanner carriage can slant staves while the barlines remain upright.
    private static boolean hasUprightRulings(byte[] gray, int width, int height, float slope,
            List<RawStaffLineDetector.StaffLines> staves) {
        int upright = 0, tilted = 0;
        for (var staff : staves) {
            int half = Math.round(staff.gap() * 1.8f);
            if (Math.abs(slope) * half < .5f) continue;
            for (int x = 2; x < width - 2; x++) {
                int y = Math.round(staff.center() + slope * (x - width * .5f));
                if (y - half < 0 || y + half >= height || (gray[y * width + x] & 255) > 185) continue;
                if (spansStaff(gray, width, x, y, half, 0)) upright++;
                if (spansStaff(gray, width, x, y, half, -slope)) tilted++;
            }
        }
        return upright >= 8 && upright > tilted * 1.2f;
    }

    private static boolean spansStaff(byte[] gray, int width, int x, int y, int half, float lean) {
        int ink = 0;
        for (int dy = -half; dy <= half; dy++) {
            int column = x + Math.round(lean * dy);
            if (column < 0 || column >= width) return false;
            if ((gray[(y + dy) * width + column] & 255) <= 185) ink++;
        }
        return ink >= (2 * half + 1) * .87f;
    }

    private static CameraPerspective.Point source(
            double u, double v, double cosine, double sine, double centerX, double centerY, boolean shear) {
        return new CameraPerspective.Point(
                (cosine * u - (shear ? 0 : sine * v) + centerX) / (2 * centerX),
                (sine * u + cosine * v + centerY) / (2 * centerY));
    }
}
