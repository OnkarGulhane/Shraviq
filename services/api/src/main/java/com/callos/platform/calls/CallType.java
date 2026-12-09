package com.callos.platform.calls;

/**
 * Approved call-event types (SRS §3.5).
 * {@code UNKNOWN} is reserved strictly for legacy/unsupported device records.
 */
public enum CallType {
    INCOMING,
    OUTGOING,
    MISSED,
    REJECTED,
    BLOCKED,
    UNKNOWN
}
