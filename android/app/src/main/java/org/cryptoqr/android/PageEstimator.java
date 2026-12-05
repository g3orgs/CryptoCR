package org.cryptoqr.android;

/** Calculates CQR1 print pages from the actual zlib byte count. */
public final class PageEstimator {
    public static final int SHARD_BYTES = 432;
    public static final int DATA_SHARDS_PER_GROUP = 6;
    public static final int ARCHIVE_OVERHEAD_BYTES = 72;

    private PageEstimator() {}

    public static long pages(long zlibBytes, int codesPerPage, int reservePerGroup) {
        return pagesWithOverhead(zlibBytes, ARCHIVE_OVERHEAD_BYTES, codesPerPage,
                reservePerGroup);
    }

    /** CQR2 adds a two-byte filename length and the encrypted filename bytes. */
    public static long pagesNamed(long zlibBytes, int fileNameBytes,
                                  int codesPerPage, int reservePerGroup) {
        if (fileNameBytes < 1 || fileNameBytes > 255) {
            throw new IllegalArgumentException("invalid CQR2 filename length");
        }
        return pagesWithOverhead(zlibBytes, ARCHIVE_OVERHEAD_BYTES + 2L + fileNameBytes,
                codesPerPage, reservePerGroup);
    }

    private static long pagesWithOverhead(long zlibBytes, long overhead,
                                          int codesPerPage, int reservePerGroup) {
        if (zlibBytes < 0 || codesPerPage < 1 || reservePerGroup < 0 || reservePerGroup > 2) {
            throw new IllegalArgumentException("invalid page-estimation parameters");
        }
        long archiveBytes = Math.addExact(zlibBytes, overhead);
        if (archiveBytes > 0xFFFFFFFFL) {
            throw new IllegalArgumentException("CQR1 archive length limit exceeded");
        }
        long dataShards = Math.addExact(archiveBytes, SHARD_BYTES - 1) / SHARD_BYTES;
        long groups = Math.addExact(dataShards, DATA_SHARDS_PER_GROUP - 1) / DATA_SHARDS_PER_GROUP;
        if (groups > 65536L) {
            throw new IllegalArgumentException("CQR1 group limit exceeded");
        }
        long totalCodes = Math.addExact(dataShards, Math.multiplyExact(groups, reservePerGroup));
        return Math.addExact(totalCodes, codesPerPage - 1L) / codesPerPage;
    }
}
