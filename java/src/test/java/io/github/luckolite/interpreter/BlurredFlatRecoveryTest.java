// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original gray halos and unequal pale strokes, independent of score pixels. */
public class BlurredFlatRecoveryTest {
    static final int W = 100, H = 100;
    final byte[] gray = new byte[W * H];

    public BlurredFlatRecoveryTest() {
        Arrays.fill(gray, (byte) 255);
    }

    void ink(int l, int r, int t, int b, int value) {
        for (int y = t; y <= b; y++) for (int x = l; x <= r; x++) gray[y * W + x] = (byte) value;
    }

    void flat(int spine) {
        ink(30, 32, 25, 64, spine);
        ink(30, 41, 49, 50, 0);
        ink(30, 41, 60, 61, 0);
        ink(40, 41, 49, 61, 0);
    }

    void halo() {
        ink(29, 35, 24, 65, 230);
        ink(29, 44, 47, 63, 230);
    }

    Object make(String name, Object... args) throws Exception {
        var c =
                Class.forName(OmrScoreInterpreter.class.getName() + "$" + name)
                        .getDeclaredConstructors()[0];
        c.setAccessible(true);
        return c.newInstance(args);
    }

    boolean detect() throws Exception {
        var seed = make("Component", 55, 30, 41, 49, 64, 34f, 56f);
        var glyph = make("AccidentalCandidate", seed, (byte) 3);
        var head = make("Component", 120, 53, 69, 49, 61, 61f, 55f);
        var m =
                Arrays.stream(ChordAccidentalEvidence.class.getDeclaredMethods())
                        .filter(x -> x.getName().equals("rawFlatFromBowl"))
                        .findFirst()
                        .orElseThrow();
        m.setAccessible(true);
        return (boolean) m.invoke(null, gray, W, H, List.of(glyph), head, 16f);
    }

    @Test
    public void mediumSpineSurvivesLighterHalo() throws Exception {
        halo();
        flat(210);
        assertTrue(detect());
    }

    @Test
    public void paleSpineSurvivesLighterHalo() throws Exception {
        halo();
        flat(220);
        assertTrue(detect());
    }

    @Test
    public void unequalSharpSpinesNeverBecomeFlat() throws Exception {
        flat(220);
        ink(40, 41, 25, 64, 230);
        assertFalse(detect());
    }

    @Test
    public void unequalNaturalSpinesNeverBecomeFlat() throws Exception {
        ink(30, 32, 25, 51, 220);
        ink(40, 41, 38, 64, 230);
        ink(30, 41, 38, 39, 0);
        ink(30, 41, 50, 51, 0);
        assertFalse(detect());
    }

    @Test
    public void fadingTailStillMakesTheGlyphIncomplete() throws Exception {
        flat(220);
        ink(30, 32, 65, 88, 230);
        assertFalse(detect());
    }

    @Test
    public void absentSpineCannotBeSuppliedByHalo() throws Exception {
        halo();
        flat(255);
        ink(29, 35, 24, 46, 255);
        assertFalse(detect());
    }

    @Test
    public void isolatedFlatKeepsExistingBehavior() throws Exception {
        flat(220);
        assertTrue(detect());
    }

    @Test
    public void pixelsRemainUnchanged() throws Exception {
        halo();
        flat(220);
        var before = gray.clone();
        detect();
        assertArrayEquals(before, gray);
    }

    @Test public void clippedBowlNeedsOnePrintedPoleEndingAtTheBowl() throws Exception {
        byte[] labels = new byte[W*H];
        Arrays.fill(gray,(byte)143);
        ink(30,33,34,60,22);
        ink(30,42,45,47,22);
        ink(40,42,48,53,22);
        ink(35,41,54,56,22);
        ink(32,38,57,58,22);
        for (int y=39;y<=64;y++) for (int x=30;x<=42;x++)
            if ((gray[y*W+x]&255)<100) labels[y*W+x]=3;
        var seed = make("Component",105,30,42,39,64,35f,51f);
        var head = make("Component",160,48,64,45,59,55f,52f);
        var signs = List.of(make("AccidentalCandidate",seed,(byte)3));
        var m = Arrays.stream(ChordAccidentalEvidence.class.getDeclaredMethods())
                .filter(x -> x.getName().equals("flatBowlWithCrossingInk")).findFirst().orElseThrow();
        m.setAccessible(true);
        assertTrue((boolean)m.invoke(null,labels,gray,gray.clone(),W,H,signs,head,16f));
        assertFalse((boolean)m.invoke(null,labels,gray,gray,W,H,signs,head,16f));
        byte[] faded = gray.clone();
        for (int y=34;y<=44;y++) Arrays.fill(faded,y*W+30,y*W+34,(byte)143);
        assertFalse((boolean)m.invoke(null,labels,gray,faded,W,H,signs,head,16f));
        ink(30,33,59,74,22);
        assertFalse((boolean)m.invoke(null,labels,gray,gray.clone(),W,H,signs,head,16f));
        ink(30,33,61,74,143);
        ink(40,42,32,51,22);
        assertFalse((boolean)m.invoke(null,labels,gray,gray.clone(),W,H,signs,head,16f));
    }
}
