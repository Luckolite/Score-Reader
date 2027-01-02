// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import java.lang.reflect.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class RetainedStackLobeOriginalTest {
    static class Scene {
        int w = 360, h = 260, gap = 16;
        byte[] gray = new byte[w * h], labels = new byte[w * h];

        Scene() {
            this(3, true);
        }

        Scene(int count, boolean shaft) {
            Arrays.fill(gray, (byte) 255);
            for (int y = 80; y <= 144; y += 16) for (int x = 20; x < 340; x++) gray[y * w + x] = 0;
            if (count >= 3) ellipse(180, 128, 8, 8);
            if (count >= 2) ellipse(180, 144, 8, 8);
            ellipse(178, 160, 10, 9);
            if (shaft) for (int y = 90; y <= 160; y++) gray[y * w + 188] = 0;
        }

        void ellipse(int cx, int cy, int rx, int ry) {
            for (int y = cy - ry; y <= cy + ry; y++)
                for (int x = cx - rx; x <= cx + rx; x++)
                    if (Math.pow((x - cx) / (double) rx, 2) + Math.pow((y - cy) / (double) ry, 2)
                            <= 1) {
                        labels[y * w + x] = 2;
                        gray[y * w + x] = 0;
                    }
        }

        Object head() throws Exception {
            int n = 0, l = w, r = 0, t = h, b = 0;
            long sx = 0, sy = 0;
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++)
                    if (labels[y * w + x] == 2) {
                        n++;
                        l = Math.min(l, x);
                        r = Math.max(r, x);
                        t = Math.min(t, y);
                        b = Math.max(b, y);
                        sx += x;
                        sy += y;
                    }
            var ctor =
                    Class.forName(OmrScoreInterpreter.class.getName() + "$Component")
                            .getDeclaredConstructors()[0];
            ctor.setAccessible(true);
            return ctor.newInstance(n, l, r, t, b, sx / (float) n, sy / (float) n);
        }

        Object staff() throws Exception {
            var ctor =
                    Class.forName(OmrScoreInterpreter.class.getName() + "$Staff")
                            .getDeclaredConstructors()[0];
            ctor.setAccessible(true);
            return ctor.newInstance(80f, 144f, 16f);
        }

        List<?> split(Object head, ExactComponentMembers.Collector c) throws Exception {
            var m =
                    StackedHeadSplitting.class.getDeclaredMethod(
                            "splitStackedHeads",
                            byte[].class,
                            byte[].class,
                            int.class,
                            int.class,
                            List.class,
                            List.class,
                            ExactComponentMembers.Collector.class);
            m.setAccessible(true);
            return (List<?>) m.invoke(null, labels, gray, w, h, List.of(head), List.of(staff()), c);
        }

        List<?> split() throws Exception {
            var m =
                    StackedHeadSplitting.class.getDeclaredMethod(
                            "splitStackedHeads",
                            byte[].class,
                            byte[].class,
                            int.class,
                            int.class,
                            List.class,
                            List.class);
            m.setAccessible(true);
            return (List<?>) m.invoke(null, labels, gray, w, h, List.of(head()), List.of(staff()));
        }
    }

    @Test
    public void retainedTallLobeKeepsAllThreeIndependentOvals() throws Exception {
        assertEquals(3, new Scene().split().size());
    }

    static ExactComponentMembers.Budget budget() {
        return new ExactComponentMembers.Budget(8000000, 8000000);
    }

    static int value(Object c, String name) throws Exception {
        var f = c.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.getInt(c);
    }

    static float coordinate(Object c, String name) throws Exception {
        var f = c.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.getFloat(c);
    }

    static ExactComponentMembers.Collector capture(Scene s, Object parent) throws Exception {
        var c = new ExactComponentMembers.Collector(s.gray, s.labels, s.w, s.h, budget(), budget());
        assertTrue(c.bindInput(s.labels, s.gray, s.w, s.h));
        var builder = c.begin();
        for (int y = 0; y < s.h; y++)
            for (int x = 0; x < s.w; ) {
                if (s.labels[y * s.w + x] != 2) {
                    x++;
                    continue;
                }
                int first = x;
                while (x < s.w && s.labels[y * s.w + x] == 2) x++;
                builder.add(y, first, x - 1);
            }
        c.record(
                parent,
                new ExactComponentMembers.Stats(
                        value(parent, "area"),
                        value(parent, "minX"),
                        value(parent, "maxX"),
                        value(parent, "minY"),
                        value(parent, "maxY"),
                        coordinate(parent, "centerX"),
                        coordinate(parent, "centerY")),
                (byte) 2,
                builder);
        return c;
    }

    @Test
    public void anOrdinaryTwoHeadStackRemainsTwo() throws Exception {
        assertEquals(2, new Scene(2, true).split().size());
    }

    @Test
    public void aSingleHeadAndItsShaftStaySingle() throws Exception {
        assertEquals(1, new Scene(1, true).split().size());
    }

    @Test
    public void semanticLobesWithoutACommonPrintedShaftAreNotRefined() throws Exception {
        assertTrue(new Scene(3, false).split().size() < 3);
    }

    @Test
    public void absentPrintedOvalInkCannotCertifyRetainedRefinement() throws Exception {
        var s = new Scene();
        var parts = s.split();
        assertEquals(3, parts.size());
        Arrays.fill(s.gray, (byte) 255);
        var m =
                StackedHeadSplitting.class.getDeclaredMethod(
                        "provedRetainedHeadPair",
                        byte[].class,
                        int.class,
                        int.class,
                        List.class,
                        float.class);
        m.setAccessible(true);
        assertFalse((boolean) m.invoke(null, s.gray, s.w, s.h, parts.subList(1, 3), (float) s.gap));
    }

    @Test
    public void sourcePlanesStayUnchanged() throws Exception {
        var s = new Scene();
        var g = s.gray.clone();
        var l = s.labels.clone();
        s.split();
        assertArrayEquals(g, s.gray);
        assertArrayEquals(l, s.labels);
    }

    @Test
    public void everyRefinedLeafKeepsAnExactDisjointOriginalPartition() throws Exception {
        var s = new Scene();
        Object parent = s.head();
        var c = capture(s, parent);
        var parts = s.split(parent, c);
        assertEquals(3, parts.size());
        assertTrue(c.seal(budget()));
        Set<Integer> all = new HashSet<>();
        for (Object part : parts) {
            var footprint = c.producerFootprint(part, budget());
            assertNotNull(footprint);
            assertSame(parent, footprint.originalIdentity());
            for (int pixel : footprint.pixels()) {
                assertTrue("Overlapping children", all.add(pixel));
                assertEquals(2, s.labels[pixel]);
            }
            var partition = c.producerPartition(part, budget());
            assertNotNull(partition);
            assertTrue(partition.residual().isEmpty());
            assertTrue(partition.authenticates(s.labels, s.gray, s.w, s.h, budget()));
        }
        assertEquals(value(parent, "area"), all.size());
        assertNull(c.producerFootprint(parent, budget()));
    }

    @Test
    public void exhaustedObserverCannotManufactureSourcePartitions() throws Exception {
        var s = new Scene();
        var c =
                new ExactComponentMembers.Collector(
                        s.gray,
                        s.labels,
                        s.w,
                        s.h,
                        new ExactComponentMembers.Budget(0, 0),
                        new ExactComponentMembers.Budget(0, 0));
        var parts = s.split(s.head(), c);
        assertFalse(c.seal(budget()));
        for (Object part : parts) assertNull(c.producerFootprint(part, budget()));
    }

    @Test
    public void mutationRefusesAPreviouslyCapturedPartition() throws Exception {
        var s = new Scene();
        Object parent = s.head();
        var c = capture(s, parent);
        var parts = s.split(parent, c);
        assertTrue(c.seal(budget()));
        s.gray[0] = 0;
        assertNull(c.producerPartition(parts.get(0), budget()));
    }

    @Test
    public void aLongShaftAndFlagDoNotBecomeThreeHeads() throws Exception {
        var s = new Scene();
        Arrays.fill(s.labels, (byte) 0);
        Arrays.fill(s.gray, (byte) 255);
        for (int y = 110; y <= 168; y++)
            for (int x = 178; x <= 181; x++) {
                s.labels[y * s.w + x] = 2;
                s.gray[y * s.w + x] = 0;
            }
        for (int y = 110; y <= 116; y++)
            for (int x = 178; x <= 190; x++) {
                s.labels[y * s.w + x] = 2;
                s.gray[y * s.w + x] = 0;
            }
        assertEquals(1, s.split().size());
    }

    @Test
    public void separatedStaffObjectsAreNotRefinedAsACompactChord() throws Exception {
        var s = new Scene();
        Arrays.fill(s.labels, (byte) 0);
        Arrays.fill(s.gray, (byte) 255);
        s.ellipse(180, 50, 8, 8);
        s.ellipse(180, 128, 8, 8);
        s.ellipse(180, 210, 8, 8);
        assertEquals(1, s.split().size());
    }

    @Test
    public void aDynamicHookCannotSupplyFilledOvalCores() throws Exception {
        var s = new Scene();
        var parts = s.split();
        Arrays.fill(s.gray, (byte) 255);
        for (int y = 90; y <= 168; y++) s.gray[y * s.w + 188] = 0;
        for (int y = 128; y <= 131; y++) for (int x = 175; x <= 196; x++) s.gray[y * s.w + x] = 0;
        for (int y = 144; y <= 146; y++) for (int x = 176; x <= 192; x++) s.gray[y * s.w + x] = 0;
        var m =
                StackedHeadSplitting.class.getDeclaredMethod(
                        "provedRetainedHeadPair",
                        byte[].class,
                        int.class,
                        int.class,
                        List.class,
                        float.class);
        m.setAccessible(true);
        assertFalse((boolean) m.invoke(null, s.gray, s.w, s.h, parts.subList(1, 3), (float) s.gap));
    }

    private static Scene unevenFour() {
        Scene s = new Scene(0, false);
        Arrays.fill(s.labels, (byte) 0);
        Arrays.fill(s.gray, (byte) 255);
        for (int y = 80; y <= 144; y += 16)
            for (int x = 20; x < 340; x++) s.gray[y * s.w + x] = 0;
        for (int y = 88; y <= 152; y++) {
            s.labels[y * s.w + 180] = 2;
            s.gray[y * s.w + 191] = 0;
        }
        s.ellipse(180, 96, 8, 8);
        s.ellipse(180, 112, 11, 8);
        s.ellipse(180, 128, 8, 8);
        s.ellipse(180, 144, 10, 8);
        return s;
    }

    @Test
    public void unequalOvalWidthsKeepAllFourWithExactMembership() throws Exception {
        Scene s = unevenFour();
        Object parent = s.head();
        var collector = capture(s, parent);
        var parts = s.split(parent, collector);
        assertEquals(4, parts.size());
        assertTrue(collector.seal(budget()));
        for (int i = 0; i < 4; i++) {
            Object part = parts.get(i);
            assertEquals(96f + 16 * i, coordinate(part, "centerY"), 1f);
            var partition = collector.producerPartition(part, budget());
            assertNotNull(partition);
            assertTrue(partition.residual().isEmpty());
            assertTrue(partition.authenticates(s.labels, s.gray, s.w, s.h, budget()));
        }
    }

    @Test
    public void staffLineAloneCannotReplaceMissingPrintedLobe() throws Exception {
        Scene s = unevenFour();
        for (int y = 120; y < 136; y++)
            if (y != 128) Arrays.fill(s.gray, y * s.w + 168, y * s.w + 192, (byte) 255);
        assertEquals(1, s.split().size());
    }

    @Test
    public void solidVerticalColumnHasNoIndependentNecks() throws Exception {
        Scene s = unevenFour();
        for (int y = 88; y <= 152; y++) {
            Arrays.fill(s.labels, y * s.w + 169, y * s.w + 192, (byte) 2);
            Arrays.fill(s.gray, y * s.w + 169, y * s.w + 192, (byte) 0);
        }
        assertEquals(1, s.split().size());
    }

    private static Scene alternating(boolean down, boolean shaft) {
        Scene s = new Scene(0, false);
        Arrays.fill(s.labels, (byte) 0);
        Arrays.fill(s.gray, (byte) 255);
        for (int i = 0; i < 4; i++) {
            int side = i % 2 == 0 ? 1 : -1;
            s.ellipse(180 + side * 9, 96 + i * 8, 10, 8);
        }
        if (shaft) {
            for (int y = down ? 120 : 52; y <= (down ? 165 : 96); y++) {
                int p = y * s.w + 180;
                s.gray[p] = 0;
                if (s.labels[p] == 0) s.labels[p] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
        }
        return s;
    }

    @Test
    public void alternatingSecondHeadsKeepTheirOwnPixelsAndVerticalOrder() throws Exception {
        for (boolean down : new boolean[] {true, false}) {
            Scene s = alternating(down, true);
            Object parent = s.head();
            var c = capture(s, parent);
            var parts = s.split(parent, c);
            assertEquals(4, parts.size());
            assertTrue(c.seal(budget()));
            for (int i = 0; i < parts.size(); i++) {
                Object part = parts.get(i);
                assertEquals(96f + i * 8, coordinate(part, "centerY"), 1f);
                assertEquals(i % 2 == 0 ? 189f : 171f, coordinate(part, "centerX"), 1f);
                var partition = c.producerPartition(part, budget());
                assertNotNull(partition);
                assertTrue(partition.residual().isEmpty());
                assertTrue(partition.authenticates(s.labels, s.gray, s.w, s.h, budget()));
            }
        }
    }

    @Test
    public void staggerAloneCannotReplaceTheCommonShaft() throws Exception {
        Scene s = alternating(false, false);
        assertTrue(s.split().size() < 4);
    }

    @Test
    public void centralShaftWithoutInkInOneQuadrantDoesNotProveFourHeads() throws Exception {
        Scene s = alternating(false, true);
        for (int y = 88; y < 104; y++)
            Arrays.fill(s.gray, y * s.w + 181, y * s.w + 201, (byte) 255);
        assertTrue(s.split().size() < 4);
    }

    static Scene openPair(int distance, boolean fringe) {
        Scene s = new Scene();
        Arrays.fill(s.gray, (byte) 255);
        Arrays.fill(s.labels, (byte) 0);
        int bottom = 136, top = bottom - distance;
        for (int y = 80; y <= 144; y += 16)
            Arrays.fill(s.gray, y * s.w + 20, y * s.w + 340, (byte) 0);
        for (int y = 68; y <= bottom; y++) s.gray[y * s.w + 190] = 0;
        for (int cy : distance == 32 ? new int[] {top, 120, bottom} : new int[] {top, bottom}) {
            s.ellipse(180, cy, 10, fringe ? 9 : 10);
            for (int y = -4; y <= 4; y++)
                for (int x = -6; x <= 6; x++)
                    if (x * x + 2 * y * y <= 36)
                        s.gray[(cy + y) * s.w + x + 180] = (byte) 255;
        }
        for (int y = top; y <= bottom; y++)
            Arrays.fill(s.labels, y * s.w + 179, y * s.w + 182, (byte) 2);
        if (fringe) {
            for (int y = top; y <= bottom + 11; y++) {
                int r = y == bottom + 4 ? 3 : y > bottom + 4 ? 6 : 9;
                Arrays.fill(s.labels, y * s.w + 168, y * s.w + 193, (byte) 0);
                Arrays.fill(s.labels, y * s.w + 180 - r, y * s.w + 181 + r, (byte) 2);
            }
        }
        return s;
    }

    @Test public void whiteSpaceBetweenOpenHeadsIsNotAnotherOval() throws Exception {
        var scene = openPair(24, false);
        var parts = scene.split();
        assertEquals(2, parts.size());
        assertEquals(112, coordinate(parts.get(0), "centerY"), 2);
        assertEquals(136, coordinate(parts.get(1), "centerY"), 2);
    }

    @Test public void actualOpenTriadKeepsItsMiddleHead() throws Exception {
        var scene = openPair(32, false);
        assertEquals(3, scene.split().size());
    }

    @Test public void shallowSemanticTailDoesNotDisplaceOpenHeads() throws Exception {
        var scene = openPair(16, true);
        var parts = scene.split();
        assertEquals(2, parts.size());
        assertEquals(120, coordinate(parts.get(0), "centerY"), 2);
        assertEquals(136, coordinate(parts.get(1), "centerY"), 2);
    }
    private static class CompressedPair extends Scene {
        final OmrScoreInterpreter.Staff owner = new OmrScoreInterpreter.Staff(103, 144, 10.25f);

        CompressedPair() {
            super(2, true);
        }

        @Override Object staff() { return owner; }

        void bind(int start, boolean ambiguous) throws Exception {
            var frame = new SelectedMeasureOrigins.PhysicalMember(new Object(),
                    new int[]{80, 96, 112, 128, 144}, 16, start, 340, 0, null);
            frame.resolvedRegions.put(new MeasureRegion(.1f, .9f, .2f, .8f), true);
            var rows = List.of(frame);
            var bind = RegionalPitchFrames.class.getDeclaredMethod("bindRegionalPitchFrames",
                    List.class, List.class, int.class, byte[].class, byte[].class);
            bind.setAccessible(true);
            bind.invoke(null, List.of(owner), ambiguous ? List.of(rows, rows) : List.of(rows),
                    w, gray, gray.clone());
        }
    }

    @Test public void physicalSpacingRecoversMergedHeadsBeforeSizeFilter() throws Exception {
        var scene = new CompressedPair();
        assertEquals(1, scene.split().size());
        scene.bind(20, false);
        var parts = scene.split();
        assertEquals(2, parts.size());
        assertEquals(144, coordinate(parts.get(0), "centerY"), 2);
        assertEquals(160, coordinate(parts.get(1), "centerY"), 2);
        assertEquals(10.25f, scene.owner.gap, 0);
    }

    @Test public void unownedAndCompetingRowsCannotRescaleStacks() throws Exception {
        var outside = new CompressedPair();
        outside.bind(200, false);
        assertEquals(1, outside.split().size());
        var ambiguous = new CompressedPair();
        ambiguous.bind(20, true);
        assertEquals(1, ambiguous.split().size());
    }

    @Test public void splitSolidBridgeOnlyWithTwoMatchingDarkCores() throws Exception {
        Scene scene = new Scene(0, false);
        Arrays.fill(scene.labels, (byte) 0);
        Arrays.fill(scene.gray, (byte) 255);
        for (int y = 113; y <= 143; y++) {
            int half = y == 128 ? 5 : 8;
            Arrays.fill(scene.labels, y * scene.w + 170, y * scene.w + 191, (byte) 2);
            Arrays.fill(scene.gray, y * scene.w + 170, y * scene.w + 191, (byte) 40);
            Arrays.fill(scene.gray, y * scene.w + 180 - half, y * scene.w + 181 + half, (byte) 8);
        }
        var head = scene.head();
        var split = HollowHeadEvidence.class.getDeclaredMethod("darkCoreThird",
                byte[].class, byte[].class, byte[].class, int.class, int.class,
                head.getClass(), List.class, ExactComponentMembers.Collector.class);
        split.setAccessible(true);
        byte[] other = scene.gray.clone();
        var frames = List.of(scene.staff());
        assertEquals(2, ((List<?>) split.invoke(null, scene.labels, scene.gray, other, scene.w, scene.h,
                head, frames, null)).size());
        Arrays.fill(other, 128 * scene.w + 172, 128 * scene.w + 189, (byte) 8);
        assertTrue(((List<?>) split.invoke(null, scene.labels, scene.gray, other, scene.w, scene.h,
                head, frames, null)).isEmpty());
        assertTrue(((List<?>) split.invoke(null, scene.labels, other, other.clone(), scene.w, scene.h,
                head, frames, null)).isEmpty());
    }

    @Test public void requireAContinuousDividerBetweenBarsToExcludeAFlat() throws Exception {
        Scene s = new Scene(0, false);
        Arrays.fill(s.labels, (byte) 0);
        Arrays.fill(s.gray, (byte) 255);
        for (int y = 80; y <= 144; y++) {
            int x = 180 + Math.round((y - 112) * .1f);
            Arrays.fill(s.gray, y * s.w + x - 1, y * s.w + x + 2, (byte) 30);
            if (y >= 93 && y <= 131)
                Arrays.fill(s.labels, y * s.w + x - 1, y * s.w + x + 2, (byte) 2);
        }
        Object fragment = s.head();
        var test = DoubleSharpEvidence.class.getDeclaredMethod("separatorFragment", byte[].class,
                byte[].class, int.class, int.class, fragment.getClass(), float.class, List.class);
        test.setAccessible(true);
        var bars = List.of(new MeasureRegion(.1f, .48f, .1f, .8f), new MeasureRegion(.52f, .9f, .1f, .8f));
        assertTrue((boolean) test.invoke(null, s.gray, s.gray.clone(), s.w, s.h, fragment, 16f, bars));
        assertFalse((boolean) test.invoke(null, s.gray, s.gray.clone(), s.w, s.h, fragment, 16f,
                List.of(new MeasureRegion(.1f, .9f, .1f, .8f))));
        byte[] clipped = s.gray.clone();
        Arrays.fill(clipped, 132 * s.w, 145 * s.w, (byte) 255);
        assertFalse((boolean) test.invoke(null, s.gray, clipped, s.w, s.h, fragment, 16f, bars));
    }
    @Test public void detachedDotNeedsWhiteShouldersInBothImages() {
        for (int gap : new int[]{8, 10, 16, 22}) {
            int x = 48, y = 32, w = 96;
            byte[] ink = new byte[w*w];
            Arrays.fill(ink, (byte) 255);
            for (int j = y + gap; j <= y + gap + gap / 4; j++)
                Arrays.fill(ink, j*w+x-1, j*w+x+2, (byte) 90);
            byte[] raw = ink.clone();
            assertTrue(TieContinuationAnalysis.detachedSpaceDot(ink, raw, w, w, x, y, gap));
            for (int j = y + gap; j <= y + gap + gap / 4; j++)
                Arrays.fill(raw, j*w+x, j*w+x+gap, (byte) 90);
            assertFalse(TieContinuationAnalysis.detachedSpaceDot(ink, raw, w, w, x, y, gap));
            assertFalse(TieContinuationAnalysis.detachedSpaceDot(raw, ink, w, w, x, y, gap));
        }
    }
    @Test public void dotLikeEndsOfAnArcRemainTied() {
        byte[] a = new byte[10000];
        Arrays.fill(a, (byte) 255);
        var b = a.clone();
        assertTrue(TieContinuationAnalysis.clearDotInterval(a,b,100,30,22,60,22,15));
        for (int x = 39; x <= 51; x++) b[40*100+x] = 45;
        assertFalse(TieContinuationAnalysis.clearDotInterval(a,b,100,30,22,60,22,15));
        assertFalse(TieContinuationAnalysis.clearDotInterval(b,a,100,30,22,60,22,15));
    }


    @Test public void requireTheRuleCurveStemAndHeadBeforeRejectingAPalePocket() {
        int w = 120, h = 120, x = 54, y = 52;
        byte[] labels = new byte[w * h], ink = new byte[w * h];
        Arrays.fill(ink, (byte) 245);
        for (int dx = -6; dx <= 2; dx++) {
            int rule = (y - 4) * w + x + dx;
            int curve = (y + Math.round(2.5f + dx * .42f)) * w + x + dx;
            labels[rule] = OmrMeasurePostProcessor.STAFF;
            labels[curve] = OmrMeasurePostProcessor.SYMBOL;
            ink[rule] = ink[curve] = 20;
        }
        for (int dy = -2; dy <= 6; dy++) {
            labels[(y + dy) * w + x + 6] = OmrMeasurePostProcessor.STEM_OR_REST;
            labels[(y + dy + 13) * w + x] = OmrMeasurePostProcessor.NOTEHEAD;
        }
        assertTrue(LedgerSpaceOwnership.tiePocket(labels, ink, ink.clone(), w, h, x, y, 10));
        byte[] dark = ink.clone();
        Arrays.fill(dark, y * w + x - 2, y * w + x + 3, (byte) 70);
        assertFalse(LedgerSpaceOwnership.tiePocket(labels, ink, dark, w, h, x, y, 10));
        Arrays.fill(labels, (y - 4) * w, (y - 3) * w, (byte) 0);
        assertFalse(LedgerSpaceOwnership.tiePocket(labels, ink, ink.clone(), w, h, x, y, 10));
    }

    @Test public void interiorSymbolNeedsBothChordsBothRailsAndAContinuousStem() throws Exception {
        Scene scene = new Scene(0, false);
        Arrays.fill(scene.labels, (byte) 0);
        Arrays.fill(scene.gray, (byte) 255);
        for (int y = 112; y <= 143; y++)
            Arrays.fill(scene.labels, y * scene.w + 171, y * scene.w + 190, (byte) 2);
        var mark = scene.head();
        for (int y = 112; y <= 143; y++) {
            Arrays.fill(scene.labels, y * scene.w + 171, y * scene.w + 190, OmrMeasurePostProcessor.SYMBOL);
            Arrays.fill(scene.gray, y * scene.w + 171, y * scene.w + 190, (byte) 20);
        }
        for (int y = 65; y <= 138; y++) scene.gray[y * scene.w + 188] = 20;
        for (int y = 65; y <= 87; y++) if (y <= 73 || y >= 79)
            Arrays.fill(scene.gray, y * scene.w + 140, y * scene.w + 230, (byte) 20);
        List<Object> heads = new ArrayList<>();
        var ctor = mark.getClass().getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        for (int x : new int[]{140, 220}) for (int y : new int[]{120, 136})
            heads.add(ctor.newInstance(200, x-9, x+9, y-7, y+7, (float) x, (float) y));
        var method = FragmentedHeadRecovery.class.getDeclaredMethod("recoverInteriorDyad", mark.getClass(),
                List.class, float.class, byte[].class, byte[].class, byte[].class, int.class, int.class, List.class);
        method.setAccessible(true);
        var filled = new ArrayList<>();
        byte[] broken = scene.gray.clone();
        Arrays.fill(broken, 79 * scene.w, 88 * scene.w, (byte) 255);
        method.invoke(null, mark, heads, 16f, scene.labels, scene.gray, broken, scene.w, scene.h, filled);
        assertTrue(filled.isEmpty());
        byte[] empty = scene.gray.clone();
        for (int y = 114; y <= 124; y++)
            Arrays.fill(empty, y * scene.w + 174, y * scene.w + 187, (byte) 255);
        method.invoke(null, mark, heads, 16f, scene.labels, scene.gray, empty, scene.w, scene.h, filled);
        assertTrue(filled.isEmpty());
        method.invoke(null, mark, heads.subList(0, 3), 16f, scene.labels, scene.gray, scene.gray.clone(),
                scene.w, scene.h, filled);
        assertTrue(filled.isEmpty());
        method.invoke(null, mark, heads, 16f, scene.labels, scene.gray, scene.gray.clone(), scene.w, scene.h, filled);
        assertEquals(2, filled.size());
        method.invoke(null, mark, heads, 16f, scene.labels, scene.gray, scene.gray.clone(), scene.w, scene.h, filled);
        assertEquals(2, filled.size());
    }
    @Test public void aDarkRuleCannotShiftABalancedDyadToAnEdgeSlice() throws Exception {
        for (float spacing : new float[]{9.25f, 9.75f, 10.5f}) {
            var scene = new Scene() {
                @Override Object staff() {
                    return new OmrScoreInterpreter.Staff(110 - 2 * spacing, 110 + 2 * spacing, spacing);
                }
            };
            Arrays.fill(scene.gray, (byte)255);
            Arrays.fill(scene.labels, (byte)0);
            for (int row = 0; row < 19; row++) {
                int start = (101 + row) * scene.w + 150;
                int upper = 13 - Math.abs(row - 5);
                int lower = 12 - Math.max(0, Math.abs(row - 12) - 1);
                int size = row == 8 ? 11 : Math.max(upper, lower);
                int x = start + (13 - size)/2;
                Arrays.fill(scene.labels, x, x + size, (byte)2);
                boolean rule = row == 0 || row == 9 || row == 18;
                Arrays.fill(scene.gray, start, start + 13, (byte)140);
                int dark = rule ? 13 : row == 13 ? 10 : 11;
                Arrays.fill(scene.gray, start + (13-dark)/2, start + (13-dark)/2 + dark, (byte)50);
            }
            List<?> pair = scene.split();
            assertEquals(2, pair.size());
            var edge = pair.get(0).getClass().getDeclaredMethod("maxY");
            edge.setAccessible(true);
            assertEquals(110, edge.invoke(pair.get(0)));
        }
    }



    @Test public void outgoingTieRequiresTheOwnerBeyondTheStem() {
        int w=100, h=100, x=53, y=40;
        byte[] labels=new byte[w*h], ink=new byte[w*h];
        Arrays.fill(ink,(byte)245);
        for (int dx=-8; dx<=3; dx++) {
            int rule=(y-4)*w+x-dx;
            int arc=(y+Math.round(3.25f+.42f*dx))*w+x-dx;
            labels[rule]=OmrMeasurePostProcessor.STAFF;
            labels[arc]=OmrMeasurePostProcessor.SYMBOL;
            ink[rule]=ink[arc]=30;
        }
        for (int j=-3; j<=8; j++) {
            labels[(y+j)*w+x-8]=OmrMeasurePostProcessor.STEM_OR_REST;
            labels[(y+j+16)*w+x-13]=OmrMeasurePostProcessor.NOTEHEAD;
        }
        assertTrue(LedgerSpaceOwnership.tiePocket(labels,ink,ink.clone(),w,h,x,y+.5f,13,true));
        byte[] dark=ink.clone();
        Arrays.fill(dark,y*w+x-3,y*w+x+4,(byte)50);
        assertFalse(LedgerSpaceOwnership.tiePocket(labels,ink,dark,w,h,x,y+.5f,13,true));
        for (int j=-3; j<=8; j++) labels[(y+j+16)*w+x-13]=0;
        assertFalse(LedgerSpaceOwnership.tiePocket(labels,ink,ink.clone(),w,h,x,y+.5f,13,true));
    }
}
