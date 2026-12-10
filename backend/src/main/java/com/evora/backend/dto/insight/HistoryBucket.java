package com.evora.backend.dto.insight;

/** Calendar bucket size for battery history. */
public enum HistoryBucket {
    DAY("day"),
    WEEK("week"),
    MONTH("month");

    private final String sqlUnit;

    HistoryBucket(String sqlUnit) {
        this.sqlUnit = sqlUnit;
    }

    public String sqlUnit() {
        return sqlUnit;
    }
}
