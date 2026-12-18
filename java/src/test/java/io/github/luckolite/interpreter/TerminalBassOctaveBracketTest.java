// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class TerminalBassOctaveBracketTest {
    private static final int W = 1000, H = 750, GAP = 16;
    private static final List<MeasureRegion> BARS = List.of(
            new MeasureRegion(.2f,.58f,.2f,.51f), new MeasureRegion(.6f,.94f,.2f,.51f));
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(175,239,GAP,0,2),
            new PlayingTechniqueDetector.Staff(280,344,GAP,1,2));

    private static ScoreNoteEvent tone(int bar, int staff, int x) {
        var m = BARS.get(bar);
        return new ScoreNoteEvent(bar, (x/(float)W-m.left())/(m.right()-m.left()),
                3,staff,2,(staff == 0 ? 210f : 310f)/H,false,0,0,2,4,1);
    }

    private static List<Integer> shifts(boolean joins, boolean upward) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray,(byte)255);
        for (int x : new int[]{428,445,466,478})
            for (int y = 552; y < 573; y++)
                Arrays.fill(gray,y*W+x,y*W+x+4,(byte)0);
        for (int y = 572; y <= 573; y++) Arrays.fill(gray,y*W+487,y*W+822,(byte)0);
        if (!joins) for (int y = 570; y <= 575; y++)
            Arrays.fill(gray,y*W+620,y*W+627,(byte)255);
        for (int y = upward ? 550 : 574; y <= (upward ? 571 : 593); y++)
            Arrays.fill(gray,y*W+819,y*W+822,(byte)0);
        var text = new PlayingTechniqueDetector.Word("8vb.",420f/W,551f/H,488f/W,579f/H);
        var notes = List.of(tone(0,1,322),tone(0,1,436),tone(1,0,805),tone(1,1,805));
        return OctaveMarkDetector.apply(List.of(text),STAFFS,BARS,notes,gray,W,H).stream()
                .map(ScoreNoteEvent::octaveShift).toList();
    }

    @Test public void distalClosedLineOwnsOnlyTheLastBassStaff() {
        assertEquals(List.of(0,-1,0,-1),shifts(true,true));
    }

    @Test public void brokenRailOrWrongHookCannotOwnDistantBassNotes() {
        assertEquals(List.of(0,0,0,0),shifts(false,true));
        assertEquals(List.of(0,0,0,0),shifts(true,false));
    }
}
