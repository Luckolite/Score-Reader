// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.awt.Color;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import static org.junit.Assert.*;
import org.junit.Test;

/** Render independent paired Bravura headers with no semantic accidental components. */
public class PairedKeyRunTest {
    private static final int W = 440, H = 360, GAP = 16, EDGE = 196;
    private final byte[] labels = new byte[W * H];

    private byte[] header(int high, int low) throws Exception {
        var page = new BufferedImage(W, H, BufferedImage.TYPE_BYTE_GRAY);
        var g = page.createGraphics();
        try (var in = MeterFontMatcher.class.getResourceAsStream("Bravura.otf")) {
            g.setFont(Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(4f * GAP));
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, W, H);
            g.setColor(Color.BLACK);
            int[] positions = {4, 1, 5, 2, 6};
            for (int row = 0; row < 2; row++) {
                int top = 72 + row * 152;
                for (int k = 0; k < 5; k++) g.drawLine(42, top + k * GAP, W-1, top + k * GAP);
                g.drawString(row == 0 ? "\ue050" : "\ue062", 51, top + (3 - 2*row)*GAP);
                for (int k = 0; k < (row == 0 ? high : low); k++)
                    g.drawString("\ue260", 112 + k*GAP, top + (positions[k] + row*2)*GAP/2);
            }
        } finally {
            g.dispose();
        }
        return ((DataBufferByte) page.getRaster().getDataBuffer()).getData();
    }

    private int paired(byte[] gray) {
        return PairedStaffHeader.pairedFifths(labels, gray, W, H, EDGE, 72, GAP, 224, GAP, true);
    }

    @Test public void orderedRunsRecoverTouchingFlatsWithoutComponents() throws Exception {
        assertEquals(-5, paired(header(5, 5)));
    }

    @Test public void loneRunCanOnlyConfirmAnExistingKey() throws Exception {
        var gray = header(4, 0);
        assertEquals(0, paired(gray));
        assertTrue(PairedStaffHeader.confirmsFifths(
                labels, gray, W, H, EDGE, 72, GAP, ScoreNoteEvent.CLEF_TREBLE, -4));
        assertFalse(PairedStaffHeader.confirmsFifths(
                labels, gray, W, H, EDGE, 72, GAP, ScoreNoteEvent.CLEF_TREBLE, -5));
    }

    @Test public void aSingleFlatCannotEstablishTheSequence() throws Exception {
        assertEquals(0, paired(header(1, 1)));
    }
}
