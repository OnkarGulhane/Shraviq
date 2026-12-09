package com.callos.platform.observability;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.LayoutBase;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * Emits structured single-line JSON log records containing correlation ID, level,
 * service context, and safe message formatting without relying on external JSON encoders.
 */
public class StructuredJsonLogLayout extends LayoutBase<ILoggingEvent> {

    private static final DateTimeFormatter ISO_UTC = DateTimeFormatter.ISO_INSTANT;

    private String serviceName = "callos-api";
    private String environment = "local";

    public void setServiceName(String serviceName) {
        if (serviceName != null && !serviceName.isBlank()) {
            this.serviceName = serviceName;
        }
    }

    public void setEnvironment(String environment) {
        if (environment != null && !environment.isBlank()) {
            this.environment = environment;
        }
    }

    @Override
    public String doLayout(ILoggingEvent event) {
        Map<String, String> mdc = event.getMDCPropertyMap();
        String correlationId = (mdc != null) ? mdc.get(CorrelationIdFilter.MDC_KEY) : null;

        StringBuilder sb = new StringBuilder(256);
        sb.append('{');
        appendField(sb, "timestamp", ISO_UTC.format(Instant.ofEpochMilli(event.getTimeStamp()).atOffset(ZoneOffset.UTC)));
        sb.append(',');
        appendField(sb, "level", event.getLevel().toString());
        sb.append(',');
        appendField(sb, "service", serviceName);
        sb.append(',');
        appendField(sb, "env", environment);
        sb.append(',');
        appendField(sb, "correlationId", correlationId == null ? "" : correlationId);
        sb.append(',');
        appendField(sb, "logger", event.getLoggerName());
        sb.append(',');
        appendField(sb, "thread", event.getThreadName());
        sb.append(',');
        appendField(sb, "message", event.getFormattedMessage());

        IThrowableProxy throwable = event.getThrowableProxy();
        if (throwable != null) {
            sb.append(',');
            appendField(sb, "errorType", throwable.getClassName());
            sb.append(',');
            appendField(sb, "errorMessage", throwable.getMessage() == null ? "" : throwable.getMessage());
        }
        sb.append('}').append(System.lineSeparator());
        return sb.toString();
    }

    private static void appendField(StringBuilder sb, String key, String value) {
        sb.append('"');
        escapeJson(sb, key);
        sb.append("\":\"");
        escapeJson(sb, value == null ? "" : value);
        sb.append('"');
    }

    private static void escapeJson(StringBuilder sb, String input) {
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
    }
}
