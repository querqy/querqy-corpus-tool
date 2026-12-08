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

public final class DistributionStats {

    private final int[] sorted;

    public final int count;
    public final int min;
    public final int p25;
    public final int p50;
    public final int p75;
    public final int p90;
    public final int p95;
    public final int p99;
    public final int max;

    DistributionStats(final int[] sorted) {
        this.sorted = sorted;
        this.count = sorted.length;
        if (sorted.length == 0) {
            min = max = p25 = p50 = p75 = p90 = p95 = p99 = 0;
        } else {
            this.min = sorted[0];
            this.max = sorted[sorted.length - 1];
            this.p25 = percentile(sorted, 25);
            this.p50 = percentile(sorted, 50);
            this.p75 = percentile(sorted, 75);
            this.p90 = percentile(sorted, 90);
            this.p95 = percentile(sorted, 95);
            this.p99 = percentile(sorted, 99);
        }
    }

    public int atPercentile(final int p) {
        if (sorted.length == 0) return 0;
        return percentile(sorted, p);
    }

    public void print(final String label) {
        System.out.printf("  %s:%n", label);
        System.out.printf("    count: %,d%n", count);
        System.out.printf("    min:   %,d%n", min);
        System.out.printf("    p25:   %,d%n", p25);
        System.out.printf("    p50:   %,d%n", p50);
        System.out.printf("    p75:   %,d%n", p75);
        System.out.printf("    p90:   %,d%n", p90);
        System.out.printf("    p95:   %,d%n", p95);
        System.out.printf("    p99:   %,d%n", p99);
        System.out.printf("    max:   %,d%n", max);
    }

    public String toJson() {
        return String.format(
                "{\"count\":%d,\"min\":%d,\"p25\":%d,\"p50\":%d,\"p75\":%d,\"p90\":%d,\"p95\":%d,\"p99\":%d,\"max\":%d}",
                count, min, p25, p50, p75, p90, p95, p99, max);
    }

    private static int percentile(final int[] sorted, final int p) {
        final int idx = (int) Math.ceil(sorted.length * p / 100.0) - 1;
        return sorted[Math.max(0, Math.min(idx, sorted.length - 1))];
    }
}
