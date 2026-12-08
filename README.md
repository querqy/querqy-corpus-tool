# querqy-corpus-tool

A CLI tool that reads text from a CSV, TSV or JSON file and produces a
tab-separated corpus file where each row contains a dictionary term, its document frequency,
and a compact representation of which other dictionary terms it has appeared
alongside in documents. That co-occurrence signal is encoded as a **Bloom
filter** — a probabilistic data structure explained in detail below.

The primary use case is query decompounding: given a compound search term such
as *"Kaffeemaschine"*, split it into candidate parts (*"Kaffee"* + *"Maschine"*),
verify each part exists in the dictionary, then use the co-occurrence filter to
decide whether those parts plausibly belonged together in real content.

---
The corpus files created by this tool, can be used to configure a Querqy **[WordBreakCompoundRewriter](https://docs.querqy.org/querqy/rewriters/word-break.html)**
that doesn't have direct access to a Lucene index, i.e., when it is used in **[Querqy Unplugged](https://github.com/querqy/querqy-unplugged)** or
in an **[OpenSearch search pipline](https://github.com/querqy/querqy-opensearch)**.

---

## Build

Requires Java 21 and Maven.

```
mvn package
```

Produces `target/querqy-corpus-tool-1.0-SNAPSHOT.jar` (fat jar, no separate
classpath needed).

---

## Usage

```
java -jar target/querqy-corpus-tool-1.0-SNAPSHOT.jar \
  --input <file> \
  --fields <field,...> \
  --output <dir> \
  [options]
```

### Required parameters

| Parameter | Description |
|---|---|
| `--input <file,...>` | Input file(s), all of the same format; `.gz` files are decompressed transparently |
| `--fields <field,...>` | The fields that hold the text (see [Input files](#input-files)) |
| `--output <dir>` | Output directory (created if it does not exist) |

If `--fields` is missing, the tool lists the fields it finds in the input file and exits.

### Modes

Three mutually exclusive modes are selected by the flags you pass.

#### Default — analyze, derive, extract

Reads the input, measures co-occurrence set sizes, derives the Bloom filter
configuration for your target false positive rate, then writes the corpus file.

```
java -jar querqy-corpus-tool.jar \
  --input products.json \
  --fields title,brand,category \
  --language en \
  --output ./out
```

Writes `out/corpus.tsv` and `out/analysis.json`.

#### `--analyze` — inspect the data before committing to a configuration

Runs the analysis and writes statistics without producing a corpus file. Use
this first if you want to understand your data and choose Bloom filter
parameters deliberately.

```
java -jar querqy-corpus-tool.jar \
  --input products.json \
  --fields title,brand,category \
  --output ./out \
  --analyze
```

Writes `out/analysis.json` only.

#### `--bloom-bits` + `--hash-functions` — use explicit settings

Skips the derivation and writes the corpus with the configuration you specify.
Useful when you have already run `--analyze`, inspected the `analysis.json`,
and decided on a configuration.

```
java -jar querqy-corpus-tool.jar \
  --input products.json \
  --fields title,brand,category \
  --output ./out \
  --bloom-bits 512 \
  --hash-functions 7
```

Writes `out/corpus.tsv` and `out/analysis.json` (containing the Bloom filter
configuration used, without the analysis statistics section).

---

## Input files

The tool reads one file format per run, detected from the file extension
(override with `--format csv|tsv|json`). One row or object is one **document**:
the text of all selected fields of a row is analyzed together, and two terms
co-occur when they appear in the same document.

| Format | Extensions | Details |
|---|---|---|
| CSV | `.csv` | Header row required. Double-quoted values may contain delimiters, quotes (`""`) and line breaks. |
| TSV | `.tsv`, `.tab` | Header row required. Quote characters have **no** special meaning (a stray `"`, such as an inch sign in a title, must not swallow following rows) and backslash escapes are not interpreted. |
| JSON | `.json`, `.jsonl`, `.ndjson` | Either one top-level array of objects, or one object per line (newline-delimited JSON). Streamed record by record. |

All of them may be gzip-compressed (`products.ndjson.gz`). Files are read as UTF-8
(a byte order mark is skipped). Use `--delimiter <char|tab>` to change the CSV/TSV delimiter.

`--fields` takes a comma-separated list of CSV/TSV header names, or of JSON keys.
In JSON, nested values are addressed with dot paths (`attributes.brand`), arrays are
flattened into several values (`"category": ["Home", "Kitchen"]`), numbers and booleans
are used as text, and `null` or missing values are skipped. Selecting a field that does not
exist in any row is an error that lists the available fields.

---

## Text analysis and language

The selected text is analyzed with Lucene, using a fixed pipeline that does not depend on any index:

1. **Tokenization** with Lucene's `standard` tokenizer (Unicode text segmentation, UAX #29).
   Punctuation is dropped. It splits text at spaces and punctuation, which suits Latin, Cyrillic,
   Greek, Arabic and most other scripts. It does **not** segment languages written without spaces
   (Chinese, Japanese, Thai): their text comes out as single characters or unsegmented runs.
2. **Lower-casing** (locale-independent, so Turkish dotted/dotless `i` is not special-cased).
3. **Stop word removal**, only if you ask for it.
4. **No stemming, no accent folding**: terms are kept as written, in lower case.

Terms are then filtered by length and content: shorter than `--min-term-length` **characters**
(Unicode code points, default 3) are dropped, and so are terms that consist only of digits (in any script).

### Stop words

| Option | Description |
|---|---|
| `--language <code>` | Remove Lucene's default stop word list for this language |
| `--stopwords-file <file>` | Additional stop words: one per line, UTF-8, blank lines and lines starting with `#` ignored |

Without either option no stop words are removed. Both can be combined; the file is added to the language list.
Supported language codes: `ar bg bn ca ckb cs da de el en es et eu fa fi fr ga gl hi hu hy id it lt lv ne nl no pt ro ru sr sv ta te th tr`
(`nb`/`nn` are accepted as aliases for `no`, `cz` for `cs`).

The analysis settings are recorded in `analysis.json` (`textAnalysis`). Query text that is looked up
against the corpus should be analyzed the same way (tokenized and lower-cased, with the same stop words).

---

## All options

| Option | Default | Description |
|---|---|---|
| `--input <file,...>` | — | Input file(s) (required) |
| `--fields <field,...>` | — | Fields with the text (required) |
| `--output <dir>` | — | Output directory (required) |
| `--format <csv\|tsv\|json>` | from extension | Input format |
| `--delimiter <char\|tab>` | `,` / tab | CSV/TSV delimiter |
| `--language <code>` | none | Stop word language |
| `--stopwords-file <file>` | none | Additional stop words |
| `--min-term-length <n>` | `3` | Minimum term length in characters; purely numeric terms are always excluded |
| `--target-fpr <float>` | `0.05` | Target false positive rate for auto-derivation (see below) |
| `--coverage-percentile <n>` | `75` | Which co-occurrence percentile to optimise for (see below) |
| `--bloom-bits <n>` | — | Explicit Bloom filter size in bits; must be a power of two >= 64 |
| `--hash-functions <n>` | — | Number of hash functions k; required with `--bloom-bits` |
| `--saturation-threshold <n>` | auto | Override the auto-derived saturation threshold |

Everything is held in memory while the file is processed, so the memory needed grows with the
number of distinct terms and the size of their co-occurrence sets. Increase the heap
(`java -Xmx8g -jar ...`) for large inputs.

---

## Understanding Bloom filters and the key parameters

This section explains the concepts behind `--target-fpr`, `--coverage-percentile`,
and `--bloom-bits` for readers who have not worked with Bloom filters before.

### What is a Bloom filter?

When checking whether two dictionary terms co-occurred in documents, you could
store the complete list of co-occurring terms for every entry. That is precise,
but for a large dictionary it produces a very large file.

A Bloom filter is a far more compact alternative. For each dictionary term it
stores a fixed-size array of bits — in this tool, a sequence of 0s and 1s
that is written as a hexadecimal string in the corpus file. When a co-occurring
term is recorded, its name is passed through several independent hash functions
(fast mathematical functions that map a string to a number), and the bit at
each resulting position is set to 1. To check whether a term is in the set, the
same positions are tested: if every one is 1, the term is considered present;
if any is 0, it is definitively absent.

This gives a useful guarantee: **a false negative is impossible.** If term B
really did co-occur with term A, the filter will always say so. The downside is
that **false positives are possible**: the positions for term B might all happen
to be 1 simply because other terms were hashed there first, even if B and A
never actually appeared together. The probability of this happening is the
*false positive rate*.

In practice this is an acceptable trade-off for decompounding: an occasional
false positive means a split is accepted that should not have been, which is
far less harmful than missing a valid split.

### `--target-fpr` — how often can the filter be wrong?

This is the false positive rate you are willing to accept, expressed as a
fraction between 0 and 1.

At the default of `0.05`, roughly 1 in 20 term pairs that never co-occurred
will incorrectly pass the filter. A lower value (say `0.01`) produces fewer
spurious results but requires a larger filter; a higher value (say `0.10`)
produces a smaller filter with slightly more spurious results.

The tool uses this value together with `--coverage-percentile` to calculate
the minimum number of bits needed to achieve it.

### `--coverage-percentile` — which terms should the filter be optimised for?

A Bloom filter's false positive rate depends on how full it is — which in turn
depends on how many co-occurring terms have been written into it. Some
dictionary terms appear in many documents and accumulate hundreds of
co-occurring neighbours; others appear rarely and have only a handful.

A single fixed filter size cannot achieve the same false positive rate for
every term simultaneously. This parameter tells the tool which point in the
distribution of co-occurrence set sizes to optimise for.

At the default of `75`, the filter is sized so that terms at the 75th
percentile of co-occurrence set sizes achieve the target FPR. This means:

- **The 75 % of terms with fewer co-occurring neighbours will do better than
  the target** — their filters will be less full and therefore more accurate.
- **The 25 % of terms with more co-occurring neighbours will have a higher FPR
  than the target** — their filters are fuller and less accurate.

Raising the value to `90` gives more terms a good FPR at the cost of a larger
filter file. Lowering it to `50` shrinks the file but only guarantees the FPR
for half the dictionary.

**What happens to very common terms?** For terms whose co-occurrence sets are
so large that the filter would be almost entirely full, the tool *saturates*
the filter: it sets every bit to 1. A saturated filter always returns true for
any lookup — effectively turning off the co-occurrence check for that term.
This is intentional: a very common word is likely to have co-occurred with most
of the vocabulary anyway, so always accepting it is a reasonable default. The
saturation threshold is computed automatically from the chosen bit count and
number of hash functions.

### `--bloom-bits` — controlling the filter size directly

The bit count is the raw size of each filter array. A larger bit count means a
less-full filter, which means a lower false positive rate — at the cost of a
larger file and a longer hex string per row in the corpus.

The value must be a power of two (at least 64). Bit positions are computed as
`(h1 + i * h2) mod bits`, which the implementation evaluates with a bit mask
(`& (bits - 1)`); that is only equivalent to `mod` for powers of two. The bits
are stored as an array of 64-bit integers, and each integer contributes 16
characters to the hex string in the output (e.g. 512 bits → 128 hex characters
per row). When the size is derived automatically, it is rounded up to the next
power of two.

When you pass `--bloom-bits` and `--hash-functions` directly, the analysis phase
is skipped. The number of hash functions `k` controls how many bit positions are
set and tested per term. Given a bit count `m` and an expected set size `n`, the
value that minimises the false positive rate is `k = (m / n) × ln(2)` (roughly
0.693 × m / n). If you are unsure, run `--analyze` first: the output will
suggest values derived from your actual index data.

---

## Output files

Both files are written to the directory given by `--output`.

### `analysis.json`

A machine-readable summary always written alongside the corpus file (or alone
when `--analyze` is used). Consumers of the corpus file should read this to
discover the Bloom filter configuration that was used.

```json
{
  "input": ["products.ndjson"],
  "fields": ["title", "brand", "category"],
  "filter": {"minTermLength": 3},
  "textAnalysis": {"tokenizer": "standard", "lowercase": true, "language": "en", "stopwordsFile": null},
  "bloomFilter": {
    "bits": 512,
    "hashFunctions": 6,
    "saturationThreshold": 545,
    "algorithm": "murmur3-128-double-hash",
    "derivedFrom": {
      "targetFpr": 0.05,
      "coveragePercentile": 75,
      "nAtPercentile": 59
    }
  },
  "analysis": {
    "documentCount": 6764,
    "uniqueTerms": 13261,
    "documentFrequency":   {"count": 13261, "min": 1, "p25": 1, "p50": 1, "p75": 4, "p90": 18, "p95": 41, "p99": 131, "max": 1917},
    "cooccurrenceSetSize": {"count": 13261, "min": 1, "p25": 20, "p50": 27, "p75": 59, "p90": 166, "p95": 299, "p99": 828, "max": 5212}
  }
}
```

The `derivedFrom` section is present only when the default auto-derivation mode
was used; it is omitted when `--bloom-bits` was passed explicitly. The `analysis`
section is omitted when `--bloom-bits` was passed (since analysis was skipped).

### `corpus.tsv`

A tab-separated file with one row per dictionary term, sorted alphabetically.

```
<term> TAB <document-frequency> TAB <bloom-filter-hex>
```

Example rows (filter hex shortened for readability):

```
kaffee          183    3a9f1c…
kaffeemaschine  12     00c820…
maschine        241    8f4401…
```

The hex string has a fixed length of `bits / 4` characters (e.g. `512 / 4 = 128`
characters when `--bloom-bits 512` is used or derived).

---

## Implementing the co-occurrence lookup

To check whether terms A and B co-occurred, a consumer must:

1. Look up term A in the corpus to get its Bloom filter hex string.
2. Decode the hex string into a bit array.
3. Hash term B's UTF-8 bytes using **Murmur3-128 (x64, seed 0)** to obtain two
   64-bit values `h1` and `h2`.
4. For each `i` from `0` to `k − 1` (where `k` is `hashFunctions` from
   `analysis.json`), compute the bit position:
   ```
   pos = (h1 + i * h2) mod bits
   ```
5. If every computed position has its bit set to 1, the terms are considered to
   have co-occurred. If any position is 0, they definitely did not.

Read `bits`, `hashFunctions`, and the `algorithm` field from `analysis.json`.
The algorithm identifier `murmur3-128-double-hash` uniquely describes the
scheme above.

