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
package org.querqy.corpus;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.querqy.corpus.analysis.Stopwords;
import org.querqy.corpus.analysis.TextAnalyzer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CorpusBuilderTest {

    @Test
    void writesDfAndCooccurrenceBloomFilters(@TempDir final Path dir) throws IOException {
        try (TextAnalyzer analyzer = new TextAnalyzer(Stopwords.resolve("en", null), 3)) {
            final CorpusBuilder builder = new CorpusBuilder(analyzer);
            builder.addDocument(List.of("The Red Shoes", "Acme"));
            builder.addDocument(List.of("Red Hat", "Acme"));
            builder.addDocument(List.of());           // a document without text still counts
            builder.addDocument(List.of("the and"));  // only stop words

            assertEquals(4, builder.documentCount());
            assertEquals(4, builder.uniqueTerms()); // red, shoes, acme, hat

            final BloomFilterConfig config = BloomFilterConfig.explicit(512, 6);
            final Path out = dir.resolve("corpus.tsv");
            builder.writeCorpus(config, out);

            final Map<String, Integer> df = new HashMap<>();
            final Map<String, String> hex = new HashMap<>();
            for (final String line : Files.readAllLines(out)) {
                final String[] cols = line.split("\t");
                assertEquals(3, cols.length);
                assertEquals(128, cols[2].length());
                df.put(cols[0], Integer.parseInt(cols[1]));
                hex.put(cols[0], cols[2]);
            }
            assertEquals(Map.of("acme", 2, "hat", 1, "red", 2, "shoes", 1), df);
            assertEquals(List.of("acme", "hat", "red", "shoes"), Files.readAllLines(out).stream().map(l -> l.split("\t")[0]).toList());

            final AnalysisResult analysis = builder.analysis();
            assertEquals(4, analysis.documentCount());
            assertEquals(4, analysis.uniqueTerms());
            // co-occurrence sets (without the term itself): acme{red,shoes,hat}=3, hat{red,acme}=2, red{shoes,acme,hat}=3, shoes{red,acme}=2
            assertEquals(2, analysis.coocStats().min);
            assertEquals(3, analysis.coocStats().max);
        }
    }

    @Test
    void saturatesTermsAboveTheThreshold(@TempDir final Path dir) throws IOException {
        try (TextAnalyzer analyzer = new TextAnalyzer(null, 1)) {
            final CorpusBuilder builder = new CorpusBuilder(analyzer);
            builder.addDocument(List.of("a b c d e f"));
            final Path out = dir.resolve("corpus.tsv");
            builder.writeCorpus(BloomFilterConfig.explicit(64, 2, 3), out);
            for (final String line : Files.readAllLines(out)) {
                assertEquals("ffffffffffffffff", line.split("\t")[2]);
            }
        }
    }
}
