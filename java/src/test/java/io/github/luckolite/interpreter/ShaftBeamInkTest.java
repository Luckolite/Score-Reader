// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ShaftBeamInkTest {
    private static final int W = 256, H = 224;
    private final byte[] gray = new byte[W * H], labels = new byte[W * H];
    private final List<PlayingTechniqueDetector.Staff> staff =
            List.of(new PlayingTechniqueDetector.Staff(48, 128, 20, 0, 1));

    private ScoreNoteEvent head(int x, int y, int dir, int beams) {
        return new ScoreNoteEvent(0, x / (float) W, Math.round((128 - y) / 10f), 0, 1, y / (float) H,
                false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0).withStemDirection(dir);
    }

    private ScorePageInterpretation page(int dir, ScoreNoteEvent suspect) {
        Arrays.fill(gray, (byte) 255);
        int y = 110 + dir * 70;
        for (int v = Math.min(y, 110); v <= Math.max(y, 110); v++)
            gray[v * W + 70] = gray[v * W + 150] = 0;
        for (int v = 104; v <= 116; v++) {
            Arrays.fill(gray, v * W + 70, v * W + 151, (byte) 0);
            Arrays.fill(labels, v * W + 70, v * W + 151, OmrMeasurePostProcessor.SYMBOL);
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(head(70 - dir * 10, y, dir, 1), suspect, head(150 - dir * 10, y, dir, 1)));
    }

    private ScorePageInterpretation apply(ScorePageInterpretation p) {
        return ShaftBeamInk.apply(p, labels, gray, W, H, staff);
    }

    @Test public void supportedEndpointAndInteriorArtifacts() {
        for (int dir : new int[]{-1, 1}) for (int x : new int[]{80, 110}) {
            var p = page(dir, head(x, 110, 0, 2));
            var result = apply(p);
            assertEquals(List.of(p.notes().get(0), p.notes().get(2)), result.notes());
            assertEquals(2, result.clockContextSource().noteCount());
        }
    }

    @Test public void needsBothStemsAndUninterruptedBeam() {
        var p = page(1, head(80, 110, -1, 0));
        assertEquals(2, apply(p).notes().size());
        for (int v = 130; v <= 165; v++) gray[v * W + 150] = (byte) 255;
        assertSame(p, apply(p));
        p = page(1, head(80, 110, -1, 0));
        for (int v = 104; v <= 116; v++) Arrays.fill(gray, v * W + 94, v * W + 120, (byte) 255);
        assertSame(p, apply(p));
        p = page(1, head(80, 110, -1, 0));
        Arrays.fill(labels, OmrMeasurePostProcessor.NOTEHEAD);
        assertSame(p, apply(p));
    }

    @Test public void overlappingHeadAndIndependentVoiceSurvive() {
        var p = page(-1, head(110, 110, 0, 0));
        for (int v = 100; v <= 120; v++) for (int u = 98; u <= 122; u++)
            if ((u - 110) * (u - 110) + (v - 110) * (v - 110) <= 100) gray[v * W + u] = 0;
        assertSame(p, apply(p));
        var n = head(110, 110, 0, 0);
        for (var guarded : List.of(n.withArticulations(4), n.withBoundaryTies(1),
                n.withFollowingRest(.5f), n.withStemDirection(-1), head(110, 110, 1, 1))) {
            p = page(-1, guarded);
            assertSame(p, apply(p));
        }
    }

    @Test public void protectsOwnedInkAndRemapsSurvivingPremises() {
        var raw = page(1, head(80, 110, 0, 1));
        for (int owner : new int[]{1, 2}) {
            var group = new ScoreClockContextSource.VoiceGroup(0, 0, 1, "a", 0,
                    ScoreClockContextSource.GroupKind.ATTACK_CHORD, List.of(owner), List.of(),
                    "a".repeat(64), "ink", ScoreClockContextSource.Status.SOURCE_PREMISE);
            var p = raw.withClockContextSource(new ScoreClockContextSource(
                    ScoreClockContextSource.Origin.unavailable(), 3, 1, 0, List.of(), List.of(), List.of(), List.of(),
                    List.of(), List.of(), List.of(group), List.of(), List.of()));
            var q = apply(p);
            if (owner == 1) assertSame(p, q);
            else assertEquals(2, q.notes().size());
            assertTrue(q.clockContextSource().ownsNote(1));
        }
    }
}
