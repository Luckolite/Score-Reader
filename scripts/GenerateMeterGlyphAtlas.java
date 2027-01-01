// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.awt.*;
import java.awt.font.FontRenderContext;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

/** Generate Bravura meter masks with the reviewed reference rasterizer on a qualified JDK. */
public final class GenerateMeterGlyphAtlas {
    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException("Expected the Bravura font and output paths");
        }
        if (!supportsRuntime(
                System.getProperty("os.name", ""),
                System.getProperty("os.arch", ""),
                System.getProperty("java.vendor", ""),
                System.getProperty("java.runtime.version", ""))) {
            throw new IllegalStateException("Use a JDK qualified for the Bravura meter masks");
        }
        var font = Font.createFont(Font.TRUETYPE_FONT, new File(args[0]));
        var rasterizer = fontRasterizer(font);
        try (var stream =
                new DataOutputStream(
                        new BufferedOutputStream(Files.newOutputStream(Path.of(args[1]))))) {
            for (int size = MeterGlyphAtlas.MIN_SIZE; size <= MeterGlyphAtlas.MAX_SIZE; size++) {
                for (int slot = 0; slot < MeterGlyphAtlas.VALUES_PER_SIZE; slot++) {
                    int number = slot == 16 ? 32 : slot + 1;
                    String glyphs =
                            number < 10
                                    ? Character.toString(0xe080 + number)
                                    : new String(
                                            new char[] {
                                                (char) (0xe080 + number / 10),
                                                (char) (0xe080 + number % 10)
                                            });
                    var mask = rasterizer.render(glyphs, size);
                    stream.writeShort(mask.width());
                    stream.writeShort(mask.height());
                    boolean[] ink = mask.ink();
                    for (int offset = 0; offset < ink.length; offset += Byte.SIZE) {
                        int packed = 0;
                        for (int bit = 0; bit < Byte.SIZE && offset + bit < ink.length; bit++) {
                            if (ink[offset + bit]) packed |= 1 << bit;
                        }
                        stream.writeByte(packed);
                    }
                }
            }
        }
    }

    static boolean supportsRuntime(String os, String arch, String vendor, String version) {
        if (!os.startsWith("Windows") || !"amd64".equals(arch)) return false;
        return switch (version) {
            case "17.0.20.1+1" -> "Eclipse Adoptium".equals(vendor);
            case "19.0.1+10-21" -> "Oracle Corporation".equals(vendor);
            case "21.0.10+-14961533-b1163.108" -> "JetBrains s.r.o.".equals(vendor);
            default -> false;
        };
    }

    private static final class GrayRaster {
        private static final FontRenderContext MEASURE_CONTEXT;
        private static final boolean[] INK = new boolean[256];

        static {
            var image = new BufferedImage(256, 1, BufferedImage.TYPE_BYTE_GRAY);
            var graphics = image.createGraphics();
            MEASURE_CONTEXT = graphics.getFontRenderContext();
            graphics.dispose();
            // Map every stored sample through the same RGB conversion as the drawn glyph.
            byte[] samples = ((DataBufferByte) image.getRaster().getDataBuffer()).getData();
            for (int i = 0; i < samples.length; i++) samples[i] = (byte) i;
            int[] colors = image.getRGB(0, 0, 256, 1, null, 0, 256);
            for (int i = 0; i < colors.length; i++) INK[i] = (colors[i] & 255) < 150;
        }
    }

    static MeterGlyphMatcher.Rasterizer fontRasterizer(Font font) {
        return MeterGlyphMatcher.cachedFontRasterizer((glyphs, size) -> {
            Font scaled = font.deriveFont((float) size);
            var bounds =
                    scaled.createGlyphVector(GrayRaster.MEASURE_CONTEXT, glyphs)
                            .getPixelBounds(null, 0, 0);
            int gw = bounds.width, gh = bounds.height;
            if (gw < 1 || gh < 1) return new MeterGlyphMatcher.Glyph(0, 0, new boolean[0]);
            BufferedImage glyph = new BufferedImage(gw, gh, BufferedImage.TYPE_BYTE_GRAY);
            Graphics2D graphics = glyph.createGraphics();
            graphics.setColor(java.awt.Color.WHITE);
            graphics.fillRect(0, 0, gw, gh);
            graphics.setColor(java.awt.Color.BLACK);
            graphics.setFont(scaled);
            graphics.setRenderingHint(
                    RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            graphics.drawString(glyphs, -bounds.x, -bounds.y);
            graphics.dispose();
            boolean[] shape = new boolean[gw * gh];
            var buffer = (DataBufferByte) glyph.getRaster().getDataBuffer();
            byte[] samples = buffer.getData();
            for (int i = 0; i < shape.length; i++) shape[i] = GrayRaster.INK[samples[i] & 255];

            return new MeterGlyphMatcher.Glyph(gw, gh, shape);
        });
    }
}
