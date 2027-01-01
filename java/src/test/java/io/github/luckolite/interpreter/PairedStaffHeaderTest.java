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
        header(key, THREE, conflicting ? TWO : THREE);
    }

    private void header(boolean key, int[] above, int[] below) {
        Arrays.fill(labels, (byte) 0);
        Arrays.fill(gray, (byte) 255);
        for (int top : new int[] {40, 140}) {
            stamp(47, top - 1, BASS, 3);
            if (key) {
                stamp(83, top + 12, FLAT, 3);
                stamp(94, top - 3, FLAT, 3);
                stamp(105, top + 17, FLAT, 3);
            }
            int x = key ? 123 : 87;
            stamp(x, top, top > 100 ? below : above, 5);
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

    @Test public void localRulesRegisterBothInsetCopiesOnTheFollowingSystem() {
        header(true, FOUR, FOUR);
        var crops = List.of(new MeterChangeDetector.Crop(123, 33, 141, 80, 36, 10),
                new MeterChangeDetector.Crop(123, 139, 141, 186, 142, 10));
        var bars = List.of(new MeasureRegion(.12f, .9f, .01f, .07f), bar(118));
        var notes = List.of(event(1, 0, .2f, 0), event(1, 1, .3f, 0));
        assertEquals(List.of(new ScoreMeterChange(1, 4, 4)),
                PairedStaffHeader.pairedHeaders(List.of(), crops, labels, gray, W, H, bars, notes));
        header(true, THREE, FOUR);
        assertTrue(PairedStaffHeader.pairedHeaders(List.of(), crops, labels, gray, W, H, bars, notes).isEmpty());
        header(true, FOUR, FOUR);
        Arrays.fill(gray, W * 133, W * 186, (byte) 255);
        assertTrue(PairedStaffHeader.pairedHeaders(List.of(), crops, labels, gray, W, H, bars, notes).isEmpty());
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

    @Test public void commonAndCutTimeRequireMatchingGlyphsAndUnclaimedHeads() throws Exception {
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
            assertEquals(cut, evidence.sign().cut());
            var digest = ScoreClockContextCapture.digest(gray);
            var origin = new ScoreClockContextSource.Origin("", -1, 0, W, H, digest,
                    ScoreClockContextCapture.digest(labels));
            var context = new ScoreClockContextSource(origin, 1, 1, 0, List.of(), List.of(), List.of(),
                    List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
            var page = new ScorePageInterpretation(List.of(m), fixed.notes(), 1,
                    List.of(), List.of(), List.of(fixed.meter()), List.of()).withClockContextSource(context);
            var captured = PairedStaffHeader.retainTimeSign(page, evidence, fixed, gray, W, H);
            var bytes = new java.io.ByteArrayOutputStream();
            ScoreClockContextWire.write(new java.io.DataOutputStream(bytes), captured.clockContextSource());
            var read = ScoreClockContextWire.read(new java.io.DataInputStream(
                    new java.io.ByteArrayInputStream(bytes.toByteArray())), 1, 1, 0);
            assertEquals(1, read.meters().size());
            assertEquals(cut ? "\uD834\uDD35" : "\uD834\uDD34", read.meters().get(0).text());
            assertEquals(page.meterChanges(), captured.meterChanges());
        }
        common(true, false);
        assertNull(PairedStaffHeader.opening(score, List.of(m), labels, gray, W, H));
        common(false, false);
        var real = List.of(aliases.get(0).withStemDirection(1), aliases.get(1), aliases.get(2));
        var chord = new OmrScoreInterpreter.Analysis(real, List.of(), List.of());
        assertNull(PairedStaffHeader.opening(chord, List.of(m), labels, gray, W, H));
    }

    @Test public void pairedPrintedMeterRepairsAnImpossibleShortReading() {
        var wrong = new ScoreMeterChange(0, 1, 4);
        var four = new ScoreMeterChange(0, 4, 4);
        var evidence = new PairedStaffHeader.Evidence(30, 18, 0, four, 80, 100);
        var half0 = new ScoreNoteEvent(0, .2f, 3, 0, 2, .3f, false, 0, 0, 0, 2);
        var half1 = new ScoreNoteEvent(1, .2f, 4, 1, 2, .7f, false, 0, 0, 0, 2);
        var later = new ScoreMeterChange(2, 3, 4);
        assertEquals(List.of(four, later), PairedStaffHeader.repairContradictedShortMeter(
                List.of(wrong, later), evidence, List.of(half0, half1)));
        assertEquals(List.of(wrong), PairedStaffHeader.repairContradictedShortMeter(
                List.of(wrong), evidence, List.of(half0)));
        assertEquals(List.of(wrong), PairedStaffHeader.repairContradictedShortMeter(
                List.of(wrong), null, List.of(half0, half1)));
        assertEquals(List.of(wrong, later), PairedStaffHeader.repairContradictedShortMeter(
                List.of(wrong, later), evidence, List.of(half0, event(1, 0, .4f, 0))));
    }

    @Test public void rawRepeatedSignatureExtendsPastTheSegmentedMeasureBoundary() {
        Arrays.fill(gray, (byte) 255);
        int[] treble = {
            0x60000, 0xf0000, 0x1f8000, 0x1fc000, 0x3fc000, 0x3fe000, 0x37e000, 0x61e000,
            0x60f000, 0x607000, 0x607000, 0x603000, 0x703000, 0x703000, 0x783000, 0x383000,
            0x3c3000, 0x3e3000, 0x1f3000, 0x1fb000, 0xff000, 0xff000, 0x7f800, 0x3fc00,
            0x1fe00, 0xff00, 0x7f80, 0x7fc0, 0x7fe0, 0x4ff0, 0xc7f8, 0xc1f8,
            0xc0fc, 0xc07c, 0x1fc07e, 0x7ff03e, 0xfff81f, 0x1fffc1f, 0x1fffe0f, 0x3fffe0f,
            0x3f19f0f, 0x7c30f07, 0x7c30707, 0x7830707, 0x7830706, 0x783060e, 0x382060e, 0x3860c0c,
            0x386381c, 0x1c62038, 0xe60070, 0x7e01e0, 0x1fff80, 0xffc00, 0xc0000, 0xc0000,
            0xc0000, 0xc0000, 0x80000, 0x180700, 0x180fc0, 0x181fc0, 0x181fe0, 0x181fe0,
            0x181fe0, 0xc1fe0, 0xc0fc0, 0x603c0, 0x38380, 0x1ff00, 0x1000,
        };
        for (int top : new int[]{40, 140}) {
            if (top == 40) stamp(48, top - 14, treble, 3);
            else stamp(48, top - 1, BASS, 3);
            int[] steps = {4, 1, 5, 2};
            for (int i = 0; i < steps.length; i++) {
                int y = top + steps[i] * 5 - 18 + (top == 140 ? 10 : 0);
                stamp(86 + 11 * i, y, FLAT, 0);
            }
            for (int y = top; y <= top + 40; y += 10) {
                Arrays.fill(gray, W * y + 40, W * (y + 1), (byte) 0);
                Arrays.fill(labels, W * y + 40, W * (y + 1), (byte) 4);
            }
        }
        for (int y = 40; y <= 180; y++) labels[W * y + 40] = 1;
        var m = bar(110);
        var notes = List.of(event(0, 0, .15f, 1).withClef(ScoreNoteEvent.CLEF_TREBLE),
                event(0, 1, .15f, 1).withClef(ScoreNoteEvent.CLEF_BASS));
        var score = new OmrScoreInterpreter.Analysis(notes, List.of(), List.of());
        var evidence = PairedStaffHeader.opening(score, List.of(m), labels, gray, W, H);
        assertNotNull(evidence);
        assertEquals(-4, evidence.fifths());
        assertNull(evidence.meter());
        // A fourth sign present on only one staff cannot establish a four-flat key.
        for (int y = 140; y < 180; y++) {
            if ((y - 140) % 10 == 0) continue;
            Arrays.fill(gray, y * W + 119, y * W + 130, (byte) 255);
        }
        assertNull(PairedStaffHeader.opening(score, List.of(m), labels, gray, W, H));
    }

    @Test public void narrowCompoundNumeralsNeedTwoIndependentWrittenClocks() {
        narrowCompound(false);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 1; m <= 2; m++) for (int staff = 0; staff < 2; staff++)
            for (int slot = 0; slot < 12; slot++)
                notes.add(event(m, staff, (slot + .5f) / 12, 2));
        var bars = List.of(bar(87), new MeasureRegion(.3f, .6f, 20f / H, 200f / H),
                new MeasureRegion(.61f, .95f, 20f / H, 200f / H));
        var score = new OmrScoreInterpreter.Analysis(notes, List.of(), List.of());
        var recovered = PairedStaffHeader.opening(score, bars, labels, gray, W, H);
        assertNotNull(recovered);
        assertEquals(new ScoreMeterChange(0, 6, 8), recovered.meter());
        var shortLane = notes.stream().filter(n -> n.measureIndex() == 1).toList();
        assertNull(PairedStaffHeader.opening(new OmrScoreInterpreter.Analysis(shortLane, List.of(), List.of()),
                bars, labels, gray, W, H));
        narrowCompound(true);
        assertNull(PairedStaffHeader.opening(score, bars, labels, gray, W, H));
    }

    private void narrowCompound(boolean disagree) {
        header(false, false);
        int[] eight = {0x0, 0xfe0, 0x3878, 0x701c, 0xe01e, 0xe01e, 0xe03e, 0xe07e,
                0x73fe, 0x3ffc, 0x3ffc, 0x7ff0, 0xfff8, 0x1ff9c, 0x1fc0e, 0x1f806,
                0x1f006, 0xf006, 0xf00e, 0x781c, 0x3ef8, 0xfe0};
        var compressed = new int[eight.length];
        for (int y = 0; y < eight.length; y++) for (int x = 0; x < 12; x++)
            compressed[y] |= ((eight[y] >>> ((2 * x + 1) * 17 / 24)) & 1) << x;
        int[] six = new int[] {0x3c0,0x630,0x410,0x18,0x18,0x0c,0x0c,0x0c,0x0c,0x3bc,
                0x7fc,0x60c,0xc0c,0xc0c,0xc0c,0xc0c,0x60c,0x618,0x330,0x1e0};
        for (int top : new int[] {40, 140}) {
            for (int y = top; y <= top + 40; y++) {
                Arrays.fill(gray, W*y+82, W*y+116, (byte)255);
                Arrays.fill(labels, W*y+82, W*y+116, (byte)0);
            }
            stamp(87, top, disagree && top == 140 ? THREE : six, 5);
            stamp(87, top + 19, compressed, 5);
            for (int y = top; y <= top + 40; y += 10) {
                Arrays.fill(gray, W*y+40, W*(y+1), (byte)0);
                Arrays.fill(labels, W*y+40, W*(y+1), (byte)4);
            }
        }
        for (int y = 40; y <= 180; y++) labels[W*y+40] = 1;
    }

    @Test public void pairedShortKeyMustPrecedeConfirmedPrintedMeter() {
        shortKey(false);
        var notes = List.of(event(0, 0, .4f, 0).withClef(ScoreNoteEvent.CLEF_TREBLE),
                event(0, 1, .4f, 0).withClef(ScoreNoteEvent.CLEF_BASS));
        var score = new OmrScoreInterpreter.Analysis(notes, List.of(), List.of());
        var recovered = PairedStaffHeader.opening(score, List.of(bar(116)), labels, gray, W, H);
        assertNotNull(recovered);
        assertEquals(2, recovered.fifths());
        assertEquals(new ScoreMeterChange(0, 4, 4), recovered.meter());
        shortKey(true);
        var rejected = PairedStaffHeader.opening(score, List.of(bar(116)), labels, gray, W, H);
        assertTrue(rejected == null || rejected.fifths() == 0);
    }

    private void shortKey(boolean missingLower) {
        Arrays.fill(gray, (byte)255);
        Arrays.fill(labels, (byte)0);
        int[] treble = {
            0x60000, 0xf0000, 0x1f8000, 0x1fc000, 0x3fc000, 0x3fe000, 0x37e000, 0x61e000,
            0x60f000, 0x607000, 0x607000, 0x603000, 0x703000, 0x703000, 0x783000, 0x383000,
            0x3c3000, 0x3e3000, 0x1f3000, 0x1fb000, 0xff000, 0xff000, 0x7f800, 0x3fc00,
            0x1fe00, 0xff00, 0x7f80, 0x7fc0, 0x7fe0, 0x4ff0, 0xc7f8, 0xc1f8,
            0xc0fc, 0xc07c, 0x1fc07e, 0x7ff03e, 0xfff81f, 0x1fffc1f, 0x1fffe0f, 0x3fffe0f,
            0x3f19f0f, 0x7c30f07, 0x7c30707, 0x7830707, 0x7830706, 0x783060e, 0x382060e, 0x3860c0c,
            0x386381c, 0x1c62038, 0xe60070, 0x7e01e0, 0x1fff80, 0xffc00, 0xc0000, 0xc0000,
            0xc0000, 0xc0000, 0x80000, 0x180700, 0x180fc0, 0x181fc0, 0x181fe0, 0x181fe0,
            0x181fe0, 0xc1fe0, 0xc0fc0, 0x603c0, 0x38380, 0x1ff00, 0x1000,
        };
        int[] sharp = {0x80,0x80,0x84,0x84,0x84,0x284,0x3c4,0x3fc,0x3fe,0x1ff,0xff,0x8f,0x87,
                0x84,0x84,0x384,0x3c4,0x3fc,0x3fe,0xff,0xdf,0x87,0x84,0x84,0x84,0x84,0x4,0x4};
        for (int top : new int[]{40,140}) {
            if (top == 40) stamp(48, top - 14, treble, 3);
            else stamp(48, top - 1, BASS, 3);
            stamp(86, top - 14, sharp, 0);
            if (!(top == 140 && missingLower)) stamp(100, top + 3, sharp, 0);
            stamp(116, top, FOUR, 5);
            stamp(116, top + 20, FOUR, 5);
            for (int y = top; y <= top + 40; y += 10) {
                Arrays.fill(gray, W*y+40, W*(y+1), (byte)0);
                Arrays.fill(labels, W*y+40, W*(y+1), (byte)4);
            }
        }
        for (int y = 40; y <= 180; y++) labels[W*y+40]=1;
    }

    @Test public void pairedFlatRequiresBothGlyphsAndMatchingDenominators() {
        shortKey(false);
        for (int y = 0; y < H; y++) {
            Arrays.fill(gray, W * y + 78, W * y + 138, (byte) 255);
            Arrays.fill(labels, W * y + 41, W * y + 138, (byte) 0);
        }
        for (int top : new int[]{40, 140}) {
            stamp(82, top + (top == 40 ? 2 : 12), FLAT, 0);
            stamp(102, top, THREE, 0);
            stamp(102, top + 20, FOUR, 0);
            for (int y = top; y <= top + 40; y += 10) {
                Arrays.fill(gray, W * y + 41, W * y + 138, (byte) 0);
                Arrays.fill(labels, W * y + 41, W * y + 138, (byte) 4);
            }
        }
        var notes = List.of(event(0, 0, .4f, 0).withClef(ScoreNoteEvent.CLEF_TREBLE),
                event(0, 1, .4f, 0).withClef(ScoreNoteEvent.CLEF_BASS));
        var score = new OmrScoreInterpreter.Analysis(notes, List.of(), List.of());
        var measures = List.of(bar(96));
        var evidence = PairedStaffHeader.opening(score, measures, labels, gray, W, H);
        assertNotNull(evidence);
        assertEquals(-1, evidence.fifths());
        assertNull(evidence.meter());
        var damaged = gray.clone();
        for (int y = 160; y < 180; y++) Arrays.fill(damaged, W * y + 102, W * y + 122, (byte) 255);
        assertNull(PairedStaffHeader.opening(score, measures, labels, gray, damaged, W, H));
        for (int y = 150; y < 180; y++) Arrays.fill(gray, W * y + 82, W * y + 92, (byte) 255);
        assertNull(PairedStaffHeader.opening(score, measures, labels, gray, W, H));
    }

    @Test public void tightlySpacedSharpNeedsIndependentCopies() {
        shortKey(false);
        int[] sharp = {0x80,0x80,0x84,0x84,0x84,0x284,0x3c4,0x3fc,0x3fe,0x1ff,0xff,0x8f,0x87,
                0x84,0x84,0x384,0x3c4,0x3fc,0x3fe,0xff,0xdf,0x87,0x84,0x84,0x84,0x84,0x4,0x4};
        for (int y = 0; y < H; y++) {
            Arrays.fill(gray, W * y + 78, W * y + 138, (byte) 255);
            Arrays.fill(labels, W * y + 41, W * y + 138, (byte) 0);
        }
        for (int top : new int[]{40, 140}) {
            int shift = top == 40 ? 0 : 10;
            stamp(83, top - 14 + shift, sharp, 0);
            stamp(92, top + 1 + shift, sharp, 0);
            stamp(97, top - 19 + shift, sharp, 0);
            stamp(108, top - 4 + shift, sharp, 0);
            for (int y = top; y <= top + 40; y += 10) {
                Arrays.fill(gray, W * y + 41, W * y + 138, (byte) 0);
                Arrays.fill(labels, W * y + 41, W * y + 138, (byte) 4);
            }
        }
        var notes = List.of(event(0, 0, .4f, 0).withClef(ScoreNoteEvent.CLEF_TREBLE),
                event(0, 1, .4f, 0).withClef(ScoreNoteEvent.CLEF_BASS));
        var score = new OmrScoreInterpreter.Analysis(notes, List.of(new ScoreKeyChange(0, 1)), List.of());
        var measures = List.of(bar(120));
        var evidence = PairedStaffHeader.opening(score, measures, labels, gray, W, H);
        assertNotNull(evidence);
        assertEquals(4, evidence.fifths());
        assertNull(evidence.meter());
        for (int y = 138; y < 178; y++) Arrays.fill(gray, W * y + 108, W * y + 120, (byte) 255);
        assertNull(PairedStaffHeader.opening(score, measures, labels, gray, W, H));
    }

    @Test public void matchingKeyDoesNotHideContradictedMeter() {
        header(true, false);
        var opening = bar(124);
        var next = new MeasureRegion(.92f, .98f, opening.top(), opening.bottom());
        var bars = List.of(opening, next);
        var wrong = List.of(new ScoreMeterChange(0, 1, 4));
        var first = new ScoreNoteEvent(0, .2f, 3, 0, 2, .3f, false, 0, 0, 0, 2);
        var second = new ScoreNoteEvent(1, .2f, 4, 1, 2, .7f, false, 0, 0, 0, 2);
        assertEquals(List.of(new ScoreMeterChange(0, 3, 4)),
                PairedStaffHeader.repairContradictedShortMeter(wrong, null, List.of(first, second),
                        bars, labels, gray, W, H));
        assertSame(wrong, PairedStaffHeader.repairContradictedShortMeter(wrong, null, List.of(first),
                bars, labels, gray, W, H));
        Arrays.fill(labels, 120 * W, labels.length, (byte) 0);
        assertSame(wrong, PairedStaffHeader.repairContradictedShortMeter(wrong, null, List.of(first, second),
                bars, labels, gray, W, H));
    }

    @Test public void boundarySharpNeedsTwoIndependentPrintedCopies() {
        int[] sharp = {0x80,0x80,0x84,0x84,0x84,0x284,0x3c4,0x3fc,0x3fe,0x1ff,0xff,0x8f,0x87,
                0x84,0x84,0x384,0x3c4,0x3fc,0x3fe,0xff,0xdf,0x87,0x84,0x84,0x84,0x84,0x4,0x4};
        Arrays.fill(gray, (byte) 255);
        for (int top : new int[]{40, 140}) {
            stamp(47, top - 1, BASS, 3);
            stamp(83, top - 4, sharp, 3);
            stamp(94, top + 11, sharp, 3);
            stamp(105, top - 9, sharp, 3);
            stamp(116, top + 6, sharp, 3);
            for (int y = top; y <= top + 40; y += 10) {
                Arrays.fill(gray, W * y + 40, W * (y + 1), (byte) 0);
                Arrays.fill(labels, W * y + 40, W * (y + 1), (byte) 4);
            }
        }
        for (int y = 40; y <= 180; y++) labels[W * y + 40] = 1;
        assertEquals(4, PairedStaffHeader.read(labels, gray, W, H, bar(120)).fifths());
        assertEquals(3, PairedStaffHeader.read(labels, gray, W, H, bar(115)).fifths());
        // The segmentation still claims a sharp, but the lower raster is blank.
        for (int y = 140; y < 180; y++) Arrays.fill(gray, W * y + 116, W * y + 127, (byte) 255);
        assertEquals(3, PairedStaffHeader.read(labels, gray, W, H, bar(120)).fifths());
    }

    private OmrScoreInterpreter.Analysis fadedPair() {
        Arrays.fill(gray, (byte) 255);
        for (int top : new int[]{40, 140}) {
            stamp(47, top - 1, BASS, 3);
            stamp(83, top + 12, FLAT, 3);
            stamp(94, top - 3, FLAT, 3);
            for (int y = top; y <= top + 40; y += 10)
                Arrays.fill(gray, W * y + 40, W * (y + 1), (byte) 0);
        }
        for (int y = 40; y <= 180; y++) labels[W * y + 40] = 1;
        return new OmrScoreInterpreter.Analysis(
                List.of(event(0, 0, .4f, 0), event(0, 1, .4f, 0)), List.of(), List.of());
    }

    @Test public void missingRailLabelsAllowTwoCompletePrintedStaves() {
        var score = fadedPair();
        var bars = List.of(bar(112));
        var read = PairedStaffHeader.opening(score, bars, labels, gray, W, H);
        assertNotNull(read);
        assertEquals(-2, read.fifths());
        assertEquals(ScoreNoteEvent.CLEF_BASS, read.upper());
        assertEquals(ScoreNoteEvent.CLEF_BASS, read.lower());
        Arrays.fill(gray, 180 * W + 40, 181 * W, (byte) 255);
        assertNull(PairedStaffHeader.opening(score, bars, labels, gray, W, H));
    }

    @Test public void fadedPairNeedsBothPrintedCopiesAndNoConflictingClef() {
        var score = fadedPair();
        var bars = List.of(bar(112));
        var conflict = new OmrScoreInterpreter.Analysis(
                List.of(score.notes().get(0).withClef(ScoreNoteEvent.CLEF_TREBLE), score.notes().get(1)),
                List.of(), List.of());
        assertNull(PairedStaffHeader.opening(conflict, bars, labels, gray, W, H));
        for (int y = 136; y < 164; y++) if (y % 10 != 0)
            Arrays.fill(gray, y * W + 94, y * W + 104, (byte) 255);
        assertNull(PairedStaffHeader.opening(score, bars, labels, gray, W, H));
    }

    @Test public void onlyTwoConfirmedCutSignsCanOwnAOneSidedStem() {
        var row = List.of(event(0, 1, .025f, 0).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY).withStemDirection(0),
                event(0, 1, .055f, 0).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY).withStemDirection(-1), event(0, 0, .3f, 1));
        var page = new ScorePageInterpretation(List.of(bar(82)), row)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 2)));
        common(true, false);
        assertSame(page, PairedStaffHeader.commonNoteAliases(page, labels, gray, W, H));
        common(true, true);
        assertEquals(List.of(row.get(2)), PairedStaffHeader.commonNoteAliases(page, labels, gray, W, H).notes());
    }

    @Test public void fadedCompoundNeedsAllFourDigits() {
        var score = fadedPair();
        var bars = List.of(bar(112));
        for (int top : new int[]{140, 40}) {
            stamp(116, top, new int[] {
                    0x1f80, 0x38e0, 0x7c70, 0x7c78, 0x7c7c, 0x7c7c, 0x183e, 0x3e,
                    0x1f3e, 0x3ffe, 0x7cfe, 0xf87e, 0xf87e, 0x1f87e, 0x1f87c, 0xf87c,
                    0xf878, 0x7c78, 0x3cf0, 0x1fc0,
            }, 5);
            stamp(116, top + 19, new int[] {
                    0x0, 0xfe0, 0x3878, 0x701c, 0xe01e, 0xe01e, 0xe03e, 0xe07e,
                    0x73fe, 0x3ffc, 0x3ffc, 0x7ff0, 0xfff8, 0x1ff9c, 0x1fc0e, 0x1f806,
                    0x1f006, 0xf006, 0xf00e, 0x781c, 0x3ef8, 0xfe0,
            }, 5);
            for (int y = top; y <= top + 40; y += 10)
                Arrays.fill(gray, W * y + 40, W * (y + 1), (byte) 0);
            var header = PairedStaffHeader.opening(score, bars, labels, gray, W, H);
            assertNotNull(header);
            if (top == 140) assertNull(header.meter());
            else assertEquals(new ScoreMeterChange(0, 6, 8), header.meter());
        }
    }

    @Test public void clippedOpeningKeepsTheWholePrintedNumeral() {
        header(false, false);
        for (int y = 40; y <= 180; y++) gray[W * y + 40] = 0;
        var h = PairedStaffHeader.read(labels, gray, W, H, bar(65));
        assertNotNull(h);
        assertEquals(new ScoreMeterChange(0, 3, 4), h.meter());
        assertTrue(h.right() >= 103);
    }

    @Test public void clippedOpeningNeedsAnActualConnectedBarline() {
        header(false, false);
        assertNull(PairedStaffHeader.read(labels, gray, W, H, bar(65)));
        header(false, true);
        for (int y = 40; y <= 180; y++) gray[W * y + 40] = 0;
        assertNull(PairedStaffHeader.read(labels, gray, W, H, bar(65)));
    }

    @Test public void spuriousSemanticRuleNeedsTenIndependentPrintedLines() {
        header(false, false);
        Arrays.fill(labels, 165 * W + 100, 165 * W + 150, (byte) 4);
        var h = PairedStaffHeader.read(labels, gray, W, H, bar(120));
        assertNotNull(h);
        assertEquals(new ScoreMeterChange(0, 3, 4), h.meter());
        Arrays.fill(gray, 165 * W + 40, 166 * W, (byte) 0);
        assertNull(PairedStaffHeader.read(labels, gray, W, H, bar(120)));
    }

    @Test public void matchingMeterAloneCanOnlyOwnStemlessAliasesInBothHands() {
        header(false, false);
        for (int y = 40; y <= 180; y++) gray[W * y + 40] = 0;
        for (int top : new int[] {40, 140}) {
            for (int y = top - 1; y <= top + 40; y++) {
                if ((y - top) % 10 == 0) continue;
                Arrays.fill(gray, y * W + 47, y * W + 80, (byte) 255);
                Arrays.fill(labels, y * W + 47, y * W + 80, (byte) 0);
            }
        }
        var m = bar(65);
        var a = event(0, 0, .08f, 0).withStemDirection(0);
        var b = event(0, 1, .08f, 0).withStemDirection(0);
        var c = event(0, 0, .3f, 0);
        var d = event(0, 1, .4f, 0);
        var e = a.withStaffStep(6).withBoundaryTies(1);
        var f = b.withStaffStep(6);
        var notes = List.of(a, b, e, f, c, d);
        var score = new OmrScoreInterpreter.Analysis(notes, List.of(), List.of());
        var evidence = PairedStaffHeader.opening(score, List.of(m), labels, gray, W, H);
        assertNotNull(evidence);
        assertTrue(evidence.upper() < 0 && evidence.lower() < 0);
        assertEquals(new ScoreMeterChange(0, 3, 4), evidence.meter());
        var original = new MeterChangeDetector.OpeningMeterOwnership(notes, null);
        assertEquals(List.of(c, d), PairedStaffHeader.own(original, evidence, m, W).notes());
        for (var protectedNotes : List.of(List.of(a, b, e, f, c), List.of(a, b, c, d),
                List.of(a, b, e, f.withStaffStep(5), c, d),
                List.of(a, b, e.withBoundaryTies(4), f, c, d),
                List.of(a, b.withStemDirection(1), e, f, c, d))) {
            var other = new OmrScoreInterpreter.Analysis(protectedNotes, List.of(), List.of());
            assertNull(PairedStaffHeader.opening(other, List.of(m), labels, gray, W, H));
        }
    }


    @Test public void clippedBassCurveNeedsBothDotsAndANumeralAlias() {
        header(false, false);
        for (int y = 40; y <= 180; y++) gray[W * y + 40] = 0;
        var m = bar(65);
        var dot = event(0, 1, .02f, 0).withStemDirection(0).withStaffStep(7);
        var digit = event(0, 0, .08f, 0).withStemDirection(0);
        var music = event(0, 1, .3f, 0);
        var notes = List.of(dot, digit, music);
        var score = new OmrScoreInterpreter.Analysis(notes, List.of(), List.of());
        var evidence = PairedStaffHeader.opening(score, List.of(m), labels, gray, W, H);
        var original = new MeterChangeDetector.OpeningMeterOwnership(notes, null);
        assertEquals(List.of(music), PairedStaffHeader.own(original, evidence, m, W).notes());
        for (var control : List.of(List.of(dot, music), List.of(dot.withStemDirection(1), digit, music),
                List.of(dot.withStaffStep(4), digit, music), List.of(dot.withBoundaryTies(4), digit, music))) {
            var other = new OmrScoreInterpreter.Analysis(control, List.of(), List.of());
            var header = PairedStaffHeader.opening(other, List.of(m), labels, gray, W, H);
            var prior = new MeterChangeDetector.OpeningMeterOwnership(control, null);
            assertTrue(PairedStaffHeader.own(prior, header, m, W).notes().contains(control.get(0)));
        }
        for (int y = 153; y <= 157; y++) Arrays.fill(gray, y * W + 70, y * W + 77, (byte) 255);
        var partial = PairedStaffHeader.opening(score, List.of(m), labels, gray, W, H);
        assertEquals(List.of(dot, music), PairedStaffHeader.own(original, partial, m, W).notes());
    }


    @Test public void fragmentedSingleBassNeedsBothViewsAndNoOctaveMarks() {
        header(false, false);
        for (int y = 38; y <= 80; y++) {
            for (int x = 47; x <= 76; x++) if (x % 5 != 0) labels[y * W + x] = 0;
        }
        var source = gray.clone();
        assertTrue(PairedStaffHeader.fragmentedOpeningBass(labels, gray, source, W, H, 40, 10, 130));
        assertFalse(PairedStaffHeader.fragmentedOpeningBass(labels, gray, source, W, H, 40, 10, 69));
        for (int y = 53; y <= 57; y++) Arrays.fill(source, y * W + 70, y * W + 77, (byte) 255);
        assertFalse(PairedStaffHeader.fragmentedOpeningBass(labels, gray, source, W, H, 40, 10, 130));
        source = gray.clone();
        for (int y = 25; y <= 34; y++) Arrays.fill(source, y * W + 55, y * W + 63, (byte) 0);
        assertFalse(PairedStaffHeader.fragmentedOpeningBass(labels, gray, source, W, H, 40, 10, 130));
        Arrays.fill(labels, (byte) 0);
        assertFalse(PairedStaffHeader.fragmentedOpeningBass(labels, gray, gray, W, H, 40, 10, 130));
    }


    private ScoreNoteEvent openingAttack(int x, int step, int stem) {
        return new ScoreNoteEvent(0, (x - 78) / 354f, step, 0, 1, (80 - step * 5f) / H,
                false, 0, 0).withBeamAndStem(0, stem, 1);
    }

    private MeterChangeDetector.OpeningMeterOwnership singleHeader(
            MeterChangeDetector.OpeningMeterOwnership prior, byte[] source) {
        var staff = new PlayingTechniqueDetector.Staff(40, 80, 10, 0, 1);
        return PairedStaffHeader.ownSingle(prior, List.of(staff), List.of(bar(78)),
                labels, gray, source, W, H);
    }

    @Test public void bothDigitsCanExplainMultipleOpeningHeads() {
        header(false, false);
        var first = openingAttack(92, 7, 0);
        var last = openingAttack(99, 1, 0);
        var music = openingAttack(130, 5, 1);
        var prior = new MeterChangeDetector.OpeningMeterOwnership(List.of(first, last, music), null);
        var read = singleHeader(prior, gray.clone());
        assertEquals(new ScoreMeterChange(0, 3, 4), read.meter());
        assertEquals(List.of(music), read.notes());
        byte[] broken = gray.clone();
        for (int y = 41; y < 60; y++)
            Arrays.fill(broken, y * W + 86, y * W + 106, (byte) 255);
        assertSame(prior, singleHeader(prior, broken));
        assertSame(prior, singleHeader(prior, null));
        assertEquals(read, singleHeader(prior, gray));
    }

    @Test public void compactAttacksAndIndependentMusicKeepTheirOwnership() {
        header(false, false);
        var first = openingAttack(92, 7, 0);
        var music = openingAttack(130, 5, 1);
        for (var attack : List.of(first.withStemDirection(1), first.withBeamAndStem(0, 0, 4),
                first.withBoundaryTies(4), first.withCompactOpening(),
                first.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FLAT), first.withBeamAndStem(1, 0), openingAttack(107, 5, 1))) {
            var prior = new MeterChangeDetector.OpeningMeterOwnership(List.of(first, attack, music), null);
            assertSame(prior, singleHeader(prior, gray.clone()));
        }
        var known = new MeterChangeDetector.OpeningMeterOwnership(
                List.of(first, music), new ScoreMeterChange(0, 6, 8));
        assertSame(known, singleHeader(known, gray.clone()));
    }


    @Test public void alignedHeadsAloneCannotSupplyTwoPrintedDigits() {
        header(false, false);
        for (int y = 40; y <= 80; y++) {
            if (y % 10 == 0) continue;
            Arrays.fill(gray, y * W + 86, y * W + 106, (byte) 255);
            Arrays.fill(labels, y * W + 86, y * W + 106, (byte) 0);
        }
        for (int y : new int[] {45, 65}) {
            for (int j = -4; j <= 4; j++) {
                Arrays.fill(gray, (y + j) * W + 89, (y + j) * W + 101, (byte) 0);
                Arrays.fill(labels, (y + j) * W + 89, (y + j) * W + 101, (byte) 2);
            }
        }
        var prior = new MeterChangeDetector.OpeningMeterOwnership(List.of(
                openingAttack(95, 7, 0), openingAttack(95, 3, 0), openingAttack(131, 1, 1)), null);
        assertSame(prior, singleHeader(prior, gray.clone()));
    }


    @Test public void onlyUnprotectedPredictionsInsideTheBassClefCanBeConsumed() {
        header(false, false);
        var body = PairedStaffHeader.openingBassBounds(labels, gray, gray.clone(), W, H, 40, 10, 130);
        assertNotNull(body);
        assertTrue(body.matchesClefEnd(68, 10));
        assertFalse(body.matchesClefEnd(52, 10));
        assertFalse(body.matchesClefEnd(90, 10));
        var lobe = openingAttack(92, 6, 0);
        assertTrue(body.owns(lobe, 51));
        assertFalse(body.owns(lobe, 92));
        assertFalse(body.owns(lobe.withStemDirection(1), 51));
        assertFalse(body.owns(lobe.withCompactOpening(), 51));
        assertFalse(body.owns(lobe.withBeamAndStem(0, 0, 4), 51));
        assertFalse(body.owns(lobe.withBoundaryTies(4), 51));
        assertFalse(body.owns(lobe.withStaffStep(1), 51));
        var dotted = new ScoreNoteEvent(0, .01f, 6, 0, 1, .2f, false, 1, 0).withBeamAndStem(0, 0, 1);
        assertTrue(body.owns(dotted, 51));
        assertFalse(body.owns(dotted, 71));
    }

    @Test public void openingClefBulbCanBeAHeadOnlyInsideAConfirmedHeader() {
        header(false, false);
        for (int y = 47; y <= 53; y++)
            Arrays.fill(labels, y * W + 48, y * W + 56, (byte) 2);
        assertTrue(meterCut());
        labels[68 * W + 82] = 2;
        assertFalse(meterCut());
        labels[68 * W + 82] = 1;
        assertFalse(meterCut());
        labels[68 * W + 82] = 0;
        for (int y = 61; y <= 79; y++) Arrays.fill(gray, y * W + 86, y * W + 106, (byte) 255);
        assertFalse(meterCut());
    }

    private boolean meterCut() {
        return PairedStaffHeader.bassMeterAtCut(labels, gray, W, H, 44, 95, 40, 10, 20, 100);
    }

    private OmrScoreInterpreter.Analysis readSingleKey(OmrScoreInterpreter.Analysis score, byte[] source) {
        var staff = new PlayingTechniqueDetector.Staff(40, 80, 10, 0, 1);
        var prior = new MeterChangeDetector.OpeningMeterOwnership(score.notes(), null);
        return PairedStaffHeader.singleKey(score, prior, List.of(staff), List.of(bar(78)),
                labels, gray, source, W, H).score();
    }

    @Test public void isolatedKeyNeedsACompleteClefSpecificRunAndPrintedMeter() {
        header(true, false);
        var attack = openingAttack(161, 6, 1).withClef(ScoreNoteEvent.CLEF_BASS);
        var later = new ScoreKeyChange(2, 2);
        var score = new OmrScoreInterpreter.Analysis(List.of(attack), List.of(later), List.of());
        var recovered = readSingleKey(score, gray.clone());
        assertEquals(List.of(new ScoreKeyChange(0, -3), later), recovered.keyChanges());
        assertEquals(score.notes(), recovered.notes());
        assertEquals(recovered.keyChanges(), readSingleKey(score, gray).keyChanges());
        assertSame(recovered, readSingleKey(recovered, gray.clone()));
        byte[] damaged = gray.clone();
        for (int y = 35; y < 68; y++)
            if (y % 10 != 0) Arrays.fill(damaged, y * W + 94, y * W + 105, (byte) 255);
        assertSame(score, readSingleKey(score, damaged));
        damaged = gray.clone();
        for (int y = 61; y < 80; y++)
            if (y % 10 != 0) Arrays.fill(damaged, y * W + 122, y * W + 144, (byte) 255);
        assertSame(score, readSingleKey(score, damaged));
        header(false, false);
        assertSame(score, readSingleKey(score, gray));
    }

    @Test public void realOpeningMusicAndWrongClefBlockSoloKeyRecovery() {
        header(true, false);
        for (var attack : List.of(openingAttack(161, 6, 1).withClef(ScoreNoteEvent.CLEF_TREBLE),
                openingAttack(100, 6, 0).withCompactOpening().withClef(ScoreNoteEvent.CLEF_BASS),
                openingAttack(100, 6, 0).withBeamAndStem(0, 0, 4).withClef(ScoreNoteEvent.CLEF_BASS),
                openingAttack(100, 6, 1).withClef(ScoreNoteEvent.CLEF_BASS))) {
            var score = new OmrScoreInterpreter.Analysis(List.of(attack), List.of(), List.of());
            assertSame(score, readSingleKey(score, gray.clone()));
        }
    }

    private MeterChangeDetector.OpeningMeterOwnership readKeyAndMeter(
            List<ScoreNoteEvent> notes, ScoreMeterChange meter) {
        var score = new OmrScoreInterpreter.Analysis(notes, List.of(), List.of());
        var prior = new MeterChangeDetector.OpeningMeterOwnership(notes, meter);
        var staff = new PlayingTechniqueDetector.Staff(40, 80, 10, 0, 1);
        return PairedStaffHeader.singleKey(score, prior, List.of(staff), List.of(bar(78)),
                labels, gray, gray.clone(), W, H).ownership();
    }

    @Test public void keyAndMeterBoundariesCanExplainAdjacentHeaderPredictions() {
        header(true, false);
        var key = openingAttack(96, 7, 0).withClef(ScoreNoteEvent.CLEF_BASS);
        var digit = openingAttack(130, 1, 0).withClef(ScoreNoteEvent.CLEF_BASS);
        var music = openingAttack(164, 6, 1).withClef(ScoreNoteEvent.CLEF_BASS);
        var read = readKeyAndMeter(List.of(key, digit, music), null);
        assertEquals(new ScoreMeterChange(0, 3, 4), read.meter());
        assertEquals(List.of(music), read.notes());
        var known = new ScoreMeterChange(0, 6, 8);
        assertEquals(known, readKeyAndMeter(List.of(key, digit, music), known).meter());
        assertNull(readKeyAndMeter(List.of(key, music), null).meter());
        assertNull(readKeyAndMeter(List.of(key, digit), null).meter());
        for (var genuine : List.of(digit.withCompactOpening(), digit.withStemDirection(1),
                digit.withBoundaryTies(4), digit.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FLAT),
                digit.withBeamAndStem(0, 0, 4), openingAttack(144, 6, -1))) {
            var notes = List.of(key, digit, genuine, music);
            assertEquals(notes, readKeyAndMeter(notes, null).notes());
        }
    }

    @Test public void pairedFourFourDoesNotRequireBothClefVotes() {
        var opening = bar(116);
        var next = new MeasureRegion(.92f, .98f, opening.top(), opening.bottom());
        var bars = List.of(opening, next);
        var quarter = new ScoreMeterChange(0, 1, 4);
        var shortReading = List.of(quarter);
        var first = new ScoreNoteEvent(0, .2f, 3, 0, 2, .3f, false, 0, 0, 0, 2);
        var second = new ScoreNoteEvent(1, .2f, 4, 1, 2, .7f, false, 0, 0, 0, 2);
        var contradiction = List.of(first, second);

        meterWithOneClef(FOUR, FOUR);
        var printed = PairedStaffHeader.read(labels, gray, W, H, opening);
        assertNotNull(printed);
        assertEquals(ScoreNoteEvent.CLEF_UNKNOWN, printed.upper());
        assertEquals(ScoreNoteEvent.CLEF_BASS, printed.lower());
        assertEquals(new ScoreMeterChange(0, 4, 4), printed.meter());
        assertEquals(List.of(printed.meter()), PairedStaffHeader.repairContradictedShortMeter(
                shortReading, null, contradiction, bars, labels, gray, W, H));
        assertSame(shortReading, PairedStaffHeader.repairContradictedShortMeter(
                shortReading, null, List.of(first), bars, labels, gray, W, H));

        meterWithOneClef(ONE, ONE);
        printed = PairedStaffHeader.read(labels, gray, W, H, opening);
        assertNotNull(printed);
        assertEquals(quarter, printed.meter());
        assertSame(shortReading, PairedStaffHeader.repairContradictedShortMeter(
                shortReading, null, contradiction, bars, labels, gray, W, H));

        meterWithOneClef(FOUR, THREE);
        assertSame(shortReading, PairedStaffHeader.repairContradictedShortMeter(
                shortReading, null, contradiction, bars, labels, gray, W, H));

        meterWithOneClef(FOUR, FOUR);
        for (int row = 130; row < 180; row++) Arrays.fill(labels, row * W + 42, row * W + 77, (byte) 0);
        assertSame(shortReading, PairedStaffHeader.repairContradictedShortMeter(
                shortReading, null, contradiction, bars, labels, gray, W, H));
    }

    private void meterWithOneClef(int[] topNumerator, int[] bottomNumerator) {
        Arrays.fill(gray, (byte) 255);
        Arrays.fill(labels, (byte) 0);
        for (int top : new int[]{40, 140}) {
            stamp(47, top - 1, BASS, top == 40 ? 0 : 3);
            stamp(87, top, top == 40 ? topNumerator : bottomNumerator, 5);
            stamp(87, top + 20, FOUR, 5);
            for (int y = top; y <= top + 40; y += 10) {
                Arrays.fill(gray, W * y + 40, W * (y + 1), (byte) 0);
                Arrays.fill(labels, W * y + 40, W * (y + 1), (byte) 4);
            }
        }
        for (int y = 40; y <= 180; y++) labels[W * y + 40] = 1;
    }

    private static final int[] ONE = {
        0x0,0x7e0,0x7f0,0x7f0,0x7f8,0x7f8,0x7fc,0x7fc,0x7ee,0x7e6,0x7e2,0x7e0,
        0x7e0,0x7e0,0x7e0,0x7e0,0x7e0,0x7e0,0x7f0,0x1ff8,0x0
    };
    // Synthetic Bravura (SIL OFL) G clef, as used by the header matcher.
    private static final int[] G_CLEF = {
            0x60000, 0xf0000, 0x1f8000, 0x1fc000, 0x3fc000, 0x3fe000, 0x37e000, 0x61e000,
            0x60f000, 0x607000, 0x607000, 0x603000, 0x703000, 0x703000, 0x783000, 0x383000,
            0x3c3000, 0x3e3000, 0x1f3000, 0x1fb000, 0xff000, 0xff000, 0x7f800, 0x3fc00,
            0x1fe00, 0xff00, 0x7f80, 0x7fc0, 0x7fe0, 0x4ff0, 0xc7f8, 0xc1f8,
            0xc0fc, 0xc07c, 0x1fc07e, 0x7ff03e, 0xfff81f, 0x1fffc1f, 0x1fffe0f, 0x3fffe0f,
            0x3f19f0f, 0x7c30f07, 0x7c30707, 0x7830707, 0x7830706, 0x783060e, 0x382060e, 0x3860c0c,
            0x386381c, 0x1c62038, 0xe60070, 0x7e01e0, 0x1fff80, 0xffc00, 0xc0000, 0xc0000,
            0xc0000, 0xc0000, 0x80000, 0x180700, 0x180fc0, 0x181fc0, 0x181fe0, 0x181fe0,
            0x181fe0, 0xc1fe0, 0xc0fc0, 0x603c0, 0x38380, 0x1ff00, 0x1000,
    };

    @Test public void lowerHeaderCanFollowItsOwnSlantedDivider() {
        Arrays.fill(gray, (byte) 255);
        for (int top : new int[]{40, 140}) {
            int origin = top == 40 ? 40 : 46;
            stamp(origin + 9, top - 14, G_CLEF, 3);
            stamp(origin + 44, top + 2, FLAT, 3);
            stamp(origin + 55, top - 13, FLAT, 3);
            stamp(origin + 66, top + 7, FLAT, 3);
            for (int y = top; y <= top + 40; y += 10)
                for (int j = origin; j < origin + 180; j++) gray[y * W + j] = 0;
        }
        var hi = StaffPitchTrack.linear(W, 80, 10, 0);
        var lo = StaffPitchTrack.linear(W, 180, 10, 0);
        assertTrue(PairedStaffHeader.offsetTreblePrefix(labels, gray, W, H, 40, 10, hi, lo, 160, 166));
        assertFalse(PairedStaffHeader.offsetTreblePrefix(labels, gray, W, H, 40, 10, hi, lo, 160, 174));
        for (int y = 159; y <= 170; y++)
            for (int x = 132; x < 147; x++) gray[y * W + x] = 0;
        assertFalse(PairedStaffHeader.offsetTreblePrefix(labels, gray, W, H, 40, 10, hi, lo, 160, 166));
    }

    @Test public void ruleRejectsHeadsProtrudingFromItsShaft() {
        Arrays.fill(gray, (byte) 255);
        for (int y = 50; y <= 110; y++)
            for (int x = 98; x <= 102; x++) {
                gray[y * W + x] = 15;
                labels[y * W + x] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
        for (int y = 99; y <= 102; y++)
            for (int x = 99; x <= 101; x++) labels[y * W + x] = OmrMeasurePostProcessor.NOTEHEAD;
        assertTrue(OmrMeasurePostProcessor.enclosedDivider(labels, gray, gray.clone(), W, H, 100, 50, 110, 15) > 0);
        byte[] interrupted = gray.clone();
        Arrays.fill(interrupted, 70 * W, 87 * W, (byte) 255);
        assertEquals(0, OmrMeasurePostProcessor.enclosedDivider(labels, gray, interrupted, W, H, 100, 50, 110, 15));
        for (int y = 93; y <= 104; y++)
            for (int x = 85; x <= 98; x++) labels[y * W + x] = OmrMeasurePostProcessor.NOTEHEAD;
        assertEquals(0, OmrMeasurePostProcessor.enclosedDivider(labels, gray, gray.clone(), W, H, 100, 50, 110, 15));
    }

    @Test public void aHeadAcrossTheCandidateRequiresPrintedSupport() {
        Arrays.fill(gray, (byte) 255);
        for (int y = 80; y < 93; y++)
            for (int x = 91; x <= 109; x++) {
                labels[y * W + x] = OmrMeasurePostProcessor.NOTEHEAD;
                gray[y * W + x] = 45;
            }
        byte[] blank = new byte[gray.length];
        Arrays.fill(blank, (byte) 255);
        assertTrue(OmrMeasurePostProcessor.straddlingHead(labels, gray, gray.clone(), W, H, 100, 50, 110, 15));
        assertFalse(OmrMeasurePostProcessor.straddlingHead(labels, gray, blank, W, H, 100, 50, 110, 15));
        assertFalse(OmrMeasurePostProcessor.straddlingHead(labels, gray, gray.clone(), W, H, 109, 50, 110, 15));
    }

    @Test public void counterVetoNeedsTwoCompleteFivesOverFours() {
        int[] five = {
                0x1c3c, 0x3ffc, 0x1ffc, 0x1ffc, 0x7fc, 0x4, 0x6, 0x7e6,
                0x1ffe, 0x3f0e, 0x3e06, 0x7e00, 0x7c3c, 0x7c7e, 0x7c7e, 0x7c7e,
                0x7e7e, 0x3e3e, 0x3f1c, 0xff8, 0x3e0,
        };
        header(false, THREE, THREE);
        assertEquals(List.of(new ScoreMeterChange(0, 3, 4)), rasterHeader());
        header(false, five, five);
        assertTrue(rasterHeader().isEmpty());
        var a = new MeterChangeDetector.Crop(86, 39, 107, 81, 40, 10);
        var b = new MeterChangeDetector.Crop(85, 139, 108, 181, 140, 10);
        assertTrue(PairedStaffHeader.pairedFiveFour(labels, gray, W, H, a, b));
        Arrays.fill(gray, 160 * W, gray.length, (byte) 255);
        assertFalse(PairedStaffHeader.pairedFiveFour(labels, gray, W, H, a, b));
        header(false, five, THREE);
        assertFalse(PairedStaffHeader.pairedFiveFour(labels, gray, W, H, a, b));
    }

    private List<ScoreMeterChange> rasterHeader() {
        return MeterChangeDetector.rasterCandidates(labels, gray, W, H, List.of(bar(104)),
                List.of(event(0, 0, .15f, 0), event(0, 1, .15f, 0)), true, null, null);
    }

    @Test public void registeredMarginCopiesMustAgreeBeforeTheAttack() {
        var crops = List.of(new MeterChangeDetector.Crop(86, 39, 107, 81, 40, 10),
                new MeterChangeDetector.Crop(85, 139, 108, 181, 140, 10));
        var notes = List.of(event(0, 0, .15f, 0), event(0, 1, .15f, 0));
        var bars = List.of(bar(121));
        header(false, false);
        assertEquals(List.of(new ScoreMeterChange(0, 3, 4)),
                PairedStaffHeader.pairedHeaders(List.of(), crops, labels, gray, W, H, bars, notes));
        header(false, true);
        assertTrue(PairedStaffHeader.pairedHeaders(List.of(), crops, labels, gray, W, H, bars, notes).isEmpty());
        header(false, false);
        Arrays.fill(labels, 120 * W, labels.length, (byte) 0);
        assertTrue(PairedStaffHeader.pairedHeaders(List.of(), crops, labels, gray, W, H, bars, notes).isEmpty());
    }

    @Test public void pairedBassChangeNeedsBothBodiesAndLabels() {
        header(false, false);
        assertTrue(PairedStaffHeader.pairedBassEntry(labels, gray, gray.clone(), W, H, 40, 10, 140, 10, 129));
        var raw = gray.clone();
        Arrays.fill(raw, 120 * W, raw.length, (byte) 255);
        assertFalse(PairedStaffHeader.pairedBassEntry(labels, gray, raw, W, H, 40, 10, 140, 10, 129));
        Arrays.fill(labels, 120 * W, labels.length, (byte) 0);
        assertFalse(PairedStaffHeader.pairedBassEntry(labels, gray, gray, W, H, 40, 10, 140, 10, 129));
    }

    @Test public void sharedHeaderDriftRequiresTwoCompleteCopiesAndARecurringKey() {
        common(false, false);
        for (int top : new int[] {40, 140}) {
            for (int y = top; y <= top + 40; y++) {
                System.arraycopy(gray, y * W + 81, gray, y * W + 102, 35);
                System.arraycopy(labels, y * W + 81, labels, y * W + 102, 35);
                if (y % 10 != 0) {
                    Arrays.fill(gray, y * W + 81, y * W + 102, (byte) 255);
                    Arrays.fill(labels, y * W + 81, y * W + 102, (byte) 0);
                }
            }
            stamp(83, top + 12, FLAT, 3);
            // The physical rules sit one space below the segmented rails.
            for (int y = top - 10; y <= top + 40; y += 10)
                Arrays.fill(labels, y * W + 40, (y + 1) * W, (byte) (y == top + 40 ? 0 : 4));
            Arrays.fill(gray, top * W + 40, top * W + 55, (byte) 255);
        }
        var notes = List.of(event(0, 0, .28f, 0));
        var score = new OmrScoreInterpreter.Analysis(notes, List.of(new ScoreKeyChange(1, -1)), List.of());
        var bars = List.of(bar(114), new MeasureRegion(.1f, .9f, .92f, .99f));
        var evidence = PairedStaffHeader.opening(score, bars, labels, gray, W, H);
        assertNotNull(evidence);
        assertEquals(-1, evidence.fifths());
        assertEquals(new ScoreMeterChange(0, 4, 4), evidence.meter());
        var conflict = new OmrScoreInterpreter.Analysis(notes, List.of(new ScoreKeyChange(1, 1)), List.of());
        assertNull(PairedStaffHeader.opening(conflict, bars, labels, gray, W, H));
        byte[] erased = gray.clone();
        for (int y = 140; y < 180; y++) if (y % 10 != 0)
            Arrays.fill(erased, y * W + 81, y * W + 100, (byte) 255);
        assertNull(PairedStaffHeader.opening(score, bars, labels, gray, erased, W, H));
        Arrays.fill(gray, 160 * W, 161 * W, (byte) 255);
        assertNull(PairedStaffHeader.opening(score, bars, labels, gray, W, H));
    }

    @Test public void recoverPairedCommonTimeBeforePickupAcrossMultipleSystems() {
        common(false, false);
        var aliases = List.of(event(0, 0, .04f, 0).withStemDirection(0),
                event(0, 1, .04f, 0).withStemDirection(0), event(0, 0, .48f, 1).withStemDirection(1));
        var score = new OmrScoreInterpreter.Analysis(aliases, List.of(), List.of());
        var opening = bar(82);
        var rows = List.of(opening, new MeasureRegion(.2f, .9f, .91f, .99f));
        var proof = PairedStaffHeader.opening(score, rows, labels, gray, gray.clone(), W, H);
        assertNotNull(proof);
        var initial = new MeterChangeDetector.OpeningMeterOwnership(aliases, null);
        var result = PairedStaffHeader.own(initial, proof, opening, W);
        assertEquals(List.of(aliases.get(2)), result.notes());
        assertEquals(new ScoreMeterChange(0, 4, 4), result.meter());
        var digest = ScoreClockContextCapture.digest(gray);
        var origin = new ScoreClockContextSource.Origin("", -1, 0, W, H, digest,
                ScoreClockContextCapture.digest(labels));
        var context = new ScoreClockContextSource(origin, 1, 1, 0, List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        var page = new ScorePageInterpretation(List.of(opening), result.notes(), 1,
                List.of(), List.of(), List.of(result.meter()), List.of()).withClockContextSource(context);
        var captured = PairedStaffHeader.retainTimeSign(page, proof, result, gray, W, H);
        assertTrue(PairedStaffHeader.ownsOpeningCenter(captured, labels, gray, W, H, 94, 60));
        assertTrue(PairedStaffHeader.ownsOpeningCenter(captured, labels, gray, W, H, 94, 160));
        assertFalse(PairedStaffHeader.ownsOpeningCenter(captured, labels, gray, W, H, 94, 115));
        assertFalse(PairedStaffHeader.ownsOpeningCenter(captured, labels, gray, W, H, 183, 60));
        assertFalse(PairedStaffHeader.ownsOpeningCenter(page, labels, gray, W, H, 94, 60));
        byte[] blank = gray.clone();
        Arrays.fill(blank, 125 * W, blank.length, (byte) 255);
        assertFalse(PairedStaffHeader.ownsOpeningCenter(captured, labels, blank, W, H, 94, 160));
        assertNull(PairedStaffHeader.opening(score, rows, labels, gray, blank, W, H));
        assertNull(PairedStaffHeader.opening(score, rows, labels, gray, gray, W, H));
        for (int y = 30; y <= 72; y++) gray[W * y + 87] = 0;
        assertNull(PairedStaffHeader.opening(score, rows, labels, gray, gray.clone(), W, H));
        common(true, true);
        assertNull(PairedStaffHeader.opening(score, rows, labels, gray, gray.clone(), W, H));
    }

    @Test public void readsStackedFivesAtThePlayableEdgeOnlyWithBothCopies() {
        int[] five = {
                0x1c3c, 0x3ffc, 0x1ffc, 0x1ffc, 0x7fc, 0x4, 0x6, 0x7e6,
                0x1ffe, 0x3f0e, 0x3e06, 0x7e00, 0x7c3c, 0x7c7e, 0x7c7e, 0x7c7e,
                0x7e7e, 0x3e3e, 0x3f1c, 0xff8, 0x3e0};
        var measures = List.of(new MeasureRegion(105f / W, .9f, 0, 1));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(40, 80, 10, 0, 2),
                new PlayingTechniqueDetector.Staff(140, 180, 10, 1, 2));
        Arrays.fill(gray, (byte) 255);
        for (int top : new int[]{40, 140}) {
            stamp(87, top, five, 5);
            stamp(87, top + 20, FOUR, 5);
        }
        byte[] source = gray.clone();
        assertEquals(new ScoreMeterChange(0, 5, 4), PairedStaffHeader.pairedEdgeMeter(
                labels, gray, source, W, H, measures, staffs));
        Arrays.fill(gray, 140 * W, 160 * W, (byte) 255);
        stamp(87, 140, THREE, 5);
        assertNull(PairedStaffHeader.pairedEdgeMeter(labels, gray, source, W, H, measures, staffs));
    }

    @Test public void softTouchingFlatsNeedTwoStaffCopiesAndAnotherSystem() {
        Arrays.fill(gray, (byte)255);
        int[] positions = {4, 1, 5, 2, 6};
        for (int top : new int[]{40,140}) {
            for (int i = 0; i < positions.length; i++)
                stamp(106+i*7, top-18+5*positions[i]+(top == 40 ? 0 : 10), FLAT, 3);
            for (int line = top; line <= top+40; line += 10)
                Arrays.fill(gray, W*line+40, W*(line+1), (byte)0);
        }
        byte[] softened = gray.clone();
        for (int y = 10; y < H-10; y++) for (int x = 90; x < 160; x++) {
            int total = 0;
            for (int k = -2; k <= 2; k++) for (int j = -2; j <= 2; j++)
                total += gray[(y+k)*W+x+j]&255;
            softened[y*W+x] = (byte)(total/25);
        }
        byte[] ink = new byte[2*W*H], mask = new byte[2*W*H];
        var rows = new ArrayList<PlayingTechniqueDetector.Staff>();
        for (int i = 0; i < 2; i++) {
            System.arraycopy(softened,0,ink,i*W*H,W*H);
            System.arraycopy(labels,0,mask,i*W*H,W*H);
            rows.add(new PlayingTechniqueDetector.Staff(40+i*H,80+i*H,10,0,2));
            rows.add(new PlayingTechniqueDetector.Staff(140+i*H,180+i*H,10,1,2));
        }
        var source = new ScorePageInterpretation(List.of(new MeasureRegion(.31f,.9f,.03f,.45f),
                new MeasureRegion(.31f,.9f,.53f,.95f)),List.of());
        assertEquals(List.of(new ScoreKeyChange(0,-5)),
                OpeningSignatureEvidence.apply(source,mask,ink,W,2*H,rows).keyChanges());
        Arrays.fill(ink, (H+110)*W, ink.length, (byte)255);
        assertSame(source,OpeningSignatureEvidence.apply(source,mask,ink,W,2*H,rows));
    }
}
