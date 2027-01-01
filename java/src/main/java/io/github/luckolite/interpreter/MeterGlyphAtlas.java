// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** Canonical Bravura masks. Only resource access varies between desktop and Android. */
final class MeterGlyphAtlas implements MeterGlyphMatcher.Rasterizer {
    static final int MIN_SIZE = 7;
    static final int MAX_SIZE = 192;
    static final int VALUES_PER_SIZE = 17;
    private static final int ENTRY_COUNT = (MAX_SIZE - MIN_SIZE + 1) * VALUES_PER_SIZE;
    private static final String TABLE = "glyphs/meter_templates/bravura.bin";
    private static final int TABLE_BYTES = 1409997;
    private static final String TABLE_SHA =
            "966bf88f2bc12e8fa6107627d14f34bf2a6c379814d8ace88fa9e8e207fa32d0";
    private static final int FONT_BYTES = 889228;
    private static final String FONT_SHA =
            "cdf0f893ee1fdb64b7f6713d71ee0dcfc349c0ac01429a8e451b01a9e79f5f3b";

    private final byte[] data;
    private final int[] offsets = new int[ENTRY_COUNT];
    private final AtomicReferenceArray<MeterGlyphMatcher.Glyph> decoded =
            new AtomicReferenceArray<>(ENTRY_COUNT);

    private MeterGlyphAtlas(byte[] data) {
        this.data = data;
        for (int i = 0, at = 0; i < offsets.length; i++) {
            offsets[i] = at;
            at += 4 + ((u16(at) * u16(at + 2) + 7) >>> 3);
        }
    }

    @FunctionalInterface
    interface Resources {
        InputStream open(String name) throws IOException;
    }

    private static final Resources CLASSPATH = MeterGlyphAtlas.class::getResourceAsStream;
    private static final MeterGlyphMatcher.Glyph EMPTY =
            new MeterGlyphMatcher.Glyph(0, 0, new boolean[0]);
    private static MeterGlyphAtlas instance;

    static MeterGlyphAtlas load() {
        return load(CLASSPATH);
    }

    static synchronized MeterGlyphAtlas load(Resources resources) {
        if (instance == null) {
            try {
                checked(resources.open("Bravura.otf"), FONT_BYTES, FONT_SHA);
                instance = read(resources);
            } catch (IOException e) {
                throw new IllegalStateException("Missing or invalid Bravura recognition resources", e);
            }
        }
        return instance;
    }

    /** Legacy callers supply the font as a file. Always verify the requested identity. */
    static synchronized MeterGlyphAtlas forFont(File file) throws IOException {
        checked(new FileInputStream(file), FONT_BYTES, FONT_SHA);
        if (instance == null) instance = read(CLASSPATH);
        return instance;
    }

    private static MeterGlyphAtlas read(Resources resources) throws IOException {
        return new MeterGlyphAtlas(checked(resources.open(TABLE), TABLE_BYTES, TABLE_SHA));
    }

    private static byte[] checked(InputStream input, int length, String expected) throws IOException {
        if (input == null) throw new IOException("Missing Bravura resource");
        try (var stream = new DataInputStream(input)) {
            byte[] bytes = new byte[length];
            stream.readFully(bytes);
            if (stream.read() != -1 || !expected.equals(sha256(bytes)))
                throw new IOException("Bravura font and recognition masks must match");
            return bytes;
        }
    }

    @Override
    public MeterGlyphMatcher.Glyph render(String glyphs, int size) {
        if (size < 1 || size > 1024 || glyphs.isEmpty() || glyphs.length() > 2
                || glyphs.charAt(0) == 0xe080) return EMPTY;
        int number = 0;
        for (int i = 0; i < glyphs.length(); i++) {
            int digit = glyphs.charAt(i) - 0xe080;
            if (digit < 0 || digit > 9) return EMPTY;
            number = number * 10 + digit;
        }
        if (number < 1 || (number > 16 && number != 32)) return EMPTY;
        if (size < MIN_SIZE || size > MAX_SIZE) {
            int reference = size < MIN_SIZE ? MIN_SIZE : MAX_SIZE;
            return scale(render(glyphs, reference), reference, size);
        }
        int slot = number == 32 ? 16 : number - 1;
        int index = (size - MIN_SIZE) * VALUES_PER_SIZE + slot;
        var glyph = decoded.get(index);
        if (glyph != null) return glyph;

        int at = offsets[index];
        int width = u16(at), height = u16(at + 2);
        boolean[] ink = new boolean[width * height];
        for (int i = 0; i < ink.length; i++)
            ink[i] = (data[at + 4 + (i >>> 3)] & (1 << (i & 7))) != 0;
        glyph = new MeterGlyphMatcher.Glyph(width, height, ink);
        decoded.set(index, glyph);
        return glyph;
    }

    // Rare sizes outside the table use pixel centers and integer-only sampling.
    private static MeterGlyphMatcher.Glyph scale(MeterGlyphMatcher.Glyph source, int from, int to) {
        int w = Math.max(1, (source.width() * to + from / 2) / from);
        int h = Math.max(1, (source.height() * to + from / 2) / from);
        boolean[] ink = new boolean[w * h];
        for (int y = 0; y < h; y++) {
            int row = (2 * y + 1) * source.height() / (2 * h) * source.width();
            for (int x = 0; x < w; x++) {
                int col = (2 * x + 1) * source.width() / (2 * w);
                ink[y * w + x] = source.ink()[row + col];
            }
        }
        return new MeterGlyphMatcher.Glyph(w, h, ink);
    }

    private int u16(int i) {
        return ((data[i] & 255) << 8) | (data[i + 1] & 255);
    }

    private static String sha256(byte[] data) {
        try {
            return RasterEvidenceIdentity.hex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
