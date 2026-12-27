// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original sheared oval engraving, ruled staves and a shared downstem. */
public class DottedHollowChordRecoveryTest {
    private static final int W = 520, H = 360, GAP = 20, X = 226;
    private static final int[] BODIES = {210, 250, 270};
    private static final List<MeasureRegion> MEASURES = List.of(
            new MeasureRegion(186f / W, 430f / W, 45f / H, 333f / H));

    private static byte[] page(byte[] labels, boolean filled, boolean lastDot) {
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int top : new int[] {70, 200})
            for (int line = 0; line < 5; line++)
                for (int x = 31; x <= 472; x++)
                    ink(labels, gray, x, top + line * GAP, 4);
        for (int y = BODIES[0]; y <= 325; y++)
            for (int x = X - 14; x <= X - 12; x++)
                ink(labels, gray, x, y, 1);
        for (int i = 0; i < BODIES.length; i++) {
            int y = BODIES[i];
            for (int dy = -17; dy <= 17; dy++)
                for (int dx = -17; dx <= 17; dx++) {
                    double u = dx / 14.4, v = (dy + .48 * dx) / 9.8;
                    double rad = u * u + v * v;
                    if (rad <= 1.05 && (filled || rad >= .45))
                        ink(labels, gray, X + dx, y + dy, 5);
                }
            if (i != BODIES.length - 1 || lastDot)
                for (int dy = -5; dy <= 5; dy++)
                    for (int dx = -5; dx <= 5; dx++)
                        if (dx * dx + dy * dy <= 25)
                            ink(labels, gray, X + 30 + dx, y + dy, 5);
        }
        return gray;
    }

    private static void ink(byte[] labels, byte[] gray, int x, int y, int kind) {
        gray[y * W + x] = 0;
        if (labels != null) labels[y * W + x] = (byte) kind;
    }

    private static List<ScoreNoteEvent> dottedBassHalves(boolean filled, boolean missingSourceDot) {
        var labels = new byte[W * H];
        var gray = page(labels, filled, true);
        var source = missingSourceDot ? page(null, filled, false) : gray.clone();
        var score = OmrScoreInterpreter.analyzePage(labels, gray, W, H, MEASURES, source, List.of()).score();
        return score.notes().stream()
                .filter(n -> n.staffIndex() == 1 && n.augmentationDots() == 1
                        && n.unbeamedDurationBeats() == 2f).toList();
    }

    @Test
    public void readsThreeIndependentHollowBodiesOnOneStem() {
        var notes = dottedBassHalves(false, false);
        assertEquals(List.of(1, 3, 7), notes.stream().map(ScoreNoteEvent::staffStep).sorted().toList());
        assertTrue(notes.stream().allMatch(n -> n.stemDirection() == -1));
    }

    @Test
    public void filledBodiesCannotBorrowDottedHalfRhythm() {
        assertTrue(dottedBassHalves(true, false).isEmpty());
    }

    @Test
    public void oneSourceDotCannotBeInvented() {
        assertTrue(dottedBassHalves(false, true).isEmpty());
    }
    private static List<ScoreNoteEvent> fragmentedPair(int gap, int direction, int mask) {
        return fragmentedPair(gap, direction, mask, 0);
    }

    private static List<ScoreNoteEvent> fragmentedPair(int gap, int direction, int mask, int style) {
        int width = 20 * gap, height = 16 * gap, x = 8 * gap, line = (direction < 0 ? 10 : 6) * gap;
        if (style == 2) line += direction * gap / 2;
        int shift = style == 2 ? gap / 2 : 0;
        byte[] labels = new byte[width * height], gray = new byte[labels.length];
        Arrays.fill(gray, (byte) 250);
        for (int row = 6 * gap; row <= 10 * gap; row += gap)
            for (int col = gap; col < width - gap; col++) {
                labels[row * width + col] = OmrMeasurePostProcessor.STAFF;
                gray[row * width + col] = 0;
            }
        int dx = Math.round(.6f * gap);
        for (int i = -gap; i <= gap; i++)
            for (int j = -dx; j <= dx; j++) {
                int at = (line + i + Integer.signum(i) * shift) * width + x + j;
                double u = j / (.64 * gap), v = (i - Math.copySign(gap * .5, i) + j * .45) / (.43 * gap);
                if (u * u + v * v < 1 && u * u + v * v > .38) gray[at] = 0;
                if (style == 1 && (Math.abs(j) > gap * .55 || Math.abs(i) > gap * .60 && Math.abs(i) < gap * .78)) continue;
                if (style == 2 && i == 0) continue;
                labels[at] = Math.abs(i) >= gap * .78 && Math.abs(j) < gap * .26
                        ? OmrMeasurePostProcessor.NOTEHEAD : OmrMeasurePostProcessor.SYMBOL;
            }
        if (mask != 1)
            for (int i = -shift; i < 4 * gap; i++)
                for (int j = 0; j < 2; j++) {
                    int at = (line + direction * i) * width + x - direction * (dx - j);
                    gray[at] = 0;
                    if (mask != 3) labels[at] = OmrMeasurePostProcessor.STEM_OR_REST;
                }
        byte[] raw = gray.clone();
        if (mask == 2)
            for (int i = 0; i < gap; i++)
                Arrays.fill(raw, (line + i + shift) * width + x - dx, (line + i + shift) * width + x + dx, (byte) 0);
        return OmrScoreInterpreter.analyze(labels, gray, width, height,
                List.of(new MeasureRegion(.05f, .95f, .20f, .86f)), raw).notes();
    }

    @Test public void fragmentedSymbolRequiresTwoOpenCountersAndACommonShaft() {
        for (int gap : new int[] {16, 20, 24, 30}) {
            for (int direction : new int[] {-1, 1}) {
                var notes = fragmentedPair(gap, direction, 0);
                assertEquals(2, notes.size());
                int center = direction < 0 ? 0 : 8;
                assertEquals(List.of(center - 1, center + 1),
                        notes.stream().map(ScoreNoteEvent::staffStep).sorted().toList());
                for (var note : notes) assertEquals(2, note.unbeamedDurationBeats(), 0);
                assertEquals(0, fragmentedPair(gap, direction, 1).size()); // No shaft.
                assertEquals(0, fragmentedPair(gap, direction, 2).size()); // Filled in original.
                assertEquals(0, fragmentedPair(gap, direction, 3).size()); // Unlabelled stroke.
            }
        }
    }

    @Test public void trimmedMaskAndSeparatedMasksStillNeedBothOpenHeadsAndALabelledStem() {
        for (int style : new int[] {1, 2})
            for (int direction : new int[] {-1, 1}) {
                var notes = fragmentedPair(28, direction, 0, style);
                int center = (direction < 0 ? 0 : 8) + (style == 2 ? -direction : 0);
                assertEquals("style " + style + " direction " + direction, List.of(center - style, center + style),
                        notes.stream().map(ScoreNoteEvent::staffStep).sorted().toList());
                for (var note : notes) assertEquals(2, note.unbeamedDurationBeats(), 0);
                for (int mask = 1; mask <= 3; mask++)
                    assertTrue(fragmentedPair(28, direction, mask, style).isEmpty());
            }
    }
}
