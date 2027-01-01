// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Independent printed staff geometry and repeated voice evidence for an accepted rest body. */
public class RepeatedInterstaffRestOwnershipTest {
    private static final int WIDTH = 1200, HEIGHT = 500, GAP = 16;
    private static final List<MeasureRegion> BARS = List.of(
            new MeasureRegion(.1f, .45f, .1f, .78f),
            new MeasureRegion(.55f, .9f, .1f, .78f));
    private static final List<SixteenthRestDetector.Staff> STAFFS = List.of(
            new SixteenthRestDetector.Staff(116, 180, GAP, 0, 2),
            new SixteenthRestDetector.Staff(266, 330, GAP, 1, 2));

    private static byte[] rules(boolean incomplete) {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        for (var staff : STAFFS)
            for (int i = 0; i < 5; i++) {
                if (incomplete && staff.index() == 0 && i == 2) continue;
                int y = Math.round(staff.top() + GAP * i);
                Arrays.fill(gray, y * WIDTH + 20, y * WIDTH + WIDTH - 20, (byte) 0);
            }
        return gray;
    }

    private static ScoreRestEvent accepted(int m, float x, int center) {
        return new ScoreRestEvent(m, x, center / (float) HEIGHT, 1.85f * GAP / HEIGHT, 1, 2, .5);
    }

    private static ScoreNoteEvent event(int m, int staff, int step, float x, int y, float duration) {
        return new ScoreNoteEvent(m, x, step, staff, 2, y / (float) HEIGHT,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, duration);
    }

    private static List<ScoreNoteEvent> notes() {
        var out = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < 2; m++) {
            out.add(event(m, 1, 4, .10f, 298, 4));
            out.add(event(m, 1, 5, .14f, 290, 4));
            out.add(event(m, 0, 0, .31f, 180, 1));
            out.add(event(m, 0, 1, .31f, 172, 1));
            out.add(event(m, 1, 3, .41f, 306, 1));
        }
        return out;
    }

    private static SixteenthRestDetector.Detection detection(ScoreRestEvent... rests) {
        var dots = Arrays.stream(rests).map(r -> new SixteenthRestDetector.RestDot(.33f, r.pageY(), r)).toList();
        return new SixteenthRestDetector.Detection(List.of(rests), dots);
    }

    private static SixteenthRestDetector.Detection assign(SixteenthRestDetector.Detection found,
            byte[] gray, List<ScoreNoteEvent> notes) {
        return SixteenthRestDetector.resolveRepeatedInterstaffEighths(found, gray, WIDTH, HEIGHT,
                BARS, STAFFS, notes);
    }

    @Test public void repeatedUpperChordContextAndHeldBassRetainRestGeometryAndDots() {
        var first = accepted(0, .15f, 204);
        var second = accepted(1, .16f, 205);
        var input = detection(first, second);
        var output = assign(input, rules(false), notes());
        assertEquals(2, output.rests().size());
        for (int i = 0; i < 2; i++) {
            var source = input.rests().get(i);
            var rest = output.rests().get(i);
            assertEquals(new ScoreRestEvent(source.measureIndex(), source.positionInMeasure(),
                    source.pageY(), source.pageHeight(), 0, 2, .5), rest);
            assertSame(rest, output.dots().get(i).rest());
            assertEquals(input.dots().get(i).x(), output.dots().get(i).x(), 0);
        }
    }

    @Test public void singletonAndCloserBassPlacementKeepTheirOwners() {
        var singleton = detection(accepted(0, .15f, 204));
        assertSame(singleton, assign(singleton, rules(false), notes()));
        var bassPlacement = detection(accepted(0, .15f, 230), accepted(1, .15f, 230));
        assertSame(bassPlacement, assign(bassPlacement, rules(false), notes()));
    }

    @Test public void movingBassAndMissingUpperChordVetoTheRepeatedReading() {
        var input = detection(accepted(0, .15f, 204), accepted(1, .15f, 204));
        var busy = notes();
        busy.add(event(1, 1, 6, .22f, 282, 1));
        assertSame(input, assign(input, rules(false), busy));
        var incomplete = notes();
        incomplete.removeIf(n -> n.measureIndex() == 1 && n.staffIndex() == 0 && n.staffStep() == 1);
        assertSame(input, assign(input, rules(false), incomplete));
    }

    @Test public void incompletePrintedRulesAndIndependentRestPositionsKeepTheirOwners() {
        var input = detection(accepted(0, .15f, 204), accepted(1, .15f, 204));
        assertSame(input, assign(input, rules(true), notes()));
        var different = detection(accepted(0, .15f, 204), accepted(1, .20f, 205));
        assertSame(different, assign(different, rules(false), notes()));
    }

    @Test public void repeatedRaisedSixteenthsFollowTheShortAttacksInTheCloserStaff() {
        var a = new ScoreRestEvent(0, .36f, 247f / HEIGHT, 42f / HEIGHT, 0, 2, .25);
        var b = new ScoreRestEvent(0, .52f, 255f / HEIGHT, 43f / HEIGHT, 0, 2, .25);
        var first = new ScoreNoteEvent(0, .28f, 10, 1, 2, 246f / HEIGHT,
                false, 1, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
        var second = new ScoreNoteEvent(0, .44f, 9, 1, 2, 254f / HEIGHT,
                false, 1, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
        var found = detection(a, b);
        var attacks = List.of(first, second);
        // Detection merges copies only within a staff. A second crop can
        // already own either body on the destination staff, including its dot.
        for (var r : List.of(a, b)) {
            var copy = new ScoreRestEvent(0, r.positionInMeasure() + (r == a ? -.01f : .01f),
                    r.pageY() + 1f / HEIGHT, r.pageHeight(), 1, 2, .25);
            var conflict = r == a ? detection(copy, a, b) : detection(a, b, copy);
            assertSame(conflict, SixteenthRestDetector.raisedSixteenths(conflict,
                    rules(false), WIDTH, HEIGHT, BARS, STAFFS, attacks));
        }
        var moved = SixteenthRestDetector.raisedSixteenths(found, rules(false), WIDTH, HEIGHT, BARS, STAFFS, attacks);
        assertEquals(2, moved.rests().size());
        for (int i = 0; i < 2; i++) {
            assertEquals(1, moved.rests().get(i).staffIndex());
            assertEquals(moved.rests().get(i), moved.dots().get(i).rest());
        }
        assertSame(found, SixteenthRestDetector.raisedSixteenths(found, rules(true), WIDTH, HEIGHT,
                BARS, STAFFS, attacks));
        assertSame(found, SixteenthRestDetector.raisedSixteenths(found, rules(false), WIDTH, HEIGHT,
                BARS, STAFFS, List.of(first)));
        assertSame(found, SixteenthRestDetector.raisedSixteenths(found, rules(false), WIDTH, HEIGHT,
                BARS, STAFFS, List.of(first, second, event(0, 0, -3, .45f, 226, 1))));
    }
}
