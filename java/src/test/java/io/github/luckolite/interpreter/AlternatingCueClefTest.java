// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.awt.Color;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class AlternatingCueClefTest {
    private List<PairedStaffHeader.ClefCopy> read(boolean change, boolean returnClef) throws Exception {
        int w=640, h=192, top=54, gap=12;
        var page = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        var g = page.createGraphics();
        try (var in = MeterFontMatcher.class.getResourceAsStream("Bravura.otf")) {
            Font font = Font.createFont(Font.TRUETYPE_FONT, in);
            g.setColor(Color.WHITE);
            g.fillRect(0,0,w,h);
            g.setColor(Color.BLACK);
            for (int i=0; i<5; i++) g.drawLine(0,top+i*gap,w-1,top+i*gap);
            g.setFont(font.deriveFont(48f));
            g.drawString("\ue062",54,top+gap);
            if (change) {
                g.setFont(font.deriveFont(36f));
                g.drawString("\ue050",200,top+3*gap);
            }
            g.setFont(font.deriveFont(32f));
            if (returnClef) g.drawString("\ue062",344,top+gap);
        } finally {
            g.dispose();
        }
        byte[] gray = ((DataBufferByte) page.getRaster().getDataBuffer()).getData();
        return PairedStaffHeader.alternatingClefs(gray,w,h,top,gap,0,w-1);
    }

    @Test public void aSequenceSurvivesMissingSemanticLabels() throws Exception {
        var rows = read(true,true);
        assertEquals(List.of(ScoreNoteEvent.CLEF_BASS, ScoreNoteEvent.CLEF_TREBLE, ScoreNoteEvent.CLEF_BASS),
                rows.stream().map(PairedStaffHeader.ClefCopy::clef).toList());
    }

    @Test public void unrelatedSingleSwitchDoesNotOverrideTheCurrentClefs() throws Exception {
        assertTrue(read(true,false).isEmpty());
    }

    @Test public void repeatedBassClefsDoNotEstablishAChange() throws Exception {
        assertTrue(read(false,true).isEmpty());
    }
}
