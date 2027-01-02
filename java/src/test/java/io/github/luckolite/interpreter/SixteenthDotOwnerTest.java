// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SixteenthDotOwnerTest {
    private static final int W = 220, H = 220;
    private final byte[] gray = new byte[W*H], labels = new byte[W*H];

    public SixteenthDotOwnerTest() {
        Arrays.fill(gray, (byte) 255);
    }

    private void rect(int x, int y, int w, int h) {
        for (int i=y; i<y+h; i++) Arrays.fill(gray, i*W+x, i*W+x+w, (byte) 0);
    }

    private Object part(int x, int y, int rx, int ry) throws Exception {
        var ctor = Class.forName(OmrScoreInterpreter.class.getName()+"$Component").getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        return ctor.newInstance((int)(Math.PI*rx*ry),x-rx,x+rx,y-ry,y+ry,(float)x,(float)y);
    }

    private Object head(int x, int y, int tip) throws Exception {
        for (int i=-9; i<=9; i++)
            for (int j=-12; j<=12; j++)
                if (i*i*144+j*j*81 <= 81*144) gray[(y+i)*W+x+j]=0;
        rect(x+(tip>y ? -12 : 10),Math.min(y,tip),3,Math.abs(y-tip)+1);
        return part(x,y,12,9);
    }

    private void rails(int x, int y, int length) {
        rect(x,y,length,10);
        rect(x,y+15,length,10);
    }

    private boolean owns(String name, Object head, Object dot, List<?> heads, byte[] raw) throws Exception {
        var f = AugmentationDotCount.class.getDeclaredMethod(name,
                byte[].class,byte[].class,int.class,int.class,head.getClass(),dot.getClass(),List.class,float.class);
        f.setAccessible(true);
        return (boolean)f.invoke(null,gray,raw,W,H,head,dot,heads,20f);
    }

    @Test public void fourthNeedsBothStaccatosAndSharedBeams() throws Exception {
        var a=head(60,124,30);
        var b=head(102,94,30);
        var peers=List.of(a,b);
        var mark=part(102,123,3,3);
        rect(99,120,7,7);
        rails(70,30,45);
        String owner="followingUpstemStaccatoOwnsDot";
        assertFalse(owns(owner,a,mark,peers,gray));
        rect(57,145,7,7);
        assertTrue(owns(owner,a,mark,peers,gray));
        assertFalse(owns(owner,a,part(98,123,3,3),peers,gray));
    }

    @Test public void matchingLowerArticulationsRequireTwoRails() throws Exception {
        var a=head(60,124,38);
        var b=head(102,104,38);
        var peers=List.of(a,b);
        var mark=part(102,128,3,3);
        rect(99,125,7,7);
        rect(57,145,7,7);
        byte[] broken = gray.clone();
        rails(70,38,45);
        String owner="followingUpstemStaccatoOwnsDot";
        assertTrue(owns(owner,a,mark,peers,gray));
        assertFalse(owns(owner,a,mark,peers,broken));
        assertFalse(owns(owner,a,part(88,124,3,3),peers,gray));
    }

    @Test public void naturalSpineNeedsContinuousAccidentalInk() throws Exception {
        var dot=part(84,50,3,3);
        rect(82,47,4,30);
        var f = AugmentationDotCount.class.getDeclaredMethod("naturalStemContinues",
                byte[].class,byte[].class,int.class,int.class,dot.getClass(),float.class);
        f.setAccessible(true);
        assertFalse((boolean)f.invoke(null,gray,labels,W,H,dot,20f));
        Arrays.fill(labels,OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertTrue((boolean)f.invoke(null,gray,labels,W,H,dot,20f));
        Arrays.fill(gray,60*W,61*W,(byte)255);
        assertFalse((boolean)f.invoke(null,gray,labels,W,H,dot,20f));
    }

    @Test public void opposedRailsRequireTheSecondPair() throws Exception {
        var left=head(36,90,172);
        var a=head(74,100,172);
        var b=head(110,110,36);
        var right=head(148,120,36);
        var peers=List.of(left,a,b,right);
        var mark=part(107,90,3,3);
        rect(71,67,7,7);
        rect(104,87,7,7);
        rails(24,148,41);
        byte[] broken = gray.clone();
        rails(120,36,41);
        String owner="followingOpposedStemStaccatoOwnsDot";
        assertTrue(owns(owner,a,mark,peers,gray));
        assertFalse(owns(owner,a,mark,peers,broken));
        assertFalse(owns(owner,a,mark,List.of(left,a,b),gray));
    }
}
