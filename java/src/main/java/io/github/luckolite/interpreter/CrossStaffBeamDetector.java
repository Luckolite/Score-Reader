package io.github.luckolite.interpreter;

/** Proves an inter-staff beam from raw ink and both attached stems, not x spacing. */
final class CrossStaffBeamDetector {
    private CrossStaffBeamDetector() {}

    record Head(float x, float y, float gap) { }

    /** Physical beam ownership is independent of rests printed in another voice. */
    static java.util.List<ScoreNoteEvent> mark(java.util.List<ScoreNoteEvent> notes,
            java.util.List<Head> heads, byte[] gray, int width, int height) {
        return mark(notes, heads, gray, width, height, new java.util.BitSet());
    }

    /** Proven local beams do not block the physical adjacency search for another voice. */
    static java.util.List<ScoreNoteEvent> mark(java.util.List<ScoreNoteEvent> notes,
            java.util.List<Head> heads, byte[] gray, int width, int height, java.util.BitSet locallyBeamed) {
        if (notes.size() != heads.size()) throw new IllegalArgumentException("Head/event mismatch");
        var result = new java.util.ArrayList<>(notes);
        for (int i = 1; i < notes.size(); i++) {
            if (locallyBeamed.get(i)) continue;
            int prior = i - 1;
            while (prior >= 0 && (hasProvedUnbeamedValue(notes.get(prior)) || locallyBeamed.get(prior))) prior--;
            if (prior < 0) continue;
            var a = notes.get(prior); var b = notes.get(i);
            if (a.measureIndex() != b.measureIndex() || a.staffCount() != 2 || b.staffCount() != 2
                    || a.staffIndex() == b.staffIndex() || hasProvedUnbeamedValue(b)) continue;
            var first = heads.get(prior); var second = heads.get(i);
            if (connected(gray, width, height, first.x, first.y, second.x, second.y,
                    (first.gap + second.gap) / 2)) {
                result.set(prior, result.get(prior).withCrossStaffBeam());
                result.set(i, result.get(i).withCrossStaffBeam());
            }
        }
        return markOpposed(result, heads, gray, width, height);
    }

    static ScorePageInterpretation restoreLongCrossedEighths(ScorePageInterpretation score,
            byte[] labels, byte[] gray, int width, int height) {
        var notes = score.notes();
        if (notes.size() < 14 || labels == null || gray == null
                || gray.length != (long) width * height || labels.length != gray.length) return score;
        var candidates = longCrossedCandidates(notes);
        if (candidates.isEmpty()) return score;
        var staffs = OmrScoreInterpreter.techniqueStaffs(labels, gray, width, height, score.measures());
        var heads = new java.util.ArrayList<Head>(notes.size());
        for (var note : notes) {
            var measure = score.measures().get(note.measureIndex());
            float x = (measure.left() + note.positionInMeasure() * (measure.right() - measure.left())) * width;
            float y = note.pageY() * height;
            float gap = Float.NaN, distance = Float.POSITIVE_INFINITY;
            for (var staff : staffs) {
                if (staff.index() != note.staffIndex() || staff.count() != note.staffCount()) continue;
                float delta = Math.abs((staff.top() + staff.bottom()) * .5f - y);
                if (delta < distance) {
                    distance = delta;
                    gap = staff.gap();
                }
            }
            heads.add(new Head(x, y, gap));
        }
        var revised = new java.util.ArrayList<>(notes);
        for (var candidate : candidates)
            restoreLongCrossedBar(revised, heads, candidate.moving(), candidate.sustains(), gray, width, height);
        if (revised.equals(notes)) return score;
        return score.withNotes(revised, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    /**
     * Each lower upstem owns a full three-attack beam. The separate downstem
     * at its x column must stay out of the moving voice.
     */
    static ScorePageInterpretation restoreOpposedThreeAttackGroups(
            ScorePageInterpretation score, byte[] labels, byte[] gray, int width, int height) {
        if (labels == null || gray == null || gray.length != (long) width * height
                || labels.length != gray.length) return score;
        var notes = score.notes();
        var rests = new java.util.BitSet();
        for (var rest : score.rests()) rests.set(rest.measureIndex());
        var orders = new java.util.ArrayList<java.util.List<Integer>>();
        for (int from = 0; from < notes.size(); ) {
            int to = from + 1;
            int bar = notes.get(from).measureIndex();
            while (to < notes.size() && notes.get(to).measureIndex() == bar) to++;
            if (to - from == 12 && !rests.get(bar)) {
                var indices = new java.util.ArrayList<Integer>();
                for (int i = from; i < to; i++) indices.add(i);
                indices.sort(java.util.Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
                var moving = opposedTripletOwners(notes, indices);
                if (moving != null) orders.add(moving);
            }
            from = to;
        }
        if (orders.isEmpty()) return score;
        var staffs = OmrScoreInterpreter.techniqueStaffs(labels, gray, width, height, score.measures());
        var updated = new java.util.ArrayList<>(notes);
        var beams = score.beamSource();
        for (var moving : orders) {
            var heads = moving.stream().map(i -> crossedHead(notes.get(i), score.measures(), staffs, width, height)).toList();
            boolean proved = true;
            for (int i = 0; i < heads.size(); i += 3)
                if (!opposedThreeAttackRail(gray, width, height, heads.get(i), heads.get(i + 1), heads.get(i + 2))) {
                    proved = false;
                    break;
                }
            if (!proved) continue;
            var rebuilt = ClosedArpeggioTriplets.replaceGroups(beams, moving,
                    java.util.List.of(java.util.List.of(1, 1), java.util.List.of(1, 1), java.util.List.of(1, 1)), 0);
            if (rebuilt == beams) continue;
            beams = rebuilt;
            for (int i : moving) updated.set(i, notes.get(i).withCrossStaffBeam());
        }
        return beams == score.beamSource() ? score
                : score.withBeamSource(beams).withNotes(updated, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                        .withClockContextSource(score.clockContextSource());
    }

    private static java.util.List<Integer> opposedTripletOwners(
            java.util.List<ScoreNoteEvent> notes, java.util.List<Integer> indices) {
        var moving = new java.util.ArrayList<Integer>();
        for (int i = 0; i < indices.size(); i += 4) {
            var a = notes.get(indices.get(i));
            var b = notes.get(indices.get(i + 1));
            var upper = notes.get(indices.get(i + 2));
            var last = notes.get(indices.get(i + 3));
            if (a.staffIndex() != 1 || b.staffIndex() != 1 || upper.staffIndex() != 0 || last.staffIndex() != 0
                    || a.stemDirection() != -b.stemDirection() || a.stemDirection() == 0
                    || upper.stemDirection() > 0 || last.stemDirection() != -1
                    || Math.abs(a.positionInMeasure() - b.positionInMeasure()) > .012f
                    || upper.positionInMeasure() - b.positionInMeasure() < .05f
                    || last.positionInMeasure() - upper.positionInMeasure() < .045f) return null;
            for (var member : java.util.List.of(a, b, upper, last))
                if (member.staffCount() != 2 || member.kind() != ScoreNoteEvent.Kind.PITCHED
                        || member.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || member.tupletDivisor() != 1 || member.beamCount() != 1
                        || member.unbeamedDurationBeats() != 0 || member.augmentationDots() > 1
                        || member.leadingRestBeats() != 0 || member.followingRestBeats() != 0
                        || (member.articulations() & NoteOrnament.GRACE) != 0) return null;
            int upIndex = a.stemDirection() > 0 ? i : i + 1;
            int downIndex = upIndex == i ? i + 1 : i;
            if (notes.get(indices.get(upIndex)).pageY() >= notes.get(indices.get(downIndex)).pageY()) return null;
            moving.add(indices.get(upIndex));
            moving.add(indices.get(i + 2));
            moving.add(indices.get(i + 3));
        }
        return moving;
    }

    private static Head crossedHead(ScoreNoteEvent note, java.util.List<MeasureRegion> measures,
            java.util.List<PlayingTechniqueDetector.Staff> staffs, int width, int height) {
        var measure = measures.get(note.measureIndex());
        float x = (measure.left() + (measure.right() - measure.left()) * note.positionInMeasure()) * width;
        float y = note.pageY() * height;
        var staff = staffs.stream().filter(s -> s.index() == note.staffIndex() && s.count() == note.staffCount())
                .min(java.util.Comparator.comparingDouble(s -> Math.abs((s.top() + s.bottom()) * .5f - y)));
        return new Head(x, y, staff.isEmpty() ? Float.NaN : staff.get().gap());
    }

    /** Raw single-rail proof for a lower upstem followed by two upper downstems. */
    static boolean opposedThreeAttackRail(byte[] gray, int width, int height, Head bass, Head middle, Head last) {
        float gap = (bass.gap() + middle.gap() + last.gap()) / 3;
        if (!Float.isFinite(gap + bass.x() + bass.y() + middle.x() + middle.y() + last.x() + last.y())
                || gap < 10 || gap > 30 || gray == null || gray.length != (long) width * height
                || bass.y() >= height || middle.y() < 0 || last.y() < 0) return false;
        int left = Math.round(bass.x() + .5f * gap);
        int center = Math.round(middle.x() - .5f * gap);
        int right = Math.round(last.x() - .5f * gap);
        int lowHead = Math.round(bass.y()), middleHead = Math.round(middle.y()), highHead = Math.round(last.y());
        int top = Math.max(middleHead, highHead) + Math.round(1.4f * gap);
        int bottom = lowHead - Math.round(1.4f * gap);
        if (left < 6 || right >= width - 6 || top < 6 || bottom >= height - 6
                || right - left > 7 * gap || bottom - top > 10 * gap
                || center - left < gap || right - center < gap) return false;

        int thickness = Math.max(2, Math.round(.10f * gap));
        int limit = Math.round(gap * 3.8f);
        for (int a = top; a < bottom; a++) {
            if (!endpointRail(gray, width, left + 1, a, thickness)) continue;
            for (int b = Math.max(top, a - limit); b < Math.min(bottom, a + gap); b++) {
                if (!endpointRail(gray, width, right - 3, b, thickness)
                        || !thickRail(gray, width, left, a, right, b, thickness)) continue;
                int centerY = Math.round(a + (b - a) * (center - left) / (float) (right - left));
                if (attachedShaft(gray, width, left, lowHead, a, gap)
                        && attachedShaft(gray, width, center, middleHead, centerY, gap)
                        && attachedShaft(gray, width, right, highHead, b, gap)) return true;
            }
        }
        return false;
    }

    private static boolean endpointRail(byte[] gray, int width, int x, int y, int thickness) {
        int count = 0;
        for (int dx = 0; dx < 3; dx++) if (thickCore(gray, width, x + dx, y, thickness)) count++;
        return count >= 2;
    }

    private static boolean thickCore(byte[] gray, int width, int x, int y, int thickness) {
        return (gray[y * width + x] & 255) < 175
                && (gray[(y - thickness) * width + x] & 255) < 175
                && (gray[(y + thickness) * width + x] & 255) < 175;
    }

    private static boolean thickRail(byte[] gray, int width, int left, int a, int right, int b, int thickness) {
        int misses = (int) ((right - left - 5) * .09);
        for (int x = left + 3; x < right - 2; x++) {
            int y = Math.round(a + (b - a) * (x - left) / (float) (right - left));
            if (!thickCore(gray, width, x, y, thickness)
                    && !thickCore(gray, width, x, y - 1, thickness)
                    && !thickCore(gray, width, x, y + 1, thickness)
                    && --misses < 0) return false;
        }
        return true;
    }

    private static boolean attachedShaft(byte[] gray, int width, int x, int head, int rail, float gap) {
        int direction = Integer.signum(rail - head);
        int start = head + direction * Math.round(.3f * gap);
        int length = (rail - start) * direction;
        if (length < gap) return false;
        int flank = Math.round(.16f * gap), holeLimit = Math.round(.65f * gap);
        for (int cx = x - flank; cx <= x + flank; cx++) {
            int hits = 0, hole = 0;
            for (int y = start; y != rail; y += direction) {
                int offset = y * width + cx;
                if ((gray[offset] & 255) < 175 || (gray[offset - 1] & 255) < 175
                        || (gray[offset + 1] & 255) < 175) {
                    hits++;
                    hole = 0;
                } else if (++hole > holeLimit) break;
            }
            if (hole <= holeLimit && hits >= length * .82f) return true;
        }
        return false;
    }

    private record CrossedBar(java.util.List<Integer> moving, java.util.List<Integer> sustains) {}

    /**
     * A common beam can travel above both staves. Extremely long lower shafts can
     * survive note detection while losing their attached eighth-beam value.
     */
    private static java.util.List<CrossedBar> longCrossedCandidates(java.util.List<ScoreNoteEvent> notes) {
        var bars = new java.util.ArrayList<CrossedBar>();
        for (int first = 0; first < notes.size(); ) {
            int after = first + 1;
            while (after < notes.size() && notes.get(after).measureIndex() == notes.get(first).measureIndex())
                after++;
            if (after - first == 14) {
                var moving = new java.util.ArrayList<Integer>(12);
                var sustains = new java.util.ArrayList<Integer>(2);
                int missedBeams = 0;
                for (int i = first; i < after; i++) {
                    var note = notes.get(i);
                    if (note.staffCount() == 2 && note.staffIndex() == 1 && note.beamCount() == 0
                            && note.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_WHOLE) {
                        sustains.add(i);
                    } else {
                        moving.add(i);
                        if (note.staffIndex() == 1 && note.beamCount() == 0
                                && note.unbeamedDurationBeats() == 1 && note.stemDirection() == 1)
                            missedBeams++;
                    }
                }
                if (moving.size() == 12 && sustains.size() == 2 && missedBeams == 2)
                    bars.add(new CrossedBar(moving, sustains));
            }
            first = after;
        }
        return bars;
    }

    private static void restoreLongCrossedBar(java.util.List<ScoreNoteEvent> notes,
            java.util.List<Head> heads, java.util.List<Integer> moving, java.util.List<Integer> sustains,
            byte[] gray, int width, int height) {
        moving.sort(java.util.Comparator.comparingDouble(i -> heads.get(i).x()));
        var first = heads.get(moving.get(0));
        float gap = first.gap();
        if (!Float.isFinite(gap) || gap < 10 || gap > 30
                || notes.get(moving.get(0)).positionInMeasure() > .16f
                || notes.get(moving.get(11)).positionInMeasure() < .82f) return;
        for (int owner : sustains)
            if (Math.abs(heads.get(owner).x() - first.x()) > gap * .6f) return;
        int aliases = 0;
        for (int i = 0; i < 12; i++) {
            var note = notes.get(moving.get(i));
            var head = heads.get(moving.get(i));
            boolean alias = note.beamCount() == 0 && note.unbeamedDurationBeats() == 1
                    && note.staffIndex() == 1 && i % 3 != 0;
            if (note.staffCount() != 2 || note.stemDirection() != 1
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.tupletDivisor() != 1
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || note.augmentationDots() != 0 || note.leadingRestBeats() != 0
                    || note.followingRestBeats() != 0 || note.tiedFromPrevious()
                    || (note.articulations() & NoteOrnament.GRACE) != 0
                    || !alias && note.beamCount() != 1
                    || Math.abs(head.gap() - gap) > gap * .15f
                    || !Float.isFinite(head.x() + head.y() + head.gap())) return;
            if (i > 0) {
                float distance = head.x() - heads.get(moving.get(i - 1)).x();
                if (distance < gap * 1.45f || distance > gap * 3.15f) return;
            }
            if (alias) aliases |= 1 << i;
        }
        if (Integer.bitCount(aliases) != 2) return;
        int crossed = Integer.numberOfTrailingZeros(aliases) - 1;
        if (crossed < 0 || crossed % 3 != 0 || aliases != 6 << crossed
                || notes.get(moving.get(crossed)).staffIndex() != 0) return;

        var budget = new PrintedBeamShafts.Budget(800_000);
        for (int group = 0; group < 12; group += 3) {
            if (group == crossed) continue;
            PrintedBeamShafts.Shaft last = null;
            for (int i = group; i < group + 3; i++) {
                var head = heads.get(moving.get(i));
                var shafts = PrintedBeamShafts.at(gray, width, height, head.x(), head.y(), gap, budget);
                if (shafts.size() != 1 || shafts.get(0).direction() != -1
                        || last != null && !WrappedEighthTriplets.matchesBeamRails(
                                gray, width, height, last, shafts.get(0), gap, 1)) return;
                last = shafts.get(0);
            }
        }

        Head anchor = heads.get(moving.get(crossed));
        float anchorX = registeredUpStemHead(gray, width, height, anchor, gap);
        if (!Float.isFinite(anchorX)) return;
        for (int i = crossed + 1; i <= crossed + 2; i++) {
            Head head = heads.get(moving.get(i));
            float x = registeredUpStemHead(gray, width, height, head, gap);
            if (head.y() - anchor.y() < gap * 4 || !Float.isFinite(x)
                    || !sameDirection(gray, width, height, anchorX, anchor.y(), x, head.y(), gap, true))
                return;
        }
        for (int i = crossed; i <= crossed + 2; i++) {
            int owner = moving.get(i);
            notes.set(owner, notes.get(owner).withBeamAndStem(1, 1).withCrossStaffBeam());
        }
    }

    private static float registeredUpStemHead(byte[] gray, int width, int height, Head head, float gap) {
        int top = Math.max(0, Math.round(head.y() - gap * 1.55f));
        int bottom = Math.min(height - 1, Math.round(head.y() - gap * .65f));
        int start = Math.max(1, Math.round(head.x() + gap * .32f));
        int end = Math.min(width - 2, Math.round(head.x() + gap * .75f));
        if (bottom - top < gap * .7f) return Float.NaN;
        int best = -1, support = -1;
        for (int x = start; x <= end; x++) {
            int ink = 0;
            for (int y = top; y <= bottom; y++)
                if ((gray[y * width + x] & 255) < 150) ink++;
            if (ink > support) {
                support = ink;
                best = x;
            }
        }
        return support < (bottom - top + 1) * .80f ? Float.NaN : best - .6f * gap;
    }

    /** In a piano ending both hands can finish entirely on the treble staff.
     * Look for repeated opposing eighth pairs below a dotted sixteenth and
     * thirty-second, with a common closing quarter. Keep all owners atomic. */
    static boolean restoreRepeatedOpposedChords(java.util.List<ScoreNoteEvent> notes,
            java.util.List<Head> heads, java.util.List<Integer> bar,
            byte[] gray, byte[] raw, int width, int height) {
        if (bar.size() < 19 || (bar.size() - 3) % 8 != 0 || raw == null || raw == gray
                || raw.length != gray.length) return false;
        var attacks = new java.util.ArrayList<java.util.List<Integer>>();
        for (int index : bar) {
            var n = notes.get(index);
            var h = heads.get(index);
            if (!plainDyadPitch(n) || n.staffIndex() != 0 || n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_TREBLE
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || h.gap < 12 || h.gap > 26) return false;
            if (attacks.isEmpty() || h.x - heads.get(attacks.get(attacks.size() - 1).get(0)).x > .38f * h.gap)
                attacks.add(new java.util.ArrayList<>());
            attacks.get(attacks.size() - 1).add(index);
        }
        if (attacks.size() != (bar.size() - 3) / 8 * 3 + 1) return false;
        for (int k = 0; k < attacks.size(); k++) {
            var group = attacks.get(k);
            int phase = k % 3;
            if (group.size() != (phase == 0 ? 3 : phase == 1 ? 4 : 1)) return false;
            group.sort(java.util.Comparator.comparingDouble(i -> heads.get(i).y));
            var top = heads.get(group.get(0));
            var upper = notes.get(group.get(0));
            boolean closing = k == attacks.size() - 1;
            if (upper.beamCount() != (closing ? 0 : phase + 1)
                    || upper.augmentationDots() != (phase == 1 ? 1 : 0)
                    || upper.stemDirection() < 0 || closing && upper.unbeamedDurationBeats() != 1) return false;
            if (phase == 2) continue;
            if (heads.get(group.get(1)).y - top.y < 1.65f * top.gap) return false;
            boolean down = false;
            for (int i = 1; i < group.size(); i++) {
                var n = notes.get(group.get(i));
                if (n.stemDirection() > 0 || n.augmentationDots() != 0
                        || n.beamCount() != (closing ? 0 : 1) || closing && n.unbeamedDurationBeats() != 1)
                    return false;
                down |= n.stemDirection() < 0;
            }
            if (!down) return false;
            if (phase == 1) {
                var left = heads.get(attacks.get(k - 1).get(2));
                var low = heads.get(group.get(3));
                float gap = low.gap;
                if (!OmrScoreInterpreter.fallingBassRail(gray, raw, width, height, left.x - .5f * gap,
                        low.x - .5f * gap, left.y, gap)) return false;
                int step = notes.get(group.get(3)).staffStep();
                if (step == -4 && (notes.get(group.get(2)).staffStep() != -1
                        || !ledgerBetweenHeads(gray, width, height, low)
                        || !ledgerBetweenHeads(raw, width, height, low))) return false;
            }
        }
        for (var group : attacks) for (int i = 1; i < group.size(); i++) {
            int index = group.get(i);
            var n = notes.get(index);
            if (i == 3 && n.staffStep() == -4) n = n.withStaffStep(-3);
            notes.set(index, n.withCrossedBassQuarter().withFollowingRest(0));
        }
        return true;
    }

    private static boolean ledgerBetweenHeads(byte[] ink, int width, int height, Head low) {
        int x = Math.round(low.x), y = Math.round(low.y), gap = Math.round(low.gap);
        if (x < gap || x + gap >= width || y < gap || y + gap >= height) return false;
        int rows = 0;
        for (int row = y - Math.round(.84f * gap); row <= y - .35f * gap; row++) {
            int hits = 0;
            int radius = Math.round(.77f * gap);
            for (int col = x - radius; col <= x + radius; col++)
                if ((ink[row * width + col] & 255) < 170) hits++;
            if (hits >= .9f * (2 * radius + 1)) rows++;
        }
        return rows >= .12f * gap && rows < .48f * gap;
    }


    /** A bass stem can carry a chord through the gap under an independent dotted treble ending. */
    private static boolean restoreCrossedBassEnding(java.util.List<ScoreNoteEvent> notes,
            java.util.List<Head> heads, java.util.List<Integer> bar,
            byte[] gray, byte[] raw, int width, int height) {
        if (raw == null || raw == gray || raw.length != gray.length) return false;
        int bass = -1, last = -1;
        for (int i : bar) {
            if (notes.get(i).staffIndex() == 1) {
                if (bass < 0 || heads.get(i).x > heads.get(bass).x) bass = i;
            } else if (last < 0 || heads.get(i).x > heads.get(last).x) last = i;
        }
        if (bass < 0 || last < 0) return false;
        var anchor = notes.get(bass);
        var end = notes.get(last);
        var bottom = heads.get(bass);
        var tip = heads.get(last);
        float g = bottom.gap;
        if (g < 12 || g > 26 || tip.x - bottom.x < g || tip.x - bottom.x > 2.5f * g
                || anchor.beamCount() != 1 || anchor.stemDirection() != -1 || anchor.augmentationDots() != 0
                || end.beamCount() != 2 || end.stemDirection() != 1 || end.augmentationDots() != 0) return false;
        int high = -1, middle = -1, lead = -1, prior = -1;
        for (int i : bar) {
            if (i == bass || i == last) continue;
            var n = notes.get(i);
            var h = heads.get(i);
            if (h.x >= bottom.x - .35f * g) {
                if (n.staffIndex() != 0 || h.x > bottom.x + .35f * g || n.stemDirection() > 0
                        || n.beamCount() > 1 || n.augmentationDots() != 0
                        || n.clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN || middle >= 0) return false;
                if (high < 0 || h.y < heads.get(high).y) {
                    middle = high;
                    high = i;
                } else middle = i;
            } else if (n.staffIndex() == 0) {
                if (lead < 0 || h.x > heads.get(lead).x) lead = i;
            } else if (prior < 0 || h.x > heads.get(prior).x) prior = i;
        }
        if (middle < 0 || lead < 0 || prior < 0) return false;
        var dotted = notes.get(lead);
        var previous = notes.get(prior);
        var a = heads.get(lead);
        var b = heads.get(prior);
        var top = heads.get(high);
        var mid = heads.get(middle);
        if (dotted.beamCount() != 1 || dotted.stemDirection() != 1 || dotted.augmentationDots() < 1
                || dotted.augmentationDots() > 2 || previous.beamCount() != 1 || previous.stemDirection() != -1
                || previous.augmentationDots() != 0 || Math.abs(a.x - b.x) > .45f * g
                || bottom.x - b.x < 2 * g || bottom.x - b.x > 5 * g
                || mid.y - top.y < 1.8f * g || mid.y - top.y > 4 * g
                || bottom.y - mid.y < 5 * g || bottom.y - mid.y > 13 * g
                || top.y - Math.max(a.y, tip.y) < 1.2f * g || Math.abs(bottom.y - b.y) > g
                || Math.min(a.x, b.x) < 2 * g || tip.x + 2 * g >= width
                || Math.min(a.y, tip.y) < 6 * g || Math.max(bottom.y, b.y) + 6 * g >= height) return false;
        for (int i : bar) {
            if (heads.get(i).x < Math.min(a.x, b.x) - .5f * g) continue;
            var n = notes.get(i);
            if (i != high && i != middle && i != bass && i != last && i != prior && i != lead) return false;
            if (!plainDyadPitch(n) || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0) return false;
        }
        if (dotted.augmentationDots() == 2) {
            var dot = WrappedTripletDotInk.singleAugmentationCore(gray, width, height, a.x, a.y, tip.x, g);
            if (dot == null || !sourceOwnsBassDot(raw, width, dot, g)) return false;
        }
        byte[][] planes = {gray, raw};
        int axis = commonBassShaft(planes, width, height, mid, bottom);
        if (axis < 0) return false;
        boolean joined = false;
        for (int x = Math.round(mid.x - .7f * g); x <= mid.x - .35f * g; x++)
            if (paleShaftContrast(gray, raw, width, x, Math.round(top.y + .65f * g),
                    Math.round(mid.y - .65f * g), Math.round(.32f * g), g)) joined = true;
        if (!joined) return false;
        for (var ink : planes) {
            if (!endingRail(ink, width, a, tip, Math.round(tip.x + .52f * g), g, true)
                    || !endingRail(ink, width, b, bottom, axis, g, false)) return false;
        }
        notes.set(high, notes.get(high).withCrossedBassDyad(anchor).withPositionInMeasure(anchor.positionInMeasure()));
        notes.set(middle, notes.get(middle).withCrossedBassDyad(anchor).withPositionInMeasure(anchor.positionInMeasure()));
        if (dotted.augmentationDots() == 2) notes.set(lead, dotted.withBeamDotsAndStem(1, 1, 1, 0));
        return true;
    }

    private static boolean endingRail(byte[] ink, int width, Head first, Head last,
            int right, float g, boolean upper) {
        int left = Math.round(first.x + (upper ? .52f : -.52f) * g);
        int top = Math.round(last.y - (upper ? 5 : -1) * g);
        int bottom = Math.round(last.y + (upper ? -.9f : 5) * g);
        int[] centers = new int[3];
        int radius = Math.round(.14f * g);
        if (railCenters(ink, width, right - Math.round(.42f * g), top, bottom, g, centers)
                != (upper ? 2 : 1)) return false;
        int y = centers[0];
        if (upper && (!thickRail(ink, width, right - Math.round(.78f * g), centers[1], right, centers[1], radius)
                || thickCore(ink, width, right - Math.round(1.2f * g), centers[1], radius))) return false;
        if (!attachedShaft(ink, width, right, Math.round(last.y), y, g)
                || railCenters(ink, width, (left + right) / 2, top, bottom, g, centers) != 1) return false;
        int start = centers[0] * 2 - y;
        return Math.abs(start - y) <= g && thickRail(ink, width, left, start, right, y, radius)
                && attachedShaft(ink, width, left, Math.round(first.y), start, g);
    }

    /**
     * A repeating bass figure can put its dyad on the upper staff. Keep the
     * diatonic pitch, but clock each dyad with the lower end of its own beam.
     */
    static void restoreCrossedBassDyads(java.util.List<ScoreNoteEvent> notes,
            java.util.List<Head> heads, byte[] gray, byte[] raw, int width, int height) {
        if (gray == null || gray.length != (long) width * height || notes.size() != heads.size()) return;
        var byMeasure = new java.util.LinkedHashMap<Integer, java.util.List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (note.staffCount() == 2 && note.kind() == ScoreNoteEvent.Kind.PITCHED
                    && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                    && (note.articulations() & NoteOrnament.GRACE) == 0)
                byMeasure.computeIfAbsent(note.measureIndex(), ignored -> new java.util.ArrayList<>()).add(i);
        }
        int candidates = 4096;
        for (var bar : byMeasure.values()) {
            if (bar.size() < 6 || bar.size() > 64) continue;
            if (restoreRepeatedOpposedChords(notes, heads, bar, gray, raw, width, height)) continue;
            if (restoreCrossedBassEnding(notes, heads, bar, gray, raw, width, height)) continue;
            var pairs = new java.util.ArrayList<CrossedDyad>();
            int lowerAttacks = 0;
            int dottedAttacks = 0;
            CrossedDyad dottedPair = null;
            for (int bass : bar) {
                var note = notes.get(bass);
                var bottom = heads.get(bass);
                if (note.staffIndex() != 1 || note.beamCount() != 1 || note.stemDirection() < 0
                        || note.augmentationDots() > 1 || note.tupletDivisor() != 1
                        || bottom.gap < 7 || bottom.gap > 36) continue;
                boolean dotted = note.augmentationDots() == 1;
                if (dotted) {
                    dottedAttacks++;
                    if (!crossedBassDotWindowClear(gray, raw, width, height, bottom)) continue;
                } else {
                    lowerAttacks++;
                }
                CrossedDyad match = null;
                for (int lower : bar) {
                    var low = notes.get(lower);
                    var lowHead = heads.get(lower);
                    float gap = bottom.gap;
                    float advance = bottom.x - lowHead.x;
                    if (low.staffIndex() != 0 || low.stemDirection() > 0 || low.beamCount() > 1
                            || low.tupletDivisor() != 1 || low.clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN
                            || advance < 2.5f * gap || advance > 5.7f * gap
                            || bottom.y - lowHead.y < 5.5f * gap || bottom.y - lowHead.y > 11 * gap) continue;
                    int higher = -1;
                    boolean third = false;
                    for (int upper : bar) {
                        if (upper == lower) continue;
                        var high = notes.get(upper);
                        var highHead = heads.get(upper);
                        if (high.staffIndex() != 0 || high.stemDirection() > 0 || high.beamCount() > 1
                                || high.tupletDivisor() != 1 || high.clefBottomDiatonic() != low.clefBottomDiatonic()
                                || Math.abs(highHead.x - lowHead.x) > .24f * gap) continue;
                        float separation = lowHead.y - highHead.y;
                        if (separation < 0 && separation > -2.3f * gap) third = true;
                        if (separation < .72f * gap || separation > 2.3f * gap) continue;
                        if (higher < 0 || highHead.y > heads.get(higher).y) higher = upper;
                    }
                    if (higher < 0 || third) continue;
                    if (--candidates < 0) return;
                    if (!crossedDyadRail(gray, raw, width, height, heads.get(higher), lowHead, bottom)) continue;
                    if (match != null) {
                        match = null;
                        break;
                    }
                    match = new CrossedDyad(higher, lower, bass);
                }
                if (dotted) dottedPair = match;
                else if (match != null) pairs.add(match);
            }
            if (pairs.size() != lowerAttacks) continue;
            boolean repairDot = pairs.size() == 2 && dottedAttacks == 1 && dottedPair != null;
            if (repairDot) {
                pairs.add(dottedPair);
                if (!repeatedCrossedBass(pairs, notes, heads)) continue;
            }
            if (pairs.size() < 3) continue;
            var unique = new java.util.HashSet<Integer>();
            if (pairs.stream().anyMatch(p -> !unique.add(p.higher) || !unique.add(p.lower))) continue;
            if (repairDot) {
                int index = dottedPair.bass;
                var bass = notes.get(index);
                notes.set(index, bass.withBeamDotsAndStem(1, 0, bass.stemDirection()));
            }
            for (var pair : pairs) {
                var bass = notes.get(pair.bass);
                notes.set(pair.higher, notes.get(pair.higher).withCrossedBassDyad(bass));
                notes.set(pair.lower, notes.get(pair.lower).withCrossedBassDyad(bass));
            }
        }
    }

    private static boolean crossedBassDotWindowClear(byte[] gray, byte[] raw, int width, int height, Head head) {
        float end = head.x + 3 * head.gap;
        if (raw == null || raw.length != gray.length || head.gap < 10 || head.gap > 30
                || end >= width || head.y < 2 * head.gap || head.y >= height - head.gap) return false;
        return clearCrossedBassDot(gray, width, height, head, end)
                && (raw == gray || clearCrossedBassDot(raw, width, height, head, end));
    }

    private static boolean clearCrossedBassDot(byte[] ink, int width, int height, Head head, float end) {
        return !WrappedTripletDotInk.hasIndependentCore(ink, width, height, head.x, head.y, end, head.gap)
                && WrappedTripletDotInk.singleAugmentationCore(
                        ink, width, height, head.x, head.y, end, head.gap) == null;
    }

    /** A single unsupported dot can disrupt a closed series of otherwise equal bass attacks. */
    private static boolean repeatedCrossedBass(java.util.List<CrossedDyad> pairs,
            java.util.List<ScoreNoteEvent> notes, java.util.List<Head> heads) {
        if (pairs.size() != 3) return false;
        var sorted = pairs.stream().sorted(java.util.Comparator.comparingDouble(p -> heads.get(p.bass).x)).toList();
        var first = sorted.get(0);
        var middle = sorted.get(1);
        var last = sorted.get(2);
        var a = heads.get(first.bass);
        var b = heads.get(middle.bass);
        var c = heads.get(last.bass);
        int step = notes.get(first.bass).staffStep();
        return notes.get(middle.bass).staffStep() == step && notes.get(last.bass).staffStep() == step
                && Math.abs((b.x - a.x) - (c.x - b.x)) <= .65f * b.gap
                && Math.abs(a.y - b.y) <= .45f * b.gap
                && Math.abs(b.y - c.y) <= .45f * b.gap;
    }

    /** Three long upstems can carry an upper dotted-eighth phrase through the lower staff. */
    static void restoreCrossedUpperDottedDyads(java.util.List<ScoreNoteEvent> notes, java.util.List<Head> heads,
            byte[] gray, byte[] raw, int width, int height) {
        if (gray == null || raw == null || gray == raw || gray.length != (long) width * height
                || raw.length != gray.length || notes.size() != heads.size()) return;
        var rows = new java.util.HashMap<Integer, java.util.List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (note.staffCount() == 2)
                rows.computeIfAbsent(note.measureIndex(), key -> new java.util.ArrayList<>()).add(i);
        }
        for (var row : rows.values()) {
            restoreSharedBeamHeads(notes, heads, row, gray, raw, width, height);

            if (row.size() != 24) continue;
            var upper = new java.util.ArrayList<Integer>(3);
            var low = new java.util.ArrayList<Integer>(3);
            for (int index : row) {
                var note = notes.get(index);
                if (note.staffIndex() == 0) upper.add(index);
                else if (upperDottedDyadHead(note)) low.add(index);
            }
            if (upper.size() != 3 || low.size() != 3
                    || row.stream().anyMatch(i -> notes.get(i).staffIndex() == 1 && !low.contains(i)
                            && (!plainDyadPitch(notes.get(i)) || notes.get(i).beamCount() != 3
                                    || notes.get(i).stemDirection() > 0))) continue;
            var byX = java.util.Comparator.comparingDouble((Integer i) -> heads.get(i).x);
            upper.sort(byX);
            low.sort(byX);
            boolean proved = true;
            for (int i = 0; i < upper.size(); i++) {
                var a = notes.get(upper.get(i));
                var b = notes.get(low.get(i));
                var higher = heads.get(upper.get(i));
                var lower = heads.get(low.get(i));
                int dots = i == 1 ? 0 : 1;
                if (!upperDottedDyadHead(a) || a.augmentationDots() != dots || b.augmentationDots() != dots
                        || a.tiedFromPrevious() != (i == 1) || b.tiedFromPrevious() != (i == 1)
                        || a.leadingRestBeats() != 0 || b.leadingRestBeats() != 0
                        || a.followingRestBeats() != (i == 1 ? .25f : 0f) || b.followingRestBeats() != 0
                        || a.clefBottomDiatonic() != ScoreNoteEvent.CLEF_TREBLE
                        || b.clefBottomDiatonic() != ScoreNoteEvent.CLEF_BASS
                        || !pairedUpperDyadShaft(gray, raw, width, height, higher, lower)) {
                    proved = false;
                    break;
                }
                int diatonic = b.clefBottomDiatonic() + b.staffStep() - a.clefBottomDiatonic();
                if (diatonic < -14 || diatonic >= a.staffStep()) {
                    proved = false;
                    break;
                }
            }
            if (!proved) continue;
            for (int i = 0; i < upper.size(); i++)
                notes.set(low.get(i), notes.get(low.get(i)).withCrossedUpperDyad(notes.get(upper.get(i))));
        }
    }

    // A beamed hand may carry a lower chord member through an independent
    // accompaniment. Require at least two shared stems in both rasters.
    private static void restoreSharedBeamHeads(java.util.List<ScoreNoteEvent> notes,
            java.util.List<Head> heads, java.util.List<Integer> row,
            byte[] gray, byte[] raw, int width, int height) {
        int upperCount = 0, lowerCount = 0, moving = 0;
        for (int i : row) {
            var n = notes.get(i);
            if (n.staffIndex() == 1 && n.stemDirection() < 0 && n.beamCount() >= 2) moving++;
            if (n.stemDirection() != 1) continue;
            if (n.staffIndex() == 1) lowerCount++;
            if (n.staffIndex() == 0 && n.beamCount() > 0) upperCount++;
        }
        if (moving < 4 || upperCount < 2 || lowerCount < 2) return;
        var byX = java.util.Comparator.comparingDouble((Integer i) -> heads.get(i).x);
        var lower = row.stream().filter(i -> {
            var n = notes.get(i);
            return n.staffIndex() == 1 && n.stemDirection() == 1 && plainDyadPitch(n)
                    && n.clefBottomDiatonic() == ScoreNoteEvent.CLEF_BASS
                    && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0;
        }).sorted(byX).toList();
        if (lower.size() < 2) return;
        var matches = new java.util.HashMap<Integer, Integer>();
        float first = width, last = 0;
        for (int i : row) {
            var a = notes.get(i);
            if (a.staffIndex() != 0 || a.stemDirection() != 1 || a.beamCount() == 0
                    || a.clefBottomDiatonic() != ScoreNoteEvent.CLEF_TREBLE || !plainDyadPitch(a)) continue;
            var head = heads.get(i);
            int at = java.util.Collections.binarySearch(lower, i, byX);
            if (at < 0) at = -at - 1;
            int owner = -1;
            float radius = .16f * head.gap;
            while (at > 0 && heads.get(lower.get(at - 1)).x >= head.x - radius) at--;
            for (; at < lower.size(); at++) {
                int j = lower.get(at);
                if (heads.get(j).x > head.x + radius) break;
                if (notes.get(j).augmentationDots() != a.augmentationDots()
                        || !pairedUpperDyadShaft(gray, raw, width, height, head, heads.get(j))) continue;
                if (owner >= 0 || matches.put(j, i) != null) return;
                owner = j;
                first = Math.min(first, head.x);
                last = Math.max(last, head.x);
            }
        }
        if (matches.size() < 2) return;
        int between = 0;
        for (int i : row) {
            var n = notes.get(i);
            if (n.staffIndex() == 1 && n.stemDirection() < 0 && n.beamCount() >= 2
                    && heads.get(i).x > first && heads.get(i).x < last) between++;
        }
        if (between < 2) return;
        matches.forEach((index, owner) -> {
            var upper = notes.get(owner);
            notes.set(index, notes.get(index).withCrossedUpperDyad(upper).withBeamAndStem(upper.beamCount(), 1, 0));
        });
    }


    private static boolean plainDyadPitch(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.tupletDivisor() == 1 && !note.crossStaffBeam()
                && (note.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static boolean upperDottedDyadHead(ScoreNoteEvent note) {
        return plainDyadPitch(note) && note.stemDirection() == 1 && note.beamCount() == 1
                && note.unbeamedDurationBeats() == 0 && note.augmentationDots() <= 1;
    }

    private static boolean pairedUpperDyadShaft(byte[] gray, byte[] raw, int width, int height,
            Head upper, Head lower) {
        float gap = Math.min(upper.gap, lower.gap), dy = lower.y - upper.y;
        float dx = Math.abs(upper.x - lower.x);
        if (gap < 13 || gap > 25 || dy < gap * 4.75f || dy > gap * 6.7f || dx > gap * .16f)
            return false;
        int axis = Math.round((upper.x + lower.x) * .5f + gap * .57f);
        int margin = Math.round(gap * .15f), flank = Math.round(gap * .35f);
        int start = Math.round(upper.y + gap * .35f), end = Math.round(lower.y - gap * .35f);
        if (axis - margin - flank < 0 || axis + margin + flank >= width || start < 0 || end >= height)
            return false;
        for (int x = axis - margin; x <= axis + margin; x++) {
            int hits = 0, gapRows = 0;
            for (int y = start; y <= end; y++) {
                int at = y * width + x;
                if (shaftContrast(gray, at, flank) && shaftContrast(raw, at, flank)) {
                    gapRows = 0;
                    hits++;
                } else if (++gapRows > gap * .32f) break;
            }
            if (hits >= (end - start + 1) * .86f) return true;
        }
        return false;
    }

    private static boolean shaftContrast(byte[] ink, int at, int flank) {
        return shaftContrast(ink, at, flank, false);
    }

    private static boolean shaftContrast(byte[] ink, int at, int flank, boolean sourceConfirmed) {
        int core = Math.min(ink[at] & 255, Math.min(ink[at - 1] & 255, ink[at + 1] & 255));
        int sides = Math.min(ink[at - flank] & 255, ink[at + flank] & 255);
        // Preparation can bleach a thin stroke. Require stronger local contrast on those rows.
        return core < 200 ? sides - core >= 12 : sourceConfirmed && core < 220 && sides - core >= 24;
    }

    /** A vertical shared shaft can take the upper head into the bass voice. */
    static java.util.List<AlignedBassTail> restoreAlignedBassTriples(java.util.List<ScoreNoteEvent> notes,
            java.util.List<Head> heads, byte[] prepared, byte[] original, int width, int height) {
        if (prepared == null || original == null || prepared == original || notes.size() != heads.size()
                || prepared.length != (long) width * height || original.length != prepared.length) return java.util.List.of();
        var accepted = new java.util.ArrayList<AlignedBassTail>();
        var byBar = new java.util.LinkedHashMap<Integer, java.util.List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (plainDyadPitch(n) && n.staffCount() == 2 && n.stemDirection() <= 0
                    && n.articulations() == 0 && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                byBar.computeIfAbsent(n.measureIndex(), key -> new java.util.ArrayList<>()).add(i);
        }
        var pairedInk = new byte[][] {prepared, original};
        int trials = 256;
        for (var bar : byBar.values()) {
            var pairs = new java.util.ArrayList<AlignedBassPair>(3);
            for (int bass : bar) {
                var n = notes.get(bass);
                var low = heads.get(bass);
                float gap = low.gap;
                if (n.staffIndex() != 1 || n.staffStep() < 7 || n.staffStep() > 11
                        || (n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_BASS
                            && n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN)
                        || gap < 12 || gap > 24) continue;
                AlignedBassPair pair = null;
                for (int treble : bar) {
                    var high = heads.get(treble);
                    var upper = notes.get(treble);
                    if (upper.staffIndex() != 0 || upper.staffStep() < 0 || upper.staffStep() > 3
                            || upper.clefBottomDiatonic() != ScoreNoteEvent.CLEF_TREBLE
                            || Math.abs(high.x - low.x) > gap * .42f
                            || low.y - high.y < gap * 8 || low.y - high.y > gap * 12.5f) continue;
                    if (--trials < 0) return accepted;
                    int axis = commonBassShaft(pairedInk, width, height, high, low);
                    if (axis < 0) continue;
                    if (pair != null) { pair = null; break; }
                    pair = new AlignedBassPair(treble, bass, axis);
                }
                if (pair != null) pairs.add(pair);
            }
            if (pairs.size() != 3) continue;
            pairs.sort(java.util.Comparator.comparingInt(p -> p.axis));
            var a = pairs.get(0);
            var b = pairs.get(1);
            var c = pairs.get(2);
            var aLow = heads.get(a.bass);
            var bLow = heads.get(b.bass);
            var cLow = heads.get(c.bass);
            float gap = bLow.gap;
            if (!sameBassDyad(notes, a, b) || !sameBassDyad(notes, b, c)
                    || a.upper == b.upper || a.upper == c.upper || b.upper == c.upper
                    || b.axis - a.axis < gap * 1.35f || b.axis - a.axis > gap * 3.4f
                    || c.axis - b.axis < gap * 1.6f || c.axis - b.axis > gap * 4
                    || Math.abs(aLow.y - bLow.y) > gap * .24f || Math.abs(cLow.y - bLow.y) > gap * .24f
                    || !pairedMiddleDots(pairedInk, width, height, heads.get(b.upper), heads.get(c.upper), bLow, cLow))
                continue;
            var beam = terminalBassBeam(pairedInk, width, height, a, b, c, aLow.y, gap);
            if (beam == null) continue;
            // An unread lower clef defaults to bass only after both rasters prove the complete
            // figure. Never override an explicit clef change elsewhere in the same measure.
            int measure = notes.get(a.bass).measureIndex();
            if (notes.stream().anyMatch(n -> n.measureIndex() == measure && n.staffIndex() == 1
                    && n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_BASS
                    && n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN)) continue;
            accepted.add(new AlignedBassTail(measure, aLow, cLow,
                    java.util.List.of(a.bass, a.upper, b.bass, b.upper, c.bass, c.upper), beam));
            for (var pair : pairs) {
                int beams = pair == b ? 1 : 2, dots = pair == b ? 1 : 0;
                var bass = notes.get(pair.bass).withBeamDotsAndStem(beams, dots, -1, 0);
                if (bass.clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN)
                    bass = bass.withClef(ScoreNoteEvent.CLEF_BASS);
                notes.set(pair.bass, bass);
                notes.set(pair.upper, notes.get(pair.upper).withCrossedBassDyad(bass)
                        .withPositionInMeasure(bass.positionInMeasure()).withBeamDotsAndStem(beams, dots, -1, 0));
            }
            restoreDottedDyadHook(notes, heads, measure, pairedInk, width, height);
            restoreDottedBeamEnding(notes, heads, measure, pairedInk, width, height);
        }
        return accepted;
    }

    /** A confirmed terminal quarter rest closes the upper voice independently of the bass pickup. */
    static void closeDottedTrebleDyads(java.util.List<ScoreNoteEvent> notes, int measure, float space) {
        if (!(space > 0 && space < .15f)) return;
        var row = new java.util.ArrayList<Integer>(6);
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != measure || n.staffIndex() != 0) continue;
            if (!plainDyadPitch(n) || n.staffCount() != 2 || n.stemDirection() < 0 || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0) return;
            row.add(i);
        }
        if (row.size() != 6) return;
        row.sort(java.util.Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        for (int i = 0; i < 6; i += 2) {
            var u = notes.get(row.get(i));
            var v = notes.get(row.get(i + 1));
            if (v.positionInMeasure() - u.positionInMeasure() > .32f * space
                    || u.stemDirection() + v.stemDirection() == 0
                    || u.augmentationDots() != (i == 0 ? 1 : 0) || v.augmentationDots() != u.augmentationDots()
                    || u.unbeamedDurationBeats() != (i == 4 ? 1 : 0)
                    || v.unbeamedDurationBeats() != u.unbeamedDurationBeats()
                    || i > 0 && u.positionInMeasure() - notes.get(row.get(i - 1)).positionInMeasure() < space)
                return;
            if (i == 2) {
                if (Math.max(u.beamCount(), v.beamCount()) != 2 || Math.min(u.beamCount(), v.beamCount()) < 1)
                    return;
            } else if (u.beamCount() != (i == 0 ? 1 : 0) || v.beamCount() != u.beamCount()) return;
        }
        for (int i = 2; i < 4; i++) {
            int owner = row.get(i);
            notes.set(owner, notes.get(owner).withBeamDotsAndStem(2, 0, 1, 0));
        }
        for (int i = 4; i < 6; i++) {
            int owner = row.get(i);
            notes.set(owner, notes.get(owner).withFollowingRest(1));
        }
    }


    /** A dotted eighth and two short attacks close a beat when three rails reach both short stems. */
    static void restoreDottedBeamEnding(java.util.List<ScoreNoteEvent> notes, java.util.List<Head> heads,
            int measure, byte[][] planes, int width, int height) {
        int first = -1, second = -1, last = -1;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != measure || n.staffIndex() != 0 || n.staffCount() != 2) continue;
            if (!plainDyadPitch(n) || n.tiedFromPrevious() || n.boundaryTies() != 0) return;
            if (upperDottedDyadHead(n) && n.augmentationDots() == 1) {
                if (first >= 0 && Math.abs(heads.get(i).x - heads.get(first).x) > heads.get(i).gap * .35f) return;
                if (first < 0 || heads.get(i).y < heads.get(first).y) first = i;
            } else if (n.beamCount() >= 2) {
                if (n.beamCount() > 3 || n.augmentationDots() != 0 || n.stemDirection() < 0
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.unbeamedDurationBeats() != 0 || last >= 0) return;
                if (second < 0) second = i;
                else last = i;
            } else if (n.beamCount() != 0) return;
        }
        if (first < 0 || last < 0) return;
        if (heads.get(second).x > heads.get(last).x) {
            int tmp = second;
            second = last;
            last = tmp;
        }
        if (notes.get(second).beamCount() + notes.get(last).beamCount() != 5) return;
        var a = heads.get(first);
        var b = heads.get(second);
        var c = heads.get(last);
        float gap = a.gap;
        if (gap < 12 || gap > 25 || b.x - a.x < 1.6f * gap || b.x - a.x > 6 * gap
                || c.x - b.x < 1.4f * gap || c.x - b.x > 3.8f * gap) return;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() == measure && n.staffIndex() == 0 && n.beamCount() == 0
                    && heads.get(i).x > a.x + gap * .5f && heads.get(i).x < c.x + gap * .5f) return;
        }
        int left = Math.round(a.x + gap * .53f), middle = Math.round(b.x + gap * .53f);
        int right = Math.round(c.x + gap * .53f);
        int top = Math.round(Math.min(b.y, c.y) - 5.5f * gap);
        int bottom = Math.round(Math.min(b.y, c.y) - .62f * gap);
        if (top < 3 || bottom + 3 >= height || left < gap || right + gap >= width) return;
        int[] centers = new int[3];
        int[] reference = new int[3];
        int thickness = Math.round(.12f * gap);
        for (var ink : planes) {
            for (int i = 0; i < 5; i++) {
                int x = middle + Math.round((right - middle) * (.27f + i * .115f));
                if (railCenters(ink, width, x, top, bottom, gap, centers) != 3) return;
                if (i == 0 && ink == planes[0]) System.arraycopy(centers, 0, reference, 0, 3);
                for (int k = 0; k < 3; k++)
                    if (Math.abs(centers[k] - reference[k]) > .23f * gap) return;
            }
            if (a.y - reference[0] < 2 * gap || a.y - reference[0] > 6 * gap
                    || !thickRail(ink, width, left, reference[0], right, reference[0], thickness)) return;
            for (int k = 1; k < 3; k++) {
                int y = reference[k];
                if (!thickRail(ink, width, middle, y, right, y, thickness)
                        || thickCore(ink, width, middle - Math.round(gap * .55f), y, thickness)
                        || thickCore(ink, width, right + Math.round(gap * .55f), y, thickness)) return;
            }
        }
        notes.set(second, notes.get(second).withBeamDotsAndStem(3, 0, 1, 0));
        notes.set(last, notes.get(last).withBeamDotsAndStem(3, 0, 1, 0));
    }

    /** A short inward hook belongs to both heads on the stem even if only one was labelled beamed. */
    static void restoreDottedDyadHook(java.util.List<ScoreNoteEvent> notes, java.util.List<Head> heads,
            int measure, byte[][] planes, int width, int height) {
        var row = new java.util.ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++)
            if (notes.get(i).measureIndex() == measure && notes.get(i).staffIndex() == 0) row.add(i);
        if (row.size() < 4) return;
        row.sort(java.util.Comparator.comparingDouble(i -> heads.get(i).x));
        int a = row.get(0), b = row.get(1), c = row.get(2), d = row.get(3);
        if (notes.get(c).beamCount() == 0) { int tmp = c; c = d; d = tmp; }
        var weak = notes.get(d);
        if (!upperDottedDyadHead(notes.get(a)) || !upperDottedDyadHead(notes.get(b))
                || notes.get(a).augmentationDots() != 1 || notes.get(b).augmentationDots() != 1
                || !upperDottedDyadHead(notes.get(c)) || notes.get(c).augmentationDots() != 0
                || !plainDyadPitch(weak) || weak.beamCount() != 0 || weak.unbeamedDurationBeats() != 1
                || weak.stemDirection() != 0 || weak.augmentationDots() != 0 || weak.tiedFromPrevious()
                || weak.boundaryTies() != 0 || weak.leadingRestBeats() != 0 || weak.followingRestBeats() != 0) return;
        float gap = heads.get(c).gap;
        if (gap < 12 || gap > 26 || Math.abs(heads.get(a).x - heads.get(b).x) > .3f * gap
                || Math.abs(heads.get(c).x - heads.get(d).x) > .3f * gap
                || Math.abs(heads.get(c).y - heads.get(d).y) > 1.8f * gap
                || Math.abs(heads.get(c).y - heads.get(d).y) < .75f * gap) return;
        int left = Math.round(heads.get(a).x + .54f * gap), right = Math.round(heads.get(c).x + .54f * gap);
        int first = Math.round(Math.min(heads.get(a).y, heads.get(b).y));
        int last = Math.round(Math.min(heads.get(c).y, heads.get(d).y));
        if (right - left < 2 * gap || right - left > 5.5f * gap || left < gap || right + gap >= width
                || Math.min(first, last) < 5 * gap || Math.max(first, last) >= height) return;
        for (var ink : planes) {
            int probe = right - Math.round(.4f * gap);
            int[] centers = new int[3];
            int count = railCenters(ink, width, probe, last - Math.round(4.5f * gap),
                    last - Math.round(.68f * gap), gap, centers);
            if (count != 2) return;
            int radius = Math.round(.14f * gap);
            if (!thickRail(ink, width, right - Math.round(.8f * gap), centers[1], right, centers[1], radius)
                    || thickCore(ink, width, right - Math.round(1.25f * gap), centers[1], radius)
                    || thickCore(ink, width, right + Math.round(.4f * gap), centers[1], radius)
                    || !attachedShaft(ink, width, right, last, centers[0], gap)) return;
            boolean linked = false;
            for (int y = centers[0] - Math.round(gap); y <= centers[0] + gap; y++)
                if (y < first - gap && thickRail(ink, width, left, y, right, centers[0], radius)
                        && (attachedShaft(ink, width, left, first, y, gap)
                                || fadedHookShaft(ink, width, left, first, y, gap))) {
                    linked = true;
                    break;
                }
            if (!linked) return;
        }
        notes.set(c, notes.get(c).withBeamDotsAndStem(2, 0, 1, 0));
        notes.set(d, weak.withBeamDotsAndStem(2, 0, 1, 0));
    }

    private static boolean fadedHookShaft(byte[] ink, int width, int axis, int head, int rail, float gap) {
        int inset = Math.round(.48f * gap), flank = Math.round(.31f * gap);
        int length = head - rail - 2 * inset;
        if (length < gap) return false;
        for (int x = axis - 2; x <= axis + 2; x++) {
            int hits = 0;
            for (int y = rail + inset; y < head - inset; y++)
                if (shaftContrast(ink, y * width + x, flank)) hits++;
            if (hits >= length * .85f) return true;
        }
        return false;
    }

    private static int railCenters(byte[] ink, int width, int x, int top, int bottom,
            float gap, int[] centers) {
        int count = 0, previous = -1;
        for (int y = top; y <= bottom; y++) {
            if ((ink[y * width + x] & 255) >= 120) continue;
            int start = y;
            while (y <= bottom && (ink[y * width + x] & 255) < 120) y++;
            if (y - start < .32f * gap) continue;
            if (y - start > .94f * gap || start == top || y > bottom) return -1;
            int center = (start + y - 1) / 2;
            if (previous >= 0 && (center - previous < .7f * gap || center - previous > 1.16f * gap)) return -1;
            if (count == 3) return -1;
            centers[count++] = center;
            previous = center;
        }
        return count;
    }

    record AlignedBassTail(int measure, Head first, Head last, java.util.List<Integer> indices,
            TerminalBassBeam beam) {
        boolean ownsHook(float x, float y) {
            float gap = first.gap;
            if (x < beam.left - .23f * gap || x > beam.right + .23f * gap
                    || (x > beam.left + 1.12f * gap && x < beam.right - 1.12f * gap)) return false;
            float t = (x - beam.left) / (beam.right - beam.left);
            return Math.abs(y - (beam.firstHookY + t * (beam.lastHookY - beam.firstHookY)))
                    <= gap * .44f;
        }
    }

    record TerminalBassBeam(int left, int right, int firstHookY, int lastHookY) {}

    private record AlignedBassPair(int upper, int bass, int axis) {}

    private static boolean sameBassDyad(java.util.List<ScoreNoteEvent> notes, AlignedBassPair a, AlignedBassPair b) {
        return notes.get(a.upper).staffStep() == notes.get(b.upper).staffStep()
                && notes.get(a.bass).staffStep() == notes.get(b.bass).staffStep();
    }

    private static int commonBassShaft(byte[][] planes, int width, int height, Head upper, Head lower) {
        float gap = lower.gap;
        int start = Math.round(upper.y + gap * .65f), end = Math.round(lower.y - gap * .48f);
        int flank = Math.round(gap * .34f), best = 0, owner = -1;
        int upperX = Math.round(upper.x), lowerX = Math.round(lower.x);
        int near = Math.round(gap * .29f), far = Math.round(gap * .75f);
        if (start < 0 || end >= height || Math.min(upperX, lowerX) < far + flank + 1
                || Math.max(upperX, lowerX) + flank >= width - 1) return -1;
        int[] miss = new int[planes.length], hits = new int[planes.length];
        for (int a = upperX - far; a <= upperX - near; a++)
            for (int b = lowerX - far; b <= lowerX - near; b++) {
                java.util.Arrays.fill(miss, 0);
                java.util.Arrays.fill(hits, 0);
                for (int y = start; y <= end; y++) {
                    float t = (y - upper.y) / (lower.y - upper.y);
                    int at = y * width + Math.round(a + t * (b - a));
                    for (int p = 1; p >= 0; p--) {
                        if (shaftContrast(planes[p], at, flank, p == 0 && miss[1] == 0)) {
                            hits[p]++;
                            miss[p] = 0;
                        } else if (++miss[p] > gap * 1.10f) break;
                    }
                    if (miss[0] > gap * 1.10f || miss[1] > gap * 1.10f) break;
                }
                if (miss[0] > gap * 1.10f || miss[1] > gap * 1.10f) continue;
                int support = Math.min(hits[0], hits[1]);
                if (support > best && support >= (end - start + 1) * .84f) {
                    best = support;
                    owner = b;
                }
            }
        return owner;
    }

    private static boolean pairedMiddleDots(byte[][] planes, int width, int height, Head high,
            Head highNext, Head low, Head lowNext) {
        var a = WrappedTripletDotInk.singleAugmentationCore(
                planes[0], width, height, high.x, high.y, highNext.x, high.gap);
        var b = WrappedTripletDotInk.singleAugmentationCore(
                planes[0], width, height, low.x, low.y, lowNext.x, low.gap);
        return a != null && b != null && sourceOwnsBassDot(planes[1], width, a, high.gap)
                && sourceOwnsBassDot(planes[1], width, b, low.gap);
    }

    private static boolean sourceOwnsBassDot(byte[] original, int width, WrappedTripletDotInk.Center dot, float gap) {
        int core = Math.max(2, Math.round(gap * .115f)), flank = Math.round(gap * .32f);
        int total = 0, dark = 0, left = 0, right = 0;
        for (int y = dot.y() - core; y <= dot.y() + core; y++) {
            int center = y * width + dot.x();
            for (int x = -core; x <= core; x++) {
                int value = original[center + x] & 255;
                if (value < 153) dark++;
                total += value;
            }
            left += original[center - flank] & 255;
            right += original[center + flank] & 255;
        }
        int side = core * 2 + 1, area = side * side;
        return dark >= area * .84f && Math.min(left, right) * side - total >= 48 * area;
    }

    /** One finite primary rail with two short inward hooks and a clear middle shoulder. */
    private static TerminalBassBeam terminalBassBeam(byte[][] planes, int width, int height, AlignedBassPair a,
            AlignedBassPair b, AlignedBassPair c, float y, float gap) {
        int inset = Math.round(gap * .20f), hook = Math.round(gap * .66f);
        int run = Math.round(gap * .55f), middleEnd = Math.min(c.axis - hook, b.axis + run + inset);
        int firstY = Math.round(y + 2.35f * gap), lastY = Math.round(y + 4.4f * gap);
        int slope = Math.round(gap * .57f);
        if (a.axis - run - inset < 0 || c.axis + run + inset >= width || firstY - 2 * gap < 0
                || lastY + slope + 3 >= height || middleEnd <= b.axis + inset) return null;
        for (int left = firstY; left <= lastY; left++)
            for (int right = left - slope; right <= left + slope; right++) {
                if (!bothRailDensities(planes, width, a.axis, c.axis, left, right, a.axis + inset, c.axis - inset, 0, .85f, true)
                        || !bothRailDensities(planes, width, a.axis, c.axis, left, right, a.axis - (run + inset), a.axis - inset, 0, .50f, false)
                        || !bothRailDensities(planes, width, a.axis, c.axis, left, right, c.axis + inset, c.axis + run + inset, 0, .50f, false))
                    continue;
                for (int offset = Math.round(.74f * gap); offset <= Math.round(1.37f * gap); offset++) {
                    if (bothRailDensities(planes, width, a.axis, c.axis, left, right, a.axis + inset, a.axis + hook, -offset, .65f, true)
                            && bothRailDensities(planes, width, a.axis, c.axis, left, right, c.axis - hook, c.axis - inset, -offset, .65f, true)
                            && bothRailDensities(planes, width, a.axis, c.axis, left, right, b.axis + inset, middleEnd, -offset, .46f, false))
                        return new TerminalBassBeam(a.axis, c.axis,
                                pairedHookCenter(planes, width, a.axis + hook - inset, left - offset, gap),
                                pairedHookCenter(planes, width, c.axis - hook + inset, right - offset, gap));
                }
            }
        return null;
    }

    /** Recenter independently on the finite dark core; the accepted rail fit can run along an edge. */
    private static int pairedHookCenter(byte[][] planes, int width, int x, int hint, float gap) {
        int reach = Math.round(gap * .52f), runStart = 0, bestLength = 0, bestY = hint;
        for (int y = hint - reach; y <= hint + reach; y++) {
            int support = 0;
            for (int dx = -2; dx <= 2; dx++) {
                int i = y * width + x + dx;
                if ((planes[0][i] & 255) < 153 && (planes[1][i] & 255) < 153) support++;
            }
            if (support < 4) {
                runStart = 0;
            } else {
                if (runStart == 0) runStart = y;
                int length = y - runStart + 1;
                if (length > bestLength) {
                    bestLength = length;
                    bestY = (y + runStart) / 2;
                }
            }
        }
        return bestY;
    }

    /** An entire raised lower voice has its own beam, distinct from the concurrent treble rail. */
    static boolean pairedOppositeVoiceRails(java.util.List<Head> treble, java.util.List<Head> bass,
            byte[] prepared, byte[] original, int width, int height) {
        var planes = new byte[][] {prepared, original};
        return oppositeVoiceRail(treble, planes, width, height, 1)
                && oppositeVoiceRail(bass, planes, width, height, -1);
    }

    private static boolean oppositeVoiceRail(java.util.List<Head> notes, byte[][] planes, int width, int height,
            int direction) {
        var first = notes.get(0);
        var last = notes.get(notes.size() - 1);
        float gap = first.gap;
        int left = Math.round(first.x + direction * .50f * gap);
        int right = Math.round(last.x + direction * .50f * gap);
        int inset = Math.round(gap * .22f);
        int from = Math.round(gap * 2.30f), to = Math.round(gap * 4.65f);
        if (left < gap * 1.5f || right + gap * 1.5f >= width || right - left < gap * 8
                || right - left > gap * 20) return false;
        for (int a = from; a <= to; a++) {
            int firstY = Math.round(first.y - direction * a);
            if (firstY < gap * .75f || firstY + gap * .75f >= height) continue;
            for (int b = from; b <= to; b++) {
                int lastY = Math.round(last.y - direction * b);
                if (lastY < gap * .75f || lastY + gap * .75f >= height
                        || Math.abs(lastY - firstY) > (right - left) * .20f
                        || !oppositeVoiceBeamCore(planes, width, left, right, firstY, lastY, inset, gap)) continue;
                float slope = (lastY - firstY) / (float) (right - left);
                boolean attached = true;
                for (var head : notes) {
                    if (!pairedVoiceShaft(planes, width, head, direction, left, firstY, slope)) {
                        attached = false;
                        break;
                    }
                }
                if (attached) return true;
            }
        }
        return false;
    }

    private static boolean oppositeVoiceBeamCore(byte[][] planes, int width, int left, int right,
            int firstY, int lastY, int inset, float gap) {
        float slope = (lastY - firstY) / (float) (right - left);
        int supported = 0, missing = 0, first = left + inset, last = right - inset;
        for (int x = first; x <= last; x++) {
            int at = Math.round(firstY + (x - left) * slope) * width + x;
            boolean core = true;
            for (var plane : planes) {
                core &= (plane[at] & 255) < 160 && (plane[at - 2 * width] & 255) < 160
                        && (plane[at + 2 * width] & 255) < 160;
            }
            if (core) {
                supported++;
                missing = 0;
            } else if (++missing > gap * .45f) return false;
        }
        return supported >= (last - first + 1) * .93f;
    }

    private static boolean pairedVoiceShaft(byte[][] planes, int width, Head head, int direction,
            int railLeft, int railY, float slope) {
        float gap = head.gap;
        int nearest = Math.round(gap * .22f), farthest = Math.round(gap * .70f);
        int flank = Math.max(3, Math.round(gap * .28f));
        for (int offset = nearest; offset <= farthest; offset++) {
            int x = Math.round(head.x) + direction * offset;
            int nearHead = Math.round(head.y - direction * gap * .57f);
            int nearRail = Math.round(railY + (x - railLeft) * slope + direction * gap * .37f);
            int top = Math.min(nearHead, nearRail), bottom = Math.max(nearHead, nearRail);
            int run = bottom - top + 1;
            if ((nearHead - nearRail) * direction < gap * 1.3f) continue;
            int support = 0, missed = 0;
            for (int y = top; y <= bottom; y++) {
                int at = y * width + x;
                if (voiceShaftContrast(planes[0], at, flank) && voiceShaftContrast(planes[1], at, flank)) {
                    support++;
                    missed = 0;
                } else if (++missed > gap * .53f) break;
            }
            if (missed <= gap * .53f && support >= run * .79f) return true;
        }
        return false;
    }

    private static boolean voiceShaftContrast(byte[] ink, int at, int flank) {
        int core = Math.min(ink[at] & 255, Math.min(ink[at - 1] & 255, ink[at + 1] & 255));
        int paper = ((ink[at - flank] & 255) + (ink[at + flank] & 255)) / 2;
        return core < 217 && paper - core >= 12;
    }


    private static boolean bothRailDensities(byte[][] planes, int width, int left, int right,
            int firstY, int lastY, int from, int to, int offset, float fraction, boolean inkRequired) {
        float slope = (lastY - firstY) / (float) (right - left);
        for (var image : planes) {
            int hit = 0;
            for (int x = from; x <= to; x++) {
                int at = (Math.round(firstY + (x - left) * slope) + offset) * width + x;
                if ((image[at] & 255) < 153 && (image[at - 2 * width] & 255) < 153
                        && (image[at + 2 * width] & 255) < 153) hit++;
            }
            if ((inkRequired ? hit < (to - from + 1) * fraction : hit > (to - from + 1) * fraction)) return false;
        }
        return true;
    }

    private record CrossedDyad(int higher, int lower, int bass) {}

    private static boolean crossedDyadRail(byte[] gray, byte[] raw, int width, int height,
            Head high, Head low, Head bass) {
        float gap = bass.gap;
        int left = Math.round((high.x + low.x) * .5f - .54f * gap);
        int right = Math.round(bass.x + .54f * gap);
        int inset = Math.round(.48f * gap), thickness = Math.max(2, Math.round(.20f * gap));
        int from = left + inset, to = right - inset, span = to - from;
        int top = Math.round(low.y + 1.8f * gap), bottom = Math.round(bass.y - 1.8f * gap);
        int side = Math.max(2, Math.round(.21f * gap));
        if (top >= bottom || top < thickness || bottom + thickness >= height
                || left - side < 0 || right + side >= width) return false;
        for (int a = top; a <= bottom; a++) {
            if (!dyadRailPoint(gray, width, from, a, thickness)) continue;
            for (int b = a + Math.max(2, Math.round(.07f * span));
                    b <= Math.min(bottom, a + Math.round(.5f * span)); b++) {
                if (!dyadRailPoint(gray, width, to, b, thickness)) continue;
                float slope = (b - a) / (float) span;
                int entrance = Math.round(a - slope * inset), exit = Math.round(b + slope * inset);
                if (!shaftRemnant(gray, width, left, Math.round(high.y + .7f * gap), entrance - thickness,
                                side, gap, true)) continue;
                int tip = exit + thickness, foot = Math.round(bass.y - .65f * gap);
                if (!shaftRemnant(gray, width, right, tip, foot, side, gap, false)
                        && !fadedCrossedDyadShaft(gray, raw, width, left, right, tip, foot,
                                Math.round(high.y + .7f * gap), entrance - thickness,
                                from, to, a, slope, side, gap)) continue;
                int thick = 0, body = 0;
                for (int x = from; x <= to; x++) {
                    int y = Math.round(a + slope * (x - from));
                    if ((gray[y * width + x] & 255) < 164) body++;
                    if (dyadRailPoint(gray, width, x, y, 2)) thick++;
                }
                if (body >= .94f * (span + 1) && thick >= .80f * (span + 1)) return true;
            }
        }
        return false;
    }

    /** Both scans must trace the same pale upstroke between the owned beam and lower head. */
    private static boolean fadedCrossedDyadShaft(byte[] gray, byte[] raw, int width, int left, int right,
            int tip, int foot, int upperHead, int upperTip, int from, int to, int beamY,
            float slope, int side, float gap) {
        int flank = Math.max(3, Math.round(gap * .28f));
        if (raw == null || raw == gray || raw.length != gray.length || foot - tip < 1.5f * gap
                || right - side - flank < 0 || right + side + flank >= width
                || !shaftRemnant(raw, width, left, upperHead, upperTip, side, gap, true)) return false;
        for (int x = right - side; x <= right + side; x++)
            if (paleShaftContrast(gray, raw, width, x, tip, foot, flank, gap)) {
                int dark = 0;
                for (int column = from; column <= to; column++) {
                    int y = Math.round(beamY + slope * (column - from));
                    if (dyadRailPoint(raw, width, column, y, 2)) dark++;
                }
                return dark >= (to - from + 1) * .80f;
            }
        return false;
    }

    private static boolean paleShaftContrast(byte[] gray, byte[] raw, int width, int x,
            int tip, int foot, int flank, float gap) {
        int length = foot - tip, hits = 0, run = 0;
        int maxGap = Math.round(gap * .50f);
        for (int y = tip; y < foot; y++) {
            int pixel = y * width + x;
            if (paleStrokeAt(gray, pixel, flank) && paleStrokeAt(raw, pixel, flank)) {
                hits++;
                run = 0;
            } else if (++run > maxGap) return false;
        }
        return hits >= length * .70f;
    }

    private static boolean paleStrokeAt(byte[] ink, int pixel, int flank) {
        int core = Math.min(ink[pixel] & 255, Math.min(ink[pixel - 1] & 255, ink[pixel + 1] & 255));
        int paper = Math.min(ink[pixel - flank] & 255, ink[pixel + flank] & 255);
        return core < 215 && paper - core >= 12;
    }


    private static boolean dyadRailPoint(byte[] gray, int width, int x, int y, int thickness) {
        return (gray[y * width + x] & 255) < 160
                && (gray[(y - thickness) * width + x] & 255) < 175
                && (gray[(y + thickness) * width + x] & 255) < 175;
    }

    private static boolean shaftRemnant(byte[] gray, int width, int x, int from, int to,
            int side, float gap, boolean faded) {
        int span = to - from;
        if (span < 1.5f * gap) return false;
        int endpoint = Math.max(3, Math.round(.55f * gap));
        int railHits = 0, hits = 0;
        for (int y = from; y < to; y++) {
            boolean ink = false;
            for (int scan = x - side; scan <= x + side; scan++)
                if ((gray[y * width + scan] & 255) < 175) {
                    ink = true;
                    break;
                }
            if (!ink) continue;
            hits++;
            if (faded ? to - y <= endpoint : y - from < endpoint) railHits++;
        }
        return hits >= span * (faded ? .48f : .55f)
                && railHits >= endpoint * .50f;
    }


    /** Additive opposed-pair proof requires the original heads' printed stem metadata. */
    static java.util.List<ScoreNoteEvent> markOpposed(java.util.List<ScoreNoteEvent> notes,
            java.util.List<Head> heads, byte[] gray, int width, int height) {
        var result = new java.util.ArrayList<>(notes);
        for (var pair : opposedPairs(notes, heads, gray, width, height, null)) {
            result.set(pair.first(), result.get(pair.first()).withCrossStaffBeam());
            result.set(pair.second(), result.get(pair.second()).withCrossStaffBeam());
        }
        return result;
    }

    record OpposedPair(int first, int second) {}

    /** Source-owned crossings on the lower pair of an expanded system. */
    static java.util.List<OpposedPair> bracedOpposedPairs(java.util.List<ScoreNoteEvent> notes,
            java.util.List<Head> heads, byte[] source, byte[] prepared, int width, int height,
            java.util.List<MeasureRegion> measures, java.util.List<MixedStaffBrace.SystemPair> braces) {
        if (source == null || prepared == null || source.length != (long) width * height
                || prepared.length != source.length) return java.util.List.of();
        var retained = MixedStaffBrace.retain(braces, measures);
        if (retained.isEmpty()) return java.util.List.of();
        var expanded = new java.util.BitSet(measures.size());
        for (var system : retained) {
            if (system.staffCount() == 3)
                expanded.set(system.firstMeasureIndex(), system.firstMeasureIndex() + system.measureCount());
        }
        if (expanded.isEmpty()) return java.util.List.of();
        var original = opposedPairs(notes, heads, source, width, height, expanded);
        if (original.isEmpty() || source == prepared) return original;
        var sameOwners = new java.util.HashSet<>(opposedPairs(notes, heads, prepared, width, height, expanded));
        return original.stream().filter(sameOwners::contains).toList();
    }

    private static java.util.List<OpposedPair> opposedPairs(java.util.List<ScoreNoteEvent> notes,
            java.util.List<Head> heads, byte[] gray, int width, int height, java.util.BitSet expanded) {
        if (notes.size() != heads.size()) throw new IllegalArgumentException("Head/event mismatch");
        // Other voices may interleave between the two literal owners of one beam.
        // Require unique opposed-stem partners rather than treating list adjacency as a voice.
        int[] partner = new int[notes.size()];
        java.util.Arrays.fill(partner, -1);
        boolean[] ambiguous = new boolean[notes.size()];
        var byMeasure = new java.util.LinkedHashMap<Integer, java.util.List<Integer>>();
        for (int i = 0; i < notes.size(); i++)
            if (pairCandidate(notes.get(i), expanded))
                byMeasure
                        .computeIfAbsent(
                                notes.get(i).measureIndex(), ignored -> new java.util.ArrayList<>())
                        .add(i);
        int remainingCalls = 4096; // Optional proof refuses excessive work; legacy results survive.
        for (var owners : byMeasure.values())
            for (int left = 0; left < owners.size(); left++) {
                int i = owners.get(left);
                for (int right = left + 1; right < owners.size(); right++) {
                    int j = owners.get(right);
                    var a = notes.get(i);
                    var b = notes.get(j);
                    if (!matchingOpposedValues(a, b)) continue;
                    var first = heads.get(i);
                    var second = heads.get(j);
                    if (expanded != null && (first == null || second == null)) continue;
                    float gap = (first.gap + second.gap) / 2;
                    if (!Float.isFinite(gap + first.x + first.y + second.x + second.y)
                            || gap < 2
                            || second.x <= first.x
                            || second.x - first.x < gap * 1.5f
                            || second.x - first.x > gap * 9
                            || Math.abs(second.y - first.y) < gap * 4) continue;
                    int direction = first.y > second.y ? 1 : -1;
                    if (a.stemDirection() != direction || b.stemDirection() != -direction) continue;
                    if (--remainingCalls < 0) return java.util.List.of();
                    if (!connected(gray, width, height, first.x, first.y, second.x, second.y, gap))
                        continue;
                    if (partner[i] >= 0) ambiguous[i] = true;
                    if (partner[j] >= 0) ambiguous[j] = true;
                    partner[i] = j;
                    partner[j] = i;
                }
            }
        var result = new java.util.ArrayList<OpposedPair>();
        for (int i = 0; i < notes.size(); i++) {
            int j = partner[i];
            if (j > i && !ambiguous[i] && !ambiguous[j] && partner[j] == i)
                result.add(new OpposedPair(i, j));
        }
        return result;
    }

    private static boolean pairCandidate(ScoreNoteEvent note, java.util.BitSet expanded) {
        if (expanded == null) return opposedSingleBeamValue(note);
        return eligibleOpposedNote(note) && note.staffCount() == 3
                && (note.staffIndex() == 1 || note.staffIndex() == 2) && expanded.get(note.measureIndex());
    }

    /** Supported literal opposed-stem values; this does not infer a connection. */
    static boolean opposedSingleBeamPair(ScoreNoteEvent a, ScoreNoteEvent b) {
        return opposedSingleBeamValue(a)
                && opposedSingleBeamValue(b)
                && matchingOpposedValues(a, b);
    }

    private static boolean matchingOpposedValues(ScoreNoteEvent a, ScoreNoteEvent b) {
        return a.measureIndex() == b.measureIndex()
                && a.staffIndex() != b.staffIndex()
                && a.kind() == ScoreNoteEvent.Kind.PITCHED
                && b.kind() == ScoreNoteEvent.Kind.PITCHED
                && a.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && b.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && a.beamCount() == 1
                && b.beamCount() == 1
                && a.unbeamedDurationBeats() == 0
                && b.unbeamedDurationBeats() == 0
                && a.augmentationDots() >= 0
                && a.augmentationDots() <= 2
                && a.augmentationDots() == b.augmentationDots()
                && a.tupletDivisor() == b.tupletDivisor()
                && a.tupletNormalNotes() == b.tupletNormalNotes()
                && a.stemDirection() != 0
                && a.stemDirection() == -b.stemDirection();
    }

    static boolean opposedSingleBeamValue(ScoreNoteEvent note) {
        return eligibleOpposedNote(note) && note.staffCount() == 2;
    }

    static boolean eligibleOpposedNote(ScoreNoteEvent note) {
        return note != null
                && note.measureIndex() >= 0
                && (note.articulations() & NoteOrnament.GRACE) == 0
                && note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.beamCount() == 1
                && note.unbeamedDurationBeats() == 0
                && note.augmentationDots() >= 0
                && note.augmentationDots() <= 2
                && note.stemDirection() != 0;
    }

    private static boolean hasProvedUnbeamedValue(ScoreNoteEvent note) {
        return note.beamCount()==0 && note.unbeamedDurationBeats()>=1;
    }

    static boolean connected(
            byte[] gray, int width, int height, float x1, float y1, float x2, float y2, float gap) {
        if (gray == null
                || gap < 2
                || x2 <= x1
                || Math.abs(y2 - y1) < gap * 4
                || x2 - x1 < gap * 1.5
                || x2 - x1 > gap * 9) return false;
        // Up-stems attach to the right of a head; down-stems to the left.
        boolean firstUp = y1 > y2;
        int stem1 = Math.round(x1 + (firstUp ? .6f : -.6f) * gap);
        int stem2 = Math.round(x2 + (firstUp ? -.6f : .6f) * gap);
        if (stem2 - stem1 < gap) return false;
        int top = Math.max(1, Math.round(Math.min(y1, y2) + gap * 2));
        int bottom = Math.min(height - 2, Math.round(Math.max(y1, y2) - gap * 2));
        if (CrossStaffBeamRaster.INDEX_SHAFT_ENDPOINTS) {
            if (CrossStaffBeamRaster.connectedStems(
                    gray, width, height, stem1, y1, stem2, y2, top, bottom, gap))
                return true;
        } else {
            for (int a = top; a <= bottom; a++) {
                if (!stem(gray, width, height, stem1, y1, a, gap)) continue;
                for (int b = Math.max(top, a - (int) (gap * 1.8));
                        b <= Math.min(bottom, a + (int) (gap * 1.8));
                        b++) {
                    if (!stem(gray, width, height, stem2, y2, b, gap)) continue;
                    int hits = 0, total = 0, thick = 0;
                    for (int x = stem1 + 3; x < stem2 - 2; x++) {
                        int y = Math.round(a + (b - a) * (x - stem1) / (float) (stem2 - stem1));
                        total++;
                        if (dark(gray, width, height, x, y, 1)) hits++;
                        if (dark(gray, width, height, x, y - 1, 0)
                                && dark(gray, width, height, x, y + 1, 0)) thick++;
                    }
                    if (total > 0 && hits >= total * .93 && thick >= total * .45
                            && BeamInkConnectivity.connected(gray,width,height,stem1,a,stem2,b,gap)) return true;
                }
            }
        }
        // A hand can cross into the neighbouring staff while both shafts remain
        // above their heads (or below both heads). Its beam is outside the head
        // interval, so the opposed-stem search cannot establish that connection.
        return sameDirection(gray, width, height, x1, y1, x2, y2, gap, true)
                || sameDirection(gray, width, height, x1, y1, x2, y2, gap, false);
    }

    private static boolean sameDirection(
            byte[] gray,
            int width,
            int height,
            float x1,
            float y1,
            float x2,
            float y2,
            float gap,
            boolean up) {
        if (Math.abs(y2 - y1) > gap * 24) return false;
        int stem1 = Math.round(x1 + (up ? .6f : -.6f) * gap);
        int stem2 = Math.round(x2 + (up ? .6f : -.6f) * gap);
        int top =
                Math.max(
                        1,
                        Math.round(
                                up ? Math.min(y1, y2) - gap * 6 : Math.max(y1, y2) + gap * 1.5f));
        int bottom =
                Math.min(
                        height - 2,
                        Math.round(
                                up ? Math.min(y1, y2) - gap * 1.5f : Math.max(y1, y2) + gap * 6));
        if (CrossStaffBeamRaster.INDEX_SHAFT_ENDPOINTS)
            return CrossStaffBeamRaster.connectedStems(
                    gray, width, height, stem1, y1, stem2, y2, top, bottom, gap);
        for (int a = top; a <= bottom; a++) {
            if (!stem(gray, width, height, stem1, y1, a, gap)) continue;
            for (int b = Math.max(top, a - (int) (gap * 1.8));
                    b <= Math.min(bottom, a + (int) (gap * 1.8));
                    b++) {
                if (!stem(gray, width, height, stem2, y2, b, gap)) continue;
                int hits = 0, total = 0, thick = 0;
                for (int x = stem1 + 3; x < stem2 - 2; x++) {
                    int y = Math.round(a + (b - a) * (x - stem1) / (float) (stem2 - stem1));
                    total++;
                    if (dark(gray, width, height, x, y, 1)) hits++;
                    if (dark(gray, width, height, x, y - 1, 0)
                            && dark(gray, width, height, x, y + 1, 0)) thick++;
                }
                if (total > 0 && hits >= total * .93 && thick >= total * .45
                        && BeamInkConnectivity.connected(gray,width,height,stem1,a,stem2,b,gap)) return true;
            }
        }
        return false;
    }

    private static boolean stem(byte[] gray, int w, int h, int x, float headY, int end, float gap) {
        int direction = end > headY ? 1 : -1;
        int start = Math.round(headY + direction * gap * .6f);
        int hits = 0, total = 0, blank = 0;
        for (int y = start; direction > 0 ? y < end : y > end; y += direction) {
            total++;
            if (dark(gray, w, h, x, y, 2)) {hits++;blank=0;}
            else if(++blank>Math.max(1,Math.round(gap*.16f)))return false;
        }
        return total >= gap * 1.4 && hits >= total * .92;
    }

    static boolean dark(byte[] gray, int w, int h, int x, int y, int radius) {
        if (y < 0 || y >= h) return false;
        for (int k = Math.max(0, x - radius); k <= Math.min(w - 1, x + radius); k++)
            if ((gray[y * w + k] & 255) < 150) return true;
        return false;
    }
}
