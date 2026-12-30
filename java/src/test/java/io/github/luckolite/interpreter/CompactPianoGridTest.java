// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class CompactPianoGridTest {
    private static ScoreNoteEvent note(int m, int hand, int slot, int slots, int beams) {
        return new ScoreNoteEvent(m, (slot + .5f) / slots, hand + slot % 5, hand, 2,
                .1f + .45f * (m / 2) + .15f * hand, false, 0, beams, 2, 0, 1, 0, 0,
                hand == 0 ? 30 : 18, false, 0, false, 0, 0, 1, hand == 0 ? -1 : 1,
                ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private static ScorePageInterpretation page(int beats, int pairs) {
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        int slots = 2 * beats;
        for (int m = 0; m < 4; m++) {
            float x = (m % 2) * .5f, y = (m / 2) * .5f;
            bars.add(new MeasureRegion(x, x + .45f, y, y + .4f));
            for (int i = 0; i < beats; i++) notes.add(note(m, 1, i, beats, 1));
            if (m >= pairs) continue;
            rests.add(new ScoreRestEvent(m, .02f, .1f + y, .04f, 0, 2, .25));
            for (int i = 1; i < slots-2; i++) notes.add(note(m, 0, i, slots, i % 4 == 0 ? 1 : 2));
            rests.add(new ScoreRestEvent(m, .96f, .1f + y, .04f, 0, 2, .5));
        }
        return new ScorePageInterpretation(bars, notes, 0, List.of(), List.of(), List.of(), rests);
    }

    @Test public void printedRestsAndIndependentRunsConfirmTheRepeatedShortMeter() {
        for (int beats : new int[]{5, 7, 9, 11}) {
            var input = page(beats, 2);
            var score = beats == 5 ? input.withMeterChanges(List.of(new ScoreMeterChange(0, beats, 8))) : GrandStaffPulseClock.reconcile(input, 0, null);
            assertEquals(List.of(new ScoreMeterChange(0, beats, 8)), score.meterChanges());
            var placements = GrandStaffPulseClock.resolve(score);
            for (var n : score.notes()) {
                var placement = placements.get(n);
                assertNotNull(placement);
                double duration = n.staffIndex() == 0 ? .25 : .5;
                assertEquals(duration, placement.duration(), 0);
                assertEquals(n.positionInMeasure() * beats * .5 - duration * .5, placement.onset(), .0001);
            }
        }
    }

    @Test public void onePartnerOrPreviouslyEstablishedTimeCannotSetANewMeter() {
        assertTrue(GrandStaffPulseClock.reconcile(page(7, 1), 0, null).meterChanges().isEmpty());
        var p = page(7, 3);
        assertSame(p, GrandStaffPulseClock.reconcile(p, 1, null));
        var printed = p.withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
        assertSame(printed, GrandStaffPulseClock.reconcile(printed, 0, null));
    }

    @Test public void distantHeadRequiresBothALabelledShaftAndSuccessivePrintedRules() throws Exception {
        int w = 180, h = 220;
        var staff = new OmrScoreInterpreter.Staff(104, 168, 16);
        staff.count = 2;
        var c = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = c.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var head = ctor.newInstance(190, 84, 96, 39, 55, 90f, 48f);
        var step = OmrScoreInterpreter.class.getDeclaredMethod("compactLedgerStep", c,
                OmrScoreInterpreter.Staff.class, byte[].class, byte[].class, byte[].class, int.class, int.class);
        step.setAccessible(true);
        byte[] ink = new byte[w*h], labels = new byte[w*h];
        Arrays.fill(ink, (byte) 245);
        for (int y = 48; y <= 104; y++) ink[y*w + 86] = 0;
        for (int y = 48; y < 104; y += 14) Arrays.fill(ink, y*w+79, y*w+102, (byte) 0);
        assertEquals(0, step.invoke(null, head, staff, labels, ink, ink.clone(), w, h));
        for (int y = 48; y <= 104; y++) labels[y*w + 86] = OmrMeasurePostProcessor.STEM_OR_REST;
        assertEquals(16, step.invoke(null, head, staff, labels, ink, ink.clone(), w, h));
        Arrays.fill(ink, 76*w+79, 76*w+102, (byte) 245);
        assertEquals(0, step.invoke(null, head, staff, labels, ink, ink.clone(), w, h));
    }

    @Test public void smallOvalNeedsBothTheOppositeSecondAndTheFurtherChordMember() throws Exception {
        var staff = new OmrScoreInterpreter.Staff(140, 204, 16);
        staff.count = 2;
        var c = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = c.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var small = ctor.newInstance(100, 73, 85, 98, 110, 79f, 104f);
        var second = ctor.newInstance(160, 82, 96, 106, 120, 89f, 113f);
        var chord = ctor.newInstance(160, 82, 96, 65, 79, 89f, 72f);
        var member = OmrScoreInterpreter.class.getDeclaredMethod("displacedLedgerMember",
                c, OmrScoreInterpreter.Staff.class, List.class);
        member.setAccessible(true);
        assertEquals(true, member.invoke(null, small, staff, List.of(small, second, chord)));
        assertEquals(false, member.invoke(null, small, staff, List.of(small, second)));
        assertEquals(false, member.invoke(null, small, staff, List.of(small, chord)));
    }
}
