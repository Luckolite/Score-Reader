// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DetachedAccidentalGraceTest {
    private ScoreNoteEvent read(int step, int sign, boolean missingSlash, int size) throws Exception {
        var ink = new FadedGraceOwnershipTest();
        ink.rect(101, 102, 80, 108, 30);
        ink.line(101, 87, 112, 106, 1, 30);
        var original = ink.gray.clone();
        ink.line(95, 108, 114, 89, 1, 30);
        if (!missingSlash) original = ink.gray.clone();
        var first = new ScoreNoteEvent(0, .32f, step, 0, 2, .5f, false, 1, 0, sign, 1);
        var next = new ScoreNoteEvent(0, .44f, step + 1, 0, 2, .46f, false, 0, 0, 2, 1);
        var events = new ArrayList<>(List.of(first, next));
        var head = ink.head(96, 120, 5, 6, 120);
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$DetectedNote");
        var constructor = type.getDeclaredConstructor(ScoreNoteEvent.class, head.getClass(), float.class);
        constructor.setAccessible(true);
        var detected = List.of(constructor.newInstance(first, head, 16f),
                constructor.newInstance(next, ink.head(132, 112, 10, 9, size), 16f));
        var method = OmrScoreInterpreter.class.getDeclaredMethod("markSlashedGracePrefixes",
                byte[].class, byte[].class, int.class, int.class, List.class, List.class, byte[].class);
        method.setAccessible(true);
        method.invoke(null, ink.labels, ink.gray, 300, 240, detected, events, original);
        assertEquals(next, events.get(1));
        return events.get(0);
    }

    @Test public void crossedMiniaturePrefixOverridesRuleDot() throws Exception {
        var grace = read(4, -1, false, 320);
        assertEquals(NoteOrnament.GRACE | NoteOrnament.GRACE_SLASH, grace.articulations());
        assertEquals(-1, grace.writtenAccidental());
        assertEquals(0, grace.augmentationDots());
        assertEquals(1, grace.beamCount());
        assertEquals(1, grace.stemDirection());
    }

    @Test public void missingIndependentEvidencePreservesDottedQuarters() throws Exception {
        for (var note : List.of(read(3, 1, false, 320), read(4, 2, false, 320),
                read(4, 1, true, 320), read(4, 1, false, 210))) {
            assertEquals(0, note.articulations());
            assertEquals(1, note.augmentationDots());
            assertEquals(0, note.beamCount());
        }
    }
}
