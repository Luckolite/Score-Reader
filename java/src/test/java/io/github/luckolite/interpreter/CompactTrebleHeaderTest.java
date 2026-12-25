package io.github.luckolite.interpreter;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;
public final class CompactTrebleHeaderTest {
    private static final int W = 1000, H = 220, X = 50, TOP = 65, G = 20;
    private static void block(byte[] a, double left, double right, double top, double bottom) {
        int x0 = X + (int)Math.round(left*G), x1 = X + (int)Math.round(right*G);
        int y0 = TOP + (int)Math.round(top*G), y1 = TOP + (int)Math.round(bottom*G);
        for (int y=y0;y<=y1;y++) Arrays.fill(a,y*W+x0,y*W+x1+1,(byte)0);
    }
    private static byte[] compact(boolean third, boolean meter) {
        byte[] a = new byte[W*H]; Arrays.fill(a,(byte)255);
        for (int k=0;k<5;k++) block(a,0,16,k,k);
        block(a,.12,.35,0,5.4); block(a,.35,.85,2.4,3.9);
        block(a,.6,.85,4.15,5.5);
        block(a,1.95,2.05,-.55,3.0); block(a,2.25,2.65,1.71,2.39);
        block(a,3.25,3.35,-.55,1.0); block(a,3.55,3.95,.21,.89);
        if(third){block(a,4.25,4.35,1,3.0);block(a,4.55,4.95,1.71,2.39);}
        if(meter){
            block(a,5.9,6.4,.1,.6);block(a,6.25,6.48,.45,1.2);
            block(a,5.6,6.4,1.6,2.05);
            block(a,7.75,8.1,2.4,5.5);block(a,6.8,8.2,4.55,4.95);
            block(a,8.2,8.6,3.15,4.7);
        }
        return a;
    }
    @Test public void readsCompactTrebleAndThreeFlatsOnlyWithDupleEvidence() {
        assertTrue(ScriptHeader.compactTrebleEnd(compact(true,true),W,H,X,TOP,G)>0);
        assertEquals(-1,ScriptHeader.compactTrebleEnd(compact(false,true),W,H,X,TOP,G));
        assertEquals(-1,ScriptHeader.compactTrebleEnd(compact(true,false),W,H,X,TOP,G));
    }
}
