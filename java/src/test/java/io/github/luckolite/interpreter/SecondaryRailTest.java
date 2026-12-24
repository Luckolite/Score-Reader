// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.Test;
import static org.junit.Assert.*;

public class SecondaryRailTest {
    private static final int W = 180, H = 320;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(50,114,16,0,2),
            new PlayingTechniqueDetector.Staff(202,266,16,1,2));

    private static ScorePageInterpretation pair() {
        var left = new ScoreBeamSource.Anchor(0, 0);
        var right = new ScoreBeamSource.Anchor(0, 1);
        var group = new ScoreBeamSource.Group("run", List.of(
                new ScoreBeamSource.Column(List.of(left)), new ScoreBeamSource.Column(List.of(right))),
                List.of(1), List.of());
        var lower = new ScoreBeamSource.Anchor(0, 2);
        var source = new ScoreBeamSource(List.of(group), List.of(new ScoreBeamSource.Column(List.of(lower))),
                List.of(Optional.of(left), Optional.of(lower), Optional.of(right)));
        var notes = List.of(
                new ScoreNoteEvent(0, .25f, 1, 0, 2, 106f/H, false, 0, 2, 2, 0).withStemDirection(1),
                new ScoreNoteEvent(0, .35f, 0, 1, 2, 266f/H, false, 0, 0, 2, 1).withStemDirection(1),
                new ScoreNoteEvent(0, .55f, 3, 0, 2, 90f/H, false, 0, 2, 2, 0).withStemDirection(1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)), notes).withBeamSource(source);
    }

    private static byte[] ink(boolean secondary) {
        var g = new byte[W*H];
        Arrays.fill(g, (byte)255);
        for (int y = 25; y <= 106; y++) {
            Arrays.fill(g,y*W+53,y*W+56,(byte)0);
            if (y <= 90) Arrays.fill(g,y*W+107,y*W+110,(byte)0);
        }
        for (int y = 25; y <= 31; y++) {
            Arrays.fill(g,y*W+53,y*W+110,(byte)0);
            if (secondary) Arrays.fill(g,(y+13)*W+53,(y+13)*W+110,(byte)0);
        }
        return g;
    }

    @Test public void interleavedPairKeepsAllOwnersAcrossProjections() {
        var score = pair();
        var fixed = PrintedBeamCompletion.secondary(score, ink(true), ink(true), W, H, STAFFS);
        var source = fixed.beamSource();
        assertEquals(List.of(3), source.groups().get(0).bridges());
        assertEquals(score, fixed.withBeamSource(score.beamSource()));
        assertEquals(score.beamSource().noteOrigins(), source.noteOrigins());
        assertEquals(score.beamSource().detachedColumns(), source.detachedColumns());
        assertEquals(source, ScoreBeamSource.join(List.of(source.edited(List.of(0,1)), source.edited(List.of(2)))));
        assertSame(fixed, PrintedBeamCompletion.secondary(fixed, ink(true), ink(true), W, H, STAFFS));
    }

    @Test public void ambiguousOwnersAndUnconfirmedInkAreUntouched() {
        var score = pair();
        var g = ink(true);
        assertSame(score, PrintedBeamCompletion.secondary(score, g, g, W, H, STAFFS));
        assertSame(score, PrintedBeamCompletion.secondary(score, g, ink(false), W, H, STAFFS));
        assertSame(score, PrintedBeamCompletion.secondary(score, ink(false), g, W, H, STAFFS));
        var split = score.withBeamSource(score.beamSource().edited(List.of(0,0,2)));
        assertSame(split, PrintedBeamCompletion.secondary(split, ink(true), ink(true), W, H, STAFFS));
    }

    @Test public void chordTupletsNeedEveryOriginalOwnerAndBothRails() {
        var base = pair();
        var left = new ScoreBeamSource.Anchor(0, 3);
        var right = new ScoreBeamSource.Anchor(0, 4);
        var origins = new java.util.ArrayList<>(base.beamSource().noteOrigins());
        origins.add(Optional.of(left));
        origins.add(Optional.of(right));
        var group = new ScoreBeamSource.Group("dyads", List.of(
                new ScoreBeamSource.Column(List.of(origins.get(0).get(), left)),
                new ScoreBeamSource.Column(List.of(origins.get(2).get(), right))), List.of(1), List.of());
        var source = new ScoreBeamSource(List.of(group), base.beamSource().detachedColumns(), origins);
        var notes = new java.util.ArrayList<>(base.notes());
        notes.add(new ScoreNoteEvent(0, .25f, 3, 0, 2, 90f/H, false, 0, 2, 2, 0).withStemDirection(1));
        notes.add(new ScoreNoteEvent(0, .55f, 5, 0, 2, 74f/H, false, 0, 2, 2, 0).withStemDirection(1));
        notes.replaceAll(n -> n.staffIndex() == 0 ? n.withTupletRatio(3, 2) : n);
        var score = new ScorePageInterpretation(base.measures(), notes).withBeamSource(source);
        var g = ink(true);
        var fixed = PrintedBeamCompletion.secondary(score, g, g, W, H, STAFFS);
        assertEquals(List.of(3), fixed.beamSource().groups().get(0).bridges());
        assertEquals(score, fixed.withBeamSource(source));
        var shortView = score.withBeamSource(source.edited(List.of(0,1,2,3,-1)));
        assertSame(shortView, PrintedBeamCompletion.secondary(shortView, g, g, W, H, STAFFS));
        var single = ink(false);
        assertSame(score, PrintedBeamCompletion.secondary(score, single, single, W, H, STAFFS));
    }

    @Test public void wornShaftNeedsTwoRailsInEachPlane() {
        var score = pair();
        var g = ink(true);
        for (int y = 32; y <= 37; y++) Arrays.fill(g, y*W+53, y*W+56, (byte)255);
        var fixed = PrintedBeamCompletion.secondary(score, g, g.clone(), W, H, STAFFS);
        assertEquals(List.of(3), fixed.beamSource().groups().get(0).bridges());
        assertSame(score, PrintedBeamCompletion.secondary(score, g, ink(false), W, H, STAFFS));
    }
}
