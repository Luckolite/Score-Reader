// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** A complete whole-rest plate cannot be a literal four-beat rest in a shorter silent bar. */
final class WholeRestMeterContext {
    static ScorePageInterpretation apply(
            ScorePageInterpretation s,
            byte[] gray,
            int w,
            int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        return apply(s, gray, w, h, staffs, List.of(), List.of());
    }

    static ScorePageInterpretation apply(
            ScorePageInterpretation s,
            byte[] gray,
            int w,
            int h,
            List<PlayingTechniqueDetector.Staff> staffs,
            List<ScoreMeterChange> headerMeters,
            List<MeterChangeDetector.Crop> headers) {
        if (s == null || s.rests().isEmpty() || s.meterChanges().isEmpty()) return s;
        // Later tablature/annotation stages may change the selected meter. Such a change
        // invalidates OCR header evidence rather than silently reusing its geometry.
        var acceptedHeaders =
                headers.stream()
                        .filter(
                                c -> {
                                    int mi =
                                            MeterChangeDetector.followingMeasure(
                                                    c, w, h, s.measures());
                                    var source =
                                            headerMeters.stream()
                                                    .filter(m -> m.measureIndex() == mi)
                                                    .distinct()
                                                    .toList();
                                    var current =
                                            s.meterChanges().stream()
                                                    .filter(m -> m.measureIndex() == mi)
                                                    .distinct()
                                                    .toList();
                                    return source.size() == 1
                                            && current.size() == 1
                                            && source.get(0).equals(current.get(0));
                                })
                        .toList();
        var corrected = withoutHeaderQuarterRests(s, w, h, acceptedHeaders);
        return qualifyWholeRests(corrected, gray, w, h, staffs, acceptedHeaders);
    }

    private static ScorePageInterpretation qualifyWholeRests(
            ScorePageInterpretation s, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs, List<MeterChangeDetector.Crop> acceptedHeaders) {
        var headerBars = new HashSet<Integer>();
        for (var c : acceptedHeaders)
            headerBars.add(MeterChangeDetector.followingMeasure(c, w, h, s.measures()));
        Set<Integer> shortBars = new HashSet<>();
        for (int mi = 0; mi < s.measures().size(); mi++) {
            int latest = -1;
            ScoreMeterChange selected = null;
            boolean conflict = false;
            for (var meter : s.meterChanges()) {
                if (meter.measureIndex() < 0 || meter.measureIndex() > mi) continue;
                if (meter.measureIndex() > latest) {
                    latest = meter.measureIndex();
                    selected = meter;
                    conflict = false;
                } else if (meter.measureIndex() == latest && !meter.equals(selected))
                    conflict = true;
            }
            if (conflict
                    || selected == null
                    || selected.numerator() <= 0
                    || selected.denominator() <= 0) continue;
            double span = selected.numerator() * 4d / selected.denominator();
            if (span > 0 && span < 4) shortBars.add(mi);
        }
        if (shortBars.isEmpty() && acceptedHeaders.isEmpty()) return s;
        var restStaffs =
                staffs.stream()
                        .map(
                                st ->
                                        new SixteenthRestDetector.Staff(
                                                st.top(),
                                                st.bottom(),
                                                st.gap(),
                                                st.index(),
                                                st.count()))
                        .toList();
        var decisions =
                WholeRestClassifier.detect(
                        gray,
                        w,
                        h,
                        s.measures(),
                        restStaffs,
                        s.notes(),
                        s.rests(),
                        shortBars,
                        acceptedHeaders);
        var rests = new ArrayList<>(s.rests());
        var openingRests = acceptedHeaders.stream()
                .map(header -> WholeRestClassifier.openingHeaderRest(s, gray, w, h, header))
                .filter(Objects::nonNull).distinct().toList();
        if (openingRests.size() == 1) rests.add(0, openingRests.get(0));
        for (var d : decisions) {
            var found = d.event();
            if (!found.isFullMeasure()
                    || (!shortBars.contains(found.measureIndex())
                            && !headerBars.contains(found.measureIndex()))
                    || s.notes().stream()
                            .anyMatch(
                                    n ->
                                            n.measureIndex() == found.measureIndex()
                                                    && n.staffIndex() == found.staffIndex()
                                                    && n.staffCount() == found.staffCount()))
                continue;
            int at = -1;
            for (int i = 0; i < rests.size(); i++) {
                var old = rests.get(i);
                if (old.isFullMeasure()
                        || old.durationBeats() != 4
                        || old.measureIndex() != found.measureIndex()
                        || old.staffIndex() != found.staffIndex()
                        || old.staffCount() != found.staffCount()) continue;
                if (Math.abs(old.positionInMeasure() - found.positionInMeasure()) > .025f
                        || Math.abs(old.pageY() - found.pageY())
                                > Math.max(.001f, Math.max(old.pageHeight(), found.pageHeight())))
                    continue;
                if (at >= 0) {
                    at = -2;
                    break;
                }
                at = i;
            }
            if (at >= 0) {
                var old = rests.get(at);
                rests.set(
                        at,
                        ScoreRestEvent.fullMeasure(
                                old.measureIndex(),
                                old.positionInMeasure(),
                                old.pageY(),
                                old.pageHeight(),
                                old.staffIndex(),
                                old.staffCount()));
            }
        }
        if (staffs.size() >= 3 && staffs.size() <= 8 && rests.size() <= 512 && s.notes().size() <= 2048) {
            for (int i = 0; i < rests.size(); i++) {
                var r = rests.get(i);
                int mi = r.measureIndex(), staff = r.staffIndex();
                if (r.isFullMeasure() || r.durationBeats() != 4 || !shortBars.contains(mi)
                        || r.staffCount() != staffs.size() || staff < 0 || staff >= staffs.size()
                        || mi == 0 && s.openingPickup() || s.measures().get(mi).cadenceQuarterBeats() != 0
                        || s.clockContextSource().ownsRest(i, mi)
                        || decisions.stream().anyMatch(d -> d.event().measureIndex() == mi && d.event().staffIndex() == staff)
                        || rests.stream().filter(v -> v.measureIndex() == mi && v.staffIndex() == staff).count() != 1
                        || s.notes().stream().anyMatch(n -> n.measureIndex() == mi && n.staffIndex() == staff)) continue;
                if (localPlate(gray, w, h, s.measures().get(mi), staffs.get(staff), r))
                    rests.set(i, ScoreRestEvent.fullMeasure(mi, r.positionInMeasure(), r.pageY(),
                            r.pageHeight(), staff, r.staffCount()));
            }
        }
        if (rests.equals(s.rests())) return s;
        return new ScorePageInterpretation(
                        s.measures(),
                        s.notes(),
                        s.firstMeasureNumber(),
                        s.keyChanges(),
                        s.tempoChanges(),
                        s.meterChanges(),
                        List.copyOf(rests),
                        s.techniqueChanges(),
                        s.dynamicChanges(),
                        s.playbackDirections(),
                        s.expressiveEvents(),
                        s.slurSource(),
                        s.openingPickup(),
                        s.tremoloSource()).withBeamSource(s.beamSource())
                .carryMultiRestGroupsFrom(s);
    }

    private static ScorePageInterpretation withoutHeaderQuarterRests(
            ScorePageInterpretation score, int width, int height,
            List<MeterChangeDetector.Crop> headers) {
        if (headers.isEmpty()) return score;
        var rejected = new HashSet<ScoreRestEvent>();
        for (var rest : score.rests()) {
            if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != 1) continue;
            var bar = score.measures().get(rest.measureIndex());
            float x = (bar.left() + rest.positionInMeasure() * (bar.right() - bar.left())) * width;
            float y = rest.pageY() * height;
            float half = rest.pageHeight() * height * .5f;
            for (var header : headers) {
                if (x >= header.left() && x <= header.right()
                        && y - half >= header.top() - 1 && y + half <= header.bottom() + 1
                        && MeterChangeDetector.followingMeasure(
                                header, width, height, score.measures()) == rest.measureIndex()) {
                    rejected.add(rest);
                    break;
                }
            }
        }
        if (rejected.isEmpty()) return score;

        var notes = new ArrayList<>(score.notes());
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (note.leadingRestBeats() == 0) continue;
            double removed = 0, total = 0;
            for (var rest : score.rests()) {
                if (rest.measureIndex() != note.measureIndex()
                        || rest.staffIndex() != note.staffIndex() || rest.staffCount() != note.staffCount()
                        || rest.positionInMeasure() >= note.positionInMeasure() || rest.isFullMeasure()) continue;
                total += rest.durationBeats();
                if (rejected.contains(rest)) removed += rest.durationBeats();
            }
            if (removed > 0 && Math.abs(note.leadingRestBeats() - total) < .001)
                notes.set(i, note.withLeadingRest((float)(total - removed)));
        }
        var retained = score.rests().stream().filter(rest -> !rejected.contains(rest)).toList();
        return score.withRests(retained).withNotes(notes,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList());
    }
    // A page-wide line detector may skip a curved row. Recheck only a centered,
    // already detected whole glyph in a short, otherwise silent ensemble part.
    static boolean localPlate(byte[] g, int w, int h, MeasureRegion bar,
            PlayingTechniqueDetector.Staff staff, ScoreRestEvent rest) {
        if (staff == null) return false;
        float gap = staff.gap();
        if (g == null || w <= 0 || h <= 0 || g.length != (long)w*h
                || !(gap >= 10 && gap <= 26) || staff.index() != rest.staffIndex()
                || staff.count() != rest.staffCount() || Math.abs(rest.positionInMeasure()-.5f) > .035f
                || !(rest.pageHeight()*h >= .36f*gap && rest.pageHeight()*h <= .66f*gap)) return false;
        int x = Math.round(w*(bar.left()+rest.positionInMeasure()*(bar.right()-bar.left())));
        int y = Math.round(h*rest.pageY()), radius = Math.round(3.25f*gap);
        if (x-radius < 0 || x+radius >= w || x-radius < bar.left()*w || x+radius > bar.right()*w
                || y-2*gap < 0 || y+4*gap >= h || Math.abs(y-staff.top()-1.4f*gap) > .4f*gap) return false;
        int depth = Math.round(rest.pageHeight()*h);
        int first = Math.round(rest.pageY()*h-(depth-1)*.5f), last = first+depth-1;
        // Scan all five local rules. The rectangle must hang from the second
        // rule with a clear gap below, excluding halves resting on the third.
        for (int i = -1; i <= 3; i++) {
            int center = Math.round(first-1 + i*gap);
            int best = 0;
            int edge = i == 0 ? 0 : Math.round(gap*.18f);
            for (int row = center-edge; row <= center+edge; row++) {
                int hits = 0;
                for (int u = x-radius; u <= x+radius; u++)
                    if ((g[row*w+u]&255) < 170) hits++;
                best = Math.max(best, hits);
            }
            if (best < .80f*(2*radius+1)) return false;
        }
        int core = Math.round(.48f*gap), side = Math.round(.84f*gap);
        for (int row = first; row <= last+1; row++) {
            if (row <= last)
                for (int u = x-core; u <= x+core; u++) if ((g[row*w+u]&255) >= 170) return false;
            // Reject detached dots, adjacent strokes and thick rules.
            if (row == first) continue; // The upper edge can share the antialiased rule fringe.
            for (int dx = side; dx <= radius; dx++)
                if ((g[row*w+x+dx]&255) < 225 || (g[row*w+x-dx]&255) < 225) return false;
        }
        for (int dx = -radius; dx <= radius; dx++)
            if ((g[(last+2)*w+x+dx]&255) < 225 || (g[(first-1-Math.round(.33f*gap))*w+x+dx]&255) < 225)
                return false;
        return true;
    }


}
