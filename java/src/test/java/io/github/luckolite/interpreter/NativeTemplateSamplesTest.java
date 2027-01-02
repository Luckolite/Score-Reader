// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertArrayEquals;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.Test;

public class NativeTemplateSamplesTest {
    @Test
    public void grayscalePngKeepsEveryAntialiasLevelIncludingCrops() throws Exception {
        var image = new BufferedImage(18, 16, BufferedImage.TYPE_BYTE_GRAY);
        byte[] expected = new byte[256];
        for (int i = 0; i < expected.length; i++) {
            expected[i] = (byte) i;
            image.getRaster().setSample(1 + i % 16, i / 16, 0, i);
        }
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        var decoded = ImageIO.read(new ByteArrayInputStream(bytes.toByteArray()));
        assertArrayEquals(expected, NativeTemplateSamples.gray(decoded.getSubimage(1, 0, 16, 16)));
    }

    @Test
    public void colorImagesRetainTheirRedChannel() {
        var image = new BufferedImage(2, 1, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, 0x332211);
        image.setRGB(1, 0, 0x997733);
        assertArrayEquals(new byte[] {0x33, (byte) 0x99}, NativeTemplateSamples.gray(image));
    }

    @Test
    public void packagedDynamicsApplyTheCoverageTransferExactlyOnce() throws Exception {
        for (String name : new String[] {
                "p", "pp", "ppp", "m", "mp", "mf", "f", "ff", "fff",
                "fp_0", "fp_16", "fp_24", "fp_32"}) {
            var coverage = GlyphResources.image("dynamic_coverage/" + name + ".png");
            var template = GlyphResources.image("dynamic_templates/" + name + ".png");
            byte[] expected = NativeTemplateSamples.gray(coverage);
            for (int i = 0; i < expected.length; i++) {
                double x = (expected[i] & 255) / 255.0;
                double signal = x <= 0.0031308 ? 12.92 * x : 1.055 * Math.pow(x, 1 / 2.4) - 0.055;
                expected[i] = (byte) Math.round(255 * signal);
            }
            assertArrayEquals(name, expected, NativeTemplateSamples.gray(template));
        }
    }
}
