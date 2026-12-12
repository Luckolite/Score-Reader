// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
import java.awt.Font;
import java.nio.file.*;

public class GenerateClefNumerals {
    public static void main(String[] a) throws Exception {
        Font bravura = Font.createFont(Font.TRUETYPE_FONT, Path.of(a[0]).toFile());
        Font noto = Font.createFont(Font.TRUETYPE_FONT, Path.of(a[1]).toFile());
        StringBuilder out = new StringBuilder();
        NumeralFixtureRaster.appendDigits(out, bravura.deriveFont(24f), 0xE080);
        NumeralFixtureRaster.appendDigits(out, noto.deriveFont(24f), '0');
        NumeralFixtureRaster.appendDigits(out, noto.deriveFont(Font.BOLD, 24f), '0');
        Files.writeString(Path.of(a[2]), out.toString());
    }
}
