// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/** One timed attack carries two visibly separate heads sharing a shaft. */
public final class ScoreSharedUnison {
    private static final String SOURCE = "printed-shared-unison";
    private static final String QUALIFIER = "shared-unison";
    private static final PrintedNoteOwner OWNERS = new PrintedNoteOwner(
            ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION, "shared-unison-note-v1",
            SOURCE, QUALIFIER, "Shared unison");

    private ScoreSharedUnison() {}

    public static ScoreExpressiveEvent mark(ScoreNoteEvent note, float visualX) {
        String target = OWNERS.target(note);
        if (target == null) throw new IllegalArgumentException("Pitched note required");
        var evidence = new ScoreExpressiveEvent.Evidence(
                SOURCE, 0, visualX, note.staffIndex(), note.staffCount(), "unison");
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
                && "unison".equals(mark.evidence().get(0).printedText())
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

    static ScorePageInterpretation capture(ScorePageInterpretation score, byte[] gray, byte[] source,
            int width, int height) {
        if (gray == null || source == null || source == gray || source.length != gray.length
                || gray.length != (long) width * height || score.notes().size() > 4096) return score;
        var columns = new java.util.LinkedHashMap<Integer, java.util.ArrayList<ScoreExpressiveEvent>>();
        var notes = score.notes();
        int candidateCount = 0;
        for (var n : notes) {
            if (n.staffCount() != 1 || n.staffIndex() != 0 || n.stemDirection() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || n.articulations() != 0
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.harmonicSemitones() != 0
                    || n.openStringTouch() != null || n.beamCount() < 1 || n.beamCount() > 2
                    || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()) continue;
            var bar = score.measures().get(n.measureIndex());
            float gap = (bar.bottom() - bar.top()) * height / 8.2f;
            float span = (bar.right() - bar.left()) * width;
            float x = bar.left() * width + n.positionInMeasure() * span, y = n.pageY() * height;
            if (!(gap >= 9 && gap <= 48 && span > gap * 4 && x > 1.6f * gap && x < width - 1.6f * gap
                    && y > 2 * gap && y < height - 2.1f * gap)) continue;
            if (!heads(gray, width, x, y, gap) || !heads(source, width, x, y, gap)) continue;
            if (++candidateCount > 128) return score;
            boolean unique = true;
            for (var other : notes) {
                if (other != n && other.measureIndex() == n.measureIndex()
                        && Math.abs(other.positionInMeasure() - n.positionInMeasure()) * span < 1.4f * gap) {
                    unique = false;
                    break;
                }
            }
            if (unique) columns.computeIfAbsent(n.measureIndex(), k -> new java.util.ArrayList<>()).add(mark(n, x / width));
        }
        if (columns.isEmpty()) return score;
        var events = new java.util.ArrayList<>(score.expressiveEvents());
        for (var group : columns.values()) if (group.size() >= 2)
            for (var event : group) if (!events.contains(event)) events.add(event);
        return events.size() == score.expressiveEvents().size() ? score : score.withExpressiveEvents(events);
    }

    private static boolean heads(byte[] ink, int width, float x, float y, float gap) {
        int cx = Math.round(x), cy = Math.round(y);
        int near = Math.round(.25f * gap), far = Math.round(.95f * gap), half = Math.round(.28f * gap);
        for (int sign : new int[] {-1, 1}) {
            int center = cy * width + cx + sign * Math.round(.60f * gap);
            int depth = Math.round(.35f * gap) * width;
            if ((ink[center - depth] & 255) >= 170 || (ink[center + depth] & 255) >= 170) return false;
            int dark = 0, outside = 0;
            for (int row = cy - half; row <= cy + half; row++) {
                int start = row * width + cx;
                for (int dx = near; dx <= far; dx++) if ((ink[start + sign * dx] & 255) < 170) dark++;
                if ((ink[start + sign * Math.round(1.45f * gap)] & 255) < 170) outside++;
            }
            if (dark < .80f * (far - near + 1) * (2 * half + 1) || outside > half + 1) return false;
        }
        int best = 0, up = 0, length = Math.round(gap);
        for (int dx = -Math.round(.18f * gap); dx <= Math.round(.18f * gap); dx++) {
            int down = 0, opposite = 0;
            for (int j = 0; j < length; j++) {
                int dy = Math.round(.7f * gap) + j;
                if ((ink[(cy + dy) * width + cx + dx] & 255) < 180) down++;
                if ((ink[(cy - dy) * width + cx + dx] & 255) < 180) opposite++;
            }
            best = Math.max(best, down);
            up = Math.max(up, opposite);
        }
        return best >= .90f * length && up < .65f * length;
    }
}
