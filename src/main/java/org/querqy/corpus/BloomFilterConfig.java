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

public record BloomFilterConfig(int bits, int hashFunctions, int saturationThreshold, DerivedFrom derivedFrom) {

    public record DerivedFrom(double targetFpr, int coveragePercentile, int nAtPercentile) {}

    /** Auto-derive optimal bits and k for the given n and target FPR. */
    public static BloomFilterConfig derive(final int n, final double targetFpr, final int coveragePercentile) {
        final double ln2 = Math.log(2.0);
        int m = (int) Math.ceil(-n * Math.log(targetFpr) / (ln2 * ln2));
        m = roundUpToPowerOfTwo(Math.max(m, 64)); // positions are computed with (bits - 1) as mask
        final int k = Math.max(1, (int) Math.round((double) m / n * ln2));
        return new BloomFilterConfig(m, k, saturationThreshold(m, k), new DerivedFrom(targetFpr, coveragePercentile, n));
    }

    /** Smallest power of two that is >= v (v must be positive and at most 2^30). */
    static int roundUpToPowerOfTwo(final int v) {
        if (v <= 0 || v > (1 << 30)) {
            throw new IllegalArgumentException("Cannot round to a power of two: " + v);
        }
        return v == 1 ? 1 : Integer.highestOneBit(v - 1) << 1;
    }

    /** True if bits is a power of two that is at least 64. */
    public static boolean isValidBits(final int bits) {
        return bits >= 64 && Integer.bitCount(bits) == 1;
    }

    /** Explicit bits and k; saturation threshold computed analytically. */
    public static BloomFilterConfig explicit(final int bits, final int hashFunctions) {
        return new BloomFilterConfig(bits, hashFunctions, saturationThreshold(bits, hashFunctions), null);
    }

    /** Explicit bits, k, and saturation threshold. */
    public static BloomFilterConfig explicit(final int bits, final int hashFunctions, final int saturationThreshold) {
        return new BloomFilterConfig(bits, hashFunctions, saturationThreshold, null);
    }

    /** n at which FPR exceeds 99% given m bits and k hash functions. */
    public static int saturationThreshold(final int m, final int k) {
        final double inner = 1.0 - Math.pow(0.99, 1.0 / k);
        return (int) Math.floor(-m / (double) k * Math.log(inner));
    }

    public String toJson() {
        final StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"bits\":").append(bits).append(",");
        sb.append("\"hashFunctions\":").append(hashFunctions).append(",");
        sb.append("\"saturationThreshold\":").append(saturationThreshold).append(",");
        sb.append("\"algorithm\":\"murmur3-128-double-hash\"");
        if (derivedFrom != null) {
            sb.append(",\"derivedFrom\":{");
            sb.append("\"targetFpr\":").append(derivedFrom.targetFpr()).append(",");
            sb.append("\"coveragePercentile\":").append(derivedFrom.coveragePercentile()).append(",");
            sb.append("\"nAtPercentile\":").append(derivedFrom.nAtPercentile());
            sb.append("}");
        }
        sb.append("}");
        return sb.toString();
    }
}
