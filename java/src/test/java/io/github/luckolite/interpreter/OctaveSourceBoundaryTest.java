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

    @Test public void reusedVoiceAfterAbsentPageClosesAfterTheWholeChord() throws Exception {
        var doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        var part = doc.createElement("part");
        doc.appendChild(part);
        var pages = new java.util.HashMap<org.w3c.dom.Element, Integer>();
        for (int i = 0; i < 3; i++) {
            var bar = doc.createElement("measure");
            part.appendChild(bar);
            pages.put(bar, i);
            for (int n = 0; n < (i == 0 ? 2 : 1); n++) {
                var note = doc.createElement("note");
                bar.appendChild(note);
                if (n == 1) note.appendChild(doc.createElement("chord"));
                if (i == 1) note.appendChild(doc.createElement("rest"));
                note.appendChild(doc.createElement("voice")).setTextContent(i == 1 ? "1" : "4");
                MusicXmlOctaveShifts.mark(note, i == 1 ? 0 : 2);
            }
        }
        MusicXmlOctaveShifts.apply(doc, pages);
        var marks = part.getElementsByTagName("octave-shift");
        assertEquals(4, marks.getLength());
        for (int i = 0; i < 4; i++) {
            var mark = (org.w3c.dom.Element) marks.item(i);
            assertEquals(i % 2 == 0 ? "down" : "stop", mark.getAttribute("type"));
            assertEquals("1", mark.getAttribute("number"));
            assertEquals("15", mark.getAttribute("size"));
            var direction = (org.w3c.dom.Element) mark.getParentNode().getParentNode();
            assertEquals("4", direction.getElementsByTagName("voice").item(0).getTextContent());
            assertEquals(i < 2 ? part.getFirstChild() : part.getLastChild(), direction.getParentNode());
        }
        assertEquals("direction", part.getFirstChild().getLastChild().getNodeName());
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
