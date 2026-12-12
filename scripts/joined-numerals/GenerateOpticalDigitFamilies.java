// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
import java.awt.Font;
import java.nio.file.*;

/** Adjacent optical sizes from the existing original-font regression grid, all ten rivals. */
public final class GenerateOpticalDigitFamilies {
    public static void main(String[] args) throws Exception {
        Font noto = Font.createFont(Font.TRUETYPE_FONT, Path.of(args[0]).toFile());
        StringBuilder out = new StringBuilder();
        for (int size : new int[] {20, 28})
            for (int style : new int[] {Font.PLAIN, Font.BOLD, Font.ITALIC, Font.BOLD | Font.ITALIC})
                NumeralFixtureRaster.appendDigits(out, noto.deriveFont(style, (float) size), '0');
        Files.writeString(Path.of(args[1]), out, StandardOpenOption.CREATE_NEW);
    }
}
