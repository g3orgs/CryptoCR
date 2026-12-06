package org.cryptoqr.android;

/** Small executable check that can run with a plain JDK before Android builds. */
public final class PageEstimatorCheck {
    public static void main(String[] args) {
        require(PageEstimator.pages(8, 8, 0) == 1, "empty file, no reserve");
        require(PageEstimator.pages(8, 8, 2) == 1, "empty file, high reserve");
        require(PageEstimator.pages(2500, 8, 2) == 1, "six data plus two reserve codes");
        require(PageEstimator.pages(2521, 8, 1) == 2, "second group starts a new page");
        require(PageEstimator.pages(2521, 12, 1) == 1, "twelve codes fit on one page");
        for (PrintGrid grid : PrintGrid.values()) {
            require(PageEstimator.planText(358, grid, 0).dataCodes == 1, "full text frame");
            require(PageEstimator.planText(359, grid, 0).dataCodes == 2, "text crosses frame boundary");
            // 432 total bytes including encrypted name: exactly one QR frame.
            PageEstimator.Plan single = PageEstimator.planNamed(357, 1, grid, 0);
            require(single.dataCodes == 1 && single.totalCodes == 1 && single.pages == 1,
                    "single data code with no reserve");
            require(PageEstimator.planNamed(358, 1, grid, 0).dataCodes == 2,
                    "first byte beyond one code");
            PageEstimator.Plan grouped = PageEstimator.planNamed(3000, 1, grid, 2);
            require(grouped.dataCodes == 8 && grouped.reserveCodes == 4 && grouped.totalCodes == 12,
                    "short final group with two reserve codes");
            require(grouped.pages == (12 + grid.capacity - 1) / grid.capacity, "grid pagination");
            for (int i = 0; i < grouped.totalCodes; i++) {
                require(grouped.isReserve(i) == (i == 6 || i == 7 || i >= 10), "reserve position");
            }
        }
        System.out.println("A4 page totals, one-code boundary and per-group reserves OK");
    }

    private static void require(boolean condition, String caseName) {
        if (!condition) throw new AssertionError(caseName);
    }
}
