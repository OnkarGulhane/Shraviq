package com.callos.platform.worker;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Worker runtime bootstrap activated when launched with {@code --app.mode=worker}.
 * Dedicated background schedulers (export claiming/expiry and Phase 6+ media/AI jobs)
 * run under this mode (DEP-002, ADR-004).
 */
@Component
@ConditionalOnProperty(name = "app.mode", havingValue = "worker")
public class WorkerModeRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(WorkerModeRunner.class);

    @Override
    public void run(ApplicationArguments args) {
        log.info("CallOS background worker runtime initialized (async schedulers active)");
    }
}
