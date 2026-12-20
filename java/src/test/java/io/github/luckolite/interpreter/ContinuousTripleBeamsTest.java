// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class ContinuousTripleBeamsTest {
    private static final int W = 500, H = 280;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS =
            List.of(new PlayingTechniqueDetector.Staff(80, 160, 20, 0, 1));

    @Test public void threeContinuousRailsOwnEveryStemAndRemoveFalseTremolo() {
        var page = page();
        byte[] raw = ink(3, true);
        var repaired = ContinuousTripleBeams.apply(page, raw, raw.clone(), W, H, STAFFS);
        assertEquals(8, repaired.notes().size());
        assertTrue(repaired.notes().stream().allMatch(n -> n.beamCount() == 3
                && n.stemDirection() == -1 && NoteOrnament.tremoloBeams(n.articulations()) == 0));
        assertEquals(List.of(7, 7, 7, 7, 7, 7, 7), repaired.beamSource().groups().get(0).bridges());
    }

    @Test public void insufficientRailsOrShaftContinuityCannotReplaceExistingOwnership() {
        var page = page();
        byte[] good = ink(3, true), doubleRail = ink(2, true), broken = ink(3, false);
        assertSame(page, ContinuousTripleBeams.apply(page, good, doubleRail, W, H, STAFFS));
        assertSame(page, ContinuousTripleBeams.apply(page, doubleRail, doubleRail.clone(), W, H, STAFFS));
        assertSame(page, ContinuousTripleBeams.apply(page, broken, broken.clone(), W, H, STAFFS));
    }

    private static ScorePageInterpretation page() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 8; i++) {
            int x = 80 + 43 * i, y = 110 - 3 * i;
            int beams = i < 2 || i == 7 ? 3 : 1;
            var note = new ScoreNoteEvent(0, x / (float) W, 5, 0, 1, y / (float) H,
                    false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(i == 0 ? 0 : -1);
            if (i == 4) note = note.withArticulations(NoteOrnament.withTremolo(note.articulations(), 2));
            notes.add(note);
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .9f)), notes)
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), List.of(), List.of()));
    }

    private static byte[] ink(int rails, boolean stems) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte)255);
        for (int i = 0; i < rails; i++) {
            int rail = 158 - i * 11;
            for (int x = 72; x <= 373; x++)
                for (int dy = -2; dy <= 2; dy++) gray[(rail + dy) * W + x] = 0;
        }
        for (int i = 0; i < 8; i++) {
            if (!stems && i == 4) continue;
            int x = 72 + 43 * i;
            for (int y = 110 - 3 * i; y <= 158; y++) gray[y * W + x] = 0;
        }
        return gray;
    }
}
