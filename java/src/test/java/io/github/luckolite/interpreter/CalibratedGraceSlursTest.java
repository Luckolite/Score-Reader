// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Independent short bowed connections over literal gray rules; no recorded score pixels. */
public class CalibratedGraceSlursTest {
    static final class Scene {
        final int w = 320, h = 220;
        final boolean above;
        final byte[] gray = new byte[w * h];
        final List<PrintedSlurOwners.GeometryHead> heads = new ArrayList<>();
        final List<ScoreNoteEvent> notes = new ArrayList<>();
        final StaffPitchTrack track;

        Scene(boolean above, float phase, float bend) {
            this.above = above;
            Arrays.fill(gray, (byte) 255);
            for (int x = 4; x < w - 4; x++)
                for (int k = 0; k < 5; k++)
                    for (int y = 93; y < 164; y++) {
                        double d = Math.abs(y - (100 + phase + 14 * k));
                        int v = (int) Math.round(255 - (255 - 40) * Math.max(0, 1 - d / 2.2));
                        int p = physical(y) * w + x;
                        gray[p] = (byte) Math.min(gray[p] & 255, v);
                    }
            head(0, 130, 92 + phase, true);
            head(1, 161, 99 + phase, false);
            for (int y = 64; y <= 92; y++) paint(above ? 125 : 135, physical(y + phase), 1);
            for (int y = 99; y <= 143; y++) {
                paint(above ? 169 : 152, physical(y + phase), 1);
                paint(above ? 170 : 153, physical(y + phase), 1);
            }
            for (int x = 127; x <= 153; x++) {
                double t = (x - 127) / 26.;
                paint(x, physical((float) (102 + 8 * t + 4 * bend * t * (1 - t) + phase)), 2.2);
            }
            float bottom = above ? h - 1 - (100 + phase) : 156 + phase;
            track =
                    StaffPitchTrack.fromVerifiedSamples(
                            List.of(new float[] {0, bottom, 14}, new float[] {w - 1, bottom, 14}));
        }

        int physical(int y) {
            return above ? h - 1 - y : y;
        }

        float physical(float y) {
            return above ? h - 1 - y : y;
        }

        void paint(int x, float y, double radius) {
            for (int yy = (int) Math.floor(y - radius); yy <= y + radius; yy++) {
                double opacity = Math.max(0, 1 - Math.abs(yy - y) / radius);
                int p = yy * w + x;
                gray[p] = (byte) Math.round((gray[p] & 255) * (1 - opacity));
            }
        }

        void head(int owner, float x, float y, boolean grace) {
            float yy = physical(y);
            heads.add(new PrintedSlurOwners.GeometryHead(owner, x, yy, 0, 1, grace));
            double rx = grace ? 5.5 : 8, ry = grace ? 3.5 : 4.5;
            for (int row = (int) Math.floor(yy - ry); row <= yy + ry; row++)
                for (int col = (int) Math.floor(x - rx); col <= x + rx; col++)
                    if (Math.pow((col - x) / rx, 2) + Math.pow((row - yy) / ry, 2) <= 1)
                        gray[row * w + col] = 0;
            int direction = grace ? 1 : -1;
            if (above) direction = -direction;
            notes.add(
                    new ScoreNoteEvent(
                            0,
                            x / w,
                            above ? (grace ? 8 : 9) : (grace ? 9 : 8),
                            0,
                            1,
                            yy / h,
                            false,
                            0,
                            1,
                            ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                            0,
                            1,
                            0,
                            grace ? NoteOrnament.GRACE : 0,
                            30,
                            false,
                            0,
                            false,
                            0,
                            0,
                            1,
                            direction));
        }

        PrintedSlurPageCapture.Frame<PrintedSlurOwners.GeometryHead> frame() {
            return new PrintedSlurPageCapture.Frame<>(4, 35, w - 5, h - 30, track, heads);
        }

        List<CalibratedGraceSlurs.Observed> discover(long budget) {
            return new CalibratedGraceSlurs(notes, gray, w, h, budget).discover(List.of(frame()));
        }

        PrintedSlurPageCapture.Result capture(boolean metadata) {
            return PrintedSlurPageCapture.captureGeometry(
                    0, notes.size(), gray, null, w, h, List.of(frame()), metadata ? notes : null);
        }
    }

    static Scene positive() {
        return new Scene(true, 0, 3.5f);
    }

    static void recovers(boolean above, float phase, float bend) {
        var f = new Scene(above, phase, bend);
        var bytes = f.gray.clone();
        var notes = List.copyOf(f.notes);
        assertTrue(f.capture(false).source().candidates().isEmpty());
        var r = f.capture(true);
        assertFalse(r.limitReached());
        assertEquals(1, r.source().candidates().size());
        var c = r.source().candidates().get(0);
        assertEquals(0, c.start().noteIndex());
        assertEquals(1, c.end().noteIndex());
        assertTrue(c.id().contains("-grace-cell-"));
        assertEquals(
                above ? ScoreSlurSpan.Placement.ABOVE : ScoreSlurSpan.Placement.BELOW,
                c.placement());
        assertArrayEquals(bytes, f.gray);
        assertEquals(notes, f.notes);
    }

    static void note(Scene f, int owner, int marks, int stem) {
        var n = f.notes.get(owner);
        f.notes.set(
                owner,
                new ScoreNoteEvent(
                        n.measureIndex(),
                        n.positionInMeasure(),
                        n.staffStep(),
                        0,
                        1,
                        n.pageY(),
                        false,
                        0,
                        1,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                        0,
                        1,
                        0,
                        marks,
                        30,
                        false,
                        0,
                        false,
                        0,
                        0,
                        1,
                        stem));
    }

    @Test
    public void shortGraceProbeRejectsAClippedShaftAtTheRasterEdge() {
        int width = 128, height = 100;
        byte[] gray = new byte[width * height];
        Arrays.fill(gray, (byte) 255);
        for (int y = 69; y < height; y++)
            Arrays.fill(gray, y * width + 52, y * width + 57, (byte) 0);
        assertFalse(ShortDownstemGrace.proves(gray, width, height, 60, 67.6f, 10));
    }

    @Test
    public void detachedPhraseRequiresTheWholeReturningBow() {
        int width = 180, height = 130;
        byte[] gray = new byte[width * height];
        Arrays.fill(gray, (byte) 255);
        for (int x = 43; x <= 124; x++) {
            double t = (x - 43) / 81.0;
            int y = (int) Math.round(60 + 6 * t - 72 * t * (1 - t));
            for (int row = y - 1; row <= y + 1; row++) gray[row * width + x] = 20;
        }
        var track = StaffPitchTrack.fromVerifiedSamples(
                List.of(new float[] {0, 120, 16}, new float[] {width - 1, 120, 16}));
        assertNotNull(DetachedPrintedBow.above(gray, width, height, track, 40, 76, 126, 84, 16));
        assertNull(DetachedPrintedBow.above(gray, width, height, track, 40, 76, 85, 76, 16));
        for (int row = 32; row < 74; row++)
            Arrays.fill(gray, row * width + 81, row * width + 90, (byte) 255);
        assertNull(DetachedPrintedBow.above(gray, width, height, track, 40, 76, 126, 84, 16));
    }

    @Test
    public void upperShortBowUsesCompletePixelSupport() {
        recovers(true, 0, 3.5f);
    }

    @Test
    public void upperQuarterPhaseKeepsActualHeads() {
        recovers(true, .25f, 3.5f);
    }

    @Test
    public void upperHalfPhaseKeepsActualHeads() {
        recovers(true, .5f, 3.5f);
    }

    @Test
    public void upperThreeQuarterPhaseKeepsActualHeads() {
        recovers(true, .75f, 3.5f);
    }

    @Test
    public void lowerQuarterPhaseCrossingIsRecovered() {
        recovers(false, .25f, 6);
    }

    @Test
    public void lowerHalfPhaseCrossingIsRecovered() {
        recovers(false, .5f, 6);
    }

    @Test
    public void absentGraceRoleCannotUseTheNewRoute() {
        var f = positive();
        note(f, 0, 0, -1);
        assertTrue(f.discover(8000000).isEmpty());
    }

    @Test
    public void unresolvedPrincipalStemCannotUseTheNewRoute() {
        var f = positive();
        note(f, 1, 0, 0);
        assertTrue(f.discover(8000000).isEmpty());
    }

    @Test
    public void clusteredGraceHeadsAreNotSilentlyReducedToOne() {
        var f = positive();
        f.head(2, 115, 94, true);
        assertTrue(f.discover(8000000).isEmpty());
    }

    @Test
    public void ambiguousNextPrincipalIsNotFirstWins() {
        var f = positive();
        f.head(2, 162, 101, false);
        assertTrue(f.discover(8000000).isEmpty());
    }

    @Test
    public void absentRawGraceBodyRefuses() {
        var f = positive();
        var h = f.heads.get(0);
        for (int y = (int) h.y() - 5; y <= h.y() + 5; y++)
            for (int x = (int) h.x() - 7; x <= h.x() + 7; x++) f.gray[y * f.w + x] = (byte) 255;
        assertTrue(f.discover(8000000).isEmpty());
    }

    @Test
    public void absentRawPrincipalBodyRefuses() {
        var f = positive();
        var h = f.heads.get(1);
        for (int y = (int) h.y() - 6; y <= h.y() + 6; y++)
            for (int x = (int) h.x() - 9; x <= h.x() + 9; x++) f.gray[y * f.w + x] = (byte) 255;
        assertTrue(f.discover(8000000).isEmpty());
    }

    @Test
    public void brokenRawPrincipalShaftRefuses() {
        var f = positive();
        for (int y = 110; y <= 139; y += 2)
            for (int x = 168; x <= 171; x++) f.gray[f.physical(y) * f.w + x] = (byte) 255;
        assertTrue(f.discover(8000000).isEmpty());
    }

    @Test
    public void contradictoryStaffToneRefuses() {
        var f = positive();
        f.gray[f.physical(100) * f.w + 110] = 41;
        assertTrue(f.discover(8000000).isEmpty());
    }

    @Test
    public void oneSidedReferenceCannotReplaceTheOtherSide() {
        var f = positive();
        int y = Math.round(f.track.at(130)[0] - 4 * 14 - 14 * .48f);
        for (int x = 174; x < f.w - 1; x++) f.gray[y * f.w + x] = (byte) 254;
        assertTrue(f.discover(8000000).isEmpty());
    }

    @Test
    public void straightConnectorIsNotReturningBow() {
        assertTrue(new Scene(false, 0, 0).discover(8000000).isEmpty());
    }

    @Test
    public void closedCounterContactIsNotAThinBow() {
        var f = positive();
        for (int x = 134; x <= 144; x++)
            for (int y = 104; y <= 114; y++)
                if (x == 134 || x == 144 || y == 104 || y == 114)
                    f.gray[f.physical(y) * f.w + x] = 0;
        assertTrue(f.discover(8000000).isEmpty());
    }

    @Test
    public void unownedLongAppendageCannotSupplyATermination() {
        var f = positive();
        for (int y = 110; y <= 128; y++) f.gray[f.physical(y) * f.w + 140] = 0;
        assertTrue(f.discover(8000000).isEmpty());
    }

    @Test
    public void zeroAndRefusedBudgetsNeverPublishAPrefix() {
        var f = positive();
        for (long n : new long[] {0, 1, 64, 1024, 10000, 100000, 500000})
            assertTrue(f.discover(n).isEmpty());
    }

    @Test
    public void lateFinalFrameRefusalClearsEarlierCandidate() {
        var f = positive();
        var full = new CalibratedGraceSlurs(f.notes, f.gray, f.w, f.h);
        assertEquals(1, full.discover(List.of(f.frame())).size());
        long spent = 8000000 - full.workRemaining();
        var limited = new CalibratedGraceSlurs(f.notes, f.gray, f.w, f.h, spent + 256);
        assertTrue(limited.discover(List.of(f.frame(), f.frame())).isEmpty());
    }

    @Test
    public void headOrderKeepsStableSourceIdentity() {
        var f = positive();
        var before = f.capture(true).source();
        Collections.reverse(f.heads);
        assertEquals(before, f.capture(true).source());
    }

    @Test
    public void alreadyCapturedValidBowKeepsItsOldRecord() {
        var f = new Scene(false, 0, 4.5f);
        var before = f.capture(false).source();
        assertEquals(1, before.candidates().size());
        assertEquals(before, f.capture(true).source());
    }

    private static ScoreNoteEvent chordMember(int step, boolean grace) {
        return new ScoreNoteEvent(0, grace ? .2f : .4f, step, 0, 2, .5f, false, 0, grace ? 1 : 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, grace ? 0 : 2, 1, 0, grace ? NoteOrnament.GRACE : 0,
                30, false, 0, false, 0, 0, 1, grace ? 1 : -1);
    }

    @Test
    public void separateGraceBowsRequireBothRastersAndRespectTies() {
        int w = 180, h = 200;
        var notes = List.of(chordMember(3, true), chordMember(6, false), chordMember(3, false));
        var heads = List.of(new PrintedSlurOwners.Head(0, 50, 100, 0, 2, 1, 0, -1, 69),
                new PrintedSlurOwners.Head(1, 90, 70, 0, 2, 1, 0, 74),
                new PrintedSlurOwners.Head(2, 90, 100, 0, 2, 2, 0, 69));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(50, 130, 20, 0, 2));
        var empty = ScoreSlurSource.empty(3);
        byte[] ink = new byte[w * h];
        Arrays.fill(ink, (byte) 255);
        for (int x = 50; x <= 82; x++) ink[120 * w + x] = 0;
        byte[] rule = ink.clone();
        Arrays.fill(ink, (byte) 255);
        for (int x = 50; x <= 82; x++) {
            double t = (x - 50) / 32.;
            int curve = (int) Math.round(24 * t * (1 - t));
            ink[(115 + curve) * w + x] = 0;
            ink[(45 - curve) * w + x] = 0;
        }
        assertSame(empty, CalibratedGraceSlurs.appendChordGraces(
                empty, 0, notes, heads, staffs, ink, rule, w, h, Set.of()));
        var one = CalibratedGraceSlurs.appendChordGraces(empty, 0, notes, heads, staffs, ink, ink.clone(), w, h,
                Set.of(new PrintedSlurOwners.Tie(0, 2)));
        assertEquals(1, one.spans().size());
        assertEquals(1, one.spans().get(0).end().noteIndex());
        var both = CalibratedGraceSlurs.appendChordGraces(one, 0, notes, heads, staffs, ink, ink.clone(), w, h,
                Set.of());
        assertEquals(2, both.spans().size());
        assertTrue(both.spans().stream().anyMatch(s -> s.end().noteIndex() == 2
                && s.placement() == ScoreSlurSpan.Placement.BELOW));
        assertSame(both, CalibratedGraceSlurs.appendChordGraces(
                both, 0, notes, heads, staffs, ink, ink.clone(), w, h, Set.of()));
    }

    @Test
    public void displacedSystemNeedsLocalRulesInBothRasters() {
        int w = 340, h = 300;
        var notes = List.of(chordMember(3, true), chordMember(6, false), chordMember(3, false));
        var heads = List.of(new PrintedSlurOwners.Head(0, 150, 150, 0, 2, 1, 0, -1, 69),
                new PrintedSlurOwners.Head(1, 190, 120, 0, 2, 1, 0, 74),
                new PrintedSlurOwners.Head(2, 190, 150, 0, 2, 2, 0, 69));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(120, 200, 20, 0, 2));
        var empty = ScoreSlurSource.empty(3);
        byte[] ink = new byte[w * h];
        Arrays.fill(ink, (byte) 255);
        for (int x = 150; x <= 182; x++) {
            double t = (x - 150) / 32.;
            ink[(165 + (int) Math.round(24 * t * (1 - t))) * w + x] = 0;
        }
        byte[] noRules = ink.clone();
        for (int y = 100; y <= 180; y += 20) Arrays.fill(ink, y * w, (y + 2) * w, (byte) 0);
        assertSame(empty, CalibratedGraceSlurs.appendChordGraces(
                empty, 0, notes, heads, staffs, ink, noRules, w, h, Set.of()));
        var result = CalibratedGraceSlurs.appendChordGraces(
                empty, 0, notes, heads, staffs, ink, ink.clone(), w, h, Set.of());
        assertEquals(1, result.spans().size());
        assertEquals(2, result.spans().get(0).end().noteIndex());
    }

    @Test
    public void splitChordRequiresIndependentDescendingGraceInk() {
        int w = 220, h = 240;
        var high = new ScoreNoteEvent(0, .4f, 11, 0, 2, .3f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2, 1, 0, 0, 30, false, 0, false, 0, 0, 1, 1);
        var notes = List.of(chordMember(11, true), high, chordMember(6, false));
        var heads = List.of(new PrintedSlurOwners.Head(0, 80, 70, 0, 2, 1, 0, -1, 82),
                new PrintedSlurOwners.Head(1, 118, 70, 0, 2, 1, 0, 82),
                new PrintedSlurOwners.Head(2, 118, 120, 0, 2, 2, 0, 74));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(100, 180, 20, 0, 2));
        var empty = ScoreSlurSource.empty(3);
        byte[] ink = new byte[w * h];
        Arrays.fill(ink, (byte) 255);
        Arrays.fill(ink, 100 * w, 101 * w, (byte) 0);
        for (int x = 82; x <= 114; x++) {
            double t = (x - 82) / 32.;
            ink[(54 - (int) Math.round(24 * t * (1 - t))) * w + x] = 0;
        }
        byte[] upper = ink.clone();
        byte[] straight = ink.clone();
        for (int i = 0; i <= 47; i++) {
            double u = i / 47.;
            int x = (int) Math.round(78 + 28 * u);
            straight[(96 + i - (x - 78)) * w + x] = 0;
            x = (int) Math.round(78 + 28 * u - 16 * u * (1 - u));
            ink[(96 + i - (x - 78)) * w + x] = 0;
        }
        var one = CalibratedGraceSlurs.appendChordGraces(empty, 0, notes, heads, staffs, upper, ink, w, h,
                Set.of());
        assertEquals(1, one.spans().size());
        assertEquals(1, one.spans().get(0).end().noteIndex());
        assertSame(one, CalibratedGraceSlurs.appendChordGraces(
                one, 0, notes, heads, staffs, straight, straight.clone(), w, h, Set.of()));
        assertSame(one, CalibratedGraceSlurs.appendChordGraces(
                one, 0, notes, heads, staffs, ink, ink.clone(), w, h, Set.of(new PrintedSlurOwners.Tie(0, 2))));
        var both = CalibratedGraceSlurs.appendChordGraces(empty, 0, notes, heads, staffs, ink, ink.clone(),
                w, h, Set.of());
        assertEquals(2, both.spans().size());
        assertTrue(both.spans().stream().anyMatch(s -> s.end().noteIndex() == 2
                && s.placement() == ScoreSlurSpan.Placement.BELOW));
        Arrays.fill(ink, 0, 60 * w, (byte) 255);
        assertSame(empty, CalibratedGraceSlurs.appendChordGraces(
                empty, 0, notes, heads, staffs, ink, ink.clone(), w, h, Set.of()));
    }
}
