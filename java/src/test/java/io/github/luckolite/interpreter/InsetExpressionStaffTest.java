// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class InsetExpressionStaffTest {
    private static final int WIDTH = 800, HEIGHT = 300;
    private static final int LEFT = 60, RIGHT = 740;
    private static final int INSET_LEFT = 190, INSET_RIGHT = 635;
    private static final int INSET_TOP = 154, INSET_GAP = 8;

    @Test public void shortExpressionStrokesCannotBlockAProvenConnector() throws Exception {
        byte[] ink = printedNeighbors(true);
        drawInsetFragments(ink, 35);
        assertTrue(InteriorStaffScaleEvidence.printedFragments(ink, WIDTH, HEIGHT, INSET_LEFT,
                INSET_RIGHT, INSET_GAP, (line, x) -> INSET_TOP + INSET_GAP * line));
        assertTrue(unsupported(ink, List.of(LEFT, 220, 410, RIGHT)));
    }

    @Test public void sustainedWeakCueRulesKeepTheInsetLane() throws Exception {
        byte[] ink = printedNeighbors(true);
        drawInsetFragments(ink, 130);
        assertFalse(unsupported(ink, List.of(LEFT, 220, 410, RIGHT)));
    }

    @Test public void independentSystemsCannotSupplyTheConnectorProof() throws Exception {
        byte[] ink = printedNeighbors(false);
        drawInsetFragments(ink, 35);
        assertFalse(unsupported(ink, List.of(LEFT, 220, 410, RIGHT)));
    }

    @Test public void connectorNeedsIndependentlyAlignedPrintedBars() throws Exception {
        byte[] ink = printedNeighbors(true);
        drawInsetFragments(ink, 35);
        assertFalse(unsupported(ink, List.of(LEFT, 235, 410, RIGHT)));
    }

    private static boolean unsupported(byte[] gray, List<Integer> lowerBoundaries) throws Exception {
        Class<?> type=Class.forName(OmrMeasurePostProcessor.class.getName()+"$StaffRun");
        var constructor=type.getDeclaredConstructor(
                int.class,int.class,float.class,int.class,int.class,List.class,float.class);
        constructor.setAccessible(true);
        var upper=constructor.newInstance(100,140,10f,LEFT,RIGHT,List.of(LEFT,220,410,RIGHT),0f);
        var lower=constructor.newInstance(220,260,10f,LEFT,RIGHT,lowerBoundaries,0f);
        var inset=constructor.newInstance(INSET_TOP,INSET_TOP+4*INSET_GAP,(float)INSET_GAP,
                INSET_LEFT,INSET_RIGHT,List.of(INSET_LEFT,INSET_RIGHT),0f);
        var method=OmrMeasurePostProcessor.class.getDeclaredMethod("unsupportedInsetConnectorLane",
                byte[].class,int.class,int.class,type,type,type,PrintedStaffAdmission.Evidence.class);
        method.setAccessible(true);
        var evidence=PrintedStaffAdmission.railEvidence(gray,WIDTH,HEIGHT,INSET_LEFT,INSET_RIGHT,INSET_GAP,
                (line,x)->INSET_TOP+line*INSET_GAP);
        return (boolean) method.invoke(null,gray,WIDTH,HEIGHT,inset,upper,lower,evidence);
    }

    private static byte[] printedNeighbors(boolean connect) {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte)255);
        for (int origin : new int[] {100, 220}) {
            for (int line=0; line<5; line++) {
                int at=(origin+line*10)*WIDTH;
                Arrays.fill(ink,at+LEFT,at+RIGHT+1,(byte)10);
            }
        }
        if (connect) for (int y=100; y<=260; y++) ink[y*WIDTH+LEFT]=0;
        return ink;
    }

    private static void drawInsetFragments(byte[] ink, int span) {
        for (int line : new int[] {0, 2, 4}) {
            int at=(INSET_TOP+line*INSET_GAP)*WIDTH+INSET_LEFT+30;
            Arrays.fill(ink,at,at+span,(byte)80);
        }
    }
}
