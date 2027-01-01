// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.awt.image.BufferedImage;

/** Desktop asset adapter; scoring and ownership are shared with Android. */
final class NativeOrnamentGlyphs {
    private final PortableOrnamentGlyphs core = new PortableOrnamentGlyphs();

    NativeOrnamentGlyphs() throws java.io.IOException {
        for (var asset : PortableOrnamentGlyphs.Asset.ORDER)
            for (var suffix : PortableOrnamentGlyphs.Asset.SUFFIXES)
                load(asset.name() + suffix, asset.kind(), asset.accidental());
        core.addTrillLetters();
    }

    PortableOrnamentGlyphs portable() {
        return core;
    }

    private void load(String name, int kind, boolean accidental) throws java.io.IOException {
        BufferedImage image = GlyphResources.image("ornament_templates/" + name + ".png");
        add(image, kind, accidental);
    }

    private void add(BufferedImage image, int kind, boolean accidental) {
        int width = image.getWidth(), height = image.getHeight();
        byte[] gray = new byte[width * height];
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++)
                gray[y * width + x] = (byte) ((image.getRGB(x, y) >>> 16) & 255);
        core.add(gray, width, height, kind, accidental);
    }
}
