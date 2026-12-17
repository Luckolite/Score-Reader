package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class SingleStaffJoinTest {
    static final int W = 640, H = 400;
    static final MeasureRegion BAR = new MeasureRegion(.02f, .98f, .04f, .96f);
    final byte[] labels = new byte[W * H], gray = new byte[W * H];

    void draw(int count) {
        Arrays.fill(gray, (byte) 255);
        for (int i = 0; i < count; i++) {
            int top = 90 + 150 * i;
            for (int y = top; y <= top + 64; y += 16)
                for (int x = 15; x < W - 15; x++) {
                    labels[y * W + x] = OmrMeasurePostProcessor.STAFF;
                    gray[y * W + x] = 0;
                }
            for (int cx = 80; cx < W - 30; cx += 80)
                for (int y = -7; y <= 7; y++)
                    for (int x = -10; x <= 10; x++)
                        if (x * x + 2 * y * y <= 100) {
                            int at = (top + 24 + y) * W + cx + x;
                            labels[at] = OmrMeasurePostProcessor.NOTEHEAD;
                            gray[at] = 0;
                        }
        }
    }

    List<ScoreNoteEvent> decode(boolean join) {
        return (join ? OmrScoreInterpreter.analyzeSingleStaffJoin(labels, gray, W, H, BAR, gray)
                : OmrScoreInterpreter.analyze(labels, gray, W, H, List.of(BAR), gray)).notes();
    }

    @Test public void keepsSingleStaffNotes() {
        draw(1);
        var normal = decode(false);
        assertFalse(normal.isEmpty());
        assertEquals(normal, decode(true));
    }

    @Test public void skipsOnlyTheSpeculativePassOnGrandStaff() {
        draw(2);
        var normal = decode(false);
        assertFalse(normal.isEmpty());
        assertTrue(normal.stream().allMatch(n -> n.staffCount() == 2));
        assertTrue(decode(true).isEmpty());
    }

    @Test public void ambiguousGeometryFallsBackToFullAnalysis() {
        var upper = new PlayingTechniqueDetector.Staff(90, 154, 16, 0, 2);
        var lower = new PlayingTechniqueDetector.Staff(240, 304, 16, 1, 2);
        var solo = new PlayingTechniqueDetector.Staff(170, 234, 16, 0, 1);
        assertFalse(BeamedFlatBarline.multipleStaves(List.of(), BAR, H));
        assertFalse(BeamedFlatBarline.multipleStaves(List.of(upper, lower),
                new MeasureRegion(0, 1, 0, .5f), H));
        assertFalse(BeamedFlatBarline.multipleStaves(List.of(upper, lower, solo), BAR, H));
        assertTrue(BeamedFlatBarline.multipleStaves(List.of(upper, lower), BAR, H));
    }
}
