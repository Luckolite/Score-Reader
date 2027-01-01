// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.*;
import io.github.luckolite.interpreter.PlayingTechniqueDetector.Staff;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class OpeningSignatureEvidenceTest {
    private static final int W = 300, H = 230;
    private final byte[] labels = new byte[W*H], gray = new byte[W*H];
    private final List<Staff> staffs = List.of(new Staff(30,70,10,0,2), new Staff(120,160,10,1,2));

    public OpeningSignatureEvidenceTest() { Arrays.fill(gray, (byte)255); }

    private void ink(int x, int y, int width, int height, byte kind) {
        for (int j = y; j < y+height; j++)
            for (int i = x; i < x+width; i++) {
                labels[j*W+i] = kind;
                gray[j*W+i] = 0;
            }
    }

    private ScorePageInterpretation read(ScorePageInterpretation input) {
        return OpeningSignatureEvidence.apply(input, labels, gray, W, H, staffs);
    }

    @Test public void missingOpeningRequiresTheWholePrintedSequenceOnEveryStaff() {
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(.5f,.9f,.03f,.74f),
                new MeasureRegion(.4f,.9f,.78f,.96f)), List.of()).withKeyChanges(List.of(new ScoreKeyChange(1,-3)));
        for (int top : new int[]{30,120}) {
            ink(112,top+2,2,26,CLEF_OR_KEY);
            ink(123,top-13,2,26,CLEF_OR_KEY);
        }
        ink(134,37,2,26,CLEF_OR_KEY);
        assertSame(score,read(score));
        ink(134,127,2,26,CLEF_OR_KEY);
        assertEquals(List.of(new ScoreKeyChange(0,-3)),read(score).keyChanges());
        ink(144,112,2,26,CLEF_OR_KEY);
        assertSame(score,read(score));
    }

    @Test public void oneBlankSlotCannotCancelTheKey() {
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(.5f,.9f,.03f,.74f)),List.of())
                .withKeyChanges(List.of(new ScoreKeyChange(0,-2)))
                .withMeterChanges(List.of(new ScoreMeterChange(0,3,4)));
        for (int top : new int[]{30,120}) {
            ink(105,top,22,35,CLEF_OR_KEY);
            ink(136,top+1,13,14,SYMBOL);
        }
        ink(136,52,13,14,SYMBOL);
        assertSame(score,read(score));
        ink(136,142,13,14,SYMBOL);
        assertEquals(List.of(new ScoreKeyChange(0,0)),read(score).keyChanges());
        ink(133,120,2,25,CLEF_OR_KEY);
        assertSame(score,read(score));
    }

    private void common(int y) {
        ink(127, y, 54, 1, STAFF);
        ink(141, y-7, 4, 15, SYMBOL);
        ink(144, y-8, 10, 2, SYMBOL);
        ink(144, y+7, 10, 2, SYMBOL);
        ink(152, y-6, 4, 4, SYMBOL);
    }

    @Test public void pairedOpenBowlsMustAgreeOnCutTimeAndRespectAnExistingMeter() {
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(.5f,.9f,.03f,.74f)),List.of());
        common(50);
        assertSame(score, read(score));
        common(140);
        assertEquals(List.of(new ScoreMeterChange(0,4,4)),read(score).meterChanges());
        ink(148,36,1,29,SYMBOL);
        assertSame(score, read(score));
        ink(148,126,1,29,SYMBOL);
        assertEquals(List.of(new ScoreMeterChange(0,2,2)),read(score).meterChanges());
        var printed = score.withMeterChanges(List.of(new ScoreMeterChange(0,3,4)));
        assertSame(printed, read(printed));
        ink(152,142,4,6,SYMBOL);
        assertSame(score, read(score));
    }

    @Test public void pairedInnerDigitCurvesDoNotImplyCommonOrCutTime() {
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(.5f,.9f,.03f,.74f)),List.of());
        for (int y : new int[]{50,140}) {
            common(y);
            ink(144, y-18, 9, 3, SYMBOL);
            ink(144, y+16, 9, 3, SYMBOL);
        }
        assertSame(score, read(score));
        for (int y : new int[]{50,140}) ink(148, y-14, 1, 29, SYMBOL);
        assertSame(score, read(score));
    }

    @Test public void cutTimeWithFilledBowlRequiresTwoShortProjectingStrokes() {
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(.5f,.9f,.03f,.74f)),List.of());
        for (int y : new int[]{50,140}) {
            ink(149,y-7,9,15,SYMBOL);
            ink(159,y-7,5,6,SYMBOL);
            ink(155,y-13,3,27,SYMBOL);
        }
        assertEquals(List.of(new ScoreMeterChange(0,2,2)),read(page).meterChanges());
        ink(155,120,3,41,SYMBOL);
        assertSame(page,read(page));
    }

    @Test public void aFreeOpeningNeedsClearKeySlotsOnBothSystems() {
        var bars = List.of(new MeasureRegion(.32f,.98f,0,.48f),
                new MeasureRegion(.22f,.58f,.49f,.99f), new MeasureRegion(.58f,.98f,.49f,.99f));
        var rows = List.of(new Staff(8,48,10,0,2),new Staff(65,105,10,1,2),
                new Staff(117,157,10,0,2),new Staff(180,220,10,1,2));
        for (int y : new int[]{8,65}) ink(58,y,24,34,CLEF_OR_KEY);
        for (int y : new int[]{117,180}) {
            ink(45,y,23,34,CLEF_OR_KEY);
            ink(74,y+2,14,15,SYMBOL);
            ink(74,y+22,14,15,SYMBOL);
        }
        assertTrue(OpeningSignatureEvidence.unkeyedIntro(bars,labels,gray,W,H,rows));
        var page = new ScorePageInterpretation(bars, List.of())
                .withMeterChanges(List.of(new ScoreMeterChange(1, 4, 4)));
        var resolved = OpeningSignatureEvidence.apply(page, labels, gray, W, H, rows);
        assertEquals(List.of(new ScoreKeyChange(0, 0)), resolved.keyChanges());
        assertEquals(page.meterChanges(), resolved.meterChanges());
        ink(84,8,4,29,CLEF_OR_KEY);
        assertSame(page, OpeningSignatureEvidence.apply(page, labels, gray, W, H, rows));
        assertFalse(OpeningSignatureEvidence.unkeyedIntro(bars,labels,gray,W,H,rows));
    }
}
