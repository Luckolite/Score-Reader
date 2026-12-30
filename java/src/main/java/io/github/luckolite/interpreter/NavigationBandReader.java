// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** Optional host OCR for a single packed pair of navigation strips. */
public interface NavigationBandReader {
    /** Bounds in unscaled, half-open pixels of the supplied image. */
    record Line(String text, float left, float top, float right, float bottom, float confidence) {}

    List<Line> read(byte[] gray, int width, int height) throws Exception;
}
