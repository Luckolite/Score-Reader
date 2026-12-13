// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0

const { createHash } = require('node:crypto');
const { mkdirSync } = require('node:fs');
const { tmpdir } = require('node:os');
const { join } = require('node:path');

function outputDirectory() {
    const directory = process.env.MUSIC_SHEETS_TEST_OUTPUT
        || join(tmpdir(), 'sheet-engraving-' + process.pid);
    mkdirSync(directory, { recursive: true });
    return directory;
}

function sha256(value) {
    return createHash('sha256').update(value).digest('hex');
}

module.exports = { outputDirectory, sha256 };
