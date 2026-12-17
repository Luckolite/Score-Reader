// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Reads detached fingering digits under a closed dotted-note figure and its held cadence. */
final class ClosingFigureFingerings {
    private ClosingFigureFingerings() {}

    private record Box(int left, int top, int right, int bottom) {}

    static List<PrintedFingeringDigits.Mark> capture(ScorePageInterpretation score,
            byte[] raw, byte[] prepared, int width, int height) {
        if (raw == null || prepared == null || raw == prepared || raw.length != (long) width * height
                || raw.length != prepared.length || score.notes().size() > 2048) return List.of();
        var notes = score.notes();
        var result = new ArrayList<PrintedFingeringDigits.Mark>();
        for (int start = 0; start < notes.size();) {
            int bar = notes.get(start).measureIndex(), end = start + 1;
            while (end < notes.size() && notes.get(end).measureIndex() == bar) end++;
            var row = notes.subList(start, end);
            var region = score.measures().get(bar);
            float gap = (region.bottom() - region.top()) * height / 8.2f;
            if (gap >= 12 && gap <= 24) {
                if (row.size() == 1 && heldCadence(row.get(0), region))
                    read(result, start, row.get(0), region, 1, raw, prepared, width, height, gap);
                else if (row.size() == 9 && closedDottedFigure(row)) {
                    if (row.get(0).stemDirection() < 0)
                        read(result, start + 2, row.get(2), region, 1, raw, prepared, width, height, gap);
                    read(result, start + 7, row.get(7), region, 3, raw, prepared, width, height, gap);
                }
            }
            start = end;
        }
        return List.copyOf(result);
    }

    private static boolean heldCadence(ScoreNoteEvent note, MeasureRegion region) {
        return owner(note) && note.stemDirection() == -1 && note.beamCount() == 0
                && note.unbeamedDurationBeats() == 2 && note.augmentationDots() == 1
                && note.staffStep() > 5 && note.staffStep() < 10
                && note.positionInMeasure() > .16f && note.positionInMeasure() < .48f
                && region.right() > region.left();
    }

    private static boolean closedDottedFigure(List<ScoreNoteEvent> row) {
        int step = row.get(0).staffStep(), stem = row.get(0).stemDirection();
        int[] contour = {0, 2, 4, 6, 7, 6, 4, 2, 3};
        for (int i = 0; i < contour.length; i++) {
            var n = row.get(i);
            if (!owner(n) || n.staffStep() != step + contour[i] || n.stemDirection() != stem
                    || !closingBeamCount(n, i)
                    || n.augmentationDots() != (i < 8 && i % 2 == 0 ? 1 : 0)) return false;
        }
        return stem != 0 && row.get(8).unbeamedDurationBeats() == 2;
    }

    private static boolean closingBeamCount(ScoreNoteEvent note, int slot) {
        if (slot == 8) return note.beamCount() == 0;
        if (slot % 2 == 0) return note.beamCount() == 2;
        return note.beamCount() == 3 || slot < 7 && note.beamCount() == 2;
    }

    private static boolean owner(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.staffCount() == 1 && !n.crossStaffBeam() && n.tupletDivisor() == 1
                && !n.tiedFromPrevious() && n.boundaryTies() == 0 && (n.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static void read(List<PrintedFingeringDigits.Mark> result, int owner, ScoreNoteEvent note,
            MeasureRegion region, int digit, byte[] raw, byte[] prepared, int width, int height, float gap) {
        float x = FingeringStaffRuleEvidence.fingeringHeadX(region, note, width);
        float floor = region.bottom() * height - 2.13f * gap;
        if (!bottomRule(raw, width, height, x, floor, gap) || !bottomRule(prepared, width, height, x, floor, gap)) return;
        boolean read;
        if (digit == 1) {
            var a = OpeningPortatoFingerings.glyph(raw, width, height, x, floor, gap, digit);
            read = a != null && a.equals(OpeningPortatoFingerings.glyph(prepared, width, height, x, floor, gap, digit));
        } else {
            var a = detachedThree(raw, width, height, x, floor, gap);
            read = a != null && a.equals(detachedThree(prepared, width, height, x, floor, gap));
        }
        if (read) result.add(new PrintedFingeringDigits.Mark(owner, digit, PrintedFingeringDigits.Placement.BELOW));
    }

    private static boolean bottomRule(byte[] ink, int width, int height, float x, float floor, float gap) {
        int center = Math.round(x), middle = Math.round(floor), radius = Math.round(gap * 1.52f);
        if (center < radius || center + radius >= width || middle < 5 || middle + 5 >= height) return false;
        for (int y = middle - 4; y <= middle + 4; y++) {
            int covered = 0;
            for (int xx = center - radius; xx <= center + radius; xx++)
                if ((ink[y * width + xx] & 255) < 155) covered++;
            if (covered >= radius * 1.80f) return true;
        }
        return false;
    }

    private static Box detachedThree(byte[] ink, int width, int height, float x, float floor, float gap) {
        int left = Math.round(x - .90f * gap), right = Math.round(x + .90f * gap);
        int top = Math.round(floor + .16f * gap), bottom = Math.round(floor + 3.3f * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return null;
        Box found = null;
        for (var c : RawNumeralComponents.captureLongWindow(ink, width, height, left, top, right, bottom, 155).components()) {
            int w = c.right - c.left + 1, h = c.bottom - c.top + 1;
            if (c.left <= left || c.right >= right || c.top - floor < .17f * gap || c.top - floor > 1.20f * gap
                    || w < .68f * gap || w > 1.04f * gap || h < 1.05f * gap || h > 1.42f * gap
                    || Math.abs((c.left + c.right) * .5f - x) > .34f * gap || c.size() < w * h * .48f) continue;
            var fit = JoinedDigitTemplates.inspect(ink, width, height, new BitSet(), c.left, c.top, c.right, c.bottom, () -> {});
            if (fit == null || fit.scores()[3] < .665f || fit.best() - fit.scores()[3] > .085f
                    || fit.scores()[3] < fit.scores()[2] + .08f
                    || !FingeringThreeInk.opening(ink, width, null, c.left, c.top, w, h, .55f, .86f)
                    || fit.best() != fit.scores()[3]
                        && !FingeringThreeInk.opening(ink, width, null, c.left, c.top, w, h, .16f, .45f)) continue;
            if (found != null) return null;
            found = new Box(c.left, c.top, c.right, c.bottom);
        }
        return found;
    }
}
