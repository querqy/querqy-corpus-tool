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
