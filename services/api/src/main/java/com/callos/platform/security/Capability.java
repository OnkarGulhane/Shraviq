package com.callos.platform.security;

/**
 * Fine-grained permission capabilities mapped centrally from organization roles (RBAC-003).
 */
public enum Capability {
    CALLS_READ_OWN("calls.read.own"),
    CALLS_READ_TEAM("calls.read.team"),
    CALLS_READ_ORGANIZATION("calls.read.organization"),
    RECORDINGS_READ("recordings.read"),
    RECORDINGS_PLAY("recordings.play"),
    RECORDINGS_DELETE("recordings.delete"),
    TRANSCRIPTS_READ("transcripts.read"),
    TRANSCRIPTS_CREATE("transcripts.create"),
    CONTACTS_MANAGE("contacts.manage"),
    FOLLOWUPS_MANAGE("followups.manage"),
    OPPORTUNITIES_MANAGE("opportunities.manage"),
    REPORTS_READ("reports.read"),
    EXPORTS_CREATE("exports.create"),
    MEMBERS_MANAGE("members.manage"),
    TEAMS_MANAGE("teams.manage"),
    DEVICES_MANAGE("devices.manage"),
    INTEGRATIONS_MANAGE("integrations.manage"),
    SETTINGS_MANAGE("settings.manage"),
    BILLING_MANAGE("billing.manage"),
    AUDIT_READ("audit.read");

    private final String code;

    Capability(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
