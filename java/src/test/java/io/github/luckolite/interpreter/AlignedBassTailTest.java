package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class AlignedBassTailTest {
    private static final int W = 240, H = 400;

    private static void fill(byte[] ink, int x, int y, int w, int h, int shade) {
        for (int row = y; row < y + h; row++)
            Arrays.fill(ink, row * W + x, row * W + x + w, (byte) shade);
    }

    private static int recover(int clef, int sourceShade, boolean hooks) {
        byte[] original = new byte[W * H];
        Arrays.fill(original, (byte) 255);
        var notes = new ArrayList<ScoreNoteEvent>();
        var heads = new ArrayList<CrossStaffBeamDetector.Head>();
        for (int x : new int[] {60, 100, 160}) {
            fill(original, x - 11, 60, 3, 260, 0);
            for (int staff = 0; staff < 2; staff++) {
                int y = 60 + staff * 200;
                heads.add(new CrossStaffBeamDetector.Head(x, y, 20));
                notes.add(new ScoreNoteEvent(0, x / (float) W, staff == 0 ? 1 : 9, staff, 2,
                        y / (float) H, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                        1, 1, 0, 0, staff == 0 ? ScoreNoteEvent.CLEF_TREBLE : clef));
                fill(original, x - 10, y - 9, 20, 18, 0);
                if (x == 100) fill(original, x + 22, y - 3, 7, 7, 0);
            }
        }
        fill(original, 49, 314, 103, 12, 0);
        if (hooks) {
            fill(original, 49, 294, 18, 12, 0);
            fill(original, 134, 294, 18, 12, 0);
        }
        fill(original, 89, 120, 3, 70, sourceShade);
        byte[] prepared = original.clone();
        fill(prepared, 89, 120, 3, 70, 215);
        var tails = CrossStaffBeamDetector.restoreAlignedBassTriples(notes, heads, prepared, original, W, H);
        if (!tails.isEmpty()) {
            for (int i = 0; i < 6; i++) {
                var n = notes.get(i);
                assertEquals(1, n.staffIndex());
                assertEquals(ScoreNoteEvent.CLEF_BASS, n.clefBottomDiatonic());
                assertEquals(i % 2 == 0 ? 13 : 9, n.staffStep());
                assertEquals(i / 2 == 1 ? 1 : 2, n.beamCount());
                assertEquals(i / 2 == 1 ? 1 : 0, n.augmentationDots());
            }
        }
        return tails.size();
    }

    @Test public void fadedPreparedShaftWithOriginalSupport() {
        assertEquals(1, recover(ScoreNoteEvent.CLEF_UNKNOWN, 175, true));
        assertEquals(1, recover(ScoreNoteEvent.CLEF_BASS, 175, true));
    }

    @Test public void missingSourceStrokeOrHooksCannotMoveHeads() {
        assertEquals(0, recover(ScoreNoteEvent.CLEF_UNKNOWN, 255, true));
        assertEquals(0, recover(ScoreNoteEvent.CLEF_UNKNOWN, 175, false));
    }

    @Test public void explicitTrebleBelowIsPreserved() {
        assertEquals(0, recover(ScoreNoteEvent.CLEF_TREBLE, 175, true));
    }
}
