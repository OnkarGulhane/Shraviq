package com.callos.platform.identity;

/**
 * Provider-agnostic transactional email port (TBD-013 / ADR-006).
 */
public interface EmailPort {

    void sendInvitationEmail(InvitationEmail email);

    void sendPasswordResetEmail(PasswordResetEmail email);

    record InvitationEmail(
            String toEmail,
            String organizationName,
            String roleName,
            String acceptUrl) {}

    record PasswordResetEmail(
            String toEmail,
            String fullName,
            String resetUrl) {}
}
