package com.callos.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.LoggingEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class StructuredJsonLogLayoutTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void producesValidSingleLineJsonWithCorrelationIdAndEscapedMessage() throws Exception {
        StructuredJsonLogLayout layout = new StructuredJsonLogLayout();
        layout.setServiceName("callos-api");
        layout.setEnvironment("test");
        layout.start();

        Logger logger = (Logger) LoggerFactory.getLogger("com.callos.test");
        LoggingEvent event = new LoggingEvent(
                Logger.FQCN,
                logger,
                Level.INFO,
                "Line1\nLine2 \"quoted\" \\backslash",
                null,
                null);
        event.setMDCPropertyMap(Map.of(CorrelationIdFilter.MDC_KEY, "corr-123"));

        String rendered = layout.doLayout(event);
        assertThat(rendered.trim()).doesNotContain("\n");

        JsonNode parsed = objectMapper.readTree(rendered);
        assertThat(parsed.get("level").asText()).isEqualTo("INFO");
        assertThat(parsed.get("service").asText()).isEqualTo("callos-api");
        assertThat(parsed.get("env").asText()).isEqualTo("test");
        assertThat(parsed.get("correlationId").asText()).isEqualTo("corr-123");
        assertThat(parsed.get("message").asText()).isEqualTo("Line1\nLine2 \"quoted\" \\backslash");
    }

    @Test
    void includesErrorFieldsAndEscapesControlCharsWhenThrowableIsPresent() throws Exception {
        StructuredJsonLogLayout layout = new StructuredJsonLogLayout();
        layout.start();

        Logger logger = (Logger) LoggerFactory.getLogger("com.callos.test");
        LoggingEvent event = new LoggingEvent(
                Logger.FQCN,
                logger,
                Level.ERROR,
                "Tab\tCR\rCtrl\u0007",
                new IllegalStateException("bad\nstate"),
                null);

        String rendered = layout.doLayout(event);
        JsonNode parsed = objectMapper.readTree(rendered);

        assertThat(parsed.get("level").asText()).isEqualTo("ERROR");
        assertThat(parsed.get("correlationId").asText()).isEmpty();
        assertThat(parsed.get("errorType").asText()).isEqualTo("java.lang.IllegalStateException");
        assertThat(parsed.get("errorMessage").asText()).isEqualTo("bad\nstate");
        assertThat(parsed.get("message").asText()).isEqualTo("Tab\tCR\rCtrl\u0007");
    }
}
