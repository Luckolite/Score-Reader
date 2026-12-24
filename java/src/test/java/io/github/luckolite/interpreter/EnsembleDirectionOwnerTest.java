// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleDirectionOwnerTest {
    private static final int W = 400, H = 500;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(40,100,15,0,4),
            new PlayingTechniqueDetector.Staff(150,210,15,1,4),
            new PlayingTechniqueDetector.Staff(260,320,15,2,4),
            new PlayingTechniqueDetector.Staff(370,430,15,3,4));
    private static PlayingTechniqueDetector.Word word(int x, int y, String text) {
        return new PlayingTechniqueDetector.Word(text,x/(float)W,y/(float)H,(x+70f)/W,(y+22f)/H);
    }

    @Test public void matchingCaptionsBelongToSeparateStaves() {
        var top = word(50,101,"cresc.");
        var middle = word(52,233,"cresc.");
        var last = word(48,431,"cresc.");
        var words = List.of(top,middle,last);
        assertSame(STAFFS.get(0), ScoreDynamicsDetector.columnOwner(top,words,STAFFS,W,H));
        assertSame(STAFFS.get(1), ScoreDynamicsDetector.columnOwner(middle,words,STAFFS,W,H));
        assertSame(STAFFS.get(3), ScoreDynamicsDetector.columnOwner(last,words,STAFFS,W,H));
        var g = new byte[W*H];
        Arrays.fill(g,(byte)255);
        var detection = ScoreDynamicsDetector.detectDirectionCore(words,STAFFS,
                List.of(new MeasureRegion(0,1,0,1)),List.of(),g,W,H,g,true);
        assertEquals(List.of(0,1,3), detection.changes().stream()
                .map(ScoreDynamicChange::staffIndex).sorted().toList());
    }

    @Test public void needsThreeDistinctRowsAndACommonSide() {
        var top = word(50,101,"dim.");
        var middle = word(52,233,"dim.");
        for (var other : List.of(word(48,431,"cresc."),word(92,431,"dim."),
                word(48,326,"dim."),word(51,102,"dim."),word(48,401,"dim."))) {
            assertNull(ScoreDynamicsDetector.columnOwner(top,List.of(top,middle,other),STAFFS,W,H));
        }
    }
}
