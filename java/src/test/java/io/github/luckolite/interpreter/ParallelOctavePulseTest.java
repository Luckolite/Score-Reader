// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ParallelOctavePulseTest {
    private static final int W = 600, H = 280;
    private static final List<MeasureRegion> BAR = List.of(new MeasureRegion(0, 1, 0, 1));
    private static final ScoreMeterChange CUT = new ScoreMeterChange(0, 2, 2);

    private static byte[] ink() {
        byte[] data = new byte[W * H];
        Arrays.fill(data, (byte) 255);
        for (int y : new int[]{45, 175}) {
            for (int group = 0; group < 4; group++) {
                int x = 30 + 150 * group;
                for (int dy = -2; dy <= 2; dy++)
                    Arrays.fill(data, (y + dy) * W + x, (y + dy) * W + x + 101, (byte) 0);
            }
        }
        return data;
    }

    private static List<ScoreNoteEvent> notes() {
        var events = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 12; i++) {
            float x = (25 + 50 * i) / (float) W;
            for (int staff = 0; staff < 2; staff++) {
                for (int member = 0; member < 2; member++) {
                    int step = 6 - staff * 2 - member * 7;
                    if (i == 3 && staff == 1 && member == 1) step--;
                    events.add(new ScoreNoteEvent(0, x, step, staff, 2,
                            (75 + staff * 130 + member * 35) / (float) H,
                            false, 0, i == 4 ? 2 : 1, 0, 0, 1, 0, 0, staff == 0 ? 30 : 18));
                }
            }
        }
        return events;
    }

    private static List<ScoreNoteEvent> read(List<ScoreNoteEvent> input, byte[] ink, ScoreMeterChange meter) {
        return PairedPrintedTriplets.ParallelOctavePulses.resolve(input, BAR, List.of(), meter, null, ink, W, H,
                List.of(new PlayingTechniqueDetector.Staff(50, 90, 10, 0, 2)));
    }

    @Test public void pairedBeamsRestoreOctaveAndClockWithoutChangingTheOtherVoice() {
        var input = notes();
        var voice = new ScoreNoteEvent(0, .48f, 1, 0, 2, .34f, false, 0, 0, 0, 2, 1, 0, 0, 30);
        input.add(voice);
        var result = read(input, ink(), CUT);
        assertSame(voice, result.get(48));
        assertEquals(-3, result.get(15).staffStep());
        var score = new ScorePageInterpretation(BAR, result, 1, List.of(), List.of(), List.of(CUT),
                List.of(), List.of(), List.of(), List.of(), List.of());
        var plan = GrandStaffPulseClock.resolve(score);
        assertFalse(plan.containsKey(voice));
        for (int i = 0; i < 48; i++) {
            var n = result.get(i);
            assertEquals(1, n.beamCount());
            assertEquals(3, n.tupletDivisor());
            assertEquals(2, n.tupletNormalNotes());
            assertEquals((i / 4) / 3.0, plan.get(n).onset(), 1e-6);
            assertEquals(1.0 / 3, plan.get(n).duration(), 1e-6);
        }
    }

    @Test public void compoundAndUnprovenMetersStayUnchanged() {
        var input = notes();
        assertSame(input, read(input, ink(), new ScoreMeterChange(0, 12, 8)));
        assertSame(input, read(input, ink(), null));
    }

    @Test public void missingBeamAndSolidBandsDoNotProveTriplets() {
        var input = notes();
        var data = ink();
        Arrays.fill(data, 160 * W, 180 * W, (byte) 255);
        assertSame(input, read(input, data, CUT));
        Arrays.fill(data, (byte) 0);
        assertSame(input, read(input, data, CUT));
    }

    @Test public void opposingHandsCanMoveToOneStaffWithoutLosingTheirTripletGrid() {
        var line = new ArrayList<ScoreNoteEvent>();
        byte[] data = ink();
        for (int i = 0; i < 12; i++) {
            float x = (25 + 50 * i) / (float) W;
            int lower = i < 6 ? 1 : 0;
            line.add(new ScoreNoteEvent(0, x, 6, 0, 2, 75f / H, false, 0, 1, 0, 0, 1, 0, 0, 30));
            int y = lower == 1 ? 145 : 110;
            line.add(new ScoreNoteEvent(0, x, lower == 1 ? 11 : -1, lower, 2,
                    y / (float) H, false, 0, 1, 0, 0, 1, 0, 0, lower == 1 ? 18 : 30));
            if (i % 3 == 0) {
                int start = 20 + i * 50;
                for (int dy = -2; dy <= 2; dy++)
                    Arrays.fill(data, (y + 30 + dy) * W + start, (y + 30 + dy) * W + start + 101, (byte) 0);
            }
        }
        assertSame(line, read(line, data, new ScoreMeterChange(0, 12, 8)));
        var result = read(line, data, CUT);
        var score = new ScorePageInterpretation(BAR, result, 1, List.of(), List.of(), List.of(CUT),
                List.of(), List.of(), List.of(), List.of(), List.of());
        var plan = GrandStaffPulseClock.resolve(score);
        for (int i = 0; i < 24; i++) {
            var n = result.get(i);
            assertEquals(3, n.tupletDivisor());
            assertEquals(i % 2 == 0 ? 1 : -1, n.stemDirection());
            assertEquals((i / 2) / 3.0, plan.get(n).onset(), 1e-6);
        }
        var masks = new byte[data.length];
        line.replaceAll(n -> n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY));
        line.set(2, line.get(2).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(50, 90, 10, 0, 2));
        for (int y : new int[]{75, 145}) {
            for (int dy : new int[]{-4, 4}) {
                for (int row = y + dy - 1; row <= y + dy + 1; row++) {
                    Arrays.fill(masks, row * W + 56, row * W + 64, OmrMeasurePostProcessor.CLEF_OR_KEY);
                    Arrays.fill(data, row * W + 56, row * W + 64, (byte) 0);
                }
            }
            var readBack = PairedPrintedTriplets.ParallelOctavePulses.resolve(line, BAR, List.of(),
                    CUT, masks, data, W, H, staffs);
            assertEquals(y == 75 ? ScoreNoteEvent.ACCIDENTAL_FROM_KEY : ScoreNoteEvent.ACCIDENTAL_NATURAL,
                    readBack.get(3).writtenAccidental());
        }
        for (int y = 0; y < H; y++) Arrays.fill(data, y * W, y * W + 145, (byte) 255);
        assertSame(line, read(line, data, CUT));
    }

    private static List<ScoreNoteEvent> ending() {
        var line = new ArrayList<>(notes().subList(0, 36));
        for (int i = 0; i < 3; i++) {
            for (int staff = 0; staff < 2; staff++) {
                var high = line.get(i * 12 + staff * 2);
                line.add(high.withStaffStep(3 - staff * 2)
                        .withPositionInMeasure(high.positionInMeasure() - 10f / W)
                        .withBeamDotsAndStem(1, 0, -1));
            }
        }
        for (int staff = 0; staff < 2; staff++) {
            for (int member : new int[]{0, 3, 7}) {
                line.add(new ScoreNoteEvent(0, .80f, 6 - staff * 2 - member, staff, 2,
                        (75 + staff * 130 + member * 5) / (float) H,
                        false, 0, 1, 0, 0, 1, 0, 0, staff == 0 ? 30 : 18));
            }
        }
        return line;
    }

    @Test public void octaveRunEndsWithAnUnbeamedChord() {
        var result = read(ending(), ink(), CUT);
        var score = new ScorePageInterpretation(BAR, result, 1, List.of(), List.of(), List.of(CUT),
                List.of(), List.of(), List.of(), List.of(), List.of());
        var plan = GrandStaffPulseClock.resolve(score);
        for (int i = 0; i < result.size(); i++) {
            var n = result.get(i);
            assertEquals(i < 36 ? 3 : 1, n.tupletDivisor());
            assertEquals(i < 36 ? (i / 4) / 3.0 : Math.min(3, (i - 36) / 2), plan.get(n).onset(), 1e-6);
            assertEquals(i < 36 ? 1.0 / 3 : 1, plan.get(n).duration(), 1e-6);
        }
    }

    @Test public void incompleteOrMismatchedClosingChordsDoNotProveATripletRun() {
        var line = ending();
        line.set(46, line.get(46).withStaffStep(2));
        assertSame(line, read(line, ink(), CUT));
        line.remove(46);
        assertSame(line, read(line, ink(), CUT));
    }
}
