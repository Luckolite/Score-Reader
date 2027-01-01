# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Shared image and PDF document recognition for the Python API and CLI."""
import hashlib
import io
import json
import locale
import math
import struct
import subprocess
import tempfile
import zlib
from contextlib import ExitStack, contextmanager, suppress
from functools import partial
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from threading import Event, RLock, Timer

from PIL import Image

from .boundary_ties import resolve_boundary_ties
from .clef_continuity import resolve as resolve_document_clefs
from .clock_context import bind_document
from .page_processing_budget import decoder_timeout_seconds
from .reader import _DEFAULT_METER
from .staff_layout import retain as retain_staff_layout
from .signature_context import inherited_declaration, omitted_page_evidence, outgoing, printed_restart


class _DecoderPipeError(RuntimeError):
    pass


@contextmanager
def _document_page_decoder(engine):
    from .reader import Interpreter
    from .runtime import java_executable

    decode = engine._decode_page
    if (getattr(engine, "_decoder_scope", None) is not None
            or getattr(decode, "__func__", None) is not Interpreter._decode_page):
        yield decode
        return

    with _decoder_pipe([java_executable(), "-Xmx1g"], engine.jar) as (_, run_page):
        yield partial(decode, run_decoder=run_page)


@contextmanager
def _decoder_pipe(java, jar):
    command = [*java, "-cp", str(jar), "io.github.luckolite.interpreter.DocumentPageDecoder"]
    # A file keeps JVM diagnostics available even if an error exceeds pipe capacity.
    with tempfile.TemporaryFile() as errors, subprocess.Popen(
            command, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=errors) as process:
        def send(arguments):
            packet = bytearray([len(arguments)])
            for argument in arguments:
                encoded = argument.encode("utf-8")
                packet.extend(struct.pack(">I", len(encoded)))
                packet.extend(encoded)
            process.stdin.write(packet)
            process.stdin.flush()

        def run_page(arguments, pixels):
            timeout = decoder_timeout_seconds(pixels, 1)
            expired = Event()

            def stop():
                expired.set()
                with suppress(OSError):
                    process.kill()

            watchdog = Timer(timeout, stop)
            watchdog.start()
            try:
                try:
                    send(arguments)
                    ack = process.stdout.read(1)
                except OSError:
                    # Windows can report EINVAL when an exited child closes its pipe.
                    with suppress(OSError):
                        process.stdin.close()
                    ack = b""
                if not ack:
                    process.wait()
            finally:
                watchdog.cancel()
                watchdog.join()

            if expired.is_set():
                raise subprocess.TimeoutExpired(command, timeout)
            if ack == b"\x01":
                return
            if ack:
                raise _DecoderPipeError("Unexpected document decoder response")
            errors.seek(0)
            message = errors.read().decode(locale.getpreferredencoding(False), errors="replace")
            raise _DecoderPipeError("Decoder failed: " + (message.strip() or f"exit {process.returncode}"))

        try:
            yield send, run_page
        finally:
            with suppress(OSError):
                process.stdin.close()
            if process.poll() is None:
                try:
                    process.wait(timeout=5)
                except subprocess.TimeoutExpired:
                    with suppress(OSError):
                        process.kill()


def _signature_pitch_change(page, candidate, before, after):
    owner = before.get('sourceNoteIndex')
    notes = page['score']['notes']
    if (page['initialKeyFifths'] == candidate['initialKeyFifths']
            or type(owner) is not int or not 0 <= owner < len(notes)
            or type(before.get('midi')) is not int or type(after.get('midi')) is not int
            or abs(before['midi'] - after['midi']) > 2):
        return False
    note = notes[owner]
    return (note.get('writtenAccidental') == 2 and note.get('measureIndex') == before.get('measureIndex')
            and note.get('staffIndex') == before.get('staffIndex'))


def _same_replay_source(page, candidate):
    """The fallback signature may change pitch or bar length, never the printed owners."""
    if any(page.get(k) != candidate.get(k) for k in page.keys() | candidate.keys()
           if k not in ("initialMeter", "initialKeyFifths", "measureBeats", "totalBeats", "events")):
        return False
    beats, new_beats = page["measureBeats"], candidate["measureBeats"]
    if len(beats) != len(new_beats) or len(page["events"]) != len(candidate["events"]):
        return False
    if beats != new_beats and page["initialMeter"] == candidate["initialMeter"]:
        return False
    offsets = [(0, 0)]
    for before, after in zip(beats, new_beats):
        if not (0 < before < math.inf and 0 < after < math.inf):
            return False
        offsets.append((offsets[-1][0] + before, offsets[-1][1] + after))
    if not math.isclose(page["totalBeats"] - offsets[-1][0], candidate["totalBeats"] - offsets[-1][1],
                        abs_tol=.0001):
        return False
    for a, b in zip(page["events"], candidate["events"]):
        bar = a.get("measureIndex")
        if (type(bar) is not int or not 0 <= bar < len(beats)
                or any(a.get(k) != b.get(k) for k in a.keys() | b.keys() if k not in ("midi", "startBeat"))):
            return False
        if a.get('midi') != b.get('midi') and not _signature_pitch_change(page, candidate, a, b):
            return False
        old_start, new_start = offsets[bar]
        # Compare bar-relative phase. A closing attack can already be clamped to
        # fit its written duration against the old or new right edge.
        before = a["startBeat"] - old_start
        after = b["startBeat"] - new_start
        if not math.isclose(before * new_beats[bar] / beats[bar], after, abs_tol=.0001):
            duration = a["durationBeats"]
            if (beats[bar] == new_beats[bar] or a.get("durationFallback")
                    or abs(before + duration - beats[bar]) > .0001
                    or abs(after + duration - new_beats[bar]) > .0001):
                return False
    return True


def _same_signature_owners(page, candidate):
    """A known meter may rebuild the clocks. It cannot replace a visual owner."""
    recalculate = ('initialMeter', 'initialKeyFifths', 'measureBeats', 'totalBeats', 'events',
                   'timingReviewMeasures', 'warnings')
    if any(page.get(k) != candidate.get(k) for k in page.keys() | candidate.keys() if k not in recalculate):
        return False
    if ([warning for warning in page.get('warnings', ()) if not warning.startswith('Check rhythm in these')]
            != [warning for warning in candidate.get('warnings', ()) if not warning.startswith('Check rhythm in these')]):
        return False
    if (len(page['events']) != len(candidate['events'])
            or len(page['measureBeats']) != len(candidate['measureBeats'])):
        return False
    derived = {'midi'}
    if page['initialMeter'] != candidate['initialMeter']:
        derived.update(('writtenPlacement', 'startBeat', 'durationBeats', 'durationFallback'))
    elif page['measureBeats'] != candidate['measureBeats'] or page['totalBeats'] != candidate['totalBeats']:
        return False
    for before, after in zip(page['events'], candidate['events']):
        if any(before.get(k) != after.get(k) for k in before.keys() | after.keys()
               if k not in derived):
            return False
        if before.get('midi') != after.get('midi') and not _signature_pitch_change(page, candidate, before, after):
            return False
    return True


def _predecessor_cache(engine, digest, width, instrument):
    """Keep only proof inputs for one PDF on this interpreter, never page rasters."""
    from .reader import Interpreter
    from .ocr import LocalOcr

    if (type(engine) is not Interpreter or getattr(engine, 'structure_observer', None) is not None
            or getattr(engine, '_model_path', None) is not None
            or type(getattr(engine, 'ocr', None)) is not LocalOcr
            or getattr(engine.ocr.words, '__func__', None) is not LocalOcr.words
            or any(getattr(getattr(engine, name, None), '__func__', None) is not getattr(Interpreter, name)
                   for name in ('_prepare_page', '_decode_page', 'predict', '_ocr_words'))):
        return None
    try:
        jar = engine.jar.stat()
    except OSError:
        return None
    identity = (digest, width, instrument, engine._page_layout, engine._retry_uncertain,
                engine.model_sha256, engine.ocr.engine, engine.jar, jar.st_size, jar.st_mtime_ns)
    if getattr(engine, '_predecessor_identity', None) != identity:
        engine._predecessor_pages = {}
        engine._predecessor_identity = identity
    return engine._predecessor_pages


def _save_predecessor(cache, number, page):
    """Keep edge lanes, printed bar boundaries and declaration provenance only."""
    score = page['score']
    bars = score['measures']
    if len(bars) > 512 or len(score['notes']) + len(score.get('rests', ())) > 8192:
        return
    kept = {k: score[k] for k in ('firstMeasureNumber', 'openingPickup', 'measures', 'keyChanges',
                                   'meterChanges', 'tempoChanges', 'playbackDirections', 'clockContextSource')
            if k in score}
    # Bounded optical evidence validates the original note and rest counts.
    fields = ('measureIndex', 'staffCount', 'staffIndex', 'clefBottomDiatonic', 'kind')
    kept['notes'] = [{k: n[k] for k in fields if k in n}
                     if n.get('measureIndex') in (0, len(bars) - 1) else {'measureIndex': -1}
                     for n in score['notes']]
    kept['rests'] = [None] * len(score.get('rests', ()))
    data = {k: page[k] for k in ('sourcePage', 'measureBeats', 'printedMeasureContinuations',
                                 'printedBarlineStyles', 'inferredOpeningMeter') if k in page}
    # Most continuation pages have no printed declaration. Only a page with
    # a meter needs the full optical clock for bounded_meter_readings.
    if not kept.get('meterChanges'):
        clock = kept.pop('clockContextSource', {})
        if kept.get('keyChanges') and clock.get('origin'):
            kept['clockContextSource'] = {'origin': clock['origin']}
    encoded = zlib.compress(json.dumps(dict(data, score=kept), separators=(',', ':')).encode(), 1)
    if len(encoded) > 131072:
        return
    if len(cache) >= 64 and number not in cache:
        del cache[next(iter(cache))]
    cache[number] = encoded



def interpret_document(engine, source, *, pages=None, meter=_DEFAULT_METER, bpm=120,
                       key_fifths=None, width=None, annotations=None, progress=None, instrument=None,
                       _release_after_prediction=False, _rendered_raster=False):
    """Recognize a file. Call progress(completed, total, source_page) after each page."""
    source = Path(source)
    if not 15 <= bpm <= 400:
        raise ValueError("BPM must be 15..400")
    allow_meter = meter is _DEFAULT_METER
    # An explicit zero is a key choice, just as an explicit 4/4 is a meter.
    allow_key = key_fifths is None
    if allow_key:
        key_fifths = 0
    if not allow_meter:
        meter = tuple(meter)
    if len(meter) != 2 or any(type(value) is not int for value in meter):
        raise ValueError("meter must be a numerator/denominator integer pair")
    if type(key_fifths) is not int:
        raise ValueError("key_fifths must be -7..7")
    source_bytes = source.read_bytes()
    source_sha = hashlib.sha256(source_bytes).hexdigest()
    configured = key_fifths, meter
    initial_meter = list(meter)
    initial_key = key_fifths
    key = key_fifths
    results = []
    before_preview = None

    def check_annotations(count):
        if annotations is not None and len(annotations) != count:
            raise ValueError("Annotation count must match the number of selected pages")

    def bind_page(page, page_number, source_count):
        score = page["score"]
        # An embedded reader may have rendered a single page into a temporary
        # PNG. Only the enclosing reader knows its real document and page.
        if not _rendered_raster:
            score["clockContextSource"] = bind_document(
                score.get("clockContextSource"), len(score["notes"]), len(score["measures"]),
                len(score.get("rests", [])), source_sha, page_number - 1, source_count,
            )
        page["sourcePage"] = page_number

    def accept(page, page_number, source_count, selected_count):
        nonlocal key, meter, before_preview
        score = page["score"]
        count = len(score["measures"])
        if before_preview and (not count or printed_restart(results[-1], page)):
            # Reject only the preview. A saved fallback or earlier active signature
            # still applies unless the new score has its own declaration.
            key, meter = before_preview
        before_preview = None
        bind_page(page, page_number, source_count)
        results.append(page)
        if len(results) < selected_count:
            adjacent = selected[len(results)] == page_number + 1
            # Selected annotations form a caller-supplied sequence. For an
            # unannotated gap only a proved predecessor can change the defaults.
            active = (outgoing(score, count, False, key, meter)
                      if adjacent or annotations is not None else configured)
            key, meter = active
            if adjacent and count:
                preview = outgoing(score, count, True, key, meter)
                if preview != active:
                    before_preview = active
                key, meter = preview
        if progress is not None:
            progress(len(results), selected_count, page_number)

    if width is None:
        from .reader import Interpreter

        prepare_page = getattr(engine, "_prepare_page", None)
        if (getattr(engine.interpret, "__func__", None) is not Interpreter.interpret
                or getattr(prepare_page, "__func__", None) is not Interpreter._prepare_page):
            width = 2048
    context = {} if instrument is None else {"instrument": instrument}

    release = {"_release_after_prediction": True} if _release_after_prediction else {}

    def recognize(image, number, page_annotations, last, **options):
        return engine.interpret(image, meter=meter, key_fifths=key, width=width,
                                page_index=number - 1, annotations=page_annotations,
                                **context, **options, **(release if last else {}))

    if source.suffix.lower() == ".pdf":
        if _rendered_raster:
            raise ValueError("Rendered page must be a raster")
        try:
            import pypdfium2 as pdfium
        except ImportError as error:
            raise ValueError("PDF input needs the pdf extra: pip install 'score-reader[pdf]'") from error
        from .pdf_annotations import page_words, tuning_header

        pdf = pdfium.PdfDocument(source_bytes)
        try:
            source_count = len(pdf)
            selected = range(1, source_count + 1) if pages is None else list(pages)
            if not selected or (pages is not None and any(
                    type(n) is not int or not 1 <= n <= source_count for n in selected)):
                raise ValueError("PDF page number out of range")
            if pages is not None and any(selected[i - 1] >= n for i, n in enumerate(selected) if i):
                raise ValueError("Choose unique PDF pages in increasing reading order")
            selected_count = len(selected)
            check_annotations(selected_count)
            # Read tuning with the first render unless page one was omitted.
            header = None
            if annotations is None and selected[0] != 1:
                first = pdf[0]
                try:
                    header = tuning_header(first)
                finally:
                    first.close()

            from .reader import Interpreter
            from ._pdf_detail import render_detail

            # PDFium is not thread safe. The decoder may request detail after the
            # preview page has closed, while the next page is being prepared.
            pdf_lock = RLock()

            def detail(number, fallback, shape):
                with pdf_lock:
                    page = pdf[number - 1]
                    try:
                        return render_detail(page, fallback, shape)
                    finally:
                        page.close()

            def render(number, index, consume):
                nonlocal header
                # Keep the bitmap alive for PIL, but let an earlier decoder request
                # PDF detail while this page is doing OCR and inference.
                resources = ExitStack()
                try:
                    with pdf_lock:
                        page = pdf[number - 1]
                        resources.callback(page.close)
                        page_width, page_height = page.get_size()
                        if not (math.isfinite(page_width) and math.isfinite(page_height)
                                and page_width > 0 and page_height > 0):
                            raise ValueError("Invalid PDF page dimensions")
                        analysis_width = 2048 if width is None else width
                        if not 64 <= analysis_width <= 4096:
                            raise ValueError("Analysis width must be 64..4096")
                        aspect = page_height / page_width
                        if analysis_width * max(1, round(analysis_width * aspect)) > 20_000_000:
                            raise ValueError("Analysis image exceeds 20 million pixels")
                        # Keep the normal 2400-pixel preview while bounding its
                        # allocation for unusually tall pages requested at low widths.
                        preview_width = min(2400, math.sqrt(28_000_000 / aspect))
                        native_preview = (
                            getattr(engine.interpret, "__func__", None) is Interpreter.interpret
                            and getattr(engine._prepare_page, "__func__", None) is Interpreter._prepare_page
                        )
                        # Pillow maps PDFium's RGBX buffer directly. Keep the standard
                        # RGB image for external consumers and convert to L ourselves
                        # so colored scans retain Pillow's luminance and rounding.
                        render_options = {"prefer_bgrx": True, "rev_byteorder": True} if native_preview else {}
                        bitmap = page.render(scale=preview_width / page_width, **render_options)
                        resources.callback(bitmap.close)
                        image = resources.enter_context(bitmap.to_pil())
                        if annotations is None:
                            native_words, literal, header = page_words(page, header)
                            supplied = {"tabWords": native_words} if native_words or literal else None
                            if literal:
                                supplied["_nativeDirections"] = literal
                        else:
                            # Omitted pages must not inherit the selected page's annotations.
                            supplied = {} if index is None else annotations[index]
                    options = {}
                    if native_preview:
                        options["_pdf_detail"] = partial(detail, number)
                        # The preview, retained crop and review scales all use the
                        # same luminance. Release PDFium's color buffer before OCR.
                        if image.mode in ("RGB", "RGBX") and "transparency" not in image.info:
                            with image.convert("L") as gray:
                                with pdf_lock:
                                    resources.close()
                                # PDFium can use Python-owned storage, which stays
                                # live while either the image or bitmap references it.
                                del image, bitmap
                                return consume(gray, supplied, **options)
                    return consume(image, supplied, **options)
                finally:
                    with pdf_lock:
                        resources.close()

            native = getattr(engine.interpret, "__func__", None) is Interpreter.interpret
            can_read_context = (native and (allow_key or allow_meter)
                                and getattr(engine, '_inprocess_decoder', None) is None)

            def omitted_predecessor(index, number):
                return (can_read_context and number > 1
                        and (index == 0 or (annotations is None and selected[index - 1] != number - 1)))

            if native and (selected_count > 1 or omitted_predecessor(0, selected[0])):
                engine._validate_decode_context(meter, key, selected[0] - 1, instrument)

                def prepare(number, index):
                    options = release if index == selected_count - 1 else {}
                    if (index < selected_count - 1
                            and getattr(engine._prepare_page, "__func__", None) is Interpreter._prepare_page):
                        options = {"_document_has_later_pages": True}
                    return render(number, index,
                                  lambda image, supplied, **extra: engine._prepare_page(
                                      image, width, supplied, **options, **extra))

                from .inherited_meter import AdjacentMeterContext, decoder_reports_adjacent_meter
                meter_context = (AdjacentMeterContext(source_sha, source_count, (p - 1 for p in selected))
                                 if not _rendered_raster and annotations is None
                                 and getattr(engine._decode_page, "__func__", None) is Interpreter._decode_page
                                 and decoder_reports_adjacent_meter(getattr(engine, "jar", None))
                                 else None)
                document_options = {} if meter_context is None else {"meter_context": meter_context}

                def isolated_retry(arguments, pixels):
                    from .runtime import java_executable, run_page_decoder
                    run = run_page_decoder(java_executable(), engine.jar, pixels, arguments)
                    if run.returncode:
                        raise RuntimeError("Decoder failed: " + run.stderr.strip())

                delayed = None

                def revisit(prepared, index, page, context):
                    active_key, active_meter = context
                    try:
                        retry = engine._decode_page(prepared, active_meter, active_key, index, instrument,
                                                    run_decoder=isolated_retry)
                        if page is results[-1]:
                            bind_page(retry, index + 1, source_count)
                    except (OSError, ValueError, RuntimeError, subprocess.TimeoutExpired):
                        return None
                    return retry if _same_replay_source(page, retry) else None

                def confirm_restart(prepared, index, page, prior, active):
                    nonlocal key, meter
                    middle = results[-1]
                    count = len(middle["score"]["measures"])
                    # Exact one-page suffix of ScorePageTimeline.arrangementRestartBoundary.
                    if (not page["score"]["measures"]
                            or page["score"].get("firstMeasureNumber") != count + 1):
                        return page
                    corrected = revisit(prior, index - 1, middle, active)
                    if corrected is None:
                        return page
                    next_context = outgoing(corrected["score"], count, True, *active)
                    if next_context != (key, meter):
                        current = revisit(prepared, index, page, next_context)
                        if current is None:
                            return page
                        page = current
                    results[-1] = corrected
                    key, meter = next_context
                    return page

                def decode_ordered(prepared, index):
                    nonlocal delayed
                    page = decode(prepared, meter, key, index, instrument, **document_options)
                    if delayed is not None:
                        previous, delayed = delayed, None
                        return confirm_restart(prepared, index, page, *previous)
                    if (not before_preview or not page["score"]["measures"]
                            or getattr(engine, "_inprocess_decoder", None) is not None
                            or getattr(engine._decode_page, "__func__", None) is not Interpreter._decode_page):
                        return page
                    # A printed reset is first visible after decoding. Reuse the
                    # existing raster and labels only for unresolved opening hints.
                    active_key, active_meter = before_preview
                    score = page["score"]
                    if ((active_key == key or any(c["measureIndex"] == 0 for c in score.get("keyChanges", ())))
                            and (active_meter == meter or any(c["measureIndex"] == 0
                                                             for c in score.get("meterChanges", ())))):
                        return page
                    if not printed_restart(results[-1], page):
                        count = len(score["measures"])
                        if (not score.get("firstMeasureNumber")
                                and results[-1]["score"].get("firstMeasureNumber", 0) > count + 1
                                and len(results) + 1 < selected_count
                                and selected[len(results) + 1] == index + 2
                                and not any(row["measureIndex"] == count
                                            for field in ("keyChanges", "meterChanges")
                                            for row in score.get(field, ()))):
                            delayed = prepared, before_preview
                        return page
                    # The first decode has already recorded this source's meter.
                    # A reset cannot import a preceding page's optical proof.
                    try:
                        retry = engine._decode_page(prepared, active_meter, active_key, index, instrument,
                                                    run_decoder=isolated_retry)
                    except (OSError, RuntimeError, subprocess.TimeoutExpired):
                        return page
                    second = retry["score"]
                    if any(second.get(k) != score.get(k) for k in (
                            "firstMeasureNumber", "measures", "keyChanges", "meterChanges")):
                        return page
                    identity = ("measureIndex", "positionInMeasure", "staffIndex", "staffCount",
                                "staffStep", "writtenAccidental")
                    if (len(second["notes"]) != len(score["notes"])
                            or any(a.get(k) != b.get(k) for a, b in zip(score["notes"], second["notes"])
                                   for k in identity)):
                        return page
                    return retry

                def decode_with_predecessor(prepared, index, number):
                    nonlocal key, meter, initial_key
                    # A single selection has no later request to disrupt if an omitted
                    # page fails. Reuse its document JVM for the neutral backwards walk.
                    warm = selected_count == 1 and isinstance(decode, partial)
                    try:
                        page = decode(prepared, meter, key, number - 1, instrument)
                    except _DecoderPipeError:
                        if selected_count != 1:
                            raise
                        warm = False
                        page = engine._decode_page(prepared, meter, key, number - 1, instrument,
                                                   run_decoder=isolated_retry)
                    score = page['score']
                    wants_key = allow_key and not any(mark['measureIndex'] == 0 for mark in score.get('keyChanges', ()))
                    wants_meter = allow_meter and not any(mark['measureIndex'] == 0 for mark in score.get('meterChanges', ()))
                    if (not score['measures'] or score.get('firstMeasureNumber') == 1
                            or not (wants_key or wants_meter)):
                        return page
                    inherited_key, inherited_meter = key, meter
                    key_source = meter_source = None
                    following = page
                    cache = _predecessor_cache(engine, source_sha, width, instrument)
                    for earlier_number in range(number - 1, 0, -1):
                        if cache is not None and earlier_number in cache:
                            previous = json.loads(zlib.decompress(cache[earlier_number]))
                        else:
                            try:
                                prior = render(earlier_number, None, lambda image, supplied, **extra:
                                               engine._prepare_page(image, width, supplied, **extra))
                                if warm:
                                    previous = decode(prior, _DEFAULT_METER, 0, earlier_number - 1, instrument)
                                else:
                                    previous = engine._decode_page(prior, _DEFAULT_METER, 0, earlier_number - 1,
                                                                   instrument, run_decoder=isolated_retry)
                                del prior
                                bind_page(previous, earlier_number, source_count)
                            except (OSError, RuntimeError, ValueError, subprocess.TimeoutExpired):
                                break
                            if cache is not None:
                                _save_predecessor(cache, earlier_number, previous)
                        evidence = omitted_page_evidence(previous, following)
                        if evidence is None:
                            break
                        source_key, source_meter = evidence
                        if wants_key and source_key is not None:
                            key_source = inherited_declaration(previous, 'key', source_key)
                            if key_source:
                                inherited_key = source_key
                            wants_key = False
                        if wants_meter and source_meter is not None:
                            meter_source = inherited_declaration(previous, 'meter', source_meter)
                            if meter_source:
                                inherited_meter = source_meter
                            wants_meter = False
                        # A disputed declaration is a barrier for its own axis.
                        # Never reach through it to an older, unrelated signature.
                        count = len(previous['score']['measures'])
                        if wants_key and any(0 <= c['measureIndex'] < count for c in previous['score'].get('keyChanges', ())):
                            wants_key = False
                        if wants_meter and any(0 <= c['measureIndex'] < count for c in previous['score'].get('meterChanges', ())):
                            wants_meter = False
                        if not (wants_key or wants_meter):
                            break
                        following = previous
                    if not (key_source or meter_source):
                        return page
                    candidate = page
                    if (inherited_key, inherited_meter) != (key, meter):
                        try:
                            candidate = engine._decode_page(prepared, inherited_meter, inherited_key,
                                                            number - 1, instrument, run_decoder=isolated_retry)
                        except (OSError, RuntimeError, ValueError, subprocess.TimeoutExpired):
                            return page
                        if not _same_signature_owners(page, candidate):
                            return page
                    # An explicit common time or cancellation can match the default.
                    # Record its origin without re-decoding or printing a new mark.
                    context_source = dict(documentSha256=source_sha, predecessor=number - 1)
                    if key_source:
                        context_source.update(key_source, keyFifths=inherited_key)
                    if meter_source:
                        context_source.update(meter_source, meter=list(inherited_meter))
                    candidate['openingSignatureContext'] = context_source
                    key, meter = inherited_key, inherited_meter
                    if index == 0:
                        initial_key = key
                        initial_meter[:] = meter
                    return candidate

                prepared = prepare(selected[0], 0)
                with _document_page_decoder(engine) as decode, ThreadPoolExecutor(
                        max_workers=1, thread_name_prefix="score-decoder") as worker:
                    for index, number in enumerate(selected):
                        engine._validate_decode_context(meter, key, number - 1, instrument)
                        if omitted_predecessor(index, number):
                            # The omitted page and the selected page share the two-raster budget.
                            page = worker.submit(decode_with_predecessor, prepared, index, number).result()
                            accept(page, number, source_count, selected_count)
                            if index + 1 < selected_count:
                                prepared = prepare(selected[index + 1], index + 1)
                            continue
                        if delayed is not None:
                            # Do not allocate a third raster while the previous one can still be used.
                            page = worker.submit(decode_ordered, prepared, number - 1).result()
                            accept(page, number, source_count, selected_count)
                            if index + 1 < selected_count:
                                prepared = prepare(selected[index + 1], index + 1)
                            continue
                        pending = worker.submit(decode_ordered, prepared, number - 1)
                        try:
                            if index + 1 < selected_count:
                                prepared = prepare(selected[index + 1], index + 1)
                        except Exception:
                            # Surface the current page's outcome before the next page's failure.
                            accept(pending.result(), number, source_count, selected_count)
                            raise
                        accept(pending.result(), number, source_count, selected_count)
            else:
                for index, number in enumerate(selected):
                    page = render(number, index, lambda image, supplied, **extra: recognize(
                        image, number, supplied, index == selected_count - 1, **extra))
                    accept(page, number, source_count, selected_count)
        finally:
            pdf.close()
    else:
        if pages is not None:
            raise ValueError("--pages is for PDF input")
        check_annotations(1)
        with Image.open(io.BytesIO(source_bytes)) as image:
            page = recognize(image, 1, annotations[0] if annotations is not None else None, True)
            accept(page, 1, 1, 1)

    # A numeric decode default is not a declaration. Preserve this distinction
    # even when a user chose the same values or a bound predecessor supplied them.
    defaults = [name for name, implicit in (("key", allow_key), ("meter", allow_meter)) if implicit]
    return retain_staff_layout(resolve_boundary_ties({
        "schemaVersion": 1,
        "inputName": source.name,
        "initialBpm": bpm,
        "initialMeter": initial_meter,
        "implicitSignatureDefaults": defaults,
        "initialKeyFifths": initial_key,
        "pages": resolve_document_clefs(results, initial_key),
    }))
