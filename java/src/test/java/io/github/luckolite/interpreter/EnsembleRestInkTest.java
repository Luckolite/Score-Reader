// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class EnsembleRestInkTest {
    private static final int W = 600, H = 800;

    private static void fill(byte[] gray, int x1, int y1, int x2, int y2, byte ink) {
        for (int y = y1; y <= y2; y++) Arrays.fill(gray, y * W + x1, y * W + x2 + 1, ink);
    }

    private static ScorePageInterpretation read(int silentParts, int signatures, boolean solid) {
        return read(silentParts, signatures, solid, false);
    }

    private static ScorePageInterpretation read(int silentParts, int signatures, boolean solid, boolean owned) {
        var gray = new byte[W * H];
        var labels = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        var staffs = new ArrayList<PlayingTechniqueDetector.Staff>();
        for (int i = 0; i < 4; i++) {
            int y = 100 + i * 180;
            staffs.add(new PlayingTechniqueDetector.Staff(y - 40, y + 40, 20, i, 4));
            for (int j = -2; j <= 2; j++) fill(gray, 10, y + 20*j - 1, W - 10, y + 20*j + 1, (byte) 0);
            if (i < silentParts) fill(gray, 300, y - 20, 324, y - 10, (byte) 0);
            if (i < signatures) {
                fill(gray, 56, y - 16, 64, y + 16, (byte) 0);
                fill(gray, 76, y - 16, 84, y - 4, (byte) 0);
            }
        }
        if (solid) fill(labels, 298, 74, 328, 104, OmrMeasurePostProcessor.NOTEHEAD);
        var notes = List.of(
                new ScoreNoteEvent(0, .025f, 4, 0, 4, 100f/H, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1),
                new ScoreNoteEvent(0, .525f, 5, 0, 4, 90f/H, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .94f, 0, 1)), notes);
        if (owned) {
            var rest = new ScoreRestEvent(0, .025f, 100f/H, .03f, 0, 4, .5);
            var noteGroup = new ScoreClockContextSource.VoiceGroup(0, 0, 4, "line", 0,
                    ScoreClockContextSource.GroupKind.ATTACK_CHORD, List.of(1), List.of(), "", "test",
                    ScoreClockContextSource.Status.OBSERVATION);
            var restGroup = new ScoreClockContextSource.VoiceGroup(0, 0, 4, "line", 1,
                    ScoreClockContextSource.GroupKind.REST, List.of(), List.of(1), "", "test",
                    ScoreClockContextSource.Status.OBSERVATION);
            var context = new ScoreClockContextSource(ScoreClockContextSource.Origin.unavailable(),
                    2, 1, 2, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                    List.of(noteGroup, restGroup), List.of(), List.of());
            score = score.withRests(List.of(rest, rest)).withClockContextSource(context);
        }
        return EnsembleRestInk.apply(score, labels, gray, W, H, staffs);
    }

    @Test public void requireMultipleSilentPartsAndMatchingSignatures() {
        assertEquals(0, read(4, 4, false).notes().size());
        assertEquals(2, read(2, 4, false).notes().size());
        assertEquals(1, read(4, 1, false).notes().size());
    }

    @Test public void retainStrongSemanticHeadAtTheRestPosition() {
        var notes = read(4, 4, true).notes();
        assertEquals(1, notes.size());
        assertEquals(5, notes.get(0).staffStep());
    }

    @Test public void keepOwnedAliasesAndRemapBothSourceLists() {
        var result = read(4, 4, false, true);
        assertEquals(1, result.notes().size());
        assertEquals(5, result.notes().get(0).staffStep());
        assertEquals(1, result.rests().size());
        var groups = result.clockContextSource().voiceGroups();
        assertEquals(2, groups.size());
        assertEquals(List.of(0), groups.get(0).noteIndices());
        assertEquals(List.of(0), groups.get(1).restIndices());
    }

    private static ScorePageInterpretation heading(int silent, boolean text, boolean sounding) {
        byte[] gray = new byte[W * H], labels = new byte[W * H];
        Arrays.fill(gray, (byte)255);
        var lines = new ArrayList<PlayingTechniqueDetector.Staff>();
        for (int i=0; i<4; i++) lines.add(new PlayingTechniqueDetector.Staff(100+180*i,180+180*i,20,i,4));
        for (int i=0; i<5; i++) fill(gray,0,99+20*i,W-1,101+20*i,(byte)0);
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m=0; m<3; m++) {
            int x = 120 + 180*m;
            bars.add(new MeasureRegion((x-90f)/W,(x+90f)/W,0,1));
            if (m<silent) fill(gray,x-13,120,x+13,130,(byte)0);
            if (text) fill(labels,x-60,30,x-30,55,OmrMeasurePostProcessor.SYMBOL);
            notes.add(new ScoreNoteEvent(m,.25f,14,0,4,42f/H,false,0,0,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1));
        }
        notes.add(new ScoreNoteEvent(0,.5f,5,0,4,130f/H,false,0,0,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1));
        if (sounding) notes.add(new ScoreNoteEvent(2,.8f,7,0,4,110f/H,false,0,0,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1));
        return EnsembleRestInk.apply(new ScorePageInterpretation(bars,notes),labels,gray,W,H,lines);
    }

    @Test public void silentUpperPartRequiresSuccessiveBlocksTextAndNoOtherPitchedVoice() {
        assertEquals(0,heading(3,true,false).notes().size());
        assertEquals(4,heading(2,true,false).notes().size());
        assertEquals(4,heading(3,false,false).notes().size());
        assertEquals(5,heading(3,true,true).notes().size());
    }

    private static ScorePageInterpretation compactOpening(int signatures, int rests) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        var staffs = new ArrayList<PlayingTechniqueDetector.Staff>();
        var silent = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < 4; i++) {
            int y = 100 + i * 180;
            staffs.add(new PlayingTechniqueDetector.Staff(y - 40, y + 40, 20, i, 4));
            if (i < signatures) {
                fill(gray, 56, y - 16, 64, y + 16, (byte) 0);
                fill(gray, 76, y - 16, 84, y - 4, (byte) 0);
            }
            if (i > 0 && i <= rests) silent.add(new ScoreRestEvent(0, .6f, (float)y/H, .04f, i, 4, .5));
        }
        var notes = List.of(
                new ScoreNoteEvent(0, .02f, 4, 0, 4, 100f/H, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1),
                new ScoreNoteEvent(0, .02f, 4, 1, 4, 280f/H, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1),
                new ScoreNoteEvent(0, .62f, 2, 0, 4, 120f/H, false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                        .withStemDirection(1));
        var bars = List.of(new MeasureRegion(.1f, .3f, 0, 1), new MeasureRegion(.32f, .92f, 0, 1));
        var score = new ScorePageInterpretation(bars, notes).withRests(silent);
        return EnsembleRestInk.apply(score, new byte[gray.length], gray, W, H, staffs);
    }

    @Test public void requiresCompletePickupAndEveryCommonTimeSign() {
        var result = compactOpening(4, 3);
        assertEquals(1, result.notes().size());
        assertTrue(result.openingPickup());
        assertEquals(3, compactOpening(3, 3).notes().size());
        assertEquals(3, compactOpening(4, 2).notes().size());
    }

    private static ScorePageInterpretation closingEdge(boolean rest, boolean solid) {
        var staffs = new ArrayList<PlayingTechniqueDetector.Staff>();
        var gray = new byte[W*H];
        Arrays.fill(gray,(byte)255);
        for (int i = 0; i < 4; i++) {
            int y = 100 + i*180;
            staffs.add(new PlayingTechniqueDetector.Staff(y-40,y+40,20,i,4));
            for (int j=-2; j<=2; j++) fill(gray,10,y+j*20-1,W-10,y+j*20+1,(byte)0);
        }
        if (solid) fill(gray,436,620,464,630,(byte)0);
        var bars = List.of(new MeasureRegion(0,.48f,0,1),new MeasureRegion(.52f,.98f,0,1));
        var alias = new ScoreNoteEvent(1,.5f,5,3,4,625f/H,false,0,0,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1);
        var score = new ScorePageInterpretation(bars,List.of(alias));
        if (rest) score = score.withRests(List.of(ScoreRestEvent.fullMeasure(0,.5f,625f/H,.025f,3,4)));
        return EnsembleRestInk.apply(score,new byte[W*H],gray,W,H,staffs);
    }

    @Test public void closingEdgeNeedsBothPrecedingSilenceAndHangingInk() {
        var result = closingEdge(true,true);
        assertTrue(result.notes().isEmpty());
        assertTrue(result.rests().stream().anyMatch(r -> r.measureIndex()==1 && r.isFullMeasure()));
        assertEquals(1,closingEdge(false,true).notes().size());
        assertEquals(1,closingEdge(true,false).notes().size());
    }
}
