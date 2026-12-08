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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class DocumentReaderTest {

    private record Result(List<List<String>> docs, Map<String, Long> counts) {}

    private static Result read(final Path file, final String... fields) throws IOException {
        final DocumentReader reader = DocumentReader.open(file, DocumentReader.detectFormat(file), null);
        final List<List<String>> docs = new ArrayList<>();
        final Map<String, Long> counts = reader.read(List.of(fields), docs::add);
        return new Result(docs, counts);
    }

    @Test
    void detectsFormatsFromExtension() {
        assertEquals(DocumentReader.Format.CSV, DocumentReader.detectFormat(Path.of("a.CSV")));
        assertEquals(DocumentReader.Format.TSV, DocumentReader.detectFormat(Path.of("a.tsv.gz")));
        assertEquals(DocumentReader.Format.JSON, DocumentReader.detectFormat(Path.of("a.jsonl")));
        assertEquals(DocumentReader.Format.JSON, DocumentReader.detectFormat(Path.of("a.ndjson.gz")));
        assertThrows(IllegalArgumentException.class, () -> DocumentReader.detectFormat(Path.of("a.txt")));
    }

    @Test
    void csvHandlesQuotedDelimitersAndNewlinesAndBom(@TempDir final Path dir) throws IOException {
        final Path file = dir.resolve("p.csv");
        Files.writeString(file, "﻿id,title,brand\n"
                + "1,\"Shoes, red\nsize 10\",Acme\n"
                + "2,Hat,\n"
                + "\n"
                + "3,\"Say \"\"hi\"\"\"\n");
        final Result r = read(file, "title", "brand");
        assertEquals(List.of(
                List.of("Shoes, red\nsize 10", "Acme"),
                List.of("Hat"),
                List.of("Say \"hi\"")), r.docs());
        assertEquals(Map.of("title", 3L, "brand", 1L), r.counts());
    }

    @Test
    void csvReportsMissingFieldsWithAvailableOnes(@TempDir final Path dir) throws IOException {
        final Path file = dir.resolve("p.csv");
        Files.writeString(file, "id,title\n1,Hat\n");
        final IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> read(file, "name"));
        assertTrue(e.getMessage().contains("name") && e.getMessage().contains("id, title"), e.getMessage());
        assertEquals(List.of("id", "title"), DocumentReader.open(file, DocumentReader.Format.CSV, null).availableFields());
    }

    @Test
    void tsvDoesNotTreatQuotesSpecially(@TempDir final Path dir) throws IOException {
        final Path file = dir.resolve("p.tsv");
        Files.writeString(file, "id\ttitle\n1\t12\" pipe wrench\n2\tHammer\n");
        final Result r = read(file, "title");
        assertEquals(List.of(List.of("12\" pipe wrench"), List.of("Hammer")), r.docs());
    }

    @Test
    void gzipIsDecompressedTransparently(@TempDir final Path dir) throws IOException {
        final Path file = dir.resolve("p.tsv.gz");
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(file))) {
            out.write("a\tb\nx y\tz\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        assertEquals(List.of(List.of("x y", "z")), read(file, "a", "b").docs());
    }

    @Test
    void jsonArrayAndNdjsonGiveTheSameDocuments(@TempDir final Path dir) throws IOException {
        final String r1 = "{\"title\":\"Shoes\",\"category\":[\"Home\",\"Garden\"],\"meta\":{\"brand\":\"Acme\"},\"price\":12.5}";
        final String r2 = "{\"title\":\"Hat\",\"category\":null,\"meta\":{\"brand\":null}}";
        final Path array = dir.resolve("a.json");
        final Path lines = dir.resolve("b.jsonl");
        Files.writeString(array, "[" + r1 + ",\n" + r2 + "]");
        Files.writeString(lines, r1 + "\n" + r2 + "\n");

        final List<List<String>> expected = List.of(
                List.of("Shoes", "Home", "Garden", "Acme", "12.5"),
                List.of("Hat"));
        final String[] fields = {"title", "category", "meta.brand", "price"};
        assertEquals(expected, read(array, fields).docs());
        assertEquals(expected, read(lines, fields).docs());
        assertEquals(Map.of("title", 2L, "category", 2L, "meta.brand", 1L, "price", 1L), read(lines, fields).counts());
    }

    @Test
    void jsonDotPathsFlattenArraysOfObjectsAndLiteralDottedKeysWin(@TempDir final Path dir) throws IOException {
        final Path file = dir.resolve("a.ndjson");
        Files.writeString(file, "{\"items\":[{\"name\":\"a\"},{\"name\":\"b\"}],\"x.y\":\"literal\",\"x\":{\"y\":\"nested\"}}\n");
        assertEquals(List.of(List.of("a", "b", "literal")), read(file, "items.name", "x.y").docs());
    }

    @Test
    void jsonAvailableFieldsAreDotPathsOfTheFirstRecords(@TempDir final Path dir) throws IOException {
        final Path file = dir.resolve("a.jsonl");
        Files.writeString(file, "{\"id\":1,\"meta\":{\"brand\":\"A\"},\"tags\":[\"x\"]}\n{\"id\":2,\"extra\":\"e\"}\n");
        assertEquals(List.of("id", "meta.brand", "tags", "extra"),
                DocumentReader.open(file, DocumentReader.Format.JSON, null).availableFields());
    }

    @Test
    void malformedJsonIsReportedAsIOException(@TempDir final Path dir) throws IOException {
        final Path file = dir.resolve("bad.json");
        Files.writeString(file, "[{\"a\": ");
        assertThrows(IOException.class, () -> read(file, "a"));
    }
}
