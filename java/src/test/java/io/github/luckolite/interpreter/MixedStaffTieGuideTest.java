// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MixedStaffTieGuideTest {
    private static final int W = 800, H = 820, GAP = 16;

    @Test public void keepsThePrintedTieOnTheUpperPianoWhenTheSingerEnters() throws Exception {
        check(true, true, true);
    }

    @Test public void returningArcsWithoutBracesDoNotProveTheHand() throws Exception {
        check(false, true, false);
    }

    @Test public void theBraceCannotReplaceTheMissingIncomingArc() throws Exception {
        check(true, false, false);
    }

    private static void check(boolean braces, boolean incoming, boolean expected) throws Exception {
        var labels = new byte[W * H];
        var source = new byte[W * H];
        Arrays.fill(source, (byte) 255);
        int[] tops = {60, 200, 365, 500, 645};
        for (int i = 0; i < tops.length; i++) {
            int top = tops[i];
            for (int l = 0; l < 5; l++)
                for (int x = 80; x <= 775; x++) ink(labels, source, x, top + l * GAP, 4);
            clef(labels, source, top, i == 1 || i == 4);
        }
        for (int x : new int[]{80, 775}) {
            for (int y = 60; y <= 264; y++) ink(labels, source, x, y, 5);
            for (int y = 365; y <= 709; y++) ink(labels, source, x, y, 5);
        }
        if (braces) {
            brace(labels, source, 60, 264);
            brace(labels, source, 500, 709);
        }
        arc(labels, source, 662, 750, 156);
        if (incoming) arc(labels, source, 180, 212, 596);
        head(labels, source, 650, 156);
        head(labels, source, 224, 596);

        var origins = new SelectedMeasureOrigins();
        var geometry = NativeDecoderStages.geometry(labels, source, source, W, H, origins, null);
        var frames = origins.mixedStaffFrames(geometry.measures(), geometry.labels());
        assertEquals(2, geometry.measures().size());
        assertEquals(5, frames.size());
        assertTrue(origins.mixedStaffFrames(geometry.measures(), geometry.labels().clone()).isEmpty());
        var decoded = OmrScoreInterpreter.analyzePage(geometry.labels(), source, W, H, geometry.measures(),
                source, List.of(), null, geometry.sourceTracks(), frames);
        assertEquals(braces ? 2 : 0, decoded.tieBraces().size());
        var notes = ScoreTiePitchGuard.apply(decoded.score().notes(), List.of(new ScoreKeyChange(0, 0)),
                MixedStaffBrace.retain(decoded.tieBraces(), geometry.measures()));
        assertEquals(2, notes.size());
        assertEquals(0, notes.get(0).staffIndex());
        assertEquals(1, notes.get(1).staffIndex());
        assertFalse(notes.get(0).tiedFromPrevious());
        assertEquals(expected, notes.get(1).tiedFromPrevious());
        if (braces && incoming) {
            checkUniformPage(labels, source, 0, 320, 2, 12);
            checkUniformPage(labels, source, 310, H, 3, 3);
        }
    }

    private static void checkUniformPage(byte[] labels, byte[] source, int top, int bottom,
            int staffCount, int shoulder) {
        int height = bottom - top;
        var pageLabels = Arrays.copyOfRange(labels, top * W, bottom * W);
        var pageSource = Arrays.copyOfRange(source, top * W, bottom * W);
        var origins = new SelectedMeasureOrigins();
        var geometry = NativeDecoderStages.geometry(pageLabels, pageSource, pageSource, W, height, origins, null);
        assertTrue(origins.mixedStaffFrames(geometry.measures(), geometry.labels()).isEmpty());
        var decoded = OmrScoreInterpreter.analyzePage(geometry.labels(), pageSource, W, height, geometry.measures(),
                pageSource, List.of(), null, geometry.sourceTracks(), List.of());
        assertTrue(decoded.score().notes().stream().anyMatch(n -> (n.boundaryTies() & shoulder) != 0));
        var proved = MixedStaffBrace.pageProof(decoded.tieBraces(), decoded.score().notes(), origins,
                geometry.measures(), geometry.labels(), decoded::physicalStaffs, pageSource, pageSource, W, height);
        assertEquals(List.of(staffCount), proved.stream().map(MixedStaffBrace.SystemPair::staffCount).toList());
        var unbroken = decoded.score().notes().stream().map(note -> note.withBoundaryTies(0)).toList();
        assertFalse(MixedStaffBrace.hasPageEdgeShoulder(unbroken, geometry.measures().size()));
        var notation = MixedStaffBrace.pageProof(List.of(), unbroken, origins, geometry.measures(),
                geometry.labels(), decoded::physicalStaffs, pageSource, pageSource, W, height);
        assertEquals(staffCount == 3 ? proved : List.of(), notation);
        assertEquals(List.of(), MixedStaffBrace.pageProof(List.of(), unbroken, origins, geometry.measures(),
                geometry.labels().clone(), decoded::physicalStaffs, pageSource, pageSource, W, height));
    }

    private static Path fontPath() {
        return List.of("java/assets/Bravura.otf", "Score-Reader/java/assets/Bravura.otf",
                "app/src/main/assets/engraving/Bravura.otf", "src/main/assets/engraving/Bravura.otf",
                "Music-Sheets/app/src/main/assets/engraving/Bravura.otf").stream().map(Path::of)
                .filter(Files::isRegularFile).findFirst().orElseThrow();
    }

    private static void head(byte[] labels, byte[] source, int x, int y) {
        for (int ledger : new int[] {y - 16, y})
            for (int dx = -12; dx <= 12; dx++) source[ledger * W + x + dx] = 0;
        for (int dy = -5; dy <= 5; dy++) {
            for (int dx = -7; dx <= 7; dx++) {
                if (dx * dx / 49.0 + dy * dy / 25.0 <= 1) ink(labels, source, x + dx, y + dy, 2);
            }
        }
        for (int py = y - 45; py < y; py++) ink(labels, source, x + 7, py, 1);
    }

    private static void clef(byte[] labels, byte[] source, int top, boolean bass) throws Exception {
        var image = new java.awt.image.BufferedImage(W, H, java.awt.image.BufferedImage.TYPE_BYTE_GRAY);
        try (var input = java.nio.file.Files.newInputStream(fontPath())) {
            var ink = image.createGraphics();
            ink.setColor(java.awt.Color.WHITE);
            ink.fillRect(0, 0, W, H);
            ink.setColor(java.awt.Color.BLACK);
            ink.setFont(java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT, input).deriveFont(64f));
            ink.drawString(bass ? "\uE062" : "\uE050", 96, top + (bass ? 1 : 3) * GAP);
            ink.dispose();
        }
        for (int y = Math.max(0, top - 40); y <= top + 105; y++)
            for (int x = 92; x < 160; x++)
                if (image.getRaster().getSample(x, y, 0) < 128) ink(labels, source, x, y, 3);
    }

    private static void brace(byte[] labels, byte[] source, int top, int bottom) {
        float[] rows = {0, .18f, .27f, .39f, .5f, .61f, .73f, .82f, 1};
        int[] x = {55, 51, 47, 62, 43, 62, 47, 51, 55};
        int segment = 0;
        for (int y = top; y <= bottom; y++) {
            float t = (y - top) / (float) (bottom - top);
            while (t > rows[segment + 1]) segment++;
            float q = (t - rows[segment]) / (rows[segment + 1] - rows[segment]);
            int center = Math.round(x[segment] + (x[segment + 1] - x[segment]) * q);
            for (int dx = -1; dx <= 1; dx++) ink(labels, source, center + dx, y, 5);
        }
    }

    private static void arc(byte[] labels, byte[] source, int left, int right, int centerY) {
        for (int x = left; x <= right; x++) {
            float t = (x - left) / (float) (right - left);
            int y = Math.round(centerY - (8 + 24 * t * (1 - t)));
            ink(labels, source, x, y, 5);
            ink(labels, source, x, y + 1, 5);
        }
    }

    private static void ink(byte[] labels, byte[] source, int x, int y, int label) {
        int p = y * W + x;
        source[p] = 0;
        labels[p] = (byte) label;
    }
}
