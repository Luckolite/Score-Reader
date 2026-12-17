// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class PairedStaffHeaderTest {
    // Synthetic Bravura (SIL OFL) pieces. Layout, ruling, and segmentation are independent.
    private static final int[] BASS = {
            0x0, 0xffc0, 0x3f0e0, 0x7c038, 0x60f8018, 0xf1f800c, 0xf1f800c, 0xf1f00fe,
            0x3f01fe, 0x3f03fe, 0x3f03fe, 0x3f03fe, 0x3f03fc, 0x3f01fc, 0xe3f01f8, 0xf3f0000,
            0xf3f0000, 0xe1f0000, 0x1f0000, 0x1f8000, 0xf8000, 0xf8000, 0x7c000, 0x7c000,
            0x3e000, 0x1e000, 0xf000, 0x7800, 0x3c00, 0x1e00, 0xf00, 0x380,
            0x1c0, 0x70, 0x18, 0x6, 0x0,
    };
    private static final int[] FLAT = {
            0x0, 0x3, 0x3, 0x3, 0x3, 0x3, 0x3, 0x3,
            0x3, 0x3, 0x3, 0x3, 0x7b, 0xff, 0x1c7, 0x1c3,
            0x1c3, 0x1c3, 0xc3, 0x63, 0x73, 0x1b, 0xf, 0x7,
            0x3,
    };
    private static final int[] TWO = {
            0xfe0, 0x3c18, 0xf81c, 0xf83e, 0x1f87e, 0x1f87e, 0x1f87e, 0x1f87e,
            0xfc3c, 0xfe00, 0x3e00, 0x780, 0x1c0, 0x10060, 0x187f0, 0x1fff8,
            0xfffc, 0xfffe, 0x7f8e, 0x3e06, 0x0,
    };
    private static final int[] THREE = {
            0x7e0, 0x1f38, 0x3c1c, 0x7c7e, 0x7c7e, 0x7c7e, 0x7c7c, 0x3e10,
            0x1f80, 0xfe0, 0x3f00, 0x7c00, 0xfc3c, 0xfc7e, 0xfc7e, 0xfc7e,
            0x7c3e, 0x7e3e, 0x1ffc, 0x7f0,
    };
    private static final int[] FOUR = {
            0x1fc0, 0x1fc0, 0xfc0, 0x7c0, 0x27c0, 0x33e0, 0x39e0, 0x3cf0,
            0x3cf0, 0x3e78, 0x3e38, 0x3e1c, 0x3e0c, 0x3fffe, 0x1fffc, 0x3e00,
            0x3e00, 0x7e00, 0xff80, 0xff80,
    };
    private static final int W = 480, H = 222;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H];

    private void stamp(int left, int top, int[] rows, int label) {
        for (int j = 0; j < rows.length; j++) {
            for (int bits = rows[j], x = left; bits != 0; bits >>>= 1, x++) {
                if ((bits & 1) == 0) continue;
                int i = (top + j) * W + x;
                gray[i] = 0;
                labels[i] = (byte) label;
            }
        }
    }

    private void header(boolean key, boolean conflicting) {
        Arrays.fill(gray, (byte) 255);
        for (int top : new int[] {40, 140}) {
            stamp(47, top - 1, BASS, 3);
            if (key) {
                stamp(83, top + 12, FLAT, 3);
                stamp(94, top - 3, FLAT, 3);
                stamp(105, top + 17, FLAT, 3);
            }
            int x = key ? 123 : 87;
            stamp(x, top, conflicting && top > 100 ? TWO : THREE, 5);
            stamp(x, top + 20, FOUR, 5);
            for (int y = top; y <= top + 40; y += 10) {
                Arrays.fill(gray, W * y + 40, W * (y + 1), (byte) 0);
                Arrays.fill(labels, W * y + 40, W * (y + 1), (byte) 4);
            }
        }
        for (int y = 40; y <= 180; y++) labels[W * y + 40] = 1;
    }

    private MeasureRegion bar(int left) {
        return new MeasureRegion(left / (float) W, .9f, 20f / H, 200f / H);
    }

    @Test public void disconnectedInkStillReadsTheWholeSignature() {
        header(true, false);
        var header = PairedStaffHeader.read(labels, gray, W, H, bar(124));
        assertNotNull(header);
        assertEquals(ScoreNoteEvent.CLEF_BASS, header.upper());
        assertEquals(ScoreNoteEvent.CLEF_BASS, header.lower());
        assertEquals(-3, header.fifths());
        assertEquals(new ScoreMeterChange(0, 3, 4), header.meter());
    }

    @Test public void disagreeingDigitsAndMissingStaffAbstain() {
        header(false, true);
        assertNull(PairedStaffHeader.read(labels, gray, W, H, bar(120)));
        header(false, false);
        Arrays.fill(labels, 120 * W, labels.length, (byte) 0);
        assertNull(PairedStaffHeader.read(labels, gray, W, H, bar(120)));
    }

    @Test public void onlyReopenWhenTheClippedStripContainsMusic() {
        header(false, false);
        var m = bar(135);
        assertEquals(135, PairedStaffHeader.protectOpening(labels, gray, W, H, 135, 432, m.top(), m.bottom(), 10));
        for (int y = 50; y < 68; y++) labels[y * W + 122] = 1;
        int recovered = PairedStaffHeader.protectOpening(labels, gray, W, H, 135, 432, m.top(), m.bottom(), 10);
        assertTrue(recovered >= 104 && recovered < 122);
    }

    private static ScoreNoteEvent event(int m, int staff, float x, int beams) {
        return new ScoreNoteEvent(m, x, 4, staff, 2, staff == 0 ? .3f : .7f, false, 0,
                beams, 0, beams == 0 ? 1 : 0, 1, 0, 0, ScoreNoteEvent.CLEF_UNKNOWN, false,
                0, false, 0, 0, 1, 1, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    @Test public void conflictingKeysAndLaterClefsRemainAuthoritative() {
        header(true, false);
        var m = bar(124);
        var notes = List.of(event(0, 0, .02f, 0), event(0, 1, .3f, 0),
                event(0, 0, .4f, 1).withClef(ScoreNoteEvent.CLEF_TREBLE), event(0, 0, .6f, 1));
        var keyed = new OmrScoreInterpreter.Analysis(notes, List.of(new ScoreKeyChange(0, 2)), List.of());
        assertNull(PairedStaffHeader.opening(keyed, List.of(m), labels, gray, W, H));
        var score = new OmrScoreInterpreter.Analysis(notes, List.of(), List.of());
        var evidence = PairedStaffHeader.opening(score, List.of(m), labels, gray, W, H);
        var fixed = PairedStaffHeader.recover(score, evidence);
        assertEquals(ScoreNoteEvent.CLEF_BASS, fixed.notes().get(1).clefBottomDiatonic());
        assertSame(notes.get(2), fixed.notes().get(2));
        assertSame(notes.get(3), fixed.notes().get(3));
        var original = new MeterChangeDetector.OpeningMeterOwnership(fixed.notes(), null);
        assertEquals(fixed.notes().subList(1, 4), PairedStaffHeader.own(original, evidence, m, W).notes());
        var prior = new MeterChangeDetector.OpeningMeterOwnership(notes, new ScoreMeterChange(0, 6, 8));
        assertSame(prior, PairedStaffHeader.own(prior, evidence, m, W));
    }

    private static ScorePageInterpretation grid(int beats, int moving, float offset) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var bars = new ArrayList<MeasureRegion>();
        for (int m = 0; m < 2; m++) {
            bars.add(new MeasureRegion(.05f + m * .45f, .45f + m * .45f, .1f, .9f));
            for (int i = 0; i < beats * 3; i++) {
                float x = (i + .5f) / (beats * 3);
                notes.add(event(m, moving, x, i == 2 ? 2 : 1));
                if (i % 3 == 0) notes.add(event(m, 1 - moving, x + (m == 0 ? 0 : offset), i == 0 ? 1 : 0));
            }
        }
        return new ScorePageInterpretation(bars, notes, 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, beats, 4)), List.of());
    }

    @Test public void subdivisionsWorkInEitherHandAcrossDifferentMeters() {
        for (int beats : new int[] {2, 3, 4}) for (int moving : new int[] {0, 1}) {
            var page = grid(beats, moving, 0);
            var result = GrandStaffPulseClock.reconcile(page, 0, null);
            for (var n : result.notes()) {
                assertEquals(n.staffIndex() == moving ? 3 : 1, n.tupletDivisor());
                assertEquals(n.staffIndex() == moving ? 1 : 0, n.beamCount());
            }
            assertSame(result, GrandStaffPulseClock.reconcile(result, 0, null));
        }
    }

    @Test public void offsetOtherHandAndPrintedSecondaryBeamPreventRetiming() {
        var mixed = grid(3, 0, .08f);
        assertSame(mixed, GrandStaffPulseClock.reconcile(mixed, 0, null));
        var page = grid(4, 0, 0);
        var columns = List.of(new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, 2))),
                new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, 3))));
        var group = new ScoreBeamSource.Group("secondary", columns, List.of(3), List.of());
        var beamed = page.withBeamSource(ScoreBeamSource.capture(0, page.notes().size(), List.of(group), List.of()));
        assertSame(beamed, GrandStaffPulseClock.reconcile(beamed, 0, null));
    }

    @Test public void missingRailNeedsContinuousInkAndConsistentSpacing() {
        header(true, false);
        Arrays.fill(labels, W * 80, W * 81, (byte) 0);
        assertEquals(-3, PairedStaffHeader.read(labels, gray, W, H, bar(124)).fifths());
        Arrays.fill(gray, W * 80, W * 81, (byte) 255);
        assertNull(PairedStaffHeader.read(labels, gray, W, H, bar(124)));
    }

    @Test public void repeatedKeyCanExtendAPrefixWithoutInventingAMeter() {
        header(true, false);
        for (int i = 0; i < labels.length; i++) if (labels[i] == 5) {
            labels[i] = 0;
            gray[i] = (byte) 255;
        }
        var m = bar(124);
        var notes = List.of(event(0, 0, .2f, 0).withClef(ScoreNoteEvent.CLEF_TREBLE),
                event(0, 1, .2f, 0), event(1, 0, .2f, 0).withClef(ScoreNoteEvent.CLEF_BASS),
                event(2, 0, .2f, 0).withClef(ScoreNoteEvent.CLEF_TREBLE));
        var score = new OmrScoreInterpreter.Analysis(notes, List.of(new ScoreKeyChange(0, -1),
                new ScoreKeyChange(2, 1)), List.of());
        var evidence = PairedStaffHeader.opening(score, List.of(m), labels, gray, W, H);
        assertNotNull(evidence);
        assertNull(evidence.meter());
        var fixed = PairedStaffHeader.recover(score, evidence);
        assertEquals(List.of(new ScoreKeyChange(0, -3), new ScoreKeyChange(2, 1)), fixed.keyChanges());
        assertEquals(ScoreNoteEvent.CLEF_BASS, fixed.notes().get(0).clefBottomDiatonic());
        assertSame(notes.get(3), fixed.notes().get(3));
        var original = new MeterChangeDetector.OpeningMeterOwnership(notes, null);
        assertSame(original, PairedStaffHeader.own(original, evidence, m, W));
        assertNull(PairedStaffHeader.opening(fixed, List.of(m), labels, gray, W, H));
    }

    @Test public void cleanDigitsLeaveEarlierOwnersAvailable() {
        header(true, false);
        var m = bar(124);
        var evidence = PairedStaffHeader.read(labels, gray, W, H, m);
        var original = new MeterChangeDetector.OpeningMeterOwnership(List.of(event(0, 1, .5f, 0)), null);
        assertSame(original, PairedStaffHeader.own(original, evidence, m, W));
    }

    private void common(boolean upperBar, boolean lowerBar) {
        header(false, false);
        for (int top : new int[]{40, 140}) {
            for (int y = top; y < top + 40; y++) {
                if ((y - top) % 10 == 0) continue;
                Arrays.fill(gray, y * W + 81, y * W + 120, (byte) 255);
                Arrays.fill(labels, y * W + 81, y * W + 120, (byte) 0);
            }
            stamp(87, top + 10, new int[]{
                    0xfc0, 0x30f0, 0x6078, 0xf83c, 0xfc3c, 0xfc3e, 0xfc1e, 0xfc1f,
                    0x781f, 0x1f, 0x1f, 0x1f, 0x1001f, 0x1003e, 0x1803e, 0x803c,
                    0xc07c, 0x6078, 0x39f0, 0xfc0}, 5);
            if (top == 40 ? upperBar : lowerBar)
                for (int y = top + 5; y <= top + 35; y++) gray[W * y + 95] = 0;
        }
    }

    @Test public void commonAndCutTimeRequireMatchingGlyphsAndUnclaimedHeads() {
        var m = bar(82);
        var aliases = List.of(event(0, 0, .04f, 0).withStemDirection(0),
                event(0, 1, .04f, 0).withStemDirection(0), event(0, 0, .3f, 1));
        var score = new OmrScoreInterpreter.Analysis(aliases, List.of(), List.of());
        for (boolean cut : new boolean[]{false, true}) {
            common(cut, cut);
            var evidence = PairedStaffHeader.opening(score, List.of(m), labels, gray, W, H);
            var original = new MeterChangeDetector.OpeningMeterOwnership(aliases, null);
            var fixed = PairedStaffHeader.own(original, evidence, m, W);
            assertEquals(List.of(aliases.get(2)), fixed.notes());
            assertEquals(new ScoreMeterChange(0, cut ? 2 : 4, cut ? 2 : 4), fixed.meter());
        }
        common(true, false);
        assertNull(PairedStaffHeader.opening(score, List.of(m), labels, gray, W, H));
        common(false, false);
        var real = List.of(aliases.get(0).withStemDirection(1), aliases.get(1), aliases.get(2));
        var chord = new OmrScoreInterpreter.Analysis(real, List.of(), List.of());
        assertNull(PairedStaffHeader.opening(chord, List.of(m), labels, gray, W, H));
    }
}
