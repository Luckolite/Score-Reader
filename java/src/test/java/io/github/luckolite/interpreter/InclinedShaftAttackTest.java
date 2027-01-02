// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public final class InclinedShaftAttackTest {
    private static final int W = 200, H = 176;
    private final byte[] ink = new byte[W*H], labels = new byte[W*H];
    private final List<Object> notes = new ArrayList<>();
    private final Object low, high;
    private final ScoreNoteEvent first, second;

    public InclinedShaftAttackTest() throws Exception {
        Arrays.fill(ink, (byte)238);
        for (int y=38; y<=126; y++) {
            int x = 110-Math.round(.125f*(y-94));
            for (int i=x-1; i<=x+1; i++) {
                ink[y*W+i] = 15;
                labels[y*W+i] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
        }
        low = IncomingTieGridScenes.make("Component",242,85,107,118,134,96f,126f);
        high = IncomingTieGridScenes.make("Component",242,89,111,86,102,100f,94f);
        first = new ScoreNoteEvent(0,.30f,-3,0,1,126f/H,false,0).withBeamAndStem(2,0,0);
        second = new ScoreNoteEvent(0,.32f,1,0,1,94f/H,false,0).withBeamAndStem(2,0,0);
    }

    private float onset(ScoreNoteEvent lower, ScoreNoteEvent upper, byte[] raw, boolean separate) throws Exception {
        notes.clear();
        notes.add(IncomingTieGridScenes.make("DetectedNote",lower,low,11f));
        notes.add(IncomingTieGridScenes.make("DetectedNote",upper,high,11f));
        var method = StemAttachmentEvidence.class.getDeclaredMethod("alignInclinedShafts",
                List.class,Map.class,byte[].class,byte[].class,byte[].class,int.class,int.class);
        method.setAccessible(true);
        method.invoke(null,notes,separate ? Map.of(low,high) : null,labels,ink,raw,W,H);
        var accessor = notes.get(0).getClass().getDeclaredMethod("event");
        accessor.setAccessible(true);
        var event = (ScoreNoteEvent)accessor.invoke(notes.get(0));
        assertEquals(lower.withPositionInMeasure(event.positionInMeasure()),event);
        assertEquals(upper,accessor.invoke(notes.get(1)));
        return event.positionInMeasure();
    }

    @Test public void anchorsOnTheSharedShaftWithoutChangingRhythmOrTies() throws Exception {
        assertEquals(.32f,onset(first,second,ink.clone(),false),0);
        var a = first.withBeamAndStem(0,1,1).withArticulations(NoteOrnament.withTremolo(0,2));
        var b = second.withBeamAndStem(0,1,1).withArticulations(NoteOrnament.withTremolo(0,2));
        assertEquals(.32f,onset(a.withIncomingTie(ScoreNoteEvent.ACCIDENTAL_FROM_KEY),b,ink.clone(),false),0);
    }

    @Test public void nearbyNotesAloneDoNotProveAChord() throws Exception {
        var broken = ink.clone();
        Arrays.fill(broken,104*W,116*W,(byte)238);
        assertEquals(.30f,onset(first,second,broken,false),0);
        assertEquals(.30f,onset(first,second,ink,true),0);
        assertEquals(.30f,onset(first,second,ink.clone(),true),0);
        assertEquals(.30f,onset(first,second.withStemDirection(-1),ink.clone(),false),0);
        assertEquals(.30f,onset(first,second.withBeamCount(1),ink.clone(),false),0);
        for (int y=127; y<=162; y++) labels[y*W+87] = OmrMeasurePostProcessor.STEM_OR_REST;
        assertEquals(.30f,onset(first,second,ink.clone(),false),0);
    }
}
