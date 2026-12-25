package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class OffsetSignatureTest {
    private final byte[] ink = new byte[1440 * 200];

    private void draw(int x, int y, int right, int bottom) {
        for (int j = y; j <= bottom; j++)
            Arrays.fill(ink, j * 1440 + x, j * 1440 + right + 1, (byte) 0);
    }

    private void sharp(int x, int y) {
        draw(x-4,y-27,x-3,y+27);
        draw(x+3,y-27,x+4,y+27);
        draw(x-7,y-8,x+7,y-4);
        draw(x-7,y+4,x+7,y+8);
    }

    private ScriptHeader.Result read(byte[] raw, int beam) {
        var staff = new PlayingTechniqueDetector.Staff(64,128,16,0,1);
        var bar = new MeasureRegion(40f/1440,440f/1440,0,1);
        var before = new ScoreNoteEvent(0,.08f,4,0,1,.48f,false,0,beam);
        var after = new ScoreNoteEvent(0,.8f,4,0,1,.48f,false,0,1);
        return ScriptHeader.recover(ink, raw, 1440, 200, List.of(staff), List.of(bar),
                List.of(), List.of(before, after));
    }

    @Test public void requirePairedDotsSharpsAndLargeDuple() {
        Arrays.fill(ink, (byte)255);
        draw(136,68,161,74);
        draw(157,70,160,88);
        draw(147,84,161,90);
        draw(168,69,176,75);
        draw(168,84,176,90);
        sharp(196,80);
        sharp(214,103);
        assertTrue(read(ink.clone(),0).keys().isEmpty());
        draw(265,46,274,64);
        draw(241,89,263,94);
        draw(248,104,262,144);
        var result = read(ink.clone(),0);
        assertEquals(List.of(new ScoreKeyChange(0,2)), result.keys());
        assertEquals(1,result.notes().size());
        assertEquals(ScoreNoteEvent.CLEF_BASS,result.notes().get(0).clefBottomDiatonic());
        assertTrue(read(ink.clone(),1).keys().isEmpty());
        byte[] raw = ink.clone();
        Arrays.fill(raw, 84*1440, 91*1440, (byte)255);
        assertTrue(read(raw,0).keys().isEmpty());
    }

    @Test public void findClefBeforeTrimmedBoundaryOnlyWithFlats() {
        Arrays.fill(ink, (byte)255);
        for (int y=64;y<=128;y+=16) draw(48,y,310,y);
        draw(48,64,51,128);
        draw(75,42,80,78);
        draw(70,84,86,117);
        draw(77,125,82,143);
        assertNull(ScriptHeader.read(ink,1440,200,174,64,16));
        for(int i=0;i<3;i++){
            int x=116+20*i, y=new int[]{96,72,104}[i];
            draw(x,y-18,x+1,y+9);
            draw(x+3,y-4,x+10,y+3);
        }
        assertEquals(3, ScriptHeader.read(ink,1440,200,174,64,16).flats());
    }
}
