package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ScriptHeaderTest {
    private final byte[] ink = new byte[1440 * 200];

    private void block(int x, int y, int xmax, int ymax) {
        for (int row = y; row <= ymax; row++)
            Arrays.fill(ink, row * 1440 + x, row * 1440 + xmax + 1, (byte) 0);
    }

    private void flat(int x, int y) {
        block(x, y - 18, x + 1, y + 9);
        block(x + 3, y - 4, x + 10, y + 3);
    }

    private ScriptHeader.Reading detect() {
        return ScriptHeader.read(ink, 1440, 200, 48, 64, 16);
    }

    @Test public void requireClefAndOrderedFlats() {
        Arrays.fill(ink, (byte) 255);
        for (int y = 64; y <= 128; y += 16) block(48, y, 310, y);
        block(48, 64, 51, 128);
        flat(116, 96);
        flat(136, 72);
        assertNull(detect());
        block(75, 42, 80, 78);
        block(70, 84, 86, 117);
        block(77, 125, 82, 143);
        var pair = detect();
        assertNotNull(pair);
        assertEquals(2, pair.flats());
        assertEquals(0, pair.meter());
        flat(156, 104);
        assertEquals(3, detect().flats());
        flat(176, 80);
        assertNull(detect());
    }

    @Test public void protectInkBetweenTwoHeavyRules() {
        Arrays.fill(ink, (byte) 255);
        for (int y = 64; y <= 128; y += 16) block(48, y, 310, y);
        block(48, 64, 60, 128);
        block(252, 64, 264, 128);
        var header = new ScriptHeader.Reading(252, 64, 16, 2, 2, 371);
        assertTrue(ScriptHeader.silentInterval(ink, 1440, 200, 63, header, .085f));
        block(118, 84, 132, 95);
        assertFalse(ScriptHeader.silentInterval(ink, 1440, 200, 63, header, .085f));
    }

    @Test public void preserveExplicitMeterAndCropBounds() {
        assertNull(ScriptHeader.read(ink, 1440, 200, 1410, 64, 16));
        assertNull(ScriptHeader.read(ink, 1440, 200, 48, 8, 16));
        var meter = new ScoreMeterChange(0, 3, 4);
        var original = new ScoreMeterChange(0, 2, 4);
        var result = new ScriptHeader.Result(java.util.List.of(), java.util.List.of(meter), java.util.List.of());
        assertEquals(java.util.List.of(original), result.supplement(java.util.List.of(original)));
    }
    @Test public void protectMusicBeyondHeaderAndRequireDualEvidence() {
        Arrays.fill(ink, (byte) 255);
        for (int y = 64; y <= 128; y += 16) block(48, y, 310, y);
        block(48, 64, 51, 128);
        block(75, 42, 80, 78);
        block(70, 84, 86, 117);
        block(77, 125, 82, 143);
        flat(116, 96);
        flat(136, 72);
        var clef = new ScoreRestEvent(0, .12f, .48f, .12f, 0, 1, .5, ScoreRestEvent.Kind.LITERAL);
        var music = new ScoreRestEvent(0, .66f, .48f, .12f, 0, 1, .5, ScoreRestEvent.Kind.LITERAL);
        var rests = java.util.List.of(clef, music);
        var staff = java.util.List.of(new SixteenthRestDetector.Staff(64, 128, 16, 0, 1));
        var bars = java.util.List.of(new MeasureRegion(48f/1440, 310f/1440, 0, 1));
        assertEquals(java.util.List.of(music), ScriptHeader.withoutSignatureRests(
                rests, staff, bars, ink, ink.clone(), 1440, 200));
        assertSame(rests, ScriptHeader.withoutSignatureRests(rests, staff, bars, ink, ink, 1440, 200));
        byte[] blank = new byte[ink.length];
        Arrays.fill(blank, (byte) 255);
        assertSame(rests, ScriptHeader.withoutSignatureRests(rests, staff, bars, ink, blank, 1440, 200));
    }

    @Test public void risingRailNeedsShaftAndSlope() {
        Arrays.fill(ink, (byte) 255);
        for (int i = 74; i <= 124; i++) {
            int row = 125 - (i - 74) / 3;
            block(i, row - 4, i, row + 4);
        }
        assertFalse(OmrScoreInterpreter.risingPairInk(ink, 1440, 200, 130, 60, 80, 100, 20));
        block(124, 60, 125, 108);
        assertTrue(OmrScoreInterpreter.risingPairInk(ink, 1440, 200, 130, 60, 80, 100, 20));
        Arrays.fill(ink, (byte) 255);
        block(124, 60, 125, 108);
        block(74, 103, 125, 110);
        assertFalse(OmrScoreInterpreter.risingPairInk(ink, 1440, 200, 130, 60, 80, 100, 20));
    }
}
