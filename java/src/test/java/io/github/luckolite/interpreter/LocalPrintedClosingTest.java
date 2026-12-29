// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public final class LocalPrintedClosingTest {
    private static final int WIDTH=1060, HEIGHT=760, TOP=142, GAP=11;
    private static final int DIVIDER=706, OLD_EDGE=735, CAP=904;
    private static final List<Integer> RETAINED=List.of(120,267,382,497,610,OLD_EDGE);

    @Test public void restoresABoundedClosingWithTwoAgreeingTraces() throws Exception {
        var fixture=new Fixture();
        assertEquals(List.of(120,267,382,497,610,DIVIDER,CAP),fixture.recover(fixture.original.clone()));
    }

    @Test public void abstainsWhenOneRasterLosesThePrintedTerminal() throws Exception {
        var fixture=new Fixture();
        byte[] changed=fixture.original.clone();
        for(int y=TOP;y<=TOP+4*GAP;y++) if((y-TOP)%GAP!=0)
            Arrays.fill(changed,y*WIDTH+CAP-2,y*WIDTH+CAP+3,(byte)240);
        assertEquals(RETAINED,fixture.recover(changed));
    }

    @Test public void aDividerIsNotATerminalWhenTheRailsContinue() throws Exception {
        var fixture=new Fixture();
        for(int y=TOP;y<=TOP+4*GAP;y+=GAP)
            Arrays.fill(fixture.original,y*WIDTH+CAP,y*WIDTH+CAP+74,(byte)38);
        assertEquals(RETAINED,fixture.recover(fixture.original.clone()));
    }

    @Test public void independentlyMeasuredClosingPhaseLeavesExistingBoundariesIntact() throws Exception {
        var fixture = new Fixture();
        assertNotNull(fixture.earlyClosingPitch(fixture.original.clone()));
    }

    @Test public void earlyClosingPhaseNeedsTheTerminalInBothRasters() throws Exception {
        var fixture = new Fixture();
        byte[] prepared = fixture.original.clone();
        for (int y = TOP; y <= TOP + 4 * GAP; y++)
            if ((y - TOP) % GAP != 0) Arrays.fill(prepared, y * WIDTH + CAP - 2, y * WIDTH + CAP + 3, (byte) 240);
        assertNull(fixture.earlyClosingPitch(prepared));
    }

    private static final class Fixture {
        final byte[] original=new byte[WIDTH*HEIGHT];
        final byte[] labels=new byte[WIDTH*HEIGHT];

        Fixture() {
            Arrays.fill(original,(byte)240);
            for(int y=TOP;y<=TOP+4*GAP;y+=GAP)
                Arrays.fill(original,y*WIDTH+120,y*WIDTH+CAP+1,(byte)38);
            for(int x:new int[]{267,382,497,610,DIVIDER,CAP})
                for(int y=TOP;y<=TOP+4*GAP;y++) {
                    original[y*WIDTH+x]=24;
                    labels[y*WIDTH+x]=OmrMeasurePostProcessor.STEM_OR_REST;
                }
            for(int y=TOP+15;y<=TOP+22;y++)
                for(int x=790;x<=803;x++) {
                    original[y*WIDTH+x]=27;
                    labels[y*WIDTH+x]=OmrMeasurePostProcessor.NOTEHEAD;
                }
        }

        SelectedMeasureOrigins.RegisteredPitch earlyClosingPitch(byte[] prepared) throws Exception {
            var origins = new SelectedMeasureOrigins();
            var systems = new ArrayList<OmrMeasurePostProcessor.SystemRun>();
            for (int top : new int[]{TOP - 110, TOP, TOP + 110}) {
                int right = top == TOP ? WIDTH - 25 : CAP;
                var cuts = List.of(120, 267, 382, 497, 610, OLD_EDGE, right);
                var member = new OmrMeasurePostProcessor.StaffRun(top, top + 4 * GAP, GAP, 120, right, cuts, 0);
                origins.born(member, new int[]{top, top + GAP, top + 2 * GAP, top + 3 * GAP, top + 4 * GAP},
                        GAP, 120, right, 0, null);
                systems.add(new OmrMeasurePostProcessor.SystemRun(member));
            }
            var originalCuts = systems.get(1).boundaries;
            var method = OmrMeasurePostProcessor.class.getDeclaredMethod("recoverSourceBoundedOverlongEndings",
                    List.class, byte[].class, byte[].class, byte[].class, int.class, int.class, SelectedMeasureOrigins.class);
            method.setAccessible(true);
            method.invoke(null, systems, labels, prepared, original, WIDTH, HEIGHT, origins);
            assertEquals(originalCuts, systems.get(1).boundaries);
            var staff = systems.get(1).firstStaff;
            var proof = origins.member(staff, GAP, 120, WIDTH - 25, 0, null).sourceClosingPitch;
            if (proof != null) assertNotNull(proof.at(CAP - 36));
            return proof;
        }

        List<Integer> recover(byte[] prepared) throws Exception {
            var systems=new ArrayList<OmrMeasurePostProcessor.SystemRun>();
            for(int top=32;top<=582;top+=110)
                systems.add(new OmrMeasurePostProcessor.SystemRun(new OmrMeasurePostProcessor.StaffRun(
                        top,top+4*GAP,GAP,RETAINED.get(0),OLD_EDGE,RETAINED,0)));
            var method=OmrMeasurePostProcessor.class.getDeclaredMethod("recoverLocalPrintedClosings",
                    List.class,byte[].class,byte[].class,byte[].class,int.class,int.class,
                    SelectedMeasureOrigins.class);
            method.setAccessible(true);
            method.invoke(null,systems,labels,prepared,original,WIDTH,HEIGHT,null);
            return systems.get(1).boundaries;
        }
    }
}
