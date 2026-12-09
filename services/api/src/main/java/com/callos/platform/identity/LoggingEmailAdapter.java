package com.callos.platform.identity;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Local/test transactional email adapter that never logs raw secret tokens (AUTH-010, AUD-005).
 */
@Component
@ConditionalOnProperty(name = "app.email.provider", havingValue = "mock", matchIfMissing = true)
public class LoggingEmailAdapter implements EmailPort {

    private static final Logger log = LoggerFactory.getLogger(LoggingEmailAdapter.class);

    @Override
    public void sendInvitationEmail(InvitationEmail email) {
        log.info(
                "Mock email dispatched type=INVITATION domain={} organization={} role={}",
                extractDomain(email.toEmail()),
                email.organizationName(),
                email.roleName());
    }

    @Override
    public void sendPasswordResetEmail(PasswordResetEmail email) {
        log.info(
                "Mock email dispatched type=PASSWORD_RESET domain={}",
                extractDomain(email.toEmail()));
    }

    private String extractDomain(String email) {
        if (email == null) {
            return "unknown";
        }
        int at = email.indexOf('@');
        return (at >= 0 && at + 1 < email.length()) ? email.substring(at + 1) : "unknown";
    }
}
