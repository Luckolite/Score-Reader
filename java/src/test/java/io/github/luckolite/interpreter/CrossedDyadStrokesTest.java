// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

/** Two oblique ink bands must independently cross a continuous, labelled shaft. */
public final class CrossedDyadStrokesTest {
    private static final int WIDTH = 160, HEIGHT = 180, STEM = 74, TOP = 48;
    private final byte[] labels = new byte[WIDTH * HEIGHT];
    private final byte[] ink = new byte[labels.length];
    private int bottom, head, scale;

    private void draw(int w, int strokes, double tilt) {
        scale = w;
        bottom = TOP + Math.round(w * 1.25f) - 1;
        head = bottom + Math.round(w * .42f);
        Arrays.fill(labels, (byte) 0);
        Arrays.fill(ink, (byte) 230);
        for (int y = TOP - w / 2; y < head; y++) {
            int i = y * WIDTH + STEM;
            labels[i] = y > bottom ? OmrMeasurePostProcessor.STEM_OR_REST : OmrMeasurePostProcessor.SYMBOL;
            ink[i] = 20;
        }
        double band = (bottom + 1 - TOP) / 2.0;
        for (int t = 0; t < strokes; t++) {
            for (int x = -w / 2; x <= w / 2; x++) {
                int y = (int) Math.round(TOP + (t + .5) * band - tilt * x);
                for (int r = -w / 7; r <= w / 7; r++) ink[(y + r) * WIDTH + STEM + x] = 30;
            }
        }
    }

    private boolean passes(byte[] source) {
        return OmrScoreInterpreter.pairedStemCuts(labels, ink, source, WIDTH, HEIGHT,
                STEM + 1, head, scale, TOP, bottom);
    }

    @Test public void bothStrokesSurviveScaleChanges() {
        for (int w : new int[]{12, 16, 20, 24, 32}) {
            draw(w, 2, .45);
            assertTrue("width " + w, passes(ink.clone()));
        }
    }

    @Test public void oneStrokeOrStraightBeamsCannotOwnTheMask() {
        draw(20, 1, .45);
        assertFalse(passes(ink.clone()));
        draw(20, 2, 0);
        assertFalse(passes(ink.clone()));
        draw(20, 2, -.45);
        assertFalse(passes(ink.clone()));
    }

    @Test public void requireUnbrokenStemAndPrintedSource() {
        draw(20, 2, .45);
        byte[] blank = new byte[ink.length];
        Arrays.fill(blank, (byte) 240);
        assertFalse(passes(blank));
        for (int y = bottom + 1; y < head; y++) ink[y * WIDTH + STEM] = (byte) 230;
        assertFalse(passes(ink.clone()));
    }

    @Test public void aStackWithNoIndependentShaftIsRetained() {
        draw(20, 2, .45);
        Arrays.fill(labels, OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(passes(ink.clone()));
    }

    private static boolean dotted(byte[] a, byte[] b, int width, int head) {
        return OmrScoreInterpreter.dottedDyadCuts(a, b, WIDTH, HEIGHT,
                STEM + 1, head, head + Math.round(1.5f*width), width);
    }

    private void dots(int count, float slope) {
        int y = head + Math.round(2.1f * scale);
        for (int i = 0; i < count; i++) {
            int dx = Math.round((i - 1.5f) * .43f * scale);
            int cx = STEM + 1 - scale / 2 + dx;
            int cy = y + Math.round(slope * dx);
            int r = Math.max(1, Math.round(.1f * scale));
            for (int j = cy - r; j <= cy + r; j++)
                Arrays.fill(ink, j*WIDTH + cx - r, j*WIDTH + cx + r + 1, (byte) 0);
        }
    }

    @Test public void partialCutMaskRequiresDotsAndTwoIndependentPrintedCuts() {
        draw(20, 2, .45);
        dots(4, .18f);
        var source = ink.clone();
        assertTrue(dotted(ink, source, scale, head));
        assertFalse(dotted(ink, ink, scale, head));
        draw(20, 1, .45);
        dots(4, .18f);
        assertFalse(dotted(source, ink, scale, head));
        draw(20, 2, .45);
        dots(3, .18f);
        assertFalse(dotted(ink, source, scale, head));
        draw(20, 2, 0);
        dots(4, 0);
        assertFalse(dotted(ink, ink.clone(), scale, head));
    }

    @Test public void measuredShaftJoinsIndependentMasksOnlyAtTheSlashes() throws Exception {
        draw(20, 2, .45);
        dots(4, 0);
        for (int y=head; y<=head+28; y++) ink[y*WIDTH+STEM]=20;
        var raw=ink.clone();
        assertTrue(separate(raw, STEM));
        assertFalse(separate(raw, STEM-5));
        for (int y=head+11; y<=head+18; y++) raw[y*WIDTH+STEM]=(byte)230;
        assertFalse(separate(raw, STEM));
    }

    @Test public void ledgerPartnerNeedsBothLinesOnBothImages() throws Exception {
        Arrays.fill(ink,(byte)230);
        for (int line=30; line<=90; line+=15) Arrays.fill(ink,line*WIDTH,line*WIDTH+WIDTH,(byte)20);
        for (int line : new int[]{105,120}) Arrays.fill(ink,line*WIDTH+49,line*WIDTH+82,(byte)20);
        var raw=ink.clone();
        var component=Class.forName(OmrScoreInterpreter.class.getName()+"$Component");
        var create=component.getDeclaredConstructors()[0];
        create.setAccessible(true);
        var note=Class.forName(OmrScoreInterpreter.class.getName()+"$DetectedNote");
        var detect=note.getDeclaredConstructors()[0];
        detect.setAccessible(true);
        var a=detect.newInstance(new ScoreNoteEvent(0,.3f,0,0,1,.5f,false,0,0),
                create.newInstance(220,56,75,83,97,65f,90f),15f);
        var b=detect.newInstance(new ScoreNoteEvent(0,.3f,-2,0,1,.7f,false,0,0),
                create.newInstance(220,56,75,121,135,65f,127.5f),15f);
        var method=OmrScoreInterpreter.class.getDeclaredMethod("printedLedgerPartner",
                note,note,byte[].class,byte[].class,int.class,int.class);
        method.setAccessible(true);
        assertEquals(-5,method.invoke(null,a,b,ink,raw,WIDTH,HEIGHT));
        var narrow=detect.newInstance(new ScoreNoteEvent(0,.3f,0,0,1,.5f,false,0,0),
                create.newInstance(220,56,75,83,97,65f,90f),14f);
        var clipped=raw.clone();
        for (int line=30; line<=90; line+=15) Arrays.fill(clipped,line*WIDTH+43,line*WIDTH+88,(byte)230);
        assertNull(PrintedDirectionStaff.printedRules(clipped,WIDTH,HEIGHT,65,90,14));
        assertEquals(-5,method.invoke(null,narrow,b,ink,clipped,WIDTH,HEIGHT));
        Arrays.fill(clipped,120*WIDTH,121*WIDTH,(byte)230);
        assertEquals(0,method.invoke(null,narrow,b,ink,clipped,WIDTH,HEIGHT));
        Arrays.fill(raw,120*WIDTH,121*WIDTH,(byte)230);
        assertEquals(0,method.invoke(null,a,b,ink,raw,WIDTH,HEIGHT));
    }

    private boolean separate(byte[] raw, int markX) throws Exception {
        var component=Class.forName(OmrScoreInterpreter.class.getName()+"$Component");
        var create=component.getDeclaredConstructors()[0];
        create.setAccessible(true);
        var mark=create.newInstance(136, markX-7, markX+7, TOP, bottom, (float)markX, (TOP+bottom)*.5f);
        var a=create.newInstance(220, 56, 75, head, head+14, 65f, head+7f);
        var b=create.newInstance(220, 56, 75, head+19, head+33, 65f, head+26f);
        var group=java.lang.reflect.Array.newInstance(component,2);
        java.lang.reflect.Array.set(group,0,a);
        java.lang.reflect.Array.set(group,1,b);
        var method=OmrScoreInterpreter.class.getDeclaredMethod("separateDyadCuts",byte[].class,
                byte[].class,int.class,int.class,component,component,group.getClass(),int.class,
                float.class,java.util.Map.class);
        method.setAccessible(true);
        var owners=new java.util.IdentityHashMap<>();
        boolean owned=(boolean)method.invoke(null, ink,raw,WIDTH,HEIGHT,mark,a,group,0,14f,owners);
        assertEquals(owned ? 2 : 0,owners.size());
        return owned;
    }


    @Test public void tiltedOctaveRequiresBothLedgerWingsAndContinuousShaft() throws Exception {
        Arrays.fill(ink,(byte)230);
        for (int y=38; y<=94; y+=14) Arrays.fill(ink,y*WIDTH,(y+1)*WIDTH,(byte)20);
        for (int y : new int[]{108,122}) Arrays.fill(ink,y*WIDTH+55,y*WIDTH+87,(byte)20);
        for (int y=40; y<=129; y++) {
            int x=73+Math.round((y-80)*.1f);
            Arrays.fill(ink,y*WIDTH+x-1,y*WIDTH+x+2,(byte)20);
        }
        for (int j=-6; j<=6; j++) {
            Arrays.fill(ink,(80+j)*WIDTH+58,(80+j)*WIDTH+75,(byte)20);
            Arrays.fill(ink,(129+j)*WIDTH+63,(129+j)*WIDTH+80,(byte)20);
        }
        var component=Class.forName(OmrScoreInterpreter.class.getName()+"$Component");
        var create=component.getDeclaredConstructors()[0];
        create.setAccessible(true);
        var upper=create.newInstance(221,58,74,74,86,66f,80f);
        var lower=create.newInstance(221,63,79,123,135,71f,129f);
        var method=OmrScoreInterpreter.class.getDeclaredMethod("inclinedLedgerOctave",
                byte[].class,byte[].class,int.class,int.class,component,java.util.List.class,float.class);
        method.setAccessible(true);
        var heads=java.util.List.of(upper,lower);
        assertSame(upper,method.invoke(null,ink,ink.clone(),WIDTH,HEIGHT,lower,heads,14f));
        var raw=ink.clone();
        Arrays.fill(raw,108*WIDTH,109*WIDTH,(byte)230);
        assertNull(method.invoke(null,ink,raw,WIDTH,HEIGHT,lower,heads,14f));
        raw=ink.clone();
        Arrays.fill(raw,54*WIDTH,63*WIDTH,(byte)230);
        assertNull(method.invoke(null,ink,raw,WIDTH,HEIGHT,lower,heads,14f));
    }

    @Test public void compactTremoloRequiresTwoCutsAndFourDots() {
        int w = 144, y = 54, x = 70;
        byte[] a = new byte[w*w];
        Arrays.fill(a, (byte) 245);
        for (int row=36; row<=68; row++) a[row*w+x] = 20;
        for (int band=0; band<4; band++) {
            int start = 43 + band*5;
            int side = band%2 == 0 ? 5 : -5;
            for (int row=start; row<start+3; row++) a[row*w+x+side] = 20;
        }
        for (int i=0; i<4; i++)
            for (int row=111; row<=114; row++)
                Arrays.fill(a, row*w+x-13+i*8, row*w+x-10+i*8, (byte)20);
        assertTrue(OmrScoreInterpreter.denseDyadCuts(a,a.clone(),w,w,x,y,100,x,16,0));
        byte[] blank=a.clone();
        for (int row=111; row<=114; row++)
            Arrays.fill(blank, row*w+x-13, row*w+x-10, (byte)245);
        assertFalse(OmrScoreInterpreter.denseDyadCuts(blank,blank.clone(),w,w,x,y,100,x,16,0));
        for (int row=53; row<=55; row++) a[row*w+x+5]=(byte)245;
        assertFalse(OmrScoreInterpreter.denseDyadCuts(a,blank,w,w,x,y,100,x,16,0));
    }

    @Test public void pairedCutsNeedTwoRisingBandsOnBothPlanes() {
        int w = 150, x = 72, top = 20, g = 16;
        byte[] a = new byte[w*w];
        Arrays.fill(a, (byte)235);
        for (int y=top; y<94; y++) a[y*w+x] = 20;
        for (int i=-10; i<=10; i++) {
            int y = 33 - Math.round(.6f*i);
            for (int r=-3; r<=3; r++) a[(y+r)*w+x+i] = 20;
        }
        byte[] single = a.clone();
        for (int i=-10; i<=10; i++) {
            int y = 46 - Math.round(.6f*i);
            for (int r=-3; r<=3; r++) a[(y+r)*w+x+i] = 20;
        }
        assertTrue(OmrScoreInterpreter.obliqueDyadCuts(a,a.clone(),w,w,x,0,top,g));
        assertFalse(OmrScoreInterpreter.obliqueDyadCuts(a,single,w,w,x,0,top,g));
        assertFalse(OmrScoreInterpreter.obliqueDyadCuts(single,single.clone(),w,w,x,0,top,g));
        assertFalse(OmrScoreInterpreter.obliqueDyadCuts(a,a.clone(),w,w,x,0,-1,g));
    }

    @Test public void primaryBeamAndShortMixedHooksStayBeams() {
        int w = 150, x = 72, top = 20, g = 16;
        for (int side : new int[]{-1,1}) {
            byte[] a = new byte[w*w];
            Arrays.fill(a, (byte)235);
            for (int y=top; y<94; y++) a[y*w+x] = 20;
            for (int i=-40; i<=10; i++) {
                int y = 33 - Math.round(.21f*i);
                for (int r=-4; r<=4; r++) {
                    a[(y+r)*w+x+i] = 20;
                    if (side*i>=0 && side*i<14) a[(y+r+13)*w+x+i] = 20;
                }
            }
            assertFalse(OmrScoreInterpreter.obliqueDyadCuts(a,a.clone(),w,w,x,0,top,g));
        }
    }

    @Test public void slashMaskMustFollowBothDiagonalBands() {
        int w = 110, g = 16;
        byte[] a = new byte[w*w];
        for (int i=-9; i<=9; i++) {
            for (int r=-3; r<=3; r++) {
                int p = (40+r-Math.round(i*.6f))*w+50+i;
                a[p] = a[p+13*w] = OmrMeasurePostProcessor.NOTEHEAD;
            }
        }
        assertTrue(OmrScoreInterpreter.cutMask(a,w,50,40,50,53,6,g,41,59,32,61));
        assertFalse(OmrScoreInterpreter.cutMask(a,w,50,40,50,53,6,g,41,59,32,45));
        Arrays.fill(a, (byte)0);
        for (int i=-9; i<=9; i++) {
            for (int r=-6; r<=6; r++) {
                if (i*i*36+r*r*81 > 81*36) continue;
                int p = (40+r)*w+50+i;
                a[p] = a[p+13*w] = OmrMeasurePostProcessor.NOTEHEAD;
            }
        }
        assertFalse(OmrScoreInterpreter.cutMask(a,w,50,40,50,53,6,g,41,59,34,59));
        assertFalse(OmrScoreInterpreter.cutMask(a,w,61,40,61,53,6,g,41,59,34,59));
    }

    @Test public void flagCrossingCannotSupplyUpperTieByItself() {
        int w=150;
        byte[] p=new byte[w*w];
        Arrays.fill(p,(byte)235);
        for (int y=30;y<78;y++)
            for (int x=65;x<=69;x++) p[y*w+x]=30;
        byte[] bare=p.clone();
        for (int x=54;x<=84;x++) {
            float t=(x-40)/50f;
            int y=Math.round(80-16*(1.5f-3.8f*(t-.55f)*(t-.55f)));
            for (int i=-1;i<=1;i++) p[(y+i)*w+x]=30;
        }
        assertTrue(OmrScoreInterpreter.pairedFlagBow(p,p.clone(),w,w,40,80,90,80,16));
        assertFalse(OmrScoreInterpreter.pairedFlagBow(p,bare,w,w,40,80,90,80,16));
        assertFalse(OmrScoreInterpreter.pairedFlagBow(bare,bare.clone(),w,w,40,80,90,80,16));
        for (int y=45;y<=70;y++) Arrays.fill(p,y*w+72,y*w+95,(byte)235);
        assertFalse(OmrScoreInterpreter.pairedFlagBow(p,p.clone(),w,w,40,80,90,80,16));
    }

    @Test public void eighthHookRequiresDescendingTailInBothExposures() {
        int w=130;
        byte[] p=new byte[w*w];
        Arrays.fill(p,(byte)235);
        for (int y=45;y<=53;y++) Arrays.fill(p,y*w+54,y*w+68,(byte)35);
        byte[] bulb=p.clone();
        for (int y=53;y<=76;y++) {
            int x=66-(y-53)/2;
            Arrays.fill(p,y*w+x-1,y*w+x+2,(byte)35);
        }
        assertTrue(OmrScoreInterpreter.openingDyadHook(p,p.clone(),w,w,60,60,16));
        assertFalse(OmrScoreInterpreter.openingDyadHook(p,bulb,w,w,60,60,16));
        assertFalse(OmrScoreInterpreter.openingDyadHook(p,p.clone(),w,w,3,60,16));
    }

    @Test public void loneCutNeedsOpenShouldersAndMatchingSourceInk() {
        int w=120, x=60, top=24, g=16;
        byte[] a=new byte[w*w];
        Arrays.fill(a,(byte)240);
        for (int y=top; y<90; y++) a[y*w+x]=22;
        byte[] bare=a.clone();
        for (int i=-9;i<=9;i++) {
            int y=45-Math.round(.55f*i);
            for (int r=-3;r<=3;r++) a[(y+r)*w+x+i]=20;
        }
        assertTrue(OmrScoreInterpreter.singleDyadCut(a,a.clone(),w,w,x,0,top,g));
        assertFalse(OmrScoreInterpreter.singleDyadCut(a,bare,w,w,x,0,top,g));
        for (int y=27;y<40;y++) Arrays.fill(a,y*w+x,y*w+x+22,(byte)20);
        assertFalse(OmrScoreInterpreter.singleDyadCut(a,a.clone(),w,w,x,0,top,g));
        assertFalse(OmrScoreInterpreter.singleDyadCut(a,a.clone(),w,w,1,0,top,g));
    }

    @Test public void claimedShaftRequiresBothCutsOnTheSameParent() throws Exception {
        int w=150, x=72, top=29;
        byte[] ink=new byte[w*w], labels=new byte[w*w];
        Arrays.fill(ink,(byte)240);
        for (int y=top;y<=102;y++) for (int u=x-1;u<=x+1;u++) ink[y*w+u]=25;
        for (int y:new int[]{70,101}) for (int u=-7;u<=7;u++) for (int v=-5;v<=5;v++)
            ink[(y+v)*w+x-7+u]=20;
        byte[] single=ink.clone();
        for (int mark:new int[]{39,49}) for (int dx=-8;dx<=8;dx++) for (int dy=-2;dy<=2;dy++) {
            int p=(mark+dy-Math.round(.6f*dx))*w+x+dx;
            labels[p]=OmrMeasurePostProcessor.NOTEHEAD;
            ink[p]=22;
            if (mark==39) single[p]=22;
        }
        assertEquals(1,sibling(ink,ink.clone(),labels,true));
        assertEquals(0,sibling(ink,single,labels,true));
        assertEquals(0,sibling(ink,ink.clone(),new byte[w*w],true));
        assertEquals(0,sibling(ink,ink.clone(),labels,false));
    }

    private int sibling(byte[] ink, byte[] raw, byte[] labels, boolean shared) throws Exception {
        var component=Class.forName(OmrScoreInterpreter.class.getName()+"$Component");
        var create=component.getDeclaredConstructors()[0];
        create.setAccessible(true);
        Object high=create.newInstance(194,56,74,62,76,65f,70f);
        Object low=create.newInstance(181,56,74,94,108,65f,101f);
        Object whole=create.newInstance(191,64,80,32,56,72f,44f);
        Object part=create.newInstance(150,63,82,42,56,72f,49f);
        Object tip=create.newInstance(75,68,79,32,41,74f,38f);
        var owners=new java.util.HashMap<Object,Integer>();
        owners.put(high,1);
        owners.put(low,1);
        var method=OmrScoreInterpreter.class.getDeclaredMethod("stemSlashFragments",byte[].class,byte[].class,
                int.class,int.class,java.util.List.class,java.util.List.class,java.util.Map.class,byte[].class,java.util.Map.class);
        method.setAccessible(true);
        var result=(java.util.List<?>)method.invoke(null,ink,raw,150,150,java.util.List.of(high,low,part,tip),
                java.util.List.of(new OmrScoreInterpreter.Staff(20,70,12.5f)),owners,labels,java.util.Map.of(part,whole,tip,shared?whole:tip));
        return result.contains(part)?1:0;
    }

    @Test public void singleTipRequiresBothOwnersAndTwoCrossings() throws Exception {
        draw(20, 2, .55);
        dots(4, 0);
        for (int y=head; y<=head+28; y++) ink[y*WIDTH+STEM]=20;
        var raw=ink.clone();
        assertTrue(tip(raw, -1));
        assertTrue(tip(raw, 2));
        assertFalse(tip(raw, 1));
        assertFalse(tip(raw, 0));
        Arrays.fill(raw, (TOP+14)*WIDTH, (TOP+23)*WIDTH, (byte)230);
        assertFalse(tip(raw, 2));
    }

    private boolean tip(byte[] raw, int count) throws Exception {
        var component=Class.forName(OmrScoreInterpreter.class.getName()+"$Component");
        var create=component.getDeclaredConstructors()[0];
        create.setAccessible(true);
        var mark=create.newInstance(110,72,84,46,58,78f,52f);
        var a=create.newInstance(220,56,75,head,head+14,66f,head+7f);
        var b=create.newInstance(220,56,75,head+19,head+33,66f,head+26f);
        if (count == -1) {
            var claim=OmrScoreInterpreter.class.getDeclaredMethod("stemSlashFragments",byte[].class,byte[].class,
                    int.class,int.class,java.util.List.class,java.util.List.class,java.util.Map.class,byte[].class,java.util.Map.class);
            claim.setAccessible(true);
            var owners=new java.util.IdentityHashMap<>();
            var parts=(java.util.List<?>)claim.invoke(null,ink,raw,WIDTH,HEIGHT,java.util.List.of(mark,a,b),
                    java.util.List.of(new OmrScoreInterpreter.Staff(42,98,14f)),owners,labels,java.util.Map.of());
            return parts.contains(mark) && owners.size()==2;
        }
        var group=java.lang.reflect.Array.newInstance(component,2);
        java.lang.reflect.Array.set(group,0,a);
        java.lang.reflect.Array.set(group,1,b);
        var method=OmrScoreInterpreter.class.getDeclaredMethod("separateDyadCuts",byte[].class,
                byte[].class,int.class,int.class,component,component,group.getClass(),int.class,
                float.class,java.util.Map.class);
        method.setAccessible(true);
        var owners=new java.util.IdentityHashMap<>();
        if (count>0) owners.put(a,1);
        if (count>1) owners.put(b,1);
        return (boolean)method.invoke(null, ink,raw,WIDTH,HEIGHT,mark,a,group,0,14f,owners);
    }

    @Test public void narrowJoinedTipsStayOnTheOuterSideOfBothInclinedCuts() {
        int w = 110;
        byte[] a = new byte[w*w];
        for (int i=1; i<=8; i++) {
            for (int r=-2; r<=2; r++) {
                int p = (40+r-Math.round(i*.5f))*w+50+i;
                a[p] = a[p+12*w] = OmrMeasurePostProcessor.NOTEHEAD;
            }
        }
        for (int y=40; y<=49; y++) a[y*w+54] = OmrMeasurePostProcessor.NOTEHEAD;
        assertTrue(OmrScoreInterpreter.cutMask(a,w,50,40,50,52,5,16,51,58,34,53));
        assertFalse(OmrScoreInterpreter.cutMask(a,w,53,40,53,52,5,16,51,58,34,53));
        Arrays.fill(a,(byte)0);
        for (int y=34; y<=53; y++)
            Arrays.fill(a,y*w+51,y*w+59,OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(OmrScoreInterpreter.cutMask(a,w,50,40,50,52,5,16,51,58,34,53));
    }
}
