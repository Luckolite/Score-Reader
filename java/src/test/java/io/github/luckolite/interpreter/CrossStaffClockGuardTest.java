// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

public class CrossStaffClockGuardTest {
    private static ScoreNoteEvent note(float x, int hand, int stem, int beams) {
        return new ScoreNoteEvent(0, x, 3, hand, 2, hand == 0 ? .3f : .7f, false, 0,
                beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0).withStemDirection(stem);
    }

    private static ScorePageInterpretation bar(List<ScoreNoteEvent> notes, int beats) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(.05f, .95f, .1f, .9f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, beats, 4)));
    }

    @Test public void excessiveLeadingRestCannotPushAnAlignedEighthAcrossTheBarline() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 4; i++) {
            float x = .31f + i * .195f;
            notes.add(note(x, 1, 1, 1));
            if (i > 0) notes.add(note(x + .002f, 0, -1, 1).withLeadingRest(i == 1 ? 1.5f : 0));
        }
        var page = bar(notes, 2);
        try (var session = ScoreNoteTiming.beginTimingSession(page)) {
            for (int i = 0; i < page.notes().size(); i++) {
                var n = page.notes().get(i);
                assertEquals(((i + 1) / 2) * .5, ScoreNoteTiming.beatInMeasure(n, page.notes(), 2), 1e-5);
                assertEquals(.5, ScoreNoteTiming.resolvedWrittenDurationBeats(n, page.notes(), 2), 1e-5);
            }
        }
    }

    @Test public void isolatedOppositeStemDoesNotDisplaceACompleteEighthVoice() {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(note(.025f, 0, 1, 1));
        for (int i = 0; i < 8; i++) notes.add(note(.09f + i * .117f, 0, -1, 1));
        var page = bar(notes, 4);
        try (var session = ScoreNoteTiming.beginTimingSession(page)) {
            for (int i = 0; i < 8; i++)
                assertEquals(.5 * i, ScoreNoteTiming.beatInMeasure(
                        page.notes().get(i + 1), page.notes(), 4), 1e-5);
        }
    }

    private static ScorePageInterpretation threeAgainstTwo(int groups, float offset) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var beams = new ArrayList<ScoreBeamSource.Group>();
        notes.add(note(.04f, 0, -1, 0));
        for (int i = 0; i < 9; i++) notes.add(note(.22f + i * .09f, 0, i < 6 ? -1 : 1, 1));
        for (int i = 0; i < 8; i++) {
            float x = i < 2 ? .04f + i * .09f : .22f + (i - 2) * .135f;
            notes.add(note(i == 4 ? x + offset : x, 1, -1, 1));
        }
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        for (int i = 0; i < notes.size(); i++) origins.add(Optional.of(new ScoreBeamSource.Anchor(0, i)));
        for (int i = 0; i < groups; i++) {
            var columns = new ArrayList<ScoreBeamSource.Column>();
            for (int k = 0; k < 3; k++)
                columns.add(new ScoreBeamSource.Column(List.of(origins.get(1 + 3 * i + k).get())));
            beams.add(new ScoreBeamSource.Group("beam" + i, columns, List.of(1, 1), List.of()));
        }
        return bar(notes, 4).withBeamSource(new ScoreBeamSource(beams, List.of(), origins));
    }

    @Test public void stemChangeAloneCannotSplitOneRunOrProveTriplets() {
        for (var page : List.of(threeAgainstTwo(0, 0), threeAgainstTwo(2, 0), threeAgainstTwo(3, .05f)))
            assertTrue(GrandStaffPulseClock.resolve(page).isEmpty());
    }

    @Test public void repeatedBeamedThreesAlignWithEveryAccompanimentPulse() {
        var saved = threeAgainstTwo(3, 0);
        var restored = RepeatedBeamedTriplets.restoreClosedBassTriplets(saved, null,
                new byte[6400], new byte[6400], new byte[6400], 80, 80);
        for (int i = 0; i < restored.notes().size(); i++)
            assertEquals(i >= 1 && i <= 9 ? 3 : 1, restored.notes().get(i).tupletDivisor());
        for (var group : restored.beamSource().groups())
            assertEquals(ScoreBeamSource.TupletMark.UNNUMBERED, group.tupletMark());
        assertTiming(saved);
        assertTiming(restored);
    }

    private static void assertTiming(ScorePageInterpretation page) {
        try (var session = ScoreNoteTiming.beginTimingSession(page)) {
            for (int i = 0; i < page.notes().size(); i++) {
                var n = page.notes().get(i);
                double beat = i == 0 ? 0 : i < 10 ? 1 + (i - 1) / 3.0 : (i - 10) * .5;
                double length = i == 0 ? 1 : i < 10 ? 1.0 / 3 : .5;
                assertEquals(beat, ScoreNoteTiming.beatInMeasure(n, page.notes(), 4), 1e-5);
                assertEquals(length, ScoreNoteTiming.resolvedWrittenDurationBeats(n, page.notes(), 4), 1e-5);
            }
        }
    }

    private static List<ScoreNoteEvent> ensemblePulse(float[] positions, int part) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < positions.length; i++)
            notes.add(new ScoreNoteEvent(0,positions[i],i,part,3,.25f*(part+1),false,0,
                    part == 0 && (i == 1 || i == 2) || part == 1 && i >= positions.length-2 ? 2 : 1));
        return notes;
    }

    @Test public void nearbySixteenthCannotSplitTheEighthPairInAnotherPart() {
        var notes = ensemblePulse(new float[]{.04f,.10f,.17f,.26f,.36f,.55f,.65f,.76f,.86f},0);
        var middle = ensemblePulse(new float[]{.08f,.16f,.25f,.35f,.56f,.73f,.82f,.90f},1);
        notes.addAll(middle);
        notes.addAll(ensemblePulse(new float[]{.08f,.24f,.33f},2));
        var target = middle.get(1);
        try (var session = ScoreNoteTiming.beginTimingSession()) {
            assertEquals(.75,ScoreNoteTiming.candidateCrossStaffOnset(target,notes,4,.5),.0001);
            assertEquals(.5,ScoreNoteTiming.beatInMeasure(target,notes,4),.0001);
            assertEquals(1,ScoreNoteTiming.beatInMeasure(middle.get(2),notes,4),.0001);
        }
    }

    @Test public void earlierVoteCannotOccupyThePreviousIndependentEighth() {
        var notes = ensemblePulse(new float[]{.04f,.10f,.17f,.26f,.36f,.55f,.65f,.76f,.86f},0);
        var middle = ensemblePulse(new float[]{.18f,.28f,.58f,.76f,.84f,.91f},1);
        notes.add(new ScoreNoteEvent(0,.04f,3,1,3,.5f,false,1,1));
        notes.addAll(middle);
        notes.addAll(ensemblePulse(new float[]{.08f,.24f,.33f},2));
        try (var session = ScoreNoteTiming.beginTimingSession()) {
            assertEquals(.75,ScoreNoteTiming.beatInMeasure(middle.get(0),notes,4),.0001);
            assertEquals(1,ScoreNoteTiming.candidateCrossStaffOnset(middle.get(1),notes,4,1.25),.0001);
            assertEquals(1.25,ScoreNoteTiming.beatInMeasure(middle.get(1),notes,4),.0001);
        }
    }

    private static List<ScoreNoteEvent> ensemble(ScoreNoteEvent longNote,ScoreNoteEvent next) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i=0;i<8;i++) {
            var x=.11f+.125f*i;
            notes.add(new ScoreNoteEvent(0,x,5,0,3,.2f,false).withBeamAndStem(1,-1,0));
        }
        notes.add(longNote);
        notes.add(next);
        notes.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        return notes;
    }

    @Test public void aCompleteSustainedPairCannotOverlapForAnAdjacentSubdivision() {
        var first=new ScoreNoteEvent(0,.235f,4,1,3,.4f,false).withBeamAndStem(0,-1,2);
        var last=new ScoreNoteEvent(0,.61f,6,1,3,.38f,false).withBeamAndStem(0,-1,2);
        var lane=ensemble(first,last);
        assertEquals(.5,ScoreNoteTiming.candidateCrossStaffOnset(first,lane,4,0),1e-6);
        assertEquals(0,ScoreCrossStaffAttackClock.alignedCrossStaffOnset(first,lane,4,0),1e-6);
        assertEquals(2,ScoreCrossStaffAttackClock.alignedCrossStaffOnset(last,lane,4,2),1e-6);
    }

    @Test public void aStaggeredEntranceAndAnExplicitCrossStaffBeamKeepTheirOwnEvidence() {
        var first=new ScoreNoteEvent(0,.235f,4,1,3,.4f,false).withBeamAndStem(0,-1,2);
        var last=new ScoreNoteEvent(0,.61f,6,1,3,.38f,false).withBeamAndStem(0,-1,2);
        for (var linked:List.of(first.withCrossStaffBeam(),first.withStemDirection(1),first.withBoundaryTies(1))) {
            var lane=ensemble(linked,last);
            assertEquals(.5,ScoreCrossStaffAttackClock.alignedCrossStaffOnset(linked,lane,4,0),1e-6);
        }
        var delayed=first.withLeadingRest(.5f);
        var closing=last.withBeamDotsAndStem(0,1,-1,1);
        var staggered=ensemble(delayed,closing);
        assertEquals(.5,ScoreNoteTiming.beatInMeasure(delayed,staggered,4),1e-6);
        assertEquals(2.5,ScoreNoteTiming.beatInMeasure(closing,staggered,4),1e-6);
    }
}
