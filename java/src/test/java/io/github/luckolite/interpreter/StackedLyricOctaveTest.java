// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

import org.junit.Test;
import static org.junit.Assert.*;

public class StackedLyricOctaveTest {
    private boolean owned(String text, float left, float right) {
        var mark = new PlayingTechniqueDetector.Word("8va", .71f, .32f, .75f, .36f);
        var lower = new PlayingTechniqueDetector.Word(text, .3f, .29f, .95f, .38f);
        var upper = new PlayingTechniqueDetector.Word("Evening river golden", left, .2f, right, .3f);
        return OctaveMarkInkEvidence.proseOwned(mark, List.of(upper, lower), 1600, 800);
    }

    @Test public void brokenLyricRowStillOwnsItsLetters() {
        assertTrue(owned("Morning valley silver", .1f, .94f));
    }

    @Test public void partialOverlapAndExplicitSignsRemainAvailable() {
        assertFalse(owned("Morning valley silver", .1f, .7f));
        assertFalse(owned("Morning valley silver 8va", .1f, .94f));
        assertFalse(owned("Morning valley silver", .55f, .94f));
    }
}
