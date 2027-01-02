package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class HiddenBeamChordsTest {
    private static final int W = 240, H = 560;
    private final byte[] page = new byte[W*H], labels = new byte[W*H];

    private void block(int x, int y, int width, int height) {
        for (int i = y; i < y+height; i++) {
            Arrays.fill(page, i*W+x, i*W+x+width, (byte)35);
            Arrays.fill(labels, i*W+x, i*W+x+width, OmrMeasurePostProcessor.SYMBOL);
        }
    }

    private int recover(boolean broken, boolean missingShaft, boolean witness) throws Exception {
        Arrays.fill(page, (byte)255);
        var staff = new OmrScoreInterpreter.Staff(96, 160, 16);
        staff.count = 2;
        var heads = new ArrayList<Object>();
        var filled = new ArrayList<Object>();
        var cls = OmrScoreInterpreter.class;
        var constructor = Class.forName(cls.getName()+"$Component").getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        var band = constructor.newInstance(1112, 50, 188, 76, 83, 119f, 79.5f);
        block(50, 76, 139, 8);
        for (int x : new int[]{60,100,140,180}) {
            block(x-1, 80, 2, 80);
            if (x != 180 || !missingShaft)
                for (int i = 84; i < 160; i++) labels[i*W+x] = OmrMeasurePostProcessor.STEM_OR_REST;
            for (int y : new int[]{114,160}) {
                block(x-8, y-5, 12, 11);
                if (x == 100 && witness)
                    heads.add(constructor.newInstance(132,x-8,x+3,y-5,y+5,(float)x-2,(float)y));
            }
        }
        var raw = page.clone();
        if (broken) for (int y = 76; y <= 83; y++) Arrays.fill(raw,y*W+120,y*W+138,(byte)255);
        var method = SplitBeamRecovery.class.getDeclaredMethod("recoverChordBand",List.class,List.class,List.class,List.class,
                byte[].class,byte[].class,byte[].class,int.class,int.class);
        method.setAccessible(true);
        for (int trial = 0; trial < 2; trial++)
            method.invoke(null,List.of(staff),heads,filled,List.of(band),labels,page,raw,W,H);
        return filled.size();
    }

    @Test public void needsIndependentBodiesShaftsAndBothRasters() throws Exception {
        assertEquals(6, recover(false,false,true));
        assertEquals(0, recover(false,false,false));
        assertEquals(0, recover(true,false,true));
        assertEquals(0, recover(false,true,true));
    }
}
