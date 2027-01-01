// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Objects;

/** Rectifies a proved strongly foreshortened portrait sheet and tracks its source frame. */
final class CameraPerspective {
    private static final double PORTRAIT_HEIGHT = 11.0 / 8.5;
    private static final long MAX_PIXELS = 20_000_000;
    private final double a, b, c, d, e, f, g, h;
    private final int rollHeight;
    final boolean distant;
    private final int cropWidth;
    private final double paperSlope;
    private final PrintedPair printedPair;

    private record PrintedPair(byte[] labels, byte[] gray, int width) {}

    private CameraPerspective(CameraPerspective frame, PrintedPair pair) {
        a = frame.a;
        b = frame.b;
        c = frame.c;
        d = frame.d;
        e = frame.e;
        f = frame.f;
        g = frame.g;
        h = frame.h;
        rollHeight = frame.rollHeight;
        distant = frame.distant;
        cropWidth = frame.cropWidth;
        paperSlope = frame.paperSlope;
        printedPair = pair;
    }

    CameraPerspective withPrintedPair(byte[] labels, byte[] gray, int width) {
        return new CameraPerspective(this, new PrintedPair(labels, gray, width));
    }

    record Point(double x, double y) {}

    record Rasters(byte[] labels, byte[] gray, byte[] corrected, int width, int height) {}

    private record Box(float left, float top, float right, float bottom) {}

    private CameraPerspective(Point tl, Point tr, Point br, Point bl, int rollHeight, boolean distant) {
        this(tl, tr, br, bl, rollHeight, distant, 0, 0);
    }

    private CameraPerspective(Point tl, Point tr, Point br, Point bl, int rollHeight,
            boolean distant, int cropWidth, double paperSlope) {
        this.printedPair = null;
        this.cropWidth = cropWidth;
        this.paperSlope = paperSlope;
        this.distant = distant;
        this.rollHeight = rollHeight;
        double dx1 = tr.x - br.x, dx2 = bl.x - br.x, dx3 = tl.x - tr.x + br.x - bl.x;
        double dy1 = tr.y - br.y, dy2 = bl.y - br.y, dy3 = tl.y - tr.y + br.y - bl.y;
        double divisor = dx1 * dy2 - dx2 * dy1;
        g = (dx3 * dy2 - dx2 * dy3) / divisor;
        h = (dx1 * dy3 - dx3 * dy1) / divisor;
        a = tr.x - tl.x + g * tr.x;
        b = bl.x - tl.x + h * bl.x;
        c = tl.x;
        d = tr.y - tl.y + g * tr.y;
        e = bl.y - tl.y + h * bl.y;
        f = tl.y;
    }

    static CameraPerspective layoutTransform(Point tl, Point tr, Point br, Point bl) {
        return new CameraPerspective(tl, tr, br, bl, 0, false);
    }

    static CameraPerspective fromCorners(Point tl, Point tr, Point br, Point bl, boolean sideTilt) {
        double top = tr.x - tl.x, bottom = br.x - bl.x;
        double left = bl.y - tl.y, right = br.y - tr.y;
        if (Math.min(top, bottom) < .40 || Math.min(left, right) < .48) return null;
        double near = sideTilt ? Math.max(left, right) : Math.max(top, bottom);
        double far = sideTilt ? Math.min(left, right) : Math.min(top, bottom);
        double longOther = sideTilt ? Math.max(top, bottom) : Math.max(left, right);
        double shortOther = sideTilt ? Math.min(top, bottom) : Math.min(left, right);
        if (far > .82 * near || longOther > 1.45 * shortOther) return null;
        return checkedCorners(tl, tr, br, bl);
    }

    static CameraPerspective fromObliqueCorners(Point tl, Point tr, Point br, Point bl,
            double frameAspect) {
        return fromObliqueCorners(tl, tr, br, bl, frameAspect, .48);
    }

    static CameraPerspective fromObliqueCorners(Point tl, Point tr, Point br, Point bl,
            double frameAspect, double minimumVisibleHeight) {
        return fromObliqueCorners(tl, tr, br, bl, frameAspect, minimumVisibleHeight, false);
    }

    static CameraPerspective fromObliqueCorners(Point tl, Point tr, Point br, Point bl,
            double frameAspect, double minimumVisibleHeight, boolean transposedEdge) {
        return fromObliqueCorners(tl, tr, br, bl, frameAspect, .40, minimumVisibleHeight, transposedEdge);
    }

    static CameraPerspective fromObliqueCorners(Point tl, Point tr, Point br, Point bl,
            double frameAspect, double minimumVisibleWidth, double minimumVisibleHeight, boolean transposedEdge) {
        double top = tr.x - tl.x, bottom = br.x - bl.x;
        double left = bl.y - tl.y, right = br.y - tr.y;
        if (!(Math.min(top, bottom) > 0 && Math.min(left, right) > 0)) return null;
        // An oblique edge can have a small projection even when its visible span
        // is long. Convert the perpendicular components to the same pixel units.
        double topLength = Math.hypot(top, (tr.y - tl.y) * frameAspect);
        double bottomLength = Math.hypot(bottom, (br.y - bl.y) * frameAspect);
        double leftLength = Math.hypot(left, (bl.x - tl.x) / frameAspect);
        double rightLength = Math.hypot(right, (br.x - tr.x) / frameAspect);
        if (Math.min(topLength, bottomLength) < minimumVisibleWidth
                || Math.min(leftLength, rightLength) < minimumVisibleHeight) return null;
        double widthRatio = Math.min(top, bottom) / Math.max(top, bottom);
        double heightRatio = Math.min(left, right) / Math.max(left, right);
        if (widthRatio < (transposedEdge ? .53 : .62) || heightRatio < .62) return null;
        // Camera roll can hide a real near/far length difference in the axis projections.
        double horizontalLengthRatio = Math.min(topLength, bottomLength) / Math.max(topLength, bottomLength);
        // Only a separately witnessed, near-equal physical edge can offset its foreshortened projection.
        if (transposedEdge && horizontalLengthRatio < .83) return null;
        double verticalLengthRatio = Math.min(leftLength, rightLength) / Math.max(leftLength, rightLength);
        if (Math.min(widthRatio, heightRatio) > .87
                && Math.min(horizontalLengthRatio, verticalLengthRatio) > .87) return null;
        return checkedCorners(tl, tr, br, bl);
    }

    static CameraPerspective fromRollCorners(Point tl, Point tr, Point br, Point bl, int outputHeight) {
        if (outputHeight < 1) return null;
        return checkedCorners(tl, tr, br, bl, outputHeight, false);
    }

    static CameraPerspective fromRollCorners(Point tl, Point tr, Point br, Point bl,
            int outputWidth, int outputHeight) {
        if (outputWidth < 1 || outputHeight < 1) return null;
        return checkedCorners(tl, tr, br, bl, outputHeight, false, outputWidth);
    }

    static CameraPerspective distantSheet(Point tl, Point tr, Point br, Point bl, int outputHeight) {
        return checkedCorners(tl, tr, br, bl, outputHeight, true);
    }

    static CameraPerspective checkedCorners(Point tl, Point tr, Point br, Point bl) {
        return checkedCorners(tl, tr, br, bl, 0, false);
    }

    private static CameraPerspective checkedCorners(Point tl, Point tr, Point br, Point bl, int rollHeight, boolean distant) {
        return checkedCorners(tl, tr, br, bl, rollHeight, distant, 0);
    }

    private static CameraPerspective checkedCorners(Point tl, Point tr, Point br, Point bl,
            int rollHeight, boolean distant, int cropWidth) {
        Point[] corners = {tl, tr, br, bl};
        for (int i = 0; i < corners.length; i++) {
            Point a = corners[i], b = corners[(i + 1) % 4], c = corners[(i + 2) % 4];
            if (!(a.x >= -.02 && a.x <= 1.02 && a.y >= 0 && a.y <= 1)
                    || !((b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x) > 0)) return null;
        }
        return new CameraPerspective(tl, tr, br, bl, rollHeight, distant, cropWidth, 0);
    }

    // Compose residual staff shear with the paper homography. Extra rows retain
    // both ends of the original page. Only the resulting white wedges are masked.
    CameraPerspective adjustedPaper(int width, double aspect, double slope) {
        double rise = slope / aspect;
        double low = Math.min(0, rise), high = Math.max(0, rise);
        Point tl = source(0, -high), tr = source(1, low);
        Point br = source(1, 1 + high), bl = source(0, 1 - low);
        int height = (int) Math.round(width * (aspect + Math.abs(slope)));
        if (checkedCorners(tl, tr, br, bl, height, true) == null) return null;
        return new CameraPerspective(tl, tr, br, bl, height, true, width, rise);
    }

    /** Sample the proposed page without allocating a transformed image or per-pixel points. */
    boolean samplePaperRows(byte[] gray, int width, int height, int[] intensity, int inset) {
        return samplePaper(gray, width, height, intensity, inset, null);
    }

    boolean samplePaper(byte[] gray, int width, int height, int[] intensity, int inset, byte[] samples) {
        for (int y = 0; y < intensity.length; y++) {
            double v = (y + .5) / intensity.length;
            int total = 0;
            for (int x = inset; x < 128 - inset; x++) {
                double u = (x + .5) / 128;
                double w = g * u + h * v + 1;
                int sx = (int) ((a * u + b * v + c) / w * width);
                int sy = (int) ((d * u + e * v + f) / w * height);
                if (sx < 0 || sx >= width || sy < 0 || sy >= height) return false;
                byte tone = gray[sy * width + sx];
                if (samples != null) samples[y * 128 + x] = tone;
                total += tone & 255;
            }
            intensity[y] = total;
        }
        return true;
    }

    Point source(double x, double y) {
        double w = g * x + h * y + 1;
        return new Point((a * x + b * y + c) / w, (d * x + e * y + f) / w);
    }

    Point analysis(double x, double y) {
        double ax = a - x * g, bx = b - x * h, ay = d - y * g, by = e - y * h;
        double dx = x - c, dy = y - f, divisor = ax * by - bx * ay;
        return new Point((dx * by - bx * dy) / divisor, (ax * dy - dx * ay) / divisor);
    }

    SheetInterpreter.Annotations rectify(SheetInterpreter.Annotations annotations) {
        if (annotations == SheetInterpreter.Annotations.EMPTY) return annotations;
        return new SheetInterpreter.Annotations(
                annotations.measureNumbers().stream().map(this::number).filter(Objects::nonNull).toList(),
                annotations.tempoNumbers().stream().map(this::number).filter(Objects::nonNull).toList(),
                annotations.restCounts().stream().map(this::number).filter(Objects::nonNull).toList(),
                annotations.words().stream().map(this::word).filter(Objects::nonNull).toList(),
                annotations.meters(),
                annotations.tabWords().stream().map(this::word).filter(Objects::nonNull).toList());
    }

    private SheetInterpreter.NumberToken number(SheetInterpreter.NumberToken token) {
        Box box = analysisBox(token.left(), token.top(), token.right(), token.bottom());
        if (box == null) return null;
        float glyphLeft = unit(analysis(token.annotationLeft(), (token.top() + token.bottom()) / 2).x);
        return new SheetInterpreter.NumberToken(token.value(), box.left, box.top, box.right, box.bottom, glyphLeft);
    }

    private SheetInterpreter.Word word(SheetInterpreter.Word token) {
        Box box = analysisBox(token.left(), token.top(), token.right(), token.bottom());
        return box == null ? null : new SheetInterpreter.Word(token.text(), box.left, box.top, box.right,
                box.bottom, token.admission());
    }

    private Box analysisBox(double left, double top, double right, double bottom) {
        Point center = analysis((left + right) / 2, (top + bottom) / 2);
        if (!(center.x >= 0 && center.x <= 1 && center.y >= 0 && center.y <= 1)) return null;
        Point tl = analysis(left, top), tr = analysis(right, top);
        Point bl = analysis(left, bottom), br = analysis(right, bottom);
        float mappedLeft = unit(Math.min(Math.min(tl.x, tr.x), Math.min(bl.x, br.x)));
        float mappedRight = unit(Math.max(Math.max(tl.x, tr.x), Math.max(bl.x, br.x)));
        float mappedTop = unit(Math.min(Math.min(tl.y, tr.y), Math.min(bl.y, br.y)));
        float mappedBottom = unit(Math.max(Math.max(tl.y, tr.y), Math.max(bl.y, br.y)));
        if (!(mappedLeft < mappedRight && mappedTop < mappedBottom)) return null;
        return new Box(mappedLeft, mappedTop, mappedRight, mappedBottom);
    }

    private static float unit(double value) {
        return (float) Math.min(1, Math.max(0, value));
    }

    Rasters rectify(byte[] labels, byte[] gray, byte[] corrected, int width, int height) {
        return resample(labels, gray, corrected, width, height, cropWidth > 0 ? cropWidth : width);
    }

    Rasters crop(byte[] gray, int width, int height, int analysisWidth) {
        return resample(null, gray, gray, width, height, cropWidth > 0 ? cropWidth : analysisWidth);
    }

    private Rasters resample(byte[] labels, byte[] gray, byte[] corrected, int width, int height, int outputWidth) {
        int outputHeight = rollHeight > 0 ? rollHeight : (int) Math.round(width * PORTRAIT_HEIGHT);
        if (width <= 0 || height <= 0 || (long) outputWidth * outputHeight > MAX_PIXELS
                || gray.length != (long) width * height || (labels != null && labels.length != gray.length)
                || corrected.length != gray.length) return null;
        // A narrow frame is valid only on the plane that proved its printed dividers.
        // Whitening can move a rail endpoint past the first chord and create an extra bar.
        if (printedPair != null && printedPair.labels == labels && printedPair.gray == gray
                && printedPair.width == width) corrected = gray;
        int length = outputWidth * outputHeight;
        byte[] rectLabels = labels == null ? null : new byte[length], rectGray = new byte[length];
        byte[] rectCorrected = corrected == gray ? rectGray : new byte[length];
        // A unit-scale shear can put a whole row or column exactly between pixels.
        // Homography roundoff must not alternate the nearest-label tie break and
        // skip a one-pixel rule. Keep interpolated ink and scaled frames unchanged.
        double labelX = labelOffset(a, b, width, outputWidth);
        double labelY = labelOffset(e, d, height, outputHeight);
        for (int y = 0; y < outputHeight; y++) {
            double v = (y + .5) / outputHeight;
            for (int x = 0, i = y * outputWidth; x < outputWidth; x++, i++) {
                double u = (x + .5) / outputWidth;
                if (paperSlope != 0) {
                    double paperY = v * (1 + Math.abs(paperSlope)) + paperSlope * u - Math.max(0, paperSlope);
                    if (paperY < 0 || paperY > 1) {
                        rectGray[i] = rectCorrected[i] = (byte) 255;
                        continue;
                    }
                }
                double w = g * u + h * v + 1;
                double px = (a * u + b * v + c) / w * width - .5;
                double py = (d * u + e * v + f) / w * height - .5;
                // On the interior both planes have exactly the same four neighbours.
                // Keep the half-pixel fringe and out-of-bounds rules on the scalar path.
                if (px >= 0 && px < width - 1 && py >= 0 && py < height - 1) {
                    if (labels != null) rectLabels[i] = labels[(int) (py + labelY) * width + (int) (px + labelX)];
                    int left = (int) px, top = (int) py, index = top * width + left;
                    double fx = px - left, fy = py - top;
                    rectGray[i] = interior(gray, index, width, fx, fy);
                    if (rectCorrected != rectGray) rectCorrected[i] = interior(corrected, index, width, fx, fy);
                    continue;
                }
                if (labels != null) {
                    int nx = (int) Math.floor(px + labelX), ny = (int) Math.floor(py + labelY);
                    rectLabels[i] = nx < 0 || nx >= width || ny < 0 || ny >= height ? 0 : labels[ny * width + nx];
                }
                rectGray[i] = interpolate(gray, width, height, px, py);
                if (rectCorrected != rectGray) rectCorrected[i] = interpolate(corrected, width, height, px, py);
            }
        }
        return new Rasters(rectLabels, rectGray, rectCorrected, outputWidth, outputHeight);
    }

    private double labelOffset(double scale, double cross, int source, int target) {
        double tolerance = 8 * Math.ulp(1.0);
        return Math.abs(g) + Math.abs(h) + Math.abs(cross) <= tolerance
                && Math.abs(Math.abs(scale) * source - target) <= tolerance * source
                ? .5 + tolerance * source : .5;
    }

    private static byte interior(byte[] raster, int i, int width, double fx, double fy) {
        double a = (raster[i] & 255) * (1 - fx) + (raster[i + 1] & 255) * fx;
        double b = (raster[i + width] & 255) * (1 - fx) + (raster[i + width + 1] & 255) * fx;
        return (byte) Math.round(a + (b - a) * fy);
    }

    static byte interpolate(byte[] raster, int width, int height, double x, double y) {
        if (x < 0 || x > width - 1 || y < 0 || y > height - 1) {
            // Source pixels cover half a pixel beyond their centers. Agree with nearest-label
            // sampling at the crop instead of erasing ink within the physical source bounds.
            if (x < -.5 || x >= width - .5 || y < -.5 || y >= height - .5) return (byte) 255;
            x = Math.max(0, Math.min(width - 1, x));
            y = Math.max(0, Math.min(height - 1, y));
        }
        int left = (int) x, top = (int) y;
        int right = Math.min(width - 1, left + 1), bottom = Math.min(height - 1, top + 1);
        double fraction = x - left;
        double a = (raster[top * width + left] & 255) * (1 - fraction) + (raster[top * width + right] & 255) * fraction;
        double b = (raster[bottom * width + left] & 255) * (1 - fraction) + (raster[bottom * width + right] & 255) * fraction;
        return (byte) Math.round(a + (b - a) * (y - top));
    }
}
