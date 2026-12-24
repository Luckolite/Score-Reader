// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PageClockRetentionTest {
    @Test public void annotationsRetainSourceClock() {
        var source = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of());
        var origin = new ScoreClockContextSource.Origin("", 0, 1, 300, 100, "", "");
        var clock = new ScoreClockContextSource(origin, 0, 1, 0, List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        var page = source.withClockContextSource(clock);
        assertEquals(clock, page.withPlaybackDirections(List.of()).clockContextSource());
        assertEquals(clock, page.withTremoloSource(page.tremoloSource()).clockContextSource());
        assertEquals(clock, page.withExpressiveEvents(List.of()).clockContextSource());
        assertEquals(clock, page.withSlurSource(page.slurSource()).clockContextSource());
        assertEquals(clock, page.withOpeningPickup(true).clockContextSource());
    }
}
