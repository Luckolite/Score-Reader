// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class OpeningTempoInkTest {
    private static final int W = 800, H = 500;
    private static final List<PlayingTechniqueDetector.Staff> LINES = List.of(
            new PlayingTechniqueDetector.Staff(100,148,12,0,3),
            new PlayingTechniqueDetector.Staff(225,273,12,1,3),
            new PlayingTechniqueDetector.Staff(350,398,12,2,3));
    private static final PlayingTechniqueDetector.Word MARK = word("Largo.",170,50,312,98);

    private static PlayingTechniqueDetector.Word word(String text, int x, int y, int r, int b) {
        return new PlayingTechniqueDetector.Word(text,x/(float)W,y/(float)H,r/(float)W,b/(float)H);
    }

    private static ScorePageInterpretation score() {
        var note = new ScoreNoteEvent(0,.12f,2,0,3,136f/H,false,0,0,2,1);
        return new ScorePageInterpretation(List.of(new MeasureRegion(.25f,.9f,.16f,.86f)),List.of(note));
    }

    private static byte[] paper() {
        var g = new byte[W*H];
        Arrays.fill(g,(byte)255);
        for (int y = 100; y <= 148; y += 12) Arrays.fill(g,y*W+60,y*W+761,(byte)0);
        for (int x = 184; x < 302; x += 12)
            for (int y = 59; y < 94; y++) Arrays.fill(g,y*W+x,y*W+x+4,(byte)0);
        return g;
    }

    private static ScorePageInterpretation recognize(ScorePageInterpretation s, byte[] g,
            PlayingTechniqueDetector.Word... words) {
        return PrintedExpressionRecognition.recognize(s,List.of(words),LINES,g,W,H,Set.of());
    }

    @Test public void openingCaptionUsesInkWithoutInventingABeatRate() {
        var s = recognize(score(),paper(),MARK);
        assertTrue(s.tempoChanges().isEmpty());
        assertEquals(1,s.expressiveEvents().size());
        var label = s.expressiveEvents().get(0);
        assertEquals(ScoreExpressiveEvent.Kind.TEMPO_MARKING,label.kind());
        assertEquals("largo",label.qualifierText());
        assertEquals(0,label.start().orElseThrow().measureIndex());
    }

    @Test public void skipTitlesMissingRulesAndExplicitTempo() {
        var page = score();
        var explicit = page.withTempoChanges(List.of(new ScoreTempoChange(0,0,60)));
        assertTrue(recognize(explicit,paper(),MARK).expressiveEvents().isEmpty());
        var title = word("Suite",120,50,168,90);
        var number = word("= 60",314,60,380,93);
        for (var adjacent : List.of(title,number))
            assertNull(PrintedTempoBoundary.paddedOpening(page,LINES,MARK,List.of(MARK,adjacent),paper(),W,H));
        var high = word("Largo.",170,15,312,55);
        assertNull(PrintedTempoBoundary.paddedOpening(page,LINES,high,List.of(high),paper(),W,H));
        var g = paper();
        Arrays.fill(g,100*W,150*W,(byte)255);
        assertNull(PrintedTempoBoundary.paddedOpening(page,LINES,MARK,List.of(MARK),g,W,H));
        var blank = paper();
        Arrays.fill(blank,0,100*W,(byte)255);
        assertNull(PrintedTempoBoundary.paddedOpening(page,LINES,MARK,List.of(MARK),blank,W,H));
    }

    @Test public void verbalTempoMayStartOverTheMeterOnlyWithAnAlignedOpening() {
        var mark = word("Allegro moderato", 167, 46, 335, 88);
        var event = recognize(score(), paper(), mark).expressiveEvents().get(0);
        assertEquals(ScoreExpressiveEvent.Kind.TEMPO_MARKING, event.kind());
        assertEquals("allegro moderato", event.qualifierText());
        assertEquals(new ScoreAnchor(0, 0), event.start().orElseThrow());
        assertEquals("Allegro moderato", event.evidence().get(0).printedText());
        var noEntry = new ScorePageInterpretation(score().measures(), List.of());
        assertNull(PrintedTempoBoundary.tempoBarline(noEntry, LINES, mark, paper(), W, H, true));
        assertNull(PrintedTempoBoundary.tempoBarline(score(), LINES, mark, new byte[W * H], W, H, true));
    }

    @Test public void concurrentRelativeCaptionsKeepTheirWordsAndDoNotChangeTempo() {
        var above = word("Poco meno.", 262, 78, 360, 103);
        var below = word("rubato.pp", 262, 158, 342, 180);
        var g = paper();
        for (int x = 265; x < 330; x += 8)
            for (int y = 161; y <= 178; y++) Arrays.fill(g,y*W+x,y*W+x+4,(byte)0);
        var result = ScoreExpressionDetector.resolve(recognize(score(),g,above,below),4);
        var events = result.expressiveEvents();
        assertEquals(2, events.size());
        assertEquals(Set.of("poco meno", "rubato"), events.stream()
                .map(ScoreExpressiveEvent::qualifierText).collect(java.util.stream.Collectors.toSet()));
        for (var event : events) {
            assertEquals(ScoreExpressiveEvent.Kind.TEMPO_MARKING, event.kind());
            assertEquals(0, event.start().orElseThrow().measureIndex());
        }
        assertTrue(recognize(score(), new byte[W*H], above, below).expressiveEvents().isEmpty());
    }

    @Test public void relativeModifiersSurviveAdjacentWordsAndOverrideOverlappingCrops() {
        var slow = word("lento.", 307, 78, 360, 99);
        var prefix = word("più", 262, 79, 303, 99);
        var combined = word("più lento.", 262, 78, 360, 99);
        assertNull(PrintedTempoExpressionEvidence.relativeWords(slow,List.of(slow,combined),W,H));
        assertEquals(combined, PrintedTempoExpressionEvidence.relativeWords(slow,List.of(prefix,slow),W,H));
        var distant = word("più", 262, 58, 303, 77);
        assertSame(slow, PrintedTempoExpressionEvidence.relativeWords(slow,List.of(distant,slow),W,H));
    }

    @Test public void keepCharacterSpellingAndQualifiedTempoWithoutInferringBeats() {
        for (String label : List.of("leggero", "leggiero")) {
            var parsed = ExpressiveDirectionText.parse(label);
            assertEquals(1, parsed.size());
            assertEquals(ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION, parsed.get(0).kind());
            assertEquals(label, parsed.get(0).printedText());
        }
        for (String label : List.of("Animato", "Andante con duolo")) {
            var parsed = ExpressiveDirectionText.parse(label);
            assertEquals(1, parsed.size());
            assertEquals(ScoreExpressiveEvent.Kind.TEMPO_MARKING, parsed.get(0).kind());
            assertEquals(label, parsed.get(0).printedText());
            assertTrue(Double.isNaN(ScoreExpressivePerformance.Policy.preview().markedTempo(
                    parsed.get(0).qualifierText())));
        }
        assertTrue(ExpressiveDirectionText.parse("Animato written in pencil").isEmpty());
    }

    @Test public void sectionalCaptionBetweenSystemsNeedsBothHeaderAndEntryAlignment() {
        var staffs = List.of(new PlayingTechniqueDetector.Staff(100,148,12,0,1),
                new PlayingTechniqueDetector.Staff(272,320,12,0,1));
        var bars = List.of(new MeasureRegion(170f/W,.9f,.16f,.34f),
                new MeasureRegion(200f/W,.9f,.5f,.7f));
        var first = new ScoreNoteEvent(0,.05f,2,0,1,136f/H,false);
        var mark = word("Animato",200,184,312,210);
        var g = paper();
        for (int y = 272; y <= 320; y += 12) Arrays.fill(g,y*W+60,y*W+761,(byte)0);
        for (float entry : new float[]{.11f,.4f}) {
            var next = new ScoreNoteEvent(1,entry,2,0,1,308f/H,false);
            var page = new ScorePageInterpretation(bars, List.of(first, next));
            var owner = PrintedTempoBoundary.tempoBarline(page, staffs, mark, g, W, H, true);
            assertNotNull(owner);
            assertEquals(entry < .2f ? 1 : 0, owner.measure());
            assertEquals(0, PrintedTempoBoundary.tempoBarline(page, staffs, mark, g, W, H, false).measure());
        }
    }
}
