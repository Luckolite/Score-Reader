// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class MeasuredGapDyadTest {
    private static final int W = 320, H = 240, X = 160, Y = 144;
    private static final float SLOPE = .13f;
    private static byte[] page(int lines, boolean shaft, boolean ledger) {
        var ink = new byte[W*H];
        Arrays.fill(ink,(byte)243);
        for (int x=0; x<W; x++) {
            int dy = Math.round((x-X)*SLOPE);
            for (int line=1; line<=lines; line++)
                for (int j=-1; j<=1; j++) ink[(Y-16*line+dy+j)*W+x] = 16;
            if (ledger && Math.abs(x-X) <= 20)
                for (int j=-1; j<=1; j++) ink[(Y+j)*W+x] = 16;
        }
        for (int y=Y-24; y<=Y; y+=24)
            for (int j=-8; j<=8; j++)
                for (int i=-10; i<=10; i++)
                    if (i*i+j*j*1.6f <= 100) ink[(y+j)*W+X+i] = 16;
        if (shaft)
            for (int y=Y-74; y<=Y; y++) Arrays.fill(ink,y*W+X+8,y*W+X+11,(byte)16);
        return ink;
    }

    private static float[] recover(byte[] source, int halfWidth, boolean partner) throws Exception {
        return recover(source,halfWidth,partner,0);
    }

    private static float[] recover(byte[] source, int halfWidth, boolean partner, int local) throws Exception {
        var track = new StaffPitchTrack(List.of(new float[]{X-100,Y-16-100*SLOPE,15},
                new float[]{X+100,Y-16+100*SLOPE,15}));
        var tail = new SelectedMeasureOrigins.RegisteredPitch(track,
                List.of(new SelectedMeasureOrigins.StaffSpan(X-100,X-halfWidth),
                        new SelectedMeasureOrigins.StaffSpan(X+halfWidth,X+100)));
        var type = Class.forName(OmrScoreInterpreter.class.getName()+"$Component");
        var make = type.getDeclaredConstructors()[0];
        make.setAccessible(true);
        var head = make.newInstance(236,X-10,X+10,Y-8,Y+8,(float)X,(float)Y);
        var top = make.newInstance(236,X-10,X+10,Y-32,Y-16,(float)X,Y-24f);
        if (local != 0) {
            var staff = new OmrScoreInterpreter.Staff(18, 78, 15);
            staff.pitchTrack = StaffPitchTrack.fromVerifiedSamples(List.of(
                    new float[]{X-24,local-24*SLOPE,15}, new float[]{X+24,local+24*SLOPE,15}));
            var frame = new SelectedMeasureOrigins.PhysicalMember(new Object(),null,15,0,W-1,0,track);
            frame.measuredTail = tail;
            frame.resolvedRegions.put(new MeasureRegion(.25f,.75f,.1f,.65f),true);
            staff.measuredTailFrame = frame;
            var select = OmrScoreInterpreter.class.getDeclaredMethod("measuredTailHead",
                    List.class,staff.getClass(),type,List.class,byte[].class,byte[].class,int.class,int.class);
            select.setAccessible(true);
            var assignment = select.invoke(null,List.of(staff),staff,head,List.of(top,head),page(5,true,true),source,W,H);
            if (assignment == null) return null;
            var phase = assignment.getClass().getDeclaredMethod("phase");
            phase.setAccessible(true);
            return (float[]) phase.invoke(assignment);
        }
        var method = OmrScoreInterpreter.class.getDeclaredMethod("measuredGapDyad",
                tail.getClass(),type,List.class,byte[].class,byte[].class,int.class,int.class);
        method.setAccessible(true);
        return (float[]) method.invoke(null,tail,head,partner ? List.of(top,head) : List.of(head),
                page(5,true,true),source,W,H);
    }

    @Test public void retainsAnInclinedFirstLedgerOnlyWithTheWholeColumn() throws Exception {
        var original = page(5,true,true);
        assertArrayEquals(new float[]{128,16},recover(original,48,true),1f);
        assertNull(recover(original,62,true));
        assertNull(recover(original,48,false));
        assertNull(recover(page(3,true,true),48,true));
        assertNull(recover(page(5,false,true),48,true));
        assertNull(recover(page(5,true,false),48,true));
    }

    @Test public void alreadyAssignedLedgerNeedsAgreementWithTheLocalFrame() throws Exception {
        assertArrayEquals(new float[]{128,16},recover(page(5,true,true),48,true,128),1f);
        assertNull(recover(page(5,true,true),48,true,112));
        assertNull(recover(page(5,false,true),48,true,128));
    }
}
