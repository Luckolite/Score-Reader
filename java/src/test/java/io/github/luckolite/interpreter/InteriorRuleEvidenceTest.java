// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class InteriorRuleEvidenceTest {
    private static final int W=360, H=240;
    private static byte[] ruled(int lines, boolean broken, boolean dense) {
        var plane = new byte[W*H];
        Arrays.fill(plane,(byte)224);
        for(int x=42;x<=318;x++) {
            int floor=135+Math.round((x-42)*.16f);
            if(broken && x>90 && x<175)continue;
            for(int r=0;r<lines;r++) {
                for(int y=-1;y<=1;y++)plane[(floor-12*r+y)*W+x]=25;
            }
            if(dense && x%27<11) for(int y=-50;y<=4;y++)plane[(floor+y)*W+x]=30;
        }
        return plane;
    }

    private static boolean accepts(byte[] raw,byte[] prepared) throws Exception {
        var type=Class.forName(OmrMeasurePostProcessor.class.getName()+"$Rail");
        var constructor=type.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        var m=OmrMeasurePostProcessor.class.getDeclaredMethod("boundedRailProof",type,type,byte[].class,
                byte[].class,int.class,int.class,float.class);
        m.setAccessible(true);
        return (boolean)m.invoke(null,constructor.newInstance(42,135f,12f),constructor.newInstance(318,179f,12f),
                raw,prepared,W,H,12f);
    }

    @Test public void alignedDenseRulesSurviveOcclusion() throws Exception {
        assertTrue(accepts(ruled(5,false,true),ruled(5,false,true)));
    }
    @Test public void aMissingLineOrOneBrokenPlaneIsInsufficient() throws Exception {
        assertFalse(accepts(ruled(4,false,false),ruled(5,false,false)));
        assertFalse(accepts(ruled(5,false,false),ruled(5,true,false)));
    }
    @Test public void solidBandsCannotReplaceSeparateRules() throws Exception {
        byte[] solid=new byte[W*H];
        assertFalse(accepts(solid,solid.clone()));
    }
}
