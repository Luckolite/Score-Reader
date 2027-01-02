// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.List;
import org.junit.Test;

public final class DottedChordPitchTest {
    private static Object printed(int y, ScoreNoteEvent event) throws Exception {
        var root = OmrScoreInterpreter.class.getName();
        var head = Class.forName(root + "$Component");
        var body = head.getDeclaredConstructor(int.class, int.class, int.class, int.class,
                int.class, float.class, float.class);
        var note = Class.forName(root + "$DetectedNote").getDeclaredConstructor(
                ScoreNoteEvent.class, head, float.class);
        body.setAccessible(true);
        note.setAccessible(true);
        return note.newInstance(event, body.newInstance(120, 92, 108, y - 6, y + 6, 100f, (float) y), 16f);
    }

    @Test
    public void crossCannotProveAChangingLowerChordUnderASlur() throws Exception {
        var lookup = TieContinuationAnalysis.class.getDeclaredMethod(
                "dottedLowerChordPitch", List.class, int.class, float.class);
        lookup.setAccessible(true);
        var head = new ScoreNoteEvent(0, .4f, 6, 0, 1, .2f, false, 1, 1);
        var upper = printed(80, head);
        var cross = printed(96, head.withStaffStep(4).withKind(ScoreNoteEvent.Kind.UNPITCHED));
        var lower = head.withStaffStep(2);
        assertEquals(Integer.MIN_VALUE, lookup.invoke(null, List.of(upper, cross), 0, 16f));
        assertEquals(lower.diatonicPitchIdentity(),
                lookup.invoke(null, List.of(upper, cross, printed(112, lower)), 0, 16f));
    }
}
