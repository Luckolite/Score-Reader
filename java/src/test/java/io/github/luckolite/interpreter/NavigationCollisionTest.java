// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.ScorePlaybackDirection.Kind.*;
import static org.junit.Assert.assertEquals;

import java.util.List;
import org.junit.Test;

/** Original split command word boxes, plus the retained synthetic crossed-S ink. */
public final class NavigationCollisionTest {
    private static final List<MeasureRegion> BARS = List.of(
            new MeasureRegion(.1f, .48f, .25f, .5f), new MeasureRegion(.5f, .91f, .25f, .5f));
    private static final List<PlayingTechniqueDetector.Staff> STAFFS =
            List.of(new PlayingTechniqueDetector.Staff(125, 173, 12, 0, 1));

    private static PlayingTechniqueDetector.Word label(String text, int x, int y, int width) {
        return new PlayingTechniqueDetector.Word(text, x / 900f, y / 400f, (x + width) / 900f, (y + 18) / 400f);
    }

    private static List<ScorePlaybackDirection> detect(PlayingTechniqueDetector.Word... words) {
        return ScoreNavigationDetector.detect(List.of(words), List.of(), STAFFS, BARS, 900, 400);
    }

    @Test public void contrarySuffixesCannotFireThePrefixOrBecomeDestinations() {
        var jump = label("D.C.", 600, 75, 40);
        var al = label("al", 645, 75, 20);
        var fine = label("Fine", 670, 75, 55);
        for (int shift : new int[] {-1, 0, 1}) {
            var coda = label("Coda", 670 + shift, 75 + shift, 55);
            assertEquals(List.of(), detect(jump, al, fine, coda));
            assertEquals(List.of(), detect(coda, fine, al, jump));
            var same = label("FINE", 670 + shift, 75 + shift, 55);
            assertEquals(List.of(new ScorePlaybackDirection(2, DA_CAPO_AL_FINE)),
                    detect(jump, al, fine, same));
        }
        var remote = label("Coda", 190, 75, 55);
        assertEquals(List.of(new ScorePlaybackDirection(0, CODA),
                        new ScorePlaybackDirection(2, DA_CAPO_AL_FINE)),
                detect(jump, al, fine, remote));
    }

    @Test public void numberedSuffixesRequireAnUnambiguousTarget() {
        var jump = label("D.S.", 600, 75, 40);
        var one = label("al Coda 1", 645, 75, 96);
        var two = label("al Coda 2", 645, 75, 96);
        assertEquals(List.of(), detect(jump, one, two));
        assertEquals(List.of(), detect(two, one, jump));
        assertEquals("printed-coda:1", detect(jump, one).get(0).details().codaTargetId());
    }

    @Test public void duplicateSuffixDoesNotHideASeparateNumber() {
        var jump = label("D.C.", 600, 75, 40);
        var al = label("al", 645, 75, 20);
        var coda = label("Coda", 670, 75, 50);
        var longer = label("Coda 2", 670, 75, 71);
        var number = label("2", 725, 75, 16);
        for (var marks : List.of(detect(jump, al, coda, coda, number), detect(jump, al, coda, longer),
                detect(longer, coda, al, jump))) {
            assertEquals(1, marks.size());
            assertEquals("printed-coda:2", marks.get(0).details().codaTargetId());
        }
        assertEquals(List.of(), detect(jump, al, coda, number, label("1", 725, 75, 16)));
        assertEquals(List.of(), detect(jump, al, coda, longer, label("Coda 1", 670, 75, 71)));
    }

    @Test public void segnoInkOwnsOnlyTheMatchingBox() {
        var ink = new NavigationSegnoGlyphsTest();
        ink.body();
        ink.dot(99, 108);
        ink.dot(128, 102);
        var signs = NavigationSegnoGlyphs.detect(ink.gray, 240, 260, ink.staffs);
        var bars = List.of(new MeasureRegion(.1f, .6f, .52f, .9f), new MeasureRegion(.61f, .95f, .52f, .9f));
        var ghost = new PlayingTechniqueDetector.Word("D.C.", 98f / 240, 84f / 260, 130f / 240, 128f / 260);
        var jump = new PlayingTechniqueDetector.Word("D.S.", 169f / 240, 84f / 260, 201f / 240, 128f / 260);
        var wanted = List.of(new ScorePlaybackDirection(0, SEGNO), new ScorePlaybackDirection(2, DAL_SEGNO));
        assertEquals(wanted, ScoreNavigationDetector.detect(List.of(ghost, jump), signs, ink.staffs, bars, 240, 260));
        assertEquals(wanted, ScoreNavigationDetector.detect(List.of(jump, ghost), signs, ink.staffs, bars, 240, 260));
    }
}
