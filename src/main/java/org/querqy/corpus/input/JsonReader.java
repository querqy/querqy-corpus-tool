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

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * JSON reader. The file is either a top-level array of objects or a sequence of objects
 * (newline-delimited JSON); both are streamed record by record. A field is a top-level key or a
 * dot path into nested objects ({@code a.b}). Arrays are flattened (also when they sit inside the
 * path), numbers and booleans are used as their text, null and missing values are skipped.
 */
final class JsonReader implements DocumentReader {

    /** How many records are inspected to list the available fields. */
    private static final int FIELD_SAMPLE_RECORDS = 1000;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Path file;

    JsonReader(final Path file) {
        this.file = file;
    }

    @Override
    public List<String> availableFields() throws IOException {
        final Set<String> paths = new LinkedHashSet<>();
        final int[] seen = {0};
        stream(record -> {
            collectPaths(record, "", paths);
            return ++seen[0] < FIELD_SAMPLE_RECORDS;
        });
        return new ArrayList<>(paths);
    }

    @Override
    public Map<String, Long> read(final List<String> fields, final Consumer<List<String>> sink) throws IOException {
        final Map<String, Long> counts = new LinkedHashMap<>();
        fields.forEach(f -> counts.put(f, 0L));

        stream(record -> {
            final List<String> texts = new ArrayList<>(fields.size());
            for (final String field : fields) {
                final int before = texts.size();
                extract(record, field, texts);
                final int found = texts.size() - before;
                if (found > 0) {
                    counts.merge(field, (long) found, Long::sum);
                }
            }
            sink.accept(texts);
            return true;
        });
        return counts;
    }

    // -------------------------------------------------------------------------

    private interface RecordHandler {
        /** @return false to stop reading */
        boolean accept(JsonNode record);
    }

    private void stream(final RecordHandler handler) throws IOException {
        try (InputStream in = DocumentReader.openStream(file);
             JsonParser parser = MAPPER.getFactory().createParser(in)) {

            JsonToken token = parser.nextToken();
            if (token == JsonToken.START_ARRAY) {
                token = parser.nextToken();
            }
            while (token != null && token != JsonToken.END_ARRAY) {
                if (token == JsonToken.START_OBJECT) {
                    final JsonNode record = MAPPER.readTree(parser);
                    if (!handler.accept(record)) return;
                } else {
                    parser.skipChildren(); // ignore anything that is not an object
                }
                token = parser.nextToken();
            }
        } catch (final com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IOException("Malformed JSON in " + file + ": " + e.getOriginalMessage(), e);
        }
    }

    /** Appends the text values found at {@code path}. */
    static void extract(final JsonNode record, final String path, final List<String> out) {
        if (record.has(path)) { // a literal key that contains dots takes precedence
            collectLeaves(record.get(path), out);
            return;
        }
        walk(record, path.split("\\."), 0, out);
    }

    private static void walk(final JsonNode node, final String[] parts, final int index, final List<String> out) {
        if (node.isArray()) {
            for (final JsonNode element : node) {
                walk(element, parts, index, out);
            }
        } else if (node.isObject()) {
            final JsonNode child = node.get(parts[index]);
            if (child == null) return;
            if (index == parts.length - 1) {
                collectLeaves(child, out);
            } else {
                walk(child, parts, index + 1, out);
            }
        }
    }

    private static void collectLeaves(final JsonNode node, final List<String> out) {
        if (node.isArray()) {
            for (final JsonNode element : node) {
                collectLeaves(element, out);
            }
        } else if (node.isValueNode() && !node.isNull()) {
            final String text = node.asText();
            if (!text.isBlank()) {
                out.add(text);
            }
        }
        // objects are not text; select a nested field with a dot path instead
    }

    private static void collectPaths(final JsonNode node, final String prefix, final Set<String> paths) {
        if (node.isObject()) {
            node.fields().forEachRemaining(entry -> {
                final String path = prefix.isEmpty() ? entry.getKey() : prefix + "." + entry.getKey();
                final JsonNode value = entry.getValue();
                if (value.isObject()) {
                    collectPaths(value, path, paths);
                } else if (value.isArray()) {
                    boolean objectsInside = false;
                    for (final JsonNode element : value) {
                        if (element.isObject()) {
                            objectsInside = true;
                            collectPaths(element, path, paths);
                        }
                    }
                    if (!objectsInside) paths.add(path);
                } else {
                    paths.add(path);
                }
            });
        }
    }
}
