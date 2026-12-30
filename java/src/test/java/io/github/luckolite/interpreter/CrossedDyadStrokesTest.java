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
}
