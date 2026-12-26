// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class CompactPrintedFlagsTest {
    private static final int W = 420, H = 220, G = 10, Y = 110;
    private final byte[] ink = new byte[W * H];
    private final List<PlayingTechniqueDetector.Staff> staff =
            List.of(new PlayingTechniqueDetector.Staff(Y - 20, Y + 20, G, 0, 1));

    public CompactPrintedFlagsTest() { Arrays.fill(ink, (byte) 255); }

    private ScorePageInterpretation page(int attacks, int sign) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < attacks; i++)
            notes.add(new ScoreNoteEvent(0, (50 + i * 60) / (float) W, 4, 0, 1, .5f,
                    false, 0, 1, 2, 0).withStemDirection(sign));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
    }

    private void flag(int ix, int sign, int ribbons, int length) {
        int axis = 50 + ix * 60 + sign * 5;
        for (int i = 0; i <= length; i++) ink[(Y - sign * i) * W + axis] = 0;
        for (int i = 0; i < ribbons; i++)
            for (int x = 1; x <= 9; x++)
                for (int d = 2; d <= 4; d++)
                    ink[(Y - sign * (length - x - d - i * 8)) * W + axis + x] = 0;
    }

    private ScorePageInterpretation read(ScorePageInterpretation page) {
        return DottedFlagClosure.compactFlags(page, ink, ink.clone(), W, H, staff);
    }

    @Test public void doubleAndTripleAreDistinguishedBeforeACompleteClockIsAvailable() {
        for (int sign : new int[] {1, -1}) {
            Arrays.fill(ink, (byte) 255);
            flag(0, sign, 2, 35);
            flag(1, sign, 3, 43);
            var input = page(6, sign);
            var changed = read(input);
            assertEquals(2, changed.notes().get(0).beamCount());
            assertEquals(3, changed.notes().get(1).beamCount());
            assertEquals(1, changed.notes().get(2).beamCount());
            assertSame(changed, read(changed));
            assertSame(input.clockContextSource(), changed.clockContextSource());
        }
    }

    @Test public void guardCompleteClockPickupAmbiguousLengthAndExcessiveCorrection() {
        var input = page(5, 1);
        flag(0, 1, 2, 43);
        assertSame(input, read(input));
        flag(1, 1, 2, 35);
        var exact = page(4, 1);
        assertSame(exact, read(exact));
        var pickup = input.withOpeningPickup(true);
        assertSame(pickup, read(pickup));
        flag(2, 1, 3, 43);
        assertSame(input, read(input));
    }

    @Test public void missingSourceOrExplicitBeamOwnershipProtectTheExistingValue() {
        var input = page(5, -1);
        flag(0, -1, 2, 35);
        byte[] blank = new byte[ink.length];
        Arrays.fill(blank, (byte) 255);
        assertSame(input, DottedFlagClosure.compactFlags(input, ink, blank, W, H, staff));
        assertSame(input, DottedFlagClosure.compactFlags(input, ink, ink, W, H, staff));
        var a = new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, 0)));
        var b = new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, 1)));
        var group = new ScoreBeamSource.Group("pair", List.of(a, b), List.of(1), List.of());
        var linked = input.withBeamSource(ScoreBeamSource.capture(0, 5, List.of(group), List.of()));
        assertSame(linked, read(linked));
    }
}
