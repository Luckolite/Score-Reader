// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class StaffSlopeCropPhaseTest {
    private static final int SOURCE_WIDTH = 620, HEIGHT = 380;
    private static final int LEFT = 25, RIGHT = 590;
    private record Page(byte[] labels, byte[] gray, int width) {}

    private static Page crop(int cropLeft, int cropRight, float slope, int rules, int visiblePhases) {
        int width = SOURCE_WIDTH - cropLeft - cropRight;
        byte[] labels = new byte[width * HEIGHT], gray = new byte[labels.length];
        Arrays.fill(gray, (byte) 255);
        for (int sourceX = LEFT; sourceX < RIGHT; sourceX++) {
            int x = sourceX - cropLeft;
            for (int system = 0; system < 2; system++) {
                for (int rail = 0; rail < rules; rail++) {
                    int y = Math.round(95 + system * 140 + rail * 12 + slope * (sourceX - 310));
                    for (int dy = 0; dy < 2; dy++) {
                        int index = (y + dy) * width + x;
                        gray[index] = 34;
                        if (sourceX % 3 < visiblePhases)
                            labels[index] = OmrMeasurePostProcessor.STAFF;
                    }
                }
            }
        }
        return new Page(labels, gray, width);
    }

    @Test public void differentCropsKeepTheSameStaffTilt() {
        for (float slope : new float[] {-.048f, -.012f, 0, .012f, .048f}) {
            for (int visiblePhases : new int[] {1, 2, 3}) {
                for (int cropLeft = 0; cropLeft <= 2; cropLeft++) {
                    var page = crop(cropLeft, 1, slope, 5, visiblePhases);
                    assertEquals("crop=" + cropLeft + ", phases=" + visiblePhases,
                            slope, StaffLabelProjection.estimateStaffSlope(
                                    page.labels(), page.width(), HEIGHT), .0024f);
                }
            }
        }
    }

    @Test public void rawStaffRulesStillHaveToProveCameraGeometry() {
        for (float slope : new float[] {-.048f, .048f}) {
            for (int cropLeft = 1; cropLeft <= 2; cropLeft++) {
                var page = crop(cropLeft, 2 - cropLeft, slope, 5, 1);
                assertNotNull(CameraStaffRoll.detect(page.labels(), page.gray(), page.width(), HEIGHT));
                Arrays.fill(page.gray(), (byte) 255);
                assertNull(CameraStaffRoll.detect(page.labels(), page.gray(), page.width(), HEIGHT));
            }
        }
    }

    @Test public void oneVisiblePhaseWithoutAFiveRuleStaffDoesNotRescueAnAngle() {
        for (int rules = 1; rules <= 4; rules++) {
            var page = crop(1, 1, .048f, rules, 1);
            assertEquals(0, StaffLabelProjection.estimateStaffSlope(
                    page.labels(), page.width(), HEIGHT), 0);
        }
    }

    @Test public void unchangedScoreKeepsItsNotesAndMeasuresAcrossCropPhases() {
        for (float slope : new float[] {-.048f, .048f}) {
            for (int cropLeft = 0; cropLeft <= 2; cropLeft++) {
                var page = crop(cropLeft, 1, slope, 5, 1);
                for (int system = 0; system < 2; system++) {
                    int top = 95 + system * 140;
                    for (int x : new int[] {LEFT, 310, RIGHT - 1}) {
                        for (int y = top; y <= top + 48; y++)
                            ink(page, cropLeft, x, y, slope, OmrMeasurePostProcessor.STEM_OR_REST);
                    }
                    for (int column : new int[] {120, 265, 450}) {
                        int center = top + 24 + (column == 120 ? -12 : column == 450 ? 12 : 0);
                        for (int dx = -8; dx <= 8; dx++) {
                            for (int dy = -5; dy <= 5; dy++) {
                                if (dx * dx / 64f + dy * dy / 25f <= 1)
                                    ink(page, cropLeft, column + dx, center + dy, slope,
                                            OmrMeasurePostProcessor.NOTEHEAD);
                            }
                        }
                        for (int y = center - 32; y <= center; y++)
                            ink(page, cropLeft, column + 8, y, slope, OmrMeasurePostProcessor.STEM_OR_REST);
                    }
                }
                var regions = OmrMeasurePostProcessor.process(page.labels(), page.gray(), page.width(), HEIGHT);
                assertEquals(4, regions.size());
                var recognized = OmrScoreInterpreter.analyze(page.labels(), page.gray(), page.width(), HEIGHT, regions);
                assertArrayEquals(new int[] {6, 4, 2, 6, 4, 2},
                        recognized.notes().stream().mapToInt(ScoreNoteEvent::staffStep).toArray());
            }
        }
    }

    private static void ink(Page page, int cropLeft, int sourceX, int y, float slope, byte label) {
        int row = Math.round(y + slope * (sourceX - 310));
        int index = row * page.width() + sourceX - cropLeft;
        page.gray()[index] = 34;
        page.labels()[index] = label;
    }
}
