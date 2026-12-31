// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class StaffPitchTrackTest {
    @Test public void lastColumnCanCompleteOrDisambiguateFivePrintedRules() {
        int width = 65, height = 50, gap = 5;
        byte[] gray = new byte[width * height];
        Arrays.fill(gray, (byte) 255);
        int[] rows = {10, 15, 20, 25, 30};
        var lines = new RawStaffLineDetector.StaffLines(rows, gap);
        for (int row : rows) {
            Arrays.fill(gray, row * width, row * width + 38, (byte) 225);
            gray[row * width + 64] = (byte) 225;
        }
        assertTrue(StaffPitchTrack.completePrintedSlurRules(gray, width, height, lines));
        gray[rows[2] * width + 64] = (byte) 226;
        assertFalse(StaffPitchTrack.completePrintedSlurRules(gray, width, height, lines));
        gray[rows[2] * width + 64] = (byte) 225;
        Arrays.fill(gray, 35 * width, 35 * width + 38, (byte) 225);
        assertTrue(StaffPitchTrack.completePrintedSlurRules(gray, width, height, lines));
        gray[35 * width + 64] = (byte) 225;
        assertFalse(StaffPitchTrack.completePrintedSlurRules(gray, width, height, lines));
    }

    private static float bottom(int x, int width) {
        return 210f - 45f * x * x / (width * (float) width);
    }

    @Test
    public void followsFivePrintedRulesThroughSmoothPageCurvature() {
        int width = 1200, height = 350;
        byte[] gray = new byte[width * height];
        Arrays.fill(gray, (byte) 230);
        for (int x = 30; x < width - 30; x++)
            for (int line = 0; line < 5; line++) {
                int row = Math.round(bottom(x, width) - line * 10);
                gray[row * width + x] = 50;
                gray[(row + 1) * width + x] = 50;
            }
        var track = StaffPitchTrack.detect(gray, width, height, 155, 195, 10);
        assertNotNull(track);
        for (int x : new int[] {190, 440, 720, 970}) {
            assertEquals(bottom(x, width) + .5f, track.at(x)[0], 2f);
            assertEquals(10, track.at(x)[1], .6f);
        }
    }

    @Test
    public void parallelStraightStaffsDoNotCreateAnArtificialWarp() {
        int width = 1200, height = 350;
        byte[] gray = new byte[width * height];
        Arrays.fill(gray, (byte) 230);
        for (int bottom : new int[] {140, 210})
            for (int x = 30; x < width - 30; x++)
                for (int line = 0; line < 5; line++) gray[(bottom - line * 10) * width + x] = 50;
        assertNull(StaffPitchTrack.detect(gray, width, height, 100, 140, 10));
        assertNull(StaffPitchTrack.detect(gray, width, height, 170, 210, 10));
    }

    @Test
    public void isolatedLedgerGroupsCannotEstablishAStaffTrack() {
        int width = 1200, height = 350;
        byte[] gray = new byte[width * height];
        Arrays.fill(gray, (byte) 230);
        for (int strip = 0; strip < 7; strip++) {
            int center = Math.round(width * (.15f + strip * .12f));
            for (int x = center - 20; x < center + 20; x++)
                for (int line = 0; line < 5; line++)
                    gray[(Math.round(bottom(center, width)) - line * 10) * width + x] = 50;
        }
        assertNull(StaffPitchTrack.detect(gray, width, height, 155, 195, 10));
    }

    @Test
    public void topLineNotesKeepTheirWrittenPitchAcrossACurvedPage() {
        int width = 1200, height = 350;
        byte[] gray = new byte[width * height], labels = new byte[width * height];
        Arrays.fill(gray, (byte) 230);
        for (int x = 30; x < width - 30; x++)
            for (int line = 0; line < 5; line++) {
                int row = Math.round(bottom(x, width) - line * 10);
                for (int y = row; y <= row + 1; y++) {
                    gray[y * width + x] = 50;
                    labels[y * width + x] = 4;
                }
            }
        for (int center : new int[] {200, 600, 1000}) {
            int cy = Math.round(bottom(center, width) - 40);
            for (int y = cy - 4; y <= cy + 4; y++)
                for (int x = center - 6; x <= center + 6; x++)
                    if ((x - center) * (x - center) / 36f + (y - cy) * (y - cy) / 16f <= 1) {
                        gray[y * width + x] = 0;
                        labels[y * width + x] = 2;
                    }
            for (int y = cy; y < cy + 30; y++) {
                gray[y * width + center - 6] = 0;
                labels[y * width + center - 6] = 1;
            }
        }
        var score =
                OmrScoreInterpreter.analyze(
                        labels,
                        gray,
                        width,
                        height,
                        java.util.List.of(new MeasureRegion(.02f, .98f, .2f, .8f)));
        assertEquals(3, score.notes().size());
        assertTrue(score.notes().stream().allMatch(n -> n.staffStep() == 8));
    }

    @Test
    public void shadedPaperDoesNotOverrideTheLocalFiveRuleAnchor() throws Exception {
        int width = 400, height = 280;
        byte[] gray = new byte[width * height], labels = new byte[width * height];
        Arrays.fill(gray, (byte) 150);
        for (int line = 0; line < 5; line++)
            for (int x = 20; x < 380; x++) {
                gray[(80 + line * 16) * width + x] = 80;
                labels[(80 + line * 16) * width + x] = 4;
            }
        var staffType = Class.forName(OmrScoreInterpreter.class.getName() + "$Staff");
        var constructor = staffType.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        Object staff = constructor.newInstance(84f, 148f, 16f);
        var headType = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var hc = headType.getDeclaredConstructors()[0];
        hc.setAccessible(true);
        Object head = hc.newInstance(200, 170, 190, 49, 63, 180f, 56f);
        var method =
                OmrScoreInterpreter.class.getDeclaredMethod(
                        "localStaffPitch",
                        byte[].class,
                        byte[].class,
                        int.class,
                        int.class,
                        staffType,
                        headType);
        method.setAccessible(true);
        float[] pitch = (float[]) method.invoke(null, labels, gray, width, height, staff, head);
        assertEquals(144, pitch[0], .01);
        assertEquals(16, pitch[1], .01);
    }

    @Test
    public void strongerUnlabelledBeamCannotHideTheFiveStaffRules() {
        int width = 400, height = 280;
        byte[] gray = new byte[width * height], labels = new byte[width * height];
        Arrays.fill(gray, (byte) 255);
        for (int line = 0; line < 5; line++)
            for (int x = 110; x <= 245; x++) {
                if (line == 0 && x > 215) continue;
                gray[(80 + line * 16) * width + x] = 0;
                labels[(80 + line * 16) * width + x] = 4;
            }
        for (int x = 90; x < 270; x++) gray[160 * width + x] = 0;
        var pitch = StaffLocalRules.localRules(labels, gray, width, height, 180, 170, 190, 152, 16);
        assertNotNull(pitch);
        assertEquals(144, pitch[0], .01);
        assertEquals(16, pitch[1], .01);
    }

    @Test
    public void slopingRulesAtCurledPageEdgeKeepTheSpacePitch() {
        int width = 400, height = 280;
        byte[] gray = new byte[width * height], labels = new byte[width * height];
        Arrays.fill(gray, (byte) 150);
        for (int line = 0; line < 5; line++)
            for (int x = 20; x < 380; x++) {
                int row = 80 + line * 16 + Math.round((x - 180) * .12f);
                gray[row * width + x] = 70;
                labels[row * width + x] = 4;
            }
        assertNull(StaffLocalRules.localRules(labels, gray, width, height, 180, 170, 190, 140, 16));
        var pitch =
                StaffLocalRules.localRules(
                        labels, gray, width, height, 180, 170, 190, 140, 16, true);
        assertNotNull(pitch);
        assertEquals(144, pitch[0], 1);
        assertEquals(16, pitch[1], .5);
        // A4 is the space three diatonic steps above the treble bottom rule.
        assertEquals(3, Math.round((pitch[0] - 120) * 2 / pitch[1]));
    }

    @Test
    public void beamsBesideFadedOuterRulesCannotMakeAFlatStaffCurve() {
        int width = 1200, height = 280;
        byte[] gray = new byte[width * height], labels = new byte[width * height];
        Arrays.fill(gray, (byte) 255);
        for (int x = 30; x < width - 30; x++)
            for (int line = 0; line < 5; line++) {
                int row = 100 + line * 10;
                labels[row * width + x] = 4;
                gray[row * width + x] =
                        (byte) ((x < 390 && line == 0 || x > 850 && line == 4) ? 200 : 60);
            }
        for (int x = 30; x < 390; x++) {
            gray[150 * width + x] = 0;
            labels[150 * width + x] = 5;
        }
        for (int x = 850; x < width - 30; x++) {
            gray[90 * width + x] = 0;
            labels[90 * width + x] = 5;
        }
        assertNull(
                "All five faded straight rules outweigh nearby darker beams",
                StaffPitchTrack.detect(gray, width, height, 100, 140, 10));
    }

    @Test
    public void successiveStripWindowsPreserveVaryingPaperAndCallerPixels() {
        int width = 1200, height = 350;
        byte[] gray = new byte[width * height];
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++)
                gray[y * width + x] = (byte) ((x / 90 & 1) == 0 ? 215 : 250);
        for (int x = 30; x < width - 30; x++)
            for (int line = 0; line < 5; line++) {
                int row = Math.round(bottom(x, width) - line * 10);
                byte ink = (byte) (50 + x / 120 % 4 * 10);
                gray[row * width + x] = ink;
                gray[(row + 1) * width + x] = ink;
            }
        byte[] original = gray.clone();
        var track = StaffPitchTrack.detect(gray, width, height, 155, 195, 10);
        assertNotNull(track);
        for (int x : new int[] {190, 440, 720, 970}) {
            assertEquals(bottom(x, width) + .5f, track.at(x)[0], 2f);
            assertEquals(10, track.at(x)[1], .6f);
        }
        assertArrayEquals(original, gray);
    }

    @Test public void joinBendsOnlyBeyondOriginalSupport() {
        var slope = StaffPitchTrack.linear(1000, 300, 12, -.01f);
        var measured = StaffPitchTrack.fromVerifiedSamples(java.util.List.of(
                new float[]{500,300,12}, new float[]{600,303,12},
                new float[]{700,310,12}, new float[]{800,319,12}));
        var next = slope.continuePrintedTail(measured, 500, 800, null);
        assertArrayEquals(slope.at(250), next.at(250), .001f);
        assertEquals(310, next.at(700)[0], .001f);
        assertFalse(next.verifiedAt(250));
        var early = StaffPitchTrack.fromVerifiedSamples(java.util.List.of(
                new float[]{200,295,12}, new float[]{500,300,12}, new float[]{600,303,12}));
        var later = early.continuePrintedTail(measured, 500, 800, null);
        assertTrue(later.verifiedAt(800));
        assertArrayEquals(early.at(570), later.at(570), .001f);
        assertSame(measured, measured.continuePrintedTail(early, 500, 800, null));
        var wrong = StaffPitchTrack.linear(1000, 316, 12, -.01f);
        assertSame(wrong, wrong.continuePrintedTail(measured, 500, 800, null));
        assertSame(slope, slope.continuePrintedTail(measured, 500, 900, null));
    }

    @Test public void terminalReturnNeedsFlagAndIndependentSilence() {
        byte[] flag = new byte[320*200];
        Arrays.fill(flag, (byte) 228);
        for (int y=0; y<=42; y++) {
            int p = (90+y)*320+180;
            if (y<5) Arrays.fill(flag, p-8, p+5, (byte) 34);
            if (y<22 || y>29) Arrays.fill(flag, p-9, p-6, (byte) 34);
            if (y<22) Arrays.fill(flag, p+4, p+7, (byte) 34);
            if (y>=22 && y<=33) {
                int x = p+5-Math.round((y-22)*1.16f);
                Arrays.fill(flag, x-1, x+2, (byte) 34);
            }
        }
        var rests = java.util.List.of(new ScoreRestEvent(0, .75f, .5f, .1f, 2, 3, .5));
        var notes = java.util.List.of(
                new ScoreNoteEvent(0,.375f,4,2,3,.51f,false,0,1,0,0),
                new ScoreNoteEvent(0,.5625f,6,2,3,.45f,false,0,0,0,1));
        var bars = java.util.List.of(new MeasureRegion(0,1,0,1));
        var rows = java.util.List.of(new SixteenthRestDetector.Staff(78,126,12,2,3));
        var yes = OmrScoreInterpreter.terminalBassReturns(notes, rests, bars, rows, flag, flag.clone(), 320, 200);
        assertEquals(1, yes.notes().get(1).beamCount());
        assertEquals(.5, yes.notes().get(1).followingRestBeats(), .001);
        assertSame(rests, yes.rests());
        var split = java.util.List.of(notes.get(0), notes.get(1).withBeamAndStem(2, -1, 0));
        var repaired = OmrScoreInterpreter.terminalBassReturns(split, rests, bars, rows,
                flag, flag.clone(), 320, 200);
        assertEquals(1, repaired.notes().get(1).beamCount());
        assertSame(split, OmrScoreInterpreter.terminalBassReturns(split, java.util.List.of(), bars, rows,
                flag, flag.clone(), 320, 200).notes());
        byte[] plain = flag.clone();
        for (int y=6; y<22; y++) {
            int p=(90+y)*320+180;
            Arrays.fill(plain,p+4,p+7,(byte)228);
        }
        assertSame(notes, OmrScoreInterpreter.terminalBassReturns(notes, rests, bars, rows,
                flag, plain, 320, 200).notes());
        assertSame(notes, OmrScoreInterpreter.terminalBassReturns(notes, java.util.List.of(), bars, rows,
                flag, flag.clone(), 320, 200).notes());
        var chord = new java.util.ArrayList<>(notes);
        chord.add(new ScoreNoteEvent(0,.5625f,8,2,3,.39f,false,0,0,0,1));
        assertSame(chord, OmrScoreInterpreter.terminalBassReturns(chord, rests, bars, rows,
                flag, flag.clone(), 320, 200).notes());
    }

    private static byte[] bowedOpening() {
        byte[] ink = new byte[1600 * 240];
        Arrays.fill(ink, (byte)255);
        for (int x = 160; x < 1500; x++) {
            int bottom = Math.round(144 + Math.max(0,800-x)*.04f);
            for (int rule = 0; rule < 5; rule++) {
                int p = (bottom - 12*rule) * 1600 + x;
                ink[p] = ink[p + 1600] = 0;
            }
        }
        return ink;
    }

    @Test public void bowedEntranceRefitsOnlyTheUnsupportedSideOfALinearTrack() {
        var line = StaffPitchTrack.linear(1600,144,12,0);
        byte[] ink = bowedOpening();
        var track = line.ensembleOpening(ink,ink.clone(),1600,240,220);
        assertNotSame(line,track);
        assertEquals(166,track.at(260)[0],1);
        assertEquals(156,track.at(500)[0],1);
        assertArrayEquals(line.at(800),track.at(800),.001f);
        assertArrayEquals(line.at(1500),track.at(1500),.001f);
        assertFalse(track.verifiedAt(1500));
        assertSame(track,track.ensembleOpening(ink,ink.clone(),1600,240,220));
    }

    @Test public void isolatedOpeningOrGapInSecondImageCannotBendTrack() {
        var line = StaffPitchTrack.linear(1600,144,12,0);
        byte[] ink = bowedOpening();
        byte[] broken = ink.clone();
        for (int y = 0; y < 240; y++) Arrays.fill(broken,1600*y+420,1600*y+635,(byte)255);
        assertSame(line,line.ensembleOpening(ink,broken,1600,240,220));
        assertSame(line,line.ensembleOpening(ink,ink,1600,240,220));
        assertSame(line,line.ensembleOpening(ink,ink.clone(),1600,240,720));
    }
}
