// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class TallGraceRailTest {
    private static final int W = 150, H = 168;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H];

    public TallGraceRailTest() {
        Arrays.fill(gray, (byte) 255);
        for (int y = 68; y <= 126; y++) gray[y * W + 45] = 0;
        for (int y = 51; y <= 72; y++) {
            int x = 57 - Math.round((y - 51) * .6f);
            Arrays.fill(gray, W * y + x - 3, W * y + x + 4, (byte) 0);
            Arrays.fill(labels, W * y + x - 3, W * y + x + 4, OmrMeasurePostProcessor.SYMBOL);
        }
    }

    @Test public void bothReducedHeadsShareTheSingleRail() throws Exception {
        var events = mark(gray.clone(), 160);
        for (int i = 0; i < 2; i++) {
            assertTrue((events.get(i).articulations() & NoteOrnament.GRACE) != 0);
            assertEquals(1, events.get(i).beamCount());
            assertEquals(1, events.get(i).stemDirection());
        }
        assertEquals(0, events.get(2).articulations() & NoteOrnament.GRACE);
    }

    @Test public void requireLargerPrincipalAndIndependentShaft() throws Exception {
        assertEquals(0, mark(gray.clone(), 70).get(0).articulations() & NoteOrnament.GRACE);
        var raw = gray.clone();
        Arrays.fill(raw, W * 79, W * 105, (byte) 255);
        assertEquals(0, mark(raw, 160).get(0).articulations() & NoteOrnament.GRACE);
    }

    private List<ScoreNoteEvent> mark(byte[] raw, int principalArea) throws Exception {
        var c = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = c.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var dc = Class.forName(OmrScoreInterpreter.class.getName() + "$DetectedNote")
                .getDeclaredConstructor(ScoreNoteEvent.class, c, float.class);
        dc.setAccessible(true);
        var notes = new ArrayList<>();
        var events = new ArrayList<ScoreNoteEvent>();
        for (int[] p : new int[][]{{40, 126, 76, 1}, {52, 78, 72, 0}, {69, 41, principalArea, 1}}) {
            int x = p[0], y = p[1], beams = p[3];
            var head = ctor.newInstance(p[2], x - 5, x + 5, y - 4, y + 4, (float) x, (float) y);
            var event = new ScoreNoteEvent(0, x / (float) W, 3, 0, 1, y / (float) H,
                    false, 0, beams, 2, beams == 0 ? 1 : 0);
            notes.add(dc.newInstance(event, head, 12f));
            events.add(event);
        }
        var m = OmrScoreInterpreter.class.getDeclaredMethod("markPairedGraces",
                byte[].class, byte[].class, int.class, int.class, List.class, List.class, byte[].class);
        m.setAccessible(true);
        m.invoke(null, labels, gray, W, H, notes, events, raw);
        return events;
    }
}
