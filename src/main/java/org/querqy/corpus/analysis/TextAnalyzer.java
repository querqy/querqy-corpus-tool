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

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.CharArraySet;
import org.apache.lucene.analysis.LowerCaseFilter;
import org.apache.lucene.analysis.StopFilter;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.Tokenizer;
import org.apache.lucene.analysis.standard.StandardTokenizer;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashSet;
import java.util.Set;

/**
 * The text analysis used to turn field values into dictionary terms: Unicode (UAX#29) tokenization,
 * which drops punctuation, then lower-casing, then optional stop word removal. There is deliberately
 * no stemming.
 *
 * <p>Terms are further filtered by length (counted in characters, i.e. Unicode code points) and
 * purely numeric terms are dropped.
 */
public final class TextAnalyzer implements AutoCloseable {

    private final Analyzer analyzer;
    private final int minTermLength;

    /**
     * @param stopwords     lower-case stop words to remove; null or empty to keep all terms
     * @param minTermLength minimum term length in characters (code points)
     */
    public TextAnalyzer(final CharArraySet stopwords, final int minTermLength) {
        this.minTermLength = minTermLength;
        final boolean removeStopwords = stopwords != null && !stopwords.isEmpty();
        this.analyzer = new Analyzer() {
            @Override
            protected TokenStreamComponents createComponents(final String fieldName) {
                final Tokenizer source = new StandardTokenizer();
                TokenStream result = new LowerCaseFilter(source);
                if (removeStopwords) {
                    result = new StopFilter(result, stopwords);
                }
                return new TokenStreamComponents(source, result);
            }
        };
    }

    /** The distinct accepted terms of all given texts. */
    public Set<String> terms(final Iterable<String> texts) {
        final Set<String> result = new HashSet<>();
        for (final String text : texts) {
            addTerms(text, result);
        }
        return result;
    }

    private void addTerms(final String text, final Set<String> out) {
        try (TokenStream ts = analyzer.tokenStream("text", text)) {
            final CharTermAttribute termAtt = ts.addAttribute(CharTermAttribute.class);
            ts.reset();
            while (ts.incrementToken()) {
                final String term = termAtt.toString();
                if (accepts(term, minTermLength)) {
                    out.add(term);
                }
            }
            ts.end();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static boolean accepts(final String term, final int minTermLength) {
        if (term.codePointCount(0, term.length()) < minTermLength) return false;
        return !term.codePoints().allMatch(Character::isDigit); // purely numeric
    }

    @Override
    public void close() {
        analyzer.close();
    }
}
