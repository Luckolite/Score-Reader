# Score Reader guide

[First conversion](../README.md#try-the-bundled-scale) · [Command builder](#command-builder) · [Troubleshooting](#troubleshooting) · [Python and Java](integration.md) · [Source map](#source-map)

## What do you want to make?

| I want to… | Choose | What to expect |
| --- | --- | --- |
| Edit the notes | `--musicxml edit.musicxml` | Concert-pitch notation. Original spacing and tab positions are lost. |
| Change instruments in a sequencer | `--midi play.mid` | Note events for playback. Your player supplies the sounds. |
| Listen on any audio player | `--mp3 listen.mp3` | Synthesized preview. Install the `audio` extra. |
| Inspect a recognition error | `-o notes.json` | Pitches, timing and page coordinates for the [visual reviewer](../examples/review/). |
| Print a new score | [Engraved PDF](../README.md#optional-engraved-pdf-preview) | New page layout. Requires the separate LilyPond runtime. |

Combine exports in one run. Give each file a different name. For example,
read just the first page and compare what you see with what you hear.

```sh
score-reader "My scan.pdf" --pages 1 -o notes.json --musicxml edit.musicxml --mp3 listen.mp3
```

## Command builder

On GitHub, open **[start.html](start.html)**, choose **Download raw file**, then open the saved file in your browser.
From a checkout, open [docs/start.html](start.html) directly. Play the eight
notes from the [sample JSON](../examples/review/scale.json), choose an input
and copy a command. The guide works offline. Run the command in a terminal.

## Check your first result

![Original two measures of the bundled scale](../examples/scale.png)

The [bundled demo](../README.md#try-the-bundled-scale) starts on G4.
In `demo.json`, look at `pages[0].events[0]`. Its MIDI pitch is `67`,
its start beat is `0` and it lasts one beat. The last note is G5 (MIDI `79`).
[Inspect each note on the page](../examples/review/) or
[export again from saved JSON](integration.md#export-saved-json).

## Troubleshooting

| Symptom | Try this |
| --- | --- |
| The terminal can't find `score-reader` | Run `python -m score_reader.cli --help` with the Python you used to install it. You can use that prefix for any command here. |
| Java fails to start | Check `java -version`. Point `JAVA_HOME` at a Java 17+ installation and reopen your terminal. |
| Images work but PDFs or MP3s fail | Run `python -m pip install "score-reader[pdf,audio]"`. The `pdf` extra reads scans. [Printing a PDF](../README.md#optional-engraved-pdf-preview) needs a separate install. |
| A PDF page selection fails | Use increasing page numbers starting at 1, with no duplicates. For example, `--pages 1,3` skips page 2. |
| Notes sound wrong | Compare pitches and durations with the print in the [reviewer](../examples/review/). Check [playback markings](expressive-performance.md) and [tab rhythm](guitar-tabs.md) before [reporting a bug](../CONTRIBUTING.md). |

## Evaluate or integrate

- **Accuracy and speed** · [Real scores](../benchmarks/corpus/BASELINE.md) · [Full-page piano](../benchmarks/complex/README.md) · [Compare engines](../benchmarks/corpus/README.md) · [Synthetic smoke test](../benchmarks/heldout/README.md)
- **Build an app** · [Python](integration.md#python) · [Java](integration.md#java) · [JSON fields](integration.md#json-output) · [Licensing](licensing.md)

## Source map

The Python CLI opens an image or PDF and sends page pixels and model labels to
the Java decoder. The decoder returns score data, which the export modules use
to write MusicXML, MIDI, audio, or an engraved PDF.

| To work on | Start here |
| --- | --- |
| CLI options and supported file types | [CLI](../src/sheet_music_recognition/cli.py), [public Python package](../src/score_reader/) |
| PDF pages, model inference, and decoder orchestration | [Document reader](../src/sheet_music_recognition/document.py), [page reader](../src/sheet_music_recognition/reader.py), [runtime selection](../src/sheet_music_recognition/runtime.py) |
| Note recognition and score assembly | [Java entry point](../java/src/main/java/io/github/luckolite/interpreter/SheetInterpreter.java), [score interpreter](../java/src/main/java/io/github/luckolite/interpreter/OmrScoreInterpreter.java), [decoder internals](decoder-reference.md) |
| Retained score data and host integration | [Guide writer](../src/sheet_music_recognition/guide_writer.py), [score schema](schema/score-v1.json), [Android adapters](../android-adapters/), [optional runtimes](../optional/) |
| MusicXML and notation | [Export planning](../src/sheet_music_recognition/musicxml.py), [XML element writers](../src/sheet_music_recognition/_musicxml_elements.py), [voice evidence](../src/sheet_music_recognition/_musicxml_voice_evidence.py), [notation and durations](../src/sheet_music_recognition/musicxml_notation.py) |
| Playback, repeats, and rendering | [Navigation](../src/sheet_music_recognition/navigation.py), [expression timing](../src/sheet_music_recognition/performance.py), [MIDI](../src/sheet_music_recognition/midi.py), [audio](../src/sheet_music_recognition/audio.py), [engraved PDF](../src/sheet_music_recognition/sheet_pdf.py) |
| Tests, fixtures, and packaging | [Python tests](../tests/), [Java tests](../java/src/test/), [benchmark corpora](../benchmarks/), [shared benchmark scorer](../benchmarks/scoring.py), [build and fixture scripts](../scripts/), [CI](../.github/workflows/) |

## Repository layout

| Folders | Purpose |
| --- | --- |
| [src/](../src/), [java/](../java/) | Python reader and export packages, Java decoder, and Java assets and tests |
| [android-adapters/](../android-adapters/), [optional/](../optional/) | Android host bindings and optional OCR, segmentation, and whitening runtimes |
| [integrations/](../integrations/) | [Browser engraving adapter](../integrations/browser-engraving/) and [Music Sheets patch](../integrations/music-sheets/) |
| [data/](../data/), [models/](../models/), [training/](../training/) | Licensed metadata catalogue, model weights and evaluation, and training tools |
| [tests/](../tests/), [benchmarks/](../benchmarks/), [examples/](../examples/) | Python regression tests, benchmark suites, and runnable demo inputs |
| [scripts/](../scripts/), [packaging/](../packaging/), [.github/](../.github/) | Build and fixture tools, optional package sources, and CI workflows |
| [docs/](./) | Developer reference, integration guides, and source provenance |

The local \`build/\` and \`dist/\` directories contain generated outputs and are
ignored by Git.

## Reference

- **Recognition and export:** [Model card and limitations](../models/MODEL_CARD.md), [guitar tab](guitar-tabs.md), [tab effects](tab-gestures.md), [tab ties](tab-ties.md), [playback](expressive-performance.md), [expression records](expressive-events.md), and [unpitched notes](unpitched-events.md).
- **Runtimes:** [Java decoder internals](decoder-reference.md), [local decoder service](native-decoder.md), [Java OCR](portable-ocr.md), [ONNX segmentation](portable-segmentation.md), and [Android adapters](../android-adapters/README.md).
- **Training and sources:** [Training guide](../training/README.md), [evaluation data](../models/evaluation.json), [source provenance](source-provenance.md), and [third-party notices](../THIRD_PARTY_NOTICES.md).
