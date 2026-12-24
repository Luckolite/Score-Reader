// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.List;
import org.junit.Test;

public class UnconfirmedCutTest {
    private static ScoreClockContextSource.MeterRead raster(boolean bounded) {
        return new ScoreClockContextSource.MeterRead(
                0, 0, "2/2", 2, 2, bounded ? new ScoreClockContextSource.RasterBox(10, 20, 40, 100)
                        : ScoreClockContextSource.RasterBox.unknown(),
                -1, 0, 1, 0, "", ScoreClockContextSource.MeterRoute.RASTER_UNBOUNDED,
                true, ScoreClockContextSource.Status.UNKNOWN);
    }

    @Test public void unreadAttemptsCannotConfirmAProvisionalCutSign() {
        var retry = new ScoreClockContextSource.MeterRead(
                1, 0, "", 0, 0, new ScoreClockContextSource.RasterBox(30, 55, 57, 122),
                60, 15, 0, 0, "", ScoreClockContextSource.MeterRoute.UNREAD_CANDIDATE,
                false, ScoreClockContextSource.Status.UNREAD);
        assertTrue(ParallelSubdivisionClock.unconfirmedCut(List.of(raster(false), retry)));
        assertFalse(ParallelSubdivisionClock.unconfirmedCut(List.of(retry)));
        assertFalse(ParallelSubdivisionClock.unconfirmedCut(List.of(raster(true), retry)));
        assertFalse(ParallelSubdivisionClock.unconfirmedCut(List.of(raster(false), raster(false))));
    }

    @Test public void aReadWithIndependentBoundsPreventsCorrection() {
        var read = new ScoreClockContextSource.MeterRead(
                1, 0, "2/2", 2, 2, new ScoreClockContextSource.RasterBox(10, 40, 39, 108),
                43, 15, 3, 0, "", ScoreClockContextSource.MeterRoute.READER_BOUNDED,
                true, ScoreClockContextSource.Status.OBSERVATION);
        assertFalse(ParallelSubdivisionClock.unconfirmedCut(List.of(read, raster(false))));
    }
}
