// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Synthetic opening staves. The first attack is to the right of the signs. */
public class EnsembleTimeSignTest {
    private static final int W = 480, H = 720, STEP = 160;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H], raw = new byte[W * H];
    private final List<PlayingTechniqueDetector.Staff> staffs = new ArrayList<>();
    private ScorePageInterpretation score;

    private void row(int index, boolean cut, boolean empty, int dx, boolean originalOnly) {
        var source = new HeaderSymbolNormalizationTest.Page(cut, true);
        if (empty) source.eraseSign();
        for (int y = 40; y < 180; y++) {
            int at = (STEP * index + y) * W + dx;
            System.arraycopy(source.gray, y * W, raw, at, W - dx);
            if (!originalOnly) {
                System.arraycopy(source.gray, y * W, gray, at, W - dx);
                System.arraycopy(source.labels, y * W, labels, at, W - dx);
            }
        }
    }

    private void page(int count, boolean cut) {
        Arrays.fill(gray, (byte) 255);
        Arrays.fill(raw, (byte) 255);
        Arrays.fill(labels, (byte) 0);
        staffs.clear();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < count; i++) {
            row(i, cut, false, 0, false);
            int top = 80 + STEP * i;
            staffs.add(new PlayingTechniqueDetector.Staff(top, top + 64, 16, i, count));
            notes.add(new ScoreNoteEvent(0, .5f, 0, i, count, (top + 32f) / H, false, 0, 0, 2, 1f));
        }
        int n = cut ? 2 : 4;
        var digest = ScoreClockContextCapture.digest(gray);
        var origin = new ScoreClockContextSource.Origin("", -1, 0, W, H, digest,
                ScoreClockContextCapture.digest(labels));
        var context = new ScoreClockContextSource(origin, count, 1, 0, List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        score = new ScorePageInterpretation(List.of(new MeasureRegion(.15f, .7f, .06f, .96f)),
                notes, 1, List.of(), List.of(), List.of(new ScoreMeterChange(0, n, n)), List.of())
                .withClockContextSource(context);
    }

    private ScorePageInterpretation read() {
        var opening = new MeterChangeDetector.OpeningMeterOwnership(score.notes(), null);
        return PairedStaffHeader.retainTimeSign(score, null, opening, gray, W, H, labels, raw, staffs);
    }

    @Test public void alignedCopiesSupplyActualSymbolsWithoutChangingTiming() {
        for (int n : new int[] {3, 4}) for (boolean cut : new boolean[] {false, true}) {
            page(n, cut);
            var result = read();
            assertEquals(score.notes(), result.notes());
            assertEquals(score.meterChanges(), result.meterChanges());
            var reads = result.clockContextSource().meters();
            assertEquals(1, reads.size());
            assertEquals(cut ? "\uD834\uDD35" : "\uD834\uDD34", reads.get(0).text());
            assertEquals(n, reads.get(0).votes());
            score = score.withMeterChanges(List.of());
            assertSame(score, read());
        }
    }

    @Test public void disagreementOrLostCopiesWithholdTheSign() {
        for (int n : new int[] {3, 4}) for (boolean cut : new boolean[] {false, true}) {
            page(n, cut);
            row(1, !cut, false, 0, true);
            assertSame(score, read());
            row(1, cut, true, 0, true);
            assertSame(score, read());
            row(1, cut, false, 0, true);
            assertNotSame(score, read());
            row(1, cut, false, 18, false);
            assertNull(PairedStaffHeader.ensembleTimeSign(score, labels, gray, raw, W, H, staffs));
            row(1, !cut, false, 0, false);
            assertNull(PairedStaffHeader.ensembleTimeSign(score, labels, gray, raw, W, H, staffs));
            row(1, cut, true, 0, false);
            assertNull(PairedStaffHeader.ensembleTimeSign(score, labels, gray, raw, W, H, staffs));
            page(n, cut);
            staffs.remove(n - 1);
            assertSame(score, read());
        }
    }
}
