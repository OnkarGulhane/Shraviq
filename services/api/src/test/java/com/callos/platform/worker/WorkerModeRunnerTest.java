package com.callos.platform.worker;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class WorkerModeRunnerTest {

    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner().withUserConfiguration(WorkerModeRunner.class);

    @Test
    void registersWorkerRunnerOnlyWhenAppModeIsWorker() {
        contextRunner
                .withPropertyValues("app.mode=api")
                .run(context -> assertThat(context).doesNotHaveBean(WorkerModeRunner.class));

        contextRunner
                .withPropertyValues("app.mode=worker")
                .run(context -> assertThat(context).hasSingleBean(WorkerModeRunner.class));
    }
}
