# Optional V11 printed raster reader

Use Python 3.10 or 3.11 with the print extra installed. Build the normal desktop Java core first. The build copies models/printed-score-v11.onnx into package data. Reader11 verifies the SHA-256 digest before starting a single session for segmentation and shading. The original Interpreter remains available.

~~~python
from pathlib import Path
from sheet_music_recognition.v11print import Reader11, emit

reader = Reader11()
with reader.reuse_decoder():
    doc = reader.read(Path("input.png"), Path("result.musicxml"))
~~~

Use a fresh destination for each read. Retain the complete document to preserve written and sounding placements. Use emit(doc, path) for a later MusicXML export. PNG and JPEG printed pages are the tested input domain. Recognition can miss marks and alter timing. Review results before use. Handwriting and general PDF support are outside this adapter's tested scope.

The caller may construct Reader11(backend, decoder=run_page) with the pinned model identity and an in-process Java bridge. The backend supplies segment and shading as documented on recognize.Reader. A session may be reused by separate crop and review workers. Use one Reader11 per concurrent top-level read. Keep the session alive for all workers. The callback receives an ordered list of Java decoder options and pixel count. It must finish before returning, write the decoder response JSON to options[1], and handle source, crop, review and alternate meter requests, including any requested binary files. Pass document and page identities through intact. The callback replaces page decoding only. It supplies neither a Python runtime nor platform-specific model packaging or export support.

The desktop reference used OpenCV 4.10.0 with one thread and ONNX Runtime 1.23.2 CPU extended optimization. OpenCV thread configuration belongs to the host process. The runtime does not change that process-wide setting. Protected training and test material must remain outside distribution packages.
