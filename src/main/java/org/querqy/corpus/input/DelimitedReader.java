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

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * CSV / TSV reader. The first row must be a header row. CSV honours double-quoted values
 * (with embedded delimiters and line breaks); TSV does not treat quotes specially, because
 * unbalanced quote characters (for example an inch sign in a product title) are common in TSV
 * files and must not swallow following rows. Backslash escapes are not interpreted.
 */
final class DelimitedReader implements DocumentReader {

    private final Path file;
    private final CSVFormat format;

    DelimitedReader(final Path file, final char delimiter, final boolean quoted) {
        this.file = file;
        final CSVFormat.Builder builder = CSVFormat.DEFAULT.builder()
                .setDelimiter(delimiter)
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .setAllowMissingColumnNames(true);
        if (!quoted) {
            builder.setQuote(null);
        }
        this.format = builder.get();
    }

    @Override
    public List<String> availableFields() throws IOException {
        try (BufferedReader reader = openReader(); CSVParser parser = format.parse(reader)) {
            return new ArrayList<>(parser.getHeaderNames());
        }
    }

    @Override
    public Map<String, Long> read(final List<String> fields, final Consumer<List<String>> sink) throws IOException {
        final Map<String, Long> counts = new LinkedHashMap<>();
        fields.forEach(f -> counts.put(f, 0L));

        try (BufferedReader reader = openReader(); CSVParser parser = format.parse(reader)) {
            final List<String> header = parser.getHeaderNames();
            final List<String> missing = fields.stream().filter(f -> !header.contains(f)).toList();
            if (!missing.isEmpty()) {
                throw new IllegalArgumentException("Field(s) not found in the header of " + file + ": "
                        + String.join(", ", missing) + ". Available fields: " + String.join(", ", header));
            }

            for (final CSVRecord record : parser) {
                final List<String> texts = new ArrayList<>(fields.size());
                for (final String field : fields) {
                    if (!record.isSet(field)) continue; // short row
                    final String value = record.get(field);
                    if (value != null && !value.isBlank()) {
                        texts.add(value);
                        counts.merge(field, 1L, Long::sum);
                    }
                }
                sink.accept(texts);
            }
        } catch (final UncheckedIOException e) {
            throw e.getCause();
        } catch (final IllegalStateException e) {
            throw new IOException("Malformed input in " + file + ": " + e.getMessage(), e);
        }
        return counts;
    }

    private BufferedReader openReader() throws IOException {
        final BufferedReader reader = new BufferedReader(
                new InputStreamReader(DocumentReader.openStream(file), StandardCharsets.UTF_8), 1 << 16);
        reader.mark(1);
        if (reader.read() != 0xFEFF) { // skip an optional UTF-8 byte order mark
            reader.reset();
        }
        return reader;
    }
}
