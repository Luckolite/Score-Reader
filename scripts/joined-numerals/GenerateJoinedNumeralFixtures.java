// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
import java.awt.Font;
import java.nio.file.Path;

/** Original SIL-OFL Noto Serif glyphs and procedural crossing curves; no score samples. */
public final class GenerateJoinedNumeralFixtures {
    public static void main(String[] args) throws Exception {
        Font noto = Font.createFont(Font.TRUETYPE_FONT, Path.of(args[0]).toFile());
        NumeralFixtureRaster.writeCrossings(noto, Path.of(args[1]),
                new int[] {20, 28}, new int[] {2, 4}, 2);
    }
}
