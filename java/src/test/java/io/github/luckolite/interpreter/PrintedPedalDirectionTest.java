// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;
import static org.junit.Assert.*;

public class PrintedPedalDirectionTest {
    @Test public void sourceCursorFollowsChordsGraceBackupsOffsetsAndStaff() throws Exception {
        String xml = """
                <part><measure><attributes><divisions>2</divisions><staves>2</staves></attributes>
                <note><duration>2</duration></note><note><chord/><duration>2</duration></note>
                <note><grace/></note><forward><duration>4</duration></forward><backup><duration>2</duration></backup>
                <direction><direction-type><pedal type="sostenuto" abbreviated="yes" number="3"/></direction-type>
                <offset>-1</offset><staff>2</staff></direction>
                <direction><direction-type><pedal type="stop" number="3"/></direction-type>
                <offset>4</offset><staff>2</staff></direction></measure></part>""";
        var part = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new org.xml.sax.InputSource(new java.io.StringReader(xml))).getDocumentElement();
        var events = PrintedPedalDirection.fromPart(part, List.of(4d), 2, 2);
        assertEquals(2, events.size());
        assertEquals(new ScoreAnchor(0, 1.5), events.get(0).start().orElseThrow());
        assertEquals(new ScoreAnchor(0, 4), events.get(1).start().orElseThrow());
        assertEquals(1, events.get(0).staffIndex());
        assertEquals(new PrintedPedalDirection("sostenuto", 3, false, true, true),
                PrintedPedalDirection.read(events.get(0).offset(1)).orElseThrow());
        assertTrue(PedalPerformance.resolve(events, new ScoreMeterMap(4, List.of()), 1).spans().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> PrintedPedalDirection.fromPart(part, List.of(4d), 2, 1));
        assertThrows(IllegalArgumentException.class, () -> PrintedPedalDirection.fromPart(part, List.of(3d), 2, 2));
    }
}
