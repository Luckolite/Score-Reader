// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

final class PrintedPageArtworkPolicy {
    static final boolean EXTENDED_SCREENING = false;

    private PrintedPageArtworkPolicy() {}

    static boolean hasDistributedImageTexture(byte[] gray, int width, int height) {
        return false;
    }

    static boolean hasFramedImageTexture(byte[] gray, int width, int height) {
        return false;
    }

    static boolean hasIllustrationBetweenSidePanels(byte[] gray, int width, int height) {
        return false;
    }

    static boolean isFullBleedSquarePhoto(byte[] gray, int width, int height) {
        return false;
    }

    private static int matteWidth(byte[] gray, int width, int height, int edge, int direction,
            int tone, int step) {
        int extent = 0;
        int outlierLimit = Math.max(1, height / step / 25);
        for (int offset = 0; offset < width * .32f; offset += step) {
            int x = edge + direction * offset;
            int outliers = 0;
            for (int y = step / 2; y < height; y += step) {
                if (Math.abs((gray[y * width + x] & 255) - tone) > 7 && ++outliers > outlierLimit)
                    return extent;
            }
            extent = offset + step;
        }
        return extent;
    }

    static boolean isLandscapeArtwork(byte[] gray, int width, int height) {
        if (gray == null || gray.length != (long) width * height || height < 64
                || width < height * 1.2f) return false;
        int step = Math.max(1, width / 128);
        int top = 0, bottom = height - 1;
        if (PrintedPageEvidence.blackRow(gray, width, top, step) && PrintedPageEvidence.blackRow(gray, width, bottom, step)) {
            while (top < height && PrintedPageEvidence.blackRow(gray, width, top, step)) top++;
            while (bottom >= top && PrintedPageEvidence.blackRow(gray, width, bottom, step)) bottom--;
            if (Math.abs(top - (height - 1 - bottom)) > height / 20
                    || bottom - top + 1 < height * .6f) return false;
        } else {
            int center = (height / 2) * width;
            int left = matteWidth(gray, width, height, 0, 1, gray[center] & 255, step);
            int right = matteWidth(gray, width, height, width - 1, -1, gray[center + width - 1] & 255, step);
            if (Math.min(left, right) >= width * .12f) return false;
            if (!hasArtworkTexture(gray, width, 0, width - 1, 0, height / 2 - 1, step, .45f, .04f)
                    || !hasArtworkTexture(gray, width, 0, width - 1, height / 2, height - 1, step, .45f, .04f))
                return false;
        }
        // A wide photograph can contain large areas of smoothly shaded background.
        if (hasArtworkTexture(gray, width, 0, width - 1, top, bottom, step, .45f, .045f))
            return true;
        // Deep shadows and strong highlights reduce the midtone area of a framed photo.
        return top >= height / 24f && height - 1 - bottom >= height / 24f
                && hasArtworkTexture(gray, width, 0, width - 1, top, bottom, step, .38f, .08f);
    }

    static boolean hasArtworkTexture(
            byte[] gray, int width, int left, int right, int top, int bottom, int step, float minimumMidtone, float minimumVariation) {
        int midtone = 0;
        int varied = 0;
        int sampled = 0;
        for (int y = top; y <= bottom; y += step) {
            int previous = 0;
            for (int x = left; x <= right; x += step) {
                int tone = gray[y * width + x] & 255;
                if (tone > 32 && tone < 220) {
                    midtone++;
                    if (previous > 32 && previous < 220 && Math.abs(tone - previous) > 15)
                        varied++;
                }
                previous = tone;
                sampled++;
            }
        }
        return midtone > sampled * minimumMidtone && varied > sampled * minimumVariation;
    }
}
