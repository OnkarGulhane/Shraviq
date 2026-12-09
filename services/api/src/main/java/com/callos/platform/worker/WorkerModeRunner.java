package com.callos.platform.worker;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Worker runtime bootstrap activated when launched with {@code --app.mode=worker}.
 * Dedicated job consumers will register here in Phases 3-8 (DEP-002).
 */
@Component
@ConditionalOnProperty(name = "app.mode", havingValue = "worker")
public class WorkerModeRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(WorkerModeRunner.class);

    @Override
    public void run(ApplicationArguments args) {
        log.info("CallOS background worker runtime initialized (Phase 1 baseline)");
    }
}
