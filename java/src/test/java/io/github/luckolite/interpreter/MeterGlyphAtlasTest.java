// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.stream.IntStream;
import org.junit.Test;

public class MeterGlyphAtlasTest {
    @Test
    public void referenceMasksAndScaledEdgesArePlatformIndependent() throws Exception {
        assertEquals("064fedeccffc7c8800d6d5aa0339cb76a4e6aabd52f5945022ff6f938ca2a07d",
                digest(IntStream.rangeClosed(7, 80).toArray()));
        assertEquals("2f4cb850c212c71b02190acff2e1e0dd6caa59c003b76dda4607d28b6208f5f6",
                digest(IntStream.rangeClosed(81, 192).toArray()));
        assertEquals("54873b136d02ebb7b5df676dd9da3cf57c63fc3b1ceae0c7b891ab10419fc494",
                digest(1, 2, 3, 4, 5, 6, 193, 256, 320, 1024));
    }

    private static String digest(int... sizes) throws Exception {
        var atlas = MeterGlyphAtlas.load();
        var digest = MessageDigest.getInstance("SHA-256");
        try (var out = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), digest))) {
            for (int size : sizes) {
                for (int i = 1; i <= 17; i++) {
                    int number = i == 17 ? 32 : i;
                    StringBuilder text = new StringBuilder();
                    for (char c : Integer.toString(number).toCharArray()) text.append((char) (0xe080 + c - '0'));
                    var glyph = atlas.render(text.toString(), size);
                    assertEquals(glyph.width() * glyph.height(), glyph.ink().length);
                    out.writeInt(size);
                    out.writeInt(number);
                    out.writeInt(glyph.width());
                    out.writeInt(glyph.height());
                    byte[] pixels = new byte[glyph.ink().length];
                    for (int j = 0; j < pixels.length; j++) pixels[j] = (byte) (glyph.ink()[j] ? 1 : 0);
                    out.write(pixels);
                }
            }
        }
        return RasterEvidenceIdentity.hex(digest.digest());
    }

    @Test
    public void explicitFontMustMatchEvenAfterCacheWarmup() throws Exception {
        var atlas = MeterGlyphAtlas.load();
        assertSame(atlas, MeterGlyphAtlas.forFont(new File("java/assets/Bravura.otf")));
        var file = Files.createTempFile("different-font", ".otf");
        try {
            byte[] bytes = Files.readAllBytes(new File("java/assets/Bravura.otf").toPath());
            bytes[bytes.length - 1] ^= 1;
            Files.write(file, bytes);
            assertThrows(IOException.class, () -> MeterGlyphAtlas.forFont(file.toFile()));
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    public void malformedGlyphsCannotSelectARealMask() {
        var atlas = MeterGlyphAtlas.load();
        for (var text : new String[] {"", "1", "\ue080\ue081", "\ue081\ue087", "\ue083\ue083", "\ue081\ue082\ue083"})
            assertEquals(0, atlas.render(text, 32).ink().length);
        for (int size : new int[] {-1, 0, 1025, Integer.MAX_VALUE})
            assertEquals(0, atlas.render("\ue081", size).ink().length);
        assertSame(atlas.render("\ue081", 32), atlas.render("\ue081", 32));
    }
}
