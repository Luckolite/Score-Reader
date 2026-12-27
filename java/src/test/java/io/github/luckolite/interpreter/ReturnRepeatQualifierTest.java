// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class ReturnRepeatQualifierTest {
    private static final PlayingTechniqueDetector.Word PLAY =
            new PlayingTechniqueDetector.Word("(with repeat)", .70f, .47f, .86f, .494f);
    private static final PlayingTechniqueDetector.Word SKIP =
            new PlayingTechniqueDetector.Word("(without repeats)", .70f, .472f, .87f, .496f);

    @Test
    public void attachesExplicitRepeatPolicyToReturnJumps() {
        assertPolicy("D.S. al Coda", ScorePlaybackDirection.AfterJumpRepeats.PLAY, PLAY);
        assertPolicy("D.C. al Fine", ScorePlaybackDirection.AfterJumpRepeats.SKIP, SKIP);
    }

    @Test
    public void requiresUniquelyOwnedQualifierBelowTheJump() {
        var unrelated = new PlayingTechniqueDetector.Word("(with repeat)", .31f, .47f, .48f, .495f);
        var nextSystem = new PlayingTechniqueDetector.Word("(with repeat)", .70f, .60f, .86f, .625f);
        assertPolicy("To Coda", ScorePlaybackDirection.AfterJumpRepeats.DEFAULT, PLAY);
        assertPolicy("D.S. al Coda", ScorePlaybackDirection.AfterJumpRepeats.DEFAULT, PLAY, SKIP);
        assertPolicy("D.S. al Coda", ScorePlaybackDirection.AfterJumpRepeats.DEFAULT, unrelated);
        assertPolicy("D.S. al Coda", ScorePlaybackDirection.AfterJumpRepeats.DEFAULT, nextSystem);
    }

    private static void assertPolicy(
            String text, ScorePlaybackDirection.AfterJumpRepeats expected,
            PlayingTechniqueDetector.Word... qualifiers) {
        var words = new ArrayList<>(List.of(new PlayingTechniqueDetector.Word(
                text, .70f, .445f, .85f, .47f)));
        words.addAll(List.of(qualifiers));
        var staff = new PlayingTechniqueDetector.Staff(510, 570, 15, 0, 1);
        var bar = new MeasureRegion(.60f, .91f, .48f, .58f);
        var directions = ScoreNavigationDetector.detect(words, List.of(), List.of(staff), List.of(bar), 1000, 1000);
        assertEquals(1, directions.size());
        assertEquals(1, directions.get(0).measureBoundary());
        assertEquals(expected, directions.get(0).details().afterJumpRepeats());
    }
}
