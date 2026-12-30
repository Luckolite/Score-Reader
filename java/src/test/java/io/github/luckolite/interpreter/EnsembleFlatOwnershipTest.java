// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class EnsembleFlatOwnershipTest {
    private static final int W = 540, H = 530, GAP = 16;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H], source = new byte[W * H];
    private final List<Object> headers = new ArrayList<>(), heads = new ArrayList<>(), staffs = new ArrayList<>();

    private void ink(int x, int y, int label) {
        labels[y * W + x] = (byte) label;
        source[y * W + x] = gray[y * W + x] = 0;
    }

    private static Class<?> nested(String type) throws ReflectiveOperationException {
        return Class.forName(OmrScoreInterpreter.class.getName() + "$" + type);
    }

    private void component(int l, int r, int t, int b, int label) throws ReflectiveOperationException {
        var component = nested("Component");
        var factory = component.getDeclaredConstructor(int.class, int.class, int.class, int.class, int.class,
                float.class, float.class);
        factory.setAccessible(true);
        int count = 0;
        for (int y = t; y <= b; y++)
            for (int x = l; x <= r; x++) if (labels[y * W + x] == label) count++;
        var glyph = factory.newInstance(count, l, r, t, b, (l + r) * .5f, (t + b) * .5f);
        if (label == 2) heads.add(glyph);
        else {
            var create = nested("AccidentalCandidate").getDeclaredConstructor(component, byte.class);
            create.setAccessible(true);
            headers.add(create.newInstance(glyph, (byte) label));
        }
    }

    private void note(int x, int y) throws ReflectiveOperationException {
        for (int i = -10; i <= 10; i++)
            for (int j = -8; j <= 8; j++)
                if (i * i * .01 + j * j / 64. <= 1) ink(x+i, y+j, 2);
        component(x-10, x+10, y-8, y+8, 2);
    }

    private void flat(int x, int y) throws ReflectiveOperationException {
        for (int dy = -32; dy <= 8; dy++)
            for (int i = x; i <= x + 2; i++) ink(i, y + dy, 3);
        for (int dy = -7; dy <= 7; dy++)
            for (int dx = 3; dx <= 13; dx++) {
                double distance = Math.pow((dx - 4) / 9., 2) + Math.pow(dy / 7., 2);
                if (distance >= .40 && distance <= 1) ink(x + dx, y + dy, 3);
            }
        component(x, x+13, y-32, y+8, 3);
    }

    private void page() throws ReflectiveOperationException {
        Arrays.fill(gray, (byte) 255);
        Arrays.fill(source, (byte) 255);
        var lane = nested("Staff");
        var make = lane.getDeclaredConstructor(float.class, float.class, float.class);
        var count = lane.getDeclaredField("count");
        var index = lane.getDeclaredField("index");
        make.setAccessible(true);
        count.setAccessible(true);
        index.setAccessible(true);
        for (int i = 0; i < 3; i++) {
            int top = 80 + i * 140;
            var staff = make.newInstance((float) top, top + 4f * GAP, (float) GAP);
            count.setInt(staff, 3);
            index.setInt(staff, i);
            staffs.add(staff);
            for (int k = 0; k < 5; k++)
                for (int x = 25; x < W - 10; x++) ink(x, top + k * GAP, 4);
        }
    }

    @SuppressWarnings("unchecked")
    private List<Integer> keys(List<MeasureRegion> bars) throws ReflectiveOperationException {
        var budget = nested("RawCourtesyBudget");
        var empty = budget.getDeclaredMethod("unavailable");
        empty.setAccessible(true);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("detectKeyChangesWithHeaders",
                byte[].class, byte[].class, byte[].class, int.class, int.class, List.class,
                List.class, List.class, List.class, List.class, budget);
        method.setAccessible(true);
        var changes = (List<ScoreKeyChange>) method.invoke(null, labels, gray, source, W, H,
                bars, staffs, headers, heads, new ArrayList<>(), empty.invoke(null));
        return changes.stream().map(ScoreKeyChange::fifths).toList();
    }

    private List<Integer> chord(boolean lead, boolean detached, boolean repeat) throws ReflectiveOperationException {
        page();
        int onset = detached ? 344 : 292;
        if (lead) flat(261, 88);
        note(onset, 88);
        flat(245, 252);
        flat(262, 228);
        note(onset, 228);
        note(onset, 252);
        note(onset, 268);
        if (repeat) {
            flat(245, 392);
            flat(262, 368);
        }
        note(onset, 400);
        return keys(List.of(new MeasureRegion(.08f, .44f, .08f, .90f),
                new MeasureRegion(238f / W, .96f, .08f, .90f)));
    }

    private void cut(int middle) {
        for (int y = -24; y <= 24; y++)
            for (int x = -16; x <= 16; x++) {
                double outer = x*x / 256. + y*y / 576.;
                double inner = x*x / 100. + y*y / 324.;
                if (outer <= 1 && inner >= 1 && !(x > 0 && Math.abs(y) < 9))
                    ink(145 + x, middle + y, 3);
            }
        for (int y = -28; y <= 28; y++)
            for (int x = -1; x <= 1; x++) ink(145 + x, middle + y, 3);
    }

    private boolean repeatedCut() throws ReflectiveOperationException {
        var proof = OmrScoreInterpreter.class.getDeclaredMethod("repeatedCutAtFlat",
                byte[].class, byte[].class, int.class, int.class, MeasureRegion.class, List.class,
                nested("Staff"), float.class);
        proof.setAccessible(true);
        return (boolean) proof.invoke(null, gray, source, W, H,
                new MeasureRegion(.34f, .96f, .08f, .90f), staffs, staffs.get(0), 145f);
    }

    @Test public void cutMustRepeatOnTwoStavesInBothRasters() throws Exception {
        page();
        cut(112);
        assertEquals(false, repeatedCut());
        cut(252);
        assertEquals(true, repeatedCut());
        for (int y = 220; y < 284; y++)
            Arrays.fill(source, y * W + 129, y * W + 162, (byte) 255);
        assertEquals(false, repeatedCut());
    }

    @Test public void keyCopiesDoNotBecomeCutSigns() throws Exception {
        page();
        flat(139, 112);
        flat(139, 252);
        assertEquals(false, repeatedCut());
    }

    @Test public void detachedFlatsKeepTheirSignatureVote() throws Exception {
        assertEquals(List.of(-2), chord(true, true, false));
    }

    @Test public void alignedLeadFlatAndTwoChordFlatsStayLocal() throws Exception {
        assertEquals(List.of(), chord(true, false, false));
    }

    @Test public void independentCopyKeepsItsSignatureVote() throws Exception {
        assertEquals(List.of(-2), chord(true, false, true));
    }

    @Test public void aLonePairKeepsItsSignatureVote() throws Exception {
        assertEquals(List.of(-2), chord(false, false, false));
    }
}
