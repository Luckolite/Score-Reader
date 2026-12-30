// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleBeamThicknessTest {
    private static final int W = 400, H = 480, Y = 220, S = 16;
    private final byte[] g = new byte[W * H];
    private final List<PlayingTechniqueDetector.Staff> staves = List.of(
            new PlayingTechniqueDetector.Staff(40, 104, S, 0, 3),
            new PlayingTechniqueDetector.Staff(188, 252, S, 1, 3),
            new PlayingTechniqueDetector.Staff(348, 412, S, 2, 3));

    public EnsembleBeamThicknessTest() {
        Arrays.fill(g, (byte)255);
    }

    private void draw(int x, int dir, boolean thick, boolean shafts) {
        int left = x + dir*8;
        for (int i = 43; i <= (thick ? 69 : 55); i++) {
            int y = Y-dir*i;
            Arrays.fill(g, y*W+left, y*W+left+33, (byte)0);
        }
        if (shafts) for (int i = 0; i < 50; i++) {
            int y = Y-dir*i;
            g[y*W+left] = g[y*W+left+32] = 0;
        }
    }

    private static ScoreNoteEvent note(int x, int step, int dir, int beams) {
        return new ScoreNoteEvent(0, x/(float)W, step, 1, 3, (Y+(4-step)*8f)/H, false, 0, beams)
                .withStemDirection(dir);
    }

    private static ScorePageInterpretation row(List<ScoreNoteEvent> notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
    }

    private static ScorePageInterpretation passage(int dir) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i=0; i<8; i++) {
            notes.add(note(64+32*i, 4, -1, 2));
            if (i == 3) notes.add(note(160, -3, dir, 2));
        }
        return row(notes);
    }

    private ScorePageInterpretation apply(ScorePageInterpretation p) {
        return EnsembleBeamThickness.apply(p, g, W, H, staves);
    }

    @Test public void removeOnlyAliasInsideRail() {
        draw(160, -1, true, true);
        var result = apply(passage(0));
        assertEquals(8, result.notes().size());
        assertEquals(8, result.clockContextSource().noteCount());
        assertSame(result, apply(result));
    }

    @Test public void shortRailPatchMustAccountForExactlyTheExcess() {
        draw(160, -1, true, true);
        var notes = new ArrayList<>(passage(0).notes());
        notes.set(4, notes.get(4).withBeamCount(1));
        assertEquals(8, apply(row(notes)).notes().size());
        notes.set(7, notes.get(7).withBeamCount(1));
        assertEquals(9, apply(row(notes)).notes().size());
    }

    @Test public void preserveIndependentlyStemmedOctave() {
        draw(160, -1, true, true);
        var p = passage(1);
        assertSame(p, apply(p));
    }

    @Test public void preserveThinBeam() {
        draw(160, -1, false, true);
        var p = passage(0);
        assertSame(p, apply(p));
    }

    @Test public void requireBothStems() {
        draw(160, -1, true, false);
        var p = passage(0);
        assertSame(p, apply(p));
    }

    private ScorePageInterpretation repeated() {
        return row(List.of(note(32,4,1,1), note(96,4,1,1), note(160,4,1,2),
                note(192,4,1,1), note(224,4,1,1)));
    }

    @Test public void assignSecondBeamToBothEnds() {
        draw(160, 1, true, true);
        draw(192, 1, false, true);
        var result = apply(repeated());
        assertEquals(2, result.notes().get(3).beamCount());
        assertEquals(1, result.notes().get(4).beamCount());
        assertSame(result, apply(result));
    }

    @Test public void conflictingBeamWidthsAbstain() {
        draw(160, 1, true, true);
        draw(192, 1, true, true);
        var p = repeated();
        assertSame(p, apply(p));
    }

    private ScorePageInterpretation rowOfEighths(int dir) {
        return row(List.of(note(96, 4, dir, 1), note(128, 4, dir, 3), note(160, 4, dir, 2)))
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 8)));
    }

    @Test public void singleRailMustJoinAllThreeShafts() {
        for (int dir : new int[]{1, -1}) {
            Arrays.fill(g, (byte)255);
            var p = rowOfEighths(dir);
            draw(96, dir, false, true);
            assertSame(p, EnsembleBeamThickness.singleBridges(p, g, g, W, H, staves));
            draw(128, dir, false, true);
            var q = EnsembleBeamThickness.singleBridges(p, g, g, W, H, staves);
            assertEquals(List.of(1, 1, 1), q.notes().stream().map(ScoreNoteEvent::beamCount).toList());
            var other = row(p.notes());
            assertSame(other, EnsembleBeamThickness.singleBridges(other, g, g, W, H, staves));
            var raw = g.clone();
            for (int j = 27; j <= 36; j++) {
                int offset = (Y-dir*j)*W + 128 + dir*8;
                Arrays.fill(raw, offset, offset+18, (byte)0);
            }
            assertSame(p, EnsembleBeamThickness.singleBridges(p, g, raw, W, H, staves));
            assertSame(p, EnsembleBeamThickness.singleBridges(p, raw, g, W, H, staves));
            draw(128, dir, true, true);
            assertSame(p, EnsembleBeamThickness.singleBridges(p, g, g, W, H, staves));
        }
    }

    @Test public void preservesPriorBeamOwnersAndWrittenRests() {
        draw(96, 1, false, true);
        draw(128, 1, false, true);
        var page = rowOfEighths(1);
        var a = new ScoreBeamSource.Anchor(0, 1);
        var b = new ScoreBeamSource.Anchor(0, 2);
        var pair = List.of(new ScoreBeamSource.Column(List.of(a)), new ScoreBeamSource.Column(List.of(b)));
        var group = new ScoreBeamSource.Group("printed", pair, List.of(3), List.of());
        var source = new ScoreBeamSource(List.of(group), List.of(),
                List.of(java.util.Optional.empty(), java.util.Optional.of(a), java.util.Optional.of(b)));
        var owned = page.withBeamSource(source);
        assertSame(owned, EnsembleBeamThickness.singleBridges(owned, g, g, W, H, staves));
        var rest = new ScoreRestEvent(0, .1f, .5f, .04f, 1, 3, .25f, ScoreRestEvent.Kind.LITERAL);
        var interrupted = page.withRests(List.of(rest));
        assertSame(interrupted, EnsembleBeamThickness.singleBridges(interrupted, g, g, W, H, staves));
    }

    @Test public void exchangedBeamEndsNeedOppositeDepthsAndAContinuousShaft() {
        byte[] labels = new byte[g.length];
        int first = 130, last = 295;
        for (int x : new int[]{first, last}) {
            for (int dy = 36; dy <= (x == first ? 46 : 60); dy++) {
                if (dy >= 47 && dy <= 48) continue;
                int at = (Y-dy)*W+x;
                Arrays.fill(labels, at-40, at+13, OmrMeasurePostProcessor.SYMBOL);
                Arrays.fill(g, at-40, at+13, (byte) 25);
            }
            for (int y = Y-36; y < Y; y++) {
                labels[y*W+x+12] = OmrMeasurePostProcessor.STEM_OR_REST;
                g[y*W+x+12] = 25;
            }
        }
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 7; i++) notes.add(note(20 + 55*i, 4, 1, i >= 2 && i <= 4 ? 2 : 1));
        var score = row(notes);
        var read = EnsembleBeamThickness.closedGroups(score, labels, g, g.clone(), W, H, staves);
        assertEquals(List.of(1,1,1,2,2,2,1), read.notes().stream().map(ScoreNoteEvent::beamCount).toList());
        byte[] broken = g.clone();
        for (int y = Y-35; y < Y; y++) broken[y*W+last+12] = (byte) 255;
        assertSame(score, EnsembleBeamThickness.closedGroups(score, labels, g, broken, W, H, staves));
        byte[] fused = g.clone();
        for (int dy = 47; dy <= 48; dy++) Arrays.fill(fused, (Y-dy)*W+last-40, (Y-dy)*W+last+12, (byte) 25);
        assertSame(score, EnsembleBeamThickness.closedGroups(score, labels, g, fused, W, H, staves));
        int hook = (Y-38)*W+first+26;
        labels[hook] = OmrMeasurePostProcessor.SYMBOL;
        g[hook] = 25;
        assertSame(score, EnsembleBeamThickness.closedGroups(score, labels, g, g.clone(), W, H, staves));
    }
}
