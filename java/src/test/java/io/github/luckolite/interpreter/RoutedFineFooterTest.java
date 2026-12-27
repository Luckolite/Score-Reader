// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public final class RoutedFineFooterTest {
    private static final int WIDTH = 600, HEIGHT = 360;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(40, 80, 10, 0, 1),
            new PlayingTechniqueDetector.Staff(130, 170, 10, 0, 1),
            new PlayingTechniqueDetector.Staff(220, 260, 10, 0, 1));
    private static final List<MeasureRegion> BARS = java.util.stream.IntStream.range(0, 3)
            .boxed().flatMap(row -> java.util.stream.Stream.of(
                    new MeasureRegion(.15f, .50f, (30 + row * 90) / (float) HEIGHT,
                            (90 + row * 90) / (float) HEIGHT),
                    new MeasureRegion(.52f, .95f, (30 + row * 90) / (float) HEIGHT,
                            (90 + row * 90) / (float) HEIGHT))).toList();

    @Test
    public void fineAtFirstSystemFooterOwnsItsLastBar() {
        assertEquals(List.of(new ScorePlaybackDirection(2, ScorePlaybackDirection.Kind.FINE)),
                detect(word("Fine", 535, 85, 578, 94)));
    }

    @Test
    public void aDistantFineAboveTheNextSystemStillBelongsToThatSystem() {
        assertEquals(List.of(new ScorePlaybackDirection(4, ScorePlaybackDirection.Kind.FINE)),
                detect(word("Fine", 535, 116, 578, 126)));
    }

    @Test
    public void terminalPunctuatedDaCapoReturnsToTheUniqueFine() {
        var fine = word("Fine", 535, 85, 578, 94);
        var end = word("D.C.", 535, 265, 578, 274);
        var directions = detect(fine, end);
        assertEquals(List.of(
                new ScorePlaybackDirection(2, ScorePlaybackDirection.Kind.FINE),
                new ScorePlaybackDirection(6, ScorePlaybackDirection.Kind.DA_CAPO_AL_FINE)), directions);
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 0, 1),
                ScoreNavigationPlan.create(6, directions).sourceMeasures());
        assertEquals(List.of(new ScorePlaybackDirection(6, ScorePlaybackDirection.Kind.DA_CAPO)),
                detect(end));
        assertEquals(List.of(new ScorePlaybackDirection(2, ScorePlaybackDirection.Kind.FINE)),
                detect(fine, word("D C", 535, 265, 578, 274)));
        assertEquals(List.of(
                new ScorePlaybackDirection(2, ScorePlaybackDirection.Kind.FINE),
                new ScorePlaybackDirection(4, ScorePlaybackDirection.Kind.FINE),
                new ScorePlaybackDirection(6, ScorePlaybackDirection.Kind.DA_CAPO)),
                detect(fine, word("Fine", 535, 175, 578, 184), end));
    }

    private static PlayingTechniqueDetector.Word word(String text, int l, int t, int r, int b) {
        return new PlayingTechniqueDetector.Word(text, l / (float) WIDTH, t / (float) HEIGHT,
                r / (float) WIDTH, b / (float) HEIGHT);
    }

    private static List<ScorePlaybackDirection> detect(PlayingTechniqueDetector.Word... words) {
        return ScoreNavigationDetector.detect(List.of(words), List.of(), STAFFS, BARS, WIDTH, HEIGHT);
    }
}
