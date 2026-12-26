package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class LyricDotTest {
    @Test public void isolatedSmallMarkIsDifferentFromAStemOrAFullHead() {
        byte[] a=new byte[120*120]; Arrays.fill(a,(byte)255);
        for(int y=58;y<=62;y++) Arrays.fill(a,y*120+57,y*120+64,(byte)0);
        assertTrue(LyricOpenBodies.dot(a,120,120,60,60,14));
        for(int y=52;y<=72;y++) a[y*120+63]=0;
        assertFalse(LyricOpenBodies.dot(a,120,120,60,60,14));
        for(int y=54;y<=66;y++) Arrays.fill(a,y*120+52,y*120+69,(byte)0);
        assertFalse(LyricOpenBodies.dot(a,120,120,60,60,14));
    }
}
