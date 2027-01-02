// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class ShaftLedgerTest {
    private static final int W=216, H=192;

    private static float[] read(boolean stem, boolean ledger, boolean ambiguous) throws Exception {
        var staff = new OmrScoreInterpreter.Staff(56,120,16);
        var bar = new MeasureRegion(0,1,0,1);
        var physical = new SelectedMeasureOrigins.PhysicalMember(staff,
                new int[]{56,72,88,104,120},16,0,W-1,0,null);
        physical.resolvedRegions.put(bar,true);
        var frame = staff.getClass().getDeclaredField("regionalPitchFrame");
        var constructor = frame.getType().getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        frame.set(staff,constructor.newInstance(physical,new OmrScoreInterpreter.RegionalPitchBudget()));
        var target = OmrScoreInterpreter.class;
        var type = Class.forName(target.getName()+"$Component");
        var create = type.getDeclaredConstructors()[0];
        create.setAccessible(true);
        var lower = create.newInstance(230,90,110,129,143,100f,136f);
        var upper = create.newInstance(230,90,110,105,119,100f,112f);
        var test = RegionalPitchFrames.class.getDeclaredMethod("lowerHeadOnPrintedLedger",staff.getClass(),type,List.class,
                byte[].class,byte[].class,int.class,int.class,MeasureRegion.class,float[].class);
        test.setAccessible(true);
        byte[] ink=new byte[W*H];
        Arrays.fill(ink,(byte)235);
        if (stem) for (int y=80;y<=136;y++) ink[y*W+110]=0;
        if (ledger) for (int y=135;y<=137;y++)
            Arrays.fill(ink,y*W+82,y*W+119,(byte)0);
        var heads=ambiguous ? List.of(lower,upper,upper) : List.of(lower,upper);
        return (float[])test.invoke(null,staff,lower,heads,ink,ink.clone(),W,H,bar,new float[]{126,18});
    }

    @Test public void firstLedgerSharesTheProvenShaft() throws Exception {
        assertArrayEquals(new float[]{120,16},read(true,true,false),0);
        assertNull(read(false,true,false));
        assertNull(read(true,false,false));
        assertNull(read(true,true,true));
    }
}
