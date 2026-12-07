package org.cryptoqr.core;

/** Calculates CQR1 print pages from the actual zlib byte count. */
public final class PageEstimator {
    public static final int MAX_PAGES = 50;
    public static final int SHARD_BYTES = 432;
    public static final int DATA_SHARDS_PER_GROUP = 6;
    public static final int ARCHIVE_OVERHEAD_BYTES = 72;

    private PageEstimator() {}

    public static final class Plan {
        public final int dataCodes;
        public final int reserveCodes;
        public final int totalCodes;
        public final int pages;
        private final int reservePerGroup;

        private Plan(int dataCodes, int groups, int codesPerPage, int reservePerGroup) {
            this.dataCodes = dataCodes;
            this.reservePerGroup = reservePerGroup;
            reserveCodes = groups * reservePerGroup;
            totalCodes = dataCodes + reserveCodes;
            pages = (int) ((totalCodes + (long) codesPerPage - 1) / codesPerPage);
        }

        public boolean isReserve(int position) {
            if (position < 0 || position >= totalCodes) throw new IndexOutOfBoundsException();
            int groupWidth = DATA_SHARDS_PER_GROUP + reservePerGroup;
            int groupStart = (position / groupWidth) * DATA_SHARDS_PER_GROUP;
            return position % groupWidth >= Math.min(DATA_SHARDS_PER_GROUP, dataCodes - groupStart);
        }
    }

    public static Plan planNamed(long zlibBytes, int fileNameBytes, PrintGrid grid, int reserve) {
        return estimate(zlibBytes, namedOverhead(fileNameBytes), grid.capacity, reserve);
    }

    public static Plan planText(long zlibBytes, PrintGrid grid, int reserve) {
        return estimate(zlibBytes, ARCHIVE_OVERHEAD_BYTES + 2L, grid.capacity, reserve);
    }

    public static long pages(long zlibBytes, int codesPerPage, int reservePerGroup) {
        return estimate(zlibBytes, ARCHIVE_OVERHEAD_BYTES, codesPerPage, reservePerGroup).pages;
    }

    /** CQR2 adds a two-byte filename length and the encrypted filename bytes. */
    public static long pagesNamed(long zlibBytes, int fileNameBytes,
                                  int codesPerPage, int reservePerGroup) {
        return estimate(zlibBytes, namedOverhead(fileNameBytes), codesPerPage, reservePerGroup).pages;
    }

    private static long namedOverhead(int fileNameBytes) {
        if (fileNameBytes < 1 || fileNameBytes > 255) {
            throw new IllegalArgumentException("invalid CQR2 filename length");
        }
        return ARCHIVE_OVERHEAD_BYTES + 2L + fileNameBytes;
    }

    private static Plan estimate(long zlibBytes, long overhead,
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
        return new Plan((int) dataShards, (int) groups, codesPerPage, reservePerGroup);
    }
}
