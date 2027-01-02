// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.Method;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original sharp crossbars incorrectly labeled as two small heads. */
public final class SharpCrossbarHeadTest {
    static final int W = JoinedSignatureSharpTest.W, H = JoinedSignatureSharpTest.H;

    private JoinedSignatureSharpTest page(boolean second, boolean spines, boolean noteStem) {
        var f = new JoinedSignatureSharpTest();
        f.row(100, 0, 0, false);
        if (spines) f.sharp(400, 132);
        for (int cy : new int[] {127, 137})
            for (int y = cy - 1; y <= cy + 1; y++)
                for (int x = 391; x <= 406; x++) {
                    f.gray[y * W + x] = 0;
                    f.labels[y * W + x] = 0;
                    if (x >= 394 && x <= 405 && (cy == 127 || second)) f.labels[y * W + x] = 2;
                }
        if (noteStem) for (int y = 80; y <= 138; y++) f.gray[y * W + 405] = 0;
        return f;
    }

    private int rejected(JoinedSignatureSharpTest f) throws Exception {
        Class<?> c = OmrScoreInterpreter.class;
        Method staff =
                PrintedStaffDiscovery.class.getDeclaredMethod(
                        "findStaffs", byte[].class, byte[].class, int.class, int.class, List.class);
        staff.setAccessible(true);
        Method component =
                ComponentExtraction.class.getDeclaredMethod(
                        "findComponents", byte[].class, int.class, int.class, byte.class);
        component.setAccessible(true);
        Method reject =
                OpeningSignatureRuns.class.getDeclaredMethod(
                        "sharpCrossbarHeads",
                        byte[].class,
                        int.class,
                        int.class,
                        List.class,
                        List.class);
        reject.setAccessible(true);
        var staffs = staff.invoke(null, f.labels, f.gray, W, H, f.measures);
        var heads = component.invoke(null, f.labels, W, H, (byte) 2);
        return ((List<?>) reject.invoke(null, f.gray, W, H, heads, staffs)).size();
    }

    @Test
    public void pairedCrossbarsBelongToCompleteSharp() throws Exception {
        assertEquals(2, rejected(page(true, true, false)));
    }

    @Test
    public void oneSmallHeadIsInsufficient() throws Exception {
        assertEquals(0, rejected(page(false, true, false)));
    }

    @Test
    public void horizontalStrokesWithoutSpinesRemain() throws Exception {
        assertEquals(0, rejected(page(true, false, false)));
    }

    @Test
    public void independentLongNoteStemProtectsHeads() throws Exception {
        assertEquals(0, rejected(page(true, true, true)));
    }

    @Test
    public void ordinaryStemmedNoteRemains() throws Exception {
        var f = new JoinedSignatureSharpTest();
        f.row(100, 0, 0, false);
        assertEquals(0, rejected(f));
    }

    @Test
    public void pixelsAreNotChanged() throws Exception {
        var f = page(true, true, false);
        var g = f.gray.clone();
        var l = f.labels.clone();
        rejected(f);
        assertArrayEquals(g, f.gray);
        assertArrayEquals(l, f.labels);
    }

    @Test
    public void staffRuleDoesNotGiveOwnedSharpFragmentAnOutsideBody() throws Exception {
        var page = new JoinedSignatureSharpTest();
        page.row(100, 0, 0, false);
        page.sharp(400, 148);
        var interpreter = OmrScoreInterpreter.class;
        var component = Class.forName(interpreter.getName() + "$Component");
        var create = component.getDeclaredConstructor(
                int.class, int.class, int.class, int.class, int.class, float.class, float.class);
        create.setAccessible(true);
        var fragment = create.newInstance(80, 384, 405, 153, 166, 396f, 160f);
        var sharp = create.newInstance(120, 392, 407, 126, 170, 400f, 148f);
        var outside = WrittenAccidentalSelection.class.getDeclaredMethod(
                "sharpFragmentHasOutsideBody", byte[].class, int.class, component, component,
                float.class);
        outside.setAccessible(true);
        assertFalse((boolean) outside.invoke(null, page.gray, W, fragment, sharp, 16f));
        for (int y = 155; y <= 163; y++)
            for (int x = 384; x <= 390; x++) page.ink(x, y, 2);
        assertTrue((boolean) outside.invoke(null, page.gray, W, fragment, sharp, 16f));
    }

    @Test
    public void ownedSharpCannotPlayAsAnUnbeamedHalf() throws Exception {
        assertEquals(1, remainingHalfCandidates(0, true, false, false));
    }

    @Test
    public void retainsHalfWithIndependentEvidenceOrWithoutSharpOwnership() throws Exception {
        assertEquals(2, remainingHalfCandidates(1, true, false, false));
        assertEquals(2, remainingHalfCandidates(0, false, false, false));
        assertEquals(2, remainingHalfCandidates(0, true, true, false));
        assertEquals(2, remainingHalfCandidates(0, true, false, true));
    }

    private int remainingHalfCandidates(
            int direction, boolean ownerProved, boolean outsideBody, boolean headMask) throws Exception {
        var page = new JoinedSignatureSharpTest();
        page.row(100, 0, 0, false);
        page.sharp(400, 148);
        for (int y = 127; y <= 143; y++) {
            for (int x = 395; x <= 399; x++) page.ink(x, y, 3);
            for (int x = 403; x <= 407; x++) page.ink(x, y, 3);
        }
        if (outsideBody) {
            for (int y = 127; y <= 131; y++)
                for (int x = 408; x <= 413; x++) page.ink(x, y, 1);
        }
        if (headMask) page.ink(413, 136, 2);

        var interpreter = OmrScoreInterpreter.class;
        var component = Class.forName(interpreter.getName() + "$Component");
        var create = component.getDeclaredConstructor(
                int.class, int.class, int.class, int.class, int.class, float.class, float.class);
        create.setAccessible(true);
        var ghost = create.newInstance(162, 393, 413, 127, 143, 402f, 135f);
        var sharp = create.newInstance(180, 392, 407, 126, 170, 400f, 148f);
        var head = create.newInstance(160, 412, 432, 140, 155, 422f, 148f);
        var noteType = Class.forName(interpreter.getName() + "$DetectedNote");
        var detected = noteType.getDeclaredConstructor(ScoreNoteEvent.class, component, float.class);
        detected.setAccessible(true);
        var actual = new ScoreNoteEvent(
                0, .6f, 4, 0, 1, 148f / H, false, 0, 2,
                ScoreNoteEvent.ACCIDENTAL_SHARP, 0);
        var extra = new ScoreNoteEvent(
                0, .54f, 2, 0, 1, 135f / H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, ScoreNoteEvent.DURATION_HALF)
                        .withStemDirection(direction);
        var notes = new java.util.ArrayList<>();
        notes.add(detected.newInstance(actual, head, 16f));
        notes.add(detected.newInstance(extra, ghost, 16f));
        var choices = new java.util.IdentityHashMap<>();
        if (ownerProved) {
            var selection = OmrScoreInterpreter.WrittenAccidentalChoice.class
                    .getDeclaredConstructor(
                            int.class, Object.class, Object.class, int.class, int.class, boolean.class);
            selection.setAccessible(true);
            choices.put(head, selection.newInstance(
                    ScoreNoteEvent.ACCIDENTAL_SHARP, sharp, head, 1, 1, false));
        }
        var reject = WrittenAccidentalSelection.class.getDeclaredMethod("removeOwnedSharpFragments", List.class,
                java.util.IdentityHashMap.class, byte[].class, byte[].class, int.class);
        reject.setAccessible(true);
        reject.invoke(null, notes, choices, page.labels, page.gray, W);
        return notes.size();
    }

    @Test
    public void sharpCounterRequiresTheBarlineAndNoLabeledHead() throws Exception {
        var page = new SharpPitchAlignmentTest.Page(124, 124);
        int width = SharpPitchAlignmentTest.W, height = SharpPitchAlignmentTest.H;
        Class<?> c = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var make = c.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        make.setAccessible(true);
        Object head = make.newInstance(134, 238, 262, 106, 122, 250f, 114f);
        Object owner = make.newInstance(160, 272, 288, 118, 130, 280f, 124f);
        var method = WrittenAccidentalSelection.class.getDeclaredMethod("barlineSharpCounter",
                byte[].class, byte[].class, byte[].class, int.class, int.class, c, c, float.class);
        method.setAccessible(true);
        byte[] clean = page.gray.clone();
        for (int y = 80; y < 225; y++) page.pixel(240, y, 1);
        assertTrue((boolean) method.invoke(null, page.labels, page.gray, page.gray.clone(),
                width, height, head, owner, 16f));
        assertFalse((boolean) method.invoke(null, page.labels, page.gray, clean,
                width, height, head, owner, 16f));
        page.labels[114 * width + 250] = 2;
        assertFalse((boolean) method.invoke(null, page.labels, page.gray, page.gray.clone(),
                width, height, head, owner, 16f));
    }

    @Test
    public void accidentalBesideABeamCannotEraseASecondRailOrEitherHook() {
        int[] left = {120, 170, 1}, right = {160, 170, 1};
        byte[] ink = new byte[W * H];
        java.util.Arrays.fill(ink, (byte) 255);
        for (int y = 163; y <= 170; y++)
            java.util.Arrays.fill(ink, y * W + 120, y * W + 161, (byte) 0);
        assertTrue(PrintedSingleBeamPath.singleBesideAccidental(ink, ink.clone(), W, H, left, right, 16, 70));
        for (int[] range : new int[][] {{104, 120}, {120, 137}, {143, 160}, {120, 160}}) {
            byte[] doubled = ink.clone();
            for (int y = 150; y <= 157; y++)
                java.util.Arrays.fill(doubled, y * W + range[0], y * W + range[1] + 1, (byte) 0);
            assertFalse(PrintedSingleBeamPath.singleBesideAccidental(ink, doubled, W, H, left, right, 16, 70));
            assertFalse(PrintedSingleBeamPath.singleBesideAccidental(doubled, ink, W, H, left, right, 16, 70));
        }
    }

    private boolean pairedOwner(boolean rawBreak, boolean stem, boolean duplicate, boolean both) throws Exception {
        byte[] ink = new byte[W * H], labels = new byte[W * H];
        java.util.Arrays.fill(ink, (byte) 255);
        int x = 180, y = 150;
        for (int side : new int[]{-1, 1}) {
            for (int v = -21; v <= 21; v++) {
                int p = (y + v) * W + x + 5 * side;
                ink[p] = 30;
                labels[p] = OmrMeasurePostProcessor.CLEF_OR_KEY;
            }
            for (int dx = -8; dx <= 8; dx++)
                for (int dy = -2; dy <= 2; dy++) {
                    int p = (y + side * 8 - Math.round(.45f * dx) + dy) * W + x + dx;
                    ink[p] = 30;
                    labels[p] = Math.abs(dx) <= 3 ? OmrMeasurePostProcessor.NOTEHEAD
                            : OmrMeasurePostProcessor.CLEF_OR_KEY;
                }
        }
        if (stem) for (int v = -42; v <= 4; v++) ink[(y + v) * W + x - 5] = 40;
        byte[] raw = ink.clone();
        if (rawBreak) for (int v = -21; v <= -12; v++) raw[(y + v) * W + x - 5] = (byte) 240;
        Object top = IncomingTieGridScenes.make("Component", 66, x-8, x+7, y-11, y-5, 180f, 142f);
        Object low = IncomingTieGridScenes.make("Component", 40, x+1, x+7, y+5, y+11, 184f, 158f);
        Object target = IncomingTieGridScenes.make("Component", 250, 200, 220, 142, 158, 210f, 150f);
        var heads = new java.util.ArrayList<>(List.of(top, target));
        if (both) heads.add(low);
        if (duplicate) heads.add(IncomingTieGridScenes.make("Component", 220, 194, 214, 143, 159, 204f, 151f));
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Staff");
        var ctor = type.getDeclaredConstructor(float.class, float.class, float.class);
        ctor.setAccessible(true);
        var staffs = List.of(ctor.newInstance(102f, 166f, 16f), ctor.newInstance(280f, 344f, 16f));
        var method = OpeningSignatureRuns.class.getDeclaredMethod("pairedSharpBars", byte[].class, byte[].class,
                byte[].class, int.class, int.class, List.class, List.class, List.class);
        method.setAccessible(true);
        var result = method.invoke(null, labels, ink, raw, W, H, heads, staffs, List.of(new MeasureRegion(0, 1, 0, 1)));
        var owners = result.getClass().getDeclaredMethod("owners");
        owners.setAccessible(true);
        return ((java.util.Set<?>) owners.invoke(result)).contains(target);
    }

    @Test public void splitMasksNeedBothSpinesAndAUniqueOwner() throws Exception {
        assertTrue(pairedOwner(false, false, false, true));
        assertFalse(pairedOwner(true, false, false, true));
        assertFalse(pairedOwner(false, true, false, true));
        assertFalse(pairedOwner(false, false, true, true));
        assertFalse(pairedOwner(false, false, false, false));
    }
}
