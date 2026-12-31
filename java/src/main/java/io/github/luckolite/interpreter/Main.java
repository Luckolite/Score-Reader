// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** File bridge used by the Python image/PDF frontend. No Android classes or external JARs. */
public final class Main {
    private static final int MAX_DECODE_ARGUMENTS = 21;
    static final int MAX_BRIDGE_ARGUMENTS = MAX_DECODE_ARGUMENTS + 2;

    private Main() {}

    private record CameraRecovery(
            CameraPaperBoundary.MaskedRasters rasters, TablaturePlatform.Prepared tabs,
            SheetInterpreter.AnalyzedPage decoded) implements CameraPaperBoundary.Recovery {
        public ScorePageInterpretation score() {
            return decoded.score();
        }
    }

    private static CameraRecovery retryCameraPage(
            CameraPaperBoundary paper, ScorePageInterpretation original,
            byte[] labels, byte[] gray, byte[] decoderGray, int width, int height,
            SheetInterpreter.Annotations annotations, int physicalPage,
            ScoreMeterChange initialMeter, int initialKey, boolean standardViolin) throws Exception {
        return paper.retry(original, labels, gray, decoderGray, gray, width, height, rasters -> {
            var tabs = TablaturePlatform.prepare(
                    rasters.gray(), width, height, annotations.words(), annotations.tabWords());
            if (!tabs.recognized().isEmpty()) return null;
            var decoded = SheetInterpreter.analyzeWithPrintedSources(
                    rasters.labels(), rasters.gray(), width, height, annotations, null, physicalPage,
                    rasters.companion(), tabs, initialMeter, initialKey, standardViolin);
            return new CameraRecovery(rasters, tabs, decoded);
        });
    }

    private record ReviewInput(byte[] rasterDigest, int width, int height,
            SheetInterpreter.Annotations annotations, int page, ScoreMeterChange meter, int key,
            boolean standardViolin) {
        boolean matches(ReviewInput other) {
            return width == other.width && height == other.height && page == other.page
                    && key == other.key && standardViolin == other.standardViolin
                    && meter.equals(other.meter) && annotations.equals(other.annotations)
                    && Arrays.equals(rasterDigest, other.rasterDigest);
        }
    }

    private record ReadFrame(byte[] labels, byte[] gray, byte[] decoderGray, TablaturePlatform.Prepared tabs,
            SheetInterpreter.AnalyzedPage decoded) {}

    private record ReviewPreview(ReviewInput input, Map<String, Object> result, ReadFrame frame) {}

    static final class ReviewSession {
        private ReviewPreview preview;
    }

    public static void main(String[] args) throws Exception {
        decode(args, null);
    }

    static void decode(String[] args, ReviewSession session) throws Exception {
        int length = args.length;
        if (length >= 7 && args[length-2].equals("--source-meter-crops")) {
            try (var scope = SourceMeterCropExchange.open(args[length-1])) {
                decodePage(java.util.Arrays.copyOf(args, length-2), session);
            }
        } else {
            decodePage(args, session);
        }
    }

    private static void decodePage(String[] args, ReviewSession session) throws Exception {
        try (var trace = StructuralReviewTrace.open(args)) {
            decodePage(args, session, trace);
        }
    }

    private static void decodePage(String[] args, ReviewSession session, StructuralReviewTrace trace) throws Exception {
        var previous = session == null ? null : session.preview;
        if (session != null) session.preview = null;
        if (args.length < 5 || args.length > MAX_DECODE_ARGUMENTS || args.length % 2 != 1)
            throw new IllegalArgumentException(
                    "Expected page, output, meter, key and optional page-index, decoder-gray and"
                        + " instrument and crop transport pairs");
        int physicalPage = -1;
        Path decoderRaster = null, review = null, cropReview = null, rosterPacket = null;
        InheritedMeterProof meterProof = null;
        boolean reportMeter = false;
        String expectedDocumentSha = null;
        String layoutMode = null;
        Path cropRequest = null, cropResponse = null, cropSource = null;
        boolean standardViolin = false, detailAvailable = false, autoMeter = false;
        for (int i = 5; i < args.length; i += 2) {
            if (args[i].equals("--layout") && layoutMode == null) {
                layoutMode = args[i + 1];
            } else if (args[i].equals("--staff-roster-raster") && rosterPacket == null) {
                rosterPacket = Paths.get(args[i + 1]);
            } else if (args[i].equals("--review-raster") && review == null) {
                review = Paths.get(args[i + 1]);
            } else if (args[i].equals("--review-crop-raster") && cropReview == null) {
                cropReview = Paths.get(args[i + 1]);
            } else if (args[i].equals("--page-index") && physicalPage == -1) {
                physicalPage = Integer.parseInt(args[i + 1]);
                if (physicalPage < 0 || physicalPage > 100000)
                    throw new IllegalArgumentException("Physical source page must be 0..100000");
            } else if (args[i].equals("--report-meter-evidence") && !reportMeter && args[i + 1].equals("1")) {
                reportMeter = true;
            } else if (args[i].equals("--verified-meter") && meterProof == null) {
                meterProof = InheritedMeterProof.read(Paths.get(args[i + 1]));
            } else if (args[i].equals("--source-document") && expectedDocumentSha == null) {
                expectedDocumentSha = args[i + 1];
            } else if (args[i].equals("--decoder-gray") && decoderRaster == null) {
                decoderRaster = Paths.get(args[i + 1]);
            } else if (args[i].equals("--crop-source") && cropSource == null) {
                cropSource = Paths.get(args[i + 1]);
            } else if ((args[i].equals("--request-crop") || args[i].equals("--request-detail")) && cropRequest == null && cropResponse == null) {
                detailAvailable = args[i].equals("--request-detail");
                cropRequest = Paths.get(args[i + 1]);
            } else if ((args[i].equals("--supply-crop") || args[i].equals("--supply-auto-crop"))
                    && cropRequest == null && cropResponse == null) {
                autoMeter = args[i].equals("--supply-auto-crop");
                cropResponse = Paths.get(args[i + 1]);
            } else if (args[i].equals("--instrument")
                    && !standardViolin
                    && args[i + 1].equals("violin")) {
                standardViolin = true;
            } else
                throw new IllegalArgumentException("Unknown, invalid or duplicate decoder option");
        }
        int numerator = Integer.parseInt(args[2]), denominator = Integer.parseInt(args[3]);
        var initialMeter = new ScoreMeterChange(0, numerator, denominator);
        int initialKey = Integer.parseInt(args[4]);
        if (initialKey < -7 || initialKey > 7)
            throw new IllegalArgumentException("Key must be -7..7");
        byte[] labels, gray;
        int width, height;
        var annotations = SheetInterpreter.Annotations.EMPTY;
        try (var in =
                new DataInputStream(new BufferedInputStream(
                        new GZIPInputStream(Files.newInputStream(Paths.get(args[0])), 32 * 1024)))) {
            if (in.readInt() != 0x52535031) throw new IOException("Not an RSP1 page");
            width = in.readInt();
            height = in.readInt();
            long size = (long) width * height;
            if (width < 1 || height < 1 || size > 20_000_000)
                throw new IOException("Invalid page dimensions");
            labels = new byte[(int) size];
            gray = new byte[(int) size];
            try {
                in.readFully(labels);
                in.readFully(gray);
            } catch (EOFException error) {
                if (error.getMessage() != null) throw error;
                throw new EOFException("Truncated page pixels");
            }
            int first = in.read();
            if (first != -1) {
                int magic =
                        (first << 24)
                                | (in.readUnsignedByte() << 16)
                                | (in.readUnsignedByte() << 8)
                                | in.readUnsignedByte();
                if (magic != 0x4f435231) throw new IOException("Unsupported annotation data");
                var numbers = readNumbers(in);
                var tempos = readNumbers(in);
                var rests = readNumbers(in);
                var words = readWords(in, readCount(in));
                int count = readCount(in);
                var meters = new ArrayList<ScoreMeterChange>(count);
                for (int i = 0; i < count; i++)
                    meters.add(new ScoreMeterChange(in.readInt(), in.readInt(), in.readInt()));
                List<SheetInterpreter.Word> nativeTabWords = List.of();
                int next = in.read();
                if (next != -1) {
                    count =
                            (next << 24)
                                    | (in.readUnsignedByte() << 16)
                                    | (in.readUnsignedByte() << 8)
                                    | in.readUnsignedByte();
                    if (count < 0 || count > 10000)
                        throw new IOException("Annotation limit exceeded");
                    nativeTabWords = readWords(in, count);
                }
                if (in.read() != -1) throw new IOException("Unexpected trailing bytes");
                annotations =
                        new SheetInterpreter.Annotations(
                                numbers, tempos, rests, words, meters, nativeTabWords);
            }
        }
        byte[] decoderGray = null;
        if (decoderRaster != null) {
            if (Files.size(decoderRaster) != (long) width * height)
                throw new IOException("Decoder raster length differs from source");
            decoderGray = Files.readAllBytes(decoderRaster);
        }
        trace.frame(physicalPage, width, height);
        boolean bridge = cropRequest != null || cropResponse != null;
        if (meterProof != null && (bridge || review != null))
            throw new IOException("Verified meter requires an isolated decode request");
        if (meterProof != null && !meterProof.document().equals(expectedDocumentSha)) meterProof = null;
        // A structural reread compares against the already supplied camera crop.
        // It cannot create a new crop request or share the staff-roster retry.
        if (review != null && (cropRequest != null || rosterPacket != null))
            throw new IOException("Conflicting retry requests");
        if (cropReview != null && (cropResponse == null || review != null || rosterPacket != null))
            throw new IOException("A crop reread requires its original crop response");
        boolean standardRoute = annotations.tabWords().isEmpty()
                || !TablatureDecoder.hasPrintedAuthority(
                        TablaturePlatform.prepare(gray, width, height, annotations.words(), annotations.tabWords())
                                .recognized());
        var probe = new DistantSheet.Probe();
        var regions = bridge && standardRoute
                ? ScoreLayoutMapping.regions(layoutMode == null ? "auto" : layoutMode, gray, width, height)
                : List.<ScoreImageLayout.Region>of();
        if (bridge && standardRoute && regions.isEmpty()) trace.event("layout", "skipped", "noProposal");
        var proposal = regions.isEmpty() ? CameraPaperBoundary.perspective(gray, width, height, probe) : null;
        boolean rescue = proposal == null;
        DistantSheet.Original source = null;
        if (standardRoute && (!regions.isEmpty()
                || (proposal == null ? probe.pending() : proposal.distant))) {
            if (detailAvailable && cropSource == null) {
                trace.event(regions.isEmpty() ? "camera" : "layout", "requested", "source");
                Files.write(Paths.get(args[1]), json(Map.of("sourceRequest", true)).getBytes(StandardCharsets.UTF_8));
                return;
            }
            source = DistantSheet.readOriginal(cropSource);
            if (proposal == null && regions.isEmpty()) proposal = probe.verify(source, width, height);
        }
        Map<String, Object> result = regions.isEmpty()
                ? tryCameraPage(trace, "camera", proposal, labels, gray, decoderGray, width, height, annotations, physicalPage,
                        initialMeter, initialKey, standardViolin, cropRequest, cropResponse, source, rescue, autoMeter, cropReview)
                : tryLayout(trace, regions, gray, width, height, annotations, physicalPage, initialMeter, initialKey,
                        standardViolin, cropRequest, cropResponse, source, cropReview);
        if (result == null) {
            result = tryCurvedCameraPage(trace, labels, gray, decoderGray, width, height, annotations,
                    physicalPage, initialMeter, initialKey, standardViolin);
        }
        if (result == null) {
            var roll = CameraStaffRoll.detect(labels, gray, width, height);
            result = tryCameraPage(trace, "roll", roll, labels, gray, decoderGray, width, height, annotations,
                    physicalPage, initialMeter, initialKey, standardViolin, null, null, null, false, false, null);
        }
        if (result != null && result.get("measureGridCandidate") instanceof MeasureGridReview.Evidence grid
                && grid.needsDetail()) {
            // Compare in source coordinates: candidate camera results have already been projected.
            // Repeat the same selection on the response. A partial raw win must
            // remain the reference frame when a detail raster arrives.
            var selected = grid;
            if (cropResponse == null && !result.containsKey("pageLayout")) {
                var raw = readFrame(labels, gray, decoderGray, width, height, annotations,
                        physicalPage, initialMeter, initialKey, standardViolin, false, meterProof);
                if (TablatureDecoder.hasPrintedAuthority(raw.tabs().recognized())) {
                    trace.primary("raw", "rejected", "tablature", grid);
                } else {
                    var check = trace.comparison();
                    var evidence = measureGrid(raw, width, height);
                    boolean accepted = false;
                    if (MeasureGridReview.strongerAcrossFrames(grid, evidence, raw.decoded().score(), check)) {
                        var candidate = finishPage(raw, width, height, annotations, physicalPage,
                                initialMeter, initialKey, standardViolin, null, raw.decoded().score());
                        accepted = MeasureGridReview.comparable(sourceHeads(result, width, height),
                                sourceHeads(candidate, width, height), check);
                        if (accepted) {
                            result = candidate;
                            selected = evidence;
                        }
                    }
                    trace.decision("raw", accepted, grid, evidence, check);
                }
            } else {
                trace.primary("raw", "skipped", "registeredFrame", grid);
            }
            boolean eligible = width >= 1024 && cropReview == null && !result.containsKey("pageLayout");
            boolean request = eligible && review == null && bridge;
            if (retainGridReview(result, selected, request) && eligible) {
                if (review != null) {
                    var alternative = reviewPage(trace, review, gray, width, height, annotations, physicalPage,
                            initialMeter, initialKey, standardViolin, null, result, null, 0, null, selected);
                    if (alternative != null) result = alternative;
                } else if (request) trace.primary("grid", "requested", "detail", selected);
            }
        }
        if (result != null && result.containsKey("measureGridCandidate")) result.remove("measureGridCandidate");
        if (result == null) {
            // The pipe sees both the preview and the response. Verify raster
            // content and the complete decoder context before reusing the preview.
            ReviewInput reviewInput = null;
            if (session != null && width >= 1024 && standardRoute && !SourceMeterCropExchange.hasResponses()
                    && (cropRequest != null || (review != null && previous != null))) {
                var digest = java.security.MessageDigest.getInstance("SHA-256");
                digest.update(labels);
                digest.update(gray);
                if (decoderGray != null) digest.update(decoderGray);
                reviewInput = new ReviewInput(digest.digest(), width, height, annotations, physicalPage,
                        initialMeter, initialKey, standardViolin);
            }
            ReadFrame base;
            if (review != null && previous != null && reviewInput != null
                    && reviewInput.matches(previous.input())) {
                trace.event("raw", "accepted", "reusedPreview");
                result = previous.result();
                base = previous.frame();
            } else {
                trace.event("raw", "selected", "fallback");
                base = readFrame(labels, gray, decoderGray, width, height,
                        annotations, physicalPage, initialMeter, initialKey, standardViolin, false, meterProof);
                result = finishPage(base, width, height, annotations, physicalPage,
                        initialMeter, initialKey, standardViolin, null, base.decoded().score());
            }
            if (width >= 1024 && (review != null || cropRequest != null) && standardRoute
                    && ((List<?>) result.get("tablatureWarnings")).isEmpty()
                    && result.get("score") instanceof ScorePageInterpretation score) {
                var request = RecognitionReview.plan(score, initialMeter, width, physicalPage,
                        (int[]) result.getOrDefault("timingReviewMeasures", new int[0]), labels, gray, height);
                int reduced = LargeStaffReview.width(score, gray, width, height);
                var grid = base == null ? new MeasureGridReview.Evidence(0, 0) : measureGrid(base, width, height);
                boolean needsDetail = request.needed() || reduced > 0 || grid.needsDetail();
                trace.primary("grid", grid.needsDetail() ? "uncertain" : "retained",
                        grid.needsDetail() ? "boundaryEvidence" : "noDetail", grid);
                if (needsDetail && review != null) {
                    var alternative = reviewPage(trace, review, gray, width, height, annotations, physicalPage,
                            initialMeter, initialKey, standardViolin, score, result, request, reduced, base, grid);
                    if (alternative != null) result = alternative;
                    else if (grid.needsDetail()) result.put("measureGridUncertain", true);
                } else if (needsDetail && cropRequest != null) {
                    trace.primary("retry", "requested", reduced > 0 ? "largeStaff"
                            : grid.needsDetail() ? "grid" : "recognition", grid);
                    if (reviewInput != null) {
                        boolean retainFrame = grid.needsDetail() || request.partialRhythm() && reduced == 0
                                && base.gray() == gray && DenseFlagClosure.hasDenseLane(base.decoded().score());
                        var retained = retainFrame ? base : null;
                        session.preview = new ReviewPreview(reviewInput, new LinkedHashMap<>(result), retained);
                    }
                    result.put("reviewRequest", true);
                    if (reduced > 0) result.put("reviewWidth", reduced);
                    if (grid.needsDetail()) {
                        result.put("measureGridUncertain", true);
                        result.put("structureReviewRequested", true);
                        if (physicalPage >= 0 && reduced == 0 && base.gray() == gray)
                            result.put("reviewFrameVersion", 1);
                    }
                    if (grid.needsDetail() || reduced > 0 || physicalPage > 0 || width == 2048
                            || !score.meterChanges().isEmpty()) result.put("deepReviewRequested", true);
                }
            }
            if ((cropRequest != null || rosterPacket != null) && result.get("tablatureWarnings") instanceof List<?> warnings
                    && warnings.isEmpty() && base.tabs().recognized().isEmpty()
                    && base.gray() == gray) {
                var before = base.decoded().score();
                boolean empty = before.notes().isEmpty() && before.measures().isEmpty();
                if (empty || !before.notes().isEmpty()) {
                    var evidence = StaffRosterReview.plan(before, labels, gray, width, height);
                    var crops = evidence == null ? List.<StaffRosterReview.Crop>of()
                            : StaffRosterReview.crops(evidence, empty, width, height);
                    var system = crops.isEmpty()
                            ? SystemStaffRosterReview.plan(before, labels, gray, width, height) : null;
                    var tail = crops.isEmpty() && system == null
                            ? TrailingStaffSystemReview.plan(before, labels, gray, width, height) : null;
                    var physical = base.decoded().physicalStaffs();
                    boolean provedPart = result.containsKey("printedGrandStaff");
                    boolean incompleteRoster = physical.size() >= 5 && physical.size() % 2 == 1;
                    boolean canRectifyHeaders = !provedPart && physical.size() >= 4 && physical.size() % 2 == 0
                            && physical.stream().allMatch(row -> row.count() == 2);
                    var gap = crops.isEmpty() && system == null && tail == null
                            && (provedPart || incompleteRoster || canRectifyHeaders)
                            ? GapStaffSystemReview.plan(before, labels, gray, width, height) : null;
                    PrintedGrandStaff.Pair candidatePart = null;
                    if (!provedPart && gap != null) {
                        if (incompleteRoster) {
                            candidatePart = gapPart(physical, before, gap, gray, base.decoderGray(), width, height);
                        } else if (gap.projectedRails()) {
                            float slope = StaffLabelProjection.estimateCroppedRoll(labels, width, height);
                            candidatePart = PrintedGrandStaff.projectedHeaders(
                                    physical, before, gray, base.decoderGray(), width, height, slope);
                        }
                    }
                    if (!provedPart && candidatePart == null) gap = null;
                    if (system != null) crops = system.crops();
                    if (tail != null) crops = tail.crops();
                    if (gap != null) crops = gap.crops();
                    if (!crops.isEmpty()) {
                        if (rosterPacket == null) {
                            result.put("staffRosterRequest", crops.stream().map(StaffRosterReview.Crop::message).toList());
                        } else {
                            var restored = system == null && tail == null && gap == null
                                    ? rosterDetail(rosterPacket, crops, evidence, annotations, physicalPage,
                                            initialMeter, initialKey, standardViolin, base, result, width, height)
                                    : systemRosterDetail(rosterPacket, system, tail, gap, candidatePart, crops, annotations, physicalPage,
                                            initialMeter, initialKey, standardViolin, base, result, width, height);
                            if (restored != null) {
                                restored.put("staffRosterAccepted", true);
                                result = restored;
                            }
                        }
                    }
                }
            }
            if (reportMeter && physicalPage >= 0 && base.tabs().recognized().isEmpty()) {
                var evidence = AdjacentMeterObservation.observe(result, labels, gray,
                        decoderGray == null ? gray : decoderGray, width, height);
                if (!evidence.isEmpty()) result.put("meterEvidence", evidence);
            }
        }
        Files.writeString(Paths.get(args[1]), json(result) + "\n", StandardCharsets.UTF_8);
    }

    private static Map<String,Object> rosterDetail(Path response, List<StaffRosterReview.Crop> crops,
            StaffRosterReview.Evidence source, SheetInterpreter.Annotations annotations, int page,
            ScoreMeterChange meter, int key, boolean violin, ReadFrame base, Map<String,Object> original,
            int width, int height) throws Exception {
        byte[] labels = base.labels(), gray = base.gray();
        var before = base.decoded().score();
        var first = crops.get(0);
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(response)))) {
            byte[] expected = java.security.MessageDigest.getInstance("SHA-256").digest(gray);
            if (!Arrays.equals(in.readNBytes(expected.length), expected)) return null;
            var projection = first.perspective(width, height);
            var freshAnnotations = projection.rectify(annotations);
            var fresh = readStaffRoster(in, first, freshAnnotations, page, meter, key, violin);
            if (fresh == null) return null;
            if (crops.size() == 2) {
                var second = crops.get(1);
                var checkAnnotations = second.perspective(width, height).rectify(annotations);
                var check = readStaffRoster(in, second, checkAnnotations, page, meter, key, violin);
                if (check == null || in.read() != -1) return null;
                var a = finishPage(fresh, first.width(), first.height(), freshAnnotations, page, meter, key,
                        violin, null, fresh.decoded().score());
                var b = finishPage(check, second.width(), second.height(), checkAnnotations, page, meter, key,
                        violin, null, check.decoded().score());
                var aScore = (ScorePageInterpretation) a.get("score");
                boolean sameClock = Arrays.equals((float[]) a.get("measureBeats"), (float[]) b.get("measureBeats"));
                boolean sameNotes = sameRosterEvents(a, b);
                boolean sourceWitness = StaffRosterReview.corroboratesEmpty(aScore, first,
                        (ScorePageInterpretation) b.get("score"), second, source, labels, gray, width, height);
                if (!sameClock || !sameNotes || !sourceWitness) return null;
                CameraSourceProjection.restore(a, aScore, projection, width, height, first.width(), first.height());
                return a;
            }
            if (in.read() != -1) return null;
            var merged = StaffRosterReview.recover(before, fresh.decoded().score(), source, labels, gray,
                    width, height, key, meter);
            if (merged == before) return null;
            var result = finishPage(base, width, height, annotations, page, meter, key, violin, null, merged);
            int kept = source.owner(before.notes().get(0).pageY() * height);
            if (!stableStaffRoster(original, result, kept)) return null;
            var detail = finishPage(fresh, first.width(), first.height(), freshAnnotations, page, meter, key,
                    violin, null, fresh.decoded().score());
            if (!Arrays.equals((float[]) result.get("measureBeats"), (float[]) detail.get("measureBeats"))
                    || !rosterEventCounts(eventsOnStaff(result, 1 - kept)).equals(
                            rosterEventCounts(eventsOnStaff(detail, 1 - kept)))) return null;
            return result;
        } catch (IOException unusableDetail) {
            return null;
        }
    }

    // A partial physical row in the omitted system must not erase the proof
    // of the braced systems on either side. The crop pair proves the omitted
    // system separately before this candidate part can be exported.
    private static PrintedGrandStaff.Pair gapPart(List<PlayingTechniqueDetector.Staff> physical,
            ScorePageInterpretation score, GapStaffSystemReview.Plan plan,
            byte[] gray, byte[] corrected, int width, int height) {
        if (plan.system() == 0) return null;
        var retained = new ArrayList<PlayingTechniqueDetector.Staff>();
        int partial = 0;
        for (var row : physical) {
            if (row.index() == 0 && row.count() == 1 && row.top() >= plan.sourceTop()
                    && row.bottom() <= plan.sourceBottom()
                    && (matchesRail(row, plan.evidence().upper()) || matchesRail(row, plan.evidence().lower()))) {
                partial++;
            } else {
                retained.add(row);
            }
        }
        return partial == 1 ? PrintedGrandStaff.find(retained, score, gray, width, height, corrected) : null;
    }

    private static boolean matchesRail(PlayingTechniqueDetector.Staff observed, StaffRosterReview.Rail proved) {
        float gap = proved.gap();
        return Math.abs(observed.top() - proved.top()) <= .5f * gap
                && Math.abs(observed.bottom() - proved.bottom()) <= .5f * gap
                && Math.abs(observed.gap() - gap) <= .2f * gap;
    }

    private static Map<String,Object> systemRosterDetail(Path response, SystemStaffRosterReview.Plan plan,
            TrailingStaffSystemReview.Plan tail, GapStaffSystemReview.Plan gap, PrintedGrandStaff.Pair candidatePart,
            List<StaffRosterReview.Crop> crops,
            SheetInterpreter.Annotations annotations, int page, ScoreMeterChange opening, int key, boolean violin,
            ReadFrame base, Map<String,Object> original, int width, int height) throws Exception {
        var primary = base.decoded().score();
        var first = crops.get(0);
        var second = crops.get(1);
        int firstBar = plan != null ? plan.bars().first()
                : gap != null ? gap.before() - 1 : primary.measures().size() - 1;
        int localKey = firstBar < 0 ? key
                : measureKeys(primary.measures().size(), key, primary.keyChanges())[firstBar];
        ScoreMeterChange localMeter = opening;
        for (var meter : primary.meterChanges()) {
            if (meter.measureIndex() > firstBar) break;
            localMeter = new ScoreMeterChange(0, meter.numerator(), meter.denominator());
        }
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(response)))) {
            byte[] expected = java.security.MessageDigest.getInstance("SHA-256").digest(base.gray());
            if (!Arrays.equals(in.readNBytes(expected.length), expected)) return null;
            var firstAnnotations = first.perspective(width, height).rectify(annotations);
            var a = readStaffRoster(in, first, firstAnnotations, page, localMeter, localKey, violin);
            if (a == null) return null;
            var secondAnnotations = second.perspective(width, height).rectify(annotations);
            var b = readStaffRoster(in, second, secondAnnotations, page, localMeter, localKey, violin);
            if (b == null || in.read() != -1) return null;
            var aScore = a.decoded().score();
            var bScore = b.decoded().score();
            if (gap != null) {
                var aligned = GapStaffSystemReview.rejectOpeningAlias(aScore, bScore, gap,
                        base.labels(), base.gray(), width, height);
                aScore = aligned.first();
                bScore = aligned.second();
            }
            var merged = plan != null
                    ? SystemStaffRosterReview.recover(primary, aScore, bScore, plan,
                            base.labels(), base.gray(), width, height, key, opening)
                    : gap != null ? GapStaffSystemReview.recover(primary, aScore, bScore, gap,
                            base.labels(), base.gray(), width, height)
                    : TrailingStaffSystemReview.append(primary, aScore, bScore, tail,
                            base.labels(), base.gray(), width, height);
            if (merged == primary) {
                if (gap != null) original.put("staffRosterContrastRequested", true);
                return null;
            }
            if (gap != null && (gap.projectedRails() || candidatePart != null)
                    && !GapStaffSystemReview.agreedInheritedPitch(primary, aScore, gap, key)) return null;
            var detail = finishPage(a, first.width(), first.height(), firstAnnotations, page, localMeter, localKey,
                    violin, null, aScore);
            var check = finishPage(b, second.width(), second.height(), secondAnnotations, page, localMeter, localKey,
                    violin, null, bScore);
            if (candidatePart != null && (!candidatePart.equals(detail.get("printedGrandStaff"))
                    || !candidatePart.equals(check.get("printedGrandStaff")))) return null;
            var beats = (float[]) original.get("measureBeats");
            var detailBeats = (float[]) detail.get("measureBeats");
            if (plan != null) {
                if (!Arrays.equals(Arrays.copyOfRange(beats, firstBar, plan.bars().afterLast()), detailBeats)
                        || !sameRosterEvents(detail, check)) return null;
            } else {
                float expectedBeats = localMeter.quarterBeats();
                if (beats.length != primary.measures().size() || firstBar >= 0 && beats[firstBar] != expectedBeats
                        || !completeTailClock(detail, detailBeats, expectedBeats)
                        || !rosterEventCounts((List<?>) detail.get("events"), true).equals(
                                rosterEventCounts((List<?>) check.get("events"), true))) return null;
            }
            if (!Arrays.equals(detailBeats, (float[]) check.get("measureBeats"))) return null;
            var updated = finishPage(base, width, height, annotations, page, opening, key, violin, null, merged);
            boolean stable = plan != null ? stableSystemRoster(original, updated, detail, plan)
                    : gap != null ? stableGapRoster(original, updated, detail, gap)
                    : stableTrailingRoster(original, updated, detail);
            if (!stable) return null;
            // The original physical staff list ends before the recovered system.
            if (plan == null && original.containsKey("printedGrandStaff"))
                updated.put("printedGrandStaff", original.get("printedGrandStaff"));
            else if (candidatePart != null) updated.put("printedGrandStaff", candidatePart);
            return updated;
        } catch (IOException unusableDetail) {
            return null;
        }
    }

    private static boolean stableSystemRoster(Map<String,Object> original, Map<String,Object> updated,
            Map<String,Object> detail, SystemStaffRosterReview.Plan plan) {
        var beats = (float[]) original.get("measureBeats");
        if (!Arrays.equals(beats, (float[]) updated.get("measureBeats"))) return false;
        var before = (ScorePageInterpretation) original.get("score");
        var after = (ScorePageInterpretation) updated.get("score");
        if (!sameRosterContext(before, after)) return false;
        var bars = plan.bars();
        int missing = 1 - plan.kept();
        Map<Map<?,?>,Integer> retained = new HashMap<>(), added = new HashMap<>(), prior = new HashMap<>();
        for (Object item : (List<?>) original.get("events")) {
            var event = (Map<?,?>) item;
            prior.merge(systemEvent(event, bars.contains((int) event.get("measureIndex"))), 1, Integer::sum);
        }
        for (Object item : (List<?>) updated.get("events")) {
            var event = (Map<?,?>) item;
            boolean local = bars.contains((int) event.get("measureIndex"));
            if (local && (int) event.get("staffIndex") == missing) added.merge(localClockEvent(event, 0, 0), 1, Integer::sum);
            else retained.merge(systemEvent(event, local), 1, Integer::sum);
        }
        if (!prior.equals(retained) || added.isEmpty()) return false;
        double offset = 0;
        for (int i = 0; i < bars.first(); i++) offset += beats[i];
        Map<Map<?,?>,Integer> expected = new HashMap<>();
        for (Object item : eventsOnStaff(detail, missing))
            expected.merge(localClockEvent((Map<?,?>) item, bars.first(), offset), 1, Integer::sum);
        return expected.equals(added);
    }

    private static boolean completeTailClock(Map<String,Object> detail, float[] beats, float expected) {
        if (beats.length == 0) return false;
        long barTicks = Math.round(expected * 48_000d);
        var coverage = new long[beats.length][2];
        for (float beat : beats) if (beat != expected) return false;
        var ordered = ((List<?>) detail.get("events")).stream().map(item -> (Map<?,?>) item)
                .sorted(Comparator.comparingDouble(event -> ((Number) event.get("startBeat")).doubleValue()))
                .toList();
        for (var event : ordered) {
            int bar = (int) event.get("measureIndex"), staff = (int) event.get("staffIndex");
            if (bar < 0 || bar >= beats.length || staff < 0 || staff > 1
                    || Boolean.TRUE.equals(event.get("durationFallback"))) return false;
            double at = ((Number) event.get("startBeat")).doubleValue();
            double duration = ((Number) event.get("durationBeats")).doubleValue();
            long start = Math.round(at * 48_000d) - bar * barTicks;
            long end = Math.round((at + duration) * 48_000d) - bar * barTicks;
            if (start < 0 || end <= start || start > coverage[bar][staff] || end > barTicks) return false;
            coverage[bar][staff] = Math.max(end, coverage[bar][staff]);
        }
        for (long[] staffEnds : coverage)
            if (staffEnds[0] != barTicks || staffEnds[1] != barTicks) return false;
        return true;
    }

    private static boolean stableGapRoster(Map<String,Object> original, Map<String,Object> updated,
            Map<String,Object> detail, GapStaffSystemReview.Plan plan) {
        var before = (ScorePageInterpretation) original.get("score");
        var after = (ScorePageInterpretation) updated.get("score");
        int cut = plan.before();
        var localBeats = (float[]) detail.get("measureBeats");
        int count = localBeats.length, end = cut + count;
        var oldBeats = (float[]) original.get("measureBeats");
        var newBeats = (float[]) updated.get("measureBeats");
        if (newBeats.length != oldBeats.length + count || before.measures().size() != oldBeats.length
                || after.measures().size() != newBeats.length
                || !Arrays.equals(Arrays.copyOf(oldBeats, cut), Arrays.copyOf(newBeats, cut))
                || !Arrays.equals(localBeats, Arrays.copyOfRange(newBeats, cut, end))
                || !Arrays.equals(Arrays.copyOfRange(oldBeats, cut, oldBeats.length),
                        Arrays.copyOfRange(newBeats, end, newBeats.length))) return false;
        var restoredNotes = after.notes().stream()
                .filter(note -> note.measureIndex() >= cut && note.measureIndex() < end).toList();
        var projected = ScoreMeasureInsertion.insert(before, cut, plan.system(),
                after.measures().subList(cut, end), restoredNotes);
        if (projected == before || !projected.equals(after)) return false;

        int[] retainedOwners = new int[before.notes().size()];
        int[] recoveredOwners = new int[restoredNotes.size()];
        int nextRetained = 0, nextRecovered = 0;
        for (int i = 0; i < after.notes().size(); i++) {
            int bar = after.notes().get(i).measureIndex();
            if (bar >= cut && bar < end) recoveredOwners[nextRecovered++] = i;
            else retainedOwners[nextRetained++] = i;
        }

        double beforeOffset = 0, insertedBeats = 0;
        for (int i = 0; i < cut; i++) beforeOffset += oldBeats[i];
        var insertedStarts = new double[count];
        for (int i = 0; i < count; i++) {
            insertedStarts[i] = beforeOffset + insertedBeats;
            insertedBeats += localBeats[i];
        }
        Map<Map<?,?>,Integer> expected = new HashMap<>(), seen = new HashMap<>(), added = new HashMap<>();
        for (Object item : (List<?>) original.get("events")) {
            var event = (Map<?,?>) item;
            boolean following = (int) event.get("measureIndex") >= cut;
            var relocated = shiftedRosterEvent(event, following ? count : 0, following ? insertedBeats : 0);
            if (!remapWrittenPrincipal(relocated, retainedOwners)) return false;
            expected.merge(relocated, 1, Integer::sum);
        }
        for (Object item : (List<?>) updated.get("events")) {
            var event = (Map<?,?>) item;
            int bar = (int) event.get("measureIndex");
            if (bar >= cut && bar < end) {
                var relocated = localClockEvent(event, 0, 0);
                removeRedundantWrittenPlacement(relocated, insertedStarts[bar - cut]);
                added.merge(relocated, 1, Integer::sum);
            } else seen.merge(shiftedRosterEvent(event, 0, 0), 1, Integer::sum);
        }
        if (!expected.equals(seen) || added.isEmpty()) return false;
        expected.clear();
        for (Object item : (List<?>) detail.get("events")) {
            var relocated = localClockEvent((Map<?,?>) item, cut, beforeOffset);
            if (!remapWrittenPrincipal(relocated, recoveredOwners)) return false;
            int bar = (int) relocated.get("measureIndex");
            if (bar < cut || bar >= end) return false;
            removeRedundantWrittenPlacement(relocated, insertedStarts[bar - cut]);
            expected.merge(relocated, 1, Integer::sum);
        }
        return expected.equals(added);
    }

    // A grace elsewhere on the page causes normal notes to carry explicit written
    // positions. The independent crop may represent the same values implicitly.
    static void removeRedundantWrittenPlacement(Map<Object,Object> event, double barStart) {
        if (!(event.get("writtenPlacement") instanceof ScoreNoteTiming.WrittenPlacement value)
                || value.principalIndex() != -1 || value.ordinal() != -1 || value.afterGrace()
                || value.stealPercent() != 0) return;
        long at = ((Number) event.get("startBeat")).longValue();
        double length = ((Number) event.get("durationBeats")).doubleValue();
        if (at == Math.round((barStart + value.onsetBeats()) * 48_000)
                && Math.round(length * 48_000) == Math.round(value.durationBeats() * 48_000))
            event.remove("writtenPlacement");
    }

    static boolean remapWrittenPrincipal(Map<Object,Object> event, int[] noteOwners) {
        if (!(event.get("writtenPlacement") instanceof ScoreNoteTiming.WrittenPlacement old) || !old.grace())
            return true;
        int principal = old.principalIndex();
        if (principal >= noteOwners.length) return false;
        event.put("writtenPlacement", new ScoreNoteTiming.WrittenPlacement(old.onsetBeats(), old.durationBeats(),
                noteOwners[principal], old.ordinal(), old.afterGrace(), old.stealPercent()));
        return true;
    }

    private static Map<Object,Object> shiftedRosterEvent(Map<?,?> event, int barOffset, double beatOffset) {
        var shifted = localClockEvent(event, barOffset, beatOffset);
        shifted.put("x", event.get("x"));
        shifted.put("y", event.get("y"));
        return shifted;
    }

    private static boolean stableTrailingRoster(Map<String,Object> original, Map<String,Object> updated,
            Map<String,Object> detail) {
        var before = (ScorePageInterpretation) original.get("score");
        var after = (ScorePageInterpretation) updated.get("score");
        if (!sameRosterContext(before, after) || before.openingPickup() != after.openingPickup()
                || !preservedPrefix(before.measures(), after.measures())
                || !preservedPrefix(before.notes(), after.notes())) return false;
        var oldBeats = (float[]) original.get("measureBeats");
        var newBeats = (float[]) updated.get("measureBeats");
        var addedBeats = (float[]) detail.get("measureBeats");
        int bars = oldBeats.length;
        if (newBeats.length != bars + addedBeats.length
                || !Arrays.equals(oldBeats, Arrays.copyOf(newBeats, bars))
                || !Arrays.equals(addedBeats, Arrays.copyOfRange(newBeats, bars, newBeats.length))) return false;

        Map<Map<?,?>,Integer> prior = new HashMap<>(), retained = new HashMap<>(),
                expected = new HashMap<>(), added = new HashMap<>();
        for (Object item : (List<?>) original.get("events"))
            prior.merge(systemEvent((Map<?,?>) item, false), 1, Integer::sum);
        for (Object item : (List<?>) updated.get("events")) {
            var event = (Map<?,?>) item;
            if ((int) event.get("measureIndex") < bars) retained.merge(systemEvent(event, false), 1, Integer::sum);
            else added.merge(localClockEvent(event, 0, 0), 1, Integer::sum);
        }
        double offset = 0;
        for (float beats : oldBeats) offset += beats;
        for (Object item : (List<?>) detail.get("events"))
            expected.merge(localClockEvent((Map<?,?>) item, bars, offset), 1, Integer::sum);
        return prior.equals(retained) && !added.isEmpty() && expected.equals(added);
    }

    private static boolean preservedPrefix(List<?> before, List<?> after) {
        return after.size() >= before.size() && before.equals(after.subList(0, before.size()));
    }

    private static Map<?,?> systemEvent(Map<?,?> event, boolean local) {
        var copy = new HashMap<>(event);
        copy.remove("sourceNoteIndex");
        if (local) copy.keySet().removeAll(Set.of("staffCount", "staffIndex"));
        return copy;
    }

    private static Map<Object,Object> localClockEvent(Map<?,?> event, int barOffset, double beatOffset) {
        var copy = new HashMap<Object,Object>(event);
        copy.keySet().removeAll(Set.of("sourceNoteIndex", "x", "y"));
        copy.put("measureIndex", (int) event.get("measureIndex") + barOffset);
        copy.put("startBeat", Math.round((((Number) event.get("startBeat")).doubleValue() + beatOffset) * 48000));
        return copy;
    }

    private static ReadFrame readStaffRoster(DataInputStream in, StaffRosterReview.Crop crop,
            SheetInterpreter.Annotations annotations, int page, ScoreMeterChange meter, int key, boolean violin)
            throws Exception {
        if (in.readInt() != crop.width() || in.readInt() != crop.height()) return null;
        int count = crop.width() * crop.height();
        byte[] gray = new byte[count], labels = new byte[count], corrected = new byte[count];
        in.readFully(gray);
        in.readFully(labels);
        in.readFully(corrected);
        if (!TablatureDecoder.detect(gray, crop.width(), crop.height()).isEmpty()) return null;
        return readFrame(labels, gray, corrected, crop.width(), crop.height(), annotations,
                page, meter, key, violin, true);
    }

    private static List<?> eventsOnStaff(Map<String,Object> result, int staff) {
        return ((List<?>) result.get("events")).stream()
                .filter(event -> Integer.valueOf(staff).equals(((Map<?,?>) event).get("staffIndex"))).toList();
    }

    private static boolean sameRosterEvents(Map<String,Object> a, Map<String,Object> b) {
        return rosterEventCounts((List<?>) a.get("events")).equals(rosterEventCounts((List<?>) b.get("events")));
    }

    private static Map<Map<?,?>,Integer> rosterEventCounts(List<?> events) {
        return rosterEventCounts(events, false);
    }

    private static Map<Map<?,?>,Integer> rosterEventCounts(List<?> events, boolean allowClefInference) {
        var counts = new HashMap<Map<?,?>,Integer>();
        for (Object item : events) {
            var identity = new HashMap<>((Map<?,?>) item);
            identity.keySet().removeAll(Set.of("x", "y", "sourceNoteIndex"));
            if (allowClefInference) identity.remove("clefInferred");
            counts.merge(identity, 1, Integer::sum);
        }
        return counts;
    }

    private static boolean sameRosterContext(ScorePageInterpretation oldScore, ScorePageInterpretation newScore) {
        return oldScore.firstMeasureNumber() == newScore.firstMeasureNumber()
                && oldScore.keyChanges().equals(newScore.keyChanges())
                && oldScore.meterChanges().equals(newScore.meterChanges())
                && oldScore.rests().equals(newScore.rests())
                && oldScore.playbackDirections().equals(newScore.playbackDirections())
                && oldScore.tempoChanges().equals(newScore.tempoChanges())
                && oldScore.techniqueChanges().equals(newScore.techniqueChanges())
                && oldScore.dynamicChanges().equals(newScore.dynamicChanges())
                && oldScore.expressiveEvents().equals(newScore.expressiveEvents());
    }

    private static boolean stableStaffRoster(Map<String,Object> before, Map<String,Object> after, int kept) {
        if (!Arrays.equals((float[]) before.get("measureBeats"), (float[]) after.get("measureBeats"))) return false;
        var oldScore = (ScorePageInterpretation) before.get("score");
        var newScore = (ScorePageInterpretation) after.get("score");
        if (!sameRosterContext(oldScore, newScore)) return false;
        var oldEvents = (List<?>) before.get("events");
        var newEvents = (List<?>) after.get("events");
        int at = 0;
        for (Object object : newEvents) {
            var event = (Map<?,?>) object;
            if (!Integer.valueOf(kept).equals(event.get("staffIndex"))) continue;
            if (at >= oldEvents.size()) return false;
            var old = (Map<?,?>) oldEvents.get(at++);
            if (!old.keySet().equals(event.keySet())) return false;
            for (Object field : old.keySet()) {
                if (!"staffIndex".equals(field) && !"staffCount".equals(field) && !"sourceNoteIndex".equals(field)
                        && !Objects.equals(old.get(field), event.get(field))) return false;
            }
        }
        return at == oldEvents.size() && newEvents.size() > at;
    }

    private record ReviewPacket(CameraPerspective.Rasters raster, ReviewFrameObservation.Pair observation) {}

    private static ReviewPacket readReviewRaster(Path packet, byte[] preview, int page,
            int width, int height, int target) throws IOException, java.security.NoSuchAlgorithmException {
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(packet)))) {
            byte[] parent = java.security.MessageDigest.getInstance("SHA-256").digest(preview);
            if (!Arrays.equals(in.readNBytes(32), parent))
                throw new IOException("Review does not match page");
            int h = in.readInt();
            if (h <= 0 || (long) h * target > 20_000_000
                    || Math.abs((double) h * width / target - height) > 1.6)
                throw new IOException("Invalid review dimensions");
            byte[] raw = new byte[h * target], mask = new byte[raw.length], corrected = new byte[raw.length];
            in.readFully(raw);
            in.readFully(mask);
            in.readFully(corrected);
            var observed = ReviewFrameObservation.readOptional(in, parent, page, width, height,
                    target, h, raw, mask, corrected);
            return new ReviewPacket(new CameraPerspective.Rasters(mask, raw, corrected, target, h), observed);
        }
    }

    // Winning a comparison does not imply that every disputed boundary was resolved.
    static boolean retainGridReview(Map<String, Object> result, MeasureGridReview.Evidence evidence, boolean request) {
        if (!evidence.needsDetail()) return false;
        result.put("measureGridUncertain", true);
        if (request) {
            result.put("reviewRequest", true);
            result.put("structureReviewRequested", true);
            if (evidence.omitted() > 0 && Boolean.TRUE.equals(result.get("cropAccepted")))
                result.put("cropStructureReviewRequested", true);
        }
        return true;
    }

    private static Map<String,Object> reviewPage(StructuralReviewTrace trace, Path response, byte[] preview, int width, int height,
            SheetInterpreter.Annotations annotations, int physicalPage, ScoreMeterChange initial,
            int key, boolean violin, ScorePageInterpretation primary, Map<String, Object> original,
            RecognitionReview.ReviewRequest request, int reduced, ReadFrame base,
            MeasureGridReview.Evidence grid) throws Exception {
        int target = reduced > 0 ? reduced : RecognitionReview.retryWidth(width);
        var packet = readReviewRaster(response, preview, physicalPage, width, height, target);
        var raster = packet.raster();
        int h = raster.height();
        byte[] raw = raster.gray(), mask = raster.labels(), corrected = raster.corrected();
        if (!TablatureDecoder.detect(raw, target, h).isEmpty()) return trace.reject("retry", "tablature");
        var fresh = readFrame(mask, raw, corrected, target, h, annotations, physicalPage,
                initial, key, violin, false);
        var candidate = finishPage(fresh, target, h, annotations, physicalPage,
                initial, key, violin, null, fresh.decoded().score());
        if (!((List<?>) candidate.get("tablatureWarnings")).isEmpty()) return trace.reject("retry", "tablature");
        var alternate = (ScorePageInterpretation) candidate.get("score");
        if (grid.needsDetail()) {
            var evidence = measureGrid(fresh, target, h);
            var check = trace.comparison();
            boolean improvesGrid = primary != null
                    ? MeasureGridReview.prefers(primary, grid, alternate, evidence, check)
                    : MeasureGridReview.strongerAcrossFrames(grid, evidence, alternate, check)
                        && MeasureGridReview.comparable(sourceHeads(original, width, height),
                                sourceHeads(candidate, target, h), check);
            if (improvesGrid) {
                var support = packet.observation();
                if (support != null && primary != null && base != null && base.gray() == preview
                        && fresh.gray() == raw && reduced == 0
                        && !GridFrameWitnesses.preserves(primary, support.before(), alternate, support.after())) {
                    MeasureGridReview.Observation.reject(check, "frameWitnesses");
                    trace.decision("grid", false, grid, evidence, check);
                    return null;
                }
                trace.decision("grid", true, grid, evidence, check);
                retainGridReview(candidate, evidence, false);
                candidate.put("reviewAccepted", true);
                return candidate;
            }
            trace.decision("grid", false, grid, evidence, check);
        }
        if (primary == null) return null;
        var retained = physicalPage > 0 ? alternate : RecognitionReview.keepOpeningKey(primary, alternate, request, key);
        if (retained != alternate) {
            alternate = retained;
            candidate.put("score", alternate);
        }
        if (reduced > 0) {
            if (!LargeStaffReview.accepts(alternate)) {
                trace.event("retry", "rejected", "largeStaff");
                return null;
            }
            trace.event("retry", "accepted", "largeStaff");
        } else if (request.rhythm() && RecognitionReview.preferRetry(primary, alternate, initial,
                physicalPage <= 0 && width != 2048)) {
            trace.event("retry", "accepted", "rhythm");
        } else if (RecognitionReview.preferPitch(primary, alternate, request, mask, raw, target, h)) {
            trace.event("retry", "accepted", "pitch");
        } else {
            if (request.partialRhythm() && base != null && Arrays.equals(base.gray(), preview) && fresh.gray() == raw) {
                var before = base.decoded().score();
                var merged = DenseFlagClosure.reconcile(before, fresh.decoded().score(),
                        mask, raw, corrected, target, h, key);
                if (merged != before) {
                    var partial = finishPage(base, width, height, annotations, physicalPage,
                            initial, key, violin, null, merged);
                    if (stablePartialGuide(original, partial, changedMeasures(before, merged))) {
                        trace.event("retry", "accepted", "partialRhythm");
                        retainGridReview(partial, grid, false);
                        partial.put("partialReviewAccepted", true);
                        return partial;
                    }
                }
            }
            // A musical preference can explain an optical dispute, never replace a printed pitch.
            var heads = PitchContextReview.disputedNotes(primary, alternate,
                    physicalPage <= 0 ? key : Integer.MIN_VALUE);
            if (!heads.isEmpty()) {
                var pending = new java.util.TreeSet<>(heads);
                if (original.get("headReviewMeasures") instanceof List<?> previous)
                    for (Object item : previous) if (item instanceof Integer index) pending.add(index);
                original.put("headReviewMeasures", List.copyOf(pending));
            }
            var disputes = PitchContextReview.rank(primary, alternate);
            trace.event("retry", "rejected", "recognition");
            if (!disputes.isEmpty()) original.put("pitchDisputes", disputes);
            return null;
        }
        // A pitch or timing preference cannot settle a rejected structural change.
        retainGridReview(candidate, grid, false);
        candidate.put("reviewAccepted", true);
        return candidate;
    }

    private static java.util.BitSet changedMeasures(ScorePageInterpretation before, ScorePageInterpretation after) {
        var bars = new java.util.BitSet();
        for (int i = 0; i < before.notes().size(); i++) {
            var note = before.notes().get(i);
            if (!note.equals(after.notes().get(i))) bars.set(note.measureIndex());
        }
        return bars;
    }

    private static boolean stablePartialGuide(Map<String, Object> original, Map<String, Object> partial,
            java.util.BitSet proposed) {
        var before = (ScorePageInterpretation) original.get("score");
        var after = (ScorePageInterpretation) partial.get("score");
        if (before.notes().size() != after.notes().size()
                || !Arrays.equals((float[]) original.get("measureBeats"), (float[]) partial.get("measureBeats")))
            return false;
        var measures = new java.util.BitSet();
        for (int i = 0; i < before.notes().size(); i++) {
            var a = before.notes().get(i);
            var b = after.notes().get(i);
            if (a.equals(b)) continue;
            if (!proposed.get(a.measureIndex()) || !a.withBeamDotsAndStem(b.beamCount(), b.augmentationDots(),
                    a.stemDirection() == 0 ? b.stemDirection() : a.stemDirection(),
                    b.unbeamedDurationBeats()).equals(b)) return false;
            measures.set(a.measureIndex());
        }
        if (measures.isEmpty()) return false;
        var normalized = after.withNotes(before.notes(), java.util.stream.IntStream.range(0, before.notes().size())
                .boxed().toList()).withClockContextSource(after.clockContextSource());
        if (!before.equals(normalized)) return false;

        var beforeEvents = (List<?>) original.get("events");
        var afterEvents = (List<?>) partial.get("events");
        if (beforeEvents.size() != afterEvents.size()) return false;
        for (int i = 0; i < beforeEvents.size(); i++) {
            var a = (Map<?, ?>) beforeEvents.get(i);
            var b = (Map<?, ?>) afterEvents.get(i);
            if (a.equals(b)) continue;
            if (!(a.get("measureIndex") instanceof Integer bar) || !measures.get(bar)
                    || !a.keySet().equals(b.keySet())) return false;
            for (Object key : a.keySet()) {
                if (!"startBeat".equals(key) && !"durationBeats".equals(key)
                        && !java.util.Objects.equals(a.get(key), b.get(key))) return false;
            }
        }
        return true;
    }

    private static CameraPerspective.Rasters supplied(CameraPerspective.Rasters rectified, Path response)
            throws Exception {
        int size = rectified.gray().length;
        byte[] mask = new byte[size], corrected = new byte[size];
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(response)))) {
            byte[] expected = java.security.MessageDigest.getInstance("SHA-256").digest(rectified.gray());
            if (!Arrays.equals(in.readNBytes(expected.length), expected))
                throw new IOException("Crop response does not match the current page");
            in.readFully(mask);
            in.readFully(corrected);
            if (in.read() != -1) throw new IOException("Trailing crop raster data");
        }
        return new CameraPerspective.Rasters(mask, rectified.gray(), corrected, rectified.width(), rectified.height());
    }

    private static Map<String,Object> tryLayout(StructuralReviewTrace trace, List<ScoreImageLayout.Region> regions, byte[] gray,
            int width, int height, SheetInterpreter.Annotations annotations, int physicalPage,
            ScoreMeterChange meter, int key, boolean violin, Path request, Path response,
            DistantSheet.Original source, Path cropReview) throws Exception {
        // Lines from adjacent pages can look like an empty six-string staff.
        // Protect real frets and recheck the entire separated image below.
        var tabs = TablaturePlatform.prepare(gray, width, height, annotations.words(), annotations.tabWords());
        if (ScoreLayoutMapping.keepTabSource(tabs.recognized())) return trace.reject("layout", "tablature");
        var layout = ScoreLayoutMapping.prepare(regions, gray, width, height, source);
        if (layout == null) return trace.reject("layout", "geometry");
        var page = layout.raster;
        if (TablatureDecoder.hasPrintedAuthority(page.gray(), page.width(), page.height(), List.of())) return trace.reject("layout", "tablature");
        if (request != null) {
            Files.write(request, page.gray(), StandardOpenOption.CREATE_NEW);
            trace.event("layout", "requested", "crop");
            return Map.of("cropRequest", List.of(page.width(), page.height()));
        }
        page = supplied(page, response);
        try {
            var result = decodePage(page.labels(), page.gray(), page.corrected(), page.width(), page.height(),
                    layout.rectify(annotations), physicalPage, meter, key, violin, true, null);
            var score = (ScorePageInterpretation) result.get("score");
            if (!CameraPaperBoundary.acceptsRectified(score)) return trace.reject("layout", "geometry", result);
            if (!layout.supports(score)) return trace.reject("layout", "regionSupport", result);
            if (!((List<?>) result.get("tablatureWarnings")).isEmpty()) return trace.reject("layout", "tablature", result);
            // Compare in reading order, before projecting either side of a spread.
            // A retry on the original image would mix rotated or side-by-side systems.
            if (page.width() >= 1024 && result.get("measureGridCandidate") instanceof MeasureGridReview.Evidence grid
                    && grid.needsDetail()) {
                if (cropReview == null) {
                    trace.primary("grid", "requested", "detail", grid);
                    result.put("reviewRequest", true);
                    result.put("structureReviewRequested", true);
                    result.put("cropStructureReviewRequested", true);
                } else {
                    var selected = reviewCrop(trace, cropReview, page, score, grid, layout.rectify(annotations),
                            physicalPage, meter, key, violin, null);
                    if (selected != null) {
                        var candidate = (ScorePageInterpretation) selected.result().get("score");
                        if (layout.supports(candidate)) {
                            layout = layout.reviewed(selected.raster());
                            score = candidate;
                            result = selected.result();
                            trace.event("crop", "accepted", "layout");
                            result.put("cropReviewAccepted", true);
                        } else {
                            trace.event("crop", "rejected", "regionSupport");
                        }
                    }
                }
            }
            CameraSourceProjection.restoreLayout(result, score, layout, width, height);
            result.put("cropAccepted", true);
            trace.registered("layout", "accepted", "geometry", result);
            return result;
        } catch (IllegalArgumentException | IOException unusable) {
            return trace.reject("layout", "unusable");
        }
    }

    private static Map<String, Object> tryCameraPage(StructuralReviewTrace trace, String route, CameraPerspective camera, byte[] labels, byte[] gray,
            byte[] decoderGray, int width, int height, SheetInterpreter.Annotations annotations, int physicalPage,
            ScoreMeterChange initialMeter, int initialKey, boolean standardViolin,
            Path request, Path response, DistantSheet.Original original, boolean rescue, boolean autoMeter,
            Path cropReview) throws Exception {
        if (camera == null) return trace.reject(route, "noProposal");
        if (TablatureDecoder.hasPrintedAuthority(
                TablaturePlatform.prepare(gray, width, height, annotations.words(), annotations.tabWords())
                        .recognized())) return trace.reject(route, "tablature");
        // The Python host owns the model. Label-only callers retain their existing path.
        boolean fresh = camera.distant && (request != null || response != null);
        var rectified = fresh ? DistantSheet.crop(camera, gray, width, height, original)
                : camera.rectify(labels, gray, decoderGray == null ? gray : decoderGray, width, height);
        if (rectified == null) return trace.reject(route, "rectification");
        if (fresh) {
            if (!TablatureDecoder.detect(rectified.gray(), rectified.width(), rectified.height()).isEmpty()) return trace.reject(route, "tablature");
            if (request != null) {
                Files.write(request, rectified.gray(), StandardOpenOption.CREATE_NEW);
                trace.event(route, "requested", "crop");
                return Map.of("cropRequest", List.of(rectified.width(), rectified.height()));
            }
            rectified = supplied(rectified, response);
        }
        try {
            byte[] corrected = fresh || decoderGray != null ? rectified.corrected() : null;
            var mapped = camera.rectify(annotations);
            var rescueContext = rescue ? new Rescue(camera, original, autoMeter) : null;
            var result = decodePage(rectified.labels(), rectified.gray(), corrected,
                    rectified.width(), rectified.height(), mapped, physicalPage,
                    initialMeter, initialKey, standardViolin, true, rescueContext);
            if (result == null) return trace.reject(route, "noScore");
            var score = (ScorePageInterpretation) result.get("score");
            if (!CameraPaperBoundary.acceptsRectified(score)) return trace.reject(route, "geometry", result);
            if (!((List<?>) result.get("tablatureWarnings")).isEmpty()) return trace.reject(route, "tablature", result);
            if (fresh && cropReview != null && rectified.width() >= 1024
                    && result.get("measureGridCandidate") instanceof MeasureGridReview.Evidence grid
                    && grid.needsDetail()) {
                var selected = reviewCrop(trace, cropReview, rectified, score, grid, mapped, physicalPage,
                        initialMeter, initialKey, standardViolin, rescueContext);
                if (selected != null) {
                    result = selected.result();
                    score = (ScorePageInterpretation) result.get("score");
                    rectified = selected.raster();
                    trace.event("crop", "accepted", "camera");
                    result.put("cropReviewAccepted", true);
                }
            }
            CameraSourceProjection.restore(result, score, camera, width, height, rectified.width(), rectified.height());
            if (fresh) result.put("cropAccepted", true);
            trace.registered(route, "accepted", "geometry", result);
            return result;
        } catch (IllegalArgumentException | IOException unusableGeometry) {
            // Rectification is optional. The original page remains available for decoding.
            return trace.reject(route, "unusable");
        }
    }

    private record CropReviewResult(Map<String, Object> result, CameraPerspective.Rasters raster) {}

    private static CropReviewResult reviewCrop(StructuralReviewTrace trace, Path packet, CameraPerspective.Rasters primaryRaster,
            ScorePageInterpretation primary, MeasureGridReview.Evidence grid, SheetInterpreter.Annotations annotations,
            int physicalPage, ScoreMeterChange meter, int key, boolean violin, Rescue rescue) throws Exception {
        int width = primaryRaster.width(), height = primaryRaster.height();
        int target = RecognitionReview.retryWidth(width);
        try {
            var raster = readReviewRaster(packet, primaryRaster.gray(), -1, width, height, target).raster();
            if (!TablatureDecoder.detect(raster.gray(), target, raster.height()).isEmpty()) return trace.reject("crop", "tablature");
            var result = decodePage(raster.labels(), raster.gray(), raster.corrected(), target, raster.height(),
                    annotations, physicalPage, meter, key, violin, true, rescue);
            if (result == null) return trace.reject("crop", "noScore");
            if (!((List<?>) result.get("tablatureWarnings")).isEmpty()) return trace.reject("crop", "tablature", result);
            var score = (ScorePageInterpretation) result.get("score");
            if (!CameraPaperBoundary.acceptsRectified(score)
                    || !(result.get("measureGridCandidate") instanceof MeasureGridReview.Evidence evidence))
                return trace.reject("crop", "geometry", result);
            var check = trace.comparison();
            boolean improved = MeasureGridReview.prefers(primary, grid, score, evidence, check);
            trace.decision("cropGrid", improved, grid, evidence, check);
            if (improved) return new CropReviewResult(result, raster);
        } catch (IllegalArgumentException | IOException unusable) {
            trace.event("crop", "rejected", "unusable");
            // Retain the registered score and its original crop on a failed reread.
        }
        return null;
    }

    private static Map<String, Object> tryCurvedCameraPage(StructuralReviewTrace trace, byte[] labels, byte[] gray, byte[] decoderGray,
            int width, int height, SheetInterpreter.Annotations annotations, int physicalPage,
            ScoreMeterChange initialMeter, int initialKey, boolean standardViolin) throws Exception {
        var camera = CameraCurvedPaper.detect(gray, width, height);
        if (camera == null) return trace.reject("curved", "noProposal");
        if (TablatureDecoder.hasPrintedAuthority(
                TablaturePlatform.prepare(gray, width, height, annotations.words(), annotations.tabWords())
                        .recognized())) return trace.reject("curved", "tablature");
        var rectified = camera.rectify(labels, gray, decoderGray == null ? gray : decoderGray, width, height);
        if (rectified == null) return trace.reject("curved", "rectification");
        try {
            var result = decodePage(rectified.labels(), rectified.gray(), decoderGray == null ? null : rectified.corrected(),
                    width, height, camera.rectify(annotations), physicalPage,
                    initialMeter, initialKey, standardViolin, true, null);
            var score = (ScorePageInterpretation) result.get("score");
            if (!CameraPaperBoundary.acceptsRectified(score)) return trace.reject("curved", "geometry", result);
            if (!((List<?>) result.get("tablatureWarnings")).isEmpty()) return trace.reject("curved", "tablature", result);
            CameraSourceProjection.restoreCurved(result, score, camera, width, height);
            trace.registered("curved", "accepted", "geometry", result);
            return result;
        } catch (IllegalArgumentException | IOException unusableGeometry) {
            return trace.reject("curved", "unusable");
        }
    }

    private record Rescue(CameraPerspective camera, DistantSheet.Original original, boolean autoMeter) {}

    private static Map<String, Object> decodePage(byte[] labels, byte[] gray, byte[] decoderGray,
            int width, int height, SheetInterpreter.Annotations annotations, int physicalPage,
            ScoreMeterChange initialMeter, int initialKey, boolean standardViolin, boolean rectified,
            Rescue rescue) throws Exception {
        var frame = readFrame(labels, gray, decoderGray, width, height, annotations, physicalPage,
                initialMeter, initialKey, standardViolin, rectified);
        var result = finishPage(frame, width, height, annotations, physicalPage,
                initialMeter, initialKey, standardViolin, rescue, frame.decoded().score());
        if (rectified) result.put("measureGridCandidate", measureGrid(frame, width, height));
        return result;
    }

    private static List<MeasureGridReview.Head> sourceHeads(Map<String, Object> read, int width, int height) {
        if (!(read.get("events") instanceof List<?> events)) return List.of();
        Object score = read.get("score");
        List<?> bars = score instanceof ScorePageInterpretation page ? page.measures()
                : score instanceof Map<?, ?> data && data.get("measures") instanceof List<?> boxes ? boxes : List.of();
        int[] rows = MeasureGridReview.rows(bars);
        var heads = new ArrayList<MeasureGridReview.Head>(events.size());
        for (Object event : events) {
            if (!(event instanceof Map<?, ?> map && map.get("midi") instanceof Number
                    && map.get("x") instanceof Number x && map.get("y") instanceof Number y)) continue;
            double px = x.doubleValue() / width, py = y.doubleValue() / height;
            if (map.get("measureIndex") instanceof Number bar && map.get("staffIndex") instanceof Number staff
                    && map.get("staffCount") instanceof Number count)
                heads.add(MeasureGridReview.located(px, py, rows, bar.intValue(), staff.intValue(), count.intValue()));
            else heads.add(new MeasureGridReview.Head(px, py));
        }
        return heads;
    }

    private static MeasureGridReview.Evidence measureGrid(ReadFrame frame, int width, int height) {
        byte[] ink = frame.decoderGray() == null ? frame.gray() : frame.decoderGray();
        return MeasureGridReview.inspect(frame.decoded().score(), frame.decoded().physicalStaffs(),
                ink, frame.gray(), width, height);
    }

    private static ReadFrame readFrame(byte[] labels, byte[] gray, byte[] decoderGray,
            int width, int height, SheetInterpreter.Annotations annotations, int physicalPage,
            ScoreMeterChange initialMeter, int initialKey, boolean standardViolin, boolean rectified)
            throws Exception {
        return readFrame(labels, gray, decoderGray, width, height, annotations,
                physicalPage, initialMeter, initialKey, standardViolin, rectified, null);
    }

    private static ReadFrame readFrame(byte[] labels, byte[] gray, byte[] decoderGray,
            int width, int height, SheetInterpreter.Annotations annotations, int physicalPage,
            ScoreMeterChange initialMeter, int initialKey, boolean standardViolin, boolean rectified,
            InheritedMeterProof meterProof) throws Exception {
        var preparedTabs = TablaturePlatform.prepare(
                gray, width, height, annotations.words(), annotations.tabWords());
        var decoded =
                SheetInterpreter.analyzeWithPrintedSources(
                        labels, gray, width, height, annotations, null, physicalPage,
                        decoderGray, preparedTabs, initialMeter, initialKey, standardViolin,
                        preparedTabs.recognized().isEmpty() ? meterProof : null);
        if (!rectified && !TablatureDecoder.hasPrintedAuthority(preparedTabs.recognized())) {
            var paper = CameraPaperBoundary.detect(gray, width, height);
            if (paper != null) paper = paper.recoveryBoundary(decoded.score());
            if (paper != null) {
                try (var meterRetry = SourceMeterCropExchange.cameraRetry(gray)) {
                    var clean = retryCameraPage(paper, decoded.score(), labels, gray, decoderGray,
                            width, height, annotations, physicalPage, initialMeter, initialKey, standardViolin);
                    if (clean != null) {
                        if (meterRetry != null) meterRetry.acceptRetry();
                        labels = clean.rasters().labels();
                        gray = clean.rasters().gray();
                        decoderGray = clean.rasters().companion();
                        preparedTabs = clean.tabs();
                        decoded = clean.decoded();
                    }
                }
            }
        }
        return new ReadFrame(labels, gray, decoderGray, preparedTabs, decoded);
    }

    private static Map<String, Object> finishPage(ReadFrame frame, int width, int height,
            SheetInterpreter.Annotations annotations, int physicalPage, ScoreMeterChange initialMeter,
            int initialKey, boolean standardViolin, Rescue rescue, ScorePageInterpretation readScore)
            throws Exception {
        var labels = frame.labels();
        var gray = frame.gray();
        var decoderGray = frame.decoderGray();
        var preparedTabs = frame.tabs();
        var decoded = frame.decoded();
        var tabWarnings = new ArrayList<String>();
        if (preparedTabs.recognized().stream().anyMatch(t -> t.frets().isEmpty()))
            tabWarnings.add(
                    "Tablature detected but no reliable fret OCR supplied; paired notation is"
                        + " retained where available.");
        var tabs = preparedTabs.withRhythm();
        if (tabs.stream()
                .filter(t -> t.standardTop() < 0)
                .flatMap(t -> t.frets().stream())
                .anyMatch(f -> f.duration() == 0 && f.beams() == 0))
            tabWarnings.add(
                    "Some standalone tab durations are unknown and playback timing is estimated.");
        if (!tabs.isEmpty())
            tabWarnings.add(
                    "Guitar effects require explicit OCR symbols; unsupported graphical bend curves"
                        + " and performance directions are not inferred.");
        if (!tabs.isEmpty())
            tabWarnings.add(
                    "Tab pitch uses an explicit tuning header when available, otherwise standard"
                        + " six- or seven-string guitar tuning.");
        var score = ScoreTiePitchGuard.withInitialKeyContext(readScore, initialKey);
        score = ScoreTupletMeterContext.apply(score, initialMeter);
        score =
                ClosedSixteenthDyads.applyClosedMonophonicThreeFour(
                        score,
                        decoderGray == null ? gray : decoderGray,
                        gray,
                        width,
                        height,
                        physicalPage,
                        annotations.words());
        score = PrintedLedgerSlurContinuations.apply(
                score, decoderGray == null ? gray : decoderGray, gray, labels,
                width, height, physicalPage, initialKey);
        var printedFingerThrees = new ArrayList<>(decoded.printedFingeringThreeOwners());
        var provedDyadAccidentals = new ArrayList<>(decoded.provedDyadAccidentals());
        byte[] rhythmRaster = decoderGray == null ? gray : decoderGray;
        var fingered = ClosedSixteenthDyads.restoreOpposedFingeringQuartets(
                score, initialMeter, rhythmRaster, gray, width, height, physicalPage, printedFingerThrees::add);
        if (fingered != score) {
            score = PrintedAccidentalSpineRecovery.reconcileSpacedThirds(
                    fingered.withClockContextSource(score.clockContextSource()), labels, gray, rhythmRaster,
                    width, height, provedDyadAccidentals::add);
        }
        score =
                ClosedDottedSixteenths.applyClosedOctaves(
                        score,
                        initialMeter,
                        decoderGray == null ? gray : decoderGray,
                        width,
                        height);
        score = ClosingTripletRhythm.restoreDottedPageEnd(score, rhythmRaster, gray, width, height);
        score = ClosingTripletRhythm.apply(
                score, initialMeter, labels, decoderGray == null ? gray : decoderGray, width, height);
        score = ClosingTripletRhythm.retainDottedClosingSlurs(
                score, physicalPage, rhythmRaster, gray, width, height);
        score = ShortLowerPrintedSlurs.apply(score, gray, rhythmRaster, width, height);
        float[] beats = measureBeats(
                score.measures().size(), initialMeter.quarterBeats(), score.meterChanges());
        if (beats.length > 0) {
            double pickup = ScoreOpeningDuration.provedQuarterBeats(score, beats[0], physicalPage);
            if (Double.isFinite(pickup)) beats[0] = (float) pickup;
            double closing =
                    ScoreOpeningDuration.provedClosingQuarterBeats(score, beats[beats.length - 1]);
            if (Double.isFinite(closing)) beats[beats.length - 1] = (float) closing;
        }
        CrossStaffSextuplets.applyWrittenSpans(score, beats);
        if (initialMeter.numerator() == 4 && initialMeter.denominator() == 4)
            AlternatingRestLedTriplets.applyHeldBassSpans(score, beats);
        boolean[] cadences = PrintedCadenceDurations.apply(score, beats);
        ClosedBeamedHalfBar.apply(
                score,
                initialMeter,
                decoderGray == null ? gray : decoderGray,
                width,
                height,
                beats);
        ClosedEarlyTripleDyads.apply(
                score,
                initialMeter,
                decoderGray == null ? gray : decoderGray,
                width,
                height,
                beats);
        IsolatedDottedHalfCadence.apply(score, labels, decoderGray == null ? gray : decoderGray,
                width, height, beats, cadences);
        PrintedFiveBeatMeasure.apply(
                score, decoderGray == null ? gray : decoderGray, gray, width, height, beats);
        PrintedOpeningSixteenthExamples.apply(
                score, labels, decoderGray == null ? gray : decoderGray, gray, width, height, beats);
        int[] keys = measureKeys(beats.length, initialKey, score.keyChanges());
        score = ClosedDottedSixteenths.removeClosedSixthRibbonAliases(
                score, initialMeter, rhythmRaster, gray, width, height);
        var opticalWords = annotations.words().stream().map(SheetInterpreter.Word::internal).toList();
        var wrapped =
                WrappedTripletMeasure.capture(
                        score,
                        initialMeter,
                        decoderGray == null ? gray : decoderGray,
                        gray,
                        width,
                        height,
                        beats,
                        labels,
                        keys,
                        opticalWords);

        wrapped = WrappedSixteenthMeasure.capture(
                wrapped, initialMeter, decoderGray == null ? gray : decoderGray,
                width, height, beats, labels, keys);
        score = wrapped.score();
        var tiedCadence = TiedQuarterCadence.capture(score, initialMeter,
                decoderGray == null ? gray : decoderGray, width, height, beats);
        score = ClosedLateTripleDyads.normalize(
                tiedCadence.score(), initialMeter, decoderGray == null ? gray : decoderGray, width, height);
        score = OwnedTertiaryBeamlets.applyInteriorRhythm(
                score, gray, decoderGray == null ? gray : decoderGray, width, height);
        score = ClosedDottedSixteenths.restoreTripleDottedOctaveClock(
                score, initialMeter, rhythmRaster, gray, width, height);
        float[] lateDyadOnsets = ClosedLateTripleDyads.place(
                score, initialMeter, decoderGray == null ? gray : decoderGray, width, height, beats, cadences);
        var harmonicQuarterOnsets =
                ClosedDoubleHarmonicQuarters.writtenOnsets(
                        score, decoderGray == null ? gray : decoderGray, gray, width, height, beats);
        var closedHarmonicOnsets = ClosedHarmonicQuarterCadence.onsets(score);
        var harmonicPitches = ArtificialHarmonics.resolveThirdPitches(
                labels, decoderGray == null ? gray : decoderGray, width, height, score, initialKey);
        int sharedThird = TerminalSharedArtificialHarmonics.stoppedThird(score);
        WrittenThreeBeatSpans.apply(score, rhythmRaster, gray, width, height, beats);
        var timedNotes = score.notes();
        var writtenSpanEdit = WrittenTwoBeatSpans.applyWithOwnership(
                score, initialMeter, rhythmRaster, gray, width, height, beats);
        score = writtenSpanEdit.score();
        provedDyadAccidentals.addAll(writtenSpanEdit.recoveredMarks());
        for (int measure : OpposedDottedEighthVoices.closedCompoundMeasures(score))
            beats[measure] = Math.min(beats[measure], (float) RepeatedTripleRailBass.WRITTEN_SPAN);
        for (int measure : RestLedMixedBeamRun.closedChordMeasures(score))
            beats[measure] = Math.min(beats[measure], (float) RestLedMixedBeamRun.SPAN);
        if (rescue != null && !DistantSheet.acceptsRescue(score, rescue.camera(), rescue.original())) {
            var reading = DistantPiano.inspect(score, rhythmRaster, gray, width, height);
            if (!reading.credible()) return null;
            // Keep an explicit or inherited meter and every already-proved local span.
            if (rescue.autoMeter() && physicalPage <= 0 && initialMeter.numerator() == 4
                    && initialMeter.denominator() == 4 && reading.quarters() > 0) {
                for (int i = 0; i < beats.length; i++)
                    if (beats[i] == 4 && score.measures().get(i).cadenceQuarterBeats() == 0)
                        beats[i] = reading.quarters();
            }
        }
        RepeatSplitRhythm.spans(score, i -> beats[i]).forEach((i, span) -> beats[i] = span.floatValue());
        FreeTimeCadenza.spans(score).forEach((bar, span) ->
                beats[bar] = Math.max(beats[bar], span.floatValue()));
        double[] starts = new double[beats.length + 1];
        for (int i = 0; i < beats.length; i++) starts[i + 1] = starts[i] + beats[i];
        var pendingTies = ScoreTiePitchGuard.pendingOpening(score.notes());
        var events = new ArrayList<Map<String, Object>>();
        try (var timing = ScoreNoteTiming.beginTimingSession(score)) {
            var tieBraces = MixedStaffBrace.retain(decoded.systemBraces(), score.measures());
            if (tieBraces.stream().anyMatch(row -> row.staffCount() == 2)
                    && tieBraces.stream().anyMatch(row -> row.staffCount() == 3))
                timing.bindBracedTieClock(score.notes(), i -> beats[i],
                    (before, after) -> MixedStaffBrace.continues(tieBraces, before, after));
            for (int noteIndex = 0; noteIndex < score.notes().size(); noteIndex++) {
                var note = score.notes().get(noteIndex);
                int bar = note.measureIndex();
                var region = score.measures().get(bar);
                int soundingBar = pendingTies != null && pendingTies.get(noteIndex) ? 0 : bar;
                var identity = HarmonicEventNotation.noteIdentity(note, keys[soundingBar]);
                int timingOwner = writtenSpanEdit.sourceOwner(noteIndex);
                var harmonic = timingOwner < 0 ? null : harmonicPitches.get(timedNotes.get(timingOwner));
                if (harmonic != null) {
                    identity.put("writtenMidi", harmonic.writtenMidi());
                    identity.put("harmonicTouchMidi", harmonic.touchMidi());
                    identity.put("midi", harmonic.soundingMidi());
                }
                if (bar == beats.length - 1 && cadences[bar]
                        && note.harmonicSemitones() == 28 && note.octaveShift() == 0
                        && (timingOwner >= 0 && timingOwner == sharedThird || standardViolin && note.openStringTouch() != null)) {
                    int written = ScoreTiePitchGuard.writtenMidi(
                            note.diatonicPitchIdentity(), note.writtenAccidental(), keys[bar]);
                    int touch = ScoreTiePitchGuard.writtenMidi(
                            note.diatonicPitchIdentity() + 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, keys[bar]);
                    if (touch - written == 4 && written + 28 <= 127) {
                        identity.put("writtenMidi", written);
                        identity.put("harmonicTouchMidi", touch);
                        identity.put("artificialHarmonicThird", true);
                        identity.put("midi", written + 28);
                    }
                }
                boolean guessed = (Boolean) identity.get("clefInferred");
                double duration =
                        ScoreNoteTiming.resolvedWrittenDurationBeats(
                                note, score.notes(), beats[bar]);
                var wrappedTiming = timingOwner < 0 ? null : wrapped.written()[timingOwner];
                var tiedCadenceTiming = timingOwner < 0 ? null : tiedCadence.written()[timingOwner];
                if (wrappedTiming != null) duration = wrappedTiming.duration();
                if (tiedCadenceTiming != null) duration = tiedCadenceTiming.duration();
                boolean estimated = !Double.isFinite(duration) || duration <= 0;
                if (estimated && note.kind() == ScoreNoteEvent.Kind.UNPITCHED)
                    throw new IOException(
                            "An unpitched note needs a finite positive written duration");
                if (estimated) duration = .5;
                var event = new LinkedHashMap<String, Object>();
                event.put("measureIndex", bar);
                event.put("staffIndex", note.staffIndex());
                event.put("staffCount", note.staffCount());
                if (note.kind() == ScoreNoteEvent.Kind.UNPITCHED)
                    event.put("sourceNoteIndex", noteIndex);
                if (note.kind() == ScoreNoteEvent.Kind.PITCHED && note.octaveShift() != 0)
                    event.put("octaveShift", note.octaveShift());
                if (note.kind() == ScoreNoteEvent.Kind.PITCHED
                        && note.boundaryTies() != 0
                        && !guessed) {
                    event.put("boundaryTies", note.boundaryTies());
                    if (!TabTieIdentity.typed(note.boundaryTies())) {
                        event.put(
                                "boundaryPitch",
                                note.diatonicPitchIdentity() + note.octaveShift() * 7);
                        event.put("boundaryAccidental", note.writtenAccidental());
                    }
                    event.put("sourceNoteIndex", noteIndex);
                }
                event.putAll(identity);
                double startBeat =
                        starts[bar]
                                + (wrappedTiming != null ? wrappedTiming.onset()
                                  : tiedCadenceTiming != null ? tiedCadenceTiming.onset() : cadences[bar] ? 0
                                        : ScoreNoteTiming.beatInMeasure(note, score.notes(), beats[bar]));
                Integer harmonicOnset = harmonicQuarterOnsets.get(timingOwner);
                if (harmonicOnset != null) startBeat = starts[bar] + harmonicOnset;
                Double closedHarmonicOnset = closedHarmonicOnsets.get(timingOwner);
                if (closedHarmonicOnset != null) startBeat = starts[bar] + closedHarmonicOnset;
                if (timingOwner >= 0 && lateDyadOnsets.length > 0
                        && Float.isFinite(lateDyadOnsets[timingOwner]))
                    startBeat = starts[bar] + lateDyadOnsets[timingOwner];
                if (note.kind() == ScoreNoteEvent.Kind.UNPITCHED
                        && (!Double.isFinite(startBeat)
                                || startBeat < 0
                                || !Double.isFinite(startBeat + duration)))
                    throw new IOException(
                            "An unpitched note needs a finite nonnegative written clock");
                event.put("startBeat", startBeat);
                if (NoteOrnament.tremoloBeams(note.articulations()) > 0)
                    event.put("tremoloBeats", NoteOrnament.tremoloBeats(note.articulations()));
                int guitar = note.articulations() & TabEffect.ALL;
                if (guitar != 0) {
                    var effect = new LinkedHashMap<String, Object>();
                    int kind = TabEffect.kind(guitar);
                    effect.put("type", TabEffect.name(guitar));
                    if (kind <= TabEffect.TAP)
                        effect.put("semitones", kind == 0 ? 0 : TabEffect.delta(guitar));
                    else effect.put("semitones", TabEffect.semitones(guitar));
                    effect.put("vibrato", (guitar & TabEffect.VIBRATO) != 0);
                    effect.put("palmMute", (guitar & TabEffect.PALM_MUTE) != 0);
                    if (kind == TabEffect.STRUM_DOWN || kind == TabEffect.STRUM_UP)
                        effect.put("strumIndex", TabEffect.strumIndex(guitar));
                    event.put("guitarEffect", effect);
                }
                event.put("durationBeats", duration);
                event.put("durationFallback", estimated);
                var bounded = ScoreNoteTiming.boundedBeamPulse(note, beats[bar]);
                if (bounded != null && !estimated && Math.abs(bounded.duration() - duration) < 1e-9
                        && Math.abs(startBeat - starts[bar] - bounded.onset()) < 1e-9)
                    event.put("boundedBeamPulse",
                            Map.of("beamCount", bounded.beamCount(), "actual", bounded.actual(), "normal", bounded.normal()));
                if (!cadences[bar]
                        && ScoreNoteTiming.hasImplicitDottedTriplet(note, score.notes(), beats[bar])) {
                    event.put("tupletActualNotes", 3);
                    event.put("tupletNormalNotes", 2);
                }
                event.put("tiedFromPrevious", note.tiedFromPrevious());
                event.put(
                        "x",
                        (region.left()
                                        + note.positionInMeasure()
                                                * (region.right() - region.left()))
                                * width);
                event.put("y", note.pageY() * height);
                events.add(event);
            }
            attachWrittenPlacements(score.notes(), events, beats, cadences);
            if (score.notes().stream().anyMatch(n -> (n.articulations() & NoteOrnament.GRACE) != 0))
                for (int i = 0; i < events.size(); i++) {
                    int timingOwner = writtenSpanEdit.sourceOwner(i);
                    if (timingOwner < 0) continue;
                    var wrappedHead = wrapped.written()[timingOwner];
                    var cadenceHead = tiedCadence.written()[timingOwner];
                    if (wrappedHead == null && cadenceHead == null) continue;
                    double onset = wrappedHead != null ? wrappedHead.onset() : cadenceHead.onset();
                    double duration = wrappedHead != null ? wrappedHead.duration() : cadenceHead.duration();
                    events.get(i).put("writtenPlacement", new ScoreNoteTiming.WrittenPlacement(
                            onset, duration, -1, -1, false, 0));
                }
            if (lateDyadOnsets.length > 0) {
                for (int i = 0; i < events.size(); i++) {
                    int timingOwner = writtenSpanEdit.sourceOwner(i);
                    if (timingOwner >= 0 && Float.isFinite(lateDyadOnsets[timingOwner]))
                        events.get(i).put("writtenPlacement", new ScoreNoteTiming.WrittenPlacement(
                                lateDyadOnsets[timingOwner], .25, -1, -1, false, 0));
                }
            }
            if (beats.length > 0 && !cadences[beats.length - 1])
                attachBracedClosingAttacks(score, tieBraces, events, beats, starts);
        }
        HarmonicBeamBarline.placeTails(
                decoded.harmonicTails(), score.notes(), events, beats, starts);
        if (standardViolin)
            PenultimateHarmonicQuarterClock.place(
                    score,
                    events,
                    decoderGray == null ? gray : decoderGray,
                    gray,
                    width,
                    height,
                    beats,
                    starts);
        attachNotePerformance(score.notes(), events);
        if (standardViolin) {
            score = ClosedStoppedAndOpenHarmonicQuarters.recover(score, events, labels, gray,
                    decoderGray == null ? gray : decoderGray, width, height, beats, keys, starts);
            var mixed = ClosedMixedHarmonicQuarters.capture(score, labels, gray,
                    decoderGray == null ? gray : decoderGray, width, height, beats, keys);
            score = ClosedMixedHarmonicQuarters.apply(score, events, mixed, starts, width, height);
            score = ClosedOpenAndStoppedHarmonicQuarters.recover(score, events,
                    opticalWords,
                    labels, gray, decoderGray == null ? gray : decoderGray,
                    width, height, beats, keys, starts);
            score = UpstemCompoundHarmonicQuarters.retain(score, events,
                    opticalWords,
                    gray, decoderGray == null ? gray : decoderGray, width, height, beats, starts, keys);
            ClosedUpstemHarmonicChange.retainRoles(score, events, starts, keys);
            ClosedDownstemCompoundQuarters.retainRoles(score, events, starts);
            var recovered = OpenStringHarmonics.recover(score, initialKey);
            var compoundFourths = OpenStringHarmonics.captureFourthPartners(
                    score, gray, decoderGray == null ? gray : decoderGray, width, height, keys, recovered);
            if (!compoundFourths.isEmpty()) {
                var changed = new ArrayList<>(score.notes());
                for (var partner : compoundFourths.entrySet()) {
                    int owner = partner.getKey();
                    var base = partner.getValue();
                    var identity = HarmonicEventNotation.noteIdentity(base, keys[base.measureIndex()]);
                    var event = events.get(owner);
                    if (!Boolean.TRUE.equals(identity.get("artificialHarmonicFourth"))
                            || !identity.get("midi").equals(event.get("midi"))
                            || !Integer.valueOf(owner).equals(event.get("sourceNoteIndex"))
                            || !HarmonicEventNotation.completeCompoundQuarter(event, starts[base.measureIndex()],
                                    starts[base.measureIndex() + 1])) continue;
                    event.remove("octaveShift");
                    event.putAll(identity);
                    event.put("compoundHarmonicFourth", true);
                    changed.set(owner, base);
                }
                var owners = java.util.stream.IntStream.range(0, changed.size()).boxed().toList();
                score = score.withNotes(changed, owners).withClockContextSource(score.clockContextSource());
            }
            score = appendOpenStringHarmonics(score, events, recovered, height);
            score = UpstemCompoundHarmonicQuarters.recoverOpeningTouchAlias(score, events,
                    opticalWords,
                    gray, decoderGray == null ? gray : decoderGray, width, height, beats, starts, keys);
            score = UpstemCompoundHarmonicQuarters.recoverClosingTouchAlias(score, events,
                    opticalWords,
                    gray, decoderGray == null ? gray : decoderGray, width, height, beats, starts, keys);
            score = OpeningHarmonicQuarters.recover(score, events, labels, gray,
                    decoderGray == null ? gray : decoderGray, width, height, beats, keys, starts);
        }
        var hollow = tabs.isEmpty() ? TerminalOpenHarmonicHeads.capture(score, labels,
                decoderGray == null ? gray : decoderGray, gray, width, height, beats,
                opticalWords,
                initialKey, standardViolin) : List.<TerminalOpenHarmonicHeads.Chord>of();
        if (standardViolin && !hollow.isEmpty()) {
            var notes = new ArrayList<>(score.notes());
            var owners = new ArrayList<>(java.util.stream.IntStream.range(0,notes.size()).boxed().toList());
            var archived = new ArrayList<TerminalOpenHarmonicHeads.Chord>();
            for (var chord : hollow) {
                int bar = chord.measureIndex();
                var heads = new ArrayList<TerminalOpenHarmonicHeads.Head>();
                var region = score.measures().get(bar);
                for (var written : chord.heads()) {
                    int index = notes.size();
                    float position = (written.x()/width-region.left())/(region.right()-region.left());
                    float y = written.y()/height;
                    var note = new ScoreNoteEvent(bar,position,written.staffStep(),0,1,y,
                            false,0,0,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1,1,0,0,
                            ScoreNoteEvent.CLEF_TREBLE).withStemDirection(1);
                    var event = new LinkedHashMap<String,Object>();
                    event.put("measureIndex",bar);
                    event.put("staffIndex",0);
                    event.put("staffCount",1);
                    event.put("sourceNoteIndex",index);
                    event.put("midi",written.soundingMidi());
                    event.put("writtenMidi",written.writtenMidi());
                    event.put("harmonicTouchMidi",written.writtenMidi());
                    event.put("startBeat",starts[bar]+chord.quarterBeatOffset());
                    event.put("durationBeats",1);
                    event.put("clefInferred",false);
                    event.put("durationFallback",false);
                    event.put("tiedFromPrevious",false);
                    event.put("x",written.x());
                    event.put("y",written.y());
                    events.add(event);
                    notes.add(note);
                    owners.add(-1);
                    heads.add(new TerminalOpenHarmonicHeads.Head(written.staffStep(),written.writtenMidi(),
                            written.x(),written.y(),written.soundingMidi(),index));
                }
                archived.add(new TerminalOpenHarmonicHeads.Chord(bar,chord.quarterBeatOffset(),List.copyOf(heads)));
            }
            var context = score.clockContextSource().withNoteCount(notes.size());
            score = score.withNotes(notes,owners).withClockContextSource(context);
            hollow = List.copyOf(archived);
        }
        var beamedHarmonicAccidentals = new ArrayList<SourceLocalAccidental.PrintedMark>();
        if (standardViolin) {
            ClosedDoubleHarmonicQuarters.retainHeaderedStackRoles(score, events,
                    opticalWords,
                    labels, gray, decoderGray == null ? gray : decoderGray, width, height, beats, starts, keys,
                    beamedHarmonicAccidentals);
            ClosedDoubleHarmonicQuarters.retainMixedStemStackRoles(score, events,
                    opticalWords,
                    labels, gray, decoderGray == null ? gray : decoderGray, width, height, beats, starts, keys);
            score = ClosedDoubleHarmonicQuarters.retainClosingDownstemRoles(score, events, labels,
                    gray, decoderGray == null ? gray : decoderGray, width, height, beats, starts, keys,
                    beamedHarmonicAccidentals);
            score = ClosedDoubleHarmonicQuarters.retainClosedFourthPairs(score, events, labels,
                    gray, decoderGray == null ? gray : decoderGray, width, height, beats, starts, keys);
            score = ClosedDownstemCompoundQuarters.recoverPenultimateMixed(
                    score, events, labels, gray, decoderGray == null ? gray : decoderGray,
                    width, height, beats, starts, keys, beamedHarmonicAccidentals);
            score = ClosedDownstemCompoundQuarters.recoverPenultimateUpperOpen(
                    score, events, labels, gray, decoderGray == null ? gray : decoderGray,
                    width, height, beats, starts, keys);
            score = ClosedDoubleHarmonicQuarters.retainUpstemRoles(score, events,
                    opticalWords,
                    gray, decoderGray == null ? gray : decoderGray, width, height, beats, starts, keys);
        }
        if (standardViolin)
            score = BeamedArtificialFourths.apply(score, events, labels, gray,
                    decoderGray == null ? gray : decoderGray, width, height,
                    starts, keys, physicalPage, decoded.printedOctaveSpans(), beamedHarmonicAccidentals,
                    decoded.beamedTouches());
        if (standardViolin)
            score = BeamedArtificialFourths.retainClosedTripletFourths(score, events, labels, gray,
                    decoderGray == null ? gray : decoderGray, width, height, starts, keys, physicalPage,
                    decoded.printedOctaveSpans(),
                    opticalWords);
        if (standardViolin)
            score = BeamedArtificialFourths.retainPairedTouches(score, events, labels, gray,
                    decoderGray == null ? gray : decoderGray, width, height, keys, decoded.beamedTouches());
        if (standardViolin)
            score = BeamedOpenStringHarmonics.capture(score, events, labels, gray,
                    decoderGray == null ? gray : decoderGray, width, height, beats, starts, keys);
        if (standardViolin)
            score = BeamedArtificialFourths.retainDottedBeams(score, events, labels, gray,
                    decoderGray == null ? gray : decoderGray, width, height, starts, keys, physicalPage,
                    decoded.printedOctaveSpans(), beamedHarmonicAccidentals);
        if (standardViolin)
            score = ClosedBeamedOpenStringRun.capture(score, events, physicalPage, labels, gray,
                    decoderGray == null ? gray : decoderGray, width, height, beats, starts, keys);
        score = ClosedSixteenthDyads.captureWrittenOctaveQuartets(
                score, events, gray, decoderGray == null ? gray : decoderGray, labels,
                width, height, physicalPage, beats, starts);
        if (standardViolin)
            score = ClosedDoubleHarmonicQuarters.retainReverseTerminalStackRoles(score, events,
                    opticalWords,
                    gray, decoderGray == null ? gray : decoderGray, width, height, beats, starts, keys);
        ClosedDoubleHarmonicQuarters.retainOpposedThirdRoles(score, events, width, height, beats, starts, keys);
        var result = new LinkedHashMap<String, Object>();
        result.put("schemaVersion", 1);
        result.put("width", width);
        result.put("height", height);
        var ledgerExpressions = LedgerThirdExpressions.capture(
                score, gray, decoderGray == null ? gray : decoderGray, width, height, physicalPage);
        score = PrintedSegueDirection.retain(ledgerExpressions.score(), opticalWords, gray, rhythmRaster,
                width, height, physicalPage, initialMeter.quarterBeats());
        result.put("score", score);
        SourceMeterCropExchange.expose(result, score.meterChanges());
        if (tabs.isEmpty()) {
            var pair = PrintedGrandStaff.find(decoded.physicalStaffs(), score, gray, width, height, decoderGray);
            if (pair == null)
                pair = PrintedGrandStaff.ensemblePair(decoded.physicalStaffs(), score, gray,
                        decoderGray, width, height);
            if (pair != null) result.put("printedGrandStaff", pair);
            if (!decoded.systemBraces().isEmpty() && decoded.score().measures().equals(score.measures()))
                result.put("printedSystemBraces", decoded.systemBraces());
        }
        result.put("events", events);
        result.put("tablatureWarnings", tabWarnings);
        result.put("measureBeats", beats);
        var printedOctaves = new ArrayList<Object>();
        for (var span : retainedStaffOctaves(decoded.printedOctaveSpans(), events, wrapped.continuations()))
            printedOctaves.add(new PrintedOctaveFragments.CompleteSpan(span));
        printedOctaves.addAll(PrintedOctaveFragments.retain(
                decoded.printedOctaveSpans(), events, wrapped.continuations(), beats));
        if (!printedOctaves.isEmpty()) result.put("printedOctaveSpans", printedOctaves);
        if (!hollow.isEmpty()) result.put("printedOpenHarmonicChords", hollow);
        var accidentals = decoded.accidentalSource().printedMarks(
                decoded.originalNotes(), score.notes(), decoded.accidentalMeasures());
        accidentals =
                SourceLocalAccidental.includeClosedTripletSharps(
                        accidentals, decoded.provedSharpOwners(), score.notes());
        accidentals = SourceLocalAccidental.includeProvedLocalMarks(
                accidentals, decoded.provedDoubleSharpOwners(), score.notes(),
                ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP);
        accidentals = SourceLocalAccidental.includeProvedLocalMarks(
                accidentals, provedDyadAccidentals, score.notes());
        accidentals = SourceLocalAccidental.retainBeamedSharpRestatements(
                accidentals, score.notes(), score.measures(), gray,
                decoderGray == null ? gray : decoderGray, width, height);
        accidentals = SourceLocalAccidental.retainLedgerSixthNaturals(
                accidentals, score.notes(), score.measures(), gray,
                decoderGray == null ? gray : decoderGray, width, height);
        accidentals = SourceLocalAccidental.retainBeamedOctaveAccidentals(
                accidentals, score.notes(), score.measures(), labels, gray,
                decoderGray == null ? gray : decoderGray, width, height);
        accidentals = SourceLocalAccidental.retainSingleStaffTripletFlats(
                accidentals, score.notes(), score.measures(), labels, gray,
                decoderGray == null ? gray : decoderGray, width, height);
        if (!beamedHarmonicAccidentals.isEmpty() || sharedThird >= 0 || events.stream().anyMatch(
                event -> Boolean.TRUE.equals(event.get("mixedHarmonicQuarter")))) {
            var marks = new java.util.TreeMap<Integer, SourceLocalAccidental.PrintedMark>();
            for (var mark : accidentals) marks.put(mark.noteIndex(), mark);
            for (var mark : beamedHarmonicAccidentals) marks.putIfAbsent(mark.noteIndex(), mark);
            for (int i = 0; i < events.size(); i++) {
                if (i != sharedThird && !Boolean.TRUE.equals(events.get(i).get("mixedHarmonicQuarter"))) continue;
                int sign = score.notes().get(i).writtenAccidental();
                if (sign != ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                    marks.put(i, new SourceLocalAccidental.PrintedMark(i, sign));
            }
            accidentals = List.copyOf(marks.values());
        }
        if (tabs.isEmpty())
            accidentals = PrintedAccidentalSpineRecovery.retain(
                    accidentals, score, labels, gray, decoderGray, width, height);
        if (tabs.isEmpty())
            accidentals = ClosedOctavePrintedMarks.naturals(
                    accidentals, score, gray, decoderGray == null ? gray : decoderGray, width, height);
        if (tabs.isEmpty()) {
            var existingMarks = new java.util.HashSet<Integer>();
            for (var mark : accidentals) existingMarks.add(mark.noteIndex());
            var proved = PrintedLocalAccidentalInk.find(score, existingMarks::contains,
                    gray, decoderGray == null ? gray : decoderGray, width, height);
            accidentals = SourceLocalAccidental.includeProvedLocalMarks(accidentals, proved, score.notes());
            var printedScore = score;
            byte[] annotationInk = gray, printedInk = decoderGray == null ? gray : decoderGray;
            accidentals = accidentals.stream().filter(mark -> mark.accidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL
                    || !PrintedLocalAccidentalInk.flagAlias(printedScore, mark.noteIndex(),
                            annotationInk, printedInk, width, height)).toList();
        }
        if (!accidentals.isEmpty()) {
            result.put("printedAccidentals", accidentals.stream().map(mark -> {
                var value = new java.util.LinkedHashMap<String, Object>();
                value.put("noteIndex", mark.noteIndex());
                value.put("accidental", mark.accidental());
                if (Boolean.TRUE.equals(mark.naturalPrefix())) value.put("naturalPrefix", true);
                return value;
            }).toList());
        }
        if (!wrapped.continuations().isEmpty())
            result.put("printedMeasureContinuations", wrapped.continuations());
        var barlineStyles = PrintedBarlineStyles.capture(
                decoderGray == null ? gray : decoderGray, gray, width, height, score.measures(),
                wrapped.continuations());
        if (!barlineStyles.isEmpty()) result.put("printedBarlineStyles", barlineStyles);
        if (tabs.isEmpty()) {
            score = IncompleteDownstemQuartets.complete(score,
                    decoderGray == null ? gray : decoderGray, gray, width, height);
            score = ClosedDottedSixteenths.completeDottedQuartetBeams(score,
                    initialMeter,
                    gray, decoderGray == null ? gray : decoderGray, width, height);
            var printedAccidentalOwners = new java.util.HashSet<Integer>();
            for (var mark : accidentals)
                printedAccidentalOwners.add(mark.noteIndex());
            score = PrintedDottedPairSlurs.apply(score, gray, decoderGray == null ? gray : decoderGray,
                    width, height, printedAccidentalOwners::contains);
            score = PortatoEndpointDots.retain(score, gray, rhythmRaster, width, height, physicalPage);
            result.put("score", score);
            var fingerings = PrintedFingeringDigits.capture(
                    gray, decoderGray == null ? gray : decoderGray, width, height,
                    opticalWords, score, events);
            fingerings = StaffOverlaidBeamFingering.include(
                    fingerings, gray, decoderGray == null ? gray : decoderGray, width, height,
                    annotations.words(), score);
            fingerings = MeasuredStaffFingerings.retain(
                    fingerings, score, labels, gray, decoderGray == null ? gray : decoderGray, width, height);
            var parenthetical = ParentheticalFingerings.capture(fingerings, score, annotations.words(),
                    labels, gray, decoderGray == null ? gray : decoderGray, width, height);
            fingerings = RuledTripletFingeringAlias.attach(
                    parenthetical.marks(), printedFingerThrees, score.notes());
            fingerings = ClosedOctavePrintedMarks.fingerings(fingerings, score, gray,
                    decoderGray == null ? gray : decoderGray, width, height, annotations.words());
            if (!ledgerExpressions.fingerings().isEmpty()) {
                var combined = new ArrayList<>(fingerings);
                for (var proved : ledgerExpressions.fingerings()) {
                    combined.removeIf(mark -> mark.noteIndex() == proved.noteIndex()
                            && mark.placement() == proved.placement());
                    combined.add(proved);
                }
                fingerings = List.copyOf(combined);
            }
            var extraTwos = ParentheticalStaffFingering.staffCrossedTwos(
                    parenthetical, fingerings, score, gray, decoderGray == null ? gray : decoderGray,
                    width, height);
            var retained = new ArrayList<>(fingerings);
            for (var two : extraTwos) {
                if (!fingerings.contains(two)) retained.add(two);
            }
            ClosedDottedSixteenths.includeDottedPairTerminalDigits(retained, score,
                    new ScoreMeterMap(initialMeter.quarterBeats(), score.meterChanges()),
                    gray, decoderGray == null ? gray : decoderGray, width, height);
            if (!fingerings.isEmpty()) {
                PrintedFingeringDigits.includeDottedTripletTerminalDigits(
                        retained, score, events, gray, decoderGray == null ? gray : decoderGray,
                        width, height);
                var withTerminalFingers = WrappedEighthTriplets.retainTerminalFingerTriplets(
                        score, fingerings, gray, decoderGray == null ? gray : decoderGray, width, height);
                var continuationSeconds = Set.copyOf(wrapped.continuations());
                result.put("score", PrintedFingeringDigits.retainUnnumberedHighLedgerRuns(
                        withTerminalFingers, fingerings, gray, decoderGray == null ? gray : decoderGray, width, height,
                        measure -> continuationSeconds.contains(measure) || continuationSeconds.contains(measure + 1)));
            }
            var floorMeter = new ScoreMeterMap(initialMeter.quarterBeats(), score.meterChanges());
            ClosedDottedSixteenths.includeDottedPairFloorDigits(retained, score, floorMeter,
                    gray, decoderGray == null ? gray : decoderGray, width, height);
            PrintedFingeringDigits.includeBeamedFloorFingerings(retained, score, floorMeter,
                    gray, decoderGray == null ? gray : decoderGray, width, height);
            PrintedFingeringDigits.includeDownstemDottedSixteenthFingerings(
                    retained, score, events, opticalWords, gray,
                    decoderGray == null ? gray : decoderGray, width, height);
            var figureFingerings = new ArrayList<>(OpeningPortatoFingerings.capture(
                    score, gray, rhythmRaster, width, height));
            figureFingerings.addAll(ClosingFigureFingerings.capture(score, gray, rhythmRaster, width, height));
            figureFingerings.addAll(MixedDottedCadenceFingerings.capture(score, gray, rhythmRaster, width, height));
            figureFingerings.addAll(UpperFingeringRecovery.capture(score, gray, rhythmRaster, width, height));
            for (var mark : figureFingerings) {
                if (retained.stream().noneMatch(old -> old.noteIndex() == mark.noteIndex()
                        && old.placement() == mark.placement())) retained.add(mark);
            }
            var ruledFingerings = RuledBeamTerminalFingerings.retain(
                    retained, score, gray, rhythmRaster, width, height);
            var finalFingerings = LowerDottedBeamFingers.retain(
                    ruledFingerings, score, gray, rhythmRaster, width, height);
            if (!finalFingerings.isEmpty()) result.put("printedFingerings", finalFingerings);
            var primaryFingerings = fingerings;
            if (!parenthetical.groups().isEmpty()) {
                result.put("printedFingeringGroups", parenthetical.groups().stream().map(group -> {
                    var row = new java.util.LinkedHashMap<String,Object>();
                    row.put("startNoteIndex", group.startNoteIndex());
                    row.put("endNoteIndex", group.endNoteIndex());
                    row.put("placement", group.placement());
                    if (primaryFingerings.stream().anyMatch(mark -> mark.noteIndex() == group.startNoteIndex()
                            && mark.placement() == group.placement() && mark.digit() != 3)
                            || extraTwos.stream().anyMatch(mark -> mark.noteIndex() == group.startNoteIndex()
                                    && mark.placement() == group.placement())) row.put("startDigit", 3);
                    return row;
                }).toList());
            }
            byte[] geometry = decoderGray == null ? gray : decoderGray;
            var marks = new ArrayList<PrintedRomanStrings.Mark>();
            if (standardViolin) {
                var romanScore = score;
                byte[] romanLabels = labels;
                marks.addAll(PrintedRomanStrings.capture(geometry, gray, width, height, annotations.words(),
                        score, events, () -> OmrScoreInterpreter.techniqueStaffs(
                                romanLabels, geometry, width, height, romanScore.measures())));
            }
            var openingMarks = new ArrayList<>(OpeningRomanStrings.capture(gray, geometry, width, height,
                    annotations.words(), score, events));
            for (var proved : OpeningRomanStrings.captureFromInk(score, gray, geometry, width, height))
                if (openingMarks.stream().noneMatch(mark -> mark.noteIndex() == proved.noteIndex()
                        && mark.placement().equals(proved.placement()))) openingMarks.add(proved);
            for (var mark : openingMarks) {
                if (marks.stream().noneMatch(previous -> previous.noteIndex() == mark.noteIndex()
                        && previous.placement().equals(mark.placement()))) marks.add(mark);
            }
            if (!marks.isEmpty()) result.put("printedStringMarks", marks);
            var stringContinuations = PrintedStringContinuations.capture(
                    gray, geometry, width, height, annotations.words(), openingMarks, score, events);
            if (!stringContinuations.isEmpty())
                result.put("printedStringContinuations", stringContinuations);
            var bowPositions = OpeningBowPositionDirections.capture(
                    gray, geometry, width, height, annotations.words(), score, events);
            if (!bowPositions.directions().isEmpty())
                result.put("printedBowPositionDirections", bowPositions.directions());
            if (!bowPositions.connectors().isEmpty())
                result.put("printedBowPositionConnectors", bowPositions.connectors());
        }
        var tempoReview = decoded.tempoReview().stream().map(PrintedTempoReview.Mark::measureIndex).toList();
        if (!tempoReview.isEmpty()) result.put("tempoReviewMeasures", tempoReview);
        // Diagnostic only. The meter and raster selectors consume timingReviewMeasures.
        var tuplets = new NestedSextupletPrint.Review();
        tuplets.observe(score, gray, width, height);
        var ambiguous = tuplets.selected(score);
        if (!ambiguous.isEmpty())
            result.put("warnings", List.of("Check the printed tuplet brackets in page measures "
                    + String.join(", ", ambiguous.stream().map(i -> Integer.toString(i + 1)).toList()) + "."));
        var hollowBars = PitchContextReview.Hollow.inspect(score, gray, width, height);
        if (!hollowBars.isEmpty()) result.put("headReviewMeasures", hollowBars);
        int[] reviewBars = RecognitionReview.suspectMeasures(score, events, starts);
        if (reviewBars.length > 0) result.put("timingReviewMeasures", reviewBars);
        if (initialMeter.quarterBeats() == 4 && (physicalPage == -1 || physicalPage == 0)) {
            var suggestion = CroppedOpeningMeterReview.suggest(score, beats, width, height);
            if (suggestion != null) {
                result.put("suggestedOpeningMeter", new int[]{suggestion.numerator(), suggestion.denominator()});
                if (suggestion.equals(WrittenMeterLaneEvidence.croppedMeter(
                        score.measures(), score.notes(), width, height)))
                    result.put("suggestedOpeningMeterWrittenClock", true);
            }
        }
        result.put("totalBeats", starts[beats.length]);
        return result;
    }

    static List<OctaveMarkDetector.StaffSpan> retainedStaffOctaves(
            List<OctaveMarkDetector.StaffSpan> spans, List<Map<String, Object>> events,
            List<Integer> continuations) {
        var result = new ArrayList<OctaveMarkDetector.StaffSpan>();
        for (var span : spans) {
            if (span.fragment() != null || continuations.contains(span.firstMeasureIndex())
                    || continuations.contains(span.lastMeasureIndex() + 1)) continue;
            var occupied = new java.util.BitSet();
            boolean partial = false;
            for (var event : events) {
                if (!(event.get("measureIndex") instanceof Integer measure)
                        || measure < span.firstMeasureIndex()
                        || measure > span.lastMeasureIndex()
                        || !Integer.valueOf(span.staffIndex()).equals(event.get("staffIndex"))
                        || !Integer.valueOf(span.staffCount()).equals(event.get("staffCount")))
                    continue;
                if (!(event.get("midi") instanceof Number)
                        || !Integer.valueOf(span.octaveShift()).equals(event.get("octaveShift"))) {
                    partial = true;
                    break;
                }
                occupied.set(measure);
            }
            if (!partial && occupied.nextClearBit(span.firstMeasureIndex()) > span.lastMeasureIndex())
                result.add(span);
        }
        return List.copyOf(result);
    }

    private static ScorePageInterpretation appendOpenStringHarmonics(
            ScorePageInterpretation score, List<Map<String, Object>> events,
            List<OpenStringHarmonics.Recovery> recovered, int height) {
        if (recovered.isEmpty()) return score;
        var notes = new ArrayList<>(score.notes());
        var owners = new ArrayList<>(java.util.stream.IntStream.range(0, notes.size()).boxed().toList());
        for (var harmonic : recovered) {
            var anchor = events.get(harmonic.owner());
            if (Boolean.TRUE.equals(anchor.get("durationFallback"))) continue;
            var note = harmonic.note();
            var event = new LinkedHashMap<String, Object>();
            event.put("measureIndex", note.measureIndex());
            event.put("staffIndex", note.staffIndex());
            event.put("staffCount", note.staffCount());
            event.put("sourceNoteIndex", notes.size());
            event.put("midi", harmonic.soundingMidi());
            event.put("writtenMidi", harmonic.touchMidi());
            event.put("harmonicTouchMidi", harmonic.touchMidi());
            event.put("openStringMidi", harmonic.openMidi());
            if (Boolean.TRUE.equals(anchor.get("compoundUpstemHarmonicBar"))) {
                event.put("compoundUpstemHarmonicBar", true);
                event.put("compoundHarmonicFingering", anchor.remove("compoundNaturalHarmonicFingering"));
            }
            if (Boolean.TRUE.equals(anchor.get("mixedHarmonicQuarter")))
                event.put("mixedHarmonicQuarter", true);
            event.put("clefInferred", false);
            event.put("startBeat", anchor.get("startBeat"));
            event.put("durationBeats", anchor.get("durationBeats"));
            event.put("durationFallback", false);
            event.put("tiedFromPrevious", false);
            event.put("x", anchor.get("x"));
            event.put("y", note.pageY() * height);
            if (anchor.containsKey("writtenPlacement"))
                event.put("writtenPlacement", anchor.get("writtenPlacement"));
            events.add(event);
            notes.add(note);
            owners.add(-1);
        }
        if (notes.size() == score.notes().size()) return score;
        return score.withNotes(notes, owners).withClockContextSource(
                score.clockContextSource().withNoteCount(notes.size()));
    }

    /** Optional source engraving context; existing event clocks remain the playback clock. */
    static void attachWrittenPlacements(
            List<ScoreNoteEvent> notes, List<Map<String, Object>> events, float[] beats) {
        attachWrittenPlacements(notes, events, beats, new boolean[beats.length]);
    }

    static void attachBracedClosingAttacks(ScorePageInterpretation score, List<MixedStaffBrace.SystemPair> braces,
            List<Map<String, Object>> events, float[] beats, double[] starts) {
        int bar = beats.length - 1;
        var candidates = ClosingAttack.bracedPageTails(score, braces, beats[bar]);
        if (candidates.isEmpty() || events.size() != score.notes().size()) return;
        for (int i = 0; i < score.notes().size(); i++) {
            var note = score.notes().get(i);
            var candidate = candidates.get(note);
            if (candidate == null) continue;
            var event = events.get(i);
            double sourceOnset = ScoreNoteTiming.beatInMeasure(note, beats[bar]);
            double duration = ScoreNoteTiming.writtenDurationBeats(note);
            if (!Boolean.FALSE.equals(event.get("durationFallback"))
                    || !java.util.Objects.equals(event.getOrDefault("sourceNoteIndex", i), i)
                    || !(event.get("startBeat") instanceof Number start) || start.doubleValue() != starts[bar] + sourceOnset
                    || !(event.get("durationBeats") instanceof Number length) || length.doubleValue() != duration)
                continue;
            boolean retained = event.containsKey("writtenPlacement");
            var placement = event.get("writtenPlacement");
            if (!retained)
                placement = ScoreNoteTiming.writtenPlacement(note, score.notes(), beats[bar]).orElse(null);
            if (!(placement instanceof ScoreNoteTiming.WrittenPlacement written) || written.grace()
                    || written.onsetBeats() != sourceOnset || written.durationBeats() != duration)
                continue;
            event.put("bracedClosingAttack", Map.of("sourceOnsetBeats", sourceOnset,
                    "onsetBeats", candidate.onset(), "durationBeats", duration, "retainedWritten", retained));
        }
    }

    private static void attachWrittenPlacements(
            List<ScoreNoteEvent> notes, List<Map<String, Object>> events, float[] beats,
            boolean[] cadences) {
        if (notes.stream().noneMatch(n -> (n.articulations() & NoteOrnament.GRACE) != 0)) return;
        if (notes.size() != events.size())
            throw new IllegalArgumentException("Written placement needs one event per source head");
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (cadences[note.measureIndex()]) {
                events.get(i).put("writtenPlacement", new ScoreNoteTiming.WrittenPlacement(
                        0, beats[note.measureIndex()], -1, -1, false, 0));
                continue;
            }
            var placement =
                    ScoreNoteTiming.writtenPlacement(note, notes, beats[note.measureIndex()]);
            if (placement.isPresent()) events.get(i).put("writtenPlacement", placement.get());
        }
    }

    static void attachNotePerformance(
            List<ScoreNoteEvent> notes, List<Map<String, Object>> events) {
        for (int index = 0; index < notes.size(); index++) {
            var note = notes.get(index);
            if (!events.get(index).containsKey("sourceNoteIndex"))
                events.get(index).put("sourceNoteIndex", index);
            if (note.tupletDivisor() != 1) {
                events.get(index).put("tupletActualNotes", note.tupletDivisor());
                events.get(index).put("tupletNormalNotes", note.tupletNormalNotes());
            }
            if (note.kind() == ScoreNoteEvent.Kind.UNPITCHED) continue;
            var target = GlissPitchTarget.next(note, notes);
            if (target != null && target.kind() == ScoreNoteEvent.Kind.UNPITCHED) continue;
            if (target == null) continue;
            var sourceEvent = events.get(index);
            var targetEvent = events.get(notes.indexOf(target));
            double end =
                    ((Number) sourceEvent.get("startBeat")).doubleValue()
                            + ((Number) sourceEvent.get("durationBeats")).doubleValue();
            if (Math.abs(end - ((Number) targetEvent.get("startBeat")).doubleValue()) <= .04)
                sourceEvent.put(
                        "glissando",
                        Map.of("style", "white_keys", "targetMidi", targetEvent.get("midi")));
        }
        attachStraightSlides(notes, events);
    }

    private static void attachStraightSlides(
            List<ScoreNoteEvent> notes, List<Map<String, Object>> events) {
        if (notes.size() != events.size()) return;
        var indices = new java.util.IdentityHashMap<ScoreNoteEvent, Integer>();
        var duplicate = new java.util.IdentityHashMap<ScoreNoteEvent, Boolean>();
        for (int i = 0; i < notes.size(); i++)
            if (indices.put(notes.get(i), i) != null) duplicate.put(notes.get(i), true);
        var pairs = new ArrayList<int[]>();
        var outgoing = new int[notes.size()];
        for (int target = 0; target < notes.size(); target++) {
            var prior = SlidePitchSource.previous(notes.get(target), notes);
            Integer source = indices.get(prior);
            if (source == null
                    || duplicate.containsKey(prior)
                    || duplicate.containsKey(notes.get(target))) continue;
            if (!slideEndpoint(notes.get(source), events.get(source), source)
                    || !slideEndpoint(notes.get(target), events.get(target), target)) continue;
            double end =
                    ((Number) events.get(source).get("startBeat")).doubleValue()
                            + ((Number) events.get(source).get("durationBeats")).doubleValue();
            double next = ((Number) events.get(target).get("startBeat")).doubleValue();
            if (Math.abs(end - next) > 8 * Math.max(Math.ulp(end), Math.ulp(next))) continue;
            pairs.add(new int[] {source, target});
            outgoing[source]++;
        }
        for (int[] pair : pairs)
            if (outgoing[pair[0]] == 1)
                events.get(pair[1])
                        .put(
                                "slide",
                                Map.of(
                                        "style",
                                        "continuous",
                                        "sourceNoteIndex",
                                        pair[0],
                                        "sourceMidi",
                                        events.get(pair[0]).get("midi")));
    }

    private static boolean slideEndpoint(
            ScoreNoteEvent note, Map<String, Object> event, int index) {
        if (note.kind() != ScoreNoteEvent.Kind.PITCHED
                || (note.articulations() & 32768) != 0
                || note.clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN
                || Boolean.TRUE.equals(event.get("clefInferred"))
                || !"PITCHED".equals(event.getOrDefault("kind", "PITCHED"))
                || !Boolean.FALSE.equals(event.get("durationFallback"))
                || event.containsKey("glissando")
                || event.containsKey("guitarEffect")) return false;
        if (!Integer.valueOf(note.measureIndex()).equals(event.get("measureIndex"))
                || !Integer.valueOf(note.staffIndex()).equals(event.get("staffIndex"))
                || !Integer.valueOf(note.staffCount()).equals(event.get("staffCount"))
                || (event.containsKey("sourceNoteIndex")
                        && !Integer.valueOf(index).equals(event.get("sourceNoteIndex"))))
            return false;
        if (!(event.get("midi") instanceof Integer midi)
                || midi < 0
                || midi > 127
                || !(event.get("startBeat") instanceof Number start)
                || !(event.get("durationBeats") instanceof Number duration)) return false;
        return Double.isFinite(start.doubleValue())
                && start.doubleValue() >= 0
                && Double.isFinite(duration.doubleValue())
                && duration.doubleValue() > 0;
    }

    static int[] measureKeys(int count, int initialKey, List<ScoreKeyChange> changes) {
        int[] keys = new int[count];
        // Keep the last applicable entry in source order, even for unsorted input.
        for (int index = 0; index < changes.size(); index++) {
            int measure = changes.get(index).measureIndex();
            if (measure < count) keys[measure] = index + 1;
        }
        int latest = 0;
        for (int measure = 0; measure < count; measure++) {
            latest = Math.max(latest, keys[measure]);
            keys[measure] = latest == 0 ? initialKey : changes.get(latest - 1).fifths();
        }
        return keys;
    }

    private static float[] measureBeats(
            int count, float initialBeats, List<ScoreMeterChange> changes) {
        float[] beats = new float[count];
        for (var change : changes) {
            int index = change.measureIndex();
            if (index < count) beats[index] = change.quarterBeats();
            else if (index > count) throw new IllegalArgumentException("Meter change outside page");
        }
        float current = initialBeats;
        for (int index = 0; index < count; index++) {
            // A zero entry means no change. Every ScoreMeterChange has positive duration.
            if (beats[index] != 0) current = beats[index];
            else beats[index] = current;
        }
        return beats;
    }

    private static List<SheetInterpreter.Word> readWords(DataInputStream in, int count)
            throws IOException {
        var words = new ArrayList<SheetInterpreter.Word>(count);
        byte[] text = new byte[0];
        for (int i = 0; i < count; i++) {
            int length = readCount(in);
            if (length > text.length) text = new byte[Math.max(length, text.length * 2)];
            in.readFully(text, 0, length);
            words.add(new SheetInterpreter.Word(
                    new String(text, 0, length, StandardCharsets.UTF_8),
                    in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat()));
        }
        return words;
    }

    private static int readCount(DataInputStream in) throws IOException {
        int count = in.readInt();
        if (count < 0 || count > 10000) throw new IOException("Annotation limit exceeded");
        return count;
    }

    private static List<SheetInterpreter.NumberToken> readNumbers(DataInputStream in)
            throws IOException {
        int count = readCount(in);
        var result = new ArrayList<SheetInterpreter.NumberToken>(count);
        if (count == 0) return result;
        var record = ByteBuffer.allocate(6 * Integer.BYTES);
        for (int i = 0; i < count; i++) {
            in.readFully(record.array());
            record.clear();
            result.add(
                    new SheetInterpreter.NumberToken(
                            record.getInt(),
                            record.getFloat(),
                            record.getFloat(),
                            record.getFloat(),
                            record.getFloat(),
                            record.getFloat()));
        }
        return result;
    }

    private static final ClassValue<java.lang.reflect.RecordComponent[]> JSON_FIELDS =
            new ClassValue<>() {
                @Override
                protected java.lang.reflect.RecordComponent[] computeValue(Class<?> type) {
                    // Section resets belong only to playback, never to a decoded guide.
                    if (type == ScoreDynamicChange.class)
                        return java.util.Arrays.stream(type.getRecordComponents())
                                .filter(field -> !field.getName().equals("sectionReset"))
                                .toArray(java.lang.reflect.RecordComponent[]::new);
                    return type.getRecordComponents();
                }
            };

    static String json(Object value) throws Exception {
        var output = new StringBuilder();
        appendJson(output, value);
        return output.toString();
    }

    private static void appendJson(StringBuilder out, Object value) throws Exception {
        if (value == null) {
            out.append("null");
        } else if (value instanceof String s) {
            out.append('"');
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '\\' || c == '"') out.append('\\').append(c);
                else if (c < 32)
                    out.append("\\u00").append(Character.forDigit(c >>> 4, 16))
                            .append(Character.forDigit(c & 15, 16));
                else out.append(c);
            }
            out.append('"');
        } else if (value instanceof Number n) {
            out.append(Double.isFinite(n.doubleValue()) ? n.toString() : "null");
        } else if (value instanceof Boolean) {
            out.append(value.toString());
        } else if (value instanceof ScorePlaybackDirection direction
                && direction.details().equals(ScorePlaybackDirection.Details.legacy())) {
            out.append("{\"measureBoundary\":").append(direction.measureBoundary())
                    .append(",\"kind\":").append(direction.kind().wireId()).append('}');
        } else if (value instanceof ScorePlaybackDirection.Kind kind) {
            out.append(kind.wireId());
        } else if (value instanceof java.util.Optional<?> optional) {
            appendJson(out, optional.orElse(null));
        } else if (value instanceof Enum<?> enumeration) {
            appendJson(out, enumeration.name());
        } else if (value instanceof Map<?, ?> map) {
            out.append('{');
            boolean first = true;
            for (var entry : map.entrySet()) {
                if (!first) out.append(',');
                first = false;
                appendJson(out, entry.getKey().toString());
                out.append(':');
                appendJson(out, entry.getValue());
            }
            out.append('}');
        } else if (value.getClass().isRecord()) {
            out.append('{');
            boolean first = true;
            for (var component : JSON_FIELDS.get(value.getClass())) {
                String name = component.getName();
                // An omitted kind is the pitched default in the JSON contract.
                if (value instanceof ScoreNoteEvent note
                        && note.kind() == ScoreNoteEvent.Kind.PITCHED
                        && name.equals("kind")) continue;
                if (value instanceof ScoreBeamSource.Group group
                        && group.tupletMark() == null
                        && name.equals("tupletMark")) continue;
                if (value instanceof ScoreTechniqueChange technique
                        && technique.placement() == null && name.equals("placement")) continue;
                if (!first) out.append(',');
                first = false;
                appendJson(out, name);
                out.append(':');
                appendJson(out, component.getAccessor().invoke(value));
            }
            out.append('}');
        } else if (value instanceof Iterable<?> items) {
            out.append('[');
            boolean first = true;
            for (var item : items) {
                if (!first) out.append(',');
                first = false;
                appendJson(out, item);
            }
            out.append(']');
        } else if (value.getClass().isArray()) {
            out.append('[');
            int size = java.lang.reflect.Array.getLength(value);
            for (int i = 0; i < size; i++) {
                if (i > 0) out.append(',');
                appendJson(out, java.lang.reflect.Array.get(value, i));
            }
            out.append(']');
        } else {
            throw new IllegalArgumentException("Unsupported JSON value " + value.getClass());
        }
    }
}
