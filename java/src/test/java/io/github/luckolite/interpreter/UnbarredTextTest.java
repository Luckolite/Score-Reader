// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class UnbarredTextTest {
    private final byte[] ink = new byte[800 * 800], labels = new byte[ink.length];
    private final List<MeasureRegion> measures = new ArrayList<>();
    private final List<PlayingTechniqueDetector.Staff> rows = new ArrayList<>();

    public UnbarredTextTest() {
        Arrays.fill(ink, (byte) 242);
        for (int i = 0; i < 8; i++) {
            int y = 25 + 95 * i;
            rows.add(new PlayingTechniqueDetector.Staff(y, y + 40, 10, i % 4, 4));
            if (i % 4 == 0 || i % 4 == 2) bars(y);
        }
        for (int i = 0; i < 6; i++) {
            float x = .125f + i % 3 * .25f;
            measures.add(new MeasureRegion(x, x + .25f, i < 3 ? .01f : .49f, i < 3 ? .46f : .96f));
        }
    }

    private void bars(int y) {
        for (int i = 0; i < 40; i++) ink[(y + i) * 800 + 300] = ink[(y + i) * 800 + 500] = 0;
    }

    private static ScoreClockContextSource.PartWord word(int id, float x) {
        return new ScoreClockContextSource.PartWord(id, -1, -1, -1, "lyrics", "", "",
                new ScoreClockContextSource.Box(x, .14f, x + .23f, .22f),
                ScoreClockContextSource.WordRole.OUTSIDE_PART_SLOT, 0, "", ScoreClockContextSource.Status.OBSERVATION);
    }

    private static ScoreNoteEvent event(int m, int staff, float x, int y, int step) {
        return new ScoreNoteEvent(m, x, step, staff, 4, y / 800f, false,
                0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1);
    }

    private ScorePageInterpretation score(List<ScoreNoteEvent> events) {
        var facts = new ScoreClockContextSource(ScoreClockContextSource.Origin.unavailable(),
                events.size(), 6, 0, List.of(word(0,.13f),word(1,.38f)), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        return new ScorePageInterpretation(measures, events).withClockContextSource(facts);
    }

    private ScorePageInterpretation script() {
        return score(List.of(event(0,0,.15f,41,4),event(0,1,.25f,140,3),event(0,1,.65f,149,2),
                event(1,1,.5f,137,4),event(1,1,.8f,150,2)));
    }

    @Test public void onlyRemoveSourceFreeWordObservations() {
        var original = script();
        var revised = UnbarredText.apply(original, labels, ink, 800, 800, rows);
        assertEquals(List.of(original.notes().get(0)), revised.notes());
        assertEquals(1, revised.clockContextSource().noteCount());
        assertEquals(original.clockContextSource().partWords(), revised.clockContextSource().partWords());
        bars(120);
        assertSame(original, UnbarredText.apply(original, labels, ink, 800, 800, rows));
    }

    @Test public void independentClefBlocksRemoval() {
        var original = script();
        Arrays.fill(labels, 130 * 800 + 70, 130 * 800 + 90, (byte) 3);
        assertSame(original, UnbarredText.apply(original, labels, ink, 800, 800, rows));
    }

    @Test public void missingLedgerOrPeerKeepsOriginalAssignment() {
        var entry = event(0,1,.4f,194,-5).withStemDirection(1);
        var mate = event(0,2,.4f,210,9);
        var full = score(List.of(entry, mate, event(0,2,.8f,195,11).withStemDirection(1), event(0,2,.8f,211,9)));
        assertSame(full, UnbarredText.apply(full, labels, ink, 800, 800, rows));
        for (int y = 201; y <= 203; y++) Arrays.fill(ink, y * 800 + 171, y * 800 + 190, (byte) 0);
        var alone = score(List.of(entry, mate));
        assertSame(alone, UnbarredText.apply(alone, labels, ink, 800, 800, rows));
        var result = UnbarredText.apply(full, labels, ink, 800, 800, rows);
        var restored = result.notes().get(0);
        assertEquals(2, restored.staffIndex());
        assertEquals(11, restored.staffStep());
        assertEquals(entry.pageY(), restored.pageY(), 0);
        assertEquals(entry.positionInMeasure(), restored.positionInMeasure(), 0);
        assertEquals(entry.unbeamedDurationBeats(), restored.unbeamedDurationBeats(), 0);
    }
}
