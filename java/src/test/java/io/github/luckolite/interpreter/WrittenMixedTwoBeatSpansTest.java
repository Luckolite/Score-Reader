// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class WrittenMixedTwoBeatSpansTest {
    private static final int WIDTH = 1300;
    private static final int HEIGHT = 355;
    private static final int UPPER = 55;
    private static final int LOWER = 185;
    private static final int GAP = 16;

    @Test
    public void pairedMixedRhythmsCloseThreeBars() {
        assertArrayEquals(new float[] {2, 2, 2}, writtenSpans(false, true), 0);
    }

    @Test
    public void longerVoiceAndMissingRawBeamKeepTheOriginalClock() {
        assertArrayEquals(new float[] {4, 4, 4}, writtenSpans(true, true), 0);
        assertArrayEquals(new float[] {4, 4, 4}, writtenSpans(false, false), 0);
    }

    @Test
    public void theSamePhysicalInkCannotOverrideDupleOrTripleOpeningMeter() {
        assertArrayEquals(new float[] {4, 4, 4}, writtenSpans(false, true, new ScoreMeterChange(0, 2, 2)), 0);
        assertArrayEquals(new float[] {4, 4, 4}, writtenSpans(false, true, new ScoreMeterChange(0, 3, 4)), 0);
    }

    private static float[] writtenSpans(boolean fourQuarters, boolean rawUpperBeam) {
        return writtenSpans(fourQuarters, rawUpperBeam, new ScoreMeterChange(0, 4, 4));
    }

    private static float[] writtenSpans(boolean fourQuarters, boolean rawUpperBeam, ScoreMeterChange openingMeter) {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        for (int top : new int[] {UPPER, LOWER})
            for (int line = 0; line < 5; line++)
                fill(gray, 40, 1240, top + line * GAP, top + line * GAP, (byte) 0);
        var regions = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        var beamRanges = new ArrayList<int[]>();
        for (int bar = 0; bar < 3; bar++) {
            int left = 40 + 400 * bar;
            fill(gray, left - 1, left + 1, UPPER, LOWER + 4 * GAP, (byte) 0);
            regions.add(new MeasureRegion((left + 4f) / WIDTH, (left + 396f) / WIDTH,
                    45f / HEIGHT, 284f / HEIGHT));
            float[] positions = fourQuarters
                    ? new float[] {.12f, .24f, .36f, .57f, .69f, .81f}
                    : new float[] {.12f, .38f, .64f};
            for (int staff = 0; staff < 2; staff++) {
                int bottom = (staff == 0 ? UPPER : LOWER) + 4 * GAP;
                int yBeam = bottom - 61;
                for (int i = 0; i < positions.length; i++) {
                    int x = Math.round(left + 4 + positions[i] * 392);
                    boolean eighth = i % 3 < 2;
                    for (int step : new int[] {0, 2}) {
                        int y = bottom - step * GAP / 2;
                        notes.add(new ScoreNoteEvent(bar, positions[i], step, staff, 2, y / (float) HEIGHT,
                                false, 0, eighth ? 1 : 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, eighth ? 0 : 1)
                                .withStemDirection(1));
                        fill(gray, x - 7, x + 7, y - 4, y + 4, (byte) 0);
                    }
                    fill(gray, x + 6, x + 7, yBeam, bottom, (byte) 0);
                    if (i % 3 != 1) continue;
                    int prior = Math.round(left + 4 + positions[i - 1] * 392);
                    fill(gray, prior + 6, x + 7, yBeam, yBeam + 7, (byte) 0);
                    if (staff == 0) beamRanges.add(new int[] {prior + 10, x + 3, yBeam, yBeam + 7});
                }
            }
        }
        fill(gray, 1239, 1241, UPPER, LOWER + 4 * GAP, (byte) 0);
        byte[] raw = gray.clone();
        if (!rawUpperBeam) {
            for (var range : beamRanges)
                fill(raw, range[0], range[1], range[2], range[3], (byte) 255);
        }
        var score = new ScorePageInterpretation(regions, notes, 0, List.of(), List.of());
        float[] spans = {4, 4, 4};
        WrittenTwoBeatSpans.apply(score, openingMeter, gray, raw, WIDTH, HEIGHT, spans);
        return spans;
    }

    @Test
    public void downstemQuartetsRequireBothBeamsAndPrintedWholeRest() {
        for (int missing = 0; missing < 4; missing++) {
            byte[] gray = new byte[WIDTH * HEIGHT];
            Arrays.fill(gray, (byte) 255);
            for (int top : new int[] {44, 220})
                for (int line = 0; line < 5; line++)
                    fill(gray, 40, 1240, top + line * GAP, top + line * GAP + 1, (byte) 0);
            var bars = new ArrayList<MeasureRegion>();
            for (int i = 0; i < 3; i++) {
                int left = 40 + i * 400;
                bars.add(new MeasureRegion((float) left / WIDTH, (left + 400f) / WIDTH,
                        20f / HEIGHT, 308f / HEIGHT));
                fill(gray, left - 1, left + 1, 44, 284, (byte) 0);
            }
            var notes = new ArrayList<ScoreNoteEvent>();
            for (int i = 0; i < 8; i++) {
                int x = 480 + 48 * i, step = 5 + i % 4, y = 108 - step * 8;
                notes.add(new ScoreNoteEvent(1, (x - 440f) / 400, step, 0, 2, (float) y / HEIGHT,
                        false, 0, i == 7 ? 0 : 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, i == 7 ? 1 : 0)
                        .withStemDirection(-1));
                fill(gray, x - 8, x + 8, y - 4, y + 4, (byte) 0);
                fill(gray, x - 9, x - 7, y, 135, (byte) 0);
                if (i % 4 == 0) {
                    fill(gray, x - 8, x + 136, 119, 125, (byte) 0);
                    fill(gray, x - 8, x + 136, 132, 138, (byte) 0);
                }
            }
            fill(gray, 632, 648, 236, 243, (byte) 0);
            byte[] raw = gray.clone();
            if (missing == 1) fill(raw, 662, 818, 130, 140, (byte) 255);
            if (missing == 2) fill(raw, 630, 650, 238, 246, (byte) 255);
            if (missing == 3) fill(gray, 438, 442, 44, 284, (byte) 255);
            var rest = new ScoreRestEvent(1, .5f, 240f / HEIGHT, 8f / HEIGHT, 1, 2, 4);
            var score = new ScorePageInterpretation(bars, notes, 1, List.of(), List.of(), List.of(),
                    List.of(rest));
            float[] spans = {4, 4, 4};
            var result = WrittenTwoBeatSpans.apply(score, new ScoreMeterChange(0, 4, 4),
                    gray, raw, WIDTH, HEIGHT, spans);
            assertArrayEquals("control " + missing, new float[] {4, missing == 0 ? 2 : 4, 4}, spans, 0);
            assertEquals(missing == 0, result.rests().get(0).isFullMeasure());
            assertEquals(missing == 0 ? 2 : 0, result.notes().get(7).beamCount());
        }
    }

    @Test
    public void tiedQuarterNeedsBothRestBodiesAndConnectedBeamsBeforeCleaningTheClock() {
        for (int control = 0; control < 5; control++) {
            var bars = new ArrayList<MeasureRegion>();
            byte[] prepared = new byte[WIDTH * HEIGHT];
            Arrays.fill(prepared, (byte) 255);
            for (int i = 0; i < 3; i++) {
                int left = 40 + i * 400;
                bars.add(new MeasureRegion((float) left / WIDTH, (left + 400f) / WIDTH,
                        20f / HEIGHT, 308f / HEIGHT));
                fill(prepared, left - 1, left + 1, 44, 284, (byte) 0);
            }
            for (int top : new int[] {44, 220})
                for (int line = 0; line < 5; line++)
                    fill(prepared, 40, 1240, top + line * GAP, top + line * GAP, (byte) 0);
            var notes = new ArrayList<ScoreNoteEvent>();
            for (int i = 0; i < 8; i++) {
                int x = 480 + 48 * i;
                float pos = (x - 440f) / 400;
                if (i <= 4 && i > 0) {
                    notes.add(new ScoreNoteEvent(1, pos, 0, 1, 2, 284f / HEIGHT, false,
                            0, i == 4 ? 1 : 2, 2, 0).withStemDirection(1)
                            .withLeadingRest(i == 1 ? .25f : 0).withFollowingRest(i == 4 ? .5f : 0));
                    fill(prepared, x + 7, x + 9, 220, 284, (byte) 0);
                }
                if (i == 5)
                    notes.add(new ScoreNoteEvent(1, pos - .035f, 6, 0, 2, 60f / HEIGHT, false,
                            0, 3, 2, 0).withStemDirection(control == 4 ? 1 : 0));
                if (i == 0 || i >= 4) {
                    notes.add(new ScoreNoteEvent(1, pos, 0, 0, 2, 108f / HEIGHT, i == 4 && control != 3,
                            i == 0 ? 1 : 0, i == 0 ? 0 : 2, 2, i == 0 ? 1 : 0).withStemDirection(1));
                    fill(prepared, x + 7, x + 9, 44, 108, (byte) 0);
                }
            }
            for (int offset : new int[] {0, 13}) {
                fill(prepared, 680, 824, 44 + offset, 51 + offset, (byte) 0);
                fill(prepared, 536, 632, 220 + offset, 227 + offset, (byte) 0);
            }
            var rests = List.of(new ScoreRestEvent(1, .1f, 252f / HEIGHT, 28f / HEIGHT, 1, 2, .25),
                    new ScoreRestEvent(1, .82f, 252f / HEIGHT, 26f / HEIGHT, 1, 2, .5));
            for (int x : new int[] {480, 768}) fill(prepared, x - 3, x + 3, 240, 264, (byte) 0);
            byte[] raw = prepared.clone();
            if (control == 1) fill(raw, 680, 824, 57, 64, (byte) 255);
            if (control == 2) fill(raw, 765, 771, 238, 266, (byte) 255);
            var score = new ScorePageInterpretation(bars, notes, 1, List.of(), List.of(), List.of(), rests);
            float[] spans = {4, 4, 4};
            var edit = WrittenTwoBeatSpans.applyWithOwnership(score, new ScoreMeterChange(0, 4, 4),
                    prepared, raw, WIDTH, HEIGHT, spans);
            assertArrayEquals("control " + control, new float[] {4, control == 0 ? 2 : 4, 4}, spans, 0);
            assertEquals(control == 0 ? 9 : 10, edit.score().notes().size());
            assertEquals(control == 0 ? 7 : 6, edit.sourceOwner(6));
            assertEquals(control == 0 ? 0 : 1, edit.score().notes().get(0).augmentationDots());
        }
    }

    @Test
    public void mixedTailClosesOnlyWithTwoCompleteBassGroupsAndNoCompetingRest() {
        for (int control = 0; control < 4; control++) {
            byte[] gray = new byte[WIDTH * HEIGHT];
            Arrays.fill(gray, (byte) 255);
            var bars = new ArrayList<MeasureRegion>();
            for (int i = 0; i < 3; i++) {
                int left = 40 + i * 256;
                bars.add(new MeasureRegion((float) left / WIDTH, (left + 256f) / WIDTH,
                        20f / HEIGHT, 308f / HEIGHT));
                fill(gray, left - 1, left + 1, 44, 284, (byte) 0);
            }
            var notes = new ArrayList<ScoreNoteEvent>();
            for (int i = 0; i < 8; i++) {
                int x = 312 + 32 * i;
                float pos = (x - 296f) / 256;
                int step = i % 4, y = 284 - step * 8;
                notes.add(new ScoreNoteEvent(1, pos, step, 1, 2, (float) y / HEIGHT,
                        false, 0, i == 6 ? 0 : 2, 2, i == 6 ? 1 : 0).withStemDirection(i == 6 ? 0 : 1));
                fill(gray, x + 7, x + 9, 202, y, (byte) 0);
                if (i == 5) continue;
                notes.add(new ScoreNoteEvent(1, pos, 4, 0, 2, 76f / HEIGHT, false,
                        0, i == 4 ? 1 : 2, 2, 0).withStemDirection(-1));
                fill(gray, x - 10, x - 8, 76, 144, (byte) 0);
            }
            for (int shift : new int[] {0, 13}) {
                fill(gray, 320, 416, 202 + shift, 209 + shift, (byte) 0);
                fill(gray, 448, 544, 202 + shift, 209 + shift, (byte) 0);
                fill(gray, 303, 399, 124 + shift, 131 + shift, (byte) 0);
            }
            fill(gray, 431, 527, 137, 144, (byte) 0);
            fill(gray, 495, 527, 124, 131, (byte) 0);
            byte[] raw = gray.clone();
            if (control == 1) fill(raw, 448, 544, 215, 222, (byte) 255);
            if (control == 2) fill(gray, 303, 399, 124, 131, (byte) 255);
            var rests = control == 3 ? List.of(new ScoreRestEvent(1, .85f, .8f, .08f, 1, 2, .5))
                    : List.<ScoreRestEvent>of();
            var page = new ScorePageInterpretation(bars, notes, 1, List.of(), List.of(), List.of(), rests);
            float[] spans = {4, 4, 4};
            var edited = WrittenTwoBeatSpans.apply(page, new ScoreMeterChange(0, 4, 4), gray, raw, WIDTH, HEIGHT, spans);
            assertArrayEquals("control " + control, new float[] {4, control == 0 ? 2 : 4, 4}, spans, 0);
            assertEquals(control == 0 ? 2 : 0, edited.notes().get(11).beamCount());
            assertEquals(rests, edited.rests());
        }
    }

    @Test
    public void removingSharpAliasesKeepsLaterRestAndVoiceOwners() {
        var observation = ScoreClockContextSource.Status.OBSERVATION;
        var value = new ScoreClockContextSource.RestValue(2, 2, 1, 2,
                ScoreClockContextSource.RestKind.EIGHTH, .5f, 0, "", "test", observation);
        var voice = new ScoreClockContextSource.VoiceGroup(2, 1, 2, "bass", 0,
                ScoreClockContextSource.GroupKind.REST, List.of(), List.of(2), "", "test", observation);
        var context = new ScoreClockContextSource(ScoreClockContextSource.Origin.unavailable(), 0, 3, 3,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(value), List.of(voice),
                List.of(), List.of());
        assertEquals(true, context.ownsRest(2, 2));
        var aliases = new java.util.BitSet();
        aliases.set(0, 2);
        var kept = context.withoutRestAliases(aliases);
        assertEquals(1, kept.restCount());
        assertEquals(0, kept.restValues().get(0).restIndex());
        assertEquals(List.of(0), kept.voiceGroups().get(0).restIndices());
        assertEquals(2, context.restValues().get(0).restIndex());
    }

    @Test
    public void slashedPrefixDoesNotConsumeTheOpeningSixteenth() {
        var bar = new MeasureRegion(288f / WIDTH, 576f / WIDTH, 20f / HEIGHT, 308f / HEIGHT);
        var notes = new ArrayList<ScoreNoteEvent>();
        var raw = new byte[WIDTH * HEIGHT];
        Arrays.fill(raw, (byte) 230);
        for (int x : new int[] {288, 576}) fill(raw, x - 1, x + 1, 20, 308, (byte) 0);
        var grace = new ScoreNoteEvent(0, 12f / 288, 3, 0, 2, 76f / HEIGHT,
                false, 0, 1, 2, 0).withStemDirection(1)
                .withArticulations(NoteOrnament.GRACE | NoteOrnament.GRACE_SLASH);
        notes.add(grace);
        fill(raw, 303, 305, 41, 76, (byte) 0);
        for (int i = 0; i <= 16; i++) {
            int x = 304 + Math.round(i * 9f / 16);
            fill(raw, x - 1, x + 1, 40 + i, 42 + i, (byte) 0);
            fill(raw, 297 + i, 299 + i, 61 - i, 63 - i, (byte) 0);
        }
        for (int staff = 0; staff < 2; staff++) {
            int direction = staff == 0 ? -1 : 1;
            int rail = staff == 0 ? 130 : 202;
            for (int i = 0; i < 8; i++) {
                int x = 336 + i * 32, step = i % 4, y = (staff == 0 ? 84 : 284) - step * 8;
                notes.add(new ScoreNoteEvent(0, (x - 288) / 288f, step, staff, 2, (float) y / HEIGHT,
                        false, 0, 2, 2, 0).withStemDirection(direction));
                int axis = x + direction * 8;
                fill(raw, axis - 1, axis + 1, Math.min(y, rail), Math.max(y, rail + 19), (byte) 0);
                if (i % 4 == 0) {
                    fill(raw, axis, axis + 96, rail, rail + 6, (byte) 0);
                    fill(raw, axis, axis + 96, rail + 13, rail + 19, (byte) 0);
                }
            }
        }
        byte[] gray = raw.clone();
        assertEquals(true, WrittenTwoBeatSpans.pairedSixteenthQuartets(
                List.of(bar), notes, 0, 0, 1, gray, raw, WIDTH, HEIGHT));
        notes.set(0, grace.withArticulations(NoteOrnament.GRACE_SLASH));
        assertEquals(false, WrittenTwoBeatSpans.pairedSixteenthQuartets(
                List.of(bar), notes, 0, 0, 1, gray, raw, WIDTH, HEIGHT));
        notes.set(0, grace);
        fill(gray, 296, 316, 36, 77, (byte) 230);
        assertEquals(false, WrittenTwoBeatSpans.pairedSixteenthQuartets(
                List.of(bar), notes, 0, 0, 1, gray, raw, WIDTH, HEIGHT));
    }

    @Test
    public void heldBassAndBothUpperQuartersNeedCompleteMovingRails() {
        for (int control = 0; control < 4; control++) {
            byte[] gray = new byte[WIDTH * HEIGHT];
            Arrays.fill(gray, (byte) 255);
            var bars = new ArrayList<MeasureRegion>();
            for (int i = 0; i < 3; i++) {
                int left = 40 + i * 256;
                bars.add(new MeasureRegion((float) left / WIDTH, (left + 256f) / WIDTH,
                        20f / HEIGHT, 308f / HEIGHT));
                fill(gray, left - 1, left + 1, 44, 284, (byte) 0);
            }
            var notes = new ArrayList<ScoreNoteEvent>();
            for (int i = 0; i < 8; i++) {
                int x = 312 + 32 * i;
                float pos = (x - 296f) / 256;
                int step = i % 4, y = 240 - step * 8;
                notes.add(new ScoreNoteEvent(1, pos, step, 1, 2, (float) y / HEIGHT,
                        false, 0, 2, 2, 0).withStemDirection(1));
                fill(gray, x + 7, x + 9, 158, y, (byte) 0);
                if (i == 0) {
                    notes.add(new ScoreNoteEvent(1, pos, -10, 1, 2, 320f / HEIGHT,
                            true, 0, 0, 2, control == 2 ? 1 : 2).withStemDirection(1));
                    fill(gray, x + 7, x + 9, 262, 320, (byte) 0);
                }
                if (i % 4 == 0) {
                    notes.add(new ScoreNoteEvent(1, pos, 2, 0, 2, 95f / HEIGHT,
                            false, 0, 0, 2, 1).withStemDirection(1));
                    fill(gray, x + 7, x + 9, 42, 95, (byte) 0);
                    for (int shift : new int[] {0, 13})
                        fill(gray, x + 8, x + 104, 158 + shift, 165 + shift, (byte) 0);
                }
            }
            byte[] raw = gray.clone();
            if (control == 1) fill(raw, 448, 544, 171, 178, (byte) 255);
            if (control == 3) fill(gray, 317, 324, 260, 322, (byte) 255);
            var page = new ScorePageInterpretation(bars, notes, 1, List.of(), List.of());
            float[] spans = {4, 4, 4};
            WrittenTwoBeatSpans.apply(page, new ScoreMeterChange(0, 4, 4), gray, raw, WIDTH, HEIGHT, spans);
            assertArrayEquals("control " + control, new float[] {4, control == 0 ? 2 : 4, 4}, spans, 0);
        }
    }

    private static void fill(byte[] image, int left, int right, int top, int bottom, byte value) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(image, y * WIDTH + left, y * WIDTH + right + 1, value);
    }
}
