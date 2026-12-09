package com.callos.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void acceptsValidCorrelationIdWithinLengthLimitAndCleansMdc() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/system/health");
        request.addHeader(CorrelationIdFilter.HEADER_NAME, "trace_01.AB-99");
        MockHttpServletResponse response = new MockHttpServletResponse();

        FilterChain chain = (req, res) ->
                assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isEqualTo("trace_01.AB-99");

        filter.doFilter(request, response, chain);

        assertThat(response.getHeader(CorrelationIdFilter.HEADER_NAME)).isEqualTo("trace_01.AB-99");
        assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isNull();
    }

    @Test
    void replacesMissingOrOversizedCorrelationIdAndCleansMdcOnException() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/system/health");
        request.addHeader(CorrelationIdFilter.HEADER_NAME, "a".repeat(65));
        MockHttpServletResponse response = new MockHttpServletResponse();

        FilterChain failingChain = (req, res) -> {
            assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isNotBlank().hasSize(36);
            throw new ServletException("downstream failure");
        };

        assertThatThrownBy(() -> filter.doFilter(request, response, failingChain))
                .isInstanceOf(ServletException.class);

        assertThat(response.getHeader(CorrelationIdFilter.HEADER_NAME)).hasSize(36);
        assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isNull();
    }
}
