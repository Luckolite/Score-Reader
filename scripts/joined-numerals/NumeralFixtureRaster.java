// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
import java.awt.Color;
import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Base64;
import java.util.BitSet;
import java.util.zip.GZIPOutputStream;

/** Raster generation shared by repository numeral fixtures and embedded glyph masks. */
final class NumeralFixtureRaster {
    private static final int[] STYLES = {Font.PLAIN, Font.BOLD, Font.ITALIC, Font.BOLD | Font.ITALIC};

    private NumeralFixtureRaster() {}

    private static BufferedImage render(Font font, String text, int size, int x, int y) {
        var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, size, size);
        graphics.setColor(Color.BLACK);
        graphics.setFont(font);
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.drawString(text, x, y);
        graphics.dispose();
        return image;
    }

    static void appendDigits(StringBuilder out, Font font, int firstCodePoint) {
        for (int digit = 0; digit < 10; digit++) {
            String text = Character.toString(firstCodePoint + digit);
            appendMask(out, font, text, digit);
        }
    }

    private static void appendMask(StringBuilder out, Font font, String text, int digit) {
        var image = render(font, text, 100, 20, 60);
        int l = 100, t = 100, r = -1, b = -1;
        for (int y = 0; y < 100; y++)
            for (int x = 0; x < 100; x++)
                if ((image.getRGB(x, y) & 255) <= 175) {
                    l = Math.min(l, x);
                    r = Math.max(r, x);
                    t = Math.min(t, y);
                    b = Math.max(b, y);
                }
        int w = r - l + 1, h = b - t + 1;
        byte[] bits = new byte[48];
        for (int y = 0; y < 24; y++)
            for (int x = 0; x < 16; x++)
                if ((image.getRGB(
                                        l + Math.min(w - 1, x * w / 16),
                                        t + Math.min(h - 1, y * h / 24))
                                & 255)
                        <= 175) {
                    int k = y * 16 + x;
                    bits[k / 8] |= 1 << (k % 8);
                }
        out.append("        new Numeral(")
                .append(digit)
                .append(", ")
                .append(w / (float) h)
                .append("f, \"")
                .append(Base64.getEncoder().encodeToString(bits))
                .append("\"),\n");
    }

    static void writeCrossings(Font font, Path path, int[] sizes, int[] lifts, int... thicknesses)
            throws IOException {
        try (var out = new DataOutputStream(new GZIPOutputStream(
                Files.newOutputStream(path, StandardOpenOption.CREATE_NEW)))) {
            out.writeInt(0x4a444e31);
            out.writeInt(STYLES.length * sizes.length * 10 * lifts.length * 3 * thicknesses.length);
            for (int style : STYLES)
                for (int size : sizes)
                    for (int digit = 0; digit < 10; digit++)
                        for (int lift : lifts)
                            for (int shape = 0; shape < 3; shape++)
                                for (int thickness : thicknesses)
                                    writeCrossing(out, font, style, size, digit, lift, shape, thickness);
        }
    }

    private static void writeCrossing(
            DataOutputStream out, Font font, int style, int size, int digit, int lift, int shape,
            int thickness) throws IOException {
        var image = render(font.deriveFont(style, (float) size), Integer.toString(digit), 128, 48, 80);
        byte[] raw = new byte[16384];
        int l = 128, t = 128, r = -1, b = -1;
        for (int y = 0; y < 128; y++)
            for (int x = 0; x < 128; x++) {
                int value = image.getRGB(x, y) & 255;
                raw[y * 128 + x] = (byte) value;
                if (value <= 165) {
                    l = Math.min(l, x);
                    r = Math.max(r, x);
                    t = Math.min(t, y);
                    b = Math.max(b, y);
                }
            }
        byte[] original = raw.clone();
        BitSet curve = new BitSet();
        int contact = b - lift;
        float mid = (l + r) * .5f;
        for (int x = l - 20; x <= r + 20; x++) {
            float dx = x - mid;
            int y =
                    contact
                            + Math.round(
                                    shape == 0
                                            ? dx * .15f
                                            : shape == 1
                                                    ? -dx * .15f
                                                    : dx * dx / 180f);
            for (int dy = 0; dy < thickness; dy++) {
                raw[(y + dy) * 128 + x] = 0;
                curve.set((y + dy) * 128 + x);
            }
        }
        int rl = 128, rt = 128, rr = -1, rb = -1;
        for (int y = t; y <= b; y++)
            for (int x = l; x <= r; x++)
                if ((original[y * 128 + x] & 255) <= 165
                        && !curve.get(y * 128 + x)) {
                    rl = Math.min(rl, x);
                    rr = Math.max(rr, x);
                    rt = Math.min(rt, y);
                    rb = Math.max(rb, y);
                }
        for (int value :
                new int[] {
                    style, size, digit, lift, shape, l, t, r, b, rl, rt,
                    rr, rb
                }) out.writeInt(value);
        out.write(raw);
        byte[] mask = curve.toByteArray();
        out.writeInt(mask.length);
        out.write(mask);
    }
}
