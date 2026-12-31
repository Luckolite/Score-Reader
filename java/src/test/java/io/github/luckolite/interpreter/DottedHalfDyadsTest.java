// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DottedHalfDyadsTest {
    private static final int W = 1500, H = 600;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(110, 190, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(340, 420, 20, 1, 2));

    private static ScorePageInterpretation score(boolean rest, boolean tail) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < 2; m++) {
            notes.add(new ScoreNoteEvent(m, .25f, 1, 1, 2, 410f/H, false, 0, 0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withClef(ScoreNoteEvent.CLEF_BASS).withStemDirection(1));
            if (tail) notes.add(new ScoreNoteEvent(m, .7f, 2, 1, 2, 400f/H, false, 1, 0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withClef(ScoreNoteEvent.CLEF_BASS).withStemDirection(1));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .46f, .05f, .94f),
                new MeasureRegion(.48f, .84f, .05f, .94f)), notes, 1, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, tail ? 9 : 6, 8)),
                rest ? List.of(new ScoreRestEvent(0, .5f, .65f, .04f, 1, 2, .5)) : List.of());
    }

    private static byte[] page(boolean dots, boolean omit) {
        byte[] g = new byte[W * H];
        Arrays.fill(g, (byte) 255);
        for (int top : new int[]{110, 340})
            for (int i = 0; i < 5; i++) Arrays.fill(g, (top+i*20)*W, (top+i*20+2)*W, (byte) 0);
        for (int x : new int[]{285, 855}) {
            for (int y : new int[]{400, 440}) {
                if (omit && x == 855 && y == 440) continue;
                for (int i = -12; i <= 12; i++) for (int j = -14; j <= 14; j++) {
                    double k = j + .6 * i;
                    double ellipse = i * i / 144.0 + k * k / 100.0;
                    if (ellipse <= 1 && ellipse > .36) g[(y+j)*W + x+i] = 0;
                }
                if (dots) for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++)
                    if (i*i + j*j <= 16) g[(y-9+j)*W + x+42+i] = 0;
            }
            for (int y = 349; y < 440; y++) g[y*W+x+11] = 0;
        }
        return g;
    }

    private static ScorePageInterpretation apply(ScorePageInterpretation s, byte[] ink) {
        return DottedHalfDyads.apply(s, ink.clone(), ink, W, H, STAFFS);
    }

    @Test public void restoresDottedPairsWithOrWithoutAFollowingBeat() {
        for (boolean tail : List.of(true, false)) {
            var ink = page(true, false);
            var fixed = apply(score(false, tail), ink);
            assertEquals(tail ? 6 : 4, fixed.notes().size());
            assertEquals(4, fixed.notes().stream()
                    .filter(n -> n.augmentationDots() == 1 && n.unbeamedDurationBeats() == 2).count());
            assertSame(fixed, apply(fixed, ink));
        }
    }

    @Test public void abstainsWithoutDotsSecondHeadOrWhenPrintedRestPresent() {
        var s = score(false, true);
        assertSame(s, apply(s, page(false, false)));
        assertSame(s, apply(s, page(true, true)));
        var silence = score(true, false);
        assertSame(silence, apply(silence, page(true, false)));
    }

    @Test public void displacedSecondsRequireTwoOpenHeadsAndTwoClearDots() {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 245);
        for (int side : new int[]{-1, 1}) {
            for (int dy = -5; dy <= 5; dy++) {
                ink[(200+dy)*W + 260 + side*12] = 30;
                ink[(210+dy)*W + 226 + side*12] = 30;
            }
        }
        ink[200*W + 290] = 40;
        assertFalse(DottedHalfDyads.wholePair(ink, W, H, 260, 200, 226, 210, 20));
        ink[220*W + 290] = 40;
        assertTrue(DottedHalfDyads.wholePair(ink, W, H, 260, 200, 226, 210, 20));
        var bass = new ScoreNoteEvent(0, .18f, -2, 0, 1, 250f/H, false,
                0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1);
        var low = new ScoreNoteEvent(0, .1825f, 2, 0, 1, 210f/H, false,
                0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
        var high = new ScoreNoteEvent(0, .225f, 3, 0, 1, 200f/H, false,
                0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 4);
        var staff = List.of(new PlayingTechniqueDetector.Staff(160, 240, 20, 0, 1));
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(80f/W, 880f/W, 120f/H, 284f/H)),
                List.of(bass, low, high), 1, List.of(), List.of(), List.of(new ScoreMeterChange(0, 12, 8)), List.of());
        var repaired = DottedHalfDyads.apply(page, ink, ink.clone(), W, H, staff).notes();
        assertSame(bass, repaired.get(0));
        try (var session = ScoreNoteTiming.beginTimingSession(page.withRestTiming(repaired, List.of()))) {
            assertEquals(0, ScoreNoteTiming.beatInMeasure(bass, repaired, 6), 0);
        }
        for (var n : repaired) {
            assertEquals(bass.positionInMeasure(), n.positionInMeasure(), 0);
            assertEquals(0, ScoreNoteTiming.beatInMeasure(n, repaired, 6), 0);
            if (n != bass) {
                assertEquals(4, n.unbeamedDurationBeats(), 0);
                assertEquals(1, n.augmentationDots());
            }
        }
        for (int y = 205; y <= 215; y++) Arrays.fill(ink, y*W + 211, y*W + 242, (byte) 30);
        assertFalse(DottedHalfDyads.wholePair(ink, W, H, 260, 200, 226, 210, 20));
    }

    @Test public void softTremoloOctaveNeedsBothOpenCentersInEachRaster() {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 245);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int y : new int[]{200, 270}) {
            for (int dx = -6; dx <= 6; dx++) {
                int middle = (y - Math.round(.63f * dx))*W + 900 + dx;
                ink[middle - 6*W] = ink[middle + 6*W] = 75;
                ink[middle] = (byte) 151;
            }
            notes.add(new ScoreNoteEvent(0, .75f, y == 200 ? 4 : -3, 0, 1, y/(float) H, false,
                    1, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(1)
                    .withArticulations(NoteOrnament.withTremolo(0, 1)));
        }
        var staff = List.of(new PlayingTechniqueDetector.Staff(160, 240, 20, 0, 1));
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, .8f, 120f/H, 284f/H)),
                notes, 1, List.of(), List.of(), List.of(new ScoreMeterChange(0, 12, 8)), List.of());
        var result = DottedHalfDyads.apply(page, ink, ink.clone(), W, H, staff);
        for (var n : result.notes()) {
            assertEquals(2, n.unbeamedDurationBeats(), 0);
            assertEquals(1, n.augmentationDots());
            assertEquals(1, NoteOrnament.tremoloBeams(n.articulations()));
        }
        byte[] raw = ink.clone();
        for (int y = 260; y <= 280; y++) Arrays.fill(raw, y*W + 890, y*W + 911, (byte) 35);
        assertSame(page, DottedHalfDyads.apply(page, ink, raw, W, H, staff));
    }
}
