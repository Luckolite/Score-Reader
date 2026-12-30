// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class BowedOpeningTest {
    private static final int W = 1200, H = 400;
    private static byte[] rails(int lines) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 240);
        for (int x = 100; x < 1160; x++) {
            int y = 180 + Math.round((x - 500) * (x - 500) / 15000f);
            for (int line = 0; line < lines; line++)
                for (int j = -1; j <= 1; j++) ink[(y - line * 16 + j) * W + x] = 22;
        }
        return ink;
    }

    private static byte[] labels() {
        byte[] labels = new byte[W * H];
        for (int y = 122; y < 134; y++) Arrays.fill(labels, y*W + 302, y*W + 318, (byte) 2);
        return labels;
    }

    private static StaffPitchTrack measure(byte[] labels, byte[] prepared, byte[] raw) {
        return OmrMeasurePostProcessor.bowedOpening(labels, prepared, raw, W, H, 340, 1100, 180, 16,
                StaffPitchTrack.linear(W, 180, 16, .08f));
    }

    @Test public void requiresBothPlanesAndAnExcludedHead() {
        byte[] prepared = rails(5), raw = rails(5);
        var track = measure(labels(), prepared, raw);
        assertNotNull(track);
        assertTrue(track.verifiedAt(310));
        assertEquals(182, track.at(310)[0], 2);
        assertNull(measure(new byte[W * H], prepared, raw));
        assertNull(measure(labels(), raw, raw));
        assertNull(measure(labels(), rails(3), raw));
        assertNull(measure(labels(), prepared, rails(3)));
        assertNull(measure(labels(), prepared, null));
    }

    private static OmrScoreInterpreter.Staff owner() {
        var s = new OmrScoreInterpreter.Staff(116, 180, 16);
        s.pitchSlope = .08f;
        s.pitchTrack = StaffPitchTrack.linear(W, 180, 16, s.pitchSlope);
        return s;
    }

    @Test public void preservesVerifiedAndAmbiguousOwners() {
        var track = measure(labels(), rails(5), rails(5));
        var row = new OmrMeasurePostProcessor.StaffRun(116, 180, 16, 180, 1100,
                List.of(180, 1100), .08f, track, true);
        var frames = List.of(new SelectedMeasureOrigins.PhysicalMember(row, null,
                16, 180, 1100, .08f, track));
        var a = owner();
        var b = owner();
        var original = a.pitchTrack;
        OmrScoreInterpreter.bindBowedOpening(List.of(a, b), frames);
        assertSame(original, a.pitchTrack);
        a.count = 2;
        OmrScoreInterpreter.bindBowedOpening(List.of(a), frames);
        assertSame(original, a.pitchTrack);
        a.count = 1;
        OmrScoreInterpreter.bindBowedOpening(List.of(a), frames);
        assertSame(track, a.pitchTrack);
        var verified = measure(labels(), rails(5), rails(5));
        a.pitchTrack = verified;
        OmrScoreInterpreter.bindBowedOpening(List.of(a), frames);
        assertSame(verified, a.pitchTrack);
    }
}
