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
package org.querqy.corpus.analysis;

import org.apache.lucene.analysis.CharArraySet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TextAnalyzerTest {

    private static Set<String> terms(final CharArraySet stopwords, final int minLength, final String... texts) {
        try (TextAnalyzer analyzer = new TextAnalyzer(stopwords, minLength)) {
            return analyzer.terms(List.of(texts));
        }
    }

    @Test
    void lowercasesStripsPunctuationAndDoesNotStem() {
        assertEquals(Set.of("kindle", "paperwhite", "waterproof", "readers", "8gb"),
                terms(null, 3, "Kindle Paperwhite — Waterproof, READERS (8GB)!"));
    }

    @Test
    void removesEnglishStopwordsOnlyWhenRequested() throws IOException {
        final String text = "The Kindle and the reader";
        assertEquals(Set.of("the", "kindle", "and", "reader"), terms(null, 3, text));
        assertEquals(Set.of("kindle", "reader"), terms(Stopwords.resolve("en", null), 3, text));
    }

    @Test
    void removesGermanStopwordsAndKeepsUmlautsAndSharpS() throws IOException {
        final Set<String> result = terms(Stopwords.resolve("de", null), 3,
                "Die Kaffeemaschine und der Fußball für Müller");
        assertEquals(Set.of("kaffeemaschine", "fußball", "müller"), result);
    }

    @Test
    void minLengthCountsCharactersNotBytes() {
        // "übe" is 3 characters but 4 UTF-8 bytes; "äö" is 2 characters
        assertEquals(Set.of("übe"), terms(null, 3, "übe äö"));
        // Cyrillic: "кот" has 3 characters (6 bytes), "на" has 2
        assertEquals(Set.of("кот"), terms(null, 3, "Кот на"));
    }

    @Test
    void dropsPurelyNumericTermsIncludingNonAsciiDigits() {
        assertEquals(Set.of("3.5", "8gb"), terms(null, 1, "2024 ١٢٣ 3.5 8GB"));
    }

    @Test
    void combinesTextsOfOneDocumentAndDeduplicates() {
        assertEquals(Set.of("red", "shoes"), terms(null, 3, "Red shoes", "RED", "shoes"));
    }

    @Test
    void stopwordsFileIsAddedToLanguageList(@TempDir final Path dir) throws IOException {
        final Path file = dir.resolve("stop.txt");
        Files.writeString(file, "﻿# my words\n\nShoes\n");
        final CharArraySet stop = Stopwords.resolve("en", file);
        assertEquals(Set.of("red"), terms(stop, 3, "The red SHOES"));
        // the file alone, without language
        assertEquals(Set.of("the", "red"), terms(Stopwords.resolve(null, file), 3, "The red SHOES"));
    }

    @Test
    void unknownLanguageListsSupportedCodes() {
        final IllegalArgumentException e =
                assertThrows(IllegalArgumentException.class, () -> Stopwords.resolve("xx", null));
        assertTrue(e.getMessage().contains("de") && e.getMessage().contains("en"));
    }

    @Test
    void languageCodesAreCaseInsensitiveWithAliases() throws IOException {
        assertFalse(Stopwords.resolve("DE", null).isEmpty());
        assertFalse(Stopwords.resolve("nb", null).isEmpty());
    }
}
