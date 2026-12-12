// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

/** Original brace and forte ink at the first available attack. */
public final class SharedDynamicCompanionColumnTest {
    private static final int W = 500, H = 400;
    private static final float BASS_COLUMN = .34f;
    private final byte[] gray = new byte[W * H];
    private final List<PlayingTechniqueDetector.Staff> staffs = List.of(
            new PlayingTechniqueDetector.Staff(100, 140, 10, 0, 2),
            new PlayingTechniqueDetector.Staff(220, 260, 10, 1, 2));
    private final List<MeasureRegion> measures = List.of(new MeasureRegion(.3f, .95f, .18f, .75f));
    private final PlayingTechniqueDetector.Word forte = new PlayingTechniqueDetector.Word("f",
            163f / W, 171f / H, 183f / W, 195f / H);

    public SharedDynamicCompanionColumnTest() {
        Arrays.fill(gray, (byte) 255);
        for (int y = 100; y <= 260; y++) {
            double t = (y - 100) / 160.0;
            int x = 90 + (int) Math.round(7 * Math.abs(Math.sin(2 * Math.PI * t)));
            if (t > .25 && t < .75)
                x = 90 + (int) Math.round(7 * Math.sin(Math.abs(t - .5) * Math.PI * 2));
            gray[y * W + x] = gray[y * W + x + 1] = 0;
        }
        for (int y = 173; y <= 191; y++) {
            int x = 173 - (y - 173) / 4;
            gray[y * W + x] = gray[y * W + x + 1] = 0;
        }
        for (int x = 167; x <= 178; x++) gray[180 * W + x] = gray[181 * W + x] = 0;
    }

    @Test
    public void aSharedForteCanStartOnTheCoveredBassAttack() {
        var mark = detect(List.of(bass()));
        assertEquals(bass().positionInMeasure(), mark.positionInMeasure(), 0);
        assertEquals(0, mark.staffIndex());
        assertEquals(true, mark.sharedTiming());
    }

    @Test
    public void missingBraceDoesNotAssignTheLowerStaffPosition() {
        for (int y = 100; y <= 260; y++) Arrays.fill(gray, y * W + 88, y * W + 101, (byte) 255);
        var mark = detect(List.of(bass()));
        assertEquals(position(forte.left()), mark.positionInMeasure(), .00001f);
        assertEquals(false, mark.sharedTiming());
    }

    @Test
    public void anExistingCoveredUpperAttackKeepsItsPosition() {
        var upper = note(.348f, 0, .31f);
        var mark = detect(List.of(upper, bass()));
        assertEquals(upper.positionInMeasure(), mark.positionInMeasure(), 0);
    }

    private ScoreDynamicChange detect(List<ScoreNoteEvent> notes) {
        return ScoreDynamicsDetector.detect(List.of(forte), staffs, measures, notes, gray, W, H).stream()
                .filter(d -> d.direction() == 0 && d.decibels() == 3).findFirst().orElseThrow();
    }

    private ScoreNoteEvent bass() {
        return note(BASS_COLUMN, 1, .62f);
    }

    private ScoreNoteEvent note(float pageX, int staff, float y) {
        return new ScoreNoteEvent(0, position(pageX), 4, staff, 2, y, false, 0, 0, 2, 4, 1, 0);
    }

    private static float position(float x) {
        return (x - .3f) / (.95f - .3f);
    }
}
