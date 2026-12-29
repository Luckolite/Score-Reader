// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class RecoveredFinalStaffTailTest {
    private static final int WIDTH=1700, HEIGHT=1000, TOP=730, GAP=12, INNER=1348, OUTER=1357;
    private static final List<Integer> PRIOR=List.of(110, 420, 882, 1120);

    @Test public void recoversBothMeasuresBeforeACorroboratedFinalDoubleRule() throws Exception {
        List<Integer> cuts=read(true);
        assertEquals(6,cuts.size());
        assertEquals(List.of(110,420,882),cuts.subList(0,3));
        assertTrue(Math.abs(cuts.get(3)-1090)<=2);
        assertTrue(Math.abs(cuts.get(4)-1220)<=2);
        assertTrue(Math.abs(cuts.get(5)-OUTER)<=2);
    }

    @Test public void rejectsTheEndingWhenOnePlaneHasNoOuterShaft() throws Exception {
        assertEquals(PRIOR,read(false));
    }

    private List<Integer> read(boolean intact) throws Exception {
        byte[] raw=new byte[WIDTH*HEIGHT], labels=new byte[raw.length];
        Arrays.fill(raw,(byte)240);
        for(int line=0;line<5;line++) {
            int y=TOP+line*GAP;
            Arrays.fill(raw,y*WIDTH+110,y*WIDTH+OUTER+2,(byte)63);
            Arrays.fill(raw,(y+1)*WIDTH+110,(y+1)*WIDTH+OUTER+2,(byte)63);
        }
        for(int x:new int[]{420,882,1090,1220,INNER,OUTER}) {
            for(int y=TOP;y<=TOP+4*GAP;y++) {
                int half=x==OUTER?2:0;
                for(int q=x-half;q<=x+half;q++) {
                    raw[y*WIDTH+q]=26;
                    labels[y*WIDTH+q]=OmrMeasurePostProcessor.STEM_OR_REST;
                }
            }
        }
        for(int x:new int[]{1136,1271})
            for(int dy=-4;dy<=4;dy++)
                for(int dx=-7;dx<=7;dx++)
                    if(dx*dx/49f+dy*dy/16f<1) {
                        int i=(TOP+20+dy)*WIDTH+x+dx;
                        raw[i]=28;
                        labels[i]=OmrMeasurePostProcessor.NOTEHEAD;
                    }
        byte[] prepared=raw.clone();
        if(!intact) for(int y=TOP;y<=TOP+4*GAP;y++)
            if((y-TOP)%GAP>1) Arrays.fill(prepared,y*WIDTH+OUTER-3,y*WIDTH+OUTER+4,(byte)240);
        var systems=new ArrayList<OmrMeasurePostProcessor.SystemRun>();
        for(int i=5;i>=0;i--) {
            int top=TOP-i*122;
            systems.add(new OmrMeasurePostProcessor.SystemRun(
                new OmrMeasurePostProcessor.StaffRun(top,top+4*GAP,GAP,110,1120,PRIOR,0)));
        }
        var method=OmrMeasurePostProcessor.class.getDeclaredMethod("recoverSparseFinalStaffTail",
                List.class,byte[].class,byte[].class,byte[].class,int.class,int.class,SelectedMeasureOrigins.class);
        method.setAccessible(true);
        method.invoke(null,systems,labels,prepared,raw,WIDTH,HEIGHT,null);
        return systems.get(5).boundaries;
    }
}
