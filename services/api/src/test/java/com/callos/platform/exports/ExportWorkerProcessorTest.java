package com.callos.platform.exports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

class ExportWorkerProcessorTest {

    @Configuration
    static class MockExportServiceConfig {
        @Bean
        ExportService exportService() {
            return mock(ExportService.class);
        }
    }

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(MockExportServiceConfig.class, ExportWorkerProcessor.class);

    @Test
    void claimsQueuedJobsAtomicallyAndProcessesEachInOrder() {
        ExportService exportService = mock(ExportService.class);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        when(exportService.claimQueuedJobIds(10)).thenReturn(List.of(first, second));

        ExportWorkerProcessor processor = new ExportWorkerProcessor(exportService);
        int processed = processor.processPendingJobs();

        assertThat(processed).isEqualTo(2);
        verify(exportService).claimQueuedJobIds(10);
        verify(exportService).processClaimedJob(first);
        verify(exportService).processClaimedJob(second);
        verify(exportService).expireStaleCompletedJobs();
    }

    @Test
    void enablesExportSchedulerOnlyInWorkerModeOrWhenExplicitlyEnabled() {
        // Default api mode must NOT run background schedulers
        contextRunner
                .withPropertyValues("app.mode=api")
                .run(ctx -> assertThat(ctx)
                        .doesNotHaveBean(ExportWorkerProcessor.ExportSchedulingConfig.class));

        // Dedicated worker mode enables scheduler by default
        contextRunner
                .withPropertyValues("app.mode=worker")
                .run(ctx -> assertThat(ctx)
                        .hasSingleBean(ExportWorkerProcessor.ExportSchedulingConfig.class));

        // Explicit scheduler=true enables polling for single-instance local dev
        contextRunner
                .withPropertyValues("app.mode=api", "app.exports.scheduler-enabled=true")
                .run(ctx -> assertThat(ctx)
                        .hasSingleBean(ExportWorkerProcessor.ExportSchedulingConfig.class));

        // Explicit scheduler=false kills polling even in worker mode (deterministic tests / maintenance)
        contextRunner
                .withPropertyValues("app.mode=worker", "app.exports.scheduler-enabled=false")
                .run(ctx -> assertThat(ctx)
                        .doesNotHaveBean(ExportWorkerProcessor.ExportSchedulingConfig.class));
    }
}
