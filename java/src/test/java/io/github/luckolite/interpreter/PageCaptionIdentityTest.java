// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Optional;
import org.junit.Test;

public class PageCaptionIdentityTest {
    private static ScoreExpressiveEvent mark(String id, String source, String text, boolean part) {
        var caption = new ScoreExpressiveEvent.Evidence(source, 0, .1f, 0, 3, text);
        boolean range = source.equals("printed-opening-cue:v1");
        return new ScoreExpressiveEvent(id, ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION,
                Optional.of(new ScoreAnchor(0, 0)), range ? Optional.of(new ScoreAnchor(2, 0)) : Optional.empty(),
                range ? ScoreExpressiveEvent.Scope.UNRESOLVED
                        : part ? ScoreExpressiveEvent.Scope.PART : ScoreExpressiveEvent.Scope.SCORE,
                0, 3, Optional.empty(), ScoreExpressiveEvent.Strength.UNSPECIFIED,
                source.equals("printed-staff-label") ? source : "",
                range ? List.of(caption, new ScoreExpressiveEvent.Evidence(source, 0, .8f, 0, 3, "Play"))
                        : List.of(caption));
    }

    @Test public void repeatedPageCaptionsKeepTheirAnchorAndEverySourceWord() {
        String word = "printed-expression-word";
        for (var event : List.of(
                mark("printed-staff-label:0", "printed-staff-label", "Violin I", true),
                mark("printed-movement-heading:0", "printed-movement-ordinal", "I.", false),
                mark("printed-dance-tempo:0", word, "Tempo di valse", false),
                mark("printed-espressivo:0:0", word, "espr.", true),
                mark("printed-opening-cue:v1:0:2", "printed-opening-cue:v1", "Flute", false))) {
            var first = ScoreDynamicContinuation.offsetEvidence(event, 0, 0);
            var next = ScoreDynamicContinuation.offsetEvidence(event, 4, 2);
            assertNotEquals(first.eventId(), next.eventId());
            assertTrue(next.eventId().startsWith(event.eventId()));
            assertEquals(event.offset(4).start(), next.start());
            assertEquals(event.offset(4).end(), next.end());
            assertEquals(event.scope(), next.scope());
            assertEquals(event.evidence().size(), next.evidence().size());
            for (int i = 0; i < next.evidence().size(); i++) {
                var old = event.evidence().get(i);
                assertEquals(new ScoreExpressiveEvent.Evidence(old.sourceId(), 2, old.visualX(),
                        old.staffIndex(), old.staffCount(), old.printedText()), next.evidence().get(i));
            }
        }
    }

    @Test public void unrelatedSourceDoesNotInheritCaptionOwnership() {
        var mark = mark("printed-dance-tempo:0", "unclassified", "Tempo di valse", false);
        assertEquals(mark.offset(2), ScoreDynamicContinuation.offsetEvidence(mark, 2, 1));
    }
}
