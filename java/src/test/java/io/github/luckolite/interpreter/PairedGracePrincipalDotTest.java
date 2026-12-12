package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class PairedGracePrincipalDotTest {
    private static final int WIDTH = 240, HEIGHT = 160;
    private static final float GAP = 16f;

    @Test
    public void claimsOnlyAnIsolatedDotAtTheFollowingPrincipal() throws Exception {
        byte[] centered = ink();
        ellipse(centered, 152, 102, 2, 2);
        assertTrue(owns(centered, centered.clone()));
        assertFalse(owns(centered, ink()));

        byte[] genuineEarlierDot = ink();
        ellipse(genuineEarlierDot, 135, 110, 2, 2);
        assertFalse(owns(genuineEarlierDot, genuineEarlierDot.clone()));
        ellipse(centered, 135, 110, 2, 2);
        assertFalse(owns(centered, centered.clone()));
    }

    private static boolean owns(byte[] prepared, byte[] original) throws Exception {
        Class<?> head = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var headConstructor=head.getDeclaredConstructors()[0];
        headConstructor.setAccessible(true);
        Class<?> detected = Class.forName(OmrScoreInterpreter.class.getName() + "$DetectedNote");
        var detectedConstructor=detected.getDeclaredConstructors()[0];
        detectedConstructor.setAccessible(true);

        var tailEvent=new ScoreNoteEvent(0, .4f, 2, 0, 1, .7f, false, 1, 2, 2, 0);
        var principalEvent=new ScoreNoteEvent(0, .5f, 1, 0, 1, .75f, false, 0, 1, 2, 0);
        Object tail = detectedConstructor.newInstance(tailEvent,
                headConstructor.newInstance(96,114,126,106,114,120f,110f), GAP);
        Object principal = detectedConstructor.newInstance(principalEvent,
                headConstructor.newInstance(250,142,162,110,126,152f,118f), GAP);

        var prove=OmrScoreInterpreter.class.getDeclaredMethod("principalOwnsCompactGraceDot",
                byte[].class,byte[].class,int.class,int.class,detected,detected);
        prove.setAccessible(true);
        return (boolean) prove.invoke(null,prepared,original,WIDTH,HEIGHT,tail,principal);
    }

    private static byte[] ink() {
        byte[] result=new byte[WIDTH * HEIGHT];
        Arrays.fill(result,(byte)255);
        ellipse(result,152,118,10,7);
        return result;
    }

    private static void ellipse(byte[] raster,int cx,int cy,int rx,int ry) {
        for (int dy=-ry;dy<=ry;dy++)
            for (int dx=-rx;dx<=rx;dx++)
                if (dx*dx*ry*ry+dy*dy*rx*rx<=1.3*rx*rx*ry*ry)
                    raster[(cy+dy)*WIDTH+cx+dx]=0;
    }
}
