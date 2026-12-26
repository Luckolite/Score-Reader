// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class DenseTempoEntryTest {
    private static final int W = 600, H = 300;
    private static final PlayingTechniqueDetector.Staff STAFF =
            new PlayingTechniqueDetector.Staff(100, 164, 16, 0, 2);

    private static byte[] paper(int rails, boolean letters) {
        byte[] page = new byte[W*H];
        Arrays.fill(page, (byte) 255);
        for (int i = 0; i < rails; i++)
            Arrays.fill(page, (164-i*16)*W+40, (164-i*16)*W+535, (byte) 25);
        // A dense opening chord obscures one side of two rules.
        for (int y = 139; y <= 169; y++) Arrays.fill(page, y*W+203, y*W+228, (byte) 20);
        if (letters) {
            for (int y = 54; y < 79; y++)
                for (int x = 195; x < 338; x += 9)
                    Arrays.fill(page, y*W+x, y*W+x+3, (byte) 40);
        }
        return page;
    }

    private static PlayingTechniqueDetector.Staff owner(byte[] gray, int attack, String text) {
        var word = new PlayingTechniqueDetector.Word(text, 192f/W, 54f/H, 344f/W, 80f/H);
        var note = new ScoreNoteEvent(0, attack/(float)W, 0, 0, 2, 164f/H, false, 0, 0, 0, 1);
        return PrintedDirectionWordStaff.nearTempoWord(List.of(STAFF),
                List.of(new MeasureRegion(0, 1, .25f, .9f)), List.of(note), gray, W, H, word);
    }

    @Test public void firstAttackAndAllFiveContinuousRulesCanSupportALongTempoWord() {
        byte[] gray = paper(5, true), before = gray.clone();
        var staff = owner(gray, 214, "ritardando");
        assertNotNull(staff);
        assertEquals(164f, staff.bottom(), .5f);
        assertArrayEquals(before, gray);
    }

    @Test public void remoteHeadsBlankCropAndOversizedAbbreviationsCannotBorrowTheProof() {
        assertNull(owner(paper(5, true), 315, "ritardando"));
        assertNull(owner(paper(5, false), 214, "ritardando"));
        assertNull(owner(paper(5, true), 214, "rit."));
    }

    @Test public void missingOrBrokenRulesDoNotCountAsChordOcclusion() {
        assertNull(owner(paper(4, true), 214, "ritardando"));
        var gray = paper(5, true);
        Arrays.fill(gray, 116*W+141, 116*W+167, (byte) 255);
        assertNull(owner(gray, 214, "ritardando"));
    }
}
