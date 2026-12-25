// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ScriptRailGroupsTest {
    private static final int W = 1420, H = 190;
    private final byte[] ink = new byte[W*H];
    private final ScriptRailGroups.Reader reader = new ScriptRailGroups.Reader(
            new LoopedDownFlags.Ink(ink,W,H,16),54,16);
    private final List<PlayingTechniqueDetector.Staff> staff = List.of(
            new PlayingTechniqueDetector.Staff(54,118,16,0,1));

    private void block(int x, int y, int w, int h) {
        for (int i = y; i < y+h; i++) Arrays.fill(ink,W*i+x,W*i+x+w,(byte)0);
    }

    @Test public void crossingStemsNeedBothRails() {
        Arrays.fill(ink,(byte)255);
        var a = new ScriptRailGroups.Head(100,126,108,-1);
        var b = new ScriptRailGroups.Head(140,62,148,1);
        block(108,80,41,7);
        assertEquals(1,reader.bridges(a,b));
        block(108,93,41,7);
        assertEquals(2,reader.bridges(a,b));
        assertEquals(0,reader.bridges(a,new ScriptRailGroups.Head(140,62,148,-1)));
    }

    private ScorePageInterpretation sample(boolean marks) {
        Arrays.fill(ink,(byte)255);
        var notes = new ArrayList<ScoreNoteEvent>();
        var bars = new ArrayList<MeasureRegion>();
        for (int k=0; k<5; k++) block(0,54+16*k,W,1);
        int left = 0;
        for (int m=0; m<3; m++) {
            int length = m == 0 ? 320 : 550;
            bars.add(new MeasureRegion((float)left/W,(float)(left+length)/W,0,1));
            for (int j=0; j < (m == 0 ? 2 : 4); j++) {
                int count = j == 1 ? 3 : 2, x = left + 86 + 125*j;
                if (count == 3 && marks) {
                    block(x-51,49,8,8);
                    block(x-37,49,8,8);
                    block(x-42,55,4,19);
                }
                for (int i=0; i<count; i++) {
                    int u=x+32*i;
                    block(u-7,63,15,15);
                    block(u+7,70,2,65);
                    if (i != 1 || count != 3) notes.add(new ScoreNoteEvent(m,(float)(u-left)/length,6,0,1,
                            (m == 2 && j == 0 && i == 0 ? 72f : 70f)/H,false,0,1,
                            m == 2 && j == 0 && i == 0 ? ScoreNoteEvent.ACCIDENTAL_SHARP : ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0));
                }
                block(x+7,129,32*(count-1)+2,7);
                if (count == 3) block(x+7,117,66,7);
            }
            left += length;
        }
        return new ScorePageInterpretation(bars,notes);
    }

    @Test public void repeatedClosedGroupsProvePickupAndOmittedAttacks() {
        var input = sample(true);
        var result = ScriptRailGroups.apply(input,ink,W,H,staff,0);
        assertTrue(result.openingPickup());
        assertEquals(23,result.notes().size());
        var sharp = result.notes().stream().filter(n -> n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_SHARP).findFirst().orElseThrow();
        assertEquals(72f/H,sharp.pageY(),0f);
        assertEquals(3,result.rests().size());
        assertEquals(10,result.beamSource().groups().size());
        var timing = new java.util.IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        ScriptRailGroups.place(result,timing);
        assertEquals(18,timing.size());
    }

    @Test public void blankSpaceDoesNotAuthorizeARest() {
        var input = sample(false);
        assertSame(input,ScriptRailGroups.apply(input,ink,W,H,staff,0));
    }

    @Test public void lowHeadBodyDistinguishesLedgerFromSpaceBelow() {
        var centered = new ScriptRailGroups.Reader(reader.ink(),54,16,true);
        Arrays.fill(ink,(byte)255);
        var hit = new ScriptRailGroups.Head(100,151,102,-1);
        block(84,132,33,4);
        block(84,148,33,4);
        assertEquals(-4, centered.ledgerStep(hit));
        block(94,152,13,9);
        assertEquals(-5, centered.ledgerStep(hit));
    }

    @Test public void dotRequiresDetachedInkBeyondTheLedger() {
        var centered = new ScriptRailGroups.Reader(reader.ink(),54,16,true);
        Arrays.fill(ink,(byte)255);
        var first = new ScriptRailGroups.Head(100,134,102,-1);
        var next = new ScriptRailGroups.Head(170,118,172,-1);
        block(84,132,33,4);
        assertNull(centered.lead(first,next));
        block(133,123,5,6);
        assertTrue(centered.lead(first,next).dotted());
        block(133,117,5,22);
        assertNull(centered.lead(first,next));
    }
}
