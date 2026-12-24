// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

/** A matching bar grid alone cannot attach an independent row to a grand staff. */
public final class MixedStaffGroupingOwnershipTest {
    private static final int WIDTH = 1000;

    private static final class Page {
        final int height, gap;
        final int[] bars = new int[6];
        final byte[] labels, gray;
        final List<Integer> staffTops = new ArrayList<>();

        Page(int gap, boolean cropped, int... groups) {
            this.gap = gap;
            height = (Arrays.stream(groups).sum() + groups.length * 2) * 12 * gap + 40;
            labels = new byte[WIDTH * height];
            gray = new byte[labels.length];
            Arrays.fill(gray, (byte) 255);
            int left = cropped ? 8 : 70, right = cropped ? WIDTH - 10 : 930;
            for (int i = 0; i < bars.length; i++) bars[i] = left + (right - left) * i / 5;
            int top = 35;
            for (int group : groups) {
                int first = top;
                for (int row = 0; row < group; row++) {
                    staffTops.add(top);
                    int bottom = top + 4 * gap;
                    for (int line = 0; line < 5; line++) {
                        int offset = (top + gap * line) * WIDTH;
                        Arrays.fill(gray, offset + left, offset + right + 1, (byte) 0);
                        Arrays.fill(labels, offset + left, offset + right + 1, (byte) 4);
                    }
                    for (int x : bars) rule(x, top, bottom);
                    if (row < group - 1) top = bottom + 4 * gap;
                    else {
                        if (group > 1) for (int i : new int[]{2, 4}) rule(bars[i], first, bottom);
                        top = bottom + 8 * gap;
                    }
                }
            }
        }

        void rule(int x, int top, int bottom) {
            for (int y = top; y <= bottom; y++) {
                labels[y * WIDTH + x] = 1;
                gray[y * WIDTH + x] = 0;
            }
        }

        void brokenLinks(int... barsToConnect) {
            for (int i : barsToConnect) {
                rule(bars[i], staffTops.get(0) + 4 * gap, staffTops.get(0) + 7 * gap);
                rule(bars[i], staffTops.get(1) - 2 * gap, staffTops.get(1));
            }
        }

        void textLane(int count, float fraction, boolean cropped) {
            int baseline = staffTops.get(0) + (cropped ? 9 : 7) * gap;
            int span = Math.round((bars[5] - bars[0]) * fraction);
            int h = Math.round(gap * .95f), w = Math.round(gap * .48f);
            for (int i = 0; i < count; i++) {
                int x = bars[0] + 2 * gap + span * i / count;
                for (int y = baseline - h; y < baseline; y++)
                    for (int xx = x; xx < x + w; xx++)
                        if (xx - x < 2 || y >= baseline - 2 || i % 3 == 0 && y <= baseline - h + 1)
                            gray[y * WIDTH + xx] = 0;
            }
        }

        List<String> owners() {
            var measures = OmrMeasurePostProcessor.process(labels, gray, WIDTH, height);
            return OmrScoreInterpreter.techniqueStaffs(labels, gray, WIDTH, height, measures)
                    .stream().map(staff -> staff.index() + "/" + staff.count()).toList();
        }
    }

    @Test public void independentRowsDoNotJoinTheNextConnectedSystem() {
        for (int gap : new int[]{8, 12, 16}) {
            assertEquals(List.of("0/1", "0/2", "1/2", "0/1"), new Page(gap, false, 1, 2, 1).owners());
            assertEquals(List.of("0/2", "1/2", "0/1", "0/2", "1/2"), new Page(gap, false, 2, 1, 2).owners());
        }
    }

    @Test public void aCroppedSoloAndPianoCanShareTimeWithPrintedWordsBetween() {
        var page = new Page(12, true, 1, 2);
        page.textLane(12, .30f, true);
        assertEquals(List.of("0/3", "1/3", "2/3"), page.owners());
        assertEquals(List.of("0/1", "0/2", "1/2"), new Page(12, true, 1, 2).owners());
    }

    @Test public void aBroadTextLaneOrTwoBrokenConnectionsCanSupportAFullSystem() {
        var lyrics = new Page(12, false, 1, 2);
        lyrics.textLane(20, .70f, false);
        assertEquals(List.of("0/3", "1/3", "2/3"), lyrics.owners());
        var interrupted = new Page(12, false, 1, 2);
        interrupted.brokenLinks(2, 4);
        assertEquals(List.of("0/3", "1/3", "2/3"), interrupted.owners());
    }

    @Test public void anIsolatedMarkOrSingleIncompleteRuleCannotJoinSystems() {
        var mark = new Page(12, false, 1, 2);
        mark.textLane(4, .08f, false);
        assertEquals(List.of("0/1", "0/2", "1/2"), mark.owners());
        var rule = new Page(12, false, 1, 2);
        rule.brokenLinks(2);
        assertEquals(List.of("0/1", "0/2", "1/2"), rule.owners());
    }
}
