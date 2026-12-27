// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class ConflictingLiteralDynamicTest {
    private static final int W = 400, H = 320;

    @Test
    public void aPrintedPrefixMustNotStartASustainedForte() {
        var plain = new byte[W * H];
        Arrays.fill(plain, (byte) 255);
        for (int i = 0; i < 18; i++) {
            int x = 178 + 8 - i / 4;
            Arrays.fill(plain, (185 + i) * W + x, (185 + i) * W + x + 3, (byte) 0);
        }
        for (int i = 14; i < 17; i++)
            Arrays.fill(plain, (185 + i) * W + 179, (185 + i) * W + 184, (byte) 0);
        Arrays.fill(plain, 190 * W + 181, 190 * W + 189, (byte) 0);
        var prefix = plain.clone();
        for (int i = 6; i <= 10; i++)
            Arrays.fill(prefix, (185 + i) * W + 179, (185 + i) * W + 181, (byte) 0);
        assertEquals(1, countLevels(plain, plain.clone()));
        assertEquals(1, countLevels(plain, prefix));
        assertEquals(1, countLevels(prefix, plain));
        assertEquals(1, countLevels(prefix, null));
        assertEquals(0, countLevels(prefix, prefix.clone()));
    }

    private static int countLevels(byte[] gray, byte[] original) {
        return ScoreDynamicsDetector.detectWithEvidence(List.of(word("f", 178, 185)),
                List.of(new PlayingTechniqueDetector.Staff(110, 174, 16, 0, 1)),
                List.of(new MeasureRegion(0, 1, .2f, .62f)),
                List.of(new ScoreNoteEvent(0, .60f, 4, 0, 1, 140f / H, false)),
                gray, W, H, original).changes().size();
    }

    @Test
    public void incompatibleReadingsOfOneFootprintDoNotCreateTwoLevels() {
        for (String first : List.of("p", "mf", "f"))
            for (String second : List.of("pp", "mp", "ff"))
                for (int offset : new int[]{0, 1}) {
                    var left = word(first, 178, 185);
                    var right = word(second, 178 + offset, 185 + offset);
                    assertEquals(List.of(), read(left, right));
                    assertEquals(List.of(), read(right, left));
                }
    }

    @Test
    public void agreementAndDistinctSymbolsStillSetTheirLevels() {
        for (String first : List.of("p", "mf", "f")) {
            var left = word(first, 178, 185);
            assertEquals(List.of(ScoreDynamicsDetector.level(first)), read(left));
            assertEquals(read(left), read(left, word(first.toUpperCase(java.util.Locale.ROOT) + ".", 179, 186)));
            for (String second : List.of("pp", "mp", "ff")) {
                var right = word(second, 238, 185);
                assertEquals(List.of(ScoreDynamicsDetector.level(first), ScoreDynamicsDetector.level(second)),
                        read(left, right));
            }
        }
    }

    @Test
    public void contradictoryGlyphDoesNotSuppressAnIndependentlyLocatedLevel() {
        var conditional = word("p", 178, 185);
        var competing = word("pp", 179, 186);
        var distinct = word("ff", 238, 185);
        assertEquals(List.of(ScoreDynamicsDetector.level("ff")), read(conditional, competing, distinct));
    }

    private static PlayingTechniqueDetector.Word word(String name, int x, int y) {
        return new PlayingTechniqueDetector.Word(name, x / (float) W, y / (float) H,
                (x + 12f) / W, (y + 18f) / H);
    }

    private static List<Float> read(PlayingTechniqueDetector.Word... words) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (var word : words) {
            int x = Math.round(word.left() * W), y = Math.round(word.top() * H);
            for (int i = 0; i < 14; i++) {
                ink[(y + i) * W + x + 3] = 0;
                ink[(y + i) * W + x + 4] = 0;
            }
            for (int i = 2; i < 9; i++) ink[(y + 6) * W + x + i] = 0;
        }
        return ScoreDynamicsDetector.detect(List.of(words),
                List.of(new PlayingTechniqueDetector.Staff(110, 174, 16, 0, 1)),
                List.of(new MeasureRegion(0, 1, .2f, .62f)),
                List.of(new ScoreNoteEvent(0, .45f, 4, 0, 1, 140f / H, false),
                        new ScoreNoteEvent(0, .60f, 4, 0, 1, 140f / H, false)), ink, W, H)
                .stream().map(ScoreDynamicChange::decibels).toList();
    }
}
