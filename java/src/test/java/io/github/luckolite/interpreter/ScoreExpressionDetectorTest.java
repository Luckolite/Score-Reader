// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static io.github.luckolite.interpreter.ScoreExpressiveEvent.*;

public final class ScoreExpressionDetectorTest {

    private static List<ScoreExpressiveEvent> attackReadings(String first, String second, float dx, float dy) {
        var left = new PlayingTechniqueDetector.Word(first, .28f, 195f / H, .36f, 215f / H);
        var right = new PlayingTechniqueDetector.Word(second, .28f + dx, (195 + dy) / H, .36f + dx, (215 + dy) / H);
        return ScoreExpressionDetector.apply(score(true), List.of(left, right),
                List.of(new PlayingTechniqueDetector.Staff(100, 164, 16, 0, 1)), rails(), W, H)
                .expressiveEvents();
    }

    @Test public void aCenteredRivalUnderAnInterstaffAccentKeepsOwnershipOpen() {
        for (var mark : List.of("sf", "fz", "sfz", "sfp")) {
            var disputed = pairedReading(mark, 175, 164, 142);
            assertEquals(Kind.UNRESOLVED_DIRECTION, disputed.kind());
            assertTrue(disputed.start().isEmpty());
            assertTrue(disputed.targetEventId().isEmpty());
            for (var aligned : List.of(pairedReading(mark, 164, 175, 142),
                    pairedReading(mark, 110, 164, 142), pairedReading(mark, 175, 164, 132))) {
                assertTrue(ScoreExpressionDetector.isAttackAccent(aligned.kind()));
                assertEquals(1, aligned.staffIndex());
                assertTrue(aligned.targetEventId().isPresent());
            }
        }
    }

    @Test public void aCloseAccentNeedsAnIsolatedWordFiveLowerRulesAndAPitchedOwner() {
        for (String mark : List.of("sf", "sfp", "sfz", "fz")) {
            var event = pairedReading(mark, 175, 164, 130);
            assertEquals(1, event.staffIndex());
            assertTrue(event.targetEventId().isPresent());
            for (String problem : List.of("lyrics", "blank", "rails", "remote")) {
                var results = pairedReadings(mark, 175, problem.equals("remote") ? 112 : 164, 130, problem);
                assertFalse(problem, results.stream().anyMatch(e -> e.staffIndex() == 1 && e.start().isPresent()));
            }
        }
    }

    private static ScoreExpressiveEvent pairedReading(String text, int x1, int x2, int floor) {
        var events = pairedReadings(text, x1, x2, floor, "");
        assertEquals(1, events.size());
        return events.get(0);
    }

    private static List<ScoreExpressiveEvent> pairedReadings(
            String text, int x1, int x2, int floor, String problem) {
        int width = 340, height = 216;
        var word = new PlayingTechniqueDetector.Word(text, 160f / width, 98f / height,
                192f / width, 128f / height);
        var ink = new byte[width * height];
        Arrays.fill(ink, (byte) 255);
        for (int i = 0; i < 5; i++)
            for (int y : new int[]{74 - 12 * i, floor + 12 * i})
                Arrays.fill(ink, y * width + 10, y * width + 330, (byte) 20);
        for (int y = 99; y < 128; y++) {
            Arrays.fill(ink, y * width + 163, y * width + 167, (byte) 0);
            Arrays.fill(ink, y * width + 176, y * width + 180, (byte) 0);
        }
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(
                new ScoreNoteEvent(0, x1 / (float) width, 4, 0, 2, 50f / height, false, 0, 0, 0, 1, 1, 0),
                new ScoreNoteEvent(0, x2 / (float) width, 4, 1, 2, (floor + 24f) / height, false, 0, 0, 0, 1, 1, 0)));
        if (problem.equals("rails")) Arrays.fill(ink, (floor + 36) * width, (floor + 37) * width, (byte) 255);
        if (problem.equals("blank")) Arrays.fill(ink, 98 * width, 128 * width, (byte) 255);
        var words = new ArrayList<PlayingTechniqueDetector.Word>();
        words.add(word);
        if (problem.equals("lyrics"))
            words.add(new PlayingTechniqueDetector.Word("la", 195f / width, 98f / height,
                    216f / width, 128f / height));
        return ScoreExpressionDetector.apply(page, words, List.of(
                new PlayingTechniqueDetector.Staff(26, 74, 12, 0, 2),
                new PlayingTechniqueDetector.Staff(floor, floor + 48, 12, 1, 2)), ink, width, height)
                .expressiveEvents();
    }

    @Test public void conflictingAttackWordsDoNotStackOnOnePrintedMark() {
        for (String first : List.of("sf", "sfz", "sfp", "fz")) {
            for (String second : List.of("sf", "sfz", "sfp", "fz")) {
                boolean agree = first.equals(second) || first.endsWith("fz") && second.endsWith("fz");
                var same = attackReadings(first, second, .001f, 1);
                var separate = attackReadings(first, second, .33f, 1);
                assertEquals(agree ? 1 : 2, same.size());
                for (var event : same) {
                    assertEquals(!agree, event.kind() == Kind.UNRESOLVED_DIRECTION);
                    assertEquals(agree, event.start().isPresent());
                    assertEquals(agree, event.targetEventId().isPresent());
                }
                assertEquals(2, separate.size());
                for (var event : separate) assertTrue(ScoreExpressionDetector.isAttackAccent(event.kind()));
            }
        }
        var noisy = attackReadings("sf\\", "fz", 0, 1);
        assertEquals(2, noisy.size());
        assertTrue(noisy.stream().allMatch(e -> e.kind() == Kind.UNRESOLVED_DIRECTION));
        var displaced = attackReadings("sf", "fz", .01f, 14);
        assertEquals(2, displaced.size());
        assertTrue(displaced.stream().allMatch(e -> ScoreExpressionDetector.isAttackAccent(e.kind())));
    }

    @Test public void smallAttackNeedsCompleteRailsAndAnUncontestedWordAndStaff() {
        for (int gap : new int[]{6, 7}) {
            assertEquals(1, smallAttack(gap, 5, "repeat"));
            for (var problem : List.of("lyrics", "rival", "second", "equal", "blank", "left", "missing", "cross"))
                assertEquals(problem, 0, smallAttack(gap, 5, problem));
            assertEquals(0, smallAttack(gap, 4, "repeat"));
        }
        assertEquals(0, smallAttack(5, 5, "repeat"));
    }

    @Test public void aCompactLowerAttackAlsoNeedsBothFlanksOfAllFiveRules() {
        for (int gap : List.of(6, 7)) {
            assertEquals(1, smallAttack(gap, 5, "repeat", true));
            assertEquals(0, smallAttack(gap, 4, "repeat", true));
            for (String mode : List.of("blank", "lyrics", "rival", "left", "drift"))
                assertEquals(mode, 0, smallAttack(gap, 5, mode, true));
        }
    }

    private int smallAttack(int gap, int rails, String mode) {
        return smallAttack(gap, rails, mode, false);
    }

    private int smallAttack(int gap, int rails, String mode, boolean low) {
        int width = 320, height = 180;
        int top = 60 + (low ? 3 : 1) * gap, bottom = top + 2 * gap;
        int lower = bottom + (low ? 2 : mode.equals("equal") ? gap : gap * 3);
        var pixels = new byte[width * height];
        Arrays.fill(pixels, (byte) 255);
        for (int i = 0; i < rails; i++) {
            int y = 60 - gap * i;
            Arrays.fill(pixels, y * width + 15, y * width + (mode.equals("left") ? 160 : 305), (byte) 40);
            Arrays.fill(pixels, (lower + gap * i) * width + 15, (lower + gap * i) * width
                    + (low && mode.equals("left") ? 160 : 305), (byte) 40);
        }
        if (!mode.equals("blank"))
            for (int y = top; y < bottom; y++) {
                pixels[y * width + 160] = 0;
                pixels[y * width + 156] = 0;
            }
        var upper = new PlayingTechniqueDetector.Staff(60 - 4 * gap, 60, gap, 0, 2);
        var bass = new PlayingTechniqueDetector.Staff(lower, lower + 4 * gap, gap, 1, 2);
        var words = new ArrayList<PlayingTechniqueDetector.Word>();
        var word = new PlayingTechniqueDetector.Word("sf", .475f, top / 180f, .525f, bottom / 180f);
        words.add(word);
        if (mode.equals("repeat")) words.add(new PlayingTechniqueDetector.Word("SF", .474f, top / 180f, .525f, bottom / 180f));
        if (mode.equals("rival")) words.add(new PlayingTechniqueDetector.Word("fz", .475f, top / 180f, .525f, bottom / 180f));
        if (mode.equals("lyrics")) words.add(new PlayingTechniqueDetector.Word("la", .535f, top / 180f, .575f, bottom / 180f));
        var notes = new ArrayList<ScoreNoteEvent>();
        var note = new ScoreNoteEvent(0, .5f, 0, 0, 2, 60f / height, false, 0, 0, 0, 1, 1, 0);
        if (!mode.equals("missing")) notes.add(mode.equals("cross") ? note.withCrossStaffBeam() : note);
        if (mode.equals("second")) notes.add(new ScoreNoteEvent(0, .515f, 0, 0, 2, 60f / height, false, 0, 0, 0, 1, 1, 0));
        notes.add(new ScoreNoteEvent(0, .5f, 4, 1, 2, (lower + (mode.equals("drift") ? 3f : 2f) * gap) / height, false, 0, 0, 0, 1, 1, 0));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes);
        var applied = ScoreExpressionDetector.apply(score, words, List.of(upper, bass), pixels, width, height);
        for (var event : applied.expressiveEvents()) assertEquals(low ? 1 : 0, event.staffIndex());
        return applied.expressiveEvents().size();
    }

    @Test
    public void compactAttackOwnsTheOnlyInkBackedColumnUnderItsPaddedBox() {
        var staff = new PlayingTechniqueDetector.Staff(100, 164, 16, 0, 1);
        var first = new ScoreNoteEvent(0, .24f, 0, 0, 1, 164f / H, false, 0, 0, 0, 1, 1, 0);
        var second = new ScoreNoteEvent(0, .33f, 0, 0, 1, 164f / H, false, 0, 0, 0, 1, 1, 0);
        var nearby = new ScoreNoteEvent(0, .31f, 0, 0, 1, 164f / H, false, 0, 0, 0, 1, 1, 0);
        var word = new PlayingTechniqueDetector.Word("sf", .28f, 192f / H, .36f, 212f / H);
        var gray = rails();
        for (int y = 197; y < 208; y++) {
            Arrays.fill(gray, y * W + 154, y * W + 157, (byte) 0);
            Arrays.fill(gray, y * W + 162, y * W + 167, (byte) 0);
        }
        var base = score(true);
        var unambiguous = base.withNotes(List.of(first, second), List.of(0, 1));
        var owned = ScoreExpressionDetector.apply(unambiguous, List.of(word), List.of(staff), gray, W, H);
        assertEquals(List.of(1), ScoreExpressionDetector.targetIndices(owned, owned.expressiveEvents().get(0)));
        var unproved = ScoreExpressionDetector.apply(unambiguous, List.of(word), List.of(staff), rails(), W, H);
        assertEquals(List.of(0), ScoreExpressionDetector.targetIndices(unproved, unproved.expressiveEvents().get(0)));
        var ambiguous = ScoreExpressionDetector.apply(
                base.withNotes(List.of(first, nearby, second), List.of(0, 1, 2)), List.of(word), List.of(staff), gray, W, H);
        assertEquals(List.of(0), ScoreExpressionDetector.targetIndices(ambiguous, ambiguous.expressiveEvents().get(0)));
    }

    @Test
    public void tempoReturnAtARepeatedSilentRectangleUsesItsFirstBarAndOwnPage() {
        var silent = new MeasureRegion(.20f, .62f, .25f, .65f);
        var score = new ScorePageInterpretation(List.of(silent, silent, silent, silent),
                List.of(), 1, List.of(), List.of());
        var word = new PlayingTechniqueDetector.Word("a tempo", .21f, .20f, .32f, .28f);
        var events = ScoreExpressionDetector.apply(score, List.of(word),
                List.of(new PlayingTechniqueDetector.Staff(100, 164, 16, 0, 1)), rails(), W, H)
                .expressiveEvents();
        assertEquals(1, events.size());
        var event = events.get(0);
        assertEquals(new ScoreAnchor(0, 0), event.start().orElseThrow());
        assertEquals(Scope.SCORE, event.scope());
        var first = ScoreDynamicContinuation.offsetEvidence(event, 10, 1);
        var second = ScoreDynamicContinuation.offsetEvidence(event, 20, 2);
        assertNotEquals(first.eventId(), second.eventId());
        assertEquals(2, second.evidence().get(0).pageIndex());
        assertEquals(new ScoreAnchor(20, 0), second.start().orElseThrow());
        assertTrue(second.targetEventId().isEmpty());
    }

    private static final int W = 500, H = 300;

    private static byte[] rails() {
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int y = 100; y <= 164; y += 16) for (int x = 20; x < 460; x++) gray[y * W + x] = 0;
        return gray;
    }

    private static ScorePageInterpretation score(boolean meter) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (float position : new float[] {.15f, .27f, .65f, .8f})
            notes.add(new ScoreNoteEvent(0, position, 0, 0, 1, 164f / H, false, 0, 0, 0, 1, 1, 0));
        return new ScorePageInterpretation(
                List.of(new MeasureRegion(.04f, .92f, .25f, .65f)),
                notes,
                1,
                List.of(),
                List.of(),
                meter ? List.of(new ScoreMeterChange(0, 4, 4)) : List.of(),
                List.of(),
                List.of(),
                List.of());
    }

    private static ScorePageInterpretation detect(String text, boolean meter, byte[] gray) {
        float x = .04f + .27f * (.92f - .04f);
        return ScoreExpressionDetector.apply(
                score(meter),
                List.of(new PlayingTechniqueDetector.Word(text, x, 195f / H, x + .08f, 215f / H)),
                List.of(new PlayingTechniqueDetector.Staff(100, 164, 16, 0, 1)),
                gray,
                W,
                H);
    }

    @Test
    public void unevenEngravingAttachesToWrittenBeat() {
        var result = detect("rit.", true, rails());
        assertEquals(1, result.expressiveEvents().size());
        var event = result.expressiveEvents().get(0);
        assertEquals(Kind.RITARDANDO, event.kind());
        assertEquals(new ScoreAnchor(0, 1), event.start().orElseThrow());
        assertEquals(score(true).notes(), result.notes());
    }

    @Test
    public void continuationKeepsUnresolvedEvidenceUntilMeterKnown() {
        var unresolved = detect("rall.", false, rails());
        assertEquals(Scope.UNRESOLVED, unresolved.expressiveEvents().get(0).scope());
        var resolved = ScoreExpressionDetector.resolve(unresolved, 4);
        assertEquals(
                new ScoreAnchor(0, 1), resolved.expressiveEvents().get(0).start().orElseThrow());
        var offset =
                ScoreDynamicContinuation.offsetEvidence(unresolved.expressiveEvents().get(0), 3, 2);
        assertTrue(offset.targetEventId().orElseThrow().startsWith("expression-column:3:"));
        assertEquals(2, offset.evidence().get(0).pageIndex());
    }

    @Test
    public void breathOwnsReleaseAndSforzandoOwnsAttack() {
        var breath = detect("breath", true, rails()).expressiveEvents().get(0);
        assertEquals(new ScoreAnchor(0, 2), breath.start().orElseThrow());
        var sfz = detect("sfz", true, rails()).expressiveEvents().get(0);
        assertEquals(Kind.SFORZATO, sfz.kind());
        assertEquals(Scope.NOTE, sfz.scope());
        assertEquals(new ScoreAnchor(0, 1), sfz.start().orElseThrow());
    }

    @Test
    public void textWithoutPrintedRailsCannotChangePlayback() {
        var empty = new byte[W * H];
        Arrays.fill(empty, (byte) 255);
        assertTrue(detect("rit.", true, empty).expressiveEvents().isEmpty());
        assertTrue(detect("written prose", true, rails()).expressiveEvents().isEmpty());
    }

    @Test
    public void aliasesAreTokenBoundedAndKeepRitenutoDistinct() {
        for (String text : List.of("rite", "rite.", "riten.", "ritenuto"))
            assertEquals(Kind.RITENUTO, ExpressiveDirectionText.parse(text).get(0).kind());
        assertEquals(Kind.RITARDANDO, ExpressiveDirectionText.parse("rit.").get(0).kind());
        assertTrue(ExpressiveDirectionText.parse("writer and ritual").isEmpty());
    }

    @Test
    public void resolvedColumnReuseKeepsPublicLookupAndUnownedEvidence() {
        var detected = detect("sfz", true, rails());
        var event = detected.expressiveEvents().get(0);
        assertEquals(List.of(1), ScoreExpressionDetector.targetIndices(detected, event));
        var foreign =
                new ScoreExpressiveEvent(
                        "foreign-expression",
                        event.kind(),
                        Optional.empty(),
                        Optional.empty(),
                        Scope.UNRESOLVED,
                        event.staffIndex(),
                        event.staffCount(),
                        event.targetEventId(),
                        event.strength(),
                        event.qualifierText(),
                        List.of(new Evidence("synthetic-manual", 0, .27f, 0, 1, "sfz")));
        var malformed =
                new ScoreExpressiveEvent(
                        "malformed-expression",
                        event.kind(),
                        Optional.empty(),
                        Optional.empty(),
                        Scope.UNRESOLVED,
                        event.staffIndex(),
                        event.staffCount(),
                        Optional.of("expression-column:0:0:1:not-an-int"),
                        event.strength(),
                        event.qualifierText(),
                        event.evidence());
        var inputEvents = List.of(event, foreign, malformed);
        var input = detected.withExpressiveEvents(inputEvents);
        var resolved = ScoreExpressionDetector.resolve(input, 4);
        assertEquals(event, resolved.expressiveEvents().get(0));
        assertSame(foreign, resolved.expressiveEvents().get(1));
        assertSame(malformed, resolved.expressiveEvents().get(2));
        assertEquals(List.of(1), ScoreExpressionDetector.targetIndices(resolved, event));
        assertTrue(ScoreExpressionDetector.targetIndices(resolved, foreign).isEmpty());
        assertTrue(ScoreExpressionDetector.targetIndices(resolved, malformed).isEmpty());
        assertEquals(inputEvents, input.expressiveEvents());
        assertEquals(input.notes(), resolved.notes());
    }
    @Test
    public void tempoDirectionUsesCommonOnsetWithDifferentReleases() {
        var notes = List.of(
                new ScoreNoteEvent(0, .27f, 2, 0, 1, .42f, false, 0, 0, 0, 2f),
                new ScoreNoteEvent(0, .27f, 0, 0, 1, .54f, false, 0, 0, 0, .5f));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(.04f, .92f, .25f, .65f)),
                notes, 1, List.of(), List.of(), List.of(new ScoreMeterChange(0, 4, 4)),
                List.of(), List.of(), List.of());
        var raw = detect("rit.", false, rails()).expressiveEvents();
        var result = ScoreExpressionDetector.resolve(score.withExpressiveEvents(raw), 4);
        assertEquals(1, result.expressiveEvents().size());
        var event = result.expressiveEvents().get(0);
        assertEquals(Scope.SCORE, event.scope());
        assertEquals(new ScoreAnchor(0, 1), event.start().orElseThrow());
        assertEquals(List.of(0, 1), ScoreExpressionDetector.targetIndices(result, event));
    }


    @Test
    public void standaloneTempoWordRequiresAStaffNearTheWrittenBarStart() {
        var staff = new PlayingTechniqueDetector.Staff(100, 164, 16, 0, 1);
        var tempo = new PlayingTechniqueDetector.Word("Presto", .12f, .24f, .25f, .31f);
        var title = new PlayingTechniqueDetector.Word("Adagio", .60f, .02f, .72f, .09f);
        var result = ScoreExpressionDetector.apply(
                score(false), List.of(tempo, title), List.of(staff), rails(), W, H);
        assertEquals(1, result.expressiveEvents().size());
        var event = result.expressiveEvents().get(0);
        assertEquals(Kind.TEMPO_MARKING, event.kind());
        assertEquals("presto", event.qualifierText());
        assertEquals(new ScoreAnchor(0, 0), event.start().orElseThrow());
        assertEquals(Scope.SCORE, event.scope());
    }


    @Test
    public void fullSlowdownCaptionOwnsTheWordAndItsMildStrength() {
        var staff = new PlayingTechniqueDetector.Staff(100, 164, 16, 0, 1);
        var whole = new PlayingTechniqueDetector.Word("Slightly slower", .10f, .24f, .34f, .31f);
        var fragment = new PlayingTechniqueDetector.Word("slower", .20f, .25f, .33f, .31f);
        var result = ScoreExpressionDetector.apply(
                score(true), List.of(fragment, whole), List.of(staff), rails(), W, H);
        assertEquals(1, result.expressiveEvents().size());
        var event = result.expressiveEvents().get(0);
        assertEquals(Kind.RITENUTO, event.kind());
        assertEquals(Strength.POCO, event.strength());
        assertEquals("Slightly slower", event.evidence().get(0).printedText());
    }

    @Test
    public void midBarTempoOverAnUpperRestCanOwnAnAlignedLowerAttack() {
        byte[] gray = rails();
        for (int y = 194; y <= 258; y += 16)
            Arrays.fill(gray, y * W + 20, y * W + 460, (byte) 0);
        var notes = List.of(
                new ScoreNoteEvent(0, .15f, 0, 1, 2, .74f, false, 0, 0, 0, 2f),
                new ScoreNoteEvent(0, .555f, 0, 1, 2, .75f, false, 0, 0, 0, 2f));
        var bars = List.of(new MeasureRegion(.04f, .92f, .30f, .89f));
        var view = new ScorePageInterpretation(bars, notes, 1, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 4, 4)), List.of(), List.of(), List.of())
                .withRests(List.of(new ScoreRestEvent(0, .55f, .44f, .03f, 0, 2, 1)));
        var staves = List.of(new PlayingTechniqueDetector.Staff(100, 164, 16, 0, 2),
                new PlayingTechniqueDetector.Staff(194, 258, 16, 1, 2));
        var word = new PlayingTechniqueDetector.Word("Lento", .524f, .25f, .63f, .31f);
        var result = ScoreExpressionDetector.apply(view, List.of(word), staves, gray, W, H);
        assertEquals(1, result.expressiveEvents().size());
        var event = result.expressiveEvents().get(0);
        assertEquals(Kind.TEMPO_MARKING, event.kind());
        assertEquals(List.of(1), ScoreExpressionDetector.targetIndices(result, event));
        assertEquals(new ScoreAnchor(0, 2), event.start().orElseThrow());
    }


    @Test
    public void rehearsalTempoNeedsInkSeparatingTheHeadingFromItsVerse() {
        var score = new ScorePageInterpretation(
                List.of(new MeasureRegion(.2f, .85f, .23f, .65f)), List.of(), 1, List.of(), List.of());
        var word = new PlayingTechniqueDetector.Word("D Largo Interlude", 58f/W, 65f/H, 223f/W, 85f/H);
        var staffs = List.of(new PlayingTechniqueDetector.Staff(100, 164, 16, 0, 1));
        assertTrue(ScoreExpressionDetector.apply(score, List.of(word), staffs, rails(), W, H)
                .expressiveEvents().isEmpty());
        var gray = rails();
        for (int y = 68; y < 82; y++)
            for (int x = 60; x <= 210; x++)
                if (x <= 75 || (x >= 101 && x <= 130) || x >= 136) gray[y * W + x] = 0;
        var events = ScoreExpressionDetector.apply(score, List.of(word), staffs, gray, W, H).expressiveEvents();
        assertEquals(1, events.size());
        assertEquals(Kind.TEMPO_MARKING, events.get(0).kind());
        assertEquals(new ScoreAnchor(0, 0), events.get(0).start().orElseThrow());
        assertEquals("largo", events.get(0).qualifierText());
    }

    @Test
    public void clippedVerseWordCannotStealTheTempoAtABarline() {
        var score = new ScorePageInterpretation(
                List.of(new MeasureRegion(.2f, .85f, .23f, .65f)), List.of(), 1, List.of(), List.of());
        var fragment = new PlayingTechniqueDetector.Word("lento", .22f, .22f, .31f, .28f);
        var verse = new PlayingTechniqueDetector.Word("Aria Vento Al Mare", .12f, .20f, .52f, .29f);
        var staffs = List.of(new PlayingTechniqueDetector.Staff(100, 164, 16, 0, 1));
        assertEquals(1, ScoreExpressionDetector.apply(score, List.of(fragment), staffs, rails(), W, H)
                .expressiveEvents().size());
        assertTrue(ScoreExpressionDetector.apply(score, List.of(fragment, verse), staffs, rails(), W, H)
                .expressiveEvents().isEmpty());
    }
}
