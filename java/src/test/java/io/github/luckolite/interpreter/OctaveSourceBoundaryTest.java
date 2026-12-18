// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Map;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class OctaveSourceBoundaryTest {
    private static void verify(int nextPage, boolean newSystem, int shift, int first, int last) throws Exception {
        var document = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        var part = document.createElement("part");
        document.appendChild(part);
        var a = document.createElement("measure");
        var b = document.createElement("measure");
        part.appendChild(a);
        part.appendChild(b);
        for (var bar : java.util.List.of(a, b)) {
            var note = document.createElement("note");
            note.setUserData("music-sheets-octave-shift", bar == a ? 1 : shift, null);
            bar.appendChild(note);
        }
        MusicXmlOctaveShifts.apply(document, Map.of(a, 0, b, nextPage), newSystem ? Set.of(b) : Set.of());
        assertEquals(first, a.getElementsByTagName("octave-shift").getLength());
        assertEquals(last, b.getElementsByTagName("octave-shift").getLength());
        if (first == 2) assertEquals("direction", a.getLastChild().getNodeName());
    }

    @Test public void sameShiftRetainsTheSelectedPageSequence() throws Exception {
        verify(2, false, 1, 1, 1);
        verify(1, false, 1, 1, 1);
    }

    @Test public void stopStaysWithThePreviousSystemUnlessTheShiftContinues() throws Exception {
        verify(0, true, 0, 2, 0);
        verify(0, true, 1, 1, 1);
        verify(0, false, 0, 1, 1);
        verify(1, false, -1, 1, 3);
        verify(2, false, -1, 2, 2);
    }
}

