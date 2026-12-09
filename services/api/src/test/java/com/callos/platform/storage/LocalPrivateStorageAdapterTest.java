package com.callos.platform.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalPrivateStorageAdapterTest {

    @TempDir
    Path tempDir;

    @Test
    void storesReadsDeletesAndBlocksPathTraversal() {
        LocalPrivateStorageAdapter adapter = new LocalPrivateStorageAdapter(tempDir.toString());
        byte[] content = "hello-report".getBytes(StandardCharsets.UTF_8);

        adapter.putObject("exports/org1/job1.csv", content, "text/csv");
        assertThat(adapter.getObject("exports/org1/job1.csv")).isEqualTo(content);

        adapter.deleteObject("exports/org1/job1.csv");

        assertThatThrownBy(() -> adapter.putObject("../../outside.txt", content, "text/plain"))
                .isInstanceOf(SecurityException.class);
    }
}
