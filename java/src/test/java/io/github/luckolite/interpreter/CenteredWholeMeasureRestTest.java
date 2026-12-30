// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;

import org.junit.Test;
import static org.junit.Assert.*;

public final class CenteredWholeMeasureRestTest {
    private static final int WIDTH = 600, HEIGHT = 360;
    private static final int TOP = 80, GAP = 16, BOTTOM = TOP + 4 * GAP;
    private static final int OPEN = 88, CLOSE = 470, CENTER = (OPEN + CLOSE) / 2;
    private static final MeasureRegion BAR = new MeasureRegion(
            OPEN / (float) WIDTH, CLOSE / (float) WIDTH, .1f, .9f, 0);
    private static final PlayingTechniqueDetector.Staff UPPER =
            new PlayingTechniqueDetector.Staff(TOP, BOTTOM, GAP, 0, 2);
    private static final ScoreNoteEvent ALIAS = new ScoreNoteEvent(
            0, .5f, 5, 0, 2, (TOP + GAP + 5f) / HEIGHT, false, 0, 0);
    private static final ScoreNoteEvent LOWER = new ScoreNoteEvent(
            0, .5f, 5, 1, 2, .64f, false, 0, 0);

    @Test public void recognizesAnEdgeAliasWhenContrastCorrectionThickensTheRule() {
        byte[] source = raster(true, true);
        byte[] prepared = source.clone();
        for (int y = TOP + GAP - 4; y < TOP + GAP; y++)
            Arrays.fill(prepared, y * WIDTH + OPEN, y * WIDTH + CLOSE, (byte) 140);
        var alias = new ScoreNoteEvent(0, .5f + 8f / (CLOSE - OPEN), 5, 0, 2,
                (TOP + GAP + 5f) / HEIGHT, false, 0, 0);
        var result = reconcile(List.of(alias, LOWER), prepared, source);
        assertEquals(List.of(LOWER), result.notes());
        assertTrue(result.rests().get(0).isFullMeasure());
        assertEquals(List.of(alias, LOWER),
                reconcile(List.of(alias, LOWER), prepared, raster(false, true)).notes());
    }
    @Test public void restoresFullMeasureRestAndKeepsTheOtherStaff() {
        byte[] original = raster(true, true);
        var result = reconcile(List.of(ALIAS, LOWER), original.clone(), original);
        assertEquals(List.of(LOWER), result.notes());
        assertEquals(1, result.rests().size());
        var rest = result.rests().get(0);
        assertTrue(rest.isFullMeasure());
        assertEquals(0, rest.staffIndex());
        assertEquals(2, rest.staffCount());
        assertEquals(4.5, rest.resolvedDurationBeats(4.5), 0);
    }

    @Test public void acceptsFivePhysicalLinesNearTheImageEdge() {
        int top = 7;
        byte[] source = raster(top, true, true);
        var staff = new PlayingTechniqueDetector.Staff(top, top + 4 * GAP, GAP, 0, 2);
        var alias = new ScoreNoteEvent(0, .5f, 5, 0, 2, (top + GAP + 5f) / HEIGHT, false, 0, 0);
        var result = CenteredWholeMeasureRest.reconcilePitchAliases(
                List.of(alias, LOWER), List.of(), List.of(BAR), List.of(staff), source, source, WIDTH, HEIGHT);
        assertEquals(List.of(LOWER), result.notes());
        assertTrue(result.rests().get(0).isFullMeasure());
    }

    @Test public void requiresSourcePlateAndClosingRule() {
        var notes = List.of(ALIAS, LOWER);
        assertSame(notes, reconcile(notes, raster(true, true), raster(false, true)).notes());
        byte[] open = raster(true, false);
        assertSame(notes, reconcile(notes, open, open).notes());
    }

    @Test public void keepsAnAttackWhenTheSameStaffHasOtherMusic() {
        var second = new ScoreNoteEvent(0, .70f, 5, 0, 2, ALIAS.pageY(), false, 0, 0);
        var notes = List.of(ALIAS, second, LOWER);
        byte[] raster = raster(true, true);
        assertSame(notes, reconcile(notes, raster, raster).notes());
    }

    @Test public void readsCenteredSilenceWhileTheOtherStaffPlays() {
        byte[] printed = raster(200, true, true);
        var result = reconcileGrand(List.of(ALIAS), List.of(), printed.clone(), printed);
        assertEquals(List.of(ALIAS), result.notes());
        assertEquals(1, result.rests().size());
        var rest = result.rests().get(0);
        assertTrue(rest.isFullMeasure());
        assertEquals(1, rest.staffIndex());
        assertEquals(2, rest.staffCount());
        assertEquals(2.0, rest.resolvedDurationBeats(2), 0);
    }

    @Test public void promotesExistingLowerStaffWholeRestInSixEight() {
        byte[] printed = raster(200, true, true);
        var existing = new ScoreRestEvent(0, .5f, (200 + GAP + 4f) / HEIGHT, 9f / HEIGHT, 1, 2, 4);
        var notes = List.of(ALIAS);
        var upgraded = reconcileGrand(notes, List.of(existing), printed.clone(), printed);
        assertEquals(notes, upgraded.notes());
        assertEquals(1, upgraded.rests().size());
        var rest = upgraded.rests().get(0);
        assertTrue(rest.isFullMeasure());
        assertEquals(3.0, rest.resolvedDurationBeats(3), 0);
        var erased = raster(200, false, true);
        assertEquals(List.of(existing), reconcileGrand(notes, List.of(existing), printed, erased).rests());
    }

    @Test public void silentBassRequiresBothPlanesAndAnEmptyLane() {
        byte[] printed = raster(200, true, true);
        assertTrue(reconcileGrand(List.of(), List.of(), printed, printed).rests().isEmpty());
        assertTrue(reconcileGrand(List.of(ALIAS, LOWER), List.of(), printed, printed).rests().isEmpty());
        assertTrue(reconcileGrand(List.of(ALIAS), List.of(), raster(200, true, false), printed).rests().isEmpty());
        assertTrue(reconcileGrand(List.of(ALIAS), List.of(), printed, raster(200, false, true)).rests().isEmpty());
        var quarter = new ScoreRestEvent(0, .3f, .65f, .01f, 1, 2, 1);
        assertEquals(List.of(quarter), reconcileGrand(List.of(ALIAS), List.of(quarter), printed, printed).rests());
    }

    @Test public void readsSilentTrebleAndPromotesAnExistingLiteralPlate() {
        byte[] printed = raster(true, true);
        var notes = List.of(LOWER);
        var existing = new ScoreRestEvent(0, .5f, (TOP + GAP + 4f) / HEIGHT, 9f / HEIGHT, 0, 2, 4);
        for (var rests : List.of(List.<ScoreRestEvent>of(), List.of(existing))) {
            var result = reconcileGrand(notes, rests, printed.clone(), printed);
            assertEquals(notes, result.notes());
            assertEquals(1, result.rests().size());
            var full = result.rests().get(0);
            assertTrue(full.isFullMeasure());
            assertEquals(0, full.staffIndex());
            assertEquals(2.0, full.resolvedDurationBeats(2), 0);
        }
    }

    @Test public void silentTrebleStillRequiresBothPlatesAndNoSameStaffMusic() {
        byte[] printed = raster(true, true);
        byte[] erased = raster(false, true);
        var notes = List.of(LOWER);
        assertTrue(reconcileGrand(notes, List.of(), printed, erased).rests().isEmpty());
        assertTrue(reconcileGrand(notes, List.of(), erased, printed).rests().isEmpty());
        assertTrue(reconcileGrand(notes, List.of(), raster(true, false), printed).rests().isEmpty());
        var treble = new ScoreNoteEvent(0, .28f, 6, 0, 2, TOP / (float) HEIGHT,
                false, 0, 0).withStemDirection(-1);
        assertTrue(reconcileGrand(List.of(treble, LOWER), List.of(), printed, printed).rests().isEmpty());
        var elsewhere = new ScoreRestEvent(0, .25f, .27f, .01f, 0, 2, 4);
        assertEquals(List.of(elsewhere), reconcileGrand(notes, List.of(elsewhere), printed, printed).rests());
    }

    @Test public void provesNarrowWholeMeasureRestOnShadowedPaper() {
        var score = narrowScore();
        var result = recoverNarrow(score, narrowBar(255, true, true, true, false),
                narrowBar(148, true, true, true, false));
        assertEquals(1, result.rests().size());
        var rest = result.rests().get(0);
        assertTrue(rest.isFullMeasure());
        assertEquals(6.0, rest.resolvedDurationBeats(6), 0);
        assertEquals(score.notes(), result.notes());
        assertEquals(score.clockContextSource(), result.clockContextSource());
    }

    @Test public void narrowRestNeedsThePlateAndBothBarlinesWithoutACompetingDot() {
        byte[] prepared = narrowBar(255, true, true, true, false);
        byte[] original = narrowBar(148, true, true, true, false);
        var score = narrowScore();
        assertSame(score, recoverNarrow(score, prepared, narrowBar(148, false, true, true, false)));
        assertSame(score, recoverNarrow(score, narrowBar(255, true, false, true, false), original));
        assertSame(score, recoverNarrow(score, narrowBar(255, true, true, false, false), original));
        assertSame(score, recoverNarrow(score, prepared, narrowBar(148, true, true, true, true)));
    }

    private static ScorePageInterpretation narrowScore() {
        var before = new MeasureRegion(80f / WIDTH, 236f / WIDTH, 48f / HEIGHT, 178f / HEIGHT, 0);
        var bar = new MeasureRegion(236f / WIDTH, 324f / WIDTH, 48f / HEIGHT, 178f / HEIGHT, 0);
        var rest = new ScoreRestEvent(1, .5f, (TOP + GAP + 4f) / HEIGHT, 9f / HEIGHT, 0, 1, 4);
        var note = new ScoreNoteEvent(0, .5f, 5, 0, 1, TOP / (float) HEIGHT, false, 0, 0);
        return new ScorePageInterpretation(List.of(before, bar), List.of(note), 1, List.of(),
                List.of(), List.of(new ScoreMeterChange(0, 3, 2)), List.of(rest), List.of());
    }

    private static ScorePageInterpretation recoverNarrow(ScorePageInterpretation score,
            byte[] prepared, byte[] original) {
        return CenteredWholeMeasureRest.recover(score, prepared, original, WIDTH, HEIGHT);
    }

    private static byte[] narrowBar(int paper, boolean plate, boolean opening, boolean closing, boolean dot) {
        byte[] image = new byte[WIDTH * HEIGHT];
        Arrays.fill(image, (byte) paper);
        for (int y = TOP; y <= BOTTOM; y += GAP)
            Arrays.fill(image, y * WIDTH + 80, y * WIDTH + 410, (byte) 0);
        for (int y = TOP; y <= BOTTOM; y++) {
            if (opening) image[y * WIDTH + 236] = 0;
            if (closing) image[y * WIDTH + 324] = 0;
        }
        if (plate)
            for (int y = TOP + GAP; y <= TOP + GAP + 8; y++)
                Arrays.fill(image, y * WIDTH + 270, y * WIDTH + 291, (byte) 0);
        if (dot)
            for (int y = TOP + GAP + 6; y <= TOP + GAP + 10; y++)
                Arrays.fill(image, y * WIDTH + 300, y * WIDTH + 305, (byte) 0);
        return image;
    }

    private static CenteredWholeMeasureRest.OwnedSilence reconcileGrand(List<ScoreNoteEvent> notes,
            List<ScoreRestEvent> rests, byte[] prepared, byte[] original) {
        var bass = new PlayingTechniqueDetector.Staff(200, 200 + 4 * GAP, GAP, 1, 2);
        return CenteredWholeMeasureRest.reconcilePitchAliases(notes, rests, List.of(BAR),
                List.of(UPPER, bass), prepared, original, WIDTH, HEIGHT);
    }

    private static CenteredWholeMeasureRest.OwnedSilence reconcile(
            List<ScoreNoteEvent> notes, byte[] decoded, byte[] original) {
        return CenteredWholeMeasureRest.reconcilePitchAliases(notes, List.of(), List.of(BAR),
                List.of(UPPER), decoded, original, WIDTH, HEIGHT);
    }

    private static byte[] raster(boolean plate, boolean closed) {
        return raster(TOP, plate, closed);
    }

    private static byte[] raster(int top, boolean plate, boolean closed) {
        byte[] image = new byte[WIDTH * HEIGHT];
        Arrays.fill(image, (byte) 255);
        int bottom = top + 4 * GAP;
        for (int y = top; y <= bottom; y += GAP)
            Arrays.fill(image, y * WIDTH + 60, y * WIDTH + 511, (byte) 0);
        if (closed)
            for (int y = top; y <= bottom; y++) image[y * WIDTH + CLOSE] = 0;
        if (plate)
            for (int y = top + GAP; y <= top + GAP + 8; y++)
                Arrays.fill(image, y * WIDTH + CENTER - 10, y * WIDTH + CENTER + 11, (byte) 0);
        return image;
    }
    @Test public void retainsAWholeMeasureRestUnderAnIndependentUpperVoice() {
        byte[] original = raster(false, true);
        byte[] printed = original.clone();
        for (int y = BOTTOM; y <= BOTTOM + 8; y++)
            Arrays.fill(printed, y * WIDTH + CENTER - 10, y * WIDTH + CENTER + 11, (byte) 0);
        var bar = new MeasureRegion(OPEN / (float) WIDTH, CLOSE / (float) WIDTH,
                .1f, .1f + 8.15f * GAP / HEIGHT, 0);
        var note = new ScoreNoteEvent(0, .13f, 9, 0, 1, (TOP - 5f) / HEIGHT, false, 1, 0)
                .withBeamDotsAndStem(0, 1, 1, 2);
        var rest = new ScoreRestEvent(0, .5f, (BOTTOM + 4f) / HEIGHT, 9f / HEIGHT, 0, 1, 4);
        var page = new ScorePageInterpretation(List.of(bar), List.of(note), 1, List.of(),
                List.of(), List.of(new ScoreMeterChange(0, 6, 8)), List.of(rest));
        var result = CenteredWholeMeasureRest.recover(page, printed.clone(), printed, WIDTH, HEIGHT);
        assertEquals(List.of(note), result.notes());
        assertTrue(result.rests().get(0).isFullMeasure());
        assertEquals(3, result.rests().get(0).resolvedDurationBeats(3), 0);
        assertSame(page, CenteredWholeMeasureRest.recover(page, printed, original, WIDTH, HEIGHT));
    }

    private static ScorePageInterpretation parallel(boolean conflict) {
        var upper = new ScoreNoteEvent(0,.62f,-1,0,2,(BOTTOM+8f)/HEIGHT,false,0,0)
                .withBeamDotsAndStem(0,0,-1,2).withLeadingRest(2);
        var bass = new ScoreNoteEvent(0,.12f,6,1,2,216f/HEIGHT,false,0,0)
                .withBeamDotsAndStem(0,0,0,4).withFollowingRest(4);
        var notes = conflict ? List.of(upper, bass,
                new ScoreNoteEvent(0,.15f,8,0,2,(float)TOP/HEIGHT,false,0,0),
                new ScoreNoteEvent(0,.65f,1,1,2,256f/HEIGHT,false,0,0)) : List.of(upper,bass);
        return new ScorePageInterpretation(List.of(BAR),notes,1,List.of(),List.of(),
                List.of(new ScoreMeterChange(0,4,4)),List.of(
                new ScoreRestEvent(0,.15f, (BOTTOM-3f)/HEIGHT,7f/HEIGHT,0,2,2),
                new ScoreRestEvent(0,.5f, (TOP+4f)/HEIGHT,9f/HEIGHT,0,2,4),
                new ScoreRestEvent(0,.5f, 268f/HEIGHT,9f/HEIGHT,1,2,4)));
    }

    private static byte[] outsideRests(boolean bodies, boolean closed) {
        var ink = raster(false,closed);
        for (int y = 200; y <= 264; y += GAP)
            Arrays.fill(ink, y*WIDTH+60, y*WIDTH+511, (byte)0);
        if (closed)
            for (int y = 200; y <= 264; y++) ink[y*WIDTH+CLOSE] = 0;
        if (bodies)
            for (int line : List.of(TOP, 264)) for (int y=line; y<=line+8; y++)
                Arrays.fill(ink, y*WIDTH+CENTER-10, y*WIDTH+CENTER+11, (byte)0);
        return ink;
    }

    @Test public void outsideSilenceDoesNotExtendThePlayingVoice() {
        var p = parallel(false);
        byte[] g = outsideRests(true,true);
        var result = CenteredWholeMeasureRest.recover(p,g.clone(),g,WIDTH,HEIGHT);
        assertEquals(List.of(false,true,true),result.rests().stream().map(ScoreRestEvent::isFullMeasure).toList());
        assertEquals(p.notes().get(0),result.notes().get(0));
        assertEquals(p.notes().get(1).withFollowingRest(0),result.notes().get(1));
        assertEquals(p.clockContextSource(),result.clockContextSource());
        assertEquals(4,p.notes().get(1).followingRestBeats(),0);
    }

    @Test public void competingVoicesAndMissingOpticalEvidenceRemainLiteral() {
        byte[] g = outsideRests(true,true);
        var p = parallel(false);
        for (var altered : List.of(parallel(true), p.withMeterChanges(List.of()),
                p.withMeterChanges(List.of(new ScoreMeterChange(0,6,4))),
                p.withRests(p.rests().subList(0,2))))
            assertSame(altered,CenteredWholeMeasureRest.recover(altered,g,g.clone(),WIDTH,HEIGHT));
        for (var altered : List.of(outsideRests(false,true),outsideRests(true,false))) {
            assertSame(p,CenteredWholeMeasureRest.recover(p,altered,g,WIDTH,HEIGHT));
            assertSame(p,CenteredWholeMeasureRest.recover(p,g,altered,WIDTH,HEIGHT));
        }
    }
}
