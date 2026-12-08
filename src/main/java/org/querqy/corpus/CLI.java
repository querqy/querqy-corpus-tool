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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.lucene.analysis.CharArraySet;
import org.querqy.corpus.analysis.Stopwords;
import org.querqy.corpus.analysis.TextAnalyzer;
import org.querqy.corpus.input.DocumentReader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public final class CLI {

    private static final int    DEFAULT_MIN_TERM_LENGTH = 3;
    private static final double DEFAULT_TARGET_FPR = 0.05;
    private static final int    DEFAULT_COVERAGE_PERCENTILE = 75;

    private static final Set<String> BOOLEAN_OPTIONS = Set.of("analyze", "help");

    private static final Set<String> VALUE_OPTIONS = Set.of(
            "input", "format", "fields", "delimiter", "language", "stopwords-file", "output",
            "min-term-length", "target-fpr", "coverage-percentile",
            "bloom-bits", "hash-functions", "saturation-threshold");

    private static final ObjectMapper JSON = new ObjectMapper();

    public static void main(final String[] args) throws Exception {
        if (args.length == 0 || hasFlag(args, "--help") || hasFlag(args, "-h")) {
            printHelp();
            return;
        }

        final Map<String, String> params = parseArgs(args);

        // --- input files and format ---
        final String inputParam = params.get("input");
        if (inputParam == null) {
            die("--input is required");
        }
        final List<Path> inputs = Arrays.stream(inputParam.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Path::of)
                .collect(Collectors.toList());
        for (final Path input : inputs) {
            if (!Files.isRegularFile(input)) {
                die("Input file not found: " + input);
            }
        }

        final DocumentReader.Format format = resolveFormat(params, inputs);
        final Character delimiter = parseDelimiter(params.get("delimiter"));

        // --- fields ---
        final String fieldsParam = params.get("fields");
        if (fieldsParam == null) {
            printAvailableFields(inputs.get(0), format, delimiter);
            die("--fields is required");
        }
        final List<String> fields = Arrays.stream(fieldsParam.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .collect(Collectors.toList());
        if (fields.isEmpty()) {
            die("--fields must name at least one field");
        }

        // --- output ---
        final String outputParam = params.get("output");
        if (outputParam == null) {
            die("--output is required");
        }
        final Path outputDir = Path.of(outputParam);

        // --- text analysis ---
        final int minTermLength = parseInt(params, "min-term-length", DEFAULT_MIN_TERM_LENGTH);
        final String language = params.get("language");
        final String stopwordsFile = params.get("stopwords-file");
        final CharArraySet stopwords;
        try {
            stopwords = Stopwords.resolve(language, stopwordsFile == null ? null : Path.of(stopwordsFile));
        } catch (final IllegalArgumentException | IOException e) {
            die(e.getMessage());
            return; // unreachable
        }

        final boolean analyzeOnly = params.containsKey("analyze");
        final boolean explicitBloom = params.containsKey("bloom-bits");
        if (analyzeOnly && explicitBloom) {
            die("--analyze and --bloom-bits are mutually exclusive");
        }
        final BloomFilterConfig explicitConfig = explicitBloom ? explicitConfig(params) : null;

        // --- read documents (single pass, everything is held in memory) ---
        final CorpusBuilder builder;
        try (TextAnalyzer analyzer = new TextAnalyzer(stopwords, minTermLength)) {
            builder = new CorpusBuilder(analyzer);
            final Map<String, Long> valuesPerField = new LinkedHashMap<>();
            fields.forEach(f -> valuesPerField.put(f, 0L));

            for (final Path input : inputs) {
                System.out.println("Reading " + input + " (" + format + ") ...");
                final DocumentReader reader = DocumentReader.open(input, format, delimiter);
                try {
                    reader.read(fields, builder::addDocument)
                            .forEach((f, n) -> valuesPerField.merge(f, n, Long::sum));
                } catch (final IllegalArgumentException e) {
                    die(e.getMessage());
                } catch (final IOException e) {
                    die("Cannot read " + input + ": " + e.getMessage());
                }
            }

            final List<String> emptyFields = valuesPerField.entrySet().stream()
                    .filter(e -> e.getValue() == 0).map(Map.Entry::getKey).toList();
            if (!emptyFields.isEmpty()) {
                printAvailableFields(inputs.get(0), format, delimiter);
                die("No values found for field(s): " + String.join(", ", emptyFields));
            }
            valuesPerField.forEach((f, n) -> System.out.printf("  field %s: %,d values%n", f, n));
        }

        if (builder.uniqueTerms() == 0) {
            die("No terms were extracted (documents read: " + builder.documentCount()
                    + "). Check --fields, --min-term-length and the stop word settings.");
        }

        Files.createDirectories(outputDir);
        final AnalysisSettings settings = new AnalysisSettings(inputs, fields, minTermLength, language, stopwordsFile);

        if (explicitBloom) {
            System.out.printf("Using explicit Bloom filter: bits=%d, k=%d, saturationThreshold=%d%n",
                    explicitConfig.bits(), explicitConfig.hashFunctions(), explicitConfig.saturationThreshold());
            builder.writeCorpus(explicitConfig, outputDir.resolve("corpus.tsv"));
            writeJson(outputDir, null, explicitConfig, settings);
            return;
        }

        final AnalysisResult analysis = builder.analysis();
        analysis.print();

        final double targetFpr = parseDouble(params, "target-fpr", DEFAULT_TARGET_FPR);
        final int coveragePercentile = parseInt(params, "coverage-percentile", DEFAULT_COVERAGE_PERCENTILE);
        final int n = analysis.coocStats().atPercentile(coveragePercentile);
        final BloomFilterConfig config = BloomFilterConfig.derive(Math.max(n, 1), targetFpr, coveragePercentile);

        System.out.printf("%n%s Bloom filter (fpr=%.3f, p%d, n=%d):%n",
                analyzeOnly ? "Suggested" : "Derived", targetFpr, coveragePercentile, n);
        System.out.printf("  bits=%d, k=%d, saturationThreshold=%d%n",
                config.bits(), config.hashFunctions(), config.saturationThreshold());

        if (!analyzeOnly) {
            System.out.println("Writing " + analysis.uniqueTerms() + " terms to " + outputDir.resolve("corpus.tsv") + " ...");
            builder.writeCorpus(config, outputDir.resolve("corpus.tsv"));
            System.out.println("Done.");
        }
        writeJson(outputDir, analysis, config, settings);
    }

    // -------------------------------------------------------------------------
    // Option handling
    // -------------------------------------------------------------------------

    private static DocumentReader.Format resolveFormat(final Map<String, String> params, final List<Path> inputs) {
        final String formatParam = params.get("format");
        if (formatParam != null) {
            try {
                return DocumentReader.Format.valueOf(formatParam.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (final IllegalArgumentException e) {
                die("--format must be one of csv, tsv, json, got: " + formatParam);
            }
        }
        DocumentReader.Format format = null;
        for (final Path input : inputs) {
            final DocumentReader.Format detected;
            try {
                detected = DocumentReader.detectFormat(input);
            } catch (final IllegalArgumentException e) {
                die(e.getMessage());
                return null; // unreachable
            }
            if (format != null && format != detected) {
                die("The input files have different formats (" + format + ", " + detected
                        + "); use one format per run or set --format");
            }
            format = detected;
        }
        return format;
    }

    private static Character parseDelimiter(final String value) {
        if (value == null) return null;
        if (value.equals("tab") || value.equals("\\t")) return '\t';
        if (value.length() == 1) return value.charAt(0);
        die("--delimiter must be a single character (or 'tab'), got: " + value);
        return null; // unreachable
    }

    private static BloomFilterConfig explicitConfig(final Map<String, String> params) {
        if (!params.containsKey("hash-functions")) {
            die("--hash-functions is required with --bloom-bits");
        }
        final int bloomBits = parseInt(params, "bloom-bits", -1);
        if (!BloomFilterConfig.isValidBits(bloomBits)) {
            die("--bloom-bits must be a power of two >= 64 (e.g. 256, 512, 1024)");
        }
        final int hashFunctions = parseInt(params, "hash-functions", -1);
        if (hashFunctions < 1) {
            die("--hash-functions must be >= 1");
        }
        return params.containsKey("saturation-threshold")
                ? BloomFilterConfig.explicit(bloomBits, hashFunctions,
                        parseInt(params, "saturation-threshold", -1))
                : BloomFilterConfig.explicit(bloomBits, hashFunctions);
    }

    private static void printAvailableFields(final Path input, final DocumentReader.Format format, final Character delimiter) {
        try {
            final List<String> available = DocumentReader.open(input, format, delimiter).availableFields();
            System.err.println("Available fields in " + input + ":");
            available.forEach(f -> System.err.println("  " + f));
            System.err.println();
        } catch (final IOException | RuntimeException e) {
            System.err.println("Could not list the fields of " + input + ": " + e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // JSON output
    // -------------------------------------------------------------------------

    private record AnalysisSettings(List<Path> inputs, List<String> fields, int minTermLength,
                                    String language, String stopwordsFile) {}

    private static void writeJson(
            final Path outputDir,
            final AnalysisResult analysis,
            final BloomFilterConfig config,
            final AnalysisSettings settings) throws IOException {

        final List<String> entries = new ArrayList<>();
        entries.add("  \"input\": " + json(settings.inputs().stream().map(Path::toString).toList()));
        entries.add("  \"fields\": " + json(settings.fields()));
        entries.add("  \"filter\": {\"minTermLength\": " + settings.minTermLength() + "}");
        entries.add("  \"textAnalysis\": {\"tokenizer\": \"standard\", \"lowercase\": true, "
                + "\"language\": " + json(settings.language()) + ", "
                + "\"stopwordsFile\": " + json(settings.stopwordsFile()) + "}");
        entries.add("  \"bloomFilter\": " + config.toJson());

        if (analysis != null) {
            final String analysisJson = "{\n"
                    + "    \"documentCount\": " + analysis.documentCount() + ",\n"
                    + "    \"uniqueTerms\": " + analysis.uniqueTerms() + ",\n"
                    + "    \"documentFrequency\": " + analysis.dfStats().toJson() + ",\n"
                    + "    \"cooccurrenceSetSize\": " + analysis.coocStats().toJson() + "\n"
                    + "  }";
            entries.add("  \"analysis\": " + analysisJson);
        }

        final String json = "{\n" + String.join(",\n", entries) + "\n}\n";
        final Path jsonFile = outputDir.resolve("analysis.json");
        Files.writeString(jsonFile, json, StandardCharsets.UTF_8);
        System.out.println("Wrote " + jsonFile);
    }

    private static String json(final Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (final JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    // -------------------------------------------------------------------------
    // Arg parsing helpers
    // -------------------------------------------------------------------------

    private static Map<String, String> parseArgs(final String[] args) {
        final Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i++) {
            final String arg = args[i];
            if (!arg.startsWith("--")) {
                die("Unexpected argument: " + arg);
            }
            final String key = arg.substring(2);
            if (BOOLEAN_OPTIONS.contains(key)) {
                map.put(key, "true");
            } else if (VALUE_OPTIONS.contains(key)) {
                if (i + 1 >= args.length) {
                    die("--" + key + " requires a value");
                }
                map.put(key, args[++i]);
            } else {
                die("Unknown option: " + arg);
            }
        }
        return map;
    }

    private static boolean hasFlag(final String[] args, final String flag) {
        for (final String arg : args) {
            if (arg.equals(flag)) return true;
        }
        return false;
    }

    private static int parseInt(final Map<String, String> params, final String key, final int defaultValue) {
        final String val = params.get(key);
        if (val == null) return defaultValue;
        try {
            return Integer.parseInt(val);
        } catch (final NumberFormatException e) {
            die("--" + key + " must be an integer, got: " + val);
            return defaultValue; // unreachable
        }
    }

    private static double parseDouble(final Map<String, String> params, final String key, final double defaultValue) {
        final String val = params.get(key);
        if (val == null) return defaultValue;
        try {
            return Double.parseDouble(val);
        } catch (final NumberFormatException e) {
            die("--" + key + " must be a decimal number, got: " + val);
            return defaultValue; // unreachable
        }
    }

    private static void die(final String message) {
        System.err.println("Error: " + message);
        System.err.println("Run with --help for usage.");
        System.exit(1);
    }

    // -------------------------------------------------------------------------
    // Help
    // -------------------------------------------------------------------------

    private static void printHelp() {
        System.out.println("querqy-corpus-tool — build a term dictionary with co-occurrence data from a CSV, TSV or JSON file");
        System.out.println();
        System.out.println("Usage:");
        System.out.println("  java -jar querqy-corpus-tool.jar --input <file> --fields <f1,f2,...> --output <dir> [options]");
        System.out.println();
        System.out.println("Required:");
        System.out.println("  --input <file[,file...]>     Input file(s), all of the same format (.gz is decompressed)");
        System.out.println("  --fields <f1,f2,...>         Fields holding the text: CSV/TSV header names, or JSON keys / dot paths");
        System.out.println("                               (a.b); all fields of one row/object form one document");
        System.out.println("  --output <dir>               Output directory (created if absent)");
        System.out.println();
        System.out.println("Input options:");
        System.out.println("  --format <csv|tsv|json>      Default: from the file extension (.csv .tsv .json .jsonl .ndjson)");
        System.out.println("  --delimiter <char|tab>       Override the CSV/TSV delimiter");
        System.out.println("                               CSV/TSV need a header row. JSON is an array of objects or one object per line.");
        System.out.println();
        System.out.println("Text analysis (standard tokenizer, lower-casing, optional stop words, no stemming):");
        System.out.println("  --language <code>            Remove the default stop words of this language, one of:");
        System.out.println("                               " + String.join(" ", Stopwords.supportedLanguages()));
        System.out.println("  --stopwords-file <file>      Extra stop words, one per line (UTF-8, '#' comments)");
        System.out.println("  --min-term-length <n>        Minimum term length in characters; purely numeric terms are");
        System.out.println("                               always excluded (default: " + DEFAULT_MIN_TERM_LENGTH + ")");
        System.out.println();
        System.out.println("Modes (mutually exclusive):");
        System.out.println("  (default)                    Analyze → derive Bloom config → write corpus.tsv + analysis.json");
        System.out.println("  --analyze                    Analyze only → write analysis.json (no corpus.tsv)");
        System.out.println("  --bloom-bits + --hash-functions  Use explicit Bloom filter settings");
        System.out.println();
        System.out.println("Auto-derivation options (default mode and --analyze):");
        System.out.println("  --target-fpr <float>         Target false positive rate (default: " + DEFAULT_TARGET_FPR + ")");
        System.out.println("  --coverage-percentile <n>    Co-occurrence percentile to optimise for (default: " + DEFAULT_COVERAGE_PERCENTILE + ")");
        System.out.println();
        System.out.println("Explicit Bloom options (--bloom-bits mode):");
        System.out.println("  --bloom-bits <n>             Bloom filter size in bits (must be a power of two >= 64)");
        System.out.println("  --hash-functions <n>         Number of hash functions k");
        System.out.println("  --saturation-threshold <n>   Override auto-derived saturation threshold");
        System.out.println();
        System.out.println("Outputs written to --output directory:");
        System.out.println("  analysis.json                Settings, Bloom filter config (+ statistics when analysis was run)");
        System.out.println("  corpus.tsv                   term <TAB> df <TAB> bloom-hex  (omitted in --analyze mode)");
    }
}
