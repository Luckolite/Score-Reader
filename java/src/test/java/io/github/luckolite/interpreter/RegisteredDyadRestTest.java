// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class RegisteredDyadRestTest {
    private static final int W = 140, H = 128, X = 60, Y = 74, GAP = 12;
    private final byte[] gray = new byte[W * H], raw;

    public RegisteredDyadRestTest() {
        Arrays.fill(gray, (byte) 255);
        for (int y = Y - 3 * GAP; y <= Y + GAP; y += GAP)
            Arrays.fill(gray, y * W, (y + 1) * W, (byte) 0);
        rest(gray, X, Y);
        raw = gray.clone();
    }

    private void rest(byte[] plane, int x, int y) {
        for (int j = y - 8; j < y; j++)
            Arrays.fill(plane, j * W + x - 7, j * W + x + 3, (byte) 0);
        for (int t = 1; t < GAP - 1; t++)
            plane[(y + t) * W + x - Math.round(.66f * t)] = 0;
    }

    private ScoreRestEvent read() throws Exception {
        var method = OmrScoreInterpreter.class.getDeclaredMethod("registeredDyadRest",
                byte[].class, byte[].class, int.class, int.class, float.class, float.class,
                float.class, float.class, float.class, float.class, int.class, MeasureRegion.class);
        method.setAccessible(true);
        return (ScoreRestEvent) method.invoke(null, gray, raw, W, H, (float) GAP,
                24f, 108f, 16f, (float) Y - GAP - 3, 0f, 0, new MeasureRegion(0, 1, 0, 1));
    }

    @Test public void shortStemNeedsOneAttachedHookWithOpenInteriorInBothPlanes() throws Exception {
        var method = OmrScoreInterpreter.class.getDeclaredMethod("singleDyadHook",
                byte[].class, byte[].class, int.class, int.class, int.class, float.class, float.class);
        method.setAccessible(true);
        Arrays.fill(gray, (byte) 255);
        int top = 18;
        for (int row = 0; row < 4 * GAP; row++) {
            int at = (top + row) * W + X;
            gray[at] = 0;
            if (row >= GAP && row <= GAP + 3) Arrays.fill(gray, at, at + 11, (byte) 0);
            if (row > GAP + 3 && row < 3 * GAP) gray[at + 10] = 0;
        }
        byte[] source = gray.clone();
        assertTrue((boolean) method.invoke(null, gray, source, W, top, X, 0f, (float) GAP));
        for (int row = 19; row <= 23; row++) {
            int at = (top + row) * W + X;
            Arrays.fill(source, at, at + 11, (byte) 0);
        }
        assertFalse((boolean) method.invoke(null, gray, source, W, top, X, 0f, (float) GAP));
        assertFalse((boolean) method.invoke(null, source, gray, W, top, X, 0f, (float) GAP));
        Arrays.fill(source, (byte) 255);
        assertFalse((boolean) method.invoke(null, gray, source, W, top, X, 0f, (float) GAP));
    }

    @Test public void displacedUnlabelledBodyOnLocalRules() throws Exception {
        var rest = read();
        assertNotNull(rest);
        assertEquals(X / (float) W, rest.positionInMeasure(), .02);
        assertEquals(.5, rest.durationBeats(), 0);
    }

    @Test public void oneMissingRuleRejectsUnsupportedTail() throws Exception {
        Arrays.fill(raw, (Y + GAP) * W, (Y + GAP + 1) * W, (byte) 255);
        assertNull(read());
    }

    @Test public void matchingTailsWithoutStaffAreInsufficient() throws Exception {
        for (int y = Y - 3 * GAP; y <= Y + GAP; y += GAP) {
            Arrays.fill(raw, y * W, (y + 1) * W, (byte) 255);
            Arrays.fill(gray, y * W, (y + 1) * W, (byte) 255);
        }
        assertNull(read());
    }

    @Test public void secondaryBulbMustNotBeLost() throws Exception {
        rest(gray, X + 5, Y - GAP);
        rest(raw, X + 5, Y - GAP);
        assertNull(read());
    }

    @Test public void noChoiceBetweenTwoCandidates() throws Exception {
        rest(raw, X + 28, Y);
        rest(gray, X + 28, Y);
        assertNull(read());
    }

    @Test public void rawAndPreparedMustAgree() throws Exception {
        for (int y = Y + 1; y < Y + GAP; y++) Arrays.fill(raw, y * W, (y + 1) * W, (byte) 255);
        assertNull(read());
    }

    private float registeredGap(float nominal) throws Exception {
        var method = OmrScoreInterpreter.class.getDeclaredMethod("dyadRuleGap", byte[].class, byte[].class,
                int.class, int.class, float.class, float.class, float.class, float.class, float.class, int.class);
        method.setAccessible(true);
        return (Float) method.invoke(null, gray, raw, W, H, 17f, (float) Y + GAP, 117f, nominal, 0f, 0);
    }

    @Test public void localSpacingFollowsTheThreeRules() throws Exception {
        assertEquals(GAP, registeredGap(14), .01);
    }

    @Test public void isolatedStreakAndMissingRuleCannotResetScale() throws Exception {
        Arrays.fill(raw, Y * W, (Y + 1) * W, (byte) 255);
        Arrays.fill(raw, Y * W + X, Y * W + X + 20, (byte) 0);
        assertEquals(0, registeredGap(14), 0);
    }

    @Test public void differentRuleSpacingAcrossPlanesRejectsScale() throws Exception {
        Arrays.fill(raw, (byte) 255);
        for (int y = Y + GAP; y >= Y - 3 * GAP; y -= 15)
            Arrays.fill(raw, y * W, (y + 1) * W, (byte) 0);
        assertEquals(0, registeredGap(14), 0);
    }

    @Test public void shadedPaperRetainsBulbAndTail() throws Exception {
        for (int k = 0; k < raw.length; k++) raw[k] = raw[k] == 0 ? (byte) 32 : (byte) 145;
        assertFalse(OmrMeasurePostProcessor.isolatedEighthInk(raw, W, X, Y, GAP));
        assertNotNull(read());
    }

    @Test public void shadowCannotSubstituteForRawStaffLines() throws Exception {
        Arrays.fill(raw, (byte) 145);
        rest(raw, X, Y);
        assertEquals(0, registeredGap(14), 0);
        assertNull(read());
    }

    @Test public void shadedPaperWithoutRawTailRemainsAmbiguous() throws Exception {
        for (int k = 0; k < raw.length; k++) raw[k] = raw[k] == 0 ? (byte) 32 : (byte) 145;
        for (int y = Y + 1; y < Y + GAP; y++) Arrays.fill(raw, y * W, (y + 1) * W, (byte) 145);
        assertNull(read());
    }

    @Test public void fourthRuleCanTouchOnlyTheTopRowOfTheBlankProbe() throws Exception {
        int top = Y - Math.round(GAP * 1.75f);
        for (var p : List.of(raw, gray)) {
            Arrays.fill(p, top * W, (top + 1) * W, (byte) 0);
            assertFalse(OmrMeasurePostProcessor.isolatedEighthInk(p, W, X, Y, GAP));
            assertTrue(OmrMeasurePostProcessor.isolatedEighthInk(p, W, X, Y, GAP, 1, 0));
            Arrays.fill(p, (top + 1) * W, (top + 2) * W, (byte) 0);
            assertFalse(OmrMeasurePostProcessor.isolatedEighthInk(p, W, X, Y, GAP, 1, 0));
        }
    }

    @Test public void shortMarkAtProbeEdgeIsNotAStaffRule() {
        int top = Y - Math.round(GAP * 1.75f);
        Arrays.fill(gray, top * W + X - 6, top * W + X + 5, (byte) 0);
        assertFalse(OmrMeasurePostProcessor.isolatedEighthInk(gray, W, X, Y, GAP, 1, 0));
    }

    private int registeredLabels(boolean labelled, boolean rules, boolean moving, int rise) throws Exception {
        int width = 180, height = 140;
        byte[] ink = new byte[width * height], labels = new byte[width * height];
        Arrays.fill(ink, (byte) 255);
        for (int y = 58; y <= 98; y += 10)
            if (rules || y != 88) Arrays.fill(ink, y * width, (y + 1) * width, (byte) 0);
        for (int x : new int[] {30, 90}) {
            for (int y = 63; y <= 66; y++)
                Arrays.fill(ink, y * width + x - 3, y * width + x + 5, (byte) 0);
            for (int y = 74; y <= 77; y++)
                Arrays.fill(ink, y * width + x - 5, y * width + x + 2, (byte) 0);
            for (int t = 2; t <= 6; t++) {
                int k = (80 + t) * width + x - Math.round(t * .7f);
                ink[k] = 0;
                if (labelled) labels[k] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
        }
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        var printed = new java.util.ArrayList<Object>();
        var recovered = new java.util.ArrayList<ScoreRestEvent>();
        for (int x : new int[] {60,120}) {
            for (int y : new int[] {x == 120 ? 98 - rise : 98, 110}) {
                int step = y == 110 ? -2 : x == 120 && moving ? 1 : 0;
                var n = new ScoreNoteEvent(0, x / (float) width, step, 0, 1,
                        y / (float) height, false, 0, 1, 2, 0, 1, 0, 0, 30).withStemDirection(1);
                notes.add(n);
                printed.add(IncomingTieGridScenes.make("DetectedNote", n,
                        IncomingTieGridScenes.make("Component", 120, x - 7, x + 7, y - 4, y + 4, (float) x, (float) y),
                        12f));
            }
        }
        var method = OmrScoreInterpreter.class.getDeclaredMethod("dyadRestPair",
                List.class, List.class, int.class, int.class, MeasureRegion.class, List.class,
                List.class, byte[].class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        method.invoke(null, printed, notes, 0, 4, new MeasureRegion(0, 1, 0, 1),
                List.of(), recovered, labels, ink, ink.clone(), width, height);
        return recovered.size();
    }

    @Test public void labelledTailBelowTextUsesMeasuredRules() throws Exception {
        assertEquals(2, registeredLabels(true, true, false, 0));
        assertEquals(0, registeredLabels(false, true, false, 0));
        assertEquals(0, registeredLabels(true, false, false, 0));
    }

    @Test public void movingUpperNeedsBothDisplacementAndRegisteredRules() throws Exception {
        assertEquals(2, registeredLabels(true, true, true, 6));
        assertEquals(0, registeredLabels(true, true, true, 0));
        assertEquals(0, registeredLabels(true, false, true, 6));
    }

    private int splitIndex(boolean broken, boolean twoConflicts) throws Exception {
        int width = 180, height = 140;
        byte[] ink = new byte[width * height];
        Arrays.fill(ink, (byte) 255);
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        var printed = new java.util.ArrayList<Object>();
        for (int x : new int[] {60, 120}) {
            for (int y : new int[] {98, 110}) {
                var note = new ScoreNoteEvent(0, x / (float) width, y == 98 ? 0 : -2, 0, 1,
                        y / (float) height, false, 0, 1, 2, 0, 1, 0, 0, 30).withStemDirection(1);
                if (y == 110 && (x == 60 || twoConflicts)) note = note.withBeamAndStem(0, 1, 1);
                notes.add(note);
                printed.add(IncomingTieGridScenes.make("DetectedNote", note,
                        IncomingTieGridScenes.make("Component", 120, x - 7, x + 7, y - 4, y + 4, (float) x, (float) y),
                        12f));
            }
            for (int y = 59; y <= 110; y++) ink[y * width + x + 4] = 0;
        }
        for (int y = 56; y <= 62; y++)
            Arrays.fill(ink, y * width + 64, y * width + 125, (byte) 0);
        byte[] raw = ink.clone();
        if (broken) for (int y = 56; y <= 62; y++)
            Arrays.fill(raw, y * width + 78, y * width + 109, (byte) 255);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("splitDyadLevel",
                List.class, List.class, int.class, int.class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        return (int) method.invoke(null, printed, notes, 0, 4, ink, raw, width, height);
    }

    @Test public void sharedInsetStemsRequireContinuousRailAndOnlyOneConflict() throws Exception {
        assertEquals(1, splitIndex(false, false));
        assertEquals(-1, splitIndex(true, false));
        assertEquals(-1, splitIndex(false, true));
    }

    @Test public void preparedBridgeAtOnePlaneMustNotInventAUpright() {
        for (int y : new int[]{Y - 13, Y - 11, Y - 10, Y - 9, Y - 14})
            gray[y * W + X] = 114;
        assertFalse(OmrMeasurePostProcessor.isolatedEighthInk(gray, W, X, Y, GAP, 1, 0));
        assertTrue(OmrMeasurePostProcessor.isolatedEighthInk(gray, W, X, Y, GAP, 1, 0, raw));
        assertFalse(OmrMeasurePostProcessor.isolatedEighthInk(gray, W, X, Y, GAP, 1, 0, gray.clone()));
        for (int y = Y - 14; y <= Y - 9; y++) gray[y * W + X] = 0;
        assertFalse(OmrMeasurePostProcessor.isolatedEighthInk(gray, W, X, Y, GAP, 1, 0, raw));
    }

    private List<?> centeredAlias(int area, boolean shifted, boolean partner) throws Exception {
        var notes = new java.util.ArrayList<Object>();
        for (int x : new int[]{82, 102, 122}) {
            boolean alias = x == 102;
            int[] rows = alias ? new int[]{70} : new int[]{86, 98};
            for (int y : rows) {
                int step = alias ? 4 : y == 98 ? -2 : shifted && x == 122 ? 1 : 0;
                var n = new ScoreNoteEvent(0, x / (float) W, step, 0, 1, y / (float) H, false, 0,
                        alias ? 0 : 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, alias ? 1f : 0f)
                        .withStemDirection(alias ? 0 : 1);
                notes.add(IncomingTieGridScenes.make("DetectedNote", n,
                        IncomingTieGridScenes.make("Component", alias ? area : 100, x - 4, x + 4,
                                y - 3, y + 3, (float) x, (float) y), 12f));
            }
        }
        var m = OmrScoreInterpreter.class.getDeclaredMethod("dyadBulbRest", notes.get(2).getClass(),
                List.class, List.class, List.class, byte[].class, byte[].class, int.class, int.class);
        m.setAccessible(true);
        rest(gray, 106, Y);
        if (partner) rest(raw, 106, Y);
        return (List<?>) m.invoke(null, notes.get(2), notes, List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(), gray, raw, W, H);
    }

    @Test public void tinyInnerMarkRequiresTwoRegisteredRests() throws Exception {
        assertNull(centeredAlias(36, false, false));
        assertNull(centeredAlias(90, false, true));
        assertNull(centeredAlias(36, true, true));
        assertEquals(2, centeredAlias(36, false, true).size());
    }

    @Test public void highOrDoubleFlaggedBulbNeedsBothPrintedRests() throws Exception {
        var bars = List.of(new MeasureRegion(0, 1, 0, 1));
        for (int level : new int[]{1, 2}) {
            var mark = candidate(58, Y - 6, level == 1 ? 6 : 3, level, false, 0);
            var notes = List.of(mark, candidate(82, 92, 1, 1, false), candidate(82, 110, -2, 1, false),
                    candidate(120, 92, 1, 1, false), candidate(120, 110, -2, 1, false));
            var method = OmrScoreInterpreter.class.getDeclaredMethod("dyadBulbRest", mark.getClass(),
                    List.class, List.class, List.class, byte[].class, byte[].class, int.class, int.class);
            method.setAccessible(true);
            assertNull(method.invoke(null, mark, notes, bars, List.of(), gray, raw, W, H));
            var first = gray.clone();
            var second = raw.clone();
            rest(first, 106, Y);
            assertNull(method.invoke(null, mark, notes, bars, List.of(), first, second, W, H));
            rest(second, 106, Y);
            var matched = (List<?>) method.invoke(null, mark, notes, bars, List.of(), first, second, W, H);
            assertNotNull(matched);
            assertEquals(2, matched.size());
        }
    }

    private ScoreRestEvent bulb(int direction, int alteration, boolean single, boolean existing, boolean partner) throws Exception {
        var notes = new java.util.ArrayList<Object>();
        for (int x : new int[] {56, 82, 120}) {
            int[] rows = x == 56 ? new int[] {68} : single && x == 120 ? new int[] {87} : new int[] {92, 110};
            for (int y : rows) {
                var n = new ScoreNoteEvent(0, x / (float) W, x == 56 ? 3 : y == 92 ? 1 : -2, 0, 1,
                        y / (float) H, false, 0, 1, x == 56 ? alteration : ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                        0, 1, 0, 0, 30).withStemDirection(x == 56 ? direction : 1);
                notes.add(IncomingTieGridScenes.make("DetectedNote", n,
                        IncomingTieGridScenes.make("Component", 60, x - 5, x + 5, y - 4, y + 4, (float) x, (float) y),
                        12f));
            }
        }
        var rest = new ScoreRestEvent(0, X / (float) W, Y / (float) H, .13f, 0, 1, .5);
        var m = OmrScoreInterpreter.class.getDeclaredMethod("dyadBulbRest", notes.get(0).getClass(),
                List.class, List.class, List.class, byte[].class, byte[].class, int.class, int.class);
        m.setAccessible(true);
        if (partner) rest(gray, 106, Y);
        if (partner) rest(raw, 106, Y);
        var hits = (List<?>) m.invoke(null, notes.get(0), notes, List.of(new MeasureRegion(0, 1, 0, 1)),
                existing ? List.of(rest) : List.of(), gray, raw, W, H);
        if (hits == null) return null;
        assertEquals(2, hits.size());
        return (ScoreRestEvent) hits.get(0);
    }

    @Test public void stemlessBulbBesideDyadsCanBeARest() throws Exception {
        var hit = bulb(0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, false, false, true);
        assertNotNull(hit);
        assertEquals(.5, hit.durationBeats(), 0);
        assertEquals(X / (float) W, hit.positionInMeasure(), .02);
    }

    @Test public void preserveOwnedSignsStemsAndIncompleteVoices() throws Exception {
        assertNull(bulb(1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, false, false, true));
        assertNull(bulb(0, ScoreNoteEvent.ACCIDENTAL_SHARP, false, false, true));
        assertNull(bulb(0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, true, false, true));
        assertNull(bulb(0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, false, true, true));
    }

    @Test public void requireComplementaryRest() throws Exception {
        assertNull(bulb(0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, false, false, false));
    }

    @Test public void bulbAloneCannotRemoveANote() throws Exception {
        for (int y = Y + 1; y < Y + GAP; y++) Arrays.fill(raw, y * W, (y + 1) * W, (byte) 255);
        assertNull(bulb(0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, false, false, true));
    }

    private ScorePageInterpretation beamedRest(double duration, boolean leading, int thickness, boolean broken) {
        int width = 220, height = 170;
        byte[] ink = new byte[width * height];
        Arrays.fill(ink, (byte) 255);
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        for (int x : new int[] {64, 134}) {
            for (int y : new int[] {112, 80}) {
                var n = new ScoreNoteEvent(0, x / (float) width, (112 - y) / 8, 0, 1, y / (float) height,
                        false, 0, 1, 2, 0).withStemDirection(1);
                if (x == 64) n = n.withFollowingRest(.5f).withLeadingRest(leading ? .5f : 0);
                notes.add(n);
                for (int j = y - 4; j <= y + 4; j++)
                    Arrays.fill(ink, j * width + x - 8, j * width + x + 9, (byte) 0);
            }
            for (int j = 28; j <= 112; j++) ink[j * width + x + 8] = 0;
        }
        var rest = new ScoreRestEvent(0, .46f, .47f, .2f, 0, 1, duration);
        var opening = new ScoreRestEvent(0, .12f, .47f, .2f, 0, 1, .5);
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withRests(leading ? List.of(opening, rest) : List.of(rest))
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), List.of(), List.of()));
        for (int j = 27; j < 27 + thickness; j++)
            Arrays.fill(ink, j * width + 72, j * width + 143, (byte) 0);
        var raw = ink.clone();
        if (broken) for (int j = 27; j < 27 + thickness; j++)
            Arrays.fill(raw, j * width + 89, j * width + 128, (byte) 255);
        return PrintedBeamCompletion.apply(score, ink, raw, width, height,
                List.of(new PlayingTechniqueDetector.Staff(48, 112, 16, 0, 1)));
    }

    @Test public void continuousEighthRailCanCrossLiteralRest() {
        var score = beamedRest(.5, true, 9, false);
        assertEquals(2, score.rests().size());
        assertEquals(1, score.beamSource().groups().size());
        assertEquals(List.of(1), score.beamSource().groups().get(0).bridges());
    }

    @Test public void brokenRailCannotCrossRest() {
        assertTrue(beamedRest(.5, true, 9, true).beamSource().groups().isEmpty());
    }

    @Test public void thinRuleCannotCrossRest() {
        assertTrue(beamedRest(.5, true, 1, false).beamSource().groups().isEmpty());
    }

    @Test public void differentRestValueOrMissingOpeningBlocksTransfer() {
        assertTrue(beamedRest(.25, true, 9, false).beamSource().groups().isEmpty());
        assertTrue(beamedRest(.5, false, 9, false).beamSource().groups().isEmpty());
    }

    private Object candidate(int x, int y, int step, int stem, boolean tied) throws Exception {
        return candidate(x, y, step, stem, tied, stem);
    }

    private Object candidate(int x, int y, int step, int stem, boolean tied, int direction) throws Exception {
        var note = new ScoreNoteEvent(0, x / (float) W, step, 0, 1, y / (float) H, tied)
                .withBeamAndStem(stem, direction, stem == 0 ? 1 : 0);
        var head = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var component = head.getDeclaredConstructors()[0];
        component.setAccessible(true);
        var wrap = Class.forName(OmrScoreInterpreter.class.getName() + "$DetectedNote")
                .getDeclaredConstructor(ScoreNoteEvent.class, head, float.class);
        wrap.setAccessible(true);
        return wrap.newInstance(note, component.newInstance(35, x - 4, x + 4, y - 3, y + 3, (float) x, (float) y), (float) GAP);
    }

    private List<Object> groups() throws Exception {
        java.util.ArrayList<Object> group = new java.util.ArrayList<>();
        for (int x : new int[]{27, 87}) {
            group.add(candidate(x, Y - 6, 3, 0, false));
            group.add(candidate(x + 28, Y + 12, 0, 1, false));
            group.add(candidate(x + 28, Y + 24, -2, 1, false));
        }
        return group;
    }

    private int pair(List<Object> group, List<ScoreRestEvent> prior, byte[] second) throws Exception {
        return pair(group,prior,second,true);
    }

    private int pair(List<Object> group, List<ScoreRestEvent> prior, byte[] second, boolean aliases) throws Exception {
        var method = OmrScoreInterpreter.class.getDeclaredMethod("pairedRestBulbs",
                List.class, List.class, List.class, List.class, CompactRestArbitration.class, java.util.Map.class,
                List.class, List.class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        var removed = new java.util.ArrayList<>();
        var found = new java.util.ArrayList<ScoreRestEvent>();
        var event = group.get(0).getClass().getDeclaredMethod("event");
        event.setAccessible(true);
        var result = new java.util.ArrayList<ScoreNoteEvent>();
        for (var detected : group) result.add((ScoreNoteEvent) event.invoke(detected));
        method.invoke(null, group, result, List.of(new MeasureRegion(0, 1, 0, 1)), prior, CompactRestArbitration.empty(),
                java.util.Map.of(), removed, found, gray, second, W, H);
        assertEquals(aliases ? found.size() : 0, removed.size());
        if (!removed.isEmpty()) assertEquals(List.of(group.get(0), group.get(3)), removed);
        return found.size();
    }

    private void drawPair() {
        Arrays.fill(gray, (byte) 255);
        for (int y = Y - 3 * GAP; y <= Y + GAP; y += GAP)
            Arrays.fill(gray, y * W, (y + 1) * W, (byte) 0);
        rest(gray, 27, Y);
        rest(gray, 87, Y);
    }

    @Test public void bothMistakenHeadsMustBeConfirmedTogether() throws Exception {
        drawPair();
        assertEquals(2, pair(groups(), List.of(), gray.clone()));
        assertEquals(0, pair(groups(), List.of(), gray));
        for (int x : new int[]{27, 87}) {
            byte[] partial = gray.clone();
            for (int y = Y + 1; y < Y + GAP; y++)
                Arrays.fill(partial, y * W + x - 9, y * W + x + 4, (byte) 255);
            assertEquals(0, pair(groups(), List.of(), partial));
        }
    }

    @Test public void conflictingNotesAndExistingRestsRemainIntact() throws Exception {
        drawPair();
        var group = groups();
        assertEquals(0, pair(group, List.of(new ScoreRestEvent(0, .4f, .5f, .1f, 0, 1, .5)), gray.clone()));
        group.add(candidate(90, 60, 6, 1, false));
        assertEquals(0, pair(group, List.of(), gray.clone()));
        group = groups();
        group.set(3, candidate(87, Y - 6, 3, 0, true));
        assertEquals(0, pair(group, List.of(), gray.clone()));
        group.set(3, candidate(87, Y - 6, 3, 1, false));
        assertEquals(0, pair(group, List.of(), gray.clone()));
    }

    private int chordGap(boolean broken, boolean duplicate, boolean separate) throws Exception {
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        var printed = new java.util.ArrayList<Object>();
        for (int step : new int[]{6, -1, -5, 9, 4}) {
            boolean first = notes.size() < 3;
            float x = first ? 30 + 1.5f * notes.size() : 96;
            if (separate && step == -5) x += GAP;
            int y = Y + GAP - step * GAP / 2;
            var note = new ScoreNoteEvent(0, x / W, step, 0, 1, y / (float) H,
                    false, 0, first ? 1 : 0, 2, first ? 0 : 1, 1, 0, 0, 30)
                    .withStemDirection(first ? 1 : -1);
            notes.add(note);
            printed.add(IncomingTieGridScenes.make("DetectedNote", note, IncomingTieGridScenes.make(
                    "Component", 120, (int) x - 8, (int) x + 8, y - 5, y + 5, x, (float) y), (float) GAP));
        }
        if (broken) Arrays.fill(raw, (Y + 1) * W, (Y + GAP) * W, (byte) 255);
        var existing = duplicate ? List.of(new ScoreRestEvent(0, X / (float) W,
                Y / (float) H, .16f, 0, 1, .5)) : List.<ScoreRestEvent>of();
        var recovered = new java.util.ArrayList<ScoreRestEvent>();
        var method = OmrScoreInterpreter.class.getDeclaredMethod("dyadRestPairs", List.class,
                List.class, List.class, List.class, List.class, byte[].class, byte[].class, byte[].class,
                int.class, int.class, java.util.Map.class);
        method.setAccessible(true);
        method.invoke(null, printed, notes, List.of(new MeasureRegion(0, 1, 0, 1)),
                existing, recovered, new byte[gray.length], gray, raw, W, H, new java.util.IdentityHashMap<>());
        if (!recovered.isEmpty()) {
            for (int i = 0; i < notes.size(); i++)
                assertEquals(i < 3 ? 0 : 1, ScoreNoteTiming.beatInMeasure(notes.get(i), notes, 2f), 1e-6);
        }
        return recovered.size();
    }

    @Test public void restSeparatesDifferentSizedChords() throws Exception {
        assertEquals(1, chordGap(false, false, false));
    }

    @Test public void existingRestSeparateAttackOrMissingTailPreventsRecovery() throws Exception {
        assertEquals(0, chordGap(false, true, false));
        assertEquals(0, chordGap(false, false, true));
        assertEquals(0, chordGap(true, false, false));
    }

    @Test public void aBeamCannotSupplyTheSecondFlagOfAnIsolatedRest() throws Exception {
        var method = OmrScoreInterpreter.class.getDeclaredMethod("reconcileDyadRestValues",
                List.class, List.class, List.class, byte[].class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        var notes = new java.util.ArrayList<Object>();
        for (int x : new int[]{38, 89}) {
            for (int y : new int[]{86, 98}) {
                var n = new ScoreNoteEvent(0, x / (float) W, y == 86 ? 0 : -2, 0, 1,
                        y / (float) H, false, 0, 1, 2, 0f).withStemDirection(1);
                notes.add(IncomingTieGridScenes.make("DetectedNote", n,
                        IncomingTieGridScenes.make("Component", 120, x - 7, x + 7, y - 4, y + 4, (float) x, (float) y),
                        (float) GAP));
            }
        }
        var bars = List.of(new MeasureRegion(0, 1, 0, 1));
        var prior = List.of(new ScoreRestEvent(0, X / (float) W, Y / (float) H, .2f, 0, 1, .25));
        assertSame(prior, method.invoke(null, notes, bars, prior, null, gray, raw, W, H));
        rest(gray, 19, Y);
        assertSame(prior, method.invoke(null, notes, bars, prior, null, gray, raw, W, H));
        rest(raw, 19, Y);
        var pair = (List<?>) method.invoke(null, notes, bars, prior, null, gray, raw, W, H);
        assertEquals(2, pair.size());
        for (var item : pair) assertEquals(.5, ((ScoreRestEvent) item).durationBeats(), 0);
        rest(raw, X, Y - GAP);
        assertSame(prior, method.invoke(null, notes, bars, prior, null, gray, raw, W, H));
    }

    @Test public void separateBeamedChordsNeedOnlyOneInteriorRest() throws Exception {
        var method = OmrScoreInterpreter.class.getDeclaredMethod("reconcileDyadRestValues",
                List.class, List.class, List.class, byte[].class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        var bars = List.of(new MeasureRegion(0, 1, 0, 1));
        var notes = List.of(candidate(10, Y + 6, 1, 1, false, 0), candidate(34, Y + 6, 1, 1, false, 0), candidate(34, Y - 6, 3, 1, false, 0),
                candidate(86, Y + 12, 0, 1, false, 0), candidate(86, Y - 12, 4, 1, false, 0));
        // Direction may still be undecided when rest evidence is collected.
        var prior = List.of(new ScoreRestEvent(0, X / (float) W, Y / (float) H, .1f, 0, 1, .25));
        for (var existing : List.of(List.<ScoreRestEvent>of(), prior)) {
            var found = (List<?>) method.invoke(null, notes, bars, existing, null, gray, raw, W, H);
            assertEquals(1, found.size());
            assertEquals(.5, ((ScoreRestEvent) found.get(0)).durationBeats(), 0);
        }
        var inset = List.of(candidate(25, Y + 6, 1, 1, false, 0),
                candidate(38, Y + 6, 1, 1, false, 0), candidate(38, Y - 6, 3, 1, false, 0),
                candidate(86, Y + 12, 0, 1, false, 0), candidate(86, Y - 12, 4, 1, false, 0));
        assertSame(prior, method.invoke(null, inset, bars, prior, null, gray, raw, W, H));
        Arrays.fill(raw, (byte) 255);
        assertSame(prior, method.invoke(null, notes, bars, prior, null, gray, raw, W, H));
    }

    @Test public void uprightChordsNeedTwoIndependentRestsAndContinuousShafts() throws Exception {
        var notes = List.of(candidate(23,110,-2,1,false), candidate(23,86,2,1,false),
                candidate(83,110,-2,1,false), candidate(83,86,2,1,false),
                candidate(83,62,6,1,false));
        for (int x : new int[]{30,90})
            for (int y = 32; y <= 110; y++) gray[y*W+x] = 0;
        assertEquals(0, pair(notes,List.of(),gray.clone(),false));
        rest(gray,114,Y);
        assertEquals(2, pair(notes,List.of(),gray.clone(),false));
        assertEquals(0, pair(notes,List.of(new ScoreRestEvent(0,.4f,.5f,.2f,0,1,.5)),gray.clone(),false));
        byte[] broken = gray.clone();
        broken[96*W+30] = (byte)255;
        assertEquals(0, pair(notes,List.of(),broken,false));
    }

    private List<?> sparse(List<?> chords, List<ScoreRestEvent> prior, byte[] original) throws Exception {
        var method = OmrScoreInterpreter.class.getDeclaredMethod("reconcileDyadRestValues",
                List.class, List.class, List.class, byte[].class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        return (List<?>) method.invoke(null, chords, List.of(new MeasureRegion(.21f,1,0,1)),
                prior, null, gray, original, W, H);
    }

    @Test public void isolatedOpeningRestNeedsBothRastersAndBothChordStems() throws Exception {
        var chords = List.of(candidate(76,Y+18,1,0,false), candidate(76,Y-6,5,0,false),
                candidate(105,Y-6,5,1,false), candidate(105,Y+18,1,1,false));
        for (int shaft : new int[]{83,112}) for (int y = Y-6; y <= Y+18; y++) gray[y*W+shaft] = 0;
        var found = sparse(chords,List.of(),gray.clone());
        assertEquals(1,found.size());
        assertEquals(.5,((ScoreRestEvent) found.get(0)).durationBeats(),0);
        var prior = List.of((ScoreRestEvent) found.get(0));
        assertSame(prior,sparse(chords,prior,gray.clone()));
        assertTrue(sparse(chords,List.of(),new byte[W*H]).isEmpty());
        var blank = gray.clone();
        for (int y = Y-9; y < Y+12; y++) Arrays.fill(blank,y*W+50,y*W+66,(byte)255);
        assertTrue(sparse(chords,List.of(),blank).isEmpty());
        gray[Y*W+83+W*4] = (byte)255;
        assertTrue(sparse(chords,List.of(),gray.clone()).isEmpty());
    }

    @Test public void terminalBarlineMustNotWidenTheQuarterRestProfile() throws Exception {
        var notes = List.of(candidate(34,Y+18,1,1,false),candidate(34,Y-6,5,1,false));
        for (int y = Y-6; y <= Y+18; y++) gray[y*W+41] = 0;
        for (int y = Y-24; y <= Y+24; y++) gray[y*W+138] = 0;
        var prior = List.of(new ScoreRestEvent(0,.86f,Y/(float)H,.27f,0,1,.125));
        assertSame(prior,sparse(notes,prior,gray.clone()));
        for (int y = Y-15; y < Y+11; y++) {
            int span = y < Y-10 ? 1 : y < Y-5 || y > Y+2 ? 4 : 2;
            Arrays.fill(gray,y*W+125-span,y*W+126+span,(byte)0);
        }
        var found = sparse(notes,prior,gray.clone());
        assertEquals(2,found.size());
        assertEquals(.5,((ScoreRestEvent)found.get(0)).durationBeats(),0);
        assertEquals(1,((ScoreRestEvent)found.get(1)).durationBeats(),0);
    }

    @Test public void aTallMaskOverAnEighthNeedsBothPrintedPlanes() throws Exception {
        var staff = new OmrScoreInterpreter.Staff(Y - 3 * GAP, Y + GAP, GAP);
        staff.count = 1;
        var component = IncomingTieGridScenes.make("Component", 147, X - 8, X + 6, Y - 15, Y + 6,
                (float) X, Y - .5f * GAP);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("maskedEighth", component.getClass(),
                List.class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        assertTrue((boolean) method.invoke(null, component, List.of(staff), gray, raw, W, H));
        for (int y = Y + 1; y < Y + GAP; y++)
            Arrays.fill(raw, y * W + X - GAP, y * W + X + GAP, (byte) 255);
        assertFalse((boolean) method.invoke(null, component, List.of(staff), gray, raw, W, H));
    }

    @Test public void aSignBesideAnEighthStillRequiresPaperAlongTheBulb() {
        for (int y = Y - 10; y < Y; y++)
            Arrays.fill(gray, y * W + X + 6, y * W + X + 10, (byte) 0);
        assertFalse(OmrMeasurePostProcessor.isolatedEighthInk(gray, W, X, Y, GAP));
        assertTrue(OmrMeasurePostProcessor.isolatedEighthInk(gray, W, X, Y, GAP, 1, 0, raw, true));
        for (int y = Y - 10; y < Y; y++)
            Arrays.fill(gray, y * W + X + 3, y * W + X + 6, (byte) 0);
        assertFalse(OmrMeasurePostProcessor.isolatedEighthInk(gray, W, X, Y, GAP, 1, 0, raw, true));
    }

    @Test public void isolatedChordNeedsBothRestProfilesInBothPlanes() throws Exception {
        var notes = List.of(candidate(58,74,2,2,false,-1), candidate(58,56,5,2,false,-1),
                candidate(58,44,7,2,false,-1));
        var bar = new MeasureRegion(16f/W,115f/W,0,1);
        var proof = OmrScoreInterpreter.class.getDeclaredMethod("restsAroundChord",List.class,
                MeasureRegion.class,List.class,byte[].class,byte[].class,int.class,int.class);
        proof.setAccessible(true);
        Arrays.fill(gray, (byte)255);
        for (int y=38; y<=86; y+=GAP) Arrays.fill(gray,y*W,(y+1)*W,(byte)0);
        rest(gray,90,62);
        var blank = gray.clone();
        for (int y=47; y<73; y++) {
            int span = y<52 ? 1 : y<57 || y>64 ? 4 : 2;
            Arrays.fill(gray,y*W+33-span,y*W+34+span,(byte)0);
        }
        assertEquals(List.of(),proof.invoke(null,notes,bar,List.of(),gray,blank,W,H));
        var pair = (List<?>)proof.invoke(null,notes,bar,List.of(),gray,gray.clone(),W,H);
        assertEquals(2,pair.size());
        assertEquals(1,((ScoreRestEvent)pair.get(0)).durationBeats(),0);
        assertEquals(.5,((ScoreRestEvent)pair.get(1)).durationBeats(),0);
        assertEquals(List.of(),proof.invoke(null,notes,bar,pair,gray,gray.clone(),W,H));
    }

    @Test public void mixedRailsNeedAnIndependentRestAtTheStemlessMask() throws Exception {
        var mark = candidate(58,Y-6,5,2,false,0);
        var notes = List.of(candidate(27,92,1,1,false),candidate(27,110,-2,1,false),mark,
                candidate(80,80,3,2,false,1),candidate(80,98,0,2,false,1));
        var method = OmrScoreInterpreter.class.getDeclaredMethod("dyadBulbRest",mark.getClass(),
                List.class,List.class,List.class,byte[].class,byte[].class,int.class,int.class);
        method.setAccessible(true);
        var bars = List.of(new MeasureRegion(0,1,0,1));
        var anchor = List.of(new ScoreRestEvent(0,.08f,.5f,.2f,0,1,.25));
        var found = (List<?>)method.invoke(null,mark,notes,bars,anchor,gray,raw,W,H);
        assertEquals(1,found.size());
        assertEquals(.5,((ScoreRestEvent)found.get(0)).durationBeats(),0);
        assertNull(method.invoke(null,mark,notes,bars,List.of(),gray,raw,W,H));
        assertNull(method.invoke(null,mark,notes.subList(0,4),bars,anchor,gray,raw,W,H));
        Arrays.fill(raw,(byte)255);
        assertNull(method.invoke(null,mark,notes,bars,anchor,gray,raw,W,H));
    }

    @Test public void companionRequiresTheSameBulbAndTwoIntactPlanes() {
        var c = new OmrScoreInterpreter.RestCrossing(X - 4 * GAP, Y, GAP);
        for (int i = 0; i < raw.length; i++) if (raw[i] != 0) raw[i] = (byte)170;
        assertTrue(OmrScoreInterpreter.companionBulb(gray, raw, W, H, X - 2, Y - 6, c));
        assertFalse(OmrScoreInterpreter.companionBulb(gray, raw, W, H, X - 2, Y + 2, c));
        Arrays.fill(raw, (byte)255);
        assertFalse(OmrScoreInterpreter.companionBulb(gray, raw, W, H, X - 2, Y - 6, c));
    }

    @Test public void restTipNeedsWholeGlyphInBothImages() {
        assertFalse(tip(X - 2, Y - 6));
        var c = OmrScoreInterpreter.restAboveTail(gray, raw, W, H, X - 4, Y + 6, GAP);
        assertNotNull(c);
        assertTrue(c.coversBulb(X - 2, Y - 6));
        assertFalse(c.coversBulb(X + 12, Y - 6));
        assertTrue(tip(X - 4, Y + 6));
        assertFalse(tip(X - 21, Y + 6));
        assertFalse(tip(4, Y));
        for (int y = Y + 1; y < Y + GAP; y++)
            Arrays.fill(raw, y * W, (y + 1) * W, (byte) 255);
        assertFalse(tip(X - 4, Y + 6));
    }

    @Test public void restTipRejectedOnMissingStaffOrSecondBulb() {
        Arrays.fill(raw, (Y + GAP) * W, (Y + GAP + 1) * W, (byte) 255);
        assertFalse(tip(X - 2, Y - 6));
        System.arraycopy(gray, 0, raw, 0, gray.length);
        rest(gray, X + 5, Y - GAP);
        rest(raw, X + 5, Y - GAP);
        assertFalse(tip(X - 4, Y + 6));
    }

    private boolean tip(int x, int y) {
        return OmrScoreInterpreter.restAboveTail(gray, raw, W, H, x, y, GAP) != null;
    }

    private List<ScoreRestEvent> alternating(int[] steps, boolean reverse, List<ScoreRestEvent> prior) throws Exception {
        return alternating(steps, reverse, prior, 1);
    }

    private List<ScoreRestEvent> alternating(int[] steps, boolean reverse, List<ScoreRestEvent> prior,
            int terminalBeam) throws Exception {
        var printed = new java.util.ArrayList<>();
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        var recovered = new java.util.ArrayList<ScoreRestEvent>();
        for (int i = 0; i < steps.length; i++) {
            int x = i < 2 ? 22 : 76;
            int step = steps[i];
            int y = Y + GAP - step * GAP / 2 + (step < 0 ? 4 : 0);
            var n = new ScoreNoteEvent(0, x / (float) W, step, 0, 1, y / (float) H, false, 0,
                    1, 2, 0, 1, 0, 0, 30).withStemDirection(reverse && i == 0 ? -1 : 1);
            if (terminalBeam == 2 && i == 2) n = n.withBeamAndStem(2, 1, 0);
            if (terminalBeam == 0 && i == 4) n = n.withBeamAndStem(0, 1, 1);
            if (!prior.isEmpty() && i >= 2) n = n.withFollowingRest(.5f);
            notes.add(n);
            printed.add(IncomingTieGridScenes.make("DetectedNote", n,
                    IncomingTieGridScenes.make("Component", 120, x - 7, x + 7, y - 4, y + 4, (float) x, (float) y),
                    (float) GAP));
        }
        var method = OmrScoreInterpreter.class.getDeclaredMethod("alternatingChordRests", List.class, List.class,
                int.class, int.class, MeasureRegion.class, List.class, List.class,
                byte[].class, byte[].class, int.class, int.class, java.util.Map.class);
        method.setAccessible(true);
        boolean accepted = (boolean) method.invoke(null, printed, notes, 0, steps.length,
                new MeasureRegion(0, 1, 0, 1), prior, recovered, gray, raw, W, H, new java.util.IdentityHashMap<>());
        for (int i = 0; i < notes.size(); i++)
            assertEquals(accepted || i >= 2 && !prior.isEmpty() ? .5 : 0, notes.get(i).followingRestBeats(), 0);
        if (accepted) for (var n : notes) {
            assertEquals(1, n.beamCount());
            assertEquals(0, n.unbeamedDurationBeats(), 0);
        }
        return recovered;
    }

    @Test public void alternatingStacksUseMatchingStepsRegardlessOfHeadOrder() throws Exception {
        rest(gray, 114, Y);
        rest(raw, 114, Y);
        int[] steps = {0, -4, -4, 0, 4};
        var pair = alternating(steps, false, List.of());
        assertEquals(2, pair.size());
        assertEquals(pair, alternating(new int[]{-4, 0, 4, 0, -4}, false, List.of()));
        assertEquals(List.of(pair.get(0)), alternating(steps, false, List.of(pair.get(1))));
        assertTrue(alternating(steps, false, pair).isEmpty());
        assertTrue(alternating(steps, false, List.of(pair.get(0))).isEmpty());
        assertTrue(alternating(steps, true, List.of()).isEmpty());
        assertTrue(alternating(new int[]{0, -4, -2, 0, 4}, false, List.of()).isEmpty());
        assertTrue(alternating(new int[]{0, -4, -4, 0, 0}, false, List.of()).isEmpty());
    }

    @Test public void oneVisibleRestCannotFillBothGaps() throws Exception {
        int[] steps = {0, -4, -4, 0, 4};
        assertTrue(alternating(steps, false, List.of()).isEmpty());
        rest(gray, 114, Y);
        assertTrue(alternating(steps, false, List.of()).isEmpty());
    }

    @Test public void mixedStackNeedsOneAttachedFlagAcrossBothPlanes() throws Exception {
        rest(gray, 114, Y);
        int[] steps = {0, -4, 5, 0, -4};
        for (int y = 14; y <= 114; y++) {
            int at = y * W + 82;
            Arrays.fill(gray, at - 1, at + 2, (byte) 0);
            if (y >= 26 && y <= 29) Arrays.fill(gray, at, at + 12, (byte) 0);
            if (y >= 30 && y <= 51) gray[at + 11] = 0;
        }
        System.arraycopy(gray, 0, raw, 0, gray.length);
        assertEquals(2, alternating(steps, false, List.of(), 2).size());
        assertEquals(2, alternating(steps, false, List.of(), 0).size());
        for (int y = 31; y <= 37; y++)
            Arrays.fill(raw, y * W + 82, y * W + 94, (byte) 0);
        assertTrue(alternating(steps, false, List.of(), 2).isEmpty());
        System.arraycopy(gray, 0, raw, 0, gray.length);
        for (int y = 88; y <= 98; y++)
            Arrays.fill(raw, y * W + 80, y * W + 85, (byte) 255);
        assertTrue(alternating(steps, false, List.of(), 0).isEmpty());
    }

    private List<?> bracketed(boolean upperTie, boolean lowerTie, List<ScoreNoteEvent> notes,
            int shaftTop, boolean erase) throws Exception {
        Arrays.fill(gray, (byte)255);
        for (int y = 38; y <= 86; y += GAP) Arrays.fill(gray, y * W, (y + 1) * W, (byte)0);
        rest(gray, 24, Y);
        for (int y = shaftTop; y <= 92; y++) gray[y * W + 66] = 0;
        for (int y = 47; y < 73; y++) {
            int span = y < 52 ? 1 : y < 57 || y > 64 ? 4 : 2;
            Arrays.fill(gray, y * W + 121 - span, y * W + 122 + span, (byte)0);
        }
        System.arraycopy(gray, 0, raw, 0, gray.length);
        if (erase) for (int y = 65; y <= 85; y++)
            Arrays.fill(raw, y * W + 13, y * W + 33, (byte)255);
        var group = new java.util.ArrayList<>(List.of(candidate(60,74,2,1,upperTie),
                candidate(60,92,-1,1,lowerTie)));
        var event = group.get(0).getClass().getDeclaredMethod("event");
        event.setAccessible(true);
        notes.clear();
        for (var n : group) notes.add((ScoreNoteEvent)event.invoke(n));
        var method = OmrScoreInterpreter.class.getDeclaredMethod("restsAroundFlaggedDyads",
                List.class, List.class, List.class, List.class, CompactRestArbitration.class,
                java.util.Map.class, List.class, byte[].class, byte[].class, int.class, int.class,
                java.util.Map.class);
        method.setAccessible(true);
        var prior = List.of(new ScoreRestEvent(0,121f/W,62f/H,.26f,0,1,1));
        int width = W + 60;
        var padded = new byte[width * H];
        var second = new byte[width * H];
        Arrays.fill(padded, (byte)255);
        Arrays.fill(second, (byte)255);
        for (int y = 0; y < H; y++) {
            System.arraycopy(gray, y * W, padded, y * width, W);
            System.arraycopy(raw, y * W, second, y * width, W);
        }
        return (List<?>)method.invoke(null, prior, notes, group, List.of(), CompactRestArbitration.empty(),
                java.util.Map.of(), List.of(new MeasureRegion(0,W/(float)width,0,1)), padded, second, width, H, new java.util.IdentityHashMap<>());
    }

    @Test public void shortShaftNeedsTwoPrintedRestProfiles() throws Exception {
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        assertEquals(2, bracketed(false,false,notes,48,false).size());
        assertEquals(1, bracketed(false,false,notes,48,true).size());
        assertEquals(1, bracketed(false,false,notes,61,false).size());
    }

    @Test public void pairedContinuationsNeedAnUnbrokenVoice() throws Exception {
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        assertEquals(1, bracketed(true,true,notes,40,true).size());
        assertTrue(notes.stream().allMatch(ScoreNoteEvent::tiedFromPrevious));
        assertEquals(1, bracketed(true,false,notes,40,false).size());
        assertTrue(notes.get(0).tiedFromPrevious());
        assertEquals(2, bracketed(true,true,notes,40,false).size());
        assertFalse(notes.stream().anyMatch(ScoreNoteEvent::tiedFromPrevious));
    }

    @Test public void slopingRestFrameBelongsOnlyToTheVerifiedPair() {
        var opening = new ScoreRestEvent(0, .10f, .46f, .08f, 0, 1, .5);
        var ending = new ScoreRestEvent(0, .90f, .60f, .12f, 0, 1, 1);
        var frame = new OmrScoreInterpreter.DyadRestPlacement(opening, ending, 50, 50, .19f, 10, 0, 200);
        assertFalse(WrittenRestAttackOwnership.restSharesStemVoice(60, 30, 10, -1));
        assertTrue(frame.sharesVoice(opening, 100, -1));
        assertTrue(frame.sharesVoice(ending, 100, -1));
        assertFalse(frame.sharesVoice(ending, 100, 1));
        assertFalse(frame.sharesVoice(new ScoreRestEvent(0, .10f, .46f, .08f, 0, 1, .5), 100, -1));
    }
    @Test public void cutRestBulbsRequireTwoWrittenRestsAndAnUnbrokenBeam() throws Exception {
        assertEquals(2, recoverBulbs(false, false, false, false));
        assertEquals(2, recoverBulbs(true, false, false, false));
        assertEquals(0, recoverBulbs(true, true, false, false));
        assertEquals(0, recoverBulbs(false, false, true, false));
        assertEquals(0, recoverBulbs(false, false, false, true));
    }

    @Test public void flatRulesVetoAOneStepShiftOfTheSecondDyad() throws Exception {
        Arrays.fill(gray, (byte) 255);
        for (int y = Y - 3 * GAP; y <= Y + GAP; y += GAP)
            Arrays.fill(gray, y * W, (y + 1) * W, (byte) 0);
        var source = gray.clone();
        assertTrue(OmrScoreInterpreter.continuesDyadStaff(gray, source, W, H, 108, Y + GAP, GAP, 0));
        for (int delta : new int[]{-GAP / 2, GAP / 2}) {
            float slope = delta / 48f;
            assertFalse(OmrScoreInterpreter.continuesDyadStaff(gray, source, W, H, 108, Y + GAP + delta, GAP, slope));
        }
    }

    private int recoverBulbs(boolean innerBulb, boolean eraseTail, boolean owned, boolean brokenBeam) throws Exception {
        Arrays.fill(gray, (byte) 255);
        int floor = Y + GAP;
        for (int y = floor - 4 * GAP; y <= floor; y += GAP)
            Arrays.fill(gray, y * W, (y + 1) * W, (byte) 0);
        rest(gray, 34, Y);
        rest(gray, 86, Y);
        for (int y = floor - 3 * GAP - 3; y <= floor - 3 * GAP + 3; y++)
            Arrays.fill(gray, y * W + 66, y * W + 115, (byte) 0);
        for (int x : new int[]{60, 108}) {
            for (int y = floor - 3 * GAP; y <= floor + GAP; y++)
                Arrays.fill(gray, y * W + x + 5, y * W + x + 7, (byte) 0);
            for (int row : new int[]{floor, floor + GAP})
                for (int y = row - 4; y <= row + 4; y++)
                    Arrays.fill(gray, y * W + x - 5, y * W + x + 6, (byte) 0);
        }
        System.arraycopy(gray, 0, raw, 0, gray.length);
        if (eraseTail)
            for (int y = Y + 1; y < floor; y++)
                Arrays.fill(raw, y * W + 74, y * W + 88, (byte) 255);
        if (brokenBeam)
            for (int y = floor - 3 * GAP - 3; y <= floor - 3 * GAP + 3; y++)
                Arrays.fill(raw, y * W + 75, y * W + 102, (byte) 255);
        var components = new java.util.ArrayList<Object>();
        var joined = new java.util.ArrayList<Object>();
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var head = component.getDeclaredConstructor(int.class, int.class, int.class, int.class,
                int.class, float.class, float.class);
        var detection = Class.forName(OmrScoreInterpreter.class.getName() + "$DetectedNote")
                .getDeclaredConstructor(ScoreNoteEvent.class, component, float.class);
        head.setAccessible(true);
        detection.setAccessible(true);
        for (int x : new int[]{31, 60, 60, 83, 108, 108}) {
            boolean bulb = x == 31 || x == 83;
            if (x == 83 && !innerBulb) continue;
            boolean lower = !notes.isEmpty() && notes.get(notes.size() - 1).positionInMeasure() == x / (float) W;
            int y = bulb ? Y - 4 : floor + (lower ? GAP : 0);
            var part = head.newInstance(bulb ? 25 : 100, x - 4, x + 4, y - 3, y + 3, (float)x, (float)y);
            var n = new ScoreNoteEvent(0, x / (float) W, 3, 0, 1, y / (float) H, false, 0).withBeamAndStem(2, 0, 0);
            components.add(part);
            joined.add(detection.newInstance(n, part, (float)GAP));
            notes.add(n);
        }
        var method = OmrScoreInterpreter.class.getDeclaredMethod("releaseDyadRestBulbs", List.class, List.class,
                List.class, List.class, CompactRestArbitration.class, java.util.Map.class, List.class, byte[].class,
                byte[].class, int.class, int.class, java.util.Map.class);
        method.setAccessible(true);
        var policy = owned ? CompactRestArbitration.proved(List.of(components.get(0))) : CompactRestArbitration.empty();
        var rests = (List<?>)method.invoke(null, List.of(), notes, joined, components, policy, java.util.Map.of(),
                List.of(new MeasureRegion(0, 1, 0, 1)), gray, raw, W, H, new java.util.IdentityHashMap<>());
        if (!rests.isEmpty()) {
            assertEquals(List.of(0, -2, 0, -2), notes.stream().map(ScoreNoteEvent::staffStep).toList());
            assertTrue(notes.stream().allMatch(n -> n.beamCount() == 1 && n.stemDirection() == 1));
        } else assertEquals(innerBulb ? 6 : 5, notes.size());
        assertEquals(notes.size(), joined.size());
        assertEquals(notes.size(), components.size());
        return rests.size();
    }

}
