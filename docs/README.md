# Score Reader · From print to playback

Turn a photo or scanned PDF of printed music into editable notation or audio.

[Try the bundled scale](#try-the-bundled-scale) · [Read your music](#read-your-music) · [Choose an export](#choose-an-export) · [Build a command](#build-your-own-command) · [Troubleshooting](#troubleshooting) · [Python and Java](integration.md) · [Reference](#reference)

<a id="try-the-demo"></a>

## Try the bundled scale

The sample comes with Score Reader. You should hear eight rising notes from G4 to G5.

| Printed music | Recognized notes, engraved from MusicXML |
| :---: | :---: |
| ![Two bars of quarter notes ascending from G4 to G5](../examples/scale.png) | ![Eight recognized notes in two measures](../examples/review/scale-rendered.png) |

[Listen to the scale](https://raw.githubusercontent.com/Luckolite/Score-Reader/main/examples/review/scale.mp3) · [See the notes in JSON](../examples/review/scale.json) · [Open the MusicXML](../examples/review/scale.musicxml)

**1. Install Score Reader.** Use Python 3.10 or 3.11 and Java 17+. Put Java on your `PATH` or set `JAVA_HOME`. Open a terminal in a folder where you can save files.

```sh
python -m pip install "score-reader[pdf,audio]"
```

**2. Read the scale.** This runs locally and writes three files in the current folder.

```sh
score-reader --demo -o demo.json --musicxml demo.musicxml --midi demo.mid
```

**3. Check the result.** Look for `1 page(s), 8 detected notes`. Open `demo.musicxml` in a notation editor or play `demo.mid`. Each note lasts one beat.

| | Bar 1 | Bar 2 |
| --- | --- | --- |
| Pitch | G4 → A4 → B4 → C5 | D5 → E5 → F5 → G5 |
| MIDI number | 67 · 69 · 71 · 72 | 74 · 76 · 77 · 79 |
| Start beat | 0 · 1 · 2 · 3 | 4 · 5 · 6 · 7 |

<details>
<summary>Find the first note in the data</summary>

Open `demo.json` and look at the first event in the first page, `pages[0].events[0]`.
The fields below describe the opening G4. Both measure and beat counts start at zero.

```json
{
  "measureIndex": 0,
  "midi": 67,
  "startBeat": 0.0,
  "durationBeats": 1.0
}
```

[Inspect notes on the original page](../examples/review/) · [Read the JSON field guide](integration.md#json-output)

</details>

## Read your music

Replace the quoted filenames with your own paths. Use different output names for each run you want to keep.

**Edit an image of a score** in a notation editor.

```sh
score-reader "My score.png" -o notes.json --musicxml edit.musicxml
```

**Hear the first page of a scan** and compare the opening measure with the print. Check pitches, rests and rhythm before processing the rest.

```sh
score-reader "My scan.pdf" --pages 1 -o preview.json --mp3 preview.mp3
```

**Convert a whole PDF** to notation and playback files in one run.

```sh
score-reader "My scan.pdf" -o full.json --musicxml full.musicxml --midi full.mid
```

To select pages, add `--pages 1,3`. To set the starting tempo to 90 quarter notes per minute, add `--bpm 90`.

## Choose an export

| I want to… | Choose | What to expect |
| --- | --- | --- |
| Edit the notes | `--musicxml edit.musicxml` | Concert-pitch notation. Original spacing and tab positions are lost. |
| Change instruments in a sequencer | `--midi play.mid` | Note events for playback. Your player supplies the sounds. |
| Listen on any audio player | `--mp3 listen.mp3` | Synthesized preview. Install the `audio` extra. |
| Inspect a recognition error | `-o notes.json` | Pitches, timing and page coordinates for the [visual reviewer](../examples/review/). |
| Print a new score | [Engraved PDF](../README.md#optional-engraved-pdf-preview) | New page layout. Uses bundled Score-Engraver offline and checks for newer releases online. |

Keep the JSON to [export again without repeating recognition](integration.md#export-saved-json).

### Build your own command

Start with the input you want. Each command saves JSON on its own.

| Input | Starting command |
| --- | --- |
| Bundled scale | `score-reader --demo -o demo.json` |
| Image | `score-reader "score.png" -o notes.json` |
| First PDF page | `score-reader "scan.pdf" --pages 1 -o notes.json` |
| Whole PDF | `score-reader "scan.pdf" -o notes.json` |

Append any combination of the MusicXML, MIDI and MP3 options above.
For example, to edit the first page and hear it without running recognition twice, use

```sh
score-reader "scan.pdf" --pages 1 -o notes.json --musicxml edit.musicxml --mp3 listen.mp3
```

<details>
<summary>Which Python package do I need?</summary>

The [demo installation](#try-the-bundled-scale) covers every combination. For a smaller install, choose the row that matches your input and output.

| | Without MP3 | With MP3 |
| --- | --- | --- |
| Image or demo | `score-reader` | `score-reader[audio]` |
| Scanned PDF | `score-reader[pdf]` | `score-reader[pdf,audio]` |

For example, to read PDFs and export MusicXML or MIDI, run

```sh
python -m pip install "score-reader[pdf]"
```

</details>

## Troubleshooting

| Symptom | Try this |
| --- | --- |
| The terminal can't find `score-reader` | Run `python -m score_reader.cli --help` with the Python you used to install it. You can use that prefix for any command here. |
| Java fails to start | Check `java -version`. Point `JAVA_HOME` at a Java 17+ installation and reopen your terminal. |
| Images work but PDFs or MP3s fail | Run `python -m pip install "score-reader[pdf,audio]"`. The `pdf` extra reads scanned PDFs. Score Reader includes [Score-Engraver for PDF output](../README.md#optional-engraved-pdf-preview). |
| A PDF page selection fails | Use increasing page numbers starting at 1, with no duplicates. For example, `--pages 1,3` skips page 2. Omit `--pages` to read the whole PDF. |
| Notes sound wrong | Compare pitches and durations with the print in the [reviewer](../examples/review/). Check [playback markings](notation/expressive-performance.md) and [tab rhythm](notation/guitar-tabs.md) before [reporting a bug](../CONTRIBUTING.md). |

## Evaluate or integrate

- **Accuracy and speed** · [Real scores](../benchmarks/corpus/BASELINE.md) · [Full-page piano](../benchmarks/complex/README.md) · [Compare engines](../benchmarks/corpus/README.md) · [Synthetic smoke test](../benchmarks/heldout/README.md)
- **Build an app** · [Python](integration.md#python) · [Java](integration.md#java) · [JSON fields](integration.md#json-output) · [Licensing](licensing.md)

## Reference

- **Recognition and export:** [Model card and limitations](../models/MODEL_CARD.md), [guitar tab](notation/guitar-tabs.md), [tab effects](notation/tab-gestures.md), [tab ties](notation/tab-ties.md), [playback](notation/expressive-performance.md), [expression records](notation/expressive-events.md), and [unpitched notes](notation/unpitched-events.md).
- **Runtimes:** [Java decoder internals](runtime/decoder-reference.md), [local decoder service](runtime/native-decoder.md), [Java OCR](runtime/portable-ocr.md), [ONNX segmentation](runtime/portable-segmentation.md), and [Android adapters](../android-adapters/README.md).
- **Training and sources:** [Training guide](../training/README.md), [evaluation data](../models/evaluation.json), [source provenance](source-provenance.md), and [third-party notices](../THIRD_PARTY_NOTICES.md).
- **Topic indexes** · [Notation and playback](notation/README.md) · [Recognition notes](recognition/README.md) · [Decoder and runtime](runtime/README.md) · [Integration history](history/README.md) · [Beam test sources](source-beam-tests/README.md)

<details>
<summary>For contributors · source map and repository layout</summary>

### Retain pedal notation from an aligned MusicXML part

When the original part and decoded page use the same measures and staves, import the
printed pedal marks once before calling `write_musicxml`. Use the original part for
that page only. Resolve any overlapping pedal detections before combining sources.

```python
from sheet_music_recognition.printed_pedal_direction import from_musicxml

marks = from_musicxml(part, page["measureBeats"], page_index=0, staff_count=2)
page["score"].setdefault("expressiveEvents", []).extend(marks)
```

Here `part` is a parsed MusicXML part element. Java callers can use
`PrintedPedalDirection.fromPart(part, measureBeats, pageIndex, staffCount)`.
The reader tracks divisions, chords, grace notes, backups, forwards and offsets.
It retains numbered damper and sostenuto signs, abbreviations, changes, continuations,
interruptions and resumptions. A line interruption has no effect on preview sustain.
On scanned pages, the optical detector reads change notches, interrupted lines and same-page continuations when the endpoints align with musical columns. It accepts printed P, S and Sost. signs with a rail or release star. An isolated letter or a path with a missing anchor produces no new direction. These directions affect notation only.

## Source map

The Python CLI opens an image or PDF and sends page pixels and model labels to
the Java decoder. The decoder returns score data, which the export modules use
to write MusicXML, MIDI, audio, or an engraved PDF.

| To work on | Start here |
| --- | --- |
| CLI options and supported file types | [CLI](../src/sheet_music_recognition/cli.py), [public Python package](../src/score_reader/) |
| PDF pages, model inference, and decoder orchestration | [Document reader](../src/sheet_music_recognition/document.py), [page reader](../src/sheet_music_recognition/reader.py), [inference engine selection](../src/sheet_music_recognition/_inference_runtime.py), [Java decoder launch](../src/sheet_music_recognition/runtime.py) |
| Note recognition and score assembly | [Java entry point](../java/src/main/java/io/github/luckolite/interpreter/SheetInterpreter.java), [score interpreter](../java/src/main/java/io/github/luckolite/interpreter/OmrScoreInterpreter.java), [recognition stages](runtime/decoder-reference.md#recognition-stages) |
| Retained score data and host integration | [Guide writer](../src/sheet_music_recognition/guide_writer.py), [score schema](schema/score-v1.json), [Android adapters](../android-adapters/), [optional runtimes](../optional/) |
| MusicXML and notation | [Export planning](../src/sheet_music_recognition/musicxml.py), [XML element writers](../src/sheet_music_recognition/_musicxml_elements.py), [voice evidence](../src/sheet_music_recognition/_musicxml_voice_evidence.py), [notation and durations](../src/sheet_music_recognition/musicxml_notation.py) |
| Playback, repeats, and rendering | [Navigation](../src/sheet_music_recognition/navigation.py), [expression timing](../src/sheet_music_recognition/performance.py), [MIDI](../src/sheet_music_recognition/midi.py), [audio](../src/sheet_music_recognition/audio.py), [engraved PDF](../src/sheet_music_recognition/sheet_pdf.py) |
| Tests, fixtures, and packaging | [Python tests](../tests/), [Java tests](../java/src/test/), [benchmark corpora](../benchmarks/), [shared benchmark scorer](../benchmarks/scoring.py), [build and fixture scripts](../scripts/), [CI](../.github/workflows/) |

## Repository layout

Score Reader builds one universal Python wheel from the same source tree on all
supported platforms. Platform-specific acceleration belongs in installed
inference dependencies or host adapters. Windows uses the same public Python
API, Java decoder, bundled model weights, and export code as the other supported
platforms. The optional Android and desktop integration experiments are outside
the wheel and are qualified separately.

| Folders | Purpose |
| --- | --- |
| [src/](../src/), [java/](../java/) | Python reader and export packages, Java decoder, and Java assets and tests |
| [android-adapters/](../android-adapters/), [optional/](../optional/) | Android host bindings and optional OCR, segmentation, and whitening runtimes |
| [integrations/](../integrations/) | [Browser engraving adapter](../integrations/browser-engraving/) and [Music Sheets patch](../integrations/music-sheets/) |
| [data/](../data/), [models/](../models/), [training/](../training/) | Licensed metadata catalogue, model weights and evaluation, and training tools |
| [tests/](../tests/), [benchmarks/](../benchmarks/), [examples/](../examples/) | Python regression tests, benchmark suites, and runnable demo inputs |
| [scripts/](../scripts/), [.github/](../.github/) | Universal package build and verification, fixture tools, and CI workflows |
| [docs/](./) | Developer reference, integration guides, and source provenance |

The local \`build/\` and \`dist/\` directories contain generated outputs and are
ignored by Git.

</details>
