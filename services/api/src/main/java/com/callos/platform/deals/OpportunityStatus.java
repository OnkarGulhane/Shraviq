package com.callos.platform.deals;

public enum OpportunityStatus {
    OPEN,
    CLOSED_WON,
    CLOSED_LOST,
    REOPENED;

    public boolean isClosed() {
        return this == CLOSED_WON || this == CLOSED_LOST;
    }
}
