package com.callos.platform.storage;

import static org.assertj.core.api.Assertions.assertThat;

import com.callos.platform.config.StorageProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class StorageAdapterSelectionTest {

    @Configuration
    @EnableConfigurationProperties(StorageProperties.class)
    static class StoragePropertiesConfig {}

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(
                    StoragePropertiesConfig.class,
                    LocalPrivateStorageAdapter.class,
                    S3CompatibleStorageAdapter.class);

    @Test
    void defaultsToLocalPrivateStorageAdapter() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(LocalPrivateStorageAdapter.class);
            assertThat(context).doesNotHaveBean(S3CompatibleStorageAdapter.class);
            assertThat(context).hasSingleBean(StoragePort.class);
        });
    }

    @Test
    void switchesToS3CompatibleAdapterForR2AndS3Providers() {
        contextRunner
                .withPropertyValues(
                        "app.storage.provider=r2",
                        "app.storage.endpoint=https://acct.r2.cloudflarestorage.com",
                        "app.storage.bucket=callos-private",
                        "app.storage.access-key=ak_live",
                        "app.storage.secret-key=sk_live")
                .run(context -> {
                    assertThat(context).hasSingleBean(S3CompatibleStorageAdapter.class);
                    assertThat(context).doesNotHaveBean(LocalPrivateStorageAdapter.class);
                    assertThat(context).hasSingleBean(StoragePort.class);
                });

        contextRunner
                .withPropertyValues(
                        "app.storage.provider=s3",
                        "app.storage.endpoint=https://s3.us-east-1.amazonaws.com",
                        "app.storage.bucket=callos-private",
                        "app.storage.region=us-east-1",
                        "app.storage.access-key=ak_live",
                        "app.storage.secret-key=sk_live")
                .run(context -> {
                    assertThat(context).hasSingleBean(S3CompatibleStorageAdapter.class);
                    assertThat(context).doesNotHaveBean(LocalPrivateStorageAdapter.class);
                });
    }

    @Test
    void failsStartupWhenR2ProviderIsMissingRequiredCredentials() {
        contextRunner
                .withPropertyValues("app.storage.provider=r2")
                .run(context -> assertThat(context).hasFailed());
    }
}
