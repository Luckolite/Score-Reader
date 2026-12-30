// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class DenseProvenFlagsTest {
    private static final int WIDTH=760, HEIGHT=220, Y=110;
    private final byte[] ink=new byte[WIDTH*HEIGHT];
    private final List<PlayingTechniqueDetector.Staff> staff =
            List.of(new PlayingTechniqueDetector.Staff(90,130,10,0,1));

    private ScorePageInterpretation page(int opposingColumn) {
        Arrays.fill(ink,(byte)255);
        var notes=new ArrayList<ScoreNoteEvent>();
        for (int i=0;i<16;i++) {
            int x=48+44*i;
            int sign=i==opposingColumn ? -1 : 1;
            notes.add(new ScoreNoteEvent(0,x/(float)WIDTH,4,0,1,Y/(float)HEIGHT,
                    false,0,1,2,0).withStemDirection(sign));
            int shaft=x+5*sign;
            for (int y=0;y<=35;y++) ink[(Y-sign*y)*WIDTH+shaft]=0;
            for (int col=1;col<=9;col++)
                for (int offset : new int[]{2,3,4,10,11,12})
                    ink[(Y-sign*(35-col-offset))*WIDTH+shaft+col]=0;
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,4,4)));
    }

    private ScorePageInterpretation repair(ScorePageInterpretation page, byte[] source) {
        return DenseFlagClosure.apply(page,ink,source,WIDTH,HEIGHT,staff);
    }

    @Test public void completeLaneRetainsOwnersAndFindsMissingSecondHooks() {
        var before=page(-1);
        var after=repair(before,ink.clone());
        assertTrue(after.notes().stream().allMatch(note -> note.beamCount()==2));
        assertEquals(before.measures(),after.measures());
        assertEquals(before.clockContextSource(),after.clockContextSource());
        assertSame(after,repair(after,ink.clone()));
    }

    @Test public void alternateVoiceAndUnverifiedPrintCannotCloseTheSameLane() {
        var before=page(3);
        assertSame(before,repair(before,ink.clone()));
        before=page(-1);
        var missing=ink.clone();
        Arrays.fill(missing,(byte)255);
        assertSame(before,repair(before,missing));
    }

    @Test public void printedRestAndNonClosingCountPreventRecovery() {
        var before=page(-1).withRests(List.of(new ScoreRestEvent(0,.48f,.5f,.03f,0,1,.25)));
        assertSame(before,repair(before,ink.clone()));
        before=page(-1).withMeterChanges(List.of(new ScoreMeterChange(0,5,4)));
        assertSame(before,repair(before,ink.clone()));
    }

    private ScoreClockContextSource.PrintedValue observation(int owner, float duration, int beams, int selected) {
        return new ScoreClockContextSource.PrintedValue(
                owner,0,0,1,ScoreClockContextSource.ValueKind.BEAMED,duration,0,beams,
                ScoreClockContextSource.ValueRoute.BEAM_INPUT,"",0,selected,selected,0,0,
                "","",ScoreClockContextSource.Model.NONE,ScoreClockContextSource.Status.OBSERVATION);
    }

    private ScorePageInterpretation contextual(
            ScorePageInterpretation page, ScoreClockContextSource.PrintedValue... values) {
        var context=page.clockContextSource();
        return page.withClockContextSource(new ScoreClockContextSource(context.origin(),
                context.noteCount(),context.measureCount(),context.restCount(),List.of(),List.of(),
                List.of(),List.of(values),List.of(),List.of(),List.of(),List.of(),List.of()));
    }

    @Test public void unselectedObservationsStayAvailableAndSelectedFactsAreProtected() {
        var bare=page(-1);
        var notes=new ArrayList<>(bare.notes());
        notes.set(0,notes.get(0).withBeamAndStem(2,1));
        var read=bare.withNotes(notes,java.util.stream.IntStream.range(0,notes.size()).boxed().toList());
        var retained=observation(0,.25f,2,0);
        var superseded=observation(1,.5f,1,0);
        var input=contextual(read,retained,superseded);
        var after=repair(input,ink.clone());
        assertEquals(2,after.notes().get(1).beamCount());
        assertEquals(List.of(retained,superseded),after.clockContextSource().printedValues());
        var protectedInput=contextual(read,retained,observation(1,.5f,1,1));
        assertSame(protectedInput,repair(protectedInput,ink.clone()));
    }
    @Test public void genuineBeamAndPickupEvidenceHavePriority() {
        var before=page(-1).withOpeningPickup(true);
        assertSame(before,repair(before,ink.clone()));
        var first=new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0,0)));
        var second=new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0,1)));
        var group=new ScoreBeamSource.Group("source-beam",List.of(first,second),List.of(1),List.of());
        var beamed=page(-1).withBeamSource(ScoreBeamSource.capture(0,16,List.of(group),List.of()));
        assertSame(beamed,repair(beamed,ink.clone()));
    }

    private static final int RETURN_X = 48 + 5 * 36;
    private final List<PlayingTechniqueDetector.Staff> small =
            List.of(new PlayingTechniqueDetector.Staff(Y - 16, Y + 16, 8, 0, 1));

    private ScorePageInterpretation shortLane(int direction, boolean apparentDot) {
        Arrays.fill(ink, (byte)255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 18; i++) {
            int x = 48 + i * 36;
            int dots = i == 5 && apparentDot ? 1 : 0;
            notes.add(new ScoreNoteEvent(0, x / (float) WIDTH, 4, 0, 1, Y / (float) HEIGHT,
                    false, dots, 1, 2, 0).withStemDirection(i == 3 ? 0 : direction));
            int shaft = x + 4 * direction;
            for (int j = 0; j <= 32; j++) ink[(Y - direction * j) * WIDTH + shaft] = 0;
            for (int c = 1; c <= 7; c++) {
                for (int offset : new int[]{2, 8, 15}) {
                    if (offset == 15 && i % 3 == 2) continue;
                    ink[(Y - direction * (32 - c - offset)) * WIDTH + shaft + c] = 0;
                }
            }
        }
        if (apparentDot) {
            for (int k = 2; k <= 16; k++)
                ink[(Y - k) * WIDTH + RETURN_X + 12] = (byte)165;
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
    }

    private ScorePageInterpretation restore(ScorePageInterpretation page, byte[] raw) {
        return DenseFlagClosure.apply(page, ink, raw, WIDTH, HEIGHT, small);
    }

    @Test public void singleUnlabelledStemNeedsTwoRastersAndNoOpposingShaft() {
        for (int direction : new int[]{-1, 1}) {
            var before = shortLane(direction, false);
            var after = restore(before, ink.clone());
            for (int i = 0; i < 18; i++) {
                assertEquals(direction, after.notes().get(i).stemDirection());
                assertEquals(i % 3 == 2 ? 2 : 3, after.notes().get(i).beamCount());
            }
            int x = 48 + 3 * 36;
            byte[] conflict = ink.clone();
            byte[] missing = ink.clone();
            for (int k = 0; k <= 32; k++) {
                conflict[(Y + direction * k) * WIDTH + x - 4 * direction] = 0;
                missing[(Y - direction * k) * WIDTH + x + 4 * direction] = (byte)255;
            }
            assertSame(before, restore(before, conflict));
            assertSame(before, restore(before, missing));
        }
    }

    @Test public void onlyContinuousPaleReturnCanRemoveExtraDot() {
        var before = shortLane(1, true);
        assertEquals(1, before.notes().get(5).augmentationDots());
        assertEquals(0, restore(before, ink.clone()).notes().get(5).augmentationDots());
        var gap = ink.clone();
        gap[(Y - 5) * WIDTH + RETURN_X + 12] = (byte)255;
        assertSame(before, restore(before, gap));
        for (int tone : new int[]{0, 150}) {
            var separate = ink.clone();
            for (int k = 0; k < 2; k++) for (int m = 0; m < 2; m++)
                separate[(Y - 3 + k) * WIDTH + RETURN_X + 16 + m] = (byte)tone;
            assertSame(before, restore(before, separate));
        }
    }

    private ScorePageInterpretation fadedLane(int sign, boolean split, int offset, boolean extra) {
        Arrays.fill(ink, (byte)255);
        var notes = new ArrayList<ScoreNoteEvent>();
        int x = 60;
        for (int i = 0; i < 18; i++) {
            notes.add(new ScoreNoteEvent(0, x / (float)WIDTH, 4, 0, 2, Y / (float)HEIGHT,
                    false, 0, 1, 2, 0).withStemDirection(sign));
            int shaft = x + 4 * sign;
            for (int j = 0; j <= 32; j++) ink[(Y - sign * j) * WIDTH + shaft] = 0;
            for (int c = 1; c <= 7; c++) {
                for (int dy : new int[]{2, 8, 15}) {
                    if (dy == 15 && i % 3 == 2) continue;
                    ink[(Y - sign * (32 - c - dy)) * WIDTH + shaft + c] = 0;
                }
                if (i == 3) ink[(Y - sign * (32 - c - 12)) * WIDTH + shaft + c] = (byte)130;
            }
            if (split && i == 5) {
                for (int dx : new int[]{0, 60 + offset, 120}) {
                    notes.add(new ScoreNoteEvent(0, (x + dx) / (float)WIDTH, 4, 1, 2, .85f,
                            false, 0, 3, 2, 0).withStemDirection(-sign));
                }
                if (extra) notes.add(notes.get(notes.size() - 2));
                x += 120;
            } else x += i % 3 == 2 ? 39 : 28;
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
    }

    private ScorePageInterpretation readFaded(ScorePageInterpretation page, byte[] source) {
        return DenseFlagClosure.apply(page, ink, source, WIDTH, HEIGHT,
                List.of(new PlayingTechniqueDetector.Staff(Y - 16, Y + 16, 8, 0, 2)));
    }

    @Test public void faintChannelNeedsTwoSeparateThirdReturnsAndAnOpenEdge() {
        for (int sign : new int[]{1, -1}) {
            var before = fadedLane(sign, false, 0, false);
            assertEquals(3, readFaded(before, ink.clone()).notes().get(3).beamCount());
            byte[] covered = ink.clone();
            byte[] missing = ink.clone();
            int shaft = 60 + 28 + 28 + 39 + 4 * sign;
            for (int c = 1; c <= 7; c++) {
                int row = (Y - sign * (32 - c - 15)) * WIDTH;
                covered[row + shaft + 11] = 0;
                missing[row + shaft + c] = (byte)255;
            }
            assertSame(before, readFaded(before, covered));
            assertSame(before, readFaded(before, missing));
        }
    }

    @Test public void registrationRequiresAUniqueCenteredOppositeAttack() {
        var aligned = fadedLane(-1, true, 0, false);
        assertEquals(3, readFaded(aligned, ink.clone()).notes().get(3).beamCount());
        var shifted = fadedLane(-1, true, 6, false);
        assertSame(shifted, readFaded(shifted, ink.clone()));
        var doubled = fadedLane(-1, true, 0, true);
        assertSame(doubled, readFaded(doubled, ink.clone()));
    }

    @Test public void onlyAnOverfullDetachedLaneWithPrintedMeterRequestsDetail() {
        var overfull = page(-1);
        assertTrue(DenseFlagClosure.needsDetail(overfull));
        assertFalse(DenseFlagClosure.needsDetail(repair(overfull, ink.clone())));
        assertFalse(DenseFlagClosure.needsDetail(overfull.withMeterChanges(List.of())));
        assertFalse(DenseFlagClosure.needsDetail(overfull.withOpeningPickup(true)));
        assertFalse(DenseFlagClosure.needsDetail(page(3)));
        assertFalse(DenseFlagClosure.needsDetail(overfull.withRests(
                List.of(new ScoreRestEvent(0, .48f, .5f, .03f, 0, 1, .25)))));
    }

    private ScorePageInterpretation opposed(boolean shared, boolean secondFlag, boolean repeatPitch) {
        Arrays.fill(ink,(byte)255);
        var notes = new ArrayList<ScoreNoteEvent>();
        int[] signs = {-1, 0, 1, 0, 1, -1};
        for (int i = 0; i < signs.length; i++) {
            int x = 60 + 120 * i;
            int y = Y + (i == 2 && !repeatPitch ? 5 : 0);
            notes.add(new ScoreNoteEvent(0, x / (float) WIDTH, y == Y ? 4 : 3, 0, 3, y / (float) HEIGHT,
                    false, 0, i == 2 ? 2 : 1, 2, 0).withStemDirection(signs[i]));
            for (int sign : new int[] {-1, 1}) {
                if (signs[i] != sign && (signs[i] != 0 || sign == -1 && !shared)) continue;
                int shaft = x + 5 * sign;
                for (int d = 0; d <= 35; d++) ink[(y - sign * d) * WIDTH + shaft] = 0;
                for (int col = 1; col <= 9; col++)
                    for (int d : new int[] {2, 3, 4, 10, 11, 12})
                        if (d < 10 || sign == 1 && (i != 4 || secondFlag))
                            ink[(y - sign * (35 - col - d)) * WIDTH + shaft + col] = 0;
            }
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
    }

    private ScorePageInterpretation recoverOpposed(ScorePageInterpretation page, byte[] raw) {
        var staves = List.of(new PlayingTechniqueDetector.Staff(90, 130, 10, 0, 3));
        return DottedFlagClosure.compactFlags(page, ink, raw, WIDTH, HEIGHT, staves);
    }

    @Test public void opposedUnisonsRetainTheShorterMovingValue() {
        var page = opposed(true, true, true);
        var result = recoverOpposed(page, ink.clone());
        assertEquals(List.of(1, 2, 2, 2, 2, 1), result.notes().stream().map(ScoreNoteEvent::beamCount).toList());
        assertEquals(page.notes().stream().map(ScoreNoteEvent::stemDirection).toList(),
                result.notes().stream().map(ScoreNoteEvent::stemDirection).toList());
        assertSame(result, recoverOpposed(result, ink.clone()));
    }

    @Test public void noChangeWithoutBothDirectionsAndTwoPrintedHooks() {
        for (int missing = 0; missing < 3; missing++) {
            var page = opposed(missing != 0, missing != 1, missing != 2);
            assertSame(page, recoverOpposed(page, ink.clone()));
        }
        var page = opposed(true, true, true);
        byte[] raw = ink.clone();
        Arrays.fill(raw, (byte) 255);
        assertSame(page, recoverOpposed(page, raw));
        var longer = page.withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
        assertSame(longer, recoverOpposed(longer, ink.clone()));
    }
}
