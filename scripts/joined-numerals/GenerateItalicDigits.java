// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
import java.awt.Font;
import java.nio.file.*;

public class GenerateItalicDigits {
    public static void main(String[] a) throws Exception {
        Font.createFont(Font.TRUETYPE_FONT, Path.of(a[0]).toFile());
        Font noto = Font.createFont(Font.TRUETYPE_FONT, Path.of(a[1]).toFile());
        StringBuilder out = new StringBuilder();
        NumeralFixtureRaster.appendDigits(out, noto.deriveFont(Font.ITALIC, 24f), '0');
        NumeralFixtureRaster.appendDigits(out, noto.deriveFont(Font.ITALIC | Font.BOLD, 24f), '0');
        Files.writeString(Path.of(a[2]), out.toString());
    }
}
