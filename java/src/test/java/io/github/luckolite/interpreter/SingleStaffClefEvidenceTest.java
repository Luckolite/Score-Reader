// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;
import static org.junit.Assert.*;
import org.junit.Test;
import java.util.Arrays;

public class SingleStaffClefEvidenceTest {
    // Bravura glyph silhouettes, rendered at historical cue sizes. No score-derived fixture.
    private static final int[] G = {
            0x60000, 0xf0000, 0x1f8000, 0x1fc000, 0x3fc000, 0x3fe000, 0x37e000, 0x61e000,
            0x60f000, 0x607000, 0x607000, 0x603000, 0x703000, 0x703000, 0x783000, 0x383000,
            0x3c3000, 0x3e3000, 0x1f3000, 0x1fb000, 0xff000, 0xff000, 0x7f800, 0x3fc00,
            0x1fe00, 0xff00, 0x7f80, 0x7fc0, 0x7fe0, 0x4ff0, 0xc7f8, 0xc1f8,
            0xc0fc, 0xc07c, 0x1fc07e, 0x7ff03e, 0xfff81f, 0x1fffc1f, 0x1fffe0f, 0x3fffe0f,
            0x3f19f0f, 0x7c30f07, 0x7c30707, 0x7830707, 0x7830706, 0x783060e, 0x382060e, 0x3860c0c,
            0x386381c, 0x1c62038, 0xe60070, 0x7e01e0, 0x1fff80, 0xffc00, 0xc0000, 0xc0000,
            0xc0000, 0xc0000, 0x80000, 0x180700, 0x180fc0, 0x181fc0, 0x181fe0, 0x181fe0,
            0x181fe0, 0xc1fe0, 0xc0fc0, 0x603c0, 0x38380, 0x1ff00, 0x1000,
    };
    private static final int[] F = {
            0xc00, 0xffc0, 0x3f0f0, 0x7c038, 0xe0fc018, 0xf1f800c, 0xf1f800e, 0xf3f00fe,
            0x3f01fe, 0x3f03fe, 0x3f03fe, 0x3f03fe, 0x3f03fc, 0x3f03fc, 0xf3f01f8, 0xf3f0000,
            0xf3f0000, 0xe1f0000, 0x1f8000, 0x1f8000, 0xf8000, 0xf8000, 0x7c000, 0x7c000,
            0x3e000, 0x1e000, 0xf000, 0x7800, 0x3c00, 0x1e00, 0xf00, 0x380,
            0x1e0, 0x70, 0x1c, 0xe, 0x0,
    };
    private static final int[] SHARP = {
            0x80, 0x80, 0x84, 0x84, 0x84, 0x284, 0x3c4, 0x3fc,
            0x3fe, 0x1ff, 0xff, 0x8f, 0x87, 0x84, 0x84, 0x384,
            0x3c4, 0x3fc, 0x3fe, 0xff, 0xdf, 0x87, 0x84, 0x84,
            0x84, 0x84, 0x4, 0x4,
    };
    private static final int W=350,H=140,TOP=40;
    private final byte[] gray=new byte[W*H], labels=new byte[W*H];
    private void clear(){Arrays.fill(gray,(byte)255);Arrays.fill(labels,(byte)0);}
    private void stamp(int[] rows,int nativeWidth,int left,int top,int width,int height,int label){
        for(int y=0;y<height;y++) for(int x=0;x<width;x++)
            if((rows[y*rows.length/height] & (1 << ((2*x+1)*nativeWidth/(2*width))))!=0){
                gray[(top+y)*W+left+x]=0;labels[(top+y)*W+left+x]=(byte)label;
            }
    }
    private void rails(){for(int y=TOP;y<=TOP+40;y+=10)for(int x=0;x<W;x++)gray[y*W+x]=0;}
    @Test public void confirmsCueDespiteSplitLabels(){
        clear();rails();stamp(G,27,108,TOP-10,20,64,3);
        for(int y=0;y<H;y++)for(int x=108;x<128;x++)if(y<TOP+18 && labels[y*W+x]==3)labels[y*W+x]=5;
        assertTrue(PairedStaffHeader.isolatedTreble(labels,gray,W,H,101,135,TOP,10));
        Arrays.fill(labels,(byte)0);
        assertFalse(PairedStaffHeader.isolatedTreble(labels,gray,W,H,101,135,TOP,10));
    }
    private void header(boolean bass,boolean ordered){
        clear();rails();int origin=30;
        stamp(G,27,origin+21,TOP-10,19,64,3);
        stamp(SHARP,10,origin+50,TOP-14,10,28,3);
        stamp(SHARP,10,origin+61,TOP+(ordered?1:14),8,28,3);
        stamp(SHARP,10,origin+71,TOP-19,8,28,3);
        if(bass)stamp(F,29,origin+79,TOP+1,29,33,3);
    }
    @Test public void recognizesOrderedSignatureBeforeImmediateBassClef(){
        header(true,true);var proof=PairedStaffHeader.openingClefSignature(labels,gray,W,H,110,TOP,10);
        assertNotNull(proof);assertEquals(3,proof.fifths());
        header(false,true);assertNull(PairedStaffHeader.openingClefSignature(labels,gray,W,H,110,TOP,10));
        header(true,false);assertNull(PairedStaffHeader.openingClefSignature(labels,gray,W,H,110,TOP,10));
    }
}
