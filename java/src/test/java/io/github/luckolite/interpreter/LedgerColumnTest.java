// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerColumnTest {
    private ScoreNoteEvent note(float x,int y,int step) {
        return new ScoreNoteEvent(0,x,step,1,2,y/500f,false,0,1,2,0).withStemDirection(-1);
    }

    @Test public void bothLowerHeadsMustBeConsistent() {
        var a=note(.2f,100,13);
        var b=note(.8f,101,14);
        var first=note(.2f,120,11);
        var second=note(.2f,150,8);
        var third=note(.8f,122,11);
        assertTrue(RepeatedLedgerDyad.sameColumn(List.of(a,b,first,second,third,note(.8f,152,8)),b,a,500,300,20));
        assertFalse(RepeatedLedgerDyad.sameColumn(List.of(a,b,first,second,third,note(.8f,157,8)),b,a,500,300,20));
    }

    @Test public void ledgerMustBeBelowAndNotThroughHead() {
        byte[] g=new byte[100*100];
        Arrays.fill(g,(byte)255);
        assertFalse(RepeatedLedgerDyad.spaceAbove(g,100,100,50,50,16));
        for (int y=58; y<=60; y++) Arrays.fill(g,100*y+35,100*y+66,(byte)0);
        assertTrue(RepeatedLedgerDyad.spaceAbove(g,100,100,50,50,16));
        Arrays.fill(g,5035,5066,(byte)0);
        assertFalse(RepeatedLedgerDyad.spaceAbove(g,100,100,50,50,16));
    }
}
