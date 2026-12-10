package com.callos.platform.ops;

import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Scheduled nightly retention worker sweeping active organizations cleanly in isolated transactions.
 */
@Component
public class RetentionWorkerProcessor {

    private static final Logger log = LoggerFactory.getLogger(RetentionWorkerProcessor.class);

    private final OrganizationRepository organizationRepository;
    private final RetentionSweepService retentionSweepService;

    public RetentionWorkerProcessor(
            OrganizationRepository organizationRepository, RetentionSweepService retentionSweepService) {
        this.organizationRepository = organizationRepository;
        this.retentionSweepService = retentionSweepService;
    }

    public int runScheduledSweeps() {
        List<OrganizationEntity> activeOrgs = organizationRepository.findByStatus("ACTIVE");
        int succeeded = 0;
        for (OrganizationEntity org : activeOrgs) {
            try {
                retentionSweepService.sweepOrganization(
                        org.getId(), null, "retention-worker@callos.local", "SCHEDULED", false, "worker");
                succeeded++;
            } catch (RuntimeException ex) {
                log.warn(
                        "Scheduled retention sweep failed orgId={} error={}",
                        org.getId(),
                        ex.getClass().getSimpleName());
            }
        }
        return succeeded;
    }

    @Configuration
    @EnableScheduling
    @ConditionalOnExpression(
            "!'false'.equalsIgnoreCase('${app.ops.retention-scheduler-enabled:}') "
                    + "and ('worker'.equalsIgnoreCase('${app.mode:api}') "
                    + "or 'true'.equalsIgnoreCase('${app.ops.retention-scheduler-enabled:}'))")
    static class RetentionSchedulingConfig {

        private final RetentionWorkerProcessor processor;

        RetentionSchedulingConfig(RetentionWorkerProcessor processor) {
            this.processor = processor;
        }

        @Scheduled(cron = "${app.ops.retention-cron:0 15 2 * * *}")
        void runNightlyRetention() {
            processor.runScheduledSweeps();
        }
    }
}
