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
import org.apache.lucene.analysis.ar.ArabicAnalyzer;
import org.apache.lucene.analysis.bg.BulgarianAnalyzer;
import org.apache.lucene.analysis.bn.BengaliAnalyzer;
import org.apache.lucene.analysis.ca.CatalanAnalyzer;
import org.apache.lucene.analysis.ckb.SoraniAnalyzer;
import org.apache.lucene.analysis.cz.CzechAnalyzer;
import org.apache.lucene.analysis.da.DanishAnalyzer;
import org.apache.lucene.analysis.de.GermanAnalyzer;
import org.apache.lucene.analysis.el.GreekAnalyzer;
import org.apache.lucene.analysis.en.EnglishAnalyzer;
import org.apache.lucene.analysis.es.SpanishAnalyzer;
import org.apache.lucene.analysis.et.EstonianAnalyzer;
import org.apache.lucene.analysis.eu.BasqueAnalyzer;
import org.apache.lucene.analysis.fa.PersianAnalyzer;
import org.apache.lucene.analysis.fi.FinnishAnalyzer;
import org.apache.lucene.analysis.fr.FrenchAnalyzer;
import org.apache.lucene.analysis.ga.IrishAnalyzer;
import org.apache.lucene.analysis.gl.GalicianAnalyzer;
import org.apache.lucene.analysis.hi.HindiAnalyzer;
import org.apache.lucene.analysis.hu.HungarianAnalyzer;
import org.apache.lucene.analysis.hy.ArmenianAnalyzer;
import org.apache.lucene.analysis.id.IndonesianAnalyzer;
import org.apache.lucene.analysis.it.ItalianAnalyzer;
import org.apache.lucene.analysis.lt.LithuanianAnalyzer;
import org.apache.lucene.analysis.lv.LatvianAnalyzer;
import org.apache.lucene.analysis.ne.NepaliAnalyzer;
import org.apache.lucene.analysis.nl.DutchAnalyzer;
import org.apache.lucene.analysis.no.NorwegianAnalyzer;
import org.apache.lucene.analysis.pt.PortugueseAnalyzer;
import org.apache.lucene.analysis.ro.RomanianAnalyzer;
import org.apache.lucene.analysis.ru.RussianAnalyzer;
import org.apache.lucene.analysis.sr.SerbianAnalyzer;
import org.apache.lucene.analysis.sv.SwedishAnalyzer;
import org.apache.lucene.analysis.ta.TamilAnalyzer;
import org.apache.lucene.analysis.te.TeluguAnalyzer;
import org.apache.lucene.analysis.th.ThaiAnalyzer;
import org.apache.lucene.analysis.tr.TurkishAnalyzer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * Stop word lists: Lucene's built-in default list per language (selected by ISO 639 code)
 * and/or a user supplied UTF-8 file. All words are stored lower-cased, because stop words are
 * removed after lower-casing.
 */
public final class Stopwords {

    private static final Map<String, Supplier<CharArraySet>> LANGUAGES = new TreeMap<>();

    static {
        LANGUAGES.put("ar", ArabicAnalyzer::getDefaultStopSet);
        LANGUAGES.put("bg", BulgarianAnalyzer::getDefaultStopSet);
        LANGUAGES.put("bn", BengaliAnalyzer::getDefaultStopSet);
        LANGUAGES.put("ca", CatalanAnalyzer::getDefaultStopSet);
        LANGUAGES.put("ckb", SoraniAnalyzer::getDefaultStopSet);
        LANGUAGES.put("cs", CzechAnalyzer::getDefaultStopSet);
        LANGUAGES.put("da", DanishAnalyzer::getDefaultStopSet);
        LANGUAGES.put("de", GermanAnalyzer::getDefaultStopSet);
        LANGUAGES.put("el", GreekAnalyzer::getDefaultStopSet);
        LANGUAGES.put("en", EnglishAnalyzer::getDefaultStopSet);
        LANGUAGES.put("es", SpanishAnalyzer::getDefaultStopSet);
        LANGUAGES.put("et", EstonianAnalyzer::getDefaultStopSet);
        LANGUAGES.put("eu", BasqueAnalyzer::getDefaultStopSet);
        LANGUAGES.put("fa", PersianAnalyzer::getDefaultStopSet);
        LANGUAGES.put("fi", FinnishAnalyzer::getDefaultStopSet);
        LANGUAGES.put("fr", FrenchAnalyzer::getDefaultStopSet);
        LANGUAGES.put("ga", IrishAnalyzer::getDefaultStopSet);
        LANGUAGES.put("gl", GalicianAnalyzer::getDefaultStopSet);
        LANGUAGES.put("hi", HindiAnalyzer::getDefaultStopSet);
        LANGUAGES.put("hu", HungarianAnalyzer::getDefaultStopSet);
        LANGUAGES.put("hy", ArmenianAnalyzer::getDefaultStopSet);
        LANGUAGES.put("id", IndonesianAnalyzer::getDefaultStopSet);
        LANGUAGES.put("it", ItalianAnalyzer::getDefaultStopSet);
        LANGUAGES.put("lt", LithuanianAnalyzer::getDefaultStopSet);
        LANGUAGES.put("lv", LatvianAnalyzer::getDefaultStopSet);
        LANGUAGES.put("ne", NepaliAnalyzer::getDefaultStopSet);
        LANGUAGES.put("nl", DutchAnalyzer::getDefaultStopSet);
        LANGUAGES.put("no", NorwegianAnalyzer::getDefaultStopSet);
        LANGUAGES.put("pt", PortugueseAnalyzer::getDefaultStopSet);
        LANGUAGES.put("ro", RomanianAnalyzer::getDefaultStopSet);
        LANGUAGES.put("ru", RussianAnalyzer::getDefaultStopSet);
        LANGUAGES.put("sr", SerbianAnalyzer::getDefaultStopSet);
        LANGUAGES.put("sv", SwedishAnalyzer::getDefaultStopSet);
        LANGUAGES.put("ta", TamilAnalyzer::getDefaultStopSet);
        LANGUAGES.put("te", TeluguAnalyzer::getDefaultStopSet);
        LANGUAGES.put("th", ThaiAnalyzer::getDefaultStopSet);
        LANGUAGES.put("tr", TurkishAnalyzer::getDefaultStopSet);
    }

    private Stopwords() {}

    /** The supported ISO language codes, sorted. */
    public static Set<String> supportedLanguages() {
        return LANGUAGES.keySet();
    }

    /**
     * Builds the stop word set from an optional language code and an optional word list file.
     * Both may be null; the result is then empty (no stop words are removed).
     *
     * @throws IllegalArgumentException for an unknown language code
     */
    public static CharArraySet resolve(final String language, final Path wordListFile) throws IOException {
        final CharArraySet result = new CharArraySet(256, false);
        if (language != null) {
            for (final Object word : forLanguage(language)) {
                result.add(lower(new String((char[]) word)));
            }
        }
        if (wordListFile != null) {
            result.addAll(fromFile(wordListFile));
        }
        return result;
    }

    static CharArraySet forLanguage(final String language) {
        final String code = normalizeLanguage(language);
        final Supplier<CharArraySet> supplier = LANGUAGES.get(code);
        if (supplier == null) {
            throw new IllegalArgumentException("Unsupported language '" + language
                    + "'. Supported language codes: " + String.join(", ", LANGUAGES.keySet()));
        }
        return supplier.get();
    }

    /** One word per line, UTF-8; blank lines and lines starting with '#' are ignored. */
    static CharArraySet fromFile(final Path file) throws IOException {
        final CharArraySet result = new CharArraySet(256, false);
        boolean first = true;
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (first) {
                first = false;
                if (!line.isEmpty() && line.charAt(0) == '﻿') {
                    line = line.substring(1); // UTF-8 byte order mark
                }
            }
            final String word = line.strip();
            if (word.isEmpty() || word.startsWith("#")) continue;
            result.add(lower(word));
        }
        return result;
    }

    private static String normalizeLanguage(final String language) {
        final String code = language.strip().toLowerCase(Locale.ROOT);
        return switch (code) {
            case "nb", "nn" -> "no";   // Norwegian Bokmal / Nynorsk
            case "cz" -> "cs";         // Lucene's package name for Czech
            default -> code;
        };
    }

    private static String lower(final String s) {
        return s.toLowerCase(Locale.ROOT);
    }
}
