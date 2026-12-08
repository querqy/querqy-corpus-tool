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

import org.querqy.corpus.analysis.TextAnalyzer;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Collects document frequencies and per-document term co-occurrence from analyzed documents and
 * turns them into the corpus: an {@link AnalysisResult} (statistics used to derive the Bloom filter
 * size) and the {@code corpus.tsv} output.
 *
 * <p>Everything is held in memory. Two terms co-occur when they appear in the same document
 * (all selected fields of one row / object together).
 */
public final class CorpusBuilder {

    private final TextAnalyzer analyzer;

    /** Shares one String instance per distinct term across all sets. */
    private final Map<String, String> canonical = new HashMap<>();
    private final Map<String, Integer> termDf = new HashMap<>();
    private final Map<String, Set<String>> termCooc = new HashMap<>();

    private int documentCount;
    private boolean finished;

    public CorpusBuilder(final TextAnalyzer analyzer) {
        this.analyzer = analyzer;
    }

    /** Analyzes the text values of one document and records its terms. */
    public void addDocument(final List<String> texts) {
        documentCount++;
        if (texts.isEmpty()) return;

        final Set<String> raw = analyzer.terms(texts);
        if (raw.isEmpty()) return;

        final Set<String> docTerms = new HashSet<>(raw.size() * 2);
        for (final String term : raw) {
            docTerms.add(canonical.computeIfAbsent(term, k -> k));
        }
        for (final String term : docTerms) {
            termDf.merge(term, 1, Integer::sum);
            termCooc.computeIfAbsent(term, k -> new HashSet<>()).addAll(docTerms);
        }
    }

    public int documentCount() {
        return documentCount;
    }

    public int uniqueTerms() {
        return termDf.size();
    }

    /** Statistics over all documents added so far. Call after the last {@link #addDocument}. */
    AnalysisResult analysis() {
        finish();
        final int[] dfs = termDf.values().stream().mapToInt(Integer::intValue).sorted().toArray();
        final int[] coocSizes = termCooc.values().stream().mapToInt(Set::size).sorted().toArray();
        return new AnalysisResult(documentCount, termDf.size(), new DistributionStats(dfs), new DistributionStats(coocSizes));
    }

    /**
     * Writes {@code term <TAB> df <TAB> bloom-hex} for every term, sorted by term, where the Bloom
     * filter holds the terms co-occurring with it. Terms whose co-occurrence set exceeds the
     * saturation threshold get an all-ones filter.
     */
    void writeCorpus(final BloomFilterConfig config, final Path outputFile) throws IOException {
        finish();
        final List<String> terms = new ArrayList<>(termDf.keySet());
        Collections.sort(terms);

        try (BufferedWriter writer = Files.newBufferedWriter(outputFile, StandardCharsets.UTF_8)) {
            for (final String term : terms) {
                final Set<String> cooc = termCooc.get(term);
                final BloomFilter bloom = new BloomFilter(config.bits(), config.hashFunctions());
                if (cooc.size() > config.saturationThreshold()) {
                    bloom.saturate();
                } else {
                    for (final String coocTerm : cooc) {
                        bloom.add(coocTerm);
                    }
                }
                writer.write(term);
                writer.write('\t');
                writer.write(Integer.toString(termDf.get(term)));
                writer.write('\t');
                writer.write(bloom.toHex());
                writer.write('\n');
            }
        }
    }

    /** A term does not co-occur with itself. */
    private void finish() {
        if (finished) return;
        termCooc.forEach((term, cooc) -> cooc.remove(term));
        finished = true;
    }
}
