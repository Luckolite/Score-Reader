// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class PlainQuarterShaftInkTest {
    private static final int WIDTH = 120, HEIGHT = 110, X = 55;

    @Test
    public void slurArmBelowBareTipCannotSupplyAFlag() {
        byte[] gray = new byte[WIDTH * HEIGHT], labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 232);
        assertFalse(PlainQuarterShaftInk.slurBelowTip(labels, gray, WIDTH, HEIGHT, X, 30, 75, 16));
        for (int y = 61; y <= 64; y++)
            Arrays.fill(gray, y * WIDTH + X + 4, y * WIDTH + X + 13, (byte) 100);
        assertTrue(PlainQuarterShaftInk.slurBelowTip(labels, gray, WIDTH, HEIGHT, X, 30, 75, 16));
        gray[36 * WIDTH + X + 5] = 100;
        assertFalse(PlainQuarterShaftInk.slurBelowTip(labels, gray, WIDTH, HEIGHT, X, 30, 75, 16));
    }

    @Test
    public void acceptsTwoStaffCrossingsButKeepsTheDarkBranch() {
        byte[] gray = new byte[WIDTH * HEIGHT], labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 230);
        for (int y : new int[] {33, 34, 49, 50})
            Arrays.fill(gray, y * WIDTH + 15, y * WIDTH + 95, (byte) 141);
        for (int y = 31; y < 87; y++)
            Arrays.fill(gray, y * WIDTH + X - 1, y * WIDTH + X + 2, (byte) 40);

        assertTrue(PlainQuarterShaftInk.clear(labels, gray, WIDTH, HEIGHT, X, 32, -1, 16));
        for (int y = 41; y <= 44; y++)
            Arrays.fill(gray, y * WIDTH + X, y * WIDTH + X + 16, (byte) 88);
        assertFalse(PlainQuarterShaftInk.clear(labels, gray, WIDTH, HEIGHT, X, 32, -1, 16));
    }

    @Test
    public void aNarrowFlagCanPassTheBroadTestButStillOwnsItsShaft() throws Exception {
        byte[] gray = new byte[WIDTH * HEIGHT], labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 255);
        for (int y : new int[] {35, 49})
            Arrays.fill(gray, y * WIDTH + 10, y * WIDTH + 110, (byte) 125);
        for (int y = 22; y < 76; y++)
            Arrays.fill(gray, y * WIDTH + 69, y * WIDTH + 72, (byte) 36);
        for (int y = 67; y <= 81; y++)
            for (int x = 51; x <= 70; x++) {
                double dx = (x - 61) / 10.0, dy = (y - 74) / 7.6;
                if (dx * dx + dy * dy <= 1) gray[y * WIDTH + x] = 30;
            }
        assertTrue(bare(labels, gray, gray.clone()));

        byte[] flagged = gray.clone();
        for (int y = 23; y <= 54; y++) {
            int x = 70 + (int) Math.round(11 * Math.sin(Math.PI * (y - 22) / 34));
            Arrays.fill(flagged, y * WIDTH + x, y * WIDTH + x + 2, (byte) 36);
        }
        assertTrue(PlainQuarterShaftInk.clear(labels, flagged, WIDTH, HEIGHT, 70, 22, -1, 14));
        assertFalse(bare(labels, flagged, flagged.clone()));
    }

    private static boolean bare(byte[] labels, byte[] prepared, byte[] original) throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var head = ctor.newInstance(210, 51, 71, 67, 81, 61f, 74f);
        var proof = OmrScoreInterpreter.class.getDeclaredMethod("barePrintedQuarterShaft",
                byte[].class, byte[].class, byte[].class, int.class, int.class, type, float.class, float.class);
        proof.setAccessible(true);
        return (boolean) proof.invoke(null, labels, prepared, original, WIDTH, HEIGHT, head, 14f, 99f);
    }

    @Test
    public void aRecognizedBeamAcrossAStaffRuleStillOwnsItsShaft() {
        byte[] gray = new byte[WIDTH * HEIGHT], labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 232);
        for (int y : new int[] {33, 34, 49, 50}) {
            Arrays.fill(gray, y * WIDTH + 15, y * WIDTH + 95, (byte) 138);
            Arrays.fill(labels, y * WIDTH + X, y * WIDTH + X + 26, OmrMeasurePostProcessor.SYMBOL);
        }

        assertFalse(PlainQuarterShaftInk.clear(labels, gray, WIDTH, HEIGHT, X, 32, -1, 16));
    }

    @Test public void separateLedgerAndStaffRulesDoNotSupplyFlags() {
        for (int ledger = 2; ledger <= 3; ledger++) {
            byte[] p = new byte[192 * 240];
            Arrays.fill(p, (byte) 237);
            int first = 40 + ledger * 16;
            for (int line = 0; line < 5; line++)
                stripe(p, 15, 175, first + line*16, 3);
            for (int line = 0; line < ledger; line++)
                stripe(p, 78, 114, 40 + line*16, 4);
            stripe(p, 86, 106, 40, 13);
            for (int row = 40; row <= first + 23; row++)
                Arrays.fill(p, row*192 + 85, row*192 + 88, (byte) 40);
            assertTrue(clearLedger(p, p.clone()));
            assertFalse(clearLedger(p, p));
            assertTrue(PlainQuarterShaftInk.bareLedger(p, p.clone(), 192, 240, 96, 40, 16, first + 16));
            assertFalse(PlainQuarterShaftInk.bareLedger(p, p.clone(), 192, 240, 96, 40, 16, first + 8));
            byte[] held = p.clone();
            stripe(held, 85, 160, first + 16, 9);
            assertFalse(clearLedger(p, held));
            assertFalse(clearLedger(held, p));
            held = p.clone();
            stripe(held, 60, 87, first + 8, 6);
            assertFalse(clearLedger(p, held));
            held = p.clone();
            Arrays.fill(held, (first + 62)*192, (first + 67)*192, (byte) 237);
            assertFalse(clearLedger(held, p));
            held = p.clone();
            Arrays.fill(held, (first - 18)*192, (first - 12)*192, (byte) 237);
            assertFalse(clearLedger(p, held));
        }
    }

    private static boolean clearLedger(byte[] a, byte[] b) {
        return PlainQuarterShaftInk.bareLedger(a, b, 192, 240, 96, 40, 16, -1);
    }

    private static void stripe(byte[] p, int left, int right, int center, int thickness) {
        for (int y = center - thickness/2; y < center - thickness/2 + thickness; y++)
            Arrays.fill(p, y*192 + left, y*192 + right, (byte) 40);
    }
    @Test public void tiltedLedgerStemNeedsClearSpacesAndThinMatchingRules() {
        int w=160, h=180, x=80, y=30, g=20;
        for (int depth : new int[]{2,3}) {
            byte[] ink=new byte[w*h];
            Arrays.fill(ink,(byte)255);
            for (int k=1;k<=depth+2;k++) {
                int reach=k<depth?20:60;
                for (int j=-1;j<=1;j++) {
                    int pos=(y+k*g+j)*w+x;
                    Arrays.fill(ink,pos-reach,pos+reach,(byte)20);
                }
            }
            for (int j=0;j<=(depth+2)*g;j++) {
                int pos=(y+j)*w+x-16+j/18;
                Arrays.fill(ink,pos,pos+3,(byte)20);
            }
            assertTrue(PlainQuarterShaftInk.ledgerStem(ink,w,h,x,y,g,depth));
            byte[] flag=ink.clone();
            for (int j=0;j<g;j++) flag[(y+(depth+1)*g+j)*w+x+2]=0;
            assertFalse(PlainQuarterShaftInk.ledgerStem(flag,w,h,x,y,g,depth));
            for (int j=-5;j<=5;j++) {
                int pos=(y+(depth+2)*g+j)*w+x;
                Arrays.fill(ink,pos-12,pos+36,(byte)0);
            }
            assertFalse(PlainQuarterShaftInk.ledgerStem(ink,w,h,x,y,g,depth));
        }
    }
}
