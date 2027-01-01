// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original procedural ink, with no retained score pixels or song positions. */
public class RawBeamedTwoBulbRestTest {
    static final class Scene {
        final int scale, w, h, dy;
        byte[] g;
        final List<ScoreNoteEvent> notes = new ArrayList<>();
        final List<MeasureRegion> bars = List.of(new MeasureRegion(0, 1, 0, 1));
        final List<SixteenthRestDetector.Staff> staffs;

        Scene() {
            this(1, 0, false);
        }

        Scene(int scale, int dy, boolean down) {
            this.scale = scale;
            this.dy = dy;
            w = 440 * scale;
            h = 300 * scale;
            g = new byte[w * h];
            Arrays.fill(g, (byte) 255);
            staffs =
                    List.of(
                            new SixteenthRestDetector.Staff(
                                    80 * scale, 136 * scale, 14 * scale, 0, 1));
            for (int y : new int[] {80, 94, 108, 122, 136}) box(12, y, 427, y);
            for (int y = 117 + dy; y <= 154 + dy; y++) {
                int x = (int) Math.round(213 - (y - 120 - dy) * .23);
                box(x, y, x + 2, y);
            }
            oval(205, 120 + dy, 5, 4);
            oval(202, 134 + dy, 5, 4);
            for (int x : new int[] {165, 250}) {
                int y = 145, stem = x + (down ? -8 : 8), tip = down ? 210 : 84;
                oval(x, y, 9, 7);
                box(stem, Math.min(y, tip), stem + (down ? -1 : 1), Math.max(y, tip));
                notes.add(
                        new ScoreNoteEvent(0, x / 440f, -1, 0, 1, y / 300f, false, 0, 2)
                                .withStemDirection(down ? -1 : 1));
            }
            box(down ? 156 : 173, down ? 210 : 84, down ? 242 : 259, down ? 214 : 88);
        }

        void box(int x1, int y1, int x2, int y2) {
            for (int y = Math.min(y1, y2) * scale; y < (Math.max(y1, y2) + 1) * scale; y++)
                for (int x = Math.min(x1, x2) * scale; x < (Math.max(x1, x2) + 1) * scale; x++)
                    if (x >= 0 && x < w && y >= 0 && y < h) g[y * w + x] = 0;
        }

        void erase(int x1, int y1, int x2, int y2) {
            for (int y = y1 * scale; y < (y2 + 1) * scale; y++)
                for (int x = x1 * scale; x < (x2 + 1) * scale; x++) g[y * w + x] = (byte) 255;
        }

        void oval(int cx, int cy, int rx, int ry) {
            for (int y = (cy - ry) * scale; y <= (cy + ry) * scale; y++)
                for (int x = (cx - rx) * scale; x <= (cx + rx) * scale; x++)
                    if (Math.pow((x - cx * scale) / (double) (rx * scale), 2)
                                    + Math.pow((y - cy * scale) / (double) (ry * scale), 2)
                            <= 1) g[y * w + x] = 0;
        }

        SixteenthRestDetector.Detection empty() {
            return new SixteenthRestDetector.Detection(List.of(), List.of());
        }

        SixteenthRestDetector.Detection add(SixteenthRestDetector.Detection old, long budget) {
            byte[] copy = g.clone();
            var result = RawBeamedTwoBulbRests.add(old, g, w, h, bars, staffs, notes, budget);
            assertArrayEquals(copy, g);
            return result;
        }

        List<ScoreRestEvent> rests() {
            return add(empty(), 8_000_000).rests();
        }

        void positive() {
            var r = rests();
            assertEquals(r.toString(), 1, r.size());
            assertEquals(.25, r.get(0).durationBeats(), 0);
        }

        void negative() {
            assertTrue(rests().toString(), rests().isEmpty());
        }
    }

    @Test
    public void detachedQuarterProposalRecoversAnUndottedTwoBulbRest() {
        var scene = afterLastAttack();
        var source = scene.g.clone();
        // Thick staff ink has a dot-sized interior on the raw scan.
        scene.box(12, 107, 427, 109);
        var q = quarterProposal();
        var actual = refine(scene, q, scene.g, source);
        assertEquals(List.of(new ScoreRestEvent(0, q.positionInMeasure(), q.pageY(), q.pageHeight(),
                0, 1, .25)), actual);
    }

    @Test
    public void detachedRestRequiresTheSecondBulbAndTailOnBothRasters() {
        var scene = afterLastAttack();
        var complete = scene.g.clone();
        var q = quarterProposal();
        scene.erase(195, 95, 210, 103);
        assertEquals(List.of(q), refine(scene, q, complete, scene.g));
        scene.g = complete.clone();
        scene.erase(197, 124, 211, 134);
        assertEquals(List.of(q), refine(scene, q, scene.g, complete));
    }

    @Test
    public void detachedRestRefinementPreservesASeparateDotOrAnExistingHead() {
        var scene = afterLastAttack();
        var q = quarterProposal();
        var plain = scene.g.clone();
        scene.oval(227, 101, 3, 3);
        assertEquals(List.of(q), refine(scene, q, plain, scene.g));
        scene.notes.add(new ScoreNoteEvent(0, 204f / 440, 2, 0, 1, 111f / 300, false, 0, 1));
        assertEquals(List.of(q), refine(scene, q, plain, plain));
    }

    @Test
    public void detachedRestRefinementLeavesTheOpeningAndInteriorClocksAlone() {
        var scene = new Scene(1, -21, false);
        var q = quarterProposal();
        assertEquals(List.of(q), refine(scene, q, scene.g, scene.g));
        scene.notes.remove(0);
        assertEquals(List.of(q), refine(scene, q, scene.g, scene.g));
    }

    private static Scene afterLastAttack() {
        var scene = new Scene(1, -21, false);
        scene.notes.remove(1);
        return scene;
    }

    private static ScoreRestEvent quarterProposal() {
        return new ScoreRestEvent(0, 207f / 440, 115f / 300, 43f / 300, 0, 1, 1);
    }

    private static List<ScoreRestEvent> refine(Scene scene, ScoreRestEvent rest, byte[] prepared, byte[] raw) {
        return RawBeamedTwoBulbRests.refineClosingQuarterProposals(List.of(rest), scene.notes, scene.bars, scene.staffs,
                prepared, raw, scene.w, scene.h);
    }

    @Test
    public void aFaintStemRequiresTwoAttachedRailsAndAnUncontestedVoice() {
        var scene = new Scene(1, -8, true);
        scene.box(156, 199, 242, 204);
        var staffs = List.of(new SixteenthRestDetector.Staff(80, 136, 14, 1, 2));
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x : new int[] {165, 250})
            notes.add(new ScoreNoteEvent(0, x / 440f, -1, 1, 2, 145f / 300, false, x == 165 ? 1 : 0, 2));
        var input = List.of(new ScoreRestEvent(0, 207f / 440, 127f / 300, 39f / 300, 1, 2, 1));
        byte[] original = scene.g.clone();
        for (int y = 153; y < 199; y++)
            Arrays.fill(original, y * scene.w + 156, y * scene.w + 158, (byte) 171);
        var recovered = RawBeamedTwoBulbRests.refineClosingQuarterProposals(
                input, notes, scene.bars, staffs, scene.g, original, scene.w, scene.h);
        assertEquals(.25, recovered.get(0).durationBeats(), 0);
        byte[] missing = original.clone();
        for (int y = 153; y < 199; y++)
            Arrays.fill(missing, y * scene.w + 156, y * scene.w + 158, (byte) 255);
        assertSame(input, RawBeamedTwoBulbRests.refineClosingQuarterProposals(
                input, notes, scene.bars, staffs, scene.g, missing, scene.w, scene.h));
        byte[] single = original.clone();
        for (int y = 199; y <= 204; y++)
            Arrays.fill(single, y * scene.w + 158, y * scene.w + 241, (byte) 255);
        assertSame(input, RawBeamedTwoBulbRests.refineClosingQuarterProposals(
                input, notes, scene.bars, staffs, scene.g, single, scene.w, scene.h));
        notes.add(new ScoreNoteEvent(0, 165f / 440, 1, 1, 2, 131f / 300, false, 0, 2));
        assertSame(input, RawBeamedTwoBulbRests.refineClosingQuarterProposals(
                input, notes, scene.bars, staffs, scene.g, original, scene.w, scene.h));
    }

    @Test
    public void interiorProposalNeedsTwoBulbsAndAnOwnedBeamInBothImages() {
        var s = new Scene(1, -8, true);
        var staff = new SixteenthRestDetector.Staff(80, 136, 14, 1, 2);
        var heads = new ArrayList<ScoreNoteEvent>();
        for (int x : new int[] {165, 250})
            heads.add(new ScoreNoteEvent(0, x / 440f, -1, 1, 2, 145f / 300, false, x == 165 ? 1 : 0, 2));
        var rest = new ScoreRestEvent(0, 207f / 440, 127f / 300, 39f / 300, 1, 2, 1);
        var proposals = List.of(rest);
        var clean = s.g.clone();
        var result = RawBeamedTwoBulbRests.refineClosingQuarterProposals(
                proposals, heads, s.bars, List.of(staff), clean, s.g, s.w, s.h);
        assertEquals(.25, result.get(0).durationBeats(), 0);
        s.erase(195, 105, 211, 116);
        assertSame(proposals, RawBeamedTwoBulbRests.refineClosingQuarterProposals(
                proposals, heads, s.bars, List.of(staff), clean, s.g, s.w, s.h));
        s.g = clean.clone();
        s.erase(184, 208, 222, 216);
        assertSame(proposals, RawBeamedTwoBulbRests.refineClosingQuarterProposals(
                proposals, heads, s.bars, List.of(staff), s.g, clean, s.w, s.h));
        s.g = clean.clone();
        s.oval(227, 114, 3, 3);
        assertSame(proposals, RawBeamedTwoBulbRests.refineClosingQuarterProposals(
                proposals, heads, s.bars, List.of(staff), clean, s.g, s.w, s.h));
        heads.add(new ScoreNoteEvent(0, 206f / 440, 2, 1, 2, 126f / 300, false, 0, 2));
        assertSame(proposals, RawBeamedTwoBulbRests.refineClosingQuarterProposals(
                proposals, heads, s.bars, List.of(staff), clean, clean, s.w, s.h));
    }

    @Test
    public void openingSixteenthRestNeedsBothOriginalBulbs() {
        var scene = new Scene();
        assertNotNull(RawBeamedTwoBulbRests.openingRest(scene.g, scene.w, scene.h, 236, 122, 14));
        scene.erase(198, 115, 210, 125);
        assertNull(RawBeamedTwoBulbRests.openingRest(scene.g, scene.w, scene.h, 236, 122, 14));
    }

    @Test
    public void raisedCompleteRawGlyphIsRecovered() {
        new Scene().positive();
    }

    @Test
    public void loweredCompleteRawGlyphIsRecovered() {
        new Scene(1, 28, false).positive();
    }

    @Test
    public void doubledRasterDensityRetainsTheSameDuration() {
        new Scene(2, 0, false).positive();
    }

    @Test
    public void downwardAttachedBeamCanOwnTheGlyph() {
        new Scene(1, 0, true).positive();
    }

    @Test
    public void croppedQuarterIsReplacedOnlyAfterBothBulbsAreProved() {
        Scene s = new Scene();
        var q = new ScoreRestEvent(0, 207f / 440, 136f / 300, 34f / 300, 0, 1, 1);
        var old = new SixteenthRestDetector.Detection(List.of(q), List.of());
        var result = s.add(old, 8_000_000);
        assertEquals(1, result.rests().size());
        assertEquals(.25, result.rests().get(0).durationBeats(), 0);
    }

    @Test
    public void anAlreadyAcceptedSixteenthKeepsItsObjectAndDots() {
        Scene s = new Scene();
        var r = new ScoreRestEvent(0, 207f / 440, 136f / 300, 34f / 300, 0, 1, .25);
        var d = new SixteenthRestDetector.RestDot(.51f, .45f, r);
        var old = new SixteenthRestDetector.Detection(List.of(r), List.of(d));
        assertSame(old, s.add(old, 8_000_000));
    }

    @Test
    public void aQuarterNotCoveringBothBulbsIsPreserved() {
        Scene s = new Scene();
        var q = new ScoreRestEvent(0, 207f / 440, 145f / 300, 20f / 300, 0, 1, 1);
        var old = new SixteenthRestDetector.Detection(List.of(q), List.of());
        assertSame(old, s.add(old, 8_000_000));
    }

    @Test
    public void noBeamInkCannotBorrowSemanticBeamCounts() {
        Scene s = new Scene();
        s.erase(170, 82, 261, 90);
        s.negative();
    }

    @Test
    public void interruptedBeamCannotOwnSilence() {
        Scene s = new Scene();
        s.erase(206, 82, 225, 90);
        s.negative();
    }

    @Test
    public void noRecognizedNotesCannotInventAStaffVoice() {
        Scene s = new Scene();
        s.notes.clear();
        s.negative();
    }

    @Test
    public void nonBeamedFollowingNoteDoesNotAuthorizeRecovery() {
        Scene s = new Scene();
        s.notes.set(1, new ScoreNoteEvent(0, 250f / 440, -1, 0, 1, 145f / 300, false, 0, 0));
        s.negative();
    }

    @Test
    public void recognizedHeadInsideTheBodyVetoesTheRest() {
        Scene s = new Scene();
        s.notes.add(new ScoreNoteEvent(0, 202f / 440, -1, 0, 1, 134f / 300, false, 0, 0));
        s.negative();
    }

    @Test
    public void graceHeadInsideTheBodyAlsoKeepsItsInk() {
        Scene s = new Scene();
        s.notes.add(
                new ScoreNoteEvent(
                        0, 202f / 440, -1, 0, 1, 134f / 300, false, NoteOrnament.GRACE, 0));
        s.negative();
    }

    @Test
    public void opposingVoiceAtTheAttackVetoesReassignment() {
        Scene s = new Scene();
        s.oval(165, 165, 9, 7);
        s.box(156, 165, 157, 225);
        s.notes.add(
                new ScoreNoteEvent(0, 165f / 440, -4, 0, 1, 165f / 300, false, 0, 1)
                        .withStemDirection(-1));
        s.negative();
    }

    @Test
    public void aSingleBulbIsNotASixteenth() {
        Scene s = new Scene();
        s.erase(197, 115, 211, 125);
        s.negative();
    }

    @Test
    public void incompleteTailCannotProveAWholeGlyph() {
        Scene s = new Scene();
        s.erase(196, 142, 217, 155);
        s.negative();
    }

    @Test
    public void detachedBulbsAndTailDoNotFormOneRest() {
        Scene s = new Scene();
        s.erase(207, 125, 215, 129);
        s.negative();
    }

    @Test
    public void verticalStemWithTwoBulbsIsNotADiagonalRest() {
        Scene s = new Scene();
        s.erase(194, 115, 220, 155);
        s.box(212, 117, 214, 154);
        s.oval(205, 120, 5, 4);
        s.oval(205, 134, 5, 4);
        s.negative();
    }

    @Test
    public void rightLeaningStemWithTwoBulbsIsRejected() {
        Scene s = new Scene();
        s.erase(194, 115, 220, 155);
        for (int y = 117; y <= 154; y++) {
            int x = 211 + (y - 117) / 5;
            s.box(x, y, x + 2, y);
        }
        s.oval(205, 120, 5, 4);
        s.oval(208, 134, 5, 4);
        s.negative();
    }

    @Test
    public void unrecognizedAugmentationDotVetoesUndottedRecovery() {
        Scene s = new Scene();
        s.oval(230, 128, 3, 3);
        s.negative();
    }

    @Test
    public void neighboringTextStrokeVetoesTheBody() {
        Scene s = new Scene();
        s.box(197, 126, 199, 132);
        s.negative();
    }

    @Test
    public void emptyBudgetReturnsTheUnmodifiedDetection() {
        Scene s = new Scene();
        var old = s.empty();
        assertSame(old, s.add(old, 0));
    }

    @Test
    public void smallBudgetDiscardsTentativeAdmissions() {
        Scene s = new Scene();
        var old = s.empty();
        assertSame(old, s.add(old, 100));
    }

    @Test
    public void exhaustionAfterOneAdmissionRollsBackTheWholeOptionalPhase() {
        Scene s = new Scene();
        var old = s.empty();
        assertEquals(1, s.add(old, 100_000).rests().size());
        var notes = new ArrayList<>(s.notes);
        for (var n : s.notes)
            notes.add(
                    new ScoreNoteEvent(
                                    1,
                                    n.positionInMeasure(),
                                    n.staffStep(),
                                    0,
                                    1,
                                    n.pageY(),
                                    false,
                                    0,
                                    2)
                            .withStemDirection(1));
        assertSame(
                old,
                RawBeamedTwoBulbRests.add(
                        old,
                        s.g,
                        s.w,
                        s.h,
                        List.of(s.bars.get(0), s.bars.get(0)),
                        s.staffs,
                        notes,
                        100_000));
    }

    @Test
    public void malformedRasterReturnsTheOriginalDetection() {
        Scene s = new Scene();
        var old = s.empty();
        assertSame(
                old,
                RawBeamedTwoBulbRests.add(old, new byte[2], s.w, s.h, s.bars, s.staffs, s.notes));
    }

    @Test
    public void requireTwoIndependentDoubleFlagsBeforeChangingValues() {
        int w = 200, h = 120;
        byte[] gray = new byte[w*h], labels = new byte[w*h];
        Arrays.fill(gray, (byte) 245);
        Arrays.fill(labels, OmrMeasurePostProcessor.STEM_OR_REST);
        for (int x : new int[]{55, 130}) {
            for (int dy = 0; dy <= 35; dy++) {
                int at = (44 + dy) * w + x + Math.round(14 - .58f * dy);
                Arrays.fill(gray, at - 1, at + 2, (byte) 25);
            }
            for (int center : new int[]{44 * w + x, 60 * w + x - 8})
                for (int dy = -4; dy <= 4; dy++)
                    Arrays.fill(gray, center + dy*w - 4, center + dy*w + 5, (byte) 25);
        }
        var bars = List.of(new MeasureRegion(0, 1, 0, 1));
        var staffs = List.of(new SixteenthRestDetector.Staff(28, 92, 16, 0, 1));
        var rests = List.of(new ScoreRestEvent(0, .275f, .5f, .35f, 0, 1, 1),
                new ScoreRestEvent(0, .65f, .5f, .35f, 0, 1, .5));
        byte[] raw = gray.clone();
        var remote = new SixteenthRestDetector.Staff(49, 113, 16, 0, 1);
        var tracked = new SixteenthRestDetector.Staff(49, 113, 16, 0, 1, StaffPitchTrack.linear(w, 92, 16, .05f));
        var other = new SixteenthRestDetector.Staff(49, 113, 16, 0, 1, StaffPitchTrack.linear(w, 114, 16, .05f));
        for (var staff : List.of(remote, other))
            assertSame(rests, RawBeamedTwoBulbRests.confirmRepeatedSixteenths(
                    rests, bars, List.of(staff), labels, gray, raw, w, h));
        var aligned = RawBeamedTwoBulbRests.confirmRepeatedSixteenths(
                rests, bars, List.of(tracked), labels, gray, raw, w, h);
        assertEquals(.25, aligned.get(0).durationBeats(), 0);
        assertEquals(.25, aligned.get(1).durationBeats(), 0);
        var found = RawBeamedTwoBulbRests.confirmRepeatedSixteenths(
                rests, bars, staffs, labels, gray, raw, w, h);
        assertEquals(.25, found.get(0).durationBeats(), 0);
        assertEquals(.25, found.get(1).durationBeats(), 0);
        assertSame(rests, RawBeamedTwoBulbRests.confirmRepeatedSixteenths(
                rests, bars, staffs, labels, gray, gray, w, h));
        for (int y = 55; y <= 65; y++) Arrays.fill(raw, y*w+112, y*w+129, (byte) 245);
        assertSame(rests, RawBeamedTwoBulbRests.confirmRepeatedSixteenths(
                rests, bars, staffs, labels, gray, raw, w, h));
    }

    @Test public void completeRepeatedRestInkRequiresAnIndependentPairAndLeadingMark() {
        int w = 320, h = 160;
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x : new int[]{80, 120, 212}) {
            notes.add(new ScoreNoteEvent(0, (x - 32f) / 256, 0, 0, 1, 92f / h, false, 0, 2));
            notes.add(new ScoreNoteEvent(0, (x - 32f) / 256, -2, 0, 1, 108f / h, false, 0, 2));
        }
        byte[] ready = new byte[w*h], labels = new byte[w*h];
        Arrays.fill(ready, (byte) 245);
        Arrays.fill(labels, OmrMeasurePostProcessor.STEM_OR_REST);
        var bars = List.of(new MeasureRegion(32f / w, 288f / w, 8f / h, 140f / h));
        var prior = List.of(new ScoreRestEvent(0, 120f / 256, 60f / h, 2f / h, 0, 1, 4));
        for (int x : new int[]{152, 181, 52}) {
            for (int dy = 0; dy <= 35; dy++) {
                int at = (44 + dy) * w + x + Math.round(14 - .58f * dy);
                Arrays.fill(ready, at - 1, at + 2, (byte) 25);
            }
            for (int center : new int[]{44 * w + x, 60 * w + x - 8})
                for (int dy = -4; dy <= 4; dy++)
                    Arrays.fill(ready, center + dy*w - 4, center + dy*w + 5, (byte) 25);
            if (x != 52) assertSame(prior, RawBeamedTwoBulbRests.recoverCompactBeamRests(
                    prior, notes, bars, List.of(), labels, ready, ready.clone(), w, h));
        }
        var found = RawBeamedTwoBulbRests.recoverCompactBeamRests(
                prior, notes, bars, List.of(), labels, ready, ready.clone(), w, h);
        assertEquals(3, found.size());
        for (var r : found) assertEquals(.25, r.durationBeats(), 0);
        for (var protectedRest : List.of(
                new ScoreRestEvent(0, 120f / 256, 60f / h, 2f / h, 0, 1, 4, ScoreRestEvent.Kind.FULL_MEASURE),
                new ScoreRestEvent(0, 120f / 256, 60f / h, 14f / h, 0, 1, 4),
                new ScoreRestEvent(0, 80f / 256, 60f / h, 14f / h, 0, 1, .5))) {
            var keep = List.of(protectedRest);
            assertSame(keep, RawBeamedTwoBulbRests.recoverCompactBeamRests(
                    keep, notes, bars, List.of(), labels, ready, ready.clone(), w, h));
        }
        byte[] missing = ready.clone();
        for (int y = 0; y < h; y++) Arrays.fill(missing, y*w + 168, y*w + 200, (byte) 245);
        assertSame(prior, RawBeamedTwoBulbRests.recoverCompactBeamRests(
                prior, notes, bars, List.of(), labels, ready, missing, w, h));
    }

    private static Scene beamBreak() {
        var s = new Scene();
        s.notes.add(0, new ScoreNoteEvent(0, 123f / 440, -1, 0, 1, 145f / 300, false, 0, 2)
                .withStemDirection(1));
        s.notes.set(2, s.notes.get(2).withBeamDotsAndStem(1, 0, 1));
        return s;
    }

    private static RawBeamedTwoBulbRests.Subdivisions interior(Scene s, byte[] source) {
        var proposed = new ScoreRestEvent(0, 207f / 440, 134f / 300, 39f / 300, 0, 1, .5);
        return RawBeamedTwoBulbRests.interiorSixteenths(
                s.notes, List.of(proposed), s.bars, s.staffs, s.g, source, s.w, s.h);
    }

    @Test public void twoBulbsAtTheEndOfARegularSixteenthRunBelongToItsLastAttack() {
        var s = beamBreak();
        var fixed = interior(s, s.g.clone());
        assertNotNull(fixed);
        assertEquals(.25, fixed.notes().get(1).followingRestBeats(), 0);
        assertEquals(.25, fixed.rests().get(0).durationBeats(), 0);
        assertEquals(0, s.notes.get(1).followingRestBeats(), 0);
        assertNull(RawBeamedTwoBulbRests.interiorSixteenths(
                fixed.notes(), fixed.rests(), s.bars, s.staffs, s.g, s.g, s.w, s.h));
    }

    @Test public void isolatedRestsNeedOriginalInkAndAnUnambiguousPulse() {
        var s = beamBreak();
        byte[] blank = new byte[s.g.length];
        Arrays.fill(blank, (byte) 255);
        assertNull(interior(s, blank));
        s.notes.remove(0);
        assertNull(interior(s, s.g));
        s = beamBreak();
        s.notes.add(s.notes.get(1).withStemDirection(-1));
        assertNull(interior(s, s.g));
        s = beamBreak();
        s.notes.set(2, s.notes.get(2).withStemDirection(-1));
        assertNull(interior(s, s.g));
    }
}
