package io.github.luckolite.interpreter;

import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class NarrowColumnTest {
    private final byte[] gray = new byte[10000];
    private final byte[] labels = new byte[10000];

    private int score(byte[] raw) {
        return OmrScoreInterpreter.narrowStackInk(labels, gray, raw, 100, 100, 50, 50, 20);
    }

    private void blob(int span, int height) {
        Arrays.fill(gray, (byte) 255);
        Arrays.fill(labels, OmrMeasurePostProcessor.SYMBOL);
        for (int j = 50 - height; j <= 50 + height; j++)
            Arrays.fill(gray, j * 100 + 50 - span, j * 100 + 51 + span, (byte) 0);
    }

    @Test public void bothRastersAndSymbolEvidenceNeeded() {
        blob(7, 6);
        assertTrue(score(gray.clone()) > 0);
        byte[] blank = new byte[10000];
        Arrays.fill(blank, (byte) 255);
        assertEquals(0, score(blank));
        Arrays.fill(labels, OmrMeasurePostProcessor.NOTEHEAD);
        assertEquals(0, score(gray.clone()));
    }

    @Test public void rejectLedgerRailStemAndDot() {
        for (int[] shape : new int[][]{{15, 2}, {25, 6}, {2, 14}, {4, 4}}) {
            blob(shape[0], shape[1]);
            assertEquals(0, score(gray.clone()));
        }
    }

    @Test public void borderHasNoProof() {
        blob(7, 6);
        assertEquals(0, OmrScoreInterpreter.narrowStackInk(labels, gray, gray.clone(), 100, 100, 1, 50, 20));
    }
}
