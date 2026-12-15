// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class SharedDynamicArrivalTest {
    private final List<MeasureRegion> bars = List.of(new MeasureRegion(0, 1, 0, 1));
    private final PlayingTechniqueDetector.Staff upper =
            new PlayingTechniqueDetector.Staff(10, 50, 10, 0, 2);

    private ScoreNoteEvent note(float x, int staff) {
        return new ScoreNoteEvent(0, x, 2, staff, 2);
    }

    private float resolve(int direction, ScoreNoteEvent... notes) {
        var changes = new ArrayList<>(List.of(
                new ScoreDynamicChange(0, .1f, 0, 2, 0, .46f, 0, direction, true),
                new ScoreDynamicChange(0, .5f, 0, 2, 0, .5f, -8, 0, true)));
        var level = new PrintedHairpinArrival.Level(
                new PlayingTechniqueDetector.Word("p", .5f, .6f, .58f, .7f), upper, 0, .5f, false);
        PrintedHairpinArrival.bindSharedArrivals(changes, List.of(level), bars, List.of(notes), 200);
        assertEquals(changes.get(1).positionInMeasure(), changes.get(1).endPosition(), 0);
        return changes.get(1).positionInMeasure();
    }

    @Test public void arrivalRequiresOneAlignedAttackAfterClosingTip() {
        var a = note(.63f, 0);
        var b = note(.634f, 1);
        assertEquals(.63f, resolve(-1, a, b), 0);
        assertEquals(.5f, resolve(1, a, b), 0);
        assertEquals(.5f, resolve(-1, a), 0);
        assertEquals(.5f, resolve(-1, a, b, note(.5f, 1)), 0);
        assertEquals(.5f, resolve(-1, a, b, note(.58f, 0)), 0);
        assertEquals(.5f, resolve(-1, a, note(.66f, 1)), 0);
    }

    private float modifier(boolean prefix, boolean original, boolean bound) {
        int w = 200;
        byte[] ink = new byte[w * 120];
        Arrays.fill(ink, (byte) 255);
        // A synthetic sloping stem, hook, crossbar and foot.
        for (int y = 0; y < 24; y++) {
            int left = 68 - y / 2;
            int right = left + 4;
            if (y < 3) right += 5;
            if (y == 8 || y == 9) { left -= 3; right += 3; }
            if (y > 20) left -= 5;
            Arrays.fill(ink, (60+y)*w + left, (60+y)*w + right, (byte) 0);
        }
        byte[] raw = ink.clone();
        if (prefix)
            for (int y = 66; y < 78; y++)
                for (int x : new int[]{20, 26, 32, 38, 44})
                    Arrays.fill(ink, y*w+x, y*w+x+3, (byte) 0);
        var word = new PlayingTechniqueDetector.Word("p", .01f, .53f, .09f, .69f);
        var levels = new ArrayList<>(List.of(new PrintedHairpinArrival.Level(word, upper, 0, .01f, bound)));
        var changes = new ArrayList<>(List.of(
                new ScoreDynamicChange(0, .01f, 0, 2, 0, .01f, -8, 0, true)));
        ScoreDynamicsDetector.recoverQualifiedForte(changes, levels, bars, List.of(note(.17f, 1)),
                ink, original ? ink.clone() : raw, w, 120, 52, 72, 60, 83);
        return changes.get(0).decibels();
    }

    @Test public void initialLetterRequiresIndependentTextAndForteEvidence() {
        assertEquals(3, modifier(true, true, false), 0);
        assertEquals(-8, modifier(false, true, false), 0);
        assertEquals(-8, modifier(true, false, false), 0);
        assertEquals(-8, modifier(true, true, true), 0);
    }
}
