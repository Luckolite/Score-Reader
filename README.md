# Score Reader — Optical Music Recognition

Convert sheet-music images and scanned PDFs to **MusicXML, MIDI, JSON, MP3 and engraved PDF**
with offline optical music recognition (OMR). Score Reader includes downloadable
model weights, a Java decoder and a Python API and command-line tool, available
as **`score-reader`** (PyPI package and command) and **`score_reader`** (Python import).

[![Build and test](https://github.com/Luckolite/Score-Reader/actions/workflows/ci.yml/badge.svg)](https://github.com/Luckolite/Score-Reader/actions/workflows/ci.yml)
[![License: Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-blue)](https://github.com/Luckolite/Score-Reader/blob/main/LICENSE)

[Quick start](#install--use) · [Review demo](https://github.com/Luckolite/Score-Reader/tree/main/examples/review) · [Benchmarks](#benchmarks) · [Score Reader guide](https://github.com/Luckolite/Score-Reader/blob/main/docs/README.md) · [Python / Java API](https://github.com/Luckolite/Score-Reader/blob/main/docs/integration.md) · [Downloads](https://github.com/Luckolite/Score-Reader/releases)

**Code and weights are Apache-2.0 licensed, including commercial and closed-source use.**
You don't need to publish your own code. [License and notice requirements](https://github.com/Luckolite/Score-Reader/blob/main/docs/licensing.md).

## What it supports

**Printed scores** &nbsp; → &nbsp; **MIDI · MP3 · MusicXML · JSON**

<details>
<summary>🎹 &nbsp; Piano, violin &amp; ensembles</summary>

- **Parts and staves** — Read a piano grand staff, a solo violin line or an ensemble score. Each staff can have its own barlines, even when measures start and end at different points across parts.
- **Pitch and rhythm** — Read notes, chords, rests and grace notes in the context of the clef, key signature and printed accidentals. Track changes in key, meter and tempo as the piece progresses.
- **Phrasing and dynamics** — A tie extends a note across written durations. A [slur](docs/recognition/markings/printed-slur-recognition.md) groups separately played notes into a phrase. Score Reader keeps these distinct and can also recognize dynamic markings.
- **Repeats and endings** — Recognize repeat signs and alternate endings, such as a first ending that leads back to the repeat and a second ending that continues the piece.

</details>

<details>
<summary>🎸 &nbsp; 6- &amp; 7-string guitar tabs</summary>

- **Strings and tuning** — Read six- and seven-string tabs with tuning headers, including sharps, flats and explicit octave numbers. The string tuning and fret number together determine the pitch.
- **Rhythm** — Follow written durations, dotted rests and triplets. A chord counts as one triplet position, even when you strike several strings. A rest takes one position and a grace note takes none. Score Reader estimates missing rhythms.
- **Playing techniques** — Recognize hammer-ons, pull-offs, slides, vibrato, bends and releases. In `5h7~`, the player hammers on from fret 5 to fret 7, then adds vibrato on fret 7.
- **Bends and strums** — A bend arrow marked `½` raises the pitch by one semitone. A `full` bend raises it by two. Marked downstrokes play from bass to treble and upstrokes reverse the order.

[Tab notation and timing](https://github.com/Luckolite/Score-Reader/blob/main/docs/notation/guitar-tabs.md) · [Guitar effects and examples](https://github.com/Luckolite/Score-Reader/blob/main/docs/notation/tab-gestures.md)

</details>

<details>
<summary>🎧 &nbsp; Playback &amp; export</summary>

**Listen with MIDI or synthesized MP3.** The preview follows recognized performance markings while the score keeps its written durations.

- **Tempo** — `rit.` and `rall.` slow the music gradually. `ritenuto` slows it immediately. `a tempo` restores the earlier tempo.
- **Holds and articulation** — A fermata extends a sounding note or a silent rest. Breath marks add a short pause, tremolos repeat attacks and `sfz` accents the start of a note.
- **Piano pedal** — Notes released inside a recognized sustain pedal bracket continue sounding until the pedal lifts.

| Format | What you can do |
| --- | --- |
| **MusicXML** | Edit the reconstructed concert-pitch score in a notation editor. The original page layout and guitar tab placement are omitted. |
| **JSON** | Match note events to the scan using pitch, start time, duration, staff and pixel coordinates. Inspect measure boundaries and recognition warnings. |
| **[Engraved PDF](#optional-engraved-pdf-preview)** | Print a newly typeset score with the optional `[sheet]` extra. LilyPond recalculates spacing and page breaks. |

[Playback rules](https://github.com/Luckolite/Score-Reader/blob/main/docs/notation/expressive-performance.md) · [Export formats](https://github.com/Luckolite/Score-Reader/blob/main/docs/integration.md) · [JSON fields](https://github.com/Luckolite/Score-Reader/blob/main/docs/integration.md#json-output)

</details>

## Install & Use

### 📱 Android Demo

Import a PDF or image, then generate a play-along track. Download on [Google Play](https://play.google.com/store/apps/details?id=com.musicsheets)

### Try the bundled scale

Use **Python 3.10 or 3.11** and **Java 17+** on your PATH (or set `JAVA_HOME`).
Run these commands in a folder where you can save files.

```sh
python -m pip install "score-reader[pdf,audio]"
score-reader --demo -o demo.json --musicxml demo.musicxml --midi demo.mid
```

Look for **1 page and 8 notes**. Open `demo.musicxml` in a notation editor
or play `demo.mid`. You should hear eight rising notes from G to G.
The same run saves the note data in `demo.json`.

| Input image | Recognized score |
| --- | --- |
| ![Original two-measure scale](https://raw.githubusercontent.com/Luckolite/Score-Reader/main/examples/scale.png) | ![Engraved MusicXML from the conversion](https://raw.githubusercontent.com/Luckolite/Score-Reader/main/examples/review/scale-rendered.png) |
[Listen to preview](https://raw.githubusercontent.com/Luckolite/Score-Reader/main/examples/review/scale.mp3) · [Inspect notes](https://github.com/Luckolite/Score-Reader/tree/main/examples/review) · [Download MusicXML](https://raw.githubusercontent.com/Luckolite/Score-Reader/main/examples/review/scale.musicxml)

### Read your own score

Replace the sample filenames with yours. Quote paths that contain spaces.

```sh
score-reader "My score.png" -o score.json --musicxml score.musicxml
score-reader "My scan.pdf" --pages 1 -o preview.json --mp3 preview.mp3
```

Remove `--pages 1` to read the whole PDF. Compare the first measure with the
print before relying on the export. Recognition can miss notes or misread rhythms.

[Walk through the demo](https://github.com/Luckolite/Score-Reader/blob/main/docs/README.md) · [Choose an export](https://github.com/Luckolite/Score-Reader/blob/main/docs/README.md#choose-an-export) · [Troubleshooting](https://github.com/Luckolite/Score-Reader/blob/main/docs/README.md#troubleshooting)

Processing runs locally. Run `score-reader --help` for all options.

| Option | What it sets |
| --- | --- |
| `-o score.json` or `--output score.json` | Where to write the recognition JSON |
| `--musicxml score.musicxml` | Export the recognized score as MusicXML |
| `--midi score.mid` | Export the recognized notes as MIDI |
| `--mp3 score.mp3` | Export a synthesized preview. The `audio` extra supplies the required FFmpeg |
| `--pages 1,3` | PDF pages to read |
| `--bpm 90` | Initial quarter-note tempo (default 120 BPM) |
| `--instrument violin` | Resolve printed open-string harmonics using standard violin tuning |

[API and output details](https://github.com/Luckolite/Score-Reader/blob/main/docs/integration.md) · [Standalone JAR and model downloads](https://github.com/Luckolite/Score-Reader/releases)

## Benchmarks

December 14, 2026. **30/30 MusicXML exports** on a shared Windows CPU. Times are medians per page.

| Suite | Pages | Exact-note F1 | Recognition | Through export |
| --- | ---: | ---: | ---: | ---: |
| All measured pages | 30 | 85% | 2m 56s | 2m 56s |
| [Historical piano, all full pages](benchmarks/corpus/BASELINE.md#latest-regression-results) | 12 | 78% | 3m 1s | 3m 1s |
| [Historical piano, light](benchmarks/corpus/BASELINE.md#latest-regression-results) | 4 | 54% | 2m 41s | 2m 41s |
| [Historical piano, medium](benchmarks/corpus/BASELINE.md#latest-regression-results) | 4 | 79% | 3m 15s | 3m 15s |
| [Historical piano, dense](benchmarks/corpus/BASELINE.md#latest-regression-results) | 4 | 91% | 3m 19s | 3m 20s |
| [Flat phone photos](benchmarks/corpus/BASELINE.md#latest-regression-results) | 6 | 97% | 3m 12s | 3m 12s |
| [Challenging phone photos](benchmarks/corpus/BASELINE.md#latest-regression-results) | 6 | 99% | 2m 34s | 2m 34s |
| [Tilted photos (subset)](benchmarks/corpus/BASELINE.md#latest-regression-results) | 2 | 100% | 2m 15s | 2m 16s |
| [Original multi-system piano](benchmarks/complex/README.md) | 2 | 100% | 1m 11s | 1m 11s |
| [Four-page smoke fixture](benchmarks/heldout/README.md) | 4 | 100% | 17s | 17s |

Mean written-notation error was 26% across all 30 pages. The [full benchmark report](benchmarks/corpus/BASELINE.md) includes scores and timings for each measured page, note counts, the pinned runtime, and reproduction instructions.

## Integration and model

Use `Interpreter` and `write_musicxml` from Python, or `SheetInterpreter.analyze()`
from Java. See [API examples and output format](https://github.com/Luckolite/Score-Reader/blob/main/docs/integration.md).
An optional [native Java decoding service](https://github.com/Luckolite/Score-Reader/blob/main/docs/runtime/native-decoder.md) supports
bounded, source-matched geometry and analysis requests from local workers.
The Python reader runs bundled-model OCR automatically on images and scanned PDFs.
The separate [shared Java OCR pipeline](https://github.com/Luckolite/Score-Reader/blob/main/docs/runtime/portable-ocr.md) and optional ONNX
binding remain available for cross-platform evaluation. The optional
[desktop ONNX segmentation adapter](https://github.com/Luckolite/Score-Reader/blob/main/docs/runtime/portable-segmentation.md) uses the pinned
v3 conversion without changing the default Python model.

The bundled v4 model comes from our own synthetic training lineage, without pretrained
weights or commercial score scans. See the [model card](https://github.com/Luckolite/Score-Reader/blob/main/models/MODEL_CARD.md), [evaluation](https://github.com/Luckolite/Score-Reader/blob/main/models/evaluation.json),
[training guide](https://github.com/Luckolite/Score-Reader/blob/main/training/README.md) and [source origins](https://github.com/Luckolite/Score-Reader/blob/main/docs/source-provenance.md).

See the [repository layout](https://github.com/Luckolite/Score-Reader/blob/main/docs/README.md#repository-layout) to find code, tests, models, and integrations.
The [contributor guide](https://github.com/Luckolite/Score-Reader/blob/main/CONTRIBUTING.md) covers source builds, tests, and bug reports.

## Optional engraved PDF Preview

The `[sheet]` extra uses bundled LilyPond to engrave an image, scanned PDF,
or existing MusicXML as a PDF. The first export runs offline after installation.
This feature is available in source builds with a matching runtime wheel.
See the [runtime wheel build instructions](packaging/lilypond/README.md).

```sh
python -m pip install --find-links wheelhouse ".[audio,pdf,sheet]"
score-reader sheet.png --sheet-pdf sheet.pdf --layout single-staff
score-reader score.musicxml --sheet-pdf score.pdf --layout guitar
```

| Layout | What it does |
| --- | --- |
| `original` (default) | Preserves the MusicXML parts, staves, and voices. LilyPond engraves new spacing and page breaks. |
| `guitar` | Engraves pitched music in standard six-string guitar tab with automatic string and fret placement. |
| `single-staff` | Combines parts with matching measure numbers and matching divisions, key, meter, and transposition changes at the same score positions. Keeps separate voices. |

Layout changes apply only to the engraved PDF. The separate `[pdf]` extra
enables scanned PDF input. Runtime wheels target Windows x86-64,
Linux x86-64 with glibc 2.28 or newer, and macOS on Intel and Apple Silicon.
LilyPond and its bundled components retain their own licenses.

