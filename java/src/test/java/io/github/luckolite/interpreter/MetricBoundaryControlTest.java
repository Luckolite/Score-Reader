// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class MetricBoundaryControlTest {
    static final int W = 600, H = 300;

    static ScoreNoteEvent note(int measure, float position, int staff) {
        return new ScoreNoteEvent(
                measure, position, 0, staff, 1, 164f / H, false, 0, 0, 0, 1, 1, 0);
    }

    static ScorePageInterpretation run(
            float left, float right, List<ScoreNoteEvent> notes, boolean rails) {
        return run(
                left,
                right,
                notes,
                rails,
                List.of(
                        new MeasureRegion(20f / W, 300f / W, .25f, .65f),
                        new MeasureRegion(300f / W, 580f / W, .25f, .65f)));
    }

    static ScorePageInterpretation run(
            float left,
            float right,
            List<ScoreNoteEvent> notes,
            boolean rails,
            List<MeasureRegion> measures) {
        return detect(notes, rails, measures, List.of(equation("quarter = dotted quarter", left, right)));
    }

    private static PlayingTechniqueDetector.Word equation(String text, float left, float right) {
        return new PlayingTechniqueDetector.Word(text, left / W, 45f / H, right / W, 80f / H);
    }

    private static ScorePageInterpretation detect(
            List<ScoreNoteEvent> notes, boolean rails, List<MeasureRegion> measures,
            List<PlayingTechniqueDetector.Word> words) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        if (rails)
            for (int y = 100; y <= 164; y += 16) for (int x = 20; x < 580; x++) gray[y * W + x] = 0;
        var page =
                new ScorePageInterpretation(
                        measures, notes, 0, List.of(), List.of(), List.of(), List.of(), List.of(),
                        List.of());
        return ScoreExpressionDetector.apply(
                page,
                words,
                List.of(new PlayingTechniqueDetector.Staff(100, 164, 16, 0, 1)),
                gray,
                W,
                H);
    }

    @Test
    public void boundaryUsesFirstNoteOfFollowingBar() {
        var n = List.of(note(0, .95f, 0), note(1, .12f, 0), note(1, .4f, 0));
        var p = run(270, 340, n, true);
        assertEquals(1, p.expressiveEvents().size());
        assertEquals(
                List.of(1), ScoreExpressionDetector.targetIndices(p, p.expressiveEvents().get(0)));
        assertEquals(n, p.notes());
    }

    @Test
    public void missingFollowingAttackNeverFallsBackToPreviousBar() {
        assertTrue(run(270, 340, List.of(note(0, .95f, 0)), true).expressiveEvents().isEmpty());
    }

    @Test
    public void remoteFollowingAttackIsNotEvidence() {
        assertTrue(
                run(270, 340, List.of(note(0, .95f, 0), note(1, .8f, 0)), true)
                        .expressiveEvents()
                        .isEmpty());
    }

    @Test
    public void anotherStaffCannotOwnFollowingAttack() {
        assertTrue(
                run(270, 340, List.of(note(0, .95f, 0), note(1, .12f, 1)), true)
                        .expressiveEvents()
                        .isEmpty());
    }

    @Test
    public void midBarKeepsLeftHandAttack() {
        var p = run(100, 180, List.of(note(0, 80f / 280, 0), note(0, 160f / 280, 0)), true);
        assertEquals(1, p.expressiveEvents().size());
        assertEquals(
                List.of(0), ScoreExpressionDetector.targetIndices(p, p.expressiveEvents().get(0)));
    }

    @Test
    public void absentRailsDoNotAuthorizeEquation() {
        assertTrue(
                run(270, 340, List.of(note(0, .95f, 0), note(1, .12f, 0)), false)
                        .expressiveEvents()
                        .isEmpty());
    }

    @Test
    public void severalBoundariesDoNotChooseAnArbitraryBar() {
        assertTrue(
                run(
                                270,
                                340,
                                List.of(note(0, .95f, 0), note(1, .12f, 0), note(2, .12f, 0)),
                                true,
                                List.of(
                                        new MeasureRegion(20f / W, 300f / W, .25f, .65f),
                                        new MeasureRegion(300f / W, 320f / W, .25f, .65f),
                                        new MeasureRegion(320f / W, 580f / W, .25f, .65f)))
                        .expressiveEvents()
                        .isEmpty());
    }

    @Test
    public void sameInkCannotSelectAPulseByInputOrder() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < 2; m++)
            for (float x : new float[] {.12f, .35f, .55f, .95f}) notes.add(note(m, x, 0));
        var measures = List.of(new MeasureRegion(20f / W, 300f / W, .25f, .65f),
                new MeasureRegion(300f / W, 580f / W, .25f, .65f));
        var pulse = equation("♩ = ♩.", 270, 340);
        var rival = equation("♩. = ♩", 271, 341);
        var same = equation("quarter = dotted quarter", 271, 341);
        for (var words : List.of(List.of(pulse, rival), List.of(rival, pulse), List.of(pulse, same))) {
            var page = ScoreExpressionDetector.resolve(detect(notes, true, measures, words), 4);
            var events = page.expressiveEvents();
            boolean disputed = words.contains(rival);
            assertEquals(disputed ? 2 : 1, events.size());
            for (var e : events)
                assertEquals(disputed ? ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION
                        : ScoreExpressiveEvent.Kind.METRIC_MODULATION, e.kind());
            var result = ScoreExpressivePerformance.resolve(120, new ScoreMeterMap(4, List.of()), 2,
                    List.of(), events, List.of(), Map.of(), ScoreExpressivePerformance.Policy.preview());
            assertEquals(disputed ? 4 : 2 + 2 / 1.5, result.timeline().activeSecondsAtBeat(8), 1e-8);
        }
    }
}
