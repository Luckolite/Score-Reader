// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

public class NaturalTouchRegisterTest {
    private static ScoreNoteEvent pitch(float position, int step, int accidental, boolean tied) {
        return new ScoreNoteEvent(0, position, step, 0, 1, .35f, tied, 0, 0, accidental, 1)
                .withClef(30).withStemDirection(1);
    }

    private static final ScoreNoteEvent SHARP = pitch(.15f, 5, 1, false);
    private static final ScoreNoteEvent ANCHOR = pitch(.65f, 0, 2, false)
            .withHarmonicSemitones(24)
            .withOpenStringTouch(new ScoreNoteEvent.OpenStringTouch(5, .25f, 2));

    @Test public void earlierSharpStaysInTheTouchRegister() {
        assertEquals(97, sound(SHARP, ANCHOR));
        assertEquals(97, sound(pitch(.15f, 17, 1, false).withClef(18), ANCHOR));
    }

    @Test public void aTiedSignDoesNotRetuneAnIndependentTouch() {
        assertEquals(-1, sound(pitch(.15f, 5, 1, true), ANCHOR));
    }

    @Test public void anOctaveAliasIsNotTheSameRegister() {
        assertEquals(-1, sound(SHARP.withOctaveShift(1), ANCHOR));
    }

    @Test public void competingSignsAtTheLatestAttackAreOrderIndependent() {
        var natural = pitch(.15f, 5, 0, false);
        assertEquals(-1, sound(SHARP, natural, ANCHOR));
        assertEquals(-1, sound(natural, SHARP, ANCHOR));
    }

    @Test public void explicitEarlierDiamondCanOwnALaterTouch() {
        var prior = pitch(.25f, 0, 2, false).withOpenStringTouch(
                new ScoreNoteEvent.OpenStringTouch(5, .25f, 1));
        assertEquals(1, ANCHOR.resolvedOpenStringAccidental(List.of(prior, ANCHOR)).getAsInt());
        assertEquals(2, ANCHOR.resolvedOpenStringAccidental(
                List.of(prior.withPositionInMeasure(.65f), ANCHOR)).getAsInt());
    }

    @Test public void explicitTouchBeatsEarlierMarks() {
        assertEquals(97, sound(pitch(.15f, 5, 0, false),
                ANCHOR.withOpenStringTouch(new ScoreNoteEvent.OpenStringTouch(5, .25f, 1))));
    }

    private static int sound(ScoreNoteEvent... notes) {
        var score = new ScorePageInterpretation(
                List.of(new MeasureRegion(.1f, .9f, .2f, .4f)), List.of(notes), 1);
        var recovered = OpenStringHarmonics.recover(score, 0);
        return recovered.isEmpty() ? -1 : recovered.get(0).soundingMidi();
    }
}
