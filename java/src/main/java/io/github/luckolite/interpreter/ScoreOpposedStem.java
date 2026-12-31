// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/** One timed attack carries a printed upper flag opposite a lower beam. */
public final class ScoreOpposedStem {
    private static final String SOURCE = "printed-opposed-stem";
    private static final String QUALIFIER = "opposed-stem";
    private static final PrintedNoteOwner OWNERS = new PrintedNoteOwner(
            ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION, "opposed-stem-note-v1",
            SOURCE, QUALIFIER, "Opposed stem");

    private ScoreOpposedStem() {}

    public static ScoreExpressiveEvent mark(ScoreNoteEvent note, float visualX) {
        String target = OWNERS.target(note);
        if (target == null) throw new IllegalArgumentException("Pitched note required");
        var evidence = new ScoreExpressiveEvent.Evidence(
                SOURCE, 0, visualX, note.staffIndex(), note.staffCount(), "flag");
        return new ScoreExpressiveEvent(
                SOURCE + ":" + target, ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION,
                Optional.empty(), Optional.empty(), ScoreExpressiveEvent.Scope.UNRESOLVED,
                note.staffIndex(), note.staffCount(), Optional.of(target),
                ScoreExpressiveEvent.Strength.UNSPECIFIED, QUALIFIER, List.of(evidence));
    }

    public static boolean isMark(ScoreExpressiveEvent mark) {
        return mark.kind() == ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION
                && QUALIFIER.equals(mark.qualifierText())
                && mark.evidence().size() == 1
                && SOURCE.equals(mark.evidence().get(0).sourceId())
                && "flag".equals(mark.evidence().get(0).printedText())
                && OWNERS.targetMeasure(mark.targetEventId().orElse(null)).isPresent();
    }

    static OptionalInt targetMeasure(ScoreExpressiveEvent mark) {
        return isMark(mark) ? OWNERS.targetMeasure(mark.targetEventId().orElseThrow()) : OptionalInt.empty();
    }

    static String offsetTarget(String target, int measures) {
        return OWNERS.offsetTarget(target, measures);
    }

    public static int owner(ScoreExpressiveEvent mark, List<ScoreNoteEvent> notes) {
        return isMark(mark) ? OWNERS.owner(mark, notes) : -1;
    }

    public static Optional<ScoreAnchor> resolveFinalAttack(
            ScoreExpressiveEvent mark, List<ScoreNoteEvent> notes, int ownerIndex,
            long tick, long[] measureStarts, int divisions) {
        return isMark(mark)
                ? OWNERS.resolveFinalAttack(mark, notes, ownerIndex, tick, measureStarts, divisions)
                : Optional.empty();
    }

    static ScorePageInterpretation capture(ScorePageInterpretation score, byte[] prepared, byte[] raw,
            int width, int height) {
        if (raw == null || prepared == null || raw == prepared || raw.length != prepared.length
                || raw.length != (long) width * height || score.notes().size() > 4096
                || score.beamSource().groups().isEmpty()) return score;
        var notes = score.notes();
        var events = new java.util.ArrayList<>(score.expressiveEvents());
        for (var run : score.beamSource().resolve().groups()) {
            if (run.columns().size() != 3 || run.bridgeMask(0) != 1 || run.bridgeMask(1) != 1
                    || !run.source().hooks().isEmpty() || run.source().tupletMark() != null) continue;
            var head = topOfDownBeam(run, notes);
            if (head == null || head.measureIndex() < 0 || head.measureIndex() >= score.measures().size()) continue;
            var bar = score.measures().get(head.measureIndex());
            float gap = (bar.bottom() - bar.top()) * height / 8.2f;
            float span = (bar.right() - bar.left()) * width;
            int x = Math.round(bar.left() * width + head.positionInMeasure() * span);
            int y = Math.round(head.pageY() * height);
            if (!(gap >= 9 && gap <= 48 && span > gap * 4 && x > 2 * gap && x < width - 2 * gap
                    && y > 4 * gap && y < height - 2 * gap)) continue;
            if (!flag(prepared, width, x, y, gap) || !flag(raw, width, x, y, gap)) continue;
            // An independently voiced head next to this column can own the flag instead.
            boolean separate = false;
            for (int i = 0; i < notes.size(); i++) {
                var note = notes.get(i);
                if (note.measureIndex() == head.measureIndex()
                        && Math.abs(note.positionInMeasure() - head.positionInMeasure()) * span < 1.25f * gap
                        && !run.columns().get(0).owners().contains(i)) {
                    separate = true;
                    break;
                }
            }
            if (!separate) {
                var event = mark(head, x / (float) width);
                if (!events.contains(event)) events.add(event);
            }
        }
        return events.size() == score.expressiveEvents().size() ? score : score.withExpressiveEvents(events);
    }

    private static ScoreNoteEvent topOfDownBeam(ScoreBeamSource.ResolvedGroup run, List<ScoreNoteEvent> notes) {
        ScoreNoteEvent top = null;
        for (int i = 0; i < run.columns().size(); i++) {
            var column = run.columns().get(i);
            if (!column.usable() || column.source().members().size() != column.owners().size()) return null;
            for (int owner : column.owners()) {
                if (owner < 0 || owner >= notes.size()) return null;
                var n = notes.get(owner);
                if (n.staffCount() != 1 || n.staffIndex() != 0 || n.crossStaffBeam()
                        || n.stemDirection() != -1 && (i != 0 || n.stemDirection() != 0)
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || n.beamCount() != 1
                        || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.harmonicSemitones() != 0
                        || n.openStringTouch() != null || top != null && n.measureIndex() != top.measureIndex())
                    return null;
                if (i == 0 && (top == null || n.pageY() < top.pageY())) top = n;
            }
        }
        return top;
    }

    // Both shafts must reach the same head. The outer return and white interior
    // distinguish a single flag from a rail, a long shaft or a neighboring head.
    private static boolean flag(byte[] ink, int w, int x, int y, float gap) {
        boolean up = false, down = false;
        for (int i = 0; i < 4; i++) {
            float dx = .45f + i * .08f;
            up |= line(ink, w, x, y, gap, dx, -.4f, dx, -2.6f) >= 11;
            down |= line(ink, w, x, y, gap, -dx, .35f, -dx, 1.65f) >= 11;
        }
        return up && down && line(ink, w, x, y, gap, .72f, -2.45f, 1.35f, -1.26f) >= 10
                && line(ink, w, x, y, gap, 1.32f, -1.3f, 1.3f, -.3f) >= 10
                && line(ink, w, x, y, gap, .95f, -1.25f, .95f, -.53f) <= 5
                && line(ink, w, x, y, gap, 1.8f, -2.4f, 1.8f, -.45f) <= 5
                && line(ink, w, x, y, gap, .55f, -3.25f, .55f, -3.85f) <= 4;
    }

    private static int line(byte[] ink, int w, int x, int y, float gap, float ax, float ay, float bx, float by) {
        int count = 0;
        for (int i = 0; i <= 12; i++) {
            int p = (y + Math.round(gap * (ay + (by - ay) * i / 12))) * w
                    + x + Math.round(gap * (ax + (bx - ax) * i / 12));
            if ((ink[p] & 255) < 197 || (ink[p - 1] & 255) < 197 || (ink[p + 1] & 255) < 197) count++;
        }
        return count;
    }
}
