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

record AnalysisResult(int documentCount, int uniqueTerms, DistributionStats dfStats, DistributionStats coocStats) {

    void print() {
        System.out.printf("Total documents:             %,d%n", documentCount);
        System.out.printf("Unique terms (after filter): %,d%n", uniqueTerms);
        System.out.println("\nDocument frequency distribution:");
        dfStats.print("df");
        System.out.println("\nCo-occurrence set size distribution:");
        coocStats.print("co-occurrence set size");
    }
}
