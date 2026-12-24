// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleAlteredTieTest {
    @Test public void flatNeedsBothAnArcAndAMatchingClef() {
        var g = new byte[400 * 600];
        Arrays.fill(g, (byte) 255);
        var staffs = List.of(new PlayingTechniqueDetector.Staff(60,140,20,0,3),
                new PlayingTechniqueDetector.Staff(240,320,20,1,3),
                new PlayingTechniqueDetector.Staff(440,520,20,2,3));
        var bars = List.of(new MeasureRegion(0,.495f,0,1),new MeasureRegion(.505f,1,0,1));
        var a = new ScoreNoteEvent(0,130f/198,4,2,3,.8f,false,0,0,-1,1,1,0,0,24,false,0,false,0,0,1,1);
        var b = new ScoreNoteEvent(1,68f/198,4,2,3,.8f,false,0,0,2,1,1,0,0,24,false,0,false,0,0,1,1);
        var page = new ScorePageInterpretation(bars, List.of(a,b), 0, List.of(), List.of(), List.of(), List.of());
        for (int y = 440; y <= 520; y += 20) Arrays.fill(g, y*400, (y+1)*400, (byte) 25);
        assertSame(page, PrintedBarlineTies.ensemble(page,g,g.clone(),400,600,staffs));
        for (int x = 141; x <= 259; x++) {
            float t = (x-130)/140f;
            int y = Math.round(480 + 20*(.47f+4.16f*t*(1-t)));
            for (int j = -1; j <= 1; j++) g[400*(y+j)+x] = 0;
        }
        var tied = PrintedBarlineTies.ensemble(page,g,g.clone(),400,600,staffs);
        assertTrue(tied.notes().get(1).tiedFromPrevious());
        assertEquals(-1,tied.notes().get(1).writtenAccidental());
        var cancel = new ScorePageInterpretation(bars, List.of(a,b.withWrittenAccidental(0)), 0,
                List.of(), List.of(), List.of(), List.of());
        assertSame(cancel,PrintedBarlineTies.ensemble(cancel,g,g.clone(),400,600,staffs));
    }
}
