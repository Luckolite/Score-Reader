// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SharedFloatingDynamicTest {
    private static final String SOURCE = "printed-shared-absolute-dynamic";

    private static ScoreDynamicsDetector.Detection detect(boolean brace, boolean ink, boolean between) {
        int width = 500, height = 400;
        var gray = new byte[width * height];
        Arrays.fill(gray, (byte) 255);
        if (brace) {
            for (int y = 100; y <= 260; y++) {
                int x = 90 + (int) Math.round(7 * Math.abs(Math.sin((y-100)*Math.PI/80)));
                gray[y*width+x] = gray[y*width+x+1] = 0;
            }
        }
        int top = between ? 166 : 300;
        if (ink) {
            for (int y = top; y <= top+19; y++) {
                int x = 210 - (y-top)/4;
                Arrays.fill(gray, y*width+x, y*width+x+3, (byte) 0);
            }
        }
        var staffs = List.of(new PlayingTechniqueDetector.Staff(100, 140, 10, 0, 2),
                new PlayingTechniqueDetector.Staff(220, 260, 10, 1, 2));
        var word = new PlayingTechniqueDetector.Word("f", .4f, top/(float)height, .44f, (top+20f)/height);
        return ScoreDynamicsDetector.detectWithEvidence(List.of(word), staffs,
                List.of(new MeasureRegion(.3f, .95f, 0, 1)), List.of(), gray, width, height);
    }

    private static long sharedCount(ScoreDynamicsDetector.Detection found) {
        return found.events().stream().filter(e -> e.eventId().startsWith(SOURCE + ":")).count();
    }

    @Test public void literalBetweenBracedStavesKeepsIndependentLocationEvidence() {
        var found = detect(true, true, true);
        assertEquals(1, sharedCount(found));
        var change = found.changes().get(0);
        assertTrue(change.sharedStaffs());
        String key = SOURCE + ":0:" + Float.floatToIntBits(change.positionInMeasure()) + ":0:2";
        var event = found.events().get(0);
        assertEquals(key, event.targetEventId().orElseThrow());
        assertEquals("f", event.qualifierText());
        assertTrue(event.start().isEmpty());
    }

    @Test public void requireLettersInsideTheProvedPair() {
        assertEquals(0, sharedCount(detect(false, true, true)));
        assertEquals(0, sharedCount(detect(true, false, true)));
        assertEquals(0, sharedCount(detect(true, true, false)));
    }
}
