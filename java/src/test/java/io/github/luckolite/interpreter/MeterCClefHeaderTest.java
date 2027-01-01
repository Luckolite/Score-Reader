// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.awt.*;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class MeterCClefHeaderTest {
    private static final int W = 320, H = 240, X = 65, Y = 110;
    private static final int GAP = 17;

    private static File font() {
        for (String path : List.of("app/src/main/assets/engraving/Bravura.otf",
                "src/main/assets/engraving/Bravura.otf", "java/assets/Bravura.otf")) {
            var file = new File(path);
            if (file.isFile()) return file;
        }
        return new File(System.getProperty("test.bravura", "missing"));
    }

    private static final class Page {
        final byte[] gray = new byte[W * H], labels = new byte[W * H];
        final Font font;
        int right;

        Page() throws Exception {
            font = Font.createFont(Font.TRUETYPE_FONT, font()).deriveFont(64f);
            Arrays.fill(gray, (byte) 255);
            for (int line = -2; line <= 2; line++) {
                int offset = (Y + line * GAP) * W;
                Arrays.fill(gray, offset + 12, offset + W - 12, (byte) 120);
                Arrays.fill(labels, offset + 12, offset + W - 12, OmrMeasurePostProcessor.STAFF);
            }
        }

        void glyph(char code, int x, float top, float height, byte label) {
            var shape = font.createGlyphVector(new FontRenderContext(null, true, true),
                    String.valueOf(code)).getOutline();
            var bounds = shape.getBounds2D();
            double scale = height / bounds.getHeight();
            var transform = new AffineTransform();
            transform.translate(x - bounds.getMinX() * scale, top - bounds.getMinY() * scale);
            transform.scale(scale, scale);
            var glyph = new BufferedImage(W,H,BufferedImage.TYPE_BYTE_GRAY);
            var g = glyph.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0,0,W,H);
            g.setColor(Color.BLACK);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.fill(transform.createTransformedShape(shape));
            g.dispose();
            for (int y=0; y<H; y++) for(int col=0; col<W; col++) {
                int value = glyph.getRaster().getSample(col,y,0);
                if (value >= 220) continue;
                int at = y*W+col;
                gray[at]=(byte)Math.min(gray[at]&255, 90 + Math.round(value * 165f / 255f));
                if(value<155) labels[at]=label;
            }
            right=Math.max(right,(int)Math.ceil(x+bounds.getWidth()*scale));
        }

        MeterChangeDetector.Crop crop(int left, int right) {
            return new MeterChangeDetector.Crop(left,Y-2*GAP-3,right,Y+2*GAP+4,Y-2*GAP,GAP);
        }

        boolean owns(MeterChangeDetector.Crop crop) {
            return MeterHeaderInkGuard.owns(crop,labels,gray,W,H);
        }
    }

    @Test public void fadedAltoHeaderOwnsTheWholeStackedCandidate() throws Exception {
        var page=new Page();
        page.glyph('',X,Y-2*GAP,4*GAP,OmrMeasurePostProcessor.CLEF_OR_KEY);
        var crop=page.crop(X-5,page.right+5);
        assertNotNull(PrintedCClef.meterCropBody(page.gray,W,H,crop));
        assertTrue(page.owns(crop));
        var source=AcceptedMeterHeaderBounds.source(page.labels,page.gray,W,H,List.of(new MeasureRegion(0,1,0,1)));
        assertNotNull(MeterHeaderInkGuard.exclusion(source,crop));
        assertFalse(page.owns(page.crop(X+8,page.right)));
        int idx=(Y+12)*W+crop.right()+2;
        page.gray[idx]=0; page.labels[idx]=OmrMeasurePostProcessor.SYMBOL;
        assertTrue("Ink outside the crop is independent",page.owns(crop));
    }

    @Test public void adjacentInkInsideTheCandidateCannotBeAssumedToBeClef() throws Exception {
        var page=new Page();
        page.glyph('\ue05c',X,Y-2*GAP,4*GAP,OmrMeasurePostProcessor.CLEF_OR_KEY);
        int right=page.right;
        var crop=page.crop(X-5,right+10);
        // The centered body still exists; a separate vertical stroke extends beyond it.
        for(int y=Y-18; y<Y-7; y++) {
            int at=y*W+right+8;
            page.gray[at]=0; page.labels[at]=OmrMeasurePostProcessor.SYMBOL;
        }
        assertFalse(page.owns(crop));
    }

    @Test public void realMeterNumeralsStayAvailableBesideAndWithoutClefs() throws Exception {
        for(int meter:new int[]{18,34,44,68}) for(boolean withClef:new boolean[]{false,true}) {
            var page=new Page();
            if(withClef) page.glyph('',X,Y-2*GAP,4*GAP,OmrMeasurePostProcessor.CLEF_OR_KEY);
            int start=withClef ? page.right+GAP : X;
            page.glyph((char)(0xe080+meter/10),start,Y-2*GAP+2,1.8f*GAP,OmrMeasurePostProcessor.SYMBOL);
            page.glyph((char)(0xe080+meter%10),start,Y+2,1.8f*GAP,OmrMeasurePostProcessor.SYMBOL);
            var crop=page.crop(start-3,start+3*GAP);
            assertNull("True meter "+meter,PrintedCClef.meterCropBody(page.gray,W,H,crop));
            assertFalse("True meter "+meter,page.owns(crop));
        }
    }
}
