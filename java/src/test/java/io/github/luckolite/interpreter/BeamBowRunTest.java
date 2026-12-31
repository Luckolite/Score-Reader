// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static io.github.luckolite.interpreter.ScoreTechniqueChange.DOWN_BOW;
import static io.github.luckolite.interpreter.ScoreTechniqueChange.UP_BOW;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class BeamBowRunTest {
    private static final int WIDTH = 300, HEIGHT = 300;
    private final byte[] gray = new byte[WIDTH * HEIGHT];
    private final List<ScoreNoteEvent> notes = new ArrayList<>();

    private void box(int x, int y, int w, int h, int value) {
        for (int row = y; row < y + h; row++)
            Arrays.fill(gray, row * WIDTH + x, row * WIDTH + x + w, (byte) value);
    }

    private void attack(int x, int tip, boolean paired) {
        box(x + 8, tip, 3, 222 - tip, 20);
        notes.add(new ScoreNoteEvent(0, x / (float) WIDTH, 0, 0, 1, 220f / HEIGHT,
                false, 0, 1).withStemDirection(1));
        if (paired)
            notes.add(new ScoreNoteEvent(0, (x + .2f) / WIDTH, 4, 0, 1, 188f / HEIGHT,
                    false, 0, 1).withStemDirection(1));
    }

    private void down(int x) {
        box(x - 12, 98, 25, 8, 30);
        box(x - 12, 106, 4, 10, 60);
        box(x + 9, 106, 4, 10, 185);
    }

    private void up(int x, int top) {
        for (int i = 0; i < 31; i++) {
            int dx = Math.round((30 - i) * .3f);
            box(x - dx - 1, top + i, 3, 1, 30);
            box(x + dx - 1, top + i, 3, 1, 30);
        }
    }

    private void scene() {
        Arrays.fill(gray, (byte) 255);
        attack(60, 146, false);
        attack(110, 146, true);
        attack(160, 146, false);
        attack(210, 120, true);
        box(68, 146, 51, 7, 20);
        box(168, 146, 51, 7, 20);
        down(60);
        up(110, 85);
        down(160);
        up(210, 58);
    }

    private List<Integer> detect(byte[] original) {
        var found = BowDirectionDetector.detect(new byte[gray.length], gray, WIDTH, HEIGHT,
                List.of(new PlayingTechniqueDetector.Staff(176, 240, 16, 0, 1)),
                List.of(new MeasureRegion(0, 1, 0, 1)), notes, List.of(), original);
        return found.stream().sorted(java.util.Comparator.comparingDouble(ScoreTechniqueChange::positionInMeasure))
                .map(ScoreTechniqueChange::technique).toList();
    }

    @Test public void fadedFeetAndRaisedSignBelongToTheirPrintedStems() {
        scene();
        assertEquals(List.of(DOWN_BOW, UP_BOW, DOWN_BOW, UP_BOW), detect(gray.clone()));
    }

    @Test public void aMissingSourceLegCannotBeFilledFromItsNeighbors() {
        scene();
        byte[] original = gray.clone();
        for (int row = 106; row < 116; row++)
            Arrays.fill(original, row * WIDTH + 69, row * WIDTH + 73, (byte) 255);
        assertEquals(List.of(UP_BOW, DOWN_BOW, UP_BOW), detect(original));
    }

    @Test public void anUnconnectedLowerVoiceCannotInheritTheUpperBow() {
        scene();
        box(218, 201, 3, 6, 255);
        assertEquals(List.of(DOWN_BOW, UP_BOW, DOWN_BOW), detect(gray.clone()));
    }

    @Test public void anUnseededSetOfWeakSignsMustAbstain() {
        scene();
        box(95, 80, 30, 40, 255);
        assertEquals(List.of(), detect(gray.clone()));
    }
}
