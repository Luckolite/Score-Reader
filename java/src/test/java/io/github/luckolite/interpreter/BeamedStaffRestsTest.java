// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class BeamedStaffRestsTest {
    private static final int W = 240, H = 320;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(40, 120, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(200, 280, 20, 1, 2));

    private static ScoreNoteEvent note(float x, int hand, int beams, int dots) {
        return new ScoreNoteEvent(0, x, 0, hand, 2, (120 + 160 * hand) / (float) H,
                false, dots, beams, 0, beams > 0 ? 0 : hand + 1, 1, 0, 0, 30, false,
                0, false, 0, 0, 1, 1, ScoreNoteEvent.Kind.PITCHED);
    }

    private static ScorePageInterpretation bar(int dots, float anchor) {
        var notes = List.of(note(.1f, 0, 0, 0), note(.1f, 1, 0, 0), note(.3f, 0, 0, 0),
                note(.5f, 0, 0, 0), note(anchor, 1, 0, 0), note(.7f, 0, 1, dots));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes, 0,
                List.of(), List.of(), List.of(new ScoreMeterChange(0, 4, 4)), List.of());
    }

    private static byte[] raster() {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 250);
        for (int y = 36; y <= 44; y++) Arrays.fill(gray, y*W + 178, y*W + 217, (byte) 30);
        for (int y = 40; y <= 120; y++) gray[y*W+178] = 35;
        for (int y = 106; y <= 114; y++)
            for (int x = 207; x <= 215; x++)
                if ((x-211)*(x-211) + (y-110)*(y-110) <= 16) gray[y*W+x] = 35;
        for (int y = 108; y <= 135; y++) {
            int x = Math.round(221 - .32f*(y-120));
            Arrays.fill(gray, y*W+x-1, y*W+x+2, (byte) 35);
        }
        return gray;
    }


    @Test public void aRestBulbOnASharedStemIsNotAChordOfDottedEighths() {
        var original = bar(1, .5f);
        var notes = new java.util.ArrayList<>(original.notes());
        notes.add(new ScoreNoteEvent(0, .7f, 4, 0, 2, 80f / H, false, 1, 1).withStemDirection(1));
        var chord = new ScorePageInterpretation(original.measures(), notes).withMeterChanges(original.meterChanges());
        var read = BeamedStaffRests.apply(chord, raster(), raster(), W, H, STAFFS);
        assertEquals(1, read.rests().size());
        assertEquals(0, read.notes().get(5).augmentationDots());
        assertEquals(0, read.notes().get(6).augmentationDots());
        notes.set(6, notes.get(6).withStemDirection(-1));
        var split = new ScorePageInterpretation(original.measures(), notes).withMeterChanges(original.meterChanges());
        assertSame(split, BeamedStaffRests.apply(split, raster(), raster(), W, H, STAFFS));
    }

    @Test public void beamEndBulbMayAppearAsAnExtraDot() {
        for (int dots = 0; dots <= 1; dots++) {
            var original = bar(dots, .5f);
            var read = BeamedStaffRests.apply(original, raster(), raster(), W, H, STAFFS);
            assertEquals(1, read.rests().size());
            assertEquals(.5, read.rests().get(0).durationBeats(), 0);
            assertEquals(.90, read.rests().get(0).positionInMeasure(), .02);
            assertEquals(0, read.notes().get(5).augmentationDots());
            assertSame(read, BeamedStaffRests.apply(read, raster(), raster(), W, H, STAFFS));
        }
    }

    @Test public void requireSourceHookBeamAndIndependentAlignment() {
        var score = bar(1, .5f);
        for (int y : new int[]{36, 106}) {
            var raw = raster();
            Arrays.fill(raw, W*y, W*(y+9), (byte) 250);
            assertSame(score, BeamedStaffRests.apply(score, raster(), raw, W, H, STAFFS));
        }
        var separate = raster();
        for (int y = 107; y <= 113; y++) Arrays.fill(separate, W*y+191, W*y+197, (byte) 30);
        assertSame(score, BeamedStaffRests.apply(score, separate, separate, W, H, STAFFS));
        var conflict = bar(1, .61f);
        assertSame(conflict, BeamedStaffRests.apply(conflict, raster(), raster(), W, H, STAFFS));
    }
}
