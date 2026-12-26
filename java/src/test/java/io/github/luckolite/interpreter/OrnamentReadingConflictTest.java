// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class OrnamentReadingConflictTest {
    private static final int W = 360, H = 280, GW = 25, GH = 9;
    private static final int[] PRINTED = {NoteOrnament.TRILL, NoteOrnament.TURN,
            NoteOrnament.INVERTED_TURN, NoteOrnament.MORDENT, NoteOrnament.INVERTED_MORDENT};
    private static final int[] RETAINED = {NoteOrnament.TRILL, NoteOrnament.TURN,
            NoteOrnament.INVERTED_TURN, NoteOrnament.MORDENT, NoteOrnament.INVERTED_MORDENT,
            NoteOrnament.SLIDE | NoteOrnament.FROM_PREVIOUS, NoteOrnament.GLISSANDO};

    @Test
    public void oneClassifierCannotInventAThirdKindByCombiningItWithAnother() {
        for (int observed : PRINTED)
            for (int retained : RETAINED)
                assertEquals("retained=" + retained + " observed=" + observed, retained,
                        interpret(NoteArticulation.ACCENT | retained, observed, false)
                                & (NoteOrnament.TYPE_MASK | NoteOrnament.FROM_PREVIOUS));
    }

    @Test
    public void unopposedObservationsAndIndependentArticulationsSurvive() {
        for (int observed : PRINTED)
            assertEquals(NoteArticulation.ACCENT | observed, interpret(NoteArticulation.ACCENT, observed, false));
    }

    @Test
    public void auxiliaryAccidentalsMergeOnlyWhenTheEarlierReadingLeavesTheSlotEmpty() {
        int earlier = NoteOrnament.withAccidental(NoteOrnament.TURN, true, ScoreNoteEvent.ACCIDENTAL_FLAT);
        int observed = NoteOrnament.withAccidental(NoteOrnament.TURN, true, ScoreNoteEvent.ACCIDENTAL_NATURAL);
        assertEquals(observed, interpret(NoteOrnament.TURN, NoteOrnament.TURN, true));
        assertEquals(earlier, interpret(earlier, NoteOrnament.TURN, true));
        assertEquals(observed, interpret(observed, NoteOrnament.TURN, true));
    }

    private static int interpret(int retained, int observed, boolean auxiliaryNatural) {
        byte[] glyph = new byte[GW * GH], page = new byte[W * H];
        Arrays.fill(glyph, (byte) 255);
        Arrays.fill(page, (byte) 255);
        for (int x = 0; x < GW; x++) {
            int y = 1 + Math.abs(x % 12 - 6);
            for (int d = -1; d <= 1; d++) glyph[(y + d) * GW + x] = 0;
        }
        for (int row = 0; row < GH; row++) System.arraycopy(glyph, row * GW, page, (110 + row) * W + 168, GW);
        var recognizer = new PortableOrnamentGlyphs();
        recognizer.add(glyph, GW, GH, observed, false);
        if (auxiliaryNatural) {
            byte[] natural = new byte[12 * 16];
            Arrays.fill(natural, (byte) 255);
            for (int y : new int[]{0, 1, 14, 15})
                for (int x = 0; x < 12; x++) natural[y * 12 + x] = 0;
            recognizer.add(natural, 12, 16, 2, true);
            for (int y = 0; y < 16; y++) System.arraycopy(natural, y * 12, page, (84 + y) * W + 174, 12);
        }
        var measure = new MeasureRegion(0, 1, 150f / H, 214f / H);
        var note = new ScoreNoteEvent(0, .5f, 4, 0, 1, 179f / H, false).withArticulations(retained);
        return PortableNoteOrnaments.applyWithAlignedStaffs(recognizer, page, W, H, List.of(measure), List.of(note),
                List.of(), List.of(new PlayingTechniqueDetector.Staff(150, 214, 16, 0, 1))).get(0).articulations();
    }
}
