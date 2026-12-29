// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class FiniteInterlineAxisTest {
    private static final int W=220,H=160,X=112,TOP=59,GAP=12,BOTTOM=TOP+4*GAP;

    @Test public void staffCrossingsCanHideTheAxisContrast() throws Exception {
        byte[] original=staff(true,false);
        byte[] corrected=original.clone();
        assertFalse((Boolean) method("finitePrefixRule").invoke(null,corrected,original,W,H,X,TOP,BOTTOM,(float)GAP));
        assertTrue(accepted(original,corrected));
    }

    @Test public void oneMissingSpaceInEitherRasterAndAnAttachedExtensionVeto() throws Exception {
        byte[] complete=staff(true,false);
        byte[] incomplete=staff(false,false);
        byte[] stem=staff(true,true);
        assertFalse(accepted(complete,incomplete));
        assertFalse(accepted(incomplete,complete));
        assertFalse(accepted(stem,complete));
        assertFalse(accepted(complete,stem));
    }

    private static boolean accepted(byte[] original, byte[] corrected) throws Exception {
        return (Boolean) method("finiteInterlineAxis").invoke(null,corrected,original,W,H,X,TOP,BOTTOM,(float)GAP);
    }

    private static Method method(String n) throws Exception {
        var m=OmrMeasurePostProcessor.class.getDeclaredMethod(n,byte[].class,byte[].class,int.class,int.class,
                int.class,int.class,int.class,float.class);
        m.setAccessible(true);
        return m;
    }

    private static byte[] staff(boolean complete,boolean extended) {
        var pixels=new byte[W*H];
        Arrays.fill(pixels,(byte)238);
        for(int y=TOP-(extended?GAP:0);y<=BOTTOM;y++) {
            if(!complete&&y>TOP+GAP&&y<TOP+2*GAP)continue;
            pixels[y*W+X]=35;
            pixels[y*W+X+1]=35;
        }
        for(int i=0;i<5;i++) {
            int center=TOP+i*GAP;
            for(int y=center-1;y<=center+1;y++)
                for(int x=35;x<W-35;x++) pixels[y*W+x]=44;
        }
        return pixels;
    }
}
