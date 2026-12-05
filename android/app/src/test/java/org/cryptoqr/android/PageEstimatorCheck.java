package org.cryptoqr.android;

/** Small executable check that can run with a plain JDK before Android builds. */
public final class PageEstimatorCheck {
    public static void main(String[] args) {
        require(PageEstimator.pages(8, 8, 0) == 1, "empty file, no reserve");
        require(PageEstimator.pages(8, 8, 2) == 1, "empty file, high reserve");
        require(PageEstimator.pages(2500, 8, 2) == 1, "six data plus two reserve codes");
        require(PageEstimator.pages(2521, 8, 1) == 2, "second group starts a new page");
        require(PageEstimator.pages(2521, 12, 1) == 1, "twelve codes fit on one page");
        System.out.println("PageEstimator: 5 checks OK");
    }

    private static void require(boolean condition, String caseName) {
        if (!condition) throw new AssertionError(caseName);
    }
}
