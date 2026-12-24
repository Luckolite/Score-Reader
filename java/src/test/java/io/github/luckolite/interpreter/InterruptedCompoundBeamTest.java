// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class InterruptedCompoundBeamTest {
    private static final int W = 320, H = 500;
    private final byte[] ink = new byte[W * H];
    private final List<PlayingTechniqueDetector.Staff> lines = new ArrayList<>();

    public InterruptedCompoundBeamTest() {
        Arrays.fill(ink, (byte) 255);
        for (int i = 0; i < 4; i++) {
            int top = 62 + i * 110;
            lines.add(new PlayingTechniqueDetector.Staff(top, top + 48, 12, i, 4));
            if (i > 0) block(53, 78 + i * 110, 59, 82 + i * 110);
        }
        block(34, 78, 46, 83);
        block(45, 40, 48, 81);
        block(44, 38, 169, 46);
        block(121, 66, 126, 81);
        block(153, 49, 162, 54);
    }

    private void block(int x, int y, int end, int bottom) {
        for (int j = y; j <= bottom; j++) Arrays.fill(ink, j * W + x, j * W + end, (byte) 0);
    }

    private ScoreNoteEvent note(int staff, int x, int flags, int dots) {
        return new ScoreNoteEvent(0, x / (float) W, 5, staff, 4, (80 + staff * 110f) / H, false,
                dots, flags, 2, flags == 0 ? 1 : 0).withStemDirection(1);
    }

    private ScorePageInterpretation score(boolean chord) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int s = 1; s < 4; s++) notes.add(note(s, 40, 0, 0));
        notes.add(note(0, 86, 1, 0));
        notes.add(note(0, 160, 2, 0));
        if (chord) notes.add(new ScoreNoteEvent(0, .5f, 7, 0, 4, 68f / H, false, 0, 2, 2, 0));
        notes.add(note(0, 190, 0, 1));
        for (int s = 1; s < 4; s++) notes.add(note(s, 190, 0, 0));
        for (int s = 1; s < 4; s++) notes.add(note(s, 277, 1, 0));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
    }

    private ScorePageInterpretation read(ScorePageInterpretation s) {
        return InterruptedCompoundBeam.apply(s, ink, W, H, lines);
    }

    @Test public void repeatRequiresBothDotsAnUprightAndAnIndependentAttack() {
        Arrays.fill(ink, (byte) 255);
        var line = lines.get(2);
        var contact = note(2, 6, 2, 0).withStemDirection(-1);
        var attack = note(2, 44, 0, 0);
        block(20, 282, 23, 330);
        block(30, 298, 35, 302);
        assertFalse(InterruptedCompoundBeam.repeatContact(ink, W, H, line, 20, W, contact, attack));
        block(30, 310, 35, 314);
        assertTrue(InterruptedCompoundBeam.repeatContact(ink, W, H, line, 20, W, contact, attack));
        assertFalse(InterruptedCompoundBeam.repeatContact(ink, W, H, line, 20, W, contact, note(2, 20, 0, 0)));
        assertFalse(InterruptedCompoundBeam.repeatContact(ink, W, H, line, 20, W, note(2, 6, 2, 0), attack));
        block(30, 288, 35, 300);
        assertFalse(InterruptedCompoundBeam.repeatContact(ink, W, H, line, 20, W, contact, attack));
    }

    @Test public void lowLoopRequiresAClosedCounterAndAbsentLedger() {
        block(50, 450, 54, 468);
        block(51, 450, 64, 452);
        block(51, 461, 64, 463);
        assertFalse(InterruptedCompoundBeam.lowLoop(ink, W, H, 50, 468, 440, 12));
        block(62, 450, 65, 463);
        assertTrue(InterruptedCompoundBeam.lowLoop(ink, W, H, 50, 468, 440, 12));
        block(38, 451, 61, 453);
        assertFalse(InterruptedCompoundBeam.lowLoop(ink, W, H, 50, 468, 440, 12));
    }

    @Test public void visibleShaftAndDotsCloseBothPulses() {
        var result = read(score(false));
        assertEquals(13, result.notes().size());
        assertEquals(1, result.rests().size());
        assertEquals(.25, result.rests().get(0).durationBeats(), 0);
        assertEquals(13, result.clockContextSource().noteCount());
        assertEquals(1, result.clockContextSource().restCount());
        for (int s = 0; s < 4; s++) {
            double duration = s == 0 ? .25 : 0;
            for (var n : result.notes()) if (n.staffIndex() == s) duration += ScoreNoteTiming.writtenDurationBeats(n);
            assertEquals(3, duration, 0);
        }
        assertSame(result, read(result));
    }

    @Test public void absentShaftPreventsInsertedAttack() {
        Arrays.fill(ink, W * 48, W * 74, (byte) 255);
        var page = score(false);
        assertSame(page, read(page));
    }

    @Test public void missingDotPreventsBorrowedDuration() {
        Arrays.fill(ink, W * 180, W * 200, (byte) 255);
        var page = score(false);
        assertSame(page, read(page));
    }

    @Test public void chordMemberBelowBeamIsPreserved() {
        var page = score(true);
        assertSame(page, read(page));
    }

    @Test public void lonePartRequiresBothDotAndHook() {
        var notes = List.of(note(0, 40, 1, 0), note(0, 86, 2, 0), note(0, 160, 1, 0), note(0, 190, 0, 0));
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
        assertSame(page, read(page));
        block(203, 78, 209, 82);
        var result = read(page);
        assertEquals(1, result.notes().get(1).beamCount());
        assertEquals(2, result.notes().get(2).beamCount());
        assertEquals(1, result.notes().get(3).augmentationDots());
        assertEquals(1, result.rests().size());
        Arrays.fill(ink, 49 * W, 55 * W, (byte) 255);
        assertSame(page, read(page));
    }

    @Test public void terminalQuarterRequiresBothPrintedDotAndBareStem() {
        var notes = new ArrayList<>(score(false).notes());
        notes.set(3, note(0, 86, 1, 1));
        notes.set(5, note(0, 190, 1, 0));
        var page = new ScorePageInterpretation(score(false).measures(), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
        assertSame(page, read(page));
        block(203, 78, 209, 82);
        assertSame(page, read(page));
        block(195, 40, 197, 81);
        var repaired = read(page);
        assertEquals(13, repaired.notes().size());
        for (var n : repaired.notes()) if (n.staffIndex() == 0) {
            assertEquals(n.positionInMeasure() > .55f ? 1 : 0, n.augmentationDots());
        }
        block(199, 42, 205, 65);
        assertSame(page, read(page));
    }

    @Test public void printedRestIsReusedAndFirstTieIsPreserved() {
        block(203, 78, 209, 82);
        var notes = List.of(note(0, 40, 1, 0).withBoundaryTies(2),
                note(0, 86, 2, 0).withFollowingRest(.25f), note(0, 160, 2, 0), note(0, 190, 0, 0));
        var rest = new ScoreRestEvent(0, .39f, .15f, .05f, 0, 4, .25);
        var page = new ScorePageInterpretation(score(false).measures(), notes)
                .withRests(List.of(rest)).withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
        var result = read(page);
        assertEquals(1, result.notes().get(1).beamCount());
        assertEquals(2, result.notes().get(0).boundaryTies());
        assertEquals(List.of(rest), result.rests());
        assertSame(result, read(result));
        var conflict = page.withRests(List.of(rest,rest));
        assertSame(conflict, read(conflict));
    }

    @Test public void onlyTheUnownedBeamTipIsRemoved() {
        block(203, 78, 209, 82);
        var tip = new ScoreNoteEvent(0, 165f/W, 11, 0, 4, 44f/H, false, 0, 2, 2, 0);
        var notes = new ArrayList<>(List.of(note(0, 40, 1, 0), note(0, 86, 1, 0),
                note(0, 160, 1, 0), note(0, 190, 0, 0), tip));
        var page = new ScorePageInterpretation(score(false).measures(), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
        assertEquals(4,read(page).notes().size());
        notes.set(4,tip.withBoundaryTies(2));
        var tied = new ScorePageInterpretation(score(false).measures(), notes)
                .withMeterChanges(page.meterChanges());
        assertSame(tied, read(tied));
    }

    @Test public void verticalFlatStrokeProtectsAlteredNotes() {
        var notes = new ArrayList<>(score(false).notes());
        notes.set(4, notes.get(4).withWrittenAccidental(-1));
        notes.set(5, notes.get(5).withWrittenAccidental(-1));
        var page = new ScorePageInterpretation(score(false).measures(), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
        assertSame(page, read(page));
        block(125, 90, 129, 94);
        assertEquals(13, read(page).notes().size());
        block(142, 54, 145, 80);
        assertSame(page, read(page));
    }

    private ScorePageInterpretation restPair(boolean secondHook, boolean dotted) {
        Arrays.fill(ink, (byte)255);
        if (dotted) block(44, 78, 48, 82);
        for (int x : new int[]{200, 261}) {
            if (x == 261 && !secondHook) break;
            block(x-6, 74, x-3, 79);
            block(x+3, 74, x+6, 79);
            block(x-4, 79, x+4, 81);
            block(x-2, 81, x+2, 94);
        }
        var notes = List.of(note(0, 32, 1, 0), note(1, 90, 0, 0), note(0, 133, 1, 0),
                new ScoreNoteEvent(0, 261f/W, 6, 0, 4, 74f/H, false, 0, 1, 2, 0));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
    }

    @Test public void twoPrintedHooksCloseTheDottedPulse() {
        var result = read(restPair(true, true));
        assertEquals(3, result.notes().size());
        assertEquals(1, result.notes().get(0).augmentationDots());
        assertEquals(0, result.notes().get(0).beamCount());
        assertEquals(2, result.rests().size());
        for (var r : result.rests()) assertEquals(.5, r.durationBeats(), 0);
        assertSame(result, read(result));
    }

    @Test public void preservesUnconfirmedTail() {
        var single = restPair(false, true);
        assertSame(single, read(single));
        var plain = restPair(true, false);
        assertSame(plain, read(plain));
    }

    @Test public void recordsOnlyOpticallyConfirmedUpstem() {
        var notes = new ArrayList<>(score(false).notes());
        notes.set(notes.size()-1, note(3, 277, 1, 0).withStemDirection(0));
        var page = new ScorePageInterpretation(score(false).measures(), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
        assertSame(page, read(page));
        block(282, 378, 285, 408);
        var result = read(page);
        assertEquals(1, result.notes().get(result.notes().size()-1).stemDirection());
    }

    @Test public void isolatedPairRequiresAnUnflaggedShaftAndBothRests() {
        restPair(false, true);
        var other = new ScoreNoteEvent(1, .1f, 5, 1, 4, 190f/H, false, 0, 0, 2, 1);
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1),
                new MeasureRegion(0, 1, 0, 1)), List.of(note(0, 32, 1, 0), note(0, 133, 1, 0),
                other, other.withPositionInMeasure(.5f))).withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
        block(38, 40, 40, 76);
        assertSame(page, read(page));
        block(239, 74, 242, 79);
        block(248, 74, 251, 79);
        block(241, 79, 249, 81);
        block(243, 81, 247, 94);
        var result = read(page);
        assertEquals(1, result.notes().get(0).augmentationDots());
        assertEquals(0, result.notes().get(0).beamCount());
        Arrays.fill(ink, 40 * W, 73 * W, (byte)255);
        assertSame(page, read(page));
    }

    private ScorePageInterpretation partialPair(boolean splitFlag, int restX) {
        restPair(false, true);
        block(38, 40, 40, 76);
        block(239, 74, 242, 79);
        block(248, 74, 251, 79);
        block(241, 79, 249, 81);
        block(243, 81, 247, 94);
        var a = note(0, 32, splitFlag ? 0 : 1, splitFlag ? 0 : 1);
        var b = note(0, 133, splitFlag ? 2 : 1, 0).withFollowingRest(.5f);
        var other = new ScoreNoteEvent(1, .1f, 5, 1, 4, 190f/H, false, 0, 0, 2, 1);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1),
                new MeasureRegion(0, 1, 0, 1)), List.of(a, b, other, other.withPositionInMeasure(.5f)))
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)))
                .withRests(List.of(new ScoreRestEvent(0, restX/(float)W, 80f/H, 20f/H, 0, 4, .5)));
    }

    @Test public void aRetainedRestMustAlignWithOneOfTwoHooks() {
        var page = partialPair(false, 244);
        var result = read(page);
        assertEquals(0, result.notes().get(0).beamCount());
        assertEquals(page.rests(), result.rests());
        assertSame(result, read(result));
        var shifted = partialPair(false, 283);
        assertSame(shifted, read(shifted));
        partialPair(false, 244);
        for (int y = 74; y <= 94; y++) Arrays.fill(ink, y * W + 238, y * W + 255, (byte)255);
        assertSame(page, read(page));
    }

    @Test public void aSecondFlagNeedsAnUnbrokenReturnChannelToBeRejected() {
        var page = partialPair(true, 244);
        assertSame(page, read(page));
        block(138, 43, 141, 76);
        block(149, 56, 153, 66);
        for (int i = 0; i < 9; i++) block(140+i, 46+i, 144+i, 49+i);
        var fixed = read(page);
        assertEquals(1, fixed.notes().get(0).augmentationDots());
        assertEquals(1, fixed.notes().get(1).beamCount());
        block(140, 59, 152, 64);
        assertSame(page, read(page));
    }

    @Test public void crossingStaffLineCannotSupplyAnOpeningHook() {
        var prior = score(false);
        var notes = new ArrayList<>(prior.notes());
        notes.add(0,note(0,40,2,0));
        var page = new ScorePageInterpretation(prior.measures(),notes).withMeterChanges(prior.meterChanges());
        assertEquals(page,read(page));
        block(20,51,80,51);
        var fixed = read(page);
        assertEquals(1,fixed.rests().size());
        assertEquals(1,fixed.notes().get(0).beamCount());
        assertEquals(2,fixed.notes().get(5).beamCount());
        block(46,47,60,54);
        assertEquals(page,read(page));
    }

    @Test public void soloCarriedFlatNeedsRestTailAndOpenSpaceAbove() {
        block(203, 78, 209, 82);
        var notes = List.of(note(0, 40, 1, 0), note(0, 86, 1, 0),
                note(0, 160, 1, 0).withWrittenAccidental(-1),
                note(0, 190, 0, 1).withWrittenAccidental(-1));
        var page = new ScorePageInterpretation(score(false).measures(), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
        assertSame(page, read(page));
        block(125, 90, 129, 94);
        var fixed = read(page);
        assertEquals(1, fixed.rests().size());
        assertEquals(2, fixed.notes().get(2).beamCount());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, fixed.notes().get(2).writtenAccidental());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, fixed.notes().get(3).writtenAccidental());
        block(142, 54, 145, 80);
        assertSame(page, read(page));
    }

    @Test public void onlyARuleWithSeparateBeamAliasCanExplainAnExtraFlag() {
        var notes = new ArrayList<>(score(false).notes());
        notes.set(4, note(0, 160, 3, 0));
        var page = new ScorePageInterpretation(score(false).measures(), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
        block(130, 61, 182, 63);
        assertSame(page, read(page));
        notes.add(new ScoreNoteEvent(0, 165f/W, 11, 0, 4, 44f/H, false, 0, 2, 2, 0));
        var duplicate = new ScorePageInterpretation(page.measures(), notes)
                .withMeterChanges(page.meterChanges());
        var fixed = read(duplicate);
        assertEquals(1, fixed.rests().size());
        assertEquals(13, fixed.notes().size());
        // A real short beam on the same row is thicker than the rule beyond the shaft.
        block(151, 60, 166, 65);
        assertSame(duplicate, read(duplicate));
        block(151, 56, 166, 65);
        assertSame(duplicate, read(duplicate));
    }

    @Test public void onlyAJoinedTipWithTwoOpeningArmsIsAnEdgeWedge() {
        var line = lines.get(3);
        var tip = new ScoreNoteEvent(0, 290f/W, -4, 3, 4, 465f/H, false, 0, 0, 2, 1);
        block(272, 464, 291, 466);
        block(297, 459, 309, 462);
        assertFalse(InterruptedCompoundBeam.terminalWedge(ink, W, H, line, 310, 290, tip));
        block(297, 468, 309, 471);
        assertTrue(InterruptedCompoundBeam.terminalWedge(ink, W, H, line, 310, 290, tip));
        assertFalse(InterruptedCompoundBeam.terminalWedge(ink, W, H, line, 325, 290, tip));
        assertFalse(InterruptedCompoundBeam.terminalWedge(ink, W, H, line, 310, 290, tip.withStemDirection(1)));
        block(297, 463, 309, 467);
        assertFalse(InterruptedCompoundBeam.terminalWedge(ink, W, H, line, 310, 290, tip));
    }
}
