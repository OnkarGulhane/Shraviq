package com.callos.platform.transcription;

/**
 * Approved SRS §10.1 state machine for asynchronous call transcription jobs.
 */
public enum TranscriptionJobStatus {
    PENDING,
    QUEUED,
    PROCESSING,
    COMPLETED,
    FAILED,
    NO_VOICE,
    CANCELLED;

    public boolean isActive() {
        return this == PENDING || this == QUEUED || this == PROCESSING;
    }

    public boolean isTerminal() {
        return this == COMPLETED || this == NO_VOICE || this == CANCELLED;
    }
}
