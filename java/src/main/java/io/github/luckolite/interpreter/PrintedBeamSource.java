// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Final-note raw beam intake. Uncertain ownership is retained as unknown, never isolated flags. */
public final class PrintedBeamSource {
    private PrintedBeamSource() {}

    static final class Limit extends RuntimeException {}

    static final class UnknownCarrier extends RuntimeException {
        UnknownCarrier(String message) {
            super(message);
        }
    }

    static final class Work {
        long remaining;

        Work(long n) {
            remaining = n;
        }

        void take(long n) {
            if (n < 0 || n > remaining) throw new Limit();
            remaining -= n;
        }
    }

    record Statistics(
            int heads,
            int bound,
            int bodies,
            int shaftOwners,
            int columns,
            int groups,
            int bridges,
            int hooks,
            int unbound,
            int rivals,
            String refusal,
            long geometryWork,
            int flagCandidates,
            int detachedColumns,
            long flagWork,
            boolean flagRefused) {}

    record Capture(
            ScoreBeamSource source,
            Statistics statistics,
            List<Map<String, Object>> diagnostics,
            List<Map<String, Object>> columns,
            List<ChordContact> chordContacts) {}

    record ChordContact(ScoreBeamSource.Column column, String memberDigest) {}
    static final String CHORD_CONTACT_ROUTE = "paired-raster-continuous-shaft";

    private record Lane(
            int id,
            PlayingTechniqueDetector.Staff staff,
            StaffPitchTrack track,
            PrintedCurveRuleInk ink,
            Map<Long, Optional<PrintedBeamRuleWitness.Witness>> witnesses,
            Map<Long, PrintedBeamLocalRuleInk> localInks) {}

    private record Binding(Lane lane, float bottom, float gap) {}

    private record Candidate(
            int owner,
            Binding binding,
            PrintedBeamShafts.Shaft shaft,
            float glyphGap,
            PrintedBeamShaftPixels.Certificate pixels,
            PrintedBeamShafts.Shaft envelope) {}

    private static final class Node {
        final int id, measure;
        Binding binding;
        boolean coreBinding;
        boolean stitched;
        final List<Candidate> candidates = new ArrayList<>();
        final List<Integer> owners = new ArrayList<>();
        boolean rival;

        Node(int id, int measure, Binding binding) {
            this.id = id;
            this.measure = measure;
            this.binding = binding;
        }
    }

    /** Same-capture optional evidence. No constructor accepts persisted beam values. */
    static final class CaretEvidence implements PrintedBeamGeometry.PrimaryObserver {
        private final ScorePageInterpretation source;
        private final byte[] raw, labels;
        private final int width, height, page;
        private final Thread thread = Thread.currentThread();
        private long remaining, bytes;
        private boolean failed, resolved, consumed;
        private PrintedBeamShaftPixels.Frame frame;
        private final IdentityHashMap<
                        FiniteRawBeamStrip.Proof,
                        IdentityHashMap<PrintedBeamGeometry.Column, Contact>>
                contacts = new IdentityHashMap<>();
        private final List<PrintedBeamGeometry.Primary> primaries = new ArrayList<>();
        private List<NoteArticulationDetector.Anchor> anchors = List.of();
        private List<Integer> singleRailOwners = List.of();
        private List<HeadBeam>[] owners;
        private int[] additions;
        private long legacyStorageQuota;
        private final long producerLimit, admissionLimit, storageLimit;

        private CaretEvidence(
                ScorePageInterpretation source,
                byte[] labels,
                byte[] raw,
                int width,
                int height,
                int page,
                long work,
                long bytes,
                long legacyBytes,
                long producerLimit,
                long admissionLimit,
                long storageLimit) {
            this.source = source;
            this.labels = labels;
            this.raw = raw;
            this.width = width;
            this.height = height;
            this.page = page;
            remaining = Math.min(1_000_000, work);
            this.bytes = Math.min(1_000_000, bytes);
            this.legacyStorageQuota = Math.min(512_000_000, legacyBytes);
            this.producerLimit = producerLimit;
            this.admissionLimit = admissionLimit;
            this.storageLimit = storageLimit;
        }

        private static final class Contact {
            int next, last;
            final List<PrintedBeamShaftPixels.Certificate> candidates;

            Contact(int first, int last, List<PrintedBeamShaftPixels.Certificate> candidates) {
                next = first;
                this.last = last;
                this.candidates = new ArrayList<>(candidates);
            }
        }

        private record HeadBeam(
                int owner,
                int left,
                int right,
                int start,
                int cap,
                int direction,
                int first,
                int last,
                int thickness,
                int rasterLow,
                int rasterHigh) {}

        public boolean take(long work, long storage) {
            if (failed
                    || thread != Thread.currentThread()
                    || work < 0
                    || storage < 0
                    || work > remaining
                    || storage > bytes) {
                failed = true;
                contacts.clear();
                primaries.clear();
                return false;
            }
            remaining -= work;
            bytes -= storage;
            return true;
        }

        private boolean same(
                ScorePageInterpretation score,
                byte[] labels,
                byte[] gray,
                int width,
                int height,
                int page) {
            return !failed
                    && thread == Thread.currentThread()
                    && source == score
                    && this.labels == labels
                    && raw == gray
                    && this.width == width
                    && this.height == height
                    && this.page == page;
        }

        private void bind(PrintedBeamShaftPixels.Frame frame) {
            if (!take(64, 64)) return;
            try {
                frame.check(source, raw, width, height, page);
                this.frame = frame;
            } catch (IllegalArgumentException invalid) {
                failed = true;
            }
        }

        public void contact(
                byte[] gray,
                int width,
                int height,
                PrintedBeamGeometry.Column shaft,
                FiniteRawBeamStrip.Proof proof,
                int top,
                int firstTop,
                int lastTop,
                int[] accepted,
                int count,
                int left,
                int low,
                int stride) {
            if (failed) return;
            if (raw != gray
                    || this.width != width
                    || this.height != height
                    || shaft.targets() == null
                    || shaft.targets().frame != frame) {
                failed = true;
                return;
            }
            var certificates = shaft.targets().certificates();
            if (!take(
                    128L + 8L * certificates.size() * (count + 1),
                    128L + 32L * certificates.size())) return;
            var columns = contacts.computeIfAbsent(proof, k -> new IdentityHashMap<>());
            Contact contact = columns.get(shaft);
            if (contact == null) {
                if (top != firstTop) {
                    failed = true;
                    return;
                }
                contact = new Contact(firstTop, lastTop, certificates);
                columns.put(shaft, contact);
            }
            if (contact.next != top || contact.last != lastTop) {
                failed = true;
                return;
            }
            for (int i = contact.candidates.size() - 1; i >= 0; i--) {
                var certificate = contact.candidates.get(i);
                boolean reached = false;
                for (int n = 0; n < count; n++) {
                    int slot = accepted[n], x = left + slot % stride, y = low + slot / stride;
                    if (certificate.has(x, y)) {
                        reached = true;
                        break;
                    }
                }
                if (!reached) contact.candidates.remove(i);
            }
            contact.next++;
        }

        public void primary(PrintedBeamGeometry.Primary proof) {
            if (!take(64, 64)) return;
            if (proof.raw != raw || proof.width != width || proof.height != height) {
                failed = true;
                return;
            }
            primaries.add(proof);
        }

        @SuppressWarnings("unchecked")
        private void resolve(
                List<PrintedSlurOwners.GeometryHead> heads,
                Binding[] bindings,
                List<Lane> lanes,
                Map<Integer, Node> byId) {
            if (!take(128L * heads.size() + 128, 128L * heads.size() + 256)) return;
            var list = new ArrayList<NoteArticulationDetector.Anchor>(heads.size());
            owners = (List<HeadBeam>[]) new List<?>[heads.size()];
            additions = new int[heads.size()];
            for (var head : heads) {
                int owner = head.owner();
                Binding binding = bindings[owner];
                Lane lane = binding == null ? null : binding.lane();
                if (owner != list.size()) {
                    failed = true;
                    return;
                }
                if (lane == null) {
                    double best = Double.POSITIVE_INFINITY;
                    for (var candidate : lanes) {
                        if (!take(16, 0)) return;
                        double d =
                                Math.abs(
                                        head.y()
                                                - (candidate.staff().top()
                                                                + candidate.staff().bottom())
                                                        * .5);
                        if (d < best) {
                            best = d;
                            lane = candidate;
                        }
                    }
                }
                if (lane == null) {
                    failed = true;
                    return;
                }
                list.add(
                        new NoteArticulationDetector.Anchor(
                                head.x(), head.y(), lane.staff().gap(), lane.id(), lane.track()));
                owners[owner] = new ArrayList<>();
            }
            anchors = List.copyOf(list);
            for (var primary : primaries)
                for (var column : new PrintedBeamGeometry.Column[] {primary.a, primary.b}) {
                    Node node = byId.get(column.id());
                    if (node == null || node.rival || column.direction() != -1) continue;
                    var columnContacts = contacts.get(primary.strip);
                    Contact contact = columnContacts == null ? null : columnContacts.get(column);
                    if (contact == null || contact.next != contact.last + 1) continue;
                    int index = column == primary.a ? 0 : primary.strip.columns().size() - 1;
                    var raster = primary.strip.rasterTops().get(index);
                    for (var certificate : contact.candidates) {
                        if (!take(
                                128L
                                        + 32L * node.candidates.size()
                                        + 16L * certificate.shaft.columns().size(),
                                192)) return;
                        Candidate candidate = null;
                        for (var actual : node.candidates)
                            if (actual.pixels() == certificate) candidate = actual;
                        if (candidate == null
                                || certificate.frame != frame
                                || !node.owners.contains(candidate.owner())) continue;
                        var shaft = certificate.shaft;
                        boolean terminal = false;
                        for (var end : shaft.columns())
                            if (certificate.has(end.x(), end.endY())
                                    && end.endY() >= raster.low()
                                    && end.endY() <= raster.high() + primary.strip.thickness() - 1)
                                terminal = true;
                        if (!terminal) continue;
                        owners[candidate.owner()].add(
                                new HeadBeam(
                                        candidate.owner(),
                                        shaft.left(),
                                        shaft.right(),
                                        shaft.startY(),
                                        shaft.endY(),
                                        shaft.direction(),
                                        primary.a.right() + 2,
                                        primary.b.left() - 2,
                                        primary.strip.thickness(),
                                        raster.low(),
                                        raster.high()));
                    }
                }
            // Drop all certificates, bindings, carrier caches and geometry objects before rerun.
            contacts.clear();
            primaries.clear();
            resolved = true;
        }

        private boolean ready() {
            if (failed || !resolved) return false;
            for (int i = 0; i < owners.length; i++)
                if (!owners[i].isEmpty()
                        && (source.notes().get(i).articulations() & NoteArticulation.ARTICULATIONS)
                                == 0) return true;
            return false;
        }

        List<NoteArticulationDetector.Anchor> anchors() {
            return anchors;
        }

        boolean inputs(
                byte[] labels,
                byte[] raw,
                int width,
                int height,
                List<NoteArticulationDetector.Anchor> notes) {
            return resolved
                    && !failed
                    && this.labels == labels
                    && this.raw == raw
                    && this.width == width
                    && this.height == height
                    && anchors == notes
                    && thread == Thread.currentThread();
        }

        int[] currentBits() {
            if (!take(8L * source.notes().size() + 32, 4L * source.notes().size() + 32))
                return new int[0];
            int[] bits = new int[source.notes().size()];
            for (int i = 0; i < bits.length; i++)
                bits[i] = source.notes().get(i).articulations() & NoteArticulation.ARTICULATIONS;
            return bits;
        }

        boolean proves(
                int owner,
                NoteArticulationDetector.Anchor note,
                int left,
                int top,
                int right,
                int bottom) {
            if (!resolved
                    || failed
                    || owner < 0
                    || owner >= anchors.size()
                    || anchors.get(owner) != note
                    || thread != Thread.currentThread()) return false;
            float gap = note.gap();
            double x = (left + right) * .5, y = (top + bottom) * .5, dy = (note.y() - y) / gap;
            if (dy < .7 || dy > 8 || Math.abs(x - note.x()) > gap * .7) return false;
            if (!take(32L + 32L * owners[owner].size(), 0)) return false;
            for (var proof : owners[owner]) {
                int separation = proof.cap - bottom, head = Math.round(note.y() - gap * .3f);
                int thickness = Math.max(3, (int) Math.ceil(gap * .25f)),
                        reach = Math.max(4, Math.round(gap * 1.5f));
                if (proof.direction != -1
                        || separation < Math.max(1, Math.round(gap * .25f))
                        || separation > Math.round(gap * 2.5f)
                        || head - proof.cap < gap * 3
                        || proof.thickness < thickness) continue;
                if (proof.right - proof.first < reach && proof.last - proof.left < reach) continue;
                if (NoteArticulationDetector.ownedCaretBeyond(
                        raw,
                        width,
                        height,
                        note,
                        proof.left,
                        proof.right,
                        proof.cap,
                        thickness,
                        separation,
                        this)) return true;
                if (failed) return false;
            }
            return false;
        }

        boolean sameAttack(int a, int b) {
            return ScoreTechniqueChange.attackOf(source.notes().get(a))
                    .equals(ScoreTechniqueChange.attackOf(source.notes().get(b)));
        }

        void claim(int owner) {
            if (failed
                    || owner < 0
                    || owner >= additions.length
                    || !take(16L * anchors.size() + 64, 0)) return;
            var head = anchors.get(owner);
            for (int i = 0; i < anchors.size(); i++)
                if (anchors.get(i).staff() == head.staff()
                        && Math.abs(anchors.get(i).x() - head.x()) < head.gap() * .45f
                        && sameAttack(owner, i)) additions[i] |= NoteArticulation.MARCATO;
        }

        void discard() {
            failed = true;
            if (additions != null) Arrays.fill(additions, 0);
            contacts.clear();
            primaries.clear();
        }

        private ScorePageInterpretation apply(
                ScorePageInterpretation score,
                byte[] labels,
                byte[] gray,
                int width,
                int height,
                int page) {
            if (!same(score, labels, gray, width, height, page) || !ready() || consumed)
                return score;
            consumed = true;
            long area = (long) width * height;
            // Deterministic conservative storage admission charge, not a physical heap
            // allocation or a Runtime.freeMemory threshold. Existing consumer helpers
            // retain their input/allocation limits. One rerun consumes this quota once.
            // The separate proof book and the caret-stage8M byte ledger are unchanged.
            long capacity = 64L * area + 4096L * source.notes().size() + 8_000_000;
            if (area > 20_000_000 || capacity > legacyStorageQuota) return score;
            legacyStorageQuota -= capacity;
            int[] current = currentBits();
            if (current.length != anchors.size()) return score;
            NoteArticulationDetector.detectOwnedCarets(
                    labels,
                    gray,
                    width,
                    height,
                    anchors,
                    current,
                    this,
                    producerLimit,
                    admissionLimit,
                    storageLimit);
            if (failed) return score;
            if (!take(64L * source.notes().size() + 128, 64L * source.notes().size() + 256))
                return score;
            var notes = new ArrayList<ScoreNoteEvent>(source.notes());
            boolean changed = false;
            for (int i = 0; i < notes.size(); i++)
                if (additions[i] != 0
                        && (notes.get(i).articulations() & NoteArticulation.ARTICULATIONS) == 0) {
                    notes.set(
                            i,
                            notes.get(i)
                                    .withArticulations(
                                            notes.get(i).articulations() | additions[i]));
                    changed = true;
                }
            // This producer only adds MARCATO to the same ordered notes; retain the
            // already-bound clock context. Generic note edits still invalidate it.
            return changed
                    ? score.withNotes(
                                    notes,
                                    java.util.stream.IntStream.range(0, notes.size())
                                            .boxed()
                                            .toList())
                            .withClockContextSource(score.clockContextSource())
                    : score;
        }
    }

    public static ScorePageInterpretation apply(
            ScorePageInterpretation score,
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<PlayingTechniqueDetector.Staff> staffs,
            int physicalPage) {
        return applyWithCaretLimits(
                score,
                labels,
                gray,
                width,
                height,
                staffs,
                physicalPage,
                1_000_000,
                1_000_000,
                512_000_000,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE);
    }

    static ScorePageInterpretation apply(
            ScorePageInterpretation score,
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<PlayingTechniqueDetector.Staff> staffs,
            int physicalPage,
            PrintedPhraseEndpoints.Pending pending) {
        return apply(score, labels, gray, width, height, staffs, physicalPage, pending, List.of(), null);
    }

    static ScorePageInterpretation apply(
            ScorePageInterpretation score, byte[] labels, byte[] gray, int width, int height,
            List<PlayingTechniqueDetector.Staff> staffs, int physicalPage, PrintedPhraseEndpoints.Pending pending,
            List<List<SelectedMeasureOrigins.PhysicalMember>> physicalSystems, byte[] original) {
        return apply(score, labels, gray, width, height, staffs, physicalPage, pending, physicalSystems, original,
                new ArrayList<>());
    }

    static ScorePageInterpretation apply(
            ScorePageInterpretation score, byte[] labels, byte[] gray, int width, int height,
            List<PlayingTechniqueDetector.Staff> staffs, int physicalPage, PrintedPhraseEndpoints.Pending pending,
            List<List<SelectedMeasureOrigins.PhysicalMember>> physicalSystems, byte[] original,
            List<ChordContact> contacts) {
        return applyWithCaretLimits(
                score,
                labels,
                gray,
                width,
                height,
                staffs,
                physicalPage,
                1_000_000,
                1_000_000,
                512_000_000,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                pending, physicalSystems, original, contacts);
    }

    static ScorePageInterpretation applyWithCaretLimits(
            ScorePageInterpretation score,
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<PlayingTechniqueDetector.Staff> staffs,
            int physicalPage,
            long proofWork,
            long proofBytes,
            long legacyBytes,
            long producerLimit,
            long admissionLimit,
            long storageLimit) {
        return applyWithCaretLimits(
                score,
                labels,
                gray,
                width,
                height,
                staffs,
                physicalPage,
                proofWork,
                proofBytes,
                legacyBytes,
                producerLimit,
                admissionLimit,
                storageLimit,
                null, List.of(), null, new ArrayList<>());
    }

    private static ScorePageInterpretation applyWithCaretLimits(
            ScorePageInterpretation score,
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<PlayingTechniqueDetector.Staff> staffs,
            int physicalPage,
            long proofWork,
            long proofBytes,
            long legacyBytes,
            long producerLimit,
            long admissionLimit,
            long storageLimit,
            PrintedPhraseEndpoints.Pending pending,
            List<List<SelectedMeasureOrigins.PhysicalMember>> physicalSystems, byte[] original,
            List<ChordContact> contacts) {
        if (score == null || physicalPage < 0) return score;
        if (!score.beamSource().groups().isEmpty()
                || !score.beamSource().detachedColumns().isEmpty()) return score;
        CaretEvidence evidence =
                new CaretEvidence(
                        score,
                        labels,
                        gray,
                        width,
                        height,
                        physicalPage,
                        proofWork,
                        proofBytes,
                        legacyBytes,
                        producerLimit,
                        admissionLimit,
                        storageLimit);
        Capture result =
                capture(
                        score,
                        labels,
                        gray,
                        width,
                        height,
                        staffs,
                        physicalPage,
                        8_000_000,
                        256_000_000,
                        64_000_000,
                        evidence, physicalSystems, original);
        if ("budget".equals(result.statistics().refusal()) && !denseUnclaimedPage(score))
            return recoverSystems(score, labels, gray, width, height, staffs, physicalPage);
        if (!result.statistics().refusal().isEmpty()) return score;
        contacts.addAll(result.chordContacts());
        var heads =
                PrintedSlurContext.geometryHeads(score.notes(), score.measures(), width, height);
        var closed =
                ClosedCrossStaffBeamGroups.capture(
                        heads,
                        gray,
                        labels,
                        width,
                        height,
                        staffs,
                        score.measures(),
                        score.notes(),
                        result.source());
        var applied =
                evidence.apply(score, labels, gray, width, height, physicalPage)
                        .withBeamSource(result.source());
        if (closed.matches(gray, labels, width, height, applied.measures(), applied.notes()))
            applied = applied.withBeamSource(closed.source());
        var completed =
                PrintedPhraseEndpoints.complete(
                        applied,
                        pending,
                        result,
                        gray,
                        labels,
                        width,
                        height,
                        staffs,
                        physicalPage,
                        closed,
                        heads);
        return BeamSubdivisionConsensus.applyConfirmedSingles(closed.project(completed), evidence.singleRailOwners);
    }

    static boolean denseUnclaimedPage(ScorePageInterpretation score) {
        return score.notes().size() >= 600 && score.beamSource().groups().isEmpty()
                && score.beamSource().detachedColumns().isEmpty();
    }

    /** A late dense-page pass can contribute beam facts without replacing existing ownership. */
    static ScorePageInterpretation recoverDensePage(ScorePageInterpretation score, byte[] labels,
            byte[] gray, int width, int height, List<PlayingTechniqueDetector.Staff> staffs, int page) {
        var capture = capture(score, labels, gray, width, height, staffs, page, 16_000_000, 256_000_000);
        if ("budget".equals(capture.statistics().refusal()))
            return recoverSystems(score, labels, gray, width, height, staffs, page);
        if (!capture.statistics().refusal().isEmpty() || capture.source().groups().isEmpty()) return score;
        var existing = score.beamSource();
        var merged = supplement(existing, capture.source(), page);
        return merged == existing ? score : score.withBeamSource(merged);
    }

    // Keep each printed system intact. A refusal on one strip must not discard
    // independently verified groups elsewhere or turn orphan shafts into flags.
    static ScorePageInterpretation recoverSystems(ScorePageInterpretation score, byte[] labels,
            byte[] gray, int width, int height, List<PlayingTechniqueDetector.Staff> staffs, int page) {
        var notes = score.notes();
        var measures = score.measures();
        if (notes.size() > 4096 || measures.size() < 2) return score;
        int[] system = new int[measures.size()];
        for (int m = 1; m < measures.size(); m++)
            system[m] = system[m - 1] + (measures.get(m).startsSystemAfter(measures.get(m - 1)) ? 1 : 0);
        var strips = new ArrayList<List<Integer>>();
        int previous = -1;
        for (int i = 0; i < notes.size(); i++) {
            int m = notes.get(i).measureIndex();
            if (m < 0 || m >= measures.size() || system[m] < previous) return score;
            if (system[m] != previous) {
                strips.add(new ArrayList<>());
                previous = system[m];
            }
            strips.get(strips.size() - 1).add(i);
        }
        if (strips.size() < 2 || strips.size() > 32) return score;
        var groups = new ArrayList<ScoreBeamSource.Group>();
        // Pack whole systems up to the target. Leave at least one system
        // for a separate attempt, with at most six captures per page.
        int target = Math.max(160, (notes.size() + 5) / 6);
        for (int start = 0; start < strips.size();) {
            int stop = start == 0 ? strips.size() - 1 : strips.size();
            var owners = new ArrayList<Integer>();
            do {
                owners.addAll(strips.get(start++));
            } while (start < stop && owners.size() < target);
            if (owners.size() < 2) continue;
            var local = new ScorePageInterpretation(measures, owners.stream().map(notes::get).toList());
            var part = capture(local, labels, gray, width, height, staffs, page, 8_000_000, 256_000_000);
            if (!part.statistics().refusal().isEmpty()) continue;
            for (var group : part.source().groups()) {
                var columns = new ArrayList<ScoreBeamSource.Column>();
                for (var column : group.columns()) {
                    var members = new ArrayList<ScoreBeamSource.Anchor>();
                    for (var member : column.members())
                        members.add(new ScoreBeamSource.Anchor(page, owners.get(member.noteIndex())));
                    columns.add(new ScoreBeamSource.Column(members));
                }
                String id = "printed-beam:" + page + ":" + columns.get(0).members().get(0).noteIndex();
                groups.add(new ScoreBeamSource.Group(id, columns, group.bridges(), group.hooks(), group.tupletMark()));
            }
        }
        if (groups.isEmpty()) return score;
        var source = ScoreBeamSource.capture(page, notes.size(), groups, List.of());
        var merged = supplement(score.beamSource(), source, page);
        return merged == score.beamSource() ? score : score.withBeamSource(merged);
    }


    static ScoreBeamSource supplement(ScoreBeamSource existing, ScoreBeamSource recovered, int page) {
        recovered.validateNoteCount(existing.noteOrigins().size());
        var groups = new ArrayList<>(existing.groups());
        var origins = new ArrayList<>(existing.noteOrigins());
        var claimed = new HashSet<ScoreBeamSource.Anchor>();
        var ambiguous = new HashSet<ScoreBeamSource.Anchor>();
        var usedOrigins = new HashSet<ScoreBeamSource.Anchor>();
        var ids = new HashSet<String>();
        int next = 0;
        for (var origin : origins) {
            if (origin.isEmpty()) continue;
            var anchor = origin.get();
            if (!usedOrigins.add(anchor)) ambiguous.add(anchor);
            if (anchor.pageIndex() == page) next = Math.max(next, anchor.noteIndex() + 1);
        }
        var occupied = new ArrayList<>(existing.detachedColumns());
        for (var group : groups) {
            ids.add(group.id());
            occupied.addAll(group.columns());
        }
        for (var column : occupied) for (var anchor : column.members()) {
            claimed.add(anchor);
            if (anchor.pageIndex() == page) next = Math.max(next, anchor.noteIndex() + 1);
        }
        for (var group : recovered.groups()) {
            if (ids.contains(group.id())) continue;
            var owners = group.columns().stream().flatMap(c -> c.members().stream())
                    .map(ScoreBeamSource.Anchor::noteIndex).toList();
            if (owners.stream().anyMatch(i -> origins.get(i).filter(a -> a.pageIndex() != page
                    || claimed.contains(a) || ambiguous.contains(a)).isPresent())) continue;
            if (next + owners.size() > ScoreBeamSource.MAX_NOTES) break;
            var columns = new ArrayList<ScoreBeamSource.Column>();
            for (var column : group.columns()) {
                var members = new ArrayList<ScoreBeamSource.Anchor>();
                for (var captured : column.members()) {
                    int i = captured.noteIndex();
                    var anchor = origins.get(i).orElse(null);
                    if (anchor == null) {
                        anchor = new ScoreBeamSource.Anchor(page, next++);
                        origins.set(i, Optional.of(anchor));
                    }
                    members.add(anchor);
                    claimed.add(anchor);
                }
                columns.add(new ScoreBeamSource.Column(members));
            }
            groups.add(new ScoreBeamSource.Group(group.id(), columns, group.bridges(), group.hooks(), group.tupletMark()));
            ids.add(group.id());
        }
        return groups.size() == existing.groups().size() ? existing
                : new ScoreBeamSource(groups, existing.detachedColumns(), origins);
    }

    /**
     * Extends a physical group through a boundary or a separately stemmed
     * sustained head only when the beam core runs unbroken between its shafts.
     */
    private static List<PrintedBeamGeometry.Group> retainStraightBeamExtensions(
            List<PrintedBeamGeometry.Group> observed, Set<Integer> unlinked,
            List<PrintedBeamGeometry.Column> columns, Map<Integer, Node> nodes,
            List<ScoreNoteEvent> notes, byte[] ink, int width, int height) {
        var groups = new ArrayList<>(observed);
        var membership = new HashMap<Integer, Integer>();
        for (int i = 0; i < groups.size(); i++)
            for (int id : groups.get(i).columns()) membership.put(id, i);
        var lanes = new LinkedHashMap<Integer, List<PrintedBeamGeometry.Column>>();
        for (var column : columns)
            if (column.staffCount() == 1 && nodes.get(column.id()).owners.size() == 1)
                lanes.computeIfAbsent(2 * nodes.get(column.id()).binding.lane().id()
                        + (column.direction() == 1 ? 1 : 0), key -> new ArrayList<>()).add(column);
        int remaining = 64;
        for (var lane : lanes.values()) {
            lane.sort(Comparator.comparingInt(PrintedBeamGeometry.Column::left));
            for (int i = 1; i < lane.size() && remaining > 0; i++) {
                var a = lane.get(i - 1);
                var b = lane.get(i);
                if (a.measure() != b.measure() || a.direction() != b.direction()) continue;
                var na = nodes.get(a.id());
                var nb = nodes.get(b.id());
                var first = notes.get(na.owners.get(0));
                var second = notes.get(nb.owners.get(0));
                if (first.crossStaffBeam() || second.crossStaffBeam() || first.followingRestBeats() != 0
                        || second.leadingRestBeats() != 0 || first.stemDirection() != -a.direction()
                        || second.stemDirection() != -b.direction()
                        || (first.articulations() & NoteOrnament.GRACE) != 0
                        || (second.articulations() & NoteOrnament.GRACE) != 0) continue;
                Integer leftGroup = membership.get(a.id());
                Integer rightGroup = membership.get(b.id());
                if (leftGroup != null && rightGroup != null) continue;
                float gap = (float) ((a.gap() + b.gap()) * .5);
                float distance = b.left() - a.right();
                if (gap < 10 || gap > 26 || distance < gap * 1.3f || distance > gap * 4.6f
                        || Math.abs(a.cap() - b.cap()) > distance * .18f) continue;

                boolean dots = first.beamCount() == 1 && second.beamCount() == 1
                        && first.augmentationDots() == 1 && second.augmentationDots() == 1
                        && leftGroup == null && rightGroup == null && !nb.rival;
                boolean towardsDot = leftGroup != null && !na.rival && rightGroup == null && !nb.rival
                        && first.beamCount() == 2 && first.augmentationDots() == 0
                        && second.beamCount() == 1 && second.augmentationDots() == 1
                        && groups.get(leftGroup).columns().get(groups.get(leftGroup).columns().size() - 1) == a.id();
                boolean fromSustain = leftGroup == null && na.rival && rightGroup != null && !nb.rival
                        && a.direction() == 1 && first.beamCount() == 2 && second.beamCount() == 2
                        && first.augmentationDots() == 0 && second.augmentationDots() == 0
                        && groups.get(rightGroup).columns().get(0) == b.id();
                if (!dots && !towardsDot && !fromSustain) continue;
                if (na.rival && !independentSustain(first, a, gap, columns, nodes, notes)) continue;
                remaining--;
                int ax = (a.left() + a.right()) / 2, bx = (b.left() + b.right()) / 2;
                if (!straightDarkRail(ink, width, height, a, b, ax, bx, gap, .19f)) continue;
                if (fromSustain && !straightDarkRail(ink, width, height, a, b, ax, bx, gap, .82f))
                    continue;
                if (dots) {
                    int at = groups.size();
                    groups.add(new PrintedBeamGeometry.Group(List.of(a.id(), b.id()), List.of(1), List.of()));
                    membership.put(a.id(), at);
                    membership.put(b.id(), at);
                } else {
                    int at = towardsDot ? leftGroup : rightGroup;
                    var old = groups.get(at);
                    var owners = new ArrayList<>(old.columns());
                    var bridges = new ArrayList<>(old.bridges());
                    var hooks = new ArrayList<>(old.hooks());
                    if (towardsDot) {
                        owners.add(b.id());
                        bridges.add(1);
                        if (hooks.stream().noneMatch(hook -> hook.columnId() == a.id() && hook.level() == 2)
                                && straightStub(ink, width, height, a, b, ax, bx, gap, 1))
                            hooks.add(new PrintedBeamGeometry.Hook(a.id(), 2, 1));
                        membership.put(b.id(), at);
                    } else {
                        owners.add(0, a.id());
                        bridges.add(0, 3);
                        hooks.removeIf(hook -> hook.columnId() == b.id() && hook.level() <= 2);
                        membership.put(a.id(), at);
                    }
                    groups.set(at, new PrintedBeamGeometry.Group(owners, bridges, hooks));
                }
                unlinked.remove(a.id());
                unlinked.remove(b.id());
            }
        }
        retainTerminalBeamlets(groups, columns, nodes, notes, ink, width, height);
        retainStrongSecondaryRails(groups, columns, nodes, notes, ink, width, height);
        retainIsolatedSecondaryHooks(groups, columns, nodes, notes, ink, width, height);
        return groups;
    }

    /** A terminal sixteenth after two eighths owns an isolated inward secondary stub. */
    private static void retainTerminalBeamlets(List<PrintedBeamGeometry.Group> groups,
            List<PrintedBeamGeometry.Column> columns, Map<Integer, Node> nodes,
            List<ScoreNoteEvent> notes, byte[] ink, int width, int height) {
        var shafts = new HashMap<Integer, PrintedBeamGeometry.Column>();
        for (var column : columns) shafts.put(column.id(), column);
        for (int i = 0; i < groups.size(); i++) {
            var group = groups.get(i);
            if (group.columns().size() != 3 || !group.bridges().equals(List.of(1, 1))
                    || !group.hooks().isEmpty()) continue;
            var entries = group.columns().stream().map(shafts::get).toList();
            if (entries.stream().anyMatch(column -> column.staffCount() != 1
                    || nodes.get(column.id()).owners.size() != 1)) continue;
            var values = entries.stream().map(column -> notes.get(nodes.get(column.id()).owners.get(0))).toList();
            if (values.get(0).beamCount() != 1 || values.get(1).beamCount() != 1
                    || values.get(2).beamCount() != 2 || values.stream().anyMatch(note ->
                            note.augmentationDots() != 0 || note.crossStaffBeam()
                                    || (note.articulations() & NoteOrnament.GRACE) != 0)) continue;
            var a = entries.get(1);
            var b = entries.get(2);
            float gap = (float) ((a.gap() + b.gap()) * .5);
            int ax = (a.left() + a.right()) / 2, bx = (b.left() + b.right()) / 2;
            if (a.direction() != b.direction() || gap < 10 || gap > 26
                    || bx - ax > gap * 3.7f || bx - ax < gap * 1.75f
                    || Math.abs(a.cap() - b.cap()) > (bx - ax) * .15f
                    || !straightDarkRail(ink, width, height, a, b, ax, bx, gap, .19f)
                    || !straightStub(ink, width, height, a, b, ax, bx, gap, -1)) continue;
            groups.set(i, new PrintedBeamGeometry.Group(group.columns(), group.bridges(),
                    List.of(new PrintedBeamGeometry.Hook(b.id(), 2, -1))));
        }
    }

    /** Recover a second rail only where both independently dark strips remain separated. */
    private static void retainStrongSecondaryRails(List<PrintedBeamGeometry.Group> groups,
            List<PrintedBeamGeometry.Column> columns, Map<Integer, Node> nodes,
            List<ScoreNoteEvent> notes, byte[] ink, int width, int height) {
        var shafts = new HashMap<Integer, PrintedBeamGeometry.Column>();
        for (var column : columns) shafts.put(column.id(), column);
        int remaining = 64;
        for (int i = 0; i < groups.size() && remaining > 0; i++) {
            var group = groups.get(i);
            var bridges = group.bridges();
            if (bridges.contains(7)) continue;
            for (int j = 0; j < bridges.size() && remaining > 0; j++) {
                if (bridges.get(j) != 1) continue;
                var a = shafts.get(group.columns().get(j));
                var b = shafts.get(group.columns().get(j + 1));
                if (a.maximumRails() != 2 || b.maximumRails() != 2 || a.direction() != b.direction()
                        || !ordinaryBeamColumn(a, nodes, notes) || !ordinaryBeamColumn(b, nodes, notes)
                        || group.hooks().stream().anyMatch(hook -> hook.level() == 2
                                && (hook.columnId() == a.id() || hook.columnId() == b.id()))) continue;
                float gap = (float) ((a.gap() + b.gap()) * .5);
                int ax = (a.left() + a.right()) / 2, bx = (b.left() + b.right()) / 2;
                if (gap < 10 || gap > 26 || bx - ax < 1.3f * gap || bx - ax > 9 * gap
                        || Math.abs(a.cap() - b.cap()) > (bx - ax) * .25f) continue;
                remaining--;
                if (!straightDarkRail(ink, width, height, a, b, ax, bx, gap, .19f)
                        || !straightDarkRail(ink, width, height, a, b, ax, bx, gap, .94f)
                        || !separatedBeamRails(ink, width, height, a, b, ax, bx, gap))
                    continue;
                if (bridges == group.bridges()) bridges = new ArrayList<>(bridges);
                bridges.set(j, 3);
            }
            if (bridges != group.bridges())
                groups.set(i, new PrintedBeamGeometry.Group(group.columns(), bridges, group.hooks()));
        }
    }

    private static boolean separatedBeamRails(byte[] ink, int width, int height,
            PrintedBeamGeometry.Column a, PrintedBeamGeometry.Column b, int ax, int bx, float gap) {
        int clear = 0;
        for (int x = ax + 2; x <= bx - 2; x++)
            if (!darkBeamCore(ink, width, height, a, b, ax, bx, x, gap * .56f, 2)) clear++;
        return clear >= (bx - ax - 3) * .68f;
    }

    /** Retain a short secondary hook after the primary rail and both shafts were proved. */
    private static void retainIsolatedSecondaryHooks(List<PrintedBeamGeometry.Group> groups,
            List<PrintedBeamGeometry.Column> columns, Map<Integer, Node> nodes,
            List<ScoreNoteEvent> notes, byte[] ink, int width, int height) {
        var shafts = new HashMap<Integer, PrintedBeamGeometry.Column>();
        for (var column : columns) shafts.put(column.id(), column);
        int remaining = 64;
        for (int i = 0; i < groups.size() && remaining > 0; i++) {
            var group = groups.get(i);
            var bridges = group.bridges();
            List<PrintedBeamGeometry.Hook> candidates = null;
            for (int j = 0; j < bridges.size() && remaining > 0; j++) {
                if (bridges.get(j) != 1) continue;
                var a = shafts.get(group.columns().get(j));
                var b = shafts.get(group.columns().get(j + 1));
                int side = a.maximumRails() == 2 && b.maximumRails() == 1 ? 1
                        : a.maximumRails() == 1 && b.maximumRails() == 2 ? -1 : 0;
                if (side == 0 || a.direction() != b.direction()
                        || !ordinaryBeamColumn(a, nodes, notes) || !ordinaryBeamColumn(b, nodes, notes))
                    continue;
                var end = side > 0 ? a : b;
                int opposite = j - side;
                if (opposite >= 0 && opposite < bridges.size() && (bridges.get(opposite) & 2) != 0
                        || group.hooks().stream().anyMatch(hook -> hook.columnId() == end.id()
                                && hook.level() == 2)) continue;
                float gap = (float) ((a.gap() + b.gap()) * .5);
                int ax = (a.left() + a.right()) / 2, bx = (b.left() + b.right()) / 2;
                if (gap < 10 || gap > 26 || bx - ax < gap * 1.65f || bx - ax > gap * 11.5f
                        || Math.abs(a.cap() - b.cap()) > (bx - ax) * .27f) continue;
                remaining--;
                if (!straightDarkRail(ink, width, height, a, b, ax, bx, gap, .19f)
                        || !straightStub(ink, width, height, a, b, ax, bx, gap, side, 1.35f,
                                Math.round(gap * .27f))) continue;
                if (candidates == null) candidates = new ArrayList<>();
                candidates.add(new PrintedBeamGeometry.Hook(end.id(), 2, side));
            }
            if (candidates == null) continue;
            var hooks = new ArrayList<>(group.hooks());
            for (var hook : candidates)
                if (candidates.stream().filter(item -> item.columnId() == hook.columnId()).limit(2).count() == 1)
                    hooks.add(hook);
            if (hooks.size() != group.hooks().size())
                groups.set(i, new PrintedBeamGeometry.Group(group.columns(), bridges, hooks));
        }
    }

    /** Reuse the selected primary's exact footprint to check beside each marcato shaft. */
    private static List<Integer> clearSingleRailOwners(List<PrintedBeamGeometry.Group> groups,
            List<PrintedBeamGeometry.Column> columns, Map<Integer, Node> nodes, List<ScoreNoteEvent> notes,
            List<PrintedBeamGeometry.Primary> primaries, byte[] ink, int width, int height) {
        var shafts = new HashMap<Integer, PrintedBeamGeometry.Column>();
        for (var column : columns) shafts.put(column.id(), column);
        var links = new HashMap<Long, PrintedBeamGeometry.Primary>();
        for (var proof : primaries) links.put(beamPairKey(proof.a, proof.b), proof);
        var confirmed = new ArrayList<Integer>();
        var work = new Work(2_000_000);
        try {
            for (var group : groups) {
                var ids = group.columns();
                if (ids.size() < 3 || group.bridges().stream().anyMatch(mask -> mask != 1)
                        || !group.hooks().isEmpty()) continue;
                for (int i = 0; i < ids.size(); i++) {
                    var column = shafts.get(ids.get(i));
                    var node = nodes.get(column.id());
                    if (node.rival || node.owners.size() != 1 || column.maximumRails() != 2
                            || !ordinaryBeamColumn(column, nodes, notes)) continue;
                    int owner = node.owners.get(0);
                    if ((notes.get(owner).articulations() & NoteArticulation.MARCATO) == 0) continue;
                    var left = i == 0
                            ? links.get(beamPairKey(column, shafts.get(ids.get(i + 1))))
                            : links.get(beamPairKey(shafts.get(ids.get(i - 1)), column));
                    var right = i == ids.size() - 1 ? left
                            : links.get(beamPairKey(column, shafts.get(ids.get(i + 1))));
                    if (clearSecondarySlot(left, column, -1, ink, width, height, work)
                            && clearSecondarySlot(right, column, 1, ink, width, height, work)) confirmed.add(owner);
                }
            }
        } catch (Limit exhausted) {
            return List.copyOf(confirmed);
        }
        return List.copyOf(confirmed);
    }

    private static long beamPairKey(PrintedBeamGeometry.Column a, PrintedBeamGeometry.Column b) {
        return (long) a.id() << 32 | b.id();
    }

    private static boolean clearSecondarySlot(PrintedBeamGeometry.Primary primary,
            PrintedBeamGeometry.Column root, int side, byte[] ink, int width, int height, Work work) {
        if (primary == null) return false;
        var a = primary.a;
        var b = primary.b;
        double gap = (a.gap() + b.gap()) * .5;
        if (gap < 8 || gap > 26 || primary.strip.thickness() < gap * .28
                || b.left() - a.right() < gap * 1.3 || a.direction() != b.direction()) return false;
        int boundary = side < 0 ? root.left() : root.right();
        int from = Math.max(2, (int) Math.round(gap * .19)), to = (int) Math.round(gap * 1.10);
        int minimum = Math.max(2, (int) Math.ceil(gap * .18));
        int first = a.right() + 2;
        var tops = primary.strip.rasterTops();
        for (int distance = from; distance <= to; distance++) {
            int x = boundary + side * distance;
            if (x < 0 || x >= width) return false;
            int cap = (int) Math.round(a.cap()
                    + (x - a.right()) * (b.cap() - a.cap()) / (double) (b.left() - a.right()));
            int index = x - first;
            var primaryTop = index >= 0 && index < tops.size() ? tops.get(index) : null;
            if (primaryTop != null && primaryTop.high() - primaryTop.low() > 1) return false;
            int contiguous = 0;
            for (int depth = (int) Math.floor(gap * .42); depth <= Math.ceil(gap * 1.58); depth++) {
                int y = cap - depth * root.direction();
                if (y < 0 || y >= height) return false;
                work.take(1);
                if (primaryTop != null && y >= primaryTop.low()
                        && y <= primaryTop.high() + primary.strip.thickness() - 1) {
                    contiguous = 0;
                } else if ((ink[y * width + x] & 255) >= 165
                        && !PrintedBeamRawContrast.faint(ink, width, height, x, y, gap, false, work::take)) {
                    contiguous = 0;
                } else if (++contiguous >= minimum) return false;
            }
        }
        return true;
    }

    private static boolean ordinaryBeamColumn(PrintedBeamGeometry.Column column,
            Map<Integer, Node> nodes, List<ScoreNoteEvent> notes) {
        for (int owner : nodes.get(column.id()).owners) {
            var note = notes.get(owner);
            if (note.stemDirection() != -column.direction() || note.crossStaffBeam()
                    || (note.articulations() & NoteOrnament.GRACE) != 0) return false;
        }
        return true;
    }

    private static boolean independentSustain(ScoreNoteEvent owner, PrintedBeamGeometry.Column shaft,
            float gap, List<PrintedBeamGeometry.Column> lane, Map<Integer, Node> nodes,
            List<ScoreNoteEvent> notes) {
        return lane.stream().filter(other -> other.measure() == shaft.measure()
                        && nodes.get(other.id()).binding.lane().id() == nodes.get(shaft.id()).binding.lane().id()
                        && nodes.get(other.id()).owners.size() == 1
                        && other.direction() == -shaft.direction() && other.left() > shaft.right()
                        && other.left() - shaft.right() <= gap * 1.8f)
                .map(other -> notes.get(nodes.get(other.id()).owners.get(0)))
                .filter(note -> note.beamCount() == 0 && note.augmentationDots() == 1
                        && note.unbeamedDurationBeats() >= ScoreNoteEvent.DURATION_QUARTER
                        && owner.staffStep() - note.staffStep() >= 3)
                .limit(2).count() == 1;
    }

    private static boolean straightDarkRail(byte[] ink, int width, int height,
            PrintedBeamGeometry.Column a, PrintedBeamGeometry.Column b, int ax, int bx,
            float gap, float depth) {
        int thickness = Math.max(3, Math.round(gap * .22f));
        for (int shift = -2; shift <= 2; shift++) {
            boolean complete = true;
            for (int x = ax + 2; x <= bx - 2; x++)
                if (!darkBeamCore(ink, width, height, a, b, ax, bx, x, gap * depth + shift, thickness)) {
                    complete = false;
                    break;
                }
            if (complete) return true;
        }
        return false;
    }

    private static boolean straightStub(byte[] ink, int width, int height,
            PrintedBeamGeometry.Column a, PrintedBeamGeometry.Column b, int ax, int bx,
            float gap, int direction) {
        return straightStub(ink, width, height, a, b, ax, bx, gap, direction, 1.18f, 2);
    }

    private static boolean straightStub(byte[] ink, int width, int height,
            PrintedBeamGeometry.Column a, PrintedBeamGeometry.Column b, int ax, int bx,
            float gap, int direction, float maximumExtent, int maximumDepthShift) {
        int run = bx - ax;
        if (run < gap * 1.45f) return false;
        int origin = direction > 0 ? ax : bx;
        int thickness = Math.max(3, Math.round(gap * .20f));
        for (int shift = -1; shift <= maximumDepthShift; shift++) {
            float depth = gap * .77f + shift;
            int step = 2;
            while (step <= run - 3
                    && darkBeamCore(ink, width, height, a, b, ax, bx,
                            origin + direction * step, depth, thickness))
                step++;
            if (step >= gap * .47f && step <= gap * maximumExtent && run - step >= gap * .43f
                    && !darkBeamCore(ink, width, height, a, b, ax, bx,
                            origin + direction * (step + 2), depth, thickness)
                    && !darkBeamCore(ink, width, height, a, b, ax, bx,
                            origin + direction * (run - 3), depth, thickness)) return true;
        }
        return false;
    }

    private static boolean darkBeamCore(byte[] ink, int width, int height,
            PrintedBeamGeometry.Column a, PrintedBeamGeometry.Column b,
            int ax, int bx, int x, float depth, int thickness) {
        float edge = a.cap() + (b.cap() - a.cap()) * (x - ax) / (float) (bx - ax);
        int y = Math.round(edge - a.direction() * depth) - thickness / 2;
        if (x < 0 || x >= width || y < 0 || y + thickness > height) return false;
        for (int i = 0; i < thickness; i++)
            if ((ink[(y + i) * width + x] & 255) >= 145) return false;
        return true;
    }

    static Capture capture(
            ScorePageInterpretation score,
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<PlayingTechniqueDetector.Staff> staffs,
            int page,
            long shaftAllowance,
            long geometryAllowance) {
        return capture(
                score,
                labels,
                gray,
                width,
                height,
                staffs,
                page,
                shaftAllowance,
                geometryAllowance,
                64_000_000);
    }

    static Capture capture(
            ScorePageInterpretation score,
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<PlayingTechniqueDetector.Staff> staffs,
            int page,
            long shaftAllowance,
            long geometryAllowance,
            long flagAllowance) {
        return capture(
                score,
                labels,
                gray,
                width,
                height,
                staffs,
                page,
                shaftAllowance,
                geometryAllowance,
                flagAllowance,
                null, List.of(), null);
    }

    private static Capture capture(
            ScorePageInterpretation score,
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<PlayingTechniqueDetector.Staff> staffs,
            int page,
            long shaftAllowance,
            long geometryAllowance,
            long flagAllowance,
            CaretEvidence evidence,
            List<List<SelectedMeasureOrigins.PhysicalMember>> physicalSystems, byte[] original) {
        int count = score == null ? 0 : score.notes().size(),
                bound = 0,
                bodies = 0,
                shaftOwners = 0,
                rivals = 0;
        long geometryWork = 0;
        var diagnostics = new ArrayList<Map<String, Object>>();
        var columnDiagnostics = new ArrayList<Map<String, Object>>();
        var columns = new ArrayList<PrintedBeamGeometry.Column>();
        var contacts = new ArrayList<ChordContact>();
        try {
            if (score == null
                    || gray == null
                    || labels != null && labels.length != gray.length
                    || width < 3
                    || height < 3
                    || gray.length != (long) width * height
                    || gray.length > 32_000_000
                    || page < 0
                    || staffs == null
                    || staffs.size() > 128
                    || count > 4096
                    || score.measures().isEmpty())
                throw new IllegalArgumentException("Invalid beam intake");
            var work = new Work(128_000_000);
            work.take(64);
            var contextBudget =
                    new FaintQuarterRestInk.Budget(
                            128_000_000,
                            64_000_000,
                            (addedWork, addedBytes) ->
                                    work.take(
                                            Math.addExact(
                                                    addedWork, Math.addExact(addedBytes, 7) / 8)));

            var shaftBudget = new PrintedBeamShafts.Budget(shaftAllowance);
            var pixelFrame =
                    new PrintedBeamShaftPixels.Frame(
                            score, gray, width, height, page, work::take, true);
            if (evidence != null) evidence.bind(pixelFrame);
            var coreFrame = pixelFrame;
            var heads = new ArrayList<>(PrintedSlurContext.geometryHeads(
                    score.notes(), score.measures(), width, height));
            List<Lane> lanes = new ArrayList<>();
            for (int i = 0; i < staffs.size(); i++) {
                var staff = Objects.requireNonNull(staffs.get(i));
                if (!Float.isFinite(staff.top() + staff.bottom() + staff.gap())
                        || staff.gap() < 3
                        || staff.gap() > 64
                        || staff.count() < 1
                        || staff.index() < 0
                        || staff.index() >= staff.count())
                    throw new IllegalArgumentException("Invalid staff lane");
                var track =
                        StaffPitchTrack.forPrintedSlurs(
                                gray, width, height, staff.top(), staff.bottom(), staff.gap());
                lanes.add(
                        new Lane(
                                i,
                                staff,
                                track,
                                track == null
                                        ? null
                                        : new PrintedCurveRuleInk(
                                                null, gray, width, height, 165, track),
                                new HashMap<>(),
                                new HashMap<>()));
            }
            // Cache only raw staff projections. Ownership and ambiguity stay per head.
            var rows = new PrintedBeamLocalFrame.Rows[lanes.size()];
            var physicalLanes = new PhysicalBeamFrames(physicalSystems, original, gray, width, height);
            Binding[] bindings = new Binding[count];
            boolean[] body = new boolean[count];
            boolean[] displaced = new boolean[count];
            List<Candidate> candidates = new ArrayList<>();
            int[] choices = new int[count];
            for (var head : heads) {
                int owner = head.owner();
                var note = score.notes().get(owner);
                Binding binding =
                        bind(
                                head,
                                note,
                                lanes,
                                gray,
                                width,
                                height,
                                work,
                                contextBudget,
                                score,
                                pixelFrame,
                                page, rows, physicalLanes);
                bindings[owner] = binding;
                var row = new LinkedHashMap<String, Object>();
                row.put("owner", owner);
                row.put("x", head.x());
                row.put("y", head.y());
                row.put("staff", note.staffIndex());
                row.put("count", note.staffCount());
                row.put("step", note.staffStep());
                row.put("beamCount", note.beamCount());
                diagnostics.add(row);
                if (binding == null) {
                    row.put("status", "unbound");
                    continue;
                }
                bound++;
                row.put("lane", binding.lane().id());
                row.put("bottom", binding.bottom());
                row.put("gap", binding.gap());
                row.put("track", binding.lane().track() != null);
                work.take((long) Math.ceil(binding.gap() * binding.gap() * 3));
                float glyphGap = binding.gap() * glyphScale(note);
                row.put("glyphGap", glyphGap);
                body[owner] =
                        PrintedSlurOwners.headBody(gray, width, height, head, glyphGap)
                                && wideBody(gray, width, height, head, glyphGap);
                if (!body[owner]) {
                    var shifted = displacedChordHead(
                            head, note, score.notes(), labels, gray, width, height, glyphGap, work);
                    if (shifted == null) {
                        row.put("status", "no body");
                        continue;
                    }
                    head = shifted;
                    heads.set(owner, shifted);
                    body[owner] = true;
                    displaced[owner] = true;
                }
                bodies++;
                var coreShafts =
                        PrintedBeamShafts.atStrictVisited(
                                gray,
                                width,
                                height,
                                head.x(),
                                head.y(),
                                glyphGap,
                                shaftBudget,
                                coreFrame);
                if (shaftBudget.refused()) throw new Limit();
                var envelopes =
                        PrintedBeamShafts.atAllVisited(
                                gray,
                                width,
                                height,
                                head.x(),
                                head.y(),
                                glyphGap,
                                shaftBudget,
                                pixelFrame);
                if (shaftBudget.refused()) throw new Limit();
                work.take(16);
                row.put("rawStrongShafts", coreShafts.size());
                row.put("rawFaintShafts", envelopes.size());
                var cores =
                        qualify(
                                coreShafts,
                                gray,
                                width,
                                height,
                                head,
                                glyphGap,
                                work,
                                binding,
                                owner,
                                coreFrame);
                var faint =
                        qualify(
                                envelopes,
                                gray,
                                width,
                                height,
                                head,
                                glyphGap,
                                work,
                                binding,
                                owner,
                                pixelFrame);
                work.take(16);
                row.put("strongShafts", cores.size());
                row.put("faintShafts", faint.size());
                var selected = preserveCores(cores, faint, envelopes, work);
                candidates.addAll(selected);
                choices[owner] = selected.size();
                row.put("shafts", choices[owner]);
                row.put(
                        "status",
                        choices[owner] == 1
                                ? "one shaft"
                                : choices[owner] > 1 ? "rivals" : "no shaft");
                if (choices[owner] == 1) shaftOwners++;
            }
            if (shaftBudget.refused()) throw new Limit();
            // Two voices may share the same head. Require both independently traced
            // shafts and a unique opposed pair before separating their ownership.
            int[] partner = new int[count];
            java.util.Arrays.fill(partner, -1);
            record Anchor(int measure, int staff, int count, int step, float x, float y) {}
            var pairs = new java.util.HashMap<Anchor, List<Integer>>();
            for (int i = 0; i < candidates.size(); i++) {
                int a = candidates.get(i).owner();
                if (choices[a] != 2) continue;
                int start = i++;
                var note = score.notes().get(a);
                var head = heads.get(a);
                var key = new Anchor(note.measureIndex(), note.staffIndex(), note.staffCount(),
                        note.staffStep(), head.x(), head.y());
                pairs.computeIfAbsent(key, unused -> new ArrayList<>(2)).add(start);
            }
            for (var indices : pairs.values()) {
                if (indices.size() != 2) continue;
                int previous = indices.get(0), start = indices.get(1);
                int a = candidates.get(start).owner(), b = candidates.get(previous).owner();
                var note = score.notes().get(a);
                var peer = score.notes().get(b);
                var first = candidates.get(start).envelope();
                var second = candidates.get(start + 1).envelope();
                if (note.stemDirection() == 0 || note.stemDirection() != -peer.stemDirection()
                        || note.positionInMeasure() != peer.positionInMeasure()
                        || note.beamCount() + peer.beamCount() != 1
                        || note.crossStaffBeam() || peer.crossStaffBeam()
                        || first.direction() != -second.direction()
                        || !first.columns().equals(candidates.get(previous).envelope().columns())
                        || !second.columns().equals(candidates.get(previous + 1).envelope().columns())) continue;
                partner[a] = b;
                partner[b] = a;
            }
            candidates.removeIf(c -> partner[c.owner()] >= 0
                    && c.envelope().direction() != -score.notes().get(c.owner()).stemDirection());
            for (int i = 0; i < count; i++) {
                if (partner[i] < 0) continue;
                choices[i] = 1;
                diagnostics.get(i).put("shafts", 1);
                diagnostics.get(i).put("status", "opposed stems");
                shaftOwners++;
            }
            int[] parent = new int[candidates.size()];
            boolean[] stitched = new boolean[candidates.size()];
            for (int i = 0; i < parent.length; i++) parent[i] = i;
            for (int i = 0; i < candidates.size(); i++)
                for (int j = i + 1; j < candidates.size(); j++) {
                    work.take(1);
                    var a = candidates.get(i);
                    var b = candidates.get(j);
                    if (shared(a, b, score.notes())) {
                        parent[root(parent, j)] = root(parent, i);
                    } else if (choices[a.owner()] == 1 && choices[b.owner()] == 1
                            && continuedChordStem(a, b, heads, score.notes(), physicalLanes, work)) {
                        parent[root(parent, j)] = root(parent, i);
                        stitched[i] = true;
                        stitched[j] = true;
                    }
                }
            Map<Integer, Node> nodes = new LinkedHashMap<>();
            for (int i = 0; i < candidates.size(); i++) {
                var c = candidates.get(i);
                int key = root(parent, i);
                Node node = nodes.get(key);
                if (node == null) {
                    node =
                            new Node(
                                    nodes.size(),
                                    score.notes().get(c.owner()).measureIndex(),
                                    c.binding());
                    nodes.put(key, node);
                }
                node.candidates.add(c);
                node.stitched |= stitched[i];
                if (!c.shaft().pixels().contrast && !node.coreBinding) {
                    node.binding = c.binding();
                    node.coreBinding = true;
                }
                if (choices[c.owner()] == 1) node.owners.add(c.owner());
                else node.rival = true;
            }
            var byId = new HashMap<Integer, Node>();
            for (var node : nodes.values()) {
                work.take(node.candidates.size() + 32L);
                var cores = new ArrayList<Candidate>();
                for (var c : node.candidates) if (!c.shaft().pixels().contrast) cores.add(c);
                List<Candidate> geometryCandidates = cores.isEmpty() ? node.candidates : cores;
                if (node.stitched) {
                    // The shorter scan ends at the next head, not at the beam.
                    // Read terminal geometry only from certificates at the real tip.
                    var farthest = node.candidates.stream().max(Comparator.comparingInt(
                            c -> c.shaft().direction() * c.shaft().endY())).orElseThrow();
                    geometryCandidates = node.candidates.stream().filter(c ->
                            Math.abs(c.shaft().endY() - farthest.shaft().endY())
                                    <= farthest.glyphGap() * .28f).toList();
                    node.binding = farthest.binding();
                }
                var first = geometryCandidates.get(0);
                var shaft = first.shaft();
                float gap =
                        geometryCandidates.stream()
                                .map(Candidate::glyphGap)
                                .max(Float::compare)
                                .orElseThrow();
                float contextGap =
                        node.candidates.stream()
                                .map(Candidate::glyphGap)
                                .max(Float::compare)
                                .orElseThrow();
                // Every final head remains competing context, including non-beamed and non-shaft
                // heads.
                work.take(heads.size());
                for (var head : heads) {
                    if (node.owners.contains(head.owner())
                            || partner[head.owner()] >= 0 && node.owners.contains(partner[head.owner()])) continue;
                    var n = score.notes().get(head.owner());
                    if (n.measureIndex() != node.measure
                            || n.staffIndex() != first.binding().lane().staff().index()
                            || n.staffCount() != first.binding().lane().staff().count()) continue;
                    boolean touched = false;
                    for (var candidate : node.candidates) {
                        var contextShaft = candidate.envelope();
                        int low = Math.min(contextShaft.startY(), contextShaft.endY()),
                                high = Math.max(contextShaft.startY(), contextShaft.endY());
                        if (head.y() < low - contextGap
                                || head.y() > high + contextGap
                                || head.x() < contextShaft.left() - contextGap
                                || head.x() > contextShaft.right() + contextGap) continue;
                        work.take(1);
                        if (headContact(
                                gray,
                                width,
                                height,
                                head,
                                contextShaft,
                                bindings[head.owner()] == null
                                        ? contextGap
                                        : bindings[head.owner()].gap() * glyphScale(n),
                                work,
                                bindings[head.owner()] == null
                                        ? node.binding
                                        : bindings[head.owner()])) {
                            touched = true;
                            break;
                        }
                    }
                    if (touched && displaced[head.owner()] && choices[head.owner()] == 0
                            && n.stemDirection() == 0 && node.owners.size() >= 2
                            && ((shaft.left() + shaft.right()) * .5f - head.x()) * shaft.direction()
                                    >= contextGap * .35f
                            && node.owners.stream().allMatch(i -> {
                                var chordHead = score.notes().get(i);
                                return chordHead.positionInMeasure() == n.positionInMeasure()
                                        && chordHead.beamCount() == n.beamCount();
                            })) {
                        // This head has its own ink body and reaches the same shaft from across it.
                        node.owners.add(head.owner());
                        choices[head.owner()] = 1;
                        continue;
                    }
                    if (touched) {
                        node.rival = true;
                        rivals++;
                        break;
                    }
                }
                // Duplicate retained heads cannot turn one physical head into fabricated aliases.
                for (int a : node.owners)
                    for (int b : node.owners)
                        if (a < b
                                && heads.get(a).x() == heads.get(b).x()
                                && heads.get(a).y() == heads.get(b).y()) node.rival = true;
                if (!node.rival && node.owners.size() > 1
                        && (node.stitched || certifiedSharedChordStem(
                                node, heads, score.notes(), physicalLanes, work))) {
                    var contact = chordContact(node, page, heads, physicalLanes);
                    if (contact != null) contacts.add(contact);
                }
                var ends = new TreeMap<Integer, Integer>();
                int start = shaft.startY(), cap = shaft.endY();
                for (var c : geometryCandidates) {
                    var s = c.shaft();
                    start =
                            shaft.direction() > 0
                                    ? Math.min(start, s.startY())
                                    : Math.max(start, s.startY());
                    cap = shaft.direction() > 0 ? Math.max(cap, s.endY()) : Math.min(cap, s.endY());
                    for (var col : s.columns())
                        ends.merge(
                                col.x(), col.endY(), shaft.direction() > 0 ? Math::max : Math::min);
                }
                int maximum =
                        node.rival || node.owners.isEmpty()
                                ? 0
                                : node.owners.stream()
                                        .mapToInt(i -> score.notes().get(i).beamCount())
                                        .max()
                                        .orElse(0);
                var physical =
                        ends.entrySet().stream()
                                .map(e -> new PrintedBeamGeometry.End(e.getKey(), e.getValue()))
                                .toList();
                work.take(node.candidates.size() + 32L);
                var column =
                        new PrintedBeamGeometry.Column(
                                node.id,
                                node.measure,
                                first.binding().lane().staff().index(),
                                first.binding().lane().staff().count(),
                                shaft.direction(),
                                ends.firstKey(),
                                ends.lastKey(),
                                cap,
                                gap,
                                maximum,
                                physical,
                                start,
                                new PrintedBeamShaftPixels.Targets(
                                        pixelFrame,
                                        node.id,
                                        node.candidates.stream().map(Candidate::pixels).toList()));
                columns.add(column);
                byId.put(node.id, node);
            }
            var geometryBudget = new PrintedBeamGeometry.Budget(geometryAllowance);
            var result =
                    PrintedBeamGeometry.detect(
                            gray,
                            width,
                            height,
                            columns,
                            new PrintedBeamGeometry.CarrierPlane() {
                                public boolean permitsPair(
                                        PrintedBeamGeometry.Column a,
                                        PrintedBeamGeometry.Column b) {
                                    work.take(heads.size() + 16L);
                                    var first = byId.get(a.id());
                                    var last = byId.get(b.id());
                                    if (a.staffCount() == 1 && first.binding.lane() == last.binding.lane()
                                            && Math.abs(a.cap() - b.cap()) <= first.binding.gap() * .3f
                                            && first.binding.lane().track() != null
                                            && first.binding.lane().track().verifiedAt((a.right() + b.left()) / 2)) {
                                        if (exposedStaffRule(labels, gray, width, height, a.right(), b.left(),
                                                a.cap(), b.cap(), first.binding.bottom(), first.binding.gap(), work)) return false;
                                    }
                                    // A proved shaft in another direction is distinct voice
                                    // context.
                                    // An authenticated same-lane head with no unique owned shaft is
                                    // still competing context; missing it cannot erase a beam
                                    // column.
                                    for (var head : heads) {
                                        int owner = head.owner();
                                        var binding = bindings[owner];
                                        if (choices[owner] == 1
                                                || first.binding.lane().id()
                                                        != last.binding.lane().id()
                                                || score.notes().get(owner).measureIndex()
                                                        != a.measure()
                                                || !(head.x() > a.right() && head.x() < b.left()))
                                            continue;
                                        if (binding != null) {
                                            if (body[owner]
                                                    && binding.lane().id()
                                                            == first.binding.lane().id())
                                                return false;
                                            continue;
                                        }
                                        // A necessary lane range only vetoes; it never binds this
                                        // head.
                                        // Include every phase allowed by the complete local
                                        // five-rule proof.
                                        var note = score.notes().get(owner);
                                        var staff = first.binding.lane().staff();
                                        work.take(64);
                                        if (note.staffIndex() != staff.index()
                                                || note.staffCount() != staff.count()
                                                || !PrintedBeamBindingRange.possible(
                                                        head.y(),
                                                        note.staffStep(),
                                                        staff.bottom(),
                                                        staff.gap(),
                                                        staff.gap() * .8f,
                                                        staff.gap() * .12f,
                                                        .45f)) continue;
                                        float gap = first.binding.gap();
                                        float glyphGap = gap * glyphScale(note);
                                        work.take((long) Math.ceil(gap * gap * 3));
                                        if (PrintedSlurOwners.headBody(
                                                        gray, width, height, head, glyphGap)
                                                && wideBody(gray, width, height, head, glyphGap))
                                            return false;
                                    }
                                    return true;
                                }

                                public boolean strictAt(
                                        PrintedBeamGeometry.Column a,
                                        PrintedBeamGeometry.Column b,
                                        int x,
                                        int y) {
                                    return carrierStrict(
                                                    byId.get(a.id()),
                                                    byId.get(b.id()),
                                                    x,
                                                    y,
                                                    labels,
                                                    gray,
                                                    width,
                                                    height,
                                                    work)
                                            > 0;
                                }

                                public boolean strictUnknown(
                                        PrintedBeamGeometry.Column a,
                                        PrintedBeamGeometry.Column b,
                                        int x,
                                        int y) {
                                    return carrierStrict(
                                                    byId.get(a.id()),
                                                    byId.get(b.id()),
                                                    x,
                                                    y,
                                                    labels,
                                                    gray,
                                                    width,
                                                    height,
                                                    work)
                                            < 0;
                                }

                                public boolean contrastEnabled() {
                                    return true;
                                }

                                public void chargeContrast(long units) {
                                    work.take(units);
                                }

                                public boolean at(
                                        PrintedBeamGeometry.Column a,
                                        PrintedBeamGeometry.Column b,
                                        int x,
                                        int y) {
                                    return carrier(
                                                    byId.get(a.id()),
                                                    byId.get(b.id()),
                                                    x,
                                                    y,
                                                    labels,
                                                    gray,
                                                    width,
                                                    height,
                                                    work)
                                            > 0;
                                }

                                public boolean unknown(
                                        PrintedBeamGeometry.Column a,
                                        PrintedBeamGeometry.Column b,
                                        int x,
                                        int y) {
                                    return carrier(
                                                    byId.get(a.id()),
                                                    byId.get(b.id()),
                                                    x,
                                                    y,
                                                    labels,
                                                    gray,
                                                    width,
                                                    height,
                                                    work)
                                            < 0;
                                }
                            },
                            geometryBudget,
                            evidence);
            geometryWork = result.work();
            if (result.budgetExceeded()) throw new Limit();
            var unlinkedIds = new HashSet<>(result.unlinkedColumns());
            var beamGroups = retainStraightBeamExtensions(
                    result.groups(), unlinkedIds, columns, byId, score.notes(), gray, width, height);
            if (evidence != null && !evidence.failed && !evidence.primaries.isEmpty())
                evidence.singleRailOwners = clearSingleRailOwners(
                        beamGroups, columns, byId, score.notes(), evidence.primaries, gray, width, height);
            var diagnosticBudget = new Work(128_000_000);
            for (var column : columns) {
                var node = byId.get(column.id());
                var row = new LinkedHashMap<String, Object>();
                row.put("column", diagnosticColumn(column, work));
                row.put("owners", List.copyOf(node.owners));
                row.put("unlinked", unlinkedIds.contains(column.id()));
                row.put("rival", node.rival);
                row.put("staffGap", node.binding.gap());
                row.put("staffBottom", node.binding.bottom());
                columnDiagnostics.add(row);
                if (Boolean.getBoolean("musicsheets.beam.flagDiagnostics")
                        && unlinkedIds.contains(column.id()))
                    try {
                        int left = Math.max(0, (int) Math.floor(column.left() - 2 * column.gap())),
                                right =
                                        Math.min(
                                                width - 1,
                                                (int) Math.ceil(column.right() + 3 * column.gap()));
                        int
                                top =
                                        Math.max(
                                                0,
                                                (int)
                                                        Math.floor(
                                                                Math.min(
                                                                        column.cap()
                                                                                - 3 * column.gap(),
                                                                        column.shaftStart()
                                                                                - column.gap()))),
                                bottom =
                                        Math.min(
                                                height - 1,
                                                (int)
                                                        Math.ceil(
                                                                Math.max(
                                                                        column.cap()
                                                                                + 3 * column.gap(),
                                                                        column.shaftStart()
                                                                                + column.gap())));
                        byte[] states = new byte[(right - left + 1) * (bottom - top + 1)];
                        int index = 0;
                        for (int y = top; y <= bottom; y++)
                            for (int x = left; x <= right; x++) {
                                int role =
                                        carrier(
                                                node,
                                                node,
                                                x,
                                                y,
                                                labels,
                                                gray,
                                                width,
                                                height,
                                                diagnosticBudget);
                                states[index++] = (byte) (role < 0 ? 2 : role);
                            }
                        row.put("roi", List.of(left, top, right, bottom));
                        row.put("carrierStatesBase64", Base64.getEncoder().encodeToString(states));
                    } catch (Limit refused) {
                        row.put("diagnosticRefusal", "budget");
                    }
            }
            List<ScoreBeamSource.Group> groups = new ArrayList<>();
            int bridges = 0, hooks = 0;
            for (var group : beamGroups) {
                List<ScoreBeamSource.Column> members = new ArrayList<>();
                boolean valid = true;
                for (int id : group.columns()) {
                    var node = byId.get(id);
                    if (node.owners.isEmpty() || node.rival && result.unlinkedColumns().contains(id)
                            && unlinkedIds.contains(id)) {
                        valid = false;
                        break;
                    }
                    members.add(
                            new ScoreBeamSource.Column(
                                    node.owners.stream()
                                            .sorted()
                                            .map(i -> new ScoreBeamSource.Anchor(page, i))
                                            .toList()));
                }
                if (!valid) continue;
                List<ScoreBeamSource.Hook> marks = new ArrayList<>();
                for (var h : group.hooks())
                    marks.add(
                            new ScoreBeamSource.Hook(
                                    group.columns().indexOf(h.columnId()),
                                    h.level(),
                                    h.direction() > 0
                                            ? ScoreBeamSource.Direction.FORWARD
                                            : ScoreBeamSource.Direction.BACKWARD));
                String id =
                        "printed-beam:" + page + ":" + members.get(0).members().get(0).noteIndex();
                groups.add(new ScoreBeamSource.Group(id, members, group.bridges(), marks));
                for (int mask : group.bridges()) bridges += Integer.bitCount(mask);
                hooks += marks.size();
            }
            // Only independent positive attached-flag AND exhaustive primary-absence proofs
            // admit unlinked columns. Every retained head and authenticated shaft is context.
            var detached = new ArrayList<ScoreBeamSource.Column>();
            var flagHeads = new ArrayList<PrintedIsolatedFlags.Head>();
            for (var head : heads) {
                var binding = bindings[head.owner()];
                double g =
                        binding == null
                                ? 64
                                : binding.gap() * glyphScale(score.notes().get(head.owner()));
                // Unknown glyph sizing expands competing veto context; it never proves a core.
                flagHeads.add(
                        new PrintedIsolatedFlags.Head(
                                head.owner(), head.x(), head.y(), g < 3 ? 64 : g));
            }
            var flagBudget = new PrintedIsolatedFlags.Budget(flagAllowance);
            var flagCarrierWork = new Work(64_000_000);
            boolean flagRefused = false;
            int flagCandidates = 0;
            try {
                for (var column : columns) {
                    var node = byId.get(column.id());
                    if (!unlinkedIds.contains(column.id()) || node.rival || node.owners.isEmpty())
                        continue;
                    flagCandidates++;
                    var proof =
                            PrintedIsolatedFlags.prove(
                                    gray,
                                    width,
                                    height,
                                    column,
                                    List.copyOf(node.owners),
                                    flagHeads,
                                    columns,
                                    new FiniteRawBeamStrip.Carrier() {
                                        public boolean contrastEnabled() {
                                            return true;
                                        }

                                        public boolean at(int x, int y) {
                                            return carrier(
                                                            node,
                                                            node,
                                                            x,
                                                            y,
                                                            labels,
                                                            gray,
                                                            width,
                                                            height,
                                                            flagCarrierWork)
                                                    > 0;
                                        }

                                        public boolean unknown(int x, int y) {
                                            return carrier(
                                                            node,
                                                            node,
                                                            x,
                                                            y,
                                                            labels,
                                                            gray,
                                                            width,
                                                            height,
                                                            flagCarrierWork)
                                                    < 0;
                                        }
                                    },
                                    flagBudget);
                    if (proof.isPresent()) {
                        var p = proof.get();
                        if (p.columnId() != column.id() || !p.owners().equals(node.owners))
                            throw new IllegalArgumentException("Flag owner mismatch");
                        detached.add(
                                new ScoreBeamSource.Column(
                                        p.owners().stream()
                                                .sorted()
                                                .map(i -> new ScoreBeamSource.Anchor(page, i))
                                                .toList()));
                    }
                    if (flagBudget.exhausted()) {
                        flagRefused = true;
                        break;
                    }
                }
            } catch (Limit exhausted) {
                flagRefused = true;
            }
            if (flagBudget.exhausted() || flagRefused) {
                detached.clear();
                flagRefused = true;
            }
            var source = ScoreBeamSource.capture(page, count, groups, detached);
            addPhysicalShaftContacts(contacts, score, heads, choices, body, physicalLanes, source, page);
            if (evidence != null) evidence.resolve(heads, bindings, lanes, byId);
            return new Capture(
                    source,
                    new Statistics(
                            count,
                            bound,
                            bodies,
                            shaftOwners,
                            columns.size(),
                            groups.size(),
                            bridges,
                            hooks,
                            count - bound,
                            rivals,
                            "",
                            geometryWork,
                            flagCandidates,
                            detached.size(),
                            flagBudget.used(),
                            flagRefused),
                    List.copyOf(diagnostics),
                    List.copyOf(columnDiagnostics), List.copyOf(contacts));
        } catch (Limit | FaintQuarterRestInk.Refusal exhausted) {
            return failed(
                    count,
                    bound,
                    bodies,
                    shaftOwners,
                    columns.size(),
                    rivals,
                    "budget",
                    geometryWork,
                    diagnostics);
        } catch (UnknownCarrier uncertain) {
            return failed(
                    count,
                    bound,
                    bodies,
                    shaftOwners,
                    columns.size(),
                    rivals,
                    "unknown thin-rule carrier: " + uncertain.getMessage(),
                    geometryWork,
                    diagnostics);
        } catch (IllegalArgumentException invalid) {
            return failed(
                    count,
                    bound,
                    bodies,
                    shaftOwners,
                    columns.size(),
                    rivals,
                    "invalid context: " + invalid.getMessage(),
                    geometryWork,
                    diagnostics);
        }
    }

    /** Diagnostic copies never retain page-owned certificate/frame/raw authority. */
    static PrintedBeamGeometry.Column diagnosticColumn(
            PrintedBeamGeometry.Column column, Work work) {
        // Bound the clone/list/constructor metadata before allocating it.
        work.take(column.shaftColumns().size() + 32L);
        return new PrintedBeamGeometry.Column(
                column.id(),
                column.measure(),
                column.staff(),
                column.staffCount(),
                column.direction(),
                column.left(),
                column.right(),
                column.cap(),
                column.gap(),
                column.maximumRails(),
                column.shaftColumns(),
                column.shaftStart());
    }

    private static float glyphScale(ScoreNoteEvent note) {
        return (note.articulations() & NoteOrnament.GRACE) != 0
                ? .65f
                : note.visualSize() == ScoreNoteEvent.VisualSize.CUE ? .7f : 1f;
    }

    private static Capture failed(
            int n,
            int bound,
            int bodies,
            int owners,
            int columns,
            int rivals,
            String why,
            long work,
            List<Map<String, Object>> diagnostics) {
        return new Capture(
                ScoreBeamSource.empty(n),
                new Statistics(
                        n, bound, bodies, owners, columns, 0, 0, 0, n - bound, rivals, why, work, 0,
                        0, 0, false),
                List.copyOf(diagnostics),
                List.of(), List.of());
    }

    private static List<Candidate> qualify(
            List<PrintedBeamShafts.Shaft> shafts,
            byte[] raw,
            int width,
            int height,
            PrintedSlurOwners.Location head,
            float gap,
            Work work,
            Binding binding,
            int owner,
            PrintedBeamShaftPixels.Frame frame) {
        work.take(shafts.size() + 32L);
        var result = new ArrayList<Candidate>();
        for (var shaft : shafts) {
            work.take(24);
            if (shaft.pixels() == null || shaft.pixels().frame != frame)
                throw new PrintedBeamShaftPixels.IdentityFault();
            int[] point = new int[2];
            if (!headContact(raw, width, height, head, shaft, gap, work, binding, point)) continue;
            var token = new Object();
            var pixels =
                    PrintedBeamShaftPixels.certify(
                            frame, token, binding, owner, shaft, point[0], point[1]);
            result.add(new Candidate(owner, binding, shaft, gap, pixels, shaft));
        }
        return result;
    }

    private static List<Candidate> preserveCores(
            List<Candidate> cores,
            List<Candidate> faint,
            List<PrintedBeamShafts.Shaft> envelopes,
            Work work) {
        work.take(cores.size() + faint.size() * 2L + 64);
        var result = new ArrayList<Candidate>();
        boolean[] used = new boolean[faint.size()];
        for (var core : cores) {
            PrintedBeamShafts.Shaft matched = null;
            for (var envelope : envelopes)
                if (PrintedBeamShaftPixels.covers(envelope, core.shaft())) {
                    if (matched != null)
                        throw new IllegalArgumentException("Ambiguous core envelope");
                    matched = envelope;
                }
            if (matched != null) {
                for (int i = 0; i < faint.size(); i++)
                    if (faint.get(i).shaft() == matched) used[i] = true;
                work.take(16);
                result.add(
                        new Candidate(
                                core.owner(),
                                core.binding(),
                                core.shaft(),
                                core.glyphGap(),
                                core.pixels(),
                                matched));
            } else result.add(core);
        }
        for (int i = 0; i < faint.size(); i++) if (!used[i]) result.add(faint.get(i));
        return result;
    }

    private static int root(int[] p, int i) {
        while (p[i] != i) {
            p[i] = p[p[i]];
            i = p[i];
        }
        return i;
    }

    private static boolean shared(Candidate a, Candidate b, List<ScoreNoteEvent> notes) {
        if (a.binding().lane().id() != b.binding().lane().id()
                || notes.get(a.owner()).measureIndex() != notes.get(b.owner()).measureIndex()
                || a.shaft().direction() != b.shaft().direction()) return false;
        // Both individually authenticated head-to-cap paths must share an actual observed terminal
        // pixel.
        for (var x : a.shaft().columns())
            for (var y : b.shaft().columns())
                if (x.x() == y.x() && x.endY() == y.endY()) return true;
        return false;
    }

    private static ChordContact chordContact(Node node, int page,
            List<PrintedSlurOwners.GeometryHead> heads, PhysicalBeamFrames planes) {
        return chordContact(node.owners, node.candidates, null, page, heads, planes);
    }

    private static ChordContact chordContact(List<Integer> owners, List<Candidate> candidates,
            PhysicalShaft shaftProof, int page, List<PrintedSlurOwners.GeometryHead> heads, PhysicalBeamFrames planes) {
        var anchors = owners.stream().distinct().sorted().map(i -> new ScoreBeamSource.Anchor(page, i)).toList();
        if (anchors.size() != owners.size() || anchors.size() > 6) return null;
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            var nums = java.nio.ByteBuffer.allocate(Integer.BYTES * 6);
            for (var anchor : anchors) {
                var head = heads.get(anchor.noteIndex());
                nums.clear();
                nums.putInt(anchor.pageIndex()).putInt(anchor.noteIndex()).putFloat(head.x()).putFloat(head.y())
                        .putInt(planes.width).putInt(planes.height);
                digest.update(nums.array());
            }
            for (var candidate : candidates) {
                var shaft = candidate.shaft();
                nums.clear();
                nums.putInt(candidate.owner()).putInt(shaft.left()).putInt(shaft.right())
                        .putInt(shaft.startY()).putInt(shaft.endY()).putInt(shaft.direction());
                digest.update(nums.array());
            }
            if (shaftProof != null) {
                nums.clear();
                nums.putInt(shaftProof.upperX()).putInt(shaftProof.lowerX())
                        .putFloat(shaftProof.score()).putInt(shaftProof.direction());
                digest.update(nums.array(), 0, nums.position());
            }
            return new ChordContact(new ScoreBeamSource.Column(anchors),
                    RasterEvidenceIdentity.hex(digest.digest()));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    static ScorePageInterpretation retainChordContacts(ScorePageInterpretation score, List<ChordContact> contacts) {
        if (contacts.isEmpty()) return score;
        var origins = score.beamSource().noteOrigins();
        var owners = new HashMap<ScoreBeamSource.Anchor, Integer>();
        for (int i = 0; i < origins.size(); i++) {
            var anchor = origins.get(i).orElse(null);
            if (anchor != null) owners.merge(anchor, i, (a, b) -> -1);
        }
        var clock = score.clockContextSource();
        var groups = new ArrayList<>(clock.voiceGroups());
        var claimed = new HashSet<Integer>();
        for (var group : groups) claimed.addAll(group.noteIndices());
        for (var group : score.beamSource().resolve().groups())
            for (var column : group.columns())
                if (column.usable() && column.owners().size() > 1) claimed.addAll(column.owners());
        for (var contact : contacts) {
            var indices = contact.column().members().stream().map(a -> owners.getOrDefault(a, -1)).sorted().toList();
            if (indices.get(0) < 0 || indices.stream().anyMatch(claimed::contains)) continue;
            var first = score.notes().get(indices.get(0));
            if (indices.stream().map(score.notes()::get).anyMatch(n -> n.measureIndex() != first.measureIndex()
                    || n.staffIndex() != first.staffIndex() || n.staffCount() != first.staffCount())) continue;
            groups.add(new ScoreClockContextSource.VoiceGroup(first.measureIndex(), first.staffIndex(),
                    first.staffCount(), CHORD_CONTACT_ROUTE + ":" + first.measureIndex() + ":" + first.staffIndex(),
                    indices.get(0), ScoreClockContextSource.GroupKind.ATTACK_CHORD, indices, List.of(),
                    contact.memberDigest(), CHORD_CONTACT_ROUTE, ScoreClockContextSource.Status.SOURCE_PREMISE));
            claimed.addAll(indices);
        }
        return groups.size() == clock.voiceGroups().size() ? score
                : score.withClockContextSource(new ScoreClockContextSource(clock.origin(), clock.noteCount(),
                        clock.measureCount(), clock.restCount(), clock.partWords(), clock.numbers(), clock.meters(),
                        clock.printedValues(), clock.glyphLedgers(), clock.restValues(), groups,
                        clock.syncAnchors(), clock.missing()));
    }

    private record PhysicalShaft(int upperX, int lowerX, int direction, float score) {}

    private record ShaftOwners(int first, int second, PhysicalShaft proof) {}

    private static void addPhysicalShaftContacts(List<ChordContact> contacts, ScorePageInterpretation score,
            List<PrintedSlurOwners.GeometryHead> heads, int[] choices, boolean[] bodies,
            PhysicalBeamFrames planes, ScoreBeamSource beamSource, int page) {
        if (planes.original == null || planes.original == planes.prepared
                || planes.original.length != planes.prepared.length || planes.systems.isEmpty()) return;
        var claimed = new HashSet<Integer>();
        for (var contact : contacts)
            for (var anchor : contact.column().members()) claimed.add(anchor.noteIndex());
        for (var group : beamSource.resolve().groups())
            for (var column : group.columns())
                if (column.usable() && column.owners().size() > 1) claimed.addAll(column.owners());
        var ordered = heads.stream().sorted(Comparator
                .comparingInt((PrintedSlurOwners.GeometryHead h) -> score.notes().get(h.owner()).measureIndex())
                .thenComparingDouble(PrintedSlurOwners.GeometryHead::x)).toList();
        var possible = new ArrayList<ShaftOwners>();
        int activeMeasure = -1;
        try {
            var work = new Work(6_000_000);
            for (int i = 0; i < ordered.size(); i++) {
                var a = ordered.get(i);
                int first = a.owner();
                var note = score.notes().get(first);
                activeMeasure = note.measureIndex();
                if (claimed.contains(first) || !eligiblePhysicalShaftHead(note) || note.measureIndex() < 0
                        || note.measureIndex() >= score.measures().size()) continue;
                var rows = planes.systems.get(score.measures().get(note.measureIndex()));
                if (rows == null || rows.size() != note.staffCount() || note.staffIndex() < 0
                        || note.staffIndex() >= rows.size()) continue;
                var row = rows.get(note.staffIndex());
                float gap = row.gap;
                if (gap < 9 || gap > 22 || !nearPhysicalRow(a, row, planes.width)) continue;
                float spread = gap * .37f;
                for (int j = i + 1; j < ordered.size(); j++) {
                    var b = ordered.get(j);
                    int second = b.owner();
                    var peer = score.notes().get(second);
                    if (note.measureIndex() != peer.measureIndex() || b.x() - a.x() > spread) break;
                    if (claimed.contains(second) || choices[first] != 0 && choices[second] != 0
                            || note.staffIndex() != peer.staffIndex() || note.staffCount() != peer.staffCount()
                            || !eligiblePhysicalShaftHead(peer) || !nearPhysicalRow(b, row, planes.width)) continue;
                    float distance = Math.abs(a.y() - b.y());
                    if (distance < gap * .88f || distance > gap * 3.12f) continue;
                    int direction = note.stemDirection() != 0 ? note.stemDirection() : peer.stemDirection();
                    if (direction == 0 || peer.stemDirection() != 0 && peer.stemDirection() != direction) continue;
                    work.take((long) Math.ceil(gap * gap * 8));
                    if (!physicalShaftHeadBody(a, bodies[first], gap, planes)
                            || !physicalShaftHeadBody(b, bodies[second], gap, planes)) continue;
                    var proof = a.y() < b.y() ? physicalShaft(a, b, direction, gap, planes, work)
                                              : physicalShaft(b, a, direction, gap, planes, work);
                    if (proof != null) {
                        possible.add(new ShaftOwners(first, second, proof));
                    }
                }
            }
        } catch (Limit refusal) {
            // Forks in the interrupted bar are unknown. Completed bars were audited independently.
            final int incompleteMeasure = activeMeasure;
            possible.removeIf(witness -> score.notes().get(witness.first()).measureIndex() == incompleteMeasure);
        }
        int[] peers = new int[heads.size()];
        for (var witness : possible) {
            peers[witness.first()]++;
            peers[witness.second()]++;
        }
        for (var witness : possible) {
            if (peers[witness.first()] != 1 || peers[witness.second()] != 1) continue;
            var contact = chordContact(List.of(witness.first(), witness.second()), List.of(), witness.proof(),
                    page, heads, planes);
            if (contact != null) {
                contacts.add(contact);
            }
        }
    }

    private static boolean eligiblePhysicalShaftHead(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.beamCount() > 0 && !note.crossStaffBeam() && (note.articulations() & NoteOrnament.GRACE) == 0
                && NoteOrnament.tremoloBeams(note.articulations()) == 0;
    }

    private static boolean nearPhysicalRow(PrintedSlurOwners.GeometryHead head,
            SelectedMeasureOrigins.PhysicalMember row, int width) {
        var rails = row.physicalRows(Math.round(head.x()), width);
        return rails != null && head.y() >= rails[0] - row.gap * 2.4f && head.y() <= rails[4] + row.gap * 2.4f;
    }

    private static boolean physicalShaftHeadBody(PrintedSlurOwners.GeometryHead head,
            boolean preparedBody, float gap, PhysicalBeamFrames planes) {
        return (preparedBody || PrintedSlurOwners.headBody(planes.prepared, planes.width, planes.height, head, gap)
                && wideBody(planes.prepared, planes.width, planes.height, head, gap))
                && PrintedSlurOwners.headBody(planes.original, planes.width, planes.height, head, gap);
    }

    private static PhysicalShaft physicalShaft(PrintedSlurOwners.GeometryHead upper,
            PrintedSlurOwners.GeometryHead lower, int direction, float gap, PhysicalBeamFrames planes, Work work) {
        int top = Math.round(upper.y()), bottom = Math.round(lower.y()), distance = bottom - top;
        int reach = Math.round(gap * 1.75f), flank = Math.max(2, Math.round(gap * .43f));
        if (top < reach || bottom + reach >= planes.height) return null;
        int x0 = Math.round(upper.x() + direction * gap * .25f);
        int x1 = Math.round(upper.x() + direction * gap * .84f);
        int x2 = Math.round(lower.x() + direction * gap * .25f);
        int x3 = Math.round(lower.x() + direction * gap * .84f);
        var good = new ArrayList<PhysicalShaft>();
        for (int a = Math.min(x0, x1); a <= Math.max(x0, x1); a++) {
            for (int b = Math.min(x2, x3); b <= Math.max(x2, x3); b++) {
                if (Math.abs(a - b) > distance * .25f + 1) continue;
                float slope = (b - a) / (float) distance;
                work.take((long) (reach + distance) * (8L * flank + 32));
                float joint = shaftCoverage(planes, a, top, slope, flank, top + 2, bottom - 2);
                if (joint < .90f) continue;
                float extension = direction > 0
                        ? shaftCoverage(planes, a, top, slope, flank, top - reach, top - 3)
                        : shaftCoverage(planes, a, top, slope, flank, bottom + 3, bottom + reach);
                if (extension >= .90f)
                    good.add(new PhysicalShaft(a, b, direction, Math.min(joint, extension)));
            }
        }
        var best = good.stream().max(Comparator.comparingDouble(PhysicalShaft::score)).orElse(null);
        if (best == null) return null;
        for (var witness : good) {
            if (witness.score() < best.score() - .025f) continue;
            if (Math.abs(witness.upperX() + witness.lowerX() - best.upperX() - best.lowerX()) > gap * .62f)
                return null;
        }
        return best;
    }

    private static float shaftCoverage(PhysicalBeamFrames planes, int x, int y, float slope, int flank,
            int start, int end) {
        int found = 0, holes = 0;
        for (int row = start; row < end; row++) {
            int col = Math.round(x + slope * (row - y));
            if (col < flank + 3 || col + flank + 3 >= planes.width) return 0;
            int pixel = row * planes.width + col;
            if (narrowShaftContrast(planes.original, pixel, flank)
                    && narrowShaftContrast(planes.prepared, pixel, flank)) {
                found++;
                holes = 0;
            } else if (++holes > 2) return 0;
        }
        return end <= start ? 0 : found / (float) (end - start);
    }

    private static boolean certifiedSharedChordStem(Node node,
            List<PrintedSlurOwners.GeometryHead> heads, List<ScoreNoteEvent> notes,
            PhysicalBeamFrames planes, Work work) {
        if (node.owners.size() != node.candidates.size() || node.owners.size() > 6) return false;
        var byHeight = node.candidates.stream()
                .sorted(Comparator.comparingDouble(c -> heads.get(c.owner()).y())).toList();
        for (int i = 1; i < byHeight.size(); i++) {
            var upper = byHeight.get(i - 1);
            var lower = byHeight.get(i);
            if (!shared(upper, lower, notes)
                    || !continuedChordStem(upper, lower, heads, notes, planes, work)) return false;
        }
        return true;
    }

    private static boolean continuedChordStem(Candidate a, Candidate b,
            List<PrintedSlurOwners.GeometryHead> heads, List<ScoreNoteEvent> notes,
            PhysicalBeamFrames planes, Work work) {
        if (a.owner() == b.owner() || planes.original == null || planes.original == planes.prepared
                || planes.original.length != planes.prepared.length || a.binding().lane() != b.binding().lane()
                || a.shaft().direction() != b.shaft().direction()) return false;
        var first = notes.get(a.owner());
        var second = notes.get(b.owner());
        if (first.measureIndex() != second.measureIndex()
                || first.kind() != ScoreNoteEvent.Kind.PITCHED || second.kind() != first.kind()
                || first.visualSize() != ScoreNoteEvent.VisualSize.FULL || second.visualSize() != first.visualSize()
                || first.crossStaffBeam() || second.crossStaffBeam()
                || (first.articulations() & NoteOrnament.GRACE) != 0
                || (second.articulations() & NoteOrnament.GRACE) != 0
                || NoteOrnament.tremoloBeams(first.articulations()) != 0
                || NoteOrnament.tremoloBeams(second.articulations()) != 0) return false;
        var ah = heads.get(a.owner());
        var bh = heads.get(b.owner());
        float gap = (a.binding().gap() + b.binding().gap()) * .5f;
        float separation = Math.abs(ah.y() - bh.y());
        if (Math.abs(ah.x() - bh.x()) > gap * .35f || separation < gap * .88f || separation > gap * 3.1f)
            return false;
        if ((first.staffStep() - second.staffStep()) * (bh.y() - ah.y()) <= 0) return false;
        var left = a.shaft().startY() <= b.shaft().startY() ? a.shaft() : b.shaft();
        var right = left == a.shaft() ? b.shaft() : a.shaft();
        int distance = right.startY() - left.startY();
        if (distance < gap * .72f || distance > gap * 3.25f
                || Math.abs(left.endY() - left.startY()) < gap
                || Math.abs(right.endY() - right.startY()) < gap) return false;
        int near = left.direction() < 0 ? right.endY() : left.endY();
        int far = left.direction() < 0 ? left.startY() : right.startY();
        if ((near - far) * left.direction() < -gap * 1.15f) return false;
        float xa = (left.left() + left.right()) * .5f, xb = (right.left() + right.right()) * .5f;
        if (Math.abs(xb - xa) > Math.max(1.5f, distance * .24f)) return false;
        int flank = Math.max(2, Math.round(gap * .45f));
        if (Math.min(xa, xb) < flank + 3 || Math.max(xa, xb) + flank + 3 >= planes.width) return false;
        int supported = 0, misses = 0, length = distance - 3;
        work.take((long) length * (8L * flank + 32));
        for (int y = left.startY() + 2; y < right.startY() - 1; y++) {
            int x = Math.round(xa + (xb - xa) * (y - left.startY()) / distance);
            int at = y * planes.width + x;
            if (narrowShaftContrast(planes.original, at, flank) && narrowShaftContrast(planes.prepared, at, flank)) {
                supported++;
                misses = 0;
            } else if (++misses > Math.max(2, Math.round(gap * .14f))) return false;
        }
        return supported >= length * .90f;
    }

    private static boolean narrowShaftContrast(byte[] raster, int at, int flank) {
        int core = 255, left = 0, right = 0;
        for (int dx = -1; dx <= 1; dx++) core = Math.min(core, raster[at + dx] & 255);
        for (int dx = 3; dx < flank + 3; dx++) {
            left = Math.max(left, raster[at - dx] & 255);
            right = Math.max(right, raster[at + dx] & 255);
        }
        return Math.max(left, right) - core >= 26;
    }

    /** The written attack x can be the shared shaft instead of either displaced head center. */
    private static PrintedSlurOwners.GeometryHead displacedChordHead(
            PrintedSlurOwners.GeometryHead head, ScoreNoteEvent note, List<ScoreNoteEvent> notes,
            byte[] labels, byte[] raw, int width, int height, float gap, Work work) {
        if (head.grace() || note.beamCount() < 1 || note.crossStaffBeam()
                || note.kind() != ScoreNoteEvent.Kind.PITCHED
                || note.visualSize() != ScoreNoteEvent.VisualSize.FULL) return null;
        work.take(notes.size());
        int chordMates = 0;
        for (int i = 0; i < notes.size(); i++) {
            if (i == head.owner()) continue;
            var other = notes.get(i);
            if (other.measureIndex() == note.measureIndex() && other.staffIndex() == note.staffIndex()
                    && other.staffCount() == note.staffCount() && other.beamCount() == note.beamCount()
                    && other.positionInMeasure() == note.positionInMeasure()
                    && other.staffStep() != note.staffStep()) {
                chordMates++;
                if (chordMates == 2) break;
            }
        }
        if (chordMates < 2) return null;
        PrintedSlurOwners.GeometryHead result = null;
        for (int side : new int[] {-1, 1}) {
            if (note.stemDirection() == side) continue;
            float x = head.x() + side * gap * .58f;
            int center = Math.round(x), py = Math.round(head.y());
            if (center < 1 || center + 1 >= width || py < 1 || py + 1 >= height) continue;
            int labelPixels = 0;
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) {
                    int at = (py + dy) * width + center + dx;
                    if (labels[at] == OmrMeasurePostProcessor.NOTEHEAD && (raw[at] & 255) < 145) labelPixels++;
                }
            if (labelPixels < 5) continue;
            var candidate = new PrintedSlurOwners.GeometryHead(
                    head.owner(), x, head.y(), head.staffIndex(), head.staffCount(), false);
            work.take((long) Math.ceil(gap * gap * 3));
            if (!PrintedSlurOwners.headBody(raw, width, height, candidate, gap)
                    || !wideBody(raw, width, height, candidate, gap)) continue;
            if (result != null) return null;
            result = candidate;
        }
        return result;
    }

    private static boolean wideBody(
            byte[] raw, int w, int h, PrintedSlurOwners.Location head, float gap) {
        int l = Math.max(0, (int) Math.floor(head.x() - gap * .8f)),
                r = Math.min(w - 1, (int) Math.ceil(head.x() + gap * .8f)),
                rows = 0;
        for (int y = Math.max(0, Math.round(head.y() - gap * .45f));
                y < h && y <= head.y() + gap * .45f;
                y++) {
            if ((raw[y * w + l] & 255) < 165 || (raw[y * w + r] & 255) < 165) continue;
            int first = r + 1, last = l - 1, dark = 0;
            for (int x = l; x <= r; x++)
                if ((raw[y * w + x] & 255) < 165) {
                    first = Math.min(first, x);
                    last = x;
                    dark++;
                }
            if (last - first + 1 >= gap * .5f
                    && last - first + 1 <= gap * 1.8f
                    && dark >= Math.max(3, Math.ceil(gap * .25f))) rows++;
        }
        return rows >= Math.max(2, Math.ceil(gap * .18f));
    }

    private static boolean headContact(
            byte[] raw,
            int w,
            int h,
            PrintedSlurOwners.Location head,
            PrintedBeamShafts.Shaft shaft,
            float gap,
            Work budget,
            Binding context) {
        return headContact(raw, w, h, head, shaft, gap, budget, context, null);
    }

    private static boolean headContact(
            byte[] raw,
            int w,
            int h,
            PrintedSlurOwners.Location head,
            PrintedBeamShafts.Shaft shaft,
            float gap,
            Work budget,
            Binding context,
            int[] point) {
        boolean faintMode = shaft.pixels() != null && shaft.pixels().contrast;
        int l = Math.max(0, (int) Math.floor(Math.min(head.x() - gap * .8f, shaft.left()))),
                r = Math.min(w - 1, (int) Math.ceil(Math.max(head.x() + gap * .8f, shaft.right())));
        int t = Math.max(0, (int) Math.floor(head.y() - gap * .65f)),
                b = Math.min(h - 1, (int) Math.ceil(head.y() + gap * .65f));
        int cw = r - l + 1, ch = b - t + 1;
        if (cw < 1 || ch < 1) return false;
        budget.take((long) cw * ch * 9);
        boolean[] seen = new boolean[cw * ch];
        int[] queue = new int[cw * ch];
        int from = 0, to = 0;
        var bodyRows = new HashMap<Integer, int[]>();
        int bl = Math.max(0, (int) Math.floor(head.x() - gap * .8f)),
                br = Math.min(w - 1, (int) Math.ceil(head.x() + gap * .8f));
        for (int yy = t; yy <= b; yy++)
            if ((raw[yy * w + bl] & 255) >= 165 && (raw[yy * w + br] & 255) >= 165) {
                int first = br + 1, last = bl - 1, dark = 0;
                for (int xx = bl; xx <= br; xx++)
                    if ((raw[yy * w + xx] & 255) < 165) {
                        first = Math.min(first, xx);
                        last = xx;
                        dark++;
                    }
                if (last - first + 1 >= gap * .5f
                        && last - first + 1 <= gap * 1.8f
                        && dark >= Math.max(3, Math.ceil(gap * .25f)))
                    bodyRows.put(yy, new int[] {first, last});
            }
        java.util.function.BiPredicate<Integer, Integer> ownedBody =
                (x, y) -> {
                    var band = bodyRows.get(y);
                    return band != null && x >= band[0] && x <= band[1];
                };
        var witnesses = new HashMap<Integer, Optional<PrintedBeamRuleWitness.Witness>>();
        java.util.function.BiPredicate<Integer, Integer> carrier =
                (x, y) -> {
                    var at = witnesses.get(x);
                    if (at == null) {
                        float bottom = context.bottom(), staffGap = context.gap();
                        if (context.lane().track() != null
                                && context.lane().track().verifiedAt(x)) {
                            var local = context.lane().track().at(x);
                            bottom = local[0];
                            staffGap = local[1];
                        }
                        budget.take((long) Math.ceil(staffGap * 10));
                        at =
                                Optional.ofNullable(
                                        faintMode
                                                ? PrintedBeamContrastWitness.at(
                                                        raw,
                                                        w,
                                                        h,
                                                        x,
                                                        bottom,
                                                        staffGap,
                                                        budget::take)
                                                : PrintedBeamRuleWitness.at(
                                                        raw, w, h, x, bottom, staffGap));
                        witnesses.put(x, at);
                    }
                    if (at.isPresent()) return at.get().contains(y);
                    if (faintMode && (raw[y * w + x] & 255) >= 165) {
                        float bottom = context.bottom(), staffGap = context.gap();
                        if (context.lane().track() != null
                                && context.lane().track().verifiedAt(x)) {
                            budget.take(16);
                            var local = context.lane().track().at(x);
                            bottom = local[0];
                            staffGap = local[1];
                        }
                        double top = bottom - 4 * staffGap;
                        int line = (int) Math.round((y - top) / staffGap);
                        if (line >= 0
                                && line <= 4
                                && Math.abs(y - top - line * staffGap) <= staffGap * .35)
                            return true; // UNKNOWN blocks the same unowned path as carrier ink.
                    }
                    return false;
                };
        for (int y = t; y <= b; y++)
            for (int x = l; x <= r; x++)
                if (Math.abs(x - head.x()) <= gap * .35f
                        && Math.abs(y - head.y()) <= gap * .35f
                        && ((raw[y * w + x] & 255) < 165
                                || faintMode
                                        && (headForeground(raw, w, h, x, y, gap, budget)
                                                || savedPixel(shaft, raw, w, h, x, y)))
                        && (!carrier.test(x, y) || ownedBody.test(x, y))) {
                    int at = (y - t) * cw + x - l;
                    seen[at] = true;
                    queue[to++] = at;
                }
        while (from < to) {
            int at = queue[from++], x = l + at % cw, y = t + at / cw;
            for (var col : shaft.columns())
                if (x == col.x()
                        && (shaft.direction() > 0
                                ? y >= shaft.startY() && y <= col.endY()
                                : y <= shaft.startY() && y >= col.endY())) {
                    if (point != null) {
                        // Contrast recovery can reach a gap inside the shaft envelope.
                        // Continue the flood until the traced scan itself owns a pixel.
                        if (!shaft.pixels().has(x, y)) continue;
                        point[0] = x;
                        point[1] = y;
                    }
                    return true;
                }
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) {
                    int nx = x + dx, ny = y + dy;
                    if (dx == 0 && dy == 0
                            || nx < l
                            || nx > r
                            || ny < t
                            || ny > b
                            || !((raw[ny * w + nx] & 255) < 165
                                    || faintMode
                                            && (headForeground(raw, w, h, nx, ny, gap, budget)
                                                    || savedPixel(shaft, raw, w, h, nx, ny))))
                        continue;
                    boolean spine = false;
                    for (var col : shaft.columns())
                        if (nx == col.x()
                                && (shaft.direction() > 0
                                        ? ny >= shaft.startY() && ny <= col.endY()
                                        : ny <= shaft.startY() && ny >= col.endY())) spine = true;
                    if (!spine && carrier.test(nx, ny) && !ownedBody.test(nx, ny)) continue;
                    int next = (ny - t) * cw + nx - l;
                    if (!seen[next]) {
                        seen[next] = true;
                        queue[to++] = next;
                    }
                }
        }
        return false;
    }

    private static final class BindingAttempt {
        boolean ambiguous;
    }

    private static Binding bind(
            PrintedSlurOwners.GeometryHead head,
            ScoreNoteEvent note,
            List<Lane> lanes,
            byte[] raw,
            int w,
            int h,
            Work budget,
            FaintQuarterRestInk.Budget contextBudget,
            ScorePageInterpretation score,
            PrintedBeamShaftPixels.Frame pixelFrame,
            int page, PrintedBeamLocalFrame.Rows[] rows,
            PhysicalBeamFrames physicalLanes) {
        // Covers the additive attempt result and constant wrapper work, before allocation.
        FaintQuarterRestInk.charge(contextBudget, 64, 64);
        var ambiguity = new BindingAttempt();
        Binding old = bindLegacy(head, note, lanes, raw, w, h, budget, ambiguity);
        if (old != null || ambiguity.ambiguous) return old;
        Binding found = null;
        for (var lane : lanes) {
            var staff = lane.staff();
            if (staff.index() != note.staffIndex() || staff.count() != note.staffCount()) continue;
            FaintQuarterRestInk.charge(contextBudget, 64, 0);
            if (!PrintedBeamBindingRange.possible(
                    head.y(),
                    note.staffStep(),
                    staff.bottom(),
                    staff.gap(),
                    staff.gap() * .8f,
                    staff.gap() * .12f,
                    .45f)) continue;

            PrintedBeamLocalFrame.Witness frame;
            try {
                if (rows[lane.id()] == null)
                    rows[lane.id()] = new PrintedBeamLocalFrame.Rows(raw, w, staff.gap(), contextBudget);
                frame =
                        PrintedBeamLocalFrame.at(
                                pixelFrame,
                                score,
                                raw,
                                w,
                                h,
                                page,
                                head,
                                note,
                                staff,
                                contextBudget, rows[lane.id()]);
            } catch (FaintQuarterRestInk.Refusal refused) {
                throw new Limit();
            }
            if (frame == null) {
                var recovered = bindBesideTrack(head, note, lane, raw, w, h, budget);
                if (recovered == null) continue;
                if (found != null) return null;
                found = recovered;
                continue;
            }
            if (!frame.matches(
                    pixelFrame, score, raw, w, h, page, head, note, staff, contextBudget))
                throw new PrintedBeamShaftPixels.IdentityFault();
            if (found != null) return null;
            FaintQuarterRestInk.charge(contextBudget, 16, 64);
            found = new Binding(lane, frame.bottom(), frame.gap());
        }

        return found != null ? found : bindVerifiedPhysicalFrame(
                head, note, lanes, score, physicalLanes, budget);
    }

    private static Binding bindVerifiedPhysicalFrame(PrintedSlurOwners.Location head,
            ScoreNoteEvent note, List<Lane> lanes, ScorePageInterpretation score,
            PhysicalBeamFrames physicalLanes, Work budget) {
        if (physicalLanes.systems.isEmpty() || note.measureIndex() < 0 || note.measureIndex() >= score.measures().size())
            return null;
        var system = physicalLanes.systems.get(score.measures().get(note.measureIndex()));
        if (system == null || note.staffCount() != system.size()
                || note.staffIndex() < 0 || note.staffIndex() >= system.size()) return null;
        var member = system.get(note.staffIndex());
        if (head.x() < member.left || head.x() > member.right) return null;
        var phase = verifiedPhase(member, head.x());
        if (phase == null) phase = member.notePhase(head.x(), head.y());
        if (phase == null) phase = physicalLanes.bracket(member, head.x());
        if (phase == null || phase.length != 2 || Math.abs(head.y() - (phase[0] - note.staffStep() * phase[1] * .5f))
                > phase[1] * .45f) return null;
        Lane owner = null;
        float center = (member.rows[0] + member.rows[4]) * .5f;
        for (var lane : lanes) {
            budget.take(8);
            var staff = lane.staff();
            if (staff.index() != note.staffIndex() || staff.count() != note.staffCount()
                    || Math.abs((staff.top() + staff.bottom()) * .5f - center) > member.gap * 1.65f)
                continue;
            if (owner != null) return null;
            owner = lane;
        }
        return owner == null ? null : new Binding(owner, phase[0], phase[1]);
    }

    private static final float[] CONFLICTING_PHASE = new float[0];

    private static final class PhysicalBeamFrames {
        final Map<MeasureRegion, List<SelectedMeasureOrigins.PhysicalMember>> systems = new IdentityHashMap<>();
        final Map<SelectedMeasureOrigins.PhysicalMember, Map<Integer, Optional<float[]>>> samples = new IdentityHashMap<>();
        final byte[] original, prepared;
        final int width, height;
        int remainingSamples = 512;

        PhysicalBeamFrames(List<List<SelectedMeasureOrigins.PhysicalMember>> physicalSystems,
                byte[] original, byte[] prepared, int width, int height) {
            this.original = original;
            this.prepared = prepared;
            this.width = width;
            this.height = height;
            for (var system : physicalSystems)
                for (var staff : system)
                    for (var measure : staff.resolvedRegions.keySet()) systems.put(measure, system);
        }

        float[] bracket(SelectedMeasureOrigins.PhysicalMember member, float x) {
            if (original == null || original == prepared || original.length != prepared.length
                    || member.gap < 9 || member.gap > 22) return null;
            int stride = Math.round(member.gap * 2.2f);
            int left = member.left + (int) ((x - member.left) / stride) * stride;
            int right = left + stride;
            if (left <= member.left || right >= member.right) return null;
            var points = samples.computeIfAbsent(member, unused -> new HashMap<>());
            var a = sample(points, member, left);
            var b = sample(points, member, right);
            if (a == null && left - stride > member.left) {
                left -= stride;
                a = sample(points, member, left);
            } else if (b == null && right + stride < member.right) {
                right += stride;
                b = sample(points, member, right);
            }
            if (a == null || b == null || Math.abs(a[1] - b[1]) > member.gap * .12f
                    || Math.abs(a[0] - b[0]) > (right - left) * .25f) return null;
            float fraction = (x - left) / (right - left);
            return new float[]{a[0] + fraction * (b[0] - a[0]), a[1] + fraction * (b[1] - a[1])};
        }

        private float[] sample(Map<Integer, Optional<float[]>> points,
                SelectedMeasureOrigins.PhysicalMember member, int x) {
            var cached = points.get(x);
            if (cached != null) return cached.orElse(null);
            if (remainingSamples == 0) return null;
            remainingSamples--;
            var rails = member.physicalRows(x, width);
            float[] phase = null;
            if (rails != null) {
                float gap = (rails[4] - rails[0]) * .25f;
                float slope = member.track == null ? member.slope
                        : (member.track.at(x + gap)[0] - member.track.at(x - gap)[0]) / (2 * gap);
                phase = OmrMeasurePostProcessor.samplePhysicalStaff(original, prepared, width, height,
                        x, rails[4], gap, slope);
            }
            points.put(x, Optional.ofNullable(phase));
            return phase;
        }
    }

    private static float[] verifiedPhase(SelectedMeasureOrigins.PhysicalMember member, float x) {
        var proofs = new SelectedMeasureOrigins.RegisteredPitch[]{member.registeredPitch, member.verifiedSuffix,
                member.measuredTail, member.recoveredOpening == null ? null : member.recoveredOpening.pitch(),
                member.recoveredClosing == null ? null : member.recoveredClosing.pitch()};
        float[] result = null;
        for (var proof : proofs) {
            var phase = proof == null ? null : proof.at(x);
            if (phase == null) continue;
            if (result != null && (Math.abs(result[0] - phase[0]) > result[1] * .2f
                    || Math.abs(result[1] - phase[1]) > result[1] * .08f)) return CONFLICTING_PHASE;
            result = phase;
        }
        if (result == null && member.track != null && member.track.verifiedAt(x))
            result = member.track.at(x);
        return result;
    }

    /** Bracket a head outside the verified track with two raw five-rule samples on the open side. */
    private static Binding bindBesideTrack(PrintedSlurOwners.Location head,
            ScoreNoteEvent note, Lane lane, byte[] raw, int width, int height, Work work) {
        var track = lane.track();
        var staff = lane.staff();
        float nominal = staff.gap();
        if (track == null || track.verifiedAt(head.x())
                || note.beamCount() < 1 || note.stemDirection() == 0
                || (note.articulations() & NoteOrnament.GRACE) != 0) return null;

        for (int side : new int[] {-1, 1}) {
            for (int distance = 1; distance <= 8; distance++) {
                int trackX = Math.round(head.x() + side * nominal * .8f * distance);
                if (!track.verifiedAt(trackX)) continue;
                int sample = Math.round(head.x() - side * nominal * .8f);
                int confirm = Math.round(head.x() - side * nominal * 1.6f);
                if (Math.min(sample, confirm) < 0 || Math.max(sample, confirm) >= width)
                    return null;
                work.take((long) Math.ceil(nominal * 24));
                var nearest = PrintedBeamContrastWitness.at(
                        raw, width, height, sample, staff.bottom(), nominal, work::take);
                var confirmation = PrintedBeamContrastWitness.at(
                        raw, width, height, confirm, staff.bottom(), nominal, work::take);
                if (nearest == null || confirmation == null
                        || Math.abs(nearest.bottom() - confirmation.bottom()) > nominal * .18f
                        || Math.abs(nearest.gap() - confirmation.gap()) > nominal * .06f) return null;
                var verified = track.at(trackX);
                if (Math.abs(verified[0] - nearest.bottom()) > nominal * .55f
                        || Math.abs(verified[1] - nearest.gap()) > nominal * .08f) return null;
                float fraction = (head.x() - trackX) / (sample - trackX);
                float bottom = (float) (verified[0] + (nearest.bottom() - verified[0]) * fraction);
                float gap = (float) (verified[1] + (nearest.gap() - verified[1]) * fraction);
                if (Math.abs(head.y() - (bottom - note.staffStep() * gap * .5f)) > gap * .45f)
                    return null;
                return new Binding(lane, bottom, gap);
            }
        }
        return null;
    }

    // Retained default entry: identical float arithmetic, acceptance and work prices.
    private static Binding bind(
            PrintedSlurOwners.Location head,
            ScoreNoteEvent note,
            List<Lane> lanes,
            byte[] raw,
            int w,
            int h,
            Work budget) {
        return bindLegacy(head, note, lanes, raw, w, h, budget, null);
    }

    private static Binding bindLegacy(
            PrintedSlurOwners.Location head,
            ScoreNoteEvent note,
            List<Lane> lanes,
            byte[] raw,
            int w,
            int h,
            Work budget,
            BindingAttempt ambiguity) {
        Binding found = null;
        for (var lane : lanes) {
            var s = lane.staff();
            if (s.index() != note.staffIndex() || s.count() != note.staffCount()) continue;
            float bottom, gap;
            if (lane.track() != null && lane.track().verifiedAt(head.x())) {
                var at = lane.track().at(head.x());
                bottom = at[0];
                gap = at[1];
            } else {
                // Both searched columns use the same nominal row. Their last
                // observed bands bound the interpolated bottom before any scan.
                float phaseLimit = Math.max(2, (int) Math.ceil(s.gap() * .4)) + 1f;
                float pitchLimit = note.staffCount() == 1 && note.staffStep() >= 13
                        && note.staffStep() <= 24 && note.beamCount() >= 1 ? .801f : .451f;
                if (!PrintedBeamBindingRange.possible(head.y(), note.staffStep(), s.bottom(),
                        s.gap(), phaseLimit, s.gap() * .12001f, pitchLimit)) continue;
                PrintedBeamRuleWitness.Witness left = null, right = null;
                int lx = 0, rx = 0;
                // A long beam can cover the nearby staff rules. Only a beamed head in the
                // candidate lane may look beyond the usual range for two visible witnesses.
                int radius = note.beamCount() >= 1 && note.stemDirection() != 0
                        && Math.abs(head.y() - (s.bottom() - note.staffStep() * s.gap() * .5f))
                                <= s.gap() * 1.4f ? 56 : 16;
                for (int d = 1; d <= radius && (left == null || right == null); d++) {
                    int step = Math.max(1, Math.round(s.gap() * .8f * d));
                    int a = Math.round(head.x()) - step, b = Math.round(head.x()) + step;
                    budget.take((long) Math.ceil(s.gap() * 12));
                    if (left == null && a >= 0) {
                        left =
                                PrintedBeamContrastWitness.at(
                                        raw, w, h, a, s.bottom(), s.gap(), budget::take);
                        if (left != null) lx = a;
                    }
                    if (right == null && b < w) {
                        right =
                                PrintedBeamContrastWitness.at(
                                        raw, w, h, b, s.bottom(), s.gap(), budget::take);
                        if (right != null) rx = b;
                    }
                }
                if (left == null || right == null) continue;
                // Preserve the established float offset arithmetic and its work path
                // whenever the supplied spacing already fits both observed witnesses.
                double loL = Double.NEGATIVE_INFINITY,
                        hiL = Double.POSITIVE_INFINITY,
                        loR = loL,
                        hiR = hiL;
                for (int line = 0; line < 5; line++) {
                    var a = left.rules().get(line);
                    var b = right.rules().get(line);
                    double offset = (4 - line) * s.gap();
                    loL = Math.max(loL, a.top() - .5 + offset);
                    hiL = Math.min(hiL, a.bottom() + .5 + offset);
                    loR = Math.max(loR, b.top() - .5 + offset);
                    hiR = Math.min(hiR, b.bottom() + .5 + offset);
                }
                double f = (head.x() - lx) / (rx - lx);
                if (loL <= hiL && loR <= hiR) {
                    if (Math.abs((loL + hiL - loR - hiR) * .5) > (rx - lx) * .2) continue;
                    bottom = (float) (((loL + hiL) * .5) * (1 - f) + ((loR + hiR) * .5) * f);
                    gap = s.gap();
                } else {
                    budget.take(128);
                    var frame = PrintedBeamRuleFrame.fit(left, right, s.gap());
                    if (frame == null
                            || Math.abs(frame.leftBottom() - frame.rightBottom()) > (rx - lx) * .2)
                        continue;
                    bottom = (float) (frame.leftBottom() * (1 - f) + frame.rightBottom() * f);
                    gap = (float) frame.gap();
                }
            }
            float residual = head.y() - (bottom - note.staffStep() * gap * .5f);
            if (Math.abs(residual) > gap * .45f) {
                if (residual < 0 || residual > gap * .80f || note.staffCount() != 1
                        || note.staffStep() < 13 || note.staffStep() > 24 || note.beamCount() < 1)
                    continue;
                budget.take(24_000);
                if (!OmrScoreInterpreter.compressedLedgerBeamPhase(raw, w, h,
                        head.x(), head.y(), bottom, gap, note.staffStep())) continue;
            }
            if (found != null) {
                if (ambiguity != null) ambiguity.ambiguous = true;
                return null;
            }
            found = new Binding(lane, bottom, gap);
        }
        return found;
    }

    private static boolean savedPixel(
            PrintedBeamShafts.Shaft shaft, byte[] raw, int w, int h, int x, int y) {
        var scan = shaft.pixels();
        if (scan == null || !scan.matches(shaft)) return false;
        scan.frame.check(raw, w, h);
        return scan.has(x, y);
    }

    private static boolean headForeground(
            byte[] raw, int w, int h, int x, int y, double gap, Work work) {
        return (raw[y * w + x] & 255) < 165
                || PrintedBeamRawContrast.neck(raw, w, h, x, y, gap, work::take)
                || PrintedBeamRawContrast.faint(raw, w, h, x, y, gap, false, work::take);
    }

    private static boolean foreground(
            byte[] raw, int w, int h, int x, int y, double gap, Work work) {
        return (raw[y * w + x] & 255) < 165
                || PrintedBeamRawContrast.faint(raw, w, h, x, y, gap, false, work::take);
    }

    // A thin staff rule may connect two stem caps after paper correction.
    // Require the same narrow strip outside the pair, with staff ownership
    // throughout the gap. Any independent beam core keeps the normal path.
    static boolean exposedStaffRule(byte[] labels, byte[] gray, int width, int height,
            int left, int right, int capA, int capB, float bottom, float gap, Work work) {
        if (!(gap >= 10 && gap <= 32) || right - left < 1.6f * gap
                || right - left > 6 * gap || Math.abs(capA - capB) > .3f * gap) return false;
        int rule = Math.round((bottom - (capA + capB) * .5f) / gap);
        if (rule < 0 || rule > 4) return false;
        int y = Math.round(bottom - rule * gap);
        int radius = Math.round(.36f * gap), inset = Math.round(.55f * gap);
        if (y < radius || y >= height - radius || left < 0 || right >= width
                || Math.abs(capA - y) > radius || Math.abs(capB - y) > radius) return false;
        int mid = (left + right) / 2;
        work.take(2L * radius + 1);
        int band = ruleBand(labels, gray, width, mid, y, radius, gap);
        if (band < 0) return false;
        int outside = Math.round(1.45f * gap);
        work.take((right - left + 2L * outside + 3) * (2 * radius + 1));
        for (int x = left + inset; x <= right - inset; x++)
            if (x != mid && ruleBand(labels, gray, width, x, y, radius, gap) != band) return false;
        for (int sign = -1; sign <= 1; sign += 2) {
            int start = sign < 0 ? left : right;
            int end = start + sign * outside;
            if (end < 0 || end >= width) continue;
            int run = 0;
            for (int d = inset; d <= outside; d++) {
                if (ruleBand(labels, gray, width, start + sign * d, y, radius, gap) != band) run = 0;
                else if (++run >= .35f * gap) return true;
            }
        }
        return false;
    }

    private static int ruleBand(byte[] labels, byte[] gray, int width, int x, int y, int radius, float gap) {
        int start = -1, end = -1;
        for (int i = 0; i <= 2 * radius; i++) {
            int at = (y + i - radius) * width + x;
            if ((gray[at] & 255) >= 165) continue;
            if (labels[at] != OmrMeasurePostProcessor.STAFF || i == 0 || i == 2 * radius) return -1;
            if (start < 0) start = i;
            else if (end != i - 1) return -1;
            end = i;
        }
        return start < 0 || end - start + 1 > .31f * gap ? -1 : start * 32 + end;
    }

    private static int carrier(
            Node a, Node b, int x, int y, byte[] labels, byte[] raw, int w, int h, Work work) {
        var lane = a.binding.lane();
        if (lane.id() != b.binding.lane().id()) return 0;
        // Keep an independently dark beam core where rule subtraction would erase the crossing.
        // The finite strip still has to connect to both owned shafts.
        if (darkBeamCrossing(labels, raw, w, h, x, y)) return 0;
        boolean verified = lane.track() != null && lane.track().verifiedAt(x);
        if (verified) {
            int original = raw[y * w + x] & 255;
            if (original < 165) return lane.ink().removesInk(x, y, original) ? 1 : 0;
        }
        var sa = a.candidates.get(0).shaft();
        var sb = b.candidates.get(0).shaft();
        double ax = (sa.left() + sa.right()) * .5,
                bx = (sb.left() + sb.right()) * .5,
                f = Math.abs(bx - ax) < 1e-6 ? 0 : (x - ax) / (bx - ax);
        double gap = a.binding.gap() + (b.binding.gap() - a.binding.gap()) * f,
                bottom = a.binding.bottom() + (b.binding.bottom() - a.binding.bottom()) * f;
        long context = ((long) a.id << 38) | ((long) b.id << 25) | x;
        if (verified) {
            work.take(16);
            var at = lane.track().at(x);
            bottom = at[0];
            gap = at[1];
        }
        var cached = lane.witnesses().get(context);
        if (cached == null) {
            work.take((long) Math.ceil(gap * 10));
            cached =
                    Optional.ofNullable(
                            PrintedBeamContrastWitness.at(raw, w, h, x, bottom, gap, work::take));
            lane.witnesses().put(context, cached);
        }
        var witness = cached.orElse(null);
        if (witness != null) return witness.contains(y) ? 1 : 0;
        var localInk = lane.localInks().get(context);
        if (localInk == null) {
            localInk =
                    new PrintedBeamLocalRuleInk(
                            null, raw, w, h, (float) bottom, (float) gap, work::take);
            lane.localInks().put(context, localInk);
        }
        if (localInk.carrier(x, y)) return 1;
        if ((raw[y * w + x] & 255) < 165 && localInk.provedAt(x, y)) return 0;
        // Unproved plausible rule pixels are UNKNOWN even inside a thick co-owned component.
        // They cannot subsidize a selected strip's non-carrier core or its terminal contact.
        if (foreground(raw, w, h, x, y, gap, work)) {
            double top = bottom - 4 * gap;
            int line = (int) Math.round((y - top) / gap);
            if (line >= 0 && line <= 4 && Math.abs(y - top - line * gap) <= gap * .35) return -1;
        }
        return 0;
    }

    private static boolean darkBeamCrossing(byte[] labels, byte[] raw, int w, int h, int x, int y) {
        if (y == 0 || y + 1 >= h) return false;
        int pixel = y * w + x;
        return labels[pixel] == 5 && (raw[pixel] & 255) < 85
                && labels[pixel - w] == 5 && (raw[pixel - w] & 255) < 100
                && labels[pixel + w] == 5 && (raw[pixel + w] & 255) < 100;
    }

    private static int carrierStrict(
            Node a, Node b, int x, int y, byte[] labels, byte[] raw, int w, int h, Work work) {
        var lane = a.binding.lane();
        if (lane.id() != b.binding.lane().id()) return 0;
        boolean verified = lane.track() != null && lane.track().verifiedAt(x);
        if (verified) return lane.ink().removesInk(x, y) ? 1 : 0;
        var sa = a.candidates.get(0).shaft();
        var sb = b.candidates.get(0).shaft();
        double ax = (sa.left() + sa.right()) * .5,
                bx = (sb.left() + sb.right()) * .5,
                f = Math.abs(bx - ax) < 1e-6 ? 0 : (x - ax) / (bx - ax);
        double gap = a.binding.gap() + (b.binding.gap() - a.binding.gap()) * f,
                bottom = a.binding.bottom() + (b.binding.bottom() - a.binding.bottom()) * f;
        long context = Long.MIN_VALUE | ((long) a.id << 38) | ((long) b.id << 25) | x;
        var cached = lane.witnesses().get(context);
        if (cached == null) {
            work.take((long) Math.ceil(gap * 10));
            cached = Optional.ofNullable(PrintedBeamRuleWitness.at(raw, w, h, x, bottom, gap));
            lane.witnesses().put(context, cached);
        }
        var witness = cached.orElse(null);
        if (witness != null) return witness.contains(y) ? 1 : 0;
        var localInk = lane.localInks().get(context);
        if (localInk == null) {
            localInk =
                    new PrintedBeamLocalRuleInk(
                            null, raw, w, h, (float) bottom, (float) gap, work::take);
            lane.localInks().put(context, localInk);
        }
        if (localInk.carrier(x, y)) return 1;
        if (localInk.provedAt(x, y)) return 0;
        // Unproved plausible rule pixels are UNKNOWN even inside a thick co-owned component.
        // They cannot subsidize a selected strip's non-carrier core or its terminal contact.
        if ((raw[y * w + x] & 255) < 165) {
            double top = bottom - 4 * gap;
            int line = (int) Math.round((y - top) / gap);
            if (line >= 0 && line <= 4 && Math.abs(y - top - line * gap) <= gap * .35) return -1;
        }
        return 0;
    }
}
