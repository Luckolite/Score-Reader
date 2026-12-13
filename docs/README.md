# Developer docs

- [Install and convert a score](../README.md#install--use)
- [Use the Python or Java API](integration.md)
- [See real-score accuracy and timings](../benchmarks/corpus/BASELINE.md)
- [See full-page piano accuracy and timings](../benchmarks/complex/README.md)
- [Evaluate real scores and compare engines](../benchmarks/corpus/README.md)
- [Run the four-page synthetic smoke test](../benchmarks/heldout/README.md)
- [Report a bug or run the tests](../CONTRIBUTING.md)
- [Use or redistribute the code and weights](licensing.md)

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
