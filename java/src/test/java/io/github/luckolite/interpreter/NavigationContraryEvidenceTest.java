// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.Test;
import static org.junit.Assert.*;

/** Conflicting evidence must survive candidate collection before a route becomes executable. */
public final class NavigationContraryEvidenceTest {
    private static final String DOCUMENT = "a".repeat(64);
    private static final OcrText.Line CUE = line("PLAY", 20, 24, 100, 64);
    private static final OcrText.Line FOUR = line("4x", 104, 24, 154, 64);
    private static final OcrText.Line FULL_FOUR = line("PLAY 4X", 20, 24, 154, 64);

    @Test public void conflictingWholeReadingsDoNotPickTheFirstOne() throws Exception {
        for (int shift : new int[] {-2, 0, 2}) {
            var eight = line("PLAY 8 times", 20 + shift, 24, 154 + shift, 64);
            assertNull(read(FULL_FOUR, eight));
            assertNull(read(eight, FULL_FOUR));
        }
    }

    @Test public void fullAndSplitReadingsMustAgree() throws Exception {
        var eight = line("8x", 106, 26, 151, 62);
        assertNull(read(CUE, FULL_FOUR, eight));
        assertNull(read(CUE, eight, FULL_FOUR));
        assertEquals("PLAY 4X", read(FULL_FOUR, FOUR, CUE).text());
    }

    @Test public void sameClaimFromOverlappingBoxesDoesNotCreateAmbiguity() throws Exception {
        var duplicate = line("4 times", 105, 26, 155, 62);
        assertEquals("PLAY 4x", read(CUE, FOUR).text());
        assertEquals(read(CUE, FOUR, duplicate), read(CUE, duplicate, FOUR));
        assertEquals(read(FULL_FOUR, line("PLAY 4 times", 22, 24, 152, 64)),
                read(line("PLAY 4 times", 22, 24, 152, 64), FULL_FOUR));
    }

    @Test public void farAwaySuffixAndDegenerateWholeBoxCannotOwnRepeat() throws Exception {
        assertNull(read(CUE, line("8x", 210, 24, 248, 64)));
        assertNull(read(line("PLAY 4X", 20, 24, 20, 64)));
        assertNull(read(line("PLAY 4X", 20, 24, 155, 24)));
        assertEquals("PLAY 4x", read(CUE, FOUR, line("8x", 210, 24, 248, 64)).text());
    }

    @Test public void conflictingPrintedIdentityOverridesCallerAdjacencyAndMatchingBarNumbers() {
        var first = page(1, 0, 4, DOCUMENT, sign("printed-repeat-start:v1:", 0, 1, -1, ""));
        for (var next : List.of(continuation(5, 0, 4, DOCUMENT), continuation(5, 2, 4, DOCUMENT),
                continuation(5, 1, 4, "b".repeat(64)),
                continuation(5, 1, 5, DOCUMENT))) {
            assertTrue(PrintedRepeatDocument.validated(List.of(first, next), List.of(), 8,
                    new ScoreMeterMap(4, List.of()), i -> true).directions().isEmpty());
            assertTrue(PrintedRepeatDocument.validatedTransport(List.of(first, next), List.of(), 8,
                    new ScoreMeterMap(4, List.of()), i -> true, i -> true, false).directions().isEmpty());
        }
    }

    @Test public void provenContinuityAndLegacyAbsentEvidenceRemainQualified() {
        var first = page(1, 0, 4, DOCUMENT, sign("printed-repeat-start:v1:", 0, 1, -1, ""));
        var trusted = continuation(5, 1, 4, DOCUMENT);
        var legacy = continuation(5, 1, 0, "");
        for (var next : List.of(trusted, legacy)) {
            var accepted = PrintedRepeatDocument.validated(List.of(first, next), List.of(), 8,
                    new ScoreMeterMap(4, List.of()), i -> true);
            assertEquals(4, accepted.directions().size());
            assertEquals(List.of(0, 1, 2, 3, 4, 1, 2, 3, 5, 6, 7),
                    ScoreNavigationPlan.create(8, accepted.directions()).sourceMeasures());
        }
    }

    @Test public void onlyAnAgreedCountBecomesAnExecutableRepeat() {
        int width = 640, height = 340, top = 112, gap = 16;
        var staff = new PlayingTechniqueDetector.Staff(top, top + 4 * gap, gap, 0, 1);
        var measures = List.of(new MeasureRegion(100f / width, 310f / width, .25f, .67f),
                new MeasureRegion(315f / width, 540f / width, .25f, .67f));
        var score = new ScorePageInterpretation(measures, List.of(), 1)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
        byte[] normalized = new byte[width * height];
        Arrays.fill(normalized, (byte) 255);
        for (int y = top; y <= top + 4 * gap; y += gap) ink(normalized, width, 80, y, 480, 1);
        byte[] source = normalized.clone();
        for (int x : new int[] {100, 110, 536, 543})
            ink(source, width, x, top, x == 100 || x == 543 ? 7 : 3, 4 * gap + 1);
        for (int y : new int[] {134, 150}) {
            ink(source, width, 122, y, 5, 5);
            ink(source, width, 522, y, 5, 5);
        }
        for (var second : List.of("PLAY 4 times", "PLAY 8 times")) {
            var provider = new CaptionedRepeatRecovery.Ocr((left, y, right, bottom, scale) ->
                    new OcrText("", List.of(new OcrText.Block("", null, List.of(
                            line("PLAY 4X", (416 - left) * scale, (77 - y) * scale,
                                    (490 - left) * scale, (98 - y) * scale),
                            line(second, (417 - left) * scale, (78 - y) * scale,
                                    (491 - left) * scale, (98 - y) * scale))))),
                    (pixels, w, h) -> { throw new AssertionError("The opening meter is known"); });
            var detected = PrintedRepeatNavigation.apply(score, List.of(), List.of(staff),
                    normalized, source, null, width, height, 0, provider, null);
            if (second.contains("8")) {
                assertTrue(detected.playbackDirections().isEmpty());
            } else {
                assertEquals(2, detected.playbackDirections().size());
                assertTrue(detected.playbackDirections().stream().allMatch(d -> d.details().totalPlays() == 4));
                assertEquals(List.of(0, 1, 0, 1, 0, 1, 0, 1),
                        ScoreNavigationPlan.create(2, detected.playbackDirections()).sourceMeasures());
            }
        }
    }

    private static void ink(byte[] gray, int width, int x, int y, int w, int h) {
        for (int row = y; row < y + h; row++)
            Arrays.fill(gray, row * width + x, row * width + x + w, (byte) 0);
    }

    private static PlayingTechniqueDetector.Word read(OcrText.Line... lines) throws Exception {
        return CaptionedRepeatCountOcr.readOpening(
                new CaptionedRepeatOwners.OpeningBox(50, 80, 150, 120), 400, 600,
                (left, top, right, bottom, scale) ->
                        new OcrText("", List.of(new OcrText.Block("", null, List.of(lines)))));
    }

    private static OcrText.Line line(String text, int left, int top, int right, int bottom) {
        return new OcrText.Line(text, new OcrText.Box(left, top, right, bottom), List.of());
    }

    private static ScorePageInterpretation continuation(int first, int index, int count, String document) {
        return page(first, index, count, document,
                sign("printed-repeat-end:v1:", index, 1, -1, ""),
                sign("printed-ending-span:v1:false:false:", index, 0, 1, "1."),
                sign("printed-ending-span:v1:true:false:", index, 1, 2, "2."));
    }

    private static ScorePageInterpretation page(
            int first, int index, int count, String document, ScoreExpressiveEvent... signs) {
        var page = new ScorePageInterpretation(
                Collections.nCopies(4, new MeasureRegion(.1f, .9f, .1f, .9f)),
                List.of(), first).withExpressiveEvents(List.of(signs));
        if (count == 0) return page;
        var origin = new ScoreClockContextSource.Origin(document, index, count, 10, 10, "c".repeat(64), "");
        return page.withClockContextSource(new ScoreClockContextSource(
                origin, 0, 4, 0, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of()));
    }

    private static ScoreExpressiveEvent sign(String type, int page, int start, int end, String text) {
        String id = (type.startsWith("printed-ending") ? "unresolved-printed-ending:"
                : "unresolved-printed-repeat:") + page + ":" + start;
        return new ScoreExpressiveEvent(id, ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION,
                Optional.of(new ScoreAnchor(start, 0)),
                end < 0 ? Optional.empty() : Optional.of(new ScoreAnchor(end, 0)),
                ScoreExpressiveEvent.Scope.UNRESOLVED, 0, 2, Optional.empty(),
                ScoreExpressiveEvent.Strength.UNSPECIFIED, "unresolved",
                List.of(new ScoreExpressiveEvent.Evidence(type + id, page, .5f, 0, 2, text)));
    }
}
