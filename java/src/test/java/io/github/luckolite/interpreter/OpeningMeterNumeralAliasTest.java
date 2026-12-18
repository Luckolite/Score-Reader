// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class OpeningMeterNumeralAliasTest {
    private static final int WIDTH = 1120;
    private static final int HEIGHT = 360;
    private static final MeasureRegion OPENING =
            new MeasureRegion(331f / WIDTH, 1093f / WIDTH, 199.4f / HEIGHT, 330.6f / HEIGHT);
    private static final List<MeasureRegion> REGIONS =
            List.of(new MeasureRegion(.12f, .92f, .08f, .38f), OPENING);
    private static final ScoreNoteEvent ALIAS = head(367, 247, 0, 1, 0);
    private static final ScoreNoteEvent ATTACK = head(412, 232, 1, 0, -1);
    private static final List<ScoreNoteEvent> OWNERS = List.of(ALIAS, ATTACK);

    @Test
    public void carriesThePrintedFourFromItsNumeratorToTheOpeningBar() {
        var raster = new Page();
        var verified = raster.capture(raster.gray, OWNERS);
        assertEquals(List.of(ATTACK), verified.notes());
        assertEquals(List.of(new ScoreMeterChange(1, 4, 4)), verified.inlineMeters());
    }

    @Test
    public void needsBothPlaneReadingsAndAnUnstemmedOwner() {
        var raster = new Page();
        var partial = raster.gray.clone();
        paint(partial, 350, 378, 268, 295, 255);
        assertEquals(OWNERS, raster.capture(partial, OWNERS).notes());
        assertEquals(List.of(), raster.capture(partial, OWNERS).inlineMeters());
        var stemmed = List.of(ALIAS.withStemDirection(-1), ATTACK);
        assertEquals(stemmed, raster.capture(raster.gray, stemmed).notes());
        assertEquals(List.of(), raster.capture(raster.gray, stemmed).inlineMeters());
    }

    @Test
    public void supplementsInOrderWithoutReplacingExistingReadings() {
        var earlier = new ScoreMeterChange(0, 3, 8);
        var retained = new ScoreMeterChange(1, 6, 8);
        var later = new ScoreMeterChange(2, 2, 4);
        var proof = new MeterNumeralWholeNoteAlias.Capture(List.of(), List.of(
                later, new ScoreMeterChange(1, 4, 4), earlier, later));
        assertEquals(List.of(earlier, retained, later), proof.supplement(List.of(retained)));
    }

    private static final class Page {
        final byte[] gray = new byte[WIDTH * HEIGHT];
        final byte[] labels = new byte[gray.length];

        Page() {
            Arrays.fill(gray, (byte) 255);
            for (int y : new int[] {231, 247, 263, 279, 296})
                paint(gray, 225, 1100, y, y, 0);
            for (int offset : new int[] {0, 32}) {
                paint(gray, 366, 370, 237 + offset, 254 + offset, 0);
                paint(gray, 355, 372, 248 + offset, 250 + offset, 0);
                for (int y = 237; y <= 247; y++)
                    paint(gray, 365 - (y - 237), 367 - (y - 237), y + offset, y + offset, 0);
            }
            paint(labels, 358, 372, 242, 253, OmrMeasurePostProcessor.NOTEHEAD);
        }

        MeterNumeralWholeNoteAlias.Capture capture(byte[] source, List<ScoreNoteEvent> notes) {
            return MeterNumeralWholeNoteAlias.capture(notes, REGIONS, labels, gray, source,
                    WIDTH, HEIGHT, (plane, w, h, crop) -> crop.left() <= 355 && crop.right() > 373
                            && crop.top() < 235 && crop.bottom() > 287
                            && plane[239 * w + 368] == 0 && plane[271 * w + 368] == 0 ? "4/4" : "", null);
        }
    }

    private static ScoreNoteEvent head(int x, int y, int beams, int duration, int stem) {
        return new ScoreNoteEvent(1, (x - 331f) / (1093 - 331), 6, 0, 1, y / (float) HEIGHT,
                false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, duration,
                1, 0, 0, ScoreNoteEvent.CLEF_TREBLE, false, 0, false, 0, 0, 1, stem);
    }

    private static void paint(byte[] plane, int left, int right, int top, int bottom, int value) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(plane, y * WIDTH + left, y * WIDTH + right + 1, (byte) value);
    }
}
