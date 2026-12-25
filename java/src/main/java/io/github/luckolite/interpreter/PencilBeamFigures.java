// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Faint descending shafts under a rising beam can survive only as isolated dark heads.
 * Read each column independently and require the same written rhythm in a second bar. */
final class PencilBeamFigures {
    private PencilBeamFigures() {}

    private record Box(int l, int t, int r, int b) {
        int x() { return (l + r) / 2; }
        int width() { return r - l; }
        int y() { return t + Math.min(b - t, r - l) / 2; }
    }
    private record Figure(Box rest, List<Box> attacks, int step) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] ink, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs, int page) {
        var src = score.clockContextSource();
        if (page < 0 || !score.multiRestGroups().isEmpty() || score.measures().size() > 48 || ink == null || staffs == null || staffs.size() != 1 || staffs.get(0).count() != 1
                || score.measures().size() < 2 || score.notes().size() < 3 || !score.rests().isEmpty()
                || src.noteCount() != score.notes().size() || !src.voiceGroups().isEmpty()
                || !score.beamSource().groups().isEmpty() || !score.beamSource().detachedColumns().isEmpty()
                || score.notes().stream().anyMatch(n -> n.staffStep() < 7 || n.staffCount() != 1
                    || n.stemDirection() > 0 || n.articulations() != 0 || n.leadingRestBeats() != 0
                    || n.followingRestBeats() != 0 || n.crossStaffBeam() || n.tiedFromPrevious()
                    || n.augmentationDots() != 0 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.tupletDivisor() != 1 || n.boundaryTies() != 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED))
            return score;
        int clef = score.notes().get(0).clefBottomDiatonic();
        float g = staffs.get(0).gap(), top = staffs.get(0).top();
        if (g < 9 || h > 20 * g || score.notes().stream().anyMatch(n -> n.clefBottomDiatonic() != clef)) return score;
        int next = score.beamSource().noteOrigins().stream().flatMap(Optional::stream)
                .filter(a -> a.pageIndex() == page).mapToInt(ScoreBeamSource.Anchor::noteIndex).max().orElse(-1) + 1;
        if ((long) next + 3L * score.measures().size() >= ScoreBeamSource.MAX_NOTES) return score;
        var notes = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        var groups = new ArrayList<ScoreBeamSource.Group>();
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        var rests = new ArrayList<ScoreRestEvent>();
        int cursor = 0, witnessed = 0;
        for (int m = 0; m < score.measures().size(); m++) {
            var bar = score.measures().get(m);
            float left = bar.left() * w, span = (bar.right() - bar.left()) * w;
            var fig = read(ink, w, h, Math.round(left), Math.round(left + span), top, g);
            if (fig == null) continue;
            var cols = new ArrayList<ScoreBeamSource.Column>();
            int prior = cursor;
            for (int i = 0; i < 3; i++) {
                var box = fig.attacks.get(i);
                int step = fig.step + (i == 1 ? 1 : 0);
                var n = new ScoreNoteEvent(m, (box.x() - left) / span, step, 0, 1, box.y() / (float) h,
                        false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY).withClef(clef);
                int owner = -1;
                if (cursor < score.notes().size()) {
                    var old = score.notes().get(cursor);
                    if (old.measureIndex() == m && Math.abs(old.positionInMeasure() - n.positionInMeasure()) * span < .7f * g) {
                        if (src.ownsNote(cursor) || Math.abs(old.staffStep() - step) > 1) return score;
                        n = old.withStaffStep(step);
                        owner = cursor++;
                    }
                }
                var prev = score.beamSource().noteOrigins();
                var anchor = owner >= 0 && owner < prev.size() && prev.get(owner).isPresent()
                        ? prev.get(owner).get() : new ScoreBeamSource.Anchor(page, next++);
                origins.add(Optional.of(anchor));
                if (i < 2) cols.add(new ScoreBeamSource.Column(List.of(anchor)));
                n = n.withBeamAndStem(i < 2 ? 1 : 0, -1, i < 2 ? 0 : 1);
                notes.add(i == 0 ? n.withLeadingRest(1) : n);
                owners.add(owner);
            }
            if (cursor - prior >= 2) witnessed++;
            groups.add(new ScoreBeamSource.Group("rising-pair-" + page + "-" + m, cols, List.of(1), List.of()));
            rests.add(new ScoreRestEvent(m, (fig.rest.l - left) / span, (fig.rest.y() + .8f * g) / h,
                    1.8f * g / h, 0, 1, 1));
        }
        if (witnessed < 2 || cursor != score.notes().size()) return score;
        return score.withNotes(notes, owners).withRests(rests)
                .withBeamSource(new ScoreBeamSource(groups, List.of(), origins))
                .withClockContextSource(src.afterNoteInsertions(owners).withRestCount(rests.size()));
    }

    private static Figure read(byte[] ink, int w, int h, int l, int r, float top, float g) {
        if (r - l < 12 * g || r - l > 38 * g || l < 0 || r > w) return null;
        var boxes = new ArrayList<Box>();
        new PrintedInkComponents().scan(ink, w, l, Math.max(0, Math.round(top - 4 * g)), r,
                Math.min(h, Math.round(top + 4 * g)), 134, (x,y,u,v,count) -> {
                    if (count >= .19f * g * g && v-y >= .28f * g && u-x >= .5f * g)
                        boxes.add(new Box(x,y,u,v));
                    return boxes.size() < 10;
                });
        Box beam = null;
        for (var b : boxes) if (b.width() > 3 * g && b.width() < 7 * g && b.b - b.t > .7f * g) {
            if (beam != null) return null;
            beam = b;
        }
        if (beam == null || !rising(ink,w,beam,g)) return null;
        Box rest = null, first = null, high = null, last = null, ledger = null;
        for (var b : boxes) {
            if (b == beam) continue;
            if (b.width() > 2.6f*g) return null;
            if (b.r < beam.l - 2*g) {
                if (b.width() > 1.2f*g && Math.abs(b.y() - top - g) < g) {
                    if (rest != null) return null;
                    rest = b;
                }
            } else if (Math.abs(b.x() - beam.l) < .95f*g && b.y() < beam.b - 1.3f*g) {
                if (first != null) return null;
                first = b;
            } else if (Math.abs(b.x() - beam.r) < 1.1f*g && b.y() < beam.t - 1.05f*g) {
                if (b.width() > 1.4f*g) {
                    if (ledger != null) return null;
                    ledger = b;
                } else {
                    if (high != null) return null;
                    high = b;
                }
            } else if (b.x() - beam.r > 2*g && b.x() - beam.r < 7*g) {
                if (last != null) return null;
                last = b;
            } else return null;
        }
        if (rest == null || first == null || high == null || last == null || !restHook(ink,w,h,rest,g)) return null;
        boolean above = ledger != null;
        if (above != (first.width() > 1.4f*g) || above != (last.width() > 1.4f*g)
                || above && Math.abs(ledger.y() - first.y()) > .4f*g
                || Math.abs(first.y() - last.y()) > .48f*g
                || first.y() - high.y() < .4f*g || first.y() - high.y() > 1.2f*g
                || Math.abs(first.y() - top + (above ? g : 0)) > 1.1f*g
                || !topRule(ink,w,h,first,g,above) || !topRule(ink,w,h,last,g,above)
                || !shaft(ink,w,h,first,beam.b-1,g) || !shaft(ink,w,h,high,beam.t+2,g)
                || !shaft(ink,w,h,last,last.y()+Math.round(1.65f*g),g)) return null;
        return new Figure(rest,List.of(first,high,last),above ? 10 : 8);
    }

    // The first and last heads touch the top rule or its first ledger.
    // Confirm the rule on both sides of the mark, with blank paper above.
    private static boolean topRule(byte[] ink, int w, int h, Box b, float g, boolean ledger) {
        int x = b.x(), pad = Math.round(2.1f * g);
        int middle = Math.round(b.y() + (ledger ? g : 0)), radius = Math.round(.34f * g);
        if (x < pad || x + pad >= w || middle - radius - Math.round(g) < 0 || middle + radius >= h) return false;
        int strongest = 0, above = 0;
        for (int y = middle - radius; y <= middle + radius; y++) {
            int rule = 0, upper = 0;
            for (int j = x - pad; j <= x + pad; j++) {
                if ((ink[y * w + j] & 255) < 183) rule++;
                if ((ink[(y - Math.round(g)) * w + j] & 255) < 183) upper++;
            }
            strongest = Math.max(strongest, rule);
            above = Math.max(above, upper);
        }
        return strongest > 1.35f * pad && above < 1.28f * pad;
    }

    private static boolean shaft(byte[] ink, int w, int h, Box b, int end, float g) {
        int x = b.width() > 1.4f*g ? b.x() : b.r-1;
        int pad = Math.round(.21f*g), start = b.y();
        if (end >= h || end - start < g || x-pad < 0 || x+pad >= w) return false;
        int count = 0;
        for (int y=start; y<end; y++)
            for (int j=x-pad; j<=x+pad; j++)
                if ((ink[y*w+j]&255) < 198) { count++; break; }
        return count >= .86f*(end-start);
    }

    private static boolean restHook(byte[] ink, int w, int h, Box b, float g) {
        int end = b.y()+Math.round(1.8f*g), pad = Math.round(.35f*g);
        if (end >= h || b.l < 1.2f*g || b.l+pad >= w) return false;
        int stem = 0, hook = 0;
        for (int y=b.y(); y<=end; y++) {
            for (int x=b.l-pad; x<=b.l+pad; x++)
                if ((ink[y*w+x]&255)<202) { stem++; break; }
            if (y>b.y()+.8f*g)
                for (int x=b.l-Math.round(1.1f*g); x<b.l-pad; x++)
                    if ((ink[y*w+x]&255)<164) { hook++; break; }
        }
        return stem > 1.15f*g && hook > .2f*g;
    }

    private static boolean rising(byte[] ink, int w, Box b, float g) {
        int good = 0;
        for (int x=b.l; x<b.r; x++) {
            float center = b.b-1 - (float)(x-b.l)*(b.b-b.t)/b.width();
            int count=0;
            for (int y=b.t; y<b.b; y++)
                if (Math.abs(y-center)<.46f*g && (ink[y*w+x]&255)<135) count++;
            if (count>=.14f*g && count<=.66f*g) good++;
        }
        return good > .79f*b.width();
    }

    // A leading rest, a continuous primary beam and a bare closing shaft fix
    // these three attacks even when the inherited meter is unavailable.
    static void place(ScorePageInterpretation score,
            java.util.Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (!score.meterChanges().isEmpty() || score.openingPickup()
                || score.beamSource().groups().size() < 2 || score.notes().size() != 3 * score.rests().size()
                || score.rests().size() != score.beamSource().groups().size()) return;
        var groups = score.beamSource().resolve().groups();
        if (groups.size() != score.rests().size()) return;
        int previous = -1;
        for (int i = 0; i < groups.size(); i++) {
            var group = groups.get(i);
            var rest = score.rests().get(i);
            if (rest.measureIndex() <= previous || rest.staffCount() != 1 || rest.durationBeats() != 1
                    || group.columns().size() != 2 || group.bridgeMask(0) != 1
                    || !group.engravingHooks().isEmpty()) return;
            previous = rest.measureIndex();
            float x = rest.positionInMeasure();
            for (int k = 0; k < 3; k++) {
                int index = 3*i+k;
                var n = score.notes().get(index);
                if (n.measureIndex() != previous || n.staffCount() != 1 || n.tupletDivisor() != 1
                        || n.stemDirection() != -1 || n.leadingRestBeats() != (k == 0 ? 1 : 0)
                        || n.followingRestBeats() != 0 || n.positionInMeasure() <= x || n.augmentationDots() != 0
                        || ScoreNoteTiming.grace(n) || n.beamCount() != (k < 2 ? 1 : 0)
                        || (k == 2 && n.unbeamedDurationBeats() != 1)
                        || k < 2 && (!group.columns().get(k).usable()
                        || !group.columns().get(k).owners().equals(List.of(index)))) return;
                x = n.positionInMeasure();
            }
        }
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            out.putIfAbsent(n, new GrandStaffPulseClock.Placement(1 + (i % 3) * .5,
                    ScoreNoteTiming.writtenDurationBeats(n), 4));
        }
    }
}
