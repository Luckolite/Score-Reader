// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class RuledTipContrastTest {
    private static final int W = 340, H = 320, X = 180, STEM = 169;

    private static byte[] make(int head, int tip, float slope) {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 224);
        for (int x = 12; x < W - 12; x++) {
            for (int n = 0; n < 5; n++) {
                int y = 190 - 16*n + Math.round((x-X)*slope);
                for (int d = -2; d <= 2; d++) ink[(y+d)*W+x] = 16;
            }
        }
        for (int y = head; y <= tip; y++) ink[y*W+STEM] = 0;
        return ink;
    }

    private static boolean bare(byte[] a, byte[] b, int y, int tip, int... stroke) {
        return StaffLocalRules.bareRuledTip(a, b, W, H, X, y, X-12, X+12, 174, 16, STEM, tip, stroke);
    }

    @Test public void staffEndsAboveBareTip() {
        for (float slope : new float[]{.078f, -.078f}) {
            var image = make(142,206,slope);
            assertTrue(bare(image,image.clone(),142,206,0,0));
            assertFalse(bare(image,image,142,206,0,0));
            assertFalse(bare(image,image.clone(),142,206,1,1));
            var flag = image.clone();
            for (int i=0;i<12;i++)
                Arrays.fill(flag,(206-i)*W+STEM+i,(206-i)*W+STEM+i+6,(byte)0);
            assertFalse(bare(image,flag,142,206,0,0));
        }
    }

    @Test public void independentSlashSurvivesDespiteBareTip() {
        var image = make(95,158,-.052f);
        assertTrue(bare(image,image.clone(),95,158,1,0,126,STEM,158,1));
        var slash = image.clone();
        for (int dx=-13;dx<=13;dx++) {
            int y = 116 - Math.round(dx*.25f);
            for (int dy=-2;dy<=2;dy++) slash[(y+dy)*W+STEM+dx] = 0;
        }
        assertFalse(bare(slash,slash.clone(),95,158,1,0,116,STEM,158,1));
    }

    @Test public void singleBeamStaysWhenOneRasterIsFaint() {
        var image = make(111,173,.052f);
        var beam = image.clone();
        for (int i=0;i<9;i++)
            Arrays.fill(beam,(173+i)*W+STEM,(173+i)*W+STEM+55,(byte)0);
        assertFalse(bare(beam,image,111,173,0,0));
        assertFalse(bare(image,beam,111,173,0,0));
    }

    @Test public void nearStrikeNeedsRuleAndBareTerminalShaft() {
        var image = make(111,176,-.078f);
        assertTrue(bare(image,image.clone(),111,176,1,1,159,STEM,176,1));
        assertFalse(bare(image,image.clone(),111,176,1,1,174,STEM,176,1));
        assertFalse(bare(image,image.clone(),111,176,1,1,151,STEM,176,1));
        assertFalse(bare(image,image.clone(),111,176,1,1));
        var beam = image.clone();
        for (int i=0;i<8;i++)
            Arrays.fill(beam,(170+i)*W+STEM-46,(170+i)*W+STEM,(byte)0);
        assertFalse(bare(image,beam,111,176,1,1,159,STEM,176,1));
        assertFalse(bare(beam,image,111,176,1,1,159,STEM,176,1));
    }

    @Test public void diagonalStaffOnlyMatchesWhenAllWingsAreBare() {
        var image = make(95,162,-.156f);
        for (int x=12;x<W-12;x++) {
            for (int n=0;n<5;n++) {
                int y = 190 - 16*n + Math.round((x-X)*-.156f);
                image[(y-2)*W+x] = image[(y+2)*W+x] = (byte)224;
            }
        }
        var mark = AttachedTremoloInk.find(image,W,H,STEM,102,162,1,16);
        assertNotNull(mark);
        int[] shaft = {STEM,162,1};
        assertTrue(StaffLocalRules.ruledTriple(image,image.clone(),W,H,X,X-12,X+12,16,shaft,mark));
        var stroke = image.clone();
        for (int x=-11;x<=11;x++)
            for (int y=-3;y<=3;y++)
                stroke[(149+y-Math.round(.36f*x))*W+STEM+x]=0;
        assertFalse(StaffLocalRules.ruledTriple(image,stroke,W,H,X,X-12,X+12,16,shaft,mark));
        assertFalse(StaffLocalRules.ruledTriple(stroke,image,W,H,X,X-12,X+12,16,shaft,mark));
        assertFalse(StaffLocalRules.ruledTriple(image,image,W,H,X,X-12,X+12,16,shaft,mark));
    }

    @Test public void downstemAnchorsFiveRulesBeyondNominalRange() {
        var a = make(118,179,-.13f);
        var fit = StaffLocalRules.shaftPhase(a,a.clone(),W,H,X,118,X-12,X+12,240,16,179);
        assertNotNull(fit);
        assertEquals(9,Math.round(2*(fit.bottom()-118)/fit.gap()));
        assertNull(StaffLocalRules.shaftPhase(a,a.clone(),W,H,X,118,X-12,X+12,198,16,179));
        assertNull(StaffLocalRules.shaftPhase(a,new byte[W*H],W,H,X,118,X-12,X+12,240,16,179));
        assertNull(StaffLocalRules.shaftPhase(a,a,W,H,X,118,X-12,X+12,240,16,179));
    }
}
