// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;

/** File transport shared by the standalone decoded-score export commands. */
final class ExportBridgeFiles {
    private static final long MAX_REQUEST_BYTES = 64L * 1024 * 1024;

    private ExportBridgeFiles() {}

    static DataInputStream openRequest(String[] args, String usage, String requestName)
            throws IOException {
        if (args.length != 2) throw new IllegalArgumentException(usage);
        var path = Paths.get(args[0]);
        if (Files.size(path) > MAX_REQUEST_BYTES) throw new IOException(requestName + " request too large");
        return new DataInputStream(new BufferedInputStream(Files.newInputStream(path)));
    }

    static void writeResult(String output, Object result) throws Exception {
        Files.writeString(Paths.get(output), Main.json(result) + "\n");
    }
}
