package com.callos.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Operational SLA, RPO/RTO, latency targets, and automated retention scheduler settings (TBD-017..019).
 */
@ConfigurationProperties(prefix = "app.ops")
public record OpsProperties(
        String availabilityTargetPercent,
        int rpoHours,
        int rtoHours,
        int targetApiP95Ms,
        int targetReportP95Ms,
        boolean retentionSchedulerEnabled,
        String retentionCron) {

    public OpsProperties {
        availabilityTargetPercent = (availabilityTargetPercent == null || availabilityTargetPercent.isBlank())
                ? "99.5"
                : availabilityTargetPercent.trim();
        rpoHours = rpoHours <= 0 ? 24 : rpoHours;
        rtoHours = rtoHours <= 0 ? 4 : rtoHours;
        targetApiP95Ms = targetApiP95Ms <= 0 ? 500 : targetApiP95Ms;
        targetReportP95Ms = targetReportP95Ms <= 0 ? 2000 : targetReportP95Ms;
        retentionCron = (retentionCron == null || retentionCron.isBlank()) ? "0 15 2 * * *" : retentionCron.trim();
    }
}
