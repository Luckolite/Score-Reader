// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.awt.*;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.File;
import org.junit.Test;

/** Original generated clefs and confusing glyph controls; no score extracts. */
public class PrintedCClefTest {
    static final int W = 240, H = 240;

    private record Raster(
            byte[] gray, int left, int right, int top, int bottom, float staffBottom) {}

    @Test
    public void cueSizedTenorClefRequiresTheFollowingBarline() throws Exception {
        var cue = glyph('\ue05c', 12, 3, 0, false);
        float gap = 16, bottom = 110 + 3 * gap;
        byte[] gray = cue.gray.clone();
        for (int line = 0; line < 5; line++) {
            int y = Math.round(bottom - line * gap);
            for (int x = 10; x < W - 10; x++) gray[y * W + x] = 0;
        }
        assertEquals(ScoreNoteEvent.CLEF_UNKNOWN, PrintedCClef.detectCueBeforeBar(
                gray, W, H, cue.left, cue.right, cue.top, cue.bottom, bottom, gap));
        int bar = cue.right + Math.round(gap * .45f);
        for (int y = Math.round(bottom - 4 * gap); y <= bottom; y++) gray[y * W + bar] = 0;
        assertEquals(ScoreNoteEvent.CLEF_TENOR, PrintedCClef.detectCueBeforeBar(
                gray, W, H, cue.left, cue.right, cue.top, cue.bottom, bottom, gap));
    }

    @Test
    public void closingRestAliasRequiresTheProvenFollowingClef() throws Exception {
        var cue = glyph('\ue05c', 12, 3, 0, false);
        float gap = 16, bottom = 110 + 3 * gap;
        int offset = 90;
        byte[] gray = new byte[W * H];
        java.util.Arrays.fill(gray, (byte) 255);
        for (int y = cue.top; y <= cue.bottom; y++)
            for (int x = cue.left; x <= cue.right; x++)
                gray[y * W + x + offset] = cue.gray[y * W + x];
        for (int line = 0; line < 5; line++) {
            int y = Math.round(bottom - line * gap);
            for (int x = 10; x < W - 10; x++) gray[y * W + x] = 0;
        }
        int bar = cue.right + offset + Math.round(gap * .45f);
        for (int y = Math.round(bottom - 4 * gap); y <= bottom; y++) gray[y * W + bar] = 0;
        float restX = (cue.left + cue.right) * .5f + offset;
        var rest = new ScoreRestEvent(0, (restX - 10) / (bar - 10), 110f / H, 48f / H, 0, 1, 1);
        var measures = java.util.List.of(new MeasureRegion(10f / W, (float) bar / W, .3f, .8f),
                new MeasureRegion((bar + 1f) / W, 230f / W, .3f, .8f));
        var staff = new OmrScoreInterpreter.Staff(bottom - 4 * gap, bottom, gap);
        var prior = new ScoreNoteEvent(0, .3f, 0, 0, 1, .5f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withClef(ScoreNoteEvent.CLEF_BASS);
        var following = new ScoreNoteEvent(1, .3f, 0, 0, 1, .5f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withClef(ScoreNoteEvent.CLEF_TENOR);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("inlineCueClefOwnsClosingRest",
                ScoreRestEvent.class, java.util.List.class, java.util.List.class, java.util.List.class,
                byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        assertTrue((Boolean) method.invoke(null, rest, measures, java.util.List.of(staff),
                java.util.List.of(prior, following), gray, gray, W, H));
        assertFalse((Boolean) method.invoke(null, rest, measures, java.util.List.of(staff),
                java.util.List.of(prior, following.withClef(ScoreNoteEvent.CLEF_BASS)), gray, gray, W, H));
    }

    private Raster glyph(char code, float gap, int cLine, float phase, boolean rules)
            throws Exception {
        Font font =
                Font.createFont(Font.TRUETYPE_FONT, new File("java/assets/Bravura.otf"))
                        .deriveFont(100f);
        var shape =
                font.createGlyphVector(new FontRenderContext(null, true, true), new char[] {code})
                        .getOutline();
        var box = shape.getBounds2D();
        double scale = 4 * gap / box.getHeight();
        float x = 45 + phase, center = 110 + phase, top = center - 2 * gap;
        var tx = new AffineTransform();
        tx.translate(x - box.getMinX() * scale, top - box.getMinY() * scale);
        tx.scale(scale, scale);
        var image = new BufferedImage(W, H, BufferedImage.TYPE_BYTE_GRAY);
        var g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, W, H);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Color.BLACK);
        g.fill(tx.createTransformedShape(shape));
        float bottom = center + cLine * gap;
        if (rules)
            for (int line = 0; line < 5; line++)
                g.drawLine(
                        12,
                        Math.round(bottom - line * gap),
                        W - 12,
                        Math.round(bottom - line * gap));
        g.dispose();
        byte[] gray = new byte[W * H];
        for (int yy = 0; yy < H; yy++)
            for (int xx = 0; xx < W; xx++)
                gray[yy * W + xx] = (byte) image.getRaster().getSample(xx, yy, 0);
        return new Raster(
                gray,
                Math.round(x),
                Math.round(x + (float) (box.getWidth() * scale)),
                Math.round(top),
                Math.round(top + 4 * gap),
                bottom);
    }

    private int detect(Raster r, float gap) {
        return PrintedCClef.detect(
                r.gray, W, H, r.left, r.right, r.top, r.bottom, r.staffBottom, gap);
    }

    @Test
    public void movableClefsFollowTheRemainingPrintedLines() throws Exception {
        for (float gap : new float[] {8, 12, 17, 23})
            for (float phase : new float[] {0, .5f})
                for (boolean rules : new boolean[] {false, true})
                    for (int line : new int[]{0, 1, 4})
                        assertEquals(rules ? 28 - 2 * line : -1, detect(glyph('\ue05c', gap, line, phase, rules), gap));
    }

    @Test
    public void altoAndTenorFollowThePrintedCLine() throws Exception {
        for (float gap : new float[] {8, 12, 17, 23})
            for (float phase : new float[] {0, .5f})
                for (boolean rules : new boolean[] {false, true}) {
                    assertEquals(
                            "alto " + gap + "/" + phase + "/" + rules,
                            ScoreNoteEvent.CLEF_ALTO,
                            detect(glyph('\ue05c', gap, 2, phase, rules), gap));
                    assertEquals(
                            "tenor " + gap + "/" + phase + "/" + rules,
                            ScoreNoteEvent.CLEF_TENOR,
                            detect(glyph('\ue05c', gap, 3, phase, rules), gap));
                }
    }

    @Test
    public void rejectsAccidentalsGClefsFClefsAndRests() throws Exception {
        for (char code : new char[] {'\ue050', '\ue062', '\ue260', '\ue261', '\ue262', '\ue4e5'})
            for (float gap : new float[] {8, 17, 23})
                assertEquals(
                        Integer.toHexString(code),
                        ScoreNoteEvent.CLEF_UNKNOWN,
                        detect(glyph(code, gap, 2, 0, true), gap));
    }

    @Test
    public void aPrintedCClefOwnsOnlyItsOrderedOpeningFlats() throws Exception {
        float gap = 14;
        var clef = glyph('\ue05c', gap, 2, 0, true);
        String owner = OmrScoreInterpreter.class.getName();
        Class<?> component = Class.forName(owner + "$Component");
        Class<?> candidate = Class.forName(owner + "$AccidentalCandidate");
        Class<?> staffType = Class.forName(owner + "$Staff");
        var makeComponent = component.getDeclaredConstructors()[0];
        var makeCandidate = candidate.getDeclaredConstructors()[0];
        var makeStaff = staffType.getDeclaredConstructors()[0];
        makeComponent.setAccessible(true);
        makeCandidate.setAccessible(true);
        makeStaff.setAccessible(true);
        Object staff = makeStaff.newInstance(clef.staffBottom - 4 * gap, clef.staffBottom, gap);
        var detect = OmrScoreInterpreter.class.getDeclaredMethod("openingHeaderFlats",
                byte[].class, byte[].class, byte[].class, int.class, int.class,
                java.util.List.class, java.util.List.class, staffType, float.class);
        detect.setAccessible(true);
        byte label = OmrMeasurePostProcessor.CLEF_OR_KEY;
        Object c = makeComponent.newInstance(500, clef.left, clef.right, clef.top, clef.bottom,
                (clef.left + clef.right) * .5f, (clef.top + clef.bottom) * .5f);
        Font font = Font.createFont(Font.TRUETYPE_FONT, new File("java/assets/Bravura.otf"))
                .deriveFont(gap * 4);
        var flat = font.createGlyphVector(new FontRenderContext(null, true, true),
                new char[] {'\ue260'}).getOutline();
        for (boolean ordered : new boolean[] {true, false}) {
            var candidates = new java.util.ArrayList<>();
            candidates.add(makeCandidate.newInstance(c, label));
            byte[] labels = new byte[W * H], gray = clef.gray.clone();
            var image = new BufferedImage(W, H, BufferedImage.TYPE_BYTE_GRAY);
            var painter = image.createGraphics();
            painter.setColor(Color.WHITE);
            painter.fillRect(0, 0, W, H);
            painter.setColor(Color.BLACK);
            for (int i = 0; i < 3; i++) {
                int step = i == 0 ? 3 : i == 1 ? 6 : ordered ? 2 : 4;
                float x = clef.right + 14 + i * 17, y = clef.staffBottom - step * gap / 2;
                var placed = AffineTransform.getTranslateInstance(x, y).createTransformedShape(flat);
                painter.fill(placed);
                Rectangle box = placed.getBounds();
                int area = 0;
                for (int yy = box.y; yy < box.y + box.height; yy++)
                    for (int xx = box.x; xx < box.x + box.width; xx++)
                        if (image.getRaster().getSample(xx, yy, 0) == 0) {
                            labels[yy * W + xx] = label;
                            gray[yy * W + xx] = 0;
                            area++;
                        }
                Object f = makeComponent.newInstance(area, box.x, box.x + box.width - 1,
                        box.y, box.y + box.height - 1, x + box.width * .5f, y);
                candidates.add(makeCandidate.newInstance(f, label));
            }
            painter.dispose();
            var run = (java.util.List<?>) detect.invoke(null, labels, gray, gray.clone(), W, H,
                    candidates, java.util.List.of(), staff, 176f);
            assertEquals(ordered ? candidates.subList(1, 4) : java.util.List.of(), run);
        }
    }

    @Test
    public void fragmentedLabelsCanUseTheCompleteRawClef() throws Exception {
        float gap = 17;
        var full = glyph('\ue05c', gap, 2, 0, true);
        int fragmentBottom = Math.round(full.staffBottom - 1.25f * gap);
        assertEquals(ScoreNoteEvent.CLEF_ALTO, PrintedCClef.detect(
                full.gray, W, H, full.left + 8, full.right, full.top, fragmentBottom, full.staffBottom, gap));
    }

    @Test
    public void pitchedNotesUseTheCClefAtItsTrackedColumn() throws Exception {
        float gap = 17;
        var full = glyph('\ue05c', gap, 2, 0, true);
        float pooledBottom = full.staffBottom - gap;
        assertEquals(ScoreNoteEvent.CLEF_UNKNOWN, PrintedCClef.detect(
                full.gray, W, H, full.left, full.right, full.top, full.bottom, pooledBottom, gap));

        String owner = OmrScoreInterpreter.class.getName();
        Class<?> staffType = Class.forName(owner + "$Staff");
        var staffFactory = staffType.getDeclaredConstructors()[0];
        staffFactory.setAccessible(true);
        Object staff = staffFactory.newInstance(pooledBottom - 4 * gap, pooledBottom, gap);
        var track = staffType.getDeclaredField("pitchTrack");
        track.setAccessible(true);
        track.set(staff, StaffPitchTrack.fromVerifiedSamples(java.util.List.of(
                new float[] {0, full.staffBottom, gap}, new float[] {W - 1, full.staffBottom, gap})));

        Class<?> component = Class.forName(owner + "$Component");
        var components = component.getDeclaredConstructors()[0];
        components.setAccessible(true);
        Object clef = components.newInstance(700, full.left, full.right, full.top, full.bottom,
                (full.left + full.right) * .5f, (full.top + full.bottom) * .5f);
        Object head = components.newInstance(120, 165, 178, 108, 122, 171f, 115f);
        var notes = Class.forName(owner + "$DetectedNote");
        var noteFactory = notes.getDeclaredConstructors()[0];
        noteFactory.setAccessible(true);
        var note = noteFactory.newInstance(new ScoreNoteEvent(0, .6f, 4, 0, 1, 115f / H, false), head, gap);
        var apply = OmrScoreInterpreter.class.getDeclaredMethod("applyPrintedClefs",
                java.util.List.class, java.util.List.class, java.util.List.class,
                byte[].class, byte[].class, int.class, int.class);
        apply.setAccessible(true);
        var result = (java.util.List<?>) apply.invoke(null, java.util.List.of(note),
                java.util.List.of(staff), java.util.List.of(clef), new byte[W * H], full.gray, W, H);
        var event = notes.getDeclaredMethod("event");
        event.setAccessible(true);
        assertEquals(ScoreNoteEvent.CLEF_ALTO,
                ((ScoreNoteEvent) event.invoke(result.get(0))).clefBottomDiatonic());
    }

    private Raster squeezed(Raster original, float scale) {
        byte[] gray = original.gray.clone();
        int tightWidth = Math.round((original.right - original.left + 1) * scale);
        for (int y = 0; y < H; y++) {
            int row = y * W;
            for (int x = original.left; x <= original.right; x++) {
                int offset = x - original.left;
                int from = offset < tightWidth
                        ? Math.min(original.right, original.left + Math.round(offset / scale))
                        : original.right + 4;
                gray[row + x] = original.gray[row + from];
            }
        }
        return new Raster(gray, original.left, original.left + tightWidth - 1,
                original.top, original.bottom, original.staffBottom);
    }

    @Test
    public void compressedCClefRetainsItsPrintedLine() throws Exception {
        float gap = 17;
        var narrow = squeezed(glyph('\ue05c', gap, 2, 0, true), .70f);
        assertEquals(ScoreNoteEvent.CLEF_UNKNOWN, detect(narrow, gap));
        assertEquals(ScoreNoteEvent.CLEF_ALTO, PrintedCClef.detectCompressed(narrow.gray, W, H,
                narrow.left, narrow.right, narrow.top, narrow.bottom, narrow.staffBottom, gap));
    }

    @Test
    public void compressedProofRequiresTheFiveLocalRules() throws Exception {
        float gap = 17;
        var narrow = squeezed(glyph('\ue05c', gap, 2, 0, false), .70f);
        assertEquals(ScoreNoteEvent.CLEF_UNKNOWN, PrintedCClef.detectCompressed(narrow.gray, W, H,
                narrow.left, narrow.right, narrow.top, narrow.bottom, narrow.staffBottom, gap));
    }

    @Test
    public void cClefSemanticsSurviveCopies() {
        var note = new ScoreNoteEvent(0, .25f, 4, 2, 4, .5f, false);
        assertEquals(28, note.withClef(ScoreNoteEvent.CLEF_ALTO).diatonicPitchIdentity());
        assertEquals(
                28,
                new ScoreNoteEvent(0, .25f, 6, 2, 4, .5f, false)
                        .withClef(ScoreNoteEvent.CLEF_TENOR)
                        .diatonicPitchIdentity());
        assertEquals(ScoreNoteEvent.CLEF_CHORAL_TREBLE,
                note.withClef(23).clefBottomDiatonic());
        assertEquals(ScoreNoteEvent.CLEF_UNKNOWN, note.withClef(99).clefBottomDiatonic());
    }

    @Test
    public void blurredBowlsRequireTheAltoLineAndACompleteSpine() throws Exception {
        float gap = 17;
        for (char sign : new char[] {0xe05c, 0xe050, 0xe062}) {
            for (int line = 2; line <= (sign == 0xe05c ? 3 : 2); line++) {
                var r = glyph(sign, gap, line, 0, true);
                var gray = r.gray.clone();
                for (int y = 2; y < H - 2; y++)
                    for (int x = 2; x < W - 2; x++) {
                        int total = 0;
                        for (int j = -2; j <= 2; j++)
                            for (int i = -2; i <= 2; i++)
                                total += r.gray[(y + j) * W + x + i] & 255;
                        gray[y * W + x] = (byte) (total / 25);
                    }
                int left = Math.round(r.right - gap * 2.65f);
                assertEquals(sign == 0xe05c && line == 2,
                        PrintedCClef.softAlto(gray, W, H, left, r.right, r.staffBottom, gap));
                for (int y = r.top; y <= r.bottom; y++)
                    java.util.Arrays.fill(gray, y * W + r.left - 3, y * W + r.left + 8, (byte) 255);
                assertFalse(PrintedCClef.softAlto(gray, W, H, left, r.right, r.staffBottom, gap));
            }
        }
    }


    @Test public void separatedHeaderPiecesRetainTheCLineAndNeedBothViews() throws Exception {
        for (float gap : new float[] {17, 23}) for (int line : new int[] {2, 3}) {
            var r = glyph('\ue05c', gap, line, 0, true);
            var body = PrintedCClef.openingBody(r.gray, r.gray.clone(), W, H,
                    r.staffBottom, gap, r.right + 3 * gap);
            assertNotNull(gap + " line " + line, body);
            assertEquals(ScoreNoteEvent.CLEF_SOPRANO - 2 * line, body.clef());
            assertTrue(Math.abs(body.left() - r.left) < .2f * gap);
            // An apparent note can begin on the clef spine itself.
            assertEquals(body, PrintedCClef.openingBody(r.gray, r.gray.clone(), W, H,
                    r.staffBottom, gap, body.left()));
            assertNull(PrintedCClef.openingBody(r.gray, r.gray, W, H,
                    r.staffBottom, gap, body.left() - gap));
            byte[] broken = r.gray.clone();
            for (int y = r.top; y <= r.bottom; y++)
                java.util.Arrays.fill(broken, y * W + r.left, y * W + r.left + (int) gap, (byte) 255);
            assertNull(PrintedCClef.openingBody(r.gray, broken, W, H,
                    r.staffBottom, gap, r.right + 3 * gap));
        }
        for (char code : new char[] {'\ue050', '\ue062', '\ue260', '\ue261', '\ue262', '\ue4e5'}) {
            var r = glyph(code, 23, 2, 0, true);
            assertNull(PrintedCClef.openingBody(r.gray, r.gray, W, H, r.staffBottom, 23, r.right + 65));
        }
    }
    @Test public void pairedOpeningRequiresTheSameCompleteGlyphInBothPlanes() throws Exception {
        for (float gap : new float[]{17, 23}) {
            var alto = glyph('\ue05c', gap, 2, 0, true);
            float first = alto.right + 2 * gap;
            assertEquals(ScoreNoteEvent.CLEF_ALTO, PrintedCClef.pairedOpening(alto.gray, alto.gray.clone(), W, H,
                    alto.staffBottom, gap, first));
            var tenor = glyph('\ue05c', gap, 3, 0, true);
            assertEquals(ScoreNoteEvent.CLEF_TENOR, PrintedCClef.pairedOpening(tenor.gray, tenor.gray.clone(), W, H,
                    tenor.staffBottom, gap, first));
            byte[] clipped = alto.gray.clone();
            for (int y = 0; y < H; y++)
                java.util.Arrays.fill(clipped, y * W, y * W + alto.left + (int) gap, (byte)255);
            assertEquals(ScoreNoteEvent.CLEF_UNKNOWN, PrintedCClef.pairedOpening(alto.gray, clipped, W, H,
                    alto.staffBottom, gap, first));
            assertEquals(ScoreNoteEvent.CLEF_UNKNOWN, PrintedCClef.pairedOpening(clipped, alto.gray, W, H,
                    alto.staffBottom, gap, first));
        }
        for (char code : new char[]{'\ue050', '\ue062', '\ue260', '\ue261', '\ue262', '\ue4e5'}) {
            var other = glyph(code, 23, 2, 0, true);
            assertEquals(ScoreNoteEvent.CLEF_UNKNOWN, PrintedCClef.pairedOpening(other.gray, other.gray, W, H,
                    other.staffBottom, 23, other.right + 46));
        }
    }

    private static byte[] trimmed(Raster r, int cut) {
        byte[] paper = new byte[W * 3 * H];
        java.util.Arrays.fill(paper, (byte) 255);
        for (int row = 0; row < H; row++)
            System.arraycopy(r.gray, row * W + cut, paper, row * W * 3 + cut + 40, W - cut);
        return paper;
    }

    @Test public void croppedCNeedsContinuousInnerSpineAndNoRulesToLeft() throws Exception {
        for (int line : new int[]{2, 3}) for (int gap : new int[]{17, 23}) {
            var r = glyph('\ue05c', gap, line, 0, true);
            var paper = trimmed(r, r.left + Math.round(gap * .65f));
            float note = r.right + 40 + 2 * gap;
            var body = PrintedCClef.clippedOpening(paper, paper.clone(), 3 * W, H, r.staffBottom, gap, note);
            assertNotNull("line " + line + " gap " + gap, body);
            assertEquals(line == 2 ? ScoreNoteEvent.CLEF_ALTO : ScoreNoteEvent.CLEF_TENOR, body.clef());
            byte[] lost = trimmed(r, r.left + gap);
            assertNull(PrintedCClef.clippedOpening(paper, lost, 3 * W, H, r.staffBottom, gap, note));
            assertNull(PrintedCClef.clippedOpening(lost, paper, 3 * W, H, r.staffBottom, gap, note));
            byte[] interior = trimmed(r, 0);
            assertNull(PrintedCClef.clippedOpening(interior, interior, 3 * W, H, r.staffBottom, gap, note));
        }
    }

    @Test public void clippingAnotherGlyphDoesNotProveAClef() throws Exception {
        for (char code : new char[]{'\ue050', '\ue062', '\ue260', '\ue261', '\ue262', '\ue4e5'}) {
            var r = glyph(code, 23, 2, 0, true);
            for (int cut = 0; cut <= 23; cut++) {
                var paper = trimmed(r, r.left + cut);
                assertNull(PrintedCClef.clippedOpening(paper, paper.clone(), 3 * W, H,
                        r.staffBottom, 23, r.right + 86));
            }
        }
    }
}
