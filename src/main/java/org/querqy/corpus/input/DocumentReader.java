/*
 * SPDX-License-Identifier: Apache-2.0
 *
 * Copyright 2026 Querqy Corpus Tool developers
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.querqy.corpus.input;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;

/**
 * Reads documents (CSV/TSV rows or JSON objects) from a file. Each document yields the text
 * values of the selected fields.
 */
public interface DocumentReader {

    enum Format { CSV, TSV, JSON }

    /**
     * The fields that can be selected: the header columns of a CSV/TSV file, or the field paths
     * (nested objects as {@code a.b}) found in the first records of a JSON file.
     */
    List<String> availableFields() throws IOException;

    /**
     * Reads all documents. For each document the non-empty text values of the given fields are
     * passed to the sink (an empty list for a document without any text).
     *
     * @return for each field, the number of non-empty values found in the whole file
     * @throws IllegalArgumentException if the file cannot provide a requested field (CSV/TSV header)
     */
    Map<String, Long> read(List<String> fields, Consumer<List<String>> sink) throws IOException;

    /** Detects the format from the file name, ignoring a trailing {@code .gz}. */
    static Format detectFormat(final Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".gz")) {
            name = name.substring(0, name.length() - 3);
        }
        if (name.endsWith(".csv")) return Format.CSV;
        if (name.endsWith(".tsv") || name.endsWith(".tab")) return Format.TSV;
        if (name.endsWith(".json") || name.endsWith(".jsonl") || name.endsWith(".ndjson")) return Format.JSON;
        throw new IllegalArgumentException("Cannot determine the format of '" + file
                + "' from its extension (expected .csv, .tsv, .json, .jsonl or .ndjson, optionally followed by .gz); use --format");
    }

    /**
     * Opens a reader for the file.
     *
     * @param delimiter delimiter override for CSV/TSV; null for the format's default (',' / TAB)
     */
    static DocumentReader open(final Path file, final Format format, final Character delimiter) {
        return switch (format) {
            case CSV -> new DelimitedReader(file, delimiter == null ? ',' : delimiter, true);
            case TSV -> new DelimitedReader(file, delimiter == null ? '\t' : delimiter, false);
            case JSON -> new JsonReader(file);
        };
    }

    /** Opens the file for reading, decompressing {@code .gz} files transparently. */
    static InputStream openStream(final Path file) throws IOException {
        InputStream in = new BufferedInputStream(Files.newInputStream(file), 1 << 16);
        if (file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".gz")) {
            in = new BufferedInputStream(new GZIPInputStream(in, 1 << 16), 1 << 16);
        }
        return in;
    }
}
