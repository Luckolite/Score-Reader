// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.awt.image.BufferedImage;

/** Read the same 8-bit ink levels as Android's unscaled template bitmaps. */
final class NativeTemplateSamples {
    private NativeTemplateSamples() {}

    static byte[] gray(BufferedImage image) {
        int w = image.getWidth(), h = image.getHeight();
        // getRGB converts TYPE_BYTE_GRAY from linear gray to sRGB, brightening
        // antialiased strokes. Read the PNG samples, including on strided crops.
        if (image.getType() == BufferedImage.TYPE_BYTE_GRAY)
            return (byte[]) image.getRaster().getDataElements(0, 0, w, h, null);

        // Preserve the red-channel contract for caller-provided color images.
        byte[] result = new byte[w * h];
        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            image.getRGB(0, y, w, 1, row, 0, w);
            for (int x = 0; x < w; x++) result[y * w + x] = (byte) (row[x] >>> 16);
        }
        return result;
    }
}
