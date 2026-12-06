// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

/** Reads the printed below-staff digits in a rising and falling dotted-note figure. */
final class OpeningPortatoFingerings {
    private OpeningPortatoFingerings() {}

    static List<PrintedFingeringDigits.Mark> capture(ScorePageInterpretation score,
            byte[] raw, byte[] prepared, int width, int height) {
        if (raw == null || prepared == null || raw == prepared || raw.length != (long) width * height
                || raw.length != prepared.length) return List.of();
        var heads = PrintedSlurContext.geometryHeads(score.notes(), score.measures(), width, height);
        var byBar = new java.util.LinkedHashMap<Integer, List<PrintedSlurOwners.GeometryHead>>();
        for (var head : heads)
            byBar.computeIfAbsent(score.notes().get(head.owner()).measureIndex(), unused -> new ArrayList<>()).add(head);
        var marks = new ArrayList<PrintedFingeringDigits.Mark>();
        for (var entry : byBar.entrySet()) {
            var line = entry.getValue();
            var region = score.measures().get(entry.getKey());
            float gap = (region.bottom() - region.top()) * height / 8.2f;
            if (gap < 11 || gap > 24 || !risingAndFalling(score.notes(), line, gap)) continue;
            float floor = region.bottom() * height - 2.13f * gap;
            var a = StaffPitchTrack.forPrintedSlurs(raw, width, height, floor - 4 * gap, floor, gap);
            var b = StaffPitchTrack.forPrintedSlurs(prepared, width, height, floor - 4 * gap, floor, gap);
            if (a == null || b == null) continue;

            // At least two of the three opening digits must be legible. Read each owner separately
            // so a missing or damaged digit cannot be supplied by the figure's shape.
            var opening = new ArrayList<PrintedFingeringDigits.Mark>();
            for (int index : new int[] {0, 2, 4})
                retain(opening, line.get(index), 1, raw, prepared, width, height, a, b);
            if (opening.size() < 2) continue;
            marks.addAll(opening);
            retain(marks, line.get(10), 3, raw, prepared, width, height, a, b);
            retain(marks, line.get(13), 2, raw, prepared, width, height, a, b);
        }
        return List.copyOf(marks);
    }

    private static boolean risingAndFalling(List<ScoreNoteEvent> notes,
            List<PrintedSlurOwners.GeometryHead> heads, float gap) {
        if (heads.size() != 14) return false;
        int base = notes.get(heads.get(0).owner()).staffStep();
        for (int i = 0; i < heads.size(); i++) {
            var head = heads.get(i);
            var note = notes.get(head.owner());
            int step = base + (i <= 7 ? i : 14 - i);
            boolean eighth = i == 0 || i == 7;
            boolean dotted = !eighth && (i < 7 ? i % 2 == 1 : i % 2 == 0);
            float distance = i == 0 ? 2 * gap : head.x() - heads.get(i - 1).x();
            if (head.grace() || head.staffCount() != 1 || note.staffStep() != step
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || note.tiedFromPrevious() || note.boundaryTies() != 0 || note.crossStaffBeam()
                    || note.tupletDivisor() != 1 || distance < 1.45f * gap || distance > 4.15f * gap
                    || note.augmentationDots() != (dotted ? 1 : 0) || note.beamCount() != (eighth ? 1 : dotted ? 2 : 3))
                return false;
        }
        return true;
    }

    private record Box(int left, int top, int right, int bottom) {}

    private static void retain(List<PrintedFingeringDigits.Mark> marks, PrintedSlurOwners.GeometryHead head,
            int digit, byte[] raw, byte[] prepared, int width, int height, StaffPitchTrack a, StaffPitchTrack b) {
        if (!a.verifiedAt(head.x()) || !b.verifiedAt(head.x())) return;
        var localA = a.at(head.x());
        var localB = b.at(head.x());
        var rawShape = glyph(raw, width, height, head.x(), localA[0], localA[1], digit);
        if (rawShape != null && rawShape.equals(glyph(prepared, width, height, head.x(), localB[0], localB[1], digit)))
            marks.add(new PrintedFingeringDigits.Mark(head.owner(), digit, PrintedFingeringDigits.Placement.BELOW));
    }

    private static Box glyph(byte[] ink, int width, int height, float x, float floor, float gap, int digit) {
        int left = Math.round(x - .85f * gap), right = Math.round(x + .85f * gap);
        int top = Math.round(floor - .70f * gap), bottom = Math.round(floor + 4f * gap);
        int flank = Math.round(.45f * gap);
        if (left < flank || right + flank >= width || top < 2 || bottom + 2 >= height) return null;
        int stride = right - left + 1, rows = bottom - top + 1;
        byte[] crop = new byte[stride * rows];
        var masked = new BitSet(crop.length);
        for (int y = top; y <= bottom; y++) {
            int offset = (y - top) * stride;
            System.arraycopy(ink, y * width + left, crop, offset, stride);
            if (Math.abs(y - floor) > gap * .28f) continue;
            int before = 0, after = 0;
            for (int k = 1; k <= flank; k++) {
                if ((ink[y * width + left - k] & 255) < 165) before++;
                if ((ink[y * width + right + k] & 255) < 165) after++;
            }
            if (before >= .80f * flank && after >= .80f * flank) masked.set(offset, offset + stride);
        }
        if (digit == 3) {
            var span = FingeringStaffRuleEvidence.staffRuleThree(ink, width, height, left, top, right,
                    Math.round(floor + 1.35f * gap), x, floor + .35f * gap, gap);
            if (span == null || masked.isEmpty()) return null;
            int low = Math.round(x - .50f * gap) - left, high = Math.round(x + .50f * gap) - left;
            int y0 = span[0] - top, y1 = span[1] - top;
            var fit = JoinedDigitTemplates.inspect(crop, stride, rows, masked, low, y0, high, y1, () -> {});
            if (fit == null || fit.scores()[3] < .65f || fit.scores()[3] < fit.best() - .025f
                    || !FingeringThreeInk.opening(crop, stride, masked, low, y0, high - low + 1, y1 - y0 + 1, .56f, .87f))
                return null;
            return new Box(left + low, span[0], left + high, span[1]);
        }
        for (int at = masked.nextSetBit(0); at >= 0; at = masked.nextSetBit(at + stride))
            Arrays.fill(crop, at, at + stride, (byte)255);
        Box found = null;
        for (var c : RawNumeralComponents.capture(crop, stride, rows, 0, 0, stride - 1, rows - 1,
                165, () -> {}, () -> {}).components()) {
            int w = c.right - c.left + 1, h = c.bottom - c.top + 1;
            float rise = top + c.top - floor;
            if (c.left < 1 || c.right >= stride - 1 || c.top < 1 || c.bottom >= rows - 1
                    || h < .96f * gap || h > 1.49f * gap || w < .42f * gap || w > (digit == 1 ? .84f : 1.08f) * gap
                    || Math.abs(left + (c.left + c.right) * .5f - x) > .34f * gap
                    || rise < 0 || rise > (digit == 1 ? 2.65f : 1.15f) * gap
                    || c.size() < w * h * .38f) continue;
            var fit = JoinedDigitTemplates.inspect(crop, stride, rows, new BitSet(),
                    c.left, c.top, c.right, c.bottom, () -> {});
            if (fit == null || fit.scores()[digit] != fit.best()
                    || fit.best() < (digit == 1 ? .55f : .60f)
                    || fit.best() - fit.runner() < (digit == 1 ? .055f : .03f)
                    || digit == 1 && !oneStem(crop, stride, c)) continue;
            if (found != null) return null;
            found = new Box(left + c.left, top + c.top, left + c.right, top + c.bottom);
        }
        return found;
    }

    private static boolean oneStem(byte[] crop, int stride, RawNumeralComponents.Component digit) {
        int h = digit.bottom - digit.top + 1, w = digit.right - digit.left + 1;
        int stemRows = 0, footRows = 0;
        for (int y = digit.top + Math.round(.40f * h); y <= digit.bottom; y++) {
            int ink = 0;
            for (int x = digit.left; x <= digit.right; x++)
                if ((crop[y * stride + x] & 255) < 145) ink++;
            if (y < digit.top + .68f * h && ink >= .25f * w && ink <= .69f * w) stemRows++;
            if (y >= digit.top + .76f * h && ink >= .63f * w) footRows++;
        }
        return stemRows >= 3 && footRows >= 2;
    }
}
