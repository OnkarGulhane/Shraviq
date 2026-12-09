package com.callos.platform.calls;

import java.util.Optional;
import java.util.UUID;

/**
 * Port used during Android call-event ingestion to auto-associate calls with existing CRM contacts
 * by normalized E.164 phone number without coupling {@code calls} tightly to {@code crm} (CRM-004).
 */
public interface CallContactMatcher {

    Optional<MatchedContactSummary> findMatchForPhone(UUID organizationId, String phoneNormalized);

    record MatchedContactSummary(UUID contactId, String fullName, String leadStatus) {}
}
