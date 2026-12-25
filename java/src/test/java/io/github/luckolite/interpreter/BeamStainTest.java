package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class BeamStainTest {
    private final byte[] page = new byte[120*120], labels = new byte[120*120];

    private void block(int x, int y, int w, int h, int shade, byte label) {
        for (int i=y; i<y+h; i++) {
            Arrays.fill(page, i*120+x, i*120+x+w, (byte)shade);
            Arrays.fill(labels, i*120+x, i*120+x+w, label);
        }
    }

    @Test public void faintFaceNeedsMuchDarkerWideBeam() {
        Arrays.fill(page, (byte)255);
        block(54,44,12,12,128,OmrMeasurePostProcessor.NOTEHEAD);
        block(49,64,22,7,54,OmrMeasurePostProcessor.SYMBOL);
        assertFalse(OmrScoreInterpreter.paleMarkOverBeam(labels,page,120,120,60,50,16));
        block(40,64,40,7,54,OmrMeasurePostProcessor.SYMBOL);
        assertTrue(OmrScoreInterpreter.paleMarkOverBeam(labels,page,120,120,60,50,16));
        block(54,44,12,12,65,OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(OmrScoreInterpreter.paleMarkOverBeam(labels,page,120,120,60,50,16));
        assertFalse(OmrScoreInterpreter.paleMarkOverBeam(labels,page,120,120,2,2,16));
    }
}
