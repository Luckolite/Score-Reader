// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class BracedCrossStaffBeamSourceTest {
    private static final int WIDTH = 240, HEIGHT = 360;
    private static final List<CrossStaffBeamDetector.Head> HEADS = List.of(
            new CrossStaffBeamDetector.Head(120,260,10), new CrossStaffBeamDetector.Head(160,202,10));
    private static final List<MeasureRegion> MEASURES = List.of(new MeasureRegion(.1f,.9f,.12f,.75f));
    private static final List<Float> EDGES = List.of(.1f,.9f,.12f,.75f);
    private static final List<MixedStaffBrace.SystemPair> BRACE = List.of(
            new MixedStaffBrace.SystemPair(0,1,3,EDGES,EDGES));

    @Test public void admitsOnlyRegisteredPianoOwners() {
        var source = pixels(true);
        var prepared = source.clone();
        require(CrossStaffBeamDetector.connected(source,WIDTH,HEIGHT,120,260,160,202,10), "literal ink");
        var lower = note(2,3,1,.3f);
        var upper = note(1,3,-1,.4f);
        var notes = List.of(lower,upper);
        var owners = CrossStaffBeamDetector.bracedOpposedPairs(notes,HEADS,source,prepared,WIDTH,HEIGHT,MEASURES,BRACE);
        require(owners.equals(List.of(new CrossStaffBeamDetector.OpposedPair(0,1))), "proved lower staff owners");
        require(CrossStaffBeamDetector.bracedOpposedPairs(notes,HEADS,source,prepared,WIDTH,HEIGHT,MEASURES,List.of()).isEmpty(),
                "unnamed independent trio");
        require(CrossStaffBeamDetector.bracedOpposedPairs(notes,HEADS,source,prepared,WIDTH,HEIGHT,
                List.of(new MeasureRegion(.11f,.9f,.12f,.75f)),BRACE).isEmpty(), "stale brace");
        require(CrossStaffBeamDetector.bracedOpposedPairs(List.of(lower,note(0,3,-1,.4f)),
                HEADS,source,prepared,WIDTH,HEIGHT,MEASURES,BRACE).isEmpty(), "vocal endpoint");
        require(CrossStaffBeamDetector.bracedOpposedPairs(notes,HEADS,pixels(false),prepared,WIDTH,HEIGHT,MEASURES,BRACE).isEmpty(),
                "prepared-only ink");
        require(CrossStaffBeamDetector.bracedOpposedPairs(notes,HEADS,source,pixels(false),WIDTH,HEIGHT,MEASURES,BRACE).isEmpty(),
                "original/prepared disagreement");
        require(CrossStaffBeamDetector.bracedOpposedPairs(List.of(lower,upper,upper),
                List.of(HEADS.get(0),HEADS.get(1),HEADS.get(1)),source,prepared,WIDTH,HEIGHT,MEASURES,BRACE).isEmpty(),
                "ambiguous opposing stem");
        require(CrossStaffBeamDetector.markOpposed(List.of(note(1,2,1,.3f),note(0,2,-1,.4f)),
                HEADS,source,WIDTH,HEIGHT).stream().filter(ScoreNoteEvent::crossStaffBeam).count()==2, "legacy pair");
        var beam = ScoreBeamSource.capture(2,2,List.of(),List.of());
        var attached = BracedCrossStaffBeamSource.append(beam,owners,notes);
        require(attached.groups().size()==1 && attached.resolve().groups().get(0).bridgeMask(0)==1,
                "physical endpoints and primary beam");
        var reordered = attached.edited(List.of(1,0)).resolve().groups().get(0);
        require(reordered.columns().get(0).owners().equals(List.of(1))
                && reordered.columns().get(1).owners().equals(List.of(0)), "owner-preserving reorder");
        require(attached.edited(List.of(1,1)).resolve().groups().get(0).bridgeMask(0)==0, "lost or duplicated owner");
        require(BracedCrossStaffBeamSource.append(attached,owners,notes)==attached, "existing groups preserved");
        require(BracedCrossStaffBeamSource.append(beam.edited(List.of(0,0)),owners,notes).groups().isEmpty(),
                "duplicate anchors cannot be claimed");

        var physical = List.of(new PlayingTechniqueDetector.Staff(170,210,10,1,3),
                new PlayingTechniqueDetector.Staff(225,265,10,2,3));
        var registered = new ScorePageInterpretation(MEASURES,List.of(
                    new ScoreNoteEvent(0,.5f,0,2,3,260f/HEIGHT,false,0,1).withStemDirection(1),
                    new ScoreNoteEvent(0,((160f/WIDTH)-.1f)/.8f,0,1,3,202f/HEIGHT,false,0,1)
                            .withStemDirection(-1)),1).withBeamSource(beam);
        var recovered = BracedCrossStaffBeamSource.recover(registered,BRACE,physical,source,prepared,WIDTH,HEIGHT);
        require(recovered.beamSource().groups().size()==1 && recovered.notes().equals(registered.notes()),
                "registered note centers retain group and preserve notes");
        require(BracedCrossStaffBeamSource.recover(registered,BRACE,List.of(physical.get(0),physical.get(0),physical.get(1)),
                source,prepared,WIDTH,HEIGHT)==registered, "ambiguous physical staff origin");
    }

    private static ScoreNoteEvent note(int staff,int count,int stem,float x) {
        return new ScoreNoteEvent(0,x,0,staff,count,.45f,false,0,1).withStemDirection(stem);
    }

    private static byte[] pixels(boolean bridge) {
        var ink = new byte[WIDTH*HEIGHT];
        Arrays.fill(ink,(byte)255);
        for (int y=230;y<=260;y++) ink[y*WIDTH+126]=0;
        for (int y=202;y<=230;y++) ink[y*WIDTH+154]=0;
        if (bridge) for (int x=126;x<=154;x++) for (int dy=-2;dy<=2;dy++) ink[(230+dy)*WIDTH+x]=0;
        return ink;
    }

    private static void require(boolean pass, String name) {
        if (!pass) throw new AssertionError(name);
    }
}
